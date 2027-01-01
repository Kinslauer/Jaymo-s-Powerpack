package com.jaymoskingdoms.mixin.classtrees;

import com.jaymoskingdoms.player.skills.ArcherSkills;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.TntBlock;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A war bowman's powder keg ({@link ArcherSkills}, the Powder Keg) is a block of TNT set as a trap. Lit by fire, a spark,
 * redstone or a burning arrow, or caught in another blast, it goes up as a keg ({@link ArcherSkills#setOff}: a blast that
 * breaks no blocks) and never as loose TNT, so a keg can't tear up the ground or set off the next keg in a chain. Any other
 * TNT is left to the game.
 */
@Mixin(TntBlock.class)
abstract class ArcherKegMixin {
	@Inject(method = "prime(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;)Z",
		at = @At("HEAD"), cancellable = true)
	private static void jaymoskingdoms$kegLit(Level level, BlockPos pos, @Nullable LivingEntity igniter, ItemStack with,
		CallbackInfoReturnable<Boolean> cir) {
		if (ArcherSkills.setOff(level, pos)) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "wasExploded", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$kegBlown(ServerLevel level, BlockPos pos, Explosion explosion, CallbackInfo ci) {
		if (ArcherSkills.setOff(level, pos)) {
			ci.cancel();
		}
	}
}
