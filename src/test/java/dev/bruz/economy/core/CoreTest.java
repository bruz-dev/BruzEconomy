package dev.bruz.economy.core;
import java.io.*;
import java.util.*;
public final class CoreTest {
    static int checks;
    static void check(boolean ok){if(!ok)throw new AssertionError("check "+checks);checks++;}
    static void close(double a,double b){check(Math.abs(a-b)<=1e-9*Math.max(1,Math.abs(b)));}
    static byte[] save(Market m)throws IOException{
        var out=new ByteArrayOutputStream();m.write(new DataOutputStream(out));return out.toByteArray();
    }
    static Market restore(Market m,Market.Policy p,List<Market.Good> goods)throws IOException{
        return Market.read(new DataInputStream(new ByteArrayInputStream(save(m))),p,goods);
    }
    static Market.View view(Market m,String id){return m.views().stream().filter(v->v.id().equals(id)).findFirst().orElseThrow();}
    static void trade(Market m,String id,int n){var q=m.quote(id,n);check(q.accepted()==n);m.commit(q,false);}
    public static void main(String[] args)throws Exception{
        String iron="minecraft:iron_ingot",claim="bruzfactions:claimblock",diamond="minecraft:diamond";
        var goods=Market.defaults();
        var policy=new Market.Policy(240,.02,.0001,360,0);
        var m=new Market(policy,goods,1000000,72);
        check(m.quote(claim,1).total()==17);
        var zero=m.quote(iron,1);
        check(zero.accepted()==0&&zero.total()==0);
        var before=save(m);
        try{m.commit(zero,true);throw new AssertionError("zero payout accepted");}catch(IllegalStateException expected){}
        check(Arrays.equals(before,save(m)));
        check(m.quote(iron,2).total()==1);
        var quote=m.quote(diamond,4);
        trade(m,iron,4096);
        check(m.quote(diamond,4).equals(quote));
        check(view(m,iron).marginal()==.16);
        trade(m,iron,4096);
        check(m.quote(iron,4096).total()==655);
        var a=view(m,claim);
        trade(m,claim,4);
        close(view(m,claim).marginal(),a.marginal()*Math.exp(4/a.items()));
        trade(m,claim,4096);
        check(view(m,claim).marginal()==80);
        check(m.quote(claim,4096).total()==327680);
        trade(m,claim,4096);
        var replay=m.quote(claim,1);m.commit(replay,false);
        try{m.commit(replay,false);throw new AssertionError("replay");}catch(IllegalStateException expected){}
        var fixed=new Market.Good("test:fixed",Market.Direction.VENDOR_SELLS,"test",2,2,2,60,32,0);
        var unlimited=new Market(policy,List.of(fixed),100000,7);
        check(unlimited.quote(fixed.id(),4096).total()==8192);
        trade(unlimited,fixed.id(),4096);
        check(view(unlimited,fixed.id()).marginal()==2);
        var split=new Market(policy,goods,100000,7);
        var whole=restore(split,policy,goods);
        for(int i=0;i<4;i++)trade(split,claim,1);
        trade(whole,claim,4);
        check(split.burned()>=whole.burned());
        close(view(split,claim).marginal(),view(whole,claim).marginal());
        split=restore(whole,policy,goods);
        for(int i=0;i<8;i++)trade(split,iron,8);
        trade(whole,iron,64);
        check(split.issued()<=whole.issued());
        close(view(split,iron).marginal(),view(whole,iron).marginal());
        var emergency=new Market(policy,goods,Market.MAX_STOCK-1,7);
        var limited=emergency.quote(iron,64);
        check(limited.total()==1&&limited.accepted()>0);
        emergency.commit(limited,true);
        check(emergency.quote(iron,64).accepted()==0);
        var idle=view(m,iron);
        for(int i=0;i<120;i++)m.tickMinute(0);
        check(view(m,iron).equals(idle));
        var copy=restore(m,policy,goods);
        for(int i=0;i<2160;i++){
            m.tickMinute(4);copy.tickMinute(4);
            if(i%60==0)check(Arrays.equals(save(m),save(copy)));
            check(m.money()==1000000+m.issued()-m.burned());
        }
        check(view(m,claim).marginal()<80);
        // Same seed: heavy iron activity cannot alter diamond prices, liquidity or turnover.
        var independent=new Market(Market.DEFAULT,goods,100000,91);
        var control=restore(independent,Market.DEFAULT,goods);
        for(int i=0;i<800;i++){
            if(i%20==0)trade(independent,iron,64);
            independent.tickMinute(5);control.tickMinute(5);
            check(view(independent,diamond).equals(view(control,diamond)));
        }
        var slow=new Market.Good("test:slow",Market.Direction.VENDOR_BUYS,"test",2,.1,10,1e9,256,0);
        var adaptive=new Market(new Market.Policy(240,.02,.01,60,.1),List.of(slow),0,7);
        for(int i=0;i<120;i++)adaptive.tickMinute(1);
        var result=adaptive.views().getFirst();
        check(result.items()<256&&result.marginal()==2&&adaptive.money()==0);
        var bytes=new ByteArrayOutputStream();
        try(var out=new DataOutputStream(bytes)){
            out.writeInt(3);out.writeBoolean(true);out.writeUTF(policy.toString());
            for(long v:new long[]{7,100,10,4,20,5,60})out.writeLong(v);
            out.writeDouble(0);out.writeInt(1);out.writeUTF(slow.toString());
            for(double v:new double[]{256,256*256*3,0,0,0,0})out.writeDouble(v);
            out.writeLong(12);out.writeLong(0);out.writeInt(0);
        }
        var migrated=Market.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())),policy,List.of(slow));
        check(migrated.money()==115&&migrated.issued()==20&&migrated.burned()==5);
        close(view(migrated,slow.id()).marginal(),3);close(view(migrated,slow.id()).items(),128);
        check(view(migrated,slow.id()).volume()==12);
        check(Arrays.equals(save(migrated),save(restore(migrated,policy,List.of(slow)))));
        var rng=new SplittableRandom(456);
        int count=0;for(int i=0;i<50000;i++)count+=Market.poisson(2,500,rng);
        check(Math.abs(count-100000)<1500);
        System.out.println("PASS: "+checks+" independent exponential market checks");
    }
}
