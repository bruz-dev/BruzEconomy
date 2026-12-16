package dev.bruz.economy.core;

import java.io.*;
import java.util.*;

/** Server-authoritative quotes with hard, active-player-funded procurement reserves. */
public final class Market {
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
        // Legacy fields are only used by the exclusive shop.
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
    // Procurement credit is real issuance authority, not virtual liquidity.
    private static final class Pool {
        final Good good;
        double price,credit,supply;
        long volume,version;
        Pool(Good g){good=g;price=g.sell()?0:g.base;}
        // Exclusive purchases travel up a capped exponential curve.
        double cost(int n){
            double distance=Math.min(n,good.depth*Math.log(good.max/price));
            return price*good.depth*Math.expm1(distance/good.depth)+(n-distance)*good.max;
        }
        void move(double units){
            price=Math.clamp(price*Math.exp(Math.min(50,units/good.depth)),good.min,good.max);
        }
    }
    private final TreeMap<String,Pool> pools=new TreeMap<>();
    private final TreeMap<String,Integer> sectors=new TreeMap<>();
    private double spending=1;
    private double population,playerMinutes,recentIssued,recentBurned;
    private final Policy policy;
    private final long seed;
    private long baseline,period,revision,issued,burned;
    public Market(Policy p,Collection<Good> goods,long initial,long seed){
        if(initial<0||initial>MAX_STOCK||goods.size()>512)throw new IllegalArgumentException("stock/catalogue");
        policy=p;baseline=initial;this.seed=seed;
        for(Good g:goods){
            if(pools.put(g.id,new Pool(g))!=null)throw new IllegalArgumentException("duplicate "+g.id);
            if(g.sell())sectors.merge(g.sector.toLowerCase(Locale.ROOT),1,Integer::sum);
        }
    }
    public long money(){return Math.addExact(baseline,Math.subtractExact(issued,burned));}
    /** Available earned purchasing authority, subject to emergency ledger headroom. */
    public long budget(){
        return Math.min(MAX_STOCK-money(),(long)Math.floor(pools.values().stream()
            .filter(p->p.good.sell()).mapToDouble(p->p.credit).sum()));
    }
    public double playerHours(){return playerMinutes/60;}
    public double referencePrice(String id){Pool p=pools.get(id);return p.good.sell()?reference(p):p.price;}
    private double share(Pool p){
        return (double)policy.dailyCap/(sectors.size()*sectors.get(p.good.sector.toLowerCase(Locale.ROOT)));
    }
    // Memory is an exponential time constant. One prior unit keeps an idle
    // market finite without attributing any particular rarity to its goods.
    private double demand(Pool p){return spending*share(p)*population*policy.memoryMinutes/1440;}
    private double reference(Pool p){return demand(p)/(1+p.supply);}
    private static final double BUFFER=2; // Absolute spurs, independent of the demand target.
    private double marginal(Pool p){
        return p.good.sell()?reference(p)*Math.min(1,p.credit/BUFFER):p.price;
    }
    private double procurementTotal(Pool p,int n){
        // Integrate D/(1+S+q). Below BUFFER solve dC/d(raw)=-C/BUFFER.
        double raw=demand(p)*Math.log1p(n/(1+p.supply));
        double full=Math.min(raw,Math.max(0,p.credit-BUFFER));
        return Math.min(p.credit,full-(p.credit-full)*Math.expm1(-(raw-full)/BUFFER));
    }
    public long hour(){return period/240;}
    public double spendingFraction(){return spending;}
    public long issued(){return issued;}
    public long burned(){return burned;}
    public void reconcile(long stock){
        if(stock<0||stock>MAX_STOCK)throw new IllegalArgumentException("stock");
        baseline=Math.subtractExact(stock,Math.subtractExact(issued,burned));
        for(Pool p:pools.values())p.version=++revision;
    }
    /** Measured player-seconds in one 300-tick window. */
    public void tickQuarter(int seconds){
        if(seconds<0||seconds>1_500_000)throw new IllegalArgumentException("player seconds");
        advance(seconds/15.0,.25);
    }
    public void tickMinute(double active){advance(active,1);}
    private void advance(double active,double minutes){
        if(!range(active,0,100000))throw new IllegalArgumentException("population");
        period+=(long)(minutes*4);
        if(active==0)return;
        playerMinutes+=active*minutes;
        double alpha=-Math.expm1(-minutes/policy.populationMinutes);
        population=population==0?active:population+alpha*(active-population);
        double decay=Math.exp(-minutes/policy.memoryMinutes);
        // Smooth the spending target separately from activity-funded credit.
        // Sample once per window so splitting a sale never changes the factor.
        double targetStock=policy.dailyCap*Math.max(1,population)*policy.stockHours/24;
        double ratio=policy.stockHours==0?1:Math.min(1,targetStock/Math.max(1,money()));
        spending+=(1-decay)*(ratio*ratio-spending);
        recentIssued*=decay;
        recentBurned*=decay;
        // When spurs accumulate, slow the fall in exclusive prices. When
        // spending outruns issuance, accelerate it. No change to actual funds.
        double imbalance=(recentIssued-recentBurned)/(1+recentIssued+recentBurned);
        for(Pool p:pools.values()){
            if(p.good.sell()){
                double rate=share(p)/1440;
                double capacity=Math.max(4,rate*Math.max(1,population)*60*policy.reserveHours);
                p.credit+=Math.min(rate*active*minutes,Math.max(0,capacity-p.credit));
                p.supply*=decay;
            }else{
                double before=p.price;
                p.move(-active*minutes*(1-policy.sinkResponse*imbalance)/p.good.intervalMinutes);
                if(p.price==before)continue;
            }
            p.version=++revision;
        }
    }
    private long amount(Pool p,int n){
        double total=p.good.sell()?procurementTotal(p,n):p.cost(n);
        return p.good.sell()?(long)Math.floor(total):(long)Math.ceil(total);
    }
    public Quote quote(String id,int count){
        Pool p=pools.get(id);
        if(p==null||count<1||count>MAX_ORDER)throw new IllegalArgumentException("order");
        // No order can exceed earned item credit or global ledger headroom.
        long funds=p.good.sell()?Math.min(Math.min((long)Math.floor(p.credit),MAX_STOCK-money()),Integer.MAX_VALUE):Integer.MAX_VALUE;
        int lo=0,hi=count;
        if(funds==0)return new Quote(p.version,id,p.good.direction,count,0,0);
        long full=amount(p,count);
        if(full<=funds)return new Quote(p.version,id,p.good.direction,count,full>0?count:0,full);
        while(lo<hi){
            int mid=(lo+hi+1)/2;
            if(amount(p,mid)<=funds)lo=mid;else hi=mid-1;
        }
        long total=amount(p,lo);
        return new Quote(p.version,id,p.good.direction,count,total<=0?0:lo,total);
    }
    public void commit(Quote q,boolean allowPartial){
        if(q==null||!quote(q.id,q.requested).equals(q)||q.accepted<=0||q.total<=0||(!allowPartial&&q.accepted!=q.requested))
            throw new IllegalStateException("Invalid or stale quote");
        Pool p=pools.get(q.id);
        long volume=Math.addExact(p.volume,q.accepted);
        if(p.good.sell()){
            issued=Math.addExact(issued,q.total);
            p.credit-=q.total;
            p.supply+=q.accepted;
            recentIssued+=q.total;
        }else{
            if(q.total>money())throw new IllegalStateException("Estimated money stock too low");
            burned=Math.addExact(burned,q.total);
            recentBurned+=q.total;
            p.move(q.accepted);
        }
        p.volume=volume;p.version=++revision;
    }
    public List<View> views(){
        return pools.values().stream().map(p->new View(p.good.id,p.good.direction,p.good.sector,marginal(p),
            quote(p.good.id,MAX_ORDER).accepted,p.volume,p.good.sell()?p.supply:p.good.depth,
            p.good.sell()?p.credit:p.good.depth*p.price,p.good.sell()?demand(p)*60/policy.memoryMinutes:0)).toList();
    }
    public void setPrice(String id,double price){
        Pool pool=pools.get(id);
        if(pool==null||pool.good.sell()||!range(price,pool.good.min,pool.good.max))
            throw new IllegalArgumentException("Only exclusive prices can be set within bounds");
        pool.price=price;
        pool.version=++revision;
    }
    public Market reconfigure(Policy next,List<Good> goods){
        Market m=new Market(next,goods,0,seed);
        m.baseline=baseline;m.period=period;m.revision=revision;m.issued=issued;m.burned=burned;m.recentIssued=recentIssued;m.recentBurned=recentBurned;
        m.spending=next.stockHours==0?1:spending;
        m.population=population;m.playerMinutes=playerMinutes;
        for(Pool p:m.pools.values()){
            p.version=++m.revision;
            Pool old=pools.get(p.good.id);
            if(old==null)continue;
            if(old.good.direction!=p.good.direction)throw new IllegalArgumentException("Direction reversal");
            p.volume=old.volume;p.credit=old.credit;
            p.supply=old.supply;
            if(!p.good.sell()&&p.good.base==old.good.base)p.price=Math.clamp(old.price,p.good.min,p.good.max);
        }
        return m;
    }
    public void write(DataOutput out)throws IOException{
        out.writeInt(6);out.writeUTF(policy.toString());
        for(long v:new long[]{seed,baseline,period,revision,issued,burned})out.writeLong(v);
        for(double v:new double[]{population,playerMinutes,recentIssued,recentBurned,spending})out.writeDouble(v);
        out.writeInt(pools.size());
        for(Pool p:pools.values()){
            out.writeUTF(p.good.toString());
            out.writeDouble(p.price);out.writeDouble(p.credit);out.writeDouble(p.supply);
            out.writeLong(p.volume);out.writeLong(p.version);
        }
    }
    public static Market read(DataInput in,Policy policy,Collection<Good> goods)throws IOException{
        int v=in.readInt();
        if(v<1||v>6)throw new IOException("Unknown schema");
        if(v==2||v==3)in.readBoolean();
        String saved=in.readUTF();
        if((v==6&&!saved.equals(policy.toString()))||
            (v>=3&&v<6&&!saved.startsWith("Policy[dailyCap="+policy.dailyCap+",")))
            throw new IOException("Policy changed. Restore config and use reload");
        Market m=new Market(policy,goods,0,in.readLong());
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
            m.population=in.readDouble();m.playerMinutes=in.readDouble();
            if(!range(m.population,0,100000)||!Double.isFinite(m.playerMinutes)||m.playerMinutes<0)
                throw new IOException("Invalid player time");
        }
        if(v==6){
            m.recentIssued=in.readDouble();m.recentBurned=in.readDouble();
            m.spending=in.readDouble();
            if(!range(m.spending,0,1)||!range(m.recentIssued,0,m.issued)||!range(m.recentBurned,0,m.burned))throw new IOException("Invalid flows");
        }
        if(in.readInt()!=m.pools.size())throw new IOException("Catalogue mismatch");
        for(Pool p:m.pools.values()){
            if(!in.readUTF().equals(p.good.toString()))throw new IOException("Pool settings changed. Restore config and use reload");
            if(v==6){
                p.price=in.readDouble();p.credit=in.readDouble();p.supply=in.readDouble();
                p.volume=in.readLong();p.version=in.readLong();
            }else{
                double a=in.readDouble(),b=in.readDouble();
                for(int i=0;i<4;i++)in.readDouble();
                if(v>=4){
                    double credit=in.readDouble();
                    if(v==5)p.credit=credit;
                }
                p.volume=in.readLong();in.readLong();in.readInt();
                p.version=v==3?m.revision:in.readLong();
                double price=v==3?b/a/a:b;
                if(!range(price,p.good.min*.999999,p.good.max*1.000001))throw new IOException("Invalid legacy price");
                if(!p.good.sell())p.price=Math.clamp(price,p.good.min,p.good.max);
            }
            if(p.volume<0||p.version<0||p.version>m.revision||!range(p.credit,0,MAX_STOCK)||
                !range(p.supply,0,p.volume)||(p.good.sell()?p.price!=0:
                    p.credit!=0||p.supply!=0||!range(p.price,p.good.min,p.good.max)))
                throw new IOException("Invalid pool");
        }
        return m;
    }
}
