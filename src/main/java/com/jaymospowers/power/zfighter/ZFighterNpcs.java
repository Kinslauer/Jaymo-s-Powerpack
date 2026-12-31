package com.jaymospowers.power.zfighter;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntConsumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.17.146) Andy (2026-10-28): "Mad tinkerer, Hermit, all z fighter npcs need MCA villager equivalents. it destroys
 * immersion seeing one of those things instead of a humanoid ... they should have context sensitive talk interactions
 * that handle the quest objectives instead of them appearing in chat like now."
 * <p>
 * With Jaymo's Kingdoms and MCA, every Z Fighter character (the Keeper, the Tower Hermit, the Mad Tinkerer, the Judge, the
 * Master of the Road, the Fortune Teller, the demon masters) is an MCA villager standing at their post (Kingdoms'
 * {@code ZFighterFolk}, {@link #villager}), and the frozen wandering traders of older worlds are swapped for one
 * ({@link #convert}). Right-clicking one opens MCA's menu, and "Talk about work" (or, for a town's master, "Talk about
 * training") opens their talk screen ({@link #talk}): what they have for you, as answers to pick. Whatever an answer
 * would have put in chat (the lesson learned, the parts still missing, the saga's next step) comes back on the screen as
 * their reply instead ({@link #reply}, caught by {@code ZFighterTranscriptMixin}), with a way back to their menu.
 * <p>
 * Without Kingdoms or MCA they're the old traders and the old right-clicks.
 */
public final class ZFighterNpcs {
	/** How often the old traders near players are looked for (ticks), and how near (blocks). */
	static final int CONVERT_EVERY = 100;
	static final double CONVERT_NEAR = 64.0;

	/** One answer on a talk screen: its words, whether it can be picked, and what picking it does. */
	public record Option(Component label, boolean enabled, Runnable pick) {
		public static Option of(String key, boolean enabled, Runnable pick, Object... args) {
			return new Option(Component.translatable(key, args), enabled, pick);
		}
	}

	private static final boolean MCA = FabricLoader.getInstance().isModLoaded("mca");
	private static @Nullable Method SPAWN, ASK, SETTLED;

	static {
		if (MCA && FabricLoader.getInstance().isModLoaded("jaymoskingdoms")) {
			try {
				Class<?> folk = Class.forName("com.jaymoskingdoms.ZFighterFolk");
				SPAWN = folk.getMethod("spawn", ServerLevel.class, Vec3.class, float.class, String.class, Component.class, boolean.class);
				ASK = folk.getMethod("ask", ServerPlayer.class, LivingEntity.class, Component.class, List.class, List.class, IntConsumer.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				SPAWN = null;
				ASK = null;
			}
			try {
				Class<?> folk = Class.forName("com.jaymoskingdoms.ZFighterFolk");
				SETTLED = folk.getMethod("settled", ServerPlayer.class, LivingEntity.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				// (an older Kingdoms: its talks don't close by themselves)
				SETTLED = null;
			}
		}
	}

	/** Whose chat is being caught for a reply, and what was caught. */
	private static @Nullable ServerPlayer listening;
	private static final List<Component> HEARD = new ArrayList<>();

	private ZFighterNpcs() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterNpcs::tick);
	}

	/** Whether the characters are MCA villagers here (Kingdoms and MCA, and a Kingdoms that knows them). */
	public static boolean villagers() {
		return SPAWN != null && ASK != null;
	}

	/** {@code entity}'s right-click is MCA's (its menu leads to the talk), not the old one. */
	static boolean viaMca(Entity entity) {
		return villagers() && entity instanceof Villager;
	}

	/**
	 * One of the characters, as an MCA villager at {@code at} facing {@code yaw}, tagged {@code tag} and named by
	 * {@code nameKey}; null without Kingdoms and MCA (the caller makes the old trader).
	 */
	public static @Nullable LivingEntity villager(ServerLevel level, Vec3 at, float yaw, String tag, String nameKey, boolean female) {
		if (!villagers()) {
			return null;
		}
		try {
			return (LivingEntity)SPAWN.invoke(null, level, at, yaw, tag, Component.translatable(nameKey), female);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	/** A woman plays this part ({@link ZFighterAfterlife#TELLER_TAG}); the rest are men. */
	static boolean female(String tag) {
		return ZFighterAfterlife.TELLER_TAG.equals(tag);
	}

	// ---------------------------------------------------------------- older worlds

	/** Every few seconds: the old frozen traders near a player become villagers, with their tags and their place. */
	private static void tick(MinecraftServer server) {
		if (!villagers() || server.overworld().getGameTime() % CONVERT_EVERY != 0) {
			return;
		}
		for (ServerLevel level : server.getAllLevels()) {
			List<WanderingTrader> old = new ArrayList<>();
			for (ServerPlayer player : level.players()) {
				for (WanderingTrader trader : level.getEntitiesOfClass(WanderingTrader.class, player.getBoundingBox().inflate(CONVERT_NEAR),
					e -> e.isAlive() && tag(e) != null)) {
					if (!old.contains(trader)) {
						old.add(trader);
					}
				}
			}
			for (WanderingTrader trader : old) {
				convert(level, trader);
			}
		}
	}

	/** {@code trader} made a villager in its place (its tags kept, the scientist's leaving time among them). */
	private static void convert(ServerLevel level, WanderingTrader trader) {
		String tag = tag(trader);
		String name = nameKey(trader, tag);
		LivingEntity villager = villager(level, trader.position(), trader.getYRot(), tag, name, female(tag));
		if (villager == null) {
			return;
		}
		for (String other : trader.entityTags()) {
			villager.addTag(other);
		}
		trader.discard();
	}

	/** The tag that makes {@code e} one of the characters, or null. */
	static @Nullable String tag(Entity e) {
		for (String tag : e.entityTags()) {
			switch (tag) {
				case ZFighterSites.KEEPER_TAG, ZFighterSites.HERMIT_TAG, ZFighterAndroid.TAG, ZFighterAfterlife.JUDGE_TAG, ZFighterAfterlife.MASTER_TAG,
					ZFighterAfterlife.TELLER_TAG, ZFighterDemonRealm.MASTER_TAG -> {
					return tag;
				}
				default -> {
				}
			}
		}
		return null;
	}

	/** The name an old trader was given (a demon master's tells his layer), as a lang key. */
	private static String nameKey(Entity e, String tag) {
		if (e.getCustomName() != null && e.getCustomName().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t) {
			return t.getKey();
		}
		return switch (tag) {
			case ZFighterSites.KEEPER_TAG -> "entity.jaymospowers.keeper";
			case ZFighterSites.HERMIT_TAG -> "entity.jaymospowers.hermit";
			case ZFighterAndroid.TAG -> "entity.jaymospowers.scientist";
			case ZFighterAfterlife.JUDGE_TAG -> "entity.jaymospowers.afterlife_judge";
			case ZFighterAfterlife.MASTER_TAG -> "entity.jaymospowers.afterlife_master";
			case ZFighterAfterlife.TELLER_TAG -> "entity.jaymospowers.fortune_teller";
			default -> "entity.jaymospowers.demon_master_1";
		};
	}

	// ---------------------------------------------------------------- talking

	/**
	 * Called by Kingdoms (reflection), from MCA's "Talk about work" or "Talk about training": {@code npc}'s talk screen for
	 * {@code player}. False when {@code npc} isn't one of the characters.
	 */
	public static boolean talk(ServerPlayer player, LivingEntity npc) {
		if (!npc.isAlive() || npc.level() != player.level()) {
			return false;
		}
		String tag = tag(npc);
		if (tag == null) {
			if (npc.entityTags().contains(com.jaymospowers.power.chrono.future.FutureOmen.PILOT_TAG)) {
				// (0.17.192) an Omen's pilot, in the future
				return com.jaymospowers.power.chrono.future.FutureOmenPilots.talk(player, npc);
			}
			if (npc.entityTags().contains(com.jaymospowers.power.chrono.future.FutureSurvivors.TAG)) {
				// a survivor of a future holdout
				return com.jaymospowers.power.chrono.future.FutureSurvivors.talk(player, npc);
			}
			if (npc.entityTags().contains(com.jaymospowers.power.xenoform.RivalHunter.TAG) || npc.entityTags().contains(com.jaymospowers.power.xenoform.RivalHunter.FLED_TAG)) {
				// (0.18.125) the band hunter
				com.jaymospowers.power.xenoform.RivalHunter.talk(player, npc);
				return true;
			}
			if (npc.entityTags().contains(com.jaymospowers.power.xenoform.BandForge.SMITH_TAG)) {
				// (0.18.123) the star forge's smith
				com.jaymospowers.power.xenoform.BandForge.talk(player, npc);
				return true;
			}
			if (npc.entityTags().contains(com.jaymospowers.power.xenoform.StarReaders.TAG)) {
				// (0.18.121) a star-reader, on a crater's rim
				com.jaymospowers.power.xenoform.StarReaders.talk(player, npc);
				return true;
			}
			if (com.jaymospowers.power.zfighter.solmere.Solmeri.is(npc)) {
				// one of the Solmeri
				return com.jaymospowers.power.zfighter.solmere.SolmereTalk.talk(player, npc);
			}
			if (com.jaymospowers.power.zfighter.incursion.Unmarked.talk(player, npc)
				|| com.jaymospowers.power.zfighter.incursion.Parley.talk(player, npc) || com.jaymospowers.power.zfighter.incursion.Charge.talk(player, npc)
				|| com.jaymospowers.power.zfighter.incursion.Survivor.talk(player, npc)) {
				// one of a falling world's champions, there or down here
				return true;
			}
			if (com.jaymospowers.power.zfighter.farwatch.hold.HoldCrowd.talk(player, npc)) {
				// somebody who works in the Farwatch's hold
				return true;
			}
			if (com.jaymospowers.power.zfighter.farwatch.PatrolCells.talk(player, npc)) {
				// somebody in the Patrol's cells
				return true;
			}
			if (com.jaymospowers.power.zfighter.dimmet.DimmetTalk.talk(player, npc)) {
				// one of the last living world's, by the Black Reef
				return true;
			}
			if (com.jaymospowers.power.zfighter.wroth.WrothTalk.talk(player, npc)) {
				// one of the Wroth's
				return true;
			}
			if (com.jaymospowers.power.zfighter.pangaea.PangaeaTalk.talk(player, npc)) {
				// one of the joined land's people
				return true;
			}
			if (com.jaymospowers.power.zfighter.farshore.town.ShoreFolkTalk.talk(player, npc)) {
				// one of Lastlight's, on the Far Shore
				return true;
			}
			if (com.jaymospowers.power.zfighter.farshore.wakes.LongboneTalk.talk(player, npc)) {
				// one of the four at Longbone's dig
				return true;
			}
			if (com.jaymospowers.past.TinkererYears.talk(player, npc)) {
				// somebody in the Tinkerer's city, or him
				return true;
			}
			if (com.jaymospowers.past.Candlehall.talk(player, npc)) {
				// the old Oskar, at the end of time
				return true;
			}
			if (com.jaymospowers.power.zfighter.farwatch.Farwatch.who(npc) != null) {
				// one of the Farwatch
				com.jaymospowers.power.zfighter.farwatch.FarwatchTalk.talk(player, npc);
				return true;
			}
			if (npc.entityTags().contains(ZFighterPatrol.TAG)) {
				// (0.18.6) a patrolman
				ZFighterPatrol.talk(player, npc);
				return true;
			}
			if (npc.entityTags().contains(ZFighterDemonBeats.FOLK_TAG)) {
				// (V1, V3) one of a demon village's people: the one who wants out, or a word about the village
				return ZFighterDemonBeats.talk(player, npc);
			}
			if (npc.entityTags().contains(ZFighterOtherWorldBeats.SOUL_TAG)) {
				// (O1, O3) one of the dead in the Other World: a road spirit's errand, or their line
				return ZFighterOtherWorldBeats.talk(player, npc);
			}
			if (npc.entityTags().contains(ZFighterMasters.TAG) || npc.entityTags().contains(ZFighterMasters.DARK_TAG)) {
				ZFighterMasters.talk(player, npc);
				return true;
			}
			return false;
		}
		switch (tag) {
			case ZFighterSites.KEEPER_TAG -> ZFighterSites.keeperTalk(player, npc);
			case ZFighterSites.HERMIT_TAG -> ZFighterSites.hermitTalk(player, npc);
			case ZFighterAndroid.TAG -> ZFighterAndroid.talkMenu(player, npc);
			case ZFighterDemonRealm.MASTER_TAG -> ZFighterDemonRealm.talk(player, npc);
			default -> ZFighterAfterlife.talk(player, npc, tag);
		}
		return true;
	}

	/** Called by Kingdoms (reflection): whether {@code npc} has come to see {@code player} about something, so their talk opens on it. */
	public static boolean visits(ServerPlayer player, LivingEntity npc) {
		return com.jaymospowers.power.zfighter.solmere.SolmereTesters.visits(player, npc) || com.jaymospowers.power.zfighter.solmere.SolmereCampaign.visits(player, npc);
	}

	/**
	 * Called by Kingdoms (reflection): what {@code npc} says as {@code player} turns to them, when they came along together (a partner in
	 * the Patrol, one of your two); null for anyone else, who opens with their part's own line.
	 */
	public static @Nullable Component opening(ServerPlayer player, LivingEntity npc) {
		return ZFighterPatrol.patrolman(npc) ? PatrolWork.opening(player, npc) : null;
	}

	/** Called by Kingdoms (reflection): whether {@code npc} is out with {@code player}, and so never has somewhere else to be. */
	public static boolean with(ServerPlayer player, LivingEntity npc) {
		return ZFighterPatrol.patrolman(npc) && PatrolWork.with(player, npc);
	}

	/** (0.19.33) Whether the talk screen is there (Kingdoms and MCA), so a choice can be put to a player. */
	public static boolean canAsk() {
		return ASK != null;
	}

	/** The answers that only turn back to what else can be asked. */
	private static final Set<String> BACK = Set.of("talk.jaymospowers.zfighter.back", "talk.jaymospowers.tinkerer.press.more");

	/** A talk going on: who with, and every answer offered in it so far (by its key). */
	private record Going(int npc, Set<String> offered) {
	}

	private static final Map<UUID, Going> GOING = new HashMap<>();
	/** Whose answer is being acted on right now, and whether it was one of {@link #BACK}. */
	private static @Nullable ServerPlayer answering;
	private static boolean turnedBack;
	/** An answer with nothing to ask after it, on its way to being said over the options it goes back to ({@link #goesOn}). */
	private static @Nullable Component carried;
	/** Something was put to the player since {@link #carried} was set. */
	private static boolean asked;

	/**
	 * Whether {@code options} are ones {@code player} has just turned back to: nothing is said over them again (Andy: "it should
	 * just show my other talk options"). Answers not offered before in this talk are something new they have to say, and are.
	 */
	private static boolean seenBefore(ServerPlayer player, LivingEntity npc, List<Option> options) {
		boolean goesOn = answering == player, back = goesOn && turnedBack;
		turnedBack = false;
		Going going = GOING.get(player.getUUID());
		if (!goesOn || going == null || going.npc() != npc.getId()) {
			going = new Going(npc.getId(), new HashSet<>());
			GOING.put(player.getUUID(), going);
		}
		boolean seen = false;
		for (Option o : options) {
			String key = key(o);
			if (!BACK.contains(key)) {
				seen |= going.offered().contains(key);
				going.offered().add(key);
			}
		}
		return back && seen;
	}

	private static String key(Option option) {
		return option.label().getContents() instanceof TranslatableContents t ? t.getKey() : option.label().getString();
	}

	/** Acts on {@code option}, picked by {@code player}. */
	private static void pick(ServerPlayer player, Option option) {
		ServerPlayer before = answering;
		answering = player;
		turnedBack = BACK.contains(key(option));
		try {
			option.pick().run();
		} finally {
			answering = before;
			turnedBack = false;
		}
	}

	/**
	 * Andy (2026-12-31): "they should flow and end organically". An answer that only leads back to what else can be asked doesn't stop to
	 * have you say so: {@code words} are said over those options themselves ({@code back} puts them up). False when it put nothing up.
	 */
	private static boolean goesOn(ServerPlayer player, Option back, Component words) {
		carried = words;
		asked = false;
		try {
			pick(player, back);
			return asked;
		} finally {
			carried = null;
		}
	}

	/**
	 * {@code npc} says {@code words}, with these answers and a farewell, which ends the talk (Kingdoms has that); only the answers, if the player turned back
	 * to them ({@link #seenBefore}). Without the talk screen, the words go to chat.
	 */
	public static void ask(ServerPlayer player, LivingEntity npc, Component words, List<Option> options) {
		if (ASK != null && answering == player && carried == null && options.size() == 1 && options.getFirst().enabled() && BACK.contains(key(options.getFirst()))
			&& goesOn(player, options.getFirst(), words)) {
			return;
		}
		boolean seen = seenBefore(player, npc, options);
		Component answer = answering == player ? carried : null;
		if (answer != null) {
			carried = null;
			asked = true;
			words = seen ? answer : Component.empty().append(answer).append("\n").append(words);
		} else if (seen) {
			words = Component.empty();
		}
		List<Option> all = new ArrayList<>(options);
		all.add(Option.of("talk.jaymospowers.zfighter.farewell", true, () -> {
		}));
		if (ASK == null) {
			player.sendSystemMessage(Component.translatable("talk.jaymospowers.zfighter.says", npc.getDisplayName(), words));
			return;
		}
		List<Component> labels = new ArrayList<>();
		List<Boolean> enabled = new ArrayList<>();
		for (Option o : all) {
			labels.add(o.label());
			enabled.add(o.enabled());
		}
		IntConsumer pick = i -> {
			if (i >= 0 && i < all.size() && all.get(i).enabled()) {
				pick(player, all.get(i));
			} else if (i < 0) {
				GOING.remove(player.getUUID());
			}
		};
		try {
			ASK.invoke(null, player, npc, words, labels, enabled, pick);
			if (answer != null && SETTLED != null) {
				// (you've had your answer: the options are up in case there's more, and the talk closes by itself if there isn't)
				SETTLED.invoke(null, player, npc);
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			player.sendSystemMessage(Component.translatable("talk.jaymospowers.zfighter.says", npc.getDisplayName(), words));
		}
	}

	/**
	 * Does {@code action} for {@code player}, and shows what came of it (what it would have put in chat) as {@code npc}'s
	 * reply, with a way back to their menu ({@code menu}). If it said nothing (it opened a screen of its own: a town's
	 * errands), nothing more is shown.
	 */
	static void reply(ServerPlayer player, LivingEntity npc, Runnable action, Runnable menu) {
		List<Component> said = heard(player, action);
		if (said.isEmpty()) {
			return;
		}
		MutableComponent words = Component.empty();
		for (int i = 0; i < said.size(); i++) {
			if (i > 0) {
				words.append("\n");
			}
			words.append(said.get(i));
		}
		ask(player, npc, words, List.of(Option.of("talk.jaymospowers.zfighter.back", true, menu)));
	}

	/** Runs {@code action}, catching what it sends {@code player}'s chat instead of sending it. */
	static List<Component> heard(ServerPlayer player, Runnable action) {
		ServerPlayer was = listening;
		List<Component> before = new ArrayList<>(HEARD);
		listening = player;
		HEARD.clear();
		try {
			action.run();
			return new ArrayList<>(HEARD);
		} finally {
			listening = was;
			HEARD.clear();
			HEARD.addAll(before);
		}
	}

	/** From {@code ZFighterTranscriptMixin}: true if {@code message} to {@code player} was caught for a reply (not sent). */
	public static boolean noted(ServerPlayer player, Component message) {
		if (listening != player) {
			return false;
		}
		HEARD.add(message);
		return true;
	}

	/** A line in grey, for a reply where the speaker has nothing to add. */
	static Component aside(String key, Object... args) {
		return Component.translatable(key, args).withStyle(ChatFormatting.GRAY);
	}
}
