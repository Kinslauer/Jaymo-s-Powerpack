package com.jaymoskingdoms;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.component.SwingAnimation;
import org.jspecify.annotations.Nullable;

/**
 * Villagers' scenes with each other, and a town's talk about what a player did (docs/StoryQuests-Plan.md).
 *
 * <p><b>Scenes</b>: now and then two grown villagers near a player stop, turn to each other and have a few lines
 * between them: work, crops, the weather, a quarrel. The scenes are data files ({@code data/<ns>/scenes/*.json}, read
 * by {@link Tale}): who can have it (two trades, {@code *} for anyone), when (day, night, rain, any), and the lines.
 * Speech bubbles in their own tongue, a voice and a small gesture with each line; nothing is said to the player.
 *
 * <p><b>Town talk</b>: when a tale ends, or a town is held through the night, its people have things to say of it
 * ({@link #townTalk}). Each line is said once, by whoever of that town next sees the player near; if it went well the
 * first of them is a cheer from everyone about, if badly a shake of the head.
 *
 * <p><b>Gossip</b>: what a town has going round ({@link #gossip}: a crime, goods gone missing) is kept on the town for a
 * few days; any player near two of its folk hears them talk it over, once, and so does everyone standing near.
 */
public final class Overheard {
	// ---- tuning ----
	/** How often (ticks) scenes are looked at; each look, for each player, the chance one begins (about one every four minutes among folk). */
	static final int TICKS = 10, LOOK_TICKS = 100;
	static final float SCENE_CHANCE = 0.02F;
	/** Two villagers this near a player and this near each other can have a scene; it's dropped if they end up this far apart. */
	static final double SCENE_RANGE = 20.0, PAIR_RANGE = 10.0, PAIR_LOST = 14.0;
	/** They stand this near each other to talk; a line is heard this far. */
	static final double TALK_NEAR = 3.0, HEARD = 16.0;
	/** A line stays up this long (ticks), and this much longer for each letter; they have this long to walk to each other. */
	static final int LINE_TICKS = 50, LETTER_TICKS = 1, MEET_TICKS = 160;
	/** The same scene isn't had again until this many others have been; the same villager isn't in another for this long (ticks). */
	static final int REMEMBERED = 16, REST_TICKS = 20 * 90;
	/** Town talk: said to a player this near; one line each this long (ticks); a line unsaid after this many days is dropped; at most this many kept. */
	static final double TOWN_NEAR = 10.0, CHEER_RANGE = 14.0;
	static final int TOWN_GAP = 20 * 40, TOWN_DAYS = 12, TOWN_MOST = 24;

	/** A thing a town has to say to a player: whose town, the words, the last day it's worth saying, and whether it went badly. */
	record Talk(int faction, Component words, long until, boolean sour, boolean first) {
		static final Codec<Talk> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("faction").forGetter(Talk::faction),
				ComponentSerialization.CODEC.fieldOf("words").forGetter(Talk::words),
				Codec.LONG.fieldOf("until").forGetter(Talk::until),
				Codec.BOOL.optionalFieldOf("sour", false).forGetter(Talk::sour),
				Codec.BOOL.optionalFieldOf("first", false).forGetter(Talk::first))
			.apply(i, Talk::new));
	}

	static final AttachmentType<List<Talk>> TALK = AttachmentRegistry.create(JaymosKingdoms.id("town_talk"),
		builder -> builder.persistent(Talk.CODEC.listOf()).copyOnDeath());

	/** A scene two of a town owe a player ({@link #owe}): whose town, and its lines. */
	record Owed(int faction, List<String> lines) {
		static final Codec<Owed> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("faction").forGetter(Owed::faction),
				Codec.STRING.listOf().fieldOf("lines").forGetter(Owed::lines))
			.apply(i, Owed::new));
	}

	/**
	 * Gossip going round a town ({@link #gossip}): its id, whose town, the words (said by each of the two in turn), and the
	 * last day it's still talked of. Kept on the town, not on any player: whoever is near two of its folk hears it.
	 */
	record Gossip(String id, int faction, List<Component> said, long until, long from) {
		static final Codec<Gossip> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("id").forGetter(Gossip::id),
				Codec.INT.fieldOf("faction").forGetter(Gossip::faction),
				ComponentSerialization.CODEC.listOf().fieldOf("said").forGetter(Gossip::said),
				Codec.LONG.fieldOf("until").forGetter(Gossip::until),
				Codec.LONG.optionalFieldOf("from", 0L).forGetter(Gossip::from))
			.apply(i, Gossip::new));
	}

	/** Every town's gossip, on the overworld. */
	static final AttachmentType<List<Gossip>> GOSSIP = AttachmentRegistry.create(JaymosKingdoms.id("town_gossip"),
		builder -> builder.persistent(Gossip.CODEC.listOf()));
	/** Per player: the ids of the gossip they've heard (each is heard once). */
	static final AttachmentType<List<String>> HEARD_GOSSIP = AttachmentRegistry.create(JaymosKingdoms.id("town_gossip_heard"),
		builder -> builder.persistent(Codec.STRING.listOf()).copyOnDeath());
	/** At most this much gossip kept across all towns, and this many heard ids per player (the oldest go). */
	static final int GOSSIP_MOST = 48, HEARD_MOST = 96;

	static final AttachmentType<List<Owed>> OWED = AttachmentRegistry.create(JaymosKingdoms.id("town_scenes_owed"),
		builder -> builder.persistent(Owed.CODEC.listOf()).copyOnDeath());
	/** At most this many owed scenes are kept. */
	static final int OWED_MOST = 8;

	/** One line of a scene: who says it ({@code a} or {@code b}), and the words. */
	private record Line(String who, Component words) {
	}

	/** How often the one listening in a scene nods along to a line (Andy's pick d3). */
	static final float LISTENER_NODS = 0.5F;

	private static final class Scene {
		final Villager a, b;
		final List<Line> lines;
		int line = -1, next;
		final int until;
		/** The scene's colour: both of their words stand in boxes of it ({@link Chats}). */
		final int colour;

		Scene(Villager a, Villager b, List<Line> lines, int now) {
			this.a = a;
			this.b = b;
			this.lines = lines;
			this.colour = Chats.colour(a.getRandom());
			this.next = now + MEET_TICKS;
			this.until = now + MEET_TICKS;
		}
	}

	private static final List<Scene> SCENES = new ArrayList<>();
	private static final Deque<String> HAD = new ArrayDeque<>();
	private static final Map<UUID, Integer> RESTING = new HashMap<>(), TOLD_AT = new HashMap<>();

	private Overheard() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Overheard::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SCENES.clear();
			HAD.clear();
			RESTING.clear();
			TOLD_AT.clear();
		});
	}

	// ---- town talk ---------------------------------------------------------------------------------------------------------

	/** How far off a townsman can see a fight to talk of it after (Jaymo's Powers' Z Fighter fights). */
	static final double FIGHT_SEEN = 40.0;

	/**
	 * (Jaymo's Powers, Z Fighter beat sheet Z8) {@code player} fought at {@code at}: every settlement with a grown townsman
	 * who saw it (in sight of them, within {@link #FIGHT_SEEN}) talks of it in {@code lines} for the next days, as of any
	 * town talk. No one saw, nothing is said.
	 */
	public static void fightSeen(ServerPlayer player, net.minecraft.core.BlockPos at, List<Component> lines) {
		if (!(player.level() instanceof ServerLevel level) || lines.isEmpty()) {
			return;
		}
		java.util.Set<Integer> told = new java.util.HashSet<>();
		net.minecraft.world.phys.AABB around = new net.minecraft.world.phys.AABB(at).inflate(FIGHT_SEEN);
		for (Villager v : level.getEntitiesOfClass(Villager.class, around, v -> v.isAlive() && !v.isBaby() && !v.isSleeping() && v.hasLineOfSight(player))) {
			Faction f = Quests.settlement(level, v);
			if (f != null && told.add(f.id())) {
				townTalk(player, f.id(), lines, false);
			}
		}
	}

	/**
	 * (Jaymo's Powers, the Rival's Road) The folk of the settlement nearest {@code at} have {@code lines} to say to
	 * {@code player} when they next see them: a rival calling them a coward in its square, and the like.
	 */
	public static void townTalkNear(ServerPlayer player, net.minecraft.core.BlockPos at, List<Component> lines, boolean sour) {
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		Faction near = Tales.nearest(level.getServer(), at, null, false);
		if (near != null) {
			townTalk(player, near.id(), lines, sour);
		}
	}

	/**
	 * The folk of settlement {@code faction} have {@code lines} to say to {@code player} about something that ended
	 * ({@code sour}: badly), when they next see them.
	 */
	public static void townTalk(ServerPlayer player, int faction, List<Component> lines, boolean sour) {
		if (!(player.level() instanceof ServerLevel level) || lines.isEmpty()) {
			return;
		}
		List<Talk> talk = new ArrayList<>(player.getAttachedOrElse(TALK, List.of()));
		long until = Tales.day(level) + TOWN_DAYS;
		for (int i = 0; i < lines.size(); i++) {
			talk.add(new Talk(faction, lines.get(i), until, sour, i == 0));
		}
		while (talk.size() > TOWN_MOST) {
			talk.remove(0);
		}
		player.setAttached(TALK, List.copyOf(talk));
	}

	/**
	 * (A tale's aftermath, {@link TaleWays#later}) Two of settlement {@code faction} have {@code lines} to say to each
	 * other where {@code player} can hear, when two of them are next near: each line {@code a|words} or {@code b|words}.
	 */
	static void owe(ServerPlayer player, int faction, List<String> lines) {
		if (lines.isEmpty()) {
			return;
		}
		List<Owed> owed = new ArrayList<>(player.getAttachedOrElse(OWED, List.of()));
		owed.add(new Owed(faction, lines));
		while (owed.size() > OWED_MOST) {
			owed.remove(0);
		}
		player.setAttached(OWED, List.copyOf(owed));
	}

	/**
	 * Settlement {@code faction}'s folk have {@code said} going round (each line said by one of two of them in turn): for
	 * the next {@link #TOWN_DAYS} days, any player who comes near two of them hears it once, and so does everyone else
	 * standing near enough to see the words. How word of a crime gets about (Theft, CrimeWord), rather than a line of chat:
	 * the one who did it hears it, and so can anyone who'd warn them or come looking for them.
	 */
	public static void gossip(MinecraftServer server, int faction, List<Component> said) {
		gossip(server, faction, said, 0);
	}

	/** {@link #gossip}, first talked of {@code wait} days from now (the morning after, for {@code 1}). */
	public static void gossip(MinecraftServer server, int faction, List<Component> said, int wait) {
		if (said.isEmpty()) {
			return;
		}
		ServerLevel level = server.overworld();
		long today = Tales.day(level);
		List<Gossip> all = new ArrayList<>(level.getAttachedOrElse(GOSSIP, List.of()));
		all.add(new Gossip(UUID.randomUUID().toString(), faction, List.copyOf(said), today + wait + TOWN_DAYS, today + wait));
		while (all.size() > GOSSIP_MOST) {
			all.remove(0);
		}
		level.setAttached(GOSSIP, List.copyOf(all));
	}

	/** Gossip of a town near {@code player} they haven't heard yet, between two free folk of it near them: it begins. */
	private static void gossiped(ServerLevel level, ServerPlayer player, int tick) {
		ServerLevel overworld = level.getServer().overworld();
		List<Gossip> all = overworld.getAttachedOrElse(GOSSIP, List.of());
		if (all.isEmpty() || SCENES.stream().anyMatch(s -> s.a.distanceToSqr(player) < SCENE_RANGE * SCENE_RANGE * 4.0)) {
			return;
		}
		long today = Tales.day(overworld);
		if (all.stream().anyMatch(g -> g.until() < today)) {
			overworld.setAttached(GOSSIP, all.stream().filter(g -> g.until() >= today).toList());
			return;
		}
		List<String> heard = player.getAttachedOrElse(HEARD_GOSSIP, List.of());
		List<Villager> folk = level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(SCENE_RANGE), v -> free(v) && !v.isBaby());
		for (Gossip g : all) {
			if (heard.contains(g.id()) || g.from() > today) {
				continue;
			}
			Villager[] pair = pair(level, folk, g.faction());
			if (pair == null) {
				continue;
			}
			List<Line> lines = new ArrayList<>();
			for (int i = 0; i < g.said().size(); i++) {
				lines.add(new Line(i % 2 == 0 ? "a" : "b", g.said().get(i)));
			}
			SCENES.add(new Scene(pair[0], pair[1], lines, tick));
			RESTING.put(pair[0].getUUID(), tick);
			RESTING.put(pair[1].getUUID(), tick);
			// (everyone near enough to see the words has heard it, not just the one it began for)
			for (ServerPlayer near : level.players()) {
				if (near == player || near.distanceToSqr(pair[0]) <= SCENE_RANGE * SCENE_RANGE) {
					List<String> theirs = new ArrayList<>(near.getAttachedOrElse(HEARD_GOSSIP, List.of()));
					theirs.add(g.id());
					while (theirs.size() > HEARD_MOST) {
						theirs.remove(0);
					}
					near.setAttached(HEARD_GOSSIP, List.copyOf(theirs));
				}
			}
			return;
		}
	}

	/** Two of {@code folk} of settlement {@code faction} near enough each other to talk; or null. */
	private static Villager @Nullable [] pair(ServerLevel level, List<Villager> folk, int faction) {
		List<Villager> theirs = folk.stream().filter(v -> {
			Faction f = Quests.settlement(level, v);
			return f != null && f.id() == faction;
		}).toList();
		for (Villager a : theirs) {
			for (Villager b : theirs) {
				if (a != b && a.distanceToSqr(b) <= PAIR_RANGE * PAIR_RANGE) {
					return new Villager[] {a, b};
				}
			}
		}
		return null;
	}

	/** One who's died for good starts over: nobody has anything to say to them. */
	static void reborn(ServerPlayer player) {
		player.removeAttached(TALK);
		player.removeAttached(OWED);
		player.removeAttached(HEARD_GOSSIP);
	}

	/** The first scene owed to {@code player} that two free folk of its town near them can have now: it begins. */
	private static void owed(ServerLevel level, ServerPlayer player, int tick) {
		List<Owed> owed = player.getAttachedOrElse(OWED, List.of());
		if (owed.isEmpty() || SCENES.stream().anyMatch(s -> s.a.distanceToSqr(player) < SCENE_RANGE * SCENE_RANGE * 4.0)) {
			return;
		}
		List<Villager> folk = level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(SCENE_RANGE), v -> free(v) && !v.isBaby());
		for (Owed o : owed) {
			List<Villager> theirs = folk.stream().filter(v -> {
				Faction f = Quests.settlement(level, v);
				return f != null && f.id() == o.faction();
			}).toList();
			for (Villager a : theirs) {
				for (Villager b : theirs) {
					if (a == b || a.distanceToSqr(b) > PAIR_RANGE * PAIR_RANGE) {
						continue;
					}
					List<Line> lines = new ArrayList<>();
					for (String line : o.lines()) {
						int bar = line.indexOf('|');
						if (bar > 0) {
							lines.add(new Line(line.substring(0, bar), Component.literal(line.substring(bar + 1))));
						}
					}
					if (!lines.isEmpty()) {
						SCENES.add(new Scene(a, b, lines, tick));
						RESTING.put(a.getUUID(), tick);
						RESTING.put(b.getUUID(), tick);
					}
					List<Owed> left = new ArrayList<>(owed);
					left.remove(o);
					if (left.isEmpty()) {
						player.removeAttached(OWED);
					} else {
						player.setAttached(OWED, List.copyOf(left));
					}
					return;
				}
			}
		}
	}

	/** {@code v} is in a scene just now: {@link Routines} leaves them to it (a pastime is dropped, none taken up). */
	static boolean inScene(Villager v) {
		for (Scene s : SCENES) {
			if (s.a == v || s.b == v) {
				return true;
			}
		}
		return false;
	}

	private static boolean free(Villager v) {
		return v.isAlive() && !v.isBaby() && !v.isSleeping() && !v.isTrading() && !Downed.isDowned(v) && !McaCompat.busy(v) && TaleCast.cast(v) == null
			&& Rulers.target(v) == null && v.getVehicle() == null;
	}

	private static void voice(ServerLevel level, Villager v, net.minecraft.sounds.SoundEvent sound) {
		// (each has their own voice: a pitch from who they are)
		float pitch = 0.85F + (Math.floorMod(v.getUUID().hashCode(), 30)) / 100.0F;
		level.playSound(null, v.getX(), v.getY(), v.getZ(), sound, SoundSource.NEUTRAL, 0.7F, pitch);
	}

	private static void townTalk(ServerLevel level, ServerPlayer player, int tick) {
		List<Talk> talk = player.getAttachedOrElse(TALK, List.of());
		if (talk.isEmpty() || tick - TOLD_AT.getOrDefault(player.getUUID(), -TOWN_GAP) < TOWN_GAP || Downed.isDowned(player) || player.isSpectator()) {
			return;
		}
		long today = Tales.day(level);
		List<Talk> kept = new ArrayList<>(talk);
		kept.removeIf(t -> t.until() < today);
		Talk said = null;
		List<Villager> near = level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(TOWN_NEAR), v -> free(v) && v.hasLineOfSight(player));
		for (Villager v : near) {
			Faction f = Quests.settlement(level, v);
			if (f == null) {
				continue;
			}
			for (Talk t : kept) {
				if (t.faction() == f.id()) {
					said = t;
					break;
				}
			}
			if (said == null) {
				continue;
			}
			v.getNavigation().stop();
			Gestures.look(v, player.getEyePosition());
			Speech.tell(level, v, player, said.words(), said.sour() ? Speech.WHITE : Speech.GOLD);
			if (said.sour()) {
				// (a shake of the head)
				v.setUnhappyCounter(40);
				voice(level, v, SoundEvents.VILLAGER_NO);
			} else {
				v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				voice(level, v, SoundEvents.VILLAGER_YES);
				if (said.first()) {
					// (the first to say it, and everyone about joins in)
					for (Villager other : level.getEntitiesOfClass(Villager.class, v.getBoundingBox().inflate(CHEER_RANGE), o -> o != v && free(o))) {
						Gestures.look(other, player.getEyePosition());
						other.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
						voice(level, other, SoundEvents.VILLAGER_CELEBRATE);
					}
				}
			}
			break;
		}
		if (said != null) {
			kept.remove(said);
			TOLD_AT.put(player.getUUID(), tick);
		}
		if (kept.size() != talk.size()) {
			if (kept.isEmpty()) {
				player.removeAttached(TALK);
			} else {
				player.setAttached(TALK, List.copyOf(kept));
			}
		}
	}

	// ---- scenes ---------------------------------------------------------------------------------------------------------------

	private static String job(Villager v) {
		return BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value()).getPath();
	}

	private static boolean suits(String want, Villager v) {
		return want.equals("*") || want.equals(job(v));
	}

	private static boolean now(ServerLevel level, Villager at, String when) {
		return switch (when) {
			case "day" -> level.isBrightOutside() && !level.isRainingAt(at.blockPosition().above(2));
			case "night" -> level.isDarkOutside();
			case "rain" -> level.isRaining();
			default -> true;
		};
	}

	/** A scene {@code a} and {@code b} can have now that hasn't been had lately: its lines, each {who, words} with who {@code a} or {@code b} as they stand. */
	private static @Nullable Scene pick(ServerLevel level, Villager a, Villager b, int tick) {
		RandomSource random = level.getRandom();
		List<Map.Entry<String, JsonObject>> all = new ArrayList<>(Tale.scenes().entrySet());
		for (int n = all.size(); n > 0; n--) {
			Map.Entry<String, JsonObject> e = all.remove(random.nextInt(n));
			JsonObject scene = e.getValue();
			if (HAD.contains(e.getKey()) || !now(level, a, Tale.string(scene, "when", "any"))) {
				continue;
			}
			List<String> jobs = Tale.strings(scene.get("jobs"));
			String ja = jobs.size() == 2 ? jobs.get(0) : "*", jb = jobs.size() == 2 ? jobs.get(1) : "*";
			boolean straight = suits(ja, a) && suits(jb, b);
			if (!straight && !(suits(ja, b) && suits(jb, a))) {
				continue;
			}
			List<Line> lines = new ArrayList<>();
			JsonElement raw = scene.get("lines");
			if (raw instanceof JsonArray array) {
				for (JsonElement line : array) {
					if (line instanceof JsonArray pair && pair.size() == 2) {
						lines.add(new Line(pair.get(0).getAsString(), Component.literal(pair.get(1).getAsString())));
					}
				}
			}
			if (lines.isEmpty()) {
				continue;
			}
			HAD.addLast(e.getKey());
			while (HAD.size() > REMEMBERED) {
				HAD.removeFirst();
			}
			return straight ? new Scene(a, b, lines, tick) : new Scene(b, a, lines, tick);
		}
		return null;
	}

	private static void begin(ServerLevel level, ServerPlayer player, int tick) {
		List<Villager> folk = level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(SCENE_RANGE),
			v -> free(v) && tick - RESTING.getOrDefault(v.getUUID(), -REST_TICKS) >= REST_TICKS);
		if (folk.size() < 2) {
			return;
		}
		Villager a = folk.get(level.getRandom().nextInt(folk.size()));
		Villager b = null;
		for (Villager v : folk) {
			if (v != a && v.distanceToSqr(a) <= PAIR_RANGE * PAIR_RANGE && v.hasLineOfSight(a) && (b == null || v.distanceToSqr(a) < b.distanceToSqr(a))) {
				b = v;
			}
		}
		if (b == null) {
			return;
		}
		Scene scene = pick(level, a, b, tick);
		if (scene != null) {
			SCENES.add(scene);
			RESTING.put(a.getUUID(), tick);
			RESTING.put(b.getUUID(), tick);
		}
	}

	/** A scene's turn: they come together, then each line in its time, said to each other. False when it's over. */
	private static boolean play(ServerLevel level, Scene s, int tick) {
		if (!free(s.a) || !free(s.b) || s.a.distanceToSqr(s.b) > PAIR_LOST * PAIR_LOST || s.a.hurtTime > 0 || s.b.hurtTime > 0) {
			return false;
		}
		boolean together = s.a.distanceToSqr(s.b) <= TALK_NEAR * TALK_NEAR;
		if (s.line < 0) {
			if (!together) {
				if (tick > s.until) {
					return false;
				}
				if (tick % 20 == 0) {
					// (through their walk targets, so a pastime's walk (Routines) doesn't pull them on past each other)
					BehaviorUtils.setWalkAndLookTargetMemories(s.a, s.b, 0.6F, 1);
					BehaviorUtils.setWalkAndLookTargetMemories(s.b, s.a, 0.6F, 1);
				}
				return true;
			}
			s.next = tick;
		}
		for (Villager v : new Villager[] {s.a, s.b}) {
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			v.getNavigation().stop();
		}
		Gestures.look(s.a, s.b.getEyePosition());
		Gestures.look(s.b, s.a.getEyePosition());
		if (tick < s.next) {
			return true;
		}
		s.line++;
		if (s.line >= s.lines.size()) {
			return false;
		}
		Line line = s.lines.get(s.line);
		Villager speaker = line.who().equals("b") ? s.b : s.a;
		// (a line to translate reads as its key here: it only times the line and picks the gesture, and a key gets the plain one)
		String words = line.words().getString();
		// (Andy, 2026-12-03: talk between people in one colour, acted out: Chats)
		Speech.chat(level, speaker, line.words(), s.colour, HEARD);
		// a voice and a gesture to go with it: a shake of the head for a no, a nod for a yes, a laugh, a puzzled rub of the
		// head for a question, hands going for the rest
		String low = words.toLowerCase(java.util.Locale.ROOT);
		if (low.startsWith("no") || low.startsWith("never") || low.startsWith("not ")) {
			speaker.setUnhappyCounter(30);
			voice(level, speaker, SoundEvents.VILLAGER_NO);
			Chats.emote(level, speaker, Chats.Emote.SHAKE);
		} else if (low.startsWith("aye") || low.startsWith("yes") || low.startsWith("then ")) {
			voice(level, speaker, SoundEvents.VILLAGER_YES);
			Chats.emote(level, speaker, Chats.Emote.NOD);
		} else {
			voice(level, speaker, SoundEvents.VILLAGER_AMBIENT);
			Chats.emote(level, speaker, low.startsWith("ha") ? Chats.Emote.LAUGH : words.endsWith("?") ? Chats.Emote.RUB_HEAD : Chats.Emote.GESTURE);
		}
		// (Andy's pick d3) the one listening has turned to the speaker (above) and nods along now and then
		Villager listener = speaker == s.a ? s.b : s.a;
		if (!words.endsWith("?") && !low.startsWith("no") && !low.startsWith("never") && listener.getRandom().nextFloat() < LISTENER_NODS) {
			Chats.emote(level, listener, Chats.Emote.NOD);
		}
		s.next = tick + LINE_TICKS + words.length() * LETTER_TICKS;
		return true;
	}

	private static void tick(MinecraftServer server) {
		int tick = server.getTickCount();
		if (tick % TICKS != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		SCENES.removeIf(s -> !play(level, s, tick));
		if (tick % LOOK_TICKS != 0) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			townTalk(level, player, tick);
			owed(level, player, tick);
			gossiped(level, player, tick);
			if (level.getRandom().nextFloat() < SCENE_CHANCE && !player.isSpectator()
				&& SCENES.stream().noneMatch(s -> s.a.distanceToSqr(player) < SCENE_RANGE * SCENE_RANGE * 4.0)) {
				begin(level, player, tick);
			}
		}
	}
}
