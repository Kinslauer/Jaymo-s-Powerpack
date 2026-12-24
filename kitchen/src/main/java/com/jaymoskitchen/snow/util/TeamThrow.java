package com.jaymoskitchen.snow.util;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import com.jaymoskitchen.snow.Compat;
import com.jaymoskitchen.snow.Platform;
import com.jaymoskitchen.snow.entity.BigSnowballEntity;
import com.jaymoskitchen.snow.item.SnowballChunkItem;
import com.jaymoskitchen.snow.network.SnowNetworking;

public final class TeamThrow {
    private static final double HELPER_RANGE = 4.0;
    private static final int MAX_HELPERS = 3;
    private static final Map<UUID, List<UUID>> HELPERS = new HashMap<UUID, List<UUID>>();

    private TeamThrow() {
    }

    public static void register() {
        Platform.onUseEntity((player, world, hand, entity) -> {
            Player thrower;
            if (hand != InteractionHand.MAIN_HAND || !player.isShiftKeyDown() || !player.getMainHandItem().isEmpty()) {
                return InteractionResult.PASS;
            }
            if (!(entity instanceof Player) || !TeamThrow.lifting(thrower = (Player)entity)) {
                return InteractionResult.PASS;
            }
            if (world instanceof ServerLevel) {
                ServerLevel sw = (ServerLevel)world;
                List list = HELPERS.computeIfAbsent(thrower.getUUID(), u -> new ArrayList());
                if (!list.contains(player.getUUID()) && list.size() < 3) {
                    list.add(player.getUUID());
                    sw.sendParticles((ParticleOptions)ParticleTypes.CLOUD, thrower.getX(), thrower.getEyeY() + 0.8, thrower.getZ(), 10, 0.4, 0.2, 0.4, 0.02);
                    sw.playSound(null, thrower.getX(), thrower.getY(), thrower.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.8f, 0.6f);
                }
            }
            return InteractionResult.CONSUME;
        });
    }

    /** Whether {@code player} has a big ball up and could use a hand: one drawn back to throw, or Cryo's over their head. */
    private static boolean lifting(Player player) {
        return player.isUsingItem() && SnowballChunkItem.isTwoHanded(player.getMainHandItem()) || BigSnowballEntity.heldBy(player) != null;
    }

    /** How many lend {@code thrower} their arms now. */
    public static int helping(Player thrower) {
        List<UUID> list = HELPERS.get(thrower.getUUID());
        return list == null ? 0 : list.size();
    }

    public static int consumeHelpers(ServerLevel world, Player thrower) {
        List<UUID> list = HELPERS.remove(thrower.getUUID());
        if (list == null) {
            return 0;
        }
        int count = 0;
        for (UUID id : list) {
            ServerPlayer helper;
            Player player = world.getPlayerByUUID(id);
            if (!(player instanceof ServerPlayer) || !(helper = (ServerPlayer)player).isAlive() || !(helper.distanceToSqr((Entity)thrower) <= 16.0)) continue;
            ++count;
            for (boolean left : new boolean[]{true, false}) {
                SnowNetworking.ArmThrowS2C anim = new SnowNetworking.ArmThrowS2C(helper.getId(), left);
                Platform.send(helper, anim);
                Platform.sendToTracking((Entity)helper, anim);
            }
        }
        if (count > 0) {
            world.playSound(null, thrower.getX(), thrower.getY(), thrower.getZ(), SoundEvents.IRON_GOLEM_ATTACK, SoundSource.PLAYERS, 1.2f, 0.7f);
            world.sendParticles((ParticleOptions)ParticleTypes.CLOUD, thrower.getX(), thrower.getEyeY() + 1.0, thrower.getZ(), 20 * count, 0.8, 0.3, 0.8, 0.05);
        }
        return count;
    }
}

