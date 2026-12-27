package com.jaymospowers.power.arsenal;

import com.jaymospowers.core.TerrainReturn;
import com.jaymospowers.fight.PowerFightTests;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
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

	@GameTest
	public void aBossKeepsMostOfItsHealth(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ServerPlayer player = PowerFightTests.holder(helper, "arsenal", ItemStack.EMPTY);
		Mob boss = still(helper, EntityTypes.WARDEN, 2.5), zombie = still(helper, EntityTypes.ZOMBIE, 5.5);
		Map<UUID, Float> taken = new HashMap<>();
		float whole = boss.getHealth();
		for (int i = 0; i < 40; i++) {
			HeavensArmoury.harm(player, level, boss, HeavensArmoury.RAIN_DAMAGE, true, taken, null);
		}
		float rained = whole - boss.getHealth();
		check(helper, rained > 0.0F && rained <= whole * HeavensArmoury.BOSS_RAIN + 1.0F, "the rain takes its share and no more: %s of %s", rained, whole);
		for (int i = 0; i < 20; i++) {
			HeavensArmoury.harm(player, level, boss, HeavensArmoury.BURST_DAMAGE, false, taken, null);
		}
		float lost = whole - boss.getHealth();
		check(helper, lost > rained && lost <= whole * HeavensArmoury.BOSS_MOST + 1.0F, "and Skysunder up to a third in all: %s of %s", lost, whole);
		// (a person's shape goes down before it dies: the next blow of the same light ends it)
		for (int i = 0; i < 3 && zombie.isAlive(); i++) {
			HeavensArmoury.harm(player, level, zombie, HeavensArmoury.BEAM_DAMAGE, false, taken, null);
		}
		check(helper, !zombie.isAlive(), "an ordinary foe is gone in three blows of the light: %s", zombie.getHealth());
		boss.discard();
		PowerFightTests.gone(helper, player);
		helper.succeed();
	}

	@GameTest
	public void friendsAndFolkAreSpared(GameTestHelper helper) {
		ServerPlayer player = PowerFightTests.holder(helper, "arsenal", ItemStack.EMPTY);
		var wolf = still(helper, EntityTypes.WOLF, 2.5);
		check(helper, !HeavensArmoury.spared(player, wolf), "a wild wolf is not");
		wolf.tame(player);
		check(helper, HeavensArmoury.spared(player, wolf), "the caster's own wolf is spared");
		Mob villager = still(helper, EntityTypes.VILLAGER, 4.5), raider = still(helper, EntityTypes.PILLAGER, 6.5);
		check(helper, HeavensArmoury.spared(player, villager), "a villager is spared");
		check(helper, !HeavensArmoury.spared(player, raider), "a raider is not");
		check(helper, HeavensArmoury.spared(player, player), "nor is the caster hurt");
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
			check(helper, !TerrainReturn.tear(level, pos, level.getBlockState(pos), HeavensArmoury.HARDEST), "%s stays", stays[i]);
			check(helper, level.getBlockState(pos).is(stays[i]), "and stands where it was: %s", level.getBlockState(pos));
			helper.setBlock(at, Blocks.AIR);
		}
		BlockPos at = new BlockPos(3, 2, 3), pos = helper.absolutePos(at);
		helper.setBlock(at, Blocks.STONE);
		check(helper, TerrainReturn.tear(level, pos, level.getBlockState(pos), HeavensArmoury.HARDEST), "stone goes");
		check(helper, level.getBlockState(pos).isAir(), "and leaves air");
		helper.setBlock(at, Blocks.STONE);
		check(helper, !TerrainReturn.tear(level, pos, level.getBlockState(pos), HeavensArmoury.HARDEST), "a block set where one is coming back stays");
		helper.succeed();
	}

	@GameTest
	public void itIsForTheDivineBorn(GameTestHelper helper) {
		ServerPlayer player = PowerFightTests.holder(helper, "arsenal", ItemStack.EMPTY);
		player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
		check(helper, !HeavensArmoury.unlocked(player), "not for just anyone with the Arsenal");
		player.setShiftKeyDown(true);
		check(helper, !HeavensArmoury.key(player, true) && !HeavensArmoury.key(player, false), "so their Sneak + C is the Hundred Blades as before");
		player.setShiftKeyDown(false);
		PowerFightTests.gone(helper, player);
		helper.succeed();
	}
}
