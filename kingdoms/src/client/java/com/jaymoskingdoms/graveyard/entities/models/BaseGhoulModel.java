// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.entities.models;

import com.jaymoskingdoms.graveyard.Graveyard;
import com.jaymoskingdoms.graveyard.client.GraveyardDataTickets;
import com.jaymoskingdoms.graveyard.entities.GhoulEntity;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;
import com.geckolib.model.GeoModel;
import com.geckolib.renderer.base.GeoRenderState;

public class BaseGhoulModel extends GeoModel<GhoulEntity> {
    @Override
    public Identifier getModelResource(GeoRenderState renderState) {
        return Graveyard.id("ghoul");
    }

    @Override
    public Identifier getTextureResource(GeoRenderState renderState) {
        return Graveyard.id("textures/entity/ghoul_skin" + renderState.getGeckolibData(GraveyardDataTickets.GHOUL_VARIANT) + ".png");
    }

    @Override
    public void addAdditionalStateData(
            GhoulEntity animatable,
            @Nullable Object relatedObject,
            GeoRenderState renderState
    ) {
        renderState.addGeckolibData(GraveyardDataTickets.GHOUL_VARIANT, animatable.getVariant());
    }

    @Override
    public Identifier getAnimationResource(GhoulEntity animatable) {
        return Graveyard.id("ghoul/ghoul");
    }
}
