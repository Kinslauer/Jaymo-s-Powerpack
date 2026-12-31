package com.jaymoskingdoms.mixin.hordes;

import com.jaymoskingdoms.night.undead.BoneBodies;
import com.jaymoskingdoms.night.undead.RisenBodies;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A zombie or skeleton in one of our bodies goes by its own name ({@link RisenBodies#name}, {@link BoneBodies#name}); a name tag still wins. */
@Mixin(Entity.class)
abstract class RisenBodyNameMixin {
	@Inject(method = "getTypeName", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$risenBodyName(CallbackInfoReturnable<Component> cir) {
		Component name = RisenBodies.name((Entity) (Object) this);
		if (name == null) {
			name = BoneBodies.name((Entity) (Object) this);
		}
		if (name != null) {
			cir.setReturnValue(name);
		}
	}
}
