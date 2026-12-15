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
    public record Config(Market.Policy policy,List<Market.Good> goods,long baseline,int radius,boolean experimentalTrading,Set<String> dimensions) {}
    private final Path root,state,journal;
    public final Config config;
    public final Market market;
    private boolean quarantined;
    private UUID inProgress;
    private static final long JOURNAL_LIMIT=1_048_576;
    private MarketStore(Path root,Config config,Market market)throws IOException{
        this.root=root;this.config=config;this.market=market;state=root.resolve("market.bin");journal=root.resolve("pending.log");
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
        Files.createDirectories(root);Path cfg=root.resolve("economy.properties");
        if(!Files.exists(cfg))atomic(cfg,out->out.write(defaultConfig().getBytes(StandardCharsets.UTF_8)));
        Properties p=new Properties();try(var reader=Files.newBufferedReader(cfg)){p.load(reader);}
        Market.Policy policy=new Market.Policy(integer(p,"moneyPerParticipant"),integer(p,"dailyCap"),number(p,"correction"),number(p,"decay"),number(p,"sensitivity"),number(p,"maxChange"),number(p,"technology"),number(p,"access"),number(p,"territoryTarget"));
        long baseline=Long.parseLong(required(p,"baseline"));int radius=integer(p,"radius");boolean enabled=bool(required(p,"experimentalTrading"));
        if(baseline<0||baseline>Market.MAX_STOCK||radius<1||radius>1024)throw new IOException("baseline/radius out of range");
        Set<String> dimensions=Set.copyOf(Arrays.asList(p.getProperty("dimensions","minecraft:overworld").split(",",-1)));
        if(dimensions.stream().anyMatch(key->!key.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")))throw new IOException("Invalid dimension");
        // Explicit items win. The first matching tag in lexical order owns any remaining item.
        for(String k:new TreeSet<>(p.stringPropertyNames()))if(k.startsWith("tag.")){
            String row=required(p,k);
            if(!row.startsWith("VENDOR_BUYS,"))throw new IOException("Tags support procurement only");
            for(String id:tags.apply(k.substring(4)))p.putIfAbsent("good."+id,row);
        }
        List<Market.Good> goods=new ArrayList<>();for(String k:new TreeSet<>(p.stringPropertyNames()))if(k.startsWith("good.")){
            String id=k.substring(5);String[] x=required(p,k).split(",",-1);if(x.length!=9)throw new IOException("bad catalogue row "+id);
            var g=new Market.Good(id,Market.Direction.valueOf(x[0]),x[1],Integer.parseInt(x[2]),Integer.parseInt(x[3]),Integer.parseInt(x[4]),Double.parseDouble(x[5]),Double.parseDouble(x[6]),Integer.parseInt(x[7]),bool(x[8]));
            if(g.direction()==Market.Direction.VENDOR_BUYS&&(id.startsWith("numismatics:")||id.startsWith("bruzeconomy:")||id.startsWith("bruzterrain:")||id.startsWith("bruzfactions:")||id.startsWith("tacz:")))throw new IOException("prohibited procurement "+id);
            if(id.equals("bruzeconomy:vendor")||id.startsWith("numismatics:"))throw new IOException("unsupported catalogue item "+id);
            if(exists.test(id))goods.add(g);
        }
        Config c=new Config(policy,List.copyOf(goods),baseline,radius,enabled,dimensions);
        Path s=root.resolve("market.bin");Market m;
        if(prior!=null){
            if(prior.config.baseline!=baseline)throw new IOException("Use the stock command for reconciliation");
            m=prior.market.reconfigure(policy,goods);
        }else if(Files.exists(s)){try(var in=new DataInputStream(new BufferedInputStream(Files.newInputStream(s)))){m=Market.read(in,policy,goods);if(in.read()!=-1)throw new IOException("trailing state bytes");}}
        else {if(Files.exists(root.resolve("pending.log")))throw new IOException("journal exists without market state");m=new Market(policy,goods,baseline,new SecureRandom().nextLong());}
        m.configureEvents(new Market.Events(
            Integer.parseInt(p.getProperty("shortMinHours","2")),Integer.parseInt(p.getProperty("shortMaxHours","12")),
            Double.parseDouble(p.getProperty("shortAmplitude","0.25")),Integer.parseInt(p.getProperty("longMinHours","72")),
            Integer.parseInt(p.getProperty("longMaxHours","336")),Double.parseDouble(p.getProperty("longAmplitude","0.4"))));
        MarketStore store=new MarketStore(root,c,m);if(prior!=null)store.save();else if(!Files.exists(s))store.save();
        if(prior!=null)store.quarantined=false;return store;
    }
    private static String required(Properties p,String key)throws IOException{String s=p.getProperty(key);if(s==null||s.isBlank())throw new IOException("missing "+key);return s.trim();}
    private static int integer(Properties p,String k)throws IOException{return Integer.parseInt(required(p,k));}
    private static double number(Properties p,String k)throws IOException{return Double.parseDouble(required(p,k));}
    private static boolean bool(String s)throws IOException{if(!s.equals("true")&&!s.equals("false"))throw new IOException("invalid boolean");return Boolean.parseBoolean(s);}
    public static String defaultConfig(){
        StringBuilder b=new StringBuilder("# Personal Numismatics account settlement. Set false to pause.\nexperimentalTrading=true\nbaseline=0\nradius=64\ndimensions=minecraft:overworld\nmoneyPerParticipant=5000\ndailyCap=1500\ncorrection=0.1\ndecay=2\nsensitivity=0.2\nmaxChange=0.1\ntechnology=1\naccess=1\nterritoryTarget=10\nshortMinHours=2\nshortMaxHours=12\nshortAmplitude=0.25\nlongMinHours=72\nlongMaxHours=336\nlongAmplitude=0.4\n# direction,sector,base,min,max,unitsPerDay,weight,chunkEquivalent,stable\n");
        for(var g:Market.defaults())b.append("good.").append(g.id().replace(":","\\:")).append('=').append(g.direction()).append(',').append(g.sector()).append(',').append(g.base()).append(',').append(g.min()).append(',').append(g.max()).append(',').append(g.unitsPerDay()).append(',').append(g.weight()).append(',').append(g.chunkEquivalent()).append(',').append(g.stable()).append('\n');return b.toString();
    }
    public boolean quarantined(){return quarantined;}
    public void quarantine(){quarantined=true;}
    public boolean canTrade(){return config.experimentalTrading&&!quarantined&&inProgress==null;}
    public void save()throws IOException{try{atomic(state,market::write);}catch(IOException|RuntimeException e){quarantine();throw e;}}
    public void backup()throws IOException{save();atomic(root.resolve("market.backup.bin"),out->Files.copy(state,out));}
    public UUID prepare(UUID player,Market.Quote quote,long beforeBalance,String plan)throws IOException{
        if(!canTrade()||plan.length()>4096||plan.indexOf('\n')>=0||plan.indexOf('\r')>=0)throw new IOException("settlement unavailable");
        UUID id=UUID.randomUUID();try{append("PREPARED "+id+" "+player+" "+quote+" before="+beforeBalance+" slots="+plan);inProgress=id;return id;}catch(IOException e){quarantine();throw e;}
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
        try{try(var ch=FileChannel.open(tmp,StandardOpenOption.WRITE);var out=new DataOutputStream(java.nio.channels.Channels.newOutputStream(ch))){writer.write(out);out.flush();ch.force(true);}Files.move(tmp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);forceDirectory(target.getParent());}finally{Files.deleteIfExists(tmp);}
    }
    private static void forceDirectory(Path path)throws IOException{
        // Windows does not expose directory fsync via FileChannel; atomic rename remains required.
        if(System.getProperty("os.name","").startsWith("Windows"))return;
        try(var ch=FileChannel.open(path,StandardOpenOption.READ)){ch.force(true);}
    }
}
