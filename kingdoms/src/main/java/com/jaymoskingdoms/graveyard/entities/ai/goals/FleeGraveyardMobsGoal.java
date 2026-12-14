// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.entities.ai.goals;

import com.jaymoskingdoms.graveyard.entities.HostileGraveyardEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;

public class FleeGraveyardMobsGoal extends AvoidEntityGoal<HostileGraveyardEntity> {

    public FleeGraveyardMobsGoal(PathfinderMob mob, double slowSpeed, double fastSpeed) {
        super(mob, HostileGraveyardEntity.class, 10.0F, slowSpeed, fastSpeed);
    }
}
