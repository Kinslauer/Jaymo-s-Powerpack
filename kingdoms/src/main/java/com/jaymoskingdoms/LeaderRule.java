package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.UpperHand;
import com.jaymoskingdoms.monsters.burrow.BurrowImp;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The leader rule of the small bands of the wild and of the goblin villages (Hunter's Road 5, row C3): a band with its big one
 * among it fights better, and a band whose big one falls runs. The big one of a pack of burrow-imps is the imp warrior
 * ({@link BurrowImp}), and of a goblin village's goblins its king ({@link Goblins#KING}).
 * <ul>
 * <li><b>Rally</b>: while the leader is alive and fighting within {@link #BAND} of one of its band, that one has the upper hand
 * ({@link UpperHand}) on whoever it strikes: its blows land harder. The leader's rally is its shout and show
 * ({@link #rally}), every {@link #RALLY_GAP} ticks of a fight.</li>
 * <li><b>Rout</b>: when the leader falls, every one of its band within {@link #BAND} drops its quarrel and runs from the spot
 * for {@link #ROUT_TICKS}; an imp does it with its own run ({@code flee}). It can be rallied again by a leader still standing.</li>
 * </ul>
 * This is the same idea as {@link BandLeaders}' orders for the folk who think and shout; this one is for the ones who do not.
 */
public final class LeaderRule {
	// ---- tuning ----
	/** A band is the leader's own within this (blocks); a leader rallies no oftener than this (ticks). */
	public static final double BAND = 16.0;
	public static final int RALLY_GAP = 160;
	/** How long a routed one runs (ticks), how far it tries to get from the spot where its leader fell (blocks), how fast. */
	public static final int ROUT_TICKS = 160;
	static final double ROUT_DISTANCE = 18.0, ROUT_SPEED = 1.35;
	/** How often a routed one is looked at (ticks). */
	static final int EVERY = 10;
	/** A goblin king in a fight near a player is looked for this often (ticks), within this reach of them (blocks). */
	static final int KING_LOOK = 40;
	static final double KING_REACH = 48.0;

	/** Who is running, until when (game time), and from where. */
	private static final Map<UUID, Long> ROUTED = new HashMap<>();
	private static final Map<UUID, Vec3> FROM = new HashMap<>();
	private static final Map<UUID, Long> RALLIED = new HashMap<>();

	private LeaderRule() {
	}

	static void register() {
		UpperHand.add((attacker, target) -> led(attacker) ? 1 : 0);
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity.level() instanceof ServerLevel level && group(entity) != 0 && leads(entity)) {
				rout(level, entity);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(LeaderRule::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ROUTED.clear();
			FROM.clear();
			RALLIED.clear();
		});
	}

	/** Which band {@code e} is of: 1 a goblin village's, 2 a burrow-imp pack, 0 none. */
	static int group(@Nullable Entity e) {
		if (e instanceof BurrowImp) {
			return 2;
		}
		return e instanceof LivingEntity living && Goblins.isGoblin(living) ? 1 : 0;
	}

	/** {@code e} is the big one of its band: an imp warrior or a goblin king. */
	public static boolean leads(@Nullable Entity e) {
		if (e instanceof BurrowImp imp) {
			return imp.warrior();
		}
		return e instanceof Worker w && w.role() == Goblins.KING;
	}

	/** The living leader within {@link #BAND} of {@code m}, of its own band, or null (a leader has none above it). */
	public static @Nullable LivingEntity leaderOf(LivingEntity m) {
		int mine = group(m);
		if (mine == 0 || leads(m)) {
			return null;
		}
		for (Mob l : m.level().getEntitiesOfClass(Mob.class, m.getBoundingBox().inflate(BAND), l -> l != m && l.isAlive() && group(l) == mine && leads(l))) {
			return l;
		}
		return null;
	}

	/** Whether {@code m} fights with its leader near and in the fight: the rally's edge. */
	public static boolean led(LivingEntity m) {
		if (!(m instanceof Mob mob) || mob.getTarget() == null || isRouted(m)) {
			return false;
		}
		LivingEntity leader = leaderOf(m);
		return leader instanceof Mob lm && lm.getTarget() != null;
	}

	public static boolean isRouted(LivingEntity m) {
		Long until = ROUTED.get(m.getUUID());
		return until != null && until > m.level().getGameTime();
	}

	/** {@code leader} shouts and shows its band the fight: now, if it has not lately. True if it did. */
	public static boolean rally(ServerLevel level, Mob leader) {
		long time = level.getGameTime();
		Long last = RALLIED.get(leader.getUUID());
		if (last != null && time - last < RALLY_GAP) {
			return false;
		}
		RALLIED.put(leader.getUUID(), time);
		level.playSound(null, leader.blockPosition(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 1.0F, leader instanceof BurrowImp ? 1.5F : 1.0F);
		level.sendParticles(ParticleTypes.ANGRY_VILLAGER, leader.getX(), leader.getY() + leader.getBbHeight() + 0.3, leader.getZ(), 4, 0.3, 0.2, 0.3, 0.0);
		if (leader instanceof BurrowImp imp) {
			imp.rallying();
		}
		return true;
	}

	/** {@code leader} fell: every one of its band near it runs. */
	private static void rout(ServerLevel level, LivingEntity leader) {
		int mine = group(leader);
		long until = level.getGameTime() + ROUT_TICKS;
		Vec3 spot = leader.position();
		for (Mob m : level.getEntitiesOfClass(Mob.class, leader.getBoundingBox().inflate(BAND), m -> m != leader && m.isAlive() && group(m) == mine && !leads(m))) {
			ROUTED.put(m.getUUID(), until);
			FROM.put(m.getUUID(), spot);
			m.setTarget(null);
			if (m instanceof BurrowImp imp) {
				imp.routed(true);
			}
		}
		RALLIED.remove(leader.getUUID());
	}

	/** The goblin kings in a fight rally; the routed run, and stop when it is over (an imp warrior rallies from its own goals). */
	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		if (server.getTickCount() % KING_LOOK == 0) {
			for (ServerLevel level : server.getAllLevels()) {
				for (net.minecraft.server.level.ServerPlayer player : level.players()) {
					for (Mob king : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(KING_REACH), k -> k.isAlive() && k instanceof Worker && leads(k))) {
						fighting(level, king);
					}
				}
			}
		}
		for (ServerLevel level : server.getAllLevels()) {
			if (ROUTED.isEmpty()) {
				break;
			}
			long time = level.getGameTime();
			for (Iterator<Map.Entry<UUID, Long>> it = ROUTED.entrySet().iterator(); it.hasNext();) {
				Map.Entry<UUID, Long> e = it.next();
				if (!(level.getEntity(e.getKey()) instanceof Mob m)) {
					if (e.getValue() <= time) {
						FROM.remove(e.getKey());
						it.remove();
					}
					continue;
				}
				if (!m.isAlive() || e.getValue() <= time) {
					if (m instanceof BurrowImp imp) {
						imp.routed(false);
					}
					FROM.remove(e.getKey());
					it.remove();
					continue;
				}
				m.setTarget(null);
				Vec3 from = FROM.get(e.getKey());
				if (from != null && m instanceof PathfinderMob pm && pm.getNavigation().isDone()) {
					Vec3 away = pm.position().subtract(from);
					away = away.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : away.normalize();
					pm.getNavigation().moveTo(pm.getX() + away.x * ROUT_DISTANCE, pm.getY(), pm.getZ() + away.z * ROUT_DISTANCE, ROUT_SPEED);
				}
			}
		}
	}

	/** Every leader of the level with a quarrel on rallies (looked at on the same beat). */
	public static void fighting(ServerLevel level, Mob leader) {
		if (leader.getTarget() != null && leads(leader)) {
			rally(level, leader);
		}
	}
}
