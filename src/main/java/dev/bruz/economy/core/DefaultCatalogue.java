package dev.bruz.economy.core;

import java.util.*;

/**
 * Default factions-pack catalogue. Resources share a finite procurement budget; the
 * listed weights are relative within their sector, not fixed sell prices.
 * Shop prices are whole Spurs and never participate in procurement.
 */
public final class DefaultCatalogue {
    private static final List<Market.Good> GOODS;
    private static final Set<String> RECIPES;
    static {
        List<Market.Good> goods=new ArrayList<>();
        Set<String> recipes=new TreeSet<>();
        // Only primary commodities in a canonical tradable form. Manufactured
        // components and interchangeable variants remain part of private trade.
        for(var commodity:CommodityDemand.basket())goods.add(Market.resource(commodity.id(),commodity.sector()));

        // Infrastructure and optional convenience gear. No creative-mode items.
        shop(goods,"bruzfactions:claimblock","territory",16,1); recipes.add("out:bruzfactions:claimblock");
        shop(goods,"bruzfactions:large_claimblock","territory",360,25); recipes.add("out:bruzfactions:large_claimblock");
        shop(goods,"bruzterrain:prospector","exploration",80,0); recipes.add("out:bruzterrain:prospector");
        shop(goods,"bruzeconomy:market_display","information",48,0); recipes.add("out:bruzeconomy:market_display");
        shop(goods,"create:extendo_grip","engineering",180,0); recipes.add("out:create:extendo_grip");
        shop(goods,"create:wand_of_symmetry","engineering",280,0); recipes.add("out:create:wand_of_symmetry");
        shop(goods,"create:netherite_backtank","engineering",520,0); recipes.add("out:create:netherite_backtank");
        shop(goods,"create:netherite_diving_helmet","engineering",320,0); recipes.add("out:create:netherite_diving_helmet");
        shop(goods,"create:netherite_diving_boots","engineering",280,0); recipes.add("out:create:netherite_diving_boots");
        shop(goods,"create_jetpack:jetpack","aviation",340,0); recipes.add("out:create_jetpack:jetpack");
        shop(goods,"minecraft:elytra","exploration",720,0);
        shop(goods,"minecraft:shulker_shell","exploration",52,0);
        shop(goods,"minecraft:heart_of_the_sea","exploration",160,0);
        shop(goods,"minecraft:echo_shard","exploration",44,0);
        shop(goods,"minecraft:nether_star","relics",440,0);
        shop(goods,"minecraft:enchanted_golden_apple","relics",300,0);
        shop(goods,"minecraft:heavy_core","relics",620,0);
        shop(goods,"minecraft:trident","relics",320,0);
        shop(goods,"minecraft:totem_of_undying","relics",120,0);
        shop(goods,"minecraft:netherite_upgrade_smithing_template","relics",180,0);
        shop(goods,"minecraft:snout_armor_trim_smithing_template","relics",130,0);
        shop(goods,"minecraft:silence_armor_trim_smithing_template","relics",380,0);
        shop(goods,"minecraft:ward_armor_trim_smithing_template","relics",140,0);
        shop(goods,"minecraft:spire_armor_trim_smithing_template","relics",160,0);
        shop(goods,"minecraft:flow_armor_trim_smithing_template","relics",210,0);
        shop(goods,"minecraft:bolt_armor_trim_smithing_template","relics",150,0);

        // TaCZ default gun pack, 1.21.1 upstream index: all 70 distinct variant IDs.
        // The category is used by the exchange UI; prices are gameplay progression tiers.
        guns(goods,recipes,"sidearms","m1911=64","glock_17=80","cz75=80","m9a4=88","p320=88","hk_mk23=100","tec_9=110","b93r=120","rhino357=104","taurus943=112","taurus500=156","deagle=160");
        guns(goods,recipes,"shotguns","db_short=76","db_long=96","m1897=110","m870=136","m1014=192","spas_12=220","aa12=360");
        guns(goods,recipes,"smgs","uzi=120","hk_mp5a5=152","ump45=176","hk_mp7a1=224","p90=248","vector45=280");
        guns(goods,recipes,"rifles","m1866=128","springfield1873=116","sks_tactical=152","type_81=184","m16a1=192","ak47=216","ak74m=224","qbz_95=232","m16a4=248","g36k=256","hk_g3=270","fn_fal=280","m4a1=288","scar_l=304","aug=312","ak12=320","mk18=336","qbz_191=344","hk416d=352","mcx_spear_lt=368","urgi=392","scar_h=400","hcar=420");
        guns(goods,recipes,"marksman","kar98=144","m700=208","svd=320","mk14=364","spr15hb=388","scar_mk20=440","ai_awp=480","mrad=540","m95=620","m107=700","hm50b=760","timeless50=880");
        guns(goods,recipes,"support","rpk=360","m249=480","pkm=540","fn_evolys=640","m320=720","rpg7=880","minigun=1600");
        guns(goods,recipes,"prestige","deagle_golden=900","lonetrail=1200","qr_24=1050");
        recipes.add("out:bruzeconomy:vendor");
        GOODS=List.copyOf(goods);
        RECIPES=Set.copyOf(recipes);
    }

    private DefaultCatalogue(){}
    private static void shop(List<Market.Good> goods,String id,String category,int price,int chunks){
        goods.add(new Market.Good(id,Market.Direction.VENDOR_SELLS,category,price,price,price,60,256,chunks));
    }
    private static void guns(List<Market.Good> goods,Set<String> recipes,String sector,String... entries){
        for(String entry:entries){
            String[] fields=entry.split("=");
            shop(goods,"tacz:"+fields[0],sector,Integer.parseInt(fields[1]),0);
            recipes.add("id:tacz:gun/"+fields[0]);
        }
    }
    public static List<Market.Good> goods(){return GOODS;}
    public static Set<String> recipeRules(){return RECIPES;}
    public static Map<String,String> weights(){return CommodityDemand.weights();}
    public static Map<String,Integer> shares(){return CommodityDemand.shares();}
    static String row(Market.Good g){
        return g.sell()?"VENDOR_BUYS,"+g.sector():"VENDOR_SELLS,"+g.sector()+","+(long)Math.ceil(g.base())+","+g.chunkEquivalent();
    }
    static void appendBudget(StringBuilder b){
        CommodityDemand.budgetSettings().forEach((key,value)->
            b.append(key.replace(":","\\:")).append('=').append(value).append('\n'));
    }

    /**
     * Deliberately replace only the procurement catalogue and its demand policy.
     * Exact shop rows, active shop IDs and the world-wide funding rate remain intact.
     * Existing claims and accumulated pools are migrated by MarketStore.edit.
     * Returns the number of commodity IDs skipped due to a conflicting shop direction.
     */
    public static int replaceProcurement(Properties settings,Collection<Market.Good> active){
        Set<String> activeShop=new HashSet<>();
        active.stream().filter(g->!g.sell()).forEach(g->activeShop.add(g.id()));
        for(String key:settings.stringPropertyNames()){
            if(key.startsWith("tag.")||key.startsWith("group.")||key.startsWith("weight.")||key.startsWith("trend.")||
                key.startsWith("good.")&&settings.getProperty(key).startsWith("VENDOR_BUYS,"))
                settings.remove(key);
        }
        int conflicts=0;
        for(var g:goods())if(g.sell()){
            String key="good."+g.id();
            if(settings.containsKey(key)||activeShop.contains(g.id())){conflicts++;continue;}
            settings.setProperty(key,row(g));
        }
        CommodityDemand.budgetSettings().forEach(settings::setProperty);
        return conflicts;
    }

    /**
     * An operator can opt into the expansion without resetting their own listings,
     * tag assignments, exclusions, prices, policy or balances. A custom budget needs
     * manual allocation of new sectors, rather than silently diverting existing funds.
     */
    public static int addMissing(Properties settings,Collection<Market.Good> resolved){
        Set<String> existing=new HashSet<>();
        resolved.forEach(g->existing.add(g.id()));
        int added=0;
        Map<String,String> demand=CommodityDemand.budgetSettings();
        for(var g:goods()){
            String key="good."+g.id();
            if(settings.containsKey(key)||existing.contains(g.id())||"true".equals(settings.getProperty("exclude."+g.id())))continue;
            settings.setProperty(key,row(g));
            if(g.sell()){
                settings.putIfAbsent("weight."+g.id(),weights().get(g.id()));
                settings.putIfAbsent("trend."+g.id(),demand.get("trend."+g.id()));
            }
            added++;
        }
        if(added>0&&settings.stringPropertyNames().stream().noneMatch(k->k.startsWith("group."))&&
            resolved.stream().filter(Market.Good::sell).allMatch(g->shares().containsKey(g.sector().toLowerCase(Locale.ROOT))))
            shares().forEach((name,share)->{
                settings.setProperty("group."+name,Integer.toString(share));
                settings.putIfAbsent("trend."+name,demand.get("trend."+name));
            });
        return added;
    }
}
