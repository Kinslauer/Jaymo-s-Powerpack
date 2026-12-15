// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.mixin;

import com.jaymoskingdoms.graveyard.util.StaffRecipeLock;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(ResultSlot.class)
public abstract class CraftingResultSlotMixin extends Slot {
    protected CraftingResultSlotMixin(Container inventory, int index, int x, int y) {
        super(inventory, index, x, y);
    }

    @Override
    public boolean mayPickup(Player player) {
        return !StaffRecipeLock.blocksTake(player, this.container) && super.mayPickup(player);
    }
}
