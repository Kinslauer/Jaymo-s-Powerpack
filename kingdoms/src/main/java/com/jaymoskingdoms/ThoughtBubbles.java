package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.AABB;

/**
 * Lightweight billboard thought bubbles over villagers' and workers' heads showing what they want or feel right now
 * (hungry, missing a tool or supplies, chatting, sleepy, frightened, happy). Kept completely separate from
 * {@code SpeechBubbles} so icon moods stay clean and independent of spoken lines.
 */
public final class ThoughtBubbles {
	public static final byte HUNGRY = 1;
	public static final byte MISSING_TOOL = 2;
	public static final byte CHATTING = 3;
	public static final byte SLEEPY = 4;
	public static final byte FRIGHTENED = 5;
	public static final byte HAPPY = 6;

	static final int SCAN_EVERY = 30;
	static final double RANGE = 24.0;
	static final int DEFAULT_TICKS = 70;
	static final long COOLDOWN_TICKS = 160L;

	/** One icon bubble over {@code entityId}'s head for {@code ticks}. */
	public record Bubble(int entityId, byte icon, int ticks) implements CustomPacketPayload {
		public static final Type<Bubble> TYPE = new Type<>(JaymosKingdoms.id("thought_bubble"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Bubble> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Bubble::entityId,
			ByteBufCodecs.BYTE, Bubble::icon,
			ByteBufCodecs.VAR_INT, Bubble::ticks,
			Bubble::new);

		@Override
		public Type<Bubble> type() {
			return TYPE;
		}
	}

	private static final Map<UUID, Long> LAST_SHOWN = new HashMap<>();

	private ThoughtBubbles() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Bubble.TYPE, Bubble.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(ThoughtBubbles::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LAST_SHOWN.clear());
	}

	/** Immediately broadcasts an icon bubble over {@code entity} to nearby players (respecting a brief per-entity cooldown). */
	public static void show(ServerLevel level, LivingEntity entity, byte icon, int ticks) {
		if (!entity.isAlive() || entity.isRemoved() || icon <= 0) {
			return;
		}
		long now = level.getGameTime();
		long last = LAST_SHOWN.getOrDefault(entity.getUUID(), -COOLDOWN_TICKS);
		if (now - last < 30L && icon != FRIGHTENED) {
			return;
		}
		LAST_SHOWN.put(entity.getUUID(), now);
		Bubble payload = new Bubble(entity.getId(), icon, Math.max(20, Math.min(200, ticks)));
		AABB box = entity.getBoundingBox().inflate(RANGE);
		for (ServerPlayer player : level.getEntitiesOfClass(ServerPlayer.class, box, p -> !p.isSpectator())) {
			if (ServerPlayNetworking.canSend(player, Bubble.TYPE)) {
				ServerPlayNetworking.send(player, payload);
			}
		}
	}

	public static void show(ServerLevel level, LivingEntity entity, byte icon) {
		show(level, entity, icon, DEFAULT_TICKS);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % SCAN_EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		if (level.players().isEmpty()) {
			return;
		}
		long now = level.getGameTime();
		long timeOfDay = Royals.timeOfDay(level);
		boolean lateEvening = timeOfDay >= 11800L && timeOfDay < 13800L;

		for (ServerPlayer player : level.players()) {
			if (player.isSpectator()) {
				continue;
			}
			AABB box = player.getBoundingBox().inflate(RANGE);
			List<Villager> villagers = level.getEntitiesOfClass(Villager.class, box, Villager::isAlive);
			int shown = 0;
			for (Villager v : villagers) {
				if (shown >= 3) {
					break;
				}
				if (v.isSleeping()) {
					continue;
				}
				long last = LAST_SHOWN.getOrDefault(v.getUUID(), -COOLDOWN_TICKS);
				if (now - last < COOLDOWN_TICKS) {
					continue;
				}
				byte icon = sense(level, v, lateEvening);
				if (icon > 0) {
					show(level, v, icon, DEFAULT_TICKS);
					shown++;
				}
			}
		}
	}

	private static byte sense(ServerLevel level, Villager v, boolean lateEvening) {
		if (McaCompat.panicking(v) || (v.getLastHurtByMob() != null && v.tickCount - v.getLastHurtByMobTimestamp() < 120)) {
			return FRIGHTENED;
		}
		if (v.getAttachedOrElse(TownHunger.MISSED, 0) > 0 || FoodVariety.fatigued(v)) {
			return HUNGRY;
		}
		if (!v.isBaby() && TownWork.nothingToDo(v)) {
			return MISSING_TOOL;
		}
		if (Overheard.inScene(v) || EveningRoutines.visiting(v) || TownFiresides.sitting(v)) {
			return CHATTING;
		}
		if (lateEvening && !v.isSleeping()) {
			return SLEEPY;
		}
		if (Bards.dancing(v) || FoodVariety.boosted(v) || McaCompat.mood(v) >= 6) {
			if (level.getRandom().nextInt(3) == 0) {
				return HAPPY;
			}
		}
		return 0;
	}
}
