package com.jaymospowers.fight;

import com.google.common.collect.MapMaker;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

/**
 * What a heavy form takes from whoever it lands on, past the hurt: the next stroke (a daze), the dodge, or the guard, each
 * for a while. Jaymo's Kingdoms' blunt and axe forms call these by name (Bell Ringer, Kneecapper, and the blows that knock a
 * guard aside).
 */
public final class Hampered {
	/** The game time until which a player can't dodge. Told to them alone, since their own client moves first; not saved. */
	static final AttachmentType<Long> NO_DODGE = AttachmentRegistry.create(JaymosPowers.id("no_dodge"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.targetOnly()));

	/** Until when (their own ticks) each player can't begin a stroke. */
	private static final Map<Player, Integer> DAZED = new MapMaker().weakKeys().makeMap();

	private Hampered() {
	}

	/**
	 * {@code target} is dazed for {@code ticks}: the stroke it was at is lost and it can't begin another. A player still moves,
	 * guards and dodges, but strikes weakly, and their view sways; anyone else reels where they stand.
	 */
	public static void daze(LivingEntity target, int ticks) {
		if (ticks <= 0 || !target.isAlive()) {
			return;
		}
		Swing.cut(target);
		if (target instanceof ServerPlayer player) {
			DAZED.merge(player, player.tickCount + ticks, Math::max);
			player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, ticks, 2, false, false));
			// (the sway eases in and out, so it runs a second past the daze)
			player.addEffect(new MobEffectInstance(MobEffects.NAUSEA, ticks + 20, 0, false, false));
		} else {
			if (target instanceof Mob mob) {
				// (Kingdoms' fighters swing by their own clock, which a reel alone doesn't stop)
				KingdomsCompat.spoilBlow(mob);
			}
			Stagger.off(target, ticks);
		}
	}

	/** Whether {@code player} is too dazed to begin a stroke, a kick's or a pair's passing cut's too (the server's to ask). */
	static boolean dazed(Player player) {
		return !DAZED.isEmpty() && player.tickCount < DAZED.getOrDefault(player, 0);
	}

	/** {@code player} can't dodge, roll or dash for at least {@code ticks}. */
	public static void lockDodge(ServerPlayer player, int ticks) {
		long until = player.level().getGameTime() + ticks;
		Long already = player.getAttached(NO_DODGE);
		if (already == null || already < until) {
			player.setAttached(NO_DODGE, until);
		}
	}

	/** Whether {@code player} can't dodge now (both sides). */
	static boolean rooted(Player player) {
		Long until = player.getAttached(NO_DODGE);
		return until != null && player.level().getGameTime() < until;
	}

	/** {@code player}'s guard is down, and can't come back up for at least {@code ticks}. */
	public static void lockGuard(ServerPlayer player, int ticks) {
		if (FightModules.GUARD) {
			Guard.lock(player, ticks);
		}
	}
}
