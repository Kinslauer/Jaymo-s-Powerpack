package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.night.vampires.Vampires;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.server.MinecraftServer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A child carried off by a player (Andy, 2026-12-16): Powers' F grab slings a village child over the shoulder
 * ({@code Carry#snatch}), as raiders carry off captives ({@link KidnapRaids}). The child cries out for help. Anyone of the
 * town's people near enough to hear it ({@link #HEAR_RANGE}, no need to see) makes it a kidnapping: the heaviest kind of crime
 * ({@link Theft.Crime#KIDNAP}), so the cry goes up, the realm turns on you and its guards come after you. Andy: "if noone is
 * around to hear, then nothing happen either".
 * <p>
 * Andy: "but they should notice the child is missing quickly and search". His picks: the town notices {@link #NOTICE_TICKS}
 * (about a minute) after the child is taken; its guards and the child's parents fan out from where it was taken in a widening
 * ring ({@link #RING_NEAR} to {@link #RING_FAR}), calling its name, for {@link #SEARCH_TICKS} (about five minutes), then give
 * up and grieve. A searcher who sees the child on someone's shoulder cries kidnapping ({@link Theft.Crime#KIDNAP}) and the
 * guards give chase; one who finds it set down somewhere takes it home, no crime. Searches aren't saved: a restart ends them.
 * <p>
 * Andy: "it should work in every type of village with children". Any world, any settlement: where a lawful realm holds the
 * town ({@link Theft#lawAt}) it's the crime above; where none does (camps, havens and towns in other worlds, places no realm
 * claims), the folk who hear or see it don't go to any law, their fighters simply turn on you ({@link AlarmBells#turnOn}),
 * and the search is made by the fighters and parents near where the child was taken.
 * <p>
 * Andy: "those that can fly should take to the skies to serach", every searcher who can: a gifted villager whose power
 * flies ({@code Brawl.flyOver}) sweeps the ring {@link #SKY_HEIGHT} up, over a ring a half again as wide ({@link #SKY_REACH});
 * a vampire (at night, its bat form ready) flies as a bat to each spot ({@link Vampires#searchFlight}). From the air they see
 * the child from farther ({@link #SKY_SPOT_RANGE}).
 */
final class ChildSnatching {
	/** How far the child's cry carries to the town's people (blocks), and to everyone's ears ({@link Speech#say}). */
	static final double HEAR_RANGE = 16.0, CRY_RANGE = 24.0;

	/** The search: noticed this long after (ticks), lasting this long, its ring from near to far (blocks), how far guards are called from. */
	static final int NOTICE_TICKS = 1200, SEARCH_TICKS = 6000;
	static final double RING_NEAR = 8.0, RING_FAR = 48.0, CALLED_FROM = 64.0;
	/** A searcher picks a fresh spot this often (ticks), calls the child's name this often (ticks, on average), and sees it from this far (blocks). */
	static final int SPOT_EVERY = 100, CALL_EVERY = 160;
	static final double SPOT_RANGE = 16.0;
	/** Walk speeds: a villager's search, a folk's; the child back home (villager brain speed). */
	static final float SEARCH_SPEED = 0.6F, HOME_SPEED = 0.5F;
	static final double FOLK_SEARCH = 1.0;
	/** Fliers: how high over the ground they search (blocks), how much wider their ring is, how far they see from up there. */
	static final double SKY_HEIGHT = 12.0, SKY_REACH = 1.5, SKY_SPOT_RANGE = 32.0;
	/** A flier hovers at its spot this long unless called on again (ticks): a little over a search beat. */
	static final int SKY_HOLD = 30;
	/** Home: the child is back within this of where it was taken (blocks). */
	static final double HOME_RANGE = 10.0;

	/** No lawful realm holds the town the child was taken from. */
	static final int LAWLESS = -1;
	/** Without a realm, the town's fighters this near the cry (or the one who saw it) turn on you (blocks). */
	static final double RALLY_RANGE = 32.0;

	/** A child gone missing: which world, whose (realm, or {@link #LAWLESS}), where from, when, its name, and whether it's been cried already. */
	private static final class Missing {
		final UUID child;
		final ResourceKey<Level> world;
		final int faction;
		final BlockPos from;
		final long since;
		final Component name;
		boolean searching;
		/** The kidnapping is already cried (heard at the snatch, or seen since): no second crime for the same child. */
		boolean cried;
		/** Searchers and when each next picks a spot. */
		final Map<UUID, Long> next = new HashMap<>();
		/** Fliers up in the air, and the spot each hovers over. */
		final Map<UUID, Vec3> aloft = new HashMap<>();

		Missing(UUID child, ResourceKey<Level> world, int faction, BlockPos from, long since, Component name) {
			this.child = child;
			this.world = world;
			this.faction = faction;
			this.from = from;
			this.since = since;
			this.name = name;
		}
	}

	private static final Map<UUID, Missing> MISSING = new HashMap<>();

	private ChildSnatching() {
	}

	static void register() {
		PowersCompat.listen("com.jaymospowers.core.Carry", "SNATCHED_LISTENERS", (ServerPlayer carrier, Entity child) -> snatched(carrier, child));
		PowersCompat.listen("com.jaymospowers.core.Carry", "SET_DOWN_LISTENERS", (ServerPlayer carrier, Entity child) -> setDown(carrier, child));
		ServerTickEvents.END_SERVER_TICK.register(ChildSnatching::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> MISSING.clear());
	}

	private static void snatched(ServerPlayer player, Entity taken) {
		if (!(taken instanceof LivingEntity child) || !(child.level() instanceof ServerLevel level)) {
			return;
		}
		Speech.say(level, child, Component.translatable("speech.jaymoskingdoms.raid.kidnap_cry"), Speech.RED, CRY_RANGE);
		level.playSound(null, child.getX(), child.getY(), child.getZ(), SoundEvents.VILLAGER_HURT, SoundSource.NEUTRAL, 1.0F, 1.5F);
		Faction f = Theft.lawAt(level, child.blockPosition());
		List<LivingEntity> heard = hearers(level, f, player, child);
		// heard or not, the town will miss them (once: snatched again on the way, the search already under way goes on)
		Missing m = MISSING.computeIfAbsent(child.getUUID(),
			id -> new Missing(id, level.dimension(), f != null ? f.id() : LAWLESS, child.blockPosition(), level.getGameTime(), child.getName()));
		if (!heard.isEmpty() && !m.cried) {
			cry(level, f, player, heard);
			m.cried = true;
		}
	}

	/**
	 * {@code player} is known to have taken a child, by {@code witnesses}: the realm's kidnapping crime where one holds the town,
	 * else the fighters near the witnesses turn on them.
	 */
	private static void cry(ServerLevel level, @Nullable Faction f, ServerPlayer player, List<LivingEntity> witnesses) {
		if (f != null) {
			Theft.commit(player, level, f, Theft.Crime.KIDNAP, null, false, witnesses);
			return;
		}
		for (LivingEntity w : witnesses) {
			for (Mob fighter : level.getEntitiesOfClass(Mob.class, w.getBoundingBox().inflate(RALLY_RANGE),
				e -> e.isAlive() && !e.isBaby() && !e.isSleeping() && fighter(e) && Comrades.target(e) == null)) {
				AlarmBells.turnOn(fighter, player);
			}
		}
	}

	/** A town's fighter: its guards and archers, armed folk, and golems not built by a player. */
	private static boolean fighter(LivingEntity e) {
		return Downed.isGuard(e) && !Downed.isDowned(e) || e instanceof Folk folk && folk.combatant() || e instanceof IronGolem g && !g.isPlayerCreated();
	}

	/**
	 * A snatched child set down by {@code player} (Andy: "if they see you set the kid down its the same kidnapping crime"):
	 * anyone of the town who sees you do it cries kidnapping, as if they'd heard the child taken.
	 */
	private static void setDown(ServerPlayer player, Entity taken) {
		Missing m = MISSING.get(taken.getUUID());
		if (m == null || m.cried || !(taken.level() instanceof ServerLevel level)) {
			return;
		}
		Faction f = m.faction == LAWLESS ? null : Factions.get(level.getServer(), m.faction);
		if (m.faction != LAWLESS && (f == null || f.fallen())) {
			return;
		}
		List<LivingEntity> seen;
		if (f != null) {
			seen = Theft.crimeWitnesses(level, f, player);
		} else {
			// no realm: any grown townsfolk near enough to see it, who can
			seen = hearers(level, null, player, (LivingEntity)taken);
			seen.removeIf(e -> !e.hasLineOfSight(player));
		}
		seen.remove(taken);
		seen.removeIf(LivingEntity::isBaby);
		if (!seen.isEmpty()) {
			m.cried = true;
			cry(level, f, player, seen);
		}
	}

	// ---- the search ---------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (MISSING.isEmpty() || server.getTickCount() % 10 != 0) {
			return;
		}
		for (Iterator<Missing> it = MISSING.values().iterator(); it.hasNext();) {
			Missing m = it.next();
			ServerLevel level = server.getLevel(m.world);
			if (level == null || step(level, m, level.getGameTime())) {
				it.remove();
			}
		}
	}

	/** One beat of {@code m}'s search; true once it's over. */
	private static boolean step(ServerLevel level, Missing m, long now) {
		Faction f = m.faction == LAWLESS ? null : Factions.get(level.getServer(), m.faction);
		Entity found = level.getEntity(m.child);
		LivingEntity child = found instanceof LivingEntity l && l.isAlive() ? l : null;
		boolean carried = child != null && PowersCompat.isCarried(child);
		if (m.faction != LAWLESS && (f == null || f.fallen())) {
			return true;
		}
		if (child != null && !carried && child.blockPosition().closerThan(m.from, HOME_RANGE)) {
			// home again (set down near, or got away and ran back): nobody need look
			if (m.searching) {
				say(level, nearestSearcher(level, m, child), "found_home", m.name);
			}
			return true;
		}
		if (!m.searching) {
			if (now - m.since < NOTICE_TICKS) {
				return false;
			}
			m.searching = true;
			LivingEntity crier = nearestSearcher(level, m, null);
			say(level, crier, "noticed", m.name);
		}
		if (now - m.since >= NOTICE_TICKS + SEARCH_TICKS) {
			// given up: they grieve
			say(level, nearestSearcher(level, m, null), "give_up", m.name);
			return true;
		}
		List<LivingEntity> searchers = searchers(level, m);
		double share = Math.min(1.0, (now - m.since - NOTICE_TICKS) / (double)SEARCH_TICKS);
		for (LivingEntity s : searchers) {
			double sees = s instanceof Mob mob && (PowersCompat.canFly(mob) || Vampires.kind(mob) != null) && !s.onGround() ? SKY_SPOT_RANGE : SPOT_RANGE;
			if (child != null && s.distanceTo(child) <= sees && s.hasLineOfSight(child)) {
				return foundBy(level, f, m, s, child, carried);
			}
			walk(level, m, s, share, now);
			if (level.getRandom().nextInt(CALL_EVERY / 10) == 0) {
				say(level, s, "call", m.name);
			}
		}
		return false;
	}

	/** Searcher {@code s} sees the child: on someone's shoulder, it's a kidnapping; set down somewhere, they take it home. */
	private static boolean foundBy(ServerLevel level, @Nullable Faction f, Missing m, LivingEntity s, LivingEntity child, boolean carried) {
		if (carried) {
			ServerPlayer carrier = null;
			for (ServerPlayer p : level.players()) {
				if (p.distanceToSqr(child) <= 9.0 && (carrier == null || p.distanceToSqr(child) < carrier.distanceToSqr(child))) {
					carrier = p;
				}
			}
			if (carrier != null) {
				if (!m.cried) {
					m.cried = true;
					cry(level, f, carrier, List.of(s));
				}
				return true;
			}
			// carried off by someone not a player (a raider's own kidnap is KidnapRaids'): keep looking
			return false;
		}
		say(level, s, "found", m.name);
		if (child instanceof Villager v) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, m.from, HOME_SPEED, 2);
		} else if (child instanceof PathfinderMob pm) {
			pm.getNavigation().moveTo(m.from.getX() + 0.5, m.from.getY(), m.from.getZ() + 0.5, FOLK_SEARCH);
		}
		return true;
	}

	/** {@code s} walks to a fresh spot on the search's ring, which widens from {@link #RING_NEAR} to {@link #RING_FAR} as time goes. */
	private static void walk(ServerLevel level, Missing m, LivingEntity s, double share, long now) {
		Long next = m.next.get(s.getUUID());
		Vec3 aloft = m.aloft.get(s.getUUID());
		if (next != null && next > now) {
			if (aloft != null && s instanceof Mob mob) {
				// (still up there: keep it aloft till its next spot)
				PowersCompat.flyOver(mob, aloft, SKY_HOLD);
			}
			return;
		}
		boolean flier = s instanceof Mob mob && PowersCompat.canFly(mob);
		boolean bat = !flier && s instanceof PathfinderMob && Vampires.kind(s) != null;
		if (flier || bat) {
			double r = (RING_NEAR + (RING_FAR - RING_NEAR) * share) * SKY_REACH * (0.7 + 0.3 * level.getRandom().nextDouble());
			double angle = level.getRandom().nextDouble() * Math.PI * 2.0;
			int x = m.from.getX() + (int)Math.floor(Math.cos(angle) * r), z = m.from.getZ() + (int)Math.floor(Math.sin(angle) * r);
			if (Loaded.made(level, x, z)) {
				BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, m.from.getY(), z));
				Vec3 spot = Vec3.atBottomCenterOf(ground);
				boolean up = flier ? PowersCompat.flyOver((Mob)s, spot.add(0.0, SKY_HEIGHT, 0.0), SKY_HOLD)
					: Vampires.searchFlight(level, (PathfinderMob)s, spot);
				if (up) {
					m.next.put(s.getUUID(), now + SPOT_EVERY + level.getRandom().nextInt(40));
					if (flier) {
						m.aloft.put(s.getUUID(), spot.add(0.0, SKY_HEIGHT, 0.0));
					}
					return;
				}
			}
			// (can't go up just now: searches on foot)
			m.aloft.remove(s.getUUID());
		}
		m.next.put(s.getUUID(), now + SPOT_EVERY + level.getRandom().nextInt(40));
		double r = RING_NEAR + (RING_FAR - RING_NEAR) * share * (0.7 + 0.3 * level.getRandom().nextDouble());
		double angle = level.getRandom().nextDouble() * Math.PI * 2.0;
		int x = m.from.getX() + (int)Math.floor(Math.cos(angle) * r), z = m.from.getZ() + (int)Math.floor(Math.sin(angle) * r);
		if (!Loaded.made(level, x, z)) {
			return;
		}
		BlockPos spot = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, m.from.getY(), z));
		if (s instanceof Villager v) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, spot, SEARCH_SPEED, 2);
		} else if (s instanceof PathfinderMob pm && pm.getTarget() == null) {
			pm.getNavigation().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, FOLK_SEARCH);
		}
	}

	/** Who looks: the town's fighters within {@link #CALLED_FROM} of where the child was taken, and its parents, awake and not fighting. */
	private static List<LivingEntity> searchers(ServerLevel level, Missing m) {
		List<UUID> parents = new ArrayList<>();
		Entity child = level.getEntity(m.child);
		if (child != null) {
			parents.addAll(McaCompat.parents(child));
		}
		List<LivingEntity> out = new ArrayList<>();
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(m.from).inflate(CALLED_FROM),
			e -> e.isAlive() && !e.isBaby() && !e.isSleeping())) {
			if (e instanceof Mob mob && Comrades.target(mob) != null) {
				continue;
			}
			boolean parent = parents.contains(e.getUUID());
			boolean guard = fighter(e) && !(e instanceof IronGolem) && ours(level, m, e);
			if (parent || guard) {
				out.add(e);
			}
		}
		return out;
	}

	private static boolean ours(ServerLevel level, Missing m, LivingEntity e) {
		if (m.faction == LAWLESS) {
			// no realm: whoever lives there, unless they're some realm's own
			return Theft.lawAt(level, e.blockPosition()) == null;
		}
		if (e instanceof Folk folk) {
			return folk.factionId() == m.faction;
		}
		Faction theirs = Theft.lawAt(level, e.blockPosition());
		return theirs != null && theirs.id() == m.faction;
	}

	/** The searcher nearest the child (or where it was taken), else any grown villager of the town there; null if none. */
	private static @Nullable LivingEntity nearestSearcher(ServerLevel level, Missing m, @Nullable LivingEntity child) {
		List<LivingEntity> searchers = searchers(level, m);
		BlockPos at = child != null ? child.blockPosition() : m.from;
		LivingEntity best = null;
		for (LivingEntity s : searchers) {
			if (best == null || s.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(at)) < best.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(at))) {
				best = s;
			}
		}
		if (best == null) {
			best = level.getEntitiesOfClass(Villager.class, new net.minecraft.world.phys.AABB(m.from).inflate(RING_NEAR * 2.0),
				v -> v.isAlive() && !v.isBaby() && !v.isSleeping() && ours(level, m, v)).stream().findAny().orElse(null);
		}
		return best;
	}

	private static void say(ServerLevel level, @Nullable LivingEntity who, String what, Component name) {
		if (who == null) {
			return;
		}
		Speech.say(level, who, Component.translatable("speech.jaymoskingdoms.missing_child." + what + "." + level.getRandom().nextInt(2), name),
			what.equals("give_up") ? Speech.WHITE : Speech.YELLOW, CRY_RANGE);
	}

	/**
	 * The town's people awake within {@link #HEAR_RANGE} of the child: its folk, villagers (not other children), its golems. Nearest
	 * first. With no realm ({@code f} null), any of them there who aren't some lawful realm's.
	 */
	static List<LivingEntity> hearers(ServerLevel level, @Nullable Faction f, ServerPlayer player, LivingEntity child) {
		List<LivingEntity> out = new ArrayList<>();
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, child.getBoundingBox().inflate(HEAR_RANGE), LivingEntity::isAlive)) {
			if (e == child || e == player || e.isSleeping() || e.isBaby() || e.distanceTo(child) > HEAR_RANGE) {
				continue;
			}
			boolean ours = e instanceof Folk folk ? f == null || folk.factionId() == f.id() : e instanceof Villager || e instanceof IronGolem g && !g.isPlayerCreated();
			if (!ours) {
				continue;
			}
			Faction theirs = Theft.lawAt(level, e.blockPosition());
			if (f == null ? theirs != null : (e instanceof Villager || e instanceof IronGolem) && (theirs == null || theirs.id() != f.id())) {
				continue;
			}
			out.add(e);
		}
		out.sort((a, b) -> Double.compare(a.distanceToSqr(child), b.distanceToSqr(child)));
		return out;
	}
}
