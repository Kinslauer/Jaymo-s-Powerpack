// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.entities.renders.features;

import com.jaymoskingdoms.graveyard.Graveyard;
import com.jaymoskingdoms.graveyard.entities.models.CorruptedIllagerModel;
import com.jaymoskingdoms.graveyard.entities.renders.CorruptedIllagerRenderState;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.EyesLayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;

@Environment(EnvType.CLIENT)
public class AcolyteEyes extends EyesLayer<CorruptedIllagerRenderState, CorruptedIllagerModel> {
    private static final RenderType EYES = RenderTypes.eyes(Graveyard.id("textures/entity/acolyte_eyes.png"));

    public AcolyteEyes(RenderLayerParent<CorruptedIllagerRenderState, CorruptedIllagerModel> context) {
        super(context);
    }

    @Override
    public RenderType renderType() {
        return EYES;
    }
}
