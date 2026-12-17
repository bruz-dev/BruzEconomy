package dev.bruz.economy.core;
import java.nio.file.*;
import java.util.*;
public final class StoreTest {
    static void upgrade(Path root)throws Exception{
        Files.createDirectories(root);
        Files.writeString(root.resolve("economy.properties"),"""
            experimentalTrading=true
            baseline=0
            dailyCap=240
            ammFee=0.02
            good.test\\:ore=VENDOR_BUYS,metals,2,1,4,60,256,0
            """);
        var good=new Market.Good("test:ore",Market.Direction.VENDOR_BUYS,"metals",2,1,4,60,256,0);
        try(var out=new java.io.DataOutputStream(Files.newOutputStream(root.resolve("market.bin")))){
            out.writeInt(5);
            out.writeUTF("Policy[dailyCap=240, fee=0.02, cost=1.0E-4, trialMinutes=360, step=0.08]");
            for(long v:new long[]{9,10,120,12,90,30})out.writeLong(v);
            out.writeDouble(2);out.writeDouble(240);
            out.writeInt(1);out.writeUTF(good.toString());
            for(double v:new double[]{256,2,0,0,0,0,7.25})out.writeDouble(v);
            out.writeLong(19);out.writeLong(90);out.writeInt(0);out.writeLong(12);
        }
        Files.writeString(root.resolve("pending.log"),"PREPARED");
        try{MarketStore.open(root,x->true);throw new AssertionError("pending upgrade");}
        catch(java.io.IOException expected){}
        Files.delete(root.resolve("pending.log"));
        MarketStore.open(root,x->true);
        var m=MarketStore.open(root,x->true).market;
        if(!Files.exists(root.resolve("pre-discovery.bin"))||m.playerHours()!=4||m.hour()!=2||
            m.views().getFirst().currency()!=7.25||m.views().getFirst().volume()!=19||m.money()!=70||
            m.burned()!=30||m.issued()!=90)throw new AssertionError("schema 5 upgrade");
    }
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("bruz-test-");
        try{
            upgrade(root.resolve("old"));
            var s=MarketStore.open(root,id->true);if(!s.canTrade()||s.quarantined())throw new AssertionError("fresh world readiness");
            var cfg=root.resolve("economy.properties");
            s.save();
            long reserve=s.market.budget();
            s=MarketStore.open(root,id->true);
            if(s.market.budget()!=reserve)throw new AssertionError("restart refill");
            Files.writeString(cfg,Files.readString(cfg).replace("experimentalTrading=true","experimentalTrading=false"));
            s=s.reload(id->true);
            if(s.canTrade()||s.market.budget()!=reserve)throw new AssertionError("pause");
            Files.writeString(cfg,Files.readString(cfg).replace("experimentalTrading=false","experimentalTrading=true").replace("dailyCap=240","dailyCap=300"));
            s=s.reload(id->true);
            if(!s.canTrade()||s.market.budget()!=reserve)throw new AssertionError("policy reload");
            for(int i=0;i<168;i++)s.market.tickMinute(10);s.save();var q=s.market.quote("minecraft:iron_ingot",64);if(q.accepted()!=64)throw new AssertionError("quote");
            UUID id=s.prepare(UUID.randomUUID(),q,0,"0:1->0");if(s.canTrade())throw new AssertionError("in-flight lock");
            var restarted=MarketStore.open(root,x->true);if(!restarted.quarantined()||restarted.canTrade())throw new AssertionError("prepared crash quarantine");
            for(boolean goods:new boolean[]{true,false}){
                s.stage(id,goods);
                if(!MarketStore.open(root,x->true).quarantined())throw new AssertionError("stage crash");
            }
            s.market.submit(new UUID(0,1),q);s.complete(id);restarted=MarketStore.open(root,x->true);if(!restarted.quarantined()||restarted.market.issued()!=0)throw new AssertionError("completed crash quarantine");
            s.checkpoint(false);restarted=MarketStore.open(root,x->true);if(restarted.quarantined()||!restarted.canTrade()||restarted.market.issued()!=0)throw new AssertionError("checkpoint");
            restarted.backup();if(!Files.exists(root.resolve("market.backup.bin")))throw new AssertionError("backup");
            Files.writeString(cfg,Files.readString(cfg)+"tag.test=VENDOR_BUYS,tagged,3,1,4,3,256,0\n");
            restarted=restarted.reload(x->true,key->List.of("minecraft:iron_ingot","minecraft:beetroot"));
            if(restarted.config.goods().stream().filter(g->g.sector().equals("tagged")).count()!=1)throw new AssertionError("tag overlap");
            var edit=restarted.settings();
            edit.setProperty("dailyCap","0");
            try{restarted.edit(edit,x->true,key->List.of());throw new AssertionError("invalid cap");}
            catch(IllegalArgumentException expected){}
            if(!restarted.settings().getProperty("dailyCap").equals("300"))throw new AssertionError("failed edit persisted");
            edit.setProperty("dailyCap","120");
            edit.setProperty("good.minecraft:apple","VENDOR_BUYS,food");
            var changed=restarted.edit(edit,x->true,k->List.of("minecraft:beetroot"));
            changed.market.setPrice("bruzeconomy:market_display",55);changed.save();
            changed=MarketStore.open(root,x->true,k->List.of("minecraft:beetroot"));
            if(changed.market.views().stream().anyMatch(v->v.id().equals("minecraft:apple")))throw new AssertionError("early activation");
            for(int i=0;i<4;i++)changed.measure(0);
            if(changed.market.views().stream().noneMatch(v->v.id().equals("minecraft:apple"))||changed.market.referencePrice("bruzeconomy:market_display")!=55||changed.market.ledger.claim(new UUID(0,1))!=q.total())throw new AssertionError("edit restart");
            edit.remove("good.minecraft:apple");
            changed=changed.edit(edit,x->true,k->List.of("minecraft:beetroot"));
            for(int i=0;i<4;i++)changed.measure(0);
            if(changed.market.views().stream().anyMatch(v->v.id().equals("minecraft:apple")))throw new AssertionError("remove");
            UUID player=new UUID(0,1);
            long issued=changed.market.ledger.issued();
            var tx=changed.prepare(player,null,0,"withdraw=1");
            changed.stage(tx,false);
            var crash=MarketStore.open(root,x->true,k->List.of("minecraft:beetroot"));
            if(!crash.quarantined()||crash.market.ledger.claim(player)!=issued)throw new AssertionError("ambiguous bank credit");
            changed.market.ledger.withdraw(player,1);
            changed.complete(tx);
            crash=MarketStore.open(root,x->true,k->List.of("minecraft:beetroot"));
            if(!crash.quarantined()||crash.market.ledger.claim(player)!=issued-Market.UNIT||crash.market.ledger.issued()!=issued)
                throw new AssertionError("withdrawal replay");
            System.out.println("PASS: store, prepare/restart, applied/restart, checkpoint and backup");
        }finally{try(var files=Files.walk(root)){for(Path p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
    }
}
