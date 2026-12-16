package com.jaymospowers.core;

import com.jaymospowers.api.Power;
import com.jaymospowers.api.PowerKey;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.net.PowerPayloads;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

/** Wires the core into Fabric's events. */
public final class PowerEvents {
	private PowerEvents() {
	}

	public static void register() {
		PowerPayloads.register();
		MountClimb.register();
		ServerPlayNetworking.registerGlobalReceiver(PowerPayloads.KeyInput.TYPE, (payload, ctx) -> {
			PowerKey key = PowerKey.byIndex(payload.key());
			// (0.14.1) a downed player's powers are out of reach (a key let go still goes through), bar any the power keeps live
			if (key != null && !(payload.down() && Downed.isDowned(ctx.player()) && !usableDowned(ctx.player(), key))) {
				// (abilities in strings) met with the blow under way: a wind-up taken back, a link off the recovery, or a wait
				com.jaymospowers.combat.strings.AbilityLinks.key(ctx.player(), key, payload.down(), () -> Powers.key(ctx.player(), key, payload.down()));
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(PowerPayloads.ModeKey.TYPE,
			(payload, ctx) -> {
				if (payload.down() && com.jaymospowers.power.zfighter.ZFighterReins.insidePressedZ(ctx.player())) {
					// a fusion's one inside asks to split
					return;
				}
				if (!(payload.down() && Downed.isDowned(ctx.player()))) {
					com.jaymospowers.combat.strings.AbilityLinks.links(ctx.player(), payload.down(), () -> Powers.mode(ctx.player(), payload.down()));
				}
			});
		ServerPlayNetworking.registerGlobalReceiver(PowerPayloads.UltimateKey.TYPE,
			(payload, ctx) -> {
				if (!(payload.down() && Downed.isDowned(ctx.player()))) {
					// (abilities in strings, r1) an ultimate never links off a blow: pressed while one is out, it goes when it's done
					com.jaymospowers.combat.strings.AbilityLinks.waits(ctx.player(), payload.down(), () -> Powers.ultimate(ctx.player(), payload.down()));
				}
			});
		ServerPlayNetworking.registerGlobalReceiver(PowerPayloads.ChooseAffinity.TYPE,
			(payload, ctx) -> Affinity.choose(ctx.player(), payload.affinity()));
		ServerPlayNetworking.registerGlobalReceiver(PowerPayloads.ChoosePower.TYPE,
			(payload, ctx) -> Powers.choose(ctx.player(), payload.power()));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			PowerInput.clear(handler.player);
			UltimateHold.forget(handler.player);
			Mastery.forget(handler.player);
			Affinity.forget(handler.player);
		});
		UltimateHold.init();
		Callings.register();
		AwakeningDeeds.register();
		com.jaymospowers.power.web.CraterSpider.register();
		OneHolder.register();
		PickupChoice.register();
		ServerTickEvents.END_SERVER_TICK.register(Powers::tick);
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> PowerCommand.register(dispatcher));
	}

	private static boolean usableDowned(ServerPlayer player, PowerKey key) {
		Power power = Powers.of(player);
		return power != null && power.usableDowned(player, key);
	}
}
