// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.entities.models;

import com.jaymoskingdoms.graveyard.Graveyard;
import com.jaymoskingdoms.graveyard.client.GraveyardDataTickets;
import com.jaymoskingdoms.graveyard.entities.LichEntity;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;
import com.geckolib.model.GeoModel;
import com.geckolib.renderer.base.GeoRenderState;

public class LichModel extends GeoModel<LichEntity> {
    private Identifier texture = Graveyard.id("textures/entity/lich_texture.png");

    @Override
    public Identifier getModelResource(GeoRenderState renderState) {
        return Graveyard.id("lich");
    }

    @Override
    public Identifier getTextureResource(GeoRenderState renderState) {
        return texture;
    }

    @Override
    public Identifier getAnimationResource(LichEntity animatable) {
        return Graveyard.id("lich/lich");
    }

    @Override
    public void addAdditionalStateData(
            LichEntity animatable,
            @Nullable Object relatedObject,
            GeoRenderState renderState
    ) {
        renderState.addGeckolibData(GraveyardDataTickets.LICH_PHASE, animatable.getPhase());
    }

}
