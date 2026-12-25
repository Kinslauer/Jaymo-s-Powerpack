package com.jaymospowers.power.nanite.mixin;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** The creatures an arrow flies on past without hitting (what piercing uses; an arrow slipping through a nanite body too). */
@Mixin(AbstractArrow.class)
public interface AbstractArrowAccessor {
	@Accessor("piercingIgnoreEntityIds")
	@Nullable IntOpenHashSet nanotech$ignored();

	@Accessor("piercingIgnoreEntityIds")
	void nanotech$setIgnored(IntOpenHashSet ignored);

	/** Is it stuck in something? */
	@Invoker("isInGround")
	boolean nanotech$inGround();
}
