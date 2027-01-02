package com.wope.armorrebalance.combat;

import com.wope.armorrebalance.core.Wire;
import com.wope.armorrebalance.core.client.Fighters;
import com.wope.armorrebalance.core.client.Marks;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

public final class Net {
   public static final int HOP = 0;
   public static final int SLIDE = 1;
   public static final int POWER = 2;
   public static final int GUARD = 3;
   public static final int BASH = 4;
   public static final int DODGE = 5;
   public static final int PARRY = 6;
   public static final int GATHER = 7;
   public static final int LETS_GO = 8;
   public static final int BROKEN = 9;
   public static final int DODGED = 10;
   public static final int STAGGER = 30;
   public static final int REEL = 31;
   public static final int BLOW = 100;

   private Net() {
   }

   public static void register(Wire wire) {
      wire.toServer(Net.Does.TYPE, Net.Does::write, Net.Does::read, (m, p) -> {
         if (p.isAlive() && !p.isSpectator()) {
            Fights.does(p, m.kind, m.x, m.z);
         }
      });
      wire.toServer(Net.Meets.TYPE, Net.Meets::write, Net.Meets::read, (m, p) -> {
         if (p.isAlive() && !p.isSpectator()) {
            Fights.meets(p, m.code, m.ids);
         }
      });
      wire.toClient(Net.Seen.TYPE, Net.Seen::write, Net.Seen::read, m -> Fighters.seen(m.who, m.kind, m.x, m.z));
      wire.toClient(Net.Struck.TYPE, Net.Struck::write, Net.Struck::read, m -> Marks.struck(m.who, m.amount, m.look));
   }

   public static void does(int kind, double x, double z) {
      Wire.server(new Net.Does(kind, (float)x, (float)z));
   }

   public static void meets(int code, int[] ids) {
      Wire.server(new Net.Meets(code, ids));
   }

   static void others(Entity who, int kind, double x, double z) {
      Wire.tracking(who, false, new Net.Seen(who.getId(), kind, (float)x, (float)z));
   }

   public static void all(Entity who, int kind, double x, double z) {
      Wire.tracking(who, true, new Net.Seen(who.getId(), kind, (float)x, (float)z));
   }

   static void struck(ServerPlayer to, LivingEntity who, float amount, int look) {
      Wire.send(to, new Net.Struck(who.getId(), amount, look));
   }

   record Does(int kind, float x, float z) implements CustomPacketPayload {
      public static final Type<Net.Does> TYPE = Wire.type("fight/does");

      public Type<Net.Does> type() {
         return TYPE;
      }

      void write(FriendlyByteBuf b) {
         b.writeVarInt(this.kind);
         b.writeFloat(this.x);
         b.writeFloat(this.z);
      }

      static Net.Does read(FriendlyByteBuf b) {
         return new Net.Does(b.readVarInt(), b.readFloat(), b.readFloat());
      }
   }

   record Meets(int code, int[] ids) implements CustomPacketPayload {
      public static final Type<Net.Meets> TYPE = Wire.type("fight/meets");

      public Type<Net.Meets> type() {
         return TYPE;
      }

      void write(FriendlyByteBuf b) {
         b.writeVarInt(this.code);
         b.writeVarIntArray(this.ids);
      }

      static Net.Meets read(FriendlyByteBuf b) {
         return new Net.Meets(b.readVarInt(), b.readVarIntArray(32));
      }
   }

   record Seen(int who, int kind, float x, float z) implements CustomPacketPayload {
      public static final Type<Net.Seen> TYPE = Wire.type("fight/seen");

      public Type<Net.Seen> type() {
         return TYPE;
      }

      void write(FriendlyByteBuf b) {
         b.writeVarInt(this.who);
         b.writeVarInt(this.kind);
         b.writeFloat(this.x);
         b.writeFloat(this.z);
      }

      static Net.Seen read(FriendlyByteBuf b) {
         return new Net.Seen(b.readVarInt(), b.readVarInt(), b.readFloat(), b.readFloat());
      }
   }

   record Struck(int who, float amount, int look) implements CustomPacketPayload {
      public static final Type<Net.Struck> TYPE = Wire.type("fight/struck");

      public Type<Net.Struck> type() {
         return TYPE;
      }

      void write(FriendlyByteBuf b) {
         b.writeVarInt(this.who);
         b.writeFloat(this.amount);
         b.writeByte(this.look);
      }

      static Net.Struck read(FriendlyByteBuf b) {
         return new Net.Struck(b.readVarInt(), b.readFloat(), b.readByte());
      }
   }
}
