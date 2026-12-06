package vn.taczdof.limb;

import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.IAttachment;
import com.tacz.guns.api.item.IGun;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3x2f;
import vn.taczdof.mag.MagData;

/**
 * In an inventory screen, hovering a gun, ammo, attachment or magazine tints every other icon it fits with. Icons are
 * remembered from the previous frame so the one under the mouse is known before this frame's icons are drawn.
 */
public final class CompatibilityHighlight182 {
   private static final int TINT = -1713396449;
   private static Object screen;
   private static ItemStack selected;
   private static boolean active;
   private static int mouseX;
   private static int mouseY;
   private static ArrayList<Icon> previous = new ArrayList<>();
   private static ArrayList<Icon> current = new ArrayList<>();
   private static final Map<ItemStack, Boolean> results = new IdentityHashMap<>();

   private CompatibilityHighlight182() {
   }

   private static boolean relevant(ItemStack stack) {
      return !stack.isEmpty()
         && (IGun.getIGunOrNull(stack) != null || stack.getItem() instanceof IAmmo || stack.getItem() instanceof IAttachment || MagData.read(stack) != null);
   }

   private static boolean gunFits(IGun gun, ItemStack gunStack, ItemStack other) {
      if (other.getItem() instanceof IAmmo ammo) {
         return ammo.isAmmoOfGun(gunStack, other);
      }
      if (other.getItem() instanceof IAttachment) {
         return gun.allowAttachment(gunStack, other);
      }
      MagData mag = MagData.read(other);
      return mag != null && mag.valid() && Objects.equals(gun.getGunId(gunStack), mag.gun());
   }

   private static boolean compatible(ItemStack a, ItemStack b) {
      if (a == b) {
         return false;
      }
      IGun gun = IGun.getIGunOrNull(a);
      if (gun != null) {
         return gunFits(gun, a, b);
      }
      gun = IGun.getIGunOrNull(b);
      if (gun != null) {
         return gunFits(gun, b, a);
      }
      MagData mag = MagData.read(a);
      ItemStack ammoStack = b;
      if (mag == null) {
         mag = MagData.read(b);
         ammoStack = a;
      }
      return mag != null && mag.valid() && ammoStack.getItem() instanceof IAmmo ammo && Objects.equals(mag.ammo(), ammo.getAmmoId(ammoStack));
   }

   public static void begin(Object owner, int x, int y) {
      active = true;
      mouseX = x;
      mouseY = y;
      selected = null;
      results.clear();
      if (screen != owner) {
         previous.clear();
         current.clear();
         screen = owner;
      }
      for (int i = previous.size() - 1; i >= 0; i--) {
         Icon icon = previous.get(i);
         if (icon.contains(x, y)) {
            selected = icon.stack;
            break;
         }
      }
      current.clear();
   }

   public static void end() {
      active = false;
      ArrayList<Icon> swap = previous;
      previous = current;
      current = swap;
      current.clear();
      selected = null;
      results.clear();
   }

   public static void icon(GuiGraphicsExtractor graphics, ItemStack stack, int x, int y) {
      if (!active || stack == null) {
         return;
      }
      try {
         if (!relevant(stack)) {
            return;
         }
         Matrix3x2f pose = graphics.pose();
         float sx = pose.m00();
         float sy = pose.m11();
         if (sx <= 0.0F || sy <= 0.0F) {
            return;
         }
         float left = x * sx + pose.m20();
         float top = y * sy + pose.m21();
         Icon icon = new Icon(stack, left, top, left + 16.0F * sx, top + 16.0F * sy);
         if (current.size() < 4096) {
            current.add(icon);
         }
         if (selected == null || icon.contains(mouseX, mouseY)) {
            return;
         }
         Boolean fits = results.computeIfAbsent(stack, s -> compatible(selected, s));
         if (fits) {
            graphics.fill(x, y, x + 16, y + 16, TINT);
         }
      } catch (RuntimeException | LinkageError ignored) {
      }
   }

   private record Icon(ItemStack stack, float x, float y, float r, float b) {
      boolean contains(int px, int py) {
         return px >= this.x && px < this.r && py >= this.y && py < this.b;
      }
   }
}
