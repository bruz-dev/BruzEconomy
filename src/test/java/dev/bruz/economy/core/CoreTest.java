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
        check(m.quote(claim,1).total()==16);
        check(m.quote("bruzfactions:large_claimblock",1).total()==480);
        var a=view(m,claim);
        var ask=m.quote(claim,4);
        check(ask.total()==65);
        m.commit(ask,false);invariant(a,view(m,claim));check(view(m,claim).marginal()>16);
        Market split=restore(m);
        var before=view(m,iron);
        var sale=m.quote(iron,64);
        check(sale.total()==38);
        m.commit(sale,false);invariant(before,view(m,iron));check(view(m,iron).marginal()<.64);
        try{m.commit(sale,false);throw new AssertionError();}catch(IllegalStateException expected){}
        for(int i=0;i<8;i++)split.commit(split.quote(iron,8),false);
        check(split.issued()==m.issued());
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
