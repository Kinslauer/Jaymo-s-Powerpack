package com.jaymospowers.client.finisher;

import com.jaymospowers.client.mixin.MinecraftAttackInvoker;
import com.jaymospowers.core.finisher.ExecutionLock;
import com.jaymospowers.core.finisher.Ambushes;
import com.jaymospowers.core.finisher.Finishers;
import com.jaymospowers.core.finisher.Together;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import org.jspecify.annotations.Nullable;

/**
 * The kill's click: Shift + left click held on someone you may finish (down, guard broken, or never saw you), in reach and
 * under the crosshair. Andy's picks (2026-12-17 and 2026-12-27): it's held {@link #HOLD_TICKS} (about a third of a second)
 * before it starts, "a quick Shift + left click can also just be a normal blow", and it wins over a held blow or a race's
 * hold move while they're right in front of you; anywhere else those have the click.
 * <p>
 * So the press is held back ({@link #holdsAttack}, asked by {@link com.jaymospowers.client.HeldInput} before anything else
 * sees the click). Let go early, or off them before it has filled, and the blow is thrown then as if nothing had held it
 * (a held button goes on into a held blow). Held on, the server is asked for the kill and the hands are the kill's till the
 * button comes up. The spare's click is {@link TakedownsClient}'s, and so is the fill under the crosshair.
 * <p>
 * Being executed yourself, each press of Sneak (or any key you'd struggle with) is a heave against the lock
 * ({@link ExecutionLock.Struggle}). Costs a check of the one under your crosshair, and only with Shift down.
 */
public final class FinisherClient {
	/** Held on someone this many ticks, the kill starts. */
	public static final int HOLD_TICKS = 7;

	/** Whom a press is being held back for (entity id, -1 none), and from which tick. */
	private static int on = -1, since;
	private static int ticks;
	/** The kill has been asked for, or is playing: the hands are its own till attack is let go. */
	private static boolean locked;
	/** The held-back blow is being thrown now: nothing here stops it. */
	private static boolean throwing;

	private FinisherClient() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(FinisherClient::tick);
		FinisherApproach.register();
		ScenePose.register();
		// (a player held down for questioning, and the one asking: their screens)
		QuestionScreen.register();
	}

	private static void tick(Minecraft minecraft) {
		ticks++;
		LocalPlayer player = minecraft.player;
		if (player == null || minecraft.gui.screen() != null) {
			on = -1;
			locked = false;
			return;
		}
		struggle(minecraft, player);
		boolean down = minecraft.options.keyAttack.isDown();
		locked = Finishers.busy(player) || locked && down;
		if (on < 0) {
			return;
		}
		LivingEntity body = target(minecraft);
		boolean still = body != null && body.getId() == on;
		if (down && still) {
			if (ticks - since >= HOLD_TICKS) {
				ClientPlayNetworking.send(new Finishers.Takedown(on, true, false));
				holding(on, true, false);
				on = -1;
				locked = true;
			}
			return;
		}
		// (a tap, or they've slipped out from under the crosshair: it was a blow after all)
		holding(on, true, false);
		on = -1;
		if (Finishers.busy(player)) {
			return;
		}
		throwing = true;
		try {
			((MinecraftAttackInvoker) minecraft).jaymospowers$startAttack();
		} finally {
			throwing = false;
		}
	}

	/** How far the kill's hold has filled at {@code partial} of this tick (0 to 1), or -1 while none is filling. */
	public static float killFill(float partial) {
		// (a tap never flashes a fill: it shows from the third tick on)
		return on < 0 || ticks - since < 2 ? -1.0F : Math.min(1.0F, (ticks - since + partial) / HOLD_TICKS);
	}

	/** Being executed: each fresh press of jump, Sneak, a walk key or a swing at nothing is a heave against it. */
	private static void struggle(Minecraft minecraft, LocalPlayer player) {
		if (!ExecutionLock.locked(player)) {
			return;
		}
		boolean heave = com.jaymospowers.client.StruggleKeys.pressed();
		while (minecraft.options.keyShift.consumeClick()) {
			heave = true;
		}
		if (heave && ClientPlayNetworking.canSend(ExecutionLock.Struggle.TYPE)) {
			ClientPlayNetworking.send(new ExecutionLock.Struggle());
			com.jaymospowers.client.FirstPersonArms.heaved();
		}
	}

	/** Tells the server a click is held on someone, or let go: a friend's held on the same one makes it the two of you ({@link Together}). */
	static void holding(int body, boolean lethal, boolean held) {
		Minecraft minecraft = Minecraft.getInstance();
		// (alone in the world there's nobody to hold it with)
		if (minecraft.level != null && minecraft.level.players().size() > 1 && ClientPlayNetworking.canSend(Together.Holding.TYPE)) {
			ClientPlayNetworking.send(new Together.Holding(body, lethal, held));
		}
	}

	/** Whom a held Shift + left click would kill just now, or null. */
	private static @Nullable LivingEntity target(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || !player.isShiftKeyDown() || player.isSpectator() || player.isUsingItem() || Finishers.busy(player)) {
			return null;
		}
		if (minecraft.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity body
			&& (Finishers.lethalTakedown(player, body) || Together.joinable(player, body, true) != null)) {
			return body;
		}
		// (or one the spot offers, further off or out of sight)
		LivingEntity ambush = AmbushClient.candidate(minecraft);
		if (ambush != null && Ambushes.offers(player, ambush, false)) {
			return ambush;
		}
		// (or whoever's in the Octo Core's arms, under the crosshair or not)
		LivingEntity held = com.jaymospowers.rig.ArmFinishers.inGrip(player);
		return held != null && Finishers.lethalTakedown(player, held) ? held : null;
	}

	/** Whether attack held now is the kill's: the powers' own held-attack moves stand aside for it. */
	public static boolean aimingAtHelpless(Minecraft minecraft) {
		return on >= 0 || locked || target(minecraft) != null;
	}

	/** Whether the hands are the kill's, so attack does nothing else: one playing, or the press being held back for one. */
	public static boolean holdsAttack(Minecraft minecraft) {
		return !throwing && minecraft.player != null && (Finishers.busy(minecraft.player) || locked || on >= 0);
	}

	/** (From {@code startAttack}) A fresh press of attack: true if it's held back for the kill. */
	public static boolean press(Minecraft minecraft) {
		if (throwing || minecraft.gui.screen() != null) {
			return false;
		}
		LivingEntity body = target(minecraft);
		if (body == null) {
			return false;
		}
		on = body.getId();
		since = ticks;
		holding(on, true, true);
		return true;
	}
}
