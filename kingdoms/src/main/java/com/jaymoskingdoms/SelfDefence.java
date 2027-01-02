package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.night.changelings.ChangelingLures;
import com.jaymoskingdoms.night.undead.HollowCaptains;
import com.jaymoskingdoms.night.vampires.VampirePlayers;
import com.jaymoskingdoms.night.vampires.Vampires;
import com.jaymoskingdoms.night.werewolves.Lycans;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-19), fireballed in Ardenstead by the Hollow Salih and set on by the whole street for hitting back: "why was
 * i attacked here?" His picks (hit-back page, a1-a2): a blow at someone who has it coming is never an assault, nobody takes
 * their side, and MCA's guards don't count it against you either ({@code McaFairHitMixin}).
 * <ul>
 * <li><b>Self-defence</b> ({@link #why}): whoever hurt you within {@link #HURT_TICKS}, or is set on you by any of the fights
 * here (a mob's or a villager's target, a Hollow's foe, a vampire hunting you, a caster's foe, a changeling stalking you).
 * A brawler's own fists in a brawl with you don't count: hitting back there only keeps the scrap going.</li>
 * <li><b>Fair game</b>, whoever they're after: a Hollow or any other outlaw ({@link Outlaws}), a vampire that has shown
 * itself ({@link Vampires#exposed}), someone turned beast or turning ({@link Lycans#changed}), whatever the symbiote has got
 * into ({@link Oddities#monstrous}), and a known crook or the one who robbed you ({@link Crooks#fairGame}).</li>
 * </ul>
 * Nothing is saved.
 */
public final class SelfDefence {
	/** How long (ticks) after someone hurts you a blow back at them is self-defence. */
	static final long HURT_TICKS = 20L * 10;

	/** Player → who hurt them, and when (game time). */
	private static final Map<UUID, Map<UUID, Long>> HURT = new HashMap<>();

	private SelfDefence() {
	}

	static void register() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof ServerPlayer player && source.getEntity() instanceof LivingEntity by && !(by instanceof ServerPlayer) && by != player
				&& !Retaliation.brawlingWith(by, player)) {
				HURT.computeIfAbsent(player.getUUID(), k -> new HashMap<>()).put(by.getUUID(), player.level().getGameTime());
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 200 != 0 || HURT.isEmpty()) {
				return;
			}
			long now = Factions.level(server).getGameTime();
			for (Iterator<Map<UUID, Long>> it = HURT.values().iterator(); it.hasNext();) {
				Map<UUID, Long> by = it.next();
				by.values().removeIf(t -> now - t > HURT_TICKS);
				if (by.isEmpty()) {
					it.remove();
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> HURT.clear());
	}

	/**
	 * Why a blow from {@code attacker} at {@code victim} is no assault (self-defence, or fair game), in a few words for the log;
	 * null if it would be one (or {@code attacker} isn't a player).
	 */
	public static @Nullable String why(LivingEntity victim, @Nullable Entity attacker) {
		if (!(attacker instanceof ServerPlayer player) || victim == player) {
			return null;
		}
		String fair = fairGame(victim, player);
		return fair != null ? fair : defending(victim, player);
	}

	/**
	 * Whether MCA's village leaves {@code attacker}'s blow at {@code victim} be ({@code McaFairHitMixin}): it's no assault
	 * ({@link #why}), unless {@code victim} is a guard or a soldier on them for the law's sake, whom the others still back.
	 */
	public static boolean mcaSpares(LivingEntity victim, @Nullable Entity attacker) {
		if (!(attacker instanceof ServerPlayer player) || why(victim, player) == null) {
			return false;
		}
		boolean lawful = Downed.isGuard(victim) || victim instanceof Worker w && WarParties.isSoldier(w);
		return !lawful || fairGame(victim, player) != null;
	}

	/** Whether {@code victim} is fair game for anyone ({@code player} only for the crook who robbed them): the reason, or null. */
	static @Nullable String fairGame(LivingEntity victim, ServerPlayer player) {
		if (HollowCaptains.is(victim)) {
			return "a Hollow";
		}
		if (Outlaws.is(victim)) {
			return "an outlaw";
		}
		if (Vampires.exposed(victim) && !VampirePlayers.dhampir(victim)) {
			return "a vampire shown";
		}
		if (Lycans.changed(victim)) {
			return "a turned werewolf";
		}
		if (Oddities.monstrous(victim)) {
			return "a symbiote's";
		}
		if (Assassins.is(victim)) {
			return "an assassin";
		}
		if (Crooks.fairGame(victim, player)) {
			return "a known crook";
		}
		return null;
	}

	/** Whether {@code victim} hurt {@code player} lately or is set on them: the reason, or null. */
	static @Nullable String defending(LivingEntity victim, ServerPlayer player) {
		Map<UUID, Long> by = HURT.get(player.getUUID());
		Long at = by == null ? null : by.get(victim.getUUID());
		if (at != null && player.level().getGameTime() - at <= HURT_TICKS) {
			return "hurt them first";
		}
		if (!(victim instanceof Mob m) || Retaliation.brawlingWith(victim, player)) {
			return null;
		}
		if (Comrades.target(m) == player) {
			return "set on them";
		}
		if (HollowCaptains.foeOf(m) == player) {
			return "a Hollow's foe";
		}
		if (player.getUUID().equals(Vampires.prey(m))) {
			return "hunted by a vampire";
		}
		if (Casters.foeOf(m) == player) {
			return "a caster's foe";
		}
		if (m instanceof Villager v && ChangelingLures.stalking(v, player)) {
			return "stalked by a changeling";
		}
		return null;
	}
}
