package slimeknights.tconstruct.world.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.monster.slime.SlimeModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.AbstractCubeMobRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.world.entity.ArmoredSlimeEntity;

/** Draws sky and ender slimes, with the vanilla slime's shape and their own skin, metal core and helmet */
public class TinkerSlimeRenderer extends AbstractCubeMobRenderer<ArmoredSlimeEntity, ArmoredSlimeState, SlimeModel> {
  private final Identifier slime, metal;
  public TinkerSlimeRenderer(EntityRendererProvider.Context context, Identifier slime, Identifier metal) {
    super(context, new SlimeModel(context.bakeLayer(ModelLayers.SLIME)));
    this.slime = slime;
    this.metal = metal;
    addLayer(new OuterLayer(this, context.getModelSet()));
    addLayer(new SlimeArmorLayer<>(this, context, false));
  }

  /** Renderer of the sky slime */
  public static TinkerSlimeRenderer sky(EntityRendererProvider.Context context) {
    return new TinkerSlimeRenderer(context, TConstruct.getResource("textures/entity/sky_slime.png"), TConstruct.getResource("textures/entity/steel_slime.png"));
  }

  /** Renderer of the ender slime */
  public static TinkerSlimeRenderer ender(EntityRendererProvider.Context context) {
    return new TinkerSlimeRenderer(context, TConstruct.getResource("textures/entity/ender_slime.png"), TConstruct.getResource("textures/entity/knightmetal_slime.png"));
  }

  @Override
  protected void scale(ArmoredSlimeState state, PoseStack matrices) {
    downscaleSlightly(matrices);
    super.scale(state, matrices);
  }

  @Override
  public ArmoredSlimeState createRenderState() {
    return new ArmoredSlimeState();
  }

  @Override
  public void extractRenderState(ArmoredSlimeEntity entity, ArmoredSlimeState state, float partialTicks) {
    super.extractRenderState(entity, state, partialTicks);
    state.extract(entity);
  }

  @Override
  public Identifier getTextureLocation(ArmoredSlimeState state) {
    return state.metal ? metal : slime;
  }

  /** The see-through outside, as {@link net.minecraft.client.renderer.entity.layers.SlimeOuterLayer} but with our skin */
  private static class OuterLayer extends RenderLayer<ArmoredSlimeState, SlimeModel> {
    private final TinkerSlimeRenderer renderer;
    private final SlimeModel model;

    public OuterLayer(TinkerSlimeRenderer renderer, EntityModelSet modelSet) {
      super((RenderLayerParent<ArmoredSlimeState, SlimeModel>) renderer);
      this.renderer = renderer;
      this.model = new SlimeModel(modelSet.bakeLayer(ModelLayers.SLIME_OUTER));
    }

    @Override
    public void submit(PoseStack matrices, SubmitNodeCollector collector, int light, ArmoredSlimeState state, float yRot, float xRot) {
      boolean outline = state.appearsGlowing() && state.isInvisible;
      if (!state.isInvisible || outline) {
        Identifier texture = renderer.getTextureLocation(state);
        collector.order(1).submitModel(model, state, matrices, outline ? RenderTypes.outline(texture) : RenderTypes.entityTranslucent(texture),
          light, LivingEntityRenderer.getOverlayCoords(state, 0), state.outlineColor);
      }
    }
  }
}
