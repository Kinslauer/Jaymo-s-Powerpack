package com.jaymospowers.power.nanite.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.List;
import com.jaymospowers.power.nanite.form.BallRules;
import com.jaymospowers.power.nanite.form.SwarmRules;
import com.jaymospowers.power.nanite.form.ThrustRules;
import com.jaymospowers.power.nanite.form.ClimbRules;
import com.jaymospowers.power.nanite.form.FormRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.server.NanoServer;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Util;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Lets a player glide with no elytra when the nanite glider is on, using the game's own
 * elytra flight. Also stops the game trying to wear down an elytra that isn't there.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
	@Shadow
	protected abstract double getEffectiveGravity();

	/**
	 * The ball rolls with its own feel: it builds speed slowly, keeps it, turns wide, and in the air it keeps
	 * flying the way it was going. Bounces happen as it hits things (see EntityMixin).
	 */
	@Inject(method = "travelInAir", at = @At("HEAD"), cancellable = true)
	private void nanotech$ballRoll(final Vec3 input, final CallbackInfo ci) {
		if (!((Object) this instanceof Player player) || !BallRules.rolling(player)) {
			return;
		}
		final boolean ground = player.onGround();
		final BlockPos below = player.getBlockPosBelowThatAffectsMyMovement();
		final float blockFriction = ground ? player.level().getBlockState(below).getBlock().getFriction() : 0.6F;
		// steering: the keys turn the roll (less on ice, and less in the air)
		final float yaw = player.getYRot() * Mth.DEG_TO_RAD;
		final double wishX = input.x * Mth.cos(yaw) - input.z * Mth.sin(yaw);
		final double wishZ = input.z * Mth.cos(yaw) + input.x * Mth.sin(yaw);
		player.setDeltaMovement(BallRules.steer(player.getDeltaMovement(), wishX, wishZ,
			ground ? BallRules.TURN * Math.min(1.0, BallRules.grip(blockFriction)) : BallRules.AIR_TURN));
		player.moveRelative((float) (ground ? BallRules.ROLL_PUSH * BallRules.grip(blockFriction) : BallRules.AIR_PUSH), input);
		player.move(MoverType.SELF, player.getDeltaMovement());
		final Vec3 moved = player.getDeltaMovement();
		double fall = moved.y;
		if (!player.level().isClientSide() || player.level().hasChunkAt(below)) {
			fall -= this.getEffectiveGravity();
		} else if (player.getY() > player.level().getMinY()) {
			fall = -0.1;
		} else {
			fall = 0.0;
		}
		final double keep = ground ? BallRules.rollKeep(blockFriction) : BallRules.AIR_KEEP;
		player.setDeltaMovement(moved.x * keep, fall * BallRules.AIR_FALL_KEEP, moved.z * keep);
		ci.cancel();
	}

	/** A nanite body flows up steps and ledges instead of stopping at them (see FlowRules). */
	@ModifyReturnValue(method = "maxUpStep", at = @At("RETURN"))
	private float nanotech$flowStep(final float original) {
		return (Object) this instanceof Player player ? com.jaymospowers.power.nanite.form.FlowRules.step(player, original) : original;
	}

	/**
	 * Streaming through bars, fences, leaves and the holes in doors: your own game works out each tick whether you're
	 * pushing into one (see SlipRules), before you move. Inside one you go a little slower (squeezing through).
	 */
	@Inject(method = "travel", at = @At("HEAD"))
	private void nanotech$slipCheck(final Vec3 travelInput, final CallbackInfo ci) {
		if ((Object) this instanceof Player player && player.isLocalPlayer()) {
			com.jaymospowers.power.nanite.form.SlipRules.clientTick(player, travelInput);
			com.jaymospowers.power.nanite.form.FlowRules.clientTick(player, travelInput);
		}
	}

	@ModifyReturnValue(method = "canGlide", at = @At("RETURN"))
	private boolean nanotech$nanoGlider(final boolean original) {
		if ((Object) this instanceof Player player) {
			if (BallRules.rolling(player) || SwarmRules.flying(player) || ThrustRules.flying(player) || com.jaymospowers.power.nanite.form.GrappleRules.grappling(player)) {
				return false; // a ball, a swarm or a flyer on thrusters can't open a wing, not even a real elytra (change back first)
			}
			if (!original) {
				return FormRules.canNanoGlide(player);
			}
		}
		return original;
	}

	/**
	 * A boat floats: in water, the body is pushed up until it sits a little below the surface,
	 * instead of slowly sinking the way swimming players do.
	 */
	@Inject(method = "travelInWater", at = @At("TAIL"))
	private void nanotech$boatFloats(final Vec3 input, final double baseGravity, final boolean isFalling, final double oldY, final CallbackInfo ci) {
		if (!((Object) this instanceof Player player) || NanoAttachments.get(player).form() != NanoForm.BOAT) {
			return;
		}
		final Vec3 movement = player.getDeltaMovement();
		if (movement.y > 0.25) {
			return; // climbing out of the water onto a ledge: leave that boost alone
		}
		final double depth = player.getFluidHeight(FluidTags.WATER);
		final double lift = Mth.clamp((depth - FLOAT_DEPTH) * 0.12, -0.03, 0.06);
		player.setDeltaMovement(movement.x, movement.y * 0.5 + lift, movement.z);
	}

	/** Which way we were flying just before this tick (so a wall crash knows which way the splat goes). */
	@Unique
	private Vec3 nanotech$lastFlight = Vec3.ZERO;

	/** Gliding with no elytra means the nanite glider: use its own, gentler flight instead of the elytra dive. */
	@Inject(method = "updateFallFlyingMovement", at = @At("HEAD"), cancellable = true)
	private void nanotech$gliderFlight(final Vec3 movement, final CallbackInfoReturnable<Vec3> cir) {
		this.nanotech$lastFlight = movement;
		if ((Object) this instanceof Player player && !FormRules.hasRealGlider(player)) {
			cir.setReturnValue(FormRules.glide(player, movement));
		}
	}

	/**
	 * Flying into a wall: the game hurts you by how much speed you lost. With the cushion on,
	 * a nanite body doesn't get hurt; it splats instead (bigger the faster you hit).
	 */
	@Inject(method = "handleFallFlyingCollisions", at = @At("HEAD"), cancellable = true)
	private void nanotech$cushionWallCrash(final double speedBefore, final double speedAfter, final CallbackInfo ci) {
		if (!((Object) this instanceof ServerPlayer player) || !player.horizontalCollision) {
			return;
		}
		final double lost = speedBefore - speedAfter; // blocks per tick
		if (lost > 0.15) {
			NanoServer.onWallCrash(player, lost * 20.0, this.nanotech$lastFlight);
		}
		if (NanoAttachments.get(player).feature(NanoFeatures.CUSHION) && !com.jaymospowers.power.nanite.form.EnergyRules.fair(player)) {
			ci.cancel(); // free here (where powers cost energy, the crash is paid for: see below)
		}
	}

	/** Where powers cost energy, the cushion pays for a crash into a wall: 2 energy a point of damage (see NanoServer.soften). */
	@org.spongepowered.asm.mixin.injection.ModifyVariable(method = "handleFallFlyingCollisions", at = @At("STORE"), ordinal = 0)
	private float nanotech$payForCrash(final float damage) {
		if ((Object) this instanceof ServerPlayer player && damage > 0.0F) {
			return NanoServer.soften(player, damage, true);
		}
		return damage;
	}

	/** ...and for a fall (the landing marks itself first: see NanoServer.onLanding). */
	@ModifyReturnValue(method = "calculateFallDamage", at = @At("RETURN"))
	private int nanotech$payForFall(final int damage) {
		if ((Object) this instanceof ServerPlayer player && damage > 0) {
			return Math.round(NanoServer.soften(player, damage, false));
		}
		return damage;
	}

	/** Ticks left before a player who just jumped off (or let go of) a wall can be held by it again. */
	@Unique
	private int nanotech$climbRest;
	/** Was jump held last tick? (A jump only counts when it's pressed, not while it stays held.) */
	@Unique
	private boolean nanotech$jumpWasDown = true;

	/**
	 * The wall climber: while clinging to a wall, nanite strands hold you there with no gravity.
	 * Forward climbs, back goes down, left and right move along the wall, jump leaps off, crouch lets go.
	 */
	@Inject(method = "travel", at = @At("HEAD"), cancellable = true)
	private void nanotech$climb(final Vec3 travelInput, final CallbackInfo ci) {
		if (!((Object) this instanceof Player player)) {
			return;
		}
		final Input input = ClimbRules.input(player);
		final boolean jumpPressed = input.jump() && !this.nanotech$jumpWasDown;
		this.nanotech$jumpWasDown = input.jump();
		if (this.nanotech$climbRest > 0) {
			this.nanotech$climbRest--;
			return;
		}
		if (!ClimbRules.climbing(player)) {
			return;
		}
		final ClimbRules.Wall wall = ClimbRules.wall(player);
		if (wall == null) {
			return; // nothing to hold: fall (the world switches the form back soon)
		}
		if (input.shift()) {
			this.nanotech$climbRest = 8; // let go
			return;
		}
		final Vec3 motion;
		if (jumpPressed) {
			motion = ClimbRules.leap(wall);
			this.nanotech$climbRest = 8;
		} else {
			motion = ClimbRules.climbMotion(player, wall, input);
		}
		player.setDeltaMovement(motion);
		player.move(MoverType.SELF, motion);
		player.resetFallDistance();
		ci.cancel();
	}

	/** A swarm doesn't jump (jump makes it rise, see SwarmRules), and neither does a player behind a shield wall. */
	@Inject(method = "jumpFromGround", at = @At("HEAD"), cancellable = true)
	private void nanotech$swarmNoJump(final CallbackInfo ci) {
		if ((Object) this instanceof Player player && (SwarmRules.flying(player) || ThrustRules.flying(player) || com.jaymospowers.power.nanite.form.GrappleRules.grappling(player)
			|| NanoAttachments.get(player).form() == NanoForm.WALL
			|| NanoAttachments.get(player).form() == NanoForm.SAY)) {
			ci.cancel();
		}
	}

	/** A ball's hops don't get the sprint-jump push forward (holding jump would keep adding speed with every bounce). */
	@WrapOperation(method = "jumpFromGround", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;isSprinting()Z"))
	private boolean nanotech$ballNoSprintJump(final LivingEntity self, final Operation<Boolean> original) {
		return original.call(self) && !(self instanceof Player player && BallRules.rolling(player));
	}

	/** How deep a nanite boat's floor sits under the water (blocks). */
	private static final double FLOAT_DEPTH = 0.18;

	@WrapOperation(
		method = "updateFallFlying",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Util;getRandom(Ljava/util/List;Lnet/minecraft/util/RandomSource;)Ljava/lang/Object;")
	)
	private Object nanotech$noElytraToPick(final List<?> slots, final RandomSource random, final Operation<Object> original) {
		return slots.isEmpty() ? EquipmentSlot.BODY : original.call(slots, random);
	}

	@WrapWithCondition(
		method = "updateFallFlying",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;hurtAndBreak(ILnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/EquipmentSlot;)V")
	)
	private boolean nanotech$onlyDamageRealGliders(final ItemStack stack, final int amount, final LivingEntity owner, final EquipmentSlot slot) {
		return LivingEntity.canGlideUsing(stack, slot);
	}

	/**
	 * A body made of nanites landing a fall doesn't throw up the game's big flat specks of the ground: players' games draw
	 * its own landing (the body giving and its nanites rippling out over the real ground, with a few grains of it).
	 */
	@WrapWithCondition(method = "checkFallDamage", at = @org.spongepowered.asm.mixin.injection.At(value = "INVOKE",
		target = "Lnet/minecraft/server/level/ServerLevel;sendParticles(Lnet/minecraft/core/particles/ParticleOptions;DDDIDDDD)I"))
	private boolean nanotech$noLandingSpecks(final net.minecraft.server.level.ServerLevel level, final net.minecraft.core.particles.ParticleOptions options,
		final double x, final double y, final double z, final int count, final double dx, final double dy, final double dz, final double speed) {
		return !((Object) this instanceof ServerPlayer player && NanoAttachments.get(player).absorbed());
	}
}
