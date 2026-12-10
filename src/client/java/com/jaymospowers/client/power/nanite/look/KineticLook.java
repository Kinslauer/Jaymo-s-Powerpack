package com.jaymospowers.client.power.nanite.look;

import java.util.HashMap;
import java.util.Map;
import com.jaymospowers.power.nanite.form.KineticRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;

/**
 * The kinetic charge, as it looks: the stored charge makes the nanites' light brighter and more violet (pulsing quicker
 * once it's full), and letting it out flashes the whole body bright violet for a moment.
 */
public final class KineticLook {
	private KineticLook() {
	}

	/** How full the charge is (0 to 1) and how bright the flash of a blast just let out still is (0 to 1). */
	public record Charge(float charge, float flash) {
		public static final Charge NONE = new Charge(0.0F, 0.0F);
	}

	/** How long the flash of a blast lasts (seconds). */
	private static final float FLASH = 0.6F;

	/** When each player last let a blast out (game seconds), and how full it was. */
	private static final Map<Integer, float[]> BLASTS = new HashMap<>();

	/** A blast just went off (from the world). */
	public static void blast(final int entityId, final float power) {
		blast(entityId, power, (float) KineticRules.range(power), (float) KineticRules.HALF_ANGLE, false);
	}

	/** ...as far and as wide as it went (the suit's Piercing and Multishot), and alight with Flame. */
	public static void blast(final int entityId, final float power, final float reach, final float spread, final boolean flame) {
		synchronized (BLASTS) {
			BLASTS.put(entityId, new float[] {secondsNow(), power});
		}
		Minecraft.getInstance().execute(() -> burst(entityId, power, reach, spread, flame));
	}

	/** The blast's nanites: mostly the body's own dark ones, some lit violet with the charge. */
	private static final int[] BURST_DARK = {0xFF1E2228, 0xFF2A2F37, 0xFF353B45};
	private static final int[] BURST_LIT = {0xFF9B5CFF, 0xFFB78BFF, 0xFF7C45E8, 0xFFD2B8FF};
	/** ...and with Flame, the lit ones burning orange and yellow instead. */
	private static final int[] BURST_FIRE = {0xFFFF8A1E, 0xFFFFB02E, 0xFFFF5A12, 0xFFFFD45A};

	/**
	 * The blast itself: the fist's nanites shot out the way you punched in a cone that twists as it goes (as far as the
	 * blast reaches), then flying back into the hand. More of them, and farther, the fuller the charge was.
	 */
	private static void burst(final int entityId, final float power, final float reach, final float spread, final boolean flame) {
		final Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null || !(minecraft.level.getEntity(entityId) instanceof Player player)) {
			return;
		}
		final net.minecraft.world.phys.Vec3 look = player.getLookAngle();
		final net.minecraft.world.phys.Vec3 eye = player.getEyePosition();
		final float yaw = player.getYRot() * net.minecraft.util.Mth.DEG_TO_RAD;
		final net.minecraft.world.phys.Vec3 right = new net.minecraft.world.phys.Vec3(-net.minecraft.util.Mth.cos(yaw), 0.0, -net.minecraft.util.Mth.sin(yaw));
		final net.minecraft.world.phys.Vec3 fist = eye.add(look.scale(0.45)).add(right.scale(0.3)).add(0.0, -0.32, 0.0);
		net.minecraft.world.phys.Vec3 side = look.cross(new net.minecraft.world.phys.Vec3(0.0, 1.0, 0.0));
		side = side.lengthSqr() < 1.0E-6 ? new net.minecraft.world.phys.Vec3(1.0, 0.0, 0.0) : side.normalize();
		final net.minecraft.world.phys.Vec3 up = side.cross(look).normalize();
		final float range = reach;
		final float drag = 3.2F;
		final float widest = (float) Math.tan(Math.toRadians(Math.min(spread, 80.0F))) * 0.6F;
		final java.util.SplittableRandom random = new java.util.SplittableRandom(entityId * 31L + (long) (secondsNow() * 20.0F));
		final int count = Math.round(110.0F + 220.0F * power);
		for (int k = 0; k < count; k++) {
			// (each goes out to somewhere between half and all of the reach before the air stops it)
			final float out = range * drag * (0.55F + 0.5F * (float) random.nextDouble());
			final double turn = random.nextDouble() * Math.PI * 2.0;
			final float wide = out * widest * (float) Math.sqrt(random.nextDouble());
			final float cos = (float) Math.cos(turn);
			final float sin = (float) Math.sin(turn);
			// out across the cone, and a little around it (the twist)
			final double vx = look.x * out + (side.x * cos + up.x * sin) * wide + (-side.x * sin + up.x * cos) * wide * 0.4;
			final double vy = look.y * out + (side.y * cos + up.y * sin) * wide + (-side.y * sin + up.y * cos) * wide * 0.4;
			final double vz = look.z * out + (side.z * cos + up.z * sin) * wide + (-side.z * sin + up.z * cos) * wide * 0.4;
			final boolean lit = random.nextDouble() < (flame ? 0.55 : 0.35) + 0.25 * power;
			final int[] litColors = flame ? BURST_FIRE : BURST_LIT;
			final int color = lit ? litColors[random.nextInt(litColors.length)] : BURST_DARK[random.nextInt(BURST_DARK.length)];
			Dust.nanite(fist.x + (random.nextDouble() - 0.5) * 0.12, fist.y + (random.nextDouble() - 0.5) * 0.12, fist.z + (random.nextDouble() - 0.5) * 0.12,
				(float) vx, (float) vy, (float) vz, 1.6F, color, 0.5F / 16.0F * (0.5F + 0.45F * (float) random.nextDouble()), 0.6F, drag,
				Dust.NO_FLOOR, entityId, 0.36F + 0.16F * (float) random.nextDouble(), lit);
		}
	}

	/** The charge and flash for this player right now. */
	public static Charge of(final Player player) {
		final float charge = KineticRules.power(NanoAttachments.charge(player));
		float flash = 0.0F;
		final float[] blast;
		synchronized (BLASTS) {
			blast = BLASTS.get(player.getId());
		}
		if (blast != null) {
			final float t = secondsNow() - blast[0];
			if (t < 0.0F || t > FLASH) {
				synchronized (BLASTS) {
					BLASTS.remove(player.getId());
				}
			} else {
				flash = (0.4F + 0.6F * blast[1]) * (1.0F - t / FLASH) * (1.0F - t / FLASH);
			}
		}
		return charge <= 0.0F && flash <= 0.0F ? Charge.NONE : new Charge(charge, flash);
	}

	private static float secondsNow() {
		final Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null) {
			return 0.0F;
		}
		final float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true);
		return (float) (((minecraft.level.getGameTime() % 2000000L) + partial) / 20.0);
	}
}
