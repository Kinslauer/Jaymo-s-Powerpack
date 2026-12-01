package com.jaymoskingdoms.client;

import com.jaymoskingdoms.FrostPrison;
import com.jaymoskingdoms.Heritage;
import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import com.jaymoskingdoms.HeritageKits;
import net.minecraft.client.KeyMapping;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.75) The heritage key, {@code ;}: a Warrior-born's tail, wrapped away or let out ({@link Heritage#gift}).
 * (0.7.262) A Bio-built's press buds copies in the last form, and held (a Bio-built's or a Rubber-folk's) it absorbs
 * ({@link HeritageHold}: the key is sent as held every other tick).
 */
final class FrostPrisonKey {
	private static KeyMapping key;

	private FrostPrisonKey() {
	}

	static void register() {
		key = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymoskingdoms.frost_prison", InputConstants.KEY_SEMICOLON,
			KeyMapping.Category.register(JaymosKingdoms.id("heritage"))));
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			while (key.consumeClick()) {
				if (minecraft.player != null && minecraft.gui.screen() == null) {
					cast(minecraft.player);
				}
			}
		});
		// (Andy, 2026-12-01) Jaymo's Powers' ] wheel has a heritage side: it shows the ability's name and presses the key for you
		var share = net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare();
		share.put("jaymoskingdoms:heritage_wheel_name", (java.util.function.Function<Player, Component>)FrostPrisonKey::name);
		share.put("jaymoskingdoms:heritage_wheel_cast", (Runnable)() -> {
			Player player = net.minecraft.client.Minecraft.getInstance().player;
			if (player != null) {
				cast(player);
			}
		});
	}

	/** What the heritage key does, sent to the server: needs a heritage. */
	private static void cast(Player player) {
		if (Heritage.of(player) != null && ClientPlayNetworking.canSend(FrostPrison.Cast.TYPE)) {
			ClientPlayNetworking.send(new FrostPrison.Cast());
		}
	}

	/** The heritage ability's name for the ] wheel: the blood's move, or just "Heritage ability"; null with no heritage. */
	private static @Nullable Component name(Player player) {
		if (Heritage.of(player) == null) {
			return null;
		}
		HeritageKits.Kit kit = HeritageKits.kit(player);
		return kit != null && kit.move() != HeritageKits.Move.NONE ? Component.translatable("kit.jaymoskingdoms.move." + kit.move().key())
			: Component.translatable("key.jaymoskingdoms.frost_prison");
	}
}
