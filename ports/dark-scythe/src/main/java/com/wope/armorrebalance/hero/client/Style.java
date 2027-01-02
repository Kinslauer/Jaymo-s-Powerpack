package com.wope.armorrebalance.hero.client;

import com.wope.armorrebalance.core.Moveset;
import com.wope.armorrebalance.core.client.Act;
import com.wope.armorrebalance.core.client.Fighter;
import com.wope.armorrebalance.core.client.Sight;
import com.wope.armorrebalance.gear.Shape;
import java.util.Arrays;
import java.util.List;
import org.joml.Vector3f;

public abstract class Style extends com.wope.armorrebalance.core.client.Style {
   public final float size;
   protected boolean sided;
   protected float root = 6.0F;
   protected float tip = 22.0F;
   protected float near = 0.0F;
   protected int colour = 16777215;
   protected float shieldSize = 0.95F;
   protected final Vector3f shieldGrip = new Vector3f(8.0F, 9.0F, 11.6F);
   private boolean made;

   protected Style(float size) {
      this.size = size;
   }

   @Override
   protected boolean busy(Fighter.In in) {
      return in.guards;
   }

   @Override
   protected float aims(Fighter f, float pt) {
      return f.guards(pt) * 0.6F;
   }

   final Shape shapes(Shape s, Look l) {
      s.grip(l.x, l.y, l.z).size(this.size).edge(this.root, this.tip, this.near).colour(this.colour);
      return this.sided ? s.sided() : s;
   }

   final void shields(Shape s) {
      s.grip(this.shieldGrip.x, this.shieldGrip.y, this.shieldGrip.z).size(this.shieldSize);
   }

   final void ready(Moveset m) {
      if (!this.made) {
         this.made = true;
         if (this.heavy == null && m.heavy() != null && this.chain[this.chain.length - 1] != null) {
            double gap = this.ready.is(12) > 0.5F && this.ready.is(13) < 0.0F ? this.ready.is(13) : (this.tip > 25.0F ? -6.8 : -3.4);
            if (m.bash() != null) {
               this.steps();
            } else if (m.heavy().wide() >= 80.0F) {
               this.wheels(gap);
            } else {
               this.cleaves(gap);
            }
         }

         this.older(m, this.tip > 25.0F);
         List<Act> own = Arrays.asList(this.skills);
         if (this.shaft.y > 0.9F) {
            for (Act a : this.acts) {
               if (!own.contains(a)) {
                  Sight.clears(a, this.shaft, this.tip, this.eyeSize, m.bash() != null, this.viewReady);
               }
            }
         }
      }
   }

   protected final void cleaves(double gap) {
      this.charge
         .set(this.ready)
         .trunk(0.1, -0.98, 0.07)
         .hand(6.4, 22.0, -4.2)
         .elbow(0.9, -0.2, 0.4)
         .elbow2(-0.8, -0.6, 0.2)
         .both(gap)
         .way(1.5, 0.78, 0.1)
         .turned()
         .hips(0.62)
         .feet(1.0, 0.0, -4.6, 1.0, 0.0, 4.6)
         .lift(-3.4)
         .nod(-0.02)
         .hang(0.0)
         .body(0.0, 0.0, 0.0)
         .off(0.0, 0.0, 0.0, 0.0, 0.0, 0.0);
      this.viewCharge.set(this.viewReady).hand(8.8, -5.4, -13.4).both(gap).way(0.95, 1.08, 0.2);
      this.heavy = this.act(14.0, this.charge)
         .key(0.9, p -> p.trunk(-0.1, -0.86, 0.06).hand(5.4, 23.8, -4.6).elbow(1.0, 0.1, 0.1).elbow2(-1.0, 0.1, 0.1).way(1.5, 0.8, 0.5).turned().lift(-1.0))
         .eye(p -> p.hand(9.6, -2.4, -11.0).way(1.6, 1.25, 0.6))
         .key(
            2.8,
            p -> p.trunk(0.48, 0.28, -0.05)
               .hand(0.9, 16.4, -8.0)
               .elbow(0.8, -0.6, 0.2)
               .elbow2(-0.8, -0.6, 0.2)
               .way(0.04, -0.08, 1.05)
               .turned()
               .hips(-0.18)
               .feet(1.0, 0.0, 7.0, 1.0, 0.0, -5.8)
               .lift(-4.6)
         )
         .eye(p -> p.hand(5.2, -8.0, -17.0).way(-0.5, 0.44, 1.05))
         .key(4.4, p -> p.trunk(0.6, 0.92, -0.11).hand(-0.8, 13.0, -6.8).way(-0.95, -0.5, 0.95).turned().hips(-0.36).lift(-5.2))
         .eye(p -> p.hand(-1.6, -8.4, -16.0).way(-1.1, -0.02, 0.95))
         .key(7.2, p -> p.add(15, 0.03))
         .eye(p -> p.hand(-1.6, -8.8, -15.4).way(-1.12, 0.06, 0.9))
         .key(10.6, p -> {
            p.trunk(0.22, 0.12, -0.02).hand(1.4, 17.2, -7.4).way(0.1, 0.42, 1.2).hips(0.0).lift(-2.8);
            if (this.ready.is(12) < 0.5F) {
               p.hand(3.8, 17.2, -8.8).free(-4.6, 15.4, -6.6);
            }
         })
         .eye(p -> p.hand(5.4, -9.0, -15.8).way(0.02, 0.62, 1.0))
         .key(14.0, p -> p.set(this.ready))
         .eye(p -> p.set(this.viewReady))
         .hits(2.8, 1.0, 5.0, 2.4);
   }

   protected final void steps() {
      this.charge
         .set(this.ready)
         .trunk(0.18, -0.98, 0.04)
         .hand(9.4, 22.0, 4.4)
         .elbow(0.9, 0.0, 0.6)
         .way(2.05, 0.62, 1.2)
         .free(-0.6, 18.8, -9.6)
         .elbow2(-0.9, -0.4, 0.1)
         .shield(-0.02, 0.05, 0.0)
         .hips(0.62)
         .feet(1.0, 0.0, -4.8, 0.9, 0.0, 5.0)
         .lift(-3.6)
         .nod(-0.02)
         .off(0.8, 0.0, 1.0, -0.04, 0.08, 0.1);
      this.viewCharge.set(this.viewReady).hand(9.8, -5.0, -13.0).way(0.85, 1.1, 1.0).free(-6.4, -7.4, -16.8).shield(0.05, 0.05, 0.02);
      this.heavy = this.act(14.0, this.charge)
         .key(
            0.9,
            p -> p.trunk(0.04, -1.02, 0.05)
               .hand(9.2, 25.2, 1.8)
               .elbow(1.0, 0.2, 0.3)
               .way(1.75, 1.12, 1.3)
               .free(-3.6, 19.6, -8.8)
               .shield(-0.3, 0.1, 0.0)
               .lift(-2.0)
               .off(0.6, 0.2, -0.2, 0.16, -0.08, 0.06)
         )
         .eye(p -> p.hand(11.2, -2.6, -10.6).way(0.8, 1.3, 1.2).free(-9.4, -8.0, -15.4).shield(-0.05, 0.08, 0.0))
         .key(
            2.7,
            p -> p.trunk(0.46, 0.46, -0.06)
               .hand(3.2, 16.8, -9.8)
               .elbow(0.8, -0.6, 0.2)
               .way(0.03, -0.04, 1.05)
               .free(-9.6, 17.4, -0.8)
               .elbow2(-0.6, -0.4, 0.7)
               .shield(-1.4, 0.05, -0.18)
               .hips(-0.25)
               .feet(0.9, 0.0, 7.2, 1.0, 0.0, -5.8)
               .lift(-4.8)
               .off(0.6, -1.0, -0.6, 0.14, 0.04, -0.02)
         )
         .eye(p -> p.hand(5.4, -8.0, -17.2).way(-0.5, 0.44, 1.05).free(-13.0, -10.2, -12.8).shield(-0.45, 0.05, -0.12))
         .key(4.3, p -> p.trunk(0.56, 1.05, -0.12).hand(-2.2, 13.2, -7.8).way(-1.2, -0.52, 1.0).hips(-0.42).lift(-5.4))
         .eye(p -> p.hand(-1.8, -8.6, -16.0).way(-1.15, -0.02, 1.0))
         .key(7.0, p -> p.add(15, 0.03))
         .eye(p -> p.hand(-1.8, -9.0, -15.4).way(-1.15, 0.06, 0.9))
         .key(14.0, p -> p.set(this.ready))
         .eye(p -> p.set(this.viewReady))
         .hits(2.7, 1.0, 4.8, 2.3);
   }

   protected final void wheels(double gap) {
      this.charge
         .set(this.ready)
         .trunk(0.26, -1.1, 0.04)
         .hand(3.2, 16.4, -5.8)
         .elbow(0.9, -0.5, 0.2)
         .elbow2(-0.8, -0.6, 0.2)
         .both(gap)
         .turned()
         .way(2.35, 0.05, 0.2)
         .hips(0.62)
         .feet(1.4, 0.0, -4.4, 1.4, 0.0, 4.4)
         .lift(-3.8)
         .nod(-0.02)
         .hang(0.0)
         .body(0.0, 0.0, 0.0)
         .off(0.0, 0.0, 0.0, 0.0, 0.0, 0.0);
      this.viewCharge.set(this.viewReady).hand(9.2, -7.4, -13.6).both(gap).way(0.85, 0.75, 0.2);
      this.heavy = this.act(16.0, this.charge)
         .key(1.0, p -> p.trunk(0.16, -1.14, 0.05).hand(3.2, 17.6, -6.0).turned().way(2.2, 0.2, 0.1).lift(-3.0))
         .eye(p -> p.hand(11.4, -6.8, -11.2).way(1.6, 0.4, 0.1))
         .key(2.9, p -> p.trunk(0.24, 0.1, 0.0).hand(1.2, 17.4, -8.0).turned().way(0.1, 0.02, 0.0).hips(0.0).feet(1.0, 0.0, 3.4, 0.6, 0.0, -1.4).lift(-2.4))
         .eye(p -> p.hand(4.6, -8.8, -17.0).way(-0.18, 0.28, 0.0))
         .key(
            5.4,
            p -> p.trunk(0.16, 0.55, 0.05)
               .hand(0.8, 18.0, -7.8)
               .turned()
               .way(-0.35, 0.05, 0.0)
               .body(0.0, 0.0, -2.2)
               .feet(0.9, 2.6, 1.2, 0.2, 0.0, 0.0)
               .lift(0.0)
         )
         .eye(p -> p.hand(-2.0, -7.0, -15.4).way(-1.0, 0.06, 0.0))
         .key(8.8, p -> p.body(0.0, 0.0, -5.2))
         .eye(p -> p.hand(9.8, -7.4, -13.2).way(-4.9, 0.1, 0.0))
         .key(
            10.4,
            p -> p.trunk(0.34, 0.6, -0.06)
               .hand(0.6, 16.2, -7.4)
               .turned()
               .way(-0.55, -0.15, 0.3)
               .body(0.0, 0.0, -Math.PI * 2)
               .feet(1.3, 0.0, 4.4, 1.3, 0.0, -4.2)
               .lift(-3.6)
         )
         .eye(p -> p.hand(2.4, -9.0, -16.4).way(-6.7, 0.18, 0.3))
         .key(16.0, p -> p.set(this.ready).body(0.0, 0.0, -Math.PI * 2))
         .eye(p -> p.set(this.viewReady))
         .hits(2.9, 1.2, 10.4, 2.3)
         .wild();
   }
}
