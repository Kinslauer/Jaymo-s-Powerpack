package vn.taczdof.mag;

import vn.taczdof.port.StackTag;
import com.tacz.guns.api.DefaultAssets;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.entity.ReloadState;
import com.tacz.guns.api.entity.ReloadState.StateType;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.attachment.AttachmentType;
import com.tacz.guns.entity.shooter.ShooterDataHolder;
import com.tacz.guns.item.ModernKineticGunScriptAPI;
import com.tacz.guns.resource.index.CommonGunIndex;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import com.tacz.guns.util.AttachmentDataUtils;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.Map.Entry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import vn.taczdof.ExtrasRev104;

public final class ClipReload {
   private static final Map<ShooterDataHolder, ClipReload.Session> SESSIONS = new WeakHashMap<>();

   public static boolean validClip(MagData var0) {
      try {
         if (var0 != null && var0.isClip() && var0.rounds() >= 0 && var0.rounds() <= var0.capacity()) {
            CommonGunIndex var1 = (CommonGunIndex)TimelessAPI.getCommonGunIndex(var0.gun()).orElse(null);
            return var1 != null
               && var1.getGunData() != null
               && var0.ammo().equals(var1.getGunData().getAmmoId())
               && var0.capacity() == FeedProfiles.clipCapacity(var0.gun(), var1.getGunData());
         } else {
            return false;
         }
      } catch (RuntimeException | LinkageError var2) {
         return false;
      }
   }

   public static void normalizeWrite(ItemStack var0) {
      MagData var1 = MagData.read(var0);
      if (var1 != null && var1.isClip() && validClip(var1)) {
         final int capacity = var1.capacity();
         StackTag.edit(var0, var2 -> {
            var2.putInt("Capacity", capacity);
            var2.putInt("Variant", -1);
         });
      }
   }

   public static List<ItemStack> variants(List<ItemStack> var0) {
      for (Entry var2 : TimelessAPI.getAllCommonGunIndex()) {
         try {
            GunData var3 = ((CommonGunIndex)var2.getValue()).getGunData();
            int var4 = FeedProfiles.clipCapacity((Identifier)var2.getKey(), var3);
            if (var4 > 0 && var3.getAmmoId() != null) {
               var0.add(new MagData((Identifier)var2.getKey(), var3.getAmmoId(), null, var4, -1, 0).stack());
            }
         } catch (RuntimeException | LinkageError var5) {
         }
      }

      return var0;
   }

   private static ClipReload.Info info(ItemStack var0) {
      IGun var1 = IGun.getIGunOrNull(var0);
      if (var1 != null && true) {
         CommonGunIndex var2 = (CommonGunIndex)TimelessAPI.getCommonGunIndex(var1.getGunId(var0)).orElse(null);
         if (var2 == null) {
            return null;
         } else {
            GunData var3 = var2.getGunData();
            MagData var4 = FeedProfiles.clipInfo(var0, var1, var2);
            if (var4 != null && var3.getReloadData() != null && !var3.getReloadData().isInfinite()) {
               int var5 = AttachmentDataUtils.getAmmoCountWithAttachment(var0, var3);
               int var6 = var1.getCurrentAmmoCount(var0);
               return var5 > 0 && var5 < 4096 && var6 >= 0 && var6 <= var5 ? new ClipReload.Info(var1, var3, var4, var5) : null;
            } else {
               return null;
            }
         }
      } else {
         return null;
      }
   }

   private static boolean empty(ClipReload.Info var0, ItemStack var1) {
      return var0.gun.getCurrentAmmoCount(var1) == 0 && !var0.gun.hasBulletInBarrel(var1);
   }

   private static boolean matches(MagData var0, ClipReload.Info var1) {
      return validClip(var0)
         && var0.rounds() > 0
         && var0.gun().equals(var1.clip.gun())
         && var0.ammo().equals(var1.clip.ammo())
         && var0.capacity() == var1.clip.capacity();
   }

   private static ClipReload.Choice choose(Player var0, ClipReload.Info var1) {
      ClipReload.Choice var2 = null;
      Inventory var3 = var0.getInventory();

      for (int var4 = 0; var4 < Math.min(36, var3.getContainerSize()); var4++) {
         MagData var5 = MagData.read(var3.getItem(var4));
         if (matches(var5, var1) && (var2 == null || var5.rounds() > var2.data.rounds())) {
            var2 = new ClipReload.Choice(var4, var5);
         }
      }

      return var2;
   }

   public static boolean available(LivingEntity var0, ItemStack var1) {
      if (!ExtrasRev104.magazine()) {
         return false;
      }

      if (ReloadEscrowRev16.clipReserved(var1)) {
         return true;
      }

      try {
         if (var0 instanceof Player var2) {
            ClipReload.Info var3 = info(var1);
            return var3 != null
               && (!var3.gun.useDummyAmmo(var1) || var2.getAbilities().instabuild)
               && empty(var3, var1)
               && chooseScoped1511(var2, var3, var1) != null;
         } else {
            return false;
         }
      } catch (RuntimeException | LinkageError var4) {
         return false;
      }
   }

   private static long ms(GunData var0, long var1, String... var3) {
      Map var4 = var0.getScriptParam();
      if (var4 != null) {
         for (String var8 : var3) {
            if (var4.get(var8) instanceof Number var10 && Double.isFinite(var10.doubleValue()) && var10.doubleValue() > 0.0) {
               return Math.max(50L, Math.min(20000L, Math.round(var10.doubleValue() * 1000.0)));
            }
         }
      }

      return var1;
   }

   private static ReloadState state(ClipReload.Session var0, boolean var1, long var2) {
      ReloadState var4 = new ReloadState();
      var4.setStateType(
         var0.empty
            ? (var1 ? StateType.EMPTY_RELOAD_FINISHING : StateType.EMPTY_RELOAD_FEEDING)
            : (var1 ? StateType.TACTICAL_RELOAD_FINISHING : StateType.TACTICAL_RELOAD_FEEDING)
      );
      var4.setCountDown(Math.max(1L, var2));
      return var4;
   }

   private static ModernKineticGunScriptAPI api(Player var0, ItemStack var1, ShooterDataHolder var2) {
      ModernKineticGunScriptAPI var3 = new ModernKineticGunScriptAPI();
      var3.setItemStack(var1);
      var3.setShooter(var0);
      var3.setDataHolder(var2);
      return var3;
   }

   public static Boolean start(ShooterDataHolder var0, ItemStack var1, LivingEntity var2) {
      if (!ExtrasRev104.magazine()) {
         return null;
      }

      if (var2 instanceof Player var3 && !var2.level().isClientSide()) {
         try {
            ClipReload.Info var4 = info(var1);
            if (var4 != null && (!var4.gun.useDummyAmmo(var1) || var3.getAbilities().instabuild)) {
               boolean var5 = empty(var4, var1);
               ClipReload.Choice var6 = var5 ? chooseScoped1511(var3, var4, var1) : null;
               System.out.println("[TaCZ Overhaul][CLIP_START] selected=".concat(String.valueOf(var6)));
               long var7;
               long var9;
               long var11;
               if (var6 != null) {
                  var7 = ms(var4.data, 1250L, "clip_load_feed", "reload_empty_feed");
                  var9 = 100L;
                  var11 = Math.max(100L, ms(var4.data, var7 + 600L, "clip_load", "reload_empty") - var7);
               } else {
                  long var13 = var5 ? ms(var4.data, 500L, "intro_empty", "reload_intro") : ms(var4.data, 350L, "intro", "reload_intro");
                  var7 = var13 + ms(var4.data, 250L, "loop_feed", "reload_loop_feed");
                  var9 = ms(var4.data, 650L, "loop", "reload_loop");
                  var11 = ms(var4.data, 350L, "ending", "reload_end");
                  var11 += Math.max(0L, var9 - (var7 - var13));
               }

               SESSIONS.put(var0, new ClipReload.Session(var1, var0.reloadTimestamp, var5, var6, var7, var9, var11));
               return true;
            } else {
               return null;
            }
         } catch (RuntimeException | LinkageError var15) {
            System.err.println("[TaCZ Overhaul] clip reload start rejected: " + var15);
            return false;
         }
      } else {
         return null;
      }
   }

   public static boolean interrupt(ShooterDataHolder var0, ItemStack var1) {
      if (!ExtrasRev104.magazine()) {
         return false;
      } else {
         ClipReload.Session var2 = SESSIONS.get(var0);
         if (var2 != null && var2.gun == var1 && var2.stamp == var0.reloadTimestamp) {
            var2.canceled = true;
            return true;
         } else {
            return false;
         }
      }
   }

   public static ReloadState tick(ShooterDataHolder var0, ItemStack var1, LivingEntity var2) {
      if (!ExtrasRev104.magazine()) {
         return null;
      }

      if (var2 instanceof Player var3 && !var2.level().isClientSide()) {
         ClipReload.Session var4 = SESSIONS.get(var0);
         if (var4 == null) {
            return null;
         }

         if (var4.stamp == var0.reloadTimestamp && var4.gun == var1) {
            try {
               ClipReload.Info var5 = info(var1);
               if (var5 != null && var3.getMainHandItem() == var1 && var0.reloadTimestamp >= 0L) {
                  ModernKineticGunScriptAPI var6 = api(var3, var1, var0);
                  long var7 = Math.max(0L, var6.getReloadTime());
                  if (var4.canceled && var4.finish < 0L) {
                     var4.finish = var7 + var4.finishTime;
                  }

                  if (var4.finish >= 0L) {
                     if (var7 >= var4.finish) {
                        SESSIONS.remove(var0);
                        return new ReloadState();
                     } else {
                        return state(var4, true, var4.finish - var7);
                     }
                  } else {
                     if (var7 < var4.next) {
                        return state(var4, false, var4.next - var7);
                     }

                     if (var4.choice == null) {
                        int var9 = var5.gun.getCurrentAmmoCount(var1);
                        boolean var10 = var5.gun.hasBulletInBarrel(var1);
                        if ((var9 < var5.cap || !var10) && takeLoose1511(var6, 1, var3) > 0) {
                           if (!var10) {
                              var5.gun.setBulletInBarrel(var1, true);
                           } else {
                              var5.gun.setCurrentAmmoCount(var1, var9 + 1);
                           }

                           var3.getInventory().setChanged();
                           if (var5.gun.getCurrentAmmoCount(var1) >= var5.cap && var5.gun.hasBulletInBarrel(var1)) {
                              var4.finish = var7 + var4.finishTime;
                              return state(var4, true, var4.finishTime);
                           } else {
                              var4.next = var4.next + var4.interval;
                              return state(var4, false, var4.interval);
                           }
                        } else {
                           var4.finish = var7 + var4.finishTime;
                           return state(var4, true, var4.finishTime);
                        }
                     } else {
                        if (virtualFeed1512(var3, var1, var5, var4.choice)) {
                           var4.finish = var7 + var4.finishTime;
                           return state(var4, true, var4.finishTime);
                        }

                        Inventory var20 = var3.getInventory();
                        ItemStack var21 = ReloadEscrowRev16.readSlot(var20, var4.choice.slot);
                        MagData var11 = MagData.read(var21);
                        if (empty(var5, var1) && var4.choice.data.equals(var11) && matches(var11, var5)) {
                           int var12 = Math.min(var11.rounds(), var5.cap + 1);
                           ItemStack var13 = new MagData(var11.gun(), var11.ammo(), var11.display(), var11.capacity(), -1, var11.rounds() - var12).stack();
                           int var14 = var5.gun.getCurrentAmmoCount(var1);
                           boolean var15 = var5.gun.hasBulletInBarrel(var1);
                           CreativeAmmoRev10.retainSource(var20, var4.choice.slot, var13, var3);

                           try {
                              var5.gun.setCurrentAmmoCount(var1, var12 - 1);
                              var5.gun.setBulletInBarrel(var1, true);
                           } catch (RuntimeException | LinkageError var18) {
                              CreativeAmmoRev10.retainSource(var20, var4.choice.slot, var21, var3);
                              var5.gun.setCurrentAmmoCount(var1, var14);
                              var5.gun.setBulletInBarrel(var1, var15);
                              throw var18;
                           }

                           if (var12 == var11.rounds()) {
                              try {
                                 boolean var10000 = NativeMagazines.drop(var3, var13);
                                 traceDrop1511(var10000);
                                 if (var10000) {
                                    CreativeAmmoRev10.retainSource(var20, var4.choice.slot, ItemStack.EMPTY, var3);
                                 }
                              } catch (RuntimeException | LinkageError var17) {
                              }
                           }

                           var20.setChanged();
                        }

                        var4.finish = var7 + var4.finishTime;
                        return state(var4, true, var4.finishTime);
                     }
                  }
               } else {
                  SESSIONS.remove(var0);
                  return new ReloadState();
               }
            } catch (RuntimeException | LinkageError var19) {
               SESSIONS.remove(var0);
               System.err.println("[TaCZ Overhaul] clip reload stopped: " + var19);
               return new ReloadState();
            }
         } else {
            SESSIONS.remove(var0);
            return new ReloadState();
         }
      } else {
         return null;
      }
   }

   private static ClipReload.Choice chooseScoped1511(Player var0, ClipReload.Info var1, ItemStack var2) {
      return String.valueOf(var1.clip.gun()).equals("tacz:kar98") && !emptyScope1512(var1.gun.getAttachmentId(var2, AttachmentType.SCOPE))
         ? null
         : chooseCreative1512(var0, var1);
   }

   private static int takeLoose1511(ModernKineticGunScriptAPI var0, int var1, Player var2) {
      return var2.getAbilities().instabuild ? var1 : var0.consumeAmmoFromPlayer(var1);
   }

   private static void traceDrop1511(boolean var0) {
      System.out.println("[TaCZ Overhaul][CLIP_DROP] spawned=".concat(String.valueOf(var0)));
   }

   private static boolean emptyScope1512(Identifier var0) {
      return var0 == null ? true : DefaultAssets.isEmptyAttachmentId(var0);
   }

   private static ClipReload.Choice chooseCreative1512(Player var0, ClipReload.Info var1) {
      ClipReload.Choice var10000 = choose(var0, var1);
      if (var10000 == null) {
         return var0.getAbilities().instabuild ? new ClipReload.Choice(-1, var1.clip) : null;
      } else {
         return var10000;
      }
   }

   private static boolean virtualFeed1512(Player var0, ItemStack var1, ClipReload.Info var2, ClipReload.Choice var3) {
      if (var3.slot != -1) {
         return false;
      }

      if (var0.getAbilities().instabuild && empty(var2, var1)) {
         var2.gun.setCurrentAmmoCount(var1, Math.min(var2.cap, var2.clip.capacity() - 1));
         var2.gun.setBulletInBarrel(var1, true);
         traceDrop1511(NativeMagazines.drop(var0, var2.clip.stack()));
      }

      return true;
   }

   private record Choice(int slot, MagData data) {
   }

   private record Info(IGun gun, GunData data, MagData clip, int cap) {
   }

   private static final class Session {
      final ItemStack gun;
      final long stamp;
      final boolean empty;
      final ClipReload.Choice choice;
      final long interval;
      final long finishTime;
      long next;
      long finish = -1L;
      boolean canceled;

      Session(ItemStack var1, long var2, boolean var4, ClipReload.Choice var5, long var6, long var8, long var10) {
         this.gun = var1;
         this.stamp = var2;
         this.empty = var4;
         this.choice = var5;
         this.next = var6;
         this.interval = var8;
         this.finishTime = var10;
      }
   }
}
