package com.jaymoskingdoms.fight.tactics;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.PowersCompat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import org.jspecify.annotations.Nullable;

/**
 * Who each player is fighting, for the thought bubbles (Andy, 2026-12-18: "the negative hearts shouldn't appear ... if you
 * get into combat with that target, as it is more to obscure the screen and any information you may get"). His picks h2,
 * h3: no bubble at all (hearts, or what's on their mind) over anyone you're fighting: one that's after you, one you've hit
 * or that has hit you in the last {@link #HOLD} ticks, or the one you're locked on to; and none for {@link #HOLD} ticks after.
 * Each player's client is sent the ids of theirs ({@link Foes}) when the list changes; {@code ThoughtBubblesClient} draws
 * nothing over them, and {@link ThoughtBubbles} sends nothing for them.
 */
public final class FightFoes {
	/** Server to client: the ids of the entities this player is fighting, all of them (empty: none). */
	public record Foes(List<Integer> ids) implements CustomPacketPayload {
		public static final Type<Foes> TYPE = new Type<>(JaymosKingdoms.id("fight_foes"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Foes> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), Foes::ids, Foes::new);

		@Override
		public Type<Foes> type() {
			return TYPE;
		}
	}

	/** How often the list is looked over (ticks); how long a blow, or the end of a fight, keeps someone on it (ticks: 10 s). */
	static final int EVERY = 10, HOLD = 200;
	/** One that's after you counts this near (blocks), as far as the lock-on reaches. */
	static final double NEAR = 32.0;

	/** Player → foe's entity id → until this game time. */
	private static final Map<UUID, Map<Integer, Long>> FOES = new HashMap<>();
	/** Player → the ids last sent. */
	private static final Map<UUID, List<Integer>> SENT = new HashMap<>();

	private FightFoes() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Foes.TYPE, Foes.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(FightFoes::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			FOES.remove(handler.player.getUUID());
			SENT.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			FOES.clear();
			SENT.clear();
		});
	}

	/** {@code player} is fighting {@code who}, or was within the last {@link #HOLD} ticks. */
	public static boolean fighting(ServerPlayer player, LivingEntity who) {
		Map<Integer, Long> mine = FOES.get(player.getUUID());
		Long until = mine == null ? null : mine.get(who.getId());
		return until != null && until >= player.level().getGameTime() || now(player, who);
	}

	/** {@code who} is in a fight with {@code player} at this moment. */
	private static boolean now(ServerPlayer player, LivingEntity who) {
		if (who instanceof Mob mob && targetOf(mob) == player) {
			return true;
		}
		if (player.getLastHurtMob() == who && player.tickCount - player.getLastHurtMobTimestamp() <= HOLD) {
			return true;
		}
		if (player.getLastHurtByMob() == who && player.tickCount - player.getLastHurtByMobTimestamp() <= HOLD) {
			return true;
		}
		return PowersCompat.lockTarget(player) == who;
	}

	/** Who {@code mob} is after: its target, or its brain's attack target (MCA's people and other brain-led mobs). */
	private static @Nullable LivingEntity targetOf(Mob mob) {
		LivingEntity target = mob.getTarget();
		if (target != null) {
			return target;
		}
		return mob.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET)
			? mob.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) : null;
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!(player.level() instanceof ServerLevel level) || !ServerPlayNetworking.canSend(player, Foes.TYPE)) {
				continue;
			}
			long now = level.getGameTime();
			Map<Integer, Long> mine = FOES.computeIfAbsent(player.getUUID(), k -> new HashMap<>());
			for (Mob mob : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(NEAR), m -> m.isAlive() && targetOf(m) == player)) {
				mine.put(mob.getId(), now + HOLD);
			}
			mark(mine, player.getLastHurtMob(), player.tickCount - player.getLastHurtMobTimestamp(), now);
			mark(mine, player.getLastHurtByMob(), player.tickCount - player.getLastHurtByMobTimestamp(), now);
			LivingEntity locked = PowersCompat.lockTarget(player);
			if (locked != null) {
				mine.put(locked.getId(), now + HOLD);
			}
			mine.values().removeIf(until -> until < now);
			List<Integer> ids = new ArrayList<>(mine.keySet());
			ids.sort(null);
			if (!ids.equals(SENT.get(player.getUUID()))) {
				SENT.put(player.getUUID(), ids);
				ServerPlayNetworking.send(player, new Foes(ids));
			}
		}
	}

	/** A blow {@code ago} ticks back between the player and {@code who}: they're a foe until {@link #HOLD} ticks after it. */
	private static void mark(Map<Integer, Long> mine, @Nullable LivingEntity who, int ago, long now) {
		if (who != null && who.isAlive() && ago <= HOLD) {
			mine.merge(who.getId(), now + HOLD - ago, Math::max);
		}
	}
}
