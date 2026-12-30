package com.jaymospowers.wreaths;

import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.baubles.Bonds;
import com.jaymospowers.fight.MonsterBlowTests;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.phys.Vec3;

/** The copy a wreath's wearer leaves ({@link WreathEchoes}), and the jobs it does. */
public final class WreathEchoTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static ServerPlayer leaves(final GameTestHelper helper, final WreathEcho.Job job) {
		final ServerPlayer player = MonsterBlowTests.real(helper);
		player.setPos(helper.absoluteVec(new Vec3(2.5, 1.0, 2.5)));
		final List<ItemStack> worn = new ArrayList<>(Baubles.worn(player));
		worn.set(0, new ItemStack(SigilWreaths.item(SigilWreath.MERCY)));
		Baubles.setWorn(player, worn);
		check(helper, Bonds.rest(player) == 1, "a rest should bond the worn wreath");
		check(helper, SigilWreaths.cast(player, WreathEchoes.MOVE) && WreathEchoes.of(player) != null, "it should leave one");
		WreathEchoes.told(player, job.ordinal());
		check(helper, WreathEchoes.of(player).job() == job, "it should take the job");
		// (well out of the way of what it's to pick up)
		player.setPos(helper.absoluteVec(new Vec3(2.5, 12.0, 2.5)));
		player.setNoGravity(true);
		return player;
	}

	private static void done(final GameTestHelper helper, final ServerPlayer player) {
		WreathEchoes.back(player.getUUID());
		check(helper, WreathEchoes.of(player) == null, "it should go back");
		// (worn this long it's the one the world remembers: for whichever test comes next it was never out)
		final java.util.UUID mine = SigilWreaths.idOf(Baubles.worn(player).get(0));
		if (mine != null && mine.equals(SigilWreaths.one(helper.getLevel().getServer(), SigilWreath.MERCY))) {
			SigilWreaths.remember(helper.getLevel().getServer(), SigilWreath.MERCY, null);
		}
		helper.getLevel().getServer().getPlayerList().remove(player);
	}

	private static int held(final GameTestHelper helper, final BlockPos chest, final net.minecraft.world.item.Item item) {
		final BaseContainerBlockEntity box = helper.getBlockEntity(chest, BaseContainerBlockEntity.class);
		int many = 0;
		for (int i = 0; i < box.getContainerSize(); i++) {
			many += box.getItem(i).is(item) ? box.getItem(i).getCount() : 0;
		}
		return many;
	}

	@GameTest(maxTicks = 300)
	public void itGathersIntoTheChest(final GameTestHelper helper) {
		final BlockPos chest = new BlockPos(1, 1, 1);
		helper.setBlock(chest, Blocks.CHEST);
		final ServerPlayer player = leaves(helper, WreathEcho.Job.GATHER);
		final Vec3 at = helper.absoluteVec(new Vec3(6.5, 1.2, 6.5));
		final ItemEntity lying = new ItemEntity(helper.getLevel(), at.x, at.y, at.z, new ItemStack(Items.AMETHYST_SHARD, 5));
		lying.setNoPickUpDelay();
		helper.getLevel().addFreshEntity(lying);
		helper.succeedWhen(() -> {
			check(helper, held(helper, chest, Items.AMETHYST_SHARD) == 5, "what lay there should be in the chest");
			done(helper, player);
		});
	}

	@GameTest(maxTicks = 600)
	public void itBringsInTheCropAndPlantsItAgain(final GameTestHelper helper) {
		final BlockPos chest = new BlockPos(1, 1, 1), crop = new BlockPos(5, 2, 5);
		// (three, as one may give only the carrot that goes back in the ground)
		for (int x = 3; x < 5; x++) {
			helper.setBlock(new BlockPos(x, 1, 5), Blocks.FARMLAND);
			helper.setBlock(new BlockPos(x, 2, 5), ((CropBlock) Blocks.CARROTS).getStateForAge(CropBlock.MAX_AGE));
		}
		helper.setBlock(chest, Blocks.CHEST);
		helper.setBlock(crop.below(), Blocks.FARMLAND);
		helper.setBlock(crop, ((CropBlock) Blocks.CARROTS).getStateForAge(CropBlock.MAX_AGE));
		final ServerPlayer player = leaves(helper, WreathEcho.Job.TEND);
		helper.succeedWhen(() -> {
			check(helper, held(helper, chest, Items.CARROT) > 0, "the carrots should be in the chest: the crop is %s, the echo %s at %s", helper.getBlockState(crop),
				WreathEchoes.of(player) == null ? "gone" : WreathEchoes.of(player).job(), WreathEchoes.of(player) == null ? null : helper.relativeVec(WreathEchoes.of(player).position()));
			check(helper, helper.getBlockState(crop).is(Blocks.CARROTS) && helper.getBlockState(crop).getValue(CropBlock.AGE) < CropBlock.MAX_AGE, "and planted again: the crop is %s on %s, the echo %s", helper.getBlockState(crop), helper.getBlockState(crop.below()), WreathEchoes.of(player));
			done(helper, player);
		});
	}

	@GameTest(maxTicks = 200)
	public void itKeepsMonstersOff(final GameTestHelper helper) {
		final ServerPlayer player = leaves(helper, WreathEcho.Job.GUARD);
		final Mob zombie = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(6, 1, 6));
		helper.succeedWhen(() -> {
			check(helper, zombie.getHealth() < zombie.getMaxHealth(), "it should throw light at the zombie");
			done(helper, player);
		});
	}
}
