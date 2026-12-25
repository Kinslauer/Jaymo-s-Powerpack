package com.jaymoskitchen.client.snow.render;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Locale;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import com.jaymoskitchen.client.snow.ClientCompat;
import com.jaymoskitchen.snow.registry.ModBlocks;
import com.jaymoskitchen.snow.registry.SnowballLookBlock;

public final class SnowballStyle {
    public static Model model = Model.CUBE;

    private SnowballStyle() {
    }

    public static void renderCentered(PoseStack matrices, SubmitNodeCollector queue, int light, int outline, float size) {
        SnowballStyle.renderCentered(matrices, queue, light, outline, size, false, 0);
    }

    public static void renderCentered(PoseStack matrices, SubmitNodeCollector queue, int light, int outline, float size, boolean packed) {
        SnowballStyle.renderCentered(matrices, queue, light, outline, size, packed, 0);
    }

    public static void renderCentered(PoseStack matrices, SubmitNodeCollector queue, int light, int outline, float size, boolean packed, int seed) {
        BlockState state = (BlockState)(packed ? ModBlocks.PACKED_SNOWBALL : ModBlocks.SNOWBALL).defaultBlockState().setValue((Property)SnowballLookBlock.VARIANT, (Comparable)Integer.valueOf(Math.floorMod(seed * 31 + 7, 4)));
        for (float[] b : SnowballStyle.model.boxes) {
            matrices.pushPose();
            matrices.scale(size, size, size);
            matrices.translate(b[0], b[1], b[2]);
            matrices.scale(b[3] - b[0], b[4] - b[1], b[5] - b[2]);
            ClientCompat.submitBlock(queue, matrices, state, light, outline);
            matrices.popPose();
        }
    }

    public static enum Model {
        CUBE(new float[][]{{-0.5f, -0.5f, -0.5f, 0.5f, 0.5f, 0.5f}}),
        CHIPPED(new float[][]{{-0.5f, -0.43f, -0.42f, 0.5f, 0.43f, 0.42f}, {-0.42f, -0.5f, -0.43f, 0.42f, 0.5f, 0.43f}, {-0.43f, -0.42f, -0.5f, 0.43f, 0.42f, 0.5f}}),
        ROUND(new float[][]{{-0.5f, -0.23f, -0.23f, 0.5f, 0.23f, 0.23f}, {-0.23f, -0.5f, -0.23f, 0.23f, 0.5f, 0.23f}, {-0.23f, -0.23f, -0.5f, 0.23f, 0.23f, 0.5f}, {-0.35f, -0.35f, -0.28f, 0.35f, 0.35f, 0.28f}, {-0.35f, -0.28f, -0.35f, 0.35f, 0.28f, 0.35f}, {-0.28f, -0.35f, -0.35f, 0.28f, 0.35f, 0.35f}}),
        LUMPY(new float[][]{{-0.45f, -0.45f, -0.45f, 0.45f, 0.45f, 0.45f}, {-0.05f, 0.39f, -0.3f, 0.35f, 0.53f, 0.06f}, {-0.37f, -0.1f, -0.53f, -0.03f, 0.3f, -0.39f}, {0.39f, -0.36f, -0.06f, 0.52f, 0.0f, 0.36f}, {-0.52f, 0.05f, -0.25f, -0.4f, 0.35f, 0.05f}, {-0.07f, -0.3f, 0.4f, 0.31f, 0.0f, 0.53f}, {-0.3f, -0.51f, -0.1f, 0.1f, -0.41f, 0.3f}}),
        BROKEN(new float[][]{{-0.5f, -0.25f, -0.5f, 0.5f, 0.2f, 0.5f}, {-0.5f, 0.2f, -0.5f, 0.15f, 0.5f, 0.5f}, {0.15f, 0.2f, -0.5f, 0.5f, 0.5f, 0.05f}, {-0.5f, -0.5f, -0.5f, 0.25f, -0.25f, 0.5f}, {0.25f, -0.5f, -0.5f, 0.5f, -0.25f, 0.1f}});

        final float[][] boxes;

        private Model(float[][] boxes) {
            this.boxes = boxes;
        }

        public String id() {
            return this.name().toLowerCase(Locale.ROOT);
        }
    }
}

