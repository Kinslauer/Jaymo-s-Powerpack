package com.jaymospowers.fight;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.aether.gear.ArmorAbilities;
import com.jaymospowers.alchemy.picks.MettleDraught;
import com.jaymospowers.api.Power;
import com.jaymospowers.baubles.artifacts.ArtifactBaubles;
import com.jaymospowers.baubles.artifacts.ArtifactEffects;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.HeavyBlood;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.jump.PowerJump;
import com.jaymospowers.power.darktide.DarktidePower;
import com.jaymospowers.power.gravity.GravityPower;
import com.jaymospowers.power.smoke.SmokePower;
import com.jaymospowers.power.web.KitchenCompat;
import com.jaymospowers.power.web.WebPower;
import com.jaymospowers.power.web.WebSymbiote;
import com.jaymospowers.power.web.WebSymbioteBond;
import com.jaymospowers.power.wind.WindPower;
import com.jaymospowers.power.xenoform.XenoformPower;
import com.jaymospowers.power.zfighter.ZFighterPower;
import com.jaymospowers.rig.Rig;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The air game on the new fight core (step 7, adapted from DH1120's Cleave, MIT: RisingMotion, AerialMotion and
 * PlungeMotion; Andy, 2026-12-25): works across all ten weapon {@link Style}s, with each piece behind its own switch in
 * {@code config/jaymospowers/fight.properties}:
 * <ul>
 * <li><b>Launch ({@code launch}):</b> Shift + attack on the ground. Open to everyone (no enchantment gating): launches
 * struck foes upward (as ragdolls when Kitchen is present). If the fighter has any kind of flight or double jump
 * ({@link #canFollow}), they rise with the launch on contact without overshooting past the foe and keep launched foes
 * spaced {@link #SPACING_MIN}–{@link #SPACING_MAX} blocks in front.</li>
 * <li><b>Air slash ({@code air_slash}):</b> click in mid-air (requires {@link #canFollow}). Cuts gravity to
 * {@link #AERIAL_GRAVITY} while swinging (eased back over {@link #AERIAL_EASE_TICKS} ticks) and incoming knockback to
 * {@link #AERIAL_KNOCKBACK}, and chains between {@link Style#aerial} and {@link Style#aerialCombo} to juggle airborne
 * foes with an apex hang ({@link #HANG_TICKS}).</li>
 * <li><b>Plunge ({@code plunge}):</b> Shift + attack in mid-air (requires {@link #canFollow}). Hangs for
 * {@link #PLUNGE_HANG} ticks, dives at {@link #PLUNGE_SPEED_MIN} to {@link #PLUNGE_SPEED_MAX} dragging foes in front
 * and everyone in the combo down, and lands in a {@link #PLUNGE_RADIUS}-block shockwave with +20% damage per block
 * fallen (up to +100%), a per-juggle bonus ({@link #SLAM_PER_JUGGLE}), ragdoll throws, and no fall damage when it lands
 * a hit.</li>
 * <li><b>Enemy step ({@code enemy_step}):</b> Jump in mid-air (requires {@link #canFollow}) within {@link #STEP_REACH}
 * of a {@link #STEPPABLE} foe in a combo kicks off it ({@link #STEP_LIFT}) and resets its juggle count and timer.</li>
 * </ul>
 */
public final class AirFight {
	/** Upward speed for Rising launch (blocks/tick) and tallest launchable body (blocks). */
	public static final double LAUNCH_SPEED = 0.82;
	static final double BIGGEST_LAUNCH = 2.6;
	/** Rising spacing band (blocks in front) and how long tracking lasts (ticks). */
	static final double SPACING_MIN = 2.4, SPACING_MAX = 3.0;
	static final int RISING_TRACK_TICKS = 11;

	/** Aerial slash gravity floor, ease-out duration (ticks), incoming knockback multiplier, and juggle tuning. */
	public static final double AERIAL_GRAVITY = 0.1;
	public static final int AERIAL_EASE_TICKS = 6;
	public static final double AERIAL_KNOCKBACK = 0.2;
	static final double JUGGLE_LIFT = 0.44, PLAYER_JUGGLE_BUOY = 0.22;
	static final int MAX_JUGGLES = 6;
	/** Apex hang duration for a launched/juggled foe (ticks), and attacker hold reach/fall cap. */
	public static final int HANG_TICKS = 10;
	/** Ticks after a launch or juggle before the apex hang may begin. */
	static final int HANG_DELAY = 3;
	/** The share of its speed along the ground a hauled foe keeps as it arrives. */
	static final double HAUL_STOP = 0.05;
	public static final double HOLD_REACH = 4.5, HOLD_FALL = 0.08;

	/** Plunge hang ticks, dive speed range (blocks/tick), capture cone, shockwave radius, per-juggle bonus, max duration. */
	public static final int PLUNGE_HANG = 11;
	public static final double PLUNGE_SPEED_MIN = -0.9, PLUNGE_SPEED_MAX = -1.2;
	static final double PLUNGE_CAPTURE_RANGE = 4.0, PLUNGE_CAPTURE_COS = 0.7071; // cos(45 deg)
	public static final double PLUNGE_RADIUS = 5.5;
	public static final float SLAM_PER_JUGGLE = 1.0F;
	static final int PLUNGE_MAX_TICKS = 80;
	/** How long a launched foe stays tracked for plunge drag and juggle tracking (ticks). */
	static final int LAUNCH_MEMORY_TICKS = 80;

	/** Enemy step reach, server slack, upward kick, and dip on the stepped foe. */
	public static final double STEP_REACH = 2.6, STEP_SLACK = 0.8, STEP_LIFT = 0.62, STEP_DIP = -0.18;

	private static final Identifier STEAMPUNK_LEGGINGS = Identifier.fromNamespaceAndPath("immersive_armors", "steampunk_leggings");

	/** Game time until the player's aerial gravity ease finishes (synced for client-side movement). */
	public static final AttachmentType<Long> AERIAL_UNTIL = AttachmentRegistry.create(JaymosPowers.id("fight_aerial_until"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	/** Game time the player started a plunge (synced for client-side hang/dive movement). */
	public static final AttachmentType<Long> PLUNGE_START = AttachmentRegistry.create(JaymosPowers.id("fight_plunge_start"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	/** Whether an airborne combo foe can be enemy-stepped right now (synced for EnemyStepClient). */
	public static final AttachmentType<Boolean> STEPPABLE = AttachmentRegistry.create(JaymosPowers.id("fight_steppable"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	/** Entity id of the attacker whose combo is holding this foe at the top of its arc (synced for client hang hold). */
	public static final AttachmentType<Integer> HANG_BY = AttachmentRegistry.create(JaymosPowers.id("fight_hang_by"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	/** Client to server: player enemy-stepped off {@code targetId}. */
	public record Step(int targetId) implements CustomPacketPayload {
		public static final Type<Step> TYPE = new Type<>(JaymosPowers.id("fight_enemy_step"));
		public static final StreamCodec<ByteBuf, Step> CODEC = ByteBufCodecs.VAR_INT.map(Step::new, Step::targetId);

		@Override
		public Type<Step> type() {
			return TYPE;
		}
	}

	private static final class LaunchTrack {
		UUID attacker;
		long startTick;
		boolean risingFollow;
		/** Ticks after {@link #startTick} before the apex hang may begin. */
		int hangDelay;
		int juggles;
		long hangUntil;

		LaunchTrack(UUID attacker, long startTick, boolean risingFollow) {
			this(attacker, startTick, risingFollow, HANG_DELAY);
		}

		LaunchTrack(UUID attacker, long startTick, boolean risingFollow, int hangDelay) {
			this.attacker = attacker;
			this.startTick = startTick;
			this.risingFollow = risingFollow;
			this.hangDelay = Math.max(HANG_DELAY, hangDelay);
		}

		/** Whether it is being hauled to a spot, where the hang should stop it. */
		boolean hauled() {
			return hangDelay > HANG_DELAY;
		}

		/** A hit, shot or step takes over from whatever launched it: the clock starts again, with no haul left to wait for. */
		void restart(UUID by, long now) {
			if (!attacker.equals(by)) {
				attacker = by;
				risingFollow = false;
			}
			startTick = now;
			hangDelay = HANG_DELAY;
		}
	}

	private static final class Dive {
		final ServerLevel level;
		long startTick;
		final double startY;
		final Map<LivingEntity, Integer> dragged;

		Dive(ServerLevel level, long startTick, double startY, Map<LivingEntity, Integer> dragged) {
			this.level = level;
			this.startTick = startTick;
			this.startY = startY;
			this.dragged = dragged;
		}
	}

	private static final Map<LivingEntity, LaunchTrack> LAUNCHED = new IdentityHashMap<>();
	private static final Map<UUID, Dive> DIVES = new HashMap<>();

	/** Listeners notified when a player lands a plunge shockwave (e.g. Arsenal Helm Breaker, Darktide Earth Shatter). */
	public static final java.util.List<java.util.function.Consumer<ServerPlayer>> PLUNGE_LANDED = new java.util.ArrayList<>();
	/** Listeners notified when a player performs an enemy step (e.g. Arsenal Rain Storm cancel, Footwork step reset). */
	public static final java.util.List<java.util.function.Consumer<ServerPlayer>> ENEMY_STEPPED = new java.util.ArrayList<>();

	private AirFight() {
	}

	public static void init() {
		if (!FightModules.AIR_COMBAT) {
			return;
		}
		PayloadTypeRegistry.serverboundPlay().register(Step.TYPE, Step.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Step.TYPE, (payload, context) -> enemyStep(context.player(), payload.targetId()));
		ServerTickEvents.END_SERVER_TICK.register(AirFight::tickAll);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> clear(handler.getPlayer()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			LAUNCHED.clear();
			DIVES.clear();
		});
	}

	/**
	 * Whether {@code player} has any kind of flight or double jump (Andy, 2026-12-25: rising launch is open to everyone,
	 * but air follow-ups require any kind of flight or double jump). Works on both sides.
	 */
	public static boolean canFollow(Player player) {
		if (player.getAbilities().mayfly || player.getItemBySlot(EquipmentSlot.CHEST).has(DataComponents.GLIDER)) {
			return true;
		}
		if (PowerJump.kindOf(player) != PowerJump.NONE || MettleDraught.active(player) || ArmorAbilities.gravitite(player)) {
			return true;
		}
		if (ArtifactBaubles.CLOUD_IN_A_BOTTLE != null && ArtifactEffects.wears(player, ArtifactBaubles.CLOUD_IN_A_BOTTLE)) {
			return true;
		}
		if (BuiltInRegistries.ITEM.getKey(player.getItemBySlot(EquipmentSlot.LEGS).getItem()).equals(STEAMPUNK_LEGGINGS)) {
			return true;
		}
		if (Rig.THRUSTERS != null && player.getItemBySlot(EquipmentSlot.FEET).is(Rig.THRUSTERS) || Rig.flying(player) || Rig.hovering(player)) {
			return true;
		}
		if (Boolean.TRUE.equals(KingdomsCompat.call("SorcererJump", "has", new Class<?>[] {Player.class}, false, player))) {
			return true;
		}
		if (HeavyBlood.is(player)) {
			return true;
		}
		if (WebSymbiote.isBonded(player) && !WebSymbioteBond.dormant(player)) {
			return true;
		}
		Power power = Powers.of(player);
		return power == WindPower.INSTANCE || power == ZFighterPower.INSTANCE || power == SmokePower.INSTANCE
			|| power == XenoformPower.INSTANCE || power == WebPower.INSTANCE || power == DarktidePower.INSTANCE
			|| power == GravityPower.INSTANCE;
	}

	/** Picks the air/rising move for a fresh press on {@code style}, or null to use {@code style}'s normal ground stroke. */
	static @Nullable Move pickPress(ServerPlayer player, Style style) {
		if (player.isInWater() || player.isPassenger()) {
			return null;
		}
		boolean crouch = player.isShiftKeyDown() || player.isCrouching();
		if (player.onGround()) {
			return crouch && FightModules.launchOn() ? style.rising : null;
		}
		if (!canFollow(player)) {
			return null;
		}
		if (crouch) {
			return FightModules.plungeOn() ? style.plunge : null;
		}
		return FightModules.airSlashOn() ? style.aerial : null;
	}

	/** Whether {@code move} is a plunge of {@code style}. */
	public static boolean isPlunge(Style style, @Nullable Move move) {
		return move == style.plunge;
	}

	/** Gravity multiplier for {@code player} during aerial slashes or plunge hang (both sides). */
	public static double gravityScale(Player player) {
		if (player.onGround() || player.isInWater() || player.isPassenger()) {
			return 1.0;
		}
		if (FightModules.plungeOn() && player.getAttached(PLUNGE_START) != null) {
			long age = player.level().getGameTime() - player.getAttached(PLUNGE_START);
			if (age < PLUNGE_HANG) {
				return 0.0;
			}
			return 1.0;
		}
		if (!FightModules.airSlashOn()) {
			return 1.0;
		}
		Long until = player.getAttached(AERIAL_UNTIL);
		if (until == null) {
			return 1.0;
		}
		long left = until - player.level().getGameTime();
		if (left <= 0) {
			return 1.0;
		}
		if (left >= AERIAL_EASE_TICKS) {
			return AERIAL_GRAVITY;
		}
		double t = 1.0 - left / (double) AERIAL_EASE_TICKS;
		return Mth.lerp(t, AERIAL_GRAVITY, 1.0);
	}

	/** Incoming knockback multiplier for {@code entity} while performing an aerial slash (both sides). */
	public static double knockbackScale(LivingEntity entity) {
		if (!FightModules.airSlashOn() || !(entity instanceof Player player) || player.onGround()) {
			return 1.0;
		}
		Long until = player.getAttached(AERIAL_UNTIL);
		return until != null && until > player.level().getGameTime() ? AERIAL_KNOCKBACK : 1.0;
	}

	/** Called when {@link Swing#begin(Move)} starts a move. */
	static void onBegin(Swing swing, Move move) {
		if (!(swing.owner instanceof ServerPlayer player)) {
			return;
		}
		long now = player.level().getGameTime();
		if (swing.style.isAerial(move)) {
			player.removeAttached(PLUNGE_START);
			DIVES.remove(player.getUUID());
			player.setAttached(AERIAL_UNTIL, now + move.duration() + AERIAL_EASE_TICKS);
		} else if (move == swing.style.plunge) {
			player.removeAttached(AERIAL_UNTIL);
			player.setAttached(PLUNGE_START, now);
			Map<LivingEntity, Integer> dragged = captureForPlunge(player);
			DIVES.put(player.getUUID(), new Dive(player.level(), now, player.getY(), dragged));
			setVelocity(player, Vec3.ZERO);
			swing.sound(SoundEvents.PLAYER_ATTACK_STRONG, 1.3F, 0.5F);
		} else {
			if (DIVES.remove(player.getUUID()) != null) {
				player.removeAttached(PLUNGE_START);
			}
		}
	}

	/** A stroke stops to wait, held: in the air it hangs there as long as it may. */
	static void onHold(Swing swing) {
		if (!swing.airborne || !(swing.owner instanceof ServerPlayer player)) {
			return;
		}
		long until = player.level().getGameTime() + Hold.AIR;
		if (swing.move == swing.style.plunge) {
			player.setAttached(PLUNGE_START, until); // (still to come: it hangs till then)
		} else {
			player.setAttached(AERIAL_UNTIL, until + swing.move.duration() + AERIAL_EASE_TICKS);
		}
	}

	/** ... and goes on, {@code held} ticks later. */
	static void onLetGo(Swing swing, int held) {
		if (!swing.airborne || !(swing.owner instanceof ServerPlayer player)) {
			return;
		}
		if (swing.move != swing.style.plunge) {
			player.setAttached(AERIAL_UNTIL, player.level().getGameTime() + swing.move.duration() - swing.elapsed() + AERIAL_EASE_TICKS);
			return;
		}
		Dive dive = DIVES.get(player.getUUID());
		if (dive != null) {
			dive.startTick += held <= Hold.TAP ? 0 : held;
			player.setAttached(PLUNGE_START, dive.startTick);
		}
	}

	/** Called when {@link Swing#stop()} clears a swing. */
	static void onStop(Swing swing) {
		if (!(swing.owner instanceof ServerPlayer player)) {
			return;
		}
		if (DIVES.remove(player.getUUID()) != null) {
			player.removeAttached(PLUNGE_START);
		}
	}

	/** Called by {@link BladeSweep} right after a blade hit deals damage to {@code target}. */
	static void onHit(Swing swing, LivingEntity target) {
		if (swing.move == null) {
			return;
		}
		if (swing.move == swing.style.rising && FightModules.launchOn()) {
			onRisingHit(swing, target);
		} else if (swing.style.isAerial(swing.move) && FightModules.airSlashOn()) {
			onAerialHit(swing, target);
		}
	}

	private static void onRisingHit(Swing swing, LivingEntity target) {
		if (!takesLaunch(target)) {
			return;
		}
		LivingEntity owner = swing.owner;
		boolean follow = owner instanceof Player player && canFollow(player);
		Vec3 up = new Vec3(0.0, LAUNCH_SPEED, 0.0);
		if (follow) {
			Vec3 gap = target.position().subtract(owner.position()).multiply(1.0, 0.0, 1.0);
			double distance = gap.length();
			if (distance > 1.0E-4) {
				double speed = Mth.clamp((Mth.clamp(distance, SPACING_MIN, SPACING_MAX) - distance) * 0.16, -0.25, 0.35);
				up = up.add(gap.scale(speed / distance));
			}
		}
		throwBody(target, up, false);
		if (owner.level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.CLOUD, target.getX(), target.getY() + 0.1, target.getZ(), 10, 0.3, 0.05, 0.3, 0.05);
			level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.2F, 1.2F);
			LAUNCHED.put(target, new LaunchTrack(owner.getUUID(), level.getGameTime(), follow));
			if (FightModules.enemyStepOn()) {
				target.setAttached(STEPPABLE, true);
			}
		}
		if (follow && !swing.lifted && owner instanceof ServerPlayer player) {
			swing.lifted = true;
			// Clamp horizontal carry so the uppercut rises alongside the foe instead of carrying you past it.
			Vec3 cur = player.getDeltaMovement();
			double horiz = Math.hypot(cur.x, cur.z);
			double scale = horiz > 0.18 ? 0.18 / horiz : 1.0;
			setVelocity(player, new Vec3(cur.x * scale, LAUNCH_SPEED, cur.z * scale));
			player.resetFallDistance();
			Shakes.send(player, 0.8F);
		}
	}

	private static void onAerialHit(Swing swing, LivingEntity target) {
		if (!takesLaunch(target)) {
			return;
		}
		LaunchTrack track = LAUNCHED.get(target);
		if (track == null && target.onGround()) {
			return;
		}
		if (track != null && track.juggles >= MAX_JUGGLES) {
			return;
		}
		if (track == null && swing.owner.level() instanceof ServerLevel level) {
			track = new LaunchTrack(swing.owner.getUUID(), level.getGameTime(), false);
			LAUNCHED.put(target, track);
		}
		if (track != null) {
			track.juggles++;
			track.hangUntil = 0;
			if (swing.owner.level() instanceof ServerLevel level) {
				track.restart(swing.owner.getUUID(), level.getGameTime());
			}
		}
		if (FightModules.enemyStepOn()) {
			target.setAttached(STEPPABLE, true);
		}
		target.removeAttached(HANG_BY);
		Vec3 tv = target.getDeltaMovement();
		throwBody(target, new Vec3(tv.x * 0.5, Math.max(tv.y, JUGGLE_LIFT), tv.z * 0.5), false);
		if (swing.owner instanceof ServerPlayer player && !player.onGround()) {
			Vec3 pv = player.getDeltaMovement();
			if (pv.y < PLAYER_JUGGLE_BUOY) {
				setVelocity(player, new Vec3(pv.x, PLAYER_JUGGLE_BUOY, pv.z));
			}
			player.resetFallDistance();
		}
	}

	/**
	 * Marks a foe launched by a power move (such as Web Lead's yank-up, mid-air pull, or Web Rising Drop Kick) as
	 * tracked in {@link AirFight} so Enemy Step, aerial juggles, apex hang, and Plunge Slam all chain smoothly off it.
	 */
	public static void markLaunched(ServerPlayer attacker, LivingEntity target) {
		markLaunched(attacker, target, HANG_DELAY);
	}

	/**
	 * Overload of {@link #markLaunched(ServerPlayer, LivingEntity)} that delays apex hang until {@code hangDelay} ticks
	 * after the launch (for ballistic hauls like {@code WebLead.yankToAir} that should finish arriving before hanging).
	 */
	public static void markLaunched(ServerPlayer attacker, LivingEntity target, int hangDelay) {
		if (!FightModules.AIR_COMBAT || !takesLaunch(target) || !(attacker.level() instanceof ServerLevel level)) {
			return;
		}
		long now = level.getGameTime();
		LaunchTrack existing = LAUNCHED.get(target);
		LaunchTrack fresh = new LaunchTrack(attacker.getUUID(), now, false, hangDelay);
		if (existing != null && existing.attacker.equals(attacker.getUUID())) {
			fresh.juggles = existing.juggles;
		}
		LAUNCHED.put(target, fresh);
		target.removeAttached(HANG_BY);
		if (FightModules.enemyStepOn()) {
			target.setAttached(STEPPABLE, true);
		}
	}

	/** A power's hit held {@code target} up in the air: its launch is {@code attacker}'s from here, its juggles still counted. */
	public static void heldUp(ServerPlayer attacker, LivingEntity target) {
		LaunchTrack track = LAUNCHED.get(target);
		int juggles = track == null ? 0 : track.juggles;
		markLaunched(attacker, target);
		LaunchTrack now = LAUNCHED.get(target);
		if (now != null) {
			now.juggles = juggles;
		}
	}

	/** Handles an enemy step packet (or direct test call) from {@code player} off {@code targetId}. */
	static boolean enemyStep(ServerPlayer player, int targetId) {
		if (!FightModules.enemyStepOn() || !canFollow(player) || player.onGround() || player.isInWater() || player.isPassenger()) {
			return false;
		}
		if (!(player.level().getEntity(targetId) instanceof LivingEntity foe) || foe == player || !foe.isAlive()) {
			return false;
		}
		if (!Boolean.TRUE.equals(foe.getAttached(STEPPABLE))) {
			return false;
		}
		if (!player.getBoundingBox().inflate(STEP_REACH + STEP_SLACK).intersects(foe.getBoundingBox())) {
			return false;
		}
		LaunchTrack track = LAUNCHED.get(foe);
		long now = player.level().getGameTime();
		if (track == null) {
			track = new LaunchTrack(player.getUUID(), now, false);
			LAUNCHED.put(foe, track);
		} else {
			track.juggles = 0;
			track.restart(track.attacker, now);
			track.hangUntil = 0;
		}
		foe.removeAttached(STEPPABLE);
		foe.removeAttached(HANG_BY);
		Vec3 fv = foe.getDeltaMovement();
		setAirVelocity(foe, new Vec3(fv.x * 0.5, Math.min(fv.y, STEP_DIP), fv.z * 0.5));
		player.resetFallDistance();
		ServerLevel level = player.level();
		level.sendParticles(ParticleTypes.CLOUD, foe.getX(), foe.getY() + foe.getBbHeight() * 0.7, foe.getZ(), 8, 0.25, 0.1, 0.25, 0.04);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.7F, 1.45F);
		for (var listener : ENEMY_STEPPED) {
			listener.accept(player);
		}
		return true;
	}

	/** Launches {@code target} upward into an air combo from a power move or finisher (e.g. Tide Fists 4th hit). */
	public static void launchFromHit(ServerPlayer player, LivingEntity target) {
		if (!takesLaunch(target)) {
			return;
		}
		LAUNCHED.remove(target); // (a finisher's launch opens a new combo: its juggles are counted afresh)
		markLaunched(player, target);
		Vec3 v = target.getDeltaMovement();
		throwBody(target, new Vec3(v.x * 0.4, LAUNCH_SPEED, v.z * 0.4), false);
		target.resetFallDistance();
	}

	/** Keeps an airborne foe juggled when struck by an Arsenal air shot. */
	public static void shotJuggle(ServerPlayer player, LivingEntity target) {
		if (!takesLaunch(target) || target.onGround()) {
			return;
		}
		// (with every air module off nothing ticks the tracks, so only the lift is given)
		if (FightModules.AIR_COMBAT) {
			long now = player.level().getGameTime();
			LaunchTrack track = LAUNCHED.get(target);
			if (track == null) {
				track = new LaunchTrack(player.getUUID(), now, false);
				LAUNCHED.put(target, track);
			} else {
				track.restart(player.getUUID(), now);
			}
			track.hangUntil = now + HANG_TICKS;
			if (FightModules.enemyStepOn()) {
				target.setAttached(STEPPABLE, true);
			}
			target.setAttached(HANG_BY, player.getId());
		}
		Vec3 v = target.getDeltaMovement();
		setAirVelocity(target, new Vec3(v.x * 0.5, Math.max(v.y, JUGGLE_LIFT * 0.55), v.z * 0.5));
		target.resetFallDistance();
	}

	/**
	 * Runs per-tick plunge physics for a plunging {@link Swing}. Returns {@code true} if the plunge ended (landed or
	 * cancelled) so {@link Swing#tick()} does not run normal stroke expiry.
	 */
	static boolean tickPlunge(Swing swing) {
		if (!(swing.owner instanceof ServerPlayer player)) {
			return false;
		}
		Dive dive = DIVES.get(player.getUUID());
		if (dive == null || !FightModules.plungeOn()) {
			DIVES.remove(player.getUUID());
			player.removeAttached(PLUNGE_START);
			swing.stop();
			return true;
		}
		long age = player.level().getGameTime() - dive.startTick;
		if (player.level() != dive.level || !player.isAlive() || player.isInWater() || player.isPassenger() || age >= PLUNGE_MAX_TICKS) {
			DIVES.remove(player.getUUID());
			player.removeAttached(PLUNGE_START);
			swing.stop();
			return true;
		}
		if (player.onGround()) {
			landed(player);
			return true;
		}
		if (age < PLUNGE_HANG || swing.holding) {
			setVelocity(player, Vec3.ZERO);
		} else {
			double frac = Mth.clamp((age - PLUNGE_HANG) / 8.0, 0.0, 1.0);
			double dy = Mth.lerp(frac, PLUNGE_SPEED_MIN, PLUNGE_SPEED_MAX);
			setVelocity(player, new Vec3(0.0, dy, 0.0));
			captureMore(player, dive.dragged);
			for (Iterator<LivingEntity> it = dive.dragged.keySet().iterator(); it.hasNext(); ) {
				LivingEntity foe = it.next();
				if (foe.isRemoved() || !foe.isAlive() || foe.level() != dive.level || foe.onGround()) {
					it.remove();
					continue;
				}
				Vec3 fv = foe.getDeltaMovement();
				setAirVelocity(foe, new Vec3(fv.x * 0.4, Math.min(fv.y, dy), fv.z * 0.4));
			}
		}
		return false;
	}

	/**
	 * Called when {@code player} hits the ground (from {@code AirFightFallMixin} in {@code Entity.checkFallDamage} or
	 * from {@link #tickPlunge}). Returns {@code true} if a plunge shockwave landed on at least one foe (negating fall
	 * damage).
	 */
	public static boolean landed(ServerPlayer player) {
		if (!FightModules.plungeOn()) {
			return false;
		}
		Dive dive = DIVES.remove(player.getUUID());
		if (dive == null) {
			return false;
		}
		player.removeAttached(PLUNGE_START);
		Swing swing = Swing.of(player);
		ServerLevel level = player.level();
		long age = level.getGameTime() - dive.startTick;
		if (level != dive.level || age < PLUNGE_HANG || swing != null && swing.holding || !player.isAlive() || player.isInWater() || player.isPassenger() || player.isSpectator()) {
			if (swing != null && swing.move == swing.style.plunge) {
				swing.stop();
			}
			return false;
		}
		float fallBonus = 1.0F + Mth.clamp((float) (dive.startY - player.getY()) * 0.2F, 0.0F, 1.0F);
		ItemStack weapon = swing != null && swing.style == Style.FIST ? Fists.weapon(player)
			: swing != null && !swing.weapon.isEmpty() ? swing.weapon : player.getMainHandItem();
		Move plungeMove = swing != null ? swing.style.plunge : Style.GREATSWORD.plunge;
		DamageSource source = player.damageSources().playerAttack(player);
		float base = (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE);
		AABB area = player.getBoundingBox().inflate(PLUNGE_RADIUS, 2.5, PLUNGE_RADIUS);
		float held = swing != null && swing.move == swing.style.plunge ? Hold.force(swing) : 1.0F;
		int hits = 0;
		for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, area, e -> BladeSweep.mayStrike(player, e))) {
			double dx = target.getX() - player.getX();
			double dz = target.getZ() - player.getZ();
			if (dx * dx + dz * dz > PLUNGE_RADIUS * PLUNGE_RADIUS) {
				continue;
			}
			LaunchTrack track = LAUNCHED.get(target);
			int juggles = Math.max(track != null ? track.juggles : 0, dive.dragged.getOrDefault(target, 0));
			float damage = EnchantmentHelper.modifyDamage(level, weapon, target, source, base) * plungeMove.damage() * fallBonus * held
				+ juggles * SLAM_PER_JUGGLE;
			if (!Float.isFinite(damage) || damage <= 0.0F) {
				continue;
			}
			float health = target.getHealth() + target.getAbsorptionAmount();
			target.hurtServer(level, source, damage);
			if (target.getHealth() + target.getAbsorptionAmount() < health) {
				hits++;
				player.setLastHurtMob(target);
				EnchantmentHelper.doPostAttackEffects(level, target, source);
				if (target.isAlive()) {
					double dist = Math.max(0.01, Math.hypot(dx, dz));
					Vec3 out = new Vec3(dx / dist * 0.45 * plungeMove.knockback(), 0.3, dz / dist * 0.45 * plungeMove.knockback());
					if (!throwBody(target, out, true)) {
						target.knockback(0.45 * plungeMove.knockback(), -dx / dist, -dz / dist, source, damage);
					}
				}
				clearTarget(target);
			}
		}
		if (hits > 0 && !weapon.isEmpty() && player.getMainHandItem() == weapon) {
			weapon.hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
		}
		level.sendParticles(ParticleTypes.EXPLOSION, player.getX(), player.getY() + 0.15, player.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
		level.sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 0.15, player.getZ(), 18, PLUNGE_RADIUS * 0.35, 0.15, PLUNGE_RADIUS * 0.35, 0.08);
		if (hits > 0) {
			level.sendParticles(ParticleTypes.CRIT, player.getX(), player.getY() + 0.4, player.getZ(), 16, 1.5, 0.3, 1.5, 0.25);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 1.0F, 0.9F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.0F, 0.65F);
		Shakes.send(player, hits > 0 ? 1.6F : 1.0F);
		if (hits > 0) {
			ServerPlayNetworking.send(player, new Swing.Landed(hits, plungeMove.damage() * fallBonus * held));
		}
		if (swing != null && swing.move == swing.style.plunge) {
			swing.recover(false);
		}
		for (var listener : PLUNGE_LANDED) {
			listener.accept(player);
		}
		return hits > 0;
	}

	private static void tickAll(MinecraftServer server) {
		if (LAUNCHED.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<LivingEntity, LaunchTrack>> it = LAUNCHED.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<LivingEntity, LaunchTrack> entry = it.next();
			LivingEntity target = entry.getKey();
			LaunchTrack track = entry.getValue();
			if (target.isRemoved() || !target.isAlive() || !(target.level() instanceof ServerLevel level)) {
				target.removeAttached(STEPPABLE);
				target.removeAttached(HANG_BY);
				it.remove();
				continue;
			}
			long now = level.getGameTime();
			long age = now - track.startTick;
			// (or somebody took hold of it: it's out of the air combo)
			if (age > LAUNCH_MEMORY_TICKS || KitchenCompat.heldLimp(target) || age > 4 && target.onGround() && target.getDeltaMovement().y <= 0.05) {
				target.removeAttached(STEPPABLE);
				target.removeAttached(HANG_BY);
				it.remove();
				continue;
			}
			ServerPlayer attacker = server.getPlayerList().getPlayer(track.attacker);
			// Apex hang: hold the foe briefly near the top of a launch or juggle so follow-ups and Enemy Steps connect cleanly.
			if (age >= track.hangDelay && !target.onGround()) {
				Vec3 v = target.getDeltaMovement();
				if (track.hangUntil == 0 && (track.hauled() || v.y <= 0.05)) {
					track.hangUntil = now + HANG_TICKS;
					if (track.hauled()) {
						// (it's where it was hauled to: stopped there, not left to sail on past)
						v = new Vec3(v.x * HAUL_STOP, Math.min(v.y, 0.1), v.z * HAUL_STOP);
					}
					if (attacker != null) {
						target.setAttached(HANG_BY, attacker.getId());
					}
				}
				if (track.hangUntil > now) {
					setAirVelocity(target, new Vec3(v.x * 0.85, Math.max(v.y, -0.02), v.z * 0.85));
					continue;
				} else if (track.hangUntil > 0) {
					target.removeAttached(HANG_BY);
				}
			}
			// Rising spacing: keep launched foes 2.4–3.0 blocks in front of the rising attacker (including Kitchen-ragdolled mobs).
			if (track.risingFollow && track.juggles == 0 && age < RISING_TRACK_TICKS) {
				if (attacker != null && attacker.level() == level && !attacker.onGround() && !target.onGround()
					&& target.distanceToSqr(attacker) < 25.0 && attacker.hasLineOfSight(target)) {
					Vec3 gap = target.position().subtract(attacker.position()).multiply(1.0, 0.0, 1.0);
					double distance = gap.length();
					if (distance > 1.0E-4) {
						Vec3 radial = gap.scale(1.0 / distance);
						Vec3 v = target.getDeltaMovement();
						double desired = Mth.clamp((Mth.clamp(distance, SPACING_MIN, SPACING_MAX) - distance) * 0.2, -0.25, 0.35);
						Vec3 adjusted = v.add(radial.scale((desired - radial.dot(v)) * 0.35));
						double heightError = attacker.getY() - target.getY();
						if (Math.abs(heightError) > 0.25) {
							adjusted = new Vec3(adjusted.x, adjusted.y + Mth.clamp(heightError * 0.12, -0.1, 0.15), adjusted.z);
						}
						setAirVelocity(target, adjusted);
					}
				}
			}
		}
	}

	private static Map<LivingEntity, Integer> captureForPlunge(ServerPlayer player) {
		Map<LivingEntity, Integer> foes = new IdentityHashMap<>();
		for (Map.Entry<LivingEntity, LaunchTrack> entry : LAUNCHED.entrySet()) {
			if (entry.getValue().attacker.equals(player.getUUID()) && entry.getKey().isAlive() && entry.getKey().level() == player.level()) {
				foes.put(entry.getKey(), entry.getValue().juggles);
			}
		}
		captureMore(player, foes);
		return foes;
	}

	private static void captureMore(ServerPlayer player, Map<LivingEntity, Integer> foes) {
		Vec3 forward = Vec3.directionFromRotation(0.0F, player.getYRot());
		AABB area = player.getBoundingBox().inflate(PLUNGE_CAPTURE_RANGE);
		for (LivingEntity target : player.level().getEntitiesOfClass(LivingEntity.class, area, e -> BladeSweep.mayStrike(player, e) && takesLaunch(e))) {
			if (foes.containsKey(target)) {
				continue;
			}
			Vec3 offset = target.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
			double dist = offset.length();
			if (dist <= PLUNGE_CAPTURE_RANGE && (dist < 0.5 || offset.scale(1.0 / dist).dot(forward) >= PLUNGE_CAPTURE_COS)) {
				LaunchTrack track = LAUNCHED.get(target);
				foes.put(target, track != null ? track.juggles : 0);
			}
		}
	}

	private static boolean takesLaunch(LivingEntity target) {
		return target.isAlive() && !target.isSpectator() && target.getBbHeight() <= BIGGEST_LAUNCH
			&& target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) < 1.0 && !KitchenCompat.heldLimp(target);
	}

	/** Launches or throws {@code target}, using Kitchen's ragdoll throw for mobs when available. */
	private static boolean throwBody(LivingEntity target, Vec3 velocity, boolean slam) {
		if (KitchenCompat.heldLimp(target)) {
			return true; // (in somebody's hold: it stays with them)
		}
		if (target instanceof Mob mob) {
			boolean limp = slam ? KitchenCompat.knockBackLimp(mob, velocity.x, velocity.y, velocity.z)
				: KitchenCompat.throwLimp(mob, velocity.x, velocity.y, velocity.z);
			if (limp) {
				return true;
			}
		}
		setVelocity(target, velocity);
		return false;
	}

	/**
	 * Sets an airborne foe's velocity, steering Kitchen's live ragdoll directly when the mob is limp.
	 * If a limp mob is gripped/hovering (or running against an older Kitchen without {@code setSpeed}), leaves it alone
	 * rather than falling back to {@link #setVelocity}, which would feed clamped shoves into {@code MobRagdolls.takeIn}.
	 */
	private static void setAirVelocity(LivingEntity entity, Vec3 velocity) {
		if (entity instanceof Mob mob && KitchenCompat.limpMob(mob)) {
			if (KitchenCompat.setLimpSpeed(mob, velocity.x, velocity.y, velocity.z)) {
				entity.needsSync = true;
				entity.syncVelocity = true;
			}
			return;
		}
		setVelocity(entity, velocity);
	}

	private static void setVelocity(LivingEntity entity, Vec3 velocity) {
		entity.setDeltaMovement(velocity);
		entity.needsSync = true;
		entity.syncVelocity = true;
	}

	private static void clearTarget(LivingEntity target) {
		LAUNCHED.remove(target);
		target.removeAttached(STEPPABLE);
		target.removeAttached(HANG_BY);
	}

	static void clear(ServerPlayer player) {
		DIVES.remove(player.getUUID());
		player.removeAttached(PLUNGE_START);
		player.removeAttached(AERIAL_UNTIL);
		for (Iterator<Map.Entry<LivingEntity, LaunchTrack>> it = LAUNCHED.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<LivingEntity, LaunchTrack> entry = it.next();
			if (entry.getValue().attacker.equals(player.getUUID())) {
				entry.getKey().removeAttached(STEPPABLE);
				entry.getKey().removeAttached(HANG_BY);
				it.remove();
			}
		}
	}
}
