package com.jaymoskingdoms.mixin.fifth;

import com.jaymoskingdoms.monsters.WetCreepers;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.monster.Creeper;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Wet creepers fizzle ({@link WetCreepers}): rain or water soaks one, a soaked one's blast is damp and weak, and lightning
 * only sizzles on a soaked one (it still charges a dry one).
 */
@Mixin(Creeper.class)
abstract class WetCreeperMixin {
	@Shadow
	@Final
	private static EntityDataAccessor<Boolean> DATA_IS_POWERED;

	/** Struck while soaked and not yet charged: the bolt mustn't charge it. */
	@Unique
	private boolean jaymoskingdoms$damp;

	@Inject(method = "tick", at = @At("TAIL"))
	private void jaymoskingdoms$wet(CallbackInfo ci) {
		WetCreepers.tick((Creeper) (Object) this);
	}

	@ModifyArg(method = "explodeCreeper", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/server/level/ServerLevel;explode(Lnet/minecraft/world/entity/Entity;DDDFLnet/minecraft/world/level/Level$ExplosionInteraction;)V"),
		index = 4)
	private float jaymoskingdoms$damp(float radius) {
		return WetCreepers.blast((Creeper) (Object) this, radius);
	}

	@Inject(method = "thunderHit", at = @At("HEAD"))
	private void jaymoskingdoms$struck(ServerLevel level, LightningBolt bolt, CallbackInfo ci) {
		Creeper self = (Creeper) (Object) this;
		this.jaymoskingdoms$damp = WetCreepers.soaked(self) && !self.isPowered();
	}

	@Inject(method = "thunderHit", at = @At("TAIL"))
	private void jaymoskingdoms$sizzled(ServerLevel level, LightningBolt bolt, CallbackInfo ci) {
		if (this.jaymoskingdoms$damp) {
			this.jaymoskingdoms$damp = false;
			Creeper self = (Creeper) (Object) this;
			self.getEntityData().set(DATA_IS_POWERED, false);
			WetCreepers.sizzle(self);
		}
	}
}
