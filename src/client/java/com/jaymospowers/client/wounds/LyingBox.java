package com.jaymospowers.client.wounds;

import com.jaymospowers.client.wounds.DownedPose.Down;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.function.Function;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * The room a downed body takes up as {@link DownedPose} lays it on the ground, for Kitchen's interact key to outline
 * (Andy, 2026-12-14: "it should also not be so tall when an anemy is downed"). A downed mob keeps its standing hitbox, so
 * an outline of that box stood a body's height above one lying in the grass. Every way {@link DownedPose} and
 * {@link DownedBodies} lay a body keeps it about the spot it stood on, so the box is centred there: long along the way it
 * faces (on its front or back), or across it (curled or on its side), and as high as it's thick; one sat or sprawled
 * keeps its footprint and sinks. Read through Fabric Loader's object share ({@link #SHARE}), so Kitchen needs nothing of
 * Powers.
 */
public final class LyingBox {
	/** Kitchen's key for it ({@code InteractKey.LYING}): a {@code Function<Entity, double[]>} of {along, across, height}, or null. */
	static final String SHARE = "jaymospowers:lying_box";
	/** How long (game ticks) a pose drawn for a body counts: past that it's off screen, or got up. */
	static final long FRESH_TICKS = 2L;

	/** The last downed pose drawn for each body (by id), and the game tick it was drawn on. */
	private record Drawn(Down pose, long tick) {
	}

	private static final Map<Integer, Drawn> DRAWN = new HashMap<>();

	private LyingBox() {
	}

	public static void register() {
		Function<Entity, double[]> box = LyingBox::of;
		FabricLoader.getInstance().getObjectShare().put(SHARE, box);
	}

	/** A downed body was just drawn so ({@link DownedPose#extract}, on the render thread). */
	static void drawn(LivingEntity entity, @Nullable Down pose) {
		if (pose == null) {
			return;
		}
		long now = entity.level().getGameTime();
		if (DRAWN.size() > 128) {
			for (Iterator<Drawn> it = DRAWN.values().iterator(); it.hasNext();) {
				if (now - it.next().tick > FRESH_TICKS) {
					it.remove();
				}
			}
		}
		DRAWN.put(entity.getId(), new Drawn(pose, now));
	}

	/** The pose {@code entity} was drawn lying in this tick or the last, or null. */
	static @Nullable Down last(LivingEntity entity) {
		Drawn drawn = DRAWN.get(entity.getId());
		return drawn == null || entity.level().getGameTime() - drawn.tick > FRESH_TICKS ? null : drawn.pose;
	}

	/** {along the way it faces, across it, height} in blocks, centred on where it stands; null if it isn't drawn lying down. */
	static double @Nullable [] of(Entity entity) {
		Drawn drawn = DRAWN.get(entity.getId());
		if (drawn == null || !(entity instanceof LivingEntity) || entity.level().getGameTime() - drawn.tick > FRESH_TICKS) {
			return null;
		}
		Down pose = drawn.pose;
		float a = Mth.clamp(pose.amount(), 0.0F, 1.0F);
		double h = entity.getBbHeight(), w = entity.getBbWidth();
		return switch (pose.style()) {
			// on its front or back: as long as it was tall, along the way it faces
			case CRAWL, FACE_DOWN, BACK, SHUFFLE, FACE -> new double[] {Mth.lerp(a, w, h), w, Mth.lerp(a, h, w)};
			// curled on its side: drawn up, so shorter
			case CURL -> new double[] {w, Mth.lerp(a, w, h * 0.8), Mth.lerp(a, h, w)};
			// an animal (or a toppled lump) on its side: its height laid across the way it faces
			case SIDE, FALLEN, FLOP, TOPPLE -> new double[] {w, Mth.lerp(a, w, h), Mth.lerp(a, h, w)};
			// sat down, against a wall or where it stood
			case SLUMP, WALL -> new double[] {w, w, h * (1.0 - DownedPose.SLUMP_SINK * a)};
			case SPRAWL -> new double[] {w, w, h * (1.0 - DownedBodies.sink(entity.getType()) * a)};
			case SPLAYED -> new double[] {w, w, h * (1.0 - DownedBodies.BUG_SINK * a)};
			case SPREAD -> new double[] {w, w, h * (1.0 - DownedBodies.BIRD_SINK * a)};
			case MELT -> new double[] {w * (1.0 + DownedBodies.MELT_SPREAD * a), w * (1.0 + DownedBodies.MELT_SPREAD * a),
				h * (1.0 - DownedBodies.MELT_SAG * a)};
			case SHUDDER -> new double[] {w, w, h * (1.0 - DownedBodies.SQUAT * a)};
			case FLIPPED, BELLY_UP -> new double[] {w, w, h};
		};
	}
}
