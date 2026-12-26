package com.jaymospowers.mixin;

import com.jaymospowers.core.VariantNbtMatch;
import net.minecraft.advancements.predicates.NbtPredicate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** An entity NBT check that only asks for an animal's variant reads the variant, not a full save ({@link VariantNbtMatch}). */
@Mixin(NbtPredicate.class)
abstract class VariantNbtPredicateMixin {
	@Shadow
	@Final
	private CompoundTag tag;

	@Inject(method = "matches(Lnet/minecraft/world/entity/Entity;)Z", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$variantOnly(Entity entity, CallbackInfoReturnable<Boolean> cir) {
		Boolean known = VariantNbtMatch.matches(this.tag, entity);
		if (known != null) {
			cir.setReturnValue(known);
		}
	}
}
