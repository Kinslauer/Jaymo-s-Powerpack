package com.jaymospowers.client.finisher;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.finisher.Finishers;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The execution camera (Andy, 2026-12-12: "an execution camera, that cuts around during the execution so you can see more
 * than just the back of your character"). His picks: the one doing it and a player it's done to both see it; two or three
 * cuts, made on the move's beats: a wide shot from the side for the grab and wind-up, a close one on each blow (pushed in
 * a little as it lands, no slow motion), and a low one from behind the one taken, looking up at you, for what comes after;
 * the HUD cleared and black bars in; a shot that would sit inside a wall is skipped (the other side tried, else the view
 * over your shoulder, Shoulder Surfing's here); every execution that ends a fight (one with other foes still about plays
 * in the usual view: {@link Finishers.Finish#film}); on, switched in the ] wheel's Skills slice ({@link #enabled},
 * kept in {@code config/jaymospowers-execution-camera.txt}). Jaymo's Kitchen has the same camera for its own executions.
 *
 * <p>The camera is only drawn from somewhere else ({@code ExecutionCameraMixin}, after Shoulder Surfing's); your aim and keys
 * are untouched. An ultimate's or the beam battle's film keeps the view while it runs.
 */
public final class ExecutionCamera {
	// ===== the knobs ================================================================================================
	/** Each bar's height, as a share of the screen's; how much of the way they slide a tick. */
	static final float BAR_SHARE = 0.1F, BAR_EASE = 0.3F;
	/** The wide shot: how far out to the side of the two (blocks), how high, and how far it drifts round over the shot (degrees). */
	static final double WIDE_OUT = 3.6, WIDE_UP = 1.5, WIDE_DRIFT = 10.0;
	/** The close shot on a blow: how far out from where it lands, how far back toward you, and how high (blocks). */
	static final double CLOSE_OUT = 1.6, CLOSE_BACK = 0.5, CLOSE_UP = 0.45;
	/** The close shot starts this many ticks before a blow lands, and holds this many after. */
	static final int BLOW_BEFORE = 3, BLOW_AFTER = 6;
	/** The push in as a blow lands: the share of the way in, the ticks to get there, and the ticks to ease back. */
	static final double PUSH = 0.3;
	static final float PUSH_IN = 2.0F, PUSH_OUT = 6.0F;
	/** The low shot: how far behind the one taken (blocks, away from you), off to the side, and how high. */
	static final double LOW_BACK = 2.2, LOW_SIDE = 0.7, LOW_UP = 0.3;
	/**
	 * Two bodies acting a move out together ({@link ScenePose}) go over and round each other, so theirs is one shot from the
	 * side all the way through: how far out (and how much further for each block they're apart), how high, and how far
	 * round it swings from first to last (degrees).
	 */
	static final double SCENE_OUT = 5.0, SCENE_APART = 0.45, SCENE_UP = 0.35, SCENE_SWING = 50.0;
	/**
	 * A takedown off a ledge, a wall, a ceiling or through a hatch ({@link Finishers.Kind#ambush}) has walls round it, so the
	 * turns tried for its shot (degrees further round from square on), how much of the way out it's tried from, and how often
	 * through the move each is looked at (ticks). One may be far over the other: it stands this much further out for each block.
	 */
	private static final float[] LEANS = {0.0F, 25.0F, -25.0F, 50.0F, -50.0F}, OUTS = {1.0F, 0.7F, 0.45F};
	private static final double AMBUSH_APART = 1.1;
	private static final int LOOKS = 5;
	/** Kept this far off a wall (blocks) when checking a shot has room. */
	static final double ROOM = 0.25;
	// ================================================================================================================

	enum Shot { WIDE, CLOSE, LOW }

	/** Whose execution is filmed (entity ids), and which. */
	private static int executorId = -1, targetId = -1;
	private static Finishers.@Nullable Kind kind;
	/** The shot now, which side of the line it's taken from (1 or -1), and whether it found room (else over the shoulder). */
	private static @Nullable Shot shot;
	private static int shotStart = -1;
	private static float side = 1.0F, lean, near = 1.0F;
	private static boolean shotClear, running, victimView;
	private static float bars, barsO;
	private static final String FILE = "jaymospowers-execution-camera.txt";
	private static boolean enabled = true, loaded;

	private ExecutionCamera() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (!minecraft.isPaused()) {
				tick(minecraft);
			}
		});
	}

	/** Whether the execution camera has the view now (the HUD is cleared for it). */
	public static boolean running() {
		return running;
	}

	/** Whether executions are filmed (the wheel's switch; on till switched off). */
	public static boolean enabled() {
		if (!loaded) {
			loaded = true;
			try {
				Path file = FabricLoader.getInstance().getConfigDir().resolve(FILE);
				if (Files.exists(file)) {
					enabled = !Files.readString(file).trim().equals("off");
				}
			} catch (IOException | RuntimeException e) {
				JaymosPowers.LOGGER.warn("Couldn't read the execution camera's switch; it stays on", e);
			}
		}
		return enabled;
	}

	/** Switches the execution camera; returns the new setting. */
	public static boolean toggle() {
		enabled = !enabled();
		try {
			Files.writeString(FabricLoader.getInstance().getConfigDir().resolve(FILE), enabled ? "on\n" : "off\n");
		} catch (IOException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't save the execution camera's switch", e);
		}
		return enabled;
	}

	private static void tick(Minecraft minecraft) {
		barsO = bars;
		LocalPlayer self = minecraft.player;
		Level level = minecraft.level;
		Entity executor = null;
		Finishers.Finish finish = null;
		if (self != null && level != null && enabled()
			&& !com.jaymospowers.client.UltimateCinematic.filming() && !com.jaymospowers.client.BeamCinematic.running()) {
			finish = Finishers.of(self);
			if (finish != null) {
				executor = self;
			} else {
				for (Player other : level.players()) {
					Finishers.Finish theirs = other == self ? null : Finishers.of(other);
					if (theirs != null && theirs.target() == self.getId()) {
						executor = other;
						finish = theirs;
						break;
					}
				}
				// (or a mob doing one of those to you: com.jaymospowers.core.wounds.MobScenes)
				Integer holder = executor != null ? null : self.getAttached(com.jaymospowers.core.finisher.ExecutionLock.HELD);
				Entity by = holder == null ? null : level.getEntity(holder);
				if (by instanceof net.minecraft.world.entity.Mob && ScenePose.stage(by) != null) {
					executor = by;
					finish = Finishers.of(by);
				}
			}
		}
		Finishers.Kind now = finish == null ? null : finish.type();
		float t = finish == null ? -1.0F : finish.at(level.getGameTime(), 0.0F);
		// (Andy, 2026-12-12: "executions during combat shouldnt get a scene or letterboxing until its the last enemy in the
		// fight") one with other foes still about plays in the usual view, HUD and all: Finishers#lastInFight
		boolean on = now != null && finish.film() && t >= 0.0F && t < now.length
			// (a scene is watched to its end, though the body has become its corpse by then)
			&& (now.scene() && running || level.getEntity(finish.target()) != null);
		// the Films setting and the skip key (Andy's accessibility picks, 2026-12-19): a skipped one stays skipped to its end
		if (now == null) {
			skippedOne = false;
		} else if (running && com.jaymospowers.client.FilmPrefs.skipped()) {
			skippedOne = true;
		}
		on &= !skippedOne && com.jaymospowers.client.FilmPrefs.allows(true);
		if (!on) {
			if (running) {
				stop(minecraft);
			}
		} else {
			if (!running || executor.getId() != executorId || finish.target() != targetId || now != kind) {
				if (!running) {
					com.jaymospowers.client.FilmPrefs.drain();
				}
				running = true;
				executorId = executor.getId();
				targetId = finish.target();
				kind = now;
				shot = null;
				side = level.getRandom().nextBoolean() ? 1.0F : -1.0F;
			}
			// someone else's execution of you: watched from outside your eyes too (put back after)
			if (executor != self && minecraft.options.getCameraType() == CameraType.FIRST_PERSON) {
				victimView = true;
				minecraft.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			}
			Shot want = now.scene() ? Shot.WIDE : shotAt(now, t);
			if (want != shot) {
				shot = want;
				shotStart = (int) t;
				pickSide(level, executor, level.getEntity(targetId));
			}
		}
		if (running) {
			// our own HUD's zoned pieces (the badge, chips, bars, docks) go with the rest of it
			com.jaymospowers.client.hud.HudZones.hideFor(100L);
		}
		bars += ((running ? 1.0F : 0.0F) - bars) * BAR_EASE;
		if (!running && bars < 0.01F) {
			bars = 0.0F;
		}
	}

	/** The execution under way was skipped (the skip key): no film for it, to its end. */
	private static boolean skippedOne;

	private static void stop(Minecraft minecraft) {
		running = false;
		shot = null;
		kind = null;
		executorId = targetId = -1;
		if (victimView) {
			victimView = false;
			if (minecraft.options.getCameraType() == CameraType.THIRD_PERSON_BACK) {
				minecraft.options.setCameraType(CameraType.FIRST_PERSON);
			}
		}
	}

	/** The shot at {@code t} ticks into the move: close round each blow, wide before the first, low between and after. */
	static Shot shotAt(Finishers.Kind kind, float t) {
		int[] beats = kind.beats;
		if (beats.length == 0) {
			return t < kind.length * 0.5F ? Shot.WIDE : Shot.LOW;
		}
		for (int beat : beats) {
			if (t >= beat - BLOW_BEFORE && t < beat + BLOW_AFTER) {
				return Shot.CLOSE;
			}
		}
		return t < beats[0] - BLOW_BEFORE ? Shot.WIDE : Shot.LOW;
	}

	/** As a shot starts: the side it's taken from with room (this side, else the other), or none (over the shoulder). */
	private static void pickSide(Level level, Entity executor, @Nullable Entity target) {
		if (target == null && (kind == null || !kind.scene()) || shot == null) {
			shotClear = false;
			return;
		}
		lean = 0.0F;
		near = 1.0F;
		if (kind != null && kind.ambush() && ScenePose.stage(executor) != null) {
			pickAngle(level, executor);
			return;
		}
		for (float trySide : new float[] {side, -side}) {
			Vec3[] scene = scene(executor, trySide, shotStart, 1.0F);
			if (scene == null && target == null) {
				break;
			}
			Vec3[] view = scene != null ? scene : place(shot, executor.position(), target.position(), trySide, shotStart, 1.0F);
			if (clear(level, executor, view[1], view[0])) {
				side = trySide;
				shotClear = true;
				return;
			}
		}
		shotClear = false;
	}

	/** For a takedown among walls: the side, the turn and the distance that see the most of both of them, from first to last. */
	private static void pickAngle(Level level, Entity executor) {
		float best = 0.0F, bestSide = side, bestLean = 0.0F, bestNear = 1.0F;
		for (float out : OUTS) {
			for (float turn : LEANS) {
				for (float trySide : new float[] {side, -side}) {
					near = out;
					lean = turn;
					// (from all the way out and square on, unless another sees more)
					float score = seen(level, executor, trySide) - Math.abs(turn) * 0.01F - (1.0F - out) * 12.0F;
					if (score > best) {
						best = score;
						bestSide = trySide;
						bestLean = turn;
						bestNear = out;
					}
				}
			}
		}
		side = bestSide;
		lean = bestLean;
		near = bestNear;
		shotClear = best > 0.0F;
	}

	/** How often through the move each of them is seen from {@code trySide} at this turn and distance; below 0 if it's ever in a block. */
	private static float seen(Level level, Entity executor, float trySide) {
		float seen = 0.0F;
		for (int t = 0; t < kind.length; t += LOOKS) {
			Vec3 me = ScenePose.meMiddle(executor, t), foe = ScenePose.foeMiddle(executor, t);
			Vec3[] view = scene(me, foe, executor, trySide, t, 1.0F);
			if (view == null || me == null || foe == null || !level.noCollision(null, new AABB(view[0], view[0]).inflate(ROOM))) {
				return -100.0F;
			}
			seen += (clear(level, executor, me, view[0]) ? 1.0F : 0.0F) + (clear(level, executor, foe, view[0]) ? 1.0F : 0.0F);
		}
		return seen;
	}

	/** Whether the camera at {@code camera} sees {@code focus} with nothing between and isn't itself in a block. */
	private static boolean clear(Level level, Entity executor, Vec3 focus, Vec3 camera) {
		AABB box = new AABB(camera, camera).inflate(ROOM);
		if (!level.noCollision(null, box)) {
			return false;
		}
		HitResult hit = level.clip(new ClipContext(focus, camera, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, executor));
		return hit.getType() == HitResult.Type.MISS || hit.getLocation().distanceTo(camera) < ROOM;
	}

	/**
	 * Where the camera is and what it looks at for {@code shot}: {camera, focus}. {@code from} is the executor's feet,
	 * {@code to} the one taken; {@code t} is the move's tick (the drift and the push in follow it).
	 */
	static Vec3[] place(Shot shot, Vec3 from, Vec3 to, float side, float t, float scale) {
		Vec3 line = new Vec3(to.x - from.x, 0.0, to.z - from.z);
		line = line.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : line.normalize();
		Vec3 across = new Vec3(-line.z, 0.0, line.x).scale(side);
		switch (shot) {
			case WIDE -> {
				Vec3 middle = from.add(to).scale(0.5);
				Vec3 focus = middle.add(0.0, 0.8 * scale, 0.0);
				double drift = Math.toRadians(WIDE_DRIFT * side * Mth.clamp((t - shotStart) / 30.0F, 0.0F, 1.0F));
				Vec3 out = rotate(across, drift).scale(WIDE_OUT * scale);
				return new Vec3[] {middle.add(out).add(0.0, WIDE_UP * scale, 0.0), focus};
			}
			case CLOSE -> {
				Vec3 focus = from.add(line.scale(from.distanceTo(new Vec3(to.x, from.y, to.z)) * 0.75)).add(0.0, 0.45 * scale, 0.0);
				Vec3 camera = focus.add(across.scale(CLOSE_OUT * scale)).subtract(line.scale(CLOSE_BACK * scale)).add(0.0, CLOSE_UP * scale, 0.0);
				double push = PUSH * pushAt(t);
				return new Vec3[] {camera.add(focus.subtract(camera).scale(push)), focus};
			}
			default -> {
				Vec3 camera = to.add(line.scale(LOW_BACK * scale)).add(across.scale(LOW_SIDE * scale)).add(0.0, LOW_UP * scale, 0.0);
				return new Vec3[] {camera, from.add(0.0, 1.1 * scale, 0.0)};
			}
		}
	}

	/** {camera, focus} on two in a scene, or null if they're in none. */
	private static Vec3 @Nullable [] scene(Entity executor, float side, float t, float partialTicks) {
		return scene(ScenePose.middle(executor, partialTicks), ScenePose.foeMiddle(executor, t), executor, side, t, partialTicks);
	}

	/** As above, with the middles of the two of them where they're given. */
	private static Vec3 @Nullable [] scene(@Nullable Vec3 a, @Nullable Vec3 b, Entity executor, float side, float t, float partialTicks) {
		var stage = ScenePose.stage(executor);
		if (stage == null || kind == null) {
			return null;
		}
		a = a == null ? executor.getPosition(partialTicks).add(0.0, 0.9, 0.0) : a;
		b = b == null ? a : b;
		Vec3 focus = a.add(b).scale(0.5);
		Vec3 right = stage.at(0.0, 0.0, 1.0).subtract(stage.at(0.0, 0.0, 0.0));
		double round = SCENE_SWING * (0.5 - t / kind.length);
		double out = (SCENE_OUT + (kind.ambush() ? AMBUSH_APART : SCENE_APART) * a.distanceTo(b)) * near * (1.0 - PUSH * 0.5 * pushAt(t));
		Vec3 way = rotate(right.scale(side), Math.toRadians((round + lean) * side));
		return new Vec3[] {new Vec3(focus.x, Math.max(focus.y + SCENE_UP, stage.y() + 0.5), focus.z).add(way.scale(out)), focus};
	}

	/** How far pushed in at {@code t}: up to 1 just as a blow lands, eased back after. */
	private static double pushAt(float t) {
		if (kind == null) {
			return 0.0;
		}
		double best = 0.0;
		for (int beat : kind.beats) {
			float d = t - beat;
			double push = d < -PUSH_IN ? 0.0 : d < 0.0F ? 1.0 + d / PUSH_IN : d < PUSH_OUT ? 1.0 - d / PUSH_OUT : 0.0;
			best = Math.max(best, push);
		}
		return best * best * (3.0 - 2.0 * best);
	}

	private static Vec3 rotate(Vec3 v, double radians) {
		double cos = Math.cos(radians), sin = Math.sin(radians);
		return new Vec3(v.x * cos - v.z * sin, v.y, v.x * sin + v.z * cos);
	}

	/** The camera this frame ({@code ExecutionCameraMixin}): {x, y, z, yaw, pitch}, or null to leave the view as it is. */
	public static double @Nullable [] view(Minecraft minecraft, float partialTicks) {
		if (!running || !shotClear || shot == null || minecraft.level == null) {
			return null;
		}
		Entity executor = minecraft.level.getEntity(executorId), target = minecraft.level.getEntity(targetId);
		if (executor == null || target == null && (kind == null || !kind.scene())) {
			return null;
		}
		Finishers.Finish finish = Finishers.of(executor);
		if (finish == null) {
			return null;
		}
		float t = finish.at(minecraft.level.getGameTime(), partialTicks);
		float scale = executor instanceof net.minecraft.world.entity.LivingEntity living ? living.getScale() : 1.0F;
		Vec3[] scene = scene(executor, side, t, partialTicks);
		if (scene == null && target == null) {
			return null;
		}
		Vec3[] view = scene != null ? scene : place(shot, executor.getPosition(partialTicks), target.getPosition(partialTicks), side, t, scale);
		Vec3 dir = view[1].subtract(view[0]);
		dir = dir.lengthSqr() < 1.0E-6 ? new Vec3(0.0, 0.0, 1.0) : dir.normalize();
		double yaw = Math.toDegrees(Math.atan2(-dir.x, dir.z));
		double pitch = Math.toDegrees(-Math.asin(Mth.clamp(dir.y, -1.0, 1.0)));
		return new double[] {view[0].x, view[0].y, view[0].z, yaw, pitch};
	}

	/** The black bars, sliding in and out ({@code ExecutionHudMixin}). */
	public static void drawBars(GuiGraphicsExtractor graphics) {
		float shown = Mth.lerp(Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false), barsO, bars);
		if (shown <= 0.0F) {
			return;
		}
		int width = graphics.guiWidth(), height = graphics.guiHeight();
		int bar = Math.round(height * BAR_SHARE * shown);
		graphics.fill(0, 0, width, bar, 0xFF000000);
		graphics.fill(0, height - bar, width, height, 0xFF000000);
	}
}
