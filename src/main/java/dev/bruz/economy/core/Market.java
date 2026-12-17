package dev.bruz.economy.core;

import java.io.*;
import java.util.*;

/** Windowed procurement and independent exclusive-shop pricing. */
public final class Market {
    public static final long UNIT=1_000_000L;
    public static final int MAX_ORDER=4096;
    public static final long MAX_STOCK=1_000_000_000_000L;
    public enum Direction { VENDOR_BUYS, VENDOR_SELLS }
    static boolean range(double v,double lo,double hi){return Double.isFinite(v)&&v>=lo&&v<=hi;}
    public record Policy(int dailyCap,int memoryMinutes,int reserveHours,int populationMinutes,double sinkResponse,int stockHours){
        public Policy {
            if(dailyCap<1||dailyCap>1_000_000||memoryMinutes<5||memoryMinutes>1440||
                reserveHours<1||reserveHours>168||populationMinutes<1||populationMinutes>1440||
                stockHours<0||stockHours>8760||!range(sinkResponse,0,.75))throw new IllegalArgumentException("Invalid exchange policy");
        }
    }
    public static final Policy DEFAULT=new Policy(240,120,12,15,.35,72);
    public static Good resource(String id,String sector){
        // Legacy catalogue/wire placeholders; never used for procurement pricing.
        return new Good(id,Direction.VENDOR_BUYS,sector,1,1,1,60,256,0);
    }
    public record Good(String id,Direction direction,String sector,double base,double min,double max,
                       double intervalMinutes,double depth,int chunkEquivalent){
        public Good {
            if(!id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")||id.length()>128||direction==null||
               !sector.matches("[a-zA-Z0-9 _-]{1,32}")||!range(min,direction==Direction.VENDOR_SELLS?1:.001,base)||
               !range(base,min,max)||!range(max,base,1000000)||!range(intervalMinutes,.1,1e9)||
               !range(depth,32,1000000)||chunkEquivalent<0||chunkEquivalent>25)
                throw new IllegalArgumentException("Invalid pool "+id);
        }
        boolean sell(){return direction==Direction.VENDOR_BUYS;}
    }
    public record Quote(long revision,String id,Direction direction,int requested,int accepted,long total){}
    public record View(String id,Direction direction,String sector,double marginal,int remaining,long volume,
                       double items,double currency,double hourlyDemand){}
    public static List<Good> defaults(){return List.of(
        new Good("bruzfactions:claimblock",Direction.VENDOR_SELLS,"territory",16,4,80,144,256,1),
        new Good("bruzfactions:large_claimblock",Direction.VENDOR_SELLS,"territory",480,120,2400,3600,1920,25),
        new Good("bruzterrain:prospector",Direction.VENDOR_SELLS,"exploration",80,16,400,14400,320,0),
        new Good("bruzeconomy:market_display",Direction.VENDOR_SELLS,"information",48,16,160,14400,256,0),
        new Good("tacz:glock_17",Direction.VENDOR_SELLS,"equipment",128,64,256,18000,512,0),
        new Good("tacz:ak47",Direction.VENDOR_SELLS,"equipment",320,192,800,28800,1280,0),
        resource("minecraft:iron_ingot","metals"),
        resource("minecraft:copper_ingot","metals"),
        resource("create:zinc_ingot","metals"),
        resource("create:brass_ingot","components"),
        resource("create:precision_mechanism","components"),
        resource("minecraft:wheat","agriculture"),
        resource("minecraft:carrot","agriculture"),
        resource("minecraft:coal","fuel"),
        resource("minecraft:glass","construction"),
        resource("minecraft:redstone","electrical"),
        resource("minecraft:gold_ingot","metals"),
        resource("minecraft:diamond","specialist"),
        resource("minecraft:paper","agriculture"),
        resource("minecraft:brick","construction"),
        resource("minecraft:blaze_powder","fuel"),
        resource("create:electron_tube","electrical"),
        resource("create:sturdy_sheet","components"),
        resource("create:andesite_alloy","construction"),
        resource("minecraft:quartz","specialist"));}
    // Only exclusive shop goods have independent price state. Procurement prices
    // are derived solely from the clearing ledger; no stored market price exists.
    private static final class Shop {
        final Good good;
        double price;
        Shop(Good g){good=g;price=g.base;}
        // Exclusive purchases travel up a capped exponential curve.
        double cost(int n){
            double distance=Math.min(n,good.depth*Math.log(good.max/price));
            return price*good.depth*Math.expm1(distance/good.depth)+(n-distance)*good.max;
        }
        void move(double units){
            price=Math.clamp(price*Math.exp(Math.min(50,units/good.depth)),good.min,good.max);
        }
    }
    private static final class Pool {
        final Good good;
        final Shop shop;
        long volume,version;
        Pool(Good g){good=g;shop=g.sell()?null:new Shop(g);}
        // The zero placeholder is retained for old snapshot compatibility.
        double price(){return shop==null?0:shop.price;}
        void restorePrice(double price)throws IOException{
            if(shop==null)Clearing.require(price==0);
            else shop.price=price;
        }
    }
    private final TreeMap<String,Pool> pools=new TreeMap<>();
    private double playerMinutes,recentIssued,recentBurned;
    private Policy policy;
    private Budget budget;
    public final Clearing ledger=new Clearing();
    private Map<String,Double> shares;
    private Spec pending;
    private record Spec(Policy policy,List<Good> goods,Budget budget){}
    public int partialTicks,partialActivity;
    public int remaining(){return (budget.interval-ledger.elapsed)*20-partialTicks;}
    public Budget policyBudget(){return budget;}
    public Map<String,Double> preview(Budget draft){return draft.effective(ledger.trends);}
    public Map<String,Double> shares(){return Collections.unmodifiableMap(shares);}
    void configure(Budget b){
        budget=b;
        shares=b.effective(ledger.trends);
    }
    private double weight(Pool p){return shares.get(p.good.id)*shares.get(p.good.sector.toLowerCase(Locale.ROOT));}
    private final long seed;
    private long baseline,period,revision,issued,burned;
    public Market(Policy p,Collection<Good> goods,long initial,long seed){
        if(initial<0||initial>MAX_STOCK||goods.size()>512)throw new IllegalArgumentException("stock/catalogue");
        policy=p;baseline=initial;this.seed=seed;
        for(Good g:goods){
            if(pools.put(g.id,new Pool(g))!=null)throw new IllegalArgumentException("duplicate "+g.id);

        }
        configure(new Budget(new Properties(),goods,p.dailyCap));
    }
    private long nextRevision(){
        revision=Math.incrementExact(revision);
        return revision;
    }
    public long money(){return Math.addExact(baseline,Math.subtractExact(issued(),burned));}
    public long budget(){return Math.subtractExact(Math.addExact(ledger.opening,ledger.allocated),ledger.issued);}
    public double playerHours(){return playerMinutes/60;}
    public double referencePrice(String id){
        Pool p=pools.get(id);
        return p.good.sell()?ledger.reserve(id)/(double)UNIT/(1.0+ledger.total(id)):p.shop.price;
    }
    public long hour(){return period/240;}
    public long issued(){return Math.addExact(issued,ledger.issued/UNIT);}
    public long burned(){return burned;}
    public void reconcile(long stock){
        if(stock<0||stock>MAX_STOCK)throw new IllegalArgumentException("stock");
        baseline=Math.subtractExact(stock,Math.subtractExact(issued(),burned));
        for(Pool p:pools.values())p.version=nextRevision();
    }
    /** Measured player-seconds in one 300-tick window. */
    public void tickQuarter(int seconds){
        if(seconds<0||seconds>1_500_000)throw new IllegalArgumentException("player seconds");
        period=Math.incrementExact(period);
        playerMinutes+=seconds/60d;
        ledger.accrue(budget,shares,seconds);
        budget.advance(ledger.trends,seed,period);
        shares=budget.effective(ledger.trends);
        ledger.elapsed+=15;
        boolean boundary=ledger.elapsed==budget.interval;
        if(boundary)recentIssued+=ledger.close()/(double)UNIT;
        double decay=Math.exp(-.25/policy.memoryMinutes);
        recentIssued*=decay;
        recentBurned*=decay;
        // When spurs accumulate, slow the fall in exclusive prices. When
        // spending outruns issuance, accelerate it. No change to actual funds.
        double imbalance=(recentIssued-recentBurned)/(1+recentIssued+recentBurned);
        for(Pool p:pools.values()){
            if(!p.good.sell()){
                double before=p.shop.price;
                p.shop.move(-seconds/60d*(1-policy.sinkResponse*imbalance)/p.good.intervalMinutes);
                if(p.shop.price==before)continue;
            }
            p.version=nextRevision();
        }
        if(boundary&&pending!=null)activate();
    }
    public void tickMinute(double active){
        if(!range(active,0,100000))throw new IllegalArgumentException("population");
        int seconds=(int)Math.round(active*60);
        for(int i=0;i<4;i++)tickQuarter((seconds+i)/4);
    }
    private long amount(Pool p,int n){return (long)Math.ceil(p.shop.cost(n));}
    /** Buy-side total is an estimate in microspurs. Shop totals are whole Spurs. */
    public Quote quote(String id,int count){
        Pool p=pools.get(id);
        if(p==null||count<1||count>MAX_ORDER)throw new IllegalArgumentException("order");
        if(p.good.sell()){
            long funds=ledger.reserve(id);
            boolean open=funds>0||budget.daily>0&&weight(p)>0;
            return new Quote(p.version,id,p.good.direction,count,open?count:0,
                Clearing.payout(funds,count,Math.addExact(ledger.total(id),count)));
        }
        long funds=Integer.MAX_VALUE;
        int lo=0,hi=count;

        long full=amount(p,count);
        if(full<=funds)return new Quote(p.version,id,p.good.direction,count,full>0?count:0,full);
        while(lo<hi){
            int mid=(lo+hi+1)/2;
            if(amount(p,mid)<=funds)lo=mid;else hi=mid-1;
        }
        long total=amount(p,lo);
        return new Quote(p.version,id,p.good.direction,count,total<=0?0:lo,total);
    }
    public void submit(UUID player,Quote q){
        if(player==null||q.direction!=Direction.VENDOR_BUYS||q.accepted<=0||!quote(q.id,q.requested).equals(q))
            throw new IllegalStateException("Invalid submission");
        Pool p=pools.get(q.id);
        p.volume=Math.addExact(p.volume,q.accepted);
        ledger.submit(q.id,player,q.accepted);
        p.version=nextRevision();
    }
    public void commit(Quote q,boolean allowPartial){
        if(q==null||q.direction!=Direction.VENDOR_SELLS||!quote(q.id,q.requested).equals(q)||q.accepted<=0||q.total<=0||(!allowPartial&&q.accepted!=q.requested))
            throw new IllegalStateException("Invalid or stale quote");
        Pool p=pools.get(q.id);
        long volume=Math.addExact(p.volume,q.accepted);
        if(q.total>money())throw new IllegalStateException("Estimated money stock too low");
        burned=Math.addExact(burned,q.total);
        recentBurned+=q.total;
        p.shop.move(q.accepted);
        p.volume=volume;p.version=nextRevision();
    }
    public List<View> views(){
        return pools.values().stream().map(p->new View(p.good.id,p.good.direction,p.good.sector,referencePrice(p.good.id),
            quote(p.good.id,MAX_ORDER).accepted,p.volume,p.good.sell()?ledger.total(p.good.id):p.good.depth,
            p.good.sell()?ledger.reserve(p.good.id)/(double)UNIT:p.good.depth*p.shop.price,
            p.good.sell()?weight(p)*budget.daily/24d/UNIT:0)).toList();
    }
    public void setPrice(String id,double price){
        Pool pool=pools.get(id);
        if(pool==null||pool.good.sell()||!range(price,pool.good.min,pool.good.max))
            throw new IllegalArgumentException("Only exclusive prices can be set within bounds");
        pool.shop.price=price;
        pool.version=nextRevision();
    }
    public List<Good> goods(){return pools.values().stream().map(p->p.good).toList();}
    private Spec current(){return new Spec(policy,goods(),budget);}
    public Market copy()throws IOException{
        var bytes=new ByteArrayOutputStream();
        write(new DataOutputStream(bytes));
        var in=new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()));
        in.readInt();
        return restore(in,null);
    }
    Market reconfigure(Policy next,List<Good> goods,Budget draft)throws IOException{
        new Market(next,goods,0,seed);
        for(Good g:goods){
            Pool old=pools.get(g.id);
            if(old!=null&&old.good.direction!=g.direction)throw new IllegalArgumentException("Direction reversal");
        }
        Market m=copy();
        m.pending=new Spec(next,goods,draft);
        return m;
    }
    private void activate(){
        var previous=new TreeMap<>(pools);
        pools.clear();
        for(Good g:pending.goods){
            Pool p=new Pool(g),old=previous.get(g.id);
            if(old!=null){
                p.volume=old.volume;
                if(!g.sell()&&g.base==old.good.base)p.shop.price=Math.clamp(old.shop.price,g.min,g.max);
            }
            p.version=nextRevision();
            pools.put(g.id,p);
        }
        policy=pending.policy;
        configure(pending.budget);
        pending=null;
    }
    private static void writeSpec(DataOutput out,Spec s)throws IOException{
        Policy p=s.policy;
        out.writeInt(p.dailyCap);out.writeInt(p.memoryMinutes);out.writeInt(p.reserveHours);
        out.writeInt(p.populationMinutes);out.writeDouble(p.sinkResponse);out.writeInt(p.stockHours);
        out.writeInt(s.goods.size());
        for(Good g:s.goods){
            out.writeUTF(g.id);out.writeUTF(g.direction.name());out.writeUTF(g.sector);
            for(double x:new double[]{g.base,g.min,g.max,g.intervalMinutes,g.depth})out.writeDouble(x);
            out.writeInt(g.chunkEquivalent);
        }
        out.writeInt(s.budget.settings.size());
        for(var e:s.budget.settings.entrySet()){out.writeUTF(e.getKey());out.writeUTF(e.getValue());}
    }
    private static Spec readSpec(DataInput in)throws IOException{
        Policy p=new Policy(in.readInt(),in.readInt(),in.readInt(),in.readInt(),in.readDouble(),in.readInt());
        List<Good> goods=new ArrayList<>();
        int count=Clearing.count(in);
        Clearing.require(count<=512);
        for(int i=0;i<count;i++)goods.add(new Good(in.readUTF(),Direction.valueOf(in.readUTF()),in.readUTF(),
            in.readDouble(),in.readDouble(),in.readDouble(),in.readDouble(),in.readDouble(),in.readInt()));
        Properties props=new Properties();
        for(int n=Clearing.count(in);n>0;n--)props.setProperty(in.readUTF(),in.readUTF());
        return new Spec(p,goods,new Budget(props,goods,p.dailyCap));
    }
    public void write(DataOutput out)throws IOException{
        out.writeInt(8);writeSpec(out,current());
        out.writeBoolean(pending!=null);
        if(pending!=null)writeSpec(out,pending);
        for(long v:new long[]{seed,baseline,period,revision,issued,burned})out.writeLong(v);
        for(double v:new double[]{playerMinutes,recentIssued,recentBurned})out.writeDouble(v);
        out.writeInt(partialTicks);out.writeInt(partialActivity);
        for(Pool p:pools.values()){
            out.writeDouble(p.price());out.writeLong(p.volume);out.writeLong(p.version);
        }
        ledger.write(out);
    }
    private static Market restore(DataInput in,Spec expected)throws IOException{

        Spec active=readSpec(in),next=in.readBoolean()?readSpec(in):null;
        Spec latest=next==null?active:next;
        if(expected!=null&&(!latest.policy.equals(expected.policy)||!new HashSet<>(latest.goods).equals(new HashSet<>(expected.goods))
            ||!latest.budget.settings.equals(expected.budget.settings)))throw new IOException("Restore matching settings and use reload");
        Market m=new Market(active.policy,active.goods,0,in.readLong());
        m.pending=next;
        m.baseline=in.readLong();m.period=Clearing.amount(in);m.revision=Clearing.amount(in);
        m.issued=Clearing.amount(in);m.burned=Clearing.amount(in);
        m.playerMinutes=in.readDouble();m.recentIssued=in.readDouble();m.recentBurned=in.readDouble();
        m.partialTicks=Clearing.count(in);m.partialActivity=Clearing.count(in);
        Clearing.require(m.partialTicks<300&&m.partialActivity<=m.partialTicks/20*100000);
        Set<String> resources=new HashSet<>();
        for(Pool p:m.pools.values()){
            p.restorePrice(in.readDouble());p.volume=Clearing.amount(in);p.version=Clearing.amount(in);
            if(p.good.sell())resources.add(p.good.id);
            Clearing.require(p.version<=m.revision&&(p.good.sell()?p.price()==0:range(p.price(),p.good.min,p.good.max)));
        }
        m.ledger.read(in,resources,active.budget.interval);
        m.configure(active.budget);
        Clearing.require(m.money()>=0&&range(m.playerMinutes,0,Double.MAX_VALUE)
            &&range(m.recentIssued,0,m.issued()+1d)&&range(m.recentBurned,0,m.burned));
        return m;
    }
    public static Market read(DataInput in,Policy policy,Collection<Good> goods)throws IOException{
        return read(in,policy,goods,new Budget(new Properties(),goods,policy.dailyCap));
    }
    static Market read(DataInput in,Policy policy,Collection<Good> goods,Budget budget)throws IOException{
        int v=in.readInt();
        if(v==7||v==8)return restore(in,new Spec(policy,List.copyOf(goods),budget));
        if(v<1||v>6)throw new IOException("Unknown schema");
        if(v==2||v==3)in.readBoolean();
        String saved=in.readUTF();
        if((v==6&&!saved.equals(policy.toString()))||
            (v>=3&&v<6&&!saved.startsWith("Policy[dailyCap="+policy.dailyCap+",")))
            throw new IOException("Policy changed. Restore config and use reload");
        Market m=new Market(policy,goods,0,in.readLong());
        m.configure(budget);
        m.baseline=in.readLong();m.period=in.readLong();m.revision=in.readLong();
        m.issued=in.readLong();m.burned=in.readLong();
        if(v<4&&in.readLong()<0)throw new IOException("Invalid old budget");
        if(m.period<0||m.revision<0||m.issued<0||m.burned<0||!range(m.money(),0,MAX_STOCK))throw new IOException("Invalid ledger");
        if(v<6)m.period=Math.multiplyExact(m.period,v<3?240:4);
        if(v<3){
            in.readLong();for(int i=0;i<6;i++)in.readDouble();in.readBoolean();
            for(int i=0;i<168;i++)in.readDouble();
            int count=in.readInt();
            if(count<1||count>512)throw new IOException("Old catalogue");
            for(int i=0;i<count;i++){
                String desc=in.readUTF();
                for(int j=0;j<7;j++)in.readLong();
                long volume=in.readLong();
                for(Pool p:m.pools.values())if(desc.startsWith("Good[id="+p.good.id+","))p.volume=volume;
                if(v==2)for(int n=in.readUnsignedByte();n>0;n--)in.readDouble();
            }
            return m;
        }
        if(v==3&&!range(in.readDouble(),0,1))throw new IOException("Invalid old carry");
        if(v>=5){
            double population=in.readDouble();m.playerMinutes=in.readDouble();
            if(!range(population,0,100000)||!Double.isFinite(m.playerMinutes)||m.playerMinutes<0)
                throw new IOException("Invalid player time");
        }
        if(v==6){
            m.recentIssued=in.readDouble();m.recentBurned=in.readDouble();
            double spending=in.readDouble();
            if(!range(spending,0,1)||!range(m.recentIssued,0,m.issued)||!range(m.recentBurned,0,m.burned))throw new IOException("Invalid flows");
        }
        if(in.readInt()!=m.pools.size())throw new IOException("Catalogue mismatch");
        for(Pool p:m.pools.values()){
            if(!in.readUTF().equals(p.good.toString()))throw new IOException("Pool settings changed. Restore config and use reload");
            double credit=0,supply=0;
            if(v==6){
                p.restorePrice(in.readDouble());credit=in.readDouble();supply=in.readDouble();
                p.volume=in.readLong();p.version=in.readLong();
            }else{
                double a=in.readDouble(),b=in.readDouble();
                for(int i=0;i<4;i++)in.readDouble();
                if(v>=4){
                    double oldCredit=in.readDouble();
                    if(v==5)credit=oldCredit;
                }
                p.volume=in.readLong();in.readLong();in.readInt();
                p.version=v==3?m.revision:in.readLong();
                double price=v==3?b/a/a:b;
                if(!range(price,p.good.min*.999999,p.good.max*1.000001))throw new IOException("Invalid legacy price");
                if(!p.good.sell())p.shop.price=Math.clamp(price,p.good.min,p.good.max);
            }
            if(p.volume<0||p.version<0||p.version>m.revision||!range(credit,0,MAX_STOCK)||
                !range(supply,0,p.volume)||(p.good.sell()?p.price()!=0:
                    credit!=0||supply!=0||!range(p.price(),p.good.min,p.good.max)))
                throw new IOException("Invalid pool");
            if(p.good.sell())m.ledger.migrate(p.good.id,credit);
        }
        return m;
    }
}
