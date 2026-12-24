package slimeknights.tconstruct.library.client.armor;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.object.equipment.ElytraModel;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import com.jaymostinkering.neo.bus.EventPriority;
import com.jaymostinkering.neo.client.event.RenderLivingEvent;
import com.jaymostinkering.neo.common.NeoForge;
import slimeknights.tconstruct.library.client.armor.texture.ArmorTextureSupplier.ArmorTexture;
import slimeknights.tconstruct.library.client.armor.texture.ArmorTextureSupplier.TextureType;
import slimeknights.tconstruct.library.tools.component.VolatileFlags;

import javax.annotation.Nullable;

/** Common shared logic for material armor models */
public abstract class AbstractArmorModel extends Model {
  /** Base model instance for rendering */
  @Nullable
  protected HumanoidModel<?> base;
  /** If true, applies the enchantment glint to extra layers */
  protected boolean hasGlint = false;
  /** If true, uses the legs texture */
  protected TextureType textureType = TextureType.ARMOR;

  protected boolean hasWings = false;

  protected AbstractArmorModel() {
    super(RenderType::entityCutoutNoCull);
  }

  /** Sets up the model given the passed arguments */
  protected void setup(LivingEntity living, ItemStack stack, EquipmentSlot slot, HumanoidModel<?> base) {
    this.base = base;
    this.hasGlint = stack.hasFoil();
    this.textureType = TextureType.fromSlot(slot);
    if (slot == EquipmentSlot.CHEST) {
      this.hasWings = VolatileFlags.hasFlag(stack, VolatileFlags.ELYTRA);
      if (hasWings) {
        ElytraModel<LivingEntity> wings = getWings();
        wings.setupAnim(living, 0, 0, 0, 0, 0);
        copyProperties(base, wings);
      }
    } else {
      hasWings = false;
    }
  }

  /** Renders a colored model */
  public static void renderTinted(Model model, PoseStack matrices, VertexConsumer buffer, int packedLightIn, int packedOverlayIn, int tint, int color) {
    if (tint != -1) {
      int alpha = (tint >> 24 & 255) * (color >> 24 & 255);
      int red   = (tint >> 16 & 255) * (color >> 16 & 255);
      int green = (tint >>  8 & 255) * (color >>  8 & 255);
      int blue  = (tint       & 255) * (color       & 255);
      color = (alpha << 24) | (red << 16) | (green << 8) | blue;
    }
    model.renderToBuffer(matrices, buffer, packedLightIn, packedOverlayIn, color);
  }

  /** Renders the wings layer */
  protected void renderWings(PoseStack matrices, int packedLightIn, int packedOverlayIn, ArmorTexture texture, int color, boolean hasGlint) {
    matrices.pushPose();
    matrices.translate(0.0D, 0.0D, 0.125D);
    assert buffer != null;
    texture.renderTexture(getWings(), matrices, buffer, packedLightIn, packedOverlayIn, color, hasGlint);
    matrices.popPose();
  }


  /* Helpers */

  /** Buffer from the render living event, stored as we lose access to it later */
  @Nullable
  public static MultiBufferSource buffer;

  /** Initializes the wrapper */
  public static void init() {
    // register listeners to set and clear the buffer
    NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, RenderLivingEvent.Pre.class, event -> buffer = event.getMultiBufferSource());
    NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, RenderLivingEvent.Post.class, event -> buffer = null);
  }

  /** Wings model to render */
  @Nullable
  private static ElytraModel<LivingEntity> wingsModel;

  /** Gets or creates the elytra model */
  private ElytraModel<LivingEntity> getWings() {
    if (wingsModel == null) {
      wingsModel = new ElytraModel<>(Minecraft.getInstance().getEntityModels().bakeLayer(ModelLayers.ELYTRA));
    }
    return wingsModel;
  }

  /** Handles the unchecked cast to copy entity model properties */
  @SuppressWarnings("unchecked")
  public static <T extends LivingEntity> void copyProperties(EntityModel<T> base, EntityModel<?> other) {
    base.copyPropertiesTo((EntityModel<T>)other);
  }
}
