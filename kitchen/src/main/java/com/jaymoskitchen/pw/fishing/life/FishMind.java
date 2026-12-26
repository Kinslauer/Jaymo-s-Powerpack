package com.jaymoskitchen.pw.fishing.life;

import com.jaymoskitchen.pw.JaymosPowers;
import com.jaymoskitchen.pw.fishing.FishBites;
import com.jaymoskitchen.pw.fishing.FishingReal;
import com.jaymoskitchen.pw.fishing.Species;
import java.util.Collections;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.fish.AbstractFish;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What one fish keeps in mind on the server: a fright it is fleeing, and when it may next gulp, grub or leap. Kept beside the
 * entity and never saved, so any mod's fish can have one; a fish loaded again simply starts afresh. Also its slant in the water
 * ({@link #tilt}). Adapted from Hands On Fishing by Pocky (MIT, licenses/hands-on-fishing).
 */
public final class FishMind {
	/** Fish to the game that keep their own ways (koi are fed their own way; rays, jellyfish, tadpoles and salamanders are no fish). */
	public static final TagKey<EntityType<?>> OWN_WAYS = TagKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("fish_with_own_ways"));
	/** How far a fish tilts at most, and how fast it changes its slant, degrees a tick. */
	private static final float TILT_MOST = 55.0F, TILT_RATE = 6.0F;

	private static final Map<Mob, FishMind> MINDS = new WeakHashMap<>();
	/** Fish held at a slant now, or easing back level. */
	private static final Set<Mob> TILTED = Collections.newSetFromMap(new WeakHashMap<>());

	/** A fright: until when it flees, from where, its own turn off straight away (so a school bursts apart), and when the last began. */
	long startledUntil;
	Vec3 startledFrom = Vec3.ZERO;
	float startleTurn;
	long lastStartle = Long.MIN_VALUE / 2;

	long nextGulp, nextGrub, nextLeap;

	/** The slant it wants and the one it has, degrees as the game's pitch: down is plus. */
	private float tiltWanted, tilt;

	private FishMind() {
	}

	static FishMind of(Mob fish) {
		return MINDS.computeIfAbsent(fish, any -> new FishMind());
	}

	static void forget(Mob fish) {
		MINDS.remove(fish);
		TILTED.remove(fish);
	}

	static void clear() {
		MINDS.clear();
		TILTED.clear();
	}

	/** Whether {@code entity} is a fish that lives as these do: vanilla's, ours or any mod's, but one that keeps its own ways. */
	public static boolean lives(Entity entity) {
		return entity instanceof AbstractFish && !entity.getType().builtInRegistryHolder().is(OWN_WAYS);
	}

	/** What it is fished as, or null. */
	static @Nullable Species species(Mob fish) {
		return Species.of(FishBites.kindOf(fish));
	}

	/** Free to live: alive, its own mind on, chasing nothing, not on a line nor on its way to a hook. */
	static boolean free(Mob fish) {
		return fish.isAlive() && !fish.isNoAi() && fish.getTarget() == null && !fish.isPassenger() && !FishingReal.onLine(fish)
			&& !FishBites.taken(fish);
	}

	boolean startled(long now) {
		return startledUntil > now;
	}

	/** Tilts the fish nose down by {@code degrees} (up when minus), eased in; 0 levels it again. */
	static void tilt(Mob fish, float degrees) {
		of(fish).tiltWanted = Mth.clamp(degrees, -TILT_MOST, TILT_MOST);
		TILTED.add(fish);
	}

	/** Once every fish has moved: its slant is put back as its pitch, since its own look control levels it at every move. */
	static void applyTilts() {
		for (Iterator<Mob> it = TILTED.iterator(); it.hasNext();) {
			Mob fish = it.next();
			FishMind mind = MINDS.get(fish);
			if (mind == null || fish.isRemoved()) {
				it.remove();
				continue;
			}
			mind.tilt += Mth.clamp(mind.tiltWanted - mind.tilt, -TILT_RATE, TILT_RATE);
			fish.setXRot(mind.tilt);
			if (mind.tiltWanted == 0.0F && Math.abs(mind.tilt) < 0.01F) {
				mind.tilt = 0.0F;
				fish.setXRot(0.0F);
				it.remove();
			}
		}
	}
}
