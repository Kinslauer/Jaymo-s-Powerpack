package com.jaymospowers.combat;

import com.jaymospowers.boxing.BoxingEvades;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.wounds.Mortality;
import com.jaymospowers.power.darktide.DarktideStatus;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.entity.LivingEntity;

/**
 * A blow on the open line (Andy, 2026-12-17: "itd be nice if i threw an attack at a low guarding opponent's head or
 * unguarded torso for increased hit chance and benefit"; his picks g4, g6 and g7). Someone holding a guard line
 * ({@link GuardStances#NPC_LINE}, a person in a fight; or a player in the high or low guard) is open on the lines their guard
 * isn't on. Your string's blow there, on the line of what you aim at:
 * <ul>
 * <li>gets past their raised blade, their parry and their passive blocks (a shield still stops it:
 * {@link GuardStances#blocked}, Kingdoms' {@code MobParry} and {@code MobBlocks});</li>
 * <li>lands {@link #HARDER} as hard and staggers them;</li>
 * <li>at the head, dazes them for {@link #DAZE_TICKS} (as a boxer's head shot does a mob; once in {@link #DAZE_AGAIN}), and
 * with a blade a killing blow there takes the head {@link #HEAD_OFF} as often (only a blade: Andy's g6 note).</li>
 * </ul>
 * Against another player the same, but the startup frames of their guard still parry it ({@link GuardStances#parryShift}).
 * The blow on a person's covered line is stopped whole by their raised guard, and their parry is likelier (Kingdoms).
 */
public final class OpenLines {
	/** How much harder a blow on the open line lands (g4: "a quarter harder"). */
	public static final float HARDER = 1.25F;
	/** How hard its stagger is (a flinch's strength, {@link Stagger#stagger}). */
	static final float STAGGER = 1.0F;
	/** A head hit on the open line: the daze (ticks; a boss's no longer than the boxer's cap) and how soon it may come again. */
	static final int DAZE_TICKS = 20, DAZE_AGAIN = 60;
	/** A blade's killing blow at the head on the open line takes the head this much more often. */
	public static final float HEAD_OFF = 1.5F;
	/** How long the open-line hit is remembered for its landing and its kill (ticks). */
	static final int REMEMBER = 4;

	private record Hit(UUID target, long at, boolean head) {
	}

	/** Each striker's last blow on an open line: on whom, when (game time) and whether at the head. */
	private static final Map<UUID, Hit> HITS = new HashMap<>();
	/** When each body was last dazed by a head hit (game time). */
	private static final Map<UUID, Long> DAZED = new HashMap<>();

	private OpenLines() {
	}

	public static void init() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HITS.clear();
			DAZED.clear();
		});
	}

	/**
	 * The damage of {@code player}'s blow on {@code target} ({@code Fighting#damage}): {@link #HARDER} if it comes on the
	 * line their guard leaves open, remembered for its landing.
	 */
	public static float damage(ServerPlayer player, LivingEntity target, float damage) {
		if (target == player) {
			return damage;
		}
		int part = Dismember.aimedPart(player, target);
		int line = GuardStances.lineOfPart(part);
		if (!GuardStances.openTo(target, line)) {
			HITS.remove(player.getUUID());
			return damage;
		}
		HITS.put(player.getUUID(), new Hit(target.getUUID(), player.level().getGameTime(), part == Dismember.HEAD));
		if (HITS.size() > 256) {
			long now = player.level().getGameTime();
			HITS.values().removeIf(hit -> now - hit.at() > REMEMBER);
		}
		return damage * HARDER;
	}

	/** Whether {@code player}'s blow landing on {@code target} just now came on their open line. */
	public static boolean open(ServerPlayer player, LivingEntity target) {
		Hit hit = HITS.get(player.getUUID());
		return hit != null && hit.target().equals(target.getUUID()) && player.level().getGameTime() - hit.at() <= REMEMBER;
	}

	/** {@code player}'s blow on {@code target}'s open line landed ({@code Fighting#landed}): the stagger, and at the head the daze. */
	public static void landed(ServerPlayer player, LivingEntity target) {
		Hit hit = HITS.get(player.getUUID());
		if (!open(player, target) || hit == null) {
			return;
		}
		ServerLevel level = player.level();
		Stagger.stagger(level, target, player, player.position(), STAGGER, 0);
		if (hit.head()) {
			daze(level, target);
		}
	}

	/** A head hit on the open line dazes {@code target} for {@link #DAZE_TICKS}, not again for {@link #DAZE_AGAIN}. */
	private static void daze(ServerLevel level, LivingEntity target) {
		long now = level.getGameTime();
		Long last = DAZED.get(target.getUUID());
		if (last != null && now - last < DAZE_AGAIN) {
			return;
		}
		if (target instanceof ServerPlayer victim) {
			DAZED.put(target.getUUID(), now);
			Fighting.daze(victim, DAZE_TICKS);
		} else if (!target.is(EntityTypeTags.UNDEAD)) {
			DAZED.put(target.getUUID(), now);
			DarktideStatus.stun(target, Mortality.boss(target) ? Math.min(BoxingEvades.BOSS_DAZE, DAZE_TICKS) : DAZE_TICKS);
		} else {
			return;
		}
		level.playSound(null, target.getX(), target.getEyeY(), target.getZ(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 0.8F, 0.7F);
		if (DAZED.size() > 512) {
			DAZED.values().removeIf(at -> now - at >= DAZE_AGAIN);
		}
	}

	/**
	 * How much likelier {@code attacker}'s killing blow takes {@code target}'s head ({@code Dismember}): {@link #HEAD_OFF} if it
	 * was a head hit on their open line, else 1. The caller asks only for a blade.
	 */
	public static float headOff(LivingEntity attacker, LivingEntity target) {
		if (!(attacker instanceof ServerPlayer player)) {
			return 1.0F;
		}
		Hit hit = HITS.get(player.getUUID());
		return hit != null && hit.head() && open(player, target) ? HEAD_OFF : 1.0F;
	}
}
