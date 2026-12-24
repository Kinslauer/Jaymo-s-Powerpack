package com.jaymoskitchen.snow.item;

import java.util.HashMap;
import java.util.UUID;
import java.util.Map;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.UseEffects;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import com.jaymoskitchen.snow.Compat;
import com.jaymoskitchen.snow.entity.BigSnowballEntity;
import com.jaymoskitchen.snow.network.SnowNetworking;
import com.jaymoskitchen.snow.registry.BlockSounds;
import com.jaymoskitchen.snow.registry.ModItems;

public class SnowballChunkItem
extends Item {
    public static final int FULL_CHARGE_TICKS = 20;
    public static final int MIN_CHARGE_TICKS = 5;
    public static final int SMALL_THROW_COOLDOWN = 4;
    public static final int AIM_FULL_TICKS = 12;
    public static final double TAP_POWER = 1.1;
    public static final double AIM_POWER = 1.6;
    public static BiConsumer<Player, Float> clientThrowHook = (player, aim) -> {};
    public static final float TWO_HANDED_SIZE = 1.0f;
    public static final float CRADLE_SIZE = 0.5f;

    public static int fullChargeTicks(float size) {
        return Math.min(60, 20 + Math.max(0, Math.round((size - 1.0f) * 5.0f)));
    }

    public static float aimAmount(int chargedTicks) {
        return Math.min(1.0f, (float)chargedTicks / 12.0f);
    }

    public SnowballChunkItem(Item.Properties settings) {
        super(settings);
    }

    public static boolean isTwoHanded(ItemStack stack) {
        return stack.is(ModItems.SNOWBALL_CHUNK) && SnowballChunkItem.getSize(stack) >= 1.0f;
    }

    public static boolean isCradled(ItemStack stack) {
        if (!stack.is(ModItems.SNOWBALL_CHUNK)) {
            return false;
        }
        float size = SnowballChunkItem.getSize(stack);
        return size >= 0.5f && size < 1.0f;
    }

    public static int slownessFor(float size) {
        if (size < 0.75f) {
            return -1;
        }
        if (size < 1.5f) {
            return 0;
        }
        if (size < 2.5f) {
            return 1;
        }
        if (size < 4.0f) {
            return 2;
        }
        if (size < 6.0f) {
            return 3;
        }
        if (size < 8.0f) {
            return 4;
        }
        return 5;
    }

    public static ItemStack create(float size) {
        return SnowballChunkItem.create(size, false);
    }

    public static ItemStack create(float size, boolean packed) {
        ItemStack stack = new ItemStack((ItemLike)ModItems.SNOWBALL_CHUNK);
        SnowballChunkItem.write(stack, size, packed);
        return stack;
    }

    public static boolean isPacked(ItemStack stack) {
        CustomModelData data = (CustomModelData)stack.get(DataComponents.CUSTOM_MODEL_DATA);
        Boolean b = data == null ? null : data.getBoolean(0);
        return b != null && b != false;
    }

    public static float getSize(ItemStack stack) {
        CustomModelData data = (CustomModelData)stack.get(DataComponents.CUSTOM_MODEL_DATA);
        Float f = data == null ? null : data.getFloat(0);
        return f == null ? 0.5f : f.floatValue();
    }

    public static void setSize(ItemStack stack, float size) {
        SnowballChunkItem.write(stack, size, SnowballChunkItem.isPacked(stack));
    }

    private static void write(ItemStack stack, float size, boolean packed) {
        stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of(Float.valueOf(size)), List.of(Boolean.valueOf(packed)), List.of(), List.of()));
        if (size < 1.0f) {
            stack.set(DataComponents.USE_EFFECTS, new UseEffects(true, false, 1.0f));
        } else {
            stack.remove(DataComponents.USE_EFFECTS);
        }
        if (packed) {
            stack.set(DataComponents.ITEM_NAME, Component.translatable((String)"item.jaymoskitchen.packed_snowball"));
        } else {
            stack.remove(DataComponents.ITEM_NAME);
        }
    }

    public ItemUseAnimation getUseAnimation(ItemStack stack) {
        return ItemUseAnimation.TRIDENT;
    }

    public int getUseDuration(ItemStack stack, LivingEntity user) {
        return 72000;
    }

    public InteractionResult useOn(UseOnContext ctx) {
        BlockState result;
        BlockPos clicked;
        Level world;
        Player player = ctx.getPlayer();
        ItemStack stack = ctx.getItemInHand();
        if (player == null || !player.isShiftKeyDown() || SnowballChunkItem.getSize(stack) >= 1.0f) {
            return InteractionResult.PASS;
        }
        BlockPos target = (world = ctx.getLevel()).getBlockState(clicked = ctx.getClickedPos()).is(Blocks.SNOW) ? clicked : clicked.relative(ctx.getClickedFace());
        BlockState state = world.getBlockState(target);
        if (state.is(Blocks.SNOW)) {
            int layers = (Integer)state.getValue((Property)SnowLayerBlock.LAYERS);
            result = layers >= 7 ? Blocks.SNOW_BLOCK.defaultBlockState() : (BlockState)state.setValue((Property)SnowLayerBlock.LAYERS, (Comparable)Integer.valueOf(layers + 1));
        } else if (state.canBeReplaced() && state.getFluidState().isEmpty() && Blocks.SNOW.defaultBlockState().canSurvive((LevelReader)world, target)) {
            result = Blocks.SNOW.defaultBlockState();
        } else {
            return InteractionResult.PASS;
        }
        if (world instanceof ServerLevel) {
            ServerLevel sw = (ServerLevel)world;
            sw.setBlockAndUpdate(target, result);
            stack.consume(1, (LivingEntity)player);
            sw.playSound(null, target, BlockSounds.SNOW_PLACE, SoundSource.BLOCKS, 1.0f, 1.0f);
            sw.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), (double)target.getX() + 0.5, (double)target.getY() + 0.5, (double)target.getZ() + 0.5, 6, 0.3, 0.2, 0.3, 0.05);
        }
        return InteractionResult.SUCCESS;
    }

    /** Which arm threw last in each player's barrage, so the next use swaps arms. */
    private static final Map<UUID, Boolean> BARRAGE_LEFT = new HashMap<>();

    /** A hand-sized ball in both hands starts the barrage in place of the charged throw. */
    public static boolean barrageReady(Player user) {
        ItemStack main = user.getMainHandItem();
        ItemStack off = user.getOffhandItem();
        return main.is(ModItems.SNOWBALL_CHUNK) && off.is(ModItems.SNOWBALL_CHUNK) && !SnowballChunkItem.isTwoHanded(main) && !SnowballChunkItem.isTwoHanded(off);
    }

    public InteractionResult use(Level world, Player user, InteractionHand hand) {
        ItemStack stack = user.getItemInHand(hand);
        if (SnowballChunkItem.getSize(stack) >= 1.0f && (hand != InteractionHand.MAIN_HAND || !user.getOffhandItem().isEmpty())) {
            return InteractionResult.FAIL;
        }
        if (!user.isShiftKeyDown() && SnowballChunkItem.barrageReady(user)) {
            // a ball in each hand: each use throws from the other arm, quick as the use repeats (held or tapped)
            if (user instanceof ServerPlayer sp) {
                boolean left = BARRAGE_LEFT.merge(sp.getUUID(), Boolean.TRUE, (was, x) -> !was);
                SnowNetworking.queueBarrage(sp, left);
            }
            return InteractionResult.SUCCESS;
        }
        if (user.isShiftKeyDown()) {
            if (world instanceof ServerLevel) {
                ServerLevel sw = (ServerLevel)world;
                BigSnowballEntity.spawnOnGround(sw, user, SnowballChunkItem.getSize(stack), SnowballChunkItem.isPacked(stack));
                stack.shrink(1);
            }
            return InteractionResult.SUCCESS;
        }
        user.startUsingItem(hand);
        return InteractionResult.CONSUME;
    }

    public boolean releaseUsing(ItemStack stack, Level world, LivingEntity user, int remainingUseTicks) {
        if (!(user instanceof Player)) {
            return false;
        }
        Player player = (Player)user;
        int charged = this.getUseDuration(stack, user) - remainingUseTicks;
        if (SnowballChunkItem.getSize(stack) < 1.0f) {
            float aim = SnowballChunkItem.aimAmount(charged);
            if (world instanceof ServerLevel) {
                ServerLevel sw = (ServerLevel)world;
                double power = 1.1 + 0.5 * (double)aim;
                BigSnowballEntity.spawnThrown(sw, player, SnowballChunkItem.getSize(stack), 1.0f, SnowballChunkItem.isPacked(stack), power);
                if (aim > 0.3f) {
                    Vec3 look = player.getLookAngle();
                    Vec3 hand = player.getEyePosition().add(look.scale(0.7)).add(0.0, -0.15, 0.0);
                    sw.playSound(null, hand.x, hand.y, hand.z, (SoundEvent)SoundEvents.TRIDENT_THROW.value(), SoundSource.PLAYERS, 0.12f + 0.18f * aim, 1.8f - 0.3f * aim + sw.getRandom().nextFloat() * 0.1f);
                    sw.sendParticles((ParticleOptions)ParticleTypes.SNOWFLAKE, hand.x, hand.y, hand.z, 1 + (int)(3.0f * aim), look.x * 0.2, look.y * 0.2, look.z * 0.2, 0.03);
                }
                player.getCooldowns().addCooldown(stack, 4);
                stack.consume(1, (LivingEntity)player);
                if (player instanceof ServerPlayer) {
                    ServerPlayer sp = (ServerPlayer)player;
                    SnowNetworking.sendToSelfAndTracking(sp, new SnowNetworking.SmallThrowS2C(sp.getId()));
                }
            } else {
                clientThrowHook.accept(player, Float.valueOf(aim));
            }
            return true;
        }
        if (charged < 5) {
            return false;
        }
        if (world instanceof ServerLevel) {
            ServerLevel sw = (ServerLevel)world;
            float charge = Math.min(1.0f, (float)charged / (float)SnowballChunkItem.fullChargeTicks(SnowballChunkItem.getSize(stack)));
            if (SnowballChunkItem.getSize(stack) >= 5.0f) {
                BigSnowballEntity.spawnBowled(sw, player, SnowballChunkItem.getSize(stack), charge, SnowballChunkItem.isPacked(stack));
            } else {
                BigSnowballEntity.spawnThrown(sw, player, SnowballChunkItem.getSize(stack), charge, SnowballChunkItem.isPacked(stack));
            }
            stack.shrink(1);
        }
        return true;
    }

    public void onUseTick(Level world, LivingEntity user, ItemStack stack, int remainingUseTicks) {
        ServerLevel sw;
        block9: {
            block8: {
                if (!(world instanceof ServerLevel)) break block8;
                sw = (ServerLevel)world;
                if (user instanceof Player) break block9;
            }
            return;
        }
        Player player = (Player)user;
        float size = SnowballChunkItem.getSize(stack);
        if (size < 1.0f) {
            if (this.getUseDuration(stack, user) - remainingUseTicks == 12) {
                sw.playSound(null, user.getX(), user.getEyeY(), user.getZ(), BlockSounds.POWDER_SNOW_STEP, SoundSource.PLAYERS, 0.4f, 1.7f);
                sw.sendParticles((ParticleOptions)ParticleTypes.SNOWFLAKE, user.getX(), user.getEyeY() + 0.5, user.getZ(), 3, 0.2, 0.15, 0.2, 0.01);
            }
            return;
        }
        int full = SnowballChunkItem.fullChargeTicks(size);
        int charged = this.getUseDuration(stack, user) - remainingUseTicks;
        if (charged > full) {
            return;
        }
        double x = user.getX();
        double y = user.getEyeY() + 0.4 + (double)(size / 2.0f);
        double z = user.getZ();
        float progress = (float)charged / (float)full;
        BlockParticleOption snow = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState());
        if (charged == full) {
            sw.sendParticles((ParticleOptions)snow, x, y, z, (int)(15.0f + size * 10.0f), (double)size * 0.5, (double)size * 0.5, (double)size * 0.5, 0.15);
            sw.sendParticles((ParticleOptions)ParticleTypes.SNOWFLAKE, x, y, z, (int)(8.0f + size * 6.0f), (double)size * 0.5, (double)size * 0.5, (double)size * 0.5, 0.06);
            sw.playSound(null, x, y, z, BlockSounds.POWDER_SNOW_BREAK, SoundSource.PLAYERS, 1.0f, 1.5f);
            return;
        }
        if (charged % 4 == 0) {
            sw.sendParticles((ParticleOptions)snow, x, y - (double)size * 0.3, z, 2 + (int)size, (double)size * 0.45, (double)size * 0.2, (double)size * 0.45, 0.03);
            sw.playSound(null, x, y, z, BlockSounds.SNOW_STEP, SoundSource.PLAYERS, 0.5f, 0.6f + 0.9f * progress);
        }
    }

    public void inventoryTick(ItemStack stack, ServerLevel world, Entity entity, @Nullable EquipmentSlot slot) {
        MobEffectInstance current;
        Player player;
        block7: {
            block6: {
                if (!(entity instanceof Player)) break block6;
                player = (Player)entity;
                if (world.getGameTime() % 10L == 0L) break block7;
            }
            return;
        }
        int amp = SnowballChunkItem.slownessFor(SnowballChunkItem.getSize(stack));
        if (amp < 0) {
            return;
        }
        if (slot == EquipmentSlot.MAINHAND && player.isUsingItem() && SnowballChunkItem.isTwoHanded(stack)) {
            ++amp;
        }
        if ((current = player.getEffect(MobEffects.SLOWNESS)) == null || current.getAmplifier() <= amp) {
            player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 15, amp, false, false, true));
        }
    }
}

