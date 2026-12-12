package com.AdamNew.dynamicwaters.mixin;

import com.AdamNew.dynamicwaters.Config;
import com.AdamNew.dynamicwaters.HydrologyManager;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public class LivingEntityMixin {
    // The river flow last looked up for this mob, and the block it was looked up in. getRiverFlow is costly and every
    // mob at sea is in water, so a mob reuses its flow for up to 3 ticks while it stays in the same block (x, y and z:
    // the flow depends on the height too). Players still look it up every tick.
    @Unique
    private Vec3 dynamicwaters$flow = Vec3.ZERO;
    @Unique
    private boolean dynamicwaters$flowKnown;
    @Unique
    private int dynamicwaters$flowX;
    @Unique
    private int dynamicwaters$flowY;
    @Unique
    private int dynamicwaters$flowZ;

    @Inject(method = "tick", at = @At("TAIL"))
    private void dynamicwaters$pushMobsInRiver(CallbackInfo ci) {
        LivingEntity entity = (LivingEntity)(Object)this;

        if (entity.isInWater()) {
            Vec3 globalPos = com.AdamNew.dynamicwaters.SableCompat.getGlobalPos(entity);
            int bx = Mth.floor(globalPos.x), by = (int)globalPos.y, bz = Mth.floor(globalPos.z);
            // a fresh lookup on entering water, on moving to another block, and on every 4th tick (spread by id)
            if (!dynamicwaters$flowKnown || entity instanceof Player
                    || bx != dynamicwaters$flowX || by != dynamicwaters$flowY || bz != dynamicwaters$flowZ
                    || ((entity.tickCount + entity.getId()) & 3) == 0) {
                dynamicwaters$flow = HydrologyManager.getRiverFlow(globalPos.x, by, globalPos.z, entity.level());
                dynamicwaters$flowKnown = true;
                dynamicwaters$flowX = bx;
                dynamicwaters$flowY = by;
                dynamicwaters$flowZ = bz;
            }
            Vec3 flow = dynamicwaters$flow;
            if (!flow.equals(Vec3.ZERO)) {
                double mult = Config.getFlowMultiplierForEntity(entity);
                if (mult > 0.0) {
                    entity.setDeltaMovement(entity.getDeltaMovement().add(flow.scale(mult * 0.05)));
                }
            }
        } else {
            dynamicwaters$flowKnown = false;
        }
    }
}
