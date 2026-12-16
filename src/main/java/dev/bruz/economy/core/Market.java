package dev.bruz.economy.core;

import java.io.*;
import java.util.*;

/** Server-authoritative quotes with hard, active-player-funded procurement reserves. */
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
    // Procurement credit is real issuance authority, not virtual liquidity.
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
    }
    private final TreeMap<String,Pool> pools=new TreeMap<>();
    private final TreeMap<String,Integer> sectors=new TreeMap<>();
    private double population,playerMinutes;
    private final Policy policy;
    private final long seed;
    private long baseline,minute,revision,issued,burned;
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
    public double referencePrice(String id){return pools.get(id).price;}
    private double share(Pool p){
        return (double)policy.dailyCap/(sectors.size()*sectors.get(p.good.sector.toLowerCase(Locale.ROOT)));
    }
    // Six hours of smoothed population demand as target; twice target as capacity.
    private double reserve(Pool p){return Math.max(2,share(p)*Math.max(1,population)/4);}
    private double marginal(Pool p){
        return p.good.sell()?p.price*Math.min(1,p.credit/reserve(p)):p.price;
    }
    /** Integrate both the item price curve and falling reserve pressure.
     * Below target, marginal payout is proportional to remaining credit. */
    private double procurementTotal(Pool p,int n){
        double raw=p.integral(n,true),r=reserve(p);
        double full=Math.min(raw,Math.max(0,p.credit-r));
        double remaining=p.credit-full;
        return Math.min(p.credit,full-remaining*Math.expm1(-(raw-full)/r));
    }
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
    /** active is summed non-AFK player-minutes in this minute, including fractions. */
    public void tickMinute(double active){
        if(!range(active,0,100000))throw new IllegalArgumentException("population");
        minute++;playerMinutes+=active;
        if(active==0)return;
        population=population==0?active:population+(active-population)/60;
        for(Pool p:pools.values()){
            Good g=p.good;
            double rate=active/g.intervalMinutes;
            double oldPrice=p.price,oldDepth=p.depth;
            if(g.sell()){
                double r=reserve(p);
                // A falling population never confiscates existing reserves.
                p.credit+=Math.min(share(p)*active/1440,Math.max(0,2*r-p.credit));
                double pressure=Math.clamp(p.credit/r-1,-1,1);
                p.price=p.nextPrice(rate*pressure);
                p.version=++revision;
            }else{
                rate*=layer(g.sector,events.shortMin(),events.shortMax(),events.shortAmplitude(),23)
                    *layer(g.sector,events.longMin(),events.longMax(),events.longAmplitude(),81);
                var random=new SplittableRandom(seed+minute*0x9e3779b97f4a7c15L+g.id.hashCode());
                double distance=p.depth*Math.log(p.price/g.min);
                int n=poisson(rate,(int)Math.min(Integer.MAX_VALUE,Math.ceil(Math.max(0,distance))),random);
                p.price=p.nextPrice(-n);
                p.observe(policy,new SplittableRandom(seed^minute*0x632be59bd9b4e019L^g.id.hashCode()));
                if(p.price!=oldPrice||p.depth!=oldDepth)p.version=++revision;
            }
        }
    }
    private long amount(Pool p,int n){
        double total=p.good.sell()?procurementTotal(p,n):p.integral(n,false);
        return p.good.sell()?(long)Math.floor(total):(long)Math.ceil(total);
    }
    public Quote quote(String id,int count){
        Pool p=pools.get(id);
        if(p==null||count<1||count>MAX_ORDER)throw new IllegalArgumentException("order");
        // No order can exceed earned item credit or global ledger headroom.
        long funds=p.good.sell()?Math.min(Math.min((long)Math.floor(p.credit),MAX_STOCK-money()),Integer.MAX_VALUE):Integer.MAX_VALUE;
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
            p.credit-=q.total;
        }else{
            if(q.total>money())throw new IllegalStateException("Estimated money stock too low");
            burned=Math.addExact(burned,q.total);
        }
        p.price=p.nextPrice(p.good.sell()?-q.accepted:q.accepted);
        p.volume=volume;p.turnover=turnover;p.version=++revision;
    }
    public List<View> views(){
        // items is depth; currency is procurement credit or exclusive virtual capital.
        return pools.values().stream().map(p->new View(p.good.id,p.good.direction,p.good.sector,marginal(p),
            quote(p.good.id,MAX_ORDER).accepted,p.volume,p.depth,p.good.sell()?p.credit:p.b(),p.profit)).toList();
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
        m.population=population;m.playerMinutes=playerMinutes;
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
                    // Keep the new revision: category allocation may have changed.
                }
            }
        }
        return m;
    }
    public void write(DataOutput out)throws IOException{
        out.writeInt(5);out.writeUTF(policy.toString());
        for(long v:new long[]{seed,baseline,minute,revision,issued,burned})out.writeLong(v);
        out.writeDouble(population);out.writeDouble(playerMinutes);
        out.writeInt(pools.size());
        for(Pool p:pools.values()){
            out.writeUTF(p.good.toString());
            for(double v:new double[]{p.depth,p.price,p.capital,p.profit,p.firstProfit,p.probe,p.credit})out.writeDouble(v);
            out.writeLong(p.volume);out.writeLong(p.turnover);out.writeInt(p.elapsed);out.writeLong(p.version);
        }
    }
    public static Market read(DataInput in,Policy policy,Collection<Good> goods)throws IOException{
        int v=in.readInt();
        if(v<1||v>5)throw new IOException("Unknown schema");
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
        if(v==5){
            m.population=in.readDouble();m.playerMinutes=in.readDouble();
            if(!range(m.population,0,100000)||!Double.isFinite(m.playerMinutes)||m.playerMinutes<0)
                throw new IOException("Invalid player time");
        }
        if(in.readInt()!=m.pools.size())throw new IOException("Catalogue mismatch");
        for(Pool p:m.pools.values()){
            if(!in.readUTF().equals(p.good.toString()))throw new IOException("Pool settings changed. Restore config and use reload");
            double a=in.readDouble(),b=in.readDouble();
            p.capital=in.readDouble();p.profit=in.readDouble();p.firstProfit=in.readDouble();p.probe=in.readDouble();
            if(v>=4)p.credit=in.readDouble();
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
                p.credit < (v==5?0:-MAX_STOCK)||p.credit>MAX_STOCK||p.volume<0||p.turnover<0||p.elapsed<0||p.elapsed>=policy.trialMinutes||
                p.version<0||p.version>m.revision)throw new IOException("Invalid pool");
            // Old virtual credit and debt are not earned funds.
            if(v<5){p.credit=0;if(p.good.sell()){p.depth=p.good.depth;p.capital=p.profit=p.firstProfit=p.probe=0;p.turnover=0;p.elapsed=0;}}
            else if(!p.good.sell()&&p.credit!=0)throw new IOException("Unexpected exclusive reserve");
        }
        return m;
    }
}
