package com.jaymoskitchen.snow.item;

import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import com.jaymoskitchen.snow.Compat;
import com.jaymoskitchen.snow.Platform;
import com.jaymoskitchen.snow.Snow;
import com.jaymoskitchen.snow.item.SnowballChunkItem;
import com.jaymoskitchen.snow.registry.ModItems;

public final class HeavyCarry {
    public static final float FROZEN_IN_PLACE_SIZE = 5.0f;
    private static final Identifier SPEED_ID = Snow.id("heavy_snowball_speed");
    private static final Identifier JUMP_ID = Snow.id("heavy_snowball_jump");
    private static final AttributeModifier NO_SPEED = new AttributeModifier(SPEED_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    private static final AttributeModifier NO_JUMP = new AttributeModifier(JUMP_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);

    private HeavyCarry() {
    }

    public static void register() {
        Platform.onServerTick(server -> {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                HeavyCarry.update(player, server.getTickCount());
            }
        });
    }

    private static void update(ServerPlayer player, int ticks) {
        if (SnowballChunkItem.isTwoHanded(player.getOffhandItem())) {
            ItemStack big = player.getOffhandItem();
            player.setItemInHand(InteractionHand.OFF_HAND, player.getMainHandItem());
            player.setItemInHand(InteractionHand.MAIN_HAND, big);
        }
        if (ticks % 5 != 0) {
            return;
        }
        boolean survival = !player.isCreative() && !player.isSpectator();
        boolean heavy = survival && HeavyCarry.carriesHeavyBall(player.getInventory());
        boolean carrying = survival && SnowballChunkItem.isTwoHanded(player.getMainHandItem());
        HeavyCarry.set(player, (Holder<Attribute>)Attributes.MOVEMENT_SPEED, NO_SPEED, heavy);
        if (survival && HeavyCarry.countSmallBalls(player.getInventory()) >= 16) {
            player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 15, 0, false, false, true));
        }
        HeavyCarry.set(player, (Holder<Attribute>)Attributes.JUMP_STRENGTH, NO_JUMP, heavy || carrying);
        if (heavy && ticks % 40 == 0) {
        }
    }

    private static int countSmallBalls(Inventory inventory) {
        int n = 0;
        for (int i = 0; i < inventory.getContainerSize(); ++i) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.is(ModItems.SNOWBALL_CHUNK) || SnowballChunkItem.isTwoHanded(stack)) continue;
            n += stack.getCount();
        }
        return n;
    }

    private static boolean carriesHeavyBall(Inventory inventory) {
        for (int i = 0; i < inventory.getContainerSize(); ++i) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.is(ModItems.SNOWBALL_CHUNK) || !(SnowballChunkItem.getSize(stack) >= 5.0f)) continue;
            return true;
        }
        return false;
    }

    private static void set(ServerPlayer player, Holder<Attribute> attribute, AttributeModifier modifier, boolean on) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        boolean has = instance.hasModifier(modifier.id());
        if (on && !has) {
            instance.addTransientModifier(modifier);
        } else if (!on && has) {
            instance.removeModifier(modifier.id());
        }
    }
}

