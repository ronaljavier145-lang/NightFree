package net.nightfox.nightcalendar;

import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Botones del menú: material, nombre y descripción salen de config.yml. */
final class Gui {

    private final JavaPlugin plugin;

    Gui(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    static Material material(String id, Material fallback) {
        Material material = id == null ? null : Material.matchMaterial(id.trim().toUpperCase(Locale.ROOT));
        return material == null || !material.isItem() || material.isAir() ? fallback : material;
    }

    /**
     * @param icon  si no es null, se usa este material en vez del de config.yml
     * @param extra líneas que reemplazan a la línea "{rewards}" de la descripción
     * @param glow  brillo de encantamiento
     */
    ItemStack item(String path, Material icon, List<String> extra, boolean glow, Object... pairs) {
        Material material = icon != null ? icon : material(plugin.getConfig().getString(path + ".material"), Material.PAPER);
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        String name = plugin.getConfig().getString(path + ".name");
        meta.displayName(Text.of(Text.fill(name == null ? " " : name, pairs)));

        List<String> lines = new ArrayList<>();
        for (String line : plugin.getConfig().getStringList(path + ".lore")) {
            if (line.trim().equals("{rewards}")) {
                lines.addAll(extra == null ? List.of() : extra);
            } else {
                lines.add(line);
            }
        }
        meta.lore(lines.stream().map(line -> Text.of(Text.fill(line, pairs))).toList());
        meta.addItemFlags(ItemFlag.values());
        if (glow) {
            meta.addEnchant(Enchantment.UNBREAKING, 1, true);
        }
        stack.setItemMeta(meta);
        return stack;
    }

    ItemStack button(String path, Object... pairs) {
        return item(path, null, null, false, pairs);
    }
}
