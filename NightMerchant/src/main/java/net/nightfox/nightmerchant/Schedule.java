package net.nightfox.nightmerchant;

import org.bukkit.plugin.java.JavaPlugin;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;

/** Horario: cada X minutos y/o a horas fijas, en los días que se elijan. */
final class Schedule {

    private static final List<String> SPANISH = List.of(
            "lunes", "martes", "miercoles", "jueves", "viernes", "sabado", "domingo");

    private final JavaPlugin plugin;
    private int seconds;
    private String lastMinute = "";

    Schedule(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    private LocalDateTime now() {
        String zone = plugin.getConfig().getString("schedule.timezone");
        if (zone != null && !zone.isBlank()) {
            try {
                return LocalDateTime.now(ZoneId.of(zone));
            } catch (RuntimeException e) {
                plugin.getLogger().warning("schedule.timezone no válida: " + zone);
            }
        }
        return LocalDateTime.now();
    }

    private boolean dayAllowed(DayOfWeek day) {
        List<String> days = plugin.getConfig().getStringList("schedule.days");
        if (days.isEmpty()) {
            return true;
        }
        for (String d : days) {
            String name = d.trim().toLowerCase(Locale.ROOT).replace('é', 'e').replace('á', 'a');
            if (name.equalsIgnoreCase(day.name()) || name.equals(SPANISH.get(day.getValue() - 1))) {
                return true;
            }
        }
        return false;
    }

    private List<LocalTime> times() {
        return plugin.getConfig().getStringList("schedule.times").stream().map(t -> {
            try {
                return LocalTime.parse(t.trim(), DateTimeFormatter.ofPattern("H:mm"));
            } catch (RuntimeException e) {
                return null;
            }
        }).filter(java.util.Objects::nonNull).toList();
    }

    /** Se llama una vez por segundo mientras no hay evento. true = toca empezar. */
    boolean due() {
        LocalDateTime now = now();
        if (!plugin.getConfig().getBoolean("schedule.enabled", true)) {
            return false;
        }
        String minute = now.truncatedTo(ChronoUnit.MINUTES).toString();
        boolean fixed = !minute.equals(lastMinute) && dayAllowed(now.getDayOfWeek())
                && times().stream().anyMatch(t -> t.getHour() == now.getHour() && t.getMinute() == now.getMinute());
        int every = plugin.getConfig().getInt("schedule.every-minutes") * 60;
        boolean interval = every > 0 && ++seconds >= every && dayAllowed(now.getDayOfWeek());
        if (fixed) {
            lastMinute = minute;
        }
        return fixed || interval;
    }

    void reset() {
        seconds = 0;
    }

    /** Texto de cuánto falta, o null si no hay nada programado. */
    String next() {
        if (!plugin.getConfig().getBoolean("schedule.enabled", true)) {
            return null;
        }
        LocalDateTime now = now();
        long best = Long.MAX_VALUE;
        int every = plugin.getConfig().getInt("schedule.every-minutes") * 60;
        if (every > 0 && dayAllowed(now.getDayOfWeek())) {
            best = Math.max(0, every - seconds);
        }
        for (int day = 0; day <= 7; day++) {
            for (LocalTime time : times()) {
                LocalDateTime when = now.toLocalDate().plusDays(day).atTime(time);
                if (when.isAfter(now) && dayAllowed(when.getDayOfWeek())) {
                    best = Math.min(best, ChronoUnit.SECONDS.between(now, when));
                }
            }
        }
        if (best == Long.MAX_VALUE) {
            return null;
        }
        long minutes = (best + 59) / 60;
        return minutes >= 60 ? (minutes / 60) + " h " + (minutes % 60) + " min" : minutes + " min";
    }
}
