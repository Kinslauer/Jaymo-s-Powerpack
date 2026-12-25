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
import com.jaymospowers.power.web.WebPower;
import com.jaymospowers.power.web.WebSymbiote;
import com.jaymospowers.power.web.WebSymbioteBond;
import com.jaymospowers.power.wind.WindPower;
import com.jaymospowers.power.xenoform.XenoformPower;
import com.jaymospowers.power.zfighter.ZFighterPower;
import com.jaymospowers.rig.Rig;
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
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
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
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Cleave's aerial combat on the new fight core (adapted from DH1120's Cleave, MIT: RisingMotion, AerialMotion and
 * PlungeMotion; Andy, 2026-12-25):
 * <ul>
 * <li><b>Rising (launch):</b> Shift + attack on the ground. Open to everyone (no enchantment gating): launches struck
 * foes upward. If the fighter has any kind of flight or double jump ({@link #canFollow}), they rise with the launch on
 * contact and keep launched foes spaced in front ({@link #SPACING_MIN}–{@link #SPACING_MAX} blocks).</li>
 * <li><b>Aerial slash:</b> click in mid-air (requires {@link #canFollow}). Cuts gravity to {@link #AERIAL_GRAVITY} while
 * swinging (easing back over {@link #AERIAL_EASE_TICKS} ticks) and incoming knockback to {@link #AERIAL_KNOCKBACK}, and
 * chains between {@link Move#GREATSWORD_AERIAL} and {@link Move#GREATSWORD_AERIAL_COMBO} to juggle airborne foes.</li>
 * <li><b>Plunge (slam):</b> Shift + attack in mid-air (requires {@link #canFollow}). Hangs for {@link #PLUNGE_HANG}
 * ticks, dives at {@link #PLUNGE_SPEED_MIN} to {@link #PLUNGE_SPEED_MAX} dragging foes in front and launched foes down,
 * and on landing deals a {@link #PLUNGE_RADIUS}-block shockwave with +20% damage per block fallen (up to +100%) and
 * spares the fighter fall damage when it lands a hit.</li>
 * </ul>
 * Controlled by {@link FightModules#AIR_COMBAT} in {@code config/jaymospowers/fight.properties}.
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

	/** Plunge hang ticks, dive speed range (blocks/tick), capture cone, shockwave radius, max duration. */
	public static final int PLUNGE_HANG = 11;
	public static final double PLUNGE_SPEED_MIN = -0.9, PLUNGE_SPEED_MAX = -1.2;
	static final double PLUNGE_CAPTURE_RANGE = 4.0, PLUNGE_CAPTURE_COS = 0.7071; // cos(45 deg)
	public static final double PLUNGE_RADIUS = 5.5;
	static final int PLUNGE_MAX_TICKS = 80;
	/** How long a launched foe stays tracked for plunge drag and juggle tracking (ticks). */
	static final int LAUNCH_MEMORY_TICKS = 80;

	private static final Identifier STEAMPUNK_LEGGINGS = Identifier.fromNamespaceAndPath("immersive_armors", "steampunk_leggings");

	/** Game time until the player's aerial gravity ease finishes (synced for client-side movement). */
	public static final AttachmentType<Long> AERIAL_UNTIL = AttachmentRegistry.create(JaymosPowers.id("fight_aerial_until"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	/** Game time the player started a plunge (synced for client-side hang/dive movement). */
	public static final AttachmentType<Long> PLUNGE_START = AttachmentRegistry.create(JaymosPowers.id("fight_plunge_start"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

	private static final class LaunchTrack {
		final UUID attacker;
		final long startTick;
		final boolean risingFollow;
		int juggles;

		LaunchTrack(UUID attacker, long startTick, boolean risingFollow) {
			this.attacker = attacker;
			this.startTick = startTick;
			this.risingFollow = risingFollow;
		}
	}

	private static final class Dive {
		final ServerLevel level;
		final long startTick;
		final double startY;
		final Set<LivingEntity> dragged;

		Dive(ServerLevel level, long startTick, double startY, Set<LivingEntity> dragged) {
			this.level = level;
			this.startTick = startTick;
			this.startY = startY;
			this.dragged = dragged;
		}
	}

	private static final Map<LivingEntity, LaunchTrack> LAUNCHED = new IdentityHashMap<>();
	private static final Map<UUID, Dive> DIVES = new HashMap<>();

	private AirFight() {
	}

	public static void init() {
		if (!FightModules.SWINGS || !FightModules.AIR_COMBAT) {
			return;
		}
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

	/** Picks the air/rising move for a fresh press, or null to let {@link Swing} use its normal ground stroke. */
	static @Nullable Move pickPress(ServerPlayer player) {
		if (!FightModules.AIR_COMBAT || player.isInWater() || player.isPassenger()) {
			return null;
		}
		boolean crouch = player.isShiftKeyDown() || player.isCrouching();
		if (player.onGround()) {
			return crouch ? Move.GREATSWORD_RISING : null;
		}
		if (!canFollow(player)) {
			return null;
		}
		return crouch ? Move.GREATSWORD_PLUNGE : Move.GREATSWORD_AERIAL;
	}

	/** Whether {@code move} is one of the air-slash strokes. */
	public static boolean isAerial(@Nullable Move move) {
		return move == Move.GREATSWORD_AERIAL || move == Move.GREATSWORD_AERIAL_COMBO;
	}

	/** Gravity multiplier for {@code player} during aerial slashes or plunge hang (both sides). */
	public static double gravityScale(Player player) {
		if (!FightModules.AIR_COMBAT || player.onGround() || player.isInWater() || player.isPassenger()) {
			return 1.0;
		}
		if (player.getAttached(PLUNGE_START) != null) {
			long age = player.level().getGameTime() - player.getAttached(PLUNGE_START);
			if (age >= 0 && age < PLUNGE_HANG) {
				return 0.0;
			}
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
		if (!FightModules.AIR_COMBAT || !(entity instanceof Player player) || player.onGround()) {
			return 1.0;
		}
		Long until = player.getAttached(AERIAL_UNTIL);
		return until != null && until > player.level().getGameTime() ? AERIAL_KNOCKBACK : 1.0;
	}

	/** Called when {@link Swing#begin(Move)} starts a move. */
	static void onBegin(Swing swing, Move move) {
		if (!FightModules.AIR_COMBAT || !(swing.owner instanceof ServerPlayer player)) {
			return;
		}
		long now = player.level().getGameTime();
		if (isAerial(move)) {
			player.removeAttached(PLUNGE_START);
			DIVES.remove(player.getUUID());
			player.setAttached(AERIAL_UNTIL, now + move.duration + AERIAL_EASE_TICKS);
		} else if (move == Move.GREATSWORD_PLUNGE) {
			player.removeAttached(AERIAL_UNTIL);
			player.setAttached(PLUNGE_START, now);
			Set<LivingEntity> dragged = captureForPlunge(player);
			DIVES.put(player.getUUID(), new Dive(player.level(), now, player.getY(), dragged));
			setVelocity(player, Vec3.ZERO);
			swing.sound(SoundEvents.PLAYER_ATTACK_STRONG, 1.3F, 0.5F);
		} else {
			if (DIVES.remove(player.getUUID()) != null) {
				player.removeAttached(PLUNGE_START);
			}
		}
	}

	/** Called when {@link Swing#stop()} or recovery clears a swing. */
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
		if (!FightModules.AIR_COMBAT || swing.move == null) {
			return;
		}
		if (swing.move == Move.GREATSWORD_RISING) {
			onRisingHit(swing, target);
		} else if (isAerial(swing.move)) {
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
		setVelocity(target, up);
		if (owner.level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.CLOUD, target.getX(), target.getY() + 0.1, target.getZ(), 10, 0.3, 0.05, 0.3, 0.05);
			level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.2F, 1.2F);
			LAUNCHED.put(target, new LaunchTrack(owner.getUUID(), level.getGameTime(), follow));
		}
		if (follow && !swing.lifted && owner instanceof ServerPlayer player) {
			swing.lifted = true;
			setVelocity(player, new Vec3(player.getDeltaMovement().x * 0.4, LAUNCH_SPEED, player.getDeltaMovement().z * 0.4));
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
		}
		Vec3 tv = target.getDeltaMovement();
		setVelocity(target, new Vec3(tv.x * 0.5, Math.max(tv.y, JUGGLE_LIFT), tv.z * 0.5));
		if (swing.owner instanceof ServerPlayer player && !player.onGround()) {
			Vec3 pv = player.getDeltaMovement();
			if (pv.y < PLAYER_JUGGLE_BUOY) {
				setVelocity(player, new Vec3(pv.x, PLAYER_JUGGLE_BUOY, pv.z));
			}
			player.resetFallDistance();
		}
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
		if (dive == null) {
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
		if (age < PLUNGE_HANG) {
			setVelocity(player, Vec3.ZERO);
		} else {
			double frac = Mth.clamp((age - PLUNGE_HANG) / 8.0, 0.0, 1.0);
			double dy = Mth.lerp(frac, PLUNGE_SPEED_MIN, PLUNGE_SPEED_MAX);
			setVelocity(player, new Vec3(0.0, dy, 0.0));
			// Drag captured foes and any foes in front downward with the plunge.
			captureMore(player, dive.dragged);
			for (Iterator<LivingEntity> it = dive.dragged.iterator(); it.hasNext(); ) {
				LivingEntity foe = it.next();
				if (foe.isRemoved() || !foe.isAlive() || foe.level() != dive.level || foe.onGround()) {
					it.remove();
					continue;
				}
				Vec3 fv = foe.getDeltaMovement();
				setVelocity(foe, new Vec3(fv.x * 0.4, Math.min(fv.y, dy), fv.z * 0.4));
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
		if (!FightModules.AIR_COMBAT) {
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
		if (level != dive.level || age < PLUNGE_HANG || !player.isAlive() || player.isInWater() || player.isPassenger() || player.isSpectator()) {
			if (swing != null && swing.move == Move.GREATSWORD_PLUNGE) {
				swing.stop();
			}
			return false;
		}
		float fallBonus = 1.0F + Mth.clamp((float) (dive.startY - player.getY()) * 0.2F, 0.0F, 1.0F);
		ItemStack weapon = swing != null && !swing.weapon.isEmpty() ? swing.weapon : player.getMainHandItem();
		DamageSource source = player.damageSources().playerAttack(player);
		float base = (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE);
		AABB area = player.getBoundingBox().inflate(PLUNGE_RADIUS, 2.5, PLUNGE_RADIUS);
		int hits = 0;
		for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, area, e -> BladeSweep.mayStrike(player, e))) {
			double dx = target.getX() - player.getX();
			double dz = target.getZ() - player.getZ();
			if (dx * dx + dz * dz > PLUNGE_RADIUS * PLUNGE_RADIUS) {
				continue;
			}
			float damage = EnchantmentHelper.modifyDamage(level, weapon, target, source, base) * Move.GREATSWORD_PLUNGE.damage * fallBonus;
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
					target.knockback(0.45 * Move.GREATSWORD_PLUNGE.knockback, -dx / dist, -dz / dist, source, damage);
				}
				LAUNCHED.remove(target);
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
			ServerPlayNetworking.send(player, new Swing.Landed(hits, Move.GREATSWORD_PLUNGE.damage * fallBonus));
		}
		if (swing != null && swing.move == Move.GREATSWORD_PLUNGE) {
			swing.recover(false);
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
				it.remove();
				continue;
			}
			long age = level.getGameTime() - track.startTick;
			if (age > LAUNCH_MEMORY_TICKS || age > 3 && target.onGround()) {
				it.remove();
				continue;
			}
			// Rising spacing: keep launched foes 2.4–3.0 blocks in front of the rising attacker.
			if (track.risingFollow && track.juggles == 0 && age < RISING_TRACK_TICKS) {
				ServerPlayer attacker = server.getPlayerList().getPlayer(track.attacker);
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
						setVelocity(target, adjusted);
					}
				}
			}
		}
	}

	private static Set<LivingEntity> captureForPlunge(ServerPlayer player) {
		Set<LivingEntity> foes = new HashSet<>();
		for (Map.Entry<LivingEntity, LaunchTrack> entry : LAUNCHED.entrySet()) {
			if (entry.getValue().attacker.equals(player.getUUID()) && entry.getKey().isAlive() && entry.getKey().level() == player.level()) {
				foes.add(entry.getKey());
			}
		}
		captureMore(player, foes);
		return foes;
	}

	private static void captureMore(ServerPlayer player, Set<LivingEntity> foes) {
		Vec3 forward = Vec3.directionFromRotation(0.0F, player.getYRot());
		AABB area = player.getBoundingBox().inflate(PLUNGE_CAPTURE_RANGE);
		for (LivingEntity target : player.level().getEntitiesOfClass(LivingEntity.class, area, e -> BladeSweep.mayStrike(player, e) && takesLaunch(e))) {
			if (foes.contains(target)) {
				continue;
			}
			Vec3 offset = target.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
			double dist = offset.length();
			if (dist <= PLUNGE_CAPTURE_RANGE && (dist < 0.5 || offset.scale(1.0 / dist).dot(forward) >= PLUNGE_CAPTURE_COS)) {
				foes.add(target);
			}
		}
	}

	private static boolean takesLaunch(LivingEntity target) {
		return target.isAlive() && !target.isSpectator() && target.getBbHeight() <= BIGGEST_LAUNCH
			&& target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) < 1.0;
	}

	private static void setVelocity(LivingEntity entity, Vec3 velocity) {
		entity.setDeltaMovement(velocity);
		entity.needsSync = true;
		entity.syncVelocity = true;
	}

	private static void clear(ServerPlayer player) {
		DIVES.remove(player.getUUID());
		player.removeAttached(PLUNGE_START);
		player.removeAttached(AERIAL_UNTIL);
		LAUNCHED.values().removeIf(t -> t.attacker.equals(player.getUUID()));
	}
}
