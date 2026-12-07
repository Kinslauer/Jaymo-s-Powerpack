package com.jaymoskitchen.corpse;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.ToIntFunction;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * (0.5.36) Andy: "make it slowness IV and obviously the stronger characters can lift with less encumberment". How much a
 * body slows whoever hauls it: dragging scales with how much bigger the body is than the dragger ({@link #dragSlowness}),
 * and each point of brawn takes a level off. Brawn is the Strength effect (its level), being bigger than a person
 * ({@link #SCALE_PER_BRAWN}), and whatever other mods add through {@link #addBrawn} (Jaymo's Kingdoms: Might and Packhorse;
 * Jaymo's Powers: Z Fighters). With {@link #LIFT_BIG_BRAWN} you're strong enough to lift a carcass too big for anyone else's arms.
 */
public final class Hauling {
	/** Slowness amplifiers before brawn: dragging reference (3 = IV), carrying a big carcass (III), carrying anything else (I). */
	public static final int DRAG_SLOWNESS = 3, CARRY_BIG_SLOWNESS = 2, CARRY_SLOWNESS = 0;
	/** Dragged body volume over dragger volume at or below which dragging adds no Slowness. */
	public static final float DRAG_FREE_RATIO = 1.1F;
	/** Each multiple of this over {@link #DRAG_FREE_RATIO} adds one Slowness level before brawn, up to {@link #DRAG_SLOWNESS_MAX}. */
	public static final float DRAG_RATIO_STEP = 1.5F;
	public static final int DRAG_SLOWNESS_MAX = 4;
	/** Floor on standing hitbox volume (cubic blocks) so tiny entities never divide by zero. */
	public static final float MIN_VOLUME = 0.05F;
	/** Brawn that lifts a cow-sized (or horse-sized) carcass into your arms instead of dragging it. */
	public static final int LIFT_BIG_BRAWN = 4;
	/** A point of brawn for each this much bigger than normal size (a giant form at 2x is two). */
	public static final float SCALE_PER_BRAWN = 0.5F;

	private static final List<ToIntFunction<Player>> SOURCES = new CopyOnWriteArrayList<>();

	private Hauling() {
	}

	/** Other mods (by reflection, so they need no Kitchen jar): {@code source} adds its points to every player's brawn. */
	public static void addBrawn(ToIntFunction<Player> source) {
		SOURCES.add(source);
	}

	/** How strong {@code player} is at hauling bodies: 0 for most. */
	public static int brawn(Player player) {
		int brawn = 0;
		@Nullable MobEffectInstance strength = player.getEffect(MobEffects.STRENGTH);
		if (strength != null) {
			brawn += strength.getAmplifier() + 1;
		}
		brawn += Math.max(0, (int) ((player.getScale() - 1.0F) / SCALE_PER_BRAWN));
		for (ToIntFunction<Player> source : SOURCES) {
			try {
				brawn += Math.max(0, source.applyAsInt(player));
			} catch (RuntimeException e) {
				// a broken source counts for nothing
			}
		}
		return brawn;
	}

	/** Whether {@code player} can lift a carcass too big for anyone else's arms. */
	public static boolean canLiftBig(Player player) {
		return brawn(player) >= LIFT_BIG_BRAWN;
	}

	/**
	 * Base Slowness amplifier (before brawn) for {@code player} dragging a body of standing size {@code width} by
	 * {@code height}, or -1 when the body is no bigger than the player ({@link #DRAG_FREE_RATIO}).
	 */
	public static int dragSlowness(Player player, float width, float height) {
		EntityDimensions standing = player.getDimensions(Pose.STANDING);
		float draggerVolume = Math.max(MIN_VOLUME, standing.width() * standing.width() * standing.height());
		float bodyVolume = Math.max(MIN_VOLUME, width * width * height);
		float ratio = bodyVolume / draggerVolume;
		if (ratio <= DRAG_FREE_RATIO) {
			return -1;
		}
		int levels = (int) Math.floor(Math.log(ratio / DRAG_FREE_RATIO) / Math.log(DRAG_RATIO_STEP));
		return Math.min(DRAG_SLOWNESS_MAX, Math.max(0, levels));
	}

	/** Slows {@code player} dragging a body of standing size {@code width} by {@code height}, eased by their brawn. */
	static void encumberDrag(Player player, float width, float height) {
		int base = dragSlowness(player, width, height);
		if (base >= 0) {
			encumber(player, base);
		}
	}

	/** Slows {@code player} under a load of {@code base} (a Slowness amplifier), less by their brawn; for 40 ticks. */
	static void encumber(Player player, int base) {
		int amplifier = base - brawn(player);
		if (amplifier >= 0) {
			player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, amplifier, false, false, true));
		}
	}
}
