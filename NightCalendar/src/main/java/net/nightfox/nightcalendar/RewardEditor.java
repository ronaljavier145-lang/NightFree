package net.nightfox.nightcalendar;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.Month;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Editor de premios dentro del juego: /calendario editar.
 * Meses -> días -> pantalla del premio (items arriba, botones abajo).
 * Lo que se guarda va a rewards.yml; el config.yml no se toca.
 */
final class RewardEditor implements Listener {

    // Pantalla del premio: items en las casillas 0-26, botones en las de abajo.
    private static final int ITEM_SLOTS = 27;
    private static final int B_NAME = 37;
    private static final int B_ICON = 38;
    private static final int B_LORE = 39;
    private static final int B_COMMANDS = 41;
    private static final int B_HELP = 42;
    private static final int B_CANCEL = 45;
    private static final int B_SAVE = 49;
    private static final int B_RESET = 53;

    private static final Material[] MONTH_ICONS = {
            Material.FIREWORK_ROCKET, Material.PINK_TULIP, Material.OAK_SAPLING, Material.WATER_BUCKET,
            Material.ALLIUM, Material.OAK_LEAVES, Material.ACACIA_LEAVES, Material.DARK_OAK_LEAVES,
            Material.DEAD_BUSH, Material.JACK_O_LANTERN, Material.CANDLE, Material.SNOW_BLOCK};

    private enum Kind { MONTHS, DAYS, STREAKS, EDIT }

    private static final class Screen implements InventoryHolder {
        private Inventory inventory;
        private final Kind kind;
        private final Month month;

        private Screen(Kind kind, Month month) {
            this.kind = kind;
            this.month = month;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    /** Lo que está editando un admin ahora mismo. */
    private static final class Session {
        private final Month month;
        /** "1".."31", "bonus" (premio del mes) o "day" (por defecto, month = null). */
        private final String key;
        private final Draft draft;
        /** Qué se espera que escriba en el chat: name, icon, lore, command. null = nada. */
        private volatile String awaiting;
        /** true mientras el menú se cierra solo para pedir un texto: no se devuelven los items. */
        private boolean switching;

        private Session(Month month, String key, Draft draft) {
            this.month = month;
            this.key = key;
            this.draft = draft;
        }
    }

    private final JavaPlugin plugin;
    private final Rewards rewards;
    private final RewardStore store;
    private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();

    RewardEditor(JavaPlugin plugin, Rewards rewards, RewardStore store) {
        this.plugin = plugin;
        this.rewards = rewards;
        this.store = store;
    }

    // ------------------------------------------------------------------ pantallas

    void open(Player player) {
        Screen screen = new Screen(Kind.MONTHS, null);
        screen.inventory = Bukkit.createInventory(screen, 27, Text.of("&8Editor de premios · elige el mes"));
        Inventory inv = screen.inventory;
        for (int i = 0; i < 12; i++) {
            Month month = Month.of(i + 1);
            inv.setItem(i, named(MONTH_ICONS[i], "&6&l" + Rewards.monthName(plugin, month),
                    "&7Edita los premios de este mes.", "", "&eClic para abrir"));
        }
        inv.setItem(21, named(Material.CHEST, "&b&lPremio por defecto (día)",
                "&7Lo reciben los días que no tengan", "&7un premio propio.", "", "&eClic para editar"));
        inv.setItem(23, named(Material.ENDER_CHEST, "&d&lPremio por defecto (mes completo)",
                "&7Lo reciben los meses que no tengan", "&7un premio propio por el mes completo.", "", "&eClic para editar"));
        inv.setItem(22, named(Material.GOLD_INGOT, "&6&l★ Premio VIP por defecto",
                "&7Extra para quien tenga el permiso", "&fnightcalendar.vip&7.", "", "&eClic para editar"));
        inv.setItem(24, named(Material.BLAZE_POWDER, "&c&lPremios de racha",
                "&7Premios por días seguidos", "&7(3, 7, 14, 30...).", "", "&eClic para abrir"));
        inv.setItem(26, named(Material.BARRIER, "&cCerrar"));
        player.openInventory(inv);
    }

    private void openDays(Player player, Month month) {
        Screen screen = new Screen(Kind.DAYS, month);
        screen.inventory = Bukkit.createInventory(screen, 54,
                Text.of("&8Editor · " + Rewards.monthName(plugin, month)));
        Inventory inv = screen.inventory;
        for (int day = 1; day <= month.maxLength(); day++) {
            Reward reward = rewards.day(month, day);
            boolean own = rewards.customized(month, String.valueOf(day));
            ItemStack item = named(reward.icon(), "&6Día " + day,
                    own ? "&aTiene un premio propio." : "&7Usa el premio por defecto.",
                    "&7Items: &f" + reward.items().size() + "  &7Comandos: &f" + reward.commands().size(),
                    rewards.vip(month, day) != null
                            ? (store.has(month, "vip-" + day) ? "&6★ VIP propio" : "&6★ VIP por defecto")
                            : "&8Sin extra VIP",
                    "", "&eClic: premio normal", "&6Clic derecho: extra VIP");
            if (own) {
                item.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.UNBREAKING, 1);
            }
            inv.setItem(day - 1, item);
        }
        Reward bonus = rewards.bonus(month);
        inv.setItem(40, named(bonus == null ? Material.ENDER_CHEST : bonus.icon(), "&d&lPremio del mes completo",
                rewards.customized(month, "bonus") ? "&aTiene un premio propio." : "&7Usa el premio por defecto.",
                "", "&eClic para editar"));
        inv.setItem(49, named(Material.ARROW, "&7« Volver a los meses"));
        player.openInventory(inv);
    }

    private void openStreaks(Player player) {
        Screen screen = new Screen(Kind.STREAKS, null);
        screen.inventory = Bukkit.createInventory(screen, 27, Text.of("&8Editor · premios de racha"));
        Inventory inv = screen.inventory;
        List<Integer> list = rewards.milestones();
        for (int i = 0; i < list.size() && i < 18; i++) {
            Reward reward = rewards.streak(list.get(i));
            inv.setItem(i, named(reward == null ? Material.GRAY_DYE : reward.icon(), "&6Racha de " + list.get(i) + " días",
                    reward == null ? "&7Sin premio todavía." : "&7Items: &f" + reward.items().size()
                            + "  &7Comandos: &f" + reward.commands().size(),
                    "", "&eClic para editar"));
        }
        inv.setItem(22, named(Material.PAPER, "&bLos números de racha",
                "&7Se cambian en config.yml:", "&fstreak-milestones"));
        inv.setItem(26, named(Material.ARROW, "&7« Volver"));
        player.openInventory(inv);
    }

    private void openEdit(Player player, Month month, String key) {
        Session session = new Session(month, key, draftFor(month, key));
        sessions.put(player.getUniqueId(), session);
        render(player, session);
    }

    private Draft draftFor(Month month, String key) {
        Reward current;
        String blank = "&6Premio del mes";
        if (key.equals("bonus")) {
            current = rewards.bonus(month);
        } else if (key.startsWith("streak")) {
            current = rewards.streak(Integer.parseInt(key.substring(6)));
            blank = "&6Racha de " + key.substring(6) + " días";
        } else if (key.startsWith("vip")) {
            current = rewards.vip(month, key.equals("vipday") ? 0 : Integer.parseInt(key.substring(4)));
            blank = "&6★ Extra VIP";
        } else {
            current = rewards.day(month, key.equals("day") ? 0 : Integer.parseInt(key));
        }
        if (current == null) {
            Draft draft = new Draft();
            draft.name = blank;
            return draft;
        }
        return Draft.of(current);
    }

    private String title(Session session) {
        if (session.key.startsWith("streak")) {
            return "racha de " + session.key.substring(6) + " días";
        }
        if (session.month == null) {
            return session.key.equals("bonus") ? "por defecto (mes completo)"
                    : session.key.equals("vipday") ? "VIP por defecto" : "por defecto (día)";
        }
        String month = Rewards.monthName(plugin, session.month);
        return month + " · " + (session.key.equals("bonus") ? "mes completo"
                : session.key.startsWith("vip") ? "VIP del día " + session.key.substring(4) : "día " + session.key);
    }

    /** Dibuja la pantalla del premio con lo que hay en el borrador. */
    private void render(Player player, Session session) {
        Screen screen = new Screen(Kind.EDIT, session.month);
        screen.inventory = Bukkit.createInventory(screen, 54, Text.of("&8Premio · " + title(session)));
        Inventory inv = screen.inventory;

        for (int i = 0; i < session.draft.items.size() && i < ITEM_SLOTS; i++) {
            inv.setItem(i, session.draft.items.get(i).clone());
        }
        ItemStack filler = named(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int i = ITEM_SLOTS; i < 54; i++) {
            inv.setItem(i, filler);
        }
        inv.setItem(31, named(Material.HOPPER, "&e↑ Items del premio ↑",
                "&7Clic en un item de tu inventario:", "&7lo copia aquí (no lo pierdes).",
                "&7Clic en uno de arriba: lo quita.", "&7Clic derecho: +1. Shift+clic derecho: -1."));

        inv.setItem(B_NAME, named(Material.NAME_TAG, "&6Nombre",
                "&7Ahora: &r" + session.draft.name, "", "&eClic para cambiarlo (se escribe en el chat)"));

        ItemStack icon = named(session.draft.icon != null ? session.draft.icon : Material.ITEM_FRAME, "&6Icono",
                session.draft.icon != null ? "&7Ahora: &f" + Rewards.nice(session.draft.icon)
                        : "&7Ahora: &fel primer item (automático)",
                "", "&eClic: escribes el material en el chat", "&eClic derecho: automático");
        inv.setItem(B_ICON, icon);

        List<String> lore = new ArrayList<>(List.of(session.draft.lore.isEmpty()
                ? "&7Ahora: &fautomática (lista los items)" : "&7Ahora:"));
        session.draft.lore.stream().limit(8).forEach(line -> lore.add("&8 · &r" + line));
        lore.addAll(List.of("", "&eClic: añadir una línea", "&eClic derecho: borrar la última",
                "&eShift+clic: volver a automática"));
        inv.setItem(B_LORE, named(Material.WRITABLE_BOOK, "&6Descripción", lore.toArray(String[]::new)));

        List<String> commands = new ArrayList<>(List.of(session.draft.commands.isEmpty()
                ? "&7Ahora: &fninguno" : "&7Ahora:"));
        session.draft.commands.stream().limit(8).forEach(line -> commands.add("&8 · &f" + line));
        commands.addAll(List.of("", "&eClic: añadir un comando", "&eClic derecho: borrar el último",
                "&eShift+clic: borrar todos"));
        inv.setItem(B_COMMANDS, named(Material.COMMAND_BLOCK, "&6Comandos", commands.toArray(String[]::new)));

        inv.setItem(B_HELP, named(Material.KNOWLEDGE_BOOK, "&b¿Qué puedo escribir?",
                "&7En comandos, nombre y descripción:", "&f{player} {uuid} {day} {month} {year}",
                "&7y cualquier &f%placeholder%&7 de PlaceholderAPI", "&7(si el servidor lo tiene).", "",
                "&7Los comandos salen de la consola.", "&7Al principio puedes poner:",
                "&f[player]&7 lo ejecuta el jugador", "&f[message]&7 le manda un mensaje",
                "&f[broadcast]&7 mensaje a todos", "", "&7Colores: signo ampersand + código."));

        inv.setItem(B_CANCEL, named(Material.ARROW, "&7« Salir sin guardar"));
        inv.setItem(B_SAVE, named(Material.LIME_DYE, "&a&lGuardar", "&7Guarda este premio."));
        inv.setItem(B_RESET, named(Material.TNT, "&cQuitar el premio propio",
                "&7Vuelve al premio por defecto.", "", "&eClic para quitarlo"));
        // Si ya hay otro editor abierto, el cierre de ese no debe devolver los items.
        if (player.getOpenInventory().getTopInventory().getHolder() instanceof Screen open && open.kind == Kind.EDIT) {
            session.switching = true;
        }
        player.openInventory(inv);
    }

    private static ItemStack named(Material material, String name, String... lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Text.of(name));
        meta.lore(java.util.Arrays.stream(lore).map(Text::of).toList());
        meta.addItemFlags(ItemFlag.values());
        stack.setItemMeta(meta);
        return stack;
    }

    // ------------------------------------------------------------------ clics

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Screen screen)
                || !(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        int raw = event.getRawSlot();

        if (screen.kind != Kind.EDIT) {
            event.setCancelled(true);
            if (raw < 0 || raw >= event.getView().getTopInventory().getSize()) {
                return;
            }
            if (screen.kind == Kind.MONTHS) {
                clickMonths(player, raw);
            } else if (screen.kind == Kind.STREAKS) {
                clickStreaks(player, raw);
            } else {
                clickDays(player, screen.month, raw, event.getClick());
            }
            return;
        }

        Session session = sessions.get(player.getUniqueId());
        if (session == null) {
            event.setCancelled(true);
            return;
        }
        // Nada se mueve de verdad: los items del editor son copias. Así nunca ganas ni pierdes items.
        event.setCancelled(true);
        Inventory top = event.getView().getTopInventory();
        if (raw >= 54) {
            ItemStack clicked = event.getCurrentItem();
            if (clicked != null && !clicked.getType().isAir()) {
                addCopy(player, top, clicked);
            }
        } else if (raw >= 0 && raw < ITEM_SLOTS) {
            editItem(top, raw, event.getClick());
        } else if (raw >= ITEM_SLOTS) {
            clickEdit(player, session, event, raw);
        }
    }

    /** Copia un item de tu inventario a la primera casilla libre del premio. */
    private void addCopy(Player player, Inventory top, ItemStack source) {
        for (int i = 0; i < ITEM_SLOTS; i++) {
            ItemStack here = top.getItem(i);
            if (here == null || here.getType().isAir()) {
                top.setItem(i, source.clone());
                return;
            }
        }
        player.sendMessage(Text.of("&c✘ &7No caben más items en el premio."));
    }

    /** Clic: quitar. Clic derecho: +1. Shift + clic derecho: -1. */
    private void editItem(Inventory top, int slot, ClickType click) {
        ItemStack stack = top.getItem(slot);
        if (stack == null || stack.getType().isAir()) {
            return;
        }
        if (click == ClickType.RIGHT) {
            stack.setAmount(Math.min(stack.getMaxStackSize(), stack.getAmount() + 1));
        } else if (click == ClickType.SHIFT_RIGHT) {
            if (stack.getAmount() <= 1) {
                top.setItem(slot, null);
            } else {
                stack.setAmount(stack.getAmount() - 1);
            }
        } else {
            top.setItem(slot, null);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Screen) {
            event.setCancelled(true);
        }
    }

    private void clickMonths(Player player, int slot) {
        if (slot < 12) {
            openDays(player, Month.of(slot + 1));
        } else if (slot == 21) {
            openEdit(player, null, "day");
        } else if (slot == 23) {
            openEdit(player, null, "bonus");
        } else if (slot == 22) {
            openEdit(player, null, "vipday");
        } else if (slot == 24) {
            openStreaks(player);
        } else if (slot == 26) {
            player.closeInventory();
        }
    }

    private void clickStreaks(Player player, int slot) {
        List<Integer> list = rewards.milestones();
        if (slot < list.size() && slot < 18) {
            openEdit(player, null, "streak" + list.get(slot));
        } else if (slot == 26) {
            open(player);
        }
    }

    private void clickDays(Player player, Month month, int slot, ClickType click) {
        if (slot < month.maxLength()) {
            boolean vip = click == ClickType.RIGHT || click == ClickType.SHIFT_RIGHT;
            openEdit(player, month, (vip ? "vip-" : "") + (slot + 1));
        } else if (slot == 40) {
            openEdit(player, month, "bonus");
        } else if (slot == 49) {
            open(player);
        }
    }

    private void clickEdit(Player player, Session session, InventoryClickEvent event, int slot) {
        boolean right = event.getClick() == ClickType.RIGHT || event.getClick() == ClickType.SHIFT_RIGHT;
        boolean shift = event.getClick().isShiftClick();
        sync(event, session);

        switch (slot) {
            case B_NAME -> ask(player, session, "name", "&eEscribe el nombre del premio en el chat. &7(Colores con &f&&7. Escribe &fcancelar&7 para dejarlo igual)");
            case B_ICON -> {
                if (right) {
                    session.draft.icon = null;
                    render(player, session);
                } else {
                    ask(player, session, "icon", "&eEscribe el material del icono (por ejemplo &fDIAMOND&e). &7Escribe &fcancelar&7 para dejarlo igual.");
                }
            }
            case B_LORE -> {
                if (shift) {
                    session.draft.lore.clear();
                    render(player, session);
                } else if (right) {
                    if (!session.draft.lore.isEmpty()) {
                        session.draft.lore.remove(session.draft.lore.size() - 1);
                    }
                    render(player, session);
                } else {
                    ask(player, session, "lore", "&eEscribe una línea de la descripción. &7(Puedes usar colores y placeholders. &fcancelar&7 para salir)");
                }
            }
            case B_COMMANDS -> {
                if (shift) {
                    session.draft.commands.clear();
                    render(player, session);
                } else if (right) {
                    if (!session.draft.commands.isEmpty()) {
                        session.draft.commands.remove(session.draft.commands.size() - 1);
                    }
                    render(player, session);
                } else {
                    ask(player, session, "command", "&eEscribe el comando sin &f/&e. Ejemplo: &fgive {player} diamond 3 &7(&fcancelar&7 para salir)");
                }
            }
            case B_SAVE -> save(player, session);
            case B_RESET -> {
                if (session.month == null) {
                    plugin.getLogger().info("Se quitó el premio por defecto editado por " + player.getName());
                }
                store.remove(session.month, session.key);
                player.sendMessage(Text.of("&a✔ &7Listo: ya no hay un premio propio guardado aquí."));
                leave(player, session);
            }
            case B_CANCEL -> leave(player, session);
            default -> {
            }
        }
    }

    /** Pasa lo que hay en las casillas de items al borrador. */
    private void sync(InventoryClickEvent event, Session session) {
        session.draft.items.clear();
        Inventory top = event.getView().getTopInventory();
        for (int i = 0; i < ITEM_SLOTS; i++) {
            ItemStack stack = top.getItem(i);
            if (stack != null && !stack.getType().isAir()) {
                session.draft.items.add(stack.clone());
            }
        }
    }

    private void save(Player player, Session session) {
        if (session.draft.items.isEmpty() && session.draft.commands.isEmpty()) {
            player.sendMessage(Text.of("&c✘ &7Pon al menos un item o un comando antes de guardar."));
            return;
        }
        store.save(session.month, session.key, session.draft);
        player.sendMessage(Text.of("&a✔ &7Premio guardado: &f" + title(session)));
        leave(player, session);
    }

    /** Cierra el editor del premio y vuelve a la lista. */
    private void leave(Player player, Session session) {
        Month month = session.month;
        boolean streak = session.key.startsWith("streak");
        player.closeInventory();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            if (streak) {
                openStreaks(player);
            } else if (month == null) {
                open(player);
            } else {
                openDays(player, month);
            }
        });
    }

    // ------------------------------------------------------------------ chat

    private void ask(Player player, Session session, String what, String message) {
        session.awaiting = what;
        session.switching = true;
        player.closeInventory();
        player.sendMessage(Text.of(""));
        player.sendMessage(Text.of(message));
        player.sendMessage(Text.of(""));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        Session session = sessions.get(player.getUniqueId());
        if (session == null || session.awaiting == null) {
            return;
        }
        event.setCancelled(true);
        String message = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();
        String what = session.awaiting;
        session.awaiting = null;
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            if (!message.equalsIgnoreCase("cancelar") && !message.isEmpty()) {
                apply(player, session, what, message);
            }
            render(player, session);
        });
    }

    private void apply(Player player, Session session, String what, String message) {
        switch (what) {
            case "name" -> session.draft.name = message;
            case "lore" -> session.draft.lore.add(message);
            case "command" -> session.draft.commands.add(message.startsWith("/") ? message.substring(1) : message);
            case "icon" -> {
                Material material = Gui.material(message, null);
                if (material == null) {
                    player.sendMessage(Text.of("&c✘ &7Ese material no existe: &f" + message));
                } else {
                    session.draft.icon = material;
                }
            }
            default -> {
            }
        }
    }

    // ------------------------------------------------------------------ cierre

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof Screen screen) || screen.kind != Kind.EDIT
                || !(event.getPlayer() instanceof Player player)) {
            return;
        }
        Session session = sessions.get(player.getUniqueId());
        if (session == null) {
            return;
        }
        session.draft.items.clear();
        for (int i = 0; i < ITEM_SLOTS; i++) {
            ItemStack stack = event.getInventory().getItem(i);
            if (stack != null && !stack.getType().isAir()) {
                session.draft.items.add(stack.clone());
            }
        }
        if (session.switching) {
            session.switching = false;
            return;
        }
        sessions.remove(player.getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        sessions.remove(event.getPlayer().getUniqueId());
    }

    void closeAll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder() instanceof Screen) {
                player.closeInventory();
            }
        }
        sessions.clear();
    }
}
