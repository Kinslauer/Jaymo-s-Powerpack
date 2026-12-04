package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.5.12) Villagers (MCA's too) are afraid of monsters, as they are of fire ({@link Firefighting}): one that sees an
 * enderman, a zombie, a skeleton, a creeper, a spider or any other monster nearby runs, home to its bed if that's
 * near and away from the monster, else simply away; some grown ones fetch the nearest child first and take it along.
 * They stay hidden a while after the monster's gone. A raider or a barbarian counts as a monster too.
 * <p>Andy (2026-11-14), at a barbarian camp at night: "barbarians were running screaming from mobs? i can understand
 * someone timid but they were all doing it". Not everyone runs ({@link #standsFirm}): whoever keeps a post or is already
 * in a fight ({@link BlastFright#standsGround}), and the people of a camp (barbarians, orcs, goblins, pirates), who
 * aren't village folk, unless they're timid. Nor does anyone take fright at their own side's people.
 * <p>Andy (2026-12-01), a village burning with skeletons in it and nobody hurrying: "these NPCS need to act primarily out
 * of self preservation, or their family if they have one". The frightened sprint ({@link Emergencies#hurry}); fright
 * spreads, so whoever sees a neighbour within {@link #SPREAD} run from something runs from it too (once removed: word
 * heard second-hand isn't passed on again); and a parent with their own child near goes for that child first, always,
 * before running ({@link #ownChild}).
 */
public final class Frights {
	/** How often villagers look about them (ticks); how close a monster frightens them; how close to a seat they're watched. */
	static final int EVERY = 10;
	static final double FRIGHT = 16.0, WATCHED = 96.0;
	/** How near a neighbour running scared must be (and in sight) for the fright to pass on; how near one's own child must be to go for it. */
	static final double SPREAD = 10.0, OWN_CHILD = 24.0;
	/** How far they run; how near home must be to run there; how long they keep hiding (ticks). */
	static final int RUN = 14, HOME_NEAR = 40;
	static final long HIDE_TICKS = 200L;
	/** The share of grown villagers who take a child along, and their pace; the pace of one only going in out of the night. */
	static final float TAKE_CHILD = 0.35F, SPEED = 0.85F, WALK = 0.5F;

	/**
	 * Where it runs, with which child, until when, and at what pace. {@code cover}: it's only going in out of the rain or
	 * the night ({@link #cover}), not frightened: Jade says it's going home or sheltering, and a monster that turns up
	 * frightens it at once. {@code from}: what it's running from (null if nowhere in particular), and {@code heard}: it only
	 * caught the fright from a neighbour, so doesn't pass it on.
	 */
	private record Fright(BlockPos to, @Nullable UUID child, long until, boolean cover, float speed, @Nullable Vec3 from, boolean heard) {
		Fright(BlockPos to, @Nullable UUID child, long until) {
			this(to, child, until, false, SPEED, null, false);
		}

		Fright(BlockPos to, @Nullable UUID child, long until, Vec3 from) {
			this(to, child, until, false, SPEED, from, false);
		}
	}

	private static final Map<UUID, Fright> FRIGHTS = new HashMap<>();

	private Frights() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Frights::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> FRIGHTS.clear());
	}

	/** (0.5.21) It's running from a monster, or hiding from one (or going in out of the rain or the night: {@link #cover}). */
	static boolean afraid(UUID villager) {
		return FRIGHTS.containsKey(villager);
	}

	/** It's frightened: running from a monster, a blast, a twister or a war party, not only going in out of the weather. */
	static boolean scared(UUID villager) {
		Fright f = FRIGHTS.get(villager);
		return f != null && !f.cover();
	}

	/** It's let go of whatever it was running from or hiding from: the danger's past ({@link StormCellars}, coming up after a tornado). */
	static void calm(UUID villager) {
		FRIGHTS.remove(villager);
	}

	/** Where it's going in out of the rain or the night ({@link #cover}); null if it isn't, or is frightened instead. */
	static @Nullable BlockPos covering(UUID villager) {
		Fright f = FRIGHTS.get(villager);
		return f != null && f.cover() ? f.to() : null;
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % EVERY != 0) {
			return;
		}
		FRIGHTS.values().removeIf(f -> f.until() < now);
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || !level.isPositionEntityTicking(f.seat())) {
				continue;
			}
			for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(WATCHED), v -> v.isAlive() && !Vampires.exposed(v))) {
				if (standsFirm(server, v)) {
					FRIGHTS.remove(v.getUUID());
					continue;
				}
				LivingEntity monster = monster(level, v, f);
				Fright fright = FRIGHTS.get(v.getUUID());
				if (monster != null) {
					if (fright == null || fright.cover()) {
						// (0.6.11) a symbiote, a shade, an alien: they cry out what it is
						Oddities.cry(level, v, monster, f);
					}
					// (one only going in out of the night takes fright at once, and runs from it, not on to where it was going)
					if (fright == null || fright.cover() || fright.heard() || fright.until() - now < HIDE_TICKS / 2) {
						fright = frighten(level, v, monster.position(), now, false);
					}
				} else if (fright == null || fright.cover()) {
					// a neighbour running from something: run from it too
					Vec3 from = caught(level, v);
					if (from != null) {
						fright = frighten(level, v, from, now, true);
					}
				}
				if (fright != null) {
					flee(level, v, fright);
				}
			}
		}
	}

	/** What a neighbour of {@code v}'s within {@link #SPREAD}, in sight, is running from (not word they only heard); null if none is. */
	private static @Nullable Vec3 caught(ServerLevel level, Villager v) {
		for (Villager n : level.getEntitiesOfClass(Villager.class, v.getBoundingBox().inflate(SPREAD), n -> n != v && n.isAlive())) {
			Fright f = FRIGHTS.get(n.getUUID());
			if (f != null && !f.cover() && !f.heard() && f.from() != null && n.distanceToSqr(v) < SPREAD * SPREAD && v.hasLineOfSight(n)) {
				return f.from();
			}
		}
		return null;
	}

	/** {@code v} doesn't run from monsters: it keeps a post or is fighting, or it's one of a camp's people and not timid. */
	static boolean standsFirm(MinecraftServer server, Villager v) {
		if (Bloodshed.routed(v)) {
			// (a guard whose band broke runs with the rest)
			return false;
		}
		if (NobleTyrants.levied(v)) {
			// (Andy's noble tyrant, q21) one of his last levy holds the gate
			return true;
		}
		if (BlastFright.standsGround(v) || Temperaments.fearless(v) && !NobleTyrants.shelters(v)) {
			// ((q21) under his law the women and children shelter, however brave)
			// (a guard, or one of the brave: TakeCover has the brave go at the monster)
			return true;
		}
		if (!(v instanceof Worker w) || w.factionId() < 0 || Temperaments.runs(v)) {
			return false;
		}
		Faction own = Factions.get(server, w.factionId());
		return own != null && own.is(FactionType.BARBARIAN);
	}

	/**
	 * The nearest monster it can see, close enough to frighten it; null if none. (0.6.4) A player changed into one of
	 * the Xeno-Band's aliens counts, unless {@code f}'s people saw them change ({@link Aliens}); (0.6.11) so does one in
	 * the symbiote's suit or walking as a shade, and a mob the symbiote has taken ({@link Oddities#monstrous}); (0.7.10) and a Z Fighter
	 * with a tail out, unless they have explained it to {@code v} ({@link Tails}).
	 */
	static @Nullable LivingEntity monster(ServerLevel level, Villager v, Faction f) {
		LivingEntity best = null;
		// ((0.7.186) the brave hardly at all, the timid from farther: Temperaments)
		double range = Temperaments.frightRange(v, FRIGHT);
		double bestD = range * range;
		for (LivingEntity m : level.getEntitiesOfClass(LivingEntity.class, v.getBoundingBox().inflate(range),
			m -> m != v && m.isAlive() && !sameSide(v, m) && (m instanceof Mob mob && (frightful(mob) || Oddities.monstrous(mob))
				|| m instanceof ServerPlayer p && (Aliens.feared(p, f.id()) || Tails.feared(p, v))))) {
			double d = m.distanceToSqr(v);
			if (d < bestD && v.hasLineOfSight(m)) {
				bestD = d;
				best = m;
			}
		}
		return best;
	}

	/** {@code m} is one of {@code v}'s own faction's people (a camp's raiders don't frighten its crew). */
	private static boolean sameSide(Villager v, LivingEntity m) {
		// (and a sellsword or creature its camp keeps: CampBeasts)
		return v instanceof Worker a && m instanceof Worker b && a.factionId() >= 0 && a.factionId() == b.factionId() || CampBeasts.spares(v, m);
	}

	static boolean frightful(Mob m) {
		if (m instanceof Folk folk) {
			return Assault.attacker(folk) || folk.role() == Folk.BARBARIAN || folk.role() == Folk.CHIEF || Orcs.isOrc(folk);
		}
		if (Orcs.isOrc(m) || m instanceof Worker w && w.role() == Folk.CHIEF) {
			// (0.7.292) a camp's orc, an MCA villager now; (0.7.293) a barbarian chief
			return true;
		}
		// (Andy, 2026-11-23: "running from large animals") and whatever has just hurt someone, a beast as much as a
		// monster, and the big beasts on sight (Bloodshed)
		return m instanceof Enemy && !(m instanceof PatronChampion) || Vampires.exposed(m) || Bloodshed.attacker(m) || Bloodshed.feared(m);
	}

	/** (0.6.11) Something came down at {@code at} (a meteor, a star): it runs from the spot and hides a while. */
	public static void scare(ServerLevel level, Villager v, Vec3 at) {
		long now = level.getGameTime();
		if (!scared(v.getUUID())) {
			level.playSound(null, v.blockPosition(), SoundEvents.VILLAGER_HURT, SoundSource.NEUTRAL, 0.6F, 1.3F);
		}
		Fright fright = new Fright(away(level, v, at), null, now + HIDE_TICKS, at);
		FRIGHTS.put(v.getUUID(), fright);
		flee(level, v, fright);
	}

	/**
	 * (0.7.576) A blast went off at {@code at} (Andy: "all villager mobs and non guards should react by running away if
	 * they hear explosions (within 40 blocks)"): every villager within {@link BlastFright#HEAR} of it (the brave from
	 * nearer, the timid from farther: {@link Temperaments#frightRange}) runs from the spot and hides a while, unless it
	 * stands its ground ({@link BlastFright#standsGround}).
	 */
	static void blast(ServerLevel level, Vec3 at) {
		long now = level.getGameTime();
		double most = BlastFright.HEAR * 1.5;
		for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(at, at).inflate(most), Villager::isAlive)) {
			double range = Temperaments.frightRange(v, BlastFright.HEAR);
			if (v.distanceToSqr(at) > range * range || BlastFright.standsGround(v)) {
				continue;
			}
			Fright had = FRIGHTS.get(v.getUUID());
			if (had == null || had.cover()) {
				level.playSound(null, v.blockPosition(), SoundEvents.VILLAGER_HURT, SoundSource.NEUTRAL, 0.6F, 1.3F);
			}
			Fright fright = new Fright(away(level, v, at), had != null ? had.child() : null,
				Math.max(had != null ? had.until() : 0L, now + Temperaments.hideTicks(v, HIDE_TICKS)), at);
			FRIGHTS.put(v.getUUID(), fright);
			flee(level, v, fright);
		}
	}

	/** (0.7.65) It hides at {@code to} (its home) until {@code until}, as from a monster: a war party is coming ({@link WarAlert}). */
	static void shelter(ServerLevel level, Villager v, BlockPos to, long until) {
		Fright had = FRIGHTS.get(v.getUUID());
		if (had != null && !had.cover() && had.until() >= until) {
			return;
		}
		Fright fright = new Fright(had != null && !had.cover() ? had.to() : to, had != null ? had.child() : null, until);
		FRIGHTS.put(v.getUUID(), fright);
		flee(level, v, fright);
	}

	/**
	 * It runs for cover at {@code to} and stays there until {@code until}: a tornado bearing down ({@code Tornadoes}).
	 * Unlike {@link #shelter} the place is always the new one (whatever it was running from before, this is worse), and a
	 * child it was taking along still comes too.
	 */
	public static void takeCover(ServerLevel level, Villager v, BlockPos to, long until) {
		Fright had = FRIGHTS.get(v.getUUID());
		if (had == null || had.cover()) {
			level.playSound(null, v.blockPosition(), SoundEvents.VILLAGER_HURT, SoundSource.NEUTRAL, 0.6F, 1.3F);
		}
		Fright fright = new Fright(to, had != null ? had.child() : null, Math.max(until, had != null ? had.until() : 0L));
		FRIGHTS.put(v.getUUID(), fright);
		flee(level, v, fright);
	}

	/**
	 * Andy (2026-11-27): a villager going in at night showed "Running scared" with its activity "rest", and nothing near it.
	 * It goes in out of the rain or the night ({@link TakeCover}) to {@code to}, and stays in until {@code until}. It isn't
	 * frightened: at night it walks ({@link #WALK}), in the rain it hurries ({@code hurry}), it doesn't cry out, and Jade
	 * says it's going home or sheltering ({@link NpcTasks}). A real fright it's already in stands; a monster that turns up
	 * frightens it at once ({@link #tick}).
	 */
	static void cover(ServerLevel level, Villager v, BlockPos to, long until, boolean hurry) {
		Fright had = FRIGHTS.get(v.getUUID());
		if (had != null && (!had.cover() || had.until() >= until)) {
			return;
		}
		Fright fright = new Fright(had != null ? had.to() : to, had != null ? had.child() : null, until, true, hurry ? SPEED : WALK, null, false);
		FRIGHTS.put(v.getUUID(), fright);
		flee(level, v, fright);
	}

	/**
	 * It takes fright from something at {@code from}: where it'll run (home if that's near and not toward it, else away),
	 * and with which child: its own if one is near (always), else now and then the nearest. {@code heard}: it caught the
	 * fright from a neighbour.
	 */
	private static Fright frighten(ServerLevel level, Villager v, Vec3 from, long now, boolean heard) {
		BlockPos to = away(level, v, from);
		BlockPos danger = BlockPos.containing(from);
		Optional<GlobalPos> home = v.getBrain().getMemoryInternal(MemoryModuleType.HOME);
		if (home == null) {
			home = Optional.empty();
		}
		if (home.isPresent() && home.get().dimension() == level.dimension() && home.get().pos().closerThan(v.blockPosition(), HOME_NEAR)
			&& home.get().pos().distSqr(danger) > v.blockPosition().distSqr(danger)) {
			to = home.get().pos();
		}
		UUID child = null;
		if (!v.isBaby()) {
			Villager own = ownChild(level, v);
			if (own != null) {
				child = own.getUUID();
			} else if (level.getRandom().nextFloat() < TAKE_CHILD) {
				Villager c = level.getEntitiesOfClass(Villager.class, v.getBoundingBox().inflate(FRIGHT), x -> x.isAlive() && x.isBaby()).stream()
					.min((a, b) -> Double.compare(a.distanceToSqr(v), b.distanceToSqr(v))).orElse(null);
				child = c == null ? null : c.getUUID();
			}
		}
		if (!scared(v.getUUID())) {
			level.playSound(null, v.blockPosition(), SoundEvents.VILLAGER_HURT, SoundSource.NEUTRAL, 0.6F, 1.3F);
		}
		Fright fright = new Fright(to, child, now + Temperaments.hideTicks(v, HIDE_TICKS), false, SPEED, from, heard);
		FRIGHTS.put(v.getUUID(), fright);
		return fright;
	}

	/** {@code v}'s own child (MCA's family tree) within {@link #OWN_CHILD}, the nearest; null if none (or without MCA). */
	static @Nullable Villager ownChild(ServerLevel level, Villager v) {
		if (v.isBaby()) {
			return null;
		}
		UUID id = v.getUUID();
		Villager best = null;
		double bestD = OWN_CHILD * OWN_CHILD;
		for (Villager c : level.getEntitiesOfClass(Villager.class, v.getBoundingBox().inflate(OWN_CHILD), x -> x.isAlive() && x.isBaby() && !Downed.isDowned(x))) {
			double d = c.distanceToSqr(v);
			if (d < bestD && McaCompat.parents(c).contains(id)) {
				bestD = d;
				best = c;
			}
		}
		return best;
	}

	private static void flee(ServerLevel level, Villager v, Fright fright) {
		if (!fright.cover()) {
			// running for its life: it sprints (and so does the child it takes)
			Emergencies.hurry(v);
		}
		if (fright.child() != null && level.getEntity(fright.child()) instanceof Villager c && c.isAlive()) {
			if (!fright.cover()) {
				Emergencies.hurry(c);
			}
			if (v.distanceToSqr(c) > 4.0) {
				BehaviorUtils.setWalkAndLookTargetMemories(v, new EntityTracker(c, false), fright.speed(), 1);
				return;
			}
			BehaviorUtils.setWalkAndLookTargetMemories(c, fright.to(), fright.speed(), 1);
		}
		BehaviorUtils.setWalkAndLookTargetMemories(v, fright.to(), fright.speed(), 1);
	}

	/** A spot on the ground {@link #RUN} blocks from {@code monster}, the way {@code v} already is from it. */
	static BlockPos away(ServerLevel level, Villager v, Vec3 monster) {
		Vec3 off = v.position().subtract(monster).multiply(1.0, 0.0, 1.0);
		if (off.lengthSqr() < 1.0E-3) {
			off = new Vec3(1.0, 0.0, 0.0);
		}
		Vec3 to = v.position().add(off.normalize().scale(RUN));
		int x = (int)Math.floor(to.x), z = (int)Math.floor(to.z);
		// (0.7.84) on the ground about its own height, not the roof over it (running at a roof, they piled up in the
		// nooks under it, and then were shut in: ShutIn)
		BlockPos ground = Construction.standable(level, new BlockPos(x, v.getBlockY(), z), 3);
		if (Math.abs(ground.getY() - v.getBlockY()) <= ShutIn.DROP) {
			return ground;
		}
		return new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
	}
}
