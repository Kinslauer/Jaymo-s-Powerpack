package com.jaymoskitchen.snow.network;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.joml.Quaternionfc;
import com.jaymoskitchen.snow.Compat;
import com.jaymoskitchen.snow.Platform;
import com.jaymoskitchen.snow.Snow;
import com.jaymoskitchen.snow.SnowHooks;
import com.jaymoskitchen.snow.entity.BigSnowballEntity;
import com.jaymoskitchen.snow.entity.SnowmanEntity;
import com.jaymoskitchen.snow.event.SnowInteractHandler;
import com.jaymoskitchen.snow.item.SnowballChunkItem;
import com.jaymoskitchen.snow.util.SnowClash;

public final class SnowNetworking {
    public static final int ARM_COOLDOWN_TICKS = 4;
    public static final int BARRAGE_WINDUP_TICKS = 3;
    private static final List<PendingThrow> PENDING_THROWS = new ArrayList<PendingThrow>();
    private static final Map<UUID, long[]> LAST_THROW = new HashMap<UUID, long[]>();
    private static final Map<UUID, Long> LAST_FORM = new HashMap<UUID, Long>();

    public static void sendToSelfAndTracking(ServerPlayer player, CustomPacketPayload payload) {
        Platform.send(player, payload);
        Platform.sendToTracking((Entity)player, payload);
    }

    private SnowNetworking() {
    }

    /**
     * One arm of the barrage: a hand-sized ball leaves that arm a moment after it swings. Fired by using a snowball while
     * the other hand holds one too (no keys of its own), alternating arms; each arm throws at most every 4 ticks.
     */
    public static void queueBarrage(ServerPlayer player, boolean left) {
        if (!(player.level() instanceof ServerLevel world) || player.isSpectator() || !player.isAlive()) {
            return;
        }
        if (SnowballChunkItem.isTwoHanded(player.getMainHandItem())) {
            return;
        }
        long now = world.getGameTime();
        long[] last = LAST_THROW.computeIfAbsent(player.getUUID(), id -> new long[2]);
        int arm = left ? 0 : 1;
        if (now - last[arm] < (long)ARM_COOLDOWN_TICKS) {
            return;
        }
        last[arm] = now;
        PENDING_THROWS.add(new PendingThrow(player.getUUID(), left, now + (long)BARRAGE_WINDUP_TICKS, 0.0f));
        SnowNetworking.sendToSelfAndTracking(player, new ArmThrowS2C(player.getId(), left));
    }

    /** Both of {@code player}'s arms swing over, for everyone who sees them. */
    public static void throwBothArms(ServerPlayer player) {
        SnowNetworking.sendToSelfAndTracking(player, new ArmThrowS2C(player.getId(), true));
        SnowNetworking.sendToSelfAndTracking(player, new ArmThrowS2C(player.getId(), false));
    }

    /** That arm swings and a ball of {@code size} made of nothing leaves it a moment after ({@link SnowHooks#conjureThrow}). */
    public static void queueConjured(ServerPlayer player, boolean left, float size) {
        PENDING_THROWS.add(new PendingThrow(player.getUUID(), left, player.level().getGameTime() + BARRAGE_WINDUP_TICKS, size));
        SnowNetworking.sendToSelfAndTracking(player, new ArmThrowS2C(player.getId(), left));
    }

    public static void register() {
        Platform.registerS2C(ArmThrowS2C.ID, ArmThrowS2C.CODEC);
        Platform.registerS2C(SmallThrowS2C.ID, SmallThrowS2C.CODEC);
        Platform.registerS2C(CarryAnimS2C.ID, CarryAnimS2C.CODEC);
        Platform.registerS2C(FrostS2C.ID, FrostS2C.CODEC);
        Platform.registerS2C(ClashS2C.ID, ClashS2C.CODEC);
        Platform.registerS2C(ClashAnimS2C.ID, ClashAnimS2C.CODEC);
        Platform.registerS2C(ScoopAnimS2C.ID, ScoopAnimS2C.CODEC);
        Platform.registerS2C(AngelS2C.ID, AngelS2C.CODEC);
        Platform.registerS2C(AngelFlapS2C.ID, AngelFlapS2C.CODEC);
        Platform.registerS2C(EngulfS2C.ID, EngulfS2C.CODEC);
        Platform.registerS2C(ShakeS2C.ID, ShakeS2C.CODEC);
        Platform.registerC2S(ClashPressC2S.ID, ClashPressC2S.CODEC, (payload, player) -> SnowClash.press((LivingEntity)player, payload.dir()));
        Platform.registerC2S(FormSnowballC2S.ID, FormSnowballC2S.CODEC, (payload, player) -> {
            ServerLevel world;
            block6: {
                block5: {
                    ServerLevel patt0$temp = player.level();
                    if (!(patt0$temp instanceof ServerLevel)) break block5;
                    world = patt0$temp;
                    if (!player.isSpectator()) break block6;
                }
                return;
            }
            if (!payload.start()) {
                SnowInteractHandler.stopForming(player);
                return;
            }
            long now = world.getGameTime();
            Long last = LAST_FORM.get(player.getUUID());
            if (last != null && now - last < 2L) {
                return;
            }
            LAST_FORM.put(player.getUUID(), now);
            SnowInteractHandler.startForming(world, player, payload.pos());
        });
        Platform.registerC2S(SnowmanShootC2S.ID, SnowmanShootC2S.CODEC, (payload, player) -> {
            Entity patt0$temp = player.getVehicle();
            if (patt0$temp instanceof SnowmanEntity) {
                SnowmanEntity snowman = (SnowmanEntity)patt0$temp;
                snowman.riderShoot((Player)player);
                Compat.swing((LivingEntity)player);
            }
        });
        Platform.registerC2S(SnowmanChargeC2S.ID, SnowmanChargeC2S.CODEC, (payload, player) -> {
            Entity patt0$temp = player.getVehicle();
            if (patt0$temp instanceof SnowmanEntity) {
                SnowmanEntity snowman = (SnowmanEntity)patt0$temp;
                snowman.riderCharge((Player)player, payload.start());
            }
        });
        Platform.onServerTick(server -> {
            if (PENDING_THROWS.isEmpty()) {
                return;
            }
            Iterator<PendingThrow> it = PENDING_THROWS.iterator();
            while (it.hasNext()) {
                ServerLevel patt0$temp;
                PendingThrow t = it.next();
                ServerPlayer player = server.getPlayerList().getPlayer(t.player());
                if (player == null || !player.isAlive() || !((patt0$temp = player.level()) instanceof ServerLevel)) {
                    it.remove();
                    continue;
                }
                ServerLevel world = patt0$temp;
                if (world.getGameTime() < t.fireAt()) continue;
                it.remove();
                if (player.isSpectator() || SnowballChunkItem.isTwoHanded(player.getMainHandItem())) continue;
                if (t.conjured() > 0.0f) {
                    BigSnowballEntity.conjuredThrow(world, player, t.left(), t.conjured());
                } else {
                    BigSnowballEntity.barrageThrow(world, (Player)player, t.left());
                }
            }
        });
    }

    public record ArmThrowS2C(int entityId, boolean left) implements CustomPacketPayload
    {
        public static final CustomPacketPayload.Type<ArmThrowS2C> ID = new CustomPacketPayload.Type(Snow.id("arm_throw"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ArmThrowS2C> CODEC = StreamCodec.composite((StreamCodec)ByteBufCodecs.VAR_INT, ArmThrowS2C::entityId, (StreamCodec)ByteBufCodecs.BOOL, ArmThrowS2C::left, ArmThrowS2C::new);

        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    public record SmallThrowS2C(int entityId) implements CustomPacketPayload
    {
        public static final CustomPacketPayload.Type<SmallThrowS2C> ID = new CustomPacketPayload.Type(Snow.id("small_throw"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SmallThrowS2C> CODEC = ByteBufCodecs.VAR_INT.<RegistryFriendlyByteBuf>cast().map(SmallThrowS2C::new, SmallThrowS2C::entityId);

        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    public record CarryAnimS2C(int entityId, boolean lift) implements CustomPacketPayload
    {
        public static final CustomPacketPayload.Type<CarryAnimS2C> ID = new CustomPacketPayload.Type(Snow.id("carry_anim"));
        public static final StreamCodec<RegistryFriendlyByteBuf, CarryAnimS2C> CODEC = StreamCodec.composite((StreamCodec)ByteBufCodecs.VAR_INT, CarryAnimS2C::entityId, (StreamCodec)ByteBufCodecs.BOOL, CarryAnimS2C::lift, CarryAnimS2C::new);

        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    public record FrostS2C(int entityId, int stacks, int face, boolean trapped) implements CustomPacketPayload
    {
        public static final CustomPacketPayload.Type<FrostS2C> ID = new CustomPacketPayload.Type(Snow.id("snow_frost"));
        public static final StreamCodec<RegistryFriendlyByteBuf, FrostS2C> CODEC = StreamCodec.composite((StreamCodec)ByteBufCodecs.VAR_INT, FrostS2C::entityId, (StreamCodec)ByteBufCodecs.VAR_INT, FrostS2C::stacks, (StreamCodec)ByteBufCodecs.VAR_INT, FrostS2C::face, (StreamCodec)ByteBufCodecs.BOOL, FrostS2C::trapped, FrostS2C::new);

        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    public record ClashS2C(boolean active, int prompt, int push, int totalTicks, int needed, int ticksLeft, int result) implements CustomPacketPayload
    {
        public static final int RESULT_NONE = 0;
        public static final int RESULT_WON = 1;
        public static final int RESULT_LOST = 2;
        public static final int RESULT_TIE = 3;
        public static final CustomPacketPayload.Type<ClashS2C> ID = new CustomPacketPayload.Type(Snow.id("snow_clash"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ClashS2C> CODEC = StreamCodec.composite((StreamCodec)ByteBufCodecs.BOOL, ClashS2C::active, (StreamCodec)ByteBufCodecs.VAR_INT, ClashS2C::prompt, (StreamCodec)ByteBufCodecs.VAR_INT, ClashS2C::push, (StreamCodec)ByteBufCodecs.VAR_INT, ClashS2C::totalTicks, (StreamCodec)ByteBufCodecs.VAR_INT, ClashS2C::needed, (StreamCodec)ByteBufCodecs.VAR_INT, ClashS2C::ticksLeft, (StreamCodec)ByteBufCodecs.VAR_INT, ClashS2C::result, ClashS2C::new);

        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    public record ClashAnimS2C(int entityId, boolean on) implements CustomPacketPayload
    {
        public static final CustomPacketPayload.Type<ClashAnimS2C> ID = new CustomPacketPayload.Type(Snow.id("clash_anim"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ClashAnimS2C> CODEC = StreamCodec.composite((StreamCodec)ByteBufCodecs.VAR_INT, ClashAnimS2C::entityId, (StreamCodec)ByteBufCodecs.BOOL, ClashAnimS2C::on, ClashAnimS2C::new);

        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    public record ScoopAnimS2C(int entityId, boolean on) implements CustomPacketPayload
    {
        public static final CustomPacketPayload.Type<ScoopAnimS2C> ID = new CustomPacketPayload.Type(Snow.id("scoop_anim"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ScoopAnimS2C> CODEC = StreamCodec.composite((StreamCodec)ByteBufCodecs.VAR_INT, ScoopAnimS2C::entityId, (StreamCodec)ByteBufCodecs.BOOL, ScoopAnimS2C::on, ScoopAnimS2C::new);

        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    public record AngelS2C(int entityId, boolean on, float yaw) implements CustomPacketPayload
    {
        public static final CustomPacketPayload.Type<AngelS2C> ID = new CustomPacketPayload.Type(Snow.id("snow_angel"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AngelS2C> CODEC = StreamCodec.composite((StreamCodec)ByteBufCodecs.VAR_INT, AngelS2C::entityId, (StreamCodec)ByteBufCodecs.BOOL, AngelS2C::on, (StreamCodec)ByteBufCodecs.FLOAT, AngelS2C::yaw, AngelS2C::new);

        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    public record AngelFlapS2C(int entityId, boolean up, float arms, float legs) implements CustomPacketPayload
    {
        public static final CustomPacketPayload.Type<AngelFlapS2C> ID = new CustomPacketPayload.Type(Snow.id("snow_angel_flap"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AngelFlapS2C> CODEC = StreamCodec.composite((StreamCodec)ByteBufCodecs.VAR_INT, AngelFlapS2C::entityId, (StreamCodec)ByteBufCodecs.BOOL, AngelFlapS2C::up, (StreamCodec)ByteBufCodecs.FLOAT, AngelFlapS2C::arms, (StreamCodec)ByteBufCodecs.FLOAT, AngelFlapS2C::legs, AngelFlapS2C::new);

        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    public record EngulfS2C(int entityId, boolean on, int ballId, Quaternionfc local) implements CustomPacketPayload
    {
        public static final CustomPacketPayload.Type<EngulfS2C> ID = new CustomPacketPayload.Type(Snow.id("snow_engulf"));
        public static final StreamCodec<RegistryFriendlyByteBuf, EngulfS2C> CODEC = StreamCodec.composite((StreamCodec)ByteBufCodecs.VAR_INT, EngulfS2C::entityId, (StreamCodec)ByteBufCodecs.BOOL, EngulfS2C::on, (StreamCodec)ByteBufCodecs.VAR_INT, EngulfS2C::ballId, (StreamCodec)ByteBufCodecs.QUATERNIONF, EngulfS2C::local, EngulfS2C::new);

        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    public record ShakeS2C(float degrees, int millis) implements CustomPacketPayload
    {
        public static final CustomPacketPayload.Type<ShakeS2C> ID = new CustomPacketPayload.Type(Snow.id("snow_shake"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ShakeS2C> CODEC = StreamCodec.composite((StreamCodec)ByteBufCodecs.FLOAT, ShakeS2C::degrees, (StreamCodec)ByteBufCodecs.VAR_INT, ShakeS2C::millis, ShakeS2C::new);

        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    public record ClashPressC2S(int dir) implements CustomPacketPayload
    {
        public static final CustomPacketPayload.Type<ClashPressC2S> ID = new CustomPacketPayload.Type(Snow.id("clash_press"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ClashPressC2S> CODEC = ByteBufCodecs.VAR_INT.<RegistryFriendlyByteBuf>cast().map(ClashPressC2S::new, ClashPressC2S::dir);

        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    public record FormSnowballC2S(BlockPos pos, boolean start) implements CustomPacketPayload
    {
        public static final CustomPacketPayload.Type<FormSnowballC2S> ID = new CustomPacketPayload.Type(Snow.id("form_snowball"));
        public static final StreamCodec<RegistryFriendlyByteBuf, FormSnowballC2S> CODEC = StreamCodec.composite((StreamCodec)BlockPos.STREAM_CODEC, FormSnowballC2S::pos, (StreamCodec)ByteBufCodecs.BOOL, FormSnowballC2S::start, FormSnowballC2S::new);

        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    public record SnowmanShootC2S() implements CustomPacketPayload
    {
        public static final CustomPacketPayload.Type<SnowmanShootC2S> ID = new CustomPacketPayload.Type(Snow.id("snowman_shoot"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SnowmanShootC2S> CODEC = StreamCodec.unit(new SnowmanShootC2S());

        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    public record SnowmanChargeC2S(boolean start) implements CustomPacketPayload
    {
        public static final CustomPacketPayload.Type<SnowmanChargeC2S> ID = new CustomPacketPayload.Type(Snow.id("snowman_charge"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SnowmanChargeC2S> CODEC = ByteBufCodecs.BOOL.<RegistryFriendlyByteBuf>cast().map(SnowmanChargeC2S::new, SnowmanChargeC2S::start);

        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    private record PendingThrow(UUID player, boolean left, long fireAt, float conjured) {
    }
}

