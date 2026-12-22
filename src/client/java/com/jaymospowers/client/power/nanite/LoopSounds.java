package com.jaymospowers.client.power.nanite;

import java.util.HashMap;
import java.util.Map;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoForm;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Sounds that keep going while a form lasts, following the player around:
 *  - the swarm flying: a soft buzz that never quite stops, louder and higher the faster it flies
 *  - thrusters: the jets' roar, steady at a hover, louder and higher as you speed up, highest on the boosters
 */
public final class LoopSounds {
	private LoopSounds() {
	}

	/** Players farther away than this (blocks) aren't heard. */
	private static final double HEARD_WITHIN = 24.0;
	/** About the swarm's top speed with sprint held (blocks per tick). */
	private static final double SWARM_FAST = 0.5;

	private static final Map<Integer, Roll> PLAYING = new HashMap<>();

	public static void tick(final Minecraft minecraft) {
		if (minecraft.level == null || minecraft.player == null) {
			PLAYING.clear();
			return;
		}
		PLAYING.values().removeIf(Roll::isStopped);
		for (AbstractClientPlayer player : minecraft.level.players()) {
			final NanoForm form = loopFor(player);
			if (form != null && player.distanceToSqr(minecraft.player) < HEARD_WITHIN * HEARD_WITHIN && !PLAYING.containsKey(player.getId())) {
				final Roll roll = new Roll(player, form);
				PLAYING.put(player.getId(), roll);
				minecraft.getSoundManager().play(roll);
			}
		}
	}

	/**
	 * What this player's loop is heading toward right now: {loudness, pitch} ({0, 1} for none).
	 * (Also used by the tests, for the videos.)
	 */
	public static float[] level(final Player player) {
		final NanoForm form = loopFor(player);
		if (form == NanoForm.SWARM) {
			final double fast = Mth.clamp(speedOf(player, true) / SWARM_FAST, 0.0, 1.0);
			return new float[] {(float) (0.16 + 0.34 * fast), (float) (0.88 + 0.32 * fast)};
		}
		if (form == NanoForm.THRUST) {
			final float power = com.jaymospowers.power.nanite.form.ThrustRules.power(speedOf(player, true));
			return new float[] {0.34F + 0.26F * Math.min(power, 1.0F) + 0.2F * Math.max(power - 1.0F, 0.0F),
				0.86F + 0.16F * Math.min(power, 1.0F) + 0.2F * Math.max(power - 1.0F, 0.0F)};
		}
		if (form == NanoForm.GRAPPLE) {
			// silent while the arm shoots out (it has its own sound), then the strand whirring as it reels you in
			final com.jaymospowers.power.nanite.form.GrappleHold hold = com.jaymospowers.power.nanite.form.GrappleRules.hold(player);
			if (hold == null || com.jaymospowers.power.nanite.form.GrappleRules.elapsed(player, hold) < com.jaymospowers.power.nanite.form.GrappleRules.shoot(player)) {
				return new float[] {0.0F, 1.0F};
			}
			final double fast = Mth.clamp(speedOf(player, true) / com.jaymospowers.power.nanite.form.GrappleRules.REEL, 0.0, 1.0);
			if (player == net.minecraft.client.Minecraft.getInstance().player && !com.jaymospowers.power.nanite.form.GrappleRules.reelIn
				&& !com.jaymospowers.power.nanite.form.GrappleRules.hauled) {
				// holding on, not reeling: just the strand's hum, louder as you swing faster
				return new float[] {(float) (0.06 + 0.3 * fast), (float) (0.7 + 0.4 * fast)};
			}
			return new float[] {(float) (0.22 + 0.5 * fast), (float) (0.78 + 0.5 * fast)};
		}
		return new float[] {0.0F, 1.0F};
	}

	/** Which loop this player should have: the swarm's (the limb thrusters' too), the thrusters', the grapple's, or none. */
	private static @Nullable NanoForm loopFor(final Player player) {
		final NanoForm form = NanoAttachments.get(player).form();
		if (form == NanoForm.THRUST && com.jaymospowers.power.nanite.form.ThrustRules.limbs(NanoAttachments.get(player)) && !player.isSpectator()) {
			return NanoForm.SWARM; // the limb thrusters: no jets roaring, the swarm's buzz from the streams of cubes
		}
		return !player.isSpectator() && (form == NanoForm.SWARM || form == NanoForm.THRUST || form == NanoForm.GRAPPLE) ? form : null;
	}

	/** How fast this player moved last tick (blocks per tick): along the ground, or in any direction. */
	private static double speedOf(final Player player, final boolean upAndDown) {
		final double dx = player.getX() - player.xo;
		final double dy = upAndDown ? player.getY() - player.yo : 0.0;
		final double dz = player.getZ() - player.zo;
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	private static final class Roll extends AbstractTickableSoundInstance {
		private final Player player;
		private final NanoForm form;

		Roll(final Player player, final NanoForm form) {
			super(form == NanoForm.SWARM ? NanoSounds.SWARM : form == NanoForm.THRUST ? NanoSounds.THRUST_LOOP
				: form == NanoForm.GRAPPLE ? NanoSounds.GRAPPLE_REEL : NanoSounds.ROLL, SoundSource.PLAYERS,
				SoundInstance.createUnseededRandom());
			this.player = player;
			this.form = form;
			this.looping = true;
			this.delay = 0;
			this.volume = 0.0F;
			this.pitch = 0.8F;
			this.x = player.getX();
			this.y = player.getY();
			this.z = player.getZ();
		}

		@Override
		public void tick() {
			final Minecraft minecraft = Minecraft.getInstance();
			if (this.player.isRemoved() || loopFor(this.player) != this.form || minecraft.player == null
				|| this.player.distanceToSqr(minecraft.player) > (HEARD_WITHIN + 4.0) * (HEARD_WITHIN + 4.0)) {
				this.stop();
				return;
			}
			this.x = this.player.getX();
			this.y = this.player.getY() + (this.form == NanoForm.SWARM ? 0.3 : this.form == NanoForm.THRUST ? 0.6 : this.form == NanoForm.GRAPPLE ? 1.1 : 0.2);
			this.z = this.player.getZ();
			final float[] level = level(this.player);
			this.volume += (level[0] - this.volume) * (level[0] > this.volume ? 0.45F : 0.3F);
			this.pitch = level[1];
		}

		@Override
		public boolean canStartSilent() {
			return true;
		}
	}
}
