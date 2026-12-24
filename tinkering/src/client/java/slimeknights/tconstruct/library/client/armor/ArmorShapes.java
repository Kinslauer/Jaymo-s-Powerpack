package slimeknights.tconstruct.library.client.armor;

import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.model.object.equipment.ElytraModel;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.Unit;
import slimeknights.tconstruct.TConstruct;

import java.util.Map;
import java.util.Map.Entry;

/**
 * The shapes tinker armor is drawn on: the game's own armor for adults, and for babies the same armor fitted to a baby's
 * body. The game draws a baby's armor from textures laid out differently, which no tinker armor has.
 */
public record ArmorShapes(ArmorModelSet<Model<Unit>> adult, ArmorModelSet<Model<Unit>> baby, ElytraModel wings, ElytraModel babyWings) {
  private static final ArmorModelSet<ModelLayerLocation> BABY_LAYERS = new ArmorModelSet<>(babyLayer("helmet"), babyLayer("chestplate"), babyLayer("leggings"), babyLayer("boots"));
  /** How far armor stands off the body: the same as the game's armor */
  private static final CubeDeformation INNER = new CubeDeformation(0.5f), OUTER = new CubeDeformation(1f);
  /** Leg armor is a little thinner than the rest */
  private static final float LEG_INSET = 0.1f;

  private static ModelLayerLocation babyLayer(String name) {
    return new ModelLayerLocation(TConstruct.getResource("baby_armor"), name);
  }

  /** Registers the shapes that are ours */
  public static void init() {
    ArmorModelSet<LayerDefinition> meshes = createBabyArmor();
    ModelLayerRegistry.registerModelLayer(BABY_LAYERS.head(), meshes::head);
    ModelLayerRegistry.registerModelLayer(BABY_LAYERS.chest(), meshes::chest);
    ModelLayerRegistry.registerModelLayer(BABY_LAYERS.legs(), meshes::legs);
    ModelLayerRegistry.registerModelLayer(BABY_LAYERS.feet(), meshes::feet);
  }

  /** Bakes all shapes */
  public static ArmorShapes bake(EntityRendererProvider.Context context) {
    return new ArmorShapes(
      ModelLayers.PLAYER_ARMOR.map(layer -> bake(context, layer)),
      BABY_LAYERS.map(layer -> bake(context, layer)),
      new ElytraModel(context.bakeLayer(ModelLayers.ELYTRA)),
      new ElytraModel(context.bakeLayer(ModelLayers.ELYTRA_BABY)));
  }

  private static Model<Unit> bake(EntityRendererProvider.Context context, ModelLayerLocation layer) {
    return new Model.Simple(context.bakeLayer(layer), RenderTypes::armorCutoutNoCull);
  }


  /* Baby armor */

  /** Box around one part of a body, in the part's own pixels */
  private record Box(float x0, float y0, float z0, float x1, float y1, float z1) {
    Box grow(float x, float y, float z) {
      return new Box(x0 - x, y0 - y, z0 - z, x1 + x, y1 + y, z1 + z);
    }

    /** Pose that stretches this box over the other */
    PartPose stretchTo(Box to) {
      float sx = (to.x1 - to.x0) / (x1 - x0), sy = (to.y1 - to.y0) / (y1 - y0), sz = (to.z1 - to.z0) / (z1 - z0);
      return new PartPose(to.x0 - x0 * sx, to.y0 - y0 * sy, to.z0 - z0 * sz, 0, 0, 0, sx, sy, sz);
    }
  }

  /** An adult's body, as in {@link HumanoidModel#createMesh(CubeDeformation, float)} */
  private static final Map<String,Box> ADULT = Map.of(
    "head", new Box(-4, -8, -4, 4, 0, 4),
    "body", new Box(-4, 0, -2, 4, 12, 2),
    "right_arm", new Box(-3, -2, -2, 1, 10, 2),
    "left_arm", new Box(-1, -2, -2, 3, 10, 2),
    "right_leg", new Box(-2, 0, -2, 2, 12, 2),
    "left_leg", new Box(-2, 0, -2, 2, 12, 2));
  /** A baby's body, from the boxes of the game's own baby armor */
  private static final Map<String,Box> BABY = Map.of(
    "head", new Box(-4.5f, -7, -4.5f, 4.5f, 1, 3.5f),
    "body", new Box(-3, -3, -1.5f, 3, 2, 1.5f),
    "right_arm", new Box(-1, 0, -1.53f, 1, 5, 1.47f),
    "left_arm", new Box(-1, 0, -1.53f, 1, 5, 1.47f),
    "right_leg", new Box(-1, -0.2f, -2, 2, 3.9f, 1),
    "left_leg", new Box(-2, -0.2f, -2, 1, 3.9f, 1));

  /** Creates the armor of a baby */
  private static ArmorModelSet<LayerDefinition> createBabyArmor() {
    ArmorModelSet<MeshDefinition> adult = HumanoidModel.createArmorMeshSet(INNER, OUTER);
    return new ArmorModelSet<>(
      fit(adult.head(), 1, 0.5f), fit(adult.chest(), 1, 0.5f),
      fit(adult.legs(), 0.5f, 0.3f), fit(adult.feet(), 1, 0.5f));
  }

  /**
   * Fits a piece of adult armor to a baby. Each part becomes an empty part that takes the pose of the body it is worn
   * on, holding the adult's part squeezed to size.
   * @param adultGap  How far the adult's armor stands off the body
   * @param babyGap   How far the baby's armor stands off the body upwards and downwards
   */
  private static LayerDefinition fit(MeshDefinition adult, float adultGap, float babyGap) {
    MeshDefinition mesh = new MeshDefinition();
    PartDefinition root = mesh.getRoot();
    for (Entry<String,PartDefinition> entry : adult.getRoot().getChildren()) {
      String name = entry.getKey();
      Box from = ADULT.get(name);
      if (from == null) {
        continue;
      }
      float gap = name.endsWith("_leg") ? adultGap - LEG_INSET : adultGap;
      // the game keeps a baby's armor from widening, as its limbs are close together
      PartPose pose = from.grow(gap, gap, gap).stretchTo(BABY.get(name).grow(-0.1f, babyGap, 0.3f));
      root.addOrReplaceChild(name, CubeListBuilder.create(), PartPose.ZERO)
          .addOrReplaceChild("fitted_" + name, entry.getValue().transformed(old -> pose));
    }
    return LayerDefinition.create(mesh, 64, 32);
  }
}
