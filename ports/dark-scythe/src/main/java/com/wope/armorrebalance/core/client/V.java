package com.wope.armorrebalance.core.client;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class V {
   private V() {
   }

   static Vec3 back(Quaternionf q, Vec3 v) {
      Vector3f o = q.transformInverse(new Vector3f((float)v.x, (float)v.y, (float)v.z));
      return new Vec3(o.x, o.y, o.z);
   }

   static Quaternionf upright(float yaw) {
      return new Quaternionf().rotateY((float)Math.toRadians(180.0F - yaw));
   }

   static Vec3 ahead(float yaw) {
      double a = Math.toRadians(yaw);
      return new Vec3(-Math.sin(a), 0.0, Math.cos(a));
   }

   static float yaw(Vec3 v) {
      return (float)Math.toDegrees(Math.atan2(-v.x, v.z));
   }

   static float smooth(double t) {
      t = Math.max(0.0, Math.min(1.0, t));
      return (float)(t * t * (3.0 - 2.0 * t));
   }

   static float clamp(double v, double a, double b) {
      return (float)Math.max(a, Math.min(b, v));
   }

   static float mix(float t, float a, float b) {
      return a + (b - a) * t;
   }

   static float wrap(float a) {
      while (a > Math.PI) {
         a -= (float) (Math.PI * 2);
      }

      while (a < -Math.PI) {
         a += (float) (Math.PI * 2);
      }

      return a;
   }

   static Vector3f log(Quaternionf q) {
      float w = q.w;
      float x = q.x;
      float y = q.y;
      float z = q.z;
      if (w < 0.0F) {
         w = -w;
         x = -x;
         y = -y;
         z = -z;
      }

      float s = (float)Math.sqrt(x * x + y * y + z * z);
      return s < 1.0E-6 ? new Vector3f() : new Vector3f(x, y, z).mul(2.0F * (float)Math.atan2(s, w) / s);
   }

   static Quaternionf exp(Vector3f v) {
      float a = v.length();
      return a < 1.0E-6 ? new Quaternionf() : new Quaternionf().rotationAxis(a, v.x / a, v.y / a, v.z / a);
   }

   static Quaternionf blade(Vector3f d, Vector3f e) {
      Vector3f y = new Vector3f(d).normalize();
      Vector3f x = new Vector3f(e).sub(new Vector3f(y).mul(y.dot(e)));
      if (x.lengthSquared() < 1.0E-5) {
         x.set(1.0F, 0.0F, 0.0F).sub(new Vector3f(y).mul(y.x));
      }

      if (x.lengthSquared() < 1.0E-5) {
         x.set(0.0F, 0.0F, 1.0F);
      }

      x.normalize();
      return new Quaternionf().setFromNormalized(new Matrix3f(x, y, new Vector3f(x).cross(y))).normalize();
   }

   static Quaternionf mirror(Quaternionf q) {
      return new Quaternionf(q.x, -q.y, -q.z, q.w);
   }
}
