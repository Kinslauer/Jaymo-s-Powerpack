package com.jaymostinkering.mixin;

import com.jaymostinkering.neo.common.extensions.IItemStackExtension;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

/** Adds {@link IItemStackExtension}'s capability lookups to item stacks */
@Mixin(ItemStack.class)
public abstract class ItemStackCapabilitiesMixin implements IItemStackExtension {}
