package net.nightfox.nightmeteor;

import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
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

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public final class NightMeteorPlugin extends JavaPlugin implements Listener {

    private enum State { IDLE, INCOMING, FALLING, LANDED }

    private Text text;
    private State state = State.IDLE;
    private Location spot;
    private BlockDisplay core;
    private Interaction hitbox;
    private BossBar bar;
    private BukkitTask task;
    private int health;
    private int maxHealth;
    private int ticks;
    private int sinceLast;
    private final Map<UUID, Integer> hits = new HashMap<>();
    private final Map<UUID, Long> cooldown = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        text = new Text(this);
        getServer().getPluginManager().registerEvents(this, this);
        Bukkit.getScheduler().runTaskTimer(this, this::schedule, 20L, 20L);
    }

    @Override
    public void onDisable() {
        clear();
    }

    private void schedule() {
        int every = getConfig().getInt("every-minutes", 30) * 60;
        if (every <= 0 || state != State.IDLE) {
            return;
        }
        if (++sinceLast >= every && Bukkit.getOnlinePlayers().size() >= getConfig().getInt("min-players", 2)) {
            start(randomSpot(), getConfig().getInt("warning-seconds", 20));
        }
    }

    private Location randomSpot() {
        String name = getConfig().getString("area.world", "");
        World world = name.isEmpty() ? null : Bukkit.getWorld(name);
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
        int radius = Math.max(1, getConfig().getInt("area.radius", 150));
        ThreadLocalRandom random = ThreadLocalRandom.current();
        return new Location(world, x + random.nextInt(-radius, radius + 1) + 0.5, 0,
                z + random.nextInt(-radius, radius + 1) + 0.5);
    }

    private void start(Location target, int warning) {
        state = State.INCOMING;
        sinceLast = 0;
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
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.5f, 0.6f);
            }
            ticks = 0;
            task = Bukkit.getScheduler().runTaskTimer(this, () -> incoming(warning * 20), 1L, 1L);
        });
    }

    private void incoming(int wait) {
        ticks++;
        if (ticks % 10 == 0) {
            spot.getWorld().spawnParticle(Particle.FLAME, spot.clone().add(0, 0.2, 0), 25, 1.5, 0.1, 1.5, 0.01);
        }
        if (ticks >= wait) {
            task.cancel();
            fall();
        }
    }

    private void fall() {
        state = State.FALLING;
        Location top = spot.clone().add(0, 50, 0);
        core = spot.getWorld().spawn(top, BlockDisplay.class, d -> {
            d.setBlock(Material.MAGMA_BLOCK.createBlockData());
            d.setPersistent(false);
            d.setTeleportDuration(2);
            d.setTransformation(new Transformation(new Vector3f(-0.8f, 0f, -0.8f), new Quaternionf(),
                    new Vector3f(1.6f, 1.6f, 1.6f), new Quaternionf()));
        });
        ticks = 0;
        task = Bukkit.getScheduler().runTaskTimer(this, () -> {
            ticks++;
            double y = Math.max(spot.getY(), spot.getY() + 50 - ticks * 1.25);
            Location at = spot.clone();
            at.setY(y);
            core.teleport(at);
            at.getWorld().spawnParticle(Particle.FLAME, at.clone().add(0, 1.5, 0), 30, 0.5, 0.8, 0.5, 0.02, null, true);
            at.getWorld().spawnParticle(Particle.LARGE_SMOKE, at.clone().add(0, 2.5, 0), 10, 0.5, 1, 0.5, 0.01, null, true);
            if (y <= spot.getY()) {
                task.cancel();
                land();
            }
        }, 1L, 1L);
    }

    private void land() {
        state = State.LANDED;
        World world = spot.getWorld();
        world.spawnParticle(Particle.EXPLOSION_EMITTER, spot, 2);
        world.playSound(spot, Sound.ENTITY_GENERIC_EXPLODE, 4f, 0.6f);
        core.setBlock(Material.CRYING_OBSIDIAN.createBlockData());
        core.setGlowing(true);
        core.setGlowColorOverride(Color.ORANGE);
        hitbox = world.spawn(spot, Interaction.class, i -> {
            i.setInteractionWidth(1.9f);
            i.setInteractionHeight(1.9f);
            i.setResponsive(true);
            i.setPersistent(false);
        });
        maxHealth = Math.max(1, getConfig().getInt("core-health", 60));
        health = maxHealth;
        hits.clear();
        cooldown.clear();
        bar = BossBar.bossBar(Text.of(text.raw("bossbar", "health", health, "max", maxHealth)), 1f,
                BossBar.Color.RED, BossBar.Overlay.NOTCHED_10);
        text.broadcast("landed", "x", spot.getBlockX(), "y", spot.getBlockY(), "z", spot.getBlockZ());

        int lifetime = Math.max(10, getConfig().getInt("lifetime-seconds", 240)) * 20;
        ticks = 0;
        task = Bukkit.getScheduler().runTaskTimer(this, () -> {
            ticks += 10;
            world.spawnParticle(Particle.LAVA, spot.clone().add(0, 1.2, 0), 4, 0.5, 0.3, 0.5);
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getWorld().equals(world) && p.getLocation().distanceSquared(spot) < 40 * 40) {
                    p.showBossBar(bar);
                } else {
                    p.hideBossBar(bar);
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
        if (state != State.LANDED || player.getGameMode() == org.bukkit.GameMode.SPECTATOR
                || !player.hasPermission("nightmeteor.use")) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - cooldown.getOrDefault(player.getUniqueId(), 0L) < 400) {
            return;
        }
        cooldown.put(player.getUniqueId(), now);
        hits.merge(player.getUniqueId(), 1, Integer::sum);
        health--;
        World world = spot.getWorld();
        world.playSound(spot, Sound.BLOCK_ANCIENT_DEBRIS_BREAK, 1f, 0.7f + (float) Math.random() * 0.4f);
        world.spawnParticle(Particle.CRIT, spot.clone().add(0, 1, 0), 15, 0.6, 0.6, 0.6, 0.2);
        if (health <= 0) {
            broken();
            return;
        }
        bar.name(Text.of(text.raw("bossbar", "health", health, "max", maxHealth)));
        bar.progress((float) health / maxHealth);
    }

    private void broken() {
        UUID best = null;
        for (Map.Entry<UUID, Integer> e : hits.entrySet()) {
            if (best == null || e.getValue() > hits.get(best)) {
                best = e.getKey();
            }
        }
        int minHits = getConfig().getInt("min-hits", 3);
        for (Map.Entry<UUID, Integer> e : hits.entrySet()) {
            Player p = Bukkit.getPlayer(e.getKey());
            boolean top = e.getKey().equals(best);
            if (p == null || (!top && e.getValue() < minHits)) {
                continue;
            }
            int rolls = 1 + (top ? getConfig().getInt("top-bonus-rolls", 1) : 0);
            for (int i = 0; i < rolls; i++) {
                give(p);
            }
            text.send(p, "reward");
        }
        Player winner = best == null ? null : Bukkit.getPlayer(best);
        if (winner != null) {
            text.broadcast("broken", "player", winner.getName(), "hits", hits.get(best));
            for (String command : getConfig().getStringList("top-commands")) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), Text.fill(command, "player", winner.getName()));
            }
        }
        World world = spot.getWorld();
        world.spawnParticle(Particle.TOTEM_OF_UNDYING, spot.clone().add(0, 1, 0), 120, 1, 1, 1, 0.5);
        world.playSound(spot, Sound.UI_TOAST_CHALLENGE_COMPLETE, 2f, 1f);
        clear();
    }

    private void give(Player player) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (String line : getConfig().getStringList("loot")) {
            try {
                String[] p = line.split(":");
                Material material = Material.matchMaterial(p[0].toUpperCase(Locale.ROOT));
                int min = Integer.parseInt(p[1]);
                int max = Math.max(min, Integer.parseInt(p[2]));
                if (material == null || !material.isItem()) {
                    getLogger().warning("loot: item no válido: " + line);
                    continue;
                }
                if (random.nextDouble(100) >= Double.parseDouble(p[3])) {
                    continue;
                }
                ItemStack stack = new ItemStack(material, Math.max(1, random.nextInt(min, max + 1)));
                // Al inventario directo; si está lleno, cae a sus pies.
                player.getInventory().addItem(stack).values()
                        .forEach(rest -> player.getWorld().dropItemNaturally(player.getLocation(), rest));
            } catch (RuntimeException e) {
                getLogger().warning("loot: línea mal escrita: " + line);
            }
        }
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

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "where" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("where")) {
            if (spot == null) {
                text.send(sender, "none");
            } else {
                text.send(sender, "where", "x", spot.getBlockX(), "y", spot.getBlockY(), "z", spot.getBlockZ());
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
                    start(randomSpot(), getConfig().getInt("warning-seconds", 20));
                } else if (sender instanceof Player p) {
                    // Cae unos bloques delante, con poco aviso: pensado para probarlo.
                    Location front = p.getLocation().add(p.getLocation().getDirection().setY(0).normalize().multiply(6));
                    start(front.toCenterLocation(), 3);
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
                ? List.of("start", "aqui", "stop", "where", "reload") : List.of("where");
        return options.stream().filter(o -> o.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
    }
}
