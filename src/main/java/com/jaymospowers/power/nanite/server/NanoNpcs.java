package com.jaymospowers.power.nanite.server;

import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.form.LandingRules;
import com.jaymospowers.power.nanite.form.SuitColors;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * The nanite folk who aren't players wear the forms too (Andy's nanite pick D9): the Mad Tinkerer and his copies (the
 * {@code jaymospowers_scientist} tag), and anyone else given {@link #SWARM_TAG}. Their bodies land the nanites' way: a big
 * fall comes down on one knee with the pack's one landing look in amethyst, a smaller one gives at the knees, and neither
 * hurts. The poses are drawn on their own (MCA) bodies by the same code as a player's (ThrustPoseMixin on every humanoid
 * model). His other works in the world (the swarm at his side, the wall, the bridge, the pulse and the decoy) are Tock's,
 * TockWorks.
 */
public final class NanoNpcs {
	/** On a body that's nanites through, beside the Tinkerer's own tag. */
	public static final String SWARM_TAG = "jaymosnanites_swarm";
	/** From this far a fall is a knee landing (blocks): the pack's big-fall mark (LandingFx). */
	static final double KNEE_FALL = 8.0;

	private NanoNpcs() {
	}

	/** Not a player, and nanites through. */
	public static boolean nanite(final LivingEntity entity) {
		return !(entity instanceof Player) && (entity.entityTags().contains(com.jaymospowers.power.zfighter.ZFighterAndroid.TAG)
			|| entity.entityTags().contains(SWARM_TAG));
	}

	/** A nanite body landing a fall that would hurt {@code damage}: it lands the nanites' way and takes none. */
	public static int landed(final LivingEntity entity, final int damage) {
		if (damage <= 0 || !(entity.level() instanceof ServerLevel level) || entity.isPassenger() || !entity.isAlive()) {
			return damage;
		}
		final double fell = entity.fallDistance;
		if (fell >= KNEE_FALL) {
			final float power = LandingRules.power(fell);
			com.jaymospowers.core.fx.LandingFx.land(entity, power, SuitColors.OWN_LIGHTS);
			level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), NanoSounds.LANDING_SLAM, SoundSource.NEUTRAL,
				0.9F + 0.6F * power, 1.05F - 0.2F * power);
			send(entity, new NanoPayloads.Slam(entity.getId(), power, 0.0F), NanoPayloads.Slam.TYPE);
		} else {
			send(entity, new NanoPayloads.SoftLanding(entity.getId(), LandingRules.softPower(fell)), NanoPayloads.SoftLanding.TYPE);
		}
		return 0;
	}

	private static void send(final LivingEntity entity, final net.minecraft.network.protocol.common.custom.CustomPacketPayload payload,
		final net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<?> type) {
		for (ServerPlayer watcher : PlayerLookup.tracking(entity)) {
			if (ServerPlayNetworking.canSend(watcher, type)) {
				ServerPlayNetworking.send(watcher, payload);
			}
		}
	}
}
