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

   /**
    * A magazine in a slot, clicked with something carried (Jaymo's pack, Andy 2026-12-18: "load and unload magazines like
    * bundles"). Right-click with matching rounds: as many as fit go in at once. Right-click with nothing carried: a stack
    * of its rounds comes out onto the cursor, as an item comes out of a bundle. Left-click with matching rounds still
    * loads them one by one (MagAutoLoad).
    */
   public boolean overrideOtherStackedOnMe(ItemStack self, ItemStack other, Slot slot, ClickAction action, Player player, SlotAccess carried) {
      if (!ExtrasRev104.magazine() || !slot.mayPickup(player)) {
         return false;
      }

      MagAutoLoad.stop(player);
      if (player.level().isClientSide() && player.getAbilities().instabuild) {
         creativeLoad.stop();
      }

      MagData data = MagData.read(self);
      if (data == null) {
         return false;
      }

      if (other.isEmpty()) {
         if (action != ClickAction.SECONDARY || data.rounds() == 0) {
            return false;
         }
         if (mutate(player)) {
            carried.set(takeOut(self, data));
         }
         slot.setChanged();
         return true;
      }

      if (!matches(data, other)) {
         return false;
      }

      if (action == ClickAction.SECONDARY) {
         if (data.rounds() < data.capacity() && data.valid() && mutate(player)) {
            int n = Math.min(data.capacity() - data.rounds(), other.getCount());
            MagData.rounds(self, data.rounds() + n);
            CreativeAmmoRev10.shrink(other, n, player);
            carried.set(other.isEmpty() ? ItemStack.EMPTY : other);
         }
         slot.setChanged();
         return true;
      }

      if (data.rounds() < data.capacity()) {
         if (!player.level().isClientSide()) {
            MagAutoLoad.start(player, slot, self, other, carried);
         } else if (player.getAbilities().instabuild) {
            creativeLoad.start(player, slot, self, other, carried);
         }
      }

      return true;
   }

   /**
    * A carried magazine right-clicked onto a slot, as a carried bundle is: onto matching rounds, as many as fit go in; onto
    * an empty slot, a stack of its rounds comes out into it.
    */
   public boolean overrideStackedOnOther(ItemStack self, Slot slot, ClickAction action, Player player) {
      if (!ExtrasRev104.magazine() || action != ClickAction.SECONDARY) {
         return false;
      }

      MagData data = MagData.read(self);
      if (data == null) {
         return false;
      }

      ItemStack there = slot.getItem();
      if (there.isEmpty()) {
         ItemStack out = data.rounds() == 0 ? ItemStack.EMPTY : roundsOut(data);
         if (out.isEmpty() || !slot.mayPlace(out)) {
            return false;
         }
         if (mutate(player)) {
            MagData.rounds(self, data.rounds() - out.getCount());
            slot.set(out);
         }
         slot.setChanged();
         return true;
      }

      if (!slot.mayPickup(player) || !matches(data, there)) {
         return false;
      }

      if (data.rounds() < data.capacity() && data.valid() && mutate(player)) {
         int want = data.capacity() - data.rounds();
         ItemStack took = player.isCreative() ? CreativeAmmoRev10.takeOne(slot, want, want, player) : slot.safeTake(there.getCount(), want, player);
         if (!took.isEmpty()) {
            MagData.rounds(self, data.rounds() + (player.isCreative() ? want : took.getCount()));
         }
      }
      slot.setChanged();
      return true;
   }

   /** Takes up to a stack of {@code data}'s rounds out of {@code magazine}, as loose rounds (empty if it can't). */
   private static ItemStack takeOut(ItemStack magazine, MagData data) {
      ItemStack out = roundsOut(data);
      if (!out.isEmpty()) {
         MagData.rounds(magazine, data.rounds() - out.getCount());
      }
      return out;
   }

   /** Up to a stack of {@code data}'s rounds as loose rounds, without taking them out yet (empty if it can't). */
   private static ItemStack roundsOut(MagData data) {
      CommonAmmoIndex index = (CommonAmmoIndex)TimelessAPI.getCommonAmmoIndex(data.ammo()).orElse(null);
      if (index == null) {
         return ItemStack.EMPTY;
      }
      int n = Math.min(data.rounds(), Math.max(1, Math.min(64, index.getStackSize())));
      ItemStack out = AmmoItemBuilder.create().setId(data.ammo()).setCount(n).build();
      return out == null ? ItemStack.EMPTY : out;
   }
}
