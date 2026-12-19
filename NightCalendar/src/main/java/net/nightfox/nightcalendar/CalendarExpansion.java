package net.nightfox.nightcalendar;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.LocalDate;
import java.time.YearMonth;

/**
 * Placeholders propios (para TAB, scoreboards, DeluxeMenus...):
 * %nightcalendar_today%   día de hoy (número)
 * %nightcalendar_month%   nombre del mes
 * %nightcalendar_year%    año
 * %nightcalendar_claimed% días que reclamó este mes
 * %nightcalendar_total%   días que tiene el mes
 * %nightcalendar_ready%   true si hoy tiene un premio sin reclamar, si no false
 * %nightcalendar_streak%  días seguidos reclamados
 * %nightcalendar_best%    su racha más larga
 * %nightcalendar_days%    días reclamados en total (toda su vida)
 * %nightcalendar_left%    días que le faltan por reclamar este mes (de hoy hasta el final)
 */
final class CalendarExpansion extends PlaceholderExpansion {

    private final JavaPlugin plugin;
    private final Today today;
    private final Claims claims;

    CalendarExpansion(JavaPlugin plugin, Today today, Claims claims) {
        this.plugin = plugin;
        this.today = today;
        this.claims = claims;
    }

    @Override
    public String getIdentifier() {
        return "nightcalendar";
    }

    @Override
    public String getAuthor() {
        return "NightFox";
    }

    @Override
    public String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        LocalDate now = today.date();
        YearMonth month = YearMonth.from(now);
        switch (params.toLowerCase()) {
            case "today":
                return String.valueOf(now.getDayOfMonth());
            case "month":
                return Rewards.monthName(plugin, month.getMonth());
            case "year":
                return String.valueOf(month.getYear());
            case "total":
                return String.valueOf(month.lengthOfMonth());
            case "left":
                return String.valueOf(month.lengthOfMonth() - now.getDayOfMonth() + 1);
            default:
                break;
        }
        if (player == null) {
            return "";
        }
        switch (params.toLowerCase()) {
            case "claimed":
                return String.valueOf(claims.count(player.getUniqueId(), month));
            case "best":
                return String.valueOf(claims.best(player.getUniqueId(), now));
            case "days":
                return String.valueOf(claims.total(player.getUniqueId()));
            case "streak":
                return String.valueOf(claims.streak(player.getUniqueId(), now));
            case "ready":
                return String.valueOf(!claims.isClaimed(player.getUniqueId(), month, now.getDayOfMonth()));
            default:
                return null;
        }
    }
}
