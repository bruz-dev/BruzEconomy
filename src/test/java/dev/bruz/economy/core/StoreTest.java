package dev.bruz.economy.core;
import java.nio.file.*;
import java.util.*;
public final class StoreTest {
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("bruz-test-");
        try{
            var s=MarketStore.open(root,id->true);if(!s.canTrade()||s.quarantined())throw new AssertionError("fresh world readiness");
            var cfg=root.resolve("economy.properties");
            if(!s.market.openReserve() || s.market.budget()>Market.DEFAULT.dailyCap()/4)throw new AssertionError("opening reserve");
            s.save();
            long reserve=s.market.budget();
            s=MarketStore.open(root,id->true);
            if(s.market.openReserve()||s.market.budget()!=reserve)throw new AssertionError("restart refill");
            Files.writeString(cfg,Files.readString(cfg).replace("experimentalTrading=true","experimentalTrading=false"));
            s=s.reload(id->true);
            if(s.canTrade()||s.market.budget()!=reserve)throw new AssertionError("pause");
            Files.writeString(cfg,Files.readString(cfg).replace("experimentalTrading=false","experimentalTrading=true").replace("dailyCap=240","dailyCap=300"));
            s=s.reload(id->true);
            if(!s.canTrade()||s.market.budget()!=reserve)throw new AssertionError("policy reload");
            for(int i=0;i<168;i++)s.market.tickMinute(10);s.save();var q=s.market.quote("minecraft:iron_ingot",4);if(q.accepted()!=4)throw new AssertionError("quote");
            UUID id=s.prepare(UUID.randomUUID(),q,0,"0:1->0");if(s.canTrade())throw new AssertionError("in-flight lock");
            var restarted=MarketStore.open(root,x->true);if(!restarted.quarantined()||restarted.canTrade())throw new AssertionError("prepared crash quarantine");
            for(boolean goods:new boolean[]{true,false}){
                s.stage(id,goods);
                if(!MarketStore.open(root,x->true).quarantined())throw new AssertionError("stage crash");
            }
            s.market.commit(q,false);s.complete(id);restarted=MarketStore.open(root,x->true);if(!restarted.quarantined()||restarted.market.issued()!=q.total())throw new AssertionError("completed crash quarantine");
            s.checkpoint(false);restarted=MarketStore.open(root,x->true);if(restarted.quarantined()||!restarted.canTrade()||restarted.market.issued()!=q.total())throw new AssertionError("checkpoint");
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
            edit.setProperty("good.minecraft:apple","VENDOR_BUYS,food,2,1,4,2,128,0");
            var changed=restarted.edit(edit,x->true,k->List.of("minecraft:beetroot"));
            changed.market.setPrice("minecraft:apple",3);changed.save();
            changed=MarketStore.open(root,x->true,k->List.of("minecraft:beetroot"));
            if(changed.market.views().stream().noneMatch(v->v.id().equals("minecraft:apple")&&v.marginal()==3)||changed.market.issued()!=q.total())throw new AssertionError("edit restart");
            edit.remove("good.minecraft:apple");
            if(changed.edit(edit,x->true,k->List.of("minecraft:beetroot")).market.views().stream().anyMatch(v->v.id().equals("minecraft:apple")))throw new AssertionError("remove");
            System.out.println("PASS: store, prepare/restart, applied/restart, checkpoint and backup");
        }finally{try(var files=Files.walk(root)){for(Path p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
    }
}
