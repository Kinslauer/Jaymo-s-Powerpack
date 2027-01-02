package com.wope.armorrebalance.core.skill;

import com.wope.armorrebalance.core.Wire;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

public record Fx(int kind, Look look, float size, float more, int life, int owner, Vec3 a, Vec3 b) implements CustomPacketPayload {
   public static final Type<Fx> TYPE = Wire.type("skills/fx");
   public static final int RING = 0;
   public static final int BURST = 1;
   public static final int FLASH = 2;
   public static final int BEAM = 3;
   public static final int SLASH = 4;
   public static final int PILLAR = 5;
   public static final int MARK = 6;
   public static final int SMOKE = 7;
   public static final int QUAKE = 8;
   public static final int LINE = 9;
   public static final int SHAKE = 10;
   public static final int CONE = 11;
   public static final int GATHER = 12;
   public static final int SPIN = 13;
   public static final int OWN = 64;
   private static final Look NONE = new Look(0, 0, 0, 0);

   public Type<Fx> type() {
      return TYPE;
   }

   private static void say(ServerLevel l, int kind, Look look, double size, double more, int life, Entity owner, Vec3 a, Vec3 b) {
      SkillNet.near(l, a, owner, new Fx(kind, look, (float)size, (float)more, life, owner == null ? -1 : owner.getId(), a, b));
   }

   public static void ring(ServerLevel l, Look k, Vec3 at, double r) {
      say(l, 0, k, r, 0.0, 12, null, at, Vec3.ZERO);
   }

   public static void burst(ServerLevel l, Look k, Vec3 at, int n, double speed) {
      say(l, 1, k, n, speed, 0, null, at, Vec3.ZERO);
   }

   public static void flash(ServerLevel l, Look k, Vec3 at, double r) {
      say(l, 2, k, r, 0.0, 7, null, at, Vec3.ZERO);
   }

   public static void beam(ServerLevel l, Look k, Vec3 a, Vec3 b, double wide, int life) {
      say(l, 3, k, wide, 0.0, life, null, a, b);
   }

   public static void slash(ServerLevel l, Look k, Vec3 at, Vec3 way, double r, double roll, double arc) {
      say(l, 4, k, r, roll + 1000L * Math.round(arc), 7, null, at, way);
   }

   public static void pillar(ServerLevel l, Look k, Vec3 at, double r, double high, int life) {
      say(l, 5, k, r, high, life, null, at, Vec3.ZERO);
   }

   public static void mark(ServerLevel l, Look k, Vec3 at, double r, int life) {
      say(l, 6, k, r, 0.0, life, null, at, Vec3.ZERO);
   }

   public static void smoke(ServerLevel l, Look k, Vec3 at, double r, int n, int life) {
      say(l, 7, k, r, n, life, null, at, Vec3.ZERO);
   }

   public static void quake(ServerLevel l, Look k, Vec3 at, double r) {
      say(l, 8, k, r, 0.0, 0, null, at, Vec3.ZERO);
   }

   public static void quake(ServerLevel l, Look k, Vec3 at, double r, Vec3 way, double degrees) {
      say(l, 8, k, r, degrees, 0, null, at, way);
   }

   public static void line(ServerLevel l, Look k, Vec3 a, Vec3 b) {
      say(l, 9, k, 0.0, 0.0, 0, null, a, b);
   }

   public static void shake(ServerLevel l, Vec3 at, double r, double strong) {
      say(l, 10, NONE, r, strong, 0, null, at, Vec3.ZERO);
   }

   public static void cone(ServerLevel l, Look k, Vec3 at, Vec3 way, int n, double speed, double degrees) {
      say(l, 11, k, n, speed, (int)degrees, null, at, way);
   }

   public static void gather(ServerLevel l, Look k, Vec3 at, double r, int n) {
      say(l, 12, k, r, n, 0, null, at, Vec3.ZERO);
   }

   public static void spin(ServerLevel l, Look k, Entity who, double r, int life) {
      say(l, 13, k, r, 0.0, life, who, who.position(), Vec3.ZERO);
   }

   public static void own(ServerLevel l, int n, Look k, Entity owner, double size, double more, int life, Vec3 a, Vec3 b) {
      say(l, 64 + n, k, size, more, life, owner, a, b);
   }

   private static void put(FriendlyByteBuf b, Vec3 v) {
      b.writeDouble(v.x);
      b.writeDouble(v.y);
      b.writeDouble(v.z);
   }

   private static Vec3 get(FriendlyByteBuf b) {
      return new Vec3(b.readDouble(), b.readDouble(), b.readDouble());
   }

   void write(FriendlyByteBuf o) {
      o.writeVarInt(this.kind);
      o.writeInt(this.look.main());
      o.writeInt(this.look.light());
      o.writeInt(this.look.dark());
      o.writeByte(this.look.bits());
      o.writeFloat(this.size);
      o.writeFloat(this.more);
      o.writeVarInt(this.life);
      o.writeInt(this.owner);
      put(o, this.a);
      put(o, this.b);
   }

   static Fx read(FriendlyByteBuf i) {
      return new Fx(
         i.readVarInt(),
         new Look(i.readInt(), i.readInt(), i.readInt(), i.readByte()),
         i.readFloat(),
         i.readFloat(),
         i.readVarInt(),
         i.readInt(),
         get(i),
         get(i)
      );
   }
}
