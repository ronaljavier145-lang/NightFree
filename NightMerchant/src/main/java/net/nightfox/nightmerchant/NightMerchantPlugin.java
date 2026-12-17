package net.nightfox.nightmerchant;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.entity.WanderingTrader;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public final class NightMerchantPlugin extends JavaPlugin implements Listener {

    private Text text;
    private WanderingTrader trader;
    private Location spot;
    private boolean arriving;
    private int secondsLeft;
    private int sinceLast;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        text = new Text(this);
        getServer().getPluginManager().registerEvents(this, this);
        Bukkit.getScheduler().runTaskTimer(this, this::tick, 20L, 20L);
    }

    @Override
    public void onDisable() {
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

    private void tick() {
        if (trader != null) {
            secondsLeft--;
            if (secondsLeft <= 0 || !trader.isValid()) {
                leave();
                text.broadcast("left");
                return;
            }
            if (secondsLeft == 60) {
                text.broadcast("leaving");
            }
            updateName();
            trader.getWorld().spawnParticle(Particle.WITCH, trader.getLocation().add(0, 1, 0), 4, 0.4, 0.7, 0.4, 0);
            return;
        }
        int every = getConfig().getInt("every-minutes", 45) * 60;
        if (every > 0 && !arriving && ++sinceLast >= every && !Bukkit.getOnlinePlayers().isEmpty()) {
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
        List<MerchantRecipe> recipes = recipes();
        if (recipes.isEmpty()) {
            getLogger().warning("No hay ofertas válidas en config.yml.");
            sinceLast = 0;
            return;
        }
        arriving = true;
        sinceLast = 0;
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
            int minutes = Math.max(1, getConfig().getInt("stays-minutes", 5));
            secondsLeft = minutes * 60;
            trader = world.spawn(target, WanderingTrader.class, t -> {
                t.setAI(false);
                t.setInvulnerable(true);
                t.setSilent(true);
                t.setPersistent(false);
                t.setRemoveWhenFarAway(false);
                t.setCollidable(false);
                t.setGlowing(true);
                t.setDespawnDelay(0);
                t.setRecipes(recipes);
                t.setCustomNameVisible(true);
            });
            updateName();
            world.playSound(target, Sound.ENTITY_EVOKER_PREPARE_SUMMON, 2f, 1.2f);
            world.spawnParticle(Particle.PORTAL, target.clone().add(0, 1, 0), 120, 0.5, 1, 0.5, 0.4);
            text.broadcast("arrived", "x", target.getBlockX(), "y", target.getBlockY(), "z", target.getBlockZ(),
                    "minutes", minutes);
        });
    }

    private void leave() {
        arriving = false;
        if (trader != null) {
            if (trader.getTrader() != null) {
                trader.getTrader().closeInventory();
            }
            trader.getWorld().spawnParticle(Particle.PORTAL, trader.getLocation().add(0, 1, 0), 80, 0.5, 1, 0.5, 0.4);
            trader.remove();
            trader = null;
        }
        if (spot != null) {
            spot.getWorld().removePluginChunkTicket(spot.getBlockX() >> 4, spot.getBlockZ() >> 4, this);
            spot = null;
        }
        sinceLast = 0;
    }

    private List<MerchantRecipe> recipes() {
        List<MerchantRecipe> out = new ArrayList<>();
        ConfigurationSection offers = getConfig().getConfigurationSection("offers");
        if (offers == null) {
            return out;
        }
        List<String> keys = new ArrayList<>(offers.getKeys(false));
        Collections.shuffle(keys);
        int wanted = Math.max(1, getConfig().getInt("offers-per-visit", 5));
        for (String key : keys) {
            if (out.size() >= wanted) {
                break;
            }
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

    @EventHandler
    public void onDamage(EntityDamageEvent event) {
        if (trader != null && event.getEntity().equals(trader)) {
            event.setCancelled(true);
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "where" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("where")) {
            if (trader == null) {
                text.send(sender, "none");
            } else {
                text.send(sender, "where", "x", spot.getBlockX(), "y", spot.getBlockY(), "z", spot.getBlockZ(),
                        "time", clock());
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
                ? List.of("where", "start", "aqui", "stop", "setspot", "reload") : List.of("where");
        return options.stream().filter(o -> o.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
    }
}
