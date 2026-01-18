package com.example.vanillasurvival;

import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Campfire;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

public class VanillaSurvivalAidPlugin extends JavaPlugin {
    private static final int TICKS_PER_DAY = 24000;

    private int actionbarTaskId = -1;
    private int campfireTaskId = -1;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        startTasks();
    }

    @Override
    public void onDisable() {
        if (actionbarTaskId != -1) {
            Bukkit.getScheduler().cancelTask(actionbarTaskId);
        }
        if (campfireTaskId != -1) {
            Bukkit.getScheduler().cancelTask(campfireTaskId);
        }
    }

    private void startTasks() {
        boolean compassEnabled = getConfig().getBoolean("compass_actionbar.enabled", true);
        boolean clockEnabled = getConfig().getBoolean("clock_actionbar.enabled", true);
        int actionbarInterval = Math.max(10, getConfig().getInt("compass_actionbar.update_ticks", 20));
        int clockInterval = Math.max(10, getConfig().getInt("clock_actionbar.update_ticks", 20));
        int combinedInterval = Math.min(actionbarInterval, clockInterval);

        if (compassEnabled || clockEnabled) {
            actionbarTaskId = Bukkit.getScheduler().scheduleSyncRepeatingTask(
                this,
                this::runActionbarTick,
                20L,
                combinedInterval
            );
        }

        if (getConfig().getBoolean("campfire_comfort.enabled", true)) {
            int interval = Math.max(40, getConfig().getInt("campfire_comfort.interval_ticks", 100));
            campfireTaskId = Bukkit.getScheduler().scheduleSyncRepeatingTask(
                this,
                this::runCampfireTick,
                60L,
                interval
            );
        }
    }

    private void runActionbarTick() {
        boolean compassEnabled = getConfig().getBoolean("compass_actionbar.enabled", true);
        boolean compassBiome = getConfig().getBoolean("compass_actionbar.show_biome", true);
        boolean clockEnabled = getConfig().getBoolean("clock_actionbar.enabled", true);

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.isOnline() || player.isDead()) {
                continue;
            }

            ItemStack mainHand = player.getInventory().getItemInMainHand();
            ItemStack offHand = player.getInventory().getItemInOffHand();

            boolean holdsCompass = compassEnabled && (isCompass(mainHand) || isCompass(offHand));
            boolean holdsClock = clockEnabled && (isClock(mainHand) || isClock(offHand));

            if (holdsCompass) {
                player.sendActionBar(buildCompassActionbar(player, compassBiome));
            } else if (holdsClock) {
                player.sendActionBar(buildClockActionbar(player));
            }
        }
    }

    private void runCampfireTick() {
        int radius = Math.max(2, getConfig().getInt("campfire_comfort.radius", 5));
        float saturationGain = (float) getConfig().getDouble("campfire_comfort.saturation_gain", 0.5D);
        boolean requireNightOrStorm = getConfig().getBoolean("campfire_comfort.require_night_or_storm", true);
        boolean requireNotSprinting = getConfig().getBoolean("campfire_comfort.require_not_sprinting", true);

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.isOnline() || player.isDead()) {
                continue;
            }

            if (requireNotSprinting && player.isSprinting()) {
                continue;
            }

            if (!player.isOnGround()) {
                continue;
            }

            World world = player.getWorld();
            if (requireNightOrStorm && isDaytimeAndClear(world)) {
                continue;
            }

            if (!isNearLitCampfire(player.getLocation(), radius)) {
                continue;
            }

            float saturation = player.getSaturation();
            int foodLevel = player.getFoodLevel();
            float maxSaturation = foodLevel;

            if (saturation < maxSaturation) {
                player.setSaturation(Math.min(maxSaturation, saturation + saturationGain));
            }
        }
    }

    private boolean isCompass(ItemStack stack) {
        return stack != null && stack.getType() == Material.COMPASS;
    }

    private boolean isClock(ItemStack stack) {
        return stack != null && stack.getType() == Material.CLOCK;
    }

    private Component buildCompassActionbar(Player player, boolean showBiome) {
        String direction = getCardinalDirection(player.getLocation().getYaw());
        Component base = Component.text("🧭 " + direction, NamedTextColor.GOLD);

        if (!showBiome) {
            return base;
        }

        String biomeName = formatBiomeName(player.getLocation().getBlock().getBiome().name());
        return base.append(Component.text(" • " + biomeName, NamedTextColor.GREEN));
    }

    private Component buildClockActionbar(Player player) {
        World world = player.getWorld();
        long time = world.getTime();
        String timeString = formatTime(time);
        String period = world.isDayTime() ? "Day" : "Night";
        String weather = world.isThundering() ? "Storm" : (world.hasStorm() ? "Rain" : "Clear");

        return Component.text("🕒 " + timeString, NamedTextColor.YELLOW)
            .append(Component.text(" • " + period, NamedTextColor.GRAY))
            .append(Component.text(" • " + weather, NamedTextColor.AQUA));
    }

    private String getCardinalDirection(float yaw) {
        float rotation = (yaw % 360 + 360) % 360;
        int index = Math.round(rotation / 45f) & 7;
        return switch (index) {
            case 0 -> "South";
            case 1 -> "South West";
            case 2 -> "West";
            case 3 -> "North West";
            case 4 -> "North";
            case 5 -> "North East";
            case 6 -> "East";
            case 7 -> "South East";
            default -> "South";
        };
    }

    private String formatBiomeName(String biomeKey) {
        String[] parts = biomeKey.toLowerCase(Locale.ROOT).split("_");
        StringBuilder builder = new StringBuilder();
        for (String part : parts) {
            if (part.isBlank()) {
                continue;
            }
            if (!builder.isEmpty()) {
                builder.append(' ');
            }
            builder.append(part.substring(0, 1).toUpperCase(Locale.ROOT))
                .append(part.substring(1));
        }
        return builder.toString();
    }

    private String formatTime(long time) {
        long ticks = (time % TICKS_PER_DAY + TICKS_PER_DAY) % TICKS_PER_DAY;
        long totalMinutes = (ticks * 60) / 1000;
        long hours = (totalMinutes / 60 + 6) % 24;
        long minutes = totalMinutes % 60;
        return String.format(Locale.ROOT, "%02d:%02d", hours, minutes);
    }

    private boolean isDaytimeAndClear(World world) {
        return world.isDayTime() && !world.hasStorm() && !world.isThundering();
    }

    private boolean isNearLitCampfire(Location location, int radius) {
        World world = location.getWorld();
        if (world == null) {
            return false;
        }

        int centerX = location.getBlockX();
        int centerY = location.getBlockY();
        int centerZ = location.getBlockZ();

        int radiusSquared = radius * radius;
        for (int x = -radius; x <= radius; x++) {
            for (int y = -radius; y <= radius; y++) {
                for (int z = -radius; z <= radius; z++) {
                    if (x * x + y * y + z * z > radiusSquared) {
                        continue;
                    }
                    Block block = world.getBlockAt(centerX + x, centerY + y, centerZ + z);
                    if (block.getType() != Material.CAMPFIRE && block.getType() != Material.SOUL_CAMPFIRE) {
                        continue;
                    }
                    BlockData data = block.getBlockData();
                    if (data instanceof Campfire campfire && campfire.isLit()) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}
