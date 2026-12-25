package com.jaymospowers.power.nanite.server;

import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.Inside;
import com.jaymospowers.power.nanite.form.InsideKind;
import com.jaymospowers.power.nanite.form.KineticRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * A lightning rod inside you. In a thunderstorm, out under the sky, lightning the storm would strike
 * within {@link #DRAW} blocks of you strikes you instead (the "Draw lightning" switch off: it doesn't). A strike on you is
 * grounded by the rod through your cubes: no harm and no fire. Instead your energy overcharges, past its most by
 * {@link EnergyRules#OVERCHARGE}, draining back down over 30 seconds if you don't spend it; your kinetic charge fills; and
 * sparks run over you while it lasts. It's still lightning, all round you: it lights fires, and hits anyone near.
 */
public final class LightningRodServer {
	private LightningRodServer() {
	}

	/** How far from you (sideways, blocks) the storm's lightning is drawn to you. */
	public static final double DRAW = 48.0;

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(LightningRodServer::tick);
	}

	/** A rod inside this player (and nanites in them to hold it)? */
	public static boolean hasRod(final Player player) {
		return NanoAttachments.get(player).absorbed() && !Inside.of(player).get(InsideKind.LIGHTNING_ROD).isEmpty();
	}

	/** Does this player draw the storm's lightning right now? */
	private static boolean draws(final ServerPlayer player) {
		return player.isAlive() && !player.isSpectator() && hasRod(player) && NanoAttachments.get(player).feature(NanoFeatures.LIGHTNING)
			&& player.level().canSeeSky(BlockPos.containing(player.getEyePosition()));
	}

	/**
	 * Where the storm's next bolt strikes (ServerLevel.findLightningTargetAround's answer): on the player with a rod in them
	 * nearest to it, within DRAW blocks; otherwise where it was going.
	 */
	public static BlockPos redirect(final ServerLevel level, final BlockPos target) {
		ServerPlayer nearest = null;
		double best = DRAW * DRAW;
		for (ServerPlayer player : level.players()) {
			if (!draws(player)) {
				continue;
			}
			final double dx = player.getX() - (target.getX() + 0.5);
			final double dz = player.getZ() - (target.getZ() + 0.5);
			final double distance = dx * dx + dz * dz;
			if (distance < best) {
				best = distance;
				nearest = player;
			}
		}
		if (nearest == null) {
			return target;
		}
		NaniteBody.event("[nanotech] the storm's lightning was drawn to {}'s rod ({} blocks off)", nearest.getName().getString(),
			Math.round(Math.sqrt(best)));
		return nearest.blockPosition(); // (out under the sky: at your feet)
	}

	/**
	 * The host with a rod in them that a storm's bolt headed for {@code target} is drawn to, where it strikes, or null if there's
	 * none near enough. Kingdoms' own storms ask this by name (PowersCompat.rodHost).
	 */
	public static @Nullable BlockPos host(final ServerLevel level, final BlockPos target) {
		final BlockPos to = redirect(level, target);
		return to == target ? null : to;
	}

	/** Is a strike on this player grounded by a rod inside them? */
	public static boolean grounds(final ServerPlayer player) {
		return hasRod(player);
	}

	/**
	 * Every tick a bolt touches you while a rod inside you grounds it: you don't burn, and the fire it starts doesn't start
	 * where you're standing (it still lights the ground around you).
	 */
	public static void grounded(final ServerPlayer player) {
		player.clearFire();
		final ServerLevel level = player.level();
		final net.minecraft.world.phys.AABB box = player.getBoundingBox().inflate(0.05);
		for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
			if (level.getBlockState(pos).is(net.minecraft.tags.BlockTags.FIRE)) {
				level.removeBlock(pos, false);
			}
		}
	}

	/** Struck, with a rod inside you: overcharged, charged up, sparking (Entity.thunderHit, once a bolt). */
	public static void struck(final ServerPlayer player, final LightningBolt bolt) {
		player.clearFire();
		NanoAttachments.setCharge(player, KineticRules.MAX);
		if (EnergyRules.fair(player)) {
			player.setAttached(NanoAttachments.OVERCHARGED, true);
			NanoAttachments.setEnergy(player, EnergyRules.top(player));
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_THUNDER.value(), SoundSource.PLAYERS, 1.0F, 1.6F);
		player.sendOverlayMessage(Txt.t("lightning.struck", "The lightning ran through your nanites: overcharged"));
		NaniteDeeds.challenge(player, "struck");
		NaniteBody.event("[nanotech] {} was struck by lightning with a rod inside: overcharged", player.getName().getString());
	}

	private static void tick(final MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (NanoAttachments.overcharged(player)) {
				drain(player);
			}
		}
	}

	/** A tick of being overcharged: draining back down to the most (in 30 seconds), and over once it's there. */
	public static void drain(final ServerPlayer player) {
		final float most = EnergyRules.max(player);
		final float energy = NanoAttachments.energy(player);
		if (!EnergyRules.fair(player) || !NanoAttachments.get(player).absorbed() || energy <= most + 1.0E-3F) {
			player.removeAttached(NanoAttachments.OVERCHARGED);
			NanoAttachments.setEnergy(player, Math.min(energy, most));
			return;
		}
		NanoAttachments.setEnergy(player, Math.max(most, energy - EnergyRules.OVERCHARGE / EnergyRules.OVERCHARGE_DRAIN_TICKS));
	}
}
