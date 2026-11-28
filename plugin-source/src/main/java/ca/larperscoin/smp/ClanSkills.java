package ca.larperscoin.smp;

import java.util.Map;

/** Pure progression rules, shared by menus, gameplay and regression tests. */
final class ClanSkills {
    static final int MAX_RANK=5;
    enum Skill {
        MERCHANT("marchand","Marchand","GOLD_INGOT"), STORAGE("entrepot","Entrepôt","CHEST"),
        RECRUIT("recruteur","Recruteur","PLAYER_HEAD"), WARRIOR("guerrier","Guerrier","IRON_SWORD"),
        MINER("mineur","Mineur","IRON_PICKAXE"), LUMBERJACK("bucheron","Bûcheron","IRON_AXE"),
        FARMER("agriculteur","Agriculteur","WHEAT"), FISHER("pecheur","Pêcheur","FISHING_ROD"),
        QUESTS("quetes","Quêtes","BOOK"), TREASURER("tresorier","Trésorier","GOLD_BLOCK"),
        DIPLOMAT("diplomate","Diplomate","PAPER"), PRESTIGE("prestige","Prestige","NETHER_STAR");
        final String id,label,material;
        Skill(String id,String label,String material){this.id=id;this.label=label;this.material=material;}
        static Skill find(String id){for(Skill s:values())if(s.id.equalsIgnoreCase(id))return s;return null;}
    }
    private ClanSkills(){}
    static int rank(int value){return Math.max(0,Math.min(MAX_RANK,value));}
    static long available(int level,long weeklyPoints,Map<Skill,Integer> ranks){
        long earned=Math.max(0L,(long)level-1)+Math.max(0L,weeklyPoints);
        long spent=0;for(int value:ranks.values())spent+=rank(value);
        return Math.max(0,earned-spent);
    }
    static boolean sameClan(String displayed,String current){return displayed!=null&&displayed.equals(current);}
    static boolean chestQuoteValid(int expectedPaid,int expectedCapacity,double expectedPrice,int paid,int capacity,double price,boolean busy){
        return !busy&&paid>=1&&paid<7&&capacity>=paid&&capacity<7&&expectedPaid==paid&&expectedCapacity==capacity
            &&Double.isFinite(price)&&price>0&&Double.compare(expectedPrice,price)==0;
    }
    static boolean canUpgrade(int rank,long available){return rank>=0&&rank<MAX_RANK&&available>=1;}
    static double tax(double base,int rank){return Math.max(0,base-0.5*rank(rank));}
    static int capacityLevel(int paid,int rank){return Math.min(7,Math.max(1,paid)+rank(rank));}
    static int members(int rank){return 100+5*rank(rank);}
    static int alliances(int rank){return 5+2*rank(rank);}
    static long bankLimit(int rank){return 1_000_000L*(1+rank(rank));}
    static long xpTenths(int base,int rank){return Math.max(0L,base)*(10L+rank(rank));}
    static int questOptions(int rank){return 1+rank(rank);}
    static boolean newWeek(String last,String period){return last==null||last.compareTo(period)<0;}
}
