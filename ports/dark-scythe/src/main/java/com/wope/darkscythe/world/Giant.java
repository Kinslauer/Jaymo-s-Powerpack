package com.wope.darkscythe.world;

import net.minecraft.world.entity.EntitySpawnReason;
import com.wope.armorrebalance.core.Foes;
import com.wope.armorrebalance.core.skill.Cast;
import com.wope.armorrebalance.core.skill.Fx;
import com.wope.armorrebalance.core.skill.Hits;
import com.wope.armorrebalance.core.skill.Later;
import com.wope.armorrebalance.core.skill.Look;
import com.wope.armorrebalance.core.skill.Skills;
import com.wope.armorrebalance.world.Foe;
import com.wope.armorrebalance.world.Move;
import com.wope.darkscythe.Lent;
import com.wope.darkscythe.core.SetArmor;
import com.wope.darkscythe.Deeds;
import com.wope.darkscythe.Souls;
import com.wope.darkscythe.core.Core;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Entity.MoveFunction;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier.Builder;
import net.minecraft.world.entity.ai.control.BodyRotationControl;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public final class Giant extends Servant {
   public static final float SIZE = 1.4F;
   public static final int LIVES = 900;
   static final double WIDE = 2.2;
   static final double HIGH = 8.6;
   static final double RIDDEN = 10.3;
   static final double STEP = 3.0;
   static final double FAST = 0.219;
   static final double STRIDE = 7.437;
   public static final double REACH = 8.6;
   public static final double HOUR = 12.0;
   private static final float HIDE = 0.35F;
   static final int SITS = 47;
   static final int SEATED = 54;
   static final int DOWN = 26;
   private static final Vector3f PALM = new Vector3f(-10.0F, 0.0F, -24.0F);
   private static final Vector3f STAFF = new Vector3f(47.0F, 0.0F, -14.0F);
   private static final Vector3f SEAT = new Vector3f(8.0F, 96.5F, 16.0F);
   private static final Vector3f TIP = new Vector3f(37.0F, 60.0F, -45.0F);
   private static final double DEEP = 0.62;
   private static final List<Move> MOVES = List.of(
      new Move("rise", 68, (f, t, x) -> ((Giant)f).comes(t)).asked().firm(),
      new Move("reap", 46, (f, t, x) -> ((Giant)f).reaps(t)).asked().firm(),
      new Move("slam", 52, (f, t, x) -> ((Giant)f).falls(t, x)).asked().firm(),
      new Move("hour", 70, (f, t, x) -> ((Giant)f).tolls(t)).asked().firm(),
      new Move("ends", 74, (f, t, x) -> ((Giant)f).goes(t)).asked().firm()
   );
   private double fast;
   private double fell;
   private int pause;
   private int blow;
   private int wanted;
   private boolean told;
   private double blade;
   private final Set<Integer> met = new HashSet<>();
   private Deeds.Hour hour;
   private float turns;
   private float turnsO;
   private int sat = 99;
   private Vec3 from = Vec3.ZERO;

   public Giant(EntityType<? extends Giant> t, Level l) {
      super(t, l);
      this.blocksBuilding = false;
   }

   static Builder numbers() {
      return Foe.numbers(40.0, 13.0, 0.2, 0.0).add(Attributes.KNOCKBACK_RESISTANCE, 1.0);
   }

   public List<Move> moves() {
      return MOVES;
   }

   public Look look() {
      return Souls.BONE;
   }

   public int dying() {
      return 74;
   }

   protected void registerGoals() {
   }

   protected BodyRotationControl createBodyControl() {
      return new BodyRotationControl(this) {
         public void clientTick() {
            Giant.this.yBodyRot = Giant.this.getYRot();
         }
      };
   }

   public static Giant hers(Player p) {
      if (p.getVehicle() instanceof Giant g && g.of(p)) {
         return g;
      } else if (p.level() instanceof ServerLevel l) {
         Iterator var6 = l.getEntities(DeathWorld.GIANT, g -> g.isAlive() && !g.isRemoved() && g.of(p) && !g.does("ends")).iterator();
         return var6.hasNext() ? (Giant)var6.next() : null;
      } else {
         return null;
      }
   }

   static boolean call(ServerPlayer p) {
      ServerLevel l = p.level();
      Vec3 at = null;
      float yaw = 0.0F;
      if (shapes(null, l, p.getBoundingBox().deflate(0.1, 0.0, 0.1).move(0.0, 0.5, 0.0).expandTowards(0.0, 8.5, 0.0)).isEmpty()) {
         for (float off : new float[]{0.0F, 30.0F, -30.0F, 60.0F, -60.0F, 90.0F, -90.0F, 130.0F, -130.0F, 180.0F}) {
            float y = p.getYRot() + off;
            Vec3 feet = p.position().subtract(Bones.out(PALM, y));
            Vec3 floor = Cast.floor(l, feet.add(0.0, 1.6, 0.0));
            if (!(Math.abs(floor.y - p.getY()) > 2.4)
               && shapes(null, l, new AABB(floor, floor).inflate(1.3, 0.0, 1.3).expandTowards(0.0, 10.3, 0.0).setMinY(floor.y + 1.7)).isEmpty()) {
               at = floor;
               yaw = y;
               break;
            }
         }
      }

      Giant g = at == null ? null : DeathWorld.GIANT.create(l, EntitySpawnReason.MOB_SUMMONED);
      if (g == null) {
         p.sendOverlayMessage(Component.translatable("message.darkscythe.no_room"));
         l.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ROOTED_DIRT_BREAK, SoundSource.PLAYERS, 1.0F, 0.5F);
         return false;
      } else {
         g.belongs(p);
         g.life = 900;
         g.snapTo(at.x, at.y, at.z, yaw, 0.0F);
         g.yBodyRot = g.yHeadRot = yaw;
         g.begin("rise");
         l.addFreshEntity(g);
         p.startRiding(g, true, false);
         Skills.rests(p, 900);
         return true;
      }
   }

   @Override
   public boolean buried() {
      return this.does("rise") || this.does("ends");
   }

   private void sound(Vec3 at, SoundEvent s, double loud, double pitch) {
      this.level().playSound(null, at.x, at.y, at.z, s, SoundSource.PLAYERS, (float)loud, (float)pitch);
   }

   private void earth(Vec3 at, int n, double wide, double fast) {
      BlockPos b = BlockPos.containing(at.x, at.y - 0.4, at.z);
      BlockState s = this.level().getBlockState(b);
      if (!s.isAir()) {
         this.world()
            .sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), at.x, at.y + 0.2, at.z, n, wide, 0.15, wide, fast);
      }
   }

   private Vec3 spot(Vector3f p) {
      return this.position().add(Bones.out(p, this.getYRot()));
   }

   private void comes(int t) {
      Vec3 at = this.position();
      if (t == 0) {
         Fx.quake(this.world(), Souls.BONE, at, 4.0);
         Fx.smoke(this.world(), Souls.SMOKE, at.add(0.0, 0.3, 0.0), 2.6, 22, 34);
         Fx.shake(this.world(), at, 30.0, 1.3);
         this.sound(at, SoundEvents.BELL_BLOCK, 3.0, 0.5);
         this.sound(at, SoundEvents.WARDEN_EMERGE, 2.0, 0.6);
         this.sound(at, SoundEvents.ROOTED_DIRT_BREAK, 3.0, 0.5);
      }

      if (t == 2) {
         for (LivingEntity e : this.near(at, 4.2)) {
            if (this.hits(e, 0.6, 1.2, 0.35)) {
               this.met.add(e.getId());
            }
         }
      }

      if (t < 52 && t % 4 == 0) {
         this.earth(at, 34, 1.3, 0.25);
         Fx.shake(this.world(), at, 18.0, 0.35);
      }

      if (t < 52 && t % 11 == 3) {
         this.sound(at, SoundEvents.ROOTED_DIRT_BREAK, 2.0, 0.5);
         this.sound(at, SoundEvents.BONE_BLOCK_STEP, 2.0, 0.45);
      }

      if (t == 23) {
         this.lands(this.spot(STAFF), 1.6, 0.7);
      }

      if (t == 27) {
         this.sound(at.add(0.0, 6.0, 0.0), SoundEvents.RAVAGER_ROAR, 2.4, 0.5);
         this.sound(at.add(0.0, 6.0, 0.0), SoundEvents.WITHER_SKELETON_AMBIENT, 2.0, 0.45);
      }

      if (t == 58 && this.rider() != null) {
         says(this.rider());
      }

      if (t == 54) {
         this.sound(at.add(0.0, 8.0, 0.0), SoundEvents.BONE_BLOCK_PLACE, 1.4, 0.6);
      }

      if (t == 67) {
         this.pause = 4;
         this.met.clear();
      }
   }

   private void lands(Vec3 at, double r, double shakes) {
      Fx.quake(this.world(), Souls.BONE, at, r);
      Fx.shake(this.world(), at, 22.0, shakes);
      this.earth(at, (int)(10.0 * r), r * 0.3, 0.2);
      this.sound(at, SoundEvents.WARDEN_STEP, 1.6, 0.6);
      this.sound(at, SoundEvents.BONE_BLOCK_PLACE, 1.4, 0.45);
   }

   public boolean shouldRiderSit() {
      return !this.does("rise") || this.step() >= 50;
   }

   protected boolean canAddPassenger(Entity e) {
      return this.getPassengers().isEmpty() && this.of(e);
   }

   public LivingEntity getControllingPassenger() {
      return null;
   }

   ServerPlayer rider() {
      return this.getFirstPassenger() instanceof ServerPlayer p && this.of(p) ? p : null;
   }

   protected void addPassenger(Entity e) {
      super.addPassenger(e);
      this.from = e.position();
      this.sat = 0;
   }

   protected void removePassenger(Entity e) {
      super.removePassenger(e);
      if (e instanceof ServerPlayer p && p.isAlive() && !p.hasDisconnected()) {
         Vec3 way = Vec3.directionFromRotation(0.0F, p.getYRot());
         Skills.soft(p);
         Later.in(p.level(), 1, () -> {
            if (!p.isPassenger() && p.isAlive()) {
               Skills.soft(p);
               p.setDeltaMovement(way.x * 0.62, 0.34, way.z * 0.62);
               p.needsSync = p.syncVelocity = true;
            }
         });
         this.sound(p.position(), SoundEvents.PHANTOM_SWOOP, 0.9, 0.8);
      }
   }

   public Vec3 getDismountLocationForPassenger(LivingEntity e) {
      return e.position();
   }

   protected void positionRider(Entity e, MoveFunction f) {
      if (this.hasPassenger(e)) {
         Map<String, Matrix4f> at = Bones.giant().of(this);
         Vec3 seat = this.place(at, "seat", SEAT).add(0.0, -0.62, 0.0);
         if (this.does("rise") && this.step() < 55) {
            Vector3f wrist = at.getOrDefault("hand_l", new Matrix4f()).transformPosition(Bones.giant().pivot("hand_l"), new Vector3f());
            Vec3 palm = this.position().add(Bones.out(wrist.add(0.0F, 3.0F, -7.0F), this.yBodyRot));
            double k = Mth.smoothstep((float)Mth.clamp(this.step() / 9.0, 0.0, 1.0));
            double s = Mth.smoothstep((float)Mth.clamp((this.step() - 47) / 7.0, 0.0, 1.0));
            Vec3 on = new Vec3(
               Mth.lerp(k, this.from.x, palm.x),
               Math.max(this.step() < 14 ? this.from.y : -999.0, palm.y),
               Mth.lerp(k, this.from.z, palm.z)
            );
            seat = on.lerp(seat, s).add(0.0, 0.5 * Math.sin(Math.PI * s), 0.0);
         } else if (this.sat < 12) {
            double k = Mth.smoothstep((float)Mth.clamp((this.sat + 1) / 12.0, 0.0, 1.0));
            seat = this.from.lerp(seat, k).add(0.0, 1.4 * Math.sin(Math.PI * k), 0.0);
         }

         f.accept(e, seat.x, seat.y, seat.z);
      }
   }

   private Vec3 place(Map<String, Matrix4f> at, String bone, Vector3f p) {
      return this.position().add(Bones.out(at.getOrDefault(bone, new Matrix4f()).transformPosition(p, new Vector3f()), this.yBodyRot));
   }

   public InteractionResult takes(Player p) {
      if (this.of(p) && !p.isPassenger() && !this.buried() && this.isAlive() && !this.isVehicle()) {
         if (p instanceof ServerPlayer s) {
            Fx.smoke(s.level(), Souls.SMOKE, s.position().add(0.0, 0.9, 0.0), 0.6, 9, 18);
            this.sound(s.position(), SoundEvents.PHANTOM_SWOOP, 1.0, 0.65);
            s.startRiding(this, true, false);
            says(s);
         }

         return InteractionResult.SUCCESS;
      } else {
         return InteractionResult.PASS;
      }
   }

   private static void says(ServerPlayer p) {
      if (SetArmor.worn(p) < 3) {
         // (lent: the last hour is on their own bar, if they have it)
         p.sendOverlayMessage(Component.translatable("message.darkscythe.rides_lent", Component.keybind("key.attack")));
         return;
      }

      p.sendOverlayMessage(Component.translatable("message.darkscythe.rides", Component.keybind("key.attack"), Component.keybind("key.wope.skill_4")));
   }

   public float steps() {
      return this.turns;
   }

   public float steps(float t) {
      return Mth.lerp(t, this.turnsO, this.turns);
   }

   @Override
   public void tick() {
      double had = this.walked;
      super.tick();
      this.turnsO = this.turns;
      float d = Math.abs(Mth.wrapDegrees(this.getYRot() - this.yRotO));
      this.turns = this.turns + ((this.now() == null && this.pace < 0.3F && d > 0.6F ? 1 : 0) - this.turns) * 0.25F;
      if (this.sat < 99) {
         this.sat++;
      }

      if (!this.level().isClientSide() && this.isAlive()) {
         int was = Mth.floor(had / 7.437 * 2.0);
         int is = Mth.floor(this.walked / 7.437 * 2.0);
         if (was != is && this.pace > 0.35F && this.now() == null) {
            this.treads(((this.walked > had ? is : was) & 1) == 0);
         }

         if (this.turns > 0.7F && this.tickCount % 14 == 0) {
            this.sound(this.position(), SoundEvents.WARDEN_STEP, 0.9, 0.7);
            this.sound(this.position(), SoundEvents.BONE_BLOCK_STEP, 1.0, 0.5);
         }

         if (this.tickCount % 10 == 0 && this.rider() != null) {
            for (Mob m : this.level()
               .getEntitiesOfClass(Mob.class, this.getBoundingBox().inflate(32.0, 16.0, 32.0), mx -> mx.getTarget() == this.rider() && !(mx instanceof Servant))) {
               m.setLastHurtByMob(this);
               m.setTarget(this);
            }
         }

         if (this.tickCount % 30 == 0 && this.random.nextInt(5) == 0 && this.now() == null) {
            this.sound(this.position().add(0.0, 8.0, 0.0), SoundEvents.WITHER_SKELETON_AMBIENT, 1.0, 0.42);
         }
      }
   }

   private void treads(boolean right) {
      Vec3 at = this.place(Bones.giant().of(this), right ? "foot_r" : "foot_l", Bones.giant().pivot(right ? "foot_r" : "foot_l"));
      at = new Vec3(at.x, this.getY(), at.z);
      this.lands(at, 1.1, 0.3);
      if (!right) {
         Vec3 s = this.spot(STAFF);
         this.earth(s, 4, 0.2, 0.1);
         this.sound(s, SoundEvents.NETHERITE_BLOCK_STEP, 0.8, 0.5);
      }

      for (LivingEntity e : this.near(at, 1.7)) {
         if (Math.abs(e.getY() - at.y) < 2.0) {
            this.hits(e, 0.4, 0.5, 0.1);
         }
      }
   }

   private Giant.Way asked(ServerPlayer p) {
      double f = p.zza;
      double s = p.xxa;
      if (Math.abs(f) < 0.01 && Math.abs(s) < 0.01) {
         float d = Mth.wrapDegrees(p.getYRot() - this.getYRot());
         return Math.abs(d) > (this.turns > 0.3F ? 4 : 32) ? new Giant.Way(p.getYRot(), 0.0) : null;
      } else {
         return f < -0.01
            ? new Giant.Way(p.getYRot() + (s > 0.01 ? 30 : (s < -0.01 ? -30 : 0)), -0.12045000000000002)
            : new Giant.Way((float)(p.getYRot() - Math.toDegrees(Math.atan2(s, Math.max(f, 0.0)))), 0.219);
      }
   }

   private Giant.Way thinks(ServerPlayer p) {
      this.looks(p);
      LivingEntity t = this.getTarget();
      Vec3 goal = t != null ? t.position() : (this.distanceTo(p) > (this.fast > 0.02 ? 6.5 : 11.0) ? p.position() : null);
      if (goal == null) {
         return null;
      } else {
         Vec3 d = goal.subtract(this.position()).multiply(1.0, 0.0, 1.0);
         float yaw = (float)Math.toDegrees(Math.atan2(-d.x, d.z));
         double far = d.length() - (t == null ? 0.0F : t.getBbWidth() / 2.0F);
         double off = Math.abs(Mth.wrapDegrees(yaw - this.getYRot()));
         if (t == null || !(far < 7.0) || !(off < 50.0)) {
            Vec3 next = this.position().add(d.normalize().scale(3.0));
            return Cast.floor(this.level(), next.add(0.0, 3.0, 0.0)).y < this.getY() - 6.0
               ? new Giant.Way(yaw, 0.0)
               : new Giant.Way(yaw, 0.219);
         } else if (this.pause > 0) {
            return far > 4.0 ? new Giant.Way(yaw, 0.0) : null;
         } else {
            this.told = false;
            this.begin(far > 3.6 && off < 25.0 && this.random.nextInt(3) == 0 ? "slam" : "reap");
            return null;
         }
      }
   }

   public void travel(Vec3 v) {
      if (!this.level().isClientSide()) {
         ServerPlayer rider = this.rider();
         ServerPlayer p = this.mistress();
         if (this.pause > 0) {
            this.pause--;
         }

         if (this.wanted > 0) {
            this.wanted--;
         }

         Giant.Way w = null;
         if (this.isAlive() && this.now() == null && p != null) {
            if (rider == null) {
               w = this.thinks(p);
            } else if (this.wanted > 0 && this.pause <= 0) {
               this.wanted = 0;
               this.strikes(rider);
            } else {
               w = this.asked(rider);
            }
         }

         double want = 0.0;
         if (w != null) {
            float d = Mth.wrapDegrees(w.yaw - this.getYRot());
            this.setYRot(this.getYRot() + Mth.clamp(d, -4.2F, 4.2F));
            want = w.fast * Math.max(0.0, Math.cos(Math.toRadians(Math.min(90.0F, Math.abs(d)))));
         }

         if (this.now() == null) {
            this.looksAt(rider);
         }

         if (this.isInWater() && !this.level().getFluidState(this.blockPosition().above(2)).isEmpty()) {
            want *= 0.6;
         }

         this.fast = this.fast + Mth.clamp(want - this.fast, -0.035, 0.014);
         if (this.now() != null) {
            this.fast *= 0.7;
         }

         double a = Math.toRadians(this.getYRot());
         double fall = Math.max(-2.4, (this.getDeltaMovement().y - 0.08) * 0.98);
         this.moves(new Vec3(-Math.sin(a) * this.fast, fall, Math.cos(a) * this.fast));
      }
   }

   private void looksAt(ServerPlayer rider) {
      LivingEntity t = this.getTarget();
      float yaw = this.getYRot();
      float pitch = 0.0F;
      if (rider != null) {
         yaw = rider.getYRot();
         pitch = rider.getXRot() * 0.45F;
      } else if (t != null) {
         Vec3 d = t.position().subtract(this.position().add(0.0, 7.0, 0.0));
         yaw = (float)Math.toDegrees(Math.atan2(-d.x, d.z));
         pitch = (float)(-Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()))) * 0.6F;
      }

      this.yHeadRot = Mth.approachDegrees(this.yHeadRot, this.getYRot() + Mth.clamp(Mth.wrapDegrees(yaw - this.getYRot()), -50.0F, 50.0F), 6.0F);
      this.setXRot(Mth.approach(this.getXRot(), Mth.clamp(pitch, -14.0F, 26.0F), 3.0F));
   }

   static List<VoxelShape> shapes(Entity e, Level l, AABB in) {
      List<VoxelShape> out = new ArrayList<>();
      CollisionContext who = e == null ? CollisionContext.empty() : CollisionContext.of(e);
      MutableBlockPos at = new MutableBlockPos();

      for (int x = Mth.floor(in.minX); x <= Mth.floor(in.maxX); x++) {
         for (int z = Mth.floor(in.minZ); z <= Mth.floor(in.maxZ); z++) {
            for (int y = Mth.floor(in.minY) - 1; y <= Mth.floor(in.maxY); y++) {
               BlockState s = l.getBlockState(at.offset(x, y, z));
               if (!s.isAir() && !s.is(BlockTags.LEAVES)) {
                  VoxelShape v = s.getCollisionShape(l, at, who);
                  if (!v.isEmpty()) {
                     v = v.move(x, y, z);
                     if (v.bounds().intersects(in) && Shapes.joinIsNotEmpty(v, Shapes.create(in), BooleanOp.AND)) {
                        out.add(v);
                     }
                  }
               }
            }
         }
      }

      return out;
   }

   private static Vec3 slides(Vec3 v, AABB b, List<VoxelShape> all) {
      double x = v.x;
      double y = v.y;
      double z = v.z;
      if (y != 0.0) {
         y = Shapes.collide(Axis.Y, b, all, y);
         b = b.move(0.0, y, 0.0);
      }

      boolean first = Math.abs(x) < Math.abs(z);
      if (first && z != 0.0) {
         z = Shapes.collide(Axis.Z, b, all, z);
         b = b.move(0.0, 0.0, z);
      }

      if (x != 0.0) {
         x = Shapes.collide(Axis.X, b, all, x);
         b = b.move(x, 0.0, 0.0);
      }

      if (!first && z != 0.0) {
         z = Shapes.collide(Axis.Z, b, all, z);
      }

      return new Vec3(x, y, z);
   }

   private void moves(Vec3 v) {
      AABB b = new AABB(this.position(), this.position()).inflate(1.1, 0.0, 1.1).setMaxY(this.getY() + (this.isVehicle() ? 10.3 : 8.6));
      List<VoxelShape> all = shapes(this, this.level(), b.expandTowards(v).expandTowards(v.x, 3.0, v.z).inflate(1.0E-4));
      Vec3 got = slides(v, b, all);
      boolean stands = v.y < 0.0 && got.y > v.y + 1.0E-7;
      boolean stopped = got.horizontalDistanceSqr() < v.horizontalDistanceSqr() - 1.0E-7;
      if (stopped && (stands || this.onGround())) {
         Vec3 up = slides(new Vec3(0.0, 3.0, 0.0), b.expandTowards(v.x, 0.0, v.z), all);
         Vec3 over = slides(new Vec3(v.x, 0.0, v.z), b.move(up), all).add(up);
         Vec3 straight = slides(new Vec3(v.x, 3.0, v.z), b, all);
         if (straight.horizontalDistanceSqr() > over.horizontalDistanceSqr()) {
            over = straight;
         }

         if (over.horizontalDistanceSqr() > got.horizontalDistanceSqr() + 1.0E-7) {
            got = over.add(slides(new Vec3(0.0, -over.y + v.y, 0.0), b.move(over), all));
            stands = true;
         }
      }

      this.setPos(this.getX() + got.x, this.getY() + got.y, this.getZ() + got.z);
      this.horizontalCollision = stopped;
      this.verticalCollision = this.verticalCollisionBelow = stands;
      this.setOnGround(stands);
      this.setDeltaMovement(got.x, stands ? 0.0 : v.y, got.z);
      if (stopped) {
         this.fast = Math.min(this.fast, Math.max(0.03, got.horizontalDistance()));
      }

      if (stands) {
         if (this.fell > 4.0) {
            this.lands(this.position(), 3.5, 1.4);

            for (LivingEntity e : this.near(this.position(), 4.5)) {
               this.hits(e, 1.0, 0.8, 0.35);
            }
         }

         this.fell = 0.0;
      } else if (got.y < 0.0) {
         this.fell = this.fell - got.y;
      }

      this.applyEffectsFromBlocks();
   }

   public void knockback(double strong, double x, double z, DamageSource s, float amount, boolean far) {
   }

   public void push(double x, double y, double z) {
   }

   public boolean isPushable() {
      return false;
   }

   public boolean isPushedByFluid() {
      return false;
   }

   public boolean canBeAffected(MobEffectInstance e) {
      return e.getEffect().value().isBeneficial();
   }

   void ordered(ServerPlayer p) {
      if (p == this.rider() && this.isAlive() && !this.buried() && !this.does("hour")) {
         if (this.now() == null && this.pause <= 0) {
            this.strikes(p);
         } else {
            this.wanted = 14;
         }
      }
   }

   private void strikes(ServerPlayer p) {
      this.told = true;
      this.begin(!(p.getXRot() > 38.0F) && this.blow++ % 3 != 2 ? "reap" : "slam");
      Skills.act(p, 7);
   }

   private List<LivingEntity> near(Vec3 at, double r) {
      ServerPlayer p = this.mistress();
      return p == null
         ? List.of()
         : this.level()
            .getEntitiesOfClass(
               LivingEntity.class,
               new AABB(at, at).inflate(r + 1.0, 6.0, r + 1.0),
               e -> e != this
                  && e.getY() < at.y + 5.5
                  && e.getY() + e.getBbHeight() > at.y - 3.0
                  && Math.hypot(e.getX() - at.x, e.getZ() - at.z) <= r + e.getBbWidth() / 2.0F
                  && (this.told ? Foes.is(p, e) : wants(p, e))
            );
   }

   private void aims(int t, int until) {
      ServerPlayer p = this.rider();
      LivingEntity x = this.getTarget();
      if (t < until) {
         if (p != null) {
            this.setYRot(Mth.approachDegrees(this.getYRot(), p.getYRot(), 4.0F));
         } else if (x != null) {
            this.turn(x.position(), 4.0);
         }

         this.looksAt(p);
      }
   }

   private double blade() {
      Vec3 d = this.place(Bones.giant().of(this), "scythe", TIP).subtract(this.position());
      return Math.toDegrees(Math.atan2(d.z, d.x));
   }

   private List<LivingEntity> swept(double r) {
      double was = this.blade;
      double is = this.blade();
      double by = Mth.wrapDegrees(is - was);
      this.blade = is;
      List<LivingEntity> out = new ArrayList<>();

      for (LivingEntity e : this.near(this.position(), r)) {
         Vec3 d = e.position().subtract(this.position());
         double far = d.horizontalDistance();
         double wide = 10.0 + (far < 1.5 ? 180.0 : Math.toDegrees(Math.atan2(e.getBbWidth() / 2.0F, far)));
         double a = Mth.wrapDegrees(Math.toDegrees(Math.atan2(d.z, d.x)) - was) * (by < 0.0 ? -1 : 1);
         if (a >= -wide && a <= Math.abs(by) + wide && this.met.add(e.getId())) {
            out.add(e);
         }
      }

      return out;
   }

   private void reaps(int t) {
      this.aims(t, 17);
      if (t == 0) {
         this.met.clear();
      }

      if (t == 6) {
         this.sound(this.position().add(0.0, 5.0, 0.0), SoundEvents.BONE_BLOCK_STEP, 1.6, 0.45);
      }

      if (t == 16) {
         this.sound(this.position().add(0.0, 7.0, 0.0), SoundEvents.RAVAGER_ATTACK, 1.2, 0.5);
         this.blade = this.blade();
      }

      if (t == 18) {
         this.blade = this.blade();
         this.sound(this.position().add(0.0, 2.0, 0.0), SoundEvents.PLAYER_ATTACK_SWEEP, 2.0, 0.4);
         this.sound(this.position().add(0.0, 2.0, 0.0), SoundEvents.TRIDENT_THROW.value(), 1.4, 0.4);
      }

      if (t > 18 && t <= 26) {
         for (LivingEntity e : this.swept(8.6)) {
            if (this.hits(e, 1.15, 0.9, 0.28)) {
               this.cut(e);
            }
         }

         Vec3 at = this.place(Bones.giant().of(this), "scythe", TIP);
         this.earth(new Vec3(at.x, this.getY(), at.z), 7, 0.5, 0.3);
      }

      if (t == 22) {
         Fx.shake(this.world(), this.position(), 20.0, 0.5);
      }

      if (t == 45) {
         this.pause = this.told ? 0 : 14;
         this.told = false;
      }
   }

   private void cut(LivingEntity e) {
      Vec3 d = e.position().subtract(this.position());
      Fx.slash(this.world(), Souls.BLOOD, Hits.middle(e), new Vec3(d.z, 0.05, -d.x), 1.1 + e.getBbWidth(), 8.0, 200.0);
      this.sound(e.position(), SoundEvents.TRIDENT_HIT, 0.9, 0.55);
   }

   private void falls(int t, LivingEntity x) {
      this.aims(t, 18);
      if (t == 4) {
         this.sound(this.position().add(0.0, 7.0, 0.0), SoundEvents.BONE_BLOCK_STEP, 1.6, 0.4);
      }

      if (t == 14) {
         this.sound(this.position().add(0.0, 7.0, 0.0), SoundEvents.RAVAGER_ROAR, 1.0, 0.55);
      }

      if (t == 20) {
         this.sound(this.position().add(0.0, 4.0, 0.0), SoundEvents.PLAYER_ATTACK_SWEEP, 2.0, 0.35);
      }

      if (t == 22) {
         Vec3 at = this.place(Bones.giant().of(this), "hand_l", Bones.giant().pivot("hand_l"));
         Vec3 floor = Cast.floor(this.level(), new Vec3(at.x, this.getY() + 2.5, at.z));
         Fx.quake(this.world(), Souls.BONE, floor, 3.6);
         Fx.ring(this.world(), Souls.BONE, floor, 3.6);
         Fx.shake(this.world(), floor, 26.0, 1.4);
         this.earth(floor, 60, 1.2, 0.35);
         this.sound(floor, SoundEvents.GENERIC_EXPLODE.value(), 1.1, 0.6);
         this.sound(floor, SoundEvents.WARDEN_ATTACK_IMPACT, 1.6, 0.6);

         for (LivingEntity e : this.near(floor, 3.6)) {
            this.hits(e, 1.5, 0.6, 0.55);
         }
      }

      if (t == 33) {
         this.sound(this.position(), SoundEvents.ROOTED_DIRT_BREAK, 1.4, 0.6);
      }

      if (t == 51) {
         this.pause = this.told ? 0 : 16;
         this.told = false;
      }
   }

   boolean hour(Cast c) {
      if (this.isAlive() && !this.buried() && !this.does("hour")) {
         this.begin("hour");
         this.met.clear();
         this.told = true;
         this.hour = new Deeds.Hour(c, this.position());
         Fx.own(this.world(), Core.own(5), Souls.BLOOD, this, 12.0, this.hour.souls(), 73, this.position(), this.way());
         return true;
      } else {
         return false;
      }
   }

   private void tolls(int t) {
      if (this.hour != null) {
         Vec3 up = this.position().add(0.0, 7.0, 0.0);
         if (t == 6 || t == 16 || t == 26) {
            this.sound(up, SoundEvents.BELL_BLOCK, 4.0, 0.42);
            this.sound(up, SoundEvents.BELL_RESONATE, 2.0, 0.55);
            Fx.shake(this.world(), this.position(), 24.0, 0.5);
         }

         if (t < 38 && t % 3 == 0) {
            for (LivingEntity e : this.near(this.position(), 12.0)) {
               this.hour.holds(e, 56 - t);
            }
         }

         if (t == 30) {
            this.sound(up, SoundEvents.WITHER_AMBIENT, 0.8, 0.45);
         }

         if (t == 37) {
            this.blade = this.blade();
         }

         if (t >= 38 && t <= 54) {
            List<LivingEntity> now = t == 54 ? this.near(this.position(), 12.0).stream().filter(e -> this.met.add(e.getId())).toList() : this.swept(12.0);
            Skills.unpaid(() -> {
               for (LivingEntity e : now) {
                  this.hour.cuts(e);
                  this.cut(e);
               }

               return true;
            });
            if (t % 3 == 0) {
               this.sound(this.position().add(0.0, 2.0, 0.0), SoundEvents.PLAYER_ATTACK_SWEEP, 2.0, 0.35 + 0.02 * (t - 38));
            }

            Vec3 at = this.place(Bones.giant().of(this), "scythe", TIP);
            this.earth(new Vec3(at.x, this.getY(), at.z), 12, 0.7, 0.4);
         }

         if (t == 56) {
            this.sound(up, SoundEvents.BELL_BLOCK, 4.0, 0.36);
            this.sound(this.position(), SoundEvents.GENERIC_EXPLODE.value(), 1.0, 0.5);
            Fx.ring(this.world(), Souls.BLOOD, this.position(), 12.0);
            Fx.shake(this.world(), this.position(), 30.0, 1.8);
            Skills.unpaid(() -> {
               this.hour.ends();
               return true;
            });
         }

         if (t == 69) {
            this.hour = null;
            this.told = false;
            this.life = 0;
         }
      }
   }

   @Override
   String gift() {
      return Lent.GIANT;
   }

   @Override
   void leaves() {
      if (!this.does("rise") && !this.does("hour") && !this.does("ends")) {
         this.shuts();
         this.begin("ends");
      }
   }

   private void shuts() {
      if (this.mistress() != null) {
         Deeds.shuts(this.mistress());
         Skills.rests(this.mistress(), 0);
      }
   }

   public void die(DamageSource s) {
      if (!this.level().isClientSide()) {
         this.shuts();
      }

      super.die(s);
   }

   @Override
   protected void tickDeath() {
      if (!this.level().isClientSide() && this.deathTime < this.dying()) {
         this.collapses(this.deathTime);
      }

      super.tickDeath();
   }

   private void goes(int t) {
      this.collapses(t);
      if (t == 73) {
         this.discard();
      }
   }

   private void collapses(int t) {
      if (t == 0) {
         this.sound(this.position().add(0.0, 7.0, 0.0), SoundEvents.WITHER_SKELETON_DEATH, 2.0, 0.4);
         this.sound(this.position().add(0.0, 7.0, 0.0), SoundEvents.RAVAGER_STUNNED, 1.4, 0.5);
      }

      if (t == 20) {
         this.lands(this.position(), 2.4, 1.2);
         this.sound(this.position(), SoundEvents.GENERIC_EXPLODE.value(), 0.7, 0.55);
      }

      if (t == 26) {
         this.ejectPassengers();
      }

      if (t == 40) {
         this.lands(this.ahead(4.0), 2.0, 0.7);
      }

      if (t >= 44 && t % 4 == 0) {
         this.earth(this.position(), 34, 1.5, 0.2);
         Fx.shake(this.world(), this.position(), 16.0, 0.3);
      }

      if (t >= 44 && t % 9 == 0) {
         this.sound(this.position(), SoundEvents.ROOTED_DIRT_BREAK, 1.8, 0.5);
         Fx.smoke(this.world(), Souls.SMOKE, this.position().add(0.0, 0.4, 0.0), 2.0, 8, 24);
      }
   }

   @Override
   public boolean hurtServer(ServerLevel l, DamageSource s, float n) {
      return super.hurtServer(l, s, s.is(DamageTypeTags.BYPASSES_INVULNERABILITY) ? n : n * 0.35F);
   }

   public boolean isInvulnerableTo(ServerLevel l, DamageSource s) {
      return s.is(DamageTypeTags.IS_FIRE) || super.isInvulnerableTo(l, s);
   }

   protected SoundEvent getHurtSound(DamageSource s) {
      return SoundEvents.WITHER_SKELETON_HURT;
   }

   protected SoundEvent getDeathSound() {
      return SoundEvents.WITHER_SKELETON_DEATH;
   }

   public float getVoicePitch() {
      return 0.42F + this.random.nextFloat() * 0.08F;
   }

   protected float getSoundVolume() {
      return 1.6F;
   }

   public SoundSource getSoundSource() {
      return SoundSource.PLAYERS;
   }

   protected void playStepSound(BlockPos p, BlockState b) {
   }

   private record Way(float yaw, double fast) {
   }
}
