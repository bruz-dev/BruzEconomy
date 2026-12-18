package dev.bruz.economy.core;

import java.util.*;

/**
 * Default factions-pack catalogue. Resources share a finite procurement budget; the
 * listed weights are relative within their sector, not fixed sell prices.
 * Shop prices are whole Spurs and never participate in procurement.
 */
public final class DefaultCatalogue {
    private static final List<Market.Good> GOODS;
    private static final Map<String,String> WEIGHTS;
    private static final Map<String,Integer> SHARES;
    private static final Set<String> RECIPES;
    static {
        List<Market.Good> goods=new ArrayList<>();
        Map<String,String> weights=new TreeMap<>();
        Map<String,Integer> shares=new LinkedHashMap<>();
        Set<String> recipes=new TreeSet<>();
        // Bulk inputs earn a small share; processed and specialised goods reward industry.
        shares.put("agriculture",15);
        resources(goods,weights,"agriculture","0.35","minecraft","wheat_seeds beetroot_seeds pumpkin_seeds melon_seeds sugar_cane bamboo kelp cactus");
        resources(goods,weights,"agriculture","0.7","minecraft","wheat carrot potato beetroot pumpkin melon_slice apple sweet_berries glow_berries cocoa_beans brown_mushroom red_mushroom");
        resources(goods,weights,"agriculture","1.25","minecraft","bread baked_potato dried_kelp_block cookie pumpkin_pie paper sugar hay_block");
        resources(goods,weights,"agriculture","1.5","create","wheat_flour dough bar_of_chocolate sweet_roll chocolate_glazed_berries honeyed_apple");
        resources(goods,weights,"agriculture","1.0","createaddition","cake_base cake_base_baked straw");

        shares.put("forestry",7);
        resources(goods,weights,"forestry","0.45","minecraft","oak_log spruce_log birch_log jungle_log acacia_log dark_oak_log mangrove_log cherry_log crimson_stem warped_stem");
        resources(goods,weights,"forestry","0.65","minecraft","oak_sapling spruce_sapling birch_sapling jungle_sapling acacia_sapling dark_oak_sapling mangrove_propagule cherry_sapling");
        resources(goods,weights,"forestry","1.2","minecraft","bamboo_block stripped_oak_log stripped_spruce_log stripped_birch_log stripped_jungle_log stripped_acacia_log stripped_dark_oak_log stripped_mangrove_log stripped_cherry_log stripped_crimson_stem stripped_warped_stem");

        shares.put("livestock",5);
        resources(goods,weights,"livestock","0.6","minecraft","egg chicken porkchop beef mutton rabbit cod salmon rotten_flesh bone string spider_eye feather");
        resources(goods,weights,"livestock","1.5","minecraft","cooked_chicken cooked_porkchop cooked_beef cooked_mutton cooked_rabbit cooked_cod cooked_salmon leather rabbit_hide honeycomb ink_sac glow_ink_sac");
        resources(goods,weights,"livestock","1","minecraft","white_wool");

        shares.put("metals",20);
        resources(goods,weights,"metals","0.65","minecraft","raw_iron raw_copper raw_gold");
        resources(goods,weights,"metals","1.5","minecraft","iron_ingot copper_ingot gold_ingot");
        resources(goods,weights,"metals","1","create","raw_zinc crushed_raw_iron crushed_raw_copper crushed_raw_gold crushed_raw_zinc");
        resources(goods,weights,"metals","1.5","create","zinc_ingot");
        resources(goods,weights,"metals","2.5","createaddition","electrum_ingot");
        resources(goods,weights,"metals","2.0","createbigcannons","cast_iron_ingot bronze_ingot steel_ingot");
        resources(goods,weights,"metals","4.0","createbigcannons","nethersteel_ingot");
        resources(goods,weights,"metals","1.75","create","iron_sheet copper_sheet golden_sheet");
        resources(goods,weights,"metals","2.0","createaddition","zinc_sheet electrum_sheet");

        shares.put("construction",8);
        resources(goods,weights,"construction","0.15","minecraft","cobblestone cobbled_deepslate stone netherrack dirt");
        resources(goods,weights,"construction","0.4","minecraft","sand red_sand gravel clay_ball granite diorite andesite basalt blackstone tuff calcite sandstone red_sandstone");
        resources(goods,weights,"construction","1","minecraft","glass brick terracotta mud_bricks stone_bricks deepslate_bricks deepslate_tiles smooth_stone polished_blackstone_bricks white_concrete");
        resources(goods,weights,"construction","1.25","minecraft","obsidian crying_obsidian quartz_block prismarine_bricks dark_prismarine");
        resources(goods,weights,"construction","1.25","create","andesite_alloy metal_girder industrial_iron_block andesite_casing copper_casing");
        resources(goods,weights,"construction","2.5","create","brass_casing railway_casing");

        shares.put("fuel",6);
        resources(goods,weights,"fuel","0.5","minecraft","charcoal coal dried_kelp");
        resources(goods,weights,"fuel","1.5","minecraft","blaze_rod blaze_powder");
        resources(goods,weights,"fuel","1.25","create","cinder_flour");
        resources(goods,weights,"fuel","2.5","create","blaze_cake");
        resources(goods,weights,"fuel","0.5","createaddition","biomass");
        resources(goods,weights,"fuel","1.25","createaddition","biomass_pellet");

        shares.put("electrical",12);
        resources(goods,weights,"electrical","1.0","minecraft","redstone glowstone_dust");
        resources(goods,weights,"electrical","1.4","minecraft","repeater comparator observer daylight_detector redstone_lamp");
        resources(goods,weights,"electrical","1.75","create","rose_quartz polished_rose_quartz");
        resources(goods,weights,"electrical","3.5","create","electron_tube transmitter");
        resources(goods,weights,"electrical","0.8","createaddition","copper_wire iron_wire gold_wire electrum_wire");
        resources(goods,weights,"electrical","1.5","createaddition","copper_rod iron_rod gold_rod electrum_rod brass_rod");
        resources(goods,weights,"electrical","3.0","createaddition","connector large_connector redstone_relay");

        shares.put("components",19);
        resources(goods,weights,"components","1.5","create","brass_ingot shaft cogwheel large_cogwheel fluid_pipe belt_connector chute depot pulp cardboard");
        resources(goods,weights,"components","2.0","create","gearbox vertical_gearbox propeller whisk brass_hand mechanical_pump encased_fan track");
        resources(goods,weights,"components","4.0","create","precision_mechanism sturdy_sheet crushing_wheel mechanical_press mechanical_mixer mechanical_crafter flywheel smart_chute");
        resources(goods,weights,"components","2.0","create","powdered_obsidian");
        resources(goods,weights,"components","2.5","createaddition","diamond_grit");
        resources(goods,weights,"components","4.0","createaddition","electric_motor alternator rolling_mill");

        shares.put("specialist",8);
        resources(goods,weights,"specialist","1.0","minecraft","quartz lapis_lazuli amethyst_shard flint gunpowder slime_ball");
        resources(goods,weights,"specialist","2.0","minecraft","prismarine_shard prismarine_crystals magma_cream ender_pearl ghast_tear phantom_membrane turtle_scute armadillo_scute");
        resources(goods,weights,"specialist","2.5","minecraft","emerald");
        resources(goods,weights,"specialist","4.0","minecraft","diamond ancient_debris netherite_scrap");
        resources(goods,weights,"specialist","3.0","minecraft","chorus_fruit popped_chorus_fruit sponge nautilus_shell rabbit_foot");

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
        WEIGHTS=Map.copyOf(weights);
        SHARES=Map.copyOf(shares);
        RECIPES=Set.copyOf(recipes);
    }

    private DefaultCatalogue(){}
    private static void resources(List<Market.Good> goods,Map<String,String> weights,
                                  String sector,String weight,String namespace,String names){
        for(String name:names.split(" ")){
            String id=namespace+":"+name;
            if(weights.put(id,weight)!=null)throw new IllegalStateException("Duplicate default resource "+id);
            goods.add(Market.resource(id,sector));
        }
    }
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
    public static Map<String,String> weights(){return WEIGHTS;}
    public static Map<String,Integer> shares(){return SHARES;}
    static String row(Market.Good g){
        return g.sell()?"VENDOR_BUYS,"+g.sector():"VENDOR_SELLS,"+g.sector()+","+(long)Math.ceil(g.base())+","+g.chunkEquivalent();
    }
    static void appendBudget(StringBuilder b){
        shares().entrySet().stream().sorted(Map.Entry.comparingByKey())
            .forEach(e->b.append("group.").append(e.getKey()).append('=').append(e.getValue()).append('\n'));
        weights().entrySet().stream().sorted(Map.Entry.comparingByKey())
            .forEach(e->b.append("weight.").append(e.getKey().replace(":","\\:")).append('=').append(e.getValue()).append('\n'));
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
        for(var g:goods()){
            String key="good."+g.id();
            if(settings.containsKey(key)||existing.contains(g.id())||"true".equals(settings.getProperty("exclude."+g.id())))continue;
            settings.setProperty(key,row(g));
            if(g.sell())settings.putIfAbsent("weight."+g.id(),weights().get(g.id()));
            added++;
        }
        if(added>0&&settings.stringPropertyNames().stream().noneMatch(k->k.startsWith("group."))&&
            resolved.stream().filter(Market.Good::sell).allMatch(g->shares().containsKey(g.sector().toLowerCase(Locale.ROOT))))
            shares().forEach((name,share)->settings.setProperty("group."+name,Integer.toString(share)));
        return added;
    }
}
