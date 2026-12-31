package com.jaymoskingdoms.mixin.speed;

import com.jaymoskingdoms.speed.InsideBlocks;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A creature in land where no block does anything to whoever is in it doesn't look through them ({@link InsideBlocks}). */
@Mixin(Entity.class)
abstract class InsideBlocksMixin {
	@Shadow
	private Level level;

	@Shadow
	protected abstract AABB makeBoundingBox(Vec3 position);

	@Inject(method = "checkInsideBlocks(Ljava/util/List;Lnet/minecraft/world/entity/InsideBlockEffectApplier$StepBasedCollector;)V", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$nothingThere(List<?> movements, InsideBlockEffectApplier.StepBasedCollector effects, CallbackInfo ci) {
		if (!(this.level instanceof ServerLevel server) || movements.isEmpty()) {
			return;
		}
		Vec3 first = ((InsideBlocks.Step) movements.getFirst()).from();
		double x0 = first.x, y0 = first.y, z0 = first.z, x1 = x0, y1 = y0, z1 = z0;
		for (int i = 0; i < movements.size(); i++) {
			InsideBlocks.Step m = (InsideBlocks.Step) movements.get(i);
			Vec3 a = m.from(), b = m.to();
			x0 = Math.min(x0, Math.min(a.x, b.x));
			y0 = Math.min(y0, Math.min(a.y, b.y));
			z0 = Math.min(z0, Math.min(a.z, b.z));
			x1 = Math.max(x1, Math.max(a.x, b.x));
			y1 = Math.max(y1, Math.max(a.y, b.y));
			z1 = Math.max(z1, Math.max(a.z, b.z));
		}
		// (the body at one end of it all, stretched to the other: every block any of the moves went through is in there)
		AABB swept = this.makeBoundingBox(new Vec3(x0, y0, z0)).expandTowards(x1 - x0, y1 - y0, z1 - z0);
		if (InsideBlocks.nothingActs(server, (Entity) (Object) this, swept)) {
			ci.cancel();
		}
	}
}
