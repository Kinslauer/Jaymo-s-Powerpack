package com.jaymoskingdoms.mixin.speed;

import com.jaymoskingdoms.speed.SpreadSave;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.level.entity.EntitySectionStorage;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The game asks for a section by this one call whenever a creature is put into it: walking, spawned or loaded. */
@Mixin(EntitySectionStorage.class)
abstract class CreatureMovesMixin implements SpreadSave.Moves {
	@Unique
	@Nullable
	private LongLinkedOpenHashSet jaymoskingdoms$tell;

	@Override
	public void jaymoskingdoms$tell(@Nullable LongLinkedOpenHashSet chunks) {
		this.jaymoskingdoms$tell = chunks;
	}

	@Inject(method = "getOrCreateSection", at = @At("HEAD"))
	private void jaymoskingdoms$cameIn(long section, CallbackInfoReturnable<EntitySection<?>> cir) {
		if (this.jaymoskingdoms$tell != null) {
			this.jaymoskingdoms$tell.add(ChunkPos.pack(SectionPos.x(section), SectionPos.z(section)));
		}
	}
}
