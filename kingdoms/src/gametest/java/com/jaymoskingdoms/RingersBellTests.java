package com.jaymoskingdoms;

import java.util.List;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BellBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** The ringer's bell ({@link RingersBell}): its frame, its rope, and who hears it. */
public final class RingersBellTests {
	private static void check(GameTestHelper helper, boolean ok, String what) {
		if (!ok) {
			throw helper.assertionException(what);
		}
	}

	/** Put up in its frame it hangs there with its rope, and a pull on the rope rings it, for the Hind's men a long way off. */
	@GameTest
	public void aPullOnTheRopeRingsIt(final GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos ground = helper.absolutePos(new BlockPos(4, 0, 4)), bell = ground.above(RingersBell.HANGS);
		Faction f = Faction.create(-9200, FactionType.VILLAGE, "Bell Test", DyeColor.RED, ground, List.of());
		RingersBell.stand(level, f, ground, Direction.SOUTH);
		check(helper, level.getBlockState(bell).is(RingersBell.BELL), "the bell, not " + level.getBlockState(bell));
		helper.runAfterDelay(10, () -> {
			BlockPos rope = ground.above(2);
			check(helper, level.getBlockState(rope).is(RopeLift.ROPE) && bell.equals(RingersBell.over(level, rope)), "its rope holds, under it");
			check(helper, level.getBlockEntity(bell) instanceof BellBlockEntity, "a bell as the game knows one");
			check(helper, WarAlert.findBell(level, ground) != null, "and as the town does");
			ServerPlayer ringer = SolmeriTests.visitor(helper, new Vec3(4.5, 1.0, 6.5));
			// (burying ground further off than a small bell is heard)
			BlockPos far = bell.east(100);
			HindsMen.Crew c = HindsMen.form(level, -9201, far, ground);
			InteractionResult pulled = UseBlockCallback.EVENT.invoker().interact(ringer, level, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(rope), Direction.SOUTH, rope, false));
			boolean heard = bell.equals(c.bell);
			HindsMen.clear(level, c);
			check(helper, pulled.consumesAction() && heard, "a pull is a stroke, and it carries: " + pulled + ", " + heard);
			for (BlockPos p : BlockPos.betweenClosed(ground.offset(-2, 1, -2), ground.offset(2, 9, 2))) {
				level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
			}
			helper.succeed();
		});
	}
}
