package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.fight.Dodge;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/**
 * Small lessons you do (Andy's picks, 2026-12-27: "The first time you guard, get hurt or meet a trader, two or three things
 * to try, ticked off as you do them. You can wave it away, and find it again under Notices"): the server's half, which only
 * says what a player has just done or run into. What the lessons are, how far you are and the box on the screen are the
 * client's ({@code client/hud/LessonBox}).
 *
 * <p>A step is {@code <lesson>.<step>} ({@code fight.parry}); {@code <lesson>} alone opens it. Kingdoms and Kitchen say
 * theirs through Fabric Loader's object share ({@link #SHARE}).
 */
public final class Lessons {
	/** A {@code BiConsumer<ServerPlayer, String>}: {@link #did}. */
	public static final String SHARE = "jaymos:lesson";
	/** A {@code List<BiConsumer<ServerPlayer, String>>}: told of every step anybody does (Kingdoms' teaching house counts them). */
	public static final String HEARD = "jaymos:lesson_heard";
	/**
	 * A {@code BiConsumer<LivingEntity, String>}: opens a cut on a body's part, named as {@code BodyPart} is
	 * ({@code "right_arm"}), for Kingdoms' tale people who start out hurt (the guided first hour's carter and traveller, whose
	 * cut you bind).
	 */
	public static final String CUT = "jaymos:cut";
	private static final java.util.List<BiConsumer<ServerPlayer, String>> LISTENERS = new java.util.concurrent.CopyOnWriteArrayList<>();
	/** The same step said again within this many ticks is one doing of it. */
	private static final int GAP = 10;
	private static final Map<UUID, Map<String, Integer>> LAST = new HashMap<>();

	/** Server → client: {@code step} done, or a lesson opened. */
	public record Did(String step) implements CustomPacketPayload {
		public static final Type<Did> TYPE = new Type<>(JaymosPowers.id("lesson_step"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Did> CODEC = CustomPacketPayload.codec((p, buf) -> buf.writeUtf(p.step), buf -> new Did(buf.readUtf()));

		@Override
		public Type<Did> type() {
			return TYPE;
		}
	}

	private Lessons() {
	}

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Did.TYPE, Did.CODEC);
		FabricLoader.getInstance().getObjectShare().put(SHARE, (BiConsumer<ServerPlayer, String>)Lessons::did);
		FabricLoader.getInstance().getObjectShare().put(HEARD, LISTENERS);
		FabricLoader.getInstance().getObjectShare().put(CUT, (BiConsumer<LivingEntity, String>)Lessons::cut);
		Dodge.onDodge((player, direction) -> did(player, "fight.dodge"));
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, dealt, taken, blocked) -> {
			// (somebody's come at you: that's when a guard matters)
			if (entity instanceof ServerPlayer player && source.getDirectEntity() instanceof LivingEntity foe && foe != player) {
				did(player, "fight");
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> LAST.remove(handler.player.getUUID()));
	}

	/** {@link #CUT}: a clean cut on {@code part} of {@code body}, if it has that part and bleeds. */
	private static void cut(LivingEntity body, String part) {
		try {
			com.jaymospowers.core.wounds.Bleeding.open(body, com.jaymospowers.core.wounds.BodyPart.valueOf(part.toUpperCase(java.util.Locale.ROOT)), false);
		} catch (IllegalArgumentException e) {
			JaymosPowers.LOGGER.warn("No body part {} to cut", part);
		}
	}

	/** {@code who} did {@code step}, or ran into what a lesson is about (its name alone). Nothing for a mob. */
	public static void did(LivingEntity who, String step) {
		if (!(who instanceof ServerPlayer player) || player.isSpectator()) {
			return;
		}
		Map<String, Integer> last = LAST.computeIfAbsent(player.getUUID(), id -> new HashMap<>());
		Integer at = last.get(step);
		if (at != null && player.tickCount >= at && player.tickCount - at < GAP) {
			return;
		}
		last.put(step, player.tickCount);
		for (BiConsumer<ServerPlayer, String> listener : LISTENERS) {
			listener.accept(player, step);
		}
		if (ServerPlayNetworking.canSend(player, Did.TYPE)) {
			ServerPlayNetworking.send(player, new Did(step));
		}
	}
}
