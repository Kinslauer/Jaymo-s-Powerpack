package com.jaymospowers.core.finisher;

import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Powers;
import com.jaymospowers.fight.MonsterBlowTests;
import com.jaymospowers.power.web.WebPower;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** A floor, players to stand on it and bodies that keep still: what the finishers' tests share. */
final class FinisherStand {
	private FinisherStand() {
	}

	static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	static void floor(GameTestHelper helper) {
		for (int i = 0; i < 64; i++) {
			helper.setBlock(i & 7, 0, i >> 3, Blocks.STONE);
		}
	}

	static ServerPlayer player(GameTestHelper helper, double x, double z, boolean web) {
		ServerPlayer player = MonsterBlowTests.real(helper);
		Vec3 at = helper.absoluteVec(new Vec3(x, 1.0, z));
		player.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		player.setOnGround(true);
		if (web) {
			Powers.set(player, WebPower.INSTANCE);
			Mastery.unlockAll(player);
		}
		return player;
	}

	static Mob body(GameTestHelper helper, EntityType<? extends Mob> type, double x, double y, double z) {
		Mob mob = helper.spawn(type, new Vec3(x, y, z), EntitySpawnReason.MOB_SUMMONED);
		mob.setBaby(false);
		mob.setNoAi(true);
		mob.setPersistenceRequired();
		mob.setYRot(180.0F);
		mob.setYBodyRot(180.0F);
		mob.setYHeadRot(180.0F);
		mob.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		return mob;
	}

	static void leave(GameTestHelper helper, LivingEntity... all) {
		for (LivingEntity one : all) {
			if (one instanceof ServerPlayer player) {
				helper.getLevel().getServer().getPlayerList().remove(player);
			} else {
				one.discard();
			}
		}
	}
}
