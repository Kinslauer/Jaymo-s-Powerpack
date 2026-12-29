package com.jaymospowers.wreaths;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.gravity.GravityMeteorCrater;
import com.jaymospowers.power.wind.WindFlight;
import com.jaymospowers.power.zfighter.SpaceFlight;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Flight on a sigil wreath: gears (0 hover, 1-3 in air, 4-5 only in deep space), Wind's sonic boom on breaking the sound
 * barrier, hero landings that throw nearby foes back, and craters through {@link GravityMeteorCrater} (which leaves towns'
 * and claimed ground alone) when crashing at full speed.
 *
 * <p>The client drives motion (as Wind and Z Fighter do); the server validates the state, cancels fall damage, keeps
 * anti-cheat quiet, drains charge, and plays the boom, landing and crater for everyone.
 */
public final class WreathFlight {
	// ---- gears & speeds (blocks per tick) ----
	/** Top gear in atmosphere (0 hover, 1 drift, 2 swift, 3 mach) and in deep space (4 starlight, 5 void). */
	public static final int GROUND_MAX_GEAR = 3, SPACE_MAX_GEAR = 5;
	/** Target speed (b/t) for each gear 0..5. */
	public static final double[] GEAR_SPEEDS = {0.45, 1.0, 2.2, 4.0, 10.0, 18.0};
	/** Speed (b/t) at which breaking upward triggers the sonic boom (gear 3 in atmosphere). */
	public static final double SONIC_SPEED = 3.2;
	/** Impact speed (b/t) thresholds for a hero landing and a full-speed crater. */
	public static final double LANDING_SPEED = 1.2, CRATER_SPEED = 2.8;

	// ---- tuning ----
	/** Ticks between charge drains while flying, and drain per beat for gears 0..5 (gear 0 drains every second beat). */
	static final int DRAIN_EVERY = 20;
	private static final int[] GEAR_DRAIN = {1, 1, 2, 3, 3, 4};
	/** Minimum ticks between sonic booms per player. */
	static final int BOOM_COOLDOWN = 40;
	/** Charge spent on a hero landing or full-speed crater. */
	static final int LANDING_COST = 10, CRATER_COST = 30;
	/** Ticks of fall-damage protection after a hero landing or crater impact. */
	private static final int SAFE_FALL_TICKS = 15;
	/** Crater radius (blocks) from threshold impact speed to full gear 3 impact. */
	static final double CRATER_RADIUS_MIN = 5.0, CRATER_RADIUS_MAX = 11.0;

	/** Synced flight state on a player: {@code gear} (0..5), {@code cruising} (true for gear >= 1). Absent when on foot. */
	public record State(int gear, boolean cruising) {
		static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, State::gear,
			ByteBufCodecs.BOOL, State::cruising,
			State::new);
	}

	/** Synced to everyone so remote players draw the superman pose and banking while wreath-flying. Not saved. */
	public static final AttachmentType<State> STATE = AttachmentRegistry.create(JaymosPowers.id("wreath_flight"),
		builder -> builder.syncWith(State.CODEC, AttachmentSyncPredicate.all()));

	/** Client -> server: update wreath flight state ({@code gear < 0} stops flight). */
	public record Fly(int gear, boolean cruising) implements CustomPacketPayload {
		public static final Type<Fly> TYPE = new Type<>(JaymosPowers.id("wreath_fly"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Fly> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Fly::gear,
			ByteBufCodecs.BOOL, Fly::cruising,
			Fly::new);

		@Override
		public Type<Fly> type() {
			return TYPE;
		}
	}

	/** Client -> server: broke the sound barrier while flying. */
	public record Boom() implements CustomPacketPayload {
		public static final Type<Boom> TYPE = new Type<>(JaymosPowers.id("wreath_boom"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Boom> CODEC = StreamCodec.unit(new Boom());

		@Override
		public Type<Boom> type() {
			return TYPE;
		}
	}

	/** Client -> server: slammed into the ground at {@code speed} (b/t) at {@code at}. */
	public record Impact(float speed, Vec3 at) implements CustomPacketPayload {
		public static final Type<Impact> TYPE = new Type<>(JaymosPowers.id("wreath_impact"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Impact> CODEC = StreamCodec.composite(
			ByteBufCodecs.FLOAT, Impact::speed,
			Vec3.STREAM_CODEC, Impact::at,
			Impact::new);

		@Override
		public Type<Impact> type() {
			return TYPE;
		}
	}

	/** Per-player tick of the last sonic boom, and tick until fall damage is ignored after an impact. */
	private static final Map<UUID, Integer> LAST_BOOM = new HashMap<>();
	private static final Map<UUID, Integer> SAFE_FALL = new HashMap<>();

	private WreathFlight() {
	}

	static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Fly.TYPE, Fly.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Boom.TYPE, Boom.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Impact.TYPE, Impact.CODEC);

		ServerPlayNetworking.registerGlobalReceiver(Fly.TYPE, (payload, context) ->
			context.server().execute(() -> handleFly(context.player(), payload.gear(), payload.cruising())));
		ServerPlayNetworking.registerGlobalReceiver(Boom.TYPE, (payload, context) ->
			context.server().execute(() -> handleBoom(context.player())));
		ServerPlayNetworking.registerGlobalReceiver(Impact.TYPE, (payload, context) ->
			context.server().execute(() -> handleImpact(context.player(), payload.speed(), payload.at())));

		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (entity instanceof ServerPlayer player && source.is(DamageTypeTags.IS_FALL)) {
				if (flying(player)) {
					return false;
				}
				Integer until = SAFE_FALL.get(player.getUUID());
				if (until != null && player.level().getServer().getTickCount() <= until) {
					return false;
				}
			}
			return true;
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				forget(player);
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.getPlayer()));
	}

	static void clear() {
		LAST_BOOM.clear();
		SAFE_FALL.clear();
	}

	private static void forget(ServerPlayer player) {
		player.removeAttached(STATE);
		LAST_BOOM.remove(player.getUUID());
		SAFE_FALL.remove(player.getUUID());
	}

	/** Whether {@code player} is currently wreath-flying (either side). */
	public static boolean flying(Player player) {
		return player.getAttached(STATE) != null;
	}

	/** Whether {@code player} is cruising (gear >= 1) on a wreath (either side). */
	public static boolean cruising(Player player) {
		State state = player.getAttached(STATE);
		return state != null && state.cruising();
	}

	/** Current gear (0..5), or -1 if not wreath-flying. */
	public static int gear(Player player) {
		State state = player.getAttached(STATE);
		return state == null ? -1 : state.gear();
	}

	/** Highest gear allowed for {@code player} in their current dimension. */
	public static int maxGear(Player player) {
		return player.level().dimension() == SpaceFlight.DEEP_SPACE ? SPACE_MAX_GEAR : GROUND_MAX_GEAR;
	}

	/** Whether {@code player} may fly on a wreath right now (either side). */
	public static boolean eligible(Player player) {
		return WindFlight.canFly(player) && borne(player);
	}

	/** Whether {@code player} may take off on a wreath right now, from under water too (either side). */
	public static boolean mayTakeOff(Player player) {
		return WindFlight.canTakeOff(player) && borne(player);
	}

	/** Whether a charged wreath would hold {@code player} up. */
	private static boolean borne(Player player) {
		if (player.isFallFlying() || WreathHolds.is(player, WreathHolds.Kind.CRYSTAL)) {
			return false;
		}
		SigilWreath wreath = SigilWreaths.working(player);
		if (wreath == null) {
			return false;
		}
		return player.isCreative() || SigilWreaths.charge(SigilWreaths.worn(player, wreath)) > 0;
	}

	/** Server-side update from client packet or test: sets gear (0..maxGear), or stops flight when {@code gear < 0}. */
	static void handleFly(ServerPlayer player, int gear, boolean cruising) {
		if (gear < 0) {
			stop(player);
			return;
		}
		State was = player.getAttached(STATE);
		if (!(was == null ? mayTakeOff(player) : eligible(player))) {
			stop(player);
			return;
		}
		if (was == null) {
			com.jaymospowers.core.WaterTakeOff.begin(player);
		}
		int clamped = Mth.clamp(gear, 0, maxGear(player));
		boolean fast = clamped > 0 && cruising;
		if (was == null || was.gear != clamped || was.cruising != fast) {
			player.setAttached(STATE, new State(clamped, fast));
		}
		player.resetFallDistance();
	}

	/** Stops wreath flight for {@code player}. */
	static void stop(ServerPlayer player) {
		if (player.getAttached(STATE) != null) {
			player.removeAttached(STATE);
		}
	}

	/** Every server tick for each player: nothing while not wreath-flying. */
	static void tick(ServerPlayer player) {
		State state = player.getAttached(STATE);
		if (state == null) {
			return;
		}
		if (!eligible(player)) {
			stop(player);
			return;
		}
		int max = maxGear(player);
		if (state.gear > max) {
			state = new State(max, state.cruising && max > 0);
			player.setAttached(STATE, state);
		}
		player.resetFallDistance();
		ServerLevel level = player.level();
		int now = level.getServer().getTickCount();
		SigilWreath wreath = SigilWreaths.working(player);
		if (wreath == null) {
			stop(player);
			return;
		}
		if (now % DRAIN_EVERY == 0 && !player.isCreative()) {
			// hover drains half as often (every 40 ticks)
			if (state.gear > 0 || now % (DRAIN_EVERY * 2) == 0) {
				ItemStack stack = SigilWreaths.worn(player, wreath);
				int cost = Math.max(1, SigilWreaths.price(player, wreath, GEAR_DRAIN[Mth.clamp(state.gear, 0, GEAR_DRAIN.length - 1)]));
				SigilWreaths.addCharge(stack, -cost);
				if (SigilWreaths.charge(stack) == 0) {
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.sigil_wreath.low", stack.getHoverName()).withStyle(ChatFormatting.GRAY));
					stop(player);
					return;
				}
			}
		}
		// subtle element trail for bystanders while cruising fast
		if (state.cruising && state.gear >= 2 && now % 3 == 0) {
			Vec3 behind = player.position().add(0.0, 0.9, 0.0).subtract(player.getLookAngle().scale(1.2));
			level.sendParticles(MagicFx.wisp(wreath.color, 0.9F), behind.x, behind.y, behind.z, 1, 0.15, 0.15, 0.15, 0.01);
		}
	}

	/** Breaks the sound barrier: Wind's sonic boom, wreath-tinted ring, and screen shake for everyone nearby. */
	static boolean handleBoom(ServerPlayer player) {
		State state = player.getAttached(STATE);
		if (state == null || !state.cruising || state.gear < GROUND_MAX_GEAR) {
			return false;
		}
		ServerLevel level = player.level();
		// no sound barrier in the vacuum of deep space
		if (level.dimension() == SpaceFlight.DEEP_SPACE) {
			return false;
		}
		SigilWreath wreath = SigilWreaths.working(player);
		if (wreath == null) {
			return false;
		}
		int now = level.getServer().getTickCount();
		if (now - LAST_BOOM.getOrDefault(player.getUUID(), -1000) < BOOM_COOLDOWN) {
			return false;
		}
		LAST_BOOM.put(player.getUUID(), now);
		double x = player.getX(), y = player.getY() + 0.9, z = player.getZ();
		Vec3 at = new Vec3(x, y, z);
		level.sendParticles(ParticleTypes.SONIC_BOOM, x, y, z, 1, 0.0, 0.0, 0.0, 0.0);
		level.sendParticles(ParticleTypes.GUST_EMITTER_SMALL, x, y, z, 1, 0.0, 0.0, 0.0, 0.0);
		level.sendParticles(ColorParticleOption.create(ParticleTypes.FLASH, 0xFFFFFFFF), x, y, z, 1, 0.0, 0.0, 0.0, 0.0);
		MagicFx.ring(level, at, 4.5F, wreath.color);
		level.playSound(null, x, y, z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 1.6F, 0.7F);
		level.playSound(null, x, y, z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.7F, 0.55F);
		Shakes.heavy(player, at, 48.0, 1.8F);
		return true;
	}

	/**
	 * Hard landing or full-speed crash: ends flight, protects from fall damage, throws nearby foes back, and at full speed
	 * carves a crater via {@link GravityMeteorCrater} (leaving towns' and claimed land alone).
	 */
	static boolean handleImpact(ServerPlayer player, float reportedSpeed, Vec3 reportedAt) {
		State state = player.getAttached(STATE);
		if (state == null || !Float.isFinite(reportedSpeed)
			|| !Double.isFinite(reportedAt.x) || !Double.isFinite(reportedAt.y) || !Double.isFinite(reportedAt.z)) {
			return false;
		}
		SigilWreath wreath = SigilWreaths.working(player);
		stop(player);
		if (wreath == null || player.level().dimension() == SpaceFlight.DEEP_SPACE) {
			return false;
		}
		// clamp to the top speed of the gear they were actually in (atmospheric cap)
		double maxPossible = GEAR_SPEEDS[Math.min(Math.max(state.gear, 1), GROUND_MAX_GEAR)];
		double speed = Mth.clamp(reportedSpeed, 0.0, maxPossible);
		if (speed < LANDING_SPEED) {
			return false;
		}
		ServerLevel level = player.level();
		int now = level.getServer().getTickCount();
		SAFE_FALL.put(player.getUUID(), now + SAFE_FALL_TICKS);
		player.resetFallDistance();
		// keep the impact spot near the player so a forged packet can't crater far away
		Vec3 at = reportedAt.distanceToSqr(player.position()) <= 36.0 ? reportedAt : player.position();
		boolean crater = speed >= CRATER_SPEED;

		if (!player.isCreative()) {
			ItemStack stack = SigilWreaths.worn(player, wreath);
			int cost = SigilWreaths.price(player, wreath, crater ? CRATER_COST : LANDING_COST);
			SigilWreaths.addCharge(stack, -cost);
		}

		float strength = SigilWreaths.strength(player);
		double radius = crater ? 8.0 + (speed - CRATER_SPEED) * 2.0 : 4.5 + speed * 1.2;
		float damage = (float) Mth.clamp(speed * 2.5, 3.0, 10.0) * strength;
		double pushStrength = Mth.clamp(speed * 0.45, 0.6, 1.8) * strength;
		List<LivingEntity> foes = WreathWork.foes(level, player, at, radius);
		for (LivingEntity foe : foes) {
			double dist = Math.max(0.5, foe.position().distanceTo(at));
			double falloff = 1.0 - Mth.clamp(dist / radius, 0.0, 0.85);
			Vec3 away = WreathWork.away(at, foe, player.getLookAngle());
			WreathWork.push(foe, new Vec3(away.x * pushStrength * falloff, (0.35 + 0.25 * falloff) * strength, away.z * pushStrength * falloff));
			foe.hurtServer(level, WreathWork.magic(player), (float) (damage * (0.5 + 0.5 * falloff)));
		}

		MagicFx.ring(level, at.add(0.0, 0.2, 0.0), (float) radius, wreath.color);
		MagicFx.blast(level, at.add(0.0, 0.2, 0.0), (float) (radius * 0.65), wreath.color);
		WreathWork.sound(level, at, SoundEvents.MACE_SMASH_GROUND_HEAVY, crater ? 1.5F : 1.1F, crater ? 0.65F : 0.85F);

		if (crater) {
			float share = (float) Mth.clamp((speed - CRATER_SPEED) / Math.max(0.1, GEAR_SPEEDS[GROUND_MAX_GEAR] - CRATER_SPEED), 0.0, 1.0);
			double craterRadius = Mth.lerp(share, CRATER_RADIUS_MIN, CRATER_RADIUS_MAX);
			int fires = wreath == SigilWreath.WRATH ? (int) Math.round(craterRadius) : 0;
			GravityMeteorCrater.dig(level, player, at, craterRadius, fires, false);
			WreathWork.sound(level, at, SoundEvents.GENERIC_EXPLODE.value(), 1.4F, 0.6F);
			Shakes.heavy(player, at, 48.0, 2.2F);
		} else {
			Shakes.heavy(player, at, 24.0, 1.2F);
		}
		return true;
	}
}
