package com.jaymospowers.fight;

import com.jaymospowers.gear.Greatsword;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * The new fight core's first step (Andy 2026-12-25: real blade hits and clashes): the greatsword's edge stands where its
 * clip draws it, a stroke lands only where the blade passes, a wall turns it, and two blades that meet clash.
 */
public final class SwingTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** A player in combat mode with a greatsword, standing at {@code at} (in the test's space) facing {@code yaw}. */
	private static ServerPlayer fighter(final GameTestHelper helper, final Vec3 at, final float yaw) {
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "swing" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.SURVIVAL);
		final Vec3 pos = helper.absoluteVec(at);
		player.snapTo(pos.x, pos.y, pos.z, yaw, 0.0F);
		player.setYHeadRot(yaw);
		player.yBodyRot = yaw;
		player.yBodyRotO = yaw;
		player.setOnGround(true);
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Greatsword.ITEM));
		player.setAttached(FightMode.MODE, true);
		// (a fake player never ticks, so what it holds isn't worked into its attributes)
		player.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(9.0);
		player.tickCount = 100;
		return player;
	}

	private static void floor(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(x, 0, z, Blocks.STONE);
			}
		}
	}

	/** Runs the swings on for {@code ticks} ticks, each fighter's clock moving as the server's would. */
	private static void run(final GameTestHelper helper, final int ticks, final ServerPlayer... fighters) {
		for (int t = 0; t < ticks; t++) {
			for (final ServerPlayer fighter : fighters) {
				fighter.tickCount++;
			}
			Swing.tickAll(helper.getLevel().getServer());
		}
	}

	@GameTest
	public void theEdgeIsWhereTheClipDrawsIt(final GameTestHelper helper) {
		final ServerPlayer player = fighter(helper, new Vec3(4.5, 1.0, 2.5), 0.0F);
		Swing.press(player);
		final Swing swing = Swing.of(player);
		check(helper, swing != null && swing.state == Swing.State.ATTACK && swing.move == Move.GREATSWORD_FIRST, "a click starts the first stroke");
		final Vec3 feet = player.position();
		final Vec3[] edge = new Vec3[2];
		Vec3 first = null;
		double travel = 0.0;
		for (int t = swing.move.liveFrom(); t <= swing.move.liveTo(); t++) {
			swing.edge(t, edge);
			final double length = edge[0].distanceTo(edge[1]);
			check(helper, length > 1.5 && length < 2.2, "the edge is the blade's length, %s at tick %s", length, t);
			if (t >= swing.move.peak - 1 && t <= swing.move.peak + 1) {
				check(helper, BladeSweep.ahead(player, edge[1]) && edge[1].z - feet.z > 0.3, "the tip is in front at the peak (facing +z): %s at tick %s",
					edge[1].subtract(feet), t);
			}
			check(helper, edge[1].y - feet.y > -0.2 && edge[1].y - feet.y < 3.0, "the tip is between the feet and over the head: %s", edge[1].subtract(feet));
			if (first == null) {
				first = edge[1];
			}
			travel = Math.max(travel, edge[1].distanceTo(first));
		}
		check(helper, travel > 1.5, "the tip sweeps through the stroke, %s blocks", travel);
		Swing.of(player).stop();
		Swing.tickAll(helper.getLevel().getServer());
		helper.succeed();
	}

	@GameTest
	public void aStrokeLandsWhereTheBladePasses(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = fighter(helper, new Vec3(4.5, 1.0, 2.5), 0.0F);
		final Zombie near = helper.spawn(EntityTypes.ZOMBIE, new Vec3(4.5, 1.0, 4.0), EntitySpawnReason.MOB_SUMMONED);
		final Zombie behind = helper.spawn(EntityTypes.ZOMBIE, new Vec3(4.5, 1.0, 0.5), EntitySpawnReason.MOB_SUMMONED);
		// (the blade goes clean over a baby's head)
		near.setBaby(false);
		near.setNoAi(true);
		behind.setNoAi(true);
		final float full = near.getHealth();
		Swing.press(player);
		run(helper, Move.GREATSWORD_FIRST.duration, player);
		check(helper, near.getHealth() < full || !near.isAlive(), "the zombie in front is cut: %s of %s", near.getHealth(), full);
		check(helper, behind.getHealth() == behind.getMaxHealth(), "the zombie behind isn't touched: %s", behind.getHealth());
		run(helper, 40, player);
		helper.succeed();
	}

	@GameTest
	public void aWallTurnsTheBlade(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = fighter(helper, new Vec3(4.5, 1.0, 2.5), 0.0F);
		for (int x = 1; x < 8; x++) {
			for (int y = 1; y < 4; y++) {
				helper.setBlock(new BlockPos(x, y, 3), Blocks.STONE);
			}
		}
		Swing.press(player);
		final Swing swing = Swing.of(player);
		run(helper, Move.GREATSWORD_FIRST.liveTo() + 1, player);
		check(helper, swing.state == Swing.State.RECOVERY && swing.recoil, "the blade glances off the wall into a jolted recovery: %s %s", swing.state,
			swing.recoil);
		run(helper, 60, player);
		helper.succeed();
	}

	@GameTest
	public void bladesThatMeetClash(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer a = fighter(helper, new Vec3(4.5, 1.0, 2.0), 0.0F);
		final ServerPlayer b = fighter(helper, new Vec3(4.5, 1.0, 4.6), 180.0F);
		Swing.press(a);
		Swing.press(b);
		final Swing sa = Swing.of(a), sb = Swing.of(b);
		run(helper, Move.GREATSWORD_FIRST.liveTo() + 1, a, b);
		check(helper, sa.recoil && sb.recoil, "two even blows that meet both throw back: %s %s", sa.recoil, sb.recoil);
		check(helper, a.getHealth() == a.getMaxHealth() && b.getHealth() == b.getMaxHealth(), "a clash, not a trade of cuts: %s %s", a.getHealth(),
			b.getHealth());
		run(helper, 60, a, b);
		helper.succeed();
	}
}
