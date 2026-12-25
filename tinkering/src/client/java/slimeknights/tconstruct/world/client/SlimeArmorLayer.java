package slimeknights.tconstruct.world.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.object.skull.SkullModelBase;
import net.minecraft.client.renderer.PlayerSkinRenderCache;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.SkullBlockRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.EquipmentClientInfo;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Util;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.block.SkullBlock;

import java.util.function.Function;
import slimeknights.tconstruct.library.client.armor.TinkerArmorRenderer;

/** The helmet, head or block a slime wears. A slime is no humanoid, so vanilla's armor and head layers do not take it */
public class SlimeArmorLayer<M extends EntityModel<? super ArmoredSlimeState>> extends RenderLayer<ArmoredSlimeState, M> {
  private final HelmetModel helmet;
  private final EquipmentLayerRenderer equipment;
  private final PlayerSkinRenderCache playerSkins;
  private final Function<SkullBlock.Type,SkullModelBase> skulls;
  private final boolean lavaSlime;

  public SlimeArmorLayer(RenderLayerParent<ArmoredSlimeState, M> renderer, EntityRendererProvider.Context context, boolean lavaSlime) {
    super(renderer);
    EntityModelSet models = context.getModelSet();
    this.helmet = new HelmetModel(models.bakeLayer(ModelLayers.PLAYER_ARMOR.head()));
    this.equipment = context.getEquipmentRenderer();
    this.playerSkins = context.getPlayerSkinRenderCache();
    this.skulls = Util.memoize(type -> SkullBlockRenderer.createModel(models, type));
    this.lavaSlime = lavaSlime;
  }

  @Override
  public void submit(PoseStack matrices, SubmitNodeCollector collector, int light, ArmoredSlimeState state, float yRot, float xRot) {
    boolean isArmor = HumanoidArmorLayer.shouldRender(state.helmet, EquipmentSlot.HEAD);
    TinkerArmorRenderer tinkerArmor = TinkerArmorRenderer.get(state.helmet);
    if (!isArmor && tinkerArmor == null && state.wornHeadType == null && state.headItem.isEmpty()) {
      return;
    }
    matrices.pushPose();
    // the slices of a magma cube's shape part as it stretches, lifting its top
    matrices.translate(0, lavaSlime ? 1.5f - 0.425f * Math.max(state.squish, 0) : 1.5f, 0);
    matrices.scale(0.9f, 0.9f, 0.9f);
    if (tinkerArmor != null) {
      tinkerArmor.submitHelmet(state.helmet, state, matrices, collector, light);
    } else if (isArmor) {
      equipment.renderLayers(EquipmentClientInfo.LayerType.HUMANOID, state.helmet.get(DataComponents.EQUIPPABLE).assetId().orElseThrow(),
        helmet, state, state.helmet, matrices, collector, light, state.outlineColor);
    } else if (state.wornHeadType != null) {
      SkullModelBase skull = skulls.apply(state.wornHeadType);
      if (skull != null) {
        matrices.scale(CustomHeadLayer.SKULL_SCALE, CustomHeadLayer.SKULL_SCALE, CustomHeadLayer.SKULL_SCALE);
        SkullBlockRenderer.submitSkull(state.wornHeadAnimationPos, matrices, collector, light, skull, skullTexture(state), state.outlineColor, null);
      }
    } else {
      CustomHeadLayer.translateToHead(matrices, CustomHeadLayer.Transforms.DEFAULT);
      state.headItem.submit(matrices, collector, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
    }
    matrices.popPose();
  }

  /** Gets the skin of a worn head */
  private RenderType skullTexture(ArmoredSlimeState state) {
    if (state.wornHeadType == SkullBlock.Types.PLAYER && state.wornHeadProfile != null) {
      return playerSkins.getOrDefault(state.wornHeadProfile).renderType();
    }
    return SkullBlockRenderer.getSkullRenderType(state.wornHeadType, null);
  }

  /** The head part of vanilla's armor, held still */
  private static class HelmetModel extends EntityModel<ArmoredSlimeState> {
    public HelmetModel(ModelPart root) {
      super(root);
    }
  }
}
