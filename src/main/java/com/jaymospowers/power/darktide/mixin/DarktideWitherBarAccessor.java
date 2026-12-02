package com.jaymospowers.power.darktide.mixin;

import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The Wither's boss bar, so a risen Wither's can be hidden ({@code DarktideTide.raiseOne}). */
@Mixin(WitherBoss.class)
public interface DarktideWitherBarAccessor {
	@Accessor("bossEvent")
	ServerBossEvent jaymospowers$bossEvent();
}
