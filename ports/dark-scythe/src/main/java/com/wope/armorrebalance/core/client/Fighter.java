package com.wope.armorrebalance.core.client;

import com.wope.armorrebalance.core.Settings;
import com.wope.armorrebalance.gear.Shape;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class Fighter {
   static final float MIDDLE = 0.9F;
   static final float U = 0.05859375F;
   public static final int HOP_TIME = 13;
   public static final int SLIDE_TIME = 18;
   public static final int ROLL_TIME = 10;
   public Style style;
   Shape shape;
   Shape shield;
   final Feet feet = new Feet();
   final Spring own = new Spring(0.42F, 0.5F);
   final Spring legs = new Spring(0.42F, 0.5F);
   final Spring[] arm = new Spring[]{new Spring(0.42F, 0.5F), new Spring(0.42F, 0.5F)};
   private final Spring ready = new Spring(0.22F, 0.55F);
   private final Spring low = new Spring(0.34F, 0.5F);
   private final Spring up = new Spring(0.42F, 0.46F);
   private final Spring falls = new Spring(0.2F, 0.55F);
   private final Spring one = new Spring(0.4F, 0.5F);
   private final Spring aim = new Spring(0.4F, 0.5F);
   final Spring guard = new Spring(0.55F, 0.46F);
   final Spring gather = new Spring(0.34F, 0.5F);
   final Spring eats = new Spring(0.4F, 0.5F);
   final Spring draw = new Spring(0.6F, 0.5F);
   final Spring loaded = new Spring(0.5F, 0.5F);
   final Spring shake = new Spring(0.4F, 0.62F);
   final Spring dip = new Spring(0.35F, 0.6F);
   final Spring there = new Spring(0.3F, 0.5F);
   final Spring hangs = new Spring(0.3F, 0.5F);
   public final Fighter.Going blow = new Fighter.Going();
   public final Fighter.Going trick = new Fighter.Going();
   Fighter.In last = new Fighter.In();
   public int calm = 200;
   public int air;
   public int slid = 99;
   public int hopped = 99;
   public int rolled = 99;
   private int steps;
   private int stop;
   int owes;
   int gathered;
   private boolean had;
   private boolean wasGround = true;
   private boolean hit;
   private boolean met;
   private boolean later;
   private double high;
   private double top;
   private float pitch;
   private float pitchO;
   private float side;
   private float sideO;
   private float slideYaw;
   private float whirl;
   private float whirlO;
   private float whirlBy;
   private int whirlTime;
   private int whirlLong;
   private final Vector3f whirlAxis = new Vector3f(-1.0F, 0.0F, 0.0F);
   private float bow;
   private float bowO;
   int twang;
   public int news;
   private float rests;
   private final Spring spell = new Spring(0.45F, 0.5F);
   private int holds = -1;
   private int held;
   boolean busyOther;
   boolean carries;
   private float loose;
   private float looseO;
   private Body body;
   private float solved = -1.0F;
   private final Clear clear = new Clear();
   private int ticks;

   public Fighter(Style style, Shape shape, Shape shield) {
      this.style = style;
      this.shape = shape;
      this.shield = shield;
      this.one.set(1.0F);
   }

   void takes(Style s, Shape weapon, Shape other) {
      boolean another = weapon != this.shape;
      if (other != this.shield) {
         this.hangs.set(0.0F);
      }

      this.shape = weapon;
      this.shield = other;
      if (s != this.style) {
         Pose from = this.pose(1.0F);
         Pose eye = this.eyes(1.0F);
         boolean was = this.had;
         this.style = s;
         this.blow.act = null;
         if (this.trick.on() && !this.trick.act.wild) {
            this.trick.act = null;
         }

         if (was) {
            this.blow.begin(s.takes, from.unwind(), eye, 1.0F);
         }

         this.holds = -1;
         this.spell.set(0.0F);
         this.steps = 0;
         this.solved = -1.0F;
      }

      if (another) {
         this.there.set(0.0F);
         this.blow.code = -1;
      }
   }

   private void begin(Fighter.Going g, Act a, float how) {
      Pose from = this.pose(1.0F);
      Pose eye = this.eyes(1.0F);
      if (a.wild) {
         float loose = this.loose(1.0F);

         for (int k = 2; k < 4; k++) {
            int i = k == 2 ? 19 : 22;
            Vector3f f = this.feet.foot(k, 1.0F, from, loose);
            from.v[i] = (k == 2 ? f.x : -f.x) - 1.9F;
            from.v[i + 1] = f.y;
            from.v[i + 2] = f.z;
         }

         from.v[25] = from.v[25] - this.feet.bob(1.0F) * (1.0F - loose);
      }

      from.unwind();
      g.begin(a, from, eye, 1.0F);
      g.most = how;
   }

   public int steps() {
      return this.steps;
   }

   boolean striking() {
      return this.blow.on() && this.blow.t < this.blow.act.len;
   }

   public Style style() {
      return this.style;
   }

   public void draws(Act a) {
      int code = this.blow.code;
      this.begin(this.blow, a, 1.0F);
      this.blow.code = code;
      this.met = false;
   }

   boolean may() {
      return this.rests <= 0.0F && (!this.blow.on() || this.blow.t >= this.blow.act.free);
   }

   private boolean swings() {
      return this.blow.on() && this.block() && (this.blow.act == this.style.takes || this.blow.code >= 0 && this.blow.code != 24 && this.blow.code != 22);
   }

   private boolean block() {
      return this.style.block.v[12] < 0.5F;
   }

   int next() {
      Fighter.In in = this.last;
      if (this.owes > 0) {
         return 22;
      } else if (!in.ground && this.air > 2 && in.moved.y < -0.08) {
         return 21;
      } else if (in.sprinting && this.calm > 12 && in.moved.horizontalDistance() > 0.15) {
         return 20;
      } else {
         return this.calm <= 34 && this.style.chain.length != 0 ? this.steps % this.style.chain.length : 0;
      }
   }

   void strike(int code) {
      Act a = this.style.blow(code);
      if (a != null) {
         this.rests = 0.0F;
         if (code < this.style.chain.length) {
            this.steps = code + 1;
         } else if (code != 20 && code != 22) {
            this.steps = 0;
         } else {
            this.steps = 1;
         }

         if (code == 22) {
            this.owes = 0;
         }

         this.begin(this.blow, a, 1.0F);
         this.blow.code = code;
         this.met = false;
         this.gathered = 0;
         this.calm = 0;
         if (code != 25) {
            this.news |= 1;
         }
      }
   }

   void dig() {
      if (this.style.dig != null && (this.may() || this.blow.code < 0)) {
         this.strike(25);
      }
   }

   public void meets() {
      this.hit = true;
   }

   public void power(int n) {
      Act a = n == 0 ? this.style.power : (this.style.holds != null && this.guards(1.0F) > 0.5F ? this.style.holds : this.style.guard);
      if (a != null && (n != 1 || !this.striking())) {
         if (n == 0 && this.style.rebounds && this.blow.on() && this.blow.act == this.style.plunge && this.blow.t < this.blow.act.hit + 0.6F) {
            this.later = true;
         } else {
            this.begin(this.blow, a, 1.0F);
            this.calm = 0;
            if (n == 0 && this.style.slams) {
               this.hit = true;
            }
         }
      }
   }

   void shoots() {
      this.power(0);
      this.bow = this.bowO = 0.0F;
      this.twang = 6;
   }

   void eases() {
      if (this.bow > 0.0F) {
         this.begin(this.blow, this.style.takes, 1.0F);
         this.bow = this.bowO = 0.0F;
      }
   }

   public float bow(float pt) {
      return this.bow <= 0.0F ? 0.0F : Mth.lerp(pt, this.bowO, this.bow);
   }

   public boolean cuts() {
      return this.trail(1.0F) >= 1.0F;
   }

   public boolean runs() {
      return this.last.sprinting && this.last.ground && this.last.moved.horizontalDistance() > 0.12;
   }

   public void parry() {
      this.owes = Math.max(this.owes, 40);
      if (this.style.parry != null) {
         this.begin(this.blow, this.style.parry, 1.0F);
         this.calm = 0;
         this.shake.speed += 0.5F;
      }
   }

   public void owed() {
      this.owes = Math.max(this.owes, 40);
   }

   public void broken() {
      if (this.style.broken != null) {
         this.begin(this.blow, this.style.broken, 1.0F);
         this.calm = 0;
         this.shake.speed += 0.9F;
      }
   }

   public void skill(int n) {
      this.holds = -1;
      Act a = n >= 0 && n < this.style.skills.length ? this.style.skills[n] : null;
      if (a != null) {
         this.owes = 0;
         this.begin(this.blow, a, 1.0F);
         if (a.axis != null) {
            this.whirl(a.axis, (float) (Math.PI * 2) * a.turns, Math.max(2, Math.round(a.len) - 1));
         }

         this.calm = 0;
         if (a.hit >= 0.0F) {
            this.news |= 1;
         }
      }
   }

   public void holds(int n) {
      this.holds = n >= 0 && n < this.style.gathers.length && this.style.gathers[n] != null ? n : -1;
      if (this.holds >= 0) {
         this.held = this.holds;
      }
   }

   boolean casts() {
      return this.holds >= 0 || this.blow.on();
   }

   public void roll(float way) {
      if (this.style.roll != null) {
         this.begin(this.trick, this.style.roll, 1.0F);
         this.blow.lets(this.style, 5.0F);
         this.rolled = 0;
         this.slid = this.hopped = 99;
         this.gathered = 0;
         this.whirl(new Vector3f(-Mth.cos(way), 0.0F, -Mth.sin(way)), (float) (Math.PI * 2), 9);
      }
   }

   public void hop(float way, boolean straight) {
      if (this.style.hop != null) {
         this.begin(this.trick, this.style.hop, 1.0F);
         this.hopped = 0;
         this.slid = 99;
         if (straight) {
            this.whirl(new Vector3f(1.0F, 0.0F, 0.0F), (float) (Math.PI * 2), 12);
         } else {
            this.whirl(new Vector3f(-Mth.cos(way), 0.0F, -Mth.sin(way)), (float) (Math.PI * 2), 12);
         }
      }
   }

   public void slide(float yaw) {
      if (this.style.slide != null) {
         this.begin(this.trick, this.style.slide, 1.0F);
         this.slid = 0;
         this.hopped = 99;
         this.slideYaw = yaw;
      }
   }

   void ends() {
      if (this.slid < 18) {
         this.slid = 99;
         if (this.trick.on()) {
            this.trick.t = Math.max(this.trick.t, this.trick.act.len + this.trick.act.hold);
         }
      }
   }

   private void whirl(Vector3f axis, float by, int ticks) {
      this.whirlAxis.set(axis);
      this.whirlBy = by;
      this.whirlTime = 0;
      this.whirlLong = ticks;
      this.whirl = this.whirlO = 0.0F;
   }

   private void lands(double fell) {
      if (!(fell < 1.6) && this.slid >= 18) {
         float k = V.clamp((fell - 0.8) / 3.6, 0.3, 1.0);
         this.dip.speed += 0.55F * k;
         this.news |= 4;
         if (this.style.land != null) {
            this.begin(this.trick, this.style.land, k);
         }
      }
   }

   public void tick(Fighter.In in) {
      boolean mine = in.armed && !in.lies;
      if (mine && !this.had) {
         this.snap(in);
         this.there.set(0.0F);
         this.hangs.set(0.0F);
      }

      if (this.rolled < 99) {
         this.rolled++;
      }

      this.had = mine;
      this.last = in;
      this.pitchO = this.pitch;
      this.sideO = this.side;
      this.pitch = in.pitch;
      this.side = in.headYaw;
      this.news = 0;
      this.calm = !this.striking() && this.holds < 0 && !(in.draw > 0.0F) ? Math.min(this.calm + 1, 999) : 0;
      this.bowO = this.bow;
      this.bow = in.draw > 0.0F && mine ? in.draw * 20.0F : 0.0F;
      if (this.bow <= this.bowO && this.bow < 20.0F) {
         this.bowO = 0.0F;
      }

      if (this.twang > 0) {
         this.twang--;
      }

      if (this.slid < 99) {
         this.slid++;
      }

      if (this.hopped < 99) {
         this.hopped++;
      }

      if (this.owes > 0) {
         this.owes--;
      }

      boolean feels = in.free && !in.water && !in.sitting && !in.lies;
      if (!in.ground && feels) {
         this.air++;
         this.high = this.high + in.moved.y;
         this.top = Math.max(this.top, this.high);
      } else {
         if (in.ground && !this.wasGround && feels && mine) {
            this.lands(this.top - this.high);
         }

         this.air = 0;
         this.high = this.top = 0.0;
      }

      this.wasGround = in.ground;
      if (!feels || !mine) {
         if (this.trick.on() && this.trick.t < this.trick.act.len) {
            this.trick.t = this.trick.act.len + this.trick.act.hold;
         }

         this.slid = this.hopped = 99;
      }

      if (!mine) {
         this.blow.act = null;
         this.owes = this.gathered = 0;
         this.rests = 0.0F;
         this.later = false;
         this.holds = -1;
      }

      if (this.rests > 0.0F) {
         this.rests = this.rests - in.rate;
      }

      if (in.guards && this.swings() && this.blow.t < this.blow.act.len && (this.blow.act.hit < 0.0F || this.met && this.blow.t >= this.blow.act.hit + 0.8F)) {
         this.rests = Math.max(this.rests, this.blow.code < 0 ? 0.0F : this.blow.act.free - this.blow.t);
         this.blow.lets(this.style, 3.0F);
      }

      if (in.gathers && mine) {
         if (++this.gathered == 14) {
            this.news |= 16;
            this.shake.speed += 0.25F;
         }

         this.calm = 0;
         if (this.blow.on() && this.blow.act != this.style.wind && this.may()) {
            this.begin(this.blow, this.style.wind, 1.0F);
         }
      } else {
         this.gathered = 0;
         if (this.blow.on() && this.blow.act == this.style.wind) {
            this.blow.lets(this.style, 6.0F);
         }
      }

      float rate = 1.0F;
      if (this.blow.on() && this.hit && this.blow.act.hit >= 0.0F && this.blow.t >= this.blow.act.hit - 0.01F) {
         this.hit = false;
         this.stop = this.blow.act.force > 1.4F ? 3 : 2;
         this.news |= 2;
         this.shake.speed = this.shake.speed + 0.55F * this.blow.act.force;
      }

      if (this.later) {
         this.stop = Math.min(this.stop, 1);
      }

      if (this.stop > 0) {
         this.stop--;
         rate = 0.22F;
      }

      if (this.blow.code >= 0) {
         rate *= in.rate;
      }

      this.blow.tick(rate);
      if (this.blow.on() && this.blow.code >= 0 && !this.met && this.blow.act.hit >= 0.0F && this.blow.t >= this.blow.act.hit) {
         this.met = true;
         this.news |= 8;
      }

      if (this.blow.on() && in.sprinting && this.blow.t > this.blow.act.len) {
         this.blow.t = Math.max(this.blow.t, this.blow.act.len + this.blow.act.hold);
      }

      if (!this.blow.on()) {
         this.hit = false;
      }

      this.trick.tick(1.0F);
      if (this.trick.on() && this.trick.act == this.style.land && in.moved.horizontalDistance() > 0.09 && this.trick.t > 4.0F) {
         this.trick.t = Math.max(this.trick.t, this.trick.act.len + this.trick.act.hold);
      }

      if (this.later && (!this.blow.on() || this.blow.t >= this.blow.act.hit + 0.6F)) {
         this.later = false;
         this.blow.t = Math.max(this.blow.t, this.blow.act == null ? 0.0F : this.blow.act.hit + 0.6F);
         this.power(0);
      }

      this.looseO = this.loose;
      this.loose = Math.max(this.wild(1.0F), this.loose - 0.2F);
      this.whirlO = this.whirl;
      if (this.whirlBy != 0.0F) {
         this.whirl = this.whirlBy * V.smooth((double)(++this.whirlTime) / this.whirlLong);
         if (this.whirlTime > this.whirlLong) {
            this.whirl = this.whirlO = 0.0F;
            this.whirlBy = 0.0F;
         }
      }

      boolean trickles = this.trick.on() && this.trick.act.wild && this.trick.t < this.trick.act.len;
      double v = in.moved.horizontalDistance();
      boolean walks = feels && in.ground && v > 0.022 && this.slid >= 18 && (!trickles || this.trick.act == this.style.land);
      boolean runs = walks && in.sprinting && v > 0.12;
      this.ready.tick((this.calm >= 70 || in.carries || this.blow.code == 25) && !this.style.busy(in) ? 0.0F : 1.0F);
      this.eats.tick(in.eats > 0 ? 1.0F : 0.0F);
      this.low.tick(in.sneaking && this.slid >= 18 && this.rolled >= 10 ? 1.0F : 0.0F);
      this.up.tick(feels && !in.ground && this.air > 1 ? 1.0F : 0.0F);
      this.falls.tick(in.moved.y < -0.38 ? 1.0F : 0.0F);
      this.one.tick(!in.usesOther && in.armed && !this.busyOther ? 1.0F : 0.0F);
      this.spell.tick(this.holds >= 0 ? 1.0F : 0.0F);
      this.aim
         .tick(
            (!this.blow.on() || !(this.blow.t < this.blow.act.len + 2.0F)) && this.holds < 0
               ? Math.max(share(this.gather, 1.0F), this.style.aims(this, 1.0F))
               : 1.0F
         );
      if (in.guards) {
         if (this.block()) {
            this.guard.tick(1.0F, 0.9F, 0.55F);
         } else {
            this.guard.tick(1.0F, 0.7F, 0.5F);
         }

         if (this.guard.at > 1.0F) {
            this.guard.at = 1.0F;
            this.guard.speed = 0.0F;
         }
      } else {
         this.guard.tick(0.0F);
      }

      this.gather.tick(in.gathers && mine && this.may() ? 1.0F : 0.0F);
      this.draw.tick(in.draw);
      if (in.draw == 0.0F && this.draw.at < 0.02F) {
         this.draw.set(0.0F);
      }

      this.loaded.tick(in.loaded ? 1.0F : 0.0F);
      this.own.tick(mine && !in.theirs ? 1.0F : 0.0F);
      this.legs.tick(mine && !in.theirs && !in.sitting && !in.water ? 1.0F : 0.0F);
      if (!in.bears && !in.carries || !in.works && !in.uses) {
         this.arm[0].tick(mine && !in.uses ? 1.0F : 0.0F);
      } else {
         this.arm[0].tick(0.0F, 1.1F, 0.55F);
      }

      this.arm[1].tick(mine && !in.usesOther ? 1.0F : 0.0F);
      this.there.tick(mine && !in.uses ? 1.0F : 0.0F);
      this.hangs.tick(mine ? 1.0F : 0.0F);
      this.shake.tick(0.0F);
      this.dip.tick(0.0F);
      this.feet.tick(in, walks, runs, this.pose(1.0F).v[18], this.blow.on() || this.trick.on());
      this.ticks++;
      this.solved = -1.0F;
   }

   public float drawn(float pt) {
      return share(this.draw, pt);
   }

   public float loaded(float pt) {
      return share(this.loaded, pt);
   }

   public float guards(float pt) {
      return share(this.guard, pt);
   }

   public Pose over(Pose p, Pose with, float how, float pt) {
      return Pose.over(p, with, how, how * (1.0F - share(this.up, pt)) * (1.0F - this.feet.going(pt)));
   }

   private boolean strange() {
      return this.carries && !this.block();
   }

   private boolean keeps(Act a) {
      return this.carries && (!this.block() || a.style != this.style);
   }

   private void snap(Fighter.In in) {
      this.last = in;
      this.blow.act = this.trick.act = null;
      this.calm = 200;
      this.ready.set(0.0F);
      this.low.set(in.sneaking ? 1.0F : 0.0F);
      this.up.set(in.ground ? 0.0F : 1.0F);
      this.aim.set(0.0F);
      this.draw.set(in.draw);
      this.guard.set(in.guards ? 1.0F : 0.0F);
      this.gather.set(0.0F);
      this.spell.set(0.0F);
      this.holds = -1;
      this.loaded.set(in.loaded ? 1.0F : 0.0F);
      this.wasGround = in.ground;
      this.high = this.top = 0.0;
      this.one.set(this.busyOther ? 0.0F : 1.0F);
      this.loose = this.looseO = 0.0F;
      this.solved = -1.0F;
   }

   private Pose base(float pt) {
      Pose p = this.base(this.style, pt);
      return this.strange() ? p.shields(this.base(Styles.bare(), pt), 1.0F) : p;
   }

   private Pose base(Style style, float pt) {
      float rd = share(this.ready, pt);
      float lo = share(this.low, pt);
      float g = this.feet.going(pt);
      float r = this.feet.running(pt) * g;
      float a = this.feet.angle(pt);
      float u = share(this.up, pt);
      float time = this.last.time - 1 + pt;
      Pose p = Pose.mix(style.stand, style.ready, rd);
      if (lo > 0.0F) {
         p = Pose.mix(p, style.low, lo);
      }

      style.breathe(p, time, 1.0F - rd);
      if (g > 0.0F) {
         style.walk(p, a, g);
      }

      if (r > 0.0F) {
         Pose q = style.runs(a);
         if (rd > 0.0F) {
            q = Pose.over(q, p, 0.55F * rd, 0.0F);
         }

         p = Pose.mix(p, q, r);
      }

      if (u > 0.0F) {
         Pose q = Pose.mix(style.air, style.fall, share(this.falls, pt));
         style.breathe(q, time * 3.0F, 0.0F);
         p = Pose.mix(p, q, u);
      }

      float s = share(this.guard, pt);
      if (s > 0.0F && (!this.strange() || style != this.style)) {
         Pose q = new Pose(style.block);
         style.breathe(q, time, 0.0F);
         p = Pose.past(p, q, s, s * (1.0F - u)).regrips(p, q, s);
      }

      s = share(this.gather, pt);
      if (s > 0.0F) {
         Pose q = new Pose(style.charge);
         this.trembles(q, time);
         p = Pose.past(p, q, s, s * (1.0F - u) * (1.0F - 0.7F * g));
      }

      return p;
   }

   private void trembles(Pose q, float time) {
      float k = 0.1F + 0.16F * Math.min(1.0F, this.gathered / 14.0F);
      q.v[0] = q.v[0] + k * Mth.sin(time * 3.1F);
      q.v[1] = q.v[1] + k * Mth.sin(time * 4.3F + 1.0F);
      q.v[15] = q.v[15] + 0.02F * Mth.sin(time * 0.3F);
   }

   private static float share(Spring s, float pt) {
      return V.clamp(s.get(pt), 0.0, 1.0);
   }

   public Pose pose(float pt) {
      Pose p = this.base(pt);
      float tw = this.trick.weight(pt);
      float wild = 0.0F;
      Pose stands = p;
      if (tw > 0.0F) {
         p = Pose.past(p, this.trick.pose(pt, false), tw, tw);
         if (!this.trick.act.wild) {
            this.trick.steps(pt, stands, this.trick.most, p);
         }

         if (this.keeps(this.trick.act)) {
            p.shields(stands, 1.0F);
         }
      }

      float q = share(this.spell, pt);
      if (q > 0.0F && this.style.gathers.length > this.held && this.style.gathers[this.held] != null) {
         Pose g = new Pose(this.style.gathers[this.held]);
         this.style.breathe(g, (this.last.time - 1 + pt) * 4.0F, 0.0F);
         Pose was = p;
         p = Pose.over(p, g, q, q * (1.0F - share(this.up, pt)) * (1.0F - this.feet.going(pt)) * (1.0F - tw));
         if (this.carries && (!this.block())) {
            p.shields(was, 1.0F);
         }
      }

      float w = this.blow.weight(pt);
      if (w > 0.0F) {
         float l = this.blow.act.wild ? w : w * (1.0F - share(this.up, pt)) * (1.0F - tw);
         stands = p;
         p = Pose.past(p, this.blow.pose(pt, false), w, l);
         if (!this.blow.act.wild) {
            this.blow.steps(pt, stands, (1.0F - share(this.up, pt)) * (1.0F - tw), p);
         }

         if (this.keeps(this.blow.act)) {
            p.shields(stands, 1.0F);
         }

         if (share(this.guard, pt) > 0.0F && this.swings()) {
            p.shields(this.style.block, share(this.guard, pt));
         }
      }

      if (this.slid < 22 && tw > 0.0F) {
         p.v[18] = V.mix(tw, p.v[18], Mth.clamp(V.wrap((float)Math.toRadians(Mth.wrapDegrees(this.slideYaw - this.last.body))), -1.4F, 1.4F));
      }

      p = this.style.tune(p, this, pt);
      p.v[12] = p.v[12] * share(this.one, pt);
      return p;
   }

   Pose eyes(float pt) {
      float g = this.feet.going(pt);
      float r = this.feet.running(pt) * g;
      float time = this.last.time - 1 + pt;
      Pose p = this.style.looks(share(this.ready, pt), g, r, share(this.up, pt), this.feet.angle(pt), time);
      if (share(this.guard, pt) > 0.0F && !this.strange()) {
         p = this.style.guards(p, share(this.guard, pt), g, this.feet.angle(pt), time);
      }

      if (share(this.gather, pt) > 0.0F) {
         Pose q = new Pose(this.style.viewCharge);
         this.trembles(q, time);
         p = Pose.mix(p, q, share(this.gather, pt));
      }

      if (this.strange()) {
         Style b = Styles.bare();
         Pose q = b.looks(share(this.ready, pt), g, r, share(this.up, pt), this.feet.angle(pt), time);
         p.shields(share(this.guard, pt) > 0.0F ? b.guards(q, share(this.guard, pt), g, this.feet.angle(pt), time) : q, 1.0F);
      }

      float w = this.trick.weight(pt);
      Pose was = p;
      if (w > 0.0F) {
         p = Pose.over(p, this.trick.pose(pt, true), w, w);
         if (this.keeps(this.trick.act)) {
            p.shields(was, 1.0F);
         }
      }

      w = share(this.spell, pt);
      if (w > 0.0F && this.style.gathers.length > this.held && this.style.gathers[this.held] != null) {
         p = Pose.over(
            p,
            this.style.viewGathers.length > this.held && this.style.viewGathers[this.held] != null
               ? this.style.viewGathers[this.held]
               : this.style.eyes(this.style.gathers[this.held]),
            w,
            w
         );
      }

      if (w > 0.0F && this.carries && (!this.block())) {
         p.shields(was, 1.0F);
      }

      w = this.blow.weight(pt);
      if (w > 0.0F) {
         p = Pose.over(p, this.blow.pose(pt, true), w, w);
         if (this.keeps(this.blow.act)) {
            p.shields(was, 1.0F);
         }
      }

      if (w > 0.0F && share(this.guard, pt) > 0.0F && this.swings()) {
         p.shields(this.style.viewBlock, share(this.guard, pt));
      }

      p = this.style.tuneEye(p, this, pt);
      p.v[12] = p.v[12] * share(this.one, pt);
      return p;
   }

   private float loose(float pt) {
      return Math.max(this.wild(pt), Mth.lerp(pt, this.looseO, this.loose));
   }

   private float wild(float pt) {
      return Math.max(this.trick.on() && this.trick.act.wild ? this.trick.weight(pt) : 0.0F, this.blow.on() && this.blow.act.wild ? this.blow.weight(pt) : 0.0F);
   }

   Body body(float pt) {
      if (this.solved == pt && this.body != null) {
         return this.body;
      } else {
         this.clear.time = this.ticks + pt;
         this.body = this.body(this.pose(pt), pt);
         this.clear.time = -1.0;
         this.solved = pt;
         return this.body;
      }
   }

   Body body(Pose p, float pt) {
      float k = share(this.aim, pt);
      float down = V.clamp(Math.toRadians(Mth.lerp(pt, this.pitchO, this.pitch)), -1.1, 1.0) * k;
      float across = V.clamp(Math.toRadians(Mth.lerp(pt, this.sideO, this.side)), -0.8, 0.8) * k;
      Body b = new Body(p, this.feet, this.style, this.shape, this.shield, Settings.clear() ? this.clear : null, pt, down, across, this.loose(pt));
      float w = Mth.lerp(pt, this.whirlO, this.whirl);
      if (w != 0.0F) {
         b.whole.rotateAxis(w, this.whirlAxis);
      }

      return b;
   }

   /** 1 for a somersault ahead, -1 for one backwards, less for one to the side. */
   float forward() {
      return -this.whirlAxis.x;
   }

   boolean tumbles() {
      return this.whirlBy != 0.0F;
   }

   Body earlier(float pt, float back) {
      float c = this.blow.clock(pt) - back;
      Pose q = this.blow.when(c, false);
      Pose p = Pose.over(this.pose(pt), q, 1.0F, 0.0F);
      p.v[29] = q.v[29];
      p.v[12] = p.v[12] * share(this.one, pt);
      return this.body(p, pt);
   }

   Pose earlierEye(float pt, float back) {
      return this.blow.when(this.blow.clock(pt) - back, true);
   }

   float trail(float pt) {
      if (this.blow.on() && !(this.blow.act.to < 0.0F)) {
         float c = this.blow.clock(pt);
         return c < this.blow.act.from || c > this.blow.act.to + 1.6F ? 0.0F : (c <= this.blow.act.to ? 1.0F : 1.0F - (c - this.blow.act.to) / 1.6F);
      } else {
         return 0.0F;
      }
   }

   Fighter.View view(float pt) {
      Pose p = this.eyes(pt);
      Vector3f h = new Vector3f(p.v[0], p.v[1], p.v[2]);
      Vector3f o = new Vector3f(p.v[6], p.v[7], p.v[8]);
      float both = V.clamp(p.v[12], 0.0, 1.0);
      o.lerp(p.w.transform(this.style.second(p, this.shape)).mul(this.style.eyeSize).add(h), both);
      return new Fighter.View(h, o, new Quaternionf(p.w), new Quaternionf(p.o), p.v[14], V.smooth(Math.max(both, p.v[31])));
   }

   static Quaternionf axes(Vector3f h, int k) {
      Vector3f elbow = new Vector3f(k * 11.5F + (h.x - k * 9.5F) * 0.45F, Math.min(h.y - 7.0F, -17.0F), Math.max(h.z + 9.0F, -5.0F));
      if (h.y > -3.0F) {
         float u = V.smooth((h.y + 3.0F) / 4.0F);
         elbow.lerp(new Vector3f(h.x + k * 3.2F, h.y - 9.0F, h.z + 5.0F), u);
      }

      Vector3f y = new Vector3f(h).sub(elbow).normalize().negate();
      Vector3f b = new Vector3f(k * 0.45F, 0.1F, 1.0F);
      b.sub(new Vector3f(y).mul(b.dot(y))).normalize();
      return new Quaternionf().setFromNormalized(new Matrix3f(new Vector3f(y).cross(b), y, b)).normalize().rotateZ((float) Math.PI);
   }

   public static final class Going {
      public Act act;
      Pose start;
      Pose startEye;
      public float t;
      public float was;
      float most = 1.0F;
      int code = -1;

      void begin(Act a, Pose from, Pose eye, float how) {
         this.act = a;
         this.start = from;
         this.startEye = eye;
         this.t = this.was = 0.0F;
         this.most = how;
         this.code = -1;
      }

      float clock(float pt) {
         return Mth.lerp(pt, this.was, this.t);
      }

      public boolean on() {
         return this.act != null;
      }

      float weight(float pt) {
         return this.act == null ? 0.0F : this.most * (1.0F - V.smooth((this.clock(pt) - this.act.len - this.act.hold) / this.act.back));
      }

      Pose pose(float pt, boolean eye) {
         return this.when(this.clock(pt), eye);
      }

      Pose when(float c, boolean eye) {
         Pose p = this.act.at(Math.max(0.0F, c), eye ? this.startEye : this.start, eye);
         return c >= this.act.len ? p.unwind() : p;
      }

      void steps(float pt, Pose base, float share, Pose to) {
         if (this.act != null && !(share <= 0.01F)) {
            float c = this.clock(pt);
            float d = 0.3F;
            Pose a = this.when(c - d, false);
            Pose b = this.when(c + d, false);
            float wa = c - d < 0.0F ? 0.0F : this.fades(c - d);
            float wb = this.fades(c + d);

            for (int i : new int[]{19, 22}) {
               float x = wb * (b.v[i] - base.v[i]) - wa * (a.v[i] - base.v[i]);
               float z = wb * (b.v[i + 2] - base.v[i + 2]) - wa * (a.v[i + 2] - base.v[i + 2]);
               if (c - d < 0.0F) {
                  z = 0.0F;
                  x = 0.0F;
               }

               float v = (float)Math.sqrt(x * x + z * z) / (2.0F * d);
               to.v[i + 1] = to.v[i + 1] + share * 2.0F * v / (v + 1.4F);
            }
         }
      }

      private float fades(float c) {
         return 1.0F - V.smooth((c - this.act.len - this.act.hold) / this.act.back);
      }

      void lets(Style s, float back) {
         if (this.act != null) {
            if (this.t >= this.act.len) {
               this.t = Math.max(this.t, this.act.len + this.act.hold);
            } else {
               Pose p = this.pose(1.0F, false);
               Pose e = this.pose(1.0F, true);
               Act a = new Act(s, 0.5F, p).key(0.5, q -> {}).eye(q -> q.set(e)).free(0.0).rests(0.0, back);
               a.wild = this.act.wild;
               a.kicks = this.act.kicks;
               this.begin(a, p, e, this.most);
            }
         }
      }

      public void tick(float rate) {
         this.was = this.t;
         if (this.act != null) {
            this.t += rate;
            if (this.was >= this.act.len + this.act.hold + this.act.back) {
               this.act = null;
            }
         }
      }
   }

   public static final class In {
      public Vec3 moved = Vec3.ZERO;
      public boolean armed;
      public boolean ground = true;
      public boolean sneaking;
      public boolean sprinting;
      public boolean water;
      public boolean sitting;
      public boolean lies;
      public boolean free = true;
      public boolean loaded;
      public boolean mining;
      public boolean guards;
      public boolean gathers;
      public boolean theirs;
      public boolean uses;
      public boolean usesOther;
      public boolean bears;
      public boolean works;
      public boolean carries;
      public int eats;
      public float pitch;
      public float headYaw;
      public float turned;
      public float body;
      public float draw;
      public float rate = 1.0F;
      public int time;
   }

   record View(Vector3f right, Vector3f other, Quaternionf weapon, Quaternionf shield, float slip, float seen) {
   }
}
