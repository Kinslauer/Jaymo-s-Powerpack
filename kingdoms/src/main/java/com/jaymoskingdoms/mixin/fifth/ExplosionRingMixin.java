package com.jaymoskingdoms.mixin.fifth;

import com.jaymoskingdoms.fight.blasts.BlastWave;
import com.jaymoskingdoms.fight.combat.Deafened;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ServerExplosion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Any explosion (a creeper's, TNT, a spell's) rings the ears of the players near it ({@link Deafened#blast}); once it has
 * gone off, its shockwave lifts the bodies round it and concusses whoever was right beside a big one ({@link BlastWave}),
 * and its smoke goes up ({@link com.jaymoskingdoms.fight.blasts.BlastSmoke}).
 */
@Mixin(ServerExplosion.class)
abstract class ExplosionRingMixin {
	@Inject(method = "explode", at = @At("HEAD"))
	private void jaymoskingdoms$ring(CallbackInfoReturnable<Integer> cir) {
		ServerExplosion self = (ServerExplosion) (Object) this;
		ServerLevel level = self.level();
		Deafened.blast(level, self.center(), self.radius());
		com.jaymoskingdoms.world.animals.AnimalFright.blast(level, self.center(), self.radius());
	}

	@Inject(method = "explode", at = @At("RETURN"))
	private void jaymoskingdoms$wave(CallbackInfoReturnable<Integer> cir) {
		BlastWave.explosion((ServerExplosion) (Object) this);
		// a ship in the air has her bag torn by it
		com.jaymoskingdoms.SkyShips.blast((ServerExplosion) (Object) this);
		// and its fireball, cloud and dust, Incoming's way
		com.jaymoskingdoms.fight.blasts.BlastSmoke.explosion((ServerExplosion) (Object) this);
		// (Disasterpiece picks, x-wave) the biggest send a ring out across the land
		com.jaymoskingdoms.disasters.Shockwaves.explosion((ServerExplosion) (Object) this);
	}
}
