package com.jaymoskingdoms;

import com.jaymoskingdoms.WarData.War;
import com.jaymoskingdoms.night.vampires.Accusations;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * The meeting of the rulers at the island cathedral, by Andy's picks of 2026-12-24: "every 30 days the rulers of kingdoms come
 * for three days of talks; wars can end and alliances begin there, and you may speak if you rule".
 * <ul>
 * <li>Every {@value #EVERY} days, for {@value #DAYS}. It meets whether or not anyone has found the island: what comes of it is
 * news everywhere. On the second day each war between realms may end ({@link #PEACE}); on the third, two realms with no
 * quarrel may pledge aid to each other ({@link #PACT}).</li>
 * <li>With a player there, up to {@value #GUESTS} of the rulers stand in its hall, in their own crowns, and go home when it is
 * over. They are only seen there: each realm keeps its ruler on its throne.</li>
 * <li><b>Speaking</b>: a player who wears a crown may ask any of them, or any priest there, for the floor: once in a meeting
 * to ask for a war's end, and once to offer one of the realms a pact. How well they are thought of decides it.</li>
 * </ul>
 * Kept in the Overworld attachment {@code far_council}.
 */
final class Council {
	static final int EVERY = 30, DAYS = 3, GUESTS = 6;
	/** The chance each war has of ending there by itself, and of two realms finding each other. */
	private static final float PEACE = 0.4F, PACT = 0.6F;
	/** A player's word: the chance it is taken at a middling name, and what a hundred points of name add. */
	private static final float WORD = 0.3F, NAME = 0.1F, OWN_WAR = 0.35F;
	private static final double SEEN = 96.0;
	private static final int LINES = 4;
	private static final String ROLE = "council";

	/** Which meeting was last begun, how many of its days have been dealt with, and who has used their word in it. */
	record State(long meeting, int dealt, List<String> spoken) {
		static final State NONE = new State(0L, DAYS, List.of());
		static final Codec<State> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.LONG.fieldOf("meeting").forGetter(State::meeting),
			Codec.INT.fieldOf("dealt").forGetter(State::dealt),
			Codec.STRING.listOf().optionalFieldOf("spoken", List.of()).forGetter(State::spoken)).apply(i, State::new));
	}

	static final AttachmentType<State> STATE = AttachmentRegistry.create(JaymosKingdoms.id("far_council"), builder -> builder.persistent(State.CODEC));

	private Council() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Council::tick);
		FarFolk.role(ROLE, Council::talk);
	}

	static State state(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(STATE, State.NONE);
	}

	/** The usual thirty-day sitting is on today. */
	static boolean regularSitting(MinecraftServer server) {
		long day = Production.day(server);
		return day >= EVERY && day % EVERY < DAYS;
	}

	/** The rulers are met today, either for their usual sitting or an emergency one ({@link SkyCouncil}). */
	static boolean sitting(MinecraftServer server) {
		return regularSitting(server) || SkyCouncil.sitting(server);
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = server.overworld();
		if (level.getGameTime() % 100 != 57) {
			return;
		}
		long day = Production.day(server), meeting = day / EVERY;
		boolean regular = regularSitting(server);
		if (regular && !Factions.all(server).isEmpty()) {
			State s = state(server);
			if (s.meeting() != meeting) {
				s = new State(meeting, 0, List.of());
			}
			int today = (int)(day % EVERY);
			if (s.dealt() <= today) {
				deal(server, level, today);
				s = new State(meeting, today + 1, s.spoken());
			}
			if (!s.equals(state(server))) {
				level.setAttached(STATE, s);
			}
		}
		guests(level, regular || SkyCouncil.sitting(server));
	}

	/** What comes of day {@code today} of the meeting by itself. */
	static void deal(MinecraftServer server, ServerLevel level, int today) {
		List<Faction> heads = Wars.heads(server);
		if (heads.size() < 2) {
			return;
		}
		if (today == 0) {
			KingdomEvents.announce(server, Component.translatable("message.jaymoskingdoms.council.met." + level.getRandom().nextInt(LINES)).withStyle(ChatFormatting.GOLD));
		} else if (today == 1) {
			for (War war : new ArrayList<>(WarData.book(server).wars())) {
				if (level.getRandom().nextFloat() < PEACE && !players(server, war)) {
					peace(server, war);
				}
			}
		} else if (level.getRandom().nextFloat() < PACT) {
			List<Faction> free = new ArrayList<>(heads.stream().filter(f -> Crowns.sovereign(server, f) == null && Wars.warsOf(server, f.id()).isEmpty()).toList());
			Collections.shuffle(free, new Random(level.getRandom().nextLong()));
			for (int i = 0; i < free.size(); i++) {
				for (int j = i + 1; j < free.size(); j++) {
					if (free.get(i).relation(free.get(j).id()) == Relation.NEUTRAL && !Treaties.any(server, free.get(i), free.get(j))) {
						pact(server, free.get(i), free.get(j));
						return;
					}
				}
			}
		}
	}

	/** A player rules one of the sides: their war ends by their own word, not over their head. */
	private static boolean players(MinecraftServer server, War war) {
		return ruled(server, war.attacker().principal()) || ruled(server, war.defender().principal());
	}

	private static boolean ruled(MinecraftServer server, int id) {
		Faction f = Factions.get(server, id);
		return f != null && Crowns.sovereign(server, f) != null;
	}

	private static void peace(MinecraftServer server, War war) {
		Wars.end(server, war, Component.translatable("message.jaymoskingdoms.council.peace", Wars.name(server, war.attacker().principal()),
			Wars.name(server, war.defender().principal())));
	}

	private static void pact(MinecraftServer server, Faction a, Faction b) {
		Relations.set(server, a.id(), b.id(), Relation.ALLIED);
		Treaties.sign(server, a, b, Treaties.Kind.AID, a.id());
		KingdomEvents.announce(server, Component.translatable("message.jaymoskingdoms.council.pact", a.name(), b.name()).withStyle(ChatFormatting.GOLD));
	}

	// ---- who is there --------------------------------------------------------------------------------------------------

	/** With a player about the cathedral, the rulers are in its hall while they meet, and gone after. */
	private static void guests(ServerLevel level, boolean sitting) {
		MinecraftServer server = level.getServer();
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || !FarRealms.sacred(server, f) || !Raids.playerNear(level, f.seat(), SEEN) || !level.isPositionEntityTicking(f.seat())) {
				continue;
			}
			List<Villager> here = level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(SEEN), v -> ROLE.equals(FarFolk.roleOf(v)));
			if (!sitting) {
				here.forEach(v -> v.discard());
				continue;
			}
			Castle.Keep keep = Factions.keep(server, f.id());
			if (!here.isEmpty() || keep == null) {
				continue;
			}
			int i = 0;
			for (Faction realm : attending(server, f)) {
				double turn = Math.PI * 2.0 * i++ / GUESTS;
				BlockPos about = keep.hall().offset((int)Math.round(Math.cos(turn) * 3.0), 0, (int)Math.round(Math.sin(turn) * 3.0));
				Villager v = FarFolk.person(level, about, 4, ROLE + "|" + realm.id(), null, Rulers.queen(realm));
				if (v != null) {
					Rulers.fit(v, Folk.KING, realm);
					Heritage.Kind blood = Rulers.blood(realm);
					if (blood != null) {
						VillagerHeritage.born(v, blood, null);
					}
				}
			}
		}
	}

	/** Whose rulers have come: the greatest of the realms. */
	static List<Faction> attending(MinecraftServer server, Faction cathedral) {
		return Wars.heads(server).stream().filter(f -> f.id() != cathedral.id() && Crowns.sovereign(server, f) == null)
			.sorted(Comparator.comparingInt((Faction f) -> -Wars.army(server, f.id())).thenComparingInt(Faction::id)).limit(GUESTS).toList();
	}

	// ---- the floor -----------------------------------------------------------------------------------------------------

	/** A visiting ruler (or a priest of the cathedral) spoken to: one who wears a crown may have the floor; in an emergency sitting anyone may speak on the sky. */
	static void talk(ServerLevel level, ServerPlayer p, Villager who, String role) {
		MinecraftServer server = level.getServer();
		boolean regular = regularSitting(server), emergency = SkyCouncil.sitting(server);
		if (!regular && !emergency) {
			Speech.sayTo(level, who, p, Component.translatable("talk.jaymoskingdoms.council.later", (int)(EVERY - Production.day(server) % EVERY)), Speech.WHITE);
			return;
		}
		Faction mine = Crowns.crownOf(server, p.getUUID());
		List<Menus.Choice> choices = new ArrayList<>();
		if (emergency) {
			SkyCouncil.offer(level, p, who, choices);
		}
		if (regular) {
			if (mine == null && choices.isEmpty()) {
				Speech.sayTo(level, who, p, Component.translatable("talk.jaymoskingdoms.council.crownless." + level.getRandom().nextInt(LINES)), Speech.WHITE);
				return;
			}
			if (mine != null) {
				State s = state(server);
				String id = p.getStringUUID();
				if (!s.spoken().contains("peace:" + id)) {
					for (War war : WarData.book(server).wars().stream().limit(4).toList()) {
						choices.add(Menus.Choice.of(Component.translatable("menu.jaymoskingdoms.council.peace", Wars.name(server, war.attacker().principal()),
							Wars.name(server, war.defender().principal())), q -> speakPeace(level, q, who, war)));
					}
				}
				if (!s.spoken().contains("pact:" + id)) {
					Faction hall = Factions.at(server, level, who.blockPosition());
					for (Faction f : hall == null ? List.<Faction>of() : attending(server, hall)) {
						if (f.id() != mine.id() && mine.relation(f.id()) != Relation.ALLIED && Wars.between(server, mine.id(), f.id()) == null && choices.size() < 8) {
							choices.add(Menus.Choice.of(Component.translatable("menu.jaymoskingdoms.council.pact", f.name()), q -> speakPact(level, q, who, f.id())));
						}
					}
				}
			}
		}
		if (choices.isEmpty()) {
			Speech.sayTo(level, who, p, Component.translatable("talk.jaymoskingdoms.council.heard"), Speech.WHITE);
			return;
		}
		choices.add(Menus.Choice.of(Component.translatable("menu.jaymoskingdoms.far.leave"), q -> {
		}));
		Menus.askNow(p, who, Component.translatable("talk.jaymoskingdoms.council.floor." + level.getRandom().nextInt(LINES)), List.of(), choices);
	}

	private static void used(MinecraftServer server, String word) {
		State s = state(server);
		List<String> spoken = new ArrayList<>(s.spoken());
		spoken.add(word);
		server.overworld().setAttached(STATE, new State(s.meeting(), s.dealt(), List.copyOf(spoken)));
	}

	/** The chance the realms named take {@code p}'s word. */
	static float word(ServerPlayer p, int... realms) {
		int name = 0;
		for (int id : realms) {
			name += Reputation.get(p, id);
		}
		return Math.clamp(WORD + NAME * name / Math.max(1, realms.length) / 100.0F, 0.05F, 0.95F);
	}

	private static boolean may(MinecraftServer server, ServerPlayer p, String word) {
		return regularSitting(server) && Crowns.crownOf(server, p.getUUID()) != null && !state(server).spoken().contains(word + p.getStringUUID());
	}

	static void speakPeace(ServerLevel level, ServerPlayer p, LivingEntity who, War asked) {
		MinecraftServer server = level.getServer();
		Optional<War> war = WarData.book(server).wars().stream().filter(w -> w.id() == asked.id()).findFirst();
		if (!may(server, p, "peace:") || war.isEmpty()) {
			return;
		}
		used(server, "peace:" + p.getStringUUID());
		Faction mine = Crowns.crownOf(server, p.getUUID());
		int a = war.get().attacker().principal(), d = war.get().defender().principal();
		// (a side the player rules has their own word already)
		boolean own = mine != null && Wars.sideOf(server, war.get(), mine.id()) >= 0;
		float chance = own ? word(p, mine != null && Wars.onSide(server, mine.id(), a) ? d : a) + OWN_WAR : word(p, a, d);
		boolean another = !own && players(server, war.get());
		boolean taken = !another && level.getRandom().nextFloat() < chance;
		Speech.sayTo(level, who, p, Component.translatable("talk.jaymoskingdoms.council." + (taken ? "taken." : "refused.") + level.getRandom().nextInt(LINES)), Speech.GOLD);
		if (taken) {
			peace(server, war.get());
		}
	}

	static void speakPact(ServerLevel level, ServerPlayer p, LivingEntity who, int with) {
		MinecraftServer server = level.getServer();
		Faction mine = Crowns.crownOf(server, p.getUUID()), other = Factions.get(server, with);
		if (!may(server, p, "pact:") || mine == null || other == null || other.fallen()) {
			return;
		}
		used(server, "pact:" + p.getStringUUID());
		boolean taken = level.getRandom().nextFloat() < word(p, with);
		Speech.sayTo(level, who, p, Component.translatable("talk.jaymoskingdoms.council." + (taken ? "taken." : "refused.") + level.getRandom().nextInt(LINES)), Speech.GOLD);
		if (taken) {
			pact(server, mine, other);
		}
	}

	/** Whether {@code v} is a priest one may ask for the floor. */
	static @Nullable String asks(ServerLevel level, Villager v) {
		return Accusations.priest(v) && sitting(level.getServer()) && FarRealms.sacred(level.getServer(), Factions.at(level.getServer(), level, v.blockPosition())) ? ROLE : null;
	}
}
