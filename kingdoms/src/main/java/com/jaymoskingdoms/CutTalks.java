package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-10, after a guard's bout was lost to a monster at night): "if ever they stop a conversation, they could
 * seek you back out, or mention why it got cut when you talk again." His picks (c1-c10, all as suggested):
 * <ul>
 * <li>Any talk cut from outside ({@link Conversations}: a chat on the talk wheel, one of our talk boxes; or a question
 * someone came over to ask, {@link Approaches}) is remembered with what cut it ({@link Cause}).</li>
 * <li>Once it's over (the monster gone, the fire out, the alarm done, the fight over, them up and free, you too), and
 * within {@link #COME_TICKS} of that and {@link #COME_RANGE} of you, they walk back to you and name what cut it, in
 * their own voice ({@code cut_talk.jaymoskingdoms.back.<voice>.<cause>.<n>}). If it was you who was hurt, set upon or set
 * alight, they ask after you first. A question you never answered is put to you again as a hail ({@link
 * Approaches#cutOff}); one of a feature's own talk boxes comes back on the client ({@link Note#back}).</li>
 * <li>Busy with someone else, or in a screen, when they come: they wait near you while the time lasts.</li>
 * <li>Their bedtime, or you gone, or out of time: next time you talk ({@link #later}), they open with why it stopped,
 * for a day ({@link #MENTION_TICKS}).</li>
 * <li>No hearts change either way: it's nobody's fault. Walking off out of earshot isn't a cut (it stays walking off).</li>
 * </ul>
 */
public final class CutTalks {
	/** What pulled them away. */
	public enum Cause {
		MONSTER, FIRE, ALARM, FIGHT, HURT, BUSY, BEDTIME, SHOVED, OTHER;

		String key() {
			return this.name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/** How long after it's over they'll come back to you (ticks), and from how far (blocks). */
	static final int COME_TICKS = 20 * 120;
	static final double COME_RANGE = 40.0;
	/** Not over within this long (ticks), they leave it for next time. */
	static final int OVER_WAIT_TICKS = 20 * 60 * 5;
	/** How long the mention keeps for next time (ticks): a day. */
	static final long MENTION_TICKS = 24000L;
	/** Near enough to say it (blocks); near enough to wait for you while you're busy. */
	static final double SAY_RANGE = 3.0, WAIT_RANGE = 5.0;
	/** How often a cut is looked at (ticks). */
	static final int EVERY = 10;
	/** Lines for each voice and cause, coming back and next time; asking after you. */
	static final int BACK_LINES = 2, LATER_LINES = 2, YOU_LINES = 2;

	/** Server → player: {@code entityId}'s talk with you was cut ({@code back} false), or they've come back to it ({@code back} true). */
	public record Note(int entityId, boolean back) implements CustomPacketPayload {
		public static final Type<Note> TYPE = new Type<>(JaymosKingdoms.id("cut_talk"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Note> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Note::entityId, ByteBufCodecs.BOOL, Note::back, Note::new);

		@Override
		public Type<Note> type() {
			return TYPE;
		}
	}

	/** A cut talk: with whom, what cut it (and who or what did), whether it was you set upon, and what's to be put again. */
	private static final class Cut {
		final Mob mob;
		final UUID player;
		final Cause cause;
		final @Nullable Component what;
		final boolean you;
		/** A question they came over to ask, put to you again once they're back ({@link Approaches#cutOff}). */
		final @Nullable Predicate<ServerPlayer> reask;
		long at;
		long overAt = -1L;

		Cut(Mob mob, UUID player, Cause cause, @Nullable Component what, boolean you, @Nullable Predicate<ServerPlayer> reask, long at) {
			this.mob = mob;
			this.player = player;
			this.cause = cause;
			this.what = what;
			this.you = you;
			this.reask = reask;
			this.at = at;
		}
	}

	/** Left for next time: what cut it, and till when it's mentioned. */
	private record Mention(Cause cause, @Nullable Component what, boolean you, @Nullable Predicate<ServerPlayer> reask, long until) {
	}

	/** Player → the cut they're owed a return for (the latest). */
	private static final Map<UUID, Cut> CUTS = new HashMap<>();
	/** "villager/player" → what they'll mention next time you talk. */
	private static final Map<String, Mention> LATER = new HashMap<>();

	private CutTalks() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Note.TYPE, Note.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(CutTalks::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			Cut c = CUTS.remove(handler.player.getUUID());
			if (c != null) {
				mention(c, handler.player.level().getGameTime());
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			CUTS.clear();
			LATER.clear();
		});
	}

	/**
	 * {@code player}'s talk with {@code mob} was cut by {@code cause} ({@code what}: the monster or foe, if known;
	 * {@code you}: it was you hurt, set upon or set alight). A question they came over to ask goes with it.
	 */
	static void cut(ServerPlayer player, Mob mob, Cause cause, @Nullable Entity what, boolean you) {
		if (!(player.level() instanceof ServerLevel level) || !mob.isAlive()) {
			return;
		}
		Predicate<ServerPlayer> reask = Approaches.cutOff(player, mob);
		Component name = what == null ? null : what.getDisplayName();
		long now = level.getGameTime();
		if (ServerPlayNetworking.canSend(player, Note.TYPE)) {
			// (told before the talk's screen shuts, so a question in it is held, not answered as left: client AskHails)
			ServerPlayNetworking.send(player, new Note(mob.getId(), false));
		}
		Cut old = CUTS.remove(player.getUUID());
		if (old != null && old.mob != mob) {
			mention(old, now);
		}
		if (cause == Cause.BEDTIME) {
			// (their bed: not tonight; next time)
			LATER.put(pair(mob, player), new Mention(cause, name, you, reask, now + MENTION_TICKS));
			return;
		}
		CUTS.put(player.getUUID(), new Cut(mob, player.getUUID(), cause, name, you, reask, now));
	}

	/** {@code mob} is on their way back to someone over a cut talk (others leave them be for it). */
	static boolean returning(Mob mob) {
		for (Cut c : CUTS.values()) {
			if (c.mob == mob && c.overAt >= 0) {
				return true;
			}
		}
		return false;
	}

	private static void tick(MinecraftServer server) {
		if (CUTS.isEmpty() || server.getTickCount() % EVERY != 0) {
			return;
		}
		for (Iterator<Cut> it = CUTS.values().iterator(); it.hasNext(); ) {
			Cut c = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(c.player);
			Mob mob = c.mob;
			if (player == null || !mob.isAlive() || mob.isRemoved()) {
				it.remove();
				if (player != null || mob.isAlive()) {
					mention(c, mob.level().getGameTime());
				}
				continue;
			}
			if (!(mob.level() instanceof ServerLevel level)) {
				continue;
			}
			long now = level.getGameTime();
			if (RescueTalk.holdsComeback(mob, player, now)) {
				// (Andy's pick f1, 2026-12-17) got back on their feet by you: the thanks first, and this a few seconds after it
				c.at = now;
				if (c.overAt >= 0) {
					c.overAt = now;
				}
				continue;
			}
			if (mob.isSleeping()) {
				// (gone to bed since: next time)
				it.remove();
				mention(c, now);
				continue;
			}
			if (c.overAt < 0) {
				if (calm(level, mob, player)) {
					c.overAt = now;
				} else {
					if (now - c.at > OVER_WAIT_TICKS) {
						it.remove();
						mention(c, now);
					}
					continue;
				}
			} else if (!calm(level, mob, player)) {
				// (trouble again: they see to it, the time still running)
				if (now - c.overAt > COME_TICKS) {
					it.remove();
					mention(c, now);
				}
				continue;
			}
			if (now - c.overAt > COME_TICKS) {
				it.remove();
				mention(c, now);
				continue;
			}
			double d = mob.distanceTo(player);
			if (player.level() != level || d > COME_RANGE) {
				// (you're off: they don't go after you, but you may yet come back in time)
				continue;
			}
			boolean busy = busy(player, mob);
			if (d > (busy ? WAIT_RANGE : SAY_RANGE)) {
				Approaches.walk(mob, player);
				continue;
			}
			Approaches.hold(mob, player);
			if (busy) {
				// (you're talking with someone, or in a screen: they wait by you)
				continue;
			}
			it.remove();
			back(level, player, c);
		}
		if (server.getTickCount() % (EVERY * 600) == 0) {
			long now = Factions.level(server).getGameTime();
			LATER.values().removeIf(m -> now > m.until());
		}
	}

	/** It's over for {@code mob} and {@code player}: nothing on them, nothing near, both up and free. */
	private static boolean calm(ServerLevel level, Mob mob, ServerPlayer player) {
		if (mob.isOnFire() || PowersCompat.outOfPlay(mob) || Captives.bound(mob) || Comrades.target(mob) != null || GuardCries.crying(mob)
			|| FireAlarm.alarmed(mob) || Emergencies.in(mob) || Conversations.danger(mob, player)) {
			return false;
		}
		if (mob instanceof PathfinderMob pm) {
			TalkBusy.Why why = TalkBusy.why(pm, player);
			if (why != null && why != TalkBusy.Why.TALK) {
				return false;
			}
		}
		return !player.isOnFire() && !PowersCompat.outOfPlay(player) && !Approaches.fighting(player) && !Emergencies.near(level, player.position());
	}

	/** {@code player} can't be come to just now: talking with someone, in a screen, carried off, or {@code mob} is talking with someone. */
	private static boolean busy(ServerPlayer player, Mob mob) {
		return Conversations.busy(player) || Approaches.engaged(player.getUUID()) || player.containerMenu != player.inventoryMenu
			|| Approaches.unreachable(player) || Conversations.busy(mob) || mob instanceof PathfinderMob pm && McaCompat.busy(pm);
	}

	/** They're back with {@code player}: what cut it, after you if it was you, then what they'd asked, put again. */
	private static void back(ServerLevel level, ServerPlayer player, Cut c) {
		LATER.remove(pair(c.mob, player));
		RandomSource random = level.getRandom();
		Component line = line("back", BACK_LINES, player, c.mob, c.cause, c.what, c.you, random);
		Speech.sayTo(level, c.mob, player, line, Speech.WHITE);
		if (TalkThreads.has(c.mob, player, RescueTalk.KIND)) {
			// (their thanks and offer are the question put to you just now: the old one isn't put back over it)
			return;
		}
		if (c.reask != null && c.reask.test(player)) {
			return;
		}
		if (ServerPlayNetworking.canSend(player, Note.TYPE)) {
			// (one of a feature's talk boxes, cut: it comes back on the client as the hail it was)
			ServerPlayNetworking.send(player, new Note(c.mob.getId(), true));
		}
	}

	/** {@code c} is left for next time. */
	private static void mention(Cut c, long now) {
		if (!c.mob.isAlive()) {
			return;
		}
		String key = c.mob.getUUID() + "/" + c.player;
		LATER.put(key, new Mention(c.cause, c.what, c.you, c.reask, now + MENTION_TICKS));
	}

	private static String pair(Entity mob, ServerPlayer player) {
		return mob.getUUID() + "/" + player.getUUID();
	}

	/**
	 * Next time {@code player} talks to {@code who} after a cut they didn't come back for: why it stopped (taken, so said
	 * once), or null. A cut question of theirs is left for {@link #onUse} (a right click on them).
	 */
	static @Nullable Component later(ServerPlayer player, LivingEntity who) {
		String key = pair(who, player);
		Mention m = LATER.get(key);
		if (m == null || m.reask() != null) {
			return null;
		}
		LATER.remove(key);
		if (who.level().getGameTime() > m.until()) {
			return null;
		}
		return line("later", LATER_LINES, player, who, m.cause(), m.what(), m.you(), who.getRandom());
	}

	/**
	 * A right click on {@code who} after a cut they never came back to: why it stopped, and a question of theirs cut short
	 * put again as a hail ({@link Approaches#cutOff}); true if the click is taken for it. On an MCA villager with no
	 * question left over, their talk opens on why instead ({@link #later}, {@code McaBridge.cutOpening}).
	 */
	static boolean onUse(ServerLevel level, ServerPlayer player, LivingEntity who) {
		String key = pair(who, player);
		Mention m = LATER.get(key);
		if (m == null || m.reask() == null && McaCompat.isMca(who)) {
			return false;
		}
		LATER.remove(key);
		if (level.getGameTime() > m.until()) {
			return false;
		}
		Speech.sayTo(level, who, player, line("later", LATER_LINES, player, who, m.cause(), m.what(), m.you(), level.getRandom()), Speech.WHITE);
		// (a question again: the click is taken for it; else it goes on to whatever it does on them)
		return m.reask() != null && m.reask().test(player);
	}

	/** The words: in their voice, naming the cause; asking after you first if it was you. */
	private static Component line(String when, int lines, ServerPlayer player, LivingEntity who, Cause cause, @Nullable Component what,
		boolean you, RandomSource random) {
		String voice = voice(player, who);
		Component it = what != null ? what : Component.translatable("cut_talk.jaymoskingdoms.something." + cause.key());
		Component line = Component.translatable("cut_talk.jaymoskingdoms." + when + "." + voice + "." + cause.key() + "." + random.nextInt(lines), it,
			Recollections.nameTo(player, who));
		if (!you) {
			return line;
		}
		Component ok = Component.translatable("cut_talk.jaymoskingdoms.you_ok." + voice + "." + random.nextInt(YOU_LINES), it);
		return Component.translatable("cut_talk.jaymoskingdoms.and", ok, line);
	}

	/** Warm (a gentle, timid, odd soul or a child), cold (sharp, or cold to you), or a guard's. */
	static String voice(ServerPlayer player, LivingEntity who) {
		if (Downed.isGuard(who) && !who.isBaby()) {
			return "guard";
		}
		String tone = Replies.tone(player, who);
		return "sharp".equals(tone) || "cold".equals(tone) ? "cold" : "warm";
	}
}
