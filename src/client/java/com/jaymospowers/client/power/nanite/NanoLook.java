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

	/** How long a change back to yourself takes to settle before the skin closes over it (seconds, first person). */
	public static final float SETTLE = 1.2F;
	/** How long the skin takes to close over the cubes once a change is over (seconds): a band of light runs up the body. */
	public static final float FUSE = 0.5F;

	/**
	 * Standing as yourself with nothing of the nanites at work on the body: no nano tool, grapple, grab, kinetic charge,
	 * suit, thrusters, decoy, chameleon or skin change. Then (once any change is over) the body is drawn as your real skin,
	 * clothes and armor: nobody can tell, unless they see you change.
	 */
	public static boolean atRest(final Player player, final com.jaymospowers.power.nanite.form.NanoState nano,
		final com.jaymospowers.client.power.nanite.look.ToolLook.Pose tool,
		final com.jaymospowers.client.power.nanite.look.GrappleLook.Pose grapple,
		final com.jaymospowers.client.power.nanite.look.GrabLook.Pose grab,
		final com.jaymospowers.client.power.nanite.look.KineticLook.Charge kinetic,
		final boolean suitShowing, final boolean skinChanging) {
		return nano.form() == com.jaymospowers.power.nanite.form.NanoForm.HUMAN && !tool.any() && !grapple.any() && !grab.any()
			&& kinetic.charge() <= 0.0F && kinetic.flash() <= 0.0F && !suitShowing && !nano.suited() && !skinChanging
			&& !nano.blending() && !com.jaymospowers.power.nanite.form.DecoyRules.out(player);
	}

	/** How full this player's nanite energy is (0 to 1; full where powers cost nothing). */
	public static float energy(final Player player) {
		return com.jaymospowers.power.nanite.form.EnergyRules.energy(player) / com.jaymospowers.power.nanite.form.EnergyRules.MAX;
	}

	/**
	 * Giant: the cubes spread out rather than grow, so a giant is see-through (each cube this share of the size it would
	 * be if it grew with the body: about its normal size). Packed in (smaller than normal), they shrink with the body.
	 */
	public static float spread(final float scale) {
		return scale > 1.02F ? Math.max(0.45F, 1.2F / scale) : 1.0F;
	}
}
