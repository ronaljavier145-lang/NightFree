package net.nightfox.nightcalendar;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.time.Month;
import java.util.ArrayList;
import java.util.List;

/**
 * Premios editados dentro del juego. Se guardan en rewards.yml y tienen prioridad sobre config.yml,
 * así el config.yml (con sus comentarios) no se toca nunca.
 */
final class RewardStore {

    private final JavaPlugin plugin;
    private final File file;
    private YamlConfiguration data;

    RewardStore(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "rewards.yml");
        load();
    }

    void load() {
        data = YamlConfiguration.loadConfiguration(file);
    }

    /** month null = premio por defecto. key = "1".."31", "bonus" (mes) o "day"/"bonus" (por defecto). */
    private static String path(Month month, String key) {
        return month == null ? "default." + key : "rewards." + month.name() + "." + key;
    }

    ConfigurationSection section(Month month, String key) {
        return data.getConfigurationSection(path(month, key));
    }

    boolean has(Month month, String key) {
        return data.isConfigurationSection(path(month, key));
    }

    void save(Month month, String key, Draft draft) {
        String path = path(month, key);
        data.set(path, null);
        data.set(path + ".name", draft.name);
        if (draft.icon != null) {
            data.set(path + ".icon", draft.icon.name());
        }
        if (!draft.lore.isEmpty()) {
            data.set(path + ".lore", new ArrayList<>(draft.lore));
        }
        data.set(path + ".commands", new ArrayList<>(draft.commands));
        List<ItemStack> items = new ArrayList<>();
        draft.items.forEach(stack -> items.add(stack.clone()));
        data.set(path + ".items", items);
        write();
    }

    void remove(Month month, String key) {
        data.set(path(month, key), null);
        write();
    }

    private void write() {
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("No se pudo guardar rewards.yml: " + e.getMessage());
        }
    }
}
