package com.jaymoskingdoms.mixin.speed;

import com.jaymoskingdoms.speed.SpreadSave;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A level's chunks and creatures go to {@link SpreadSave} while an autosave is being spread. */
@Mixin(ServerLevel.class)
abstract class LevelSaveMixin {
	@WrapWithCondition(method = "save", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerChunkCache;save(Z)V"))
	private boolean jaymoskingdoms$chunks(ServerChunkCache chunks, boolean flush) {
		return flush || !SpreadSave.chunks((ServerLevel) (Object) this);
	}

	@WrapWithCondition(method = "save", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/entity/PersistentEntitySectionManager;autoSave()V"))
	private boolean jaymoskingdoms$creatures(PersistentEntitySectionManager<?> creatures) {
		return !SpreadSave.creatures((ServerLevel) (Object) this, (SpreadSave.Creatures) creatures);
	}
}
