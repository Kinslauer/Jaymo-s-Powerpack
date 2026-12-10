package com.jaymospowers.power.nanite.mixin;

import net.minecraft.world.entity.decoration.Mannequin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** A decoy is a mannequin with your skin: without the "Mannequin" label a mannequin shows under its name. */
@Mixin(Mannequin.class)
public interface MannequinAccess {
	@Invoker("setHideDescription")
	void nanotech$hideDescription(boolean hide);
}
