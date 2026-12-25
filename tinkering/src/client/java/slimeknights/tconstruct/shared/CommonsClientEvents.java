package slimeknights.tconstruct.shared;

import com.jaymostinkering.neo.client.event.RegisterClientReloadListenersEvent;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import slimeknights.tconstruct.library.utils.DomainDisplayName;
import slimeknights.tconstruct.shared.client.FluidParticle;

/** Client start-up for what every module shares */
public class CommonsClientEvents {
  private CommonsClientEvents() {}

  /** Runs this module's client start-up */
  public static void init(RegisterClientReloadListenersEvent listeners) {
    DomainDisplayName.addResourceListener(listeners);

    ParticleProviderRegistry particles = ParticleProviderRegistry.getInstance();
    particles.register(TinkerCommons.fluidParticle.get(), new FluidParticle.Factory());
  }
}
