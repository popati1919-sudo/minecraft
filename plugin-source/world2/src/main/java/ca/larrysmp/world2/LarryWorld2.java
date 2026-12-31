package ca.larrysmp.world2;

import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.model.user.User;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.WorldType;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class LarryWorld2 extends JavaPlugin implements Listener {
    private World world2;
    private String worldName;
    private String ownerGroup;
    private boolean separateInventories;
    private LuckPerms luckPerms;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        worldName = getConfig().getString("world-name", "world2");
        ownerGroup = getConfig().getString("owner-group", "owner").toLowerCase(Locale.ROOT);
        separateInventories = getConfig().getBoolean("separate-inventories", true);

        try {
            luckPerms = LuckPermsProvider.get();
        } catch (IllegalStateException ex) {
            getLogger().severe("LuckPerms est obligatoire. LarryWorld2 est desactive.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        world2 = Bukkit.getWorld(worldName);
        if (world2 == null) {
            World.Environment environment;
            try {
                environment = World.Environment.valueOf(
                    getConfig().getString("world-environment", "NORMAL").toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                environment = World.Environment.NORMAL;
            }
            WorldCreator creator = new WorldCreator(worldName);
            creator.environment(environment);
            try {
                creator.type(WorldType.valueOf(
                    getConfig().getString("world-type", "NORMAL").toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException ex) {
                creator.type(WorldType.NORMAL);
            }
            world2 = creator.createWorld();
        }

        if (world2 == null) {
            getLogger().severe("Impossible de creer ou charger le monde " + worldName);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        getServer().getPluginManager().registerEvents(this, this);
        getLogger().info("World2 est pret : " + world2.getName());
    }

    private boolean isOwner(Player player) {
        if (player.hasPermission("larryworld2.admin") || player.isOp()) return true;
        User user = luckPerms.getUserManager().getUser(player.getUniqueId());
        return user != null && user.getInheritedGroups(user.getQueryOptions()).stream()
            .anyMatch(group -> group.getName().equalsIgnoreCase(ownerGroup));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Cette commande doit etre executee en jeu.");
            return true;
        }
        if (!isOwner(player)) {
            player.sendMessage("§cAcces reserve au groupe OWNER de Larry SMP.");
            return true;
        }

        if (args.length == 0 || args[0].equalsIgnoreCase("spawn")) {
            player.teleportAsync(world2.getSpawnLocation());
            player.sendMessage("§aTeleportation vers §eWorld2§a.");
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "main" -> {
                World main = Bukkit.getWorld("world");
                if (main == null) {
                    player.sendMessage("§cLe monde principal 'world' est introuvable.");
                    return true;
                }
                player.teleportAsync(main.getSpawnLocation());
                player.sendMessage("§aRetour au §eLarry SMP§a.");
            }
            case "setspawn" -> {
                if (!player.getWorld().getName().equalsIgnoreCase(worldName)) {
                    player.sendMessage("§cTu dois etre dans World2 pour definir son spawn.");
                    return true;
                }
                world2.setSpawnLocation(player.getLocation());
                player.sendMessage("§aSpawn de World2 enregistre.");
            }
            case "info" -> player.sendMessage("§eWorld2 §7- monde independant | acces OWNER uniquement");
            default -> player.sendMessage("§e/world2 §7| §e/world2 spawn §7| §e/world2 main §7| §e/world2 setspawn");
        }
        return true;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (event.getTo() == null || event.getTo().getWorld() == null) return;
        if (event.getTo().getWorld().getName().equalsIgnoreCase(worldName)
            && !isOwner(event.getPlayer())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage("§cWorld2 est reserve au groupe OWNER.");
        }
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        if (!separateInventories) return;
        Player player = event.getPlayer();
        String from = event.getFrom().getName();
        String to = player.getWorld().getName();
        saveInventory(player, from);
        Bukkit.getScheduler().runTask(this, () -> loadInventory(player, to));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (!separateInventories) return;
        Player player = event.getPlayer();
        if (player.getWorld().getName().equalsIgnoreCase(worldName)) {
            Bukkit.getScheduler().runTask(this, () -> loadInventory(player, worldName));
        }
    }

    private File playerFile(UUID uuid) {
        File folder = new File(getDataFolder(), "inventories");
        if (!folder.exists() && !folder.mkdirs()) {
            getLogger().warning("Impossible de creer " + folder.getAbsolutePath());
        }
        return new File(folder, uuid + ".yml");
    }

    private void saveInventory(Player player, String world) {
        File file = playerFile(player.getUniqueId());
        YamlConfiguration data = YamlConfiguration.loadConfiguration(file);
        String path = "worlds." + world + ".";
        data.set(path + "contents", player.getInventory().getStorageContents());
        data.set(path + "armor", player.getInventory().getArmorContents());
        data.set(path + "offhand", player.getInventory().getItemInOffHand());
        data.set(path + "level", player.getLevel());
        data.set(path + "exp", player.getExp());
        try {
            data.save(file);
        } catch (IOException ex) {
            getLogger().severe("Sauvegarde inventaire impossible pour " + player.getName() + " : " + ex.getMessage());
        }
    }

    private ItemStack[] readItems(YamlConfiguration data, String path, int size) {
        ItemStack[] result = new ItemStack[size];
        List<?> values = data.getList(path);
        if (values == null) return result;
        for (int i = 0; i < Math.min(size, values.size()); i++) {
            Object value = values.get(i);
            if (value instanceof ItemStack item) result[i] = item;
        }
        return result;
    }

    private void loadInventory(Player player, String world) {
        if (!player.isOnline()) return;
        File file = playerFile(player.getUniqueId());
        YamlConfiguration data = YamlConfiguration.loadConfiguration(file);
        String path = "worlds." + world + ".";
        if (!data.contains(path + "contents")) {
            player.getInventory().clear();
            player.getInventory().setArmorContents(new ItemStack[4]);
            player.getInventory().setItemInOffHand(null);
            player.setLevel(0);
            player.setExp(0);
            player.updateInventory();
            return;
        }
        player.getInventory().setStorageContents(readItems(data, path + "contents", player.getInventory().getStorageContents().length));
        player.getInventory().setArmorContents(readItems(data, path + "armor", 4));
        player.getInventory().setItemInOffHand(data.getItemStack(path + "offhand"));
        player.setLevel(data.getInt(path + "level"));
        player.setExp((float) data.getDouble(path + "exp"));
        player.updateInventory();
    }

    @Override
    public void onDisable() {
        if (separateInventories) {
            for (Player player : Bukkit.getOnlinePlayers()) {
                saveInventory(player, player.getWorld().getName());
            }
        }
    }
}
