package com.wope.armorrebalance.core.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;

/** A picture that is partly the game's own blocks: where it is almost, not quite, solid, its colours say which block and where on it. */
final class Grain extends SimpleTexture {
   private static final int MARK = 254;
   private final Identifier at;
   private final List<String> blocks;

   Grain(Identifier at, List<String> blocks) {
      super(at);
      this.at = at;
      this.blocks = blocks;
   }

   @Override
   public TextureContents loadContents(ResourceManager rm) throws IOException {
      TextureContents c = super.loadContents(rm);
      NativeImage[] from = new NativeImage[this.blocks.size()];
      try {
         for (int i = 0; i < from.length; i++) {
            try (InputStream in = rm.open(Identifier.withDefaultNamespace("textures/block/" + this.blocks.get(i) + ".png"))) {
               from[i] = NativeImage.read(in);
            }
         }

         fills(c.image(), from);
      } catch (IOException e) {
         LogUtils.getLogger().warn("{} stays without its stone", this.at, e);
      } finally {
         for (NativeImage b : from) {
            if (b != null) {
               b.close();
            }
         }
      }

      return c;
   }

   private static void fills(NativeImage i, NativeImage[] from) {
      for (int y = 0; y < i.getHeight(); y++) {
         for (int x = 0; x < i.getWidth(); x++) {
            int c = i.getPixel(x, y);
            int n = c & 0xFF;
            if (c >>> 24 == MARK && n < from.length) {
               int at = c >> 16 & 0xFF;
               int bright = c >> 8 & 0xFF;
               NativeImage b = from[n];
               int w = b.getWidth();
               int k = b.getPixel((at % 16 * 2 + 1) * w / 32, (at / 16 * 2 + 1) * w / 32);
               i.setPixel(x, y, 0xFF000000 | part(k >> 16, bright) << 16 | part(k >> 8, bright) << 8 | part(k, bright));
            }
         }
      }
   }

   private static int part(int c, int bright) {
      return Math.min(255, (c & 0xFF) * bright / 128);
   }
}
