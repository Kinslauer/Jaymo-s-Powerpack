package com.jaymoskitchen.client.snow;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.function.BiConsumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import com.jaymoskitchen.snow.Compat;
import com.jaymoskitchen.snow.Snow;
import com.jaymoskitchen.client.snow.ClientCompat;
import com.jaymoskitchen.client.snow.ClientPlatform;
import com.jaymoskitchen.client.snow.FlashbackCompat;
import com.jaymoskitchen.client.snow.SnowAngelClient;
import com.jaymoskitchen.client.snow.SnowSteps;
import com.jaymoskitchen.client.snow.SnowmanPreview;
import com.jaymoskitchen.client.snow.SnowmanRideClient;
import com.jaymoskitchen.client.snow.StormClient;
import com.jaymoskitchen.client.snow.anim.SnowAnimations;
import com.jaymoskitchen.client.snow.clash.ClashClient;
import com.jaymoskitchen.client.snow.frost.EngulfClient;
import com.jaymoskitchen.client.snow.frost.FrostClient;
import com.jaymoskitchen.client.snow.frost.ScreenShake;
import com.jaymoskitchen.client.snow.frost.SnowHudOverlay;
import com.jaymoskitchen.client.snow.render.SnowballStyle;
import com.jaymoskitchen.snow.entity.BigSnowballEntity;
import com.jaymoskitchen.snow.entity.SnowmanEntity;
import com.jaymoskitchen.snow.event.SnowInteractHandler;
import com.jaymoskitchen.snow.item.SnowballChunkItem;
import com.jaymoskitchen.snow.network.SnowNetworking;

public class SnowClient {
    private static long lastClashShake = -1L;
    private static final int HOLD_REPEAT_TICKS = 4;
    private static BlockPos formPos;
    private static int formTicks;
    private static boolean formDone;
    private static int riderChargeTicks;

    private static void shiver(Minecraft client) {
        if (client.player != null && !client.player.isAlive()) {
            FrostClient.forget(client.player.getId());
        }
        if (client.player == null || client.isPaused() || client.player.tickCount % 6 != 0) {
            return;
        }
        FrostClient.Shown shown = FrostClient.shown(client.player.getId());
        float cold = Math.max(shown == null ? 0.0f : Math.min(1.0f, shown.body() / 6.0f), client.player.getPercentFrozen());
        if (cold >= 0.25f) {
            ScreenShake.shake(0.3f + 0.9f * cold, 140L);
        }
    }

    private static void vanillaSnowballTrail(Minecraft client) {
        if (client.level == null || client.isPaused()) {
            return;
        }
        for (Entity e : client.level.entitiesForRendering()) {
            if (!(e instanceof Snowball)) continue;
            Snowball ball = (Snowball)e;
            if (ball.tickCount < 3) continue;
            Vec3 v = ball.getDeltaMovement();
            for (int i = 0; i < 2; ++i) {
                double t = client.level.getRandom().nextDouble();
                client.level.addParticle((ParticleOptions)ParticleTypes.SNOWFLAKE, ball.getX() - v.x * t, ball.getY() + 0.125 - v.y * t, ball.getZ() - v.z * t, v.x * 0.05, 0.0, v.z * 0.05);
            }
        }
    }

    public static void init() {
        SnowAnimations.init();
        SnowmanPreview.register();
        SnowAngelClient.register();
        SnowInteractHandler.clientFormHook = pos -> {
            if (formPos == null) {
                formPos = pos;
                formTicks = 0;
                formDone = false;
                ClientPlatform.send(new SnowNetworking.FormSnowballC2S((BlockPos)pos, true));
            }
        };
        SnowmanEntity.clientJumpHook = rider -> rider == Minecraft.getInstance().player && Minecraft.getInstance().options.keyJump.isDown();
        ClientPlatform.onStartTick(client -> {
            if (client.player == null || !(client.player.getVehicle() instanceof SnowmanEntity) || ClientCompat.screen(client) != null) {
                if (riderChargeTicks >= 0 && client.player != null && client.player.getVehicle() instanceof SnowmanEntity) {
                    ClientPlatform.send(new SnowNetworking.SnowmanChargeC2S(false));
                }
                riderChargeTicks = -1;
                return;
            }
            boolean shot = false;
            while (client.options.keyAttack.consumeClick()) {
                shot = true;
            }
            if (shot) {
                ClientPlatform.send(new SnowNetworking.SnowmanShootC2S());
                Compat.swing((LivingEntity)client.player);
            }
            while (client.options.keyUse.consumeClick()) {
            }
            boolean holding = client.options.keyUse.isDown();
            if (holding && riderChargeTicks < 0) {
                riderChargeTicks = 0;
                ClientPlatform.send(new SnowNetworking.SnowmanChargeC2S(true));
            } else if (holding) {
                ++riderChargeTicks;
            } else if (riderChargeTicks >= 0) {
                riderChargeTicks = -1;
                ClientPlatform.send(new SnowNetworking.SnowmanChargeC2S(false));
            }
        });
        ClientPlatform.onEndTick(client -> {
            SnowClient.tickForming(client);
            ClashClient.tick(client);
            StormClient.tick(client);
            SnowmanRideClient.tick(client);
            SnowClient.vanillaSnowballTrail(client);
            SnowSteps.tick(client);
            SnowClient.shiver(client);
        });
        ClientPlatform.receive(SnowNetworking.ClashS2C.ID, payload -> ClashClient.update(payload));
        ClientPlatform.receive(SnowNetworking.ClashAnimS2C.ID, payload -> SnowAnimations.setClashing(payload.entityId(), payload.on()));
        ClientPlatform.receive(SnowNetworking.EngulfS2C.ID, payload -> EngulfClient.set(payload.entityId(), payload.on(), payload.ballId(), payload.local()));
        ClientPlatform.receive(SnowNetworking.ShakeS2C.ID, payload -> ScreenShake.shake(payload.degrees(), payload.millis()));
        BigSnowballEntity.clientClashHook = ball -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.level == null) {
                return;
            }
            long t = mc.level.getGameTime();
            if (t == lastClashShake) {
                return;
            }
            lastClashShake = t;
            double d = mc.player.getEyePosition().distanceTo(ball.position());
            float near = (float)Math.max(0.0, 1.0 - d / 48.0);
            if (near <= 0.0f) {
                return;
            }
            ScreenShake.shake((4.5f + ball.getSize() * 0.5f) * near, 650L);
        };
        ClientPlatform.receive(SnowNetworking.ScoopAnimS2C.ID, payload -> SnowAnimations.setScooping(payload.entityId(), payload.on()));
        ClientPlatform.receive(SnowNetworking.FrostS2C.ID, payload -> {
            FrostClient.Frost before = FrostClient.get(payload.entityId());
            FrostClient.set(payload.entityId(), payload.stacks(), payload.face(), payload.trapped());
            if (Minecraft.getInstance().player != null && payload.entityId() == Minecraft.getInstance().player.getId()) {
                if (payload.trapped() && !before.trapped()) {
                    ScreenShake.shake(3.5f, 500L);
                } else if (payload.stacks() - before.stacks() >= 2) {
                    ScreenShake.shake(2.2f, 350L);
                } else if (payload.face() > before.face()) {
                    ScreenShake.shake(1.4f + (float)payload.face() * 0.2f, 260L);
                } else if (payload.stacks() > before.stacks()) {
                    ScreenShake.shake(0.5f, 150L);
                }
            }
        });
        ClientPlatform.onDisconnect(() -> {
            FrostClient.clear();
            ClashClient.reset();
            SnowAnimations.clearClashing();
            SnowHudOverlay.reset();
            StormClient.reset();
            SnowSteps.clear();
        });
        ClientPlatform.receive(SnowNetworking.ArmThrowS2C.ID, payload -> {
            Entity patt0$temp;
            if (Minecraft.getInstance().level != null && (patt0$temp = Minecraft.getInstance().level.getEntity(payload.entityId())) instanceof Avatar) {
                Avatar player = (Avatar)patt0$temp;
                if (player == Minecraft.getInstance().player && SnowAnimations.consumeOwnEcho(payload.left() ? 0 : 1)) {
                    return;
                }
                SnowAnimations.playQuickThrow(player, payload.left());
            }
        });
        ClientPlatform.receive(SnowNetworking.SmallThrowS2C.ID, payload -> {
            Entity patt0$temp;
            if (Minecraft.getInstance().level != null && (patt0$temp = Minecraft.getInstance().level.getEntity(payload.entityId())) instanceof Avatar) {
                Avatar player = (Avatar)patt0$temp;
                if (player == Minecraft.getInstance().player && SnowAnimations.consumeOwnEcho(2)) {
                    return;
                }
                SnowAnimations.playSmallThrow(player);
            }
        });
        ClientPlatform.receive(SnowNetworking.CarryAnimS2C.ID, payload -> {
            Entity patt0$temp;
            if (Minecraft.getInstance().level != null && (patt0$temp = Minecraft.getInstance().level.getEntity(payload.entityId())) instanceof Avatar) {
                Avatar player = (Avatar)patt0$temp;
                SnowAnimations.playCarry(player, payload.lift());
            }
        });
        SnowballChunkItem.clientThrowHook = (player, aim) -> {
            if (player instanceof Avatar) {
                Player p = player;
                SnowAnimations.markOwnThrow(2);
                SnowAnimations.playSmallThrow((Avatar)p);
            }
        };
    }

    private static void tickForming(Minecraft client) {
        if (SnowClient.formPos == null) {
            return;
        }
        LocalPlayer player = client.player;
        boolean stillHolding = player != null && client.level != null && client.options.keyUse.isDown() && player.isShiftKeyDown()
            && player.getMainHandItem().isEmpty() && client.hitResult instanceof BlockHitResult hit
            && hit.getType() == HitResult.Type.BLOCK
            && Math.abs(hit.getBlockPos().getX() - SnowClient.formPos.getX()) <= 1
            && Math.abs(hit.getBlockPos().getZ() - SnowClient.formPos.getZ()) <= 1
            && Math.abs(hit.getBlockPos().getY() - SnowClient.formPos.getY()) <= 1;
        if (!stillHolding) {
            if (player != null) {
                ClientPlatform.send(new SnowNetworking.FormSnowballC2S(SnowClient.formPos, false));
            }
            SnowClient.formPos = null;
            return;
        }
        if (SnowClient.formDone) {
            return;
        }
        if (++SnowClient.formTicks >= 24) {
            SnowClient.formDone = true;
        }
    }

    private static float chargeProgress(Minecraft client) {
        if (formPos != null && formTicks > 4) {
            return Math.min(1.0f, (float)formTicks / 24.0f);
        }
        if (riderChargeTicks >= 0) {
            return Math.min(1.0f, (float)riderChargeTicks / 50.0f);
        }
        LocalPlayer player = client.player;
        if (player == null || !player.isUsingItem()) {
            return -1.0f;
        }
        ItemStack stack = player.getUseItem();
        if (!SnowballChunkItem.isTwoHanded(stack)) {
            return -1.0f;
        }
        return Math.min(1.0f, (float)player.getTicksUsingItem() / (float)SnowballChunkItem.fullChargeTicks(SnowballChunkItem.getSize(stack)));
    }

    public static void renderChargeBar(GuiGraphicsExtractor ctx, DeltaTracker tick) {
        Minecraft client = Minecraft.getInstance();
        if (ClientCompat.hudHidden(client) || ClashClient.isActive() || FlashbackCompat.inReplay()) {
            return;
        }
        float p = SnowClient.chargeProgress(client);
        if (p < 0.0f) {
            return;
        }
        int cx = ctx.guiWidth() / 2;
        int y = ctx.guiHeight() / 2 + 9;
        int w = 24;
        int filled = Math.round((float)w * p);
        int color = p >= 1.0f ? -1 : -7347201;
        ctx.fill(cx - w / 2 - 1, y - 1, cx + w / 2 + 1, y + 2, Integer.MIN_VALUE);
        ctx.fill(cx - w / 2, y, cx - w / 2 + filled, y + 1, color);
    }

    static {
        riderChargeTicks = -1;
    }
}

