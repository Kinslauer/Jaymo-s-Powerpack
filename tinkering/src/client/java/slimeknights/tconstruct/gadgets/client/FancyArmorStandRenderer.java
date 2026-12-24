package slimeknights.tconstruct.gadgets.client;

import net.minecraft.client.renderer.entity.ArmorStandRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider.Context;
import net.minecraft.client.renderer.entity.state.ArmorStandRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.decoration.ArmorStand;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.gadgets.entity.FancyArmorStandEntity;
import slimeknights.tconstruct.gadgets.entity.FancyArmorStandEntity.StandType;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/** Renderer for fancy armor stands */
public class FancyArmorStandRenderer extends ArmorStandRenderer {
  private static final Map<StandType, Identifier> TEXTURES = new EnumMap<>(StandType.class);
  static {
    Identifier base = TConstruct.getResource("textures/entity/armorstand/");
    for (StandType type : StandType.values()) {
      TEXTURES.put(type, base.withSuffix(type.name().toLowerCase(Locale.ROOT) + ".png"));
    }
  }

  public FancyArmorStandRenderer(Context context) {
    super(context);
  }

  @Override
  public State createRenderState() {
    return new State();
  }

  @Override
  public void extractRenderState(ArmorStand entity, ArmorStandRenderState state, float partialTicks) {
    super.extractRenderState(entity, state, partialTicks);
    FancyArmorStandEntity stand = (FancyArmorStandEntity)entity;
    ((State)state).type = stand.getStandType();
    if (stand.isClearHidden()) {
      ((State)state).clearHidden = true;
      // or the stand is drawn as a ghost, as an invisible team mate is
      state.isInvisibleToPlayer = true;
    } else {
      ((State)state).clearHidden = false;
    }
    if (stand.getStandType().isFullbright()) {
      state.lightCoords = LightCoordsUtil.FULL_BRIGHT;
    }
  }

  @Override
  public Identifier getTextureLocation(ArmorStandRenderState state) {
    return TEXTURES.get(((State)state).type);
  }

  @Override
  protected boolean isBodyVisible(ArmorStandRenderState state) {
    return super.isBodyVisible(state) && !((State)state).clearHidden;
  }

  /** What is drawn of a stand */
  public static class State extends ArmorStandRenderState {
    public StandType type = StandType.BAMBOO;
    /** If true, this is a clear stand wearing something, which is all that is drawn of it */
    public boolean clearHidden = false;
  }
}
