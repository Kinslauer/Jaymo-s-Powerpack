package com.jaymoskingdoms.mixin.speed;

import com.jaymoskingdoms.speed.InsideBlocks;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Keeps {@link InsideBlocks}' answer on the cube it's about. */
@Mixin(LevelChunkSection.class)
abstract class CubeKindsMixin implements InsideBlocks.Cube {
	@Unique
	@Nullable
	private Object jaymoskingdoms$list;
	@Unique
	private int jaymoskingdoms$size;
	@Unique
	private boolean jaymoskingdoms$acts;

	@Override
	public int jaymoskingdoms$acts(Object list, int size) {
		return this.jaymoskingdoms$list != list || this.jaymoskingdoms$size != size ? -1 : this.jaymoskingdoms$acts ? 1 : 0;
	}

	@Override
	public void jaymoskingdoms$keep(Object list, int size, boolean acts) {
		this.jaymoskingdoms$list = list;
		this.jaymoskingdoms$size = size;
		this.jaymoskingdoms$acts = acts;
	}
}
