package com.jaymospowers.power.arsenal;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.armory.GunBlast;
import com.jaymospowers.armory.LeadShot;
import com.jaymospowers.armory.OldGuns;
import com.jaymospowers.armory.TaczFlintlocks;
import com.jaymospowers.armory.TaczGuns;
import com.jaymospowers.combat.Flourish;
import com.jaymospowers.core.Fate;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Mortality;
import com.jaymospowers.fight.AirFight;
import com.jaymospowers.fight.Dodge;
import com.jaymospowers.stamina.Feathers;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Arsenal Far stance gun moves:
 * <ul>
 * <li><b>Rain Storm</b>: hold F in mid-air with guns in Far to flip upside-down, spin, and pour shots onto foes below
 * while drifting slowly. Cancelled by releasing F, landing, enemy step, jumping, or swapping stance.</li>
 * <li><b>Honeycomb</b>: 5+ rapid shots on the same target cross the pistols for rapid fire that pins small foes.</li>
 * <li><b>Twosome Time</b>: off-hand pistol automatically targets the next nearest hostile while you aim at your own.</li>
 * <li><b>Fireworks</b>: shooting during a side/back dodge spins 360° and blasts everyone close away.</li>
 * <li><b>Gun Stinger</b>: shooting out of a forward dash slides in and fires point-blank (scaled by weapon weight).</li>
 * </ul>
 */
public final class ArsenalFarMoves {
	public static final int NONE = 0, RAIN_STORM = 1, HONEYCOMB = 2, FIREWORKS = 3;

	/** Synced pose state for 1st and 3rd person animation. */
	public static final AttachmentType<Integer> POSE = AttachmentRegistry.create(JaymosPowers.id("arsenal_far_pose"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	private static final int DODGE_WINDOW = 12;
	private static final int RAIN_EVERY = 3;
	private static final double RAIN_FALL = -0.07;
	/**
	 * Honeycomb's quick shots: this many on one foe, the first to the last within this many ticks. A flintlock fires once a second,
	 * so both hands fired as fast as they go get there (the fifth on the 40th tick) and one alone doesn't (the 80th).
	 */
	private static final int HONEYCOMB_HITS = 5, HONEYCOMB_WITHIN = 70, HONEYCOMB_DURATION = 30;
	private static final double TWOSOME_RANGE = 18.0;
	private static final double FIREWORKS_RADIUS = 4.5;
	private static final double STINGER_SLIDE = 4.8;

	private static final class DodgeWindow {
		long until;
		boolean forward;
		Vec3 dir = Vec3.ZERO;
	}

	private static final class Streak {
		int targetId;
		/** When the last few shots at them were, the oldest first. */
		final java.util.ArrayDeque<Long> shots = new java.util.ArrayDeque<>();
		long honeycombUntil;
		int fireTick;
	}

	private static final Map<UUID, DodgeWindow> DODGES = new HashMap<>();
	private static final Map<UUID, Streak> STREAKS = new HashMap<>();
	private static final Map<UUID, Long> RAINING = new HashMap<>();
	private static final Map<UUID, Long> FIREWORKS_UNTIL = new HashMap<>();

	private ArsenalFarMoves() {
	}

	static void init() {
		Dodge.onDodge((player, dir) -> {
			if (!ArsenalFar.far(player)) {
				return;
			}
			Vec3 look = Vec3.directionFromRotation(0.0F, player.getYRot());
			DodgeWindow w = DODGES.computeIfAbsent(player.getUUID(), id -> new DodgeWindow());
			w.until = player.level().getGameTime() + DODGE_WINDOW;
			w.forward = dir.dot(look) >= 0.45;
			w.dir = dir;
		});
		AirFight.ENEMY_STEPPED.add(ArsenalFarMoves::cancelRainStorm);
		ServerTickEvents.END_SERVER_TICK.register(ArsenalFarMoves::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.player));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			DODGES.clear();
			STREAKS.clear();
			RAINING.clear();
			FIREWORKS_UNTIL.clear();
		});
	}

	public static int pose(Player player) {
		Integer p = player.getAttached(POSE);
		return p == null ? NONE : p;
	}

	public static boolean raining(Player player) {
		return pose(player) == RAIN_STORM;
	}

	/** Starts Rain Storm when F is pressed in mid-air in Far stance with guns. Returns true if taken. */
	static boolean tryStartRainStorm(ServerPlayer player) {
		if (!ArsenalFar.far(player) || player.onGround() || player.isInWater() || player.isPassenger() || player.isShiftKeyDown()) {
			return false;
		}
		if (!hasGun(player.getMainHandItem()) && !hasGun(player.getOffhandItem())) {
			return false;
		}
		long now = player.level().getGameTime();
		RAINING.put(player.getUUID(), now);
		player.setAttached(POSE, RAIN_STORM);
		com.jaymospowers.combat.MoveView.show(player, 20);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.5F, 1.6F);
		return true;
	}

	/** Ends Rain Storm immediately (release F, land, enemy step, jump, or stance swap). */
	public static void cancelRainStorm(ServerPlayer player) {
		if (RAINING.remove(player.getUUID()) != null && pose(player) == RAIN_STORM) {
			player.removeAttached(POSE);
		}
	}

	static void forget(ServerPlayer player) {
		UUID id = player.getUUID();
		DODGES.remove(id);
		STREAKS.remove(id);
		RAINING.remove(id);
		FIREWORKS_UNTIL.remove(id);
		player.removeAttached(POSE);
	}

	private static boolean hasGun(ItemStack stack) {
		return ArsenalFlintlock.isFlintlock(stack) || OldGuns.is(stack);
	}

	/**
	 * Called whenever an Arsenal player fires a firearm in Far stance (void gun or regular firearm).
	 * Triggers Gun Stinger (forward dodge), Fireworks (side/back dodge), Twosome Time (dual pistols), and Honeycomb tracking.
	 */
	public static void onShot(ServerPlayer player, InteractionHand hand, ItemStack weapon) {
		if (!ArsenalFar.far(player)) {
			return;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		float weight = ArsenalFlintlock.weight(weapon);

		// 1. Dodge-triggered moves: Gun Stinger (forward) or Fireworks (side/back)
		DodgeWindow dodge = DODGES.remove(player.getUUID());
		if (dodge != null && now <= dodge.until) {
			if (dodge.forward) {
				gunStinger(level, player, weight);
			} else {
				fireworks(level, player, weight);
			}
			return;
		}

		// 2. Twosome Time: off-hand shoots a second hostile target automatically when dual-wielding
		if (hand == InteractionHand.MAIN_HAND && hasGun(player.getOffhandItem()) && canFireOffhand(player, player.getOffhandItem())) {
			LivingEntity primary = aimedTarget(player, TWOSOME_RANGE);
			LivingEntity second = nearestOtherHostile(player, primary);
			if (second != null) {
				fireAt(level, player, second, ArsenalFlintlock.DAMAGE * 0.85F, 0.7F, InteractionHand.OFF_HAND);
				Flourish.note(player, "arsenal:twosome", 6);
			}
		}

		// 3. Honeycomb rapid-fire tracking on aimed target
		LivingEntity aimed = aimedTarget(player, 24.0);
		if (aimed != null) {
			Streak streak = STREAKS.computeIfAbsent(player.getUUID(), id -> new Streak());
			if (streak.targetId != aimed.getId()) {
				streak.targetId = aimed.getId();
				streak.shots.clear();
			}
			streak.shots.add(now);
			while (now - streak.shots.peek() > HONEYCOMB_WITHIN) {
				streak.shots.remove();
			}
			if (streak.shots.size() >= HONEYCOMB_HITS && streak.honeycombUntil < now) {
				streak.shots.clear();
				streak.honeycombUntil = now + HONEYCOMB_DURATION;
				streak.fireTick = 0;
				player.setAttached(POSE, HONEYCOMB);
				Flourish.note(player, "arsenal:honeycomb", 10);
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CROSSBOW_QUICK_CHARGE_3.value(), SoundSource.PLAYERS, 0.8F, 1.5F);
			}
		}
	}

	private static boolean canFireOffhand(ServerPlayer player, ItemStack off) {
		if (ArsenalFlintlock.isVoidGun(off)) {
			return true;
		}
		// Regular firearm must be loaded (must reload everything except void guns)
		return OldGuns.loaded(off);
	}

	private static void gunStinger(ServerLevel level, ServerPlayer player, float weight) {
		Vec3 look = Vec3.directionFromRotation(0.0F, player.getYRot());
		Vec3 slide = look.scale(0.85 * Math.min(1.3, 0.9 + weight * 0.2));
		player.setDeltaMovement(slide.x, Math.max(0.0, player.getDeltaMovement().y), slide.z);
		player.syncVelocity = true;
		player.connection.send(new ClientboundSetEntityMotionPacket(player));

		Vec3 eye = player.getEyePosition();
		AABB box = player.getBoundingBox().expandTowards(look.scale(STINGER_SLIDE)).inflate(1.2);
		float damage = ArsenalFlintlock.DAMAGE * (1.1F + 0.45F * weight) * (Fate.isCorrupted(player) ? ArsenalVoid.DAMAGE_MULTIPLIER : 1.0F);
		double knock = 1.0 + 0.7 * weight;
		int hits = 0;
		for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box, e -> validTarget(player, e))) {
			target.hurtServer(level, player.damageSources().playerAttack(player), damage);
			target.push(look.x * knock, 0.3 + 0.1 * weight, look.z * knock);
			target.needsSync = true;
			hits++;
		}
		Vec3 muzzle = eye.add(look.scale(1.4));
		int color = ArsenalVoid.isVoid(player) ? ArsenalLeaning.VOID_COLOR : ArsenalLeaning.PORTAL_COLOR;
		MagicFx.blast(level, muzzle, 1.2F + weight * 0.4F, color);
		MagicFx.ring(level, muzzle, look, 1.1F + weight * 0.3F, color, 8);
		level.playSound(null, muzzle.x, muzzle.y, muzzle.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.85F, 1.5F - weight * 0.2F);
		Shakes.send(player, 0.6F + weight * 0.25F, muzzle);
		if (hits > 0) {
			Flourish.note(player, "arsenal:gun_stinger", 12);
		}
	}

	private static void fireworks(ServerLevel level, ServerPlayer player, float weight) {
		long now = level.getGameTime();
		FIREWORKS_UNTIL.put(player.getUUID(), now + 10);
		player.setAttached(POSE, FIREWORKS);
		Vec3 center = player.position().add(0.0, player.getBbHeight() * 0.55, 0.0);
		int color = ArsenalVoid.isVoid(player) ? ArsenalLeaning.VOID_COLOR : ArsenalLeaning.PORTAL_COLOR;
		float damage = ArsenalFlintlock.DAMAGE * (0.85F + 0.35F * weight) * (Fate.isCorrupted(player) ? ArsenalVoid.DAMAGE_MULTIPLIER : 1.0F);
		double knock = 0.9 + 0.55 * weight;

		for (int i = 0; i < 8; i++) {
			double a = i * Math.PI * 0.25;
			Vec3 dir = new Vec3(Math.cos(a), 0.05, Math.sin(a));
			MagicFx.stroke(level, center, center.add(dir.scale(FIREWORKS_RADIUS)), 0.14F, color);
		}
		MagicFx.ring(level, center, null, (float) FIREWORKS_RADIUS * 0.75F, color, 10);
		int hits = 0;
		for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(FIREWORKS_RADIUS), e -> validTarget(player, e))) {
			Vec3 away = target.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
			if (away.lengthSqr() > FIREWORKS_RADIUS * FIREWORKS_RADIUS) {
				continue;
			}
			away = away.lengthSqr() < 1.0E-4 ? player.getLookAngle() : away.normalize();
			target.hurtServer(level, player.damageSources().playerAttack(player), damage);
			target.push(away.x * knock, 0.35, away.z * knock);
			target.needsSync = true;
			hits++;
		}
		level.playSound(null, center.x, center.y, center.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.9F, 1.7F);
		level.playSound(null, center.x, center.y, center.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.9F, 1.3F);
		Shakes.send(player, 0.7F, center);
		if (hits > 0) {
			Flourish.note(player, "arsenal:fireworks", 12);
		}
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			UUID id = player.getUUID();
			ServerLevel level = player.level();
			long now = level.getGameTime();

			// Fireworks pose expiry
			Long fw = FIREWORKS_UNTIL.get(id);
			if (fw != null && now >= fw) {
				FIREWORKS_UNTIL.remove(id);
				if (pose(player) == FIREWORKS) {
					player.removeAttached(POSE);
				}
			}

			// Rain Storm tick
			Long rainStart = RAINING.get(id);
			if (rainStart != null) {
				// Cancel on landing, stance swap, jump input, water, or death
				boolean jumped = player.getLastClientInput().jump() && now - rainStart > 4;
				if (!player.isAlive() || player.onGround() || player.isInWater() || !ArsenalFar.far(player) || jumped) {
					cancelRainStorm(player);
					if (jumped) {
						Vec3 v = player.getDeltaMovement();
						player.setDeltaMovement(v.x, Math.max(v.y, 0.45), v.z);
						player.syncVelocity = true;
						player.connection.send(new ClientboundSetEntityMotionPacket(player));
					}
				} else {
					Vec3 v = player.getDeltaMovement();
					if (v.y < RAIN_FALL) {
						player.setDeltaMovement(v.x, RAIN_FALL, v.z);
						player.syncVelocity = true;
						player.connection.send(new ClientboundSetEntityMotionPacket(player));
					}
					player.resetFallDistance();
					if ((now - rainStart) % RAIN_EVERY == 0) {
						rainVolley(level, player);
					}
				}
			}

			// Honeycomb tick
			Streak streak = STREAKS.get(id);
			if (streak != null && streak.honeycombUntil > 0) {
				if (now >= streak.honeycombUntil || !player.isAlive() || !ArsenalFar.far(player)) {
					streak.honeycombUntil = 0;
					streak.shots.clear();
					if (pose(player) == HONEYCOMB) {
						player.removeAttached(POSE);
					}
				} else {
					streak.fireTick++;
					if (streak.fireTick % 3 == 0) {
						if (streak.fireTick % 6 == 0 && !Feathers.spend(player, 1)) {
							streak.honeycombUntil = 0;
							if (pose(player) == HONEYCOMB) {
								player.removeAttached(POSE);
							}
						} else if (level.getEntity(streak.targetId) instanceof LivingEntity target && target.isAlive()
							&& target.distanceToSqr(player) <= 24.0 * 24.0) {
							fireAt(level, player, target, ArsenalFlintlock.DAMAGE * 0.55F, 0.15F,
								(streak.fireTick / 3) % 2 == 0 ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND);
							if (target.getBbWidth() < 1.5F && !Mortality.boss(target)) {
								target.setDeltaMovement(target.getDeltaMovement().scale(0.15));
								target.needsSync = true;
							}
						}
					}
				}
			}
		}
	}

	private static void rainVolley(ServerLevel level, ServerPlayer player) {
		ItemStack main = player.getMainHandItem();
		ItemStack off = player.getOffhandItem();
		boolean voidGun = ArsenalFlintlock.isVoidGun(main) || ArsenalFlintlock.isVoidGun(off);
		if (!voidGun && !OldGuns.loaded(main) && !OldGuns.loaded(off)) {
			cancelRainStorm(player);
			return;
		}
		int color = ArsenalVoid.isVoid(player) ? ArsenalLeaning.VOID_COLOR : ArsenalLeaning.PORTAL_COLOR;
		float damage = ArsenalFlintlock.DAMAGE * 0.6F * (Fate.isCorrupted(player) ? ArsenalVoid.DAMAGE_MULTIPLIER : 1.0F);
		Vec3 base = player.position().add(0.0, 0.3, 0.0);
		List<LivingEntity> below = level.getEntitiesOfClass(LivingEntity.class,
			new AABB(player.getX() - 5.5, player.getY() - 12.0, player.getZ() - 5.5, player.getX() + 5.5, player.getY() + 0.5, player.getZ() + 5.5),
			e -> validTarget(player, e));
		var rng = level.getRandom();
		for (int s = 0; s < 2; s++) {
			Vec3 targetPos;
			if (!below.isEmpty()) {
				LivingEntity foe = below.get(rng.nextInt(below.size()));
				targetPos = foe.getBoundingBox().getCenter();
				foe.damageCooldownTime = 0;
				foe.hurtServer(level, player.damageSources().playerAttack(player), damage);
				if (!foe.onGround()) {
					AirFight.shotJuggle(player, foe);
				}
			} else {
				double a = rng.nextDouble() * Math.PI * 2.0;
				double r = 0.5 + rng.nextDouble() * 4.0;
				targetPos = base.add(Math.cos(a) * r, -6.0, Math.sin(a) * r);
			}
			MagicFx.stroke(level, base, targetPos, 0.1F, color);
		}
		level.sendParticles(MagicFx.mote(color, 0.7F), base.x, base.y, base.z, 3, 0.4, 0.1, 0.4, 0.04);
		level.playSound(null, base.x, base.y, base.z, SoundEvents.CROSSBOW_SHOOT, SoundSource.PLAYERS, 0.55F, 1.5F + rng.nextFloat() * 0.4F);
		Flourish.note(player, "arsenal:rain_storm", 3);
	}

	private static void fireAt(ServerLevel level, ServerPlayer player, LivingEntity target, float damage, float shove, InteractionHand hand) {
		Vec3 eye = player.getEyePosition();
		Vec3 dir = target.getBoundingBox().getCenter().subtract(eye).normalize();
		float dmg = damage * (Fate.isCorrupted(player) ? ArsenalVoid.DAMAGE_MULTIPLIER : 1.0F);
		// (told where it lands, so ArsenalFar doesn't take it for a shot of the player's own: that would fire another, without end)
		LeadShot ball = LeadShot.of(level, player, LeadShot.Kind.PISTOL, eye, dir.scale(ArsenalFlintlock.SPEED), at -> dmg).biting(1.0F, 0.0F, shove)
			.landing((hit, at) -> { });
		level.addFreshEntity(ball);
		GunBlast.fired(player, hand, GunBlast.Gun.FLINTLOCK);
		int color = ArsenalVoid.isVoid(player) ? ArsenalLeaning.VOID_COLOR : ArsenalLeaning.PORTAL_COLOR;
		Vec3 muzzle = eye.add(dir.scale(0.8));
		level.sendParticles(MagicFx.mote(color, 0.6F), muzzle.x, muzzle.y, muzzle.z, 4, 0.08, 0.08, 0.08, 0.03);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CROSSBOW_SHOOT, SoundSource.PLAYERS, 0.7F, 1.3F);
	}

	private static @Nullable LivingEntity aimedTarget(ServerPlayer player, double range) {
		Vec3 eye = player.getEyePosition();
		Vec3 end = eye.add(player.getLookAngle().scale(range));
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end,
			player.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1.2), e -> e instanceof LivingEntity l && validTarget(player, l), range * range);
		return hit != null && hit.getEntity() instanceof LivingEntity living ? living : null;
	}

	private static @Nullable LivingEntity nearestOtherHostile(ServerPlayer player, @Nullable LivingEntity exclude) {
		Vec3 look = Vec3.directionFromRotation(0.0F, player.getYRot());
		return player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(TWOSOME_RANGE), e -> {
			if (e == exclude || !validTarget(player, e) || e instanceof Villager) {
				return false;
			}
			Vec3 to = e.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
			return to.lengthSqr() > 0.25 && to.normalize().dot(look) >= -0.2 && player.hasLineOfSight(e);
		}).stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(player))).orElse(null);
	}

	private static boolean validTarget(ServerPlayer player, LivingEntity e) {
		return e != player && e.isAlive() && !e.isSpectator() && !player.isAlliedTo(e)
			&& !(e instanceof TamableAnimal pet && pet.isOwnedBy(player));
	}
}
