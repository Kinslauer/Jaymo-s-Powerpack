package com.jaymospowers.client.finisher;

import com.jaymospowers.combat.CombatStance;
import com.jaymospowers.core.finisher.ExecutionLock;
import com.jaymospowers.core.finisher.Finishers;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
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
 * Now the hands are the hold's ({@link #holdsAttack}, from {@code HeldInputMixin} by way of {@link com.jaymospowers.client.HeldInput}): no click, held swing or digging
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
 * executed yourself, each press of Sneak is a heave against the lock ({@link ExecutionLock.Struggle}), as out of a grapple.
 * <p>
 * Andy (2026-12-12): "executions should be activated by pressing shift m1 in combat, this way you dont get accidental ones".
 * In a fight ({@link #inCombat}) an execution wants sneak with the press, as it did before 2026-11-20; a click at someone
 * down without it is a blow like any other (Combo Clash's string, a Z Fighter's combo). Out of a fight a press on someone
 * down still does it, sneaking or not.
 */
public final class FinisherClient {
	/** Who attack was last said to be held on (entity id), or -1. */
	private static int sent = -1;
	/** (0.18.97) The body the choice is put about (question or kill), or -1; and which way you faced when it was. */
	private static int choosing = -1;
	private static float choiceYaw;
	/** (0.18.97) The choice's slider: this many marks a side. */
	private static final int CHOICE_MARKS = 6;
	/** Client ticks counted; attack's state last tick; whether the hands are the execution's till attack is let go. */
	private static int ticks;
	private static boolean attackWasDown, locked;
	/**
	 * A press on someone you could take with a stealth kill is the kill's, and begins it at once; if the server wouldn't
	 * (they'd seen you after all) and it's let go within this many ticks, it was a tap, and the blow is thrown then (your
	 * sneak attack), as if nothing had held it.
	 */
	static final int TAP_TICKS = 5;
	/** A press held back for the stealth kill, on whom (entity id, -1 none); and whether the late blow is being thrown now. */
	private static int tapOn = -1, tapAt;
	private static boolean tapping;
	/** A fight within this many blocks of you makes an execution want sneak ({@link #inCombat}). */
	static final double FIGHT_RANGE = 16.0;
	/** {@link #inCombat}, worked out once a tick. */
	private static long fightTick = Long.MIN_VALUE;
	private static boolean fightCached;

	private FinisherClient() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(FinisherClient::tick);
		FinisherApproach.register();
		// (0.18.97) the hold's full and the choice is yours: turn left to question, right to kill
		ClientPlayNetworking.registerGlobalReceiver(Finishers.Choose.TYPE, (payload, context) -> {
			choosing = payload.target();
			choiceYaw = context.player().getYRot();
		});
		// (0.18.97) a player held down for questioning, and the one asking: their screens
		QuestionScreen.register();
		PromptClient.register();
	}

	private static void tick(Minecraft minecraft) {
		ticks++;
		LocalPlayer player = minecraft.player;
		struggle(minecraft, player);
		boolean down = minecraft.options.keyAttack.isDown();
		boolean pressed = down && !attackWasDown;
		boolean released = !down && attackWasDown;
		attackWasDown = down;
		if (released && player != null) {
			// attack let go: a hold still waiting (out of reach, the choice up) ends; one already begun is locked in and plays on
			ClientPlayNetworking.send(new Finishers.Execute(Finishers.LET_GO_ID));
			sent = -1;
		}
		if (pressed && player != null && minecraft.gui.screen() == null && minecraft.hitResult instanceof EntityHitResult hit
			&& hit.getEntity() instanceof LivingEntity body && stealthOnly(player, body)) {
			// (a press on someone you could take from behind is the kill's; if the server wouldn't, a quick let-go is a blow)
			tapOn = body.getId();
			tapAt = ticks;
		}
		if (released && tapOn >= 0 && ticks - tapAt <= TAP_TICKS && player != null && minecraft.gui.screen() == null && !Finishers.busy(player)) {
			// a tap after all: the blow goes now, whatever held it back
			tapping = true;
			try {
				((com.jaymospowers.client.mixin.MinecraftAttackInvoker) minecraft).jaymospowers$startAttack();
			} finally {
				tapping = false;
			}
		}
		if (!down) {
			tapOn = -1;
		}
		locked = player != null && (Finishers.busy(player) || choosing >= 0 || locked && down);
		int target = -1;
		// (Andy, 2026-11-20: "Holding left click should execute period") attack held on someone down is the execution's,
		// sneaking or not, out of a fight; in one, only sneaking (Andy, 2026-12-12: "shift m1 in combat"); on one standing,
		// only sneaking (Quiet Word, a hit streak's quick kill)
		boolean held = player != null && minecraft.options.keyAttack.isDown() && minecraft.gui.screen() == null && !player.isSpectator();
		if (held && choosing >= 0) {
			// (0.18.97) turning to choose takes the crosshair off them: the hold stays on whom it was
			target = choosing;
		} else if (held && minecraft.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity body
			&& (player.isShiftKeyDown() || down(body) && !inCombat(minecraft))) {
			target = body.getId();
		}
		if (choosing >= 0 && (player == null || target != choosing)) {
			// (let go: no choice)
			choosing = -1;
		}
		if (choosing >= 0) {
			choose(player);
		}
		if (target != sent && (player != null || target < 0)) {
			sent = target;
			if (player != null) {
				ClientPlayNetworking.send(new Finishers.Execute(target));
			}
		}
	}

	/**
	 * Being executed (the lock's on you, {@link ExecutionLock#HELD}): each fresh press of jump, Sneak, a walk key or a swing at
	 * nothing is a heave against it, sent to the server, which counts them, as out of a grapple.
	 */
	private static void struggle(Minecraft minecraft, @org.jspecify.annotations.Nullable LocalPlayer player) {
		if (player == null || !ExecutionLock.locked(player)) {
			return;
		}
		boolean heave = com.jaymospowers.client.StruggleKeys.pressed();
		while (minecraft.options.keyShift.consumeClick()) {
			heave = true;
		}
		if (heave && minecraft.gui.screen() == null && ClientPlayNetworking.canSend(ExecutionLock.Struggle.TYPE)) {
			ClientPlayNetworking.send(new ExecutionLock.Struggle());
			com.jaymospowers.client.FirstPersonArms.heaved();
		}
	}

	/**
	 * (0.18.97) Andy: "select either question or kill dragging either left or right". How far you've turned since the choice
	 * came: past {@link Finishers#CHOOSE_DEGREES} to the left it's question, to the right kill; till then a slider shows it.
	 */
	private static void choose(LocalPlayer player) {
		float turned = Mth.wrapDegrees(player.getYRot() - choiceYaw);
		if (Math.abs(turned) >= Finishers.CHOOSE_DEGREES) {
			ClientPlayNetworking.send(new Finishers.Pick(choosing, turned < 0.0F));
			choosing = -1;
			return;
		}
		int at = Math.round(turned / Finishers.CHOOSE_DEGREES * CHOICE_MARKS);
		StringBuilder slider = new StringBuilder();
		for (int i = -CHOICE_MARKS; i <= CHOICE_MARKS; i++) {
			slider.append(i == at ? '\u25C6' : '\u2500');
		}
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.finisher.choose", slider.toString()).withStyle(ChatFormatting.GOLD));
	}

	/**
	 * Whether you're in a fight just now, so an execution wants sneak with the press: combat mode on (Combo Clash's, as
	 * {@link CombatStance#MODE} has it), or a mob within {@link #FIGHT_RANGE} blocks fighting ({@link CombatStance#fighting})
	 * that isn't itself down or someone's pet. With the last foe down and combat mode off, a plain press executes again.
	 */
	public static boolean inCombat(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || minecraft.level == null) {
			return false;
		}
		long now = minecraft.level.getGameTime();
		if (now != fightTick) {
			fightTick = now;
			fightCached = Boolean.TRUE.equals(player.getAttached(CombatStance.MODE))
				|| !minecraft.level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(FIGHT_RANGE),
					mob -> mob.isAlive() && CombatStance.fighting(mob) && !down(mob) && !(mob instanceof TamableAnimal tame && tame.isTame()))
					.isEmpty();
		}
		return fightCached;
	}

	/** Whether the crosshair is on someone down for an execution as they are (a takedown stands aside for it: {@code TakedownClient}). */
	public static boolean aimingAtDown(Minecraft minecraft) {
		return minecraft.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity body && down(body);
	}

	/** Someone down for an execution as they are (downed, crippled, legless, tripped, or a prompted finisher open on them). */
	private static boolean down(LivingEntity body) {
		// (not one carried or slung over a horse: the server won't finish them, and the rider's attack strikes a slung captive)
		// ((2026-12-09) or one whose posture is broken, reeling on a knee: Vulnerable#broken)
		return (Finishers.helpless(body) || com.jaymospowers.core.finisher.Prompts.open(body) || com.jaymospowers.combat.Vulnerable.broken(body))
			&& !com.jaymospowers.core.Carry.isCarried(body);
	}

	/**
	 * Whether the crosshair is on someone helpless enough to execute: left-click held there is the execution's (Andy,
	 * 2026-11-20: "Holding left click should execute period"; it used to want sneak too), so the powers' own held-attack
	 * moves (Z Fighter's combos and race holds, a weapon's wind-up) stand aside. Sneaking, also someone on their feet to take
	 * from behind (Quiet Word) or a full hit streak's quick kill. In a fight ({@link #inCombat}) someone down too only
	 * sneaking: without it the click there is a blow.
	 */
	public static boolean aimingAtHelpless(Minecraft minecraft) {
		if (minecraft.player == null || !(minecraft.hitResult instanceof EntityHitResult hit) || !(hit.getEntity() instanceof LivingEntity body)) {
			return false;
		}
		boolean sneak = minecraft.player.isShiftKeyDown();
		return down(body) && (sneak || !inCombat(minecraft)) || sneak && (Finishers.chokeable(minecraft.player, body)
			|| Finishers.quickKillable(minecraft.player, body) || Finishers.stealthKillable(minecraft.player, body));
	}

	/**
	 * Whether sneaking with the crosshair on {@code body} is the stealth kill's alone: not someone down, not Quiet Word's
	 * choke, not a quick kill. Then a tap still lands a blow ({@link #TAP_TICKS}); only the hold is the kill.
	 */
	private static boolean stealthOnly(LocalPlayer player, LivingEntity body) {
		return player.isShiftKeyDown() && !down(body) && !Finishers.chokeable(player, body) && !Finishers.quickKillable(player, body)
			&& Finishers.stealthKillable(player, body);
	}

	/**
	 * (0.17.97) Whether attack is the execution's just now, not a blow: a finisher or a symbiote execution playing, or the
	 * crosshair on someone helpless and something in hand that finishes them (a torch or a loaf finishes
	 * nobody, so it still swings: {@link Finishers#move}).
	 */
	public static boolean holdsAttack(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || player.isSpectator() || tapping) {
			// (the stealth kill's held-back tap, thrown late, is a blow like any)
			return false;
		}
		if (Finishers.busy(player) || locked) {
			// (or the choice is up, or attack's still held from either)
			return true;
		}
		if (!aimingAtHelpless(minecraft)) {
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
