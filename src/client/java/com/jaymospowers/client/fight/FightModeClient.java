package com.jaymospowers.client.fight;

import com.jaymospowers.client.JaymosPowersClient;
import com.jaymospowers.fight.FightMode;
import com.jaymospowers.fight.FightModules;
import com.jaymospowers.fight.StandDown;
import com.jaymospowers.power.chrono.ChronoFlow;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * Combat mode's switch, on our side ({@link FightMode}). A tap of Tab ({@code ToolbeltScreen}), its own key (unbound
 * at first: Caps Lock holds Glance since Andy's UI overhaul picks, "Combat mode can stay on tab") and the
 * ] wheel's Combat Mode slot turn it on and off; a blow at anything living puts it on (Andy, 2026-12-20: "put everyone
 * in combat mode as soon as they hit an
 * entity"). Tab draws your weapon going in and sheathes it going out ({@link #sheathed}). Chrono's Time
 * Flow holds it on while it lasts. Off when you join. Nothing here changes a blow: they are vanilla's until the new fight
 * core lands.
 */
public final class FightModeClient {
	/** Combat mode's own key (unbound at first; Controls can set it), or null before {@link #init}. */
	public static @Nullable KeyMapping KEY;

	/** Turned on by Tab, its key, the wheel or a hit, till Tab or its key ends it. */
	private static boolean engaged;
	/** Combat mode now, and what the server was last told. */
	private static boolean on, sent;

	private FightModeClient() {
	}

	public static void init() {
		if (!FightModules.COMBAT_MODE) {
			return;
		}
		KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.combat_mode", InputConstants.UNKNOWN.getValue(),
			JaymosPowersClient.CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(FightModeClient::tick);
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (level.isClientSide() && entity instanceof LivingEntity && player == Minecraft.getInstance().player) {
				engage();
			}
			return InteractionResult.PASS;
		});
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(FightMode.Ready.TYPE, (payload, context) -> engage());
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			engaged = false;
			on = false;
			sent = false;
		});
	}

	/** Whether combat mode is on for us. */
	public static boolean active() {
		return on;
	}

	/** Whether combat mode is off for us. */
	public static boolean off() {
		return !on;
	}

	/** Whether we're in combat mode by Tab, its key, the wheel or a hit, waiting on Tab to end it. */
	public static boolean engaged() {
		return engaged;
	}

	/** Its key and the ] wheel's slot: on if it was off, off if it was on. */
	public static void toggle() {
		if (engaged) {
			sheathed();
		} else {
			engage();
		}
	}

	/** Combat mode on, till Tab or its key ends it. */
	public static void engage() {
		LocalPlayer player = Minecraft.getInstance().player;
		if (!FightModules.COMBAT_MODE || player == null || player.isSpectator()) {
			return;
		}
		engaged = true;
		update(player);
	}

	/**
	 * Tab sheathed to bare hands, or was tapped with them already bare: combat mode ends, you stand down
	 * ({@link StandDown}) and your guard goes down to one of the people you were fighting, to talk. True if it was on.
	 */
	public static boolean sheathed() {
		if (!engaged) {
			return false;
		}
		engaged = false;
		LocalPlayer player = Minecraft.getInstance().player;
		if (player != null) {
			com.jaymospowers.client.LockOnClient.lowerGuard();
			update(player);
			if (!on && ClientPlayNetworking.canSend(StandDown.Off.TYPE)) {
				ClientPlayNetworking.send(StandDown.Off.INSTANCE);
			}
		}
		return true;
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			return;
		}
		while (KEY != null && KEY.consumeClick()) {
			if (minecraft.gui.screen() == null) {
				toggle();
			}
		}
		if (player.isDeadOrDying()) {
			engaged = false;
		}
		update(player);
	}

	private static void update(LocalPlayer player) {
		on = !player.isSpectator() && (engaged || ChronoFlow.on(player)) && !DarkScytheFight.fights(player);
		if (on != sent && ClientPlayNetworking.canSend(FightMode.Mode.TYPE)) {
			sent = on;
			ClientPlayNetworking.send(new FightMode.Mode(on));
		}
	}
}
