// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.mixin;

import com.jaymoskingdoms.graveyard.init.TGTags;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.TreeFeature;
import net.minecraft.world.level.levelgen.feature.foliageplacers.FoliagePlacer;

@Mixin(TreeFeature.class)
public class TreeFeatureMixin {
    @Inject(method = "doPlace(Lnet/minecraft/world/level/WorldGenLevel;Lnet/minecraft/util/RandomSource;Lnet/minecraft/core/BlockPos;Ljava/util/function/BiConsumer;Ljava/util/function/BiConsumer;Lnet/minecraft/world/level/levelgen/feature/foliageplacers/FoliagePlacer$FoliageSetter;)Z", at = @At(value = "HEAD"), cancellable = true)
    private void noTreesInStructuresGenerate(
            WorldGenLevel world,
            RandomSource random,
            BlockPos pos,
            BiConsumer<BlockPos, BlockState> rootPlacerReplacer,
            BiConsumer<BlockPos, BlockState> trunkPlacerReplacer,
            FoliagePlacer.FoliageSetter blockPlacer,
            CallbackInfoReturnable<Boolean> cir
    ) {
        BlockState state = world.getBlockState(pos.below());

        if (state.is(TGTags.NATURAL_HELPER_BLOCKS)) {
            cir.setReturnValue(false);
        }
    }

}

