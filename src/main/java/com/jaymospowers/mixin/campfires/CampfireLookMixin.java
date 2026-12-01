package com.jaymospowers.mixin.campfires;

import com.jaymospowers.core.Loaded;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Comfortable Campfires (MIT, Cassian, shipped unchanged) looks every tick for a campfire round each player with
 * Level.getBlockStatesIfLoaded. That counts a chunk still being made as loaded, and reading it held the server thread until
 * it was. The look is now left out while any chunk in its reach isn't ready. Skipped when the mod isn't there or its code
 * has changed.
 */
@Pseudo
@Mixin(targets = "cc.cassian.campfire.ComfortableCampfires", remap = false)
abstract class CampfireLookMixin {
	@WrapOperation(method = "applyPlayerEffects(Lnet/minecraft/world/entity/player/Player;)V", require = 0, remap = false,
		at = @At(value = "INVOKE", remap = false,
			target = "Lnet/minecraft/world/level/Level;getBlockStatesIfLoaded(Lnet/minecraft/world/phys/AABB;)Ljava/util/stream/Stream;"))
	private static Stream<BlockState> jaymospowers$onlyWhereMade(Level level, AABB box, Operation<Stream<BlockState>> original) {
		BlockPos from = BlockPos.containing(box.minX, box.minY, box.minZ), to = BlockPos.containing(box.maxX, box.maxY, box.maxZ);
		return Loaded.made(level, from, to) ? original.call(level, box) : Stream.empty();
	}
}
