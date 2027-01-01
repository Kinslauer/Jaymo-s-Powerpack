package com.wope.armorrebalance.core.client;

import net.minecraft.client.renderer.rendertype.RenderTypes;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.wope.armorrebalance.core.Arms;
import com.wope.armorrebalance.core.Settings;
import com.wope.armorrebalance.core.WeaponHooks;
import com.wope.armorrebalance.gear.Shape;
import com.wope.armorrebalance.gear.Shaped;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import com.wope.armorrebalance.core.client.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class Things {
   private static final Shape SWORD = new Shape(null).size(1.2).edge(5.0, 18.5, 0.6);
   private static final Shape AXE = new Shape(null).size(1.2).edge(10.0, 17.0, 4.0);
   private static final Shape TRIDENT = new Shape(null).size(1.0).edge(12.0, 18.0, 0.0).butt(27.0);
   private static final Shape SHIELD = new Shape(null).size(0.85);
   private static final Shape BOW = new Shape(null).size(1.1).edge(7.0, 13.0, -2.0).butt(13.0).bow(5.5, 0.0, 5.5).sided();
   static final Shape FIST = new Shape(null).size(1.0).edge(0.0, 3.0, 0.0).butt(0.0);
   private static final Shape SHORT_BOW = Shape.of("armorrebalance", "short_bow")
      .grip(8.0, 0.0, 8.0)
      .size(0.62)
      .edge(7.0, 12.5, -2.0)
      .butt(12.5)
      .bow(6.0, 5.5, 11.5)
      .limbs(8.5, 8.0, 6.5, 13.5, 2.0, 17.5)
      .sided();
   static final boolean DRAWN = WeaponHooks.loaded("varied_weapons");
   private static final Map<Item, Look> LOOKS = new ConcurrentHashMap<>();
   private static final Map<Item, Shape> SHAPES = new ConcurrentHashMap<>();
   private static final Matrix4f HAND = new Matrix4f()
      .rotateY((float) Math.PI)
      .translate(0.0F, 0.4F, 0.0F)
      .rotateZ((float) (Math.PI / 4))
      .mul(game(0.0F, 4.0F, 0.5F, 0.0F, -90.0F, 55.0F, 0.85F).invert());
   private static final Matrix4f PRONGS = new Matrix4f().translate(0.5F, 1.375F, 0.5F);
   private static final Matrix4f WALL = new Matrix4f()
      .translate(0.0F, 0.0F, -0.15625F)
      .rotateY((float) Math.PI)
      .translate(0.5F, 0.5F, 0.5F)
      .mul(game(10.0F, 6.0F, -4.0F, 0.0F, 90.0F, 0.0F, 1.0F).invert());
   private static final Look BENDS = new Bowing();

   private Things() {
   }

   private static Matrix4f game(float x, float y, float z, float rx, float ry, float rz, float size) {
      float r = (float) (Math.PI / 180.0);
      return new Matrix4f().translate(x / 16.0F, y / 16.0F, z / 16.0F).rotate(new Quaternionf().rotationXYZ(rx * r, ry * r, rz * r)).scale(size);
   }

   public static void look(Item i, Look l) {
      LOOKS.put(i, l);
   }

   static Look look(ItemStack s) {
      Look l = LOOKS.get(s.getItem());
      Shape x = l == null ? own(s) : null;
      return l != null ? l : (x != null && x.pull > 0.0F ? BENDS : Look.STILL);
   }

   public static void shape(Item i, Shape s) {
      SHAPES.put(i, s);
   }

   static Shape own(ItemStack s) {
      Shape x = SHAPES.get(s.getItem());
      return x != null ? x : (s.getItem() instanceof Shaped y ? y.shape() : (s.getItem() == Items.BOW && !DRAWN && Settings.things() ? SHORT_BOW : null));
   }

   static Shape of(ItemStack s) {
      if (s.isEmpty()) {
         return FIST;
      } else {
         Shape x = own(s);
         if (x != null) {
            return x;
         } else if (Arms.shield(s)) {
            return SHIELD;
         } else {
            Arms.Arm a = Arms.of(s);
            Shape var10000;
            if (a == null) {
               var10000 = SWORD;
            } else {
               switch (a.kind()) {
                  case AXE:
                  case HAMMER:
                     var10000 = AXE;
                     break;
                  case SPEAR:
                     var10000 = TRIDENT;
                     break;
                  case BOW:
                     var10000 = BOW;
                     break;
                  default:
                     var10000 = SWORD;
               }
            }

            return var10000;
         }
      }
   }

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
      if (!s.isEmpty()) {
         pose.pushPose();
         if (shape.mesh != null) {
            pose.translate(-shape.x / 16.0F, -shape.y / 16.0F, -shape.z / 16.0F);
            mesh(s, Mesh.get(shape.mesh), look(s), who, pose, buffers, light, over);
         } else {
            boolean trident = shape == TRIDENT;
            boolean wall = shape == SHIELD;
            boolean bow = shape == BOW;
            Matrix4f m = trident ? PRONGS : (wall ? WALL : (bow ? Bowing.HOLD : HAND));
            pose.last().pose().mul(m);
            pose.last().normal().mul(new Matrix3f(m).normal());
            if (bow) {
               Bowing.plain(s, who, pose, buffers, light, over);
               pose.popPose();
               return;
            }

            ItemRenderer items = Minecraft.getInstance().getItemRenderer();
            items.renderStatic(
               wall ? null : who,
               s,
               trident ? ItemDisplayContext.NONE : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,
               false,
               pose,
               buffers,
               Minecraft.getInstance().level,
               light,
               over,
               who == null ? 0 : who.getId()
            );
         }

         pose.popPose();
      }
   }

   public static void upright(ItemStack s, LivingEntity who, PoseStack pose, MultiBufferSource buffers, int light) {
      pose.pushPose();
      pose.scale(SWORD.size, SWORD.size, SWORD.size);
      draw(s, SWORD, who, pose, buffers, light, OverlayTexture.NO_OVERLAY);
      pose.popPose();
   }

   public static void held(ItemStack s, LivingEntity who, PoseStack pose, MultiBufferSource buffers, int light) {
      Shape x = of(s);
      pose.pushPose();
      pose.scale(x.size, x.size, x.size);
      draw(s, x, who, pose, buffers, light, OverlayTexture.NO_OVERLAY);
      pose.popPose();
   }

   public static float[] ends(ItemStack s) {
      Shape x = of(s);
      return new float[]{x.butt, x.tip};
   }

   public static float size(ItemStack s) {
      return of(s).size;
   }

   public static Vector3f nock(ItemStack bow, float drawn) {
      Shape x = of(bow);
      return new Vector3f(-Bowing.behind(x, drawn), x.up, 0.0F).mul(x.size);
   }

   static void mesh(ItemStack s, Mesh m, Look l, LivingEntity who, PoseStack pose, MultiBufferSource buffers, int light, int over) {
      float t = time();

      for (Mesh.Coat c : m.coats(s)) {
         VertexConsumer vc = Tint.of(ItemRenderer.getFoilBufferDirect(buffers, RenderTypes.entityCutout(c.texture()), false, s.hasFoil()), c.colour());

         for (Mesh.Bone b : m.bones) {
            if (l.shown(b, s, who)) {
               m.draw(b, l.move(b, s, who, t), false, pose, vc, light, over);
            }
         }
      }

      if (m.glows) {
         VertexConsumer vc = buffers.getBuffer(Types.glow(m.glow));

         for (Mesh.Bone bx : m.bones) {
            if (l.shown(bx, s, who)) {
               m.draw(bx, l.move(bx, s, who, t), true, pose, vc, 15728880, OverlayTexture.NO_OVERLAY);
            }
         }
      }
   }
}
