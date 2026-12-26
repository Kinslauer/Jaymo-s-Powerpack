package com.jaymospowers.power.zfighter.wroth;

import com.jaymospowers.power.zfighter.ZFighterPatrol;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The war between the sides of the {@link Wroth} (Andy's picks, 2026-12-26: small bands raid the nearest hold of another side for
 * its blood and food, the monsters come at night, whoever wins carries off what they can, and a hold that loses its ruler can
 * change sides). Every so often one hold sends a band at another: the hungry ones first, and those with a deep well are gone for
 * most. Where one of us is near it's fought out in front of them; anywhere else it's settled in numbers.
 */
final class WrothRaids {
	// ---- tuning ----
	/** There's a raid somewhere every so many ticks, and this share of them come where one of us is, if anybody's near enough to come. */
	private static final int EVERY = 7000;
	private static final float HERE = 0.5F;
	/** How far a band will go (blocks), and how much nearer a hold with a well seems. */
	private static final double REACH = 1100.0, WELL = 400.0;
	/** The size of a band, and how many a hold has to have to send one. */
	private static final int LEAST = 4, MOST = 8, SENDS = 6;
	/** The share of a hold's stores that's carried off, and what one of a band can carry of each (days for one). */
	private static final float SHARE = 0.4F, CARRIES = 5.0F;
	/** A hold whose ruler's been killed by a band goes over to them this often. */
	private static final float TURNS = 0.5F;
	/** Neither side ever has fewer than this share of the holds by it: there's always somebody left to fight. */
	private static final float FEWEST = 0.35F;
	/** How far off a band's first seen, how near they have to get to the stores, how far they see (blocks), and how long they'll be at it (ticks). */
	private static final double FROM = 52.0, AT_IT = 5.0, SEES = 11.0;
	private static final int LASTS = 2600, LOOTS = 80, GONE_AFTER = 900;
	private static final float LEAST_BLOW = 4.0F, MOST_BLOW = 6.5F;

	private enum Phase {
		COMING, TAKING, LEAVING
	}

	private static final class Raid {
		final @Nullable BlockPos from;
		final BlockPos target, start;
		final WrothSides.Side side;
		final List<WrothHolds.Member> members = new ArrayList<>();
		final List<PathfinderMob> band = new ArrayList<>();
		final int till, sent;
		Phase phase = Phase.COMING;
		int since;

		Raid(@Nullable BlockPos from, BlockPos target, BlockPos start, WrothSides.Side side, int sent, int till) {
			this.from = from;
			this.target = target;
			this.start = start;
			this.side = side;
			this.sent = sent;
			this.till = till;
		}
	}

	private static final List<Raid> RAIDS = new ArrayList<>();
	private static long next;

	private WrothRaids() {
	}

	static void clear() {
		RAIDS.clear();
		next = 0L;
	}

	/** Whether {@code e} is out with a band just now. */
	static boolean out(Entity e) {
		return RAIDS.stream().anyMatch(r -> r.band.contains(e));
	}

	/** How many of a band are about just now. */
	static int about() {
		return RAIDS.stream().filter(r -> r.side != WrothSides.Side.MONSTER).mapToInt(r -> r.band.size()).sum();
	}

	// ---------------------------------------------------------------- when

	/** Every five ticks. */
	static void tick(ServerLevel level, int now, long time) {
		if (next == 0L || next - time > EVERY * 2L) {
			next = time + EVERY / 2 + level.getRandom().nextInt(EVERY);
		} else if (time >= next) {
			next = time + EVERY / 2 + level.getRandom().nextInt(EVERY);
			ServerPlayer player = level.players().stream().filter(p -> !p.isSpectator()).findFirst().orElse(null);
			WrothHolds.Hold near = player == null || level.getRandom().nextFloat() > HERE ? null : WrothHolds.near(level, player.blockPosition(), WrothBuilds.NEAR * 0.7);
			if (near == null || !comes(level, near, level.isDarkOutside() && level.getRandom().nextBoolean())) {
				far(level);
			}
		}
		for (Raid raid : List.copyOf(RAIDS)) {
			raid(level, raid, now);
		}
	}

	/** The hold that would raid {@code target}: the nearest of another side with enough people, the hungrier the likelier. Null if there's none. */
	private static WrothHolds.@Nullable Hold raider(ServerLevel level, WrothHolds.Hold target) {
		WrothHolds.Hold best = null;
		double least = REACH;
		for (WrothHolds.Hold hold : WrothHolds.all(level)) {
			if (hold.life().side() == target.life().side() || hold.people() < SENDS || hold.at().equals(target.at())) {
				continue;
			}
			double far = apart(hold.at(), target.at()) * (WrothLife.days(hold.life(), hold.people()) < 2.0F ? 0.6 : 1.0);
			if (far < least) {
				least = far;
				best = hold;
			}
		}
		return best;
	}

	private static double apart(BlockPos a, BlockPos b) {
		return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ());
	}

	// ---------------------------------------------------------------- in numbers

	/** One raid between two holds nobody's near. */
	static void far(ServerLevel level) {
		RandomSource random = level.getRandom();
		List<WrothHolds.Hold> able = WrothHolds.all(level).stream().filter(h -> h.people() >= SENDS).toList();
		if (able.isEmpty()) {
			return;
		}
		// (whoever's worse off of two picked blind)
		WrothHolds.Hold a = able.get(random.nextInt(able.size())), b = able.get(random.nextInt(able.size()));
		WrothHolds.Hold from = WrothLife.days(a.life(), a.people()) <= WrothLife.days(b.life(), b.people()) ? a : b, target = null;
		double least = REACH;
		for (WrothHolds.Hold hold : WrothHolds.all(level)) {
			double far = apart(hold.at(), from.at()) - (hold.life().has(WrothLife.Way.WELL) ? WELL : 0.0);
			if (hold.life().side() != from.life().side() && hold.people() > 0 && far < least && WrothHolds.nearest(level, hold.at()) > WrothBuilds.NEAR) {
				least = far;
				target = hold;
			}
		}
		if (target == null || WrothHolds.nearest(level, from.at()) < WrothBuilds.NEAR) {
			return;
		}
		int band = Math.min(LEAST + random.nextInt(MOST - LEAST + 1), from.people() * 2 / 3);
		Outcome out = settle(band, target.people(), random);
		if (out.won()) {
			boolean ruler = target.ruler() != null && !target.ruler().player() && random.nextFloat() < TURNS * 0.4F && spares(WrothHolds.all(level), target.life().side());
			carry(level, from.at(), target.at(), band - out.lost());
			lose(level, from.at(), out.lost());
			lose(level, target.at(), out.killed());
			WrothHolds.Hold now = WrothHolds.at(level, target.at());
			if (ruler && now != null && now.crew().stream().noneMatch(WrothHolds.Member::player)) {
				WrothHolds.turned(level, now, from.life().side());
				lose(level, from.at(), band - out.lost());
			}
		} else {
			lose(level, from.at(), out.lost());
			lose(level, target.at(), out.killed());
		}
	}

	/** Whether {@code side} has holds enough to lose one. */
	static boolean spares(List<WrothHolds.Hold> all, WrothSides.Side side) {
		return all.stream().filter(h -> h.life().side() == side).count() - 1 >= all.size() * FEWEST;
	}

	record Outcome(boolean won, int lost, int killed) {
	}

	/** How {@code band} of them fare against a hold of {@code people}: whether they get what they came for, how many of them it costs, and how many of the hold. */
	static Outcome settle(int band, int people, RandomSource random) {
		// (about half a hold's people are any use in a fight, and they're taken by surprise)
		float ours = band * (0.7F + random.nextFloat() * 0.6F), theirs = Math.min(people * 0.5F, 12.0F) * (0.5F + random.nextFloat() * 0.7F);
		boolean won = ours > theirs;
		int lost = Math.min(band, won ? random.nextInt(2) : 1 + random.nextInt(Math.max(1, band / 2 + 1)));
		return new Outcome(won, lost, Math.min(people, won ? 1 + random.nextInt(2) : random.nextInt(2)));
	}

	/** {@code many} get away from {@code target} with what they can carry, for {@code from}, and now and then somebody too. */
	private static void carry(ServerLevel level, @Nullable BlockPos from, BlockPos target, int many) {
		WrothHolds.Hold robbed = WrothHolds.at(level, target);
		if (robbed == null || many <= 0) {
			return;
		}
		WrothHolds.Life had = robbed.life();
		float drink = Math.min(had.drink() * SHARE, many * CARRIES), food = Math.min(had.food() * SHARE, many * CARRIES);
		WrothHolds.put(level, robbed.living(had.day(had.step(), had.drink() - drink, had.food() - food, had.herd())));
		WrothHolds.Hold home = from == null ? null : WrothHolds.at(level, from);
		if (home != null) {
			WrothHolds.Life life = home.life();
			float keeps = WrothLife.keeps(home.people());
			WrothHolds.put(level, home.living(life.day(life.step(), Math.min(keeps, life.drink() + drink), Math.min(keeps, life.food() + food), life.herd())
				.captives(Math.min(4, life.captives() + (level.getRandom().nextInt(2))))));
		}
	}

	/** {@code many} of the hold at {@code at} are dead. */
	private static void lose(ServerLevel level, @Nullable BlockPos at, int many) {
		WrothHolds.Hold hold = at == null ? null : WrothHolds.at(level, at);
		if (hold != null && many > 0) {
			WrothHolds.put(level, hold.peopled(Math.max(0, hold.people() - many), level.getRandom()));
		}
	}

	// ---------------------------------------------------------------- in front of us

	/** A band comes for {@code target} where one of us can see it: another side's, or {@code monsters}. False if nobody can come. */
	static boolean comes(ServerLevel level, WrothHolds.Hold target, boolean monsters) {
		if (RAIDS.stream().anyMatch(r -> r.target.equals(target.at())) || target.at().getY() == 0 || target.people() == 0) {
			return false;
		}
		RandomSource random = level.getRandom();
		WrothHolds.Hold from = monsters ? null : raider(level, target);
		if (from == null && !monsters) {
			return false;
		}
		double a = from == null ? random.nextDouble() * Math.PI * 2.0 : Mth.atan2(from.at().getZ() - target.at().getZ(), from.at().getX() - target.at().getX());
		BlockPos start = null;
		for (int i = 0; i < 12 && start == null; i++) {
			// (from the way they'd come, or as near to it as there's land)
			double turn = a + (i % 2 == 0 ? 1 : -1) * (i / 2) * 0.5, r = target.life().reach() * 0.5 + FROM;
			int x = Mth.floor(target.at().getX() + Math.cos(turn) * r), z = Mth.floor(target.at().getZ() + Math.sin(turn) * r);
			if (level.hasChunk(x >> 4, z >> 4)) {
				start = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
			}
		}
		if (start == null) {
			return false;
		}
		int many = LEAST + random.nextInt(MOST - LEAST + 1), now = level.getServer().getTickCount();
		if (from != null) {
			many = Math.min(Math.min(many, from.people() * 2 / 3), Math.max(LEAST, WrothLife.BODIES - WrothHolds.abouts()));
		}
		Raid raid = new Raid(from == null ? null : from.at(), target.at(), start, from == null ? WrothSides.Side.MONSTER : from.life().side(), many, now + LASTS);
		for (int i = 0; i < many; i++) {
			int x = start.getX() + random.nextInt(7) - 3, z = start.getZ() + random.nextInt(7) - 3;
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			if (from == null) {
				EntityType<?>[] kinds = {EntityTypes.HUSK, EntityTypes.ZOMBIE, EntityTypes.SKELETON, EntityTypes.SPIDER};
				if (kinds[random.nextInt(kinds.length)].spawn(level, new BlockPos(x, y, z), EntitySpawnReason.EVENT) instanceof PathfinderMob mob) {
					raid.band.add(mob);
				}
				continue;
			}
			WrothHolds.Member member = WrothHolds.Member.newcomer(random, from.life());
			PathfinderMob mob = WrothHolds.body(level, member, raid.side, 1 + i, many + 1, new Vec3(x + 0.5, y, z + 0.5), random.nextFloat() * 360.0F);
			if (mob != null) {
				raid.members.add(member);
				raid.band.add(mob);
			}
		}
		if (raid.band.isEmpty()) {
			return false;
		}
		RAIDS.add(raid);
		level.playSound(null, start, monsters ? SoundEvents.ZOMBIE_VILLAGER_AMBIENT : SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 6.0F, monsters ? 0.5F : 0.85F);
		return true;
	}

	private static void raid(ServerLevel level, Raid raid, int now) {
		for (int i = raid.band.size() - 1; i >= 0; i--) {
			if (raid.band.get(i).isRemoved() || !raid.band.get(i).isAlive()) {
				raid.band.remove(i);
				if (i < raid.members.size()) {
					raid.members.remove(i);
				}
			}
		}
		WrothHolds.Hold target = WrothHolds.at(level, raid.target);
		if (raid.band.isEmpty() || target == null) {
			over(level, raid);
			return;
		}
		WrothBuilds.Built cistern = WrothBlood.cistern(target);
		BlockPos goal = raid.phase == Phase.LEAVING ? raid.start : cistern == null ? raid.target : cistern.at();
		if (raid.side == WrothSides.Side.MONSTER) {
			// (they fight as they always do: all they need's a way in)
			for (PathfinderMob mob : raid.band) {
				if (mob.getTarget() == null && mob.getNavigation().isDone() && !mob.blockPosition().closerThan(goal, 6.0)) {
					mob.getNavigation().moveTo(goal.getX() + 0.5, goal.getY(), goal.getZ() + 0.5, 1.0);
				}
			}
			if (now > raid.till) {
				RAIDS.remove(raid);
			}
			return;
		}
		boolean there = false;
		for (int i = 0; i < raid.band.size(); i++) {
			PathfinderMob mob = raid.band.get(i);
			LivingEntity foe = foe(level, raid, mob);
			if (foe != null && (raid.phase != Phase.LEAVING || foe.distanceTo(mob) < 5.0)) {
				ZFighterPatrol.brawl(level, mob, foe, Mth.lerp(i / (float) MOST, MOST_BLOW, LEAST_BLOW), 2);
				continue;
			}
			mob.setTarget(null);
			there |= mob.blockPosition().closerThan(goal, AT_IT);
			if (mob.getNavigation().isDone() && !mob.blockPosition().closerThan(goal, 2.5)) {
				mob.getNavigation().moveTo(goal.getX() + 0.5 + (i % 3) - 1, goal.getY(), goal.getZ() + 0.5 + (i / 3) - 1, raid.phase == Phase.LEAVING ? 0.95 : 0.8);
			}
		}
		switch (raid.phase) {
			case COMING -> {
				if (there) {
					// (one of them's got to it with nobody on them)
					raid.phase = Phase.TAKING;
					raid.since = now;
				} else if (now > raid.till) {
					leaves(raid, now);
				}
			}
			case TAKING -> {
				if (now - raid.since > LOOTS) {
					carry(level, raid.from, raid.target, raid.band.size());
					level.playSound(null, goal, SoundEvents.BUCKET_FILL, SoundSource.HOSTILE, 1.2F, 0.6F);
					for (int i = 0; i < raid.band.size(); i++) {
						// (it's there to be taken back off them)
						raid.band.get(i).setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(i % 2 == 0 ? com.jaymoskitchen.butchery.Butchery.BLOOD_BOTTLE : WrothThings.MONSTER_JERKY, 1 + i % 3));
						raid.band.get(i).setDropChance(EquipmentSlot.OFFHAND, 2.0F);
					}
					WrothTalk.say(raid.band.getFirst(), "raid.done");
					leaves(raid, now);
				}
			}
			case LEAVING -> {
				if (there || now - raid.since > GONE_AFTER) {
					over(level, raid);
				}
			}
		}
	}

	private static void leaves(Raid raid, int now) {
		raid.phase = Phase.LEAVING;
		raid.since = now;
		raid.band.forEach(mob -> mob.getNavigation().stop());
	}

	/** It's done with, one way or the other: who's left goes home, and who isn't is missed there. */
	private static void over(ServerLevel level, Raid raid) {
		RAIDS.remove(raid);
		lose(level, raid.from, raid.sent - raid.band.size());
		if (raid.side != WrothSides.Side.MONSTER) {
			raid.band.forEach(mob -> WrothHolds.leaves(level, mob));
		}
	}

	private static @Nullable LivingEntity foe(ServerLevel level, Raid raid, PathfinderMob mob) {
		if (mob.getTarget() != null && mob.getTarget().isAlive() && WrothSides.foes(raid.side, mob.getTarget()) && mob.getTarget().distanceTo(mob) < SEES * 1.5) {
			return mob.getTarget();
		}
		LivingEntity best = null;
		for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(SEES, SEES * 0.5, SEES), e -> e != mob && e.isAlive())) {
			if ((best == null || other.distanceToSqr(mob) < best.distanceToSqr(mob)) && WrothSides.foes(raid.side, other) && mob.hasLineOfSight(other)) {
				best = other;
			}
		}
		return best;
	}

	/** {@code hold}'s ruler has been killed by {@code by}: if that's one of a band, the hold may be theirs now. True if it is. */
	static boolean ruled(ServerLevel level, WrothHolds.Hold hold, @Nullable Entity by) {
		Raid raid = by == null ? null : RAIDS.stream().filter(r -> r.target.equals(hold.at()) && r.band.contains(by)).findFirst().orElse(null);
		if (raid == null || raid.members.size() != raid.band.size() || raid.band.isEmpty() || level.getRandom().nextFloat() > TURNS
			|| !spares(WrothHolds.all(level), hold.life().side())) {
			return false;
		}
		RAIDS.remove(raid);
		lose(level, raid.from, raid.sent);
		WrothHolds.Hold home = raid.from == null ? null : WrothHolds.at(level, raid.from);
		WrothHolds.overrun(level, hold, raid.side, home == null ? "" : home.life().kin(), raid.members, raid.band);
		return true;
	}
}
