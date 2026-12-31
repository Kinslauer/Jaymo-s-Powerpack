package com.jaymoskingdoms.fight.combat;

import com.jaymoskingdoms.fight.tactics.MobBlocks;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/**
 * Being hit stops a fighter blocking a moment (Andy's KingdomCome: Combat - Continue pick a4, 2026-12-18: "a clean hit
 * stops the one hit from attacking or blocking for 0.6 s ... for players and NPCs alike"; Jaymo's Powers holds players to
 * it, {@code Tempo#HIT_STOP}). A melee blow that lands on a mob clean (not parried, not caught, {@link MobBlocks#caughtNow})
 * leaves it no parry ({@link MobParry}), no caught blow ({@link MobBlocks}) and no shield raised ({@link MobShields#canRaise})
 * for {@link #TICKS} ticks. Its attacking is Powers' to stop: the blow that breaks its poise flinches it as long
 * ({@code Tempo#MOB_FLINCH}); one its poise takes, it still answers.
 */
public final class HitStop {
	/** How long (ticks) a clean hit stops a mob blocking. */
	static final int TICKS = 12;

	private static final Map<Mob, Long> HIT = new WeakHashMap<>();

	private HitStop() {
	}

	/** From {@link MobParry#register}. */
	public static void register() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (blocked || taken <= 0.0F || !(entity instanceof Mob mob) || !(source.getEntity() instanceof LivingEntity)
				|| source.getDirectEntity() != source.getEntity() || MobBlocks.caughtNow(mob)) {
				return;
			}
			HIT.put(mob, mob.level().getGameTime());
		});
	}

	/** Whether {@code mob} was hit clean within the last {@link #TICKS} ticks: it can't block yet. */
	public static boolean stopped(Mob mob) {
		Long at = HIT.get(mob);
		if (at == null) {
			return false;
		}
		long since = mob.level().getGameTime() - at;
		return since >= 0L && since < TICKS;
	}
}
