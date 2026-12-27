package com.jaymoskingdoms.wild;

import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.phys.Vec3;

/**
 * Bears, lions, snakes, sharks and walruses ({@link BearWays}, {@link LionPride}, {@link SnakeWays}, {@link SharkWays},
 * {@link WalrusWays}). The other mods' animals aren't here, so vanilla's and our grizzly stand in for them.
 */
public final class BeastWaysTests {
	private static void floor(GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
			}
		}
	}

	/** One set down there, wherever the pack's rule for roofs ({@code OffRoofs}) would rather have it. */
	private static <M extends Mob> M at(GameTestHelper helper, EntityType<M> type, BlockPos pos) {
		M mob = helper.spawn(type, pos);
		mob.snapTo(helper.absoluteVec(Vec3.atBottomCenterOf(pos)));
		return mob;
	}

	/** The same, without a will of its own. */
	private static <M extends Mob> M still(GameTestHelper helper, EntityType<M> type, BlockPos pos) {
		M mob = at(helper, type, pos);
		mob.setNoAi(true);
		return mob;
	}

	private static void hive(GameTestHelper helper, BlockPos at) {
		helper.setBlock(at, Blocks.BEE_NEST.defaultBlockState().setValue(BeehiveBlock.HONEY_LEVEL, 5));
	}

	/** A hungry bear walks to a full nest and tears it down, and it's fed. */
	@GameTest(maxTicks = 500)
	public void bearRaidsAHive(GameTestHelper helper) {
		floor(helper);
		BlockPos hive = new BlockPos(6, 2, 6);
		hive(helper, hive);
		Mob bear = at(helper, Wild.GRIZZLY, new BlockPos(2, 2, 2));
		helper.runAfterDelay(5, () -> BearWays.forage(helper.getLevel(), bear));
		helper.succeedWhen(() -> {
			helper.assertBlockNotPresent(Blocks.BEE_NEST, hive);
			if (!FedPredators.fed(bear)) {
				throw helper.assertionException("the bear should be fed");
			}
		});
	}

	/** A lit campfire by the nest keeps it off; put out, it doesn't. */
	@GameTest
	public void campfireGuardsAHive(GameTestHelper helper) {
		floor(helper);
		BlockPos hive = new BlockPos(6, 3, 6), fire = new BlockPos(6, 2, 5);
		hive(helper, hive);
		helper.setBlock(fire, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true));
		if (!BearWays.guarded(helper.getLevel(), helper.absolutePos(hive))) {
			throw helper.assertionException("the fire should guard the nest");
		}
		helper.setBlock(fire, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false));
		if (BearWays.guarded(helper.getLevel(), helper.absolutePos(hive))) {
			throw helper.assertionException("a dead fire should guard nothing");
		}
		helper.succeed();
	}

	/** Badly hurt, a bear lies down; mended, it gets up. */
	@GameTest(maxTicks = 200)
	public void hurtBearSleepsItOff(GameTestHelper helper) {
		floor(helper);
		Mob bear = at(helper, EntityTypes.POLAR_BEAR, new BlockPos(4, 2, 4));
		helper.runAfterDelay(20, () -> {
			bear.setHealth(bear.getMaxHealth() * 0.1F);
			BearWays.worn(helper.getLevel(), bear);
			if (Postures.kind(bear) != Postures.Kind.DOWN) {
				throw helper.assertionException("it should be down, not %s", Postures.kind(bear));
			}
		});
		helper.runAfterDelay(45, () -> bear.setHealth(bear.getMaxHealth() * 0.9F));
		helper.runAfterDelay(110, () -> {
			if (Postures.held(bear)) {
				throw helper.assertionException("it should be up again, not %s", Postures.kind(bear));
			}
			helper.succeed();
		});
	}

	/** What a lion pins stays down till the lion takes a good blow. */
	@GameTest(maxTicks = 100)
	public void aGoodBlowBreaksThePin(GameTestHelper helper) {
		floor(helper);
		ServerLevel level = helper.getLevel();
		Mob lion = still(helper, EntityTypes.POLAR_BEAR, new BlockPos(4, 2, 4));
		Mob prey = still(helper, EntityTypes.COW, new BlockPos(4, 2, 5));
		LionPride.pin(level, lion, prey);
		helper.runAfterDelay(5, () -> {
			if (!LionPride.held(prey) || Postures.kind(prey) != Postures.Kind.DOWN) {
				throw helper.assertionException("the cow should be held down");
			}
			lion.hurtServer(level, level.damageSources().generic(), 6.0F);
		});
		helper.runAfterDelay(8, () -> {
			if (LionPride.held(prey) || !prey.isAlive()) {
				throw helper.assertionException("the cow should be alive and free");
			}
			helper.succeed();
		});
	}

	/** Music makes it sway and forget, and it bites nobody; a blow breaks that. */
	@GameTest
	public void musicCalmsASnake(GameTestHelper helper) {
		floor(helper);
		ServerLevel level = helper.getLevel();
		Mob snake = at(helper, EntityTypes.SPIDER, new BlockPos(2, 2, 2));
		Mob prey = still(helper, EntityTypes.COW, new BlockPos(5, 2, 5));
		snake.setTarget(prey);
		SnakeWays.sway(snake, prey.position(), 60);
		float health = prey.getHealth();
		prey.hurtServer(level, level.damageSources().mobAttack(snake), 2.0F);
		if (!SnakeWays.swaying(snake) || snake.getTarget() != null || prey.getHealth() < health) {
			throw helper.assertionException("it should be calm, and the cow unhurt");
		}
		snake.hurtServer(level, level.damageSources().generic(), 1.0F);
		SnakeWays.sway(snake, prey.position(), 60);
		if (SnakeWays.swaying(snake)) {
			throw helper.assertionException("struck, it should have no ear for music");
		}
		helper.succeed();
	}

	/** It creeps to an egg lying about and swallows it. */
	@GameTest(maxTicks = 400)
	public void snakeSwallowsAnEgg(GameTestHelper helper) {
		floor(helper);
		ItemEntity egg = helper.spawnItem(Items.EGG, 6.5F, 2.0F, 6.5F);
		Mob snake = at(helper, EntityTypes.POLAR_BEAR, new BlockPos(2, 2, 2));
		helper.runAfterDelay(10, () -> SnakeWays.eggs(helper.getLevel(), snake));
		helper.succeedWhen(() -> {
			if (egg.isAlive()) {
				throw helper.assertionException("the egg is still there");
			}
		});
	}

	/** Snakes keep to old, empty places. */
	@GameTest
	public void snakesOnlyInOldChests(GameTestHelper helper) {
		for (String old : List.of("chests/desert_pyramid", "chests/jungle_temple", "chests/abandoned_mineshaft", "chests/simple_dungeon")) {
			if (!SnakeWays.old(Identifier.withDefaultNamespace(old))) {
				throw helper.assertionException("%s should be old", old);
			}
		}
		for (String lived : List.of("chests/village/village_mason", "chests/spawn_bonus_chest", "chests/trial_chambers/reward", "chests/bastion_treasure")) {
			if (SnakeWays.old(Identifier.withDefaultNamespace(lived))) {
				throw helper.assertionException("%s should have no snakes", lived);
			}
		}
		helper.succeed();
	}

	/** A shark leaps out at what stands on the shore, and bites it. */
	@GameTest(maxTicks = 100, skyAccess = true)
	public void sharkLeapsAtTheShore(GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				boolean pool = x >= 1 && x <= 3 && z >= 1 && z <= 6;
				helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
				helper.setBlock(new BlockPos(x, 2, z), pool ? Blocks.WATER : Blocks.STONE);
			}
		}
		Mob shark = at(helper, EntityTypes.DOLPHIN, new BlockPos(2, 2, 4));
		Mob prey = still(helper, EntityTypes.COW, new BlockPos(5, 3, 4));
		helper.runAfterDelay(10, () -> {
			if (!SharkWays.leap(helper.getLevel(), shark, prey)) {
				throw helper.assertionException("it should leap from %s at %s", shark.position(), prey.position());
			}
		});
		helper.succeedWhen(() -> {
			if (prey.getHealth() >= prey.getMaxHealth()) {
				throw helper.assertionException("the cow is unhurt, with the shark at %s", shark.position());
			}
		});
	}

	/** Being hurt draws no shark by itself: something has to bleed (BloodScent). */
	@GameTest
	public void hurtButNotBleedingIsLeftAlone(GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
				helper.setBlock(new BlockPos(x, 2, z), x == 0 || z == 0 || x == 7 || z == 7 ? Blocks.STONE : Blocks.WATER);
			}
		}
		Mob shark = still(helper, EntityTypes.DOLPHIN, new BlockPos(2, 2, 2));
		Mob prey = still(helper, EntityTypes.COW, new BlockPos(5, 2, 5));
		prey.setHealth(prey.getMaxHealth() * 0.3F);
		helper.runAfterDelay(5, () -> {
			SharkWays.step(helper.getLevel(), shark);
			if (shark.getTarget() != null) {
				throw helper.assertionException("it went for %s, which isn't bleeding", shark.getTarget());
			}
			helper.succeed();
		});
	}

	/** Its weight breaks the ice over water, and leaves ice on stone alone. */
	@GameTest
	public void walrusBreaksTheIce(GameTestHelper helper) {
		floor(helper);
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 2, z), z >= 4 ? Blocks.WATER : Blocks.STONE);
				helper.setBlock(new BlockPos(x, 3, z), Blocks.ICE);
			}
		}
		Mob walrus = still(helper, EntityTypes.POLAR_BEAR, new BlockPos(4, 4, 4));
		WalrusWays.slam(helper.getLevel(), walrus);
		helper.assertBlockPresent(Blocks.WATER, new BlockPos(4, 3, 5));
		helper.assertBlockPresent(Blocks.ICE, new BlockPos(4, 3, 3));
		helper.succeed();
	}
}
