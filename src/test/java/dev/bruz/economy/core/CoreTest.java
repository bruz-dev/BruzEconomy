package dev.bruz.economy.core;
import java.io.*;
import java.util.*;
public final class CoreTest {
    static int checks;
    static void check(boolean ok){if(!ok)throw new AssertionError("check "+checks);checks++;}
    static void close(double a,double b){check(Math.abs(a-b)<=1e-8*Math.max(1,Math.abs(b)));}
    static byte[] save(Market m)throws IOException{
        var out=new ByteArrayOutputStream();m.write(new DataOutputStream(out));return out.toByteArray();
    }
    static Market restore(Market m,Market.Policy p,List<Market.Good> goods)throws IOException{
        return Market.read(new DataInputStream(new ByteArrayInputStream(save(m))),p,goods);
    }
    static Market.View view(Market m,String id){return m.views().stream().filter(v->v.id().equals(id)).findFirst().orElseThrow();}
    static void reject(Market m,Market.Quote q){
        try{m.commit(q,true);throw new AssertionError("invalid quote accepted");}catch(IllegalStateException expected){}
    }
    static void discovery()throws Exception{
        var good=Market.resource("test:ore","mining");
        var goods=List.of(good);
        var policy=new Market.Policy(1440,60,12,15,.35,0);
        var m=new Market(policy,goods,0,9);
        for(int i=0;i<240;i++)m.tickQuarter(15);
        close(m.playerHours(),1);
        close(view(m,good.id()).currency(),60);
        var q=m.quote(good.id(),1);
        check(q.total()==41); // floor(60 ln 2)
        m.tickQuarter(0);
        check(m.quote(good.id(),1).equals(q));
        m.commit(q,false);
        close(m.referencePrice(good.id()),30);
        m.tickQuarter(15);
        check(m.referencePrice(good.id())>30);
        var more=m.reconfigure(new Market.Policy(2880,60,12,15,.35,0),goods);
        close(view(more,good.id()).marginal(),2*view(m,good.id()).marginal());
        check(more.budget()==m.budget());
        var larger=m.reconfigure(new Market.Policy(1440,60,48,15,.35,0),goods);
        close(view(larger,good.id()).marginal(),view(m,good.id()).marginal());
        try{m.setPrice(good.id(),1);throw new AssertionError("manual resource price");}
        catch(IllegalArgumentException expected){}
        // Ten units/min at ten spurs/min converges to one spur per unit.
        var steady=new Market(policy,goods,0,9);
        for(int i=0;i<1440;i++){
            steady.tickMinute(10);
            var order=steady.quote(good.id(),10);
            check(order.total()>0);
            steady.commit(order,false);
        }
        check(Math.abs(steady.referencePrice(good.id())-1)<.02);
        for(int i=0;i<720;i++){
            steady.tickMinute(10);
            steady.commit(steady.quote(good.id(),20),false);
        }
        check(Math.abs(steady.referencePrice(good.id())-.5)<.01);
        // Compare partitions at different reserve levels and across saturation.
        var rich=new Market(Market.DEFAULT,goods,7200,2);
        var normal=new Market(Market.DEFAULT,goods,0,2);
        for(int i=0;i<720;i++){rich.tickMinute(1);normal.tickMinute(1);}
        check(rich.spendingFraction()<.02&&normal.spendingFraction()==1);
        check(rich.budget()==normal.budget()&&rich.issued()==0);
        rich.reconcile(1);
        for(int i=0;i<720;i++)rich.tickMinute(1);
        check(rich.spendingFraction()>.99);
        var rng=new Random(42);
        for(int i=0;i<250;i++){
            var batch=new Market(policy,goods,0,12);
            int periods=1+rng.nextInt(780);
            for(int j=0;j<periods;j++)batch.tickMinute(1);
            var split=restore(batch,policy,goods);
            int n=2+rng.nextInt(4095);
            long total=batch.quote(good.id(),n).total();
            while(n>0){
                int part=1+rng.nextInt(n);
                var order=split.quote(good.id(),part);
                if(order.total()>0)split.commit(order,false);
                n-=part;
            }
            check(split.issued()<=total);
        }
    }
    public static void main(String[] args)throws Exception{
        discovery();
        var policy=new Market.Policy(1440,120,12,15,.35,0);
        var a=new Market.Good("test:a",Market.Direction.VENDOR_BUYS,"metals",10,1,100,60,256,0);
        var b=new Market.Good("test:b",Market.Direction.VENDOR_BUYS,"Metals",10,1,100,60,256,0);
        var c=new Market.Good("test:c",Market.Direction.VENDOR_BUYS,"food",10,1,100,60,256,0);
        var exclusive=new Market.Good("test:claim",Market.Direction.VENDOR_SELLS,"territory",2,2,2,60,32,0);
        var goods=List.of(a,b,c,exclusive);
        var m=new Market(policy,goods,100000,72);
        check(m.budget()==0);reject(m,m.quote(a.id(),4096));
        for(int i=0;i<60;i++)m.tickMinute(0);
        check(m.budget()==0&&m.playerHours()==0);
        for(int i=0;i<60;i++)m.tickMinute(2.5);
        close(m.playerHours(),2.5);check(m.budget()==150);
        close(view(m,a.id()).currency(),37.5);close(view(m,b.id()).currency(),37.5);
        close(view(m,c.id()).currency(),75);
        var clone=restore(m,policy,goods);check(Arrays.equals(save(m),save(clone)));
        double before=view(m,a.id()).marginal();var quote=m.quote(a.id(),4096);
        check(quote.total()>0&&quote.total()<=37);
        m.commit(quote,true);reject(m,quote);
        check(view(m,a.id()).marginal()<before);
        close(view(m,b.id()).currency(),37.5);close(view(m,c.id()).currency(),75);
        check(m.money()==100000+m.issued());
        for(int i=0;i<1000;i++){
            var q=m.quote(a.id(),4096);
            if(q.accepted()>0)m.commit(q,true);
            check(m.issued()<=37&&view(m,a.id()).currency()>=0);
        }
        check(m.quote(a.id(),4096).accepted()==0);
        for(int i=0;i<60;i++)m.tickMinute(2.5);
        check(m.quote(a.id(),4096).accepted()>0);
        var whole=restore(clone,policy,goods);var split=restore(clone,policy,goods);
        var q=whole.quote(c.id(),64);whole.commit(q,true);
        for(int i=0;i<8;i++){
            q=split.quote(c.id(),8);if(q.accepted()>0)split.commit(q,true);
        }
        check(split.issued()<=whole.issued()&&whole.issued()<=75);
        var old=m.quote(c.id(),4);m.tickMinute(1);reject(m,old);
        q=m.quote(exclusive.id(),4096);check(q.total()==8192&&q.accepted()==4096);
        m.commit(q,false);check(m.burned()==8192&&m.money()==100000+m.issued()-m.burned());
        var near=new Market(policy,List.of(c),Market.MAX_STOCK-1,2);
        for(int i=0;i<300;i++)near.tickMinute(.01);q=near.quote(c.id(),4096);check(q.total()==1);near.commit(q,true);
        check(near.money()==Market.MAX_STOCK&&near.budget()==0&&near.quote(c.id(),4096).accepted()==0);
        var next=m.reconfigure(policy,goods);
        close(next.playerHours(),m.playerHours());check(next.budget()==m.budget());
        check(Arrays.equals(save(next),save(restore(next,policy,goods))));
        var bytes=new ByteArrayOutputStream();
        try(var out=new DataOutputStream(bytes)){
            out.writeInt(4);out.writeUTF(policy.toString());
            for(long v:new long[]{7,100,10,4,20,5})out.writeLong(v);
            out.writeInt(1);out.writeUTF(c.toString());
            for(double v:new double[]{256,3,0,0,0,0,999})out.writeDouble(v);
            out.writeLong(12);out.writeLong(0);out.writeInt(0);out.writeLong(4);
        }
        var migrated=Market.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())),policy,List.of(c));
        check(migrated.money()==115&&migrated.issued()==20&&migrated.burned()==5);
        check(migrated.budget()==0&&migrated.referencePrice(c.id())==0&&view(migrated,c.id()).volume()==12);
        check(Arrays.equals(save(migrated),save(restore(migrated,policy,List.of(c)))));
        var stress=new Market(policy,goods,0,99);
        double funded=0;
        for(int i=0;i<2880;i++){
            double active=i%1440<720?0:3.5;
            stress.tickMinute(active);funded+=active;
            for(var good:List.of(a,b,c)){
                var order=stress.quote(good.id(),4096);if(order.accepted()>0)stress.commit(order,true);
            }
            check(stress.issued()+stress.budget()<=funded+1e-7&&stress.budget()>=0);
        }
        System.out.println("PASS: "+checks+" activity-budget market checks");
    }
}
