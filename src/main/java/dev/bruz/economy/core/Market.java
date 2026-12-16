package dev.bruz.economy.core;

import java.io.*;
import java.util.*;

/** Server-thread independent exponential markets. Only commit and reconciliation change the money estimate. */
public final class Market {
    public static final int MAX_ORDER=4096;
    public static final long MAX_STOCK=1_000_000_000_000L;
    public enum Direction { VENDOR_BUYS, VENDOR_SELLS }
    static boolean range(double v,double lo,double hi){return Double.isFinite(v)&&v>=lo&&v<=hi;}
    public record Policy(int dailyCap,double fee,double cost,int trialMinutes,double step){
        public Policy {
            if(dailyCap<1||dailyCap>1000000||!range(fee,0,1)||!range(cost,0,1)||
               trialMinutes<1||trialMinutes>10080||!range(step,0,.3))throw new IllegalArgumentException("LP settings");
        }
    }
    public static final Policy DEFAULT=new Policy(240,.02,.0001,360,.08);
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
                       double items,double currency,double profit){}
    public record Events(int shortMin,int shortMax,double shortAmplitude,int longMin,int longMax,double longAmplitude) {
        public Events {
            if(shortMin<2 || shortMax<shortMin || shortMax>48 || longMin<48 || longMax<longMin ||
                    longMax>2160 || !range(shortAmplitude,0,.5) || !range(longAmplitude,0,.6))
                throw new IllegalArgumentException("Invalid demand disturbance bounds");
        }
    }
    private Events events=new Events(2,12,.25,72,336,.4);
    void configureEvents(Events settings){events=settings;}
    public static List<Good> defaults(){return List.of(
        new Good("bruzfactions:claimblock",Direction.VENDOR_SELLS,"territory",16,4,80,144,256,1),
        new Good("bruzfactions:large_claimblock",Direction.VENDOR_SELLS,"territory",480,120,2400,3600,1920,25),
        new Good("bruzterrain:prospector",Direction.VENDOR_SELLS,"exploration",80,16,400,14400,320,0),
        new Good("bruzeconomy:market_display",Direction.VENDOR_SELLS,"information",48,16,160,14400,256,0),
        new Good("tacz:glock_17",Direction.VENDOR_SELLS,"equipment",128,64,256,18000,512,0),
        new Good("tacz:ak47",Direction.VENDOR_SELLS,"equipment",320,192,800,28800,1280,0),
        new Good("minecraft:iron_ingot",Direction.VENDOR_BUYS,"metals",0.64,0.16,4.8,14.4,800,0),
        new Good("minecraft:copper_ingot",Direction.VENDOR_BUYS,"metals",0.48,0.16,3.2,18,640,0),
        new Good("create:zinc_ingot",Direction.VENDOR_BUYS,"metals",0.64,0.16,4.8,18,640,0),
        new Good("create:brass_ingot",Direction.VENDOR_BUYS,"components",1.28,0.16,9.6,36,320,0),
        new Good("create:precision_mechanism",Direction.VENDOR_BUYS,"components",4.8,0.32,28.8,180,256,0),
        new Good("minecraft:wheat",Direction.VENDOR_BUYS,"agriculture",0.32,0.16,2.4,14.4,800,0),
        new Good("minecraft:carrot",Direction.VENDOR_BUYS,"agriculture",0.32,0.16,2.4,18,640,0),
        new Good("minecraft:coal",Direction.VENDOR_BUYS,"fuel",0.48,0.16,3.2,18,640,0),
        new Good("minecraft:glass",Direction.VENDOR_BUYS,"construction",0.32,0.16,2.4,18,640,0),
        new Good("minecraft:redstone",Direction.VENDOR_BUYS,"electrical",0.48,0.16,4,24,480,0),
        new Good("minecraft:gold_ingot",Direction.VENDOR_BUYS,"metals",2.56,0.32,15.36,90,256,0),
        new Good("minecraft:diamond",Direction.VENDOR_BUYS,"specialist",5.12,0.64,32,240,256,0),
        new Good("minecraft:paper",Direction.VENDOR_BUYS,"agriculture",0.32,0.16,1.28,22.5,512,0),
        new Good("minecraft:brick",Direction.VENDOR_BUYS,"construction",0.48,0.16,2.4,22.5,512,0),
        new Good("minecraft:blaze_powder",Direction.VENDOR_BUYS,"fuel",0.8,0.16,3.84,30,384,0),
        new Good("create:electron_tube",Direction.VENDOR_BUYS,"electrical",1.92,0.32,11.52,60,256,0),
        new Good("create:sturdy_sheet",Direction.VENDOR_BUYS,"components",2.24,0.32,14.4,60,256,0),
        new Good("create:andesite_alloy",Direction.VENDOR_BUYS,"construction",0.8,0.16,4,22.5,512,0),
        new Good("minecraft:quartz",Direction.VENDOR_BUYS,"specialist",0.64,0.16,4.8,28.8,400,0));}
    // Price and depth are independent. No finite inventory or currency pot.
    private static final class Pool {
        final Good good;
        double depth,price,capital,profit,firstProfit,probe,credit;
        long volume,turnover,version;
        int elapsed;
        Pool(Good g){good=g;depth=g.depth;price=g.base;}
        double b(){return depth*price;}
        void scale(double factor){depth=Math.clamp(depth*factor,Math.max(16,good.depth/8),good.depth*8);}
        // Positive flow is buying pressure, negative flow is selling pressure.
        double nextPrice(double flow){
            if(flow==0)return price;
            double bound=flow>0?good.max:good.min, shift=flow/depth;
            if((flow>0&&shift>=Math.log(bound/price))||(flow<0&&shift<=Math.log(bound/price)))return bound;
            return Math.clamp(price*Math.exp(shift),good.min,good.max);
        }
        // Integral of the bounded exponential, continuing linearly at the price bound.
        double integral(int n,boolean sell){
            if(n==0)return 0;
            double bound=sell?good.min:good.max;
            double distance=Math.min(n,Math.max(0,depth*(sell?Math.log(price/bound):Math.log(bound/price))));
            double curved=distance==0?0:price*depth*(sell?-Math.expm1(-distance/depth):Math.expm1(distance/depth));
            return curved+(n-distance)*bound;
        }
        void observe(Policy policy,SplittableRandom random){
            capital+=2*b();
            if(++elapsed<policy.trialMinutes)return;
            profit=(policy.fee*turnover*1440-policy.cost*capital)/elapsed;
            turnover=0;capital=0;elapsed=0;
            if(policy.step==0)return;
            // Independent paired probes of absolute daily virtual profit.
            if(probe==0){
                firstProfit=profit;
                double before=depth;
                scale(Math.exp(random.nextBoolean()?policy.step:-policy.step));
                probe=Math.log(depth/before);
            }else{
                double direction=Math.signum(profit-firstProfit)*Math.signum(probe);
                scale(Math.exp(-probe+direction*policy.step*.5));
                probe=0;
            }
        }
        // Local soft monetary discipline. Debt attenuates only this item's future
        // artificial demand, never the accepted quantity or another item's depth.
        double demandMultiplier(Policy policy,int active){
            double target=(double)policy.dailyCap*active;
            credit=Math.min(target/4,credit+target/1440);
            return 1/(1+Math.max(0,-credit)/target);
        }
    }
    private final TreeMap<String,Pool> pools=new TreeMap<>();
    private final Policy policy;
    private final long seed;
    private long baseline,minute,revision,issued,burned;
    public Market(Policy p,Collection<Good> goods,long initial,long seed){
        if(initial<0||initial>MAX_STOCK||goods.size()>512)throw new IllegalArgumentException("stock/catalogue");
        policy=p;baseline=initial;this.seed=seed;
        for(Good g:goods)if(pools.put(g.id,new Pool(g))!=null)throw new IllegalArgumentException("duplicate "+g.id);
    }
    public long money(){return Math.addExact(baseline,Math.subtractExact(issued,burned));}
    /** Emergency ledger headroom, not a shared normal trading budget. */
    public long budget(){return MAX_STOCK-money();}
    public long hour(){return minute/60;}
    public long issued(){return issued;}
    public long burned(){return burned;}
    public void reconcile(long stock){
        if(stock<0||stock>MAX_STOCK)throw new IllegalArgumentException("stock");
        baseline=Math.subtractExact(stock,Math.subtractExact(issued,burned));
        for(Pool p:pools.values())p.version=++revision;
    }
    private double layer(String sector,int min,int max,double amplitude,long salt){
        var rng=new SplittableRandom(seed^sector.hashCode()^salt);
        long period=60L*rng.nextInt(min,max+1);
        double phase=(minute%period)/(double)period;
        double peak=new SplittableRandom(rng.nextLong()^(minute/period)).nextDouble()*2-1;
        return 1+amplitude*peak*(1-Math.abs(2*phase-1));
    }
    // Sum independent Poisson increments. Counts beyond a price bound are immaterial.
    static int poisson(double mean,int limit,SplittableRandom random){
        int count=0;
        while(mean>0 && count<limit){
            double part=Math.min(30,mean),threshold=Math.exp(-part),product=1;
            mean-=part;
            while(count<limit && (product*=random.nextDouble())>threshold)count++;
        }
        return count;
    }
    public void tickMinute(int active){
        if(active<0||active>100000)throw new IllegalArgumentException("population");
        minute++;
        if(active==0)return;
        for(Pool p:pools.values()){
            Good g=p.good;
            double rate=active/g.intervalMinutes*layer(g.sector,events.shortMin(),events.shortMax(),events.shortAmplitude(),23)
                *layer(g.sector,events.longMin(),events.longMax(),events.longAmplitude(),81);
            if(g.sell())rate*=p.demandMultiplier(policy,active);
            var random=new SplittableRandom(seed+minute*0x9e3779b97f4a7c15L+g.id.hashCode());
            double oldPrice=p.price,oldDepth=p.depth;
            double distance=p.depth*(g.sell()?Math.log(g.max/p.price):Math.log(p.price/g.min));
            int n=poisson(rate,(int)Math.min(Integer.MAX_VALUE,Math.ceil(Math.max(0,distance))),random);
            p.price=p.nextPrice(g.sell()?n:-n);
            p.observe(policy,new SplittableRandom(seed^minute*0x632be59bd9b4e019L^g.id.hashCode()));
            if(p.price!=oldPrice||p.depth!=oldDepth)p.version=++revision;
        }
    }
    private static long amount(Pool p,int n){
        double total=p.integral(n,p.good.sell());
        return p.good.sell()?(long)Math.floor(total):(long)Math.ceil(total);
    }
    public Quote quote(String id,int count){
        Pool p=pools.get(id);
        if(p==null||count<1||count>MAX_ORDER)throw new IllegalArgumentException("order");
        // Only integer settlement and emergency headroom may reduce fills, never depth or price bounds.
        long funds=p.good.sell()?Math.min(budget(),Integer.MAX_VALUE):Integer.MAX_VALUE;
        int lo=0,hi=count;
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
        long volume=Math.addExact(p.volume,q.accepted),turnover=Math.addExact(p.turnover,q.total);
        if(p.good.sell()){
            issued=Math.addExact(issued,q.total);
            p.credit=Math.max(-MAX_STOCK,p.credit-q.total);
        }else{
            if(q.total>money())throw new IllegalStateException("Estimated money stock too low");
            burned=Math.addExact(burned,q.total);
        }
        p.price=p.nextPrice(p.good.sell()?-q.accepted:q.accepted);
        p.volume=volume;p.turnover=turnover;p.version=++revision;
    }
    public List<View> views(){
        // Compatibility fields items/currency mean depth and price*depth, not stock.
        return pools.values().stream().map(p->new View(p.good.id,p.good.direction,p.good.sector,p.price,
            quote(p.good.id,MAX_ORDER).accepted,p.volume,p.depth,p.b(),p.profit)).toList();
    }
    public void setPrice(String id,double price){
        Pool pool=pools.get(id);
        if(pool==null||!range(price,pool.good.min,pool.good.max))throw new IllegalArgumentException("Outside price bounds");
        pool.price=price;
        pool.capital=pool.turnover=pool.elapsed=0;
        pool.firstProfit=pool.probe=pool.profit=0;
        pool.version=++revision;
    }
    public Market reconfigure(Policy next,List<Good> goods){
        Market m=new Market(next,goods,0,seed);
        m.baseline=baseline;m.minute=minute;m.revision=revision;m.issued=issued;m.burned=burned;m.events=events;
        for(Pool p:m.pools.values()){
            p.version=++m.revision;
            Pool old=pools.get(p.good.id);
            if(old==null)continue;
            if(old.good.direction!=p.good.direction)throw new IllegalArgumentException("Direction reversal");
            p.volume=old.volume;p.credit=old.credit;
            if(p.good.base==old.good.base){
                p.price=Math.clamp(old.price,p.good.min,p.good.max);
                p.depth=old.depth;
                if(p.good.depth!=old.good.depth)p.scale(p.good.depth/old.good.depth);
                if(p.good.equals(old.good)&&next.equals(policy)){
                    p.capital=old.capital;p.turnover=old.turnover;p.elapsed=old.elapsed;
                    p.firstProfit=old.firstProfit;p.probe=old.probe;p.profit=old.profit;
                    p.version=old.version;
                }
            }
        }
        return m;
    }
    public void write(DataOutput out)throws IOException{
        out.writeInt(4);out.writeUTF(policy.toString());
        for(long v:new long[]{seed,baseline,minute,revision,issued,burned})out.writeLong(v);
        out.writeInt(pools.size());
        for(Pool p:pools.values()){
            out.writeUTF(p.good.toString());
            for(double v:new double[]{p.depth,p.price,p.capital,p.profit,p.firstProfit,p.probe,p.credit})out.writeDouble(v);
            out.writeLong(p.volume);out.writeLong(p.turnover);out.writeInt(p.elapsed);out.writeLong(p.version);
        }
    }
    public static Market read(DataInput in,Policy policy,Collection<Good> goods)throws IOException{
        int v=in.readInt();
        if(v<1||v>4)throw new IOException("Unknown schema");
        if(v==2||v==3)in.readBoolean();
        String saved=in.readUTF();
        if(v>=3&&!saved.equals(policy.toString()))throw new IOException("Policy changed. Restore config and use reload");
        Market m=new Market(policy,goods,0,in.readLong());
        m.baseline=in.readLong();m.minute=in.readLong();m.revision=in.readLong();
        m.issued=in.readLong();m.burned=in.readLong();
        if(v<4&&in.readLong()<0)throw new IOException("Invalid old budget");
        if(m.minute<0||m.revision<0||m.issued<0||m.burned<0||!range(m.money(),0,MAX_STOCK))throw new IOException("Invalid ledger");
        if(v<3){
            m.minute=Math.multiplyExact(m.minute,60);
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
        if(in.readInt()!=m.pools.size())throw new IOException("Catalogue mismatch");
        for(Pool p:m.pools.values()){
            if(!in.readUTF().equals(p.good.toString()))throw new IOException("Pool settings changed. Restore config and use reload");
            double a=in.readDouble(),b=in.readDouble();
            p.capital=in.readDouble();p.profit=in.readDouble();p.firstProfit=in.readDouble();p.probe=in.readDouble();
            if(v==4)p.credit=in.readDouble();
            p.volume=in.readLong();p.turnover=in.readLong();p.elapsed=in.readInt();
            if(v==3){
                // Preserve marginal price and local log-price sensitivity, before safety clamping.
                p.depth=a/2;p.price=b/a/a;p.version=m.revision;
                if(!range(a,.000001,1e10)||!range(p.price,p.good.min*.999999,p.good.max*1.000001))
                    throw new IOException("Invalid old pool");
                p.price=Math.clamp(p.price,p.good.min,p.good.max);p.scale(1);
                p.capital=p.profit=p.firstProfit=p.probe=0;p.turnover=0;p.elapsed=0;
            }else{
                p.depth=a;p.price=b;p.version=in.readLong();
            }
            if(!range(p.depth,16,8_000_000)||!range(p.price,p.good.min,p.good.max)||
                !Double.isFinite(p.capital+p.profit+p.firstProfit+p.probe+p.credit)||p.capital<0||
                p.credit < -MAX_STOCK||p.volume<0||p.turnover<0||p.elapsed<0||p.elapsed>=policy.trialMinutes||
                p.version<0||p.version>m.revision)throw new IOException("Invalid pool");
        }
        return m;
    }
}
