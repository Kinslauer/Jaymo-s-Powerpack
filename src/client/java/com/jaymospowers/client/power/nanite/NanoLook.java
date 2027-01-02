package com.jaymospowers.client.power.nanite;

import com.jaymospowers.power.nanite.form.NanoAttachments;
import net.minecraft.world.entity.player.Player;

/** Who is drawn as nanite cubes. */
public final class NanoLook {
	private NanoLook() {
	}

	/**
	 * Animates a model the way the game is about to draw it: its own animation, then every pose of ours over it (a weapon's
	 * stance, a dodge, a hang). Cubes drawn on a body that only had its own animation stood beside an arm that was somewhere else.
	 */
	@SuppressWarnings({"unchecked", "rawtypes"})
	public static void pose(final net.minecraft.client.model.Model model, final Object state) {
		model.setupAnim(state);
		com.jaymospowers.client.ModelPoses.applyDrawn(model, state);
	}

	/**
	 * Players who absorbed nanites. In a world without the mod nobody can absorb anything,
	 * so there the look is just a cosmetic for everyone (like the early test builds).
	 */
	public static boolean cubes(final Player player) {
		return NanoSettings.enabled && (!NanoInput.worldHasMod() || NanoAttachments.get(player).absorbed());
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
		// (the legs form counts: only the legs are nanites, drawn by NaniteLegs over your own look)
		return (nano.form() == com.jaymospowers.power.nanite.form.NanoForm.HUMAN || com.jaymospowers.power.nanite.form.NanoArms.legsForm(nano.form())) && !tool.any() && !grapple.any() && !grab.any()
			&& kinetic.charge() <= 0.0F && kinetic.flash() <= 0.0F && !suitShowing && !nano.suited() && !skinChanging
			&& !nano.blending() && !nano.chilled() && !com.jaymospowers.client.power.nanite.look.LavaShellLook.up(player.getId()) && !com.jaymospowers.power.nanite.form.DecoyRules.out(player)
			// (a barrage: both arms are nanites, pick b7)
			&& !com.jaymospowers.power.nanite.form.PunchRules.barraging(player);
	}

	/** How full this player's nanite energy is (0 to 1; full where powers cost nothing). */
	public static float energy(final Player player) {
		return com.jaymospowers.power.nanite.form.EnergyRules.fair(player)
			? com.jaymospowers.power.nanite.form.EnergyRules.energy(player) / com.jaymospowers.power.nanite.form.EnergyRules.max(player) : 1.0F;
	}

	/**
	 * Giant: the cubes spread out rather than grow, so a giant is see-through (each cube this share of the size it would
	 * be if it grew with the body: about its normal size). Packed in (smaller than normal), they shrink with the body.
	 */
	public static float spread(final float scale) {
		return scale > 1.02F ? Math.max(0.45F, 1.2F / scale) : 1.0F;
	}

	/**
	 * One of the nanite powers' body poses is on this player (thrusters, the grapple arm, the other hand snatching drops,
	 * a nano tool, the knee landing): Fresh Animations steps aside for it, as it does for our other poses
	 * (PoseTakeover), so the pose isn't moved out from under the nanites (Andy's nanite pick D7).
	 */
	public static boolean posed(final net.minecraft.client.renderer.entity.state.AvatarRenderState state) {
		final net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState data = (net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState) state;
		final com.jaymospowers.client.power.nanite.look.ThrustLook.Pose thrust = data.getData(com.jaymospowers.client.power.nanite.cloud.CloudRegistry.THRUST);
		final com.jaymospowers.client.power.nanite.look.GrappleLook.Pose grapple = data.getData(com.jaymospowers.client.power.nanite.cloud.CloudRegistry.GRAPPLE);
		final com.jaymospowers.client.power.nanite.look.GrabLook.Pose grab = data.getData(com.jaymospowers.client.power.nanite.cloud.CloudRegistry.GRAB);
		final com.jaymospowers.client.power.nanite.look.ToolLook.Pose tool = data.getData(com.jaymospowers.client.power.nanite.cloud.CloudRegistry.TOOL);
		final com.jaymospowers.client.power.nanite.look.LandingLook.Pose landing = data.getData(com.jaymospowers.client.power.nanite.cloud.CloudRegistry.LANDING);
		final com.jaymospowers.client.power.nanite.look.ClimbLook.Pose climb = data.getData(com.jaymospowers.client.power.nanite.cloud.CloudRegistry.CLIMB);
		return thrust != null && thrust.posed() || grapple != null && grapple.any() || grab != null && grab.any()
			|| tool != null && tool.any() || landing != null && landing.any() || climb != null && climb.active();
	}
}
