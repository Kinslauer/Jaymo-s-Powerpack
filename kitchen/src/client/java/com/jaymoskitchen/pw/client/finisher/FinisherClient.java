package com.jaymoskitchen.pw.client.finisher;

import com.jaymoskitchen.pw.core.finisher.ExecutionLock;
import com.jaymoskitchen.pw.core.finisher.Finishers;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;

/**
 * (0.17.7) The execution's hold is left-click's ({@link Finishers}; sneak too, till Andy, 2026-11-20: "Holding left click
 * should execute period"): while it's held with the crosshair on someone down,
 * the server is told who (once, and again when it changes or is let go: {@link Finishers.Execute}). The server times it
 * and decides whether they're down for it. Holding attack on an entity does nothing else in vanilla.
 * <p>
 * (0.17.97) Andy: "stop attacking while charging an execution". Better Combat swings again and again while attack is held,
 * and the click that started the hold was a blow of its own, so the charge took swings at the body it was meant to finish.
 * Now the hands are the hold's ({@link #holdsAttack}, from {@code HeldInputMixin} by way of {@link com.jaymoskitchen.pw.client.HeldInput}): no click, held swing or digging
 * while the crosshair is on someone you could finish, nor while the finisher or execution plays.
 * <p>
 * (0.19.78) Andy: "it should be 3 bars that fill, and once the third is filled the execution plays ... maybe we try a double
 * left click as the override?". The server's count (the old Charge) was drawn as three bars
 * under the crosshair (the old bars), each filling in turn; and two presses of attack within 6 ticks,
 * sneaking with the crosshair on the same one, ask for it at once (the old Rush), and the second press must stay
 * held till the killing blow: let go before and it's called off ({@link #rushHeld}). The hands stay the hold's till
 * attack is let go after the bars ({@link #locked}), as {@code HeldInput} did for the old action-bar dots.
 * <p>
 * Andy (2026-12-02): "Executions should lock in the same way grabs do ... the input is definite enough that it doesnt need
 * the buffer loading bar anymore". The bars and the double click are gone: the server begins it as soon as attack is
 * held on someone you could finish ({@link Finishers#COMMIT_TICKS}), and letting go no longer calls it off. Being
 * executed yourself, each press of jump, Sneak, a walk key or a swing at nothing is a heave against the lock ({@link ExecutionLock.Struggle}), as out of a grapple.
 * <p>
 * Andy (2026-12-12): "executions should be activated by pressing shift m1 in combat, this way you dont get accidental ones".
 * Executions are combat mode's here, so every one is Sneak with the press of attack, and begins on the press. A click at
 * someone down without Sneak is the string's blow, held a heavy, as at anyone (the short hold that used to tell a tap
 * from an execution is gone: Sneak tells them apart now).
 */
public final class FinisherClient {
	/** Who attack was last said to be held on (entity id), or -1. */
	private static int sent = -1;
	/** Client ticks counted; attack's state last tick; whether the hands are the execution's till attack is let go. */
	private static int ticks;
	private static boolean attackWasDown, locked;

	private FinisherClient() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(FinisherClient::tick);
	}

	private static void tick(Minecraft minecraft) {
		ticks++;
		LocalPlayer player = minecraft.player;
		struggle(minecraft, player);
		boolean down = minecraft.options.keyAttack.isDown();
		boolean released = !down && attackWasDown;
		attackWasDown = down;
		if (released && player != null) {
			// attack let go: a hold still waiting (out of reach, the choice up) ends; one already begun is locked in and plays on
			ClientPlayNetworking.send(new Finishers.Execute(Finishers.LET_GO_ID));
			sent = -1;
		}
		locked = player != null && (Finishers.busy(player) || locked && down);
		int target = -1;
		// (Andy, 2026-12-12: "shift m1 in combat") attack with Sneak held on someone down is the execution's, from the press
		// (Vanilla+) executions are a combat mode move: out of it, attack held is only vanilla's
		boolean held = player != null && minecraft.options.keyAttack.isDown() && minecraft.gui.screen() == null && !player.isSpectator()
			&& com.jaymoskitchen.pw.client.combat.CombatModeClient.active();
		if (held && player.isShiftKeyDown() && minecraft.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity body) {
			target = body.getId();
		}
		if (target != sent && (player != null || target < 0)) {
			sent = target;
			if (player != null) {
				ClientPlayNetworking.send(new Finishers.Execute(target));
			}
		}
	}

	/**
	 * Being executed (the lock's on you, {@link ExecutionLock#HELD}): each press of jump, Sneak, a walk key or a swing at nothing is a heave against it, sent to the
	 * server, which counts them, as out of a grapple.
	 */
	private static void struggle(Minecraft minecraft, @org.jspecify.annotations.Nullable LocalPlayer player) {
		if (player == null || !ExecutionLock.locked(player)) {
			return;
		}
		boolean heave = com.jaymoskitchen.pw.client.StruggleKeys.pressed();
		while (minecraft.options.keyShift.consumeClick()) {
			heave = true;
		}
		if (heave && minecraft.gui.screen() == null && ClientPlayNetworking.canSend(ExecutionLock.Struggle.TYPE)) {
			ClientPlayNetworking.send(new ExecutionLock.Struggle());
			// the hands shove at the executioner, and a limp body thrashes, as out of a grapple
			com.jaymoskitchen.pw.client.combat.FirstPersonGrapple.heaved();
			com.jaymoskitchen.ragdoll.LivingRagdolls.flail(1.0F);
		}
	}


	/** Someone down for an execution as they are (downed, crippled, legless, tripped, or a prompted finisher open on them). */
	private static boolean down(LivingEntity body) {
		// (not one carried or slung over a horse: the server won't finish them, and the rider's attack strikes a slung captive)
		// ((2026-12-09) or one whose posture is broken, reeling on a knee: Vulnerable#broken)
		return (Finishers.helpless(body) || com.jaymoskitchen.pw.combat.Vulnerable.broken(body))
			&& !com.jaymoskitchen.pw.core.Carry.isCarried(body);
	}

	/**
	 * Whether the crosshair is on someone helpless enough to execute: left-click held there is the execution's (Andy,
	 * 2026-11-20: "Holding left click should execute period"; it used to want sneak too), so the powers' own held-attack
	 * moves (Z Fighter's combos and race holds, a weapon's wind-up) stand aside. Sneaking, also someone on their feet to take
	 * from behind (Quiet Word) or a full hit streak's quick kill. Only sneaking (Andy, 2026-12-12: "shift m1 in combat"):
	 * without it the click at someone down is the string's, as at anyone.
	 */
	public static boolean aimingAtHelpless(Minecraft minecraft) {
		if (minecraft.player == null || !minecraft.player.isShiftKeyDown() || !(minecraft.hitResult instanceof EntityHitResult hit)
			|| !(hit.getEntity() instanceof LivingEntity body)) {
			return false;
		}
		// (Kitchen: tame animals and armour stands are nobody's to finish)
		return down(body) && !(body instanceof net.minecraft.world.entity.TamableAnimal tame && tame.isTame())
			&& !(body instanceof net.minecraft.world.entity.animal.equine.AbstractHorse horse && horse.isTamed())
			&& !(body instanceof net.minecraft.world.entity.decoration.ArmorStand);
	}

	private static boolean stealthOnly(LocalPlayer player, LivingEntity body) {
		return false;
	}

	/**
	 * (0.17.97) Whether attack is the execution's just now, not a blow: a finisher or a symbiote execution playing, or the
	 * crosshair on someone helpless and something in hand that finishes them (a torch or a loaf finishes
	 * nobody, so it still swings: {@link Finishers#move}).
	 */
	public static boolean holdsAttack(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || player.isSpectator()) {
			return false;
		}
		if (Finishers.busy(player) || locked) {
			// (or the choice is up, or attack's still held from either)
			return true;
		}
		if (!aimingAtHelpless(minecraft) || !com.jaymoskitchen.pw.client.combat.CombatModeClient.active()) {
			// (Vanilla+) out of combat mode a click at someone down is vanilla's blow
			return false;
		}
		if (minecraft.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity body && stealthOnly(player, body)) {
			// (stealthKillable has already asked for something in hand that kills)
			return true;
		}
		ItemStack stack = player.getMainHandItem();
		return stack.isEmpty() || Finishers.kind(stack) != Finishers.Kind.FIST || stack.isDamageableItem();
	}
}
