package ca.larperscoin.smp;
import java.util.*;
public class FarmPricesTest {
    static void expect(double actual,double expected){
        if(Math.abs(actual-expected)>1e-8||!Double.isFinite(actual))throw new AssertionError(actual+" != "+expected);
    }
    static RecipeEconomy.Rule rule(String out,int count,String in,int n){
        return new RecipeEconomy.Rule(out,count,Collections.nCopies(n,List.of(in)));
    }
    public static void main(String[] args){
        var seeds=new HashMap<String,Double>();
        for(String k:List.of("sugar_cane","iron_ingot","wheat","kelp","oak_log","rotten_flesh","gold_nugget","cobblestone","gunpowder"))
            seeds.put(k,FarmPrices.rate(k));
        var rules=List.of(rule("dried_kelp_block",1,"dried_kelp",9),rule("dried_kelp",1,"kelp",1),
            rule("paper",3,"sugar_cane",3),rule("iron_block",1,"iron_ingot",9),rule("iron_ingot",9,"iron_block",1),
            rule("bread",1,"wheat",3),rule("oak_planks",4,"oak_log",1),rule("diamond_block",1,"diamond",9));
        var caps=FarmPrices.derived(seeds,rules);
        expect(caps.get("sugar_cane")*64,.64);expect(caps.get("paper"),.01);
        expect(caps.get("iron_block"),.81);expect(caps.get("bread"),.09);
        expect(caps.get("dried_kelp_block"),.09);expect(caps.get("oak_planks"),.01);
        expect(caps.get("rotten_flesh"),.01);expect(caps.get("gunpowder"),.05);
        if(caps.containsKey("diamond_block")||Double.isFinite(FarmPrices.rate("diamond")))throw new AssertionError("diamond");
        if(!caps.equals(FarmPrices.derived(caps,rules)))throw new AssertionError("repeat");
        System.out.println("PASS farm prices and recipes");
    }
}