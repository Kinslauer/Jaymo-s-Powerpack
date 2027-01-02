package com.wope.armorrebalance.core.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.wope.armorrebalance.gear.Shape;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Weapons with a shape of their own, and how long and how large the eye takes them to be. */
public final class Things {
   static final Shape FIST = new Shape(null).size(1.0).edge(0.0, 3.0, 0.0).butt(0.0);
   private static final Map<Item, Look> LOOKS = new ConcurrentHashMap<>();
   private static final Map<Item, Shape> SHAPES = new ConcurrentHashMap<>();

   private Things() {
   }

   public static void look(Item i, Look l) {
      LOOKS.put(i, l);
   }

   static Look look(ItemStack s) {
      return LOOKS.getOrDefault(s.getItem(), Look.STILL);
   }

   public static void shape(Item i, Shape s) {
      SHAPES.put(i, s);
   }

   static Shape of(ItemStack s) {
      return s.isEmpty() ? FIST : SHAPES.getOrDefault(s.getItem(), FIST);
   }

   /** Who has this very thing in hand. */
   public static LivingEntity holder(ItemStack s) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.level != null) {
         for (Player p : mc.level.players()) {
            if (p.getMainHandItem() == s || p.getOffhandItem() == s) {
               return p;
            }
         }
      }

      return null;
   }

   static float time() {
      Minecraft mc = Minecraft.getInstance();
      return mc.level == null ? 0.0F : (float)(mc.level.getGameTime() % 120000L) + mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
   }

   static void draw(ItemStack s, Shape shape, LivingEntity who, PoseStack pose, MultiBufferSource buffers, int light, int over) {
      if (!s.isEmpty() && shape.mesh != null) {
         pose.pushPose();
         pose.translate(-shape.x / 16.0F, -shape.y / 16.0F, -shape.z / 16.0F);
         mesh(s, Mesh.get(shape.mesh), look(s), who, pose, buffers, light, over);
         pose.popPose();
      }
   }

   /** As the game's own item drawing has it, the grip in the middle. */
   public static void item(ItemStack s, PoseStack pose, MultiBufferSource buffers, int light, int over) {
      pose.pushPose();
      pose.translate(0.5F, 0.5F, 0.5F);
      draw(s, of(s), holder(s), pose, buffers, light, over == 0 ? OverlayTexture.NO_OVERLAY : over);
      pose.popPose();
   }

   private static void mesh(ItemStack s, Mesh m, Look l, LivingEntity who, PoseStack pose, MultiBufferSource buffers, int light, int over) {
      float t = time();
      bones(s, m, l, who, t, false, pose, buffers.getBuffer(s.hasFoil() ? RenderTypes.armorCutoutNoCullGlint(m.texture) : RenderTypes.entityCutout(m.texture)), light, over);
      if (m.glows) {
         bones(s, m, l, who, t, true, pose, buffers.getBuffer(Types.glow(m.glow)), 15728880, OverlayTexture.NO_OVERLAY);
      }
   }

   private static void bones(
      ItemStack s, Mesh m, Look l, LivingEntity who, float t, boolean glow, PoseStack pose, VertexConsumer vc, int light, int over
   ) {
      for (Mesh.Bone b : m.bones) {
         if (l.shown(b, s, who)) {
            m.draw(b, l.move(b, s, who, t), glow, pose, vc, light, over);
         }
      }
   }
}
