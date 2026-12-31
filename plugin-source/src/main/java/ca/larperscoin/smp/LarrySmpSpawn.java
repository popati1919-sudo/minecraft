package ca.larperscoin.smp;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.event.Listener;

/** Point de spawn vanilla uniquement. Aucun village ni modification de blocs. */
final class LarrySmpSpawn implements Listener {
    private final JavaPlugin plugin;
    private final NamespacedKey visited;

    LarrySmpSpawn(JavaPlugin plugin) {
        this.plugin = plugin;
        this.visited = new NamespacedKey(plugin, "smp_spawn_visited");
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    void initialize() {
        World world = Bukkit.getWorld(plugin.getConfig().getString("smp-spawn.survival-world", "world"));
        if (world == null) {
            plugin.getLogger().warning("Spawn vanilla : monde SMP introuvable; aucune génération ne sera lancée.");
            return;
        }
        Location spawn = world.getSpawnLocation();
        plugin.getLogger().info("Village désactivé. Spawn vanilla conservé dans " + world.getName() + " : "
                + spawn.getBlockX() + ", " + spawn.getBlockY() + ", " + spawn.getBlockZ() + ".");
    }

    void firstArrival(Player player) {
        if (!player.getPersistentDataContainer().has(visited, PersistentDataType.BYTE)) {
            player.getPersistentDataContainer().set(visited, PersistentDataType.BYTE, (byte) 1);
        }
    }

    void command(Player player) {
        World world = Bukkit.getWorld(plugin.getConfig().getString("smp-spawn.survival-world", "world"));
        if (world == null) {
            player.sendMessage("§cLe monde du spawn est indisponible.");
            return;
        }
        Location target=world.getSpawnLocation();
        target.setYaw((float)plugin.getConfig().getDouble("smp-spawn.yaw",target.getYaw()));
        target.setPitch(0);
        if(!player.teleport(target))return;
        player.sendMessage("§aTéléportation au spawn.");
    }

    void setSpawn(Player player,boolean east) {
        World world = player.getWorld();
        Location location = player.getLocation().getBlock().getLocation().add(0.5, 0.0, 0.5);
        if(!world.getName().equals(plugin.getConfig().getString("smp-spawn.survival-world","world"))){
            player.sendMessage("§cPlace-toi dans le monde du SMP.");return;
        }
        location.setYaw(east?-90f:player.getLocation().getYaw());
        if(!world.setSpawnLocation(location)){player.sendMessage("§cSpawn inchangé.");return;}
        plugin.getConfig().set("smp-spawn.yaw",location.getYaw());
        plugin.saveConfig();
        player.sendMessage("§aSpawn vanilla défini à " + location.getBlockX() + ", "
                + location.getBlockY() + ", " + location.getBlockZ() + ".");
        plugin.getLogger().info(player.getName() + " a défini le spawn vanilla de " + world.getName()
                + " à " + location.getBlockX() + ", " + location.getBlockY() + ", " + location.getBlockZ() + ".");
    }

    boolean isVillage(Location location) {
        return false;
    }
}
