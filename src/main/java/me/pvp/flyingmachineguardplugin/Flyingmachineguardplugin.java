package me.pvp.flyingmachineguardplugin;

import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.event.Listener;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;

import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;

import org.bukkit.event.block.BlockRedstoneEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.TNTPrimeEvent;
import org.bukkit.event.block.NotePlayEvent;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.block.Action;
import org.bukkit.configuration.ConfigurationSection;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.command.PluginCommand;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import java.util.HashMap;
import java.util.UUID;
import java.util.Collections;

public final class Flyingmachineguardplugin extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {

    // true = only block slime/honey flying machines, false = block any piston near water or lava
    private static final boolean ONLY_SLIME_OR_HONEY = true;

    private static final BlockFace[] NEIGHBORS = {
            BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST
    };

    private NamespacedKey wandKey;
    private final List<GoldenAura> goldenAuras = new ArrayList<>();
    private final Map<UUID, Selection> selections = new HashMap<>();

    public static class GoldenAura {
        public String name;
        public String world;
        public int minX;
        public int minY;
        public int minZ;
        public int maxX;
        public int maxY;
        public int maxZ;

        public GoldenAura(String name, String world, int x1, int y1, int z1, int x2, int y2, int z2) {
            this.name = name;
            this.world = world;
            this.minX = Math.min(x1, x2);
            this.minY = Math.min(y1, y2);
            this.minZ = Math.min(z1, z2);
            this.maxX = Math.max(x1, x2);
            this.maxY = Math.max(y1, y2);
            this.maxZ = Math.max(z1, z2);
        }

        public boolean contains(Location loc) {
            if (loc == null || loc.getWorld() == null || !loc.getWorld().getName().equals(world)) {
                return false;
            }
            int x = loc.getBlockX();
            int y = loc.getBlockY();
            int z = loc.getBlockZ();
            return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
        }
    }

    public static class Selection {
        public String world;
        public Location pos1;
        public Location pos2;
    }

    @Override
    public void onEnable() {
        this.wandKey = new NamespacedKey(this, "fmg_wand");
        loadGoldenAuras();

        getServer().getPluginManager().registerEvents(this, this);
        PluginCommand cmd = getCommand("fmg");
        if (cmd != null) {
            cmd.setExecutor(this);
            cmd.setTabCompleter(this);
        }

        // draw Golden_aura box only when player holding wand
        getServer().getScheduler().runTaskTimer(this, () -> {
            for (Player player : getServer().getOnlinePlayers()) {
                boolean holdingWand = isWand(player.getInventory().getItemInMainHand())
                        || isWand(player.getInventory().getItemInOffHand());
                if (!holdingWand) {
                    continue;
                }

                String worldName = player.getWorld().getName();

                for (GoldenAura aura : goldenAuras) {
                    if (!aura.world.equals(worldName)) {
                        continue;
                    }
                    // how far away u can see Golden_aura particles (64 blocks)
                    if (distanceSqToAura(player, aura) <= 64 * 64) {
                        // vertical height of particles around player (-10 down, +16 up)
                        double drawMinY = Math.max(aura.minY, Math.floor(player.getLocation().getY()) - 10);
                        double drawMaxY = Math.min(aura.maxY + 1, Math.floor(player.getLocation().getY()) + 16);
                        if (drawMinY > drawMaxY) {
                            drawMinY = aura.minY;
                            drawMaxY = aura.maxY + 1;
                        }
                        spawnBoxParticles(player, aura.minX, drawMinY, aura.minZ,
                                aura.maxX + 1, drawMaxY, aura.maxZ + 1, true);
                    }
                }

                Selection sel = selections.get(player.getUniqueId());
                if (sel != null && worldName.equals(sel.world)) {
                    if (sel.pos1 != null && sel.pos2 != null) {
                        int x1 = Math.min(sel.pos1.getBlockX(), sel.pos2.getBlockX());
                        int y1 = Math.min(sel.pos1.getBlockY(), sel.pos2.getBlockY());
                        int z1 = Math.min(sel.pos1.getBlockZ(), sel.pos2.getBlockZ());
                        int x2 = Math.max(sel.pos1.getBlockX(), sel.pos2.getBlockX()) + 1;
                        int y2 = Math.max(sel.pos1.getBlockY(), sel.pos2.getBlockY()) + 1;
                        int z2 = Math.max(sel.pos1.getBlockZ(), sel.pos2.getBlockZ()) + 1;
                        spawnBoxParticles(player, x1, y1, z1, x2, y2, z2, false);
                    } else if (sel.pos1 != null) {
                        spawnBoxParticles(player, sel.pos1.getBlockX(), sel.pos1.getBlockY(), sel.pos1.getBlockZ(),
                                sel.pos1.getBlockX() + 1, sel.pos1.getBlockY() + 1, sel.pos1.getBlockZ() + 1, false);
                    }
                }
            }
            // particle refresh speed in ticks (20 ticks = 1 sec)
        }, 5L, 5L);
    }

    @Override
    public void onDisable() {
        saveGoldenAuras();
    }

    private ItemStack createWand() {
        // change wand item here if u want something else ("make sure to change it in isWand too") I was going o add new item like golden_rod but it not my problem
        ItemStack wand = new ItemStack(Material.BLAZE_ROD);
        ItemMeta meta = wand.getItemMeta();
        if (meta != null) {
            // change wand name and color here
            meta.displayName(Component.text("Redstone Guard Wand", NamedTextColor.GOLD));
            meta.getPersistentDataContainer().set(wandKey, PersistentDataType.BYTE, (byte) 1);
            wand.setItemMeta(meta);
        }
        return wand;
    }

    private boolean isWand(ItemStack item) {
        // must match the wand material from createWand
        if (item == null || item.getType() != Material.BLAZE_ROD || !item.hasItemMeta()) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer().has(wandKey, PersistentDataType.BYTE);
    }

    // left click pos1 right click pos2 shift + right click quick save Golden_aura
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Player player = event.getPlayer();
        if (!isWand(player.getInventory().getItemInMainHand())) {
            return;
        }
        Block clicked = event.getClickedBlock();
        if (clicked == null) {
            return;
        }

        event.setCancelled(true);
        Selection sel = selections.computeIfAbsent(player.getUniqueId(), k -> new Selection());
        String worldName = clicked.getWorld().getName();

        if (event.getAction() == Action.LEFT_CLICK_BLOCK) {
            sel.world = worldName;
            sel.pos1 = clicked.getLocation();
            player.sendMessage(Component.text("[FMG] Pos1 set: " + formatLoc(sel.pos1), NamedTextColor.GREEN));
        } else if (event.getAction() == Action.RIGHT_CLICK_BLOCK) {
            if (player.isSneaking() && sel.pos1 != null && sel.pos2 != null && worldName.equals(sel.world)) {
                String autoName = "Golden_aura_" + (goldenAuras.size() + 1);
                // if pos1 and pos2 are on same y protect full height from bedrock to sky (change y1/y2 for custom height)
                boolean fullHeight = sel.pos1.getBlockY() == sel.pos2.getBlockY();
                int y1 = fullHeight ? clicked.getWorld().getMinHeight() : sel.pos1.getBlockY();
                int y2 = fullHeight ? clicked.getWorld().getMaxHeight() - 1 : sel.pos2.getBlockY();

                goldenAuras.add(new GoldenAura(autoName, worldName,
                        sel.pos1.getBlockX(), y1, sel.pos1.getBlockZ(),
                        sel.pos2.getBlockX(), y2, sel.pos2.getBlockZ()));
                saveGoldenAuras();
                player.sendMessage(Component.text("[FMG] Golden_aura saved: " + autoName
                        + (fullHeight ? " (full height)" : ""), NamedTextColor.GOLD));
            } else {
                sel.world = worldName;
                sel.pos2 = clicked.getLocation();
                player.sendMessage(Component.text("[FMG] Pos2 set: " + formatLoc(sel.pos2)
                        + " (Shift+RightClick or /fmg addfull <name>)", NamedTextColor.AQUA));
            }
        }
    }

    // kill redstone signal inside Golden_aura
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRedstone(BlockRedstoneEvent event) {
        if (isProtected(event.getBlock().getLocation())) {
            event.setNewCurrent(0);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDispense(BlockDispenseEvent event) {
        if (isProtected(event.getBlock().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTntPrime(TNTPrimeEvent event) {
        if (event.getCause() == TNTPrimeEvent.PrimeCause.REDSTONE && isProtected(event.getBlock().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onNotePlay(NotePlayEvent event) {
        if (isProtected(event.getBlock().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        if (!canPistonMove(event.getBlock(), event.getBlocks(), true)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        if (!canPistonMove(event.getBlock(), event.getBlocks(), false)) {
            event.setCancelled(true);
        }
    }

    private boolean canPistonMove(Block piston, List<Block> blocks, boolean extending) {
        if (piston == null || isProtected(piston.getLocation())) {
            return false;
        }

        BlockData pistonData = piston.getBlockData();
        BlockFace facing = (pistonData instanceof Directional) ? ((Directional) pistonData).getFacing() : BlockFace.NORTH;
        BlockFace moveDir = extending ? facing : facing.getOppositeFace();

        // dont let piston push into Golden_aura
        if (blocks != null && !blocks.isEmpty()) {
            for (Block block : blocks) {
                if (isProtected(block.getLocation()) || isProtected(block.getRelative(moveDir).getLocation())) {
                    return false;
                }
            }
        }

        if (ONLY_SLIME_OR_HONEY && !containsSlimeOrHoney(blocks)) {
            return true;
        }

        // stop if piston or moved blocks touch water or lava
        if (touchesWaterOrLava(piston)) {
            return false;
        }
        if (blocks != null && !blocks.isEmpty()) {
            for (Block block : blocks) {
                if (touchesWaterOrLava(block) || isWaterOrLava(block.getRelative(moveDir))) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean containsSlimeOrHoney(List<Block> blocks) {
        if (blocks == null || blocks.isEmpty()) {
            return false;
        }
        for (Block block : blocks) {
            Material type = block.getType();
            if (type == Material.SLIME_BLOCK || type == Material.HONEY_BLOCK) {
                return true;
            }
        }
        return false;
    }

    private boolean touchesWaterOrLava(Block block) {
        if (isWaterOrLava(block)) {
            return true;
        }
        for (BlockFace face : NEIGHBORS) {
            if (isWaterOrLava(block.getRelative(face))) {
                return true;
            }
        }
        return false;
    }

    // check liquid, kelp, seagrass, bubble column and waterlogged blocks
    private boolean isWaterOrLava(Block block) {
        if (block == null) {
            return false;
        }
        if (block.isLiquid()) {
            return true;
        }
        Material type = block.getType();
        if (type == Material.BUBBLE_COLUMN
                || type == Material.KELP || type == Material.KELP_PLANT
                || type == Material.SEAGRASS || type == Material.TALL_SEAGRASS) {
            return true;
        }
        BlockData blockData = block.getBlockData();
        return blockData instanceof Waterlogged && ((Waterlogged) blockData).isWaterlogged();
    }

    private boolean isProtected(Location loc) {
        if (loc == null) {
            return false;
        }
        for (GoldenAura aura : goldenAuras) {
            if (aura.contains(loc)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage(Component.text("Usage: /fmg <wand | add <name> | addfull <name> | remove <name> | list>", NamedTextColor.YELLOW));
            return true;
        }

        String sub = args[0].toLowerCase();
        if (sub.equals("wand")) {
            if (!(sender instanceof Player)) {
                return true;
            }
            Player player = (Player) sender;
            player.getInventory().addItem(createWand());
            player.sendMessage(Component.text("[FMG] You got the Redstone Guard Wand.", NamedTextColor.GREEN));
            return true;
        }

        if (sub.equals("add") || sub.equals("addfull")) {
            if (!(sender instanceof Player)) {
                return true;
            }
            Player player = (Player) sender;
            if (args.length < 2) {
                player.sendMessage(Component.text("[FMG] Please enter Golden_aura name!", NamedTextColor.RED));
                return true;
            }
            Selection sel = selections.get(player.getUniqueId());
            if (sel == null || sel.pos1 == null || sel.pos2 == null) {
                player.sendMessage(Component.text("[FMG] Select pos1 and pos2 with wand first!", NamedTextColor.RED));
                return true;
            }

            String name = args[1];
            // addfull sets height from min world height to max world height (edit y1/y2 here for custom height)
            boolean full = sub.equals("addfull");
            int y1 = full ? player.getWorld().getMinHeight() : sel.pos1.getBlockY();
            int y2 = full ? player.getWorld().getMaxHeight() - 1 : sel.pos2.getBlockY();

            goldenAuras.removeIf(aura -> aura.name.equalsIgnoreCase(name));
            goldenAuras.add(new GoldenAura(name, sel.world,
                    sel.pos1.getBlockX(), y1, sel.pos1.getBlockZ(),
                    sel.pos2.getBlockX(), y2, sel.pos2.getBlockZ()));
            saveGoldenAuras();
            player.sendMessage(Component.text("[FMG] Saved Golden_aura: " + name + (full ? " (full height)" : ""), NamedTextColor.GREEN));
            return true;
        }

        if (sub.equals("remove")) {
            if (args.length < 2) {
                sender.sendMessage(Component.text("[FMG] Please enter Golden_aura name!", NamedTextColor.RED));
                return true;
            }
            boolean removed = goldenAuras.removeIf(aura -> aura.name.equalsIgnoreCase(args[1]));
            if (removed) {
                saveGoldenAuras();
            }
            sender.sendMessage(Component.text(removed ? "[FMG] Golden_aura removed: " + args[1] : "[FMG] Golden_aura not found.",
                    removed ? NamedTextColor.GREEN : NamedTextColor.RED));
            return true;
        }

        if (sub.equals("list")) {
            if (goldenAuras.isEmpty()) {
                sender.sendMessage(Component.text("[FMG] No Golden_aura saved yet.", NamedTextColor.YELLOW));
            } else {
                for (GoldenAura aura : goldenAuras) {
                    sender.sendMessage(Component.text("- " + aura.name + " [" + aura.world + "] ("
                            + aura.minX + "," + aura.minY + "," + aura.minZ + " -> "
                            + aura.maxX + "," + aura.maxY + "," + aura.maxZ + ")", NamedTextColor.AQUA));
                }
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return List.of("wand", "add", "addfull", "remove", "list");
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("remove")) {
            List<String> names = new ArrayList<>();
            for (GoldenAura aura : goldenAuras) {
                names.add(aura.name);
            }
            return names;
        }
        return Collections.emptyList();
    }

    private void spawnBoxParticles(Player player, double minX, double minY, double minZ,
                                   double maxX, double maxY, double maxZ, boolean isSavedAura) {
        // particle type/color: FLAME for saved Golden_aura, END_ROD for temp selection ( make it gooooold plz I didn't find how and i am some lazy to search more :D)
        Particle particle = isSavedAura ? Particle.FLAME : Particle.END_ROD;
        // particle density (smaller number = more particles, bigger number = less particles) 🌟🔥🟨 ⚡
        double step = ((maxX - minX) + (maxY - minY) + (maxZ - minZ) > 120) ? 2.0 : 0.75;

        for (double x = minX; x <= maxX; x += step) {
            player.spawnParticle(particle, x, minY, minZ, 1, 0, 0, 0, 0);
            player.spawnParticle(particle, x, maxY, minZ, 1, 0, 0, 0, 0);
            player.spawnParticle(particle, x, minY, maxZ, 1, 0, 0, 0, 0);
            player.spawnParticle(particle, x, maxY, maxZ, 1, 0, 0, 0, 0);
        }
        for (double y = minY; y <= maxY; y += step) {
            player.spawnParticle(particle, minX, y, minZ, 1, 0, 0, 0, 0);
            player.spawnParticle(particle, maxX, y, minZ, 1, 0, 0, 0, 0);
            player.spawnParticle(particle, minX, y, maxZ, 1, 0, 0, 0, 0);
            player.spawnParticle(particle, maxX, y, maxZ, 1, 0, 0, 0, 0);
        }
        for (double z = minZ; z <= maxZ; z += step) {
            player.spawnParticle(particle, minX, minY, z, 1, 0, 0, 0, 0);
            player.spawnParticle(particle, maxX, minY, z, 1, 0, 0, 0, 0);
            player.spawnParticle(particle, minX, maxY, z, 1, 0, 0, 0, 0);
            player.spawnParticle(particle, maxX, maxY, z, 1, 0, 0, 0, 0);
        }
    }

    private double distanceSqToAura(Player player, GoldenAura aura) {
        Location loc = player.getLocation();
        double cx = Math.max(aura.minX, Math.min(loc.getX(), aura.maxX + 1));
        double cy = Math.max(aura.minY, Math.min(loc.getY(), aura.maxY + 1));
        double cz = Math.max(aura.minZ, Math.min(loc.getZ(), aura.maxZ + 1));
        double dx = loc.getX() - cx;
        double dy = loc.getY() - cy;
        double dz = loc.getZ() - cz;
        return dx * dx + dy * dy + dz * dz;
    }

    private String formatLoc(Location loc) {
        return loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ();
    }

    private void loadGoldenAuras() {
        goldenAuras.clear();
        ConfigurationSection sec = getConfig().getConfigurationSection("Golden_aura");
        if (sec == null) {
            return;
        }
        for (String key : sec.getKeys(false)) {
            String world = sec.getString(key + ".world");
            if (world == null) {
                continue;
            }
            goldenAuras.add(new GoldenAura(
                    key, world,
                    sec.getInt(key + ".minX"), sec.getInt(key + ".minY"), sec.getInt(key + ".minZ"),
                    sec.getInt(key + ".maxX"), sec.getInt(key + ".maxY"), sec.getInt(key + ".maxZ")
            ));
        }
    }

    private void saveGoldenAuras() {
        getConfig().set("Golden_aura", null);
        for (GoldenAura aura : goldenAuras) {
            String path = "Golden_aura." + aura.name;
            getConfig().set(path + ".world", aura.world);
            getConfig().set(path + ".minX", aura.minX);
            getConfig().set(path + ".minY", aura.minY);
            getConfig().set(path + ".minZ", aura.minZ);
            getConfig().set(path + ".maxX", aura.maxX);
            getConfig().set(path + ".maxY", aura.maxY);
            getConfig().set(path + ".maxZ", aura.maxZ);
        }
        saveConfig();
    }
}

///////not my code :) (think for AntiFlood team for helping me)
