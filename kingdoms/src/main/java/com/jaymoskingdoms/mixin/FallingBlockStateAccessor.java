package com.jaymoskingdoms.mixin;

import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Sets what a falling block is made of, for a block thrown by a blast ({@link com.jaymoskingdoms.fight.blasts.ThrownBlock}). */
@Mixin(FallingBlockEntity.class)
public interface FallingBlockStateAccessor {
	@Accessor("blockState")
	void jaymoskingdoms$setBlockState(BlockState state);
}
