package net.nightfox.nightmeteor;

import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public final class NightMeteorPlugin extends JavaPlugin implements Listener {

    private enum State { IDLE, INCOMING, FALLING, LANDED }

    private Text text;
    private Fx fx;
    private Schedule schedule;
    private ItemMenu menu;
    private final List<ItemStack> loot = new ArrayList<>();

    private State state = State.IDLE;
    private Location spot;
    private BlockDisplay core;
    private Interaction hitbox;
    private BossBar bar;
    private BukkitTask task;
    private int health;
    private int maxHealth;
    private int ticks;
    private final Map<UUID, Integer> hits = new HashMap<>();
    private final Map<UUID, Long> cooldown = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        text = new Text(this);
        fx = new Fx(this);
        schedule = new Schedule(this);
        menu = new ItemMenu(this);
        loadLoot();
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(menu, this);
        Bukkit.getScheduler().runTaskTimer(this, this::second, 20L, 20L);
    }

    @Override
    public void onDisable() {
        menu.closeAll();
        clear();
    }

    // ---------- Premios ----------

    private File lootFile() {
        return new File(getDataFolder(), "loot.yml");
    }

    private void loadLoot() {
        loot.clear();
        if (!lootFile().exists()) {
            saveLoot(List.of(new ItemStack(Material.DIAMOND, 2), new ItemStack(Material.EMERALD, 4),
                    new ItemStack(Material.GOLDEN_APPLE, 1), new ItemStack(Material.EXPERIENCE_BOTTLE, 8)));
            return;
        }
        for (Object o : YamlConfiguration.loadConfiguration(lootFile()).getList("items", List.of())) {
            if (o instanceof ItemStack stack && !stack.getType().isAir()) {
                loot.add(stack);
            }
        }
    }

    private void saveLoot(List<ItemStack> items) {
        List<ItemStack> copy = new ArrayList<>(items);
        loot.clear();
        loot.addAll(copy);
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("items", copy);
        try {
            yaml.save(lootFile());
        } catch (IOException e) {
            getLogger().severe("No se pudo guardar loot.yml: " + e.getMessage());
        }
    }

    private void give(Player player, int picks) {
        for (int i = 0; i < picks && !loot.isEmpty(); i++) {
            ItemStack stack = loot.get(ThreadLocalRandom.current().nextInt(loot.size())).clone();
            player.getInventory().addItem(stack).values()
                    .forEach(rest -> player.getWorld().dropItemNaturally(player.getLocation(), rest));
        }
    }

    // ---------- Evento ----------

    private void second() {
        if (state == State.IDLE && schedule.due()
                && Bukkit.getOnlinePlayers().size() >= getConfig().getInt("min-players")) {
            start(randomSpot(), getConfig().getInt("warning-seconds"));
        }
    }

    private Location randomSpot() {
        String name = getConfig().getString("area.world", "");
        World world = name == null || name.isEmpty() ? null : Bukkit.getWorld(name);
        int x;
        int z;
        if (world == null) {
            world = Bukkit.getWorlds().get(0);
            x = world.getSpawnLocation().getBlockX();
            z = world.getSpawnLocation().getBlockZ();
        } else {
            x = getConfig().getInt("area.x");
            z = getConfig().getInt("area.z");
        }
        int radius = Math.max(1, getConfig().getInt("area.radius"));
        ThreadLocalRandom random = ThreadLocalRandom.current();
        return new Location(world, x + random.nextInt(-radius, radius + 1) + 0.5, 0,
                z + random.nextInt(-radius, radius + 1) + 0.5);
    }

    private void start(Location target, int warning) {
        state = State.INCOMING;
        schedule.reset();
        spot = target;
        World world = spot.getWorld();
        int cx = spot.getBlockX() >> 4;
        int cz = spot.getBlockZ() >> 4;
        world.getChunkAtAsync(cx, cz).thenAccept(chunk -> {
            if (state != State.INCOMING || spot != target) {
                return;
            }
            world.addPluginChunkTicket(cx, cz, this);
            spot.setY(world.getHighestBlockYAt(spot.getBlockX(), spot.getBlockZ(), HeightMap.MOTION_BLOCKING_NO_LEAVES) + 1);
            text.broadcast("incoming", "x", spot.getBlockX(), "z", spot.getBlockZ(), "seconds", warning);
            Bukkit.getOnlinePlayers().forEach(p -> fx.play(p, "sounds.incoming"));
            ticks = 0;
            task = Bukkit.getScheduler().runTaskTimer(this, () -> {
                ticks++;
                if (ticks % 10 == 0) {
                    fx.spawn(spot.clone().add(0, 0.2, 0), "particles.warning", 25, 1.2, 0.01);
                }
                if (ticks >= warning * 20) {
                    task.cancel();
                    fall();
                }
            }, 1L, 1L);
        });
    }

    private Material block(String path, Material fallback) {
        Material material = Material.matchMaterial(getConfig().getString(path, "").toUpperCase(Locale.ROOT));
        return material != null && material.isBlock() ? material : fallback;
    }

    private void fall() {
        state = State.FALLING;
        double height = Math.max(5, getConfig().getDouble("fall.height"));
        double speed = Math.max(0.1, getConfig().getDouble("fall.speed"));
        float size = (float) Math.max(0.5, getConfig().getDouble("core-size"));
        core = spot.getWorld().spawn(spot.clone().add(0, height, 0), BlockDisplay.class, d -> {
            d.setBlock(block("fall.block", Material.MAGMA_BLOCK).createBlockData());
            d.setPersistent(false);
            d.setTeleportDuration(2);
            d.setTransformation(new Transformation(new Vector3f(-size / 2, 0f, -size / 2), new Quaternionf(),
                    new Vector3f(size, size, size), new Quaternionf()));
        });
        ticks = 0;
        task = Bukkit.getScheduler().runTaskTimer(this, () -> {
            ticks++;
            Location at = spot.clone();
            at.setY(Math.max(spot.getY(), spot.getY() + height - ticks * speed));
            core.teleport(at);
            fx.spawn(at.clone().add(0, size, 0), "particles.trail", 30, 0.5, 0.02);
            fx.spawn(at.clone().add(0, size + 1, 0), "particles.smoke", 10, 0.6, 0.01);
            if (at.getY() <= spot.getY()) {
                task.cancel();
                land(size);
            }
        }, 1L, 1L);
    }

    private Color glow() {
        try {
            return Color.fromRGB(Integer.parseInt(getConfig().getString("glow-color", "FF8C00").replace("#", ""), 16));
        } catch (IllegalArgumentException e) {
            return Color.ORANGE;
        }
    }

    private static <E extends Enum<E>> E option(Class<E> type, String value, E fallback) {
        try {
            return Enum.valueOf(type, value.toUpperCase(Locale.ROOT));
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private void land(float size) {
        state = State.LANDED;
        World world = spot.getWorld();
        fx.spawn(spot, "particles.impact", 2, 0, 0);
        fx.play(spot, "sounds.impact");
        core.setBlock(block("core-block", Material.CRYING_OBSIDIAN).createBlockData());
        if (getConfig().getBoolean("glow")) {
            core.setGlowing(true);
            core.setGlowColorOverride(glow());
        }
        hitbox = world.spawn(spot, Interaction.class, i -> {
            i.setInteractionWidth(size + 0.3f);
            i.setInteractionHeight(size + 0.3f);
            i.setResponsive(true);
            i.setPersistent(false);
        });
        maxHealth = Math.max(1, getConfig().getInt("core-health"));
        health = maxHealth;
        hits.clear();
        cooldown.clear();
        if (getConfig().getBoolean("bossbar.enabled")) {
            bar = BossBar.bossBar(Text.of(text.raw("bossbar", "health", health, "max", maxHealth)), 1f,
                    option(BossBar.Color.class, getConfig().getString("bossbar.color", ""), BossBar.Color.RED),
                    option(BossBar.Overlay.class, getConfig().getString("bossbar.style", ""), BossBar.Overlay.NOTCHED_10));
        }
        text.broadcast("landed", "x", spot.getBlockX(), "y", spot.getBlockY(), "z", spot.getBlockZ());

        int lifetime = Math.max(10, getConfig().getInt("lifetime-seconds")) * 20;
        double radius = getConfig().getDouble("bossbar.radius");
        ticks = 0;
        task = Bukkit.getScheduler().runTaskTimer(this, () -> {
            ticks += 10;
            fx.spawn(spot.clone().add(0, size, 0), "particles.idle", 4, 0.4, 0);
            if (bar != null) {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (p.getWorld().equals(world) && p.getLocation().distanceSquared(spot) < radius * radius) {
                        p.showBossBar(bar);
                    } else {
                        p.hideBossBar(bar);
                    }
                }
            }
            if (ticks >= lifetime) {
                text.broadcast("expired");
                clear();
            }
        }, 10L, 10L);
    }

    @EventHandler
    public void onAttack(PrePlayerAttackEntityEvent event) {
        if (hitbox == null || !event.getAttacked().getUniqueId().equals(hitbox.getUniqueId())) {
            return;
        }
        event.setCancelled(true);
        Player player = event.getPlayer();
        if (state != State.LANDED || player.getGameMode() == GameMode.SPECTATOR
                || !player.hasPermission("nightmeteor.use")) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - cooldown.getOrDefault(player.getUniqueId(), 0L) < getConfig().getInt("hit-cooldown-ms")) {
            return;
        }
        cooldown.put(player.getUniqueId(), now);
        hits.merge(player.getUniqueId(), 1, Integer::sum);
        health--;
        fx.play(spot, "sounds.hit");
        fx.spawn(spot.clone().add(0, 1, 0), "particles.hit", 15, 0.6, 0.2);
        if (health <= 0) {
            broken();
            return;
        }
        if (bar != null) {
            bar.name(Text.of(text.raw("bossbar", "health", health, "max", maxHealth)));
            bar.progress((float) health / maxHealth);
        }
    }

    private void broken() {
        UUID best = null;
        for (Map.Entry<UUID, Integer> e : hits.entrySet()) {
            if (best == null || e.getValue() > hits.get(best)) {
                best = e.getKey();
            }
        }
        int minHits = getConfig().getInt("min-hits");
        int picks = Math.max(0, getConfig().getInt("loot-picks"));
        for (Map.Entry<UUID, Integer> e : hits.entrySet()) {
            Player p = Bukkit.getPlayer(e.getKey());
            boolean top = e.getKey().equals(best);
            if (p == null || (!top && e.getValue() < minHits)) {
                continue;
            }
            give(p, picks * (top ? 1 + Math.max(0, getConfig().getInt("top-bonus-rolls")) : 1));
            text.send(p, "reward");
        }
        Player winner = best == null ? null : Bukkit.getPlayer(best);
        if (winner != null) {
            text.broadcast("broken", "player", winner.getName(), "hits", hits.get(best));
            for (String command : getConfig().getStringList("top-commands")) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), Text.fill(command, "player", winner.getName()));
            }
        }
        fx.spawn(spot.clone().add(0, 1, 0), "particles.broken", 120, 1, 0.5);
        fx.play(spot, "sounds.broken");
        clear();
    }

    private void clear() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        if (core != null) {
            core.remove();
            core = null;
        }
        if (hitbox != null) {
            hitbox.remove();
            hitbox = null;
        }
        if (bar != null) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.hideBossBar(bar);
            }
            bar = null;
        }
        if (spot != null) {
            spot.getWorld().removePluginChunkTicket(spot.getBlockX() >> 4, spot.getBlockZ() >> 4, this);
            spot = null;
        }
        state = State.IDLE;
    }

    // ---------- Comandos ----------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "where" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("where")) {
            if (spot != null) {
                text.send(sender, "where", "x", spot.getBlockX(), "y", spot.getBlockY(), "z", spot.getBlockZ());
            } else {
                String next = schedule.next();
                text.send(sender, next == null ? "none" : "next", "time", next);
            }
            return true;
        }
        if (!sender.hasPermission("nightmeteor.admin")) {
            text.send(sender, "no-permission");
            return true;
        }
        switch (sub) {
            case "start", "aqui" -> {
                if (state != State.IDLE) {
                    text.send(sender, "running");
                } else if (sub.equals("start")) {
                    start(randomSpot(), getConfig().getInt("warning-seconds"));
                } else if (sender instanceof Player p) {
                    Location front = p.getLocation().add(p.getLocation().getDirection().setY(0).normalize().multiply(6));
                    start(front.toCenterLocation(), 3);
                } else {
                    text.send(sender, "player-only");
                }
            }
            case "loot" -> {
                if (sender instanceof Player p) {
                    menu.open(p, getConfig().getString("menus.loot-title"), loot, this::saveLoot);
                } else {
                    text.send(sender, "player-only");
                }
            }
            case "stop" -> {
                clear();
                text.send(sender, "stopped");
            }
            case "reload" -> {
                reloadConfig();
                loadLoot();
                text.send(sender, "reloaded");
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) {
            return List.of();
        }
        List<String> options = sender.hasPermission("nightmeteor.admin")
                ? List.of("start", "aqui", "stop", "where", "loot", "reload") : List.of("where");
        return options.stream().filter(o -> o.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
    }
}
