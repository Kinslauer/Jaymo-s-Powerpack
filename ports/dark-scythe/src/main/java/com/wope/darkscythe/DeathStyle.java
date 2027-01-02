package com.wope.darkscythe;

import com.wope.armorrebalance.core.client.Act;
import com.wope.armorrebalance.core.client.Fighter;
import com.wope.armorrebalance.core.client.Pose;
import com.wope.armorrebalance.hero.client.Style;
import java.util.function.Function;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

public final class DeathStyle extends Style {
   private static final double DOWN = Math.PI / 2;
   private static Pose hold(Pose p, double lean, double twist, double el, double slip) {
      return p.trunk(lean, twist, 0.0).hand(3.8, 16.6, -7.2).elbow(0.8, -0.6, 0.1).elbow2(-0.7, -0.7, 0.1).both(-7.4).slip(slip).way(1.22, el, 0.0).turned();
   }

   private static Pose sweep(Pose p, double x, double y, double z, double az, double el, double slip) {
      return p.hand(x, y, z).both(-7.4).slip(slip).way(az, el, 0.12);
   }

   private static Pose staff(Pose p, double lean, double up) {
      return p.trunk(lean, 0.0, 0.0).hand(7.4, 17.4 + up, -6.6).elbow(0.8, -0.5, 0.3).slip(0.0).way(0.06, 1.5, Math.PI / 2);
   }

   public DeathStyle() {
      super(0.6F);
      this.sheds = true;
      this.sided = true;
      this.root = 9.0F;
      this.tip = 19.5F;
      this.near = 11.0F;
      this.colour = 16734788;
      this.tone = 0.6F;
      this.all(
         new Pose()
            .hand(7.9, 17.6, -4.4)
            .elbow(0.7, -0.6, 0.4)
            .way(0.05, 1.5, Math.PI / 2)
            .free(-6.4, 13.6, -1.5)
            .trunk(0.03, 0.05, 0.0)
            .feet(0.4, 0.0, 0.6, 0.4, 0.0, -0.5)
      );
      hold(this.ready, 0.1, -0.55, 0.1, 0.0).hips(0.4).feet(0.9, 0.0, -3.2, 0.9, 0.0, 3.2).lift(-1.2);
      hold(this.low.set(this.ready), 0.36, -0.55, 0.02, 0.0).lift(-3.6).feet(1.1, 0.0, -4.4, 1.1, 0.0, 4.0);
      hold(this.run, 0.28, -0.3, -0.02, 0.0);
      this.air.trunk(0.1, -0.1, 0.0).hand(8.8, 18.0, -3.4).way(0.5, 1.2, Math.PI / 2).free(-8.8, 17.2, -3.0).feet(0.4, 2.6, 1.2, 0.4, 1.2, -1.6).hang(1.0);
      this.fall
         .set(this.air)
         .trunk(0.06, 0.0, 0.0)
         .hand(9.8, 20.4, -2.6)
         .way(0.9, 0.95, Math.PI / 2)
         .free(-10.6, 20.4, -2.0)
         .feet(0.2, 0.6, 0.2, 0.2, 0.4, -0.6);
      this.fall.off(0.0, 0.0, 0.0, -0.06, 0.02, 0.04);
      this.stand.off(0.1, -0.1, 0.0, 0.04, -0.03, -0.05);
      this.view.hand(9.8, -11.0, -15.0).way(-0.1, 1.28, Math.PI / 2);
      this.viewReady.set(this.view).hand(5.4, -9.6, -14.6).both(-7.4).way(0.9, 0.42, 0.5);
      this.viewRun.set(this.view).hand(6.0, -11.0, -14.0).both(-7.4).way(1.0, 0.3, 0.5);
      this.viewAir.set(this.view).hand(10.6, -9.0, -14.4).way(0.3, 1.1, Math.PI / 2);
      Act reap = this.act(11.0, this.ready)
         .key(1.3, p -> hold(p, 0.04, -0.98, 0.1, 0.0).hips(0.5))
         .eye(p -> sweep(p, 8.6, -7.6, -12.6, 1.45, 0.42, 0.0))
         .key(3.2, p -> hold(p, 0.26, 0.1, -0.06, -4.0).hips(-0.1).body(0.0, 0.0, -0.3).feet(1.0, 0.0, 3.2, 1.0, 0.0, -3.4).lift(-2.8))
         .eye(p -> sweep(p, 3.4, -7.4, -17.0, 0.34, 0.1, -3.0))
         .key(5.0, p -> hold(p, 0.3, 1.0, -0.04, -3.0).hips(-0.55).body(0.0, 0.0, -0.95).lift(-3.0).off(0.3, -0.2, 0.1, -0.02, -0.04, 0.0))
         .eye(p -> sweep(p, -2.6, -8.2, -15.6, -0.85, 0.02, -2.0))
         .key(11.0, p -> hold(p, 0.16, 0.9, 0.06, 0.0).hips(-0.45).body(0.0, 0.0, -0.45).lift(-1.6))
         .eye(p -> sweep(p, -1.6, -9.4, -14.6, -0.62, 0.38, 0.0))
         .hits(3.2, 1.5, 5.4, 1.4);
      Act chop = this.act(12.0, reap.last())
         .key(
            1.8,
            p -> p.trunk(-0.22, 0.05, 0.0)
               .hand(1.4, 25.0, -5.0)
               .elbow(1.0, 0.1, 0.1)
               .elbow2(-1.0, 0.1, 0.1)
               .both(-3.8)
               .slip(-9.0)
               .way(0.6, 1.3, Math.PI / 2)
               .hips(0.0)
               .body(0.0, 0.0, 0.0)
               .feet(0.7, 3.0, 1.0, 0.8, 0.0, -1.0)
               .lift(0.8)
         )
         .eye(p -> p.hand(5.0, -2.4, -13.6).both(-4.4).slip(-3.0).way(0.3, 1.3, Math.PI / 2))
         .key(
            3.6,
            p -> p.trunk(0.38, 0.08, 0.0)
               .hand(1.2, 18.4, -7.4)
               .elbow(0.8, -0.6, 0.2)
               .elbow2(-0.8, -0.6, 0.2)
               .slip(-12.0)
               .way(0.02, 0.2, Math.PI / 2)
               .feet(0.9, 0.0, 5.2, 0.9, 0.0, -4.2)
               .lift(-2.8)
         )
         .eye(p -> p.hand(3.2, -8.0, -17.8).both(-4.4).slip(-7.0).way(0.0, 0.3, Math.PI / 2))
         .key(4.6, p -> p.trunk(0.52, 0.1, 0.0).hand(1.0, 15.6, -7.4).way(0.02, -0.02, Math.PI / 2).lift(-3.4))
         .eye(p -> p.hand(2.8, -10.6, -17.0).way(0.0, 0.06, Math.PI / 2))
         .key(7.0, p -> p.add(15, 0.02))
         .same()
         .key(12.0, p -> hold(p, 0.2, -0.45, 0.0, -2.0).hips(0.35).feet(0.9, 0.0, -2.6, 0.9, 0.0, 3.0).lift(-1.8).off(0.1, -0.2, -0.2, 0.04, -0.05, -0.06))
         .eye(p -> p.set(this.viewReady))
         .hits(3.6, 1.9, 4.8, 1.8);
      Act whirl = this.act(14.0, chop.last())
         .key(1.0, p -> hold(p, 0.12, -0.95, 0.04, -2.0).hips(0.45))
         .eye(p -> sweep(p, 9.0, -7.8, -12.4, 1.55, 0.3, -2.0))
         .key(3.0, p -> hold(p, 0.18, 0.15, 0.0, -7.0).body(0.0, 0.0, -0.75).feet(0.6, 0.0, 1.2, 0.4, 0.0, -0.6).lift(-1.0))
         .eye(p -> sweep(p, 3.2, -7.2, -17.2, 0.25, 0.06, -6.0))
         .key(5.6, p -> hold(p, 0.12, 0.45, 0.06, -8.0).body(0.0, 0.0, -3.0).hips(0.0).feet(0.2, 0.0, 0.2, 1.0, 2.8, -0.8).lift(0.6))
         .eye(p -> sweep(p, -5.0, -9.4, -13.0, -1.75, 0.0, -6.0))
         .key(8.8, p -> hold(p, 0.16, 0.45, 0.04, -7.0).body(0.0, 0.0, -5.7))
         .eye(p -> sweep(p, 10.0, -9.6, -12.0, -4.7, 0.02, -6.0))
         .key(10.6, p -> hold(p, 0.28, 0.2, -0.04, -3.0).body(0.0, 0.0, -Math.PI * 2).feet(1.0, 0.0, 3.0, 1.0, 0.0, -3.2).lift(-2.6))
         .eye(p -> sweep(p, 3.6, -7.8, -16.4, -5.75, 0.12, -3.0))
         .key(14.0, p -> p.set(this.ready).body(0.0, 0.0, -Math.PI * 2))
         .eye(p -> p.set(this.viewReady))
         .hits(3.0, 1.2, 10.4, 1.4)
         .free(10.0)
         .wild();
      this.chain = new Act[]{reap, chop, whirl};
      this.rush = this.act(11.0, this.run)
         .key(1.0, p -> hold(p, 0.3, -1.0, 0.0, -2.0))
         .eye(p -> sweep(p, 9.0, -8.0, -12.4, 1.5, 0.3, -2.0))
         .key(2.8, p -> hold(p, 0.56, 0.15, -0.16, -8.0).hips(-0.1).feet(1.0, 0.0, 5.6, 1.0, 0.0, -5.0).lift(-4.4))
         .eye(p -> sweep(p, 3.2, -8.2, -17.6, 0.3, -0.06, -7.0))
         .key(4.8, p -> hold(p, 0.5, 1.05, -0.1, -6.0).hips(-0.5).body(0.0, 0.0, -0.8))
         .eye(p -> sweep(p, -2.8, -9.0, -15.6, -0.9, -0.05, -5.0))
         .key(11.0, p -> hold(p, 0.18, 0.8, 0.05, 0.0).body(0.0, 0.0, -0.35).lift(-1.8))
         .eye(p -> sweep(p, -1.6, -9.4, -14.6, -0.62, 0.38, 0.0))
         .hits(2.8, 1.2, 5.2, 1.5);
      this.plunge = this.act(10.0, this.air)
         .key(
            1.2,
            p -> p.trunk(-0.28, 0.0, 0.0)
               .hand(1.4, 25.4, -4.6)
               .elbow(1.0, 0.1, 0.1)
               .elbow2(-1.0, 0.1, 0.1)
               .both(-3.8)
               .slip(-9.0)
               .way(0.9, 1.25, Math.PI / 2)
               .feet(0.6, 4.6, -3.4, 0.6, 3.6, -4.4)
               .hang(1.0)
         )
         .eye(p -> p.hand(4.8, -1.8, -13.0).both(-4.4).slip(-4.0).way(0.4, 1.3, Math.PI / 2))
         .key(
            3.0,
            p -> p.trunk(0.46, 0.05, 0.0)
               .hand(1.0, 17.4, -7.6)
               .elbow(0.8, -0.6, 0.2)
               .elbow2(-0.8, -0.6, 0.2)
               .slip(-12.0)
               .way(0.0, 0.05, Math.PI / 2)
               .feet(0.8, 3.0, 3.4, 0.9, 1.0, -2.6)
         )
         .eye(p -> p.hand(2.8, -8.2, -17.6).both(-4.4).slip(-7.0).way(0.0, 0.14, Math.PI / 2))
         .key(4.4, p -> p.trunk(0.56, 0.08, 0.0).hand(1.0, 15.0, -7.3).way(0.0, -0.3, Math.PI / 2))
         .eye(p -> p.hand(2.6, -11.6, -16.6).way(0.0, -0.2, Math.PI / 2))
         .key(10.0, p -> hold(p, 0.24, -0.3, 0.0, -2.0))
         .eye(p -> p.set(this.viewReady))
         .hits(3.0, 1.2, 4.8, 1.8);
      this.dig = this.act(7.0, this.ready)
         .key(1.8, p -> hold(p, 0.06, -0.8, 0.05, 0.0))
         .eye(p -> sweep(p, 7.6, -8.0, -13.4, 1.25, 0.44, 0.0))
         .key(3.8, p -> hold(p, 0.22, 0.3, -0.05, -4.0))
         .eye(p -> sweep(p, 3.4, -7.8, -16.8, 0.32, 0.12, -3.0))
         .key(7.0, p -> hold(p, 0.12, -0.3, 0.0, 0.0))
         .eye(p -> p.set(this.viewReady))
         .hits(3.8, 2.0, 4.2, 0.5)
         .free(6.0);
      this.power = this.act(12.0, this.run)
         .key(
            0.8,
            p -> hold(p, 0.62, -0.85, -0.02, -4.0)
               .body(0.3, 0.0, 0.0)
               .feet(0.8, 0.6, 5.0, 0.9, 2.4, -7.0)
               .lift(-3.8)
               .hips(0.2)
               .off(0.0, 0.1, 0.0, 0.11, 0.01, -0.06)
         )
         .eye(p -> sweep(p, 9.0, -7.4, -12.0, 1.5, 0.16, -4.0))
         .key(2.6, p -> hold(p, 0.58, 0.35, -0.02, -9.0).body(0.26, 0.0, -0.5))
         .eye(p -> sweep(p, 2.4, -7.0, -18.0, 0.1, 0.04, -8.0))
         .key(4.6, p -> hold(p, 0.44, 1.08, 0.04, -6.0).body(0.1, 0.0, -1.15).feet(1.2, 0.0, 5.8, 1.2, 0.0, -5.4).lift(-4.6).hips(-0.4))
         .eye(p -> sweep(p, -3.4, -7.8, -15.6, -1.05, 0.08, -5.0))
         .key(7.0, p -> p.add(15, 0.02))
         .key(12.0, p -> hold(p, 0.18, 0.85, 0.05, 0.0).body(0.0, 0.0, -0.4).lift(-1.8))
         .eye(p -> sweep(p, -1.6, -9.4, -14.6, -0.62, 0.38, 0.0))
         .hits(2.6, 0.6, 5.0, 1.6)
         .free(7.0)
         .wild();
      this.hop = this.tumble(
         p -> p.trunk(0.6, 0.0, 0.0).hand(7.6, 15.6, -6.2).way(1.35, 0.1, Math.PI / 2).free(-4.6, 14.6, -7.0).off(-0.2, -0.1, 0.0, 0.1, -0.38, 0.19),
         p -> p.trunk(0.08, 0.0, 0.0).hand(9.8, 19.8, -3.2).way(0.9, 0.9, Math.PI / 2).free(-10.4, 20.0, -2.8).off(0.3, -0.2, 0.1, -0.01, 0.03, 0.06)
      );
      this.slide = this.skid(p -> p.trunk(-0.4, 0.1, 0.0).hand(9.6, 16.8, 0.6).way(2.0, 0.1, 0.0).free(-9.6, 14.2, 4.0));
      this.land = this.down(5.4, p -> p.trunk(0.46, 0.25, 0.0).hand(8.4, 16.8, -4.0).way(0.2, 1.42, Math.PI / 2).free(-4.6, 12.2, -6.2).nod(-0.15));
      this.hop
         .look(1, p -> p.set(this.view).hand(8.0, -9.6, -13.8).way(1.15, 0.3, Math.PI / 2).free(-6.0, -9.0, -14.4).seen())
         .look(2, p -> p.set(this.view).hand(7.8, -10.0, -13.6).way(1.2, 0.26, Math.PI / 2).free(-5.6, -9.4, -14.2).seen())
         .look(3, p -> p.set(this.view).hand(10.8, -7.6, -14.8).way(0.6, 1.0, Math.PI / 2).free(-12.0, -6.8, -13.4).seen());
      this.slide
         .look(1, p -> p.set(this.view).hand(10.6, -8.8, -14.2).way(1.25, 0.42, 0.4).free(-10.6, -11.8, -11.0).seen())
         .look(2, p -> p.set(this.view).hand(10.4, -9.0, -14.2).way(1.25, 0.38, 0.4).free(-10.4, -11.6, -11.2).seen())
         .look(3, p -> p.set(this.view).hand(9.6, -9.8, -14.4).way(0.9, 0.7, 0.8).free(-9.6, -11.6, -12.4).seen());
      this.land
         .look(1, p -> p.set(this.view).hand(9.4, -8.6, -14.8).way(0.1, 1.36, Math.PI / 2).free(-4.6, -12.8, -16.2).seen())
         .look(2, p -> p.set(this.view).hand(9.4, -9.0, -14.8).way(0.1, 1.36, Math.PI / 2).free(-4.8, -12.4, -16.0).seen())
         .look(3, p -> p.set(this.viewReady));
      Act throwsIt = this.act(24.0, this.ready)
         .key(1.5, p -> hold(p, 0.02, -1.05, 0.02, -2.0).hips(0.55).feet(0.8, 0.0, -3.8, 0.9, 0.0, 3.6).lift(-2.2))
         .eye(p -> sweep(p, 9.4, -7.2, -12.0, 1.55, 0.2, -2.0))
         .key(
            3.0,
            p -> p.trunk(0.34, 0.62, 0.0)
               .hand(5.0, 20.6, -9.6)
               .elbow(0.7, -0.6, 0.2)
               .free(-7.8, 17.0, 3.4)
               .elbow2(-0.6, -0.1, 0.7)
               .slip(-4.0)
               .way(0.7, 0.02, 0.0)
               .turned(0.62)
               .hips(-0.4)
               .feet(0.8, 0.0, 5.2, 0.9, 0.0, -4.8)
               .lift(-2.8)
         )
         .eye(p -> p.hand(4.4, -5.8, -18.0).way(0.1, 0.04, 0.12).free(-9.4, -17.0, -8.0))
         .key(5.4, p -> p.trunk(0.3, 0.95, 0.05).hand(1.4, 20.4, -10.0).free(-9.0, 16.0, 4.6).way(0.0, 0.1, 0.0))
         .eye(p -> p.hand(0.2, -6.4, -18.4).way(-0.7, 0.1, 0.12))
         .key(
            9.0,
            p -> p.trunk(0.04, 0.38, 0.0)
               .hand(5.4, 23.2, -10.2)
               .elbow(0.7, -0.6, 0.2)
               .free(-8.8, 13.6, 2.4)
               .way(0.0, 1.0, Math.PI / 2)
               .hips(-0.2)
               .feet(0.8, 0.0, 3.0, 0.8, 0.0, -3.0)
               .lift(-1.4)
               .nod(-0.05)
         )
         .eye(p -> p.hand(5.0, -4.4, -18.6).way(0.0, 1.1, Math.PI / 2))
         .key(24.0, p -> p.add(15, 0.03).add(1, 0.5))
         .eye(p -> p.add(1, 0.4))
         .hits(3.0, 1.8, 3.4, 0.5)
         .rests(4.0, 8.0)
         .free(24.0);
      Act fades = this.act(7.0, this.low)
         .key(
            1.6,
            p -> p.trunk(0.5, 0.3, 0.0)
               .hand(2.0, 15.4, -6.6)
               .elbow(0.9, 0.0, 0.2)
               .free(-2.6, 17.6, -6.6)
               .elbow2(-0.9, 0.0, 0.2)
               .slip(0.0)
               .way(0.5, 1.0, Math.PI / 2)
               .feet(0.7, 0.0, 3.4, 0.7, 0.0, -3.4)
               .lift(-3.8)
               .nod(0.35)
         )
         .eye(p -> p.hand(4.8, -10.4, -13.4).way(0.45, 1.15, Math.PI / 2).slip(0.0).free(-4.8, -9.4, -13.6).seen())
         .key(7.0, p -> p.set(this.ready))
         .eye(p -> p.set(this.viewReady))
         .free(2.0)
         .rests(0.0, 4.0);
      Act raises = this.act(20.0, this.ready)
         .key(2.4, p -> staff(p, 0.24, 4.6).free(-5.2, 11.6, -9.4).elbow2(-0.8, -0.2, 0.4).hips(0.1).feet(0.7, 0.0, -1.8, 0.7, 0.0, 2.2).lift(-1.4).nod(0.22))
         .eye(p -> p.hand(9.4, -6.0, -15.0).way(0.04, 1.44, Math.PI / 2).free(-7.0, -12.6, -15.0).seen())
         .key(5.0, p -> staff(p, 0.34, -1.2).free(-5.8, 12.6, -10.0).feet(0.8, 0.0, -2.4, 0.8, 0.0, 3.2).lift(-3.0).nod(0.1))
         .eye(p -> p.hand(9.2, -10.6, -15.4).way(0.04, 1.44, Math.PI / 2).free(-6.6, -11.2, -16.0).seen())
         .key(9.4, p -> staff(p, -0.12, 0.2).free(-10.8, 29.2, -5.6).elbow2(-0.7, -0.6, 0.3).feet(0.8, 0.0, -1.6, 0.8, 0.0, 2.4).lift(-0.4).nod(-0.12))
         .eye(p -> p.hand(9.6, -9.8, -15.2).way(0.04, 1.44, Math.PI / 2).free(-6.4, -2.6, -15.6).seen())
         .key(14.5, p -> p.add(15, -0.02).add(7, 0.6))
         .eye(p -> p.add(7, 0.4))
         .key(20.0, p -> p.set(this.ready))
         .eye(p -> p.set(this.viewReady))
         .hits(5.0, 9.0, 5.2, 1.4)
         .free(11.0)
         .rests(0.0, 6.0);
      double[] turn = new double[5];

      for (int i = 0; i < 5; i++) {
         turn[i] = Deeds.hand(14.0 + 18 * i / 4.0) * 2.0 * Math.PI;
      }

      Act reaps = this.act(46.0, this.ready)
         .key(
            3.0,
            p -> p.trunk(0.4, 0.0, 0.0)
               .hand(-0.2, 17.2, -9.4)
               .elbow(0.9, -0.1, 0.2)
               .elbow2(-0.9, -0.1, 0.2)
               .both(-2.8)
               .slip(0.0)
               .way(0.0, 1.0, Math.PI / 2)
               .hips(0.0)
               .feet(0.9, 0.0, 1.6, 0.9, 0.0, -1.4)
               .lift(-3.6)
               .nod(0.26)
         )
         .eye(p -> p.hand(1.6, -11.6, -15.6).both(-3.6).way(0.0, 1.36, Math.PI / 2))
         .key(
            8.0,
            p -> p.trunk(-0.2, 0.0, 0.0)
               .hand(1.2, 27.6, -5.0)
               .elbow(0.9, 0.1, 0.2)
               .elbow2(-0.9, 0.1, 0.2)
               .way(0.0, 1.52, Math.PI / 2)
               .feet(0.3, 0.0, 0.6, 0.5, 1.0, -1.2)
               .lift(7.0)
               .hang(1.0)
               .nod(-0.3)
         )
         .eye(p -> p.hand(1.6, -4.4, -17.6).way(0.0, 1.48, Math.PI / 2))
         .key(
            14.0,
            p -> p.trunk(0.14, -0.3, 0.0)
               .hand(2.4, 18.6, -8.6)
               .elbow(0.7, -0.6, 0.2)
               .elbow2(-0.7, -0.6, 0.2)
               .both(-6.6)
               .slip(-4.0)
               .way(0.0, 0.03, Math.PI)
               .feet(0.4, 0.2, 1.4, 0.6, 1.4, -2.0)
               .lift(8.4)
               .nod(0.1)
         )
         .eye(p -> p.hand(1.6, -7.8, -16.8).both(-6.6).slip(-3.0).way(0.0, 0.1, 3.041592653589793))
         .key(18.5, p -> p.body(0.0, 0.0, turn[1]).feet(0.6, 0.4, 0.4, 0.9, 2.2, -2.6))
         .eye(p -> p.hand(7.4, -7.8, -15.0).way(1.05, 0.08, 3.041592653589793))
         .key(23.0, p -> p.body(0.0, 0.0, turn[2]))
         .eye(p -> p.hand(9.0, -15.0, -8.0).way(3.0, 0.02, 3.041592653589793))
         .key(27.5, p -> p.body(0.0, 0.0, turn[3]).lift(8.0))
         .eye(p -> p.hand(-9.0, -9.6, -12.0).way(5.1, 0.04, 3.041592653589793))
         .key(32.0, p -> p.trunk(0.2, 0.1, 0.0).both(-3.6).body(0.0, 0.0, Math.PI * 2).lift(7.0))
         .eye(p -> p.hand(2.6, -7.0, -17.6).way(6.45, 0.1, 3.041592653589793))
         .key(
            33.2,
            p -> p.trunk(0.34, 0.0, 0.0)
               .hand(2.2, 19.6, -8.2)
               .elbow(0.9, 0.0, 0.2)
               .elbow2(-0.9, 0.0, 0.2)
               .both(-3.4)
               .slip(0.0)
               .way(0.03, 0.85, Math.PI / 2)
               .lift(1.0)
         )
         .eye(p -> p.hand(2.6, -7.6, -16.8).way(0.02, 0.9, Math.PI / 2))
         .key(
            34.4,
            p -> staff(p.trunk(0.0, 0.0, 0.0), 0.46, -4.6)
               .hand(-0.2, 15.8, -10.0)
               .way(0.03, 1.02, Math.PI / 2)
               .elbow(0.9, 0.0, 0.2)
               .elbow2(-0.9, 0.0, 0.2)
               .both(-2.6)
               .hang(0.0)
               .feet(1.0, 0.7, -6.0, 0.9, 0.0, 4.4)
               .lift(-6.2)
               .nod(0.36)
         )
         .eye(p -> p.hand(2.6, -10.2, -15.8).both(-3.4).way(0.02, 1.44, Math.PI / 2).slip(0.0))
         .key(38.6, p -> p.add(15, 0.03))
         .eye(p -> p.add(1, -0.3))
         .key(42.2, p -> hold(p, 0.3, -0.24, 0.04, -3.0).both(-4.4).hips(0.2).feet(1.0, 0.0, -4.4, 0.9, 0.0, 3.8).lift(-3.8).nod(0.12))
         .eye(p -> p.hand(4.2, -10.0, -15.2).both(-5.6).way(0.45, 0.62, 2.1707963267948966))
         .key(46.0, p -> p.set(this.ready).body(0.0, 0.0, Math.PI * 2))
         .eye(p -> p.set(this.viewReady))
         .hits(34.2, 15.0, 31.5, 2.0)
         .free(38.0)
         .rests(0.0, 7.0)
         .wild();
      Act bursts = this.act(13.0, this.low)
         .key(0.8, p -> hold(p, 0.3, -0.85, 0.02, -4.0).hips(0.3).body(0.0, 0.0, 0.0).feet(1.0, 0.0, -2.4, 1.0, 0.0, 3.0).lift(-3.6))
         .eye(p -> sweep(p, 9.2, -7.6, -12.2, 1.5, 0.22, -3.0))
         .key(2.2, p -> hold(p, 0.26, 0.2, -0.02, -8.0).body(0.0, 0.0, -0.9).feet(0.8, 0.0, 1.6, 0.6, 0.0, -1.4).lift(-2.4))
         .eye(p -> sweep(p, 3.0, -7.2, -17.4, 0.2, 0.05, -7.0))
         .key(4.2, p -> hold(p, 0.16, 0.45, 0.05, -9.0).body(0.0, 0.0, -3.3).feet(0.3, 0.0, 0.2, 1.0, 2.8, -0.8).lift(0.0))
         .eye(p -> sweep(p, -5.4, -9.4, -12.8, -1.8, 0.0, -7.0))
         .key(6.4, p -> hold(p, 0.18, 0.45, 0.03, -8.0).body(0.0, 0.0, -5.7))
         .eye(p -> sweep(p, 10.0, -9.8, -12.0, -4.7, 0.02, -7.0))
         .key(8.0, p -> hold(p, 0.36, 0.35, -0.04, -4.0).body(0.0, 0.0, -Math.PI * 2).feet(1.0, 0.0, 3.6, 1.0, 0.0, -3.8).lift(-3.8))
         .eye(p -> sweep(p, 3.4, -8.0, -16.4, -5.8, 0.12, -4.0))
         .key(13.0, p -> p.set(this.ready).body(0.0, 0.0, -Math.PI * 2))
         .eye(p -> p.set(this.viewReady))
         .hits(2.2, 0.6, 7.6, 1.4)
         .free(8.0)
         .rests(0.0, 6.0)
         .wild();
      Act catches = this.act(12.0, this.ready)
         .key(
            0.9,
            p -> p.trunk(0.1, 0.36, 0.0)
               .hand(5.6, 21.4, -9.6)
               .elbow(0.7, -0.5, 0.2)
               .free(-6.4, 17.0, -4.0)
               .slip(0.0)
               .way(0.9, 0.2, 0.0)
               .hips(-0.1)
               .feet(0.8, 0.0, 2.6, 0.8, 0.0, -2.6)
               .lift(-1.6)
         )
         .eye(p -> p.hand(5.6, -5.6, -17.4).way(0.55, 0.3, 0.2).free(-8.0, -12.0, -12.0))
         .key(3.2, p -> hold(p, -0.1, -1.15, 0.06, 0.0).hips(0.6).feet(0.9, 0.0, -4.6, 0.9, 0.0, 3.4).lift(-2.4))
         .eye(p -> sweep(p, 9.6, -7.8, -11.8, 1.62, 0.34, 0.0))
         .key(6.0, p -> hold(p, 0.04, -0.98, 0.1, 0.0))
         .eye(p -> sweep(p, 9.0, -8.0, -12.4, 1.5, 0.4, 0.0))
         .key(12.0, p -> p.set(this.ready))
         .eye(p -> p.set(this.viewReady))
         .hits(1.0, 9.0, 1.2, 0.8)
         .free(3.0)
         .rests(0.0, 6.0);
      Act summons = this.act(46.0, this.ready)
         .key(2.6, p -> staff(p, 0.28, 5.4).free(-5.0, 11.4, -9.6).elbow2(-0.8, -0.2, 0.4).hips(0.1).feet(0.8, 0.0, -1.8, 0.8, 0.0, 2.4).lift(-1.6).nod(0.24))
         .eye(p -> p.hand(9.4, -5.6, -15.0).way(0.04, 1.44, Math.PI / 2).free(-7.0, -13.0, -15.0).seen())
         .key(5.2, p -> staff(p, 0.42, -1.2).free(-5.4, 10.4, -10.4).feet(0.9, 0.0, -2.8, 0.9, 0.0, 3.6).lift(-3.8).nod(0.14))
         .eye(p -> p.hand(9.2, -10.8, -15.4).way(0.04, 1.44, Math.PI / 2).free(-6.4, -12.0, -16.0).seen())
         .key(14.0, p -> staff(p, 0.2, 0.0).free(-8.2, 16.4, -10.6).elbow2(-0.8, -0.5, 0.3).lift(-2.0).nod(0.02))
         .eye(p -> p.hand(9.4, -10.2, -15.2).way(0.04, 1.44, Math.PI / 2).free(-6.6, -8.6, -16.2).seen())
         .key(28.0, p -> staff(p, -0.18, 0.3).free(-11.2, 30.2, -5.2).elbow2(-0.7, -0.6, 0.3).feet(0.7, 0.0, -1.4, 0.7, 0.0, 2.0).lift(-0.2).nod(-0.26))
         .eye(p -> p.hand(9.8, -9.6, -15.0).way(0.04, 1.44, Math.PI / 2).free(-6.2, -1.6, -15.6).seen())
         .key(36.0, p -> p.add(15, -0.02).add(7, 0.5))
         .eye(p -> p.add(7, 0.4))
         .key(46.0, p -> p.set(this.ready))
         .eye(p -> p.set(this.viewReady))
         .hits(5.2, 9.0, 5.4, 1.4)
         .free(16.0)
         .rests(0.0, 8.0);
      Act orders = this.act(16.0, this.ready)
         .key(
            2.2,
            p -> p.trunk(-0.14, -0.4, 0.0).hand(9.4, 23.0, -1.2).elbow(0.8, -0.4, 0.4).free(-6.0, 14.2, -4.6).slip(-3.0).way(0.7, 1.05, Math.PI / 2).nod(-0.05)
         )
         .eye(p -> p.hand(9.6, -5.4, -13.0).way(0.5, 1.1, Math.PI / 2).both(0.0).slip(-3.0))
         .key(
            4.6,
            p -> p.trunk(0.34, 0.34, 0.0).hand(4.4, 21.6, -10.8).elbow(0.7, -0.6, 0.2).free(-7.4, 13.6, -1.0).slip(-5.0).way(0.02, 0.24, Math.PI / 2).nod(0.1)
         )
         .eye(p -> p.hand(5.6, -8.2, -18.6).way(0.04, 0.42, Math.PI / 2).slip(-5.0))
         .key(9.0, p -> p.add(15, 0.03))
         .eye(p -> p.add(1, 0.3))
         .key(16.0, p -> p.set(this.ready))
         .eye(p -> p.set(this.viewReady))
         .hits(4.4, 2.6, 5.4, 0.7)
         .free(6.0)
         .rests(0.0, 6.0);
      Act tolls = this.act(60.0, this.ready)
         .key(
            8.0,
            p -> p.trunk(-0.18, 0.0, 0.0).hand(5.2, 29.4, -4.6).elbow(0.9, 0.1, 0.2).free(-7.0, 20.0, -6.0).slip(-2.0).way(0.02, 1.5, Math.PI / 2).nod(-0.24)
         )
         .eye(p -> p.hand(8.4, -3.2, -16.4).way(0.03, 1.46, Math.PI / 2).slip(-2.0))
         .key(33.0, p -> p.add(1, 0.8))
         .eye(p -> p.add(1, 0.6))
         .key(38.0, p -> hold(p, 0.06, -0.95, 0.1, 0.0))
         .eye(p -> sweep(p, 9.0, -7.6, -12.4, 1.5, 0.3, 0.0))
         .key(43.0, p -> hold(p, 0.3, 0.1, 0.02, -4.0))
         .eye(p -> sweep(p, 3.4, -7.4, -17.0, 0.34, 0.1, -3.0))
         .key(49.0, p -> hold(p, 0.26, 1.0, 0.02, -3.0))
         .eye(p -> sweep(p, -2.6, -8.2, -15.6, -0.85, 0.06, -2.0))
         .key(60.0, p -> p.set(this.ready))
         .eye(p -> p.set(this.viewReady))
         .hits(41.0, 38.0, 49.0, 1.2)
         .free(50.0)
         .rests(0.0, 8.0);
      this.skills = new Act[]{throwsIt, fades, raises, summons, bursts, catches, reaps, orders, tolls};
      this.gathers = new Pose[]{
         null,
         null,
         staff(new Pose(this.ready), 0.1, 0.0)
            .free(-5.0, 18.0, -9.6)
            .elbow2(-0.8, -0.3, 0.3)
            .hips(0.1)
            .feet(0.7, 0.0, -1.4, 0.7, 0.0, 1.8)
            .lift(-0.6)
            .nod(0.12),
         null
      };
      this.viewGathers = new Pose[]{
         null, null, new Pose(this.viewReady).hand(9.6, -9.8, -15.0).way(0.04, 1.44, Math.PI / 2).slip(0.0).free(-6.4, -7.6, -16.4).seen(), null
      };
   }

   protected void sheds(Player p, Fighter f, Function<Float, Vec3> blade) {
      if (f.cuts()) {
         DeathShows.edge(p, blade.apply(this.tip));
      }
   }
}
