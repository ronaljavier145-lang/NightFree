package net.nightfox.nighttrack;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.entity.Trident;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

public final class NightTrackPlugin extends JavaPlugin implements Listener {

    /** Marca invisible para reconocer nuestras líneas y no tocar el resto de la descripción. */
    private static final String MARK = "nighttrack";

    private Text text;
    private Fx fx;
    private ItemMenu menu;
    private ClaimMenu claims;
    private Rewards rewards;
    private NamespacedKey playersKey;
    private NamespacedKey mobsKey;
    private NamespacedKey lastKey;
    private NamespacedKey blocksKey;
    private NamespacedKey offKey;
    private final TreeMap<Integer, String> weaponRanks = new TreeMap<>();
    private final TreeMap<Integer, String> toolRanks = new TreeMap<>();
    private final Map<String, Long> lastCounted = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        text = new Text(this);
        fx = new Fx(this);
        menu = new ItemMenu(this);
        rewards = new Rewards(this);
        claims = new ClaimMenu(this, text, fx, rewards::stash, rewards::setStash);
        playersKey = new NamespacedKey(this, "players");
        mobsKey = new NamespacedKey(this, "mobs");
        lastKey = new NamespacedKey(this, "last");
        blocksKey = new NamespacedKey(this, "blocks");
        offKey = new NamespacedKey(this, "off");
        loadRanks("ranks", weaponRanks);
        loadRanks("tool-ranks", toolRanks);
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(menu, this);
        getServer().getPluginManager().registerEvents(claims, this);
    }

    @Override
    public void onDisable() {
        menu.closeAll();
        claims.closeAll();
    }

    private void loadRanks(String path, TreeMap<Integer, String> into) {
        into.clear();
        ConfigurationSection section = getConfig().getConfigurationSection(path);
        if (section != null) {
            for (String key : section.getKeys(false)) {
                try {
                    into.put(Integer.parseInt(key), section.getString(key, key));
                } catch (NumberFormatException e) {
                    getLogger().warning(path + ": '" + key + "' no es un número.");
                }
            }
        }
        into.putIfAbsent(0, "&7-");
    }

    // ---------- Qué items cuentan ----------

    /** Las listas usan el nombre del material: "_SWORD" = cualquiera que termine así. */
    private boolean matches(ItemStack stack, String path) {
        if (stack == null) {
            return false;
        }
        String name = stack.getType().name();
        for (String entry : getConfig().getStringList(path)) {
            String e = entry.toUpperCase(Locale.ROOT);
            if (e.startsWith("_") ? name.endsWith(e) : name.equals(e)) {
                return true;
            }
        }
        return false;
    }

    private boolean isWeapon(ItemStack stack) {
        return matches(stack, "weapons");
    }

    private boolean isTool(ItemStack stack) {
        return matches(stack, "tools");
    }

    /** true: este item sube rompiendo bloques. Las hachas son arma y herramienta a la vez. */
    private boolean levelsByBlocks(ItemStack stack) {
        return isTool(stack) && (!isWeapon(stack) || "blocks".equalsIgnoreCase(getConfig().getString("both-level-by")));
    }

    /** "_ORE" = termina así, "*" = cualquiera, lo demás es el nombre exacto. */
    private static boolean fits(String name, String pattern) {
        String p = pattern.toUpperCase(Locale.ROOT);
        return p.equals("*") || (p.startsWith("_") ? name.endsWith(p) : name.equals(p));
    }

    /** Puntos que da un bloque con esa herramienta, según "mining" en config.yml. 0 = no cuenta. */
    private int points(ItemStack tool, String block) {
        ConfigurationSection mining = getConfig().getConfigurationSection("mining");
        if (mining == null) {
            return 1;
        }
        ConfigurationSection blocks = null;
        for (String key : mining.getKeys(false)) {
            if (!key.equalsIgnoreCase("default") && fits(tool.getType().name(), key)) {
                blocks = mining.getConfigurationSection(key);
                break;
            }
        }
        if (blocks == null) {
            blocks = mining.getConfigurationSection("default");
        }
        if (blocks == null) {
            return 1;
        }
        // Gana el nombre exacto; luego la terminación más larga; al final "*".
        String best = null;
        for (String key : blocks.getKeys(false)) {
            if (fits(block, key) && (best == null || key.equalsIgnoreCase(block)
                    || (!best.equalsIgnoreCase(block) && (best.equals("*") || key.length() > best.length())))) {
                best = key;
            }
        }
        return best == null ? 0 : Math.max(0, blocks.getInt(best));
    }

    private void refresh(ItemStack stack) {
        if (stack == null || !tracked(stack)) {
            return;
        }
        ItemMeta meta = stack.getItemMeta();
        List<Component> before = meta.lore();
        render(meta, stack);
        if (!java.util.Objects.equals(before, meta.lore())) {
            stack.setItemMeta(meta);
        }
    }

    /** Así los cambios del config.yml se ven al coger el item. */
    @EventHandler
    public void onHeld(PlayerItemHeldEvent event) {
        refresh(event.getPlayer().getInventory().getItem(event.getNewSlot()));
    }

    private boolean tracked(ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) {
            return false;
        }
        PersistentDataContainer data = stack.getItemMeta().getPersistentDataContainer();
        return data.has(playersKey, PersistentDataType.INTEGER) || data.has(blocksKey, PersistentDataType.INTEGER);
    }

    private boolean counts(ItemStack stack) {
        if (stack.hasItemMeta()
                && stack.getItemMeta().getPersistentDataContainer().has(offKey, PersistentDataType.BYTE)) {
            return false;
        }
        return tracked(stack) || getConfig().getBoolean("auto");
    }

    private boolean disabled(Player player) {
        return !player.hasPermission("nighttrack.use")
                || getConfig().getStringList("disabled-worlds").contains(player.getWorld().getName());
    }

    // ---------- Contar ----------

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        ItemStack tool = player.getInventory().getItemInMainHand();
        // Las plantas y antorchas se rompen de un toque: no cuentan.
        if (!getConfig().getBoolean("count-blocks") || disabled(player) || !isTool(tool) || !counts(tool)
                || (player.getGameMode() == GameMode.CREATIVE && !getConfig().getBoolean("count-in-creative"))
                || event.getBlock().getType().getHardness() <= 0) {
            return;
        }
        int points = points(tool, event.getBlock().getType().name());
        if (points <= 0) {
            return;
        }
        ItemMeta meta = tool.getItemMeta();
        PersistentDataContainer data = meta.getPersistentDataContainer();
        int before = data.getOrDefault(blocksKey, PersistentDataType.INTEGER, 0);
        int now = before + points;
        data.set(blocksKey, PersistentDataType.INTEGER, now);
        render(meta, tool);
        tool.setItemMeta(meta);
        if (levelsByBlocks(tool)) {
            // Un bloque que vale varios puntos puede saltarse el número exacto del rango.
            var reached = toolRanks.subMap(before, false, now, true);
            reached.forEach((amount, rank) ->
                    levelUp(player, "tool", rank, amount, amount.equals(reached.lastKey())));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (event.isCancelled() || killer == null || killer.equals(event.getEntity()) || disabled(killer)) {
            return;
        }
        boolean isPlayer = event.getEntity() instanceof Player;
        if (!isPlayer && !getConfig().getBoolean("count-mobs")) {
            return;
        }
        // Si mató con un tridente lanzado, el arma ya no está en la mano.
        Trident trident = event.getDamageSource().getDirectEntity() instanceof Trident t ? t : null;
        ItemStack weapon = trident != null ? trident.getItemStack() : killer.getInventory().getItemInMainHand();
        if (!isWeapon(weapon) || !counts(weapon)) {
            return;
        }
        if (isPlayer) {
            String pair = killer.getUniqueId() + ":" + event.getEntity().getUniqueId();
            long now = System.currentTimeMillis();
            long wait = getConfig().getInt("seconds-between-kills") * 1000L;
            if (now - lastCounted.getOrDefault(pair, 0L) < wait) {
                return;
            }
            lastCounted.put(pair, now);
        }

        ItemMeta meta = weapon.getItemMeta();
        PersistentDataContainer data = meta.getPersistentDataContainer();
        NamespacedKey counter = isPlayer ? playersKey : mobsKey;
        int value = data.getOrDefault(counter, PersistentDataType.INTEGER, 0) + 1;
        data.set(counter, PersistentDataType.INTEGER, value);
        if (isPlayer) {
            data.set(lastKey, PersistentDataType.STRING, event.getEntity().getName());
        } else if (!data.has(playersKey, PersistentDataType.INTEGER)) {
            data.set(playersKey, PersistentDataType.INTEGER, 0);
        }
        render(meta, weapon);
        weapon.setItemMeta(meta);
        if (trident != null) {
            trident.setItemStack(weapon);
        }
        if (isPlayer && !levelsByBlocks(weapon) && weaponRanks.containsKey(value)) {
            levelUp(killer, "weapon", weaponRanks.get(value), value, true);
        }
    }

    // ---------- Subida de rango ----------

    private void levelUp(Player player, String type, String rank, int amount, boolean show) {
        text.send(player, "rank-up", "rank", rank, "amount", amount, "players", amount);
        text.broadcast("rank-broadcast", "player", player.getName(), "rank", rank);
        fx.play(player, "sounds.rank-up");
        if (rewards.earn(player.getUniqueId(), type + "-" + amount)) {
            text.send(player, "reward-ready", "rank", rank);
        }
        if (show && getConfig().getBoolean("animation.enabled")) {
            animate(player, rank);
        }
    }

    /** Espiral de partículas y título que cambia. Solo lo ve quien sube. */
    private void animate(Player player, String rank) {
        Particle particle = fx.particle("animation.particle");
        List<String> frames = getConfig().getStringList("animation.title-frames");
        String subtitle = Text.fill(getConfig().getString("animation.subtitle", ""), "rank", rank);
        int duration = Math.max(10, getConfig().getInt("animation.duration-ticks"));
        double radius = getConfig().getDouble("animation.radius");
        int[] tick = {0};
        player.getScheduler().runAtFixedRate(this, task -> {
            int t = tick[0]++;
            if (t >= duration) {
                task.cancel();
                return;
            }
            if (particle != null) {
                double angle = t * 0.45;
                double height = 2.2 * t / duration;
                for (int arm = 0; arm < 2; arm++) {
                    double a = angle + arm * Math.PI;
                    Location at = player.getLocation().add(Math.cos(a) * radius, height, Math.sin(a) * radius);
                    player.spawnParticle(particle, at, 3, 0.03, 0.03, 0.03, 0);
                }
            }
            if (!frames.isEmpty() && t % 3 == 0) {
                int index = Math.min(frames.size() - 1, t * frames.size() / duration);
                player.showTitle(Title.title(Text.of(Text.fill(frames.get(index), "rank", rank)), Text.of(subtitle),
                        Title.Times.times(Duration.ZERO, Duration.ofMillis(700), Duration.ofMillis(300))));
            }
        }, null, 1L, 1L);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        int pending = rewards.pending(event.getPlayer().getUniqueId());
        if (pending > 0) {
            text.send(event.getPlayer(), "pending", "amount", pending);
        }
    }

    // ---------- Descripción del item ----------

    private String bar(int filled, int length) {
        String symbol = getConfig().getString("progress-bar.symbol", "|");
        return getConfig().getString("progress-bar.full-color", "&b") + symbol.repeat(filled)
                + getConfig().getString("progress-bar.empty-color", "&8") + symbol.repeat(length - filled);
    }

    private void render(ItemMeta meta, ItemStack item) {
        PersistentDataContainer data = meta.getPersistentDataContainer();
        int players = data.getOrDefault(playersKey, PersistentDataType.INTEGER, 0);
        int mobs = data.getOrDefault(mobsKey, PersistentDataType.INTEGER, 0);
        int blocks = data.getOrDefault(blocksKey, PersistentDataType.INTEGER, 0);
        String last = data.getOrDefault(lastKey, PersistentDataType.STRING, "-");
        boolean weapon = isWeapon(item);
        boolean byBlocks = levelsByBlocks(item);
        TreeMap<Integer, String> table = byBlocks ? toolRanks : weaponRanks;
        int score = byBlocks ? blocks : players;
        String rank = table.floorEntry(score).getValue();
        Integer next = table.higherKey(score);
        String progress;
        if (next == null) {
            progress = getConfig().getString("progress-bar.max-text", "");
        } else {
            int base = table.floorKey(score);
            int length = Math.max(1, Math.min(60, getConfig().getInt("progress-bar.length")));
            progress = Text.fill(getConfig().getString("progress-bar.format", "{bar}"),
                    "bar", bar((score - base) * length / (next - base), length), "current", score, "next", next);
        }

        List<String> template = new ArrayList<>(getConfig().getStringList(weapon ? "lore" : "tool-lore"));
        String extra = getConfig().getString("axe-blocks-line", "");
        if (weapon && isTool(item) && !extra.isEmpty()) {
            template.add(Math.max(0, template.size() - 2), extra);
        }
        // Ventana propia para un tipo de item (picos, palas...), si está puesta en config.yml.
        ConfigurationSection own = getConfig().getConfigurationSection("lore-by-item");
        if (own != null) {
            for (String key : own.getKeys(false)) {
                if (fits(item.getType().name(), key)) {
                    template = own.getStringList(key);
                    break;
                }
            }
        }
        List<Component> lore = withoutOurs(meta.lore());
        for (String line : template) {
            lore.add(Text.of(Text.fill(line, "rank", rank, "players", players, "mobs", mobs,
                    "blocks", blocks, "last", last, "progress", progress)).insertion(MARK));
        }
        meta.lore(lore);
    }

    private static List<Component> withoutOurs(List<Component> lore) {
        List<Component> out = new ArrayList<>();
        if (lore != null) {
            for (Component line : lore) {
                if (!MARK.equals(line.insertion())) {
                    out.add(line);
                }
            }
        }
        return out;
    }

    // ---------- Comandos ----------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "on" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("reload") || sub.equals("rewards")) {
            if (!sender.hasPermission("nighttrack.admin")) {
                text.send(sender, "no-permission");
            } else if (sub.equals("reload")) {
                reloadConfig();
                loadRanks("ranks", weaponRanks);
                loadRanks("tool-ranks", toolRanks);
                for (Player online : getServer().getOnlinePlayers()) {
                    for (ItemStack stack : online.getInventory().getContents()) {
                        refresh(stack);
                    }
                }
                text.send(sender, "reloaded");
            } else {
                editRewards(sender, args);
            }
            return true;
        }
        if (!(sender instanceof Player player)) {
            text.send(sender, "player-only");
            return true;
        }
        if (!player.hasPermission("nighttrack.use")) {
            text.send(sender, "no-permission");
            return true;
        }
        if (sub.equals("claim")) {
            if (rewards.pending(player.getUniqueId()) == 0) {
                text.send(player, "nothing-to-claim");
                return true;
            }
            rewards.unpack(player);
            if (!rewards.stash(player.getUniqueId()).isEmpty()) {
                claims.open(player);
            }
            return true;
        }
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (!isWeapon(hand) && !isTool(hand)) {
            text.send(player, "not-weapon");
            return true;
        }
        ItemMeta meta = hand.getItemMeta();
        PersistentDataContainer data = meta.getPersistentDataContainer();
        if (sub.equals("off")) {
            for (NamespacedKey key : List.of(playersKey, mobsKey, lastKey, blocksKey)) {
                data.remove(key);
            }
            data.set(offKey, PersistentDataType.BYTE, (byte) 1);
            meta.lore(withoutOurs(meta.lore()));
            hand.setItemMeta(meta);
            text.send(player, "disabled");
            return true;
        }
        if (tracked(hand)) {
            text.send(player, "already");
            return true;
        }
        data.remove(offKey);
        data.set(levelsByBlocks(hand) ? blocksKey : playersKey, PersistentDataType.INTEGER, 0);
        render(meta, hand);
        hand.setItemMeta(meta);
        text.send(player, "enabled");
        fx.play(player, "sounds.enabled");
        return true;
    }

    private void editRewards(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            text.send(sender, "player-only");
            return;
        }
        String type = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        TreeMap<Integer, String> table = type.equals("weapon") ? weaponRanks : type.equals("tool") ? toolRanks : null;
        int amount;
        try {
            amount = Integer.parseInt(args.length > 2 ? args[2] : "");
        } catch (NumberFormatException e) {
            amount = -1;
        }
        if (table == null || amount <= 0 || !table.containsKey(amount)) {
            text.send(sender, "rewards-usage",
                    "weapon", table(weaponRanks), "tool", table(toolRanks));
            return;
        }
        String key = type + "-" + amount;
        menu.open(player, Text.fill(getConfig().getString("menus.rewards-title", ""), "rank", table.get(amount)),
                rewards.items(key), items -> rewards.setItems(key, items));
    }

    private static String table(TreeMap<Integer, String> ranks) {
        return String.join(", ", ranks.keySet().stream().filter(k -> k > 0).map(String::valueOf).toList());
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        boolean admin = sender.hasPermission("nighttrack.admin");
        List<String> options = new ArrayList<>();
        if (args.length == 1) {
            options.addAll(List.of("on", "off", "claim"));
            if (admin) {
                options.addAll(List.of("rewards", "reload"));
            }
        } else if (admin && args[0].equalsIgnoreCase("rewards")) {
            if (args.length == 2) {
                options.addAll(List.of("weapon", "tool"));
            } else if (args.length == 3) {
                (args[1].equalsIgnoreCase("tool") ? toolRanks : weaponRanks).keySet().stream()
                        .filter(k -> k > 0).forEach(k -> options.add(String.valueOf(k)));
            }
        }
        return options.stream().filter(o -> o.startsWith(args[args.length - 1].toLowerCase(Locale.ROOT))).toList();
    }
}
