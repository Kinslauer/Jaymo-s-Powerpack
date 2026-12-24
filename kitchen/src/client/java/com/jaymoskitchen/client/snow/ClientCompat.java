package com.jaymoskitchen.client.snow;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

public final class ClientCompat {
    private static final BlockDisplayContext BLOCK_CONTEXT = BlockDisplayContext.create();
    private static final BlockModelRenderState BLOCK = new BlockModelRenderState();
    private static BlockModelResolver blockModels;

    private ClientCompat() {
    }

    public static boolean hudHidden(Minecraft client) {
        return client.gui.hud.isHidden();
    }

    @Nullable
    public static Screen screen(Minecraft client) {
        return client.gui.screen();
    }

    public static Camera camera(Minecraft client) {
        return client.gameRenderer.mainCamera();
    }

    public static void submitBlock(SubmitNodeCollector queue, PoseStack matrices, BlockState state, int light, int outline) {
        if (blockModels == null) {
            blockModels = new BlockModelResolver(Minecraft.getInstance().getModelManager());
        }
        blockModels.update(BLOCK, state, BLOCK_CONTEXT);
        BLOCK.submit(matrices, queue, light, OverlayTexture.NO_OVERLAY, outline);
    }

    public static final class PaintedTexture {
        public final Identifier id;
        private final DynamicTexture texture;

        public PaintedTexture(Identifier id, String label, int width, int height) {
            this.id = id;
            this.texture = new DynamicTexture(() -> label, width, height, false);
            Minecraft.getInstance().getTextureManager().register(id, (AbstractTexture)this.texture);
        }

        public NativeImage pixels() {
            return this.texture.getPixels();
        }

        public void upload() {
            this.texture.upload();
        }

        public void release() {
            Minecraft.getInstance().getTextureManager().release(this.id);
        }
    }
}

