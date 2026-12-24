package com.jaymoskitchen.snow.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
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

@Mixin(value={LivingEntity.class})
public class DeathDropMixin {
    @Inject(method={"createItemStackToDrop"}, at={@At(value="HEAD")}, cancellable=true)
    private void snow$deathDropAsSnowball(ItemStack stack, boolean randomly, boolean fromHand, CallbackInfoReturnable<ItemEntity> cir) {
        if (!randomly || stack.isEmpty() || !stack.is(ModItems.SNOWBALL_CHUNK)) {
            return;
        }
        if (!((Object)this instanceof ServerPlayer self) || !(self.level() instanceof ServerLevel world)) {
            return;
        }
        BigSnowballEntity.spawnDropped(world, (Player)self, SnowballChunkItem.getSize(stack), SnowballChunkItem.isPacked(stack), stack.getCount(), true);
        cir.setReturnValue(null);
    }
}

