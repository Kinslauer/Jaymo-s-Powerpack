package com.jaymoskingdoms.mixin.heritage;

import com.jaymoskingdoms.Heritage;
import com.jaymoskingdoms.monsters.MonsterWays;
import net.minecraft.world.entity.monster.Enderman;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * (0.7.106) An Endborn's stare doesn't anger an enderman ({@link Heritage}): to it, they're kin. (Andy's monster pick a5) Nor
 * does a hooded or masked face ({@link MonsterWays#faceHidden}); and a stare that angers one tells it where it came from, to
 * search there once it loses them ({@link MonsterWays#staredAt}).
 */
@Mixin(Enderman.class)
abstract class EndermanStareMixin {
	@Inject(method = "isBeingStaredBy", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$kin(Player player, CallbackInfoReturnable<Boolean> cir) {
		if (Heritage.is(player, Heritage.Kind.ENDBORN) || MonsterWays.faceHidden(player)) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "isBeingStaredBy", at = @At("RETURN"))
	private void jaymoskingdoms$staredFrom(Player player, CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValueZ()) {
			MonsterWays.staredAt((Enderman) (Object) this, player);
		}
	}
}
