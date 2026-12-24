package com.jaymoskitchen.snow;

import java.util.function.BiFunction;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.WeatherData;

public final class Compat {
    private Compat() {
    }

    public static <T extends BlockEntity> BlockEntityType<T> blockEntityType(BiFunction<BlockPos, BlockState, T> factory, Block ... blocks) {
        return FabricBlockEntityTypeBuilder.create(factory::apply, (Block[])blocks).build();
    }

    public static void actionBar(Player player, Component text) {
        player.sendOverlayMessage(text);
    }

    public static void syncVelocity(Entity entity) {
        entity.syncVelocity = true;
    }

    public static void clearHurtCooldown(LivingEntity entity) {
        entity.setInvulnerableTime(0);
    }

    public static void knockback(LivingEntity entity, double power, double x, double z, DamageSource source, float damage) {
        entity.knockback(power, x, z, source, damage);
    }

    public static void giveBack(Player player, ItemStack stack) {
        player.getInventory().placeItemBackInInventory(stack, Prediction.SERVER_ONLY);
    }

    public static void swing(LivingEntity entity) {
        entity.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
    }

    public static void setWeather(ServerLevel world, int clearTicks, int rainTicks, boolean raining, boolean thundering) {
        WeatherData weather = world.getWeatherData();
        weather.setClearWeatherTime(clearTicks);
        weather.setRainTime(rainTicks);
        weather.setThunderTime(rainTicks);
        weather.setRaining(raining);
        weather.setThundering(thundering);
    }

    public static ParticleOptions snowballCrumbs() {
        return ParticleTypes.ITEM_SNOWBALL;
    }

    public static Block concrete(DyeColor color) {
        return (Block)Blocks.CONCRETE.pick(color);
    }

    public static Block wool(DyeColor color) {
        return (Block)Blocks.WOOL.pick(color);
    }

    public static int clamp(int value, int min, int max) {
        return Math.min(Math.max(value, min), max);
    }

    public static long clamp(long value, long min, long max) {
        return Math.min(Math.max(value, min), max);
    }

    public static float clamp(float value, float min, float max) {
        return value < min ? min : Math.min(value, max);
    }

    public static double clamp(double value, double min, double max) {
        return value < min ? min : Math.min(value, max);
    }
}

