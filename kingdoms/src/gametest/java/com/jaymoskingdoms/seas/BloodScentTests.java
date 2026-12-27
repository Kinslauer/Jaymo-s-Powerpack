package com.jaymoskingdoms.seas;

import com.jaymoskingdoms.seas.BloodScent.Rank;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.animal.fish.Cod;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.monster.skeleton.Skeleton;
import net.minecraft.world.entity.monster.zombie.Drowned;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Tests for {@link BloodScent}: prey ranks, strictly upward switching, wounds vs drowning, and chainmail counting. */
public final class BloodScentTests {
	private static void check(GameTestHelper helper, boolean ok, String what) {
		if (!ok) {
			throw helper.assertionException(what);
		}
	}

	@GameTest
	public void preyRanksAndUpwardSwitching(final GameTestHelper helper) {
		Drowned drowned = helper.spawn(EntityTypes.DROWNED, new BlockPos(1, 2, 1));
		drowned.setNoAi(true);
		Guardian guardian = helper.spawn(EntityTypes.GUARDIAN, new BlockPos(2, 2, 1));
		guardian.setNoAi(true);
		Skeleton skeleton = helper.spawn(EntityTypes.SKELETON, new BlockPos(3, 2, 1));
		skeleton.setNoAi(true);
		Horse horse = helper.spawn(EntityTypes.HORSE, new BlockPos(1, 2, 3));
		horse.setNoAi(true);
		Cod cod = helper.spawn(EntityTypes.COD, new BlockPos(2, 2, 3));
		cod.setNoAi(true);

		check(helper, BloodScent.rankOf(drowned) == Rank.LOW, "drowned is LOW rank");
		check(helper, BloodScent.rankOf(guardian) == Rank.LOW, "guardian is LOW rank");
		check(helper, BloodScent.rankOf(skeleton) == Rank.NONE, "skeleton does not bleed (NONE)");
		check(helper, BloodScent.rankOf(horse) == Rank.MID, "horse is MID rank");
		check(helper, BloodScent.rankOf(cod) == Rank.HIGH, "cod is HIGH rank");

		check(helper, BloodScent.canSwitch(Rank.NONE, Rank.LOW), "NONE -> LOW");
		check(helper, BloodScent.canSwitch(Rank.LOW, Rank.MID), "LOW -> MID");
		check(helper, BloodScent.canSwitch(Rank.MID, Rank.HIGH), "MID -> HIGH");
		check(helper, !BloodScent.canSwitch(Rank.HIGH, Rank.MID), "never step down HIGH -> MID");
		check(helper, !BloodScent.canSwitch(Rank.MID, Rank.LOW), "never step down MID -> LOW");
		check(helper, !BloodScent.canSwitch(Rank.MID, Rank.MID), "equal rank does not switch");
		check(helper, !BloodScent.canSwitch(Rank.NONE, Rank.NONE), "NONE never switches to NONE");

		drowned.discard();
		guardian.discard();
		skeleton.discard();
		horse.discard();
		cod.discard();
		helper.succeed();
	}

	@GameTest
	public void woundsDrawScentNotDrowning(final GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Drowned attacker = helper.spawn(EntityTypes.DROWNED, new BlockPos(1, 2, 1));
		attacker.setNoAi(true);

		check(helper, !BloodScent.isWound(level.damageSources().drown()), "drowning is not a wound");
		check(helper, !BloodScent.isWound(level.damageSources().starve()), "starving is not a wound");
		check(helper, !BloodScent.isWound(level.damageSources().freeze()), "freezing is not a wound");
		check(helper, BloodScent.isWound(level.damageSources().mobAttack(attacker)), "mob attack is a wound");
		check(helper, BloodScent.isWound(level.damageSources().thorns(attacker)), "thorns is a wound");

		attacker.discard();
		helper.succeed();
	}

	@GameTest
	public void chainmailCountsArmorPieces(final GameTestHelper helper) {
		Drowned target = helper.spawn(EntityTypes.DROWNED, new BlockPos(1, 2, 1));
		target.setNoAi(true);
		target.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
		target.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
		target.setItemSlot(EquipmentSlot.LEGS, ItemStack.EMPTY);
		target.setItemSlot(EquipmentSlot.FEET, ItemStack.EMPTY);
		check(helper, BloodScent.chainmailPieces(target) == 0, "0 chainmail when bare");

		target.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
		check(helper, BloodScent.chainmailPieces(target) == 0, "iron does not count as chainmail");

		target.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.CHAINMAIL_HELMET));
		target.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.CHAINMAIL_CHESTPLATE));
		check(helper, BloodScent.chainmailPieces(target) == 2, "2 chainmail pieces");

		target.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.CHAINMAIL_LEGGINGS));
		target.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.CHAINMAIL_BOOTS));
		check(helper, BloodScent.chainmailPieces(target) == 4, "4 chainmail pieces");

		target.discard();
		helper.succeed();
	}
}
