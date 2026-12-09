package com.jaymospowers.client.power.nanite.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.jaymospowers.client.power.nanite.look.SlipCamera;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** While the camera works out how far back it can go: the slip-through blocks it looks past have no shape (see SlipCamera). */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class SlipCameraShapeMixin {
	@Shadow
	protected abstract BlockState asState();

	@ModifyReturnValue(method = "getVisualShape", at = @At("RETURN"))
	private VoxelShape nanotech$lookPast(final VoxelShape original, final BlockGetter level, final BlockPos pos, final CollisionContext context) {
		return !original.isEmpty() && SlipCamera.looksPast(this.asState(), pos) ? Shapes.empty() : original;
	}
}
