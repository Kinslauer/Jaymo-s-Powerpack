package com.jaymoskingdoms.mixin.tweaks;

import com.jaymoskingdoms.Stacked;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The level knows where its sea is in a One Dimension world. A stacked level answers {@code getSeaLevel} with its top band's, far up
 * in the sky, and everything that asks was wrong by hundreds of blocks: no fish spawned (their rule wants water just under the sea's
 * level), high ground was never colder than low, ships, tsunamis and sea weather looked for water in the sky, and each player's own
 * game was told the same number on joining. Now it answers with the Overworld's, or, while CustomChunks spawns one band's mobs, with
 * that band's own. An ordinary world is unchanged. (Up in the bands over the Overworld nothing gets colder for it: {@code
 * BiomeHeightMixin}; and phantoms, which this alone would let in, stay away: {@code PhantomsStayAwayMixin}.)
 */
@Mixin(ServerLevel.class)
abstract class SeaLevelMixin {
	@ModifyReturnValue(method = "getSeaLevel", at = @At("RETURN"))
	private int jaymoskingdoms$ownSeaLevel(int given) {
		return Stacked.seaLevelAsked((ServerLevel)(Object)this, given);
	}
}
