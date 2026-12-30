package com.jaymospowers.client;

import com.jaymospowers.client.power.web.WebView;
import com.jaymospowers.client.power.xenoform.SkitterCeiling;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

/**
 * Whose view is turned over because its body is: Skitter on a ceiling ({@link SkitterCeiling}), a web slinger crawling along
 * one or hanging head down ({@link WebView}). The camera, the mouse and the strafe keys all ask here, so they always agree.
 */
public final class TurnedView {
	private TurnedView() {
	}

	/** How far over {@code entity}'s view is turned (0 upright, 1 upside down), smoothed. */
	public static float amount(@Nullable Entity entity, float partialTicks) {
		return Math.max(SkitterCeiling.amount(entity, partialTicks), WebView.over(entity, partialTicks));
	}

	/** How far (blocks) the eyes go down with it, at {@code amount} over. */
	public static double drop(Entity entity, float amount) {
		// eyes at the head, which now hangs at the bottom of its box; flat against a ceiling it only hangs a little lower
		double mirrored = entity.getBbHeight() - 2.0 * entity.getEyeHeight();
		return (WebView.crawling(entity) ? -WebView.CRAWL_DROP : mirrored) * amount;
	}

	/** More than half turned over: the mouse and strafe keys go by the turned view. */
	public static boolean overturned(@Nullable Entity entity) {
		return amount(entity, 1.0F) > 0.5F;
	}
}
