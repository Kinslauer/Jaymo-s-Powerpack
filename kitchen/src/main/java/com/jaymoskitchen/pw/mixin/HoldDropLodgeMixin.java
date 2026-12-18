package com.jaymoskitchen.pw.mixin;

import com.jaymoskitchen.pw.armory.Lodged;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Kitchen's copy of Powers' (for Vanilla+). Hold Drop to Throw KKP (optional, shipped unchanged): its hold-Q weapon throw hurt what it struck and then bounced off
 * like a trident (Andy, 2026-12-18: "i hit an npc and it bounced off, he was fine"). Now a blade with an edge or a point
 * thrown with at least half a charge ({@link Lodged#STICK_CHARGE}) stays in whoever it hurt, where it struck, or their
 * armour turns it to their feet ({@link Lodged#stickThrown}), as the combat-mode throw does. Just before KKP decides
 * whether the throw is spent or bounces back (it reads {@code endless} there on every path that has struck).
 */
@Pseudo
@Mixin(targets = "dev.kkp.holddrop.mc.ThrownWeapon", remap = false)
abstract class HoldDropLodgeMixin {
	@Shadow
	private float power;

	@Shadow
	public abstract net.minecraft.world.item.ItemStack getItem();

	/** Whether the blow just struck landed. */
	@Unique
	private boolean jaymoskitchen$hurt;

	@WrapOperation(method = "onHitEntity", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/entity/Entity;hurtOrSimulate(Lnet/minecraft/world/damagesource/DamageSource;F)Z"), require = 0)
	private boolean jaymoskitchen$noteHurt(Entity entity, DamageSource source, float amount, Operation<Boolean> original) {
		boolean hurt = original.call(entity, source, amount);
		this.jaymoskitchen$hurt = hurt;
		return hurt;
	}

	@Inject(method = "onHitEntity", at = @At(value = "FIELD", target = "Ldev/kkp/holddrop/mc/ThrownWeapon;endless:Z", opcode = org.objectweb.asm.Opcodes.GETFIELD),
		cancellable = true, require = 0)
	private void jaymoskitchen$stick(EntityHitResult hit, CallbackInfo ci) {
		boolean hurt = this.jaymoskitchen$hurt;
		this.jaymoskitchen$hurt = false;
		Entity self = (Entity) (Object) this;
		if (hurt && this.power >= Lodged.STICK_CHARGE && hit.getEntity() instanceof LivingEntity living
			&& Lodged.stickThrown(self, living, this.getItem(), hit.getLocation(), self.getDeltaMovement())) {
			ci.cancel();
		}
	}
}
