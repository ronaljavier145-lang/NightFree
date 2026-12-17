package net.nightfox.nightrecap;

import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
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

    private static final class Source {
        UUID attacker;
        String name;
        String weapon;
        Material icon;
        double damage;
        int hits;
    }

    private record Recap(String victim, List<Source> sources, double total, String killer, String weapon,
                         double killerHealth, double distance) {
    }

    private static final class Menu implements InventoryHolder {
        private Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final Map<UUID, Deque<Hit>> hits = new HashMap<>();
    private final Map<UUID, Recap> recaps = new HashMap<>();
    private Text text;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        text = new Text(this);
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
                projectile = shot.getType() == org.bukkit.entity.EntityType.TRIDENT ? "Tridente" : "Proyectil";
                damager = shooter;
            } else if (damager instanceof TNTPrimed tnt && tnt.getSource() != null) {
                projectile = "TNT";
                damager = tnt.getSource();
            }
            if (damager instanceof Player player && !player.equals(victim)) {
                attacker = player.getUniqueId();
                source = player.getName();
                ItemStack hand = player.getInventory().getItemInMainHand();
                if (hand.getType() == Material.AIR) {
                    weapon = projectile != null ? projectile : "los puños";
                    icon = Material.PLAYER_HEAD;
                } else {
                    weapon = itemName(hand);
                    icon = hand.getType();
                }
            } else if (damager instanceof LivingEntity mob && !(damager instanceof Player)) {
                source = Text.clean(mob.getName());
                weapon = projectile != null ? projectile : "ataque";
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
        if (event.isCancelled() || list == null || list.isEmpty()) {
            return;
        }
        prune(list, System.currentTimeMillis());
        if (list.isEmpty()) {
            return;
        }

        Map<String, Source> grouped = new LinkedHashMap<>();
        double total = 0;
        for (Hit hit : list) {
            String key = hit.attacker() != null ? hit.attacker().toString() : hit.source();
            Source s = grouped.computeIfAbsent(key, k -> new Source());
            s.attacker = hit.attacker();
            s.name = hit.source();
            s.weapon = hit.weapon();
            s.icon = hit.icon();
            s.damage += hit.damage();
            s.hits++;
            total += hit.damage();
        }
        List<Source> sources = new ArrayList<>(grouped.values());
        sources.sort((a, b) -> Double.compare(b.damage, a.damage));

        Player killer = victim.getKiller();
        Hit last = list.peekLast();
        String killerName = killer != null ? killer.getName() : last.source();
        String weapon = last.weapon();
        double health = 0;
        double distance = -1;
        if (killer != null) {
            Source s = grouped.get(killer.getUniqueId().toString());
            if (s != null) {
                weapon = s.weapon;
            }
            health = killer.getHealth();
            if (killer.getWorld().equals(victim.getWorld())) {
                distance = killer.getLocation().distance(victim.getLocation());
            }
        }
        Recap recap = new Recap(victim.getName(), sources, total, killerName, weapon, health, distance);
        recaps.put(victim.getUniqueId(), recap);
        sendSummary(victim, recap, killer != null);
        sendAssists(victim, killer, recap);
    }

    private void sendSummary(Player victim, Recap recap, boolean byPlayer) {
        text.send(victim, byPlayer ? "summary-killer" : "summary-other",
                "killer", recap.killer(), "weapon", recap.weapon(), "health", hearts(recap.killerHealth()));
        recap.sources().stream().limit(3).forEach(s -> {
            String line = text.raw("summary-line", "source", s.name, "damage", hearts(s.damage),
                    "percent", percent(s.damage, recap.total()), "hits", s.hits);
            victim.sendMessage(Text.of(line));
        });
        victim.sendMessage(Text.of(text.raw("summary-button")).clickEvent(ClickEvent.runCommand("/recap")));
    }

    private void sendAssists(Player victim, Player killer, Recap recap) {
        int min = getConfig().getInt("assist-percent", 25);
        if (min <= 0) {
            return;
        }
        for (Source s : recap.sources()) {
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

    // ---------- Menú ----------

    private void open(Player viewer, Recap recap) {
        Menu menu = new Menu();
        menu.inventory = Bukkit.createInventory(menu, 27, Text.of(getConfig().getString("menu-title", "Recap")));

        ItemStack filler = item(Material.BLACK_STAINED_GLASS_PANE, " ", List.of());
        for (int i = 0; i < 27; i++) {
            menu.inventory.setItem(i, filler);
        }

        List<String> info = new ArrayList<>();
        info.add("&7Te remató: &#FF6B6B" + recap.killer());
        info.add("&7Con: &#FFD166" + recap.weapon());
        info.add("&7Daño recibido: &#FF6B6B" + hearts(recap.total()) + " ❤");
        if (recap.distance() >= 0) {
            info.add("&7Distancia: &f" + String.format(Locale.US, "%.1f", recap.distance()) + " bloques");
            info.add("&7Vida del rival: &#FF6B6B" + hearts(recap.killerHealth()) + " ❤");
        }
        menu.inventory.setItem(4, item(Material.SKELETON_SKULL, "&#8A5CF6&lTu muerte", info));

        int slot = 10;
        for (Source s : recap.sources()) {
            if (slot > 16) {
                break;
            }
            List<String> lore = List.of(
                    "&7Arma: &#FFD166" + s.weapon,
                    "&7Daño: &#FF6B6B" + hearts(s.damage) + " ❤",
                    "&7Golpes: &f" + s.hits,
                    "&7Parte del total: &#7CFC9A" + percent(s.damage, recap.total()) + "%",
                    bar(s.damage, recap.total()));
            Material icon = s.attacker != null ? Material.PLAYER_HEAD : s.icon;
            ItemStack stack = item(icon, "&#FFFFFF&l" + s.name, lore);
            if (s.attacker != null && stack.getItemMeta() instanceof SkullMeta skull) {
                skull.setOwningPlayer(Bukkit.getOfflinePlayer(s.attacker));
                stack.setItemMeta(skull);
            }
            menu.inventory.setItem(slot++, stack);
        }
        viewer.openInventory(menu.inventory);
    }

    private static ItemStack item(Material material, String name, List<String> lore) {
        ItemStack stack = new ItemStack(material.isItem() ? material : Material.PAPER);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Text.of(name));
        meta.lore(lore.stream().map(Text::of).toList());
        meta.addItemFlags(org.bukkit.inventory.ItemFlag.values());
        stack.setItemMeta(meta);
        return stack;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Menu) {
            event.setCancelled(true);
        }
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
        if (args.length == 1 && !args[0].equalsIgnoreCase(player.getName())) {
            if (!sender.hasPermission("nightrecap.others")) {
                text.send(sender, "no-permission");
                return true;
            }
            Player other = Bukkit.getPlayerExact(args[0]);
            target = other == null ? null : other.getUniqueId();
        } else if (!sender.hasPermission("nightrecap.use")) {
            text.send(sender, "no-permission");
            return true;
        }
        Recap recap = target == null ? null : recaps.get(target);
        if (recap == null) {
            text.send(sender, "none");
            return true;
        }
        open(player, recap);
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

    private static String bar(double part, double total) {
        int filled = Math.max(0, Math.min(20, percent(part, total) / 5));
        return "&#FF6B6B" + "|".repeat(filled) + "&8" + "|".repeat(20 - filled);
    }

    private static String causeName(EntityDamageEvent.DamageCause cause) {
        return switch (cause) {
            case FALL -> "Caída";
            case FIRE, FIRE_TICK, CAMPFIRE -> "Fuego";
            case LAVA -> "Lava";
            case VOID -> "El vacío";
            case DROWNING -> "Ahogo";
            case BLOCK_EXPLOSION, ENTITY_EXPLOSION -> "Explosión";
            case MAGIC -> "Magia";
            case POISON -> "Veneno";
            case WITHER -> "Wither";
            case STARVATION -> "Hambre";
            case SUFFOCATION -> "Asfixia";
            case LIGHTNING -> "Rayo";
            case FREEZE -> "Congelación";
            case THORNS -> "Espinas";
            default -> "Daño";
        };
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
