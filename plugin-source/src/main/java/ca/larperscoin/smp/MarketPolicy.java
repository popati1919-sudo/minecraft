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
    static final long IDLE_MILLIS=21_600_000L;
    static boolean idleDue(long now,long initialized,long purchase,long previousRise){
        long anchor=Math.max(initialized,Math.max(purchase,previousRise));
        return anchor>0&&now>=anchor&&now-anchor>=IDLE_MILLIS;
    }
    static boolean validIdleRate(double rate){
        return Double.isFinite(rate)&&rate>=0&&rate<=100&&java.math.BigDecimal.valueOf(rate).stripTrailingZeros().scale()<=4;
    }
    static double idlePrice(double current,double rate){
        if(!validIdleRate(rate)||!Double.isFinite(current)||current<MIN_PRICE)throw new IllegalArgumentException("Prix ou taux invalide");
        return java.math.BigDecimal.valueOf(current).multiply(java.math.BigDecimal.ONE.add(java.math.BigDecimal.valueOf(rate).movePointLeft(2)))
            .min(java.math.BigDecimal.valueOf(1_000_000)).setScale(4,java.math.RoundingMode.HALF_UP).doubleValue();
    }
    static boolean safeSale(double cap){return cap>=MIN_PRICE;}
    static double net(double grossAfterTax,int count){return Math.max(MIN_PRICE*count,grossAfterTax);}
    static boolean canAdmit(int occupied,boolean priority){return priority||occupied<100;}
}
