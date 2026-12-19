package net.nightfox.nightcalendar;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * PlaceholderAPI es opcional: si el servidor lo tiene, los %placeholders% se cambian por su valor;
 * si no, el texto queda igual. Las clases de PlaceholderAPI solo se cargan si está instalado.
 */
final class Papi {

    private Papi() {
    }

    static boolean available() {
        return Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI");
    }

    static String parse(Player player, String text) {
        if (player == null || text == null || text.indexOf('%') < 0 || !available()) {
            return text;
        }
        return Hook.parse(player, text);
    }

    private static Object expansion;

    /** Registra los %nightcalendar_...% si PlaceholderAPI está instalado. */
    static void register(org.bukkit.plugin.java.JavaPlugin plugin, Today today, Claims claims) {
        if (available()) {
            expansion = Hook.register(plugin, today, claims);
        }
    }

    static void unregister() {
        if (expansion != null) {
            Hook.unregister(expansion);
            expansion = null;
        }
    }

    /** Separada para que Java no cargue PlaceholderAPI hasta que haga falta. */
    private static final class Hook {
        static Object register(org.bukkit.plugin.java.JavaPlugin plugin, Today today, Claims claims) {
            CalendarExpansion created = new CalendarExpansion(plugin, today, claims);
            created.register();
            return created;
        }

        static void unregister(Object created) {
            ((CalendarExpansion) created).unregister();
        }

        static String parse(Player player, String text) {
            return me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(player, text);
        }
    }
}
