package net.nightfox.nightcalendar;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.List;

record Reward(Material icon, String name, List<String> lore, List<ItemStack> items, List<String> commands,
              boolean customLore) {
}
