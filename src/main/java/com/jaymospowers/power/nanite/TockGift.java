package com.jaymospowers.power.nanite;

import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.item.NanoItems;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * (Andy's nanite picks A3, B1, 2026-12-09) Asking the Mad Tinkerer about Tock, his nanite AI: to a Tinkerer (first or second
 * calling) he gives a copy, a handful of its nanites, free; anyone else is turned away kindly, since it needs hands kept busy at
 * a bench. Asked from his talk menu (ZFighterAndroid.talkMenu), at his tower, his lab or on the road.
 *
 * <p>(Andy's nanite suit picks v3, f12) The first time, he offers it, and the offer is a test: take it and it's yours as ever;
 * turn it down and he thinks the better of you for it ({@link #DECLINED}: he's keeping it warm for you, he says), and a few days
 * later ({@link #RETURN_DAYS}) the gift comes back to you by itself: the swarm streams down to you out of the sky and pours in,
 * with Tock already awake and talking.
 */
public final class TockGift {
	private TockGift() {
	}

	/** Days after turning it down that the gift comes back. */
	public static final int RETURN_DAYS = 3;
	public static final long DAY = 24000L;

	/** He has offered you Tock already (the offer comes once). Kept with you. */
	static final AttachmentType<Boolean> OFFERED = AttachmentRegistry.create(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "tock_offered"),
		builder -> builder.initializer(() -> false).persistent(Codec.BOOL).copyOnDeath());
	/** When you turned the offer down (game time), until the gift comes back. Kept with you. */
	public static final AttachmentType<Long> DECLINED = AttachmentRegistry.create(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "tock_declined"),
		builder -> builder.persistent(Codec.LONG).copyOnDeath());

	/** Turned the offer down once: he thinks the better of you for good (the gift coming back doesn't end it). Kept with you. */
	public static final AttachmentType<Boolean> PASSED = AttachmentRegistry.create(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "tock_passed"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath());

	/** Whether {@code player} passed his test (turned his Tock down once). */
	public static boolean passed(final net.minecraft.world.entity.player.Player player) {
		return Boolean.TRUE.equals(player.getAttached(PASSED)) || player.hasAttached(DECLINED);
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(TockGift::tick);
	}

	/** Whether {@code player} may have a copy: a Tinkerer (anyone in creative, or with no Kingdoms in the pack), with none yet. */
	private static boolean mayHave(final ServerPlayer player) {
		return player.isCreative() || !net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jaymoskingdoms")
			|| com.jaymospowers.compat.KingdomsCompat.tinkerer(player);
	}

	private static boolean hasOne(final ServerPlayer player) {
		return NanoAttachments.get(player).absorbed() || player.getInventory().countItem(NanoItems.NANITES) > 0
			|| com.jaymospowers.power.nanite.chamber.NaniteChamber.status(player) != com.jaymospowers.power.nanite.chamber.NaniteChamber.NONE;
	}

	/** Whether asking about Tock gets {@code player} his one offer (take it, or turn it down) rather than a plain answer. */
	public static boolean offers(final ServerPlayer player) {
		return !hasOne(player) && mayHave(player) && !player.getAttachedOrElse(OFFERED, false);
	}

	/** Taken at the offer: the copy handed over, as ever (a lang key, what he says). */
	public static String take(final ServerPlayer player) {
		player.setAttached(OFFERED, true);
		return ask(player);
	}

	/** Turned down at the offer: he likes you better for it, and it comes back in a few days (a lang key, what he says). */
	public static String decline(final ServerPlayer player) {
		player.setAttached(OFFERED, true);
		player.setAttached(DECLINED, player.level().getGameTime());
		player.setAttached(PASSED, true);
		NaniteBody.event("[nanotech] {} turned down the Mad Tinkerer's Tock", player.getScoreboardName());
		return "talk.jaymospowers.tinkerer.tock.declined";
	}

	/** What he says back to {@code player} asking about Tock (a lang key), handing over a copy if they may have one. */
	public static String ask(final ServerPlayer player) {
		if (hasOne(player)) {
			return "talk.jaymospowers.tinkerer.tock.already";
		}
		if (player.hasAttached(DECLINED)) {
			// turned down once: he's keeping it for you, warmer for it, until it comes by itself
			return "talk.jaymospowers.tinkerer.tock.keeping";
		}
		if (!mayHave(player)) {
			return "talk.jaymospowers.tinkerer.tock.refused";
		}
		player.setAttached(OFFERED, true);
		final ItemStack copy = new ItemStack(NanoItems.NANITES);
		player.getInventory().placeItemBackInInventory(copy, net.minecraft.util.Prediction.SERVER_ONLY);
		return "talk.jaymospowers.tinkerer.tock.given";
	}

	/** Every five seconds: a gift turned down {@link #RETURN_DAYS} days ago comes back to its player. */
	private static void tick(final MinecraftServer server) {
		if (server.getTickCount() % 100 != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			final Long declined = player.getAttached(DECLINED);
			if (declined == null || player.level().getGameTime() - declined < RETURN_DAYS * DAY || !player.isAlive()) {
				continue;
			}
			player.removeAttached(DECLINED);
			if (!hasOne(player)) {
				arrive(player);
			}
		}
	}

	/** The gift come back: the swarm streams down out of the sky into {@code player}, and Tock wakes in them talking. */
	static void arrive(final ServerPlayer player) {
		final com.jaymospowers.power.nanite.form.NanoState state = NanoAttachments.get(player);
		com.jaymospowers.power.nanite.server.NanoServer.setForm(player,
			com.jaymospowers.power.nanite.form.NanoOpening.fresh(player, state.withAbsorbed(true)));
		com.jaymospowers.power.nanite.chamber.NaniteChamber.stream(player.level(), player, player.position().add(0.0, 18.0, 0.0), false);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), NanoSounds.ABSORB, net.minecraft.sounds.SoundSource.PLAYERS, 1.0F, 1.0F);
		com.jaymospowers.power.nanite.tock.TockMind.wake(player);
		NaniteBody.event("[nanotech] The Mad Tinkerer's Tock came back to {} by itself", player.getScoreboardName());
	}
}
