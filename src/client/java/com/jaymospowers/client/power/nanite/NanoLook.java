package com.jaymospowers.client.power.nanite;

import com.jaymospowers.power.nanite.form.NanoAttachments;
import net.minecraft.world.entity.player.Player;

/** Who is drawn as nanite cubes. */
public final class NanoLook {
	private NanoLook() {
	}

	/**
	 * Players who absorbed nanites. In a world without the mod nobody can absorb anything,
	 * so there the look is just a cosmetic for everyone (like the early test builds).
	 * With Skin Deep installed too, it gives way to Skin Deep's swarm and forms.
	 */
	public static boolean cubes(final Player player) {
		return NanoSettings.enabled && (!NanoInput.worldHasMod() || NanoAttachments.get(player).absorbed())
			// with Skin Deep installed too: not while it's in charge of this body, or taking a picture of it (see SkinDeepLook)
			&& !SkinDeepLook.capturing() && !SkinDeepLook.drawsBody(player);
	}

	/**
	 * Drawn as cubes right now: the cube look, except a finished copy of someone else's skin (see MimicLook.perfect),
	 * unless they're blending in (the chameleon needs the cubes, in whatever skin they're wearing).
	 */
	public static boolean drawsCubes(final Player player) {
		return cubes(player) && (!com.jaymospowers.client.power.nanite.look.MimicLook.perfect(player) || com.jaymospowers.power.nanite.form.ChameleonRules.blending(player));
	}

	/**
	 * Giant: the cubes spread out rather than grow, so a giant is see-through (each cube this share of the size it would
	 * be if it grew with the body: about its normal size). Packed in (smaller than normal), they shrink with the body.
	 */
	public static float spread(final float scale) {
		return scale > 1.02F ? Math.max(0.45F, 1.2F / scale) : 1.0F;
	}
}
