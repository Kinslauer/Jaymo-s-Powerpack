package dev.obscuria.remnants.client;

import dev.obscuria.remnants.AncientRemnants;
import dev.obscuria.remnants.client.model.ModelElderheart;
import dev.obscuria.remnants.client.particle.CrystalParticle;
import dev.obscuria.remnants.client.renderer.ElderheartRenderer;
import dev.obscuria.remnants.client.screen.MonolithCodexScreen;
import dev.obscuria.remnants.client.sound.ElderheartSoundInstance;
import dev.obscuria.remnants.common.entity.Elderheart;
import dev.obscuria.remnants.network.ClientboundBlessingAcquiredPayload;
import dev.obscuria.remnants.registry.AncientRemnantsEntityTypes;
import dev.obscuria.remnants.registry.AncientRemnantsParticleTypes;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.core.RegistryAccess;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public final class AncientRemnantsClient {

    public static void init() {
        ModelLayerRegistry.registerModelLayer(ModelElderheart.LAYER, ModelElderheart::createBodyLayer);
        EntityRendererRegistry.register(AncientRemnantsEntityTypes.ELDERHEART.type(), ElderheartRenderer::new);
        ParticleProviderRegistry.getInstance().register(AncientRemnantsParticleTypes.CRYSTAL.type(), CrystalParticle.Provider::new);
        ClientPlayNetworking.registerGlobalReceiver(ClientboundBlessingAcquiredPayload.TYPE,
                (payload, context) -> ClientboundBlessingAcquiredPayload.handle(context.player(), payload));
    }

    public static @Nullable Player localPlayer() {
        return Minecraft.getInstance().player;
    }

    public static void openMonolithCodexScreen(ItemStack stack, RegistryAccess registryAccess) {
        Minecraft.getInstance().setScreenAndShow(new MonolithCodexScreen(stack, registryAccess));
    }

    public static void playElderheartSound(Elderheart elderheart, SoundEvent soundEvent) {
        ElderheartSoundInstance.play(elderheart, soundEvent);
    }
}
