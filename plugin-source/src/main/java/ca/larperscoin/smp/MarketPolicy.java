package ca.larperscoin.smp;

final class MarketPolicy {
    static final double MIN_PRICE=0.01;
    static final long WINDOW_MILLIS=300_000L;
    static final int THRESHOLD=512;
    private MarketPolicy(){}
    static long steps(double before,double after){return Math.max(0,(long)(after/THRESHOLD)-(long)(before/THRESHOLD));}
    static double fastPrice(double current,double base,long steps){
        if(steps<=0)return current;
        double floor=Math.max(MIN_PRICE,base*0.40);
        double next=Math.min(current,Math.max(floor,current*(1-Math.min(0.60,0.12*steps))));
        return Math.max(MIN_PRICE,Math.round(next*10000)/10000.0);
    }
    static boolean safeSale(double cap){return cap>=MIN_PRICE;}
    static double net(double grossAfterTax,int count){return Math.max(MIN_PRICE*count,grossAfterTax);}
    static boolean canAdmit(int occupied,boolean priority){return priority||occupied<100;}
}
