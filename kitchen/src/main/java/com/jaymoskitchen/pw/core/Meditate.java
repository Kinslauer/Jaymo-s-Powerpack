package com.jaymoskitchen.pw.core;

import com.jaymoskitchen.pw.core.fx.MagicFx;
import com.jaymoskitchen.pw.JaymosPowers;
import io.netty.buffer.ByteBuf;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Sitting and shadowboxing, from Powers' meditation (Kitchen keeps no mastery or training from it).
 *
 * <p><b>Sit anywhere</b>, after Actions &amp; Stuff's idea: anyone who stands still, sneaking and looking down past
 * {@link #SIT_PITCH}, for {@link #SIT_TICKS} (5 s) sits down cross-legged where they are, and stays sat after letting go of
 * Sneak, until they jump, are hurt or press Sneak again. It's a rest ({@link Sitting#rest}).
 *
 * <p><b>Seats and the Sit key</b> ({@link Sitting}): right-click a stair, a bottom slab or a block in
 * {@code #jaymoskitchen:seats} with an empty hand, or pick Sit on the ] wheel, and you sit at once (on the seat you look
 * at, else on the ground). Sitting again while sat changes how you sit ({@link #POSES} of each); pressing Sneak gets you
 * up. The state is synced to everyone so every client draws the pose (MeditatePose).
 *
 * <p><b>Shadowboxing</b>, only for the look (Andy: "keep shadowboxing as strictly cosmetic"): hold the Shadowbox key (I,
 * as in Powers) or pick Shadowbox on the ] wheel and you throw combos at nothing ({@link Shadowbox}), a swish and a puff
 * of air on every blow. It earns nothing, heals nothing and hits no one. Held, it settles in again once you stand still;
 * picked on the wheel, it goes on until you move, press Sneak or pick it again.
 */
public final class Meditate {
	/** Ticks of stillness before it starts counting (sitting down, finding the rhythm). */
	public static final int SETTLE = 40;
	/** How far you may drift in a tick and still be still (blocks, squared). */
	static final double STILL = 0.0025;
	/** After a hit, this long before you can sit again (ticks). */
	static final int HURT_BREAK = 40;
	/** (Motion patch 0) Sit anywhere: looking down at least this far (degrees), sneaking and still, this long (ticks), sits you down. */
	public static final float SIT_PITCH = 65.0F;
	public static final int SIT_TICKS = 100;

	public static final int MEDITATING = 0, SHADOWBOXING = 1, SHADOWBOXING_HEAVY = 2;
	/** (0.19.67) How many ways there are to sit, on the ground and on a seat each (the Sit key goes round them). */
	public static final int POSES = 4;

	/**
	 * On a sitting or shadowboxing player: since when (game time), the kind ({@link #MEDITATING} or {@link #SHADOWBOXING};
	 * Kitchen has no heavy stance), the shadowboxing combos ({@link Shadowbox#ALL}), which way they sit ({@code pose}, 0 to {@link #POSES} - 1) and, on a seat, the way the seat faces ({@code seatYaw},
	 * degrees; NaN on the ground).
	 */
	public record State(long since, int kind, int combos, int pose, float seatYaw) {
		public static final StreamCodec<ByteBuf, State> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, State::since,
			ByteBufCodecs.VAR_INT, State::kind,
			ByteBufCodecs.VAR_INT, State::combos,
			ByteBufCodecs.VAR_INT, State::pose,
			ByteBufCodecs.FLOAT, State::seatYaw,
			State::new);

		/** Whether they sit on a seat (not on the ground). */
		public boolean seated() {
			return !Float.isNaN(seatYaw);
		}
	}

	/** The Shadowbox key going down or up, or Shadowbox picked on the ] wheel ({@link #TOGGLE}). */
	public record Shadow(int action) implements CustomPacketPayload {
		public static final int UP = 0, DOWN = 1, TOGGLE = 2;
		public static final CustomPacketPayload.Type<Shadow> TYPE = new CustomPacketPayload.Type<>(JaymosPowers.id("shadowbox"));
		public static final StreamCodec<ByteBuf, Shadow> CODEC = ByteBufCodecs.VAR_INT.map(Shadow::new, Shadow::action);

		@Override
		public CustomPacketPayload.Type<Shadow> type() {
			return TYPE;
		}
	}

	/** (0.19.67) A seat someone sits on: the block, and where and which way they sit. */
	record Seat(BlockPos pos, Vec3 at, float yaw) {
	}

	public static final AttachmentType<State> STATE = AttachmentRegistry.create(JaymosPowers.id("meditating"),
		builder -> builder.syncWith(State.STREAM_CODEC, AttachmentSyncPredicate.all()));

	/** Where each was last tick; when each may sit again after a hit (game time). */
	/** (Motion patch 0) Players sat down by looking down (no key held); how long each has been looking down, sneaking and still. */
	private static final Set<UUID> SITTING = new HashSet<>();
	/** Who holds the Shadowbox key; who picked Shadowbox on the wheel (shadowboxing until they move or Sneak). */
	private static final Set<UUID> HELD = new HashSet<>();
	private static final Set<UUID> LATCHED = new HashSet<>();
	private static final Map<UUID, Integer> LOOKING_DOWN = new HashMap<>();
	private static final Map<UUID, Vec3> LAST = new HashMap<>();
	private static final Map<UUID, Long> BROKEN_UNTIL = new HashMap<>();
	/** (0.19.67) Who sits on a seat, and on which; whether each sitter was sneaking last tick; the last way each sat. */
	private static final Map<UUID, Seat> SEATED = new HashMap<>();
	private static final Map<UUID, Boolean> SNEAKING = new HashMap<>();
	private static final Map<UUID, Integer> GROUND_POSE = new HashMap<>();
	private static final Map<UUID, Integer> SEAT_POSE = new HashMap<>();

	private Meditate() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Shadow.TYPE, Shadow.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Shadow.TYPE, (payload, ctx) -> shadow(ctx.player(), payload.action()));
		ServerTickEvents.END_SERVER_TICK.register(Meditate::tick);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (entity instanceof ServerPlayer player && damageTaken > 0.0F) {
				LOOKING_DOWN.remove(player.getUUID());
				if (SITTING.remove(player.getUUID())) {
					BROKEN_UNTIL.put(player.getUUID(), player.level().getGameTime() + HURT_BREAK);
					SEATED.remove(player.getUUID());
					stop(player);
				}
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HELD.clear();
			LATCHED.clear();
			LAST.clear();
			BROKEN_UNTIL.clear();
			SITTING.clear();
			LOOKING_DOWN.clear();
			SEATED.clear();
			SNEAKING.clear();
			GROUND_POSE.clear();
			SEAT_POSE.clear();
		});
	}

	private static void forget(UUID id) {
		HELD.remove(id);
		LATCHED.remove(id);
		LAST.remove(id);
		BROKEN_UNTIL.remove(id);
		SITTING.remove(id);
		LOOKING_DOWN.remove(id);
		SEATED.remove(id);
		SNEAKING.remove(id);
		GROUND_POSE.remove(id);
		SEAT_POSE.remove(id);
	}

	/** The Shadowbox key or the wheel's Shadowbox ({@link Shadow}). */
	private static void shadow(ServerPlayer player, int action) {
		UUID id = player.getUUID();
		if (action == Shadow.UP) {
			// letting go only ends a held shadowbox, never a sit or one picked on the wheel
			if (HELD.remove(id) && !LATCHED.contains(id)) {
				stop(player);
			}
			return;
		}
		if (action == Shadow.TOGGLE && (LATCHED.contains(id) || HELD.contains(id))) {
			HELD.remove(id);
			LATCHED.remove(id);
			stop(player);
			return;
		}
		if (SITTING.remove(id)) {
			// up off the ground (or the seat) and into the stance
			SEATED.remove(id);
			SNEAKING.remove(id);
			stop(player);
		}
		(action == Shadow.TOGGLE ? LATCHED : HELD).add(id);
		// a wheel pick is over on the next Sneak press, not the Sneak held when it began
		SNEAKING.put(id, player.isShiftKeyDown());
	}

	/** Whether this player sits (on the ground or a seat). */
	static boolean sitting(ServerPlayer player) {
		return SITTING.contains(player.getUUID());
	}

	/** Whether {@code player} sits now (a rite that has them sit watches for them getting up). */
	public static boolean seated(ServerPlayer player) {
		return sitting(player);
	}

	/** Sits {@code player} down on the ground where they are, if they could sit (a rite has them sit). True if they sit now. */
	public static boolean sitHere(ServerPlayer player) {
		if (sitting(player)) {
			return true;
		}
		if (!canSit(player)) {
			return false;
		}
		sitDown(player, null);
		return true;
	}

	/** Stands {@code player} up, if they sit (off the Tinkerer's table). */
	public static void standUp(ServerPlayer player) {
		if (sitting(player)) {
			stop(player);
		}
	}

	/** (0.19.67) Whether someone already sits on this block. */
	static boolean taken(ServerLevel level, BlockPos pos) {
		for (Map.Entry<UUID, Seat> e : SEATED.entrySet()) {
			if (e.getValue().pos().equals(pos)) {
				ServerPlayer other = level.getServer().getPlayerList().getPlayer(e.getKey());
				if (other != null && other.level() == level) {
					return true;
				}
			}
		}
		return false;
	}

	/** (0.19.67) Whether this player could sit down right now (on the ground; a seat checks its own ground). */
	static boolean canSit(ServerPlayer player) {
		return !SITTING.contains(player.getUUID()) && canMeditate(player)
			&& BROKEN_UNTIL.getOrDefault(player.getUUID(), 0L) <= player.level().getGameTime();
	}

	/** (0.19.67) Sits this player down at once: on {@code seat} (moved onto it, facing its way), or on the ground. */
	static void sitDown(ServerPlayer player, @Nullable Seat seat) {
		UUID id = player.getUUID();
		LOOKING_DOWN.remove(id);
		if (HELD.remove(id) | LATCHED.remove(id)) {
			// sitting down ends a shadowbox
			stop(player);
		}
		if (seat != null) {
			player.connection.teleport(seat.at().x, seat.at().y, seat.at().z, seat.yaw(), player.getXRot());
			SEATED.put(id, seat);
		}
		LAST.put(id, player.position());
		SNEAKING.put(id, player.isShiftKeyDown());
		SITTING.add(id);
	}

	/** (0.19.67) The Sit key while sat: the next way of sitting (kept for next time). */
	static void nextPose(ServerPlayer player) {
		UUID id = player.getUUID();
		Map<UUID, Integer> poses = SEATED.containsKey(id) ? SEAT_POSE : GROUND_POSE;
		poses.merge(id, 1, (a, b) -> (a + b) % POSES);
		State state = player.getAttached(STATE);
		if (state != null) {
			player.setAttached(STATE, new State(state.since(), state.kind(), state.combos(), poses.get(id), state.seatYaw()));
		}
	}

	private static void stop(ServerPlayer player) {
		if (player.hasAttached(STATE)) {
			player.removeAttached(STATE);
		}
	}

	private static boolean canMeditate(ServerPlayer player) {
		return player.isAlive() && !player.isSpectator() && player.onGround() && !player.isPassenger() && !player.isInWater()
			&& !player.isSleeping() && !player.getAbilities().flying && !player.isFallFlying() && !Crawl.crawling(player);
	}

	/**
	 * (Motion patch 0) Sit anywhere: counts how long each player has stood still, sneaking and looking down, and sits
	 * them down once it's {@link #SIT_TICKS}. Swinging or using an item (building a bridge, digging down) resets it.
	 */
	private static void watchForSitting(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			UUID id = player.getUUID();
			if (SITTING.contains(id) || HELD.contains(id) || LATCHED.contains(id)) {
				continue;
			}
			Vec3 at = player.position();
			Vec3 was = LAST.put(id, at);
			boolean still = was != null && at.distanceToSqr(was) < STILL;
			if (!still || !player.isShiftKeyDown() || player.getXRot() < SIT_PITCH || player.isSwinging() || player.isUsingItem()
				|| !canMeditate(player) || BROKEN_UNTIL.getOrDefault(id, 0L) > player.level().getGameTime()) {
				LOOKING_DOWN.remove(id);
				continue;
			}
			if (LOOKING_DOWN.merge(id, 1, Integer::sum) >= SIT_TICKS) {
				sitDown(player, null);
			}
		}
	}

	private static void tick(MinecraftServer server) {
		watchForSitting(server);
		shadowTick(server);
		if (SITTING.isEmpty()) {
			return;
		}
		for (UUID id : new HashSet<>(SITTING)) {
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player == null) {
				forget(id);
				continue;
			}
			ServerLevel level = player.level();
			long now = level.getGameTime();
			Vec3 at = player.position();
			Vec3 was = LAST.put(id, at);
			boolean still = was != null && at.distanceToSqr(was) < STILL;
			// (0.19.67) a sitter gets up on pressing Sneak (not by still holding the Sneak they sat down with)
			boolean sneak = player.isShiftKeyDown();
			boolean stoodUp = sneak && !SNEAKING.getOrDefault(id, sneak);
			SNEAKING.put(id, sneak);
			Seat seat = SEATED.get(id);
			// (Andy: "sitting should stop you from moving") the walking keys do nothing while you sit (SitInputMixin), so
			// being moved (pushed) doesn't get you up; only a seat still needs you still
			if (seat == null) {
				still = true;
			}
			if (!still || !canMeditate(player) || BROKEN_UNTIL.getOrDefault(id, 0L) > now || stoodUp
				|| seat != null && Sitting.seat(level, seat.pos(), player) == null) {
				// moved, jumped, hit, stood up or the seat went: the sit is over until you sit again
				SITTING.remove(id);
				SEATED.remove(id);
				SNEAKING.remove(id);
				stop(player);
				continue;
			}
			State state = player.getAttached(STATE);
			int pose = (seat != null ? SEAT_POSE : GROUND_POSE).getOrDefault(id, 0);
			float seatYaw = seat != null ? seat.yaw() : Float.NaN;
			if (state == null) {
				state = new State(now, MEDITATING, 0, pose, seatYaw);
				player.setAttached(STATE, state);
			}
			long satFor = now - state.since();
			if (satFor >= SETTLE) {
				Sitting.rest(player, satFor - SETTLE);
			}
		}
	}

	/**
	 * Everyone shadowboxing: it needs you still (a held key settles in again once you are; a wheel pick is over once you
	 * move or press Sneak), then combos at nothing with a swish and a puff of air on every blow. Nothing else comes of it.
	 */
	private static void shadowTick(MinecraftServer server) {
		if (HELD.isEmpty() && LATCHED.isEmpty()) {
			return;
		}
		Set<UUID> boxers = new HashSet<>(HELD);
		boxers.addAll(LATCHED);
		for (UUID id : boxers) {
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player == null) {
				forget(id);
				continue;
			}
			ServerLevel level = player.level();
			long now = level.getGameTime();
			Vec3 at = player.position();
			Vec3 was = LAST.put(id, at);
			boolean still = was != null && at.distanceToSqr(was) < STILL;
			boolean sneak = player.isShiftKeyDown();
			boolean sneaked = sneak && !SNEAKING.getOrDefault(id, sneak);
			SNEAKING.put(id, sneak);
			boolean latched = LATCHED.contains(id) && !HELD.contains(id);
			if (!still || !canMeditate(player) || latched && sneaked) {
				if (latched) {
					LATCHED.remove(id);
					SNEAKING.remove(id);
				}
				stop(player);
				continue;
			}
			State state = player.getAttached(STATE);
			if (state == null || state.kind() != SHADOWBOXING) {
				state = new State(now, SHADOWBOXING, Shadowbox.ALL, 0, Float.NaN);
				player.setAttached(STATE, state);
			}
			long time = now - state.since();
			if (time < SETTLE) {
				continue;
			}
			Shadowbox.Step step = Shadowbox.step(time, state.combos());
			if (step.move() != null && step.into() == (int)(step.length() * Shadowbox.STRIKE)) {
				// a blow thrown at nothing: the swish, a puff of air off the fist (or the foot, lower and heavier)
				boolean kick = step.move().kick;
				Vec3 look = Vec3.directionFromRotation(0.0F, player.getYRot());
				level.playSound(null, player.getX(), player.getY(), player.getZ(),
					kick ? SoundEvents.PLAYER_ATTACK_SWEEP : SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.PLAYERS, kick ? 0.3F : 0.35F,
					kick ? 0.88F : 1.1F);
				level.sendParticles(ParticleTypes.CLOUD, player.getX() + look.x * (kick ? 1.1 : 0.8), player.getY() + (kick ? 0.9 : 1.3),
					player.getZ() + look.z * (kick ? 1.1 : 0.8), 1, 0.05, 0.05, 0.05, 0.01);
			}
		}
	}

	/** This player's meditation (on either side), or null. */
	public static @Nullable State of(Player player) {
		return player.getAttached(STATE);
	}

	/** Ticks this player has been meditating (or shadowboxing), or -1 when they aren't. */
	public static long ticks(Player player) {
		State state = of(player);
		return state == null ? -1L : player.level().getGameTime() - state.since();
	}

	/** Whether this player is shadowboxing (on either side). */
	public static boolean shadowboxing(Player player) {
		State state = of(player);
		return state != null && state.kind() != MEDITATING;
	}
}
