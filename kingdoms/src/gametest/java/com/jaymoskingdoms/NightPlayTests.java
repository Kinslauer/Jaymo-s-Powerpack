package com.jaymoskingdoms;

import com.jaymoskingdoms.barrow.ZombieKnight;
import java.util.List;
import java.util.Map;
import net.conczin.mca.registry.EntitiesMCA;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.rabbit.Rabbit;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Game tests for a watch played out round you ({@link NightPlay}, a tale of its own: tales/night_play.json): they come up
 * out of the ground and stand round the light, a hare in their way is cut down and so are you, unless you carry a lantern,
 * and they go down again and leave nobody behind.
 */
public final class NightPlayTests {
	private static final String TALE = "jaymoskingdoms-test:night_play";
	private static final String LAMP = "jaymoskingdoms-test:night_lamp";
	private static final BlockPos LIGHT = new BlockPos(4, 1, 4);

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static <T extends Entity> List<T> near(final GameTestHelper helper, final Class<T> kind) {
		return helper.getLevel().getEntitiesOfClass(kind, AABB.ofSize(helper.absoluteVec(new Vec3(4.5, 1.0, 4.5)), 9.0, 12.0, 9.0), Entity::isAlive);
	}

	/** One who has just begun to keep the light, stood on the near side of it. */
	private static ServerPlayer keeping(final GameTestHelper helper) {
		return keeping(helper, TALE);
	}

	private static ServerPlayer keeping(final GameTestHelper helper, final String tale) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		helper.setBlock(LIGHT, Blocks.LANTERN);
		final ServerPlayer you = SolmeriTests.visitor(helper, new Vec3(4.5, 1.0, 1.5));
		final BlockPos light = helper.absolutePos(LIGHT);
		check(helper, Tales.written(you, tale, light, Map.of("spot", light.asLong())), "the watch begins");
		return you;
	}

	private static String step(final ServerPlayer you) {
		return Tales.state(you).runs.getFirst().step;
	}

	/** Between the light and whichever of them is nearest it. */
	private static void stepBetween(final GameTestHelper helper, final ServerPlayer you) {
		final Vec3 light = Vec3.atBottomCenterOf(helper.absolutePos(LIGHT));
		final List<ZombieKnight> knights = near(helper, ZombieKnight.class);
		check(helper, knights.size() == 2, "two came up, not %s", knights.size());
		for (final ZombieKnight k : knights) {
			final double off = k.position().multiply(1.0, 0.0, 1.0).distanceTo(light.multiply(1.0, 0.0, 1.0));
			check(helper, Math.abs(off - 2.0) < 0.3, "each stands two blocks from the light, not %s", off);
			check(helper, Math.abs(k.getY() - light.y) < 0.6, "and on the ground, not %s off it", k.getY() - light.y);
		}
		check(helper, near(helper, Rabbit.class).isEmpty(), "the hare is dead");
		final Vec3 at = light.lerp(knights.getFirst().position(), 0.5);
		you.snapTo(at.x, light.y, at.z, 0.0F, 0.0F);
	}

	private static void over(final GameTestHelper helper, final ServerPlayer you) {
		check(helper, step(you).equals("after"), "the watch is kept, not at %s", step(you));
		check(helper, near(helper, ZombieKnight.class).isEmpty(), "nobody is left behind");
		Tales.state(you).runs.clear();
		helper.getLevel().getServer().getPlayerList().remove(you);
		helper.succeed();
	}

	@GameTest(maxTicks = 700)
	public void whoStandsInTheirLightIsStruck(final GameTestHelper helper) {
		final ServerPlayer you = keeping(helper);
		helper.runAfterDelay(200, () -> stepBetween(helper, you));
		helper.runAfterDelay(255, () -> check(helper, you.getHealth() < you.getMaxHealth(), "you were in their light, and are struck"));
		helper.succeedWhen(() -> {
			check(helper, helper.getTick() > 420, "wait for the end");
			over(helper, you);
		});
	}

	@GameTest(maxTicks = 700)
	public void whoCarriesALightIsLetBy(final GameTestHelper helper) {
		final ServerPlayer you = keeping(helper);
		you.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.LANTERN));
		helper.runAfterDelay(200, () -> stepBetween(helper, you));
		helper.runAfterDelay(255, () -> check(helper, you.getHealth() >= you.getMaxHealth(), "you carry a light, and are let by"));
		helper.succeedWhen(() -> {
			check(helper, helper.getTick() > 420, "wait for the end");
			over(helper, you);
		});
	}

	private static void ends(final GameTestHelper helper, final ServerPlayer you, final String step) {
		check(helper, step(you).equals(step), "the watch goes to %s, not %s", step, step(you));
		check(helper, near(helper, ZombieKnight.class).isEmpty(), "nobody is left behind");
		Tales.state(you).runs.clear();
		helper.getLevel().getServer().getPlayerList().remove(you);
		helper.succeed();
	}

	/** Left alone, the lamp burns down and goes out, and the watch is lost. */
	@GameTest(maxTicks = 600)
	public void theLampRunsOutAndTheWatchIsLost(final GameTestHelper helper) {
		final ServerPlayer you = keeping(helper, LAMP);
		helper.succeedWhen(() -> {
			check(helper, helper.getBlockState(LIGHT).is(Lanterns.BURNT_LANTERN), "the lantern has gone out");
			ends(helper, you, "lost");
		});
	}

	/** Somebody of the town stood by it, and another lantern lit near: they leave it be, the other won't do instead, and it's lost all the same. */
	@GameTest(maxTicks = 600)
	public void nobodyOfTheTownFeedsTheLamp(final GameTestHelper helper) {
		helper.setBlock(new BlockPos(1, 0, 6), Blocks.STONE);
		helper.setBlock(new BlockPos(1, 1, 6), Blocks.LANTERN);
		// (one of MCA's: it takes a plain villager away and puts one of its own there. Nobody here is after them, or they after anyone)
		final Villager by = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(5, 1, 5));
		by.setAge(0);
		by.setNoAi(true);
		by.setPermanentlyInvulnerable(true);
		final ServerPlayer you = keeping(helper, LAMP);
		// (once the watch is lost the lantern is only a lantern, and they may light it again)
		final boolean[] out = new boolean[1];
		helper.onEachTick(() -> out[0] |= helper.getBlockState(LIGHT).is(Lanterns.BURNT_LANTERN));
		helper.succeedWhen(() -> {
			check(helper, out[0], "the lantern has gone out");
			check(helper, by.isAlive(), "with somebody stood beside it, not %s", by.getRemovalReason());
			ends(helper, you, "lost");
			// (last: this is asked over again till the watch has ended)
			by.discard();
		});
	}

	/** Fed, it burns steady and the watch is kept. */
	@GameTest(maxTicks = 600)
	public void theLampIsFedAndTheWatchIsKept(final GameTestHelper helper) {
		final ServerPlayer you = keeping(helper, LAMP);
		helper.runAfterDelay(60, () -> {
			you.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COAL));
			final BlockPos at = helper.absolutePos(LIGHT);
			UseBlockCallback.EVENT.invoker().interact(you, helper.getLevel(), InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
			check(helper, you.getMainHandItem().isEmpty(), "the coal goes in the lantern");
		});
		helper.succeedWhen(() -> {
			check(helper, helper.getTick() > 70, "wait for the coal");
			check(helper, helper.getBlockState(LIGHT).is(Blocks.LANTERN), "it burns steady");
			ends(helper, you, "after");
		});
	}

	/** It goes out, but one who stands there with a lantern in hand has the light now. */
	@GameTest(maxTicks = 700)
	public void aLanternInYourHandWillDo(final GameTestHelper helper) {
		final ServerPlayer you = keeping(helper, LAMP);
		you.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.LANTERN));
		helper.succeedWhen(() -> {
			check(helper, helper.getBlockState(LIGHT).is(Lanterns.BURNT_LANTERN), "the lantern has gone out");
			ends(helper, you, "after");
		});
	}
}
