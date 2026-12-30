package com.jaymospowers.power.zfighter.parthenon;

import com.jaymospowers.power.zfighter.ZFighterSpace;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** The Parthenon's roots: what they're laid over and give back, how they come down, what their soldiers see, and the metal they take. */
public final class RootsTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** Laid through grass, a log and a hut's planks, and taken away again: the hut never touched, and all as it was. */
	@GameTest
	public void aRootGivesBackWhatItWasLaidOver(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos foot = new BlockPos(24008, 120, 24008);
		for (int cx = -1; cx <= 1; cx++) {
			for (int cz = -1; cz <= 1; cz++) {
				level.getChunk((foot.getX() >> 4) + cx, (foot.getZ() >> 4) + cz);
			}
		}
		for (final BlockPos at : BlockPos.betweenClosed(foot.offset(-10, -5, -10), foot.offset(10, -1, 10))) {
			level.setBlock(at, at.getY() == foot.getY() - 1 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		final BlockPos log = foot.offset(1, 3, 1), hut = foot.offset(2, 1, 0);
		level.setBlock(log, Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_CLIENTS);
		level.setBlock(hut, Blocks.OAK_PLANKS.defaultBlockState(), Block.UPDATE_CLIENTS);
		final List<BlockPos> all = BlockPos.betweenClosedStream(foot.offset(-10, -5, -10), foot.offset(10, 12, 10)).map(BlockPos::immutable).toList();
		final List<BlockState> before = all.stream().map(level::getBlockState).toList();
		for (int h = Roots.HIGH; h >= -Roots.DEEP; h--) {
			Roots.lay(level, foot, ZFighterSpace.GLACIA, h, false);
		}
		check(helper, level.getBlockState(log) == Hull.plate(ZFighterSpace.GLACIA) || level.getBlockState(log).is(Hull.WELD), "it should be laid over the log, there's %s", level.getBlockState(log));
		check(helper, level.getBlockState(hut).is(Blocks.OAK_PLANKS), "it should be laid round what's built");
		check(helper, level.getBlockState(foot.offset(0, 2, 4)).is(Hull.KNOT) && level.getBlockState(foot.offset(0, 2, 5)).isAir(), "its knot should be in its south face, open to the air");
		for (int h = 0; h <= Roots.HIGH; h++) {
			final int y = h;
			check(helper, java.util.stream.IntStream.rangeClosed(2, 6).anyMatch(x -> level.getBlockState(foot.offset(x, y, 0)).is(Hull.RUNGS)), "there should be a rung %s up", h);
		}
		// (once more over itself, as the last one mends: nothing kept twice)
		Roots.lay(level, foot, ZFighterSpace.GLACIA, -1, false);
		for (int h = Roots.HIGH; h >= -Roots.DEEP; h--) {
			Roots.unlay(level, foot, h);
		}
		for (int i = 0; i < all.size(); i++) {
			check(helper, level.getBlockState(all.get(i)) == before.get(i), "it should be as it was at %s: %s, not %s", all.get(i), before.get(i), level.getBlockState(all.get(i)));
		}
		helper.succeed();
	}

	@GameTest
	public void onlyWhoIsInTheLightIsSeen(final GameTestHelper helper) {
		final Vec3 eye = new Vec3(0.0, 1.85, 0.0);
		// (turned 0 it looks along +z)
		check(helper, LampSoldier.within(eye, 0.0F, new Vec3(0.0, 0.9, 10.0)), "straight ahead is in the light");
		check(helper, LampSoldier.within(eye, 0.0F, new Vec3(2.5, 0.9, 10.0)), "a little to one side is too");
		check(helper, !LampSoldier.within(eye, 0.0F, new Vec3(5.0, 0.9, 10.0)), "well to one side isn't");
		check(helper, !LampSoldier.within(eye, 0.0F, new Vec3(0.0, 0.9, -2.0)), "right behind it isn't");
		check(helper, !LampSoldier.within(eye, 0.0F, new Vec3(0.0, 0.9, LampSoldier.REACH + 1.0)), "past its reach isn't");
		check(helper, LampSoldier.within(eye, 90.0F, new Vec3(-10.0, 0.9, 0.0)), "turned to the west it lights the west");
		helper.succeed();
	}

	@GameTest
	public void oneCallsTheRest(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final Vec3 at = helper.absoluteVec(new Vec3(1.5, 2.0, 1.5));
		final LampSoldier one = Roots.spawn(level, at, BlockPos.containing(at)), other = Roots.spawn(level, at.add(3.0, 0.0, 3.0), BlockPos.containing(at));
		final LivingEntity foe = EntityTypes.PIG.create(level, EntitySpawnReason.EVENT);
		foe.snapTo(at.x + 2.0, at.y, at.z, 0.0F, 0.0F);
		level.addFreshEntity(foe);
		check(helper, one != null && other != null && one.getTarget() == null, "they should be there, after nobody");
		one.call(level, foe);
		check(helper, one.getTarget() == foe && other.getTarget() == foe, "both should be after it");
		Roots.letGo(level, one.getBoundingBox().inflate(5.0));
		check(helper, !one.isAlive() && !other.isAlive(), "both should drop when what runs them stops");
		foe.discard();
		helper.succeed();
	}

	@GameTest
	public void itTakesMetalAndLeavesGear(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		for (final Item item : List.of(Items.IRON_INGOT, Items.RAW_IRON, Items.IRON_BLOCK, Items.GOLD_NUGGET)) {
			check(helper, Roots.metal(new ItemEntity(level, 0.0, 0.0, 0.0, new ItemStack(item))), "%s should be dragged off", item);
		}
		for (final Item item : List.of(Items.IRON_SWORD, Items.IRON_CHESTPLATE, Items.DIAMOND, Items.BREAD)) {
			check(helper, !Roots.metal(new ItemEntity(level, 0.0, 0.0, 0.0, new ItemStack(item))), "%s should be left lying", item);
		}
		check(helper, Hull.RUNGS.defaultBlockState().is(BlockTags.CLIMBABLE), "its rungs should be climbable");
		helper.succeed();
	}
}
