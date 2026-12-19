package net.nightfox.nightcalendar;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.Month;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Lee los premios de config.yml y se los entrega al jugador. */
final class Rewards {

    private final JavaPlugin plugin;
    private final RewardStore store;

    Rewards(JavaPlugin plugin, RewardStore store) {
        this.plugin = plugin;
        this.store = store;
    }

    private ConfigurationSection config(String path) {
        return plugin.getConfig().getConfigurationSection(path);
    }

    /**
     * Premio de un día. Orden: lo editado en el juego para ese día, el config.yml para ese día,
     * el premio por defecto editado en el juego y por último "default-reward" del config.yml.
     * month null = solo el premio por defecto.
     */
    Reward day(Month month, int day) {
        ConfigurationSection section = null;
        if (month != null) {
            section = store.section(month, String.valueOf(day));
            if (section == null) {
                section = config("rewards." + month.name() + "." + day);
            }
        }
        if (section == null) {
            section = store.section(null, "day");
        }
        if (section == null) {
            section = config("default-reward");
        }
        return parse(section, day);
    }

    Reward day(YearMonth month, int day) {
        return day(month.getMonth(), day);
    }

    /** Premio por reclamar todos los días del mes. null si ese mes no tiene. */
    Reward bonus(Month month) {
        ConfigurationSection section = null;
        if (month != null) {
            section = store.section(month, "bonus");
            if (section == null) {
                section = config("rewards." + month.name() + ".bonus");
            }
        }
        if (section == null) {
            section = store.section(null, "bonus");
        }
        if (section == null) {
            section = config("default-bonus");
        }
        return section == null ? null : parse(section, 0);
    }

    Reward bonus(YearMonth month) {
        return bonus(month.getMonth());
    }

    /** Extra VIP de un día. null si no hay ninguno (ni del día ni por defecto). */
    Reward vip(Month month, int day) {
        ConfigurationSection section = null;
        if (month != null) {
            section = store.section(month, "vip-" + day);
            if (section == null) {
                section = config("rewards." + month.name() + ".vip-" + day);
            }
        }
        if (section == null) {
            section = store.section(null, "vipday");
        }
        if (section == null) {
            section = config("default-vip-reward");
        }
        return section == null ? null : parse(section, day);
    }

    /** Premio por llegar a una racha de n días. null si ese número no tiene premio. */
    Reward streak(int days) {
        ConfigurationSection section = store.section(null, "streak" + days);
        if (section == null) {
            section = config("streak-rewards." + days);
        }
        return section == null ? null : parse(section, days);
    }

    List<Integer> milestones() {
        List<Integer> list = plugin.getConfig().getIntegerList("streak-milestones");
        return list.isEmpty() ? List.of(3, 7, 14, 30) : list;
    }

    /** true si ese día (o el premio del mes) tiene un premio propio y no usa el de por defecto. */
    boolean customized(Month month, String key) {
        return store.has(month, key) || config("rewards." + month.name() + "." + key) != null;
    }

    private Reward parse(ConfigurationSection section, int day) {
        if (section == null) {
            return new Reward(Material.CHEST, "&eRecompensa del día " + day, List.of(), List.of(), List.of(), false);
        }
        List<ItemStack> items = new ArrayList<>();
        List<?> raw = section.getList("items", List.of());
        for (Object entry : raw) {
            if (entry instanceof ItemStack stack) {
                items.add(stack.clone());
            } else if (entry instanceof String line) {
                ItemStack stack = stack(line);
                if (stack != null) {
                    items.add(stack);
                }
            }
        }
        boolean custom = section.contains("lore");
        List<String> lore = custom ? section.getStringList("lore") : describe(items);
        Material icon = Gui.material(section.getString("icon"),
                items.isEmpty() ? Material.CHEST : items.get(0).getType());
        return new Reward(icon, section.getString("name", "&eRecompensa del día {day}"), lore, items,
                section.getStringList("commands"), custom);
    }

    /** "DIAMOND 3" -> 3 diamantes. */
    private ItemStack stack(String line) {
        String[] parts = line.trim().split("\\s+");
        Material material = Gui.material(parts[0], null);
        if (material == null) {
            plugin.getLogger().warning("items: material no válido: " + line);
            return null;
        }
        int amount = 1;
        if (parts.length > 1) {
            try {
                amount = Math.max(1, Integer.parseInt(parts[1]));
            } catch (NumberFormatException e) {
                plugin.getLogger().warning("items: cantidad no válida: " + line);
            }
        }
        return new ItemStack(material, amount);
    }

    /** Líneas automáticas para la descripción cuando el premio no trae "lore". */
    private List<String> describe(List<ItemStack> items) {
        String format = plugin.getConfig().getString("item-line", "&8• &f{amount}x &7{item}");
        List<String> lines = new ArrayList<>();
        for (ItemStack stack : items) {
            lines.add(Text.fill(format, "amount", stack.getAmount(), "item", nice(stack.getType())));
        }
        return lines;
    }

    static String nice(Material material) {
        String[] words = material.name().toLowerCase(Locale.ROOT).split("_");
        StringBuilder out = new StringBuilder();
        for (String word : words) {
            if (!out.isEmpty()) {
                out.append(' ');
            }
            out.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return out.toString();
    }

    /** true si todos los items caben en el inventario del jugador. */
    boolean fits(Player player, Reward... list) {
        Inventory copy = Bukkit.createInventory(null, 36);
        ItemStack[] storage = player.getInventory().getStorageContents();
        for (int i = 0; i < storage.length && i < 36; i++) {
            if (storage[i] != null) {
                copy.setItem(i, storage[i].clone());
            }
        }
        for (Reward reward : list) {
            if (reward == null) {
                continue;
            }
            for (ItemStack stack : reward.items()) {
                if (!copy.addItem(stack.clone()).isEmpty()) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Entrega items y comandos. Antes hay que comprobar fits().
     * Los comandos aceptan {player} {uuid} {day} {month} {year} y los %placeholders% de PlaceholderAPI.
     * Sin prefijo se ejecutan desde la consola; [player] los ejecuta como el jugador,
     * [message] le manda un mensaje y [broadcast] lo manda a todos.
     */
    void give(Player player, Reward reward, YearMonth month, int day) {
        for (ItemStack stack : reward.items()) {
            player.getInventory().addItem(stack.clone());
        }
        for (String command : reward.commands()) {
            String ready = Text.fill(command, "player", player.getName(), "uuid", player.getUniqueId(),
                    "day", day, "month", monthName(plugin, month.getMonth()), "year", month.getYear());
            run(player, Papi.parse(player, ready).trim());
        }
    }

    private void run(Player player, String command) {
        if (command.isEmpty()) {
            return;
        }
        String lower = command.toLowerCase(Locale.ROOT);
        if (lower.startsWith("[message]")) {
            player.sendMessage(Text.of(command.substring(9).trim()));
        } else if (lower.startsWith("[broadcast]")) {
            Bukkit.broadcast(Text.of(command.substring(11).trim()));
        } else if (lower.startsWith("[player]")) {
            Bukkit.dispatchCommand(player, noSlash(command.substring(8)));
        } else if (lower.startsWith("[console]")) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), noSlash(command.substring(9)));
        } else {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), noSlash(command));
        }
    }

    private static String noSlash(String command) {
        String trimmed = command.trim();
        return trimmed.startsWith("/") ? trimmed.substring(1) : trimmed;
    }

    static String monthName(JavaPlugin plugin, Month month) {
        List<String> names = plugin.getConfig().getStringList("month-names");
        return names.size() == 12 ? names.get(month.getValue() - 1) : month.name();
    }
}
