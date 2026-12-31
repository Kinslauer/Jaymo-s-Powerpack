package com.jaymoskingdoms.fight.stealth;

import com.jaymoskingdoms.GuardWatch;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Temperaments;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;

/**
 * Andy's stealth pick s5 (2026-12-17), after his note on the guard lines page ("vary all these among all npcs"): every guard
 * a little different. How watchful a person who fights ({@link GuardWatch#person}) is comes from their temperament
 * ({@link Temperaments}):
 * <ul>
 * <li><b>Lazy</b> ({@link #LAZY}: gloomy, cheerful or greedy, their mind on their own comfort): they notice a quarter slower
 * ({@link ThinkFirst}), grow suspicious slower ({@link GuardWatch}), search shorter ({@link Senses.SearchGoal}) and look up
 * half as often ({@link LookUps}). You can tell: they slouch and yawn.</li>
 * <li><b>Watchful</b> ({@link #WATCHFUL}: suspicious, dutiful or timid): they look up twice as often and look about longer
 * when they search. You can tell: standing, their head keeps turning, scanning.</li>
 * <li>Everyone else as before.</li>
 * </ul>
 * Which they are rides on them ({@link #KIND}, synced to everyone, not saved; set as they load) for the client's
 * {@code WatchPose}.
 */
public final class Watchfulness {
	public static final int PLAIN = 0, LAZY = -1, WATCHFUL = 1;
	/** Lazy: how much longer they take to notice, how much of the suspicion they'd grow, of the search, of the look-ups. */
	static final double LAZY_NOTICE = 1.25, LAZY_SUSPICION = 0.75, LAZY_SEARCH = 0.7, LAZY_LOOK_UPS = 0.5;
	/** Watchful: how much more often they look up, and how much longer they look about. */
	static final double WATCHFUL_LOOK_UPS = 2.0, WATCHFUL_SEARCH = 1.25;

	/** On a person: {@link #LAZY} or {@link #WATCHFUL}; absent for the rest. Synced to everyone, not saved. */
	public static final AttachmentType<Integer> KIND = AttachmentRegistry.create(JaymosKingdoms.id("watchfulness"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	private Watchfulness() {
	}

	public static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob mob && GuardWatch.person(mob)) {
				int kind = of(mob);
				if (kind != PLAIN) {
					mob.setAttached(KIND, kind);
				}
			}
		});
	}

	/** How watchful {@code e} is, by its temperament. */
	public static int of(Entity e) {
		Temperaments.Temperament t = Temperaments.of(e);
		if (t == null) {
			return PLAIN;
		}
		return switch (t) {
			case GLOOMY, CHEERFUL, GREEDY -> LAZY;
			case SUSPICIOUS, DUTIFUL, TIMID -> WATCHFUL;
			default -> PLAIN;
		};
	}

	private static int kind(Mob mob) {
		Integer k = mob.getAttached(KIND);
		return k == null ? PLAIN : k;
	}

	/** How much longer {@code mob} takes to notice. */
	static double notice(Mob mob) {
		return kind(mob) == LAZY ? LAZY_NOTICE : 1.0;
	}

	/** How much of the suspicion it would grow {@code mob} grows. */
	public static float suspicion(Mob mob) {
		return kind(mob) == LAZY ? (float) LAZY_SUSPICION : 1.0F;
	}

	/** How long {@code mob} looks about, against the usual. */
	static double search(Mob mob) {
		int k = kind(mob);
		return k == LAZY ? LAZY_SEARCH : k == WATCHFUL ? WATCHFUL_SEARCH : 1.0;
	}

	/** How often {@code mob} looks up, against the usual. */
	static double lookUps(Mob mob) {
		int k = kind(mob);
		return k == LAZY ? LAZY_LOOK_UPS : k == WATCHFUL ? WATCHFUL_LOOK_UPS : 1.0;
	}
}
