package com.wope.armorrebalance.core.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.client.renderer.texture.SimpleTexture.TextureImage;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;

final class Grain extends SimpleTexture {
   private static final int MARK = 254;
   private final List<String> blocks;

   Grain(Identifier at, List<String> blocks) {
      super(at);
      this.blocks = blocks;
   }

   // $VF: Could not verify finally blocks. A semaphore variable has been added to preserve control flow.
   // Please report this to the Vineflower issue tracker, at https://github.com/Vineflower/vineflower/issues with a copy of the class file (if you have the rights to distribute it!)
   protected TextureImage getTextureImage(ResourceManager rm) {
      TextureImage i = super.getTextureImage(rm);
      NativeImage[] from = new NativeImage[this.blocks.size()];
      boolean var23 = false /* VF: Semaphore variable */;

      label204: {
         try {
            var23 = true;
            NativeImage var28 = i.getImage();

            for (int var30 = 0; var30 < from.length; var30++) {
               try (InputStream in = rm.open(Identifier.parse("textures/block/" + this.blocks.get(var30) + ".png"))) {
                  from[var30] = NativeImage.read(in);
               }
            }

            for (int y = 0; y < var28.getHeight(); y++) {
               for (int x = 0; x < var28.getWidth(); x++) {
                  int c = var28.getPixelRGBA(x, y);
                  if (c >>> 24 == 254) {
                     int at = c & 0xFF;
                     int bright = c >> 8 & 0xFF;
                     int n = c >> 16 & 0xFF;
                     if (n < from.length) {
                        NativeImage b = from[n];
                        int w = b.getWidth();
                        int k = b.getPixelRGBA((at % 16 * 2 + 1) * w / 32, (at / 16 * 2 + 1) * w / 32);
                        var28.setPixelRGBA(x, y, 0xFF000000 | part(k >> 16, bright) << 16 | part(k >> 8, bright) << 8 | part(k, bright));
                     }
                  }
               }
            }

            var23 = false;
            break label204;
         } catch (IOException var26) {
            LogUtils.getLogger().warn("{} stays without its stone", this.location, var26);
            var23 = false;
         } finally {
            if (var23) {
               NativeImage[] var15 = from;
               int var16 = from.length;
               int var17 = 0;

               while (true) {
                  if (var17 >= var16) {
                     ;
                  } else {
                     NativeImage b = var15[var17];
                     if (b != null) {
                        b.close();
                     }

                     var17++;
                  }
               }
            }
         }

         for (NativeImage b : from) {
            if (b != null) {
               b.close();
            }
         }

         return i;
      }

      for (NativeImage bx : from) {
         if (bx != null) {
            bx.close();
         }
      }

      return i;
   }

   private static int part(int c, int bright) {
      return Math.min(255, (c & 0xFF) * bright / 128);
   }
}
