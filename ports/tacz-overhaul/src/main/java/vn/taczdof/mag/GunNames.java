package vn.taczdof.mag;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.resource.index.CommonGunIndex;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

public final class GunNames {
   private static final Map<String, String> FALLBACK = load();

   private static Map<String, String> load() {
      HashMap var0 = new HashMap();

      try (InputStream var1 = GunNames.class.getResourceAsStream("/assets/taczoverhaul/gun_names.tsv")) {
         if (var1 != null) {
            String var3;
            try (BufferedReader var2 = new BufferedReader(new InputStreamReader(var1, StandardCharsets.UTF_8))) {
               while ((var3 = var2.readLine()) != null) {
                  int var4 = var3.indexOf(9);
                  if (var4 > 0) {
                     var0.put(var3.substring(0, var4), var3.substring(var4 + 1));
                  }
               }
            }
         }
      } catch (IOException var9) {
      }

      return Map.copyOf(var0);
   }

   private static String resolve(Component var0, String var1) {
      for (String var5 : new String[]{"getString", "readNbt"}) {
         try {
            return String.valueOf(Component.class.getMethod(var5).invoke(var0));
         } catch (ReflectiveOperationException | LinkageError var7) {
         }
      }

      return var1;
   }

   static MutableComponent component(Identifier var0) {
      String var1 = null;

      try {
         CommonGunIndex var2 = (CommonGunIndex)TimelessAPI.getCommonGunIndex(var0).orElse(null);
         if (var2 != null && var2.getPojo() != null) {
            var1 = var2.getPojo().getName();
            if (Objects.equals(var1, var2.getPojo().getTooltip())) {
               var1 = null;
            }
         }

         if (var1 == null || var1.isBlank()) {
            var1 = TimelessAPI.getClientGunIndex(var0).map(var0x -> var0x.getName()).orElse(null);
         }

         if (var1 != null && !var1.isBlank()) {
            MutableComponent var3 = Component.translatable(var1);
            String var4 = resolve(var3, var1);
            if (!var4.equals(var1) || !var1.contains(".")) {
               return var3;
            }
         }
      } catch (RuntimeException | LinkageError var5) {
      }

      String var6 = FALLBACK.get(var0.toString());
      return Component.literal(var6 != null ? var6 : var0.getPath().replace('_', ' '));
   }

   private static void line(List<Component> var0, String var1, ChatFormatting var2) {
      var0.add(Component.literal(var1).withStyle(var2));
   }

   public static void tooltip(ItemStack var0, List<Component> var1) {
      MagData var2 = MagData.read(var0);
      if (var2 != null) {
         ChatFormatting var3 = ChatFormatting.GRAY;
         ChatFormatting var4 = ChatFormatting.AQUA;
         ChatFormatting var5 = ChatFormatting.WHITE;
         line(
            var1,
            "Rounds: " + var2.rounds() + " / " + var2.capacity(),
            var2.rounds() == 0 ? ChatFormatting.RED : (var2.rounds() == var2.capacity() ? ChatFormatting.GREEN : ChatFormatting.YELLOW)
         );
         line(var1, "Capacity: " + var2.capacity(), var3);
         line(
            var1,
            "Type: "
               + (
                  var2.isClip()
                     ? "Stripper Clip"
                     : (FeedProfiles.cylinder(var2.gun()) ? "Cylinder" : (var2.variant() == 0 ? "Standard" : "Extended " + var2.variant()))
               ),
            var3
         );
         line(var1, "Compatible gun:", var4);
         var1.add(component(var2.gun()).withStyle(var5));
         line(var1, "Load: matching ammo + click (auto)", ChatFormatting.GOLD);
         line(var1, "Stop: put ammo back in inventory", var3);
         line(var1, "Unload: right-click with empty cursor", ChatFormatting.DARK_GRAY);
      }
   }
}
