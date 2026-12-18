package dev.bruz.economy.core;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.SecureRandom;
import java.util.*;
import java.util.function.Predicate;
import java.util.function.Function;

/** World-local state and conservative write-ahead journal. No automatic replay of external side effects. */
public final class MarketStore {
    public record Config(Market.Policy policy,List<Market.Good> goods,long baseline,boolean experimentalTrading) {}
    private final Path root,state,journal;
    public final Config config;
    public Market market;
    public final Budget draft;
    private boolean quarantined;
    private UUID inProgress;
    private static final long JOURNAL_LIMIT=1_048_576;
    private MarketStore(Path root,Config config,Market market,Budget draft)throws IOException{
        this.draft=draft;this.root=root;this.config=config;this.market=market;state=root.resolve("market.bin");journal=root.resolve("pending.log");
        quarantined=Files.exists(journal)&&Files.size(journal)>0;
    }
    public static MarketStore open(Path root,Predicate<String> exists)throws IOException{
        return open(root,exists,key->List.of(),null);
    }
    public static MarketStore open(Path root,Predicate<String> exists,Function<String,List<String>> tags)throws IOException{
        return open(root,exists,tags,null);
    }
    public MarketStore reload(Predicate<String> exists)throws IOException{
        return reload(exists,key->List.of());
    }
    public MarketStore reload(Predicate<String> exists,Function<String,List<String>> tags)throws IOException{
        if(quarantined||inProgress!=null)throw new IOException("Settlement review required");
        backup();
        return open(root,exists,tags,this);
    }
    private static MarketStore open(Path root,Predicate<String> exists,Function<String,List<String>> tags,MarketStore prior)throws IOException{
        return open(root,exists,tags,prior,null);
    }
    public Properties settings()throws IOException{
        Properties copy=readProperties(root.resolve("economy.properties"));
        defaults(copy);
        return copy;
    }
    private static Properties readProperties(Path path)throws IOException{
        // Properties.load normally accepts a second definition silently.
        Properties checked=new Properties(){
            @Override public synchronized Object put(Object key,Object value){
                if(containsKey(key))throw new IllegalArgumentException("Duplicate setting "+key);
                return super.put(key,value);
            }
        };
        try(var reader=Files.newBufferedReader(path)){checked.load(reader);}
        Properties result=new Properties();
        result.putAll(checked);
        return result;
    }
    private static void defaults(Properties p){
        p.putIfAbsent("trends","false");
        p.putIfAbsent("curve",Budget.DEFAULT_CURVE);
        p.putIfAbsent("clearingSeconds","60");
        p.putIfAbsent("memoryMinutes",Integer.toString(Market.DEFAULT.memoryMinutes()));
        p.putIfAbsent("populationMinutes",Integer.toString(Market.DEFAULT.populationMinutes()));
        p.putIfAbsent("reserveHours",Integer.toString(Market.DEFAULT.reserveHours()));
        p.putIfAbsent("stockHours",Integer.toString(Market.DEFAULT.stockHours()));
        p.putIfAbsent("sinkResponse",Double.toString(Market.DEFAULT.sinkResponse()));
    }
    public MarketStore edit(Properties replacement,Predicate<String> exists,Function<String,List<String>> tags)throws IOException{
        if(quarantined||inProgress!=null)throw new IOException("Settlement review required");
        return open(root,exists,tags,this,(Properties)replacement.clone());
    }
    private static MarketStore open(Path root,Predicate<String> exists,Function<String,List<String>> tags,
                                    MarketStore prior,Properties replacement)throws IOException{
        Files.createDirectories(root);Path cfg=root.resolve("economy.properties");
        if(!Files.exists(cfg))atomic(cfg,out->out.write(defaultConfig().getBytes(StandardCharsets.UTF_8)));
        Properties p=readProperties(cfg);
        if(replacement!=null)p=(Properties)replacement.clone();
        boolean legacy=p.containsKey("moneyPerParticipant")&&!p.containsKey("ammFee");
        defaults(p);
        int cap=integer(p,"dailyCap");
        Market.Policy policy=new Market.Policy(legacy?Math.max(1,(int)Math.round(cap*.16)):cap,
            integer(p,"memoryMinutes"),integer(p,"reserveHours"),integer(p,"populationMinutes"),number(p,"sinkResponse"),integer(p,"stockHours"));
        long baseline=Long.parseLong(required(p,"baseline"));boolean enabled=bool(required(p,"experimentalTrading"));
        if(baseline<0||baseline>Market.MAX_STOCK)throw new IOException("baseline out of range");
        Set<String> originalKeys=Set.copyOf(p.stringPropertyNames());
        // Explicit items win. The first matching tag in lexical order owns any remaining item.
        for(String k:new TreeSet<>(p.stringPropertyNames()))if(k.startsWith("tag.")){
            String row=required(p,k);
            if(!row.startsWith("VENDOR_BUYS,"))throw new IOException("Tags support procurement only");
            for(String id:tags.apply(k.substring(4)))
                if(!"true".equals(p.getProperty("exclude."+id)))p.putIfAbsent("good."+id,row);
        }
        List<Market.Good> goods=new ArrayList<>();for(String k:new TreeSet<>(p.stringPropertyNames()))if(k.startsWith("good.")){
            String id=k.substring(5);
            var g=parseGood(id,required(p,k),legacy);
            if(g.direction()==Market.Direction.VENDOR_BUYS&&(id.startsWith("numismatics:")||id.startsWith("bruzeconomy:")||id.startsWith("bruzterrain:")||id.startsWith("bruzfactions:")||id.startsWith("tacz:")))throw new IOException("prohibited procurement "+id);
            if(id.equals("bruzeconomy:vendor")||id.startsWith("numismatics:"))throw new IOException("unsupported catalogue item "+id);
            if(exists.test(id))goods.add(g);
        }
        Config c=new Config(policy,List.copyOf(goods),baseline,enabled);
        Budget draft=new Budget(p,goods,policy.dailyCap());
        Path s=root.resolve("market.bin");Market m;boolean upgraded=false;
        if(prior!=null){
            if(prior.config.baseline!=baseline)throw new IOException("Use the stock command for reconciliation");
            m=prior.market.reconfigure(policy,goods,draft);
        }else if(Files.exists(s)){
            int schema;
            try(var in=new DataInputStream(new BufferedInputStream(Files.newInputStream(s)))){schema=in.readInt();}
            try(var in=new DataInputStream(new BufferedInputStream(Files.newInputStream(s)))){m=Market.read(in,policy,goods,draft);if(in.read()!=-1)throw new IOException("trailing state bytes");}
            if(schema==7){
                if(Files.exists(root.resolve("pending.log"))&&Files.size(root.resolve("pending.log"))>0)
                    throw new IOException("Resolve pending journal with previous release before upgrading");
                Path backup=root.resolve("pre-weighted-budget.bin");
                if(!Files.exists(backup))atomic(backup,out->Files.copy(s,out));
                upgraded=true;
            }
            if(schema<7){
                if(Files.exists(root.resolve("pending.log"))&&Files.size(root.resolve("pending.log"))>0)
                    throw new IOException("Resolve pending journal with previous release before upgrading");
                Path backup=root.resolve("pre-clearing.bin");
                if(!Files.exists(backup))atomic(backup,out->Files.copy(s,out));
                upgraded=true;
            }
            if(schema<6){
                Path backup=root.resolve("pre-discovery.bin");
                if(!Files.exists(backup))atomic(backup,out->Files.copy(s,out));
                upgraded=true;
            }
            if(schema==4){
                Path backup=root.resolve("pre-activity-budget.bin");
                if(!Files.exists(backup))atomic(backup,out->Files.copy(s,out));
                upgraded=true;
            }
            if(schema==3){
                upgraded=true;
                Path backup=root.resolve("pre-exponential.bin");
                if(!Files.exists(backup))atomic(backup,out->Files.copy(s,out));
            }
        }
        else {if(Files.exists(root.resolve("pending.log")))throw new IOException("journal exists without market state");m=new Market(policy,goods,baseline,new SecureRandom().nextLong());m.configure(draft);}
        Set<String> resolved=new HashSet<>();
        for(var g:goods)resolved.add(g.id());
        for(var g:m.goods())if(!resolved.contains(g.id())&&!exists.test(g.id()))throw new IOException("Missing active item "+g.id());
        MarketStore store=new MarketStore(root,c,m,draft);
        if(legacy){
            if(store.quarantined())throw new IOException("Resolve pending journal with previous release before upgrading");
            Files.copy(cfg,root.resolve("pre-amm.properties"),StandardCopyOption.REPLACE_EXISTING);
            if(Files.exists(s))Files.copy(s,root.resolve("pre-amm.bin"),StandardCopyOption.REPLACE_EXISTING);
            Properties converted=new Properties();
            converted.load(new StringReader(defaultConfig()));
            converted.keySet().removeIf(key->key.toString().startsWith("good.")||key.toString().startsWith("group.")||key.toString().startsWith("weight.")||key.toString().startsWith("trend."));
            for(String key:p.stringPropertyNames())if((converted.containsKey(key)||key.startsWith("group.")||key.startsWith("weight.")||key.startsWith("trend."))&&!key.equals("dailyCap"))
                converted.setProperty(key,p.getProperty(key));
            converted.setProperty("dailyCap",Integer.toString(policy.dailyCap()));
            for(String key:originalKeys){
                if(key.startsWith("good.")||key.startsWith("tag.")){
                    String id=key.startsWith("good.")?key.substring(5):"tag:template";
                    converted.setProperty(key,row(parseGood(id,required(p,key),true)));
                }
            }
            atomic(cfg,out->converted.store(out,"AMM migration. Original settings retained in pre-amm.properties"));
        }
        if(replacement!=null){
            // Validation and pool migration above are side-effect free.
            prior.backup();
            byte[] previous=Files.readAllBytes(cfg);
            atomic(root.resolve("economy.backup.properties"),out->out.write(previous));
            try{
                atomic(cfg,out->replacement.store(out,"Bruz Central Exchange"));
                store.save();
            }catch(IOException failure){
                try{
                    atomic(cfg,out->out.write(previous));
                    prior.save();
                }catch(IOException rollback){prior.quarantine();failure.addSuppressed(rollback);}
                throw failure;
            }
        }else if(prior!=null||legacy||!Files.exists(s)||upgraded&&!store.quarantined())store.save();
        if(prior!=null)store.quarantined=false;return store;
    }
    private static String required(Properties p,String key)throws IOException{String s=p.getProperty(key);if(s==null||s.isBlank())throw new IOException("missing "+key);return s.trim();}
    private static int integer(Properties p,String k)throws IOException{return Integer.parseInt(required(p,k));}
    private static double number(Properties p,String k)throws IOException{return Double.parseDouble(required(p,k));}
    private static boolean bool(String s)throws IOException{if(!s.equals("true")&&!s.equals("false"))throw new IOException("invalid boolean");return Boolean.parseBoolean(s);}
    private static Market.Good parseGood(String id,String value,boolean legacy)throws IOException{
        String[] x=value.split(",",-1);
        if(!legacy&&x.length==2&&x[0].equals("VENDOR_BUYS"))return Market.resource(id,x[1]);
        if(!legacy&&(x.length==3||x.length==4)&&x[0].equals("VENDOR_SELLS")){
            int price=Integer.parseInt(x[2]);
            int chunks=x.length==4?Integer.parseInt(x[3]):0;
            return new Market.Good(id,Market.Direction.VENDOR_SELLS,x[1],price,price,price,60,256,chunks);
        }
        if(x.length!=(legacy?9:8))throw new IOException("bad catalogue row "+id);
        var direction=Market.Direction.valueOf(x[0]);
        double multiplier=legacy?(id.equals("bruzfactions:large_claimblock")?.24:.16):1;
        double price=Double.parseDouble(x[2])*multiplier;
        double rate=Double.parseDouble(x[5]);
        int chunks=Integer.parseInt(x[7]);
        double interval=legacy?1440/(rate>0?rate:chunks==1?10:.4):rate;
        double depth=legacy?Math.max(256,Math.max(price*4,rate*8)):Double.parseDouble(x[6]);
        return new Market.Good(id,direction,x[1],price,Double.parseDouble(x[3])*multiplier,
            Double.parseDouble(x[4])*multiplier,interval,depth,chunks);
    }
    private static String row(Market.Good g){
        return g.direction()+","+g.sector()+","+g.base()+","+g.min()+","+g.max()+","+g.intervalMinutes()+","+g.depth()+","+g.chunkEquivalent();
    }
    public static String defaultConfig(){
        StringBuilder b=new StringBuilder("""
            experimentalTrading=true
            baseline=0
            dailyCap=480
            memoryMinutes=120
            sinkResponse=0.35
            # dailyCap is global spurs per 24 active player-hours.
            # VENDOR_BUYS,sector (proportional clearing); optional weight.<id>=1
            # group.<name>=percentage; trend.<node>=enabled,logVolatilityPercent
            # VENDOR_SELLS,sector,price[,chunkEquivalent]; old 8-field rows remain readable
            """);
        DefaultCatalogue.appendBudget(b);
        for(var g:Market.defaults())b.append("good.").append(g.id().replace(":","\\:")).append('=').append(DefaultCatalogue.row(g)).append('\n');
        return b.toString();
    }
    public boolean quarantined(){return quarantined;}
    public void quarantine(){quarantined=true;}
    public boolean canTrade(){return config.experimentalTrading&&!quarantined&&inProgress==null;}
    public void save()throws IOException{try{atomic(state,market::write);}catch(IOException|RuntimeException e){quarantine();throw e;}}
    /** Publish a completed interval only after the entire snapshot is durable. */
    public boolean measure(int seconds)throws IOException{
        if(quarantined||inProgress!=null)throw new IOException("Settlement pending");
        try{
            Market next=market.copy();
            next.partialTicks=next.partialActivity=0;
            next.tickQuarter(seconds);
            boolean closed=next.ledger.window()!=market.ledger.window();
            atomic(state,next::write);
            market=next;
            return closed;
        }catch(IOException|RuntimeException failure){quarantine();throw failure;}
    }
    public void backup()throws IOException{save();atomic(root.resolve("market.backup.bin"),out->Files.copy(state,out));}
    public UUID prepare(UUID player,Market.Quote quote,long beforeBalance,String plan)throws IOException{
        if(!canTrade()||plan.length()>4096||plan.indexOf('\n')>=0||plan.indexOf('\r')>=0)throw new IOException("settlement unavailable");
        UUID id=UUID.randomUUID();try{append("PREPARED "+id+" "+player+" window="+market.ledger.window()+" "+quote+" before="+beforeBalance+" slots="+plan);inProgress=id;return id;}catch(IOException e){quarantine();throw e;}
    }
    public void stage(UUID id,boolean goods)throws IOException{
        if(id==null||!id.equals(inProgress))throw new IOException("unknown settlement");
        append((goods?"INVENTORY ":"BANK ")+id);
    }
    public void complete(UUID id)throws IOException{
        if(id==null||!Objects.equals(id,inProgress)){quarantine();throw new IOException("unexpected journal completion");}
        try{save();append("APPLIED "+id);inProgress=null;}catch(IOException|RuntimeException e){quarantine();throw e;}
    }
    private void append(String line)throws IOException{
        byte[] bytes=(line+"\n").getBytes(StandardCharsets.UTF_8);
        if(Files.exists(journal)&&Files.size(journal)+bytes.length>JOURNAL_LIMIT)throw new IOException("journal full; checkpoint required");
        try(var ch=FileChannel.open(journal,StandardOpenOption.CREATE,StandardOpenOption.WRITE,StandardOpenOption.APPEND)){ByteBuffer b=ByteBuffer.wrap(bytes);while(b.hasRemaining())ch.write(b);ch.force(true);}forceDirectory(root);
    }
    /** Call ONLY after external bank, inventory and world save are verified; no replay. */
    public void checkpoint(boolean manualReconciliation)throws IOException{
        if((quarantined||inProgress!=null)&&!manualReconciliation)throw new IOException("manual reconciliation required");
        save();if(Files.exists(journal)){Files.move(journal,root.resolve("previous.log"),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);forceDirectory(root);}inProgress=null;quarantined=false;
    }
    @FunctionalInterface private interface Writer{void write(DataOutputStream out)throws IOException;}
    private static void atomic(Path target,Writer writer)throws IOException{
        Path tmp=Files.createTempFile(target.getParent(),target.getFileName().toString(),".tmp");
        try{try(var ch=FileChannel.open(tmp,StandardOpenOption.WRITE);var out=new DataOutputStream(new BufferedOutputStream(java.nio.channels.Channels.newOutputStream(ch)))){writer.write(out);out.flush();ch.force(true);}Files.move(tmp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);forceDirectory(target.getParent());}finally{Files.deleteIfExists(tmp);}
    }
    private static void forceDirectory(Path path)throws IOException{
        // Windows does not expose directory fsync via FileChannel; atomic rename remains required.
        if(System.getProperty("os.name","").startsWith("Windows"))return;
        try(var ch=FileChannel.open(path,StandardOpenOption.READ)){ch.force(true);}
    }
}
