package net.nightfox.nightnemesis;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * Menú de premios guardados: se sacan de uno en uno o todos. Lo que no cabe se queda
 * guardado; nunca se tira al suelo.
 */
final class ClaimMenu implements Listener {

    private static final int PAGE = 45;

    private static final class Holder implements InventoryHolder {
        private Inventory inventory;
        private int page;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final JavaPlugin plugin;
    private final Gui gui;
    private final Text text;
    private final Fx fx;
    private final Function<UUID, List<ItemStack>> load;
    private final BiConsumer<UUID, List<ItemStack>> save;

    ClaimMenu(JavaPlugin plugin, Text text, Fx fx,
              Function<UUID, List<ItemStack>> load, BiConsumer<UUID, List<ItemStack>> save) {
        this.plugin = plugin;
        this.gui = new Gui(plugin);
        this.text = text;
        this.fx = fx;
        this.load = load;
        this.save = save;
    }

    void open(Player player) {
        Holder holder = new Holder();
        holder.inventory = Bukkit.createInventory(holder, 54,
                Text.of(plugin.getConfig().getString("menus.claim-title")));
        draw(holder, player);
        player.openInventory(holder.inventory);
    }

    private void draw(Holder holder, Player player) {
        List<ItemStack> items = load.apply(player.getUniqueId());
        int pages = Math.max(1, (items.size() + PAGE - 1) / PAGE);
        holder.page = Math.max(0, Math.min(holder.page, pages - 1));
        holder.inventory.clear();
        for (int i = 0; i < PAGE && holder.page * PAGE + i < items.size(); i++) {
            holder.inventory.setItem(i, items.get(holder.page * PAGE + i).clone());
        }
        ItemStack filler = gui.item("menus.filler");
        for (int i = PAGE; i < 54; i++) {
            holder.inventory.setItem(i, filler);
        }
        holder.inventory.setItem(49, gui.item("menus.take-all", "amount", items.size()));
        if (holder.page > 0) {
            holder.inventory.setItem(45, gui.item("menus.previous"));
        }
        if (holder.page < pages - 1) {
            holder.inventory.setItem(53, gui.item("menus.next"));
        }
    }

    /** Mete en el inventario lo que quepa y devuelve lo que sobra (o null). */
    private static ItemStack give(Player player, ItemStack stack) {
        return player.getInventory().addItem(stack.clone()).values().stream().findFirst().orElse(null);
    }

    private void take(Player player, int only) {
        List<ItemStack> items = load.apply(player.getUniqueId());
        List<ItemStack> left = new ArrayList<>();
        int taken = 0;
        boolean full = false;
        for (int i = 0; i < items.size(); i++) {
            ItemStack stack = items.get(i);
            if (only >= 0 && i != only) {
                left.add(stack);
                continue;
            }
            ItemStack rest = give(player, stack);
            if (rest == null) {
                taken++;
            } else {
                full = true;
                left.add(rest);
                if (rest.getAmount() < stack.getAmount()) {
                    taken++;
                }
            }
        }
        // Se guarda al momento para que no se puedan duplicar items.
        save.accept(player.getUniqueId(), left);
        if (taken > 0) {
            text.send(player, "claimed", "amount", taken);
            fx.play(player, "sounds.claim");
        }
        if (full) {
            text.send(player, "inventory-full");
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder holder)) {
            return;
        }
        // Aquí no se puede meter ni mover nada a mano.
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        int slot = event.getRawSlot();
        ItemStack current = event.getCurrentItem();
        if (slot < 0 || slot >= 54 || current == null || current.getType().isAir()) {
            return;
        }
        if (slot < PAGE) {
            take(player, holder.page * PAGE + slot);
        } else if (slot == 49) {
            take(player, -1);
        } else if (slot == 45) {
            holder.page--;
        } else if (slot == 53) {
            holder.page++;
        }
        draw(holder, player);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder) {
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
