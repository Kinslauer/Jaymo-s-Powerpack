package com.jaymoskingdoms;

import com.jaymoskingdoms.nether.Hornkin;
import com.jaymoskingdoms.night.vampires.NightbornBlood;
import com.jaymoskingdoms.player.skills.FeatsTrade;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.20) Tongues. The land is split into language regions by its climate ({@link Climate}): every settlement speaks
 * the tongue of the land its seat stands in, and you grew up speaking the tongue of the land where the world's spawn is.
 * With folk whose tongue you don't speak you can only do simple things: trade, give gifts, hug, play with children,
 * beckon them to follow or stay, pay a toll, hand in a finished errand. Anything that needs words (chatting, jokes,
 * stories, rumours, flirting, hiring, quests, their questions, a court wizard's respec, explaining your tail) is out,
 * and whatever they say comes out as words you don't know ({@link #garble}, over their heads and on their screens).
 *
 * <p>You learn a tongue by living among it: time spent near its speakers ({@link #IMMERSION_TICKS}) and each trade with
 * one of them add to it, and at {@link #FLUENT} you speak it. You keep learning after that, and the locals comment on
 * your accent as it improves, until at {@link #NATIVE} you sound born to it. Your own family (MCA spouse, children, parents) always
 * understands you, and you speak the tongue of any realm you're sworn to.
 */
public final class Languages {
	/** The tongues. Saved by name: rename none. */
	public enum Tongue {
		/** The temperate heartlands: plains, forests, meadows. */
		COMMON("an", "el", "dor", "wyn", "ber", "ith", "al", "mar", "en", "los", "ta", "ren", "gal", "fen"),
		/** Taiga and snow. */
		NORTHERN("skal", "hjor", "vik", "dun", "gr", "ulf", "ey", "rak", "thor", "ka", "sig", "vor", "hr", "ja"),
		/** Desert, badlands and savanna. */
		SOUTHERN("al", "ra", "sha", "qir", "zan", "mu", "har", "bek", "dah", "im", "sul", "fa", "az", "ib"),
		/** Jungle and swamp. */
		WILDWOOD("ko", "tla", "ua", "xi", "pa", "teo", "mak", "nu", "ich", "hu", "za", "ama", "ok", "il"),
		/** The cherry groves. */
		BLOSSOM("ka", "shi", "ro", "mei", "ten", "yu", "sa", "hon", "ri", "ko", "na", "jin", "ha", "mo"),
		/** (medieval picks) The old age's tongue, spoken now only by its descendants in the ruins ({@code oldage/RuinFolk}). */
		OLD("ush", "anu", "mer", "teh", "ka", "sar", "ith", "khe", "nam", "ur", "eb", "zu", "til", "ash"),
		/**
		 * (Andy 2026-12-12, pick "vile=own") The orcs' own tongue, wherever their camp stands: an orc-born speaks only it
		 * ({@link #bloodTongue}), and one raised in an orc camp grew up speaking it ({@link #RAISED}).
		 */
		ORCISH("grak", "uz", "mog", "gul", "dak", "rr", "oth", "ug", "naz", "krug", "bo", "zog", "gash", "dur"),
		/** (Andy 2026-12-12, pick "vile=own") The Hornkin's own tongue, the Nether's bull-folk: a Hornkin-born speaks only it. */
		HORNKIN("ghor", "ar", "mekh", "bra", "tuu", "kh", "zhar", "oom", "rha", "dun", "ek", "hra", "bel", "uur");

		final String[] syllables;

		Tongue(String... syllables) {
			this.syllables = syllables;
		}

		public String id() {
			return this.name().toLowerCase(Locale.ROOT);
		}

		public Component title() {
			return Component.translatable("language.jaymoskingdoms." + this.id());
		}

		public static @Nullable Tongue parse(String id) {
			for (Tongue t : values()) {
				if (t.id().equals(id)) {
					return t;
				}
			}
			return null;
		}

		/** The tongue spoken in {@code climate}. */
		static Tongue of(Climate climate) {
			return switch (climate) {
				case TAIGA, SNOWY -> NORTHERN;
				case DESERT, BADLANDS, SAVANNA -> SOUTHERN;
				case JUNGLE, SWAMP -> WILDWOOD;
				case CHERRY -> BLOSSOM;
				default -> COMMON;
			};
		}
	}

	/**
	 * MCA's buttons that need no words: trading, a gift, beckoning them to follow or stay or move, riding, picking up a
	 * little one, and (for your own hires and family) their pack and armour. Everything else is asked aloud.
	 */
	public static final Set<String> SIMPLE_COMMANDS = Set.of(
		// (0.7.454) goods pointed at and emeralds held out, from the Interact page now (InteractActions)
		InteractActions.COMMAND + InteractActions.WARES, InteractActions.COMMAND + InteractActions.TRIBUTE,
		"trade", "gift", "follow", "stay", "move", "ridehorse", "pick_up", "inventory", "armor",
		"slap",
		// (Andy's pick h4, 2026-12-18) the way to their home: they point, and the rest is in their tongue (HomeWay)
		Directions.COMMAND + HomeWay.KEY);
	/** MCA's talk menu: what can be done without words (a hug, a kiss, rock-paper-scissors, (0.7.204) a handshake), and the greetings that lead to it. */
	static final Set<String> SIMPLE_ANSWERS = Set.of("hug", "kiss", "rock_paper_scissor", Introductions.HANDSHAKE,
		// (0.7.424) a blade pressed closer, a hand let go, the blow: no words needed
		Questioning.THREATEN, Questioning.STARE, Questioning.SPARE, Questioning.FINISH,
		// (0.7.425) goods pointed at and emeralds held out
		Pedlars.WARES_ANSWER, Pedlars.TRIBUTE_ANSWER, ForestRangers.CLOAK_ANSWER, ForestRangers.CHARM_ANSWER,
		// (0.7.254) thanks need no words
		SharedHistory.THANK, SharedHistory.THANK_FED,
		// (Andy's pick l6) a shrug at what they said
		Replies.ANSWER_PREFIX + Replies.FOREIGN,
		// (0.7.449) why they came over: they can show you
		ComingOver.ANSWER,
		// the Elder's offer: a neck bared or a back turned says it plainly
		NightbornBlood.YES, NightbornBlood.NO);
	static final Set<String> SIMPLE_QUESTIONS = Set.of("root", "first", "greet", "hug", "kiss", "rock_paper_scissor");

	/** Learning: what speaking a tongue takes; what each stretch among its speakers and each trade with one adds. */
	public static final int FLUENT = 100;
	/**
	 * (Andy's pick l5, 2026-12-18) Halfway to fluent, wordy talk opens (questions, quests, hiring, chat), as with the
	 * illager tongue ({@link IllagerTongue#TALK_FROM}); what they say is still heard word by word until {@link #FLUENT}.
	 */
	public static final int TALK_FROM = 50;
	/**
	 * (Andy's picks l1-l3) A line heard word by word ({@link TongueWords}): args the tongue's id, the hearer's points, the
	 * line, and gibberish for a client without the mod (the keys' English text). {@link #FOREIGN_LINE} under
	 * {@link #TALK_FROM}, where nothing said can be answered ({@code Replies.FOREIGN}); {@link #PARTIAL_LINE} from there.
	 */
	public static final String FOREIGN_LINE = "language.jaymoskingdoms.foreign_line", PARTIAL_LINE = "language.jaymoskingdoms.partial_line";
	/**
	 * (Accent) Learning goes on past fluent: at {@link #NATIVE} you sound born to it. The locals remark on your accent from
	 * {@link #ACCENT_FROM} points (a stumbling try at their words) until then, by tier: halting, broken, thick, slight.
	 */
	public static final int NATIVE = 200, ACCENT_FROM = 50;
	/** How far an illager-born grew up into the land's tongue ({@link #homeStart}): half of speaking it. */
	static final int ILLAGER_BORN_HOME = FLUENT / 2;
	static final int[] ACCENT_TIERS = {50, 75, 100, 150};
	static final String[] ACCENTS = {"halting", "broken", "thick", "slight"};
	/** Lines per accent tier (lang {@code language.jaymoskingdoms.accent.<tier>.<n>}), and for sounding native. */
	static final int ACCENT_LINES = 4, NATIVE_LINES = 3;
	/** A remark on your accent: the chance each immersion minute, and the least time between two (ticks). */
	static final float ACCENT_CHANCE = 0.3F;
	static final int ACCENT_GAP = 20 * 60 * 5;
	static final int IMMERSION_TICKS = 20 * 60, IMMERSION_POINTS = 1, TRADE_POINTS = 2;
	/** How many times as quick a captive in chains picks up the tongue round them. */
	static final int CAPTIVE_EARS = 2;
	/** How near a speaker must be for the time to count (blocks). */
	static final double IMMERSION_RANGE = 24.0;
	/** You're told how far along you are at every this many points. */
	static final int PROGRESS_STEP = 25;
	/** How often (ticks) you're reminded that you don't speak a tongue, when it gets in your way. */
	static final int REMIND_TICKS = 20 * 20;
	/** How long a speaker's tongue is remembered before it's looked up again (ticks: they may move house). */
	static final int SPEAKER_CACHE_TICKS = 20 * 30;
	/** Gibberish: how many words (at least, plus up to), and syllables a word (at least, plus up to). */
	static final int WORDS = 3, WORDS_SPREAD = 6, SYLLABLES = 1, SYLLABLES_SPREAD = 3;

	/** The tongue a player grew up with ({@link Tongue#id}); set the first time it's needed. */
	static final AttachmentType<String> HOME = AttachmentRegistry.create(JaymosKingdoms.id("home_tongue"),
		builder -> builder.persistent(Codec.STRING).copyOnDeath());
	/** How far along a player is in each other tongue (tongue id → points). */
	public static final AttachmentType<Map<String, Integer>> LEARNED = AttachmentRegistry.create(JaymosKingdoms.id("tongues"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)).copyOnDeath());

	/** Faction id → its tongue (a seat doesn't move). */
	private static final Map<Integer, Tongue> FACTIONS = new HashMap<>();
	/** Speaker → {tongue ordinal (-1: none), until (server tick)}. */
	private static final Map<Entity, int[]> SPEAKERS = new WeakHashMap<>();
	/** Player → when they were last reminded (server tick). */
	private static final Map<UUID, Integer> REMINDED = new HashMap<>();
	/** Player → when their accent was last remarked on (server tick). */
	private static final Map<UUID, Integer> REMARKED = new HashMap<>();

	private Languages() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Languages::tick);
		VoiceGate.register();
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> home(handler.player));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			REMINDED.remove(handler.player.getUUID());
			REMARKED.remove(handler.player.getUUID());
			FAREWELLED.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			FACTIONS.clear();
			SPEAKERS.clear();
			REMINDED.clear();
			REMARKED.clear();
			FAREWELLED.clear();
		});
	}

	// ---- who speaks what ---------------------------------------------------------------------------------------------

	/**
	 * The tongue {@code player} grew up with: the land's round the world's spawn, the first time they're asked; (Andy
	 * 2026-12-12, pick "vile=own") for an orc-born or a Hornkin-born, their people's own ({@link #bloodTongue}), and then
	 * the land's is one they have to learn like anyone else's.
	 */
	public static Tongue home(ServerPlayer player) {
		Tongue blood = bloodTongue(player);
		if (blood != null) {
			return blood;
		}
		Tongue t = Tongue.parse(player.getAttachedOrElse(HOME, ""));
		if (t == null) {
			ServerLevel level = player.level().getServer().overworld();
			t = Tongue.of(Climate.at(level, level.getRespawnData().pos()));
			player.setAttached(HOME, t.id());
		}
		return t;
	}

	/** The tongue {@code player}'s blood speaks in place of the land's: an orc's, a Hornkin's; else null. */
	static @Nullable Tongue bloodTongue(ServerPlayer player) {
		Heritage.Kind kind = Heritage.of(player);
		return kind == Heritage.Kind.ORC ? Tongue.ORCISH : kind == Heritage.Kind.HORNKIN ? Tongue.HORNKIN : null;
	}

	/** A people's own tongue that one raised among them grew up speaking: the half-orc of an orc camp (RaisedPeoples). */
	static final Map<RaisedPeoples.People, Tongue> RAISED = Map.of(RaisedPeoples.People.HALF_ORC, Tongue.ORCISH);

	/** {@code f}'s tongue: the land's round its seat. */
	static Tongue of(MinecraftServer server, Faction f) {
		return FACTIONS.computeIfAbsent(f.id(), id -> Tongue.of(Climate.at(Factions.level(server), f.seat())));
	}

	/**
	 * The tongue {@code speaker} talks in: a guard's or a king's, his realm's; a villager's, their settlement's (or, with
	 * none, the land they stand on). Null for anyone who isn't townsfolk.
	 */
	public static @Nullable Tongue of(Entity speaker) {
		if (!(speaker.level() instanceof ServerLevel level) || !(speaker instanceof Villager || speaker instanceof Folk || speaker instanceof Hornkin)) {
			return null;
		}
		int now = level.getServer().getTickCount();
		int[] known = SPEAKERS.get(speaker);
		if (known != null && now < known[1]) {
			return known[0] < 0 ? null : Tongue.values()[known[0]];
		}
		Tongue t = look(level, speaker);
		SPEAKERS.put(speaker, new int[] {t == null ? -1 : t.ordinal(), now + SPEAKER_CACHE_TICKS});
		return t;
	}

	private static @Nullable Tongue look(ServerLevel level, Entity speaker) {
		if (Dialects.goblin(speaker)) {
			// (Andy, 2026-11-19: goblins speak "very broken but intelligible english", whatever land they're in: heard)
			return null;
		}
		if (ZFighterFolk.is(speaker) || com.jaymoskingdoms.forms.Schools.isMaster(speaker)) {
			// (0.7.384) so too a school master
			// (0.7.319) Powers' Z Fighter characters speak to anyone who comes to them
			return null;
		}
		if (com.jaymoskingdoms.oldage.RuinFolk.is(speaker)) {
			// (medieval picks) the old age's descendants keep the old tongue
			return Tongue.OLD;
		}
		if (orc(speaker)) {
			// (Andy 2026-12-12, pick "vile=own") an orc speaks the orcs' tongue, whatever land the camp is in
			return Tongue.ORCISH;
		}
		if (speaker instanceof Hornkin h ? !h.zombified() : VillagerHeritage.of(speaker) == Heritage.Kind.HORNKIN) {
			// (so a Hornkin of the wastes, and one of the bull-folk living among the villagers; a zombified one has no words)
			return Tongue.HORNKIN;
		}
		if (speaker instanceof Hornkin) {
			return null;
		}
		MinecraftServer server = level.getServer();
		Faction f;
		if (speaker instanceof Folk folk) {
			f = Factions.get(server, folk.factionId());
		} else {
			f = Factions.around(server, level, speaker.blockPosition(), Villages.VILLAGE_RADIUS);
			if (f == null || f.fallen()) {
				f = Factions.at(server, level, speaker.blockPosition());
			}
		}
		if (f != null && !f.fallen()) {
			return of(server, f);
		}
		return level.dimension() == net.minecraft.world.level.Level.OVERWORLD ? Tongue.of(Climate.at(level, speaker.blockPosition())) : null;
	}

	/** {@code e} is an orc: by blood, by a camp's orc role, or of an orc tribe (never a player). */
	static boolean orc(Entity e) {
		return !(e instanceof net.minecraft.world.entity.player.Player) && Dialects.ORC.equals(Dialects.of(e));
	}

	/**
	 * Points {@code player} has in {@code t}: {@link #NATIVE} in their own (an illager-born starts only {@link #ILLAGER_BORN_HOME}
	 * into it, {@link #homeStart}), at least {@link #FLUENT} in their sworn realm's.
	 */
	public static int points(ServerPlayer player, Tongue t) {
		int learned = Math.min(NATIVE, player.getAttachedOrElse(LEARNED, Map.<String, Integer>of()).getOrDefault(t.id(), 0));
		if (t == home(player)) {
			int start = homeStart(player);
			if (start >= NATIVE) {
				return NATIVE;
			}
			learned = Math.max(start, learned);
		}
		// (a half-orc raised in an orc camp grew up speaking its tongue: RAISED)
		RaisedPeoples.People raised = RaisedPeoples.of(player);
		return sworn(player, t) || raised != null && RAISED.get(raised) == t ? Math.max(FLUENT, learned) : learned;
	}

	/**
	 * (Andy's pick, 2026-12-12: "born=half") How far into the land's tongue {@code player} grew up: all the way, but an
	 * illager-born was raised on the illager tongue and has only half of it, so villagers can't talk with them until
	 * they learn the rest like anyone else.
	 */
	static int homeStart(ServerPlayer player) {
		return IllagerBlood.has(player) ? ILLAGER_BORN_HOME : NATIVE;
	}

	/**
	 * (Andy's pick, 2026-12-12: "knows=learned") The learned few of a village, its librarians and clerics, read and speak
	 * the illager tongue: with them, the illager tongue is a shared one.
	 */
	public static boolean learned(@Nullable Entity speaker) {
		if (!(speaker instanceof Villager v)) {
			return false;
		}
		net.minecraft.core.Holder<net.minecraft.world.entity.npc.villager.VillagerProfession> trade = v.getVillagerData().profession();
		return trade.is(net.minecraft.world.entity.npc.villager.VillagerProfession.LIBRARIAN)
			|| trade.is(net.minecraft.world.entity.npc.villager.VillagerProfession.CLERIC);
	}

	/** How much of {@code t} {@code player} knows, as a percentage of speaking it (never over 100). */
	static int percent(ServerPlayer player, Tongue t) {
		return Math.min(FLUENT, points(player, t)) * 100 / FLUENT;
	}

	/** Whether {@code player} speaks {@code t}. */
	public static boolean speaks(ServerPlayer player, Tongue t) {
		return player.isCreative() || player.isSpectator() || points(player, t) >= FLUENT;
	}

	/** (Andy's pick l5) Whether {@code player} knows enough of {@code t} to talk in it at all ({@link #TALK_FROM}). */
	public static boolean talks(ServerPlayer player, Tongue t) {
		return player.isCreative() || player.isSpectator() || points(player, t) >= TALK_FROM;
	}

	/** Sworn to a realm that speaks {@code t}: you live among them. */
	private static boolean sworn(ServerPlayer player, Tongue t) {
		MinecraftServer server = player.level().getServer();
		Faction mine = Factions.of(server, player.getUUID());
		return mine != null && of(server, mine) == t;
	}

	/**
	 * Whether {@code player} and {@code speaker} can talk (always, with anyone who isn't townsfolk): from halfway into their
	 * tongue ({@link #talks}), though until fluent their words are still heard word by word ({@link #followsAll}).
	 */
	public static boolean understands(ServerPlayer player, Entity speaker) {
		return knowsEnough(player, speaker, false);
	}

	/** Whether {@code player} follows every word {@code speaker} says: {@link #understands}, and fluent in their tongue. */
	public static boolean followsAll(ServerPlayer player, Entity speaker) {
		return knowsEnough(player, speaker, true);
	}

	private static boolean knowsEnough(ServerPlayer player, Entity speaker, boolean every) {
		Tongue t = of(speaker);
		// (an old-tongued knight speaks the common speech of old, which anyone follows: OldKnights)
		return t == null || Dialects.old(speaker) || (every ? speaks(player, t) : talks(player, t)) || (speaker instanceof Villager v && McaCompat.family(v, player))
			// (a tongue-speaker companion by you puts it into words you know: docs/Pawn-Plan.md row G2)
			|| Specialties.translated(player)
			// (a banded camp's barbarian has picked up the illager tongue, which this player can talk in: MohkneeBands)
			|| MohkneeBands.heardInIllagerTongue(player, speaker)
			// (a librarian or cleric speaks the illager tongue with one who can talk in it: learned)
			|| learned(speaker) && IllagerTongue.points(player) >= IllagerTongue.TALK_FROM;
	}

	/** (0.7.61) MCA voice lines that are words (hello, yes, no, a cheer, an angry shout) → the plain grunt heard instead without the tongue. */
	static final java.util.Map<String, net.minecraft.sounds.SoundEvent> GRUNTS = java.util.Map.of(
		"greet", net.minecraft.sounds.SoundEvents.VILLAGER_AMBIENT, "yes", net.minecraft.sounds.SoundEvents.VILLAGER_YES,
		"no", net.minecraft.sounds.SoundEvents.VILLAGER_NO, "celebrate", net.minecraft.sounds.SoundEvents.VILLAGER_CELEBRATE,
		"angry", net.minecraft.sounds.SoundEvents.VILLAGER_NO);

	/** (0.7.348) A farewell is said to the same player at most this often (ticks), however often they open and shut the menu. */
	static final int FAREWELL_GAP = 20 * 30;
	/** Player -> when a foreign villager last bid them farewell (server tick). */
	private static final Map<UUID, Integer> FAREWELLED = new HashMap<>();

	/**
	 * (0.7.61) ({@code EntityVoiceMixin}) A villager speaks a voice line: each player near hears the words only if they
	 * understand the speaker ({@link #understands}); everyone else hears a grunt. (0.7.348) Or, for a hello, a cheer and a
	 * scream, the line said in the speaker's own tongue ({@link Voices#tongue}). True if it was played here.
	 */
	public static boolean voice(Entity speaker, net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
		if (!(speaker instanceof Villager) || !(speaker.level() instanceof ServerLevel level) || speaker.isSilent()) {
			return false;
		}
		net.minecraft.resources.Identifier key = net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.getKey(sound);
		if (key == null || !key.getNamespace().equals("mca") || !key.getPath().startsWith("villager.")) {
			return false;
		}
		String kind = key.getPath().substring(key.getPath().lastIndexOf('.') + 1);
		if (UNGATED.contains(kind)) {
			// (a cry of pain or a snore is not a line: it plays as MCA sends it)
			return false;
		}
		if (speaker instanceof Villager sleeper && CampNights.asleep(sleeper)) {
			// (Andy, 2026-12-18) asleep at a camp's night or post: no lines, only a snore
			return true;
		}
		// (0.7.569) one line at a time per villager, and per listener (VoiceGate)
		int now = level.getServer().getTickCount();
		if (VoiceGate.busy(speaker, now)) {
			return true;
		}
		net.minecraft.sounds.SoundEvent grunt = GRUNTS.get(kind);
		Tongue t = of(speaker);
		net.minecraft.core.@Nullable Holder<net.minecraft.sounds.SoundEvent> spoken = t == null ? null
			: Voices.tongue(t, key.getPath().startsWith("villager.female."), kind);
		// (a hello, yes, no or angry shout in the villager's own Google voice, where it has one: Voices.villager)
		net.minecraft.core.@Nullable Holder<net.minecraft.sounds.SoundEvent> google =
			Voices.villager(speaker.getUUID(), key.getPath().startsWith("villager.female."), kind);
		net.minecraft.core.Holder<net.minecraft.sounds.SoundEvent> own = google != null ? google
			: net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound);
		double range = sound.getRange(volume);
		long seed = level.getRandom().nextLong();
		int longest = VoiceGate.length(own);
		for (ServerPlayer p : level.players()) {
			if (p.distanceToSqr(speaker) > range * range || VoiceGate.hearing(p, now)) {
				continue;
			}
			// (their words; a line in their tongue; a grunt; or, with neither made yet, the words anyway)
			boolean words = t == null || understands(p, speaker) || (grunt == null && spoken == null);
			net.minecraft.core.Holder<net.minecraft.sounds.SoundEvent> heard = words ? own
				: spoken != null ? spoken
				: net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(grunt);
			int length = VoiceGate.length(heard);
			longest = Math.max(longest, length);
			VoiceGate.heard(p, now, length);
			float loud = volume * (heard == spoken || heard == google ? VoiceGate.TONGUE_VOLUME : VoiceGate.WORDS_VOLUME);
			// (a Google voice keeps only a little of MCA's per-villager pitch, or it turns squeaky or slurred)
			float said = heard == google ? 1.0F + (pitch - 1.0F) * VoiceGate.GOOGLE_PITCH_SHARE : pitch;
			p.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(heard, speaker.getSoundSource(),
				speaker.getX(), speaker.getY(), speaker.getZ(), loud, said, seed));
		}
		VoiceGate.spoke(speaker, now, longest);
		return true;
	}

	/** (0.7.569) MCA sounds that aren't spoken lines, left out of {@link VoiceGate}. */
	static final Set<String> UNGATED = Set.of("hurt", "snore");

	/**
	 * (0.7.348) ({@code McaCloseMixin}) {@code player} leaves the talk menu of {@code speaker}, a villager whose tongue they
	 * don't speak: the villager bids them goodbye in it, in their own voice ({@code pitch}). Not while trading with them
	 * (the menu shuts to open the trade), and not twice in {@link #FAREWELL_GAP}.
	 */
	public static void farewell(ServerPlayer player, Entity speaker, float pitch) {
		if (!(speaker instanceof Villager v) || !(speaker.level() instanceof ServerLevel level) || speaker.isSilent() || !v.isAlive()
			|| v.getTradingPlayer() == player || understands(player, speaker)) {
			return;
		}
		Tongue t = of(speaker);
		net.minecraft.core.@Nullable Holder<net.minecraft.sounds.SoundEvent> sound = t == null ? null
			: Voices.tongue(t, McaCompat.female(v), "farewell");
		int now = level.getServer().getTickCount();
		Integer last = FAREWELLED.get(player.getUUID());
		if (sound == null || (last != null && now - last < FAREWELL_GAP)) {
			return;
		}
		// (0.7.569) not over another line, and quieter (VoiceGate)
		if (VoiceGate.busy(speaker, now) || VoiceGate.hearing(player, now)) {
			return;
		}
		FAREWELLED.put(player.getUUID(), now);
		int length = VoiceGate.length(sound);
		VoiceGate.spoke(speaker, now, length);
		VoiceGate.heard(player, now, length);
		player.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(sound, speaker.getSoundSource(),
			speaker.getX(), speaker.getY(), speaker.getZ(), VoiceGate.TONGUE_VOLUME, pitch, level.getRandom().nextLong()));
	}

	/** {@link #understands}, and if not, a reminder over the hotbar (now and then) that only simple things will do. */
	public static boolean check(ServerPlayer player, Entity speaker) {
		if (understands(player, speaker)) {
			return true;
		}
		remind(player, speaker, true);
		return false;
	}

	private static void remind(ServerPlayer player, Entity speaker, boolean force) {
		Tongue t = of(speaker);
		if (t == null) {
			return;
		}
		int now = player.level().getServer().getTickCount();
		Integer last = REMINDED.get(player.getUUID());
		if (!force && last != null && now - last < REMIND_TICKS) {
			return;
		}
		REMINDED.put(player.getUUID(), now);
		player.sendOverlayMessage(Component.translatable("language.jaymoskingdoms.foreign", t.title(), percent(player, t))
			.withStyle(ChatFormatting.GRAY));
	}

	/** Whether answering {@code answer} to MCA's {@code question} needs no words. */
	public static boolean simpleDialogue(@Nullable String question, @Nullable String answer) {
		if (question == null) {
			return true;
		}
		if ("main".equals(question)) {
			return answer != null && SIMPLE_ANSWERS.contains(answer);
		}
		int dot = question.indexOf('.');
		String head = dot < 0 ? question : question.substring(0, dot);
		return SIMPLE_QUESTIONS.contains(question) || (!"first".equals(head) && SIMPLE_QUESTIONS.contains(head));
	}

	// ---- what a foreigner hears ------------------------------------------------------------------------------------

	/**
	 * {@code words}, as {@code player} hears them from {@code speaker}: unchanged if they understand each other, else
	 * gibberish in the speaker's tongue (the same line always comes out the same).
	 */
	public static Component heard(ServerPlayer player, Entity speaker, Component words) {
		if (alreadyHeard(words)) {
			// (put into what this player hears once already: a line passed on to be said)
			return words;
		}
		if (Dialects.goblin(speaker) || Dialects.goblinLine(words)) {
			// (a goblin: broken English anyone can follow, Dialects.broken)
			return Dialects.broken(words);
		}
		if (Dialects.old(speaker) || Dialects.oldLine(words)) {
			// (an old-tongued knight: the common speech of old, anyone can follow it, OldKnights)
			return Dialects.olden(words);
		}
		if (MohkneeBands.heardInCampTongue(player, speaker)) {
			// (a pillager band's illager has learned its camp's tongue, which this player speaks: MohkneeBands)
			return words;
		}
		if (IllagerTongue.speaker(speaker)) {
			// (an illager: their own tongue, learned bit by bit, IllagerTongue)
			return IllagerTongue.heard(player, speaker, words);
		}
		if (followsAll(player, speaker)) {
			// (most townsfolk never learned their letters, and talk country: Dialects.rustic)
			return Dialects.rustic(speaker) ? Dialects.rustic(words) : words;
		}
		Tongue t = of(speaker);
		if (t == null || gesture(words)) {
			// (done rather than said: anyone sees it)
			return words;
		}
		boolean talks = understands(player, speaker);
		if (!talks) {
			remind(player, speaker, false);
		}
		// (Andy 2026-12-18, picks l1-l4: word by word, more as they learn, never whole sentences and then gibberish again)
		return Component.translatable(talks ? PARTIAL_LINE : FOREIGN_LINE, t.id(), Integer.toString(Math.max(0, points(player, t))),
			Dialects.rustic(speaker) ? Dialects.rustic(words) : words,
			garble(t, speaker.getUUID().hashCode() * 31L + words.toString().hashCode())).withStyle(ChatFormatting.ITALIC);
	}

	/** Whether {@code words} were already put into what one player hears (a line heard word by word, an illager's). */
	public static boolean alreadyHeard(Component words) {
		return words.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc
			&& (tc.getKey().equals(PARTIAL_LINE) || tc.getKey().equals(FOREIGN_LINE) || tc.getKey().equals(IllagerTongue.PARTIAL));
	}

	/**
	 * Whether {@code words} are something done, not said (a narrated {@code *gesture*} or a wordless line, by its key):
	 * seen by anyone, whatever their tongue (Andy's pick l4).
	 */
	static boolean gesture(Component words) {
		if (words.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc) {
			String key = tc.getKey();
			return key.contains("wordless") || key.contains(".gesture.") || key.endsWith(".gesture")
				// (the answer to a shrug at what they said: Replies.FOREIGN)
				|| key.startsWith("talk_reply.jaymoskingdoms." + Replies.FOREIGN + ".");
		}
		return false;
	}

	/** A line of gibberish in {@code t}. */
	public static Component garble(@Nullable Tongue t, long seed) {
		Tongue tongue = t == null ? Tongue.COMMON : t;
		RandomSource random = RandomSource.create(seed);
		StringBuilder line = new StringBuilder();
		int words = WORDS + random.nextInt(WORDS_SPREAD);
		for (int w = 0; w < words; w++) {
			StringBuilder word = new StringBuilder();
			int n = SYLLABLES + random.nextInt(SYLLABLES_SPREAD);
			for (int s = 0; s < n; s++) {
				word.append(tongue.syllables[random.nextInt(tongue.syllables.length)]);
			}
			if (w == 0) {
				word.setCharAt(0, Character.toUpperCase(word.charAt(0)));
			}
			line.append(w == 0 ? "" : random.nextInt(6) == 0 ? ", " : " ").append(word);
		}
		line.append(random.nextInt(4) == 0 ? "?" : random.nextInt(3) == 0 ? "!" : ".");
		return Component.literal(line.toString()).withStyle(ChatFormatting.ITALIC);
	}

	/** {@code speaker} answers a foreigner who tried something that takes words: they say they don't understand ({@link #notUnderstood}). */
	public static void shrug(ServerPlayer player, Entity speaker) {
		notUnderstood(player, speaker);
	}

	/**
	 * Whether {@code player} and {@code speaker} share a tongue to talk in: {@link #understands}, and for an illager its own
	 * tongue at the level that lets you talk with them ({@link IllagerTongue#TALK_FROM}), its camp's tongue for a band
	 * illager, or a tongue-speaker companion.
	 */
	public static boolean sharesTongue(ServerPlayer player, Entity speaker) {
		if (IllagerTongue.speaker(speaker)) {
			return player.isCreative() || player.isSpectator() || IllagerTongue.points(player) >= IllagerTongue.TALK_FROM
				|| MohkneeBands.heardInCampTongue(player, speaker) || Specialties.translated(player);
		}
		return understands(player, speaker);
	}

	/** Lines each people has for not understanding you (lang {@code language.jaymoskingdoms.not_understood.<people>.<n>}). */
	static final Map<String, Integer> NOT_UNDERSTOOD = Map.of("illager", 4, "ruin", 3, "barbarian", 3, "guard", 3, "noble", 3, "folk", 2,
		"orc", 3, "hornkin", 3);
	/** Lines for townsfolk by temperament ({@code ...not_understood.folk.<temperament>.<n>}). */
	static final int TEMPERAMENT_LINES = 2;

	/**
	 * (Andy, 2026-12-12: "else they'll say they dont understand in their own way"; his pick "say=plain") {@code speaker}
	 * doesn't share a tongue with {@code player}, who tried something that takes words: they say so in their own manner,
	 * slowly and simply enough to follow ({@link Speech#sayPlainly}), with a head shake or a shrug in the line, their sound,
	 * and the reminder over the hotbar of what they speak and how much of it you know.
	 */
	public static void notUnderstood(ServerPlayer player, Entity speaker) {
		if (!(speaker.level() instanceof ServerLevel level)) {
			return;
		}
		RandomSource random = level.getRandom();
		String people = people(speaker);
		Integer lines = NOT_UNDERSTOOD.get(people);
		String key = "language.jaymoskingdoms.not_understood." + people + "." + random.nextInt(lines == null ? TEMPERAMENT_LINES : lines);
		Speech.sayPlainly(level, speaker, player, Component.translatable(key), Speech.WHITE);
		if (speaker instanceof Mob mob) {
			mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
		}
		int now = level.getServer().getTickCount();
		REMINDED.put(player.getUUID(), now);
		if (IllagerTongue.speaker(speaker)) {
			player.sendOverlayMessage(Component.translatable("illager_talk.jaymoskingdoms.too_little", IllagerTongue.describe(IllagerTongue.points(player)))
				.withStyle(ChatFormatting.GRAY));
			level.playSound(null, speaker.getX(), speaker.getY(), speaker.getZ(), SoundEvents.PILLAGER_AMBIENT, SoundSource.HOSTILE, 0.8F, 1.0F);
			return;
		}
		Tongue t = of(speaker);
		if (t != null) {
			player.sendOverlayMessage(Component.translatable("language.jaymoskingdoms.foreign", t.title(), percent(player, t)).withStyle(ChatFormatting.GRAY));
		}
		if (t == Tongue.ORCISH) {
			// (an orc grunts it, a Hornkin snorts it)
			level.playSound(null, speaker.getX(), speaker.getY(), speaker.getZ(), SoundEvents.PIGLIN_BRUTE_AMBIENT, SoundSource.NEUTRAL, 0.8F, 0.8F);
		} else if (t == Tongue.HORNKIN) {
			level.playSound(null, speaker.getX(), speaker.getY(), speaker.getZ(), SoundEvents.HOGLIN_AMBIENT, SoundSource.NEUTRAL, 0.8F, 1.1F);
		} else if (speaker instanceof Villager) {
			level.playSound(null, speaker.getX(), speaker.getY(), speaker.getZ(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 0.8F, 1.0F);
		}
	}

	/** Which people {@code speaker} answers as, for {@link #notUnderstood}: illagers, the ruins' folk, barbarians, guards, nobles, or townsfolk by temperament. */
	static String people(Entity speaker) {
		if (IllagerTongue.speaker(speaker)) {
			return "illager";
		}
		if (com.jaymoskingdoms.oldage.RuinFolk.is(speaker)) {
			return "ruin";
		}
		Tongue own = of(speaker);
		if (own == Tongue.ORCISH) {
			return "orc";
		}
		if (own == Tongue.HORNKIN) {
			return "hornkin";
		}
		if (speaker instanceof Folk folk) {
			int role = folk.role();
			if (role == Folk.BARBARIAN || role == Folk.CHIEF) {
				return "barbarian";
			}
			if (role == Folk.GUARD || role == Folk.ARCHER) {
				return "guard";
			}
			if (role == Folk.KING || role == Folk.LORD) {
				return "noble";
			}
		}
		if (Barbarians.isCampVillager(speaker)) {
			return "barbarian";
		}
		Temperaments.Temperament t = Temperaments.of(speaker);
		return t == null ? "folk" : "folk." + t.key();
	}

	// ---- learning ------------------------------------------------------------------------------------------------------

	/** {@code player} learns {@code points} of {@code t} (told at each step, and when they speak it). */
	public static int learn(ServerPlayer player, Tongue t, int points) {
		int before = points(player, t);
		if (before >= NATIVE || points <= 0) {
			return before;
		}
		points = FeatsTrade.linguistPoints(player, points);
		int after = Math.min(NATIVE, before + points);
		Map<String, Integer> learned = new HashMap<>(player.getAttachedOrElse(LEARNED, Map.of()));
		learned.put(t.id(), after);
		player.setAttached(LEARNED, learned);
		if (after >= NATIVE) {
			player.sendSystemMessage(Component.translatable("language.jaymoskingdoms.native", t.title()).withStyle(ChatFormatting.GOLD));
		} else if (after >= FLUENT && before < FLUENT) {
			player.sendSystemMessage(Component.translatable("language.jaymoskingdoms.fluent", t.title()).withStyle(ChatFormatting.GOLD));
			player.level().playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6F, 1.2F);
		} else if (after >= TALK_FROM && before < TALK_FROM) {
			// (Andy's pick l5) halfway: they'll talk with you now, though words still slip past
			player.sendSystemMessage(Component.translatable("language.jaymoskingdoms.talk_from", t.title()).withStyle(ChatFormatting.GOLD));
			player.level().playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.4F, 1.0F);
		} else if (after < FLUENT && after / PROGRESS_STEP > before / PROGRESS_STEP) {
			player.sendOverlayMessage(Component.translatable("language.jaymoskingdoms.progress", t.title(), after).withStyle(ChatFormatting.AQUA));
		}
		return after;
	}

	/** (From the trade mixin) a trade with {@code villager}: a few more words of their tongue. */
	public static void traded(Villager villager) {
		if (villager.getTradingPlayer() instanceof ServerPlayer player && !player.isCreative()) {
			Tongue t = of(villager);
			// (the land's tongue too, for an illager-born who grew up with only half of it: homeStart)
			if (t != null && points(player, t) < NATIVE) {
				learn(player, t, TRADE_POINTS);
			}
		}
	}

	/** Every so long, each player among speakers of a tongue they don't know picks up a little of it. */
	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % IMMERSION_TICKS != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isSpectator() || player.isCreative() || !(player.level() instanceof ServerLevel level)) {
				continue;
			}
			List<Mob> near = level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(IMMERSION_RANGE),
				e -> (e instanceof Villager || e instanceof Folk || e instanceof Hornkin) && e.isAlive() && !e.isBaby());
			near.sort(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(player)));
			for (Mob m : near) {
				Tongue t = of(m);
				if (t != null && points(player, t) < NATIVE) {
					int before = points(player, t);
					// ((Andy, 2026-12-03) a captive in chains has nothing to do but listen: twice as quick, CaptorRounds)
					int after = learn(player, t, StoryHard.shackled(player) ? IMMERSION_POINTS * CAPTIVE_EARS : IMMERSION_POINTS);
					remark(level, player, m, before, after);
					break;
				}
			}
		}
	}

	/**
	 * Now and then, {@code speaker} (one of the folk whose tongue {@code player} is learning) remarks on their accent, in
	 * words simple enough to follow; and once, when they first sound native, says so.
	 */
	private static void remark(ServerLevel level, ServerPlayer player, Mob speaker, int before, int after) {
		if (speaker.distanceTo(player) > Approaches.SPEECH_RANGE || !speaker.hasLineOfSight(player) || speaker.isSleeping() || speaker.getTarget() != null) {
			return;
		}
		int now = level.getServer().getTickCount();
		Component line;
		if (after >= NATIVE && before < NATIVE) {
			line = Component.translatable("language.jaymoskingdoms.accent.native." + level.getRandom().nextInt(NATIVE_LINES), Identities.shownName(player));
		} else {
			Integer last = REMARKED.get(player.getUUID());
			if (after < ACCENT_FROM || after >= NATIVE || (last != null && now - last < ACCENT_GAP) || level.getRandom().nextFloat() > ACCENT_CHANCE) {
				return;
			}
			int tier = 0;
			while (tier + 1 < ACCENT_TIERS.length && after >= ACCENT_TIERS[tier + 1]) {
				tier++;
			}
			line = Component.translatable("language.jaymoskingdoms.accent." + ACCENTS[tier] + "." + level.getRandom().nextInt(ACCENT_LINES), Identities.shownName(player));
		}
		REMARKED.put(player.getUUID(), now);
		// (said slowly and simply, to you: you follow it even before you speak the tongue)
		Speech.sayPlainly(level, speaker, player, line, Speech.WHITE);
		speaker.getLookControl().setLookAt(player, 30.0F, 30.0F);
		level.playSound(null, speaker.getX(), speaker.getY(), speaker.getZ(), SoundEvents.VILLAGER_AMBIENT, SoundSource.NEUTRAL, 0.8F, 1.0F);
	}

	// ---- /kingdom language -------------------------------------------------------------------------------------------

	static LiteralArgumentBuilder<CommandSourceStack> command() {
		return Commands.literal("language").executes(Languages::show)
			// (ops) teach a player a tongue, or take it back, by points
			.then(Commands.literal("set").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.argument("player", EntityArgument.player())
					.then(Commands.argument("tongue", StringArgumentType.word()).suggests((c, b) -> {
						for (Tongue t : Tongue.values()) {
							b.suggest(t.id());
						}
						return b.buildFuture();
					}).then(Commands.argument("points", IntegerArgumentType.integer(0, NATIVE)).executes(Languages::set)))));
	}

	private static int show(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		ServerPlayer player = c.getSource().getPlayerOrException();
		Tongue home = home(player);
		c.getSource().sendSuccess(() -> Component.translatable("language.jaymoskingdoms.command.home", home.title()).withStyle(ChatFormatting.GOLD), false);
		for (Tongue t : Tongue.values()) {
			if (t != home) {
				int p = points(player, t);
				String key = p >= NATIVE ? "native" : p >= FLUENT ? "fluent" : "learning";
				c.getSource().sendSuccess(() -> Component.translatable("language.jaymoskingdoms.command." + key, t.title(), p)
					.withStyle(p >= FLUENT ? ChatFormatting.GREEN : ChatFormatting.GRAY), false);
			}
		}
		return 1;
	}

	private static int set(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		ServerPlayer player = EntityArgument.getPlayer(c, "player");
		Tongue t = Tongue.parse(StringArgumentType.getString(c, "tongue").toLowerCase(Locale.ROOT));
		if (t == null) {
			c.getSource().sendFailure(Component.translatable("language.jaymoskingdoms.command.unknown"));
			return 0;
		}
		int points = IntegerArgumentType.getInteger(c, "points");
		Map<String, Integer> learned = new HashMap<>(player.getAttachedOrElse(LEARNED, Map.of()));
		learned.put(t.id(), points);
		player.setAttached(LEARNED, learned);
		c.getSource().sendSuccess(() -> Component.translatable("language.jaymoskingdoms.command.set", player.getDisplayName(), t.title(), points), true);
		return 1;
	}
}
