package com.jaymospowers.power.nanite.form;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * How a mob copy fools the mobs it copies. Mobs of the same kind leave you alone, as if you were one of them,
 * except the ones that know better: one you hit (it fights back), or one that was after you and watched you change.
 */
public final class MobCopyRules {
	private MobCopyRules() {
	}

	/** The mobs (by id) that have seen through each player's current copy. World side only. */
	private static final Map<UUID, Set<UUID>> EXPOSED = new HashMap<>();
	/** Stand-ins (see {@link MobCopy#makeStandIn}), one per player on each side, made again when the copy changes. */
	private static final Map<Player, StandIn> STAND_INS = new WeakHashMap<>();

	private record StandIn(MobCopy copy, net.minecraft.world.level.Level level, Mob mob) {
	}

	/** Is this player copying a mob right now? The copy, or null. */
	public static @Nullable MobCopy copying(final Player player) {
		final NanoState state = NanoAttachments.get(player);
		return state.form() == NanoForm.MOB && state.feature(NanoFeatures.MOB_COPY) ? state.mob().orElse(null) : null;
	}

	/** Does {@code attacker} take {@code target} for one of its own kind (and so leave it alone)? */
	public static boolean ignores(final LivingEntity attacker, final LivingEntity target) {
		if (!(target instanceof Player player) || attacker.level().isClientSide()) {
			return false;
		}
		final MobCopy copy = copying(player);
		if (copy == null || copy.type() != attacker.getType()) {
			return false;
		}
		final Set<UUID> exposed = EXPOSED.get(player.getUUID());
		return exposed == null || !exposed.contains(attacker.getUUID());
	}

	/** This mob knows it's really you (you hit it, or it watched you change). */
	public static void expose(final Player player, final LivingEntity mob) {
		EXPOSED.computeIfAbsent(player.getUUID(), id -> new HashSet<>()).add(mob.getUUID());
	}

	/** A new copy (or none): every mob is fooled again. */
	public static void forget(final Player player) {
		EXPOSED.remove(player.getUUID());
	}

	/** The stand-in for this player's copy (for its sounds), made on first use; null when not copying a mob. */
	public static @Nullable Mob standIn(final Player player) {
		final MobCopy copy = copying(player);
		if (copy == null) {
			return null;
		}
		synchronized (STAND_INS) {
			final StandIn known = STAND_INS.get(player);
			if (known != null && known.copy().equals(copy) && known.level() == player.level()) {
				known.mob().setPos(player.getX(), player.getY(), player.getZ());
				return known.mob();
			}
			final Mob made = copy.makeStandIn(player.level());
			if (made == null) {
				STAND_INS.remove(player);
				return null;
			}
			made.setPos(player.getX(), player.getY(), player.getZ());
			STAND_INS.put(player, new StandIn(copy, player.level(), made));
			return made;
		}
	}
}
