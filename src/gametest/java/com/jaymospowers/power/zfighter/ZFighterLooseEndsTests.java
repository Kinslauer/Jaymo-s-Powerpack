package com.jaymospowers.power.zfighter;

import com.jaymospowers.fight.PowerFightTests;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Sword Technique's blows, the ki ward over a guard, and the soft blocks the Great Ape's tail breaks. */
public final class ZFighterLooseEndsTests {
	private static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest(maxTicks = 100)
	public void swordTechniqueStrikesAndBursts(GameTestHelper helper) {
		PowerFightTests.ground(helper);
		ServerPlayer player = PowerFightTests.holder(helper, "zfighter", new ItemStack(Items.IRON_SWORD));
		Mob foe = helper.spawn(EntityTypes.IRON_GOLEM, 4, 1, 4);
		foe.setNoAi(true);
		Vec3 stand = helper.absoluteVec(new Vec3(4.5, 1.0, 4.7));
		ZFighterPower.Live live = ZFighterPower.live(player);
		live.ki = 50.0F;
		float whole = foe.getHealth();
		check(helper, ZFighterSwordTechnique.start(player, live) == ZFighterSwordTechnique.COOLDOWN, "it starts");
		int[] hits = {0};
		float[] last = {whole};
		// (held where it stands: the blows push it away)
		helper.onEachTick(() -> {
			foe.setPos(stand.x, stand.y, stand.z);
			if (foe.getHealth() < last[0]) {
				hits[0]++;
				last[0] = foe.getHealth();
			}
		});
		helper.runAfterDelay(ZFighterSwordTechnique.DURATION + 5, () -> {
			check(helper, hits[0] == ZFighterSwordTechnique.STRIKES + 1, "five strikes and the burst land: %s, %s of %s health left", hits[0], foe.getHealth(), whole);
			foe.discard();
			PowerFightTests.gone(helper, player);
			helper.succeed();
		});
	}

	@GameTest
	public void theKiWardTakesAShareOfWhatGetsPastTheGuard(GameTestHelper helper) {
		PowerFightTests.ground(helper);
		ServerPlayer player = PowerFightTests.holder(helper, "zfighter", ItemStack.EMPTY), foe = PowerFightTests.rival(helper);
		ServerLevel level = helper.getLevel();
		ZFighterPower.Live live = ZFighterPower.live(player);
		live.ki = 50.0F;
		// (a blow with no line for arms to meet)
		DamageSource blow = level.damageSources().indirectMagic(foe, foe);
		check(helper, ZFighterKiWard.soak(player, blow, 10.0F) == 10.0F, "no guard, no ward");
		check(helper, PowerFightTests.meets(helper, player, foe, 20), "the guard is up");
		live.ki = 50.0F;
		float left = ZFighterKiWard.soak(player, blow, 10.0F);
		check(helper, Math.abs(left - 10.0F * (1.0F - ZFighterKiWard.SHARE)) < 1.0E-4F && live.ki < 50.0F, "the ward takes its share for ki: %s left, %s ki", left, live.ki);
		live.ki = 50.0F;
		float health = player.getHealth();
		player.hurtServer(level, blow, 4.0F);
		check(helper, player.getHealth() < health && live.ki < 50.0F, "a real blow goes through it: %s health, %s ki", player.getHealth(), live.ki);
		live.ki = 0.0F;
		check(helper, ZFighterKiWard.soak(player, blow, 10.0F) == 10.0F, "no ki, no ward");
		live.ki = 50.0F;
		Vec3 behind = helper.absoluteVec(new Vec3(4.5, 1.0, 0.9));
		foe.setPos(behind.x, behind.y, behind.z);
		check(helper, ZFighterKiWard.soak(player, blow, 10.0F) == 10.0F, "nor from behind");
		PowerFightTests.gone(helper, player);
		PowerFightTests.pass(helper, 60, foe);
		helper.succeed();
	}

	@GameTest
	public void theApesTailBreaksSoftBlocksRoundWhatItHits(GameTestHelper helper) {
		PowerFightTests.ground(helper);
		Mob ape = helper.spawn(EntityTypes.HUSK, 1, 1, 1), struck = helper.spawn(EntityTypes.IRON_GOLEM, 4, 1, 4);
		ape.setNoAi(true);
		struck.setNoAi(true);
		helper.setBlock(5, 1, 4, Blocks.GLASS);
		helper.setBlock(4, 1, 5, Blocks.STONE);
		helper.setBlock(7, 1, 7, Blocks.GLASS);
		float whole = struck.getHealth();
		ApeMoves.tailRound(ape, helper.getLevel(), 1.0F, 6.0, 5.0F, e -> e == struck);
		check(helper, struck.getHealth() < whole, "struck");
		helper.assertBlockPresent(Blocks.AIR, 5, 1, 4);
		helper.assertBlockPresent(Blocks.STONE, 4, 1, 5);
		helper.assertBlockPresent(Blocks.GLASS, 7, 1, 7);
		check(helper, ape.getAttached(ApeMoves.ACTION).kind() == ApeMoves.TAIL, "and everyone sees the tail go round");
		ape.discard();
		struck.discard();
		helper.succeed();
	}
}
