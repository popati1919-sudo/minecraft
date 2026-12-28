package ca.larperscoin.smp;

/** Tests on the actual build footprint, not the untouched margin. */
final class VillageSite {
    static final int LIMIT=24;
    private static final int R=104;
    private static final int AREA=(2*R-1)*(2*R-1);
    private int water,rough,low=Integer.MAX_VALUE,high=Integer.MIN_VALUE;
    private int center=Integer.MIN_VALUE;
    static boolean exit(int x,int z){
        int edge=Math.max(Math.abs(x),Math.abs(z));
        return edge>=R-4 && edge<=R+1 && Math.min(Math.abs(x),Math.abs(z))<=3;
    }
    static boolean needed(int x,int z){return Math.max(Math.abs(x),Math.abs(z))<R||exit(x,z);}
    String inspect(int x,int z,int height,int sea,boolean wet,boolean unsuitable){
        int edge=Math.max(Math.abs(x),Math.abs(z));
        boolean critical=edge<=8 || (Math.abs(x)<=2 && z>=8 && z<=12) || exit(x,z);
        if(wet && critical)return "eau ou glace au centre ou sur une sortie";
        if(unsuitable && critical)return "centre ou sortie instable";
        if(critical && (height<sea || height>112))return "altitude du centre ou des sorties";
        if(wet && ++water>AREA*5/100)return "plus de 5 % de surface humide";
        if(unsuitable && ++rough>AREA*8/100)return "plus de 8 % de sol irrégulier";
        if(x==0&&z==0)center=height;
        // Isolated depressions can be filled by the existing foundations.
        if(!unsuitable && !wet){
            low=Math.min(low,height);
            high=Math.max(high,height);
            if(high-low>36)return "dénivelé supérieur à 36 blocs";
        }
        if(center!=Integer.MIN_VALUE && (high-center>24||center-low>24))return "relief trop éloigné du centre";
        return null;
    }
    int base(){if(center==Integer.MIN_VALUE)throw new IllegalStateException("centre absent");return center;}
    boolean dry(){return water==0;}
}
