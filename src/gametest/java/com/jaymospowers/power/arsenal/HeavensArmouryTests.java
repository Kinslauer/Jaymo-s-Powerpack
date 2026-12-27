package com.jaymospowers.power.arsenal;

import com.jaymospowers.core.GodTier;
import com.jaymospowers.core.LastAnswer;
import com.jaymospowers.fight.PowerFightTests;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Heaven's Armoury ({@link HeavensArmoury}): who it hurts and how much, and what its light may dig. */
public final class HeavensArmouryTests {
	private static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static <T extends Mob> T still(GameTestHelper helper, EntityType<T> type, double x) {
		T mob = helper.spawn(type, new Vec3(x, 1.0, 5.5), EntitySpawnReason.MOB_SUMMONED);
		mob.setNoAi(true);
		return mob;
	}

	/** One foe caught in the middle of all of it: about twice the Meteor's 60, a boss the same as anyone. */
	@GameTest
	public void allOfItIsTwiceTheMeteor(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ServerPlayer player = PowerFightTests.holder(helper, "arsenal", ItemStack.EMPTY);
		Mob boss = still(helper, EntityTypes.WARDEN, 2.5), zombie = still(helper, EntityTypes.ZOMBIE, 5.5);
		float whole = boss.getHealth();
		for (Mob foe : new Mob[] {boss, zombie}) {
			Map<UUID, Float> taken = new HashMap<>();
			for (int i = 0; i < 11; i++) {
				GodTier.harm(player, level, foe, HeavensArmoury.RAIN_DAMAGE, GodTier.PLAYER_MOST, taken, null);
			}
			for (int i = 0; i < 6; i++) {
				GodTier.harm(player, level, foe, HeavensArmoury.BEAM_DAMAGE, GodTier.PLAYER_MOST, taken, null);
			}
			GodTier.harm(player, level, foe, HeavensArmoury.BURST_DAMAGE, GodTier.PLAYER_MOST, taken, null);
		}
		float lost = whole - boss.getHealth();
		check(helper, lost >= 90.0F && lost <= 125.0F, "about 120 to a boss: %s of %s", lost, whole);
		// (a person's shape goes down before it dies: the last blow ends it)
		check(helper, !zombie.isAlive(), "and an ordinary foe is gone: %s", zombie.getHealth());
		boss.discard();
		PowerFightTests.gone(helper, player);
		helper.succeed();
	}

	@GameTest
	public void friendsAndFolkAreSpared(GameTestHelper helper) {
		ServerPlayer player = PowerFightTests.holder(helper, "arsenal", ItemStack.EMPTY);
		var wolf = still(helper, EntityTypes.WOLF, 2.5);
		check(helper, !GodTier.spared(player, wolf), "a wild wolf is not");
		wolf.tame(player);
		check(helper, GodTier.spared(player, wolf), "the caster's own wolf is spared");
		Mob villager = still(helper, EntityTypes.VILLAGER, 4.5), raider = still(helper, EntityTypes.PILLAGER, 6.5);
		check(helper, GodTier.spared(player, villager), "a villager is spared");
		check(helper, !GodTier.spared(player, raider), "a raider is not");
		check(helper, GodTier.spared(player, player), "nor is the caster hurt");
		wolf.discard();
		villager.discard();
		raider.discard();
		PowerFightTests.gone(helper, player);
		helper.succeed();
	}

	@GameTest
	public void itsLightLeavesOresAndChests(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Block[] stays = {Blocks.CHEST, Blocks.IRON_ORE, Blocks.OBSIDIAN, Blocks.BEDROCK, Blocks.WATER};
		for (int i = 0; i < stays.length; i++) {
			BlockPos at = new BlockPos(1 + i, 2, 1);
			helper.setBlock(at, stays[i]);
			BlockPos pos = helper.absolutePos(at);
			check(helper, !HeavensArmoury.diggable(level, pos, level.getBlockState(pos)), "%s stays", stays[i]);
			helper.setBlock(at, Blocks.AIR);
		}
		BlockPos at = new BlockPos(3, 2, 3), pos = helper.absolutePos(at);
		helper.setBlock(at, Blocks.STONE);
		check(helper, HeavensArmoury.diggable(level, pos, level.getBlockState(pos)), "stone goes");
		helper.succeed();
	}

	@GameTest
	public void itIsForTheDivineBorn(GameTestHelper helper) {
		ServerPlayer player = PowerFightTests.holder(helper, "arsenal", ItemStack.EMPTY);
		player.setGameMode(GameType.SURVIVAL);
		check(helper, !GodTier.earned(player, HeavensArmoury.MOVE), "not for just anyone with the Arsenal");
		player.setShiftKeyDown(true);
		check(helper, !HeavensArmoury.key(player, true) && !HeavensArmoury.key(player, false), "so their Sneak + C is the Hundred Blades as before");
		player.setShiftKeyDown(false);
		PowerFightTests.gone(helper, player);
		helper.succeed();
	}

	@GameTest
	public void itHasToAnswerOnceFirst(GameTestHelper helper) {
		ServerPlayer player = PowerFightTests.holder(helper, "arsenal", ItemStack.EMPTY);
		player.setGameMode(GameType.SURVIVAL);
		String id = HeavensArmoury.MOVE.id();
		check(helper, !LastAnswer.open(player, id), "it isn't theirs yet");
		LastAnswer.offer(player, id, Component.literal("it"));
		check(helper, LastAnswer.open(player, id), "offered, it opens");
		check(helper, LastAnswer.first(player, id), "the first time has its film");
		check(helper, LastAnswer.open(player, id), "then it is theirs at will");
		check(helper, !LastAnswer.first(player, id), "with no film again");
		PowerFightTests.gone(helper, player);
		helper.succeed();
	}
}
