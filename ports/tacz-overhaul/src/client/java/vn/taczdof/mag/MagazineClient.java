package vn.taczdof.mag;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.client.model.BedrockGunModel;
import com.tacz.guns.client.model.bedrock.BedrockModel;
import com.tacz.guns.client.model.bedrock.BedrockPart;
import com.tacz.guns.client.resource.ClientAssetsManager;
import com.tacz.guns.client.resource.GunDisplayInstance;
import com.tacz.guns.client.resource.pojo.display.gun.GunDisplay;
import com.tacz.guns.client.resource.pojo.display.gun.GunTransform;
import com.tacz.guns.client.resource.pojo.model.BedrockModelPOJO;
import com.tacz.guns.client.resource.pojo.model.BedrockVersion;
import com.tacz.guns.resource.index.CommonGunIndex;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;
import net.minecraft.client.Minecraft;
import com.tacz.guns.client.compat.BuiltinItemRendererRegistry;
import com.tacz.guns.client.compat.MultiBufferSource;
import com.tacz.guns.client.resource.index.ClientGunIndex;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;
import vn.taczdof.VisualRev36;
import vn.taczdof.mixin.GunIndexDisplayAccessor;

/**
 * Draws a magazine item from its gun's own model: the magazine bone of the gun it belongs to (standard or extended),
 * shown loaded or empty, sized for the hand, the ground and the inventory. A flat icon stands in until the gun's model
 * is ready. The item model is TaCZ's {@code tacz:custom_renderer} (assets/taczoverhaul/items/magazine.json).
 */
public final class MagazineClient {
   private static volatile long reloads;
   private static final Identifier FALLBACK = Identifier.parse("taczoverhaul:textures/item/magazine.png");
   private static final Map<MagazineClient.Key, MagazineClient.Mesh> MESHES = new HashMap<>();
   private static final Map<MagazineClient.Key, MagazineClient.Mesh> FALLBACKS = new HashMap<>();
   private static final Map<MagazineClient.Key, Identifier> ICONS = new HashMap<>();
   private static final Set<MagazineClient.Key> FAILED = new HashSet<>();
   private static final Map<MagazineClient.Key, Long> RETRY = new HashMap<>();
   private static long revision = Long.MIN_VALUE;
   private static final Set<String> HELD_REPORTED = new HashSet<>();
   private static List<MagazineClient.Donor> donors;

   public static void register() {
      BuiltinItemRendererRegistry.INSTANCE.register(NativeMagazines.ITEM, new MagazineClient.Renderer());
   }

   /** TaCZ's display files were (re)loaded (DisplayReloadMixin). */
   public static void displaysReloaded() {
      reloads++;
   }

   private static void refresh() {
      long var0 = reloads;
      if (var0 != revision) {
         ICONS.clear();
         FAILED.clear();
         RETRY.clear();
         MESHES.clear();
         FALLBACKS.clear();
         HELD_REPORTED.clear();
         donors = null;
         MagazineScale.clearFamilies();
         revision = var0;
      }
   }

   private static BedrockPart selectPart(BedrockModel var0, MagData var1) throws ReflectiveOperationException {
      String var2 = FeedProfiles.loader(var1.gun());
      if (var1.gun().toString().equals("cib:qjz171")) {
         var2 = "box";
      }

      if (var2 != null) {
         return var1.variant() > 0
            ? (BedrockPart)VisualRev36.magRoot(null, String.valueOf(var1.ammo()))
            : (BedrockPart)VisualRev36.magRoot(resolveLoaderPart(var0, var2), String.valueOf(var1.ammo()));
      } else {
         return (BedrockPart)VisualRev36.magRoot(MagazineNodes.select(var0, var1.variant()), String.valueOf(var1.ammo()));
      }
   }

   private static MagazineClient.Mesh build(MagData var0, MultiBufferSource var1) throws ReflectiveOperationException {
      GunDisplayInstance var2 = var0.display() == null ? null : (GunDisplayInstance)TimelessAPI.getGunDisplay(var0.gun(), var0.display()).orElse(null);
      if (var2 == null) {
         var2 = TimelessAPI.getClientGunIndex(var0.gun()).map(var0x -> var0x.getDefaultDisplay()).orElse(null);
      }

      if (var2 == null) {
         return null;
      }

      BedrockPart var3 = null;
      BedrockModel var4 = null;
      Identifier var5 = null;
      ClientAssetsManager var6 = ClientAssetsManager.INSTANCE;
      Identifier var2id = var0.display() != null ? var0.display() : defaultDisplay(var0.gun());
      GunDisplay var7 = var2id == null ? null : var6.getGunDisplay(var2id);
      if (var7 != null) {
         var5 = var7.getModelTexture();
         BedrockModelPOJO var8 = var6.getBedrockModelPOJO(var7.getModelLocation());
         if (var8 != null) {
            BedrockVersion var9 = BedrockVersion.isNewVersion(var8)
               ? BedrockVersion.NEW
               : (BedrockVersion.isLegacyVersion(var8) ? BedrockVersion.LEGACY : null);
            if (var9 != null) {
               var4 = new BedrockModel(var8, var9);
               var3 = selectPart(var4, var0);
            }
         }
      }

      if (var3 == null && var2.getGunModel() != null) {
         BedrockGunModel var16 = var2.getGunModel();
         var3 = selectPart(var16, var0);
         var5 = var2.getModelTexture();
      }

      if (var3 != null && var5 != null) {
         NativeMagazineVisual.Pair var17 = FeedProfiles.cylinder(var0.gun())
            ? NativeMagazineVisual.cylinder(var3, var0.variant(), var0.gun().toString())
            : NativeMagazineVisual.build(var3, var0.variant());
         BedrockPart var18 = var17.empty();
         MagazineClient.Bounds var10 = measure(var18, var1);
         if (var10 == null) {
            return null;
         }

         BedrockPart var11 = var17.loaded();
         List var12 = var10.vertices;
         if (var11 != null) {
            try {
               MagazineClient.Bounds var13 = measure(var11, var1);
               if (var13 != null && (FeedProfiles.cylinder(var0.gun()) || var10.accepts(var13))) {
                  var12 = var13.vertices;
               } else {
                  var11 = null;
               }
            } catch (RuntimeException | LinkageError var14) {
               var11 = null;
            }
         }

         return new MagazineClient.Mesh(
            var18,
            var5,
            var10.x(),
            var10.y(),
            var10.z(),
            var10.extent(),
            var10.dx(),
            var10.dy(),
            var10.dz(),
            var10.vertices,
            MagazineScale.fit(var12, var10.x(), var10.y(), var10.z(), var10.dx(), var10.dy(), var10.dz()),
            var0.capacity(),
            thirdScale(var2),
            var11
         );
      } else {
         return null;
      }
   }

   private static MagazineClient.Bounds measure(BedrockPart var0, MultiBufferSource var1) {
      float[] var2 = new float[]{Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY};
      float[] var3 = new float[]{Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY};
      ArrayList var4 = new ArrayList();
      VertexConsumer var5 = (VertexConsumer)Proxy.newProxyInstance(
         VertexConsumer.class.getClassLoader(), new Class[]{VertexConsumer.class}, (var3x, var4x, var5x) -> {
            if (var5x != null && var5x.length == 11 && var4x.getName().equals("addVertex") && var5x[0] instanceof Float) {
               if (var4.size() >= 65536) {
                  throw new IllegalArgumentException("magazine mesh exceeds vertex limit");
               }

               float[] var6x = new float[3];

               for (int var7 = 0; var7 < 3; var7++) {
                  float var8 = ((Number)var5x[var7]).floatValue();
                  if (!Float.isFinite(var8)) {
                     throw new IllegalArgumentException("nonfinite vertex");
                  }

                  var6x[var7] = var8;
                  var2[var7] = Math.min(var2[var7], var8);
                  var3[var7] = Math.max(var3[var7], var8);
               }

               var4.add(new MagThumbnail.V(var6x[0], var6x[1], var6x[2], ((Number)var5x[4]).floatValue(), ((Number)var5x[5]).floatValue()));
            }

            return var4x.getReturnType() == VertexConsumer.class ? var3x : null;
         }
      );
      var0.render(new PoseStack(), ItemDisplayContext.GUI, var5, 0, 0, 1.0F, 1.0F, 1.0F, 1.0F);
      MagazineClient.Bounds var6 = new MagazineClient.Bounds(var2, var3, List.copyOf(var4));
      return !var4.isEmpty() && Float.isFinite(var6.extent()) && var6.extent() > 1.0E-4F ? var6 : null;
   }

   private static float thirdScale(GunDisplayInstance var0) {
      try {
         GunTransform var1 = var0.getTransform();
         Vector3f var2 = var1 != null && var1.getScale() != null ? var1.getScale().getThirdPerson() : null;
         return var2 == null ? 0.6F : MagazineScale.thirdScale(var2.x(), var2.y(), var2.z());
      } catch (RuntimeException | LinkageError var3) {
         return 0.6F;
      }
   }

   private static List<MagazineClient.Donor> clipDonors() {
      if (donors != null) {
         return donors;
      }

      ArrayList<MagazineClient.Donor> var0 = new ArrayList<>();

      for (Entry<Identifier, CommonGunIndex> var2 : TimelessAPI.getAllCommonGunIndex()) {
         CommonGunIndex var3 = (CommonGunIndex)var2.getValue();
         if (var3 != null && var3.getGunData() != null) {
            GunData var4 = var3.getGunData();
            Map var5 = var4.getScriptParam();
            if (var5 != null
               && var5.get("clip_load") instanceof Number
               && var5.get("clip_load_feed") instanceof Number
               && var4.getAmmoId() != null
               && var4.getAmmoAmount() > 0) {
               var0.add(new MagazineClient.Donor((Identifier)var2.getKey(), var4.getAmmoId(), var4.getAmmoAmount()));
            }
         }
      }

      var0.sort(Comparator.comparing(var0x -> var0x.gun().toString()));
      donors = List.copyOf(var0);
      return donors;
   }

   private static int standardCapacity(MagData var0) {
      CommonGunIndex var1 = (CommonGunIndex)TimelessAPI.getCommonGunIndex(var0.gun()).orElse(null);
      return var1 != null && var1.getGunData() != null && var1.getGunData().getAmmoAmount() > 0 ? var1.getGunData().getAmmoAmount() : var0.capacity();
   }

   private static MagazineClient.Mesh exact(MagazineClient.Key var0, MagData var1, MultiBufferSource var2) {
      if (MESHES.containsKey(var0)) {
         return MESHES.get(var0);
      }

      if (MESHES.size() >= 1024) {
         return null;
      }

      long var3 = System.nanoTime();
      if (var3 < RETRY.getOrDefault(var0, 0L)) {
         return null;
      }

      MagazineClient.Mesh var5 = null;

      try {
         var5 = build(var1, var2);
      } catch (RuntimeException | ReflectiveOperationException | LinkageError var7) {
         System.err.println("[TaCZ Overhaul] Magazine mesh fallback " + var0 + ": " + var7);
      }

      if (var5 != null) {
         MESHES.put(var0, var5);
         RETRY.remove(var0);
      } else if (RETRY.size() < 2048) {
         RETRY.put(var0, var3 + 5000000000L);
      }

      return var5;
   }

   private static MagazineClient.Mesh mesh(MagazineClient.Key var0, MagData var1, MultiBufferSource var2) throws ReflectiveOperationException {
      if (MESHES.containsKey(var0)) {
         return MESHES.get(var0);
      }

      if (FALLBACKS.containsKey(var0)) {
         return FALLBACKS.get(var0);
      }

      if (MagazineScale.type38(var1.gun().toString())) {
         MagData var9 = new MagData(Identifier.parse("tacz:kar98"), var1.ammo(), null, 5, -1, 0);
         MagazineClient.Mesh var11 = exact(key(var9), var9, var2);
         if (var11 != null && FALLBACKS.size() < 1024) {
            FALLBACKS.put(var0, var11);
         }

         return var11;
      } else {
         MagazineClient.Mesh var3 = exact(var0, var1, var2);
         if (var3 != null) {
            return var3;
         }

         if (MESHES.size() >= 1024) {
            return null;
         }

         if (var1.variant() > 0) {
            MagData var4 = new MagData(var1.gun(), var1.ammo(), var1.display(), standardCapacity(var1), 0, 0);
            var3 = exact(key(var4), var4, var2);
            if (var3 == null && var1.display() != null) {
               MagData var5 = new MagData(var1.gun(), var1.ammo(), null, var4.capacity(), 0, 0);
               var3 = exact(key(var5), var5, var2);
            }
         } else if (var1.isClip()) {
            ArrayList<MagazineClient.Donor> var10;
            try {
               var10 = new ArrayList<>(clipDonors());
            } catch (RuntimeException | LinkageError var8) {
               var10 = new ArrayList<>();
            }

            var10.sort(
               Comparator.<MagazineClient.Donor>comparingInt(var1x -> var1x.ammo().equals(var1.ammo()) ? 0 : 1).thenComparing(var0x -> var0x.gun().toString())
            );

            for (MagazineClient.Donor var6 : var10) {
               if (!var6.gun().equals(var1.gun())) {
                  MagData var7 = new MagData(var6.gun(), var6.ammo(), null, var6.capacity(), -1, 0);
                  var3 = exact(key(var7), var7, var2);
                  if (var3 != null) {
                     break;
                  }
               }
            }

            if (var3 == null && !var1.gun().toString().equals("tacz:kar98")) {
               MagData var13 = new MagData(Identifier.parse("tacz:kar98"), var1.ammo(), null, 5, -1, 0);
               var3 = exact(key(var13), var13, var2);
            }
         }

         if (var3 != null && FALLBACKS.size() < 1024) {
            FALLBACKS.put(var0, var3);
         }

         return var3;
      }
   }

   private static void quad(PoseStack var0, MultiBufferSource var1, Identifier var2, int var3, int var4) {
      VertexConsumer var5 = var1.getBuffer(RenderTypes.entityCutout(var2));
      float[][] var6 = new float[][]{{0.0F, 0.0F, 0.0F, 1.0F}, {1.0F, 0.0F, 1.0F, 1.0F}, {1.0F, 1.0F, 1.0F, 0.0F}, {0.0F, 1.0F, 0.0F, 0.0F}};

      for (float[] var10 : var6) {
         Vector4f var11 = new Vector4f(var10[0], var10[1], 0.5F, 1.0F).mul(var0.last().pose());
         var5.addVertex(var11.x(), var11.y(), var11.z(), -1, var10[2], var10[3], var4, var3, 0.0F, 0.0F, 1.0F);
      }
   }

   private static Identifier defaultDisplay(Identifier gun) {
      ClientGunIndex index = TimelessAPI.getClientGunIndex(gun).orElse(null);
      return index == null ? null : ((GunIndexDisplayAccessor)(Object)index).taczoverhaul$displayId();
   }

   private static MagazineClient.Key key(MagData var0) {
      Identifier var1 = var0.display();
      if (var1 == null) {
         try {
            var1 = defaultDisplay(var0.gun());
         } catch (RuntimeException | LinkageError var3) {
         }
      }

      return new MagazineClient.Key(var0.gun(), var1, var0.variant());
   }

   private static float guiFill(MagData var0) {
      try {
         return MagazineScale.guiFill(TimelessAPI.getCommonGunIndex(var0.gun()).map(var0x -> var0x.getType()).orElse(""), clipVisual(var0));
      } catch (RuntimeException | LinkageError var2) {
         return 0.84F;
      }
   }

   private static boolean clipVisual(MagData var0) {
      return var0.isClip() || MagazineScale.type38(var0.gun().toString());
   }

   private static float groundSize(MagData var0) {
      return clipScale1513(MagazineScale.ground(var0, var0.capacity()), var0);
   }

   private static float groundSize(MagData var0, MagazineClient.Mesh var1) {
      return FeedProfiles.cylinder(var0.gun())
         ? clipScale1513(Math.max(var1.extent * var1.thirdScale * 1.35F, 0.25F), var0)
         : clipScale1513(var1.extent * var1.thirdScale, var0);
   }

   private static ItemDisplayContext actualContext(ItemStack var0, ItemDisplayContext var1) {
      if (!HeldVisualRev24.punchy()) {
         return var1;
      }

      if (var1 != ItemDisplayContext.GUI && var1 != ItemDisplayContext.GROUND && var1 != ItemDisplayContext.FIXED && !var1.name().startsWith("FIRST_PERSON")) {
         try {
            Minecraft var2 = Minecraft.getInstance();
            if (var2.player != null && var2.gui.screen() == null && var2.options.getCameraType().isFirstPerson() && var0 == var2.player.getMainHandItem()) {
               return ItemDisplayContext.valueOf(var1.name().contains("LEFT") ? "FIRST_PERSON_LEFT_HAND" : "FIRST_PERSON_RIGHT_HAND");
            }
         } catch (RuntimeException | LinkageError var3) {
         }

         return var1;
      } else {
         return var1;
      }
   }

   private static float inheritedHandCompensation(PoseStack var0, ItemDisplayContext var1) {
      if (!HeldVisualRev24.punchy()) {
         return 1.0F;
      }

      if (!var1.name().startsWith("FIRST_PERSON")) {
         return 1.0F;
      }

      try {
         Matrix4f var2 = var0.last().pose();
         double var3 = Math.sqrt(var2.m00() * var2.m00() + var2.m01() * var2.m01() + var2.m02() * var2.m02());
         double var5 = Math.sqrt(var2.m10() * var2.m10() + var2.m11() * var2.m11() + var2.m12() * var2.m12());
         double var7 = Math.sqrt(var2.m20() * var2.m20() + var2.m21() * var2.m21() + var2.m22() * var2.m22());
         double var9 = Math.cbrt(var3 * var5 * var7);
         return Double.isFinite(var9) && var9 > 0.025 ? (float)Math.max(1.0, Math.min(2.6, 0.9 / var9)) : 1.0F;
      } catch (RuntimeException | LinkageError var11) {
         return 1.0F;
      }
   }

   private static float heldScale(ItemDisplayContext var0, MagData var1, MagazineClient.Mesh var2) {
      if (clipVisual(var1) && var0.name().contains("PERSON")) {
         return HeldVisualRev24.mesh((var0.name().startsWith("FIRST_PERSON") ? 0.3F : 0.22F) / Math.max(var2.extent, 1.0E-4F), var0, var1, var2.extent);
      } else if (var0.name().contains("PERSON") && FeedProfiles.cylinder(var1.gun())) {
         return HeldVisualRev24.mesh(clipHand1513(groundSize(var1, var2) / Math.max(var2.extent, 1.0E-4F), var0, var1), var0, var1, var2.extent);
      } else {
         return var0.name().contains("PERSON")
            ? HeldVisualRev24.mesh(clipHand1513(var2.thirdScale, var0, var1), var0, var1, var2.extent)
            : HeldVisualRev24.mesh(clipHand1513(0.68F / var2.extent, var0, var1), var0, var1, var2.extent);
      }
   }

   private static float clipScale1513(float var0, MagData var1) {
      return clipVisual(var1) ? var0 * 2.0F : var0;
   }

   private static float clipHand1513(float var0, ItemDisplayContext var1, MagData var2) {
      return var1.name().contains("PERSON") ? clipScale1513(var0, var2) : var0;
   }

   private static boolean hasGeometry(BedrockPart var0, int var1) throws ReflectiveOperationException {
      if (var0 != null && var1 <= 16) {
         if (!MagazineNodes.list(var0, "cubes").isEmpty()) {
            return true;
         }

         Iterator var2 = MagazineNodes.list(var0, "children").iterator();

         while (var2.hasNext()) {
            if (hasGeometry((BedrockPart)var2.next(), var1 + 1)) {
               return true;
            }
         }
      }

      return false;
   }

   private static BedrockPart resolveLoaderPart(BedrockModel var0, String var1) throws ReflectiveOperationException {
      if (var0 == null) {
         return null;
      }

      if (var1 != null) {
         BedrockPart var2 = var0.getNode(var1);
         if (hasGeometry(var2, 0)) {
            return var2;
         }
      }

      String[] var8 = new String[]{"speed_loader", "speedloader", "cylinder", "revolver_cylinder", "mag_standard", "magazine", "mag", "loader", "drum"};

      for (int var3 = 0; var3 < var8.length; var3++) {
         BedrockPart var4 = var0.getNode(var8[var3]);
         if (hasGeometry(var4, 0)) {
            return var4;
         }
      }

      try {
         Object var9 = BedrockModel.class.getMethod("getIndexBones").invoke(var0);
         if (var9 instanceof Map) {
            Iterator var10 = ((Map)var9).keySet().iterator();

            while (var10.hasNext()) {
               String var11 = String.valueOf(var10.next());
               String var5 = var11.toLowerCase(Locale.ROOT);
               if (var5.contains("speed_loader")
                  || var5.contains("speedloader")
                  || var5.contains("cylinder")
                  || var5.contains("loader")
                  || var5.contains("drum")) {
                  BedrockPart var6 = var0.getNode(var11);
                  if (hasGeometry(var6, 0)) {
                     return var6;
                  }
               }
            }
         }
      } catch (Throwable var7) {
      }

      return MagazineNodes.select(var0, 0);
   }

   private record Bounds(float[] lo, float[] hi, List<MagThumbnail.V> vertices) {
      float x() {
         return (this.lo[0] + this.hi[0]) / 2.0F;
      }

      float y() {
         return (this.lo[1] + this.hi[1]) / 2.0F;
      }

      float z() {
         return (this.lo[2] + this.hi[2]) / 2.0F;
      }

      float dx() {
         return this.hi[0] - this.lo[0];
      }

      float dy() {
         return this.hi[1] - this.lo[1];
      }

      float dz() {
         return this.hi[2] - this.lo[2];
      }

      float extent() {
         return Math.max(this.dx(), Math.max(this.dy(), this.dz()));
      }

      boolean accepts(MagazineClient.Bounds var1) {
         float var2 = this.extent() * 0.75F;

         for (int var3 = 0; var3 < 3; var3++) {
            if (var1.lo[var3] < this.lo[var3] - var2 || var1.hi[var3] > this.hi[var3] + var2) {
               return false;
            }
         }

         return var1.vertices.size() > this.vertices.size();
      }
   }

   private record Donor(Identifier gun, Identifier ammo, int capacity) {
   }

   private record Key(Identifier gun, Identifier display, int variant) {
   }

   private static final class Mesh {
      private final BedrockPart part;
      private final Identifier texture;
      private final float x;
      private final float y;
      private final float z;
      private final float extent;
      private final float dx;
      private final float dy;
      private final float dz;
      private final List<MagThumbnail.V> vertices;
      private final MagazineScale.Fit fit;
      private final int visualCapacity;
      private final float thirdScale;
      private final BedrockPart loaded;
      public BedrockPart part() { return part; }
      public Identifier texture() { return texture; }
      public float x() { return x; }
      public float y() { return y; }
      public float z() { return z; }
      public float extent() { return extent; }
      public float dx() { return dx; }
      public float dy() { return dy; }
      public float dz() { return dz; }
      public List<MagThumbnail.V> vertices() { return vertices; }
      public MagazineScale.Fit fit() { return fit; }
      public int visualCapacity() { return visualCapacity; }
      public float thirdScale() { return thirdScale; }
      public BedrockPart loaded() { return loaded; }

      private final MagazineScale.Fit emptyFit187;

      private Mesh(
         BedrockPart part,
         Identifier texture,
         float x,
         float y,
         float z,
         float extent,
         float dx,
         float dy,
         float dz,
         List<MagThumbnail.V> vertices,
         MagazineScale.Fit fit,
         int visualCapacity,
         float thirdScale,
         BedrockPart loaded
      ) {
         this.part = part;
         this.texture = texture;
         this.x = x;
         this.y = y;
         this.z = z;
         this.extent = extent;
         this.dx = dx;
         this.dy = dy;
         this.dz = dz;
         this.vertices = vertices;
         this.fit = fit;
         this.visualCapacity = visualCapacity;
         this.thirdScale = thirdScale;
         this.loaded = loaded;
         this.emptyFit187 = MagazineScale.fit(this.vertices, this.x, this.y, this.z, this.dx, this.dy, this.dz);
      }

      public MagazineScale.Fit guiFit187(MagData var1) {
         return TimingHudRev187.target(HeldVisualRev24.ammo(var1)) && var1.rounds() <= 0 ? this.emptyFit187 : this.fit;
      }
   }

   private static class Renderer implements BuiltinItemRendererRegistry.DynamicItemRenderer {
      @Override
      public void render(ItemStack var1, ItemDisplayContext var2, PoseStack var3, MultiBufferSource var4, int var5, int var6) {
         var2 = MagazineClient.actualContext(var1, var2);
         MagData var7 = MagData.read(var1);
         MagazineClient.Mesh var8 = null;

         try {
            MagazineClient.refresh();
            if (var7 != null) {
               MagazineClient.Key var9 = MagazineClient.key(var7);
               var8 = MagazineClient.mesh(var9, var7, var4);
            }
         } catch (RuntimeException | ReflectiveOperationException | LinkageError var15) {
            var8 = null;
         }

         var3.pushPose();

         try {
            if (var2 == ItemDisplayContext.GUI && var8 == null) {
               MagazineClient.quad(var3, var4, MagazineClient.FALLBACK, 15728880, var6);
            } else if (var8 != null) {
               float var18 = MagazineClient.inheritedHandCompensation(var3, var2);
               var3.translate(0.5, 0.5, 0.5);
               MagazineScale.anchor(var2, var3, var7, var8.visualCapacity);
               float var10 = var2 != ItemDisplayContext.GROUND && var2 != ItemDisplayContext.NONE
                  ? MagazineClient.heldScale(var2, var7, var8) * var18
                  : MagazineClient.groundSize(var7, var8) / var8.extent;
               if (var2.name().contains("PERSON")
                  && MagazineClient.HELD_REPORTED.size() < 512
                  && MagazineClient.HELD_REPORTED.add(var7.gun() + "/" + var7.variant() + "/" + var2.name())) {
                  System.out
                     .println(
                        "[TaCZ Overhaul] Magazine held: "
                           + var7.gun()
                           + " context="
                           + var2.name()
                           + " family="
                           + MagazineScale.family(var7)
                           + " target="
                           + MagazineScale.handSize(var7, var8.visualCapacity, var2.name().startsWith("FIRST_PERSON"))
                           + " mesh="
                           + var8.extent
                           + " multiplier="
                           + var10
                     );
               }

               if (var2 == ItemDisplayContext.GUI) {
                  MagazineScale.Fit var11 = var8.guiFit187(var7);
                  var10 = var11.scale() * MagazineScale.guiMultiplier(var7);
                  var3.translate(-var11.cx() * var10, -var11.cy() * var10, 0.0);
                  var3.rotate(new Quaternionf().rotationXYZ(0.18F, 0.82F, 0.0F));
               }

               var3.scale(var10, -var10, -var10);
               var3.translate(-var8.x, -var8.y, -var8.z);
               (var7.rounds() > 0 && var8.loaded != null ? var8.loaded : var8.part)
                  .render(var3, var2, var4.getBuffer(RenderTypes.entityCutout(var8.texture)), var5, var6, 1.0F, 1.0F, 1.0F, 1.0F);
            } else {
               float var19 = var7 == null
                  ? 0.16F
                  : (
                     var2 != ItemDisplayContext.GROUND && var2 != ItemDisplayContext.NONE
                        ? (var2.name().contains("PERSON") ? MagazineScale.handSize(var7, var7.capacity(), var2.name().startsWith("FIRST_PERSON")) : 0.68F)
                        : MagazineClient.groundSize(var7)
                  );
               var19 *= MagazineClient.inheritedHandCompensation(var3, var2);
               if (var7 != null) {
                  MagazineScale.anchor(var2, var3, var7, var7.capacity());
               }

               var3.translate(0.5 - var19 * 0.5, 0.5 - var19 * 0.5, 0.5 - var19 * 0.5);
               var3.scale(var19, var19, var19);
               MagazineClient.quad(var3, var4, MagazineClient.FALLBACK, var5, var6);
            }
         } finally {
            var3.popPose();
         }
      }
   }
}
