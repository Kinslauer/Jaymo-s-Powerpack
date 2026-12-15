// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.fabric;

import com.jaymoskingdoms.graveyard.GraveyardClient;
import com.jaymoskingdoms.graveyard.client.FragmentSpotHints;
import com.jaymoskingdoms.graveyard.gui.OssuaryScreen;
import com.jaymoskingdoms.graveyard.init.*;
import com.jaymoskingdoms.graveyard.particles.GraveyardFogParticle;
import com.jaymoskingdoms.graveyard.particles.GraveyardHandParticle;
import com.jaymoskingdoms.graveyard.particles.GraveyardSoulParticle;
import com.jaymoskingdoms.graveyard.entities.animation.AnimationPreviewClient;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import com.jaymoskingdoms.graveyard.gui.OssuaryScreen;
import com.jaymoskingdoms.graveyard.platform.ChronicleSync;
import com.jaymoskingdoms.graveyard.platform.OssuaryRecipesSync;
import com.jaymoskingdoms.graveyard.chronicle.client.ClientChronicle;
import com.jaymoskingdoms.graveyard.chronicle.client.ChronicleButton;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.particle.SonicBoomParticle;
import net.minecraft.client.color.block.BlockTintSources;
import java.util.List;

public class GraveyardClientFabric implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        GraveyardClient.init();
        GraveyardClient.postInit();

        MenuScreens.register(TGScreens.OSSUARY_SCREEN_HANDLER, OssuaryScreen::new);
        ClientTickEvents.END_CLIENT_TICK.register(AnimationPreviewClient::clientTick);
        ClientTickEvents.END_CLIENT_TICK.register(FragmentSpotHints::clientTick);
        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> ChronicleButton.addTo(screen, Screens.getWidgets(screen)::add));

        ParticleProviderRegistry.getInstance().register(TGParticles.GRAVEYARD_FOG_PARTICLE, GraveyardFogParticle.FogFactory::new);
        ParticleProviderRegistry.getInstance().register(TGParticles.GRAVEYARD_SOUL_PARTICLE, GraveyardSoulParticle.Factory::new);
        ParticleProviderRegistry.getInstance().register(TGParticles.GRAVEYARD_HAND_PARTICLE, GraveyardHandParticle.Factory::new);
        ParticleProviderRegistry.getInstance().register(TGParticles.GRAVEYARD_LEFT_HAND_PARTICLE, GraveyardHandParticle.Factory::new);
        ParticleProviderRegistry.getInstance().register(TGParticles.GRAVEYARD_SOUL_BEAM_PARTICLE, SonicBoomParticle.Provider::new);

        BlockColorRegistry.register(List.of(BlockTintSources.grassBlock()), TGBlocks.TG_GRASS_BLOCK.get());

        ClientPlayNetworking.registerGlobalReceiver(ChronicleSync.TYPE, (payload, context) -> ClientChronicle.receive(payload.found(), payload.newlyFound()));
        ClientPlayNetworking.registerGlobalReceiver(OssuaryRecipesSync.TYPE, (payload, context) -> OssuaryScreen.receive(payload));
    }
}
