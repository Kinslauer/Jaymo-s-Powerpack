// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.util;

import com.jaymoskingdoms.graveyard.entities.SkeletonCreeper;
import net.minecraft.world.entity.monster.Creeper;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

public class CreeperExplosionAccessor {

    public static void explode(Creeper creeperEntity, CallbackInfo info) {
        if (creeperEntity instanceof SkeletonCreeper) {
            if (!creeperEntity.level().isClientSide()) {
                ((SkeletonCreeper) creeperEntity).explode();
                info.cancel();
            }

        }
    }
}
