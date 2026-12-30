package ca.larperscoin.bridge;

import com.google.inject.Inject;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.PostOrder;
import com.velocitypowered.api.event.player.ServerPreConnectEvent;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.util.GameProfile;
import java.util.*;

public final class LarryEdition {
    private final ProxyServer proxy;
    @Inject public LarryEdition(ProxyServer proxy){this.proxy=proxy;}

    @Subscribe public void start(com.velocitypowered.api.event.proxy.ProxyInitializeEvent event){
        var signal=java.nio.file.Path.of(".larry-stop-"+ProcessHandle.current().pid());
        try {java.nio.file.Files.deleteIfExists(signal);}catch(java.io.IOException failure){return;}
        proxy.getScheduler().buildTask(this,()->{
            try{if(java.nio.file.Files.deleteIfExists(signal))proxy.shutdown();}
            catch(java.io.IOException ignored){}
        }).repeat(1,java.util.concurrent.TimeUnit.SECONDS).schedule();
    }
    @Subscribe(order=PostOrder.LAST)
    public void beforeConnect(ServerPreConnectEvent event) {
        var player=event.getPlayer();
        var properties=new ArrayList<>(player.getGameProfileProperties());
        properties.removeIf(p->"larry_edition".equalsIgnoreCase(p.getName()));
        player.setGameProfileProperties(List.copyOf(properties));
        try {
            var instance=proxy.getPluginManager().getPlugin("floodgate").flatMap(c->c.getInstance()).orElse(null);
            if(instance==null)return;
            ClassLoader loader=instance.getClass().getClassLoader();
            Class<?> api=Class.forName("org.geysermc.floodgate.api.FloodgateApi",true,loader);
            Object fg=api.getMethod("getInstance").invoke(null);
            UUID id=player.getUniqueId();
            Object fp=api.getMethod("getPlayer",UUID.class).invoke(fg,id);
            if(fp==null)return;
            Class<?> type=Class.forName("org.geysermc.floodgate.api.player.FloodgatePlayer",true,loader);
            if(!id.equals(type.getMethod("getCorrectUniqueId").invoke(fp)))return;
            boolean edu=false;
            try { edu=Boolean.TRUE.equals(type.getMethod("isEducationPlayer").invoke(fp)); }
            catch(NoSuchMethodException standardFloodgate) { /* Standard Bedrock */ }
            String edition=edu?"education":"bedrock";
            properties.add(new GameProfile.Property("larry_edition",edition+":"+id,""));
            player.setGameProfileProperties(List.copyOf(properties));
            System.out.println("[LarryEdition] "+player.getUsername()+" : "+edition);
        } catch(ReflectiveOperationException|LinkageError|RuntimeException ex){
            System.err.println("[LarryEdition] Identification impossible : "+ex);
        }
    }
}
