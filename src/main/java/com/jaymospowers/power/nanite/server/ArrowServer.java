package com.jaymospowers.power.nanite.server;

import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.form.ArrowRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.phys.Vec3;

/** Arrows slipping through nanite bodies (see ArrowRules), on the world's side: paid for, heard, and shown to everyone near. */
public final class ArrowServer {
	private ArrowServer() {
	}

	/** Does this arrow, hitting this player here, slip through (paid for now, if so)? */
	public static boolean through(final ServerPlayer player, final AbstractArrow arrow, final Vec3 at) {
		if (!ArrowRules.slipsThrough(player, arrow) || !NanoServer.drain(player, ArrowRules.COST)) {
			return false;
		}
		final Vec3 way = arrow.getDeltaMovement();
		player.level().playSound(null, at.x, at.y, at.z, NanoSounds.SCATTER, SoundSource.PLAYERS, 0.45F, 1.75F + player.getRandom().nextFloat() * 0.2F);
		// everyone near sees the cubes part round it (and the player too, in third person)
		NanoServer.show(player, new NanoPayloads.ArrowThrough(player.getId(), arrow.getId(), (float) at.x, (float) at.y, (float) at.z,
			(float) way.x, (float) way.y, (float) way.z));
		NaniteBody.event("[nanotech] an arrow slipped through {} ({} energy left)", player.getName().getString(),
			String.format("%.1f", NanoAttachments.energy(player)));
		return true;
	}
}
