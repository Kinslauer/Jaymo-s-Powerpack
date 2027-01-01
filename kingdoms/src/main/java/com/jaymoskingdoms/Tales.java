package com.jaymoskingdoms;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.player.faith.Vows;
import com.jaymoskingdoms.player.training.LessonSteps;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.StructureTags;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Tales: quests told in steps over days and weeks, with choices that end them differently (docs/StoryQuests-Plan.md).
 * Andy picked every row of the pick list made from Mebahel's RPG Villager Quests and Companions (an All Rights Reserved
 * mod with no build for this game version: the ideas only, in our own code and words) and asked for them long and
 * layered, "witcher 3 style ... with multi day or even week involvements".
 *
 * <p>A tale is a data file ({@link Tale}). A villager with work may have a tale instead of an errand; a drunk's rumour,
 * a book out of a ruin, a letter a runner brings or a close companion can start one too. Each player keeps a {@link Run}
 * for every tale they're in: where it's got to, what was rolled, where its places lie, who its people are, what's been
 * written down. The open step is a {@link Quest} in their log (kind {@link Quest#TALE} or one of the job kinds), so the
 * tracker, the journal and the mark over whoever is next to speak with all work as they do for any quest.
 *
 * <p>A party shares a tale: its members near when it's taken get the same run, steps one of them finishes are finished
 * for all, and the ending one of them chooses is everyone's; each is paid their own reward.
 */
public final class Tales {
	// ================================================================================================================
	// Tuning
	/** Of the villagers with work to give, this share has a tale instead of an errand, when a tale suits their trade. */
	static final float TALE_SHARE = 0.4F;
	/** A tale's people are set out when a player comes this near their place; a place is reached this near it (unless the step says). */
	static final int SET_OUT_RANGE = 48, GO_RADIUS = 16;
	/** Clues lie within this many blocks of their scene, and are looked for again this far around it. */
	static final int CLUE_SPREAD = 5, CLUE_RANGE = 24;
	/** A tale offered and not taken is forgotten after this many days; a rumour never followed, after this many. */
	static final int UNTAKEN_DAYS = 1, RUMOUR_DAYS = 20;
	/** A teller of rumours has a tale's rumour rather than a treasure's this often, when one fits. */
	static final float RUMOUR_CHANCE = 0.35F;
	/** Each day, the chance a tale that starts by letter is sent to a player it fits, and that a close companion asks for help with theirs. */
	static final float LETTER_DAILY = 0.2F, COMPANION_DAILY = 0.15F;
	/** How often a town notice a villager pins up is a tale's ({@link TownNotices#pick}). */
	static final float NOTICE_CHANCE = 0.12F;
	/** A companion who would ask must be within this many blocks. */
	static final double COMPANION_RANGE = 16.0;
	/** A companion's own tale seen through adds this to their bond; ended badly or given up, it takes this much away. */
	static final int COMPANION_BOND_DONE = 20, COMPANION_BOND_FAILED = 12;
	/** A foe let go with no word on how they'll come back comes back this many days after the tale (least, most). */
	static final int[] SPARED_BACK_DAYS = {4, 12};
	/** A tale's book lies in a ruin's chest this often (each chest opened), when one is written to be found there. */
	static final float BOOK_CHEST_CHANCE = 0.04F;
	/** A letter lost or never opened is sent again after this many days. */
	static final int LETTER_RESEND_DAYS = 2;
	/** Walking out on a tale costs this much of the asker's settlement's good name. */
	static final int ABANDON_REPUTATION = 10;
	/** How many finished tales the Stories page keeps, and the most lines one keeps. */
	static final int TOLD_MAX = 40, NOTES_MAX = 60;
	/** How often (ticks) each player's tales are looked over, clues re-laid and shown. */
	static final int WATCH_TICKS = 20, CLUE_TICKS = 100;
	/** A clue that keeps going missing from where it lies is laid again this many times at most. */
	static final int CLUE_LAYS = 3;
	/** The custom-data keys on a tale's book, a tale's letter, and a clue. */
	static final String KEY_BOOK = "jaymoskingdoms_tale_book", KEY_LETTER = "jaymoskingdoms_tale_letter", KEY_CLUE = "jaymoskingdoms_tale_clue",
		KEY_THING = "jaymoskingdoms_tale_thing";
	/** A tale's quest in the log: this, then the run's instance. */
	static final String QUEST = "tale:";
	/** Run vars: who a choice said comes back ({@code ~back:<role>}, its returns object), and who was killed ({@code ~dead:<role>}). */
	static final String BACK = "~back:", DEAD = "~dead:", HEARD_SAID = "~heard_said";
	/**
	 * Run var: the story map so far (Andy's pick e1), each part played as {@code label US choice US ways}, the parts apart
	 * by RS. A choice that starts with {@code #} is a word of the journal's own ({@code journal.jaymoskingdoms.map.chose.*}).
	 */
	static final String MAP = "~map";
	static final char MAP_PART = '\u001e', MAP_FIELD = '\u001f';
	/** The most parts a tale's map keeps. */
	static final int MAP_MAX = 40;

	// ================================================================================================================
	// What's kept

	/** What {@link #aim} is kept as in a run ({@link Run#vars}). */
	private static final String AIM = "!aim";

	/**
	 * One player's place in one tale. {@code instance} is shared by a party in it together. {@code giver} is who asked
	 * (their UUID, or empty for a tale that had no asker), {@code home} where it started, {@code vars} what was rolled,
	 * {@code places} where its places turned out to be, {@code cast} and {@code names} its people, {@code notes} what the
	 * journal says so far, {@code wake} the day a rest ends, {@code scratch} the open step's own bookkeeping.
	 */
	public static final class Run {
		public final String instance, tale;
		public String step, giver, giverName, job;
		int faction;
		long home, wake;
		public boolean taken;
		public final Map<String, String> vars, cast, names, scratch;
		final Map<String, Long> places;
		final List<String> notes;

		Run(String instance, String tale, String step, String giver, String giverName, String job, int faction, long home, long wake, boolean taken,
			Map<String, String> vars, Map<String, String> cast, Map<String, String> names, Map<String, String> scratch, Map<String, Long> places,
			List<String> notes) {
			this.instance = instance;
			this.tale = tale;
			this.step = step;
			this.giver = giver;
			this.giverName = giverName;
			this.job = job;
			this.faction = faction;
			this.home = home;
			this.wake = wake;
			this.taken = taken;
			this.vars = new HashMap<>(vars);
			this.cast = new HashMap<>(cast);
			this.names = new HashMap<>(names);
			this.scratch = new HashMap<>(scratch);
			this.places = new HashMap<>(places);
			this.notes = new ArrayList<>(notes);
		}

		private static final Codec<Map<String, String>> WORDS = Codec.unboundedMap(Codec.STRING, Codec.STRING);
		static final Codec<Run> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("instance").forGetter(r -> r.instance),
				Codec.STRING.fieldOf("tale").forGetter(r -> r.tale),
				Codec.STRING.fieldOf("step").forGetter(r -> r.step),
				Codec.STRING.optionalFieldOf("giver", "").forGetter(r -> r.giver),
				Codec.STRING.optionalFieldOf("giver_name", "").forGetter(r -> r.giverName),
				Codec.STRING.optionalFieldOf("job", "").forGetter(r -> r.job),
				Codec.INT.optionalFieldOf("faction", -1).forGetter(r -> r.faction),
				Codec.LONG.fieldOf("home").forGetter(r -> r.home),
				Codec.LONG.optionalFieldOf("wake", -1L).forGetter(r -> r.wake),
				Codec.BOOL.optionalFieldOf("taken", false).forGetter(r -> r.taken),
				WORDS.optionalFieldOf("vars", Map.of()).forGetter(r -> r.vars),
				WORDS.optionalFieldOf("cast", Map.of()).forGetter(r -> r.cast),
				WORDS.optionalFieldOf("names", Map.of()).forGetter(r -> r.names),
				WORDS.optionalFieldOf("scratch", Map.of()).forGetter(r -> r.scratch),
				Codec.unboundedMap(Codec.STRING, Codec.LONG).optionalFieldOf("places", Map.of()).forGetter(r -> r.places),
				Codec.STRING.listOf().optionalFieldOf("notes", List.of()).forGetter(r -> r.notes))
			.apply(i, Run::new));

		String quest() {
			return QUEST + instance;
		}

		@Nullable UUID giverId() {
			return uuid(giver);
		}
	}

	/** A tale that's over, as the Stories page tells it: its name, how it ended, what was written along the way. */
	record Told(String tale, String title, String ending, List<String> notes, boolean failed, long day, String map) {
		static final Codec<Told> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("tale").forGetter(Told::tale),
				Codec.STRING.fieldOf("title").forGetter(Told::title),
				Codec.STRING.optionalFieldOf("ending", "").forGetter(Told::ending),
				Codec.STRING.listOf().optionalFieldOf("notes", List.of()).forGetter(Told::notes),
				Codec.BOOL.optionalFieldOf("failed", false).forGetter(Told::failed),
				Codec.LONG.optionalFieldOf("day", 0L).forGetter(Told::day),
				Codec.STRING.optionalFieldOf("map", "").forGetter(Told::map))
			.apply(i, Told::new));
	}

	/**
	 * Someone from a tale that's over who'll come back: {@code as} thanks, a warning, a recruit or revenge, on {@code day},
	 * saying {@code say}, with {@code gift}; {@code body} is their part of the tale's cast (as the file wrote it).
	 */
	record Return(String name, String body, long day, String as, String say, List<String> gift, int faction, int tries) {
		static final Codec<Return> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("name").forGetter(Return::name),
				Codec.STRING.optionalFieldOf("body", "{}").forGetter(Return::body),
				Codec.LONG.fieldOf("day").forGetter(Return::day),
				Codec.STRING.fieldOf("as").forGetter(Return::as),
				Codec.STRING.optionalFieldOf("say", "").forGetter(Return::say),
				Codec.STRING.listOf().optionalFieldOf("gift", List.of()).forGetter(Return::gift),
				Codec.INT.optionalFieldOf("faction", -1).forGetter(Return::faction),
				Codec.INT.optionalFieldOf("tries", 0).forGetter(Return::tries))
			.apply(i, Return::new));

		Return(String name, String body, long day, String as, String say, List<String> gift, int faction) {
			this(name, body, day, as, say, gift, faction, 0);
		}
	}

	/**
	 * Everything of a player's tales: the runs open, the marks their choices left, which tales are done and how they
	 * ended, the ones told, who's still to come back, the letters due (tale to the day), and the companion who has
	 * something to ask ({@code tale|companion uuid|day}).
	 */
	public static final class State {
		public final List<Run> runs;
		final Set<String> marks;
		final Map<String, String> done;
		final List<Told> told;
		final List<Return> returns;
		final Map<String, Long> due;
		/** What endings and lies have left for a later day ({@link TaleWays#later}). */
		public final List<TaleWays.Later> later;
		String ask;

		State(List<Run> runs, List<String> marks, Map<String, String> done, List<Told> told, List<Return> returns, Map<String, Long> due, String ask,
			List<TaleWays.Later> later) {
			this.runs = new ArrayList<>(runs);
			this.marks = new HashSet<>(marks);
			this.done = new HashMap<>(done);
			this.told = new ArrayList<>(told);
			this.returns = new ArrayList<>(returns);
			this.due = new HashMap<>(due);
			this.ask = ask;
			this.later = new ArrayList<>(later);
		}

		State() {
			this(List.of(), List.of(), Map.of(), List.of(), List.of(), Map.of(), "", List.of());
		}

		static final Codec<State> CODEC = RecordCodecBuilder.create(i -> i.group(
				Run.CODEC.listOf().optionalFieldOf("runs", List.of()).forGetter(s -> s.runs),
				Codec.STRING.listOf().optionalFieldOf("marks", List.of()).forGetter(s -> List.copyOf(s.marks)),
				Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("done", Map.of()).forGetter(s -> s.done),
				Told.CODEC.listOf().optionalFieldOf("told", List.of()).forGetter(s -> s.told),
				Return.CODEC.listOf().optionalFieldOf("returns", List.of()).forGetter(s -> s.returns),
				Codec.unboundedMap(Codec.STRING, Codec.LONG).optionalFieldOf("due", Map.of()).forGetter(s -> s.due),
				Codec.STRING.optionalFieldOf("ask", "").forGetter(s -> s.ask),
				TaleWays.Later.CODEC.listOf().optionalFieldOf("later", List.of()).forGetter(s -> s.later))
			.apply(i, State::new));
	}

	/** Per player: their tales. Saved, kept through death; wiped on reincarnation ({@link #reborn}). */
	static final AttachmentType<State> STATE = AttachmentRegistry.create(JaymosKingdoms.id("tales"),
		builder -> builder.persistent(State.CODEC).copyOnDeath());

	/**
	 * Per player, through every life (never wiped on reincarnation, unlike {@link #STATE}): what a step asked to be
	 * remembered ({@code "remember": "<key>"}, kept once it's done), for {@code lived:<key>}. Andy's pick for the guided first
	 * hour (2026-12-30): "On a later life, a reply lets you say "I know this" and skip a lesson you've done before."
	 */
	static final AttachmentType<List<String>> LIVED = AttachmentRegistry.create(JaymosKingdoms.id("tales_lived"),
		builder -> builder.persistent(Codec.STRING.listOf()).copyOnDeath());

	/** On the overworld: askers of tales who have died (their UUIDs, the latest {@link #GONE_MAX}), for the players who were away when they did. */
	static final AttachmentType<List<String>> GONE = AttachmentRegistry.create(JaymosKingdoms.id("tale_givers_gone"),
		builder -> builder.persistent(Codec.STRING.listOf()));
	static final int GONE_MAX = 200;
	/**
	 * On the overworld: the askers of tales still running, as {@code instance/asker UUID}, offline players' too (so
	 * nobody whose tale is still being told packs up and goes).
	 */
	static final AttachmentType<List<String>> ASKING = AttachmentRegistry.create(JaymosKingdoms.id("tale_givers_asking"),
		builder -> builder.persistent(Codec.STRING.listOf()));
	/** On someone who has asked a tale of a player (an entity tag). */
	static final String GIVER_TAG = "jaymoskingdoms_tale_giver";

	/** The day each player's tales were last looked over for the day's business. */
	private static final Map<UUID, Long> DAY = new HashMap<>();
	/** Players who asked their tale's giver about other work: the next talk goes to the ordinary quests. */
	private static final Set<UUID> OTHER_WORK = new HashSet<>();
	private static final Pattern PLACEHOLDER = Pattern.compile("\\{([^{}]+)\\}");

	private Tales() {
	}

	static void register() {
		Tale.register();
		TaleCast.register();
		ServerTickEvents.END_SERVER_TICK.register(Tales::tick);
		ServerLivingEntityEvents.AFTER_DEATH.register(Tales::died);
		PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, be) -> {
			if (world instanceof ServerLevel level && player instanceof ServerPlayer sp && stateOrNull(sp) != null) {
				TaleWays.cut(level, sp, pos, state);
			}
		});
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (world.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer sp) || !(entity instanceof LivingEntity who)) {
				return InteractionResult.PASS;
			}
			// (the people of a tale you're in are spoken with by using them, a priest who asked it of you as well; anyone else
			// keeps their own menu)
			if (pending(sp, who) && talk(sp, who)) {
				return InteractionResult.SUCCESS;
			}
			// (something a tale wrote in a tongue you can't read, held out to a priest or a librarian)
			return TaleWays.reader(sp, who, sp.getMainHandItem()) ? InteractionResult.SUCCESS : InteractionResult.PASS;
		});
		UseItemCallback.EVENT.register((player, world, hand) -> {
			if (!world.isClientSide() && player instanceof ServerPlayer sp) {
				ItemStack stack = player.getItemInHand(hand);
				if (stack.is(Items.WRITTEN_BOOK)) {
					read(sp, stack);
				}
				// (a tale's thing in a tongue learned since: its words show)
				TaleWays.read(sp, stack);
			}
			return InteractionResult.PASS;
		});
		// (a tale's book among a ruin's things)
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
			if (table.unwrapKey().filter(k -> RUIN_CHESTS.contains(k)).isPresent() && context.getRandom().nextFloat() < BOOK_CHEST_CHANCE) {
				ItemStack book = bookFor("ruin", null, context.getRandom());
				if (!book.isEmpty()) {
					drops.add(book);
					// (its writer's bones by the chest, its last line on the wall: TaleBooks)
					net.minecraft.world.phys.Vec3 origin = context.getOptional(net.minecraft.world.level.storage.loot.parameters.LootContextParams.ORIGIN);
					if (origin != null && context.getLevel() == Factions.level(context.getLevel().getServer())) {
						TaleBooks.staged(context.getLevel(), BlockPos.containing(origin), book);
					}
				}
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			OTHER_WORK.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			DAY.clear();
			OTHER_WORK.clear();
		});
	}

	/** The chests a tale's book may lie in ("found": "ruin"). */
	private static final Set<net.minecraft.resources.ResourceKey<net.minecraft.world.level.storage.loot.LootTable>> RUIN_CHESTS = Set.of(
		BuiltInLootTables.SIMPLE_DUNGEON, BuiltInLootTables.ABANDONED_MINESHAFT, BuiltInLootTables.DESERT_PYRAMID, BuiltInLootTables.JUNGLE_TEMPLE,
		BuiltInLootTables.STRONGHOLD_LIBRARY, BuiltInLootTables.STRONGHOLD_CORRIDOR, BuiltInLootTables.SHIPWRECK_MAP, BuiltInLootTables.UNDERWATER_RUIN_BIG,
		BuiltInLootTables.PILLAGER_OUTPOST, BuiltInLootTables.WOODLAND_MANSION, BuiltInLootTables.RUINED_PORTAL, BuiltInLootTables.IGLOO_CHEST);

	// ---- a player's tales ---------------------------------------------------------------------------------------------

	public static State state(ServerPlayer player) {
		State s = player.getAttached(STATE);
		if (s == null) {
			s = new State();
			player.setAttached(STATE, s);
		}
		return s;
	}

	private static @Nullable State stateOrNull(ServerPlayer player) {
		return player.getAttached(STATE);
	}

	static @Nullable Run runOf(ServerPlayer player, String taleId) {
		State s = stateOrNull(player);
		return s == null ? null : s.runs.stream().filter(r -> r.tale.equals(taleId)).findFirst().orElse(null);
	}

	static @Nullable Run run(ServerPlayer player, String instance) {
		State s = stateOrNull(player);
		if (s != null) {
			for (Run r : s.runs) {
				if (r.instance.equals(instance)) {
					return r;
				}
			}
		}
		return null;
	}

	/** The run {@code q} is the open step of, or null. */
	static @Nullable Run runOf(ServerPlayer player, Quest q) {
		return q.id().startsWith(QUEST) ? run(player, q.id().substring(QUEST.length())) : null;
	}

	/** Whether {@code q} can be done at this hour: true unless it's a tale's step with a {@code when} that doesn't hold now. */
	static boolean atItsHour(ServerPlayer player, Quest q) {
		Run run = runOf(player, q);
		Tale tale = run == null ? null : Tale.get(run.tale);
		JsonObject step = tale == null ? null : tale.step(run.step);
		return step == null || TaleWays.now(player, run, step);
	}

	/** Whether {@code q} belongs to a tale. */
	static boolean ofTale(Quest q) {
		return q.template().startsWith(QUEST);
	}

	/** {@code player} is in the tale {@code instance} (for its people: whom they'll fight, {@link TaleCast}). */
	static boolean in(ServerPlayer player, String instance) {
		return run(player, instance) != null;
	}

	/** A mark a choice left on {@code player}. */
	static boolean marked(ServerPlayer player, String mark) {
		State s = stateOrNull(player);
		return s != null && s.marks.contains(mark);
	}

	/** (Reincarnation) Everything of {@code player}'s tales is gone with the life that lived them. */
	static void reborn(ServerPlayer player) {
		State s = stateOrNull(player);
		if (s == null) {
			return;
		}
		if (player.level() instanceof ServerLevel level) {
			for (Quest q : new ArrayList<>(Quests.log(player))) {
				if (q.kind() >= Quest.PACK) {
					QuestJobs.over(level, player, q);
				}
			}
			for (Run run : s.runs) {
				Quests.drop(player, run.quest());
				TaleCast.over(level, run, null);
			}
		}
		player.removeAttached(STATE);
		Quests.sync(player, true);
	}

	public static @Nullable UUID uuid(@Nullable String s) {
		if (s == null || s.isEmpty()) {
			return null;
		}
		try {
			return UUID.fromString(s);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	public static long day(ServerLevel level) {
		return Quests.day(level);
	}

	// ---- conditions and words --------------------------------------------------------------------------------------------

	/** Whether {@code cond} holds for {@code player} in {@code run} (null: before any run, for a tale's needs and bars). */
	static boolean holds(ServerPlayer player, @Nullable Run run, String cond) {
		if (cond.indexOf('&') >= 0) {
			// (several things at once: each must hold)
			for (String part : cond.split("&")) {
				if (!holds(player, run, part.trim())) {
					return false;
				}
			}
			return true;
		}
		boolean not = cond.startsWith("!");
		String c = not ? cond.substring(1) : cond;
		State s = stateOrNull(player);
		boolean v;
		if (c.equals("powers")) {
			v = FabricLoader.getInstance().isModLoaded("jaymospowers");
		} else if (c.equals("heard")) {
			// (they overheard the trouble before being asked: TaleRumours)
			v = run != null && TaleRumours.heard(player, run.tale);
		} else if (c.startsWith("mark:")) {
			v = s != null && s.marks.contains(c.substring(5));
		} else if (c.startsWith("lived:")) {
			// (remembered from a step done in this life or an earlier one: LIVED)
			v = player.getAttachedOrElse(LIVED, List.of()).contains(c.substring(6));
		} else if (c.startsWith("fits:")) {
			// (Andy's pick c5) you never went against what this one of the recurring cast believes
			v = Characters.fits(player, c.substring(5));
		} else if (c.startsWith("alive:")) {
			v = !Characters.dead(player.level().getServer(), c.substring(6));
		} else if (c.startsWith("knows:")) {
			// (one of the recurring cast has been met in some tale: "met:" is a role met in this one, TaleWays)
			v = Characters.met(player, c.substring(6));
		} else if (c.startsWith("done:")) {
			String[] parts = c.split(":");
			String ended = s == null || parts.length < 2 ? null : s.done.get(parts[1]);
			v = ended != null && (parts.length < 3 || ended.equals(parts[2]));
		} else if (c.equals("zfighter") || c.startsWith("zf:")) {
			// (a Z Fighter's story, asked of Jaymo's Powers: the power itself, a saga told, a form, a foe's fate...)
			v = PowersCompat.zfighterHolds(player, c.equals("zfighter") ? c : c.substring(3));
		} else {
			// (the hour, the moon, who the player is, days run out: TaleWays; or else what was rolled)
			Boolean way = TaleWays.holds(player, run, c);
			int eq = c.indexOf('=');
			v = way != null ? way : eq > 0 && run != null && c.substring(eq + 1).equals(run.vars.get(c.substring(0, eq)));
		}
		return v != not;
	}

	static Predicate<String> facts(ServerPlayer player, @Nullable Run run) {
		return cond -> holds(player, run, cond);
	}

	static @Nullable Faction faction(ServerPlayer player, Run run) {
		return run.faction < 0 ? null : Factions.get(player.level().getServer(), run.faction);
	}

	/** {@code raw} with its placeholders filled in for {@code player}'s {@code run} (docs/StoryQuests-Plan.md, "text"). */
	public static MutableComponent text(ServerPlayer player, Run run, String raw) {
		Tale tale = Tale.get(run.tale);
		MutableComponent out = Component.empty();
		Matcher m = PLACEHOLDER.matcher(raw);
		int from = 0;
		while (m.find()) {
			if (m.start() > from) {
				out.append(raw.substring(from, m.start()));
			}
			out.append(fill(player, run, tale, m.group(1)));
			from = m.end();
		}
		if (from < raw.length()) {
			out.append(raw.substring(from));
		}
		return out;
	}

	private static Component fill(ServerPlayer player, Run run, @Nullable Tale tale, String name) {
		if (name.equals("shake") || name.equals("/shake") || name.equals("sway") || name.equals("/sway") || name.startsWith("item:")) {
			// (Andy's pick d2) a talk mark, left for the talk box to read (client TalkMarks)
			return Component.literal("{" + name + "}");
		}
		if (name.equals("player")) {
			return Post.nameOf(player);
		}
		if (name.startsWith("char:")) {
			// (one of the recurring cast by name, in a tale they aren't set out in: char:<id>, .born and .first after it)
			String rest = name.substring(5);
			int dot = rest.indexOf('.');
			return Component.literal(Characters.name(player.level().getServer(), dot < 0 ? rest : rest.substring(0, dot), dot < 0 ? "" : rest.substring(dot + 1)));
		}
		if (name.endsWith(".first") && tale != null) {
			// (a role's first name: "Tam" of "Tam Rudd")
			String whole = fill(player, run, tale, name.substring(0, name.length() - 6)).getString();
			int space = whole.indexOf(' ');
			return Component.literal(space > 0 ? whole.substring(0, space) : whole);
		}
		if (name.equals("giver")) {
			return Component.literal(run.giverName);
		}
		if (name.equals("town")) {
			Faction f = faction(player, run);
			return f == null ? Component.translatable("tale.jaymoskingdoms.town") : Component.literal(f.name());
		}
		if (name.startsWith("coins:")) {
			return Money.text(faction(player, run), Money.worth(parse(name.substring(6), 1)));
		}
		if (name.startsWith("place:")) {
			return Component.literal(placeName(tale, name.substring(6)));
		}
		if (name.startsWith("way:") && tale != null && player.level() instanceof ServerLevel level) {
			return Rumours.words(player.position(), place(level, run, tale, name.substring(4)));
		}
		if (name.startsWith("left:") && player.level() instanceof ServerLevel level) {
			return TaleWays.leftOn(level, run, name.substring(5), false);
		}
		if (name.startsWith("in:") && player.level() instanceof ServerLevel level) {
			return TaleWays.leftOn(level, run, name.substring(3), true);
		}
		String rolled = run.vars.get(name);
		String role = rolled != null ? rolled : name;
		String known = run.names.get(role);
		return Component.literal(known != null ? known : role);
	}

	public static int parse(String s, int or) {
		try {
			return Integer.parseInt(s.trim());
		} catch (NumberFormatException e) {
			return or;
		}
	}

	private static String placeName(@Nullable Tale tale, String key) {
		JsonObject p = tale == null ? null : tale.place(key);
		return p == null ? key : Tale.string(p, "name", key);
	}

	/** A step's (or a reply's) field as words: a text, or a switch to one; empty if it has none. */
	static @Nullable MutableComponent words(ServerPlayer player, Run run, JsonObject in, String key) {
		JsonElement e = Tale.pick(in.get(key), facts(player, run));
		List<String> lines = Tale.strings(e);
		return lines.isEmpty() ? null : text(player, run, String.join(" ", lines));
	}

	/**
	 * A choice whose button reads {@code shown} and that has you say {@code in}'s {@code "i_say"} when picked (Andy 2026-12-09:
	 * "the player should always actually say something different than what is written"; {@link SaidLines}), or just
	 * {@code shown} if it has none.
	 */
	static MutableComponent said(ServerPlayer player, Run run, JsonObject in, MutableComponent shown) {
		MutableComponent spoken = words(player, run, in, "i_say");
		return spoken == null ? shown : SaidLines.as(shown, spoken);
	}

	static void note(Run run, String line) {
		if (!line.isBlank() && run.notes.size() < NOTES_MAX) {
			run.notes.add(line);
		}
	}

	// ---- places ----------------------------------------------------------------------------------------------------------

	/** Where {@code run}'s place {@code key} is, worked out the first time it's asked for (and kept). */
	public static BlockPos place(ServerLevel level, Run run, Tale tale, String key) {
		return place(level, run, tale, key, 0);
	}

	private static BlockPos place(ServerLevel level, Run run, Tale tale, String key, int depth) {
		Long known = run.places.get(key);
		BlockPos home = BlockPos.of(run.home);
		JsonObject p = tale.place(key);
		if (p != null && Tale.string(p, "at", "").equals("steading")) {
			// (the Marlows' house and their well, put up the first time it's asked for; read off its layout even in a tale begun
			// when it was only a spot on open ground)
			Steading.Farm farm = Steading.wanted(level, home);
			return farm == null ? home : Steading.mark(farm, Tale.string(p, "mark", "yard"));
		}
		if (known != null) {
			BlockPos was = BlockPos.of(known);
			if (!strayed(level.getServer(), p, home, was)) {
				return was;
			}
			// (a town kept from before the nearest was looked for in the run's own realm: looked for again)
			run.places.remove(key);
			run.places.remove("~" + key);
		}
		if (p == null || depth > 4) {
			return home;
		}
		MinecraftServer server = level.getServer();
		if (burnt(p)) {
			// (read off the city's layout each time: its camp is settled only once its hill is made)
			// (home, till its ground is found: a second or two)
			BurntCity.City city = BurntCity.wanted(level, home);
			return city == null ? home : BurntCity.mark(city, Tale.string(p, "mark", ""));
		}
		if (Tale.string(p, "at", "").equals("wall")) {
			// (Dob's wall: read off its layout, which is put up the first time it is asked for)
			DobsWall.Farm farm = DobsWall.wanted(level, home);
			return farm == null ? home : DobsWall.mark(farm, Tale.string(p, "mark", "wall"));
		}
		if (Tale.string(p, "at", "").equals("hay")) {
			// (the yard Tavi came down in: the same)
			HayYard.Yard yard = HayYard.wanted(level, home);
			return yard == null ? home : HayYard.mark(yard, Tale.string(p, "mark", "hay"));
		}
		RandomSource random = level.getRandom();
		String fromKey = Tale.string(p, "from", "home");
		BlockPos from = fromKey.equals("home") ? home : place(level, run, tale, fromKey, depth + 1);
		int dist = Tale.between(p.get("dist"), 60, random);
		Faction own = run.faction < 0 ? null : Factions.get(server, run.faction);
		BlockPos at = null;
		switch (Tale.string(p, "at", "near")) {
			case "home" -> at = home;
			case "town" -> at = own == null ? home : own.seat();
			case "tavern" -> {
				BlockPos tavern = own == null ? null : TaleWays.tavern(level, own);
				at = tavern != null ? tavern : own == null ? home : own.seat();
			}
			case "other_town" -> {
				Faction other = otherTown(server, from, own);
				at = other == null ? null : other.seat();
			}
			case "ruin" -> at = Rumours.place(level, from);
			// Scout works from structure placements without loading distant chunks. Keep the usual wild fallback.
			case "portal" -> at = Scout.nearest(level, StructureTags.RUINED_PORTAL, from, Rumours.SEARCH_CHUNKS);
			case "mine" -> at = Scout.nearest(level, StructureTags.ON_MINESHAFT_MAPS, from, Rumours.SEARCH_CHUNKS);
			case "manor" -> at = Scout.nearest(level, StructureTags.ON_WOODLAND_MANSION_MAPS, from, Rumours.SEARCH_CHUNKS);
			case "hut" -> at = Scout.nearest(level, StructureTags.ON_SWAMP_HUT_MAPS, from, Rumours.SEARCH_CHUNKS);
			case "jungle_temple" -> at = Scout.nearest(level, StructureTags.ON_JUNGLE_PYRAMID_MAPS, from, Rumours.SEARCH_CHUNKS);
			case "sand_temple" -> at = Scout.nearest(level, StructureTags.ON_DESERT_PYRAMID_MAPS, from, Rumours.SEARCH_CHUNKS);
			case "wreck" -> at = Scout.nearest(level, StructureTags.DOLPHIN_LOCATED, from, Rumours.SEARCH_CHUNKS);
			// (a written start's mark the build didn't have: its start's own place)
			case "written" -> at = home;
			case "camp" -> {
				Faction camp = nearest(server, from, own, true);
				at = camp == null ? null : camp.seat();
			}
			case "goblins" -> {
				// (a goblin village nobody's sworn to: TaleWorld)
				Faction goblins = TaleWorld.goblins(server, from);
				at = goblins == null ? null : goblins.seat();
			}
			case "road" -> {
				Faction other = otherTown(server, from, own);
				Vec3 on = other == null ? null : Roads.ahead(level, Vec3.atCenterOf(from), other.seat(), dist);
				at = on == null ? null : BlockPos.containing(on);
			}
			// (Andy's picks: the deep town nearest, for the Stoneborn delver's tales; the wild if there's none near)
			case "deep_town" -> at = com.jaymoskingdoms.deeptowns.DeepTowns.nearest(level, from, Tale.string(p, "kind", ""));
			// (where one of the sky's sleepers lies, and the settlement nearest it)
			case "monolith" -> at = com.jaymoskingdoms.remnants.Monoliths.nearestFoot(level, from);
			case "monolith_town" -> {
				BlockPos foot = com.jaymoskingdoms.remnants.Monoliths.nearestFoot(level, from);
				Faction by = foot == null ? null : nearest(server, foot, null, false);
				at = by == null ? null : by.seat();
			}
			default -> {
				String where = Tale.string(p, "at", "");
				if (where.startsWith("zf:")) {
					// (a Z Fighter's place, which Jaymo's Powers keeps: a shrine, the Tower, the Lookout)
					at = PowersCompat.zfighterPlace(level, where.substring(3), from);
				}
			}
		}
		if (at == null) {
			at = wild(level, from, dist, random);
		}
		run.places.put(key, at.asLong());
		return at;
	}

	/** The kinds of place that are a settlement found nearest the run's start, and so lie in its realm. */
	private static final Set<String> NEAREST_TOWN = Set.of("other_town", "camp", "goblins", "road");

	/**
	 * Whether {@code at}, kept for place {@code p}, is a settlement in another band of a stacked world than the run's
	 * {@code home} ({@link Stacked#band}): one picked before {@link #nearest} kept to the band it looks from.
	 */
	private static boolean strayed(MinecraftServer server, @Nullable JsonObject p, BlockPos home, BlockPos at) {
		return p != null && NEAREST_TOWN.contains(Tale.string(p, "at", "near")) && Stacked.band(server, at.getY()) != Stacked.band(server, home.getY());
	}

	private static @Nullable Faction otherTown(MinecraftServer server, BlockPos from, @Nullable Faction own) {
		return nearest(server, from, own, false);
	}

	/**
	 * The settlement (or barbarian camp, if {@code camp}) nearest {@code from} within 2000 blocks, other than {@code not}.
	 * Only one in the same band of a stacked world as {@code from}: an Aether or Cloud Sea town over the Overworld has no
	 * road to it and can't be walked to, however near it hangs.
	 */
	public static @Nullable Faction nearest(MinecraftServer server, BlockPos from, @Nullable Faction not, boolean camp) {
		Faction best = null;
		double bestD = 2000.0 * 2000.0;
		int band = Stacked.band(server, from.getY());
		for (Faction f : Factions.all(server)) {
			if (f == not || f.fallen() || (f.type() == FactionType.BARBARIAN) != camp || Stacked.band(server, f.seat().getY()) != band) {
				continue;
			}
			double d = f.seat().distSqr(from);
			if (d < bestD) {
				bestD = d;
				best = f;
			}
		}
		return best;
	}

	/** Open ground about {@code dist} blocks from {@code from}: dry land if any direction has it. Its height is the land's as the world would make it. */
	public static BlockPos wild(ServerLevel level, BlockPos from, int dist, RandomSource random) {
		// (the Overworld's own ground in a One Dimension world: the level's generator reads the clouds overhead)
		Stacked.Ground ground = Stacked.overworldGround(level);
		net.minecraft.world.level.chunk.ChunkGenerator generator = ground.generator();
		net.minecraft.world.level.levelgen.RandomState state = ground.randomState();
		int dry = generator.getSeaLevel() + 1;
		double start = random.nextDouble() * Math.PI * 2.0;
		BlockPos fallback = null;
		for (int i = 0; i < 12; i++) {
			double a = start + Math.PI * 2.0 * i / 12.0;
			int x = from.getX() + (int)Math.round(Math.cos(a) * dist), z = from.getZ() + (int)Math.round(Math.sin(a) * dist);
			int y = generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, ground.heights(), state) + ground.shift();
			BlockPos at = new BlockPos(x, y, z);
			if (fallback == null) {
				fallback = at;
			}
			if (generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, ground.heights(), state) >= dry
				&& Factions.around(level.getServer(), level, at, dist < 100 ? 0.0 : 48.0) == null) {
				return at;
			}
		}
		return fallback == null ? from : fallback;
	}

	/**
	 * The ground at {@code run}'s place {@code key}, once its chunks are loaded: a spot to stand on natural ground near
	 * it, kept from then on so everyone agrees where it is. Null while it isn't loaded.
	 */
	static @Nullable BlockPos ground(ServerLevel level, Run run, Tale tale, String key) {
		BlockPos at = place(level, run, tale, key);
		if (run.places.containsKey("~" + key)) {
			return at;
		}
		if (!level.isLoaded(at) || !level.isPositionEntityTicking(at)) {
			return null;
		}
		JsonObject p = tale.place(key);
		if (burnt(p)) {
			BurntCity.City city = BurntCity.of(level);
			return city != null && BurntCity.stands(city, Tale.string(p, "mark", "")) ? at : null;
		}
		if (p != null && Tale.string(p, "at", "").equals("wall")) {
			return DobsWall.of(level, BlockPos.of(run.home)) != null ? at : null;
		}
		if (p != null && Tale.string(p, "at", "").equals("hay")) {
			return HayYard.of(level, BlockPos.of(run.home)) != null ? at : null;
		}
		if (p != null && Tale.string(p, "at", "").equals("steading")) {
			return Steading.of(level, BlockPos.of(run.home)) != null ? at : null;
		}
		String kind = p == null ? "near" : Tale.string(p, "at", "near");
		BlockPos stand;
		if (kind.equals("home") || kind.equals("town") || kind.equals("other_town") || kind.equals("tavern")) {
			stand = Construction.standable(level, at, 4);
		} else if (kind.equals("deep_town") && (stand = com.jaymoskingdoms.deeptowns.DeepTowns.floorAt(level, at)) != null) {
			// (down in the town's streets, not on the ground over it)
		} else {
			stand = null;
			RandomSource random = level.getRandom();
			for (int i = 0; i < 16 && stand == null; i++) {
				BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
					at.offset(i == 0 ? 0 : random.nextInt(21) - 10, 0, i == 0 ? 0 : random.nextInt(21) - 10));
				net.minecraft.world.level.block.state.BlockState below = level.getBlockState(top.below());
				if (level.getFluidState(top).isEmpty() && level.getFluidState(top.below()).isEmpty()
					&& (below.is(net.minecraft.tags.BlockTags.DIRT) || below.is(net.minecraft.tags.BlockTags.SAND)
						|| below.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD) || below.is(net.minecraft.world.level.block.Blocks.DIRT_PATH)
						|| below.is(net.minecraft.world.level.block.Blocks.GRAVEL) || below.is(net.minecraft.world.level.block.Blocks.SNOW_BLOCK))) {
					stand = top;
				}
			}
			if (stand == null) {
				stand = Construction.standable(level, level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at), 6);
			}
		}
		String built = p == null ? "" : Tale.string(p, "built", "");
		if (!built.isEmpty()) {
			// (the house or the wood it's called after, put there now)
			BlockPos beside = TaleGrounds.lay(level, stand, built);
			stand = beside != null ? beside : stand;
		}
		run.places.put(key, stand.asLong());
		run.places.put("~" + key, 1L);
		return stand;
	}

	/** Whether {@code p} is a place in the city the Solmeri left ({@link BurntCity}): {@code "at": "burnt"}, its {@code "mark"} which. */
	private static boolean burnt(@Nullable JsonObject p) {
		return p != null && Tale.string(p, "at", "").equals("burnt");
	}

	/** What the others sharing {@code run} have settled of its places (the exact ground, someone walked elsewhere) is {@code player}'s too. */
	private static void places(ServerPlayer player, Run run) {
		for (ServerPlayer p : sharers(player, run)) {
			Run theirs = p == player ? null : run(p, run.instance);
			if (theirs == null) {
				continue;
			}
			for (Map.Entry<String, Long> e : theirs.places.entrySet()) {
				String key = e.getKey();
				if (key.startsWith("~") && !run.places.containsKey(key) && theirs.places.containsKey(key.substring(1))) {
					run.places.put(key.substring(1), theirs.places.get(key.substring(1)));
					run.places.put(key, e.getValue());
				} else if (key.startsWith("@") && !run.places.containsKey(key)) {
					run.places.put(key, e.getValue());
				}
			}
			run.cast.putAll(theirs.cast);
		}
	}

	private static double flat(ServerPlayer player, BlockPos at) {
		double dx = at.getX() + 0.5 - player.getX(), dz = at.getZ() + 0.5 - player.getZ();
		return Math.sqrt(dx * dx + dz * dz);
	}

	// ---- starting ----------------------------------------------------------------------------------------------------------

	/** Whether {@code tale} may start for {@code player}: not done, not under way, its needs met and none of its bars. */
	private static boolean fits(ServerPlayer player, Tale tale) {
		State s = stateOrNull(player);
		if (s != null) {
			if (s.done.containsKey(tale.id) && !repeatable(tale)) {
				return false;
			}
			for (Run r : s.runs) {
				if (r.tale.equals(tale.id)) {
					return false;
				}
				// (a fighter is on one master's saga at a time)
				Tale running = Tale.get(r.tale);
				if (tale.by().equals("master") && running != null && running.by().equals("master")) {
					return false;
				}
			}
		}
		if (!Characters.free(player, tale)) {
			// (one of its recurring cast is dead, or gone off with someone else)
			return false;
		}
		for (String need : Tale.strings(tale.start().get("needs"))) {
			if (!holds(player, null, need)) {
				return false;
			}
		}
		for (String bar : Tale.strings(tale.start().get("bars"))) {
			if (holds(player, null, bar)) {
				return false;
			}
		}
		return true;
	}

	/** One of the tales that start {@code by} this way and suit (a giver's trade {@code job}; a player, if given), by their weights; or null. */
	private static @Nullable Tale pick(String by, @Nullable String job, @Nullable ServerPlayer player, RandomSource random) {
		return pick(by, job, player, random, false, null);
	}

	/**
	 * A tale that starts {@code by} this way and suits {@code job}, by weight. With no player to weigh it for, a tale that
	 * {@code needs} something (a later part of a story) is left out: it's drawn only for the player it's meant for.
	 * {@code later}: only those. {@code asker}: who would tell it, if that is known (some tales are a woman's to tell).
	 */
	private static @Nullable Tale pick(String by, @Nullable String job, @Nullable ServerPlayer player, RandomSource random, boolean later, @Nullable LivingEntity asker) {
		List<Tale> suit = new ArrayList<>();
		// Keep a large set of repeatable jobs from crowding the original authored notices off the board.
		List<Tale> jobsOnBoard = by.equals("notice") ? new ArrayList<>() : List.of();
		int total = 0;
		for (Tale tale : Tale.all()) {
			boolean needs = !Tale.strings(tale.start().get("needs")).isEmpty();
			if (!tale.by().equals(by) || player != null && !fits(player, tale) || player == null && needs || later && !needs) {
				continue;
			}
			if (asker != null && !tells(tale, asker)) {
				continue;
			}
			List<String> jobs = Tale.strings(tale.start().get("jobs"));
			if (job != null && !jobs.isEmpty() && !jobs.contains(job)) {
				continue;
			}
			if (repeatable(tale)) {
				jobsOnBoard.add(tale);
				continue;
			}
			suit.add(tale);
			total += Math.max(1, Tale.number(tale.start(), "weight", 1));
		}
		if (!jobsOnBoard.isEmpty() && (suit.isEmpty() || random.nextBoolean())) {
			return jobsOnBoard.get(random.nextInt(jobsOnBoard.size()));
		}
		if (suit.isEmpty()) {
			return null;
		}
		int lot = random.nextInt(total);
		for (Tale tale : suit) {
			lot -= Math.max(1, Tale.number(tale.start(), "weight", 1));
			if (lot < 0) {
				return tale;
			}
		}
		return suit.get(0);
	}

	/** Whether {@code asker} can be the one who tells {@code tale}: {@code "female": true} at its start is a woman's, false a man's. */
	private static boolean tells(Tale tale, LivingEntity asker) {
		return !tale.start().has("female") || Tale.flag(tale.start(), "female") == McaCompat.female(asker);
	}

	private static String job(LivingEntity who) {
		return who instanceof Villager v ? BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value()).getPath() : "";
	}

	/**
	 * A tale for {@code giver} to have instead of an errand ({@link Quests#offered}): the quest that stands for it on the
	 * giver until someone hears them out. Null when the lot says an errand, or no tale suits their trade.
	 */
	static @Nullable Quest offer(ServerLevel level, LivingEntity giver, Faction f) {
		if (!(giver instanceof Villager) || TaleCast.cast(giver) != null || level.getRandom().nextFloat() >= TALE_SHARE) {
			return null;
		}
		String job = job(giver);
		Tale tale = pick("giver", job, null, level.getRandom(), false, giver);
		if (tale == null) {
			return null;
		}
		return new Quest("offer:" + tale.id, Quest.TALE, QUEST + tale.id, new Quest.Giver(giver.getUUID(), giver.getName().getString(), f.id(), false, job),
			new Quest.Objective("talk", 1, 0, Optional.empty(), Optional.empty(), "", "", false),
			new Quest.Reward(0, List.of(), Optional.empty(), Optional.empty(), 0, 0, 0), 0L);
	}

	/**
	 * {@code player} asks {@code giver} about the work they have, and it's a tale ({@code offer}): the giver starts
	 * telling it. False if this tale isn't for this player (done already, or barred to them): they've nothing for them.
	 */
	static boolean begin(ServerLevel level, ServerPlayer player, LivingEntity giver, Faction f, Quest offer) {
		Tale held = Tale.get(offer.template().substring(QUEST.length()));
		// (the next part of a story this player is in comes first; then the giver's own tale, or another that suits them)
		Tale tale = pick("giver", job(giver), player, level.getRandom(), true, giver);
		if (tale == null) {
			tale = held != null && fits(player, held) && tells(held, giver) ? held : pick("giver", job(giver), player, level.getRandom(), false, giver);
		}
		if (tale == null) {
			return false;
		}
		start(level, player, tale, giver, f.id(), giver.blockPosition(), giver);
		return true;
	}

	private static boolean repeatable(Tale tale) {
		return tale.by().equals("notice") && Tale.flag(tale.start(), "repeatable");
	}

	/** ({@link TownNotices}) A tale that starts by a notice and suits {@code poster}'s trade, for them to pin up (unless it's {@code up} already); its id, or null. */
	static @Nullable String notice(Villager poster, Set<String> up, RandomSource random) {
		// (drawn for nobody in particular: a notice tale that needs something is left out, see pick)
		Tale tale = TaleCast.cast(poster) != null ? null : pick("notice", job(poster), null, random);
		return tale == null || up.stream().anyMatch(k -> k.startsWith("town|tale." + tale.id + "|")) ? null : tale.id;
	}

	/**
	 * ({@link TownNotices}) {@code player} pulled a tale's notice off the board of {@code f}: the tale is theirs, and
	 * whoever pinned it up is its asker. False if it isn't for this player (running or done already, or barred): it stays up.
	 */
	static boolean pulled(ServerLevel level, ServerPlayer player, String taleId, LivingEntity poster, Faction f) {
		Tale tale = Tale.get(taleId);
		if (tale == null || !tale.by().equals("notice") || !fits(player, tale)) {
			return false;
		}
		start(level, player, tale, poster, f.id(), poster.blockPosition(), null);
		return true;
	}

	/** Whether {@code e} is one of a tale's people, set out by it ({@link TaleCast}). */
	public static boolean inCast(Entity e) {
		return TaleCast.cast(e) != null;
	}

	/** Whether {@link #found} would begin {@code taleId} for {@code player} now. */
	static boolean mayFind(ServerPlayer player, String taleId) {
		Tale tale = Tale.get(taleId);
		return tale != null && tale.by().equals("found") && fits(player, tale);
	}

	/** ({@link GoldenHand}) What step {@code step} of {@code player}'s run of {@code taleId} handed over is handed over again. */
	static void handOver(ServerPlayer player, String taleId, String step) {
		State s = stateOrNull(player);
		Tale tale = Tale.get(taleId);
		JsonObject from = tale == null ? null : tale.step(step);
		if (s == null || from == null) {
			return;
		}
		s.runs.stream().filter(r -> r.tale.equals(taleId)).findFirst().ifPresent(run -> {
			for (JsonObject give : Tale.objects(from.get("give"))) {
				give(player, thing(player, run, give));
			}
		});
	}

	/** Whether {@code player}'s run of {@code taleId} is at step {@code step}. */
	static boolean atStep(ServerPlayer player, String taleId, String step) {
		State s = stateOrNull(player);
		return s != null && s.runs.stream().anyMatch(r -> r.tale.equals(taleId) && r.step.equals(step));
	}

	/**
	 * ({@link KeepingCells}) {@code player} found {@code giver}, the one a tale told by finding them ({@code "by": "found"}) is
	 * about: it starts, with them as its giver. False if it isn't for this player (running or done already, or barred).
	 */
	public static boolean found(ServerLevel level, ServerPlayer player, String taleId, LivingEntity giver) {
		Tale tale = Tale.get(taleId);
		if (tale == null || !tale.by().equals("found") || !fits(player, tale)) {
			return false;
		}
		start(level, player, tale, giver, factionAt(level, giver.blockPosition()), giver.blockPosition(), null);
		return true;
	}

	/**
	 * ({@link KeepingCells}) What {@code player}'s waiting step ({@code "do": "await"}) in {@code giver}'s tale waits for has
	 * happened: {@code mark} is set and the step goes on to its {@code then} (a switch on the mark picks the way).
	 */
	static void advance(ServerPlayer player, String taleId, LivingEntity giver, String mark, @Nullable LivingEntity speaker) {
		State s = stateOrNull(player);
		if (s == null) {
			return;
		}
		String id = giver.getUUID().toString();
		for (Run run : new ArrayList<>(s.runs)) {
			Tale tale = run.tale.equals(taleId) && run.giver.equals(id) ? Tale.get(run.tale) : null;
			JsonObject step = tale == null ? null : tale.step(run.step);
			if (step != null && Tale.string(step, "do", "").equals("await")) {
				s.marks.add(mark);
				TaleWays.learnt(player, mark);
				go(player, run, step.get("then"), speaker);
			}
		}
	}

	/**
	 * Something the code saw {@code player} do while {@code giver}'s run of {@code taleId} waits (an {@code await} step):
	 * {@code mark} is set (or taken back), and, set for the first time, the step's {@code noted} line for it is written in
	 * the journal. The tale doesn't move on.
	 */
	static void remark(ServerPlayer player, String taleId, LivingEntity giver, String mark, boolean holds) {
		State s = stateOrNull(player);
		if (s == null) {
			return;
		}
		String id = giver.getUUID().toString();
		for (Run run : s.runs) {
			Tale tale = run.tale.equals(taleId) && run.giver.equals(id) ? Tale.get(run.tale) : null;
			JsonObject step = tale == null ? null : tale.step(run.step);
			if (step == null || !Tale.string(step, "do", "").equals("await")) {
				continue;
			}
			if (!holds) {
				s.marks.remove(mark);
			} else if (s.marks.add(mark)) {
				TaleWays.learnt(player, mark);
				MutableComponent line = words(player, run, Tale.object(step, "noted"), mark);
				if (line != null && !run.notes.contains(line.getString())) {
					note(run, line.getString());
					Quests.sync(player, true);
				}
			}
		}
	}

	/**
	 * (Village mods patch 5, {@link Pilgrims}) The same as {@link #advance} with the step's {@code noted} line written, for a
	 * tale whose giver walked on long ago: any of {@code player}'s waiting runs of {@code taleId}. Only a mark not set yet
	 * moves it on, so the same place doesn't count twice.
	 */
	public static void reached(ServerPlayer player, String taleId, String mark) {
		State s = stateOrNull(player);
		if (s == null || s.marks.contains(mark)) {
			return;
		}
		for (Run run : new ArrayList<>(s.runs)) {
			Tale tale = run.tale.equals(taleId) ? Tale.get(run.tale) : null;
			JsonObject step = tale == null ? null : tale.step(run.step);
			if (step == null || !Tale.string(step, "do", "").equals("await")) {
				continue;
			}
			s.marks.add(mark);
			TaleWays.learnt(player, mark);
			MutableComponent line = words(player, run, Tale.object(step, "noted"), mark);
			if (line != null && !run.notes.contains(line.getString())) {
				note(run, line.getString());
			}
			go(player, run, step.get("then"), null);
			Quests.sync(player, true);
		}
	}

	/** (Village mods patch 5) {@code player}'s run of {@code taleId} asked by {@code giver} is still at step {@code step}. */
	public static boolean atStep(ServerPlayer player, String taleId, UUID giver, String step) {
		State s = stateOrNull(player);
		String id = giver.toString();
		return s != null && s.runs.stream().anyMatch(r -> r.tale.equals(taleId) && r.giver.equals(id) && r.step.equals(step));
	}

	/** (Village mods patch 5) {@code player} has a run of {@code taleId} going. */
	public static boolean running(ServerPlayer player, String taleId) {
		State s = stateOrNull(player);
		return s != null && s.runs.stream().anyMatch(r -> r.tale.equals(taleId));
	}

	/** A new run of {@code tale} for {@code player}, asked by {@code giver} (or nobody), from {@code home}; its first step is entered. */
	private static Run start(ServerLevel level, ServerPlayer player, Tale tale, @Nullable LivingEntity giver, int faction, BlockPos home,
		@Nullable LivingEntity speaker) {
		return start(level, player, tale, giver, faction, home, speaker, Map.of());
	}

	/** The same, with some of its places already known ({@code places}: a written start's marks, {@link #written}). */
	private static Run start(ServerLevel level, ServerPlayer player, Tale tale, @Nullable LivingEntity giver, int faction, BlockPos home,
		@Nullable LivingEntity speaker, Map<String, Long> places) {
		RandomSource random = level.getRandom();
		Map<String, String> vars = tale.roll(random);
		vars.put("~day", Long.toString(day(level)));
		Map<String, String> names = new HashMap<>();
		for (Map.Entry<String, JsonElement> e : Tale.object(tale.json, "cast").entrySet()) {
			String character = e.getValue().isJsonObject() ? Tale.string(e.getValue().getAsJsonObject(), "character", "") : "";
			if (!character.isEmpty()) {
				// (one of the recurring cast: the name this world gave them, Characters)
				names.put(e.getKey(), Characters.name(level.getServer(), character, Tale.string(e.getValue().getAsJsonObject(), "as", "")));
				continue;
			}
			List<String> choices = e.getValue().isJsonObject() ? Tale.strings(e.getValue().getAsJsonObject().get("name")) : List.of();
			if (!choices.isEmpty()) {
				names.put(e.getKey(), choices.get(random.nextInt(choices.size())));
			}
		}
		// (begun again after being given up: what it marked the first time is forgotten)
		state(player).marks.removeAll(tale.marks());
		Run run = new Run(UUID.randomUUID().toString(), tale.id, tale.first(), giver == null ? "" : giver.getUUID().toString(),
			giver == null ? "" : giver.getName().getString(), giver == null ? "" : job(giver), faction, home.asLong(), -1L, false, vars, Map.of(), names,
			Map.of(), places, List.of());
		state(player).runs.add(run);
		if (giver != null) {
			asking(level, run, true);
		}
		enter(player, run, speaker);
		Quests.sync(player, true);
		return run;
	}

	/**
	 * (Written starts) The tale of {@code player}'s written start ({@link WrittenStarts}) is begun, from {@code home}: a tale
	 * whose start is {@code "by": "written"}. Its places {@code "at": "written"} are the build's marks ({@code marks}, key to
	 * spot: a place's {@code "mark"}, else its own key), exactly where its maker put them. False if there's no such tale, or
	 * it's going or told already.
	 */
	static boolean written(ServerPlayer player, String taleId, BlockPos home, Map<String, Long> marks) {
		Tale tale = Tale.get(taleId);
		if (!(player.level() instanceof ServerLevel level) || tale == null || !tale.by().equals("written") || !fits(player, tale)) {
			return false;
		}
		Map<String, Long> places = new HashMap<>();
		for (Map.Entry<String, JsonElement> e : Tale.object(tale.json, "places").entrySet()) {
			if (e.getValue().isJsonObject() && Tale.string(e.getValue().getAsJsonObject(), "at", "").equals("written")) {
				Long at = marks.get(Tale.string(e.getValue().getAsJsonObject(), "mark", e.getKey()));
				if (at != null) {
					places.put(e.getKey(), at);
					// (the exact spot: not looked for on the ground near it, as a wild place is)
					places.put("~" + e.getKey(), 1L);
				}
			}
		}
		start(level, player, tale, null, factionAt(level, home), home, null, places);
		return true;
	}

	/**
	 * The marks a written start's build must have for the tale {@code taleId} ({@link WrittenStarts}): {@code place:<mark>}
	 * for each of its places {@code "at": "written"}, {@code gate:<key>} for each gate a step {@code "opens"}. Empty for no such tale.
	 */
	static Set<String> writtenNeeds(String taleId) {
		Tale tale = taleId.isEmpty() ? null : Tale.get(taleId);
		if (tale == null) {
			return Set.of();
		}
		Set<String> out = new HashSet<>();
		for (Map.Entry<String, JsonElement> e : Tale.object(tale.json, "places").entrySet()) {
			if (e.getValue().isJsonObject() && Tale.string(e.getValue().getAsJsonObject(), "at", "").equals("written")) {
				out.add("place:" + Tale.string(e.getValue().getAsJsonObject(), "mark", e.getKey()));
			}
		}
		for (Map.Entry<String, JsonElement> e : Tale.object(tale.json, "steps").entrySet()) {
			if (e.getValue().isJsonObject()) {
				for (String gate : Tale.strings(e.getValue().getAsJsonObject().get("opens"))) {
					out.add("gate:" + gate);
				}
			}
		}
		return out;
	}

	/**
	 * (Andy 2026-12-20: "if it is destroyed then it should tell you") {@code run}'s step is at a place in the player's written
	 * start, and the build can't hold it: it never had that mark, or it's been knocked down ({@link WrittenStarts#gone}). They're
	 * told, over the hotbar and on the Stories page, and the tale closes unfinished, nobody blamed. True if it closed.
	 */
	private static boolean writtenGone(ServerLevel level, ServerPlayer player, Run run, Tale tale, JsonObject step) {
		Predicate<String> facts = facts(player, run);
		String key = Tale.pickString(step, "at", facts, "");
		if (key.isEmpty()) {
			key = Tale.pickString(step, "to", facts, "");
		}
		JsonObject p = written(tale, key) ? tale.place(key) : null;
		if (p == null || !WrittenStarts.gone(player, Tale.string(p, "mark", key))) {
			return false;
		}
		Component told = Component.translatable("tale.jaymoskingdoms.written_gone");
		player.sendOverlayMessage(told);
		level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8F, 0.7F);
		close(player, run, "", told.getString(), true, QuestPast.FAILED);
		return true;
	}

	/** Whether {@code tale}'s place {@code key} is one of a written start's marks (its exact spot). */
	private static boolean written(Tale tale, String key) {
		JsonObject p = tale.place(key);
		return p != null && Tale.string(p, "at", "").equals("written");
	}

	private static int factionAt(ServerLevel level, BlockPos at) {
		Faction f = Factions.around(level.getServer(), level, at, Villages.VILLAGE_RADIUS);
		if (f == null) {
			f = Factions.at(level.getServer(), level, at);
		}
		return f == null || f.fallen() ? -1 : f.id();
	}

	/**
	 * {@code teller} has a rumour for {@code player} ({@link Rumours#tell}): now and then it's a tale's. Said in a bubble;
	 * nothing is written down until the player goes and looks. True if one was told.
	 */
	static boolean rumour(ServerLevel level, Entity teller, ServerPlayer player) {
		if (denies(level, teller, player)) {
			return true;
		}
		Component said = rumourHeard(level, teller, player);
		if (said != null) {
			Speech.tell(level, teller, player, said, Speech.GOLD);
			// (others at the table chime in, or hush them: TaleRumours)
			TaleRumours.table(level, teller, player);
		}
		return said != null;
	}

	/** What's kept on a rumour's run: who told it, the day, that it was told in their cups (at night, or drinking together) and since denied. */
	static final String TELLER = "~teller", TOLD_DAY = "~told_day", CUPS = "~cups", DENIED = "~denied";

	/**
	 * Andy's beat sheet (2026-12-02): "the teller, if asked again sober, denies having said it". {@code teller} told
	 * {@code player} a tale's rumour in their cups, on an earlier day: asked again by day, they never said any such thing.
	 */
	private static boolean denies(ServerLevel level, Entity teller, ServerPlayer player) {
		State s = stateOrNull(player);
		long time = level.getOverworldClockTime() % 24000L;
		if (s == null || time >= NIGHT_FROM) {
			return false;
		}
		String id = teller.getUUID().toString();
		long today = day(level);
		for (Run run : s.runs) {
			if (id.equals(run.vars.get(TELLER)) && run.vars.containsKey(CUPS) && !run.vars.containsKey(DENIED)
				&& parse(run.vars.get(TOLD_DAY), (int)today) < today) {
				run.vars.put(DENIED, "1");
				Speech.tell(level, teller, player, Component.translatable("tale.jaymoskingdoms.rumour.deny." + level.getRandom().nextInt(4)), Speech.WHITE);
				return true;
			}
		}
		return false;
	}

	/** Night, when what's said over the cups is said (time of day, ticks). */
	static final long NIGHT_FROM = 13000L;

	/** ({@link Carousing}) The same, for a rumour remembered the morning after: what was said, or null if it wasn't a tale's. */
	static @Nullable Component rumourHeard(ServerLevel level, Entity teller, ServerPlayer player) {
		if (level != Factions.level(level.getServer()) || level.getRandom().nextFloat() >= RUMOUR_CHANCE) {
			return null;
		}
		Tale tale = pick("rumour", null, player, level.getRandom());
		if (tale == null) {
			return null;
		}
		Run run = start(level, player, tale, teller instanceof LivingEntity l ? l : null, factionAt(level, teller.blockPosition()), teller.blockPosition(), null);
		run.vars.put(TELLER, teller.getUUID().toString());
		run.vars.put(TOLD_DAY, Long.toString(day(level)));
		if (level.getOverworldClockTime() % 24000L >= NIGHT_FROM || KitchenCompat.drunk(player, 1)) {
			run.vars.put(CUPS, "1");
		}
		MutableComponent said = words(player, run, tale.start(), "rumour");
		return said == null ? Component.empty() : said;
	}

	// ---- books ---------------------------------------------------------------------------------------------------------------

	/** The book that starts {@code tale}. */
	static ItemStack book(Tale tale) {
		JsonObject b = Tale.object(tale.start(), "book");
		ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
		List<Filterable<Component>> pages = new ArrayList<>();
		for (String page : Tale.strings(b.get("pages"))) {
			pages.add(Filterable.passThrough(Component.literal(page)));
		}
		String title = Tale.string(b, "title", tale.title());
		String shortTitle = net.minecraft.util.StringUtil.truncateStringIfNecessary(title, WrittenBookContent.TITLE_MAX_LENGTH, false);
		book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough(shortTitle), Tale.string(b, "author", ""), 0, pages, true));
		CompoundTag tag = new CompoundTag();
		tag.putString(KEY_BOOK, tale.id);
		book.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		return book;
	}

	/** A tale's book found {@code where} ("ruin"), or on {@code mob}; empty if no tale writes one there. */
	static ItemStack bookFor(String where, @Nullable Entity mob, RandomSource random) {
		List<Tale> suit = new ArrayList<>();
		for (Tale tale : Tale.all()) {
			if (!tale.by().equals("book")) {
				continue;
			}
			JsonObject b = Tale.object(tale.start(), "book");
			for (String found : Tale.strings(b.get("found"))) {
				if (mob == null ? found.equals(where)
					: found.startsWith("mob:") && Quests.matches(found.substring(4), mob) && random.nextDouble() < Tale.decimal(b, "chance", 0.05)) {
					suit.add(tale);
					break;
				}
			}
		}
		return suit.isEmpty() ? ItemStack.EMPTY : book(suit.get(random.nextInt(suit.size())));
	}

	static String tagged(ItemStack stack, String key) {
		CustomData data = stack.isEmpty() ? null : stack.get(DataComponents.CUSTOM_DATA);
		return data == null ? "" : data.copyTag().getStringOr(key, "");
	}

	/** {@code player} opens a book: a tale's book starts its tale, where they stand, the first time they read it. */
	private static void read(ServerPlayer player, ItemStack stack) {
		Tale tale = Tale.get(tagged(stack, KEY_BOOK));
		if (tale == null || !(player.level() instanceof ServerLevel level) || level != Factions.level(level.getServer()) || !fits(player, tale)) {
			return;
		}
		Run run = start(level, player, tale, null, factionAt(level, player.blockPosition()), player.blockPosition(), null);
		// (where it points, for a look that way once its last page is read: TaleBooks)
		for (String at : Tale.object(tale.json, "places").keySet()) {
			BlockPos pos = place(level, run, tale, at);
			if (pos != null) {
				TaleBooks.pointed(player, pos);
			}
			break;
		}
	}

	private static void died(LivingEntity entity, DamageSource source) {
		if (!(entity.level() instanceof ServerLevel level)) {
			return;
		}
		if (source.getEntity() instanceof ServerPlayer && !(entity instanceof ServerPlayer) && !entity.entityTags().contains(TaleBooks.ROLLED)) {
			// (one looked over for a book already carries it, if it has one: TaleBooks)
			ItemStack book = bookFor("", entity, level.getRandom());
			if (!book.isEmpty()) {
				entity.spawnAtLocation(level, book);
			}
		}
		// (the one who asked is dead: what they asked dies with them)
		String id = entity.getUUID().toString();
		if (entity.entityTags().contains(GIVER_TAG) && TaleCast.cast(entity) == null) {
			ServerLevel world = Factions.level(level.getServer());
			List<String> gone = new ArrayList<>(world.getAttachedOrElse(GONE, List.of()));
			gone.add(id);
			while (gone.size() > GONE_MAX) {
				gone.remove(0);
			}
			world.setAttached(GONE, List.copyOf(gone));
		}
		for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
			State s = stateOrNull(p);
			if (s == null) {
				continue;
			}
			for (Run run : new ArrayList<>(s.runs)) {
				Tale told = Tale.get(run.tale);
				// (whoever passed on a rumour has no part in what it leads to)
				if (run.giver.equals(id) && TaleCast.cast(entity) == null && (told == null || !told.by().equals("rumour"))) {
					close(p, run, "", Component.translatable("tale.jaymoskingdoms.giver_died", run.giverName).getString(), true, QuestPast.FAILED);
				}
			}
		}
	}

	// ---- letters -------------------------------------------------------------------------------------------------------------

	private static ItemStack letter(ServerPlayer player, Run run, JsonObject letter, String key) {
		List<Component> lines = new ArrayList<>();
		for (String line : Tale.strings(Tale.pick(letter.get("lines"), facts(player, run)))) {
			lines.add(text(player, run, line));
		}
		CompoundTag tag = new CompoundTag();
		tag.putString(KEY_LETTER, key);
		// (in a tongue they can't read, it's gibberish until they can, or have it read to them)
		lines = TaleWays.written(player, run, letter, lines, tag);
		// (a letter meant for someone else carries their name, whoever's hand it ends in)
		String to = Tale.string(letter, "to", "");
		ItemStack stack = Letters.sealed(new Letters.Letter(to.isEmpty() ? Post.nameOf(player).getString() : text(player, run, to).getString(),
			text(player, run, Tale.string(letter, "from", "")), lines, Optional.empty()));
		stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		// (Andy's beat sheet, 2026-12-02: "the seal and hand are the sender's own (a black blot, a child's hand), so you know who
		// it's from before you open it": a letter may say its own, else each sender always seals and writes the same way)
		String from = text(player, run, Tale.string(letter, "from", "")).getString();
		int mark = Math.floorMod(from.hashCode(), SEALS);
		Component seal = letter.has("seal") ? text(player, run, Tale.string(letter, "seal", "")) : Component.translatable("tale.jaymoskingdoms.letter.seal." + mark);
		Component hand = letter.has("hand") ? text(player, run, Tale.string(letter, "hand", ""))
			: Component.translatable("tale.jaymoskingdoms.letter.hand." + Math.floorMod(from.hashCode() / SEALS, HANDS));
		stack.set(DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(List.of(
			seal.copy().withStyle(net.minecraft.ChatFormatting.DARK_GRAY, net.minecraft.ChatFormatting.ITALIC),
			hand.copy().withStyle(net.minecraft.ChatFormatting.DARK_GRAY, net.minecraft.ChatFormatting.ITALIC))));
		return stack;
	}

	/**
	 * (Written starts) A note in {@code player}'s pocket from whoever carried them in, if the tale writes one
	 * ({@code "start": {"carried": {"from", "seal", "hand", "lines"}}}), sealed and addressed in that one's own way.
	 */
	static void carried(ServerPlayer player, String taleId) {
		Tale tale = Tale.get(taleId);
		JsonObject note = tale == null ? null : Tale.object(tale.start(), "carried");
		if (note == null || !note.has("lines")) {
			return;
		}
		List<Component> lines = new ArrayList<>();
		for (String line : Tale.strings(note.get("lines"))) {
			lines.add(Component.literal(line));
		}
		String from = Tale.string(note, "from", "");
		ItemStack stack = Letters.sealed(new Letters.Letter(Post.nameOf(player).getString(), Component.literal(from), lines, Optional.empty()));
		List<Component> lore = new ArrayList<>();
		lore.add((note.has("seal") ? Component.literal(Tale.string(note, "seal", "")) : Component.translatable("tale.jaymoskingdoms.letter.seal." + Math.floorMod(from.hashCode(), SEALS)))
			.withStyle(net.minecraft.ChatFormatting.DARK_GRAY, net.minecraft.ChatFormatting.ITALIC));
		lore.add((note.has("hand") ? Component.literal(Tale.string(note, "hand", "")) : Component.translatable("tale.jaymoskingdoms.letter.hand." + Math.floorMod(from.hashCode() / SEALS, HANDS)))
			.withStyle(net.minecraft.ChatFormatting.DARK_GRAY, net.minecraft.ChatFormatting.ITALIC));
		stack.set(DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(lore));
		if (!player.getInventory().add(stack)) {
			player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
	}

	/** How many seals and hands a letter's sender may have (lang {@code tale.jaymoskingdoms.letter.seal.N} and {@code .hand.N}). */
	static final int SEALS = 8, HANDS = 8;

	private static boolean holdsLetter(ServerPlayer player, String key) {
		Inventory inv = player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			if (key.equals(tagged(inv.getItem(i), KEY_LETTER))) {
				return true;
			}
		}
		return false;
	}

	/** {@code player} breaks the seal on a letter ({@link Letters}): a tale's letter starts it, or wakes the tale that was resting on it. */
	static void opened(ServerPlayer player, ItemStack stack) {
		String key = tagged(stack, KEY_LETTER);
		// (one in a tongue they can't read does nothing until they can, or a priest or a librarian has read it to them)
		if (!TaleWays.read(player, stack) || key.isEmpty() || !(player.level() instanceof ServerLevel level) || level != Factions.level(level.getServer())) {
			return;
		}
		State s = state(player);
		if (key.startsWith("start:")) {
			Tale tale = Tale.get(key.substring(6));
			if (tale != null && s.due.remove(tale.id) != null && fits(player, tale)) {
				start(level, player, tale, null, factionAt(level, player.blockPosition()), player.blockPosition(), null);
			}
			return;
		}
		Run run = run(player, key);
		Tale tale = run == null ? null : Tale.get(run.tale);
		JsonObject step = tale == null ? null : tale.step(run.step);
		if (step != null && Tale.string(step, "do", "").equals("wait") && Tale.string(step, "wake", "none").equals("letter") && run.scratch.containsKey("sent")) {
			go(player, run, step.get("then"), null);
		}
	}

	// ---- steps -----------------------------------------------------------------------------------------------------------------

	/** {@code run}'s asker is noted as asking a tale still running ({@link #ASKING}), or no longer. */
	private static void asking(ServerLevel level, Run run, boolean asks) {
		if (run.giver.isEmpty()) {
			return;
		}
		ServerLevel world = Factions.level(level.getServer());
		List<String> all = new ArrayList<>(world.getAttachedOrElse(ASKING, List.of()));
		String key = run.instance + "/" + run.giver;
		if (asks ? !all.contains(key) && all.add(key) : all.remove(key)) {
			world.setAttached(ASKING, List.copyOf(all));
		}
	}

	/** Whether {@code id} asks a tale still running (of anyone, online or not), or is one of a running tale's people. */
	static boolean inTale(MinecraftServer server, UUID id) {
		String key = id.toString();
		for (String asks : Factions.level(server).getAttachedOrElse(ASKING, List.of())) {
			if (asks.endsWith("/" + key)) {
				return true;
			}
		}
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			State s = stateOrNull(p);
			if (s == null) {
				continue;
			}
			for (Run run : s.runs) {
				if (run.giver.equals(key) || run.cast.containsValue(key)) {
					return true;
				}
			}
		}
		return false;
	}

	/** Everyone who's in {@code run} with {@code player} and at the same step: them, and their party's members online. */
	static List<ServerPlayer> sharers(ServerPlayer player, Run run) {
		List<ServerPlayer> out = new ArrayList<>();
		out.add(player);
		for (ServerPlayer p : Parties.members(player)) {
			Run theirs = p == player ? null : run(p, run.instance);
			if (theirs != null && theirs.step.equals(run.step)) {
				out.add(p);
			}
		}
		return out;
	}

	/** {@code change} made to {@code run} for {@code player} and to the same run of everyone sharing it. */
	static void each(ServerPlayer player, Run run, Consumer<Run> change) {
		for (ServerPlayer p : sharers(player, run)) {
			Run theirs = p == player ? run : run(p, run.instance);
			if (theirs != null) {
				change.accept(theirs);
			}
		}
	}

	/**
	 * {@code run} moves on to {@code then} (a step's id, {@code end:<ending>}, or a switch to one), for {@code player} and
	 * everyone sharing it. {@code speaker}: whoever the player was just speaking with (a talk with them goes straight on).
	 */
	public static void go(ServerPlayer player, Run run, @Nullable JsonElement then, @Nullable LivingEntity speaker) {
		Tale from = Tale.get(run.tale);
		JsonObject left = from == null ? null : from.step(run.step);
		String done = left == null || run.scratch.containsKey(TaleWays.UNDONE) ? "" : Tale.string(left, "mark", "");
		if (!done.isEmpty()) {
			// (the step's own mark is set before its way on is picked, so the way on can turn on it)
			state(player).marks.add(done);
			TaleWays.learnt(player, done);
		}
		String kept = left == null || run.scratch.containsKey(TaleWays.UNDONE) ? "" : Tale.string(left, "remember", "");
		if (!kept.isEmpty() && !player.getAttachedOrElse(LIVED, List.of()).contains(kept)) {
			List<String> lived = new ArrayList<>(player.getAttachedOrElse(LIVED, List.of()));
			lived.add(kept);
			player.setAttached(LIVED, List.copyOf(lived));
		}
		JsonElement picked = Tale.pick(then, facts(player, run));
		String target = picked != null && picked.isJsonPrimitive() ? picked.getAsString() : "";
		if (target.isEmpty()) {
			JaymosKingdoms.LOGGER.warn("Tale {}: step {} leads nowhere", run.tale, run.step);
			return;
		}
		String chose = left == null ? "" : chose(player, run, left, then);
		for (ServerPlayer p : sharers(player, run)) {
			Run theirs = p == player ? run : run(p, run.instance);
			if (theirs == null) {
				continue;
			}
			if (left != null) {
				mapped(p, theirs, left, chose);
			}
			if (from != null && left != null && p.level() instanceof ServerLevel here) {
				TaleScenes.left(here, p, theirs, from, left);
			}
			leave(p, theirs);
			if (target.startsWith("end:")) {
				end(p, theirs, target.substring(4));
			} else {
				theirs.step = target;
				if (Tale.get(theirs.tale) instanceof Tale moved) {
					TaleTending.passed(moved, theirs, target);
				}
				enter(p, theirs, p == player ? speaker : null);
			}
			Quests.sync(p, true);
		}
	}

	/** Which way {@code reply} weighs, if it ends {@code tale} in a way that will be felt ({@link Weighs}). */
	private static int ends(@Nullable Tale tale, JsonObject reply) {
		JsonElement then = reply.get("then");
		if (tale == null || then == null || !then.isJsonPrimitive() || !then.getAsString().startsWith("end:")) {
			return 0;
		}
		String id = then.getAsString().substring(4);
		JsonObject ending = tale.ending(id);
		JsonObject karma = ending == null ? new JsonObject() : Tale.object(ending, "karma");
		return Weighs.deed(Tale.number(karma, "light", 0), Tale.number(karma, "malice", 0), Tale.number(karma, "blood", 0), "tale:" + tale.id + "/" + id);
	}

	// ---- the story map (Andy's pick e1) -------------------------------------------------------------------------------------

	/** What was chosen to leave {@code step} by {@code then}: the reply's words, or kill or mercy; empty where nothing was chosen. */
	private static String chose(ServerPlayer player, Run run, JsonObject step, @Nullable JsonElement then) {
		JsonObject reply = PICKED.get(player.getUUID());
		if (reply != null) {
			String say = Tale.string(reply, "say", "");
			return say.isEmpty() ? "" : text(player, run, say).getString();
		}
		if (Tale.string(step, "do", "").equals("foe") && step.has("spared")) {
			return then == step.get("spared") ? "#spared" : "#slain";
		}
		if (then != null && (then == step.get("failed") || then == step.get("late"))) {
			return "#missed";
		}
		return "";
	}

	/** How many ways out of {@code step} a choice of the player's can take (its replies' and kill or mercy's); 2 or more is a fork. */
	static int ways(JsonObject step) {
		Set<String> to = new HashSet<>();
		for (JsonObject reply : Tale.objects(step.get("replies"))) {
			leaves(reply.has("then") ? reply.get("then") : step.get("then"), to);
		}
		if (Tale.string(step, "do", "").equals("foe") && step.has("spared")) {
			leaves(step.get("slain"), to);
			leaves(step.get("spared"), to);
		}
		return to.size();
	}

	private static void leaves(@Nullable JsonElement e, Set<String> out) {
		if (e == null) {
			return;
		}
		if (e.isJsonPrimitive()) {
			out.add(e.getAsString());
		} else if (e.isJsonObject()) {
			for (JsonElement arm : e.getAsJsonObject().asMap().values()) {
				leaves(arm, out);
			}
		} else if (e.isJsonArray()) {
			e.getAsJsonArray().forEach(x -> leaves(x, out));
		}
	}

	/** {@code step} is being left: a part on {@code run}'s map, unless it was a quiet one with nothing to show and no fork. */
	private static void mapped(ServerPlayer player, Run run, JsonObject step, String chose) {
		int ways = ways(step);
		MutableComponent goal = Tale.flag(step, "hidden") ? null : words(player, run, step, "goal");
		if (goal == null && ways < 2 && chose.isEmpty()) {
			return;
		}
		String label = goal == null ? "" : goal.getString();
		String part = clean(label) + MAP_FIELD + clean(chose) + MAP_FIELD + ways;
		String was = run.vars.getOrDefault(MAP, "");
		List<String> parts = new ArrayList<>(was.isEmpty() ? List.of() : List.of(was.split(String.valueOf(MAP_PART))));
		parts.add(part);
		while (parts.size() > MAP_MAX) {
			parts.removeFirst();
		}
		run.vars.put(MAP, String.join(String.valueOf(MAP_PART), parts));
	}

	private static String clean(String s) {
		return s.replace(MAP_PART, ' ').replace(MAP_FIELD, ' ');
	}

	/** A map as the journal shows it, from what {@link #mapped} kept. */
	static List<MapPart> map(String kept) {
		List<MapPart> out = new ArrayList<>();
		if (kept.isEmpty()) {
			return out;
		}
		for (String part : kept.split(String.valueOf(MAP_PART))) {
			String[] f = part.split(String.valueOf(MAP_FIELD), -1);
			if (f.length < 3) {
				continue;
			}
			Component chose = f[1].startsWith("#") ? Component.translatable("journal.jaymoskingdoms.map.chose." + f[1].substring(1)) : Component.literal(f[1]);
			out.add(new MapPart(Component.literal(f[0]), chose, parse(f[2], 1)));
		}
		return out;
	}

	/** The open step is finished: its line goes in the journal, its mark is set, its wages paid, its quest taken down. */
	private static void leave(ServerPlayer player, Run run) {
		Tale tale = Tale.get(run.tale);
		JsonObject step = tale == null ? null : tale.step(run.step);
		if (step != null && player.level() instanceof ServerLevel level) {
			// (a step left undone, its days gone or the watch walked out on, isn't written up, marked or paid as done)
			boolean done = !run.scratch.containsKey(TaleWays.UNDONE);
			MutableComponent line = done ? words(player, run, step, "journal") : null;
			if (line != null) {
				note(run, line.getString());
			}
			String mark = done ? Tale.string(step, "mark", "") : "";
			if (!mark.isEmpty()) {
				state(player).marks.add(mark);
				TaleWays.learnt(player, mark);
			}
			if (done) {
				// (Written starts) the gates of the build this step opens
				WrittenStarts.open(player, Tale.strings(step.get("opens")));
			}
			// (gb-haggle) as much more as was haggled for
			int pay = done ? Haggle.talePay(Tale.pickNumber(step, "pay", facts(player, run), 0), run.vars) : 0;
			if (pay > 0) {
				Money.pay(player, faction(player, run), Money.worth(pay));
			}
			Quest q = Quests.quest(player, run.quest());
			if (q != null && q.kind() >= Quest.PACK) {
				QuestJobs.over(level, player, q);
			}
			if (Tale.string(step, "do", "").equals("search")) {
				// (the clues nobody picked up don't lie there for good)
				BlockPos site = place(level, run, tale, Tale.pickString(step, "at", facts(player, run), ""));
				String prefix = run.instance + "/" + run.step + "#";
				if (level.isLoaded(site)) {
					for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(site).inflate(CLUE_RANGE), e -> tagged(e.getItem(), KEY_CLUE).startsWith(prefix))) {
						e.discard();
					}
				}
			}
		}
		Quests.drop(player, run.quest());
		if (step != null && NightPlay.played(step)) {
			NightPlay.over(run.instance);
		}
		run.scratch.clear();
		run.wake = -1L;
	}

	/** {@code run}'s step is begun: what it hands over is handed over, its rest is counted from today, its quest goes in the log. */
	private static void enter(ServerPlayer player, Run run, @Nullable LivingEntity speaker) {
		Tale tale = Tale.get(run.tale);
		JsonObject step = tale == null ? null : tale.step(run.step);
		if (step == null || !(player.level() instanceof ServerLevel level)) {
			JaymosKingdoms.LOGGER.warn("Tale {} has no step {}: the run is dropped", run.tale, run.step);
			state(player).runs.remove(run);
			if (player.level() instanceof ServerLevel level) {
				asking(level, run, false);
				// (its people go their ways, those gone home with them)
				TaleCast.over(level, run, null);
			}
			return;
		}
		String kind = Tale.string(step, "do", "");
		boolean hidden = Tale.flag(step, "hidden");
		String who = Tale.pickString(step, "who", facts(player, run), "");
		boolean hearing = kind.equals("talk") && who.equals("giver") && (tale.by().equals("giver") || tale.by().equals("companion")
			|| tale.by().equals("master"));
		if (!run.taken && !hidden && !hearing) {
			take(level, player, run, tale);
		}
		String aim = Tale.pickString(step, "aim", facts(player, run), "");
		if (!aim.isEmpty()) {
			run.vars.put(AIM, aim);
		}
		TaleWays.entered(level, run, step);
		TaleWorld.run(level, run, step);
		// (what's seen as it opens: TaleScenes)
		TaleScenes.entered(level, player, run, tale, step);
		if (Tale.flag(step, "journal_open")) {
			// (the guided first hour's road: "write it down", and the journal's open to it, once)
			Journal.open(player);
		}
		for (JsonObject give : Tale.objects(step.get("give"))) {
			ItemStack given = thing(player, run, give);
			// (what they can read of it, they've read)
			TaleWays.read(player, given);
			give(player, given);
		}
		if (kind.equals("wait")) {
			run.wake = day(level) + Tale.between(step.get("days"), 1, level.getRandom());
		} else if (!hidden && run.taken) {
			Quests.set(player, quest(level, player, run, tale, step, kind));
		}
		if (kind.equals("talk") && speaker != null && is(run, who, speaker)) {
			say(player, run, step, speaker, 0);
		} else if (kind.equals("talk") && speaker != null && Tale.flag(step, "speaks_up")
			&& TaleScenes.who(level, player, run, who) instanceof LivingEntity next && next.isAlive() && next.distanceTo(player) < Menus.REACH) {
			// (another of those standing there says the next thing, without being asked)
			say(player, run, step, next, 0);
		} else if (kind.equals("name") && speaker != null && is(run, who, speaker)) {
			TaleWays.name(level, player, run, step, speaker);
		}
	}

	/** (gb-haggle) Asked for more, {@code giver} took offence: the tale they were putting to {@code player} is off. */
	private static void refused(ServerPlayer player, Run run, LivingEntity giver) {
		state(player).runs.remove(run);
		if (player.level() instanceof ServerLevel level) {
			asking(level, run, false);
		}
		Quests.withdraw(giver, QUEST);
		Quests.sync(player, true);
	}

	/** The tale is the player's now: the asker's offer is gone, and the party's members near are in it too. */
	private static void take(ServerLevel level, ServerPlayer player, Run run, Tale tale) {
		run.taken = true;
		// (one of the recurring cast who goes with you has a word about it)
		Characters.remark(player, "took");
		LivingEntity giver = entity(level, run.giverId());
		if (giver != null && tale.by().equals("giver")) {
			Quests.withdraw(giver, QUEST);
		}
		if (giver != null && !tale.by().equals("rumour")) {
			giver.addTag(GIVER_TAG);
		}
		// (where everything is, is settled before anyone else is in it, so the party agrees)
		for (String key : Tale.object(tale.json, "places").keySet()) {
			place(level, run, tale, key);
		}
		player.sendSystemMessage(Component.translatable("quest.jaymoskingdoms.accepted", Component.literal(tale.title())).withStyle(ChatFormatting.YELLOW));
		level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1.0F, 1.0F);
		takenOn(level, player, run, giver);
		for (ServerPlayer p : Parties.near(player, Parties.SHARE_RANGE)) {
			if (run(p, run.instance) != null || !fits(p, tale)) {
				continue;
			}
			Run theirs = new Run(run.instance, run.tale, run.step, run.giver, run.giverName, run.job, run.faction, run.home, run.wake, true, run.vars, run.cast,
				run.names, Map.of(), run.places, run.notes);
			state(p).runs.add(theirs);
			p.sendSystemMessage(Component.translatable("quest.jaymoskingdoms.accepted", Component.literal(tale.title())).withStyle(ChatFormatting.YELLOW));
			enter(p, theirs, null);
			Quests.sync(p, true);
		}
	}

	/**
	 * Andy (2026-12-09: "after accepting the quest ... the npc didnt respond to my acceptance"): a tale taken on in a talk
	 * with its giver is answered by them, in the reply's own {@code "they_say"} where the tale writes one, else in their
	 * temperament's words ({@code tale.jaymoskingdoms.taken_on.<tone>}). It lands in the talk's box as their reply, and the
	 * talk then goes back to the wheel.
	 */
	private static void takenOn(ServerLevel level, ServerPlayer player, Run run, @Nullable LivingEntity giver) {
		JsonObject reply = PICKED.get(player.getUUID());
		if (reply == null || giver == null || giver.distanceTo(player) > Menus.REACH) {
			return;
		}
		MutableComponent own = words(player, run, reply, "they_say");
		Component line = own != null ? own : Component.translatable("tale.jaymoskingdoms.taken_on." + SharedHistory.toneNoGreed(giver).key() + "."
			+ giver.getRandom().nextInt(TAKEN_ON_LINES), Recollections.nameTo(player, giver));
		Speech.tell(level, giver, player, line, Speech.WHITE);
	}

	public static @Nullable LivingEntity entity(ServerLevel level, @Nullable UUID id) {
		return id != null && level.getEntity(id) instanceof LivingEntity l && l.isAlive() ? l : null;
	}

	/** Whether {@code who} is {@code run}'s {@code role} (the giver, or one of its cast). */
	public static boolean is(Run run, String role, Entity who) {
		String id = who.getUUID().toString();
		return role.equals("giver") ? id.equals(run.giver) : id.equals(run.cast.get(role));
	}

	private static ItemStack thing(ServerPlayer player, Run run, JsonObject spec) {
		Identifier id = Identifier.tryParse(Tale.string(spec, "item", "minecraft:paper"));
		Item item = id == null ? Items.PAPER : BuiltInRegistries.ITEM.getOptional(id).orElse(Items.PAPER);
		ItemStack stack = new ItemStack(item, Math.max(1, Tale.number(spec, "count", 1)));
		String name = Tale.string(spec, "name", "");
		if (!name.isEmpty()) {
			stack.set(DataComponents.CUSTOM_NAME, text(player, run, name).withStyle(style -> style.withItalic(false).withColor(ChatFormatting.GOLD)));
		}
		List<Component> lore = new ArrayList<>();
		for (String line : Tale.strings(spec.get("lore"))) {
			lore.add(text(player, run, line).withStyle(style -> style.withItalic(false).withColor(ChatFormatting.GRAY)));
		}
		// (written in a tongue they can't read, it's gibberish until they can, or have it read to them)
		CompoundTag tag = new CompoundTag();
		lore = TaleWays.written(player, run, spec, lore, tag);
		String kept = Tale.string(spec, "keep", "");
		if (!kept.isEmpty()) {
			// (something the code looks for: Powers knows the letter by it)
			tag.putString(KEY_THING, kept);
		}
		List<String> pages = Tale.strings(spec.get("pages"));
		if (!pages.isEmpty()) {
			// (a book, to be opened and read)
			List<Filterable<Component>> read = new ArrayList<>();
			for (String page : pages) {
				read.add(Filterable.passThrough(text(player, run, page)));
			}
			stack.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough(name), "", 0, read, true));
		}
		if (!lore.isEmpty()) {
			stack.set(DataComponents.LORE, new ItemLore(lore));
		}
		if (!tag.isEmpty()) {
			stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		}
		return stack;
	}

	private static void give(ServerPlayer player, ItemStack stack) {
		if (!player.getInventory().add(stack) && !stack.isEmpty()) {
			player.drop(stack, false, Prediction.SERVER_ONLY);
		}
	}

	/**
	 * Andy's beat sheet, arrival shots: the first time {@code player} comes within {@link #ARRIVAL_RANGE} of a tale's key
	 * place (out in the wild, by the road, a ruin, a camp, another town; not their own town, a tavern or a home) a short
	 * establishing film of it plays ({@link com.jaymoskingdoms.films.PlaceIntros#arrival}), named as the tale names it.
	 */
	private static void arrival(ServerLevel level, ServerPlayer player, Run run, Tale tale, JsonObject step, String kind) {
		String key = placeKey(player, run, tale, step, kind);
		JsonObject p = key == null ? null : tale.place(key);
		if (p == null || !p.has("at") || !p.get("at").isJsonPrimitive() || !ARRIVAL_AT.contains(Tale.string(p, "at", ""))) {
			return;
		}
		BlockPos at = place(level, run, tale, key);
		if (flat(player, at) > ARRIVAL_RANGE) {
			return;
		}
		String name = Tale.string(p, "name", key);
		name = name.isEmpty() ? key : Character.toUpperCase(name.charAt(0)) + name.substring(1);
		com.jaymoskingdoms.films.PlaceIntros.arrival(player, "tale:" + tale.id + "/" + key, name,
			new net.minecraft.world.level.levelgen.structure.BoundingBox(at.getX() - ARRIVAL_BOX, at.getY() - 3, at.getZ() - ARRIVAL_BOX,
				at.getX() + ARRIVAL_BOX, at.getY() + 8, at.getZ() + ARRIVAL_BOX));
	}

	/** Arrival shots: how near counts as arriving, how big the place is taken to be (half-width), and which kinds of tale place get one. */
	static final double ARRIVAL_RANGE = 22.0;
	static final int ARRIVAL_BOX = 10;
	static final Set<String> ARRIVAL_AT = Set.of("near", "wild", "road", "ruin", "camp", "other_town", "burnt");

	/** The place a step happens at: the place it names, or where the one it's about waits. */
	private static @Nullable String placeKey(ServerPlayer player, Run run, Tale tale, JsonObject step, String kind) {
		Predicate<String> facts = facts(player, run);
		String key = switch (kind) {
			case "go", "escort" -> Tale.pickString(step, "to", facts, "");
			case "talk", "bring", "foe", "name", "tail" -> {
				JsonObject role = tale.role(Tale.pickString(step, "who", facts, ""));
				yield role == null ? "" : Tale.pickString(role, "at", facts, "");
			}
			default -> Tale.pickString(step, "at", facts, "");
		};
		return key.isEmpty() ? null : key;
	}

	/** The open step as a quest for the log. */
	private static Quest quest(ServerLevel level, ServerPlayer player, Run run, Tale tale, JsonObject step, String kind) {
		Predicate<String> facts = facts(player, run);
		String who = Tale.pickString(step, "who", facts, "");
		String key = placeKey(player, run, tale, step, kind);
		Optional<BlockPos> pos = key != null ? Optional.of(place(level, run, tale, key))
			: who.equals("giver") || kind.equals("defend") || kind.equals("lamps") ? Optional.of(BlockPos.of(run.home)) : Optional.empty();
		Long left = run.places.get("@" + who);
		if (left != null && (kind.equals("talk") || kind.equals("bring") || kind.equals("foe") || kind.equals("name"))) {
			// (they were walked somewhere else: that's where they are now)
			pos = Optional.of(BlockPos.of(left));
		}
		UUID giver = run.giverId();
		// (a captive or a criminal is set out by the job itself, at its camp: QuestJobs)
		boolean kidnap = kind.equals("rescue") || kind.equals("capture");
		Optional<UUID> other = kidnap ? Optional.empty() : who.equals("giver") || kind.equals("defend") ? Optional.ofNullable(giver) : Optional.ofNullable(uuid(run.cast.get(who)));
		String otherName = who.equals("giver") ? run.giverName : run.names.getOrDefault(who, "");
		if (kidnap) {
			// (whose kin the captive is, what the criminal did: after the bar, as on the board)
			otherName += "|" + (kind.equals("rescue") ? Tale.pickString(step, "kin", facts, "neighbour") : Tale.pickString(step, "crime", facts, "theft"));
		}
		int count = Tale.pickNumber(step, kind.equals("defend") ? "waves" : "count", facts, kind.equals("defend") ? 3 : 1);
		String side = kind.equals("defend") ? Tale.pickString(step, "from", facts, "") : "";
		if (!side.isEmpty()) {
			// (a town held against what comes from one side: a sleeper's stone, a camp)
			QuestJobs.FROM.put(run.quest(), place(level, run, tale, side));
		}
		int questKind = switch (kind) {
			case "slay" -> Quest.SLAY;
			case "defend" -> Quest.DEFEND;
			case "escort" -> Quest.TREK;
			case "pack" -> Quest.PACK;
			case "build" -> Quest.BUILD;
			case "blast" -> Quest.BLAST;
			case "stash" -> Quest.STASH;
			case "lamps" -> Quest.LAMPS;
			case "rescue" -> Quest.HOSTAGE;
			case "capture" -> Quest.CAPTURE;
			default -> Quest.TALE;
		};
		String target = switch (kind) {
			case "slay" -> Tale.pickString(step, "target", facts, "*monster");
			case "pack", "defend" -> Tale.pickString(step, "foes", facts, "minecraft:zombie");
			case "build" -> Tale.pickString(step, "blocks", facts, "#minecraft:fences");
			case "stash", "bring" -> Tale.pickString(step, "item", facts, "minecraft:bread");
			// (naming someone is a talk, to the log and the mark over their head)
			case "name" -> "talk";
			default -> kind;
		};
		return new Quest(run.quest(), questKind, QUEST + tale.id,
			new Quest.Giver(giver == null ? new UUID(0L, 0L) : giver, run.giverName, run.faction, false, run.job),
			new Quest.Objective(target, Math.max(1, count), 0, pos, other, otherName, key == null ? "" : placeName(tale, key), false),
			new Quest.Reward(0, List.of(), Optional.empty(), Optional.empty(), 0, 0, 0), level.getGameTime());
	}

	// ---- what the log shows (Quests asks) -----------------------------------------------------------------------------------

	static Component title(Quest q) {
		Tale tale = Tale.get(q.template().substring(QUEST.length()));
		return Component.literal(tale == null ? q.template() : tale.title());
	}

	/** What a tale's open step asks, for the tracker and the journal. */
	static Component goal(ServerPlayer player, Quest q) {
		Run run = runOf(player, q);
		Tale tale = run == null ? null : Tale.get(run.tale);
		JsonObject step = tale == null ? null : tale.step(run.step);
		if (step == null) {
			return Component.empty();
		}
		// (a watch being kept reads what was last seen or heard)
		String seen = run.scratch.get("seen");
		MutableComponent goal = seen != null ? Component.literal(seen) : words(player, run, step, "goal");
		Quest.Objective o = q.objective();
		if (goal == null) {
			String kind = Tale.string(step, "do", "");
			String name = o.otherName().contains("|") ? o.otherName().substring(0, o.otherName().indexOf('|')) : o.otherName();
			goal = Component.translatable("tale.jaymoskingdoms.goal." + kind, name.isEmpty() ? o.place() : name, o.place());
		}
		if (o.count() > 1 && (q.kind() == Quest.SLAY || q.kind() >= Quest.PACK || Tale.string(step, "do", "").equals("reap"))) {
			goal.append(Component.literal(" (" + o.progress() + "/" + o.count() + ")"));
		}
		// (when it can be done, and how long is left)
		Component after = player.level() instanceof ServerLevel level ? TaleWays.after(level, player, run, step) : null;
		if (after != null) {
			goal.append(after);
		}
		return goal;
	}

	/**
	 * What it's all for (Andy's pick "One plain aim", 2026-12-30): the open step's {@code aim}, or that of the last step that had
	 * one, or the tale's own; shown over the step in the tracker. Null for a tale without any.
	 */
	static @Nullable Component aim(ServerPlayer player, Quest q) {
		Run run = runOf(player, q);
		Tale tale = run == null ? null : Tale.get(run.tale);
		String aim = run == null || tale == null ? "" : run.vars.getOrDefault(AIM, Tale.string(tale.json, "aim", ""));
		return aim.isEmpty() ? null : text(player, run, aim);
	}

	/** Whether what the tracker reads for {@code q} is something seen on a watch, not a thing to do. */
	static boolean watching(ServerPlayer player, Quest q) {
		Run run = runOf(player, q);
		return run != null && run.scratch.containsKey("seen");
	}

	/** Whether {@code q} is a step of a guided tale ({@code "guided": true}): its marks show where to go, found or not ({@link QuestMarks}). */
	static boolean guided(Quest q) {
		Tale tale = ofTale(q) ? Tale.get(q.template().substring(QUEST.length())) : null;
		return tale != null && Tale.flag(tale.json, "guided");
	}

	/**
	 * The place {@code q}'s step itself names ({@link QuestMarks}), or null: it names none, or it isn't settled yet. Someone
	 * who's walked off elsewhere doesn't move it: where they've gone is for the player to see.
	 */
	static @Nullable BlockPos spot(ServerPlayer player, Quest q) {
		Run run = runOf(player, q);
		Tale tale = run == null ? null : Tale.get(run.tale);
		JsonObject step = tale == null ? null : tale.step(run.step);
		if (step == null) {
			return null;
		}
		if (run.places.containsKey("@" + Tale.pickString(step, "who", facts(player, run), ""))) {
			return null;
		}
		String key = placeKey(player, run, tale, step, Tale.string(step, "do", ""));
		if (key == null) {
			return null;
		}
		BlockPos at = place(Factions.level(player.level().getServer()), run, tale, key);
		JsonObject p = tale.place(key);
		// (a place still being looked for answers with home for a second or two)
		return at.asLong() == run.home && (p == null || !AT_HOME.contains(Tale.string(p, "at", "near"))) ? null : at;
	}

	/** Kinds of tale place that may well be the tale's own home. */
	private static final Set<String> AT_HOME = Set.of("home", "town", "tavern", "written");

	/** Whose head the mark goes over for a tale's step: the one to speak with, if the step has one. */
	static UUID markOn(Quest q) {
		return q.kind() == Quest.TALE && q.objective().other().isPresent() ? q.objective().other().get() : q.giver().uuid();
	}

	/** Whether a tale's step is one to go and speak with someone about (their mark shows gold). */
	static boolean spoken(Quest q) {
		return q.kind() == Quest.TALE && (q.objective().target().equals("talk") || q.objective().target().equals("bring")) && q.objective().other().isPresent();
	}

	/** How hard a tale's job step is, one to five stars. */
	static int stars(ServerPlayer player, Quest q) {
		Run run = runOf(player, q);
		Tale tale = run == null ? null : Tale.get(run.tale);
		JsonObject step = tale == null ? null : tale.step(run.step);
		return step == null ? 2 : Math.clamp(Tale.pickNumber(step, "stars", facts(player, run), 2), 1, 5);
	}

	/** ({@link QuestJobs}) Where a tale's captive is brought home to: the tale's home. Null if it isn't a tale's. */
	static @Nullable BlockPos home(ServerPlayer player, Quest q) {
		Run run = runOf(player, q);
		return run == null ? null : BlockPos.of(run.home);
	}

	/** ({@link QuestJobs}) A tale's job step is done. */
	static void jobDone(ServerPlayer player, Quest q) {
		Run run = runOf(player, q);
		Tale tale = run == null ? null : Tale.get(run.tale);
		JsonObject step = tale == null ? null : tale.step(run.step);
		if (step != null) {
			if (q.kind() == Quest.TREK && q.objective().other().isPresent() && player.level() instanceof ServerLevel level
				&& level.getEntity(q.objective().other().get()) instanceof Mob charge) {
				// (the one walked there stays there)
				String who = Tale.pickString(step, "who", facts(player, run), "");
				long at = charge.blockPosition().asLong();
				each(player, run, r -> r.places.put("@" + who, at));
			}
			if (q.kind() == Quest.HOSTAGE && q.objective().other().isPresent() && player.level() instanceof ServerLevel level
				&& level.getEntity(q.objective().other().get()) instanceof Mob freed) {
				// (the one brought home is the tale's own from now on, where they stand)
				String who = Tale.pickString(step, "who", facts(player, run), "");
				long at = freed.blockPosition().asLong();
				String id = freed.getStringUUID();
				each(player, run, r -> {
					r.cast.put(who, id);
					r.places.put("@" + who, at);
				});
				TaleCast.adopt(freed, run.instance, who);
			}
			go(player, run, step.get("then"), null);
		}
	}

	/** ({@link QuestJobs}) A tale's job step failed: the tale goes where the step says a failure leads, or the step is set again. */
	static void jobFailed(ServerPlayer player, Quest q, String why) {
		Run run = runOf(player, q);
		Tale tale = run == null ? null : Tale.get(run.tale);
		JsonObject step = tale == null ? null : tale.step(run.step);
		if (step == null || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		if ((why.equals("let_go") || why.equals("joined")) && step.has("let_go")) {
			// (a criminal let go, or taken into service: the tale says where that leads)
			go(player, run, step.get("let_go"), null);
			return;
		}
		if (step.has("failed")) {
			// (left undone for everyone sharing it: nobody is written up or paid for it)
			each(player, run, r -> r.scratch.put(TaleWays.UNDONE, "1"));
			go(player, run, step.get("failed"), null);
			return;
		}
		for (ServerPlayer p : sharers(player, run)) {
			Run theirs = p == player ? run : run(p, run.instance);
			if (theirs != null) {
				Quests.set(p, quest(level, p, theirs, tale, step, Tale.string(step, "do", "")));
				Quests.sync(p, true);
			}
		}
	}

	// ---- talking ---------------------------------------------------------------------------------------------------------------

	private static boolean waking(ServerLevel level, Run run, JsonObject step, String kind) {
		return kind.equals("wait") && Tale.string(step, "wake", "none").equals("giver") && run.wake >= 0 && day(level) >= run.wake;
	}

	/** Whether {@code who} has a part in one of {@code player}'s tales to speak just now (so using them is for the tale). */
	public static boolean pending(ServerPlayer player, LivingEntity who) {
		State s = stateOrNull(player);
		if (s == null || !(player.level() instanceof ServerLevel level)) {
			return false;
		}
		for (Run run : s.runs) {
			Tale tale = Tale.get(run.tale);
			JsonObject step = tale == null ? null : tale.step(run.step);
			if (step == null) {
				continue;
			}
			String kind = Tale.string(step, "do", "");
			String role = Tale.pickString(step, "who", facts(player, run), "");
			if (waking(level, run, step, kind) && is(run, "giver", who)
				|| (kind.equals("talk") || kind.equals("bring") || kind.equals("name")) && run.taken && is(run, role, who)
				|| kind.equals("foe") && is(run, role, who) && TaleCast.yielded(who)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether {@code giver} has something of {@code player}'s tale to say to them alone: a rest that's over and theirs to
	 * wake, or (a companion) something to ask. {@link PrivateWords} has them come and find the player for it.
	 */
	static boolean wantsWord(LivingEntity giver, ServerPlayer player) {
		State s = stateOrNull(player);
		if (s == null || !(giver.level() instanceof ServerLevel level)) {
			return false;
		}
		String id = giver.getUUID().toString();
		// (a close companion's own ask isn't sought out on the road: it waits for a night fire, FireAsks)
		for (Run run : s.runs) {
			Tale tale = run.giver.equals(id) ? Tale.get(run.tale) : null;
			JsonObject step = tale == null ? null : tale.step(run.step);
			if (step != null && waking(level, run, step, Tale.string(step, "do", ""))) {
				return true;
			}
		}
		return false;
	}

	/** The close companion with something of their own to ask {@code player} ({@link FireAsks}), if they're about; else null. */
	static @Nullable Mob askingCompanion(ServerLevel level, ServerPlayer player) {
		State s = stateOrNull(player);
		if (s == null || s.ask.isEmpty()) {
			return null;
		}
		String[] parts = s.ask.split("\\|");
		UUID id = parts.length > 1 ? uuid(parts[1]) : null;
		return id != null && level.getEntity(id) instanceof Mob m && m.isAlive() ? m : null;
	}

	/** A night at the fire went by without {@code player} going over to hear their companion: another night, or ({@code never}) not at all. */
	static void askPassed(ServerLevel level, ServerPlayer player, boolean never) {
		State s = stateOrNull(player);
		if (s == null || s.ask.isEmpty()) {
			return;
		}
		String[] parts = s.ask.split("\\|");
		s.ask = never || parts.length < 3 ? "" : parts[0] + "|" + parts[1] + "|" + day(level);
	}

	/**
	 * A foe still ahead in one of {@code player}'s tales, who might set someone to watch them ({@link Shadowers}): the
	 * run's instance and the foe's name, or null. A tale is watched once ({@code mark} on the run).
	 */
	static String @Nullable [] foeAhead(ServerPlayer player, String mark) {
		State s = stateOrNull(player);
		if (s == null) {
			return null;
		}
		for (Run run : s.runs) {
			Tale tale = run.taken && !run.vars.containsKey(mark) ? Tale.get(run.tale) : null;
			if (tale == null) {
				continue;
			}
			for (Map.Entry<String, JsonElement> e : Tale.object(tale.json, "steps").entrySet()) {
				if (!e.getValue().isJsonObject() || !Tale.string(e.getValue().getAsJsonObject(), "do", "").equals("foe")) {
					continue;
				}
				String role = Tale.string(e.getValue().getAsJsonObject(), "who", "");
				if (!role.isEmpty() && !run.vars.containsKey(DEAD + role)) {
					return new String[] {run.instance, run.names.getOrDefault(role, role)};
				}
			}
		}
		return null;
	}

	/** Marks the run {@code instance} of {@code player}'s with {@code mark}. */
	static void markRun(ServerPlayer player, String instance, String mark) {
		State s = stateOrNull(player);
		if (s != null) {
			for (Run run : s.runs) {
				if (run.instance.equals(instance)) {
					run.vars.put(mark, "1");
				}
			}
		}
	}

	/** Whether the tale on offer in {@code offer} ({@link #offer}) would be told to {@code player}: it's one for them. */
	static boolean tellsTo(ServerPlayer player, Quest offer) {
		Tale held = offer.template().startsWith(QUEST) ? Tale.get(offer.template().substring(QUEST.length())) : null;
		return held != null && fits(player, held);
	}

	/** Whether {@code giver} should wear the gold ! for a tale: a rest that's over and theirs to wake, or a companion with something to ask. */
	static boolean wants(LivingEntity giver) {
		if (!(giver.level() instanceof ServerLevel level)) {
			return false;
		}
		String id = giver.getUUID().toString();
		for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
			State s = stateOrNull(p);
			if (s == null) {
				continue;
			}
			if (!s.ask.isEmpty() && s.ask.split("\\|")[1].equals(id)) {
				return true;
			}
			for (Run run : s.runs) {
				if (!run.giver.equals(id)) {
					continue;
				}
				Tale tale = Tale.get(run.tale);
				JsonObject step = tale == null ? null : tale.step(run.step);
				if (step != null && waking(level, run, step, Tale.string(step, "do", ""))) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * {@code player} speaks with {@code who}: if one of their tales has something for the two of them, it's said. True if
	 * it was the tale's talk (the caller does nothing more).
	 */
	public static boolean talk(ServerPlayer player, LivingEntity who) {
		State s = stateOrNull(player);
		if (s == null || !(player.level() instanceof ServerLevel level)) {
			return false;
		}
		for (Run run : new ArrayList<>(s.runs)) {
			Tale tale = Tale.get(run.tale);
			JsonObject step = tale == null ? null : tale.step(run.step);
			if (step == null) {
				continue;
			}
			String kind = Tale.string(step, "do", "");
			String role = Tale.pickString(step, "who", facts(player, run), "");
			if (waking(level, run, step, kind) && is(run, "giver", who)) {
				go(player, run, step.get("then"), who);
				return true;
			}
			if (kind.equals("talk") && is(run, role, who)) {
				say(player, run, step, who, 0);
				return true;
			}
			if (kind.equals("name") && is(run, role, who)) {
				TaleWays.name(level, player, run, step, who);
				return true;
			}
			if (kind.equals("bring") && is(run, role, who)) {
				if (TaleWays.now(player, run, step)) {
					bring(level, player, run, step, who);
				} else {
					TaleWays.notNow(level, player, run, step, who);
				}
				return true;
			}
			if (kind.equals("foe") && is(run, role, who) && TaleCast.yielded(who)) {
				plea(player, run, step, who);
				return true;
			}
		}
		// a companion with something to ask
		if (!s.ask.isEmpty()) {
			String[] ask = s.ask.split("\\|");
			Tale tale = Tale.get(ask[0]);
			if (ask[1].equals(who.getUUID().toString())) {
				s.ask = "";
				if (tale != null && fits(player, tale)) {
					start(level, player, tale, who, factionAt(level, who.blockPosition()), who.blockPosition(), who);
					return true;
				}
			}
		}
		// how it goes with what they asked
		if (!OTHER_WORK.remove(player.getUUID())) {
			for (Run run : s.runs) {
				if (run.taken && is(run, "giver", who)) {
					howGoes(player, run, who);
					return true;
				}
			}
		}
		return false;
	}

	static boolean open(ServerPlayer player, Run run, String step) {
		State s = stateOrNull(player);
		return s != null && s.runs.contains(run) && run.step.equals(step);
	}

	/**
	 * Lines said in a talk step with no replies whose way on is straight into another talk with the same one: they're said
	 * together with that talk's lines, in one go, with no "Go on." between the two (Andy, 2026-12-08).
	 */
	private static final Map<UUID, List<Component>> CARRIED = new HashMap<>();
	/** The reply a player has just picked in a talk, while its way on is taken (so taking the tale on can be answered). */
	private static final Map<UUID, JsonObject> PICKED = new HashMap<>();
	/** How many ways each tone has of answering a tale taken on ({@code tale.jaymoskingdoms.taken_on.<tone>.<n>}). */
	static final int TAKEN_ON_LINES = 3;
	/** How many talk steps one go may run through (a loop of talks with no replies stops here). */
	private static final int CARRY_MAX = 12;

	/**
	 * {@code who} says the talk from page {@code page} on, every page in one go: they're clicked through in the talk box with
	 * no "Go on." between them (Andy, 2026-12-08: "You should click through these messages without a 'go on' every few
	 * messages."), and the replies come up after the last.
	 */
	private static void say(ServerPlayer player, Run run, JsonObject step, LivingEntity who, int page) {
		Predicate<String> facts = facts(player, run);
		if (!TaleWays.now(player, run, step) && player.level() instanceof ServerLevel level) {
			// (they keep hours: not at this one)
			TaleWays.notNow(level, player, run, step, who);
			return;
		}
		// (someone spoken with is someone met)
		String met = Tale.pickString(step, "who", facts, "");
		each(player, run, r -> r.vars.put(TaleWays.MET + met, "1"));
		List<String> pages = Tale.strings(Tale.pick(step.get("say"), facts));
		if (pages.isEmpty()) {
			go(player, run, step.get("then"), who);
			return;
		}
		// (what a talk step just before this one said, to be said with these lines)
		List<Component> carried = CARRIED.remove(player.getUUID());
		String at = run.step;
		int i = Math.min(page, pages.size() - 1);
		Tale told = Tale.get(run.tale);
		if (i == 0 && told != null && player.level() instanceof ServerLevel here) {
			// (what's seen as the talk opens: TaleScenes)
			TaleScenes.talking(here, player, run, told, step);
		}
		int last = pages.size() - 1;
		List<Menus.Choice> choices = new ArrayList<>();
		List<JsonObject> replies = Tale.objects(step.get("replies"));
		for (int n = 0; n < replies.size(); n++) {
			JsonObject reply = replies.get(n);
			String cond = Tale.string(reply, "if", "");
			JsonObject attempt = Tale.object(reply, "try");
			// (a try is made once)
			if (!cond.isEmpty() && !facts.test(cond) || !attempt.isEmpty() && run.vars.containsKey(TaleWays.tried(run, n))) {
				continue;
			}
			String words = Tale.string(reply, "say", "...");
			// (Andy 2026-12-09: "the player should always actually say something different than what is written") the
			// button reads the reply's "say"; picked, you say its "i_say", a line of its own (SaidLines)
			String shown = words;
			String spoken = Tale.string(reply, "i_say", words);
			MutableComponent label;
			boolean can = affords(player, run, reply);
			String price = attempt.isEmpty() ? null : "{coins:" + TaleWays.price(attempt, who) + "}";
			if (attempt.isEmpty()) {
				label = text(player, run, shown);
			} else {
				// (what a bribe will cost with this one, and how it's likely to go, in words)
				label = text(player, run, shown.replace("{price}", price))
					.append(" (").append(TaleWays.chance(player, run, attempt, who)).append(")");
				can &= TaleWays.canTry(player, run, attempt, who);
			}
			if (!spoken.equals(shown)) {
				label = SaidLines.as(label, text(player, run, price == null ? spoken : spoken.replace("{price}", price)));
			}
			int index = n;
			// (Andy's pick, 2026-12-27) a reply that ends the tale in a way that weighs is tinted for it
			choices.add(Menus.Choice.of(Weighs.by(ends(told, reply), label), can, p -> {
				if (open(p, run, at) && (!good(reply) || Vows.allows(p, "good", false))) {
					reply(p, run, step, reply, who, index);
				}
			}));
		}
		if (player.level() instanceof ServerLevel level) {
			TaleWays.voiceBefore(level, player, run, step);
		}
		boolean overheard = !run.taken && is(run, "giver", who) && TaleRumours.heard(player, run.tale) && !run.vars.containsKey(HEARD_SAID);
		boolean haggles = !run.taken && is(run, "giver", who) && !run.vars.containsKey(Haggle.TALE_VAR) && !Haggle.haggled(player, run.quest())
			&& Haggle.mayTale(who);
		List<Component> lines = new ArrayList<>(carried == null ? List.of() : carried);
		for (int k = i; k <= last; k++) {
			lines.add(text(player, run, pages.get(k)));
		}
		if (choices.isEmpty() && !overheard && !haggles && flowsOn(player, run, step, told, who) && lines.size() < CARRY_MAX * 4) {
			// (nothing to answer, and the same one talks on in the next step: no "Go on." between, it's all one talk)
			CARRIED.put(player.getUUID(), lines);
			go(player, run, step.get("then"), who);
			List<Component> left = CARRIED.remove(player.getUUID());
			if (left != null) {
				// (the next talk wasn't said after all: these lines go as they were, closing with a "Go on.")
				TaleCast.hold(who, player);
				Menus.ask(player, who, Introductions.called(player, who), left.getFirst(), left.subList(1, left.size()),
					List.of(Menus.Choice.of(Component.translatable("tale.jaymoskingdoms.go_on"), p -> {
					})));
			}
			return;
		}
		if (choices.isEmpty()) {
			choices.add(Menus.Choice.of(Component.translatable("tale.jaymoskingdoms.go_on"), p -> {
				if (open(p, run, at)) {
					go(p, run, step.get("then"), who);
				}
			}));
		}
		if (overheard) {
			// (they overheard it already: they can say so, and the giver's glad of it)
			choices.add(Menus.Choice.of(Component.translatable("tale.jaymoskingdoms.overhear.reply"), p -> {
				if (open(p, run, at)) {
					run.vars.put(HEARD_SAID, "1");
					if (p.level() instanceof ServerLevel here) {
						Speech.tell(here, who, p, Component.translatable("tale.jaymoskingdoms.overhear.known." + here.getRandom().nextInt(3)), Speech.WHITE);
					}
					McaCompat.hearts(who, p, 1);
					say(p, run, step, who, last);
				}
			}));
		}
		if (haggles) {
			// (gb-haggle) the tale's still being put to them: they may ask for more before they take it on
			choices.add(Menus.Choice.of(Component.translatable("tale.jaymoskingdoms.haggle"), p -> {
				if (open(p, run, at)) {
					if (Haggle.tale(p, who, run.vars, run.quest()) == Haggle.Outcome.OFFENCE) {
						refused(p, run, who);
					} else {
						say(p, run, step, who, last);
					}
				}
			}));
		}
		TaleCast.hold(who, player);
		Menus.ask(player, who, Introductions.called(player, who), lines.getFirst(), lines.subList(1, lines.size()), choices);
	}

	/**
	 * Whether {@code step}'s way on is straight into another talk step that {@code who} says, at an hour they'll say it: then
	 * the two go as one talk.
	 */
	private static boolean flowsOn(ServerPlayer player, Run run, JsonObject step, @Nullable Tale tale, LivingEntity who) {
		if (tale == null) {
			return false;
		}
		Predicate<String> facts = facts(player, run);
		String mark = run.scratch.containsKey(TaleWays.UNDONE) ? "" : Tale.string(step, "mark", "");
		// (go() sets the step's own mark before it picks the way on: so the way on is picked here with it set, a moment)
		boolean marked = !mark.isEmpty() && state(player).marks.add(mark);
		JsonElement picked;
		try {
			picked = Tale.pick(step.get("then"), facts);
		} finally {
			if (marked) {
				state(player).marks.remove(mark);
			}
		}
		String target = picked != null && picked.isJsonPrimitive() ? picked.getAsString() : "";
		JsonObject next = target.isEmpty() || target.startsWith("end:") || target.equals(run.step) ? null : tale.step(target);
		return next != null && Tale.string(next, "do", "").equals("talk") && is(run, Tale.pickString(next, "who", facts, ""), who)
			&& TaleWays.now(player, run, next) && !Tale.strings(Tale.pick(next.get("say"), facts)).isEmpty();
	}

	private static @Nullable Item item(String id) {
		Identifier key = Identifier.tryParse(id);
		return key == null ? null : BuiltInRegistries.ITEM.getOptional(key).orElse(null);
	}

	/** Whether {@code s} can be handed over in {@code run}: not another quest's thing, and no clue but one of this tale's own. */
	private static boolean spare(ItemStack s, Run run, boolean clue) {
		String tag = tagged(s, KEY_CLUE);
		return Quests.questOf(s) == null && (clue ? tag.startsWith(run.instance + "/") : tag.isEmpty());
	}

	private static int count(ServerPlayer player, Run run, Item item) {
		Inventory inv = player.getInventory();
		int n = 0;
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack s = inv.getItem(i);
			if (s.is(item) && (spare(s, run, false) || spare(s, run, true))) {
				n += s.getCount();
			}
		}
		return n;
	}

	/** Takes {@code n} of {@code item}: this tale's own clues first (the thing found is the thing shown), then any other. */
	private static void take(ServerPlayer player, Run run, Item item, int n) {
		Inventory inv = player.getInventory();
		for (int pass = 0; pass < 2; pass++) {
			for (int i = 0; i < inv.getContainerSize() && n > 0; i++) {
				ItemStack s = inv.getItem(i);
				if (s.is(item) && spare(s, run, pass == 0)) {
					int m = Math.min(n, s.getCount());
					s.shrink(m);
					n -= m;
				}
			}
		}
	}

	/** Whether {@code player} has what {@code reply} costs (an item, coins). */
	private static boolean affords(ServerPlayer player, Run run, JsonObject reply) {
		JsonObject needs = Tale.object(reply, "needs_item");
		Item item = needs.has("item") ? item(Tale.string(needs, "item", "")) : null;
		if (item != null && count(player, run, item) < Math.max(1, Tale.number(needs, "count", 1))) {
			return false;
		}
		int coins = Tale.number(reply, "needs_coins", 0);
		return coins <= 0 || Money.canPay(player, faction(player, run), Money.worth(coins));
	}

	/** A good choice, which the Ash Whisperer's pact forbids ({@link Vows}): a reply that goes against gain or vengeance. */
	private static boolean good(JsonObject reply) {
		List<String> against = Tale.strings(reply.get("against"));
		return against.contains(Convictions.Belief.GAIN.key) || against.contains(Convictions.Belief.VENGEANCE.key);
	}

	private static void reply(ServerPlayer player, Run run, JsonObject step, JsonObject reply, LivingEntity who, int index) {
		if (!affords(player, run, reply)) {
			return;
		}
		JsonObject attempt = Tale.object(reply, "try");
		if (!attempt.isEmpty()) {
			if (!TaleWays.canTry(player, run, attempt, who)) {
				return;
			}
			String tried = TaleWays.tried(run, index);
			each(player, run, r -> r.vars.put(tried, "1"));
			if (!TaleWays.attempt(player, run, attempt, who)) {
				// (it didn't take: the tale goes the way the try says, or the talk goes on without that reply)
				if (attempt.has("fail")) {
					go(player, run, attempt.get("fail"), who);
				} else {
					say(player, run, step, who, Integer.MAX_VALUE);
				}
				return;
			}
		}
		JsonObject needs = Tale.object(reply, "needs_item");
		Item item = needs.has("item") ? item(Tale.string(needs, "item", "")) : null;
		if (item != null) {
			take(player, run, item, Math.max(1, Tale.number(needs, "count", 1)));
		}
		int coins = Tale.number(reply, "needs_coins", 0);
		if (coins > 0) {
			Money.charge(player, faction(player, run), Money.worth(coins));
		}
		String mark = Tale.string(reply, "mark", "");
		MutableComponent line = words(player, run, reply, "journal");
		each(player, run, r -> {
			if (line != null) {
				note(r, line.getString());
			}
		});
		if (!mark.isEmpty()) {
			for (ServerPlayer p : sharers(player, run)) {
				state(p).marks.add(mark);
				TaleWays.learnt(p, mark);
			}
		}
		// (who comes back is the choice's to say; and a companion who can't stand by it goes)
		backFor(player, run, reply.get("returns"), "");
		if (player.level() instanceof ServerLevel level) {
			if (reply.has("lie")) {
				TaleWays.lied(level, player, run, Tale.object(reply, "lie"), who);
			}
			for (ServerPlayer p : sharers(player, run)) {
				TaleWays.voiceAfter(level, p, reply);
			}
		}
		affront(player, run, Tale.strings(reply.get("against")));
		// (a choice made where someone could see it: they may come about it)
		Tale told = Tale.get(run.tale);
		Witnesses.affronted(player, Tale.strings(reply.get("against")), told == null ? "" : told.title());
		if (told != null && reply.has("scene") && player.level() instanceof ServerLevel here) {
			// (what's seen as the line is said: the benches' cheer, a mutter, a laugh)
			TaleScenes.play(here, player, run, told, reply.get("scene"), true);
		}
		PICKED.put(player.getUUID(), reply);
		try {
			go(player, run, reply.has("then") ? reply.get("then") : step.get("then"), who);
		} finally {
			PICKED.remove(player.getUUID());
		}
	}

	/** Everyone sharing {@code run} with {@code player} did something {@code against} what their companions believe ({@link Convictions}). */
	private static void affront(ServerPlayer player, Run run, List<String> against) {
		if (against.isEmpty() || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		Tale tale = Tale.get(run.tale);
		Mob own = tale != null && tale.by().equals("companion") && entity(level, run.giverId()) instanceof Mob m ? m : null;
		for (ServerPlayer p : sharers(player, run)) {
			Convictions.affronted(p, against, p == player ? own : null);
			if (tale != null) {
				// (and the recurring cast in it remember who went against what they believe: Characters#fits)
				Characters.affronted(p, tale, against);
			}
		}
	}

	/**
	 * A choice (or a foe spared) says who comes back once {@code run} is over: {@code back} is a tale's returns object
	 * ({@code who} defaults to {@code who}). Kept on the run till its end; a later choice about the same one replaces it.
	 */
	private static void backFor(ServerPlayer player, Run run, @Nullable JsonElement back, String who) {
		if (back == null || !back.isJsonObject()) {
			return;
		}
		JsonObject b = back.getAsJsonObject().deepCopy();
		String role = Tale.string(b, "who", who);
		if (role.isEmpty()) {
			return;
		}
		b.addProperty("who", role);
		String kept = b.toString();
		each(player, run, r -> r.vars.put(BACK + role, kept));
	}

	private static void bring(ServerLevel level, ServerPlayer player, Run run, JsonObject step, LivingEntity who) {
		Predicate<String> facts = facts(player, run);
		Item item = item(Tale.pickString(step, "item", facts, ""));
		int count = Math.max(1, Tale.pickNumber(step, "count", facts, 1));
		if (item == null || count(player, run, item) < count) {
			Speech.tell(level, who, player, Component.translatable("tale.jaymoskingdoms.bring.short", count,
				item == null ? Component.empty() : new ItemStack(item).getHoverName()), Speech.WHITE);
			return;
		}
		take(player, run, item, count);
		MutableComponent thanks = words(player, run, step, "say");
		if (thanks != null) {
			Speech.tell(level, who, player, thanks, Speech.GOLD);
		}
		go(player, run, step.get("then"), who);
	}

	/** A beaten foe asks for their life: the player grants it, or says nothing (and may finish it, or walk away). */
	private static void plea(ServerPlayer player, Run run, JsonObject step, LivingEntity who) {
		String at = run.step;
		MutableComponent plea = words(player, run, step, "plea");
		MutableComponent mercy = words(player, run, step, "mercy");
		List<Menus.Choice> choices = new ArrayList<>();
		choices.add(Menus.Choice.of(mercy != null ? mercy : Component.translatable("tale.jaymoskingdoms.mercy"), p -> {
			// (mercy is a good choice: the Ash Whisperer's pact forbids it, Vows)
			if (open(p, run, at) && Vows.allows(p, "good", false)) {
				foeDone(p, run, who, false);
			}
		}));
		choices.add(Menus.Choice.of(Component.translatable("tale.jaymoskingdoms.silence"), p -> {
		}));
		Menus.ask(player, who, plea != null ? plea : Component.translatable("tale.jaymoskingdoms.plea"), choices);
	}

	/**
	 * ({@link TaleCast}) The foe of {@code run}'s open step is dead ({@code slain}) or was let go: the tale goes on the
	 * way the step says for each, and it's remembered (a foe spared remembers it; one cut down after yielding is seen).
	 */
	static void foeDone(ServerPlayer player, Run run, @Nullable LivingEntity foe, boolean slain) {
		Tale tale = Tale.get(run.tale);
		JsonObject step = tale == null ? null : tale.step(run.step);
		if (step == null || !Tale.string(step, "do", "").equals("foe") || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		String role = Tale.pickString(step, "who", facts(player, run), "");
		String name = run.names.getOrDefault(role, role);
		boolean yielded = foe != null && TaleCast.yielded(foe);
		if (!slain && foe != null) {
			MutableComponent thanks = words(player, run, step, "thanks");
			if (thanks != null) {
				Speech.tell(level, foe, player, thanks, Speech.WHITE);
			}
			Recollections.remember(foe, player, Recollections.Kind.SPARED, Component.empty());
			// (and whoever saw it may come and say so, in a few days: Witnesses)
			Witnesses.saw(player, foe, "spared", name, foe);
			each(player, run, r -> r.vars.put("~spared", name));
			// (who they come back as: the step says, or else it's in their nature)
			if (Tale.flag(step, "stay") && foe instanceof Mob mob) {
				// The next scene still needs this actor. Clear surrender without scheduling a second visitor.
				TaleCast.adopt(mob, run.instance, role);
				mob.setPermanentlyInvulnerable(true);
			} else {
				backFor(player, run, step.has("spared_returns") ? step.get("spared_returns") : sparedBack(foe), role);
			}
		} else if (slain && yielded && foe != null) {
			// (cut down after they'd yielded: whoever saw it won't forget)
			for (LivingEntity seen : level.getEntitiesOfClass(LivingEntity.class, foe.getBoundingBox().inflate(TaleCast.WITNESS_RANGE),
				e -> e != foe && e.isAlive() && (e instanceof Villager || TaleCast.cast(e) != null) && Temperaments.humanoid(e))) {
				Recollections.remember(seen, player, Recollections.Kind.CUT_DOWN, Component.literal(name));
			}
			each(player, run, r -> r.vars.put("~cut_down", name));
			Witnesses.saw(player, foe, "cut_down", name, foe);
			affront(player, run, List.of(Convictions.Belief.MERCY.key));
		}
		if (slain) {
			each(player, run, r -> r.vars.put(DEAD + role, "1"));
		}
		JsonElement then = slain || !step.has("spared") ? step.get("slain") : step.get("spared");
		go(player, run, then, null);
	}

	/** How a foe let go comes back when no step says: the spiteful and hotheaded for revenge, the proud with a warning, the brave and dutiful asking to join, the rest with thanks. */
	private static JsonObject sparedBack(LivingEntity foe) {
		Temperaments.Temperament t = Temperaments.of(foe);
		String as = t == null ? "thanks" : switch (t) {
			case SPITEFUL, HOTHEADED -> "revenge";
			case PROUD, SUSPICIOUS -> "warning";
			case BRAVE, DUTIFUL -> "recruit";
			default -> "thanks";
		};
		JsonObject b = new JsonObject();
		b.addProperty("as", as);
		com.google.gson.JsonArray days = new com.google.gson.JsonArray();
		days.add(SPARED_BACK_DAYS[0]);
		days.add(SPARED_BACK_DAYS[1]);
		b.add("days", days);
		b.addProperty("default", true);
		return b;
	}

	private static void howGoes(ServerPlayer player, Run run, LivingEntity giver) {
		List<Menus.Choice> choices = new ArrayList<>();
		choices.add(Menus.Choice.of(Component.translatable("tale.jaymoskingdoms.howgoes.still"), p -> {
		}));
		choices.add(Menus.Choice.of(Component.translatable("tale.jaymoskingdoms.howgoes.other"), p -> {
			OTHER_WORK.add(p.getUUID());
			Quests.openLater(p, giver);
		}));
		choices.add(Menus.Choice.of(Component.translatable("tale.jaymoskingdoms.howgoes.give_up"), p -> {
			State s = stateOrNull(p);
			if (s != null && s.runs.contains(run) && p.level() instanceof ServerLevel level) {
				Speech.tell(level, giver, p, Component.translatable("tale.jaymoskingdoms.howgoes.given_up"), Speech.RED);
				giveUp(level, p, run);
			}
		}));
		Tale tale = Tale.get(run.tale);
		Trespass.receive(player, giver);
		Menus.ask(player, giver, Component.translatable("tale.jaymoskingdoms.howgoes", Component.literal(tale == null ? "" : tale.title())), choices);
	}

	/** {@code player} walks out on {@code run}: it's written down as given up, and the asker's settlement thinks less of them. */
	static void giveUp(ServerLevel level, ServerPlayer player, Run run) {
		Faction f = faction(player, run);
		if (f != null) {
			Reputation.change(player, f, -ABANDON_REPUTATION);
		}
		Tale tale = Tale.get(run.tale);
		if (tale != null && tale.by().equals("companion") && entity(level, run.giverId()) instanceof Mob companion) {
			Bonds.add(companion, player.getUUID(), -COMPANION_BOND_FAILED);
			Convictions.belowMinimum(companion, player);
		}
		close(player, run, "given_up", Component.translatable("tale.jaymoskingdoms.gave_up").getString(), true, QuestPast.GIVEN_UP);
	}

	// ---- a Z Fighter's sagas (Z Fighter beat sheet Z1, S1) ------------------------------------------------------------------

	/** How often a master with a saga for the player looks for them (ticks), how near, and how long before one tries again. */
	static final int MASTER_TICKS = 200;
	static final double MASTER_RANGE = 48.0;
	static final long MASTER_AGAIN = 20L * 60 * 5;
	static final String MASTER_TAG = "jaymospowers_master", KEEPER_TAG = "jaymospowers_keeper";
	/** When a master may next ask each player for a word. */
	private static final Map<UUID, Long> MASTER_ASKED = new HashMap<>();

	/**
	 * A tale that starts {@code "by": "master"}: a Z Fighter master (or, {@code "keeper": true}, the Keeper of the Lookout)
	 * near the player, with that saga to tell them, asks them for a private word, and it's told there.
	 */
	private static void masters(ServerLevel level, ServerPlayer player) {
		long now = level.getGameTime();
		if (PrivateWords.busy(player.getUUID()) || MASTER_ASKED.getOrDefault(player.getUUID(), Long.MIN_VALUE) > now) {
			return;
		}
		for (Tale tale : Tale.all()) {
			if (!tale.by().equals("master") || !fits(player, tale)) {
				continue;
			}
			String tag = Tale.flag(tale.start(), "keeper") ? KEEPER_TAG : MASTER_TAG;
			Mob best = null;
			double bestD = MASTER_RANGE * MASTER_RANGE;
			for (Mob mob : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(MASTER_RANGE),
				m -> m.isAlive() && m.entityTags().contains(tag) && !Downed.isDowned(m) && !PrivateWords.taken(m))) {
				double d = mob.distanceToSqr(player);
				if (d < bestD) {
					best = mob;
					bestD = d;
				}
			}
			if (best != null) {
				Mob master = best;
				if (PrivateWords.begin(player, master, PrivateWords.Why.ERRAND, p -> {
					if (fits(p, tale) && p.level() instanceof ServerLevel there) {
						start(there, p, tale, master, factionAt(there, master.blockPosition()), master.blockPosition(), master);
					}
				})) {
					MASTER_ASKED.put(player.getUUID(), now + MASTER_AGAIN);
				}
				return;
			}
		}
	}

	/**
	 * (Jaymo's Powers, by reflection) {@code player} asked {@code master} about the old story themselves: a saga of his
	 * that suits them begins now, its first words said. False if he has none for them (Powers then tells it its own way).
	 */
	public static boolean startMaster(ServerPlayer player, LivingEntity master) {
		if (!(player.level() instanceof ServerLevel level)) {
			return false;
		}
		boolean keeper = master.entityTags().contains(KEEPER_TAG);
		for (Tale tale : Tale.all()) {
			if (tale.by().equals("master") && Tale.flag(tale.start(), "keeper") == keeper && fits(player, tale)) {
				start(level, player, tale, master, factionAt(level, master.blockPosition()), master.blockPosition(), master);
				return true;
			}
		}
		return false;
	}

	/**
	 * A {@code "do": "zfighter"} step: Jaymo's Powers plays its part ({@code op}, {@code arg}: a saga begun, a test, a
	 * lesson, a sleeper's waking...), and when it's over says how it went. That's kept as {@code zf} ({@code zf=spared})
	 * for the steps after, and the tale goes on.
	 */
	private static void zfighter(ServerLevel level, ServerPlayer player, Run run, JsonObject step) {
		LivingEntity giver = entity(level, run.giverId());
		Predicate<String> facts = facts(player, run);
		String op = Tale.pickString(step, "op", facts, "");
		String arg = Tale.pickString(step, "arg", facts, "");
		if (arg.startsWith("{pos:") && arg.endsWith("}")) {
			// (a place of the tale's, handed over as "x y z": the camp a rival was seen at...)
			Tale tale = Tale.get(run.tale);
			if (tale != null) {
				BlockPos at = place(level, run, tale, arg.substring(5, arg.length() - 1));
				arg = at.getX() + " " + at.getY() + " " + at.getZ();
			}
		}
		String begun = "zf:" + run.step;
		if (!run.scratch.containsKey(begun)) {
			run.scratch.put(begun, "1");
			PowersCompat.zfighterBegin(player, giver, op, arg);
		}
		String out = PowersCompat.zfighterCheck(player, giver, op, arg);
		if (out != null) {
			run.scratch.remove(begun);
			run.vars.put("zf", out);
			go(player, run, step.get("then"), null);
		}
	}

	// ---- the watch ---------------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		int tick = server.getTickCount();
		if (tick % WATCH_TICKS != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long today = day(level);
		for (ServerPlayer player : new ArrayList<>(server.getPlayerList().getPlayers())) {
			if (player.level() != level && !player.isSpectator() && player.isAlive()) {
				// Only record the crossing. The cast, quest markers and next step stay in the home world.
				State away = stateOrNull(player);
				if (away != null) {
					for (Run run : away.runs) {
						Tale tale = run.taken ? Tale.get(run.tale) : null;
						JsonObject step = tale == null ? null : tale.step(run.step);
						if (step != null && "expedition".equals(Tale.string(step, "do", ""))
							&& player.level().dimension().identifier().toString().equals("minecraft:" + Tale.string(step, "world", ""))) {
							run.scratch.putIfAbsent("crossed", "1");
						}
					}
				}
			}
			if (player.level().dimension() == SOLMERE && !player.isSpectator() && player.isAlive()) {
				onSolmere(level, player);
			}
		}
		for (ServerPlayer player : new ArrayList<>(level.players())) {
			State s = stateOrNull(player);
			Long last = DAY.put(player.getUUID(), today);
			if (last == null || last != today) {
				daily(level, player, today);
				s = stateOrNull(player);
			}
			if (s == null || player.isSpectator() || !player.isAlive()) {
				continue;
			}
			for (Run run : new ArrayList<>(s.runs)) {
				if (s.runs.contains(run)) {
					watch(level, player, s, run, tick, today);
				}
			}
			if (tick % MASTER_TICKS == 0) {
				masters(level, player);
			}
			visits(level, player, s, today);
			TaleWays.later(level, player, s, today);
		}
	}

	private static final net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> SOLMERE = net.minecraft.resources.ResourceKey.create(
		net.minecraft.core.registries.Registries.DIMENSION, Identifier.fromNamespaceAndPath("jaymospowers", "solmere"));
	/** Those of Powers' steps that are played out on Solmere, by how they begin. */
	private static final List<String> ON_SOLMERE = List.of("bell_", "letter", "child_fly", "child_home", "child_end");

	/**
	 * A tale waits for {@code player} to be home again, as its people and places are; but one that has gone to Solmere with them
	 * goes on there, a step after another, as long as each is Powers' to play.
	 */
	private static void onSolmere(ServerLevel level, ServerPlayer player) {
		State s = stateOrNull(player);
		if (s == null) {
			return;
		}
		for (Run run : new ArrayList<>(s.runs)) {
			Tale tale = Tale.get(run.tale);
			JsonObject step = tale == null || !run.taken ? null : tale.step(run.step);
			if (step == null || !Tale.string(step, "do", "").equals("zfighter")) {
				continue;
			}
			String op = Tale.pickString(step, "op", facts(player, run), "");
			if (ON_SOLMERE.stream().anyMatch(op::startsWith) && s.runs.contains(run)) {
				zfighter(level, player, run, step);
			}
		}
	}

	private static void watch(ServerLevel level, ServerPlayer player, State s, Run run, int tick, long today) {
		Tale tale = Tale.get(run.tale);
		JsonObject step = tale == null ? null : tale.step(run.step);
		if (step == null) {
			// (its file is gone, or changed under it: its people go their ways, those gone home with them)
			Quests.drop(player, run.quest());
			s.runs.remove(run);
			asking(level, run, false);
			TaleCast.over(level, run, null);
			return;
		}
		if (tick % CLUE_TICKS == 0 && tale.by().equals("written") && writtenGone(level, player, run, tale, step)) {
			return;
		}
		String kind = Tale.string(step, "do", "");
		String before = run.step;
		if (run.vars.containsKey(TaleWays.CANDLE) && TaleWays.candle(level, run, "white".equals(run.vars.get(TaleWays.CANDLE)) ? "white" : "black")) {
			run.vars.remove(TaleWays.CANDLE);
		}
		if (run.taken && TaleWays.late(level, run, step)) {
			// (its days ran out: the tale goes on without them, all of them)
			each(player, run, r -> r.scratch.put(TaleWays.UNDONE, "1"));
			go(player, run, step.get("late"), null);
			return;
		}
		boolean now = TaleWays.now(player, run, step);
		if (run.taken) {
			arrival(level, player, run, tale, step, kind);
			// (its clocks seen and talked of: TaleClocks)
			TaleClocks.tend(level, player, run, tale, tick);
		}
		switch (kind) {
			case "go" -> {
				BlockPos at = place(level, run, tale, Tale.pickString(step, "to", facts(player, run), ""));
				if (now && flat(player, at) <= Tale.number(step, "radius", GO_RADIUS)) {
					go(player, run, step.get("then"), null);
				}
			}
			case "search" -> {
				if (now) {
					search(level, player, run, tale, step, tick);
				}
			}
			case "vigil" -> TaleWays.vigil(level, player, run, tale, step);
			case "lesson" -> LessonSteps.watch(level, player, run, step);
			case "tail" -> TaleWays.tail(level, player, run, tale, step);
			case "reap" -> TaleWays.reap(level, player, run, tale, step);
			case "slay" -> {
				Quest q = Quests.quest(player, run.quest());
				if (q != null && q.counted()) {
					go(player, run, step.get("then"), null);
				}
			}
			case "expedition" -> {
				if (run.scratch.containsKey("crossed")) {
					Item proof = item(Tale.string(step, "item", ""));
					if (proof != null && count(player, run, proof) >= Tale.number(step, "count", 1)) {
						go(player, run, step.get("then"), null);
					}
				}
			}
			case "gather" -> {
				BlockPos at = place(level, run, tale, Tale.string(step, "at", ""));
				if (flat(player, at) <= GO_RADIUS) {
					String target = Tale.string(step, "target", "");
					if (level.getEntitiesOfClass(Mob.class, new AABB(at).inflate(8.0), mob -> mob.isAlive()
						&& target.equals(String.valueOf(BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType())))).size() >= Tale.number(step, "count", 1)) {
						go(player, run, step.get("then"), null);
					}
				}
			}
			case "wait" -> rest(level, player, run, step, today);
			case "cutscene" -> {
				if (now && run.taken) {
					TaleCutscenes.watch(level, player, run, tale, step);
				}
			}
			case "zfighter" -> {
				if (now) {
					zfighter(level, player, run, step);
				}
			}
			default -> {
			}
		}
		if (s.runs.contains(run) && run.step.equals(before) && run.taken) {
			places(player, run);
			TaleCast.tend(level, player, run, tale, step, kind);
			// (whoever keeps an eye on them through the tale: TaleTending)
			TaleTending.tend(level, player, run, tale, step, kind);
			// (an escort's charge is known once they've been set out)
			// (the one the step is about is known once they've been set out, and again if someone new had to stand in for them)
			Quest q = Quests.quest(player, run.quest());
			String who = Tale.pickString(step, "who", facts(player, run), "");
			UUID about = who.isEmpty() || who.equals("giver") ? null : uuid(run.cast.get(who));
			if (q != null && about != null && !q.objective().other().map(about::equals).orElse(false)) {
				Quest.Objective o = q.objective();
				Quests.put(player, q.withObjective(new Quest.Objective(o.target(), o.count(), o.progress(), o.pos(), Optional.of(about), o.otherName(), o.place(), o.spawned())));
				Quests.sync(player, true);
			}
		}
	}

	/** A rest: when its days are up it goes on by itself, or a runner sets out with its letter (the asker's ! is {@link #wants}). */
	private static void rest(ServerLevel level, ServerPlayer player, Run run, JsonObject step, long today) {
		if (run.wake < 0 || today < run.wake) {
			return;
		}
		String wake = Tale.string(step, "wake", "none");
		if (wake.equals("none")) {
			go(player, run, step.get("then"), null);
		} else if (wake.equals("letter")) {
			long sent = parse(run.scratch.getOrDefault("sent", "-1"), -1);
			boolean lost = sent >= 0 && today >= sent + LETTER_RESEND_DAYS && !holdsLetter(player, run.instance);
			if ((sent < 0 || lost) && TaleCast.canVisit(level, player)) {
				ItemStack letter = letter(player, run, Tale.object(step, "letter"), run.instance);
				TaleCast.sendLetter(level, player, letter, () -> each(player, run, r -> r.scratch.put("sent", Long.toString(day(level)))));
			}
		}
	}

	/** A scene to search: its clues are laid when someone comes near, shown now and then, and counted as they're picked up. */
	private static void search(ServerLevel level, ServerPlayer player, Run run, Tale tale, JsonObject step, int tick) {
		Predicate<String> facts = facts(player, run);
		String key = Tale.pickString(step, "at", facts, "");
		BlockPos site = place(level, run, tale, key);
		if (flat(player, site) > SET_OUT_RANGE) {
			return;
		}
		site = ground(level, run, tale, key);
		if (site == null) {
			return;
		}
		List<JsonObject> clues = new ArrayList<>();
		for (JsonObject clue : Tale.objects(step.get("clues"))) {
			String cond = Tale.string(clue, "if", "");
			clues.add(cond.isEmpty() || facts.test(cond) ? clue : null);
		}
		Set<String> found = new HashSet<>(List.of(run.scratch.getOrDefault("found", "").split(",")));
		found.remove("");
		// what's in the pack now
		Inventory inv = player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			String tag = tagged(inv.getItem(i), KEY_CLUE);
			int hash = tag.indexOf('#');
			if (hash < 0 || !tag.substring(0, hash).equals(run.instance + "/" + run.step)) {
				continue;
			}
			String n = tag.substring(hash + 1);
			int index = parse(n, -1);
			if (found.add(n) && index >= 0 && index < clues.size() && clues.get(index) != null) {
				JsonObject clue = clues.get(index);
				String line = Tale.string(clue, "journal", "");
				String all = String.join(",", found);
				// (what the clue tells is known, if they can read it: to everyone sharing the tale, as what it proves is)
				String mark = Tale.string(clue, "mark", "");
				if (TaleWays.read(player, inv.getItem(i)) && !mark.isEmpty()) {
					for (ServerPlayer p : sharers(player, run)) {
						state(p).marks.add(mark);
						TaleWays.learnt(p, mark);
					}
				}
				each(player, run, r -> {
					r.scratch.put("found", all);
					if (!line.isEmpty()) {
						note(r, text(player, r, line).getString());
					}
				});
				level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8F, 1.2F);
			}
		}
		int there = 0;
		for (JsonObject clue : clues) {
			// (an echo clue is only seen with a soul fire lantern: it helps, but nobody needs one to finish)
			there += clue == null || clue.has("echo") ? 0 : 1;
		}
		int need = Math.min(there, Tale.pickNumber(step, "need", facts, there));
		if (found.size() >= need) {
			go(player, run, step.get("then"), null);
			return;
		}
		if (tick % CLUE_TICKS != 0) {
			return;
		}
		// the ones not yet found lie where they were left (laid again if something took them)
		String prefix = run.instance + "/" + run.step + "#";
		List<ItemEntity> lying = level.getEntitiesOfClass(ItemEntity.class, new AABB(site).inflate(CLUE_RANGE), e -> tagged(e.getItem(), KEY_CLUE).startsWith(prefix));
		for (int i = 0; i < clues.size(); i++) {
			JsonObject clue = clues.get(i);
			if (clue == null || clue.has("echo") || found.contains(Integer.toString(i))) {
				continue;
			}
			String tag = prefix + i;
			ItemEntity lies = null;
			for (ItemEntity e : lying) {
				if (tagged(e.getItem(), KEY_CLUE).equals(tag)) {
					lies = e;
				}
			}
			String spot = Tale.string(clue, "spot", "");
			BlockPos exact = spot.isEmpty() ? null : place(level, run, tale, spot);
			if (exact != null && !Steading.bare(level, exact)) {
				// (under a stone nobody has lifted yet)
				continue;
			}
			if (lies == null) {
				// (something keeps taking it: after a few it's counted as seen, so nothing is farmed and nobody is stuck)
				int laid = parse(run.scratch.getOrDefault("laid" + i, "0"), 0);
				if (laid >= CLUE_LAYS) {
					String n = Integer.toString(i);
					each(player, run, r -> r.scratch.merge("found", n, (was, add) -> was.isEmpty() ? add : was + "," + add));
					continue;
				}
				String count = Integer.toString(laid + 1);
				String slot = "laid" + i;
				each(player, run, r -> r.scratch.put(slot, count));
				ItemStack stack = thing(player, run, clue);
				stack.setCount(1);
				CustomData kept = stack.get(DataComponents.CUSTOM_DATA);
				CompoundTag data = kept == null ? new CompoundTag() : kept.copyTag();
				data.putString(KEY_CLUE, tag);
				stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
				stack.set(DataComponents.MAX_STACK_SIZE, 1);
				// (on a written start's mark, just where its maker put it)
				// (a clue with a "spot" lies at that place of the tale's)
				BlockPos at = exact != null ? exact : written(tale, key) ? site : Construction.standable(level, site.offset(level.getRandom().nextInt(CLUE_SPREAD * 2 + 1) - CLUE_SPREAD, 0,
					level.getRandom().nextInt(CLUE_SPREAD * 2 + 1) - CLUE_SPREAD), 3);
				lies = new ItemEntity(level, at.getX() + 0.5, at.getY() + 0.2, at.getZ() + 0.5, stack, 0.0, 0.0, 0.0);
				lies.setUnlimitedLifetime();
				lies.setNoPickUpDelay();
				level.addFreshEntity(lies);
			}
			level.sendParticles(player, ParticleTypes.END_ROD, true, false, lies.getX(), lies.getY() + 0.5, lies.getZ(), 2, 0.1, 0.25, 0.1, 0.0);
		}
	}

	// ---- echoes (Echoes) ----------------------------------------------------------------------------------------------------

	/**
	 * The echoes {@code player}'s tales leave at the scenes they are searching: one for each echo clue (a clue with an
	 * {@code echo}: who did what there) not yet found, at its scene, for a soul fire lantern near it ({@link Echoes#CLUE_NEAR}).
	 */
	static List<Echoes.Spot> echoSpots(ServerPlayer player) {
		State s = stateOrNull(player);
		if (s == null) {
			return List.of();
		}
		ServerLevel level = player.level();
		List<Echoes.Spot> out = new ArrayList<>();
		for (Run run : s.runs) {
			Tale tale = run.taken ? Tale.get(run.tale) : null;
			JsonObject step = tale == null ? null : tale.step(run.step);
			if (step == null || !Tale.string(step, "do", "").equals("search")) {
				continue;
			}
			Predicate<String> facts = facts(player, run);
			String key = Tale.pickString(step, "at", facts, "");
			if (!run.places.containsKey("~" + key)) {
				// (its ground isn't settled until someone has come near it)
				continue;
			}
			BlockPos site = place(level, run, tale, key);
			if (!site.closerThan(player.blockPosition(), Echoes.CLUE_NEAR)) {
				continue;
			}
			Set<String> found = new HashSet<>(List.of(run.scratch.getOrDefault("found", "").split(",")));
			List<JsonObject> clues = Tale.objects(step.get("clues"));
			for (int i = 0; i < clues.size(); i++) {
				JsonObject clue = clues.get(i);
				String cond = Tale.string(clue, "if", "");
				if (clue.has("echo") && !found.contains(Integer.toString(i)) && (cond.isEmpty() || facts.test(cond))) {
					out.add(new Echoes.Spot("c:" + run.instance + "|" + run.step + "|" + i, site));
				}
			}
		}
		return out;
	}

	/**
	 * {@code player} has played the tale echo {@code id} ({@code instance|step|clue}): its figures doing what its clue's
	 * {@code echo} says, at its scene. Seen, the clue is found, as if picked up: its journal line goes in the tale's notes
	 * and the journal's Secrets page, and what it marks is known.
	 */
	static Echoes.@Nullable Scene echoScene(ServerPlayer player, String id) {
		String[] parts = id.split("\\|");
		Run run = parts.length == 3 ? run(player, parts[0]) : null;
		if (run == null || !run.step.equals(parts[1])) {
			return null;
		}
		Tale tale = Tale.get(run.tale);
		JsonObject step = tale == null ? null : tale.step(run.step);
		List<JsonObject> clues = step == null ? List.of() : Tale.objects(step.get("clues"));
		int index = parse(parts[2], -1);
		if (index < 0 || index >= clues.size() || !clues.get(index).has("echo")) {
			return null;
		}
		JsonObject clue = clues.get(index);
		JsonObject echo = Tale.object(clue, "echo");
		ServerLevel level = player.level();
		Predicate<String> facts = facts(player, run);
		BlockPos site = place(level, run, tale, Tale.pickString(step, "at", facts, ""));
		Vec3 base = Vec3.atBottomCenterOf(site);
		Echoes.Stage stage = new Echoes.Stage(level, base, Echoes.facing(player, base));
		List<Integer> who = new ArrayList<>();
		for (String role : Tale.strings(echo.get("who"))) {
			who.add(stage.cast(echoFigure(level, run, tale, role, base)));
		}
		List<Integer> with = new ArrayList<>();
		String withType = Tale.string(echo, "with", "");
		int count = withType.isEmpty() ? 0 : Math.min(6, Tale.number(echo, "count", 1));
		for (int i = 0; i < count; i++) {
			with.add(stage.cast(Echoes.figure(withType, new CompoundTag(), List.of(), base, 0.0F)));
		}
		Echoes.act(stage, Tale.string(echo, "act", "take"), who, with);
		// seen, it's found
		String n = Integer.toString(index);
		Set<String> found = new HashSet<>(List.of(run.scratch.getOrDefault("found", "").split(",")));
		if (!found.contains(n)) {
			each(player, run, r -> r.scratch.merge("found", n, (was, add) -> was.isEmpty() ? add : was + "," + add));
			String line = Tale.string(clue, "journal", "");
			if (!line.isEmpty()) {
				String said = text(player, run, line).getString();
				each(player, run, r -> note(r, said));
				Crumbs.note(player, Crumbs.SECRETS, "echo:c:" + run.instance + "|" + n, text(player, run, Tale.string(clue, "name", tale.title())),
					Component.literal(said), site);
			}
			String mark = Tale.string(clue, "mark", "");
			if (!mark.isEmpty()) {
				for (ServerPlayer p : sharers(player, run)) {
					state(p).marks.add(mark);
					TaleWays.learnt(p, mark);
				}
			}
		}
		return stage.scene();
	}

	/** One of a tale's cast as an echo shows them: as they look now if they're about, or else as their part says they're made. */
	private static Echoes.Actor echoFigure(ServerLevel level, Run run, Tale tale, String role, Vec3 at) {
		String id = role.equals("giver") ? run.giver : run.cast.get(role);
		if (id != null && !id.isEmpty()) {
			try {
				if (level.getEntity(UUID.fromString(id)) instanceof LivingEntity e) {
					return Echoes.actor(level, e);
				}
			} catch (IllegalArgumentException e) {
				// (not a person's id)
			}
		}
		JsonObject body = tale.role(role);
		String kind = body == null ? "villager" : Tale.string(body, "body", "villager");
		String type = kind.equals("villager") ? "minecraft:villager" : kind.equals("fighter") ? "minecraft:vindicator" : kind;
		return Echoes.figure(type, new CompoundTag(), List.of(), at, 0.0F);
	}

	// ---- each day ------------------------------------------------------------------------------------------------------------------

	private static void daily(ServerLevel level, ServerPlayer player, long today) {
		State s = stateOrNull(player);
		RandomSource random = level.getRandom();
		if (s != null) {
			// tales heard and never taken up are forgotten
			for (Run run : new ArrayList<>(s.runs)) {
				Tale tale = Tale.get(run.tale);
				long born = parse(run.vars.getOrDefault("~day", "0"), 0);
				if (!run.taken && today > born + (tale != null && tale.by().equals("rumour") ? RUMOUR_DAYS : UNTAKEN_DAYS)) {
					s.runs.remove(run);
					asking(level, run, false);
					TaleCast.over(level, run, null);
				} else if (run.taken && !run.giver.isEmpty() && Factions.level(level.getServer()).getAttachedOrElse(GONE, List.of()).contains(run.giver)) {
					// (the one who asked died while this player was away)
					close(player, run, "", Component.translatable("tale.jaymoskingdoms.giver_died", run.giverName).getString(), true, QuestPast.FAILED);
				}
			}
			if (!s.ask.isEmpty() && today > parse(s.ask.split("\\|")[2], 0) + 2) {
				s.ask = "";
			}
			// (a day fewer is left of whatever has a day to be done by)
			Quests.sync(player, true);
		}
		// a letter that starts a tale is on its way
		if ((s == null || s.due.isEmpty()) && random.nextFloat() < LETTER_DAILY) {
			Tale tale = pick("letter", null, player, random);
			if (tale != null) {
				state(player).due.put(tale.id, today + Tale.between(Tale.object(tale.start(), "letter").get("days"), 2, random));
			}
		}
		// a close companion has something to ask
		s = stateOrNull(player);
		if ((s == null || s.ask.isEmpty()) && random.nextFloat() < COMPANION_DAILY) {
			List<Mob> close = Bonds.closeNear(player, COMPANION_RANGE);
			Tale tale = close.isEmpty() ? null : pick("companion", null, player, random);
			if (tale != null) {
				state(player).ask = tale.id + "|" + close.get(random.nextInt(close.size())).getUUID() + "|" + today;
			}
		}
	}

	/** Who's on their way to {@code player}: a runner with a letter that starts a tale, or someone come back from one that's over. */
	private static void visits(ServerLevel level, ServerPlayer player, State s, long today) {
		if (s.due.isEmpty() && s.returns.isEmpty() || !TaleCast.canVisit(level, player)) {
			return;
		}
		for (Map.Entry<String, Long> e : new ArrayList<>(s.due.entrySet())) {
			Tale tale = Tale.get(e.getKey());
			long due = e.getValue();
			if (tale == null) {
				s.due.remove(e.getKey());
				continue;
			}
			// (negative: delivered that day; sent again if it's lost)
			boolean lost = due < 0 && today >= -due + LETTER_RESEND_DAYS && !holdsLetter(player, "start:" + tale.id);
			if (due >= 0 && today >= due || lost) {
				Run blank = new Run("", tale.id, tale.first(), "", "", "", factionAt(level, player.blockPosition()), player.blockPosition().asLong(), -1L, false,
					Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), List.of());
				ItemStack letter = letter(player, blank, Tale.object(tale.start(), "letter"), "start:" + tale.id);
				TaleCast.sendLetter(level, player, letter, () -> state(player).due.put(tale.id, -Math.max(1L, day(level))));
				return;
			}
		}
		for (Return back : new ArrayList<>(s.returns)) {
			if (today >= back.day() && TaleCast.comeBack(level, player, back)) {
				// (still owed until they've reached the player: TaleCast takes it off then)
				return;
			}
		}
	}

	// ---- endings -------------------------------------------------------------------------------------------------------------------

	private static boolean shared(ServerPlayer player, String instance) {
		for (ServerPlayer p : player.level().getServer().getPlayerList().getPlayers()) {
			if (p != player && in(p, instance)) {
				return true;
			}
		}
		return false;
	}

	/** {@code run} ends with the tale's ending {@code id}: paid, marked, remembered, told. */
	private static void end(ServerPlayer player, Run run, String id) {
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		Tale tale = Tale.get(run.tale);
		JsonObject ending = tale == null ? null : tale.ending(id);
		if (!run.taken) {
			// (turned down before it began: nothing's kept, and the asker has no more to say of it)
			state(player).runs.remove(run);
			asking(level, run, false);
			TaleCast.over(level, run, null);
			LivingEntity giver = entity(level, run.giverId());
			if (giver != null) {
				Quests.withdraw(giver, QUEST);
			}
			return;
		}
		if (tale == null || ending == null) {
			close(player, run, id, "", false, QuestPast.DONE);
			return;
		}
		Predicate<String> facts = facts(player, run);
		State s = state(player);
		boolean failed = Tale.flag(ending, "failed");
		MutableComponent text = words(player, run, ending, "text");
		for (String mark : Tale.strings(ending.get("marks"))) {
			s.marks.add(mark);
			TaleWays.learnt(player, mark);
		}
		// (Andy's pick A3) how it ended weighs on Karma, as its own tags say: kind, cruel or bloody. Nothing says how much it weighed.
		JsonObject karma = Tale.object(ending, "karma");
		String why = "tale:" + tale.id + "/" + id;
		Karma.light(player, Tale.number(karma, "light", 0), why);
		Karma.malice(player, Tale.number(karma, "malice", 0), why);
		Karma.blood(player, Tale.number(karma, "blood", 0), why);
		// (Andy's comic story picks, "adds") what was done with a truth is a chapter of their story; and what it does to the places in it
		PlayerStory.Kind chapter = PlayerStory.Kind.of(Tale.string(ending, "story", ""));
		if (chapter != null) {
			PlayerStory.add(player, chapter, tale.id, faction(player, run));
		}
		TaleWorld.run(level, run, ending);
		// (Andy's pick C1) news to tell
		News.tale(player, tale.title(), tale.id + "/" + id);
		JsonObject reward = Tale.object(ending, "reward");
		Quest q = new Quest(run.quest(), Quest.TALE, QUEST + tale.id,
			new Quest.Giver(run.giverId() == null ? new UUID(0L, 0L) : run.giverId(), run.giverName, run.faction, false, run.job),
			new Quest.Objective("end", 1, 1, Optional.empty(), Optional.empty(), "", "", false),
			new Quest.Reward(Haggle.talePay(Tale.pickNumber(reward, "coins", facts, 0), run.vars), Tale.strings(reward.get("items")),
				reward.has("book") ? Optional.of(Tale.string(reward, "book", "")) : Optional.empty(),
				reward.has("relic") ? Optional.of(Tale.string(reward, "relic", "")) : Optional.empty(),
				Tale.number(reward, "hearts", 0), Tale.number(reward, "reputation", 0), 0), level.getGameTime());
		Quests.payOut(level, player, q);
		LivingEntity giver = entity(level, run.giverId());
		if (giver != null) {
			if (q.reward().hearts() != 0) {
				McaCompat.hearts(giver, player, q.reward().hearts());
			}
			Recollections.remember(giver, player, failed ? Recollections.Kind.QUEST_FAILED : Recollections.Kind.QUEST_DONE, Component.literal(tale.title()));
			if (tale.by().equals("companion") && giver instanceof Mob companion) {
				// (a companion's own trouble: seeing it through brings them closer, leaving it badly costs)
				Bonds.add(companion, player.getUUID(), failed ? -COMPANION_BOND_FAILED : COMPANION_BOND_DONE);
				if (failed) {
					// (fallen below what they asked you as: they go)
					Convictions.belowMinimum(companion, player);
				}
			}
			if (!failed && giver instanceof Villager smith) {
				// (The Keeping's smith, thanked, keeps a master's stall)
				KeepingCells.ended(level, smith, run.tale, id);
			}
			// (supper at theirs that night, or a door shut in your face: Suppers)
			if (!ending.has("supper") || Tale.flag(ending, "supper")) {
				List<UUID> guests = new ArrayList<>();
				for (Map.Entry<String, String> c : run.cast.entrySet()) {
					UUID guest = uuid(c.getValue());
					if (guest != null && !run.vars.containsKey(DEAD + c.getKey())) {
						guests.add(guest);
					}
				}
				Suppers.ended(level, player, giver, tale.title(), failed, guests);
			}
			// (Andy's pick d4) and a word with you about it when you're next near: how it went, and your answer
			TaleDone.ended(player, giver, tale.title(), failed, run.vars);
			// (how it ended is the asker's to tell: who was let go)
			String spared = run.vars.get("~spared");
			if (spared != null) {
				Recollections.remember(giver, player, Recollections.Kind.MERCY, Component.literal(spared));
			}
		}
		// what the town says of it afterwards
		List<Component> town = new ArrayList<>();
		for (String line : Tale.strings(Tale.pick(ending.get("town"), facts))) {
			town.add(text(player, run, line));
		}
		if (!town.isEmpty() && run.faction >= 0) {
			Overheard.townTalk(player, run.faction, town, failed);
		}
		// who comes back, and who stays
		// (Andy's pick c5: one of the recurring cast joins only if the choices fit what they believe, a switch on fits:<id>)
		String joins = Tale.pickString(ending, "joins", facts, "");
		// (Andy's pick c6: an ending can kill one of the recurring cast for good, once the tale is closed)
		List<String> kills = new ArrayList<>();
		for (String role : Tale.strings(Tale.pick(ending.get("kills"), facts))) {
			String character = Characters.of(tale).get(role);
			if (character != null) {
				kills.add(character);
			}
		}
		// (the choices made say who comes back and how; the ending says it where they didn't; nobody comes back from the dead)
		Map<String, JsonObject> backs = new java.util.LinkedHashMap<>();
		for (Map.Entry<String, String> e : run.vars.entrySet()) {
			if (e.getKey().startsWith(BACK)) {
				try {
					backs.put(e.getKey().substring(BACK.length()), com.google.gson.JsonParser.parseString(e.getValue()).getAsJsonObject());
				} catch (RuntimeException ignored) {
					// (not a returns object)
				}
			}
		}
		JsonObject returns = Tale.object(ending, "returns");
		String endBack = Tale.string(returns, "who", "");
		if (!endBack.isEmpty() && (!backs.containsKey(endBack) || Tale.flag(backs.get(endBack), "default"))) {
			backs.put(endBack, returns);
		}
		for (Map.Entry<String, JsonObject> e : backs.entrySet()) {
			String back = e.getKey();
			JsonObject b = e.getValue();
			JsonObject body = tale.role(back);
			if (body == null || run.vars.containsKey(DEAD + back)) {
				continue;
			}
			String as = Tale.string(b, "as", "thanks");
			if (!Tale.string(body, "body", "villager").equals("fighter")) {
				// (only a fighter comes back with a blade, or to take up one)
				as = as.equals("revenge") ? "warning" : as.equals("recruit") ? "thanks" : as;
			}
			MutableComponent say = words(player, run, b, "say");
			s.returns.add(new Return(run.names.getOrDefault(back, back), body.toString(), day(level) + Tale.between(b.get("days"), 5, level.getRandom()),
				as, say == null ? "" : say.getString(), Tale.strings(b.get("gift")), run.faction));
		}
		// what it brings weeks later
		TaleWays.schedule(level, player, run, tale, ending);
		affront(player, run, Tale.strings(ending.get("against")));
		if (!joins.isEmpty()) {
			TaleCast.join(level, player, run, joins);
		}
		level.playSound(null, player.blockPosition(), failed ? SoundEvents.BOOK_PAGE_TURN : SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 1.0F, failed ? 0.7F : 1.0F);
		if (!failed) {
			player.sendSystemMessage(Component.translatable("quest.jaymoskingdoms.complete", Component.literal(tale.title())).withStyle(ChatFormatting.GOLD));
		}
		close(player, run, id, text == null ? "" : text.getString(), failed, failed ? QuestPast.FAILED : QuestPast.DONE);
		for (String character : kills) {
			Characters.kill(level, character);
		}
	}

	/**
	 * ({@link Characters}) {@code character} of the recurring cast is dead: every tale still open that has them in it closes
	 * for everyone on, unfinished, and nobody is blamed for walking out on it.
	 */
	static void castGone(MinecraftServer server, String character, String body) {
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			State s = stateOrNull(p);
			if (s == null) {
				continue;
			}
			for (Run run : List.copyOf(s.runs)) {
				Tale tale = Tale.get(run.tale);
				// (not the one they died in: that tale goes on to its own ending)
				if (tale != null && Characters.of(tale).containsValue(character) && !run.cast.containsValue(body)) {
					close(p, run, "", Component.translatable("tale.jaymoskingdoms.cast_gone", Characters.name(server, character, "")).getString(), true,
						QuestPast.FAILED);
				}
			}
		}
	}

	/** {@code run} is over, however it went: off the log, onto the Stories and Past pages, and its people go their ways. */
	private static void close(ServerPlayer player, Run run, String ending, String text, boolean failed, int how) {
		State s = state(player);
		if (!s.runs.remove(run)) {
			return;
		}
		if (player.level() instanceof ServerLevel here) {
			asking(here, run, false);
			TaleClocks.clear(Factions.level(here.getServer()), run);
		}
		Quest q = Quests.quest(player, run.quest());
		if (q != null && q.kind() >= Quest.PACK && player.level() instanceof ServerLevel level) {
			QuestJobs.over(level, player, q);
		}
		Quests.drop(player, run.quest());
		if (run.taken) {
			Characters.remark(player, failed ? "badly" : "done");
			Tale tale = Tale.get(run.tale);
			String title = tale == null ? run.tale : tale.listed();
			if (!ending.isEmpty()) {
				s.done.put(run.tale, ending);
			}
			s.told.add(0, new Told(run.tale, title, text, List.copyOf(run.notes), failed, player.level() instanceof ServerLevel level ? day(level) : 0L,
				run.vars.getOrDefault(MAP, "")));
			while (s.told.size() > TOLD_MAX) {
				s.told.remove(s.told.size() - 1);
			}
			QuestPast.add(player, Component.literal(title), how, Component.literal(text));
		}
		if (player.level() instanceof ServerLevel level && !shared(player, run.instance)) {
			TaleCast.over(level, run, null);
		}
		Quests.sync(player, true);
	}

	// ---- the Stories page ------------------------------------------------------------------------------------------------------

	/** A tale as the journal's Stories page shows it: {@code state} 0 under way, 1 ended, 2 ended badly; {@code now} what's open (or how it ended). */
	public record Story(Component title, int state, Component now, List<Component> lines, List<MapPart> map) {
	}

	/**
	 * A part of a tale's map (Andy's pick e1): what was done ({@code label}, empty for a talk with no goal), what you chose
	 * there (empty where nothing was), and how many ways a choice could have gone (2 or more: a fork; the others stay unnamed).
	 */
	public record MapPart(Component label, Component chose, int ways) {
	}

	/** {@code player}'s tales for the journal: the ones under way first, then the ones told, newest first. */
	static List<Story> stories(ServerPlayer player) {
		List<Story> out = new ArrayList<>();
		State s = stateOrNull(player);
		if (s == null || !(player.level() instanceof ServerLevel level)) {
			return out;
		}
		for (Run run : s.runs) {
			Tale tale = Tale.get(run.tale);
			JsonObject step = tale == null ? null : tale.step(run.step);
			if (step == null || !run.taken) {
				continue;
			}
			Quest q = Quests.quest(player, run.quest());
			MutableComponent waiting = q != null ? null : words(player, run, step, "goal");
			MutableComponent resting = waiting != null ? waiting : Component.translatable("tale.jaymoskingdoms.resting");
			// (a tale at rest still has its days: how long is left)
			Component left = q != null ? null : TaleWays.after(level, player, run, step);
			Component now = q != null ? Quests.objective(level, player, q) : left != null ? resting.append(left) : resting;
			List<Component> lines = new ArrayList<>();
			for (String note : run.notes) {
				lines.add(Component.literal(note));
			}
			out.add(new Story(Component.literal(tale.listed()), 0, now, lines, map(run.vars.getOrDefault(MAP, ""))));
		}
		for (Told told : s.told) {
			List<Component> lines = new ArrayList<>();
			for (String note : told.notes()) {
				lines.add(Component.literal(note));
			}
			out.add(new Story(Component.literal(told.title()), told.failed() ? 2 : 1, Component.literal(told.ending()), lines, map(told.map())));
		}
		return out;
	}
}
