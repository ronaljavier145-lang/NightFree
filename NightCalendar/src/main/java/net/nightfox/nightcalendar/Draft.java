package net.nightfox.nightcalendar;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

final class Draft {

    Material icon;
    String name;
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
