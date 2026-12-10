package com.example.regen;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// Состояние конечностей и ран. Общая память клиента и сервера: работает в одиночной игре и у хоста LAN.
public final class Limbs {
    // 0 правая рука, 1 левая рука, 2 правая нога, 3 левая нога: время отрыва (мс)
    private static final Map<Integer, long[]> LOST = new ConcurrentHashMap<>();
    // куски плоти с туловища: время, когда оторвало
    private static final Map<Integer, long[]> TORN = new ConcurrentHashMap<>();
    // Дополнительное время роста: позволяет ускорять регенерацию без изменения физики конечностей.
    private static final Map<Integer, long[]> GROWTH_BONUS = new ConcurrentHashMap<>();
    // Накопленные повреждения каждой конечности: 0..100 процентов.
    private static final Map<Integer, float[]> LIMB_DAMAGE = new ConcurrentHashMap<>();
    private static final Map<Integer, long[]> LIMB_HIT_AT = new ConcurrentHashMap<>();
    public static final float LIMB_BREAK_THRESHOLD = 90.0F; // конечность выдерживает немного меньше накопленного урона

    public static final int SPOTS = 6;
    public static final long STUMP = 2000;  // мс только культя
    public static final long GROW = 4000;   // мс отрастает от сустава
    public static final long TOTAL = STUMP + GROW;
    public static final long TORN_TIME = 25000;
    private static final long FALL = 300;
    private static final long STANDUP = 1500;
    private static final float STUB = 0.18F;
    private static final long LIMB_DAMAGE_RECOVERY_DELAY_MS = 500L;
    private static final float LIMB_DAMAGE_RECOVERY_PER_SECOND = 10.0F;

    private Limbs() {
    }

    public static boolean lose(int entityId, int limb) {
        if (limb < 0 || limb >= 4) return false;
        long[] timestamps = LOST.computeIfAbsent(entityId, id -> new long[4]);
        long now = nowMillis();
        synchronized (timestamps) {
            long previous = timestamps[limb];
            if (previous != 0L && now - previous < TOTAL) return false;
            timestamps[limb] = now;
            long[] bonus = GROWTH_BONUS.computeIfAbsent(entityId, id -> new long[4]);
            synchronized (bonus) { bonus[limb] = 0L; }
            float[] damage = LIMB_DAMAGE.computeIfAbsent(entityId, id -> new float[4]);
            synchronized (damage) { damage[limb] = 0.0F; }
            long[] hitAt = LIMB_HIT_AT.computeIfAbsent(entityId, id -> new long[4]);
            synchronized (hitAt) { hitAt[limb] = 0L; }
            return true;
        }
    }

    /** Adds cumulative damage to a limb. Returns true when the threshold is reached. */
    public static boolean damageLimb(int entityId, int limb, float amount) {
        if (limb < 0 || limb >= 4 || !Float.isFinite(amount) || amount <= 0.0F
                || isMissing(entityId, limb)) return false;
        float[] damage = LIMB_DAMAGE.computeIfAbsent(entityId, id -> new float[4]);
        long[] hitAt = LIMB_HIT_AT.computeIfAbsent(entityId, id -> new long[4]);
        long now = nowMillis();
        synchronized (damage) {
            synchronized (hitAt) {
                recoverSlot(damage, hitAt, limb, now, LIMB_DAMAGE_RECOVERY_PER_SECOND);
                damage[limb] = Math.min(LIMB_BREAK_THRESHOLD, damage[limb] + amount);
                hitAt[limb] = now;
                return damage[limb] >= LIMB_BREAK_THRESHOLD;
            }
        }
    }

    /** Gradually heals accumulated limb damage after a quiet period. Returns whether state changed. */
    public static boolean recoverLimbDamage(int entityId, float recoveryPerSecond) {
        float[] damage = LIMB_DAMAGE.get(entityId);
        long[] hitAt = LIMB_HIT_AT.get(entityId);
        if (damage == null || hitAt == null) return false;
        boolean changed = false;
        long now = nowMillis();
        synchronized (damage) {
            synchronized (hitAt) {
                for (int i = 0; i < 4; i++) {
                    float before = damage[i];
                    recoverSlot(damage, hitAt, i, now, recoveryPerSecond);
                    if (Math.abs(before - damage[i]) > 0.01F) changed = true;
                }
            }
        }
        return changed;
    }

    private static void recoverSlot(float[] damage, long[] hitAt, int limb, long now, float recoveryPerSecond) {
        if (damage[limb] <= 0.0F || hitAt[limb] == 0L) return;
        long quietMillis = now - hitAt[limb] - LIMB_DAMAGE_RECOVERY_DELAY_MS;
        if (quietMillis <= 0L) return;
        float recovered = (quietMillis / 1000.0F) * Math.max(0.0F, recoveryPerSecond);
        damage[limb] = Math.max(0.0F, damage[limb] - recovered);
        // After the short grace period, recover continuously at the configured rate.
        hitAt[limb] = damage[limb] <= 0.0F ? 0L : now - LIMB_DAMAGE_RECOVERY_DELAY_MS;
    }

    public static int limbDamagePercent(int entityId, int limb) {
        if (limb < 0 || limb >= 4) return 0;
        float[] damage = LIMB_DAMAGE.get(entityId);
        if (damage == null) return 0;
        synchronized (damage) { return Math.max(0, Math.min(100, Math.round(damage[limb]))); }
    }

    /** Remaining limb health, derived from accumulated trauma (0..100%). */
    public static int limbHealthPercent(int entityId, int limb) {
        return 100 - limbDamagePercent(entityId, limb);
    }

    /** Visual wound stage: 0 clear, 1 light, 2 healing, 3 severe. */
    public static int limbWoundStage(int entityId, int limb) {
        int damage = limbDamagePercent(entityId, limb);
        if (damage < 5) return 0;
        if (damage < 30) return 1;
        if (damage < 65) return 2;
        return 3;
    }

    public static void setLimbDamage(int entityId, int limb, int value) {
        if (limb < 0 || limb >= 4) return;
        float[] damage = LIMB_DAMAGE.computeIfAbsent(entityId, id -> new float[4]);
        long[] hitAt = LIMB_HIT_AT.computeIfAbsent(entityId, id -> new long[4]);
        synchronized (damage) {
            damage[limb] = Math.max(0, Math.min(99, value));
            synchronized (hitAt) { hitAt[limb] = damage[limb] > 0.0F ? nowMillis() : 0L; }
        }
    }

    public static void setLimbDamageSnapshot(int entityId, int[] values) {
        if (values == null || values.length != 4) return;
        float[] damage = new float[4];
        long[] hitAt = new long[4];
        long now = nowMillis();
        for (int i = 0; i < 4; i++) {
            damage[i] = Math.max(0, Math.min(99, values[i]));
            if (damage[i] > 0.0F) hitAt[i] = now;
        }
        LIMB_DAMAGE.put(entityId, damage);
        LIMB_HIT_AT.put(entityId, hitAt);
    }

    /** Adds accelerated growth time to every currently regrowing limb. Server-side only. */
    public static void advanceGrowth(int entityId, long bonusMillis) {
        if (bonusMillis <= 0L) return;
        long[] timestamps = LOST.get(entityId);
        if (timestamps == null) return;
        long[] bonus = GROWTH_BONUS.computeIfAbsent(entityId, id -> new long[4]);
        synchronized (timestamps) {
            synchronized (bonus) {
                long now = nowMillis();
                for (int i = 0; i < timestamps.length; i++) {
                    if (timestamps[i] != 0L && now - timestamps[i] + bonus[i] < TOTAL) {
                        bonus[i] += bonusMillis;
                    }
                }
            }
        }
    }

    /** Copies temporary wounds and limb timers when vanilla creates a new player entity. */
    public static void copyState(int oldEntityId, int newEntityId) {
        if (oldEntityId == newEntityId) return;
        long[] oldLost = LOST.get(oldEntityId);
        long[] oldTorn = TORN.get(oldEntityId);
        long[] oldBonus = GROWTH_BONUS.get(oldEntityId);
        float[] oldDamage = LIMB_DAMAGE.get(oldEntityId);
        long[] oldHitAt = LIMB_HIT_AT.get(oldEntityId);
        if (oldLost != null) LOST.put(newEntityId, oldLost.clone());
        else LOST.remove(newEntityId);
        if (oldTorn != null) TORN.put(newEntityId, oldTorn.clone());
        else TORN.remove(newEntityId);
        if (oldBonus != null) GROWTH_BONUS.put(newEntityId, oldBonus.clone());
        else GROWTH_BONUS.remove(newEntityId);
        if (oldDamage != null) LIMB_DAMAGE.put(newEntityId, oldDamage.clone());
        else LIMB_DAMAGE.remove(newEntityId);
        if (oldHitAt != null) LIMB_HIT_AT.put(newEntityId, oldHitAt.clone());
        else LIMB_HIT_AT.remove(newEntityId);
    }

    /** True while this limb is still missing or regrowing. */
    public static boolean isMissing(int entityId, int limb) {
        return age(entityId, limb) < TOTAL;
    }

    // мс с момента отрыва
    public static long age(int entityId, int limb) {
        if (limb < 0 || limb >= 4) return Long.MAX_VALUE;
        long[] t = LOST.get(entityId);
        if (t == null || t[limb] == 0L) return Long.MAX_VALUE;
        long elapsed = Math.max(0L, nowMillis() - t[limb]);
        long[] bonus = GROWTH_BONUS.get(entityId);
        if (bonus != null) {
            synchronized (bonus) { elapsed += bonus[limb]; }
        }
        return elapsed;
    }

    // длина конечности: сначала культя у сустава, потом растёт вниз с полной толщиной
    public static float scale(int entityId, int limb) {
        long age = age(entityId, limb);
        if (age >= TOTAL) return 1.0F;
        if (age < STUMP) return STUB;
        float t = (age - STUMP) / (float) GROW;
        float base = STUB + (1.0F - STUB) * smooth(t);
        // Небольшая пульсация по мере роста: затухает к завершению анимации.
        float pulse = growthPulse(entityId, limb);
        return Math.min(1.0F, Math.max(STUB, base + pulse * 0.035F));
    }

    /** Subtle pulse used to animate the thickness of a regrowing limb. */
    public static float growthPulse(int entityId, int limb) {
        long age = age(entityId, limb);
        if (age < STUMP || age >= TOTAL) return 0.0F;
        float progress = (age - STUMP) / (float) GROW;
        float envelope = 1.0F - smooth(progress);
        return (float) Math.sin(age * 0.018F) * envelope;
    }

    // стадия плоти на культе и отрастающей конечности: 1..3, 0 = нет
    public static int fleshStage(int entityId, int limb) {
        long age = age(entityId, limb);
        if (age >= TOTAL) return 0;
        if (age < STUMP) return 1;
        return Math.min(3, 1 + (int) ((age - STUMP) * 3 / GROW));
    }

    // 0 = стоит, 1 = лежит (обе ноги оторваны)
    public static float lying(int entityId) {
        long[] t = LOST.get(entityId);
        if (t == null || t[2] == 0L || t[3] == 0L) return 0.0F;

        // The player lies only while both legs are missing. The first lost leg
        // starts regrowing first, so standing up begins at its completion time.
        long firstLost = Math.min(t[2], t[3]);
        long secondLost = Math.max(t[2], t[3]);
        long bothMissingUntil = firstLost + TOTAL;
        if (secondLost >= bothMissingUntil) return 0.0F;

        long now = nowMillis();
        if (now < bothMissingUntil) {
            return Math.min(1.0F, Math.max(0L, now - secondLost) / (float) FALL);
        }
        float p = Math.min(1.0F, (now - bothMissingUntil) / (float) STANDUP);
        return 1.0F - smooth(p);
    }

    public static boolean tear(int entityId, int spot) {
        if (spot < 0 || spot >= SPOTS) return false;
        long[] timestamps = TORN.computeIfAbsent(entityId, id -> new long[SPOTS]);
        long now = nowMillis();
        synchronized (timestamps) {
            long previous = timestamps[spot];
            if (previous != 0L && now - previous < TORN_TIME) return false;
            timestamps[spot] = now;
            return true;
        }
    }

    /** Number of currently active torso wounds. */
    public static int activeWounds(int entityId) {
        long[] timestamps = TORN.get(entityId);
        if (timestamps == null) return 0;
        int count = 0;
        long now = nowMillis();
        synchronized (timestamps) {
            for (long timestamp : timestamps) {
                if (timestamp != 0L && now - timestamp < TORN_TIME) count++;
            }
        }
        return count;
    }

    /** Removes the oldest active wound and returns its slot, or -1 if none exist. */
    public static int clearOldestWound(int entityId) {
        long[] timestamps = TORN.get(entityId);
        if (timestamps == null) return -1;
        long now = nowMillis();
        synchronized (timestamps) {
            int selected = -1;
            long oldest = Long.MAX_VALUE;
            for (int i = 0; i < timestamps.length; i++) {
                long timestamp = timestamps[i];
                if (timestamp != 0L && now - timestamp < TORN_TIME && timestamp < oldest) {
                    oldest = timestamp;
                    selected = i;
                }
            }
            if (selected >= 0) timestamps[selected] = 0L;
            return selected;
        }
    }

    // стадия раны на теле: 1 свежая, 2 затягивается, 3 корочка, 0 нет
    public static int tornStage(int entityId, int spot) {
        if (spot < 0 || spot >= SPOTS) return 0;
        long[] t = TORN.get(entityId);
        if (t == null || t[spot] == 0L) return 0;
        long age = Math.max(0L, nowMillis() - t[spot]);
        if (age >= TORN_TIME) return 0;
        return 1 + (int) (age * 3 / TORN_TIME);
    }

    /** Elapsed time since a torso wound, or Long.MAX_VALUE if the slot is inactive. */
    public static long tornAge(int entityId, int spot) {
        if (spot < 0 || spot >= SPOTS) return Long.MAX_VALUE;
        long[] timestamps = TORN.get(entityId);
        if (timestamps == null || timestamps[spot] == 0L) return Long.MAX_VALUE;
        return Math.max(0L, nowMillis() - timestamps[spot]);
    }

    /**
     * Replaces the client-visible state with an authoritative server snapshot.
     * Elapsed values are used instead of absolute timestamps because monotonic
     * clocks are not comparable between a dedicated server and a remote client.
     */
    public static void applySnapshot(int entityId, int[] lostElapsed, int[] tornElapsed) {
        if (lostElapsed == null || lostElapsed.length != 4 ||
            tornElapsed == null || tornElapsed.length != SPOTS) return;

        long now = nowMillis();
        long[] lost = new long[4];
        long[] torn = new long[SPOTS];
        boolean hasLost = false;
        boolean hasTorn = false;

        for (int i = 0; i < lost.length; i++) {
            int elapsed = lostElapsed[i];
            if (elapsed >= 0 && elapsed < TOTAL) {
                lost[i] = now - elapsed;
                hasLost = true;
            }
        }
        for (int i = 0; i < torn.length; i++) {
            int elapsed = tornElapsed[i];
            if (elapsed >= 0 && elapsed < TORN_TIME) {
                torn[i] = now - elapsed;
                hasTorn = true;
            }
        }

        if (hasLost) LOST.put(entityId, lost);
        else LOST.remove(entityId);
        // Snapshot ages already include server-side acceleration, so reset the local offset.
        if (hasLost) GROWTH_BONUS.put(entityId, new long[4]);
        else GROWTH_BONUS.remove(entityId);
        if (hasTorn) TORN.put(entityId, torn);
        else TORN.remove(entityId);
    }

    // Событийный пакет несёт возраст повреждения, а не время его получения.
    public static void markLost(int entityId, int limb, int elapsed) {
        if (limb < 0 || limb >= 4 || elapsed < 0 || elapsed >= TOTAL) return;
        LOST.computeIfAbsent(entityId, id -> new long[4])[limb] = nowMillis() - elapsed;
        long[] bonus = GROWTH_BONUS.computeIfAbsent(entityId, id -> new long[4]);
        synchronized (bonus) { bonus[limb] = 0L; }
        setLimbDamage(entityId, limb, 0);
    }

    public static void markTorn(int entityId, int spot, int elapsed) {
        if (spot < 0 || spot >= SPOTS || elapsed < 0 || elapsed >= TORN_TIME) return;
        TORN.computeIfAbsent(entityId, id -> new long[SPOTS])[spot] = nowMillis() - elapsed;
    }

    /** Removes transient state when an entity leaves the server/client session. */
    public static void clearEntity(int entityId) {
        LOST.remove(entityId);
        TORN.remove(entityId);
        GROWTH_BONUS.remove(entityId);
        LIMB_DAMAGE.remove(entityId);
        LIMB_HIT_AT.remove(entityId);
    }

    public static void clearAll() {
        LOST.clear();
        TORN.clear();
        GROWTH_BONUS.clear();
        LIMB_DAMAGE.clear();
        LIMB_HIT_AT.clear();
    }

    // Monotonic time is unaffected by manual/system clock corrections.
    private static long nowMillis() {
        return System.nanoTime() / 1_000_000L;
    }

    private static float smooth(float p) {
        p = Math.max(0.0F, Math.min(1.0F, p));
        return p * p * (3.0F - 2.0F * p);
    }
}
