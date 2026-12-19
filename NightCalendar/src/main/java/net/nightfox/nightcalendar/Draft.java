package net.nightfox.nightcalendar;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** Un premio mientras se edita dentro del juego. Nada se guarda hasta pulsar "Guardar". */
final class Draft {

    /** null = se usa el primer item como icono. */
    Material icon;
    String name;
    /** Vacía = la descripción se arma sola con los items. */
    final List<String> lore = new ArrayList<>();
    final List<ItemStack> items = new ArrayList<>();
    final List<String> commands = new ArrayList<>();

    static Draft of(Reward reward) {
        Draft draft = new Draft();
        draft.icon = reward.icon();
        draft.name = reward.name();
        if (reward.customLore()) {
            draft.lore.addAll(reward.lore());
        }
        reward.items().forEach(stack -> draft.items.add(stack.clone()));
        draft.commands.addAll(reward.commands());
        return draft;
    }
}
