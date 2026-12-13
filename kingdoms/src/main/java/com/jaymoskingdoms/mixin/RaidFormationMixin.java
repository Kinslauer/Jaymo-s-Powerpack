package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.RaidFormation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.raid.Raid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Raid.class)
abstract class RaidFormationMixin {
	@Unique private final RaidFormation jaymoskingdoms$formation = new RaidFormation();

	@Inject(method = "tick", at = @At("TAIL"))
	private void jaymoskingdoms$formUp(ServerLevel level, CallbackInfo ci) {
		jaymoskingdoms$formation.wave(level, (Raid)(Object)this);
	}
}
