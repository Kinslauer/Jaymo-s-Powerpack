package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.fx.MagicFx;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A hole rung in the {@link BlackShell} (Andy's pick, 2026-12-30): by day, ring the bell of a town that a court wizard's ward is over
 * (Kingdoms' {@code CreeperWard}), and the ward and the noise together tear it open over that town till night. In that daylight crops
 * grow, the undead burn, and his drakes won't come ({@link ReefDrake}). There's nothing to say so: it's seen for miles.
 */
public final class ShellHoles {
	// ---- tuning ----
	/** How far round the bell (blocks), and how far past that the light fades out. */
	static final int REACH = 56;
	private static final double EDGE = 22.0;
	/** It opens in this long and closes in this long (ticks), and it's closed by this time of day. */
	private static final int OPENS = 60, SHUTS = 200;
	static final int NIGHT = 12_800;
	/** How often the light is thrown down again, and what's in it burns (ticks). */
	private static final int SHINES = 80, BURNS = 20;
	private static final int GOLD = 0xFFF0C8;

	/** One of them: the middle, how far it reaches, and when it opened and closes (the game's time). */
	public record Hole(int x, int z, int reach, long from, long until) {
		static final StreamCodec<ByteBuf, Hole> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Hole::x, ByteBufCodecs.VAR_INT, Hole::z, ByteBufCodecs.VAR_INT, Hole::reach,
			ByteBufCodecs.VAR_LONG, Hole::from, ByteBufCodecs.VAR_LONG, Hole::until, Hole::new);

		/** How open the sky is at {@code px}, {@code pz} (0 to 1). */
		float open(double px, double pz, double now) {
			double out = Math.sqrt((px - this.x) * (px - this.x) + (pz - this.z) * (pz - this.z)) - this.reach;
			double wide = Mth.clamp(1.0 - out / EDGE, 0.0, 1.0), time = Mth.clamp(Math.min((now - this.from) / OPENS, (this.until - now) / SHUTS), 0.0, 1.0);
			return (float) (wide * wide * (3.0 - 2.0 * wide) * time);
		}
	}

	/** Server to player: where they are now. */
	public record Sync(List<Hole> holes) implements CustomPacketPayload {
		public static final Type<Sync> TYPE = new Type<>(JaymosPowers.id("black_shell_holes"));
		public static final StreamCodec<ByteBuf, Sync> CODEC = StreamCodec.composite(Hole.CODEC.apply(ByteBufCodecs.list()), Sync::holes, Sync::new);

		@Override
		public Type<Sync> type() {
			return TYPE;
		}
	}

	private static List<Hole> holes = List.of();
	/** The client's. */
	private static volatile List<Hole> seen = List.of();

	private ShellHoles() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Sync.TYPE, Sync.CODEC);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> ServerPlayNetworking.send(handler.player, new Sync(holes)));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> holes = List.of());
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level instanceof ServerLevel home && player instanceof ServerPlayer && !player.isSpectator() && level.getBlockState(hit.getBlockPos()).getBlock() instanceof BellBlock) {
				rung(home, hit.getBlockPos());
			}
			return InteractionResult.PASS;
		});
	}

	/** Somebody has rung the bell at {@code bell}: with a ward over it, by day under the shell, the sky opens. */
	static boolean rung(ServerLevel home, BlockPos bell) {
		return warded(home, bell) && opens(home, bell);
	}

	private static boolean warded(ServerLevel home, BlockPos bell) {
		return KingdomsCompat.call("CreeperWard", "isWarded", new Class<?>[] {MinecraftServer.class, BlockPos.class}, false, home.getServer(), bell) instanceof Boolean yes && yes;
	}

	/** Tears it open over {@code bell} till night. False if there's no shell to tear, it's night, or it's open there already. */
	static boolean opens(ServerLevel home, BlockPos bell) {
		int hour = (int) Math.floorMod(home.getOverworldClockTime(), 24_000L);
		if (home.dimension() != Level.OVERWORLD || !BlackShell.here(home.getServer()) || hour >= NIGHT - 200 || over(home, Vec3.atCenterOf(bell))) {
			return false;
		}
		long now = home.getGameTime();
		List<Hole> more = new java.util.ArrayList<>(holes);
		more.add(new Hole(bell.getX(), bell.getZ(), REACH, now, now + NIGHT - hour));
		send(home.getServer(), more);
		Vec3 at = Vec3.atCenterOf(bell);
		MagicFx.ring(home, at.add(0.0, 1.0, 0.0), null, REACH, GOLD, 50);
		MagicFx.ring(home, at.add(0.0, 60.0, 0.0), null, REACH, GOLD, 60);
		shine(home, bell.getX(), bell.getZ());
		home.playSound(null, at.x, at.y, at.z, SoundEvents.BELL_RESONATE, SoundSource.BLOCKS, 5.0F, 0.6F);
		home.playSound(null, at.x, at.y + 30.0, at.z, SoundEvents.END_PORTAL_SPAWN, SoundSource.AMBIENT, 2.0F, 1.6F);
		com.jaymospowers.core.Shakes.around(home, at, 60.0, 0.7F);
		return true;
	}

	private static void send(MinecraftServer server, List<Hole> now) {
		holes = List.copyOf(now);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ServerPlayNetworking.send(player, new Sync(holes));
		}
	}

	private static void shine(ServerLevel home, int x, int z) {
		if (home.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) {
			return;
		}
		int ground = home.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
		MagicFx.beam(home, new Vec3(x + 0.5, ground + 110.0, z + 0.5), new Vec3(x + 0.5, ground, z + 0.5), 5.0F, GOLD, SHINES + 10);
	}

	/** (Every tick the black is here.) */
	static void tick(ServerLevel home) {
		if (holes.isEmpty()) {
			return;
		}
		long now = home.getGameTime();
		if (holes.stream().anyMatch(hole -> now >= hole.until)) {
			send(home.getServer(), holes.stream().filter(hole -> now < hole.until).toList());
		}
		for (Hole hole : holes) {
			if (now % SHINES == 0) {
				shine(home, hole.x, hole.z);
			}
			if (now % BURNS == 0 && hole.open(hole.x, hole.z, now) > 0.5F && home.getChunkSource().getChunkNow(hole.x >> 4, hole.z >> 4) != null) {
				int ground = home.getHeight(Heightmap.Types.MOTION_BLOCKING, hole.x, hole.z);
				AABB box = AABB.ofSize(new Vec3(hole.x, ground, hole.z), hole.reach * 2.0, 90.0, hole.reach * 2.0);
				for (Mob mob : home.getEntitiesOfClass(Mob.class, box, mob -> mob.is(EntityTypeTags.UNDEAD) && mob.isAlive() && !mob.fireImmune() && !mob.isOnFire() && !Taken.is(mob))) {
					if (home.canSeeSky(BlockPos.containing(mob.getEyePosition())) && !mob.isInWaterOrRain() && mob.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).isEmpty()) {
						mob.igniteForSeconds(8.0F);
					}
				}
			}
		}
	}

	/** The shell's gone, and every hole in it. */
	static void none(MinecraftServer server) {
		if (!holes.isEmpty()) {
			send(server, List.of());
		}
	}

	/** Whether the sky is open over {@code at}. */
	public static boolean over(ServerLevel level, Vec3 at) {
		if (holes.isEmpty() || level.dimension() != Level.OVERWORLD) {
			return false;
		}
		for (Hole hole : holes) {
			if (hole.open(at.x, at.z, level.getGameTime() + 1.0) > 0.0F) {
				return true;
			}
		}
		return false;
	}

	/** The nearest way out of the light from {@code at}: where something that won't come into it turns aside to. */
	static Vec3 round(ServerLevel level, Vec3 at) {
		for (Hole hole : holes) {
			double dx = at.x - hole.x, dz = at.z - hole.z, d = Math.sqrt(dx * dx + dz * dz), least = hole.reach + EDGE + 8.0;
			if (level.dimension() == Level.OVERWORLD && d < least) {
				double x = d < 1.0E-3 ? 1.0 : dx / d, z = d < 1.0E-3 ? 0.0 : dz / d;
				return new Vec3(hole.x + x * least, at.y, hole.z + z * least);
			}
		}
		return at;
	}

	// ---- what's seen of it ----------------------------------------------------------------------------------------------

	/** (Client) What the server says. */
	public static void hear(List<Hole> now) {
		seen = now;
	}

	/** (Client) How open the sky is over an eye at {@code x}, {@code z}. */
	public static float open(double x, double z, long now) {
		float open = 0.0F;
		for (Hole hole : seen) {
			open = Math.max(open, hole.open(x, z, now));
		}
		return open;
	}
}
