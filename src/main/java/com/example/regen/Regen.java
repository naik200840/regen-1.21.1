package com.example.regen;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Projectile;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class Regen implements ModInitializer {
    public static final String MOD_ID = "regen";
    public static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger(MOD_ID);

    // Настройки
    private static final int HEAL_EVERY = 10;      // тиков (20 = 1 секунда)
    private static final float HEAL_AMOUNT = 1.0F; // 1.0 = полсердца

    private static final float EXPLOSION_MIN = 3.0F;   // урон от взрыва, с которого отрывает
    private static final float FALL_MIN = 6.0F;        // урон от падения, с которого ломает ногу
    private static final float HIT_LIMB_MIN = 4.0F;    // урон от удара, с которого может оторвать
    private static final float HIT_LIMB_CHANCE = 0.25F;
    private static final float TEAR_MIN = 2.0F;        // урон, с которого вырывает кусок плоти
    private static final float TEAR_CHANCE = 0.6F;

    // PvP-настройки загружаются из config/regen.properties.
    // Можно менять вероятности, минимальный урон и отключать PvP-травмы без пересборки.

    private final Set<UUID> disabled = new HashSet<>();   // кто выключил регенерацию командой
    private final Set<UUID> noCooldown = new HashSet<>();
    private final Map<UUID, Integer> readyAt = new HashMap<>();
    private final Map<UUID, Integer> lastDamageAt = new HashMap<>();
    private final Map<UUID, Integer> delayedRecoveryAt = new HashMap<>();

    @Override
    public void onInitialize() {
        RegenConfig.load();
        ModEntities.init();
        PayloadTypeRegistry.playS2C().register(LimbEventPayload.TYPE, LimbEventPayload.STREAM_CODEC);
        PayloadTypeRegistry.playS2C().register(LimbStatePayload.TYPE, LimbStatePayload.STREAM_CODEC);

        // A newly connected client needs the current state of every online player.
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer joiningPlayer = handler.player;
            lastDamageAt.putIfAbsent(joiningPlayer.getUUID(), server.getTickCount());
            for (ServerPlayer subject : server.getPlayerList().getPlayers()) {
                LimbSync.sendSnapshot(subject, joiningPlayer);
            }
        });

        // Also refresh snapshots for players who start tracking someone later.
        // This is intentionally infrequent: the packet contains only compact limb state.
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % 40 != 0) return;
            for (ServerPlayer subject : server.getPlayerList().getPlayers()) {
                LimbSync.syncTracking(subject);
            }
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, access, env) ->
            dispatcher.register(Commands.literal("regen")
                .then(Commands.literal("on").executes(c -> toggle(c, disabled, false, "Регенерация включена")))
                .then(Commands.literal("off").executes(c -> toggle(c, disabled, true, "Регенерация выключена")))
                .then(Commands.literal("config").then(Commands.literal("reload").executes(c -> {
                    RegenConfig.load();
                    c.getSource().sendSuccess(() -> Component.literal("Настройки Regen перезагружены"), false);
                    return 1;
                })))
                .then(Commands.literal("limb").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    if (!disabled.contains(p.getUUID())) loseRandomLimbs(p, 1, 0, 1, 2, 3);
                    return 1;
                }))
                .then(Commands.literal("boom").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    if (!disabled.contains(p.getUUID())) for (int i = 0; i < 4; i++) loseLimb(p, i);
                    return 1;
                }))
                .then(Commands.literal("tear").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    if (!disabled.contains(p.getUUID())) for (int i = 0; i < 3; i++) tearFlesh(p);
                    return 1;
                }))
                .then(Commands.literal("cd")
                    .then(Commands.literal("on").executes(c -> toggle(c, noCooldown, false, "Кулдаун включён")))
                    .then(Commands.literal("off").executes(c -> toggle(c, noCooldown, true, "Кулдаун отключён"))))));

        // Если игрок долго не получает урон, фактор регенерации ускоряется:
        // после 5 секунд конечности растут в 1.5 раза быстрее, после 15 — в 2 раза.
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            int now = server.getTickCount();
            if (now % 5 == 0) {
                for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                    UUID playerId = player.getUUID();
                    int lastHit = lastDamageAt.getOrDefault(playerId, server.getTickCount());
                    int idleTicks = Math.max(0, server.getTickCount() - lastHit);
                    float limbHealRate = idleTicks >= RegenConfig.IDLE_ACCELERATION_MAX_SECONDS * 20
                        ? 30.0F : idleTicks >= RegenConfig.IDLE_ACCELERATION_START_SECONDS * 20 ? 20.0F : 10.0F;
                    if (Limbs.recoverLimbDamage(player.getId(), limbHealRate)) LimbSync.syncTracking(player);
                }
            }
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                UUID id = player.getUUID();
                if (disabled.contains(id) || !player.isAlive()) continue;
                int lastHit = lastDamageAt.getOrDefault(id, now);
                int idleTicks = Math.max(0, now - lastHit);
                if (idleTicks >= RegenConfig.IDLE_ACCELERATION_MAX_SECONDS * 20) {
                    Limbs.advanceGrowth(player.getId(), 50L);
                } else if (idleTicks >= RegenConfig.IDLE_ACCELERATION_START_SECONDS * 20) {
                    Limbs.advanceGrowth(player.getId(), 25L);
                }
            }
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % HEAL_EVERY != 0) return;
            int now = server.getTickCount();
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                UUID id = player.getUUID();
                if (disabled.contains(id) || !player.isAlive()) continue;

                Integer recoveryAt = delayedRecoveryAt.get(id);
                if (recoveryAt != null) {
                    if (now < recoveryAt) continue;
                    delayedRecoveryAt.remove(id);
                    player.setHealth(Math.min(6.0F, player.getMaxHealth()));
                    effects(player, 16);
                    sound(player, SoundEvents.TOTEM_USE, 0.55F, 1.25F);
                    continue;
                }

                player.removeEffect(MobEffects.POISON);
                player.removeEffect(MobEffects.WITHER);
                if (player.getHealth() >= player.getMaxHealth()) continue;

                int idleTicks = Math.max(0, now - lastDamageAt.getOrDefault(id, now));
                float healAmount = idleTicks >= RegenConfig.IDLE_ACCELERATION_MAX_SECONDS * 20
                    ? 3.0F : idleTicks >= RegenConfig.IDLE_ACCELERATION_START_SECONDS * 20 ? 2.0F : HEAL_AMOUNT;
                player.heal(healAmount);
                effects(player, idleTicks >= RegenConfig.IDLE_ACCELERATION_START_SECONDS * 20 ? 7 : 4);
                sound(player, SoundEvents.HONEY_BLOCK_SLIDE, 0.5F, 1.4F);
            }
        });

        // Последствия травм: одна повреждённая нога замедляет, две заставляют ползти;
        // повреждённые руки снижают скорость и силу атак.
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % 10 != 0) return;
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                int missingLegs = (Limbs.isMissing(player.getId(), 2) ? 1 : 0)
                    + (Limbs.isMissing(player.getId(), 3) ? 1 : 0);
                int missingArms = (Limbs.isMissing(player.getId(), 0) ? 1 : 0)
                    + (Limbs.isMissing(player.getId(), 1) ? 1 : 0);
                setPenalty(player.getAttribute(Attributes.MOVEMENT_SPEED), "leg_injury", missingLegs == 0 ? 0.0 : missingLegs == 1 ? -0.30 : -0.85);
                setPenalty(player.getAttribute(Attributes.JUMP_STRENGTH), "leg_jump", missingLegs == 0 ? 0.0 : missingLegs == 1 ? -0.45 : -1.0);
                setPenalty(player.getAttribute(Attributes.ATTACK_SPEED), "arm_speed", missingArms == 0 ? 0.0 : missingArms == 1 ? -0.25 : -0.60);
                setPenalty(player.getAttribute(Attributes.ATTACK_DAMAGE), "arm_damage", missingArms == 0 ? 0.0 : missingArms == 1 ? -0.20 : -0.50);
            }
        });

        // пока конечность отрастает: брызги из культи, в конце всплеск и звук
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % 4 != 0) return;
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                for (int limb = 0; limb < 4; limb++) {
                    long age = Limbs.age(player.getId(), limb);
                    double y = player.getY() + (limb < 2 ? 1.2 : 0.6);
                    if (age >= Limbs.STUMP && age < Limbs.TOTAL) {
                        // Сдержанные красные капли вместо белых искр.
                        player.serverLevel().sendParticles(ParticleTypes.DAMAGE_INDICATOR,
                            player.getX(), y, player.getZ(), 1, 0.10, 0.08, 0.10, 0.015);
                    } else if (age >= Limbs.TOTAL && age < Limbs.TOTAL + 190) {
                        effects(player, 12);
                        sound(player, SoundEvents.SLIME_BLOCK_PLACE, 0.8F, 1.2F);
                    }
                }
            }
        });

        // удары, взрывы и падения отрывают конечности и куски плоти
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
            if (entity instanceof ServerPlayer player && !blocked && taken > 0.0F) {
                lastDamageAt.put(player.getUUID(), player.serverLevel().getServer().getTickCount());
                // Небольшой стилизованный красный всплеск на туловище при каждом полученном ударе.
                emitTorsoDamage(player, taken);
                // Смертельный удар обрабатывается отдельно в ALLOW_DEATH.
                if (player.isAlive() && player.getHealth() > 0.0F && !disabled.contains(player.getUUID())) {
                    checkLimb(player, source, taken);
                }
            }
        });

        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            if (!(entity instanceof ServerPlayer player)) return true;
            UUID id = player.getUUID();
            int now = player.serverLevel().getServer().getTickCount();
            lastDamageAt.put(id, now);

            // Эти режимы используют обычный экран смерти и последующее возрождение.
            if (!RegenConfig.DEATH_MODE.equals("save")) return true;

            // /kill, пустота и творческий режим не перехватываются.
            if (disabled.contains(id) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                    || amount <= 0.0F || player.isCreative() || player.isSpectator()) return true;
            int cooldownTicks = RegenConfig.DEATH_COOLDOWN_SECONDS * 20;
            if (!noCooldown.contains(id) && now < readyAt.getOrDefault(id, 0)) return true;

            readyAt.put(id, now + cooldownTicks);
            player.setHealth(Math.min(6.0F, player.getMaxHealth()));
            player.clearFire();
            effects(player, 60);
            checkLimb(player, source, amount);
            sound(player, SoundEvents.TOTEM_USE, 0.6F, 0.8F);
            return false;
        });

        // Сохраняем повреждения между старой и новой сущностью игрока после обычного возрождения.
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            int oldId = oldPlayer.getId();
            int newId = newPlayer.getId();
            String mode = RegenConfig.DEATH_MODE;
            delayedRecoveryAt.remove(newPlayer.getUUID());

            if (disabled.contains(newPlayer.getUUID())) {
                Limbs.clearEntity(oldId);
                Limbs.clearEntity(newId);
                return;
            }

            if (mode.equals("full")) {
                Limbs.clearEntity(oldId);
                Limbs.clearEntity(newId);
                newPlayer.setHealth(newPlayer.getMaxHealth());
                effects(newPlayer, 24);
                sound(newPlayer, SoundEvents.TOTEM_USE, 0.7F, 1.3F);
            } else {
                Limbs.copyState(oldId, newId);
                if (mode.equals("delayed")) {
                    newPlayer.setHealth(Math.min(RegenConfig.DELAYED_RECOVERY_HEALTH, newPlayer.getMaxHealth()));
                    int delay = RegenConfig.DELAYED_RECOVERY_SECONDS * 20;
                    delayedRecoveryAt.put(newPlayer.getUUID(), newPlayer.serverLevel().getServer().getTickCount() + delay);
                }
                Limbs.clearEntity(oldId);
            }
            LimbSync.syncTracking(newPlayer);
        });


        // Transient limb/wound state belongs to the current entity session.
        // Clear it on disconnect so reused entity IDs cannot inherit old state.
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID playerId = handler.player.getUUID();
            Limbs.clearEntity(handler.player.getId());
            disabled.remove(playerId);
            noCooldown.remove(playerId);
            lastDamageAt.remove(playerId);
            delayedRecoveryAt.remove(playerId);
            // Кулдаун возрождения сохраняется при переподключении в рамках работы сервера.
        });

        // чтобы кд и временные состояния не переносились между мирами
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            readyAt.clear();
            disabled.clear();
            noCooldown.clear();
            lastDamageAt.clear();
            delayedRecoveryAt.clear();
            Limbs.clearAll();
        });
    }

    private void checkLimb(ServerPlayer player, DamageSource source, float damage) {
        if (damage <= 0.0F || !Float.isFinite(damage)) return;

        RandomSource random = player.getRandom();
        boolean fall = source.is(DamageTypeTags.IS_FALL);
        boolean explosion = source.is(DamageTypeTags.IS_EXPLOSION);
        boolean playerAttack = source.getEntity() instanceof ServerPlayer attacker && attacker != player;

        // В PvP сначала определяется вероятная зона попадания, затем накапливается её травма.
        if (playerAttack && RegenConfig.PVP_ENABLED) {
            ServerPlayer attacker = (ServerPlayer) source.getEntity();
            String weapon = attacker.getMainHandItem().getItem().getDescriptionId().toLowerCase();
            boolean projectile = source.getDirectEntity() != attacker;
            float limbMin;
            float limbChance;
            float traumaMultiplier;
            float woundMin;
            float woundChance;
            if (projectile || weapon.contains("bow") || weapon.contains("crossbow")) {
                limbMin = RegenConfig.RANGED_LIMB_MIN;
                limbChance = RegenConfig.RANGED_LIMB_CHANCE;
                traumaMultiplier = 6.0F;
                woundMin = RegenConfig.RANGED_WOUND_MIN;
                woundChance = RegenConfig.RANGED_WOUND_CHANCE;
            } else if (weapon.contains("axe")) {
                limbMin = RegenConfig.AXE_LIMB_MIN;
                limbChance = RegenConfig.AXE_LIMB_CHANCE;
                traumaMultiplier = 9.0F;
                woundMin = RegenConfig.AXE_WOUND_MIN;
                woundChance = RegenConfig.AXE_WOUND_CHANCE;
            } else if (weapon.contains("sword") || weapon.contains("trident") || weapon.contains("mace")) {
                limbMin = RegenConfig.BLADE_LIMB_MIN;
                limbChance = RegenConfig.BLADE_LIMB_CHANCE;
                traumaMultiplier = 7.5F;
                woundMin = RegenConfig.BLADE_WOUND_MIN;
                woundChance = RegenConfig.BLADE_WOUND_CHANCE;
            } else {
                limbMin = RegenConfig.UNARMED_LIMB_MIN;
                limbChance = RegenConfig.UNARMED_LIMB_CHANCE;
                traumaMultiplier = 4.5F;
                woundMin = RegenConfig.UNARMED_WOUND_MIN;
                woundChance = RegenConfig.UNARMED_WOUND_CHANCE;
            }

            int hitLimb = estimateHitLimb(player, source.getDirectEntity() != null ? source.getDirectEntity() : attacker);
            // Повреждение должно быть заметно уже после первого попадания.
            if (damage >= 0.5F) {
                float trauma = Math.min(32.0F, 16.0F + damage * traumaMultiplier * 0.55F);
                applyLimbTrauma(player, hitLimb, trauma);
            }
            if (damage >= woundMin && random.nextFloat() < woundChance) {
                tearFlesh(player, estimateWoundSpot(player, attacker));
            }
            return;
        }

        if (explosion && damage >= EXPLOSION_MIN) {
            int count = damage >= 10.0F ? 4 : damage >= 6.0F ? 3 : 2;
            float trauma = Math.min(50.0F, 18.0F + damage * 3.0F);
            damageRandomLimbs(player, trauma, count, 0, 1, 2, 3);
         } else if (fall && damage > 0.0F) {
            // Урон падения напрямую применяется к обеим ногам, без случайного выбора.
            // 1 HP падения = 14% травмы каждой ноги; сильное падение может дать до 85%.
            float trauma = Math.min(85.0F, Math.max(20.0F, damage * 14.0F));
            applyLimbTrauma(player, 2, trauma);
            applyLimbTrauma(player, 3, trauma);
        } else if (!fall && !explosion && source.getEntity() != null
                && !(source.getEntity() instanceof ServerPlayer) && damage >= 0.5F) {
            // Удар моба повреждает конечность со стороны и на уровне направления атаки.
            int hitLimb = estimateHitLimb(player, source.getDirectEntity() != null ? source.getDirectEntity() : source.getEntity());
            float trauma = Math.min(30.0F, 14.0F + damage * 2.2F);
            applyLimbTrauma(player, hitLimb, trauma);
        }

        if (!fall && damage >= TEAR_MIN && random.nextFloat() < TEAR_CHANCE) {
            tearFlesh(player);
        }
    }

    /** Command-only helper that bypasses cumulative trauma for deterministic testing. */
    private void loseRandomLimbs(ServerPlayer player, int count, int... candidates) {
        List<Integer> available = new ArrayList<>();
        for (int limb : candidates) {
            if (!Limbs.isMissing(player.getId(), limb)) available.add(limb);
        }
        RandomSource random = player.getRandom();
        for (int i = 0; i < count && !available.isEmpty(); i++) {
            int selected = random.nextInt(available.size());
            loseLimb(player, available.remove(selected));
        }
    }

    private void damageRandomLimbs(ServerPlayer player, float trauma, int count, int... candidates) {
        List<Integer> available = new ArrayList<>();
        for (int limb : candidates) {
            if (!Limbs.isMissing(player.getId(), limb)) available.add(limb);
        }
        RandomSource random = player.getRandom();
        for (int i = 0; i < count && !available.isEmpty(); i++) {
            int selected = random.nextInt(available.size());
            int limb = available.remove(selected);
            applyLimbTrauma(player, limb, trauma);
        }
    }

    private void applyLimbTrauma(ServerPlayer player, int limb, float trauma) {
        if (Limbs.damageLimb(player.getId(), limb, trauma)) {
            loseLimb(player, limb);
        } else {
            LimbSync.sendLimbDamage(player, limb);
        }
    }

    private void loseLimb(ServerPlayer player, int limb) {
        if (!Limbs.lose(player.getId(), limb)) return;
        LimbSync.send(player, 0, limb);
        ServerLevel level = player.serverLevel();
        RandomSource random = player.getRandom();
        double y = player.getY() + (limb < 2 ? 1.3 : 0.7);

        // Более заметный, но условный красный всплеск в месте потери конечности.
        // Используем только ванильные частицы, без натуралистичных текстур.
        level.sendParticles(ParticleTypes.DAMAGE_INDICATOR,
            player.getX(), y, player.getZ(), 30, 0.20, 0.18, 0.20, 0.055);
        sound(player, SoundEvents.SLIME_BLOCK_BREAK, 1.0F, 0.6F);
        sound(player, SoundEvents.BONE_BLOCK_BREAK, 1.0F, 0.7F);

        // сам кусок: настоящий объект в мире, не привязан к игроку
        LimbEntity piece = new LimbEntity(ModEntities.LIMB, level);
        piece.setPos(player.getX(), y, player.getZ());
        piece.setOwnerId(player.getId());
        piece.setLimb(limb);
        piece.setYRot(random.nextFloat() * 360.0F);
        double side = limb % 2 == 0 ? -1.0 : 1.0;
        piece.setDeltaMovement(side * 0.07 + (random.nextDouble() - 0.5) * 0.1,
            0.2 + random.nextDouble() * 0.1,
            (random.nextDouble() - 0.5) * 0.15);
        level.addFreshEntity(piece);
    }

    private void emitTorsoDamage(ServerPlayer player, float damage) {
        ServerLevel level = player.serverLevel();
        RandomSource random = player.getRandom();
        int count = 5 + Math.min(9, (int) Math.ceil(Math.max(0.0F, damage)));
        double x = player.getX() + (random.nextDouble() - 0.5) * 0.22;
        double y = player.getY() + 0.95 + random.nextDouble() * 0.42;
        double z = player.getZ() + (random.nextDouble() - 0.5) * 0.18;
        level.sendParticles(ParticleTypes.DAMAGE_INDICATOR,
            x, y, z, count, 0.12, 0.16, 0.10, 0.025);
    }

    private void tearFlesh(ServerPlayer player) {
        tearFlesh(player, player.getRandom().nextInt(Limbs.SPOTS));
    }

    private void tearFlesh(ServerPlayer player, int preferredSpot) {
        for (int i = 0; i < Limbs.SPOTS; i++) {
            int spot = (preferredSpot + i) % Limbs.SPOTS;
            if (!Limbs.tear(player.getId(), spot)) continue;
            LimbSync.send(player, 1, spot);
            // Частицы появляются возле примерной зоны попадания, а не в центре игрока.
            double side = spot < 3 ? -0.18 : 0.18;
            double height = 1.35 - (spot % 3) * 0.22;
            double x = player.getX() + side;
            double y = player.getY() + height;
            double z = player.getZ();
            // Красные частицы появляются непосредственно на повреждённой зоне туловища.
            player.serverLevel().sendParticles(ParticleTypes.DAMAGE_INDICATOR,
                x, y, z, 18, 0.09, 0.08, 0.09, 0.035);
            sound(player, SoundEvents.SLIME_BLOCK_BREAK, 0.8F, 1.3F);
            return;
        }
    }

    private int estimateHitLimb(ServerPlayer victim, net.minecraft.world.entity.Entity attacker) {
        AABB targetBox = victim.getBoundingBox();
        Vec3 impact = null;

        // Для снарядов используем направление их движения, для ближнего боя — луч взгляда.
        // Так зона попадания определяется по пересечению с реальным хитбоксом игрока,
        // а не по тому, куда примерно наклонена голова атакующего.
        if (attacker instanceof Projectile && attacker.getDeltaMovement().lengthSqr() > 0.0004) {
            Vec3 motion = attacker.getDeltaMovement();
            Vec3 start = attacker.position().subtract(motion);
            Vec3 end = attacker.position().add(motion.scale(0.25));
            impact = targetBox.clip(start, end).orElse(null);
        }
        if (impact == null) {
            Vec3 start = attacker.getEyePosition();
            Vec3 end = start.add(attacker.getLookAngle().scale(6.0));
            impact = targetBox.clip(start, end).orElse(null);
        }
        // Некоторые мобы наносят контактный урон без точного направления взгляда.
        // В таком случае используем ближайшую к атакующему точку хитбокса; если она
        // не попала в верх/низ явно, безопасный fallback — рука, а не случайная нога.
        if (impact == null) {
            Vec3 center = targetBox.getCenter();
            Vec3 towardAttacker = attacker.position().subtract(center);
            double halfX = (targetBox.maxX - targetBox.minX) * 0.5;
            double halfZ = (targetBox.maxZ - targetBox.minZ) * 0.5;
            impact = new Vec3(
                    center.x + Math.signum(towardAttacker.x) * halfX,
                    center.y,
                    center.z + Math.signum(towardAttacker.z) * halfZ);
        }

        float bodyYaw = (float) Math.toRadians(victim.getYRot());
        Vec3 bodyForward = new Vec3(-Math.sin(bodyYaw), 0.0, Math.cos(bodyYaw));
        Vec3 right = bodyForward.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
        Vec3 fromCenter = impact.subtract(targetBox.getCenter());
        boolean rightSide = fromCenter.dot(right) >= 0.0;
        boolean lower = impact.y < victim.getY() + victim.getBbHeight() * 0.52;
        if (lower) return rightSide ? 2 : 3;
        return rightSide ? 0 : 1;
    }

    private int estimateWoundSpot(ServerPlayer victim, ServerPlayer attacker) {
        Vec3 towardAttacker = attacker.position().subtract(victim.position());
        Vec3 right = victim.getLookAngle().cross(new Vec3(0.0, 1.0, 0.0));
        boolean rightSide = towardAttacker.dot(right) >= 0.0;
        double heightDelta = attacker.getY() - victim.getY();
        int vertical = heightDelta > 0.65 ? 2 : heightDelta < -0.65 ? 0 : 1;
        // Шесть областей туловища: по три с каждой стороны, сверху вниз.
        return (rightSide ? 0 : 3) + vertical;
    }

    private void setPenalty(AttributeInstance attribute, String name, double amount) {
        if (attribute == null) return;
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(MOD_ID, name);
        attribute.removeModifier(id);
        if (amount != 0.0) attribute.addTransientModifier(
            new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    private int toggle(CommandContext<CommandSourceStack> context, Set<UUID> set, boolean add, String message)
            throws CommandSyntaxException {
        UUID id = context.getSource().getPlayerOrException().getUUID();
        if (add) set.add(id); else set.remove(id);
        context.getSource().sendSuccess(() -> Component.literal(message), false);
        return 1;
    }

    private void effects(ServerPlayer player, int count) {
        ServerLevel level = player.serverLevel();
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER,
            player.getX(), player.getY() + 1.0, player.getZ(), count, 0.3, 0.6, 0.3, 0.0);
        level.sendParticles(ParticleTypes.HEART,
            player.getX(), player.getY() + 1.8, player.getZ(), count / 4, 0.3, 0.2, 0.3, 0.0);
    }

    private void sound(ServerPlayer player, SoundEvent event, float volume, float pitch) {
        player.serverLevel().playSound(null, player.blockPosition(), event, SoundSource.PLAYERS, volume, pitch);
    }
}
