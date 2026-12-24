package com.jaymoskitchen.client.snow.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import com.jaymoskitchen.snow.Compat;
import com.jaymoskitchen.client.snow.ClientCompat;
import com.jaymoskitchen.snow.entity.SnowmanModel;

public final class SnowmanDecorRender {
    private SnowmanDecorRender() {
    }

    public static void renderStickTo(PoseStack m, SubmitNodeCollector q, int light, SnowmanModel.Decor d, float ballSize, Vector3f reach) {
        Item item = (Item)BuiltInRegistries.ITEM.getValue(Identifier.parse((String)d.item()));
        BlockState s = item == Items.BONE ? Blocks.BONE_BLOCK.defaultBlockState() : (item == Items.BLAZE_ROD ? Blocks.GLOWSTONE.defaultBlockState() : (item == Items.BREEZE_ROD ? Compat.concrete(DyeColor.LIGHT_BLUE).defaultBlockState() : Blocks.DARK_OAK_LOG.defaultBlockState()));
        float k = SnowmanModel.decorScale(ballSize);
        float len = Math.max(0.3f * k, reach.length());
        if (reach.lengthSquared() < 1.0E-6f) {
            reach = new Vector3f(0.0f, 0.0f, 1.0f);
        }
        Vector3f dir = new Vector3f((Vector3fc)reach).normalize();
        m.pushPose();
        m.translate(d.x(), d.y(), d.z());
        m.rotate((Quaternionfc)new Quaternionf().rotationTo(0.0f, 0.0f, 1.0f, dir.x, dir.y, dir.z));
        float t = 0.05f * k;
        SnowmanDecorRender.box(m, q, s, light, -t, -t, -0.1f * k, t, t, len);
        m.translate(0.0f, 0.0f, len - 0.35f * k);
        m.rotate((Quaternionfc)Axis.XP.rotationDegrees(-40.0f));
        SnowmanDecorRender.box(m, q, s, light, -t * 0.8f, -t * 0.8f, 0.0f, t * 0.8f, t * 0.8f, 0.35f * k);
        m.popPose();
    }

    public static void render(PoseStack m, SubmitNodeCollector q, int light, SnowmanModel.Decor d, float ballSize) {
        SnowmanModel.Kind kind = SnowmanModel.kindOf(d.item());
        if (kind == null) {
            return;
        }
        Item item = (Item)BuiltInRegistries.ITEM.getValue(Identifier.parse((String)d.item()));
        float k = SnowmanModel.decorScale(ballSize);
        Vector3f n = new Vector3f(d.nx(), d.ny(), d.nz());
        if (n.lengthSquared() < 0.5f) {
            n.set(0.0f, 0.0f, 1.0f);
        }
        n.normalize();
        m.pushPose();
        switch (kind) {
            case COAL: {
                float e = 0.2f * k;
                m.translate(d.x() + n.x * e * 0.25f, d.y() + n.y * e * 0.25f, d.z() + n.z * e * 0.25f);
                SnowmanDecorRender.box(m, q, Blocks.COAL_BLOCK.defaultBlockState(), light, -e / 2.0f, -e / 2.0f, -e / 2.0f, e / 2.0f, e / 2.0f, e / 2.0f);
                break;
            }
            case CARROT: {
                BlockState s = item == Items.GOLDEN_CARROT ? Blocks.GOLD_BLOCK.defaultBlockState() : Compat.concrete(DyeColor.ORANGE).defaultBlockState();
                m.translate(d.x(), d.y(), d.z());
                m.rotate((Quaternionfc)new Quaternionf().rotationTo(0.0f, 0.0f, 1.0f, n.x, n.y, n.z));
                SnowmanDecorRender.box(m, q, s, light, -0.08f * k, -0.08f * k, -0.05f * k, 0.08f * k, 0.08f * k, 0.3f * k);
                SnowmanDecorRender.box(m, q, s, light, -0.045f * k, -0.045f * k, 0.3f * k, 0.045f * k, 0.045f * k, 0.6f * k);
                break;
            }
            case STICK: {
                BlockState s = item == Items.BONE ? Blocks.BONE_BLOCK.defaultBlockState() : (item == Items.BLAZE_ROD ? Blocks.GLOWSTONE.defaultBlockState() : (item == Items.BREEZE_ROD ? Compat.concrete(DyeColor.LIGHT_BLUE).defaultBlockState() : Blocks.DARK_OAK_LOG.defaultBlockState()));
                Vector3f dir = Math.abs(n.y) < 0.5f ? new Vector3f((Vector3fc)n).add(0.0f, 0.6f, 0.0f).normalize() : new Vector3f((Vector3fc)n);
                m.translate(d.x(), d.y(), d.z());
                m.rotate((Quaternionfc)new Quaternionf().rotationTo(0.0f, 0.0f, 1.0f, dir.x, dir.y, dir.z));
                float t = 0.05f * k;
                SnowmanDecorRender.box(m, q, s, light, -t, -t, -0.1f * k, t, t, 1.1f * k);
                m.translate(0.0f, 0.0f, 0.75f * k);
                m.rotate((Quaternionfc)Axis.XP.rotationDegrees(-40.0f));
                SnowmanDecorRender.box(m, q, s, light, -t * 0.8f, -t * 0.8f, 0.0f, t * 0.8f, t * 0.8f, 0.35f * k);
                break;
            }
            case SCARF: {
                BlockState s = SnowmanDecorRender.scarfBlock(d.item());
                float half = ballSize / 2.0f + 0.05f * k;
                float th = 0.09f * k;
                SnowmanDecorRender.box(m, q, s, light, -half, d.y() - th, -half, half, d.y() + th, half);
                Vector3f side = Math.abs(n.y) > 0.5f ? new Vector3f(0.0f, 0.0f, 1.0f) : n;
                m.translate(side.x * half, d.y(), side.z * half);
                m.rotate((Quaternionfc)new Quaternionf().rotationTo(0.0f, 0.0f, 1.0f, side.x, 0.0f, side.z));
                SnowmanDecorRender.box(m, q, s, light, 0.03f * k, -0.6f * k, 0.0f, 0.27f * k, th, 0.07f * k);
                break;
            }
            case BLOCK: {
                if (!(item instanceof BlockItem)) break;
                BlockItem bi = (BlockItem)item;
                float e = 0.32f * k;
                m.translate(d.x() + n.x * e * 0.2f, d.y() + n.y * e * 0.2f, d.z() + n.z * e * 0.2f);
                SnowmanDecorRender.box(m, q, bi.getBlock().defaultBlockState(), light, -e / 2.0f, -e / 2.0f, -e / 2.0f, e / 2.0f, e / 2.0f, e / 2.0f);
            }
        }
        m.popPose();
    }

    private static BlockState scarfBlock(String carpetId) {
        Block block;
        Identifier wool = Identifier.parse((String)carpetId.replace("_carpet", "_wool"));
        if (BuiltInRegistries.BLOCK.containsKey(wool)) {
            return ((Block)BuiltInRegistries.BLOCK.getValue(wool)).defaultBlockState();
        }
        Item item = (Item)BuiltInRegistries.ITEM.getValue(Identifier.parse((String)carpetId));
        if (item instanceof BlockItem) {
            BlockItem bi = (BlockItem)item;
            block = bi.getBlock();
        } else {
            block = Compat.wool(DyeColor.RED);
        }
        Block b = block;
        return b.defaultBlockState();
    }

    static void box(PoseStack m, SubmitNodeCollector q, BlockState state, int light, float x0, float y0, float z0, float x1, float y1, float z1) {
        m.pushPose();
        m.translate(x0, y0, z0);
        m.scale(x1 - x0, y1 - y0, z1 - z0);
        ClientCompat.submitBlock(q, m, state, light, 0);
        m.popPose();
    }
}

