package net.nightfox.nightcalendar;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Guarda en data.yml qué días reclamó cada jugador. Se escribe al momento (no se pueden duplicar premios). */
final class Claims {

    private final JavaPlugin plugin;
    private final File file;
    private YamlConfiguration data;

    Claims(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "data.yml");
        load();
    }

    void load() {
        data = YamlConfiguration.loadConfiguration(file);
    }

    private static String path(UUID id, YearMonth month) {
        return "players." + id + "." + month;
    }

    private List<Integer> days(UUID id, YearMonth month) {
        return data.getIntegerList(path(id, month) + ".days");
    }

    boolean isClaimed(UUID id, YearMonth month, int day) {
        return days(id, month).contains(day);
    }

    int count(UUID id, YearMonth month) {
        return days(id, month).size();
    }

    void claim(UUID id, YearMonth month, int day) {
        List<Integer> list = new ArrayList<>(days(id, month));
        if (!list.contains(day)) {
            list.add(day);
        }
        data.set(path(id, month) + ".days", list);
        save();
    }

    /**
     * Días seguidos reclamados que terminan hoy (o ayer, si hoy todavía no se reclamó).
     * Cruza de un mes a otro.
     */
    int streak(UUID id, java.time.LocalDate today) {
        java.time.LocalDate day = today;
        if (!isClaimed(id, YearMonth.from(day), day.getDayOfMonth())) {
            day = day.minusDays(1);
        }
        int count = 0;
        while (count < 400 && isClaimed(id, YearMonth.from(day), day.getDayOfMonth())) {
            count++;
            day = day.minusDays(1);
        }
        return count;
    }

    /** Guarda la racha más larga que ha tenido el jugador. */
    void recordBest(UUID id, int streak) {
        if (streak > stored(id)) {
            data.set("players." + id + ".best", streak);
            save();
        }
    }

    /** La mejor racha: la guardada o la que lleva ahora, la que sea mayor. */
    int best(UUID id, java.time.LocalDate today) {
        return Math.max(stored(id), streak(id, today));
    }

    private int stored(UUID id) {
        return data.getInt("players." + id + ".best", 0);
    }

    /** Todos los días que reclamó en su vida (todos los meses). */
    int total(UUID id) {
        org.bukkit.configuration.ConfigurationSection player = data.getConfigurationSection("players." + id);
        int sum = 0;
        if (player != null) {
            for (String key : player.getKeys(false)) {
                sum += player.getIntegerList(key + ".days").size();
            }
        }
        return sum;
    }

    /** Los mejores jugadores: por racha más larga (byStreak) o por días reclamados en total. */
    List<java.util.Map.Entry<UUID, Integer>> top(boolean byStreak, int limit, java.time.LocalDate today) {
        List<java.util.Map.Entry<UUID, Integer>> list = new ArrayList<>();
        org.bukkit.configuration.ConfigurationSection players = data.getConfigurationSection("players");
        if (players != null) {
            for (String key : players.getKeys(false)) {
                try {
                    UUID id = UUID.fromString(key);
                    int value = byStreak ? best(id, today) : total(id);
                    if (value > 0) {
                        list.add(java.util.Map.entry(id, value));
                    }
                } catch (IllegalArgumentException ignored) {
                    // clave que no es un jugador
                }
            }
        }
        list.sort((x, y) -> y.getValue() - x.getValue());
        return list.size() > limit ? list.subList(0, limit) : list;
    }

    boolean isBonusClaimed(UUID id, YearMonth month) {
        return data.getBoolean(path(id, month) + ".bonus", false);
    }

    void claimBonus(UUID id, YearMonth month) {
        data.set(path(id, month) + ".bonus", true);
        save();
    }

    void reset(UUID id) {
        data.set("players." + id, null);
        save();
    }

    private void save() {
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("No se pudo guardar data.yml: " + e.getMessage());
        }
    }
}
