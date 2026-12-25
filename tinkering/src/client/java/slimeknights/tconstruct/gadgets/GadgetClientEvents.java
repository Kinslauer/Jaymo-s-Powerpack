package slimeknights.tconstruct.gadgets;

import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import slimeknights.tconstruct.gadgets.client.FancyArmorStandRenderer;
import slimeknights.tconstruct.gadgets.client.FancyItemFrameRenderer;

/** Client start-up for the gadgets */
public class GadgetClientEvents {
  private GadgetClientEvents() {}

  /** Runs this module's client start-up */
  public static void init() {
    FancyItemFrameRenderer.registerModels();
    EntityRendererRegistry.register(TinkerGadgets.itemFrameEntity.get(), FancyItemFrameRenderer::new);
    EntityRendererRegistry.register(TinkerGadgets.armorStandEntity.get(), FancyArmorStandRenderer::new);
  }
}
