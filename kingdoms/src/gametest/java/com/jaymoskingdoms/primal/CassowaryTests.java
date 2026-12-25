package com.jaymoskingdoms.primal;

import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;

/** The cassowary ({@link Cassowary}): its lunge, its rivals, its nest, the fruit it can't resist, and what grows from that. */
public final class CassowaryTests {
	private static final BlockPos MIDDLE = new BlockPos(4, 2, 4);

	/** A floor at 1, all over. */
	static void floor(GameTestHelper helper, net.minecraft.world.level.block.Block of) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(x, 1, z, of);
			}
		}
	}

	private static Cassowary bird(GameTestHelper helper, int x, int z) {
		return put(helper, helper.spawn(PrimalCassowary.CASSOWARY, new BlockPos(x, 2, z)), new BlockPos(x, 2, z));
	}

	/** (Nobody spawns on a roof, which a floor with nothing under it is: they're put back.) */
	static <M extends LivingEntity> M put(GameTestHelper helper, M mob, BlockPos at) {
		mob.snapTo(helper.absoluteVec(net.minecraft.world.phys.Vec3.atBottomCenterOf(at)));
		return mob;
	}

	/** Somebody who stands there. (Not a villager: MCA puts one of its own in a villager's place, on the ground.) */
	static LivingEntity trader(GameTestHelper helper, BlockPos at) {
		return put(helper, helper.spawnWithNoFreeWill(EntityTypes.WANDERING_TRADER, at), at);
	}

	/** Somebody who comes near is run down and kicked. */
	@GameTest(maxTicks = 600)
	public void lungesAtPeople(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		LivingEntity trader = trader(helper, new BlockPos(6, 2, 6));
		Cassowary bird = bird(helper, 1, 1);
		helper.succeedWhen(() -> {
			if (trader.getHealth() >= trader.getMaxHealth()) {
				throw helper.assertionException("it should have kicked the trader at %s; it's after %s, %s, at %s", trader.position(), bird.getTarget(), bird.act(), bird.position());
			}
		});
	}

	/** Whoever holds an odd fruit is let be, and a sneaking one may come twice as near. */
	@GameTest
	public void mindsByWhatYouDo(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		Cassowary bird = bird(helper, 1, 1);
		Player player = helper.makeMockPlayer(GameType.SURVIVAL);
		player.setPos(bird.getX() + 5.0, bird.getY(), bird.getZ());
		if (!bird.minds(player)) {
			throw helper.assertionException("it should mind somebody 5 blocks off");
		}
		player.setPose(net.minecraft.world.entity.Pose.CROUCHING);
		if (bird.minds(player)) {
			throw helper.assertionException("it shouldn't mind somebody sneaking 5 blocks off");
		}
		player.setPose(net.minecraft.world.entity.Pose.STANDING);
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(OddFruits.LITCHI));
		if (bird.minds(player)) {
			throw helper.assertionException("it shouldn't mind somebody with a litchi in hand");
		}
		helper.succeed();
	}

	/** Two grown ones fight till one runs, and both live. */
	@GameTest(maxTicks = 900)
	public void rivalsFightTillOneRuns(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		Cassowary one = bird(helper, 1, 1), two = bird(helper, 6, 6);
		helper.succeedWhen(() -> {
			if (!one.isAlive() || !two.isAlive()) {
				throw helper.assertionException("neither should die of it, but %s and %s are left, hurt last by %s and %s; gone %s at %s and %s at %s", one.getHealth(), two.getHealth(),
					one.getLastDamageSource(), two.getLastDamageSource(), one.getRemovalReason(), helper.relativeVec(one.position()), two.getRemovalReason(),
					helper.relativeVec(two.position()));
			}
			if (!one.running() && !two.running()) {
				throw helper.assertionException("one should have run; they have %s and %s left, and are after %s and %s", one.getHealth(), two.getHealth(),
					one.getTarget(), two.getTarget());
			}
		});
	}

	/** A petrified fruit turns it from whom it was after, and gives one seed. */
	@GameTest(maxTicks = 900)
	public void cracksAPetrifiedFruit(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		Cassowary bird = bird(helper, 1, 1);
		bird.setTarget(trader(helper, new BlockPos(6, 2, 6)));
		helper.spawnItem(OddFruits.PETRIFIED.asItem(), 3.5F, 2.0F, 2.5F);
		helper.succeedWhen(() -> {
			List<ItemEntity> lying = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(MIDDLE)).inflate(8.0));
			boolean seed = lying.stream().anyMatch(i -> i.getItem().is(OddFruits.LITCHI_SAPLING.asItem()) || i.getItem().is(OddFruits.KIWANO_SAPLING.asItem())
				|| i.getItem().is(OddFruits.STARFRUIT_SAPLING.asItem()));
			if (!seed || lying.stream().anyMatch(i -> i.getItem().is(OddFruits.PETRIFIED.asItem()))) {
				throw helper.assertionException("it should have swallowed the fruit and left a seed: %s", lying);
			}
			if (!bird.calm()) {
				throw helper.assertionException("it should be calm after it");
			}
		});
	}

	/** An egg taken is in the thief's hands, and the bird goes for them; one left hatches in the nest. */
	@GameTest
	public void theNest(GameTestHelper helper) {
		floor(helper, Blocks.DIRT);
		ServerLevel level = helper.getLevel();
		BlockPos nest = helper.absolutePos(MIDDLE);
		if (!CassowaryGrounds.nest(level, nest, level.getRandom())) {
			throw helper.assertionException("there's room for a nest");
		}
		helper.assertBlockProperty(MIDDLE, CassowaryNest.EGG, true);
		// (the grown one it comes with, put down off the floor)
		List<Cassowary> birds = level.getEntitiesOfClass(Cassowary.class, new AABB(nest).inflate(48.0), b -> !b.isBaby() && nest.equals(b.nest()));
		if (birds.isEmpty()) {
			throw helper.assertionException("a grown bird should have come with the nest");
		}
		Cassowary bird = put(helper, birds.get(0), new BlockPos(2, 2, 2));
		Player thief = helper.makeMockPlayer(GameType.SURVIVAL);
		thief.setPos(nest.getX() + 2.5, nest.getY(), nest.getZ() + 0.5);
		thief.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		helper.useBlock(MIDDLE, thief);
		helper.assertBlockProperty(MIDDLE, CassowaryNest.EGG, false);
		if (!thief.getInventory().contains(new ItemStack(PrimalCassowary.EGG)) || bird.getTarget() != thief) {
			throw helper.assertionException("the thief should have the egg and the bird after them, not after %s", bird.getTarget());
		}
		level.getEntitiesOfClass(Cassowary.class, new AABB(nest).inflate(48.0), b -> nest.equals(b.nest())).forEach(Cassowary::discard);
		CassowaryNest.lay(level, nest);
		for (int i = 0; i < 2000 && level.getBlockState(nest).getValue(CassowaryNest.EGG); i++) {
			level.getBlockState(nest).randomTick(level, nest, level.getRandom());
		}
		List<Cassowary> chicks = level.getEntitiesOfClass(Cassowary.class, new AABB(nest).inflate(3.0));
		if (chicks.size() != 1 || !chicks.get(0).isBaby() || !nest.equals(chicks.get(0).nest())) {
			throw helper.assertionException("one chick should have hatched, that knows its nest: %s", chicks);
		}
		helper.succeed();
	}

	/** A seed grows into a tree of two blocks full of fruit, is picked and bears again; a kiwano comes up again when it's broken. */
	@GameTest
	public void theFruitGrows(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		helper.setBlock(2, 1, 2, Blocks.DIRT);
		helper.setBlock(5, 1, 5, Blocks.DIRT);
		BlockPos tree = helper.absolutePos(new BlockPos(2, 2, 2)), bush = helper.absolutePos(new BlockPos(5, 2, 5));
		level.setBlockAndUpdate(tree, OddFruits.LITCHI_SAPLING.defaultBlockState());
		level.setBlockAndUpdate(bush, OddFruits.KIWANO_SAPLING.defaultBlockState());
		for (int i = 0; i < 4; i++) {
			grow(level, tree);
		}
		grow(level, bush);
		grow(level, bush);
		for (BlockPos half : new BlockPos[] {tree, tree.above()}) {
			BlockState state = level.getBlockState(half);
			if (!state.is(OddFruits.LITCHI_TREE) || state.getValue(FruitTree.AGE) != FruitTree.FULL
				|| state.getValue(FruitTree.HALF) != (half == tree ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER)) {
				throw helper.assertionException("the tree should be full of fruit in both halves: %s", state);
			}
		}
		Player player = helper.makeMockPlayer(GameType.SURVIVAL);
		helper.useBlock(new BlockPos(2, 3, 2), player);
		if (level.getBlockState(tree).getValue(FruitTree.AGE) != FruitTree.BARE || level.getBlockState(tree.above()).getValue(FruitTree.AGE) != FruitTree.BARE) {
			throw helper.assertionException("it should have been picked bare in both halves");
		}
		if (level.getEntitiesOfClass(ItemEntity.class, new AABB(tree).inflate(3.0), i -> i.getItem().is(OddFruits.LITCHI)).isEmpty()) {
			throw helper.assertionException("the litchis should be lying there");
		}
		BlockState ripe = level.getBlockState(bush);
		if (!ripe.is(OddFruits.KIWANO_BUSH) || ripe.getValue(KiwanoBush.AGE) != 1) {
			throw helper.assertionException("the kiwano should be ripe: %s", ripe);
		}
		level.removeBlock(bush, false);
		net.minecraft.world.level.block.Block.dropResources(ripe, level, bush);
		if (!level.getBlockState(bush).is(OddFruits.KIWANO_SAPLING)) {
			throw helper.assertionException("the kiwano should have come up again");
		}
		level.destroyBlock(tree.above(), true);
		if (!level.getBlockState(tree).isAir()) {
			throw helper.assertionException("the trunk shouldn't stand without its crown");
		}
		helper.succeed();
	}

	private static void grow(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (state.getBlock() instanceof FruitPlant plant) {
			plant.grow(level, pos, state);
		}
	}

	/** Whoever strikes somebody full of kiwano is pricked. */
	@GameTest
	public void kiwanoPricks(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		LivingEntity struck = helper.spawnWithNoFreeWill(EntityTypes.PIG, MIDDLE), by = helper.spawnWithNoFreeWill(EntityTypes.COW, MIDDLE.east());
		struck.addEffect(new MobEffectInstance(OddFruits.THORNED, 600, 0));
		struck.hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(by), 2.0F);
		if (by.getHealth() >= by.getMaxHealth()) {
			throw helper.assertionException("the cow should have been pricked");
		}
		helper.succeed();
	}
}
