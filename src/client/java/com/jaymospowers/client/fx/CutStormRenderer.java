package com.jaymospowers.client.fx;

import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.core.CutStorm;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * A storm of cuts, seen by everyone near ({@link CutStorm}). Deadwater: black fins of water standing round the edge and leaning in,
 * a drowned shrine risen behind the caster, and thin bright cuts crossing the air; then the Long Wave, a tall sheet of dark water with a white edge. Red Harvest: great tendrils up out
 * of the ground, swaying, and red swipes low across it; then the Reaping, all of them in one cable swung round. The ground itself is a
 * {@code MagicFx} pool, and each cut that lands is shown by the server.
 *
 * <p>Cost a frame, at the most: about 1,000 quads, and under half that in low-end mode.
 */
public final class CutStormRenderer {
	private static final double VIEW_DISTANCE = 200.0;
	private static final int FINS = 11, FINS_LOW = 7, JOINTS = 12, CUTS = 5, CUTS_LOW = 2, CUT_LIFE = 7;

	/** Which way each shrine faces, by its storm's seed. */
	private static final java.util.Map<Integer, Float> SHRINE_WAY = new java.util.HashMap<>();

	private CutStormRenderer() {
	}

	public static void init() {
		LevelRenderEvents.COLLECT_SUBMITS.register(CutStormRenderer::render);
	}

	private static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null) {
			return;
		}
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Vec3 camera = context.levelState().cameraRenderState.pos;
		for (Player player : level.players()) {
			CutStorm.Storm storm = player.getAttached(CutStorm.STORM);
			if (storm == null) {
				continue;
			}
			float t = level.getGameTime() - storm.start() + partial, since = storm.last() < 0 ? -1.0F : t - storm.last();
			if (t < 0.0F || since > CutStorm.OVER || storm.at().distanceToSqr(camera) > VIEW_DISTANCE * VIEW_DISTANCE) {
				continue;
			}
			boolean low = LowEndMode.on();
			// they come up as it opens, and go down as the last cut goes
			float up = Mth.clamp(t / CutStorm.OPEN, 0.0F, 1.0F) * (since < 0.0F ? 1.0F : Math.max(0.0F, 1.0F - since / 8.0F));
			if (up > 0.0F) {
				fins(context, storm, level, camera, t, up, low);
				if (storm.which() == CutStorm.Kind.WATER) {
					shrine(context, storm, level, camera, up);
				}
			}
			if (since < 0.0F && t >= CutStorm.OPEN && t < CutStorm.SPENT) {
				cuts(context, storm, camera, t, low);
			}
			if (since >= 0.0F) {
				if (storm.which() == CutStorm.Kind.WATER) {
					wave(context, storm, camera, since);
				} else {
					reaping(context, storm, camera, since, low);
				}
			}
		}
	}

	/** What stands round the edge: fins of water, or tendrils. */
	private static void fins(LevelRenderContext context, CutStorm.Storm storm, ClientLevel level, Vec3 camera, float t, float up, boolean low) {
		int count = low ? FINS_LOW : FINS;
		boolean water = storm.which() == CutStorm.Kind.WATER;
		int deep = storm.which().deep, edge = storm.which().edge;
		Vec3[] feet = new Vec3[count];
		for (int k = 0; k < count; k++) {
			double turn = (k + 0.7 * Flat.hash(storm.seed(), k, 0)) * Math.PI * 2.0 / count, out = CutStorm.RADIUS * (0.72 + 0.2 * Flat.hash(storm.seed(), k, 1));
			double x = storm.at().x + Math.cos(turn) * out, z = storm.at().z + Math.sin(turn) * out;
			feet[k] = new Vec3(x, Flat.ground(level, x, storm.at().y, z), z);
		}
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.debugQuads(), (pose, buffer) -> {
			for (int k = 0; k < count; k++) {
				Vec3 in = storm.at().subtract(feet[k]).multiply(1.0, 0.0, 1.0).normalize(), side = Flat.side(in);
				double height = (water ? 9.0 : 11.0) * (0.75 + 0.5 * Flat.hash(storm.seed(), k, 2)) * up;
				float phase = Flat.hash(storm.seed(), k, 3) * Mth.TWO_PI;
				Vec3 before = null;
				double wide = 0.0;
				for (int j = 0; j <= JOINTS; j++) {
					float share = j / (float)JOINTS;
					double lean = height * 0.55 * share * share;
					double sway = water ? 0.25 * Mth.sin(t * 0.07F + phase) * share : 2.2 * Mth.sin(t * 0.13F + phase + share * 3.5F) * share;
					Vec3 p = feet[k].subtract(camera).add(in.scale(lean)).add(side.scale(sway)).add(0.0, height * (share - 0.18 * share * share * share), 0.0);
					double w = water ? 1.5 * (1.0 - share) * (0.6 + share) + 0.02 : 0.62 * Math.pow(1.0 - share, 0.7) + 0.03;
					if (before != null) {
						int a = Flat.shade(mix(deep, edge, water ? 0.35F * share * share : 0.25F), 0.55F + 0.45F * share);
						if (water) {
							// a fin: broad one way, thin the other
							Flat.both(buffer, pose, before.subtract(side.scale(wide)), a, before.add(side.scale(wide)), a, p.add(side.scale(w)), a, p.subtract(side.scale(w)), a);
						} else {
							tube(buffer, pose, before, p, side, in, wide, w, a);
						}
					}
					before = p;
					wide = w;
				}
			}
		});
	}

	private static int mix(int a, int b, float by) {
		int r = (int)Mth.lerp(by, a >> 16 & 255, b >> 16 & 255), g = (int)Mth.lerp(by, a >> 8 & 255, b >> 8 & 255), l = (int)Mth.lerp(by, a & 255, b & 255);
		return r << 16 | g << 8 | l;
	}

	/** The drowned shrine: worn steps, four leaning posts, a heavy roof gone green, and a bell under it. It comes up out of the water, dripping. */
	private static void shrine(LevelRenderContext context, CutStorm.Storm storm, ClientLevel level, Vec3 camera, float up) {
		// (once the last cut goes, its way is the cut's; the shrine sinks where it stood)
		double turn = storm.last() < 0 ? storm.way() : SHRINE_WAY.getOrDefault(storm.seed(), storm.way());
		if (storm.last() < 0) {
			if (SHRINE_WAY.size() > 16) {
				SHRINE_WAY.clear();
			}
			SHRINE_WAY.put(storm.seed(), storm.way());
		}
		Vec3 ahead = new Vec3(Math.cos(turn), 0.0, Math.sin(turn)), side = Flat.side(ahead), place = storm.at().subtract(ahead.scale(13.0));
		double ground = Flat.ground(level, place.x, storm.at().y, place.z);
		Vec3 foot = new Vec3(place.x, ground - 12.0 * (1.0 - up), place.z).subtract(camera);
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.debugQuads(), (pose, buffer) -> {
			int stone = 0x3C4648, weed = 0x2C4A3E, wood = 0x2A2420, bell = 0x5E6A4A;
			slab(buffer, pose, foot.add(0.0, 0.4, 0.0), ahead, side, 4.6, 0.4, 5.4, 0.0, stone);
			slab(buffer, pose, foot.add(0.0, 1.1, 0.0), ahead, side, 3.8, 0.35, 4.6, 0.0, Flat.shade(stone, 1.15F));
			for (int i = 0; i < 4; i++) {
				double x = i < 2 ? 2.7 : -2.7, z = i % 2 == 0 ? 3.4 : -3.4;
				slab(buffer, pose, foot.add(ahead.scale(x)).add(side.scale(z)).add(0.0, 4.1, 0.0), ahead, side, 0.38, 2.7, 0.38, i % 2 == 0 ? 0.1 : -0.06, wood);
			}
			// the roof, three courses, each smaller and a little askew
			slab(buffer, pose, foot.add(0.0, 7.0, 0.0), ahead, side, 4.9, 0.35, 5.9, 0.0, weed);
			slab(buffer, pose, foot.add(ahead.scale(0.15)).add(0.0, 7.8, 0.0), ahead, side, 3.4, 0.5, 4.5, 0.04, Flat.shade(weed, 0.85F));
			slab(buffer, pose, foot.add(side.scale(0.2)).add(0.0, 8.9, 0.0), ahead, side, 1.6, 0.6, 3.0, -0.05, Flat.shade(weed, 1.1F));
			// the bell
			for (int j = 0; j < 3; j++) {
				Vec3 a = foot.add(0.0, 6.4 - j * 0.7, 0.0), b = foot.add(0.0, 5.7 - j * 0.7, 0.0);
				tube(buffer, pose, a, b, ahead, side, 0.35 + 0.3 * j, 0.65 + 0.3 * j, Flat.shade(bell, 1.0F - 0.12F * j));
			}
		});
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.lightning(), (pose, buffer) -> {
			// water running off the eaves
			int wet = ARGB.color((int)(90 * up), storm.which().edge), gone = ARGB.color(0, storm.which().edge);
			for (int i = 0; i < 18; i++) {
				double s = (i + Flat.hash(storm.seed(), i, 11)) / 9.0 - 1.0, long_ = 1.5 + 4.0 * Flat.hash(storm.seed(), i, 12);
				Vec3 a = foot.add(ahead.scale(i % 2 == 0 ? 4.9 : -4.9)).add(side.scale(s * 5.8)).add(0.0, 6.7, 0.0), w = side.scale(0.09);
				Flat.both(buffer, pose, a.subtract(w), wet, a.add(w), wet, a.add(w).add(0.0, -long_, 0.0), gone, a.subtract(w).add(0.0, -long_, 0.0), gone);
			}
		});
	}

	/** A block of so much either way, leaning {@code lean} sideways from its foot up, each face its own shade. */
	private static void slab(VertexConsumer buffer, PoseStack.Pose pose, Vec3 c, Vec3 x, Vec3 z, double hx, double hy, double hz, double lean, int rgb) {
		Vec3 ax = x.scale(hx), az = z.scale(hz), top = c.add(z.scale(lean * hy)).add(0.0, hy, 0.0), foot = c.subtract(z.scale(lean * hy)).add(0.0, -hy, 0.0);
		Vec3[] round = {ax.add(az), ax.subtract(az), ax.scale(-1.0).subtract(az), az.subtract(ax)};
		for (int i = 0; i < 4; i++) {
			Vec3 a = round[i], b = round[(i + 1) % 4];
			int color = Flat.shade(rgb & 0xFFFFFF, i % 2 == 0 ? 0.8F : 0.62F);
			Flat.both(buffer, pose, foot.add(a), color, foot.add(b), color, top.add(b), color, top.add(a), color);
		}
		int lit = Flat.shade(rgb & 0xFFFFFF, 1.0F), under = Flat.shade(rgb & 0xFFFFFF, 0.45F);
		Flat.both(buffer, pose, top.add(round[0]), lit, top.add(round[1]), lit, top.add(round[2]), lit, top.add(round[3]), lit);
		Flat.both(buffer, pose, foot.add(round[0]), under, foot.add(round[1]), under, foot.add(round[2]), under, foot.add(round[3]), under);
	}

	/** One joint of a tendril: four-sided, each side its own shade. */
	private static void tube(VertexConsumer buffer, PoseStack.Pose pose, Vec3 a, Vec3 b, Vec3 x, Vec3 y, double wa, double wb, int color) {
		for (int i = 0; i < 4; i++) {
			Vec3 u = Flat.around(x, y, i * Mth.HALF_PI), v = Flat.around(x, y, (i + 1) * Mth.HALF_PI);
			int c = Flat.shade(color & 0xFFFFFF, 0.7F + 0.1F * i);
			Flat.both(buffer, pose, a.add(u.scale(wa)), c, a.add(v.scale(wa)), c, b.add(v.scale(wb)), c, b.add(u.scale(wb)), c);
		}
	}

	/** Cuts crossing the open ground, at nothing in particular: a crescent each, there and gone. */
	private static void cuts(LevelRenderContext context, CutStorm.Storm storm, Vec3 camera, float t, boolean low) {
		boolean water = storm.which() == CutStorm.Kind.WATER;
		int edge = storm.which().edge, now = (int)t;
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.lightning(), (pose, buffer) -> {
			for (int born = Math.max(CutStorm.OPEN, now - CUT_LIFE + 1); born <= now; born++) {
				if (born % 2 != 0) {
					continue;
				}
				float age = (t - born) / CUT_LIFE;
				if (age < 0.0F || age >= 1.0F) {
					continue;
				}
				for (int n = 0; n < (low ? CUTS_LOW : CUTS); n++) {
					int k = born * 16 + n;
					double turn = Flat.hash(storm.seed(), k, 4) * Math.PI * 2.0, out = CutStorm.RADIUS * Math.sqrt(Flat.hash(storm.seed(), k, 5)) * 0.95;
					Vec3 c = storm.at().add(Math.cos(turn) * out, water ? 1.0 + 7.0 * Flat.hash(storm.seed(), k, 6) : 0.8 + 1.6 * Flat.hash(storm.seed(), k, 6), Math.sin(turn) * out).subtract(camera);
					double way = Flat.hash(storm.seed(), k, 7) * Math.PI * 2.0;
					Vec3 x = new Vec3(Math.cos(way), water ? 1.6 * Flat.hash(storm.seed(), k, 8) - 0.8 : 0.1, Math.sin(way)).normalize(), y = Flat.side(x);
					crescent(buffer, pose, c, x, y, 3.0 + 5.0 * Flat.hash(storm.seed(), k, 9), age, edge);
				}
			}
		});
	}

	/** Part of a circle, thick in the middle and nothing at its ends, painted along its length as {@code age} goes from 0 to 1. */
	private static void crescent(VertexConsumer buffer, PoseStack.Pose pose, Vec3 c, Vec3 x, Vec3 y, double r, float age, int color) {
		float tip = Math.min(1.0F, age * 2.5F), fade = 1.0F - age * age;
		int joints = 7;
		Vec3 inA = null, outA = null;
		for (int i = 0; i <= joints; i++) {
			float share = i / (float)joints * tip, angle = (share - 0.5F) * 2.0F;
			double thick = 0.09 * r * Mth.sin(share * Mth.PI) * fade;
			Vec3 way = Flat.around(x, y, angle), in = c.add(way.scale(r - thick)), out = c.add(way.scale(r + thick * 0.3));
			if (inA != null) {
				int dim = ARGB.color((int)(70 * fade), color), bright = ARGB.color((int)(230 * fade), color);
				Flat.both(buffer, pose, inA, dim, outA, bright, out, bright, in, dim);
			}
			inA = in;
			outA = out;
		}
	}

	/** The Long Wave: a tall sheet of dark water, and its white edge going ahead of it. */
	private static void wave(LevelRenderContext context, CutStorm.Storm storm, Vec3 camera, float since) {
		double tip = CutStorm.WAVE_REACH * CutStorm.front(since), tail = Math.max(1.0, tip - 26.0);
		float fade = since < CutStorm.RUN ? 1.0F : Math.max(0.0F, 1.0F - (since - CutStorm.RUN) / 12.0F);
		if (fade <= 0.0F) {
			return;
		}
		Vec3 way = new Vec3(Math.cos(storm.way()), 0.0, Math.sin(storm.way())), side = Flat.side(way), from = storm.from().subtract(camera);
		int joints = 10;
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.debugQuads(), (pose, buffer) -> {
			for (int s = -1; s <= 1; s += 2) {
				for (int i = 0; i < joints; i++) {
					double a = Mth.lerp(i / (double)joints, tail, tip), b = Mth.lerp((i + 1) / (double)joints, tail, tip);
					double ha = CutStorm.WAVE_ABOVE * Math.sqrt((a - tail) / (tip - tail + 0.01)) * fade, hb = CutStorm.WAVE_ABOVE * Math.sqrt((b - tail) / (tip - tail + 0.01)) * fade;
					int foot = Flat.shade(storm.which().deep, 0.7F), crest = Flat.shade(mix(storm.which().deep, storm.which().edge, 0.55F), s < 0 ? 0.9F : 1.0F);
					Vec3 wide = side.scale(s * 1.3);
					Flat.both(buffer, pose, from.add(way.scale(a)).add(wide).add(0.0, -3.0, 0.0), foot, from.add(way.scale(b)).add(wide).add(0.0, -3.0, 0.0), foot,
						from.add(way.scale(b)).add(0.0, hb, 0.0), crest, from.add(way.scale(a)).add(0.0, ha, 0.0), crest);
				}
			}
		});
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.lightning(), (pose, buffer) -> {
			int bright = ARGB.color((int)(240 * fade), 0xEAF6FF), gone = ARGB.color(0, storm.which().edge);
			// the edge bows forward in the middle
			for (int i = 0; i < joints; i++) {
				float a = i / (float)joints, b = (i + 1) / (float)joints;
				double ya = Mth.lerp(a, -3.0, CutStorm.WAVE_ABOVE + 1.0), yb = Mth.lerp(b, -3.0, CutStorm.WAVE_ABOVE + 1.0);
				double xa = tip + 3.0 * Mth.sin(a * Mth.PI), xb = tip + 3.0 * Mth.sin(b * Mth.PI);
				Flat.both(buffer, pose, from.add(way.scale(xa - 3.5)).add(0.0, ya, 0.0), gone, from.add(way.scale(xa)).add(0.0, ya, 0.0), bright,
					from.add(way.scale(xb)).add(0.0, yb, 0.0), bright, from.add(way.scale(xb - 3.5)).add(0.0, yb, 0.0), gone);
			}
		});
	}

	/** The Reaping: one great cable of tendrils from the caster, swung from their right to their left, and the red it leaves in the air. */
	private static void reaping(LevelRenderContext context, CutStorm.Storm storm, Vec3 camera, float since, boolean low) {
		float fade = since < CutStorm.RUN ? 1.0F : Math.max(0.0F, 1.0F - (since - CutStorm.RUN) / 10.0F);
		if (fade <= 0.0F) {
			return;
		}
		double swung = CutStorm.front(since), head = storm.way() + CutStorm.REAP_HALF * (1.0 - 2.0 * swung);
		Vec3 from = storm.from().add(0.0, 1.3, 0.0).subtract(camera);
		int strands = low ? 2 : 4, joints = 14;
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.debugQuads(), (pose, buffer) -> {
			Vec3 up = new Vec3(0.0, 1.0, 0.0);
			for (int n = 0; n < strands; n++) {
				Vec3 before = null, side = null;
				double wide = 0.0;
				for (int j = 0; j <= joints; j++) {
					float share = j / (float)joints;
					// the far end trails behind the near
					double angle = head + 0.5 * share * share * (since < CutStorm.RUN ? 1.0 : fade), out = CutStorm.REAP_REACH * share * fade;
					Vec3 way = new Vec3(Math.cos(angle), 0.0, Math.sin(angle)), across = Flat.side(way);
					float twist = share * 9.0F + n * Mth.TWO_PI / strands + since * 0.4F;
					Vec3 p = from.add(way.scale(out)).add(Flat.around(across, up, twist).scale(0.55 * Mth.sin(Math.min(1.0F, share * 1.2F) * Mth.PI)));
					double w = 0.5 * Math.pow(1.0 - share, 0.5) + 0.06;
					if (before != null) {
						tube(buffer, pose, before, p, side, up, wide, w, mix(storm.which().deep, storm.which().edge, 0.15F + 0.12F * n));
					}
					before = p;
					side = across;
					wide = w;
				}
			}
		});
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.lightning(), (pose, buffer) -> {
			int steps = low ? 10 : 20;
			double behind = Math.min(1.3, CutStorm.REAP_HALF * 2.0 * swung);
			for (int i = 0; i < steps; i++) {
				double a = head + behind * i / steps, b = head + behind * (i + 1) / steps;
				Vec3 da = new Vec3(Math.cos(a), 0.0, Math.sin(a)), db = new Vec3(Math.cos(b), 0.0, Math.sin(b));
				int ca = ARGB.color((int)(130 * fade * (1.0F - i / (float)steps)), storm.which().edge), cb = ARGB.color((int)(130 * fade * (1.0F - (i + 1) / (float)steps)), storm.which().edge);
				int none = ARGB.color(0, storm.which().edge);
				Flat.both(buffer, pose, from.add(da.scale(CutStorm.REAP_REACH * 0.35)), none, from.add(da.scale(CutStorm.REAP_REACH)), ca,
					from.add(db.scale(CutStorm.REAP_REACH)), cb, from.add(db.scale(CutStorm.REAP_REACH * 0.35)), none);
			}
		});
	}
}
