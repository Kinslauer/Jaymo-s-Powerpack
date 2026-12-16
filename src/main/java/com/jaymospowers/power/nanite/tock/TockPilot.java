package com.jaymospowers.power.nanite.tock;

import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.ThrustRules;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import com.jaymospowers.power.nanite.server.NanoServer;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * "Take me home" (Andy's nanite suit pick a4): asked, Tock lights the thrusters and flies you to your bed, like the Rig Mind's
 * autopilot: climbing over the land while far off, coming down near it, setting you down there. The flying is done in your own
 * game ({@link #want}, read by the thrusters' {@link ThrustRules#motion}); any movement key takes the controls back. It flies on
 * the thrusters' own energy, and ends when they cut out.
 */
public final class TockPilot {
	private TockPilot() {
	}

	/** How near counts as home (blocks, flat), how high over the land it cruises and from how far off it comes down (blocks). */
	static final double ARRIVE = 6.0, CRUISE_ABOVE = 24.0, DESCEND_FROM = 32.0;
	/** Standing when asked: the hop that gets you off the ground, and how many ticks later the jets light. */
	static final double HOP = 0.9;
	static final int LIGHT_AFTER = 4;
	/** How fast the view turns along the course (share a tick). */
	static final float TURN = 0.15F;

	/** World to its host: fly to {@code to} (empty: the course is over). */
	public record Course(Optional<BlockPos> to) implements CustomPacketPayload {
		public static final Type<Course> TYPE = new Type<>(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "tock_course"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Course> CODEC = StreamCodec.composite(
			net.minecraft.network.codec.ByteBufCodecs.optional(BlockPos.STREAM_CODEC), Course::to, Course::new);

		@Override
		public Type<Course> type() {
			return TYPE;
		}
	}

	/** Host to world: they took the controls back. */
	public record Cancel() implements CustomPacketPayload {
		public static final Type<Cancel> TYPE = new Type<>(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "tock_course_cancel"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Cancel> CODEC = StreamCodec.unit(new Cancel());

		@Override
		public Type<Cancel> type() {
			return TYPE;
		}
	}

	private record Trip(BlockPos to, long lightAt) {
	}

	private static final Map<UUID, Trip> COURSES = new HashMap<>();

	/** In the host's own game: the course Tock is flying them on (null: none), and how to tell the world they took over. */
	public static volatile @Nullable BlockPos course;
	public static volatile @Nullable Runnable cancelled;

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Course.TYPE, Course.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Cancel.TYPE, Cancel.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Cancel.TYPE, (payload, context) -> stop(context.player(), false));
		ServerTickEvents.END_SERVER_TICK.register(TockPilot::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> COURSES.clear());
	}

	/** "Take me home": the course set for {@code player}'s bed, if their thrusters can fly them and the bed is in this world. */
	static boolean order(final ServerPlayer player) {
		if (!ThrustRules.usable(player, NanoAttachments.get(player)) || player.isPassenger()) {
			player.sendOverlayMessage(Txt.t("pilot.no_jets", "Your thrusters can't fly you yet"));
			return false;
		}
		final ServerPlayer.RespawnConfig respawn = player.getRespawnConfig();
		if (respawn == null || respawn.respawnData().dimension() != player.level().dimension()) {
			player.sendOverlayMessage(Txt.t("pilot.no_home", "No bed of yours in this world to fly home to"));
			return false;
		}
		final BlockPos to = respawn.respawnData().pos().immutable();
		final long now = player.level().getGameTime();
		long lightAt = now;
		if (NanoAttachments.get(player).form() != NanoForm.THRUST && (player.onGround() || player.isInWater())) {
			// off the ground first: the jets light in the air
			player.setDeltaMovement(player.getDeltaMovement().x, HOP, player.getDeltaMovement().z);
			player.needsSync = true;
			player.syncVelocity = true;
			lightAt = now + LIGHT_AFTER;
		}
		COURSES.put(player.getUUID(), new Trip(to, lightAt));
		ServerPlayNetworking.send(player, new Course(Optional.of(to)));
		player.sendOverlayMessage(Txt.t("pilot.go", "Flying you home: %s blocks", Math.round(Math.sqrt(to.distSqr(player.blockPosition())))));
		NaniteBody.event("[nanotech] Tock flies {} home to {}", player.getScoreboardName(), to);
		return true;
	}

	/** The course over; {@code said}: with a word on the action bar. True if there was one. */
	static boolean stop(final ServerPlayer player, final boolean said) {
		if (COURSES.remove(player.getUUID()) == null) {
			return false;
		}
		ServerPlayNetworking.send(player, new Course(Optional.empty()));
		if (said) {
			player.sendOverlayMessage(Txt.t("pilot.stop", "Course dropped"));
		}
		return true;
	}

	private static void tick(final MinecraftServer server) {
		if (COURSES.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Trip>> it = COURSES.entrySet().iterator(); it.hasNext();) {
			final Map.Entry<UUID, Trip> e = it.next();
			final ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player == null) {
				it.remove();
				continue;
			}
			final long now = player.level().getGameTime();
			final Trip course = e.getValue();
			final boolean flying = NanoAttachments.get(player).form() == NanoForm.THRUST;
			if (!flying && now >= course.lightAt() && now <= course.lightAt() + 20) {
				// lighting the jets (they need you in the air: a few tries as the hop rises)
				NanoServer.act(player, NanoPayloads.Action.THRUST);
				continue;
			}
			if (now < course.lightAt() + 20 && !flying || now % 10 != 0) {
				continue;
			}
			final BlockPos to = course.to();
			final double dx = to.getX() + 0.5 - player.getX(), dz = to.getZ() + 0.5 - player.getZ();
			final String end = !flying ? "pilot.cut" : dx * dx + dz * dz < ARRIVE * ARRIVE ? "pilot.home" : null;
			if (end == null) {
				continue;
			}
			it.remove();
			ServerPlayNetworking.send(player, new Course(Optional.empty()));
			if (flying) {
				NanoServer.act(player, NanoPayloads.Action.UNTHRUST);
			}
			player.sendOverlayMessage(end.equals("pilot.home") ? Txt.t("pilot.home", "Home") : Txt.t("pilot.cut", "The jets cut out: the course is dropped"));
			TockMind.chime(player);
		}
	}

	/**
	 * In the host's own game, flying on thrusters: the velocity Tock wants now at up to {@code speed}, or null (no course, or they
	 * took the controls back with a movement key: {@code anyKey}).
	 */
	public static @Nullable Vec3 want(final Player player, final boolean anyKey, final double speed) {
		final BlockPos to = course;
		if (to == null) {
			return null;
		}
		if (anyKey) {
			course = null;
			final Runnable tell = cancelled;
			if (tell != null) {
				tell.run();
			}
			return null;
		}
		final Vec3 spot = Vec3.atBottomCenterOf(to);
		final double dx = spot.x - player.getX(), dz = spot.z - player.getZ();
		final double flat = Math.sqrt(dx * dx + dz * dz);
		final double aimY = flat > DESCEND_FROM ? Math.max(player.getY(), spot.y + CRUISE_ABOVE) : spot.y + 1.5;
		final Vec3 dir = new Vec3(dx, aimY - player.getY(), dz);
		if (dir.lengthSqr() < 1.0E-4) {
			return Vec3.ZERO;
		}
		final double pace = speed * Mth.clamp(flat / DESCEND_FROM, 0.3, 1.0);
		final float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
		player.setYRot(Mth.rotLerp(TURN, player.getYRot(), yaw));
		return dir.normalize().scale(pace);
	}
}
