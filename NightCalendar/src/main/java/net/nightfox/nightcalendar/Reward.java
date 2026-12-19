package net.nightfox.nightcalendar;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.List;

/**
 * Un premio: lo que se ve en el menú y lo que recibe el jugador.
 *
 * @param customLore true si la descripción la escribió una persona; false si se arma sola con los items
 */
record Reward(Material icon, String name, List<String> lore, List<ItemStack> items, List<String> commands,
              boolean customLore) {
}
