package com.jaymospowers.client.combat;

import java.util.Map;
import java.util.UUID;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.LockOnClient;
import com.jaymospowers.client.mixin.BossBarsAccessor;
import com.jaymospowers.combat.Poise;
import com.jaymospowers.combat.Vulnerable;
import com.jaymospowers.client.hud.HudStyle;
import com.jaymospowers.client.hud.HudZones;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * (2026-12-09) The locked-on foe's posture bar ({@link Poise}), top middle of the screen. Andy: "there should be a sekiro
 * like posture bar that you can break", and on his page: only the foe you're locked on to, at the top middle (b2); none of
 * your own (b3); white, orange, red as it fills, flashing when one more of your blows would break it (b6). It fills from
 * both ends toward the middle, and fades out a moment after it has drained back.
 * <p>
 * (2026-12-24) Andy, sharing the INFERNO devlogs: "improve my UI and combat using these videos". Their foes carry a name, a
 * health bar and a thin stagger bar as one piece, so over the posture bar there can be the foe's name and health, what a
 * blow just took left pale for a moment ({@link #TRAIL_HOLD}) before it drains; a foe who dies empties it before it goes.
 * One with a boss bar of its own keeps to that. The name and health are off unless {@link FoeHealth} is
 * turned on.
 */
public final class PostureBar {
	/** Its size (gui pixels). */
	static final int WIDTH = 120, HEIGHT = 4;
	/** The health bar's height, and how far under the piece's top it and the posture bar are (the name on top). */
	static final int HEALTH_H = 5, HEALTH_Y = 11, POSTURE_Y = HEALTH_Y + HEALTH_H + 3;
	/** Its zone's row (nearest the top) and id. */
	private static final int ROW = 5;
	private static final String ID = "jaymospowers:foe_bar";
	/** How long it lingers after draining to nothing, then fades (ticks). */
	static final int LINGER = 40, FADE = 20;
	/** The flash: on and off this many ticks each. */
	static final int FLASH = 3;
	/** Lost health stays pale this long after a blow (seconds), then drains at this share of the bar a second. */
	static final float TRAIL_HOLD = 0.35F, TRAIL_SPEED = 0.9F;
	/** The name and health come in over this long as the lock lands, and stay this long over a dead foe (seconds). */
	static final float FADE_IN = 0.15F, DEAD_STAY = 0.9F, DEAD_FADE = 0.3F;
	static final int WHITE = 0xF2F2F2, ORANGE = 0xF29A2E, RED = 0xD8322B, BACK = 0x101010, EMPTY = 0x3A3A3A;
	/** The health bar: its fill, the lighter line along its top, and the trail. */
	static final int HEALTH = 0xFFB3202A, HEALTH_LIGHT = 0xFFE0555A, TRAIL = 0xFFF3D9B8;
	/** Vanilla's boss bars: the first one's top and each one's height (BossHealthOverlay). */
	private static final int BOSS_TOP = 12, BOSS_EACH = 19;

	private static final boolean KINGDOMS = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jaymoskingdoms");

	private static int shownId = -1;
	private static long lastFilled = Long.MIN_VALUE;
	private static float lastFill;
	/** The one on the bar, their health's share last frame and its trail, and (seconds) how long shown, since a blow and since they died. */
	private static @Nullable LivingEntity foe;
	private static float health, trail, shownFor, sinceBlow, sinceDeath;
	private static long lastFrame;

	private PostureBar() {
	}

	public static void init() {
		HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS, JaymosPowers.id("posture_bar"), PostureBar::render);
	}

	private static void render(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		long nanos = System.nanoTime();
		float dt = Mth.clamp((nanos - lastFrame) / 1.0E9F, 0.0F, 0.1F);
		lastFrame = nanos;
		if (minecraft.player == null || minecraft.level == null) {
			foe = null;
			shownId = -1;
			return;
		}
		LivingEntity target = LockOnClient.locked();
		if (target != null && !target.isAlive()) {
			target = null;
		}
		follow(target, minecraft, dt);
		boolean named = foe != null && FoeHealth.on() && !bossBarred(minecraft, foe);
		if (target == null) {
			shownId = -1;
		}
		if (target == null && !named) {
			return;
		}
		int height = named ? POSTURE_Y + HEIGHT + 1 : HEIGHT + 2;
		float posture = target == null ? 0.0F : postureAlpha(target, minecraft.level.getGameTime());
		if (!named && posture <= 0.0F) {
			HudZones.rest(HudZones.TOP, ID, ROW, WIDTH + 2, height);
			return;
		}
		int[] at = HudZones.place(HudZones.TOP, ID, ROW, WIDTH + 2, height);
		if (at == null) {
			return;
		}
		int x = at[0] + 1, y = at[1] + bossRoom(minecraft);
		if (named) {
			float alpha = target != null ? Mth.clamp(shownFor / FADE_IN, 0.0F, 1.0F) : Mth.clamp((DEAD_STAY - sinceDeath) / DEAD_FADE, 0.0F, 1.0F);
			health(graphics, minecraft.font, foe, x, y, alpha);
		}
		if (posture > 0.0F) {
			posture(graphics, target, minecraft, x, named ? y + POSTURE_Y : y + 1, posture);
		}
	}

	/** Keeps {@link #foe}, their health and its trail up with {@code target}: the locked foe, or null (then only the one who just died stays). */
	private static void follow(@Nullable LivingEntity target, Minecraft minecraft, float dt) {
		if (target != null && target != foe) {
			foe = target;
			health = trail = share(target);
			shownFor = 0.0F;
			sinceDeath = 0.0F;
			sinceBlow = TRAIL_HOLD;
		}
		if (foe == null) {
			return;
		}
		if (target == null) {
			sinceDeath += dt;
			if (!foe.isDeadOrDying() || foe.level() != minecraft.level || sinceDeath >= DEAD_STAY) {
				foe = null;
				return;
			}
		}
		shownFor += dt;
		sinceBlow += dt;
		float now = share(foe);
		if (now < health - 1.0E-4F) {
			sinceBlow = 0.0F;
		}
		health = now;
		if (trail > health && sinceBlow >= TRAIL_HOLD) {
			trail -= TRAIL_SPEED * dt;
		}
		trail = Math.max(trail, health);
	}

	private static float share(LivingEntity body) {
		return body.isDeadOrDying() ? 0.0F : Mth.clamp(body.getHealth() / Math.max(1.0F, body.getMaxHealth()), 0.0F, 1.0F);
	}

	/** The name, and the health bar under it. */
	private static void health(GuiGraphicsExtractor graphics, Font font, LivingEntity body, int x, int y, float alpha) {
		if (alpha <= 0.05F) {
			return;
		}
		String full = com.jaymospowers.core.Names.of(body).getString(), name = font.plainSubstrByWidth(full, WIDTH);
		HudStyle.centred(graphics, font, Component.literal(name), x + WIDTH / 2, y, ARGB.multiplyAlpha(HudStyle.TEXT, alpha));
		int top = y + HEALTH_Y;
		graphics.fill(x - 1, top - 1, x + WIDTH + 1, top + HEALTH_H + 1, ARGB.multiplyAlpha(0xFF000000 | BACK, alpha));
		graphics.fill(x, top, x + WIDTH, top + HEALTH_H, ARGB.multiplyAlpha(0xFF000000 | EMPTY, alpha));
		// (anyone still alive keeps at least a pixel)
		int left = Mth.ceil(WIDTH * health), lost = Mth.ceil(WIDTH * trail);
		if (lost > left) {
			graphics.fill(x + left, top, x + lost, top + HEALTH_H, ARGB.multiplyAlpha(TRAIL, alpha));
		}
		if (left > 0) {
			graphics.fill(x, top, x + left, top + HEALTH_H, ARGB.multiplyAlpha(HEALTH, alpha));
			graphics.fill(x, top, x + left, top + 1, ARGB.multiplyAlpha(HEALTH_LIGHT, alpha));
		}
	}

	/** How strongly the posture bar shows (0: not at all): whole while it holds anything, then the linger and the fade. */
	private static float postureAlpha(LivingEntity target, long now) {
		if (target.getId() != shownId) {
			shownId = target.getId();
			lastFilled = Long.MIN_VALUE;
			lastFill = 0.0F;
		}
		float fill = Vulnerable.broken(target) ? 1.0F : Poise.fill(target);
		if (fill > 0.0F) {
			lastFilled = now;
			lastFill = fill;
			return 1.0F;
		}
		if (lastFilled == Long.MIN_VALUE || now - lastFilled > LINGER + FADE) {
			return 0.0F;
		}
		return 1.0F - Mth.clamp((now - lastFilled - LINGER) / (float) FADE, 0.0F, 1.0F);
	}

	private static void posture(GuiGraphicsExtractor graphics, LivingEntity target, Minecraft minecraft, int x, int y, float alpha) {
		long now = minecraft.level.getGameTime();
		boolean broken = Vulnerable.broken(target);
		float fill = broken ? 1.0F : Poise.fill(target);
		float shown = fill > 0.0F ? fill : Math.max(0.0F, lastFill * (1.0F - Mth.clamp((now - lastFilled) / (float) LINGER, 0.0F, 1.0F)));
		int a = Math.round(alpha * 255.0F) << 24;
		graphics.fill(x - 1, y - 1, x + WIDTH + 1, y + HEIGHT + 1, a | BACK);
		graphics.fill(x, y, x + WIDTH, y + HEIGHT, a | EMPTY);
		// from both ends toward the middle
		int half = Math.round(WIDTH / 2.0F * Mth.clamp(shown, 0.0F, 1.0F));
		int colour = colour(shown);
		boolean flash = broken || Poise.onEdge(target, minecraft.player);
		if (flash && (now / FLASH) % 2 == 0) {
			colour = broken ? WHITE : RED;
		}
		if (half > 0) {
			graphics.fill(x, y, x + half, y + HEIGHT, a | colour);
			graphics.fill(x + WIDTH - half, y, x + WIDTH, y + HEIGHT, a | colour);
		}
		// the middle mark, where the two halves meet as it breaks
		graphics.fill(x + WIDTH / 2, y - 1, x + WIDTH / 2 + 1, y + HEIGHT + 1, a | (broken ? RED : 0x8A8A8A));
	}

	private static Map<UUID, LerpingBossEvent> bossBars(Minecraft minecraft) {
		return ((BossBarsAccessor)minecraft.gui.hud.getBossOverlay()).jaymospowers$bossBars();
	}

	/** Whether {@code body}'s health is on a boss bar already (one bearing its name). */
	private static boolean bossBarred(Minecraft minecraft, LivingEntity body) {
		Map<UUID, LerpingBossEvent> bars = bossBars(minecraft);
		if (bars.isEmpty()) {
			return false;
		}
		String own = body.getName().getString(), shown = body.getDisplayName().getString();
		for (LerpingBossEvent bar : bars.values()) {
			String name = bar.getName().getString();
			if (name.equals(own) || name.equals(shown)) {
				return true;
			}
		}
		return false;
	}

	/** How far down the boss bars push it when nothing else makes the top zone's room for them (Kingdoms' experience meter does). */
	private static int bossRoom(Minecraft minecraft) {
		int bars = KINGDOMS ? 0 : bossBars(minecraft).size();
		return bars == 0 ? 0 : BOSS_TOP + BOSS_EACH * bars + 2 - HudZones.TOP_Y;
	}

	/** White, orange, red as it fills. */
	static int colour(float fill) {
		if (fill < 0.5F) {
			return lerp(WHITE, ORANGE, fill / 0.5F);
		}
		return lerp(ORANGE, RED, Mth.clamp((fill - 0.5F) / 0.4F, 0.0F, 1.0F));
	}

	private static int lerp(int from, int to, float t) {
		int r = Math.round(Mth.lerp(t, from >> 16 & 0xFF, to >> 16 & 0xFF));
		int g = Math.round(Mth.lerp(t, from >> 8 & 0xFF, to >> 8 & 0xFF));
		int b = Math.round(Mth.lerp(t, from & 0xFF, to & 0xFF));
		return r << 16 | g << 8 | b;
	}
}
