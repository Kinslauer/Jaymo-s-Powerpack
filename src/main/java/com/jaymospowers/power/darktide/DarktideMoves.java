package com.jaymospowers.power.darktide;

import com.jaymospowers.core.AbilityPower;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.api.PowerKey;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.Fate;
import com.jaymospowers.core.PowerInput;
import com.jaymospowers.core.Soundscape;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * R, G, V and B, with their ascended knife versions:
 * <ul>
 * <li>R Dark Strike, held to charge (full at {@link DarktideMove#CHARGE_FULL_TICKS}): a blade raised overhead hits for
 * 1-{@link #STRIKE_FACTOR}× its damage, a fist drawn back for {@link #PUNCH_MIN}-{@link #PUNCH_MAX}; after a parry
 * ×{@link #EMPOWERED_FACTOR}/{@link #STRIKE_FACTOR} more for {@link #EMPOWER_FLOW} Flow.</li>
 * <li>R (knives, ascended) Pounce: a stab stance, then a leap onto the enemy's back; three stabs on a crippled humanoid.</li>
 * <li>V Undertow: sink into water or shadow where you look and surface there. Aimed at a foe (or with one locked on),
 * the step to the foe: you fall back into the pool and come up at its face, behind it with Back held, or over its head
 * from the air ({@link #stepTo}). Aimed at an ally Arsenal's open rift or gate, it comes up out of that, as far off as it
 * is ({@code power.arsenal.ArsenalDoors}; stylish combat, Andy's pick {@code through-doors}).</li>
 * <li>G Crescent (katana): a 120° slash, aimed: low cripples a humanoid (and may take a leg), high may take its head,
 * between an arm ({@link Dismember#KATANA_CHANCE} against humanoid mobs, players {@link Dismember#PLAYER_CHANCE}); Ink
 * Cross (knife): a crossing slash that slows, and cripples; Fang Barrage (knives, ascended).</li>
 * <li>B Black Tide: a rolling wave of dark water; Riptide Dash (knives, ascended), a flurry when R is held.</li>
 * </ul>
 */
final class DarktideMoves {
	/** The tide's wash, a different splash each time. */
	static final Soundscape.Layer WASH = Soundscape.Layer.of(0.5F, 0.7F, 0.6F, 0.85F, SoundEvents.GENERIC_SPLASH, SoundEvents.PLAYER_SPLASH,
		SoundEvents.BOAT_PADDLE_WATER);

	// ---- R: Dark Strike ----
	static final double STRIKE_REACH = 3.5;
	/** A blade at full charge: this many times its damage (1× uncharged); empowered: {@link #EMPOWERED_FACTOR} at full charge. */
	static final float STRIKE_FACTOR = 1.5F, EMPOWERED_FACTOR = 2.5F;
	/** A bare fist: damage uncharged and at full charge; it lands on anything within PUNCH_RADIUS of the crosshair. */
	static final float PUNCH_MIN = 2.0F, PUNCH_MAX = 10.0F;
	static final double PUNCH_RADIUS = 0.9;
	static final float EMPOWER_FLOW = 25.0F;
	static final int STRIKE_COOLDOWN = 20;
	// ---- V: Undertow ----
	/** The step to a foe comes up this far from its body (blocks). */
	static final double STEP_GAP = 0.45;
	/** After it, the next blow within this many ticks is a riposte (quick and unspoilable). */
	static final int STEP_RIPOSTE_TICKS = 20;
	static final double UNDERTOW_RANGE = 12.0, UNDERTOW_RANGE_MASTERED = 18.0;
	static final float UNDERTOW_FLOW = 15.0F;
	static final int UNDERTOW_COOLDOWN = 20, UNDERTOW_DELAY = 8;
	static final float UNDERTOW_SURFACE_DAMAGE = 8.0F;
	static final double UNDERTOW_SURFACE_RADIUS = 2.0, UNDERTOW_SURFACE_RADIUS_MASTERED = 3.0, UNDERTOW_LAUNCH = 0.75;
	/** Spring tide: foes this near are dragged under and come up with you. */
	static final double UNDERTOW_DRAG_RADIUS = 3.5;
	// ---- G: Crescent (katana) ----
	static final double CRESCENT_RANGE = 4.0, CRESCENT_ARC = 120.0;
	static final int CRESCENT_TARGETS = 5;
	static final float CRESCENT_BONUS = 8.0F, CRESCENT_FLOW = 15.0F;
	static final int CRESCENT_COOLDOWN = 20;
	static final int CRESCENT_COLOR = 0x10285A;
	// ---- G: Ink Cross (knife) ----
	static final double INK_CROSS_RANGE = 3.0;
	static final float INK_CROSS_FACTOR = 1.5F, INK_CROSS_FLOW = 10.0F;
	static final int INK_CROSS_COOLDOWN = 20, INK_CROSS_SLOW_TICKS = 60, INK_CROSS_SLOW_AMPLIFIER = 2;
	// ---- B: Black Tide ----
	static final int TIDE_LENGTH = 16;
	static final double TIDE_WIDTH = 5.0, TIDE_HEIGHT = 2.5, TIDE_PUSH = 0.8;
	static final float TIDE_DAMAGE = 12.0F, TIDE_FLOW = 40.0F;
	/** Dark road: the pull down each tick, the air drained each tick, and the drowning harm every few ticks once it's gone. */
	static final double TIDE_DRAG = 0.35;
	static final int TIDE_AIR_DRAIN = 45, TIDE_DROWN_EVERY = 4;
	static final float TIDE_DROWN = 2.0F;
	static final int TIDE_COOLDOWN = 300, TIDE_EFFECT_TICKS = 40, TIDE_SLOW_AMPLIFIER = 1;
	/** Mastered (ascended): the wave lingers as a shallow puddle you can Undertow into. */
	static final int PUDDLE_TICKS = 60;
	// ---- R: Pounce (knives, ascended) ----
	static final int POUNCE_AIM_MAX = 20, POUNCE_FLIGHT = 15, POUNCE_COOLDOWN = 20;
	static final float POUNCE_FLOW = 15.0F;
	/** Launch speed: about {@code POUNCE_RANGE} blocks of leap. */
	static final double POUNCE_SPEED = 1.25, POUNCE_LIFT = 0.28, POUNCE_RANGE = 6.0;
	static final float POUNCE_FACTOR = 2.0F;
	static final int POUNCE_STABS_CRIPPLED = 3;
	// ---- G: Fang Barrage (knives, ascended) ----
	static final int BARRAGE_MAX = 80, BARRAGE_EVERY = 4, BARRAGE_COOLDOWN = 40, BARRAGE_STUN = 40;
	static final float BARRAGE_DAMAGE = 2.0F, BARRAGE_FLOW = 40.0F;
	static final double BARRAGE_REACH = 2.2, BARRAGE_HOLD_AT = 1.5;
	// ---- B: Riptide Dash (knives, ascended) ----
	static final double DASH_LENGTH = 5.0, DASH_SPEED = 1.0;
	/**
	 * Each dash spends a dodge's feathers (a landed flurry refunds them, see DarktideDodges). A dash that lands is
	 * ready again at once; one that misses waits DASH_MISS_COOLDOWN, a flurry FLURRY_COOLDOWN (ticks).
	 */
	static final int DASH_TICKS = 5, DASH_MISS_COOLDOWN = 100, FLURRY_COOLDOWN = 1200;
	static final float DASH_DAMAGE = 6.0F, DASH_FLOW = 30.0F;
	static final int FLURRY_HITS = 8, FLURRY_EVERY = 2;
	static final float FLURRY_HIT_DAMAGE = 2.5F;

	private static final class Wave {
		final ServerPlayer owner;
		final ServerLevel level;
		final Vec3 origin;
		final Vec3 dir;
		final boolean linger;
		/** The road walked when it was cast: true = dark (Undertow Drag), false = light (Wash Away). */
		final boolean dark;
		/** How wide the front is and how far it rolls (the tide it was cast at decides both). */
		final double width;
		final int length;
		final Set<Integer> hit = new HashSet<>();
		int step;

		Wave(ServerPlayer owner, Vec3 origin, Vec3 dir, boolean linger, double width, int length, boolean dark) {
			this.owner = owner;
			this.dark = dark;
			this.level = owner.level();
			this.origin = origin;
			this.dir = dir;
			this.linger = linger;
			this.width = width;
			this.length = length;
		}
	}

	private record Puddle(ServerLevel level, AABB area, long until) {
	}

	private static final List<Wave> WAVES = new ArrayList<>();
	private static final List<Puddle> PUDDLES = new ArrayList<>();

	private DarktideMoves() {
	}

	// ---- shared helpers ---------------------------------------------------------------------------------------------

	/** What the player's weapon (or fist) hits for: their attack damage. */
	static float weapon(ServerPlayer player) {
		return (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE);
	}

	/** The living thing under the crosshair within {@code range} (walls block it). */
	static @Nullable LivingEntity pick(ServerPlayer player, double range) {
		Vec3 eye = player.getEyePosition();
		Vec3 end = eye.add(player.getLookAngle().scale(range));
		BlockHitResult wall = player.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (wall.getType() != HitResult.Type.MISS) {
			end = wall.getLocation();
		}
		AABB box = player.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1.0);
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end, box,
			e -> e instanceof LivingEntity && !e.isSpectator() && e.isPickable() && e.isAlive() && !friendly(player, e), eye.distanceToSqr(end));
		return hit == null ? null : (LivingEntity) hit.getEntity();
	}

	/**
	 * Like {@link #pick}, but a near miss still counts: the nearest living thing within {@code radius} of the crosshair's
	 * line (that you can see).
	 */
	static @Nullable LivingEntity pickWide(ServerPlayer player, double range, double radius) {
		LivingEntity exact = pick(player, range);
		if (exact != null) {
			return exact;
		}
		Vec3 eye = player.getEyePosition();
		Vec3 end = eye.add(player.getLookAngle().scale(range));
		LivingEntity best = null;
		double bestDistance = Double.MAX_VALUE;
		for (LivingEntity e : around(player, player.getBoundingBox().expandTowards(end.subtract(eye)).inflate(radius))) {
			Optional<Vec3> at = e.getBoundingBox().inflate(radius).clip(eye, end);
			if (at.isEmpty() || !player.hasLineOfSight(e)) {
				continue;
			}
			double d = eye.distanceToSqr(at.get());
			if (d < bestDistance) {
				bestDistance = d;
				best = e;
			}
		}
		return best;
	}

	/** Not to be hit: yourself, your own risen shadows, what you ride. */
	static boolean friendly(ServerPlayer player, Entity entity) {
		return entity == player || entity == player.getVehicle() || DarktideTide.risenOf(entity, player);
	}

	/** One Darktide blow: the damage, the legs (cripple), the risen told. */
	static boolean hit(ServerPlayer player, LivingEntity target, float damage) {
		target.damageCooldownTime = 0;
		boolean hurt = target.hurtServer(player.level(), player.level().damageSources().playerAttack(player), damage);
		if (hurt) {
			DarktideStatus.legHit(player, target);
			DarktideTide.enemy(player, target);
		}
		return hurt;
	}

	/** A G hit: always at the legs, so a humanoid it hurts is crippled. */
	static boolean hitLegs(ServerPlayer player, LivingEntity target, float damage) {
		// (0.14.2) not through hit(): its aimed leg check would wound the leg a second time (Wounds keeps every strike)
		target.damageCooldownTime = 0;
		boolean hurt = target.hurtServer(player.level(), player.level().damageSources().playerAttack(player), damage);
		if (hurt) {
			if (target.isAlive() && DarktideStatus.humanoid(target)) {
				DarktideStatus.cripple(target, player);
			}
			DarktideTide.enemy(player, target);
		}
		return hurt;
	}

	private static List<LivingEntity> around(ServerPlayer player, AABB box) {
		return player.level().getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive() && !e.isSpectator() && !friendly(player, e));
	}

	private static void swing(ServerPlayer player) {
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
	}

	private static boolean readyOrSilent(ServerPlayer player, int slot) {
		return DarktidePower.ready(player, slot);
	}

	// ---- R: Dark Strike -----------------------------------------------------------------------------------------------

	/** R down: the blade goes up overhead (or the fist draws back) and the charge builds. */
	static void chargeStrike(ServerPlayer player) {
		DarktideLive live = DarktidePower.live(player);
		if (live.strikeStart >= 0L || !readyOrSilent(player, DarktideState.STRIKE)) {
			return;
		}
		ServerLevel level = player.level();
		// straight out of a parry (the special cancel) the charge starts part built: the blade or fist is already halfway back
		int built = Math.round(DarktideMove.CHARGE_FULL_TICKS * (1.0F - 1.0F));
		live.strikeStart = level.getGameTime() - built;
		boolean fist = DarktideWeapons.kit(player) == DarktideWeapons.Kit.UNARMED;
		player.setAttached(DarktideState.MOVE, new DarktideState.Move(DarktideMove.CHARGE, live.strikeStart, DarktideMove.CHARGE_HOLD_MAX,
			fist ? DarktideMove.CHARGE_FIST : DarktideMove.CHARGE_BLADE));
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_GENERIC.value(), SoundSource.PLAYERS, 0.6F, 0.7F);
	}

	/** How far the charge has built, 0-1. */
	static float charge(DarktideLive live, long now) {
		return live.strikeStart < 0L ? 0.0F : Mth.clamp((now - live.strikeStart) / (float) DarktideMove.CHARGE_FULL_TICKS, 0.0F, 1.0F);
	}

	private static final java.util.Map<java.util.UUID, long[]> SHEATH_CHAIN = new java.util.HashMap<>(); // [count, windowUntil]

	/** R released: the blow, as hard as the charge built (or Sheath Cut when released on the glint with a katana). */
	static void releaseStrike(ServerPlayer player) {
		DarktideLive live = DarktidePower.live(player);
		if (live.strikeStart < 0L) {
			return;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		long held = now - live.strikeStart;
		float charge = charge(live, now);
		live.strikeStart = -1L;
		boolean katana = DarktideWeapons.kit(player) == DarktideWeapons.Kit.KATANA;
		// Sheath Cut (Judgement Cut): release on the blade glint (16..24 ticks), chainable up to 3 times
		if (katana && held >= 16 && held <= 24) {
			long[] chain = SHEATH_CHAIN.computeIfAbsent(player.getUUID(), id -> new long[] {0, 0});
			int count = now <= chain[1] ? (int) chain[0] + 1 : 1;
			if (count <= 3) {
				LivingEntity farTarget = com.jaymospowers.core.LockOn.target(player);
				if (farTarget == null || !farTarget.isAlive() || farTarget.distanceToSqr(player) > 24.0 * 24.0) {
					farTarget = pickWide(player, 24.0, 1.5);
				}
				if (farTarget != null && !friendly(player, farTarget) && !player.isAlliedTo(farTarget)) {
					chain[0] = count;
					chain[1] = now + 22;
					Vec3 at = farTarget.getBoundingBox().getCenter();
					float cutDmg = weapon(player) * (1.25F + 0.15F * count);
					for (LivingEntity near : around(player, new AABB(at, at).inflate(2.4))) {
						if (!player.isAlliedTo(near)) {
							hit(player, near, cutDmg);
							DarktideMarks.mark(player, near, cutDmg * DarktideMarks.SHARE);
						}
					}
					for (int i = 0; i < 6; i++) {
						double a = i * Math.PI / 3.0;
						Vec3 p1 = at.add(Math.cos(a) * 1.6, Math.sin(a) * 1.2, Math.sin(a) * 1.6);
						Vec3 p2 = at.subtract(Math.cos(a) * 1.6, Math.sin(a) * 1.2, Math.sin(a) * 1.6);
						MagicFx.stroke(level, p1, p2, 0.12F, DarktideLooks.PALE);
					}
					MagicFx.ring(level, at, null, 2.2F, DarktideLooks.DEEP, 10);
					DarktideLooks.ink(level, at, 16, 0.5);
					level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 1.4F + count * 0.15F);
					level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.9F, 1.5F + count * 0.1F);
					swing(player);
					com.jaymospowers.combat.Flourish.note(player, "darktide:sheath_cut_" + count, 10);
					DarktidePower.cooldown(player, DarktideState.STRIKE, count >= 3 ? STRIKE_COOLDOWN : 4);
					return;
				}
			}
		}
		boolean fist = DarktideWeapons.kit(player) == DarktideWeapons.Kit.UNARMED;
		boolean empowered = now < live.empoweredUntil && live.flow >= EMPOWER_FLOW;
		DarktideMove.play(player, DarktideMove.STRIKE, DarktideMove.STRIKE_TICKS, (empowered ? 1 : 0) | (fist ? 0 : 2));
		swing(player);
		double reach = DarktideFlow.reach(player, STRIKE_REACH);
		LivingEntity target = fist ? pickWide(player, reach, PUNCH_RADIUS) : pick(player, reach);
		if (target != null) {
			float damage = fist ? Mth.lerp(charge, PUNCH_MIN, PUNCH_MAX) : weapon(player) * Mth.lerp(charge, 1.0F, STRIKE_FACTOR);
			if (empowered) {
				live.flow -= EMPOWER_FLOW;
				live.empoweredUntil = 0L;
				damage *= EMPOWERED_FACTOR / STRIKE_FACTOR;
			}
			hit(player, target, damage);
			com.jaymospowers.core.trials.PowerTrials.count(player, "darktide.strike", 1);
			Vec3 at = target.position().add(0.0, target.getBbHeight() * 0.6, 0.0);
			if (fist) {
				// a fist: the blow rings off it, wider the longer it was held
				MagicFx.ring(level, at, player.getLookAngle(), 0.5F + charge * (empowered ? 1.4F : 0.7F), empowered ? DarktideLooks.INK : DarktideLooks.PALE,
					MagicFx.RING_TICKS);
			} else {
				DarktideLooks.cut(level, player.getEyePosition(), at, 1.6 + charge * (empowered ? 1.6 : 0.8),
					empowered ? DarktideLooks.HEAVY_STROKE : DarktideLooks.BLADE_STROKE, DarktideLooks.INK);
			}
			if (empowered) {
				DarktideLooks.ink(level, at, 14, 0.35);
				level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.WARDEN_ATTACK_IMPACT, SoundSource.PLAYERS, 0.8F, 1.2F);
			}
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), charge >= 1.0F ? SoundEvents.PLAYER_ATTACK_STRONG : SoundEvents.PLAYER_ATTACK_WEAK,
			SoundSource.PLAYERS, 0.8F, 0.9F);
		DarktidePower.cooldown(player, DarktideState.STRIKE, STRIKE_COOLDOWN);
	}

	private static void tickCharge(ServerPlayer player, DarktideLive live) {
		long now = player.level().getGameTime();
		// let go without the key-up arriving (a screen opened, the power changed hands), or held too long
		if (!live.strongDown || now - live.strikeStart >= DarktideMove.CHARGE_HOLD_MAX) {
			releaseStrike(player);
			return;
		}
		if (now - live.strikeStart == 16 && DarktideWeapons.kit(player) == DarktideWeapons.Kit.KATANA) {
			// Sheath Cut glint cue
			Vec3 glint = player.getEyePosition().add(player.getLookAngle().scale(0.9));
			MagicFx.ring(player.level(), glint, player.getLookAngle(), 0.55F, DarktideLooks.PALE, 5);
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.7F, 1.8F);
		}
		if (now - live.strikeStart == DarktideMove.CHARGE_FULL_TICKS) {
			// full: a glint on the blade or fist
			Vec3 hand = player.position().add(0.0, DarktideWeapons.kit(player) == DarktideWeapons.Kit.UNARMED ? 1.0 : 2.3, 0.0);
			DarktideLooks.ink(player.level(), hand, 4, 0.12);
			player.level().sendParticles(MagicFx.mote(DarktideLooks.PALE, 1.2F), hand.x, hand.y, hand.z, 3, 0.1, 0.1, 0.1, 0.0);
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_RETURN, SoundSource.PLAYERS, 0.6F, 1.4F);
		}
	}

	// ---- G: Crescent / Ink Cross --------------------------------------------------------------------------------------

	static void crescent(ServerPlayer player) {
		if (!readyOrSilent(player, DarktideState.CRESCENT)) {
			return;
		}
		// spring tide: the cut goes all the way round, and takes everyone in it
		boolean spring = DarktidePower.springTide(player);
		double range = DarktideFlow.reach(player, CRESCENT_RANGE);
		if (!DarktidePower.spend(player, CRESCENT_FLOW)) {
			return;
		}
		ServerLevel level = player.level();
		Vec3 look = Vec3.directionFromRotation(0.0F, player.getYRot());
		double arc = spring ? 360.0 : CRESCENT_ARC;
		double cos = Math.cos(Math.toRadians(arc / 2.0));
		List<LivingEntity> targets = around(player, player.getBoundingBox().inflate(range, 1.0, range));
		targets.removeIf(e -> {
			Vec3 to = e.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
			return to.length() > range + e.getBbWidth() / 2.0 || !spring && to.lengthSqr() > 0.01 && to.normalize().dot(look) < cos;
		});
		targets.sort(Comparator.comparingDouble(e -> e.distanceToSqr(player)));
		float damage = weapon(player) + CRESCENT_BONUS;
		for (int i = 0; i < Math.min(spring ? targets.size() : CRESCENT_TARGETS, targets.size()); i++) {
			// blockable: a defending player's guard in front of it stops the cut cleanly (the guard lines come back with the new guard)
			LivingEntity target = targets.get(i);
			int part = Dismember.aimedPart(player, target);
			boolean legs = part == Dismember.RIGHT_LEG || part == Dismember.LEFT_LEG;
			boolean dirBlocked = target instanceof ServerPlayer def
				&& (def.isBlocking() || DarktideGuard.guarding(def))
				&& DarktideGuard.inFront(def, player.position());
			if (dirBlocked) {
				level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS, 0.9F, 1.15F);
				DarktideLooks.ink(level, target.getBoundingBox().getCenter(), 5, 0.18);
				continue;
			}
			Dismember.cut(player, target, part, Dismember.KATANA_CHANCE, () -> {
				if (legs) {
					hitLegs(player, target, damage);
					com.jaymospowers.core.trials.PowerTrials.count(player, "darktide.crescent", 1);
				} else {
					hit(player, target, damage);
					com.jaymospowers.core.trials.PowerTrials.count(player, "darktide.crescent", 1);
				}
			});
		}
		DarktideMove.play(player, DarktideMove.CRESCENT, DarktideMove.CRESCENT_TICKS, 0);
		swing(player);
		// the arc trail, at the height it's aimed
		double aimed = Mth.clamp(player.getLookAngle().y * 2.6, -player.getBbHeight() * 0.55, player.getBbHeight() * 0.45);
		Vec3 center = player.position().add(0.0, player.getBbHeight() * 0.6 + aimed, 0.0);
		// one stroke of the brush round the arc (the whole circle at spring tide)
		MagicFx.swing(level, center, look, new Vec3(-look.z, 0.0, look.x), range * 0.8, arc, DarktideLooks.HEAVY_STROKE, CRESCENT_COLOR,
			DarktideLooks.CUT_TICKS + 2);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 0.75F);
		DarktidePower.cooldown(player, DarktideState.CRESCENT, CRESCENT_COOLDOWN);
	}

	static void inkCross(ServerPlayer player) {
		if (!readyOrSilent(player, DarktideState.INK_CROSS)) {
			return;
		}
		LivingEntity target = pick(player, DarktideFlow.reach(player, INK_CROSS_RANGE));
		if (target == null) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.no_target").withStyle(ChatFormatting.GRAY));
			return;
		}
		if (!DarktidePower.spend(player, INK_CROSS_FLOW)) {
			return;
		}
		ServerLevel level = player.level();
		hitLegs(player, target, weapon(player) * INK_CROSS_FACTOR);
		target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, INK_CROSS_SLOW_TICKS, INK_CROSS_SLOW_AMPLIFIER), player);
		DarktideMove.play(player, DarktideMove.INK_CROSS, DarktideMove.INK_CROSS_TICKS, 0);
		swing(player);
		Vec3 mid = target.position().add(0.0, target.getBbHeight() * 0.55, 0.0);
		Vec3 right = Vec3.directionFromRotation(0.0F, player.getYRot() + 90.0F);
		// the cross: two strokes through it, corner to corner
		Vec3 toward = player.position().subtract(target.position()).multiply(1.0, 0.0, 1.0);
		Vec3 bow = toward.lengthSqr() < 1.0E-6 ? Vec3.ZERO : toward.normalize().scale(0.2);
		for (int s = -1; s <= 1; s += 2) {
			Vec3 half = right.scale(0.9).add(0.0, s * 0.9, 0.0);
			MagicFx.stroke(level, mid.add(half), mid.subtract(half), bow, DarktideLooks.BLADE_STROKE, DarktideLooks.INK, DarktideLooks.CUT_TICKS + 2);
		}
		DarktideLooks.ink(level, mid, 6, 0.2);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.0F, 1.3F);
		DarktidePower.cooldown(player, DarktideState.INK_CROSS, INK_CROSS_COOLDOWN);
	}

	// ---- V: Undertow --------------------------------------------------------------------------------------------------

	static void undertow(ServerPlayer player) {
		DarktideLive live = DarktidePower.live(player);
		if (live.undertow != null || !readyOrSilent(player, DarktideState.UNDERTOW)) {
			return;
		}
		ServerLevel level = player.level();
		boolean mastered = DarktidePower.mastered(player);
		double range = DarktideFlow.ebbReach(player, mastered ? UNDERTOW_RANGE_MASTERED : UNDERTOW_RANGE);
		// spring tide: whoever stands near is dragged under too
		boolean spring = DarktidePower.springTide(player);
		Vec3 eye = player.getEyePosition();
		Vec3 end = eye.add(player.getLookAngle().scale(range));
		// aimed at one of your own risen shadows: you trade places with it, anywhere (the shadow is the shade)
		Mob swap = DarktideTide.aimedRisen(player, range);
		// aimed at a foe, or one locked on: the step to it (no water or shadow needed there)
		// aimed at an ally Arsenal's open rift or gate (or your own side's): out of it, however far (ArsenalDoors)
		Vec3 door = swap == null ? com.jaymospowers.power.arsenal.ArsenalDoors.aimed(player) : null;
		LivingEntity foe = swap == null && door == null ? stepFoe(player, range) : null;
		Vec3 to = swap != null ? swap.position() : door != null ? door : foe != null ? stepTo(player, level, foe) : null;
		if (to == null) {
			foe = null;
			to = swap != null ? null : destination(player, level, level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, player)));
		}
		if (to == null) {
			// Trick Up / Trick Down: looking straight up pulls you up out of a splash; looking straight down in air drops you into a pool
			float pitch = player.getXRot();
			if (pitch <= -55.0F) {
				Vec3 up = player.position().add(0.0, 7.0, 0.0);
				BlockHitResult ceil = level.clip(new ClipContext(player.getEyePosition(), up.add(0.0, 1.0, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
				to = ceil.getType() == HitResult.Type.MISS ? up : ceil.getLocation().subtract(0.0, player.getBbHeight() + 0.2, 0.0);
			} else if (pitch >= 55.0F && !player.onGround()) {
				Vec3 downEnd = player.position().subtract(0.0, 24.0, 0.0);
				BlockHitResult floor = level.clip(new ClipContext(player.position(), downEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, player));
				if (floor.getType() != HitResult.Type.MISS) {
					to = floor.getLocation().add(0.0, 0.1, 0.0);
					player.resetFallDistance();
				}
			}
		}
		if (to == null) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.no_shadow").withStyle(ChatFormatting.GRAY));
			return;
		}
		// at home in water: wet, it costs nothing
		if (!DarktideFlow.wet(player) && !DarktidePower.spend(player, UNDERTOW_FLOW)) {
			return;
		}
		// straight out of a parry (the special cancel) you go under in half the time
		int delay = Math.round(UNDERTOW_DELAY * 1.0F);
		live.undertow = new DarktideLive.Undertow(to, level.getGameTime() + delay);
		if (swap != null) {
			live.undertow.swap = swap.getId();
			live.undertow.from = player.position();
		}
		if (foe != null) {
			live.undertow.foe = foe.getId();
		}
		if (spring) {
			for (LivingEntity near : around(player, player.getBoundingBox().inflate(AbilityPower.size(player, UNDERTOW_DRAG_RADIUS), 1.0, AbilityPower.size(player, UNDERTOW_DRAG_RADIUS)))) {
				live.undertow.dragged.add(near.getId());
				com.jaymospowers.core.trials.PowerTrials.count(player, "darktide.undertow", 1);
				DarktideStatus.stun(near, delay + 10);
				DarktideLooks.pool(level, near.position(), DarktideLooks.BODY_POOL * 0.8F, delay + 12);
			}
		}
		DarktideMove.play(player, DarktideMove.SINK, delay, foe != null ? DarktideMove.SINK_BACK : DarktideMove.SINK_DOWN);
		// a pool opens under you and another where you'll rise, and a shadow runs over the ground between them
		DarktideLooks.pool(level, player.position(), DarktideLooks.BODY_POOL, delay + 14);
		DarktideLooks.pool(level, to, DarktideLooks.BODY_POOL, delay + 24);
		MagicFx.stroke(level, player.position().add(0.0, 0.08, 0.0), to.add(0.0, 0.08, 0.0), null, DarktideLooks.BLADE_STROKE, DarktideLooks.INK,
			delay + 8);
		DarktideLooks.ink(level, player.position().add(0.0, 0.3, 0.0), 8, 0.3);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_SPLASH, SoundSource.PLAYERS, 0.8F, 0.7F);
		DarktidePower.cooldown(player, DarktideState.UNDERTOW, UNDERTOW_COOLDOWN);
	}

	/** Undertow's foe: the one locked on (in range), else the one aimed at; null for neither. */
	private static @Nullable LivingEntity stepFoe(ServerPlayer player, double range) {
		LivingEntity locked = com.jaymospowers.core.LockOn.target(player);
		if (locked != null && locked.isAlive() && locked.distanceToSqr(player) <= range * range && !friendly(player, locked)) {
			return locked;
		}
		Vec3 eye = player.getEyePosition();
		Vec3 end = eye.add(player.getLookAngle().scale(range));
		BlockHitResult block = player.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		Vec3 stop = block.getType() == HitResult.Type.MISS ? end : block.getLocation();
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, stop, player.getBoundingBox().expandTowards(stop.subtract(eye)).inflate(1.0),
			e -> e instanceof LivingEntity living && living.isAlive() && !e.isSpectator() && !friendly(player, living), range * range);
		return hit != null && hit.getEntity() instanceof LivingEntity living ? living : null;
	}

	/**
	 * Where the step to {@code foe} comes up: at its face (the way it looks), behind it with Back held, or over its head
	 * from the air (to come down on it). The other side if the first has no room; null if neither has.
	 */
	private static @Nullable Vec3 stepTo(ServerPlayer player, ServerLevel level, LivingEntity foe) {
		if (!player.onGround() && !player.isInWater()) {
			Vec3 over = foe.position().add(0.0, foe.getBbHeight() + 0.25, 0.0);
			if (level.noCollision(player, player.getDimensions(player.getPose()).makeBoundingBox(over))) {
				return over;
			}
		}
		Vec3 facing = Vec3.directionFromRotation(0.0F, foe.getYHeadRot());
		boolean behind = player.getLastClientInput().backward();
		double off = foe.getBbWidth() * 0.5 + player.getBbWidth() * 0.5 + STEP_GAP;
		for (int side = 0; side < 2; side++) {
			boolean back = behind ^ side == 1;
			Vec3 spot = foe.position().add(facing.scale(back ? -off : off));
			if (level.noCollision(player, player.getDimensions(player.getPose()).makeBoundingBox(spot))) {
				return spot;
			}
		}
		return null;
	}

	/** Where Undertow surfaces for this aim, or null: water, a shadow, or a Black Tide puddle, with room to stand. */
	private static @Nullable Vec3 destination(ServerPlayer player, ServerLevel level, BlockHitResult hit) {
		if (hit.getType() == HitResult.Type.MISS) {
			return null;
		}
		BlockPos pos = hit.getBlockPos();
		BlockPos feet = level.getFluidState(pos).is(FluidTags.WATER) ? pos : pos.relative(hit.getDirection());
		for (int up = 0; up <= 2; up++) {
			BlockPos at = feet.above(up);
			Vec3 spot = Vec3.atBottomCenterOf(at);
			AABB box = player.getDimensions(player.getPose()).makeBoundingBox(spot);
			if (!level.noCollision(player, box)) {
				continue;
			}
			boolean water = level.getFluidState(at).is(FluidTags.WATER) || level.getFluidState(at.below()).is(FluidTags.WATER);
			// rain counts as shadow: wherever it's falling, the ground is the tide's
			if (water || DarktideFlow.shadow(level, at) || puddle(level, spot) || level.isRainingAt(at)) {
				return spot;
			}
			return null;
		}
		return null;
	}

	private static boolean puddle(ServerLevel level, Vec3 at) {
		long now = level.getGameTime();
		for (Puddle puddle : PUDDLES) {
			if (puddle.level == level && now < puddle.until && puddle.area.inflate(0.5).contains(at)) {
				return true;
			}
		}
		return false;
	}

	private static void surface(ServerPlayer player, DarktideLive.Undertow undertow) {
		ServerLevel level = player.level();
		Vec3 to = undertow.to;
		if (undertow.swap >= 0 && undertow.from != null && level.getEntity(undertow.swap) instanceof Mob swapped && swapped.isAlive()) {
			// you come up where the shadow stands now, and it comes up where you went under
			to = swapped.position();
			swapped.snapTo(undertow.from.x, undertow.from.y, undertow.from.z);
			swapped.getNavigation().stop();
			swapped.resetFallDistance();
			DarktideLooks.ink(level, undertow.from.add(0.0, 0.5, 0.0), 8, 0.3);
		}
		float yaw = player.getYRot(), pitch = player.getXRot();
		if (undertow.foe >= 0 && level.getEntity(undertow.foe) instanceof LivingEntity foe && foe.isAlive()) {
			// you come up facing it
			Vec3 look = foe.getEyePosition().subtract(to.add(0.0, player.getEyeHeight(), 0.0));
			yaw = (float)Math.toDegrees(Math.atan2(-look.x, look.z));
			pitch = (float)Math.toDegrees(-Math.atan2(look.y, Math.sqrt(look.x * look.x + look.z * look.z)));
			// up ready to strike: the next blow is a riposte
		}
		player.teleportTo(level, to.x, to.y, to.z, Set.of(), yaw, pitch, false);
		// out in a burst of spray
		DarktideLooks.spray(level, to, (float) (DarktidePower.mastered(player) ? AbilityPower.size(player, UNDERTOW_SURFACE_RADIUS_MASTERED) : AbilityPower.size(player, UNDERTOW_SURFACE_RADIUS)) + 0.5F);
		DarktideLooks.ink(level, to.add(0.0, 0.5, 0.0), 10, 0.35);
		level.playSound(null, to.x, to.y, to.z, SoundEvents.PLAYER_SPLASH_HIGH_SPEED, SoundSource.PLAYERS, 0.7F, 0.8F);
		// the dragged come up with you, a step off, and take the burst like anyone standing there
		int n = 0;
		for (int id : undertow.dragged) {
			if (level.getEntity(id) instanceof LivingEntity dragged && dragged.isAlive()) {
				double a = Math.PI * 2.0 * n++ / Math.max(1, undertow.dragged.size());
				dragged.teleportTo(level, to.x + Math.cos(a) * 1.4, to.y, to.z + Math.sin(a) * 1.4, Set.of(), dragged.getYRot(), dragged.getXRot(), false);
			}
		}
		double radius = DarktidePower.mastered(player) ? AbilityPower.size(player, UNDERTOW_SURFACE_RADIUS_MASTERED) : AbilityPower.size(player, UNDERTOW_SURFACE_RADIUS);
		for (LivingEntity near : around(player, new AABB(to, to).inflate(radius, 1.5, radius))) {
			if (hit(player, near, UNDERTOW_SURFACE_DAMAGE)) {
				Vec3 away = near.position().subtract(to).multiply(1.0, 0.0, 1.0);
				Vec3 out = away.lengthSqr() < 1.0E-4 ? Vec3.ZERO : away.normalize().scale(0.35);
				near.setDeltaMovement(out.x, UNDERTOW_LAUNCH, out.z);
				near.syncVelocity = true;
			}
		}
	}

	// ---- B: Black Tide ------------------------------------------------------------------------------------------------

	static void blackTide(ServerPlayer player) {
		if (!readyOrSilent(player, DarktideState.BLACK_TIDE)) {
			return;
		}
		// spring tide: a front twice as wide; the higher the sea, the farther it rolls, and farther again on the flood
		boolean spring = DarktidePower.springTide(player);
		int length = (int) Math.round(DarktideFlow.floodReach(player, TIDE_LENGTH));
		if (!DarktidePower.spend(player, TIDE_FLOW)) {
			return;
		}
		ServerLevel level = player.level();
		Vec3 dir = Vec3.directionFromRotation(0.0F, player.getYRot());
		player.clearFire();
		Wave wave = new Wave(player, player.position().add(dir.scale(0.5)), dir, DarktidePower.mastered(player), spring ? TIDE_WIDTH * 2.0 : TIDE_WIDTH, length,
			com.jaymospowers.core.Roads.dark(player, DarktidePower.INSTANCE));
		WAVES.add(wave);
		// the wall of dark water: it rolls a block a tick, as the wave itself does
		MagicFx.wave(level, wave.origin, dir, length, (float) wave.width, DarktideLooks.WATER, length);
		DarktideMove.play(player, DarktideMove.CAST, DarktideMove.CAST_TICKS, 0);
		swing(player);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GENERIC_SPLASH, SoundSource.PLAYERS, 1.2F, 0.5F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ELDER_GUARDIAN_CURSE, SoundSource.PLAYERS, 0.4F, 1.6F);
		com.jaymospowers.core.Shakes.heavy(player, player.position(), 14.0, 0.8F);
		DarktidePower.cooldown(player, DarktideState.BLACK_TIDE, TIDE_COOLDOWN);
	}

	private static boolean tickWave(Wave wave) {
		wave.step++;
		ServerLevel level = wave.level;
		Vec3 side = new Vec3(-wave.dir.z, 0.0, wave.dir.x);
		Vec3 front = wave.origin.add(wave.dir.scale(wave.step));
		int columns = (int) Math.round(wave.width * 2.0);
		for (int i = 0; i <= columns; i++) {
			double t = (i / (double) columns - 0.5) * wave.width;
			Vec3 p = front.add(side.scale(t));
			// fires in the path go out
			BlockPos block = BlockPos.containing(p.x, p.y + 0.2, p.z);
			for (int dy = -1; dy <= 1; dy++) {
				if (level.getBlockState(block.above(dy)).is(Blocks.FIRE)) {
					level.removeBlock(block.above(dy), false);
				}
			}
		}
		AABB crest = new AABB(front, front).inflate(wave.width / 2.0 + 0.5, 0.0, wave.width / 2.0 + 0.5).expandTowards(0.0, TIDE_HEIGHT, 0.0)
			.expandTowards(wave.dir.scale(-1.2));
		if (!wave.owner.isRemoved()) {
			for (LivingEntity target : around(wave.owner, crest)) {
				if (!wave.dark && !com.jaymospowers.core.Roads.setOn(wave.owner, target)) {
					// light road, Wash Away: a bystander is washed aside, unhurt and unblinded
					Vec3 off = new Vec3(-wave.dir.z, 0.0, wave.dir.x);
					double sideOf = target.position().subtract(front).dot(off) >= 0.0 ? 1.0 : -1.0;
					target.setDeltaMovement(target.getDeltaMovement().multiply(0.5, 1.0, 0.5).add(off.scale(sideOf * TIDE_PUSH)).add(0.0, 0.05, 0.0));
					target.syncVelocity = true;
					continue;
				}
				// carried along while the crest passes
				target.setDeltaMovement(target.getDeltaMovement().multiply(0.5, 1.0, 0.5).add(wave.dir.scale(TIDE_PUSH)).add(0.0, 0.05, 0.0));
				target.syncVelocity = true;
				target.clearFire();
				if (wave.hit.add(target.getId())) {
					hit(wave.owner, target, TIDE_DAMAGE);
					com.jaymospowers.core.trials.PowerTrials.count(wave.owner, "darktide.tide", 1);
					target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, TIDE_EFFECT_TICKS, TIDE_SLOW_AMPLIFIER), wave.owner);
					target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, TIDE_EFFECT_TICKS, 0), wave.owner);
				}
				if (wave.dark && !com.jaymospowers.core.Roads.friend(wave.owner, target)) {
					drag(wave, target);
				}
			}
		}
		if (wave.step % 3 == 0) {
			Soundscape.play(level, front, SoundSource.PLAYERS, WASH);
		}
		if (wave.step >= wave.length) {
			if (wave.linger) {
				Vec3 a = wave.origin.add(side.scale(wave.width / 2.0));
				Vec3 b = front.add(side.scale(-wave.width / 2.0));
				PUDDLES.add(new Puddle(level, new AABB(a, b).inflate(0.0, 1.0, 0.0), level.getGameTime() + PUDDLE_TICKS));
				// the water it left: pools laid along where it ran
				float radius = (float) Math.max(1.0, wave.width * 0.55);
				int pools = Math.max(1, (int) Math.ceil(wave.step / (radius * 1.3)));
				for (int i = 0; i < pools; i++) {
					MagicFx.pool(level, wave.origin.add(wave.dir.scale(wave.step * (i + 0.5) / pools)), radius, DarktideLooks.WATER, PUDDLE_TICKS, 3);
				}
			} else {
				// where it broke: foam on the ground
				DarktideLooks.spray(level, front, (float) wave.width * 0.5F);
			}
			return true;
		}
		return false;
	}

	/** Dark road, Undertow Drag: the crest pulls {@code target} under, drains their air and drowns them (a downed body is finished). */
	private static void drag(Wave wave, LivingEntity target) {
		ServerLevel level = wave.level;
		Vec3 now = target.getDeltaMovement();
		target.setDeltaMovement(now.x, Math.min(now.y, 0.0) - TIDE_DRAG, now.z);
		target.syncVelocity = true;
		if (target.canBreatheUnderwater()) {
			return;
		}
		target.setAirSupply(Math.max(-20, target.getAirSupply() - TIDE_AIR_DRAIN));
		if (target.getAirSupply() <= 0 && wave.step % TIDE_DROWN_EVERY == 0) {
			if (com.jaymospowers.core.wounds.Downed.isDowned(target)) {
				com.jaymospowers.core.Roads.finish(level, target, wave.owner);
			} else {
				target.damageCooldownTime = 0;
				target.hurtServer(level, level.damageSources().drown(), TIDE_DROWN);
			}
		}
	}

	// ---- R (knives): Pounce -------------------------------------------------------------------------------------------

	static void pounce(ServerPlayer player, boolean down) {
		DarktideLive live = DarktidePower.live(player);
		if (down) {
			if (live.pounce != null || !readyOrSilent(player, DarktideState.POUNCE) || !DarktidePower.spend(player, POUNCE_FLOW)) {
				return;
			}
			live.pounce = new DarktideLive.Pounce(player.level().getGameTime());
			DarktideMove.play(player, DarktideMove.POUNCE_AIM, POUNCE_AIM_MAX + POUNCE_FLIGHT, 0);
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 0.6F, 1.6F);
		} else if (live.pounce != null && live.pounce.launched < 0) {
			launch(player, live);
		}
	}

	private static void launch(ServerPlayer player, DarktideLive live) {
		DarktideLive.Pounce pounce = live.pounce;
		long now = player.level().getGameTime();
		pounce.launched = now;
		pounce.empowered = now < live.empoweredUntil;
		Vec3 look = player.getLookAngle();
		player.setDeltaMovement(look.scale(POUNCE_SPEED).add(0.0, POUNCE_LIFT, 0.0));
		player.syncVelocity = true;
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.7F, 1.6F);
		DarktidePower.cooldown(player, DarktideState.POUNCE, POUNCE_COOLDOWN);
	}

	private static void tickPounce(ServerPlayer player, DarktideLive live) {
		DarktideLive.Pounce pounce = live.pounce;
		long now = player.level().getGameTime();
		if (pounce.launched < 0) {
			if (now - pounce.start >= POUNCE_AIM_MAX) {
				launch(player, live);
			}
			return;
		}
		long flying = now - pounce.launched;
		if (flying > POUNCE_FLIGHT || flying > 3 && player.onGround()) {
			live.pounce = null;
			DarktideMove.clear(player);
			return;
		}
		List<LivingEntity> touched = around(player, player.getBoundingBox().inflate(0.7));
		if (touched.isEmpty()) {
			return;
		}
		touched.sort(Comparator.comparingDouble(e -> e.distanceToSqr(player)));
		LivingEntity target = touched.getFirst();
		ServerLevel level = player.level();
		// onto its back, and stab down
		player.teleportTo(level, target.getX(), target.getBoundingBox().maxY, target.getZ(), Set.of(), player.getYRot(), 60.0F, false);
		player.setDeltaMovement(Vec3.ZERO);
		player.syncVelocity = true;
		boolean three = DarktideStatus.humanoid(target) && DarktideStatus.hobbled(target);
		int stabs = three ? POUNCE_STABS_CRIPPLED : 1;
		float factor = POUNCE_FACTOR;
		if (pounce.empowered && live.flow >= EMPOWER_FLOW) {
			live.flow -= EMPOWER_FLOW;
			live.empoweredUntil = 0L;
			factor = EMPOWERED_FACTOR;
		}
		for (int i = 0; i < stabs && target.isAlive(); i++) {
			hit(player, target, weapon(player) * factor);
		}
		Vec3 at = target.position().add(0.0, target.getBbHeight(), 0.0);
		for (int i = 0; i < stabs; i++) {
			DarktideLooks.stab(level, at, 1.4, DarktideLooks.KNIFE_STROKE, DarktideLooks.INK);
		}
		DarktideLooks.ink(level, at, 5 * stabs, 0.25);
		level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 10 * stabs, 0.3, 0.2, 0.3, 0.3);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 1.0F, 0.8F);
		DarktideMove.play(player, DarktideMove.POUNCE_STAB, DarktideMove.POUNCE_STAB_TICKS, stabs);
		live.pounce = null;
	}

	// ---- G (knives): Fang Barrage -------------------------------------------------------------------------------------

	static void barrage(ServerPlayer player, boolean down) {
		DarktideLive live = DarktidePower.live(player);
		if (down) {
			if (live.barrage != null || !readyOrSilent(player, DarktideState.BARRAGE) || !DarktidePower.spend(player, BARRAGE_FLOW)) {
				return;
			}
			live.barrage = new DarktideLive.Barrage(player.level().getGameTime());
			DarktideMove.play(player, DarktideMove.BARRAGE, BARRAGE_MAX, 0);
		} else if (live.barrage != null) {
			endBarrage(player, live);
		}
	}

	private static void tickBarrage(ServerPlayer player, DarktideLive live) {
		DarktideLive.Barrage barrage = live.barrage;
		ServerLevel level = player.level();
		long t = level.getGameTime() - barrage.start;
		if (t >= BARRAGE_MAX || !PowerInput.isDown(player, PowerKey.ABILITY_2) || DarktideWeapons.kit(player) != DarktideWeapons.Kit.KNIFE) {
			endBarrage(player, live);
			return;
		}
		Vec3 look = Vec3.directionFromRotation(0.0F, player.getYRot());
		Vec3 ahead = player.position().add(look.scale(BARRAGE_HOLD_AT));
		if (t % BARRAGE_EVERY == 0) {
			AABB reach = new AABB(ahead, ahead).inflate(BARRAGE_REACH / 2.0 + 0.6, 1.2, BARRAGE_REACH / 2.0 + 0.6).expandTowards(0.0, 1.0, 0.0);
			for (LivingEntity target : around(player, reach)) {
				barrage.held.add(target.getId());
			}
			for (int id : barrage.held) {
				if (level.getEntity(id) instanceof LivingEntity target && target.isAlive()) {
					hitLegs(player, target, BARRAGE_DAMAGE);
				}
			}
			swing(player);
			Vec3 p = ahead.add(0.0, 1.2, 0.0);
			// two knives: two short cuts each beat
			DarktideLooks.cut(level, player.getEyePosition(), p.add(0.0, 0.2, 0.0), 1.3, DarktideLooks.KNIFE_STROKE, DarktideLooks.INK);
			DarktideLooks.cut(level, player.getEyePosition(), p.add(0.0, -0.3, 0.0), 1.3, DarktideLooks.KNIFE_STROKE, DarktideLooks.INK);
			level.playSound(null, p.x, p.y, p.z, SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.PLAYERS, 0.7F, 1.4F + level.getRandom().nextFloat() * 0.3F);
		}
		// held in place in front of you
		int n = 0;
		for (int id : barrage.held) {
			if (level.getEntity(id) instanceof LivingEntity target && target.isAlive()) {
				Vec3 side = new Vec3(-look.z, 0.0, look.x).scale((n % 3 - 1) * 0.9);
				Vec3 want = ahead.add(look.scale(0.4)).add(side);
				Vec3 pull = want.subtract(target.position()).multiply(0.5, 0.0, 0.5);
				target.setDeltaMovement(pull.x, Math.min(0.0, target.getDeltaMovement().y), pull.z);
				target.syncVelocity = true;
				n++;
			}
		}
	}

	private static void endBarrage(ServerPlayer player, DarktideLive live) {
		DarktideLive.Barrage barrage = live.barrage;
		live.barrage = null;
		for (int id : barrage.held) {
			if (player.level().getEntity(id) instanceof LivingEntity target && target.isAlive()) {
				DarktideStatus.stun(target, BARRAGE_STUN);
			}
		}
		DarktideMove.clear(player);
		DarktidePower.cooldown(player, DarktideState.BARRAGE, BARRAGE_COOLDOWN);
	}

	// ---- B (knives): Riptide Dash -------------------------------------------------------------------------------------

	static void dash(ServerPlayer player) {
		DarktideLive live = DarktidePower.live(player);
		if (live.dash != null || !readyOrSilent(player, DarktideState.DASH) || !DarktideDodges.hasRoll(player)
			|| !DarktidePower.spend(player, DASH_FLOW)) {
			return;
		}
		// every dash (and flurry) spends a dodge's feathers; a flurry that lands gives them back
		DarktideDodges.spendRoll(player);
		ServerLevel level = player.level();
		Vec3 dir = Vec3.directionFromRotation(0.0F, player.getYRot());
		DarktideLive.Dash dash = new DarktideLive.Dash(level.getGameTime(), player.position(), dir);
		if (PowerInput.isDown(player, PowerKey.ABILITY_1)) {
			LivingEntity first = pick(player, DASH_LENGTH);
			if (first != null) {
				dash.target = first.getId();
				DarktideStatus.stun(first, FLURRY_HITS * FLURRY_EVERY + 6);
				Vec3 front = first.position().subtract(dir.scale(first.getBbWidth() / 2.0 + 0.8));
				player.teleportTo(level, front.x, first.getY(), front.z, Set.of(), player.getYRot(), player.getXRot(), false);
				DarktideMove.play(player, DarktideMove.FLURRY, FLURRY_HITS * FLURRY_EVERY + 2, 0);
				DarktidePower.cooldown(player, DarktideState.DASH, FLURRY_COOLDOWN);
			}
		}
		if (dash.target < 0) {
			DarktideMove.play(player, DarktideMove.DASH, DASH_TICKS + 2, 0);
		}
		live.dash = dash;
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_RIPTIDE_1.value(), SoundSource.PLAYERS, 0.9F, 1.1F);
	}

	private static void tickDash(ServerPlayer player, DarktideLive live) {
		DarktideLive.Dash dash = live.dash;
		ServerLevel level = player.level();
		long t = level.getGameTime() - dash.start;
		if (dash.target >= 0) {
			Entity entity = level.getEntity(dash.target);
			if (!(entity instanceof LivingEntity target) || !target.isAlive()) {
				live.dash = null;
				return;
			}
			if (t % FLURRY_EVERY == 0 && dash.hits < FLURRY_HITS) {
				dash.hits++;
				swing(player);
				Vec3 at = target.position().add(0.0, target.getBbHeight() * 0.6, 0.0);
				MagicFx.blast(level, at.x, at.y, at.z, MagicFx.FLASH_RADIUS, DarktideLooks.PALE);
				DarktideLooks.cut(level, player.getEyePosition(), at, 2.2, DarktideLooks.BLADE_STROKE, DarktideLooks.INK);
				level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.6F, 1.3F + dash.hits * 0.05F);
				DarktideNet.fx(player, target, new DarktideNet.Fx(DarktideNet.Fx.HIT, player.getId(), target.getId()));
			}
			if (dash.hits >= FLURRY_HITS && t >= FLURRY_HITS * FLURRY_EVERY + 2) {
				// out behind it, and only now does it feel the cuts
				Vec3 behind = target.position().add(dash.dir.scale(target.getBbWidth() / 2.0 + 1.0));
				player.teleportTo(level, behind.x, target.getY(), behind.z, Set.of(), player.getYRot() + 180.0F, player.getXRot(), false);
				hit(player, target, FLURRY_HIT_DAMAGE * FLURRY_HITS);
				com.jaymospowers.core.Shakes.send(player, 1.0F, target.getBoundingBox().getCenter());
				DarktideDodges.refundRoll(player);
				live.dash = null;
			}
			return;
		}
		if (t > DASH_TICKS) {
			player.setDeltaMovement(player.getDeltaMovement().multiply(0.3, 1.0, 0.3));
			player.syncVelocity = true;
			live.dash = null;
			if (dash.hit.isEmpty()) {
				// a miss: the dash waits; one that lands is ready again at once
				DarktidePower.cooldown(player, DarktideState.DASH, DASH_MISS_COOLDOWN);
			}
			return;
		}
		player.setDeltaMovement(dash.dir.scale(DASH_SPEED).add(0.0, Math.max(0.0, player.getDeltaMovement().y), 0.0));
		player.syncVelocity = true;
		// the dash paints its own path: a stroke from where you were a moment ago
		Vec3 body = player.position().add(0.0, 0.9, 0.0);
		MagicFx.stroke(level, body.subtract(dash.dir.scale(DASH_SPEED * 1.2)), body, null, DarktideLooks.BLADE_STROKE, DarktideLooks.WATER, 8);
		level.sendParticles(MagicFx.mote(DarktideLooks.PALE, 0.9F), player.getX(), player.getY() + 0.4, player.getZ(), 3, 0.3, 0.3, 0.3, 0.02);
		for (LivingEntity target : around(player, player.getBoundingBox().inflate(0.9, 0.3, 0.9))) {
			if (dash.hit.add(target.getId())) {
				hit(player, target, DASH_DAMAGE);
			}
		}
	}

	// ---- ticking ------------------------------------------------------------------------------------------------------

	static void tick(ServerPlayer player, DarktideLive live) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		if (live.undertow != null && now >= live.undertow.at) {
			DarktideLive.Undertow undertow = live.undertow;
			live.undertow = null;
			surface(player, undertow);
		}
		if (live.strikeStart >= 0L) {
			tickCharge(player, live);
		}
		if (live.pounce != null) {
			tickPounce(player, live);
		}
		if (live.barrage != null) {
			tickBarrage(player, live);
		}
		if (live.dash != null) {
			tickDash(player, live);
		}
		// empowered: the hands (or blade) wreathed in dark energy, for everyone to see
		if (now < live.empoweredUntil && now % 3 == 0) {
			Vec3 hand = player.position().add(0.0, 1.0, 0.0).add(Vec3.directionFromRotation(0.0F, player.getYRot() + 40.0F).scale(0.45));
			level.sendParticles(MagicFx.miasma(DarktideLooks.INK, 1.3F), hand.x, hand.y, hand.z, 3, 0.1, 0.15, 0.1, 0.0);
		}
	}

	static void tickWorld(MinecraftServer server) {
		// a lethal hit inside tickWave can cancel (remove) waves, so tick a copy and skip ones already cancelled
		for (Wave wave : new ArrayList<>(WAVES)) {
			if (WAVES.contains(wave) && tickWave(wave)) {
				WAVES.remove(wave);
			}
		}
		if (!PUDDLES.isEmpty()) {
			for (Iterator<Puddle> it = PUDDLES.iterator(); it.hasNext(); ) {
				Puddle puddle = it.next();
				long now = puddle.level.getGameTime();
				if (now >= puddle.until) {
					it.remove();
					continue;
				}
			}
		}
	}

	/** Stops whatever move is running (no cooldown refund). */
	static void cancel(ServerPlayer player) {
		DarktideLive live = DarktidePower.liveIfAny(player);
		if (live == null) {
			return;
		}
		live.undertow = null;
		live.strikeStart = -1L;
		live.pounce = null;
		live.dash = null;
		if (live.barrage != null) {
			endBarrage(player, live);
		}
		WAVES.removeIf(w -> w.owner == player);
	}

	static boolean moving(DarktideLive live) {
		return live.dash != null || live.pounce != null && live.pounce.launched >= 0 || live.undertow != null;
	}

	static void clear() {
		WAVES.clear();
		PUDDLES.clear();
	}
}
