package com.jaymospowers.core.wounds;

import com.jaymospowers.core.HoldProgress;
import com.jaymospowers.core.finisher.ExecutionLock;
import com.jaymospowers.fight.MonsterBlowTests;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Down: the one kick, who else has it, a revive a blow breaks off, and foes coming to finish you. */
public final class DownedRulesTests {
	private static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static void floor(GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(x, 0, z, Blocks.STONE);
			}
		}
	}

	private static ServerPlayer player(GameTestHelper helper, double x, double z) {
		ServerPlayer player = MonsterBlowTests.real(helper);
		Vec3 at = helper.absoluteVec(new Vec3(x, 1.0, z));
		player.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		player.setOnGround(true);
		return player;
	}

	private static <T extends Mob> T mob(GameTestHelper helper, EntityType<T> type, double x, double z, boolean still) {
		T mob = helper.spawn(type, new Vec3(x, 1.0, z), EntitySpawnReason.MOB_SUMMONED);
		mob.setNoAi(still);
		mob.setPersistenceRequired();
		mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200.0);
		mob.setHealth(200.0F);
		return mob;
	}

	/** {@code body} down and awake, as though it fell {@code ago} ticks since. */
	private static void down(LivingEntity body, long ago) {
		body.setHealth(Math.min(6.0F, body.getMaxHealth()));
		body.setAttached(Downed.DOWNED, body.level().getGameTime() - ago << 1);
	}

	@GameTest(maxTicks = 60)
	public void theKickShovesThemBackAndHurtsNobody(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = player(helper, 4.5, 3.0);
		Mob foe = mob(helper, EntityTypes.PILLAGER, 4.5, 4.4, true);
		check(helper, !DownKick.kick(player), "nobody kicks from their feet");
		down(player, 0);
		helper.startSequence().thenExecuteAfter(2, () -> {
			check(helper, DownKick.able(player), "down, awake and whole, they can kick");
			check(helper, DownKick.kick(player), "a foe stands over them");
			check(helper, !DownKick.kick(player), "one kick at a time");
		}).thenExecuteAfter(DownKick.WINDUP + 1, () -> {
			check(helper, foe.getDeltaMovement().z > 0.2, "it's sent back a step: %s", foe.getDeltaMovement());
			check(helper, foe.getHealth() == 200.0F, "and not hurt: %s", foe.getHealth());
		}).thenExecuteAfter(DownedFight.KICK_SHOWN + 2, () -> {
			check(helper, DownedFight.act(player) == null, "the leg's down again");
			check(helper, !DownKick.kick(player), "and spent for now");
			DownKick.ready(player);
			check(helper, DownKick.kick(player), "ready, it goes again");
			foe.discard();
			helper.getLevel().getServer().getPlayerList().remove(player);
		}).thenSucceed();
	}

	@GameTest(maxTicks = 40)
	public void withNobodyThereNothingIsSpent(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = player(helper, 4.5, 3.0);
		Mob far = mob(helper, EntityTypes.PILLAGER, 4.5, 7.0, true);
		Mob friend = mob(helper, EntityTypes.VILLAGER, 5.5, 3.0, true);
		down(player, 0);
		helper.startSequence().thenExecuteAfter(2, () -> {
			check(helper, !DownKick.kick(player), "out of reach, and a villager beside them is no foe");
			far.setPos(helper.absoluteVec(new Vec3(4.5, 1.0, 4.4)));
			check(helper, DownKick.kick(player), "the leg was still ready");
			far.discard();
			friend.discard();
			helper.getLevel().getServer().getPlayerList().remove(player);
		}).thenSucceed();
	}

	@GameTest(maxTicks = 160)
	public void aTrainedFoeKicksFromTheGround(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = player(helper, 4.5, 4.5);
		player.setHealth(player.getMaxHealth());
		Mob soldier = mob(helper, EntityTypes.PILLAGER, 4.5, 3.2, false);
		Mob villager = mob(helper, EntityTypes.VILLAGER, 1.5, 1.5, false);
		check(helper, DownedFight.trained(soldier), "a pillager knows how to fight");
		check(helper, !DownedFight.trained(villager), "a villager doesn't");
		villager.discard();
		down(soldier, 0);
		soldier.setLastHurtByMob(player);
		boolean[] kicked = {false};
		helper.onEachTick(() -> {
			// (held where they are till the kick comes)
			if (!kicked[0]) {
				Vec3 at = soldier.position().add(0.0, 0.0, 1.3);
				player.setPos(at.x, at.y, at.z);
				kicked[0] = DownedFight.act(soldier) == DownedFight.Act.KICK;
			}
		});
		helper.succeedWhen(() -> {
			check(helper, kicked[0] && com.jaymospowers.power.darktide.DarktideStatus.stunned(player), "it rolls over and kicks them off");
			check(helper, player.getHealth() == player.getMaxHealth(), "with no harm done");
			soldier.discard();
			helper.getLevel().getServer().getPlayerList().remove(player);
		});
	}

	@GameTest(maxTicks = 300)
	public void aDownedArcherAimsAWhileThenShoots(GameTestHelper helper) {
		aimsAndShoots(helper, new ItemStack(Items.BOW));
	}

	@GameTest(maxTicks = 300)
	public void aDownedCrossbowmanAimsAWhileThenShoots(GameTestHelper helper) {
		aimsAndShoots(helper, new ItemStack(Items.CROSSBOW));
	}

	private static void aimsAndShoots(GameTestHelper helper, ItemStack weapon) {
		floor(helper);
		ServerPlayer player = player(helper, 4.5, 7.0);
		player.setHealth(player.getMaxHealth());
		Mob archer = mob(helper, EntityTypes.PILLAGER, 4.5, 1.0, false);
		archer.setItemInHand(InteractionHand.MAIN_HAND, weapon);
		down(archer, 0);
		archer.setLastHurtByMob(player);
		long[] began = {0L};
		boolean[] shot = {false};
		helper.onEachTick(() -> {
			long now = helper.getLevel().getGameTime();
			if (shot[0]) {
				return;
			}
			if (began[0] == 0L && DownedFight.act(archer) == DownedFight.Act.AIM) {
				began[0] = DownedFight.actSince(archer);
				check(helper, DownedLie.onBack(archer) && archer.isUsingItem(), "on its back, the weapon drawn");
			}
			var arrows = helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.projectile.arrow.Arrow.class, archer.getBoundingBox().inflate(12.0), a -> a.getOwner() == archer);
			if (!arrows.isEmpty()) {
				long aimed = now - began[0];
				check(helper, began[0] > 0L && aimed >= DownedFight.AIM_LEAST - 1 && aimed <= DownedFight.AIM_MOST + 2, "it shoots after three to eight seconds, not %s ticks", aimed);
				shot[0] = true;
				archer.discard();
				arrows.forEach(net.minecraft.world.entity.Entity::discard);
				helper.getLevel().getServer().getPlayerList().remove(player);
			}
		});
		helper.succeedWhen(() -> check(helper, shot[0], "a shot from the ground"));
	}

	@GameTest(maxTicks = 160)
	public void aBlowBreaksOffAReviveAndKeepsWhatWasDone(GameTestHelper helper) {
		floor(helper);
		ServerPlayer lying = player(helper, 4.5, 3.0), medic = player(helper, 4.5, 4.2);
		medic.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD, 4));
		Mob foe = mob(helper, EntityTypes.PILLAGER, 1.0, 7.0, true);
		down(lying, 0);
		String job = Downed.reviveJob(lying);
		boolean[] at = {true};
		int[] kept = {0};
		helper.onEachTick(() -> {
			if (at[0]) {
				Downed.reviveChosen(medic, lying);
			}
		});
		helper.startSequence().thenExecuteAfter(30, () -> {
			kept[0] = HoldProgress.get(medic.getUUID(), job);
			check(helper, kept[0] > 5, "they're being brought round: %s", kept[0]);
			medic.hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(foe), 1.0F);
			check(helper, !Downed.reviveChosen(medic, lying), "one blow breaks it off");
			check(helper, HoldProgress.get(medic.getUUID(), job) == kept[0], "and what was done is kept: %s", HoldProgress.get(medic.getUUID(), job));
			at[0] = false;
		}).thenExecuteAfter(20, () -> {
			check(helper, Downed.isDowned(lying), "still down");
			at[0] = true;
		}).thenExecuteAfter(10, () -> {
			check(helper, HoldProgress.get(medic.getUUID(), job) > kept[0], "it goes on from there: %s after %s", HoldProgress.get(medic.getUUID(), job), kept[0]);
			at[0] = false;
			foe.discard();
			helper.getLevel().getServer().getPlayerList().remove(lying);
			helper.getLevel().getServer().getPlayerList().remove(medic);
		}).thenSucceed();
	}

	@GameTest(maxTicks = 200)
	public void oneFoeComesAfterTenSecondsAndAKickSparesYou(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = player(helper, 4.5, 3.0);
		Mob one = mob(helper, EntityTypes.VINDICATOR, 4.5, 4.6, true), two = mob(helper, EntityTypes.VINDICATOR, 6.0, 3.0, true);
		down(player, 0);
		one.setTarget(player);
		two.setTarget(player);
		helper.startSequence().thenExecuteAfter(25, () -> {
			check(helper, !MobExecutions.doomed(player), "nobody comes at once");
			player.setAttached(Downed.DOWNED, helper.getLevel().getGameTime() - MobExecutions.GRACE_TICKS << 1);
			one.setNoAi(false);
			two.setNoAi(false);
			one.setTarget(player);
			two.setTarget(player);
		}).thenWaitUntil(() -> check(helper, player.hasAttached(ExecutionLock.HELD), "one of them comes to finish them")).thenExecute(() -> {
			check(helper, MobExecutions.busy(one) != MobExecutions.busy(two), "only one of them");
			DownKick.ready(player);
			check(helper, DownKick.kick(player), "they kick out");
			check(helper, !MobExecutions.doomed(player) && !ExecutionLock.locked(player), "and are spared");
			check(helper, player.isAlive() && player.hasAttached(ExecutionLock.THREW_OFF), "it's thrown off them");
			one.discard();
			two.discard();
			helper.getLevel().getServer().getPlayerList().remove(player);
		}).thenSucceed();
	}
}
