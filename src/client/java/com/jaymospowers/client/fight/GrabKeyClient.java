package com.jaymospowers.client.fight;

import com.jaymospowers.client.finisher.FinisherClient;
import com.jaymospowers.fight.Fists;
import com.jaymospowers.fight.FrontKick;
import com.jaymospowers.fight.GrabPick;
import com.jaymospowers.fight.Seize;
import com.jaymospowers.fight.Strings;
import com.jaymospowers.power.arsenal.ArsenalLeaning;
import com.jaymospowers.power.chrono.ChronoFlow;
import com.jaymospowers.power.darktide.DarktidePower;
import com.jaymospowers.power.darktide.DarktideWeapons;
import com.jaymospowers.power.web.WebCounter;
import com.jaymospowers.power.web.WebStrength;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;

/**
 * F + left click on this side ({@link GrabPick}): with the guard key held, attack is the grab's, taken before anything else reads
 * the click, so no swing, chase or dig goes with it. The server is told as it goes down and comes up, and does the rest. A raised
 * shield keeps the click for its bash, and so does a power whose own guard answers F ({@link #powerOwns}). F + right click is taken the
 * same way, with bare hands: the kick ({@link FrontKick}).
 */
public final class GrabKeyClient {
	/** Runs before every other reader of the attack key at the start of a tick. */
	static final Identifier FIRST = Identifier.fromNamespaceAndPath("jaymospowers", "grab_key");

	/** A press is the grab's, till the button comes up. */
	private static boolean holding;

	private GrabKeyClient() {
	}

	public static void init() {
		ClientTickEvents.START_CLIENT_TICK.addPhaseOrdering(FIRST, Event.DEFAULT_PHASE);
		ClientTickEvents.START_CLIENT_TICK.register(FIRST, GrabKeyClient::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> holding = false);
		GrappleClient.init();
	}

	/** Whether the attack button is down on a click that was the grab's: no swing and no digging under it. */
	public static boolean holdsAttack() {
		return holding;
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			holding = false;
			return;
		}
		if (holding) {
			boolean screen = minecraft.gui.screen() != null;
			if (screen || !minecraft.options.keyAttack.isDown()) {
				holding = false;
				ClientPlayNetworking.send(new GrabPick.Key(screen ? GrabPick.Key.DROP : GrabPick.Key.UP, Strings.NONE));
			}
			return;
		}
		if (!free(minecraft, player)) {
			return;
		}
		kick(minecraft, player);
		if (powerOwns(player) || !ClientPlayNetworking.canSend(GrabPick.Key.TYPE)) {
			return;
		}
		boolean pressed = false;
		while (minecraft.options.keyAttack.consumeClick()) {
			pressed = true;
		}
		if (pressed) {
			holding = true;
			// (Andy, 2026-12-30) Grab and Carry takes what the crosshair is on
			GrabAimClient.send(minecraft);
			var keys = minecraft.options;
			ClientPlayNetworking.send(new GrabPick.Key(GrabPick.Key.DOWN,
				Strings.direction(keys.keyUp.isDown(), keys.keyDown.isDown(), keys.keyLeft.isDown(), keys.keyRight.isDown())));
		}
	}

	/** Right click with F held, bare hands or a weapon: the kick's, so nothing is used or opened under it. */
	private static void kick(Minecraft minecraft, LocalPlayer player) {
		if (Fists.style(player) == null || guards(player) || !ClientPlayNetworking.canSend(FrontKick.Press.TYPE)) {
			return;
		}
		boolean pressed = false;
		while (minecraft.options.keyUse.consumeClick()) {
			pressed = true;
		}
		if (pressed) {
			ClientPlayNetworking.send(FrontKick.Press.INSTANCE);
		}
		minecraft.options.keyUse.setDown(false);
	}

	/** Whether F's clicks are the fight's just now, whichever button. */
	private static boolean free(Minecraft minecraft, LocalPlayer player) {
		return minecraft.gui.screen() == null && player.isAlive() && !player.isSpectator() && !player.isUsingItem()
			&& (GuardKeyClient.down() || GuardKeyClient.pressed()) // (F tapped with the click may be up again already)
			&& !Seize.grappling(player) && !GrappleClient.pinned() && !GuardClient.shielding()
			&& !com.jaymospowers.client.freerun.WeaponStabClient.owns(minecraft) && !com.jaymospowers.client.TailHoldClient.active(minecraft)
			&& !FinisherClient.aimingAtHelpless(minecraft);
	}

	/** Whether a power of {@code player}'s has F now, with a use of its own for the click or none to spare. */
	private static boolean powerOwns(LocalPlayer player) {
		return guards(player) || DarktidePower.has(player) && DarktideWeapons.canGuard(player);
	}

	/** The same, but for Darktide, whose guard leaves right click to the kick. */
	private static boolean guards(LocalPlayer player) {
		return ArsenalLeaning.ownsGuardKey(player) || ChronoFlow.on(player) || WebCounter.ready(player)
			|| player.getMainHandItem().isEmpty() && player.getAttachedOrElse(WebStrength.FISTS, false);
	}
}
