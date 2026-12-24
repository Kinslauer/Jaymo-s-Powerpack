package com.jaymoskitchen.client.snow;

import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import com.jaymoskitchen.snow.Snow;
import com.jaymoskitchen.client.snow.SnowClient;
import com.jaymoskitchen.client.snow.clash.ClashClient;
import com.jaymoskitchen.client.snow.frost.MobFrostFeature;
import com.jaymoskitchen.client.snow.frost.SnowHudOverlay;
import com.jaymoskitchen.client.snow.render.BigSnowballRenderer;
import com.jaymoskitchen.client.snow.render.SnowAngelRenderer;
import com.jaymoskitchen.client.snow.render.SnowballCubeRenderer;
import com.jaymoskitchen.client.snow.render.SnowmanRenderer;
import com.jaymoskitchen.snow.registry.ModBlocks;
import com.jaymoskitchen.snow.registry.ModEntities;

/** Client side of snow play, started from {@code JaymosKitchenClient}. */
public final class SnowFabricClient {
    private SnowFabricClient() {
    }

    public static void init() {
        EntityRenderers.register((EntityType)EntityTypes.SNOWBALL, SnowballCubeRenderer::new);
        EntityRenderers.register(ModEntities.BIG_SNOWBALL, BigSnowballRenderer::new);
        EntityRenderers.register(ModEntities.SNOWMAN, SnowmanRenderer::new);
        BlockEntityRenderers.register(ModBlocks.SNOW_ANGEL_ENTITY, ctx -> new SnowAngelRenderer());
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> SnowFabricClient.addMobFrost(renderer, helper));
        HudElementRegistry.attachElementAfter((Identifier)VanillaHudElements.MISC_OVERLAYS, (Identifier)Snow.id("snow_clash"), (HudElement)SnowFabricClient.hud(ClashClient::render));
        HudElementRegistry.attachElementAfter((Identifier)VanillaHudElements.MISC_OVERLAYS, (Identifier)Snow.id("face_snow"), (HudElement)SnowFabricClient.hud(SnowHudOverlay::render));
        HudElementRegistry.attachElementAfter((Identifier)VanillaHudElements.CROSSHAIR, (Identifier)Snow.id("charge_bar"), (HudElement)SnowFabricClient.hud(SnowClient::renderChargeBar));
        SnowClient.init();
    }

    private static HudElement hud(BiConsumer<GuiGraphicsExtractor, DeltaTracker> draw) {
        return draw::accept;
    }

    private static void addMobFrost(LivingEntityRenderer<?, ?, ?> renderer, LivingEntityRenderLayerRegistrationCallback.RegistrationHelper helper) {
        helper.register(new MobFrostFeature(renderer));
    }
}

