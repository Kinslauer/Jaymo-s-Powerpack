package com.jaymospowers.client.combat;

import com.jaymospowers.client.compat.ComboClashClient;
import com.jaymospowers.combat.Seize;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Your side of the grapple ({@link Seize}). While the grab sweeps your view is turned onto the foe and the buttons do
 * nothing (you're committed; so too while the hands are drawn back, and while you stumble after a miss). Once it's in your hands the attack and use buttons are the grapple's: each press and
 * let-go is sent to the server, which times them (a tap of attack is a jab, a held one a punch or slam, use a throw).
 * A button already down when the grab lands has to be let go first, so the press that started it doesn't throw at once.
 */
public final class GrappleClient {
	/** How much of the way to the foe the view turns each tick while the grab winds up. */
	static final float TURN = 0.45F;

	private static boolean attackDown, useDown, attackArmed, useArmed;

	private GrappleClient() {
	}

	public static void init() {
		ClientPreAttackCallback.EVENT.register(ComboClashClient.BEFORE_CLASH, (minecraft, player, clicks) -> Seize.grappling(player) || pinned);
		ClientTickEvents.START_CLIENT_TICK.register(ComboClashClient.BEFORE_CLASH, GrappleClient::tick);
		ClientTickEvents.START_CLIENT_TICK.register(ComboClashClient.BEFORE_CLASH, GrappleClient::held);
	}

	/** Whether you're held in someone's grapple now (your keys do nothing but Sneak, the struggle). */
	public static boolean pinned() {
		return pinned;
	}

	private static boolean pinned;

	/**
	 * Held in a player's grapple (Seize): no key answers (GrappledInputMixin stops the walk), the clicks are dropped,
	 * and each fresh press of jump, Sneak, a walk key or a swing at nothing ({@link com.jaymospowers.client.StruggleKeys}) is a
	 * heave against the hold, sent to the server, which counts them.
	 */
	private static void held(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		pinned = player != null && Seize.holderOf(player) != null;
		if (!pinned) {
			return;
		}
		while (minecraft.options.keyAttack.consumeClick()) {
			// dropped
		}
		while (minecraft.options.keyUse.consumeClick()) {
			// dropped
		}
		minecraft.options.keyUse.setDown(false);
		boolean heave = com.jaymospowers.client.StruggleKeys.pressed();
		while (minecraft.options.keyShift.consumeClick()) {
			heave = true;
		}
		if (heave && minecraft.gui.screen() == null) {
			ClientPlayNetworking.send(new Seize.Struggle());
			com.jaymospowers.client.FirstPersonArms.heaved();
			// the limp body hanging from their hands thrashes, arms and legs (Andy: "their legs and arms should flail")
			com.jaymospowers.power.web.KitchenCompat.flailLimp(1.0F);
		}
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		Seize.Grab grab = player == null ? null : player.getAttached(Seize.GRAB);
		if (grab == null || minecraft.gui.screen() != null) {
			attackArmed = useArmed = false;
			attackDown = useDown = false;
			return;
		}
		// the clicks are the grapple's: none waits to fire once it's over
		while (minecraft.options.keyAttack.consumeClick()) {
			// dropped
		}
		while (minecraft.options.keyUse.consumeClick()) {
			// dropped
		}
		if (grab.phase() == Seize.CHARGE || grab.phase() == Seize.READY || grab.phase() == Seize.MISS) {
			// (the hands drawn back, the sweep, or the stumble after a miss: committed, nothing else answers)
			attackArmed = useArmed = false;
			face(player, player.level().getEntity(grab.target()));
			return;
		}
		boolean attack = minecraft.options.keyAttack.isDown(), use = minecraft.options.keyUse.isDown();
		attackArmed |= !attack;
		useArmed |= !use;
		if (attackArmed && attack != attackDown) {
			ClientPlayNetworking.send(new Seize.Press(0, attack));
		}
		if (useArmed && use != useDown) {
			ClientPlayNetworking.send(new Seize.Press(1, use));
		}
		attackDown = attackArmed && attack;
		useDown = useArmed && use;
	}

	/** Turns the view onto {@code foe}'s chest, most of the way each tick. */
	private static void face(LocalPlayer player, Entity foe) {
		if (foe == null) {
			return;
		}
		Vec3 to = foe.getBoundingBox().getCenter().add(0.0, foe.getBbHeight() * 0.2, 0.0).subtract(player.getEyePosition());
		float yaw = (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
		float pitch = (float) -(Mth.atan2(to.y, to.horizontalDistance()) * Mth.RAD_TO_DEG);
		player.setYRot(player.getYRot() + Mth.wrapDegrees(yaw - player.getYRot()) * TURN);
		player.setXRot(Mth.clamp(player.getXRot() + (pitch - player.getXRot()) * TURN, -90.0F, 90.0F));
		player.setYHeadRot(player.getYRot());
	}
}
