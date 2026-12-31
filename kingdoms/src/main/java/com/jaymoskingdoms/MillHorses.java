package com.jaymoskingdoms;

import com.jaymoskingdoms.equestrian.Breed;
import com.jaymoskingdoms.equestrian.Equestrian;
import com.jaymoskingdoms.fight.pathing.Courses;
import com.jaymoskingdoms.money.Money;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The town's draft horse at its horse mill (Andy's village mill picks h1 to h4, all on the suggestion).
 * <ul>
 * <li><b>Where it lives</b> (h1): at the town's stable, by one of its stalls; a town with no stable keeps it in the horse
 * mill's own plot, under the roof by the hay (the lean-to). Its stablehand leads it out on a rope in the morning and back at
 * dusk; with no stablehand (or no stable) the miller does. With nobody to lead it, it knows the way and walks there itself.</li>
 * <li><b>Its day</b> (h2): tied to the bar through the morning, then let go at midday ({@link #REST_FROM} to {@link #REST_TO})
 * to rest by the hay and drink at the trough, fed a bale of hay from the stores (or wheat, if there's no hay); then back on
 * the bar for the afternoon, and home at the end of the working day. Worked too long without a rest it's tired and let go;
 * if the stores had nothing to feed it at midday it isn't worked again that day. Either way people push the bar instead
 * ({@link MillHands}).</li>
 * <li><b>No horse</b> (h3): people push until the town buys one: from its own stable (a draft horse, paid from the treasury)
 * or from a caravan that comes to town.</li>
 * <li><b>Your horse</b> (h4): lead your own horse to a town's horse mill and tie it on (as at any of Kitchen's horse
 * machines). While it works the town pays you, a flour for each minute of grinding from its stores, or a coin when it has
 * no flour to spare; paid into your hands if you're near, else left with the miller for you ({@link Millers#owe}).</li>
 * </ul>
 * (s1) A working horse snorts and stamps now and then over the rumble of the stone.
 */
public final class MillHorses {
	static final int EVERY = 20;
	/** The town horse's tags: it's the mill's, and whose. */
	static final String TAG = "jaymoskingdoms.mill_horse", OF = "jaymoskingdoms.mill_horse_of.";
	/** Midday: the horse off the bar, resting, fed and watered (time of day). */
	static final long REST_FROM = 5500L, REST_TO = 7000L;
	/** A rest is at least this long (ticks). */
	static final long REST_LEAST = 1200L;
	/** Worked this long (ticks) without a rest, the horse is tired and let go early (a morning's work is 3500). */
	static final long TIRED = 3000L;
	/** Wheat for a feed when the stores have no hay. */
	static final int FEED_WHEAT = 3;
	/** The rope's reach: close enough to put it on (blocks); the horse is at the stone, at home, within these. */
	static final double ROPE = 3.0, AT_STONE = 4.5, AT_HOME = 3.0;
	/** The horse knows its own way from this near the stone (blocks): no one needs to lead it. */
	static final double OWN_WAY = 9.0;
	/** A town without a horse looks to buy one this often (ticks). */
	static final long BUY_AGAIN = 6000L;
	/** (h4) A lent horse earns a payment for each this long of grinding (ticks); paid into your hands from this near. */
	static final long LEND_PAY = 1200L;
	static final double PAY_NEAR = 24.0;
	/** (s1) A snort or a stamp this often, about (ticks). */
	static final int SNORT_EVERY = 160;
	static final double SPEECH_RANGE = 12.0;
	static final int LINES = 3;

	private enum Phase {
		HOME, OUT, WORK, REST, BACK
	}

	private static final class Job {
		Phase phase = Phase.HOME;
		@Nullable UUID horse;
		@Nullable UUID leader;
		long since, restSince, worked, nextBuy, day = -1L;
		boolean fed, unfed, roped;
		/** Who's riding or leading it off just now, and whether anyone of the town has seen them at it yet. */
		@Nullable UUID thief;
		boolean cried;
	}

	private static final class Lend {
		final UUID owner;
		long worked;

		Lend(UUID owner) {
			this.owner = owner;
		}
	}

	private static final Map<Integer, Job> JOBS = new HashMap<>();
	/** Who's leading a mill horse just now (their own work waits). */
	private static final Map<UUID, Integer> LEADING = new HashMap<>();
	/** (h4) Players' horses on a town's bar. */
	private static final Map<UUID, Lend> LENT = new HashMap<>();

	private MillHorses() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(MillHorses::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			JOBS.clear();
			LEADING.clear();
			LENT.clear();
		});
	}

	/** {@code e} is leading the town's horse to or from the mill. */
	public static boolean leading(Entity e) {
		return LEADING.containsKey(e.getUUID());
	}

	/** Whether {@code horse} is a town's mill horse. */
	static boolean is(Entity horse) {
		return horse.entityTags().contains(TAG);
	}

	/** Whether the town's horse is on {@code site}'s bar or on its way there (so nobody need push). */
	static boolean coming(ServerLevel level, Mills.Site site) {
		Job job = JOBS.get(site.faction());
		return job != null && job.phase == Phase.OUT;
	}

	// ---- the day -----------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		long t = Royals.timeOfDay(level);
		LEADING.keySet().removeIf(id -> level.getEntity(id) == null);
		for (Faction f : Factions.all(server)) {
			if (!Mills.farming(level, f) || !level.isPositionEntityTicking(f.seat())) {
				continue;
			}
			Mills.Site site = horseMill(level, f);
			if (site == null) {
				continue;
			}
			BlockEntity stone = KitchenMills.at(level, site.stone());
			if (stone == null) {
				continue;
			}
			Job job = JOBS.computeIfAbsent(f.id(), id -> new Job());
			long day = now / 24000L;
			if (job.day != day) {
				job.day = day;
				job.fed = false;
				job.unfed = false;
				job.worked = 0L;
			}
			lent(level, f, site, stone, job);
			AbstractHorse horse = townHorse(level, f, job);
			if (horse == null) {
				drop(level, job);
				if (now >= job.nextBuy) {
					job.nextBuy = now + BUY_AGAIN;
					buyFromStable(level, f);
				}
				continue;
			}
			if (taken(level, f, horse, job)) {
				continue;
			}
			step(level, f, site, stone, horse, job, now, t);
			if (job.phase == Phase.WORK && level.getRandom().nextInt(SNORT_EVERY / EVERY) == 0) {
				// (s1) a snort, or a stamp of a hoof
				boolean snort = level.getRandom().nextBoolean();
				level.playSound(null, horse.getX(), horse.getY(), horse.getZ(), snort ? SoundEvents.HORSE_BREATHE : SoundEvents.HORSE_STEP,
					SoundSource.NEUTRAL, snort ? 0.6F : 0.8F, 0.8F + level.getRandom().nextFloat() * 0.3F);
			}
		}
	}

	private static void step(ServerLevel level, Faction f, Mills.Site site, BlockEntity stone, AbstractHorse horse, Job job, long now, long t) {
		boolean working = t >= Jobs.WORK_FROM && t < REST_FROM || t >= REST_TO && t < Jobs.WORK_TO;
		boolean midday = t >= REST_FROM && t < REST_TO;
		UUID tied = KitchenMills.worker(stone);
		boolean onBar = horse.getUUID().equals(tied);
		switch (job.phase) {
			case WORK -> {
				if (!onBar) {
					// (let go some other way: it wandered off, or someone untied it)
					rest(level, f, site, horse, job, now);
					return;
				}
				job.worked += EVERY;
				if (!working || job.worked >= TIRED) {
					KitchenMills.untie(stone);
					if (t >= Jobs.WORK_TO || t < Jobs.WORK_FROM) {
						home(level, f, site, job, now);
					} else {
						rest(level, f, site, horse, job, now);
					}
				}
			}
			case REST -> {
				resting(level, f, site, horse, job, now);
				if (t >= Jobs.WORK_TO || t < Jobs.WORK_FROM) {
					home(level, f, site, job, now);
				} else if (working && !midday && job.fed && !job.unfed && now - job.restSince >= REST_LEAST && tied == null) {
					job.worked = 0L;
					out(job, now);
				}
			}
			case HOME -> {
				Vec3 home = Vec3.atBottomCenterOf(home(level, f, site));
				if (horse.distanceToSqr(home) > AT_HOME * AT_HOME * 4.0 && !horse.isLeashed() && horse.getNavigation().isDone()) {
					horse.getNavigation().moveTo(home.x, home.y, home.z, 0.8);
				}
				// (out in the morning, or after a rest; not when it went unfed, nor when someone else's horse has the bar)
				boolean afterRest = t >= REST_TO && job.fed && !job.unfed;
				if (working && tied == null && job.worked < TIRED && (t < REST_FROM || afterRest)) {
					out(job, now);
				} else if (midday && !job.fed && !job.unfed) {
					rest(level, f, site, horse, job, now);
				}
			}
			case OUT -> {
				if (!working || tied != null && !onBar) {
					drop(level, job);
					job.phase = Phase.HOME;
					return;
				}
				if (onBar) {
					job.phase = Phase.WORK;
					drop(level, job);
					return;
				}
				if (lead(level, f, site, horse, job, site.stone(), AT_STONE, now)) {
					unrope(horse, job);
					if (KitchenMills.tie(stone, horse)) {
						job.phase = Phase.WORK;
						job.worked = Math.max(0L, job.worked);
					} else {
						job.phase = Phase.HOME;
					}
					drop(level, job);
				}
			}
			case BACK -> {
				if (lead(level, f, site, horse, job, home(level, f, site), AT_HOME, now)) {
					unrope(horse, job);
					drop(level, job);
					job.phase = Phase.HOME;
				}
			}
		}
	}

	/**
	 * (Andy, 2026-12-09: "they should see that as theft, they also NEVER tolerate it") A player on the town's horse, or leading
	 * it on a lead, is stealing it: a heavy crime ({@link Theft.Crime#HORSE}: wanted as an outlaw, a bounty, word down the roads),
	 * whoever they are to the town (only a realm at war with them, or their own crown, has no law over it). Seen by any of the
	 * town's people they cry it out at once; unseen, the horse is missed all the same (not left to chance), and the first of its
	 * people who sees them with it after cries it out then. Let go, it walks home. True while it's being taken.
	 */
	private static boolean taken(ServerLevel level, Faction f, AbstractHorse horse, Job job) {
		ServerPlayer p = horse.getControllingPassenger() instanceof ServerPlayer rider ? rider
			: horse.getLeashHolder() instanceof ServerPlayer leader ? leader : null;
		if (p == null || p.isSpectator() || p.isCreative()) {
			if (job.thief != null) {
				job.thief = null;
				job.phase = Phase.HOME;
			}
			return false;
		}
		if (!p.getUUID().equals(job.thief)) {
			job.thief = p.getUUID();
			job.cried = false;
			job.roped = false;
			drop(level, job);
			List<net.minecraft.world.entity.LivingEntity> seen = Theft.crimeWitnesses(level, f, p);
			if (seen.isEmpty()) {
				Theft.noticeAlways(p, level, f);
			} else {
				Theft.commit(p, level, f, Theft.Crime.HORSE, null, true, seen);
				job.cried = true;
			}
		} else if (!job.cried) {
			List<net.minecraft.world.entity.LivingEntity> seen = Theft.crimeWitnesses(level, f, p);
			if (!seen.isEmpty()) {
				Theft.commit(p, level, f, Theft.Crime.HORSE, null, true, seen);
				job.cried = true;
			}
		}
		return true;
	}

	/** Off the bar for a rest, by the hay in the mill's plot; fed there once a day. */
	private static void rest(ServerLevel level, Faction f, Mills.Site site, AbstractHorse horse, Job job, long now) {
		unrope(horse, job);
		drop(level, job);
		job.phase = Phase.REST;
		job.restSince = now;
		job.worked = 0L;
		Villager speaker = leaderNear(level, f, site);
		if (speaker != null) {
			say(level, speaker, "rest");
		}
	}

	private static void resting(ServerLevel level, Faction f, Mills.Site site, AbstractHorse horse, Job job, long now) {
		BlockPos hay = near(level, site, Blocks.HAY_BLOCK);
		BlockPos trough = near(level, site, Blocks.WATER_CAULDRON);
		BlockPos to = hay != null ? hay : site.foot();
		if (horse.distanceToSqr(Vec3.atCenterOf(to)) > 2.5 * 2.5) {
			if (horse.getNavigation().isDone()) {
				horse.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 0.8);
			}
			return;
		}
		horse.getNavigation().stop();
		horse.getLookControl().setLookAt(Vec3.atCenterOf(to));
		if (!job.fed && !job.unfed) {
			ItemStack feed = Storage.loaded(level, f) ? Storage.take(level, f, Items.HAY_BLOCK, 1) : ItemStack.EMPTY;
			if (feed.isEmpty() && Storage.loaded(level, f) && Storage.count(level, f, Items.WHEAT) >= FEED_WHEAT + Millers.WHEAT_KEEP) {
				feed = Storage.take(level, f, Items.WHEAT, FEED_WHEAT);
			}
			if (feed.isEmpty()) {
				// (nothing in the stores for it: it rests the day out, and people push)
				job.unfed = true;
				Villager speaker = leaderNear(level, f, site);
				if (speaker != null) {
					say(level, speaker, "unfed");
				}
				return;
			}
			job.fed = true;
			level.playSound(null, horse.getX(), horse.getY(), horse.getZ(), SoundEvents.HORSE_EAT, SoundSource.NEUTRAL, 1.0F, 1.0F);
			level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, Items.WHEAT), horse.getX(), horse.getEyeY(), horse.getZ(), 6, 0.2, 0.1, 0.2, 0.05);
			horse.heal(4.0F);
		} else if (trough != null && level.getRandom().nextInt(8) == 0) {
			level.playSound(null, trough, SoundEvents.GENERIC_DRINK.value(), SoundSource.NEUTRAL, 0.6F, 0.8F);
		}
	}

	/** To be led out to the stone. */
	private static void out(Job job, long now) {
		job.phase = Phase.OUT;
		job.since = now;
	}

	/** To be led home at the day's end (or left in the plot, with no stable). */
	private static void home(ServerLevel level, Faction f, Mills.Site site, Job job, long now) {
		job.phase = Stables.has(level.getServer(), f) ? Phase.BACK : Phase.HOME;
		job.since = now;
		if (job.phase == Phase.HOME) {
			drop(level, job);
		}
	}

	/** Where the horse lives: a stall at the stable, else by the hay in the mill's plot. */
	private static BlockPos home(ServerLevel level, Faction f, Mills.Site site) {
		Works.Built stable = Stables.stableNear(level.getServer(), f, site.stone());
		if (stable != null) {
			return Stables.stall(level, stable, f);
		}
		BlockPos hay = near(level, site, Blocks.HAY_BLOCK);
		return hay != null ? Construction.standable(level, hay, 2) : site.foot();
	}

	/**
	 * The horse led toward {@code to}: its leader walks to it and puts a rope on, then walks there with it. Near the stone it
	 * knows its own way; with no leader, or one that can't get there, it walks itself. True once it's within {@code reach}.
	 */
	private static boolean lead(ServerLevel level, Faction f, Mills.Site site, AbstractHorse horse, Job job, BlockPos to, double reach, long now) {
		Vec3 at = Vec3.atBottomCenterOf(to);
		if (horse.distanceToSqr(at) <= reach * reach) {
			return true;
		}
		boolean ownWay = horse.distanceToSqr(Vec3.atCenterOf(site.stone())) <= OWN_WAY * OWN_WAY && to.equals(site.stone());
		PathfinderMob leader = ownWay ? null : leader(level, f, site, job);
		if (leader == null || now - job.since > Courses.travel(horse, to) * 2L) {
			// (no one to lead it, or it's taking too long: it knows the way)
			unrope(horse, job);
			drop(level, job);
			if (horse.getNavigation().isDone() || level.getServer().getTickCount() % 100 == 0) {
				horse.getNavigation().moveTo(at.x, at.y, at.z, 0.9);
			}
			return false;
		}
		LEADING.put(leader.getUUID(), f.id());
		job.leader = leader.getUUID();
		if (!job.roped) {
			if (leader.distanceTo(horse) > ROPE) {
				Courses.keep(leader, horse.blockPosition(), 0.55F, 1);
				return false;
			}
			if (horse.isLeashed()) {
				horse.removeLeash();
			}
			horse.setLeashedTo(leader, true);
			job.roped = true;
			leader.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			level.playSound(null, horse.getX(), horse.getY(), horse.getZ(), SoundEvents.LEAD_TIED, SoundSource.NEUTRAL, 0.8F, 1.0F);
			if (leader instanceof Villager v) {
				say(level, v, to.equals(site.stone()) ? "out" : "home");
			}
		}
		if (!horse.isLeashed()) {
			// (the rope came off)
			job.roped = false;
			return false;
		}
		Courses.keep(leader, to, 0.5F, 1);
		if (horse.distanceTo(leader) > 3.0F && horse.getNavigation().isDone()) {
			horse.getNavigation().moveTo(leader, 1.0);
		}
		return false;
	}

	/** The rope off the horse (no lead dropped: it's the leader's). */
	private static void unrope(AbstractHorse horse, Job job) {
		if (job.roped && horse.isLeashed()) {
			horse.removeLeash();
		}
		job.roped = false;
	}

	/** Its leader's let go to their own work. */
	private static void drop(ServerLevel level, Job job) {
		if (job.leader != null) {
			LEADING.remove(job.leader);
			Entity e = level.getEntity(job.leader);
			if (e instanceof PathfinderMob m) {
				m.getNavigation().stop();
			}
		}
		job.leader = null;
	}

	/** Who leads the horse: the leader already on it, the stablehand (where it lives at the stable), else the miller. */
	private static @Nullable PathfinderMob leader(ServerLevel level, Faction f, Mills.Site site, Job job) {
		if (job.leader != null && level.getEntity(job.leader) instanceof PathfinderMob m && m.isAlive() && free(m)) {
			return m;
		}
		Works.Built stable = Stables.stableNear(level.getServer(), f, site.stone());
		if (stable != null) {
			List<Worker> hands = Workers.near(level, new AABB(Stables.middle(stable)).inflate(Economy.POPULATION_RANGE),
				w -> w.role() == Folk.STABLEHAND && w.factionId() == f.id() && w.mob().isAlive() && free(w.mob()));
			if (!hands.isEmpty()) {
				return hands.getFirst().mob();
			}
		}
		Villager miller = Millers.miller(level, f);
		return miller != null && free(miller) ? miller : null;
	}

	/** A leader near the mill to say something (the stablehand or the miller), or null. */
	private static @Nullable Villager leaderNear(ServerLevel level, Faction f, Mills.Site site) {
		Villager miller = Millers.miller(level, f);
		return miller != null && miller.distanceToSqr(Vec3.atCenterOf(site.stone())) <= SPEECH_RANGE * SPEECH_RANGE ? miller : null;
	}

	private static boolean free(PathfinderMob m) {
		return !m.isSleeping() && !Downed.isDowned(m) && m.getTarget() == null && m.hurtTime == 0 && !(m instanceof Villager v && Attention.held(v));
	}

	/** The block nearest the stone in its plot. */
	private static @Nullable BlockPos near(ServerLevel level, Mills.Site site, net.minecraft.world.level.block.Block block) {
		BlockPos best = null;
		for (BlockPos p : BlockPos.betweenClosed(site.stone().offset(-Mills.MID, -1, -Mills.MID), site.stone().offset(Mills.MID, 1, Mills.MID))) {
			if (level.getBlockState(p).is(block) && (best == null || p.distSqr(site.stone()) < best.distSqr(site.stone()))) {
				best = p.immutable();
			}
		}
		return best;
	}

	/** The town's first horse mill. */
	private static Mills.@Nullable Site horseMill(ServerLevel level, Faction f) {
		for (Mills.Site s : Mills.of(level, f)) {
			if (!s.powered()) {
				return s;
			}
		}
		return null;
	}

	/** The town's horse (alive and about), or null. */
	private static @Nullable AbstractHorse townHorse(ServerLevel level, Faction f, Job job) {
		if (job.horse != null && level.getEntity(job.horse) instanceof AbstractHorse h && h.isAlive() && !h.isRemoved()) {
			return h;
		}
		List<AbstractHorse> found = level.getEntitiesOfClass(AbstractHorse.class, new AABB(f.seat()).inflate(Economy.POPULATION_RANGE * 1.5),
			h -> h.isAlive() && h.entityTags().contains(OF + f.id()));
		job.horse = found.isEmpty() ? null : found.getFirst().getUUID();
		return found.isEmpty() ? null : found.getFirst();
	}

	// ---- (h3) buying one ----------------------------------------------------------------------------------------------------

	/** The price of a draft horse (in the treasury's units). */
	static int price() {
		return Stables.BREED_PRICE[Breed.DRAFT.ordinal()];
	}

	/** Whether {@code f} would buy a mill horse: it has a horse mill and no horse for it, and the money. */
	private static boolean wants(ServerLevel level, Faction f) {
		if (!Mills.farming(level, f) || horseMill(level, f) == null || f.treasury() < price()) {
			return false;
		}
		Job job = JOBS.computeIfAbsent(f.id(), id -> new Job());
		return townHorse(level, f, job) == null;
	}

	/** (h3) From its own stable: a draft horse by a stall, paid from the treasury. */
	private static void buyFromStable(ServerLevel level, Faction f) {
		Works.Built stable = Stables.stables(level.getServer(), f).stream().findFirst().orElse(null);
		if (stable == null || !wants(level, f) || !level.isPositionEntityTicking(Stables.middle(stable))) {
			return;
		}
		AbstractHorse horse = bought(level, f, Stables.stall(level, stable, f));
		if (horse != null) {
			List<Worker> hands = Workers.near(level, new AABB(Stables.middle(stable)).inflate(24.0),
				w -> w.role() == Folk.STABLEHAND && w.factionId() == f.id());
			Entity speaker = hands.isEmpty() ? Millers.miller(level, f) : hands.getFirst().mob();
			if (speaker != null) {
				Speech.say(level, speaker, Component.translatable("millers.jaymoskingdoms.horse.bought." + level.getRandom().nextInt(LINES)), Speech.WHITE, SPEECH_RANGE);
			}
		}
	}

	/** (h3) A caravan come to {@code f}, at {@code at}: one of its horses sold to the town, if it wants one. */
	static void caravanCame(ServerLevel level, @Nullable Faction f, BlockPos at) {
		if (f == null || !level.isPositionEntityTicking(at) || !wants(level, f)) {
			return;
		}
		AbstractHorse horse = bought(level, f, Construction.standable(level, at, 4));
		if (horse != null) {
			level.playSound(null, at, SoundEvents.HORSE_AMBIENT, SoundSource.NEUTRAL, 1.0F, 0.9F);
		}
	}

	private static @Nullable AbstractHorse bought(ServerLevel level, Faction f, BlockPos at) {
		AbstractHorse horse = Equestrian.create(level, Breed.DRAFT, at, EntitySpawnReason.SPAWN_ITEM_USE);
		if (horse == null) {
			return null;
		}
		horse.setTamed(true);
		horse.setPersistenceRequired();
		horse.addTag(TAG);
		horse.addTag(OF + f.id());
		level.addFreshEntity(horse);
		Factions.update(level.getServer(), f.id(), x -> x.withTreasury(Math.max(0L, x.treasury() - price())));
		Job job = JOBS.computeIfAbsent(f.id(), id -> new Job());
		job.horse = horse.getUUID();
		job.phase = Phase.HOME;
		level.playSound(null, at, SoundEvents.HORSE_AMBIENT, SoundSource.NEUTRAL, 1.0F, 1.0F);
		JaymosKingdoms.LOGGER.debug("{} bought a draft horse for its mill", f.name());
		return horse;
	}

	// ---- (h4) your horse lent ---------------------------------------------------------------------------------------------------

	/** A player's horse on the town's bar earns its owner flour (or a coin) for the grinding it does. */
	private static void lent(ServerLevel level, Faction f, Mills.Site site, BlockEntity stone, Job job) {
		UUID tied = KitchenMills.worker(stone);
		// (a lent horse let go from this stone, or gone, earns no more)
		LENT.keySet().removeIf(id -> !(level.getEntity(id) instanceof AbstractHorse h) || !id.equals(tied)
			&& h.distanceToSqr(Vec3.atCenterOf(site.stone())) < 400.0);
		if (tied == null || tied.equals(job.horse) || !(level.getEntity(tied) instanceof AbstractHorse horse) || is(horse)) {
			return;
		}
		var ref = horse.getOwnerReference();
		if (ref == null) {
			return;
		}
		Lend lend = LENT.computeIfAbsent(tied, id -> new Lend(ref.getUUID()));
		if (Mills.input(level, site).isEmpty()) {
			return;
		}
		lend.worked += EVERY;
		if (lend.worked < LEND_PAY) {
			return;
		}
		ServerPlayer owner = level.getServer().getPlayerList().getPlayer(lend.owner);
		Item flour = KitchenCompat.item("flour");
		boolean near = owner != null && owner.level() == level && owner.distanceToSqr(horse) <= PAY_NEAR * PAY_NEAR;
		if (flour != null && Storage.loaded(level, f) && Storage.count(level, f, flour) > 0) {
			ItemStack pay = Storage.take(level, f, flour, 1);
			lend.worked -= LEND_PAY;
			if (near) {
				if (!owner.getInventory().add(pay)) {
					owner.spawnAtLocation(level, pay);
				}
				Villager miller = Millers.miller(level, f);
				if (miller != null && miller.distanceToSqr(owner) <= SPEECH_RANGE * SPEECH_RANGE) {
					say(level, miller, "lend");
				}
			} else {
				Millers.owe(level, f, lend.owner, pay.getCount());
			}
		} else if (owner != null && f.treasury() > 0) {
			// (no flour to spare: a coin, out of the treasury)
			lend.worked -= LEND_PAY;
			Factions.update(level.getServer(), f.id(), x -> x.withTreasury(Math.max(0L, x.treasury() - 1L)));
			Money.pay(owner, f, Money.worth(1));
		}
	}

	private static void say(ServerLevel level, Villager v, String kind) {
		Speech.say(level, v, Component.translatable("millers.jaymoskingdoms.horse." + kind + "." + level.getRandom().nextInt(LINES)), Speech.WHITE, SPEECH_RANGE);
	}
}
