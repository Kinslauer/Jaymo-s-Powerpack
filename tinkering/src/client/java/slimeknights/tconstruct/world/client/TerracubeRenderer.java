package slimeknights.tconstruct.world.client;

import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.monster.slime.MagmaCubeModel;
import net.minecraft.client.renderer.entity.AbstractCubeMobRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.Identifier;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.world.entity.ArmoredSlimeEntity;

/** Draws the terracube, a magma cube of clay */
public class TerracubeRenderer extends AbstractCubeMobRenderer<ArmoredSlimeEntity, ArmoredSlimeState, MagmaCubeModel> {
  /** The magma cube's shape on the texture layout the terracube is painted on; vanilla has since moved to a larger one */
  public static final ModelLayerLocation LAYER = new ModelLayerLocation(TConstruct.getResource("terracube"), "main");
  private static final Identifier TEXTURE = TConstruct.getResource("textures/entity/terracube.png");
  public TerracubeRenderer(EntityRendererProvider.Context context) {
    super(context, new MagmaCubeModel(context.bakeLayer(LAYER)));
    addLayer(new SlimeArmorLayer<>(this, context, true));
  }

  /** Creates the slices and the core of the cube */
  public static LayerDefinition createBodyLayer() {
    MeshDefinition mesh = new MeshDefinition();
    for (int i = 0; i < 8; i++) {
      int u = 0;
      int v = i;
      if (i == 2) {
        u = 24;
        v = 10;
      } else if (i == 3) {
        u = 24;
        v = 19;
      }
      mesh.getRoot().addOrReplaceChild("cube" + i, CubeListBuilder.create().texOffs(u, v).addBox(-4.0F, 16 + i, -4.0F, 8.0F, 1.0F, 8.0F), PartPose.ZERO);
    }
    mesh.getRoot().addOrReplaceChild("inside_cube", CubeListBuilder.create().texOffs(0, 16).addBox(-2.0F, 18.0F, -2.0F, 4.0F, 4.0F, 4.0F), PartPose.ZERO);
    return LayerDefinition.create(mesh, 64, 32);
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
    return TEXTURE;
  }
}
