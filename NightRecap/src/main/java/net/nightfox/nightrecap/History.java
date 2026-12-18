package net.nightfox.nightrecap;

import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Todas las muertes de cada jugador, guardadas en data/&lt;uuid&gt;.yml (la más nueva primero). */
final class History {

    static final class Source {
        UUID attacker;
        String name;
        String weapon;
        Material icon;
        double damage;
        int hits;
    }

    record Death(long time, List<Source> sources, double total, String killer, UUID killerId, String weapon,
                 double killerHealth, double distance, String world, int x, int y, int z) {
    }

    private final JavaPlugin plugin;
    private final Map<UUID, List<Death>> cache = new HashMap<>();

    History(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    private File file(UUID player) {
        return new File(plugin.getDataFolder(), "data/" + player + ".yml");
    }

    List<Death> of(UUID player) {
        return cache.computeIfAbsent(player, this::load);
    }

    void forget(UUID player) {
        cache.remove(player);
    }

    void add(UUID player, Death death) {
        List<Death> deaths = of(player);
        deaths.add(0, death);
        int max = Math.max(1, plugin.getConfig().getInt("max-deaths", 500));
        while (deaths.size() > max) {
            deaths.remove(deaths.size() - 1);
        }
        save(player, deaths);
    }

    private void save(UUID player, List<Death> deaths) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Death d : deaths) {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("time", d.time());
            map.put("total", d.total());
            map.put("killer", d.killer());
            if (d.killerId() != null) {
                map.put("killer-id", d.killerId().toString());
            }
            map.put("weapon", d.weapon());
            map.put("health", d.killerHealth());
            map.put("distance", d.distance());
            map.put("world", d.world());
            map.put("x", d.x());
            map.put("y", d.y());
            map.put("z", d.z());
            List<Map<String, Object>> sources = new ArrayList<>();
            for (Source s : d.sources()) {
                Map<String, Object> m = new LinkedHashMap<>();
                if (s.attacker != null) {
                    m.put("id", s.attacker.toString());
                }
                m.put("name", s.name);
                m.put("weapon", s.weapon);
                m.put("icon", s.icon.name());
                m.put("damage", s.damage);
                m.put("hits", s.hits);
                sources.add(m);
            }
            map.put("sources", sources);
            out.add(map);
        }
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("deaths", out);
        try {
            yaml.save(file(player));
        } catch (IOException e) {
            plugin.getLogger().severe("No se pudo guardar el historial: " + e.getMessage());
        }
    }

    private List<Death> load(UUID player) {
        List<Death> deaths = new ArrayList<>();
        File file = file(player);
        if (!file.exists()) {
            return deaths;
        }
        for (Map<?, ?> map : YamlConfiguration.loadConfiguration(file).getMapList("deaths")) {
            try {
                List<Source> sources = new ArrayList<>();
                for (Object o : (List<?>) map.get("sources")) {
                    Map<?, ?> m = (Map<?, ?>) o;
                    Source s = new Source();
                    s.attacker = m.get("id") == null ? null : UUID.fromString((String) m.get("id"));
                    s.name = String.valueOf(m.get("name"));
                    s.weapon = String.valueOf(m.get("weapon"));
                    Material icon = Material.matchMaterial(String.valueOf(m.get("icon")));
                    s.icon = icon == null ? Material.BARRIER : icon;
                    s.damage = ((Number) m.get("damage")).doubleValue();
                    s.hits = ((Number) m.get("hits")).intValue();
                    sources.add(s);
                }
                Object killerId = map.get("killer-id");
                deaths.add(new Death(((Number) map.get("time")).longValue(), sources,
                        ((Number) map.get("total")).doubleValue(), String.valueOf(map.get("killer")),
                        killerId == null ? null : UUID.fromString((String) killerId),
                        String.valueOf(map.get("weapon")), ((Number) map.get("health")).doubleValue(),
                        ((Number) map.get("distance")).doubleValue(), String.valueOf(map.get("world")),
                        ((Number) map.get("x")).intValue(), ((Number) map.get("y")).intValue(),
                        ((Number) map.get("z")).intValue()));
            } catch (RuntimeException e) {
                plugin.getLogger().warning("Muerte ilegible en " + file.getName());
            }
        }
        return deaths;
    }
}
