// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.entities.ai.goals;

import com.jaymoskingdoms.graveyard.entities.GhoulEntity;
import com.jaymoskingdoms.graveyard.entities.animation.AnimationTable;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;

public class GhoulMeleeAttackGoal extends AbstractGraveyardMeleeGoal<GhoulEntity> {
    private static final int CONTACT_TIMER = 10 + AnimationTable.TRANSITION_TICKS;

    public GhoulMeleeAttackGoal(GhoulEntity mob, double speed, boolean pauseWhenMobIdle) {
        super(mob, speed, pauseWhenMobIdle, 14);
    }

    @Override
    public boolean canContinueToUse() {
        // A path ends at melee range. Keep ticking through contact even when navigation has stopped.
        LivingEntity target = mob.getTarget();
        return super.canContinueToUse() || canFinishAttack && target != null && target.isAlive()
                && EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(target);
    }

    @Override
    public void stop() {
        canFinishAttack = false;
        super.stop();
    }

    @Override
    protected void attack(LivingEntity target, double squaredDistance) {
        if (this.mob.isRaging()) {
            canFinishAttack = false;
            return;
        }

        double d = this.getSquaredMaxAttackDistance(target);

        if (squaredDistance <= d && this.cooldown <= 0 && this.mob.getAttackAnimTimer() <= GhoulEntity.ATTACK_ANIM_SYNC_TICKS - this.mob.ATTACK_ANIMATION_DURATION) {
            this.resetCooldown(20);
            this.mob.setAttackAnimTimer(GhoulEntity.ATTACK_ANIM_SYNC_TICKS);
            canFinishAttack = true;
        }

        if (canFinishAttack && mob.getAttackAnimTimer() == CONTACT_TIMER) {
            if (this.mob.distanceToSqr(target) <= d + 1.0D) {
                this.mob.doHurtTarget(getServerLevel(this.mob), target);
            }

            canFinishAttack = false;
        }
    }
}
