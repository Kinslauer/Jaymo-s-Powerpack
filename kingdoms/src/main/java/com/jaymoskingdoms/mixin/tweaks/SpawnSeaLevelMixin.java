package com.jaymoskingdoms.mixin.tweaks;

import com.jaymoskingdoms.Stacked;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Spawn rules are told where the sea really is in a One Dimension world. The game lets fish (cod, salmon, tropical fish,
 * squid, dolphins, and nearly every mod's fish through the same rule) spawn only from 13 blocks under the level's sea
 * level up to it, and a stacked level answers with its top band's, far up in the sky. So no water in the Overworld was
 * ever at the right height and the sea stayed empty, whatever the water caps ({@link MonsterCapMixin}) were set to.
 * While CustomChunks spawns one band's mobs the level now answers with that band's own sea level; at any other time, and
 * in an ordinary world, nothing changes.
 */
@Mixin(ServerLevel.class)
abstract class SpawnSeaLevelMixin {
	@ModifyReturnValue(method = "getSeaLevel", at = @At("RETURN"))
	private int jaymoskingdoms$bandSeaLevel(int given) {
		return Stacked.spawningSeaLevel((ServerLevel)(Object)this, given);
	}
}
