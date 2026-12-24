package slimeknights.tconstruct.shared;

import com.jaymostinkering.neo.client.event.RegisterClientReloadListenersEvent;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.world.item.Items;
import slimeknights.tconstruct.gadgets.TinkerGadgets;
import slimeknights.tconstruct.library.client.particle.SlimeParticle;
import slimeknights.tconstruct.library.utils.DomainDisplayName;
import slimeknights.tconstruct.shared.block.SlimeType;
import slimeknights.tconstruct.shared.client.FluidParticle;
import slimeknights.tconstruct.world.TinkerWorld;

/** Client start-up for what every module shares */
public class CommonsClientEvents {
  private CommonsClientEvents() {}

  /** Runs this module's client start-up */
  public static void init(RegisterClientReloadListenersEvent listeners) {
    DomainDisplayName.addResourceListener(listeners);

    ParticleProviderRegistry particles = ParticleProviderRegistry.getInstance();
    particles.register(TinkerCommons.fluidParticle.get(), new FluidParticle.Factory());
    particles.register(TinkerWorld.skySlimeParticle.get(), new SlimeParticle.Factory(SlimeType.SKY));
    particles.register(TinkerWorld.enderSlimeParticle.get(), new SlimeParticle.Factory(SlimeType.ENDER));
    particles.register(TinkerWorld.terracubeParticle.get(), new SlimeParticle.Factory(Items.CLAY_BALL));

    // every entity needs a renderer or the game stops when one comes into view; these get their real ones with the
    // slime world and the gadgets
    EntityRendererRegistry.register(TinkerWorld.skySlimeEntity.get(), NoopRenderer::new);
    EntityRendererRegistry.register(TinkerWorld.enderSlimeEntity.get(), NoopRenderer::new);
    EntityRendererRegistry.register(TinkerWorld.terracubeEntity.get(), NoopRenderer::new);
    EntityRendererRegistry.register(TinkerGadgets.itemFrameEntity.get(), NoopRenderer::new);
    EntityRendererRegistry.register(TinkerGadgets.armorStandEntity.get(), NoopRenderer::new);
  }
}
