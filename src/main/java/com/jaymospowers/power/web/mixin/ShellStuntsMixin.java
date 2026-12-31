package com.jaymospowers.power.web.mixin;

import com.jaymospowers.power.web.BlackShell;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.BambooStalkBlock;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.PitcherCropBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Nothing grows on the Overworld once the black has shut half the sky ({@link BlackShell#stunts}). What's planted waits; it doesn't die. */
@Mixin({CropBlock.class, StemBlock.class, SweetBerryBushBlock.class, CocoaBlock.class, PitcherCropBlock.class, SaplingBlock.class, SugarCaneBlock.class, BambooStalkBlock.class, CactusBlock.class})
abstract class ShellStuntsMixin {
	@Inject(method = "randomTick", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$noSun(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo ci) {
		if (BlackShell.stunts(level, pos)) {
			ci.cancel();
		}
	}
}
