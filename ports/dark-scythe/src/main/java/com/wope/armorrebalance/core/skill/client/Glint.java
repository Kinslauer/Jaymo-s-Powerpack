package com.wope.armorrebalance.core.skill.client;

import com.wope.armorrebalance.core.skill.Look;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

public final class Glint extends TextureSheetParticle {
   private static final int[] FIRST = new int[]{0, 8, 11, 13, 16, 18, 20, 22};
   private static final int[] MANY = new int[]{8, 3, 2, 3, 2, 2, 2, 3};
   private static final int COUNT = 25;
   private static SpriteSet sprites;
   private final int kind;
   private final float size;
   private final float spin;
   private final int last;

   private Glint(ClientLevel l, int kind, double x, double y, double z, double vx, double vy, double vz, int rgb, float size, int life, double gravity) {
      super(l, x, y, z);
      this.kind = kind;
      this.xd = vx;
      this.yd = vy;
      this.zd = vz;
      this.friction = gravity > 0.0 ? 0.97F : (kind == 7 ? 0.9F : 0.94F);
      this.gravity = (float)gravity;
      this.hasPhysics = gravity > 0.0;
      this.lifetime = Math.max(2, life + this.random.nextInt(Math.max(1, life / 3)));
      this.last = kind == 0 ? 6 : this.lifetime / 2;
      this.size = this.quadSize = size * (0.8F + this.random.nextFloat() * 0.4F);
      this.setColor((rgb >> 16 & 0xFF) / 255.0F, (rgb >> 8 & 0xFF) / 255.0F, (rgb & 0xFF) / 255.0F);
      boolean turns = kind >= 1 && kind < 5;
      this.roll = this.oRoll = turns ? this.random.nextFloat() * 6.28F : 0.0F;
      this.spin = turns ? (this.random.nextFloat() - 0.5F) * (kind < 3 && gravity > 0.0 ? 0.7F : 0.25F) : 0.0F;
      if (sprites != null) {
         this.setSprite(sprites.get(FIRST[kind] + this.random.nextInt(MANY[kind]), 24));
      }

      if (kind == 7) {
         this.alpha = 0.55F;
      }
   }

   public void tick() {
      super.tick();
      this.oRoll = this.roll;
      if (!this.onGround) {
         this.roll = this.roll + this.spin;
      }

      if (this.kind == 2) {
         this.xd = this.xd + Math.sin(this.age * 0.4 + this.size * 90.0F) * 0.004;
         this.zd = this.zd + Math.cos(this.age * 0.4 + this.size * 90.0F) * 0.004;
      }

      float left = (float)(this.lifetime - this.age) / this.last;
      if (this.kind == 7) {
         this.quadSize = this.size * (1.0F + this.age * 0.05F);
         this.alpha = 0.55F * Math.min(1.0F, left);
      } else {
         this.quadSize = this.size * Math.max(0.0F, Math.min(1.0F, left));
      }
   }

   public float getQuadSize(float pt) {
      double d = Minecraft.getInstance()
         .gameRenderer
         .getMainCamera()
         .getPosition()
         .distanceTo(new Vec3(Mth.lerp(pt, this.xo, this.x), Mth.lerp(pt, this.yo, this.y), Mth.lerp(pt, this.zo, this.z)));
      return d > 1.7 ? this.quadSize : this.quadSize * (float)Mth.clamp((d - 0.5) / 1.2, 0.0, 1.0);
   }

   public ParticleRenderType getRenderType() {
      return this.kind == 7 ? ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT : ParticleRenderType.PARTICLE_SHEET_OPAQUE;
   }

   protected int getLightColor(float pt) {
      return this.kind == 7 ? super.getLightColor(pt) : 15728880;
   }

   static ParticleProvider<SimpleParticleType> of(SpriteSet s) {
      sprites = s;
      return (t, l, x, y, z, vx, vy, vz) -> new Glint(l, 5, x, y, z, vx, vy, vz, 16777215, 0.06F, 14, 0.0);
   }

   public static void add(ClientLevel l, int kind, double x, double y, double z, double vx, double vy, double vz, int rgb, float size, int life, double gravity) {
      Minecraft mc = Minecraft.getInstance();
      if (l != null && sprites != null && !(mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(x, y, z) > 4096.0)) {
         int few = ((ParticleStatus)mc.options.particles().get()).getId();
         if (few <= 0 || l.getRandom().nextInt(few == 1 ? 2 : 6) == 0) {
            mc.particleEngine.add(new Glint(l, Math.max(0, Math.min(7, kind)), x, y, z, vx, vy, vz, rgb, size, life, gravity));
         }
      }
   }

   public static void add(ClientLevel l, int kind, Vec3 at, Vec3 v, int rgb, float size, int life, double gravity) {
      add(l, kind, at.x, at.y, at.z, v.x, v.y, v.z, rgb, size, life, gravity);
   }

   public static int colour(Look k, RandomSource r) {
      int n = r.nextInt(5);
      return n < 2 ? k.main() : (n < 4 ? k.light() : Draw.mix(k.main(), k.dark(), 0.35));
   }
}
