package com.jaymospowers.mixin.blockrunner;

import com.bawnorton.mixinsquared.TargetHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Block Runner (Fuzs, MPL-2.0) looks at the block under a living thing every time it steps onto a new block, on the
 * server thread, to set its path and road speed. When that block's chunk is still being made, the look waits for it: on
 * the Deck (2026-12-15 12:25 EST) the server thread stood 3 s in its handler, parked in ServerChunkCache.getChunk for a
 * player at the edge of new land. This skips Block Runner's handler while that chunk isn't loaded yet; the next block
 * the player steps onto looks again. Vanilla's own part of onChangedBlock still runs. Nothing of Block Runner is
 * copied. Without Block Runner (the dev game) the target handler is absent and this applies to nothing
 * ({@code defaultRequire: 0}).
 */
@Mixin(value = LivingEntity.class, priority = 1500)
public abstract class BlockRunnerLoadedOnlyMixin extends Entity {
	private BlockRunnerLoadedOnlyMixin(EntityType<?> type, Level level) {
		super(type, level);
	}

	@TargetHandler(mixin = "fuzs.blockrunner.common.mixin.LivingEntityMixin", name = "onChangedBlock", prefix = "handler")
	@Inject(method = "@MixinSquared:Handler", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$onlyOnLoadedGround(ServerLevel level, BlockPos pos, CallbackInfo originalCi, CallbackInfo ci) {
		BlockPos on = this.getOnPos();
		if (level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(on.getX()),
				SectionPos.blockToSectionCoord(on.getZ())) == null) {
			ci.cancel();
		}
	}
}
