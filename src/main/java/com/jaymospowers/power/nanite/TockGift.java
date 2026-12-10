package com.jaymospowers.power.nanite;

import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.item.NanoItems;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * (Andy's nanite picks A3, B1, 2026-12-09) Asking the Mad Tinkerer about Tock, his nanite AI: to a Tinkerer (first or second
 * calling) he gives a copy, a handful of its nanites, free; anyone else is turned away kindly, since it needs hands kept busy at
 * a bench. Asked from his talk menu (ZFighterAndroid.talkMenu), at his tower, his lab or on the road.
 */
public final class TockGift {
	private TockGift() {
	}

	/** What he says back to {@code player} asking about Tock (a lang key), handing over a copy if they may have one. */
	public static String ask(final ServerPlayer player) {
		if (NanoAttachments.get(player).absorbed() || player.getInventory().countItem(NanoItems.NANITES) > 0) {
			return "talk.jaymospowers.tinkerer.tock.already";
		}
		if (!player.isCreative() && net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jaymoskingdoms")
			&& !com.jaymospowers.compat.KingdomsCompat.tinkerer(player)) {
			return "talk.jaymospowers.tinkerer.tock.refused";
		}
		final ItemStack copy = new ItemStack(NanoItems.NANITES);
		player.getInventory().placeItemBackInInventory(copy, net.minecraft.util.Prediction.SERVER_ONLY);
		return "talk.jaymospowers.tinkerer.tock.given";
	}
}
