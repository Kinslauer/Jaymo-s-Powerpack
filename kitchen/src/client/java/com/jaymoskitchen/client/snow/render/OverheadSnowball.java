package com.jaymoskitchen.client.snow.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;
import com.jaymoskitchen.snow.Compat;
import com.jaymoskitchen.client.snow.render.SnowballStyle;
import com.jaymoskitchen.snow.item.SnowballChunkItem;

public final class OverheadSnowball {
    private static final BlockState SNOW = Blocks.SNOW_BLOCK.defaultBlockState();

    private OverheadSnowball() {
    }

    public static void render(PoseStack matrices, SubmitNodeCollector queue, int light, int outline, float size, float lift, boolean charging, float useTicks, boolean packed, @Nullable Vector3f carried) {
        float charge = charging ? Compat.clamp(useTicks / (float)SnowballChunkItem.fullChargeTicks(size), 0.0f, 1.0f) : 0.0f;
        float e = 1.0f - (1.0f - charge) * (1.0f - charge);
        matrices.pushPose();
        matrices.scale(-1.0f, -1.0f, 1.0f);
        float carryY = carried != null ? -carried.y / 16.0f : 0.4f + size / 2.0f;
        float carryZ = carried != null ? carried.z / 16.0f : -0.55f;
        float carryX = carried != null ? -carried.x / 16.0f : 0.0f;
        float y = Mth.lerp((float)e, (float)carryY, (float)(0.7f + size / 2.0f));
        float z = Mth.lerp((float)e, (float)carryZ, (float)0.3f);
        float x = carryX * (1.0f - e);
        if (lift < 1.0f) {
            float up = lift * lift * (3.0f - 2.0f * lift);
            float back = lift * lift * lift;
            float groundY = -1.4f + size / 2.0f;
            float groundZ = -(0.6f + size * 0.6f);
            y = Mth.lerp((float)up, (float)groundY, (float)y);
            z = Mth.lerp((float)back, (float)groundZ, (float)z);
        }
        matrices.translate(x, y, z);
        if (charge >= 1.0f) {
            float shake = 0.01f * Math.max(1.0f, size * 0.5f);
            matrices.translate(Mth.sin((double)(useTicks * 2.1f)) * shake, Mth.cos((double)(useTicks * 2.7f)) * shake, 0.0f);
        }
        SnowballStyle.renderCentered(matrices, queue, light, outline, size, packed);
        matrices.popPose();
    }
}

