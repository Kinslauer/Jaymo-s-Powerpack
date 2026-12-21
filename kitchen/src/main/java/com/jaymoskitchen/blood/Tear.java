package com.jaymoskitchen.blood;

import com.jaymoskitchen.JaymosKitchen;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/**
 * Server to client: the moment a part comes off a body ({@link #TORN}), and each heartbeat of a fresh stump after
 * ({@link #BEAT}). Andy's picks from Limb by Limb (2026-12-21): "A stump spurts with each heartbeat, then drips", "Bits of
 * flesh burst out at the tear and lie about", "The body jolts away from the wound, with a cry and a crack", and "Blood runs
 * down the side under a torn arm". The server only says when; what is seen and heard is the client's
 * ({@code client.gore.blood}), with each player's blood settings. Our own code; the client side is ported.
 *
 * <p>Jaymo's Powers calls {@link #torn} and {@link #beat} by name (it builds against an older Kitchen) and keeps the beat's
 * clock itself, from its own bleeding (a heavy bleed beats till it's stemmed, a closed stump stops). Without Powers (Vanilla+)
 * {@link #torn} with {@link #BEATS} starts this class's own clock: a stump beats, weaker each time, for {@link #SPURT_TICKS}.
 *
 * <p>Cost: one small packet to the players tracking the body at the tear, and one a heartbeat ({@link #HEARTBEAT_TICKS})
 * while a stump spurts, a few in all; nothing per tick for bodies that aren't spurting.
 */
public record Tear(int entity, int kind, int parts, int flags, int color, float strength, double x, double y, double z, float yaw,
	float height, float width) implements CustomPacketPayload {
	public static final Type<Tear> TYPE = new Type<>(JaymosKitchen.id("tear"));
	public static final StreamCodec<RegistryFriendlyByteBuf, Tear> CODEC = CustomPacketPayload.codec(
		(p, buf) -> {
			buf.writeVarInt(p.entity);
			buf.writeByte(p.kind);
			buf.writeByte(p.parts);
			buf.writeByte(p.flags);
			buf.writeInt(p.color);
			buf.writeFloat(p.strength);
			buf.writeDouble(p.x);
			buf.writeDouble(p.y);
			buf.writeDouble(p.z);
			buf.writeFloat(p.yaw);
			buf.writeFloat(p.height);
			buf.writeFloat(p.width);
		},
		buf -> new Tear(buf.readVarInt(), buf.readByte(), buf.readByte(), buf.readByte(), buf.readInt(), buf.readFloat(), buf.readDouble(),
			buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(), buf.readFloat()));

	/** What happened: the parts came off now, or a stump's heartbeat ({@code strength} 0 to 1). */
	public static final int TORN = 0, BEAT = 1;
	/** The parts ({@code parts}), as Kitchen's and Powers' {@code Dismember} number them. */
	public static final int HEAD = 1, RIGHT_ARM = 2, LEFT_ARM = 4, RIGHT_LEG = 8, LEFT_LEG = 16, ALL = 31;
	/**
	 * {@code flags}: the body bleeds (blood, bits of flesh, the red flash, the run); it is bone (a skeleton's, chips and a
	 * bone's crack); it's alive to cry out; the server already played the tearing sound; the stump will beat
	 * ({@link #torn} starts the clock here, Vanilla+ only).
	 */
	public static final int FLESH = 1, BONE = 2, CRY = 4, SOUNDED = 8, BEATS = 16;
	/** How far off (blocks) a player is still sent it. */
	public static final double RANGE = 64.0;
	/** Vanilla+'s own clock: a heartbeat this often (ticks), weaker each time, for this long after the tear, never below this. */
	public static final int HEARTBEAT_TICKS = 14, SPURT_TICKS = 84;
	public static final float LEAST_BEAT = 0.25F;

	/** Vanilla+ bodies with a fresh stump: when it was torn (game time) and which parts beat. */
	private static final Map<LivingEntity, long[]> BEATING = new WeakHashMap<>();
	private static boolean started;

	@Override
	public Type<Tear> type() {
		return TYPE;
	}

	/** Vanilla+: the stumps' own clock (Powers keeps its own). */
	public static void init() {
		if (started) {
			return;
		}
		started = true;
		ServerTickEvents.END_SERVER_TICK.register(Tear::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> BEATING.clear());
	}

	/**
	 * {@code parts} came off {@code body} just now: told to everyone who sees it, with its blood's {@code color} (RGB) and
	 * {@code flags}. With {@link #BEATS} (and {@link #init} run) its stumps beat on this class's clock.
	 */
	public static void torn(LivingEntity body, int parts, int color, int flags) {
		if (!(body.level() instanceof ServerLevel level) || (parts & ALL) == 0) {
			return;
		}
		send(level, body, new Tear(body.getId(), TORN, parts & ALL, flags, color, 1.0F, body.getX(), body.getY(), body.getZ(), body.yBodyRot,
			body.getBbHeight(), body.getBbWidth()));
		if (started && (flags & BEATS) != 0 && (flags & FLESH) != 0 && (parts & ~HEAD) != 0) {
			long[] beat = BEATING.computeIfAbsent(body, b -> new long[3]);
			beat[0] = level.getGameTime();
			beat[1] |= parts & ~HEAD;
			beat[2] = color;
		}
	}

	/** One heartbeat of {@code body}'s stumps {@code parts}: blood spurts out of them, {@code strength} (0 to 1) hard. */
	public static void beat(LivingEntity body, int parts, int color, float strength) {
		if (!(body.level() instanceof ServerLevel level) || (parts & ALL) == 0) {
			return;
		}
		send(level, body, new Tear(body.getId(), BEAT, parts & ALL, FLESH, color, Math.max(0.0F, Math.min(1.0F, strength)), body.getX(), body.getY(),
			body.getZ(), body.yBodyRot, body.getBbHeight(), body.getBbWidth()));
	}

	private static void send(ServerLevel level, LivingEntity body, Tear tear) {
		for (ServerPlayer player : PlayerLookup.tracking(body)) {
			if (player.distanceToSqr(body) <= RANGE * RANGE) {
				ServerPlayNetworking.send(player, tear);
			}
		}
		if (body instanceof ServerPlayer self) {
			// (a player isn't among those tracking themselves)
			ServerPlayNetworking.send(self, tear);
		}
	}

	/** Vanilla+: each live body with a fresh stump beats, weaker each time, until {@link #SPURT_TICKS} have gone. */
	private static void tick(MinecraftServer server) {
		if (BEATING.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<LivingEntity, long[]>> it = BEATING.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<LivingEntity, long[]> e = it.next();
			LivingEntity body = e.getKey();
			long[] beat = e.getValue();
			if (body.isRemoved() || !body.isAlive() || !(body.level() instanceof ServerLevel level)) {
				it.remove();
				continue;
			}
			long age = level.getGameTime() - beat[0];
			if (age > SPURT_TICKS) {
				it.remove();
				continue;
			}
			if (age > 0 && age % HEARTBEAT_TICKS == 0) {
				beat(body, (int) beat[1], (int) beat[2], Math.max(LEAST_BEAT, 1.0F - (float) age / SPURT_TICKS));
			}
		}
	}
}
