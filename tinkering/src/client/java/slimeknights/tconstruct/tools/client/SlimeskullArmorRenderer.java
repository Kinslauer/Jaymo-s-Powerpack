package slimeknights.tconstruct.tools.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.object.skull.DragonHeadModel;
import net.minecraft.client.model.object.skull.PiglinHeadModel;
import net.minecraft.client.model.object.skull.SkullModel;
import net.minecraft.client.model.object.skull.SkullModelBase;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import slimeknights.mantle.data.listener.ISafeManagerReloadListener;
import slimeknights.tconstruct.library.client.armor.ArmorShapes;
import slimeknights.tconstruct.library.client.armor.TinkerArmorRenderer;
import slimeknights.tconstruct.library.client.materials.MaterialRenderInfo;
import slimeknights.tconstruct.library.client.materials.MaterialRenderInfoLoader;
import slimeknights.tconstruct.library.materials.MaterialVariantId;
import slimeknights.tconstruct.library.materials.MaterialHolder;
import slimeknights.tconstruct.library.materials.MaterialId;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.tools.component.ToolMaterials;
import slimeknights.tconstruct.library.utils.SimpleCache;
import slimeknights.tconstruct.tools.TinkerModifiers;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/** Draws a slimeskull: the head of the mob it is made from, under a helmet of slime */
public class SlimeskullArmorRenderer extends TinkerArmorRenderer {
  /** Cache of colors for materials */
  static final SimpleCache<MaterialVariantId,Integer> MATERIAL_COLOR_CACHE = new SimpleCache<>(mat ->
    MaterialRenderInfoLoader.INSTANCE.getRenderInfo(mat)
            .map(MaterialRenderInfo::vertexColor)
            .orElse(-1));
  /** Listener to clear caches */
  public static final ISafeManagerReloadListener RELOAD_LISTENER = manager -> MATERIAL_COLOR_CACHE.clear();

  /** Baked heads by material */
  private final Map<MaterialId,SkullModelBase> models = new HashMap<>();

  public SlimeskullArmorRenderer(Identifier name, ArmorShapes shapes, EntityRendererProvider.Context context) {
    super(name, shapes);
    HEADS.forEach((material, head) -> models.put(material, head.model.apply(context.getModelSet())));
  }

  @Override
  public void render(PoseStack matrices, SubmitNodeCollector collector, ItemStack stack, HumanoidRenderState state, EquipmentSlot slot, int light, HumanoidModel<HumanoidRenderState> body) {
    // the head turns with the wearer's
    matrices.pushPose();
    body.root().translateAndRotate(matrices);
    body.translateToHead(matrices);
    if (state.isBaby && state.entityType != EntityTypes.ARMOR_STAND) {
      // the head of a baby is a pixel wider, and sits a pixel lower and half a pixel further forward
      matrices.translate(0, 1 / 16f, -0.5f / 16f);
      matrices.scale(1.06f, 1.06f, 1.06f);
    }
    submitHead(stack, state, matrices, collector, light);
    matrices.popPose();

    // the slime is resized to be around the head, from the neck
    matrices.pushPose();
    float x = body.head.x / 16f, y = body.head.y / 16f, z = body.head.z / 16f;
    matrices.translate(x, y, z);
    scaleHelmet(matrices);
    matrices.translate(-x, -y, -z);
    super.render(matrices, collector, stack, state, slot, light, body);
    matrices.popPose();
  }

  @Override
  public <S extends LivingEntityRenderState> void submitHelmet(ItemStack stack, S state, PoseStack matrices, SubmitNodeCollector collector, int light) {
    submitHead(stack, state, matrices, collector, light);
    matrices.pushPose();
    scaleHelmet(matrices);
    super.submitHelmet(stack, state, matrices, collector, light);
    matrices.popPose();
  }

  /** Sizes the slime to be around the head */
  private static void scaleHelmet(PoseStack matrices) {
    matrices.translate(0, -0.025f, 0);
    matrices.scale(1.1f, 1.1f, 1.1f);
  }

  /** Draws the head inside the slime */
  private void submitHead(ItemStack stack, LivingEntityRenderState state, PoseStack matrices, SubmitNodeCollector collector, int light) {
    MaterialHolder material = ToolMaterials.get(stack, 0).holder();
    if (!material.isPresent()) {
      return;
    }
    Head head = HEADS.get(material.id());
    SkullModelBase model = models.get(material.id());
    if (head == null || model == null) {
      return;
    }
    matrices.pushPose();
    matrices.scale(1.115f, 1.115f, 1.115f);
    head.fit.accept(matrices);
    SkullModelBase.State skull = new SkullModelBase.State();
    skull.animationPos = state.wornHeadAnimationPos;
    collector.order(0).submitModel(model, skull, matrices, stack.hasFoil() ? RenderTypes.armorCutoutNoCullGlint(head.texture) : RenderTypes.entityCutout(head.texture),
      light, OverlayTexture.NO_OVERLAY, headColor(stack), null, state.outlineColor);
    matrices.popPose();
  }

  /** The slime colors the head inside: by its dye if it has one, by its material if not */
  private static int headColor(ItemStack stack) {
    TextColor dye = TinkerModifiers.dyed.getHook(ModifierHooks.DYE_COMPONENT).getDye(stack);
    if (dye != null) {
      return 0xFF000000 | dye.getValue();
    }
    MaterialHolder slime = ToolMaterials.get(stack, 1).holder();
    return slime.isPresent() ? MATERIAL_COLOR_CACHE.apply(slime.id()) : -1;
  }


  /* Head models */

  /** Resizes a head to fit inside a helmet */
  @FunctionalInterface
  public interface HeadFit {
    void accept(PoseStack matrices);
  }

  /** The head of a material */
  private record Head(Function<EntityModelSet,? extends SkullModelBase> model, Identifier texture, HeadFit fit) {}

  /** Map of all heads */
  private static final Map<MaterialId,Head> HEADS = new HashMap<>();

  /** Registers a head model and texture, using the default skull model */
  public static void registerHeadModel(MaterialId materialId, ModelLayerLocation headModel, Identifier texture) {
    registerHeadModel(materialId, modelSet -> new SkullModel(modelSet.bakeLayer(headModel)), texture, matrices -> {});
  }

  /** Registers a head model and texture, using the piglin skull model */
  public static void registerPiglinHeadModel(MaterialId materialId, ModelLayerLocation headModel, Identifier texture) {
    registerHeadModel(materialId, modelSet -> new PiglinHeadModel(modelSet.bakeLayer(headModel)), texture, matrices -> matrices.scale(0.97f, 0.97f, 0.97f));
  }

  /** Registers a head model and texture, using the dragon skull model */
  public static void registerDragonHeadModel(MaterialId materialId, ModelLayerLocation headModel, Identifier texture) {
    registerHeadModel(materialId, modelSet -> new DragonHeadModel(modelSet.bakeLayer(headModel)), texture, matrices -> {
      matrices.translate(0, -0.25f, 0.075f);
      matrices.scale(0.5f, 0.5f, 0.49f);
      // the head comes at three quarters its size and lifted to stand on a block
      matrices.scale(1 / 0.75f, 1 / 0.75f, 1 / 0.75f);
      matrices.translate(0, 0.374375f, 0);
    });
  }

  /** Registers a head model and texture, using a custom skull model */
  public static void registerHeadModel(MaterialId materialId, Function<EntityModelSet,? extends SkullModelBase> model, Identifier texture, HeadFit fit) {
    if (HEADS.putIfAbsent(materialId, new Head(model, texture, fit)) != null) {
      throw new IllegalArgumentException("Duplicate head model " + materialId);
    }
  }
}
