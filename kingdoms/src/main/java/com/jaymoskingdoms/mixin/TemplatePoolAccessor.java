package com.jaymoskingdoms.mixin;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A jigsaw pool's draw list (each piece repeated by its weight), for {@code EpicHuts}. */
@Mixin(StructureTemplatePool.class)
public interface TemplatePoolAccessor {
	@Accessor("templates")
	ObjectArrayList<StructurePoolElement> jaymoskingdoms$templates();
}
