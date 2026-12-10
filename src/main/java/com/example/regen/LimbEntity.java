package com.example.regen;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

// Оторванная конечность: лежит в мире, а пока хозяин отращивает новую, ползёт к нему и растворяется.
public class LimbEntity extends Entity {
    private static final EntityDataAccessor<Integer> OWNER = SynchedEntityData.defineId(LimbEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> LIMB = SynchedEntityData.defineId(LimbEntity.class, EntityDataSerializers.INT);

    // true: пока растёт новая конечность, старая ползёт к телу и растворяется
    private static final boolean CRAWL = false;

    private int life;
    private int bounceCount;

    public LimbEntity(EntityType<? extends LimbEntity> type, Level level) {
        super(type, level);
    }

    public void setOwnerId(int id) {
        this.entityData.set(OWNER, id);
    }

    public int getOwnerId() {
        return this.entityData.get(OWNER);
    }

    public void setLimb(int limb) {
        this.entityData.set(LIMB, limb);
    }

    public int getLimb() {
        return this.entityData.get(LIMB);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(OWNER, -1);
        builder.define(LIMB, 0);
    }

    @Override
    public void tick() {
        super.tick();

        Entity owner = level().getEntity(getOwnerId());
        boolean crawling = CRAWL && owner != null && Limbs.age(owner.getId(), getLimb()) >= Limbs.STUMP;

        // Фиксируем только после отскока и полного приземления.
        if (onGround() && bounceCount > 0 && !crawling) {
            setDeltaMovement(Vec3.ZERO);
            if (level() instanceof ServerLevel server) {
                if (tickCount % 24 == 0 && life < 20 * 12) {
                    // Вместо дымки — редкие небольшие красные частицы у лежащей конечности.
                    server.sendParticles(ParticleTypes.DAMAGE_INDICATOR,
                        getX(), getY() + 0.025, getZ(), 2, 0.045, 0.015, 0.045, 0.008);
                }
                boolean grown = CRAWL && owner != null && Limbs.age(owner.getId(), getLimb()) >= Limbs.TOTAL;
                if (owner == null || grown || ++life > 20 * 30) dissolve();
            }
            return;
        }

        Vec3 velocity = getDeltaMovement();
        if (crawling) {
            Vec3 to = owner.position().add(0.0, 1.0, 0.0).subtract(position());
            if (to.length() < 0.7) {
                dissolve();
                return;
            }
            velocity = velocity.scale(0.8).add(to.normalize().scale(0.08));
        } else if (!onGround()) {
            velocity = velocity.add(0.0, -0.04, 0.0);
        }

        double incomingY = velocity.y;
        setDeltaMovement(velocity);
        move(MoverType.SELF, getDeltaMovement());

        Vec3 after = getDeltaMovement();
        if (onGround() && bounceCount == 0 && incomingY < -0.08) {
            bounceCount++;
            after = new Vec3(after.x, 0.13, after.z);
        }
        double friction = onGround() ? 0.5 : 0.98;
        setDeltaMovement(after.x * friction, after.y * 0.98, after.z * friction);

        if (level() instanceof ServerLevel server) {
            if (!onGround() && tickCount % 3 == 0) {
                server.sendParticles(ParticleTypes.CRIT,
                    getX(), getY() + 0.1, getZ(), 1, 0.025, 0.025, 0.025, 0.015);
            }
            boolean grown = CRAWL && owner != null && Limbs.age(owner.getId(), getLimb()) >= Limbs.TOTAL;
            if (owner == null || grown || ++life > 20 * 30) dissolve();
        }
    }

    private void dissolve() {
        if (level() instanceof ServerLevel server) {
            // Финальный красный всплеск вместо эффекта испарения.
            server.sendParticles(ParticleTypes.DAMAGE_INDICATOR,
                getX(), getY() + 0.10, getZ(), 14, 0.10, 0.08, 0.10, 0.025);
            discard();
        }
    }

    @Override
    public boolean hurt(DamageSource source, float damage) {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }
}
