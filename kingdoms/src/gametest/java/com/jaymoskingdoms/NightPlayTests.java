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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.rabbit.Rabbit;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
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

	@GameTest(environment = "jaymoskingdoms-test:night_watch_strike", maxTicks = 700)
	public void whoStandsInTheirLightIsStruck(final GameTestHelper helper) {
		final ServerPlayer you = keeping(helper);
		helper.runAfterDelay(200, () -> stepBetween(helper, you));
		helper.runAfterDelay(255, () -> check(helper, you.getHealth() < you.getMaxHealth(), "you were in their light, and are struck"));
		helper.succeedWhen(() -> {
			check(helper, helper.getTick() > 420, "wait for the end");
			over(helper, you);
		});
	}

	@GameTest(environment = "jaymoskingdoms-test:night_watch_light", maxTicks = 700)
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
	@GameTest(environment = "jaymoskingdoms-test:lamp_runs_out", maxTicks = 600)
	public void theLampRunsOutAndTheWatchIsLost(final GameTestHelper helper) {
		final ServerPlayer you = keeping(helper, LAMP);
		helper.succeedWhen(() -> {
			check(helper, helper.getBlockState(LIGHT).is(Lanterns.BURNT_LANTERN), "the lantern has gone out");
			ends(helper, you, "lost");
		});
	}

	/** Somebody of the town stood by it, and another lantern lit near: they leave it be, the other won't do instead, and it's lost all the same. */
	@GameTest(environment = "jaymoskingdoms-test:lamp_bystander", maxTicks = 600)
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
	@GameTest(environment = "jaymoskingdoms-test:lamp_fed", maxTicks = 600)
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
	@GameTest(environment = "jaymoskingdoms-test:lamp_in_hand", maxTicks = 700)
	public void aLanternInYourHandWillDo(final GameTestHelper helper) {
		final ServerPlayer you = keeping(helper, LAMP);
		you.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.LANTERN));
		// (once the watch is over the lantern is only a lantern, and any of the town near may light it again)
		final boolean[] out = new boolean[1];
		helper.onEachTick(() -> out[0] |= helper.getBlockState(LIGHT).is(Lanterns.BURNT_LANTERN));
		helper.succeedWhen(() -> {
			check(helper, out[0], "the lantern has gone out");
			ends(helper, you, "after");
		});
	}

	/** The lamp goes out with another burning by it, which doesn't do instead: whoever knocked opens the door, comes in, and lights it again. */
	// (by itself, as the other watches are: among fifty others the watcher was sometimes moved away from the lamp, and the watch never began)
	@GameTest(environment = "jaymoskingdoms-test:night_watch_knock", maxTicks = 700)
	public void whoeverKnockedLightsItAgain(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		final BlockPos door = new BlockPos(4, 1, 5), step = new BlockPos(4, 1, 7), other = new BlockPos(0, 1, 6);
		final BlockState shut = Blocks.SPRUCE_DOOR.defaultBlockState();
		helper.setBlock(door, shut);
		helper.setBlock(door.above(), shut.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
		helper.setBlock(new BlockPos(4, 1, 2), Blocks.LANTERN);
		helper.setBlock(other, Blocks.LANTERN);
		final ServerPlayer you = SolmeriTests.visitor(helper, new Vec3(1.5, 1.0, 1.5));
		final BlockPos lamp = helper.absolutePos(new BlockPos(4, 1, 2));
		check(helper, Tales.written(you, "jaymoskingdoms-test:night_door", lamp, Map.of("spot", lamp.asLong(), "step", helper.absolutePos(step).asLong())), "the watch begins");
		final boolean[] seen = new boolean[2];
		helper.onEachTick(() -> {
			seen[0] |= helper.getLevel().getBlockState(lamp).is(Lanterns.BURNT_LANTERN);
			seen[1] |= helper.getBlockState(door).getValue(DoorBlock.OPEN);
		});
		helper.succeedWhen(() -> {
			check(helper, seen[0], "the lamp goes out, whatever burns beside it");
			check(helper, seen[1], "the door is opened");
			check(helper, helper.getLevel().getBlockState(lamp).is(Blocks.LANTERN), "it is lit again");
			check(helper, !helper.getBlockState(door).getValue(DoorBlock.OPEN), "the door is shut after them");
			// (either kind: a fallen town close by, as another test's may be, sets it guttering)
			check(helper, Lanterns.burns(helper.getBlockState(other)), "the other burns on, not %s", helper.getBlockState(other));
			ends(helper, you, "after");
		});
	}

	// ---- the well ----------------------------------------------------------------------------------------------------------

	/** The Marlows' house and well, high over the other tests, and one who has begun the watch there, stood by the door or behind the well. */
	private static ServerPlayer atTheWell(final GameTestHelper helper, final BlockPos at, final boolean inTheWay) {
		final ServerLevel level = helper.getLevel();
		Steading.build(level, at);
		Steading.keep(level, new Steading.Farm(at, at, true, true, Steading.DRY, false, 0L));
		final ServerPlayer you = SolmeriTests.visitor(helper, new Vec3(0.5, 90.0, 0.5));
		final BlockPos stand = inTheWay ? at.offset(-1, 0, 0) : at.offset(-3, 0, 4);
		you.snapTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, 90.0F, 0.0F);
		check(helper, Tales.written(you, "jaymoskingdoms-test:night_well", at, Map.of()), "the watch begins");
		return you;
	}

	private static void down(final GameTestHelper helper, final BlockPos at, final ServerPlayer you) {
		final ServerLevel level = helper.getLevel();
		for (final BlockPos p : BlockPos.betweenClosed(at.offset(-12, -13, -7), at.offset(14, 12, 7))) {
			level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
		}
		Tales.state(you).runs.clear();
		level.getServer().getPlayerList().remove(you);
	}

	/** Room to stand wherever the tale has somebody, a stone that lifts, and a shaft with water in it when it's filled. */
	@GameTest
	public void theSteadingIsPutUp(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos at = helper.absolutePos(new BlockPos(0, 90, 0));
		final Steading.Farm farm = new Steading.Farm(at, at, true, true, Steading.DRY, false, 0L);
		Steading.build(level, at);
		String blocked = "";
		for (final String mark : List.of("yard", "door", "inside", "churn", "loft", "well", "lip", "bucket", "rope", "cover")) {
			final BlockPos p = Steading.mark(farm, mark);
			if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty() || !level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()
				|| level.getBlockState(p.below()).getCollisionShape(level, p.below()).isEmpty()) {
				blocked += mark + " ";
			}
		}
		final boolean stone = !Steading.bare(level, Steading.mark(farm, "hearth")), shut = level.getBlockState(at.offset(-6, 0, 1)).is(Blocks.DARK_OAK_TRAPDOOR);
		final boolean rope = level.getBlockState(at.offset(-6, 1, 0)).is(RopeLift.ROPE), light = level.getBlockState(Steading.mark(farm, "loft").offset(-1, 0, 1)).is(Blocks.CANDLE);
		for (final BlockPos p : BlockPos.betweenClosed(at.offset(-12, -13, -7), at.offset(14, 12, 7))) {
			level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
		}
		check(helper, blocked.isEmpty(), "nobody could stand at: %s", blocked);
		check(helper, stone, "the hearthstone is missing");
		check(helper, shut && rope, "the well has no cover, or no rope: %s %s", shut, rope);
		check(helper, light, "there is no candle in her window");
		helper.succeed();
	}

	/** It comes up out of the well, and stops for one who stands in its way. */
	@GameTest(maxTicks = 700)
	public void itStopsForWhoeverIsInItsWay(final GameTestHelper helper) {
		final BlockPos at = helper.absolutePos(new BlockPos(0, 90, 0));
		final ServerPlayer you = atTheWell(helper, at, true);
		helper.succeedWhen(() -> {
			check(helper, step(you).equals("stopped"), "it stops for you, and isn't at %s, line %s", step(you), Tales.state(you).runs.getFirst().scratch.get("line"));
			down(helper, at, you);
		});
	}

	/** Out of its way, it goes by and back down, and the water comes up after it. */
	@GameTest(maxTicks = 900)
	public void itGoesByAndTheWellFills(final GameTestHelper helper) {
		final BlockPos at = helper.absolutePos(new BlockPos(0, 90, 0));
		final ServerPlayer you = atTheWell(helper, at, false);
		helper.succeedWhen(() -> {
			check(helper, step(you).equals("after"), "it goes by, and isn't at %s, line %s", step(you), Tales.state(you).runs.getFirst().scratch.get("line"));
			check(helper, helper.getLevel().getBlockState(at.offset(-6, -10, 1)).is(Blocks.WATER), "the well is filling");
			down(helper, at, you);
		});
	}
}
