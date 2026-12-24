package com.jaymostinkering.mixin.item;

import com.jaymostinkering.neo.common.extensions.IItemExtension;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lets {@link IItemExtension} tools break blocks themselves */
@Mixin(ServerPlayerGameMode.class)
public abstract class ServerPlayerGameModeMixin {
  @Shadow @Final
  protected ServerPlayer player;

  /** At the same place as Fabric's before-break event but after it, so another mod can still protect the block */
  @Inject(method = "destroyBlock", order = 1500, cancellable = true,
    at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/Block;playerWillDestroy(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/entity/player/Player;)Lnet/minecraft/world/level/block/state/BlockState;"))
  private void jaymostinkering$onBlockStartBreak(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
    ItemStack stack = player.getMainHandItem();
    if (stack.getItem() instanceof IItemExtension extension && extension.onBlockStartBreak(stack, pos, player)) {
      cir.setReturnValue(false);
    }
  }
}
