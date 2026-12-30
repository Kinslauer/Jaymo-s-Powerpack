package com.jaymospowers.power.zfighter.farwatch.hold;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Where the Farwatch live (Andy, 2026-12-30: "the farwatch hold is within a temporal anomaly, hiding it from anyone without access from warp dials
 * or a warp dial drive installed in their ship"): a place of its own, a fold in time, with nothing in it but the hold ({@link HoldLand}).
 */
public final class FarwatchHold {
	public static final ResourceKey<Level> LEVEL = ResourceKey.create(Registries.DIMENSION, JaymosPowers.id("farwatch_hold"));
	/** How often it looks for anyone who has fallen off it (ticks), and how far out anyone gets (blocks from the plan's edge). */
	private static final int LOOKS = 10, FAR = 130;

	private FarwatchHold() {
	}

	public static void init() {
		Registry.register(BuiltInRegistries.CHUNK_GENERATOR, JaymosPowers.id("farwatch_hold"), HoldLand.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(FarwatchHold::tick);
		Fold.init();
		HoldMenu.init();
		HoldCrowd.init();
		HoldSpar.init();
		UseBlockCallback.EVENT.register(FarwatchHold::used);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HoldLift.forget();
			HoldGuide.forget();
			HoldDoors.forget();
			HoldCrowd.forget();
			HoldLamps.forget();
			HoldSickBay.forget();
			HoldSpar.forget();
		});
	}

	/** Whether {@code entity} is there. */
	public static boolean inside(Entity entity) {
		return entity.level().dimension() == LEVEL;
	}

	/** {@code (x, y, z)} of the plan, in its world. */
	public static BlockPos pos(int x, int y, int z) {
		return new BlockPos(x, y + HoldLand.BASE, z);
	}

	public static Vec3 at(HoldPlan.Spot spot) {
		return new Vec3(spot.x(), spot.y() + HoldLand.BASE, spot.z());
	}

	/** The land round {@code spot} is asked for: somebody's on their way there. */
	public static void ready(MinecraftServer server, HoldPlan.Spot spot) {
		ServerLevel level = server.getLevel(LEVEL);
		if (level != null) {
			level.getChunkSource().addTicketWithRadius(SpaceFlight.KEEP, ChunkPos.containing(BlockPos.containing(at(spot))), 3);
		}
	}

	/** {@code player} is put down in it at {@code spot}. */
	public static boolean put(ServerPlayer player, HoldPlan.Spot spot) {
		ServerLevel level = player.level().getServer().getLevel(LEVEL);
		if (level == null) {
			return false;
		}
		Vec3 at = at(spot);
		player.resetFallDistance();
		return player.teleportTo(level, at.x, at.y, at.z, java.util.Set.of(), spot.yaw(), 0.0F, true);
	}

	/** One of its own things is used: a door in the hall of doors, the front desk, or a lamp in the Well. (On both sides, so nothing's set down against it; sneak to build there.) */
	private static InteractionResult used(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
		if (level.dimension() != LEVEL || player.isSpectator() || player.isSecondaryUseActive()) {
			return InteractionResult.PASS;
		}
		int door = HoldDoors.door(level, hit.getBlockPos());
		boolean desk = HoldGuide.desk(hit.getBlockPos()), lamp = HoldLamps.is(level, hit.getBlockPos());
		if (door < 0 && !desk && !lamp) {
			return InteractionResult.PASS;
		}
		if (player instanceof ServerPlayer server && hand == InteractionHand.MAIN_HAND) {
			if (desk) {
				HoldGuide.ask(server);
			} else if (lamp) {
				HoldLamps.use(server, hit.getBlockPos());
			} else {
				HoldDoors.use(server, door);
			}
		}
		return InteractionResult.SUCCESS;
	}

	/** There's no way out over the edge: a fold comes back on itself. */
	private static void tick(MinecraftServer server) {
		if (server.getLevel(LEVEL) instanceof ServerLevel hold) {
			HoldSpar.tick(server, server.getTickCount());
			HoldHearing.tick(server, server.getTickCount());
			HoldLamps.tick(server, hold, server.getTickCount());
			HoldCrowd.tick(hold, server.getTickCount(), Incursion.falling(server));
		}
		if (server.getLevel(LEVEL) instanceof ServerLevel hold && !hold.players().isEmpty()) {
			if (server.getTickCount() % LOOKS == 0) {
				HoldRooms.tick(hold);
				HoldSickBay.tick(hold, server.getTickCount());
			}
			HoldLift.tick(hold, server.getTickCount());
			HoldGuide.tick(hold, server.getTickCount());
		}
		ServerLevel level = server.getTickCount() % LOOKS != 0 ? null : server.getLevel(LEVEL);
		if (level == null || level.players().isEmpty()) {
			return;
		}
		for (ServerPlayer player : java.util.List.copyOf(level.players())) {
			if (player.isAlive() && !player.isSpectator() && !Fold.leaves(player) && (out(player.position()) || player.getZ() < -HoldPlan.Z - 4 && player.getY() < HoldLand.BASE - 12)) {
				put(player, HoldPlan.door());
			}
		}
	}

	/** Whether {@code at} is off the bottom of it, or far out from it. */
	static boolean out(Vec3 at) {
		return at.y < HoldLand.BASE + HoldPlan.LOW - 8 || at.y > HoldLand.BASE + HoldPlan.HIGH + FAR || Math.abs(at.x) > HoldPlan.X + FAR || Math.abs(at.z) > HoldPlan.Z + FAR;
	}
}
