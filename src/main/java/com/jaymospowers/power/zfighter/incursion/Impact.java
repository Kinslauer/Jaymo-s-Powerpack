package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.power.zfighter.SpaceFlight;
import java.util.List;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Two worlds meeting, as it's felt (Andy: "The impact should be more extravagant"). The ground jumps and goes on shaking; then the
 * blow itself comes over the land as a wall of air ({@link #WAVE} ticks behind the light) and throws whoever stands in the open.
 * What's seen of it, the light, the ring and both worlds coming apart, is each client's own ({@code WorldsBurst}).
 */
public final class Impact {
	// ---- tuning ----
	/** The shaking: how strong at first (degrees), how many times it comes back weaker, and how long each lasts (ticks). */
	private static final float SHAKE = 5.0F;
	private static final int SHAKES = 5, SHAKE_TICKS = 40;
	/** The wall of air: how long after the light it comes (ticks), how hard it throws (blocks a tick), and how far round a player it takes others (blocks). */
	private static final int WAVE = 55;
	private static final double THROW = 1.5, THROW_UP = 0.55, ROUND = 32.0;

	/** What the lands' joining is doing, as it's watched from space: the worlds come together and burst, then fall in on each other and are one. */
	public static final int BURSTS = 0, JOINS = 1, DONE = 2;

	/**
	 * Server → client: the lands' joining is at {@code stage}. {@code kind}: what fell ({@link Incursion.Kind}), {@code third}: a world lost
	 * before, falling in with them (its destination index), or {@link Incursion#NONE}; {@code back}: it's the old land coming back, so only the one world.
	 */
	public record Meet(int stage, int kind, int third, boolean back) implements CustomPacketPayload {
		public static final Type<Meet> TYPE = new Type<>(JaymosPowers.id("worlds_meet"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Meet> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeVarInt(p.stage);
			buf.writeVarInt(p.kind);
			buf.writeVarInt(p.third - Incursion.NONE);
			buf.writeBoolean(p.back);
		}, buf -> new Meet(buf.readVarInt(), buf.readVarInt(), buf.readVarInt() + Incursion.NONE, buf.readBoolean()));

		@Override
		public Type<Meet> type() {
			return TYPE;
		}
	}

	/** A world that was struck, which way the other came from, and how long ago (ticks). */
	private record Blow(int on, Vec3 from, int since) {
	}

	/** Those still being felt. */
	private static List<Blow> blows = List.of();

	private Impact() {
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Meet.TYPE, Meet.CODEC);
	}

	static void forget() {
		blows = List.of();
	}

	/** Tells {@code player} where the joining is. */
	public static void tell(ServerPlayer player, Meet meet) {
		if (ServerPlayNetworking.canSend(player, Meet.TYPE)) {
			ServerPlayNetworking.send(player, meet);
		}
	}

	/** It's here. */
	static void struck(Incursion.State state) {
		blows = Stream.concat(blows.stream(), Stream.of(new Blow(state.target(), Incursion.sky(state), 0))).toList();
	}

	static void tick(MinecraftServer server) {
		if (!blows.isEmpty()) {
			blows.forEach(blow -> felt(server, blow));
			blows = blows.stream().map(b -> new Blow(b.on(), b.from(), b.since() + 1)).filter(b -> b.since() < SHAKES * SHAKE_TICKS).toList();
		}
	}

	private static void felt(MinecraftServer server, Blow blow) {
		int since = blow.since();
		ServerLevel level = Incursion.level(server, blow.on());
		if (since % SHAKE_TICKS == 0) {
			float strength = SHAKE * (1.0F - since / (float) (SHAKES * SHAKE_TICKS));
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				boolean there = player.level() == level && Upfall.reaches(level, player.getY());
				if (there || player.level().dimension() == SpaceFlight.DEEP_SPACE) {
					Shakes.send(player, there ? strength : strength * 0.4F, SHAKE_TICKS, null);
				}
			}
		}
		if (since == WAVE && level != null) {
			wave(level, blow.from());
		}
	}

	/** The wall of air: everyone in the open is thrown away from where the other world hung. */
	private static void wave(ServerLevel level, Vec3 from) {
		Vec3 flat = new Vec3(-from.x, 0.0, -from.z);
		Vec3 push = (flat.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : flat.normalize()).scale(THROW).add(0.0, THROW_UP, 0.0);
		java.util.Set<LivingEntity> thrown = new java.util.HashSet<>();
		for (ServerPlayer player : List.copyOf(level.players())) {
			if (!Upfall.reaches(level, player.getY())) {
				continue;
			}
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.AMBIENT, 4.0F, 0.4F);
			level.sendParticles(player, ParticleTypes.GUST_EMITTER_LARGE, true, false, player.getX() + from.x * 10.0, player.getY() + 1.0, player.getZ() + from.z * 10.0, 3, 6.0, 1.0, 6.0, 0.0);
			level.sendParticles(player, ParticleTypes.CAMPFIRE_COSY_SMOKE, true, false, player.getX(), player.getY() + 0.5, player.getZ(), 60, 14.0, 0.6, 14.0, 0.12);
			thrown.addAll(level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(ROUND), LivingEntity::isAlive));
		}
		for (LivingEntity body : thrown) {
			if (body.isSpectator() || body.isPassenger() || body instanceof ServerPlayer p && p.isCreative() || !level.canSeeSky(body.blockPosition()) || Upfall.held(level, body.position())) {
				continue;
			}
			body.addDeltaMovement(push);
			body.syncVelocity = true;
		}
	}
}
