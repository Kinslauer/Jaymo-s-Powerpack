package com.jaymoskingdoms.mixin.mca;

import com.jaymoskingdoms.McaCompat;
import java.util.Optional;
import net.conczin.mca.entity.ai.brain.sensor.GuardEnemiesSensor;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * (0.5.21) A realm's MCA guards also go for its foes: players it counts hostile, barbarians, its enemies' folk in a war
 * ({@link McaCompat#foe}), and whatever has just hurt someone ({@link com.jaymoskingdoms.Bloodshed#attacker}).
 */
@Mixin(GuardEnemiesSensor.class)
abstract class McaGuardFoesMixin {
	/** As keen as on a monster that's after them (MCA's 9), just under. */
	private static final int FOE_PRIORITY = 8;

	@Inject(method = "getPriority(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;Ljava/util/Optional;Ljava/util/Optional;)I",
		at = @At("RETURN"), cancellable = true)
	private static void jaymoskingdoms$foes(LivingEntity entity, LivingEntity guard, Optional<Player> followed, Optional<Integer> configured,
		CallbackInfoReturnable<Integer> cir) {
		if (guard != null && (com.jaymoskingdoms.Golemworks.atPeace(guard, entity)
			// (Andy, 2026-12-11) nor ever a town's golem, even one a stray blow has set on them (Golemworks#atPeace)
			|| com.jaymoskingdoms.SwornCaptains.spares(guard, entity) || com.jaymoskingdoms.InBalming.spares(guard, entity)
			|| com.jaymoskingdoms.OgreHolds.spares(guard, entity) || com.jaymoskingdoms.Downed.holdsFire(guard, entity)
			// (am-sieges, am-whiteflag, am-colours) nor one a siege spares, one under a white flag, one passing in its colours
			|| com.jaymoskingdoms.Sieges.spares(guard, entity) || com.jaymoskingdoms.WhiteFlags.spares(guard, entity)
			|| com.jaymoskingdoms.Colours.spares(guard, entity)
			// (Andy, 2026-11-26) nor a sellsword or creature its camp has hired (CampBeasts#spares): MCA's guards go for any monster
			|| com.jaymoskingdoms.CampBeasts.spares(guard, entity)
			// (Andy's fight-to-safety picks, f3) nor the Unlit at the dead (or at those they spare), till the dead strike first
			|| entity != null && com.jaymoskingdoms.Unlit.spares(guard, entity)
			// nor one of the same band, whatever mask they wear (raiders are guards by trade: FrontierCast)
			|| entity != null && com.jaymoskingdoms.Loans.sameBand(guard, entity)
			// skip targets this guard recently dropped as unreachable or out of sight
			|| guard instanceof net.minecraft.world.entity.Mob m && com.jaymoskingdoms.Senses.ignored(m, entity))) {
			// (0.7.433) a sworn captain never goes for his lord; (0.7.474) a goblin or an orc never for an ogre; and a guard
			// never for a downed player (Downed#holdsFire)
			cir.setReturnValue(-1);
			return;
		}
		if (guard != null && com.jaymoskingdoms.Bloodshed.routed(guard)) {
			// a guard whose band broke and ran goes for nobody till it's over
			cir.setReturnValue(-1);
			return;
		}
		// (Andy, 2026-11-23) and anything that has just hurt someone, a beast as much as a monster (Bloodshed#attacker)
		if (cir.getReturnValueI() < FOE_PRIORITY && guard != null && (McaCompat.foe(guard, entity) || com.jaymoskingdoms.Bloodshed.attacker(entity))) {
			cir.setReturnValue(FOE_PRIORITY);
		}
		// (Andy, 2026-12-01: "guards prioritize defending the people, or themselves still depending on their temper") most
		// guards go for a monster at the people as for one at themselves; the self-first leave one that isn't after them, unless it's eating someone alive
		if (guard != null && entity != null) {
			cir.setReturnValue(com.jaymoskingdoms.Emergencies.guardPriority(guard, entity, cir.getReturnValueI()));
		}
	}
}
