package com.jaymospowers.client.mixin;

import com.jaymospowers.api.Power;
import com.jaymospowers.api.PowerKey;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.SelfRevive;
import java.util.Set;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * (0.15.31) Downed, all you can do is crawl. Andy (2026-10-21): "when players are downed, they should not be able to use
 * powers, or really do anything but crawl". While the local player is down, every key that acts reads as up and its
 * presses are swallowed: Jump, Sprint, attack, use, pick, drop, swap hands, and every one of ours (the ability keys, Mode,
 * Ultimate, Dodge, Crawl, the menu...). A key already held counts as let go, so a held ability ends. Moving (and the
 * double-tap roll on A / D), Sneak (held to give up), looking about, the hotbar, chat and the menus still work. (0.15.83) So
 * does any ability key the power keeps live ({@link Power#usableDowned}): Chrono's Rewind, which gets you back up.
 * (0.15.89) Andy: "downed players underwater are able to swim as of right now ... you should just ragdoll, and float". In
 * water the moving keys go too ({@link #MOVING}): no swimming, you float limp (Kitchen's ragdoll, see
 * {@code KitchenCompat.registerRagdollHolds}; without it, {@code CrawlTaps} floats you up).
 * (Andy 2026-12-09, Kingdoms' hail picks b2, f4) Awake and down, the lock-on key stays live when Kingdoms is there
 * ({@link com.jaymospowers.client.LockOnClient#downedHails}), to hold someone for the hail wheel; and while that wheel is up
 * ({@link com.jaymospowers.client.LockOnClient#hailWheelUp}) a press of attack or use gets through to it (to pick, and to
 * go back), though neither reads as held.
 * A press of attack is the one kick a downed player has ({@link com.jaymospowers.core.wounds.DownKick}).
 */
@Mixin(KeyMapping.class)
abstract class DownedKeysMixin {
	/** Vanilla's keys that act in the world. */
	private static final Set<String> ACTING = Set.of("key.jump", "key.sprint", "key.attack", "key.use", "key.pickItem", "key.drop",
		"key.swapOffhand");
	/** (0.15.89) Vanilla's moving keys, swallowed too while down in water (no swimming). */
	private static final Set<String> MOVING = Set.of("key.forward", "key.back", "key.left", "key.right");
	/** Every key of ours starts with this. */
	private static final String OURS = "key.jaymospowers.";
	/** The lock-on key's name ({@code LockOnClient}). */
	private static final String LOCK_ON = "key.jaymospowers.lock_on";
	/**
	 * The ] key's name ({@code MeditateClient}): (Andy's survival picks, 2026-12-21) awake and down, it opens the wheel's
	 * Downed ring (Hold wound, Tear a rag), all the wheel offers while you lie there.
	 */
	private static final String WHEEL = "key.jaymospowers.sit";

	@Shadow
	@Final
	private String name;

	@Shadow
	private int clickCount;

	@Inject(method = "isDown", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$downedIsDown(CallbackInfoReturnable<Boolean> cir) {
		if (this.deadWhileDown()) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "consumeClick", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$downedClick(CallbackInfoReturnable<Boolean> cir) {
		if (this.deadWhileDown() && !this.forHailWheel()) {
			if (this.clickCount > 0 && "key.attack".equals(this.name)) {
				com.jaymospowers.client.wounds.DownKickClient.press();
			}
			// (the press is spent, not saved for when they're up)
			this.clickCount = 0;
			cir.setReturnValue(false);
		}
	}

	private boolean deadWhileDown() {
		if (MOVING.contains(this.name)) {
			LocalPlayer player = Minecraft.getInstance().player;
			// (out of their body the moving keys steer the ghost, wherever the body floats: OutOfBodyClient)
			return player != null && Downed.isDowned(player) && Downed.adrift(player)
				&& !com.jaymospowers.client.wounds.OutOfBodyClient.drifting();
		}
		if (!this.name.startsWith(OURS) && !ACTING.contains(this.name)) {
			return false;
		}
		LocalPlayer player = Minecraft.getInstance().player;
		if (WHEEL.equals(this.name) && player != null && Downed.awake(player)) {
			return false;
		}
		if (LOCK_ON.equals(this.name) && player != null && Downed.awake(player) && com.jaymospowers.client.LockOnClient.downedHails.getAsBoolean()) {
			// (Kingdoms' hail wheel works from the ground: the lock holds whoever you'd speak to)
			return false;
		}
		// (0.15.49) use stays live for Second Wind's eating to rise, with food in hand; and (Andy, 2026-12-09) for anyone's
		// eating or drinking lying there (DownedEating)
		return player != null && Downed.isDowned(player) && !("key.use".equals(this.name) && (SelfRevive.canEat(player)
			|| com.jaymospowers.core.wounds.DownedEating.canEat(player) || com.jaymospowers.core.wounds.HealStruggle.canStruggle(player)
			|| com.jaymospowers.core.wounds.Treatment.canDressDowned(player) || atBlock(player)
			|| com.jaymospowers.client.ProneHaulClient.wantsUse() || com.jaymospowers.client.PullOutClient.wantsUse()))
			&& !this.powerKeepsLive(player);
	}

	/**
	 * (0.21.49) Use stays live with the crosshair on a block, awake: held, it's a downed struggle with the block
	 * ({@code DownedStruggle}: a door pushed open, a bed hauled into, the rest worked as with an empty hand, never the held
	 * item). On air or on someone it's dead as before; passed out or knocked out, always.
	 */
	private static boolean atBlock(LocalPlayer player) {
		net.minecraft.world.phys.HitResult hit = Minecraft.getInstance().hitResult;
		return Downed.DOWNED_USE_BLOCKS && Downed.awake(player) && hit != null
			&& hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK;
	}

	/** A press of attack or use while down, for Kingdoms' hail wheel up just now (to pick on it, or go back). */
	private boolean forHailWheel() {
		return ("key.attack".equals(this.name) || "key.use".equals(this.name)) && com.jaymospowers.client.LockOnClient.hailWheelUp.getAsBoolean();
	}

	/** An ability key the player's power keeps working while they're down (Chrono's Rewind). */
	private boolean powerKeepsLive(LocalPlayer player) {
		Power power = Powers.of(player);
		if (power == null) {
			return false;
		}
		for (PowerKey key : PowerKey.values()) {
			if ((OURS + key.id()).equals(this.name)) {
				return power.usableDowned(player, key);
			}
		}
		return false;
	}
}
