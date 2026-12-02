package moth.tempestra.client.lightning;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LightningBoltRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.LightningBolt;

/**
 * Takes the place of vanilla's lightning renderer: draws nothing itself, only makes sure the bolt has its visual, which
 * ClientLightningVisualManager draws with the rest of the world.
 */
public final class TempestraLightningRenderer extends EntityRenderer<LightningBolt, LightningBoltRenderState> {
    public TempestraLightningRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public LightningBoltRenderState createRenderState() {
        return new LightningBoltRenderState();
    }

    @Override
    protected boolean affectedByCulling(LightningBolt entity) {
        return false;
    }

    @Override
    public void extractRenderState(LightningBolt entity, LightningBoltRenderState state, float partialTick) {
        super.extractRenderState(entity, state, partialTick);
        ClientLightningVisualManager.ensureVisual(entity);
    }

    @Override
    public void submit(LightningBoltRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
    }
}
