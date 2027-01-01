package com.wope.armorrebalance.core.client;

import com.wope.armorrebalance.core.VanillaAccess;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart;
import org.slf4j.LoggerFactory;

final class Limbs {
   private static final float EDGE = 2.0F;
   private static final List<MethodHandle[]> KNOWN = new ArrayList<>();
   private static final List<MethodHandle[]> OTHERS = new ArrayList<>();
   private static final Field INSIDE = VanillaAccess.findField(ModelPart.class, "children");

   private Limbs() {
   }

   static Cut.Bend of(ModelPart limb, ModelPart skin) {
      for (MethodHandle[] h : KNOWN) {
         try {
            float a = (float)h[0].invoke((ModelPart)limb);
            if (a != 0.0F) {
               return new Cut.Bend(a, (float)h[1].invoke((ModelPart)limb), a > 0.0F ? -2.0F : 2.0F);
            }
         } catch (Throwable var5) {
            return null;
         }
      }

      return half(skin);
   }

   static boolean foreign(ModelPart limb) {
      for (MethodHandle[] h : OTHERS) {
         try {
            if (Math.abs((float)h[0].invoke((ModelPart)limb)) > 0.02F) {
               return true;
            }
         } catch (Throwable var4) {
            return false;
         }
      }

      return false;
   }

   private static Cut.Bend half(ModelPart skin) {
      try {
         return half(skin, 3);
      } catch (RuntimeException | IllegalAccessException var2) {
         return null;
      }
   }

   private static Cut.Bend half(ModelPart in, int deep) throws IllegalAccessException {
      for (Object o : ((Map)INSIDE.get(in)).values()) {
         ModelPart p = (ModelPart)o;
         if (p.visible) {
            if (p.xRot != 0.0F && p.y > 2.0F && p.y < 10.0F && Math.abs(p.x) < 1.0F) {
               return new Cut.Bend(p.xRot, p.y, p.z);
            }

            Cut.Bend b = deep > 1 ? half(p, deep - 1) : null;
            if (b != null) {
               return b;
            }
         }
      }

      return null;
   }

   static {
      for (Class<?> c : ModelPart.class.getInterfaces()) {
         if (c.getSimpleName().equals("Limb")) {
            Method bend = null;
            Method joint = null;

            for (Method m : c.getMethods()) {
               if (m.getParameterCount() == 0 && m.getReturnType() == float.class) {
                  if (m.getName().endsWith("$bend")) {
                     bend = m;
                  }

                  if (m.getName().endsWith("$joint")) {
                     joint = m;
                  }
               }
            }

            if (bend != null && joint != null) {
               try {
                  MethodHandle[] h = new MethodHandle[]{MethodHandles.publicLookup().unreflect(bend), MethodHandles.publicLookup().unreflect(joint)};
                  KNOWN.add(h);
                  if (c != Bend.Limb.class) {
                     OTHERS.add(h);
                  }
               } catch (IllegalAccessException var10) {
                  LoggerFactory.getLogger("armorrebalance").warn("No bends from {}", c.getName());
               }
            }
         }
      }
   }
}
