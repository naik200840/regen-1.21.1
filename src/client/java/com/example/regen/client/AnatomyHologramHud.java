package com.example.regen.client;

import com.example.regen.Limbs;
import com.example.regen.Regen;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;


/** Minimal translucent glass-like body damage silhouette in the lower-left corner. */
public final class AnatomyHologramHud {
    private static final int HEIGHT = 72;
    private static final int GLASS_EDGE = 0x5576F5E8;
    private static final int HEALTHY = 0x704BE6A0;
    private static final int WARNING = 0x82FFD166;
    private static final int CRITICAL = 0x82FF647C;
    private static final int BASE = 0x253A7B78;

    private AnatomyHologramHud() {}

    public static void register() {
        HudRenderCallback.EVENT.register((graphics, tickDelta) -> render(graphics));
    }

    private static void render(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        var player = mc.player;
        int id = player.getId();
        int[] damage = new int[4];
        for (int i = 0; i < 4; i++) {
            damage[i] = Limbs.limbDamagePercent(id, i);
        }

        // No surrounding panel: only the small translucent silhouette is visible.
        int x = 10;
        int y = g.guiHeight() - HEIGHT - 8;

        // Small front-facing silhouette; each body part reflects its own condition.
        drawPart(g, x + 15, y + 7, 8, 8, 0, false); // head
        int torsoDamage = Math.max(0, Math.min(100,
            Math.round(100.0F * (1.0F - player.getHealth() / player.getMaxHealth()))));
        drawPart(g, x + 13, y + 17, 12, 19, torsoDamage, false);
        drawPart(g, x + 7, y + 18, 5, 18, damage[1], Limbs.age(id, 1) < Limbs.TOTAL); // left arm
        drawPart(g, x + 26, y + 18, 5, 18, damage[0], Limbs.age(id, 0) < Limbs.TOTAL); // right arm
        drawPart(g, x + 13, y + 38, 5, 25, damage[3], Limbs.age(id, 3) < Limbs.TOTAL); // left leg
        drawPart(g, x + 20, y + 38, 5, 25, damage[2], Limbs.age(id, 2) < Limbs.TOTAL); // right leg
    }

    private static void drawPart(GuiGraphics g, int x, int y, int w, int h,
                                 int damage, boolean missing) {
        g.fill(x, y, x + w, y + h, BASE);
        if (missing) {
            g.renderOutline(x, y, w, h, CRITICAL);
            g.fill(x + 1, y + h / 2, x + w - 1, y + h / 2 + 1, CRITICAL);
            return;
        }

        int trauma = Math.max(0, Math.min(100, damage));
        int damagedHeight = Math.round(h * trauma / 100.0F);
        int split = y + damagedHeight;
        if (damagedHeight > 0) {
            int tint = trauma >= 50 ? CRITICAL : trauma >= 15 ? WARNING : 0x667DDBA2;
            g.fill(x + 1, y + 1, x + w - 1, Math.min(y + h - 1, split), tint);
        }
        if (split < y + h - 1) {
            g.fill(x + 1, Math.max(y + 1, split), x + w - 1, y + h - 1, HEALTHY);
        }
        // A faint edge highlight gives the body pieces a liquid-glass finish.
        g.renderOutline(x, y, w, h, GLASS_EDGE);
        if (w > 3 && h > 5) {
            g.fill(x + 1, y + 1, x + 2, y + h - 1, 0x287EFFF0);
        }
    }
}
