package slimeknights.tconstruct.tools.client.material;

import com.jaymostinkering.neo.common.ItemAbilities;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider.Context;
import net.minecraft.client.renderer.entity.state.FishingHookRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.library.client.materials.MaterialRenderInfo;
import slimeknights.tconstruct.library.client.materials.MaterialRenderInfoLoader;
import slimeknights.tconstruct.library.materials.MaterialId;
import slimeknights.tconstruct.library.materials.MaterialVariantId;
import slimeknights.tconstruct.library.utils.SimpleCache;
import slimeknights.tconstruct.tools.entity.CombatFishingHook;

import javax.annotation.Nullable;
import java.util.Optional;

/** Renderer for {@link CombatFishingHook}. Mostly a recreation of {@link net.minecraft.client.renderer.entity.FishingHookRenderer} */
public class CombatFishingHookRenderer extends EntityRenderer<CombatFishingHook, CombatFishingHookRenderer.State> {
  /** Folder shared with the armour textures */
  private static final String FOLDER = "textures/tinker_armor";
  /** Texture under the local folder */
  private static final Identifier LOCAL = TConstruct.getResource("fishing_hook/material");
  /** Easier to append material variants without root */
  private static final Identifier BASE = getTexturePath(LOCAL);

  /** Gets the texture file for a name under the shared folder */
  private static Identifier getTexturePath(Identifier name) {
    return name.withPath(FOLDER + '/' + name.getPath() + ".png");
  }

  /** Checks if the given texture is valid */
  @Nullable
  private static Identifier tryTexture(String material) {
    Identifier texture = getTexturePath(LOCAL.withSuffix(material));
    if (Minecraft.getInstance().getResourceManager().getResource(texture).isPresent()) {
      return texture;
    }
    return null;
  }

  /** Cache of texture and color for each material. */
  private static final SimpleCache<MaterialVariantId,MaterialTexture> TEXTURE_CACHE = new SimpleCache<>(material -> {
    if (!MaterialId.UNKNOWN.equals(material)) {
      Optional<MaterialRenderInfo> infoOptional = MaterialRenderInfoLoader.INSTANCE.getRenderInfo(material);
      int color = -1;
      int luminosity = 0;
      if (infoOptional.isPresent()) {
        MaterialRenderInfo info = infoOptional.get();
        // first try untinted
        Identifier untinted = info.texture();
        luminosity = info.luminosity();
        if (untinted != null) {
          Identifier texture = tryTexture('_' + untinted.getNamespace() + '_' + untinted.getPath());
          if (texture != null) {
            return new MaterialTexture(texture, -1, luminosity);
          }
        }
        // fallback to tinted
        color = info.vertexColor();
        for (String fallback : info.fallbacks()) {
          Identifier texture = tryTexture('_' + fallback);
          if (texture != null) {
            return new MaterialTexture(texture, color, luminosity);
          }
        }
      }
      // tint base texture
      return new MaterialTexture(BASE, color, luminosity);
    }
    return MaterialTexture.EMPTY;
  });

  public CombatFishingHookRenderer(Context context) {
    super(context);
  }

  /** Clears any cache in the renderer. */
  public static void clearCache() {
    TEXTURE_CACHE.clear();
  }

  @Override
  public boolean shouldRender(CombatFishingHook entity, Frustum culler, double camX, double camY, double camZ, float partialTicks) {
    return super.shouldRender(entity, culler, camX, camY, camZ, partialTicks) && entity.getPlayerOwner() != null;
  }

  @Override
  protected boolean affectedByCulling(CombatFishingHook entity) {
    return false;
  }

  @Override
  public State createRenderState() {
    return new State();
  }

  @Override
  public void extractRenderState(CombatFishingHook hook, State state, float partialTicks) {
    super.extractRenderState(hook, state, partialTicks);
    state.texture = TEXTURE_CACHE.apply(hook.getMaterial());
    Player owner = hook.getPlayerOwner();
    if (owner == null) {
      state.lineOriginOffset = Vec3.ZERO;
    } else {
      float swing = Mth.sin(Mth.sqrt(owner.getSwingAnimation(partialTicks)) * (float) Math.PI);
      Vec3 playerPos = getPlayerHandPos(owner, swing, partialTicks);
      Vec3 hookPos = hook.getPosition(partialTicks).add(0.0, 0.25, 0.0);
      state.lineOriginOffset = playerPos.subtract(hookPos);
    }
  }

  /** Gets the arm holding the tool that cast the hook */
  private static HumanoidArm getHoldingArm(Player owner) {
    return owner.getMainHandItem().canPerformAction(ItemAbilities.FISHING_ROD_CAST) ? owner.getMainArm() : owner.getMainArm().getOpposite();
  }

  /** Finds where the line leaves the player's hand */
  private Vec3 getPlayerHandPos(Player owner, float swing, float partialTicks) {
    int invert = getHoldingArm(owner) == HumanoidArm.RIGHT ? 1 : -1;
    if (this.entityRenderDispatcher.options.getCameraType().isFirstPerson() && owner == Minecraft.getInstance().player) {
      float fov = this.entityRenderDispatcher.options.fov().get().intValue();
      double viewBobbingScale = 960.0 / fov;
      Vec3 viewVec = this.entityRenderDispatcher.camera
        .getNearPlane(fov)
        .getPointOnPlane(invert * 0.525F, -0.1F)
        .scale(viewBobbingScale)
        .yRot(swing * 0.5F)
        .xRot(-swing * 0.7F);
      return owner.getEyePosition(partialTicks).add(viewVec);
    } else {
      float ownerYRot = Mth.lerp(partialTicks, owner.yBodyRotO, owner.yBodyRot) * (float) (Math.PI / 180.0);
      double sin = Mth.sin(ownerYRot);
      double cos = Mth.cos(ownerYRot);
      float playerScale = owner.getScale();
      double rightOffset = invert * 0.35 * playerScale;
      double forwardOffset = 0.8 * playerScale;
      float yOffset = owner.isCrouching() ? -0.1875F : 0.0F;
      return owner.getEyePosition(partialTicks)
        .add(-cos * rightOffset - sin * forwardOffset, yOffset - 0.45 * playerScale, -sin * rightOffset + cos * forwardOffset);
    }
  }

  @Override
  public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
    poseStack.pushPose();
    poseStack.pushPose();
    poseStack.scale(0.5F, 0.5F, 0.5F);
    poseStack.rotate(camera.orientation);

    // bobber in the material's texture
    MaterialTexture texture = state.texture;
    int bobberLight = texture.applyLuminosity(state.lightCoords);
    collector.submitCustomGeometry(poseStack, texture.texture, (pose, buffer) -> {
      texture.vertex(buffer, pose, bobberLight, 0f, 0, 0, 1);
      texture.vertex(buffer, pose, bobberLight, 1f, 0, 1, 1);
      texture.vertex(buffer, pose, bobberLight, 1f, 1, 1, 0);
      texture.vertex(buffer, pose, bobberLight, 0f, 1, 0, 0);
    });
    poseStack.popPose();

    // the line back to the hand
    float xa = (float)state.lineOriginOffset.x;
    float ya = (float)state.lineOriginOffset.y;
    float za = (float)state.lineOriginOffset.z;
    float width = Minecraft.getInstance().gameRenderer.gameRenderState().windowRenderState.appropriateLineWidth;
    collector.submitCustomGeometry(poseStack, RenderTypes.lines(), (pose, buffer) -> {
      for (int i = 0; i < 16; i++) {
        float a0 = i / 16f;
        float a1 = (i + 1) / 16f;
        stringVertex(xa, ya, za, buffer, pose, a0, a1, width);
        stringVertex(xa, ya, za, buffer, pose, a1, a0, width);
      }
    });
    poseStack.popPose();
    super.submit(state, poseStack, collector, camera);
  }

  /** Adds one end of a line piece */
  private static void stringVertex(float xa, float ya, float za, VertexConsumer buffer, PoseStack.Pose pose, float aa, float nexta, float width) {
    float x = xa * aa;
    float y = ya * (aa * aa + aa) * 0.5F + 0.25F;
    float z = za * aa;
    float nx = xa * nexta - x;
    float ny = ya * (nexta * nexta + nexta) * 0.5F + 0.25F - y;
    float nz = za * nexta - z;
    float length = Mth.sqrt(nx * nx + ny * ny + nz * nz);
    nx /= length;
    ny /= length;
    nz /= length;
    buffer.addVertex(pose, x, y, z).setColor(0xFF000000).setNormal(pose, nx, ny, nz).setLineWidth(width);
  }

  /** Hook state that also carries the bobber's material texture */
  public static class State extends FishingHookRenderState {
    private MaterialTexture texture = MaterialTexture.EMPTY;
  }

  private record MaterialTexture(RenderType texture, int luminosity, int color) {
    public static final MaterialTexture EMPTY = new MaterialTexture(BASE, -1, 0);

    public MaterialTexture(Identifier texture, int color, int luminosity) {
      this(RenderTypes.entityCutout(texture), luminosity, color);
    }

    /** Applies luminosity to the given lightmap color */
    public int applyLuminosity(int packedLight) {
      if (luminosity >= 15) {
        return 0xF000F0;
      }
      if (luminosity > 0) {
        // raises both the block and the sky light to the material's glow
        return Math.max(luminosity, (packedLight & 0xFFFF) >> 4) << 4
          | Math.max(luminosity, packedLight >> 20 & 0xFFFF) << 20;
      }
      return packedLight;
    }

    /** Draws a vertex using this texture. */
    public void vertex(VertexConsumer consumer, PoseStack.Pose pose, int lightmap, float pX, int pY, int pU, int pV) {
      consumer.addVertex(pose, pX - 0.5f, pY - 0.5f, 0f)
        .setColor(color)
        .setUv(pU, pV)
        .setOverlay(OverlayTexture.NO_OVERLAY)
        .setLight(lightmap)
        .setNormal(pose, 0.0F, 1.0F, 0.0F);
    }
  }
}
