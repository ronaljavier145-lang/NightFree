package net.nightfox.nightcalendar;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;

/**
 * El menú del calendario. Filas 2 a 5 = los días del mes (casilla 9 = día 1).
 * Las casillas de abajo: 45 mes anterior, 49 premio del mes completo, 53 mes siguiente.
 * Si cambias estos números, cambia también el dibujo del pack (NightCalendar/pack-tools/GenPack.java).
 */
final class CalendarMenu implements Listener {

    private static final int INFO = 4;
    private static final int FIRST_DAY_SLOT = 9;
    private static final int PREVIOUS = 45;
    private static final int BONUS = 49;
    private static final int NEXT = 53;

    private static final class Holder implements InventoryHolder {
        private Inventory inventory;
        /** 0 = este mes, 1 = el que viene... (solo se miran, no se reclaman). */
        private int offset;
        /** true si este jugador ve los fondos del resource pack. */
        private boolean fancy;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private enum State { READY, CLAIMED, MISSED, FUTURE }

    private final JavaPlugin plugin;
    private final Gui gui;
    private final Text text;
    private final Fx fx;
    private final Today today;
    private final Claims claims;
    private final Rewards rewards;
    private final PackManager pack;

    CalendarMenu(JavaPlugin plugin, Text text, Fx fx, Today today, Claims claims, Rewards rewards, PackManager pack) {
        this.plugin = plugin;
        this.gui = new Gui(plugin);
        this.text = text;
        this.fx = fx;
        this.today = today;
        this.claims = claims;
        this.rewards = rewards;
        this.pack = pack;
    }

    void open(Player player) {
        pack.ensure(player, fancy -> show(player, fancy, 0));
    }

    /** Abre el menú del mes (0 = este mes, 1 = el que viene...). Cada mes tiene su propio fondo. */
    private void show(Player player, boolean fancy, int offset) {
        Holder holder = new Holder();
        holder.fancy = fancy;
        holder.offset = offset;
        holder.inventory = Bukkit.createInventory(holder, 54, fancy
                ? pack.backgroundTitle(month(holder).getMonthValue())
                : Text.of(plugin.getConfig().getString("menu.plain-title", "&8Calendario")));
        draw(holder, player);
        player.openInventory(holder.inventory);
    }
    /** true si hoy hay un premio sin reclamar. */
    boolean hasReady(Player player) {
        LocalDate now = today.date();
        return !claims.isClaimed(player.getUniqueId(), YearMonth.from(now), now.getDayOfMonth());
    }

    private YearMonth month(Holder holder) {
        return YearMonth.from(today.date()).plusMonths(holder.offset);
    }

    private State state(Player player, YearMonth month, int day, int offset) {
        if (claims.isClaimed(player.getUniqueId(), month, day)) {
            return State.CLAIMED;
        }
        if (offset > 0) {
            return State.FUTURE;
        }
        int now = today.date().getDayOfMonth();
        return day == now ? State.READY : day < now ? State.MISSED : State.FUTURE;
    }

    private void draw(Holder holder, Player player) {
        Inventory inv = holder.inventory;
        inv.clear();
        YearMonth month = month(holder);
        String monthName = Rewards.monthName(plugin, month.getMonth());
        int length = month.lengthOfMonth();
        int claimed = claims.count(player.getUniqueId(), month);
        int now = today.date().getDayOfMonth();

        for (int day = 1; day <= length; day++) {
            State state = state(player, month, day, holder.offset);
            Reward reward = rewards.day(month, day);
            Object[] pairs = {"day", day, "month", monthName, "year", month.getYear(),
                    "name", name(player, reward, day)};
            String path = "menus.day-" + state.name().toLowerCase();
            Material icon = state == State.READY || state == State.FUTURE ? reward.icon() : null;
            inv.setItem(FIRST_DAY_SLOT + day - 1,
                    gui.item(path, icon, withVip(player, lore(player, reward), month, day), state == State.READY,
                            withDays(pairs, day, now, holder.offset)));
        }

        inv.setItem(INFO, gui.item("menus.info", null, null, false,
                "month", monthName, "year", month.getYear(), "today", holder.offset == 0 ? now : "-",
                "claimed", claimed, "total", length,
                "streak", claims.streak(player.getUniqueId(), today.date())));

        if (holder.offset > 0) {
            inv.setItem(PREVIOUS, gui.button("menus.previous"));
        }
        if (holder.offset < plugin.getConfig().getInt("menu.preview-months", 2)) {
            inv.setItem(NEXT, gui.button("menus.next"));
        }

        Reward bonus = rewards.bonus(month);
        if (bonus != null) {
            boolean done = claims.isBonusClaimed(player.getUniqueId(), month);
            boolean ready = !done && holder.offset == 0 && claimed >= length;
            String path = done ? "menus.bonus-claimed" : ready ? "menus.bonus-ready" : "menus.bonus-locked";
            inv.setItem(BONUS, gui.item(path, ready || !done ? bonus.icon() : null, lore(player, bonus), ready,
                    "month", monthName, "claimed", claimed, "total", length, "name", name(player, bonus, 0)));
        }
    }

    /** Nombre del premio con {day} y los %placeholders% ya cambiados. */
    private static String name(Player player, Reward reward, int day) {
        return Papi.parse(player, Text.fill(reward.name(), "day", day));
    }

    /** Añade debajo del premio el extra VIP (si existe) para que todos vean qué hay. */
    private java.util.List<String> withVip(Player player, java.util.List<String> base, YearMonth month, int day) {
        String header = plugin.getConfig().getString("vip-header", "&6★ Extra VIP:");
        Reward vip = rewards.vip(month.getMonth(), day);
        if (vip == null || header.isEmpty()) {
            return base;
        }
        java.util.List<String> out = new java.util.ArrayList<>(base);
        out.add("");
        out.add(header);
        out.addAll(lore(player, vip));
        if (!player.hasPermission("nightcalendar.vip")) {
            out.add(plugin.getConfig().getString("vip-locked", "&8(necesitas VIP)"));
        }
        return out;
    }

    private static java.util.List<String> lore(Player player, Reward reward) {
        return reward.lore().stream().map(line -> Papi.parse(player, line)).toList();
    }

    /** {left} = días que faltan para que se abra ese día. */
    private Object[] withDays(Object[] base, int day, int now, int offset) {
        Object[] out = java.util.Arrays.copyOf(base, base.length + 2);
        out[base.length] = "left";
        out[base.length + 1] = offset > 0 ? "-" : Math.max(0, day - now);
        return out;
    }

    private void claimDay(Holder holder, Player player, int day) {
        YearMonth month = month(holder);
        Object[] pairs = {"day", day, "month", Rewards.monthName(plugin, month.getMonth())};
        switch (state(player, month, day, holder.offset)) {
            case CLAIMED -> text.send(player, "already-claimed", pairs);
            case MISSED -> text.send(player, "missed", pairs);
            case FUTURE -> {
                if (holder.offset > 0) {
                    text.send(player, "preview-only", pairs);
                } else {
                    long left = ChronoUnit.DAYS.between(today.date(), month.atDay(day));
                    text.send(player, "not-yet", "day", day, "left", left);
                }
            }
            case READY -> claimReady(player, month, day);
        }
    }

    /** Reclama el premio de hoy sin abrir el menú (/calendario reclamar). */
    void claimToday(Player player) {
        LocalDate now = today.date();
        YearMonth month = YearMonth.from(now);
        int day = now.getDayOfMonth();
        if (claims.isClaimed(player.getUniqueId(), month, day)) {
            text.send(player, "already-claimed", "day", day, "month", Rewards.monthName(plugin, month.getMonth()));
            return;
        }
        claimReady(player, month, day);
    }

    /** Entrega el premio del día (más VIP y racha). Si no caben los items, no se marca nada. */
    private void claimReady(Player player, YearMonth month, int day) {
        String monthName = Rewards.monthName(plugin, month.getMonth());
        Reward reward = rewards.day(month, day);
        Reward vip = player.hasPermission("nightcalendar.vip") ? rewards.vip(month.getMonth(), day) : null;
        int streak = claims.streak(player.getUniqueId(), today.date()) + 1;
        Reward streakReward = rewards.streak(streak);
        if (!rewards.fits(player, reward, vip, streakReward)) {
            text.send(player, "inventory-full");
            return;
        }
        // Primero se anota y luego se entrega: así no se puede reclamar dos veces.
        claims.claim(player.getUniqueId(), month, day);
        claims.recordBest(player.getUniqueId(), streak);
        rewards.give(player, reward, month, day);
        if (vip != null) {
            rewards.give(player, vip, month, day);
        }
        if (streakReward != null) {
            rewards.give(player, streakReward, month, day);
            text.send(player, "streak", "streak", streak, "name", name(player, streakReward, streak));
            fx.play(player, "sounds.bonus");
        }
        text.send(player, "claimed", "day", day, "month", monthName, "name", name(player, reward, day));
        text.title(player, "title-claimed", "subtitle-claimed", "day", day, "month", monthName,
                "name", name(player, reward, day));
        fx.play(player, "sounds.claim");
        fx.spawn(player.getLocation().add(0, 1, 0), "particles.claim", 30, 0.5, 0.1);
        if (plugin.getConfig().getBoolean("broadcast-claim", false)) {
            text.broadcast("broadcast", "player", player.getName(), "day", day);
        }
    }
    private void claimBonus(Holder holder, Player player) {
        YearMonth month = month(holder);
        Reward bonus = rewards.bonus(month);
        String monthName = Rewards.monthName(plugin, month.getMonth());
        if (bonus == null || holder.offset > 0) {
            return;
        }
        if (claims.isBonusClaimed(player.getUniqueId(), month)) {
            text.send(player, "bonus-already");
            return;
        }
        if (claims.count(player.getUniqueId(), month) < month.lengthOfMonth()) {
            text.send(player, "bonus-locked", "claimed", claims.count(player.getUniqueId(), month),
                    "total", month.lengthOfMonth());
            return;
        }
        if (!rewards.fits(player, bonus)) {
            text.send(player, "inventory-full");
            return;
        }
        claims.claimBonus(player.getUniqueId(), month);
        rewards.give(player, bonus, month, 0);
        text.send(player, "bonus-claimed", "month", monthName, "name", name(player, bonus, 0));
        fx.play(player, "sounds.bonus");
        fx.spawn(player.getLocation().add(0, 1, 0), "particles.claim", 60, 0.7, 0.2);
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
        int length = month(holder).lengthOfMonth();
        if (slot >= FIRST_DAY_SLOT && slot < FIRST_DAY_SLOT + length) {
            claimDay(holder, player, slot - FIRST_DAY_SLOT + 1);
        } else if (slot == BONUS) {
            claimBonus(holder, player);
        } else if (slot == PREVIOUS && holder.offset > 0) {
            // Se vuelve a abrir para cambiar al fondo del otro mes.
            show(player, holder.fancy, holder.offset - 1);
            return;
        } else if (slot == NEXT) {
            show(player, holder.fancy, holder.offset + 1);
            return;
        } else {
            return;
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
