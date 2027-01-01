package com.wope.darkscythe;

import net.minecraft.client.renderer.rendertype.RenderTypes;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.wope.armorrebalance.core.client.Glows;
import com.wope.armorrebalance.core.client.Mesh;
import com.wope.armorrebalance.core.client.Mesh.Bone;
import com.wope.armorrebalance.core.client.Mesh.Quad;
import com.wope.armorrebalance.core.skill.Cast;
import com.wope.armorrebalance.core.skill.Fx;
import com.wope.armorrebalance.core.skill.Shot;
import com.wope.armorrebalance.core.skill.client.Draw;
import com.wope.armorrebalance.core.skill.client.Glint;
import com.wope.armorrebalance.core.skill.client.Shows;
import com.wope.armorrebalance.core.skill.client.Shows.Show;
import com.wope.armorrebalance.hero.client.Look;
import com.wope.darkscythe.core.Core;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import com.wope.armorrebalance.core.client.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import com.wope.armorrebalance.core.client.Buffers;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class DeathShows {
   private static final Identifier DIAL = Draw.fx("darkscythe:dial");
   private static final Identifier DIAL_FLOOR = Draw.fx("darkscythe:dial_floor");
   private static final Identifier CRACKS = Draw.fx("darkscythe:graves");
   private static final Identifier HOLE = Draw.fx("darkscythe:hole");
   private static final Identifier DUSK = Draw.fx("darkscythe:dusk");
   private static final int RED = Souls.BLOOD.main();
   private static final int PALE = Souls.BLOOD.light();
   private static final int DARK = Souls.BLOOD.dark();
   private static final int SOUL = Souls.SOUL.main();
   private static final float TAU = (float) (Math.PI * 2);
   private static ClientLevel level;
   private static final Set<Integer> AWAY = new HashSet<>();
   private static final Map<Integer, DeathShows.Edge> EDGES = new HashMap<>();
   private static final Map<Integer, int[]> WEAK = new HashMap<>();
   private static long lit;
   private static final Map<Integer, Show> CIRCLES = new HashMap<>();
   private static final Map<Integer, DeathShows.Dusk> SHADES = new HashMap<>();
   private static float dusk;
   private static float duskO;
   private static int hour;
   private static final Matrix4f NOWHERE = new Matrix4f().scale(0.0F);
   private static final Map<Integer, Integer> BURIED = new HashMap<>();
   private static LivingEntity sunk;
   private static int dying;

   private DeathShows() {
   }

   static void ready() {
      Shows.own(Core.own(0), DeathShows::soulFlies);
      Shows.own(Core.own(1), DeathShows::soulsCircle);
      Shows.own(Core.own(2), DeathShows::shade);
      Shows.own(Core.own(3), DeathShows::graves);
      Shows.own(Core.own(4), DeathShows::grip);
      Shows.own(Core.own(5), DeathShows::hour);
      Shows.own(Core.own(6), DeathShows::taken);
      Shows.own(Core.own(8), DeathShows::drawn);
      Shows.own(Core.own(7), f -> {
         if (entity(f.owner()) instanceof Player p) {
            EDGES.computeIfAbsent(p.getId(), i -> new DeathShows.Edge()).full(f.size());
         }
      });
   }

   private static Entity entity(int id) {
      return Shows.level() == null ? null : Shows.level().getEntity(id);
   }

   private static float now(float pt) {
      return (float)(Shows.level().getGameTime() % 24000L) + pt;
   }

   private static int light(Vec3 at) {
      return LevelRenderer.getLightColor(Shows.level(), BlockPos.containing(at));
   }

   private static boolean eyesOf(Entity e) {
      Minecraft mc = Minecraft.getInstance();
      return e == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson();
   }

   private static float springs(double t) {
      t = Mth.clamp(t, 0.0, 1.0);
      return (float)(1.0 + 2.4 * Math.pow(t - 1.0, 3.0) + 1.4 * Math.pow(t - 1.0, 2.0));
   }

   private static double mix(double k, double a, double b) {
      return a + (b - a) * k;
   }

   private static Quaternionf blade(Vec3 d, Vec3 e) {
      Vector3f y = new Vector3f((float)d.x, (float)d.y, (float)d.z);
      Vector3f x = new Vector3f((float)e.x, (float)e.y, (float)e.z);
      return new Quaternionf().setFromNormalized(new Matrix3f(x, y, new Vector3f(x).cross(y))).normalize();
   }

   private static void ghost(
      PoseStack pose, VertexConsumer vc, Mesh m, Function<Bone, Matrix4f> move, boolean glow, boolean shaded, int rgb, float a, int light
   ) {
      Matrix4f at = pose.last().pose();
      Matrix3f turn = pose.last().normal();
      Vector3f p = new Vector3f();
      Vector3f n = new Vector3f();
      Vector3f w = new Vector3f();
      float r = (rgb >> 16 & 0xFF) / 255.0F;
      float g = (rgb >> 8 & 0xFF) / 255.0F;
      float b = (rgb & 0xFF) / 255.0F;

      for (Bone bone : m.bones) {
         Matrix4f pre = move == null ? null : move.apply(bone);

         for (Quad q : bone.quads) {
            if (!glow || q.glows()) {
               if (shaded) {
                  n.set(q.normal());
                  if (pre != null) {
                     pre.transformDirection(n);
                  }

                  n.mul(turn).normalize();
               } else {
                  n.set(0.0F, 1.0F, 0.0F);
               }

               for (int i = 0; i < 4; i++) {
                  p.set(q.pos()[i]);
                  if (pre != null) {
                     pre.transformPosition(p);
                  }

                  at.transformPosition(p.x / 16.0F, p.y / 16.0F, p.z / 16.0F, w);
                  vc.addVertex(w.x, w.y, w.z, r, g, b, a, q.uv()[i * 2], q.uv()[i * 2 + 1], OverlayTexture.NO_OVERLAY, light, n.x, n.y, n.z);
               }
            }
         }
      }
   }

   private static void scythe(PoseStack pose, MultiBufferSource buffers, float size, float grip, int light) {
      Mesh m = Mesh.get("darkscythe:weapon");
      float t = now(0.0F);
      Function<Bone, Matrix4f> star = b -> b.name.equals("star") ? Look.about(b.pivot, 0.0F, t * 0.05F, 0.0F) : null;
      pose.pushPose();
      pose.scale(size, size, size);
      pose.translate(-0.5, -grip / 16.0F, -0.5);
      ghost(pose, buffers.getBuffer(RenderTypes.entityCutout(m.texture)), m, star, false, true, 16777215, 1.0F, light);
      if (m.glows) {
         ghost(pose, buffers.getBuffer(Glows.of(m.glow)), m, star, true, false, 16777215, 1.0F, 15728880);
      }

      pose.popPose();
   }

   static boolean away(Entity e) {
      return e != null && AWAY.contains(e.getId());
   }

   private static void flying(Shot s, PoseStack pose, MultiBufferSource buffers, float pt) {
      float t = s.tickCount + pt;
      float a = t * 0.88F;
      if (!(t < 0.6F)) {
         Entity by = s.getOwner();
         Vec3 from = by == null ? s.getDeltaMovement() : s.getPosition(pt).subtract(by.getPosition(pt));
         double ahead = Math.atan2(from.x, from.z);
         pose.rotate(Axis.YP, (float)ahead);
         pose.rotate(Axis.XP, -0.46F + 0.1F * Mth.sin(t * 0.33F));
         pose.rotate(Axis.ZP, 0.26F + 0.1F * Mth.cos(t * 0.27F));
         pose.rotate(Axis.YP, (float)(-ahead));

         for (int pass = 0; pass < 2; pass++) {
            VertexConsumer vc = buffers.getBuffer(pass == 0 ? Draw.veil(Draw.TRAIL) : Draw.light(Draw.TRAIL));

            for (int i = 0; i < 2; i++) {
               double h = a - 1.35 + Math.PI * i;
               double r = i == 0 ? 2.05 : 1.5;
               Vec3 f = new Vec3(Math.cos(h), 0.0, Math.sin(h));
               Vec3 side = new Vec3(-Math.sin(h), 0.0, Math.cos(h));
               if (pass == 0) {
                  Draw.crescent(pose.last(), vc, f, side, r * 1.04, 2.8, 1.0F, DARK, i == 0 ? 0.9F : 0.5F);
               } else {
                  Draw.crescent(pose.last(), vc, f, side, r, 2.7, 1.0F, RED, i == 0 ? 1.0F : 0.55F);
                  if (i == 0) {
                     Draw.crescent(pose.last(), vc, f, side, r * 1.01, 2.2, 1.0F, PALE, 0.65F);
                  }
               }
            }
         }

         Vec3 out = new Vec3(Math.cos(a), 0.0, Math.sin(a));
         Vec3 way = new Vec3(-Math.sin(a), 0.0, Math.cos(a));
         pose.rotate(blade(out, way));
         scythe(pose, buffers, 0.9F, 8.0F, light(s.position()));
      }
   }

   private static void drawn(final Fx f) {
      if (entity(f.owner()) instanceof LivingEntity e) {
         final int var3 = Math.round(f.more());
         Shows.add(
            new Show(f.a(), f.life()) {
               private Vec3 was = e.position();
               private Shot blade;
               private int loose = -1;

               public void tick() {
                  Vec3 is = e.position();
                  if (is.subtract(this.was).horizontalDistance() > 0.15) {
                     Shows.dust(is, 0.4, 3);
                  }

                  this.was = is;
                  this.at = is.add(0.0, e.getBbHeight() * 0.55, 0.0);
                  this.blade = null;

                  for (Entity x : Shows.level().entitiesForRendering()) {
                     if (x instanceof Shot s && s.kind() == Throw.SCYTHE && s.getOwner() != null && s.getOwner().getId() == var3) {
                        this.blade = s;
                     }
                  }

                  Entity p = DeathShows.entity(var3);
                  if (this.loose < 0 && (p == null || !e.isAlive() || is.distanceTo(p.position()) < 3.0 + e.getBbWidth() / 2.0F)) {
                     this.loose = this.age;
                  }

                  if (this.loose >= 0 && this.age - this.loose > 4) {
                     this.age = this.life;
                  }
               }

               public void draw(PoseStack pose, MultiBufferSource buffers, Vec3 eye, float t, float k) {
                  Entity p = DeathShows.entity(var3);
                  if (p != null) {
                     float pt = t - this.age;
                     float a = Math.min(1.0F, t / 2.0F) * (this.loose < 0 ? 1.0F : Math.max(0.0F, 1.0F - (t - this.loose) / 4.0F));
                     Vec3 from = e.getPosition(pt).add(0.0, e.getBbHeight() * 0.55, 0.0).subtract(this.at);
                     Vec3 to = (this.blade != null && !this.blade.isRemoved()
                           ? this.blade.getPosition(pt).add(0.0, this.blade.getBbHeight() / 2.0F, 0.0)
                           : (DeathShows.eyesOf(p) ? DeathShows.home(p, pt) : p.getPosition(pt).add(0.0, 1.1, 0.0)))
                        .subtract(this.at);

                     for (int i = -1; i <= 1; i++) {
                        Vec3 a0 = from.add(Math.cos(e.getId() + i * 2.1) * f.size() * 0.4, i * 0.22, Math.sin(e.getId() + i * 2.1) * f.size() * 0.4);
                        Draw.strip(
                           pose.last(), buffers.getBuffer(Draw.veil(Draw.BEAM)), a0, to, eye, 0.1, 0.07, 0.0F, 1.0F, DeathShows.DARK, 0.85F * a, 0.85F * a
                        );
                        Draw.strip(pose.last(), buffers.getBuffer(Draw.veil(Draw.BEAM)), a0, to, eye, 0.05, 0.035, 0.0F, 1.0F, DeathShows.RED, a, a);
                        Draw.strip(
                           pose.last(), buffers.getBuffer(Draw.light(Draw.BEAM)), a0, to, eye, 0.06, 0.04, 0.0F, 1.0F, DeathShows.RED, 0.8F * a, 0.8F * a
                        );
                     }
                  }
               }
            }
         );
      }
   }

   static void edge(Player p, Vec3 tip) {
      EDGES.computeIfAbsent(p.getId(), i -> new DeathShows.Edge()).at(p.position().add(0.0, 1.05, 0.0), tip);
   }

   private static void fire(PoseStack pose, MultiBufferSource buffers, double w, double h, int frame, float a) {
      Draw.flame(pose, buffers.getBuffer(Draw.veil(Draw.FLAME)), w * 1.12, h * 1.08, frame, 5900820, 0.85F * a);
      Draw.flame(pose, buffers.getBuffer(Draw.veil(Draw.FLAME)), w, h, frame, RED, 0.95F * a);
      Draw.flame(pose, buffers.getBuffer(Draw.light(Draw.FLAME)), w * 0.6, h * 0.66, frame + 3, PALE, 0.9F * a);
   }

   private static void skulls(LocalPlayer p) {
      WEAK.values().forEach(nx -> nx[1] = 0);
      if (DarkScythe.held(p) && !p.isSpectator()) {
         for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(28.0), ex -> Reaping.weak(p, ex))) {
            int[] n = WEAK.get(e.getId());
            if (n == null) {
               WEAK.put(e.getId(), n = new int[2]);
               p.level().playLocalSound(e.getX(), e.getY(), e.getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.22F, 1.5F, false);
            }

            n[0]++;
            n[1] = 1;
         }
      }

      WEAK.values().removeIf(nx -> nx[1] == 0);
   }

   private static void skull(LivingEntity e, float t, PoseStack pose, MultiBufferSource buffers, Vec3 eye, float pt) {
      Vec3 at = e.getPosition(pt).add(0.0, e.getBbHeight() + 0.62 + 0.05 * Mth.sin(t * 0.16F), 0.0);
      Vec3 d = eye.subtract(at);
      float size = springs(t / 6.0F) * Mth.clamp(0.62F + 0.16F * e.getBbWidth(), 0.66F, 1.25F);
      pose.pushPose();
      pose.translate(at.x - eye.x, at.y - eye.y, at.z - eye.z);
      pose.rotate(Axis.YP, (float)Math.atan2(-d.x, -d.z));
      Draw.halo(pose, buffers, RED, 0.62F * size, 0.75F + 0.15F * Mth.sin(t * 0.5F));
      pose.pushPose();
      pose.translate(0.0, -0.22 * size, 0.1 * size);
      fire(pose, buffers, 0.42 * size, 1.1 * size, (int)(t / 2.0F) + e.getId(), 1.0F);
      pose.popPose();
      Draw.mesh(pose, buffers, "darkscythe:mark", new Vector3f(8.0F, 8.0F, 7.0F), 0.72F * size, 15728880);
      pose.popPose();
   }

   private static void taken(final Fx f) {
      Shows.burst(f.a(), Souls.BLOOD, 12, 0.2, 0.08F, 14, 0.02);
      Shows.puffs(f.a(), 5, 0.35 + f.size() * 0.4, 0.03, Souls.SMOKE.main(), 0.3F, 13);
      Shows.ring(f.a().add(0.0, -f.more() / 2.0F, 0.0), RED, 0.9 + f.size(), 9);
      Shows.add(
         new Show(f.a(), 13) {
            public void draw(PoseStack pose, MultiBufferSource buffers, Vec3 eye, float t, float k) {
               Mesh m = Mesh.get("darkscythe:mark");
               float a = 1.0F - k * k;
               float size = (0.8F + 0.32F * f.size()) * (0.7F + 0.75F * DeathShows.springs(k * 1.6));
               pose.translate(0.0, 0.2 + 0.7 * Draw.smooth(k), 0.0);
               pose.rotate(Axis.YP, (float)Math.atan2(-eye.x, -eye.z));
               pose.rotate(Axis.XP, 0.35F * k);
               Draw.halo(pose, buffers, DeathShows.RED, 0.9F * size, 0.8F * a);
               pose.scale(size, size, size);
               pose.translate(-0.5, -0.5, -0.44);
               DeathShows.ghost(
                  pose, buffers.getBuffer(Draw.veil(m.texture)), m, null, false, false, Draw.mix(16777215, DeathShows.RED, 0.25 + 0.6 * k), 0.95F * a, 15728880
               );
            }
         }
      );
   }

   private static void soul(PoseStack pose, MultiBufferSource buffers, Vec3 way, float size, float a) {
      Mesh m = Mesh.get("darkscythe:soul");
      pose.pushPose();
      Draw.halo(pose, buffers, SOUL, 0.55F * size, 0.55F * a);
      pose.rotate(Axis.YP, (float)Math.atan2(-way.x, -way.z));
      pose.rotate(Axis.XP, (float)Math.atan2(way.y, way.horizontalDistance()));
      pose.scale(size, size, size);
      pose.translate(-0.5, -0.5, -0.5);
      ghost(pose, buffers.getBuffer(Draw.veil(m.texture)), m, null, false, false, 16777215, 0.92F * a, 15728880);
      pose.popPose();
   }

   private static Vec3 home(Entity to, float pt) {
      if (!eyesOf(to)) {
         return to.getPosition(pt).add(0.0, 1.15, 0.0);
      } else {
         Vec3 look = to.getViewVector(pt);
         Vec3 side = new Vec3(-look.z, 0.0, look.x);
         side = side.lengthSqr() < 1.0E-4 ? Vec3.ZERO : side.normalize();
         return to.getEyePosition(pt).add(look.scale(1.5)).add(side.scale(0.55)).add(0.0, -0.42, 0.0);
      }
   }

   private static float clear(boolean eyes, Vec3 at, Vec3 eye) {
      return eyes ? Draw.smooth((at.distanceTo(eye) - 0.7) / 0.9) : 1.0F;
   }

   private static void soulFlies(Fx f) {
      final Entity to = entity(f.owner());
      if (to != null) {
         final Vec3 from = f.a();
         final double side = (Shows.r().nextBoolean() ? 1 : -1) * (1.0 + Shows.r().nextDouble() * 1.2);
         final double up = 1.4 + Shows.r().nextDouble();
         Shows.add(
            new Show(from, f.life()) {
               private Vec3 on(double k, float pt) {
                  double e = k * k * (1.6 - 0.6 * k);
                  Vec3 end = DeathShows.home(to, pt);
                  Vec3 d = end.subtract(from);
                  Vec3 n = new Vec3(-d.z, 0.0, d.x);
                  n = n.lengthSqr() < 1.0E-4 ? Vec3.ZERO : n.normalize();
                  double bow = Math.sin(Math.PI * Math.sqrt(e));
                  return from.add(d.scale(e)).add(n.scale(side * bow)).add(0.0, up * bow, 0.0);
               }

               public void tick() {
                  Vec3 q = this.on((double)this.age / this.life, 1.0F);
                  boolean eyes = DeathShows.eyesOf(to);
                  if (!eyes || this.age < this.life * 0.72) {
                     Glint.add(Shows.level(), Souls.SOUL.bits(), q, Vec3.ZERO, DeathShows.SOUL, 0.05F, 12, 0.0);
                  }

                  if (this.age == this.life && (!eyes || Math.abs(Shows.level().getGameTime() - DeathShows.lit) >= 5L)) {
                     if (eyes) {
                        DeathShows.lit = Shows.level().getGameTime();
                     }

                     Shows.flash(q, DeathShows.SOUL, eyes ? 0.35 : 0.7, 6);
                  }
               }

               public void draw(PoseStack pose, MultiBufferSource buffers, Vec3 eye, float t, float k) {
                  boolean eyes = DeathShows.eyesOf(to);
                  VertexConsumer vc = buffers.getBuffer(Draw.light(Draw.TRAIL));
                  Vec3 is = this.on(k, 1.0F).subtract(from);
                  Vec3 last = is;
                  double w = 0.17 * (eyes ? 1.0 - 0.82 * k : 1.0);
                  float a = DeathShows.clear(eyes, is, eye);
                  float b = a;

                  for (int i = 1; i <= 7; i++) {
                     Vec3 q = this.on(Math.max(0.0, k - i * 0.035), 1.0F).subtract(from);
                     float c = DeathShows.clear(eyes, q, eye);
                     if (b + c > 0.02F) {
                        Draw.strip(
                           pose.last(),
                           vc,
                           last,
                           q,
                           eye,
                           w * (1.0 - (i - 1) / 7.0),
                           w * (1.0 - i / 7.0),
                           0.0F,
                           1.0F,
                           DeathShows.SOUL,
                           0.8F * (1.0F - (i - 1) / 7.0F) * b,
                           0.8F * (1.0F - i / 7.0F) * c
                        );
                     }

                     last = q;
                     b = c;
                  }

                  if (!(a < 0.02F)) {
                     pose.translate(is.x, is.y, is.z);
                     DeathShows.soul(
                        pose,
                        buffers,
                        this.on(Math.min(1.0, k + 0.03), 1.0F).subtract(from).subtract(is).add(0.0, 0.001, 0.001),
                        0.95F * Math.min(1.0F, t / 3.0F) * (eyes ? 1.0F - 0.72F * k * k : 1.0F),
                        a
                     );
                  }
               }
            }
         );
      }
   }

   private static void soulsCircle(final Fx f) {
      Show was = CIRCLES.remove(f.owner());
      if (was != null) {
         was.age = was.life;
      }

      final Entity of = entity(f.owner());
      final int n = Math.round(f.size());
      if (of != null && n > 0) {
         Show s = new Show(of.position(), f.life()) {
            public void tick() {
               this.at = of.position();
               if (!of.isAlive()) {
                  this.age = this.life;
               }
            }

            public void draw(PoseStack pose, MultiBufferSource buffers, Vec3 eye, float t, float k) {
               float pt = t - this.age;
               if (!DeathShows.eyesOf(of) && !DeathShows.SHADES.containsKey(of.getId())) {
                  Vec3 d = of.getPosition(pt).subtract(this.at);
                  double clock = f.more() + t;

                  for (int i = 0; i < n; i++) {
                     double w = clock * 0.115 + i * Math.PI * 2.0 / n;
                     double r = 0.92 + 0.1 * Math.sin(clock * 0.07 + i * 2.2);
                     double y = 1.25 + 0.42 * Math.sin(clock * 0.052 + i * 1.9);
                     pose.pushPose();
                     pose.translate(d.x + Math.cos(w) * r, d.y + y, d.z + Math.sin(w) * r);
                     DeathShows.soul(pose, buffers, new Vec3(-Math.sin(w), 0.25 * Math.cos(clock * 0.052 + i * 1.9), Math.cos(w)), 0.62F, 0.95F);
                     pose.popPose();
                  }
               }
            }
         };
         CIRCLES.put(f.owner(), s);
         Shows.add(s);
      }
   }

   private static void creeps(Vec3 at, int n) {
      for (int i = 0; i < n; i++) {
         double w = Shows.r().nextDouble() * (float) (Math.PI * 2);
         double q = 1.5 + 1.5 * Shows.r().nextDouble();
         Shows.puffs(at.add(Math.cos(w) * q, 0.15, Math.sin(w) * q), 1, 0.2, 0.004, i % 3 == 0 ? Souls.SMOKE.light() : Souls.SMOKE.dark(), 0.34F, 16);
         w = Shows.r().nextDouble() * (float) (Math.PI * 2);
         Glint.add(
            Shows.level(),
            2,
            at.x + Math.cos(w) * q,
            at.y + 0.1 + 0.3 * Shows.r().nextDouble(),
            at.z + Math.sin(w) * q,
            0.0,
            0.008,
            0.0,
            i % 2 == 0 ? 1446684 : 2893104,
            0.11F,
            16,
            0.0
         );
      }
   }

   private static void shade(Fx f) {
      if (f.size() > 0.0F) {
         SHADES.put(f.owner(), new DeathShows.Dusk(f.life()));
      } else {
         SHADES.remove(f.owner());
      }

      Entity of = entity(f.owner());
      if (of != null && eyesOf(of)) {
         creeps(f.a(), 14);
      } else {
         Shows.puffs(f.a().add(0.0, 1.0, 0.0), f.size() > 0.0F ? 16 : 12, 1.0, 0.03, Souls.SMOKE.dark(), 0.43F, 19);
      }
   }

   static boolean shade(Entity e) {
      return e != null && SHADES.containsKey(e.getId());
   }

   private static Function<Bone, Matrix4f> blows(float fast, float rise, float t, float lean, float ahead) {
      return b -> {
         String n = b.name;
         float wind = Math.min(1.25F, fast * 2.6F);
         float wave = Mth.sin(t * 0.55F + b.pivot.x * 0.6F + n.hashCode() % 7);
         if (n.equals("head")) {
            return Look.about(b.pivot, lean * 0.75F, 0.04F * Mth.sin(t * 0.2F), 0.05F * Mth.sin(t * 0.31F));
         } else if (n.equals("arm_l")) {
            return Look.about(b.pivot, 0.55F + ahead + 0.1F * wave, 0.0F, -0.22F - 0.12F * wind);
         } else if (n.equals("arm_r")) {
            float k = Math.min(1.0F, fast * 2.4F);
            return Look.about(b.pivot, 0.47F * (1.0F - k) + (lean - 0.62F) * k + 0.06F * wave, 0.0F, 0.3F + 0.1F * wind);
         } else if (n.startsWith("cloak")) {
            return Look.about(
               b.pivot,
               -0.12F - wind * 0.92F + rise * 0.6F + 0.08F * wave,
               0.0F,
               (n.endsWith("r") ? 1 : -1) * (0.1F + 0.14F * wind + 0.05F * Mth.sin(t * 0.43F))
            );
         } else {
            return n.startsWith("rag") ? Look.about(b.pivot, -0.1F - wind * 0.75F + 0.16F * wave, 0.0F, 0.1F * Mth.sin(t * 0.47F + b.pivot.z)) : null;
         }
      };
   }

   private static void wraith(
      PoseStack pose, MultiBufferSource buffers, float yaw, float fast, float rise, float t, float size, float alpha, boolean armed, int light
   ) {
      Mesh m = Mesh.get("darkscythe:shade");
      float lean = Math.min(0.95F, fast * 1.9F);
      float ahead = Math.min(1.5F, 0.35F + fast * 2.6F);
      pose.pushPose();
      pose.translate(0.0, 0.14 + 0.05 * Mth.sin(t * 0.33F), 0.0);
      pose.rotateDegrees(Axis.YP, 180.0F - yaw);
      pose.translate(0.0, 0.75, 0.0);
      pose.rotate(Axis.XP, -lean);
      pose.scale(size, size, size);
      pose.translate(-0.5, -0.75, -0.5);
      Function<Bone, Matrix4f> move = blows(fast, rise, t, lean, ahead);
      ghost(pose, buffers.getBuffer(RenderTypes.entityTranslucent(m.texture)), m, move, false, true, 16777215, 0.93F * alpha, light);
      if (m.glows && alpha > 0.5F) {
         ghost(pose, buffers.getBuffer(Glows.of(m.glow)), m, move, true, false, 16777215, 1.0F, 15728880);
         pose.pushPose();
         pose.translate(0.5, 1.85, 0.2);
         Draw.halo(pose, buffers, RED, 0.42F, 0.5F);
         pose.popPose();
      }

      if (armed) {
         Matrix4f hand = move.apply(m.bone("arm_r"));
         Vector3f at = hand.transformPosition(new Vector3f(14.5F, 6.5F, 8.0F));
         pose.translate(at.x / 16.0F, at.y / 16.0F, at.z / 16.0F);
         Vec3 d = new Vec3(0.26, 0.3 - 0.12 * Math.min(1.0, fast * 2.4), 1.0).normalize();
         Vec3 e = new Vec3(0.0, -1.0, 0.0);
         e = e.subtract(d.scale(e.dot(d))).normalize();
         pose.rotate(Axis.XP, lean);
         pose.rotate(blade(d, e));
         scythe(pose, buffers, 0.62F, -4.0F, light);
      }

      pose.popPose();
   }

   private static void shadow(Player p, DeathShows.Dusk d) {
      if (!eyesOf(p)) {
         final float yaw = p.yBodyRot;
         final float fast = d.fast;
         final float rise = d.rise;
         final float t0 = now(0.0F);
         Shows.add(
            new Show(p.position(), 7) {
               public void draw(PoseStack pose, MultiBufferSource buffers, Vec3 eye, float t, float k) {
                  Mesh m = Mesh.get("darkscythe:shade");
                  float lean = Math.min(0.95F, fast * 1.9F);
                  pose.translate(0.0, 0.14, 0.0);
                  pose.rotateDegrees(Axis.YP, 180.0F - yaw);
                  pose.translate(0.0, 0.75, 0.0);
                  pose.rotate(Axis.XP, -lean);
                  pose.scale(1.0F + 0.12F * k, 1.0F + 0.12F * k, 1.0F + 0.12F * k);
                  pose.translate(-0.5, -0.75, -0.5);
                  DeathShows.ghost(
                     pose,
                     buffers.getBuffer(Draw.veil(m.texture)),
                     m,
                     DeathShows.blows(fast, rise, t0, lean, 1.0F),
                     false,
                     false,
                     Draw.mix(8011848, 2102296, k),
                     0.3F * (1.0F - k),
                     DeathShows.light(this.at.add(0.0, 1.0, 0.0))
                  );
               }
            }
         );
      }
   }
   public static void body(net.minecraftforge.client.event.RenderPlayerEvent.Pre e) {
      DeathShows.Dusk d = SHADES.get(e.getEntity().getId());
      if (d != null) {
         Player p = e.getEntity();
         float pt = e.getPartialTick();
         float t = d.age + pt;
         if (!(t < 1.5F)) {
            e.setCanceled(true);
            wraith(
               e.getPoseStack(),
               e.getMultiBufferSource(),
               Mth.rotLerp(pt, p.yBodyRotO, p.yBodyRot),
               Mth.lerp(pt, d.fastO, d.fast),
               Mth.lerp(pt, d.riseO, d.rise),
               now(pt),
               0.75F + 0.25F * springs((t - 1.5) / 4.0),
               Mth.clamp((t - 1.0F) / 2.5F, 0.3F, 1.0F),
               true,
               e.getPackedLight()
            );
         }
      }
   }
   public static void hand(RenderHandEvent e) {
      LocalPlayer p = Minecraft.getInstance().player;
      DeathShows.Dusk d = p == null ? null : SHADES.get(p.getId());
      if (d != null) {
         e.setCanceled(true);
         if (e.getHand() == InteractionHand.MAIN_HAND) {
            Mesh m = Mesh.get("darkscythe:shade");
            PoseStack pose = e.getPoseStack();
            float t = d.age + e.getPartialTick();
            float in = springs(t / 6.0F);
            float clock = now(e.getPartialTick());
            float run = Mth.lerp(e.getPartialTick(), d.fastO, d.fast);

            for (int k = 1; k >= -1; k -= 2) {
               Bone b = m.bone(k > 0 ? "arm_r" : "arm_l");
               if (b != null) {
                  float sway = Mth.sin(clock * 0.42F + k * 1.3F) * (0.05F + 0.1F * run);
                  Matrix4f move = new Matrix4f()
                     .rotateY(k * (0.2F - 0.06F * run))
                     .rotateZ(k * 0.32F)
                     .rotateX(1.72F + sway - 0.9F * (1.0F - in))
                     .translate(-b.pivot.x, -b.pivot.y, -b.pivot.z);
                  pose.pushPose();
                  pose.translate(k * 0.42, -0.37 - 0.5 * (1.0F - in) + 0.02 * Mth.sin(clock * 0.3F + k), -0.1 - 0.12 * run);
                  pose.scale(0.62F, 0.62F, 0.62F);
                  VertexConsumer vc = e.getMultiBufferSource().getBuffer(RenderTypes.entityCutout(m.texture));
                  ghost(pose, vc, m, x -> x == b ? move : NOWHERE, false, true, 16777215, 1.0F, e.getPackedLight());
                  pose.popPose();
               }
            }
         }
      }
   }
   public static void gui(net.minecraftforge.client.event.RenderGuiEvent.Pre e) {
      float a = Mth.lerp(e.getPartialTick(), duskO, dusk);
      if (!(a <= 0.01F) && Minecraft.getInstance().options.getCameraType().isFirstPerson()) {
         int w = e.getWindow().getGuiScaledWidth();
         int h = e.getWindow().getGuiScaledHeight();
         int frame = Math.floorMod((int)(now(0.0F) / 3.0F), 3);
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
         RenderSystem.enableBlend();
         RenderSystem.blendFuncSeparate(SourceFactor.SRC_ALPHA, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ZERO);
         e.getGuiGraphics().setColor(1.0F, 1.0F, 1.0F, a);
         e.getGuiGraphics().blit(DUSK, 0, 0, w, h, 0.0F, frame * 90, 160, 90, 160, 270);
         e.getGuiGraphics().setColor(1.0F, 1.0F, 1.0F, 1.0F);
         RenderSystem.depthMask(true);
         RenderSystem.enableDepthTest();
      }
   }
   public static void fov(ComputeFovModifierEvent e) {
      if (shade(e.getPlayer())) {
         e.setNewFovModifier(Math.min(e.getNewFovModifier(), 1.22F));
      }
   }

   private static void arm(PoseStack pose, MultiBufferSource buffers, float size, float grip, int light) {
      Mesh m = Mesh.get("darkscythe:grasp");
      Matrix4f[] f = new Matrix4f[15];

      for (int i = 0; i < 4; i++) {
         Bone a = m.bone("f" + i + "0");
         Bone b = m.bone("f" + i + "1");
         Bone c = m.bone("f" + i + "2");
         if (a == null || b == null || c == null) {
            return;
         }

         float g = Mth.clamp(grip * 1.15F - 0.05F * i, -0.3F, 1.1F);
         f[i * 3] = Look.about(a.pivot, -1.05F * g, 0.0F, (i - 1.5F) * -0.07F * (1.0F - Math.max(0.0F, g)));
         f[i * 3 + 1] = new Matrix4f(f[i * 3]).mul(Look.about(b.pivot, -1.35F * g, 0.0F, 0.0F));
         f[i * 3 + 2] = new Matrix4f(f[i * 3 + 1]).mul(Look.about(c.pivot, -1.1F * g, 0.0F, 0.0F));
      }

      Bone t0 = m.bone("t0");
      Bone t1 = m.bone("t1");
      if (t0 != null && t1 != null) {
         f[12] = Look.about(t0.pivot, -0.55F * grip, 0.0F, -0.65F * grip);
         f[13] = new Matrix4f(f[12]).mul(Look.about(t1.pivot, 0.0F, 0.0F, -0.75F * grip));
         pose.pushPose();
         pose.scale(size, size, size);
         pose.translate(-0.5, 0.0, -0.5);
         ghost(
            pose,
            buffers.getBuffer(RenderTypes.entityCutout(m.texture)),
            m,
            bx -> bx.name.charAt(0) == 'f'
               ? f[(bx.name.charAt(1) - '0') * 3 + bx.name.charAt(2) - 48]
               : (bx.name.equals("t0") ? f[12] : (bx.name.equals("t1") ? f[13] : null)),
            false,
            true,
            16777215,
            1.0F,
            light
         );
         pose.popPose();
      }
   }

   private static void graves(Fx f) {
      Vec3 at = f.a();
      final double r = f.size();
      int life = f.life();
      int n = 15;
      final double[][] hand = new double[n][];

      for (int i = 0; i < n; i++) {
         double q = r * Math.sqrt((i + 0.6) / n) * 0.97;
         double a = i * 2.39996 + at.x * 3.1 + at.z * 1.7;
         Vec3 g = Cast.floor(Shows.level(), at.add(Math.cos(a) * q, 1.2, Math.sin(a) * q)).subtract(at);
         if (!(Math.abs(g.y) > 1.6)) {
            hand[i] = new double[]{
               g.x,
               g.y,
               g.z,
               a + (Math.PI / 2) + (Shows.r().nextDouble() - 0.5) * 1.6,
               0.85 + Shows.r().nextDouble() * 0.65,
               Shows.r().nextInt(5),
               Shows.r().nextDouble() * 6.28,
               light(at.add(g).add(0.0, 0.5, 0.0))
            };
         }
      }

      Shows.add(
         new Show(at.add(0.0, 0.03, 0.0), life) {
            public void tick() {
               for (double[] h : hand) {
                  if (h != null) {
                     if (this.age == (int)h[5] + 1) {
                        Shows.dust(this.at.add(h[0], h[1], h[2]), 0.5, 7);
                     }

                     if (this.age == this.life - 10) {
                        Shows.dust(this.at.add(h[0], h[1], h[2]), 0.4, 3);
                     }
                  }
               }

               if (this.age < this.life - 12 && this.age % 2 == 0) {
                  double a = Shows.r().nextDouble() * 6.283;
                  double q = Math.sqrt(Shows.r().nextDouble()) * r;
                  Glint.add(
                     Shows.level(),
                     3,
                     this.at.x + Math.cos(a) * q,
                     this.at.y + 0.1,
                     this.at.z + Math.sin(a) * q,
                     0.0,
                     0.05,
                     0.0,
                     DeathShows.RED,
                     0.06F,
                     16,
                     0.0
                  );
               }
            }

            public void draw(PoseStack pose, MultiBufferSource buffers, Vec3 eye, float t, float k) {
               float open = Draw.smooth(t / 6.0F);
               float shut = Draw.smooth((this.life - t) / 9.0F);
               Draw.flat(pose, buffers, DeathShows.CRACKS, r * 1.12 * (0.25 + 0.75 * open), 0.0F, 16777215, shut, false);
               pose.pushPose();
               pose.translate(0.0, 0.02, 0.0);
               Draw.flat(pose, buffers, Draw.HALO, r * 1.05, 0.0F, DeathShows.RED, 0.3F * open * shut, true);

               for (double[] h : hand) {
                  if (h != null) {
                     pose.pushPose();
                     pose.translate(h[0], h[1] + 0.01, h[2]);
                     Draw.flat(pose, buffers, DeathShows.HOLE, 0.46 * h[4], (float)h[6], 16777215, Draw.smooth((t - h[5]) / 3.0) * shut, false);
                     pose.popPose();
                  }
               }

               pose.popPose();

               for (double[] hx : hand) {
                  if (hx != null) {
                     double up = DeathShows.springs((t - hx[5]) / 7.0)
                        * Draw.smooth((this.life - 2 - t) / 8.0F)
                        * Draw.smooth((Math.hypot(hx[0] - eye.x, hx[2] - eye.z) - 1.3) / 1.7);
                     if (!(t < hx[5]) && !(up <= 0.02)) {
                        float s = (float)hx[4];
                        float grip = 0.45F + 0.5F * Mth.sin(t * 0.42F + (float)hx[6]);
                        pose.pushPose();
                        pose.translate(hx[0], hx[1] - 1.55 * s * (1.0 - up), hx[2]);
                        pose.rotate(Axis.YP, (float)hx[3]);
                        pose.rotate(Axis.XP, -0.1F + 0.2F * Mth.sin(t * 0.23F + (float)hx[6] * 2.0F));
                        pose.rotate(Axis.ZP, 0.16F * Mth.sin(t * 0.31F + (float)hx[6]));
                        DeathShows.arm(pose, buffers, s, grip, (int)hx[7]);
                        pose.popPose();
                     }
                  }
               }
            }
         }
      );
   }

   private static void grip(Fx f) {
      if (entity(f.owner()) instanceof LivingEntity e) {
         final float var8 = Math.max(0.5F, f.size());
         final float high = f.more();
         final float size = Mth.clamp(high * 0.58F, 0.7F, 2.4F);
         final double turn = Shows.r().nextDouble() * 6.0;
         final int n = var8 > 1.2 ? 6 : 4;
         Shows.dust(e.position(), var8, 8);
         Shows.add(new Show(e.position(), f.life()) {
            private int dead = -1;

            public void tick() {
               if (this.dead < 0 && !e.isAlive()) {
                  this.dead = this.age;
                  DeathShows.BURIED.put(e.getId(), 0);
                  Shows.dust(this.at, var8, 14);
               }

               if (this.dead >= 0 && this.age - this.dead > 20) {
                  this.age = this.life;
               }

               if (this.dead >= 0 && this.age % 3 == 0) {
                  Shows.dust(this.at, var8 * 0.8, 4);
               }

               if (!e.isRemoved()) {
                  this.at = new Vec3(e.getX(), this.at.y + (e.onGround() ? (e.getY() - this.at.y) * 0.5 : 0.0), e.getZ());
               }
            }

            public void draw(PoseStack pose, MultiBufferSource buffers, Vec3 eye, float t, float k) {
               float pt = t - this.age;
               double sink = this.dead < 0 ? 0.0 : DeathShows.sinks((double)(this.age - this.dead + pt)) * (high + 0.4);
               double up = DeathShows.springs((t - 0.5) / 5.0) * (this.dead < 0 ? Draw.smooth((this.life - t) / 7.0F) : 1.0F);
               Vec3 d = e.isRemoved() ? Vec3.ZERO : new Vec3(e.getPosition(pt).x - this.at.x, 0.0, e.getPosition(pt).z - this.at.z);
               int light = DeathShows.light(this.at.add(0.0, 0.5, 0.0));

               for (int i = 0; i < n; i++) {
                  double a = turn + (Math.PI * 2) * i / n;
                  double r = var8 * 0.5 + 0.3 * size;
                  pose.pushPose();
                  pose.translate(d.x + Math.cos(a) * r, 0.03, d.z + Math.sin(a) * r);
                  Draw.flat(pose, buffers, DeathShows.HOLE, 0.42 * size, (float)a, 16777215, (float)Math.min(1.0, up), false);
                  pose.translate(0.0, -1.5 * size * (1.0 - up) - sink, 0.0);
                  pose.rotate(Axis.YP, (float)((Math.PI / 2) - a));
                  pose.rotate(Axis.XP, -0.26F - 0.05F * Mth.sin(t * 0.8F + i * 2));
                  pose.rotate(Axis.ZP, (i % 2 == 0 ? 1 : -1) * 0.14F);
                  DeathShows.arm(pose, buffers, size * (i % 2 == 0 ? 1.0F : 0.86F), Draw.smooth((t - 3.0F) / 4.0F) * 0.82F, light);
                  pose.popPose();
               }
            }
         });
      }
   }

   private static double sinks(double t) {
      double u = Mth.clamp((t - 2.0) / 15.0, 0.0, 1.0);
      return u * u * (2.0 - u);
   }
   public static void sinks(Pre<?, ?> e) {
      Integer t = BURIED.get(e.getEntity().getId());
      if (t != null) {
         LivingEntity x = e.getEntity();
         e.getPoseStack().pushPose();
         e.getPoseStack().translate(0.0, -sinks(t.intValue() + e.getPartialTick()) * (x.getBbHeight() + 0.4), 0.0);
         dying = x.deathTime;
         x.deathTime = 0;
         sunk = x;
      }
   }
   public static void sank(Post<?, ?> e) {
      if (sunk == e.getEntity()) {
         e.getPoseStack().popPose();
         sunk.deathTime = dying;
         sunk = null;
      }
   }

   private static void hour(Fx f) {
      if (f.life() == 73) {
         tall(f);
      } else {
         Vec3 way = f.b().normalize();
         final Entity who = entity(f.owner());
         final double start = Math.atan2(way.z, way.x);
         final double r = f.size();
         final float face = (float)Math.atan2(-way.x, -way.z);
         int life = f.life();
         final int souls = Math.round(f.more());
         if (who != null && who == Minecraft.getInstance().getCameraEntity()) {
            hour = life - 6;
         }

         Shows.ring(f.a(), RED, r, 14);
         Shows.add(
            new Show(f.a().add(0.0, 0.07, 0.0), life) {
               public void tick() {
                  double h = Deeds.hand(this.age);
                  double was = Deeds.hand(this.age - 1);
                  double a = start + h * (float) (Math.PI * 2);
                  if (this.age <= 14) {
                     for (int i = 0; i < 4; i++) {
                        double w = Shows.r().nextDouble() * 6.283;
                        double q = r * (0.3 + 0.7 * Shows.r().nextDouble());
                        Glint.add(
                           Shows.level(),
                           3,
                           this.at.x + Math.cos(w) * q,
                           this.at.y + 0.1,
                           this.at.z + Math.sin(w) * q,
                           0.0,
                           0.06 + 0.06 * Shows.r().nextDouble(),
                           0.0,
                           DeathShows.RED,
                           0.08F,
                           18,
                           0.0
                        );
                     }
                  }

                  if (h > was) {
                     for (int i = 0; i < 10; i++) {
                        double w = a + Shows.r().nextDouble() * 0.45;
                        double q = r * (0.45 + 0.55 * Shows.r().nextDouble());
                        Glint.add(
                           Shows.level(),
                           i % 3 == 0 ? 1 : 3,
                           this.at.x + Math.cos(w) * q,
                           this.at.y + 0.5 + Shows.r().nextDouble() * 0.8,
                           this.at.z + Math.sin(w) * q,
                           -Math.sin(w) * 0.35,
                           0.05,
                           Math.cos(w) * 0.35,
                           i % 3 == 0 ? 6118766 : (i % 2 == 0 ? DeathShows.RED : DeathShows.PALE),
                           0.09F,
                           12,
                           0.02
                        );
                     }

                     Vec3 tip = this.at.add(Math.cos(a + 0.3) * r * 0.9, 0.0, Math.sin(a + 0.3) * r * 0.9);
                     Shows.dust(tip, 0.8, 6);
                     Shows.shakes(0.25);
                  }
               }

               public void draw(PoseStack pose, MultiBufferSource buffers, Vec3 eye, float t, float k) {
                  float open = Draw.smooth(t / 9.0F);
                  float shut = Draw.smooth((this.life - t) / 9.0F);
                  float beat = 0.85F + 0.15F * Mth.sin(t * 0.5F);
                  double h = Deeds.hand(t);
                  double a = start + h * (float) (Math.PI * 2);
                  Draw.flat(pose, buffers, DeathShows.DIAL_FLOOR, r * (0.4 + 0.62 * open), face, 1050122, 0.92F * open * shut, false);
                  pose.translate(0.0, 0.02, 0.0);
                  Draw.flat(pose, buffers, DeathShows.DIAL, r * (0.4 + 0.62 * open), face, DeathShows.RED, open * shut, false);
                  pose.translate(0.0, 0.01, 0.0);
                  Draw.flat(pose, buffers, DeathShows.DIAL, r * (0.4 + 0.62 * open), face, DeathShows.RED, 0.45F * open * shut * beat, true);
                  if (t > 32.0F) {
                     Draw.flat(pose, buffers, DeathShows.DIAL, r * (0.4 + 0.62 * open), face, DeathShows.PALE, 0.7F * open * shut, true);
                  }

                  for (int i = 0; i < 12; i++) {
                     double lit = h * 12.0 - i;
                     if (!(lit <= 0.0)) {
                        double w = start + i * Math.PI / 6.0;
                        float on = Math.min(1.0F, (float)lit * 2.0F) * shut;
                        pose.pushPose();
                        pose.translate(Math.cos(w) * r * 0.945, 0.0, Math.sin(w) * r * 0.945);
                        pose.rotate(Axis.YP, (float)Math.atan2(eye.x - Math.cos(w) * r, eye.z - Math.sin(w) * r));
                        DeathShows.fire(pose, buffers, 0.46, 1.6 * on, (int)(t / 2.0F) + i * 2, on);
                        pose.popPose();
                     }
                  }

                  boolean eyes = who != null && DeathShows.eyesOf(who);

                  for (int ix = 0; t < 12.0F && ix < souls; ix++) {
                     float u = t / 12.0F;
                     float e = u * u * (3.0F - 2.0F * u);
                     double w = start + t * 0.34 + ix * Math.PI * 2.0 / souls;
                     double q = (eyes ? 1.7 : 0.95) + (eyes ? 0.6 : 1.3) * Math.sin(Math.PI * e);
                     double y = 1.2 + 4.6 * e;
                     pose.pushPose();
                     pose.translate(Math.cos(w) * q, y, Math.sin(w) * q);
                     DeathShows.soul(
                        pose,
                        buffers,
                        new Vec3(-Math.sin(w), 0.35 + 1.6 * e * (1.0F - e) * 4.0, Math.cos(w)),
                        0.8F * (1.0F - 0.6F * Draw.smooth((t - 8.0F) / 4.0F)),
                        Math.min(1.0F, t / 2.0F) * (1.0F - Draw.smooth((t - 9.0F) / 3.0F))
                     );
                     pose.popPose();
                  }

                  float come = Draw.smooth((t - 1.0F) / 10.0F);
                  float go = Draw.smooth((this.life - 1 - t) / 8.0F);
                  float there = come * go;
                  if (!(there <= 0.02F)) {
                     if (!eyes) {
                        DeathShows.giant(pose, buffers, a, t, come, go);
                     }

                     DeathShows.reaps(pose, buffers, a, t, come, there, Deeds.hand(t) - Deeds.hand(t - 1.0F), r, eyes);
                  }
               }
            }
         );
      }
   }

   private static void tall(Fx f) {
      Vec3 way = f.b().normalize();
      Entity who = entity(f.owner());
      final double r = f.size();
      final double first = Math.atan2(way.z, way.x) + 2.0;
      final float face = (float)Math.atan2(-way.x, -way.z);
      int life = f.life();
      final int souls = Math.round(f.more());
      Entity eyes = Minecraft.getInstance().getCameraEntity();
      if (who != null && eyes != null && eyes.getVehicle() == who) {
         hour = life - 10;
      }

      Shows.ring(f.a(), RED, r, 18);
      Shows.add(
         new Show(f.a().add(0.0, 0.08, 0.0), life) {
            private double gone(double t) {
               return Mth.clamp((t - 38.0) / 14.0, 0.0, 1.0);
            }

            public void tick() {
               double h = this.gone(this.age);
               double a = first - h * (float) (Math.PI * 2);
               if (this.age <= 38) {
                  for (int i = 0; i < 5; i++) {
                     double w = Shows.r().nextDouble() * 6.283;
                     double q = r * (0.3 + 0.7 * Shows.r().nextDouble());
                     Glint.add(
                        Shows.level(),
                        3,
                        this.at.x + Math.cos(w) * q,
                        this.at.y + 0.1,
                        this.at.z + Math.sin(w) * q,
                        0.0,
                        0.08 + 0.1 * Shows.r().nextDouble(),
                        0.0,
                        DeathShows.RED,
                        0.1F,
                        22,
                        0.0
                     );
                  }
               }

               if (!(h <= 0.0) && !(this.gone(this.age - 1) >= 1.0)) {
                  for (int i = 0; i < 16; i++) {
                     double w = a + Shows.r().nextDouble() * 0.5;
                     double q = r * (0.35 + 0.65 * Shows.r().nextDouble());
                     Glint.add(
                        Shows.level(),
                        i % 3 == 0 ? 1 : 3,
                        this.at.x + Math.cos(w) * q,
                        this.at.y + 0.6 + Shows.r().nextDouble() * 1.4,
                        this.at.z + Math.sin(w) * q,
                        Math.sin(w) * 0.5,
                        0.07,
                        -Math.cos(w) * 0.5,
                        i % 3 == 0 ? 6118766 : (i % 2 == 0 ? DeathShows.RED : DeathShows.PALE),
                        0.12F,
                        14,
                        0.02
                     );
                  }

                  Shows.shakes(0.4);
               }
            }

            public void draw(PoseStack pose, MultiBufferSource buffers, Vec3 eye, float t, float k) {
               float open = Draw.smooth(t / 14.0F);
               float shut = Draw.smooth((this.life - t) / 12.0F);
               float beat = 0.85F + 0.15F * Mth.sin(t * 0.4F);
               double h = this.gone(t);
               Draw.flat(pose, buffers, DeathShows.DIAL_FLOOR, r * (0.4 + 0.62 * open), face, 1050122, 0.92F * open * shut, false);
               pose.translate(0.0, 0.02, 0.0);
               Draw.flat(pose, buffers, DeathShows.DIAL, r * (0.4 + 0.62 * open), face, DeathShows.RED, open * shut, false);
               pose.translate(0.0, 0.01, 0.0);
               Draw.flat(pose, buffers, DeathShows.DIAL, r * (0.4 + 0.62 * open), face, DeathShows.RED, 0.45F * open * shut * beat, true);
               if (h >= 1.0) {
                  Draw.flat(pose, buffers, DeathShows.DIAL, r * (0.4 + 0.62 * open), face, DeathShows.PALE, 0.7F * open * shut, true);
               }

               for (int i = 0; i < 12; i++) {
                  double lit = h * 12.0 - i;
                  if (!(lit <= 0.0)) {
                     double w = first - i * Math.PI / 6.0;
                     float on = Math.min(1.0F, (float)lit * 2.0F) * shut;
                     pose.pushPose();
                     pose.translate(Math.cos(w) * r * 0.945, 0.0, Math.sin(w) * r * 0.945);
                     pose.rotate(Axis.YP, (float)Math.atan2(eye.x - Math.cos(w) * r, eye.z - Math.sin(w) * r));
                     DeathShows.fire(pose, buffers, 0.7, 2.6 * on, (int)(t / 2.0F) + i * 2, on);
                     pose.popPose();
                  }
               }

               for (int ix = 0; t > 5.0F && t < 33.0F && ix < souls; ix++) {
                  float u = Mth.clamp((t - 5.0F - ix * 1.6F) / 18.0F, 0.0F, 1.0F);
                  float e = u * u * (3.0F - 2.0F * u);
                  if (!(u <= 0.0F) && !(u >= 1.0F)) {
                     double w = t * 0.3 + ix * Math.PI * 2.0 / souls;
                     double q = 2.6 * (1.0 - 0.75 * e);
                     pose.pushPose();
                     pose.translate(Math.cos(w) * q, 8.6 + 6.5 * e, Math.sin(w) * q);
                     DeathShows.soul(
                        pose, buffers, new Vec3(-Math.sin(w), 0.5 + 1.8 * e, Math.cos(w)), 1.5F, Math.min(1.0F, u * 6.0F) * Math.min(1.0F, (1.0F - u) * 5.0F)
                     );
                     pose.popPose();
                  }
               }
            }
         }
      );
   }

   private static void reaps(PoseStack pose, MultiBufferSource buffers, double a, float t, float come, float there, double fast, double r, boolean low) {
      double w = a - 0.2;
      double down = Draw.smooth((t - 5.0F) / 8.0F);
      double lift = low ? 0.42 - 3.2 * (1.0 - down) + 0.75 * Math.min(1.0, fast * 14.0) : 0.95 + 5.5 * (1.0 - down);
      double off = low ? 2.4 : 0.0;
      double tip = low ? 0.0 : (1.0 - down) * 1.15;
      Vec3 out = new Vec3(Math.cos(w) * Math.cos(tip), Math.sin(tip), Math.sin(w) * Math.cos(tip));
      Vec3 way = new Vec3(-Math.sin(w), 0.0, Math.cos(w));
      Mesh m = Mesh.get("darkscythe:weapon");
      if (fast > 0.004) {
         double arc = 2.1;
         double mid = a + 0.12 - arc / 2.0;
         float s = (float)Math.min(1.0, fast * 14.0);
         Vec3 f = new Vec3(Math.cos(mid), 0.0, Math.sin(mid));
         Vec3 side = new Vec3(-Math.sin(mid), 0.0, Math.cos(mid));
         pose.pushPose();
         pose.translate(0.0, 0.9, 0.0);
         Draw.crescent(pose.last(), buffers.getBuffer(Draw.veil(Draw.TRAIL)), f, side, r * 1.02, arc, 1.0F, DARK, 0.9F * s);
         VertexConsumer vc = buffers.getBuffer(Draw.light(Draw.TRAIL));
         Draw.crescent(pose.last(), vc, f, side, r * 1.0, arc, 1.0F, RED, s);
         Draw.crescent(pose.last(), vc, f, side, r * 0.8, arc * 0.85, 1.0F, RED, 0.6F * s);
         Draw.crescent(pose.last(), vc, f, side, r * 1.01, arc * 0.8, 1.0F, PALE, 0.8F * s);
         Vec3 up = new Vec3(0.0, 1.0, 0.0);
         int parts = 14;

         for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < parts; i++) {
               double q = a + 0.12 - arc * i / parts;
               double z = q - arc / parts;
               Vec3 u = new Vec3(Math.cos(q), 0.0, Math.sin(q));
               Vec3 v = new Vec3(Math.cos(z), 0.0, Math.sin(z));
               float strong = (float)Math.min(1.0, fast * 24.0);
               float k = strong * (1.0F - (float)i / parts) * Math.min(1.0F, i / 2.0F);
               float l = strong * (1.0F - (i + 1.0F) / parts) * Math.min(1.0F, (i + 1) / 2.0F);
               vc = buffers.getBuffer(pass == 0 ? Draw.veil(Draw.TRAIL) : Draw.light(Draw.TRAIL));
               DeathShows.Edge.rim(pose, vc, u, v, up, r * 0.97, pass == 0 ? 1.9 : 1.6, pass == 0 ? DARK : RED, k, l);
               if (pass == 1) {
                  DeathShows.Edge.rim(pose, vc, u, v, up, r * 0.97, 0.5, PALE, k, l);
               }
            }
         }

         pose.popPose();
      }

      pose.pushPose();
      pose.translate(out.x * off, lift - 0.07, out.z * off);
      pose.rotate(blade(out, way));
      float size = (float)((r - off) / 57.0 * 16.0 * 0.97);
      pose.scale(size, size, size);
      pose.translate(-0.5, 1.5, -0.5);
      ghost(pose, buffers.getBuffer(Draw.veil(m.texture)), m, null, false, false, 16770784, 0.92F * there, 15728880);
      if (m.glows) {
         ghost(pose, buffers.getBuffer(Glows.of(m.glow)), m, null, true, false, 16777215, there, 15728880);
      }

      pose.popPose();
   }

   private static void giant(PoseStack pose, MultiBufferSource buffers, double a, float t, float come, float go) {
      Mesh m = Mesh.get("darkscythe:shade");
      float size = 4.1F;
      float lean = 0.42F * Draw.smooth((t - 6.0F) / 7.0F);
      float reach = 0.7F + 1.2F * (1.0F - Draw.smooth((t - 5.0F) / 8.0F));
      pose.pushPose();
      pose.translate(0.0, -1.3 - 6.0 * (1.0F - come) - 5.0 * (1.0F - go), 0.0);
      pose.rotate(Axis.YP, (float)Math.atan2(-Math.cos(a), -Math.sin(a)));
      pose.rotate(Axis.XP, -lean);
      pose.scale(size, size, size);
      pose.translate(-0.5, 0.0, -0.5);
      Function<Bone, Matrix4f> move = b -> {
         String n = b.name;
         float wave = Mth.sin(t * 0.22F + b.pivot.x * 0.7F + n.hashCode() % 7);
         if (n.equals("head")) {
            return Look.about(b.pivot, lean * 0.55F, 0.0F, 0.05F * Mth.sin(t * 0.13F));
         } else if (n.equals("arm_r")) {
            return Look.about(b.pivot, reach + lean, 0.3F, 0.0F);
         } else if (n.equals("arm_l")) {
            return Look.about(b.pivot, reach + lean - 0.14F, -0.36F, 0.0F);
         } else if (n.startsWith("cloak")) {
            return Look.about(b.pivot, -0.2F - 0.1F * wave, 0.0F, (n.endsWith("r") ? 1 : -1) * 0.16F);
         } else {
            return n.startsWith("rag") ? Look.about(b.pivot, -0.12F + 0.14F * wave, 0.0F, 0.0F) : null;
         }
      };
      float there = come * go;
      ghost(pose, buffers.getBuffer(Draw.veil(m.texture)), m, move, false, false, 15783130, 0.74F * there, 15728880);
      if (m.glows) {
         ghost(pose, buffers.getBuffer(Glows.of(m.glow)), m, move, true, false, 16777215, there, 15728880);
      }

      pose.popPose();
   }
   public static void tick(ClientTickEvent e) {
      Minecraft mc = Minecraft.getInstance();
      if (e.phase == Phase.END && !mc.isPaused()) {
         if (mc.level != level) {
            level = mc.level;
            AWAY.clear();
            EDGES.clear();
            WEAK.clear();
            CIRCLES.clear();
            SHADES.clear();
            BURIED.clear();
            hour = 0;
            dusk = duskO = 0;
         }

         if (level != null && mc.player != null) {
            AWAY.clear();

            for (Entity x : level.entitiesForRendering()) {
               if (x instanceof Shot s && s.kind() == Throw.SCYTHE && s.getOwner() != null) {
                  AWAY.add(s.getOwner().getId());
               }
            }

            EDGES.values().removeIf(DeathShows.Edge::tick);
            skulls(mc.player);
            SHADES.entrySet()
               .removeIf(
                  sx -> {
                     if (level.getEntity((Integer)sx.getKey()) instanceof Player p
                        && p.isAlive()
                        && ((DeathShows.Dusk)sx.getValue()).age <= ((DeathShows.Dusk)sx.getValue()).life + 10) {
                        ((DeathShows.Dusk)sx.getValue()).tick(p);
                        return false;
                     } else {
                        return true;
                     }
                  }
               );
            BURIED.entrySet().removeIf(b -> {
               b.setValue(b.getValue() + 1);
               return b.getValue() > 40 || level.getEntity(b.getKey()) == null;
            });
            duskO = dusk;
            if (hour > 0) {
               hour--;
            }

            dusk = dusk + ((shade(mc.player) ? 1.0F : (hour > 0 ? 0.7F : 0.0F)) - dusk) * 0.35F;
            if (dusk < 0.01F) {
               dusk = 0.0F;
            }
         }
      }
   }
   public static void level(RenderLevelStageEvent e) {
      if (e.getStage() == Stage.AFTER_ENTITIES && level != null && (!AWAY.isEmpty() || !EDGES.isEmpty() || !WEAK.isEmpty())) {
         BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
         Vec3 eye = e.getCamera().getPosition();
         PoseStack pose = e.getPoseStack();
         float pt = e.getPartialTick();
         if (!AWAY.isEmpty()) {
            for (Entity x : level.entitiesForRendering()) {
               if (x instanceof Shot s && s.kind() == Throw.SCYTHE) {
                  Vec3 at = s.getPosition(pt).add(0.0, s.getBbHeight() / 2.0F, 0.0);
                  pose.pushPose();
                  pose.translate(at.x - eye.x, at.y - eye.y, at.z - eye.z);
                  flying(s, pose, buffers, pt);
                  pose.popPose();
               }
            }
         }

         for (DeathShows.Edge g : EDGES.values()) {
            pose.pushPose();
            pose.translate(g.chest.x - eye.x, g.chest.y - eye.y, g.chest.z - eye.z);
            g.draw(pose, buffers, pt);
            pose.popPose();
         }

         WEAK.forEach((id, n) -> {
            if (level.getEntity(id) instanceof LivingEntity xx && xx.isAlive()) {
               skull(xx, n[0] + pt, pose, buffers, eye, pt);
            }
         });
         buffers.endBatch();
      }
   }

   private static final class Dusk {
      final int life;
      int age;
      float fast;
      float fastO;
      float rise;
      float riseO;

      Dusk(int life) {
         this.life = life;
      }

      void tick(Player p) {
         this.age++;
         this.fastO = this.fast;
         this.riseO = this.rise;
         Vec3 v = new Vec3(p.getX() - p.xo, p.getY() - p.yo, p.getZ() - p.zo);
         this.fast = this.fast + ((float)Math.min(0.8, v.horizontalDistance()) - this.fast) * 0.35F;
         this.rise = this.rise + ((float)Mth.clamp(v.y, -0.6, 0.6) - this.rise) * 0.3F;
         Vec3 at = p.position();
         if (DeathShows.eyesOf(p)) {
            DeathShows.creeps(at, 2);
         } else {
            Shows.puffs(at.add(0.0, 0.5, 0.0), 3, 0.7, 0.01, Souls.SMOKE.dark(), 0.38F, 14);
            Shows.puffs(at.add(0.0, 1.3, 0.0), 1, 0.6, 0.02, Souls.SMOKE.light(), 0.26F, 12);

            for (int i = 0; i < 2; i++) {
               Glint.add(
                  Shows.level(),
                  2,
                  at.x + (Shows.r().nextDouble() - 0.5) * 1.1,
                  at.y + 0.4 + Shows.r().nextDouble() * 1.4,
                  at.z + (Shows.r().nextDouble() - 0.5) * 1.1,
                  -v.x * 0.15,
                  0.01,
                  -v.z * 0.15,
                  i == 0 ? 1446684 : 2893104,
                  0.13F,
                  16,
                  0.0
               );
            }

            if (Shows.r().nextInt(3) == 0) {
               Glint.add(
                  Shows.level(),
                  3,
                  at.x,
                  at.y + 1.5,
                  at.z,
                  (Shows.r().nextDouble() - 0.5) * 0.06,
                  0.03,
                  (Shows.r().nextDouble() - 0.5) * 0.06,
                  DeathShows.RED,
                  0.06F,
                  14,
                  0.0
               );
            }

            if (this.fast > 0.12 && this.age % 2 == 0) {
               DeathShows.shadow(p, this);
            }
         }
      }
   }

   private static final class Edge {
      final List<Vec3> way = new ArrayList<>();
      final List<Integer> when = new ArrayList<>();
      Vec3 chest = Vec3.ZERO;
      double r = 3.4;
      int full;
      int clock;

      void full(double r) {
         this.r = r;
         this.full = 12;
      }

      void at(Vec3 chest, Vec3 tip) {
         if (!this.when.isEmpty() && this.clock - this.when.get(this.when.size() - 1) > 2) {
            this.way.clear();
            this.when.clear();
         }

         this.chest = chest;
         this.way.add(tip.subtract(chest).normalize());
         this.when.add(this.clock);
      }

      boolean tick() {
         this.clock++;
         if (this.full > 0) {
            this.full--;
         }

         while (!this.when.isEmpty() && this.clock - this.when.get(0) > 9) {
            this.when.remove(0);
            this.way.remove(0);
         }

         return this.full <= 0 && this.when.isEmpty();
      }

      void draw(PoseStack pose, MultiBufferSource buffers, float pt) {
         if (this.full > 0 && this.way.size() >= 2) {
            Vec3 n = Vec3.ZERO;

            for (int i = 1; i < this.way.size(); i++) {
               n = n.add(this.way.get(i - 1).cross(this.way.get(i)));
            }

            if (!(n.lengthSqr() < 1.0E-5)) {
               n = n.normalize();
               int parts = 6;

               for (int pass = 0; pass < 2; pass++) {
                  VertexConsumer vc = buffers.getBuffer(pass == 0 ? Draw.veil(Draw.TRAIL) : Draw.light(Draw.TRAIL));

                  for (int i = 1; i < this.way.size(); i++) {
                     Vec3 a = this.way.get(i - 1);
                     Vec3 b = this.way.get(i);
                     Vec3 was = a;
                     float ta = this.clock + pt - this.when.get(i - 1).intValue();
                     float tb = this.clock + pt - this.when.get(i).intValue();

                     for (int j = 1; j <= parts; j++) {
                        Vec3 is = a.lerp(b, (double)j / parts).normalize();
                        float k = strong((float)DeathShows.mix((double)(j - 1) / parts, (double)ta, (double)tb));
                        float l = strong((float)DeathShows.mix((double)j / parts, (double)ta, (double)tb));
                        if (pass == 0) {
                           band(pose, vc, was, is, this.r * 0.5, this.r * 1.02, DeathShows.DARK, k * 0.8F, l * 0.8F);
                           rim(pose, vc, was, is, n, this.r, 0.4, DeathShows.DARK, k * 0.9F, l * 0.9F);
                        } else {
                           band(pose, vc, was, is, this.r * 0.58, this.r, DeathShows.RED, k, l);
                           band(pose, vc, was, is, this.r * 0.9, this.r * 1.01, DeathShows.PALE, k * 0.8F, l * 0.8F);
                           rim(pose, vc, was, is, n, this.r, 0.3, DeathShows.RED, k, l);
                           rim(pose, vc, was, is, n, this.r, 0.11, DeathShows.PALE, k, l);
                        }

                        was = is;
                     }
                  }
               }
            }
         }
      }

      private static float strong(float age) {
         return Mth.clamp(1.15F - age / 5.2F, 0.0F, 1.0F);
      }

      private static void band(PoseStack pose, VertexConsumer vc, Vec3 a, Vec3 b, double in, double out, int rgb, float k, float l) {
         Draw.point(pose.last(), vc, a.x * out, a.y * out, a.z * out, 0.5F, 0.5F, rgb, k);
         Draw.point(pose.last(), vc, b.x * out, b.y * out, b.z * out, 0.5F, 0.5F, rgb, l);
         Draw.point(pose.last(), vc, b.x * in, b.y * in, b.z * in, 0.02F, 0.5F, rgb, l);
         Draw.point(pose.last(), vc, a.x * in, a.y * in, a.z * in, 0.02F, 0.5F, rgb, k);
      }

      private static void rim(PoseStack pose, VertexConsumer vc, Vec3 a, Vec3 b, Vec3 n, double r, double high, int rgb, float k, float l) {
         Vec3 u = n.scale(high * (0.25 + 0.75 * k));
         Vec3 w = n.scale(high * (0.25 + 0.75 * l));
         Vec3 p = a.scale(r);
         Vec3 q = b.scale(r);
         Draw.point(pose.last(), vc, p.x + u.x, p.y + u.y, p.z + u.z, 0.0F, 0.5F, rgb, k);
         Draw.point(pose.last(), vc, q.x + w.x, q.y + w.y, q.z + w.z, 0.0F, 0.5F, rgb, l);
         Draw.point(pose.last(), vc, q.x - w.x, q.y - w.y, q.z - w.z, 1.0F, 0.5F, rgb, l);
         Draw.point(pose.last(), vc, p.x - u.x, p.y - u.y, p.z - u.z, 1.0F, 0.5F, rgb, k);
      }
   }
}
