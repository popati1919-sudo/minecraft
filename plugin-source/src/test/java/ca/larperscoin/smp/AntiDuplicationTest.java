package ca.larperscoin.smp;

import java.util.Arrays;
import java.util.Random;

/** Executable regression checks; no external test dependency or live server required. */
public final class AntiDuplicationTest {
    private static int checks;
    private static void check(boolean condition,String name){
        checks++;if(!condition)throw new AssertionError(name);
    }
    private static void reject(Runnable action,String name){
        try{action.run();throw new AssertionError(name);}catch(IllegalArgumentException|ArithmeticException expected){checks++;}
    }
    private static void receiptTests()throws Exception{
        var dir=java.nio.file.Files.createTempDirectory("larry-receipt-");
        var path=dir.resolve("player.dat");
        try{
            String key="larperscoin:trade_123";
            for(int mode=0;mode<3;mode++){
                try(var out=new java.io.DataOutputStream(new java.util.zip.GZIPOutputStream(java.nio.file.Files.newOutputStream(path)))){
                    out.writeByte(10);out.writeUTF("");
                    out.writeByte(10);out.writeUTF(mode==1?"NotPlayerPdc":"BukkitValues");
                    out.writeByte(1);out.writeUTF(key);out.writeByte(mode==2?0:1);
                    out.writeByte(0);out.writeByte(0);
                }
                check(PlayerReceipt.exists(path,key)==(mode==0),"disk receipt "+mode);
            }
            java.nio.file.Files.writeString(path,"invalid");
            try{PlayerReceipt.exists(path,key);throw new AssertionError("malformed NBT accepted");}
            catch(java.io.IOException expected){checks++;}
        }finally{java.nio.file.Files.deleteIfExists(path);java.nio.file.Files.deleteIfExists(dir);}
    }
    private static void recipeTests(){
        var prices=java.util.Map.of("log",0.20,"plank",0.20,"stick",0.20);
        var rules=java.util.List.of(new RecipeEconomy.Rule("plank",4,java.util.List.of(java.util.List.of("log"))),new RecipeEconomy.Rule("stick",4,java.util.List.of(java.util.List.of("plank"),java.util.List.of("plank"))));
        var caps=RecipeEconomy.ceilings(prices,rules);
        check(caps.get("plank")*4<=prices.get("log"),"no direct recipe arbitrage");
        check(caps.get("stick")*8<=prices.get("log"),"no chained recipe arbitrage");
        check(RecipeEconomy.ceilings(prices,java.util.List.of(new RecipeEconomy.Rule("plank",4,java.util.List.of(java.util.List.of("missing"))))).get("plank")>0,"unknown ingredients not free");
    }
    private record Stack(String type,String metadata,int count){}
    private static void itemTests(){
        var before=java.util.List.of(new Stack("diamond","plain",32),new Stack("book","enchanted",1));
        var valid=java.util.List.of(new Stack("diamond","plain",16),new Stack("diamond","plain",16),new Stack("book","enchanted",1));
        var duplicate=java.util.List.of(new Stack("diamond","plain",64),new Stack("book","enchanted",1));
        var missing=java.util.List.of(new Stack("diamond","plain",31),new Stack("book","enchanted",1));
        var changed=java.util.List.of(new Stack("diamond","plain",32),new Stack("book","plain",1));
        java.util.function.BiPredicate<Stack,Stack> similar=(a,b)->a.type.equals(b.type)&&a.metadata.equals(b.metadata);
        check(AntiDuplication.conserves(before,valid,Stack::count,similar),"stack splitting preserves quantity");
        check(!AntiDuplication.conserves(before,duplicate,Stack::count,similar),"reject duplicated stack");
        check(!AntiDuplication.conserves(before,missing,Stack::count,similar),"reject missing item");
        check(!AntiDuplication.conserves(before,changed,Stack::count,similar),"reject changed metadata");
    }
    private static void loadBudgetTests(){
        var budget=new TransactionBudget();
        var players=new java.util.UUID[100];
        for(int i=0;i<100;i++)players[i]=new java.util.UUID(0,i+1);
        for(int tick=0;tick<100;tick++){
            long time=tick*50_000_000L;
            int accepted=0;
            for(var player:players)if(budget.acquire(tick,time,player))accepted++;
            check(accepted==1,"one disk-intensive transfer per tick under 100 simultaneous requests");
        }
        var pairBudget=new TransactionBudget();
        check(pairBudget.acquire(0,0,players[0],players[1]),"trade consumes shared budget");
        check(!pairBudget.acquire(1,50_000_000L,players[1]),"trade participants have cooldown");
        check(pairBudget.acquire(5,250_000_000L,players[1]),"cooldown expires");
    }
    private static void marketAndQueueTests(){
        long combat=CombatPolicy.until(1000);
        check(CombatPolicy.secondsLeft(1000,combat)==20,"combat starts at twenty seconds");
        check(CombatPolicy.secondsLeft(20999,combat)==1,"combat stays locked until exact expiration");
        check(CombatPolicy.secondsLeft(21000,combat)==0,"combat expires after twenty seconds");
        check(CombatPolicy.secondsLeft(15000,CombatPolicy.until(15000))==20,"new hit refreshes timer");
        check(CombatPolicy.progress(1000,combat)==1.0,"boss bar starts full");
        check(CombatPolicy.progress(11000,combat)==0.5,"boss bar half after ten seconds");
        check(CombatPolicy.progress(21000,combat)==0.0,"boss bar empty at expiry");
        check(CombatPolicy.progress(22000,combat)==0.0,"boss bar never negative");
        long travel=CombatPolicy.travelUntil(1000);
        check(CombatPolicy.secondsLeft(1000,travel)==30,"travel cooldown starts at thirty seconds");
        check(CombatPolicy.secondsLeft(30999,travel)==1,"travel cooldown remains until expiration");
        check(CombatPolicy.secondsLeft(31000,travel)==0,"travel cooldown expires after thirty seconds");
        check(MarketPolicy.steps(0,511)==0,"no rapid repricing below threshold");
        check(MarketPolicy.steps(511,512)==1,"threshold immediately reached");
        check(MarketPolicy.steps(512,1536)==2,"additional blocks of 512 trigger");
        check(MarketPolicy.fastPrice(1,1,1)==0.88,"12 percent immediate cut");
        check(MarketPolicy.fastPrice(0.50,1,10)==0.40,"60 percent base floor");
        check(MarketPolicy.fastPrice(0.01,0.01,10)==0.01,"minimum price unchanged");
        check(Math.abs(MarketPolicy.net(0.0095,1)-0.0095)<1e-9,"gross minimum does not waive tax");
        check(MarketPolicy.net(0.095,10)==0.095,"tax on stack at gross minimum");
        check(MarketPolicy.unpricedSales(512,512)==0,"rapidly repriced volume excluded");
        check(MarketPolicy.periodicPrice(0.88,512,512)==0.88,"no second cut for same sales");
        check(MarketPolicy.periodicPrice(0.88,1024,512)==0.7744,"only new sales lower price");
        check(MarketPolicy.unpricedSales(5,10)==0,"legacy overcount cannot increase prices");
        check(!MarketPolicy.safeSale(0.0099),"unsafe arbitrage suspended");
        check(MarketPolicy.canAdmit(99,false),"last ordinary seat");
        check(!MarketPolicy.canAdmit(100,false),"ordinary queue at capacity");
        check(!MarketPolicy.canAdmit(105,false),"ordinary queue after staff overflow");
        check(MarketPolicy.canAdmit(100,true),"staff bypass at capacity");
        check(MarketPolicy.canAdmit(105,true),"staff bypass above capacity");
    }
    private static void idleMarketTests(){
        long start=1_000_000L,interval=MarketPolicy.IDLE_MILLIS;
        check(!MarketPolicy.idleDue(start+interval-1,start,0,0),"no rise before six hours");
        check(MarketPolicy.idleDue(start+interval,start,0,0),"first six hours without purchase");
        check(!MarketPolicy.idleDue(start+interval,start,start+1000,0),"purchase restarts inactivity");
        check(!MarketPolicy.idleDue(start+interval+1,start,0,start+interval),"no repeated rise");
        check(MarketPolicy.idleDue(start+2*interval,start,0,start+interval),"second idle period");
        check(MarketPolicy.idlePrice(1,1,1)==1.01,"one percent of base");
        check(MarketPolicy.idlePrice(1.01,1,1)==1.02,"linear idle rises");
        check(MarketPolicy.idlePrice(.01,.01,1)==.0101,"four decimals");
        check(MarketPolicy.idlePrice(100,100,2)==102,"admin rate change");
        check(MarketPolicy.idlePrice(100,100,0)==100,"disabled");
        check(MarketPolicy.idlePrice(109.8,100,2)==110,"cap last step");
        check(MarketPolicy.idlePrice(140,100,1)==140,"preserve legacy high prices");
        check(!MarketPolicy.validIdleRate(-1)&&!MarketPolicy.validIdleRate(101)&&!MarketPolicy.validIdleRate(Double.NaN),"reject invalid rates");
        check(!MarketPolicy.validIdleRate(0.00001)&&MarketPolicy.validIdleRate(0.0001),"four decimal rate");
    }
    private static void clanSkillTests(){
        var ranks=new java.util.EnumMap<ClanSkills.Skill,Integer>(ClanSkills.Skill.class);
        check(ClanSkills.Skill.values().length==12,"exactly twelve skills");
        check(ClanSkills.Skill.find("duelliste")==null&&ClanSkills.Skill.find("rivalite")==null,"excluded skills");
        check(ClanSkills.available(1,0,ranks)==0,"new clan no points");
        check(ClanSkills.available(4,2,ranks)==5,"level and weekly points");
        for(int i=0;i<5;i++){
            check(ClanSkills.canUpgrade(i,ClanSkills.available(4,2,ranks)),"one point per rank");
            ranks.put(ClanSkills.Skill.MERCHANT,i+1);
        }
        check(ClanSkills.available(4,2,ranks)==0,"no double spend");
        check(!ClanSkills.canUpgrade(5,100)&&!ClanSkills.canUpgrade(0,0),"rank cap and funds");
        check(ClanSkills.tax(5,5)==2.5&&ClanSkills.tax(1,5)==0,"shop tax floor");
        check(ClanSkills.capacityLevel(1,5)==6&&ClanSkills.capacityLevel(7,5)==7,"paid storage preserved and capped");
        check(ClanSkills.members(5)==125&&ClanSkills.alliances(5)==15,"capacity benefits");
        check(ClanSkills.bankLimit(5)==6000000,"bank benefit");
        check(ClanSkills.xpTenths(1,5)==15&&ClanSkills.xpTenths(10,5)==150,"fractional XP");
        check(ClanSkills.questOptions(0)==1&&ClanSkills.questOptions(5)==6,"weekly choice benefit");
        check(!ClanSkills.newWeek("2026-W48","2026-W48")&&!ClanSkills.newWeek("2026-W49","2026-W48")&&ClanSkills.newWeek("2026-W48","2026-W49"),"once per week even clock rollback");
    }
    public static void main(String[] args)throws Exception{
        {
            var bots=java.util.List.of("sam","bot_1");
            var players=java.util.List.of("Alex","Bot_2","+Bedrock");
            for(String cmd:java.util.List.of("fakeplayer","fakeplayers")){
                var actions=LarrySuggestions.options(cmd,new String[]{""},true,bots,players);
                check(actions.size()==17,"all bot actions");
                check(LarrySuggestions.filter(actions,"SU").equals(java.util.List.of("suivre")),"case-insensitive filtering");
                check(LarrySuggestions.options(cmd,new String[]{""},false,bots,players).isEmpty(),"staff-only controls");
                var free=LarrySuggestions.options(cmd,new String[]{"ajouter",""},true,bots,players);
                check(!free.contains("Bot_1")&&!free.contains("Bot_2")&&free.contains("Bot_3"),"unused bot names");
                for(String action:actions){
                    var next=LarrySuggestions.options(cmd,new String[]{action,""},true,bots,players);
                    if(!action.equals("ajouter"))check(java.util.Set.of("liste","help","vider").contains(action)?next.isEmpty():next.equals(bots),"bot argument "+action);
                }
                var skins=LarrySuggestions.options(cmd,new String[]{"skin","SAM",""},true,bots,players);
                check(skins.contains("Alex")&&!skins.contains("+Bedrock"),"Java skin names");
                for(String action:java.util.List.of("donner","reprendre")){
                    var amounts=LarrySuggestions.options(cmd,new String[]{action,"sam",""},true,bots,players);
                    check(amounts.contains("100")&&amounts.stream().allMatch(x->Integer.parseInt(x)>0),"positive amounts");
                    check(LarrySuggestions.options(cmd,new String[]{action,"unknown",""},true,bots,players).isEmpty(),"unknown bot");
                }
            }
            check(LarrySuggestions.options("setspawn",new String[]{""},true,bots,players).equals(java.util.List.of("village")),"village suggestion");
            check(LarrySuggestions.options("holo",new String[]{""},true,bots,players).contains("creer"),"hologram suggestions");
        }
        VillageSite site=new VillageSite();
        check(site.inspect(0,0,69,63,false,false)==null && site.base()==69,"village uses natural spawn height");
        check(site.inspect(35,42,62,63,true,false)==null,"small isolated pond");
        check(site.inspect(0,10,67,63,true,false)!=null,"arrival remains dry");
        check(site.inspect(-105,0,65,63,true,false)!=null,"west exit remains dry");
        check(site.inspect(0,103,65,63,false,true)!=null,"south exit requires stable ground");
        check(site.inspect(0,-103,109,63,false,false)!=null,"steep exit rejected");
        check(!VillageSite.needed(117,111)&&VillageSite.needed(105,2),"margin ignored except paths");
        VillageSite flood=new VillageSite();
        String why=null;
        for(int x=12;x<90&&why==null;x++)for(int z=12;z<90&&why==null;z++)why=flood.inspect(x,z,64,63,true,false);
        check(why!=null,"extensive water rejected");
        String spawnCode=java.nio.file.Files.readString(java.nio.file.Path.of("src/main/java/ca/larperscoin/smp/LarrySmpSpawn.java"));
        String init=spawnCode.substring(spawnCode.indexOf("void initialize()"),spawnCode.indexOf("private void beginBuild()"));
        check(!init.contains("prepareCandidates();")&&!init.contains("nextCandidate();")&&!init.contains("beginBuild();"),"no auto village");
        check(spawnCode.indexOf("prepareCandidates();")==spawnCode.lastIndexOf("prepareCandidates();")&&spawnCode.indexOf("prepareCandidates();")>spawnCode.indexOf("boolean searchVillage(Player p)"),"single admin entry point");
        String guide="§2Inventaires§r\n\n/endersee Alex\n/fakeplayer reprendre Bot_123 150\n"+"Une longue page de caractères accentués. ".repeat(24);
        var sheets=BookPages.split(guide);
        check(sheets.size()>1,"long guide is paginated");
        StringBuilder restored=new StringBuilder();
        for(var sheet:sheets){
            check(sheet.size()<=11,"space for return link");
            for(String line:sheet){
                check(BookPages.width(line)<=106,"book line width");
                restored.append(line);
            }
        }
        check(restored.toString().replace(" ","").equals(guide.replaceAll("§[2r]|\\s","")),"guide content preserved");
        check(BookPages.split("/fakeplayer\n"+"W".repeat(80)).stream().flatMap(java.util.Collection::stream).allMatch(line->BookPages.width(line)<=106),"long token wrap");
        Object[] base=new Object[68],request=new Object[68],current=new Object[68];
        base[0]=current[0]="stone";
        request[67]="emerald";
        current[36]="boots";
        check(AntiDuplication.inventoryConflict(base,request,current)==-1,"withdraw, ender deposit and unrelated armour");
        current[0]=null;current[67]="emerald";
        check(AntiDuplication.inventoryConflict(base,request,current)==-1,"already applied");
        current[67]="diamond";
        check(AntiDuplication.inventoryConflict(base,request,current)==67,"ender conflict");
        current[0]="sword";
        check(AntiDuplication.inventoryConflict(base,request,current)==0,"hotbar conflict before ender");
        reject(()->AntiDuplication.inventoryConflict(base,request,new Object[41]),"incomplete offline inventory");
        clanSkillTests();
        check(ClanSkills.sameClan("clan-a","clan-a"),"same clan identity");
        check(!ClanSkills.sameClan("clan-a","clan-b")&&!ClanSkills.sameClan(null,null),"stale or missing clan identity rejected");
        check(ClanSkills.chestQuoteValid(1,3,250,1,3,250,false),"valid chest quote");
        check(!ClanSkills.chestQuoteValid(1,3,250,2,4,500,false),"stale paid rank");
        check(!ClanSkills.chestQuoteValid(1,3,250,1,4,250,false),"storage skill changed quote");
        check(!ClanSkills.chestQuoteValid(1,3,250,1,3,250,true),"busy chest");
        check(!ClanSkills.chestQuoteValid(1,7,250,1,7,250,false),"full chest");
        check(!ClanSkills.chestQuoteValid(1,3,250,1,3,500,false),"changed price");
        idleMarketTests();
        marketAndQueueTests();
        receiptTests();recipeTests();itemTests();loadBudgetTests();
        check(AntiDuplication.units(0.1+0.2)==3000,"floating point rounding");
        check(AntiDuplication.units(AntiDuplication.add(1.0001,-0.0001))==10000,"exact 4 decimal debit");
        reject(()->AntiDuplication.add(0,-0.0001),"negative balances");
        reject(()->AntiDuplication.units(Double.NaN),"NaN");
        reject(()->AntiDuplication.units(Double.POSITIVE_INFINITY),"infinity");
        reject(()->AntiDuplication.add(AntiDuplication.amount(AntiDuplication.MAX_UNITS),0.0001),"balance cap");
        Random rng=new Random(24119L);
        for(int i=0;i<10000;i++){
            long a=rng.nextLong(10_000_000),b=rng.nextLong(10_000_000),x=rng.nextLong(a+1),y=rng.nextLong(b+1);
            double nextA=AntiDuplication.add(AntiDuplication.add(AntiDuplication.amount(a),-AntiDuplication.amount(x)),AntiDuplication.amount(y));
            double nextB=AntiDuplication.add(AntiDuplication.add(AntiDuplication.amount(b),-AntiDuplication.amount(y)),AntiDuplication.amount(x));
            check(AntiDuplication.units(nextA)+AntiDuplication.units(nextB)==a+b,"trade conservation "+i);
        }
        Object[] before={"stone:64",null,"iron:3"},after={null,"diamond:2","iron:3"},foreign={"dirt:5",null,null};
        check(AntiDuplication.recovery(false,before,before.clone())==AntiDuplication.Recovery.APPLY,"crash before delivery");
        check(AntiDuplication.recovery(true,before,after)==AntiDuplication.Recovery.ALREADY_APPLIED,"crash after delivery");
        check(AntiDuplication.recovery(true,before,foreign)==AntiDuplication.Recovery.ALREADY_APPLIED,"no replay after later activity");
        check(AntiDuplication.recovery(false,before,foreign)==AntiDuplication.Recovery.CONFLICT,"do not overwrite unrelated inventory");
        check(AntiDuplication.recovery(false,before,after)==AntiDuplication.Recovery.CONFLICT,"missing receipt, fail closed");
        int[] slots={1,9,18,27,36,45,54};
        for(int i=0;i<slots.length;i++)check(AntiDuplication.capacity(i+1)==slots[i],"capacity "+(i+1));
        check(AntiDuplication.capacity(100)==54,"invalid capacity capped");
        for(int mask=0;mask<16;mask++){
            boolean member=(mask&1)!=0,holder=(mask&2)!=0,normal=(mask&4)!=0,cursor=(mask&8)!=0;
            check(AntiDuplication.allowedChestClick(member,holder,normal,cursor)==(mask==15),"chest permission "+mask);
        }
        // Economic-unit tests cover the production rounding helper; they are not a live Paper inventory test.
        check(AntiDuplication.units(AntiDuplication.amount(AntiDuplication.MAX_UNITS-1))==AntiDuplication.MAX_UNITS-1,"upper-range round trip");
        System.out.println("AntiDuplicationTest: "+checks+" assertions passed");
    }
}
