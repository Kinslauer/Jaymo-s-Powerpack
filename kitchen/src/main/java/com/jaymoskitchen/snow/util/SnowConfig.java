package com.jaymoskitchen.snow.util;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.util.Properties;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import com.jaymoskitchen.snow.Platform;
import com.jaymoskitchen.snow.Snow;
import com.jaymoskitchen.snow.util.SnowAvalanche;
import com.jaymoskitchen.snow.util.SnowStorm;

public final class SnowConfig {
    private static final Path FILE = Platform.configDir().resolve("snow-wars.properties");
    private static boolean blockBreaking = true;
    private static boolean pileUp = true;
    private static boolean thickSnow = true;
    private static int maxSnowDepth = 0;

    private SnowConfig() {
    }

    public static boolean blockBreaking() {
        return blockBreaking;
    }

    public static boolean pileUp() {
        return pileUp;
    }

    public static boolean thickSnow() {
        return thickSnow;
    }

    public static int maxSnowDepth() {
        return maxSnowDepth;
    }

    public static void register() {
        SnowConfig.load();
        Platform.onCommands(dispatcher -> dispatcher.register((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)Commands.literal((String)"snowwars").requires((Predicate)Commands.hasPermission((PermissionCheck)Commands.LEVEL_GAMEMASTERS))).then(SnowConfig.toggle("blockbreaking", "Packed snowballs breaking blocks", SnowConfig::blockBreaking, v -> {
            blockBreaking = v;
        }))).then(SnowConfig.toggle("pileup", "Snow piling up while it snows", SnowConfig::pileUp, v -> {
            pileUp = v;
        }))).then(SnowConfig.toggle("thicksnow", "Deep snow in newly generated chunks", SnowConfig::thickSnow, v -> {
            thickSnow = v;
        }))).then(((LiteralArgumentBuilder)Commands.literal((String)"snowdepth").executes(ctx -> {
            ((CommandSourceStack)ctx.getSource()).sendSuccess(SnowConfig::depthStatus, false);
            return maxSnowDepth;
        })).then(Commands.argument((String)"blocks", (ArgumentType)IntegerArgumentType.integer((int)0, (int)256)).executes(ctx -> {
            maxSnowDepth = IntegerArgumentType.getInteger((CommandContext)ctx, (String)"blocks");
            SnowConfig.save();
            ((CommandSourceStack)ctx.getSource()).sendSuccess(SnowConfig::depthStatus, true);
            return maxSnowDepth;
        })))).then(Commands.literal((String)"avalanche").executes(ctx -> SnowConfig.avalanche((CommandSourceStack)ctx.getSource())))).then(((LiteralArgumentBuilder)Commands.literal((String)"storm").then(((LiteralArgumentBuilder)Commands.literal((String)"start").executes(ctx -> SnowConfig.storm((CommandSourceStack)ctx.getSource(), 5))).then(Commands.argument((String)"minutes", (ArgumentType)IntegerArgumentType.integer((int)1, (int)120)).executes(ctx -> SnowConfig.storm((CommandSourceStack)ctx.getSource(), IntegerArgumentType.getInteger((CommandContext)ctx, (String)"minutes")))))).then(Commands.literal((String)"stop").executes(ctx -> {
            SnowStorm.setStorm(((CommandSourceStack)ctx.getSource()).getLevel(), false, 0);
            ((CommandSourceStack)ctx.getSource()).sendSuccess(() -> Component.literal((String)"The snowstorm is over.").withStyle(ChatFormatting.GRAY), true);
            return 1;
        })))));
    }

    private static int avalanche(CommandSourceStack source) {
        Vec3 at = source.getPosition();
        Vec3 dir = new Vec3(1.0, 0.0, 0.0);
        if (source.getEntity() != null) {
            Entity e = source.getEntity();
            dir = e.getLookAngle();
            HitResult hit = e.pick(120.0, 0.0f, false);
            if (hit.getType() != HitResult.Type.MISS) {
                at = hit.getLocation();
            }
        }
        SnowAvalanche.force(source.getLevel(), at, dir);
        source.sendSuccess(() -> Component.literal((String)"Avalanche started!").withStyle(ChatFormatting.AQUA), true);
        return 1;
    }

    private static int storm(CommandSourceStack source, int minutes) {
        SnowStorm.setStorm(source.getLevel(), true, minutes);
        source.sendSuccess(() -> Component.literal((String)("A snowstorm is rolling in! (" + minutes + " min)")).withStyle(ChatFormatting.AQUA), true);
        return 1;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> toggle(String name, String label, BooleanSupplier get, Consumer<Boolean> set) {
        return (LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)Commands.literal((String)name).executes(ctx -> {
            ((CommandSourceStack)ctx.getSource()).sendSuccess(() -> SnowConfig.status(label, get.getAsBoolean()), false);
            return get.getAsBoolean() ? 1 : 0;
        })).then(Commands.literal((String)"on").executes(ctx -> {
            set.accept(true);
            SnowConfig.save();
            ((CommandSourceStack)ctx.getSource()).sendSuccess(() -> SnowConfig.status(label, true), true);
            return 1;
        }))).then(Commands.literal((String)"off").executes(ctx -> {
            set.accept(false);
            SnowConfig.save();
            ((CommandSourceStack)ctx.getSource()).sendSuccess(() -> SnowConfig.status(label, false), true);
            return 1;
        }));
    }

    private static Component status(String label, boolean on) {
        return Component.literal((String)(label + ": " + (on ? "ON" : "OFF"))).withStyle(on ? ChatFormatting.AQUA : ChatFormatting.GRAY);
    }

    private static Component depthStatus() {
        return Component.literal((String)("Snow can pile up " + (String)(maxSnowDepth <= 0 ? "with no limit" : "to " + maxSnowDepth + " blocks deep"))).withStyle(ChatFormatting.AQUA);
    }

    private static void load() {
        if (!Files.exists(FILE, new LinkOption[0])) {
            SnowConfig.save();
            return;
        }
        Properties p = new Properties();
        try (BufferedReader r = Files.newBufferedReader(FILE);){
            p.load(r);
            blockBreaking = Boolean.parseBoolean(p.getProperty("blockBreaking", "true"));
            pileUp = Boolean.parseBoolean(p.getProperty("pileUp", "true"));
            thickSnow = Boolean.parseBoolean(p.getProperty("thickSnow", "true"));
            maxSnowDepth = Math.max(0, Integer.parseInt(p.getProperty("maxSnowDepth", "0").trim()));
        }
        catch (IOException | NumberFormatException e) {
            Snow.LOGGER.warn("Couldn't read {}", FILE, e);
        }
    }

    private static void save() {
        Properties p = new Properties();
        p.setProperty("blockBreaking", String.valueOf(blockBreaking));
        p.setProperty("pileUp", String.valueOf(pileUp));
        p.setProperty("thickSnow", String.valueOf(thickSnow));
        p.setProperty("maxSnowDepth", String.valueOf(maxSnowDepth));
        try (BufferedWriter w = Files.newBufferedWriter(FILE, new OpenOption[0]);){
            p.store(w, "Snownanigans settings. See /snowwars in game.");
        }
        catch (IOException e) {
            Snow.LOGGER.warn("Couldn't save {}", FILE, e);
        }
    }
}

