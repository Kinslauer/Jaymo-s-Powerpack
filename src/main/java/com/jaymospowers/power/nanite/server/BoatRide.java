package com.jaymospowers.power.nanite.server;

import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoForm;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import com.jaymospowers.compat.KingdomsCompat;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Riding in your boat form (Andy's nanite pick t3: friends and companions). While you're the boat, another player can
 * right-click you to sit in the back, like a boat's second seat; or whoever follows you (a companion of yours, an old dog, a
 * cat) climbs in by themselves once you've floated beside them a moment, and gives the seat up to a player who wants it.
 * You steer; they look around and use what they hold (a bow, say). Dive under (crouch) and they pop up at the surface; change
 * into anything else or run aground and they're set down on the nearest ground. (Where they sit: see BoatSeatPositionMixin.)
 */
public final class BoatRide {
	private BoatRide() {
	}

	/** How far back from the middle of the boat the seat is (blocks), and how high above where the boat's body is. */
	public static final double SEAT_BACK = 0.35;
	public static final double SEAT_UP = 0.3;

	/** How near a companion has to be to climb in (blocks), how often that's looked at, and how long you've to have been the boat (ticks). */
	private static final double BESIDE = 3.0;
	private static final int LOOK_EVERY = 10, SETTLED = 30;
	/** Before any other right-click on a player: a boat to climb into is the plain reading of it. */
	private static final Identifier BOARDING = Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "boarding");
	/** Since when each boat has been one (game ticks). */
	private static final Map<UUID, Integer> AFLOAT = new HashMap<>();

	/** Who each boat's own game was last told is sitting in it (entity ids). */
	private static final Map<UUID, List<Integer>> SHOWN = new HashMap<>();

	public static void init() {
		UseEntityCallback.EVENT.addPhaseOrdering(BOARDING, Event.DEFAULT_PHASE);
		UseEntityCallback.EVENT.register(BOARDING, BoatRide::board);
		ServerTickEvents.END_SERVER_TICK.register(BoatRide::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SHOWN.clear();
			AFLOAT.clear();
		});
	}

	/** Is this player a boat someone can climb into right now? */
	public static boolean boat(final @Nullable Entity entity) {
		return entity instanceof Player player && NanoAttachments.get(player).absorbed() && NanoAttachments.get(player).form() == NanoForm.BOAT;
	}

	/** Can this player climb into this boat right now (it's a boat, with no player in it, and they're not crouching or riding something)? */
	public static boolean canBoard(final Player player, final Entity target) {
		return target != player && boat(target) && !player.isShiftKeyDown() && !player.isPassenger() && !player.isSpectator()
			&& !target.hasPassenger(rider -> rider instanceof Player) && !target.isPassenger();
	}

	/** Right-clicking a player: climbing into their boat, if they're one. */
	private static InteractionResult board(final Player player, final Level level, final InteractionHand hand, final Entity target,
		final @Nullable EntityHitResult hit) {
		if (hand != InteractionHand.MAIN_HAND || !canBoard(player, target)) {
			return InteractionResult.PASS;
		}
		if (player instanceof ServerPlayer rider && target instanceof ServerPlayer boat) {
			boat.ejectPassengers(); // (a companion gives up the seat)
			if (!rider.startRiding(boat, true, true)) {
				return InteractionResult.PASS;
			}
			level.playSound(null, boat.getX(), boat.getY(), boat.getZ(), SoundEvents.BOAT_PADDLE_WATER, SoundSource.PLAYERS, 0.6F, 1.1F);
			boat.sendOverlayMessage(Txt.t("boat_ride.aboard", "%s climbed into your boat: you steer", rider.getDisplayName()));
			NaniteBody.event("[nanotech] {} climbed into {}'s boat", rider.getName().getString(), boat.getName().getString());
		}
		return InteractionResult.SUCCESS;
	}

	/** Someone of {@code boat}'s, close beside it and going where they go, climbs in. */
	private static void companions(final MinecraftServer server) {
		if (server.getTickCount() % LOOK_EVERY != 0) {
			return;
		}
		final int now = server.getTickCount();
		for (ServerPlayer boat : server.getPlayerList().getPlayers()) {
			if (!boat(boat) || !boat.isAlive()) {
				AFLOAT.remove(boat.getUUID());
			} else if (boat.getFirstPassenger() instanceof Mob mob && mob.getTarget() != null && mob.distanceToSqr(mob.getTarget()) < 36.0) {
				mob.stopRiding(); // (over the side, at a foe close by)
			} else if (now - AFLOAT.computeIfAbsent(boat.getUUID(), id -> now) >= SETTLED) {
				takeAboard(boat);
			}
		}
		if (!AFLOAT.isEmpty()) {
			AFLOAT.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
		}
	}

	/** Takes the nearest companion beside {@code boat} aboard, if the seat's free: who, or null. */
	public static @Nullable Mob takeAboard(final ServerPlayer boat) {
		if (!boat(boat) || boat.isVehicle() || boat.isPassenger()) {
			return null;
		}
		Mob nearest = null;
		for (Mob mob : boat.level().getEntitiesOfClass(Mob.class, boat.getBoundingBox().inflate(BESIDE), mob -> companion(mob, boat))) {
			if (nearest == null || mob.distanceToSqr(boat) < nearest.distanceToSqr(boat)) {
				nearest = mob;
			}
		}
		if (nearest == null || !nearest.startRiding(boat, true, true)) {
			return null;
		}
		boat.level().playSound(null, boat.getX(), boat.getY(), boat.getZ(), SoundEvents.BOAT_PADDLE_WATER, SoundSource.PLAYERS, 0.6F, 1.1F);
		return nearest;
	}

	/** Goes along with {@code boat}, isn't fighting, and fits: a pet that isn't sitting, or a follower of theirs (Kingdoms). */
	private static boolean companion(final Mob mob, final ServerPlayer boat) {
		if (!mob.isAlive() || mob.isPassenger() || mob.isVehicle() || mob.isSleeping() || mob.isLeashed() || mob.getTarget() != null || mob.getBbWidth() > 1.0F) {
			return false;
		}
		if (mob instanceof TamableAnimal pet) {
			return pet.isTame() && pet.isOwnedBy(boat) && !pet.isOrderedToSit();
		}
		return Boolean.TRUE.equals(KingdomsCompat.call("Followers", "ridesAlong", new Class<?>[] {Entity.class, ServerPlayer.class}, false, mob, boat));
	}

	/** The boat's gone (dived, changed, ran aground): its rider gets out. */
	private static void tick(final MinecraftServer server) {
		companions(server);
		for (ServerPlayer boat : server.getPlayerList().getPlayers()) {
			if (!SHOWN.containsKey(boat.getUUID()) || !boat.isVehicle() || boat(boat) && boat.isAlive()) {
				continue;
			}
			final boolean dived = boat.isInWater() && boat.isAlive();
			for (Entity rider : List.copyOf(boat.getPassengers())) {
				rider.stopRiding();
				if (!dived) {
					final Vec3 ground = ground(boat.level(), boat.blockPosition(), rider.position());
					if (ground != null) {
						rider.teleportTo(ground.x, ground.y, ground.z);
					}
					rider.resetFallDistance();
				}
			}
		}
		// The game tells everyone who can see a boat who's in it, and tells the rider, but never the boat itself
		// (players aren't normally ridden), so without this the boat would see its friend left floating where they climbed in.
		for (ServerPlayer boat : server.getPlayerList().getPlayers()) {
			final List<Integer> shown = SHOWN.get(boat.getUUID());
			if (shown == null && (!boat.isVehicle() || !boat(boat))) {
				continue;
			}
			final List<Integer> riders = boat.getPassengers().stream().map(Entity::getId).toList();
			if (!riders.equals(shown)) {
				boat.connection.send(new ClientboundSetPassengersPacket(boat));
				if (riders.isEmpty()) {
					SHOWN.remove(boat.getUUID());
				} else {
					SHOWN.put(boat.getUUID(), riders);
				}
			}
		}
		if (!SHOWN.isEmpty()) {
			SHOWN.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
		}
	}

	/** The place to stand nearest the rider, out of the water, within a few blocks of where the boat ran aground (null if none). */
	private static @Nullable Vec3 ground(final ServerLevel level, final BlockPos from, final Vec3 rider) {
		Vec3 best = null;
		double bestDistance = Double.MAX_VALUE;
		for (BlockPos pos : BlockPos.betweenClosed(from.offset(-4, -3, -4), from.offset(4, 2, 4))) {
			if (!level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), net.minecraft.core.Direction.UP)
				|| !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty() || !level.getFluidState(pos).isEmpty()
				|| !level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty() || level.getFluidState(pos.above()).is(FluidTags.WATER)) {
				continue;
			}
			final Vec3 spot = Vec3.atBottomCenterOf(pos);
			final double distance = spot.distanceToSqr(rider);
			if (distance < bestDistance) {
				bestDistance = distance;
				best = spot;
			}
		}
		return best;
	}

	/** Where a rider sits in this boat: in the back, facing the way the boat does. */
	public static Vec3 seat(final Player boat) {
		final double yaw = Math.toRadians(boat.yBodyRot);
		return boat.position().add(Math.sin(yaw) * SEAT_BACK, SEAT_UP, -Math.cos(yaw) * SEAT_BACK);
	}
}
