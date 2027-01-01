package com.jaymoskingdoms.fight.blasts;

import com.jaymoskingdoms.JaymosKingdoms;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * A blast's smoke and dust, the way Incoming: Air Strikes &amp; Nukes draws it (ZentixUA, GNU GPL v3; Andy 2026-12-02 "port
 * the blast smoke"): a fireball, a cloud that rises off the heat left in the gas and spreads with the wind and the air's
 * stir until it thins out of sight, a skirt of dust the blast carries out along the ground, and on loose ground a
 * curtain of soil thrown up and falling back. The server only says where, how big (in kilograms of TNT) and on what
 * ground; every client works the rest out from Incoming's laws ({@code client.blast.BlastCloud}) and draws it with
 * Incoming's smoke frames ({@code tools/incoming_smoke_bake.py}).
 * <p>Sent for every vanilla explosion of radius {@link #SMALLEST} or more out of water ({@code mixin.fifth.ExplosionRingMixin}),
 * and for cannon and mortar shells ({@code sailing.ImpactFx}). A vanilla explosion counts {@link #KG_PER_TNT} kilograms
 * of TNT for a radius-4 blast (TNT's), and by the cube of its radius otherwise (a creeper is about 8, a charged one 68).
 */
public final class BlastSmoke {
	/** How far off (blocks) the smoke is sent: a blast's cloud rises a long way and is seen from far. */
	public static final double REACH = 192.0;
	/** Blasts smaller than this (radius) make no cloud (a wind charge, a ghast's fireball keep vanilla's puff). */
	public static final float SMALLEST = 2.0F;
	/** Kilograms of TNT a radius-4 explosion (vanilla TNT's) stands for. */
	public static final float KG_PER_TNT = 20.0F;
	/** {@link Puff#flags}: a fiery blast (bed, anchor, a fire charge's): more fire in its ball. */
	public static final int FIERY = 1;

	public static SimpleParticleType PUFF, AIR, EJECT, CRUSH, FIREBALL;

	/** Server to nearby clients: a blast of {@code kg} kilograms of TNT at x, y, z, over {@code ground} ({@link Block#getId}, 0 none). */
	public record Puff(double x, double y, double z, float kg, int ground, int flags) implements CustomPacketPayload {
		public static final Type<Puff> TYPE = new Type<>(JaymosKingdoms.id("blast_smoke"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Puff> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeDouble(p.x);
				buf.writeDouble(p.y);
				buf.writeDouble(p.z);
				buf.writeFloat(p.kg);
				buf.writeVarInt(p.ground);
				buf.writeVarInt(p.flags);
			},
			buf -> new Puff(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readVarInt(), buf.readVarInt()));

		@Override
		public Type<Puff> type() {
			return TYPE;
		}
	}

	private BlastSmoke() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Puff.TYPE, Puff.CODEC);
		// the smoke's frames (the client draws them itself; the types only carry the sprite sets)
		PUFF = Registry.register(BuiltInRegistries.PARTICLE_TYPE, JaymosKingdoms.id("blast_puff"), FabricParticleTypes.simple(true));
		AIR = Registry.register(BuiltInRegistries.PARTICLE_TYPE, JaymosKingdoms.id("blast_air"), FabricParticleTypes.simple(true));
		EJECT = Registry.register(BuiltInRegistries.PARTICLE_TYPE, JaymosKingdoms.id("blast_eject"), FabricParticleTypes.simple(true));
		CRUSH = Registry.register(BuiltInRegistries.PARTICLE_TYPE, JaymosKingdoms.id("blast_crush"), FabricParticleTypes.simple(true));
		FIREBALL = Registry.register(BuiltInRegistries.PARTICLE_TYPE, JaymosKingdoms.id("blast_fireball"), FabricParticleTypes.simple(true));
	}

	/** A vanilla explosion has gone off: its smoke, if it's big enough and not under water. */
	public static void explosion(ServerExplosion explosion) {
		float radius = explosion.radius();
		ServerLevel level = explosion.level();
		Vec3 at = explosion.center();
		if (radius < SMALLEST || com.jaymoskingdoms.sailing.Bombardment.underwater(level, BlockPos.containing(at))) {
			return;
		}
		float kg = KG_PER_TNT * (float) Math.pow(radius / 4.0, 3.0);
		boolean fiery = ((com.jaymoskingdoms.mixin.ServerExplosionFireAccessor) explosion).jaymoskingdoms$fire();
		send(level, at, kg, ground(level, at), fiery ? FIERY : 0);
	}

	/** A blast of {@code kg} kilograms of TNT at {@code at} over {@code ground} (null: in the air): sent to everyone near. */
	public static void send(ServerLevel level, Vec3 at, float kg, @org.jspecify.annotations.Nullable BlockState ground, int flags) {
		Puff puff = new Puff(at.x, at.y, at.z, kg, ground == null ? 0 : Block.getId(ground), flags);
		for (ServerPlayer player : level.players()) {
			if (player.distanceToSqr(at) <= REACH * REACH && ServerPlayNetworking.canSend(player, Puff.TYPE)) {
				ServerPlayNetworking.send(player, puff);
			}
		}
	}

	/** The ground under a blast at {@code at}: the first solid block at or up to four under it (a crater's floor), or null. */
	public static @org.jspecify.annotations.Nullable BlockState ground(ServerLevel level, Vec3 at) {
		BlockPos pos = BlockPos.containing(at.x, at.y - 0.05, at.z);
		for (int i = 0; i < 5; i++, pos = pos.below()) {
			BlockState state = level.getBlockState(pos);
			if (!state.isAir() && state.getFluidState().isEmpty() && !state.getCollisionShape(level, pos).isEmpty()) {
				return state;
			}
		}
		return null;
	}
}
