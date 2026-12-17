package net.nightfox.nighttrack;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.entity.Trident;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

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
    private NamespacedKey playersKey;
    private NamespacedKey mobsKey;
    private NamespacedKey lastKey;
    private final TreeMap<Integer, String> ranks = new TreeMap<>();
    private final Map<String, Long> lastCounted = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        text = new Text(this);
        playersKey = new NamespacedKey(this, "players");
        mobsKey = new NamespacedKey(this, "mobs");
        lastKey = new NamespacedKey(this, "last");
        loadRanks();
        getServer().getPluginManager().registerEvents(this, this);
    }

    private void loadRanks() {
        ranks.clear();
        ConfigurationSection section = getConfig().getConfigurationSection("ranks");
        if (section != null) {
            for (String key : section.getKeys(false)) {
                try {
                    ranks.put(Integer.parseInt(key), section.getString(key, key));
                } catch (NumberFormatException e) {
                    getLogger().warning("ranks: '" + key + "' no es un número.");
                }
            }
        }
        ranks.putIfAbsent(0, "&7Novata");
    }

    private static boolean isWeapon(ItemStack stack) {
        if (stack == null) {
            return false;
        }
        String n = stack.getType().name();
        return n.endsWith("_SWORD") || n.endsWith("_AXE") || n.endsWith("_SPEAR")
                || stack.getType() == Material.BOW || stack.getType() == Material.CROSSBOW
                || stack.getType() == Material.TRIDENT || stack.getType() == Material.MACE;
    }

    private boolean tracked(ItemStack stack) {
        return stack != null && stack.hasItemMeta()
                && stack.getItemMeta().getPersistentDataContainer().has(playersKey, PersistentDataType.INTEGER);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (event.isCancelled() || killer == null || killer.equals(event.getEntity())) {
            return;
        }
        boolean isPlayer = event.getEntity() instanceof Player;
        if (!isPlayer && !getConfig().getBoolean("count-mobs", true)) {
            return;
        }

        // Si mató con un tridente lanzado, el arma ya no está en la mano.
        Trident trident = event.getDamageSource().getDirectEntity() instanceof Trident t ? t : null;
        ItemStack weapon = trident != null ? trident.getItemStack() : killer.getInventory().getItemInMainHand();
        if (!tracked(weapon)) {
            return;
        }
        if (isPlayer) {
            String pair = killer.getUniqueId() + ":" + event.getEntity().getUniqueId();
            long now = System.currentTimeMillis();
            long wait = getConfig().getInt("seconds-between-kills", 10) * 1000L;
            if (now - lastCounted.getOrDefault(pair, 0L) < wait) {
                return;
            }
            lastCounted.put(pair, now);
        }

        ItemMeta meta = weapon.getItemMeta();
        PersistentDataContainer data = meta.getPersistentDataContainer();
        NamespacedKey counter = isPlayer ? playersKey : mobsKey;
        int before = data.getOrDefault(counter, PersistentDataType.INTEGER, 0);
        data.set(counter, PersistentDataType.INTEGER, before + 1);
        if (isPlayer) {
            data.set(lastKey, PersistentDataType.STRING, event.getEntity().getName());
        }
        render(meta);
        weapon.setItemMeta(meta);
        if (trident != null) {
            trident.setItemStack(weapon);
        }

        if (isPlayer && ranks.containsKey(before + 1)) {
            String rank = ranks.get(before + 1);
            text.send(killer, "rank-up", "rank", rank, "players", before + 1);
            text.broadcast("rank-broadcast", "player", killer.getName(), "rank", rank);
            killer.playSound(killer.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 0.8f);
        }
    }

    private void render(ItemMeta meta) {
        PersistentDataContainer data = meta.getPersistentDataContainer();
        int players = data.getOrDefault(playersKey, PersistentDataType.INTEGER, 0);
        int mobs = data.getOrDefault(mobsKey, PersistentDataType.INTEGER, 0);
        String last = data.getOrDefault(lastKey, PersistentDataType.STRING, "-");
        String rank = ranks.floorEntry(players).getValue();
        Integer next = ranks.higherKey(players);
        String progress;
        if (next == null) {
            progress = "&#FFD166★ Rango máximo ★";
        } else {
            int base = ranks.floorKey(players);
            int filled = (players - base) * 20 / (next - base);
            progress = "&#4CC9F0" + "|".repeat(filled) + "&8" + "|".repeat(20 - filled) + " &7" + players + "/" + next;
        }

        List<Component> lore = withoutOurs(meta.lore());
        for (String line : getConfig().getStringList("lore")) {
            lore.add(Text.of(Text.fill(line, "rank", rank, "players", players, "mobs", mobs,
                    "last", last, "progress", progress)).insertion(MARK));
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

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "on" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("reload")) {
            if (!sender.hasPermission("nighttrack.admin")) {
                text.send(sender, "no-permission");
                return true;
            }
            reloadConfig();
            loadRanks();
            text.send(sender, "reloaded");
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
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (!isWeapon(hand)) {
            text.send(player, "not-weapon");
            return true;
        }
        ItemMeta meta = hand.getItemMeta();
        if (sub.equals("off")) {
            if (!tracked(hand)) {
                text.send(player, "none");
                return true;
            }
            meta.getPersistentDataContainer().remove(playersKey);
            meta.getPersistentDataContainer().remove(mobsKey);
            meta.getPersistentDataContainer().remove(lastKey);
            meta.lore(withoutOurs(meta.lore()));
            hand.setItemMeta(meta);
            text.send(player, "disabled");
            return true;
        }
        if (tracked(hand)) {
            text.send(player, "already");
            return true;
        }
        meta.getPersistentDataContainer().set(playersKey, PersistentDataType.INTEGER, 0);
        render(meta);
        hand.setItemMeta(meta);
        text.send(player, "enabled");
        player.playSound(player.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 1f, 1.2f);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) {
            return List.of();
        }
        return java.util.stream.Stream.of("on", "off", "reload")
                .filter(o -> o.startsWith(args[0].toLowerCase(Locale.ROOT)))
                .filter(o -> !o.equals("reload") || sender.hasPermission("nighttrack.admin"))
                .toList();
    }
}
