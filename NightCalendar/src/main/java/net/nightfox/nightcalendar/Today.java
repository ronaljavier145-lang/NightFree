package net.nightfox.nightcalendar;

import org.bukkit.plugin.java.JavaPlugin;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;

/** Qué día es hoy, en la zona horaria de config.yml ("auto" = la del servidor). */
final class Today {

    private final JavaPlugin plugin;

    Today(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    ZoneId zone() {
        String value = plugin.getConfig().getString("timezone", "auto");
        if (value == null || value.isBlank() || value.equalsIgnoreCase("auto")) {
            return ZoneId.systemDefault();
        }
        try {
            return ZoneId.of(value.trim());
        } catch (DateTimeException e) {
            plugin.getLogger().warning("timezone: zona no válida: " + value + " (se usa la del servidor)");
            return ZoneId.systemDefault();
        }
    }

    LocalDate date() {
        return LocalDate.now(zone());
    }
}
