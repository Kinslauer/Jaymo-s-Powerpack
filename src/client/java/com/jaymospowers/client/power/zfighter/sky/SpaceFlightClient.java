package com.jaymospowers.client.power.zfighter.sky;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.sky.Charts;
import com.jaymospowers.power.zfighter.sky.PodScope;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * What a flyer sees of {@link SpaceFlight}, the crossing to the far worlds without a pod. Near the top of the high sky, every far
 * world's light is bracketed on the sky in its own colour, and the one you face is named with the experience level it asks
 * (green when you have it). The crossing itself: the stars stream past out of the middle of the view, faster as it goes on,
 * under "Leaving Home" and where you're bound, and the view goes dark at the end and opens again on the other side. Coming down
 * into a world's air, the edges of the view glow with the heat: fire-orange when you're burning, the ki's pale blue when a
 * fighter's ki is holding it off.
 */
public final class SpaceFlightClient {
	// ---- tuning ----
	/** How long (ticks) the marks stay after the server last said you were near the way out. */
	static final int AIM_HOLD = 12;
	/** Each far world's colour (rgb), by destination index, as its light in the night sky ({@code SkyPlanets}). */
	static final int[] RGB = {0xE6EBFF, 0xFF7A4A, 0x9FE0FF, 0xFFB050, 0xB070FF, 0x7FA8FF};
	/** The bracket round a world's light: its half-size and arm length (gui pixels), plain and when faced. */
	static final int MARK = 5, MARK_AIMED = 8, ARM = 3;
	/** Streaming stars: how many, and how far out they reach (share of the screen's half-diagonal). */
	static final int STREAKS = 110;
	static final float REACH = 1.15F;
	/** The dark at the end of a crossing (ticks going dark) and on the other side (ticks coming back). */
	static final int FADE_OUT = 12, FADE_IN = 24;
	/** How long (ticks) the heat glow hangs after each second of reentry, and how deep it runs in from the edges (share of the height). */
	static final int HEAT_HOLD = 24;
	static final float HEAT_DEPTH = 0.22F;
	static final int BURN_RGB = 0xFF6A1E, SHELL_RGB = 0x8FD8FF;

	private static long clock;
	private static long aimUntil;
	private static int aimWorld = -1, aimNeed;
	private static boolean aimReady;
	private static long crossStart = -1L;
	private static int crossTicks = 1, crossFrom, crossTo;
	private static long heatUntil;
	private static boolean shelled;

	private SpaceFlightClient() {
	}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(SpaceFlight.Aim.TYPE, (payload, ctx) -> {
			aimUntil = clock + AIM_HOLD;
			aimWorld = payload.world();
			aimNeed = payload.need();
			aimReady = payload.ready();
		});
		ClientPlayNetworking.registerGlobalReceiver(SpaceFlight.Cross.TYPE, (payload, ctx) -> {
			crossStart = clock;
			crossTicks = Math.max(1, payload.ticks());
			crossFrom = payload.from();
			crossTo = payload.to();
			aimUntil = 0L;
		});
		ClientPlayNetworking.registerGlobalReceiver(SpaceFlight.Heat.TYPE, (payload, ctx) -> {
			heatUntil = clock + HEAT_HOLD;
			shelled = payload.shelled();
		});
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			clock++;
			if (minecraft.level == null) {
				crossStart = -1L;
				aimUntil = 0L;
				heatUntil = 0L;
			}
		});
		HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, JaymosPowers.id("space_flight"), SpaceFlightClient::draw);
	}

	private static Component place(int world) {
		return Component.translatable("space.jaymospowers.dest." + (world < 0 || world >= ZFighterSpace.DESTS.length ? "home" : ZFighterSpace.DESTS[world].key()));
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null || minecraft.player == null) {
			return;
		}
		float partial = delta.getGameTimeDeltaPartialTick(false);
		heat(graphics, partial);
		if (crossStart >= 0L && clock - crossStart < crossTicks + FADE_IN) {
			crossing(minecraft, graphics, clock - crossStart + partial);
			return;
		}
		if (clock < aimUntil && minecraft.gui.screen() == null) {
			marks(minecraft, graphics, partial);
		}
	}

	// ---------------------------------------------------------------- the worlds marked on the sky

	private static void marks(Minecraft minecraft, GuiGraphicsExtractor graphics, float partial) {
		Camera camera = minecraft.gameRenderer.mainCamera();
		double tan = Math.tan(Math.toRadians(camera.getFov()) / 2.0);
		int width = graphics.guiWidth(), height = graphics.guiHeight();
		if (tan <= 0.0 || width <= 0 || height <= 0) {
			return;
		}
		double aspect = width / (double) height;
		Vec3 forward = vec(camera.forwardVector()), left = vec(camera.leftVector()), up = vec(camera.upVector());
		double turn = PodScope.turn(minecraft.level.getOverworldClockTime(), partial);
		for (int world = 0; world < Charts.WORLDS; world++) {
			Vec3 dir = PodScope.direction(world, turn);
			double depth = dir.dot(forward);
			if (depth < 0.05) {
				continue;
			}
			double nx = -dir.dot(left) / depth / (tan * aspect), ny = dir.dot(up) / depth / tan;
			if (Math.abs(nx) > 1.0 || Math.abs(ny) > 1.0) {
				continue;
			}
			int x = Math.round((float) (width / 2.0 * (1.0 + nx))), y = Math.round((float) (height / 2.0 * (1.0 - ny)));
			boolean aimed = world == aimWorld;
			bracket(graphics, x, y, aimed ? MARK_AIMED : MARK, colour(RGB[world], aimed ? 1.0F : 0.5F));
			if (aimed) {
				graphics.centeredText(minecraft.font, place(world), x, y + MARK_AIMED + 4, colour(RGB[world], 1.0F));
				graphics.centeredText(minecraft.font, Component.translatable(aimReady ? "hud.jaymospowers.space_flight.need"
					: "hud.jaymospowers.space_flight.need_more", aimNeed), x, y + MARK_AIMED + 15, aimReady ? 0xFF7CFF8C : 0xFFFF6A5A);
			}
		}
	}

	/** Four corner ticks round (x, y). */
	private static void bracket(GuiGraphicsExtractor graphics, int x, int y, int half, int argb) {
		for (int sx = -1; sx <= 1; sx += 2) {
			for (int sy = -1; sy <= 1; sy += 2) {
				int cx = x + sx * half, cy = y + sy * half;
				graphics.fill(Math.min(cx, cx - sx * ARM), cy, Math.max(cx, cx - sx * ARM) + 1, cy + 1, argb);
				graphics.fill(cx, Math.min(cy, cy - sy * ARM), cx + 1, Math.max(cy, cy - sy * ARM) + 1, argb);
			}
		}
	}

	// ---------------------------------------------------------------- the crossing

	private static void crossing(Minecraft minecraft, GuiGraphicsExtractor graphics, float since) {
		int width = graphics.guiWidth(), height = graphics.guiHeight();
		if (since < crossTicks) {
			float t = since / crossTicks;
			stars(graphics, width, height, since, t);
			float text = Mth.clamp(since / 10.0F, 0.0F, 1.0F) * Mth.clamp((crossTicks - since) / 8.0F, 0.0F, 1.0F);
			if (text > 0.05F) {
				graphics.centeredText(minecraft.font, Component.translatable("hud.jaymospowers.space_flight.leaving", place(crossFrom)), width / 2,
					height / 2 - 34, colour(0xFFFFFF, text));
				graphics.centeredText(minecraft.font, Component.translatable("hud.jaymospowers.space_flight.bound", place(crossTo)), width / 2,
					height / 2 - 22, colour(crossTo >= 0 && crossTo < RGB.length ? RGB[crossTo] : 0xBFD4FF, text * 0.85F));
			}
			float dark = (since - (crossTicks - FADE_OUT)) / FADE_OUT;
			if (dark > 0.0F) {
				graphics.fill(0, 0, width, height, colour(0x000000, Mth.clamp(dark, 0.0F, 1.0F)));
			}
			return;
		}
		float open = 1.0F - (since - crossTicks) / FADE_IN;
		graphics.fill(0, 0, width, height, colour(0x000000, Mth.clamp(open, 0.0F, 1.0F)));
		if (open > 0.05F) {
			graphics.centeredText(minecraft.font, place(crossTo), width / 2, height / 2 - 34, colour(0xFFFFFF, open));
		}
	}

	/** Stars streaming out of the middle of the view: longer and quicker as the crossing goes on. */
	private static void stars(GuiGraphicsExtractor graphics, int width, int height, float since, float t) {
		float cx = width / 2.0F, cy = height / 2.0F;
		float most = (float) Math.sqrt(cx * cx + cy * cy) * REACH;
		float build = Mth.clamp(t * 3.0F, 0.0F, 1.0F);
		for (int i = 0; i < STREAKS; i++) {
			float angle = hash(i * 3 + 1) * Mth.TWO_PI;
			float speed = 0.006F + hash(i * 3 + 2) * 0.012F;
			float p = frac(hash(i * 3 + 3) + since * speed * (1.0F + t * 3.0F));
			float r = p * p * most;
			float length = 1.0F + r * (0.05F + t * 0.25F);
			float cos = Mth.cos(angle), sin = Mth.sin(angle);
			int argb = colour(0xFFFFFF, p * build * 0.9F);
			for (float s = 0.0F; s <= length; s += 1.5F) {
				int x = Math.round(cx + cos * (r + s)), y = Math.round(cy + sin * (r + s));
				if (x >= 0 && y >= 0 && x < width && y < height) {
					graphics.fill(x, y, x + 1, y + 1, argb);
				}
			}
		}
	}

	// ---------------------------------------------------------------- reentry

	/** The edges of the view glowing with the heat of coming down. */
	private static void heat(GuiGraphicsExtractor graphics, float partial) {
		float left = (heatUntil - clock - partial) / HEAT_HOLD;
		if (left <= 0.0F) {
			return;
		}
		float strength = Mth.clamp(left * 1.5F, 0.0F, 1.0F) * (0.8F + 0.2F * Mth.sin((clock + partial) * 0.9F));
		int rgb = shelled ? SHELL_RGB : BURN_RGB;
		int width = graphics.guiWidth(), height = graphics.guiHeight();
		int depth = Math.max(8, Math.round(height * HEAT_DEPTH));
		graphics.fillGradient(0, 0, width, depth, colour(rgb, 0.45F * strength), colour(rgb, 0.0F));
		graphics.fillGradient(0, height - depth, width, height, colour(rgb, 0.0F), colour(rgb, 0.7F * strength));
		int steps = 8;
		for (int i = 0; i < steps; i++) {
			int a = depth * i / steps, b = depth * (i + 1) / steps;
			int c = colour(rgb, 0.5F * strength * (1.0F - i / (float) steps));
			graphics.fill(a, 0, b, height, c);
			graphics.fill(width - b, 0, width - a, height, c);
		}
	}

	// ---------------------------------------------------------------- helpers

	private static float hash(int n) {
		int h = n * 0x9E3779B1;
		h ^= h >>> 15;
		h *= 0x85EBCA6B;
		h ^= h >>> 13;
		return (h & 0xFFFFFF) / (float) 0x1000000;
	}

	private static float frac(float v) {
		return v - (float) Math.floor(v);
	}

	private static Vec3 vec(org.joml.Vector3fc v) {
		return new Vec3(v.x(), v.y(), v.z());
	}

	private static int colour(int rgb, float alpha) {
		return Math.round(Mth.clamp(alpha, 0.0F, 1.0F) * 255.0F) << 24 | rgb & 0xFFFFFF;
	}
}
