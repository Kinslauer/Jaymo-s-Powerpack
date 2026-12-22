package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import com.jaymoskingdoms.WarData.War;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import com.jaymoskingdoms.sailing.Bombardment;
import org.jspecify.annotations.Nullable;

/**
 * A siege of a walled city (Andy's walled-city picks s1 and s2, 2026-12-22): the wall first, then the streets, then the
 * keep.
 * <ul>
 * <li><b>The wall.</b> The war party takes one stretch of a city wall the world raised ({@link CityWalls}) for its front:
 * of the stretches between two towers near the way it comes, the one whose face stands least high over the land outside.
 * Its engines batter the front ({@link SiegeTrain#drive}); every shot that lands near it ({@link #struck}) and every keg
 * its keg man sets under its foot ({@link Sappers}) counts, and after {@link #BREACH_HITS} the stretch has come down, a
 * third at a time, to a gap one can walk through. Its men heap earth before the front as they wait there ({@link #fill}):
 * the ditch filled, up out of any moat, and a ramp over the bank where the land outside lies low, so that ladders, the
 * tower and at last the breach can be got at ({@link CityWallPlan#assault}). Its rammers take the covered ram, or a log if their realm is poor, to the gate nearest the front: the
 * portcullis first, then the doors behind it ({@link #gateBlock}); each comes down whole after {@link #LEAF_BLOWS} blows
 * of the covered ram. Its ladder men stand their ladders against the front, in any war ({@link #LADDER_MEN}), and a great
 * war's party pushes up a great tower as high as the wall ({@link SiegeTower#GREAT_TYPE}).</li>
 * <li><b>The streets.</b> The wall is the attackers' once the breach is open, the gate is down, or {@link #WALL_HELD} of
 * them are up on the wall or inside it: then those inside throw the nearest gate open ({@link CityGates#force}), and the
 * waves after go in, for the seat.</li>
 * <li><b>The keep.</b> It has fallen once {@link #KEEP_HELD} of them stand within {@link #KEEP_REACH} of the seat.</li>
 * </ul>
 * A city behind a wall holds out {@link #WAVES} waves, not five, and is sacked only once its keep has fallen: a party still
 * outside the wall, or still in the streets, when its last wave is spent is beaten off ({@link Sieges#drive}). A realm that
 * has walled itself with rings of its own ({@link WalledTowns}) holds out as long, by the same rule: its wall is taken once
 * {@link #WALL_HELD} attackers are inside its ring. In memory, as the parties are.
 */
public final class CitySieges {
	/** Waves before a walled city falls. */
	static final int WAVES = 7;
	/** Shots that land this near the front's middle (blocks) batter it, and this many bring it down. */
	static final double BATTER_REACH = 7.0;
	static final int BREACH_HITS = 18;
	/** A keg gone up under the front counts as this many shots. */
	static final int KEG_HITS = 6;
	/** Half the width of the breach, and of the earth heaped before it (blocks). */
	static final double BREACH_HALF = CityWallPlan.SIEGE_HALF;
	/** The breach's sides stand this share higher than its middle at its edges. */
	static final double BREACH_SLOPE = CityWallPlan.SIEGE_BREACH_SLOPE;
	/** A soldier this near a column before the front heaps earth on it; at most this many columns at a time, this often (ticks). */
	static final double FILL_NEAR = 7.0;
	static final int FILL_HANDS = 3, FILL_EVERY = 20;
	/** At most this many blocks of earth go into one column, and this many columns already high enough are passed over a time. */
	static final int FILL_DEEPEST = 12, FILL_PASS = 24;
	/** Where the party rallies before the front: this far out from the wall's inner face. */
	static final double RALLY_OUT = CityWallPlan.SIEGE_RALLY_OUT;
	/** The wall is the attackers' with this many of them on it or inside; the keep with this many this near the seat (blocks). */
	static final int WALL_HELD = 3, KEEP_HELD = 2;
	static final double KEEP_REACH = 20.0;
	/** A party on the march has reached a walled city this far out from its wall's inner face (blocks). */
	static final double AT_WALL = CityWallPlan.BANK_OUT + 16.0;
	/** Ladders go up only a stretch of wall at least this high; ladder men in a walled city's siege; how near the front they look. */
	static final int LADDER_LOW = CityWallPlan.SIEGE_LADDER_LOW, LADDER_MEN = 4;
	static final double LADDER_NEAR = 14.0;
	/** The walls a great tower's platform meets (blocks high). */
	static final int TOWER_LOW = CityWallPlan.SIEGE_TOWER_LOW, TOWER_HIGH = CityWallPlan.SIEGE_TOWER_HIGH;
	/** Blows of the covered ram that bring down a gate's portcullis, or its doors. */
	static final int LEAF_BLOWS = 8, LEAF_BLOWS_DOORS = 5;
	/** A ring a realm raised round itself is held once this many blocks inside it. */
	static final double RING_IN = 3.0;

	/** How far a walled city's siege has got. */
	enum Stage {
		WALL, STREETS, KEEP
	}

	/** A party's siege of a walled city: its front and how the wall stands. */
	static final class Front {
		/** The city wall the world raised, or null for a ring the realm raised round itself ({@link #ring}). */
		final CityWalls.@Nullable Wall wall;
		final int ring;
		/** The front's spoke, and the gate nearest it (-1 with none). */
		final int spoke, gate;
		/** The way out from the city at the front (a unit). */
		final double ox, oz;
		/** The front's middle on the wall top, the berm at its foot (where one stands), where the party rallies before it. */
		final BlockPos top, foot, rally;
		Stage stage = Stage.WALL;
		/** Shots that have struck the front, and the thirds of it that have come down. */
		int hits, opened;
		/** Blows of the covered ram on the gate's portcullis and on its doors, and whether each has come down. */
		int barBlows, doorBlows;
		boolean barsDown, doorsDown;
		/**
		 * The ground the siege leaves at the front: the earth to heap before it, column by column from the outside in, and
		 * the breach (null for a realm's own ring); how many of the columns have been seen to; what the earth was put where.
		 */
		CityWallPlan.@Nullable Assault assault;
		int filled;
		final Map<Long, BlockState> fill = new HashMap<>();
		long fillAt;

		Front(CityWalls.@Nullable Wall wall, int ring, int spoke, int gate, double ox, double oz, BlockPos top, BlockPos foot, BlockPos rally) {
			this.wall = wall;
			this.ring = ring;
			this.spoke = spoke;
			this.gate = gate;
			this.ox = ox;
			this.oz = oz;
			this.top = top;
			this.foot = foot;
			this.rally = rally;
		}

		/** Whether the gate nearest the front has come down. */
		boolean gateDown() {
			return this.barsDown && this.doorsDown;
		}
	}

	private CitySieges() {
	}

	// ---- the start ---------------------------------------------------------------------------------------------------

	/**
	 * Whether {@code target}'s seat is known to stand behind a wall, as {@code party} musters against it: a city wall already
	 * found round it this run, or rings of its own (so its ladder men are picked out at the muster; otherwise at the siege).
	 */
	static boolean walledKnown(MinecraftServer server, Faction target) {
		return CityGates.known(target) || WalledTowns.walled(server, target);
	}

	/**
	 * {@code party}'s siege of {@code target}'s seat at {@code goal} begins: if a wall rings it, the front is chosen (facing
	 * {@code toward}, where the party is), the party rallies before it, and it gets its ladders (and its great tower).
	 */
	static void begin(ServerLevel level, WarParties.Party party, Faction from, Faction target, BlockPos goal, Vec3 toward) {
		CityWalls.Wall wall = CityGates.wall(level, target);
		if (wall != null) {
			party.city = front(level, wall, toward);
		} else if (WalledTowns.walled(level.getServer(), target)) {
			int ring = WalledTowns.radius(level, target);
			if (ring > 0) {
				double dx = toward.x - (goal.getX() + 0.5), dz = toward.z - (goal.getZ() + 0.5), len = Math.max(1.0, Math.sqrt(dx * dx + dz * dz));
				party.city = new Front(null, ring, 0, -1, dx / len, dz / len, goal, goal, party.rally != null ? party.rally : goal);
			}
		}
		Front front = party.city;
		if (front == null) {
			return;
		}
		if (front.wall != null) {
			party.rally = front.rally;
		}
		Escalade.forCity(level, party, from, front);
	}

	/**
	 * The front facing {@code toward}: the stretch between two towers near that way round the ring whose face stands least
	 * high over the land outside (the easiest to climb and to bring down), and the ground its siege will leave there.
	 */
	private static Front front(ServerLevel level, CityWalls.Wall wall, Vec3 toward) {
		CityWallPlan plan = wall.plan;
		// (land not loaded is taken to lie as the town's middle does)
		int guess = Loaded.made(level, plan.cx, plan.cz) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, plan.cx, plan.cz) : level.getSeaLevel() + 1;
		CityWallPlan.Heights land = (x, z) -> Loaded.made(level, x, z) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) : guess;
		int spoke = plan.frontSpoke(CityWallPlan.theta(toward.x - plan.cx, toward.z - plan.cz), land);
		double a = CityWallPlan.angle(spoke);
		double[] top = plan.out(spoke, CityWallPlan.THICK / 2.0), rally = plan.out(spoke, RALLY_OUT);
		CityWallPlan.Assault assault = plan.assault(spoke, BREACH_HALF, land);
		int[] foot = plan.foot(spoke);
		BlockPos footAt = new BlockPos(foot[0], assault.filled(foot[0], foot[1], land.standing(foot[0], foot[1])), foot[1]);
		int rx = (int)Math.floor(rally[0]), rz = (int)Math.floor(rally[1]);
		Front front = new Front(wall, 0, spoke, plan.nearestGate(spoke), Math.cos(a), Math.sin(a),
			BlockPos.containing(top[0], plan.top[spoke] + 1, top[1]), footAt, new BlockPos(rx, assault.filled(rx, rz, land.standing(rx, rz)), rz));
		front.assault = assault;
		return front;
	}

	// ---- the waves ---------------------------------------------------------------------------------------------------

	/** One step of {@code party}'s siege of the walled seat of {@code target} at {@code goal}, in a wave. */
	static void drive(ServerLevel level, WarParties.Party party, Faction from, Faction target, BlockPos goal, long now) {
		Front front = party.city;
		if (front == null) {
			return;
		}
		switch (front.stage) {
			case WALL -> {
				if (front.wall != null && now >= front.fillAt && level.getGameRules().get(GameRules.MOB_GRIEFING)) {
					front.fillAt = now + FILL_EVERY;
					fill(level, party, front);
				}
				if (front.opened >= 3 || front.gateDown() || held(level, party, front, goal) >= WALL_HELD) {
					wallTaken(level, party, from, target, goal, front);
				}
			}
			case STREETS -> {
				if (near(level, party, goal, KEEP_REACH) >= KEEP_HELD) {
					front.stage = Stage.KEEP;
					tell(level, party, target, Component.translatable("message.jaymoskingdoms.war.keep_reached", from.name(), target.name()));
				}
			}
			case KEEP -> {
			}
		}
	}

	/** The wall is the attackers': those inside throw the gate open, and the party goes in for the seat. */
	private static void wallTaken(ServerLevel level, WarParties.Party party, Faction from, Faction target, BlockPos goal, Front front) {
		front.stage = Stage.STREETS;
		if (front.wall != null && front.gate >= 0 && !front.gateDown()) {
			CityGates.force(level, target, front.gate);
		}
		party.rally = goal;
		for (UUID id : party.soldiers) {
			if (!party.holders.contains(id) && !party.crew.contains(id) && level.getEntity(id) instanceof PathfinderMob s) {
				s.setHomeTo(goal, WarParties.SIEGE_RADIUS);
			}
		}
		level.playSound(null, front.top, SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 3.0F, 1.2F);
		tell(level, party, target, Component.translatable("message.jaymoskingdoms.war.wall_taken", from.name(), target.name()));
	}

	/** Whether {@code party}, at its siege's end, never reached the keep it was set on: it's beaten off instead of sacking it. */
	static boolean held(WarParties.Party party) {
		return party.city != null && party.city.stage != Stage.KEEP;
	}

	private static void tell(ServerLevel level, WarParties.Party party, Faction target, Component message) {
		War war = party.war >= 0 ? WarData.war(level.getServer(), party.war) : null;
		if (war != null) {
			Banners.tell(level, target.seat(), war, message.copy().withStyle(ChatFormatting.RED));
		}
	}

	/** The siege is over: a gate its party threw open is theirs no more (one it broke stays broken). */
	static void end(ServerLevel level, WarParties.Party party) {
		Front front = party.city;
		if (front == null || front.wall == null || front.gate < 0) {
			return;
		}
		Faction target = party.target >= 0 ? Factions.get(level.getServer(), party.target) : null;
		if (target != null) {
			CityGates.unforce(level, target, front.gate);
		}
	}

	/** {@code party}'s soldiers fit to work: alive, up, theirs to send, not at another task or a fight. */
	private static boolean free(WarParties.Party party, PathfinderMob m) {
		return m.isAlive() && !Downed.isDowned(m) && !m.isPassenger() && !party.crew.contains(m.getUUID()) && !party.holders.contains(m.getUUID())
			&& Rulers.target(m) == null && !Sappers.busy(party, m) && !Escalade.busy(party, m);
	}

	/** How many of {@code party}'s soldiers are up on the wall or inside it. */
	private static int held(ServerLevel level, WarParties.Party party, Front front, BlockPos goal) {
		int n = 0;
		CityWallPlan.Cell c = new CityWallPlan.Cell();
		for (UUID id : party.soldiers) {
			if (!(level.getEntity(id) instanceof PathfinderMob m) || !m.isAlive() || Downed.isDowned(m)) {
				continue;
			}
			int x = m.getBlockX(), z = m.getBlockZ();
			if (front.wall == null) {
				double dx = x + 0.5 - goal.getX(), dz = z + 0.5 - goal.getZ();
				if (dx * dx + dz * dz < Mth.square(front.ring - RING_IN)) {
					n++;
				}
				continue;
			}
			CityWallPlan plan = front.wall.plan;
			if (plan.inside(x, z)) {
				n++;
			} else if (plan.classify(x, z, c)) {
				int up = switch (c.kind) {
					case CityWallPlan.C_BAND -> plan.top[c.spoke];
					case CityWallPlan.C_TOWER -> plan.towers[c.index * 7 + 5];
					case CityWallPlan.C_GATE -> plan.gateFloor(c.index) + CityWallPlan.HIGH - 1;
					default -> Integer.MAX_VALUE;
				};
				if (m.getBlockY() >= up) {
					n++;
				}
			}
		}
		return n;
	}

	/** How many of {@code party}'s soldiers are within {@code reach} of {@code goal}. */
	private static int near(ServerLevel level, WarParties.Party party, BlockPos goal, double reach) {
		int n = 0;
		Vec3 at = Vec3.atBottomCenterOf(goal);
		for (UUID id : party.soldiers) {
			if (level.getEntity(id) instanceof PathfinderMob m && m.isAlive() && !Downed.isDowned(m) && m.distanceToSqr(at) < reach * reach) {
				n++;
			}
		}
		return n;
	}

	/** On the march, {@code soldier} has reached the wall round {@code target}'s seat (if one rings it). */
	static boolean atWall(ServerLevel level, Faction target, Entity soldier) {
		CityWalls.Wall wall = CityGates.wall(level, target);
		return wall != null && wall.plan.offset(soldier.getBlockX(), soldier.getBlockZ()) < AT_WALL;
	}

	// ---- the ditch ---------------------------------------------------------------------------------------------------

	/**
	 * The soldiers waiting before the front heap earth there, a column each, from the outside in: the ditch filled up out of
	 * any water, and a ramp on over the bank where the land outside lies low, so it can be climbed to the wall's foot.
	 */
	private static void fill(ServerLevel level, WarParties.Party party, Front front) {
		int[] cols = front.assault.fill;
		if (front.filled * 3 >= cols.length) {
			return;
		}
		List<PathfinderMob> hands = new ArrayList<>();
		for (UUID id : party.soldiers) {
			if (level.getEntity(id) instanceof PathfinderMob m && m instanceof Worker && free(party, m)) {
				hands.add(m);
			}
		}
		BlockState earth = Blocks.COARSE_DIRT.defaultBlockState();
		for (int done = 0, passed = 0; done < FILL_HANDS && front.filled * 3 < cols.length && !hands.isEmpty() && passed < FILL_PASS;) {
			int x = cols[front.filled * 3], z = cols[front.filled * 3 + 1], stand = cols[front.filled * 3 + 2];
			if (!Loaded.made(level, x, z) || !open(level.getBlockState(new BlockPos(x, stand - 1, z)))) {
				// (high enough already)
				front.filled++;
				passed++;
				continue;
			}
			Vec3 at = new Vec3(x + 0.5, stand, z + 0.5);
			PathfinderMob by = null;
			for (PathfinderMob m : hands) {
				double dx = m.getX() - at.x, dz = m.getZ() - at.z;
				if (dx * dx + dz * dz < FILL_NEAR * FILL_NEAR) {
					by = m;
					break;
				}
			}
			if (by == null) {
				return;
			}
			hands.remove(by);
			front.filled++;
			done++;
			by.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			by.getLookControl().setLookAt(at);
			int bottom = stand - 1;
			while (bottom > stand - 1 - FILL_DEEPEST && open(level.getBlockState(new BlockPos(x, bottom - 1, z)))) {
				bottom--;
			}
			for (int y = bottom; y < stand; y++) {
				BlockPos p = new BlockPos(x, y, z);
				if (!open(level.getBlockState(p))) {
					continue;
				}
				// (anyone down in the ditch here climbs out on what's thrown in)
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(p), LivingEntity::isAlive)) {
					e.teleportTo(e.getX(), stand, e.getZ());
				}
				front.fill.putIfAbsent(p.asLong(), level.getBlockState(p));
				level.setBlock(p, earth, Block.UPDATE_ALL);
			}
			level.playSound(null, at.x, at.y, at.z, SoundEvents.GRAVEL_PLACE, SoundSource.HOSTILE, 1.0F, 0.8F);
		}
	}

	/** Air, water or what gives way, to be filled with earth. */
	private static boolean open(BlockState state) {
		return state.canBeReplaced() || state.is(Blocks.WATER);
	}

	// ---- battering the front -------------------------------------------------------------------------------------------

	/**
	 * (Bombardment) A shot came down at {@code at}, from {@code by}: if it was near the front of a walled city under siege,
	 * the front is battered.
	 */
	public static void struck(ServerLevel level, Vec3 at, @Nullable Entity by) {
		if (WarParties.active().isEmpty() || level != Factions.level(level.getServer())) {
			return;
		}
		for (WarParties.Party party : WarParties.active()) {
			Front front = party.city;
			if (front == null || front.wall == null || front.stage != Stage.WALL || party.phase != WarParties.Phase.SIEGE || front.opened >= 3) {
				continue;
			}
			double dx = at.x - (front.top.getX() + 0.5), dz = at.z - (front.top.getZ() + 0.5);
			if (dx * dx + dz * dz <= BATTER_REACH * BATTER_REACH) {
				batter(level, party, front, 1);
				return;
			}
		}
	}

	/** (Sappers) A keg went up at {@code at}, under the wall: if it was at the front, the front is battered. */
	static void kegged(ServerLevel level, WarParties.Party party, BlockPos at) {
		Front front = party.city;
		if (front != null && front.wall != null && front.stage == Stage.WALL && front.opened < 3
			&& Mth.square(at.getX() - front.foot.getX()) + Mth.square(at.getZ() - front.foot.getZ()) <= BATTER_REACH * BATTER_REACH) {
			batter(level, party, front, KEG_HITS);
		}
	}

	/** Where a keg man digs in under the front, or null if he's at the keep's wall now. */
	static @Nullable BlockPos kegAt(WarParties.Party party) {
		Front front = party.city;
		return front != null && front.wall != null && front.stage == Stage.WALL && front.opened < 3 ? front.foot : null;
	}

	/** Where {@code party}'s engines throw: at its front, while the wall stands; else {@code seat}. */
	static BlockPos engineGoal(WarParties.Party party, BlockPos seat) {
		Front front = party.city;
		return front != null && front.wall != null && front.stage == Stage.WALL && front.opened < 3 ? front.top : seat;
	}

	/** The front takes {@code n} more hits: each third of {@link #BREACH_HITS} brings a third more of it down. */
	private static void batter(ServerLevel level, WarParties.Party party, Front front, int n) {
		front.hits += n;
		int third = Math.min(3, front.hits * 3 / BREACH_HITS);
		while (front.opened < third) {
			front.opened++;
			carve(level, party, front, front.opened);
		}
	}

	/**
	 * A third more of the front comes down ({@code k} of three): the gap reaches {@code k} thirds of the way from its top
	 * down to the ground outside, deepest in its middle. What it took is kept for the masons ({@link Sieges#broken}).
	 */
	private static void carve(ServerLevel level, WarParties.Party party, Front front, int k) {
		CityWallPlan plan = front.wall.plan;
		boolean[] any = {false};
		plan.breach(front.spoke, front.assault, k / 3.0, BREACH_HALF, BREACH_SLOPE, (x, y, z) -> {
			BlockPos p = new BlockPos(x, y, z);
			if (!Loaded.made(level, p)) {
				return;
			}
			BlockState state = level.getBlockState(p);
			if (state.isAir() || state.getDestroySpeed(level, p) < 0.0F || state.getBlock().getExplosionResistance() >= Bombardment.TOUGHEST) {
				return;
			}
			Sieges.broken(level, p, state);
			if (level.getRandom().nextFloat() < 0.15F) {
				level.destroyBlock(p, false);
			} else {
				level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			}
			any[0] = true;
		});
		if (any[0]) {
			level.playSound(null, front.top, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 3.0F, 0.6F);
			level.playSound(null, front.top, SoundEvents.STONE_BREAK, SoundSource.BLOCKS, 3.0F, 0.5F);
		}
	}

	// ---- the gate -------------------------------------------------------------------------------------------------------

	/**
	 * Where {@code party}'s rammers strike next at a walled city: the foot of the middle of the gate's portcullis, then of
	 * its doors; null once both are down, the wall is taken, or there's no city wall.
	 */
	static @Nullable BlockPos gateBlock(ServerLevel level, WarParties.Party party) {
		Front front = party.city;
		if (front == null || front.wall == null || front.gate < 0 || front.stage != Stage.WALL) {
			return null;
		}
		CityWallPlan plan = front.wall.plan;
		int floor = plan.gateFloor(front.gate);
		for (boolean doors : new boolean[] {false, true}) {
			if (doors ? front.doorsDown : front.barsDown) {
				continue;
			}
			int[] xz = plan.gateAt(front.gate, doors ? 1 : CityWallPlan.GATE_DEPTH - 2, 0);
			BlockPos p = new BlockPos(xz[0], floor + 1, xz[1]);
			if (level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir()) {
				// (standing open: nothing to break there)
				continue;
			}
			return p;
		}
		return null;
	}

	/** Whether {@code pos} is a block of the leaves of {@code party}'s front's gate. */
	static boolean leaf(WarParties.Party party, BlockPos pos) {
		return which(party, pos) >= 0;
	}

	/** Which leaf of the front's gate {@code pos} is in: 0 the portcullis, 1 the doors, -1 neither. */
	private static int which(WarParties.Party party, BlockPos pos) {
		Front front = party.city;
		if (front == null || front.wall == null || front.gate < 0) {
			return -1;
		}
		CityWallPlan plan = front.wall.plan;
		for (int l = 0; l < 2; l++) {
			int[] leaf = plan.gateLeaf(front.gate, l == 1);
			for (int i = 0; i < leaf.length; i += 3) {
				if (leaf[i] == pos.getX() && leaf[i + 1] == pos.getY() && leaf[i + 2] == pos.getZ()) {
					return l;
				}
			}
		}
		return -1;
	}

	/**
	 * (CoveredRam) A blow of a war party's covered ram on {@code pos}: if it's a leaf of a besieged city's gate, the blow
	 * counts toward bringing the whole leaf down (if {@code count}: one blow a swing, however many of its blocks it meets),
	 * and true (it's not battered block by block).
	 */
	static boolean rammed(ServerLevel level, BlockPos pos, @Nullable LivingEntity by, boolean count) {
		for (WarParties.Party party : WarParties.active()) {
			if (party.city == null || party.phase != WarParties.Phase.SIEGE || by == null || !party.soldiers.contains(by.getUUID())) {
				continue;
			}
			int l = which(party, pos);
			if (l < 0) {
				continue;
			}
			Front front = party.city;
			if (!count) {
				return true;
			}
			int blows = l == 0 ? ++front.barBlows : ++front.doorBlows;
			level.destroyBlockProgress(by.getId(), pos, Math.min(9, blows * 10 / (l == 0 ? LEAF_BLOWS : LEAF_BLOWS_DOORS)));
			if (blows >= (l == 0 ? LEAF_BLOWS : LEAF_BLOWS_DOORS)) {
				level.destroyBlockProgress(by.getId(), pos, -1);
				leafDown(level, party, l == 1);
			}
			return true;
		}
		return false;
	}

	/** (Sappers) A rammer's log has broken through {@code pos}, a block of the front's gate: the whole leaf comes down. */
	static void beaten(ServerLevel level, WarParties.Party party, BlockPos pos) {
		int l = which(party, pos);
		if (l >= 0) {
			leafDown(level, party, l == 1);
		}
	}

	/** The front's gate's portcullis (or its doors) comes down whole, and the city's gate is broken ({@link CityGates#broken}). */
	private static void leafDown(ServerLevel level, WarParties.Party party, boolean doors) {
		Front front = party.city;
		if (doors) {
			front.doorsDown = true;
		} else {
			front.barsDown = true;
		}
		int[] leaf = front.wall.plan.gateLeaf(front.gate, doors);
		for (int i = 0; i < leaf.length; i += 3) {
			BlockPos p = new BlockPos(leaf[i], leaf[i + 1], leaf[i + 2]);
			if (!level.getBlockState(p).isAir()) {
				level.destroyBlock(p, false);
			}
		}
		int[] xz = front.wall.plan.gateAt(front.gate, doors ? 1 : CityWallPlan.GATE_DEPTH - 2, 0);
		BlockPos at = new BlockPos(xz[0], front.wall.plan.gateFloor(front.gate) + 2, xz[1]);
		level.playSound(null, at, doors ? SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR : SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 2.0F, 0.6F);
		Faction target = party.target >= 0 ? Factions.get(level.getServer(), party.target) : null;
		if (target != null) {
			CityGates.broken(level, target, front.gate);
		}
	}

	// ---- ladders and the tower ---------------------------------------------------------------------------------------------

	/** Where {@code party}'s ladders and tower go: the foot of its front, while the wall stands; else null (as anywhere). */
	static @Nullable BlockPos scaleAt(WarParties.Party party) {
		Front front = party.city;
		return front != null && front.wall != null && front.stage == Stage.WALL ? front.foot : null;
	}

	/** Whether the wall block {@code pos} is part of the wall round {@code target}'s seat (land it may not claim, but its own). */
	static boolean wallOf(ServerLevel level, Faction target, BlockPos pos) {
		CityWalls.Wall wall = CityGates.wall(level, target);
		if (wall == null) {
			return false;
		}
		CityWallPlan.Cell c = new CityWallPlan.Cell();
		return wall.plan.classify(pos.getX(), pos.getZ(), c)
			&& (c.kind == CityWallPlan.C_BAND || c.kind == CityWallPlan.C_TOWER || c.kind == CityWallPlan.C_GATE);
	}

	/** Whether {@code by} (a player or one of a war party's) may count {@code pos} another realm's to break. */
	static boolean othersWall(ServerLevel level, BlockPos pos, @Nullable Entity by) {
		Faction owner = CityGates.owner(level, pos);
		if (owner == null) {
			return false;
		}
		if (by instanceof Worker w) {
			return w.factionId() != owner.id();
		}
		if (by instanceof Player p) {
			Faction own = Factions.of(level.getServer(), p.getUUID());
			return own == null || own.id() != owner.id();
		}
		return true;
	}
}
