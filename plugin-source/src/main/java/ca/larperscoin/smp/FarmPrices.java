package ca.larperscoin.smp;

import java.util.*;

/** Gross sale ceilings only. Neither shop purchases nor player listings use these rates. */
final class FarmPrices {
    private FarmPrices() {}
    private static final Map<String,Double> limits = new HashMap<>();
    private static void tier(double limit,String names) {
        for(String name:names.trim().split("\\s+"))
            if(limits.put(name,limit)!=null)throw new IllegalArgumentException("Duplicate farm rate: "+name);
    }
    static {
        tier(.01,"cobblestone cobbled_deepslate stone basalt smooth_basalt blackstone netherrack dirt coarse_dirt moss_block moss_carpet snow snowball powder_snow bamboo kelp dried_kelp cactus sugar_cane bamboo_sapling cobweb melon_slice wheat_seeds beetroot_seeds pumpkin_seeds melon_seeds rotten_flesh feather egg blue_egg brown_egg bone_meal string stick flint gravel dripstone_block pointed_dripstone grass_block short_grass tall_grass vine seagrass hanging_roots azalea flowering_azalea");
        tier(.03,"wheat potato carrot beetroot poisonous_potato sweet_berries glow_berries cocoa_beans nether_wart brown_mushroom red_mushroom red_mushroom_block brown_mushroom_block mushroom_stem pumpkin carved_pumpkin bone arrow spider_eye ink_sac glow_ink_sac resin_clump glowstone_dust redstone slime_ball magma_cream honeycomb apple chicken cooked_chicken cooked_beef cooked_porkchop cooked_mutton cooked_rabbit cooked_salmon cooked_cod rabbit_hide sugar paper charcoal ice mud clay_ball clay sand red_sand soul_sand rooted_dirt twisting_vines weeping_vines crimson_fungus warped_fungus crimson_roots warped_roots nether_sprouts crimson_nylium warped_nylium poppy dandelion cornflower oxeye_daisy blue_orchid allium azure_bluet lilac sunflower rose_bush peony lily_of_the_valley wither_rose pink_petals sea_pickle lily_pad");
        tier(.05,"melon gunpowder ender_pearl leather beef porkchop mutton rabbit rabbit_foot cod salmon tropical_fish pufferfish prismarine_shard prismarine_crystals breeze_rod wind_charge amethyst_shard amethyst_cluster glass glowstone quartz honey_bottle coal turtle_scute phantom_membrane armadillo_scute experience_bottle book sculk sculk_vein sculk_catalyst");
        tier(.10,"blaze_rod blaze_powder trident nautilus_shell ominous_bottle ghast_tear fermented_spider_eye chorus_fruit popped_chorus_fruit chorus_flower obsidian crying_obsidian fire_charge shulker_shell glass_bottle turtle_egg sniffer_egg packed_ice blue_ice");
        tier(.01,"iron_nugget gold_nugget copper_nugget");
        tier(.09,"iron_ingot gold_ingot copper_ingot");
        tier(.25,"emerald lapis_lazuli saddle name_tag totem_of_undying crossbow bow fishing_rod chainmail_helmet chainmail_chestplate chainmail_leggings chainmail_boots");
    }
    static double rate(String key) {
        Double value=limits.get(key);
        if(value!=null)return value;
        if(key.endsWith("_leaves")||key.endsWith("_sapling")||key.endsWith("_planks")||key.endsWith("_carpet")||key.endsWith("_tulip"))return .01;
        if(key.endsWith("_log")||key.endsWith("_wood")||key.endsWith("_hyphae")||key.endsWith("_stem")||key.endsWith("_wool")||key.endsWith("_dye")||key.endsWith("_propagule")||key.endsWith("_wart_block")||key.equals("baked_potato"))return .03;
        return Double.POSITIVE_INFINITY;
    }
    static Map<String,Double> derived(Map<String,Double> seeds,List<RecipeEconomy.Rule> rules){
        // Only propagate when every ingredient has a farmable alternative.
        Map<String,Double> cost=new HashMap<>(seeds);
        for(int round=0;round<128;round++){
            boolean changed=false;
            for(var rule:rules){
                if(rule.quantity()<=0||rule.ingredients().isEmpty())continue;
                double sum=0;
                for(var choices:rule.ingredients()){
                    double best=Double.POSITIVE_INFINITY;
                    for(String key:choices)best=Math.min(best,cost.getOrDefault(key,Double.POSITIVE_INFINITY));
                    sum+=best;
                    if(!Double.isFinite(sum))break;
                }
                double candidate=Math.max(.01,sum/rule.quantity());
                if(candidate<cost.getOrDefault(rule.output(),Double.POSITIVE_INFINITY)-1e-10){
                    cost.put(rule.output(),candidate);changed=true;
                }
            }
            if(!changed)break;
        }
        cost.replaceAll((k,v)->Math.round(v*10000)/10000.0);
        return Map.copyOf(cost);
    }
}
