package ca.larperscoin.smp;

import java.util.*;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.persistence.PersistentDataType;
import static org.bukkit.Material.*;

/** A dedicated, deterministic mountain village. Never edits the survival world. */
final class LarrySmpSpawn implements Listener {
    static final String WORLD="larry_spawn_v1";
    private final LarpersCoin plugin;
    private final NamespacedKey visited,returnPoint;
    private final Map<UUID,UUID> pending=new HashMap<>();
    private final Set<UUID> newcomers=new HashSet<>();
    private World world;
    LarrySmpSpawn(LarpersCoin plugin){
        this.plugin=plugin;
        visited=new NamespacedKey(plugin,"smp_spawn_visited");
        returnPoint=new NamespacedKey(plugin,"smp_spawn_return");
        Bukkit.getPluginManager().registerEvents(this,plugin);
    }
    void initialize(){
        if(world!=null)return;
        World loaded=Bukkit.getWorld(WORLD);
        if(loaded!=null){world=loaded;return;}
        java.io.File folder=new java.io.File(Bukkit.getWorldContainer(),WORLD);
        // Refuse to adopt an unrelated pre-existing world.
        java.io.File marker=new java.io.File(folder,"larry-village-v1.marker");
        try{
            if(folder.exists()&&!marker.isFile())throw new java.io.IOException("Nom de monde déjà utilisé");
            if(!folder.exists()){java.nio.file.Files.createDirectories(folder.toPath());java.nio.file.Files.createFile(marker.toPath());}
            world=WorldCreator.name(WORLD).generator(new Generator()).generateStructures(false).createWorld();
            if(world==null)throw new IllegalStateException("WorldCreator a échoué");
            world.setSpawnLocation(0,78,10,180f);
            world.getWorldBorder().setCenter(0,0);world.getWorldBorder().setSize(176);
            world.setGameRule(GameRule.DO_MOB_SPAWNING,false);
            world.setGameRule(GameRule.DO_WEATHER_CYCLE,false);
            world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE,false);
            world.setGameRule(GameRule.DO_FIRE_TICK,false);
            world.setTime(1000);
            world.setStorm(false);
            sign(-10,78,9,"Larry SMP","Bienvenue !","/survie","pour jouer");
            sign(-20,78,19,"MARCHÉ","/shop","/sell","/ah");
            sign(20,78,19,"CLANS","/clan","/top","/bounty");
            sign(-20,78,-19,"QUÊTES","/quests","/succes","/helps");
            sign(20,78,-19,"COMMUNAUTÉ","/trade","/lottery","/balance");
            sign(0,78,66,"SURVIE","/survie","Retour","au monde SMP");
            sign(0,78,-66,"SURVIE","/survie","","");
            sign(66,78,0,"SURVIE","/survie","","");
            sign(-66,78,0,"SURVIE","/survie","","");
            world.save();
            plugin.getLogger().info("Village Larry SMP prêt : "+WORLD);
        }catch(Exception e){world=null;plugin.getLogger().severe("Village indisponible : "+e.getMessage());}
    }
    private void sign(int x,int y,int z,String... lines){
        Block block=world.getBlockAt(x,y,z);
        if(!block.getType().isAir()&&block.getType()!=SPRUCE_SIGN)return;
        block.setType(SPRUCE_SIGN,false);
        if(block.getState() instanceof Sign sign){for(int i=0;i<Math.min(4,lines.length);i++)sign.setLine(i,lines[i]);sign.update(true,false);}
    }
    boolean isVillage(Location loc){return loc.getWorld()!=null&&WORLD.equals(loc.getWorld().getName());}
    void firstArrival(Player p){
        if(!newcomers.remove(p.getUniqueId())||!plugin.getConfig().getBoolean("smp-spawn.first-arrival",true)||p.getPersistentDataContainer().has(visited))return;
        Bukkit.getScheduler().runTaskLater(plugin,()->{
            if(world!=null&&plugin.authenticatedPlayer(p)&&!p.isDead()&&p.getGameMode()==GameMode.SURVIVAL&&!isVillage(p.getLocation())&&p.teleport(world.getSpawnLocation())){
                p.getPersistentDataContainer().set(visited,PersistentDataType.BYTE,(byte)1);
                p.sendMessage(ChatColor.GOLD+"Bienvenue au village Larry SMP ! "+ChatColor.GRAY+"Utilise /survie pour commencer.");
            }
        },20L);
    }
    boolean command(Player p,boolean leave){
        if(world==null){p.sendMessage("Le village n'est pas encore disponible.");return true;}
        if(!plugin.authenticatedPlayer(p)||p.isDead()||p.getGameMode()!=GameMode.SURVIVAL){p.sendMessage("Téléportation réservée au mode survie authentifié.");return true;}
        boolean inside=isVillage(p.getLocation());
        if(leave!=inside){p.sendMessage(leave?"Tu es déjà dans le monde de survie.":"Tu es déjà au spawn.");return true;}
        World survival=Bukkit.getWorld(plugin.getConfig().getString("smp-spawn.survival-world","world"));
        if(survival==null||survival==world){p.sendMessage("Monde de survie indisponible.");return true;}
        UUID token=UUID.randomUUID();
        if(pending.putIfAbsent(p.getUniqueId(),token)!=null){p.sendMessage("Téléportation déjà en cours.");return true;}
        Location start=p.getLocation().clone();
        p.sendMessage("Téléportation dans 5 secondes. Ne bouge pas.");
        Bukkit.getScheduler().runTaskLater(plugin,()->{
            if(!pending.remove(p.getUniqueId(),token))return;
            if(!plugin.authenticatedPlayer(p)||p.isDead()||p.getGameMode()!=GameMode.SURVIVAL||p.getWorld()!=start.getWorld()||p.getLocation().distanceSquared(start)>0.25){if(p.isOnline())p.sendMessage("Téléportation annulée.");return;}
            Location dest=leave?restore(p,survival):world.getSpawnLocation();
            if(leave){if(!safe(dest)){p.sendMessage("Destination dangereuse. Demande à un administrateur.");return;}}
            else p.getPersistentDataContainer().set(returnPoint,PersistentDataType.STRING,start.getWorld().getUID()+","+start.getX()+","+start.getY()+","+start.getZ()+","+start.getYaw()+","+start.getPitch());
            if(p.teleport(dest)){if(leave)p.getPersistentDataContainer().remove(returnPoint);else p.getPersistentDataContainer().set(visited,PersistentDataType.BYTE,(byte)1);}
        },100L);
        return true;
    }
    private Location restore(Player p,World fallback){
        String raw=p.getPersistentDataContainer().get(returnPoint,PersistentDataType.STRING);
        if(raw!=null)try{
            String[] a=raw.split(",");World w=Bukkit.getWorld(UUID.fromString(a[0]));
            if(w!=null&&w!=world){Location l=new Location(w,Double.parseDouble(a[1]),Double.parseDouble(a[2]),Double.parseDouble(a[3]),Float.parseFloat(a[4]),Float.parseFloat(a[5]));if(safe(l))return l;}
        }catch(RuntimeException ignored){}
        return fallback.getSpawnLocation();
    }
    private boolean safe(Location l){
        if(l==null||l.getWorld()==null||!Double.isFinite(l.getX())||!Double.isFinite(l.getY())||!Double.isFinite(l.getZ())||!l.getWorld().getWorldBorder().isInside(l))return false;
        Block feet=l.getBlock(),head=feet.getRelative(0,1,0),floor=feet.getRelative(0,-1,0);
        return feet.isPassable()&&head.isPassable()&&!feet.isLiquid()&&!head.isLiquid()&&floor.getType().isSolid()&&!Set.of(MAGMA_BLOCK,CACTUS,CAMPFIRE,SOUL_CAMPFIRE).contains(floor.getType());
    }
    @EventHandler(priority=EventPriority.LOWEST) public void join(PlayerJoinEvent e){if(!e.getPlayer().hasPlayedBefore())newcomers.add(e.getPlayer().getUniqueId());}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void damage(org.bukkit.event.entity.EntityDamageEvent e){if(e.getEntity() instanceof Player p){if(isVillage(p.getLocation()))e.setCancelled(true);else if(pending.remove(p.getUniqueId())!=null)p.sendMessage("Téléportation annulée : dégâts reçus.");}}
    @EventHandler(ignoreCancelled=true) public void move(PlayerMoveEvent e){if(pending.containsKey(e.getPlayer().getUniqueId())&&e.getTo()!=null&&(e.getFrom().getBlockX()!=e.getTo().getBlockX()||e.getFrom().getBlockY()!=e.getTo().getBlockY()||e.getFrom().getBlockZ()!=e.getTo().getBlockZ())){pending.remove(e.getPlayer().getUniqueId());e.getPlayer().sendMessage("Téléportation annulée : déplacement.");}}
    @EventHandler public void quit(PlayerQuitEvent e){pending.remove(e.getPlayer().getUniqueId());newcomers.remove(e.getPlayer().getUniqueId());}
    @EventHandler(ignoreCancelled=true) public void waterFlow(org.bukkit.event.block.BlockFromToEvent e){if(isVillage(e.getBlock().getLocation()))e.setCancelled(true);}
    @EventHandler(ignoreCancelled=true) public void interact(PlayerInteractEvent e){
        if(!isVillage(e.getPlayer().getLocation()))return;
        if(e.getClickedBlock()==null){if(!plugin.isLpcAdmin(e.getPlayer()))e.setCancelled(true);return;}
        if(e.getClickedBlock().getState() instanceof Sign&&Math.max(Math.abs(e.getClickedBlock().getX()),Math.abs(e.getClickedBlock().getZ()))==66){e.setCancelled(true);command(e.getPlayer(),true);return;}
        if(!plugin.isLpcAdmin(e.getPlayer()))e.setCancelled(true);
    }

    static final class Generator extends ChunkGenerator {
        private record Placement(int x,int y,int z,BlockData data){}
        private final Map<Long,List<Placement>> plan=new HashMap<>();
        private final Map<Material,BlockData> materials=new EnumMap<>(Material.class);
        Generator(){
            plaza();houses();landscape();gates();logo();
        }
        private long key(int x,int z){return ((long)x<<32)^(z&0xffffffffL);}
        private BlockData data(Material m){return materials.computeIfAbsent(m,Material::createBlockData);}
        private void put(int x,int y,int z,Material m){put(x,y,z,data(m));}
        private void put(int x,int y,int z,BlockData d){plan.computeIfAbsent(key(Math.floorDiv(x,16),Math.floorDiv(z,16)),k->new ArrayList<>()).add(new Placement(Math.floorMod(x,16),y,Math.floorMod(z,16),d));}
        private int hash(int x,int z,int salt){return Math.floorMod(x*73471+z*19391+salt*9176,997);}
        private Material rock(int x,int z,int h){return switch(hash(x,z,h)%7){case 0->ANDESITE;case 1->TUFF;case 2->COBBLESTONE;default->STONE;};}
        private boolean path(int x,int z){return Math.abs(x)<=3||Math.abs(z)<=3;}
        private boolean pond(int x,int z){return Math.hypot(x+44,z-14)<10||Math.hypot(x-44,z+14)<9;}
        private int terrain(int x,int z){
            if(path(x,z))return 77;
            if(pond(x,z))return 73;
            if(Math.max(Math.abs(x),Math.abs(z))<42||Math.abs(x+57)<=9&&Math.abs(z-28)<=9||Math.abs(x-57)<=9&&Math.abs(z+27)<=9)return 77;
            double north=Math.max(0,-z-40);
            double peak=(Math.sin(x*.075)+1)*.20+.65+.18*Math.cos(x*.15);
            double mountain=north*peak*Math.min(1,Math.abs(x)/15.0);
            double edge=Math.max(0,Math.max(Math.abs(x),Math.abs(z))-46);
            return Math.max(75,Math.min(138,77+(int)Math.max(mountain,edge*.22*(1+Math.sin(x*.09+z*.11)))));
        }
        @Override public ChunkData generateChunkData(World w,Random random,int chunkX,int chunkZ,BiomeGrid biome){
            ChunkData chunk=createChunkData(w);
            for(int lx=0;lx<16;lx++)for(int lz=0;lz<16;lz++){
                int x=chunkX*16+lx,z=chunkZ*16+lz,h=terrain(x,z);
                chunk.setRegion(lx,w.getMinHeight(),lz,lx+1,w.getMinHeight()+1,lz+1,BEDROCK);
                chunk.setRegion(lx,w.getMinHeight()+1,lz,lx+1,h-3,lz+1,STONE);
                for(int y=h-3;y<=h;y++)chunk.setBlock(lx,y,lz,y==h?(h>116?SNOW_BLOCK:h>91?rock(x,z,y):GRASS_BLOCK):(h>91?rock(x,z,y):DIRT));
                if(pond(x,z)&&!path(x,z)){for(int y=h+1;y<=77;y++)chunk.setBlock(lx,y,lz,WATER);}
                if(path(x,z)&&Math.max(Math.abs(x),Math.abs(z))<=84)chunk.setBlock(lx,77,lz,Math.abs(x)==3||Math.abs(z)==3?STONE_BRICKS:GRAVEL);
            }
            for(Placement p:plan.getOrDefault(key(chunkX,chunkZ),List.of()))chunk.setBlock(p.x,p.y,p.z,p.data);
            return chunk;
        }
        @Override public boolean shouldGenerateNoise(){return false;}
        @Override public boolean shouldGenerateSurface(){return false;}
        @Override public boolean shouldGenerateCaves(){return false;}
        @Override public boolean shouldGenerateDecorations(){return false;}
        @Override public boolean shouldGenerateMobs(){return false;}
        @Override public boolean shouldGenerateStructures(){return false;}
        private void plaza(){
            for(int x=-21;x<=21;x++)for(int z=-21;z<=21;z++){
                double r=Math.hypot(x,z);if(r>21)continue;
                Material m=r>19?STONE_BRICKS:r>17?POLISHED_ANDESITE:r>15?SPRUCE_PLANKS:hash(x,z,1)%4==0?ANDESITE:SMOOTH_STONE;
                put(x,77,z,m);
                if(r>5&&r<8)put(x,77,z,CHISELED_STONE_BRICKS);
            }
            for(int x=-5;x<=5;x++)for(int z=-5;z<=5;z++){
                double r=Math.hypot(x,z);if(r>5.5)continue;put(x,78,z,r>4.5?STONE_BRICKS: MOSS_BLOCK);
                if(r>2.5&&r<4.5)put(x,79,z,hash(x,z,7)%2==0?PINK_TULIP:ALLIUM);
            }
            tree(0,0,79,true,10);
            for(int i=0;i<16;i++){double a=i*Math.PI/8;int x=(int)Math.round(23*Math.cos(a)),z=(int)Math.round(23*Math.sin(a));if(!path(x,z))lamp(x,z,78);}
            for(int t=26;t<=78;t+=9)for(int sign:new int[]{-1,1})for(int side:new int[]{-5,5}){lamp(side,sign*t,78);lamp(sign*t,side,78);}
        }
        private void lamp(int x,int z,int y){put(x,y,z,STONE_BRICKS);put(x,y+1,z,SPRUCE_FENCE);put(x,y+2,z,SPRUCE_FENCE);put(x,y+3,z,LANTERN);}
        private void tree(int x,int z,int y,boolean cherry,int height){
            Material log=cherry?CHERRY_LOG:SPRUCE_LOG,leaf=cherry?CHERRY_LEAVES:SPRUCE_LEAVES;
            Leaves leaves=(Leaves)leaf.createBlockData();leaves.setPersistent(true);
            for(int h=0;h<height;h++)put(x,y+h,z,log);
            if(cherry){
                for(int dx=-5;dx<=5;dx++)for(int dz=-5;dz<=5;dz++)for(int dy=-2;dy<=2;dy++)
                    if(dx*dx+dz*dz+4*dy*dy<28&&hash(x+dx,z+dz,dy)%9!=0)put(x+dx,y+height+dy,z+dz,leaves);
                for(int side:new int[]{-1,1})for(int n=1;n<=3;n++){put(x+side*n,y+height-4+n/2,z,log);put(x,y+height-4+n/2,z+side*n,log);}
            }else for(int h=3;h<=height;h++){int r=Math.max(1,(height-h)/2+1);for(int dx=-r;dx<=r;dx++)for(int dz=-r;dz<=r;dz++)if(Math.abs(dx)+Math.abs(dz)<=r+1&&(dx!=0||dz!=0))put(x+dx,y+h,z+dz,leaves);}
        }
        private void houses(){
            for(int x:new int[]{-31,31})for(int z:new int[]{-25,25})house(x,z,z<0?2:0,hash(x,z,0)%2==0?DARK_PRISMARINE:DEEPSLATE_TILES);
            house(-57,28,1,DARK_PRISMARINE);house(57,-27,3,DEEPSLATE_TILES);
            stall(-26,12,PINK_WOOL);stall(26,-12,PURPLE_WOOL);
            stall(26,12,PURPLE_WOOL);stall(-26,-12,PINK_WOOL);
        }
        private void local(int cx,int cz,int rotation,int x,int y,int z,Material m){
            int rx=x,rz=z;for(int i=0;i<rotation;i++){int old=rx;rx=-rz;rz=old;}put(cx+rx,y,cz+rz,m);
        }
        private void house(int cx,int cz,int rotation,Material roof){
            int y=78;
            for(int x=-6;x<=6;x++)for(int z=-5;z<=5;z++){
                local(cx,cz,rotation,x,y-1,z,SPRUCE_PLANKS);
                if(Math.abs(x)!=6&&Math.abs(z)!=5)continue;
                for(int h=0;h<=5;h++){
                    boolean door=z==-5&&Math.abs(x)<=1&&h<=2;
                    boolean beam=h==5||Math.abs(x)==6&&(Math.abs(z)==5||z==0)||Math.abs(z)==5&&(x==-3||x==3);
                    boolean window=h>=2&&h<=3&&((Math.abs(z)==5&&Math.abs(x)==4)||(Math.abs(x)==6&&Math.abs(z)==2));
                    local(cx,cz,rotation,x,y+h,z,door?AIR:h==0?STONE_BRICKS:beam?STRIPPED_DARK_OAK_LOG:window?GLASS:CALCITE);
                }
            }
            for(int x=-7;x<=7;x++)for(int z=-6;z<=6;z++){
                int h=6+6-Math.abs(z);local(cx,cz,rotation,x,y+h,z,roof);
                if(Math.abs(x)==6&&Math.abs(z)<6)for(int j=6;j<h;j++)local(cx,cz,rotation,x,y+j,z,SPRUCE_PLANKS);
            }
            for(int x=-7;x<=7;x++)for(int z=-6;z<=6;z++)if(Math.abs(x)==7||Math.abs(z)==6)local(cx,cz,rotation,x,y+5,z,DARK_OAK_PLANKS);
            for(int x:new int[]{-4,4}){local(cx,cz,rotation,x,y+4,-5,LANTERN);local(cx,cz,rotation,x,y+1,-6,SPRUCE_TRAPDOOR);local(cx,cz,rotation,x,y+2,-6,PINK_TULIP);}
            for(int h=7;h<=14;h++)local(cx,cz,rotation,3,y+h,2,BRICKS);
            local(cx,cz,rotation,3,y+15,2,CAMPFIRE);
            local(cx,cz,rotation,0,y+4,0,LANTERN);
            for(int x=-2;x<=2;x++)for(int z=-9;z<-5;z++)local(cx,cz,rotation,x,77,z,STONE_BRICKS);
        }
        private void stall(int x,int z,Material color){
            for(int dx=-3;dx<=3;dx++)for(int dz=-2;dz<=2;dz++){put(x+dx,77,z+dz,SPRUCE_PLANKS);put(x+dx,82,z+dz,dx%2==0?color:WHITE_WOOL);}
            for(int dx:new int[]{-3,3})for(int dz:new int[]{-2,2})for(int y=78;y<=81;y++)put(x+dx,y,z+dz,SPRUCE_FENCE);
            for(int dx=-2;dx<=2;dx++)put(x+dx,78,z,SPRUCE_PLANKS);
            put(x,81,z,LANTERN);put(x-2,78,z+1,BARREL);
        }
        private void landscape(){
            for(int x=-76;x<=76;x+=5)for(int z=-76;z<=76;z+=5){
                int h=terrain(x,z);if(path(x,z)||pond(x,z)||Math.hypot(x,z)<24||Math.abs(x)<42&&Math.abs(z)<37||Math.abs(x)>46&&Math.abs(x)<68&&(Math.abs(z-28)<12||Math.abs(z+27)<12)||h>112)continue;
                int v=hash(x,z,1);if(v%4==0)tree(x,z,h+1,v%3==0,6+v%5);
                else if(v%3==0)put(x,h+1,z,v%2==0?ALLIUM:OXEYE_DAISY);
            }
            for(int[] p:new int[][]{{-18,-28},{18,-28},{-18,28},{18,28},{-39,4},{39,-4},{-48,-31},{48,31}})tree(p[0],p[1],terrain(p[0],p[1])+1,true,7);
            for(int side:new int[]{-1,1}){
                int cx=side*44,cz=side<0?14:-14;
                for(int x=cx-10;x<=cx+10;x++)for(int z=cz-10;z<=cz+10;z++){
                    double r=Math.hypot(x-cx,z-cz);if(r>=9&&r<=10.3){put(x,77,z,STONE_BRICKS);if(hash(x,z,2)%6==0)put(x,78,z,LANTERN);}
                    if(r<7&&hash(x,z,4)%19==0)put(x,78,z,LILY_PAD);
                }
                for(int x=cx-10;x<=cx+10;x++)for(int dz=-1;dz<=1;dz++)put(x,78,cz+dz,SPRUCE_PLANKS);
                // Rock face and a confined waterfall descending into a rear basin.
                int fx=side*28,fz=-51;
                for(int dx=-6;dx<=6;dx++)for(int dz=-3;dz<=3;dz++){
                    int h=104-Math.abs(dx)*2-Math.abs(dz);
                    for(int y=78;y<=h;y++)put(fx+dx,y,fz+dz,rock(fx+dx,fz+dz,y));
                }
                for(int dx=-1;dx<=1;dx++){for(int y=79;y<=103;y++)put(fx+dx,y,fz+4,WATER);}
                for(int dx=-4;dx<=4;dx++)for(int dz=3;dz<=10;dz++){
                    put(fx+dx,76,fz+dz,STONE_BRICKS);
                    put(fx+dx,77,fz+dz,Math.abs(dx)==4||dz==10?STONE_BRICKS:WATER);
                }
            }
        }
        private void gates(){
            for(int side:new int[]{-1,1})for(int axis=0;axis<2;axis++){
                int cx=axis==0?side*64:0,cz=axis==0?0:side*64;
                for(int t=-5;t<=5;t++)for(int h=0;h<=7;h++)if(Math.abs(t)>=4||h>=6-Math.max(0,Math.abs(t)-2)){
                    int x=cx+(axis==0?0:t),z=cz+(axis==0?t:0);put(x,78+h,z,h==7?DARK_OAK_PLANKS:STONE_BRICKS);
                }
                for(int t:new int[]{-3,3})put(cx+(axis==0?0:t),83,cz+(axis==0?t:0),LANTERN);
            }
        }
        private void logo(){
            String[][] glyphs={{"10000","10000","10000","10000","11111"},{"01110","10001","11111","10001","10001"},{"11110","10001","11110","10100","10010"},{"11110","10001","11110","10100","10010"},{"10001","01010","00100","00100","00100"},{"01111","10000","01110","00001","11110"},{"10001","11011","10101","10001","10001"},{"11110","10001","11110","10000","10000"}};
            for(int x=-17;x<=17;x++)for(int y=101;y<=116;y++)put(x,y,-68,DARK_OAK_PLANKS);
            for(int i=0;i<8;i++){int left=i<5?-14+i*6:-8+(i-5)*6,top=i<5?114:107;for(int row=0;row<5;row++)for(int col=0;col<5;col++)if(glyphs[i][row].charAt(col)=='1')put(left+col,top-row,-67,i<5?WHITE_CONCRETE:PURPLE_CONCRETE);}
            for(int x=-4;x<=4;x++)put(x,117,-68,GOLD_BLOCK);
            for(int x:new int[]{-4,0,4})put(x,118,-68,GOLD_BLOCK);
        }
    }
}
