// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.entities;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

public class CorruptedEvoker extends CorruptedVindicator {

    public CorruptedEvoker(EntityType<? extends CorruptedIllager> entityType, Level world) {
        super(entityType, world, "corrupted_evoker");
    }
}
