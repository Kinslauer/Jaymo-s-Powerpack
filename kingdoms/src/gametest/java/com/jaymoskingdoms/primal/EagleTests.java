package com.jaymoskingdoms.primal;

import com.jaymoskingdoms.OpenSky;
import com.jaymoskingdoms.wild.FedPredators;
import java.util.List;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.rabbit.Rabbit;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The harpy and Philippine eagles ({@link WildEagle}) and their nests: the snatch, the way home, the theft and the hatching. */
public final class EagleTests {
	private static final BlockPos FLOOR = new BlockPos(4, 1, 4), ON = FLOOR.above();

	/** A nest at {@link #ON} with {@code eggs} in it, on a stone. */
	private static BlockPos nest(GameTestHelper helper, int eggs) {
		helper.setBlock(FLOOR, Blocks.STONE);
		helper.setBlock(ON, PrimalEagles.NEST.defaultBlockState().setValue(EagleNest.EGGS, eggs).setValue(EagleNest.BIRD, EagleBreed.PHILIPPINE));
		return helper.absolutePos(ON);
	}

	/** Gets the chunks round {@code at} going: a bird flies further than its test's own, and would hang in the air over one that isn't. */
	private static void wake(ServerLevel level, BlockPos at) {
		for (int x = -2; x <= 2; x++) {
			for (int z = -2; z <= 2; z++) {
				level.setChunkForced((at.getX() >> 4) + x, (at.getZ() >> 4) + z, true);
			}
		}
	}

	/** Whether they all are, but for the outermost. */
	private static void awake(GameTestHelper helper, BlockPos at) {
		for (int x = -1; x <= 1; x++) {
			for (int z = -1; z <= 1; z++) {
				if (!helper.getLevel().isPositionEntityTicking(new BlockPos(((at.getX() >> 4) + x) * 16, at.getY(), ((at.getZ() >> 4) + z) * 16))) {
					throw helper.assertionException("the land round it isn't going yet (chunk %s, %s of it)", x, z);
				}
			}
		}
	}

	/** It stoops on a rabbit, lifts it well up and the fall (or the next blow) kills it. (By itself, as {@link #comesHomeToItsNest}.) */
	@GameTest(maxTicks = 1200, skyAccess = true, environment = "jaymoskingdoms-test:eagle")
	public void snatchesAndDropsARabbit(GameTestHelper helper) {
		helper.setBlock(FLOOR, Blocks.STONE);
		BlockPos ground = helper.absolutePos(ON);
		wake(helper.getLevel(), ground);
		Rabbit rabbit = helper.spawnWithNoFreeWill(EntityTypes.RABBIT, ON);
		double from = rabbit.getY();
		double[] high = {from};
		boolean[] out = {false};
		helper.onEachTick(() -> high[0] = Math.max(high[0], rabbit.getY()));
		helper.succeedWhen(() -> {
			if (!out[0]) {
				awake(helper, ground);
				OpenSky.over(helper, 3);
				helper.spawn(PrimalEagles.type(EagleBreed.HARPY), new BlockPos(1, 2, 1)).setTarget(rabbit);
				out[0] = true;
			}
			if (high[0] < from + 15.0) {
				throw helper.assertionException("the rabbit has been up only %s blocks", high[0] - from);
			}
			if (rabbit.isAlive()) {
				throw helper.assertionException("the rabbit should be dead");
			}
		});
	}

	/**
	 * Flown up, it comes back down onto its own nest. (With an egg in it, it keeps near. It flies further than the test's own
	 * chunks all the same, and would hang in the air over one that isn't going: those round it are got going first. In a batch of its own: a test beside it that lets go of the chunks it kept
	 * awake, as the ships of Solmere do, would stop these with them.)
	 */
	@GameTest(maxTicks = 6000, skyAccess = true, environment = "jaymoskingdoms-test:eagle")
	public void comesHomeToItsNest(GameTestHelper helper) {
		BlockPos nest = nest(helper, 1);
		ServerLevel level = helper.getLevel();
		wake(level, nest);
		WildEagle[] up = {null};
		boolean[] flown = {false};
		double[] near = {Double.MAX_VALUE};
		helper.succeedWhen(() -> {
			if (up[0] == null) {
				awake(helper, nest);
				up[0] = helper.spawn(PrimalEagles.type(EagleBreed.HARPY), new BlockPos(1, 2, 1));
				up[0].mind.nest(nest);
				// (fed, so it doesn't go after the animals of the tests beside this one)
				FedPredators.feed(up[0]);
				up[0].mind.takeOff();
			}
			WildEagle eagle = up[0];
			flown[0] |= eagle.getY() > nest.getY() + 4.0;
			near[0] = flown[0] ? Math.min(near[0], Math.sqrt(eagle.distanceToSqr(Vec3.atCenterOf(nest)))) : near[0];
			if (!flown[0] || eagle.way().aloft() || !eagle.blockPosition().closerThan(nest, 1.5)) {
				throw helper.assertionException("it should have flown (%s) and be sitting at %s, not %s at %s (nearest since: %s, nest: %s, after: %s, over: %s, %s ticks old, going: %s)",
					flown[0], nest, eagle.way(), eagle.blockPosition(), near[0], eagle.mind.nest(), eagle.getTarget(), eagle.mind.wheeling(), eagle.tickCount,
					level.isPositionEntityTicking(eagle.blockPosition()));
			}
		});
	}

	/** An egg taken comes to hand, and the nest's birds go for the thief. */
	@GameTest
	public void robbedParentsAttack(GameTestHelper helper) {
		BlockPos nest = nest(helper, 2);
		WildEagle eagle = helper.spawn(PrimalEagles.type(EagleBreed.PHILIPPINE), new BlockPos(2, 2, 2));
		eagle.mind.nest(nest);
		Player thief = helper.makeMockPlayer(GameType.SURVIVAL);
		thief.setPos(nest.getX() + 2.5, nest.getY(), nest.getZ() + 0.5);
		thief.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		helper.useBlock(ON, thief);
		helper.assertBlockProperty(ON, EagleNest.EGGS, 1);
		if (!thief.getInventory().contains(new ItemStack(PrimalEagles.egg(EagleBreed.PHILIPPINE)))) {
			throw helper.assertionException("the egg should be in the thief's hands");
		}
		if (eagle.getTarget() != thief || !eagle.mind.holdsAgainst(thief)) {
			throw helper.assertionException("the eagle should be after the thief, not %s", eagle.getTarget());
		}
		helper.succeed();
	}

	/** Two eggs in a nest hatch into two chicks that know it for theirs. */
	@GameTest(maxTicks = 200)
	public void eggsHatchInTheNest(GameTestHelper helper) {
		BlockPos nest = nest(helper, 2);
		ServerLevel level = helper.getLevel();
		for (int i = 0; i < 2000 && level.getBlockState(nest).getValue(EagleNest.EGGS) > 0; i++) {
			level.getBlockState(nest).randomTick(level, nest, level.getRandom());
		}
		helper.succeedWhen(() -> {
			List<Mob> chicks = EagleNests.chicks(level, nest);
			if (chicks.size() != 2 || !chicks.stream().allMatch(c -> c.getType() == PrimalEagles.type(EagleBreed.PHILIPPINE)
				&& nest.equals(c.getAttached(EagleMind.NEST)))) {
				throw helper.assertionException("two Philippine chicks should have hatched, each with this nest, not %s (about: %s, in %s)", chicks,
					level.getEntitiesOfClass(Entity.class, new AABB(nest).inflate(12.0)), level.getBlockState(nest));
			}
		});
	}

	private static EagleKeeper keeper(GameTestHelper helper, ItemStack held) {
		Player player = helper.makeMockPlayer(GameType.SURVIVAL);
		player.setItemInHand(InteractionHand.MAIN_HAND, held);
		return new EagleKeeper(player);
	}

	/** Someone with something in hand for an eagle. */
	private record EagleKeeper(Player player) {
		boolean use(Mob on) {
			return UseEntityCallback.EVENT.invoker().interact(this.player, on.level(), InteractionHand.MAIN_HAND, on, null).consumesAction();
		}
	}

	/** Raw chicken wins a chick over in the end, and it's theirs, with a red band that takes a dye. */
	@GameTest
	public void chickenRaisesAChick(GameTestHelper helper) {
		WildEagle chick = helper.spawn(PrimalEagles.type(EagleBreed.HARPY), ON);
		chick.setBaby(true);
		EagleKeeper keeper = keeper(helper, new ItemStack(Items.CHICKEN, 64));
		for (int i = 0; i < 64 && !chick.isTame(); i++) {
			keeper.use(chick);
		}
		if (!chick.isOwnedBy(keeper.player) || EagleBond.band(chick) != DyeColor.RED) {
			throw helper.assertionException("sixty-four raw chickens should win a chick over (tame: %s, band: %s)", chick.isTame(), EagleBond.band(chick));
		}
		keeper.player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DYE.pick(DyeColor.BLUE)));
		if (!keeper.use(chick) || EagleBond.band(chick) != DyeColor.BLUE || !keeper.player.getMainHandItem().isEmpty()) {
			throw helper.assertionException("the band should have taken the blue dye, not be %s", EagleBond.band(chick));
		}
		helper.succeed();
	}

	/** A grown wild one takes no chicken from a hand. */
	@GameTest
	public void grownWildOnesAreNotTamed(GameTestHelper helper) {
		WildEagle eagle = helper.spawn(PrimalEagles.type(EagleBreed.HARPY), ON);
		EagleKeeper keeper = keeper(helper, new ItemStack(Items.CHICKEN, 64));
		for (int i = 0; i < 64; i++) {
			keeper.use(eagle);
		}
		if (eagle.isTame() || eagle.isFood(new ItemStack(Items.CHICKEN)) || keeper.player.getMainHandItem().getCount() != 64) {
			throw helper.assertionException("a grown wild eagle should take nothing (tame: %s, left: %s)", eagle.isTame(), keeper.player.getMainHandItem());
		}
		helper.succeed();
	}

	/** Told to sit in the air, a raised one comes down and folds up where it is. */
	@GameTest(maxTicks = 400, skyAccess = true)
	public void sitsWhenTold(GameTestHelper helper) {
		helper.setBlock(FLOOR, Blocks.STONE);
		WildEagle eagle = helper.spawn(PrimalEagles.type(EagleBreed.HARPY), ON);
		eagle.tame(helper.makeMockPlayer(GameType.SURVIVAL));
		eagle.mind.takeOff();
		EagleBond.sit(eagle, true);
		helper.succeedWhen(() -> {
			if (!eagle.onGround() || eagle.way() != EagleBody.Way.FOLDED) {
				throw helper.assertionException("it should be sitting, not %s", eagle.way());
			}
		});
	}

	/** Two that are in love lay in their nest. */
	@GameTest(maxTicks = 300)
	public void aPairLays(GameTestHelper helper) {
		BlockPos nest = nest(helper, 0);
		for (BlockPos at : List.of(new BlockPos(2, 2, 2), new BlockPos(5, 2, 5))) {
			WildEagle eagle = helper.spawnWithNoFreeWill(PrimalEagles.type(EagleBreed.HARPY), at);
			eagle.mind.nest(nest);
			eagle.setInLove(null);
		}
		helper.succeedWhen(() -> {
			BlockState state = helper.getLevel().getBlockState(nest);
			if (state.getValue(EagleNest.EGGS) == 0 || state.getValue(EagleNest.BIRD) != EagleBreed.HARPY) {
				throw helper.assertionException("the pair should have laid harpy eggs, not %s", state);
			}
		});
	}

	/** Broken by hand, a nest gives sticks and its eggs; with shears, itself. */
	@GameTest
	public void nestDrops(GameTestHelper helper) {
		BlockPos nest = nest(helper, 2);
		ServerLevel level = helper.getLevel();
		BlockState state = level.getBlockState(nest);
		List<ItemStack> hand = Block.getDrops(state, level, nest, null);
		List<ItemStack> shears = Block.getDrops(state, level, nest, null, helper.makeMockPlayer(GameType.SURVIVAL), new ItemStack(Items.SHEARS));
		if (hand.stream().noneMatch(s -> s.is(Items.STICK)) || eggs(hand) != 2 || hand.stream().anyMatch(s -> s.is(PrimalEagles.NEST.asItem()))) {
			throw helper.assertionException("by hand a nest should give sticks and two eggs, not %s", hand);
		}
		if (shears.stream().noneMatch(s -> s.is(PrimalEagles.NEST.asItem())) || eggs(shears) != 2 || shears.stream().anyMatch(s -> s.is(Items.STICK))) {
			throw helper.assertionException("shears should take a nest whole with two eggs, not %s", shears);
		}
		helper.succeed();
	}

	private static int eggs(List<ItemStack> drops) {
		return drops.stream().filter(s -> PrimalEagles.breedOf(s) == EagleBreed.PHILIPPINE).mapToInt(ItemStack::getCount).sum();
	}
}
