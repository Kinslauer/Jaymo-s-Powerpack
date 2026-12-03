package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.ChunkReads;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.concurrent.CompletableFuture;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureCheck;
import net.minecraft.world.level.levelgen.structure.StructureCheckResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The server thread waits a limited time for a chunk's saved data in vanilla's structure check ({@link ChunkReads}).
 * Everything else about the check (its caches, datafixing, references) is vanilla's.
 */
@Mixin(StructureCheck.class)
abstract class StructureCheckReadMixin {
	/** While reads are jammed (or this tick's wait is spent): vanilla's answer for a read that failed. */
	@Inject(method = "tryLoadFromStorage", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$skipJammedRead(ChunkPos pos, Structure structure, boolean requireUnreferenced,
		CallbackInfoReturnable<StructureCheckResult> cir) {
		if (ChunkReads.skip()) {
			cir.setReturnValue(StructureCheckResult.CHUNK_LOAD_NEEDED);
		}
	}

	@WrapOperation(method = "tryLoadFromStorage", at = @At(value = "INVOKE", target = "Ljava/util/concurrent/CompletableFuture;join()Ljava/lang/Object;"))
	private Object jaymoskingdoms$timedRead(CompletableFuture<Object> read, Operation<Object> original) {
		return ChunkReads.await(read, original::call);
	}
}
