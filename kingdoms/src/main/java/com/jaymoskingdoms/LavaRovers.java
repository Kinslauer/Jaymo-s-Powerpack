package com.jaymoskingdoms;

import com.jaymoskingdoms.sailing.Crew;
import com.jaymoskingdoms.sailing.Deck;
import com.jaymoskingdoms.sailing.Fleet;
import com.jaymoskingdoms.sailing.LavaSea;
import com.jaymoskingdoms.sailing.Ship;
import com.jaymoskingdoms.sailing.Ships;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.monster.piglin.PiglinAi;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The piglins' lava ships (Andy: "the ships should sail the lava sea"): crimson sloops and smacks out of the piglin castle,
 * cruising the lava round it. They leave anyone wearing gold alone, as piglins do; whoever isn't, they run down under
 * sail and fire on, aboard a ship or ashore. One has the wheel, one each gun, the rest the deck
 * (no brutes among them: a brute goes for anyone, gold or not).
 */
public final class LavaRovers {
	/** Her crew's flag, by which {@link Corsairs} hands her helm over to us. */
	static final String FLAG = "piglin";
	/** How far a lookout sees, how far from home a chase goes, and how far out they cruise (blocks). */
	private static final double SIGHT = 72.0, LEASH = 140.0, CRUISE = 80.0;
	/** Open lava wanted round a waypoint (blocks each way), and how many places are tried for one. */
	private static final int ROOM = 7, TRIES = 8;
	/** Hands about the deck of a sloop, and of a smack (which has no guns). */
	private static final int SLOOP_HANDS = 2, SMACK_HANDS = 4;
	/** A magazine lasts them this long out of a fight before it's made up again (ticks). */
	private static final int RESTOCK = 2400;

	private LavaRovers() {
	}

	static boolean is(Crew crew) {
		return FLAG.equals(crew.flag);
	}

	/** A ship of theirs built and manned on the lava at {@code lava}, bow toward {@code bow}: null if there's no room for her. */
	public static @Nullable Ship launch(ServerLevel level, boolean guns, BlockPos lava, Direction bow, BlockPos home) {
		Crew crew = new Crew(Crew.Side.PIRATE, -1, "the piglins", home);
		crew.flag = FLAG;
		Fleet.Look look = new Fleet.Look(Blocks.CRIMSON_PLANKS, Blocks.CRIMSON_FENCE, Blocks.WARPED_FENCE,
			Fleet.block("black_wool"), Fleet.block("yellow_wool"));
		Ship ship = Fleet.launch(level, guns ? Fleet.Rig.SLOOP : Fleet.Rig.SMACK, look, lava, bow, crew);
		if (ship == null) {
			return null;
		}
		Fleet.Stations stations = Fleet.stations(ship);
		if (stations.helm() != null && hand(level, ship, EntityTypes.PIGLIN, stations.helm()) instanceof LivingEntity captain) {
			crew.captain = captain.getUUID();
		}
		for (Map.Entry<Long, Vec3> gun : stations.guns().entrySet()) {
			LivingEntity gunner = hand(level, ship, EntityTypes.PIGLIN, gun.getValue());
			if (gunner != null) {
				crew.gunners.put(gun.getKey(), gunner.getUUID());
			}
		}
		List<Vec3> deck = new ArrayList<>(stations.deck());
		RandomSource random = level.getRandom();
		for (int i = guns ? SLOOP_HANDS : SMACK_HANDS; i > 0 && !deck.isEmpty(); i--) {
			hand(level, ship, EntityTypes.PIGLIN, deck.remove(random.nextInt(deck.size())));
		}
		return ship;
	}

	private static @Nullable LivingEntity hand(ServerLevel level, Ship ship, EntityType<? extends AbstractPiglin> type, Vec3 seat) {
		Vec3 at = ship.toWorld(seat.x, seat.y, seat.z);
		AbstractPiglin piglin = type.create(level, EntitySpawnReason.EVENT);
		if (piglin == null) {
			return null;
		}
		piglin.snapTo(at.x, at.y, at.z, ship.getYRot(), 0.0F);
		piglin.finalizeSpawn(level, level.getCurrentDifficultyAt(BlockPos.containing(at)), EntitySpawnReason.EVENT, null);
		if (piglin.isBaby()) {
			piglin.setBaby(false);
		}
		piglin.setPersistenceRequired();
		piglin.setImmuneToZombification(true);
		level.addFreshEntity(piglin);
		if (!ship.takeAboard(piglin, seat)) {
			piglin.discard();
			return null;
		}
		return piglin;
	}

	/** Whether they'd fight {@code p}: not in creative, not dressed in gold. */
	static boolean foe(ServerPlayer p) {
		return p.isAlive() && !p.isCreative() && !p.isSpectator() && !PiglinAi.isWearingSafeArmor(p);
	}

	/** Her captain and her lookout look about them: her foe afloat, else someone ashore in reach of her guns. */
	static void look(ServerLevel level, Ship ship, Crew crew) {
		long now = level.getGameTime();
		if ((now + ship.getId()) % Corsairs.THINK != 0) {
			return;
		}
		Ship chase = null;
		double best = SIGHT * SIGHT;
		if (Math.sqrt(Raids.horizontal(ship.blockPosition(), crew.home)) < LEASH) {
			for (Ship other : Ships.in(level)) {
				if (other == ship || other.crew != null || other.foundering() || other.hull() == null) {
					continue;
				}
				double d = other.distanceToSqr(ship);
				if (d < best && Corsairs.playersAboard(level, other).stream().anyMatch(LavaRovers::foe)) {
					best = d;
					chase = other;
				}
			}
		}
		crew.target = chase == null ? -1 : chase.getId();
		crew.shore = null;
		crew.shoreLiving = false;
		if (chase == null && !crew.gunners.isEmpty()) {
			double near = Corsairs.GUN_RANGE * Corsairs.GUN_RANGE;
			Vec3 mast = ship.position().add(0.0, 5.0, 0.0);
			for (ServerPlayer p : level.players()) {
				double d = p.distanceToSqr(ship);
				if (d < near && d > Corsairs.GUN_NEAREST * Corsairs.GUN_NEAREST && foe(p) && !(p.getVehicle() instanceof Ship)
					&& level.clip(new ClipContext(mast, p.getEyePosition(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS) {
					near = d;
					crew.shore = p.position().add(0.0, 1.0, 0.0);
					crew.shoreLiving = true;
					crew.shoreSet = now;
				}
			}
		}
		if (chase == null && crew.shore == null && now % RESTOCK < Corsairs.THINK) {
			crew.magazine = null;
		}
	}

	/** Boarders without gold: her hands go for them across her deck (her captain keeps the wheel, her gunners their guns). */
	static void deckwork(ServerLevel level, Ship ship, Crew crew) {
		Deck deck = Deck.of(ship, crew);
		if (deck == null || deck.places.isEmpty()) {
			return;
		}
		ServerPlayer boarder = null;
		for (ServerPlayer p : Corsairs.playersAboard(level, ship)) {
			if (foe(p) && (boarder == null || p.distanceToSqr(ship) < boarder.distanceToSqr(ship))) {
				boarder = p;
			}
		}
		for (LivingEntity hand : ship.crewAboard()) {
			Vec3 seat = hand.getAttached(Ship.SEAT);
			if (seat == null || hand.getUUID().equals(crew.captain) || crew.gunners.containsValue(hand.getUUID())) {
				continue;
			}
			Crew.Walk walk = crew.walks.computeIfAbsent(hand.getUUID(), k -> new Crew.Walk());
			if (!walk.way.isEmpty()) {
				Corsairs.step(ship, hand, seat, walk);
				continue;
			}
			long now = level.getGameTime();
			if (now < walk.rest) {
				continue;
			}
			walk.rest = now + (boarder != null ? 10 : 80 + level.getRandom().nextInt(120));
			Vec3 to;
			if (boarder != null) {
				to = deck.nearest(ship.toLocal(boarder.position()));
				if (hand instanceof Mob m && m.getTarget() == null) {
					m.setTarget(boarder);
				}
			} else {
				to = deck.places.get(level.getRandom().nextInt(deck.places.size()));
			}
			walk.pace = boarder != null ? Corsairs.RUN_PACE : Corsairs.WALK_PACE;
			List<Vec3> way = to == null || !deck.open(to) || to.distanceToSqr(seat) < 0.01 ? null : deck.path(seat, to);
			if (way != null) {
				walk.way = new ArrayList<>(way);
			}
		}
	}

	/** Her helm: after her foe and round on her broadside, or cruising the lava off the castle. */
	static @Nullable Input helm(ServerLevel level, Ship ship, Crew crew) {
		if (!crew.captained(ship)) {
			return null;
		}
		if ((level.getGameTime() + ship.getId()) % Corsairs.THINK == 0) {
			think(level, ship, crew);
		}
		return Fleet.steer(ship, crew.wantYaw, crew.wantSail, crew.row, crew.astern);
	}

	private static void think(ServerLevel level, Ship ship, Crew crew) {
		if (crew.backing > 0) {
			crew.backing--;
			return;
		}
		crew.astern = false;
		Ship foe = crew.target >= 0 && level.getEntity(crew.target) instanceof Ship s ? s : null;
		float want;
		double sail;
		if (foe != null) {
			double d = ship.distanceTo(foe);
			float to = Fleet.bearing(ship, foe.getX() + foe.drift().x * 20.0, foe.getZ() + foe.drift().z * 20.0);
			boolean guns = !crew.gunners.isEmpty();
			if (d > (guns ? Corsairs.ENGAGE : Corsairs.TOO_CLOSE)) {
				crew.mode = "chase";
				want = to;
				sail = Corsairs.CHASE_SAIL;
			} else {
				// her beam to the foe, the side nearer her heading (one with no guns lies alongside for her crossbows)
				crew.mode = "engage";
				float port = to - 90.0F, starboard = to + 90.0F;
				want = Math.abs(Mth.wrapDegrees(port - ship.getYRot())) < Math.abs(Mth.wrapDegrees(starboard - ship.getYRot())) ? port : starboard;
				sail = Corsairs.FIGHT_SAIL;
			}
		} else {
			crew.mode = "patrol";
			if (crew.waypoint == null || Math.sqrt(Raids.horizontal(ship.blockPosition(), crew.waypoint)) < Corsairs.WAYPOINT_REACH) {
				crew.waypoint = waypoint(level, crew);
			}
			if (crew.waypoint == null) {
				crew.wantYaw = ship.getYRot();
				crew.wantSail = 0.0;
				crew.row = false;
				return;
			}
			want = Fleet.bearing(ship, crew.waypoint.getX() + 0.5, crew.waypoint.getZ() + 0.5);
			sail = Corsairs.PATROL_SAIL;
		}
		Float clear = Fleet.heading(level, ship, want);
		boolean moving = Math.abs(ship.way()) > 0.03;
		crew.stuck = clear == null || !moving && ship.sailsSet() > 0.3 ? crew.stuck + 1 : Math.max(0, crew.stuck - 1);
		if (crew.stuck > Corsairs.STUCK_LOOKS) {
			// embayed: warped off astern, and somewhere else to go
			crew.stuck = 0;
			crew.backing = Corsairs.BACK_LOOKS;
			crew.waypoint = null;
			crew.astern = true;
			crew.wantYaw = ship.getYRot() + 40.0F;
			crew.wantSail = 0.0;
			crew.row = false;
			ship.kedge(Corsairs.BACK_LOOKS * Corsairs.THINK);
			return;
		}
		crew.wantYaw = clear != null ? clear : want;
		crew.wantSail = clear != null ? sail : 0.2;
		crew.row = ship.oarSpeed() > 0.0 && (ship.sailSpeed() < Corsairs.ROW_BELOW || !moving);
	}

	private static @Nullable BlockPos waypoint(ServerLevel level, Crew crew) {
		RandomSource random = level.getRandom();
		for (int i = 0; i < TRIES; i++) {
			double angle = random.nextDouble() * Mth.TWO_PI, r = CRUISE * (0.35 + 0.65 * random.nextDouble());
			BlockPos at = crew.home.offset(Mth.floor(Math.cos(angle) * r), 0, Mth.floor(Math.sin(angle) * r));
			if (berth(level, at, ROOM)) {
				return at;
			}
		}
		return null;
	}

	/** Whether {@code at} is the top of a lava sea with open lava {@code reach} blocks every way and air over it. */
	public static boolean berth(ServerLevel level, BlockPos at, int reach) {
		return Loaded.made(level, at) && LavaSea.lava(level, at) && level.getBlockState(at.above()).isAir() && Fleet.roomy(level, at, reach);
	}

	/** What her hold has for whoever takes her. */
	static void stock(List<ItemStack> loot, RandomSource random) {
		loot.add(new ItemStack(Items.GOLD_INGOT, 6 + random.nextInt(9)));
		loot.add(new ItemStack(Items.GOLD_NUGGET, 12 + random.nextInt(21)));
		loot.add(new ItemStack(Items.GOLD_BLOCK, 1 + random.nextInt(2)));
		loot.add(new ItemStack(Items.GUNPOWDER, 4 + random.nextInt(7)));
		loot.add(new ItemStack(com.jaymoskingdoms.sailing.Sailing.ROUND_SHOT, 4 + random.nextInt(5)));
		loot.add(new ItemStack(Items.COOKED_PORKCHOP, 3 + random.nextInt(6)));
		loot.add(new ItemStack(Items.OBSIDIAN, 2 + random.nextInt(5)));
		if (random.nextFloat() < 0.4F) {
			loot.add(new ItemStack(Items.MAGMA_CREAM, 2 + random.nextInt(3)));
		}
		if (random.nextFloat() < 0.2F) {
			loot.add(new ItemStack(Items.ANCIENT_DEBRIS));
		}
	}
}
