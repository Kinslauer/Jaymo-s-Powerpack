package com.jaymospowers.mixin.customchunks;

import codx.customchunks.PortalBands;
import com.jaymospowers.power.zfighter.wroth.Wroth;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A portal out of the {@link Wroth}'s own Nether comes out on the Wroth's land, as one out of ours does on the Overworld's. */
@Mixin(value = PortalBands.class, remap = false)
abstract class WrothPortalMixin {
	@ModifyReturnValue(method = "leavingNether", at = @At("RETURN"))
	private static List<ResourceKey<Level>> jaymospowers$toTheWroth(List<ResourceKey<Level>> worlds, @Local(argsOnly = true) ServerLevel level) {
		if (level.dimension() != Wroth.LEVEL) {
			return worlds;
		}
		List<ResourceKey<Level>> its = new ArrayList<>(worlds);
		its.remove(Level.OVERWORLD);
		its.remove(Wroth.LEVEL);
		its.addFirst(Wroth.LEVEL);
		return its;
	}
}
