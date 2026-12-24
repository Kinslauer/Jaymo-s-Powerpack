package com.jaymoskitchen.snow;

import com.mojang.brigadier.CommandDispatcher;
import java.nio.file.Path;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;

public final class Platform {
    private Platform() {
    }

    public static <T extends CustomPacketPayload> void registerC2S(CustomPacketPayload.Type<T> type, StreamCodec<RegistryFriendlyByteBuf, T> codec, BiConsumer<T, ServerPlayer> handler) {
        PayloadTypeRegistry.serverboundPlay().register(type, codec);
        ServerPlayNetworking.registerGlobalReceiver(type, (payload, context) -> handler.accept(payload, context.player()));
    }

    public static <T extends CustomPacketPayload> void registerS2C(CustomPacketPayload.Type<T> type, StreamCodec<RegistryFriendlyByteBuf, T> codec) {
        PayloadTypeRegistry.clientboundPlay().register(type, codec);
    }

    public static void send(ServerPlayer player, CustomPacketPayload payload) {
        ServerPlayNetworking.send((ServerPlayer)player, (CustomPacketPayload)payload);
    }

    public static void sendToTracking(Entity entity, CustomPacketPayload payload) {
        for (ServerPlayer p : PlayerLookup.tracking((Entity)entity)) {
            if (p == entity) continue;
            Platform.send(p, payload);
        }
    }

    public static void onServerTick(Consumer<MinecraftServer> handler) {
        ServerTickEvents.END_SERVER_TICK.register(handler::accept);
    }

    public static void onLevelTick(Consumer<ServerLevel> handler) {
        ServerTickEvents.END_LEVEL_TICK.register(handler::accept);
    }

    public static void onServerStopping(Consumer<MinecraftServer> handler) {
        ServerLifecycleEvents.SERVER_STOPPING.register(handler::accept);
    }

    public static void onChunkGenerated(BiConsumer<ServerLevel, LevelChunk> handler) {
        ServerChunkEvents.CHUNK_GENERATE.register(handler::accept);
    }

    public static void onCommands(Consumer<CommandDispatcher<CommandSourceStack>> handler) {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> handler.accept(dispatcher));
    }

    public static void allowDamage(AllowDamage handler) {
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> handler.allow(entity, source));
    }

    public static void afterDeath(Consumer<LivingEntity> handler) {
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> handler.accept(entity));
    }

    public static void afterRespawn(Consumer<ServerPlayer> handler) {
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> handler.accept(newPlayer));
    }

    public static void onStartTracking(BiConsumer<Entity, ServerPlayer> handler) {
        EntityTrackingEvents.START_TRACKING.register(handler::accept);
    }

    public static void onDisconnect(Consumer<ServerPlayer> handler) {
        ServerPlayConnectionEvents.DISCONNECT.register((listener, server) -> handler.accept(listener.getPlayer()));
    }

    public static void onUseBlock(UseBlock handler) {
        UseBlockCallback.EVENT.register(handler::use);
    }

    public static void onUseEntity(UseEntity handler) {
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> handler.use(player, level, hand, entity));
    }

    public static void onPunchBlock(PunchBlock handler) {
        AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> {
            if (level instanceof ServerLevel) {
                ServerLevel server = (ServerLevel)level;
                handler.punch(player, server, pos);
            }
            return InteractionResult.PASS;
        });
    }

    public static Path configDir() {
        return FabricLoader.getInstance().getConfigDir();
    }

    public static interface AllowDamage {
        public boolean allow(LivingEntity var1, DamageSource var2);
    }

    public static interface UseBlock {
        public InteractionResult use(Player var1, Level var2, InteractionHand var3, BlockHitResult var4);
    }

    public static interface UseEntity {
        public InteractionResult use(Player var1, Level var2, InteractionHand var3, Entity var4);
    }

    public static interface PunchBlock {
        public void punch(Player var1, ServerLevel var2, BlockPos var3);
    }
}

