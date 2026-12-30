package com.jaymospowers.wreaths;

import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.LockOn;
import com.jaymospowers.core.Roads;
import com.jaymospowers.core.TeamTime;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.BodyPlan;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Mortality;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** What the wreaths' powers share: whose side a body is on, who's aimed at, and the blows, pushes, motes and sounds. */
final class WreathWork {
	private WreathWork() {
	}

	// ---- whose side ---------------------------------------------------------------------------------------------------

	/**
	 * Whether {@code body} is on {@code wearer}'s side: themselves, a teammate or party member, their pet or mount, a follower who takes
	 * their orders, or somebody a wreath of their side called up ({@link WreathAllies}).
	 */
	static boolean friend(ServerPlayer wearer, Entity body) {
		if (body instanceof ServerPlayer other) {
			return TeamTime.allied(wearer, other);
		}
		if (body instanceof WreathEcho || body instanceof Mob mob && WreathAllies.follows(mob, wearer)) {
			return true;
		}
		return body instanceof LivingEntity living && (Roads.friend(wearer, living)
			|| Boolean.TRUE.equals(KingdomsCompat.call("Followers", "takesOrders", new Class<?>[] {Entity.class, ServerPlayer.class}, false, body, wearer)));
	}

	/** Whether {@code body} is a foe of {@code wearer}'s: a monster or whoever has set on them, or a player not on their side. */
	static boolean foe(ServerPlayer wearer, Entity body) {
		return !friend(wearer, body) && (body instanceof Enemy || body instanceof Player
			|| body instanceof Mob mob && mob.getTarget() != null && friend(wearer, mob.getTarget()));
	}

	/** Whether a power of {@code wearer}'s may touch {@code body} at all: living, in play, not on their side, and not a player they can't fight. */
	static boolean fair(ServerPlayer wearer, LivingEntity body) {
		return body != wearer && body.isAlive() && !body.isSpectator() && !(body instanceof ArmorStand) && !friend(wearer, body)
			&& !(body instanceof Player other && (other.isCreative() || !wearer.canHarmPlayer(other)));
	}

	/** Too great to be held, swapped, turned or killed outright. */
	static boolean boss(LivingEntity body) {
		return body.getType().builtInRegistryHolder().is(BodyPlan.BOSSES) || Mortality.boss(body);
	}

	static boolean undead(LivingEntity body) {
		return body.is(EntityTypeTags.UNDEAD);
	}

	static List<LivingEntity> friends(ServerLevel level, ServerPlayer wearer, Vec3 at, double radius) {
		return level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(radius),
			e -> e.isAlive() && !e.isSpectator() && e.position().distanceToSqr(at) <= radius * radius && friend(wearer, e));
	}

	/** {@code wearer}'s foes with any of them within {@code radius} of {@code at}, those already down left be. */
	static List<LivingEntity> foes(ServerLevel level, ServerPlayer wearer, Vec3 at, double radius) {
		return level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(radius),
			e -> e.getBoundingBox().distanceToSqr(at) <= radius * radius && foe(wearer, e) && fair(wearer, e) && !Downed.isDowned(e));
	}

	// ---- aim ----------------------------------------------------------------------------------------------------------

	/** Who {@code player} means within {@code range}: whom they're locked onto, or else whom they look at, never through a wall. */
	static @Nullable LivingEntity aimed(ServerPlayer player, double range, Predicate<LivingEntity> which) {
		LivingEntity locked = LockOn.target(player);
		if (locked != null && locked.distanceToSqr(player) <= range * range && which.test(locked) && player.hasLineOfSight(locked)) {
			return locked;
		}
		Vec3 eye = player.getEyePosition(), end = look(player, range);
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end, new AABB(eye, end).inflate(1.0),
			e -> e != player && e instanceof LivingEntity living && living.isAlive() && !e.isSpectator() && e.isPickable() && which.test(living), eye.distanceToSqr(end));
		return hit != null && hit.getEntity() instanceof LivingEntity living ? living : null;
	}

	/** The foe {@code player} means within {@code range}. */
	static @Nullable LivingEntity mark(ServerPlayer player, double range) {
		return aimed(player, range, e -> fair(player, e));
	}

	/** Where {@code player}'s look lands, or {@code range} blocks along it. */
	static Vec3 look(ServerPlayer player, double range) {
		Vec3 eye = player.getEyePosition(), end = eye.add(player.getLookAngle().scale(range));
		HitResult wall = player.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		return wall.getType() == HitResult.Type.MISS ? end : wall.getLocation();
	}

	/** Where a power thrown {@code range} blocks at the ground breaks out: under the foe aimed at, else where the look lands, set down on the floor. */
	static Vec3 spot(ServerPlayer player, double range) {
		LivingEntity mark = mark(player, range);
		return ground(player.level(), mark == null ? look(player, range) : mark.position());
	}

	/** The top of the ground at or up to six blocks under {@code at}; {@code at} itself with none there. */
	static Vec3 ground(ServerLevel level, Vec3 at) {
		BlockPos start = BlockPos.containing(at.x, at.y + 0.6, at.z);
		for (int down = 0; down <= 6; down++) {
			BlockPos pos = start.below(down);
			if (level.getBlockState(pos).getCollisionShape(level, pos).isEmpty() && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) {
				return new Vec3(at.x, pos.getY(), at.z);
			}
		}
		return at;
	}

	// ---- blows --------------------------------------------------------------------------------------------------------

	static DamageSource magic(ServerPlayer by) {
		return by.damageSources().indirectMagic(by, by);
	}

	/** Pushes {@code body} by {@code way} on top of how it's moving; the great ones stand. */
	static void push(LivingEntity body, Vec3 way) {
		if (!boss(body)) {
			body.setDeltaMovement(body.getDeltaMovement().add(way));
			body.syncVelocity = true;
		}
	}

	/** The way from {@code from} to {@code body} along the ground (one stood right there goes {@code otherwise}). */
	static Vec3 away(Vec3 from, LivingEntity body, Vec3 otherwise) {
		Vec3 out = body.position().subtract(from).multiply(1.0, 0.0, 1.0);
		return out.lengthSqr() < 0.01 ? otherwise.multiply(1.0, 0.0, 1.0).normalize() : out.normalize();
	}

	/** Lays {@code effect} on {@code body}; false if it takes none. */
	static boolean give(LivingEntity body, ServerPlayer by, Holder<MobEffect> effect, int ticks, int level) {
		return body.addEffect(new MobEffectInstance(effect, ticks, level, true, false, true), by);
	}

	/** Heals {@code body}; whether it was hurt at all. */
	static boolean heal(LivingEntity body, float amount) {
		if (body.getHealth() >= body.getMaxHealth()) {
			return false;
		}
		body.heal(amount);
		return true;
	}

	/** Fills {@code player}'s lungs if they're under water with less than half a breath left; whether it did. */
	static boolean breathe(ServerPlayer player) {
		if (player.getAirSupply() >= player.getMaxAirSupply() / 2 || !player.level().getFluidState(BlockPos.containing(player.getEyePosition())).is(FluidTags.WATER)) {
			return false;
		}
		player.setAirSupply(player.getMaxAirSupply());
		return true;
	}

	// ---- looks and sounds ---------------------------------------------------------------------------------------------

	static void motes(ServerLevel level, LivingEntity body, int color, int count) {
		motes(level, body, MagicFx.wisp(color, 0.8F), count);
	}

	static void motes(ServerLevel level, LivingEntity body, ParticleOptions what, int count) {
		level.sendParticles(what, body.getX(), body.getY(0.6), body.getZ(), count, 0.3, 0.45, 0.3, 0.02);
	}

	/** Where a power leaves {@code player}: over the breastbone, where the wreath hangs. */
	static Vec3 chest(LivingEntity player) {
		return player.position().add(0.0, player.getBbHeight() * 0.7, 0.0).add(Vec3.directionFromRotation(0.0F, player.getYRot()).scale(0.35));
	}

	static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch);
	}
}
