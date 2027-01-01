package com.wope.armorrebalance.world.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;
import java.util.function.Function;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class Motion {
   public final Map<String, String> parents = new LinkedHashMap<>();
   public final Map<String, Motion.Clip> clips = new HashMap<>();
   public final Map<String, Vector3f> rest = new HashMap<>();
   private final List<Motion.Sole> soles = new ArrayList<>();
   private final Set<String> flat = new HashSet<>();
   private static final Vector3f NONE = new Vector3f();

   public static Motion read(Reader r) {
      Motion m = new Motion();
      JsonObject o = JsonParser.parseReader(r).getAsJsonObject();

      for (Entry<String, JsonElement> e : o.getAsJsonObject("parents").entrySet()) {
         m.parents.put(e.getKey(), e.getValue().getAsString());
      }

      if (o.has("rest")) {
         for (Entry<String, JsonElement> e : o.getAsJsonObject("rest").entrySet()) {
            m.rest.put(e.getKey(), vec(e.getValue().getAsJsonArray()));
         }
      }

      if (o.has("soles")) {
         for (JsonElement e : o.getAsJsonArray("soles")) {
            m.soles.add(new Motion.Sole(e.getAsJsonArray().get(0).getAsString(), vec(e.getAsJsonArray().get(1).getAsJsonArray())));
         }
      }

      if (o.has("flat")) {
         for (JsonElement e : o.getAsJsonArray("flat")) {
            m.flat.add(e.getAsString());
         }
      }

      for (Entry<String, JsonElement> e : o.getAsJsonObject("clips").entrySet()) {
         JsonObject c = e.getValue().getAsJsonObject();
         Motion.Clip k = new Motion.Clip();
         k.name = e.getKey();
         k.length = c.get("length").getAsFloat();
         if (c.has("loop")) {
            k.loop = c.get("loop").getAsBoolean();
         }

         if (c.has("stride")) {
            k.stride = c.get("stride").getAsFloat();
         }

         if (c.has("air") && c.get("air").isJsonArray()) {
            k.air = 1.0F;
            k.off = c.getAsJsonArray("air").get(0).getAsFloat();
            k.down = c.getAsJsonArray("air").get(1).getAsFloat();
         } else if (c.has("air")) {
            k.air = c.get("air").getAsFloat();
         }

         if (c.has("in")) {
            k.in = c.get("in").getAsFloat();
         }

         if (c.has("out")) {
            k.out = c.get("out").getAsFloat();
         }

         keys(c, "rot", k.rot);
         keys(c, "pos", k.pos);
         keys(c, "size", k.size);
         if (c.has("trails")) {
            for (JsonElement t : c.getAsJsonArray("trails")) {
               JsonObject q = t.getAsJsonObject();
               k.trails
                  .add(
                     new Motion.Trail(
                        q.get("bone").getAsString(),
                        vec(q.getAsJsonArray("a")),
                        vec(q.getAsJsonArray("b")),
                        q.get("from").getAsFloat(),
                        q.get("to").getAsFloat(),
                        Integer.parseInt(q.get("colour").getAsString(), 16)
                     )
                  );
            }
         }

         m.clips.put(k.name, k);
      }

      return m;
   }

   private static Vector3f vec(JsonArray a) {
      return new Vector3f(a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat());
   }

   private static void keys(JsonObject c, String what, Map<String, Motion.Key[]> to) {
      if (c.has(what)) {
         for (Entry<String, JsonElement> e : c.getAsJsonObject(what).entrySet()) {
            JsonArray a = e.getValue().getAsJsonArray();
            Motion.Key[] k = new Motion.Key[a.size()];

            for (int i = 0; i < k.length; i++) {
               JsonArray q = a.get(i).getAsJsonArray();
               k[i] = new Motion.Key(
                  q.get(0).getAsFloat(),
                  q.get(1).getAsFloat(),
                  q.get(2).getAsFloat(),
                  q.get(3).getAsFloat(),
                  q.size() > 4 ? q.get(4).getAsString().charAt(0) : 's'
               );
            }

            to.put(e.getKey(), k);
         }
      }
   }

   private static float way(char how, float k) {
      return switch (how) {
         case 'b' -> {
            float q = k - 1.0F;
            yield 1.0F + 2.7F * q * q * q + 1.7F * q * q;
         }
         default -> k * k * (3.0F - 2.0F * k);
         case 'h' -> k < 1.0F ? 0.0F : 1.0F;
         case 'i' -> k * k * k;
         case 'l' -> k;
         case 'o' -> 1.0F - (1.0F - k) * (1.0F - k) * (1.0F - k);
      };
   }

   private static void at(Motion.Key[] keys, float t, float[] f, int from) {
      Motion.Key a = keys[0];
      Motion.Key b = a;

      for (Motion.Key k : keys) {
         b = k;
         if (k.t >= t) {
            break;
         }

         a = k;
      }

      float k = b.t <= a.t || t >= b.t ? 1.0F : (t <= a.t ? 0.0F : way(b.how, (t - a.t) / (b.t - a.t)));
      f[from] = a.x + (b.x - a.x) * k;
      f[from + 1] = a.y + (b.y - a.y) * k;
      f[from + 2] = a.z + (b.z - a.z) * k;
   }

   public Motion.Frame at(Motion.Clip c, float t) {
      Motion.Frame f = new Motion.Frame();
      if (c == null) {
         return f;
      } else {
         f.air = c.air;
         t = c.loop ? (t % c.length + c.length) % c.length : Math.max(0.0F, Math.min(c.length, t));
         if (c.off > -99.0F) {
            f.air = Math.max(0.0F, Math.min(1.0F, Math.min((t - c.off) / 2.0F + 0.5F, (c.down - t) / 2.0F + 0.5F)));
         }

         for (Entry<String, Motion.Key[]> e : c.rot.entrySet()) {
            at(e.getValue(), t, f.of(e.getKey()), 0);
         }

         for (Entry<String, Motion.Key[]> e : c.pos.entrySet()) {
            at(e.getValue(), t, f.of(e.getKey()), 3);
         }

         for (Entry<String, Motion.Key[]> e : c.size.entrySet()) {
            at(e.getValue(), t, f.of(e.getKey()), 6);
         }

         return f;
      }
   }

   private static Set<String> bones(Motion.Clip c) {
      Set<String> s = new HashSet<>(c.rot.keySet());
      s.addAll(c.pos.keySet());
      s.addAll(c.size.keySet());
      return s;
   }

   private static float smooth(float k) {
      k = Math.max(0.0F, Math.min(1.0F, k));
      return k * k * (3.0F - 2.0F * k);
   }

   public Motion.Frame live(float time, float walking, double far, String doing, float tick, String before, float beforeTick, float since) {
      return this.live(time, walking, far, null, 0.0F, doing, tick, before, beforeTick, since);
   }

   public Motion.Frame live(
      float time, float walking, double far, String over, float how, String doing, float tick, String before, float beforeTick, float since
   ) {
      Motion.Frame f = this.at(this.clips.get("idle"), time);
      Motion.Clip walk = this.clips.get("walk");
      if (walk != null && walking > 0.01F) {
         f.mix(this.at(walk, (float)(far / walk.stride * walk.length)), smooth(walking), bones(walk));
      }

      Motion.Clip stands = over == null ? null : this.clips.get(over);
      if (stands != null && how > 0.01F) {
         f.mix(this.at(stands, time), smooth(how), bones(stands));
      }

      Motion.Clip was = before == null ? null : this.clips.get(before);
      Motion.Clip is = doing == null ? null : this.clips.get(doing);
      if (was != null && since < was.out) {
         f.mix(this.at(was, beforeTick), 1.0F - smooth(since / was.out), bones(was));
      }

      if (is != null) {
         f.mix(this.at(is, tick), smooth(tick / is.in), bones(is));
      }

      return f;
   }

   public Map<String, Matrix4f> rig(Motion.Frame f, List<String> bones, Function<String, Vector3f> pivot) {
      Map<String, Matrix4f> out = new HashMap<>();

      for (String b : bones) {
         this.place(b, f, pivot, out);
      }

      float low = Float.MAX_VALUE;

      for (Motion.Sole q : this.soles) {
         if (out.get(q.bone) != null) {
            low = Math.min(low, out.get(q.bone).transformPosition(q.at, new Vector3f()).y);
         }
      }

      if (low != Float.MAX_VALUE && f.air < 1.0F) {
         for (Matrix4f m : out.values()) {
            m.m31(m.m31() - low * (1.0F - f.air));
         }
      }

      return out;
   }

   private Matrix4f place(String b, Motion.Frame f, Function<String, Vector3f> pivot, Map<String, Matrix4f> out) {
      Matrix4f is = out.get(b);
      if (is != null) {
         return is;
      } else {
         String on = this.parents.get(b);
         Matrix4f m = on != null && !on.isEmpty() ? new Matrix4f(this.place(on, f, pivot, out)) : new Matrix4f();
         float[] a = f.at.get(b);
         Vector3f p = pivot.apply(b);
         Vector3f r = this.rest.get(b);
         if (a == null && r != null) {
            a = Motion.Frame.REST;
         }

         if (r == null) {
            r = NONE;
         }

         if (a != null && p != null) {
            m.translate(p.x + a[3], p.y + a[4], p.z + a[5])
               .rotateZ((float)Math.toRadians(a[2] + r.z))
               .rotateY((float)Math.toRadians(a[1] + r.y))
               .rotateX((float)Math.toRadians(a[0] + r.x))
               .scale(a[6], a[7], a[8])
               .translate(-p.x, -p.y, -p.z);
         }

         if (p != null && this.flat.contains(b)) {
            level(m, p);
         }

         out.put(b, m);
         return m;
      }
   }

   private static void level(Matrix4f m, Vector3f p) {
      Vector3f up = m.transformDirection(new Vector3f(0.0F, 1.0F, 0.0F)).normalize();
      Vector3f ahead = m.transformDirection(new Vector3f(0.0F, 0.0F, -1.0F)).normalize();
      Vector3f at = m.transformPosition(p, new Vector3f());
      float k = smooth((up.y - 0.3F) / 0.45F) * 0.9F;
      if (!(k <= 0.0F) && !(ahead.x * ahead.x + ahead.z * ahead.z < 1.0E-4F)) {
         Quaternionf is = m.getUnnormalizedRotation(new Quaternionf());
         Quaternionf to = new Quaternionf().rotationY((float)Math.atan2(-ahead.x, -ahead.z));
         m.translation(at).rotate(is.slerp(to, k)).translate(-p.x, -p.y, -p.z);
      }
   }

   public static final class Clip {
      public String name;
      public float length = 20.0F;
      public float stride = 1.0F;
      public float in = 4.0F;
      public float out = 6.0F;
      public float air = 0.0F;
      public float off = -99.0F;
      public float down = 1.0E9F;
      public boolean loop;
      final Map<String, Motion.Key[]> rot = new HashMap<>();
      final Map<String, Motion.Key[]> pos = new HashMap<>();
      final Map<String, Motion.Key[]> size = new HashMap<>();
      public final List<Motion.Trail> trails = new ArrayList<>();
   }

   public static final class Frame {
      final Map<String, float[]> at = new HashMap<>();
      public float air;
      private static final float[] REST = new float[]{0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F};

      public float[] of(String bone) {
         return this.at.computeIfAbsent(bone, k -> (float[])REST.clone());
      }

      public Motion.Frame turn(String bone, float x, float y, float z) {
         float[] f = this.of(bone);
         f[0] += x;
         f[1] += y;
         f[2] += z;
         return this;
      }

      public Motion.Frame shift(String bone, float x, float y, float z) {
         float[] f = this.of(bone);
         f[3] += x;
         f[4] += y;
         f[5] += z;
         return this;
      }

      void mix(Motion.Frame o, float k, Set<String> only) {
         this.air = this.air + (o.air - this.air) * k;

         for (String b : only) {
            float[] f = this.of(b);
            float[] g = o.of(b);

            for (int i = 0; i < 9; i++) {
               f[i] += (g[i] - f[i]) * k;
            }
         }
      }
   }

   private record Key(float t, float x, float y, float z, char how) {
   }

   private record Sole(String bone, Vector3f at) {
   }

   public record Trail(String bone, Vector3f a, Vector3f b, float from, float to, int colour) {
   }
}
