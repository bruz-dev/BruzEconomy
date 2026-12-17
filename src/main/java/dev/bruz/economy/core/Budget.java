package dev.bruz.economy.core;

import java.util.*;
import java.math.*;

/** Structural expenditure allocated by admin weights and multiplicative demand trends.
 * Rates are in microspurs per day; group weights are configured as percentages.
 * No price target, price feedback, or maximum trend deviation participates in allocation.
 */
public final class Budget {
    public static final String DEFAULT_CURVE="0,8,25,55,100,75,30";
    public static final String DEFAULT_TREND="true,50";
    private static final int[] HOURS={1,6,24,72,168,720,2160};
    public static int hours(int index){return HOURS[index];}
    public final int interval;
    public final long daily;
    public final boolean enabled;
    public final double sum;
    final SortedMap<String,String> settings=new TreeMap<>();
    final SortedMap<String,List<String>> groups=new TreeMap<>();
    private final Map<String,Double> base=new TreeMap<>(),sigma=new TreeMap<>();
    private final Map<String,Double> baseline=new TreeMap<>();
    private final Map<String,String> trendSettings=new TreeMap<>();
    private final double[] weights;
    private static double number(String text,double max){
        double x=Double.parseDouble(text);
        if(!Market.range(x,0,max))throw new IllegalArgumentException("Invalid budget weight or trend");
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
            if(k.startsWith("group.")||k.startsWith("trend.")||k.startsWith("weight.")||
                Set.of("hourlyRate","clearingSeconds","trends","curve").contains(k))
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
            if(!name.matches("[a-z0-9 _-]{1,32}")||name.isBlank()||!name.equals(name.strip()))
                throw new IllegalArgumentException("Use lowercase group names");
            groups.putIfAbsent(name,new ArrayList<>());
            base.put(name,number(settings.get(k),1e6)/100);
        }
        if(groups.size()>512)throw new IllegalArgumentException("Too many groups");
        boolean implicit=base.isEmpty();
        groups.forEach((name,ids)->{
            base.putIfAbsent(name,implicit?1d/groups.size():0d);
            Collections.sort(ids);
            for(String id:ids)base.put(id,number(settings.getOrDefault("weight."+id,"1"),1e6));
        });
        // Validate dormant settings too: they become active if a resource returns.
        for(String k:settings.keySet())if(k.startsWith("weight.")){
            String id=k.substring(7);
            if(id.length()>128||!id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"))
                throw new IllegalArgumentException("Invalid resource weight ID");
            number(settings.get(k),1e6);
        }
        sum=groups.keySet().stream().mapToDouble(base::get).sum();
        for(String k:settings.keySet())if(k.startsWith("trend.")){
            String node=k.substring(6);
            if(!node.matches("[a-z0-9 _-]{1,32}|[a-z0-9_.-]+:[a-z0-9_./-]+")||node.length()>128)
                throw new IllegalArgumentException("Invalid trend ID");
            String[] fields=settings.get(k).split(",",-1);
            if(fields.length!=2&&fields.length!=3)throw new IllegalArgumentException("Use enabled,volatility");
            boolean active=flag(fields[0]);
            double strength=number(fields[1],1e6);
            // Schema 7 allowed enabled nodes with a zero deviation limit (effectively off).
            // Accept those rows but discard all nonzero legacy limits.
            if(fields.length==3&&number(fields[2],100)==0)active=false;
            sigma.put(node,active?strength/100:0);
            trendSettings.put(node,active+","+Double.toString(strength));
        }
        allocate(new ArrayList<>(groups.keySet()),Math.min(1,sum),Map.of(),baseline);
        for(var ids:groups.values())allocate(ids,1,Map.of(),baseline);
    }
    public double configured(String key){return base.get(key);}
    public double baseline(String key){return baseline.get(key);}
    public String trendSetting(String key){return trendSettings.getOrDefault(key,DEFAULT_TREND);}
    public Set<String> nodes(){return Collections.unmodifiableSet(base.keySet());}
    public static void evolve(double[] z,Random random,double seconds){
        for(int i=0;i<7;i++){
            double dt=seconds/(3600*HOURS[i]);
            z[i]=Math.exp(-dt)*z[i]+Math.sqrt(-Math.expm1(-2*dt))*random.nextGaussian();
        }
    }
    private double strength(String key){return sigma.getOrDefault(key,.5);}
    void advance(Map<String,double[]> state,long seed,long index){
        if(!enabled)return;
        Random random=new Random(seed+index*0x9e3779b97f4a7c15L);
        for(String key:base.keySet())if(strength(key)>0)
            evolve(state.computeIfAbsent(key,k->new double[7]),random,15);
    }
    public Map<String,Double> effective(Map<String,double[]> state){
        Map<String,Double> shares=new TreeMap<>();
        allocate(new ArrayList<>(groups.keySet()),Math.min(1,sum),state,shares);
        for(var ids:groups.values())allocate(ids,1,state,shares);
        return shares;
    }
    // Share = available budget * admin weight * exp(trend) / sum of weighted trends.
    // Subtract the maximum log weight before exp for numerical stability, not a market cap.
    // Zero admin weight explicitly disables new funding. All-zero groups remain unallocated.
    private void allocate(List<String> keys,double total,Map<String,double[]> state,Map<String,Double> shares){
        double[] logs=new double[keys.size()];
        double max=Double.NEGATIVE_INFINITY;
        for(int i=0;i<keys.size();i++){
            String key=keys.get(i);
            double weight=base.get(key);
            double signal=0;
            double[] z=state.get(key);
            if(enabled&&z!=null)for(int j=0;j<7;j++)signal+=z[j]*weights[j];
            logs[i]=weight==0?Double.NEGATIVE_INFINITY:Math.log(weight)+strength(key)*signal;
            max=Math.max(max,logs[i]);
        }
        if(max==Double.NEGATIVE_INFINITY||total==0){
            for(String key:keys)shares.put(key,0d);
            return;
        }
        double denominator=0;
        for(int i=0;i<logs.length;i++){
            logs[i]=Math.exp(logs[i]-max);
            denominator+=logs[i];
        }
        for(int i=0;i<keys.size();i++)shares.put(keys.get(i),total*(logs[i]/denominator));
    }
}
