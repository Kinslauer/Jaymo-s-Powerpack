package com.jaymoskingdoms;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;

/**
 * A townsperson hit by something soft you threw (a slimeball, an egg, ink, a snowball: Powers' {@code Splats}; Andy's
 * pick, 2026-12-18): no blow lands and nobody turns on you, but they say something about it and stay wary of you for a
 * while (tension a step and a half up, {@link Hails#nudge}, easing off by their nature as any slight does). Monsters,
 * raiders and anyone already set on you don't mind; animals never do.
 */
public final class Splatted {
	/** How much tension one splat puts on. */
	static final float TENSION = 1.5F;
	static final int LINES = 4;

	private Splatted() {
	}

	/** Whether {@code player}'s soft throw at {@code who} is only a splat (they grumble) and no blow should land: townsfolk who aren't set on them. */
	public static boolean soft(ServerPlayer player, LivingEntity who) {
		if (!(who instanceof PathfinderMob mob) || !Temperaments.humanoid(mob) || Hails.foe(mob, player)) {
			return false;
		}
		by(player, who);
		return true;
	}

	/** Called by Powers ({@code Splats}, through {@code KingdomsCompat}): {@code player}'s throw splatted on {@code who}. */
	public static void by(ServerPlayer player, LivingEntity who) {
		if (!(who instanceof PathfinderMob mob) || !(mob.level() instanceof ServerLevel level) || !mob.isAlive() || !Temperaments.humanoid(mob)
			|| mob.isSleeping() || Downed.isDowned(mob) || Captives.bound(mob) || Hails.foe(mob, player)) {
			return;
		}
		Speech.sayTo(level, mob, player, Component.translatable("splat.jaymoskingdoms.cross." + level.getRandom().nextInt(LINES)), Speech.YELLOW);
		Hails.nudge(mob, player, TENSION);
	}
}
