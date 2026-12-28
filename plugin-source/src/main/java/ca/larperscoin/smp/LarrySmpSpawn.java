package ca.larperscoin.smp;

import java.util.*;
import java.nio.file.*;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.persistence.PersistentDataType;
import static org.bukkit.Material.*;

/** Village intégré à l'Overworld. Aucun monde supplémentaire ni bordure globale. */
final class LarrySmpSpawn implements Listener {
    private static final int RADIUS=104, REVISION=3, DRY_MARGIN=16;
    private static final int SITE_RADIUS=RADIUS+DRY_MARGIN;
    private VillageSite siteCheck;
    private boolean searchActive;
    private UUID requester;
    private void report(String message){
        plugin.getLogger().info(message);
        Player admin=requester==null?null:Bukkit.getPlayer(requester);
        if(admin!=null)admin.sendMessage(message);
    }
    private final LarpersCoin plugin;
    private final NamespacedKey visited, arrivalPending;
    private final Set<UUID> newcomers=new HashSet<>();
    private World world;
    private int ox,oz,base;
    private boolean reserved,ready,dryVerified,checkingSite;
    private final Deque<int[]> candidates=new ArrayDeque<>();
    private final Deque<int[]> scanChunks=new ArrayDeque<>();
    private int inspectedSites;
    private Generator design;
    private int column,placementChunk,placementIndex;
    private final List<int[]> terrainColumns=new ArrayList<>();
    private Chunk preparedChunk;
    private long nextProgress;
    private final int[] exitHeights=new int[4];
    private long nextNotice;
    private boolean sampled;
    private List<List<Generator.Placement>> placements;
    private org.bukkit.scheduler.BukkitTask buildTask;
    LarrySmpSpawn(LarpersCoin plugin){
        this.plugin=plugin;
        visited=new NamespacedKey(plugin,"smp_spawn_visited");
        arrivalPending=new NamespacedKey(plugin,"smp_spawn_arrival_pending");
        Bukkit.getPluginManager().registerEvents(this,plugin);
        Bukkit.getScheduler().runTaskTimer(plugin,()->{if(ready)for(Player p:Bukkit.getOnlinePlayers())if(p.getPersistentDataContainer().has(arrivalPending))firstArrival(p);},100L,100L);
    }
    private Path state(){return plugin.getDataFolder().toPath().resolve("smp-village-overworld.properties");}
    private Path worldState(){return world.getWorldFolder().toPath().resolve("larry-smp-village.properties");}
    private Path manualState(){return world.getWorldFolder().toPath().resolve("larry-smp-manual-spawn.properties");}
    private Properties readState(Path path)throws java.io.IOException{
        Properties p=new Properties();try(var in=Files.newInputStream(path)){p.load(in);}return p;
    }
    private void writeState(Path target,Properties p)throws java.io.IOException{
        Path tmp=Files.createTempFile(target.getParent(),"smp-village-",".tmp");
        try{
            try(var out=Files.newOutputStream(tmp)){p.store(out,"Larry SMP village");}
            try(var ch=java.nio.channels.FileChannel.open(tmp,StandardOpenOption.WRITE)){ch.force(true);}
            try{Files.move(tmp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException e){Files.move(tmp,target,StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(tmp);}
    }
    private void persist(boolean complete)throws java.io.IOException{
        Properties p=new Properties();
        p.setProperty("world",world.getUID().toString());p.setProperty("x",Integer.toString(ox));p.setProperty("z",Integer.toString(oz));p.setProperty("base",Integer.toString(base));p.setProperty("complete",Boolean.toString(complete));p.setProperty("revision",Integer.toString(REVISION));p.setProperty("dry-site-verified",Boolean.toString(dryVerified));
        // Persist the reservation with the world itself before changing terrain.
        writeState(worldState(),p);
        writeState(state(),p);
    }
    void initialize(){
        if(world!=null)return;
        world=Bukkit.getWorld(plugin.getConfig().getString("smp-spawn.survival-world","world"));
        if(world==null||world.getEnvironment()!=World.Environment.NORMAL){world=null;plugin.getLogger().warning("Village: Overworld indisponible.");return;}
        try{
            if(Files.exists(state())||Files.exists(worldState())){
                Properties p=Files.exists(state())?readState(state()):readState(worldState());
                if(Files.exists(state())&&Files.exists(worldState())){
                    Properties mirror=readState(worldState());
                    for(String key:List.of("world","x","z","base"))
                        if(!Objects.equals(p.getProperty(key),mirror.getProperty(key)))throw new IllegalStateException("Réservations du spawn divergentes : aucune reconstruction.");
                    // A completed copy always wins over an interrupted reservation.
                    if(Boolean.parseBoolean(mirror.getProperty("complete")))p=mirror;
                }
                if(!world.getUID().toString().equals(p.getProperty("world")))throw new IllegalStateException("Le monde a changé; ne pas reconstruire automatiquement.");
                ox=Integer.parseInt(p.getProperty("x"));oz=Integer.parseInt(p.getProperty("z"));base=Integer.parseInt(p.getProperty("base"));
                if(base<world.getMinHeight()+16||base+64>=world.getMaxHeight()||!insideBorder(ox,oz))throw new IllegalStateException("Zone enregistrée invalide.");
                reserved=true;dryVerified=Boolean.parseBoolean(p.getProperty("dry-site-verified"));
                ready=Boolean.parseBoolean(p.getProperty("complete"));
                if(ready){
                    // Never rebuild a completed village just because the plugin version changed.
                    if(!Files.exists(worldState()))writeState(worldState(),p);
                    if(!Files.exists(state()))writeState(state(),p);
                    plugin.getLogger().info("Village existant conservé (révision "+p.getProperty("revision")+") : "+ox+", "+oz);
                    return;
                }
                // Existing or interrupted terrain is never rebuilt automatically, even
                // when an older configuration still enables resume/rebuild options.
                ready=true; // Usable via the current world spawn, not marked as a completed build.
                plugin.getLogger().warning("Village inachevé conservé sans modification. /spawn utilise le point du monde; un administrateur peut le déplacer avec /setspawn.");
                return;
            }else{
                if(Files.exists(manualState())){
                    Properties manual=readState(manualState());
                    if(!world.getUID().toString().equals(manual.getProperty("world")))throw new IllegalStateException("Point manuel associé à un autre monde.");
                    ready=true;
                    plugin.getLogger().info("Point de spawn manuel conservé sans reconstruction.");
                    return;
                }
                ready=safeDestination(villageLocation());
                plugin.getLogger().info("Village : génération automatique désactivée. Commande admin : /setspawn village.");
            }
        }catch(Exception e){plugin.getLogger().severe("Village non installé : "+e.getMessage());}
    }
    private void beginBuild(){
        try{
            design=new Generator();
            placements=new ArrayList<>(design.plan.values());
            column=0;placementChunk=0;placementIndex=0;
            terrainColumns.clear();
            // Finish contiguous chunks instead of repeatedly loading strips of the world.
            for(int cx=Math.floorDiv(ox-RADIUS+1,16);cx<=Math.floorDiv(ox+RADIUS-1,16);cx++)
                for(int cz=Math.floorDiv(oz-RADIUS+1,16);cz<=Math.floorDiv(oz+RADIUS-1,16);cz++)
                    for(int wx=Math.max(ox-RADIUS+1,cx*16);wx<=Math.min(ox+RADIUS-1,cx*16+15);wx++)
                        for(int wz=Math.max(oz-RADIUS+1,cz*16);wz<=Math.min(oz+RADIUS-1,cz*16+15);wz++)terrainColumns.add(new int[]{wx-ox,wz-oz});
            nextProgress=System.currentTimeMillis()+30000;
            buildTask=Bukkit.getScheduler().runTaskTimer(plugin,this::buildStep,1L,1L);
            plugin.getLogger().info("Construction du village dans l'Overworld à "+ox+", "+oz+". Zone réservée jusqu'à la fin.");
        }catch(Exception e){plugin.getLogger().severe("Village non installé : "+e.getMessage());}
    }
    private boolean insideBorder(int x,int z){
        if(Math.abs((long)x)>29999000L||Math.abs((long)z)>29999000L)return false;
        for(int dx:new int[]{-SITE_RADIUS,SITE_RADIUS})for(int dz:new int[]{-SITE_RADIUS,SITE_RADIUS})
            if(!world.getWorldBorder().isInside(new Location(world,x+dx,80,z+dz)))return false;
        return true;
    }
    private boolean virgin(int x,int z){
        if(!insideBorder(x,z))return false;
        for(int cx=Math.floorDiv(x-SITE_RADIUS,16);cx<=Math.floorDiv(x+SITE_RADIUS,16);cx++)
            for(int cz=Math.floorDiv(z-SITE_RADIUS,16);cz<=Math.floorDiv(z+SITE_RADIUS,16);cz++)
                if(world.isChunkGenerated(cx,cz)||world.isChunkLoaded(cx,cz))return false;
        return true;
    }
    private void prepareCandidates(){
        candidates.clear();inspectedSites=0;searchActive=true;
        Location old=world.getSpawnLocation();
        int sx=Math.floorDiv(old.getBlockX(),16)*16,sz=Math.floorDiv(old.getBlockZ(),16)*16;
        // Offset rings avoid rechecking chunks generated by the old 512-block search.
        for(int ring=1;ring<=10;ring++)
            for(int dx=-ring;dx<=ring;dx++)for(int dz=-ring;dz<=ring;dz++)
                if(Math.max(Math.abs(dx),Math.abs(dz))==ring)candidates.add(new int[]{sx+384*dx,sz+384*dz});
    }
    private boolean playerNearSite(){
        return world.getPlayers().stream().anyMatch(p->Math.abs((long)p.getLocation().getBlockX()-ox)<=SITE_RADIUS&&Math.abs((long)p.getLocation().getBlockZ()-oz)<=SITE_RADIUS);
    }
    private void nextCandidate(){
        if(ready||!searchActive)return;
        checkingSite=false;
        int budget=4;
        while(!candidates.isEmpty()&&inspectedSites<VillageSite.LIMIT){
            if(budget--==0){Bukkit.getScheduler().runTaskLater(plugin,this::nextCandidate,1L);return;}
            int[] site=candidates.removeFirst();
            if(!virgin(site[0],site[1]))continue;
            ox=site[0];oz=site[1];
            if(playerNearSite())continue;
            inspectedSites++;
            startScan();return;
        }
        searchActive=false;
        report("Village : aucun site sûr après "+inspectedSites+" essais. Point actuel conservé. Utilise /setspawn sur un sol sûr ou /setspawn village pour réessayer.");
        requester=null;ready=safeDestination(villageLocation());
    }
    private void startScan(){
        checkingSite=true;
        siteCheck=new VillageSite();
        scanChunks.clear();
        List<int[]> order=new ArrayList<>();
        for(int cx=Math.floorDiv(ox-SITE_RADIUS,16);cx<=Math.floorDiv(ox+SITE_RADIUS,16);cx++)
            for(int cz=Math.floorDiv(oz-SITE_RADIUS,16);cz<=Math.floorDiv(oz+SITE_RADIUS,16);cz++)order.add(new int[]{cx,cz});
        int centerX=Math.floorDiv(ox,16),centerZ=Math.floorDiv(oz,16);
        order.sort(Comparator.comparingInt(p->{
            int dx=Math.abs(p[0]-centerX),dz=Math.abs(p[1]-centerZ);
            int distance=Math.max(dx,dz);
            if(distance==0)return 0;
            if(distance>=6&&Math.min(dx,dz)<=1)return 1;
            return distance+1;
        }));
        scanChunks.addAll(order);
        plugin.getLogger().info("Village : recherche de terrain sec à "+ox+", "+oz+" (site "+inspectedSites+").");
        scanNextChunk();
    }
    private void rejectSite(String why){
        checkingSite=false;scanChunks.clear();
        plugin.getLogger().info("Village : terrain refusé à "+ox+", "+oz+" : "+why);
        Bukkit.getScheduler().runTaskLater(plugin,this::nextCandidate,1L);
    }
    private void scanNextChunk(){
        if(!checkingSite)return;
        if(playerNearSite()){rejectSite("joueur présent");return;}
        if(scanChunks.isEmpty()){
            try{
                base=siteCheck.base();
                dryVerified=siteCheck.dry();
                searchActive=false;
                persist(false);
                reserved=true;checkingSite=false;
                report("Village : terrain validé à "+ox+", "+base+", "+oz+". Construction en cours.");
                beginBuild();
            }catch(Exception e){checkingSite=false;plugin.getLogger().severe("Validation du terrain impossible : "+e.getMessage());}
            return;
        }
        int[] pos=scanChunks.removeFirst();
        // Asynchronous chunk generation avoids stalling the main server during site search.
        world.getChunkAtAsync(pos[0],pos[1],true).whenComplete((chunk,error)->{
            if(!plugin.isEnabled())return;
            Bukkit.getScheduler().runTask(plugin,()->{
                if(!checkingSite)return;
                if(error!=null||chunk==null){rejectSite("chunk indisponible");return;}
                try{
                    if(playerNearSite()){rejectSite("joueur présent");return;}
                    for(int x=Math.max(ox-SITE_RADIUS,pos[0]*16);x<=Math.min(ox+SITE_RADIUS,pos[0]*16+15);x++)
                        for(int z=Math.max(oz-SITE_RADIUS,pos[1]*16);z<=Math.min(oz+SITE_RADIUS,pos[1]*16+15);z++)
                            if(VillageSite.needed(x-ox,z-oz)){
                                String reason=inspectColumn(x,z);
                                if(reason!=null){rejectSite(reason+" ("+x+", "+z+")");return;}
                            }
                    scanNextChunk();
                }catch(Exception e){rejectSite("lecture du terrain impossible : "+e.getMessage());}
            });
        });
    }
    private boolean wetBiome(int x,int y,int z){
        String name=world.getBiome(x,y,z).getKey().getKey();
        return name.contains("ocean")||name.contains("river")||name.contains("swamp")||name.contains("beach")||name.contains("shore");
    }
    private boolean wetBlock(Block block){
        Material m=block.getType();
        return block.isLiquid()||m==ICE||m==PACKED_ICE||m==BLUE_ICE||m==FROSTED_ICE||m==LILY_PAD||m==KELP||m==KELP_PLANT||m==SEAGRASS||m==TALL_SEAGRASS
            ||(block.getBlockData() instanceof org.bukkit.block.data.Waterlogged waterlogged&&waterlogged.isWaterlogged());
    }
    private boolean mountainBiome(int x,int y,int z){
        String name=world.getBiome(x,y,z).getKey().getKey();
        return name.contains("mountain")||name.contains("peak")||name.contains("slope")||name.contains("windswept")||name.equals("grove")||name.equals("meadow")||name.contains("plateau");
    }
    private String inspectColumn(int x,int z){
        int top=world.getHighestBlockYAt(x,z,HeightMap.MOTION_BLOCKING_NO_LEAVES);
        if(top<=world.getMinHeight()+5||top>=world.getMaxHeight()-1)return "hauteur hors limites";
        int natural=ground(x,z),sea=world.getSeaLevel();
        if(natural<world.getMinHeight()+20||natural>world.getMaxHeight()-65)return "fondations hors limites";
        boolean wet=false;
        for(int y=top+1;y>=natural;y--){
            Block b=world.getBlockAt(x,y,z);
            if(b.getType()==LAVA)return "lave en surface";
            if(wetBlock(b))wet=true;
        }
        boolean criticalArea=Math.abs(x-ox)<=8&&Math.abs(z-oz)<=12;
        if(criticalArea&&(wetBiome(x,natural,z)||mountainBiome(x,natural,z)))return "biome défavorable au centre";
        boolean rough=natural<sea-2||natural>112||!GROUND.contains(world.getBlockAt(x,natural,z).getType())
            ||!GROUND.contains(world.getBlockAt(x,natural-3,z).getType());
        return siteCheck.inspect(x-ox,z-oz,natural,sea,wet,rough);
    }
    private void put(int x,int y,int z,Material m){world.getBlockAt(ox+x,base+y-77,oz+z).setType(m,false);}
    private static final Set<Material> GROUND=EnumSet.of(GRASS_BLOCK,DIRT,COARSE_DIRT,ROOTED_DIRT,PODZOL,MYCELIUM,MOSS_BLOCK,STONE,ANDESITE,DIORITE,GRANITE,TUFF,DEEPSLATE,COBBLESTONE,SAND,RED_SAND,GRAVEL,CLAY,MUD,SNOW_BLOCK,SANDSTONE,RED_SANDSTONE,TERRACOTTA);
    private int ground(int x,int z){
        int top=world.getHighestBlockYAt(x,z);
        for(int y=top;y>world.getMinHeight()+5;y--){
            if(!GROUND.contains(world.getBlockAt(x,y,z).getType()))continue;
            // A tree canopy, loose gravel or a single floating block cannot count as ground.
            if(GROUND.contains(world.getBlockAt(x,y-1,z).getType())&&GROUND.contains(world.getBlockAt(x,y-2,z).getType())&&GROUND.contains(world.getBlockAt(x,y-3,z).getType()))return y;
        }
        return Math.max(world.getMinHeight()+5,top);
    }
    private void sampleExits(){
        for(int i=0;i<4;i++){
            int dx=i==0?1:i==1?-1:0,dz=i==2?1:i==3?-1:0;
            exitHeights[i]=ground(ox+dx*(RADIUS+1),oz+dz*(RADIUS+1));
            if(Math.abs(exitHeights[i]-base)>RADIUS-50)plugin.getLogger().warning("Sortie "+i+" : dénivelé naturel important; vérifier la continuité à pied.");
        }
        sampled=true;
    }
    private static double smooth(double v){v=Math.max(0,Math.min(1,v));return v*v*(3-2*v);}
    private int roadY(int x,int z){
        boolean alongX=Math.abs(x)>=Math.abs(z);
        int t=alongX?Math.abs(x):Math.abs(z);
        int index=alongX?(x>=0?0:1):(z>=0?2:3);
        // Linear grade after the village; maximum one block per step in typical terrain.
        double f=Math.max(0,Math.min(1,(t-50.0)/(RADIUS-49.0)));
        return base+(int)Math.round((exitHeights[index]-base)*f);
    }
    // Paper may keep newly generated structure block entities in a pending state.
    // Materialize them while their original block still exists, before changing any blocks.
    private void prepareChunk(int wx,int wz){
        int cx=Math.floorDiv(wx,16),cz=Math.floorDiv(wz,16);
        if(preparedChunk!=null&&preparedChunk.getX()==cx&&preparedChunk.getZ()==cz&&preparedChunk.isLoaded())return;
        preparedChunk=null;
        Chunk chunk=world.getChunkAt(cx,cz);
        chunk.getTileEntities();
        preparedChunk=chunk;
    }
    private void replace(Block block,Material material){
        if(block.getType()==material)return;
        // Resolve archaeology/containers before replacing their material. The chunk
        // warm-up also covers other tile types and deferred structure NBT.
        Material old=block.getType();
        if(old==SUSPICIOUS_SAND||old==SUSPICIOUS_GRAVEL||old==CHEST||old==TRAPPED_CHEST||old==BARREL||old==SPAWNER)block.getState();
        block.setType(material,false);
    }
    private void column(int x,int z){
        int edge=Math.max(Math.abs(x),Math.abs(z));
        if(edge>=RADIUS)return;
        int wx=ox+x,wz=oz+z;
        prepareChunk(wx,wz);
        int top=world.getHighestBlockYAt(wx,wz),natural=ground(wx,wz);
        int desired=base+design.terrain(x,z)-77;
        // Broad, gradual shoulders on both sides of each road; no narrow trenches.
        int cross=Math.min(Math.abs(x),Math.abs(z));
        int road=roadY(x,z);
        double roadBlend=1-smooth((cross-4.0)/27.0);
        if(edge>42&&!design.pond(x,z))desired=(int)Math.round(desired*(1-roadBlend)+road*roadBlend);
        if(edge>76){
            double blend=smooth((edge-76.0)/(RADIUS-76.0));
            desired=(int)Math.round(desired*(1-blend)+natural*blend);
            if(cross<=3)desired=road;
            else if(cross<14){double shoulder=smooth((cross-3.0)/11.0);desired=(int)Math.round(desired*shoulder+road*(1-shoulder));}
        }
        desired=Math.max(world.getMinHeight()+5,Math.min(world.getMaxHeight()-2,desired));
        // Clear previous generated scenery above the new surface, including floating tree/soil remnants.
        for(int y=top;y>desired;y--)replace(world.getBlockAt(wx,y,wz),AIR);
        int anchor=Math.min(natural-4,desired-4);
        while(anchor>world.getMinHeight()+5&&(!world.getBlockAt(wx,anchor,wz).getType().isSolid()||!world.getBlockAt(wx,anchor-1,wz).getType().isSolid()||!world.getBlockAt(wx,anchor-2,wz).getType().isSolid()))anchor--;
        // Continuous foundations, not dirt placed on leaves or unsupported blocks.
        for(int y=anchor+1;y<desired;y++){
            Block block=world.getBlockAt(wx,y,wz);
            // Keep existing solid underground terrain, including generated structures
            // and archaeology, unless the surface actually needs reshaping.
            if(y<desired-3&&block.getType().isSolid()&&!(block.getBlockData() instanceof org.bukkit.block.data.type.Leaves))continue;
            replace(block,y>=desired-3?DIRT:STONE);
        }
        Material surface=desired>base+39?SNOW_BLOCK:desired>base+14?design.rock(x,z,desired):GRASS_BLOCK;
        replace(world.getBlockAt(wx,desired,wz),surface);
        if(design.pond(x,z)&&!design.path(x,z))for(int y=desired+1;y<=base;y++)replace(world.getBlockAt(wx,y,wz),WATER);
        if(design.path(x,z)){
            Material m=cross==3?MOSSY_COBBLESTONE:design.hash(x,z,9)%5==0?COBBLESTONE:GRAVEL;
            replace(world.getBlockAt(wx,desired,wz),m);
            // Keep a walkable passage under foliage at the edges.
            for(int h=1;h<=3&&desired+h<world.getMaxHeight();h++)replace(world.getBlockAt(wx,desired+h,wz),AIR);
        }
    }
    private void buildStep(){
        if(!reserved||ready)return;
        try{
            if(world.getPlayers().stream().anyMatch(p->isVillage(p.getLocation()))){
                if(System.currentTimeMillis()>=nextNotice){nextNotice=System.currentTimeMillis()+30000;for(Player p:world.getPlayers())if(isVillage(p.getLocation()))p.sendMessage("Réparation du spawn : quitte la zone par les chemins pour permettre les travaux.");}
                return;
            }
            if(!sampled)sampleExits();
            long deadline=System.nanoTime()+4_000_000L;
            int total=terrainColumns.size();
            if(System.currentTimeMillis()>=nextProgress){
                nextProgress=System.currentTimeMillis()+30000;
                plugin.getLogger().info("Village : terrain "+column+"/"+total+", groupes de décor "+placementChunk+"/"+placements.size());
            }
            while(column<total&&System.nanoTime()<deadline){
                int[] pos=terrainColumns.get(column);column(pos[0],pos[1]);column++;
            }
            if(column<total)return;
            // Plan uses chunk-local positions; recover offsets using the map keys.
            if(placementChunk<placements.size()){
                while(placementChunk<placements.size()&&System.nanoTime()<deadline){
                    var list=placements.get(placementChunk);
                    while(placementIndex<list.size()&&System.nanoTime()<deadline){
                        var p=list.get(placementIndex);
                        prepareChunk(ox+p.x(),oz+p.z());
                        Block block=world.getBlockAt(ox+p.x(),base+p.y()-77,oz+p.z());
                        if(!block.getBlockData().equals(p.data())){
                            Material old=block.getType();
                            if(old==SUSPICIOUS_SAND||old==SUSPICIOUS_GRAVEL||old==CHEST||old==TRAPPED_CHEST||old==BARREL||old==SPAWNER)block.getState();
                            block.setBlockData(p.data(),false);
                        }
                        placementIndex++;
                    }
                    if(placementIndex==list.size()){placementChunk++;placementIndex=0;}
                }
                if(placementChunk<placements.size())return;
            }
            sign(-10,78,9,"Larry SMP","Bienvenue !","Suis les chemins","vers la survie");
            sign(-20,78,19,"MARCHÉ","/shop","/sell","/ah");
            sign(20,78,19,"CLANS","/clan","/top","/bounty");
            sign(-20,78,-19,"QUÊTES","/quests","/succes","/helps");
            sign(20,78,-19,"COMMUNAUTÉ","/trade","/lottery","/balance");
            for(int[] p:new int[][]{{0,45},{0,-45},{45,0},{-45,0}})sign(p[0]+(p[0]==0?4:0),78,p[1]+(p[1]==0?4:0),"SURVIE","Continue à pied","Zone libre","après le village");
            Location arrival=null;
            for(int offset:new int[]{10,11,12,13,14,15}){
                Location pos=new Location(world,ox+0.5,base+1,oz+offset+0.5,180f,0);
                if(safeDestination(pos)){arrival=pos;break;}
            }
            if(arrival==null||!world.setSpawnLocation(ox,base+1,arrival.getBlockZ(),180f))
                throw new IllegalStateException("Place centrale obstruée ou point refusé");
            world.save();persist(true);ready=true;
            buildTask.cancel();design=null;placements=null;terrainColumns.clear();preparedChunk=null;
            report("Village SMP terminé dans "+world.getName()+" : "+ox+", "+(base+1)+", "+arrival.getBlockZ()+". Teste /spawn.");requester=null;
            for(Player p:Bukkit.getOnlinePlayers())if(newcomers.contains(p.getUniqueId()))firstArrival(p);
        }catch(Exception e){if(buildTask!=null)buildTask.cancel();ready=reserved;plugin.getLogger().severe("Construction interrompue; zone conservée sans reconstruction : "+e.getMessage());}
    }
    private void sign(int x,int y,int z,String... lines){
        prepareChunk(ox+x,oz+z);
        Block block=world.getBlockAt(ox+x,base+y-77,oz+z);
        if(!block.getType().isAir()&&block.getType()!=SPRUCE_SIGN)return;
        block.setType(SPRUCE_SIGN,false);
        if(block.getState() instanceof Sign sign){for(int i=0;i<Math.min(4,lines.length);i++)sign.setLine(i,lines[i]);sign.update(true,false);}
    }
    private Location villageLocation(){
        Location loc=world.getSpawnLocation();
        loc.setX(loc.getBlockX()+0.5);
        loc.setZ(loc.getBlockZ()+0.5);
        return loc;
    }
    boolean searchVillage(Player p){
        if(!p.hasPermission("larpers.admin")||!plugin.isLpcAdmin(p)||!plugin.authenticatedPlayer(p)){
            p.sendMessage("Commande réservée aux administrateurs authentifiés.");return true;
        }
        if(plugin.travel().blocked(p))return true;
        if(world==null||p.getWorld()!=world){p.sendMessage("Rejoins le monde principal du SMP.");return true;}
        if(searchActive||checkingSite||reserved||Files.exists(manualState())||Files.exists(state())||Files.exists(worldState())){
            p.sendMessage("Recherche déjà lancée, village réservé ou spawn manuel existant. Aucun changement.");return true;
        }
        requester=p.getUniqueId();ready=false;prepareCandidates();
        report("Recherche du village en zone vierge. Attends le message de fin avant /spawn.");
        nextCandidate();return true;
    }
    boolean setSpawn(Player p){
        if(!plugin.isLpcAdmin(p)||!plugin.authenticatedPlayer(p)){p.sendMessage("Permission insuffisante.");return true;}
        if(plugin.travel().blocked(p))return true;
        if(world==null||p.getWorld()!=world){p.sendMessage("Place-toi dans le monde principal du SMP.");return true;}
        if(searchActive||checkingSite||buildTask!=null&&!buildTask.isCancelled()){
            p.sendMessage("Construction du village en cours : attends sa fin avant de changer le spawn.");
            return true;
        }
        if(!ready&&(Files.exists(state())||Files.exists(worldState()))){
            p.sendMessage("Réservation du village indisponible : vérifie les fichiers du spawn avant de modifier le point.");
            return true;
        }
        Location loc=p.getLocation();
        loc.setX(loc.getBlockX()+0.5);loc.setY(loc.getBlockY());loc.setZ(loc.getBlockZ()+0.5);
        if(!safeDestination(loc)){p.sendMessage("Point dangereux ou obstrué : place-toi sur un sol solide avec deux blocs libres.");return true;}
        Location old=world.getSpawnLocation();
        if(!world.setSpawnLocation(loc.getBlockX(),loc.getBlockY(),loc.getBlockZ(),loc.getYaw())){
            p.sendMessage("Impossible de modifier le spawn.");return true;
        }
        try{
            world.save();
            if(!reserved){
                Properties manual=new Properties();
                manual.setProperty("world",world.getUID().toString());
                writeState(manualState(),manual);
            }
            ready=true;candidates.clear();
            p.sendMessage(ChatColor.GREEN+"Nouveau point de spawn enregistré : "+loc.getBlockX()+", "+loc.getBlockY()+", "+loc.getBlockZ()+".");
            plugin.getLogger().info("Spawn manuel défini par "+p.getName()+" à "+loc.getBlockX()+", "+loc.getBlockY()+", "+loc.getBlockZ());
        }catch(Exception ex){
            world.setSpawnLocation(old.getBlockX(),old.getBlockY(),old.getBlockZ(),old.getYaw());
            try{world.save();}catch(RuntimeException restore){plugin.getLogger().severe("Restauration du point de spawn impossible : "+restore.getMessage());}
            plugin.getLogger().severe("Sauvegarde du spawn manuel impossible : "+ex.getMessage());
            p.sendMessage("Sauvegarde du point impossible. Vérifie la console.");
        }
        return true;
    }
    private boolean safeDestination(Location loc){
        if(loc.getWorld()!=world||!world.getWorldBorder().isInside(loc)||loc.getBlockY()<=world.getMinHeight()||loc.getBlockY()+1>=world.getMaxHeight())return false;
        Block feet=loc.getBlock(),head=feet.getRelative(org.bukkit.block.BlockFace.UP),floor=feet.getRelative(org.bukkit.block.BlockFace.DOWN);
        return feet.isPassable()&&!feet.isLiquid()&&head.isPassable()&&!head.isLiquid()&&floor.getType().isSolid()&&
            !Set.of(MAGMA_BLOCK,CACTUS,CAMPFIRE,SOUL_CAMPFIRE).contains(floor.getType())&&
            !Set.of(FIRE,SOUL_FIRE,SWEET_BERRY_BUSH,POWDER_SNOW).contains(feet.getType());
    }
    boolean isVillage(Location l){return (reserved||checkingSite)&&world!=null&&l.getWorld()==world&&Math.abs((long)l.getBlockX()-ox)<=(checkingSite?SITE_RADIUS:RADIUS)&&Math.abs((long)l.getBlockZ()-oz)<=(checkingSite?SITE_RADIUS:RADIUS);}
    void firstArrival(Player p){
        if(!ready||plugin.travel().inCombat(p)||!p.getPersistentDataContainer().has(arrivalPending)||!plugin.getConfig().getBoolean("smp-spawn.first-arrival",true)||p.getPersistentDataContainer().has(visited))return;
        Location destination=villageLocation();
        if(plugin.authenticatedPlayer(p)&&!p.isDead()&&p.getGameMode()==GameMode.SURVIVAL&&safeDestination(destination)&&p.teleport(destination)){
            p.getPersistentDataContainer().set(visited,PersistentDataType.BYTE,(byte)1);
            p.getPersistentDataContainer().remove(arrivalPending);newcomers.remove(p.getUniqueId());
            p.saveData();
            p.sendMessage(ChatColor.GOLD+(reserved?"Bienvenue au village Larry SMP !":"Bienvenue sur Larry SMP !"));
        }
    }
    boolean command(Player p){
        if(plugin.travel().blocked(p))return true;
        if(!ready){p.sendMessage(searchActive||reserved?"Construction du village en cours.":"Point de spawn indisponible. Contacte un administrateur.");return true;}
        return plugin.travel().start(p,this::villageLocation,this::safeDestination,
            "Point de spawn dangereux ou obstrué. Demande à un administrateur de le déplacer avec /setspawn.");
    }
    @EventHandler(priority=EventPriority.LOWEST) public void join(PlayerJoinEvent e){
        Player p=e.getPlayer();
        if(!p.hasPlayedBefore()&&!p.getPersistentDataContainer().has(visited)&&plugin.getConfig().getBoolean("smp-spawn.first-arrival",true)){
            p.getPersistentDataContainer().set(arrivalPending,PersistentDataType.BYTE,(byte)1);
            p.saveData();
        }
        if(p.getPersistentDataContainer().has(arrivalPending))newcomers.add(p.getUniqueId());
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void damage(org.bukkit.event.entity.EntityDamageEvent e){if(e.getEntity() instanceof Player p&&isVillage(p.getLocation()))e.setCancelled(true);}
    @EventHandler(ignoreCancelled=true) public void move(PlayerMoveEvent e){
        if(e.getTo()==null)return;
        if(!ready&&isVillage(e.getTo())&&!isVillage(e.getFrom())){e.setCancelled(true);return;}
    }
    @EventHandler public void quit(PlayerQuitEvent e){newcomers.remove(e.getPlayer().getUniqueId());}
    @EventHandler(ignoreCancelled=true) public void waterFlow(org.bukkit.event.block.BlockFromToEvent e){if(isVillage(e.getBlock().getLocation())&&e.getBlock().getType()==WATER)e.setCancelled(true);}
    @EventHandler(ignoreCancelled=true) public void interact(PlayerInteractEvent e){if(isVillage(e.getPlayer().getLocation())&&!plugin.isLpcAdmin(e.getPlayer())&&e.getClickedBlock()!=null&&isVillage(e.getClickedBlock().getLocation()))e.setCancelled(true);}
    @EventHandler(ignoreCancelled=true) public void mob(org.bukkit.event.entity.CreatureSpawnEvent e){if(isVillage(e.getLocation())&&e.getEntity() instanceof org.bukkit.entity.Monster)e.setCancelled(true);}
    static final class Generator {
        private record Placement(int x,int y,int z,BlockData data){}
        private final Map<Long,List<Placement>> plan=new HashMap<>();
        private final Map<Material,BlockData> materials=new EnumMap<>(Material.class);
        Generator(){
            plaza();houses();landscape();gates();logo();
        }
        private long key(int x,int z){return ((long)x<<32)^(z&0xffffffffL);}
        private BlockData data(Material m){return materials.computeIfAbsent(m,Material::createBlockData);}
        private void put(int x,int y,int z,Material m){put(x,y,z,data(m));}
        private void put(int x,int y,int z,BlockData d){plan.computeIfAbsent(key(Math.floorDiv(x,16),Math.floorDiv(z,16)),k->new ArrayList<>()).add(new Placement(x,y,z,d));}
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
            double mountain=north*peak*smooth((Math.abs(x)-4.0)/32.0);
            double edge=Math.max(0,Math.max(Math.abs(x),Math.abs(z))-46);
            return Math.max(75,Math.min(138,77+(int)Math.max(mountain,edge*.22*(1+Math.sin(x*.09+z*.11)))));
        }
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
            for(int t=26;t<=42;t+=8)for(int sign:new int[]{-1,1})for(int side:new int[]{-5,5}){lamp(side,sign*t,78);lamp(sign*t,side,78);}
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
            for(int x:new int[]{-4,4}){local(cx,cz,rotation,x,y+4,-5,LANTERN);local(cx,cz,rotation,x,y+1,-6,SPRUCE_PLANKS);local(cx,cz,rotation,x,y+2,-6,POTTED_PINK_TULIP);}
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
                int h=terrain(x,z);if(Math.min(Math.abs(x),Math.abs(z))<12||Math.max(Math.abs(x),Math.abs(z))>56||pond(x,z)||Math.hypot(x,z)<24||Math.abs(x)<42&&Math.abs(z)<37||Math.abs(x)>46&&Math.abs(x)<68&&(Math.abs(z-28)<12||Math.abs(z+27)<12)||h>112)continue;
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
            // Open garden entrances instead of square tunnels in the hills.
            for(int side:new int[]{-1,1})for(int axis=0;axis<2;axis++){
                int cx=axis==0?side*44:0,cz=axis==0?0:side*44;
                for(int t:new int[]{-5,5}){
                    int x=cx+(axis==0?0:t),z=cz+(axis==0?t:0);
                    put(x,78,z,MOSSY_STONE_BRICKS);put(x,79,z,STONE_BRICKS);
                    put(x,80,z,STRIPPED_SPRUCE_LOG);put(x,81,z,STRIPPED_SPRUCE_LOG);
                    put(x,82,z,SPRUCE_FENCE);put(x,83,z,LANTERN);
                    for(int q=-2;q<=2;q++){
                        int xx=x+(axis==0?q:0),zz=z+(axis==0?0:q);
                        if(q!=0){put(xx,78,zz,MOSS_BLOCK);put(xx,79,zz,q%2==0?PINK_TULIP:ALLIUM);}
                    }
                }
            }
        }
        private void logo(){
            String[][] glyphs={{"10000","10000","10000","10000","11111"},{"01110","10001","11111","10001","10001"},{"11110","10001","11110","10100","10010"},{"11110","10001","11110","10100","10010"},{"10001","01010","00100","00100","00100"},{"01111","10000","01110","00001","11110"},{"10001","11011","10101","10001","10001"},{"11110","10001","11110","10000","10000"}};
            // Embed the sign in a rocky backing rather than leave it floating.
            for(int x=-20;x<=20;x++)for(int z=-74;z<=-68;z++){
                int top=117-Math.max(0,Math.abs(x)-15);
                for(int y=terrain(x,z)+1;y<=top;y++){
                    // The northern exit remains open under the rock arch.
                    if(Math.abs(x)<=10&&y<98)continue;
                    put(x,y,z,rock(x,z,y));
                }
            }
            for(int x=-17;x<=17;x++)for(int y=101;y<=116;y++)put(x,y,-67,DARK_OAK_PLANKS);
            for(int i=0;i<8;i++){int left=i<5?-14+i*6:-8+(i-5)*6,top=i<5?114:107;for(int row=0;row<5;row++)for(int col=0;col<5;col++)if(glyphs[i][row].charAt(col)=='1')put(left+col,top-row,-66,i<5?WHITE_CONCRETE:PURPLE_CONCRETE);}
            for(int x=-4;x<=4;x++)put(x,117,-67,GOLD_BLOCK);
            for(int x:new int[]{-4,0,4})put(x,118,-67,GOLD_BLOCK);
        }
    }
}
