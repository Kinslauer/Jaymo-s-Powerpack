package com.jaymoskingdoms;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;

/**
 * A townsperson hit by something soft you threw (a slimeball, an egg, ink, a snowball: Powers' {@code Splats}; Andy's
 * pick, 2026-12-18): no blow lands and nobody turns on you, but they say something about it and stay wary of you for a
 * while (tension a step and a half up, {@link Hails#nudge}, easing off by their nature as any slight does). Monsters,
 * raiders and anyone already set on you don't mind; animals never do. A snowball is a game to some ({@link SnowFights#pelted}).
 */
public final class Splatted {
	/** How much tension one splat puts on. */
	static final float TENSION = 1.5F;
	static final int LINES = 4;

	private Splatted() {
	}

	/** Whether {@code player}'s snowball at {@code who} is only play, or a splat they grumble at, and no blow should land: townsfolk who aren't set on them. */
	public static boolean soft(ServerPlayer player, LivingEntity who) {
		if (!(who instanceof PathfinderMob mob) || !Temperaments.humanoid(mob) || Hails.foe(mob, player)) {
			return false;
		}
		if (!(who instanceof Villager v) || !SnowFights.pelted(player, v, false)) {
			by(player, who);
		}
		return true;
	}

	/** How long after one grumble about Snow mode's snow another comes, at the soonest (ticks). */
	static final long GRUMBLE_GAP = 20L * 10;

	/**
	 * Called by Powers (Cryokinesis' Snow mode, through {@code KingdomsCompat}): {@code player}'s power threw snow over {@code who}.
	 * True if they take it as a game ({@link SnowFights#pelted}); otherwise they grumble about it now and then, and that's all.
	 */
	public static boolean snow(ServerPlayer player, LivingEntity who) {
		if (!(who instanceof PathfinderMob mob) || !(mob.level() instanceof ServerLevel level) || !Temperaments.humanoid(mob) || !mob.isAlive()
			|| Hails.foe(mob, player)) {
			return false;
		}
		if (who instanceof Villager v && SnowFights.pelted(player, v, true)) {
			return true;
		}
		if (!mob.isSleeping() && !Downed.isDowned(mob) && !Captives.bound(mob)
			&& StreetFolk.due("snow_grumble", mob.getUUID(), player.getUUID(), level.getGameTime(), GRUMBLE_GAP)) {
			Speech.sayTo(level, mob, player, Component.translatable("splat.jaymoskingdoms.snow." + level.getRandom().nextInt(LINES)), Speech.YELLOW);
		}
		return false;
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
