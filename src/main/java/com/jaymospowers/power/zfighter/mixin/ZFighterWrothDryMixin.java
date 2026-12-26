package com.jaymospowers.power.zfighter.mixin;

import com.jaymospowers.power.zfighter.wroth.Wroth;
import com.jaymospowers.power.zfighter.wroth.WrothLand;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The Wroth's rivers and seas are dry ({@link WrothLand#drain}): emptied as its land is made, before anything's put on it. */
@Mixin(ChunkGenerator.class)
public class ZFighterWrothDryMixin {
	@Inject(method = "applyBiomeDecoration", at = @At("HEAD"))
	private void jaymospowers$dry(WorldGenLevel level, ChunkAccess chunk, StructureManager structures, CallbackInfo ci) {
		if (level.getLevel().dimension() == Wroth.LEVEL) {
			WrothLand.drain(chunk);
		}
	}
}
