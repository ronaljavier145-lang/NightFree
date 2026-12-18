package net.nightfox.nightrecap;

import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class NightRecapPlugin extends JavaPlugin implements Listener {

    private record Hit(UUID attacker, String source, String weapon, Material icon, double damage, long time) {
    }

    private static final class Menu implements InventoryHolder {
        private Inventory inventory;
        private UUID owner;
        private String ownerName;
        private int page;
        /** true = lista de muertes, false = detalle de una. */
        private boolean list;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final Map<UUID, Deque<Hit>> hits = new HashMap<>();
    private History history;
    private Text text;
    private Fx fx;
    private Gui gui;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        text = new Text(this);
        fx = new Fx(this);
        gui = new Gui(this);
        history = new History(this);
        getServer().getPluginManager().registerEvents(this, this);
    }

    @Override
    public void onDisable() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Menu) {
                p.closeInventory();
            }
        }
    }

    private boolean disabled(Player p) {
        return getConfig().getStringList("disabled-worlds").contains(p.getWorld().getName());
    }

    // ---------- Registro del daño ----------

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player victim) || disabled(victim)) {
            return;
        }
        double damage = Math.min(event.getFinalDamage(), victim.getHealth());
        if (damage <= 0) {
            return;
        }
        UUID attacker = null;
        String source = causeName(event.getCause());
        String weapon = source;
        Material icon = causeIcon(event.getCause());

        if (event instanceof EntityDamageByEntityEvent byEntity) {
            Entity damager = byEntity.getDamager();
            String projectile = null;
            if (damager instanceof Projectile shot && shot.getShooter() instanceof Entity shooter) {
                projectile = word(shot.getType() == org.bukkit.entity.EntityType.TRIDENT ? "trident" : "projectile");
                damager = shooter;
            } else if (damager instanceof TNTPrimed tnt && tnt.getSource() != null) {
                projectile = word("tnt");
                damager = tnt.getSource();
            }
            if (damager instanceof Player player && !player.equals(victim)) {
                attacker = player.getUniqueId();
                source = player.getName();
                ItemStack hand = player.getInventory().getItemInMainHand();
                if (hand.getType() == Material.AIR) {
                    weapon = projectile != null ? projectile : word("fists");
                    icon = Material.PLAYER_HEAD;
                } else {
                    weapon = itemName(hand);
                    icon = hand.getType();
                }
            } else if (damager instanceof LivingEntity mob && !(damager instanceof Player)) {
                source = Text.clean(mob.getName());
                weapon = projectile != null ? projectile : word("attack");
                icon = Material.ZOMBIE_HEAD;
            }
        }
        long now = System.currentTimeMillis();
        Deque<Hit> list = hits.computeIfAbsent(victim.getUniqueId(), k -> new ArrayDeque<>());
        list.addLast(new Hit(attacker, source, weapon, icon, damage, now));
        prune(list, now);
    }

    private void prune(Deque<Hit> list, long now) {
        long limit = now - getConfig().getInt("window-seconds", 15) * 1000L;
        while (!list.isEmpty() && (list.peekFirst().time() < limit || list.size() > 200)) {
            list.removeFirst();
        }
    }

    // ---------- Muerte ----------

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getPlayer();
        Deque<Hit> list = hits.remove(victim.getUniqueId());
        if (event.isCancelled() || disabled(victim)) {
            return;
        }
        if (list == null) {
            list = new ArrayDeque<>();
        }
        prune(list, System.currentTimeMillis());

        Map<String, History.Source> grouped = new LinkedHashMap<>();
        double total = 0;
        for (Hit hit : list) {
            String key = hit.attacker() != null ? hit.attacker().toString() : hit.source();
            History.Source s = grouped.computeIfAbsent(key, k -> new History.Source());
            s.attacker = hit.attacker();
            s.name = hit.source();
            s.weapon = hit.weapon();
            s.icon = hit.icon();
            s.damage += hit.damage();
            s.hits++;
            total += hit.damage();
        }
        List<History.Source> sources = new ArrayList<>(grouped.values());
        sources.sort((a, b) -> Double.compare(b.damage, a.damage));

        Player killer = victim.getKiller();
        Hit last = list.peekLast();
        String killerName = killer != null ? killer.getName() : last != null ? last.source() : word("unknown");
        String weapon = last != null ? last.weapon() : "-";
        double health = 0;
        double distance = -1;
        if (killer != null) {
            History.Source s = grouped.get(killer.getUniqueId().toString());
            if (s != null) {
                weapon = s.weapon;
            }
            health = killer.getHealth();
            if (killer.getWorld().equals(victim.getWorld())) {
                distance = killer.getLocation().distance(victim.getLocation());
            }
        }
        History.Death death = new History.Death(System.currentTimeMillis(), sources, total, killerName,
                killer == null ? null : killer.getUniqueId(), weapon, health, distance, victim.getWorld().getName(),
                victim.getLocation().getBlockX(), victim.getLocation().getBlockY(), victim.getLocation().getBlockZ());
        history.add(victim.getUniqueId(), death);
        fx.play(victim, "sounds.death");
        if (getConfig().getBoolean("summary.enabled")) {
            sendSummary(victim, death, killer != null);
        }
        sendAssists(victim, killer, death);
    }

    private void sendSummary(Player victim, History.Death recap, boolean byPlayer) {
        text.send(victim, byPlayer ? "summary-killer" : "summary-other",
                "killer", recap.killer(), "weapon", recap.weapon(), "health", hearts(recap.killerHealth()));
        recap.sources().stream().limit(Math.max(0, getConfig().getInt("summary.lines"))).forEach(s -> {
            String line = text.raw("summary-line", "source", s.name, "damage", hearts(s.damage),
                    "percent", percent(s.damage, recap.total()), "hits", s.hits);
            victim.sendMessage(Text.of(line));
        });
        victim.sendMessage(Text.of(text.raw("summary-button")).clickEvent(ClickEvent.runCommand("/recap")));
    }

    private void sendAssists(Player victim, Player killer, History.Death recap) {
        int min = getConfig().getInt("assist-percent", 25);
        if (min <= 0) {
            return;
        }
        for (History.Source s : recap.sources()) {
            if (s.attacker == null || (killer != null && s.attacker.equals(killer.getUniqueId()))) {
                continue;
            }
            Player helper = Bukkit.getPlayer(s.attacker);
            int pct = percent(s.damage, recap.total());
            if (helper != null && pct >= min) {
                text.send(helper, "assist", "percent", pct, "victim", victim.getName());
            }
        }
    }

    // ---------- Menús ----------

    private static final int PAGE = 45;

    private Menu menu(UUID owner, String ownerName, int page, boolean list, int size) {
        Menu menu = new Menu();
        menu.owner = owner;
        menu.ownerName = ownerName;
        menu.page = page;
        menu.list = list;
        menu.inventory = Bukkit.createInventory(menu, size, Text.of(getConfig().getString("menu-title", "Recap")));
        return menu;
    }

    private void openList(Player viewer, UUID owner, String ownerName, int page) {
        List<History.Death> deaths = history.of(owner);
        int pages = Math.max(1, (deaths.size() + PAGE - 1) / PAGE);
        page = Math.max(0, Math.min(page, pages - 1));
        Menu menu = menu(owner, ownerName, page, true, 54);
        SimpleDateFormat date = dateFormat();
        for (int i = 0; i < PAGE && page * PAGE + i < deaths.size(); i++) {
            int index = page * PAGE + i;
            History.Death d = deaths.get(index);
            menu.inventory.setItem(i, head(d.killerId(), gui.item("menus.death", "number", deaths.size() - index,
                    "killer", d.killer(), "date", date.format(new Date(d.time())), "weapon", d.weapon(),
                    "damage", hearts(d.total()), "x", d.x(), "y", d.y(), "z", d.z(), "world", d.world())));
        }
        ItemStack filler = gui.item("menus.filler");
        for (int i = PAGE; i < 54; i++) {
            menu.inventory.setItem(i, filler);
        }
        if (page > 0) {
            menu.inventory.setItem(45, gui.item("menus.previous"));
        }
        menu.inventory.setItem(49, gui.item("menus.info", "player", ownerName, "total", deaths.size(),
                "page", page + 1, "pages", pages));
        if (page < pages - 1) {
            menu.inventory.setItem(53, gui.item("menus.next"));
        }
        viewer.openInventory(menu.inventory);
        fx.play(viewer, "sounds.menu");
    }

    private SimpleDateFormat dateFormat() {
        try {
            return new SimpleDateFormat(getConfig().getString("date-format", "dd/MM HH:mm"));
        } catch (IllegalArgumentException e) {
            return new SimpleDateFormat("dd/MM HH:mm");
        }
    }

    private void openDetail(Player viewer, UUID owner, String ownerName, int page, History.Death recap) {
        Menu menu = menu(owner, ownerName, page, false, 27);
        ItemStack filler = gui.item("menus.filler");
        for (int i = 0; i < 27; i++) {
            menu.inventory.setItem(i, filler);
        }
        String path = recap.distance() >= 0 ? "menus.summary-player" : "menus.summary-other";
        menu.inventory.setItem(4, gui.item(path, "killer", recap.killer(), "weapon", recap.weapon(),
                "damage", hearts(recap.total()), "x", recap.x(), "y", recap.y(), "z", recap.z(),
                "distance", String.format(Locale.US, "%.1f", recap.distance()),
                "health", hearts(recap.killerHealth())));

        int slot = 10;
        for (History.Source s : recap.sources()) {
            if (slot > 16) {
                break;
            }
            ItemStack button = gui.item("menus.source", "source", s.name, "weapon", s.weapon,
                    "damage", hearts(s.damage), "hits", s.hits, "percent", percent(s.damage, recap.total()),
                    "bar", bar(s.damage, recap.total()));
            if (s.attacker == null) {
                button = button.withType(s.icon.isItem() ? s.icon : Material.BARRIER);
            }
            menu.inventory.setItem(slot++, head(s.attacker, button));
        }
        menu.inventory.setItem(22, gui.item("menus.back"));
        viewer.openInventory(menu.inventory);
    }

    /** Si hay uuid, el botón pasa a ser la cabeza de ese jugador. */
    private static ItemStack head(UUID player, ItemStack button) {
        if (player == null) {
            return button;
        }
        ItemStack stack = button.withType(Material.PLAYER_HEAD);
        if (stack.getItemMeta() instanceof SkullMeta skull) {
            skull.setOwningPlayer(Bukkit.getOfflinePlayer(player));
            stack.setItemMeta(skull);
        }
        return stack;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Menu menu)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player viewer)) {
            return;
        }
        int slot = event.getRawSlot();
        // Se abre en el siguiente tick: no se puede cambiar de inventario dentro del clic.
        if (!menu.list) {
            if (slot == 22) {
                later(() -> openList(viewer, menu.owner, menu.ownerName, menu.page));
            }
            return;
        }
        if (slot == 45 && menu.page > 0) {
            later(() -> openList(viewer, menu.owner, menu.ownerName, menu.page - 1));
        } else if (slot == 53) {
            later(() -> openList(viewer, menu.owner, menu.ownerName, menu.page + 1));
        } else if (slot >= 0 && slot < PAGE) {
            List<History.Death> deaths = history.of(menu.owner);
            int index = menu.page * PAGE + slot;
            if (index < deaths.size()) {
                History.Death death = deaths.get(index);
                later(() -> openDetail(viewer, menu.owner, menu.ownerName, menu.page, death));
            }
        }
    }

    private void later(Runnable action) {
        Bukkit.getScheduler().runTask(this, action);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Menu) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        hits.remove(event.getPlayer().getUniqueId());
        history.forget(event.getPlayer().getUniqueId());
    }

    // ---------- Comando ----------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            if (!sender.hasPermission("nightrecap.admin")) {
                text.send(sender, "no-permission");
                return true;
            }
            reloadConfig();
            text.send(sender, "reloaded");
            return true;
        }
        if (!(sender instanceof Player player)) {
            text.send(sender, "player-only");
            return true;
        }
        UUID target = player.getUniqueId();
        String name = player.getName();
        if (args.length == 1 && !args[0].equalsIgnoreCase(player.getName())) {
            if (!sender.hasPermission("nightrecap.others")) {
                text.send(sender, "no-permission");
                return true;
            }
            OfflinePlayer other = Bukkit.getPlayerExact(args[0]) != null
                    ? Bukkit.getPlayerExact(args[0]) : Bukkit.getOfflinePlayerIfCached(args[0]);
            target = other == null ? null : other.getUniqueId();
            name = args[0];
        } else if (!sender.hasPermission("nightrecap.use")) {
            text.send(sender, "no-permission");
            return true;
        }
        if (target == null || history.of(target).isEmpty()) {
            text.send(sender, "none");
            return true;
        }
        openList(player, target, name, 0);
        return true;
    }

    // ---------- Utilidades ----------

    private static String itemName(ItemStack stack) {
        ItemMeta meta = stack.getItemMeta();
        if (meta != null && meta.hasDisplayName()) {
            return Text.clean(net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
                    .serialize(meta.displayName()));
        }
        String[] words = stack.getType().name().toLowerCase(Locale.ROOT).split("_");
        StringBuilder out = new StringBuilder();
        for (String w : words) {
            out.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1)).append(' ');
        }
        return out.toString().trim();
    }

    /** La vida del juego va en medios corazones: 20 = 10 corazones. */
    private static String hearts(double damage) {
        return String.format(Locale.US, "%.1f", damage / 2.0);
    }

    private static int percent(double part, double total) {
        return total <= 0 ? 0 : (int) Math.round(part * 100.0 / total);
    }

    private String bar(double part, double total) {
        int filled = Math.max(0, Math.min(20, percent(part, total) / 5));
        String symbol = getConfig().getString("bar.symbol", "|");
        return getConfig().getString("bar.full-color", "&c") + symbol.repeat(filled)
                + getConfig().getString("bar.empty-color", "&8") + symbol.repeat(20 - filled);
    }

    private String word(String key) {
        String value = getConfig().getString("words." + key);
        return value == null ? key : value;
    }

    private String causeName(EntityDamageEvent.DamageCause cause) {
        String value = getConfig().getString("causes." + cause.name());
        return value == null ? word("damage") : value;
    }

    private static Material causeIcon(EntityDamageEvent.DamageCause cause) {
        return switch (cause) {
            case FALL -> Material.FEATHER;
            case FIRE, FIRE_TICK, CAMPFIRE -> Material.FLINT_AND_STEEL;
            case LAVA -> Material.LAVA_BUCKET;
            case DROWNING -> Material.WATER_BUCKET;
            case BLOCK_EXPLOSION, ENTITY_EXPLOSION -> Material.TNT;
            case MAGIC, POISON -> Material.POTION;
            default -> Material.BARRIER;
        };
    }
}
