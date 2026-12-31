package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.fight.tactics.Formations;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-11-30, a clip of guards trickling out at a pillager fort): "they kept getting stuck and did not move as a
 * unit. instead going one by one." MCA's guards each see a foe up to 48 blocks off and walk straight at it. Here the
 * guards of one side going for the same far foes are a band: they gather on their leader ({@link Ranks#leads}, else the
 * one nearest the middle of them), then go in line with him; he stops for those who fall behind. One who can't keep up
 * for {@link #PATIENCE} is left to come on alone, so nobody waits for ever. A band smaller than {@link #FEW} going at
 * {@link #MANY} foes or more calls idle guards near to it.
 *
 * <p>The band breaks ranks at once when it meets its foe ({@link #CONTACT}), is hit, or the foe is on someone who is no
 * guard. Anyone following a player, in a player's ranks, in a war party, or at something else is left alone.
 * The orders are carried by MCA's own approach to a foe (SortieApproachMixin, McaArcherSortieMixin).
 */
public final class Sorties {
	static final int EVERY = 10;
	/** Guards this near a player are looked at; a band's guards are this near its first, their foes this near his foe (blocks). */
	static final double AROUND = 96.0, BAND = 32.0, SAME_FOE = 24.0;
	/** This near its foe the band fights as it likes. */
	static final double CONTACT = 10.0;
	/** Gathered within this of the leader they set off; one farther than the second stops them (blocks). */
	static final double GATHERED = 5.0, STRUNG_OUT = 9.0;
	/** The wait for those behind, and how long one left behind is not waited for again (ticks). */
	static final int PATIENCE = 200, LEFT = 400;
	/** A band under this going at this many foes calls others within {@link #BAND}. */
	static final int FEW = 3, MANY = 3;
	static final double SPACING = 1.6, AHEAD = 2.0, MANY_RANGE = 12.0;
	static final float PACE = 0.85F;
	/** What a drop too deep to step back up costs a person's path, so a ditch is walked round where there's a way. */
	static final float DITCH = 6.0F;

	/** Where one of a band is to be; {@code at} null: where they stand. */
	private record Order(@Nullable Vec3 at, LivingEntity foe, long until) {
	}

	private static final Map<UUID, Order> ORDERS = new HashMap<>();
	/** Since when a leader has waited; until when one left behind isn't waited for. */
	private static final Map<UUID, Long> WAITING = new HashMap<>(), BEHIND = new HashMap<>();

	private Sorties() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Sorties::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ORDERS.clear();
			WAITING.clear();
			BEHIND.clear();
		});
	}

	// ---- carrying the orders ------------------------------------------------------------------------------------------

	/** In place of {@code m}'s own walk at its foe: true if its band's order was carried out. */
	public static boolean approach(Mob m) {
		Order o = ORDERS.get(m.getUUID());
		if (o == null || m.level().getGameTime() > o.until() || Comrades.target(m) != o.foe()) {
			return false;
		}
		if (o.at() == null) {
			m.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		} else {
			m.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(o.at(), PACE, 1));
		}
		m.getLookControl().setLookAt(o.foe());
		return true;
	}

	/** Whether {@code m} is under a band's order just now (so it isn't stuck, only keeping with the rest: {@link Detours}). */
	public static boolean ordered(Mob m) {
		Order o = ORDERS.get(m.getUUID());
		return o != null && m.level().getGameTime() <= o.until();
	}

	/** A person's path counts a drop of two or more dear ({@link #DITCH}); from WalkNodeEvaluatorMixin. */
	public static void ditches(Mob m, Node[] next, int count, Node from) {
		if (!(m instanceof Villager) && !(m instanceof Folk)) {
			return;
		}
		for (int i = 0; i < count; i++) {
			if (next[i].y <= from.y - 2 && next[i].costMalus >= 0.0F) {
				next[i].costMalus = Math.max(next[i].costMalus, DITCH);
			}
		}
	}

	// ---- the bands ----------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (!McaCompat.LOADED || server.getTickCount() % EVERY != 0) {
			return;
		}
		for (ServerLevel level : server.getAllLevels()) {
			if (!level.players().isEmpty()) {
				tick(level);
			}
		}
		long now = server.overworld().getGameTime();
		ORDERS.values().removeIf(o -> now > o.until());
		BEHIND.values().removeIf(t -> now > t);
		WAITING.values().removeIf(t -> now - t > PATIENCE * 2L);
	}

	private static void tick(ServerLevel level) {
		long now = level.getGameTime();
		Set<Mob> seen = new HashSet<>();
		Map<String, List<Villager>> sides = new HashMap<>();
		for (ServerPlayer p : level.players()) {
			for (Villager v : level.getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(AROUND), Sorties::guard)) {
				if (seen.add(v)) {
					sides.computeIfAbsent(Comrades.side(v), s -> new ArrayList<>()).add(v);
				}
			}
		}
		for (List<Villager> side : sides.values()) {
			List<Villager> idle = new ArrayList<>(), out = new ArrayList<>();
			for (Villager v : side) {
				(Comrades.target(v) == null ? idle : out).add(v);
			}
			while (!out.isEmpty()) {
				Villager first = out.removeFirst();
				LivingEntity foe = Comrades.target(first);
				List<Villager> band = new ArrayList<>(List.of(first));
				out.removeIf(v -> {
					boolean with = v.distanceToSqr(first) < BAND * BAND && Comrades.target(v).distanceToSqr(foe) < SAME_FOE * SAME_FOE;
					if (with) {
						band.add(v);
					}
					return with;
				});
				band(level, band, idle, now);
			}
		}
	}

	/** A settlement's own guard, on its feet and free to go out. */
	private static boolean guard(Villager v) {
		return v.isAlive() && McaCompat.isGuard(v) && !Downed.isDowned(v) && !v.isSleeping() && !v.isPassenger() && !v.isNoAi()
			&& McaCompat.following(v) == null && !v.hasAttached(Followers.ORDER) && !v.hasAttached(Ranks.RANK) && !Formations.inRanks(v)
			&& !WarParties.marching(v.getUUID()) && !Comrades.busy(v) && !Attention.held(v) && !Bloodshed.routed(v);
	}

	private static void band(ServerLevel level, List<Villager> band, List<Villager> idle, long now) {
		for (Villager v : band) {
			if (met(v)) {
				for (Villager each : band) {
					ORDERS.remove(each.getUUID());
					WAITING.remove(each.getUUID());
				}
				return;
			}
		}
		Villager first = band.getFirst();
		LivingEntity aim = Comrades.target(first);
		if (band.size() < FEW && foes(level, aim) >= MANY) {
			for (Villager v : List.copyOf(idle)) {
				if (band.size() < FEW && v.distanceToSqr(first) < BAND * BAND && v.getHealth() > v.getMaxHealth() * 0.5F) {
					Comrades.aim(v, aim);
					// (aim leaves alone one who's asleep or spares that foe: he isn't coming, and has no foe to lead the band at)
					if (Comrades.target(v) == aim) {
						idle.remove(v);
						band.add(v);
					}
				}
			}
		}
		band.removeIf(v -> {
			boolean behind = BEHIND.containsKey(v.getUUID());
			if (behind) {
				ORDERS.remove(v.getUUID());
			}
			return behind;
		});
		if (band.size() < 2) {
			band.forEach(v -> ORDERS.remove(v.getUUID()));
			return;
		}
		Villager lead = leader(band);
		LivingEntity foe = Comrades.target(lead);
		double near = WAITING.containsKey(lead.getUUID()) ? GATHERED : STRUNG_OUT;
		// (a long line reaches farther from its leader than a few guards do)
		near = Math.max(near, (band.size() / 2 + 2) * SPACING);
		List<Villager> far = new ArrayList<>();
		for (Villager v : band) {
			if (v != lead && v.distanceToSqr(lead) > near * near) {
				far.add(v);
			}
		}
		if (!far.isEmpty() && now - WAITING.computeIfAbsent(lead.getUUID(), id -> now) > PATIENCE) {
			// (they can't get here, or aren't coming: the rest go on, and they follow as they can)
			for (Villager v : far) {
				BEHIND.put(v.getUUID(), now + LEFT);
				ORDERS.remove(v.getUUID());
			}
			band.removeAll(far);
			far.clear();
		}
		long until = now + EVERY + 5;
		if (far.isEmpty()) {
			// (the leader walks at the foe by himself, the rest in line with him)
			WAITING.remove(lead.getUUID());
			ORDERS.remove(lead.getUUID());
		} else {
			ORDERS.put(lead.getUUID(), new Order(null, foe, until));
		}
		Vec3 ahead = Formations.facing(Formations.yawTo(lead.position(), foe.position()));
		Vec3 right = new Vec3(-ahead.z, 0.0, ahead.x);
		int i = 0;
		for (Villager v : band) {
			if (v == lead) {
				continue;
			}
			if (Comrades.target(v) != foe) {
				Comrades.aim(v, foe);
			}
			if (!far.isEmpty()) {
				ORDERS.put(v.getUUID(), new Order(far.contains(v) ? lead.position() : null, foe, until));
				continue;
			}
			Vec3 side = right.scale((i % 2 == 0 ? 1 : -1) * (i / 2 + 1) * SPACING);
			i++;
			BlockPos feet = Formations.standable(level, BlockPos.containing(lead.position().add(side).add(ahead.scale(AHEAD))));
			ORDERS.put(v.getUUID(), new Order(feet == null ? lead.position() : Vec3.atBottomCenterOf(feet), foe, until));
		}
	}

	/** {@code v} has met the foe, or there's no time to gather: it's near, it has hit him, or it's on someone who is no guard. */
	private static boolean met(Villager v) {
		LivingEntity foe = Comrades.target(v);
		LivingEntity theirs = foe instanceof Mob m ? Comrades.target(m) : null;
		return v.distanceToSqr(foe) < CONTACT * CONTACT || Comrades.justHurt(v) || theirs != null && !Downed.isGuard(theirs);
	}

	/** The one the others gather on: whoever is waiting already, else a leader by rank, else the one nearest the middle of them. */
	private static Villager leader(List<Villager> band) {
		Vec3 sum = Vec3.ZERO;
		for (Villager v : band) {
			sum = sum.add(v.position());
		}
		Vec3 middle = sum.scale(1.0 / band.size());
		Villager best = band.getFirst();
		double bestScore = Double.MAX_VALUE;
		for (Villager v : band) {
			double score = v.position().distanceToSqr(middle) - (WAITING.containsKey(v.getUUID()) ? 2.0E6 : 0.0) - (Ranks.leads(v) ? 1.0E6 : 0.0);
			if (score < bestScore) {
				bestScore = score;
				best = v;
			}
		}
		return best;
	}

	private static int foes(ServerLevel level, LivingEntity foe) {
		String side = Comrades.side(foe);
		return level.getEntitiesOfClass(Mob.class, foe.getBoundingBox().inflate(MANY_RANGE), m -> m.isAlive() && Comrades.side(m).equals(side)).size();
	}
}
