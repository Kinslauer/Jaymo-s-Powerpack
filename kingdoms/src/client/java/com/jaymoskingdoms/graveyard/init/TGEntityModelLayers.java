// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.init;

import com.jaymoskingdoms.graveyard.Graveyard;
import com.jaymoskingdoms.graveyard.entities.models.CorruptedIllagerModel;
import com.jaymoskingdoms.graveyard.platform.ClientRegistryHelper;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.model.geom.ModelLayerLocation;

@Environment(EnvType.CLIENT)
public class TGEntityModelLayers {

    public static final ModelLayerLocation CORRUPTED_ILLAGER_MODEL_LAYER;

    static {
        CORRUPTED_ILLAGER_MODEL_LAYER = new ModelLayerLocation(Graveyard.id("corrupted_illager"), "main");
    }

    public static void init() {
        ClientRegistryHelper.registerEntityModelLayer(CORRUPTED_ILLAGER_MODEL_LAYER, CorruptedIllagerModel::getTexturedModelData);
    }

}
