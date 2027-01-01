package com.wope.armorrebalance.core.skill.client;

import com.mojang.blaze3d.platform.InputConstants.Key;
import com.mojang.blaze3d.platform.InputConstants.Type;
import java.util.Locale;
import net.minecraft.client.KeyMapping;

public final class KeyName {
   private KeyName() {
   }

   public static String of(KeyMapping k) {
      if (k != null && !k.isUnbound()) {
         String s = of(k.getKey());

         return switch (k.getKeyModifier()) {
            case CONTROL -> "Ctrl+" + s;
            case SHIFT -> "Shift+" + s;
            case ALT -> "Alt+" + s;
            default -> s;
         };
      } else {
         return "?";
      }
   }

   private static String of(Key k) {
      int v = k.getValue();
      if (k.getType() == Type.MOUSE) {
         return v == 0 ? "LMB" : (v == 1 ? "RMB" : (v == 2 ? "MMB" : "Mouse " + (v + 1)));
      } else if (k.getType() == Type.SCANCODE) {
         return "Key " + v;
      } else {
         switch (v) {
            case 340:
            case 344:
               return "Shift";
            case 341:
            case 345:
               return "Ctrl";
            case 342:
            case 346:
               return "Alt";
            case 343:
            default:
               if (v > 32 && v <= 96) {
                  String here = k.getDisplayName().getString();
                  return here.length() == 1 && here.charAt(0) < 592 ? here.toUpperCase(Locale.ROOT) : String.valueOf((char)v);
               } else {
                  StringBuilder out = new StringBuilder();

                  for (String w : k.getName().replace("key.keyboard.", "").replace("keypad", "num").split("\\.")) {
                     if (!w.isEmpty()) {
                        out.append(out.isEmpty() ? "" : " ").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
                     }
                  }

                  return out.toString();
               }
         }
      }
   }
}
