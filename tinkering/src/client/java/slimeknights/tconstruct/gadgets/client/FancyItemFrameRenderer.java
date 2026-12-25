package slimeknights.tconstruct.gadgets.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mojang.math.Transformation;
import net.fabricmc.fabric.api.client.model.loading.v1.ExtraModelKey;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.SimpleUnbakedExtraModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MapRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.ItemFrameRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.Vec3;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.gadgets.entity.FancyItemFrameEntity;
import slimeknights.tconstruct.gadgets.entity.FrameType;

import java.util.EnumMap;
import java.util.Map;

/**
 * Draws the fancy item frames. The game's own frame renderer always turns the item in steps of an eighth and only knows
 * its two frame models, so this one stands beside it rather than on top of it.
 */
public class FancyItemFrameRenderer extends EntityRenderer<FancyItemFrameEntity, FancyItemFrameRenderer.State> {
  /** Light the manyullyn frame gives itself */
  private static final int MANYULLYN_LIGHT = 7;
  /** Light of a map in a lit frame, matching the glow item frame */
  private static final int MAP_FULL_BRIGHT = 15728850;

  /** Frame models by type, first without a map and then with one */
  private static final Map<FrameType, ExtraModelKey<BlockStateModel>> MODELS = new EnumMap<>(FrameType.class);
  private static final Map<FrameType, ExtraModelKey<BlockStateModel>> MAP_MODELS = new EnumMap<>(FrameType.class);

  /** Asks the game to load the frame models, which no block uses */
  public static void registerModels() {
    for (FrameType type : FrameType.values()) {
      MODELS.put(type, ExtraModelKey.create(() -> "tconstruct " + type.getSerializedName() + " item frame"));
      MAP_MODELS.put(type, ExtraModelKey.create(() -> "tconstruct " + type.getSerializedName() + " item frame with map"));
    }
    ModelLoadingPlugin.register(context -> {
      for (FrameType type : FrameType.values()) {
        // the two gold frames look the same
        String name = "block/frame/" + (type == FrameType.REVERSED_GOLD ? FrameType.GOLD : type).getSerializedName();
        context.addModel(MODELS.get(type), SimpleUnbakedExtraModel.blockStateModel(TConstruct.getResource(name)));
        context.addModel(MAP_MODELS.get(type), SimpleUnbakedExtraModel.blockStateModel(TConstruct.getResource(name + "_map")));
      }
    });
  }

  private final ItemModelResolver itemModelResolver;
  private final MapRenderer mapRenderer;

  public FancyItemFrameRenderer(EntityRendererProvider.Context context) {
    super(context);
    this.itemModelResolver = context.getItemModelResolver();
    this.mapRenderer = context.getMapRenderer();
  }

  @Override
  protected int getBlockLightLevel(FancyItemFrameEntity frame, BlockPos pos) {
    int baseLight = super.getBlockLightLevel(frame, pos);
    return frame.getFrameType() == FrameType.MANYULLYN ? Math.max(MANYULLYN_LIGHT, baseLight) : baseLight;
  }

  @Override
  public Vec3 getRenderOffset(State state) {
    return new Vec3(state.direction.getStepX() * 0.3f, -0.25, state.direction.getStepZ() * 0.3f);
  }

  @Override
  protected boolean shouldShowName(FancyItemFrameEntity frame, double distanceSq) {
    return !Minecraft.getInstance().gui.hud.isHidden() && this.entityRenderDispatcher.crosshairPickEntity == frame && frame.getItem().getCustomName() != null;
  }

  @Override
  protected Component getNameTag(FancyItemFrameEntity frame) {
    return frame.getItem().getHoverName();
  }

  @Override
  public State createRenderState() {
    return new State();
  }

  @Override
  public void extractRenderState(FancyItemFrameEntity frame, State state, float partialTicks) {
    super.extractRenderState(frame, state, partialTicks);
    ItemStack stack = frame.getItem();
    state.type = frame.getFrameType();
    state.direction = frame.getDirection();
    state.rotation = frame.getRotation();
    state.isGlowFrame = state.type == FrameType.MANYULLYN;
    this.itemModelResolver.updateForNonLiving(state.item, stack, ItemDisplayContext.FIXED, frame);

    // maps
    state.mapId = null;
    if (!stack.isEmpty()) {
      MapId mapId = frame.getFramedMapId(stack);
      if (mapId != null) {
        MapItemSavedData mapData = frame.level().getMapData(mapId);
        if (mapData != null) {
          this.mapRenderer.extractRenderState(mapId, mapData, state.mapRenderState);
          state.mapId = mapId;
        }
      }
    }

    // clear does not render the frame if filled
    state.frameModel.clear();
    if (!state.isInvisible && (state.type != FrameType.CLEAR || stack.isEmpty())) {
      BlockStateModel model = Minecraft.getInstance().getModelManager().getModel((state.mapId != null ? MAP_MODELS : MODELS).get(state.type));
      if (model != null) {
        BlockModelRenderState frameModel = state.frameModel;
        model.collectParts(frameModel.scratchRandomSource(42L), frameModel.setupModel(Transformation.IDENTITY.getMatrix(), model.hasMaterialFlag(BakedQuad.FLAG_TRANSLUCENT)));
      }
    }
  }

  @Override
  public void submit(State state, PoseStack matrices, SubmitNodeCollector collector, CameraRenderState camera) {
    super.submit(state, matrices, collector, camera);

    // orient the renderer
    matrices.pushPose();
    Direction facing = state.direction;
    Vec3 offset = this.getRenderOffset(state);
    matrices.translate(facing.getStepX() * 0.46875 - offset.x(), facing.getStepY() * 0.46875 - offset.y(), facing.getStepZ() * 0.46875 - offset.z());
    if (facing.getAxis().isHorizontal()) {
      matrices.rotateDegrees(Axis.YP, 180 - facing.toYRot());
    } else {
      matrices.rotateDegrees(Axis.XP, -90 * facing.getAxisDirection().getStep());
      matrices.rotateDegrees(Axis.YP, 180);
    }

    // render the frame
    if (!state.frameModel.isEmpty()) {
      matrices.pushPose();
      matrices.translate(-0.5f, -0.5f, -0.5f);
      state.frameModel.submit(matrices, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
      matrices.popPose();
    }

    // render the item, against the wall if the frame was made invisible
    matrices.translate(0, 0, state.isInvisible ? 0.5f : 0.4375f);
    int steps = state.type.hasMoreRotations() ? 16 : 8;
    if (state.mapId != null) {
      // maps only turn in quarters
      matrices.rotateDegrees(Axis.ZP, (state.rotation + 2) % 4 * 90);
      matrices.scale(0.0078125f, 0.0078125f, 0.0078125f);
      matrices.translate(-64, -64, -1);
      this.mapRenderer.render(state.mapRenderState, matrices, collector, true, state.isGlowFrame ? MAP_FULL_BRIGHT : state.lightCoords);
    } else if (!state.item.isEmpty()) {
      matrices.rotateDegrees(Axis.ZP, state.rotation * 360f / steps);
      float scale = state.type == FrameType.CLEAR ? 0.75f : 0.5f;
      matrices.scale(scale, scale, scale);
      state.item.submit(matrices, collector, state.isGlowFrame ? LightCoordsUtil.FULL_BRIGHT : state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
    }
    matrices.popPose();
  }

  /** What is drawn of a frame */
  public static class State extends ItemFrameRenderState {
    public FrameType type = FrameType.GOLD;
  }
}
