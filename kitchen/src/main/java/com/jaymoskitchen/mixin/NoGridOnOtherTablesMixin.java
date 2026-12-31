package com.jaymoskitchen.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Only the crafting table itself keeps a grid ({@link CraftingTableBlockMixin}), but the smithing table is a crafting
 * table by class, so new land wrote down a grid to be made for each one it placed. When the land loaded there was none to
 * make, and the log got a warning for every smithing table in every new town. None is written down for them any more.
 */
@Mixin(ChunkAccess.class)
abstract class NoGridOnOtherTablesMixin {
	@Shadow
	@Final
	protected ChunkPos chunkPos;

	@Inject(method = "setBlockEntityNbt", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$onlyTheCraftingTable(CompoundTag tag, CallbackInfo ci) {
		BlockPos pos = BlockEntity.getPosFromTag(chunkPos, tag);
		BlockState state = ((ChunkAccess) (Object) this).getBlockState(pos);
		if (state.getBlock() instanceof CraftingTableBlock && !state.is(Blocks.CRAFTING_TABLE)) {
			ci.cancel();
		}
	}
}
