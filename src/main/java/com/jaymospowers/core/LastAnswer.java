package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * How the god-tier ultimates first come to someone (Andy's picks, 2026-12-27: "it should be prompted for the first time during an
 * incursion, when the user gets to low health during a fight. then after their first time using it, no more cutscene, and they
 * can use it at will"). One who has earned such an ultimate can't bring it out yet. While another world is falling on ours
 * ({@link Incursion#falling}) and a fight has them down to {@link #LOW} of their health, it offers itself: a bell, and the keys
 * over the hotbar for {@link #OFFERED} ticks. Loosing it then plays its film, and from then on it is theirs at will, with no film.
 *
 * <p>Each ultimate calls {@link #watch} for its holder, and asks {@link #open} before it charges and {@link #first} as it goes off.
 * Cost: a holder who hasn't had theirs yet is looked at twice a second; nobody else is.
 */
public final class LastAnswer {
	/** The share of their health they are down to, how lately they were in a blow, and how long it stays offered (ticks). */
	static final float LOW = 0.3F;
	static final int IN_FIGHT = 100, OFFERED = 20 * 20;
	private static final int LOOK_EVERY = 10, SAY_EVERY = 40;

	/** The ultimates (by id) that have come to them. Kept through death. */
	public static final AttachmentType<List<String>> ANSWERED = AttachmentRegistry.create(JaymosPowers.id("last_answers"),
		builder -> builder.persistent(Codec.STRING.listOf()).copyOnDeath());

	/** Whom one is offered to just now, which, and until when (game time). */
	private record Offer(String ultimate, long until) {
	}

	private static final Map<UUID, Offer> OFFERS = new HashMap<>();

	private LastAnswer() {
	}

	public static void init() {
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> OFFERS.clear());
	}

	/** Whether {@code ultimate} has come to {@code player} before: theirs at will. */
	public static boolean answered(ServerPlayer player, String ultimate) {
		return player.getAttachedOrElse(ANSWERED, List.of()).contains(ultimate);
	}

	/** Whether {@code player} may bring {@code ultimate} out now: it is theirs, it is offered, or they are in creative. */
	public static boolean open(ServerPlayer player, String ultimate) {
		return player.isCreative() || answered(player, ultimate) || offered(player, ultimate);
	}

	private static boolean offered(ServerPlayer player, String ultimate) {
		Offer offer = OFFERS.get(player.getUUID());
		return offer != null && offer.ultimate().equals(ultimate) && player.level().getGameTime() < offer.until();
	}

	/** {@code ultimate} goes off: theirs from now on. True the first time, when it has its film. */
	public static boolean first(ServerPlayer player, String ultimate) {
		OFFERS.remove(player.getUUID());
		if (answered(player, ultimate)) {
			return false;
		}
		List<String> now = new ArrayList<>(player.getAttachedOrElse(ANSWERED, List.of()));
		now.add(ultimate);
		player.setAttached(ANSWERED, List.copyOf(now));
		return true;
	}

	/** Every tick for one who has earned {@code ultimate}: offers it when the moment comes. {@code name}: what the offer calls it. */
	public static void watch(ServerPlayer player, String ultimate, Component name) {
		watch(player, ultimate, name, false);
	}

	/** The same; {@code spell}: it is cast like any other spell of theirs, not brought out on Sneak + C. */
	public static void watch(ServerPlayer player, String ultimate, Component name, boolean spell) {
		if (player.tickCount % LOOK_EVERY != 0 || answered(player, ultimate)) {
			return;
		}
		long now = player.level().getGameTime();
		if (offered(player, ultimate)) {
			if ((OFFERS.get(player.getUUID()).until() - now) % SAY_EVERY < LOOK_EVERY) {
				say(player, name, spell);
			}
			return;
		}
		OFFERS.remove(player.getUUID());
		if (moment(player) && Incursion.falling(player.level().getServer())) {
			offer(player, ultimate, name, spell);
		}
	}

	/** Down to little health, on their feet, in a fight. */
	static boolean moment(ServerPlayer player) {
		return player.isAlive() && !player.isSpectator() && player.getHealth() <= player.getMaxHealth() * LOW && !Downed.isDowned(player)
			&& UltimateFilm.inCombat(player, IN_FIGHT);
	}

	/** It offers itself (public for the ultimates' own tests). */
	public static void offer(ServerPlayer player, String ultimate, Component name) {
		offer(player, ultimate, name, false);
	}

	private static void offer(ServerPlayer player, String ultimate, Component name, boolean spell) {
		ServerLevel level = player.level();
		OFFERS.put(player.getUUID(), new Offer(ultimate, level.getGameTime() + OFFERED));
		say(player, name, spell);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 1.5F, 0.6F);
	}

	private static void say(ServerPlayer player, Component name, boolean spell) {
		if (spell) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.last_answer.spell", name).withStyle(ChatFormatting.GOLD));
			return;
		}
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.last_answer", name, Component.keybind("key.sneak"),
			Component.keybind("key.jaymospowers.ultimate")).withStyle(ChatFormatting.GOLD));
	}
}
