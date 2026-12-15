package dev.bruz.economy.core;
import java.nio.file.*;
import java.util.*;
public final class StoreTest {
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("bruz-test-");
        try{
            var s=MarketStore.open(root,id->true);if(s.canTrade()||s.quarantined())throw new AssertionError("default must disable live trade");
            var cfg=root.resolve("economy.properties");Files.writeString(cfg,Files.readString(cfg).replace("experimentalTrading=false","experimentalTrading=true"));
            s=MarketStore.open(root,id->true);if(!s.canTrade())throw new AssertionError("explicit flag");
            for(int i=0;i<168;i++)s.market.advance(10);s.save();var q=s.market.quote("minecraft:iron_ingot",1);if(q.accepted()!=1)throw new AssertionError("quote");
            UUID id=s.prepare(UUID.randomUUID(),q,0,"0:1->0");if(s.canTrade())throw new AssertionError("in-flight lock");
            var restarted=MarketStore.open(root,x->true);if(!restarted.quarantined()||restarted.canTrade())throw new AssertionError("prepared crash quarantine");
            s.market.commit(q,false);s.complete(id);restarted=MarketStore.open(root,x->true);if(!restarted.quarantined()||restarted.market.issued()!=q.total())throw new AssertionError("completed crash quarantine");
            s.checkpoint(false);restarted=MarketStore.open(root,x->true);if(restarted.quarantined()||!restarted.canTrade()||restarted.market.issued()!=q.total())throw new AssertionError("checkpoint");
            restarted.backup();if(!Files.exists(root.resolve("market.backup.bin")))throw new AssertionError("backup");
            System.out.println("PASS: store, prepare/restart, applied/restart, checkpoint and backup");
        }finally{try(var files=Files.walk(root)){for(Path p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
    }
}
