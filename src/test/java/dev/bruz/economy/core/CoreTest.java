package dev.bruz.economy.core;
import java.io.*;
import java.util.*;

public final class CoreTest {
    static int checks;
    static void check(boolean ok){if(!ok)throw new AssertionError("check "+checks);checks++;}
    static byte[] save(Market m)throws IOException{
        var out=new ByteArrayOutputStream();m.write(new DataOutputStream(out));return out.toByteArray();
    }
    static Market restore(Market m)throws IOException{
        return Market.read(new DataInputStream(new ByteArrayInputStream(save(m))),Market.DEFAULT,Market.defaults());
    }
    static Market.View view(Market m,String id){return m.views().stream().filter(v->v.id().equals(id)).findFirst().orElseThrow();}
    static void invariant(Market.View a,Market.View b){
        check(Math.abs(1-a.items()*a.currency()/(b.items()*b.currency()))<1e-12);
    }
    public static void main(String[] args)throws Exception{
        String iron="minecraft:iron_ingot",claim="bruzfactions:claimblock";
        Market m=new Market(Market.DEFAULT,Market.defaults(),10000,72);
        m.openReserve();
        check(m.quote(claim,1).total()==17);
        check(m.quote("bruzfactions:large_claimblock",1).total()==481);
        var zero=m.quote(iron,1);
        check(zero.accepted()==0 && zero.total()==0);
        var zeroBefore=save(m);
        try{m.commit(zero,true);throw new AssertionError("zero payout accepted");}catch(IllegalStateException expected){}
        check(Arrays.equals(zeroBefore,save(m)));
        check(m.quote(iron,2).accepted()==2 && m.quote(iron,2).total()==1);
        Market buySplit=restore(m);
        Market buyWhole=restore(m);
        for(int i=0;i<4;i++)buySplit.commit(buySplit.quote(claim,1),false);
        buyWhole.commit(buyWhole.quote(claim,4),false);
        check(buySplit.burned()>=buyWhole.burned());
        check(buySplit.burned()==68 && buyWhole.burned()==66);
        var noStock=new Market.Good("test:fixed",Market.Direction.VENDOR_SELLS,"test",2,2,2,60,32,0);
        var unavailable=new Market(Market.DEFAULT,List.of(noStock),100,7);
        var empty=unavailable.quote(noStock.id(),1);
        check(empty.accepted()==0 && empty.total()==0);
        var emptyBefore=save(unavailable);
        try{unavailable.commit(empty,true);throw new AssertionError("zero item purchase accepted");}catch(IllegalStateException expected){}
        check(Arrays.equals(emptyBefore,save(unavailable)));
        var limited=new Market(new Market.Policy(4,.02,.0001,360,0),Market.defaults(),100,7);
        limited.openReserve();
        var capped=limited.quote(iron,64);
        check(capped.accepted()==3 && capped.total()==1);
        limited.commit(capped,true);
        check(limited.budget()==0 && limited.quote(iron,64).accepted()==0);
        var a=view(m,claim);
        var ask=m.quote(claim,4);
        check(ask.total()==66);
        m.commit(ask,false);invariant(a,view(m,claim));check(view(m,claim).marginal()>16);
        Market split=restore(m);
        var before=view(m,iron);
        var sale=m.quote(iron,64);
        check(sale.total()==37);
        m.commit(sale,false);invariant(before,view(m,iron));check(view(m,iron).marginal()<.64);
        try{m.commit(sale,false);throw new AssertionError();}catch(IllegalStateException expected){}
        for(int i=0;i<8;i++)split.commit(split.quote(iron,8),false);
        check(split.issued()<m.issued());
        var partial=m.quote(iron,4096);
        check(partial.accepted()<4096);
        try{m.commit(partial,false);throw new AssertionError();}catch(IllegalStateException expected){}
        m.commit(partial,true);check(m.issued()<=60);
        for(int i=0;i<60;i++)m.tickMinute(0);
        check(m.budget()+m.issued()==60);
        Market copy=restore(m);
        for(int i=0;i<2160;i++){
            m.tickMinute(4);copy.tickMinute(4);
            if(i%60==0)check(Arrays.equals(save(m),save(copy)));
            check(m.money()==10000+m.issued()-m.burned());
            check(m.budget()>=0);
        }
        check(view(m,iron).marginal()>.64);
        check(view(m,claim).marginal()<16);
        var slow=new Market.Good("test:slow",Market.Direction.VENDOR_BUYS,"test",2,.1,10,1e9,256,0);
        var test=new Market(new Market.Policy(240,.02,.01,60,.1),List.of(slow),0,7);
        for(int i=0;i<120;i++)test.tickMinute(1);
        var result=test.views().getFirst();
        check(result.items()<256 && Math.abs(result.marginal()-2)<1e-12 && test.money()==0);
        var rng=new SplittableRandom(456);
        int count=0;
        for(int i=0;i<50000;i++)count+=Market.poisson(2,500,rng);
        check(Math.abs(count-100000)<1500);
        System.out.println("PASS: "+checks+" AMM checks");
    }
}
