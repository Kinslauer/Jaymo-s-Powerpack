package com.wope.armorrebalance.core.skill;

import com.wope.armorrebalance.core.Wire;
import com.wope.armorrebalance.core.skill.client.Shows;
import com.wope.armorrebalance.core.skill.client.SkillClient;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

public final class SkillNet {
   private static final double SEEN = 72.0;

   private SkillNet() {
   }

   public static void register(Wire wire) {
      wire.toServer(SkillNet.Use.TYPE, (m, b) -> {
         b.writeByte(m.slot);
         b.writeFloat(m.held);
         b.writeFloat(m.yaw);
         b.writeFloat(m.pitch);
      }, b -> new SkillNet.Use(b.readByte(), b.readFloat(), b.readFloat(), b.readFloat()), (m, p) -> Skills.use(p, m.slot, m.held, m.yaw, m.pitch));
      wire.toServer(SkillNet.Hold.TYPE, (m, b) -> {
         b.writeByte(m.slot);
         b.writeBoolean(m.on);
      }, b -> new SkillNet.Hold(b.readByte(), b.readBoolean()), (m, p) -> Skills.holds(p, m.slot, m.on));
      wire.toClient(SkillNet.State.TYPE, SkillNet.State::write, SkillNet.State::read, m -> SkillClient.state(m));
      wire.toClient(SkillNet.Acts.TYPE, (m, b) -> {
         b.writeVarInt(m.player);
         b.writeByte(m.act);
         b.writeBoolean(m.gathers);
      }, b -> new SkillNet.Acts(b.readVarInt(), b.readByte(), b.readBoolean()), m -> SkillClient.seen(m));
      wire.toClient(Fx.TYPE, Fx::write, Fx::read, m -> Shows.add(m));
   }

   static void state(ServerPlayer p) {
      if (p.connection != null) {
         int n = Skills.ALL.size();
         int[] left = new int[n];
         int[] again = new int[n];

         for (int i = 0; i < n; i++) {
            left[i] = Skills.left(p, Skills.ALL.get(i));
            again[i] = Skills.again(p, Skills.ALL.get(i));
         }

         Wire.send(p, new SkillNet.State(Skills.charge(p), left, again));
      }
   }

   static void acts(ServerPlayer p, int act, boolean self) {
      if (p.connection != null) {
         Wire.tracking(p, self, new SkillNet.Acts(p.getId(), act, false));
      }
   }

   static void gathers(ServerPlayer p, int act) {
      if (p.connection != null) {
         Wire.tracking(p, false, new SkillNet.Acts(p.getId(), act, true));
      }
   }

   static void near(ServerLevel l, Vec3 at, Entity whose, Fx m) {
      Wire.near(l, at, 72.0, m);
      if (whose instanceof ServerPlayer p && p.connection != null && p.level() == l && p.distanceToSqr(at) >= 5184.0) {
         Wire.send(p, m);
      }
   }

   public static void send(CustomPacketPayload m) {
      Wire.server(m);
   }

   public record Acts(int player, int act, boolean gathers) implements CustomPacketPayload {
      public static final Type<SkillNet.Acts> TYPE = Wire.type("skills/acts");

      public Type<SkillNet.Acts> type() {
         return TYPE;
      }
   }

   public record Hold(int slot, boolean on) implements CustomPacketPayload {
      public static final Type<SkillNet.Hold> TYPE = Wire.type("skills/hold");

      public Type<SkillNet.Hold> type() {
         return TYPE;
      }
   }

   public record State(float charge, int[] left, int[] again) implements CustomPacketPayload {
      public static final Type<SkillNet.State> TYPE = Wire.type("skills/state");

      public Type<SkillNet.State> type() {
         return TYPE;
      }

      void write(FriendlyByteBuf b) {
         b.writeFloat(this.charge);
         b.writeVarIntArray(this.left);
         b.writeVarIntArray(this.again);
      }

      static SkillNet.State read(FriendlyByteBuf b) {
         return new SkillNet.State(b.readFloat(), b.readVarIntArray(), b.readVarIntArray());
      }
   }

   public record Use(int slot, float held, float yaw, float pitch) implements CustomPacketPayload {
      public static final Type<SkillNet.Use> TYPE = Wire.type("skills/use");

      public Type<SkillNet.Use> type() {
         return TYPE;
      }
   }
}
