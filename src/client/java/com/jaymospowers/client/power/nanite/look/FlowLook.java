package com.jaymospowers.client.power.nanite.look;

import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.client.power.nanite.cloud.CloudRegistry;
import com.jaymospowers.power.nanite.form.FormRules;
import com.jaymospowers.power.nanite.form.LandingRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/**
 * How your own movement looks as the body flows over the ground:
 * <ul>
 * <li>Pouring up a step or a ledge (see FlowRules): the view and the body rise onto it over a quarter of a second
 * instead of popping up in one go.</li>
 * <li>Landing a fall the cushion softens: the knees give for a moment (LandingLook) and a few cubes splash out at your
 * feet. Your own game sees your landing as it happens; the world tells everyone else.</li>
 * </ul>
 */
public final class FlowLook {
	private FlowLook() {
	}

	/** Of a step up, the share still to come after the tick it happened in, and how much of what's left each tick keeps. */
	private static final float KEEP = 0.72F;
	private static final float DECAY = 0.5F;
	/** The view never trails more than this far below your eyes (blocks), so it never dips into the ledge. */
	private static final float MOST = 1.15F;

	/** How far below the player the view and the body are drawn (blocks, 0 or less): this tick and the one before. */
	private static float offset;
	private static float lastOffset;
	private static double lastY = Double.NaN;
	private static boolean lastOnGround = true;
	/** The farthest fall since leaving the ground (blocks). */
	private static float fall;
	private static int playerId = -1;

	/** Once a tick, after your own player has moved. */
	public static void tick(final Minecraft minecraft) {
		final LocalPlayer player = minecraft.player;
		if (player == null || minecraft.level == null) {
			offset = 0.0F;
			lastOffset = 0.0F;
			lastY = Double.NaN;
			fall = 0.0F;
			return;
		}
		if (player.getId() != playerId) {
			playerId = player.getId();
			lastY = Double.NaN;
		}
		lastOffset = offset;
		offset *= DECAY;
		if (offset > -0.004F) {
			offset = 0.0F;
		}
		final double y = player.getY();
		final boolean onGround = player.onGround();
		if (!Double.isNaN(lastY) && lastOnGround && onGround && !player.isPassenger()) {
			final double rise = y - lastY;
			if (rise > 0.3 && rise < 3.0) {
				// poured up a step: the view catches up over the next few ticks
				offset = Math.max(-MOST, offset - (float) rise * KEEP);
			}
		}

		// landing: the cushion's soft landing (the world does a superhero landing itself)
		if (!onGround) {
			fall = Math.max(fall, player.fallDistance > 0.0 ? (float) player.fallDistance : 0.0F);
		} else if (!lastOnGround && !Double.isNaN(lastY)) {
			final float drop = fall + (float) Math.max(0.0, lastY - y);
			landed(player, drop);
			fall = 0.0F;
		} else {
			fall = 0.0F;
		}
		lastY = y;
		lastOnGround = onGround;
	}

	private static void landed(final LocalPlayer player, final float drop) {
		if (!FormRules.clientHasPowers.getAsBoolean() || drop <= LandingRules.SOFT_FALL || player.isInWater() || player.getAbilities().flying
			|| player.isPassenger()) {
			return;
		}
		final NanoState state = NanoAttachments.get(player);
		if (state.form() != NanoForm.HUMAN || !state.feature(NanoFeatures.CUSHION)
			|| player.isShiftKeyDown() && state.feature(NanoFeatures.LANDING) && drop > LandingRules.MIN_FALL) {
			return; // (crouched for a big one: that's a superhero landing)
		}
		CloudRegistry.softLanding(player.getId(), LandingRules.softPower(drop));
		player.level().playLocalSound(player.getX(), player.getY(), player.getZ(), NanoSounds.SHIFT, SoundSource.PLAYERS,
			0.4F + 0.2F * LandingRules.softPower(drop), 1.3F + player.getRandom().nextFloat() * 0.1F, false);
	}

	/** How far below the player to draw the view and their body right now (blocks, 0 or less): only your own. */
	public static float offset(final Entity entity, final float partialTick) {
		if (entity == null || entity.getId() != playerId || !(entity instanceof LocalPlayer)) {
			return 0.0F;
		}
		return Mth.lerp(partialTick, lastOffset, offset);
	}
}
