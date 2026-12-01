package com.jaymoskingdoms.client.mixin.beezz;

import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

/** What one recipe on the crafting wheel makes. */
@Pseudo
@Mixin(targets = "land.beezz.craft.Recipes$Option", remap = false)
public interface BeezzOptionAccessor {
	@Accessor("result")
	ItemStack jaymoskingdoms$result();
}
