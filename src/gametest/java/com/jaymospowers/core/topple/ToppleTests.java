package com.jaymospowers.core.topple;

import com.jaymospowers.fight.MonsterBlowTests;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Things brought down on people: a pile, what hangs, a fire, a keg; and what's left standing. */
public final class ToppleTests {
	private static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static ServerPlayer player(GameTestHelper helper) {
		for (BlockPos pos : BlockPos.betweenClosed(0, 0, 0, 7, 0, 7)) {
			helper.setBlock(pos, Blocks.STONE);
		}
		ServerPlayer player = MonsterBlowTests.real(helper);
		Vec3 at = helper.absoluteVec(new Vec3(1.0, 1.0, 1.0));
		player.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		return player;
	}

	private static Mob husk(GameTestHelper helper, double x, double z) {
		Mob husk = helper.spawn(EntityTypes.HUSK, new Vec3(x, 1.0, z), EntitySpawnReason.MOB_SUMMONED);
		husk.setBaby(false);
		husk.setNoAi(true);
		husk.setPersistenceRequired();
		return husk;
	}

	private static void leave(GameTestHelper helper, ServerPlayer player, Mob... bodies) {
		for (Mob body : bodies) {
			body.discard();
		}
		helper.getLevel().getServer().getPlayerList().remove(player);
	}

	/** Barrels on a shelf, and someone right at the foot of it: dragged off the edge, not put back where they were. */
	@GameTest(maxTicks = 90)
	public void aPileOnAShelfIsDraggedOffIt(GameTestHelper helper) {
		ServerPlayer player = player(helper);
		Mob husk = husk(helper, 4.5, 4.5);
		float before = husk.getHealth();
		for (int x = 3; x < 6; x++) {
			for (int z = 5; z < 7; z++) {
				helper.setBlock(x, 4, z, Blocks.STONE);
			}
			helper.setBlock(x, 5, 5, Blocks.BARREL);
			helper.setBlock(x, 6, 5, Blocks.BARREL);
		}
		check(helper, Topple.yank(player, helper.absolutePos(new BlockPos(4, 5, 5))), "pulled");
		helper.runAfterDelay(50, () -> {
			for (int x = 3; x < 6; x++) {
				helper.assertBlockPresent(Blocks.AIR, x, 5, 5);
				helper.assertBlockPresent(Blocks.AIR, x, 6, 5);
			}
			check(helper, husk.getHealth() < before || !husk.isAlive(), "struck by it");
			leave(helper, player, husk);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 80)
	public void aPileOfBarrelsComesDownOnThem(GameTestHelper helper) {
		ServerPlayer player = player(helper);
		Mob husk = husk(helper, 4.5, 4.5);
		float before = husk.getHealth();
		for (int x = 5; x < 7; x++) {
			for (int y = 4; y < 6; y++) {
				helper.setBlock(x, y, 4, Blocks.BARREL);
			}
		}
		BlockPos pos = helper.absolutePos(new BlockPos(5, 4, 4));
		((BarrelBlockEntity) helper.getLevel().getBlockEntity(pos)).setItem(0, new ItemStack(Items.EMERALD, 3));
		check(helper, Topple.yank(player, pos), "pulled");
		for (int x = 5; x < 7; x++) {
			for (int y = 4; y < 6; y++) {
				helper.assertBlockPresent(Blocks.AIR, x, y, 4);
			}
		}
		helper.succeedWhen(() -> {
			check(helper, husk.getHealth() < before || !husk.isAlive(), "struck by it");
			int spilt = helper.getEntities(EntityTypes.ITEM).stream().map(ItemEntity::getItem).filter(s -> s.is(Items.EMERALD)).mapToInt(ItemStack::getCount).sum();
			check(helper, spilt == 3, "what was in it spills, once: %s", spilt);
			leave(helper, player, husk);
		});
	}

	@GameTest
	public void aHouseStaysUpAndSoDoesAPileOverNobody(GameTestHelper helper) {
		ServerPlayer player = player(helper);
		for (int x = 0; x < 8; x++) {
			helper.setBlock(x, 4, 4, Blocks.OAK_LOG);
			helper.setBlock(x, 5, 4, Blocks.OAK_LOG);
		}
		BlockPos pos = helper.absolutePos(new BlockPos(4, 4, 4));
		check(helper, !Topple.yank(player, pos), "nobody under it");
		Mob husk = husk(helper, 4.5, 4.5);
		check(helper, !Topple.yank(player, pos), "sixteen logs are a wall");
		for (int x = 3; x < 8; x++) {
			helper.setBlock(x, 4, 4, Blocks.AIR);
			helper.setBlock(x, 5, 4, Blocks.AIR);
		}
		helper.setBlock(2, 6, 4, Blocks.OAK_LEAVES);
		check(helper, !Topple.yank(player, helper.absolutePos(new BlockPos(2, 4, 4))), "and with leaves on, a tree");
		leave(helper, player, husk);
		helper.succeed();
	}

	@GameTest(maxTicks = 80)
	public void anArrowBringsTheLanternDown(GameTestHelper helper) {
		ServerPlayer player = player(helper);
		Mob husk = husk(helper, 4.5, 4.5);
		float before = husk.getHealth();
		helper.setBlock(4, 7, 4, Blocks.STONE);
		helper.setBlock(4, 6, 4, net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.withDefaultNamespace("iron_chain")));
		helper.setBlock(new BlockPos(4, 5, 4), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
		BlockPos chain = helper.absolutePos(new BlockPos(4, 6, 4));
		Arrow arrow = new Arrow(helper.getLevel(), player, new ItemStack(Items.ARROW), new ItemStack(Items.BOW));
		helper.getLevel().getBlockState(chain).onProjectileHit(helper.getLevel(), helper.getLevel().getBlockState(chain),
			new BlockHitResult(Vec3.atCenterOf(chain), Direction.NORTH, chain, false), arrow);
		helper.assertBlockPresent(Blocks.AIR, 4, 6, 4);
		helper.assertBlockPresent(Blocks.AIR, 4, 5, 4);
		helper.succeedWhen(() -> {
			check(helper, husk.getHealth() < before, "on their head");
			check(helper, helper.getEntities(EntityTypes.ITEM).stream().filter(i -> i.getItem().is(Items.LANTERN)).count() == 1, "one lantern to pick up");
			leave(helper, player, husk);
		});
	}

	@GameTest(maxTicks = 80)
	public void aCampfireYankedOverSetsThemAlight(GameTestHelper helper) {
		ServerPlayer player = player(helper);
		Mob husk = husk(helper, 4.5, 5.5);
		helper.setBlock(4, 1, 2, Blocks.CAMPFIRE);
		check(helper, Topple.yank(player, helper.absolutePos(new BlockPos(4, 1, 2))), "pulled over");
		helper.succeedWhen(() -> {
			check(helper, husk.isOnFire(), "alight");
			helper.assertBlockPresent(Blocks.AIR, 4, 1, 2);
			check(helper, helper.getEntities(EntityTypes.FALLING_BLOCK).isEmpty(), "and it's landed");
			for (BlockPos pos : BlockPos.betweenClosed(0, 1, 0, 7, 3, 7)) {
				check(helper, !helper.getBlockState(pos).is(Blocks.CAMPFIRE) || !helper.getBlockState(pos).getValue(BlockStateProperties.LIT), "its fire spilt");
			}
			leave(helper, player, husk);
		});
	}

	@GameTest(maxTicks = 60)
	public void aKegGoesToThemAndOffWhenItGetsThere(GameTestHelper helper) {
		ServerPlayer player = player(helper);
		Mob husk = husk(helper, 5.5, 6.0);
		helper.setBlock(4, 1, 2, Blocks.TNT);
		check(helper, Topple.yank(player, helper.absolutePos(new BlockPos(4, 1, 2))), "pulled");
		helper.assertBlockPresent(Blocks.AIR, 4, 1, 2);
		var tnt = helper.getEntities(EntityTypes.TNT).getFirst();
		check(helper, tnt.getOwner() == player, "yours to answer for");
		double[] last = {99.0};
		helper.onEachTick(() -> last[0] = tnt.isAlive() ? tnt.distanceTo(husk) : last[0]);
		helper.succeedWhen(() -> {
			check(helper, !tnt.isAlive(), "gone off");
			check(helper, last[0] < 2.2 && husk.getHealth() < husk.getMaxHealth(), "at their feet, not %s off", last[0]);
			leave(helper, player, husk);
		});
	}
}
