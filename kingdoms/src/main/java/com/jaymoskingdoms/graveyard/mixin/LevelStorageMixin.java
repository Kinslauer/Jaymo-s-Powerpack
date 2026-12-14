// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.mixin;

import com.mojang.serialization.Dynamic;
import net.minecraft.util.filefix.fixes.LevelDatToSavedDataFileFix;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/// Strips the `graveyard:past` dimension from the world gen settings.
@Mixin(LevelDatToSavedDataFileFix.class)
public abstract class LevelStorageMixin {

    @ModifyVariable(method = "extractWorldGenSettingsToFile", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private Dynamic<?> graveyard$dropPastDimension(Dynamic<?> levelData) {
        return levelData.update(
                "world_gen_settings",
                settings -> settings.update("dimensions", dimensions -> dimensions.remove("graveyard:past"))
        );
    }
}
