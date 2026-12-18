// Ported from The Nethermaw by Silas Morrow (MIT; see licenses/nethermaw-MIT.txt).
package com.jaymoskingdoms.nethermaw;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import com.jaymoskingdoms.films.BossIntros;
import com.mojang.serialization.Codec;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.entity.EntitySpawnReason;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AnimationState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.Entity.MovementEmission;
import net.minecraft.world.entity.Entity.RemovalReason;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier.Builder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public class NethermawEntity extends Mob {
   public static final byte STATE_CRUISE = 0;
   public static final byte STATE_DOCKED = 1;
   public static final byte STATE_DEPARTING = 2;
   public static final byte STATE_WARNING = 3;
   public static final byte STATE_DIVING = 4;
   public static final byte STATE_SUBMERGED = 5;
   public static final byte STATE_SURFACING = 6;
   public static final String[] STATE_NAMES = new String[]{"cruise", "docked", "departing", "warning", "diving", "submerged", "surfacing"};
   private static final EntityDataAccessor<Byte> STATE = SynchedEntityData.defineId(NethermawEntity.class, EntityDataSerializers.BYTE);
   private static final byte STATUS_DIVE_SPLASH = 60;
   private static final byte STATUS_BREACH_SPLASH = 61;
   public static int WARNING_TICKS = 160;
   public static int MOUNT_GRACE_TICKS = 600;
   public static int DIVE_MIN_TICKS = 4200;
   public static int DIVE_RANDOM_TICKS = 2400;
   public static int DIVE_COOLDOWN_TICKS = 2400;
   public static int SUBMERGED_MIN_TICKS = 300;
   public static int SUBMERGED_RANDOM_TICKS = 300;
   public static int DOCK_MIN_TICKS = 160;
   public static int DOCK_RANDOM_TICKS = 140;
   public static final int DEPART_TICKS = 55;
   public static float TURN_RATE = 1.4F;
   public static int ROUTE_HALF_WIDTH = 10;
   public static int DESTINATION_RADIUS = 18;
   public static int OBSTACLE_MAX_COLUMNS = 60;
   public static int MIN_LAVA_DEPTH = 2;
   public static int HEADROOM_BLOCKS = 12;
   public static int RECENT_TARGET_MEMORY = 6;
   public static double RECENT_TARGET_RADIUS = 24.0;
   public static int NO_PROGRESS_TICKS = 100;
   public static int STUCK_TIMEOUT_TICKS = 400;
   public static double STUCK_DISTANCE = 4.0;
   public static double STUCK_DESPAWN_PLAYER_RADIUS = 48.0;
   public static final double SPINE_TIP_HEIGHT = 10.6;
   public static final double CRUISE_SPEED = 0.22;
   public static final double WARNING_SPEED = 0.1;
   public static final double SUBMERGED_SPEED = 0.16;
   public static final double REVERSE_SPEED = 0.07;
   public static final double DIVE_DEPTH = 9.5;
   public static final double SPAWN_EMERGE_DEPTH = 11.5;
   public static final double DIVE_SPEED = 0.11;
   public static final double SURFACE_SPEED = 0.15;
   public static final double LAVA_SURFACE_OFFSET = 0.8888888888888888;
   public static final double SNOUT_TIP = 14.875;
   public static final double DOCK_GAP = 0.5;
   public static final double DOCK_PITCH = Math.toRadians(21.0);
   public static final double HEAD_PIVOT_Z = 8.125;
   public static final double RIDER_BAND = 2.6;
   public static final double STEP_ASSIST = 1.15;
   /** Set by the client from low-end mode ({@code NethermawRumbleSound}): its particles are thinned. */
   public static volatile boolean lowEnd;
   public static volatile int DEV_MOTION = 0;
   public static volatile float[] DEV_POSE = null;
   public static volatile boolean DEV_SMOKE = true;
   public static volatile boolean DEV_PUFFS = true;
   public static volatile int DEV_WAKE = 0;
   public static volatile double DEV_DEPTH = Double.NaN;
   public static volatile double DEV_DIVE_MULT = 1.0;
   public static volatile double DEV_SPEED_MULT = 1.0;
   public static volatile float DEV_TURN = 0.0F;
   private boolean localDeckSupported;
   public static final double LENGTH = 31.0;
   public static final double SINK = 2.0;
   public static final double[][] SEGMENTS = buildSegments();
   private static final Map<UUID, Long> RIDER_TICKS = new java.util.concurrent.ConcurrentHashMap<>();
   public static Consumer<String> DEBUG_SINK = null;
   private int stateTimer;
   private int diveClock;
   private int nextDiveAt = -1;
   @Nullable
   private Vec3 target;
   private boolean targetIsDock;
   @Nullable
   private Vec3 lastDock;
   private double surfaceY = Double.NaN;
   private double speed;
   private double progressDist = Double.MAX_VALUE;
   private int progressTicks;
   private int pickCooldown;
   private int avoidDir;
   private boolean breachSplashed;
   private boolean recoveryTarget;
   private final ArrayDeque<Vec3> recentTargets = new ArrayDeque<>();
   private Vec3 watchPos = Vec3.ZERO;
   private int watchStart;
   private boolean intentionallyStill;
   private int stuckEvents;
   private final List<NethermawSegmentEntity> segments = new ArrayList<>();
   private int segmentSearchCooldown;
   private long lastRiderTime = -4611686018427387904L;
   private long lastMountTime = -4611686018427387904L;
   private long noDespawnBefore = -4611686018427387904L;
   private float dockAmount;
   private float prevDockAmount;
   private float mouthOpen;
   private float prevMouthOpen;
   private float visualPitch;
   private float prevVisualPitch;
   private float glowPulse = 1.0F;
   private float prevGlowPulse = 1.0F;
   private float swimPhase;
   private float prevSwimPhase;
   private float bob;
   private float prevBob;
   private Vec3 lastPos = Vec3.ZERO;
   private boolean lastPosSet;
   private byte lastClientState = -1;
   private int lastClientAnimationAge = Integer.MIN_VALUE;
   private int clientStateTicks;
   private double clientSurfaceY = Double.NaN;
   private float pitchVel;
   private float visualRoll;
   private float prevVisualRoll;
   private float rollVel;
   private float swimIntensity;
   private float prevSwimIntensity;
   private static final int YAW_HISTORY = 32;
   private final float[] yawHistory = new float[32];
   private int yawHistoryFilled;
   private final float[] pupilX = new float[2];
   private final float[] pupilY = new float[2];
   private final float[] prevPupilX = new float[2];
   private final float[] prevPupilY = new float[2];
   private final float[] pupilVX = new float[2];
   private final float[] pupilVY = new float[2];
   private float blink;
   private float prevBlink;
   private int blinkTimer = 60;
   private int blinkTicks = -1;
   private int glanceTimer;
   private float glanceX;
   private float glanceY;
   private float yawn;
   private float prevYawn;
   private int yawnTimer = 500;
   private int yawnTicks = -1;
   private float flare;
   private float prevFlare;
   public final AnimationState diveAnimation = new AnimationState();
   public final AnimationState breachAnimation = new AnimationState();
   public final AnimationState shakeAnimation = new AnimationState();
   private int diveAnimationAge = -1;
   private int breachAnimationAge = -1;
   private int shakeAnimationAge = -1;
   private boolean breachAnimationStarted;
   private static final long RIDDEN_GRACE_TICKS = 12000L;
   private static final long FRESH_SPAWN_GRACE_TICKS = 2400L;
   private final HashMap<Long, int[]> massCache = new HashMap<>();
   private static final int MASS_CACHE_TICKS = 200;
   private static final int BLOCKED = 99;
   private static final double NO_ROCK = 999.0;
   private static final double LOOK_AHEAD = 40.0;
   private static final double LOOK_BEHIND = -17.0;
   private static final double ROCK_CLEARANCE = 9.5;
   private static final double HULL_CLEARANCE = 4.5;
   private static final double TAIL_CLEARANCE = 4.0;
   private static final double LAND_CLEARANCE = 4.5;
   private static final int ROCK_SCAN_HALF = 12;
   private static final int HULL_ROUTE_HALF_WIDTH = 5;
   private int rockSide;
   private List<double[]> lastRocks = List.of();
   private int lastRocksAge = -100;
   private int lastRocksStrays;
   private int rocksSeenAge = -1000;
   private float lastRockHeading = Float.NaN;
   private int keyRockX;
   private int keyRockZ;
   private int keyRockSide;
   private boolean haveKeyRock;
   private static final double SNOUT_ALONG = 15.0;
   private static final double OUTLINE_STEP = 0.5;
   private static final int OUTLINE_N = (int)Math.round(64.0) + 1;
   private static final double[] SWEEP_TABLE = new double[OUTLINE_N];
   private static final double[] LANE_TABLE = new double[OUTLINE_N];
   private static final float MAX_YAW_RATE = 3.5F;
   private static final float MAX_LAG_ANGLE = 20.0F;
   public static boolean DEV_CINE;
   public static boolean DEV_YAWN;
   public static boolean DEV_BLINK;
   private static final int HEAD_VENTS = 2;

   public static void applyConfig(NethermawConfig c) {
      WARNING_TICKS = NethermawConfig.ticks(c.warningSeconds);
      MOUNT_GRACE_TICKS = NethermawConfig.ticks(c.mountGraceSeconds);
      DIVE_MIN_TICKS = NethermawConfig.ticks(c.diveMinSeconds);
      DIVE_RANDOM_TICKS = Math.max(1, NethermawConfig.ticks(c.diveMaxSeconds) - DIVE_MIN_TICKS);
      DIVE_COOLDOWN_TICKS = NethermawConfig.ticks(c.diveCooldownSeconds);
      SUBMERGED_MIN_TICKS = NethermawConfig.ticks(c.submergedMinSeconds);
      SUBMERGED_RANDOM_TICKS = Math.max(1, NethermawConfig.ticks(c.submergedMaxSeconds) - SUBMERGED_MIN_TICKS);
      DOCK_MIN_TICKS = NethermawConfig.ticks(c.dockDwellMinSeconds);
      DOCK_RANDOM_TICKS = Math.max(1, NethermawConfig.ticks(c.dockDwellMaxSeconds) - DOCK_MIN_TICKS);
      TURN_RATE = (float)c.turnRateDegreesPerTick;
      ROUTE_HALF_WIDTH = c.routeHalfWidth;
      DESTINATION_RADIUS = c.destinationRadius;
      OBSTACLE_MAX_COLUMNS = c.obstacleMaxColumns;
      MIN_LAVA_DEPTH = c.minLavaDepth;
      HEADROOM_BLOCKS = (int)Math.floor(11.488888888888889 + c.ceilingBuffer);
      RECENT_TARGET_MEMORY = c.recentTargetMemory;
      RECENT_TARGET_RADIUS = c.recentTargetRadius;
      NO_PROGRESS_TICKS = NethermawConfig.ticks(c.noProgressSeconds);
      STUCK_TIMEOUT_TICKS = NethermawConfig.ticks(c.stuckTimeoutSeconds);
      STUCK_DISTANCE = c.stuckDistance;
      STUCK_DESPAWN_PLAYER_RADIUS = c.stuckDespawnPlayerRadius;
   }

   public double deckTop(double lz) {
      double best = Double.NaN;

      for (double[] seg : SEGMENTS) {
         if (seg[0] == 0.0 && !(Math.abs(lz - seg[1]) > seg[2] * 0.5)) {
            double drop = seg[5] * (seg[1] - 8.125) * Math.sin(DOCK_PITCH) * this.dockAmount;
            double top = seg[3] + seg[4] - drop;
            if (Double.isNaN(best) || top > best) {
               best = top;
            }
         }
      }

      return best;
   }

   public double deckHalfWidth(double lz) {
      double best = Double.NaN;

      for (double[] seg : SEGMENTS) {
         if (seg[0] == 0.0 && !(Math.abs(lz - seg[1]) > seg[2] * 0.5) && (Double.isNaN(best) || seg[2] * 0.5 > best)) {
            best = seg[2] * 0.5;
         }
      }

      return best;
   }

   public Vec3 worldToLocal(double x, double y, double z) {
      double yaw = Math.toRadians(this.getYRot());
      double dx = x - this.getX();
      double dz = z - this.getZ();
      double fx = -Math.sin(yaw);
      double fz = Math.cos(yaw);
      double lx = Math.cos(yaw);
      double lz = Math.sin(yaw);
      return new Vec3(dx * lx + dz * lz, y - this.getY(), dx * fx + dz * fz);
   }

   private boolean overDeck(Entity e, double reachBelow, double reachAbove) {
      Vec3 l = this.worldToLocal(e.getX(), e.getY(), e.getZ());
      double top = this.deckTop(l.z);
      if (Double.isNaN(top)) {
         return false;
      } else {
         double half = this.deckHalfWidth(l.z);
         return !Double.isNaN(half) && !(Math.abs(l.x) > half + 0.25) ? l.y >= top - reachBelow && l.y <= top + reachAbove : false;
      }
   }

   private boolean deckSupport(Player p, List<Entity> pieces) {
      if (p.getAbilities().flying) {
         return false;
      } else {
         Vec3 l = this.worldToLocal(p.getX(), p.getY(), p.getZ());
         double top = this.deckTop(l.z);
         if (Double.isNaN(top)) {
            return false;
         } else {
            double half = this.deckHalfWidth(l.z);
            if (!Double.isNaN(half) && !(Math.abs(l.x) > half)) {
               for (Entity piece : pieces) {
                  AABB q = piece.getBoundingBox();
                  if (!(p.getX() < q.minX)
                     && !(p.getX() > q.maxX)
                     && !(p.getZ() < q.minZ)
                     && !(p.getZ() > q.maxZ)) {
                     double qt = q.maxY - this.getY();
                     if (qt > top && qt - l.y <= 1.15) {
                        top = qt;
                     }
                  }
               }

               if (l.y < top - 1.15 || l.y > top + 0.3) {
                  return false;
               } else if (p.getDeltaMovement().y > 0.05 && l.y > top + 0.02) {
                  return false;
               } else {
                  p.setPos(p.getX(), this.getY() + top + 0.001, p.getZ());
                  Vec3 v = p.getDeltaMovement();
                  if (v.y < 0.0) {
                     p.setDeltaMovement(v.x, 0.0, v.z);
                  }

                  p.setOnGround(true);
                  p.fallDistance = 0.0F;
                  return true;
               }
            } else {
               return false;
            }
         }
      }
   }

   private static double[][] buildSegments() {
      List<double[]> list = new ArrayList<>();
      list.add(new double[]{0.0, 1.94, 6.0, 0.19, 4.81, 0.0});
      list.add(new double[]{0.0, 5.12, 6.0, 0.19, 4.81, 0.0});
      list.add(new double[]{-1.34, 9.41, 2.69, 1.62, 3.12, 1.0});
      list.add(new double[]{1.34, 9.41, 2.69, 1.62, 3.12, 1.0});
      list.add(new double[]{-1.34, 10.71, 2.69, 1.62, 3.12, 1.0});
      list.add(new double[]{1.34, 10.71, 2.69, 1.62, 3.12, 1.0});
      list.add(new double[]{-1.34, 12.02, 2.69, 1.62, 3.12, 1.0});
      list.add(new double[]{1.34, 12.02, 2.69, 1.62, 3.12, 1.0});
      list.add(new double[]{-1.34, 13.32, 2.69, 1.62, 3.12, 1.0});
      list.add(new double[]{1.34, 13.32, 2.69, 1.62, 3.12, 1.0});
      list.add(new double[]{-1.34, 14.63, 2.69, 1.62, 3.12, 1.0});
      list.add(new double[]{1.34, 14.63, 2.69, 1.62, 3.12, 1.0});
      list.add(new double[]{-1.66, 9.19, 1.38, 4.5, 0.88, 1.0});
      list.add(new double[]{1.66, 9.19, 1.38, 4.5, 0.88, 1.0});
      list.add(new double[]{-7.46, 3.54, 1.5, 1.0, 0.5, 0.0});
      list.add(new double[]{-6.58, 4.19, 1.5, 1.32, 0.5, 0.0});
      list.add(new double[]{-5.7, 4.85, 1.5, 1.64, 0.5, 0.0});
      list.add(new double[]{-4.81, 5.51, 1.5, 1.97, 0.5, 0.0});
      list.add(new double[]{-3.93, 6.17, 1.5, 2.29, 0.5, 0.0});
      list.add(new double[]{-3.05, 6.82, 1.5, 2.61, 0.5, 0.0});
      list.add(new double[]{3.05, 6.82, 1.5, 2.61, 0.5, 0.0});
      list.add(new double[]{3.93, 6.17, 1.5, 2.29, 0.5, 0.0});
      list.add(new double[]{4.81, 5.51, 1.5, 1.97, 0.5, 0.0});
      list.add(new double[]{5.7, 4.85, 1.5, 1.64, 0.5, 0.0});
      list.add(new double[]{6.58, 4.19, 1.5, 1.32, 0.5, 0.0});
      list.add(new double[]{7.46, 3.54, 1.5, 1.0, 0.5, 0.0});
      list.add(new double[]{0.0, -3.27, 4.25, 0.89, 3.56, 0.0});
      list.add(new double[]{0.0, -4.52, 4.25, 0.82, 3.56, 0.0});
      list.add(new double[]{-0.69, -7.45, 1.38, 0.79, 3.0, 0.0});
      list.add(new double[]{0.69, -7.45, 1.38, 0.79, 3.0, 0.0});
      list.add(new double[]{-0.69, -8.42, 1.38, 0.66, 3.0, 0.0});
      list.add(new double[]{0.69, -8.42, 1.38, 0.66, 3.0, 0.0});
      list.add(new double[]{-0.69, -9.39, 1.38, 0.52, 3.0, 0.0});
      list.add(new double[]{0.69, -9.39, 1.38, 0.52, 3.0, 0.0});
      list.add(new double[]{-0.69, -10.36, 1.38, 0.38, 3.0, 0.0});
      list.add(new double[]{0.69, -10.36, 1.38, 0.38, 3.0, 0.0});
      list.add(new double[]{-0.69, -10.91, 1.38, 1.3, 1.5, 0.0});
      list.add(new double[]{0.69, -10.91, 1.38, 1.3, 1.5, 0.0});
      list.add(new double[]{-0.69, -11.88, 1.38, 1.17, 1.5, 0.0});
      list.add(new double[]{0.69, -11.88, 1.38, 1.17, 1.5, 0.0});
      list.add(new double[]{-0.69, -12.85, 1.38, 1.03, 1.5, 0.0});
      list.add(new double[]{0.69, -12.85, 1.38, 1.03, 1.5, 0.0});
      list.add(new double[]{-0.69, -13.82, 1.38, 0.89, 1.5, 0.0});
      list.add(new double[]{0.69, -13.82, 1.38, 0.89, 1.5, 0.0});
      list.add(new double[]{-3.28, -11.73, 2.44, 1.74, 0.38, 0.0});
      list.add(new double[]{-1.09, -11.73, 2.44, 1.74, 0.38, 0.0});
      list.add(new double[]{1.09, -11.73, 2.44, 1.74, 0.38, 0.0});
      list.add(new double[]{3.28, -11.73, 2.44, 1.74, 0.38, 0.0});
      list.add(new double[]{-3.28, -14.14, 2.44, 1.4, 0.38, 0.0});
      list.add(new double[]{-1.09, -14.14, 2.44, 1.4, 0.38, 0.0});
      list.add(new double[]{1.09, -14.14, 2.44, 1.4, 0.38, 0.0});
      list.add(new double[]{3.28, -14.14, 2.44, 1.4, 0.38, 0.0});
      list.add(new double[]{-2.54, 6.31, 1.5, 4.63, 0.75, 0.0});
      list.add(new double[]{-3.02, 6.04, 1.5, 4.58, 1.34, 0.0});
      list.add(new double[]{-3.51, 5.78, 1.5, 4.83, 1.63, 0.0});
      list.add(new double[]{-4.0, 5.51, 1.5, 5.37, 1.63, 0.0});
      list.add(new double[]{-4.48, 5.25, 1.5, 5.91, 1.63, 0.0});
      list.add(new double[]{-4.97, 4.99, 1.5, 6.45, 1.63, 0.0});
      list.add(new double[]{-5.45, 4.72, 1.5, 6.99, 1.63, 0.0});
      list.add(new double[]{-6.33, 4.24, 1.12, 7.78, 1.38, 0.0});
      list.add(new double[]{-6.82, 3.98, 1.12, 8.32, 1.38, 0.0});
      list.add(new double[]{-7.3, 3.72, 1.12, 9.42, 0.82, 0.0});
      list.add(new double[]{-7.79, 3.45, 1.12, 9.96, 0.82, 0.0});
      list.add(new double[]{-8.28, 3.19, 1.12, 10.5, 0.82, 0.0});
      list.add(new double[]{-8.65, 2.98, 1.12, 10.92, 0.94, 0.0});
      list.add(new double[]{-9.23, 2.67, 1.12, 11.53, 0.75, 0.0});
      list.add(new double[]{2.54, 6.31, 1.5, 4.63, 0.75, 0.0});
      list.add(new double[]{3.02, 6.04, 1.5, 4.58, 1.34, 0.0});
      list.add(new double[]{3.51, 5.78, 1.5, 4.83, 1.63, 0.0});
      list.add(new double[]{4.0, 5.51, 1.5, 5.37, 1.63, 0.0});
      list.add(new double[]{4.48, 5.25, 1.5, 5.91, 1.63, 0.0});
      list.add(new double[]{4.97, 4.99, 1.5, 6.45, 1.63, 0.0});
      list.add(new double[]{5.45, 4.72, 1.5, 6.99, 1.63, 0.0});
      list.add(new double[]{6.33, 4.24, 1.12, 7.78, 1.38, 0.0});
      list.add(new double[]{6.82, 3.98, 1.12, 8.32, 1.38, 0.0});
      list.add(new double[]{7.3, 3.72, 1.12, 9.42, 0.82, 0.0});
      list.add(new double[]{7.79, 3.45, 1.12, 9.96, 0.82, 0.0});
      list.add(new double[]{8.28, 3.19, 1.12, 10.5, 0.82, 0.0});
      list.add(new double[]{8.65, 2.98, 1.12, 10.92, 0.94, 0.0});
      list.add(new double[]{9.23, 2.67, 1.12, 11.53, 0.75, 0.0});
      list.add(new double[]{-2.48, 4.5, 1.5, 4.4, 0.75, 0.0});
      list.add(new double[]{-3.31, 3.98, 1.5, 4.42, 1.27, 0.0});
      list.add(new double[]{-4.15, 3.46, 1.5, 4.96, 1.27, 0.0});
      list.add(new double[]{-4.98, 2.94, 1.5, 5.5, 1.27, 0.0});
      list.add(new double[]{-6.09, 2.24, 1.5, 6.22, 1.01, 0.0});
      list.add(new double[]{-6.98, 1.69, 1.0, 7.02, 0.75, 0.0});
      list.add(new double[]{-7.81, 1.17, 1.0, 7.56, 0.75, 0.0});
      list.add(new double[]{-8.58, 0.69, 1.0, 8.07, 0.78, 0.0});
      list.add(new double[]{-9.25, 0.27, 1.0, 8.5, 0.89, 0.0});
      list.add(new double[]{-9.42, 0.16, 1.0, 8.61, 0.92, 0.0});
      list.add(new double[]{2.48, 4.5, 1.5, 4.4, 0.75, 0.0});
      list.add(new double[]{3.31, 3.98, 1.5, 4.42, 1.27, 0.0});
      list.add(new double[]{4.15, 3.46, 1.5, 4.96, 1.27, 0.0});
      list.add(new double[]{4.98, 2.94, 1.5, 5.5, 1.27, 0.0});
      list.add(new double[]{6.09, 2.24, 1.5, 6.22, 1.01, 0.0});
      list.add(new double[]{6.98, 1.69, 1.0, 7.02, 0.75, 0.0});
      list.add(new double[]{7.81, 1.17, 1.0, 7.56, 0.75, 0.0});
      list.add(new double[]{8.58, 0.69, 1.0, 8.07, 0.78, 0.0});
      list.add(new double[]{9.25, 0.27, 1.0, 8.5, 0.89, 0.0});
      list.add(new double[]{9.42, 0.16, 1.0, 8.61, 0.92, 0.0});
      list.add(new double[]{-3.03, 1.83, 1.38, 4.03, 1.12, 0.0});
      list.add(new double[]{-3.63, 0.83, 1.38, 4.57, 1.12, 0.0});
      list.add(new double[]{-4.23, -0.18, 1.38, 5.11, 1.12, 0.0});
      list.add(new double[]{-4.83, -1.18, 1.0, 5.57, 0.97, 0.0});
      list.add(new double[]{-5.33, -2.03, 1.0, 6.24, 0.75, 0.0});
      list.add(new double[]{-5.84, -2.88, 1.0, 6.74, 0.75, 0.0});
      list.add(new double[]{-6.32, -3.7, 1.0, 7.22, 0.82, 0.0});
      list.add(new double[]{3.03, 1.83, 1.38, 4.03, 1.12, 0.0});
      list.add(new double[]{3.63, 0.83, 1.38, 4.57, 1.12, 0.0});
      list.add(new double[]{4.23, -0.18, 1.38, 5.11, 1.12, 0.0});
      list.add(new double[]{4.83, -1.18, 1.0, 5.57, 0.97, 0.0});
      list.add(new double[]{5.33, -2.03, 1.0, 6.24, 0.75, 0.0});
      list.add(new double[]{5.84, -2.88, 1.0, 6.74, 0.75, 0.0});
      list.add(new double[]{6.32, -3.7, 1.0, 7.22, 0.82, 0.0});
      return list.toArray(new double[0][]);
   }

   public NethermawEntity(EntityType<? extends NethermawEntity> type, Level world) {
      super(type, world);
      this.noPhysics = true;
      this.setNoGravity(true);
      this.xpReward = 0;
   }

   public static Builder createNethermawAttributes() {
      return Mob.createMobAttributes()
         .add(Attributes.MAX_HEALTH, 400.0)
         .add(Attributes.MOVEMENT_SPEED, 0.6)
         .add(Attributes.FOLLOW_RANGE, 64.0)
         .add(Attributes.KNOCKBACK_RESISTANCE, 1.0);
   }

   protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder) {
      super.defineSynchedData(builder);
      builder.define(STATE, (byte)0);
   }

   public byte getBehaviorState() {
      return (Byte)this.entityData.get(STATE);
   }

   private void setBehaviorState(byte state) {
      this.entityData.set(STATE, state);
   }

   public boolean isSubmergedState() {
      byte s = this.getBehaviorState();
      return s == 4 || s == 5;
   }

   @Override
   protected void addAdditionalSaveData(ValueOutput out) {
      super.addAdditionalSaveData(out);
      out.putByte("BehaviorState", this.getBehaviorState());
      out.putInt("StateTimer", this.stateTimer);
      out.putInt("DiveClock", this.diveClock);
      out.putInt("NextDiveAt", this.nextDiveAt);
      out.putLong("LastRiderTime", this.lastRiderTime);
      out.putLong("NoDespawnBefore", this.noDespawnBefore);
      out.putLong("LastMountTime", this.lastMountTime);
      if (!Double.isNaN(this.surfaceY)) {
         out.putDouble("SurfaceY", this.surfaceY);
      }

      if (this.target != null) {
         out.putDouble("TargetX", this.target.x);
         out.putDouble("TargetY", this.target.y);
         out.putDouble("TargetZ", this.target.z);
         out.putBoolean("TargetIsDock", this.targetIsDock);
      }

      if (this.lastDock != null) {
         out.putDouble("DockX", this.lastDock.x);
         out.putDouble("DockY", this.lastDock.y);
         out.putDouble("DockZ", this.lastDock.z);
      }

      double[] recent = new double[this.recentTargets.size() * 2];
      int n = 0;
      for (Vec3 v : this.recentTargets) {
         recent[n++] = v.x;
         recent[n++] = v.z;
      }

      out.store("RecentTargets", Codec.DOUBLE.listOf(), Arrays.stream(recent).boxed().toList());
   }

   @Override
   protected void readAdditionalSaveData(ValueInput in) {
      super.readAdditionalSaveData(in);
      byte s = in.getByteOr("BehaviorState", (byte)0);
      this.setBehaviorState(s >= 0 && s < STATE_NAMES.length ? s : 0);
      this.stateTimer = in.getIntOr("StateTimer", 0);
      this.diveClock = in.getIntOr("DiveClock", 0);
      this.nextDiveAt = in.getIntOr("NextDiveAt", -1);
      this.lastRiderTime = in.getLongOr("LastRiderTime", -4611686018427387904L);
      this.noDespawnBefore = in.getLongOr("NoDespawnBefore", -4611686018427387904L);
      this.lastMountTime = in.getLongOr("LastMountTime", -4611686018427387904L);
      this.surfaceY = in.getDoubleOr("SurfaceY", Double.NaN);
      double tx = in.getDoubleOr("TargetX", Double.NaN);
      if (!Double.isNaN(tx)) {
         this.target = new Vec3(tx, in.getDoubleOr("TargetY", 0.0), in.getDoubleOr("TargetZ", 0.0));
         this.targetIsDock = in.getBooleanOr("TargetIsDock", false);
      }

      double dx = in.getDoubleOr("DockX", Double.NaN);
      if (!Double.isNaN(dx)) {
         this.lastDock = new Vec3(dx, in.getDoubleOr("DockY", 0.0), in.getDoubleOr("DockZ", 0.0));
      }

      this.recentTargets.clear();
      List<Double> recent = in.read("RecentTargets", Codec.DOUBLE.listOf()).orElse(List.of());
      for (int i = 0; i + 1 < recent.size(); i += 2) {
         this.recentTargets.add(new Vec3(recent.get(i), 0.0, recent.get(i + 1)));
      }

      this.dockAmount = this.prevDockAmount = this.getBehaviorState() == 1 ? 1.0F : 0.0F;
   }

   public boolean checkSpawnRules(LevelAccessor world, EntitySpawnReason spawnReason) {
      return spawnReason != EntitySpawnReason.NATURAL && spawnReason != EntitySpawnReason.CHUNK_GENERATION && spawnReason != EntitySpawnReason.SPAWNER;
   }

   public boolean checkSpawnObstruction(LevelReader world) {
      return world.isUnobstructed(this);
   }

   public int getMaxSpawnClusterSize() {
      return 1;
   }

   @Nullable
   public SpawnGroupData finalizeSpawn(ServerLevelAccessor world, DifficultyInstance difficulty, EntitySpawnReason spawnReason, @Nullable SpawnGroupData entityData) {
      this.setYRot(this.random.nextFloat() * 360.0F);
      this.yBodyRot = this.yHeadRot = this.getYRot();
      if (spawnReason == EntitySpawnReason.SPAWN_ITEM_USE || spawnReason == EntitySpawnReason.COMMAND) {
         this.setPersistenceRequired();
      } else if (spawnReason == EntitySpawnReason.EVENT) {
         this.noDespawnBefore = world.getLevel().getGameTime() + 2400L;
      }

      double s = findLavaSurface(world, this.getX(), this.getZ(), Mth.floor(this.getY()) + 2, 20);
      if (!Double.isNaN(s)) {
         this.surfaceY = s;
         this.setPos(this.getX(), s - 2.0, this.getZ());
         if (spawnReason == EntitySpawnReason.EVENT || spawnReason == EntitySpawnReason.SPAWN_ITEM_USE) {
            this.setPos(this.getX(), s - 2.0 - 11.5, this.getZ());
            this.enterState((byte)6, 200);
         }
      }

      this.nextDiveAt = this.rollNextDive();
      return super.finalizeSpawn(world, difficulty, spawnReason, entityData);
   }

   public static double despawnDistance(ServerLevel world) {
      int sim = world.getServer().getPlayerList().getSimulationDistance();
      return Mth.clamp((sim - 1) * 16.0, 48.0, 128.0);
   }

   public boolean removeWhenFarAway(double distanceSquared) {
      return false;
   }

   public void checkDespawn() {
      this.noActionTime = 0;
      if (!this.isPersistenceRequired()) {
         long now = this.level().getGameTime();
         if (now - this.lastRiderTime >= 12000L && now >= this.noDespawnBefore) {
            if (this.level() instanceof ServerLevel world) {
               Entity player = world.getNearestPlayer(this, -1.0);
               if (player != null) {
                  double limit = despawnDistance(world);
                  if (player.distanceToSqr(this) > limit * limit) {
                     this.discard();
                  }
               }
            }
         }
      }
   }

   public boolean shouldDespawnInPeaceful() {
      return false;
   }

   @Override
   public boolean isInvulnerableTo(ServerLevel level, DamageSource source) {
      return !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && !NethermawPower.greatKind(source);
   }

   @Override
   public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
      if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
         return super.hurtServer(level, source, amount);
      } else if (NethermawPower.great(source, amount)) {
         NethermawPower.struck(this, level, source);
         return false;
      } else {
         if (source.getDirectEntity() instanceof Projectile p) {
            this.deflectProjectile(p);
         }

         return false;
      }
   }

   public boolean isPushable() {
      return false;
   }

   public boolean isPushedByFluid() {
      return false;
   }

   public boolean canUsePortal(boolean allowVehicles) {
      return false;
   }

   @Override
   public boolean canBeCollidedWith(@Nullable Entity other) {
      return false;
   }

   public boolean canBeLeashed() {
      return false;
   }

   protected MovementEmission getMovementEmission() {
      return MovementEmission.NONE;
   }

   public boolean fireImmune() {
      return true;
   }

   public AABB getBoundingBoxForCulling() {
      return this.getBoundingBox().inflate(18.0, 12.0, 18.0);
   }

   public boolean shouldRenderAtSqrDistance(double distance) {
      return distance < 50176.0;
   }

   protected EntityDimensions getDefaultDimensions(Pose pose) {
      return super.getDefaultDimensions(pose);
   }

   protected SoundEvent getAmbientSound() {
      return this.isSubmergedState() ? null : Nethermaws.CALL;
   }

   public int getAmbientSoundInterval() {
      return 700;
   }

   protected float getSoundVolume() {
      return 3.0F;
   }

   public float getVoicePitch() {
      return 0.92F + this.random.nextFloat() * 0.14F;
   }

   @Nullable
   protected SoundEvent getHurtSound(DamageSource source) {
      return null;
   }

   @Nullable
   protected SoundEvent getDeathSound() {
      return null;
   }

   public Vec3 localToWorld(double x, double y, double z) {
      return this.localToWorld(x, y, z, this.getYRot());
   }

   public Vec3 localToWorld(double x, double y, double z, float yawDeg) {
      double yaw = Math.toRadians(yawDeg);
      double sin = Math.sin(yaw);
      double cos = Math.cos(yaw);
      return new Vec3(this.getX() + x * cos - z * sin, this.getY() + y, this.getZ() + x * sin + z * cos);
   }

   public Vec3 forward() {
      double yaw = Math.toRadians(this.getYRot());
      return new Vec3(-Math.sin(yaw), 0.0, Math.cos(yaw));
   }

   static boolean isLava(LevelReader world, BlockPos pos) {
      return world.getFluidState(pos).is(FluidTags.LAVA);
   }

   static double findLavaSurface(LevelReader world, double x, double z, int fromY, int depth) {
      MutableBlockPos m = new MutableBlockPos();
      int bx = Mth.floor(x);
      int bz = Mth.floor(z);
      int bottom = Math.max(world.getMinY(), fromY - depth);

      for (int y = fromY; y >= bottom; y--) {
         m.set(bx, y, bz);
         FluidState fs = world.getFluidState(m);
         if (fs.is(FluidTags.LAVA)) {
            m.set(bx, y + 1, bz);
            if (!world.getFluidState(m).is(FluidTags.LAVA)) {
               return y + 0.8888888888888888;
            }
         }
      }

      return Double.NaN;
   }

   private static int lavaColumn(Level world, int bx, int by, int bz) {
      return LavaNav.lavaColumn(world, bx, by, bz);
   }

   public static int headroomBlocks() {
      return HEADROOM_BLOCKS;
   }

   public void tick() {
      Vec3 before = this.position();
      float yawBefore = this.getYRot();
      super.tick();
      this.yBodyRot = this.yHeadRot = this.getYRot();
      this.yBodyRotO = this.yRotO;
      this.yHeadRotO = this.yRotO;
      this.prevDockAmount = this.dockAmount;
      float dockTarget = this.getBehaviorState() == 1 ? 1.0F : 0.0F;
      this.dockAmount = this.dockAmount + Mth.clamp(dockTarget - this.dockAmount, -0.035F, 0.035F);
      if (this.level().isClientSide()) {
         this.tickClientAnimation();
      } else {
         this.tickServerSegments();
         // its first-sight film waits until it comes up, and plays from the breach (NethermawPower.breached)
         if (this.isSubmergedState() || this.getBehaviorState() == STATE_SURFACING && !this.breachSplashed) {
            BossIntros.hold(this);
         } else {
            BossIntros.unhold(this);
         }
      }

      this.updateSegments();
      Vec3 delta = this.position().subtract(before);
      float dYaw = Mth.wrapDegrees(this.getYRot() - yawBefore);
      this.carryRiders(before, delta, dYaw);
   }

   public void travel(Vec3 movementInput) {
      if (this.level() instanceof ServerLevel world) {
         byte var31 = this.getBehaviorState();
         int scanFrom = Double.isNaN(this.surfaceY)
            ? Mth.floor(this.getY()) + 9 + 6
            : Math.max(Mth.floor(this.getY()), Mth.floor(this.surfaceY)) + 3;
         double s = findLavaSurface(world, this.getX(), this.getZ(), scanFrom, Double.isNaN(this.surfaceY) ? 25 : 14);
         if (!Double.isNaN(s)) {
            this.surfaceY = s;
         }

         if (Double.isNaN(this.surfaceY)) {
            BlockPos below = BlockPos.containing(this.getX(), this.getY() - 0.05, this.getZ());
            if (world.getBlockState(below).getCollisionShape(world, below).isEmpty() && this.getY() > world.getMinY()) {
               this.setPos(this.getX(), this.getY() - 0.12, this.getZ());
            }

            this.setDeltaMovement(Vec3.ZERO);
            this.tickWatchdog(world, false);
         } else if (DEV_MOTION == 1) {
            if (!Double.isNaN(DEV_DEPTH) && !Double.isNaN(this.surfaceY)) {
               this.setPos(this.getX(), this.surfaceY - DEV_DEPTH, this.getZ());
            }

            this.setDeltaMovement(Vec3.ZERO);
         } else {
            if (this.nextDiveAt < 0) {
               this.nextDiveAt = this.rollNextDive();
            }

            this.intentionallyStill = false;
            double targetSpeed = 0.0;
            boolean steer = false;
            double desiredY = this.surfaceY - 2.0;
            switch (var31) {
               case 0:
                  steer = true;
                  targetSpeed = 0.22;
                  if (this.target != null) {
                     double dist = this.horizontalDistance(this.target);
                     if (this.targetIsDock) {
                        targetSpeed = 0.22 * Mth.clamp(dist / 14.0, 0.2, 1.0);
                     }

                     if (this.arrived(dist)) {
                        if (this.targetIsDock) {
                           this.lastDock = this.target;
                           this.enterState((byte)1, DOCK_MIN_TICKS + this.random.nextInt(Math.max(1, DOCK_RANDOM_TICKS)));
                        } else {
                           this.target = null;
                        }
                     } else if (!this.makingProgress(dist)) {
                        this.target = null;
                     }
                  }

                  this.diveClock++;
                  if (DEV_MOTION == 0 && this.diveClock >= this.nextDiveAt && world.getGameTime() - this.lastMountTime >= MOUNT_GRACE_TICKS) {
                     this.enterState((byte)3, WARNING_TICKS);
                  }
                  break;
               case 1:
                  targetSpeed = 0.0;
                  this.stateTimer--;
                  boolean passengerAboard = this.stateTimer % 10 == 0 && this.hasRiders();
                  if (passengerAboard && this.stateTimer > 100) {
                     this.stateTimer = 100;
                  }

                  if (this.stateTimer <= 0) {
                     this.pickTarget(world);
                     this.enterState((byte)2, 55);
                  }
                  break;
               case 2:
                  targetSpeed = -0.07;
                  if (this.target != null) {
                     double dx = this.target.x - this.getX();
                     double dz = this.target.z - this.getZ();
                     float desired = (float)(Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F;
                     float diff = Mth.wrapDegrees(desired - this.getYRot());
                     this.setYRot(this.getYRot() + Mth.clamp(diff, -TURN_RATE * 0.7F, TURN_RATE * 0.7F));
                  }

                  if (--this.stateTimer <= 0) {
                     this.enterState((byte)0, 0);
                  }
                  break;
               case 3:
                  steer = true;
                  targetSpeed = 0.1;
                  this.moveOnPastTarget();
                  if (this.stateTimer == WARNING_TICKS) {
                     this.playSound(Nethermaws.WARNING, 5.0F, 1.0F);
                  }

                  if (this.stateTimer == 100) {
                     this.playSound(Nethermaws.GRUMBLE, 4.0F, 1.0F);
                  }

                  if (this.stateTimer == 30) {
                     this.playSound(Nethermaws.QUICK, 4.0F, 1.0F);
                  }

                  if (--this.stateTimer <= 0) {
                     this.enterState((byte)4, 90);
                     world.broadcastEntityEvent(this, (byte)60);
                     this.playSound(SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 4.0F, 0.5F);
                     this.playSound(SoundEvents.LAVA_EXTINGUISH, 3.0F, 0.5F);
                  }
                  break;
               case 4:
                  steer = true;
                  targetSpeed = 0.16;
                  desiredY = this.surfaceY - 2.0 - 9.5;
                  this.moveOnPastTarget();
                  if (--this.stateTimer <= 0 || this.getY() <= desiredY + 0.05) {
                     this.enterState((byte)5, SUBMERGED_MIN_TICKS + this.random.nextInt(Math.max(1, SUBMERGED_RANDOM_TICKS)));
                  }
                  break;
               case 5:
                  steer = true;
                  targetSpeed = 0.16;
                  desiredY = this.surfaceY - 2.0 - 9.5;
                  this.moveOnPastTarget();
                  if (--this.stateTimer <= 0) {
                     this.enterState((byte)6, 120);
                  }
                  break;
               case 6:
                  steer = true;
                  targetSpeed = 0.132;
                  this.moveOnPastTarget();
                  if (!this.breachSplashed && this.getY() >= this.surfaceY - 2.0 - 2.0) {
                     this.breachSplashed = true;
                     NethermawPower.breached(this, world);
                     world.broadcastEntityEvent(this, (byte)61);
                     this.playSound(Nethermaws.BREACH, 4.0F, 1.0F);
                     this.playSound(SoundEvents.GENERIC_SPLASH, 4.0F, 0.55F);
                  }

                  if (this.getY() >= this.surfaceY - 2.0 - 0.02 || --this.stateTimer <= 0) {
                     this.diveClock = 0;
                     this.nextDiveAt = this.rollNextDive();
                     this.enterState((byte)0, 0);
                  }
                  break;
               default:
                  this.enterState((byte)0, 0);
            }

            if (DEV_MOTION == 2) {
               steer = false;
               if (DEV_TURN != 0.0F) {
                  this.setYRot(this.getYRot() + DEV_TURN);
               }
            }

            if (steer) {
               if (this.target == null && --this.pickCooldown <= 0) {
                  this.pickTarget(world);
               }

               int ys = Mth.floor(this.surfaceY);
               int corridor = this.tickCount - this.rocksSeenAge < 100 ? 5 : ROUTE_HALF_WIDTH;
               if (this.target != null
                  && !this.recoveryTarget
                  && this.tickCount % 40 == 0
                  && this.horizontalDistance(this.target) > 6.0
                  && !this.routeOk(world, this.getX(), this.getZ(), this.target.x, this.target.z, ys, corridor)) {
                  this.target = null;
               }

               boolean approachingDock = this.target != null && this.targetIsDock && this.horizontalDistance(this.target) < 18.0;
               boolean watchRocks = !this.recoveryTarget && targetSpeed > 0.0;
               boolean lookAhead = watchRocks && !approachingDock;
               NethermawEntity.Ahead ahead = watchRocks ? this.lookAhead(world, ys, lookAhead, this.target != null) : new NethermawEntity.Ahead();
               int bias = lookAhead ? this.obstacleBias(ahead) : 0;
               if (ahead.strays == 0) {
                  this.rockSide = 0;
                  this.lastRockHeading = Float.NaN;
                  this.haveKeyRock = false;
               }

               double snout = ahead.land[1];
               boolean brake = snout <= 18.275;
               boolean backOff = snout <= 12.275;
               float rate = Math.abs(this.speed) < 0.06 ? TURN_RATE * 1.6F : TURN_RATE;
               float diff = 0.0F;
               if (this.target != null) {
                  double dx = this.target.x - this.getX();
                  double dz = this.target.z - this.getZ();
                  float desired = (float)(Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F;
                  diff = Mth.wrapDegrees(desired - this.getYRot());
                  if (ahead.strays > 0) {
                     diff = this.rockSteer(ahead, diff, Math.abs(this.speed) / Math.toRadians(rate));
                  }
               }

               float turn;
               if (bias == 99) {
                  if (this.avoidDir == 0) {
                     this.avoidDir = this.target != null && diff != 0.0F ? (diff > 0.0F ? 1 : -1) : (this.random.nextBoolean() ? 1 : -1);
                  }

                  targetSpeed = -0.035;
                  turn = this.avoidDir * rate;
               } else if (bias != 0 && (this.target == null || Math.abs(diff) < 60.0F)) {
                  if (this.avoidDir == 0) {
                     this.avoidDir = bias;
                  }

                  turn = this.avoidDir * rate;
                  if (backOff) {
                     targetSpeed = -0.035;
                  } else if (brake) {
                     targetSpeed = 0.0;
                  }
               } else if (this.target != null) {
                  this.avoidDir = 0;
                  turn = Mth.clamp(diff, -rate, rate);
                  if (Math.abs(diff) > 50.0F && targetSpeed > 0.0) {
                     targetSpeed *= 0.35;
                  }

                  if (backOff) {
                     targetSpeed = -0.035;
                  } else if (brake) {
                     targetSpeed = 0.0;
                  }
               } else {
                  this.avoidDir = 0;
                  turn = 0.0F;
                  targetSpeed = 0.0;
               }

               if (bias == 0 && !brake) {
                  this.avoidDir = 0;
               }

               this.setYRot(this.getYRot() + turn);
            }

            this.tickWatchdog(world, this.intentionallyStill || var31 == 1 || var31 == 2 || DEV_MOTION != 0);
            if (DEV_MOTION == 2) {
               this.speed = targetSpeed * DEV_SPEED_MULT;
            } else {
               this.speed = this.speed + Mth.clamp(targetSpeed - this.speed, -0.012, 0.008);
            }

            if (Math.abs(this.speed) < 0.002 && targetSpeed == 0.0) {
               this.speed = 0.0;
            }

            double vy = 0.0;
            if (!Double.isNaN(DEV_DEPTH)) {
               desiredY = this.surfaceY - DEV_DEPTH;
            }

            double dy = desiredY - this.getY();
            if (var31 == 4) {
               vy = Mth.clamp(dy, -0.11 * DEV_DIVE_MULT, 0.0);
            } else if (var31 == 6) {
               vy = Mth.clamp(dy, -0.15, 0.15);
            } else {
               double lim = Double.isNaN(DEV_DEPTH) ? 0.05 : 0.5;
               vy = Mth.clamp(dy, -lim, lim);
            }

            Vec3 fwd = this.forward();
            Vec3 motion = new Vec3(fwd.x * this.speed, vy, fwd.z * this.speed);
            this.setPos(this.getX() + motion.x, this.getY() + motion.y, this.getZ() + motion.z);
            this.setDeltaMovement(motion);
            this.needsSync = true;
         }
      }
   }

   /**
    * An Emberborn's call from the shore at {@code caller}: it turns for them and noses up to the shore nearest them, or
    * comes as near as open lava lets it. Not while it is warning or going down. False if it can't come.
    */
   public boolean callTo(ServerLevel world, Vec3 caller) {
      byte st = this.getBehaviorState();
      if (Double.isNaN(this.surfaceY) || st == STATE_WARNING || st == STATE_DIVING) {
         return false;
      }

      int ys = Mth.floor(this.surfaceY);
      double cx = this.getX();
      double cz = this.getZ();
      double dx = caller.x - cx;
      double dz = caller.z - cz;
      double len = Math.sqrt(dx * dx + dz * dz);
      if (len < 1.0) {
         return false;
      }

      double dxr = dx / len;
      double dzr = dz / len;
      double lastLava = -1.0;
      for (double t = 4.0; t <= len + 16.0; t++) {
         int bx = Mth.floor(cx + dxr * t);
         int bz = Mth.floor(cz + dzr * t);
         int col = lavaColumn(world, bx, ys, bz);
         if (col < 0) {
            break;
         }

         if (col == 1) {
            lastLava = t;
         } else if (!this.smallObstacle(world, bx, ys, bz)) {
            break;
         }
      }

      if (lastLava < 0.0) {
         return false;
      }

      double stop = lastLava - SNOUT_TIP - DOCK_GAP;
      boolean dock = stop > 6.0 && Math.abs(lastLava - len) < 16.0;
      double along = dock ? stop : lastLava - DESTINATION_RADIUS;
      if (along < 6.0) {
         return false;
      }

      Vec3 point = new Vec3(cx + dxr * along, this.surfaceY, cz + dzr * along);
      if (!this.routeOk(world, cx, cz, point.x, point.z, ys)) {
         return false;
      }

      this.target = point;
      this.targetIsDock = dock;
      this.recoveryTarget = false;
      this.pickCooldown = 40;
      this.progressDist = Double.MAX_VALUE;
      this.progressTicks = 0;
      this.nextDiveAt = Math.max(this.nextDiveAt, this.diveClock + MOUNT_GRACE_TICKS * 2);
      if (st == STATE_DOCKED || st == STATE_DEPARTING) {
         this.enterState(STATE_CRUISE, 0);
      } else if (st == STATE_SUBMERGED) {
         this.enterState(STATE_SURFACING, 120);
      }

      return true;
   }

   /** Struck by great power: it takes no hurt, only offence, and goes down (with its warning, so riders can get off). */
   void greatBlow(ServerLevel world) {
      byte st = this.getBehaviorState();
      if (st == STATE_CRUISE || st == STATE_DOCKED || st == STATE_DEPARTING) {
         this.enterState(STATE_WARNING, WARNING_TICKS);
      }

      this.playSound(Nethermaws.GRUMBLE, 4.0F, 0.8F);
   }

   private int rollNextDive() {
      return Math.max(DIVE_COOLDOWN_TICKS, DIVE_MIN_TICKS + this.random.nextInt(Math.max(1, DIVE_RANDOM_TICKS)));
   }

   private void onMounted(long now) {
      this.lastMountTime = now;
      this.nextDiveAt = Math.max(this.nextDiveAt, this.diveClock + MOUNT_GRACE_TICKS);
   }

   private void enterState(byte state, int timer) {
      this.setBehaviorState(state);
      this.stateTimer = timer;
      this.progressDist = Double.MAX_VALUE;
      this.progressTicks = 0;
      if (state == 6) {
         this.breachSplashed = false;
      }
   }

   public void forceState(byte state) {
      if (this.level() instanceof ServerLevel world) {
         switch (state) {
            case 1:
               this.enterState((byte)1, DOCK_MIN_TICKS);
               break;
            case 2:
               this.pickTarget(world);
               this.enterState((byte)2, 55);
               break;
            case 3:
               this.enterState((byte)3, WARNING_TICKS);
               break;
            case 4:
               this.enterState((byte)4, 90);
               break;
            case 5:
               this.enterState((byte)5, SUBMERGED_MIN_TICKS);
               break;
            case 6:
               this.enterState((byte)6, 120);
               break;
            default:
               this.enterState((byte)0, 0);
         }
      }
   }

   public String describe() {
      return STATE_NAMES[this.getBehaviorState()]
         + " timer="
         + this.stateTimer
         + " diveIn="
         + (this.nextDiveAt - this.diveClock)
         + " graceLeft="
         + Math.max(0L, MOUNT_GRACE_TICKS - (this.level().getGameTime() - this.lastMountTime))
         + " stuckEvents="
         + this.stuckEvents
         + (this.recoveryTarget ? " (recovering)" : "")
         + " target="
         + (
            this.target == null
               ? "none"
               : String.format("%.0f,%.0f,%.0f%s", this.target.x, this.target.y, this.target.z, this.targetIsDock ? " (shore)" : "")
         )
         + " surface="
         + String.format("%.2f", this.surfaceY)
         + " riders="
         + (this.hasRiders() ? "yes" : "no")
         + String.format(" pos=%.1f,%.1f,%.1f yaw=%.0f", this.getX(), this.getY(), this.getZ(), this.getYRot());
   }

   private double horizontalDistance(Vec3 p) {
      double dx = p.x - this.getX();
      double dz = p.z - this.getZ();
      return Math.sqrt(dx * dx + dz * dz);
   }

   private void moveOnPastTarget() {
      if (this.target != null) {
         double dist = this.horizontalDistance(this.target);
         if (this.arrived(dist) || !this.makingProgress(dist)) {
            this.target = null;
         }
      }
   }

   private boolean arrived(double dist) {
      if (dist < (this.targetIsDock ? 0.4 : 1.2)) {
         return true;
      } else if (this.target == null) {
         return false;
      } else {
         Vec3 to = new Vec3(this.target.x - this.getX(), 0.0, this.target.z - this.getZ());
         return dist < 5.0 && to.dot(this.forward()) < 0.0;
      }
   }

   private boolean makingProgress(double dist) {
      if (dist < this.progressDist - 0.5) {
         this.progressDist = dist;
         this.progressTicks = 0;
         return true;
      } else {
         if (this.target != null) {
            Vec3 to = new Vec3(this.target.x - this.getX(), 0.0, this.target.z - this.getZ());
            if (to.lengthSqr() > 1.0E-6 && to.normalize().dot(this.forward()) < 0.5) {
               return true;
            }
         }

         return ++this.progressTicks < NO_PROGRESS_TICKS;
      }
   }

   private boolean routeOk(ServerLevel world, double x0, double z0, double x1, double z1, int ys) {
      return this.routeOk(world, x0, z0, x1, z1, ys, ROUTE_HALF_WIDTH);
   }

   private boolean routeOk(ServerLevel world, double x0, double z0, double x1, double z1, int ys, int halfWidth) {
      return LavaNav.routeClear(world, x0, z0, x1, z1, ys, halfWidth, MIN_LAVA_DEPTH, HEADROOM_BLOCKS, this.obstacles(world, ys));
   }

   private int massAt(ServerLevel world, int bx, int ys, int bz) {
      long k = LavaNav.key(bx, bz);
      int cap = OBSTACLE_MAX_COLUMNS;
      int[] c = this.massCache.get(k);
      if (c != null && this.tickCount - c[1] < 200 && c[2] == cap) {
         return c[0];
      } else {
         if (this.massCache.size() > 8192) {
            this.massCache.values().removeIf(e -> this.tickCount - e[1] >= 200);
            if (this.massCache.size() > 8192) {
               this.massCache.clear();
            }
         }

         int[][] near = new int[][]{{bx + 1, bz}, {bx - 1, bz}, {bx, bz + 1}, {bx, bz - 1}};

         for (int[] n : near) {
            int[] e = this.massCache.get(LavaNav.key(n[0], n[1]));
            if (e != null && this.tickCount - e[1] < 200 && e[2] == cap && e[0] > cap && LavaNav.lavaColumn(world, bx, ys, bz) == 0) {
               this.massCache.put(k, e);
               return e[0];
            }
         }

         HashSet<Long> walked = new HashSet<>();
         int size = LavaNav.massSize(world, bx, ys, bz, cap, walked);
         int[] entry = new int[]{size, this.tickCount, cap};

         for (Long w : walked) {
            this.massCache.put(w, entry);
         }

         this.massCache.put(k, entry);
         return size;
      }
   }

   private boolean smallObstacle(ServerLevel world, int bx, int ys, int bz) {
      return this.massAt(world, bx, ys, bz) <= OBSTACLE_MAX_COLUMNS;
   }

   private LavaNav.Obstacles obstacles(ServerLevel world, int ys) {
      return (bx, bz) -> this.smallObstacle(world, bx, ys, bz);
   }

   private boolean recentlyVisited(Vec3 p) {
      double r2 = RECENT_TARGET_RADIUS * RECENT_TARGET_RADIUS;

      for (Vec3 v : this.recentTargets) {
         double dx = v.x - p.x;
         double dz = v.z - p.z;
         if (dx * dx + dz * dz < r2) {
            return true;
         }
      }

      return false;
   }

   private void remember(Vec3 p) {
      if (RECENT_TARGET_MEMORY > 0) {
         this.recentTargets.addLast(p);

         while (this.recentTargets.size() > RECENT_TARGET_MEMORY) {
            this.recentTargets.pollFirst();
         }
      }
   }

   private void pickTarget(ServerLevel world) {
      this.target = null;
      this.targetIsDock = false;
      this.recoveryTarget = false;
      this.pickCooldown = 40;
      this.progressDist = Double.MAX_VALUE;
      this.progressTicks = 0;
      if (!this.pickTarget(world, true)) {
         this.pickTarget(world, false);
      }
   }

   private boolean pickTarget(ServerLevel world, boolean useRecency) {
      int ys = Mth.floor(this.surfaceY);
      double cx = this.getX();
      double cz = this.getZ();

      record Candidate(Vec3 point, boolean dock, double weight, double dxr, double dzr, double stop) {
      }

      List<Candidate> candidates = new ArrayList<>();
      int rays = 36;
      double maxRange = 150.0;
      double minTrip = 30.0;
      double phase = this.random.nextDouble();

      for (int i = 0; i < rays; i++) {
         double a = (i + phase) * ((Math.PI * 2) / rays);
         double dxr = Math.cos(a);
         double dzr = Math.sin(a);
         double lastLava = -1.0;
         double lastRock = -1.0;
         boolean shore = false;
         double rockRun = 0.0;

         for (double t = 4.0; t <= maxRange; t++) {
            int bx = Mth.floor(cx + dxr * t);
            int bz = Mth.floor(cz + dzr * t);
            int col = LavaNav.lavaColumn(world, bx, ys, bz);
            if (col < 0) {
               break;
            }

            if (col == 1) {
               lastLava = t;
               rockRun = 0.0;
            } else {
               if (!this.smallObstacle(world, bx, ys, bz) || !(++rockRun <= 14.0)) {
                  shore = rockRun <= 14.0 && LavaNav.solidAt(world, bx, ys, bz);
                  break;
               }

               lastRock = t;
            }
         }

         if (!(lastLava < 0.0)) {
            if (shore && lastLava >= minTrip && lastLava - lastRock > 24.0) {
               double stop = lastLava - 14.875 - 0.5;
               if (stop > 6.0) {
                  Vec3 dock = new Vec3(cx + dxr * stop, this.surfaceY, cz + dzr * stop);
                  boolean farFromLast = this.lastDock == null || dock.distanceTo(this.lastDock) >= 28.0;
                  if (farFromLast && (!useRecency || !this.recentlyVisited(dock))) {
                     candidates.add(new Candidate(dock, true, 1.0 + Math.sqrt(lastLava) / 6.0, dxr, dzr, stop));
                  }
               }
            }

            double roam = Math.min(lastLava - DESTINATION_RADIUS, 30.0 + this.random.nextDouble() * 50.0);
            if (roam >= 24.0) {
               Vec3 p = new Vec3(cx + dxr * roam, this.surfaceY, cz + dzr * roam);
               if (!useRecency || !this.recentlyVisited(p)) {
                  candidates.add(new Candidate(p, false, 0.6 + Math.sqrt(roam) / 8.0, dxr, dzr, roam));
               }
            }
         }
      }

      while (!candidates.isEmpty()) {
         double total = 0.0;

         for (Candidate c : candidates) {
            total += c.weight();
         }

         double r = this.random.nextDouble() * total;
         int idx = candidates.size() - 1;

         for (int i = 0; i < candidates.size(); i++) {
            r -= candidates.get(i).weight();
            if (r <= 0.0) {
               idx = i;
               break;
            }
         }

         Candidate c = candidates.remove(idx);
         boolean ok;
         if (c.dock()) {
            ok = LavaNav.headroomDisc(world, c.point().x, ys, c.point().z, 6, HEADROOM_BLOCKS)
               && LavaNav.freeOfRocks(
                  world,
                  cx + c.dxr() * (c.stop() - 40.0),
                  cz + c.dzr() * (c.stop() - 40.0),
                  cx + c.dxr() * (c.stop() + 12.0),
                  cz + c.dzr() * (c.stop() + 12.0),
                  ys,
                  12,
                  this.obstacles(world, ys)
               )
               && this.routeOk(world, cx, cz, c.point().x, c.point().z, ys);
         } else {
            ok = LavaNav.openPoint(world, c.point().x, ys, c.point().z, DESTINATION_RADIUS, MIN_LAVA_DEPTH, HEADROOM_BLOCKS)
               && LavaNav.rockFreeDisc(world, c.point().x, ys, c.point().z, 12, this.obstacles(world, ys))
               && this.routeOk(world, cx, cz, c.point().x, c.point().z, ys);
         }

         if (ok) {
            this.target = c.point();
            this.targetIsDock = c.dock();
            this.remember(this.target);
            return true;
         }
      }

      return false;
   }

   private NethermawEntity.Ahead lookAhead(ServerLevel world, int ys, boolean watchLand, boolean watchStrip) {
      NethermawEntity.Ahead a = new NethermawEntity.Ahead();
      if (watchLand) {
         double[] sides = new double[]{3.5, 0.0, -3.5};

         for (int i = 0; i < 3; i++) {
            for (double ahead = 6.0; ahead <= 24.0; ahead += 2.0) {
               Vec3 p = this.localToWorld(sides[i], 0.0, ahead);
               int bx = Mth.floor(p.x);
               int bz = Mth.floor(p.z);
               if (lavaColumn(world, bx, ys, bz) == 0 && !this.smallObstacle(world, bx, ys, bz)) {
                  a.land[i] = ahead;
                  break;
               }
            }
         }
      }

      if (!watchStrip) {
         return a;
      } else {
         if (this.tickCount - this.lastRocksAge >= (this.lastRocksStrays > 0 ? 2 : 5)) {
            this.lastRocksAge = this.tickCount;
            this.lastRocks = this.scanRocks(world, ys);
            this.lastRocksStrays = 0;

            for (double[] r : this.lastRocks) {
               if (r[2] > 0.0) {
                  this.lastRocksStrays++;
               }
            }
         }

         if (watchLand) {
            a.rocks = this.lastRocks;
         } else {
            List<double[]> strays = new ArrayList<>();

            for (double[] rx : this.lastRocks) {
               if (rx[2] > 0.0) {
                  strays.add(rx);
               }
            }

            a.rocks = strays;
         }

         a.strays = this.lastRocksStrays;
         if (a.strays > 0) {
            this.rocksSeenAge = this.tickCount;
         }

         return a;
      }
   }

   private List<double[]> scanRocks(ServerLevel world, int ys) {
      List<double[]> rocks = new ArrayList<>();
      List<double[]> land = new ArrayList<>();
      double yaw = Math.toRadians(this.getYRot());
      double sin = Math.sin(yaw);
      double cos = Math.cos(yaw);
      double reach = Math.hypot(12.0, Math.max(17.0, 40.0)) + 1.0;
      int x0 = Mth.floor(this.getX() - reach);
      int x1 = Mth.floor(this.getX() + reach);
      int z0 = Mth.floor(this.getZ() - reach);
      int z1 = Mth.floor(this.getZ() + reach);

      for (int bx = x0; bx <= x1; bx++) {
         for (int bz = z0; bz <= z1; bz++) {
            double dx = bx + 0.5 - this.getX();
            double dz = bz + 0.5 - this.getZ();
            double lateral = dx * cos + dz * sin;
            double along = -dx * sin + dz * cos;
            if (!(Math.abs(lateral) > 12.0) && !(along < -17.0) && !(along > 40.0) && lavaColumn(world, bx, ys, bz) == 0) {
               boolean small = this.smallObstacle(world, bx, ys, bz);
               if (small) {
                  rocks.add(new double[]{lateral, along, 1.0, bx, bz});
               } else if (along >= 5.0) {
                  land.add(new double[]{lateral, along, 0.0, bx, bz});
               }
            }
         }
      }

      if (!rocks.isEmpty() && !land.isEmpty()) {
         if (land.size() > 64) {
            land.sort(Comparator.comparingDouble(r -> r[0] * r[0] + r[1] * r[1]));
            land = land.subList(0, 64);
         }

         rocks.addAll(land);
      }

      return rocks;
   }

   private static double bodyReach(double along) {
      if (along < -17.0 || along > 15.0) {
         return 0.0;
      } else if (along < -10.0) {
         return 5.3;
      } else if (along < -1.0) {
         return 4.0;
      } else {
         return along >= 2.0 && along <= 8.5 ? 9.5 : 4.5;
      }
   }

   private static double sweepClearance(double along) {
      return !(along < -17.0) && !(along > 15.0) ? SWEEP_TABLE[(int)Math.round((along - -17.0) / 0.5)] : 0.0;
   }

   private static double laneClearance(double along) {
      if (along < -17.0) {
         return 0.0;
      } else {
         return along > 15.0 ? 9.5 : LANE_TABLE[(int)Math.round((along - -17.0) / 0.5)];
      }
   }

   private float rockSteer(NethermawEntity.Ahead a, float wanted, double radius) {
      int steps = 60;
      double[] sweep = new double[121];
      double[] lane = new double[121];
      double[] far = new double[121];
      double[] keySide = new double[121];
      double[] key = null;
      if (this.haveKeyRock) {
         for (double[] rock : a.rocks) {
            if (rock[2] > 0.0 && (int)rock[3] == this.keyRockX && (int)rock[4] == this.keyRockZ && rock[1] > -2.0) {
               key = rock;
            }
         }

         if (key == null) {
            this.haveKeyRock = false;
         }
      }

      if (key == null) {
         for (double[] rockx : a.rocks) {
            if (rockx[2] > 0.0 && rockx[1] > 5.0 && Math.abs(rockx[0]) < laneClearance(rockx[1]) && (key == null || rockx[1] < key[1])) {
               key = rockx;
            }
         }
      }

      for (int i = -60; i <= 60; i++) {
         double theta = i * 3.0;
         double rad = Math.toRadians(theta);
         double sin = Math.sin(rad);
         double cos = Math.cos(rad);
         double px = -Math.signum(theta) * radius * (1.0 - cos);
         double pz = radius * Math.abs(sin);
         double sw = Double.MAX_VALUE;
         double ln = Double.MAX_VALUE;
         double fr = Double.MAX_VALUE;

         for (double[] rockxx : a.rocks) {
            double sx = rockxx[0] - px;
            double sz = rockxx[1] - pz;
            double signed = sx * cos + sz * sin;
            double lateral = Math.abs(signed);
            double along = -sx * sin + sz * cos;
            if (rockxx == key) {
               keySide[i + 60] = Math.signum(signed);
            }

            double room;
            if (rockxx[2] > 0.0) {
               if (along <= 15.0) {
                  sw = Math.min(sw, lateral - sweepClearance(along));
               }

               room = lateral - laneClearance(along);
            } else {
               if (!(along >= -2.0)) {
                  continue;
               }

               if (along <= 15.0) {
                  sw = Math.min(sw, lateral - 4.5);
               }

               room = lateral - 4.5;
            }

            if (along <= 23.0) {
               ln = Math.min(ln, room);
            } else {
               fr = Math.min(fr, room);
            }
         }

         sweep[i + 60] = sw;
         lane[i + 60] = ln;
         far[i + 60] = fr;
      }

      double[] margins = new double[121];
      double[] costs = new double[121];

      for (int i = -60; i <= 60; i++) {
         double theta = i * 3.0;
         double pathMin = sweep[60];

         for (int k = 1; k <= Math.abs(i); k++) {
            pathMin = Math.min(pathMin, sweep[60 + k * Integer.signum(i)]);
         }

         margins[i + 60] = Math.min(pathMin, lane[i + 60]);
         double cost = Math.abs(theta - wanted);
         if (margins[i + 60] >= 0.0) {
            cost += Math.max(0.0, 3.0 - margins[i + 60]) * 4.0;
         }

         if (far[i + 60] < 0.0) {
            cost += Math.min(30.0, -far[i + 60] * 3.0);
         }

         if (!Float.isNaN(this.lastRockHeading) && Math.abs(Mth.wrapDegrees(this.getYRot() + theta - this.lastRockHeading)) <= 4.5) {
            cost -= 8.0;
         }

         costs[i + 60] = cost;
      }

      if (key != null && !this.haveKeyRock) {
         double leftBest = Double.MAX_VALUE;
         double rightBest = Double.MAX_VALUE;

         for (int i = 0; i < costs.length; i++) {
            if (!(margins[i] < 0.0)) {
               if (keySide[i] > 0.0) {
                  leftBest = Math.min(leftBest, costs[i]);
               } else if (keySide[i] < 0.0) {
                  rightBest = Math.min(rightBest, costs[i]);
               }
            }
         }

         this.haveKeyRock = true;
         this.keyRockX = (int)key[3];
         this.keyRockZ = (int)key[4];
         this.keyRockSide = leftBest < rightBest ? 1 : (rightBest < leftBest ? -1 : (key[0] >= 0.0 ? 1 : -1));
      }

      double best = Double.NaN;
      double bestCost = Double.MAX_VALUE;
      double fallback = 0.0;
      double fallbackScore = -Double.MAX_VALUE;
      double fallbackCost = Double.MAX_VALUE;

      for (int ix = -60; ix <= 60; ix++) {
         double theta = ix * 3.0;
         double costx = costs[ix + 60];
         if (key != null && keySide[ix + 60] != 0.0 && keySide[ix + 60] != this.keyRockSide) {
            costx += 1000.0;
         }

         if (margins[ix + 60] >= 0.0) {
            if (costx < bestCost) {
               bestCost = costx;
               best = theta;
            }
         } else if (margins[ix + 60] > fallbackScore || margins[ix + 60] == fallbackScore && costx < fallbackCost) {
            fallbackScore = margins[ix + 60];
            fallbackCost = costx;
            fallback = theta;
         }
      }

      double chosen = Double.isNaN(best) ? fallback : best;
      if (chosen > wanted) {
         this.rockSide = 1;
      } else if (chosen < wanted) {
         this.rockSide = -1;
      }

      this.lastRockHeading = (float)(this.getYRot() + chosen);
      if (DEBUG_SINK != null && this.tickCount % 10 == 0) {
         StringBuilder sb = new StringBuilder(
            String.format(
               Locale.ROOT,
               "steer age=%d yaw=%.0f wanted=%.1f chosen=%.0f%s side=%d R=%.1f sweep0=%s lane0=%s rocks=",
               this.tickCount,
               this.getYRot(),
               wanted,
               chosen,
               Double.isNaN(best) ? "(fallback)" : "",
               this.rockSide,
               radius,
               sweep[60] == Double.MAX_VALUE ? "open" : String.format(Locale.ROOT, "%.1f", sweep[60]),
               lane[60] == Double.MAX_VALUE ? "open" : String.format(Locale.ROOT, "%.1f", lane[60])
            )
         );
         a.rocks
            .stream()
            .filter(r -> r[2] > 0.0)
            .sorted(Comparator.comparingDouble(r -> r[0] * r[0] + r[1] * r[1]))
            .limit(4L)
            .forEach(r -> sb.append(String.format(Locale.ROOT, "(%.1f,%.0f)", r[0], r[1])));
         long land = a.rocks.stream().filter(r -> r[2] == 0.0).count();
         if (land > 0L) {
            sb.append(" land=").append(land);
         }

         if (key != null) {
            sb.append(String.format(Locale.ROOT, " key=(%.1f,%.0f)%s", key[0], key[1], this.keyRockSide > 0 ? "L" : "R"));
         }

         DEBUG_SINK.accept(sb.toString());
      }

      return (float)chosen;
   }

   private int obstacleBias(NethermawEntity.Ahead a) {
      double left = a.land[0];
      double centre = a.land[1];
      double right = a.land[2];
      if (left == 999.0 && centre == 999.0 && right == 999.0) {
         return 0;
      } else if (left <= 14.0 && centre <= 14.0 && right <= 14.0) {
         return 99;
      } else if (left < right) {
         return 1;
      } else if (right < left) {
         return -1;
      } else {
         return centre != 999.0 ? (this.random.nextBoolean() ? 1 : -1) : 0;
      }
   }

   private void tickWatchdog(ServerLevel world, boolean still) {
      if (still) {
         this.watchPos = this.position();
         this.watchStart = this.tickCount;
      } else if (this.tickCount - this.watchStart >= STUCK_TIMEOUT_TICKS) {
         double moved = this.position().subtract(this.watchPos).horizontalDistance();
         this.watchPos = this.position();
         this.watchStart = this.tickCount;
         if (moved < STUCK_DISTANCE) {
            this.onStuck(world);
         }
      }
   }

   private void onStuck(ServerLevel world) {
      this.stuckEvents++;
      boolean beached = Double.isNaN(this.surfaceY);
      int ys = beached ? Mth.floor(this.getY()) : Mth.floor(this.surfaceY);
      Vec3 open = beached
         ? null
         : LavaNav.findNearestOpen(
            world, this.getX(), ys, this.getZ(), DESTINATION_RADIUS, MIN_LAVA_DEPTH, HEADROOM_BLOCKS, 96.0, this.random
         );
      if (open != null) {
         this.target = new Vec3(open.x, this.surfaceY, open.z);
         this.targetIsDock = false;
         this.recoveryTarget = true;
         this.avoidDir = 0;
         this.progressDist = Double.MAX_VALUE;
         this.progressTicks = 0;
         Nethermaws.LOGGER
            .debug("Nethermaw stuck at {}; heading for open lava at {},{}", new Object[]{this.blockPosition(), (int)open.x, (int)open.z});
      } else {
         if (!this.isPersistenceRequired() && world.getNearestPlayer(this, STUCK_DESPAWN_PLAYER_RADIUS) == null) {
            Nethermaws.LOGGER.info("Nethermaw wedged at {} with no open lava in reach and nobody near: removing it", this.blockPosition());
            this.discard();
         }
      }
   }

   private void tickServerSegments() {
      if (this.segments.size() >= SEGMENTS.length) {
         this.segments.removeIf(sx -> sx == null || sx.isRemoved());
         if (this.segments.size() >= SEGMENTS.length) {
            return;
         }
      }

      if (--this.segmentSearchCooldown <= 0) {
         this.segmentSearchCooldown = 10;
         List<NethermawSegmentEntity> found = this.level()
            .getEntitiesOfClass(NethermawSegmentEntity.class, this.getBoundingBox().inflate(48.0, 24.0, 48.0), sx -> this.getUUID().equals(sx.getParentUuid()));
         NethermawSegmentEntity[] byIndex = new NethermawSegmentEntity[SEGMENTS.length];

         for (NethermawSegmentEntity s : found) {
            int i = s.getIndex();
            if (i >= 0 && i < byIndex.length && byIndex[i] == null) {
               byIndex[i] = s;
            } else {
               s.discard();
            }
         }

         for (NethermawSegmentEntity sx : this.segments) {
            int i = sx.getIndex();
            if (i >= 0 && i < byIndex.length && byIndex[i] == null) {
               byIndex[i] = sx;
            }
         }

         this.segments.clear();

         for (int i = 0; i < byIndex.length; i++) {
            NethermawSegmentEntity sxx = byIndex[i];
            if (sxx == null) {
               sxx = new NethermawSegmentEntity(Nethermaws.NETHERMAW_SEGMENT, this.level());
               sxx.attach(this, i);
               Vec3 p = this.segmentPos(i);
               sxx.setPos(p.x, p.y, p.z);
               this.level().addFreshEntity(sxx);
            } else {
               sxx.attach(this, i);
            }

            this.segments.add(sxx);
         }
      }
   }

   void registerSegment(NethermawSegmentEntity s) {
      int i = s.getIndex();
      if (i >= 0 && i < SEGMENTS.length) {
         while (this.segments.size() < SEGMENTS.length) {
            this.segments.add(null);
         }

         NethermawSegmentEntity old = this.segments.get(i);
         if (old != null && old != s && !old.isRemoved() && !this.level().isClientSide()) {
            s.discard();
         } else {
            this.segments.set(i, s);
         }
      }
   }

   private Vec3 segmentPos(int i) {
      double[] seg = SEGMENTS[i];
      double drop = seg[5] * (seg[1] - 8.125) * Math.sin(DOCK_PITCH) * this.dockAmount;
      return this.localToWorld(seg[0], seg[3] - drop, seg[1]);
   }

   private void updateSegments() {
      for (NethermawSegmentEntity s : this.segments) {
         if (s != null && !s.isRemoved()) {
            int i = s.getIndex();
            if (i >= 0 && i < SEGMENTS.length) {
               Vec3 p = this.segmentPos(i);
               s.setPos(p.x, p.y, p.z);
               s.setYRot(this.getYRot());
            }
         }
      }
   }

   public void remove(RemovalReason reason) {
      super.remove(reason);
      if (!this.level().isClientSide()) {
         BossIntros.unhold(this);
         for (NethermawSegmentEntity s : this.segments) {
            if (s != null && !s.isRemoved()) {
               s.discard();
            }
         }
      }
   }

   private List<Entity> pieces() {
      List<Entity> list = new ArrayList<>(this.segments.size());
      boolean under = this.getBehaviorState() == 5;

      for (NethermawSegmentEntity s : this.segments) {
         if (s != null && !s.isRemoved() && (!under || !showsWhenSubmerged(s.getIndex()))) {
            list.add(s);
         }
      }

      return list;
   }

   static boolean showsWhenSubmerged(int index) {
      return index >= 0 && index < SEGMENTS.length ? SEGMENTS[index][3] + SEGMENTS[index][4] > 11.4 : false;
   }

   private static boolean standsOn(Entity rider, AABB piece, double slack) {
      AABB b = rider.getBoundingBox();
      double below = rider.isInLava() ? 1.3 : 0.2;
      return !(b.minY < piece.maxY - below) && !(b.minY > piece.maxY + 2.6)
         ? b.maxX > piece.minX - slack
            && b.minX < piece.maxX + slack
            && b.maxZ > piece.minZ - slack
            && b.minZ < piece.maxZ + slack
         : false;
   }

   public boolean isRider(Entity e) {
      for (Entity piece : this.pieces()) {
         if (standsOn(e, piece.getBoundingBox(), 0.3)) {
            return true;
         }
      }

      return false;
   }

   public boolean hasRiders() {
      AABB area = this.riderSearchBox();

      for (Player p : this.level().players()) {
         if (p.getBoundingBox().intersects(area) && this.isRider(p)) {
            return true;
         }
      }

      return false;
   }

   private AABB riderSearchBox() {
      return this.getBoundingBox().inflate(18.599999999999998, 10.0, 18.599999999999998);
   }

   private void carryRiders(Vec3 oldCenter, Vec3 delta, float dYawDeg) {
      if (!this.segments.isEmpty()) {
         boolean client = this.level().isClientSide();
         boolean moved = delta.lengthSqr() > 1.0E-8 || Math.abs(dYawDeg) > 1.0E-4;
         List<Entity> pieces = this.pieces();
         if (!pieces.isEmpty()) {
            double slack = 0.35 + delta.horizontalDistance();
            List<Entity> around = this.level().getEntities(this, this.riderSearchBox(), ex -> {
               if (ex instanceof NethermawSegmentEntity || ex instanceof NethermawEntity) {
                  return false;
               } else if (ex.isPassenger() || ex.isSpectator()) {
                  return false;
               } else if (ex instanceof Projectile) {
                  return false;
               } else if (!client) {
                  if (ex instanceof Player) {
                  }

                  return true;
               } else {
                  return ex instanceof Player px && px.isLocalPlayer();
               }
            });
            double dyaw = Math.toRadians(dYawDeg);
            double sin = Math.sin(dyaw);
            double cos = Math.cos(dyaw);
            this.localDeckSupported = false;

            for (Entity e : around) {
               boolean on = false;

               for (Entity piece : pieces) {
                  if (standsOn(e, piece.getBoundingBox(), slack)) {
                     on = true;
                     break;
                  }
               }

               if (!on && e instanceof Player && this.overDeck(e, 1.15, 2.6)) {
                  on = true;
               }

               if (client && DEBUG_SINK != null && e instanceof Player) {
                  StringBuilder sb = new StringBuilder();
                  sb.append(
                     String.format(
                        "carry age=%d on=%s moved=%s delta=%.3f,%.3f,%.3f dyaw=%.2f pieces=%d playerY=%.3f pos=%.3f,%.3f",
                        this.tickCount,
                        on,
                        moved,
                        delta.x,
                        delta.y,
                        delta.z,
                        dYawDeg,
                        pieces.size(),
                        e.getY(),
                        e.getX(),
                        e.getZ()
                     )
                  );

                  for (Entity piecex : pieces) {
                     AABB b = piecex.getBoundingBox();
                     if (e.getBoundingBox().maxX > b.minX - 1.0
                        && e.getBoundingBox().minX < b.maxX + 1.0
                        && e.getBoundingBox().maxZ > b.minZ - 1.0
                        && e.getBoundingBox().minZ < b.maxZ + 1.0) {
                        sb.append(
                           String.format(
                              " [%d top=%.2f x=%.1f..%.1f z=%.1f..%.1f]",
                              ((NethermawSegmentEntity)piecex).getIndex(),
                              b.maxY,
                              b.minX,
                              b.maxX,
                              b.minZ,
                              b.maxZ
                           )
                        );
                     }
                  }

                  DEBUG_SINK.accept(sb.toString());
               }

               if (on) {
                  if (e instanceof Player p) {
                     if (client) {
                        this.stepAssist(p, pieces);
                     }

                     if (!client) {
                        long now = this.level().getGameTime();
                        Long prev = RIDER_TICKS.get(p.getUUID());
                        if (prev == null || now - prev > 40L) {
                           this.onMounted(now);
                        }

                        RIDER_TICKS.put(p.getUUID(), now);
                        this.lastRiderTime = now;
                        if (now % 200L == 0L) {
                           RIDER_TICKS.values().removeIf(t -> now - t > 100L);
                        }
                        continue;
                     }
                  }

                  if (moved) {
                     double rx = e.getX() - oldCenter.x;
                     double rz = e.getZ() - oldCenter.z;
                     double nx = rx * cos - rz * sin;
                     double nz = rx * sin + rz * cos;
                     double mx = oldCenter.x + delta.x + nx - e.getX();
                     double mz = oldCenter.z + delta.z + nz - e.getZ();
                     double my = delta.y > 0.0 ? delta.y : -0.02;
                     Vec3 before = e.position();
                     e.move(MoverType.SELF, new Vec3(mx, my, mz));
                     if (client && DEBUG_SINK != null && e instanceof Player) {
                        Vec3 after = e.position();
                        DEBUG_SINK.accept(
                           String.format(
                              "  applied mv=%.3f,%.3f,%.3f actual=%.3f,%.3f,%.3f ground=%s",
                              mx,
                              my,
                              mz,
                              after.x - before.x,
                              after.y - before.y,
                              after.z - before.z,
                              e.onGround()
                           )
                        );
                     }
                  }
               }
            }

            if (client) {
               for (Entity e : around) {
                  if (e instanceof Player p && this.deckSupport(p, pieces)) {
                     this.localDeckSupported = true;
                  }
               }
            }

            this.resolveOverlaps(pieces, around, client);
         }
      }
   }

   private void stepAssist(Player p, List<Entity> pieces) {
      double fwd = p.zza;
      double side = p.xxa;
      if (!(fwd * fwd + side * side < 1.0E-4)) {
         double yaw = Math.toRadians(p.getYRot());
         double fx = -Math.sin(yaw);
         double fz = Math.cos(yaw);
         double lx = Math.cos(yaw);
         double lz = Math.sin(yaw);
         double dx = fx * fwd + lx * side;
         double dz = fz * fwd + lz * side;
         double len = Math.sqrt(dx * dx + dz * dz);
         dx /= len;
         dz /= len;
         AABB b = p.getBoundingBox();
         AABB probe = new AABB(
            b.minX + dx * 0.35, b.minY + 0.05, b.minZ + dz * 0.35, b.maxX + dx * 0.35, b.minY + 1.15, b.maxZ + dz * 0.35
         );
         double top = Double.NaN;

         for (Entity piece : pieces) {
            AABB q = piece.getBoundingBox();
            if (q.intersects(probe)) {
               double rise = q.maxY - b.minY;
               if (!(rise <= 0.05) && !(rise > 1.15) && (Double.isNaN(top) || q.maxY > top)) {
                  top = q.maxY;
               }
            }
         }

         if (!Double.isNaN(top)) {
            AABB up = b.move(0.0, top + 0.001 - b.minY, 0.0);

            for (Entity piecex : pieces) {
               if (piecex.getBoundingBox().intersects(up)) {
                  return;
               }
            }

            p.setPos(p.getX() + dx * 0.4, top + 0.001, p.getZ() + dz * 0.4);
            Vec3 v = p.getDeltaMovement();
            if (v.y < 0.0) {
               p.setDeltaMovement(v.x, 0.0, v.z);
            }

            p.setOnGround(true);
            p.fallDistance = 0.0F;
         }
      }
   }

   private void resolveOverlaps(List<Entity> pieces, List<Entity> around, boolean client) {
      for (Entity e : around) {
         if ((!(e instanceof Player) || client) && (!(e instanceof Player) || !this.localDeckSupported)) {
            AABB b = e.getBoundingBox();

            for (Entity piece : pieces) {
               AABB p = piece.getBoundingBox();
               if (b.intersects(p)) {
                  double rise = p.maxY - b.minY;
                  if (rise <= 1.15) {
                     e.setPos(e.getX(), p.maxY + 0.001, e.getZ());
                     Vec3 v = e.getDeltaMovement();
                     if (v.y < 0.0) {
                        e.setDeltaMovement(v.x, 0.0, v.z);
                     }

                     e.setOnGround(true);
                     e.fallDistance = 0.0F;
                  } else {
                     double west = b.maxX - p.minX;
                     double east = p.maxX - b.minX;
                     double north = b.maxZ - p.minZ;
                     double south = p.maxZ - b.minZ;
                     double min = Math.min(Math.min(west, east), Math.min(north, south));
                     if (min > 0.0 && min < 1.5) {
                        if (min == west) {
                           e.setPos(e.getX() - min - 0.001, e.getY(), e.getZ());
                        } else if (min == east) {
                           e.setPos(e.getX() + min + 0.001, e.getY(), e.getZ());
                        } else if (min == north) {
                           e.setPos(e.getX(), e.getY(), e.getZ() - min - 0.001);
                        } else {
                           e.setPos(e.getX(), e.getY(), e.getZ() + min + 0.001);
                        }
                     }
                  }
                  break;
               }
            }
         }
      }
   }

   void deflectProjectile(Projectile p) {
      if (!this.level().isClientSide()) {
         double yaw = Math.toRadians(this.getYRot());
         double lx = Math.cos(yaw);
         double lz = Math.sin(yaw);
         double side = (p.getX() - this.getX()) * lx + (p.getZ() - this.getZ()) * lz;
         double s = side >= 0.0 ? 1.0 : -1.0;
         p.setPos(p.getX() + s * lx * 0.45, p.getY() + 0.05, p.getZ() + s * lz * 0.45);
         p.setDeltaMovement(s * lx * 0.3, 0.1, s * lz * 0.3);
         p.needsSync = true;
      }
   }

   public static boolean wasRidingRecently(Entity entity) {
      Long t = RIDER_TICKS.get(entity.getUUID());
      return t != null && entity.level().getGameTime() - t < 40L;
   }

   private void tickClientAnimation() {
      byte state = this.getBehaviorState();
      boolean resynced = this.tickCount != this.lastClientAnimationAge + 1;
      this.lastClientAnimationAge = this.tickCount;
      if (resynced) {
         this.resyncClientAnimation(state);
      }

      if (state != this.lastClientState) {
         this.lastClientState = state;
         this.clientStateTicks = 0;
      } else {
         this.clientStateTicks++;
      }

      this.prevMouthOpen = this.mouthOpen;
      this.prevVisualPitch = this.visualPitch;
      this.prevVisualRoll = this.visualRoll;
      this.prevGlowPulse = this.glowPulse;
      this.prevSwimPhase = this.swimPhase;
      this.prevBob = this.bob;
      this.prevSwimIntensity = this.swimIntensity;
      this.prevBlink = this.blink;
      this.prevYawn = this.yawn;
      this.prevFlare = this.flare;
      System.arraycopy(this.pupilX, 0, this.prevPupilX, 0, 2);
      System.arraycopy(this.pupilY, 0, this.prevPupilY, 0, 2);
      this.yawHistory[Math.floorMod(this.tickCount, 32)] = this.getYRot();
      if (this.yawHistoryFilled < 32) {
         this.yawHistoryFilled++;
      }

      if (Double.isNaN(this.clientSurfaceY) || this.tickCount % 5 == 0) {
         this.clientSurfaceY = this.lookupClientSurface();
      }
      float mouthTarget = switch (state) {
         case 1 -> 0.12F + 0.08F * Mth.sin(this.tickCount * 0.03F);
         default -> 0.06F + 0.05F * Mth.sin(this.tickCount * 0.05F);
         case 3 -> 1.0F;
         case 4 -> 0.85F;
         case 6 -> 0.9F;
      };
      this.mouthOpen = this.mouthOpen + Mth.clamp(mouthTarget - this.mouthOpen, -0.05F, 0.04F);
      float[] pose = DEV_POSE;
      if (pose != null) {
         this.mouthOpen = this.prevMouthOpen = pose[0];
      }
      float pitchTarget = switch (state) {
         case 3 -> 3.0F;
         case 4 -> -22.0F;
         default -> 0.0F;
         case 6 -> 24.0F;
      };
      this.pitchVel = this.pitchVel + ((pitchTarget - this.visualPitch) * 0.06F - this.pitchVel * 0.3F);
      this.visualPitch = this.visualPitch + this.pitchVel;
      if (pose != null) {
         this.visualPitch = this.prevVisualPitch = pose[1];
         this.pitchVel = 0.0F;
      }

      float yawRate = Mth.clamp(0.5F * Mth.wrapDegrees(this.yawAgo(0) - this.yawAgo(2)), -3.5F, 3.5F);
      float rollTarget = -4.5F * yawRate;
      this.rollVel = this.rollVel + ((rollTarget - this.visualRoll) * 0.05F - this.rollVel * 0.28F);
      this.visualRoll = this.visualRoll + this.rollVel;

      float glowTarget = switch (state) {
         case 3 -> 0.75F + 0.55F * Mth.sin(this.tickCount * 0.55F);
         case 4, 5 -> 0.4F;
         default -> 0.92F + 0.08F * Mth.sin(this.tickCount * 0.11F);
      };
      this.glowPulse = this.glowPulse + Mth.clamp(glowTarget - this.glowPulse, -0.12F, 0.12F);
      if (pose != null) {
         this.glowPulse = this.prevGlowPulse = pose[2];
      }

      double moved = this.lastPosSet ? this.position().subtract(this.lastPos).horizontalDistance() : 0.0;
      this.lastPos = this.position();
      this.lastPosSet = true;
      this.swimPhase += 0.045F + (float)moved * 0.75F;
      float intensityTarget = (float)Mth.clamp(moved / 0.22, 0.0, 1.4);
      this.swimIntensity = this.swimIntensity + (intensityTarget - this.swimIntensity) * 0.08F;
      this.bob = 0.06F * Mth.sin(this.tickCount * 0.055F) + 0.02F * Mth.sin(this.tickCount * 0.13F);
      this.tickEyes(state);
      this.tickYawn(state);
      float flareTarget = state == 3 ? 1.0F : 0.0F;
      this.flare = this.flare + (flareTarget - this.flare) * (flareTarget > this.flare ? 0.035F : 0.12F);
      this.tickKeyframes(state, resynced);
      // low-end mode: a third of the smoke, embers and splashes
      if (!lowEnd || this.tickCount % 3 == 0) {
         this.spawnClientParticles(state);
      }
   }

   private void resyncClientAnimation(byte state) {
      Arrays.fill(this.yawHistory, this.getYRot());
      this.yawHistoryFilled = 32;
      this.rollVel = 0.0F;
      this.visualRoll = this.prevVisualRoll = 0.0F;
      this.pitchVel = 0.0F;

      this.visualPitch = this.prevVisualPitch = switch (state) {
         case 3 -> 3.0F;
         case 4 -> -22.0F;
         default -> 0.0F;
         case 6 -> 24.0F;
      };
      this.lastPosSet = false;
      this.clientSurfaceY = Double.NaN;
      this.diveAnimation.stop();
      this.breachAnimation.stop();
      this.shakeAnimation.stop();
      this.breachAnimationStarted = state == 6 && this.getY() >= this.lookupClientSurface() - 2.0 - 5.5 + 1.0;
   }

   private void ember(Level world, double x, double y, double z, double vx, double vy, double vz) {
      if (DEV_CINE) {
         world.addParticle(this.random.nextInt(3) == 0 ? ParticleTypes.FLAME : ParticleTypes.SMALL_FLAME, true, false, x, y, z, vx, vy * 0.6, vz);
      } else {
         world.addParticle(ParticleTypes.LAVA, x, y, z, vx, vy, vz);
      }
   }

   private void tickYawn(byte state) {
      if (DEV_YAWN) {
         DEV_YAWN = false;
         if (this.yawnTicks < 0) {
            this.yawnTicks = 0;
         }
      }

      if (this.yawnTicks >= 0) {
         this.yawnTicks++;
         float target;
         if (this.yawnTicks < 25) {
            target = smooth(this.yawnTicks / 25.0F);
         } else if (this.yawnTicks < 40) {
            target = 1.0F;
         } else if (this.yawnTicks < 64) {
            target = smooth(1.0F - (this.yawnTicks - 40) / 24.0F);
         } else {
            target = 0.0F;
         }

         this.yawn = 0.75F * target;
         if (this.yawnTicks >= 64) {
            this.yawnTicks = -1;
            this.yawnTimer = 700 + this.random.nextInt(1100);
         }
      } else {
         this.yawn = 0.0F;
         boolean calm = (state == 0 || state == 1 || state == 2) && this.mouthOpen < 0.2F;
         if (calm && --this.yawnTimer <= 0) {
            this.yawnTicks = 0;
         }
      }
   }

   private static float smooth(float x) {
      x = Mth.clamp(x, 0.0F, 1.0F);
      return x * x * (3.0F - 2.0F * x);
   }

   private void tickEyes(byte state) {
      Player watched = this.level().getNearestPlayer(this, 28.0);
      if (watched != null && watched.isSpectator()) {
         watched = null;
      }

      if (--this.glanceTimer <= 0) {
         this.glanceTimer = 40 + this.random.nextInt(120);
         this.glanceX = (this.random.nextFloat() * 2.0F - 1.0F) * 0.7F;
         this.glanceY = (this.random.nextFloat() * 2.0F - 1.0F) * 0.4F;
      }

      Vec3 player = watched == null
         ? null
         : this.worldToLocal(watched.getEyePosition().x, watched.getEyePosition().y, watched.getEyePosition().z);

      for (int i = 0; i < 2; i++) {
         int side = i == 0 ? 1 : -1;
         float tx = this.glanceX;
         float ty = this.glanceY;
         if (player != null) {
            double lx = player.x - side * 2.7;
            double ly = player.y - 3.06;
            double lz = player.z - 9.375;
            double across = Math.atan2(lz, side * lx);
            double up = Math.atan2(ly, Math.hypot(lx, lz));
            tx = (float)Mth.clamp(across / Math.toRadians(75.0), -1.0, 1.0);
            ty = (float)Mth.clamp(up / Math.toRadians(55.0), -1.0, 1.0);
         }

         this.pupilVX[i] = this.pupilVX[i] * 0.55F + (tx - this.pupilX[i]) * 0.16F;
         this.pupilVY[i] = this.pupilVY[i] * 0.55F + (ty - this.pupilY[i]) * 0.16F;
         this.pupilX[i] = this.pupilX[i] + this.pupilVX[i];
         this.pupilY[i] = this.pupilY[i] + this.pupilVY[i];
      }

      if (DEV_BLINK) {
         DEV_BLINK = false;
         if (this.blinkTicks < 0) {
            this.blinkTicks = 0;
         }
      }

      float blinkTarget;
      if (this.isSubmergedState()) {
         blinkTarget = 1.0F;
         this.blinkTicks = -1;
      } else {
         if (this.blinkTicks >= 0) {
            if (++this.blinkTicks > 6) {
               this.blinkTicks = -1;
               this.blinkTimer = (state == 3 ? 25 : 50) + this.random.nextInt(140);
            }
         } else if (--this.blinkTimer <= 0) {
            this.blinkTicks = 0;
         }

         if (this.blinkTicks < 0) {
            blinkTarget = 0.0F;
         } else if (this.blinkTicks <= 2) {
            blinkTarget = 1.0F;
         } else {
            blinkTarget = smooth((6 - this.blinkTicks) / 4.0F);
         }
      }

      this.blink = this.blink + (blinkTarget - this.blink) * (blinkTarget > this.blink ? 0.5F : 0.35F);
   }

   private void tickKeyframes(byte state, boolean resynced) {
      if (state == 4 && this.clientStateTicks == 0 && !resynced) {
         this.diveAnimation.start(this.tickCount);
         this.diveAnimationAge = this.tickCount;
      }

      if (this.diveAnimation.isStarted() && (this.tickCount - this.diveAnimationAge > 80 || state != 4 && state != 5)) {
         this.diveAnimation.stop();
      }

      if (state == 6) {
         if (!this.breachAnimationStarted && this.getY() >= this.clientSurface() - 2.0 - 5.5) {
            this.breachAnimationStarted = true;
            this.breachAnimation.start(this.tickCount);
            this.breachAnimationAge = this.tickCount;
         }
      } else {
         this.breachAnimationStarted = false;
      }

      if (this.breachAnimation.isStarted() && (this.tickCount - this.breachAnimationAge > 70 || state != 6 && state != 0)) {
         this.breachAnimation.stop();
      }

      if (this.breachAnimation.isStarted() && this.tickCount - this.breachAnimationAge == 58 && !this.shakeAnimation.isStarted()) {
         this.shakeAnimation.start(this.tickCount);
         this.shakeAnimationAge = this.tickCount;
      }

      if (this.shakeAnimation.isStarted() && (this.tickCount - this.shakeAnimationAge > 34 || this.isSubmergedState())) {
         this.shakeAnimation.stop();
      }
   }

   private float yawAgo(int ticks) {
      if (this.yawHistoryFilled == 0) {
         return this.getYRot();
      } else {
         int back = Math.min(ticks, this.yawHistoryFilled - 1);
         return this.yawHistory[Math.floorMod(this.tickCount - back, 32)];
      }
   }

   private float lagYaw(int lag, float tickDelta) {
      return Mth.rotLerp(tickDelta, this.yawAgo(lag + 1), this.yawAgo(lag));
   }

   public float lagYawDelta(int lagOwn, int lagParent, float tickDelta) {
      return (float)Math.toRadians(Mth.clamp(Mth.wrapDegrees(this.lagYaw(lagOwn, tickDelta) - this.lagYaw(lagParent, tickDelta)), -20.0F, 20.0F));
   }

   private double lookupClientSurface() {
      Level world = this.level();
      int from = Mth.floor(this.getY()) + 10;
      MutableBlockPos m = new MutableBlockPos(Mth.floor(this.getX()), from, Mth.floor(this.getZ()));
      if (isLava(world, m)) {
         for (int i = 0; i < 6; i++) {
            m.move(0, 1, 0);
            if (!isLava(world, m)) {
               return m.getY() - 1 + 0.8888888888888888;
            }
         }

         return this.getY() + 2.0;
      } else {
         double s = findLavaSurface(world, this.getX(), this.getZ(), from, 18);
         return Double.isNaN(s) ? this.getY() + 2.0 : s;
      }
   }

   private double clientSurface() {
      if (Double.isNaN(this.clientSurfaceY)) {
         this.clientSurfaceY = this.lookupClientSurface();
      }

      return this.clientSurfaceY;
   }

   private void warningPuff(Level world, float[] tip, double scatter, boolean posed) {
      if (DEV_SMOKE) {
         double x = tip[0];
         double y = tip[1];
         double z = tip[2];
         if (posed) {
            double roll = Math.toRadians(this.visualRoll + 1.2 * Math.sin(this.tickCount * 0.045));
            double pitch = Math.toRadians(this.visualPitch);
            double up = y * Math.cos(roll) - x * Math.sin(roll);
            x = x * Math.cos(roll) + y * Math.sin(roll);
            y = up * Math.cos(pitch) + z * Math.sin(pitch) + this.bob;
            z = z * Math.cos(pitch) - up * Math.sin(pitch);
         }

         Vec3 p = this.localToWorld(x, y, z);
         world.addParticle(
            this.random.nextBoolean() ? ParticleTypes.CAMPFIRE_SIGNAL_SMOKE : ParticleTypes.CAMPFIRE_COSY_SMOKE,
            true, false,
            p.x + this.random.nextGaussian() * scatter,
            p.y,
            p.z + this.random.nextGaussian() * scatter,
            this.random.nextGaussian() * 0.012,
            0.07 + this.random.nextDouble() * 0.06,
            this.random.nextGaussian() * 0.012
         );
      }
   }

   private void spawnClientParticles(byte state) {
      Level world = this.level();
      if (state == 3 || state == 4 && this.clientStateTicks < 25) {
         float[][] tips = NethermawGeometry.SPINE_TIPS;
         int vents = Math.min(2, tips.length);
         int puffs = state == 3 ? 6 + Math.min(this.clientStateTicks, WARNING_TICKS) * 9 / WARNING_TICKS : 15;

         for (int n = 0; n < puffs; n++) {
            this.warningPuff(world, tips[this.random.nextInt(vents)], 0.15, false);
         }

         int pipes = (tips.length - vents) / 2;
         float spread = this.getFlare(1.0F);

         for (int n = 0; n < puffs && pipes > 0; n++) {
            int k = this.random.nextInt(pipes);
            float[] open = tips[vents + k];
            float[] rest = tips[vents + pipes + k];
            this.warningPuff(
               world,
               new float[]{rest[0] + (open[0] - rest[0]) * spread, rest[1] + (open[1] - rest[1]) * spread, rest[2] + (open[2] - rest[2]) * spread},
               0.2,
               true
            );
         }

         if (this.random.nextInt(2) == 0) {
            Vec3 m = this.localToWorld(this.random.nextGaussian() * 1.3, 2.25, 8.5 + this.random.nextDouble() * 6.0);
            world.addParticle(
               ParticleTypes.FLAME,
               DEV_CINE, false,
               m.x,
               m.y,
               m.z,
               this.random.nextGaussian() * 0.02,
               0.05,
               this.random.nextGaussian() * 0.02
            );
            if (DEV_SMOKE) {
               world.addParticle(ParticleTypes.LARGE_SMOKE, DEV_CINE, false, m.x, m.y + 0.5, m.z, 0.0, 0.08, 0.0);
            }
         }
      }

      if (state == 4 || state == 6) {
         double surface = this.clientSurface();

         for (int n = 0; n < 6; n++) {
            Vec3 p = this.localToWorld(this.random.nextGaussian() * 2.6, 2.1, -14.0 + this.random.nextDouble() * 27.0);
            this.ember(world, p.x, Math.max(p.y, surface + 0.2), p.z, 0.0, 0.0, 0.0);
            if (DEV_SMOKE) {
               world.addParticle(
                  ParticleTypes.LARGE_SMOKE,
                  DEV_CINE, false,
                  p.x,
                  p.y + 0.3,
                  p.z,
                  this.random.nextGaussian() * 0.03,
                  0.1,
                  this.random.nextGaussian() * 0.03
               );
            }
         }
      }

      if (DEV_WAKE > 0) {
         double surface = this.clientSurface();

         for (int nx = 0; nx < DEV_WAKE; nx++) {
            Vec3 p = this.localToWorld(this.random.nextGaussian() * 2.4, 0.0, -16.0 + this.random.nextDouble() * 32.0);
            this.ember(
               world,
               p.x,
               surface + 0.1,
               p.z,
               this.random.nextGaussian() * 0.05,
               0.18 + this.random.nextDouble() * 0.25,
               this.random.nextGaussian() * 0.05
            );
            if (nx % 2 == 0) {
               world.addParticle(
                  ParticleTypes.FLAME,
                  DEV_CINE, false,
                  p.x,
                  surface + 0.15,
                  p.z,
                  this.random.nextGaussian() * 0.03,
                  0.06 + this.random.nextDouble() * 0.05,
                  this.random.nextGaussian() * 0.03
               );
            }

            if (nx % 5 == 0) {
               Vec3 q = this.localToWorld(this.random.nextGaussian() * 2.0, 0.0, -18.0 + this.random.nextDouble() * 22.0);
               world.addParticle(
                  ParticleTypes.LARGE_SMOKE,
                  DEV_CINE, false,
                  q.x,
                  surface + 0.25,
                  q.z,
                  this.random.nextGaussian() * 0.01,
                  0.03 + this.random.nextDouble() * 0.03,
                  this.random.nextGaussian() * 0.01
               );
            }
         }
      }

      if (!this.isSubmergedState() && this.random.nextInt(4) == 0) {
         Vec3 px = this.localToWorld(
            (this.random.nextBoolean() ? 1 : -1) * (3.05 + this.random.nextDouble() * 0.6), 2.05, -1.0 + this.random.nextDouble() * 15.0
         );
         this.ember(world, px.x, px.y, px.z, 0.0, 0.0, 0.0);
      }

      if (!this.isSubmergedState() && this.random.nextInt(3) == 0) {
         Vec3 px = this.localToWorld(this.random.nextGaussian() * 1.3, 2.15, 8.5 + this.random.nextDouble() * 6.0);
         world.addParticle(
            ParticleTypes.SMALL_FLAME,
            DEV_CINE, false,
            px.x,
            px.y,
            px.z,
            this.random.nextGaussian() * 0.01,
            0.03 + this.mouthOpen * 0.04,
            this.random.nextGaussian() * 0.01
         );
      }

      if (this.shakeAnimation.isStarted() && this.tickCount - this.shakeAnimationAge < 24) {
         double surface = this.clientSurface();
         int nx = 10 - (this.tickCount - this.shakeAnimationAge) / 3;

         for (int i = 0; i < nx; i++) {
            boolean flank = this.random.nextInt(3) != 0;
            double side = this.random.nextBoolean() ? 1.0 : -1.0;
            double lz = -1.0 + this.random.nextDouble() * 15.0;
            Vec3 px = flank
               ? this.localToWorld(side * (3.05 + this.random.nextDouble() * 0.4), 2.3 + this.random.nextDouble() * 2.6, lz)
               : this.localToWorld(this.random.nextGaussian() * 1.8, 5.1, lz);
            Vec3 out = this.localToWorld(side * 8.0, 1.0, lz).subtract(this.localToWorld(0.0, 1.0, lz)).normalize();
            this.ember(
               world,
               px.x,
               Math.max(px.y, surface + 0.2),
               px.z,
               out.x * 0.22 + this.random.nextGaussian() * 0.08,
               0.12 + this.random.nextDouble() * 0.2,
               out.z * 0.22 + this.random.nextGaussian() * 0.08
            );
         }
      }
   }

   public void handleEntityEvent(byte status) {
      if (status != 60 && status != 61) {
         super.handleEntityEvent(status);
      } else {
         Level world = this.level();
         int count = status == 61 ? 160 : 110;
         double surface = this.clientSurface();

         for (int n = 0; n < count; n++) {
            Vec3 p = this.localToWorld(this.random.nextGaussian() * 3.0, 0.1, -13.0 + this.random.nextDouble() * 26.0);
            double vy = 0.25 + this.random.nextDouble() * 0.45;
            this.ember(world, p.x, surface + 0.2, p.z, this.random.nextGaussian() * 0.12, vy, this.random.nextGaussian() * 0.12);
            if (DEV_PUFFS && n % 3 == 0) {
               world.addParticle(ParticleTypes.EXPLOSION, p.x, surface + 0.5, p.z, 0.0, 0.0, 0.0);
            }

            if (DEV_SMOKE && n % 2 == 0) {
               world.addParticle(
                  ParticleTypes.LARGE_SMOKE,
                  DEV_CINE, false,
                  p.x,
                  surface + 0.5,
                  p.z,
                  this.random.nextGaussian() * 0.05,
                  0.15,
                  this.random.nextGaussian() * 0.05
               );
            }
         }
      }
   }

   public float getDockAmount(float tickDelta) {
      return Mth.lerp(tickDelta, this.prevDockAmount, this.dockAmount);
   }

   public float getMouthOpen(float tickDelta) {
      return Mth.lerp(tickDelta, this.prevMouthOpen, this.mouthOpen);
   }

   public float getVisualPitch(float tickDelta) {
      return Mth.lerp(tickDelta, this.prevVisualPitch, this.visualPitch);
   }

   public float getGlowPulse(float tickDelta) {
      return Mth.lerp(tickDelta, this.prevGlowPulse, this.glowPulse);
   }

   public float getSwimPhase(float tickDelta) {
      return Mth.lerp(tickDelta, this.prevSwimPhase, this.swimPhase);
   }

   public float getBob(float tickDelta) {
      return Mth.lerp(tickDelta, this.prevBob, this.bob);
   }

   public float getVisualRoll(float tickDelta) {
      return Mth.lerp(tickDelta, this.prevVisualRoll, this.visualRoll);
   }

   public float getSwimIntensity(float tickDelta) {
      return Mth.lerp(tickDelta, this.prevSwimIntensity, this.swimIntensity);
   }

   public float getPupilX(int eye, float tickDelta) {
      return Mth.lerp(tickDelta, this.prevPupilX[eye], this.pupilX[eye]);
   }

   public float getPupilY(int eye, float tickDelta) {
      return Mth.lerp(tickDelta, this.prevPupilY[eye], this.pupilY[eye]);
   }

   public float getBlink(float tickDelta) {
      return Mth.lerp(tickDelta, this.prevBlink, this.blink);
   }

   public float getYawn(float tickDelta) {
      return Mth.lerp(tickDelta, this.prevYawn, this.yawn);
   }

   public float getFlare(float tickDelta) {
      return Mth.lerp(tickDelta, this.prevFlare, this.flare);
   }

   public boolean isWarning() {
      return this.getBehaviorState() == 3;
   }

   protected void registerGoals() {
   }

   public void playSound(SoundEvent sound, float volume, float pitch) {
      if (!this.isSilent()) {
         this.level().playSound(null, this.getX(), this.getY(), this.getZ(), sound, SoundSource.HOSTILE, volume, pitch);
      }
   }

   static {
      double widest = 0.0;

      for (int i = 0; i < OUTLINE_N; i++) {
         double along = -17.0 + i * 0.5;
         SWEEP_TABLE[i] = Math.max(bodyReach(along - 0.5), Math.max(bodyReach(along), bodyReach(along + 0.5)));
         widest = Math.max(widest, SWEEP_TABLE[i]);
         LANE_TABLE[i] = widest;
      }

      DEV_CINE = false;
      DEV_YAWN = false;
      DEV_BLINK = false;
   }

   private static final class Ahead {
      final double[] land = new double[]{999.0, 999.0, 999.0};
      List<double[]> rocks = List.of();
      int strays;
   }
}
