package com.jaymospowers.client.power.zfighter.sky;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Solar;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.incursion.Incursion;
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
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.18.53, Andy's SevTech picks: "Planets in the Sky") A point of light in the night sky for each world whose star chart is
 * read, at a fixed place on the sky (right ascension and declination in {@link #SPOTS}) that turns with the stars through the
 * night. Client only: nothing is sent or kept but the charts the player has read. It is drawn over the world as the hud's
 * first layer, in the screen position of the star's direction (behind a ceiling or a hill it fades out: {@link #SEE_TICKS}),
 * and shines brighter and bigger for {@link #GLOW_TICKS} after a pod flight to the world, or home from it
 * ({@link #glow}). A world falling on one of them is a small red light beside it, and through a telescope a little picture of it, lights or
 * fires and all ({@link #falling}), whether that world's chart is read or not. The book page of a chart is opened here too. The Pale Moon has no light here: it is the moon the sky draws.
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

	/** A falling world beside another's light: its colour (rgb), and how wide it is through a telescope (degrees, half its width). */
	private static final int FALLING_RGB = 0xFF6A50;
	private static final double FALLING_HALF = 0.28;
	/** Its picture's cells are this wide (pixels), this many of them; and it's only drawn this far out from the middle of the glass (share of half the screen's height). */
	private static final int CELL = 64, CELLS = 5;
	private static final double GLASS = 0.85;
	/** By the world it falls on: whether the way to it is clear. */
	private static final boolean[] FALL_OPEN = new boolean[Charts.WORLDS];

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
		if (clock % SEE_TICKS == 0) {
			for (Incursion.State state : Incursion.seen()) {
				if (PodScope.lit(state.target())) {
					Vec3 dir = PodScope.falling(level, eye, state, turn);
					FALL_OPEN[state.target()] = dir.y > 0.0 && PodScope.fallingSeen(level, eye, state) && clear(level, player, eye, dir);
				}
			}
		}
		for (int world = 0; world < Charts.WORLDS; world++) {
			if ((read & 1 << world) == 0 || world == MOON || LostWorlds.seen(world)) {
				SEEN[world] = 0.0F;
				continue;
			}
			if (look) {
				Vec3 dir = direction(world, turn);
				OPEN[world] = dir.y > 0.0 && clear(level, player, eye, dir);
			}
			SEEN[world] = Mth.clamp(SEEN[world] + (OPEN[world] ? FADE : -FADE), 0.0F, 1.0F);
		}
	}

	private static boolean clear(ClientLevel level, LocalPlayer player, Vec3 eye, Vec3 dir) {
		return level.clip(new ClipContext(eye, eye.add(dir.scale(SEE_RANGE)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS;
	}

	// ---------------------------------------------------------------- drawing

	/** The view the lights are drawn into: which way it looks, and how wide. */
	private record View(Vec3 forward, Vec3 left, Vec3 up, double tan, double aspect, int width, int height) {
		static @Nullable View of(Minecraft minecraft, GuiGraphicsExtractor graphics, float partial) {
			Camera camera = minecraft.gameRenderer.mainCamera();
			double tan = Math.tan(Math.toRadians(camera.getFov()) / 2.0);
			int width = graphics.guiWidth(), height = graphics.guiHeight();
			if (tan <= 0.0 || width <= 0 || height <= 0) {
				return null;
			}
			Vec3[] axes = com.jaymospowers.client.power.zfighter.pod.ShipView.axes(vec(camera.leftVector()), vec(camera.upVector()), partial);
			return new View(vec(camera.forwardVector()), axes[0], axes[1], tan, width / (double)height, width, height);
		}

		/** Where {@code dir} is on the screen {x, y}; null off it. */
		int @Nullable [] at(Vec3 dir) {
			double depth = dir.dot(this.forward);
			if (depth < 0.05) {
				return null;
			}
			double nx = -dir.dot(this.left) / depth / (this.tan * this.aspect), ny = dir.dot(this.up) / depth / this.tan;
			return Math.abs(nx) > 1.0 || Math.abs(ny) > 1.0 ? null
				: new int[] {Math.round((float)(this.width / 2.0 * (1.0 + nx))), Math.round((float)(this.height / 2.0 * (1.0 - ny)))};
		}
	}

	/** Each world falling on one of the others: a small red light beside that one's, or through a telescope a picture of it. */
	private static void falling(GuiGraphicsExtractor graphics, View view, ClientLevel level, LocalPlayer player, double turn) {
		for (Incursion.State state : Incursion.seen()) {
			int[] at = PodScope.lit(state.target()) && FALL_OPEN[state.target()] ? view.at(PodScope.falling(level, player.getEyePosition(), state, turn)) : null;
			if (at == null) {
				continue;
			}
			if (!player.isScoping()) {
				point(graphics, at[0], at[1], FALLING_RGB, 0.7F, 1, 1.0F);
				continue;
			}
			int half = Math.max(2, (int)Math.round(Math.tan(Math.toRadians(FALLING_HALF)) / view.tan * view.height / 2.0));
			if (Math.hypot(at[0] - view.width / 2.0, at[1] - view.height / 2.0) + half > view.height / 2.0 * GLASS) {
				continue;
			}
			graphics.blit(RenderPipelines.GUI_TEXTURED, FallingWorldClient.PICTURE, at[0] - half, at[1] - half, FallingWorldClient.cell(state) * CELL, 0.0F,
				half * 2, half * 2, CELL, CELL, CELL * CELLS, CELL);
		}
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		if (!active(minecraft) || minecraft.gui.screen() != null) {
			// the hud is also drawn under a screen: the sky is for the open view only
			return;
		}
		ClientLevel level = minecraft.level;
		float partial = delta.getGameTimeDeltaPartialTick(false);
		float night = night(level, partial);
		boolean falling = !Incursion.seen().isEmpty();
		if (night <= 0.0F && !falling) {
			return;
		}
		int read = Charts.readMask(minecraft.player);
		if (read == 0 && !falling) {
			return;
		}
		View view = View.of(minecraft, graphics, partial);
		if (view == null) {
			return;
		}
		double turn = turn(level, partial);
		if (falling) {
			falling(graphics, view, level, minecraft.player, turn);
		}
		if (night <= 0.0F) {
			return;
		}
		for (int world = 0; world < Charts.WORLDS; world++) {
			if ((read & 1 << world) == 0 || SEEN[world] <= 0.0F) {
				continue;
			}
			int[] at = view.at(direction(world, turn));
			if (at == null) {
				continue;
			}
			int x = at[0], y = at[1];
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
