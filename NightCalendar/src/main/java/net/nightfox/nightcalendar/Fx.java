package net.nightfox.nightcalendar;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Locale;

final class Fx {

    private final JavaPlugin plugin;

    Fx(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    private String[] sound(String path) {
        String value = plugin.getConfig().getString(path);
        return value == null || value.isBlank() ? null : value.trim().split("\\s+");
    }

    private static float number(String[] parts, int index) {
        try {
            return parts.length > index ? Float.parseFloat(parts[index]) : 1f;
        } catch (NumberFormatException e) {
            return 1f;
        }
    }

    void play(Player player, String path) {
        String[] s = sound(path);
        if (s != null) {
            player.playSound(player.getLocation(), s[0], number(s, 1), number(s, 2));
        }
    }

    void play(Location at, String path) {
        String[] s = sound(path);
        if (s != null) {
            at.getWorld().playSound(at, s[0], number(s, 1), number(s, 2));
        }
    }

    Particle particle(String path) {
        String value = plugin.getConfig().getString(path);
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            Particle particle = Particle.valueOf(value.trim().toUpperCase(Locale.ROOT));
            if (particle.getDataType() == Void.class) {
                return particle;
            }
        } catch (IllegalArgumentException ignored) {
        }
        plugin.getLogger().warning(path + ": partícula no válida: " + value);
        return null;
    }

    void spawn(Location at, String path, int count, double spread, double speed) {
        Particle particle = particle(path);
        if (particle != null) {
            at.getWorld().spawnParticle(particle, at, count, spread, spread, spread, speed, null, true);
        }
    }
}
