package com.jaymoskingdoms.mixin.tweaks;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import java.util.stream.Stream;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A chunk that wakes or goes to sleep tells everyone in it one by one, and many of our listeners take someone away as they
 * hear of it (a leftover of an event that ended while they were gone). The game walks its own list while they do, and
 * stopped the server over it: it walks a copy, past whoever is gone by then.
 * <p>
 * (Not required: a mod that brings its own chunk system may have no such walk.)
 */
@Mixin(PersistentEntitySectionManager.class)
abstract class ChunkWakesMixin {
	@ModifyExpressionValue(method = "lambda$updateChunkStatus$0", require = 0, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/level/entity/EntitySection;getEntities()Ljava/util/stream/Stream;"))
	private Stream<? extends EntityAccess> jaymoskingdoms$walkACopy(Stream<? extends EntityAccess> all) {
		return all.toList().stream().filter(e -> !(e instanceof Entity entity) || !entity.isRemoved());
	}
}
