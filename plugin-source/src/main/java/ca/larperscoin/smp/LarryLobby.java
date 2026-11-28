package ca.larperscoin.smp;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.persistence.PersistentDataType;
import static org.bukkit.Material.*;

final class LarryLobby {
    private static final int ORIGIN = 128;
    private final World world;
    LarryLobby(World world) { this.world = world; }

    void build() {
        var marker = new NamespacedKey("larperscoin","sky_village_v1");
        if (world.getPersistentDataContainer().has(marker)) return;
        Material old = world.getBlockAt(0,79,0).getType();
        if (!old.isAir() && !(old == SEA_LANTERN && world.getBlockAt(17,91,0).getType() == WAXED_CUT_COPPER)) return;
        for (int x=-45;x<=45;x++) for (int z=-23;z<=49;z++)
            if (world.getHighestBlockYAt(ORIGIN+x,z)>=world.getMinHeight()+1) return;

        island(0,0,17,20);
        island(-31,5,13,12);
        island(30,9,12,14);
        island(0,34,17,13);
        bridge(-30,4,0);
        bridge(0,8,30);
        for(int z=0;z<=36;z++) for(int x=-2;x<=2;x++)
            put(x,79,z,Math.abs(x)==2?POLISHED_ANDESITE:STONE_BRICKS);
        for(int z=19;z<=23;z++)for(int x:new int[]{-3,3})put(x,80,z,SPRUCE_FENCE);
        house(-32,5,OXIDIZED_COPPER);
        house(31,10,DARK_PRISMARINE);
        tower(-9,35,11);
        tower(9,35,15);
        for(int x=-7;x<=7;x++){
            int arch=91-Math.max(0,Math.abs(x)-2);
            for(int z=33;z<=35;z++) for(int y=arch;y<=92;y++)
                put(x,y,z,y==92?POLISHED_DEEPSLATE:STONE_BRICKS);
            if(x%3==0)put(x,93,33,STONE_BRICKS);
        }
        tree(-9,-7); tree(11,-3); tree(-36,11); tree(24,17);
        for(int z:new int[]{-6,5,14,26}){
            for(int x:new int[]{-4,4}){
                column(x,z,80,82,DARK_OAK_FENCE);
                put(x,83,z,LANTERN);
            }
        }
        world.setSpawnLocation(ORIGIN,80,-10,0f);
        world.getPersistentDataContainer().set(marker,PersistentDataType.BYTE,(byte)1);
    }

    private void put(int x,int y,int z,Material m){world.getBlockAt(ORIGIN+x,y,z).setType(m,false);}
    private void column(int x,int z,int low,int high,Material m){for(int y=low;y<=high;y++)put(x,y,z,m);}

    private void island(int cx,int cz,int width,int length){
        for(int x=-width-1;x<=width+1;x++)for(int z=-length-1;z<=length+1;z++){
            double angle=Math.atan2(z,x);
            double edge=Math.hypot((double)x/width,(double)z/length)+0.055*Math.sin(5*angle)+0.035*Math.cos(3*angle);
            if(edge>=1)continue;
            int depth=2+(int)(14*(1-edge))+Math.floorMod(7*x+11*z,3);
            for(int d=1;d<=depth;d++)put(cx+x,79-d,cz+z,d<3?DIRT:d>depth-3?TUFF:STONE);
            put(cx+x,79,cz+z,edge>.90?MOSS_BLOCK:GRASS_BLOCK);
            if(edge>.64&&Math.floorMod(x*17+z*13,19)==0)put(cx+x,80,cz+z,ALLIUM);
        }
    }

    private void bridge(int left,int z,int right){
        for(int x=left;x<=right;x++)for(int dz=-2;dz<=2;dz++){
            put(x,79,z+dz,Math.abs(dz)==2?STRIPPED_SPRUCE_LOG:SPRUCE_PLANKS);
            if(Math.abs(dz)==2 && Math.abs(x)>15 && Math.abs(x)<23){
                put(x,80,z+dz,SPRUCE_FENCE);
                if(x%5==0){put(x,81,z+dz,SPRUCE_FENCE);put(x,82,z+dz,LANTERN);}
            }
        }
    }

    private void house(int cx,int cz,Material roof){
        for(int x=-4;x<=4;x++)for(int z=-3;z<=3;z++){
            put(cx+x,79,cz+z,SPRUCE_PLANKS);
            if(x==0&&z==0)put(cx,84,cz,LANTERN);
            if(Math.abs(x)<4 && Math.abs(z)<3)continue;
            for(int y=80;y<=84;y++){
                boolean door=z==-3&&Math.abs(x)<=1&&y<=82;
                boolean timber=Math.abs(x)==4&&Math.abs(z)==3||y==84;
                put(cx+x,y,cz+z,door?AIR:timber?STRIPPED_DARK_OAK_LOG:y==82?HONEYCOMB_BLOCK:CALCITE);
            }
        }
        for(int x=-5;x<=5;x++)for(int z=-4;z<=4;z++)
            put(cx+x,85+4-Math.abs(z),cz+z,Math.abs(x)==5?DARK_OAK_PLANKS:roof);
        column(cx+2,cz+1,85,91,BRICKS);
        put(cx+2,92,cz+1,CAMPFIRE);
    }

    private void tower(int cx,int cz,int height){
        for(int x=-3;x<=3;x++)for(int z=-3;z<=3;z++){
            int r=Math.max(Math.abs(x),Math.abs(z));
            if(Math.abs(x)+Math.abs(z)==6)continue;
            if(r==3)for(int h=0;h<height;h++)
                put(cx+x,80+h,cz+z,h==height-2?CUT_COPPER:h==height-4&&(x==0||z==0)?SEA_LANTERN:STONE_BRICKS);
        }
        for(int r=4;r>=0;r--)for(int x=-r;x<=r;x++)for(int z=-r;z<=r;z++)
            put(cx+x,80+height+(4-r),cz+z,WAXED_OXIDIZED_CUT_COPPER);
        column(cx,cz,85+height,88+height,DARK_OAK_FENCE);
        put(cx+1,88+height,cz,RED_WOOL);put(cx+2,87+height,cz,RED_WOOL);
    }

    private void tree(int x,int z){
        column(x,z,80,86,CHERRY_LOG);
        for(int dx=-4;dx<=4;dx++)for(int dz=-4;dz<=4;dz++)for(int dy=-2;dy<=2;dy++){
            if(dx*dx+dz*dz+3*dy*dy>18)continue;
            var block=world.getBlockAt(ORIGIN+x+dx,87+dy,z+dz);
            if(!block.getType().isAir())continue;
            Leaves leaves=(Leaves)CHERRY_LEAVES.createBlockData();
            leaves.setPersistent(true);block.setBlockData(leaves,false);
        }
    }
}
