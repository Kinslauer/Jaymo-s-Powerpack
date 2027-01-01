package com.jaymospowers.core.finisher;

import static com.jaymospowers.core.finisher.FinisherStand.body;
import static com.jaymospowers.core.finisher.FinisherStand.check;
import static com.jaymospowers.core.finisher.FinisherStand.floor;
import static com.jaymospowers.core.finisher.FinisherStand.leave;
import static com.jaymospowers.core.finisher.FinisherStand.player;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.finisher.scene.Stage;
import com.jaymospowers.core.gifted.Gifted;
import com.jaymospowers.core.wounds.MobExecutions;
import com.jaymospowers.power.web.SuitFinishersTests;
import com.jaymospowers.power.web.WebBehemoth;
import com.jaymospowers.power.web.WebPower;
import com.jaymospowers.power.web.WebSymbioteBlob;
import com.jaymospowers.power.web.WebSymbioteStrain;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

/** People a symbiote has taken doing the tendrils' finishers to you, and those with the Web its own: only with a heart or less left, and you can get out of it. */
public final class MobFinishersTests {
	private static final AttributeModifier HARMLESS = new AttributeModifier(JaymosPowers.id("test_harmless"), -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);

	private static Mob taken(GameTestHelper helper, ServerPlayer player) {
		Mob mob = body(helper, EntityTypes.VINDICATOR, 3.5, 1.0, 4.6);
		SuitFinishersTests.take(helper.getLevel(), mob, WebSymbioteStrain.BLACK);
		mob.setNoAi(false);
		mob.setTarget(player);
		return mob;
	}

	/** And nothing that had them is left about, to go for the other tests' people. */
	private static void clear(GameTestHelper helper, ServerPlayer player) {
		helper.getLevel().getEntitiesOfClass(WebSymbioteBlob.class, player.getBoundingBox().inflate(48.0)).forEach(e -> e.discard());
	}

	/** It's kept on you, its tendrils' lash and slam stopped and its fists harmless: one of those would down you before it could begin. */
	private static void fight(Mob mob, ServerPlayer player) {
		mob.removeAttached(WebBehemoth.STRIKE);
		mob.removeAttached(WebBehemoth.SLAM);
		mob.getAttribute(Attributes.ATTACK_DAMAGE).addOrUpdateTransientModifier(HARMLESS);
		if (!MobExecutions.busy(mob)) {
			mob.setTarget(player);
			mob.setPos(player.getX(), player.getY(), player.getZ() + 1.8);
			mob.setDeltaMovement(0.0, 0.0, 0.0);
		}
	}

	@GameTest(environment = "jaymospowers-test:taken_people", maxTicks = 200)
	public void onlyWithAHeartLeft(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = player(helper, 3.5, 2.6, false);
		Mob mob = taken(helper, player);
		boolean[] had = {false, false};
		float[] hearts = {20.0F};
		helper.onEachTick(() -> {
			fight(mob, player);
			if (helper.getTick() < 40) {
				player.setHealth(6.0F);
				had[0] |= Finishers.of(mob) != null;
			} else if (player.isAlive() && Finishers.of(mob) == null && !had[1]) {
				player.setHealth(2.0F);
			}
			had[1] |= Finishers.of(mob) != null && Finishers.of(mob).type().suit() && Stage.of(mob) != null;
		});
		helper.succeedWhen(() -> {
			check(helper, !had[0], "never with three hearts");
			check(helper, had[1], "with one, it has you (its health %s, hurt by %s, yours %s)", mob.getHealth(), mob.getLastDamageSource(), player.getHealth());
			// (or left for dead: a mob's killing is rolled on as any death of yours is)
			check(helper, player.isDeadOrDying() || com.jaymospowers.core.wounds.Mortality.waking(player), "and that's the end of you");
			check(helper, Finishers.of(mob) == null && Stage.of(mob) == null && !MobExecutions.busy(mob), "it plays out and lets go");
			clear(helper, player);
			leave(helper, mob, player);
		});
	}

	@GameTest(environment = "jaymospowers-test:taken_people", maxTicks = 200)
	public void soDoThoseGiftedWithTheWeb(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = player(helper, 3.5, 2.6, false);
		Mob mob = body(helper, EntityTypes.VINDICATOR, 3.5, 1.0, 4.4), plain = body(helper, EntityTypes.VINDICATOR, 5.0, 1.0, 2.6);
		mob.setAttached(Gifted.GIFT, new Gifted.Gift(WebPower.INSTANCE.id(), false, 0, 0, 0, 0));
		mob.setNoAi(false);
		plain.setTarget(player);
		boolean[] had = {false, false};
		helper.onEachTick(() -> {
			if (!had[0]) {
				fight(mob, player);
				player.setHealth(2.0F);
			}
			had[0] |= Finishers.of(mob) != null && Finishers.of(mob).type().scene() && !Finishers.of(mob).type().suit();
			had[1] |= Finishers.of(plain) != null;
		});
		helper.succeedWhen(() -> {
			check(helper, had[0] && !had[1], "they do, and nobody else does: %s, %s", had[0], had[1]);
			check(helper, player.isDeadOrDying() || com.jaymospowers.core.wounds.Mortality.waking(player), "and that's the end of you");
			check(helper, Finishers.of(mob) == null && Stage.of(mob) == null, "it plays out");
			clear(helper, player);
			leave(helper, mob, plain, player);
		});
	}

	@GameTest(environment = "jaymospowers-test:taken_people", maxTicks = 120)
	public void struggledOutOf(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = player(helper, 3.5, 2.6, false);
		Mob mob = taken(helper, player);
		boolean[] had = {false};
		helper.onEachTick(() -> {
			if (!had[0]) {
				fight(mob, player);
				player.setHealth(2.0F);
			}
			had[0] |= Finishers.of(mob) != null;
			if (Finishers.of(mob) != null) {
				for (int i = 0; i < 6; i++) {
					ExecutionLock.struggled(player);
				}
			}
		});
		helper.succeedWhen(() -> {
			check(helper, had[0] && Finishers.of(mob) == null && Stage.of(mob) == null, "it had you, and you got out");
			check(helper, player.isAlive() && !ExecutionLock.locked(player), "alive, and free");
			check(helper, player.getAttributeValue(Attributes.MOVEMENT_SPEED) > 0.0, "and can walk");
			clear(helper, player);
			leave(helper, mob, player);
		});
	}
}
