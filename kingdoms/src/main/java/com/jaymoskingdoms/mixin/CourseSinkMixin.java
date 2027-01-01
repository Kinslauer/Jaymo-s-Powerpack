package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.fight.pathing.Courses;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.MoveToTargetSink;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A villager holding its course ({@link Courses#holding}) whose path gave out keeps its walk ({@code CourseBrainMixin}); the
 * walk isn't pathed again for a second, so one stood at the end of a path that can't reach isn't pathing every tick.
 */
@Mixin(MoveToTargetSink.class)
abstract class CourseSinkMixin {
	@Shadow
	private int remainingCooldown;

	@Inject(method = "stop(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/Mob;J)V", at = @At("HEAD"))
	private void jaymoskingdoms$restAfterStop(ServerLevel level, Mob body, long timestamp, CallbackInfo ci) {
		if (body instanceof Villager v && Courses.holding(v)) {
			this.remainingCooldown = Math.max(this.remainingCooldown, 20);
		}
	}
}
