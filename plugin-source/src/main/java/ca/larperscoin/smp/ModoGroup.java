package ca.larperscoin.smp;

import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.node.Node;

final class ModoGroup {
    private static final java.util.Set<String> RANKS=java.util.Set.of("default","joueur","modo","moderator","mod","admin","owner");
    private static final java.util.Set<java.util.UUID> pending=java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static volatile boolean ready;
    static void assign(LarpersCoin plugin,org.bukkit.entity.Player admin,org.bukkit.entity.Player player,String rank) {
        if(!plugin.isLpcAdmin(admin))return;
        if(!org.bukkit.Bukkit.getPluginManager().isPluginEnabled("LuckPerms")) { admin.sendMessage("LuckPerms indisponible."); return; }
        if(!admin.isOp() && (player.isOp() || player.hasPermission("group.owner") || plugin.isLpcAdmin(player) || rank.equals("owner") || rank.equals("admin"))) {
            admin.sendMessage("Seul un opérateur peut gérer les grades administratifs.");return;
        }
        if(!ready){admin.sendMessage("Initialisation des grades en cours ou en échec.");return;}
        if(rank.equals("moderator") || rank.equals("mod")){assign(plugin,admin,player,"modo");return;}
        if(!RANKS.contains(rank)){admin.sendMessage("Grade inconnu.");return;}
        var lp=LuckPermsProvider.get();
        var groups=lp.getGroupManager();
        var group=groups.getGroup(rank);
        if(group==null){admin.sendMessage("Groupe LuckPerms indisponible : "+rank);return;}
        var user=lp.getUserManager().getUser(player.getUniqueId());
        if(user==null){admin.sendMessage("Profil LuckPerms indisponible.");return;}
        if(!pending.add(player.getUniqueId())) { admin.sendMessage("Changement de grade déjà en cours."); return; }
        var previous=user.data().toCollection().stream().filter(node -> node instanceof net.luckperms.api.node.types.InheritanceNode parent && RANKS.contains(parent.getGroupName())).toList();
        String previousPrimary=user.getPrimaryGroup();
        user.data().clear(node -> node instanceof net.luckperms.api.node.types.InheritanceNode parent &&
            RANKS.contains(parent.getGroupName()));
        user.data().add(net.luckperms.api.node.types.InheritanceNode.builder(rank).build());
        user.setPrimaryGroup(rank);
        String label=rank.equals("default")?"joueur":rank;
        lp.getUserManager().saveUser(user).whenComplete((unused,error)->
            org.bukkit.Bukkit.getScheduler().runTask(plugin,()->{
                pending.remove(player.getUniqueId());
                if(error!=null){user.data().clear(node -> node instanceof net.luckperms.api.node.types.InheritanceNode parent && RANKS.contains(parent.getGroupName())); previous.forEach(node -> user.data().add(node)); user.setPrimaryGroup(previousPrimary); admin.sendMessage("Échec de sauvegarde du grade; ancien grade restauré.");return;}
                admin.sendMessage(player.getName()+" : grade "+label+".");
                player.sendMessage("Ton grade sur le SMP est maintenant "+label+".");
                plugin.getLogger().info(admin.getName()+" attribue le grade "+label+" à "+player.getName());
            }));
    }

    static void install(LarpersCoin plugin) {
        var groups=LuckPermsProvider.get().getGroupManager();
        ready=false;
        var jobs=new java.util.ArrayList<java.util.concurrent.CompletableFuture<?>>();
        for(String rank:java.util.List.of("admin","owner")) {
            jobs.add(groups.createAndLoadGroup(rank).thenCompose(group->{
                group.data().add(Node.builder("larpers.admin").build());
                group.data().add(Node.builder("worldedit.*").build());
                group.data().add(Node.builder("worldguard.*").build());
                return groups.saveGroup(group);
            }));
        }
        jobs.add(groups.createAndLoadGroup("modo").thenCompose(group -> {
            group.data().add(Node.builder("larpers.modo").build());
            group.data().add(Node.builder("worldguard.region.info.*").build());
            return groups.saveGroup(group);
        }));
        java.util.concurrent.CompletableFuture.allOf(jobs.toArray(java.util.concurrent.CompletableFuture[]::new)).whenComplete((ok,error)->{ready=error==null;if(error!=null)plugin.getLogger().warning("Initialisation des grades: "+error.getMessage());});
    }
}
