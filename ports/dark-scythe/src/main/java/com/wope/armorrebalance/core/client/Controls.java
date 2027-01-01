package com.wope.armorrebalance.core.client;

import com.mojang.blaze3d.platform.InputConstants.Type;
import com.wope.armorrebalance.core.Core;
import com.wope.armorrebalance.world.client.FoeLook;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public final class Controls {
   private Controls() {
   }

   static boolean hasHandPose(Player player, ItemStack stack) {
      return IClientItemExtensions.of(stack).getArmPose(player, InteractionHand.MAIN_HAND, stack) != null;
   }

   static KeyMapping dodge() {
      return new KeyMapping("key.armorrebalance.dodge", KeyConflictContext.IN_GAME, Type.KEYSYM, 342, "key.categories.armorrebalance");
   }

   static boolean cancelled(Minecraft mc) {
      return ClientHooks.onClickInput(0, mc.options.keyAttack, InteractionHand.MAIN_HAND).isCanceled();
   }

   static void empty(Player p) {
      CommonHooks.onEmptyLeftClick(p);
   }
   public static void walk(MovementInputUpdateEvent e) {
      Moves.walk(e.getEntity(), e.getInput());
   }
   public static void keys(Pre e) {
      Moves.keys();
   }
   public static void strike(Pre e) {
      Strikes.tick();
   }
   public static void fighters(Post e) {
      Fighters.tick();
   }

      public static final class Setup {
      private Setup() {
      }
      public static void keys(RegisterKeyMappingsEvent e) {
         e.register(Moves.DODGE);
      }
      public static void reload(RegisterClientReloadListenersEvent e) {
         e.registerReloadListener((ResourceManagerReloadListener)resources -> FoeLook.reload());
      }
      public static void overlays(RegisterGuiLayersEvent e) {
         e.registerAbove(VanillaGuiLayers.CROSSHAIR, Core.rl("breath"), Breath::draw);
      }
   }
}
