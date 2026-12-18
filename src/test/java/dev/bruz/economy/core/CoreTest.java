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
    static final UUID ALICE=new UUID(0,1),BOB=new UUID(0,2);
    static final String ORE="test:ore";
    static void conservation(Market m){
        var l=m.ledger;
        check(l.allocated()<=l.earned()&&l.issued()+m.budget()==l.allocated()+l.opening());
    }
    static void submit(Market m,UUID id,int quantity){m.submit(id,m.quote(ORE,quantity));}
    static void clearing()throws Exception{
        var goods=List.of(Market.resource(ORE,"ore"));
        var m=new Market(Market.DEFAULT,goods,0,9);
        for(int i=0;i<240;i++)m.tickQuarter(15);
        check(m.ledger.reserve(ORE)==10000000&&m.issued()==0);
        var split=m.copy();
        var accounts=m.copy();
        submit(m,ALICE,10);submit(m,BOB,100);
        for(int i=0;i<100;i++)submit(split,BOB,1);
        submit(split,ALICE,10);
        submit(accounts,ALICE,10);submit(accounts,BOB,50);submit(accounts,new UUID(0,3),50);
        check(m.ledger.total(ORE)==110&&m.ledger.issued()==0);
        for(int i=0;i<3;i++)m.tickQuarter(0);
        var stale=m.quote(ORE,1);
        m=m.copy();
        check(m.remaining()==300&&m.ledger.total(ORE)==110);
        m.tickQuarter(0);split.tickMinute(0);accounts.tickMinute(0);
        check(m.ledger.claim(ALICE)==909090&&m.ledger.claim(BOB)==9090909&&m.budget()==1);
        check(split.ledger.claim(ALICE)==909090&&split.ledger.claim(BOB)==9090909);
        check(accounts.ledger.issued()<=m.ledger.issued());
        try{m.submit(ALICE,stale);throw new AssertionError();}catch(IllegalStateException expected){}
        submit(m,ALICE,1);m.tickMinute(0);
        check(m.ledger.claim(ALICE)==909091&&m.ledger.total(ORE)==0);
        m.ledger.withdraw(BOB,9);m=m.copy();
        check(m.ledger.claim(BOB)==90909&&m.money()==10&&m.ledger.outstanding()==1000000);
        check(Clearing.payout(Long.MAX_VALUE,Long.MAX_VALUE-1,Long.MAX_VALUE)==Long.MAX_VALUE-1);
        conservation(m);
        Properties p=new Properties();p.setProperty("hourlyRate","0.000001");
        m.configure(new Budget(p,goods,240));
        for(int i=0;i<240;i++){m.tickQuarter(15);if(i%25==0)m=m.copy();}
        check(m.budget()==1);
        p.setProperty("group.ore","0");
        m.configure(new Budget(p,goods,240));
        submit(m,ALICE,1);m.tickMinute(0);
        check(m.quote(ORE,1).accepted()==0);
    }
    static void trends()throws Exception{
        var goods=List.of(Market.resource(ORE,"ore"),Market.resource("test:silver","ore"),Market.resource("test:food","food"));
        var m=new Market(Market.DEFAULT,goods,0,42);
        Properties p=new Properties();
        p.setProperty("group.ore","80");p.setProperty("group.food","40");
        p.setProperty("trends","true");p.setProperty("trend.ore","true,100");
        p.setProperty("weight."+ORE,"3");
        p.setProperty("trend."+ORE,"false,50");
        p.setProperty("curve","1,0,0,0,0,0,0");
        m.configure(new Budget(p,goods,240));
        close(m.shares().get(ORE),.75);
        var demand=m.policyBudget();
        var high=demand.effective(Map.of("ore",new double[]{10,0,0,0,0,0,0}));
        var low=demand.effective(Map.of("ore",new double[]{-10,0,0,0,0,0,0}));
        check(high.get("ore")>.999&&low.get("ore")<.001);
        boolean moved=false;
        for(int i=0;i<24000;i++){
            m.tickQuarter(i%15);
            var s=m.shares();
            close(s.get("ore")+s.get("food"),1);
            close(s.get(ORE)+s.get("test:silver"),1);
            check(s.get("ore")>=0&&s.get("food")>=0);
            moved|=Math.abs(s.get("ore")-2d/3)>.05;
            conservation(m);
        }
        check(moved);
        var clone=m.copy();
        m.tickMinute(1);clone.tickMinute(1);
        check(Arrays.equals(save(m),save(clone)));
        p.setProperty("trends","false");p.setProperty("group.ore","20");
        m.configure(new Budget(p,goods,240));
        close(m.shares().get("ore"),.2);
        long before=m.ledger.allocated();
        m.tickMinute(60);
        check(m.ledger.allocated()-before==6000000);
        // Zero weights stop new funding without erasing accumulated reserves.
        p.setProperty("weight."+ORE,"0");
        var zero=new Budget(p,goods,240);
        close(zero.effective(Map.of()).get(ORE),0);
        close(zero.effective(Map.of()).get("test:silver"),1);
        p.setProperty("weight.test:silver","0");
        var empty=new Budget(p,goods,240);
        close(empty.effective(Map.of()).get("test:silver"),0);
        p.remove("weight."+ORE);p.remove("weight.test:silver");
        long reserve=m.ledger.reserve(ORE);
        submit(m,ALICE,1);
        m=m.reconfigure(Market.DEFAULT,List.of(),new Budget(p,List.of(),240));
        m.tickMinute(0);
        check(m.ledger.claim(ALICE)==reserve&&m.views().isEmpty());
        long silver=m.ledger.reserve("test:silver");
        m=m.copy().reconfigure(Market.DEFAULT,goods,new Budget(p,goods,240));
        m.tickMinute(1);
        check(m.ledger.reserve("test:silver")==silver);
    }
    static void horizons(){
        var random=new Random(71);
        double[] z=new double[7];
        double fast=0,slow=0;
        for(int n=0;n<10000;n++){
            double a=z[0],b=z[6];
            Budget.evolve(z,random,3600);
            fast+=Math.pow(z[0]-a,2);slow+=Math.pow(z[6]-b,2);
        }
        check(slow<fast/100);
        Properties p=new Properties();
        var goods=List.of(Market.resource(ORE,"ore"));
        for(String invalid:List.of("-1","Infinity","NaN")){
            p.setProperty("group.ore",invalid);
            try{new Budget(p,goods,240);throw new AssertionError("invalid budget");}
            catch(IllegalArgumentException expected){}
        }
        p.setProperty("group.ore","120");
        close(new Budget(p,goods,240).baseline("ore"),1);
        p.setProperty("group.ore","30");
        p.setProperty("group.empty","70");
        var m=new Market(Market.DEFAULT,goods,0,33);
        m.configure(new Budget(p,goods,240));
        m.tickMinute(60);
        check(m.ledger.earned()==10000000&&m.ledger.allocated()==3000000);
    }
    static void extremePrices()throws Exception{
        var goods=List.of(Market.resource(ORE,"ore"));
        var m=new Market(Market.DEFAULT,goods,0,11);
        for(int i=0;i<240;i++)m.tickQuarter(1500000);
        long reserve=m.ledger.reserve(ORE);
        check(reserve==1_000_000_000_000L);
        close(m.referencePrice(ORE),1_000_000);
        submit(m,ALICE,1);m.tickMinute(0);
        check(m.ledger.claim(ALICE)==reserve);
        close(m.ledger.price(ORE),1_000_000);
        m.tickQuarter(1);
        long tiny=m.ledger.reserve(ORE);
        submit(m,ALICE,4096);
        for(int i=0;i<100;i++)submit(m,BOB,4096);
        m.tickMinute(0);
        check(m.ledger.price(ORE)<.000001&&m.ledger.price(ORE)>0);
        check(m.ledger.claim(ALICE)-reserve<=tiny);
        conservation(m);
    }
    static void catalogueQuery(){
        check(CatalogueQuery.matches(" MeTaLs ","Iron Ingot","minecraft:iron_ingot","metals"));
        check(CatalogueQuery.matches("minecraft:iron_ingot","Iron Ingot","minecraft:iron_ingot","metals"));
        check(CatalogueQuery.matches("iron ingot","Iron Ingot","minecraft:iron_ingot","metals"));
        check(CatalogueQuery.matches("metals iron","Iron Ingot","minecraft:iron_ingot","metals"));
        check(!CatalogueQuery.matches("metals gold","Iron Ingot","minecraft:iron_ingot","metals"));
        check(CatalogueQuery.matches("category:metals","Iron Ingot","minecraft:iron_ingot","metals"));
        check(!CatalogueQuery.matches("category:metals","Metals Guide","test:metals_guide","information"));
        check(CatalogueQuery.matches("category:advanced tech","Gear","test:gear","advanced_tech"));
        check(CatalogueQuery.matches("advanced tech gear","Gear","test:gear","advanced-tech"));
        check(CatalogueQuery.matches("uncategorised","Gear","test:gear",""));
        check(CatalogueQuery.matches("  ","Gear","test:gear","general"));
        record Listing(String id,String name,String category){}
        var listings=List.of(
            new Listing("test:z","Apple","metals"),
            new Listing("test:c","Coal","fuel"),
            new Listing("test:b","Apple","Metals"),
            new Listing("test:a","Zinc","metals"),
            new Listing("test:d","Diamond","specialist"));
        var sorted=listings.stream().sorted(CatalogueQuery.byCategory(Listing::category,Listing::name,Listing::id))
            .map(Listing::id).toList();
        check(sorted.equals(List.of("test:c","test:b","test:z","test:a","test:d")));
        check(listings.stream().sorted(CatalogueQuery.byName(Listing::name,Listing::id)).findFirst().orElseThrow().id().equals("test:b"));
    }

    public static void main(String[] args)throws Exception{
        catalogueQuery();
        extremePrices();
        horizons();
        clearing();trends();
        var policy=new Market.Policy(1440,120,12,15,.35,0);
        var c=new Market.Good("test:c",Market.Direction.VENDOR_BUYS,"food",10,1,100,60,256,0);
        var exclusive=new Market.Good("test:claim",Market.Direction.VENDOR_SELLS,"territory",2,2,2,60,32,0);
        var m=new Market(policy,List.of(c,exclusive),10000,9);
        var q=m.quote(exclusive.id(),4096);
        check(q.total()==8192);m.commit(q,false);reject(m,q);
        check(m.burned()==8192&&m.money()==1808);
        // Fixed prices survive purchases, activity, restart and old bounds.
        var fixed=new Market.Good("test:fixed",Market.Direction.VENDOR_SELLS,"shop",10,1,20,1,32,0);
        var shop=new Market(policy,List.of(c,fixed),10000,9);
        var order=shop.quote(fixed.id(),3);
        check(order.total()==30);shop.commit(order,false);
        check(shop.referencePrice(fixed.id())==10&&shop.quote(fixed.id(),3).total()==30);
        shop.tickMinute(100);
        check(shop.referencePrice(fixed.id())==10);
        var stale=shop.quote(fixed.id(),1);
        shop.setPrice(fixed.id(),55);
        reject(shop,stale);
        check(shop.quote(fixed.id(),3).total()==165);
        shop=restore(shop,policy,List.of(c,fixed));
        check(shop.referencePrice(fixed.id())==55);
        shop.tickMinute(100);
        check(shop.quote(fixed.id(),3).total()==165);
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
        System.out.println("PASS: "+checks+" activity-budget market checks");
    }
}
