package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.BlockPosTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-17, clip 12-56-55): "THE TALK STILL ISNT FOCUSED and skips over the subject often". He offered a wary man
 * coin for his name; the man was offended ("Who do you take me for? Put that away."), the talk shut, and seconds later the
 * man came out with the cold word he gives strangers for their name ("I've heard about your sort...") as if nothing had
 * passed between them. His picks:
 * <ul>
 * <li>c1: for a few minutes after a talk ({@link #FOLLOW_TICKS}), the next thing they say to you picks up what it was about
 * ({@link #followUp}): after a refused bribe "And keep your coin in your purse", after an insult a cold look, after a good
 * talk a warm nod. Their cold word for your name comes back only the next day ({@link #talkedToday}, {@link
 * Introductions#waryOpening}).</li>
 * <li>c2: one you've offended ends the talk, turns and walks off, and keeps their back to you a while, as after pestering
 * ({@link #offended}).</li>
 * </ul>
 * c3 (nothing else said aloud during a talk and just after) is {@link Conversations#hushed}.
 */
public final class AfterTalks {
	/** What a talk with someone was about, as they'll pick it up next. */
	public enum Subject {
		/** You offered them coin and they took offence. */
		BRIBE,
		/** You insulted them, quarrelled with them, or the talk cost you their regard. */
		INSULT,
		/** It went well: their regard rose. */
		WARM;

		String key() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/** How long after a talk (ticks) the next thing they say picks it up. */
	static final int FOLLOW_TICKS = 20 * 60 * 4;
	/** How many ways each subject is picked up. */
	static final int LINES = 4;
	/** (c2) How far an offended one walks off (blocks), how fast, and how often their back is turned to you (ticks). */
	static final int WALK_OFF = 8;
	static final float WALK_SPEED = 0.6F;
	static final int TURN_EVERY = 5;
	/** (c2) Their back stays turned while you're this near (blocks). */
	static final double TURN_NEAR = 10.0;

	/** What the talk was about, until when it's picked up. */
	private record Last(Subject subject, long until) {
	}

	/** (c2) Whose back is turned to whom, until when. */
	private record Turned(UUID player, long until) {
	}

	/** "who/player" → what their last talk was about. */
	private static final Map<String, Last> LAST = new HashMap<>();
	/** "who/player" → the game time their last talk ended, and the day it was. */
	private static final Map<String, long[]> ENDED = new HashMap<>();
	/** "who/player" → hearts gained (or lost) in the talk under way. */
	private static final Map<String, Integer> WARMTH = new HashMap<>();
	/** (c2) who → whom they've turned their back on. */
	private static final Map<UUID, Turned> TURNED = new HashMap<>();

	private AfterTalks() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(AfterTalks::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LAST.clear();
			ENDED.clear();
			WARMTH.clear();
			TURNED.clear();
		});
	}

	private static String key(Entity who, UUID player) {
		return who.getUUID() + "/" + player;
	}

	/**
	 * {@code player}'s talk with {@code who} is about {@code subject}: picked up the next time they speak to them, until
	 * {@code until}. A refused bribe or an insult outweighs a warm word.
	 */
	public static void about(ServerPlayer player, Entity who, Subject subject, long until) {
		String k = key(who, player.getUUID());
		Last was = LAST.get(k);
		long now = player.level().getGameTime();
		if (subject == Subject.WARM && was != null && was.subject != Subject.WARM && was.until > now) {
			return;
		}
		LAST.put(k, new Last(subject, until));
	}

	/** (from {@code McaHeartPopMixin}) {@code who}'s hearts for {@code playerId} moved by {@code by}: counted if they're talking. */
	public static void hearts(Entity who, UUID playerId, int by) {
		if (by == 0 || !(who.level() instanceof ServerLevel level)) {
			return;
		}
		ServerPlayer player = level.getServer().getPlayerList().getPlayer(playerId);
		if (player != null && Conversations.talking(player, who)) {
			WARMTH.merge(key(who, playerId), by, Integer::sum);
		}
	}

	/** {@code player}'s talk with {@code who} has ended (any way): remembered, and what it came to, for {@link #followUp}. */
	static void ended(ServerPlayer player, Mob who) {
		String k = key(who, player.getUUID());
		long now = player.level().getGameTime();
		ENDED.put(k, new long[] {now, Deeds.today(player.level().getServer())});
		Integer warmth = WARMTH.remove(k);
		if (warmth != null && warmth > 0) {
			about(player, who, Subject.WARM, now + FOLLOW_TICKS);
		} else if (warmth != null && warmth < 0 && !LAST.containsKey(k)) {
			about(player, who, Subject.INSULT, now + FOLLOW_TICKS);
		}
	}

	/** {@code player} has talked with {@code who} today: their cold word for a stranger's name doesn't come again till tomorrow. */
	public static boolean talkedToday(ServerPlayer player, Entity who) {
		long[] e = ENDED.get(key(who, player.getUUID()));
		return e != null && e[1] == Deeds.today(player.level().getServer());
	}

	/** {@code player}'s last talk with {@code who} ended after game time {@code since}. */
	public static boolean endedSince(ServerPlayer player, Entity who, long since) {
		long[] e = ENDED.get(key(who, player.getUUID()));
		return e != null && e[0] > since;
	}

	/**
	 * Andy's pick c1: what {@code who} says to {@code player} next, picking up their last talk, if it's fresh: once, then it's
	 * said. Null if there's nothing to pick up.
	 */
	public static @Nullable Component followUp(ServerPlayer player, LivingEntity who) {
		String k = key(who, player.getUUID());
		Last last = LAST.get(k);
		if (last == null) {
			return null;
		}
		LAST.remove(k);
		if (last.until < player.level().getGameTime()) {
			return null;
		}
		String line = "dialogue.chat.jaymoskingdoms.after_talk." + last.subject.key() + "." + who.getRandom().nextInt(LINES);
		return Dialects.trShared(who, line);
	}

	/** (c1) What {@code who} would pick up with {@code player}, without saying it yet. */
	public static boolean hasFollowUp(ServerPlayer player, Entity who) {
		Last last = LAST.get(key(who, player.getUUID()));
		return last != null && last.until >= player.level().getGameTime();
	}

	/**
	 * Andy's pick c2: {@code player} has offended {@code villager} ({@code subject}): they say {@code line} (null: it's said), the talk ends,
	 * they turn and walk off and keep their back to {@code player} ({@link Introductions#SHUN_TICKS}, as after pestering),
	 * and the next time they speak to them they pick it up ({@link #followUp}).
	 */
	public static void offended(ServerPlayer player, Villager villager, Subject subject, @Nullable Component line) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		McaCompat.endTalk(player, villager);
		Introductions.shunFor(player, villager, Introductions.SHUN_TICKS);
		about(player, villager, subject, now + Introductions.SHUN_TICKS + FOLLOW_TICKS);
		if (line != null) {
			// (the talk has closed: their answer goes over their head)
			Speech.sayTo(level, villager, player, line, Speech.YELLOW);
		}
		level.playSound(null, villager.getX(), villager.getY(), villager.getZ(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 0.8F, 0.85F);
		TURNED.put(villager.getUUID(), new Turned(player.getUUID(), now + Introductions.SHUN_TICKS));
		walkOff(villager, player);
	}

	/** {@code mob} walks a few blocks away from {@code from}. */
	private static void walkOff(PathfinderMob mob, ServerPlayer from) {
		Vec3 to = DefaultRandomPos.getPosAway(mob, WALK_OFF, 4, from.position());
		if (to == null) {
			return;
		}
		if (mob.getBrain().checkMemory(MemoryModuleType.WALK_TARGET, MemoryStatus.REGISTERED)) {
			mob.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(to, WALK_SPEED, 1));
			if (mob.getBrain().checkMemory(MemoryModuleType.LOOK_TARGET, MemoryStatus.REGISTERED)) {
				mob.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new BlockPosTracker(net.minecraft.core.BlockPos.containing(to).above()));
			}
		} else {
			mob.getNavigation().moveTo(to.x, to.y, to.z, WALK_SPEED * 1.6);
		}
	}

	/** (c2) Those who turned their back on someone look away from them while they're near. */
	private static void tick(MinecraftServer server) {
		if (TURNED.isEmpty() || server.getTickCount() % TURN_EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		for (Iterator<Map.Entry<UUID, Turned>> it = TURNED.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Turned> e = it.next();
			Turned t = e.getValue();
			Entity who = level.getEntity(e.getKey());
			ServerPlayer player = server.getPlayerList().getPlayer(t.player);
			if (t.until < now || !(who instanceof Mob mob) || !mob.isAlive() || player == null || player.level() != level) {
				it.remove();
				continue;
			}
			if (mob.distanceTo(player) > TURN_NEAR || Conversations.busy(mob)) {
				continue;
			}
			Vec3 away = mob.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
			if (away.lengthSqr() < 1.0E-4) {
				continue;
			}
			Vec3 at = mob.getEyePosition().add(away.normalize().scale(4.0));
			if (mob.getBrain().checkMemory(MemoryModuleType.LOOK_TARGET, MemoryStatus.REGISTERED)) {
				mob.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new BlockPosTracker(net.minecraft.core.BlockPos.containing(at)));
			}
			mob.getLookControl().setLookAt(at.x, at.y, at.z);
		}
	}
}
