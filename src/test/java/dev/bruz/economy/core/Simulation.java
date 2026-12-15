package dev.bruz.economy.core;

import java.util.*;

/** Hypothetical behavior model, not a forecast of player behavior. All money is accounted for. */
public final class Simulation {
    static final class Agent {
        final int kind, commodity, travel, phase; final double capacity, cost; long money=500, earned; int stock, claims;
        Agent(Random r,int i,int commodities){kind=i%6;commodity=i%commodities;travel=2+r.nextInt(11);phase=r.nextInt(24);capacity=kind==1?90:kind==2?150:kind==3?5:15;cost=.8+r.nextDouble()*4;}
    }
    static void run(long seed,boolean adaptive){
        Random r=new Random(seed);var goods=Market.defaults();var commodities=goods.stream().filter(g->g.direction()==Market.Direction.VENDOR_BUYS).toList();
        var d=Market.DEFAULT;var policy=adaptive?d:new Market.Policy(d.moneyPerParticipant(),d.dailyCap(),d.correction(),.01,0,d.maxChange(),1,1,d.territoryTarget());
        var m=new Market(policy,goods,10000,seed);List<Agent> agents=new ArrayList<>();for(int i=0;i<20;i++)agents.add(new Agent(r,i,commodities.size()));
        double error=0,maxOvershoot=0;long offered=0,accepted=0,privateVolume=0,strategic=0;int observations=0;double priceChange=0;Map<String,Double> last=new HashMap<>();
        for(int h=0;h<24*90;h++){
            int active=0;for(Agent a:agents){if((h+a.phase)%24<(a.kind==1?6:4)){active++;a.stock=Math.min(4096,a.stock+(int)(a.capacity*(.5+r.nextDouble())));}}
            m.advance(active);Collections.shuffle(agents,r);m.territorySaturated(agents.stream().mapToInt(a->a.claims).sum()>=agents.size()*100);
            for(Agent a:agents){
                var g=commodities.get(a.commodity);if(a.stock>0&&h%a.travel==0){int n=Math.min(a.stock,256);var q=m.quote(g.id(),n);if(q.accepted()>0&&q.total()/(double)q.accepted()>=a.cost*(a.kind==1?.65:1)){offered+=n;m.commit(q,true);a.stock-=q.accepted();a.money+=q.total();a.earned+=q.total();accepted+=q.accepted();}}
                if(h%24==a.phase&&a.kind!=5){String id=a.claims<128?(a.money>3000&&a.claims<=103?"bruzfactions:large_claimblock":"bruzfactions:claimblock"):(r.nextDouble()<.1?"bruzterrain:prospector":"bruzeconomy:market_display");var q=m.quote(id,1);if(a.money>=q.total()*2&&r.nextDouble()<(a.kind==4?.2:.65)){m.commit(q,false);a.money-=q.total();strategic++;if(id.endsWith(":claimblock"))a.claims++;else if(id.endsWith(":large_claimblock"))a.claims+=25;}}
                if(h%12==a.phase%12&&a.stock>=8){Agent buyer=agents.get(r.nextInt(agents.size()));long cost=8;if(buyer!=a&&buyer.money>=cost*3){buyer.money-=cost;a.money+=cost;a.stock-=8;privateVolume+=cost;}}
            }
            long stock=agents.stream().mapToLong(a->a.money).sum();if(stock!=m.money()||m.budget()<0||agents.stream().anyMatch(a->a.money<0))throw new AssertionError("conservation at "+h);
            if(h>=24*14&&m.target()>0){double ratio=stock/m.target();error+=Math.abs(ratio-1);maxOvershoot=Math.max(maxOvershoot,ratio-1);observations++;}
            for(var v:m.views()){Double p=last.put(v.id(),v.reference());if(p!=null)priceChange+=Math.abs(Math.log(v.reference()/p));}
        }
        double totalEarned=agents.stream().mapToLong(a->a.earned).sum();double hhi=totalEarned==0?0:agents.stream().mapToDouble(a->Math.pow(a.earned/totalEarned,2)).sum();
        long affordable=agents.stream().filter(a->a.money>=m.quote("bruzfactions:claimblock",1).total()).count();
        System.out.printf(Locale.ROOT,"%d,%s,%d,%.0f,%.3f,%.3f,%d,%d,%d,%d,%.3f,%d,%.4f,%d%n",seed,adaptive?"adaptive":"near_fixed",m.money(),m.target(),error/observations,maxOvershoot,m.issued(),m.burned(),offered-accepted,privateVolume,hhi,affordable,priceChange/(24*90*goods.size()),strategic);
    }
    public static void main(String[] args){System.out.println("seed,policy,money,target,mean_relative_error,max_overshoot,issued,burned,unfilled_offered_units,private_spurs,hhi,claim_affordable_players,mean_hourly_abs_log_price_change,strategic_purchases");for(long s:new long[]{7,42,113,9001,2026}){run(s,false);run(s,true);}}
}
