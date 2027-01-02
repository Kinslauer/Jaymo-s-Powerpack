package com.jaymospowers.client.mixin;

import it.unimi.dsi.fastutil.objects.Reference2ObjectMap;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.PatchedDataComponentMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** What a stack has besides its item's own components: a copy of it shares this until either is changed. */
@Mixin(PatchedDataComponentMap.class)
public interface ComponentPatchAccessor {
	@Accessor("patch")
	Reference2ObjectMap<DataComponentType<?>, Object> jaymospowers$patch();
}
