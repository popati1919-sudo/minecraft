package ca.larperscoin.smp;

import org.bukkit.Material;
import org.bukkit.World;

/** Floating observatory built around the spawn of the packaged void lobby. */
final class LarryLobby {
    private final World world;
    LarryLobby(World world){this.world=world;}

    private void place(int x,int y,int z,Material material){
        var block=world.getBlockAt(x,y,z);
        if(block.getType().isAir())block.setType(material,false);
    }

    void build(){
        // Preserve custom maps that already provide a spawn floor.
        if(!world.getBlockAt(0,79,0).getType().isAir())return;
        for(int x=-22;x<=22;x++)for(int z=-22;z<=22;z++){
            double radius=Math.hypot(x,z);
            if(radius>22)continue;
            int depth=(int)((22-radius)*0.32)+1;
            for(int y=79-depth;y<79;y++)place(x,y,z, y==79-depth?Material.CALCITE:Material.DEEPSLATE_BRICKS);
            boolean spoke=Math.min(Math.abs(x),Math.abs(z))<=1;
            boolean rim=radius>21||radius>=13&&radius<14;
            Material floor=rim?Material.CUT_COPPER:spoke?Material.SMOOTH_QUARTZ:radius<7?Material.PRISMARINE_BRICKS:Material.MOSS_BLOCK;
            if(radius<6&&(x==0||z==0||Math.abs(x)==Math.abs(z)))floor=Material.SEA_LANTERN;
            place(x,79,z,floor);
            if(radius>21)place(x,80,z,Material.POLISHED_BLACKSTONE_BRICK_WALL);
        }
        for(int side:new int[]{-1,1})for(boolean rotate:new boolean[]{false,true}){
            for(int u=-5;u<=5;u++){
                int top=90-Math.max(0,Math.abs(u)-1);
                for(int y=Math.abs(u)==5?80:top;y<=top+1;y++){
                    place(rotate?17*side:u,y,rotate?u:17*side,y==top+1?Material.WAXED_CUT_COPPER:Material.QUARTZ_PILLAR);
                }
            }
            place(rotate?17*side:0,89,rotate?0:17*side,Material.IRON_CHAIN);
            place(rotate?17*side:0,88,rotate?0:17*side,Material.SEA_LANTERN);
        }
        for(int x:new int[]{-11,11})for(int z:new int[]{-11,11}){
            for(int y=80;y<86;y++)place(x,y,z,Material.CHERRY_LOG);
            for(int dx=-4;dx<=4;dx++)for(int dz=-4;dz<=4;dz++)for(int dy=-2;dy<=2;dy++){
                if(dx*dx+dz*dz+3*dy*dy<=18){
                    var leaf=world.getBlockAt(x+dx,86+dy,z+dz);
                    if(leaf.getType().isAir()){
                        var leaves=(org.bukkit.block.data.type.Leaves)Material.CHERRY_LEAVES.createBlockData();
                        leaves.setPersistent(true);
                        leaf.setBlockData(leaves,false);
                    }
                }
            }
            place(x+2,83,z,Material.SHROOMLIGHT);
        }
    }
}
