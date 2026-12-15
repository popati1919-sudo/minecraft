package ca.larperscoin.smp;

/** Real-time PvP lock, independent of server tick rate. */
final class CombatPolicy {
    static final long LOCK_MILLIS=20_000L;
    static final long TRAVEL_COOLDOWN_MILLIS=30_000L;
    private CombatPolicy(){}
    static long travelUntil(long now){return now+TRAVEL_COOLDOWN_MILLIS;}
    static long until(long now){return now+LOCK_MILLIS;}
    static long secondsLeft(long now,long until){return Math.max(0,(Math.max(0,until-now)+999)/1000);}
    static double progress(long now,long until){return Math.max(0,Math.min(1,(until-now)/(double)LOCK_MILLIS));}
}
