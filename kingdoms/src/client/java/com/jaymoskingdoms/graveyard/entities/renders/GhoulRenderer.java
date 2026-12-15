// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.entities.renders;

import com.jaymoskingdoms.graveyard.Graveyard;
import com.jaymoskingdoms.graveyard.client.GraveyardDataTickets;
import com.jaymoskingdoms.graveyard.entities.GhoulEntity;
import com.jaymoskingdoms.graveyard.entities.animation.BoneReturn;
import com.jaymoskingdoms.graveyard.entities.models.BaseGhoulModel;
import com.jaymoskingdoms.graveyard.entities.renders.features.GraveyardEyesLayer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.base.RenderPassInfo;

public class GhoulRenderer<R extends LivingEntityRenderState> extends GeoEntityRenderer<GhoulEntity, R> {

    public GhoulRenderer(EntityRendererProvider.Context context) {
        super(context, new BaseGhoulModel());
        this.shadowRadius = 0.7F;
        this.withRenderLayer(new GraveyardEyesLayer<>(this, GhoulRenderer::eyesTexture));
    }

    @Override
    public void applyAnimationControllers(RenderPassInfo<R> renderPassInfo, BoneSnapshots boneSnapshots) {
        super.applyAnimationControllers(renderPassInfo, boneSnapshots);
        BoneReturn.apply(renderPassInfo, boneSnapshots);
    }

    @Override
    public void addRenderData(GhoulEntity ghoul, Void relatedObject, R state, float partialTick) {
        state.addGeckolibData(GraveyardDataTickets.GHOUL_DIG_WEIGHT, ghoul.digWeight(partialTick));
    }

    @Override
    public void adjustModelBonesForRender(RenderPassInfo<R> pass, BoneSnapshots snapshots) {
        float weight = pass.renderState().getOrDefaultGeckolibData(GraveyardDataTickets.GHOUL_DIG_WEIGHT, 0.0F);
        if (weight > 0.0F) {
            // Tip the crawl into the soil so the claws lead the descent.
            snapshots.ifPresent("ghoul", root -> root.setRotX(root.getRotX() - 0.6F * weight));
        }
    }

    // stops the vanilla death animation
    @Override
    protected float getDeathMaxRotation(GeoRenderState renderState) {
        return 0.0F;
    }

    private static Identifier eyesTexture(GeoRenderState renderState) {
        return Graveyard.id("textures/entity/ghoul_eyes_skin" + renderState.getGeckolibData(GraveyardDataTickets.GHOUL_VARIANT) + ".png");
    }

}
