package com.jaymoskingdoms;

import com.jaymoskingdoms.sailing.BombHatchBlock;
import com.jaymoskingdoms.sailing.Crew;
import com.jaymoskingdoms.sailing.Fleet;
import com.jaymoskingdoms.sailing.HelmBlock;
import com.jaymoskingdoms.sailing.Hull;
import com.jaymoskingdoms.sailing.Ship;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The airship village's ships as the sky pirates', the patrols' and the fleets' (Andy's picks): each flies whole and manned with
 * her bow ahead, arrows and blasts tear her bag, and with a third of it gone she comes down. The illagers' balloon drops TNT and
 * dynamite. The steam towns' ship lies on her berth just as she'd moor there.
 */
public class SkyShipTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest(maxTicks = 700)
	public void aFletchersShipIsTheSkyPirates(final GameTestHelper helper) {
		flies(helper, 0, VillageShips.FLETCHER, SkyShips.PIRATE, 2500, 4, DyeColor.BLACK);
	}

	@GameTest(maxTicks = 700)
	public void aCartographersShipIsTheRealmsPatrol(final GameTestHelper helper) {
		flies(helper, 1, VillageShips.CARTOGRAPHER, SkyShips.PATROL, 6500, 2, DyeColor.RED);
	}

	@GameTest(maxTicks = 700)
	public void aFarmhouseShipFlies(final GameTestHelper helper) {
		flies(helper, 2, VillageShips.FARMHOUSE, SkyFleets.STEAM, 2000, 0, null);
	}

	@GameTest(maxTicks = 700)
	public void aLeatherworkersShipFlies(final GameTestHelper helper) {
		flies(helper, 3, VillageShips.LEATHERWORKER, SkyFleets.STEAM, 4000, 0, null);
	}

	@GameTest(maxTicks = 700)
	public void aLibraryShipFlies(final GameTestHelper helper) {
		flies(helper, 4, VillageShips.LIBRARY, SkyFleets.STEAM, 9700, 0, null);
	}

	/** Whether {@code p} is wool of her bag, not laid on a frame. */
	private static boolean bag(final Hull h, final Ship.Piece p) {
		if (!p.blockState().is(net.minecraft.tags.BlockTags.WOOL)) {
			return false;
		}
		final int below = h.index.get(BlockPos.asLong(p.x(), p.y() - 1, p.z()));
		return below < 0 || h.pieces.get(below).blockState().is(net.minecraft.tags.BlockTags.WOOL);
	}

	/** Put out in the sky and flown a while, then shot at: an arrow tears one hole, blasts tear wide ones, and she crashes. */
	private static void flies(final GameTestHelper helper, final int spot, final VillageShips.Plan plan, final String flag, final int blocks, final int guns, final DyeColor bag) {
		final ServerLevel level = helper.getLevel();
		// (each far off from the rest: they are as long as four plots)
		final BlockPos at = helper.absolutePos(new BlockPos(4, 150, 4)).offset(0, 0, -600 - 160 * spot);
		SolmeriTests.awake(level, at, 5, true);
		final Ship[] of = {null};
		final long[] since = {0L};
		final int[] step = {0}, cloth = {0};
		final Vec3[] from = {null};
		helper.succeedWhen(() -> {
			if (of[0] == null) {
				check(helper, Loaded.made(level, at.offset(-70, 0, -70), at.offset(70, 0, 70)) && level.isPositionEntityTicking(at), "the sky isn't there yet");
				check(helper, VillageShips.there(level, plan), "no %s in the game", plan.id());
				final Faction faction = Faction.create(Factions.nextId(level.getServer()), FactionType.KINGDOM, "Sky " + spot, DyeColor.RED, at, List.of());
				Factions.put(level.getServer(), faction);
				final Crew crew = new Crew(flag.equals(SkyShips.PIRATE) ? Crew.Side.PIRATE : Crew.Side.NAVY, faction.id(), "the Test " + spot, at);
				crew.flag = flag;
				final Ship ship = VillageShips.launch(level, plan, at, Direction.EAST, bag, true, crew, 0.0);
				check(helper, ship != null, "she wouldn't fly");
				Corsairs.man(level, ship, crew, faction, new Corsairs.Complement(Pirates.SEA_CAPTAIN, Folk.GUARD, Folk.GUARD, 2, 0));
				of[0] = ship;
				from[0] = ship.position();
				since[0] = level.getGameTime();
				final Hull h = ship.hull();
				cloth[0] = h.cloth;
				final Fleet.Stations stations = Fleet.stations(ship);
				JaymosKingdoms.LOGGER.info("Village ship {}: {} blocks, cloth {}, airworthy {}, box {} {} {} to {} {} {}, {} guns served of {}, {} deck cells, {} aboard", plan.id(),
					h.pieces.size(), h.cloth, h.airworthy, h.minX, h.minY, h.minZ, h.maxX, h.maxY, h.maxZ, stations.guns().size(), h.cannons.length, stations.deck().size(), ship.crewAboard().size());
				check(helper, h.pieces.size() >= blocks, "only %s blocks of her", h.pieces.size());
				check(helper, h.cannons.length == guns && stations.guns().size() == guns, "%s guns, %s served", h.cannons.length, stations.guns().size());
				check(helper, crew.captained(ship) && ship.crewAboard().size() >= 3, "%s aboard", ship.crewAboard().size());
				check(helper, stations.deck().size() >= 10, "%s places on deck", stations.deck().size());
				check(helper, bag == null || h.pieces.stream().anyMatch(p -> p.blockState().is(Blocks.WOOL.pick(bag))), "her bag isn't dyed");
				// (her helmsman looks over her bow: more of her is ahead of the wheel than behind it)
				check(helper, h.maxZ - stations.helm().z > stations.helm().z - h.minZ - 20, "her wheel is at her bow");
				for (final BlockPos p : BlockPos.betweenClosed(at.offset(-45, -2, -45), at.offset(45, 45, 45))) {
					check(helper, level.getBlockState(p).isAir(), "some of her was left at %s", p);
				}
				if (plan.hatch() != null) {
					check(helper, SkyShips.hatchOf(ship) != null, "no hatch");
					check(helper, ship.intoHold(new ItemStack(Items.TNT, 3)).isEmpty(), "no room for kegs in her hold");
					check(helper, SkyShips.dropKeg(level, ship, SkyShips.hatchOf(ship), null), "no keg fell");
					final PrimedTnt keg = level.getEntitiesOfClass(PrimedTnt.class, ship.getBoundingBox().inflate(3.0)).getFirst();
					check(helper, ship.toLocal(keg.position()).y < h.minY + 6.0 && ship.pieceAt(keg.position()) == null, "the keg is inside her at %s", ship.toLocal(keg.position()));
					keg.discard();
				}
			}
			final Ship ship = of[0];
			final long t = level.getGameTime() - since[0];
			check(helper, t > 160L, "under way");
			if (step[0] == 0) {
				step[0] = 1;
				final double way = ship.position().subtract(from[0]).horizontalDistance();
				JaymosKingdoms.LOGGER.info("Village ship {} made {} blocks in {} ticks, flying {}", plan.id(), way, t, ship.flying());
				check(helper, ship.flying() && !ship.foundering() && way > 5.0, "she made %s blocks (flying %s)", way, ship.flying());
				// an arrow from below, through her bag
				final Hull h = ship.hull();
				Ship.Piece wool = null;
				for (final Ship.Piece p : h.pieces) {
					if (bag(h, p) && (wool == null || p.y() > wool.y())) {
						wool = p;
					}
				}
				final Vec3 hit = ship.toWorld(wool.x(), wool.y() + 0.5, wool.z());
				final Arrow arrow = new Arrow(net.minecraft.world.entity.EntityTypes.ARROW, level);
				arrow.setPos(hit.x, hit.y + 1.0, hit.z);
				arrow.setDeltaMovement(0.0, -1.5, 0.0);
				level.addFreshEntity(arrow);
				throw helper.assertionException("shot at");
			}
			if (step[0] == 1) {
				check(helper, t > 164L, "shot at");
				final int now = ship.hull().cloth;
				check(helper, now < cloth[0] && now > cloth[0] - 12 && ship.flying() && !ship.foundering(), "an arrow left %s of %s cloth", now, cloth[0]);
				step[0] = 2;
				// blasts along her bag till she's lost
				int blasts = 0;
				while (!ship.foundering() && blasts < 60) {
					final Hull h = ship.hull();
					Ship.Piece wool = null;
					for (final Ship.Piece p : h.pieces) {
						if (bag(h, p) && (wool == null || p.y() > wool.y())) {
							wool = p;
						}
					}
					final Vec3 hit = ship.toWorld(wool.x(), wool.y() + 0.5, wool.z());
					level.explode(null, hit.x, hit.y, hit.z, 4.0F, Level.ExplosionInteraction.NONE);
					blasts++;
				}
				JaymosKingdoms.LOGGER.info("Village ship {} was lost after {} blasts, {} of {} cloth left", plan.id(), blasts, ship.hull().cloth, cloth[0]);
				check(helper, ship.foundering() && blasts > 1, "%s blasts, foundering %s", blasts, ship.foundering());
				from[0] = ship.position();
				since[0] = level.getGameTime() - 164L;
			}
			check(helper, t > 200L && step[0] == 2 && level.getGameTime() - since[0] > 200L, "coming down");
			check(helper, ship.isRemoved() || ship.getY() < from[0].y - 3.0, "she hangs at %s", ship.getY());
			ship.crewAboard().forEach(net.minecraft.world.entity.Entity::discard);
			ship.discard();
			SolmeriTests.awake(level, at, 5, false);
		});
	}

	/** Two of the illagers' balloons see a player under them: TNT falls, dynamite is thrown, out of what they carry. */
	@GameTest(maxTicks = 1500)
	public void illagerBalloonsDropTntAndDynamite(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos at = helper.absolutePos(new BlockPos(4, 150, 4)).offset(0, 0, 600);
		SolmeriTests.awake(level, at, 5, true);
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(4.5, 1.0, 4.5));
		player.setGameMode(GameType.SURVIVAL);
		final Ship[] of = {null, null};
		final int[] seen = {0, 0};
		final Vec3 stand = Vec3.atBottomCenterOf(at.offset(24, -24, 6));
		helper.onEachTick(() -> {
			player.setPos(stand.x, stand.y, stand.z);
			player.setDeltaMovement(Vec3.ZERO);
			player.setHealth(player.getMaxHealth());
			if (of[0] != null) {
				final AABB about = new AABB(stand, stand).inflate(60.0);
				seen[0] = Math.max(seen[0], level.getEntitiesOfClass(PrimedTnt.class, about).size());
				seen[1] = Math.max(seen[1], level.getEntitiesOfClass(Dynamite.class, about).size());
			}
		});
		helper.succeedWhen(() -> {
			if (of[0] == null) {
				check(helper, Loaded.made(level, at.offset(-60, 0, -60), at.offset(60, 0, 60)) && level.isPositionEntityTicking(at), "the sky isn't there yet");
				for (final BlockPos p : BlockPos.betweenClosed(BlockPos.containing(stand).offset(-3, -1, -3), BlockPos.containing(stand).offset(3, -1, 3))) {
					level.setBlockAndUpdate(p, Blocks.OBSIDIAN.defaultBlockState());
				}
				for (int i = 0; i < 2; i++) {
					of[i] = SkyFleets.balloon(level, at.offset(-20 * i, 0, 24 * i), Direction.EAST, at, i == 0 ? null : of[0], i);
					check(helper, of[i] != null, "balloon %s wouldn't fly", i);
				}
				JaymosKingdoms.LOGGER.info("Illager balloon: {} aboard, {} TNT, {} sticks, deck {}", of[0].crewAboard().size(), of[0].inHold(SkyShips::keg),
					of[0].inHold(s -> s.is(Dynamite.stick())), Fleet.stations(of[0]).deck());
				check(helper, of[0].crewAboard().size() == 1 + SkyFleets.ILLAGER_HANDS, "%s aboard her", of[0].crewAboard().size());
				check(helper, of[0].inHold(SkyShips::keg) == SkyFleets.TNT_ABOARD, "%s TNT aboard", of[0].inHold(SkyShips::keg));
				check(helper, of[0].hull().pieces.stream().anyMatch(p -> p.blockState().getBlock() instanceof BombHatchBlock), "no hatch");
			}
			check(helper, seen[0] > 0 && seen[1] > 0, "TNT seen %s, dynamite seen %s; at %s and %s, the player at %s", seen[0], seen[1], of[0].position(), of[1].position(), stand);
			JaymosKingdoms.LOGGER.info("Illager balloons: {} TNT and {} dynamite in the air at once; {} and {} TNT left", seen[0], seen[1], of[0].inHold(SkyShips::keg), of[1].inHold(SkyShips::keg));
			for (final Ship s : of) {
				for (final LivingEntity e : s.crewAboard()) {
					e.discard();
				}
				s.discard();
			}
			for (final BlockPos p : BlockPos.betweenClosed(BlockPos.containing(stand).offset(-3, -1, -3), BlockPos.containing(stand).offset(3, -1, 3))) {
				level.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState());
			}
			player.discard();
			SolmeriTests.awake(level, at, 5, false);
		});
	}

	/** The steam towns' ship laid on each of a town's two berths, whichever way it faces: cast off, she hangs just where her berth says, and moored again she lies on it. */
	@GameTest(maxTicks = 600)
	public void theSteamTownsShipLiesOnHerBerths(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos bell = helper.absolutePos(new BlockPos(4, 170, 4)).offset(0, 0, 1000);
		SolmeriTests.awake(level, bell, 8, true);
		helper.succeedWhen(() -> {
			check(helper, Loaded.made(level, bell.offset(-90, 0, -90), bell.offset(90, 0, 90)) && level.isPositionEntityTicking(bell.offset(80, 0, 0)), "the sky isn't there yet");
			for (final Direction gate : Direction.Plane.HORIZONTAL) {
				final BlockPos field = new CampBuildings.Placer(bell, gate, 0).at(SteamTowns.AIRFIELD_X, -1, SteamTowns.AIRFIELD_Z);
				final SteamTowns.Town town = new SteamTowns.Town(-7, field, gate, Optional.empty(), -1L, -1L, -1L, Optional.empty(), -1L, Optional.empty());
				for (final boolean home : new boolean[] {true, false}) {
					final SteamAirships.Berth berth = SteamAirships.greatBerth(town, home);
					VillageShips.layAt(level, VillageShips.STEAMER, SteamAirships.greatOrigin(town, home), SteamAirships.greatTurn(town, home), DyeColor.ORANGE);
					SteamAirships.dock(level, town);
					check(helper, !SteamAirships.clear(level, berth), "her berth counts as empty with her on it");
					check(helper, level.getBlockState(berth.helm()).getBlock() instanceof HelmBlock, "no wheel at %s (%s, home %s)", berth.helm(), gate, home);
					final Ship ship = Fleet.castOffBorne(level, berth.helm());
					check(helper, ship != null && ship.flying(), "she wouldn't cast off (%s, home %s)", gate, home);
					JaymosKingdoms.LOGGER.info("Steam ship, gate {} home {}: {} blocks, hangs at {}, berth {}, box {} to {}", gate, home, ship.hull().pieces.size(), ship.position(), berth.keel(), berth.min(), berth.max());
					check(helper, ship.position().distanceTo(berth.keel()) < 0.01 && Math.abs(net.minecraft.util.Mth.wrapDegrees(ship.getYRot() - berth.yaw())) < 0.1F,
						"she hangs at %s, her berth is %s (%s, home %s)", ship.position(), berth.keel(), gate, home);
					check(helper, ship.hull().pieces.size() < 4200, "the gangway went with her: %s blocks", ship.hull().pieces.size());
					check(helper, SteamAirships.clear(level, berth), "her berth isn't clear once she's gone (%s, home %s)", gate, home);
					check(helper, ship.moor() && level.getBlockState(berth.helm()).getBlock() instanceof HelmBlock, "she wouldn't moor there again");
					// the way aboard: the gangway's floor, a step's gap, her sill, room to stand over each
					final BlockPos sill = SteamAirships.greatOrigin(town, home).offset(new BlockPos(19, 11, 17).rotate(SteamAirships.greatTurn(town, home)));
					final BlockPos end = SteamAirships.greatOrigin(town, home).offset(VillageShips.GANGWAY.rotate(SteamAirships.greatTurn(town, home)));
					for (final BlockPos floor : new BlockPos[] {sill, end}) {
						check(helper, !level.getBlockState(floor).isAir() && level.getBlockState(floor.above()).isAir() && level.getBlockState(floor.above(2)).isAir(), "no way over %s", floor);
					}
					check(helper, sill.getY() == bell.getY() - 1 && sill.distManhattan(end) == 2, "her deck isn't level with the town's");
					final Ship again = Fleet.castOffBorne(level, berth.helm());
					again.discard();
				}
				for (final BlockPos p : BlockPos.betweenClosed(bell.offset(-72, -1, -72), bell.offset(72, 2, 72))) {
					if (!level.getBlockState(p).isAir()) {
						level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
					}
				}
			}
			SolmeriTests.awake(level, bell, 8, false);
		});
	}
}
