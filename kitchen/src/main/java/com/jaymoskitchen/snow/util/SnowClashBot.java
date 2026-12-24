package com.jaymoskitchen.snow.util;

import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Position;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.golem.SnowGolem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import com.jaymoskitchen.snow.Compat;
import com.jaymoskitchen.snow.Platform;
import com.jaymoskitchen.snow.entity.BigSnowballEntity;
import com.jaymoskitchen.snow.item.SnowballChunkItem;
import com.jaymoskitchen.snow.util.SnowClash;

public final class SnowClashBot {
    private static final int THROW_EVERY_TICKS = 80;
    private static final double BOT_DISTANCE = 14.0;
    private static final List<Session> SESSIONS = new ArrayList<Session>();

    private SnowClashBot() {
    }

    public static void register() {
        Platform.onCommands(dispatcher -> {
            LiteralArgumentBuilder root = (LiteralArgumentBuilder)Commands.literal((String)"snowclash").requires((Predicate)Commands.hasPermission((PermissionCheck)Commands.LEVEL_GAMEMASTERS));
            for (String mode : new String[]{"start", "bot"}) {
                boolean throwing = mode.equals("bot");
                LiteralArgumentBuilder node = (LiteralArgumentBuilder)Commands.literal((String)mode).executes(ctx -> SnowClashBot.run((CommandSourceStack)ctx.getSource(), throwing, "normal"));
                for (String diff : new String[]{"easy", "normal", "hard"}) {
                    node.then(Commands.literal((String)diff).executes(ctx -> SnowClashBot.run((CommandSourceStack)ctx.getSource(), throwing, diff)));
                }
                root.then((ArgumentBuilder)node);
            }
            root.then(Commands.literal((String)"stop").executes(ctx -> {
                int n = SESSIONS.size();
                SnowClashBot.stopAll();
                ((CommandSourceStack)ctx.getSource()).sendSuccess(() -> Component.literal((String)("Removed " + n + " Clash Bot(s).")), false);
                return n;
            }));
            LiteralArgumentBuilder modeNode = (LiteralArgumentBuilder)Commands.literal((String)"mode").executes(ctx -> {
                ((CommandSourceStack)ctx.getSource()).sendSuccess(() -> Component.literal((String)("Clash mode: " + SnowClash.mode().name().toLowerCase())), false);
                return 1;
            });
            for (SnowClash.Mode m : SnowClash.Mode.values()) {
                String name = m.name().toLowerCase();
                modeNode.then(Commands.literal((String)name).executes(ctx -> {
                    SnowClash.setMode(m);
                    ((CommandSourceStack)ctx.getSource()).sendSuccess(() -> Component.literal((String)("Clash mode: " + name)), true);
                    return 1;
                }));
            }
            root.then((ArgumentBuilder)modeNode);
            dispatcher.register(root);
        });
        Platform.onServerTick(server -> SnowClashBot.tick());
    }

    private static int run(CommandSourceStack source, boolean throwing, String difficulty) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        ServerLevel world = source.getLevel();
        if (SnowClash.isClashing((Player)player)) {
            source.sendFailure((Component)Component.literal((String)"You're already in a clash!"));
            return 0;
        }
        switch (difficulty) {
            case "easy": {
                SnowClash.setBotDifficulty(12, 18, 0.25f);
                break;
            }
            case "hard": {
                SnowClash.setBotDifficulty(4, 7, 0.05f);
                break;
            }
            default: {
                SnowClash.setBotDifficulty(7, 12, 0.15f);
            }
        }
        SnowClashBot.stopFor(player);
        Vec3 look = player.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0.0, look.z);
        flat = flat.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : flat.normalize();
        double dist = throwing ? 14.0 : 8.0;
        Vec3 spot = player.position().add(flat.scale(dist));
        BlockPos top = world.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing((Position)spot));
        double y = Math.abs((double)top.getY() - player.getY()) <= 6.0 ? (double)top.getY() : player.getY();
        SnowGolem bot = (SnowGolem)EntityTypes.SNOW_GOLEM.create((Level)world, EntitySpawnReason.COMMAND);
        if (bot == null) {
            return 0;
        }
        bot.snapTo(spot.x, y, spot.z, 0.0f, 0.0f);
        bot.setNoAi(true);
        bot.setPersistenceRequired();
        bot.setCustomName((Component)Component.literal((String)"Clash Bot").withStyle(ChatFormatting.AQUA));
        bot.setCustomNameVisible(true);
        SnowClashBot.face(bot, player);
        world.addFreshEntity((Entity)bot);
        Session s = new Session();
        s.bot = bot;
        s.player = player;
        s.throwing = throwing;
        s.nextThrow = 40;
        SESSIONS.add(s);
        float size = SnowClashBot.ballSize(player);
        if (throwing) {
            source.sendSuccess(() -> Component.literal((String)("Clash Bot (" + difficulty + ") will throw a " + SnowClashBot.fmt(size) + " block ball every 4s. Throw your big ball into it! /snowclash stop to remove it.")).withStyle(ChatFormatting.AQUA), false);
        } else {
            SnowClashBot.startNow(world, player, bot, size);
        }
        return 1;
    }

    private static void startNow(ServerLevel world, ServerPlayer player, SnowGolem bot, float size) {
        Vec3 a = player.getEyePosition();
        Vec3 b = bot.getEyePosition();
        Vec3 dir = b.subtract(a).normalize();
        Vec3 mid = a.add(b).scale(0.5);
        double gap = 2.0;
        double speed = 0.35;
        BigSnowballEntity mine = new BigSnowballEntity((Level)world, 0.0, 0.0, 0.0);
        mine.setSize(size);
        mine.setOwner((Player)player);
        mine.setState(3);
        Vec3 pm = mid.subtract(dir.scale((double)(size / 2.0f) + gap));
        mine.setPos(pm.x, pm.y - (double)(size / 2.0f), pm.z);
        mine.setDeltaMovement(dir.scale(speed).add(0.0, 0.05, 0.0));
        BigSnowballEntity theirs = new BigSnowballEntity((Level)world, 0.0, 0.0, 0.0);
        theirs.setSize(size);
        theirs.setBotOwner((LivingEntity)bot);
        theirs.setState(3);
        Vec3 tm = mid.add(dir.scale((double)(size / 2.0f) + gap));
        theirs.setPos(tm.x, tm.y - (double)(size / 2.0f), tm.z);
        theirs.setDeltaMovement(dir.scale(-speed).add(0.0, 0.05, 0.0));
        world.addFreshEntity((Entity)mine);
        world.addFreshEntity((Entity)theirs);
    }

    private static float ballSize(ServerPlayer player) {
        float held = SnowballChunkItem.getSize(player.getMainHandItem());
        return SnowballChunkItem.isTwoHanded(player.getMainHandItem()) ? Compat.clamp(held, 1.0f, 10.0f) : 1.0f;
    }

    private static void tick() {
        for (Session s : new ArrayList<Session>(SESSIONS)) {
            if (s.bot.isRemoved() || !s.bot.isAlive() || s.player.isRemoved()) {
                if (!s.bot.isRemoved()) {
                    s.bot.discard();
                }
                SESSIONS.remove(s);
                continue;
            }
            if (s.bot.level() != s.player.level()) continue;
            SnowClashBot.face(s.bot, s.player);
            if (!s.throwing || SnowClash.isClashing((LivingEntity)s.bot) || SnowClash.isClashing((Player)s.player) || --s.nextThrow > 0) continue;
            s.nextThrow = 80;
            if (s.player.distanceToSqr((Entity)s.bot) > 1600.0 || s.player.isSpectator()) continue;
            BigSnowballEntity.spawnBotThrow((ServerLevel)s.bot.level(), (LivingEntity)s.bot, s.player.getBoundingBox().getCenter(), SnowClashBot.ballSize(s.player));
        }
    }

    private static void face(SnowGolem bot, ServerPlayer player) {
        double dx = player.getX() - bot.getX();
        double dz = player.getZ() - bot.getZ();
        float yaw = (float)(Mth.atan2((double)dz, (double)dx) * 57.29577951308232) - 90.0f;
        bot.setYRot(yaw);
        bot.setYHeadRot(yaw);
        bot.setYBodyRot(yaw);
    }

    private static void stopFor(ServerPlayer player) {
        for (Session s : new ArrayList<Session>(SESSIONS)) {
            if (s.player != player) continue;
            s.bot.discard();
            SESSIONS.remove(s);
        }
    }

    private static void stopAll() {
        for (Session s : SESSIONS) {
            s.bot.discard();
        }
        SESSIONS.clear();
    }

    private static String fmt(float f) {
        return f == (float)Math.round(f) ? String.valueOf(Math.round(f)) : String.format("%.1f", Float.valueOf(f));
    }

    private static final class Session {
        SnowGolem bot;
        ServerPlayer player;
        boolean throwing;
        int nextThrow;

        private Session() {
        }
    }
}

