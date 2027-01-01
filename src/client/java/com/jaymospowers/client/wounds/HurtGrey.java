package com.jaymospowers.client.wounds;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.wounds.Downed;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * The world goes grey as you near the end (Andy's AAA polish tips, 2026-12-02: "desaturate the screen and add a heartbeat
 * sound at low health"). As the lower of head and body (what kills you, as {@link PainHud} reads it) falls under
 * {@link #FROM}, the colour drains out of the view in {@link #STEPS} steps, the last at {@link #FULL} and below; the
 * heartbeat is {@link PainHud}'s. Not while downed ({@link DownedHud} greys the screen its own way), nor in creative or
 * spectator. Inside the black ({@code power.web.InsideBlack}) it's always most of the way there. A post effect ({@code post_effect/hurt_grey_1..4}), asked for by {@code HurtGreyGameRendererMixin}.
 */
public final class HurtGrey {
	/** The share of head or body left where the grey begins, and where it's at its fullest. */
	static final float FROM = 0.4F, FULL = 0.05F;
	static final int STEPS = 4;
	private static final Identifier[] EFFECTS = new Identifier[STEPS];

	static {
		for (int i = 0; i < STEPS; i++) {
			EFFECTS[i] = JaymosPowers.id("hurt_grey_" + (i + 1));
		}
	}

	private HurtGrey() {
	}

	/** The grey to lay over the world now, or null for none. */
	public static @Nullable Identifier effect() {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null || !player.isAlive() || player.isCreative() || player.isSpectator() || Downed.isDowned(player)) {
			return null;
		}
		if (player.level().dimension() == com.jaymospowers.power.web.InsideBlack.LEVEL) {
			// (there's no colour in there but yours)
			return EFFECTS[STEPS - 2];
		}
		float vital = Math.min(WoundsHud.part(0), WoundsHud.part(1));
		if (vital >= FROM) {
			return null;
		}
		int step = (int) Math.ceil((FROM - vital) / (FROM - FULL) * STEPS);
		return EFFECTS[Math.clamp(step, 1, STEPS) - 1];
	}
}
