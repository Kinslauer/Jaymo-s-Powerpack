package com.jaymoskingdoms.fight.stealth;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.night.undead.Awareness;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;

/**
 * Andy's stealth picks u1 and u4 (2026-12-17, from the Assassin's Creed AI video: "see detection building in time, know who is
 * noticing you, and always know why you were seen").
 * <ul>
 * <li><b>Who</b> ({@link Seen}, u1): beside the eye, a small tick for each one noticing you, up to {@link #MOST}, the
 * keenest first, pointing their way; the client ({@code SensesClient}) fills each from white to amber with how far they've
 * got, red once one has spotted you, a dim amber while one searches. Nothing over their heads.</li>
 * <li><b>Why</b> ({@link Spotted}, u4, Andy picked both): the moment one spots you, the part of the meter that gave you away
 * flashes for two seconds: the light on you ({@link #LIGHT}), the noise you made ({@link #NOISE}), or one of two marks of
 * its own, being above it ({@link #ABOVE}: it looked up) or a face it knows ({@link #KNOWN}, with the looks remembered, pick
 * m4). The first time each of them gives you away a tip card says so ({@link #TIPS}, top right like the other hints).
 * Not when it saw you because you struck it.</li>
 * <li><b>Who could</b> (Andy's crouch overlay picks c3, t2, 2026-12-22, KenshiCraft's ring as the idea): crouched (the
 * low crouch, a sneak or prone), anyone sensing within {@link Senses#GAUGE_RANGE} who has you in their view cone with a
 * clear line to you comes too, as {@link Senses#WATCHING} with no fill, though they haven't noticed you yet: the client's
 * ring of arcs shows them dim, and the eye counts them ("2 could spot you").</li>
 * </ul>
 */
public final class Noticers {
	/** The most noticers shown (Andy's pick c3: up to 8 arcs on the crouch ring). */
	public static final int MOST = 8;
	/** What gave you away. */
	public static final int LIGHT = 0, NOISE = 1, ABOVE = 2, KNOWN = 3;
	static final String[] CAUSES = {"light", "noise", "above", "known"};
	/** Struck within this many ticks, it saw you because you hit it: nothing flashes. */
	static final int STRUCK_TICKS = 40;
	/** At or above this light on you (0 to 15) a sighting counts as the light's. */
	static final int LIT = 8;

	/** On a player: the reasons for being spotted they've had a tip card for. Saved, kept through death. */
	static final AttachmentType<List<String>> TIPS = AttachmentRegistry.create(JaymosKingdoms.id("spotted_tips"),
		builder -> builder.persistent(Codec.STRING.listOf()).copyOnDeath());

	/** Server → player: the ones noticing them now ({@code ids}, {@code states} as the gauge's, {@code fills} in {@link Senses#FILL_STEPS}). */
	public record Seen(int[] ids, byte[] states, byte[] fills) implements CustomPacketPayload {
		public static final Type<Seen> TYPE = new Type<>(JaymosKingdoms.id("noticers"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Seen> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeByte(p.ids.length);
				for (int i = 0; i < p.ids.length; i++) {
					buf.writeVarInt(p.ids[i]);
					buf.writeByte(p.states[i] << 4 | p.fills[i]);
				}
			},
			buf -> {
				int n = Math.min(MOST, buf.readByte() & 0xFF);
				int[] ids = new int[n];
				byte[] states = new byte[n], fills = new byte[n];
				for (int i = 0; i < n; i++) {
					ids[i] = buf.readVarInt();
					int b = buf.readByte() & 0xFF;
					states[i] = (byte) (b >> 4);
					fills[i] = (byte) (b & 15);
				}
				return new Seen(ids, states, fills);
			});

		@Override
		public Type<Seen> type() {
			return TYPE;
		}
	}

	/** Server → player: they were just spotted, and why ({@link #LIGHT} to {@link #KNOWN}). */
	public record Spotted(int cause) implements CustomPacketPayload {
		public static final Type<Spotted> TYPE = new Type<>(JaymosKingdoms.id("spotted_cause"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Spotted> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeByte(p.cause), buf -> new Spotted(buf.readByte()));

		@Override
		public Type<Spotted> type() {
			return TYPE;
		}
	}

	/** One noticing a player this gauge update. */
	record Notice(Mob mob, int state, int fill) {
	}

	/** Player → what was last sent them. */
	private static final Map<UUID, String> SENT = new HashMap<>();

	private Noticers() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Seen.TYPE, Seen.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Spotted.TYPE, Spotted.CODEC);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> SENT.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> SENT.clear());
	}

	/** From the gauge's update: sends {@code player} the keenest of {@code notices}, if that changed. */
	static void send(ServerPlayer player, List<Notice> notices) {
		List<Notice> top = new ArrayList<>(notices);
		// spotted first, then the fullest, then those searching, then those who only could spot them; the nearest first in each
		top.sort(Comparator.comparingInt((Notice n) -> n.state() == Senses.SPOTTED ? 0 : n.state() == Senses.NOTICING ? 1 : n.state() == Senses.SEARCHING ? 2 : 3)
			.thenComparingInt(n -> -n.fill()).thenComparingDouble(n -> n.mob().distanceToSqr(player)));
		int n = Math.min(MOST, top.size());
		int[] ids = new int[n];
		byte[] states = new byte[n], fills = new byte[n];
		StringBuilder key = new StringBuilder();
		for (int i = 0; i < n; i++) {
			Notice x = top.get(i);
			ids[i] = x.mob().getId();
			states[i] = (byte) x.state();
			fills[i] = (byte) Math.max(0, Math.min(Senses.FILL_STEPS, x.fill()));
			key.append(ids[i]).append(':').append(states[i]).append(':').append(fills[i]).append(',');
		}
		String k = key.toString();
		if (!k.equals(SENT.put(player.getUUID(), k)) && ServerPlayNetworking.canSend(player, Seen.TYPE)) {
			ServerPlayNetworking.send(player, new Seen(ids, states, fills));
		}
	}

	/** {@code spotter} has just spotted {@code player}: why, flashed on their meter, and a tip the first time for that reason. */
	static void spotted(ServerPlayer player, Mob spotter) {
		if (spotter.getLastHurtByMob() == player && spotter.tickCount - spotter.getLastHurtByMobTimestamp() < STRUCK_TICKS) {
			return;
		}
		int cause = cause(player, spotter);
		if (ServerPlayNetworking.canSend(player, Spotted.TYPE)) {
			ServerPlayNetworking.send(player, new Spotted(cause));
		}
		List<String> shown = player.getAttachedOrElse(TIPS, List.of());
		String key = CAUSES[cause];
		if (!shown.contains(key)) {
			List<String> more = new ArrayList<>(shown);
			more.add(key);
			player.setAttached(TIPS, List.copyOf(more));
			// (an action-bar line listed in Jaymo's Powers' hint_keys.txt comes up as a tip card, top right)
			player.sendOverlayMessage(Component.translatable("stealth_tip.jaymoskingdoms." + key));
		}
	}

	/**
	 * Why {@code spotter} saw {@code player}: well above it, it looked up; out of its view cone, or their noise carried to it,
	 * it heard them; else the light on them. A look it knows comes first ({@link Looks}).
	 */
	static int cause(ServerPlayer player, Mob spotter) {
		// (Andy's stealth pick m4) it knew your look
		if (Looks.knows(spotter, player)) {
			return KNOWN;
		}
		if (player.getEyeY() - spotter.getEyeY() > Senses.ABOVE_FROM) {
			return ABOVE;
		}
		double d = spotter.distanceTo(player);
		if (!Senses.inCone(spotter, player) && !Senses.close(spotter, player) || Hearing.noiseOf(player) >= d) {
			return NOISE;
		}
		int light = Math.max(player.level().getMaxLocalRawBrightness(BlockPos.containing(player.getEyePosition())), Awareness.heldLight(player));
		if (light >= LIT || !(Hearing.noiseOf(player) > 0.0)) {
			return LIGHT;
		}
		return NOISE;
	}
}
