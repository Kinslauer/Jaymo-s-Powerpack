package com.jaymoskingdoms.client;

import com.jaymoskingdoms.NameCards;
import java.util.concurrent.atomic.AtomicLong;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.Hud;

/**
 * The client half of {@link NameCards}: the name goes to the game's title, which Jaymo's Powers draws as its title card. A
 * talk hides the HUD, so the card is let through it ({@link #SHARE}, read by Powers' {@code TitleCard}): the name comes up as
 * it's given.
 */
final class NameCardClient {
	/** Fabric Loader's object share: until when (System.nanoTime) a name's card shows though the HUD is hidden. */
	private static final String SHARE = "jaymos:name_card_until";
	/** Ticks: fade in, stay, fade out. */
	private static final int IN = 8, STAY = 50, OUT = 16;

	private NameCardClient() {
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(NameCards.Show.TYPE, (payload, context) -> {
			until().set(System.nanoTime() + (IN + STAY + OUT + 10) * 50_000_000L);
			Hud hud = context.client().gui.hud;
			hud.clearTitles();
			hud.setTimes(IN, STAY, OUT);
			payload.what().ifPresent(hud::setSubtitle);
			hud.setTitle(payload.name());
		});
	}

	private static AtomicLong until() {
		FabricLoader.getInstance().getObjectShare().putIfAbsent(SHARE, new AtomicLong(System.nanoTime()));
		return (AtomicLong)FabricLoader.getInstance().getObjectShare().get(SHARE);
	}
}
