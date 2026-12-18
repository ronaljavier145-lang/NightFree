package net.nightfox.nightnemesis;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Menú para elegir premios. Guarda COPIAS: el admin no pierde sus items. */
final class ItemMenu implements Listener {

    private static final int SIZE = 45;

    private static final class Holder implements InventoryHolder {
        private Inventory inventory;
        private Consumer<List<ItemStack>> save;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final Gui gui;

    ItemMenu(JavaPlugin plugin) {
        this.gui = new Gui(plugin);
    }

    void open(Player player, String title, List<ItemStack> items, Consumer<List<ItemStack>> save) {
        Holder holder = new Holder();
        holder.save = save;
        holder.inventory = Bukkit.createInventory(holder, 54, Text.of(title));
        for (int i = 0; i < Math.min(SIZE, items.size()); i++) {
            holder.inventory.setItem(i, items.get(i).clone());
        }
        ItemStack filler = gui.item("menus.filler");
        for (int i = SIZE; i < 54; i++) {
            holder.inventory.setItem(i, filler);
        }
        holder.inventory.setItem(49, gui.item("menus.help"));
        player.openInventory(holder.inventory);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder holder)) {
            return;
        }
        int slot = event.getRawSlot();
        ItemStack current = event.getCurrentItem();
        if (event.getAction() == InventoryAction.COLLECT_TO_CURSOR) {
            event.setCancelled(true);
            return;
        }
        if (slot >= 54) {
            // En su inventario puede coger items; shift añade una copia al menú.
            if (event.isShiftClick()) {
                event.setCancelled(true);
                for (int i = 0; current != null && !current.getType().isAir() && i < SIZE; i++) {
                    if (holder.inventory.getItem(i) == null) {
                        holder.inventory.setItem(i, current.clone());
                        store(holder);
                        break;
                    }
                }
            }
            return;
        }
        event.setCancelled(true);
        if (slot < 0 || slot >= SIZE) {
            return;
        }
        ItemStack cursor = event.getCursor();
        if (cursor != null && !cursor.getType().isAir()) {
            holder.inventory.setItem(slot, cursor.clone());
        } else if (current != null && !current.getType().isAir()) {
            int amount = event.isShiftClick() ? 0 : current.getAmount() + (event.isRightClick() ? -1 : 1);
            if (amount <= 0) {
                holder.inventory.setItem(slot, null);
            } else {
                current.setAmount(Math.min(amount, current.getMaxStackSize()));
                holder.inventory.setItem(slot, current);
            }
        }
        store(holder);
    }

    private void store(Holder holder) {
        List<ItemStack> items = new ArrayList<>();
        for (int i = 0; i < SIZE; i++) {
            ItemStack stack = holder.inventory.getItem(i);
            if (stack != null && !stack.getType().isAir()) {
                items.add(stack.clone());
            }
        }
        holder.save.accept(items);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder
                && event.getRawSlots().stream().anyMatch(s -> s < 54)) {
            event.setCancelled(true);
        }
    }

    void closeAll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder() instanceof Holder) {
                player.closeInventory();
            }
        }
    }
}
