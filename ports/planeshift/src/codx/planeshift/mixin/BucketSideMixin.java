package codx.planeshift.mixin;

import codx.planeshift.interact.FarAim;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Planeshift 1.1.1's BucketSideMixin (CC0, Codx), as decompiled, with one change for Jaymo's pack: a bucket emptied by
 * no one (a dispenser passes no entity and no hit) or with no hit is emptied as the game would, instead of looking up a
 * null entity's far aim and crashing the server.
 */
@Mixin(BucketItem.class)
public class BucketSideMixin {
	@WrapMethod(method = "emptyContents")
	private boolean planeshift$emptyOnTheRightSide(LivingEntity entity, Level level, BlockPos pos, BlockHitResult hit,
		Operation<Boolean> original) {
		FarAim aim = entity == null || hit == null ? null : FarAim.of(entity.getUUID());
		if (aim != null && level == aim.level()) {
			BlockPos back = aim.comingBack(hit.getBlockPos(), pos);
			return back == null
				? original.call(entity, level, pos, hit)
				: original.call(entity, aim.here(), back, hit);
		}
		return original.call(entity, level, pos, hit);
	}
}
