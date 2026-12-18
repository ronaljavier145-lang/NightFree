package net.nightfox.nightmerchant;

import org.bukkit.Material;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Locale;

/** Botones de los menús: material, nombre y descripción salen de config.yml. */
final class Gui {

    private final JavaPlugin plugin;

    Gui(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    ItemStack item(String path, Object... pairs) {
        String id = plugin.getConfig().getString(path + ".material");
        Material material = id == null ? null : Material.matchMaterial(id.toUpperCase(Locale.ROOT));
        ItemStack stack = new ItemStack(material == null || !material.isItem() || material.isAir()
                ? Material.PAPER : material);
        ItemMeta meta = stack.getItemMeta();
        String name = plugin.getConfig().getString(path + ".name");
        meta.displayName(Text.of(Text.fill(name == null ? " " : name, pairs)));
        meta.lore(plugin.getConfig().getStringList(path + ".lore").stream()
                .map(line -> Text.of(Text.fill(line, pairs))).toList());
        meta.addItemFlags(ItemFlag.values());
        stack.setItemMeta(meta);
        return stack;
    }
}
