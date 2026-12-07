package com.jaymoskingdoms;

import com.jaymoskingdoms.forms.GuardDrills;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Extends {@link GuardDrills} with guard-to-guard barracks formation drills under a drill captain and explicit
 * day-watch / night-watch shift rosters so someone is always awake on patrol.
 */
public final class BarracksDrills {
	static final int EVERY = 20;
	static final double WATCHED = 88.0, HOSTILE_CHECK = 32.0;
	/** Scheduled barracks formation drill windows (morning & afternoon). */
	static final long DRILL_1_FROM = 2200L, DRILL_1_TO = 3800L;
	static final long DRILL_2_FROM = 7200L, DRILL_2_TO = 8600L;
	/** Night-watch shift hours (time of day). */
	static final long NIGHT_FROM = 12500L, NIGHT_TO = 23500L;
	static final int SQUAD_MAX = 4, COMMAND_EVERY = 100;
	static final double WALK_SPEED = 0.65, LINE_REACH = 2.0;

	private static final class Squad {
		final UUID captain;
		final List<UUID> members;
		final BlockPos yard;
		int step;
		long nextCommand;

		Squad(UUID captain, List<UUID> members, BlockPos yard, long now) {
			this.captain = captain;
			this.members = members;
			this.yard = yard;
			this.nextCommand = now + 60L;
		}
	}

	private static final Map<Integer, Squad> SQUADS = new HashMap<>();

	private BarracksDrills() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(BarracksDrills::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> SQUADS.clear());
	}

	/** Deterministic split: half of each town's guards serve Night Watch, half serve Day Watch. */
	public static boolean isNightWatch(Mob guard) {
		return (guard.getUUID().getLeastSignificantBits() & 1L) != 0L;
	}

	/** True when {@code guard} is currently on active watch shift for this time of day. */
	public static boolean isOnShift(ServerLevel level, Mob guard) {
		long tod = Royals.timeOfDay(level);
		boolean night = tod >= NIGHT_FROM && tod <= NIGHT_TO;
		return night == isNightWatch(guard);
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % EVERY != 0) {
			return;
		}
		long tod = Royals.timeOfDay(level);
		boolean drillTime = (tod >= DRILL_1_FROM && tod < DRILL_1_TO) || (tod >= DRILL_2_FROM && tod < DRILL_2_TO);
		boolean night = tod >= NIGHT_FROM && tod <= NIGHT_TO;
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || f.type() == FactionType.BARBARIAN || !level.isPositionEntityTicking(f.seat())) {
				SQUADS.remove(f.id());
				continue;
			}
			boolean calm = !Raids.raided(f.id()) && !Economy.underAttack(server, f)
				&& level.getEntitiesOfClass(Mob.class, new AABB(f.seat()).inflate(HOSTILE_CHECK),
					m -> m.isAlive() && m instanceof Enemy).isEmpty();
			List<PathfinderMob> guards = townGuards(level, f);
			// Explicit day/night watch shifts: keep on-shift night-watch guards awake and patrolling
			if (night && calm) {
				stepNightWatch(level, f, guards, now);
			}
			// Barracks formation drills under a captain
			Squad squad = SQUADS.get(f.id());
			if (!drillTime || !calm) {
				SQUADS.remove(f.id());
				continue;
			}
			if (squad == null) {
				tryFormSquad(level, f, guards, now);
			} else {
				stepSquad(level, f, squad, now);
			}
		}
	}

	private static List<PathfinderMob> townGuards(ServerLevel level, Faction f) {
		List<PathfinderMob> out = new ArrayList<>();
		for (PathfinderMob m : level.getEntitiesOfClass(PathfinderMob.class, new AABB(f.seat()).inflate(WATCHED),
			m -> m.isAlive() && Downed.isGuard(m) && !Downed.isDowned(m) && m.getTarget() == null
				&& !GuardDrills.busy(m.getUUID()))) {
			out.add(m);
		}
		return out;
	}

	private static void stepNightWatch(ServerLevel level, Faction f, List<PathfinderMob> guards, long now) {
		if (now % 100 != 0) {
			return;
		}
		BlockPos seat = f.seat();
		for (PathfinderMob g : guards) {
			if (!isNightWatch(g)) {
				continue;
			}
			if (g.isSleeping()) {
				g.stopSleeping();
			}
			if (g.getNavigation().isDone()) {
				double angle = ((now / 100.0) + (g.getUUID().hashCode() & 7)) * 0.85;
				int px = seat.getX() + (int)Math.round(Math.cos(angle) * 14.0);
				int pz = seat.getZ() + (int)Math.round(Math.sin(angle) * 14.0);
				BlockPos patrol = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(px, seat.getY(), pz));
				g.getNavigation().moveTo(patrol.getX() + 0.5, patrol.getY(), patrol.getZ() + 0.5, WALK_SPEED);
			}
		}
	}

	private static void tryFormSquad(ServerLevel level, Faction f, List<PathfinderMob> guards, long now) {
		if (guards.size() < 2) {
			return;
		}
		PathfinderMob captain = null;
		for (PathfinderMob g : guards) {
			if (GuardDrills.isVeteran(g)) {
				captain = g;
				break;
			}
		}
		if (captain == null) {
			captain = guards.getFirst();
		}
		List<UUID> members = new ArrayList<>();
		for (PathfinderMob g : guards) {
			if (g != captain && members.size() < SQUAD_MAX) {
				members.add(g.getUUID());
			}
		}
		if (members.isEmpty()) {
			return;
		}
		BlockPos yard = drillYard(level, f);
		SQUADS.put(f.id(), new Squad(captain.getUUID(), members, yard, now));
	}

	private static void stepSquad(ServerLevel level, Faction f, Squad squad, long now) {
		if (!(level.getEntity(squad.captain) instanceof PathfinderMob captain) || !captain.isAlive()
			|| Downed.isDowned(captain) || captain.getTarget() != null) {
			SQUADS.remove(f.id());
			return;
		}
		// Captain stands 3 blocks north of the yard facing the formation line
		BlockPos capSpot = squad.yard.north(3);
		Vec3 capAt = Vec3.atCenterOf(capSpot);
		if (captain.position().distanceToSqr(capAt) > LINE_REACH * LINE_REACH) {
			captain.getNavigation().moveTo(capAt.x, capAt.y, capAt.z, WALK_SPEED);
		} else {
			captain.getNavigation().stop();
			captain.getLookControl().setLookAt(squad.yard.getX() + 0.5, squad.yard.getY() + 1.4, squad.yard.getZ() + 0.5);
		}
		List<PathfinderMob> formed = new ArrayList<>();
		int n = squad.members.size();
		for (int i = 0; i < n; i++) {
			if (!(level.getEntity(squad.members.get(i)) instanceof PathfinderMob m) || !m.isAlive()
				|| Downed.isDowned(m) || m.getTarget() != null) {
				continue;
			}
			int offset = (i - n / 2) * 2;
			BlockPos slot = squad.yard.east(offset);
			Vec3 slotAt = Vec3.atCenterOf(slot);
			if (m.position().distanceToSqr(slotAt) > LINE_REACH * LINE_REACH) {
				m.getNavigation().moveTo(slotAt.x, slotAt.y, slotAt.z, WALK_SPEED);
			} else {
				m.getNavigation().stop();
				m.getLookControl().setLookAt(captain, 30.0F, 30.0F);
				formed.add(m);
			}
		}
		if (formed.isEmpty()) {
			return;
		}
		if (now >= squad.nextCommand) {
			squad.nextCommand = now + COMMAND_EVERY;
			int cmd = squad.step++ % 3;
			String key = cmd == 0 ? "speech.jaymoskingdoms.drill.form_up"
				: cmd == 1 ? "speech.jaymoskingdoms.drill.shields"
				: "speech.jaymoskingdoms.drill.strike";
			Speech.say(level, captain, Component.translatable(key), Speech.GOLD, 20.0);
			captain.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			for (PathfinderMob m : formed) {
				m.swing(cmd == 1 ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				if (cmd == 2) {
					level.sendParticles(Fx.spark(0xFFD070, 0.25F), m.getX(), m.getY() + 1.2, m.getZ(), 2, 0.2, 0.1, 0.2, 0.03);
				}
			}
			level.playSound(null, squad.yard, cmd == 1 ? SoundEvents.SHIELD_BLOCK.value() : SoundEvents.PLAYER_ATTACK_SWEEP,
				SoundSource.NEUTRAL, 0.55F, 1.0F);
		}
	}

	private static BlockPos drillYard(ServerLevel level, Faction f) {
		for (Works.Built b : Works.of(level.getServer(), f.id()).built()) {
			if (b.entry().equals("barracks") || b.entry().equals("training_hall")) {
				BlockPos mid = new BlockPos((b.min().getX() + b.max().getX()) / 2, b.min().getY(), (b.min().getZ() + b.max().getZ()) / 2);
				return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, mid);
			}
		}
		return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, f.seat().south(4));
	}
}
