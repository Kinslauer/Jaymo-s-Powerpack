package com.jaymoskingdoms;

import java.lang.reflect.Field;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * Game tests for ash (Andy, 2026-12-31: "make the ash blow away again", "flesh should still burn first, then bone, leaving ash"):
 * Jaymo's Kitchen's pig, burned, leaves bones still burning in some ash, then only more ash; the wind takes ash in the open and leaves
 * it under a roof. Kitchen is reached by name, as Kingdoms never compiles against it.
 */
public final class AshTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static Block ash() {
		return BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("jaymoskitchen", "ash_pile"));
	}

	private static void floor(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
	}

	private static List<Entity> bodies(final GameTestHelper helper, final Entity by) {
		return helper.getLevel().getEntities((Entity) null, by.getBoundingBox().inflate(3.0), e -> e.getClass().getSimpleName().equals("CorpseEntity"));
	}

	private static void set(final Entity body, final String name, final int value) {
		try {
			final Field field = body.getClass().getDeclaredField(name);
			field.setAccessible(true);
			field.setInt(body, value);
		} catch (final ReflectiveOperationException e) {
			throw new IllegalStateException(name, e);
		}
	}

	private static int layers(final GameTestHelper helper) {
		int all = 0;
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				final BlockState state = helper.getBlockState(new BlockPos(x, 1, z));
				all += state.is(ash()) ? state.getValue(BlockStateProperties.LAYERS) : 0;
			}
		}
		return all;
	}

	@GameTest(maxTicks = 200)
	public void fleshBurnsThenBoneThenAsh(final GameTestHelper helper) {
		floor(helper);
		final Pig pig = helper.spawn(EntityTypes.PIG, new BlockPos(3, 1, 3));
		// (nobody spawns on a roof, which this floor is: it is put back)
		pig.snapTo(helper.absoluteVec(net.minecraft.world.phys.Vec3.atBottomCenterOf(new BlockPos(3, 1, 3))));
		pig.kill(helper.getLevel());
		final Entity[] bones = {null};
		final int[] first = {0};
		helper.startSequence().thenWaitUntil(() -> check(helper, !bodies(helper, pig).isEmpty(), "the pig left no body")).thenExecute(() -> {
			final Entity body = bodies(helper, pig).getFirst();
			body.igniteForSeconds(8.0F);
			set(body, "burnTicks", 418);
		}).thenIdle(10).thenExecute(() -> {
			final List<Entity> left = bodies(helper, pig);
			check(helper, left.size() == 1 && left.getFirst().entityTags().contains("jaymoskitchen.bones_alight"), "burning bones should be left, not %s", left);
			bones[0] = left.getFirst();
			first[0] = layers(helper);
			check(helper, first[0] > 0, "the flesh left no ash: pig %s, bones %s, test at %s, on %s in %s", pig.position(), bones[0].position(),
				helper.absolutePos(BlockPos.ZERO), helper.getLevel().getBlockState(bones[0].blockPosition().below()), helper.getLevel().getBlockState(bones[0].blockPosition()));
			set(bones[0], "age", 600);
		}).thenIdle(5).thenExecute(() -> {
			check(helper, bones[0].isRemoved() && bodies(helper, pig).isEmpty(), "the bones should be ash");
			check(helper, layers(helper) > first[0], "the bones' ash should heap on the flesh's: %s, then %s", first[0], layers(helper));
		}).thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void windTakesAshInTheOpen(final GameTestHelper helper) {
		floor(helper);
		final BlockPos open = new BlockPos(2, 1, 2), roofed = new BlockPos(5, 1, 5);
		for (int x = 4; x < 7; x++) {
			for (int z = 4; z < 7; z++) {
				helper.setBlock(new BlockPos(x, 3, z), Blocks.STONE);
			}
		}
		final BlockState heap = ash().defaultBlockState().setValue(BlockStateProperties.LAYERS, 8);
		helper.setBlock(open, heap);
		helper.setBlock(roofed, heap);
		helper.startSequence().thenIdle(20).thenExecute(() -> {
			for (final BlockPos pos : List.of(open, roofed)) {
				for (int i = 0; i < 400 && helper.getBlockState(pos).is(ash()); i++) {
					helper.getBlockState(pos).randomTick(helper.getLevel(), helper.absolutePos(pos), helper.getLevel().getRandom());
				}
			}
			check(helper, helper.getBlockState(open).isAir(), "the wind should have taken it all: %s", helper.getBlockState(open));
			check(helper, helper.getBlockState(roofed).equals(heap), "under a roof it should stay: %s", helper.getBlockState(roofed));
		}).thenSucceed();
	}
}
