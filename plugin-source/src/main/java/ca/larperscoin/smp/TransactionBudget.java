package ca.larperscoin.smp;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Main-thread admission control for disk-intensive inventory transfers. */
final class TransactionBudget {
    private static final long PLAYER_INTERVAL_NS=250_000_000L;
    private final Map<UUID,Long> lastByPlayer=new HashMap<>();
    private int lastTick;
    private boolean used;
    boolean acquire(int tick,long now,UUID... players){
        if(used&&lastTick==tick)return false;
        for(UUID player:players){
            Long last=lastByPlayer.get(player);
            if(last!=null&&now-last<PLAYER_INTERVAL_NS)return false;
        }
        used=true;lastTick=tick;
        for(UUID player:players)lastByPlayer.put(player,now);
        return true;
    }
    void remove(UUID player){lastByPlayer.remove(player);}
}
