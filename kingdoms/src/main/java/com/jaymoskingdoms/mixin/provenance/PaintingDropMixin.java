package com.jaymoskingdoms.mixin.provenance;

import com.jaymoskingdoms.Artworks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.painting.Painting;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A painting knocked down that is a work of art drops as that work (its picture and who painted it), not a plain
 * painting; one a player knocks off a realm's wall is a theft ({@link Artworks#dropped}).
 */
@Mixin(Painting.class)
public abstract class PaintingDropMixin {
	@Inject(method = "dropItem", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$dropWork(ServerLevel level, @Nullable Entity breaker, CallbackInfo ci) {
		if (Artworks.dropped((Painting)(Object)this, level, breaker)) {
			ci.cancel();
		}
	}
}
