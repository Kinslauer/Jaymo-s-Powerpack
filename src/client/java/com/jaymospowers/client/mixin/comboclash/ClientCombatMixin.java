package com.jaymospowers.client.mixin.comboclash;

import com.jaymospowers.client.compat.ComboClashClient;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import net.minecraft.world.InteractionHand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Combo Clash's combat mode is on for everyone now ({@code ComboClashClient}), so its client steps around ours where its
 * string has nothing to do. Its attack click ({@code attackKey}, from its pre-attack callback) and its attack held (the
 * string it sends every tick the key is down, in {@code tickStart}) give way when {@link ComboClashClient#yieldsAttack}
 * says so; its block (F held) gives way to a power's own guard or counter and to our raise of what's held
 * ({@link ComboClashClient#blockYields}); and it
 * no longer swallows Q and the swap key every tick (its dash is on Left Alt here, not Q); right click works as it
 * did before its combat mode was on for everyone ({@code useKey}); and toggling combat mode leaves the camera perspective
 * as the player set it. Combo Clash is "Combo Clash" by
 * HanHoYoung, shipped unmodified; nothing of it is copied. Without it this applies to nothing.
 */
@Pseudo
@Mixin(targets = "com.comboclash.client.ClientCombat", remap = false)
abstract class ClientCombatMixin {
	@Inject(method = "attackKey()Z", at = @At("HEAD"), cancellable = true)
	private static void jaymospowers$yieldClick(CallbackInfoReturnable<Boolean> cir) {
		if (ComboClashClient.yieldsAttack()) {
			cir.setReturnValue(false);
		}
	}

	/**
	 * Its {@code UseItemMixin} cancels the whole of a right click (eating, drinking, doors, chests, placing, talking) in
	 * combat mode whenever either hand holds something that blocks. Here every weapon and tool blocks ({@code Guard}), so
	 * with combat mode on for everyone, a sword, pickaxe or shield in either hand meant no right click at all (Andy,
	 * 2026-11-28: "i need to be able to drink things with right click", "rightclick is broken across the board"). Only its
	 * hitstun still holds right click back; a raised guard is the guard key's ({@code GuardKey}), and a shield or a guarding
	 * weapon already stands aside on right click ({@code Guard#use}), so the other hand gets its turn.
	 */
	@Inject(method = "useKey(Lnet/minecraft/world/InteractionHand;)Z", at = @At("HEAD"), cancellable = true)
	private static void jaymospowers$keepUse(InteractionHand hand, CallbackInfoReturnable<Boolean> cir) {
		cir.setReturnValue(ComboClashClient.stunned());
	}

	/** The first key read in {@code tickStart} is its block's (F held). */
	@WrapOperation(method = "tickStart()V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;isDown()Z", ordinal = 0))
	private static boolean jaymospowers$yieldBlock(KeyMapping key, Operation<Boolean> original) {
		return original.call(key) && !ComboClashClient.blockYields();
	}

	/**
	 * The second is the attack key's, held: it never throws another blow (Andy, 2026-11-30: "they also should not fire another
	 * attack until the button is pressed again. no more auto attacking on hold"). Its click throws one ({@code attackKey}).
	 */
	@WrapOperation(method = "tickStart()V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;isDown()Z", ordinal = 1))
	private static boolean jaymospowers$yieldHold(KeyMapping key, Operation<Boolean> original) {
		return false;
	}

	/**
	 * Its dash (Left Alt here) holds off while Alt is the zoom's ({@code SneakZoom#ownsAlt}: Shift held with it, or a
	 * fishing line out), and while you lie prone (Andy, 2026-11-28: "you shouldnt be able to dash while prone"); the press
	 * is spent, not kept for later. Its other keys' presses go through as ever.
	 */
	@WrapOperation(method = "tickStart()V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;consumeClick()Z"))
	private static boolean jaymospowers$zoomNotDash(KeyMapping key, Operation<Boolean> original) {
		if (DASH.equals(key.getName()) && (com.jaymospowers.client.SneakZoom.ownsAlt() || prone() || ourDodge())) {
			while (original.call(key)) {
				// spent
			}
			return false;
		}
		return original.call(key);
	}

	/** The local player is lying prone (their own crawl, the stance wheel, a leg blow or downed). */
	private static boolean prone() {
		net.minecraft.client.player.LocalPlayer player = net.minecraft.client.Minecraft.getInstance().player;
		return player != null && com.jaymospowers.core.Crawl.crawling(player);
	}

	/** On the ground, or about to land a hard fall (the landing roll), Alt is our own dodge; its dash is the air's, and stunned, its evasive (Combo Clash's stun or a Chrono's). */
	private static boolean ourDodge() {
		net.minecraft.client.player.LocalPlayer player = net.minecraft.client.Minecraft.getInstance().player;
		return player != null && (player.onGround() || com.jaymospowers.client.stamina.DodgeClient.landingSoon(player)) && !ComboClashClient.stunned() && !com.jaymospowers.power.chrono.ChronoFlow.stunned(player);
	}

	/** Combo Clash's dash key. */
	private static final String DASH = "key.comboclash.dash";

	/** Its third drain is the swap and drop keys', in combat mode. */
	@WrapOperation(method = "tickStart()V", at = @At(value = "INVOKE", target = "Lcom/comboclash/client/ClientCombat;drain([Lnet/minecraft/client/KeyMapping;)V", ordinal = 2))
	private static void jaymospowers$keepDrop(KeyMapping[] keys, Operation<Void> original) {
		// Q drops as ever (the swap key's presses are spent in combat mode by GuardKeyClient)
	}

	/** Toggling combat mode leaves the camera perspective alone so players choose first or third person themselves. */
	@WrapOperation(method = "tickStart()V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Options;setCameraType(Lnet/minecraft/client/CameraType;)V"))
	private static void jaymospowers$keepPerspective(Options options, CameraType type, Operation<Void> original) {
		// leave the player's camera perspective unchanged
	}
}
