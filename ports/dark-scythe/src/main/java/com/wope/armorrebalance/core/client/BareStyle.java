package com.wope.armorrebalance.core.client;

import com.wope.armorrebalance.core.Moveset;
import net.minecraft.util.Mth;

final class BareStyle extends Style {
   BareStyle() {
      this.tone = 1.35F;
      this.all(
         new Pose()
            .hand(6.6, 12.9, -1.4)
            .elbow(0.45, -0.2, 0.85)
            .free(-6.6, 12.9, -1.4)
            .elbow2(-0.45, -0.2, 0.85)
            .trunk(0.02, 0.0, 0.0)
            .feet(0.4, 0.0, 0.5, 0.4, 0.0, -0.5)
      );
      this.ready
         .trunk(0.16, -0.42, 0.0)
         .hand(3.4, 21.6, -6.4)
         .elbow(0.7, -0.7, 0.2)
         .free(-3.4, 21.8, -9.6)
         .elbow2(-0.6, -0.8, 0.1)
         .hips(0.42)
         .feet(0.9, 0.0, -3.0, 0.9, 0.0, 3.2)
         .lift(-1.3)
         .nod(0.05);
      this.run.trunk(0.3, 0.0, 0.0).hand(6.2, 17.2, -1.6).elbow(0.5, -0.25, 0.9).free(-6.2, 17.2, -1.6).elbow2(-0.5, -0.25, 0.9);
      this.air.trunk(0.1, 0.1, 0.0).hand(8.8, 17.6, -2.6).free(-8.8, 17.4, -3.0).feet(0.5, 4.4, 3.0, 0.6, 1.4, -2.8).hang(1.0);
      this.fall.set(this.air).trunk(0.16, 0.0, 0.0).hand(10.2, 20.8, -2.0).free(-10.4, 21.4, -2.2).feet(1.2, 3.6, 2.4, 1.6, 1.8, -2.2);
      this.low
         .trunk(0.4, -0.1, 0.0)
         .hand(6.4, 12.4, -5.6)
         .elbow(0.6, 0.1, 0.8)
         .free(-6.2, 12.8, -6.0)
         .elbow2(-0.6, 0.1, 0.8)
         .feet(1.0, 0.0, -3.8, 1.0, 0.0, 3.6)
         .lift(-3.2);
      this.block.set(this.ready);
      this.charge.set(this.ready);
      this.view.hand(9.8, -10.8, -14.2).free(-8.0, -14.5, -11.5);
      this.viewReady.set(this.view).hand(6.8, -9.0, -12.8).free(-5.6, -8.2, -15.4).seen();
      this.viewRun.set(this.view).hand(9.6, -11.2, -13.4).free(-9.6, -11.8, -13.4);
      this.viewAir.set(this.view).hand(10.4, -9.6, -13.6).free(-10.4, -10.2, -13.6);
      this.viewBlock.set(this.viewReady);
      this.viewCharge.set(this.viewReady);
      Act jab = this.act(6.0, this.ready)
         .key(0.7, p -> p.trunk(0.12, -0.28, 0.0).free(-3.6, 21.6, -7.4))
         .eye(p -> p.set(this.viewReady).free(-6.2, -8.8, -13.0))
         .key(2.0, p -> p.trunk(0.24, -0.88, 0.03).free(-0.4, 22.6, -14.6).elbow2(-0.6, -0.7, 0.2).feet(0.9, 0.0, -3.4, 0.9, 0.0, 4.8).lift(-1.8))
         .eye(p -> p.set(this.viewReady).free(-1.0, -4.6, -23.0).hand(7.4, -9.4, -12.0))
         .key(3.0, p -> p.add(15, 0.02))
         .same()
         .key(6.0, p -> p.set(this.ready))
         .eye(p -> p.set(this.viewReady))
         .hits(2.0, 1.0, -1.0, 0.6)
         .free(5.0);
      Act cross = this.act(7.0, this.ready)
         .key(0.9, p -> p.trunk(0.1, -0.66, 0.05).hand(4.8, 21.4, -4.2))
         .eye(p -> p.set(this.viewReady).hand(8.4, -8.6, -10.4))
         .key(
            2.3,
            p -> p.trunk(0.32, 0.64, -0.05)
               .hand(0.5, 22.4, -15.0)
               .elbow(0.6, -0.7, 0.2)
               .free(-4.2, 21.0, -5.0)
               .hips(-0.06)
               .feet(0.8, 0.0, -1.6, 0.9, 0.0, 3.8)
               .lift(-2.2)
         )
         .eye(p -> p.set(this.viewReady).hand(1.2, -4.4, -23.5).free(-7.0, -9.4, -12.4))
         .key(3.4, p -> p.add(15, 0.03))
         .same()
         .key(7.0, p -> p.set(this.ready))
         .eye(p -> p.set(this.viewReady))
         .hits(2.3, 1.0, -1.0, 0.9)
         .free(6.0);
      Act hook = this.act(8.0, cross.last())
         .key(1.1, p -> p.trunk(0.14, 0.42, 0.07).hand(3.8, 21.8, -6.0).free(-9.0, 19.8, -4.4).elbow2(-0.9, -0.1, 0.3).hips(0.1))
         .eye(p -> p.hand(7.0, -9.2, -12.4).free(-13.0, -7.2, -12.0))
         .key(2.6, p -> p.trunk(0.24, -0.84, -0.06).free(2.0, 22.0, -10.8).elbow2(-0.95, 0.05, 0.1).hips(0.52).feet(0.9, 0.0, -3.0, 0.9, 0.0, 3.6).lift(-2.0))
         .eye(p -> p.set(this.viewReady).free(2.6, -4.8, -18.0))
         .key(3.8, p -> p.trunk(0.26, -1.02, -0.06).free(4.2, 21.2, -8.4))
         .eye(p -> p.set(this.viewReady).free(7.0, -5.8, -14.8))
         .key(8.0, p -> p.set(this.ready))
         .eye(p -> p.set(this.viewReady))
         .hits(2.6, 1.0, -1.0, 1.1)
         .free(7.0);
      Act kick = this.act(12.0, this.ready)
         .key(1.6, p -> p.trunk(0.16, 0.06, 0.0).hand(5.6, 19.8, -6.4).free(-5.6, 20.2, -6.0).feet(0.5, 0.0, -0.6, 0.2, 7.6, 3.4).hips(-0.16).lift(-0.8))
         .eye(p -> p.hand(7.4, -8.6, -13.6).free(-7.6, -8.2, -13.8).seen())
         .key(
            3.4,
            p -> p.trunk(-0.46, -0.3, 0.0)
               .hand(8.0, 17.6, -0.4)
               .elbow(0.7, -0.1, 0.6)
               .free(-8.4, 18.6, 0.8)
               .elbow2(-0.7, -0.1, 0.6)
               .feet(0.3, 0.0, -1.6, -0.9, 9.8, 12.8)
               .hips(0.22)
               .lift(-0.3)
               .nod(0.14)
         )
         .eye(p -> p.hand(11.6, -8.6, -12.8).free(-12.0, -7.4, -12.6).seen())
         .key(5.2, p -> p.add(15, 0.05))
         .same()
         .key(8.2, p -> p.trunk(0.1, 0.1, 0.0).hand(5.0, 19.8, -6.0).free(-4.8, 19.8, -7.0).feet(0.5, 0.0, -0.8, 0.3, 3.0, 4.6).hips(0.05).lift(-1.4).nod(0.0))
         .eye(p -> p.set(this.viewReady))
         .key(12.0, p -> p.set(this.ready))
         .eye(p -> p.set(this.viewReady))
         .kicks()
         .hits(3.2, 1.0, -1.0, 1.5);
      this.chain = new Act[]{jab, cross, hook, kick};
      this.rush = this.act(14.0, this.run)
         .key(
            2.2,
            p -> p.set(this.ready)
               .trunk(0.26, -0.1, 0.0)
               .hand(6.0, 19.0, -5.6)
               .free(-6.0, 19.4, -6.0)
               .feet(0.4, 3.4, 1.4, 0.2, 8.0, 3.8)
               .hips(0.0)
               .lift(1.2)
               .hang(1.0)
         )
         .eye(p -> p.set(this.viewReady).hand(7.2, -7.8, -13.8).free(-7.4, -7.4, -14.0).seen())
         .key(4.4, p -> p.trunk(-0.6, -0.4, 0.04).hand(8.8, 19.0, 1.0).free(-9.0, 20.4, 1.6).feet(0.2, 5.4, -4.2, -1.0, 9.6, 13.0).lift(2.4).nod(0.2))
         .eye(p -> p.hand(12.2, -7.4, -12.6).free(-12.6, -6.4, -12.6).seen())
         .key(7.0, p -> p.add(15, 0.05).add(25, -0.8))
         .same()
         .key(10.0, p -> p.set(this.ready).trunk(0.38, -0.2, 0.0).lift(-3.4))
         .eye(p -> p.set(this.viewReady).hand(8.0, -10.6, -13.0))
         .key(14.0, p -> p.set(this.ready))
         .eye(p -> p.set(this.viewReady))
         .kicks()
         .hits(4.2, 1.0, -1.0, 1.9);
      this.plunge = this.act(10.0, this.air)
         .key(
            1.2,
            p -> p.trunk(-0.28, 0.0, 0.0)
               .hand(1.9, 31.0, -2.6)
               .elbow(1.0, 0.1, 0.0)
               .free(-1.9, 31.0, -2.6)
               .elbow2(-1.0, 0.1, 0.0)
               .feet(0.8, 4.6, -3.4, 0.8, 3.6, -4.2)
               .hang(1.0)
         )
         .eye(p -> p.hand(2.4, -0.6, -12.0).free(-2.4, -0.6, -12.0).seen())
         .key(
            2.9,
            p -> p.trunk(0.56, 0.0, 0.0)
               .hand(1.9, 17.6, -11.4)
               .elbow(0.8, -0.5, 0.2)
               .free(-1.9, 17.6, -11.4)
               .elbow2(-0.8, -0.5, 0.2)
               .feet(0.8, 3.4, 3.8, 0.9, 1.2, -2.6)
         )
         .eye(p -> p.hand(2.2, -6.8, -19.0).free(-2.2, -6.8, -19.0))
         .key(4.4, p -> p.trunk(0.7, 0.0, 0.0).hand(1.9, 13.4, -10.0).free(-1.9, 13.4, -10.0))
         .eye(p -> p.hand(2.4, -10.4, -17.0).free(-2.4, -10.4, -17.0))
         .key(10.0, p -> p.trunk(0.36, -0.2, 0.0).hand(4.0, 18.0, -7.0).free(-4.0, 18.6, -8.6))
         .eye(p -> p.set(this.viewReady))
         .hits(2.9, 1.0, -1.0, 1.6);
      for (Act a : new Act[]{jab, cross, hook, kick, this.rush, this.plunge}) {
         a.hands();
      }

      this.dig = this.act(6.0, this.stand)
         .key(1.4, p -> p.trunk(0.02, -0.24, 0.0).hand(5.6, 22.0, -5.2).elbow(0.8, -0.3, 0.4))
         .eye(p -> p.hand(8.6, -6.4, -12.4))
         .key(3.2, p -> p.trunk(0.16, 0.2, 0.0).hand(3.6, 17.8, -12.0).elbow(0.6, -0.6, 0.4))
         .eye(p -> p.hand(4.6, -8.2, -19.0))
         .key(6.0, p -> p.set(this.stand))
         .eye(p -> p.set(this.view))
         .free(4.0)
         .rests(0.0, 5.0);
      this.hop = this.tumble(
         p -> p.trunk(0.6, 0.0, 0.0).hand(4.8, 14.6, -7.0).free(-4.8, 14.6, -7.0), p -> p.trunk(0.1, 0.0, 0.0).hand(10.0, 20.0, -3.0).free(-10.2, 20.4, -3.0)
      );
      this.slide = this.skid(p -> p.trunk(-0.42, 0.1, 0.0).hand(9.4, 13.0, 4.6).elbow(0.5, 0.3, 0.6).free(-7.4, 17.4, -3.4));
      this.land = this.down(5.6, p -> p.trunk(0.5, 0.34, 0.0).hand(9.4, 16.0, 1.6).elbow(0.6, 0.1, 0.7).free(-3.2, 8.6, -7.4).elbow2(-0.8, 0.0, 0.3).nod(-0.26));
      // in one's own eyes: hands around the knees, then thrown out; one hand back along the ground; one hand on it
      this.hop
         .look(1, p -> p.set(this.viewReady).hand(6.0, -8.8, -14.6).free(-6.0, -8.8, -14.6).seen())
         .look(2, p -> p.set(this.viewReady).hand(5.6, -9.4, -14.2).free(-5.6, -9.4, -14.2).seen())
         .look(3, p -> p.set(this.viewReady).hand(12.4, -6.8, -13.4).free(-12.4, -6.4, -13.4).seen());
      this.slide
         .look(1, p -> p.set(this.viewReady).hand(12.2, -11.4, -10.6).free(-9.2, -8.0, -15.0).seen())
         .look(2, p -> p.set(this.viewReady).hand(12.0, -11.2, -10.8).free(-9.4, -8.4, -14.8).seen())
         .look(3, p -> p.set(this.viewReady).hand(11.0, -10.6, -12.0).free(-9.0, -9.0, -14.4).seen());
      this.land
         .look(1, p -> p.set(this.viewReady).hand(11.4, -8.4, -13.0).free(-4.0, -12.8, -16.8).seen())
         .look(2, p -> p.set(this.viewReady).hand(11.0, -8.8, -13.0).free(-4.2, -12.4, -16.6).seen())
         .look(3, p -> p.set(this.viewReady));
      this.roll = this.tuck(p -> p.trunk(0.66, 0.0, 0.0).hand(4.8, 14.4, -6.8).free(-4.8, 14.4, -6.8));
      this.takes = this.act(4.0, this.stand).key(4.0, p -> p.set(this.stand)).eye(p -> p.set(this.view)).free(0.0).rests(0.0, 5.0);
      this.done(Moveset.FISTS);
   }

   private static float guard(float y) {
      return V.clamp((y - 15.0F) / 5.0F, 0.0, 1.0);
   }

   @Override
   protected void walk(Pose p, float a, float w) {
      float r = 1.0F - 0.85F * guard(p.v[1]);
      float l = 1.0F - 0.85F * guard(p.v[7]);
      float c = Mth.cos(a);
      super.walk(p, a, w);
      p.v[2] = p.v[2] + (3.4F * r - 1.3F) * c * w;
      p.v[8] = p.v[8] + (3.0F - 3.4F * l) * c * w;
      p.v[1] = p.v[1] + (0.7F * Math.abs(c) - 0.35F * Mth.cos(2.0F * a)) * w * r;
   }

   @Override
   protected Pose runs(float a) {
      Pose p = new Pose(this.run);
      float c = Mth.cos(a);
      float s = Mth.sin(a);
      p.v[0] = p.v[0] + 1.3F * c;
      p.v[1] = p.v[1] - 2.4F * c;
      p.v[2] = p.v[2] + 5.6F * c;
      p.v[6] = p.v[6] + 1.3F * c;
      p.v[7] = p.v[7] + 2.4F * c;
      p.v[8] = p.v[8] - 5.6F * c;
      p.v[16] = p.v[16] - 0.26F * c;
      p.v[17] = p.v[17] + 0.04F * s;
      return p;
   }

   @Override
   protected Pose tune(Pose p, Fighter f, float pt) {
      float w = V.clamp(f.eats.get(pt), 0.0, 1.0);
      if (w < 0.01F) {
         return p;
      } else {
         int k = f.last.eats == 2 ? 6 : 0;
         int e = k == 0 ? 3 : 9;
         int side = k == 0 ? 1 : -1;
         float bite = Mth.sin((f.last.time - 1 + pt) * 1.5F);
         float[] at = new float[]{side * 3.4F, 21.6F + 0.7F * bite, -7.6F + 0.3F * bite};
         float[] out = new float[]{side * 0.8F, -0.6F, 0.2F};

         for (int i = 0; i < 3; i++) {
            p.v[k + i] = Mth.lerp(w, p.v[k + i], at[i]);
            p.v[e + i] = Mth.lerp(w, p.v[e + i], out[i]);
         }

         p.v[26] = p.v[26] + w * (0.14F + 0.07F * bite);
         p.v[15] = p.v[15] + w * 0.04F;
         return p;
      }
   }
}
