package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.pathing.OffRoofs;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Bell time: MCA's meeting hours (its villagers' {@link Activity#MEET}, late afternoon), when they all used to stroll round
 * and round the bell. Andy's pace picks (2026-12-15, w2): "They come to the bell, stand in twos and threes talking, look over
 * the stalls or sit on a bench or step, then walk off with a purpose".
 * <ul>
 * <li>Free grown townsfolk, at bell time, mostly go to the bell ({@link Routines}, a market errand marked as the bell's), once
 * a day each.</li>
 * <li>There, each does one of three things ({@link Mode}): waits for a word, and with the one or two others there waiting
 * stands in a ring and talks ({@link SitDownTalks#standAt}); goes from stall to stall (the traders standing about the bell,
 * else the barrels and chests by it), a look at each and a word, buying one thing at the last; or sits on a bench or a step
 * by the square a while, looking about.</li>
 * <li>Then they take up the next thing at once ({@link Routines#soon}): no standing about after.</li>
 * </ul>
 */
final class BellTime {
	/** The chance a free one at bell time goes to the bell (the rest go about their evening). */
	static final float GO = 0.8F;
	/** What they do there: a word in twos and threes this often, the stalls this often, else a seat. */
	static final float TALK_SHARE = 0.5F, STALLS_SHARE = 0.25F;
	/** Others waiting for a word this near are talked with; a third is waited for this long once there are two (ticks). */
	static final double GATHER = 9.0;
	static final int THIRD_WAIT = 80;
	/** With nobody to talk to after this long (ticks), they look over the stalls instead, or go. */
	static final int WAIT = 400;
	/** Stalls are looked for this near the bell (traders; barrels and chests nearer); the most gone round. */
	static final double STALL_REACH = 14.0;
	static final int GOODS_REACH = 8, STALLS_MOST = 3;
	/** At each stall this long and a bit (ticks); a stall not got to in this long is passed by. */
	static final int LOOK = 80, LOOK_MORE = 60, STALL_TRAVEL = 200;
	/** A bench or step this near the bell; sat on this long and a bit (ticks); not got to in this long, given up. */
	static final double BENCH_REACH = 18.0;
	static final int SIT_MIN = 300, SIT_MORE = 300, SIT_TRAVEL = 300;
	static final float WALK = 0.55F;
	/** Bell-time state left over this long (ticks) is dropped. */
	static final int FORGET = 4000;

	enum Mode {
		TALK, STALLS, SIT
	}

	/** What a step of it came to: still at it; gone into a talk (the talk has them now); done. */
	enum Step {
		GOING, TALKING, DONE
	}

	/** A stall: a trader standing at it, or the goods (a barrel, a chest) where there's none. */
	private record Stall(@Nullable Villager keeper, BlockPos goods) {
		BlockPos pos() {
			return keeper != null && keeper.isAlive() ? keeper.blockPosition() : goods;
		}
	}

	private static final class At {
		Mode mode;
		final BlockPos bell;
		final long since;
		final List<Stall> stalls = new ArrayList<>();
		int stall = -1;
		long stallFrom, until = -1L;
		SitDownTalks.@Nullable Seat seat;
		boolean sat;

		At(Mode mode, BlockPos bell, long since) {
			this.mode = mode;
			this.bell = bell;
			this.since = since;
		}
	}

	private static final Map<UUID, At> AT = new HashMap<>();
	/** The day each last went to the bell ({@link Festivals#day}). */
	private static final Map<UUID, Long> WENT = new HashMap<>();

	private BellTime() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			AT.clear();
			WENT.clear();
		});
	}

	/** Bell time for {@code v}: MCA's meeting hours. */
	static boolean hour(Villager v) {
		return v.getBrain().getActiveNonCoreActivity().filter(a -> a == Activity.MEET).isPresent();
	}

	/** {@code v}, free just now, goes to the bell: it's bell time, they haven't been yet today, and mostly they go. */
	static boolean due(ServerLevel level, Villager v, RandomSource random) {
		if (v.isBaby() || !hour(v)) {
			return false;
		}
		Long went = WENT.get(v.getUUID());
		return (went == null || went != Festivals.day(level)) && random.nextFloat() < GO;
	}

	/** {@code v} sets off for the bell: they've been, today, whatever comes of it. */
	static void going(ServerLevel level, Villager v) {
		WENT.put(v.getUUID(), Festivals.day(level));
		if (WENT.size() > 2048) {
			long day = Festivals.day(level);
			WENT.values().removeIf(d -> d != day);
		}
	}

	/** {@code v} is at the bell ({@code bell}): what they'll do there. */
	static void arrived(ServerLevel level, Faction f, Villager v, BlockPos bell, long now) {
		RandomSource random = level.getRandom();
		AT.values().removeIf(a -> now - a.since > FORGET);
		float r = random.nextFloat();
		Mode mode = r < TALK_SHARE ? Mode.TALK : r < TALK_SHARE + STALLS_SHARE ? Mode.STALLS : Mode.SIT;
		At at = new At(mode, bell, now);
		if (mode == Mode.SIT) {
			at.seat = SitDownTalks.bench(level, f, bell, BENCH_REACH);
			if (at.seat == null) {
				at.mode = Mode.TALK;
			}
		}
		if (at.mode == Mode.STALLS) {
			stalls(level, v, at);
			if (at.stalls.isEmpty()) {
				at.mode = Mode.TALK;
			}
		}
		AT.put(v.getUUID(), at);
	}

	/** {@code v} leaves the bell, however it ended: up off a seat, and forgotten. */
	static void left(Villager v) {
		At at = AT.remove(v.getUUID());
		if (at != null && at.sat) {
			GroundSeats.standUp(v);
		}
	}

	/** {@code v} is at the bell waiting for a word. */
	private static boolean waiting(Villager v) {
		At at = AT.get(v.getUUID());
		return at != null && at.mode == Mode.TALK && Routines.kindOf(v) == Routines.Kind.MARKET;
	}

	/**
	 * One think of {@code v} at the bell. {@code bought}: what they bought at the last stall (carried home after,
	 * {@link Routines}).
	 */
	static Step step(ServerLevel level, Faction f, Villager v, long now, Consumer<ItemStack> bought) {
		At at = AT.get(v.getUUID());
		if (at == null) {
			return Step.DONE;
		}
		return switch (at.mode) {
			case TALK -> talk(level, f, v, at, now);
			case STALLS -> stalls(level, f, v, at, now, bought);
			case SIT -> sit(level, v, at, now);
		};
	}

	// ---- a word in twos and threes -------------------------------------------------------------------------------------

	private static Step talk(ServerLevel level, Faction f, Villager v, At at, long now) {
		stand(v);
		long t = Royals.timeOfDay(level);
		List<Villager> others = new ArrayList<>();
		for (Villager o : level.getEntitiesOfClass(Villager.class, v.getBoundingBox().inflate(GATHER), o -> o != v && o.isAlive() && !o.isBaby())) {
			// (others waiting for a word; or anyone else stood about the bell with nothing to do)
			boolean idle = !Routines.busy(o) && Routines.free(o, t) && !SitDownTalks.busy(o) && !Neighbours.meeting(o) && !o.isSleeping();
			if ((waiting(o) || idle) && Neighbours.regard(v, o) >= 0) {
				others.add(o);
			}
		}
		if (!others.isEmpty()) {
			others.sort(java.util.Comparator.comparingDouble(o -> o.distanceToSqr(v)));
			List<Villager> group = new ArrayList<>(List.of(v));
			for (Villager o : others) {
				if (group.size() >= 3) {
					break;
				}
				if (group.stream().allMatch(g -> Neighbours.regard(g, o) >= 0)) {
					group.add(o);
				}
			}
			// (two of them: a moment more for a third, now and then, so it's threes as well as twos)
			boolean holdOn = group.size() == 2 && now - at.since < THIRD_WAIT && level.getRandom().nextBoolean();
			if (group.size() >= 2 && !holdOn && SitDownTalks.standAt(level, f, group)) {
				for (Villager g : group) {
					AT.remove(g.getUUID());
					if (g != v) {
						Routines.release(level, g);
					}
				}
				return Step.TALKING;
			}
		}
		if (now - at.since > WAIT) {
			// (nobody to talk to: a look over the stalls instead, if there are any; else off about their day)
			stalls(level, v, at);
			if (at.stalls.isEmpty()) {
				return Step.DONE;
			}
			at.mode = Mode.STALLS;
		}
		return Step.GOING;
	}

	/** Stood where they are at the bell, looking about at whoever's there (else the bell). */
	private static void stand(Villager v) {
		v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		v.getNavigation().stop();
		if (v.getRandom().nextInt(4) == 0) {
			List<Villager> near = v.level().getEntitiesOfClass(Villager.class, v.getBoundingBox().inflate(6.0), o -> o != v && o.isAlive());
			if (!near.isEmpty()) {
				Villager o = near.get(v.getRandom().nextInt(near.size()));
				v.getLookControl().setLookAt(o, 30.0F, 30.0F);
			}
		}
	}

	// ---- the stalls ----------------------------------------------------------------------------------------------------

	/** The stalls about {@code at}'s bell: the traders standing near it, else the barrels and chests by it; a few of them. */
	private static void stalls(ServerLevel level, Villager v, At at) {
		at.stalls.clear();
		at.stall = -1;
		List<Stall> found = new ArrayList<>();
		for (Villager o : level.getEntitiesOfClass(Villager.class, new net.minecraft.world.phys.AABB(at.bell).inflate(STALL_REACH),
			o -> o != v && o.isAlive() && !o.isBaby() && !o.getVillagerData().profession().is(VillagerProfession.NONE)
				&& !o.getVillagerData().profession().is(VillagerProfession.NITWIT))) {
			found.add(new Stall(o, o.blockPosition()));
		}
		if (found.isEmpty()) {
			BlockPos min = at.bell.offset(-GOODS_REACH, -2, -GOODS_REACH), max = at.bell.offset(GOODS_REACH, 2, GOODS_REACH);
			if (Loaded.made(level, min, max)) {
				for (BlockPos p : BlockPos.betweenClosed(min, max)) {
					if (level.getBlockEntity(p) instanceof BaseContainerBlockEntity) {
						found.add(new Stall(null, p.immutable()));
					}
				}
			}
		}
		Collections.shuffle(found, new java.util.Random(level.getRandom().nextLong()));
		for (int i = 0; i < Math.min(STALLS_MOST, found.size()); i++) {
			at.stalls.add(found.get(i));
		}
	}

	private static Step stalls(ServerLevel level, Faction f, Villager v, At at, long now, Consumer<ItemStack> bought) {
		RandomSource random = level.getRandom();
		if (at.stall < 0 || at.until >= 0 && now >= at.until || at.until < 0 && now - at.stallFrom > STALL_TRAVEL) {
			// (on to the next stall; after the last, done)
			at.stall++;
			at.until = -1L;
			at.stallFrom = now;
			if (at.stall >= at.stalls.size()) {
				return Step.DONE;
			}
		}
		Stall s = at.stalls.get(at.stall);
		BlockPos goods = s.pos();
		if (at.until < 0) {
			Vec3 front = Vec3.atBottomCenterOf(goods).add(v.position().subtract(Vec3.atBottomCenterOf(goods)).multiply(1, 0, 1).normalize().scale(1.6));
			if (v.position().distanceToSqr(front) > 1.6 * 1.6) {
				BehaviorUtils.setWalkAndLookTargetMemories(v, BlockPos.containing(front), WALK, 0);
				return Step.GOING;
			}
			// (there: a good look, a word with the stallholder, and at the last, something bought)
			at.until = now + LOOK + random.nextInt(LOOK_MORE);
			v.getNavigation().stop();
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.VILLAGER_AMBIENT, SoundSource.NEUTRAL, 0.5F, 1.0F);
			if (s.keeper() != null && s.keeper().isAlive()) {
				s.keeper().getLookControl().setLookAt(v, 30.0F, 30.0F);
			}
			if (at.stall == at.stalls.size() - 1 && !Steadings.is(f)) {
				ItemStack got = ErrandWork.buy(level, f, v, random);
				if (!got.isEmpty()) {
					bought.accept(got);
				}
			}
		}
		v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		if (s.keeper() != null && s.keeper().isAlive()) {
			v.getLookControl().setLookAt(s.keeper(), 30.0F, 30.0F);
		} else {
			v.getLookControl().setLookAt(Vec3.atCenterOf(goods));
		}
		if (random.nextInt(6) == 0) {
			// (turning the goods over)
			v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		}
		return Step.GOING;
	}

	// ---- a seat --------------------------------------------------------------------------------------------------------

	private static Step sit(ServerLevel level, Villager v, At at, long now) {
		SitDownTalks.Seat seat = at.seat;
		if (seat == null) {
			return Step.DONE;
		}
		if (!at.sat) {
			if (now - at.since > SIT_TRAVEL) {
				return Step.DONE;
			}
			if (v.position().distanceToSqr(Vec3.atBottomCenterOf(seat.pos())) > 1.9 * 1.9) {
				BehaviorUtils.setWalkAndLookTargetMemories(v, seat.pos(), WALK, 0);
				return Step.GOING;
			}
			if (OffRoofs.onRoof(level, seat.pos()) || !GroundSeats.sitOn(v, seat.pos(), seat.height(), seat.yaw())) {
				return Step.DONE;
			}
			at.sat = true;
			at.until = now + SIT_MIN + level.getRandom().nextInt(SIT_MORE);
		}
		if (!GroundSeats.sitting(v) || now >= at.until) {
			GroundSeats.standUp(v);
			at.sat = false;
			return Step.DONE;
		}
		if (v.getRandom().nextInt(3) == 0) {
			// (looking about the square: whoever's passing, else the bell)
			List<Villager> near = level.getEntitiesOfClass(Villager.class, v.getBoundingBox().inflate(10.0), o -> o != v && o.isAlive());
			if (!near.isEmpty()) {
				v.getLookControl().setLookAt(near.get(v.getRandom().nextInt(near.size())), 30.0F, 30.0F);
			} else {
				v.getLookControl().setLookAt(Vec3.atCenterOf(at.bell));
			}
		}
		return Step.GOING;
	}
}
