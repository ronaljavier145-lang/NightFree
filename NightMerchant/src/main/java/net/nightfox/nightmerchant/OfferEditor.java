package net.nightfox.nightmerchant;

import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Editor de ofertas en dos pantallas: la lista y, al hacer clic, una oferta con
 * tres casillas: PRECIO, SEGUNDO PRECIO (opcional) y LO QUE VENDE. Se guardan copias.
 */
final class OfferEditor implements Listener {

    private static final int[] SLOTS = {20, 22, 24};
    private static final int LIST = 45;

    static final class Offer {
        final ItemStack[] items = new ItemStack[3];
        int uses = 3;

        boolean complete() {
            return items[0] != null && items[2] != null;
        }
    }

    private static final class Holder implements InventoryHolder {
        private Inventory inventory;
        /** null = lista de ofertas. */
        private Offer offer;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final JavaPlugin plugin;
    private final Gui gui;
    private final File file;
    private final List<Offer> offers = new ArrayList<>();

    OfferEditor(JavaPlugin plugin, Supplier<List<MerchantRecipe>> defaults) {
        this.plugin = plugin;
        this.gui = new Gui(plugin);
        this.file = new File(plugin.getDataFolder(), "ofertas.yml");
        load(defaults);
    }

    private void load(Supplier<List<MerchantRecipe>> defaults) {
        offers.clear();
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        if (yaml.isList("offers")) {
            for (Map<?, ?> map : yaml.getMapList("offers")) {
                Offer offer = new Offer();
                offer.items[0] = map.get("price") instanceof ItemStack s ? s : null;
                offer.items[1] = map.get("price2") instanceof ItemStack s ? s : null;
                offer.items[2] = map.get("item") instanceof ItemStack s ? s : null;
                offer.uses = map.get("uses") instanceof Number n ? n.intValue() : 3;
                offers.add(offer);
            }
            return;
        }
        if (yaml.isConfigurationSection("slot")) {
            // Formato de la versión 1.1.0: una columna por oferta.
            for (int c = 0; c < 9; c++) {
                Offer offer = new Offer();
                for (int row = 0; row < 3; row++) {
                    offer.items[row] = yaml.getItemStack("slot." + (row * 9 + c));
                }
                offer.uses = yaml.getInt("uses." + c, 3);
                if (offer.complete()) {
                    offers.add(offer);
                }
            }
        } else {
            for (MerchantRecipe recipe : defaults.get()) {
                Offer offer = new Offer();
                offer.items[0] = recipe.getIngredients().get(0);
                offer.items[1] = recipe.getIngredients().size() > 1 ? recipe.getIngredients().get(1) : null;
                offer.items[2] = recipe.getResult();
                offer.uses = recipe.getMaxUses();
                offers.add(offer);
            }
        }
        save();
    }

    private void save() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Offer offer : offers) {
            Map<String, Object> map = new java.util.LinkedHashMap<>();
            String[] keys = {"price", "price2", "item"};
            for (int i = 0; i < 3; i++) {
                if (offer.items[i] != null) {
                    map.put(keys[i], offer.items[i]);
                }
            }
            map.put("uses", offer.uses);
            out.add(map);
        }
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("offers", out);
        try {
            yaml.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("No se pudo guardar ofertas.yml: " + e.getMessage());
        }
    }

    /** Ofertas al azar para una visita. */
    List<MerchantRecipe> pick(int amount) {
        List<MerchantRecipe> out = new ArrayList<>();
        for (Offer offer : offers) {
            if (!offer.complete()) {
                continue;
            }
            MerchantRecipe recipe = new MerchantRecipe(offer.items[2].clone(), 0, offer.uses,
                    plugin.getConfig().getBoolean("give-xp"));
            recipe.addIngredient(offer.items[0].clone());
            if (offer.items[1] != null) {
                recipe.addIngredient(offer.items[1].clone());
            }
            out.add(recipe);
        }
        Collections.shuffle(out);
        return out.size() > amount ? new ArrayList<>(out.subList(0, amount)) : out;
    }

    private static String describe(ItemStack stack) {
        if (stack == null) {
            return "-";
        }
        return stack.getAmount() + " x " + stack.getType().name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
    }

    void openList(Player player) {
        Holder holder = new Holder();
        holder.inventory = Bukkit.createInventory(holder, 54, Text.of(plugin.getConfig().getString("menus.list-title")));
        for (int i = 0; i < Math.min(LIST, offers.size()); i++) {
            Offer offer = offers.get(i);
            ItemStack icon = gui.item("menus.offer", "number", i + 1, "price", describe(offer.items[0]),
                    "price2", describe(offer.items[1]), "item", describe(offer.items[2]), "uses", offer.uses);
            if (offer.items[2] != null) {
                // Se muestra el item que vende, con nuestro nombre y descripción.
                ItemStack shown = offer.items[2].clone();
                var meta = shown.getItemMeta();
                meta.displayName(icon.getItemMeta().displayName());
                meta.lore(icon.getItemMeta().lore());
                shown.setItemMeta(meta);
                icon = shown;
            }
            holder.inventory.setItem(i, icon);
        }
        ItemStack filler = gui.item("menus.filler");
        for (int i = LIST; i < 54; i++) {
            holder.inventory.setItem(i, filler);
        }
        holder.inventory.setItem(49, gui.item("menus.new"));
        player.openInventory(holder.inventory);
    }

    private void openOffer(Player player, Offer offer) {
        Holder holder = new Holder();
        holder.offer = offer;
        holder.inventory = Bukkit.createInventory(holder, 45, Text.of(plugin.getConfig().getString("menus.offer-title")));
        draw(holder);
        player.openInventory(holder.inventory);
    }

    private void draw(Holder holder) {
        Inventory inv = holder.inventory;
        ItemStack filler = gui.item("menus.filler");
        for (int i = 0; i < 45; i++) {
            inv.setItem(i, filler);
        }
        inv.setItem(11, gui.item("menus.label-price"));
        inv.setItem(13, gui.item("menus.label-price2"));
        inv.setItem(15, gui.item("menus.label-item"));
        for (int i = 0; i < 3; i++) {
            inv.setItem(SLOTS[i], holder.offer.items[i] == null ? null : holder.offer.items[i].clone());
        }
        inv.setItem(30, gui.item("menus.uses-less"));
        inv.setItem(31, gui.item("menus.uses", "uses", holder.offer.uses));
        inv.setItem(32, gui.item("menus.uses-more"));
        inv.setItem(36, gui.item("menus.back"));
        inv.setItem(44, gui.item("menus.delete"));
    }

    private void later(Runnable action) {
        Bukkit.getScheduler().runTask(plugin, action);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder holder)
                || !(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        int slot = event.getRawSlot();
        int size = holder.inventory.getSize();
        ItemStack current = event.getCurrentItem();
        boolean empty = current == null || current.getType().isAir();
        if (event.getAction() == InventoryAction.COLLECT_TO_CURSOR) {
            event.setCancelled(true);
            return;
        }
        if (slot >= size) {
            // En su inventario puede coger items; shift rellena la primera casilla libre.
            if (event.isShiftClick()) {
                event.setCancelled(true);
                Offer offer = holder.offer;
                if (offer != null && !empty) {
                    int free = offer.items[0] == null ? 0 : offer.items[2] == null ? 2 : offer.items[1] == null ? 1 : -1;
                    if (free >= 0) {
                        offer.items[free] = current.clone();
                        save();
                        draw(holder);
                    }
                }
            }
            return;
        }
        event.setCancelled(true);
        if (holder.offer == null) {
            if (slot == 49 && offers.size() < LIST) {
                Offer offer = new Offer();
                offers.add(offer);
                save();
                later(() -> openOffer(player, offer));
            } else if (slot >= 0 && slot < Math.min(LIST, offers.size())) {
                Offer offer = offers.get(slot);
                later(() -> openOffer(player, offer));
            }
            return;
        }
        Offer offer = holder.offer;
        for (int i = 0; i < 3; i++) {
            if (slot != SLOTS[i]) {
                continue;
            }
            ItemStack cursor = event.getCursor();
            if (cursor != null && !cursor.getType().isAir()) {
                offer.items[i] = cursor.clone();
            } else if (offer.items[i] != null) {
                int amount = event.isShiftClick() ? 0
                        : offer.items[i].getAmount() + (event.isRightClick() ? -1 : 1);
                if (amount <= 0) {
                    offer.items[i] = null;
                } else {
                    offer.items[i].setAmount(Math.min(amount, offer.items[i].getMaxStackSize()));
                }
            }
            save();
            draw(holder);
            return;
        }
        if (slot == 30 || slot == 32) {
            int step = (slot == 30 ? -1 : 1) * (event.isShiftClick() ? 10 : 1);
            offer.uses = Math.max(1, Math.min(9999, offer.uses + step));
            save();
            draw(holder);
        } else if (slot == 36) {
            later(() -> openList(player));
        } else if (slot == 44) {
            offers.remove(offer);
            save();
            later(() -> openList(player));
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder holder
                && event.getRawSlots().stream().anyMatch(s -> s < holder.inventory.getSize())) {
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
