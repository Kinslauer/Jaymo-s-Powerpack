package com.jaymoskingdoms.fight.stealth;

import com.jaymoskingdoms.Hails;
import com.jaymoskingdoms.fight.tactics.Comrades;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-11-27): "npcs across the board should think for an extra second to give stealth users the required time to close in
 * for a stealth takedown." Every mob, once its eyes pick out a player it means to fight (a combat sighting, through
 * {@code TargetingConditions.test}, from {@code mixin.TargetingThinkMixin}), takes a while sizing them up before it can set on
 * them. All that time it hasn't taken them as its foe, so it is still unaware for a stealth kill, a sneak attack or an
 * assassination, and it doesn't turn round: only the eye ({@link Senses}' gauge) fills as it makes up its mind, and the dev view
 * says it is thinking ({@link NpcFocus}). Once its mind is made up, if it still sees them, it sets on them as before.
 * <p>Andy's stealth pick t1 (2026-12-17): how long that takes goes by how far off and how hidden you are, instead of a flat
 * second. You are measured against how far it could make you out just now (its follow range times what the light, sneaking,
 * cover and the rest leave of it: {@code getVisibilityPercent}, which {@link Senses#factor} feeds): at the far edge of that it
 * takes {@link #FAR_TICKS}, half way half that, close in no less than {@link #CLOSE_TICKS}, and within {@link #AT_ONCE} blocks
 * no time at all. The world tier makes it quicker ({@link StealthTiers}). Out of its sight the thinking doesn't stop dead: what
 * it had made up drains away over {@link #DRAIN_TICKS}, so slipping behind cover a moment and stepping out again picks up where
 * it left off.
 * <p>No time is taken when it is already after them, was told of them by a friend ({@link Senses#knows}), or was just hurt by
 * them: a blow is answered at once. Creative and spectator players are left to the game.
 */
public final class ThinkFirst {
	/** The old flat second (ticks), kept as the middle of the scale for what still reads it. */
	public static final int THINK_TICKS = 20;
	/** Ticks to make up its mind at the far edge of its sight (half of it half way), the least it takes further than {@link #AT_ONCE}. */
	static final int FAR_TICKS = 60, CLOSE_TICKS = 10;
	/** Within this many blocks it knows you at once. */
	static final double AT_ONCE = 2.0;
	/** Picked out again within this many ticks, it is still the one sighting: the time between counts. */
	static final int SEEN_GAP = 30;
	/** Out of sight, a full mind drains away over this many ticks (after {@link #SEEN_GAP}). */
	static final int DRAIN_TICKS = 160;

	/** One player a mob is sizing up: how far it has got (0 to 1), when it last picked them out, and the ticks it needed then. */
	private static final class Mind {
		double made;
		long last;
		int needed;
	}

	/** Each mob's players it is thinking over or has made up its mind about. */
	private static final Map<Mob, Map<UUID, Mind>> SIZING = new WeakHashMap<>();

	private ThinkFirst() {
	}

	/**
	 * At the end of {@code TargetingConditions.test}, a combat check that passed: whether {@code source} may take {@code target}
	 * now (false: it is still thinking them over).
	 */
	public static boolean ready(@Nullable LivingEntity source, LivingEntity target) {
		if (!(source instanceof Mob mob) || !(target instanceof ServerPlayer player) || player.isCreative() || player.isSpectator()) {
			return true;
		}
		if (mob.getLastHurtByMob() != player && Hails.truce(mob, player)) {
			// (Hails) talked down or made to stand down: they leave you be a while, till you strike them
			return false;
		}
		if (Comrades.target(mob) == player || Senses.knows(mob, player) || mob.getLastHurtByMob() == player) {
			return true;
		}
		long now = mob.level().getGameTime();
		Map<UUID, Mind> sizing = SIZING.computeIfAbsent(mob, m -> new HashMap<>());
		// (those drained away are forgotten)
		sizing.values().removeIf(m -> made(m, now) <= 0.0 && now - m.last > SEEN_GAP);
		Mind mind = sizing.computeIfAbsent(player.getUUID(), u -> {
			Mind m = new Mind();
			m.last = now;
			return m;
		});
		int needed = needed(mob, player);
		long gap = now - mind.last;
		if (gap <= SEEN_GAP) {
			// still the one sighting: the time since it last picked them out counts
			mind.made += needed <= 0 ? 1.0 : gap / (double) needed;
		} else {
			// they were out of its sight a while: what had drained away is gone, and it starts counting again from here
			mind.made = made(mind, now);
			if (needed <= 0) {
				mind.made = 1.0;
			}
		}
		mind.made = Math.min(1.0, mind.made);
		mind.last = now;
		mind.needed = needed;
		return mind.made >= 1.0;
	}

	/** How long (ticks) {@code mob} needs to make up its mind about {@code player} where they are now (0: at once). */
	static int needed(Mob mob, ServerPlayer player) {
		double d = mob.distanceTo(player);
		if (d <= AT_ONCE) {
			return 0;
		}
		double follow = mob.getAttributes().hasAttribute(Attributes.FOLLOW_RANGE) ? mob.getAttributeValue(Attributes.FOLLOW_RANGE) : 16.0;
		double reach = mob.level() instanceof ServerLevel level ? follow * player.getVisibilityPercent(level, mob) : follow;
		double edge = Math.min(1.0, d / Math.max(AT_ONCE, reach));
		// (Andy's stealth pick s5) a lazy one takes longer
		double ticks = Math.max(CLOSE_TICKS, FAR_TICKS * edge) / StealthTiers.sharp(player) * Watchfulness.notice(mob);
		// (Andy's stealth picks m3, m4) faster on edge after a search, and twice as fast for a look it knows
		ticks *= OnEdge.notice(mob) * Looks.notice(mob, player);
		return (int) Math.round(ticks);
	}

	/** How far {@code mind} has got at {@code now}, with what has drained away since it last saw them. */
	private static double made(Mind mind, long now) {
		long out = now - mind.last - SEEN_GAP;
		return out <= 0 ? mind.made : Math.max(0.0, mind.made - out / (double) DRAIN_TICKS);
	}

	/**
	 * How far {@code mob} is through thinking {@code player} over while it has them in sight, 0 (not thinking them over now) to
	 * just under 1. Others ({@link Hails}) read any more than 0 as "it's looking you over".
	 */
	public static double share(Mob mob, LivingEntity player) {
		Mind mind = mind(mob, player);
		if (mind == null || Comrades.target(mob) == player || mind.made >= 1.0) {
			return 0.0;
		}
		long now = mob.level().getGameTime();
		if (now - mind.last > SEEN_GAP) {
			return 0.0;
		}
		return Math.max(0.05, mind.made);
	}

	/**
	 * For the eye: how full {@code mob}'s mind about {@code player} is, in sight or draining away out of it, 0 to just under 1.
	 * Made up (it's after them now) is the eye's "spotted", not this.
	 */
	public static double filling(Mob mob, LivingEntity player) {
		Mind mind = mind(mob, player);
		if (mind == null || Comrades.target(mob) == player || mind.made >= 1.0) {
			return 0.0;
		}
		double made = made(mind, mob.level().getGameTime());
		return made <= 0.0 ? 0.0 : Math.max(0.05, made);
	}

	private static @Nullable Mind mind(Mob mob, LivingEntity player) {
		Map<UUID, Mind> sizing = SIZING.get(mob);
		return sizing == null ? null : sizing.get(player.getUUID());
	}

	/** The player {@code mob} is thinking over now and the ticks it has left, or null. */
	public static @Nullable Sizing sizing(Mob mob) {
		Map<UUID, Mind> sizing = SIZING.get(mob);
		if (sizing == null) {
			return null;
		}
		long now = mob.level().getGameTime();
		for (Map.Entry<UUID, Mind> e : sizing.entrySet()) {
			Mind m = e.getValue();
			if (now - m.last <= SEEN_GAP && m.made < 1.0) {
				return new Sizing(e.getKey(), (int) Math.ceil((1.0 - m.made) * Math.max(1, m.needed)));
			}
		}
		return null;
	}

	/** Whom it is thinking over, and the ticks it has left. */
	public record Sizing(UUID who, int left) {
	}
}
