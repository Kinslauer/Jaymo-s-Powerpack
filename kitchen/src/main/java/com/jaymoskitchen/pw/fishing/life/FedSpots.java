package com.jaymoskitchen.pw.fishing.life;

import com.jaymoskitchen.pw.JaymosPowers;
import com.jaymoskitchen.pw.core.Solar;
import com.jaymoskitchen.pw.fishing.WildFish;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.fish.AbstractFish;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Fish learn where they're fed (Andy's pick, 2026-12-26: "Feed the same spot for several days and those fish stay, grow and stop
 * fearing you"). Living things' three rules:
 * <ul>
 * <li><b>Sympathy</b>: a spot fed on {@link #LEARNT} different days is one the fish know. Whoever eats there then belongs to it
 * ({@link #HOME}): it keeps within {@link HomeGoal#RANGE} blocks, no longer minds a splash or running feet, and comes to anyone at the
 * water with its food in hand ({@link HomeGoal}).</li>
 * <li><b>Feedback loops</b>: each day it's fed it grows a little ({@link #GROW}), up to {@link #GROWN} times its size.</li>
 * <li><b>Stewardship</b>: one spot keeps {@link #KEEPS} fish at most, and its fish are there to be caught like any other: fish them
 * out and the spot is empty until others learn it. A spot left unfed for {@link #FORGET} days is forgotten; its fish stay.</li>
 * </ul>
 */
public final class FedSpots {
	/** Days of feeding before a spot is known, days unfed before it's forgotten, and how far across a spot is (blocks). */
	static final int LEARNT = 3, FORGET = 8;
	static final double ACROSS = 8.0;
	/** The most fish one spot keeps, and how far round it they're counted (blocks). */
	static final int KEEPS = 12;
	static final double COUNT = 20.0;
	/** What a day's feeding adds to its size, and the most it grows to by it. */
	static final float GROW = 0.03F, GROWN = 1.6F;
	private static final int SPOTS_MOST = 64;

	/** A place fish have been fed: on how many days, and the last of them. */
	record Spot(BlockPos pos, int days, long last) {
		static final Codec<Spot> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("pos").forGetter(Spot::pos),
			Codec.INT.fieldOf("days").forGetter(Spot::days),
			Codec.LONG.fieldOf("last").forGetter(Spot::last)).apply(i, Spot::new));
	}

	/** The spot a fish belongs to, how much it has grown there (times its own size), and the day it last ate. */
	public record Home(BlockPos pos, float grown, long day) {
		static final Codec<Home> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("pos").forGetter(Home::pos),
			Codec.FLOAT.fieldOf("grown").forGetter(Home::grown),
			Codec.LONG.fieldOf("day").forGetter(Home::day)).apply(i, Home::new));
	}

	/** Every fed spot, kept on its level. */
	static final AttachmentType<List<Spot>> SPOTS = AttachmentRegistry.create(JaymosPowers.id("fish_fed_spots"),
		b -> b.persistent(Spot.CODEC.listOf()));
	/** A fish that belongs to a fed spot. */
	public static final AttachmentType<Home> HOME = AttachmentRegistry.create(JaymosPowers.id("fish_fed_home"), b -> b.persistent(Home.CODEC));

	private FedSpots() {
	}

	/** Whether {@code fish} belongs to a fed spot, and so fears no one there. */
	public static boolean tame(Mob fish) {
		return fish.hasAttached(HOME);
	}

	/** {@code fish} finished a piece of food at {@code at}: the spot is fed today, and a fish at a spot they know belongs to it. */
	static void fed(ServerLevel level, Mob fish, BlockPos at) {
		long today = level.getOverworldClockTime() / Solar.HOME_DAY;
		Spot spot = remember(level, at, today);
		Home home = fish.getAttached(HOME);
		if (home == null) {
			if (spot.days < LEARNT || !(fish instanceof AbstractFish kept) || !FishMind.lives(fish) || kept(level, spot.pos) >= KEEPS) {
				return;
			}
			settle(kept);
			fish.setAttached(HOME, new Home(spot.pos, 1.0F, today));
			level.sendParticles(ParticleTypes.HAPPY_VILLAGER, fish.getX(), fish.getY() + 0.5, fish.getZ(), 3, 0.2, 0.1, 0.2, 0.0);
		} else if (home.day != today) {
			float grown = Math.min(GROWN, home.grown + GROW);
			grow(fish, grown / home.grown);
			fish.setAttached(HOME, new Home(home.pos, grown, today));
		}
	}

	private static Spot remember(ServerLevel level, BlockPos at, long today) {
		List<Spot> spots = new ArrayList<>(level.getAttachedOrElse(SPOTS, List.of()));
		// (a clock set back forgets nothing)
		spots.removeIf(s -> today - s.last > FORGET);
		Spot found = null;
		for (Spot s : spots) {
			if (s.pos.closerThan(at, ACROSS)) {
				found = s;
				break;
			}
		}
		if (found != null && found.last == today) {
			return found;
		}
		spots.remove(found);
		Spot now = found == null ? new Spot(at.immutable(), 1, today) : new Spot(found.pos, found.days + 1, today);
		if (spots.size() >= SPOTS_MOST) {
			spots.removeFirst();
		}
		spots.add(now);
		level.setAttached(SPOTS, List.copyOf(spots));
		return now;
	}

	/** How many fish belong to the spot at {@code pos}. */
	private static int kept(ServerLevel level, BlockPos pos) {
		return level.getEntitiesOfClass(AbstractFish.class, new AABB(pos).inflate(COUNT), f -> {
			Home h = f.getAttached(HOME);
			return h != null && h.pos.closerThan(pos, ACROSS);
		}).size();
	}

	/** It stays for good: one of ours as a fish put back does, any other as one let out of a bucket does. */
	private static void settle(AbstractFish fish) {
		if (fish instanceof WildFish wild) {
			wild.markReleased();
		} else {
			fish.setPersistenceRequired();
			fish.setFromBucket(true);
		}
	}

	private static void grow(Mob fish, float times) {
		if (fish instanceof WildFish wild) {
			// its weight, which its size is drawn from (so the cube)
			wild.setWeight(Math.min(wild.species().kgMax * 1.2F, wild.weight() * times * times * times));
			return;
		}
		@Nullable AttributeInstance scale = fish.getAttribute(Attributes.SCALE);
		if (scale != null) {
			scale.setBaseValue(scale.getBaseValue() * times);
		}
	}
}
