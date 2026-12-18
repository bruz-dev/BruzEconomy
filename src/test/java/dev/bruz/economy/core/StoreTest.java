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
    static void schemaSix(Path root)throws Exception{
        Files.createDirectories(root);
        Path file=root.resolve("market.bin");
        Files.writeString(root.resolve("economy.properties"),"""
            experimentalTrading=true
            baseline=0
            dailyCap=240
            good.test\\:ore=VENDOR_BUYS,metals
            good.test\\:shop=VENDOR_SELLS,shop,10,1,20,60,256,0
            """);
        var ore=Market.resource("test:ore","metals");
        var shop=new Market.Good("test:shop",Market.Direction.VENDOR_SELLS,"shop",10,1,20,60,256,0);
        try(var out=new java.io.DataOutputStream(Files.newOutputStream(file))){
            out.writeInt(6);out.writeUTF(Market.DEFAULT.toString());
            for(long x:new long[]{77,100,240,9,8,3})out.writeLong(x);
            for(double x:new double[]{1,60,1,2,.75})out.writeDouble(x);
            out.writeInt(2);
            for(var g:List.of(ore,shop)){
                out.writeUTF(g.toString());
                out.writeDouble(g.sell()?0:12);
                out.writeDouble(g.sell()?2.1234569:0);
                out.writeDouble(g.sell()?5:0);
                out.writeLong(10);out.writeLong(7);
            }
        }
        byte[] original=Files.readAllBytes(file);
        Files.writeString(root.resolve("pending.log"),"INVENTORY");
        try{MarketStore.open(root,x->true);throw new AssertionError("unresolved upgrade");}
        catch(java.io.IOException expected){}
        Files.delete(root.resolve("pending.log"));
        if(!Arrays.equals(original,Files.readAllBytes(file)))throw new AssertionError("mutated old state");
        // Interrupted after backup, before the snapshot rename.
        Files.copy(file,root.resolve("pre-clearing.bin"));
        var store=MarketStore.open(root,x->true);
        var m=store.market;
        if(m.ledger.opening()!=2123456||m.budget()!=2123456||m.money()!=105||m.issued()!=8||
            m.burned()!=3||m.referencePrice(shop.id())!=12||m.ledger.window()!=1||m.playerHours()!=1)
            throw new AssertionError("schema 6 import");
        UUID player=UUID.randomUUID();
        m.submit(player,m.quote(ore.id(),4));
        m.partialTicks=143;m.partialActivity=7;store.save();
        store=MarketStore.open(root,x->true);
        if(store.market.remaining()!=1057||store.market.partialActivity!=7)throw new AssertionError("partial second restore");
        Properties p=store.settings();
        p.setProperty("clearingSeconds","15");p.setProperty("hourlyRate","0");
        store=store.edit(p,x->true,k->List.of());
        for(int i=0;i<4;i++){
            store=MarketStore.open(root,x->true);
            if(store.measure(15)!=(i==3))throw new AssertionError("early/late clearing");
        }
        store=MarketStore.open(root,x->true);
        m=store.market;
        if(m.remaining()!=300||m.ledger.claim(player)!=2290122||m.ledger.window()!=2||
            m.ledger.earned()!=166666||!Arrays.equals(original,Files.readAllBytes(root.resolve("pre-clearing.bin"))))
            throw new AssertionError("boundary accounting");
        store.measure(15);
        if(store.market.ledger.claim(player)!=2290122||store.market.ledger.window()!=3||
            store.market.ledger.earned()!=166666)throw new AssertionError("duplicate or mispriced window");
    }
    static void schemaSeven(Path root)throws Exception{
        Files.createDirectories(root);
        Files.writeString(root.resolve("economy.properties"),"""
            experimentalTrading=true
            baseline=0
            dailyCap=240
            group.ore=100
            trends=true
            trend.ore=true,3,1
            good.test\\:ore=VENDOR_BUYS,ore
            """);
        var store=MarketStore.open(root,x->true);
        for(int i=0;i<240;i++)store.market.tickQuarter(15);
        UUID player=new UUID(0,19);
        var m=store.market;
        m.submit(player,m.quote("test:ore",1));m.tickMinute(0);
        m.tickQuarter(15);
        m.submit(player,m.quote("test:ore",2));
        long reserve=m.budget(),claim=m.ledger.claim(player);
        long window=m.ledger.window();
        store.save();
        Path snapshot=root.resolve("market.bin");
        byte[] old=Files.readAllBytes(snapshot);
        java.nio.ByteBuffer.wrap(old).putInt(7);Files.write(snapshot,old);
        Files.writeString(root.resolve("pending.log"),"PREPARED");
        try{MarketStore.open(root,x->true);throw new AssertionError("pending schema 7 upgrade");}
        catch(java.io.IOException expected){}
        Files.delete(root.resolve("pending.log"));
        store=MarketStore.open(root,x->true);m=store.market;
        if(!Arrays.equals(old,Files.readAllBytes(root.resolve("pre-weighted-budget.bin")))||
            java.nio.ByteBuffer.wrap(Files.readAllBytes(snapshot)).getInt()!=8||
            m.budget()!=reserve||m.ledger.claim(player)!=claim||m.ledger.window()!=window||
            m.ledger.total("test:ore")!=2)
            throw new AssertionError("schema 7 balances or orders lost");
        if(!store.draft.trendSetting("ore").equals("true,3.0"))
            throw new AssertionError("legacy trend import");
        store=MarketStore.open(root,x->true);
        store.market.tickMinute(0);
        if(store.market.ledger.claim(player)!=claim+reserve)
            throw new AssertionError("schema 7 settlement");
    }
    static void tagExclusions(Path root)throws Exception{
        Files.createDirectories(root);
        Files.writeString(root.resolve("economy.properties"),"""
            experimentalTrading=true
            baseline=0
            dailyCap=240
            group.metals=75
            group.food=25
            tag.test\\:ore=VENDOR_BUYS,metals
            """);
        java.util.function.Function<String,List<String>> tags=k->List.of("test:ore","test:second");
        var store=MarketStore.open(root,x->true,tags);
        if(store.config.goods().size()!=2)throw new AssertionError("tag expansion");
        var props=store.settings();
        props.setProperty("exclude.test:ore","true");
        store=store.edit(props,x->true,tags);
        if(store.draft.nodes().contains("test:ore"))throw new AssertionError("excluded tag resource still in draft");
        store=MarketStore.open(root,x->true,tags);
        if(store.config.goods().stream().anyMatch(g->g.id().equals("test:ore")))
            throw new AssertionError("tag exclusion lost on restart");
        for(int i=0;i<4;i++)store.measure(0);
        if(store.market.views().stream().anyMatch(v->v.id().equals("test:ore")))
            throw new AssertionError("tag exclusion not applied at clearing");
        props=store.settings();
        props.setProperty("good.test:ore","VENDOR_BUYS,food");
        store=store.edit(props,x->true,tags);
        if(store.config.goods().stream().noneMatch(g->g.id().equals("test:ore")&&g.sector().equals("food")))
            throw new AssertionError("explicit item must override exclusion and move category");
    }

    static void expandedCatalogue(Path root)throws Exception{
        var goods=Market.defaults();
        var resources=goods.stream().filter(Market.Good::sell).toList();
        var shop=goods.stream().filter(g->!g.sell()).toList();
        if(resources.size()!=32||shop.size()!=96||goods.size()>512||
            goods.stream().map(Market.Good::id).distinct().count()!=goods.size())
            throw new AssertionError("default catalogue size or duplicates");
        var guns=shop.stream().filter(g->g.id().startsWith("tacz:")).toList();
        if(guns.size()!=70||guns.stream().anyMatch(g->!DefaultCatalogue.recipeRules().contains("id:tacz:gun/"+g.id().substring(5))||
            g.base()<64||g.base()!=Math.rint(g.base())))
            throw new AssertionError("armory listing or recipe exclusion");
        if(DefaultCatalogue.shares().values().stream().mapToInt(Integer::intValue).sum()!=100||
            resources.stream().anyMatch(g->!DefaultCatalogue.weights().containsKey(g.id())||
                !DefaultCatalogue.shares().containsKey(g.sector())))
            throw new AssertionError("unfunded resource");
        var store=MarketStore.open(root,id->true);
        if(store.config.goods().size()!=goods.size()||store.draft.daily!=480*Market.UNIT||
            Math.abs(store.draft.sum-1)>1e-9||!store.draft.enabled||store.market.referencePrice("tacz:minigun")!=1600)
            throw new AssertionError("default config round trip");
        // 5,000 virtual residents shape demand; they do not earn any budget.
        // Twenty real active players over one hour earn exactly 20 * 20 Spurs.
        for(int i=0;i<240;i++)store.market.tickQuarter(15*20);
        if(store.market.ledger.earned()!=400*Market.UNIT||
            store.market.ledger.allocated()>store.market.ledger.earned()||
            Math.abs(store.market.views().stream().mapToDouble(Market.View::hourlyDemand).sum()-20)>1e-8)
            throw new AssertionError("Virtual demand must not mint or exceed the real-player budget");
        store.market.tickQuarter(0);
        if(store.market.ledger.earned()!=400*Market.UNIT)throw new AssertionError("Virtual population funded an empty server");
        // Optional mods may be absent; vanilla listings continue to work.
        var vanilla=MarketStore.open(root.resolve("vanilla"),id->id.startsWith("minecraft:"));
        if(vanilla.config.goods().isEmpty()||vanilla.config.goods().stream().anyMatch(g->!g.id().startsWith("minecraft:")))
            throw new AssertionError("optional mod resolution");
        Path old=root.resolve("existing");Files.createDirectories(old);
        Files.writeString(old.resolve("economy.properties"),"""
            experimentalTrading=true
            baseline=0
            dailyCap=240
            group.metals=100
            good.minecraft\\:iron_ingot=VENDOR_BUYS,metals
            good.tacz\\:glock_17=VENDOR_SELLS,custom,77
            exclude.minecraft\\:diamond=true
            tag.test=VENDOR_BUYS,metals
            """);
        java.util.function.Function<String,List<String>> tags=k->List.of("minecraft:gold_ingot");
        store=MarketStore.open(old,id->true,tags);
        for(int i=0;i<4;i++)store.measure(15);
        var props=store.settings();
        store.market.setPrice("tacz:glock_17",88);store.save();
        long reserve=store.market.ledger.reserve("minecraft:iron_ingot");
        int added=DefaultCatalogue.addMissing(props,store.config.goods());
        if(added!=goods.size()-4||props.containsKey("good.minecraft:diamond")||props.containsKey("good.minecraft:gold_ingot")||
            !props.getProperty("good.tacz:glock_17").equals("VENDOR_SELLS,custom,77")||
            !props.getProperty("group.metals").equals("100")||!props.getProperty("dailyCap").equals("240"))
            throw new AssertionError("import overwrote world settings");
        store=store.edit(props,id->true,tags);
        if(store.market.goods().size()!=3||store.market.ledger.reserve("minecraft:iron_ingot")!=reserve)
            throw new AssertionError("import changed active window");
        store=MarketStore.open(old,id->true,tags);
        for(int i=0;i<4;i++)store.measure(0);
        if(store.market.goods().size()!=goods.size()-1||store.market.referencePrice("tacz:glock_17")!=88||
            store.market.ledger.reserve("minecraft:iron_ingot")!=reserve||
            DefaultCatalogue.addMissing(store.settings(),store.config.goods())!=0)
            throw new AssertionError("import restart, activation, saved price or idempotence");
    }

    static void commodityProfile(Path root)throws Exception{
        Files.createDirectories(root);
        var basket=CommodityDemand.basket();
        if(CommodityDemand.VIRTUAL_RESIDENTS!=5000||basket.size()!=32||
            basket.stream().mapToLong(CommodityDemand.Commodity::virtualUnits).sum()!=284900||
            CommodityDemand.shares().get("metals")!=38||
            CommodityDemand.shares().values().stream().mapToInt(Integer::intValue).sum()!=100)
            throw new AssertionError("synthetic commodity profile");
        Set<String> resources=new HashSet<>();
        for(var good:Market.defaults())if(good.sell())resources.add(good.id());
        for(var excluded:List.of("minecraft:raw_iron","minecraft:iron_block","minecraft:cobblestone","minecraft:spruce_log",
                "minecraft:stripped_oak_log","minecraft:rotten_flesh","minecraft:wheat_seeds","minecraft:emerald","minecraft:charcoal",
                "createaddition:copper_wire","create:precision_mechanism","create:iron_sheet"))
            if(resources.contains(excluded))throw new AssertionError("Noncommodity listing "+excluded);
        if(!resources.equals(new HashSet<>(basket.stream().map(CommodityDemand.Commodity::id).toList())))
            throw new AssertionError("Procurement must match the demand basket");
        Files.writeString(root.resolve("economy.properties"),"""
            experimentalTrading=true
            baseline=1000
            dailyCap=240
            hourlyRate=12
            clearingSeconds=60
            trends=false
            group.old=100
            weight.createaddition\\:copper_wire=2
            trend.old=true,40
            good.createaddition\\:copper_wire=VENDOR_BUYS,old
            good.minecraft\\:iron_ingot=VENDOR_BUYS,old
            tag.test=VENDOR_BUYS,old
            good.tacz\\:glock_17=VENDOR_SELLS,custom,77
            good.minecraft\\:diamond=VENDOR_SELLS,custom,50
            exclude.minecraft\\:oak_log=true
            """);
        java.util.function.Function<String,List<String>> tags=k->List.of("minecraft:cobblestone");
        var store=MarketStore.open(root,id->true,tags);
        for(int i=0;i<4;i++)store.measure(15);
        var m=store.market;
        String wire="createaddition:copper_wire",iron="minecraft:iron_ingot",stone="minecraft:cobblestone";
        UUID player=UUID.randomUUID();
        var sale=m.quote(wire,1);
        if(sale.total()<=0)throw new AssertionError("old reserve");
        m.submit(player,sale);
        long dormant=m.ledger.reserve(stone),retained=m.ledger.reserve(iron);
        m.setPrice("tacz:glock_17",88);
        m.commit(m.quote("tacz:glock_17",1),false);
        long burned=m.burned();
        store.save();
        var props=store.settings();
        int conflicts=DefaultCatalogue.replaceProcurement(props,m.goods());
        if(conflicts!=1||props.containsKey("good."+wire)||props.containsKey("tag.test")||
            props.containsKey("group.old")||props.containsKey("weight."+wire)||props.containsKey("trend.old")||
            !props.getProperty("good.minecraft:diamond").equals("VENDOR_SELLS,custom,50")||
            !props.getProperty("hourlyRate").equals("12")||!props.getProperty("dailyCap").equals("240")||
            !props.getProperty("baseline").equals("1000")||!props.getProperty("trends").equals("true")||
            !props.containsKey("good.minecraft:oak_log"))
            throw new AssertionError("Commodity profile did not replace only procurement");
        store=store.edit(props,id->true,tags);
        if(store.market.ledger.total(wire)!=1||store.market.goods().size()!=5||
            store.config.goods().size()!=33||!store.draft.enabled||
            store.draft.daily!=288*Market.UNIT||Math.abs(store.draft.sum-1)>1e-9||
            store.market.burned()!=burned)
            throw new AssertionError("Profile must queue safely and retain settlement");
        store=MarketStore.open(root,id->true,tags);
        for(int i=0;i<4;i++)store.measure(0);
        m=store.market;
        if(!m.policyBudget().enabled||m.goods().size()!=33||m.goods().stream().anyMatch(g->g.id().equals(wire)||g.id().equals(stone))||
            m.ledger.reserve(stone)!=dormant||m.ledger.reserve(iron)!=retained||
            m.ledger.claim(player)!=sale.total()||m.burned()!=burned||m.referencePrice("tacz:glock_17")!=88)
            throw new AssertionError("Commodity activation, dormant reserves, old submissions or fixed shop price");
        store=MarketStore.open(root,id->true,tags);
        var again=store.settings();
        DefaultCatalogue.replaceProcurement(again,store.market.goods());
        if(!again.equals(store.settings()))throw new AssertionError("Commodity profile not idempotent");
        var ironView=m.views().stream().filter(v->v.id().equals(iron)).findFirst().orElseThrow();
        var wheatView=m.views().stream().filter(v->v.id().equals("minecraft:wheat")).findFirst().orElseThrow();
        if(ironView.hourlyDemand()<=wheatView.hourlyDemand())throw new AssertionError("Industrial demand should exceed a staple crop");
    }

    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("bruz-test-");
        try{
            expandedCatalogue(root.resolve("expanded"));
            commodityProfile(root.resolve("commodities"));
            schemaSeven(root.resolve("seven"));
            tagExclusions(root.resolve("exclusions"));
            schemaSix(root.resolve("six"));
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
            Files.writeString(cfg,Files.readString(cfg).replace("experimentalTrading=false","experimentalTrading=true").replace("dailyCap=480","dailyCap=300"));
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
            restarted=restarted.reload(x->true,key->List.of("minecraft:iron_ingot","test:tagged"));
            if(restarted.config.goods().stream().filter(g->g.sector().equals("tagged")).count()!=1)throw new AssertionError("tag overlap");
            var edit=restarted.settings();
            edit.setProperty("dailyCap","0");
            try{restarted.edit(edit,x->true,key->List.of());throw new AssertionError("invalid cap");}
            catch(IllegalArgumentException expected){}
            if(!restarted.settings().getProperty("dailyCap").equals("300"))throw new AssertionError("failed edit persisted");
            edit.setProperty("dailyCap","120");
            edit.setProperty("good.test:extra","VENDOR_BUYS,food");
            var changed=restarted.edit(edit,x->true,k->List.of("test:tagged"));
            changed.market.setPrice("bruzeconomy:market_display",55);changed.save();
            changed=MarketStore.open(root,x->true,k->List.of("test:tagged"));
            if(changed.market.views().stream().anyMatch(v->v.id().equals("test:extra")))throw new AssertionError("early activation");
            for(int i=0;i<4;i++)changed.measure(0);
            if(changed.market.views().stream().noneMatch(v->v.id().equals("test:extra"))||changed.market.referencePrice("bruzeconomy:market_display")!=55||changed.market.ledger.claim(new UUID(0,1))!=q.total())throw new AssertionError("edit restart");
            edit.remove("good.test:extra");
            changed=changed.edit(edit,x->true,k->List.of("test:tagged"));
            for(int i=0;i<4;i++)changed.measure(0);
            if(changed.market.views().stream().anyMatch(v->v.id().equals("test:extra")))throw new AssertionError("remove");
            UUID player=new UUID(0,1);
            long issued=changed.market.ledger.issued();
            var tx=changed.prepare(player,null,0,"withdraw=1");
            changed.stage(tx,false);
            var crash=MarketStore.open(root,x->true,k->List.of("test:tagged"));
            if(!crash.quarantined()||crash.market.ledger.claim(player)!=issued)throw new AssertionError("ambiguous bank credit");
            changed.market.ledger.withdraw(player,1);
            changed.complete(tx);
            crash=MarketStore.open(root,x->true,k->List.of("test:tagged"));
            if(!crash.quarantined()||crash.market.ledger.claim(player)!=issued-Market.UNIT||crash.market.ledger.issued()!=issued)
                throw new AssertionError("withdrawal replay");
            System.out.println("PASS: store, prepare/restart, applied/restart, checkpoint and backup");
        }finally{try(var files=Files.walk(root)){for(Path p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
    }
}
