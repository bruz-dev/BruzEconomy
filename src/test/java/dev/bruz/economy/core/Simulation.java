package dev.bruz.economy.core;
import java.util.*;

/** Same exogenous arrivals and willingness to pay for both depth policies. */
public final class Simulation {
    static void run(int seed,double step){
        var goods=Market.defaults().stream().filter(g->g.id().equals("minecraft:iron_ingot")||g.id().equals("bruzfactions:claimblock")).toList();
        var m=new Market(new Market.Policy(240,.02,.0001,360,step),goods,500,seed);
        Random random=new Random(seed);
        long wallet=500,trades=0;
        double cost=0,slip=0;
        for(int t=0;t<90*1440;t++){
            int active=t%1440<480?1:5;
            m.tickMinute(active);
            if(t%10==0){
                for(var v:m.views()){
                    cost+=2*v.currency()*.0001/144;
                    boolean sell=v.direction()==Market.Direction.VENDOR_BUYS;
                    int n=sell?1+random.nextInt(16):1;
                    double limit=sell?.2+random.nextDouble()*.6:10+random.nextDouble()*30;
                    boolean arrives=random.nextDouble()<(sell?.06:.012)*active;
                    var q=m.quote(v.id(),n);
                    if(!arrives||q.accepted()!=n||(sell?q.total()<limit*n:q.total()>Math.min(wallet,limit*n)))continue;
                    slip+=Math.abs(v.items()/(v.items()+(sell?n:-n))-1);
                    trades++;m.commit(q,false);wallet+=sell?q.total():-q.total();
                }
                if(wallet!=m.money()||wallet<0||m.budget()<0)throw new AssertionError();
            }
        }
        System.out.printf(Locale.ROOT,"%d,%s,%d,%d,%d,%d,%.4f,%.2f%n",seed,step==0?"fixed_k":"adaptive",trades,m.issued(),m.burned(),wallet,
            100*slip/trades,.02*(m.issued()+m.burned())-cost);
    }
    public static void main(String[] args){
        System.out.println("seed,policy,trades,issued,burned,stock,mean_slippage_pct,lp_profit");
        for(int seed:new int[]{7,42,113,9001,2026}){run(seed,0);run(seed,.08);}
    }
}
