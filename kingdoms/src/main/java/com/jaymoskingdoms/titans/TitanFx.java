package com.jaymoskingdoms.titans;

import com.jaymoskingdoms.bosses.StagedBoss;
import com.mojang.math.Transformation;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The titans' rock and ice: block displays (not real blocks, so nothing is built or broken) that rise out of the ground as a
 * spike and sink back, or fall from the sky onto a mark, and a titan's own later steps ({@link #later}) that wait a few
 * ticks and are dropped if the titan dies first. Ported from Celestial Ascent's {@code Fx.spike}, {@code Fx.fall} and
 * {@code Scheduler} by lonitys (GNU GPL v3; see {@code licenses/celestialascent/NOTICE}). Each display is tagged and held
 * here; one found on loading that isn't (left by a stop mid-move) is taken away.
 */
public final class TitanFx {
	static final String TAG = "jaymoskingdoms_titan_fx";

	/** One display's course: its steps at set game times. */
	private static final class Shown {
		final ServerLevel level;
		final Display.BlockDisplay display;
		final long grow, shrink, gone;
		final Transformation grown, shrunk;

		Shown(ServerLevel level, Display.BlockDisplay display, long grow, long shrink, long gone, Transformation grown, Transformation shrunk) {
			this.level = level;
			this.display = display;
			this.grow = grow;
			this.shrink = shrink;
			this.gone = gone;
			this.grown = grown;
			this.shrunk = shrunk;
		}
	}

	private record Later(StagedBoss boss, long at, Runnable run) {
	}

	private static final List<Shown> SHOWN = new ArrayList<>();
	private static final List<Later> LATER = new ArrayList<>();
	/** The step and its tick for each grow, shrink and grow duration. */
	private static final int SHRINK_TICKS = 6;

	private TitanFx() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(TitanFx::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (Shown s : SHOWN) {
				s.display.discard();
			}
			SHOWN.clear();
			LATER.clear();
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(TAG) && SHOWN.stream().noneMatch(s -> s.display == entity)) {
				entity.discard();
			}
		});
	}

	/** Runs {@code run} {@code delay} ticks from now, unless {@code boss} is dead or gone by then. */
	public static void later(StagedBoss boss, int delay, Runnable run) {
		if (boss.level() instanceof ServerLevel level) {
			LATER.add(new Later(boss, level.getGameTime() + delay, run));
		}
	}

	private static Display.BlockDisplay display(ServerLevel level, BlockState state, Vec3 at, float viewRange, boolean glow) {
		Display.BlockDisplay d = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, level);
		d.setBlockState(state);
		d.setPos(at.x, at.y, at.z);
		d.setViewRange(viewRange);
		if (glow) {
			d.setBrightnessOverride(new Brightness(15, 15));
		}
		d.addTag(TAG);
		return d;
	}

	/** A block centred on its base, {@code width} across and {@code height} tall, turned by {@code rot}. */
	private static Transformation column(float width, float height, Quaternionf rot) {
		Vector3f t = new Vector3f(-width / 2.0F, 0, -width / 2.0F).rotate(rot);
		return new Transformation(t, rot, new Vector3f(width, height, width), new Quaternionf());
	}

	/**
	 * A spike of {@code state} out of the ground at {@code base}: {@code width} across, rising to {@code height} over
	 * {@code riseTicks}, leaning up to {@code tiltDeg} either way, sinking back and gone after {@code lifeTicks}.
	 */
	public static void spike(ServerLevel level, Vec3 base, BlockState state, float width, float height, float tiltDeg, int riseTicks,
		int lifeTicks, boolean glow) {
		var random = level.getRandom();
		Quaternionf tilt = new Quaternionf().rotateXYZ((float)Math.toRadians(tiltDeg * (random.nextFloat() - 0.5F)),
			(float)Math.toRadians(random.nextFloat() * 360.0F), (float)Math.toRadians(tiltDeg * (random.nextFloat() - 0.5F)));
		Display.BlockDisplay d = display(level, state, base, 2.0F, glow);
		d.setTransformation(column(width, 0.01F, tilt));
		long now = level.getGameTime();
		SHOWN.add(new Shown(level, d, riseTicks <= 0 ? -1 : now + 2, now + Math.max(riseTicks + 3, lifeTicks - SHRINK_TICKS), now + lifeTicks,
			column(width, height, tilt), column(width * 0.6F, 0.01F, tilt)));
		if (riseTicks <= 0) {
			d.setTransformation(column(width, height, tilt));
		}
		level.addFreshEntity(d);
		if (riseTicks > 0) {
			d.setTransformationInterpolationDuration(riseTicks);
		}
	}

	/** A block of {@code state}, {@code size} across, falling from {@code height} above {@code impact} over {@code ticks}. */
	public static void fall(ServerLevel level, Vec3 impact, BlockState state, float size, float height, int ticks) {
		Quaternionf spin = new Quaternionf().rotateXYZ(0.4F, level.getRandom().nextFloat() * 6.0F, 0.3F);
		Display.BlockDisplay d = display(level, state, impact, 3.0F, true);
		d.setTransformation(new Transformation(new Vector3f(-size / 2.0F, height, -size / 2.0F), spin, new Vector3f(size, size, size), new Quaternionf()));
		Transformation landed = new Transformation(new Vector3f(-size / 2.0F, 0, -size / 2.0F), spin, new Vector3f(size, size, size), new Quaternionf());
		long now = level.getGameTime();
		SHOWN.add(new Shown(level, d, now + 2, Long.MAX_VALUE, now + ticks + 1, landed, landed));
		d.setTransformationInterpolationDuration(Math.max(1, ticks - 2));
		level.addFreshEntity(d);
	}

	private static void tick(MinecraftServer server) {
		for (Iterator<Shown> it = SHOWN.iterator(); it.hasNext();) {
			Shown s = it.next();
			long now = s.level.getGameTime();
			if (now >= s.gone || s.display.isRemoved()) {
				s.display.discard();
				it.remove();
				continue;
			}
			if (now == s.grow) {
				s.display.setTransformationInterpolationDelay(0);
				s.display.setTransformation(s.grown);
			} else if (now == s.shrink) {
				s.display.setTransformationInterpolationDelay(0);
				s.display.setTransformationInterpolationDuration(SHRINK_TICKS);
				s.display.setTransformation(s.shrunk);
			}
		}
		if (LATER.isEmpty()) {
			return;
		}
		List<Later> due = new ArrayList<>();
		for (Iterator<Later> it = LATER.iterator(); it.hasNext();) {
			Later l = it.next();
			if (l.boss().isRemoved() || !l.boss().isAlive()) {
				it.remove();
			} else if (l.boss().level().getGameTime() >= l.at()) {
				it.remove();
				due.add(l);
			}
		}
		// (run after the sweep: a step may ask for another)
		for (Later l : due) {
			l.run().run();
		}
	}
}
