package moth.tempestra.client;

import moth.tempestra.TempestraMod;
import moth.tempestra.client.lightning.ClientLightningVisualManager;
import moth.tempestra.client.lightning.TempestraLightningRenderer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.world.entity.EntityTypes;

public class TempestraClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        TempestraMod.initializeClient();
        EntityRenderers.register(EntityTypes.LIGHTNING_BOLT, TempestraLightningRenderer::new);
        ClientTickEvents.END_CLIENT_TICK.register(ClientLightningVisualManager::tick);
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> ClientLightningVisualManager.clear());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ClientLightningVisualManager.clear());
        LevelRenderEvents.COLLECT_SUBMITS.register(ClientLightningVisualManager::render);
    }
}
