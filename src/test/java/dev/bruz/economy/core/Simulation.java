package dev.bruz.economy.core;
import java.util.*;
import java.nio.file.*;

/** Same 24 hours of online time, production and deposits at every cadence. */
public final class Simulation {
    public static void main(String[] args)throws Exception{
        System.out.println("seconds utilization solo priceSD meanWait dustMicro pairs clears snapshotUs income/units");
        for(int seconds:new int[]{15,60,300,900,3600})run(seconds);
    }
    static void run(int seconds)throws Exception{
        Path root=Files.createTempDirectory("clearing");
        try{
            Files.writeString(root.resolve("economy.properties"),"""
                experimentalTrading=true
                baseline=0
                dailyCap=240
                good.test\\:ore=VENDOR_BUYS,industrial
                good.test\\:rare=VENDOR_BUYS,thin
                clearingSeconds="""+seconds+"\n");
            var store=MarketStore.open(root,x->true);
            var m=store.market;
            UUID[] players={new UUID(0,1),new UUID(0,2),new UUID(0,3),new UUID(0,4)};
            int[] volumes=new int[4];
            long wait=0,dust=0,saveTime=0;
            int samples=0,solo=0,sales=0,pairs=0,clears=0;
            double sum=0,squares=0;
            int width=seconds/15;
            for(int i=0;i<5760;i++){
                // Continuous factory, intermittent rival, hourly hoard and thin market.
                int[] lots={64,i%7==0?32:0,i%240==239?1024:0,i%121==0?1:0};
                for(int j=0;j<4;j++)if(lots[j]>0){
                    String id=j==3?"test:rare":"test:ore";
                    m.submit(players[j],m.quote(id,lots[j]));
                    volumes[j]+=lots[j];
                    wait+=(width-i%width)*15;sales++;
                }
                m.tickQuarter(i%480<60?0:90);
                CoreTest.conservation(m);
                if((i+1)%width!=0)continue;
                clears++;
                for(String id:List.of("test:ore","test:rare")){
                    int participants=0;
                    for(UUID player:players)if(m.ledger.last(id,player).window()==m.ledger.window()-1)participants++;
                    if(participants==0)continue;
                    pairs+=participants;
                    if(participants==1)solo++;
                    samples++;
                    dust+=m.ledger.reserve(id);
                    double price=m.ledger.price(id);
                    sum+=price;squares+=price*price;
                }
                if(clears<=20){
                    long start=System.nanoTime();store.save();saveTime+=System.nanoTime()-start;
                }
            }
            System.out.printf(Locale.ROOT,"%d %.5f %.4f %.6f %.1f %d %d %d %.1f",seconds,
                (double)m.ledger.issued()/m.ledger.allocated(),(double)solo/samples,Math.sqrt(squares/samples-Math.pow(sum/samples,2)),
                (double)wait/sales,dust,pairs,clears,saveTime/20000d);
            for(int j=0;j<4;j++)System.out.printf(Locale.ROOT," %.5f/%d",m.ledger.claim(players[j])/1e6,volumes[j]);
            System.out.println();
        }finally{try(var paths=Files.walk(root)){for(var file:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(file);}}
    }
}
