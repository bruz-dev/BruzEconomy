package dev.bruz.economy.core;

import java.math.BigDecimal;
import java.util.*;

/**
 * A synthetic industrial demand basket, not an extra source of currency.
 * Each commodity has a nominal daily quantity per 1,000 virtual residents and an
 * economic value index. Relative expenditure funds the existing finite market budget.
 * These are balancing assumptions, not guaranteed amounts or fixed procurement prices.
 */
public final class CommodityDemand {
    public static final int VIRTUAL_RESIDENTS=5000;
    public record Commodity(String id,String sector,int unitsPerThousand,int valueIndex,int volatility){
        public Commodity {
            if(unitsPerThousand<=0||valueIndex<=0||volatility<0)throw new IllegalArgumentException("Invalid demand");
        }
        public long virtualUnits(){return (long)unitsPerThousand*VIRTUAL_RESIDENTS/1000;}
        public long expenditure(){return (long)unitsPerThousand*valueIndex;}
        public String weight(){return BigDecimal.valueOf(expenditure(),3).stripTrailingZeros().toPlainString();}
    }
    private static final Map<String,Integer> SECTOR_VOLATILITY=Map.of(
        "agriculture",10,
        "livestock",12,
        "forestry",20,
        "construction",25,
        "fuel",15,
        "metals",25,
        "minerals",18,
        "industrial",22);
    private static final List<Commodity> BASKET=List.of(
        // agriculture
        new Commodity("minecraft:wheat","agriculture",4400,1,10),
        new Commodity("minecraft:potato","agriculture",2600,1,10),
        new Commodity("minecraft:carrot","agriculture",1900,1,10),
        new Commodity("minecraft:sugar_cane","agriculture",1500,1,14),

        // livestock
        new Commodity("minecraft:beef","livestock",1000,2,12),
        new Commodity("minecraft:porkchop","livestock",900,2,12),
        new Commodity("minecraft:chicken","livestock",1100,2,12),
        new Commodity("minecraft:leather","livestock",700,3,14),
        new Commodity("minecraft:white_wool","livestock",800,2,14),

        // forestry
        new Commodity("minecraft:oak_log","forestry",8500,1,14),

        // construction
        new Commodity("minecraft:sand","construction",4800,1,15),
        new Commodity("minecraft:gravel","construction",2800,1,15),
        new Commodity("minecraft:clay_ball","construction",2400,1,16),

        // fuel
        new Commodity("minecraft:coal","fuel",4500,2,15),
        new Commodity("createaddition:biomass","fuel",1500,1,18),

        // metals
        new Commodity("minecraft:iron_ingot","metals",3200,3,15),
        new Commodity("minecraft:copper_ingot","metals",2500,2,18),
        new Commodity("create:zinc_ingot","metals",1000,2,20),
        new Commodity("create:brass_ingot","metals",1100,4,20),
        new Commodity("createbigcannons:steel_ingot","metals",1500,5,20),
        new Commodity("createbigcannons:cast_iron_ingot","metals",1200,3,18),
        new Commodity("createbigcannons:bronze_ingot","metals",500,4,22),
        new Commodity("minecraft:gold_ingot","metals",450,5,22),
        new Commodity("createaddition:electrum_ingot","metals",220,6,25),
        new Commodity("createbigcannons:nethersteel_ingot","metals",55,12,30),

        // minerals
        new Commodity("minecraft:redstone","minerals",2500,2,18),
        new Commodity("minecraft:quartz","minerals",1300,2,18),
        new Commodity("minecraft:obsidian","minerals",400,3,20),
        new Commodity("minecraft:diamond","minerals",180,8,25),
        new Commodity("minecraft:netherite_scrap","minerals",25,18,30),

        // industrial
        new Commodity("minecraft:slime_ball","industrial",700,2,20),
        new Commodity("minecraft:gunpowder","industrial",750,2,22));
    private static final Map<String,Integer> SHARES=sectorShares();
    private static final Map<String,String> WEIGHTS=itemWeights();

    private CommodityDemand(){}
    public static List<Commodity> basket(){return BASKET;}
    public static Map<String,Integer> shares(){return SHARES;}
    public static Map<String,String> weights(){return WEIGHTS;}
    private static Map<String,String> itemWeights(){
        var weights=new TreeMap<String,String>();
        for(var item:BASKET){
            if(weights.put(item.id(),item.weight())!=null)throw new IllegalStateException("Duplicate commodity "+item.id());
        }
        return Collections.unmodifiableMap(weights);
    }
    private static Map<String,Integer> sectorShares(){
        var spend=new TreeMap<String,Long>();
        for(var item:BASKET)spend.merge(item.sector(),item.expenditure(),Math::addExact);
        if(!spend.keySet().equals(SECTOR_VOLATILITY.keySet()))throw new IllegalStateException("Missing sector policy");
        long total=spend.values().stream().mapToLong(Long::longValue).sum();
        var result=new TreeMap<String,Integer>();
        for(var e:spend.entrySet())result.put(e.getKey(),(int)(100*e.getValue()/total));
        // Largest-remainder rounding gives exact 100% without arbitrary manual sector shares.
        int remaining=100-result.values().stream().mapToInt(Integer::intValue).sum();
        var remainder=new ArrayList<>(spend.keySet());
        remainder.sort(Comparator.<String>comparingLong(k->100*spend.get(k)%total).reversed().thenComparing(Comparator.naturalOrder()));
        for(int i=0;i<remaining;i++)result.merge(remainder.get(i),1,Integer::sum);
        return Collections.unmodifiableMap(result);
    }
    public static Map<String,String> budgetSettings(){
        var settings=new TreeMap<String,String>();
        settings.put("trends","true");
        shares().forEach((sector,share)->settings.put("group."+sector,Integer.toString(share)));
        SECTOR_VOLATILITY.forEach((sector,volatility)->settings.put("trend."+sector,"true,"+volatility));
        for(var item:BASKET){
            settings.put("weight."+item.id(),item.weight());
            settings.put("trend."+item.id(),"true,"+item.volatility());
        }
        return Collections.unmodifiableMap(settings);
    }
}
