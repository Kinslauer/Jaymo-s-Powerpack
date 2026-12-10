package com.jaymoskitchen.rest.mixin;

import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Lying down on the floor ({@link com.jaymoskitchen.rest.LieDown}) restarts a player's sleep counter, as a bed does. */
@Mixin(Player.class)
public interface PlayerSleepAccessor {
	@Accessor("sleepCounter")
	void jaymoskitchen$setSleepCounter(int ticks);
}
