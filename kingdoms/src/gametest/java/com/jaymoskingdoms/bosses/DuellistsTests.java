package com.jaymoskingdoms.bosses;

import com.jaymoskingdoms.Bloodshed;
import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.Heritage;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.SolmeriTests;
import com.jaymoskingdoms.Temperaments;
import com.jaymoskingdoms.Temperaments.Temperament;
import com.jaymoskingdoms.VillagerHeritage;
import com.jaymoskingdoms.fight.tactics.Blows;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.fight.tactics.FightRules;
import com.jaymoskingdoms.fight.tactics.FightSkill;
import com.jaymoskingdoms.fight.tactics.MobCombat;
import com.jaymoskingdoms.fight.tactics.MobShields;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.illager.Vindicator;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Game tests for what fighters do round their blows ({@link Duellists}): one for each, and that a switch turns its own off. */
public final class DuellistsTests {
	private static final String ALONE = "jaymoskingdoms-test:duellists";

	private static void floor(GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
	}

	private static void stand(GameTestHelper helper, Mob mob, double x, double z, float yaw) {
		// (to OffRoofs this floor is a roof: whoever comes in is put out on top of the room)
		Vec3 at = helper.absoluteVec(new Vec3(x, 1, z));
		mob.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		mob.setYHeadRot(yaw);
		mob.yBodyRot = yaw;
		mob.setOnGround(true);
	}

	private static Folk soldier(GameTestHelper helper, double x, double z, Temperament temperament) {
		Folk folk = helper.spawn(JaymosKingdoms.FOLK, new Vec3(x, 1, z), EntitySpawnReason.MOB_SUMMONED);
		VillagerHeritage.born(folk, Heritage.Kind.HEARTLANDER, null);
		stand(helper, folk, x, z, 0.0F);
		folk.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
		folk.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
		folk.setAttached(Temperaments.TEMPERAMENT, temperament.key());
		return folk;
	}

	/** One who stands there and takes it. */
	private static Husk foe(GameTestHelper helper, double x, double z) {
		Husk foe = helper.spawn(EntityTypes.HUSK, new Vec3(x, 1, z), EntitySpawnReason.MOB_SUMMONED);
		foe.setBaby(false);
		foe.setNoAi(true);
		stand(helper, foe, x, z, 180.0F);
		return foe;
	}

	private static double bearing(Mob mob, Mob foe) {
		return Math.toDegrees(Math.atan2(mob.getZ() - foe.getZ(), mob.getX() - foe.getX()));
	}

	@GameTest(environment = ALONE, maxTicks = 300)
	public void afterABlowItGoesRound(GameTestHelper helper) {
		floor(helper);
		// (the hotheaded never step back, so this is the circle alone)
		Folk soldier = soldier(helper, 3.5, 2.0, Temperament.HOTHEADED);
		Husk foe = foe(helper, 3.5, 4.0);
		double[] seen = {Double.NaN, 0.0};
		helper.onEachTick(() -> {
			foe.setHealth(foe.getMaxHealth());
			Comrades.aim(soldier, foe);
			if (Blows.lastBlow(soldier) > 0) {
				double now = bearing(soldier, foe);
				if (Double.isNaN(seen[0])) {
					seen[0] = now;
				}
				seen[1] = Math.max(seen[1], Math.abs(net.minecraft.util.Mth.wrapDegrees(now - seen[0])));
			}
		});
		helper.succeedWhen(() -> {
			helper.assertFalse(Double.isNaN(seen[0]), "it never struck");
			helper.assertTrue(seen[1] > 25.0, "it went only " + seen[1] + " degrees round its foe");
		});
	}

	@GameTest(environment = "jaymoskingdoms-test:duel_retreat", maxTicks = 400)
	public void theCarefulStepOutOfReach(GameTestHelper helper) {
		floor(helper);
		// (in the middle of the floor: room to step back whichever side it has come round to)
		Folk soldier = soldier(helper, 4.0, 2.5, Temperament.SUSPICIOUS);
		Husk foe = foe(helper, 4.0, 4.0);
		// Keep the target planted so that the measured gap comes from the retreat alone.
		foe.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1.0);
		// (Powers wounds each part of a body, which setHealth doesn't mend: a few blows would fell it, and end the fight)
		foe.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, MobEffectInstance.INFINITE_DURATION, 4, false, false));
		double[] most = {0.0, 0.0, Double.NaN, Double.NaN};
		helper.onEachTick(() -> {
			foe.setHealth(foe.getMaxHealth());
			Comrades.aim(soldier, foe);
			if (Blows.backing(soldier)) {
				most[0] = Math.max(most[0], MobCombat.gap(soldier, foe) - Blows.hitReach(soldier));
				if (!Double.isNaN(most[2])) {
					most[1] = Math.max(most[1], Math.hypot(soldier.getX() - most[2], soldier.getZ() - most[3]));
				}
			}
			most[2] = soldier.getX();
			most[3] = soldier.getZ();
			helper.assertTrue(most[1] < 0.3, "it stepped back at " + most[1] + " blocks a tick");
		});
		helper.succeedWhen(() -> helper.assertTrue(most[0] > 0.8, "it only got " + most[0] + " blocks out of reach, last blow " + (helper.getLevel().getGameTime() - Blows.lastBlow(soldier)) + " ticks ago, its foe " + (foe.isAlive() ? "standing" : "dead")));
	}

	@GameTest(environment = "jaymoskingdoms-test:duel_approach", maxTicks = 200)
	public void aSkilledOneComesRound(GameTestHelper helper) {
		floor(helper);
		Folk skilled = soldier(helper, 3.5, 0.8, Temperament.DUTIFUL);
		Husk foe = foe(helper, 3.5, 7.2);
		// Coming round starts only once the fighter has a path towards its foe.
		skilled.setAttached(FightSkill.SKILL, FightSkill.VETERAN);
		Comrades.aim(skilled, foe);
		helper.assertTrue(skilled.getNavigation().moveTo(foe, 1.0), "the veteran needs a clear approach");
		double line = skilled.getX();
		double[] most = {0.0};
		helper.onEachTick(() -> {
			// (looked at again now and then, a soldier of no rank would be judged green)
			skilled.setAttached(FightSkill.SKILL, FightSkill.VETERAN);
			Comrades.aim(skilled, foe);
			if (MobCombat.gap(skilled, foe) > Duellists.SPIRAL_IN) {
				most[0] = Math.max(most[0], Math.abs(skilled.getX() - line));
			}
		});
		helper.succeedWhen(() -> helper.assertTrue(most[0] > 0.6, "it strayed only " + most[0] + " blocks off the straight way in"));
	}

	/** With the switch off nothing comes of an opening; with it on the guard comes down and the blow is due at once, and not again straight after. */
	@GameTest(environment = ALONE)
	public void aTurnedBackIsPunishedUnlessItsSwitchIsOff(GameTestHelper helper) {
		floor(helper);
		ServerLevel level = helper.getLevel();
		Folk soldier = soldier(helper, 3.5, 3.5, Temperament.DUTIFUL);
		soldier.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
		ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(3.5, 1, 4.9));
		try {
			MobShields.snap(soldier, 60);
			helper.assertTrue(MobShields.guarding(soldier), "its guard isn't up");
			level.getGameRules().set(FightRules.PUNISHING, false, level.getServer());
			Duellists.punish(soldier, player);
			helper.assertTrue(MobShields.guarding(soldier), "it punished a turned back with the switch off");
			level.getGameRules().set(FightRules.PUNISHING, true, level.getServer());
			player.setYRot(180.0F);
			player.setYHeadRot(180.0F);
			Duellists.punish(soldier, player);
			helper.assertTrue(MobShields.guarding(soldier), "it punished one who faces it");
			player.setYRot(0.0F);
			player.setYHeadRot(0.0F);
			Duellists.punish(soldier, player);
			helper.assertFalse(MobShields.guarding(soldier), "its guard stayed up before a turned back");
			helper.assertTrue(MobShields.countering(soldier), "its blow isn't due at once");
			MobShields.snap(soldier, 60);
			Duellists.punish(soldier, player);
			helper.assertTrue(MobShields.guarding(soldier), "it punished twice running");
		} finally {
			level.getGameRules().set(FightRules.PUNISHING, true, level.getServer());
			level.getServer().getPlayerList().remove(player);
		}
		helper.succeed();
	}

	@GameTest(environment = ALONE, maxTicks = 40)
	public void aHardBlowPutsOffItsNext(GameTestHelper helper) {
		floor(helper);
		ServerLevel level = helper.getLevel();
		Folk hard = soldier(helper, 1.5, 3.5, Temperament.DUTIFUL), light = soldier(helper, 5.5, 3.5, Temperament.DUTIFUL);
		Husk foe = foe(helper, 3.5, 3.5);
		ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(3.5, 1, 1.0));
		for (Folk folk : new Folk[] {hard, light}) {
			folk.setNoAi(true);
			Comrades.aim(folk, foe);
			helper.assertFalse(Blows.holds(folk, foe), "its blow was held before anything struck it");
		}
		hard.hurtServer(level, level.damageSources().playerAttack(player), hard.getMaxHealth() * 0.5F);
		light.hurtServer(level, level.damageSources().playerAttack(player), light.getMaxHealth() * 0.05F);
		level.getServer().getPlayerList().remove(player);
		helper.assertTrue(hard.getHealth() < hard.getMaxHealth() && light.getHealth() < light.getMaxHealth(), "the blows never landed");
		helper.runAfterDelay(5, () -> {
			helper.assertTrue(Blows.holds(hard, foe), "a hard blow didn't put off its next");
			helper.assertFalse(Blows.holds(light, foe), "a light one did");
		});
		helper.runAfterDelay(20, () -> {
			helper.assertFalse(Blows.holds(hard, foe), "it is still put off");
			helper.succeed();
		});
	}

	@GameTest(environment = "jaymoskingdoms-test:raid_nerve", maxTicks = 200)
	public void theTimidRunWhenTheirCaptainFalls(GameTestHelper helper) {
		floor(helper);
		ServerLevel level = helper.getLevel();
		Vindicator captain = raider(helper, 3.5, Temperament.PROUD), timid = raider(helper, 1.5, Temperament.TIMID), brave = raider(helper, 5.5, Temperament.BRAVE);
		// (as a patrol's is made: his banner always drops, and is gone by the time he is known to be dead)
		captain.setPatrolLeader(true);
		captain.setItemSlot(EquipmentSlot.HEAD, Raid.getOminousBannerInstance(level.registryAccess().lookupOrThrow(Registries.BANNER_PATTERN)));
		captain.setDropChance(EquipmentSlot.HEAD, 2.0F);
		ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(3.5, 1, 6.5));
		int[] tick = {0};
		helper.onEachTick(() -> {
			// (more than once: a foe may go down before he dies)
			if (tick[0]++ % 12 == 2 && captain.isAlive()) {
				captain.hurtServer(level, level.damageSources().playerAttack(player), 1000.0F);
			}
		});
		helper.runAtTickTime(198, () -> level.getServer().getPlayerList().remove(player));
		helper.succeedWhen(() -> {
			helper.assertFalse(captain.isAlive(), "their captain still stands");
			helper.assertTrue(Bloodshed.routed(timid), "the timid one stood");
			helper.assertFalse(Bloodshed.routed(brave), "the brave one ran");
			level.getServer().getPlayerList().remove(player);
		});
	}

	private static Vindicator raider(GameTestHelper helper, double x, Temperament temperament) {
		Vindicator raider = helper.spawn(EntityTypes.VINDICATOR, new Vec3(x, 1, 2.5), EntitySpawnReason.MOB_SUMMONED);
		raider.setNoAi(true);
		// A summoned raider can already be a captain. Only the one given the banner leads here.
		raider.setPatrolLeader(false);
		raider.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
		stand(helper, raider, x, 2.5, 0.0F);
		raider.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_AXE));
		raider.setAttached(Temperaments.TEMPERAMENT, temperament.key());
		return raider;
	}
}
