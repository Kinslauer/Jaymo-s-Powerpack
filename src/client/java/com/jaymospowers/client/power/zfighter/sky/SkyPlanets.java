package com.jaymospowers.client.power.zfighter.sky;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Solar;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.incursion.LostWorlds;
import com.jaymospowers.power.zfighter.sky.Charts;
import com.jaymospowers.power.zfighter.sky.PodScope;
import com.jaymospowers.power.zfighter.sky.Sky;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * (0.18.53, Andy's SevTech picks: "Planets in the Sky") A point of light in the night sky for each world whose star chart is
 * read, at a fixed place on the sky (right ascension and declination in {@link #SPOTS}) that turns with the stars through the
 * night. Client only: nothing is sent or kept but the charts the player has read. It is drawn over the world as the hud's
 * first layer, in the screen position of the star's direction (behind a ceiling or a hill it fades out: {@link #SEE_TICKS}),
 * and shines brighter and bigger for {@link #GLOW_TICKS} after a pod flight to the world, or home from it
 * ({@link #glow}). The book page of a chart is opened here too. The Pale Moon has no light here: it is the moon the sky draws.
 */
public final class SkyPlanets {
	// ---- tuning ----
	/** Per world (by destination index): right ascension and declination (degrees, {@link Solar#SKY}, the server looks there too), colour (rgb), and size (gui pixels). */
	private static final float[][] SPOTS = {
		{Solar.SKY[0][0], Solar.SKY[0][1], 0xE6EBFF, 1.0F}, // the Pale Moon: not drawn, it is the moon itself (MOON)
		{Solar.SKY[1][0], Solar.SKY[1][1], 0xFF7A4A, 1.0F}, // Rustfall: rust red
		{Solar.SKY[2][0], Solar.SKY[2][1], 0x9FE0FF, 1.0F}, // Glacia: ice blue
		{Solar.SKY[3][0], Solar.SKY[3][1], 0xFFB050, 1.0F}, // Cinder: ember orange
		{Solar.SKY[4][0], Solar.SKY[4][1], 0xB070FF, 0.8F}, // the Maw: a dim violet
		{Solar.SKY[5][0], Solar.SKY[5][1], 0x7FA8FF, 2.0F}, // the Verdant World: what shows from here is its blue giant, with the ring
	};
	/** The Pale Moon has no light of its own: it is the moon the sky already draws, and it moves round the sky on its month. */
	static final int MOON = ZFighterSpace.MOON;
	/** The world whose light wears the giant's ring (the Verdant World), and the ring's colour (rgb). */
	static final int RINGED = 5, RING_RGB = 0xD6E2EE;
	/** How long a world shines brighter after a flight to it or from it (ticks), and by how much. */
	static final int GLOW_TICKS = 6000;
	static final float GLOW_GAIN = 1.6F, BASE_LIGHT = 0.8F;
	/** How far (blocks) a star's line must run clear of blocks to be seen, how often it is checked (ticks), how fast it fades. */
	static final double SEE_RANGE = 160.0;
	static final int SEE_TICKS = 5;
	static final float FADE = 0.12F;
	/** The sky is dark enough to show a light when the sun is this far below the horizon (share of a quarter turn), over this span. */
	static final float DUSK_AT = 0.05F, DUSK_SPAN = 0.25F;
	/** The twinkle: how deep and how quickly (ticks). */
	static final float TWINKLE = 0.12F, TWINKLE_RATE = 0.07F;

	private static final float[] SEEN = new float[Charts.WORLDS];
	private static final boolean[] OPEN = new boolean[Charts.WORLDS];
	private static final long[] GLOWING_UNTIL = new long[Charts.WORLDS];
	private static long clock;

	private SkyPlanets() {
	}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(com.jaymospowers.power.zfighter.pod.PodLog.Show.TYPE,
			(payload, ctx) -> ctx.client().gui.setScreen(new BookViewScreen(new BookViewScreen.BookAccess(payload.pages()))));
		ClientPlayNetworking.registerGlobalReceiver(Sky.Page.TYPE,
			(payload, ctx) -> ctx.client().gui.setScreen(new BookViewScreen(new BookViewScreen.BookAccess(List.of(Charts.page(payload.world()))))));
		HudElementRegistry.attachElementBefore(VanillaHudElements.CROSSHAIR, JaymosPowers.id("sky_planets"), SkyPlanets::draw);
		ClientTickEvents.END_CLIENT_TICK.register(SkyPlanets::tick);
	}

	/** A pod flight to (or home from) {@code world} has begun: it shines brighter for a while. */
	public static void glow(int world) {
		if (world >= 0 && world < Charts.WORLDS) {
			GLOWING_UNTIL[world] = clock + GLOW_TICKS;
		}
	}

	// ---------------------------------------------------------------- where in the sky

	/** The turn of the sky from noon (radians): the sun is overhead at 0 and under the world at pi. */
	private static double turn(ClientLevel level, float partial) {
		long time = Math.floorMod(level.getOverworldClockTime(), 24000L);
		return Math.PI * 2.0 * ((time - 6000L + partial) / 24000.0);
	}

	/** How dark enough the sky is for a light to show (0: day, 1: night). */
	private static float night(ClientLevel level, float partial) {
		double below = -Math.cos(turn(level, partial));
		return Mth.clamp((float)((below - DUSK_AT) / DUSK_SPAN), 0.0F, 1.0F) * (1.0F - level.getRainLevel(partial));
	}

	/** The direction to {@code world}'s light now: east is +x, the sun's path across the sky is the x-y plane. */
	private static Vec3 direction(int world, double turn) {
		return PodScope.direction(world, turn);
	}

	private static boolean active(Minecraft minecraft) {
		return minecraft.level != null && minecraft.player != null && minecraft.level.dimension() == Level.OVERWORLD;
	}

	// ---------------------------------------------------------------- every tick: is each light in the clear?

	private static void tick(Minecraft minecraft) {
		clock++;
		if (!active(minecraft)) {
			return;
		}
		LocalPlayer player = minecraft.player;
		ClientLevel level = minecraft.level;
		int read = Charts.readMask(player);
		boolean look = clock % SEE_TICKS == 0 && night(level, 0.0F) > 0.0F;
		double turn = turn(level, 0.0F);
		Vec3 eye = player.getEyePosition();
		for (int world = 0; world < Charts.WORLDS; world++) {
			if ((read & 1 << world) == 0 || world == MOON || LostWorlds.seen(world)) {
				SEEN[world] = 0.0F;
				continue;
			}
			if (look) {
				Vec3 dir = direction(world, turn);
				OPEN[world] = dir.y > 0.0 && level.clip(new ClipContext(eye, eye.add(dir.scale(SEE_RANGE)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player))
					.getType() == HitResult.Type.MISS;
			}
			SEEN[world] = Mth.clamp(SEEN[world] + (OPEN[world] ? FADE : -FADE), 0.0F, 1.0F);
		}
	}

	// ---------------------------------------------------------------- drawing

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		if (!active(minecraft) || minecraft.gui.screen() != null) {
			// the hud is also drawn under a screen: the sky is for the open view only
			return;
		}
		ClientLevel level = minecraft.level;
		float partial = delta.getGameTimeDeltaPartialTick(false);
		float night = night(level, partial);
		if (night <= 0.0F) {
			return;
		}
		int read = Charts.readMask(minecraft.player);
		if (read == 0) {
			return;
		}
		Camera camera = minecraft.gameRenderer.mainCamera();
		double turn = turn(level, partial);
		float fov = camera.getFov();
		double tan = Math.tan(Math.toRadians(fov) / 2.0);
		int width = graphics.guiWidth(), height = graphics.guiHeight();
		if (tan <= 0.0 || width <= 0 || height <= 0) {
			return;
		}
		double aspect = width / (double)height;
		Vec3[] axes = com.jaymospowers.client.power.zfighter.pod.ShipView.axes(vec(camera.leftVector()), vec(camera.upVector()), partial);
		Vec3 forward = vec(camera.forwardVector()), left = axes[0], up = axes[1];
		for (int world = 0; world < Charts.WORLDS; world++) {
			if ((read & 1 << world) == 0 || SEEN[world] <= 0.0F) {
				continue;
			}
			Vec3 dir = direction(world, turn);
			double depth = dir.dot(forward);
			if (depth < 0.05) {
				continue;
			}
			double nx = -dir.dot(left) / depth / (tan * aspect), ny = dir.dot(up) / depth / tan;
			if (Math.abs(nx) > 1.0 || Math.abs(ny) > 1.0) {
				continue;
			}
			int x = Math.round((float)(width / 2.0 * (1.0 + nx))), y = Math.round((float)(height / 2.0 * (1.0 - ny)));
			boolean glowing = GLOWING_UNTIL[world] > clock;
			float twinkle = 1.0F - TWINKLE * (0.5F + 0.5F * Mth.sin((clock + partial) * TWINKLE_RATE + world * 1.7F));
			float light = night * SEEN[world] * twinkle * (glowing ? GLOW_GAIN : BASE_LIGHT);
			point(graphics, x, y, (int)SPOTS[world][2], Mth.clamp(light, 0.0F, 1.0F), glowing ? 2 : 1, SPOTS[world][3]);
			if (world == RINGED) {
				ring(graphics, x, y, Math.max(1, Math.round(SPOTS[world][3])), Mth.clamp(light, 0.0F, 1.0F));
			}
		}
	}

	private static Vec3 vec(org.joml.Vector3fc v) {
		return new Vec3(v.x(), v.y(), v.z());
	}

	/** A point of light: a bright core, with a fainter cross round it (longer when shining). */
	private static void point(GuiGraphicsExtractor graphics, int x, int y, int rgb, float light, int reach, float size) {
		int core = Math.max(1, Math.round(size));
		graphics.fill(x, y, x + core, y + core, colour(rgb, light));
		int halo = colour(rgb, light * 0.4F);
		for (int i = 1; i <= reach; i++) {
			int a = i == 1 ? halo : colour(rgb, light * 0.2F);
			graphics.fill(x - i, y, x - i + 1, y + core, a);
			graphics.fill(x + core + i - 1, y, x + core + i, y + core, a);
			graphics.fill(x, y - i, x + core, y - i + 1, a);
			graphics.fill(x, y + core + i - 1, x + core, y + core + i, a);
		}
	}

	/** The giant's ring: a short leaning dash out of each side of the point, low on the left and high on the right. */
	private static void ring(GuiGraphicsExtractor graphics, int x, int y, int core, float light) {
		int c = colour(RING_RGB, light * 0.7F);
		graphics.fill(x - 4, y + core, x - 1, y + core + 1, c);
		graphics.fill(x + core + 1, y - 1, x + core + 4, y, c);
	}

	private static int colour(int rgb, float alpha) {
		return Math.round(Mth.clamp(alpha, 0.0F, 1.0F) * 255.0F) << 24 | rgb & 0xFFFFFF;
	}
}
