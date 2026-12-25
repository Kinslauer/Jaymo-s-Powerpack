package com.jaymoskitchen.client.snow.render;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import com.jaymoskitchen.snow.Snow;
import com.jaymoskitchen.client.snow.ClientCompat;
import com.jaymoskitchen.snow.util.AngelShape;

public final class SnowAngelTextures {
    private static final int MAX = 1024;
    private static final Identifier SNOW = Identifier.withDefaultNamespace((String)"textures/block/snow.png");
    private static final LinkedHashMap<Long, Entry> CACHE = new LinkedHashMap(64, 0.75f, true);
    private static int[] snow;
    private static int counter;

    private SnowAngelTextures() {
    }

    public static Identifier get(BlockPos pos, int version, List<AngelShape.Angel> angels) {
        long key = pos.asLong();
        Entry e = CACHE.get(key);
        if (e == null) {
            e = new Entry(new ClientCompat.PaintedTexture(Snow.id("dynamic/snow_angel_" + counter++), "snow angel", 16, 16));
            CACHE.put(key, e);
            SnowAngelTextures.trim();
        }
        if (e.version != version) {
            SnowAngelTextures.paint(e.texture.pixels(), AngelShape.block(angels, pos.getX(), pos.getZ()));
            e.texture.upload();
            e.version = version;
        }
        return e.texture.id;
    }

    public static void clear() {
        for (Entry e : CACHE.values()) {
            e.texture.release();
        }
        CACHE.clear();
        snow = null;
    }

    private static void trim() {
        Iterator<Map.Entry<Long, Entry>> it = CACHE.entrySet().iterator();
        while (CACHE.size() > 1024 && it.hasNext()) {
            Entry old = it.next().getValue();
            old.texture.release();
            it.remove();
        }
    }

    private static void paint(NativeImage img, byte[] kinds) {
        if (img == null) {
            return;
        }
        int[] base = SnowAngelTextures.snowPixels();
        for (int y = 0; y < 16; ++y) {
            for (int x = 0; x < 16; ++x) {
                int c = base[y * 16 + x];
                c = switch (kinds[y * 16 + x]) {
                    case 1 -> SnowAngelTextures.mix(c, -3152662, 0.5f);
                    case 2 -> SnowAngelTextures.mix(c, -4006684, 0.6f);
                    case 3 -> SnowAngelTextures.mix(c, -5847342, 0.72f);
                    case 4 -> SnowAngelTextures.mix(c, -1378054, 0.6f);
                    case 5 -> SnowAngelTextures.mix(c, -4664099, 0.62f);
                    case 6 -> SnowAngelTextures.mix(c, -1, 0.45f);
                    default -> c;
                };
                img.setPixel(x, y, c | 0xFF000000);
            }
        }
    }

    private static int mix(int a, int b, float t) {
        int r = (int)((float)(a >> 16 & 0xFF) * (1.0f - t) + (float)(b >> 16 & 0xFF) * t);
        int g = (int)((float)(a >> 8 & 0xFF) * (1.0f - t) + (float)(b >> 8 & 0xFF) * t);
        int bl = (int)((float)(a & 0xFF) * (1.0f - t) + (float)(b & 0xFF) * t);
        return 0xFF000000 | r << 16 | g << 8 | bl;
    }

    private static int[] snowPixels() {
        int[] px;
        block17: {
            if (snow != null) {
                return snow;
            }
            px = new int[256];
            Arrays.fill(px, -984069);
            try {
                Optional res = Minecraft.getInstance().getResourceManager().getResource(SNOW);
                if (!res.isPresent()) break block17;
                try (InputStream in = ((Resource)res.get()).open();
                     NativeImage img = NativeImage.read((InputStream)in);){
                    for (int y = 0; y < 16; ++y) {
                        for (int x = 0; x < 16; ++x) {
                            px[y * 16 + x] = img.getPixel(x % img.getWidth(), y % img.getHeight());
                        }
                    }
                }
            }
            catch (Exception e) {
                Snow.LOGGER.warn("Couldn't read the snow texture for snow angels", (Throwable)e);
            }
        }
        snow = px;
        return px;
    }

    private static final class Entry {
        final ClientCompat.PaintedTexture texture;
        int version = -1;

        Entry(ClientCompat.PaintedTexture texture) {
            this.texture = texture;
        }
    }
}

