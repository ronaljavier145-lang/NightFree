package net.nightfox.nightcalendar;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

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
