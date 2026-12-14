// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.entities.renders;

import com.jaymoskingdoms.graveyard.entities.FallingCorpse;
import com.jaymoskingdoms.graveyard.entities.models.FallingCorpseModel;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import com.geckolib.constant.DataTickets;
import com.geckolib.renderer.GeoEntityRenderer;

public class FallingCorpseRenderer<R extends LivingEntityRenderState> extends GeoEntityRenderer<FallingCorpse, R> {

    public FallingCorpseRenderer(EntityRendererProvider.Context context) {
        super(context, new FallingCorpseModel());
        this.shadowRadius = 0.4F;
    }

    @Override
    public void addRenderData(FallingCorpse animatable, Void relatedObject, R renderState, float partialTick) {
        renderState.addGeckolibData(DataTickets.ENTITY_BODY_YAW, animatable.getRotation());
    }

    @Override
    public RenderType getRenderType(R renderState, Identifier texture) {
        return RenderTypes.entityCutout(texture);
    }

}
