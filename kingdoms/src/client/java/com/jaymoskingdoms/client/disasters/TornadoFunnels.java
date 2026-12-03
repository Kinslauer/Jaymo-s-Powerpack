package com.jaymoskingdoms.client.disasters;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.astronomy.SunMoon;
import com.jaymoskingdoms.disasters.Storms;
import com.jaymoskingdoms.disasters.Tornado;
import com.jaymoskingdoms.disasters.Tornadoes;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Tornadoes drawn as solid things (Andy's Disasterpiece picks): a tapered funnel of turning cloud that reaches up into
 * the storm, leaning back along its track and bending as its foot turns ({@link Tornado#centreX}), a monster's a broad
 * wedge; the lowered wall cloud it hangs from; a skirt of dust and torn-up ground whirling round its foot (a waterspout's
 * a column of spray); and a soft shadow cast across the land away from the Sun. While a tornado still gathers in the
 * cloud ({@link Tornado#gathering}) the sky round it closes into one black deck ({@link #gloom}, read by
 * {@link CloudDecks}), thunder rolls, and a stub of funnel feels its way down before the whole of it comes to the ground.
 *
 * <p>All of it is geometry in the world (two shells, a dense inner one and a thin outer one, so the edge is soft), so it
 * looks the same with or without a shader pack. {@link StormsClient}'s wisps and debris still whirl round it.
 */
public final class TornadoFunnels {
	private static final Identifier FUNNEL = JaymosKingdoms.id("textures/skies/funnel.png");
	private static final Identifier WHITE = JaymosKingdoms.id("textures/astronomy/white.png");
	private static final int FULL_BRIGHT = 15728880;
	/** Funnels are drawn this far off (blocks), fading out over the last {@link #VIEW_FADE}. */
	static final double VIEW = 420.0, VIEW_FADE = 80.0;
	/** Rings up the funnel and sides round it (fewer for a dust devil, and in low-end mode). */
	static final int RINGS = 26, SIDES = 22, RINGS_SMALL = 12, SIDES_SMALL = 12;
	/** The funnel reaches up to this height (the storm deck's belly), at least this far and at most this far over its foot. */
	static final float CLOUD_BELLY = StormsClient.CLOUD_Y - 20.0F, LEAST_REACH = 25.0F, ABOVE_HEIGHT = 30.0F;
	/** The outer shell's size (times the inner's radius) and how solid each shell is. */
	static final float OUTER = 1.22F, INNER_ALPHA = 0.9F, OUTER_ALPHA = 0.38F, DEVIL_ALPHA = 0.55F, FIRE_ALPHA = 0.85F;
	/** A fire whirl's flame reaches this high up it (blocks); above, it's smoke. */
	static final float FIRE_HIGH = 9.0F;
	/** How fast each shell's streaks turn (texture widths a tick) and rise (texture heights a tick). */
	static final float SPIN_INNER = 0.022F, SPIN_OUTER = 0.012F, RISE = 0.006F;
	/** How much the funnel's edge bulges in and out as it turns. */
	static final float WOBBLE = 0.07F;
	/** The top share of the funnel that fades up into the cloud. */
	static final float FADE_TOP = 0.22F;
	/** The wall cloud: how far out it spreads (times the funnel's top radius), how far it hangs below the deck. */
	static final float WALL_SPREAD = 2.7F, WALL_HANG = 14.0F;
	/** Dust skirt: how wide it is at the ground (times the foot's radius), how high it rises (blocks, plus a share of the core). */
	static final float SKIRT_WIDE = 2.1F, SKIRT_HIGH = 3.0F, SKIRT_CORE = 0.7F;
	/** A waterspout's spray column: how wide (times the foot) and how high (blocks, by size). */
	static final float SPRAY_WIDE = 1.7F;
	static final float[] SPRAY_HIGH = {8.0F, 16.0F, 24.0F};
	/** Before it touches down: how far down the stub of funnel reaches (share of its height) at the end of the gathering. */
	static final float STUB = 0.35F;
	/** Once down, the funnel reaches the ground over this share of its forming time. */
	static final float DESCENT = 0.4F;
	/** Snaking as it ropes out: how far (share of its height) and how many bends. */
	static final float SNAKE = 0.05F, SNAKE_BENDS = 0.09F;
	/** The shadow: how long it may stretch (blocks), its steps along the ground, and how dark it is at most. */
	static final float SHADOW_LONGEST = 140.0F, SHADOW_STEP = 3.0F, SHADOW_DARK = 0.32F;
	/** Gloom: how far a tornado closes the sky over (blocks from its foot), fully within this much, and how fast it eases. */
	static final double GLOOM_REACH = 320.0, GLOOM_FULL = 90.0;
	static final float GLOOM_EASE = 0.008F;
	/** Thunder while it gathers: at most this often (ticks), heard this far. */
	static final int THUNDER_EVERY = 50;
	static final double THUNDER_NEAR = 260.0;

	/** How closed over the sky round the camera is by a tornado gathering or on the ground (0 none, 1 a black deck). */
	public static float gloom;
	/** (Disasterpiece picks, w-signs) How green the sky has turned round the camera over a tornado (0..1), and how hushed
	 * the rain and wind are just before it comes down (0..1). */
	public static float green, hush;
	/** The green: how far from a tornado it reaches (blocks) and how fast it eases; the hush: how near, how fast it falls and lifts. */
	static final double GREEN_REACH = 360.0, HUSH_REACH = 240.0;
	static final float GREEN_EASE = 0.006F, HUSH_IN = 0.08F, HUSH_OUT = 0.04F;
	private static long lastThunder;

	private TornadoFunnels() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(TornadoFunnels::tick);
		LevelRenderEvents.COLLECT_SUBMITS.register(TornadoFunnels::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> gloom = green = hush = 0.0F);
	}

	private static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level == null || minecraft.isPaused()) {
			return;
		}
		float target = 0.0F, greenTo = 0.0F, hushTo = 0.0F;
		if (level.dimension() == Level.OVERWORLD) {
			Vec3 eye = minecraft.gameRenderer.mainCamera().position();
			long now = level.getGameTime();
			for (Tornado t : Storms.CLIENT_TORNADOES) {
				if (t.size == Tornado.DUST_DEVIL) {
					continue;
				}
				double d = Math.sqrt((t.x - eye.x) * (t.x - eye.x) + (t.z - eye.z) * (t.z - eye.z));
				float near = 1.0F - (float)Mth.clamp((d - GLOOM_FULL) / (GLOOM_REACH - GLOOM_FULL), 0.0, 1.0);
				// it closes over as it gathers, stays black while it's down, and opens again as it ropes out
				float strength = t.gathering() ? t.gathered() : Math.max(0.3F, t.formed());
				if (t.age > t.life / 2) {
					strength = t.formed();
				}
				target = Math.max(target, near * strength);
				// the sickly green light under it, deepest while it gathers
				float greenNear = 1.0F - (float)Mth.clamp((d - GLOOM_FULL) / (GREEN_REACH - GLOOM_FULL), 0.0, 1.0);
				greenTo = Math.max(greenTo, greenNear * (t.gathering() ? t.gathered() : 0.6F * t.formed()));
				if (t.gathering() && t.age >= Tornadoes.HUSH_FROM && t.age < Tornadoes.ROAR_AT && d < HUSH_REACH) {
					hushTo = 1.0F;
				}
				if (t.gathering() && d < THUNDER_NEAR && now - lastThunder > THUNDER_EVERY && level.getRandom().nextInt(25) == 0) {
					lastThunder = now;
					level.playLocalSound(t.x, eye.y + 40.0, t.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER, 5.0F,
						0.5F + level.getRandom().nextFloat() * 0.2F, false);
				}
			}
		}
		gloom += Mth.clamp(target - gloom, -GLOOM_EASE, GLOOM_EASE);
		green += Mth.clamp(greenTo - green, -GREEN_EASE, GREEN_EASE);
		hush += Mth.clamp(hushTo - hush, -HUSH_OUT, HUSH_IN);
	}

	private static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null || level.dimension() != Level.OVERWORLD || Storms.CLIENT_TORNADOES.isEmpty()) {
			return;
		}
		Vec3 camera = context.levelState().cameraRenderState.pos;
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		float time = level.getGameTime() + partial;
		Vec3 sun = SunMoon.sun(level, camera);
		float day = Mth.clamp(((float)sun.y + 0.12F) / 0.35F, 0.0F, 1.0F);
		float light = Mth.lerp(day, 0.13F, 1.0F) * (1.0F - 0.35F * gloom);
		boolean low = CloudDecks.lowEnd();
		PoseStack poseStack = context.poseStack();
		for (Tornado t : Storms.CLIENT_TORNADOES) {
			double fx = t.x + t.vx * partial, fz = t.z + t.vz * partial;
			double dist = Math.sqrt((fx - camera.x) * (fx - camera.x) + (fz - camera.z) * (fz - camera.z));
			if (dist > VIEW) {
				continue;
			}
			float seen = (float)Mth.clamp((VIEW - dist) / VIEW_FADE, 0.0, 1.0);
			draw(context, poseStack, level, t, fx, fz, camera, time, light, seen, sun, day, low);
		}
	}

	/** One tornado: its shadow, wall cloud, funnel (both shells), and skirt or spray. */
	private static void draw(LevelRenderContext context, PoseStack poseStack, ClientLevel level, Tornado t, double fx, double fz, Vec3 camera, float time,
		float light, float seen, Vec3 sun, float day, boolean low) {
		boolean devil = t.size == Tornado.DUST_DEVIL;
		float formed = t.formed(), gathered = t.gathered();
		// how far it stands: up to the storm's belly, never stubby on a mountain nor far above its own height
		final float reach = devil ? t.height() : Mth.clamp(CLOUD_BELLY - (float)t.y, LEAST_REACH, t.height() + ABOVE_HEIGHT);
		// how far down it has come: a stub feeling down while it gathers, then all the way once down
		float down;
		if (t.gathering()) {
			down = STUB * gathered * gathered;
		} else {
			down = devil ? 1.0F : Math.min(1.0F, STUB + (1.0F - STUB) * t.age / (com.jaymoskingdoms.disasters.Tornadoes.FORM_TICKS * DESCENT));
		}
		boolean grounded = down >= 0.999F;
		float alphaAll = seen * (t.fire ? FIRE_ALPHA : devil ? DEVIL_ALPHA : 1.0F) * (t.gathering() ? gathered : 1.0F);
		if (alphaAll <= 0.01F) {
			return;
		}
		// the lean, taken as of this frame (the top lags the foot, so it doesn't move with it between ticks)
		double topX = t.topX, topZ = t.topZ;
		double leanX = topX - fx, leanZ = topZ - fz, lean = Math.sqrt(leanX * leanX + leanZ * leanZ);
		// snaking sideways as it ropes out: across the lean, or across its track if it barely leans
		double sideX, sideZ;
		if (lean > 0.5) {
			sideX = -leanZ / lean;
			sideZ = leanX / lean;
		} else {
			double v = Math.max(1.0E-4, Math.sqrt(t.vx * t.vx + t.vz * t.vz));
			sideX = -t.vz / v;
			sideZ = t.vx / v;
		}
		float snake = t.age > t.life / 2 && !devil ? (1.0F - formed) * t.height() * SNAKE : 0.0F;
		int rings = devil || low ? RINGS_SMALL : RINGS, sides = devil || low ? SIDES_SMALL : SIDES;
		// colours: a dark grey funnel (browner at its foot), a dust devil's sand, a waterspout's spray-white
		float[] tone;
		if (t.fire) {
			tone = new float[]{0.2F, 0.18F, 0.17F};
		} else if (t.water) {
			tone = new float[]{0.72F, 0.77F, 0.82F};
		} else if (devil) {
			tone = new float[]{0.74F, 0.64F, 0.47F};
		} else {
			tone = new float[]{0.44F, 0.45F, 0.47F};
		}
		BlockState ground = level.getBlockState(BlockPos.containing(fx, t.y - 1.0, fz));
		int groundColour = ground.getMapColor(level, BlockPos.containing(fx, t.y - 1.0, fz)).col;
		float gr = ((groundColour >> 16) & 255) / 255.0F, gg = ((groundColour >> 8) & 255) / 255.0F, gb = (groundColour & 255) / 255.0F;
		if (!devil && !t.water && grounded) {
			shadow(context, poseStack, level, t, fx, fz, reach, camera, sun, day, alphaAll);
		}
		if (!devil) {
			wall(context, poseStack, t, fx, fz, reach, camera, time, light, alphaAll * Math.max(gathered, 0.0F));
		}
		final float[] colour = tone;
		final double sx = sideX, sz = sideZ;
		final float snaked = snake, from = 1.0F - down;
		for (int shell = 0; shell < 2; shell++) {
			boolean outer = shell == 1;
			float widen = outer ? OUTER : 1.0F;
			float shellAlpha = alphaAll * (outer ? OUTER_ALPHA : INNER_ALPHA);
			float spin = time * (outer ? SPIN_OUTER : SPIN_INNER) * (devil ? 2.0F : 1.0F), rise = time * RISE;
			context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(FUNNEL), (pose, buffer) -> {
				for (int i = 0; i < rings; i++) {
					tube(buffer, pose, t, fx, fz, reach, camera, time, light, colour, gr, gg, gb, sx, sz, snaked, rings, sides, i, from, widen, shellAlpha, spin, rise);
				}
			});
		}
		if (grounded) {
			if (t.water) {
				spray(context, poseStack, t, fx, fz, camera, time, light, alphaAll);
			} else {
				skirt(context, poseStack, t, fx, fz, camera, time, light, alphaAll, gr, gg, gb, devil);
			}
		}
	}

	/** One band of a funnel's shell, ring {@code i} to {@code i + 1}, drawn only where the funnel has come down to. */
	private static void tube(VertexConsumer buffer, PoseStack.Pose pose, Tornado t, double fx, double fz, float reach, Vec3 camera, float time, float light,
		float[] tone, float gr, float gg, float gb, double sideX, double sideZ, float snake, int rings, int sides, int i, float from, float widen, float shellAlpha,
		float spin, float rise) {
		float s0 = i / (float)rings, s1 = (i + 1) / (float)rings;
		if (s1 <= from) {
			return;
		}
		s0 = Math.max(s0, from);
		for (int j = 0; j < sides; j++) {
			float a0 = j / (float)sides, a1 = (j + 1) / (float)sides;
			ring(buffer, pose, t, fx, fz, reach, camera, time, light, tone, gr, gg, gb, sideX, sideZ, snake, s0, a0, from, widen, shellAlpha, spin, rise);
			ring(buffer, pose, t, fx, fz, reach, camera, time, light, tone, gr, gg, gb, sideX, sideZ, snake, s0, a1, from, widen, shellAlpha, spin, rise);
			ring(buffer, pose, t, fx, fz, reach, camera, time, light, tone, gr, gg, gb, sideX, sideZ, snake, s1, a1, from, widen, shellAlpha, spin, rise);
			ring(buffer, pose, t, fx, fz, reach, camera, time, light, tone, gr, gg, gb, sideX, sideZ, snake, s1, a0, from, widen, shellAlpha, spin, rise);
		}
	}

	/** One corner of a shell: {@code s} up the funnel (0 foot, 1 top), {@code a} round it (0..1). */
	private static void ring(VertexConsumer buffer, PoseStack.Pose pose, Tornado t, double fx, double fz, float reach, Vec3 camera, float time, float light,
		float[] tone, float gr, float gg, float gb, double sideX, double sideZ, float snake, float s, float a, float from, float widen, float shellAlpha, float spin,
		float rise) {
		float h = s * reach;
		// the funnel's shape and lean are its own (by its own height); its reach up to the cloud is how far it's drawn
		float hs = s * t.height();
		float angle = a * Mth.TWO_PI;
		float wobble = 1.0F + WOBBLE * Mth.sin(angle * 3.0F + h * 0.15F - time * 0.3F);
		float r = Math.max(0.5F, t.radiusAt(hs)) * widen * wobble;
		float bend = t.bend(hs);
		double cx = fx + (t.topX - fx) * bend + sideX * snake * Mth.sin(h * SNAKE_BENDS + time * 0.04F + t.id);
		double cz = fz + (t.topZ - fz) * bend + sideZ * snake * Mth.sin(h * SNAKE_BENDS + time * 0.04F + t.id);
		float nx = Mth.cos(angle), nz = Mth.sin(angle);
		float x = (float)(cx + nx * r - camera.x), y = (float)(t.y + h - camera.y), z = (float)(cz + nz * r - camera.z);
		// browner near the ground where it's full of dirt (or the colour of whatever ground it's tearing at)
		float low = 1.0F - Math.min(1.0F, h / 22.0F);
		float dirt = t.water || t.fire ? 0.0F : 0.45F * low;
		float red = Mth.lerp(dirt, tone[0], gr * 0.7F), green = Mth.lerp(dirt, tone[1], gg * 0.7F), blue = Mth.lerp(dirt, tone[2], gb * 0.7F);
		if (t.water) {
			red += 0.15F * low;
			green += 0.13F * low;
			blue += 0.12F * low;
		}
		// it fades up into the cloud at the top, and its lowest edge is soft while it's still coming down
		float alpha = shellAlpha * Mth.clamp((1.0F - s) / FADE_TOP, 0.0F, 1.0F);
		if (from > 0.0F) {
			alpha *= Mth.clamp((s - from) / 0.08F, 0.0F, 1.0F);
		}
		red *= light;
		green *= light;
		blue *= light;
		if (t.fire) {
			// a fire whirl is flame low down, glowing through the dark, and black smoke above
			float flame = (1.0F - Math.min(1.0F, h / FIRE_HIGH)) * (0.75F + 0.25F * Mth.sin(time * 0.6F + a * 9.0F));
			red = Mth.lerp(flame, red, 1.0F);
			green = Mth.lerp(flame, green, 0.5F);
			blue = Mth.lerp(flame, blue, 0.12F);
		}
		int colour = ARGB.colorFromFloat(Mth.clamp(alpha, 0.0F, 1.0F), Mth.clamp(red, 0.0F, 1.0F), Mth.clamp(green, 0.0F, 1.0F), Mth.clamp(blue, 0.0F, 1.0F));
		float u = a * 2.0F + spin, v = hs / (t.height() * 0.5F) - rise;
		buffer.addVertex(pose, x, y, z).setColor(colour).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT).setNormal(pose, nx, 0.0F, nz);
	}

	/** The wall cloud: a low, broad, slowly turning cone under the storm deck that the funnel hangs from. */
	private static void wall(LevelRenderContext context, PoseStack poseStack, Tornado t, double fx, double fz, float reach, Vec3 camera, float time, float light,
		float alpha) {
		if (alpha <= 0.01F) {
			return;
		}
		float top = t.radiusAt(t.height());
		float inner = top * 0.8F, outer = top * WALL_SPREAD;
		// it lowers as the storm gathers
		float hang = WALL_HANG * (0.4F + 0.6F * t.gathered());
		double cx = t.topX, cz = t.topZ;
		float y0 = (float)(t.y + reach - hang - camera.y), y1 = (float)(t.y + reach + 4.0F - camera.y);
		float spin = time * 0.004F;
		float grey = 0.3F * light;
		int sides = SIDES;
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(FUNNEL), (pose, buffer) -> {
			for (int j = 0; j < sides; j++) {
				float a0 = j / (float)sides * Mth.TWO_PI, a1 = (j + 1) / (float)sides * Mth.TWO_PI;
				int in = ARGB.colorFromFloat(alpha * 0.9F, grey, grey * 1.02F, grey * 1.04F), out = ARGB.colorFromFloat(0.0F, grey, grey, grey);
				float u0 = j / (float)sides * 3.0F + spin, u1 = (j + 1) / (float)sides * 3.0F + spin;
				vertex(buffer, pose, (float)(cx + Mth.cos(a0) * inner - camera.x), y0, (float)(cz + Mth.sin(a0) * inner - camera.z), in, u0, 0.0F, 0.0F, -1.0F, 0.0F);
				vertex(buffer, pose, (float)(cx + Mth.cos(a1) * inner - camera.x), y0, (float)(cz + Mth.sin(a1) * inner - camera.z), in, u1, 0.0F, 0.0F, -1.0F, 0.0F);
				vertex(buffer, pose, (float)(cx + Mth.cos(a1) * outer - camera.x), y1, (float)(cz + Mth.sin(a1) * outer - camera.z), out, u1, 1.0F, 0.0F, -1.0F, 0.0F);
				vertex(buffer, pose, (float)(cx + Mth.cos(a0) * outer - camera.x), y1, (float)(cz + Mth.sin(a0) * outer - camera.z), out, u0, 1.0F, 0.0F, -1.0F, 0.0F);
			}
		});
	}

	/** The skirt: a low, flaring ring of dust and torn-up ground whirling round the foot, the colour of what's under it. */
	private static void skirt(LevelRenderContext context, PoseStack poseStack, Tornado t, double fx, double fz, Vec3 camera, float time, float light, float alpha,
		float gr, float gg, float gb, boolean devil) {
		float foot = t.radiusAt(0.0F);
		float wide = foot * SKIRT_WIDE, high = SKIRT_HIGH + t.core() * SKIRT_CORE;
		float red = Mth.lerp(0.55F, 0.5F, gr) * light, green = Mth.lerp(0.55F, 0.46F, gg) * light, blue = Mth.lerp(0.55F, 0.4F, gb) * light;
		if (t.fire) {
			// a ring of embers and flame
			red = 1.0F;
			green = 0.45F;
			blue = 0.1F;
		}
		band(context, poseStack, fx, t.y - 0.5, fz, wide, foot * 1.05F, high, camera, time * 0.05F, ARGB.colorFromFloat(alpha * (devil ? 0.5F : 0.7F), red, green, blue),
			ARGB.colorFromFloat(0.0F, red, green, blue));
	}

	/** A waterspout's foot: a pale column of spray thrown up off the sea round it. */
	private static void spray(LevelRenderContext context, PoseStack poseStack, Tornado t, double fx, double fz, Vec3 camera, float time, float light, float alpha) {
		float foot = t.radiusAt(0.0F);
		float pale = 0.86F * light;
		band(context, poseStack, fx, t.y - 0.3, fz, foot * SPRAY_WIDE, foot * 0.9F, SPRAY_HIGH[t.size], camera, time * 0.04F,
			ARGB.colorFromFloat(alpha * 0.65F, pale, pale * 1.04F, pale * 1.08F), ARGB.colorFromFloat(0.0F, pale, pale, pale));
	}

	/** A turning band from a ring of radius {@code r0} at the ground up to one of {@code r1}, {@code high} above, fading out upward. */
	private static void band(LevelRenderContext context, PoseStack poseStack, double cx, double y, double cz, float r0, float r1, float high, Vec3 camera,
		float spin, int bottom, int top) {
		float y0 = (float)(y - camera.y), y1 = y0 + high;
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(FUNNEL), (pose, buffer) -> {
			for (int j = 0; j < SIDES; j++) {
				float a0 = j / (float)SIDES * Mth.TWO_PI, a1 = (j + 1) / (float)SIDES * Mth.TWO_PI;
				float u0 = j / (float)SIDES * 2.0F + spin, u1 = (j + 1) / (float)SIDES * 2.0F + spin;
				float c0 = Mth.cos(a0), s0 = Mth.sin(a0), c1 = Mth.cos(a1), s1 = Mth.sin(a1);
				vertex(buffer, pose, (float)(cx + c0 * r0 - camera.x), y0, (float)(cz + s0 * r0 - camera.z), bottom, u0, 0.0F, c0, 0.0F, s0);
				vertex(buffer, pose, (float)(cx + c1 * r0 - camera.x), y0, (float)(cz + s1 * r0 - camera.z), bottom, u1, 0.0F, c1, 0.0F, s1);
				vertex(buffer, pose, (float)(cx + c1 * r1 - camera.x), y1, (float)(cz + s1 * r1 - camera.z), top, u1, 0.5F, c1, 0.0F, s1);
				vertex(buffer, pose, (float)(cx + c0 * r1 - camera.x), y1, (float)(cz + s0 * r1 - camera.z), top, u0, 0.5F, c0, 0.0F, s0);
			}
		});
	}

	/**
	 * The funnel's shadow across the land, cast away from the Sun: a strip as wide as the funnel at the height whose
	 * shadow falls there, laid on the ground in short steps. None at night, nor once the deck has shut out the Sun.
	 */
	private static void shadow(LevelRenderContext context, PoseStack poseStack, ClientLevel level, Tornado t, double fx, double fz, float reach, Vec3 camera,
		Vec3 sun, float day, float alpha) {
		float dark = SHADOW_DARK * day * alpha * (1.0F - 0.7F * gloom);
		double flat = Math.sqrt(sun.x * sun.x + sun.z * sun.z);
		if (dark <= 0.01F || sun.y <= 0.05 || flat < 1.0E-3) {
			return;
		}
		// the shadow runs away from the Sun, as long as the funnel is tall over the Sun's slope
		double dx = -sun.x / flat, dz = -sun.z / flat;
		float length = (float)Math.min(SHADOW_LONGEST, reach * flat / sun.y);
		int steps = Math.max(1, Mth.ceil(length / SHADOW_STEP));
		float[] ys = new float[steps + 1];
		for (int k = 0; k <= steps; k++) {
			double px = fx + dx * k * SHADOW_STEP, pz = fz + dz * k * SHADOW_STEP;
			ys[k] = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(px), Mth.floor(pz)) + 0.03F;
		}
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityShadow(WHITE), (pose, buffer) -> {
			for (int k = 0; k < steps; k++) {
				float d0 = k * SHADOW_STEP, d1 = Math.min(length, (k + 1) * SHADOW_STEP);
				// the height of the funnel whose shadow lands here, and so how wide the strip is
				float h0 = d0 / Math.max(1.0E-3F, length) * t.height(), h1 = d1 / Math.max(1.0E-3F, length) * t.height();
				float w0 = t.radiusAt(h0), w1 = t.radiusAt(h1);
				float fade0 = dark * (1.0F - 0.6F * d0 / Math.max(1.0F, length)), fade1 = dark * (1.0F - 0.6F * d1 / Math.max(1.0F, length));
				int c0 = ARGB.colorFromFloat(fade0, 0.0F, 0.0F, 0.0F), c1 = ARGB.colorFromFloat(fade1, 0.0F, 0.0F, 0.0F);
				double ax = fx + dx * d0, az = fz + dz * d0, bx = fx + dx * d1, bz = fz + dz * d1;
				float y = Math.max(ys[k], ys[k + 1]) - (float)camera.y;
				vertex(buffer, pose, (float)(ax - dz * w0 - camera.x), y, (float)(az + dx * w0 - camera.z), c0, 0.0F, 0.0F, 0.0F, 1.0F, 0.0F);
				vertex(buffer, pose, (float)(bx - dz * w1 - camera.x), y, (float)(bz + dx * w1 - camera.z), c1, 0.0F, 1.0F, 0.0F, 1.0F, 0.0F);
				vertex(buffer, pose, (float)(bx + dz * w1 - camera.x), y, (float)(bz - dx * w1 - camera.z), c1, 1.0F, 1.0F, 0.0F, 1.0F, 0.0F);
				vertex(buffer, pose, (float)(ax + dz * w0 - camera.x), y, (float)(az - dx * w0 - camera.z), c0, 1.0F, 0.0F, 0.0F, 1.0F, 0.0F);
			}
		});
	}

	private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, float x, float y, float z, int colour, float u, float v, float nx, float ny, float nz) {
		buffer.addVertex(pose, x, y, z).setColor(colour).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT).setNormal(pose, nx, ny, nz);
	}
}
