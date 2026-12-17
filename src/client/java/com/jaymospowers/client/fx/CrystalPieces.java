package com.jaymospowers.client.fx;

import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.core.fx.MagicFx;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * What the crystal body sheds (Andy's picks, 2026-12-17): it gathers out of small square pieces of itself as it forms and
 * breaks back into them as it goes, with a glass chime and a crystal shatter; and a blade or fist that swings leaves a long,
 * thin, bright streak behind its end that hangs about half a second and then comes apart into motes. The pieces are flat
 * lit squares, the body's own plates, drawn here; the motes the streak leaves are {@link Fx#mote}. Only drawn for whoever
 * sees the spirit: callers check that before they ask for any of it.
 * <p>
 * Kingdoms keeps the same class for the spirits ({@code client/spirits/CrystalPieces}). Change the two together.
 */
public final class CrystalPieces {
	/** A piece: how long it lives (ticks, least and spread), its size (blocks, least and spread), how fast it flies off, and how far a gathering one starts. */
	static final int LIFE = 14, LIFE_SPREAD = 10;
	static final float SIZE = 0.05F, SIZE_SPREAD = 0.06F, SPEED = 0.09F, GATHER_FROM = 0.9F;
	/** The most pieces at once, and in low-end mode. */
	static final int CAP = 360, CAP_LOW = 120;
	/** Pieces per breaking or forming, at most (the body's points are fewer for small things). */
	static final int PER_BURST = 40;
	/** The streak: how long each point of it hangs (ticks), how wide it is at its newest (blocks), and the chance each point leaves a mote as it goes. */
	static final float STREAK_LIFE = 10.0F, STREAK_WIDTH = 0.07F, STREAK_MOTE = 0.35F;
	/** The most points a streak keeps. */
	static final int STREAK_POINTS = 40;
	/** The glass sounds: a chime as it forms, a shatter as it breaks, a ringing swish as a blade cuts (volume, pitch). */
	static final float CHIME_VOLUME = 0.55F, SHATTER_VOLUME = 0.35F, SWISH_VOLUME = 0.45F;

	private static final class Piece {
		double x, y, z, vx, vy, vz;
		float age, life, size, spin;
		int color;
		boolean gather;
	}

	private record Point(double x, double y, double z, double at) {
	}

	private static final class Streak {
		final ArrayDeque<Point> points = new ArrayDeque<>();
		int color;
	}

	private static final List<Piece> PIECES = new ArrayList<>();
	private static final Map<Integer, Streak> STREAKS = new HashMap<>();

	private CrystalPieces() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(CrystalPieces::tick);
		LevelRenderEvents.COLLECT_SUBMITS.register(CrystalPieces::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			PIECES.clear();
			STREAKS.clear();
		});
	}

	private static boolean lowEnd() {
		return LowEndMode.on();
	}

	/**
	 * The body coming apart ({@code gather} false: pieces fly off it) or together ({@code gather} true: they fly in to it), from
	 * the face middles of its last draw ({@code shape}, camera-relative, so {@code camera} puts them in the world).
	 */
	public static void burst(Crystal.Shape shape, Vec3 camera, int color, boolean gather, boolean sound) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null || shape.count == 0) {
			return;
		}
		RandomSource random = level.getRandom();
		int cap = lowEnd() ? CAP_LOW : CAP;
		int n = Math.min(PER_BURST, shape.count * (lowEnd() ? 1 : 2));
		double cx = 0, cy = 0, cz = 0;
		for (int i = 0; i < n; i++) {
			if (PIECES.size() >= cap) {
				PIECES.remove(0);
			}
			int k = random.nextInt(shape.count) * 3;
			Piece p = new Piece();
			double x = shape.points[k] + camera.x, y = shape.points[k + 1] + camera.y, z = shape.points[k + 2] + camera.z;
			cx += x;
			cy += y;
			cz += z;
			double dx = random.nextGaussian(), dy = random.nextGaussian() + 0.4, dz = random.nextGaussian();
			double len = Math.max(0.01, Math.sqrt(dx * dx + dy * dy + dz * dz));
			p.life = LIFE + random.nextInt(LIFE_SPREAD);
			p.size = SIZE + random.nextFloat() * SIZE_SPREAD;
			p.spin = random.nextFloat() * Mth.TWO_PI;
			p.color = color;
			p.gather = gather;
			if (gather) {
				// it starts out away and flies in, arriving as the body is whole
				double from = GATHER_FROM * (0.5 + random.nextDouble());
				p.x = x + dx / len * from;
				p.y = y + dy / len * from;
				p.z = z + dz / len * from;
				p.vx = (x - p.x) / p.life;
				p.vy = (y - p.y) / p.life;
				p.vz = (z - p.z) / p.life;
			} else {
				p.x = x;
				p.y = y;
				p.z = z;
				double v = SPEED * (0.4 + random.nextDouble());
				p.vx = dx / len * v;
				p.vy = dy / len * v;
				p.vz = dz / len * v;
			}
			PIECES.add(p);
		}
		if (sound && n > 0) {
			cx /= n;
			cy /= n;
			cz /= n;
			if (gather) {
				level.playLocalSound(cx, cy, cz, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, CHIME_VOLUME, 1.1F + random.nextFloat() * 0.3F, false);
			} else {
				level.playLocalSound(cx, cy, cz, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, SHATTER_VOLUME, 1.2F + random.nextFloat() * 0.2F, false);
				level.playLocalSound(cx, cy, cz, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, SHATTER_VOLUME * 0.4F, 1.6F, false);
			}
		}
	}

	/** One more point on the streak behind {@code id}'s blade (in the world), in {@code color}; a new streak rings as it starts. */
	public static void streak(int id, double x, double y, double z, int color) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null) {
			return;
		}
		double now = level.getGameTime() + minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Streak s = STREAKS.computeIfAbsent(id, k -> new Streak());
		s.color = color;
		Point last = s.points.peekLast();
		if (last == null || now - last.at() > STREAK_LIFE) {
			level.playLocalSound(x, y, z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, SWISH_VOLUME, 1.9F, false);
			level.playLocalSound(x, y, z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, SWISH_VOLUME * 0.5F, 1.6F, false);
		}
		if (last != null && (last.x() - x) * (last.x() - x) + (last.y() - y) * (last.y() - y) + (last.z() - z) * (last.z() - z) < 1.0E-4) {
			return;
		}
		s.points.addLast(new Point(x, y, z, now));
		while (s.points.size() > STREAK_POINTS) {
			s.points.pollFirst();
		}
	}

	private static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level == null || minecraft.isPaused()) {
			return;
		}
		for (Iterator<Piece> it = PIECES.iterator(); it.hasNext();) {
			Piece p = it.next();
			p.age++;
			if (p.age >= p.life) {
				it.remove();
				continue;
			}
			p.x += p.vx;
			p.y += p.vy;
			p.z += p.vz;
			if (!p.gather) {
				p.vx *= 0.9;
				p.vy = p.vy * 0.9 - 0.004;
				p.vz *= 0.9;
			}
		}
		double now = level.getGameTime();
		RandomSource random = level.getRandom();
		for (Iterator<Streak> it = STREAKS.values().iterator(); it.hasNext();) {
			Streak s = it.next();
			while (!s.points.isEmpty() && now - s.points.peekFirst().at() > STREAK_LIFE) {
				Point gone = s.points.pollFirst();
				// it comes apart into motes as it goes
				if (random.nextFloat() < (lowEnd() ? STREAK_MOTE * 0.4F : STREAK_MOTE)) {
					level.addParticle(MagicFx.mote(s.color & 0xFFFFFF, 0.6F), gone.x(), gone.y(), gone.z(), (random.nextDouble() - 0.5) * 0.02, 0.01,
						(random.nextDouble() - 0.5) * 0.02);
				}
			}
			if (s.points.isEmpty()) {
				it.remove();
			}
		}
	}

	private static void render(LevelRenderContext context) {
		if (PIECES.isEmpty() && STREAKS.isEmpty()) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null) {
			return;
		}
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		double now = minecraft.level.getGameTime() + partial;
		Vec3 camera = context.levelState().cameraRenderState.pos;
		var orientation = context.levelState().cameraRenderState.orientation;
		PoseStack flat = new PoseStack();
		// camera-relative copies, so the draw can run later
		float[] pieces = new float[PIECES.size() * 6];
		int[] colors = new int[PIECES.size()];
		int n = 0;
		for (Piece p : PIECES) {
			float t = (p.age + partial) / p.life;
			float alpha = p.gather ? Math.min(1.0F, t * 3.0F) : 1.0F - t * t;
			pieces[n * 6] = (float)(p.x + p.vx * partial - camera.x);
			pieces[n * 6 + 1] = (float)(p.y + p.vy * partial - camera.y);
			pieces[n * 6 + 2] = (float)(p.z + p.vz * partial - camera.z);
			pieces[n * 6 + 3] = p.size * (p.gather ? 1.0F - 0.5F * t : 1.0F);
			pieces[n * 6 + 4] = p.spin + (p.age + partial) * 0.3F;
			pieces[n * 6 + 5] = alpha;
			colors[n] = p.color;
			n++;
		}
		int count = n;
		org.joml.Vector3f right = new org.joml.Vector3f(1, 0, 0).rotate(orientation), up = new org.joml.Vector3f(0, 1, 0).rotate(orientation);
		List<float[]> streaks = new ArrayList<>();
		List<Integer> streakColors = new ArrayList<>();
		for (Streak s : STREAKS.values()) {
			if (s.points.size() < 2) {
				continue;
			}
			float[] line = new float[s.points.size() * 4];
			int i = 0;
			for (Point p : s.points) {
				line[i] = (float)(p.x() - camera.x);
				line[i + 1] = (float)(p.y() - camera.y);
				line[i + 2] = (float)(p.z() - camera.z);
				line[i + 3] = (float)Mth.clamp(1.0 - (now - p.at()) / STREAK_LIFE, 0.0, 1.0);
				i += 4;
			}
			streaks.add(line);
			streakColors.add(s.color);
		}
		context.submitNodeCollector().submitCustomGeometry(flat, RenderTypes.lightning(), (pose, buffer) -> {
			for (int i = 0; i < count; i++) {
				square(buffer, pose, pieces, i * 6, colors[i], right, up);
			}
			for (int s = 0; s < streaks.size(); s++) {
				ribbon(buffer, pose, streaks.get(s), streakColors.get(s));
			}
		});
	}

	/** A piece: a small square turned to the camera, spinning in its plane. */
	private static void square(VertexConsumer buffer, PoseStack.Pose pose, float[] p, int i, int color, org.joml.Vector3f right, org.joml.Vector3f up) {
		float x = p[i], y = p[i + 1], z = p[i + 2], s = p[i + 3] * 0.5F, a = p[i + 4];
		float c = Mth.cos(a) * s, sn = Mth.sin(a) * s;
		// the square's two half-diagonals in the camera's plane
		float ux = right.x * c + up.x * sn, uy = right.y * c + up.y * sn, uz = right.z * c + up.z * sn;
		float vx = -right.x * sn + up.x * c, vy = -right.y * sn + up.y * c, vz = -right.z * sn + up.z * c;
		int col = ARGB.color(Mth.clamp((int)(p[i + 5] * 255.0F), 0, 255), color);
		buffer.addVertex(pose, x - ux - vx, y - uy - vy, z - uz - vz).setColor(col);
		buffer.addVertex(pose, x + ux - vx, y + uy - vy, z + uz - vz).setColor(col);
		buffer.addVertex(pose, x + ux + vx, y + uy + vy, z + uz + vz).setColor(col);
		buffer.addVertex(pose, x - ux + vx, y - uy + vy, z - uz + vz).setColor(col);
	}

	/** The streak: a thin strip along its points, turned to the camera, thinning and fading with each point's age. */
	private static void ribbon(VertexConsumer buffer, PoseStack.Pose pose, float[] l, int color) {
		for (int i = 0; i + 7 < l.length; i += 4) {
			float ax = l[i], ay = l[i + 1], az = l[i + 2], bx = l[i + 4], by = l[i + 5], bz = l[i + 6];
			float ka = l[i + 3], kb = l[i + 7];
			float dx = bx - ax, dy = by - ay, dz = bz - az;
			float mx = (ax + bx) * 0.5F, my = (ay + by) * 0.5F, mz = (az + bz) * 0.5F;
			float sx = dy * -mz - dz * -my, sy = dz * -mx - dx * -mz, sz = dx * -my - dy * -mx;
			float sl = Mth.sqrt(sx * sx + sy * sy + sz * sz);
			if (sl < 1.0E-7F) {
				continue;
			}
			float wa = STREAK_WIDTH * 0.5F * ka / sl, wb = STREAK_WIDTH * 0.5F * kb / sl;
			int ca = ARGB.color(Mth.clamp((int)(255.0F * ka), 0, 255), color), cb = ARGB.color(Mth.clamp((int)(255.0F * kb), 0, 255), color);
			buffer.addVertex(pose, ax - sx * wa, ay - sy * wa, az - sz * wa).setColor(ca);
			buffer.addVertex(pose, ax + sx * wa, ay + sy * wa, az + sz * wa).setColor(ca);
			buffer.addVertex(pose, bx + sx * wb, by + sy * wb, bz + sz * wb).setColor(cb);
			buffer.addVertex(pose, bx - sx * wb, by - sy * wb, bz - sz * wb).setColor(cb);
		}
	}
}
