package com.jaymostinkering.mixin;

import com.jaymostinkering.neo.common.MutableDataComponentHolder;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

/** Adds {@link MutableDataComponentHolder} to item stacks; its methods are all defaults or already on the stack */
@Mixin(ItemStack.class)
public abstract class ItemStackComponentsMixin implements MutableDataComponentHolder {}
