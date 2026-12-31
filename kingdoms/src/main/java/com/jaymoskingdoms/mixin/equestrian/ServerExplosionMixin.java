package com.jaymoskingdoms.mixin.equestrian;

import com.jaymoskingdoms.BlastFright;
import com.jaymoskingdoms.fight.blasts.BlastMend;
import com.jaymoskingdoms.CreeperWard;
import com.jaymoskingdoms.equestrian.Equestrian;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ServerExplosion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** (0.5.34) Horses near a blast may shy ({@link Equestrian#blast}); (0.7.576) villagers who hear it run and guards come ({@link BlastFright}).
 * (0.7.x) Court wizard creeper ward: rewinds creeper explosions inside warded plots (the fizzle is in {@link CreeperWardMixin}). */
@Mixin(ServerExplosion.class)
abstract class ServerExplosionMixin {
	@Inject(method = "explode", at = @At("HEAD"))
	private void jaymoskingdoms$blast(CallbackInfoReturnable<Integer> cir) {
		ServerExplosion self = (ServerExplosion)(Object)this;
		Equestrian.blast(self.level(), self.center(), self.radius());
		BlastFright.heard(self.level(), self.center(), self.getIndirectSourceEntity());
		// (Hoarfrost picks) a cloud of powder off snowy ground
		com.jaymoskingdoms.disasters.SnowGround.blast(self.level(), self.center(), self.radius());
	}

	/** (village mods 2) The blocks a blast is about to break: a settlement's builders note them to put back, or the wild ground heals. */
	@Inject(method = "interactWithBlocks", at = @At("HEAD"))
	private void jaymoskingdoms$note(List<BlockPos> targets, CallbackInfo ci) {
		ServerExplosion self = (ServerExplosion)(Object)this;
		// Court wizard creeper ward: record blocks for rewind (they break, then are restored)
		if (self.getDirectSourceEntity() instanceof Creeper creeper && self.level() instanceof ServerLevel level) {
			CreeperWard.recordRewindBlocks(level, creeper, targets);
		} else if (self.level() instanceof ServerLevel level && self.getBlockInteraction() != net.minecraft.world.level.Explosion.BlockInteraction.KEEP) {
			// any other blast inside a court wizard's ward: what it breaks comes back by itself (WardMend)
			com.jaymoskingdoms.fight.blasts.WardMend.explosion(level, targets);
		}
		BlastMend.noted(self.level(), self.center(), targets, self.getIndirectSourceEntity() instanceof Player);
		// (Andy's destruction picks) a player's blast on a settlement: part of their strike on it
		com.jaymoskingdoms.fight.blasts.Strikes.blast(self.level(), self.center(), self.radius(), targets, self.getIndirectSourceEntity());
	}
}
