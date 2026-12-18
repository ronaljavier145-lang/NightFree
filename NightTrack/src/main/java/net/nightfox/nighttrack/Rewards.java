package net.nightfox.nighttrack;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Premios por rango. Los items se guardan en rewards.yml y lo que cada jugador
 * tiene pendiente en players.yml. La clave es "weapon-5" o "tool-100".
 */
final class Rewards {

    private final JavaPlugin plugin;
    private final File itemsFile;
    private final File playersFile;
    private final YamlConfiguration items;
    private final YamlConfiguration players;

    Rewards(JavaPlugin plugin) {
        this.plugin = plugin;
        itemsFile = new File(plugin.getDataFolder(), "rewards.yml");
        playersFile = new File(plugin.getDataFolder(), "players.yml");
        items = YamlConfiguration.loadConfiguration(itemsFile);
        players = YamlConfiguration.loadConfiguration(playersFile);
    }

    private void save(YamlConfiguration yaml, File file) {
        try {
            yaml.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("No se pudo guardar " + file.getName() + ": " + e.getMessage());
        }
    }

    List<ItemStack> items(String key) {
        List<ItemStack> out = new ArrayList<>();
        for (Object o : items.getList(key, List.of())) {
            if (o instanceof ItemStack stack && !stack.getType().isAir()) {
                out.add(stack.clone());
            }
        }
        return out;
    }

    void setItems(String key, List<ItemStack> list) {
        items.set(key, list);
        save(items, itemsFile);
    }

    private boolean hasReward(String key) {
        return !items(key).isEmpty() || !plugin.getConfig().getStringList("reward-commands." + key).isEmpty();
    }

    /** Apunta el premio como pendiente. false si ese rango no tiene premio o ya lo ganó. */
    boolean earn(UUID player, String key) {
        if (!plugin.getConfig().getBoolean("rewards.enabled") || !hasReward(key)) {
            return false;
        }
        List<String> earned = players.getStringList(player + ".earned");
        if (plugin.getConfig().getBoolean("rewards.once-per-player") && earned.contains(key)) {
            return false;
        }
        if (!earned.contains(key)) {
            earned.add(key);
            players.set(player + ".earned", earned);
        }
        List<String> pending = players.getStringList(player + ".pending");
        pending.add(key);
        players.set(player + ".pending", pending);
        save(players, playersFile);
        return true;
    }

    /** Premios por abrir más items que quedaron guardados. */
    int pending(UUID player) {
        return players.getStringList(player + ".pending").size() + stash(player).size();
    }

    /** Items ya reclamados que todavía no se han sacado del menú. */
    List<ItemStack> stash(UUID player) {
        List<ItemStack> out = new ArrayList<>();
        for (Object o : players.getList(player + ".stash", List.of())) {
            if (o instanceof ItemStack stack && !stack.getType().isAir()) {
                out.add(stack.clone());
            }
        }
        return out;
    }

    void setStash(UUID player, List<ItemStack> list) {
        players.set(player + ".stash", list.isEmpty() ? null : list);
        save(players, playersFile);
    }

    /** Pasa los premios pendientes al menú y ejecuta sus comandos. Devuelve cuántos abrió. */
    int unpack(Player player) {
        List<String> pending = players.getStringList(player.getUniqueId() + ".pending");
        if (pending.isEmpty()) {
            return 0;
        }
        List<ItemStack> stash = stash(player.getUniqueId());
        pending.forEach(key -> stash.addAll(items(key)));
        players.set(player.getUniqueId() + ".pending", null);
        setStash(player.getUniqueId(), stash);
        for (String key : pending) {
            for (String command : plugin.getConfig().getStringList("reward-commands." + key)) {
                org.bukkit.Bukkit.dispatchCommand(org.bukkit.Bukkit.getConsoleSender(),
                        Text.fill(command, "player", player.getName()));
            }
        }
        return pending.size();
    }
}