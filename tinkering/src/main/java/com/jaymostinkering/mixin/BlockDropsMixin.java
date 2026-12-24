package com.jaymostinkering.mixin;

import com.jaymostinkering.neo.DropCapture;
import com.jaymostinkering.neo.common.NeoForge;
import com.jaymostinkering.neo.event.level.BlockDropsEvent;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Posts NeoForge's block drops event around the drops of a block broken by something (player or tool) */
@Mixin(Block.class)
public abstract class BlockDropsMixin {
  @WrapMethod(method = "dropResources(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/item/ItemStack;)V")
  private static void jaymostinkering$blockDropsEvent(BlockState state, Level level, BlockPos pos, @Nullable BlockEntity blockEntity, @Nullable Entity breaker, ItemStack tool, Operation<Void> original) {
    if (!(level instanceof ServerLevel serverLevel)) {
      original.call(state, level, pos, blockEntity, breaker, tool);
      return;
    }
    DropCapture.Frame frame = DropCapture.push(true);
    try {
      original.call(state, level, pos, blockEntity, breaker, tool);
    } finally {
      DropCapture.pop(frame);
    }
    BlockDropsEvent event = new BlockDropsEvent(serverLevel, pos, state, blockEntity, frame.items, breaker, tool);
    event.setDroppedExperience(frame.experience);
    NeoForge.EVENT_BUS.post(event);
    if (!event.isCanceled()) {
      for (ItemEntity item : event.getDrops()) {
        serverLevel.addFreshEntity(item);
      }
      int experience = event.getDroppedExperience();
      if (experience > 0 && serverLevel.getGameRules().get(GameRules.BLOCK_DROPS)) {
        ExperienceOrb.award(serverLevel, Vec3.atCenterOf(pos), experience);
      }
    }
  }

  /** Experience from a block break in progress is added once the drops event has had its say */
  @Inject(method = "popExperience", at = @At("HEAD"), cancellable = true)
  private void jaymostinkering$captureExperience(ServerLevel level, BlockPos pos, int amount, CallbackInfo ci) {
    if (DropCapture.captureExperience(amount)) {
      ci.cancel();
    }
  }
}
