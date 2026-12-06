package vn.taczdof.mag;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.builder.AmmoItemBuilder;
import com.tacz.guns.resource.index.CommonAmmoIndex;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.fabricmc.fabric.api.item.v1.FabricItem;
import net.minecraft.world.InteractionHand;
import vn.taczdof.ExtrasRev104;

public final class NativeMagazineItem extends Item implements FabricItem {
   /** Creative mode fills a magazine on the client (MagCreativeLoad, set by the client entrypoint). */
   public interface CreativeLoad {
      void start(Player player, Slot slot, ItemStack magazine, ItemStack ammo, SlotAccess carried);

      void stop();
   }

   public static CreativeLoad creativeLoad = new CreativeLoad() {
      @Override
      public void start(Player player, Slot slot, ItemStack magazine, ItemStack ammo, SlotAccess carried) {
      }

      @Override
      public void stop() {
      }
   };


   public NativeMagazineItem(Item.Properties properties) {
      super(properties);
   }

   public Component getName(ItemStack var1) {
      MagData var2 = MagData.read(var1);
      return Component.literal(var2 == null ? "Unconfigured Magazine" : var2.name());
   }

   private static void line(List<Component> var0, String var1, ChatFormatting var2) {
      var0.add(Component.literal(var1).withStyle(var2));
   }

   public void appendHoverText(ItemStack stack, Item.TooltipContext context, net.minecraft.world.item.component.TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
      java.util.ArrayList<Component> lines = new java.util.ArrayList<>();
      GunNames.tooltip(stack, lines);
      lines.forEach(tooltip);
   }

   @Override
   public boolean allowComponentsUpdateAnimation(Player player, InteractionHand hand, ItemStack var1, ItemStack var2) {

      MagData var4 = MagData.read(var1);
      MagData var5 = MagData.read(var2);
      return var4 == null
         || var5 == null
         || !var4.gun().equals(var5.gun())
         || !var4.ammo().equals(var5.ammo())
         || var4.variant() != var5.variant()
         || var4.capacity() != var5.capacity()
         || !Objects.equals(var4.display(), var5.display());
   }

   public boolean isBarVisible(ItemStack var1) {
      MagData var2 = MagData.read(var1);
      return var2 != null && var1.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.EMPTY).copyTag().getIntOr("OverhaulCreativeTabIcon", 0) == 0 && true;
   }

   public int getBarWidth(ItemStack var1) {
      MagData var2 = MagData.read(var1);
      return var2 == null ? 0 : (int)Math.round(13.0 * var2.rounds() / var2.capacity());
   }

   public int getBarColor(ItemStack var1) {
      MagData var2 = MagData.read(var1);
      if (var2 == null) {
         return 8947848;
      }

      double var3 = (double)var2.rounds() / var2.capacity();
      return (int)(220.0 - 130.0 * var3) << 16 | (int)(65.0 + 125.0 * var3) << 8 | 65;
   }

   private static boolean matches(MagData var0, ItemStack var1) {
      IAmmo var2 = IAmmo.getIAmmoOrNull(var1);
      return var2 != null && var0.ammo().equals(var2.getAmmoId(var1)) && !var1.isEmpty();
   }

   private static boolean mutate(Player var0) {
      return !var0.level().isClientSide() || var0.getAbilities().instabuild;
   }

   public boolean overrideOtherStackedOnMe(ItemStack var1, ItemStack var2, Slot var3, ClickAction var4, Player var5, SlotAccess var6) {
      if (!ExtrasRev104.magazine()) {
         return false;
      }

      if (!var3.mayPickup(var5)) {
         return false;
      }

      MagAutoLoad.stop(var5);
      if (var5.level().isClientSide() && var5.getAbilities().instabuild) {
         creativeLoad.stop();
      }

      MagData var7 = MagData.read(var1);
      if (var7 == null || false) {
         return false;
      }

      if (var2.isEmpty()) {
         if (var4 == ClickAction.SECONDARY && var7.rounds() != 0) {
            if (mutate(var5)) {
               unload(var1, var7, var5);
            }

            var3.setChanged();
            return true;
         } else {
            return false;
         }
      } else {
         if (!matches(var7, var2)) {
            return false;
         }

         if (var7.rounds() < var7.capacity()) {
            if (!var5.level().isClientSide()) {
               MagAutoLoad.start(var5, var3, var1, var2, var6);
            } else if (var5.getAbilities().instabuild) {
               creativeLoad.start(var5, var3, var1, var2, var6);
            }
         }

         return true;
      }
   }

   public boolean overrideStackedOnOther(ItemStack var1, Slot var2, ClickAction var3, Player var4) {
      if (!ExtrasRev104.magazine()) {
         return false;
      }

      if (var3 == ClickAction.SECONDARY && var2.mayPickup(var4)) {
         MagData var5 = MagData.read(var1);
         if (var5 != null && true && matches(var5, var2.getItem())) {
            if (var5.rounds() < var5.capacity() && mutate(var4) && var5.valid()) {
               ItemStack var6 = CreativeAmmoRev10.takeOne(var2, 1, 1, var4);
               if (!var6.isEmpty()) {
                  MagData.rounds(var1, var5.rounds() + Math.min(1, var6.getCount()));
                  var2.setChanged();
               }
            }

            return true;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private static void unload(ItemStack var0, MagData var1, Player var2) {
      CommonAmmoIndex var3 = (CommonAmmoIndex)TimelessAPI.getCommonAmmoIndex(var1.ammo()).orElse(null);
      if (var3 != null) {
         int var4 = var1.rounds();
         int var5 = Math.max(1, Math.min(64, var3.getStackSize()));

         while (var4 > 0) {
            int var6 = Math.min(var5, var4);
            ItemStack var7 = AmmoItemBuilder.create().setId(var1.ammo()).setCount(var6).build();
            if (var7 == null || var7.isEmpty()) {
               break;
            }

            var2.getInventory().add(var7);
            int var8 = var7.getCount();
            int var9 = var6 - var8;
            if (var8 > 0 && !var2.level().isClientSide() && NativeMagazines.drop(var2, var7)) {
               var9 += var8;
            }

            if (var9 <= 0) {
               break;
            }

            var4 -= var9;
            MagData.rounds(var0, var4);
         }

         var2.getInventory().setChanged();
      }
   }
}
