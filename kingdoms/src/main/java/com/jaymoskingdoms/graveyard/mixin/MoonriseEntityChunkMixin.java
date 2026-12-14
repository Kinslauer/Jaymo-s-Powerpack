// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.mixin;

import com.jaymoskingdoms.graveyard.util.EntityChunkUpgrade;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/// Pseudo mixin. The target class exists only when Moonrise is loaded.
@Pseudo
@Mixin(targets = "ca.spottedleaf.moonrise.patches.chunk_system.ChunkSystemConverters", remap = false)
public abstract class MoonriseEntityChunkMixin {
    @Shadow(remap = false)
    public static CompoundTag convertEntityChunkCompoundTag(CompoundTag tag, ServerLevel level) {
        throw new AssertionError();
    }

    @Inject(method = "convertEntityChunkCompoundTag", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void graveyard$upgradeAroundModEntities(
            CompoundTag tag,
            ServerLevel level,
            CallbackInfoReturnable<CompoundTag> cir
    ) {
        CompoundTag result = EntityChunkUpgrade.upgradeWithoutGraveyardEntities(
                tag,
                -1,
                copy -> convertEntityChunkCompoundTag(copy, level)
        );

        if (result != null) {
            cir.setReturnValue(result);
        }
    }
}
