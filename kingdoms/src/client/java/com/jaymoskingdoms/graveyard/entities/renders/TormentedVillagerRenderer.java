// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.entities.renders;

import com.jaymoskingdoms.graveyard.Graveyard;
import com.jaymoskingdoms.graveyard.entities.TormentedVillagerEntity;
import com.jaymoskingdoms.graveyard.entities.models.TormentedVillagerModel;
import com.jaymoskingdoms.graveyard.entities.renders.features.GraveyardEyesLayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.GeoRenderState;

public class TormentedVillagerRenderer<R extends LivingEntityRenderState> extends GeoEntityRenderer<TormentedVillagerEntity, R> {
    private static final Identifier EYES = Graveyard.id("textures/entity/tormented_villager_eyes.png");

    public TormentedVillagerRenderer(EntityRendererProvider.Context context) {
        super(context, new TormentedVillagerModel());
        this.withRenderLayer(new GraveyardEyesLayer<>(this, EYES));
        this.shadowRadius = 0.4F;
    }

    @Override
    protected float getDeathMaxRotation(GeoRenderState renderState) {
        return 0.0F;
    }

    @Override
    public RenderType getRenderType(R renderState, Identifier texture) {
        return RenderTypes.entityTranslucent(texture);
    }
}
