package com.jaymospowers.power.nanite.server;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.ShareRules;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Sharing energy with a friend (see ShareRules): crouch and the suit key with empty hands, looking at them.
 * The world keeps who's giving to whom, moves the energy every tick, and stops it when it should; everyone sees the
 * stream of cubes (NanoAttachments.SHARING, drawn by the client's ShareStream).
 */
public final class ShareServer {
	private ShareServer() {
	}

	/** One giving: from whom, to whom, how long they've been out of sight, and how much has gone across so far. */
	private static final class Share {
		final ServerPlayer from;
		final Player to;
		int unseen;
		float given;
		float got;

		Share(final ServerPlayer from, final Player to) {
			this.from = from;
			this.to = to;
		}
	}

	private static final Map<UUID, Share> SHARES = new HashMap<>();

	/** Is this player giving energy to someone right now? */
	public static boolean sharing(final Player player) {
		return SHARES.containsKey(player.getUUID());
	}

	/** Who this player is giving to (null: nobody). */
	public static @Nullable Player to(final Player player) {
		final Share share = SHARES.get(player.getUUID());
		return share != null ? share.to : null;
	}

	/**
	 * Crouch and the suit key, empty-handed, with someone in view: start giving to them, or, giving already, stop. The
	 * world finds who you're looking at itself.
	 */
	public static void toggle(final ServerPlayer player) {
		if (com.jaymospowers.power.nanite.unbound.Unbound.on(player)) {
			return; // (The Unbound took it all)
		}
		if (sharing(player)) {
			stop(player, "pressed");
			return;
		}
		final Player target = ShareRules.target(player, player.level().players());
		if (target == null) {
			player.sendOverlayMessage(Txt.t("share.nobody", "Look at a friend with nanites in them, within %s blocks, to share energy",
				(int) ShareRules.RANGE));
			return;
		}
		start(player, target);
	}

	/** Start giving to this player (the checks first: false, with a word to the giver, when it can't). */
	public static boolean start(final ServerPlayer player, final Player target) {
		if (!NanoAttachments.get(player).absorbed()) {
			player.sendOverlayMessage(Txt.t("share.absorb_first", "It takes nanites of your own to share energy"));
			return false;
		}
		if (!ShareRules.takes(player, target)) {
			player.sendOverlayMessage(Txt.t("share.no_nanites", "%s has no nanites in them to take energy", target.getDisplayName()));
			return false;
		}
		if (!EnergyRules.fair(player)) {
			player.sendOverlayMessage(Txt.t("share.free_here", "Energy is free for you here: there's nothing to share"));
			return false;
		}
		if (!EnergyRules.fair(target)) {
			player.sendOverlayMessage(Txt.t("share.free_there", "%s's energy is free: they don't need yours", target.getDisplayName()));
			return false;
		}
		if (NanoAttachments.energy(player) <= ShareRules.KEEP + 1.0F) {
			player.sendOverlayMessage(Txt.t("share.too_low", "Too little energy to share: you keep the last %s", (int) ShareRules.KEEP));
			return false;
		}
		if (NanoAttachments.energy(target) >= EnergyRules.max(target) - 0.05F) {
			player.sendOverlayMessage(Txt.t("share.full", "%s's energy is full", target.getDisplayName()));
			return false;
		}
		SHARES.put(player.getUUID(), new Share(player, target));
		player.setAttached(NanoAttachments.SHARING, target.getId());
		player.sendOverlayMessage(Txt.t("share.started", "Sharing energy with %s (press again to stop)", target.getDisplayName()));
		if (target instanceof ServerPlayer taker && taker.connection != null) {
			taker.sendOverlayMessage(Txt.t("share.taking", "%s is sharing energy with you", player.getDisplayName()));
		}
		final ServerLevel level = player.level();
		level.playSound(null, player.getX(), player.getY() + 1.0, player.getZ(), NanoSounds.INSIDE_OUT, SoundSource.PLAYERS, 0.7F, 1.35F);
		level.playSound(null, target.getX(), target.getY() + 1.0, target.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.6F, 1.2F);
		NaniteBody.event("[nanotech] {} started sharing energy with {}", player.getName().getString(), target.getName().getString());
		return true;
	}

	/** Every tick: the energy moves, or the sharing stops. */
	public static void tick(final MinecraftServer server) {
		if (SHARES.isEmpty()) {
			return;
		}
		final Iterator<Share> each = SHARES.values().iterator();
		while (each.hasNext()) {
			final Share share = each.next();
			final String why = why(share.from, share);
			if (why == null) {
				move(share.from, share);
			} else {
				each.remove();
				ended(share.from, share, why); // (also when they left: what they gave is still told to the other)
			}
		}
	}

	/** Why this share has to stop now (null: it goes on). */
	private static @Nullable String why(final ServerPlayer giver, final Share share) {
		final Player to = share.to;
		if (giver.isRemoved() || !giver.isAlive() || giver.isSpectator() || !NanoAttachments.get(giver).absorbed() || !EnergyRules.fair(giver)) {
			return "giver";
		}
		if (to.isRemoved() || !ShareRules.takes(giver, to) || !EnergyRules.fair(to)) {
			return "taker";
		}
		if (!ShareRules.near(giver, to)) {
			return "apart";
		}
		if (ShareRules.inSight(giver, to)) {
			share.unseen = 0;
		} else if (++share.unseen > ShareRules.OUT_OF_SIGHT) {
			return "sight";
		}
		if (NanoAttachments.energy(giver) <= ShareRules.KEEP + 1.0E-3F) {
			return "low";
		}
		if (NanoAttachments.energy(to) >= EnergyRules.max(to) - 1.0E-3F) {
			return "full";
		}
		return null;
	}

	/** One tick's worth across: out of the giver's bar (no refill for them meanwhile), four fifths of it into the taker's. */
	private static void move(final ServerPlayer giver, final Share share) {
		final Player to = share.to;
		final float room = EnergyRules.max(to) - NanoAttachments.energy(to);
		final float spare = NanoAttachments.energy(giver) - ShareRules.KEEP;
		// (all that's left to fill them, or the last of what you can give, or the usual tick)
		final float out = Math.min(ShareRules.OUT, Math.min(spare, room * ShareRules.OUT / ShareRules.IN));
		if (out <= 0.0F || !NanoServer.drain(giver, out)) {
			return;
		}
		final float in = out * ShareRules.IN / ShareRules.OUT;
		NanoAttachments.setEnergy(to, Math.min(EnergyRules.max(to), NanoAttachments.energy(to) + in));
		share.given += out;
		NaniteDeeds.gave(giver, out);
		share.got += in;
		// a soft chime where it lands, each second (higher as they fill)
		if (giver.tickCount % 20 == 0) {
			final float fill = NanoAttachments.energy(to) / Math.max(1.0F, EnergyRules.max(to));
			giver.level().playSound(null, to.getX(), to.getY() + 1.0, to.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS,
				0.35F, 0.8F + 0.8F * fill);
		}
	}

	/** Stop giving (pressed again, or for a test), with a word to say why. */
	public static void stop(final ServerPlayer giver, final String why) {
		final Share share = SHARES.remove(giver.getUUID());
		if (share != null) {
			ended(giver, share, why);
		}
	}

	private static void ended(final ServerPlayer giver, final Share share, final String why) {
		giver.removeAttached(NanoAttachments.SHARING);
		final net.minecraft.network.chat.Component name = share.to.getDisplayName();
		final int given = Math.round(share.given);
		switch (why) {
			case "pressed" -> giver.sendOverlayMessage(Txt.t("share.stopped", "Stopped sharing: %s energy given to %s", given, name));
			case "full" -> giver.sendOverlayMessage(Txt.t("share.stopped_full", "%s is full: %s energy given", name, given));
			case "low" -> giver.sendOverlayMessage(Txt.t("share.stopped_low", "Stopped sharing: you keep your last %s energy", (int) ShareRules.KEEP));
			case "apart" -> giver.sendOverlayMessage(Txt.t("share.stopped_apart", "Too far apart: stopped sharing with %s", name));
			case "sight" -> giver.sendOverlayMessage(Txt.t("share.stopped_sight", "Out of sight: stopped sharing with %s", name));
			default -> giver.sendOverlayMessage(Txt.t("share.stopped_plain", "Stopped sharing energy with %s", name));
		}
		if (share.to instanceof ServerPlayer taker && taker.connection != null && share.got >= 1.0F) {
			taker.sendOverlayMessage(Txt.t("share.got", "%s shared %s energy with you", giver.getDisplayName(), Math.round(share.got)));
		}
		if (giver.isAlive() && !giver.isRemoved()) {
			giver.level().playSound(null, giver.getX(), giver.getY() + 1.0, giver.getZ(), NanoSounds.INSIDE_IN, SoundSource.PLAYERS, 0.5F, 1.2F);
		}
		NaniteBody.event("[nanotech] {} stopped sharing energy with {} ({}: {} given)", giver.getName().getString(),
			share.to.getName().getString(), why, given);
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ShareServer::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> SHARES.clear());
	}
}
