package com.jaymospowers.client.mixin;

import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A key mapping's own down state, before anything that holds keys back reads it ({@code GunKeys}). */
@Mixin(KeyMapping.class)
public interface KeyMappingRawAccess {
	@Accessor("isDown")
	boolean jaymospowers$rawDown();
}
