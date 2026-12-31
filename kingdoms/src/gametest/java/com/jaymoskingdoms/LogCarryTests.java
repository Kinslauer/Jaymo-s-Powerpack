package com.jaymoskingdoms;

import com.jaymoskingdoms.world.woodland.FallingTree;
import com.jaymoskingdoms.world.woodland.LogCarry;
import java.util.ArrayList;
import java.util.List;
import net.conczin.mca.server.world.data.PlayerSaveData;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Andy (2026-12-22): "make it so players and npcs can carry felled tree logs, either up to 5 length depending on strength,
 * or any size with two people. one either end, otherwise a single person could drag it slowly" ({@link LogCarry}). A light
 * log goes on the shoulder, a heavy one is dragged, Strength is a step, two carry any size from its ends, a log is set
 * down onto the ground with the off hand given back, a heave throws it, one log at a time, a weak swing only sets it down,
 * and the big swing.
 */
public final class LogCarryTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** A stone floor under the test's ground (the logs lie on it, a block up). */
	private static void floor(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
	}

	/** A fallen oak of {@code logs} logs lying from {@code x, z} (a cell, a block up) toward +x, at rest. */
	private static FallingTree log(final GameTestHelper helper, final int logs, final int x, final int z) {
		final List<FallingTree.Piece> pieces = new ArrayList<>();
		for (int i = 0; i < logs; i++) {
			pieces.add(new FallingTree.Piece(Block.getId(Blocks.OAK_LOG.defaultBlockState()), 0, i, 0));
		}
		// (a leaf on its crown: it shakes off as it's lifted)
		pieces.add(new FallingTree.Piece(Block.getId(Blocks.OAK_LEAVES.defaultBlockState()), 0, logs, 0));
		final Vec3 cut = helper.absoluteVec(new Vec3(x + 0.5, 1.5, z + 0.5)).subtract(0.5, 0.0, 0.0);
		final FallingTree tree = FallingTree.adopt(helper.getLevel(), cut, pieces, 0.0F);
		check(helper, tree != null, "the log was made");
		tree.layFlat();
		return tree;
	}

	/** Someone standing at {@code at} (in the test's place), facing +z. */
	private static ServerPlayer player(final GameTestHelper helper, final Vec3 at) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		// (their character made: not held over the world in the story's stasis)
		PlayerSaveData.get(player).setEntityDataSet(true);
		final Vec3 feet = helper.absoluteVec(at);
		player.snapTo(feet.x, feet.y, feet.z, 0.0F, 0.0F);
		player.setYHeadRot(0.0F);
		player.yBodyRot = 0.0F;
		return player;
	}

	@GameTest(maxTicks = 40)
	public void aLightLogGoesOnTheShoulder(final GameTestHelper helper) {
		floor(helper);
		final FallingTree tree = log(helper, 2, 2, 4);
		final ServerPlayer player = player(helper, new Vec3(3.0, 1.0, 3.0));
		check(helper, LogCarry.limit(player) == 2, "everyone shoulders 2 logs (got %s)", LogCarry.limit(player));
		check(helper, LogCarry.take(helper.getLevel(), tree, player), "a 2 log log is taken up");
		check(helper, LogCarry.holds(player), "it's held");
		check(helper, tree.load != null && tree.load.hands.size() == 1 && tree.load.hands.get(0).hold == LogCarry.SHOULDER,
			"on the shoulder");
		check(helper, tree.load.far == null, "carried, not dragged");
		check(helper, FallingTree.logs(tree) == 2 && tree.pieces().size() == 2, "its leaves shook off");
		helper.runAfterDelay(LogCarry.LIFT_TICKS + 4, () -> {
			check(helper, tree.hasAttached(LogCarry.CARRIED), "every screen knows who holds it");
			check(helper, !tree.solid(), "it isn't a wall while it's carried");
			final Vec3 axis = LogCarry.axis(tree.lean(), tree.heading());
			check(helper, Math.abs(axis.z) > 0.95, "it runs the way they face (%s)", axis);
			final float[] span = LogCarry.span(tree.pieces());
			final Vec3 middle = tree.position().add(axis.scale(span[2]));
			check(helper, Math.abs(middle.y - (player.getY() + 1.92)) < 0.15, "it's at their shoulder (%s, feet %s)", middle.y, player.getY());
			check(helper, Math.abs(middle.x - (player.getX() - 0.75)) < 0.15, "on their right (%s, feet %s)", middle.x, player.getX());
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 40)
	public void aHeavyLogIsDraggedByItsEnd(final GameTestHelper helper) {
		floor(helper);
		final FallingTree tree = log(helper, 5, 1, 4);
		final ServerPlayer player = player(helper, new Vec3(1.2, 1.0, 3.0));
		check(helper, LogCarry.take(helper.getLevel(), tree, player), "a 5 log log is taken hold of");
		final LogCarry.Hand hand = tree.load.hands.get(0);
		check(helper, hand.hold == LogCarry.DRAG_BACK, "too heavy alone: dragged walking backwards (hold %s)", hand.hold);
		check(helper, tree.load.far != null, "its far end lies on the ground");
		check(helper, hand.target == LogCarry.span(tree.pieces())[0], "by its nearer end (%s)", hand.target);
		helper.runAfterDelay(10, () -> {
			check(helper, LogCarry.holds(player), "still held");
			check(helper, Math.abs(tree.load.far.y - helper.absoluteVec(new Vec3(0, 1.5, 0)).y) < 0.05, "its far end rests on the floor (%s)",
				tree.load.far);
			helper.succeed();
		});
	}

	@GameTest
	public void strengthIsAStepAndGiantsSwing(final GameTestHelper helper) {
		final ServerPlayer player = player(helper, new Vec3(3.0, 1.0, 3.0));
		check(helper, LogCarry.limit(player) == 2, "2 logs untouched");
		player.addEffect(new MobEffectInstance(MobEffects.STRENGTH, 200));
		check(helper, LogCarry.limit(player) == 3, "a Strength effect is a step (got %s)", LogCarry.limit(player));
		check(helper, !LogCarry.strong(player), "no Might: no swing, no jumping");
		final Mob giant = (Mob)helper.spawn(EntityTypes.ZOMBIE, new BlockPos(5, 1, 5));
		giant.setNoAi(true);
		giant.getAttribute(Attributes.SCALE).setBaseValue(2.5);
		giant.refreshDimensions();
		check(helper, LogCarry.giant(giant) && LogCarry.strong(giant), "a giant swings a log (height %s)", giant.getBbHeight());
		check(helper, LogCarry.limit(giant) >= 3, "a big body is a step");
		helper.succeed();
	}

	@GameTest(maxTicks = 60)
	public void twoCarryAnySizeFromItsEnds(final GameTestHelper helper) {
		floor(helper);
		final FallingTree tree = log(helper, 6, 1, 4);
		final ServerPlayer a = player(helper, new Vec3(1.6, 1.0, 3.6));
		final ServerPlayer b = player(helper, new Vec3(6.6, 1.0, 3.6));
		check(helper, LogCarry.take(helper.getLevel(), tree, a), "the first takes hold");
		check(helper, tree.load.far != null, "alone, they drag it");
		check(helper, LogCarry.take(helper.getLevel(), tree, b), "the second takes the other end");
		check(helper, tree.load.hands.size() == 2 && tree.load.far == null, "two carry it, nobody drags");
		for (LogCarry.Hand h : tree.load.hands) {
			check(helper, h.hold == LogCarry.SHOULDER, "each on a shoulder (hold %s)", h.hold);
		}
		final float[] span = LogCarry.span(tree.pieces());
		check(helper, tree.load.of(a).t == span[0] && tree.load.of(b).t == span[1], "one at either end (%s, %s)", tree.load.of(a).t,
			tree.load.of(b).t);
		helper.runAfterDelay(30, () -> {
			check(helper, LogCarry.holds(a) && LogCarry.holds(b), "both still hold it");
			final Vec3 axis = LogCarry.axis(tree.lean(), tree.heading());
			check(helper, Math.abs(axis.x) > 0.95, "it runs from one to the other (%s)", axis);
			check(helper, Math.abs(tree.position().y - (a.getY() + 1.92)) < 0.2, "at shoulder height (%s)", tree.position().y);
			// one pulls away: they lose their grip, and the other is left with it (too heavy alone: dragged)
			b.snapTo(b.getX() + 3.0, b.getY(), b.getZ(), 0.0F, 0.0F);
			helper.runAfterDelay(3, () -> {
				check(helper, !LogCarry.holds(b), "whoever pulled away lost their grip");
				check(helper, LogCarry.holds(a) && tree.load != null && tree.load.far != null, "the other drags it now");
				helper.succeed();
			});
		});
	}

	@GameTest(maxTicks = 100)
	public void setDownItLiesAndTheOffHandComesBack(final GameTestHelper helper) {
		floor(helper);
		final FallingTree tree = log(helper, 2, 2, 4);
		final ServerPlayer player = player(helper, new Vec3(3.0, 1.0, 3.0));
		player.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.TORCH, 3));
		check(helper, LogCarry.take(helper.getLevel(), tree, player), "taken up");
		check(helper, player.getOffhandItem().isEmpty() && player.hasAttached(LogCarry.KEPT), "the off hand is put away");
		helper.runAfterDelay(LogCarry.LIFT_TICKS + 4, () -> {
			LogCarry.letGo(helper.getLevel(), tree, player);
			check(helper, !LogCarry.holds(player), "let go of");
			check(helper, player.getOffhandItem().is(Items.TORCH) && player.getOffhandItem().getCount() == 3, "the torches are back in hand");
			helper.succeedWhen(() -> {
				check(helper, tree.load == null && !tree.hasAttached(LogCarry.CARRIED), "it's no longer carried");
				check(helper, tree.solid(), "it lies as a fallen tree, solid");
				check(helper, Math.abs(tree.lean() - 90.0F) < 0.5F, "flat (%s)", tree.lean());
				check(helper, Math.abs(tree.position().y - helper.absoluteVec(new Vec3(0, 1.5, 0)).y) < 0.05, "on the floor (%s)", tree.position().y);
			});
		});
	}

	@GameTest(maxTicks = 40)
	public void aHeaveThrowsIt(final GameTestHelper helper) {
		floor(helper);
		final FallingTree tree = log(helper, 2, 2, 4);
		final ServerPlayer player = player(helper, new Vec3(3.0, 1.0, 3.0));
		check(helper, LogCarry.take(helper.getLevel(), tree, player), "taken up");
		helper.runAfterDelay(LogCarry.LIFT_TICKS + 2, () -> {
			LogCarry.act(player, LogCarry.HEAVE, 1.0F);
			check(helper, !LogCarry.holds(player) && tree.load == null, "out of their hands");
			check(helper, tree.getDeltaMovement().horizontalDistance() > 0.3, "thrown (%s)", tree.getDeltaMovement());
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 40)
	public void oneLogAtATimeAndAWeakSwingSetsItDown(final GameTestHelper helper) {
		floor(helper);
		final FallingTree first = log(helper, 2, 1, 5);
		final FallingTree second = log(helper, 2, 4, 5);
		final ServerPlayer player = player(helper, new Vec3(3.0, 1.0, 4.0));
		check(helper, LogCarry.take(helper.getLevel(), first, player), "the first is taken up");
		check(helper, !LogCarry.take(helper.getLevel(), second, player), "only ever one log");
		helper.runAfterDelay(LogCarry.LIFT_TICKS + 2, () -> {
			LogCarry.act(player, LogCarry.SWING, 0.0F);
			check(helper, !LogCarry.holds(player), "not strong enough to swing it: it's set down");
			helper.succeed();
		});
	}
}
