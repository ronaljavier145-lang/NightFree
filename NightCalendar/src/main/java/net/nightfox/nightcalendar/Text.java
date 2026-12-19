package net.nightfox.nightcalendar;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.Duration;

/** Mensajes con colores (& y &#RRGGBB) leídos de config.yml. */
final class Text {

    private static final LegacyComponentSerializer COLORS = LegacyComponentSerializer.builder()
            .character('&')
            .hexCharacter('#')
            .hexColors()
            .build();

    private final JavaPlugin plugin;

    Text(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    static Component of(String text) {
        return COLORS.deserialize(text == null ? "" : text)
                .decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    /** Quita los códigos de color de textos escritos por jugadores (nombres de items). */
    static String clean(String text) {
        return text.replace("&", "").replace("§", "");
    }

    /** pairs: clave, valor, clave, valor... */
    static String fill(String text, Object... pairs) {
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            text = text.replace("{" + pairs[i] + "}", String.valueOf(pairs[i + 1]));
        }
        return text;
    }

    String raw(String key, Object... pairs) {
        // Sin valor por defecto: así los mensajes nuevos salen aunque el config.yml sea antiguo.
        String value = plugin.getConfig().getString("messages." + key);
        return value == null ? "" : fill(value, pairs);
    }

    private Component line(String key, Object... pairs) {
        return of(plugin.getConfig().getString("messages.prefix", "") + raw(key, pairs));
    }

    void send(CommandSender to, String key, Object... pairs) {
        if (!raw(key).isEmpty()) {
            to.sendMessage(line(key, pairs));
        }
    }

    /** Mensaje con clic: al tocarlo el jugador ejecuta el comando. hover = texto al pasar el mouse. */
    void sendClickable(CommandSender to, String key, String command, String hoverKey, Object... pairs) {
        if (raw(key).isEmpty()) {
            return;
        }
        Component message = line(key, pairs)
                .clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand(command))
                .hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(of(raw(hoverKey, pairs))));
        to.sendMessage(message);
    }

    void broadcast(String key, Object... pairs) {
        if (!raw(key).isEmpty()) {
            Bukkit.broadcast(line(key, pairs));
        }
    }

    void title(org.bukkit.entity.Player to, String titleKey, String subtitleKey, Object... pairs) {
        to.showTitle(Title.title(of(raw(titleKey, pairs)), of(raw(subtitleKey, pairs)),
                Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(2), Duration.ofMillis(500))));
    }
}

