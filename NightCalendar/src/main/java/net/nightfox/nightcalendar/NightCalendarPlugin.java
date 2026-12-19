package net.nightfox.nightcalendar;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.List;
import java.util.Locale;

public final class NightCalendarPlugin extends JavaPlugin implements Listener {

    private static final String PACK_FILE = "NightCalendar-pack.zip";

    private Today today;
    private Text text;
    private Claims claims;
    private PackManager pack;
    private CalendarMenu menu;
    private RewardStore store;
    private RewardEditor editor;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        // Copia del resource pack para quien quiera alojarlo en su propio servidor web.
        if (!new File(getDataFolder(), PACK_FILE).exists()) {
            saveResource(PACK_FILE, false);
        }
        text = new Text(this);
        today = new Today(this);
        claims = new Claims(this);
        store = new RewardStore(this);
        Rewards rewards = new Rewards(this, store);
        editor = new RewardEditor(this, rewards, store);
        pack = new PackManager(this, text);
        menu = new CalendarMenu(this, text, new Fx(this), today, claims, rewards, pack);
        Papi.register(this, today, claims);
        getServer().getPluginManager().registerEvents(editor, this);
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(pack, this);
        getServer().getPluginManager().registerEvents(menu, this);
    }

    @Override
    public void onDisable() {
        if (menu != null) {
            menu.closeAll();
        }
        if (editor != null) {
            editor.closeAll();
        }
        Papi.unregister();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        long delay = Math.max(1, getConfig().getLong("join-delay-seconds", 4)) * 20L;
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (!player.isOnline() || !player.hasPermission("nightcalendar.use") || !menu.hasReady(player)) {
                return;
            }
            if (getConfig().getBoolean("open-on-join", false)) {
                menu.open(player);
            } else if (getConfig().getBoolean("notify-on-join", true)) {
                text.sendClickable(player, "join-ready", "/calendario reclamar", "join-hover");
            }
        }, delay);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "" -> {
                if (!(sender instanceof Player player)) {
                    text.send(sender, "only-players");
                } else if (!player.hasPermission("nightcalendar.use")) {
                    text.send(sender, "no-permission");
                } else {
                    menu.open(player);
                }
            }
            case "reload" -> {
                if (!admin(sender)) {
                    return true;
                }
                reloadConfig();
                claims.load();
                store.load();
                text.send(sender, "reloaded");
            }
            case "reset" -> {
                if (!admin(sender)) {
                    return true;
                }
                if (args.length < 2) {
                    sender.sendMessage(Text.of("&cUsa: /" + label + " reset <jugador>"));
                    return true;
                }
                OfflinePlayer target = Bukkit.getOfflinePlayerIfCached(args[1]);
                if (target == null) {
                    text.send(sender, "player-not-found", "player", args[1]);
                    return true;
                }
                claims.reset(target.getUniqueId());
                text.send(sender, "reset-done", "player", args[1]);
            }
            case "reclamar", "claim" -> {
                if (!(sender instanceof Player player)) {
                    text.send(sender, "only-players");
                } else if (!player.hasPermission("nightcalendar.use")) {
                    text.send(sender, "no-permission");
                } else {
                    menu.claimToday(player);
                }
            }
            case "top" -> {
                if (!sender.hasPermission("nightcalendar.use")) {
                    text.send(sender, "no-permission");
                    return true;
                }
                boolean byDays = args.length > 1 && (args[1].equalsIgnoreCase("dias") || args[1].equalsIgnoreCase("days"));
                var list = claims.top(!byDays, 10, today.date());
                text.send(sender, byDays ? "top-title-days" : "top-title-streak");
                if (list.isEmpty()) {
                    text.send(sender, "top-empty");
                }
                int position = 1;
                for (var entry : list) {
                    String name = Bukkit.getOfflinePlayer(entry.getKey()).getName();
                    text.send(sender, "top-line", "pos", position++, "player", name == null ? "?" : name,
                            "value", entry.getValue());
                }
            }
            case "editar", "edit" -> {
                if (!admin(sender)) {
                    return true;
                }
                if (sender instanceof Player player) {
                    editor.open(player);
                } else {
                    text.send(sender, "only-players");
                }
            }
            case "pack" -> {
                if (sender instanceof Player player) {
                    pack.send(player);
                    text.send(sender, "pack-sent");
                } else {
                    text.send(sender, "only-players");
                }
            }
            default -> sender.sendMessage(Text.of("&cUsa: /" + label + " [reclamar | top | editar | reload | reset <jugador> | pack]"));
        }
        return true;
    }

    private boolean admin(CommandSender sender) {
        if (sender.hasPermission("nightcalendar.admin")) {
            return true;
        }
        text.send(sender, "no-permission");
        return false;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> options = sender.hasPermission("nightcalendar.admin")
                    ? List.of("reclamar", "top", "editar", "reload", "reset", "pack") : List.of("reclamar", "top", "pack");
            return options.stream().filter(o -> o.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("reset") && sender.hasPermission("nightcalendar.admin")) {
            return Bukkit.getOnlinePlayers().stream().map(Player::getName)
                    .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("top")) {
            return List.of("racha", "dias");
        }
        return List.of();
    }
}
