package dev.bruz.economy.core;

import java.util.*;

/** Paired experiments using the same arrival stream in each run. */
public final class Simulation {
    static void run(int seed,boolean scarceSinks,boolean feedback){
        var goods=Market.defaults();
        var resources=goods.stream().filter(Market.Good::sell).toList();
        var m=new Market(feedback?Market.DEFAULT:new Market.Policy(240,120,12,15,.35,0),goods,500,seed);
        var rng=new Random(seed);
        long wallet=500,trades=0,seconds=0;
        for(int window=0;window<90*5760;window++){
            int day=window/5760;
            int active=window%5760<1920?0:day<30?5:day<60?18:3;
            m.tickQuarter(active*15);
            seconds+=active*15;
            if(active==0||window%40!=0)continue;
            for(int i=0;i<active;i++){
                var good=resources.get(rng.nextInt(resources.size()));
                int count=day>=45?4096:64;
                var sale=m.quote(good.id(),count);
                if(sale.total()>0){
                    m.commit(sale,false);
                    wallet+=sale.total();
                    trades++;
                }
                double interest=rng.nextDouble();
                int willingness=10+rng.nextInt(31);
                if(interest<(scarceSinks?.005:.1)){
                    var buy=m.quote("bruzfactions:claimblock",1);
                    if(buy.total()<=Math.min(wallet,willingness)){
                        m.commit(buy,false);
                        wallet-=buy.total();
                    }
                }
            }
            if(wallet!=m.money()||wallet<0||m.budget()<0||
                m.issued()+m.budget()>seconds*10/3600.0+1e-6)throw new AssertionError("conservation");
        }
        System.out.printf(Locale.ROOT,"%d,%s,%s,%d,%d,%d,%d,%d,%d%n",seed,feedback?"on":"off",scarceSinks?"weak":"regular",
            trades,seconds*10/3600,m.issued(),m.burned(),wallet,m.budget());
    }
    public static void main(String[] args){
        System.out.println("seed,feedback,sink_interest,sales,authority,issued,burned,stock,reserve");
        for(int seed:new int[]{7,42,113,9001,2026})for(boolean enabled:new boolean[]{false,true}){
            run(seed,false,enabled);run(seed,true,enabled);
        }
    }
}
