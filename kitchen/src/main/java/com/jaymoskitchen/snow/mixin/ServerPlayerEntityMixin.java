package com.jaymoskitchen.snow.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.jaymoskitchen.snow.entity.BigSnowballEntity;
import com.jaymoskitchen.snow.item.SnowballChunkItem;
import com.jaymoskitchen.snow.registry.ModItems;

@Mixin(value={ServerPlayer.class})
public class ServerPlayerEntityMixin {
    @Inject(method={"drop(Lnet/minecraft/world/item/ItemStack;ZLnet/minecraft/util/Prediction;)Lnet/minecraft/world/entity/item/ItemEntity;"}, at={@At(value="HEAD")}, cancellable=true)
    private void snow$dropAsSnowball(ItemStack stack, boolean fromHand, Prediction prediction, CallbackInfoReturnable<ItemEntity> cir) {
        ServerLevel serverLevel;
        boolean dropAtSelf = false;
        ServerPlayer self = (ServerPlayer)(Object)this;
        if (stack.isEmpty() || !stack.is(ModItems.SNOWBALL_CHUNK) || !((serverLevel = self.level()) instanceof ServerLevel)) {
            return;
        }
        ServerLevel world = serverLevel;
        BigSnowballEntity.spawnDropped(world, (Player)self, SnowballChunkItem.getSize(stack), SnowballChunkItem.isPacked(stack), stack.getCount(), dropAtSelf || !self.isAlive());
        stack.setCount(0);
        cir.setReturnValue(null);
    }
}

