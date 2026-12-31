package com.jaymospowers.core.wet;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.commands.FillBiomeCommand;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Where rain puddles lie as the server knows them, and lightning running through one ({@link Puddles}). */
public final class PuddleTests {
	/** Higher than the whole map of where puddles gather, so the ground alone decides. */
	private static final int FLOOD = 256;

	private static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** A 7 by 7 floor of {@code floor} in a land where it rains, and the middle of it (where a puddle would lie). */
	private static BlockPos ground(GameTestHelper helper, BlockState floor) {
		land(helper, Biomes.PLAINS);
		for (int x = 0; x < 7; x++) {
			for (int z = 0; z < 7; z++) {
				helper.setBlock(x, 1, z, floor);
			}
		}
		return helper.absolutePos(new BlockPos(3, 2, 3));
	}

	/** (The test world may be a desert here, where it never rains.) */
	private static void land(GameTestHelper helper, ResourceKey<Biome> biome) {
		ServerLevel level = helper.getLevel();
		check(helper, FillBiomeCommand.fill(level, helper.absolutePos(new BlockPos(-1, 0, -1)), helper.absolutePos(new BlockPos(8, 8, 8)),
			level.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(biome)).left().isPresent(), "the land is changed");
	}

	/** (All in one tick and put back after, so no other test's ground gets wet.) */
	private static void wet(GameTestHelper helper, int height, Runnable test) {
		ServerLevel level = helper.getLevel();
		int was = Puddles.height(level);
		Puddles.setHeight(level, height);
		try {
			test.run();
		} finally {
			Puddles.setHeight(level, was);
		}
	}

	@GameTest(skyAccess = true)
	public void rainLiesOnFlatOpenGround(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos middle = ground(helper, Blocks.STONE.defaultBlockState());
		wet(helper, 0, () -> check(helper, !Puddles.at(level, middle), "no water, no puddle"));
		wet(helper, FLOOD, () -> {
			check(helper, Puddles.at(level, middle), "rain lies on flat stone");
			check(helper, !Puddles.at(level, middle.offset(3, 0, 0)), "it runs off the floor's edge");
			helper.setBlock(3, 6, 3, Blocks.STONE);
			check(helper, !Puddles.at(level, middle), "a roof keeps it dry");
			helper.setBlock(3, 6, 3, Blocks.OAK_LEAVES);
			check(helper, Puddles.at(level, middle), "leaves drip");
			helper.setBlock(3, 6, 3, Blocks.AIR);
			helper.setBlock(4, 1, 3, Blocks.AIR);
			check(helper, !Puddles.at(level, middle), "it drains into a hole beside it");
			helper.setBlock(4, 1, 3, Blocks.SAND);
			check(helper, Puddles.at(level, middle), "and lies again once that's filled");
			helper.setBlock(3, 1, 3, Blocks.SAND);
			check(helper, !Puddles.at(level, middle), "sand drinks it");
			helper.setBlock(3, 1, 3, Blocks.STONE);
			land(helper, Biomes.DESERT);
			check(helper, !Puddles.at(level, middle), "no puddles where it never rains");
		});
		helper.succeed();
	}

	@GameTest(skyAccess = true)
	public void rainRunsOntoAPathNotOffIt(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos middle = ground(helper, Blocks.GRASS_BLOCK.defaultBlockState());
		helper.setBlock(3, 1, 3, Blocks.DIRT_PATH);
		wet(helper, FLOOD, () -> {
			check(helper, Puddles.at(level, middle), "rain lies on a path");
			check(helper, !Puddles.at(level, middle.north()), "the grass beside it, a pixel higher, runs off into it");
			BlockState lies = Puddles.WATER.at(level, middle);
			check(helper, lies.getValue(PuddleBlock.LOW), "it lies as low as the path");
			check(helper, lies.getValue(PuddleBlock.NORTH), "and flush against the grass");
		});
		helper.succeed();
	}

	@GameTest(skyAccess = true)
	public void puddlesFillFromTheMapsLowestPlaces(GameTestHelper helper) {
		int rain = 0, storm = 0;
		for (int x = 0; x < 64; x++) {
			for (int z = 0; z < 64; z++) {
				boolean inRain = Puddles.gathers(x, z, (int) Puddles.RAIN_LEVEL), inStorm = Puddles.gathers(x, z, (int) Puddles.STORM_LEVEL);
				check(helper, !inRain || inStorm, "whatever is wet in rain is wet in a storm");
				check(helper, inRain == Puddles.gathers(x - 64, z - 128, (int) Puddles.RAIN_LEVEL), "the map runs on below nought");
				rain += inRain ? 1 : 0;
				storm += inStorm ? 1 : 0;
			}
		}
		check(helper, rain > 4096 / 6 && rain < 4096 / 3, "about a quarter of the ground in rain: %s", rain);
		check(helper, storm > 4096 / 3 && storm < 4096 * 2 / 3, "about half in a storm: %s", storm);
		helper.succeed();
	}

	private static LivingEntity stand(GameTestHelper helper, float x, float y, float z) {
		LivingEntity body = helper.spawnWithNoFreeWill(EntityTypes.PIG, x, y, z);
		body.setOnGround(true);
		return body;
	}

	@GameTest(skyAccess = true)
	public void lightningRunsThroughAPuddle(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ground(helper, Blocks.STONE.defaultBlockState());
		// a dry gap (carpet) with one of them beyond it
		for (int z = 0; z < 7; z++) {
			helper.setBlock(4, 2, z, Blocks.MOSS_CARPET);
		}
		LivingEntity struck = stand(helper, 1.5F, 2.0F, 1.5F), near = stand(helper, 3.5F, 2.0F, 5.5F), beyond = stand(helper, 5.5F, 2.0F, 3.5F),
			jumping = stand(helper, 2.5F, 3.2F, 3.5F);
		jumping.setOnGround(false);
		float full = near.getHealth();
		LivingEntity first = stand(helper, 2.5F, 2.0F, 1.5F);
		wet(helper, 0, () -> first.hurtServer(level, level.damageSources().lightningBolt(), 4.0F));
		check(helper, near.getHealth() == full, "on dry ground it goes no further");
		wet(helper, FLOOD, () -> {
			check(helper, Puddles.standsIn(struck) && Puddles.standsIn(near), "both stand in the puddle");
			struck.hurtServer(level, level.damageSources().lightningBolt(), 4.0F);
		});
		check(helper, near.getHealth() == full - 2.0F, "it runs through the water to who else stands in it, at half: %s", near.getHealth());
		check(helper, beyond.getHealth() == full, "not past dry ground: %s", beyond.getHealth());
		check(helper, jumping.getHealth() == full, "nor to who isn't touching it: %s", jumping.getHealth());
		check(helper, struck.getHealth() == struck.getMaxHealth() - 4.0F, "and it hits who it struck once: %s", struck.getHealth());
		helper.succeed();
	}

	@GameTest(skyAccess = true)
	public void aPuddleLosesItsPlaceWithItsFloor(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos middle = ground(helper, Blocks.STONE.defaultBlockState());
		level.setBlockAndUpdate(middle, Puddles.WATER.at(level, middle));
		level.setBlockAndUpdate(middle.east(), Puddles.WATER.at(level, middle.east()));
		check(helper, level.getBlockState(middle).getValue(PuddleBlock.EAST), "two side by side join up");
		check(helper, !level.getBlockState(middle).getValue(PuddleBlock.WEST), "with an edge on the open side");
		check(helper, level.getBlockState(middle).canBeReplaced() && level.getBlockState(middle).getCollisionShape(level, middle).isEmpty(),
			"nothing bumps into one and anything can be built there");
		level.setBlockAndUpdate(middle.relative(Direction.DOWN), Blocks.AIR.defaultBlockState());
		check(helper, level.getBlockState(middle).isAir(), "gone with the floor under it");
		helper.succeed();
	}
}
