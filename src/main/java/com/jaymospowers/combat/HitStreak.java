package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.RetroSounds;
import com.jaymospowers.fight.Dodge;
import com.jaymospowers.power.chrono.ChronoFlow;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Blows landed in a fight without being hit back: what Web's takedown and its plain finish are paid for with (Chrono's own
 * are paid from Time Flow's combo). {@link #READY} buys a takedown, {@link #DOUBLE} takes two foes at once. A blow taken
 * ends the count, as does {@link #LAPSE_TICKS} without landing one; a dodge, a Web Shot or a Yank mid-fight keeps it alive.
 * Counted for everyone but only told to those with a use for it (Web's own).
 * <p>
 * Costs a map write a blow, and a look at those with a count twice a second.
 */
public final class HitStreak {
	/** Blows for a takedown, and for one on two foes. */
	public static final int READY = 8, DOUBLE = 16;
	/** The count goes no higher. */
	public static final int MAX = 32;
	/** Without a blow landed this long (ticks) it's over. */
	public static final int LAPSE_TICKS = 100;

	/** A player's count, for their own screen. */
	public static final AttachmentType<Integer> STREAK = AttachmentRegistry.create(JaymosPowers.id("hit_streak"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));

	/** When each player last landed a blow in theirs (game time). */
	private static final Map<UUID, Long> LAST = new HashMap<>();

	private HitStreak() {
	}

	public static void init() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((victim, source, base, taken, blocked) -> {
			if (taken <= 0.0F || !(source.getEntity() instanceof LivingEntity by) || by == victim) {
				return;
			}
			if (victim instanceof ServerPlayer hit) {
				end(hit);
			}
			if (by instanceof ServerPlayer player && source.getDirectEntity() == player && !victim.isSpectator()) {
				add(player);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (LAST.isEmpty() || server.getTickCount() % 10 != 0) {
				return;
			}
			for (UUID id : java.util.List.copyOf(LAST.keySet())) {
				ServerPlayer player = server.getPlayerList().getPlayer(id);
				if (player == null) {
					LAST.remove(id);
				} else if (player.level().getGameTime() - LAST.get(id) > LAPSE_TICKS) {
					end(player);
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LAST.clear());
		Dodge.onDodge((player, way) -> kept(player));
	}

	/** {@code player}'s count just now. */
	public static int count(Player player) {
		return player.getAttachedOrElse(STREAK, 0);
	}

	/** A blow landed. */
	public static void add(ServerPlayer player) {
		ServerLevel level = player.level();
		LAST.put(player.getUUID(), level.getGameTime());
		int was = count(player);
		if (was >= MAX) {
			return;
		}
		player.setAttached(STREAK, was + 1);
		if ((was + 1 == READY || was + 1 == DOUBLE) && com.jaymospowers.core.Powers.has(player, com.jaymospowers.power.web.WebPower.INSTANCE)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.hit_streak.ready", was + 1).withStyle(ChatFormatting.GOLD));
			level.playSound(null, player.getX(), player.getY(), player.getZ(), RetroSounds.STREAK_READY, SoundSource.PLAYERS, 0.4F, 1.0F);
		}
	}

	/** {@code player} dodged or used a gadget mid-fight: the count (and Time Flow's combo) holds as if a blow had landed. */
	public static void kept(ServerPlayer player) {
		if (count(player) > 0) {
			LAST.put(player.getUUID(), player.level().getGameTime());
		}
		ChronoFlow.keepCombo(player);
	}

	/** Spends {@code n} of it. */
	public static void spend(ServerPlayer player, int n) {
		int left = count(player) - n;
		if (left <= 0) {
			end(player);
		} else {
			player.setAttached(STREAK, left);
		}
	}

	/** It's over. */
	public static void end(ServerPlayer player) {
		LAST.remove(player.getUUID());
		player.removeAttached(STREAK);
	}
}
