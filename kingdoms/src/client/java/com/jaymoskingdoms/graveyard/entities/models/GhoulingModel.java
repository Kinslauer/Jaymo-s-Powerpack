// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.entities.models;

import com.jaymoskingdoms.graveyard.Graveyard;
import com.jaymoskingdoms.graveyard.client.GraveyardDataTickets;
import com.jaymoskingdoms.graveyard.entities.GhoulingEntity;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;
import com.geckolib.model.GeoModel;
import com.geckolib.renderer.base.GeoRenderState;

public class GhoulingModel extends GeoModel<GhoulingEntity> {
    @Override
    public Identifier getModelResource(GeoRenderState renderState) {
        return Graveyard.id("ghouling");
    }

    @Override
    public Identifier getTextureResource(GeoRenderState renderState) {
        return Graveyard.id("textures/entity/" + textureVariant(renderState.getGeckolibData(GraveyardDataTickets.GHOULING_VARIANT)) + "_ghouling.png");
    }

    @Override
    public void addAdditionalStateData(
            GhoulingEntity animatable,
            @Nullable Object relatedObject,
            GeoRenderState renderState
    ) {
        renderState.addGeckolibData(GraveyardDataTickets.GHOULING_VARIANT, animatable.getVariant());
    }

    private static int textureVariant(byte variant) {
        return variant >= 1 && variant <= 5 ? variant : 1;
    }

    @Override
    public Identifier getAnimationResource(GhoulingEntity animatable) {
        return Graveyard.id("ghouling/ghouling");
    }
}
