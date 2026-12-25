package com.jaymoskitchen.snow.mixin;

import net.minecraft.world.entity.player.Inventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.jaymoskitchen.snow.item.SnowballChunkItem;

@Mixin(value={Inventory.class})
public class PlayerInventoryMixin {
    @Inject(method={"setSelectedSlot"}, at={@At(value="HEAD")}, cancellable=true)
    private void snow$lockSlotWhileCarrying(int slot, CallbackInfo ci) {
        Inventory self = (Inventory)(Object)this;
        if (slot != self.getSelectedSlot() && SnowballChunkItem.isTwoHanded(self.getSelectedItem())) {
            ci.cancel();
        }
    }
}

