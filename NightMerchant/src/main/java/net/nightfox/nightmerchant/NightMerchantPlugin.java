package net.nightfox.nightmerchant;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.AbstractVillager;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.entity.WanderingTrader;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class NightMerchantPlugin extends JavaPlugin implements Listener {

    private Text text;
    private Fx fx;
    private Schedule schedule;
    private OfferEditor editor;
    private AbstractVillager trader;
    private Location spot;
    private boolean arriving;
    private boolean spawning;
    private int secondsLeft;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        text = new Text(this);
        fx = new Fx(this);
        schedule = new Schedule(this);
        editor = new OfferEditor(this, this::defaultRecipes);
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(editor, this);
        Bukkit.getScheduler().runTaskTimer(this, this::second, 20L, 20L);
    }

    @Override
    public void onDisable() {
        editor.closeAll();
        leave();
    }

    private File spotFile() {
        return new File(getDataFolder(), "spot.yml");
    }

    private Location savedSpot() {
        Location saved = YamlConfiguration.loadConfiguration(spotFile()).getLocation("spot");
        if (saved != null && saved.getWorld() != null) {
            return saved;
        }
        return Bukkit.getWorlds().get(0).getSpawnLocation().toCenterLocation().add(0, -0.5, 0);
    }

    private void second() {
        if (trader != null) {
            secondsLeft--;
            if (secondsLeft <= 0 || !trader.isValid()) {
                leave();
                text.broadcast("left");
                return;
            }
            if (secondsLeft == getConfig().getInt("leaving-warning-seconds")) {
                text.broadcast("leaving", "seconds", secondsLeft);
            }
            updateName();
            fx.spawn(trader.getLocation().add(0, 1, 0), "particles.idle", 4, 0.4, 0);
            return;
        }
        if (!arriving && schedule.due() && Bukkit.getOnlinePlayers().size() >= getConfig().getInt("min-players")) {
            arrive(savedSpot());
        }
    }

    private String clock() {
        return String.format("%d:%02d", secondsLeft / 60, secondsLeft % 60);
    }

    private void updateName() {
        trader.customName(Text.of(Text.fill(getConfig().getString("name", "Mercader"), "time", clock())));
    }

    private void arrive(Location target) {
        List<MerchantRecipe> recipes = editor.pick(Math.max(1, getConfig().getInt("offers-per-visit")));
        schedule.reset();
        if (recipes.isEmpty()) {
            getLogger().warning("No hay ofertas. Añade alguna con /mercader ofertas.");
            return;
        }
        arriving = true;
        World world = target.getWorld();
        int cx = target.getBlockX() >> 4;
        int cz = target.getBlockZ() >> 4;
        world.getChunkAtAsync(cx, cz).thenAccept(chunk -> {
            if (!arriving) {
                return;
            }
            arriving = false;
            world.addPluginChunkTicket(cx, cz, this);
            spot = target;
            int minutes = Math.max(1, getConfig().getInt("stays-minutes"));
            secondsLeft = minutes * 60;
            boolean villager = getConfig().getString("entity", "").equalsIgnoreCase("VILLAGER");
            spawning = true;
            AbstractVillager spawned = villager
                    ? world.spawn(target, Villager.class, v -> prepare(v, recipes))
                    : world.spawn(target, WanderingTrader.class, v -> prepare(v, recipes));
            spawning = false;
            if (!spawned.isValid()) {
                getLogger().warning("Otro plugin impidió que apareciera el mercader en " + target.toVector());
                leave();
                return;
            }
            trader = spawned;
            updateName();
            fx.play(target, "sounds.arrive");
            fx.spawn(target.clone().add(0, 1, 0), "particles.arrive", 120, 0.5, 0.4);
            text.broadcast("arrived", "x", target.getBlockX(), "y", target.getBlockY(), "z", target.getBlockZ(),
                    "minutes", minutes);
        });
    }

    private void prepare(AbstractVillager v, List<MerchantRecipe> recipes) {
        v.setAI(false);
        v.setInvulnerable(true);
        v.setSilent(getConfig().getBoolean("silent"));
        v.setPersistent(false);
        v.setRemoveWhenFarAway(false);
        v.setCollidable(false);
        v.setGlowing(getConfig().getBoolean("glow"));
        if (v instanceof WanderingTrader w) {
            w.setDespawnDelay(0);
        }
        v.setRecipes(recipes);
        v.setCustomNameVisible(true);
    }

    private void leave() {        arriving = false;
        if (trader != null) {
            HumanEntity customer = trader.getTrader();
            if (customer != null) {
                customer.closeInventory();
            }
            fx.spawn(trader.getLocation().add(0, 1, 0), "particles.leave", 80, 0.5, 0.4);
            fx.play(trader.getLocation(), "sounds.leave");
            trader.remove();
            trader = null;
        }
        if (spot != null) {
            spot.getWorld().removePluginChunkTicket(spot.getBlockX() >> 4, spot.getBlockZ() >> 4, this);
            spot = null;
        }
        schedule.reset();
    }

    // ---------- Ofertas iniciales (solo la primera vez) ----------

    private List<MerchantRecipe> defaultRecipes() {
        List<MerchantRecipe> out = new ArrayList<>();
        ConfigurationSection offers = getConfig().getConfigurationSection("offers");
        if (offers == null) {
            return out;
        }
        for (String key : offers.getKeys(false)) {
            ConfigurationSection o = offers.getConfigurationSection(key);
            if (o == null) {
                continue;
            }
            ItemStack result = stack(o.getString("item"));
            ItemStack price = stack(o.getString("price"));
            if (result == null || price == null) {
                getLogger().warning("offers." + key + ": falta price o item válido.");
                continue;
            }
            decorate(result, o.getString("name"), o.getStringList("enchants"), key);
            MerchantRecipe recipe = new MerchantRecipe(result, 0, Math.max(1, o.getInt("uses", 3)), false);
            recipe.addIngredient(price);
            ItemStack second = stack(o.getString("price2"));
            if (second != null) {
                recipe.addIngredient(second);
            }
            out.add(recipe);
        }
        return out;
    }

    private static ItemStack stack(String spec) {
        if (spec == null) {
            return null;
        }
        String[] parts = spec.split(":");
        Material material = Material.matchMaterial(parts[0].trim().toUpperCase(Locale.ROOT));
        if (material == null || !material.isItem() || material.isAir()) {
            return null;
        }
        int amount = 1;
        if (parts.length > 1) {
            try {
                amount = Integer.parseInt(parts[1].trim());
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return new ItemStack(material, Math.max(1, Math.min(amount, material.getMaxStackSize())));
    }

    private void decorate(ItemStack stack, String name, List<String> enchants, String key) {
        ItemMeta meta = stack.getItemMeta();
        if (name != null) {
            meta.displayName(Text.of(name));
        }
        for (String line : enchants) {
            String[] parts = line.split(":");
            Enchantment enchantment = RegistryAccess.registryAccess().getRegistry(RegistryKey.ENCHANTMENT)
                    .get(NamespacedKey.minecraft(parts[0].toLowerCase(Locale.ROOT)));
            int level = 1;
            try {
                level = parts.length > 1 ? Integer.parseInt(parts[1]) : 1;
            } catch (NumberFormatException e) {
                getLogger().warning("offers." + key + ": nivel no válido: " + line);
            }
            if (enchantment == null) {
                getLogger().warning("offers." + key + ": encantamiento desconocido: " + line);
            } else if (meta instanceof EnchantmentStorageMeta book) {
                book.addStoredEnchant(enchantment, level, true);
            } else {
                meta.addEnchant(enchantment, level, true);
            }
        }
        stack.setItemMeta(meta);
    }

    // ---------- Eventos ----------

    /** Las zonas protegidas (WorldGuard) bloquean criaturas: se permite solo la nuestra. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSpawn(CreatureSpawnEvent event) {
        EntityType type = event.getEntityType();
        if (spawning && (type == EntityType.WANDERING_TRADER || type == EntityType.VILLAGER)) {
            event.setCancelled(false);
        }
    }

    private boolean isTrader(Entity entity) {
        return trader != null && entity.equals(trader);
    }

    /** Se abre la tienda aquí para que funcione también dentro de zonas protegidas. */
    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEntityEvent event) {
        if (!isTrader(event.getRightClicked())) {
            return;
        }
        event.setCancelled(true);
        if (event.getHand() == EquipmentSlot.HAND && event.getPlayer().getGameMode() != GameMode.SPECTATOR) {
            event.getPlayer().openMerchant(trader, true);
            fx.play(event.getPlayer(), "sounds.open");
        }
    }

    @EventHandler
    public void onDamage(EntityDamageEvent event) {
        if (isTrader(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    // ---------- Comandos ----------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "where" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("where")) {
            if (trader != null) {
                text.send(sender, "where", "x", spot.getBlockX(), "y", spot.getBlockY(), "z", spot.getBlockZ(),
                        "time", clock());
            } else {
                String next = schedule.next();
                text.send(sender, next == null ? "none" : "next", "time", next);
            }
            return true;
        }
        if (!sender.hasPermission("nightmerchant.admin")) {
            text.send(sender, "no-permission");
            return true;
        }
        switch (sub) {
            case "start", "aqui" -> {
                if (trader != null || arriving) {
                    text.send(sender, "running");
                } else if (sub.equals("start")) {
                    arrive(savedSpot());
                } else if (sender instanceof Player p) {
                    arrive(p.getLocation());
                } else {
                    text.send(sender, "player-only");
                }
            }
            case "ofertas" -> {
                if (sender instanceof Player p) {
                    editor.openList(p);
                } else {
                    text.send(sender, "player-only");
                }
            }
            case "stop" -> {
                leave();
                text.send(sender, "left");
            }
            case "setspot" -> {
                if (!(sender instanceof Player p)) {
                    text.send(sender, "player-only");
                    return true;
                }
                YamlConfiguration yaml = new YamlConfiguration();
                yaml.set("spot", p.getLocation());
                try {
                    yaml.save(spotFile());
                    text.send(sender, "spot-set");
                } catch (IOException e) {
                    getLogger().severe("No se pudo guardar spot.yml: " + e.getMessage());
                }
            }
            case "reload" -> {
                reloadConfig();
                text.send(sender, "reloaded");
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) {
            return List.of();
        }
        List<String> options = sender.hasPermission("nightmerchant.admin")
                ? List.of("where", "start", "aqui", "stop", "setspot", "ofertas", "reload") : List.of("where");
        return options.stream().filter(o -> o.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
    }
}
