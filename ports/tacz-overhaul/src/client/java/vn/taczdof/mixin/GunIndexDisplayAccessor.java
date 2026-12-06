package vn.taczdof.mixin;

import com.tacz.guns.client.resource.index.ClientGunIndex;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The display a gun uses when its item names none (TaCZ: Refabricated keeps it private). */
@Mixin(value = ClientGunIndex.class, remap = false)
public interface GunIndexDisplayAccessor {
   @Accessor(value = "displayId", remap = false)
   Identifier taczoverhaul$displayId();
}
