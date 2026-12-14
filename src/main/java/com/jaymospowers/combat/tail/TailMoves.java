package com.jaymospowers.combat.tail;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * (Andy's tail fighting picks, 2026-12-14: "tailed fighters can teach the moves") Which tail moves a player knows. The
 * low sweep, the lash and the three that are always on ({@link TailMove#innate}) come with the tail; the rest are learnt by
 * watching another tailed fighter (a player or anyone tailed in the world) land them: {@link #SEEN_TO_LEARN} times within
 * {@link #SEE_RANGE} blocks, in sight, while you have a tail yourself. Kept for life and past it. Anyone who isn't a
 * player knows every move their tail can throw.
 */
public final class TailMoves {
	/** How many landings of a move a tailed fighter has to watch to learn it, and from how far (blocks). */
	public static final int SEEN_TO_LEARN = 5;
	public static final double SEE_RANGE = 16.0;

	/** The tail moves a player has learnt, as bits by {@link TailMove} ordinal (the innate ones needn't be). The owner sees it. */
	public static final AttachmentType<Integer> KNOWN = AttachmentRegistry.create(JaymosPowers.id("tail_moves"),
		builder -> builder.persistent(Codec.INT).copyOnDeath().syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));
	/** How many landings of each move a player has watched toward learning it, by ordinal. Saved. */
	public static final AttachmentType<List<Integer>> SEEN = AttachmentRegistry.create(JaymosPowers.id("tail_moves_seen"),
		builder -> builder.persistent(Codec.INT.listOf()).copyOnDeath());

	private TailMoves() {
	}

	/** Whether {@code entity} knows {@code move}: an innate one or a learnt one for a player; anything for anyone else. Both sides. */
	public static boolean knows(LivingEntity entity, TailMove move) {
		if (!(entity instanceof Player player)) {
			return true;
		}
		return move.innate() || (player.getAttachedOrElse(KNOWN, 0) >> move.ordinal() & 1) != 0;
	}

	/** The tail blows {@code player} can put in a string just now: known, and their tail can throw it. Both sides. */
	public static List<TailMove> pickable(Player player) {
		int bits = TailFighters.tail(player);
		List<TailMove> out = new ArrayList<>();
		if (bits == 0) {
			return out;
		}
		for (TailMove move : TailMove.values()) {
			if (move.blow() && knows(player, move) && TailFighters.can(bits, move)) {
				out.add(move);
			}
		}
		return out;
	}

	/** {@code by} landed {@code move}: every tailed player watching nearby who hasn't learnt it is a landing closer. */
	public static void landed(LivingEntity by, TailMove move) {
		if (move.innate() || !(by.level() instanceof ServerLevel level)) {
			return;
		}
		for (ServerPlayer watcher : level.players()) {
			if (watcher == by || watcher.isSpectator() || knows(watcher, move) || watcher.distanceToSqr(by) > SEE_RANGE * SEE_RANGE
				|| !watcher.hasLineOfSight(by) || !TailFighters.has(watcher)) {
				continue;
			}
			watched(watcher, move);
		}
	}

	private static void watched(ServerPlayer watcher, TailMove move) {
		List<Integer> seen = new ArrayList<>(watcher.getAttachedOrElse(SEEN, List.of()));
		while (seen.size() < TailMove.values().length) {
			seen.add(0);
		}
		int now = seen.get(move.ordinal()) + 1;
		Component name = Component.translatable("tail.jaymospowers.move." + move.key());
		if (now < SEEN_TO_LEARN) {
			seen.set(move.ordinal(), now);
			watcher.setAttached(SEEN, List.copyOf(seen));
			if (now == 1) {
				watcher.sendOverlayMessage(Component.translatable("message.jaymospowers.tail.watching", name).withStyle(ChatFormatting.GRAY));
			}
			return;
		}
		seen.set(move.ordinal(), 0);
		watcher.setAttached(SEEN, List.copyOf(seen));
		watcher.setAttached(KNOWN, watcher.getAttachedOrElse(KNOWN, 0) | 1 << move.ordinal());
		watcher.sendOverlayMessage(Component.translatable("message.jaymospowers.tail.learnt", name).withStyle(ChatFormatting.GOLD));
		watcher.level().playSound(null, watcher.getX(), watcher.getY(), watcher.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.5F, 1.4F);
	}
}
