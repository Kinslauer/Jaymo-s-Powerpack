package com.jaymospowers.client.power.arsenal;

import com.jaymospowers.client.FlashSettings;
import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.power.arsenal.HeavensArmoury;
import com.jaymospowers.power.arsenal.SunderCone;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Heaven's Armoury, seen by everyone near ({@link HeavensArmoury}): the wall of six-sided golden gates, the swords that slide out
 * of them, fall, stand in the ground and rise again, Skysunder in its wielder's hand, and the cone of light it looses. All of it
 * is worked out here from the one synced record: no sword is an entity, and every client lays the same swords out from its seed.
 * The shapes are flat-coloured quads of our own; nothing is textured.
 *
 * <p>Cost a frame, at the most: about 4,200 quads for the swords and 4,300 for the gates (a quarter of that in low-end mode),
 * and under 1,000 for the blade and its light. Each sword looks for the ground it lands on once.
 */
final class ArsenalArmouryRenderer {
	// ---- tuning ----
	private static final double VIEW_DISTANCE = 200.0;
	private static final int ROWS = 8, COLUMNS = 15;
	/** How far behind them the wall stands, how it leans in as it goes up, its lowest row and the gap between rows (blocks). */
	private static final double WALL = 13.0, LEAN = 0.6, LOWEST = 3.0, ROW_GAP = 2.6, COLUMN_GAP = 0.2;
	private static final float GATE_SIZE = 1.15F;
	private static final int SWORDS = 420, SWORDS_LOW = 160;
	private static final float SWORD_LENGTH = 2.2F, SWORD_WIDTH = 0.17F;
	/** A sword slides out of its gate over this long, then flies this long (ticks). */
	private static final float PEEK = 14.0F, FLIGHT = 9.0F;
	/** Past this far from the camera a sword is its blade alone. */
	private static final double PLAIN_BEYOND = 48.0;
	private static final float BLADE_LENGTH = 6.5F, BLADE_WIDTH = 0.42F;
	private static final int[] METALS = {0xFFD873, 0xF2C24E, 0xFFE9B0, 0xE8B07A};

	/** The height each sword of one armoury lands at, found once (NaN until then). */
	private record Ground(long start, float[] y) {
	}

	private static final Map<UUID, Ground> GROUNDS = new HashMap<>();

	private ArsenalArmouryRenderer() {
	}

	static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null) {
			return;
		}
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Vec3 camera = context.levelState().cameraRenderState.pos;
		boolean any = false;
		for (Player player : level.players()) {
			HeavensArmoury.Armoury armoury = player.getAttached(HeavensArmoury.ARMOURY);
			if (armoury == null) {
				continue;
			}
			any = true;
			float t = level.getGameTime() - armoury.start() + partial;
			if (t < 0.0F || armoury.anchor().distanceToSqr(camera) > VIEW_DISTANCE * VIEW_DISTANCE) {
				continue;
			}
			boolean low = LowEndMode.on();
			Vec3 at = player.getPosition(partial);
			if (t < HeavensArmoury.RAIN_END + 20) {
				gates(context, armoury, camera, t, low);
			}
			if (t > HeavensArmoury.GATES_END - PEEK && t < HeavensArmoury.BLADE + 2) {
				swords(context, level, player.getUUID(), armoury, camera, at.add(0.0, player.getEyeHeight() + 3.0, 0.0), t, low);
			}
			if (t >= HeavensArmoury.BLADE - 4) {
				boolean own = player == minecraft.player && minecraft.options.getCameraType().isFirstPerson();
				blade(context, player, armoury, camera, t, partial);
				if (armoury.loosed() >= 0) {
					light(context, armoury, camera, t - armoury.loosed(), low, own);
				}
			}
		}
		if (!any && !GROUNDS.isEmpty()) {
			GROUNDS.clear();
		}
	}

	// ---------------------------------------------------------------- where things are

	/** The middle of gate {@code g}: a curved wall behind the caster, each row set half a gate along from the last. */
	private static Vec3 gate(HeavensArmoury.Armoury a, int g) {
		int row = g / COLUMNS;
		double turn = a.facing() + Math.PI + (g % COLUMNS - COLUMNS / 2 + (row & 1) * 0.5) * COLUMN_GAP;
		double r = (WALL - row * LEAN) * Math.max(0.4, a.room());
		return new Vec3(a.anchor().x - Math.sin(turn) * r, a.anchor().y + (LOWEST + row * ROW_GAP) * a.room(), a.anchor().z + Math.cos(turn) * r);
	}

	/** How open gate {@code g} is (0-1): from the middle of the wall outward, and closing once the rain is done. */
	private static float openness(int g, float t) {
		int row = g / COLUMNS, column = Math.abs(g % COLUMNS - COLUMNS / 2);
		float in = Mth.clamp((t - (row + column) * 2.4F) / 10.0F, 0.0F, 1.0F);
		float out = Mth.clamp((t - HeavensArmoury.RAIN_END - column) / 12.0F, 0.0F, 1.0F);
		return (1.0F - (1.0F - in) * (1.0F - in) * (1.0F - in)) * (1.0F - out * out);
	}

	/** 0-1, the same on every client for the same seed, number and use. */
	private static float hash(int seed, int k, int use) {
		int h = seed * 31 + k * 0x9E3779B1 + use * 0x85EBCA77;
		h = (h ^ h >>> 15) * 0x2C1B3C6D;
		h = (h ^ h >>> 12) * 0x297A2D39;
		return ((h ^ h >>> 15) & 0xFFFFFF) / (float)0x1000000;
	}

	/** The top of the ground a sword comes down on, a little above or below the middle of the ring. */
	private static float ground(ClientLevel level, double x, double y, double z) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		int middle = Mth.floor(y);
		for (int dy = 7; dy >= -9; dy--) {
			pos.set(Mth.floor(x), middle + dy, Mth.floor(z));
			if (level.getBlockState(pos).isSolid() && !level.getBlockState(pos.above()).isSolid()) {
				return pos.getY() + 1.0F;
			}
		}
		return (float)y;
	}

	// ---------------------------------------------------------------- the gates

	private static void gates(LevelRenderContext context, HeavensArmoury.Armoury a, Vec3 camera, float t, boolean low) {
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.lightning(), (pose, buffer) -> {
			for (int g = 0; g < ROWS * COLUMNS; g += low ? 2 : 1) {
				float open = openness(g, t);
				if (open <= 0.01F) {
					continue;
				}
				Vec3 at = gate(a, g);
				Vec3 out = a.target().add(0.0, 1.0, 0.0).subtract(at).normalize();
				Vec3 side = side(out), up = side.cross(out);
				Vec3 c = at.subtract(camera);
				float size = GATE_SIZE * open;
				hexagon(buffer, pose, c, side, up, size * 0.86F, size, 0.0F, ARGB.color((int)(200 * open), HeavensArmoury.HEART), ARGB.color((int)(120 * open), HeavensArmoury.GOLD));
				hexagon(buffer, pose, c, side, up, 0.0F, size * 0.86F, 0.0F, ARGB.color((int)(30 * open), HeavensArmoury.HEART), ARGB.color((int)(110 * open), HeavensArmoury.GOLD));
				if (!low) {
					hexagon(buffer, pose, c.add(out.scale(0.06)), side, up, size * 0.5F, size * 0.56F, t * 0.05F + g, ARGB.color((int)(170 * open), HeavensArmoury.HEART), ARGB.color((int)(170 * open), HeavensArmoury.GOLD));
				}
			}
		});
	}

	private static void hexagon(VertexConsumer buffer, PoseStack.Pose pose, Vec3 c, Vec3 side, Vec3 up, float inner, float outer, float turn, int in, int out) {
		for (int i = 0; i < 6; i++) {
			float a = turn + i * Mth.TWO_PI / 6.0F, b = turn + (i + 1) * Mth.TWO_PI / 6.0F;
			Vec3 da = side.scale(Mth.cos(a)).add(up.scale(Mth.sin(a))), db = side.scale(Mth.cos(b)).add(up.scale(Mth.sin(b)));
			both(buffer, pose, c.add(da.scale(inner)), in, c.add(da.scale(outer)), out, c.add(db.scale(outer)), out, c.add(db.scale(inner)), in);
		}
	}

	// ---------------------------------------------------------------- the swords

	private static void swords(LevelRenderContext context, ClientLevel level, UUID id, HeavensArmoury.Armoury a, Vec3 camera, Vec3 over, float t, boolean low) {
		int count = low ? SWORDS_LOW : SWORDS;
		Ground ground = GROUNDS.get(id);
		if (ground == null || ground.start() != a.start()) {
			ground = new Ground(a.start(), new float[SWORDS]);
			Arrays.fill(ground.y(), Float.NaN);
			GROUNDS.put(id, ground);
		}
		// camera-relative: hilt end x y z, the way it points x y z, size, how bright its trail is, its metal
		float[] s = new float[count * 9];
		int n = 0;
		float every = (HeavensArmoury.RAIN_END - HeavensArmoury.GATES_END - FLIGHT - 2.0F) / count;
		for (int k = 0; k < count; k++) {
			float since = t - HeavensArmoury.GATES_END - k * every;
			if (since < -PEEK) {
				break;
			}
			int g = (int)(hash(a.seed(), k, 0) * ROWS * COLUMNS);
			Vec3 gate = gate(a, low ? g & ~1 : g);
			double turn = hash(a.seed(), k, 1) * Math.PI * 2.0, r = Math.sqrt(hash(a.seed(), k, 2)) * HeavensArmoury.RAIN_RADIUS;
			double x = a.target().x + Math.cos(turn) * r, z = a.target().z + Math.sin(turn) * r;
			if (Float.isNaN(ground.y()[k])) {
				ground.y()[k] = ground(level, x, a.target().y, z);
			}
			Vec3 land = new Vec3(x, ground.y()[k], z);
			Vec3 way = land.subtract(gate).normalize();
			Vec3 at;
			float size = 1.0F, trail = 0.0F;
			if (since < 0.0F) {
				// sliding out of its gate, point first
				float out = 1.0F + since / PEEK;
				size = Math.max(0.05F, out);
				at = gate.subtract(way.scale(SWORD_LENGTH * (1.0F - out)));
			} else if (since < FLIGHT) {
				float f = since / FLIGHT;
				at = gate.lerp(land.subtract(way.scale(SWORD_LENGTH * 0.7)), f * f * 0.4 + f * 0.6);
				trail = 1.0F;
			} else {
				at = land.subtract(way.scale(SWORD_LENGTH * 0.7));
				trail = Math.max(0.0F, 1.0F - (since - FLIGHT) / 5.0F) * 0.7F;
				float rise = Mth.clamp((t - HeavensArmoury.RAIN_END - hash(a.seed(), k, 3) * 10.0F) / 22.0F, 0.0F, 1.0F);
				if (rise >= 1.0F) {
					continue;
				}
				if (rise > 0.0F) {
					// up out of the ground, turning to point at the one blade they are becoming
					Vec3 to = over.subtract(at);
					way = way.lerp(to.normalize(), Math.min(1.0, rise * 3.0)).normalize();
					at = at.lerp(over, rise * rise * rise).add(0.0, Math.sin(rise * Math.PI) * 3.0, 0.0);
					size = 1.0F - 0.6F * rise * rise;
					trail = rise;
				}
			}
			int i = n++ * 9;
			s[i] = (float)(at.x - camera.x);
			s[i + 1] = (float)(at.y - camera.y);
			s[i + 2] = (float)(at.z - camera.z);
			s[i + 3] = (float)way.x;
			s[i + 4] = (float)way.y;
			s[i + 5] = (float)way.z;
			s[i + 6] = size;
			s[i + 7] = trail;
			s[i + 8] = METALS[(int)(hash(a.seed(), k, 4) * METALS.length)];
		}
		int shown = n;
		if (shown == 0) {
			return;
		}
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.debugQuads(), (pose, buffer) -> {
			for (int i = 0; i < shown * 9; i += 9) {
				Vec3 at = new Vec3(s[i], s[i + 1], s[i + 2]);
				sword(buffer, pose, at, new Vec3(s[i + 3], s[i + 4], s[i + 5]), SWORD_LENGTH * s[i + 6], SWORD_WIDTH * s[i + 6], (int)s[i + 8],
					!low && at.lengthSqr() < PLAIN_BEYOND * PLAIN_BEYOND);
			}
		});
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.lightning(), (pose, buffer) -> {
			for (int i = 0; i < shown * 9; i += 9) {
				if (s[i + 7] > 0.02F) {
					// the light it draws behind it, thin and gone at its far end
					Vec3 at = new Vec3(s[i], s[i + 1], s[i + 2]), way = new Vec3(s[i + 3], s[i + 4], s[i + 5]);
					Vec3 wide = way.cross(at).normalize().scale(0.12), tail = at.subtract(way.scale(5.0 * s[i + 7]));
					int bright = ARGB.color((int)(170 * s[i + 7]), HeavensArmoury.GOLD), gone = ARGB.color(0, HeavensArmoury.GOLD);
					both(buffer, pose, at.subtract(wide), bright, at.add(wide), bright, tail.add(wide), gone, tail.subtract(wide), gone);
				}
			}
		});
	}

	/** A sword from its guard at {@code at} to its point: a long four-faced blade, and with {@code whole} its guard and grip. */
	private static void sword(VertexConsumer buffer, PoseStack.Pose pose, Vec3 at, Vec3 way, float length, float width, int metal, boolean whole) {
		Vec3 side = side(way), flat = side.cross(way);
		Vec3 a = at.add(side.scale(width)), b = at.add(flat.scale(width * 0.35)), c = at.subtract(side.scale(width)), d = at.subtract(flat.scale(width * 0.35));
		Vec3 tip = at.add(way.scale(length));
		int bright = ARGB.opaque(metal), mid = shade(metal, 0.82F), dark = shade(metal, 0.62F);
		quad(buffer, pose, a, bright, b, bright, tip, bright, tip, bright);
		quad(buffer, pose, b, mid, c, mid, tip, bright, tip, bright);
		quad(buffer, pose, c, dark, d, dark, tip, mid, tip, mid);
		quad(buffer, pose, d, mid, a, mid, tip, bright, tip, bright);
		if (!whole) {
			return;
		}
		Vec3 cross = side.scale(width * 2.6), thick = way.scale(width * 0.5), deep = flat.scale(width * 0.4), grip = way.scale(-length * 0.26);
		quad(buffer, pose, at.subtract(cross).add(deep), dark, at.add(cross).add(deep), dark, at.add(cross).add(deep).subtract(thick), mid, at.subtract(cross).add(deep).subtract(thick), mid);
		quad(buffer, pose, at.subtract(cross).subtract(deep), dark, at.add(cross).subtract(deep), dark, at.add(cross).subtract(deep).subtract(thick), mid, at.subtract(cross).subtract(deep).subtract(thick), mid);
		Vec3 g = side.scale(width * 0.35), h = flat.scale(width * 0.35);
		int leather = ARGB.opaque(0x6B4A24);
		quad(buffer, pose, at.subtract(g), leather, at.add(g), leather, at.add(g).add(grip), leather, at.subtract(g).add(grip), leather);
		quad(buffer, pose, at.subtract(h), leather, at.add(h), leather, at.add(h).add(grip), leather, at.subtract(h).add(grip), leather);
	}

	// ---------------------------------------------------------------- Skysunder

	/** The one blade, out ahead of the hand that holds it: white-gold, with three thin rings of light turning round it. */
	private static void blade(LevelRenderContext context, Player player, HeavensArmoury.Armoury a, Vec3 camera, float t, float partial) {
		float grown = Mth.clamp((t - HeavensArmoury.BLADE + 4.0F) / 10.0F, 0.0F, 1.0F);
		float gone = a.loosed() < 0 ? 0.0F : Mth.clamp((t - a.loosed() - HeavensArmoury.BURST) / (HeavensArmoury.END - HeavensArmoury.BURST), 0.0F, 1.0F);
		float size = grown * (1.0F - gone);
		if (size <= 0.02F) {
			return;
		}
		Vec3 way = a.loosed() < 0 ? player.getViewVector(partial) : a.way();
		Vec3 side = side(way), up = side.cross(way);
		Vec3 hand = player.getEyePosition(partial).add(side.scale(0.55)).add(up.scale(-0.45)).add(way.scale(0.9)).subtract(camera);
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.debugQuads(), (pose, buffer) ->
			sword(buffer, pose, hand, way, BLADE_LENGTH * size, BLADE_WIDTH * size * 0.6F, HeavensArmoury.HEART, true));
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.lightning(), (pose, buffer) -> {
			for (int i = 0; i < 3; i++) {
				float r = (0.55F + 0.22F * i) * size;
				hexagon(buffer, pose, hand.add(way.scale((0.7 + i * 1.1) * size)), side, up, r * 0.93F, r, t * (0.09F - 0.05F * i),
					ARGB.color(190, HeavensArmoury.HEART), ARGB.color(120, HeavensArmoury.GOLD));
			}
		});
	}

	/** The cone of light, {@code age} ticks after it was loosed: a white heart inside two skins of gold, with bands winding out along it. */
	private static void light(LevelRenderContext context, HeavensArmoury.Armoury a, Vec3 camera, float age, boolean low, boolean own) {
		SunderCone cone = new SunderCone(a.from(), a.way(), HeavensArmoury.LENGTH, HeavensArmoury.WIDTH, a.seed());
		float in = Mth.clamp((age - 2.0F) / 4.0F, 0.0F, 1.0F);
		float out = 1.0F - Mth.clamp((age - HeavensArmoury.BURST) / (HeavensArmoury.END - HeavensArmoury.BURST), 0.0F, 1.0F);
		double front = cone.front(age);
		if (front <= 0.0 || out <= 0.0F) {
			return;
		}
		// down the middle of it the caster still has to see
		float strength = in * out * (own ? 0.45F : 1.0F) * (FlashSettings.tamed() ? 0.6F : 1.0F);
		int sides = low ? 8 : 16, steps = low ? 4 : 8;
		Vec3 right = cone.right(), up = cone.up(), origin = cone.origin().subtract(camera);
		float[] radii = low ? new float[] {0.4F, 0.95F} : new float[] {0.3F, 0.65F, 1.0F};
		int[] alphas = low ? new int[] {110, 50} : new int[] {110, 55, 30};
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.lightning(), (pose, buffer) -> {
			for (int l = 0; l < radii.length; l++) {
				int rgb = l == 0 ? HeavensArmoury.HEART : HeavensArmoury.GOLD;
				for (int step = 0; step < steps; step++) {
					double s0 = front * step / steps, s1 = front * (step + 1) / steps;
					double r0 = cone.radius(s0) * radii[l] * out, r1 = cone.radius(s1) * radii[l] * out;
					int c0 = ARGB.color((int)(alphas[l] * strength * (1.0F - 0.5F * step / steps)), rgb);
					int c1 = ARGB.color((int)(alphas[l] * strength * (1.0F - 0.5F * (step + 1) / steps)), rgb);
					Vec3 m0 = origin.add(a.way().scale(s0)), m1 = origin.add(a.way().scale(s1));
					for (int i = 0; i < sides; i++) {
						Vec3 p = around(right, up, i * Mth.TWO_PI / sides), q = around(right, up, (i + 1) * Mth.TWO_PI / sides);
						both(buffer, pose, m0.add(p.scale(r0)), c0, m0.add(q.scale(r0)), c0, m1.add(q.scale(r1)), c1, m1.add(p.scale(r1)), c1);
					}
				}
			}
			for (int b = 0; b < (low ? 0 : 3); b++) {
				int lit = ARGB.color((int)(150 * strength), HeavensArmoury.HEART);
				Vec3 was = null, wasEdge = null;
				for (int i = 0; i <= 24; i++) {
					double s = front * i / 24.0;
					Vec3 d = around(right, up, b * Mth.TWO_PI / 3.0F + (float)s * 0.09F - age * 0.22F);
					Vec3 point = origin.add(a.way().scale(s)).add(d.scale(cone.radius(s) * 1.02 * out));
					Vec3 edge = point.add(a.way().scale(0.6 + s * 0.02));
					if (was != null) {
						both(buffer, pose, was, lit, point, lit, edge, lit, wasEdge, lit);
					}
					was = point;
					wasEdge = edge;
				}
			}
		});
	}

	// ---------------------------------------------------------------- shapes

	private static Vec3 around(Vec3 right, Vec3 up, float angle) {
		return right.scale(Mth.cos(angle)).add(up.scale(Mth.sin(angle)));
	}

	/** To the right of {@code way}, level with the ground. */
	private static Vec3 side(Vec3 way) {
		return way.cross(Math.abs(way.y) > 0.999 ? new Vec3(0.0, 0.0, 1.0) : new Vec3(0.0, 1.0, 0.0)).normalize();
	}

	private static int shade(int rgb, float by) {
		return ARGB.color(255, (int)((rgb >> 16 & 255) * by), (int)((rgb >> 8 & 255) * by), (int)((rgb & 255) * by));
	}

	private static void quad(VertexConsumer buffer, PoseStack.Pose pose, Vec3 a, int ca, Vec3 b, int cb, Vec3 c, int cc, Vec3 d, int cd) {
		vertex(buffer, pose, a, ca);
		vertex(buffer, pose, b, cb);
		vertex(buffer, pose, c, cc);
		vertex(buffer, pose, d, cd);
	}

	/** Drawn both ways round, so it shows from either side. */
	private static void both(VertexConsumer buffer, PoseStack.Pose pose, Vec3 a, int ca, Vec3 b, int cb, Vec3 c, int cc, Vec3 d, int cd) {
		quad(buffer, pose, a, ca, b, cb, c, cc, d, cd);
		quad(buffer, pose, d, cd, c, cc, b, cb, a, ca);
	}

	private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, Vec3 at, int color) {
		buffer.addVertex(pose, (float)at.x, (float)at.y, (float)at.z).setColor(color);
	}
}
