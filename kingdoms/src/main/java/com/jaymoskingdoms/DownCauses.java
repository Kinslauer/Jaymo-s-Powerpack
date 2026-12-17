package com.jaymoskingdoms;

import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-15, pick r5): "she completely forgot why she went down". Everyone who goes down or faints keeps a real
 * cause, and tells it once they're up ({@link RescueTalk}): set outright by what put them there (a moment's traveller, a
 * faint from their own life), else read from the last thing that hurt them ({@link #of}).
 *
 * <p>(Pick r8, Andy: "this would be fine if it didnt happen in town") Set upon by folk out on the road is "jumped"; the same
 * in a town is a fight, never a road robbery.
 */
public final class DownCauses {
	/** Why someone went down. */
	public enum Cause {
		/** Set upon by robbers on the road. */
		JUMPED,
		/** A fight or a brawl. */
		FIGHT,
		/** A monster on them. */
		BEAST,
		HUNGER,
		THIRST,
		/** Worked themselves past what they had in them. */
		OVERWORK,
		HEAT,
		COLD,
		SICK,
		FALL,
		/** Too much drink. */
		DRINK,
		/** Nearly drowned. */
		WATER,
		/** Nothing they can put a name to. */
		UNKNOWN;

		public String key() {
			return this.name().toLowerCase(java.util.Locale.ROOT);
		}

		/** A cause of their own making, or their body's: the proud and the ashamed would rather not say ({@link RescueTalk}). */
		boolean shaming() {
			return this == OVERWORK || this == DRINK || this == HUNGER || this == SICK || this == FALL;
		}
	}

	/** A cause, and when it was set (game time). */
	private record Set(Cause cause, long at) {
	}

	/** Set outright, kept this long (ticks): longer than anyone stays down. */
	static final long KEEP_TICKS = 24000L;

	private static final Map<LivingEntity, Set> SET = new WeakHashMap<>();
	/** What last hurt each one (read only if nothing set it outright). */
	private static final Map<LivingEntity, Set> HURT = new WeakHashMap<>();

	private DownCauses() {
	}

	static void register() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (taken > 0.0F && !(entity instanceof Player) && Recollections.rememberer(entity)) {
				HURT.put(entity, new Set(fromDamage(entity, source), entity.level().getGameTime()));
			}
		});
		// (Andy's pick f1) the revive never feeds one of MCA's vegetarians meat or fish
		PowersCompat.refusesFood((body, stack) -> McaCompat.vegetarian(body)
			&& (stack.is(net.minecraft.tags.ItemTags.MEAT) || stack.is(net.minecraft.tags.ItemTags.FISHES)));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SET.clear();
			HURT.clear();
		});
	}

	/** {@code who} went down for {@code cause} (said outright: a faint of their own, a moment's traveller). */
	public static void set(LivingEntity who, Cause cause) {
		SET.put(who, new Set(cause, who.level().getGameTime()));
	}

	/** Why {@code who} went down: what set it, else what last hurt them, else {@link Cause#UNKNOWN}. */
	public static Cause of(LivingEntity who) {
		long now = who.level().getGameTime();
		Set s = SET.get(who);
		if (s != null && now - s.at() <= KEEP_TICKS) {
			return s.cause();
		}
		Set h = HURT.get(who);
		if (h != null && now - h.at() <= KEEP_TICKS) {
			return h.cause();
		}
		return Cause.UNKNOWN;
	}

	/** They're up and have told it: forgotten (a next fall is a new one). */
	static void told(LivingEntity who) {
		SET.remove(who);
		HURT.remove(who);
	}

	private static Cause fromDamage(LivingEntity who, DamageSource source) {
		if (source.is(DamageTypes.FALL) || source.is(DamageTypes.FLY_INTO_WALL) || source.is(DamageTypes.STALAGMITE)) {
			return Cause.FALL;
		}
		if (source.is(DamageTypes.STARVE)) {
			return Cause.HUNGER;
		}
		if (source.is(DamageTypes.DROWN)) {
			return Cause.WATER;
		}
		if (source.is(DamageTypes.FREEZE)) {
			return Cause.COLD;
		}
		if (source.is(DamageTypeTags.IS_FIRE)) {
			return Cause.HEAT;
		}
		if (source.is(DamageTypes.MAGIC) || source.is(DamageTypes.INDIRECT_MAGIC) || source.is(DamageTypes.WITHER)) {
			return Cause.SICK;
		}
		Entity by = source.getEntity();
		if (by instanceof Enemy && !(by instanceof net.minecraft.world.entity.raid.Raider)) {
			return Cause.BEAST;
		}
		if (by instanceof LivingEntity) {
			// (Andy's note on r8) robbers on the road; in a town it was a fight
			return inTown(who) ? Cause.FIGHT : Cause.JUMPED;
		}
		return Cause.UNKNOWN;
	}

	/** {@code who} stands in a settlement. */
	public static boolean inTown(LivingEntity who) {
		return who.level() instanceof ServerLevel level && Factions.at(level.getServer(), level, who.blockPosition()) != null;
	}

	/** (For the traveller and anyone else set down where they lie) a cause that fits where {@code who} lies. */
	static @Nullable Cause roadOrTown(LivingEntity who, net.minecraft.util.RandomSource random) {
		if (!inTown(who)) {
			return Cause.JUMPED;
		}
		Cause[] town = { Cause.OVERWORK, Cause.HUNGER, Cause.THIRST, Cause.HEAT, Cause.SICK, Cause.DRINK };
		return town[random.nextInt(town.length)];
	}
}
