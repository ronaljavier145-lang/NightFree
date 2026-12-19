package net.nightfox.nightcalendar;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.ShadowColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Manda el resource pack gratis del calendario SOLO cuando el jugador abre el menú,
 * y solo si no tiene ya otro pack puesto. Sin el pack el menú funciona igual, con el fondo normal.
 */
final class PackManager implements Listener {

    private record Waiting(Consumer<Boolean> done, BukkitTask timeout) {
    }

    private final JavaPlugin plugin;
    private final Text text;
    private final UUID packId = UUID.nameUUIDFromBytes("nightcalendar-pack".getBytes(StandardCharsets.UTF_8));
    /** Jugadores que tienen NUESTRO pack puesto. */
    private final Set<UUID> loaded = new HashSet<>();
    /** Jugadores que ya tienen OTRO pack del servidor puesto (solo vemos los que manda el servidor). */
    private final Set<UUID> others = new HashSet<>();
    private final Map<UUID, Waiting> waiting = new HashMap<>();

    PackManager(JavaPlugin plugin, Text text) {
        this.plugin = plugin;
        this.text = text;
    }

    private boolean enabled() {
        return plugin.getConfig().getBoolean("resource-pack.enabled", true)
                && !plugin.getConfig().getString("resource-pack.url", "").isBlank();
    }

    /** SHA-1 en texto (40 letras/números) -> bytes. null si está vacío o mal escrito. */
    private byte[] hash() {
        String hex = plugin.getConfig().getString("resource-pack.sha1", "").trim();
        if (hex.length() != 40) {
            return null;
        }
        byte[] out = new byte[20];
        try {
            for (int i = 0; i < 20; i++) {
                out[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
            }
        } catch (NumberFormatException e) {
            plugin.getLogger().warning("resource-pack.sha1 no es válido, se manda sin comprobar.");
            return null;
        }
        return out;
    }

    /** Manda el pack. Se agrega a los que ya tenga el jugador, no los quita. */
    void send(Player player) {
        if (!enabled()) {
            return;
        }
        String prompt = plugin.getConfig().getString("resource-pack.prompt", "");
        player.addResourcePack(packId, plugin.getConfig().getString("resource-pack.url").trim(), hash(),
                prompt.isBlank() ? null : Text.clean(prompt), plugin.getConfig().getBoolean("resource-pack.force", false));
    }

    /**
     * Decide si este jugador verá el fondo propio y avisa con done(true/false).
     * - Ya tiene nuestro pack: true al momento.
     * - Tiene otro pack (y skip-if-has-other está activo): false, no se le manda nada.
     * - No tiene ninguno: se le manda y se espera a que lo cargue (o falle, o pasen los segundos de espera).
     */
    void ensure(Player player, Consumer<Boolean> done) {
        String mode = plugin.getConfig().getString("menu.background", "auto").toLowerCase(Locale.ROOT);
        UUID id = player.getUniqueId();
        if (mode.equals("never")) {
            done.accept(false);
        } else if (mode.equals("always") || loaded.contains(id)) {
            done.accept(true);
        } else if (!enabled()) {
            done.accept(false);
        } else if (plugin.getConfig().getBoolean("resource-pack.skip-if-has-other", true) && others.contains(id)) {
            done.accept(false);
        } else if (!waiting.containsKey(id)) {
            text.send(player, "pack-loading");
            long ticks = Math.max(3, plugin.getConfig().getInt("resource-pack.wait-seconds", 15)) * 20L;
            BukkitTask timeout = Bukkit.getScheduler().runTaskLater(plugin, () -> finish(id, false), ticks);
            waiting.put(id, new Waiting(done, timeout));
            send(player);
        }
    }

    private void finish(UUID id, boolean fancy) {
        Waiting wait = waiting.remove(id);
        if (wait == null) {
            return;
        }
        wait.timeout().cancel();
        Player player = Bukkit.getPlayer(id);
        if (player != null && player.isOnline()) {
            wait.done().accept(fancy);
        }
    }

    /**
     * Título del menú: solo la letra del fondo de ese mes (E001 = enero ... E00C = diciembre; las define
     * assets/nightcalendar/font/menu.json), sin sombra, para que no salga ningún texto encima.
     */
    Component backgroundTitle(int month) {
        return Component.text("\uF808" + (char) (0xE000 + month), NamedTextColor.WHITE)
                .font(Key.key("nightcalendar", "menu"))
                .shadowColor(ShadowColor.none());
    }

    @EventHandler
    public void onStatus(PlayerResourcePackStatusEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        boolean ours = packId.equals(event.getID());
        switch (event.getStatus()) {
            case SUCCESSFULLY_LOADED -> {
                if (ours) {
                    loaded.add(id);
                    finish(id, true);
                } else {
                    others.add(id);
                }
            }
            case ACCEPTED, DOWNLOADED -> { }
            default -> {
                if (ours) {
                    loaded.remove(id);
                    finish(id, false);
                }
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        loaded.remove(id);
        others.remove(id);
        Waiting wait = waiting.remove(id);
        if (wait != null) {
            wait.timeout().cancel();
        }
    }
}
