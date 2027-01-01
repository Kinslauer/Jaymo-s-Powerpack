package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.5.23) A settlement's guards clear away dead monsters (with Jaymo's Kitchen, whose corpses get back up or lie
 * about). A guard who isn't fighting goes to a monster's corpse in or near the settlement and carries it to the
 * nearest fire pit (fire burning on netherrack, soul sand or magma), lit campfire or lava, and throws it in. With none
 * near, they burn it where it lies, or first carry it a few blocks to bare ground if there's wood or anything else that
 * would catch beside it. A kingdom's guards are its {@link Folk} guards (or, with MCA, its MCA guards); a village's are
 * its iron golems, who only ever throw a corpse into a fire, never light one. Builders put up a fire pit
 * ({@code Buildings.firePit}) for them.
 * <p>
 * (0.5.48) Every iron golem now does it, wherever it is (a village's, a kingdom's, one a player built at home): a golem
 * that isn't fighting picks up a corpse lying near it, carries it to the nearest fire within {@link #GOLEM_PYRE_REACH}
 * (a fire pit, lit campfire or lava) and drops it in from close by. Monsters' corpses at once; any other (an animal,
 * a villager) once it has lain untouched {@link #SETTLE_TICKS}, so a kill you mean to butcher is yours first. Never a
 * player's corpse (their things stay safe), nor a heavy iron golem's (fire doesn't take it). Golems never light a fire,
 * and a fire to put out ({@link Firefighting}) calls them away from a corpse.
 * <p>
 * (0.7.54) A fire is only used if it's safe ({@link #isPyre}): out in the open with nothing that catches beside it, so
 * no corpse is dropped into a hearth in a wooden house again.
 * <p>
 * (Andy, 2026-12-01: a guard stood "burying the dead" in the rain, lighting a body the rain put out, again and again; and
 * "in most cases they should ACTUALLY bury the dead anyway, as the fires spread far too easily") The dead are buried now:
 * guards, sextons and golems alike carry a body to soft ground close by and put it in a pit ({@link Pits}). Fire is only
 * for where no hole can be dug, and only in the dry: a safe fire pit, campfire or lava under open sky with no rain on it;
 * for a guard, then, bare ground with nothing that catches about it. A golem still never lights one. In the rain, with
 * nowhere to dig, the body waits for the weather to turn; a duty to burn that's caught by rain is put down and planned
 * again (so the body goes in the ground).
 */
public final class Undertakers {
	/** Corpses this close to a settlement's seat are cleared; guards this close to a corpse may answer it. */
	static final double SWEEP = 64.0, GUARD_REACH = 40.0;
	/** A fire pit, lit campfire or lava this close to a corpse is where it's taken. */
	static final int PYRE_REACH = 16, PYRE_DEPTH = 4;
	/** Bare ground (nothing that catches within {@link #CLEAR} blocks) is looked for this far from a corpse. */
	static final int SPOT_REACH = 12, CLEAR = 2;
	/** How often duties are walked (ticks), and new ones handed out; the most corpses taken on per settlement per round. */
	static final int STEP = 5, ASSIGN = 40, MOST_PER_ROUND = 2;
	/** Close enough to pick a corpse up or light it; to throw it into a pyre; to put it down on a spot. */
	static final double REACH = 2.2, THROW = 3.5, PUT_DOWN = 1.6;
	/** How long a duty may take before it's given up (ticks); a corpse given up on is left this long before it's tried again. */
	static final long GIVE_UP = 1200L, RETRY = 1200L;
	/** Walking speeds: a villager (its brain's scale), anything else (navigation). */
	static final float VILLAGER_SPEED = 0.6F;
	static final double SPEED = 1.0;
	/** Seconds a lit corpse is set burning for (Kitchen keeps it burning till it's ash once it's caught). */
	static final float BURN_SECONDS = 8.0F;
	/** (0.5.48) How far a golem looks for a corpse, and how far from it for a fire to drop it in. */
	static final double GOLEM_SIGHT = 24.0;
	static final int GOLEM_PYRE_REACH = 24;
	/** (0.5.48) How long anything but a monster's corpse lies untouched before a golem takes it (ticks: 5 minutes). */
	static final long SETTLE_TICKS = 6000L;
	/** (0.5.48) How close a golem carries a corpse to the fire before it lets go; the most golems sent out per round. */
	static final double DROP = 1.8;
	static final int GOLEMS_PER_ROUND = 4;
	/** (0.5.48) How long a guard called away to a fire is left alone before it's given another corpse (ticks). */
	static final long CALLED_AWAY = 200L;
	/** A corpse with a monster this near it (blocks) is left until it's gone. */
	static final double DANGER_NEAR = 24.0;

	enum Stage { FETCH, HAUL, DIG, LIGHT }

	/** What's done with a body: put in a pit, thrown on a fire, or lit on bare ground. */
	enum Way { PIT, PYRE, BURN }

	private static final class Duty {
		final UUID guard, corpse;
		/** Where it's taken: a pit's mouth, a pyre or a bare spot; null to light it where it lies. */
		final @Nullable BlockPos to;
		final Way way;
		final boolean pyre;
		/** The realm whose guard (or sexton) this is, whose stores what the body wore goes to; -1 for a golem. */
		final int realm;
		final long until;
		final Pits.@Nullable Dig dig;
		Stage stage = Stage.FETCH;

		Duty(UUID guard, UUID corpse, @Nullable BlockPos to, Way way, int realm, long until) {
			this.guard = guard;
			this.corpse = corpse;
			this.to = to;
			this.way = way;
			this.pyre = way == Way.PYRE;
			this.realm = realm;
			this.until = until;
			this.dig = way == Way.PIT && to != null ? new Pits.Dig(to) : null;
		}
	}

	private static final Map<UUID, Duty> DUTIES = new HashMap<>();
	/** Corpses no plan could be made for (or a guard gave up on), and when they may be tried again. */
	private static final Map<UUID, Long> LEFT = new HashMap<>();
	/** (0.5.48) Corpses golems have seen lying free: when first, and when last (forgotten once out of sight or picked up). */
	private static final Map<UUID, long[]> SEEN = new HashMap<>();
	/** (0.5.48) Guards called away to a fire, and till when they're left to it. */
	private static final Map<UUID, Long> BUSY = new HashMap<>();

	private Undertakers() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Undertakers::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			DUTIES.clear();
			LEFT.clear();
			SEEN.clear();
			BUSY.clear();
			Pits.clear();
		});
	}

	private static void tick(MinecraftServer server) {
		if (!KitchenCompat.loaded()) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % STEP == 0 && !DUTIES.isEmpty()) {
			for (Iterator<Duty> it = DUTIES.values().iterator(); it.hasNext(); ) {
				Duty d = it.next();
				if (!step(level, d, now)) {
					it.remove();
					if (d.way == Way.PIT) {
						Pits.release(d.to);
					}
				}
			}
		}
		if (now % ASSIGN == 0) {
			LEFT.values().removeIf(until -> until < now);
			BUSY.values().removeIf(until -> until < now);
			for (Faction f : Factions.all(server)) {
				if (!f.fallen() && f.type() != FactionType.BARBARIAN && com.jaymoskingdoms.Loaded.made(level, f.seat())) {
					assign(level, f, now);
				}
			}
			golems(level, now);
		}
	}

	/**
	 * (0.5.48) {@code guard} is off to put out a fire ({@link Firefighting}): whatever corpse it has is put down where it
	 * stands, and it's given no other for a while.
	 */
	static void calledAway(ServerLevel level, PathfinderMob guard) {
		long now = level.getGameTime();
		BUSY.put(guard.getUUID(), now + CALLED_AWAY);
		Duty d = DUTIES.remove(guard.getUUID());
		if (d != null && d.way == Way.PIT) {
			Pits.release(d.to);
		}
		if (d != null && level.getEntity(d.corpse) instanceof Entity corpse && KitchenCompat.carrier(corpse) == guard) {
			KitchenCompat.throwAt(corpse, guard.position());
		}
	}

	/** (0.5.48) Hands free iron golems, wherever they are, the corpses lying near them, to bury (or, with no ground for it, drop into a dry fire). */
	private static void golems(ServerLevel level, long now) {
		SEEN.values().removeIf(seen -> now - seen[1] > ASSIGN * 3L);
		int taken = 0;
		for (IronGolem golem : level.getEntities(EntityTypeTest.forClass(IronGolem.class), IronGolem::isAlive)) {
			boolean free = taken < GOLEMS_PER_ROUND && Comrades.target(golem) == null && !golem.isPassenger()
				&& !DUTIES.containsKey(golem.getUUID()) && !BUSY.containsKey(golem.getUUID());
			Entity best = null;
			double bestD = Double.MAX_VALUE;
			for (Entity corpse : level.getEntities((Entity)null, golem.getBoundingBox().inflate(GOLEM_SIGHT, 8.0, GOLEM_SIGHT), KitchenCompat::isBurnableCorpse)) {
				UUID id = corpse.getUUID();
				long[] seen = SEEN.computeIfAbsent(id, k -> new long[] {now, now});
				seen[1] = now;
				if (!free || LEFT.containsKey(id) || claimed(id) || Bearers.claimed(id) || Looters.claimed(id) || Bearers.theirs(level, corpse)
					|| !KitchenCompat.isHostile(corpse) && now - seen[0] < SETTLE_TICKS) {
					continue;
				}
				double d = golem.distanceToSqr(corpse);
				if (d < bestD) {
					bestD = d;
					best = corpse;
				}
			}
			if (best == null) {
				continue;
			}
			Duty duty;
			BlockPos pit = Pits.site(level, best.blockPosition());
			if (pit != null) {
				duty = new Duty(golem.getUUID(), best.getUUID(), pit, Way.PIT, -1, now + GIVE_UP);
				Pits.reserve(pit, golem);
			} else {
				BlockPos pyre = pyre(level, best.blockPosition(), GOLEM_PYRE_REACH);
				if (pyre == null) {
					// no ground to dig and no dry fire to drop it in (a golem never lights one): left a while
					LEFT.put(best.getUUID(), now + RETRY);
					continue;
				}
				duty = new Duty(golem.getUUID(), best.getUUID(), pyre, Way.PYRE, -1, now + GIVE_UP);
			}
			DUTIES.put(golem.getUUID(), duty);
			taken++;
			JaymosKingdoms.LOGGER.debug("an iron golem at {} takes the corpse at {} ({} at {})", golem.blockPosition(), best.blockPosition(), duty.way, duty.to);
		}
	}

	/** Hands {@code f}'s free guards the monster corpses lying about it. */
	private static void assign(ServerLevel level, Faction f, long now) {
		AABB area = new AABB(f.seat()).inflate(SWEEP, 24.0, SWEEP);
		int taken = 0;
		for (Entity corpse : level.getEntities((Entity)null, area, KitchenCompat::isFreeMonsterCorpse)) {
			if (taken >= MOST_PER_ROUND) {
				return;
			}
			if (LEFT.containsKey(corpse.getUUID()) || claimed(corpse.getUUID()) || Bearers.claimed(corpse.getUUID()) || Looters.claimed(corpse.getUUID())) {
				continue;
			}
			if (Frights.dangerAt(level, corpse.blockPosition(), DANGER_NEAR)) {
				// (monsters still about it: the dead wait till it's safe)
				continue;
			}
			// (0.5.48) iron golems see to corpses on their own (golems)
			PathfinderMob guard = freeGuard(level, f, corpse);
			if (guard == null) {
				// nobody free at all
				return;
			}
			Duty duty = plan(level, guard, corpse, f.id(), now);
			if (duty == null) {
				// no ground to dig, and nowhere it could burn without taking the town with it (or the rain putting it out): left a while
				LEFT.put(corpse.getUUID(), now + RETRY);
				continue;
			}
			DUTIES.put(guard.getUUID(), duty);
			taken++;
			JaymosKingdoms.LOGGER.debug("a guard of {} clears the corpse at {} ({})", f.name(), corpse.blockPosition(),
				duty.way == Way.PIT ? "buried at " + duty.to : duty.to == null ? "burned where it lies" : duty.pyre ? "into the fire at " + duty.to : "burned at " + duty.to);
		}
	}

	/**
	 * What {@code guard} of {@code realm} does with {@code corpse}: buries it in a pit close by; with no ground for one, throws
	 * it on a safe fire out of the rain; failing that, in the dry, lights it where it lies (on bare ground) or on bare ground a
	 * few steps off. Null if none of those will do.
	 */
	private static @Nullable Duty plan(ServerLevel level, PathfinderMob guard, Entity corpse, int realm, long now) {
		BlockPos at = corpse.blockPosition();
		BlockPos pit = Pits.site(level, at);
		if (pit != null) {
			Pits.reserve(pit, guard);
			return new Duty(guard.getUUID(), corpse.getUUID(), pit, Way.PIT, realm, now + GIVE_UP);
		}
		BlockPos pyre = pyre(level, at, PYRE_REACH);
		if (pyre != null) {
			return new Duty(guard.getUUID(), corpse.getUUID(), pyre, Way.PYRE, realm, now + GIVE_UP);
		}
		if (clear(level, at) && !Pits.wet(level, at)) {
			return new Duty(guard.getUUID(), corpse.getUUID(), null, Way.BURN, realm, now + GIVE_UP);
		}
		BlockPos spot = spot(level, at);
		return spot == null || Pits.wet(level, spot) ? null : new Duty(guard.getUUID(), corpse.getUUID(), spot, Way.BURN, realm, now + GIVE_UP);
	}

	/** (0.7.132) {@code mob} is carrying a corpse to the fire, or was called away to one. */
	public static boolean busy(Entity mob) {
		return DUTIES.containsKey(mob.getUUID()) || BUSY.containsKey(mob.getUUID());
	}

	/**
	 * {@code mob} has a body in hand or is on its way to one. Not {@link #busy}, which is also one called off to a fire: they
	 * were told of as burying the dead all the while, beside bodies they never touched.
	 */
	static boolean burying(Entity mob) {
		return DUTIES.containsKey(mob.getUUID());
	}

	private static boolean claimed(UUID corpse) {
		for (Duty d : DUTIES.values()) {
			if (d.corpse.equals(corpse)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The nearest of {@code f}'s guards to {@code corpse} that isn't fighting, asleep, at a fire or already on a duty. A
	 * free sexton ({@link Sextons}) near it goes first, so the guards keep their posts.
	 */
	private static @Nullable PathfinderMob freeGuard(ServerLevel level, Faction f, Entity corpse) {
		AABB box = corpse.getBoundingBox().inflate(GUARD_REACH, 12.0, GUARD_REACH);
		Villager sexton = null;
		double sextonD = Double.MAX_VALUE;
		for (Villager v : level.getEntitiesOfClass(Villager.class, box, v -> v.isAlive() && !v.isSleeping() && Sextons.is(v))) {
			Faction theirs = Theft.lawAt(level, v.blockPosition());
			if (theirs == null || theirs.id() != f.id() || !Bearers.freeVillager(v) || !Routines.idle(v)) {
				continue;
			}
			double d = v.distanceToSqr(corpse);
			if (d < sextonD) {
				sextonD = d;
				sexton = v;
			}
		}
		if (sexton != null) {
			return sexton;
		}
		List<PathfinderMob> guards = new ArrayList<>();
		for (Worker w : Workers.near(level, box, w -> w.role() == Folk.GUARD && w.factionId() == f.id())) {
			guards.add(w.mob());
		}
		PathfinderMob best = null;
		double bestD = Double.MAX_VALUE;
		for (PathfinderMob g : guards) {
			if (!g.isAlive() || Comrades.target(g) != null || g.isSleeping() || g.isBaby() || DUTIES.containsKey(g.getUUID()) || BUSY.containsKey(g.getUUID())
				|| Bearers.busy(g) || Frights.alarmed(g)) {
				continue;
			}
			double d = g.distanceToSqr(corpse);
			if (d < bestD) {
				bestD = d;
				best = g;
			}
		}
		return best;
	}

	/** Walks one duty on; false when it's done (or given up). */
	private static boolean step(ServerLevel level, Duty d, long now) {
		Entity corpse = level.getEntity(d.corpse);
		if (!(level.getEntity(d.guard) instanceof PathfinderMob guard) || !guard.isAlive() || corpse == null || corpse.isRemoved()) {
			return false;
		}
		boolean holding = KitchenCompat.carrier(corpse) == guard;
		if (now > d.until || now % (STEP * 2) == 0 && (Frights.threatened(guard) || Frights.alarmed(guard))) {
			// called away to a fight, a monster close by, a fright or word of an attack (or it's taking too long): put it
			// down where they stand. (Andy, 2026-12-04: a sexton went on burying the dead while the risen dead took the
			// village; MCA's people keep their foe in the brain, which getTarget never saw)
			if (holding) {
				KitchenCompat.throwAt(corpse, guard.position());
			}
			if (now > d.until) {
				LEFT.put(d.corpse, now + RETRY);
			}
			return false;
		}
		switch (d.stage) {
			case FETCH -> {
				if (KitchenCompat.carrier(corpse) != null || corpse.isPassenger()) {
					// someone else got to it first
					return false;
				}
				if (guard.distanceToSqr(corpse) > REACH * REACH) {
					walk(guard, corpse.blockPosition());
					return true;
				}
				if (d.to == null) {
					d.stage = Stage.LIGHT;
					return true;
				}
				if (!KitchenCompat.carry(corpse, guard)) {
					// just let go of, or still tumbling: picked up next time round
					return true;
				}
				if (guard instanceof IronGolem) {
					// (0.5.48) the golem's arms swing down and take it up
					level.broadcastEntityEvent(guard, EntityEvent.START_ATTACKING);
				}
				if (d.way == Way.PIT) {
					// what it wore and carried doesn't go in the ground: a guard's realm keeps it, a golem leaves it lying
					strip(level, d, guard, corpse);
				}
				d.stage = Stage.HAUL;
			}
			case HAUL -> {
				if (!holding) {
					// dropped (it slipped their arms): back to fetch it
					d.stage = Stage.FETCH;
					return true;
				}
				BlockPos to = d.to;
				if (d.way == Way.PIT && d.dig != null) {
					if (!Pits.atMouth(guard, to)) {
						walk(guard, Pits.approach(guard, to));
						return true;
					}
					d.stage = Stage.DIG;
					return true;
				}
				if (to != null && Pits.wet(level, to)) {
					// rain's come on: no fire stays lit in it. Put down, and seen to again (into the ground)
					KitchenCompat.throwAt(corpse, guard.position());
					return false;
				}
				// (0.5.48) a golem carries it right up to the fire and drops it in, unless it can get no nearer than a throw
				boolean golem = guard instanceof IronGolem;
				double reach = golem ? DROP : d.pyre ? THROW : PUT_DOWN;
				double dist = horizontalDistSqr(guard, to);
				if (dist > reach * reach && !(golem && dist <= THROW * THROW && guard.getNavigation().isDone())) {
					walk(guard, to);
					return true;
				}
				guard.getNavigation().stop();
				guard.getLookControl().setLookAt(to.getX() + 0.5, to.getY() + 0.5, to.getZ() + 0.5);
				if (golem) {
					level.broadcastEntityEvent(guard, EntityEvent.START_ATTACKING);
				} else {
					guard.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				}
				KitchenCompat.throwAt(corpse, Vec3.atBottomCenterOf(to));
				if (d.pyre) {
					// into the fire: it catches there (Kitchen lights a corpse lying in flames or lava)
					return false;
				}
				d.stage = Stage.LIGHT;
			}
			case DIG -> {
				if (d.dig == null) {
					return false;
				}
				Pits.Result result = Pits.work(level, guard, corpse, d.dig, now);
				if (result == Pits.Result.FAILED) {
					KitchenCompat.throwAt(corpse, guard.position());
					return false;
				}
				if (result == Pits.Result.DONE) {
					JaymosKingdoms.LOGGER.debug("{} buried a corpse at {}", guard.getName().getString(), d.to);
					return false;
				}
			}
			case LIGHT -> {
				if (guard.distanceToSqr(corpse) > (REACH + 1.0) * (REACH + 1.0)) {
					walk(guard, corpse.blockPosition());
					return true;
				}
				if (!corpse.onGround()) {
					// still falling from their arms
					return true;
				}
				if (Pits.wet(level, corpse.blockPosition())) {
					// rain's come on: it would only go out. Left, and seen to again (into the ground)
					return false;
				}
				guard.getNavigation().stop();
				guard.getLookControl().setLookAt(corpse);
				guard.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				corpse.igniteForSeconds(BURN_SECONDS);
				level.playSound(null, corpse.blockPosition(), SoundEvents.FLINTANDSTEEL_USE, SoundSource.NEUTRAL, 1.0F,
					0.9F + level.getRandom().nextFloat() * 0.2F);
				return false;
			}
		}
		return true;
	}

	/** What {@code corpse} wore and carried, taken off before it goes in the ground: into a guard's realm's stores, or left at a golem's feet. */
	private static void strip(ServerLevel level, Duty d, PathfinderMob by, Entity corpse) {
		Faction realm = d.realm >= 0 ? Factions.get(level.getServer(), d.realm) : null;
		if (realm != null && !realm.fallen()) {
			Salvage.salvage(level, realm, corpse, by, corpse.getName(), -1);
			return;
		}
		for (net.minecraft.world.item.ItemStack stack : KitchenCompat.robBy(corpse, by)) {
			if (!stack.isEmpty()) {
				by.spawnAtLocation(level, stack);
			}
		}
	}

	private static double horizontalDistSqr(Entity e, BlockPos pos) {
		double dx = e.getX() - (pos.getX() + 0.5), dz = e.getZ() - (pos.getZ() + 0.5);
		return dx * dx + dz * dz;
	}

	static void walk(PathfinderMob guard, BlockPos to) {
		walk(guard, to, 1.0F);
	}

	/** As {@link #walk(PathfinderMob, BlockPos)}, {@code pace} times as fast (a bearer hurrying the dead in before dark, {@link DeadWord}). */
	static void walk(PathfinderMob guard, BlockPos to, float pace) {
		if (guard instanceof Villager v) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, to, VILLAGER_SPEED * pace, 1);
		} else {
			guard.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, SPEED * pace);
		}
	}

	/** The nearest fire pit, lit campfire or lava within {@code reach} of {@code at} with no rain falling on it, or null. */
	static @Nullable BlockPos pyre(ServerLevel level, BlockPos at, int reach) {
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-reach, -PYRE_DEPTH, -reach), at.offset(reach, PYRE_DEPTH, reach))) {
			if (!com.jaymoskingdoms.Loaded.made(level, pos) || !isPyre(level, pos) || Pits.wet(level, pos)) {
				continue;
			}
			double d = pos.distSqr(at);
			if (d < bestD) {
				bestD = d;
				best = pos.immutable();
			}
		}
		return best;
	}

	/**
	 * Fire burning on something that burns forever (a fire pit), a lit campfire, or lava open to the sky above it.
	 * (0.7.54) Only a safe one: out under the sky (never a hearth indoors) with nothing that catches within
	 * {@link #CLEAR} blocks, since a burning corpse lights what it lies by and burned villages down.
	 */
	static boolean isPyre(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		boolean burning;
		if (state.is(BlockTags.FIRE)) {
			burning = level.getBlockState(pos.below()).is(BlockTags.INFINIBURN_OVERWORLD);
		} else if (state.is(BlockTags.CAMPFIRES)) {
			burning = state.getValueOrElse(CampfireBlock.LIT, false);
		} else {
			burning = state.getFluidState().is(FluidTags.LAVA) && state.getFluidState().isSource() && level.getBlockState(pos.above()).isAir();
		}
		return burning && level.canSeeSky(pos.above()) && safe(level, pos);
	}

	/** (0.7.54) Nothing that catches within {@link #CLEAR} blocks of a fire (other fires and campfires aside). */
	private static boolean safe(ServerLevel level, BlockPos pos) {
		if (!Loaded.made(level, pos.offset(-CLEAR, 0, -CLEAR), pos.offset(CLEAR, 0, CLEAR))) {
			return false;
		}
		for (BlockPos p : BlockPos.betweenClosed(pos.offset(-CLEAR, -1, -CLEAR), pos.offset(CLEAR, 2, CLEAR))) {
			BlockState s = level.getBlockState(p);
			if (s.ignitedByLava() && !s.is(BlockTags.CAMPFIRES) && !s.is(BlockTags.FIRE)) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Nothing that catches (wood, wool, leaves, grass...) within {@link #CLEAR} blocks of {@code pos}. Land that isn't made
	 * yet isn't known to be clear (and isn't waited for: the corpse is looked at again).
	 */
	static boolean clear(ServerLevel level, BlockPos pos) {
		if (!Loaded.made(level, pos.offset(-CLEAR, 0, -CLEAR), pos.offset(CLEAR, 0, CLEAR))) {
			return false;
		}
		for (BlockPos p : BlockPos.betweenClosed(pos.offset(-CLEAR, -1, -CLEAR), pos.offset(CLEAR, 2, CLEAR))) {
			if (level.getBlockState(p).ignitedByLava()) {
				return false;
			}
		}
		return true;
	}

	/** The nearest bare ground to {@code from} (within {@link #SPOT_REACH}) where a corpse can burn safely, or null. */
	static @Nullable BlockPos spot(ServerLevel level, BlockPos from) {
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (int dx = -SPOT_REACH; dx <= SPOT_REACH; dx++) {
			for (int dz = -SPOT_REACH; dz <= SPOT_REACH; dz++) {
				int x = from.getX() + dx, z = from.getZ() + dz;
				if (!Loaded.made(level, x, z)) {
					continue;
				}
				BlockPos pos = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
				if (Math.abs(pos.getY() - from.getY()) > 3 || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), net.minecraft.core.Direction.UP)
					|| !level.getFluidState(pos).isEmpty()) {
					continue;
				}
				double d = pos.distSqr(from);
				if (d < bestD && clear(level, pos)) {
					bestD = d;
					best = pos;
				}
			}
		}
		return best;
	}
}
