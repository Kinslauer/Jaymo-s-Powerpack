package com.jaymospowers.power.nanite.tock;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.form.WorldPowers;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import com.jaymospowers.power.nanite.server.NanoServer;
import java.util.Locale;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

/**
 * Talking to Tock in chat (Andy's nanite pick A6, lines T5 approved 2026-12-09). A line its host says that is one of its commands
 * (or starts with "tock") is caught before anyone hears it, and Tock answers on the action bar: "scan" (a scan pulse), "suit up",
 * "bridge me over", "all out" and "stand down" (the back legs), "report" (energy). Heard before the Rig Mind's talk, since Tock takes the lead when both are in you. A line
 * that isn't for it is said aloud as ever.
 */
public final class TockTalk {
	private TockTalk() {
	}

	static void init() {
		final Identifier early = JaymosPowers.id("tock_talk");
		ServerMessageEvents.ALLOW_CHAT_MESSAGE.addPhaseOrdering(early, JaymosPowers.id("rig_talk"));
		ServerMessageEvents.ALLOW_CHAT_MESSAGE.addPhaseOrdering(early, Event.DEFAULT_PHASE);
		ServerMessageEvents.ALLOW_CHAT_MESSAGE.register(early, (message, sender, params) -> !heard(sender, message.signedContent()));
	}

	/** {@code player} said {@code text}: true if it was for Tock (and it answered). */
	static boolean heard(final ServerPlayer player, final String text) {
		if (!TockMind.in(player)) {
			return false;
		}
		String line = text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").strip();
		final boolean addressed = line.startsWith("tock ") || line.equals("tock");
		if (addressed) {
			line = line.substring(4).strip();
		}
		final NanoState state = NanoAttachments.get(player);
		if (line.equals("scan")) {
			if (!can(state, NanoFeatures.SCAN)) {
				return unknownIf(player, addressed);
			}
			TockMind.say(player, "talk.scan");
			ServerPlayNetworking.send(player, new NanoPayloads.TockOrder(NanoPayloads.TockOrder.SCAN, 0));
		} else if (line.startsWith("suit up") || line.equals("suit")) {
			if (!can(state, NanoFeatures.SUIT)) {
				return unknownIf(player, addressed);
			}
			if (!state.suited()) {
				NanoServer.act(player, NanoPayloads.Action.SUIT);
			}
			TockMind.say(player, "talk.suit");
		} else if (line.startsWith("bridge me over") || line.startsWith("bridge me") || line.equals("bridge")) {
			if (!can(state, NanoFeatures.BRIDGE)) {
				return unknownIf(player, addressed);
			}
			TockMind.say(player, "talk.bridge");
			NanoServer.act(player, NanoPayloads.Action.BRIDGE);
		} else if (line.equals("all out") || line.equals("legs all out") || line.equals("go all out")) {
			// (Andy's nanite suit pick x5) the legs' all-out, said to Tock
			if (!can(state, NanoFeatures.FOUR_LEGS) || !com.jaymospowers.power.nanite.form.BackLegs.out(player)) {
				return unknownIf(player, addressed);
			}
			com.jaymospowers.power.nanite.server.BackLegsServer.setAllOut(player, true);
			TockMind.say(player, "talk.all_out");
		} else if (line.equals("stand down") || line.equals("legs stand down") || line.equals("ease off")) {
			if (!com.jaymospowers.power.nanite.form.BackLegs.allOut(player)) {
				return unknownIf(player, addressed);
			}
			com.jaymospowers.power.nanite.server.BackLegsServer.setAllOut(player, false);
			TockMind.say(player, "talk.stand_down");
		} else if (line.equals("report") || line.equals("status") || line.startsWith("energy")) {
			// with a Rig Mind in you too, Tock answers "report"; "mind report" still reaches the Mind
			TockMind.say(player, "talk.report", Math.round(EnergyRules.energy(player) / EnergyRules.MAX * 100.0F));
		} else if (addressed) {
			TockMind.say(player, "talk.unknown");
		} else {
			return false;
		}
		return true;
	}

	private static boolean can(final NanoState state, final int feature) {
		return state.feature(feature) && WorldPowers.allows(feature);
	}

	/** A command for a power you don't have: if you spoke to Tock, it says what it can do; otherwise the line is said aloud. */
	private static boolean unknownIf(final ServerPlayer player, final boolean addressed) {
		if (addressed) {
			TockMind.say(player, "talk.unknown");
		}
		return addressed;
	}
}
