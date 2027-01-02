package com.wope.armorrebalance.core.mixin.client;

import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Player.class)
public interface PlayerAccess {
   @Accessor("jumpTriggerTime")
   int darkscythe$twice();
}
