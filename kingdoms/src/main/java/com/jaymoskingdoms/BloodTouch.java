package com.jaymoskingdoms;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/**
 * What an Emberborn's flame and a Frostborn's cold do outside a fight, on the Magic screen's everyday ring ({@link
 * MagicMenu}). Andy (2026-11-30): "their utilities should be added to the magic screen. they get the utility before
 * unlocking the awakening". Theirs by blood, so it needs no class and no perk, and someone who casts nothing else opens
 * the screen to it alone. Jaymo's Powers does it ({@code EmberKindle#touch}, {@code FrostBeam#touch}); without it there's none.
 */
public final class BloodTouch {
	/** The picks: an Emberborn's and a Frostborn's. */
	public static final String EMBER = "ember_touch", FROST = "frost_touch";

	private BloodTouch() {
	}

	/** {@code player}'s pick on the screen, or null (another blood, or no Jaymo's Powers). */
	public static @Nullable String of(ServerPlayer player) {
		if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return null;
		}
		return Heritage.is(player, Heritage.Kind.EMBERBORN) ? EMBER : Heritage.is(player, Heritage.Kind.FROSTBORN) ? FROST : null;
	}

	/** Does it where {@code player} looks, or says why nothing happened. */
	public static void cast(ServerPlayer player) {
		String id = of(player);
		if (id != null && !PowersCompat.sprintMove(id.equals(EMBER) ? "com.jaymospowers.power.ember.EmberKindle"
			: "com.jaymospowers.power.zfighter.FrostBeam", "touch", player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.cantrip.nothing." + id));
		}
	}
}
