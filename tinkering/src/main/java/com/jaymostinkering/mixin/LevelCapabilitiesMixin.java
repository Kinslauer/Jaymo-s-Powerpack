package com.jaymostinkering.mixin;

import com.jaymostinkering.neo.common.extensions.ILevelExtension;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;

/** Adds {@link ILevelExtension}'s capability lookups to levels */
@Mixin(Level.class)
public abstract class LevelCapabilitiesMixin implements ILevelExtension {}
