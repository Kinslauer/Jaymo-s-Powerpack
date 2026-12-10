package com.jaymoskingdoms.client.forms;

import com.jaymoskingdoms.forms.Styles;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

/**
 * The fighting styles on the client: what Powers' Strings and Styles page ({@code client.combat.StringsStylesScreen})
 * calls, by reflection with plain types, to choose a style for a kind of weapon ({@link Styles.Pick}).
 */
public final class StylesClient {
	private StylesClient() {
	}

	/** Asks to fight in the style {@code style} ({@link Styles.Style#key}; empty for plain) with weapons of the kind {@code family}. */
	public static void pick(String family, String style) {
		if (ClientPlayNetworking.canSend(Styles.Pick.TYPE)) {
			ClientPlayNetworking.send(new Styles.Pick(family, style));
		}
	}
}
