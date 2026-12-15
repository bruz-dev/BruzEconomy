package dev.bruz.economy.core;

import java.io.*;
import java.util.*;

/** Server-global policy state. No player accounts or Minecraft dependencies. Monetary values are spurs. */
public final class Market {
    public static final int MAX_ORDER = 4096;
    public static final long MAX_STOCK = 1_000_000_000_000L;
    public enum Direction { VENDOR_BUYS, VENDOR_SELLS }
    public record Good(String id, Direction direction, String sector, int base, int min, int max,
                       double unitsPerDay, double weight, int chunkEquivalent, boolean stable) {
        public Good {
            Objects.requireNonNull(id); Objects.requireNonNull(direction); Objects.requireNonNull(sector);
            if (!id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+") || sector.isBlank() || min<1 || min>base || base>max || max>1_000_000 ||
                !Double.isFinite(unitsPerDay) || unitsPerDay<0 || unitsPerDay>100_000 || !Double.isFinite(weight) || weight<=0 || weight>1000 || chunkEquivalent<0 || chunkEquivalent>25 ||
                (direction==Direction.VENDOR_BUYS && (unitsPerDay<=0 || chunkEquivalent!=0))) throw new IllegalArgumentException("invalid good: "+id);
        }
    }
    public record Policy(int moneyPerParticipant, int dailyCap, double correction, double decay, double sensitivity, double maxChange, double technology, double access, double territoryTarget) {
        public Policy {
            if(moneyPerParticipant<1 || moneyPerParticipant>1_000_000 || dailyCap<1 || dailyCap>1_000_000 ||
               !range(correction,0,1) || !range(decay,0.01,10) || !range(sensitivity,0,1) || !range(maxChange,0,0.2) ||
               !range(technology,0.5,4) || !range(access,0.5,2) || !range(territoryTarget,0,100)) throw new IllegalArgumentException("invalid policy");
        }
    }
    private static boolean range(double x,double lo,double hi){return Double.isFinite(x)&&x>=lo&&x<=hi;}
    public static final Policy DEFAULT = new Policy(5000,1500,.1,2,.2,.1,1,1,10);
    private static final class Entry {
        final Good good; double price, flow, saturation, demand=1, carry; long q, budget, volume;
        Entry(Good g){good=g;price=g.base;}
    }
    public record Quote(long revision, String id, Direction direction, int requested, int accepted, long total) {}
    public record View(String id, Direction direction, double reference, double marginal, long remaining, long budget, long volume, double demand) {}
    private final Policy policy;
    private final TreeMap<String,Entry> entries=new TreeMap<>();
    private final double[] activity=new double[168];
    private final long seed, baseline;
    private long hour, revision, issued, burned, budget, hourlyBurn;
    private double population, epi, sinks, rate, carry, territoryFlow;
    private boolean territorySaturated=true; // no reliable capacity observation: never discount territory automatically
    public Market(Policy p, Collection<Good> goods,long baseline,long seed){
        policy=Objects.requireNonNull(p);this.seed=seed;this.baseline=baseline;
        if(baseline<0||baseline>MAX_STOCK||goods.isEmpty()||goods.size()>512)throw new IllegalArgumentException("baseline/catalogue");
        for(Good g:goods)if(entries.putIfAbsent(g.id,new Entry(g))!=null)throw new IllegalArgumentException("duplicate "+g.id);
    }
    public static List<Good> defaults(){return List.of(
        new Good("bruzfactions:claimblock",Direction.VENDOR_SELLS,"territory",100,25,500,0,1,1,false),
        new Good("bruzfactions:large_claimblock",Direction.VENDOR_SELLS,"territory",2000,500,10000,0,1,25,false),
        new Good("bruzterrain:prospector",Direction.VENDOR_SELLS,"exploration",500,100,2500,.1,1,0,true),
        new Good("bruzeconomy:market_display",Direction.VENDOR_SELLS,"information",300,100,1000,.1,1,0,true),
        new Good("minecraft:iron_ingot",Direction.VENDOR_BUYS,"metals",4,1,30,100,2,0,false),
        new Good("minecraft:copper_ingot",Direction.VENDOR_BUYS,"metals",3,1,20,80,1,0,false),
        new Good("create:zinc_ingot",Direction.VENDOR_BUYS,"metals",4,1,30,80,1,0,false),
        new Good("create:brass_ingot",Direction.VENDOR_BUYS,"components",8,1,60,40,2,0,false),
        new Good("create:precision_mechanism",Direction.VENDOR_BUYS,"components",30,2,180,8,1,0,false),
        new Good("minecraft:wheat",Direction.VENDOR_BUYS,"agriculture",2,1,15,100,2,0,false),
        new Good("minecraft:carrot",Direction.VENDOR_BUYS,"agriculture",2,1,15,80,1,0,false),
        new Good("minecraft:coal",Direction.VENDOR_BUYS,"fuel",3,1,20,80,2,0,false),
        new Good("minecraft:glass",Direction.VENDOR_BUYS,"construction",2,1,15,80,2,0,false),
        new Good("minecraft:redstone",Direction.VENDOR_BUYS,"electrical",3,1,25,60,2,0,false),
        new Good("minecraft:quartz",Direction.VENDOR_BUYS,"specialist",4,1,30,50,1,0,false));}
    public synchronized long money(){return Math.addExact(baseline,Math.subtractExact(issued,burned));}
    public synchronized long issued(){return issued;}
    public synchronized long burned(){return burned;}
    public synchronized long budget(){return budget;}
    public synchronized long hour(){return hour;}
    public synchronized double epi(){return epi;}
    public synchronized double target(){return policy.moneyPerParticipant*epi;}
    public synchronized void territorySaturated(boolean unknownOrFull){territorySaturated=unknownOrFull;}
    // A replayable sector-correlated triangular disturbance. Randomized period and amplitude per sector/layer.
    private long mix(long z){z=(z^(z>>>30))*0xbf58476d1ce4e5b9L;z=(z^(z>>>27))*0x94d049bb133111ebL;return z^(z>>>31);}
    private double layer(String sector,int min,int span,double amplitude,long salt){
        long key=mix(seed^sector.hashCode()^salt);int period=min+(int)Math.floorMod(key,span);
        long cycle=hour/period;double phase=(hour%period)/(double)period;
        double a=((mix(key^cycle)>>>11)*0x1.0p-53*2-1)*amplitude;
        return 1+a*(1-Math.abs(2*phase-1));
    }
    private double disturbance(Entry e){return layer(e.good.sector,72,265,.4,23)*layer(e.good.sector,1,12,.25,81);}
    private static double clamp(double x,double lo,double hi){return Math.max(lo,Math.min(hi,x));}
    /** Advance exactly one active server-hour; activeHours is aggregate non-idle player-hours in that hour. */
    public synchronized void advance(double activeHours){
        if(!range(activeHours,0,10000))throw new IllegalArgumentException("activity");
        activity[(int)(hour%168)]=activeHours; hour++; revision++;
        double sample=Arrays.stream(activity).sum()/28; // 7 days * 4 normalized hours/day
        population+=.125*(sample-population);
        epi=population*StrictMath.sqrt(policy.technology*policy.access);
        sinks+=.03*(hourlyBurn*24.0-sinks);hourlyBurn=0;
        if(epi<.001){rate=0;budget=0;carry=0;for(Entry e:entries.values()){e.budget=0;e.carry=0;}return;}
        double cap=policy.dailyCap*epi;
        double error=target()-money();if(Math.abs(error)<target()*.05)error=0;
        rate=clamp(sinks+policy.correction*error,0,cap);
        long reserve=(long)Math.floor(Math.min(MAX_STOCK-money(),cap/4));
        double fresh=rate/24+carry;long add=(long)Math.floor(fresh);carry=fresh-add;
        budget=Math.min(reserve,Math.addExact(budget,add));
        double weight=0;
        for(Entry e:entries.values())if(e.good.direction==Direction.VENDOR_BUYS){e.demand=Math.max(1,e.good.unitsPerDay*epi*disturbance(e));weight+=e.good.weight*disturbance(e);}
        for(Entry e:entries.values()){
            if(e.good.direction==Direction.VENDOR_BUYS){
                double share=e.good.weight*disturbance(e)/weight;
                double alloc=add*share+e.carry;long grant=(long)Math.floor(alloc);e.carry=alloc-grant;
                e.budget=Math.min((long)Math.floor(reserve*share),Math.addExact(e.budget,grant));
                e.q=Math.max(0,e.q-Math.max(1,(long)Math.floor(e.demand/24)));
                e.saturation=.95*e.saturation+.05*((e.budget<e.good.min||budget<e.good.min||(remaining(e)==0&&e.q>0))?1:0);
            }
            e.flow*=StrictMath.exp(-1.0/72);
        }
        // Reserve belongs to the global market, not independently to each commodity.
        long allocated=0; for(Entry e:entries.values())allocated=Math.addExact(allocated,e.budget);
        if(allocated>budget){long excess=allocated-budget;for(Entry e:entries.descendingMap().values()){long take=Math.min(excess,e.budget);e.budget-=take;excess-=take;if(excess==0)break;}}
        territoryFlow*=StrictMath.exp(-1.0/72);
        if(hour%6==0&&hour>=24&&population>=.25){
            double targetTerritory=population*policy.territoryTarget*3;
            for(Entry e:entries.values()){
                if(e.good.stable)continue;
                double expected=e.good.direction==Direction.VENDOR_BUYS?e.demand*3:e.good.unitsPerDay*population*3;
                double actual=e.flow;
                if(e.good.chunkEquivalent>0){expected=targetTerritory;actual=territoryFlow;if(territorySaturated&&actual<expected)continue;}
                if(expected<1)continue;
                double ratio=(actual+1)/(expected+1);
                if(e.good.direction==Direction.VENDOR_BUYS){if(e.saturation>.05||e.budget<e.good.min||budget<e.good.min){if(ratio<1)continue;}ratio=1/ratio;}
                if(ratio>.85&&ratio<1.15)continue;
                double step=clamp(policy.sensitivity*StrictMath.log(ratio),StrictMath.log1p(-policy.maxChange),StrictMath.log1p(policy.maxChange));
                e.price=clamp(e.price*StrictMath.exp(step),e.good.min,e.good.max);
            }
        }
    }
    private double marginal(Entry e,long q){return e.price*StrictMath.exp(-policy.decay*q/e.demand);}
    private long remaining(Entry e){
        if(e.price<=e.good.min)return 0;
        long limit=(long)Math.floor(e.demand/policy.decay*StrictMath.log(e.price/e.good.min));
        return Math.max(0,Math.min(100_000_000L,limit)-e.q);
    }
    private long cumulative(Entry e,long q){return (long)Math.floor(-e.price*e.demand/policy.decay*StrictMath.expm1(-policy.decay*q/e.demand));}
    private long payout(Entry e,int n){return cumulative(e,Math.addExact(e.q,n))-cumulative(e,e.q);}
    public synchronized Quote quote(String id,int quantity){
        Entry e=entries.get(id);if(e==null||quantity<1||quantity>MAX_ORDER)throw new IllegalArgumentException("unknown good or quantity");
        if(e.good.direction==Direction.VENDOR_SELLS){long total=Math.multiplyExact(Math.max(1,Math.round(e.price)),quantity);return new Quote(revision,id,e.good.direction,quantity,quantity,total);}
        int lo=0,hi=(int)Math.min(quantity,remaining(e));long funds=Math.min(Math.min(budget,e.budget),MAX_STOCK-money());
        while(lo<hi){int mid=(lo+hi+1)>>>1;if(payout(e,mid)<=funds)lo=mid;else hi=mid-1;}
        long total=payout(e,lo);if(total<=0)lo=0;
        return new Quote(revision,id,e.good.direction,quantity,lo,total);
    }
    /** Only after external settlement preflight. Caller must journal external side effects; no player balances stored here. */
    public synchronized void commit(Quote q,boolean partialConsent){
        if(q==null||!quote(q.id,q.requested).equals(q)||q.accepted==0||q.total<=0||(!partialConsent&&q.accepted!=q.requested))throw new IllegalStateException("stale or unaccepted quote");
        Entry e=entries.get(q.id);
        long nextVolume=Math.addExact(e.volume,q.accepted);
        if(q.direction==Direction.VENDOR_BUYS){long nextIssued=Math.addExact(issued,q.total);budget-=q.total;e.budget-=q.total;e.q+=q.accepted;issued=nextIssued;}
        else {if(q.total>money())throw new IllegalStateException("money estimate exhausted; reconcile");long nextBurn=Math.addExact(burned,q.total);long nextHourly=Math.addExact(hourlyBurn,q.total);burned=nextBurn;hourlyBurn=nextHourly;territoryFlow+=q.accepted*e.good.chunkEquivalent;}
        e.volume=nextVolume;e.flow+=q.accepted;revision++;
    }
    public synchronized List<View> views(){return entries.values().stream().map(e->new View(e.good.id,e.good.direction,e.price,e.good.direction==Direction.VENDOR_BUYS?marginal(e,e.q):Math.round(e.price),e.good.direction==Direction.VENDOR_BUYS?remaining(e):Long.MAX_VALUE,e.budget,e.volume,e.demand)).toList();}
    /** Versioned, catalogue-bound snapshot; outer storage must atomically replace the file. */
    public synchronized void write(DataOutput out)throws IOException{
        out.writeInt(1);out.writeUTF(policy.toString());out.writeLong(seed);out.writeLong(baseline);out.writeLong(hour);out.writeLong(revision);out.writeLong(issued);out.writeLong(burned);out.writeLong(budget);out.writeLong(hourlyBurn);
        for(double d:new double[]{population,epi,sinks,rate,carry,territoryFlow})out.writeDouble(d);out.writeBoolean(territorySaturated);for(double d:activity)out.writeDouble(d);
        out.writeInt(entries.size());for(Entry e:entries.values()){out.writeUTF(e.good.toString());for(double d:new double[]{e.price,e.flow,e.saturation,e.demand,e.carry})out.writeDouble(d);out.writeLong(e.q);out.writeLong(e.budget);out.writeLong(e.volume);}
    }
    public static Market read(DataInput in,Policy policy,Collection<Good> goods)throws IOException{
        if(in.readInt()!=1||!in.readUTF().equals(policy.toString()))throw new IOException("schema/policy mismatch");
        long seed=in.readLong(),baseline=in.readLong();Market m=new Market(policy,goods,baseline,seed);
        m.hour=in.readLong();m.revision=in.readLong();m.issued=in.readLong();m.burned=in.readLong();m.budget=in.readLong();m.hourlyBurn=in.readLong();
        m.population=in.readDouble();m.epi=in.readDouble();m.sinks=in.readDouble();m.rate=in.readDouble();m.carry=in.readDouble();m.territoryFlow=in.readDouble();m.territorySaturated=in.readBoolean();
        for(int i=0;i<168;i++){m.activity[i]=in.readDouble();if(!range(m.activity[i],0,10000))throw new IOException("activity");}
        if(in.readInt()!=m.entries.size()||m.hour<0||m.revision<m.hour||m.issued<0||m.burned<0||m.budget<0||m.hourlyBurn<0||!range(m.money(),0,MAX_STOCK)||!range(m.population,0,60000)||!range(m.epi,0,200000)||!range(m.sinks,0,MAX_STOCK)||!range(m.rate,0,MAX_STOCK)||!range(m.carry,0,1)||!range(m.territoryFlow,0,MAX_STOCK))throw new IOException("invalid state");
        for(Entry e:m.entries.values()){if(!in.readUTF().equals(e.good.toString()))throw new IOException("catalogue mismatch");e.price=in.readDouble();e.flow=in.readDouble();e.saturation=in.readDouble();e.demand=in.readDouble();e.carry=in.readDouble();e.q=in.readLong();e.budget=in.readLong();e.volume=in.readLong();if(!range(e.price,e.good.min,e.good.max)||!range(e.flow,0,MAX_STOCK)||!range(e.saturation,0,1)||!range(e.demand,1,MAX_STOCK)||!range(e.carry,0,1)||e.q<0||e.q>100_000_000||e.budget<0||e.volume<0)throw new IOException("entry state");}
        long allocated=0; for(Entry e:m.entries.values())allocated=Math.addExact(allocated,e.budget);if(allocated>m.budget)throw new IOException("allocation exceeds budget");
        return m;
    }
}
