package com.jaymoskitchen.snow.entity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;

public final class SnowmanModel {
    public final List<Part> parts = new ArrayList<Part>();
    public final List<Decor> decor = new ArrayList<Decor>();
    public Head head;

    public static Kind kindOf(ItemStack stack) {
        Item item = stack.getItem();
        if (item == Items.COAL || item == Items.CHARCOAL) {
            return Kind.COAL;
        }
        if (item == Items.CARROT || item == Items.GOLDEN_CARROT) {
            return Kind.CARROT;
        }
        if (item == Items.STICK || item == Items.BLAZE_ROD || item == Items.BREEZE_ROD || item == Items.BONE) {
            return Kind.STICK;
        }
        String id = BuiltInRegistries.ITEM.getKey(item).getPath();
        if (id.endsWith("_carpet")) {
            return Kind.SCARF;
        }
        if (item instanceof BlockItem) {
            Block b;
            BlockItem bi = (BlockItem)item;
            if (!SnowmanModel.isHead(item) && (b = bi.getBlock()).defaultBlockState().getRenderShape() == RenderShape.MODEL) {
                return Kind.BLOCK;
            }
        }
        return null;
    }

    public static Kind kindOf(String itemId) {
        Item item = (Item)BuiltInRegistries.ITEM.getValue(Identifier.parse((String)itemId));
        return SnowmanModel.kindOf(new ItemStack((ItemLike)item));
    }

    public static boolean isHead(Item item) {
        return item == Items.CARVED_PUMPKIN || item == Items.JACK_O_LANTERN;
    }

    public String encode() {
        StringBuilder sb = new StringBuilder();
        for (Part p : this.parts) {
            sb.append(String.format(Locale.ROOT, "P,%.3f,%.3f,%.3f,%.3f,%d,%d;", Float.valueOf(p.x), Float.valueOf(p.y), Float.valueOf(p.z), Float.valueOf(p.size), p.seed, p.packed ? 1 : 0));
        }
        for (Decor d : this.decor) {
            sb.append(String.format(Locale.ROOT, "D,%s,%d,%.3f,%.3f,%.3f,%.0f,%.0f,%.0f;", d.item, d.part, Float.valueOf(d.x), Float.valueOf(d.y), Float.valueOf(d.z), Float.valueOf(d.nx), Float.valueOf(d.ny), Float.valueOf(d.nz)));
        }
        if (this.head != null) {
            sb.append(String.format(Locale.ROOT, "H,%s,%.3f,%.3f,%.3f,%.3f;", this.head.block, Float.valueOf(this.head.x), Float.valueOf(this.head.y), Float.valueOf(this.head.z), Float.valueOf(this.head.size)));
        }
        return sb.toString();
    }

    public static SnowmanModel decode(String s) {
        SnowmanModel m = new SnowmanModel();
        if (s == null || s.isEmpty()) {
            return m;
        }
        for (String entry : s.split(";")) {
            String[] f = entry.split(",");
            try {
                switch (f[0]) {
                    case "P": {
                        m.parts.add(new Part(SnowmanModel.fl(f[1]), SnowmanModel.fl(f[2]), SnowmanModel.fl(f[3]), SnowmanModel.fl(f[4]), Integer.parseInt(f[5]), f.length > 6 && f[6].equals("1")));
                        break;
                    }
                    case "D": {
                        m.decor.add(new Decor(f[1], Integer.parseInt(f[2]), SnowmanModel.fl(f[3]), SnowmanModel.fl(f[4]), SnowmanModel.fl(f[5]), SnowmanModel.fl(f[6]), SnowmanModel.fl(f[7]), SnowmanModel.fl(f[8])));
                        break;
                    }
                    case "H": {
                        m.head = new Head(f[1], SnowmanModel.fl(f[2]), SnowmanModel.fl(f[3]), SnowmanModel.fl(f[4]), SnowmanModel.fl(f[5]));
                        break;
                    }
                }
            }
            catch (RuntimeException runtimeException) {
                // empty catch block
            }
        }
        return m;
    }

    private static float fl(String s) {
        return Float.parseFloat(s);
    }

    public float height() {
        float h = 0.0f;
        for (Part p : this.parts) {
            h = Math.max(h, p.y + p.size);
        }
        if (this.head != null) {
            h = Math.max(h, this.head.y + this.head.size);
        }
        return Math.max(0.5f, h);
    }

    public float width() {
        float w = 0.0f;
        for (Part p : this.parts) {
            w = Math.max(w, Math.max(Math.abs(p.x), Math.abs(p.z)) * 2.0f + p.size);
        }
        return Math.max(0.5f, w);
    }

    public float baseSize() {
        float s = 0.0f;
        for (Part p : this.parts) {
            if (!(p.y < 0.01f)) continue;
            s = Math.max(s, p.size);
        }
        return s > 0.0f ? s : (this.parts.isEmpty() ? 1.0f : this.parts.getFirst().size);
    }

    public static float decorScale(float size) {
        return Math.max(0.35f, Math.min(4.0f, size * 0.5f));
    }

    public static enum Kind {
        COAL,
        CARROT,
        STICK,
        SCARF,
        BLOCK;

    }

    public record Part(float x, float y, float z, float size, int seed, boolean packed) {
    }

    public record Decor(String item, int part, float x, float y, float z, float nx, float ny, float nz) {
    }

    public record Head(String block, float x, float y, float z, float size) {
    }
}

