package com.jaymoskitchen.client.snow.frost;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import com.jaymoskitchen.snow.Compat;
import com.jaymoskitchen.client.snow.ClientCompat;
import com.jaymoskitchen.client.snow.frost.FrostClient;
import com.jaymoskitchen.snow.registry.ModBlocks;
import com.jaymoskitchen.snow.registry.SnowballLookBlock;

public final class FrostClumps {
    private static final BlockState SNOW = ModBlocks.SNOWBALL.defaultBlockState();
    private static int clumpIndex;
    private static final BlockState ICE;
    private static final BlockState ICE_CLEAR;
    private static final float PX = 0.0625f;

    private static BlockState vary(BlockState block) {
        if (block != SNOW) {
            return block;
        }
        return (BlockState)block.setValue((Property)SnowballLookBlock.VARIANT, (Comparable)Integer.valueOf((clumpIndex++ * 3 + 1) % 4));
    }

    private FrostClumps() {
    }

    private static float grow(float level, int step) {
        float t = Compat.clamp(level - (float)(step - 1), 0.0f, 1.0f);
        if (t <= 0.0f) {
            return 0.0f;
        }
        float p = t - 1.0f;
        return 1.0f + 2.7f * p * p * p + 1.7f * p * p;
    }

    public static void render(PoseStack matrices, SubmitNodeCollector queue, int light, HumanoidModel<?> model, FrostClient.Shown frost, boolean firstPerson) {
        clumpIndex = 0;
        float level = frost.body();
        ModelPart root = model.root();
        float g = FrostClumps.grow(level, 1);
        if (g > 0.0f) {
            FrostClumps.clump(matrices, queue, light, root, model.body, SNOW, 0.0f, 4.0f, -2.2f, 5.0f * g, 4.0f * g, 1.4f * g);
        }
        if ((g = FrostClumps.grow(level, 2)) > 0.0f) {
            FrostClumps.clump(matrices, queue, light, root, model.rightArm, SNOW, -1.6f, 4.0f, 0.0f, 2.2f * g, 4.0f * g, 2.4f * g);
            FrostClumps.clump(matrices, queue, light, root, model.leftArm, SNOW, 1.6f, 4.0f, 0.0f, 2.2f * g, 4.0f * g, 2.4f * g);
        }
        if ((g = FrostClumps.grow(level, 3)) > 0.0f) {
            FrostClumps.clump(matrices, queue, light, root, model.rightLeg, SNOW, 0.0f, 6.0f, -1.6f, 3.0f * g, 4.0f * g, 1.6f * g);
            FrostClumps.clump(matrices, queue, light, root, model.leftLeg, SNOW, 0.0f, 7.0f, -1.6f, 3.0f * g, 4.0f * g, 1.6f * g);
        }
        if ((g = FrostClumps.grow(level, 4)) > 0.0f) {
            FrostClumps.clump(matrices, queue, light, root, model.body, ICE, 0.0f, 2.0f, 2.2f, 7.0f * g, 5.0f * g, 1.2f * g);
            FrostClumps.clump(matrices, queue, light, root, model.rightArm, ICE, -1.0f, -1.5f, 0.0f, 4.4f * g, 1.6f * g, 4.4f * g);
            FrostClumps.clump(matrices, queue, light, root, model.leftArm, ICE, 1.0f, -1.5f, 0.0f, 4.4f * g, 1.6f * g, 4.4f * g);
            if (!firstPerson) {
                FrostClumps.clump(matrices, queue, light, root, model.head, ICE, 0.0f, -8.4f, 0.0f, 7.0f * g, 1.4f * g, 7.0f * g);
            }
        }
        if ((g = Compat.clamp(level - 4.0f, 0.0f, 1.0f)) > 0.0f) {
            float s = 0.55f + 0.45f * g;
            FrostClumps.clump(matrices, queue, light, root, model.body, ICE_CLEAR, 0.0f, 6.0f, 0.0f, 9.4f * s, 12.6f * s, 5.4f * s);
            FrostClumps.clump(matrices, queue, light, root, model.rightArm, ICE_CLEAR, -1.0f, 4.0f, 0.0f, 4.8f * s, 12.8f * s, 4.8f * s);
            FrostClumps.clump(matrices, queue, light, root, model.leftArm, ICE_CLEAR, 1.0f, 4.0f, 0.0f, 4.8f * s, 12.8f * s, 4.8f * s);
            FrostClumps.clump(matrices, queue, light, root, model.rightLeg, ICE_CLEAR, 0.0f, 6.0f, 0.0f, 4.8f * s, 12.6f * s, 4.8f * s);
            FrostClumps.clump(matrices, queue, light, root, model.leftLeg, ICE_CLEAR, 0.0f, 6.0f, 0.0f, 4.8f * s, 12.6f * s, 4.8f * s);
            if (!firstPerson) {
                FrostClumps.clump(matrices, queue, light, root, model.head, ICE_CLEAR, 0.0f, -4.0f, 0.0f, 9.4f * s, 9.4f * s, 9.4f * s);
            }
        }
        if (!firstPerson && frost.face() > 0.0f) {
            float face = frost.face();
            g = FrostClumps.grow(face, 1);
            if (g > 0.0f) {
                FrostClumps.clump(matrices, queue, light, root, model.head, SNOW, 0.0f, -4.0f, -4.4f, 5.0f * g, 4.0f * g, 1.2f * g);
            }
            if ((g = FrostClumps.grow(face, 2)) > 0.0f) {
                FrostClumps.clump(matrices, queue, light, root, model.head, SNOW, -2.2f, -5.5f, -4.6f, 3.0f * g, 2.5f * g, 1.4f * g);
            }
            if ((g = FrostClumps.grow(face, 4)) > 0.0f) {
                FrostClumps.clump(matrices, queue, light, root, model.head, SNOW, 2.2f, -2.5f, -4.6f, 3.5f * g, 3.0f * g, 1.4f * g);
            }
            if ((g = FrostClumps.grow(face, 6)) > 0.0f) {
                FrostClumps.clump(matrices, queue, light, root, model.head, SNOW, 0.0f, -6.5f, -4.2f, 8.4f * g, 2.0f * g, 1.6f * g);
            }
        }
    }

    private static void clump(PoseStack matrices, SubmitNodeCollector queue, int light, ModelPart root, ModelPart part, BlockState block, float x, float y, float z, float sx, float sy, float sz) {
        if (!part.visible) {
            return;
        }
        matrices.pushPose();
        root.translateAndRotate(matrices);
        part.translateAndRotate(matrices);
        matrices.translate(x * 0.0625f, y * 0.0625f, z * 0.0625f);
        matrices.scale(-sx * 0.0625f, -sy * 0.0625f, sz * 0.0625f);
        matrices.translate(-0.5f, -0.5f, -0.5f);
        ClientCompat.submitBlock(queue, matrices, FrostClumps.vary(block), light, 0);
        matrices.popPose();
    }

    public static void renderMob(PoseStack matrices, SubmitNodeCollector queue, int light, float width, float height, FrostClient.Shown frost) {
        clumpIndex = 0;
        float level = frost.body();
        float w = Math.max(0.3f, width);
        float h = Math.max(0.3f, height);
        float half = w / 2.0f;
        float g = FrostClumps.grow(level, 1);
        if (g > 0.0f) {
            FrostClumps.box(matrices, queue, light, SNOW, 0.0f, h + 0.04f * h * g, 0.0f, w * 0.75f * g, Math.max(0.08f, h * 0.1f) * g, w * 0.75f * g);
        }
        if ((g = FrostClumps.grow(level, 2)) > 0.0f) {
            FrostClumps.box(matrices, queue, light, SNOW, half, h * 0.62f, w * 0.1f, w * 0.3f * g, h * 0.28f * g, w * 0.5f * g);
            FrostClumps.box(matrices, queue, light, SNOW, -half, h * 0.55f, -w * 0.1f, w * 0.3f * g, h * 0.28f * g, w * 0.5f * g);
        }
        if ((g = FrostClumps.grow(level, 3)) > 0.0f) {
            FrostClumps.box(matrices, queue, light, SNOW, w * 0.1f, h * 0.3f, half, w * 0.5f * g, h * 0.26f * g, w * 0.3f * g);
            FrostClumps.box(matrices, queue, light, SNOW, -w * 0.1f, h * 0.38f, -half, w * 0.5f * g, h * 0.26f * g, w * 0.3f * g);
        }
        if ((g = FrostClumps.grow(level, 4)) > 0.0f) {
            FrostClumps.box(matrices, queue, light, ICE, 0.0f, h + h * 0.1f, 0.0f, w * 0.95f * g, Math.max(0.06f, h * 0.07f) * g, w * 0.95f * g);
        }
        if ((g = Compat.clamp(level - 4.0f, 0.0f, 1.0f)) > 0.0f) {
            float s = 0.6f + 0.4f * g;
            FrostClumps.box(matrices, queue, light, ICE_CLEAR, 0.0f, h * 0.5f, 0.0f, (w + 0.25f) * s, (h + 0.15f) * s, (w + 0.25f) * s);
        }
    }

    private static void box(PoseStack matrices, SubmitNodeCollector queue, int light, BlockState block, float x, float y, float z, float sx, float sy, float sz) {
        matrices.pushPose();
        matrices.translate(x - sx / 2.0f, y - sy / 2.0f, z - sz / 2.0f);
        matrices.scale(sx, sy, sz);
        ClientCompat.submitBlock(queue, matrices, FrostClumps.vary(block), light, 0);
        matrices.popPose();
    }

    static {
        ICE = Blocks.BLUE_ICE.defaultBlockState();
        ICE_CLEAR = Blocks.ICE.defaultBlockState();
    }
}

