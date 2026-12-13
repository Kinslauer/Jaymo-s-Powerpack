package com.jaymoskingdoms.client;

import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Dege (2026-12-13, on a clip of a captives' camp where half a dozen bubbles filled the screen): "the screen gets extremely
 * busy when there are multiple npcs with lines. maybe they show as ... before you interact as you wouldnt clearly make
 * out every word, this way you'd have to beg pardon or investigate what people say closer or sit and focus on hearing".
 *
 * <p>Words overheard (not said to you) show over the speaker's head as dots ({@link SpeechBubbles#MUFFLED}) unless you can
 * make them out: near enough ({@link #NEAR}), or farther while you focus on listening (sneaking and standing still,
 * {@link #STILL_NEAR}; sitting on a seat, {@link #SEATED_NEAR}), or a shout ({@link #SHOUT_NEAR}). Someone you've just
 * dealt with (a talk, a reply, a beg pardon) is followed for a while ({@link #KNOWN_MS}). Another player's words are
 * always plain. The numbers are first guesses, to be tuned in play.
 */
final class Earshot {
	/** Words are made out from this near (blocks). */
	static final double NEAR = 4.0;
	/** Sneaking and standing still for {@link #STILL_MS}, listening: this far (blocks). */
	static final double STILL_NEAR = 8.0;
	/** Sitting (on a cushion, a chair, any seat that isn't a mount), listening: this far (blocks). */
	static final double SEATED_NEAR = 12.0;
	/** A shout (words ending in "!", such as a cry for help) carries this far (blocks). */
	static final double SHOUT_NEAR = 16.0;
	/** How long you must stand still, sneaking, before you hear farther (milliseconds). */
	static final long STILL_MS = 1000L;
	/** How long someone you dealt with stays followed (milliseconds): two minutes. */
	static final long KNOWN_MS = 120_000L;
	/** A move smaller than this (blocks, squared, per tick) is standing still. */
	static final double STILL_MOVE_SQ = 0.0004;

	/** Entity id → till when (ms) their words are followed at any distance they're seen from. */
	private static final Map<Integer, Long> KNOWN = new HashMap<>();
	/** Since when (ms) you've stood still, sneaking; 0 when you aren't. */
	private static long stillSince;
	private static Vec3 lastAt = Vec3.ZERO;

	private Earshot() {
	}

	static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(Earshot::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			KNOWN.clear();
			stillSince = 0L;
		});
	}

	private static void tick(Minecraft mc) {
		LocalPlayer player = mc.player;
		if (player == null) {
			stillSince = 0L;
			return;
		}
		Vec3 at = player.position();
		boolean still = player.isShiftKeyDown() && at.distanceToSqr(lastAt) < STILL_MOVE_SQ;
		lastAt = at;
		if (!still) {
			stillSince = 0L;
		} else if (stillSince == 0L) {
			stillSince = Util.getMillis();
		}
		if (!KNOWN.isEmpty() && player.tickCount % 20 == 0) {
			long now = Util.getMillis();
			KNOWN.values().removeIf(until -> until <= now);
		}
	}

	/** You've dealt with {@code entityId} (a talk, a reply, a beg pardon): their words are followed for {@link #KNOWN_MS}. */
	static void know(int entityId) {
		KNOWN.put(entityId, Util.getMillis() + KNOWN_MS);
	}

	/** How far (blocks) you make out ordinary words now: farther while you focus on listening. */
	static double range() {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) {
			return NEAR;
		}
		Entity seat = player.getVehicle();
		if (seat != null && !(seat instanceof LivingEntity) && seat.getDeltaMovement().horizontalDistanceSqr() < STILL_MOVE_SQ) {
			return SEATED_NEAR;
		}
		return stillSince != 0L && Util.getMillis() - stillSince >= STILL_MS ? STILL_NEAR : NEAR;
	}

	/** Whether you make out {@code said} from {@code speaker} now (words said to you alone aren't asked about). */
	static boolean makesOut(Entity speaker, String said) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (player == null || speaker == player || speaker instanceof Player || DialogueCinematic.with(speaker.getId())) {
			return true;
		}
		Long known = KNOWN.get(speaker.getId());
		if (known != null && known > Util.getMillis()) {
			return true;
		}
		double reach = shout(said) ? Math.max(SHOUT_NEAR, range()) : range();
		return speaker.distanceToSqr(player) <= reach * reach;
	}

	/** Words ending in "!" (past any closing quote or dots) are called out, not said. */
	static boolean shout(String said) {
		for (int i = said.length() - 1; i >= 0; i--) {
			char c = said.charAt(i);
			if (c == '!') {
				return true;
			}
			if (c != '"' && c != '\'' && c != '”' && c != '’' && c != ')' && !Character.isWhitespace(c)) {
				return false;
			}
		}
		return false;
	}
}
