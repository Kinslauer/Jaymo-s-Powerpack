package com.jaymospowers.client.power.nanite.look;

import com.jaymospowers.client.power.nanite.NanoSettings;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoForm;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The scout swarm in first person (Andy 2026-12-10: "swarm mode doesn't seem to turn me into nanites"): your eyes sit in the
 * middle of the cloud, so in first person you saw nothing of it, only the world from ankle height. Now the view drops back
 * behind and a little above the cloud as you come apart (never through a wall), and your own cubes are drawn, so you watch
 * yourself scatter, fly as a swarm and stream back together into your body. It slides back into your eyes as you reform.
 * Third person already shows you, so it does nothing there. Off with the "Swarm view" switch (or /nano swarmview off).
 */
public final class SwarmView {
	private SwarmView() {
	}

	/** How far behind the cloud the view drops (blocks), and how far above your eyes; less where a wall is in the way. */
	public static final double BACK = 2.6, UP = 0.45;
	/** The same behind The Unbound, which is far bigger. */
	private static final double UNBOUND_BACK = 6.0, UNBOUND_UP = 1.0;
	/** Room kept between the view and the block it backed up against. */
	private static final double CLEARANCE = 0.2;
	/** How much of the way the view has dropped back (0 in your eyes, 1 all the way); your own cubes show from this on. */
	private static final float SHOW_FROM = 0.05F;

	private static float pull;
	/** How much of the way out to The Unbound's view (0 to 1). */
	private static float out;
	private static long lastNanos;

	/** Your own player, as a swarm, with the swarm view on? */
	private static boolean wanted(final LocalPlayer player) {
		return NanoSettings.enabled && NanoSettings.swarmView && !player.isSpectator()
			&& NanoAttachments.get(player).form() == NanoForm.SWARM && com.jaymospowers.client.power.nanite.NanoLook.drawsCubes(player);
	}

	/**
	 * How far to move the view this frame (world blocks), easing toward where it should be; null for no change. Called once a
	 * frame while the camera is placed, after the eyes ({@code eyes}) and the look ({@code yaw}, {@code pitch}) are set.
	 */
	public static @Nullable Vec3 offset(final @Nullable Entity entity, final boolean thirdPerson, final Vec3 eyes, final float yaw, final float pitch) {
		final long now = System.nanoTime();
		final float dt = lastNanos == 0L ? 0.0F : Math.min(0.1F, (now - lastNanos) / 1.0E9F);
		lastNanos = now;
		if (thirdPerson || !(entity instanceof LocalPlayer player)) {
			pull = 0.0F;
			return null;
		}
		final boolean want = wanted(player);
		pull += ((want ? 1.0F : 0.0F) - pull) * (1.0F - (float) Math.exp(-dt * (want ? 6.0F : 8.0F)));
		out += ((com.jaymospowers.power.nanite.unbound.Unbound.on(player) ? 1.0F : 0.0F) - out) * (1.0F - (float) Math.exp(-dt * 3.0F));
		if (!want && pull < 0.01F) {
			pull = 0.0F;
		}
		if (pull <= 0.0F) {
			return null;
		}
		final float ease = pull * pull * (3.0F - 2.0F * pull);
		// behind where you look (flattened a little, so looking down doesn't put the view straight overhead), and up a bit
		final Vec3 look = Vec3.directionFromRotation(pitch * 0.6F, yaw);
		final Vec3 want3 = look.scale(-(BACK + (UNBOUND_BACK - BACK) * out) * ease).add(0.0, (UP + (UNBOUND_UP - UP) * out) * ease, 0.0);
		final double length = want3.length();
		if (length < 1.0E-4) {
			return null;
		}
		final Vec3 dir = want3.scale(1.0 / length);
		final Vec3 to = eyes.add(dir.scale(length + CLEARANCE));
		final HitResult hit = player.level().clip(new ClipContext(eyes, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player));
		double distance = length;
		if (hit.getType() != HitResult.Type.MISS) {
			distance = Math.max(0.0, Math.min(length, hit.getLocation().distanceTo(eyes) - CLEARANCE));
		}
		return dir.scale(distance);
	}

	/** Should your own cubes be drawn in first person this frame (the view has dropped back far enough to see them)? */
	public static boolean showOwnSwarm(final @Nullable Entity entity) {
		return entity instanceof LocalPlayer && pull >= SHOW_FROM;
	}
}
