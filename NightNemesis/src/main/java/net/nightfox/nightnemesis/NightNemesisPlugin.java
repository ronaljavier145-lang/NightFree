package net.nightfox.nightnemesis;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.io.File;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class NightNemesisPlugin extends JavaPlugin implements Listener {

    private Text text;
    private File file;
    private YamlConfiguration data;
    private boolean dirty;
    private final Map<String, Long> lastCounted = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        text = new Text(this);
        file = new File(getDataFolder(), "data.yml");
        data = YamlConfiguration.loadConfiguration(file);
        getServer().getPluginManager().registerEvents(this, this);
        Bukkit.getScheduler().runTaskTimer(this, this::save, 1200L, 1200L);
    }

    @Override
    public void onDisable() {
        save();
    }

    private void save() {
        if (!dirty) {
            return;
        }
        try {
            data.save(file);
            dirty = false;
        } catch (IOException e) {
            getLogger().severe("No se pudo guardar data.yml: " + e.getMessage());
        }
    }

    // Datos: streak.<cazador>.<presa> = bajas seguidas; revenge.<jugador> = venganzas; names.<uuid> = nombre

    private int streak(UUID hunter, UUID prey) {
        return data.getInt("streak." + hunter + "." + prey, 0);
    }

    private void setStreak(UUID hunter, UUID prey, int value) {
        data.set("streak." + hunter + "." + prey, value <= 0 ? null : value);
        dirty = true;
    }

    private String name(String uuid) {
        return data.getString("names." + uuid, "?");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getPlayer();
        Player killer = victim.getKiller();
        if (event.isCancelled() || killer == null || killer.equals(victim)
                || getConfig().getStringList("disabled-worlds").contains(victim.getWorld().getName())
                || (getConfig().getBoolean("ignore-same-ip") && sameIp(killer, victim))) {
            return;
        }
        UUID k = killer.getUniqueId();
        UUID v = victim.getUniqueId();
        long now = System.currentTimeMillis();
        String pair = k + ":" + v;
        long wait = getConfig().getInt("seconds-between-kills", 10) * 1000L;
        if (now - lastCounted.getOrDefault(pair, 0L) < wait) {
            return;
        }
        lastCounted.put(pair, now);

        data.set("names." + k, killer.getName());
        data.set("names." + v, victim.getName());

        int needed = Math.max(2, getConfig().getInt("kills-to-nemesis", 3));
        boolean wasDominated = streak(v, k) >= needed;
        setStreak(v, k, 0);
        int count = streak(k, v) + 1;
        setStreak(k, v, count);

        if (wasDominated) {
            revenge(killer, victim);
        } else if (count == needed) {
            text.broadcast("nemesis", "player", killer.getName(), "victim", victim.getName());
            text.title(victim, "title-nemesis", "subtitle-nemesis-victim", "player", killer.getName());
            killer.playSound(killer.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.4f, 1.4f);
            run("nemesis-commands", killer, victim);
        } else if (count > needed) {
            text.broadcast("dominating", "player", killer.getName(), "victim", victim.getName(), "count", count);
        }
    }

    private void revenge(Player killer, Player victim) {
        String key = "revenge." + killer.getUniqueId();
        data.set(key, data.getInt(key, 0) + 1);
        dirty = true;
        text.broadcast("revenge", "player", killer.getName(), "victim", victim.getName());
        text.title(killer, "title-revenge", "subtitle-revenge", "victim", victim.getName());
        killer.playSound(killer.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);

        for (String line : getConfig().getStringList("revenge-effects")) {
            String[] parts = line.split(":");
            try {
                PotionEffectType type = Registry.EFFECT.get(NamespacedKey.minecraft(parts[0].toLowerCase(Locale.ROOT)));
                if (type != null) {
                    killer.addPotionEffect(new PotionEffect(type, Integer.parseInt(parts[1]) * 20,
                            Math.max(0, Integer.parseInt(parts[2]) - 1)));
                } else {
                    getLogger().warning("Efecto desconocido: " + line);
                }
            } catch (RuntimeException e) {
                getLogger().warning("Efecto mal escrito: " + line);
            }
        }
        run("revenge-commands", killer, victim);
    }

    private void run(String key, Player killer, Player victim) {
        for (String command : getConfig().getStringList(key)) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                    Text.fill(command, "player", killer.getName(), "victim", victim.getName()));
        }
    }

    private static boolean sameIp(Player a, Player b) {
        InetSocketAddress x = a.getAddress();
        InetSocketAddress y = b.getAddress();
        return x != null && y != null && x.getAddress().equals(y.getAddress());
    }

    // ---------- Comandos ----------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("reload") || sub.equals("reset")) {
            if (!sender.hasPermission("nightnemesis.admin")) {
                text.send(sender, "no-permission");
            } else if (sub.equals("reload")) {
                reloadConfig();
                text.send(sender, "reloaded");
            } else {
                reset(sender, args.length > 1 ? args[1] : "");
            }
            return true;
        }
        if (!sender.hasPermission("nightnemesis.use")) {
            text.send(sender, "no-permission");
        } else if (sub.equals("top")) {
            top(sender);
        } else if (sender instanceof Player player) {
            mine(player);
        } else {
            text.send(sender, "player-only");
        }
        return true;
    }

    private void mine(Player player) {
        UUID me = player.getUniqueId();
        List<String> lines = new ArrayList<>();
        ConfigurationSection all = data.getConfigurationSection("streak");
        if (all != null) {
            for (String hunter : all.getKeys(false)) {
                int count = data.getInt("streak." + hunter + "." + me, 0);
                if (count > 0) {
                    lines.add(text.raw("line-hunter", "player", name(hunter), "count", count));
                }
            }
        }
        ConfigurationSection preys = data.getConfigurationSection("streak." + me);
        if (preys != null) {
            for (String prey : preys.getKeys(false)) {
                lines.add(text.raw("line-prey", "player", name(prey), "count", preys.getInt(prey)));
            }
        }
        if (lines.isEmpty()) {
            text.send(player, "empty");
            return;
        }
        text.send(player, "header");
        lines.stream().limit(15).forEach(l -> player.sendMessage(Text.of(l)));
    }

    private void top(CommandSender sender) {
        ConfigurationSection section = data.getConfigurationSection("revenge");
        if (section == null || section.getKeys(false).isEmpty()) {
            text.send(sender, "top-empty");
            return;
        }
        List<String> ids = new ArrayList<>(section.getKeys(false));
        ids.sort((a, b) -> Integer.compare(section.getInt(b), section.getInt(a)));
        text.send(sender, "top-header");
        for (int i = 0; i < Math.min(10, ids.size()); i++) {
            sender.sendMessage(Text.of(text.raw("top-line", "rank", i + 1,
                    "player", name(ids.get(i)), "count", section.getInt(ids.get(i)))));
        }
    }

    private void reset(CommandSender sender, String target) {
        ConfigurationSection names = data.getConfigurationSection("names");
        String found = null;
        if (names != null) {
            for (String id : names.getKeys(false)) {
                if (names.getString(id, "").equalsIgnoreCase(target)) {
                    found = id;
                }
            }
        }
        if (found == null) {
            text.send(sender, "unknown");
            return;
        }
        data.set("streak." + found, null);
        data.set("revenge." + found, null);
        ConfigurationSection all = data.getConfigurationSection("streak");
        if (all != null) {
            for (String hunter : all.getKeys(false)) {
                data.set("streak." + hunter + "." + found, null);
            }
        }
        dirty = true;
        save();
        text.send(sender, "reset", "player", target);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) {
            return null;
        }
        List<String> options = sender.hasPermission("nightnemesis.admin")
                ? List.of("top", "reset", "reload") : List.of("top");
        return options.stream().filter(o -> o.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
    }
}
