package com.jaymospowers.power.nanite.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.List;
import com.jaymospowers.power.nanite.form.SwarmRules;
import com.jaymospowers.power.nanite.form.ThrustRules;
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
	 * Dying: what was formed from inside your nanites goes back in before anything is dropped or put on your body, and the
	 * box that was inside goes where the rest went (see InsideServer.dying).
	 */
	@WrapOperation(method = "dropAllDeathLoot",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;dropEquipment(Lnet/minecraft/server/level/ServerLevel;)V"))
	private void nanotech$insideDying(final LivingEntity self, final net.minecraft.server.level.ServerLevel level, final Operation<Void> original) {
		if (!(self instanceof ServerPlayer player)) {
			original.call(self, level);
			return;
		}
		com.jaymospowers.power.nanite.server.InsideServer.dying(player);
		original.call(self, level);
		com.jaymospowers.power.nanite.server.InsideServer.dropped(player);
	}

	/**
	 * A hit with the empty hand knocks a shield down the way its weapon would (the game only asks the item really in the
	 * hand): the axe inside, taking over a hit on something blocking (see PlayerMixin.nanotech$bladeWeapon).
	 */
	@ModifyReturnValue(method = "getSecondsToDisableBlocking", at = @At("RETURN"))
	private float nanotech$bladeKnocksShields(final float original) {
		if (original > 0.0F || !((Object) this instanceof Player player) || !player.getMainHandItem().isEmpty()) {
			return original;
		}
		final net.minecraft.world.item.component.Weapon weapon = player.getWeaponItem().get(net.minecraft.core.component.DataComponents.WEAPON);
		return weapon != null ? weapon.disableBlockingForSeconds() : original;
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
			if (SwarmRules.flying(player) || ThrustRules.flying(player) || com.jaymospowers.power.nanite.form.GrappleRules.grappling(player)) {
				return false; // a swarm or a flyer on thrusters can't open a wing, not even a real elytra (change back first)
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

	/**
	 * Gliding with no elytra means the nanite glider: use its own, gentler flight instead of the elytra dive (with an elytra
	 * inside your nanites, the elytra's own flight).
	 */
	@Inject(method = "updateFallFlyingMovement", at = @At("HEAD"), cancellable = true)
	private void nanotech$gliderFlight(final Vec3 movement, final CallbackInfoReturnable<Vec3> cir) {
		this.nanotech$lastFlight = movement;
		if ((Object) this instanceof Player player && !FormRules.hasRealGlider(player) && FormRules.elytraInside(player).isEmpty()
				&& !com.jaymospowers.power.arsenal.Riftstrider.active(player)) {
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
		if (NanoAttachments.get(player).feature(NanoFeatures.CUSHION) && !NanoAttachments.get(player).chilled() && !com.jaymospowers.power.nanite.form.EnergyRules.fair(player)) {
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
			// (Rubber-folk bouncing off the landing: it doesn't hurt)
			if (com.jaymospowers.power.nanite.form.RubberRules.bouncing(player)) {
				return 0;
			}
			// (nanite legs, standing or risen, take a fall like springs: Andy's pick l4)
			if (com.jaymospowers.power.nanite.form.NanoArms.legs(player)) {
				return 0;
			}
			return Math.round(NanoServer.soften(player, damage, false));
		}
		// the Mad Tinkerer and the other nanite folk land the nanites' way (Andy's nanite pick D9)
		if (damage > 0 && !((LivingEntity) (Object) this).level().isClientSide() && com.jaymospowers.power.nanite.server.NanoNpcs.nanite((LivingEntity) (Object) this)) {
			return com.jaymospowers.power.nanite.server.NanoNpcs.landed((LivingEntity) (Object) this, damage);
		}
		return damage;
	}

	// (the wall climber's own travel is gone: the six arms walk you by the Octo arm walk's rules, NanoArms)

	/** A swarm doesn't jump (jump makes it rise, see SwarmRules), and neither does a player behind a shield wall. */
	@Inject(method = "jumpFromGround", at = @At("HEAD"), cancellable = true)
	private void nanotech$swarmNoJump(final CallbackInfo ci) {
		if ((Object) this instanceof Player player && (SwarmRules.flying(player) || ThrustRules.flying(player) || com.jaymospowers.power.nanite.form.GrappleRules.grappling(player)
			|| NanoAttachments.get(player).form() == NanoForm.WALL || NanoAttachments.get(player).form() == NanoForm.PLATFORM
			|| NanoAttachments.get(player).form() == NanoForm.SAY)) {
			ci.cancel();
		}
	}

	/** How deep a nanite boat's floor sits under the water (blocks). */
	private static final double FLOAT_DEPTH = 0.18;

	@Shadow
	protected int fallFlyTicks;

	@Shadow
	protected abstract boolean canGlide();

	/**
	 * A nanite glider is no item, so a server tick of nanite gliding skips the wear step altogether: it would pick a glider to
	 * wear down from an empty list, and Trinkets wraps that step with its own pick that crashes the server on an empty list.
	 * The rest of the game's step is kept as it is.
	 */
	@Inject(method = "updateFallFlying", at = @At("HEAD"), cancellable = true)
	private void nanotech$nanoGlideNoWear(final CallbackInfo ci) {
		if (!((Object) this instanceof Player player) || player.level().isClientSide() || FormRules.hasRealGlider(player)
			|| !FormRules.canNanoGlide(player) || !this.canGlide()) {
			return;
		}
		player.checkFallDistanceAccumulation();
		if ((this.fallFlyTicks + 1) % 10 == 0) {
			player.gameEvent(net.minecraft.world.level.gameevent.GameEvent.ELYTRA_GLIDE);
		}
		ci.cancel();
	}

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

	/**
	 * Flying on the limb thrusters (ThrustRules), your whole body is out in the open on streams of cubes: hits land harder
	 * ({@link ThrustRules#LIMBS_HURT} times). A big one also drops you (NanoServer, after the damage).
	 */
	@org.spongepowered.asm.mixin.injection.ModifyVariable(method = "hurtServer", at = @At("HEAD"), argsOnly = true)
	private float nanotech$limbThrustersHurt(final float damage) {
		return (Object) this instanceof ServerPlayer player && ThrustRules.flying(player) && ThrustRules.limbs(NanoAttachments.get(player))
			? damage * ThrustRules.LIMBS_HURT : damage;
	}
	@ModifyReturnValue(method = "getItemBlockingWith", at = @At("RETURN"))
	private ItemStack nanotech$shield(ItemStack stack) {
		if (stack == null && (Object) this instanceof net.minecraft.world.entity.player.Player player
			&& com.jaymospowers.power.nanite.server.SuitSkin.blocking(player)) {
			return new ItemStack(net.minecraft.world.item.Items.SHIELD);
		}
		return stack;
	}

	@com.llamalad7.mixinextras.injector.ModifyExpressionValue(method = "hurtServer",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;applyItemBlocking(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;F)F"))
	private float nanotech$payBlock(float blocked, net.minecraft.server.level.ServerLevel level, net.minecraft.world.damagesource.DamageSource source, float damage) {
		if (blocked > 0 && (Object) this instanceof ServerPlayer player
			&& com.jaymospowers.power.nanite.server.SuitSkin.blocking(player)) {
			com.jaymospowers.power.nanite.server.NanoServer.shieldHit(player, source, blocked);
			com.jaymospowers.power.nanite.server.NaniteDeeds.held(player, blocked);
		}
		return blocked;
	}

	/** A sealed nanite suit (helmet + chest, with air left) keeps lingering poison clouds out. */
	@Inject(method = "addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z", at = @At("HEAD"), cancellable = true)
	private void nanotech$sealedPoisonCloud(final net.minecraft.world.effect.MobEffectInstance effect,
		final net.minecraft.world.entity.@org.jspecify.annotations.Nullable Entity source, final CallbackInfoReturnable<Boolean> cir) {
		if (source instanceof net.minecraft.world.entity.AreaEffectCloud
			&& effect.is(net.minecraft.world.effect.MobEffects.POISON)
			&& (Object) this instanceof ServerPlayer player
			&& com.jaymospowers.power.nanite.server.SuitSeal.protectsAir(player)) {
			com.jaymospowers.power.nanite.server.SuitSeal.markHazard(player);
			cir.setReturnValue(false);
		}
	}
}
