package com.jaymoskitchen.pw.fishing.life;

import com.jaymoskitchen.pw.JaymosPowers;
import com.jaymoskitchen.pw.fishing.Species;
import com.jaymoskitchen.pw.fishing.Tackle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Food thrown into the water (Andy: "i dont see fish swimming to bread i'll throw in the water"). Fish near it come up and nip it
 * away a crumb at a time. Each kind keeps to what it likes on a hook ({@link Species#likes}): bread, seeds and dough bring the
 * carp, bream and chub and most fish of the sea; worms bring nearly everything; raw meat brings pike, catfish and sharks; a small
 * fish brings what hunts it. Only food someone dropped by hand counts, so what a dead player leaves in the water stays theirs.
 * Fish round a spot fed lately come to a hook sooner ({@link #keen}). Adapted from Hands On Fishing by Pocky (MIT,
 * licenses/hands-on-fishing).
 */
public final class FishFood {
	public static final TagKey<Item> PLANT = tag("plant"), WORM = tag("worm"), MEAT = tag("meat"), FISH = tag("fish");
	/** Fish at one piece at once, and in the whole level. */
	static final int CROWD = 6, MOST = 30;
	/** Nips it takes to finish one: a loaf or a cut of meat, a worm, a pinch of seeds. */
	static final int NIPS_BIG = 24, NIPS_WORM = 5, NIPS_SEEDS = 4;
	/** How far round food that was eaten, and for how long (ticks), fish come to a hook this much sooner. */
	static final double FED_REACH = 8.0;
	static final long FED_TICKS = 3600L;
	static final float FED_KEEN = 1.5F;
	private static final int FED_SPOTS = 32;

	private static final Set<ItemEntity> FOOD = Collections.newSetFromMap(new WeakHashMap<>());
	/** Which piece each fish now feeding is at. */
	private static final Map<Mob, ItemEntity> EATING = new WeakHashMap<>();
	/** Nips taken so far from the top one of each stack. */
	private static final Map<ItemEntity, Integer> NIPPED = new WeakHashMap<>();
	private static final List<Fed> FED = new ArrayList<>();

	private record Fed(ResourceKey<Level> level, Vec3 at, long until) {
	}

	private FishFood() {
	}

	private static TagKey<Item> tag(String of) {
		return TagKey.create(Registries.ITEM, JaymosPowers.id("fish_food/" + of));
	}

	/** What kind of food {@code stack} is to a fish, or null. A lure or a magnet is none: nothing to eat. */
	static Tackle.@Nullable Cat cat(ItemStack stack) {
		if (stack.isEmpty()) {
			return null;
		}
		if (stack.is(PLANT)) {
			return Tackle.Cat.PLANT;
		}
		if (stack.is(WORM)) {
			return Tackle.Cat.WORM;
		}
		if (stack.is(FISH)) {
			return Tackle.Cat.LIVE;
		}
		return stack.is(MEAT) ? Tackle.Cat.MEAT : null;
	}

	/** Whether a fish of {@code sp} comes for food of {@code cat}. */
	static boolean eats(Species sp, Tackle.Cat cat) {
		if (sp.walker() || sp.lava() || sp == Species.JELLYFISH) {
			return false;
		}
		int likes = sp.likes(cat);
		return switch (cat) {
			case WORM -> likes > 0;
			// small fish of the sea pick at bread as well, though none is caught on it
			case PLANT -> likes > 0 || sp.water == Species.Water.SEA && !sp.big() && !sp.sharkish() && sp.depth != Species.Depth.BOTTOM;
			case MEAT -> likes >= 2;
			case LIVE -> likes >= 3;
			default -> false;
		};
	}

	static void appeared(ItemEntity item) {
		if (cat(item.getItem()) != null) {
			FOOD.add(item);
		}
	}

	/** Whether any food lies anywhere: mostly none, and no fish looks for it. */
	static boolean any() {
		return !FOOD.isEmpty();
	}

	/** The nearest food in the water within {@code reach} of {@code fish} that it eats and that has room for one more, or null. */
	static @Nullable ItemEntity nearest(Mob fish, double reach) {
		Species sp = FishMind.species(fish);
		if (sp == null || EATING.size() >= MOST) {
			return null;
		}
		ItemEntity best = null;
		double bestDistance = reach * reach;
		for (Iterator<ItemEntity> it = FOOD.iterator(); it.hasNext();) {
			ItemEntity item = it.next();
			Tackle.Cat cat = item.isRemoved() ? null : cat(item.getItem());
			if (cat == null) {
				it.remove();
				continue;
			}
			double distance = item.level() == fish.level() ? item.distanceToSqr(fish) : Double.MAX_VALUE;
			if (distance < bestDistance && item.isInWater() && item.getOwner() != null && eaters(item) < CROWD && eats(sp, cat)) {
				best = item;
				bestDistance = distance;
			}
		}
		return best;
	}

	private static int eaters(ItemEntity item) {
		int n = 0;
		for (ItemEntity at : EATING.values()) {
			if (at == item) {
				n++;
			}
		}
		return n;
	}

	static void join(Mob fish, ItemEntity item) {
		EATING.put(fish, item);
	}

	static void leave(Mob fish) {
		EATING.remove(fish);
	}

	/** One nip at {@code item}: the last of enough of them takes one from the stack. */
	static void nip(ServerLevel level, Mob fish, ItemEntity item) {
		ItemStack stack = item.getItem();
		Tackle.Cat cat = cat(stack);
		int needs = cat == Tackle.Cat.WORM ? NIPS_WORM : cat == Tackle.Cat.PLANT && !stack.has(net.minecraft.core.component.DataComponents.FOOD)
			? NIPS_SEEDS : NIPS_BIG;
		if (NIPPED.merge(item, 1, Integer::sum) < needs) {
			return;
		}
		NIPPED.remove(item);
		if (stack.getCount() <= 1) {
			item.discard();
		} else {
			item.setItem(stack.copyWithCount(stack.getCount() - 1));
		}
		fed(level, item.position());
		FedSpots.fed(level, fish, item.blockPosition());
	}

	/** Nips taken so far from {@code item}'s top one. */
	static int nips(ItemEntity item) {
		return NIPPED.getOrDefault(item, 0);
	}

	/** Why {@code fish} isn't eating {@code item} just now, in words for a test that failed. */
	public static String why(Mob fish, ItemEntity item) {
		return FeedGoal.why(fish, item);
	}

	private static void fed(ServerLevel level, Vec3 at) {
		long now = level.getGameTime();
		FED.removeIf(f -> f.until < now || f.level == level.dimension() && f.at.distanceToSqr(at) < 4.0);
		if (FED.size() >= FED_SPOTS) {
			FED.removeFirst();
		}
		FED.add(new Fed(level.dimension(), at, now + FED_TICKS));
	}

	/** How much keener fish at {@code at} are on a hook for having been fed there lately. */
	public static float keen(ServerLevel level, Vec3 at) {
		long now = level.getGameTime();
		for (Fed f : FED) {
			if (f.until >= now && f.level == level.dimension() && f.at.distanceToSqr(at) <= FED_REACH * FED_REACH) {
				return FED_KEEN;
			}
		}
		return 1.0F;
	}

	static void clear() {
		FOOD.clear();
		EATING.clear();
		NIPPED.clear();
		FED.clear();
	}
}
