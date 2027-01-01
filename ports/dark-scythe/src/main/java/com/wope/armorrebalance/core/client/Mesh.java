package com.wope.armorrebalance.core.client;

import net.minecraft.client.renderer.rendertype.RenderTypes;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;
import com.wope.armorrebalance.core.Core;
import com.wope.armorrebalance.gear.Garment;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import com.wope.armorrebalance.core.client.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class Mesh {
   public final Identifier id;
   public final List<Mesh.Bone> bones = new ArrayList<>();
   public final Vector3f min = new Vector3f(Float.MAX_VALUE);
   public final Vector3f max = new Vector3f(-Float.MAX_VALUE);
   public final Identifier texture;
   public final Identifier glow;
   public boolean glows;
   private final Mesh.Coat[] own;
   private static final Map<Identifier, Mesh> CACHE = new HashMap<>();
   private static ResourceManager resources;
   public static final ResourceManagerReloadListener RELOAD = rm -> {
      resources = rm;
      CACHE.clear();
      Worn.clear();
   };

   public Mesh.Coat[] coats(ItemStack s) {
      Mesh.Coat[] c = this.whole(s);
      if (s.getItem() instanceof ArmorItem && Worn.stage(s) != 0) {
         c = (Mesh.Coat[])c.clone();

         for (int i = 0; i < c.length; i++) {
            c[i] = new Mesh.Coat(Worn.of(c[i].texture, s), c[i].colour);
         }

         return c;
      } else {
         return c;
      }
   }

   private Mesh.Coat[] whole(ItemStack s) {
      return s.getItem() instanceof Garment g && g.hasCustomColor(s)
         ? new Mesh.Coat[]{
            new Mesh.Coat(this.id.withPath("textures/dye/" + this.id.getPath() + ".png"), g.getColor(s)),
            new Mesh.Coat(this.id.withPath("textures/plain/" + this.id.getPath() + ".png"), 16777215)
         }
         : this.own;
   }

   private Mesh(Identifier id) {
      this.id = id;
      this.texture = id.withPath("textures/entity/" + id.getPath() + ".png");
      this.glow = id.withPath("textures/glow/" + id.getPath() + ".png");
      this.own = new Mesh.Coat[]{new Mesh.Coat(this.texture, 16777215)};
   }

   public Mesh.Bone bone(String name) {
      for (Mesh.Bone b : this.bones) {
         if (b.name.equals(name)) {
            return b;
         }
      }

      return null;
   }

   public static Mesh get(String id) {
      return get(id.indexOf(58) < 0 ? Core.rl(id) : Identifier.parse(id));
   }

   public static Mesh get(Identifier id) {
      return CACHE.computeIfAbsent(id, Mesh::load);
   }

   private static Mesh load(Identifier id) {
      Mesh m = new Mesh(id);
      if (resources == null) {
         return m;
      } else {
         Optional<Resource> res = resources.getResource(id.withPath("mesh/" + id.getPath() + ".json"));
         if (res.isEmpty()) {
            LogUtils.getLogger().warn("There is no mesh {}", id);
            return m;
         } else {
            try (InputStreamReader reader = new InputStreamReader(res.get().open(), StandardCharsets.UTF_8)) {
               JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
               if (root.has("grain")) {
                  List<String> blocks = new ArrayList<>();
                  root.getAsJsonArray("grain").forEach(b -> blocks.add(b.getAsString()));
                  Minecraft.getInstance().getTextureManager().register(m.texture, new Grain(m.texture, blocks));
               }

               for (JsonElement be : root.getAsJsonArray("bones")) {
                  JsonObject bo = be.getAsJsonObject();
                  Mesh.Bone bone = new Mesh.Bone(bo.get("name").getAsString(), vec(bo.getAsJsonArray("pivot")));

                  for (JsonElement ce : bo.getAsJsonArray("cubes")) {
                     m.cube(bone, ce.getAsJsonObject());
                  }

                  m.bones.add(bone);
               }
            } catch (Exception var13) {
               LogUtils.getLogger().error("Bad mesh {}", id, var13);
            }

            return m;
         }
      }
   }

   private static Vector3f vec(JsonArray a) {
      return new Vector3f(a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat());
   }

   private void cube(Mesh.Bone bone, JsonObject c) {
      Vector3f a = vec(c.getAsJsonArray("from"));
      Vector3f b = vec(c.getAsJsonArray("to"));
      Vector3f origin = vec(c.getAsJsonArray("origin"));
      Vector3f rot = vec(c.getAsJsonArray("rotation"));
      Quaternionf q = new Quaternionf().rotateZ((float)Math.toRadians(rot.z)).rotateY((float)Math.toRadians(rot.y)).rotateX((float)Math.toRadians(rot.x));
      JsonObject faces = c.getAsJsonObject("faces");
      int first = bone.quads.size();
      Vector3f lo = new Vector3f(Float.MAX_VALUE);
      Vector3f hi = new Vector3f(-Float.MAX_VALUE);

      for (String f : faces.keySet()) {
         JsonArray uv = faces.getAsJsonArray(f);
         Vector3f[] frame = frame(f, a, b);
         Vector3f p0 = frame[0];
         Vector3f U = frame[1];
         Vector3f V = frame[2];
         Vector3f n = new Vector3f(frame[3]);
         Vector3f[] pts = new Vector3f[]{new Vector3f(p0), new Vector3f(p0).add(U), new Vector3f(p0).add(U).add(V), new Vector3f(p0).add(V)};

         for (Vector3f p : pts) {
            p.sub(origin).rotate(q).add(origin);
            this.min.min(p);
            this.max.max(p);
            lo.min(p);
            hi.max(p);
         }

         n.rotate(q);
         float u1 = uv.get(0).getAsFloat();
         float v1 = uv.get(1).getAsFloat();
         float u2 = uv.get(2).getAsFloat();
         float v2 = uv.get(3).getAsFloat();
         this.glows = this.glows | uv.size() > 4;
         bone.quads.add(new Mesh.Quad(pts, new float[]{u1, v1, u2, v1, u2, v2, u1, v2}, n, uv.size() > 4));
      }

      if (bone.quads.size() > first) {
         bone.boxes
            .add(
               new Mesh.Box(first, bone.quads.size(), lo, hi, Math.max(0.1F, b.x - a.x) * Math.max(0.1F, b.y - a.y) * Math.max(0.1F, b.z - a.z), c.has("stays"))
            );
      }
   }

   private static Vector3f[] frame(String f, Vector3f a, Vector3f b) {
      float x = a.x;
      float y = a.y;
      float z = a.z;
      float X = b.x;
      float Y = b.y;
      float Z = b.z;

      return switch (f) {
         case "north" -> new Vector3f[]{
            new Vector3f(X, Y, z), new Vector3f(x - X, 0.0F, 0.0F), new Vector3f(0.0F, y - Y, 0.0F), new Vector3f(0.0F, 0.0F, -1.0F)
         };
         case "south" -> new Vector3f[]{
            new Vector3f(x, Y, Z), new Vector3f(X - x, 0.0F, 0.0F), new Vector3f(0.0F, y - Y, 0.0F), new Vector3f(0.0F, 0.0F, 1.0F)
         };
         case "west" -> new Vector3f[]{
            new Vector3f(x, Y, z), new Vector3f(0.0F, 0.0F, Z - z), new Vector3f(0.0F, y - Y, 0.0F), new Vector3f(-1.0F, 0.0F, 0.0F)
         };
         case "east" -> new Vector3f[]{new Vector3f(X, Y, Z), new Vector3f(0.0F, 0.0F, z - Z), new Vector3f(0.0F, y - Y, 0.0F), new Vector3f(1.0F, 0.0F, 0.0F)};
         case "up" -> new Vector3f[]{new Vector3f(x, Y, z), new Vector3f(X - x, 0.0F, 0.0F), new Vector3f(0.0F, 0.0F, Z - z), new Vector3f(0.0F, 1.0F, 0.0F)};
         default -> new Vector3f[]{new Vector3f(x, y, Z), new Vector3f(X - x, 0.0F, 0.0F), new Vector3f(0.0F, 0.0F, z - Z), new Vector3f(0.0F, -1.0F, 0.0F)};
      };
   }

   public void draw(Mesh.Bone bone, Matrix4f pre, boolean glow, PoseStack pose, VertexConsumer vc, int light, int overlay) {
      Matrix4f m = pose.last().pose();
      Matrix3f nm = pose.last().normal();
      Vector3f p = new Vector3f();
      Vector3f n = new Vector3f();
      Vector3f w = new Vector3f();
      Vector3f lit = glow ? Types.lit(null) : null;

      for (Mesh.Quad q : bone.quads) {
         if (!glow || q.glows) {
            n.set(q.normal);
            if (pre != null) {
               pre.transformDirection(n);
            }

            n.mul(nm).normalize();
            if (lit != null) {
               n.set(lit);
            }

            for (int i = 0; i < 4; i++) {
               p.set(q.pos[i]);
               if (pre != null) {
                  pre.transformPosition(p);
               }

               m.transformPosition(p.x / 16.0F, p.y / 16.0F, p.z / 16.0F, w);
               vc.addVertex(w.x, w.y, w.z, -1, q.uv[i * 2], q.uv[i * 2 + 1], overlay, light, n.x, n.y, n.z);
            }
         }
      }
   }

   public static final class Bone {
      public final String name;
      public final Vector3f pivot;
      public final List<Mesh.Quad> quads = new ArrayList<>();
      final List<Mesh.Box> boxes = new ArrayList<>();
      private final BitSet[] gone = new BitSet[3];

      Bone(String name, Vector3f pivot) {
         this.name = name;
         this.pivot = pivot;
      }

      BitSet gone(int stage) {
         return this.gone[stage] != null ? this.gone[stage] : (this.gone[stage] = Worn.gone(this, stage));
      }
   }

   record Box(int from, int to, Vector3f min, Vector3f max, float size, boolean stays) {
   }

   public record Coat(Identifier texture, int colour) {
      VertexConsumer in(MultiBufferSource buffers) {
         return Tint.of(buffers.getBuffer(RenderTypes.entityCutout(this.texture)), this.colour);
      }
   }

   public record Quad(Vector3f[] pos, float[] uv, Vector3f normal, boolean glows) {
   }
}
