package com.jaymoskingdoms.fight.stealth;

import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.GuardWatch;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Speech;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;

/**
 * Andy's stealth pick u3 (2026-12-17, from the Assassin's Creed AI video: read them by their body language), with his note:
 * "add at least 12 line variations, one specifically 'On my mother, i could have sworn...'". A person who fights
 * ({@link GuardWatch#person}) shows on them where they are with you, so you can read it without the eye:
 * <ul>
 * <li><b>Something's off</b> ({@link #WARY}): stopped to listen for a sound ({@link Senses}' heeding) or suspicious enough to
 * stop and look ({@link GuardWatch#HEED}): they stand, head cocked toward it, and mutter ({@link #HEED_LINES}: "Hm?",
 * "Who's there?").</li>
 * <li><b>Looking</b> ({@link #LOOKING}): going to look, or looking about where you were: a slow walk
 * ({@link Senses#WARY_SPEED}) with the weapon half up, muttering as they set off ({@link #LOOK_LINES}).</li>
 * <li><b>Giving up</b>: a search that found no one ends with a line ({@link #GIVE_UP_LINES}: "Must have been the wind.",
 * "On my mother, I could have sworn..."). Only after they've looked, and not when they found you.</li>
 * </ul>
 * The state rides on them ({@link #POSE}, synced to everyone, not saved) for the client's {@code WaryPose}. Lines go over
 * their head the usual way ({@link Speech#say}: not in a talk, in their own tongue), no more than one each
 * {@link #LINE_GAP} ticks.
 */
public final class Wariness {
	/** How often (ticks) the people are looked over. */
	static final int EVERY = 5;
	/** The states: none, something's off, looking. */
	public static final int NONE = 0, WARY = 1, LOOKING = 2;
	/** How many lines each state has (lang {@code wary.jaymoskingdoms.<state>.<n>}). */
	static final int HEED_LINES = 14, LOOK_LINES = 13, GIVE_UP_LINES = 14;
	/** The least time (ticks) between two of one person's lines, and how far they carry (blocks). */
	static final int LINE_GAP = 100;
	public static final double RANGE = 16.0;
	/** The chance a wary one says anything (the rest just stop and look). */
	static final float HEED_SAYS = 0.75F;

	/** On a person: their state now ({@link #WARY} or {@link #LOOKING}); none when absent. Synced to everyone, not saved. */
	public static final AttachmentType<Integer> POSE = AttachmentRegistry.create(JaymosKingdoms.id("wary_pose"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	/** Each person's state at the last look, and when they last said something. */
	private static final Map<Mob, int[]> WAS = new WeakHashMap<>();
	private static final Map<Mob, Long> SAID = new WeakHashMap<>();

	private Wariness() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Wariness::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			WAS.clear();
			SAID.clear();
		});
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		Senses.tracks().forEach((mob, track) -> {
			if (mob.isRemoved() || !(mob.level() instanceof ServerLevel level)) {
				return;
			}
			int now = state(mob, track);
			int[] was = WAS.get(mob);
			int before = was == null ? NONE : was[0];
			if (now == before) {
				return;
			}
			if (now == NONE) {
				WAS.remove(mob);
				mob.removeAttached(POSE);
			} else {
				WAS.put(mob, new int[] {now});
				mob.setAttached(POSE, now);
			}
			if (now == WARY && before == NONE && mob.getRandom().nextFloat() < HEED_SAYS) {
				say(level, mob, "heed", HEED_LINES);
			} else if (now == LOOKING) {
				say(level, mob, "look", LOOK_LINES);
			} else if (before == LOOKING && now != LOOKING && Senses.foeOf(mob) == null && !GuardWatch.lookingOver(mob)) {
				// they looked, and found no one
				say(level, mob, "give_up", GIVE_UP_LINES);
			}
		});
	}

	/** What {@code mob} shows now. */
	static int state(Mob mob, Senses.Track track) {
		if (!mob.isAlive() || mob.isSleeping() || mob.isNoAi() || Downed.isDowned(mob) || Senses.foeOf(mob) != null || !GuardWatch.person(mob)) {
			return NONE;
		}
		if (track.searching && track.spot != null) {
			return LOOKING;
		}
		Map.Entry<java.util.UUID, Float> suspect = GuardWatch.most(mob);
		if (track.heedLeft > 0 || suspect != null && suspect.getValue() >= GuardWatch.HEED) {
			return WARY;
		}
		return NONE;
	}

	/** {@code mob} says one of its {@code kind} lines, unless it spoke too lately. */
	private static void say(ServerLevel level, Mob mob, String kind, int lines) {
		long now = level.getGameTime();
		Long last = SAID.get(mob);
		if (last != null && now - last < LINE_GAP) {
			return;
		}
		SAID.put(mob, now);
		Speech.say(level, mob, Component.translatable("wary.jaymoskingdoms." + kind + "." + mob.getRandom().nextInt(lines)), Speech.WHITE, RANGE);
	}
}
