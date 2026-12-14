// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.entities.renders;

import com.jaymoskingdoms.graveyard.client.GraveyardDataTickets;
import com.jaymoskingdoms.graveyard.entities.GhoulingEntity;
import com.jaymoskingdoms.graveyard.entities.animation.BoneReturn;
import com.jaymoskingdoms.graveyard.entities.models.GhoulingModel;
import com.jaymoskingdoms.graveyard.entities.renders.features.GhoulingCoffinLayer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.EquipmentSlot;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.base.RenderPassInfo;

public class GhoulingRenderer<R extends LivingEntityRenderState> extends GeoEntityRenderer<GhoulingEntity, R> {

    public GhoulingRenderer(EntityRendererProvider.Context context) {
        super(context, new GhoulingModel());
        this.shadowRadius = 0.6F;
        this.withRenderLayer(new GhoulingCoffinLayer<>(this));
    }

    @Override
    public void applyAnimationControllers(RenderPassInfo<R> renderPassInfo, BoneSnapshots boneSnapshots) {
        super.applyAnimationControllers(renderPassInfo, boneSnapshots);
        BoneReturn.apply(renderPassInfo, boneSnapshots);
    }

    // stops the vanilla death animation
    @Override
    protected float getDeathMaxRotation(GeoRenderState renderState) {
        return 0.0F;
    }

    @Override
    public void addRenderData(GhoulingEntity animatable, Void relatedObject, R renderState, float partialTick) {
        renderState.addGeckolibData(GraveyardDataTickets.GHOULING_HAS_COFFIN, animatable.hasCoffin());
        renderState.addGeckolibData(GraveyardDataTickets.GHOULING_OFFHAND, animatable.getItemBySlot(EquipmentSlot.OFFHAND).copy());
    }

    @Override
    public void adjustModelBonesForRender(RenderPassInfo<R> renderPassInfo, BoneSnapshots snapshots) {
        boolean hasCoffin = renderPassInfo.renderState().getGeckolibData(GraveyardDataTickets.GHOULING_HAS_COFFIN);

        snapshots.ifPresent("chain", chain -> chain.skipRender(!hasCoffin));
    }

}
