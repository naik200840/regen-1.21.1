package com.example.regen;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Small user-editable configuration stored in config/regen.properties. */
public final class RegenConfig {
    public static boolean PVP_ENABLED = true;

    // Фактор регенерации и поведение после смерти.
    public static String DEATH_MODE = "save"; // save, normal, delayed, full
    public static int DEATH_COOLDOWN_SECONDS = 60;
    public static int DELAYED_RECOVERY_SECONDS = 10;
    public static float DELAYED_RECOVERY_HEALTH = 2.0F;
    public static int IDLE_ACCELERATION_START_SECONDS = 2;
    public static int IDLE_ACCELERATION_MAX_SECONDS = 4;

    public static float BLADE_LIMB_MIN = 3.0F, BLADE_LIMB_CHANCE = 0.32F;
    public static float BLADE_WOUND_MIN = 1.0F, BLADE_WOUND_CHANCE = 0.72F;
    public static float AXE_LIMB_MIN = 2.5F, AXE_LIMB_CHANCE = 0.45F;
    public static float AXE_WOUND_MIN = 1.0F, AXE_WOUND_CHANCE = 0.82F;
    public static float RANGED_LIMB_MIN = 4.0F, RANGED_LIMB_CHANCE = 0.22F;
    public static float RANGED_WOUND_MIN = 1.0F, RANGED_WOUND_CHANCE = 0.58F;
    public static float UNARMED_LIMB_MIN = 5.0F, UNARMED_LIMB_CHANCE = 0.10F;
    public static float UNARMED_WOUND_MIN = 1.0F, UNARMED_WOUND_CHANCE = 0.38F;

    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("regen.properties");

    private RegenConfig() {}

    public static void load() {
        Properties p = new Properties();
        if (Files.exists(FILE)) {
            try (Reader reader = Files.newBufferedReader(FILE)) {
                p.load(reader);
            } catch (IOException e) {
                Regen.LOGGER.warn("Could not read Regen config", e);
            }
        }

        PVP_ENABLED = bool(p, "pvp.enabled", true);
        DEATH_MODE = text(p, "regeneration.death_mode", "save");
        if (!DEATH_MODE.equals("save") && !DEATH_MODE.equals("normal")
                && !DEATH_MODE.equals("delayed") && !DEATH_MODE.equals("full")) {
            DEATH_MODE = "save";
        }
        DEATH_COOLDOWN_SECONDS = integer(p, "regeneration.death_cooldown_seconds", 60, 0, 3600);
        DELAYED_RECOVERY_SECONDS = integer(p, "regeneration.delayed_recovery_seconds", 10, 1, 120);
        DELAYED_RECOVERY_HEALTH = number(p, "regeneration.delayed_recovery_health", 2.0F, 1.0F, 20.0F);
        IDLE_ACCELERATION_START_SECONDS = integer(p, "regeneration.idle_acceleration_start_seconds", 2, 1, 120);
        IDLE_ACCELERATION_MAX_SECONDS = integer(p, "regeneration.idle_acceleration_max_seconds", 4, 2, 300);
        BLADE_LIMB_MIN = number(p, "pvp.blade.limb_min_damage", 3.0F, 0.0F, 40.0F);
        BLADE_LIMB_CHANCE = number(p, "pvp.blade.limb_chance", 0.32F, 0.0F, 1.0F);
        BLADE_WOUND_MIN = number(p, "pvp.blade.wound_min_damage", 1.0F, 0.0F, 40.0F);
        BLADE_WOUND_CHANCE = number(p, "pvp.blade.wound_chance", 0.72F, 0.0F, 1.0F);
        AXE_LIMB_MIN = number(p, "pvp.axe.limb_min_damage", 2.5F, 0.0F, 40.0F);
        AXE_LIMB_CHANCE = number(p, "pvp.axe.limb_chance", 0.45F, 0.0F, 1.0F);
        AXE_WOUND_MIN = number(p, "pvp.axe.wound_min_damage", 1.0F, 0.0F, 40.0F);
        AXE_WOUND_CHANCE = number(p, "pvp.axe.wound_chance", 0.82F, 0.0F, 1.0F);
        RANGED_LIMB_MIN = number(p, "pvp.ranged.limb_min_damage", 4.0F, 0.0F, 40.0F);
        RANGED_LIMB_CHANCE = number(p, "pvp.ranged.limb_chance", 0.22F, 0.0F, 1.0F);
        RANGED_WOUND_MIN = number(p, "pvp.ranged.wound_min_damage", 1.0F, 0.0F, 40.0F);
        RANGED_WOUND_CHANCE = number(p, "pvp.ranged.wound_chance", 0.58F, 0.0F, 1.0F);
        UNARMED_LIMB_MIN = number(p, "pvp.unarmed.limb_min_damage", 5.0F, 0.0F, 40.0F);
        UNARMED_LIMB_CHANCE = number(p, "pvp.unarmed.limb_chance", 0.10F, 0.0F, 1.0F);
        UNARMED_WOUND_MIN = number(p, "pvp.unarmed.wound_min_damage", 1.0F, 0.0F, 40.0F);
        UNARMED_WOUND_CHANCE = number(p, "pvp.unarmed.wound_chance", 0.38F, 0.0F, 1.0F);

        if (!Files.exists(FILE) || !p.containsKey("regeneration.death_mode")) saveDefaults(p);
    }

    private static String text(Properties p, String key, String fallback) {
        return p.getProperty(key, fallback).trim().toLowerCase(java.util.Locale.ROOT);
    }

    private static int integer(Properties p, String key, int fallback, int min, int max) {
        try {
            return Math.max(min, Math.min(max, Integer.parseInt(p.getProperty(key, Integer.toString(fallback)).trim())));
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    private static boolean bool(Properties p, String key, boolean fallback) {
        return Boolean.parseBoolean(p.getProperty(key, Boolean.toString(fallback)).trim());
    }

    private static float number(Properties p, String key, float fallback, float min, float max) {
        try {
            float value = Float.parseFloat(p.getProperty(key, Float.toString(fallback)).trim());
            return Float.isFinite(value) ? Math.max(min, Math.min(max, value)) : fallback;
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    private static void saveDefaults(Properties p) {
        p.putIfAbsent("pvp.enabled", "true");
        p.putIfAbsent("regeneration.death_mode", "save");
        p.putIfAbsent("regeneration.death_cooldown_seconds", "60");
        p.putIfAbsent("regeneration.delayed_recovery_seconds", "10");
        p.putIfAbsent("regeneration.delayed_recovery_health", "2.0");
        p.putIfAbsent("regeneration.idle_acceleration_start_seconds", "2");
        p.putIfAbsent("regeneration.idle_acceleration_max_seconds", "4");
        p.putIfAbsent("pvp.blade.limb_min_damage", "3.0");
        p.putIfAbsent("pvp.blade.limb_chance", "0.32");
        p.putIfAbsent("pvp.blade.wound_min_damage", "1.0");
        p.putIfAbsent("pvp.blade.wound_chance", "0.72");
        p.putIfAbsent("pvp.axe.limb_min_damage", "2.5");
        p.putIfAbsent("pvp.axe.limb_chance", "0.45");
        p.putIfAbsent("pvp.axe.wound_min_damage", "1.0");
        p.putIfAbsent("pvp.axe.wound_chance", "0.82");
        p.putIfAbsent("pvp.ranged.limb_min_damage", "4.0");
        p.putIfAbsent("pvp.ranged.limb_chance", "0.22");
        p.putIfAbsent("pvp.ranged.wound_min_damage", "1.0");
        p.putIfAbsent("pvp.ranged.wound_chance", "0.58");
        p.putIfAbsent("pvp.unarmed.limb_min_damage", "5.0");
        p.putIfAbsent("pvp.unarmed.limb_chance", "0.10");
        p.putIfAbsent("pvp.unarmed.wound_min_damage", "1.0");
        p.putIfAbsent("pvp.unarmed.wound_chance", "0.38");
        try {
            Files.createDirectories(FILE.getParent());
            try (Writer writer = Files.newBufferedWriter(FILE)) {
                p.store(writer, "Regen settings. Death modes: save, normal, delayed, full. Edit values, then run /regen config reload.");
            }
        } catch (IOException e) {
            Regen.LOGGER.warn("Could not create Regen config", e);
        }
    }
}
