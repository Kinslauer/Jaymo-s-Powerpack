package com.jaymospowers.mixin;

import com.jaymospowers.core.fx.MagicFx;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Balkon's boomerang, polished (Andy's pick from the Avatar Addon list, 2026-12-09: "Polish Balkon's boomerang"; the
 * Addon's own move is a spell reflect, so only the name is shared). Balkon's models and its own return stay as they are:
 * <ul>
 * <li>a wider curve: thrown, it swings off to the side as it goes out, so it comes back round in an arc;</li>
 * <li>it cuts through: a hit no longer stops it dead. It strikes each thing once going out and once coming back;</li>
 * <li>a spin trail behind it in its material's colour;</li>
 * <li>the catch: the thrower's hand snaps up to take it, with a slap.</li>
 * </ul>
 */
@Mixin(targets = "ckathode.weaponmod.entity.projectile.EntityBoomerang")
abstract class WeaponModBoomerangMixin {
	/** How hard it swings off to the side going out (blocks a tick, at full strength), and for how many ticks. */
	@Unique
	private static final double CURVE = 0.055;
	@Unique
	private static final int CURVE_TICKS = 14;

	@Unique
	private final Set<Integer> jaymospowers$hitOut = new HashSet<>();
	@Unique
	private final Set<Integer> jaymospowers$hitBack = new HashSet<>();
	@Unique
	private Vec3 jaymospowers$last;
	@Unique
	private Vec3 jaymospowers$flying;

	/** How strongly it still flies (WeaponMod's own; 0 once it has fallen). */
	@Shadow
	public float floatStrength;

	@Inject(method = "tick", at = @At("TAIL"))
	private void jaymospowers$curveAndTrail(CallbackInfo ci) {
		AbstractArrow self = (AbstractArrow) (Object) this;
		if (!(self.level() instanceof ServerLevel level) || this.floatStrength <= 0.0F || self.getOwner() == null) {
			this.jaymospowers$last = null;
			return;
		}
		Vec3 v = self.getDeltaMovement();
		if (self.tickCount <= CURVE_TICKS && !this.jaymospowers$returning(self)) {
			// the swing out to the thrower's left, so it comes back round
			Vec3 side = v.cross(new Vec3(0.0, 1.0, 0.0));
			if (side.lengthSqr() > 1.0E-6) {
				self.setDeltaMovement(v.add(side.normalize().scale(-CURVE * Math.min(1.0F, this.floatStrength))));
			}
		}
		Vec3 now = self.position();
		if (this.jaymospowers$last != null && this.jaymospowers$last.distanceToSqr(now) > 0.01) {
			MagicFx.stroke(level, this.jaymospowers$last, now, null, 0.22F, jaymospowers$colour(self), 4);
		}
		this.jaymospowers$last = now;
	}

	/** Whether it is on its way back (heading toward its thrower). */
	@Unique
	private boolean jaymospowers$returning(AbstractArrow self) {
		Entity owner = self.getOwner();
		return owner != null && self.getDeltaMovement().dot(owner.position().subtract(self.position())) > 0.0;
	}

	/** Its material's colour, from the item's id ({@code weaponmod:boomerang.<material>}). */
	@Unique
	private static int jaymospowers$colour(AbstractArrow self) {
		String path = BuiltInRegistries.ITEM.getKey(self.getPickupItemStackOrigin().getItem()).getPath();
		return switch (path.substring(path.indexOf('.') + 1)) {
			case "stone" -> 0x8F867A;
			case "iron" -> 0xD8DCE0;
			case "gold" -> 0xFFD84A;
			case "diamond" -> 0x6FE3E0;
			case "copper" -> 0xE07A4A;
			case "netherite" -> 0x5A4F54;
			default -> 0xB08A5A;
		};
	}

	/** Each thing is struck once going out and once coming back: past that, it flies through. */
	@Inject(method = "onHitEntity", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$oncePerWay(EntityHitResult hit, CallbackInfo ci) {
		AbstractArrow self = (AbstractArrow) (Object) this;
		Entity target = hit.getEntity();
		if (self.level().isClientSide() || target == self.getOwner()) {
			return;
		}
		Set<Integer> struck = this.jaymospowers$returning(self) ? this.jaymospowers$hitBack : this.jaymospowers$hitOut;
		if (!struck.add(target.getId())) {
			ci.cancel();
		}
	}

	/** A hit no longer stops it dead: its flight is kept across WeaponMod's stop, and it comes back as ever. */
	@Inject(method = "onHitEntity", at = @At(value = "INVOKE",
		target = "Lckathode/weaponmod/entity/projectile/EntityBoomerang;lerpMotion(Lnet/minecraft/world/phys/Vec3;)V"), require = 0)
	private void jaymospowers$beforeStop(EntityHitResult hit, CallbackInfo ci) {
		this.jaymospowers$flying = ((AbstractArrow) (Object) this).getDeltaMovement();
	}

	@Inject(method = "onHitEntity", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
		target = "Lckathode/weaponmod/entity/projectile/EntityBoomerang;lerpMotion(Lnet/minecraft/world/phys/Vec3;)V"), require = 0)
	private void jaymospowers$keepFlying(EntityHitResult hit, CallbackInfo ci) {
		if (this.jaymospowers$flying != null) {
			AbstractArrow self = (AbstractArrow) (Object) this;
			self.setDeltaMovement(this.jaymospowers$flying.scale(0.85));
			self.needsSync = true;
			this.jaymospowers$flying = null;
		}
	}

	/** The catch: the thrower's hand snaps up to take it. */
	@Inject(method = "onHitEntity", at = @At(value = "INVOKE",
		target = "Lckathode/weaponmod/entity/projectile/EntityBoomerang;onItemPickup(Lnet/minecraft/world/entity/player/Player;)V"), require = 0)
	private void jaymospowers$caught(EntityHitResult hit, CallbackInfo ci) {
		if (hit.getEntity() instanceof Player player && player.level() instanceof ServerLevel level) {
			player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.8F, 1.4F);
			MagicFx.ring(level, player.getEyePosition().add(player.getLookAngle().scale(0.6)).add(0.0, -0.3, 0.0), player.getLookAngle(), 0.4F,
				jaymospowers$colour((AbstractArrow) (Object) this), 4);
		}
	}
}
