package net.nightfox.nightnemesis;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.ItemStack;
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
import java.util.concurrent.ThreadLocalRandom;

public final class NightNemesisPlugin extends JavaPlugin implements Listener {

    private Text text;
    private Fx fx;
    private File file;
    private YamlConfiguration data;
    private boolean dirty;
    private ItemMenu menu;
    private ClaimMenu claims;
    private File rewardsFile;
    private YamlConfiguration rewards;
    private final Map<UUID, Long> lastMessage = new HashMap<>();
    private final Map<String, Long> lastCounted = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        text = new Text(this);
        fx = new Fx(this);
        file = new File(getDataFolder(), "data.yml");
        data = YamlConfiguration.loadConfiguration(file);
        menu = new ItemMenu(this);
        rewardsFile = new File(getDataFolder(), "rewards.yml");
        rewards = YamlConfiguration.loadConfiguration(rewardsFile);
        getServer().getPluginManager().registerEvents(this, this);
        claims = new ClaimMenu(this, text, fx, this::stash, this::setStash);
        getServer().getPluginManager().registerEvents(menu, this);
        getServer().getPluginManager().registerEvents(claims, this);
        Bukkit.getScheduler().runTaskTimer(this, this::save, 1200L, 1200L);
    }

    @Override
    public void onDisable() {
        menu.closeAll();
        claims.closeAll();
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
            fx.play(killer, "sounds.nemesis");
            phrase("chat.nemesis-phrases", killer, victim);
            run("nemesis-commands", killer, victim);
        } else if (count > needed) {
            text.broadcast("dominating", "player", killer.getName(), "victim", victim.getName(), "count", count);
            phrase("chat.dominating-phrases", killer, victim);
        }
    }

    private void revenge(Player killer, Player victim) {
        String key = "revenge." + killer.getUniqueId();
        data.set(key, data.getInt(key, 0) + 1);
        dirty = true;
        text.broadcast("revenge", "player", killer.getName(), "victim", victim.getName());
        text.title(killer, "title-revenge", "subtitle-revenge", "victim", victim.getName());
        fx.play(killer, "sounds.revenge");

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
        phrase("chat.revenge-phrases", killer, victim);
        run("revenge-commands", killer, victim);
        reward(killer, victim);
    }

    // ---------- Premio por vengarse ----------

    private List<ItemStack> rewardItems() {
        List<ItemStack> out = new ArrayList<>();
        for (Object o : rewards.getList("items", List.of())) {
            if (o instanceof ItemStack stack && !stack.getType().isAir()) {
                out.add(stack.clone());
            }
        }
        return out;
    }

    private void saveRewardItems(List<ItemStack> items) {
        rewards.set("items", items);
        try {
            rewards.save(rewardsFile);
        } catch (IOException e) {
            getLogger().severe("No se pudo guardar rewards.yml: " + e.getMessage());
        }
    }

    private void reward(Player killer, Player victim) {
        if (!getConfig().getBoolean("revenge-reward.enabled") || rewardItems().isEmpty()) {
            return;
        }
        // Anti-trampa: dos amigos no pueden repetirlo sin parar.
        String cooldown = "rewarded." + killer.getUniqueId() + "." + victim.getUniqueId();
        long now = System.currentTimeMillis();
        if (now - data.getLong(cooldown, 0L) < getConfig().getLong("revenge-reward.cooldown-minutes") * 60_000L) {
            return;
        }
        data.set(cooldown, now);
        String key = "pending." + killer.getUniqueId();
        data.set(key, data.getInt(key, 0) + 1);
        dirty = true;
        if (getConfig().getBoolean("revenge-reward.claim")) {
            text.send(killer, "reward-ready", "victim", victim.getName());
        } else {
            // Un tick después, para que el jugador muerto ya haya soltado sus cosas.
            Bukkit.getScheduler().runTask(this, () -> deliver(killer));
        }
        save();
    }

    /** Items ganados que todavía no se han sacado. */
    private List<ItemStack> stash(UUID player) {
        List<ItemStack> out = new ArrayList<>();
        for (Object o : data.getList("stash." + player, List.of())) {
            if (o instanceof ItemStack stack && !stack.getType().isAir()) {
                out.add(stack.clone());
            }
        }
        return out;
    }

    private void setStash(UUID player, List<ItemStack> items) {
        data.set("stash." + player, items.isEmpty() ? null : items);
        dirty = true;
        save();
    }

    /** Pasa los premios pendientes a la lista de items. */
    private void unpack(UUID player) {
        int pending = data.getInt("pending." + player, 0);
        if (pending <= 0 || rewardItems().isEmpty()) {
            return;
        }
        List<ItemStack> stash = stash(player);
        for (int i = 0; i < pending; i++) {
            stash.addAll(rewardItems());
        }
        data.set("pending." + player, null);
        setStash(player, stash);
    }

    private void claim(Player player) {
        unpack(player.getUniqueId());
        if (stash(player.getUniqueId()).isEmpty()) {
            text.send(player, "nothing-to-claim");
        } else {
            claims.open(player);
        }
    }

    /** Sin /nemesis claim: entrega lo que quepa y guarda el resto. */
    private void deliver(Player player) {
        unpack(player.getUniqueId());
        List<ItemStack> left = new ArrayList<>();
        stash(player.getUniqueId()).forEach(s -> left.addAll(player.getInventory().addItem(s).values()));
        setStash(player.getUniqueId(), left);
        fx.play(player, "sounds.claim");
        if (!left.isEmpty()) {
            text.send(player, "inventory-full");
        }
    }
    // ---------- Chat entre némesis ----------

    /** Frase al azar que "dice" el ganador al perdedor. */
    private void phrase(String path, Player killer, Player victim) {
        List<String> phrases = getConfig().getStringList(path);
        if (!getConfig().getBoolean("chat.phrases-enabled") || phrases.isEmpty()) {
            return;
        }
        String phrase = phrases.get(ThreadLocalRandom.current().nextInt(phrases.size()));
        String line = Text.fill(getConfig().getString("chat.phrase-format", "{player}: {message}"),
                "player", killer.getName(), "victim", victim.getName(), "message",
                Text.fill(phrase, "player", killer.getName(), "victim", victim.getName()));
        if (getConfig().getBoolean("chat.phrases-public")) {
            Bukkit.broadcast(Text.of(line));
        } else {
            killer.sendMessage(Text.of(line));
            victim.sendMessage(Text.of(line));
        }
    }

    private void message(Player from, String[] args) {
        if (!getConfig().getBoolean("chat.msg-enabled")) {
            text.send(from, "msg-disabled");
            return;
        }
        String words = Text.clean(String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length))).trim();
        if (words.isEmpty()) {
            text.send(from, "msg-usage");
            return;
        }
        int needed = Math.max(2, getConfig().getInt("kills-to-nemesis", 3));
        UUID me = from.getUniqueId();
        List<Player> rivals = new ArrayList<>();
        for (Player other : Bukkit.getOnlinePlayers()) {
            UUID id = other.getUniqueId();
            if (!id.equals(me) && (streak(me, id) >= needed || streak(id, me) >= needed)) {
                rivals.add(other);
            }
        }
        if (rivals.isEmpty()) {
            text.send(from, "msg-nobody");
            return;
        }
        long now = System.currentTimeMillis();
        long wait = getConfig().getInt("chat.msg-cooldown-seconds") * 1000L - (now - lastMessage.getOrDefault(me, 0L));
        if (wait > 0) {
            text.send(from, "msg-wait", "seconds", (wait + 999) / 1000);
            return;
        }
        lastMessage.put(me, now);
        for (Player rival : rivals) {
            var line = Text.of(Text.fill(getConfig().getString("chat.msg-format", "{player} > {victim}: {message}"),
                    "player", from.getName(), "victim", rival.getName(), "message", words));
            from.sendMessage(line);
            rival.sendMessage(line);
            getLogger().info(from.getName() + " -> " + rival.getName() + ": " + words);
        }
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
        if (sub.equals("reload") || sub.equals("reset") || sub.equals("rewards")) {
            if (!sender.hasPermission("nightnemesis.admin")) {
                text.send(sender, "no-permission");
            } else if (sub.equals("reload")) {
                reloadConfig();
                text.send(sender, "reloaded");
            } else if (sub.equals("reset")) {
                reset(sender, args.length > 1 ? args[1] : "");
            } else {
                editReward(sender, args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "");
            }
            return true;
        }
        if (!sender.hasPermission("nightnemesis.use")) {
            text.send(sender, "no-permission");
        } else if (sub.equals("top")) {
            top(sender);
        } else if (sender instanceof Player player && sub.equals("claim")) {
            claim(player);
        } else if (sender instanceof Player player && sub.equals("msg")) {
            message(player, args);
        } else if (sender instanceof Player player) {
            mine(player);
        } else {
            text.send(sender, "player-only");
        }
        return true;
    }

    private void editReward(CommandSender sender, String option) {
        if (option.equals("on") || option.equals("off")) {
            getConfig().set("revenge-reward.enabled", option.equals("on"));
            saveConfig();
            text.send(sender, option.equals("on") ? "reward-on" : "reward-off");
        } else if (sender instanceof Player player) {
            menu.open(player, getConfig().getString("menus.rewards-title", ""), rewardItems(), this::saveRewardItems);
        } else {
            text.send(sender, "player-only");
        }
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
        lines.stream().limit(Math.max(1, getConfig().getInt("list-size"))).forEach(l -> player.sendMessage(Text.of(l)));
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
        for (int i = 0; i < Math.min(Math.max(1, getConfig().getInt("top-size")), ids.size()); i++) {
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
        boolean admin = sender.hasPermission("nightnemesis.admin");
        List<String> options;
        if (args.length == 1) {
            options = admin ? List.of("top", "claim", "msg", "rewards", "reset", "reload") : List.of("top", "claim", "msg");
        } else if (admin && args.length == 2 && args[0].equalsIgnoreCase("rewards")) {
            options = List.of("on", "off");
        } else {
            return null;
        }
        return options.stream().filter(o -> o.startsWith(args[args.length - 1].toLowerCase(Locale.ROOT))).toList();
    }
}
