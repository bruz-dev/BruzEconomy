package dev.bruz.economy.core;

import java.util.*;
import java.math.*;

/** Rates are in microspurs per day. Node settings are percentage points. */
public final class Budget {
    public static final String DEFAULT_CURVE="0,8,25,55,100,75,30";
    private static final int[] HOURS={1,6,24,72,168,720,2160};
    public static int hours(int index){return HOURS[index];}
    public final int interval;
    public final long daily;
    public final boolean enabled;
    public final double sum;
    final SortedMap<String,String> settings=new TreeMap<>();
    final SortedMap<String,List<String>> groups=new TreeMap<>();
    private final Map<String,Double> base=new TreeMap<>(),sigma=new TreeMap<>(),limit=new TreeMap<>();
    private final double[] weights;
    private static double number(String text,double max){
        double x=Double.parseDouble(text);
        if(!Market.range(x,0,max))throw new IllegalArgumentException("Invalid budget or trend");
        return x;
    }
    private static boolean flag(String s){
        if(!s.equals("true")&&!s.equals("false"))throw new IllegalArgumentException("Use true or false");
        return Boolean.parseBoolean(s);
    }
    public static double[] curve(String value){
        String[] fields=value.split(",",-1);
        if(fields.length!=7)throw new IllegalArgumentException("Seven weights required");
        return Arrays.stream(fields).mapToDouble(x->number(x,1e6)).toArray();
    }
    public Budget(Properties p,Collection<Market.Good> goods,int cap){
        for(String k:p.stringPropertyNames())
            if(k.startsWith("group.")||k.startsWith("trend.")||Set.of("hourlyRate","clearingSeconds","trends","curve").contains(k))
                settings.put(k,p.getProperty(k));
        daily=settings.containsKey("hourlyRate")?Math.multiplyExact(new BigDecimal(settings.get("hourlyRate")).movePointRight(6).longValueExact(),24L):cap*Market.UNIT;
        if(daily<0||daily>24_000_000_000_000L)throw new IllegalArgumentException("Rate outside 0 to 1000000");
        interval=Integer.parseInt(settings.getOrDefault("clearingSeconds","60"));
        if(interval<15||interval>3600||interval%15!=0)throw new IllegalArgumentException("Use multiples of 15s up to 3600");
        enabled=flag(settings.getOrDefault("trends","false"));
        weights=curve(settings.getOrDefault("curve",DEFAULT_CURVE));
        double norm=0;
        for(double w:weights)norm=Math.hypot(norm,w);
        if(norm>0)for(int i=0;i<7;i++)weights[i]/=norm;
        for(var g:goods)if(g.sell())groups.computeIfAbsent(g.sector().toLowerCase(Locale.ROOT),k->new ArrayList<>()).add(g.id());
        for(String k:settings.keySet())if(k.startsWith("group.")){
            String name=k.substring(6);
            if(!name.matches("[a-z0-9 _-]{1,32}")||name.isBlank()||!name.equals(name.strip()))throw new IllegalArgumentException("Use lowercase group names");
            groups.putIfAbsent(name,new ArrayList<>());
            base.put(name,number(settings.get(k),1e6)/100);
        }
        if(groups.size()>512)throw new IllegalArgumentException("Too many groups");
        boolean implicit=base.isEmpty();
        groups.forEach((name,ids)->{
            base.putIfAbsent(name,implicit?1d/groups.size():0d);
            Collections.sort(ids);
            for(String id:ids)base.put(id,1d/ids.size());
        });
        sum=groups.keySet().stream().mapToDouble(base::get).sum();
        for(String k:settings.keySet())if(k.startsWith("trend.")){
            String node=k.substring(6);
            if(!node.matches("[a-z0-9 _-]{1,32}|[a-z0-9_.-]+:[a-z0-9_./-]+")||node.length()>128)
                throw new IllegalArgumentException("Invalid trend ID");
            String[] fields=settings.get(k).split(",",-1);
            if(fields.length!=3)throw new IllegalArgumentException("Use enabled,volatility,maximum");
            boolean active=flag(fields[0]);
            sigma.put(node,number(fields[1],100)/100);
            double max=number(fields[2],100)/100;
            limit.put(node,active?max:0);
        }
    }
    public double configured(String key){return base.get(key);}
    public double baseline(String key){return configured(key)/(groups.containsKey(key)?Math.max(1,sum):1);}
    public Set<String> nodes(){return Collections.unmodifiableSet(base.keySet());}
    public static void evolve(double[] z,Random random,double seconds){
        for(int i=0;i<7;i++){
            double dt=seconds/(3600*HOURS[i]);
            z[i]=Math.exp(-dt)*z[i]+Math.sqrt(-Math.expm1(-2*dt))*random.nextGaussian();
        }
    }
    void advance(Map<String,double[]> state,long seed,long index){
        if(!enabled)return;
        Random random=new Random(seed+index*0x9e3779b97f4a7c15L);
        for(String key:base.keySet())if(limit.getOrDefault(key,.05)>0)
            evolve(state.computeIfAbsent(key,k->new double[7]),random,15);
    }
    public Map<String,Double> effective(Map<String,double[]> state){
        Map<String,Double> shares=new TreeMap<>();
        project(new ArrayList<>(groups.keySet()),Math.min(1,sum),state,shares);
        for(var ids:groups.values())project(ids,1,state,shares);
        return shares;
    }
    private void project(List<String> keys,double total,Map<String,double[]> state,Map<String,Double> shares){
        int n=keys.size();
        double[] signal=new double[n],bound=new double[n];
        double lo=0,hi=0;
        for(int j=0;j<n;j++){
            String k=keys.get(j);
            double b=baseline(k);
            bound[j]=enabled?Math.max(0,Math.min(limit.getOrDefault(k,.05),Math.min(b,total-b))):0;
            double[] z=state.get(k);
            if(bound[j]==0||z==null)continue;
            for(int i=0;i<7;i++)signal[j]+=z[i]*weights[i];
            signal[j]*=sigma.getOrDefault(k,.02);
            lo=Math.min(lo,signal[j]-bound[j]);
            hi=Math.max(hi,signal[j]+bound[j]);
        }
        // Lagrange multiplier for sum(clamp(signal - lambda)) == 0.
        for(int step=0;step<64&&lo<hi;step++){
            double mid=(lo+hi)/2,residual=0;
            for(int j=0;j<n;j++)residual+=Math.clamp(signal[j]-mid,-bound[j],bound[j]);
            if(residual>0)lo=mid;else if(residual<0)hi=mid;else{lo=hi=mid;}
        }
        for(int j=0;j<n;j++)shares.put(keys.get(j),baseline(keys.get(j))+Math.clamp(signal[j]-hi,-bound[j],bound[j]));
    }
}
