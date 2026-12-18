package com.jaymoskitchen.client.combat;

import com.jaymoskitchen.combat.KitchenCombat;
import com.jaymoskitchen.freerun.KitchenFreerun;

/** The client half of Kitchen's combat ({@link KitchenCombat}): keys, poses, effects and the combat mode, in Powers' order. */
public final class KitchenCombatClient {
	private KitchenCombatClient() {
	}

	public static void init() {
		if (!KitchenFreerun.enabled()) {
			return;
		}
		com.jaymoskitchen.pw.client.combat.HitShareClient.register();
		com.jaymoskitchen.pw.client.LockOnClient.init();
		// (the interact key leaves your fight's lock-on alone, and outlines nothing living in combat mode)
		net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().put(com.jaymoskitchen.client.interact.InteractKey.KITCHEN_FIGHTING,
			(java.util.function.Predicate<net.minecraft.world.entity.Entity>) e -> e.getId() == com.jaymoskitchen.pw.client.LockOnClient.heldId());
		net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().put(com.jaymoskitchen.client.interact.InteractKey.KITCHEN_COMBAT_MODE,
			(java.util.function.BooleanSupplier) com.jaymoskitchen.pw.client.combat.CombatModeClient::active);
		com.jaymoskitchen.pw.client.combat.GuardClient.init();
		com.jaymoskitchen.pw.client.combat.FieryCombatClient.init();
		com.jaymoskitchen.pw.client.combat.PostureBar.init();
		com.jaymoskitchen.pw.client.StruggleKeys.register();
		com.jaymoskitchen.pw.client.combat.GrappleClient.init();
		com.jaymoskitchen.pw.client.combat.WeaponThrowClient.init();
		// the air combo: the enemy step, the spring up after your launcher and the air dash
		com.jaymoskitchen.pw.client.jump.EnemyStepClient.init();
		net.minecraft.client.renderer.entity.EntityRenderers.register(com.jaymoskitchen.pw.armory.ThrownWeapon.TYPE,
			com.jaymoskitchen.pw.client.armory.ThrownWeaponRenderer::new);
		com.jaymoskitchen.pw.client.armory.LodgedLayer.register();
		com.jaymoskitchen.pw.client.armory.LodgedSway.init();
		com.jaymoskitchen.pw.client.finisher.FinisherPose.register();
		com.jaymoskitchen.pw.client.finisher.FinisherClient.register();
		// the execution camera's cuts round an execution (yours, or one done to you)
		com.jaymoskitchen.pw.client.finisher.ExecutionCamera.register();
		com.jaymoskitchen.pw.client.HandsOff.register();
		com.jaymoskitchen.pw.client.combat.GuardKeyClient.init();
		// (Andy, 2026-12-18) with F held, a quick flick of the view up or down steps the guard's line
		com.jaymoskitchen.pw.client.combat.GuardFlick.init();
		com.jaymoskitchen.pw.client.combat.GroundStabClient.init();
		com.jaymoskitchen.pw.client.combat.CritPunchClient.init();
		com.jaymoskitchen.pw.client.combat.IncomingBlowsClient.init();
		com.jaymoskitchen.pw.client.combat.CrowdTurnClient.init();
		com.jaymoskitchen.pw.client.combat.TellGlintParticle.register();
		com.jaymoskitchen.pw.client.combat.ShieldBangClient.init();
		com.jaymoskitchen.pw.client.combat.ShoveClient.init();
		com.jaymoskitchen.pw.client.combat.BashClient.init();
		com.jaymoskitchen.pw.client.combat.ClashFxClient.init();
		com.jaymoskitchen.pw.client.fx.MagicFxClient.init();
		com.jaymoskitchen.pw.client.ScreenShake.init();
		com.jaymoskitchen.pw.client.ui.ScreenMotion.init();
		com.jaymoskitchen.pw.client.combat.BlowTooltips.init();
		com.jaymoskitchen.pw.client.HitStopClient.init();
		com.jaymoskitchen.pw.client.combat.HitWeightClient.init();
		com.jaymoskitchen.pw.client.HitReactionsClient.init();
		// Kitchen's own combat mode: the grave key, the string's clicks and the launcher
		com.jaymoskitchen.pw.client.combat.CombatModeClient.init();
	}
}
