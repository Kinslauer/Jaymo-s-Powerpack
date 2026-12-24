package slimeknights.tconstruct.library.client.armor;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.ArmorRenderer;
import net.fabricmc.fabric.api.client.rendering.v1.TransformCopyingModel;
import com.mojang.datafixers.util.Pair;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import slimeknights.tconstruct.library.client.armor.ArmorModelManager.ArmorModel;
import slimeknights.tconstruct.library.client.armor.texture.ArmorTextureSupplier;
import slimeknights.tconstruct.library.client.armor.texture.ArmorTextureSupplier.ArmorTexture;
import slimeknights.tconstruct.library.client.armor.texture.ArmorTextureSupplier.TextureType;
import slimeknights.tconstruct.library.tools.component.VolatileFlags;
import slimeknights.tconstruct.library.tools.item.armor.MultilayerArmorItem;
import slimeknights.tconstruct.tools.client.SlimeskullArmorRenderer;
import slimeknights.tconstruct.tools.item.SlimeskullItem;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Draws a piece of tinker armor on the body, one layer for each texture its armor model lists. The layers depend on the
 * materials, dye and trim of the piece, so the game's own equipment textures cannot say them.
 */
public class TinkerArmorRenderer implements ArmorRenderer {
  /** Names of the armor models used by items */
  private static final Set<Identifier> MODELS = new HashSet<>();
  /** Renderers of the current resource packs, by item */
  private static final Map<Item,TinkerArmorRenderer> RENDERERS = new HashMap<>();

  private final Identifier name;
  private final ArmorShapes shapes;

  public TinkerArmorRenderer(Identifier name, ArmorShapes shapes) {
    this.name = name;
    this.shapes = shapes;
  }


  /* Registration */

  /** Makes a renderer from the baked shapes */
  @FunctionalInterface
  public interface Factory {
    TinkerArmorRenderer create(Identifier name, ArmorShapes shapes, EntityRendererProvider.Context context);
  }

  /** Shapes baked last, shared by all items */
  @Nullable
  private static ArmorShapes sharedShapes;
  @Nullable
  private static EntityRendererProvider.Context sharedContext;

  /** Registers the renderer of an item */
  public static void register(Item item, Identifier name, Factory factory) {
    MODELS.add(name);
    ArmorRenderer.register(context -> {
      if (sharedShapes == null || sharedContext != context) {
        sharedShapes = ArmorShapes.bake(context);
        sharedContext = context;
      }
      TinkerArmorRenderer renderer = factory.create(name, sharedShapes, context);
      RENDERERS.put(item, renderer);
      return renderer;
    }, item);
  }

  /** Registers the renderers of all tinker armor */
  public static void init() {
    ArmorShapes.init();
    for (Item item : BuiltInRegistries.ITEM) {
      if (item instanceof MultilayerArmorItem armor) {
        register(item, armor.getModelName(), (name, shapes, context) -> new TinkerArmorRenderer(name, shapes));
      } else if (item instanceof SlimeskullItem skull) {
        register(item, skull.getModelName(), SlimeskullArmorRenderer::new);
      }
    }
  }

  /** Gets the renderer of the given stack, or null if it is no tinker armor */
  @Nullable
  public static TinkerArmorRenderer get(ItemStack stack) {
    return RENDERERS.get(stack.getItem());
  }

  /** Names of all armor models items ask for */
  static Set<Identifier> modelsInUse() {
    return MODELS;
  }

  /** Checks if the stack is a chestplate with wings */
  public static boolean hasWings(ItemStack stack) {
    return RENDERERS.containsKey(stack.getItem()) && VolatileFlags.hasFlag(stack, VolatileFlags.ELYTRA);
  }


  /* Rendering */

  @Override
  public boolean shouldRenderDefaultHeadItem(LivingEntity entity, ItemStack stack) {
    // the helmet is worn, not carried on the head like a block
    return false;
  }

  @Override
  public void render(PoseStack matrices, SubmitNodeCollector collector, ItemStack stack, HumanoidRenderState state, EquipmentSlot slot, int light, HumanoidModel<HumanoidRenderState> body) {
    // a small armor stand is a scaled down adult, the pose of its body has the scale
    boolean baby = state.isBaby && state.entityType != EntityTypes.ARMOR_STAND;
    Model<Unit> armor = (baby ? shapes.baby() : shapes.adult()).get(slot);
    submitLayers(TransformCopyingModel.create(body, armor, false), Pair.of(state, Unit.INSTANCE), stack, TextureType.fromSlot(slot), matrices, collector, 1, light, state.outlineColor);
    if (slot == EquipmentSlot.CHEST && hasWings(stack)) {
      matrices.pushPose();
      matrices.translate(0, 0, 0.125f);
      submitLayers(state.isBaby ? shapes.babyWings() : shapes.wings(), state, stack, TextureType.WINGS, matrices, collector, 0, light, state.outlineColor);
      matrices.popPose();
    }
  }

  /** Draws this as the helmet of something that is no humanoid, with the pose at its neck */
  public <S extends LivingEntityRenderState> void submitHelmet(ItemStack stack, S state, PoseStack matrices, SubmitNodeCollector collector, int light) {
    submitLayers(shapes.adult().head(), Unit.INSTANCE, stack, TextureType.ARMOR, matrices, collector, 1, light, state.outlineColor);
  }

  /** Draws every layer of the armor on the given model */
  private <S> void submitLayers(Model<? super S> model, S state, ItemStack stack, TextureType type, PoseStack matrices, SubmitNodeCollector collector, int order, int light, int outline) {
    ArmorModel layers = ArmorModelManager.INSTANCE.getModel(name);
    RegistryAccess access = Minecraft.getInstance().level != null ? Minecraft.getInstance().level.registryAccess() : RegistryAccess.EMPTY;
    // the glint is only drawn once, on the lowest layer
    boolean hasGlint = stack.hasFoil();
    for (ArmorTextureSupplier supplier : layers.layers()) {
      ArmorTexture texture = supplier.getArmorTexture(stack, type, access);
      if (texture != ArmorTexture.EMPTY) {
        texture.submit(model, state, matrices, collector.order(order++), light, outline, hasGlint);
        hasGlint = false;
      }
    }
  }
}
