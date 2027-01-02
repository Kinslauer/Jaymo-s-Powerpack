package com.jaymoskingdoms;

import com.jaymoskingdoms.graveyard.blocks.BrazierBlock;
import com.jaymoskingdoms.graveyard.init.TGBlocks;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.commands.FillBiomeCommand;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The lighthouses ({@link Lighthouses}): where one is put, and its keeper's night. */
public final class LighthouseTests {
	private static void check(GameTestHelper helper, boolean ok, String what) {
		if (!ok) {
			throw helper.assertionException(what);
		}
	}

	private static void forget(ServerLevel level, String id) {
		Map<String, Lighthouses.House> all = new HashMap<>(Lighthouses.houses(level));
		all.remove(id);
		level.setAttached(Lighthouses.HOUSES, Map.copyOf(all));
		Lighthouses.lamps(level);
	}

	/** At dusk the keeper climbs up and lights the lamp; at dawn it's put out and they come down. Dead, they light nothing. */
	@GameTest(environment = "jaymoskingdoms-test:lighthouses", skyAccess = true, maxTicks = 1600)
	public void theKeeperLightsTheLampAtDusk(final GameTestHelper helper) {
		OpenSky.over(helper);
		ServerLevel level = helper.getLevel();
		BlockPos floor = helper.absolutePos(new BlockPos(4, 0, 4));
		for (BlockPos p : BlockPos.betweenClosed(floor.offset(-3, 1, -3), floor.offset(3, Lighthouses.TOP + 8, 3))) {
			level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
		}
		Lighthouses.tower(level, floor, Direction.SOUTH);
		PathfinderMob keeper = (PathfinderMob)Lighthouses.keeper(level, floor, Direction.SOUTH, true, true);
		check(helper, keeper != null, "a keeper");
		Lighthouses.House h = new Lighthouses.House(floor, Direction.SOUTH, Optional.of(keeper.getUUID()));
		Map<String, Lighthouses.House> all = new HashMap<>(Lighthouses.houses(level));
		all.put("-9100", h);
		Lighthouses.nightNow = false;
		level.setAttached(Lighthouses.HOUSES, Map.copyOf(all));
		Lighthouses.lamps(level);
		check(helper, level.getBlockState(h.lamp()).is(TGBlocks.FIRE_BRAZIER.get()) && !level.getBlockState(h.lamp()).getValue(BrazierBlock.LIT), "a dark lamp at the top");
		helper.startSequence().thenExecuteAfter(20, () -> Lighthouses.nightNow = true)
			.thenWaitUntil(() -> check(helper, level.getBlockState(h.lamp()).getValue(BrazierBlock.LIT), "lit, the keeper at " + keeper.position().subtract(Vec3.atBottomCenterOf(floor))))
			.thenExecute(() -> {
				check(helper, keeper.getY() > floor.getY() + Lighthouses.TOP, "the keeper up beside it");
				check(helper, helper.getTick() < 1000, "by the ladder, not put there");
				check(helper, level.getAttachedOrElse(Lighthouses.LIT, java.util.List.of()).contains(h.lamp().asLong()), "and the beam told of");
				Lighthouses.nightNow = false;
			})
			.thenWaitUntil(() -> check(helper, keeper.getY() < floor.getY() + 2.1, "down again, not at " + keeper.position().subtract(Vec3.atBottomCenterOf(floor))))
			.thenExecute(() -> {
				check(helper, !level.getBlockState(h.lamp()).getValue(BrazierBlock.LIT), "and the lamp out by day");
				keeper.hurtServer(level, level.damageSources().genericKill(), 1000.0F);
				check(helper, Lighthouses.houses(level).get("-9100").keeper().isEmpty(), "nobody keeps it now");
			}).thenSucceed();
		helper.runBeforeTestEnd(() -> {
			Lighthouses.nightNow = null;
			keeper.discard();
			forget(level, "-9100");
			for (BlockPos p : BlockPos.betweenClosed(floor.offset(-4, 1, -4), floor.offset(4, Lighthouses.TOP + 8, 4))) {
				level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
			}
		});
	}

	/** By a stretch of sea a rock is found 20 to 40 blocks off the shore, and raised with its tower, jetty and boat. */
	@GameTest(environment = "jaymoskingdoms-test:lighthouses", maxTicks = 100)
	public void itStandsOnItsOwnRockOffTheShore(final GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos here = helper.absolutePos(BlockPos.ZERO);
		// (a sea of our own, well away from everybody's plots)
		int x0 = here.getX() + 2000, z0 = here.getZ(), top = 20;
		level.getChunk(x0 >> 4, z0 >> 4);
		for (int x = -32; x < 96; x++) {
			for (int z = -48; z < 48; z++) {
				BlockPos at = new BlockPos(x0 + x, top, z0 + z);
				boolean sea = x >= 0;
				level.setBlock(at.below(8), Blocks.SAND.defaultBlockState(), 2);
				for (int y = 7; y >= 0; y--) {
					level.setBlock(at.below(y), (sea ? Blocks.WATER : Blocks.SAND).defaultBlockState(), 2);
				}
				if (!sea) {
					level.setBlock(at.above(), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
				}
			}
		}
		var ocean = level.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.OCEAN);
		for (int x = 0; x < 96; x += 16) {
			for (int z = -48; z < 48; z += 48) {
				FillBiomeCommand.fill(level, new BlockPos(x0 + x, top - 8, z0 + z), new BlockPos(x0 + x + 15, top, z0 + z + 47), ocean);
			}
		}
		check(helper, level.getBiome(new BlockPos(x0 + 30, top, z0)).is(Biomes.OCEAN), "a sea");
		check(helper, Loaded.made(level, x0 + 30, z0), "there to be read");
		BlockPos seat = new BlockPos(x0 - 24, top + 2, z0);
		BlockPos rock = Lighthouses.site(level, seat, null);
		check(helper, rock != null, "a place for it");
		int off = rock.getX() - x0;
		check(helper, rock.getY() == top && off >= Lighthouses.SHORE_LEAST - 4 && off <= Lighthouses.SHORE_MOST, "20 to 40 off the shore, not " + off);
		Lighthouses.House h = Lighthouses.raise(level, -9101, rock, Direction.WEST);
		check(helper, level.getBlockState(h.lamp()).is(TGBlocks.FIRE_BRAZIER.get()), "its lamp");
		check(helper, !level.getBlockState(rock.below(7)).is(Blocks.WATER) && level.getBlockState(rock.relative(Direction.WEST, 12).above()).is(Blocks.SPRUCE_PLANKS), "rock to the sea bed, and a jetty");
		check(helper, h.keeper().isPresent(), "a keeper");
		int spilt = 0;
		for (BlockPos p : BlockPos.betweenClosed(rock.offset(-32, 1, -32), rock.offset(32, 0, 32).atY(level.getMaxY()))) {
			if (!level.getFluidState(p).isEmpty()) {
				spilt++;
			}
		}
		// (only Flowing Fluids would push it up there: see StillWater)
		check(helper, spilt == 0, "the sea where it was, not " + spilt + " blocks of it above the rest");
		check(helper, Lighthouses.site(level, seat, null) == null, "and no second one beside it");
		level.getEntitiesOfClass(AbstractBoat.class, new AABB(rock).inflate(24)).forEach(net.minecraft.world.entity.Entity::discard);
		forget(level, "-9101");
		helper.succeed();
	}
}
