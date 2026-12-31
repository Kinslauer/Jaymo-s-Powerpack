package com.jaymospowers.client.power.zfighter.sky;

import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.farshore.FarShore;
import com.jaymospowers.power.zfighter.farshore.ShoreSky;
import com.jaymospowers.power.zfighter.farshore.ShoreWorld;
import com.jaymospowers.power.zfighter.farshore.wakes.LongboneTurn;
import com.jaymospowers.power.zfighter.farwatch.hold.Fold;
import com.jaymospowers.power.zfighter.hollow.Hollow;
import com.jaymospowers.power.zfighter.others.OtherSun;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.jaymospowers.power.zfighter.incursion.LostWorlds;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * What's to see of the Far Shore ({@link FarShore}): the tear itself, a splinter of red light out past our worlds (and of blue, from the
 * other side), and, once you're through, a sky of other stars with a huge old red sun in it, its face crawling. All of it drawn here;
 * it costs the server nothing.
 */
@Environment(EnvType.CLIENT)
public final class FarShoreSky {
	// ---- tuning ----
	/** The same stars, turned right over: another sky. */
	private static final double TURN = 2.3;
	static final float TURN_C = (float) Math.cos(TURN), TURN_S = (float) Math.sin(TURN);
	/** The sun's face is laid in this many rings of this many pieces; how big the boiling on it is, and how fast it changes. */
	private static final int RINGS = 16, PIECES = 48;
	private static final double GRAIN = 3.4, BOIL = 0.0012;
	/** Its dark, its middling and its bright, its rim, and the glow round it (this many times its size on the sky). */
	private static final int DARK = 0x8E1C10, MIDDLE = 0xDA4826, BRIGHT = 0xFF9A48, RIM = 0x6A110B, GLOW = 0xFF5226;
	/** With all six of its worlds gone the sun goes out (Andy's pick: "the galaxy goes dark"): what's left of its face, a few cracks in a cinder. */
	private static final int BURNT = 0x0C0808, CRACKS = 0x7A2414;
	private static final double GLOWS = 1.75;
	/** Clouds of old light far behind it: a way (x, y, z), a size (blocks on the sky) and a colour, very faint. */
	private static final float[][] CLOUDS = {{0.7F, 0.25F, 0.66F, 34.0F}, {0.4F, -0.2F, -0.9F, 40.0F}, {-0.8F, 0.35F, 0.5F, 30.0F}, {0.95F, -0.3F, 0.1F, 44.0F}};
	/** The tear: half its height and half its width (blocks), in this many lengths; how far it leans about. */
	private static final float HIGH = 46.0F, WIDE = 7.0F, LEANS = 5.0F;
	private static final int LENGTHS = 28;
	/** From farther than this it's drawn bigger than it is, so it still shows (blocks), and it's laid this share of the way out to the sky at the most. */
	private static final double SHOWS = 2600.0, LAID = 0.62;
	private static final Identifier WHITE = Identifier.withDefaultNamespace("textures/block/white_concrete.png");

	private FarShoreSky() {
	}

	static void init() {
		GalaxySky.init();
		ClientPlayNetworking.registerGlobalReceiver(FarShore.Open.TYPE, (payload, ctx) -> FarShore.seen(payload.open()));
		ClientPlayNetworking.registerGlobalReceiver(LongboneTurn.State.TYPE, (payload, ctx) -> LongboneTurn.seen(payload));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			FarShore.seen(true);
			LongboneTurn.seen(LongboneTurn.State.NEVER);
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(FarShoreSky::tear);
		LevelRenderEvents.COLLECT_SUBMITS.register(FarShoreSky::overhead);
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (minecraft.player != null) {
				ShoreSky.at(minecraft.player.getX());
			}
		});
	}

	// ---------------------------------------------------------------- the sky over there

	/** Whether every one of its worlds is gone, and it with them. */
	private static boolean dark() {
		for (ShoreWorld world : ShoreWorld.values()) {
			if (!LostWorlds.seen(world.dest())) {
				return false;
			}
		}
		return true;
	}

	/** The sun and its glow, on the sky round {@code camera}. */
	static void sky(VertexConsumer buffer, PoseStack.Pose pose, Vec3 camera, float time) {
		for (float[] cloud : CLOUDS) {
			Vec3 way = new Vec3(cloud[0], cloud[1], cloud[2]).normalize().scale(HighSkyClient.STAR_R + 0.4F);
			for (int i = 3; i >= 1; i--) {
				HighSkyClient.billboard(buffer, pose, (float) way.x, (float) way.y, (float) way.z, cloud[3] * i / 3.0F, 0x05 << 24 | 0xB04030, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V,
					HighSkyClient.WHITE_U, HighSkyClient.WHITE_V);
			}
		}
		HighSkyClient.Disc disc = HighSkyClient.disc(FarShore.SUN, FarShore.SUN_RADIUS, camera, HighSkyClient.BODY_R);
		glow(buffer, pose, disc);
		if (disc.to().length() > FarShore.SUN_RADIUS) {
			face(buffer, pose, disc, time);
		}
	}

	/** Its light standing off its edge, fading outward. */
	private static void glow(VertexConsumer buffer, PoseStack.Pose pose, HighSkyClient.Disc disc) {
		double most = Math.toRadians(86.0);
		double[] out = {disc.half() * 0.96, Math.min(most, disc.half() * 1.12 + 0.004), Math.min(most, disc.half() * GLOWS + 0.03)};
		int[] thick = dark() ? new int[] {0x0C, 0x05, 0x00} : new int[] {0x90, 0x38, 0x00};
		for (int r = 0; r < 2; r++) {
			double in = Math.tan(out[r]), past = Math.tan(out[r + 1]);
			for (int g = 0; g < PIECES; g++) {
				double a = Math.PI * 2.0 * g / PIECES, b = Math.PI * 2.0 * (g + 1) / PIECES;
				HighSkyClient.quad(buffer, pose,
					on(disc, Math.cos(a) * in, Math.sin(a) * in, disc.at() + 0.6F), thick[r] << 24 | GLOW, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V,
					on(disc, Math.cos(b) * in, Math.sin(b) * in, disc.at() + 0.6F), thick[r] << 24 | GLOW, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V,
					on(disc, Math.cos(b) * past, Math.sin(b) * past, disc.at() + 0.6F), thick[r + 1] << 24 | GLOW, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V,
					on(disc, Math.cos(a) * past, Math.sin(a) * past, disc.at() + 0.6F), thick[r + 1] << 24 | GLOW, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V);
			}
		}
	}

	/** Its face: great cells of brighter and darker fire, slowly boiling, and darker toward the edge. */
	private static void face(VertexConsumer buffer, PoseStack.Pose pose, HighSkyClient.Disc disc, float time) {
		float[][][] at = new float[RINGS + 1][PIECES + 1][];
		int[][] colour = new int[RINGS + 1][PIECES + 1];
		boolean dark = dark();
		for (int r = 0; r <= RINGS; r++) {
			double out = HighSkyClient.out(disc.half(), Math.sin(Math.PI / 2.0 * r / RINGS));
			for (int g = 0; g <= PIECES; g++) {
				double turn = Math.PI * 2.0 * g / PIECES, a = out * Math.cos(turn), b = out * Math.sin(turn);
				Vec3 look = disc.n().add(disc.side().scale(a)).add(disc.up().scale(b)).normalize();
				Vec3 normal = HighSkyClient.surface(look, disc.to(), FarShore.SUN_RADIUS);
				Vec3 facing = normal.lengthSqr() < 1.0E-9 ? disc.n().scale(-1.0) : normal.normalize();
				float n = HighSkyClient.cloudNoise(facing.x * GRAIN, facing.y * GRAIN + time * BOIL, facing.z * GRAIN);
				int fire = n < 0.5F ? HighSkyClient.mix(DARK, MIDDLE, n * 2.0F) : HighSkyClient.mix(MIDDLE, BRIGHT, n * 2.0F - 1.0F);
				if (dark) {
					fire = HighSkyClient.mix(BURNT, CRACKS, Math.max(0.0F, 1.0F - Math.abs(n - 0.5F) * 22.0F));
				}
				float edge = 1.0F - (float) Mth.clamp(-facing.dot(look), 0.0, 1.0);
				at[r][g] = on(disc, a, b, disc.at());
				colour[r][g] = 0xFF000000 | HighSkyClient.mix(fire, dark ? BURNT : RIM, edge * edge * 0.7F);
			}
		}
		for (int r = 0; r < RINGS; r++) {
			for (int g = 0; g < PIECES; g++) {
				HighSkyClient.quad(buffer, pose,
					at[r][g], colour[r][g], HighSkyClient.WHITE_U, HighSkyClient.WHITE_V,
					at[r][g + 1], colour[r][g + 1], HighSkyClient.WHITE_U, HighSkyClient.WHITE_V,
					at[r + 1][g + 1], colour[r + 1][g + 1], HighSkyClient.WHITE_U, HighSkyClient.WHITE_V,
					at[r + 1][g], colour[r + 1][g], HighSkyClient.WHITE_U, HighSkyClient.WHITE_V);
			}
		}
	}

	private static float[] on(HighSkyClient.Disc disc, double a, double b, float at) {
		return HighSkyClient.onPlane(disc.n(), disc.side(), disc.up(), a, b, at);
	}

	// ---------------------------------------------------------------- its worlds

	/** A world's ball is laid in this many rings of this many pieces (few, when it's only a speck). */
	private static final int WORLD_RINGS = 14, WORLD_PIECES = 40;
	/** Longbone's, near to: its ribs are thin, and it's there to be looked at. */
	private static final int BONE_RINGS = 30, BONE_PIECES = 96;
	private static final double NEAR_TO = Math.toRadians(7.0);
	private static final double SPECK = Math.toRadians(1.5);
	/** How far each turns in a tick (radians): once in about a day and a half. Halfday never does. */
	private static final double SPINS = LongboneTurn.SPINS;
	/** What's left of one that's gone. */
	private static final int CINDER = 0x2A2220, NIGHT = 0x140C10;
	/** Longbone's ribs, and what's under them. */
	private static final int BONE = 0xE0D6BC, RAW = 0x4A1C16;

	/** How far out each of theirs is laid (the nearer, the nearer), and last whatever is falling on them: as {@link HighSkyClient} lays ours. */
	static float[] shells(Vec3 camera) {
		ShoreWorld[] all = ShoreWorld.values();
		double[] far = new double[all.length + FallingWorldClient.AT_ONCE];
		for (int i = 0; i < all.length; i++) {
			far[i] = all[i].centre().distanceToSqr(camera) - all[i].radius() * all[i].radius();
		}
		FallingWorldClient.far(camera, far, all.length);
		// (the sun's own face is at BODY_R: one behind it is hidden by it)
		double sun = FarShore.SUN.distanceToSqr(camera) - FarShore.SUN_RADIUS * FarShore.SUN_RADIUS;
		float[] out = new float[far.length];
		float step = (HighSkyClient.BODY_R - 1.0F - HighSkyClient.FAR_NEAR) / far.length;
		for (int i = 0; i < far.length; i++) {
			int nearer = 0;
			for (int j = 0; j < far.length; j++) {
				if (far[j] < far[i] || far[j] == far[i] && j < i) {
					nearer++;
				}
			}
			out[i] = far[i] > sun ? HighSkyClient.BODY_R + 0.1F + 0.2F * nearer : HighSkyClient.FAR_NEAR + step * nearer;
		}
		return out;
	}

	/** All six, each with a face of its own, lit by the red sun. */
	static void worlds(VertexConsumer buffer, PoseStack.Pose pose, Vec3 camera, float[] shells, float time) {
		for (ShoreWorld world : ShoreWorld.values()) {
			Vec3 centre = world.centre();
			// (Longbone turns over, once, breathing in as it goes)
			boolean turns = world == ShoreWorld.LONGBONE && LongboneTurn.seen().turns() > 0;
			double roll = turns ? LongboneTurn.seen().roll(time) : 0.0, radius = turns ? world.radius() * LongboneTurn.seen().breath(time) : world.radius();
			float raw = turns ? (float) LongboneTurn.seen().ribs(time) : 0.0F;
			HighSkyClient.Disc disc = HighSkyClient.disc(centre, radius, camera, shells[world.ordinal()]);
			if (disc.to().length() <= radius) {
				continue;
			}
			boolean gone = LostWorlds.seen(world.dest());
			Vec3 sun = FarShore.SUN.subtract(centre).normalize();
			double turn = world == ShoreWorld.HALFDAY ? 0.0 : time * SPINS + world.ordinal();
			double c = Math.cos(turn), s = Math.sin(turn);
			int rings = disc.half() < SPECK ? 3 : WORLD_RINGS, pieces = disc.half() < SPECK ? 10 : WORLD_PIECES;
			if (world == ShoreWorld.LONGBONE && disc.half() > NEAR_TO && !LowEndMode.on()) {
				rings = BONE_RINGS;
				pieces = BONE_PIECES;
			}
			float[][][] at = new float[rings + 1][pieces + 1][];
			int[][] colour = new int[rings + 1][pieces + 1];
			for (int r = 0; r <= rings; r++) {
				double out = HighSkyClient.out(disc.half(), Math.sin(Math.PI / 2.0 * r / rings));
				for (int g = 0; g <= pieces; g++) {
					double round = Math.PI * 2.0 * g / pieces, a = out * Math.cos(round), b = out * Math.sin(round);
					Vec3 look = disc.n().add(disc.side().scale(a)).add(disc.up().scale(b)).normalize();
					Vec3 normal = HighSkyClient.surface(look, disc.to(), radius);
					Vec3 facing = normal.lengthSqr() < 1.0E-9 ? disc.n().scale(-1.0) : normal.normalize();
					double lit = facing.dot(sun);
					Vec3 own = turns ? LongboneTurn.body(facing, time, roll) : new Vec3(facing.x * c - facing.z * s, facing.y, facing.x * s + facing.z * c);
					int rgb = gone ? CINDER : face(world, own, lit, time);
					if (raw > 0.0F && rgb == BONE && Math.abs(own.x) >= 0.06) {
						// (what was under a rib that's come up)
						rgb = HighSkyClient.mix(rgb, RAW, raw);
					}
					// (the works and the storm give a light of their own)
					float day = (float) Mth.clamp(lit * 1.4 + 0.25, world == ShoreWorld.WORKS || world == ShoreWorld.HALFDAY ? 0.35 : 0.1, 1.0);
					at[r][g] = on(disc, a, b, disc.at());
					colour[r][g] = 0xFF000000 | HighSkyClient.mix(NIGHT, rgb, day);
				}
			}
			for (int r = 0; r < rings; r++) {
				for (int g = 0; g < pieces; g++) {
					HighSkyClient.quad(buffer, pose,
						at[r][g], colour[r][g], HighSkyClient.WHITE_U, HighSkyClient.WHITE_V,
						at[r][g + 1], colour[r][g + 1], HighSkyClient.WHITE_U, HighSkyClient.WHITE_V,
						at[r + 1][g + 1], colour[r + 1][g + 1], HighSkyClient.WHITE_U, HighSkyClient.WHITE_V,
						at[r + 1][g], colour[r + 1][g], HighSkyClient.WHITE_U, HighSkyClient.WHITE_V);
				}
			}
			if (turns && !gone && disc.half() >= SPECK) {
				LongboneTurnSky.draw(buffer, pose, disc, radius, sun, LongboneTurn.seen(), time, LowEndMode.on());
			}
		}
	}

	/** The colour of the part of a world that faces {@code own} (its own way round), {@code lit} (-1 to 1) by its sun. */
	private static int face(ShoreWorld world, Vec3 own, double lit, float time) {
		float n = HighSkyClient.cloudNoise(own.x * 3.1 + world.ordinal() * 7.0, own.y * 3.1, own.z * 3.1);
		return switch (world) {
			// ice, evening, fire, by how it stands to the sun it never turns from
			case HALFDAY -> lit < -0.12 ? HighSkyClient.mix(0x9CC4E0, 0xE8F4FF, n) : lit < 0.2 ? HighSkyClient.mix(0x8A4A5A, 0xC87A3C, n) : HighSkyClient.mix(0xC05A24, 0xFFC060, n);
			case FATHOM -> n > 0.62F ? 0x3F7A3A : HighSkyClient.mix(0x0C3C50, 0x1F7C8C, n * 1.6F);
			// one land and the other, and the dark between them
			case TWAIN -> Math.abs(own.y) < 0.07 ? 0x0A0808 : own.y > 0.0 ? HighSkyClient.mix(0x3F7A34, 0x84B85C, n) : HighSkyClient.mix(0x8C3E22, 0xCC7844, n);
			case CULLET -> HighSkyClient.mix(HighSkyClient.mix(0xC8B888, 0x8FDCE4, n), 0xFFFFFF, flash(own, time));
			case LONGBONE -> Math.abs(Math.floorMod((long) Math.floor(own.z * 14.0), 4L)) == 0L && Math.abs(own.x) > 0.15 || Math.abs(own.x) < 0.06 ? BONE : HighSkyClient.mix(0x5A3428, 0x8A5C44, n);
			case WORKS -> Math.abs(own.y * 9.0 - Math.rint(own.y * 9.0)) < 0.09 || Math.abs(own.x * 9.0 - Math.rint(own.x * 9.0)) < 0.09 ? HighSkyClient.mix(0x8A3A14, 0xFFA048, n)
				: HighSkyClient.mix(0x242024, 0x4A4244, n);
		};
	}

	/** Cullet's lightning, seen from out here: now one part of it is white, now another. */
	private static float flash(Vec3 own, float time) {
		int beat = (int) (time / 7.0F);
		double y = jag(beat * 3) * 2.0 - 1.0, round = jag(beat * 3 + 1) * Math.PI * 2.0, flat = Math.sqrt(1.0 - y * y);
		double near = own.x * Math.cos(round) * flat + own.y * y + own.z * Math.sin(round) * flat;
		return jag(beat * 3 + 2) < 0.6F || near < 0.93 ? 0.0F : (float) ((near - 0.93) / 0.07) * (1.0F - time / 7.0F % 1.0F);
	}

	// ---------------------------------------------------------------- the red sun from their ground

	/** How big it is in their skies (its half, radians), and how far off it's drawn (a share of what's loaded, and never less than this). */
	private static final double GROUND_SIZE = Math.toRadians(13.0), GROUND_SHARE = 0.86, GROUND_LEAST = 90.0;

	/** The sun over whoever stands on one of their worlds: always in the same place there. */
	private static void overhead(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		ShoreWorld world = ShoreWorld.of(minecraft.level);
		if (world == null) {
			return;
		}
		Vec3 camera = context.levelState().cameraRenderState.pos;
		double high = world.sunHeight(camera.x);
		boolean down = high < -GROUND_SIZE * 1.8;
		if (down && world != ShoreWorld.HALFDAY) {
			return;
		}
		float at = (float) Math.max(GROUND_LEAST, minecraft.options.getEffectiveRenderDistance() * 16.0 * GROUND_SHARE);
		// (over the burning side of Halfday, east; the others have it down their own way)
		double way = world == ShoreWorld.HALFDAY ? 0.0 : 0.6 + world.ordinal() * 1.1;
		if (world == ShoreWorld.LONGBONE) {
			// (once it has turned over it comes from the other side)
			way += LongboneTurn.seen().roll(minecraft.level.getGameTime() + minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false));
		}
		Vec3 n = new Vec3(Math.cos(way) * Math.cos(high), Math.sin(high), Math.sin(way) * Math.cos(high));
		Vec3 side = n.cross(new Vec3(0.0, 1.0, 0.0)).normalize(), up = side.cross(n).normalize();
		double size = world == ShoreWorld.CULLET ? GROUND_SIZE * 0.7 : world == ShoreWorld.TWAIN ? GROUND_SIZE * 1.2 : GROUND_SIZE;
		// (as if it were that far off, and that big)
		HighSkyClient.Disc disc = new HighSkyClient.Disc(n.scale(FarShore.SUN_RADIUS / Math.sin(size)), size, n, side, up, at);
		float time = minecraft.level.getGameTime() + minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		PoseStack poseStack = context.poseStack();
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityTranslucentEmissive(HighSkyClient.ATLAS), (pose, buffer) -> {
			if (world == ShoreWorld.HALFDAY) {
				sides(buffer, pose, at + 4.0F, (float) ShoreWorld.day(camera.x));
			}
			if (!down) {
				glow(buffer, pose, disc);
				face(buffer, pose, disc, time);
			}
		});
	}

	/** Halfday's two sides: how high up its sky they're laid (degrees) and how thick at each height, their colours, and how many stars are in the night. */
	private static final float[] UP = {-14.0F, 0.0F, 9.0F, 22.0F, 40.0F, 64.0F}, THICK = {1.0F, 1.0F, 0.9F, 0.62F, 0.28F, 0.0F};
	private static final int NOON = 0xFFC46A, NIGHT_SKY = 0x060A20, ROUND = 32, STARS = 110;

	/**
	 * Halfday: noon stands over the east and night over the west, with stars in it, wherever you are; which has more of the sky is how far you've
	 * walked (Andy: "I want the towns and visibility of the day night effect").
	 */
	private static void sides(VertexConsumer buffer, PoseStack.Pose pose, float at, float day) {
		for (int g = 0; g < ROUND; g++) {
			double a = Math.PI * 2.0 * g / ROUND, b = Math.PI * 2.0 * (g + 1) / ROUND;
			for (int i = 0; i + 1 < UP.length; i++) {
				HighSkyClient.quad(buffer, pose, dome(a, UP[i], at), side(a, day, THICK[i]), HighSkyClient.WHITE_U, HighSkyClient.WHITE_V, dome(b, UP[i], at), side(b, day, THICK[i]), HighSkyClient.WHITE_U,
					HighSkyClient.WHITE_V, dome(b, UP[i + 1], at), side(b, day, THICK[i + 1]), HighSkyClient.WHITE_U, HighSkyClient.WHITE_V, dome(a, UP[i + 1], at), side(a, day, THICK[i + 1]),
					HighSkyClient.WHITE_U, HighSkyClient.WHITE_V);
			}
		}
		for (int i = 0; i < STARS; i++) {
			double turn = jag(i * 2 + 200) * Math.PI * 2.0;
			float up = 2.0F + 58.0F * jag(i * 2 + 201), night = night(turn, day);
			if (night < 0.35F) {
				continue;
			}
			float wide = 0.12F + 0.16F * jag(i + 700);
			int colour = (int) (0xB0 * (night - 0.35F) / 0.65F) << 24 | (i % 5 == 0 ? 0xFFD8B0 : 0xDCE8FF);
			double step = Math.toRadians(wide) / Math.max(0.3, Math.cos(Math.toRadians(up)));
			HighSkyClient.quad(buffer, pose, dome(turn - step, up - wide, at - 1.0F), colour, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V, dome(turn + step, up - wide, at - 1.0F), colour,
				HighSkyClient.WHITE_U, HighSkyClient.WHITE_V, dome(turn + step, up + wide, at - 1.0F), colour, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V, dome(turn - step, up + wide, at - 1.0F), colour,
				HighSkyClient.WHITE_U, HighSkyClient.WHITE_V);
		}
	}

	/** Out in the sky, {@code turn} round from east and {@code up} degrees over the edge of the world. */
	private static float[] dome(double turn, float up, float at) {
		double high = Math.toRadians(up);
		return new float[] {(float) (Math.cos(turn) * Math.cos(high) * at), (float) (Math.sin(high) * at), (float) (Math.sin(turn) * Math.cos(high) * at)};
	}

	/** How much of night is that way, 0 to 1. */
	private static float night(double turn, float day) {
		float t = Mth.clamp((float) (-Math.cos(turn) + (0.5 - day) * 1.5 - 0.1) / 0.75F, 0.0F, 1.0F);
		return t * t * (3.0F - 2.0F * t);
	}

	private static int side(double turn, float day, float thick) {
		float t = Mth.clamp((float) (Math.cos(turn) + (day - 0.5) * 1.5 - 0.15) / 0.75F, 0.0F, 1.0F), noon = t * t * (3.0F - 2.0F * t), night = night(turn, day);
		// (the vertices thicken it: HighSkyClient's twice)
		return night >= noon ? (int) (0xAC * night * thick) << 24 | NIGHT_SKY : (int) (0x58 * noon * thick) << 24 | NOON;
	}

	// ---------------------------------------------------------------- the tear

	/** This side's end of it: a tall jagged split, white along its lips, with the light of the other side in it. */
	private static void tear(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null || minecraft.level.dimension() != SpaceFlight.DEEP_SPACE) {
			return;
		}
		Vec3 camera = context.levelState().cameraRenderState.pos;
		if (Hollow.over(camera) || com.jaymospowers.power.zfighter.galaxy.Galaxy.at(camera).fresh()) {
			// (it's not in the Reef's dark, nor in any that only the dark between leads to)
			return;
		}
		OtherSun by = OtherSun.at(camera);
		if (by != null) {
			tear(context, minecraft, camera, by.far, 0x4A8CFF, 0x0E2A66);
			return;
		}
		if (FarShore.seenOpen()) {
			boolean over = FarShore.over(camera);
			tear(context, minecraft, camera, FarShore.end(camera), over ? 0x4A8CFF : 0xFF4A22, over ? 0x0E2A66 : 0xA81E10);
		}
		if (!FarShore.over(camera)) {
			// (and one for each of the other Overworlds, in the light of its own sun)
			for (OtherSun other : OtherSun.values()) {
				tear(context, minecraft, camera, other.near, other.rgb(), HighSkyClient.mix(other.rgb(), 0x000000, 0.65F));
			}
		}
	}

	/** The fold the Farwatch's hold is in, as a ship with a Waydial drive shows it: a tear in lamplight. */
	public static void fold(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level != null) {
			tear(context, minecraft, context.levelState().cameraRenderState.pos, Fold.AT, Fold.LIGHT, Fold.DEEP);
		}
	}

	/** One end of a tear, at {@code end}: its lips lit {@code light}, and {@code deep} between them. */
	private static void tear(LevelRenderContext context, Minecraft minecraft, Vec3 camera, Vec3 end, int light, int deep) {
		Vec3 rel = end.subtract(camera);
		double far = rel.length();
		if (far < 1.0 || hidden(camera, end, far)) {
			return;
		}
		// (from far off it's laid nearer and smaller, so it's always inside the sky)
		double at = Math.min(far, minecraft.options.getEffectiveRenderDistance() * 16.0 * LAID);
		float scale = (float) (at / far * Math.max(1.0, far / SHOWS));
		Vec3 middle = rel.scale(at / far);
		Vec3 flat = new Vec3(rel.x, 0.0, rel.z);
		Vec3 side = flat.lengthSqr() < 1.0 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(-flat.z, 0.0, flat.x).normalize();
		Vec3 back = rel.scale(1.0 / far);
		float time = minecraft.level.getGameTime() + minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		float beat = 1.0F + 0.08F * Mth.sin(time * 0.07F);
		PoseStack poseStack = context.poseStack();
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityTranslucentEmissive(WHITE), (pose, buffer) -> {
			// (each a little nearer than the last: the glow, the lips, then what shows between them)
			strip(buffer, pose, middle.add(back.scale(0.6 * scale)), side, scale, 5.0F * beat, 1.06F, 0x20 << 24 | light, time);
			strip(buffer, pose, middle.add(back.scale(0.4 * scale)), side, scale, 2.4F * beat, 1.03F, 0x48 << 24 | light, time);
			strip(buffer, pose, middle.add(back.scale(0.2 * scale)), side, scale, 1.25F, 1.0F, 0xFFFFF4E4, time);
			strip(buffer, pose, middle, side, scale, 0.85F, 0.94F, 0xFF000000 | deep, time);
		});
	}

	/** One layer of it: {@code wide} times its width and {@code high} times its height. */
	private static void strip(VertexConsumer buffer, PoseStack.Pose pose, Vec3 middle, Vec3 side, float scale, float wide, float high, int colour, float time) {
		Vec3 left = null, right = null;
		for (int i = 0; i <= LENGTHS; i++) {
			float t = 2.0F * i / LENGTHS - 1.0F;
			float half = WIDE * (float) Math.pow(1.0 - t * t, 0.8) * (0.55F + 0.45F * jag(i)) * wide;
			float lean = LEANS * (jag(i + 40) - 0.5F) * (1.0F - t * t) + 0.5F * Mth.sin(time * 0.05F + i * 0.7F);
			Vec3 spine = middle.add(side.scale(lean * scale)).add(0.0, t * HIGH * high * scale, 0.0);
			Vec3 l = spine.subtract(side.scale(half * scale)), r = spine.add(side.scale(half * scale));
			if (left != null) {
				both(buffer, pose, left, right, r, l, colour);
			}
			left = l;
			right = r;
		}
	}

	/** Its raggedness, 0 to 1: the same always at each length of it. */
	private static float jag(int i) {
		int h = i * 0x5BD1E995 ^ 0x2F6B7C11;
		h = (h ^ h >>> 15) * 0x27D4EB2D;
		return (h >>> 16 & 0xFFFF) / 65535.0F;
	}

	/** Whether a world, or the sun over there, stands in front of something at {@code end}. */
	static boolean hidden(Vec3 camera, Vec3 end, double far) {
		if (Hollow.over(camera)) {
			return covers(Hollow.REEF, Hollow.REEF_RADIUS, camera, end, far);
		}
		if (com.jaymospowers.power.zfighter.galaxy.Galaxy.at(camera).fresh()) {
			return covers(FarShore.sun(camera), FarShore.sunRadius(camera), camera, end, far);
		}
		OtherSun by = OtherSun.at(camera);
		if (by != null) {
			return covers(by.sun, by.sunRadius(), camera, end, far) || covers(by.centre, OtherSun.RADIUS, camera, end, far);
		}
		if (FarShore.over(camera)) {
			if (covers(FarShore.SUN, FarShore.SUN_RADIUS, camera, end, far)) {
				return true;
			}
			for (ShoreWorld world : ShoreWorld.values()) {
				if (covers(world.centre(), world.radius(), camera, end, far)) {
					return true;
				}
			}
			return false;
		}
		if (covers(SpaceFlight.SUN, SpaceFlight.SUN_RADIUS, camera, end, far)) {
			return true;
		}
		for (int world = SpaceFlight.HOME; world < ZFighterSpace.HALFDAY; world++) {
			Vec3 centre = SpaceFlight.centre(world);
			if (centre != null && covers(centre, SpaceFlight.size(world), camera, end, far)) {
				return true;
			}
		}
		return false;
	}

	private static boolean covers(Vec3 centre, double radius, Vec3 camera, Vec3 end, double far) {
		Vec3 way = end.subtract(camera).scale(1.0 / far), rel = centre.subtract(camera);
		double along = rel.dot(way);
		return along > 0.0 && along < far && rel.subtract(way.scale(along)).lengthSqr() < radius * radius;
	}

	/** A quad seen from either side. */
	private static void both(VertexConsumer buffer, PoseStack.Pose pose, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int colour) {
		if (HighSkyClient.faces(a.x, a.y, a.z, b.x, b.y, b.z, c.x, c.y, c.z, d.x, d.y, d.z)) {
			corner(buffer, pose, a, colour);
			corner(buffer, pose, b, colour);
			corner(buffer, pose, c, colour);
			corner(buffer, pose, d, colour);
		} else {
			corner(buffer, pose, d, colour);
			corner(buffer, pose, c, colour);
			corner(buffer, pose, b, colour);
			corner(buffer, pose, a, colour);
		}
	}

	private static void corner(VertexConsumer buffer, PoseStack.Pose pose, Vec3 p, int colour) {
		buffer.addVertex(pose, (float) p.x, (float) p.y, (float) p.z).setColor(colour).setUv(0.5F, 0.5F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(15728880)
			.setNormal(pose, 0.0F, 1.0F, 0.0F);
	}
}
