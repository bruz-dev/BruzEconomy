package dev.bruz.economy.core;
import java.io.*;
import java.util.*;

public final class CoreTest {
    static int checks;
    static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    static void rejects(Runnable r){boolean failed=false;try{r.run();}catch(IllegalArgumentException|IllegalStateException e){failed=true;}check(failed);}
    static Market ready(long seed){Market m=new Market(Market.DEFAULT,Market.defaults(),10000,seed);for(int i=0;i<168;i++)m.advance(8);return m;}
    static byte[] save(Market m)throws IOException{var b=new ByteArrayOutputStream();m.write(new DataOutputStream(b));return b.toByteArray();}
    static Market load(byte[] b)throws IOException{return Market.read(new DataInputStream(new ByteArrayInputStream(b)),Market.DEFAULT,Market.defaults());}
    public static void main(String[] args)throws Exception{
        Market a=ready(123),b=load(save(a));check(Arrays.equals(save(a),save(b)));String id="minecraft:iron_ingot";
        check(a.views().stream().allMatch(v->v.history().size()==12 && v.event()>=.45-1e-8 && v.event()<=1.75));
        Market test=ready(97);
        test.commit(test.quote("bruzfactions:claimblock",1),false);
        test.commit(test.quote("bruzfactions:large_claimblock",1),false);
        check(test.chunks()==26);
        test.reconcile(0);check(load(save(test)).money()==0);
        rejects(()->test.reconcile(-1));
        rejects(()->test.reconcile(Market.MAX_STOCK+1));
        var whole=a.quote(id,20);check(whole.accepted()==20);long initial=a.money();a.commit(whole,false);check(a.money()==initial+whole.total());rejects(()->a.commit(whole,false));
        long sum=0;for(int i=0;i<20;i++){var q=b.quote(id,1);check(q.accepted()==1);sum+=q.total();b.commit(q,false);}check(sum==whole.total());
        check(a.views().stream().filter(v->v.id().equals(id)).findFirst().orElseThrow().marginal()<b.views().stream().filter(v->v.id().equals(id)).findFirst().orElseThrow().reference());
        var buy=a.quote("bruzfactions:claimblock",1);long before=a.money();a.commit(buy,false);check(a.money()==before-buy.total());rejects(()->a.quote(id,0));rejects(()->a.quote(id,4097));
        var partial=a.quote(id,4096);check(partial.accepted()<partial.requested());rejects(()->a.commit(partial,false));
        for(int i=0;i<1000;i++){a.advance(i%24<4?20:0);for(var v:a.views())if(v.direction()==Market.Direction.VENDOR_BUYS){var q=a.quote(v.id(),64);if(q.accepted()>0)a.commit(q,true);}check(a.budget()>=0);check(a.views().stream().mapToLong(Market.View::budget).sum()<=a.budget());check(a.money()==10000+a.issued()-a.burned());}
        b=load(save(a));for(int i=0;i<200;i++){a.advance(5);b.advance(5);check(Arrays.equals(save(a),save(b)));}
        for(int i=0;i<400;i++)a.advance(0);check(a.epi()<.001);check(a.budget()==0);
        System.out.println("PASS: "+checks+" checks");
    }
}
