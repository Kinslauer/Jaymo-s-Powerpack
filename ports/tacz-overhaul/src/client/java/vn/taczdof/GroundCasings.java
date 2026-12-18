package vn.taczdof;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ReloadState;
import com.tacz.guns.api.event.common.GunFireEvent;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.client.gameplay.LocalPlayerDataHolder;
import com.tacz.guns.client.model.BedrockAmmoModel;
import com.tacz.guns.client.model.bedrock.BedrockPart;
import com.tacz.guns.client.resource.GunDisplayInstance;
import com.tacz.guns.client.resource.index.ClientAmmoIndex;
import com.tacz.guns.client.resource.index.ClientGunIndex;
import com.tacz.guns.client.compat.MultiBufferSource;
import com.tacz.guns.resource.pojo.data.gun.Bolt;
import java.lang.reflect.Proxy;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.core.Direction.Axis;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import org.joml.Quaternionf;
import vn.taczdof.mag.FeedProfiles;
import vn.taczdof.port.GunFired;

/**
 * Spent casings that fly out of the gun, bounce and lie on the ground for a while (client-only, up to 96 at a time,
 * drawn with the ammo's own shell model). Bolt and lever guns drop theirs when worked, revolvers when reloaded.
 */
public final class GroundCasings {
   private static final int CAP = 96;
   private static final int LIFE = 360;
   private static final double RANGE2 = 1024.0;
   private static final GroundCasings.Slot[] pool = new GroundCasings.Slot[96];
   private static final Random rng = new Random();
   private static final MutableBlockPos probe = new MutableBlockPos();
   private static final Quaternionf rotation = new Quaternionf();
   private static ClientLevel world;
   private static Object manager;
   private static int cursor;
   private static final Map<BedrockAmmoModel, double[]> CENTERS = new WeakHashMap<>();
   private static volatile boolean failed;
   private static final Set<String> reported = new HashSet<>();
   private static final Map<LivingEntity, GroundCasings.Pending> pending = new WeakHashMap<>();
   private static final Map<LivingEntity, GroundCasings.RevolverSpent> revolverSpent = new WeakHashMap<>();
   private static final ConcurrentLinkedQueue<GroundCasings.Fire> shots = new ConcurrentLinkedQueue<>();

   public static void register() {
      GunFired.CLIENT.register(GroundCasings::fire);
      ClientTickEvents.END_CLIENT_TICK.register(client -> tick());
      LevelRenderEvents.COLLECT_SUBMITS.register(GroundCasings::render);
   }

   private static void rememberRevolver(LivingEntity var0, IGun var1, ItemStack var2) {
      String var3 = String.valueOf(var1.getGunId(var2));
      GroundCasings.RevolverSpent var4 = revolverSpent.get(var0);
      if (var4 == null || !var4.id.equals(var3)) {
         var4 = new GroundCasings.RevolverSpent(var3);
         revolverSpent.put(var0, var4);
      }

      var4.spent = Math.min(32, var4.spent + 1);
      var4.age = 0;
      var4.reloadTicks = 0;
   }

   private static void tickRevolvers() {
      Iterator var0 = revolverSpent.entrySet().iterator();

      while (var0.hasNext()) {
         Entry var1 = (Entry)var0.next();
         LivingEntity var2 = (LivingEntity)var1.getKey();
         GroundCasings.RevolverSpent var3 = (GroundCasings.RevolverSpent)var1.getValue();

         try {
            if (var2 != null && var2.level() == world && ++var3.age <= 1200) {
               ItemStack var4 = var2.getMainHandItem();
               IGun var5 = IGun.getIGunOrNull(var4);
               if (var5 != null && var3.id.equals(String.valueOf(var5.getGunId(var4)))) {
                  ReloadState var6 = IGunOperator.fromLivingEntity(var2).getSynReloadState();
                  if (var6 != null && var6.getStateType().isReloading()) {
                     if (++var3.reloadTicks >= RevolverTiming.ticks(var3.id)) {
                        if (var3.id.equals("suffuse:m1895")) {
                           if ((var3.reloadTicks - RevolverTiming.ticks(var3.id)) % 15 == 0) {
                              spawn(var2, var4, var2.getYRot());
                              if (--var3.spent <= 0) {
                                 var0.remove();
                              }
                           }
                        } else {
                           var0.remove();

                           for (int var7 = 0; var7 < var3.spent; var7++) {
                              spawn(var2, var4, var2.getYRot());
                           }
                        }
                     }
                  } else {
                     var3.reloadTicks = 0;
                  }
               } else {
                  var0.remove();
               }
            } else {
               var0.remove();
            }
         } catch (RuntimeException | LinkageError var8) {
            var0.remove();
            report(var3.id, "revolver reload casing state unavailable: " + var8);
         }
      }
   }

   private static boolean manualBeforeRev33(IGun var0, ItemStack var1) {
      if (lever157(String.valueOf(var0.getGunId(var1)))) {
         return true;
      }

      ClientGunIndex var2 = (ClientGunIndex)TimelessAPI.getClientGunIndex(var0.getGunId(var1)).orElse(null);
      return var2 != null && var2.getGunData() != null && var2.getGunData().getBolt() == Bolt.MANUAL_ACTION;
   }

   private static boolean bolting(LivingEntity var0) {
      boolean var1 = IGunOperator.fromLivingEntity(var0).getSynIsBolting();
      if (!(var0 instanceof LocalPlayer var2)) {
         return var1;
      } else {
         LocalPlayerDataHolder var3 = IClientPlayerGunOperator.fromLocalPlayer(var2).getDataHolder();
         return var1 || var3 != null && var3.isBolting;
      }
   }

   private static void tickPending() {
      Iterator var0 = pending.entrySet().iterator();

      while (var0.hasNext()) {
         Entry var1 = (Entry)var0.next();
         LivingEntity var2 = (LivingEntity)var1.getKey();
         GroundCasings.Pending var3 = (GroundCasings.Pending)var1.getValue();

         try {
            if (var2 != null && var2.level() == world && ++var3.age <= 1200) {
               ItemStack var4 = var2.getMainHandItem();
               IGun var5 = IGun.getIGunOrNull(var4);
               if (var5 != null && var3.id.equals(String.valueOf(var5.getGunId(var4)))) {
                  if (var3.wait.update(bolting(var2), VisualRev36.casingChamber(var5.hasBulletInBarrel(var4), var3.id))) {
                     var0.remove();
                     spawn(var2, var4, var2.getYRot());
                  }
               } else {
                  var0.remove();
               }
            } else {
               var0.remove();
            }
         } catch (RuntimeException | LinkageError var6) {
            var0.remove();
            report(var3.id, "bolt state unavailable: " + var6);
         }
      }
   }

   private static void report(String var0, String var1) {
      if (reported.size() < 256 && reported.add(var0 + ":" + var1)) {
         System.out.println("[TaCZ Overhaul] Casings " + var0 + ": " + var1);
      }
   }

   private static void sync(Minecraft var0) {
      ResourceManager var1 = var0.getResourceManager();
      if (world != var0.level || manager != var1) {
         for (GroundCasings.Slot var5 : pool) {
            var5.clear();
         }

         cursor = 0;
         CENTERS.clear();
         pending.clear();
         revolverSpent.clear();
         reported.clear();
         world = var0.level;
         manager = var1;
      }
   }

   private static void fail(Throwable var0) {
      if (!failed) {
         failed = true;
         pending.clear();
         revolverSpent.clear();
         shots.clear();

         for (GroundCasings.Slot var4 : pool) {
            var4.clear();
         }

         System.err.println("[TaCZ Overhaul] Ground casings disabled: " + var0);
      }
   }

   public static boolean canReplace() {
      return !failed;
   }

   private static double dist2(double var0, double var2, double var4, double var6, double var8, double var10) {
      double var12 = var0 - var6;
      double var14 = var2 - var8;
      double var16 = var4 - var10;
      return var12 * var12 + var14 * var14 + var16 * var16;
   }

   private static void fire(GunFireEvent var0) {
      if (shots.size() < 256) {
         shots.offer(new GroundCasings.Fire(var0.getShooter(), var0.getGunItemStack(), var0.getShooter() == null ? 0.0F : var0.getShooter().getYRot()));
      }
   }

   private static void handle(GroundCasings.Fire var0) {
      try {
         Minecraft var1 = Minecraft.getInstance();
         LivingEntity var2 = var0.shooter();
         if (world == null || var1.player == null || var2 == null || var2.level() != world) {
            return;
         }

         if (dist2(var2.getX(), var2.getY(), var2.getZ(), var1.player.getX(), var1.player.getY(), var1.player.getZ()) > 1024.0) {
            return;
         }

         SprintVisual.shot(var2);
         ItemStack var3 = var0.stack();
         IGun var4 = IGun.getIGunOrNull(var3);
         if (var4 == null) {
            return;
         }

         if (failed || !CasingOptions.enabled()) {
            return;
         }

         if (excluded(var4, var3)) {
            report(String.valueOf(var4.getGunId(var3)), "rocket launcher: cosmetic casing disabled");
            return;
         }

         if (revolver157(var4, var3)) {
            rememberRevolver(var2, var4, var3);
            return;
         }

         if (manual(var4, var3)) {
            pending.put(var2, new GroundCasings.Pending(String.valueOf(var4.getGunId(var3))));
            return;
         }

         spawn(var2, var3, var0.yaw());
      } catch (RuntimeException | LinkageError var5) {
         report("gun event", var5.toString());
      }
   }

   private static boolean excluded(IGun var0, ItemStack var1) {
      ClientGunIndex var2 = (ClientGunIndex)TimelessAPI.getClientGunIndex(var0.getGunId(var1)).orElse(null);
      return LauncherFilter.excludes(
         var2 == null ? null : var2.getType(),
         String.valueOf(var0.getGunId(var1)),
         var2 != null && var2.getGunData() != null ? String.valueOf(var2.getGunData().getAmmoId()) : null
      );
   }

   /** A spent case flipping out of {@code gun} in {@code shooter}'s hands, as after a shot (a jam's stuck case, cleared). */
   public static void eject(LivingEntity shooter, ItemStack gun) {
      if (world != null && !failed) {
         spawn(shooter, gun, shooter.getYRot());
      }
   }

   private static void spawn(LivingEntity var0, ItemStack var1, float var2) {
      try {
         IGun var3 = IGun.getIGunOrNull(var1);
         if (var3 == null) {
            return;
         }

         if (excluded(var3, var1)) {
            return;
         }

         GunDisplayInstance var4 = (GunDisplayInstance)TimelessAPI.getGunDisplay(var1).orElse(null);
         String var5 = String.valueOf(var3.getGunId(var1));
         BedrockAmmoModel var6 = null; // TaCZ: Refabricated has no per-gun shell; the ammo's is used below
         Identifier var7 = null;
         String var8 = "gun shell";
         Object[] var10000 = KS23ShellRev37.resolve(var5, var4, var6, var7);
         var6 = (BedrockAmmoModel)var10000[0];
         var7 = (Identifier)var10000[1];
         if (var6 == null || var7 == null) {
            ClientGunIndex var9 = (ClientGunIndex)TimelessAPI.getClientGunIndex(var3.getGunId(var1)).orElse(null);
            Identifier var10 = var9 != null && var9.getGunData() != null ? var9.getGunData().getAmmoId() : null;
            ClientAmmoIndex var11 = var10 == null ? null : (ClientAmmoIndex)TimelessAPI.getClientAmmoIndex(var10).orElse(null);
            if (var11 != null) {
               var6 = var11.getShellModel();
               var7 = var11.getShellTextureLocation();
               var8 = "ammo shell";
            }

            if ((var6 == null || var7 == null) && var10 != null) {
               ClientAmmoIndex var12 = (ClientAmmoIndex)TimelessAPI.getClientAmmoIndex(Identifier.parse("tacz:" + var10.getPath())).orElse(null);
               if (var12 != null) {
                  var6 = var12.getShellModel();
                  var7 = var12.getShellTextureLocation();
                  var8 = "matching TaCZ ammo shell";
               }
            }

            if ((var6 == null || var7 == null) && var11 != null) {
               var6 = var11.getAmmoEntityModel();
               var7 = var11.getAmmoEntityTextureLocation();
               var8 = "ammo entity visual fallback";
            }

            if ((var6 == null || var7 == null) && var11 != null) {
               var6 = var11.getAmmoModel();
               var7 = var11.getModelTextureLocation();
               var8 = "ammo model visual fallback";
            }
         }

         if (var6 == null || var7 == null) {
            report(var5, "no usable casing/ammo model");
            return;
         }

         double[] var34 = CasingsDirection.resolve(var4);
         report(var5, var8 + "; side=" + (var34[0] > 0.2 ? "RIGHT" : (var34[0] < -0.2 ? "LEFT" : "CENTER")));
         double var35 = Math.toRadians(var2);
         double var36 = var0.getX();
         double var14 = var0.getY();
         double var16 = var0.getZ();
         double var18 = var36;
         double var20 = var16;
         double var22 = var14 + 0.16;
         boolean var24 = false;

         for (int var25 = 0; var25 < 6; var25++) {
            double[] var26 = CasingsDirection.offset(var34, var35, rng.nextDouble(), rng.nextDouble());
            var18 = var36 + var26[0];
            var20 = var16 + var26[1];
            if (top(var18, var22, var20) <= var22 + 0.01) {
               var24 = true;
               break;
            }
         }

         if (!var24) {
            return;
         }

         GroundCasings.Slot var37 = pool[cursor];
         cursor = (cursor + 1) % 96;
         var37.model = var6;
         var37.center = center(var6);
         var37.texture = var7;
         var37.type = RenderTypes.entityCutout(var7);
         var37.age = 0;
         var37.resting = false;
         var37.x = var37.ox = var18;
         var37.y = var37.oy = var22;
         var37.z = var37.oz = var20;
         double[] var38 = CasingsDirection.offset(var34, var35, 0.5 + (rng.nextDouble() - 0.5) * 0.35, rng.nextDouble());
         double var27 = Math.hypot(var38[0], var38[1]);
         double var29 = 0.014 + 0.026 * rng.nextDouble();
         var37.vx = var38[0] / Math.max(0.01, var27) * var29;
         var37.vz = var38[1] / Math.max(0.01, var27) * var29;
         var37.vy = -0.025;
         var37.contacts = 0;
         var37.bounced = false;
         var37.spin = (rng.nextFloat() - 0.5F) * 0.36F;
         var37.yaw = var37.oldYaw = rng.nextFloat() * 6.283185F;
         var37.roll = var37.oldRoll = rng.nextFloat() * 6.283185F;
         var37.light = ambientLight(var37.x, var37.y + 0.04, var37.z);
      } catch (RuntimeException | LinkageError var31) {
         report("gun event", var31.toString());
      }
   }

   private static int ambientLight(double var0, double var2, double var4) {
      MutableBlockPos var6 = probe.set(var0, var2, var4);

      try {
         int var7 = world.getBrightness(LightLayer.BLOCK, var6);
         int var8 = world.getBrightness(LightLayer.SKY, var6);
         return Math.max(0, Math.min(15, var7)) << 4 | Math.max(0, Math.min(15, var8)) << 20;
      } catch (RuntimeException | LinkageError var9) {
         return 0;
      }
   }

   private static double[] center(BedrockAmmoModel var0) {
      double[] var1 = CENTERS.get(var0);
      if (var1 != null) {
         return var1;
      }

      double[] var2 = new double[]{Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY};
      double[] var3 = new double[]{Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY};

      try {
         VertexConsumer var4 = (VertexConsumer)Proxy.newProxyInstance(
            VertexConsumer.class.getClassLoader(), new Class[]{VertexConsumer.class}, (var2x, var3x, var4x) -> {
               if (var4x != null && vertex1511(var3x.getName(), var4x)) {
                  for (int var5 = 0; var5 < 3; var5++) {
                     double var6x = ((Number)var4x[var5]).doubleValue();
                     var2[var5] = Math.min(var2[var5], var6x);
                     var3[var5] = Math.max(var3[var5], var6x);
                  }
               }

               return var3x.getReturnType() == VertexConsumer.class ? var2x : null;
            }
         );

         for (BedrockPart var6 : var0.getShouldRender()) {
            var6.render(new PoseStack(), ItemDisplayContext.GROUND, var4, 0, 0, 1.0F, 1.0F, 1.0F, 1.0F);
         }
      } catch (RuntimeException | LinkageError var7) {
         report("mesh center", var7.toString());
      }

      double[] var8 = new double[]{0.0, 0.0, 0.0, 0.012, 0.012, 0.012};

      for (int var9 = 0; var9 < 3; var9++) {
         if (Double.isFinite(var2[var9]) && Double.isFinite(var3[var9])) {
            var8[var9] = (var2[var9] + var3[var9]) * 0.5;
            var8[var9 + 3] = (var3[var9] - var2[var9]) * 0.5;
         }
      }

      CENTERS.put(var0, var8);
      return var8;
   }

   private static double support(GroundCasings.Slot var0, float var1) {
      return var0.center == null ? 0.012 : Math.abs(Math.sin(var1)) * var0.center[3] + Math.abs(Math.cos(var1)) * var0.center[4];
   }

   private static double top(double var0, double var2, double var4) {
      probe.set(var0, var2, var4);
      VoxelShape var6 = world.getBlockState(probe).getCollisionShape(world, probe);
      if (var6.isEmpty()) {
         return Double.NEGATIVE_INFINITY;
      }

      double var7 = var6.max(Axis.Y, var0 - Math.floor(var0), var4 - Math.floor(var4));
      return Double.isFinite(var7) ? Math.floor(var2) + var7 : Double.NEGATIVE_INFINITY;
   }

   private static void tick() {
      {
         try {
            Minecraft var1 = Minecraft.getInstance();
            sync(var1);
            if (world == null || var1.player == null) {
               shots.clear();
               return;
            }

            for (int var2 = 0; var2 < 256; var2++) {
               GroundCasings.Fire var3 = shots.poll();
               if (var3 == null) {
                  break;
               }

               handle(var3);
            }

            if (failed || !CasingOptions.enabled()) {
               pending.clear();
               revolverSpent.clear();

               for (GroundCasings.Slot var22 : pool) {
                  if (var22.model != null) {
                     var22.clear();
                  }
               }

               return;
            }

            tickPending();
            tickRevolvers();

            for (GroundCasings.Slot var5 : pool) {
               if (var5.model != null) {
                  if (++var5.age <= 360
                     && !(dist2(var5.x, var5.y, var5.z, var1.player.getX(), var1.player.getY(), var1.player.getZ()) > 1024.0)) {
                     var5.ox = var5.x;
                     var5.oy = var5.y;
                     var5.oz = var5.z;
                     var5.oldRoll = var5.roll;
                     var5.oldYaw = var5.yaw;
                     if (var5.resting) {
                        if ((var5.age & 31) == 0) {
                           double var6 = top(var5.x, var5.y - 0.04, var5.z);
                           if (var6 < var5.y - 0.12) {
                              var5.resting = false;
                              var5.vy = 0.0;
                              var5.contacts = 0;
                              var5.bounced = false;
                           } else {
                              var5.y = var6 + 0.001;
                              var5.oy = var5.y;
                              var5.light = ambientLight(var5.x, var5.y + 0.04, var5.z);
                           }
                        }
                     } else {
                        var5.vy = Math.max(-0.65, var5.vy - 0.035);
                        double var23 = var5.x + var5.vx;
                        double var8 = var5.y + var5.vy;
                        double var10 = var5.z + var5.vz;
                        double var12 = top(var23, var5.y, var10);
                        if (var12 > var5.y + 0.03) {
                           var23 = var5.x;
                           var10 = var5.z;
                           var5.vx = 0.0;
                           var5.vz = 0.0;
                        }

                        double var14 = Math.max(top(var23, var8 - 0.015, var10), top(var23, var5.y - 0.015, var10));
                        if (var5.vy <= 0.0 && var14 <= var5.y + 0.1 && var14 >= var8 - 0.02) {
                           var8 = var14 + 0.001;
                           var5.contacts++;
                           if (!var5.bounced && var5.vy < -0.055) {
                              var5.bounced = true;
                              var5.vy = Math.min(0.085, Math.max(0.055, -var5.vy * 0.32));
                              var5.vx *= 0.82;
                              var5.vz *= 0.82;
                           } else {
                              var5.vy = 0.0;
                              var5.vx *= 0.69;
                              var5.vz *= 0.69;
                              var5.spin *= 0.72F;
                              if (var5.contacts >= 8 || var5.vx * var5.vx + var5.vz * var5.vz < 2.025E-5) {
                                 var5.vx = 0.0;
                                 var5.vz = 0.0;
                                 var5.vy = 0.0;
                                 var5.resting = true;
                                 var5.roll = (float)((Math.PI / 2) + Math.PI * Math.rint((var5.roll - (Math.PI / 2)) / Math.PI));
                                 var5.roll = flatRoll1511(var5);
                              }
                           }
                        }

                        var5.x = var23;
                        var5.y = var8;
                        var5.z = var10;
                        var5.vx *= 0.96;
                        var5.vz *= 0.96;
                        if (!var5.resting) {
                           var5.yaw = var5.yaw + var5.spin;
                           var5.roll = var5.roll + (float)Math.min(0.42, 0.07 + Math.hypot(var5.vx, var5.vz) * 7.5);
                        }

                        var5.light = ambientLight(var5.x, var5.y + 0.04, var5.z);
                     }
                  } else {
                     var5.clear();
                  }
               }
            }
         } catch (RuntimeException | LinkageError var16) {
            fail(var16);
         }
      }
   }

   private static void render(LevelRenderContext context) {
      if (!failed && CasingOptions.enabled() && world != null) {
         try {
            Vec3 var1 = context.levelState().cameraRenderState.pos;
            PoseStack var2 = context.poseStack();
            float var3 = Math.max(0.0F, Math.min(1.0F, Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false)));
            MultiBufferSource.withCollector(context.submitNodeCollector(), () -> {
               for (GroundCasings.Slot var8 : pool) {
                  if (var8.model != null && dist2(var8.x, var8.y, var8.z, var1.x, var1.y, var1.z) <= 1024.0) {
                     var2.pushPose();

                     try {
                        var2.translate(
                           var8.ox + (var8.x - var8.ox) * var3 - var1.x,
                           var8.oy + (var8.y - var8.oy) * var3 + support(var8, var8.oldRoll + (var8.roll - var8.oldRoll) * var3) - var1.y,
                           var8.oz + (var8.z - var8.oz) * var3 - var1.z
                        );
                        var2.rotate(rotation.rotationXYZ(0.0F, var8.oldYaw + (var8.yaw - var8.oldYaw) * var3, var8.oldRoll + (var8.roll - var8.oldRoll) * var3));
                        var2.scale(-1.0F, -1.0F, 1.0F);
                        if (var8.center != null) {
                           var2.translate(-var8.center[0], -var8.center[1], -var8.center[2]);
                        }

                        var8.model.render(var2, ItemDisplayContext.GROUND, var8.type, var8.light, 655360);
                     } finally {
                        var2.popPose();
                     }
                  }
               }
            });
         } catch (RuntimeException | LinkageError var13) {
            fail(var13);
         }
      }
   }

   static {
      for (int var0 = 0; var0 < 96; var0++) {
         pool[var0] = new GroundCasings.Slot();
      }
   }

   private static boolean lever157(String var0) {
      return var0.matches(
         "(?i).*(?:lever[_-]?action|winchester|marlin|henry|(?:^|[:_])m?18(?:60|66|73|76|86|92|94)(?:$|[_-].*)|(?:^|[:_])m?19(?:92|94)(?:$|[_-].*)|(?:^|[:_])m?336(?:$|[_-].*)).*"
      );
   }

   private static boolean revolver157(IGun var0, ItemStack var1) {
      return lever157(String.valueOf(var0.getGunId(var1))) ? false : FeedProfiles.revolver(var0, var1);
   }

   private static boolean vertex1511(String var0, Object[] var1) {
      if (var1 != null) {
         if (var1.length == 11 || var1.length == 3) {
            return var0.equals("addVertex") && var1[0] instanceof Float;
         }
      }

      return false;
   }

   private static float flatRoll1511(GroundCasings.Slot var0) {
      return var0.center != null && !(var0.center[3] < var0.center[4]) ? 0.0F : (float) (Math.PI / 2);
   }

   private static boolean manual(IGun var0, ItemStack var1) {
      String var2 = String.valueOf(var0.getGunId(var1));
      return ("tacz:spas_12".equals(var2) || "suffuse:spas12".equals(var2)) && var0.getFireMode(var1) == FireMode.BURST ? false : manualBeforeRev33(var0, var1);
   }

   private record Fire(LivingEntity shooter, ItemStack stack, float yaw) {
   }

   private static final class Pending {
      final String id;
      final BoltWait wait = new BoltWait();
      int age;

      Pending(String var1) {
         this.id = var1;
      }
   }

   private static final class RevolverSpent {
      final String id;
      int spent;
      int age;
      int reloadTicks;

      RevolverSpent(String var1) {
         this.id = var1;
      }
   }

   private static final class Slot {
      BedrockAmmoModel model;
      Identifier texture;
      RenderType type;
      double x;
      double y;
      double z;
      double ox;
      double oy;
      double oz;
      double vx;
      double vy;
      double vz;
      double[] center;
      float yaw;
      float oldYaw;
      float roll;
      float oldRoll;
      float spin;
      int age;
      int light;
      int contacts;
      boolean bounced;
      boolean resting;

      void clear() {
         this.model = null;
         this.texture = null;
         this.type = null;
         this.age = 0;
         this.resting = false;
      }
   }
}
