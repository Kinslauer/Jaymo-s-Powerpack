package com.jaymoskitchen.client.snow.clash;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;
import com.jaymoskitchen.snow.Compat;
import com.jaymoskitchen.client.snow.ClientCompat;
import com.jaymoskitchen.client.snow.ClientPlatform;
import com.jaymoskitchen.client.snow.FlashbackCompat;
import com.jaymoskitchen.client.snow.frost.ScreenShake;
import com.jaymoskitchen.snow.network.SnowNetworking;

public final class ClashClient {
    private static final String[] KEYS = new String[]{"W", "A", "S", "D"};
    private static final int YOU = -9447169;
    private static final int THEM = -38037;
    private static final int STALE_TICKS = 30;
    private static boolean active;
    private static int prompt;
    private static int push;
    private static int totalTicks;
    private static int needed;
    private static long endAt;
    private static long lastUpdate;
    private static float shownPush;
    private static long changedMs;
    private static int flashColor;

    private ClashClient() {
    }

    private static long now() {
        Minecraft c = Minecraft.getInstance();
        return c.level == null ? 0L : c.level.getGameTime();
    }

    public static boolean isActive() {
        long dt;
        if (active && ((dt = ClashClient.now() - lastUpdate) < 0L || dt > 30L)) {
            ClashClient.stop();
        }
        return active;
    }

    public static void update(SnowNetworking.ClashS2C s) {
        long t = ClashClient.now();
        if (s.active()) {
            if (ClashClient.isActive()) {
                if (s.push() > push) {
                    flashColor = -11141257;
                    changedMs = System.currentTimeMillis();
                    ScreenShake.shake(0.5f, 100L);
                } else if (s.push() < push) {
                    flashColor = -43691;
                    changedMs = System.currentTimeMillis();
                    ScreenShake.shake(0.9f, 130L);
                }
            } else {
                shownPush = 0.0f;
                flashColor = 0;
                changedMs = System.currentTimeMillis();
            }
            active = true;
            lastUpdate = t;
            prompt = s.prompt();
            push = s.push();
            totalTicks = Math.max(1, s.totalTicks());
            needed = Math.max(1, s.needed());
            endAt = t + (long)s.ticksLeft();
        } else {
            ClashClient.stop();
        }
    }

    private static void stop() {
        active = false;
        ScreenShake.setRumble(0.0f);
    }

    public static int promptForTest() {
        return prompt;
    }

    public static void simulateStaleForTest() {
        lastUpdate = ClashClient.now() - 30L - 1L;
    }

    public static void reset() {
        ClashClient.stop();
    }

    public static void tick(Minecraft client) {
        boolean on = ClashClient.isActive();
        KeyMapping[] keys = new KeyMapping[]{client.options.keyUp, client.options.keyLeft, client.options.keyDown, client.options.keyRight};
        for (int dir = 0; dir < 4; ++dir) {
            boolean pressed = false;
            while (keys[dir].consumeClick()) {
                pressed = true;
            }
            if (!pressed || !on) continue;
            ClientPlatform.send(new SnowNetworking.ClashPressC2S(dir));
        }
        if (on) {
            float urgency = 1.0f - Compat.clamp((float)(endAt - ClashClient.now()) / (float)totalTicks, 0.0f, 1.0f);
            ScreenShake.setRumble(0.12f + (float)needed * 0.015f + urgency * 0.2f);
        }
    }

    public static void render(GuiGraphicsExtractor ctx, DeltaTracker tick) {
        Minecraft client = Minecraft.getInstance();
        if (ClientCompat.hudHidden(client) || FlashbackCompat.inReplay()) {
            return;
        }
        int cx = ctx.guiWidth() / 2;
        int top = ctx.guiHeight() / 2 + 14;
        long t = ClashClient.now();
        if (!ClashClient.isActive()) {
            return;
        }
        long since = System.currentTimeMillis() - changedMs;
        float pop = Math.max(0.0f, 1.0f - (float)since / 140.0f);
        int half = 9 + Math.round(pop * 2.0f);
        int border = flashColor != 0 && since < 180L ? flashColor : -855638017;
        ctx.fill(cx - half - 1, top - 1, cx + half + 1, top + half * 2 + 1, border);
        ctx.fill(cx - half, top, cx + half, top + half * 2, -1072687072);
        ClashClient.drawBig(ctx, client, KEYS[prompt], cx, top + half, 1.5f + pop * 0.3f, -1);
        int barW = 100;
        int barH = 4;
        int bx = cx - barW / 2;
        int by = top + half * 2 + 6;
        shownPush = Mth.lerp((float)0.35f, (float)shownPush, (float)push);
        float p = Compat.clamp(shownPush / (float)needed, -1.0f, 1.0f);
        int markerX = Math.round((float)cx - p * ((float)barW / 2.0f));
        ctx.fill(bx - 1, by - 1, bx + barW + 1, by + barH + 1, -1879048192);
        ctx.fill(bx, by, bx + barW, by + barH, 0x60FFFFFF);
        if (markerX < cx) {
            ctx.fill(markerX, by, cx, by + barH, -9447169);
        } else if (markerX > cx) {
            ctx.fill(cx, by, markerX, by + barH, -38037);
        }
        ctx.fill(bx, by, bx + 2, by + barH, -9447169);
        ctx.fill(bx + barW - 2, by, bx + barW, by + barH, -38037);
        ctx.fill(cx, by - 1, cx + 1, by + barH + 1, -2130706433);
        ctx.fill(markerX - 2, by - 3, markerX + 2, by + barH + 3, -16777216);
        ctx.fill(markerX - 1, by - 2, markerX + 1, by + barH + 2, -1);
        int ticksLeft = (int)Math.max(0L, endAt - t);
        int tw = Math.round((float)barW * Compat.clamp((float)ticksLeft / (float)totalTicks, 0.0f, 1.0f));
        int timeColor = ticksLeft < 30 && ticksLeft / 3 % 2 == 0 ? -43691 : -1325400065;
        ctx.fill(cx - tw / 2, by + barH + 5, cx - tw / 2 + tw, by + barH + 6, timeColor);
    }

    private static void drawBig(GuiGraphicsExtractor ctx, Minecraft client, String text, int x, int y, float scale, int color) {
        ctx.pose().pushMatrix();
        ctx.pose().translate((float)x, (float)y);
        ctx.pose().scale(scale, scale);
        ctx.centeredText(client.font, text, 0, -4, color);
        ctx.pose().popMatrix();
    }
}

