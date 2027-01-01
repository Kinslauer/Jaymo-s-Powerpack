package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.Charm;
import com.jaymoskingdoms.fight.combat.LendAHand;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.monsters.Sightings;
import com.jaymoskingdoms.night.undead.ReapedHost;
import com.jaymoskingdoms.night.vampires.NightGifts;
import com.jaymoskingdoms.night.vampires.OldBlood;
import com.jaymoskingdoms.night.vampires.Suspicion;
import com.jaymoskingdoms.player.faith.Blessings;
import com.jaymoskingdoms.player.faith.Commandments;
import com.jaymoskingdoms.player.faith.Faiths;
import com.jaymoskingdoms.player.faith.Vows;
import com.jaymoskingdoms.player.skills.AttributePractice;
import com.jaymoskingdoms.player.skills.Presence;
import com.jaymoskingdoms.player.skills.Renown;
import com.jaymoskingdoms.player.skills.Skills;
import com.jaymoskingdoms.player.skills.Sparks;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import com.jaymoskingdoms.money.Money;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.5.39) The townsfolk come to you. Every so often one of a settlement's people who can see you (a villager, MCA's or
 * plain, a child, or one of its guards) walks over and starts something, aloud over their head ({@link Speech}): a
 * question, a quest, a request, a bit of news. When they're asking, right-click them to answer (a quest opens their
 * quests); walk off and they take it as they will.
 *
 * <p>What they start suits who they are and what they know of you ({@link #pick}):
 * <ul>
 * <li>quests: a giver with work (the gold !) offers it; one whose errand you carry asks how it goes;</li>
 * <li>a crime of yours they've heard of ({@link #suspect}): confess and pay, deny it, or threaten them;</li>
 * <li>a guard halts a stranger and asks their business; a guard warns you in at nightfall;</li>
 * <li>questions for a stranger (where you're bound, what you think of the place), answered warmly, plainly or rudely;</li>
 * <li>a hungry one asks for food; a craftsman offers a bargain from their trade; a friend brings a small gift;</li>
 * <li>a realm at war asks whether you'll stand with it; gossip; a friend's greeting;</li>
 * <li>children: tag, or whether you're a knight.</li>
 * </ul>
 * Answers move hearts (MCA) and reputation a little. It's paced: one approach per player every few minutes, the same
 * villager once a day, never mid-fight, never from people who hate you (their guards hunt you instead).
 *
 * <p>(0.6.2) Guards have more business than halting strangers (which they now do once in three days per settlement,
 * and a guard comes over at most once in {@link #GUARD_GAP}), all shaped by their king's temper ({@link Tempers}): a
 * search of your pack, a toll, a bout for a wager, and a test of your loyalty. How you answer can cost you coin,
 * good name, a slap, or the guards' blades (a tyrant's and a paranoid king's guards arrest those who defy them).
 *
 * <p>(0.6.2) Missed it? For a little while after they've spoken (and while a bit of news is still being told), right-click
 * them to beg their pardon (they say it again; a question you walked off on is asked again) or to ask them to tell you
 * more (each line has a follow-up). The answer screen offers "tell me more" too.
 */
public final class Approaches {
	/** How often players are looked at for someone to come over (ticks); how far away that someone can be (blocks). */
	static final int SCAN_TICKS = 40;
	static final double SEEK_RANGE = 16.0;
	/** Chance a scan that could start an approach does (so it doesn't come the moment the wait's over). */
	static final float APPROACH_CHANCE = 0.3F;
	/** (0.5.51) How often gossip is about a butcher (good, bad, ours or far off), when Jaymo's Kitchen is there. */
	static final float BUTCHER_GOSSIP_CHANCE = 0.5F;
	/** Between approaches to one player (ticks): at least this, plus up to this; the first after joining. */
	static final int PLAYER_GAP = 20 * 90, PLAYER_GAP_SPREAD = 20 * 150, FIRST_GAP = 20 * 45;
	/** The same villager comes to the same player at most once in this long (ticks: a day). */
	static final long MET_TICKS = 24000L;
	/** (0.6.2) A guard halts a stranger once in this long per settlement (ticks: three days); a guard comes over at most this often. */
	static final long HALT_TICKS = 72000L;
	static final int GUARD_GAP = 20 * 60 * 8;
	/**
	 * (0.6.2) Guards' other business, by their king's temper (TYRANT, NOBLE, WARLORD, PARANOID, REVELER; (0.7.130) PURIST to a
	 * stranger not of his blood, then to one of it; then a place with no ruler; last, (Andy, 2026-12-03) a noble tyrant's):
	 * how keen they are to search you, ask a toll, offer a bout, test your loyalty.
	 */
	static final int[] SEARCH_W = {3, 1, 1, 4, 1, 4, 0, 1, 2}, TOLL_W = {4, 1, 2, 2, 2, 4, 1, 1, 3}, BOUT_W = {1, 1, 4, 1, 3, 2, 2, 1, 1},
		LOYALTY_W = {3, 1, 1, 4, 1, 2, 2, 0, 1};
	/** The toll (silver, to the treasury), by temper; the bribe a search can be waved off with; a bout's wager. */
	static final int[] TOLLS = {3, 1, 2, 2, 1, 4, 1, 1, 2};
	static final int BRIBE = 2, WAGER = 2;
	/** How many ways a guard who won't be bought says so (lang {@code search.reply.bribe.<temper>[.n]}). */
	static final int BRIBE_REFUSED_LINES = 4;
	/** How long defying a guard who arrests you keeps you wanted (ticks). */
	static final long ARREST_TICKS = 1200L;
	/** Good name, by temper: a clean search, refusing one, refusing a toll, winning a bout, praising the king, keeping quiet, speaking ill. */
	static final int[] SEARCH_CLEAN_REP = {1, 3, 3, 2, 2, 1, 3, 2, 3}, SEARCH_REFUSE_REP = {-6, -2, -4, -6, 0, -4, -1, -2, -4},
		TOLL_REFUSE_REP = {-6, -1, -3, -5, 0, -4, -1, -2, -4}, BOUT_WON_REP = {2, 2, 5, 1, 3, 1, 4, 2, 2}, PRAISE_REP = {3, 1, 2, 2, 2, 1, 4, 1, 1},
		SILENT_REP = {-1, 0, 0, -2, 0, -2, -1, 0, 0}, ILL_REP = {-8, -2, -6, -8, -1, -6, -6, -2, -3};
	/** Stolen goods found on a search; a bribe a guard won't take; paying a toll; insulting a guard; haggling and failing. */
	static final int SEARCH_FOUND_REP = -4, BRIBE_REFUSED_REP = -6, TOLL_PAID_REP = 1, REVELER_TOLL_REP = 3, INSULT_REP = -4, HAGGLE_FAILED_REP = -2;
	/** Haggling a toll down to half: the chance, by temper. */
	static final float[] HAGGLE_CHANCE = {0.25F, 0.6F, 0.4F, 0.4F, 0.75F, 0.1F, 0.6F, 0.5F, 0.3F};
	/** A bout: the chance to win (base, per armour point, per point of attack damage, never under or over). */
	static final float BOUT_BASE = 0.3F, BOUT_ARMOUR = 0.015F, BOUT_ATTACK = 0.03F, BOUT_MIN = 0.15F, BOUT_MAX = 0.85F;
	/** A guard's slap (only above this health). */
	static final float SLAP = 1.0F, SLAP_SPARES = 10.0F;
	/** How sure a paranoid king's guard is that praise is honest. */
	static final float PARANOID_BELIEVES = 0.5F;
	/** Walking over: how close is close enough to talk; how long before they give up; how far off the player may get first. */
	static final double ARRIVE_RANGE = 2.6, GIVE_UP_RANGE = 28.0;
	static final int WALK_TICKS = 20 * 20;
	/** Walking speed: a villager's (brain), a folk guard's (navigation). */
	static final float VILLAGER_SPEED = 0.6F;
	static final double FOLK_SPEED = 0.9;
	/** Asked: how long they wait for an answer; how far you can step off before they take it you've left. */
	static final int ASK_TICKS = 20 * 25;
	static final double LEAVE_RANGE = 9.0;
	/** Said their piece (news, a gift, a warning): how long they stay before going back about their day. */
	static final int LINGER_TICKS = 20 * 4;
	/** How far their words carry; how close you must be to answer. */
	static final double SPEECH_RANGE = 14.0, TALK_RANGE = 8.0;
	/** A crime of yours is held against you this long (ticks: two days). */
	static final long SUSPECT_TICKS = 48000L;
	/** (0.6.2) After they've had their say, how long you can still beg their pardon (ticks); how long they stay to repeat it. */
	static final int PARDON_TICKS = 20 * 45, PARDON_HOLD_TICKS = 20 * 15;
	/** A player hurt by a mob this recently is left alone (ticks). */
	static final int FIGHT_TICKS = 200;

	/** Reputation below which (but not hostile) the folk eye you warily; at or above which a guard won't halt you. */
	static final int WARY_REP = -30, KNOWN_REP = 100;
	/** A friend: MCA hearts (or reputation, without MCA) at which they bring gifts, and greet you by name. */
	static final int GIFT_HEARTS = 40, GIFT_REP = 250, GREET_HEARTS = 15, GREET_REP = 120;

	/** Confessing to a crime: the fine (silver) and what it wins back. Denying: the chance you're believed, and what a lie costs. */
	static final int FINE = 5, CONFESS_REP = 12, LIE_REP = -6, BELIEVED_REP = 2;
	static final float BELIEVED_CHANCE = 0.45F, BELIEVED_SWORN = 0.25F;
	/** Threatening them; brushing off a guard; walking off on a guard or an accuser. */
	static final int THREATEN_REP = -12, RUDE_GUARD_REP = -5, IGNORE_GUARD_REP = -3, IGNORE_ACCUSER_REP = -5;
	/** Answering a question: warmly, rudely (hearts, reputation). */
	static final int WARM_HEARTS = 2, WARM_REP = 1, RUDE_HEARTS = -3, RUDE_REP = -2;
	/** Giving food to someone hungry; standing with a realm at war; playing with a child; buying a bargain. */
	static final int FED_HEARTS = 4, FED_REP = 4, STAND_REP = 4, PLAY_HEARTS = 2, BOUGHT_HEARTS = 1;
	/** A bargain costs this much less for a friend (silver, never under one). */
	static final int FRIEND_DISCOUNT = 1;
	/** How far a guard looks for someone with work, to send a stranger to. */
	static final double WORK_SEARCH = 48.0;

	/** (0.7.109) How keen someone with something to say about what they remember of you is to come over and say it. */
	static final int REMARK_WEIGHT = 4;

	/** What they come over about. */
	static final int QUEST_OFFER = 0, QUEST_CHECK = 1, ACCUSE = 2, HALT = 3, QUESTION = 4, HUNGRY = 5, BARGAIN = 6, GIFT = 7, WAR = 8,
		GOSSIP = 9, GREET = 10, CHILD = 11, WARN = 12, SEARCH = 13, TOLL = 14, BOUT = 15, LOYALTY = 16,
		/** (0.7.62) a paranoid king's guard stops a masked stranger ({@link Identities}). */
		UNMASK = 17;
	static final String[] TOPICS = {"quest_offer", "quest_check", "accuse", "halt", "question", "hungry", "bargain", "gift", "war", "gossip",
		"greet", "child", "warn", "search", "toll", "bout", "loyalty", "unmask"};
	/** How many ways each topic has of opening (lang keys {@code talk.jaymoskingdoms.<topic>.<n>}); 0 for the guards' own, one per temper. */
	static final int[] OPENINGS = {3, 3, 3, 3, 0, 3, 3, 3, 2, 0, 3, 3, 3, 0, 0, 0, 0, 3};
	/**
	 * (0.6.2) Temper keys, in {@link Tempers.Temper} order ((0.7.130) a purist's guards to one of his own blood after his),
	 * then a place with no ruler of its own, then (Andy, 2026-12-03) a noble tyrant's.
	 */
	static final String[] TEMPERS = {"tyrant", "noble", "warlord", "paranoid", "reveler", "purist", "purist_kin", "plain", "noble_tyrant"};
	static final int TYRANT = 0, NOBLE = 1, WARLORD = 2, PARANOID = 3, REVELER = 4, PURIST = 5, PURIST_KIN = 6, PLAIN = 7, NOBLE_TYRANT = 8;
	/** (0.5.52) Lines a gossip has about a player whose alignment they've heard of, per pillar. */
	static final int GOSSIP_ABOUT_YOU = 3;
	/** Someone this near (blocks; another player twice it) would hear something personal: it's said aside instead. */
	static final double OVERHEARD_NEAR = 6.0;
	/** Stranger's questions (each with a warm, a plain and a rude answer, and a reply to each). */
	static final int QUESTIONS = 8;
	/** The one that asks if you've come far. */
	static final int COME_FAR = 4;
	/** A child's: play tag, are you a knight (you're armoured), can I see your sword (you've one in hand). */
	static final int CHILD_TAG = 0, CHILD_KNIGHT = 1, CHILD_SWORD = 2;

	/** One of a settlement's people on their way to a player, or talking with them. */
	private static final class Approach {
		final Mob mob;
		final UUID player;
		final int topic, faction;
		long until;
		boolean arrived, done;
		/** (Something personal, with others about) gone aside with you for a private word first ({@link PrivateWords#begin}). */
		boolean privately;
		/** A question answered from the player's own story ({@link OwnWord}). */
		boolean own;
		/** Which opening (or question, or child's game) it is. */
		int variant;
		/** What they said on arriving (shown again on the answer screen); (0.6.2) what more they'd say if asked, and its colour. */
		Component line = Component.empty(), more = Component.empty();
		int color = Speech.WHITE;
		/** (0.6.2) They've told you more; you answered them (nothing to beg pardon for); you walked off on them once already. */
		boolean elaborated, answered, snubbed;
		/**
		 * Something pulled them away mid-talk ({@link Conversations#brokeOff}): the talk is over with nothing held against
		 * you, and for a while you can still ask what they said.
		 */
		boolean brokenOff;
		/** (0.6.2) Till when you can still beg their pardon. */
		long pardonUntil;
		/** A bargain's goods and price; a war's enemy. */
		ItemStack goods = ItemStack.EMPTY;
		int price;
		String enemy = "";
		/** (0.7.126) A crook's bargain that's a scam ({@link Crooks}): you pay, and the goods never come. */
		boolean scam;
		/** (0.7.20) They speak a tongue you don't ({@link Languages}): what they mean, as you make it out from their hands. */
		boolean foreign;
		Component gesture = Component.empty();

		Approach(Mob mob, UUID player, int topic, int faction, long until) {
			this.mob = mob;
			this.player = player;
			this.topic = topic;
			this.faction = faction;
			this.until = until;
		}
	}

	/** One answer on the screen. */
	private record Option(Component label, boolean enabled) {
	}

	/** Player → their approach (one at a time). */
	private static final Map<UUID, Approach> ACTIVE = new HashMap<>();
	/** (0.6.2) Player → the last one who spoke to them unanswered, while they can still beg their pardon. */
	private static final Map<UUID, Approach> RECENT = new HashMap<>();
	/** (0.6.2) Player → the "pardon?" screen they have open: whose, and what each button is. */
	private static final Map<UUID, Pardon> PARDONING = new HashMap<>();

	/** What a button on the "pardon?" screen does. */
	private enum Button {
		PARDON, MORE, BYE
	}

	private record Pardon(Approach approach, List<Button> buttons) {
	}
	/** Player → when someone may next come over (game time). */
	private static final Map<UUID, Long> NEXT = new HashMap<>();
	/** "villager/player" or "halt/faction/player" → when they last met (game time). */
	private static final Map<String, Long> MET = new HashMap<>();
	/** Player → faction → when their latest crime there was (seen, or noticed later). */
	private static final Map<UUID, Map<Integer, Long>> SUSPECTS = new HashMap<>();

	/** A craftsman's bargain, by profession: goods, how many, price (silver coins). */
	private record Deal(Item item, int count, int price) {
	}

	private static final Map<String, Deal> DEALS = Map.ofEntries(
		Map.entry("farmer", new Deal(Items.BREAD, 10, 2)),
		Map.entry("fisherman", new Deal(Items.COOKED_COD, 8, 2)),
		Map.entry("butcher", new Deal(Items.COOKED_PORKCHOP, 8, 3)),
		Map.entry("librarian", new Deal(Items.BOOKSHELF, 3, 3)),
		Map.entry("cleric", new Deal(Items.EXPERIENCE_BOTTLE, 4, 4)),
		Map.entry("armorer", new Deal(Items.IRON_INGOT, 6, 4)),
		Map.entry("weaponsmith", new Deal(Items.IRON_SWORD, 1, 3)),
		Map.entry("toolsmith", new Deal(Items.IRON_PICKAXE, 1, 4)),
		Map.entry("cartographer", new Deal(Items.COMPASS, 1, 3)),
		Map.entry("fletcher", new Deal(Items.ARROW, 24, 2)),
		Map.entry("shepherd", new Deal(Items.WOOL.pick(DyeColor.WHITE), 12, 2)),
		Map.entry("leatherworker", new Deal(Items.LEATHER, 8, 3)),
		Map.entry("mason", new Deal(Items.BRICKS, 24, 2)));

	/** Small gifts a friend brings. */
	private static final List<Supplier<Item>> GIFTS = List.of(() -> Items.POPPY, () -> Items.DANDELION, () -> Items.CORNFLOWER, () -> Items.BREAD,
		() -> Items.APPLE, () -> Items.COOKIE, () -> Items.PUMPKIN_PIE, () -> Items.EMERALD, () -> Items.HONEY_BOTTLE,
		() -> Items.CAKE);

	/** Food nobody hands over to the hungry (it's bad for them, or too dear). */
	/** Food nobody would hand over or take as a meal (spoiled, poisonous, too precious). */
	static final Set<Item> NOT_FOOD = Set.of(Items.ROTTEN_FLESH, Items.SPIDER_EYE, Items.POISONOUS_POTATO, Items.PUFFERFISH, Items.CHORUS_FRUIT,
		Items.GOLDEN_APPLE, Items.ENCHANTED_GOLDEN_APPLE, Items.GOLDEN_CARROT, Items.SUSPICIOUS_STEW);

	private Approaches() {
	}

	static void register() {
		TalkNet.register();
		ServerPlayNetworking.registerGlobalReceiver(TalkNet.Answer.TYPE, (payload, context) -> answer(context.player(), payload));
		ServerTickEvents.END_SERVER_TICK.register(Approaches::tick);
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (world.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer sp)) {
				return InteractionResult.PASS;
			}
			Approach a = ACTIVE.get(sp.getUUID());
			if (a == null && !sp.isShiftKeyDown() && entity instanceof LivingEntity who && world instanceof ServerLevel there
				&& CutTalks.onUse(there, sp, who)) {
				// (Andy 2026-12-10) a talk cut short they never came back to: why it stopped, and a question of theirs again
				return InteractionResult.SUCCESS;
			}
			if (a == null || a.mob != entity || !a.arrived || a.done) {
				// (0.6.2) someone who spoke to you a moment ago: beg their pardon, or ask them to say more
				Approach r = RECENT.get(sp.getUUID());
				if (r == null || r.mob != entity || sp.isShiftKeyDown() || !(world instanceof ServerLevel level) || level.getGameTime() > r.pardonUntil
					|| !r.mob.isAlive() || r.mob.getTarget() != null || talking(r.mob) || r.mob.distanceTo(sp) > TALK_RANGE) {
					return InteractionResult.PASS;
				}
				pardonScreen(sp, r);
				return InteractionResult.SUCCESS;
			}
			if (!asks(a.topic)) {
				// (0.6.2) still telling you their news
				if (sp.isShiftKeyDown()) {
					return InteractionResult.PASS;
				}
				pardonScreen(sp, a);
				return InteractionResult.SUCCESS;
			}
			if (a.topic == QUEST_OFFER || a.topic == QUEST_CHECK) {
				// (their quests, straight away: the screen holds them still from here)
				a.done = true;
				a.answered = true;
				Quests.open(sp, a.mob);
			} else {
				ask(sp, a);
			}
			return InteractionResult.SUCCESS;
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			RECENT.remove(handler.player.getUUID());
			PARDONING.remove(handler.player.getUUID());
			Approach a = ACTIVE.remove(handler.player.getUUID());
			if (a != null) {
				release(a);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ACTIVE.clear();
			RECENT.clear();
			PARDONING.clear();
			NEXT.clear();
			MET.clear();
			SUSPECTS.clear();
		});
	}

	// ---- what others tell us ---------------------------------------------------------------------------------------

	/** (From {@link Theft}) {@code player} did a crime against {@code faction}, seen or noticed: its people will ask about it. */
	static void suspect(ServerPlayer player, int faction, long now) {
		// (0.7.62) a masked stranger's crime is held against the costume
		SUSPECTS.computeIfAbsent(Identities.suspectId(player, faction), k -> new HashMap<>()).put(faction, now);
	}

	public static boolean suspected(ServerPlayer player, int faction, long now) {
		Map<Integer, Long> mine = SUSPECTS.get(Identities.suspectId(player, faction));
		Long at = mine == null ? null : mine.get(faction);
		return at != null && now - at < SUSPECT_TICKS;
	}

	static void clearSuspicion(ServerPlayer player, int faction) {
		Map<Integer, Long> mine = SUSPECTS.get(Identities.suspectId(player, faction));
		if (mine != null) {
			mine.remove(faction);
		}
	}

	/** Whether {@code mob} is on its way to someone, or talking with them (they're left be by other work that asks). */
	public static boolean talking(Mob mob) {
		for (Approach a : ACTIVE.values()) {
			if (a.mob == mob) {
				return true;
			}
		}
		return false;
	}

	/** (0.7.337) Someone's on their way to {@code player}, or talking with them. */
	static boolean engaged(UUID player) {
		return ACTIVE.containsKey(player);
	}

	// ---- the tick ------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (ACTIVE.isEmpty() && server.getTickCount() % SCAN_TICKS != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		for (Iterator<Approach> it = ACTIVE.values().iterator(); it.hasNext();) {
			Approach a = it.next();
			if (!step(server, level, a, now)) {
				release(a);
				it.remove();
				if (a.arrived && !a.answered) {
					// (0.6.2) unanswered: for a while you can still ask what they said
					a.pardonUntil = now + PARDON_TICKS;
					RECENT.put(a.player, a);
				}
			}
		}
		if (server.getTickCount() % SCAN_TICKS == 0) {
			for (ServerPlayer player : level.players()) {
				consider(level, player, now, -1, false);
			}
			if (server.getTickCount() % (SCAN_TICKS * 300) == 0) {
				MET.values().removeIf(t -> now - t > HALT_TICKS);
				RECENT.values().removeIf(r -> now > r.pardonUntil);
				SUSPECTS.values().forEach(m -> m.values().removeIf(t -> now - t > SUSPECT_TICKS));
				SUSPECTS.values().removeIf(Map::isEmpty);
			}
		}
	}

	/** One tick of an approach; false when it's over. */
	private static boolean step(MinecraftServer server, ServerLevel level, Approach a, long now) {
		ServerPlayer player = server.getPlayerList().getPlayer(a.player);
		if (player != null && !a.brokenOff && player.level() == level && player.isAlive() && a.mob.isAlive() && cutBy(level, a, player)) {
			// (Andy 2026-12-10) pulled away from what they came to ask: they come back to it, or say why next time (CutTalks)
			return false;
		}
		if (player == null || !a.mob.isAlive() || a.mob.isRemoved() || player.level() != level || !player.isAlive() || player.isSpectator()
			|| a.brokenOff || unreachable(player) || PowersCompat.outOfPlay(a.mob) || Captives.bound(a.mob)
			// (Andy, 2026-12-01: "someone offers me a wrestle" in a burning village) danger breaks off any talk: they see to themselves
			|| Emergencies.in(a.mob) || Emergencies.near(level, player.position())
			// (Andy, 2026-12-03: a guard asking a toll cried out at a creeper and asked on) set on a foe (a goal's target, or the
			// brain's, as MCA's guards have it), or a guard who has just cried out against one: they're off to it
			|| Comrades.target(a.mob) != null || GuardCries.crying(a.mob)) {
			return false;
		}
		double d = a.mob.distanceTo(player);
		if (a.privately && !a.arrived) {
			// (gone aside for a word: it goes on when you're both there, PrivateWords; given up there, it's over)
			return PrivateWords.taken(a.mob);
		}
		if (!a.arrived) {
			if (now > a.until || d > GIVE_UP_RANGE || a.mob.isSleeping() || fighting(player)) {
				return false;
			}
			if (d <= ARRIVE_RANGE && personal(a) && overheard(level, a, player)
				&& PrivateWords.begin(player, a.mob, PrivateWords.Why.ERRAND, p -> {
					// (somewhere quiet now: what they came about)
					if (ACTIVE.get(p.getUUID()) == a && p.level() instanceof ServerLevel there) {
						a.arrived = true;
						a.until = there.getGameTime() + (asks(a.topic) ? ASK_TICKS : LINGER_TICKS);
						hold(a.mob, p);
						arrive(there, a, p);
					}
				})) {
				// (Andy's beat sheet, 2026-12-02: "small errands stay public; anything personal becomes a private word")
				a.privately = true;
				return true;
			}
			if (d <= ARRIVE_RANGE) {
				a.arrived = true;
				a.until = now + (asks(a.topic) ? ASK_TICKS : LINGER_TICKS);
				hold(a.mob, player);
				arrive(level, a, player);
			} else if (now % 10 == 0) {
				walk(a.mob, player);
			}
			return true;
		}
		if (a.done) {
			return false;
		}
		if (now > a.until || d > LEAVE_RANGE) {
			if (asks(a.topic)) {
				walkedOff(level, a, player);
			}
			return false;
		}
		hold(a.mob, player);
		return true;
	}

	/**
	 * Something outside pulls {@code a}'s asker away while their question waits on you (danger near, a foe, a cry to
	 * arms, them down or alight): it's cut ({@link CutTalks}), and true. Only once they've asked, and not a quest's.
	 */
	private static boolean cutBy(ServerLevel level, Approach a, ServerPlayer player) {
		if (!a.arrived || a.done || a.answered || !asks(a.topic) || a.topic == QUEST_OFFER || a.topic == QUEST_CHECK) {
			return false;
		}
		LivingEntity foe = Comrades.target(a.mob);
		CutTalks.Cause cause;
		Entity what = null;
		if (foe != null && foe != player) {
			cause = foe instanceof net.minecraft.world.entity.monster.Enemy ? CutTalks.Cause.MONSTER : CutTalks.Cause.FIGHT;
			what = foe;
		} else if (GuardCries.crying(a.mob)) {
			cause = CutTalks.Cause.FIGHT;
		} else if (PowersCompat.outOfPlay(a.mob)) {
			cause = CutTalks.Cause.HURT;
		} else if (a.mob.isOnFire()) {
			cause = CutTalks.Cause.FIRE;
		} else if (Emergencies.in(a.mob) || Emergencies.near(level, player.position())) {
			cause = CutTalks.Cause.MONSTER;
		} else {
			return false;
		}
		CutTalks.cut(player, a.mob, cause, what, false);
		return true;
	}

	/**
	 * (From {@link CutTalks}) {@code player}'s talk with {@code mob} was cut from outside: if it was a question they came
	 * over to ask, it's over for now, with nothing held against you, and what's returned puts it to you again (true if it
	 * could: you're free of anyone else, and they're near enough). Null if it wasn't.
	 */
	static java.util.function.@Nullable Predicate<ServerPlayer> cutOff(ServerPlayer player, Mob mob) {
		Approach a = ACTIVE.get(player.getUUID());
		if (a == null || a.mob != mob || !a.arrived || a.answered || !asks(a.topic) || a.topic == QUEST_OFFER || a.topic == QUEST_CHECK) {
			return null;
		}
		a.brokenOff = true;
		a.done = true;
		return p -> resume(p, a);
	}

	/** {@code a}, cut, put to {@code player} again: they stay, and ask it as a hail (its answers on the wheel). */
	private static boolean resume(ServerPlayer player, Approach a) {
		if (!(player.level() instanceof ServerLevel level) || !a.mob.isAlive() || a.mob.level() != level || ACTIVE.containsKey(player.getUUID())
			|| a.mob.distanceTo(player) > TALK_RANGE || !a.player.equals(player.getUUID())) {
			return false;
		}
		if (RECENT.get(player.getUUID()) == a) {
			RECENT.remove(player.getUUID());
		}
		PARDONING.remove(player.getUUID());
		a.brokenOff = false;
		a.done = false;
		a.answered = false;
		a.arrived = true;
		a.privately = false;
		a.until = level.getGameTime() + ASK_TICKS;
		ACTIVE.put(player.getUUID(), a);
		hold(a.mob, player);
		ask(player, a);
		return true;
	}

	/**
	 * (0.7.591) Andy: "make sure all the new features work with all the old, im thinking specifically of the chat
	 * interactions". Nobody comes over to ask {@code player} anything while they're down, carried, left for dead, black
	 * while a new life is made, inside Chrono's death window (it must look like any death: no screen may open over it), a
	 * captive on a tether, or watching a captain's first-meeting film.
	 */
	static boolean unreachable(ServerPlayer player) {
		return PowersCompat.outOfPlay(player) || player.hasAttached(Shackles.TETHER) || Captains.filming(player);
	}

	static boolean fighting(ServerPlayer player) {
		return player.getLastHurtByMob() != null && player.tickCount - player.getLastHurtByMobTimestamp() < FIGHT_TICKS;
	}

	static void walk(Mob mob, ServerPlayer player) {
		if (mob instanceof Villager v) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, new EntityTracker(player, true), VILLAGER_SPEED, 2);
		} else {
			mob.getNavigation().moveTo(player, FOLK_SPEED);
		}
	}

	static void hold(Mob mob, ServerPlayer player) {
		if (mob instanceof Villager v) {
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		}
		if (!mob.isPassenger()) {
			mob.getNavigation().stop();
		}
		mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
	}

	private static void release(Approach a) {
		if (a.mob instanceof Villager v && v.isAlive()) {
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		}
	}

	/** Topics that wait for an answer (the rest say their piece and go). */
	static boolean asks(int topic) {
		return topic != GIFT && topic != GOSSIP && topic != GREET && topic != WARN;
	}

	// ---- choosing who comes, and why --------------------------------------------------------------------------------------

	/**
	 * Someone near {@code player} may come over. {@code forced} (the test command): now, whatever the wait, with
	 * {@code topic} if it's not -1 (and the nearest who could speak of it).
	 */
	private static boolean consider(ServerLevel level, ServerPlayer player, long now, int topic, boolean forced) {
		UUID id = player.getUUID();
		// (0.7.337) not while a villager's coming over to introduce themselves (Handshakes)
		// (nor while someone has drawn them aside for a private word: PrivateWords)
		if (ACTIVE.containsKey(id) || PrivateWords.busy(id) || Handshakes.awaited(player) || !player.isAlive() || player.isSpectator() || player.isSleeping() || fighting(player)
			|| (!forced && (player.containerMenu != player.inventoryMenu || Conversations.busy(player) || Menus.asking(player))) || unreachable(player)) {
			return false;
		}
		if (!forced && Emergencies.near(level, player.position())) {
			// nobody comes over with gossip, a toll or a bout while there's danger about (Emergencies)
			return false;
		}
		if (!forced && Vigils.hushed(level, player.position())) {
			// (Andy's pick f1) nor by the town's dead, or where one of them was killed today
			return false;
		}
		if (!forced && TownAlert.hushed(level, player.blockPosition())) {
			// (Andy's jail pick b2) nor while the town's searching for a killer, till the body's taken away
			return false;
		}
		if (!forced) {
			Long next = NEXT.get(id);
			if (next == null) {
				NEXT.put(id, now + FIRST_GAP);
				return false;
			}
			if (now < next || level.getRandom().nextFloat() > APPROACH_CHANCE) {
				return false;
			}
		}
		RandomSource random = level.getRandom();
		List<Mob> near = level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(SEEK_RANGE), e -> e instanceof Villager || e instanceof Folk);
		near.sort(Comparator.comparingDouble(e -> e.distanceToSqr(player)));
		Mob best = null;
		Faction bestFaction = null;
		int bestTopic = -1, total = 0;
		for (Mob mob : near) {
			if (!free(mob) || (!forced && (Conversations.busy(mob) || SceneMood.held(mob) || met(mob, player, now))) || !mob.hasLineOfSight(player)) {
				continue;
			}
			if (!forced && SickShunning.shunned(player) && SickShunning.shuns(mob, player)) {
				// (nobody who shuns the sick comes over to one showing a catching sickness)
				continue;
			}

			Faction f = home(level, mob);
			if (f == null) {
				continue;
			}
			if (!forced && guard(mob) && (StartPerks.salutes(player, f.id()) || Liars.bribed(mob, player))) {
				// an old comrade is saluted; a bought guard looks away
				continue;
			}
			int[] choice = pick(level, mob, f, player, now, random, topic);
			if (choice == null) {
				continue;
			}
			if (forced) {
				best = mob;
				bestFaction = f;
				bestTopic = choice[0];
				break;
			}
			// (a weighted draw over everyone who'd come, each with what they'd come about)
			total += choice[1];
			if (random.nextInt(total) < choice[1]) {
				best = mob;
				bestFaction = f;
				bestTopic = choice[0];
			}
		}
		if (best == null) {
			return false;
		}
		Approach a = new Approach(best, id, bestTopic, bestFaction.id(), now + WALK_TICKS);
		a.foreign = !Languages.understands(player, best);
		prepare(level, a, player, bestFaction, random);
		ACTIVE.put(id, a);
		MET.put(best.getUUID() + "/" + id, now);
		if (bestTopic == HALT) {
			MET.put("halt/" + bestFaction.id() + "/" + id, now);
			// a guard's challenge: the polearm comes down level for as long as they walk up and speak
			if (best instanceof net.minecraft.world.entity.Mob challenger) {
				Levelled.level(challenger, WALK_TICKS);
			}
		}
		if (bestTopic == UNMASK) {
			Identities.challenged(player, bestFaction, now, false);
		}
		if (guard(best)) {
			MET.put("guard/" + id, now);
		}
		NEXT.put(id, now + PLAYER_GAP + random.nextInt(PLAYER_GAP_SPREAD));
		walk(best, player);
		return true;
	}

	private static boolean met(Mob mob, ServerPlayer player, long now) {
		Long at = MET.get(mob.getUUID() + "/" + player.getUUID());
		return at != null && now - at < MET_TICKS;
	}

	/** Whether {@code mob} is free to come over: awake, not working, fighting, riding, or already talking to someone. */
	public static boolean free(Mob mob) {
		if (!mob.isAlive() || mob.isSleeping() || mob.isPassenger() || mob.isVehicle() || Comrades.target(mob) != null || GuardCries.crying(mob) || mob.isNoAi()
			// (0.7.591) nor someone down, carried off or in chains
			|| PowersCompat.outOfPlay(mob) || Captives.bound(mob)
			|| Theft.rioting(mob) || CrimeWord.running(mob) || Quests.listening(mob) || talking(mob) || CutTalks.returning(mob) || PrivateWords.taken(mob) || Shadowers.is(mob) || TaleRumours.telling(mob) || FireAsks.waiting(mob) || Rickshaws.onDuty(mob) || Handshakes.engaged(mob)
			// (0.7.141) a wind dragon in disguise keeps its own counsel
			|| mob.getAttached(com.jaymoskingdoms.dragons.Disguises.DISGUISE) != null
			// nor anyone in danger, or near it: they're seeing to themselves and their own (Emergencies)
			|| Emergencies.in(mob)) {
			return false;
		}
		if (mob instanceof PathfinderMob pm && McaCompat.busy(pm) || Hermits.is(mob) || Tag.playing(mob) || Trespass.watching(mob)) {
			// (0.5.62: a floating island's hermit greets visitors their own way)
			return false;
		}
		if (mob instanceof Folk folk) {
			return folk.role() == Folk.GUARD || folk.role() == Folk.ARCHER;
		}
		// (a worker at their work stays at it)
		return !(mob instanceof Worker w) || w.role() < 0 || w.role() == Folk.GUARD || Workers.IDLE.contains(w.task());
	}

	private static boolean guard(Mob mob) {
		return mob instanceof Folk || (mob instanceof Worker w && w.role() == Folk.GUARD);
	}

	/** The settlement {@code mob} belongs to (a guard's own; a villager's, children too), or null. */
	static @Nullable Faction home(ServerLevel level, Mob mob) {
		MinecraftServer server = level.getServer();
		Faction f;
		if (mob instanceof Folk folk) {
			f = Factions.get(server, folk.factionId());
		} else {
			if (mob instanceof Villager v) {
				String job = profession(v);
				if (job.equals("outlaw") || job.equals("cultist") || job.equals("nitwit")) {
					return null;
				}
			}
			f = Factions.around(server, level, mob.blockPosition(), Villages.VILLAGE_RADIUS);
			if (f == null || f.fallen() || f.type() == FactionType.BARBARIAN) {
				f = Factions.at(server, level, mob.blockPosition());
			}
		}
		return f == null || f.fallen() || f.type() == FactionType.BARBARIAN ? null : f;
	}

	private static String profession(Villager v) {
		return BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value()).getPath();
	}

	/** Night (the dead walk): only guards come over, to send you in. */
	static boolean night(ServerLevel level) {
		long t = Math.floorMod(level.getOverworldClockTime(), 24000L);
		return t >= 12500L && t < 23500L;
	}

	/**
	 * What {@code mob} would come over to {@code player} about, and how keen they are: {topic, weight}; or null if
	 * nothing. With {@code only} not -1, that topic or nothing.
	 */
	private static int @Nullable [] pick(ServerLevel level, Mob mob, Faction f, ServerPlayer player, long now, RandomSource random, int only) {
		MinecraftServer server = level.getServer();
		int rep = Reputation.get(player, f.id());
		if (rep <= Reputation.HOSTILE || Theft.wanted(player, f.id()) || RunForHelp.upset(mob, player)) {
			// (they hate you, or their guards are after you: nobody stops for a chat)
			return null;
		}
		// (0.7.62) a masked stranger is nobody they know: not sworn, no hearts
		boolean masked = Identities.hidden(player, f.id());
		boolean sworn = !masked && f.member(player.getUUID()) != null;
		boolean suspected = suspected(player, f.id(), now);
		// (0.7.101: a hood hides your name from the guards, but MCA's villagers still know your face)
		int hearts = masked && Identities.masked(player) ? 0 : hearts(mob, player);
		boolean friend = McaCompat.isMca(mob) ? hearts >= GIFT_HEARTS : rep >= GIFT_REP;
		boolean known = McaCompat.isMca(mob) ? hearts >= GREET_HEARTS : rep >= GREET_REP;
		int[] w = new int[TOPICS.length];
		if (guard(mob)) {
			Long lastGuard = MET.get("guard/" + player.getUUID());
			// (0.7.62) a paranoid king's guards stop a masked stranger, however lately they've had a word
			boolean challenge = Identities.challenges(server, player, f, now);
			if (only < 0 && !suspected && !challenge && lastGuard != null && now - lastGuard < GUARD_GAP) {
				// (0.6.2) the guards have had a word with you lately
				return null;
			}
			// (Andy's passing lines) nobody who has seen you hold a town tells you to be indoors by dark
			if (night(level) && !PassingLines.sawFight(player, mob)) {
				w[WARN] = 3;
			}
			if (suspected) {
				w[ACCUSE] = 6;
			}
			Long halted = MET.get("halt/" + f.id() + "/" + player.getUUID());
			// (0.7.221) one who looks down on your blood halts you sooner, and searches you more
			// (0.7.509) and one who distrusts your faith; the Crowned Sun's and The Truth's blessings ease it
			int minds = Math.max(0, Prejudice.guard(mob, player) + Faiths.guard(mob, player) - Blessings.searchEase(player, f));
			// (0.7.519) a partner realm's people are let by: no halting, no search, no toll
			boolean passage = !sworn && Treaties.passage(server, f, player);
			if (!sworn && !passage && rep < KNOWN_REP && (halted == null || now - halted >= Blessings.haltGap(player, f, Faiths.haltGap(mob, player, Prejudice.haltGap(mob, player, HALT_TICKS))))) {
				// how you live shows: the rough are stopped more, the well-off less
				w[HALT] = Math.max(1, 2 + Lifestyle.guardWeight(player));
			}
			// (0.6.2) the rest of a guard's business, by his king's temper
			int tv = temper(server, f, player);
			// (0.7.100) nor of one their settlement owes for bringing one of its own home
			if (!sworn && !passage && Captives.owed(player, f.id()) <= 0) {
				// ((0.7.221) fewer where the ruler has eased up to keep his people: Reforms)
				Faction rules = ruler(server, f);
				w[SEARCH] = Math.max(0, Reforms.guards(server, rules, SEARCH_W[tv]) + minds + Lifestyle.guardWeight(player));
				w[TOLL] = Reforms.guards(server, rules, TOLL_W[tv]) + minds / 2;
			}
			w[BOUT] = BOUT_W[tv];
			w[LOYALTY] = LOYALTY_W[tv];
			if (!war(server, f).isEmpty()) {
				w[WAR] = 1;
			}
			w[GOSSIP] = 1;
			if (challenge) {
				w[UNMASK] = Identities.CHALLENGE_WEIGHT;
			}
		} else if (night(level) && only < 0) {
			return null;
		} else if (mob.isBaby()) {
			w[CHILD] = 3;
		} else {
			boolean carrying = false, ready = false;
			for (Quest q : Quests.log(player)) {
				if (q.giver().uuid().equals(mob.getUUID())) {
					carrying = true;
					ready |= Quests.ready(player, q);
				}
			}
			if (carrying) {
				w[QUEST_CHECK] = ready ? 8 : 4;
			} else if (Boolean.TRUE.equals(mob.getAttached(Quests.MARK)) && rep >= Reputation.WELCOME && Quests.settlement(level, mob) != null) {
				w[QUEST_OFFER] = 4;
			}
			if (suspected) {
				w[ACCUSE] = 5;
			}
			if (!war(server, f).isEmpty()) {
				w[WAR] = 2;
			}
			if (!sworn && rep < KNOWN_REP) {
				w[QUESTION] = 3;
			} else {
				w[QUESTION] = 1;
			}
			w[HUNGRY] = rep < WARY_REP ? 0 : 1;
			if (mob instanceof Villager v && DEALS.containsKey(profession(v)) && rep >= WARY_REP) {
				w[BARGAIN] = 2;
			}
			if (rep >= WARY_REP) {
				// (0.7.126) a crook always has something going cheap
				w[BARGAIN] = Math.max(w[BARGAIN], Crooks.bargainWeight(mob, rep));
			}
			if (friend) {
				w[GIFT] = 2;
			}
			if (known || sworn) {
				w[GREET] = 2;
			}
			w[GOSSIP] = 2;
			// (0.7.109) what they remember of you: something to say about it; warm to you, or cold
			int lean = masked ? 0 : Recollections.leaning(mob, player);
			if (lean <= Recollections.REFUSE && only < 0) {
				return null;
			}
			if (lean <= Recollections.COLD) {
				w[GIFT] = 0;
				w[BARGAIN] = 0;
				w[HUNGRY] = 0;
				w[GREET] = 0;
			} else if (lean >= Recollections.WARM) {
				w[GREET] += 1;
				w[GIFT] += 1;
			}
			if (Recollections.hasRemark(mob, player)) {
				w[GREET] = Math.max(w[GREET], REMARK_WEIGHT);
			}
			if (only < 0 && mob instanceof Villager v && Introductions.wary(player, v)) {
				// (0.7.597) Andy: "this villager talked to me then acted this way when i introduced myself, the interactions
				// should be consistent". One who keeps you at arm's length (Introductions#wary) doesn't come over to chat, ask
				// after you, beg, bargain or bring a gift: only what they can't leave be (an accusation, the quest they gave you)
				for (int t = 0; t < w.length; t++) {
					if (t != ACCUSE && t != QUEST_CHECK) {
						w[t] = 0;
					}
				}
			}
		}
		if (!Languages.understands(player, mob)) {
			// (0.7.20) you don't speak their tongue: only what hands and faces can say
			for (int t = 0; t < w.length; t++) {
				if (!simple(t)) {
					w[t] = 0;
				}
			}
			if (only >= 0 && !simple(only)) {
				return null;
			}
		}
		if (only >= 0) {
			return w[only] > 0 || testable(mob, only) ? new int[] {only, 1} : null;
		}
		int total = 0;
		for (int x : w) {
			total += x;
		}
		if (total == 0) {
			return null;
		}
		int roll = random.nextInt(total);
		for (int t = 0; t < w.length; t++) {
			roll -= w[t];
			if (roll < 0) {
				return new int[] {t, w[t]};
			}
		}
		return null;
	}

	/**
	 * (0.7.20) What can be got across without a shared tongue: a gift, a greeting, food begged or a bargain shown, a
	 * child's game of tag, a guard waving you indoors, holding out a hand for a toll, or squaring up for a bout.
	 */
	static boolean simple(int topic) {
		return topic == GIFT || topic == GREET || topic == HUNGRY || topic == BARGAIN || topic == CHILD || topic == WARN || topic == TOLL
			|| topic == BOUT || topic == UNMASK;
	}

	/** (The test command) {@code mob} can be made to come over about {@code topic} whatever they know: anything but quests and wars they haven't got. */
	private static boolean testable(Mob mob, int topic) {
		if (guard(mob)) {
			return topic == HALT || topic == WARN || topic == GOSSIP || topic == ACCUSE || topic == SEARCH || topic == TOLL || topic == BOUT
				|| topic == LOYALTY || topic == UNMASK;
		}
		if (mob.isBaby()) {
			return topic == CHILD;
		}
		return topic == QUESTION || topic == HUNGRY || topic == GIFT || topic == GREET || topic == GOSSIP || topic == ACCUSE
			|| (topic == BARGAIN && mob instanceof Villager v && DEALS.containsKey(profession(v)));
	}

	/**
	 * (0.6.2) {@code f}'s ruler's temper (its liege's, for a fief), as an index into {@link #TEMPERS}; (0.7.130) a purist's
	 * by whether {@code player} is of his blood.
	 */
	private static int temper(MinecraftServer server, Faction f, ServerPlayer player) {
		Faction ruler = ruler(server, f);
		Tempers.Temper t = Tempers.of(ruler);
		if (t == Tempers.Temper.PURIST) {
			return Purists.kin(ruler, player) ? PURIST_KIN : PURIST;
		}
		if (t == Tempers.Temper.NOBLE_TYRANT || t == null && NobleTyrants.law(server, f) != null) {
			// (a village allied to him keeps his law too)
			return NOBLE_TYRANT;
		}
		return t == null ? PLAIN : t.ordinal();
	}

	/** (0.7.130) Whose temper {@code f}'s people go by: its own ruler's, or its liege's for a fief (or itself, with neither). */
	private static Faction ruler(MinecraftServer server, Faction f) {
		if (Tempers.of(f) != null) {
			return f;
		}
		Faction top = Wars.top(server, f);
		return top != null && Tempers.of(top) != null ? top : f;
	}

	private static int hearts(Mob mob, ServerPlayer player) {
		return mob instanceof Villager v ? McaCompat.heartsOf(v, player) : 0;
	}

	/** The realms {@code f}'s side is at war with (by name). */
	static List<String> war(MinecraftServer server, Faction f) {
		List<String> enemies = new ArrayList<>();
		for (WarData.War war : Wars.warsOf(server, f.id())) {
			int side = Wars.sideOf(server, war, f.id());
			if (side >= 0) {
				enemies.add(Wars.name(server, Wars.otherSide(war, side)));
			}
		}
		return enemies;
	}

	/** Fixes what this approach will be about in particular: which opening, question, bargain or enemy. */
	private static void prepare(ServerLevel level, Approach a, ServerPlayer player, Faction f, RandomSource random) {
		switch (a.topic) {
			case QUESTION -> {
				a.variant = random.nextInt(QUESTIONS);
				// (Andy's story picks, 2026-12-25) where you come from, asked till they've been told ({@link OwnWord})
				a.own = OwnWord.canTell(player, a.mob) && (a.variant == COME_FAR || random.nextFloat() < OwnWord.ASK_CHANCE);
				if (a.own) {
					a.variant = COME_FAR;
				}
			}
			case CHILD -> {
				List<Integer> games = new ArrayList<>(List.of(CHILD_TAG));
				// (0.7.20 a child who can't make you understand just plays tag)
				if (!a.foreign && !player.getItemBySlot(EquipmentSlot.CHEST).isEmpty()) {
					games.add(CHILD_KNIGHT);
				}
				if (!a.foreign && player.getMainHandItem().has(DataComponents.WEAPON)) {
					games.add(CHILD_SWORD);
				}
				a.variant = games.get(random.nextInt(games.size()));
			}
			case BARGAIN -> {
				Deal deal = a.mob instanceof Villager v ? DEALS.get(profession(v)) : null;
				if (deal == null && Crooks.isCrook(a.mob)) {
					// (0.7.126) a crook deals in anything
					List<Deal> all = new ArrayList<>(DEALS.values());
					deal = all.get(random.nextInt(all.size()));
				}
				if (deal == null) {
					deal = DEALS.get("farmer");
				}
				int rep = Reputation.get(player, f.id());
				a.scam = Crooks.scams(a.mob, rep, random);
				// (0.7.126) a scam looks like the best deal you'll get all week
				a.goods = new ItemStack(deal.item(), a.scam ? Math.min(deal.item().getDefaultMaxStackSize(), deal.count() * 3 / 2) : deal.count());
				// (0.7.523) and a villager who is fond of you counts you a friend
				boolean friend = McaCompat.isMca(a.mob) ? hearts(a.mob, player) >= GREET_HEARTS : rep >= GREET_REP;
				friend = friend || Bearings.fond(a.mob, player);
				a.price = Math.max(1, deal.price() - (friend || a.scam ? FRIEND_DISCOUNT : 0));
				a.variant = random.nextInt(OPENINGS[BARGAIN]);
			}
			case WAR -> {
				List<String> enemies = war(level.getServer(), f);
				a.enemy = enemies.isEmpty() ? "?" : enemies.get(random.nextInt(enemies.size()));
				a.variant = random.nextInt(OPENINGS[WAR]);
			}
			case GOSSIP -> {
				// (0.5.52) word of what you are has reached them: they talk about you (Renown)
				Skills.Pillar heard = Renown.heard(player, f.id());
				if (heard != null && random.nextFloat() < Renown.GOSSIP_CHANCE) {
					a.enemy = heard.key();
					a.variant = random.nextInt(GOSSIP_ABOUT_YOU);
				} else {
					// (which stock line is true is settled as they arrive: PassingLines)
					a.variant = 0;
				}
			}
			case SEARCH, TOLL, BOUT, LOYALTY -> {
				// (0.6.2) one way of putting it per temper
				a.variant = temper(level.getServer(), f, player);
				// (0.7.519) half the toll for a trade charter partner's people
				a.price = a.topic == SEARCH ? BRIBE : a.topic == TOLL ? (Treaties.charterPlayer(level.getServer(), f, player)
					? Math.max(1, TOLLS[a.variant] * Treaties.CHARTER_TOLL_PERCENT / 100) : TOLLS[a.variant]) : WAGER;
			}
			default -> a.variant = OPENINGS[a.topic] > 0 ? random.nextInt(OPENINGS[a.topic]) : 0;
		}
	}

	// ---- talking ---------------------------------------------------------------------------------------------------------

	/** (0.6.2) The guards' business that's put one way per temper. */
	private static boolean guardsOwn(int topic) {
		return topic == SEARCH || topic == TOLL || topic == BOUT || topic == LOYALTY;
	}

	private static String key(Approach a) {
		return "talk.jaymoskingdoms." + TOPICS[a.topic];
	}

	/** They've reached the player: they say their piece (a gift is handed over), and if they're asking, how to answer. */
	/** What's come over about is personal: a theft laid at your door, begging, a gift, talk about you. */
	private static boolean personal(Approach a) {
		return a.topic == ACCUSE || a.topic == HUNGRY || a.topic == GIFT || a.topic == GOSSIP && !a.enemy.isEmpty();
	}

	/** Others stand near enough to hear it: a grown villager, or another player. */
	private static boolean overheard(ServerLevel level, Approach a, ServerPlayer player) {
		for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(OVERHEARD_NEAR))) {
			if (v != a.mob && !v.isBaby() && v.isAlive()) {
				return true;
			}
		}
		for (ServerPlayer other : level.players()) {
			if (other != player && !other.isSpectator() && other.distanceTo(player) <= OVERHEARD_NEAR * 2) {
				return true;
			}
		}
		return false;
	}

	private static void arrive(ServerLevel level, Approach a, ServerPlayer player) {
		Faction f = Factions.get(level.getServer(), a.faction);
		String realm = f == null ? "?" : f.name();
		Component name = Identities.nameTo(player, a.faction);
		// (the line's key and its arguments; "<key>.more" is what they'd add if asked)
		String line = key(a) + "." + (guardsOwn(a.topic) ? TEMPERS[a.variant] : a.variant), more = line + ".more";
		Faction ruler = f == null ? null : ruler(level.getServer(), f);
		Object[] args = switch (a.topic) {
			// (0.7.130) and the blood: yours, then the purist king's
			// (0.7.490) a toll is asked in the town's own coin; (0.7.498) so are a bribe and a wager
			case SEARCH, TOLL, BOUT, LOYALTY -> new Object[] {a.topic == LOYALTY ? a.price : asked(player, a, a.price), Purists.name(Heritage.of(player)),
				ruler == null ? "?" : Purists.bloodName(ruler)};
			case BARGAIN -> new Object[] {a.goods.getCount(), a.goods.getHoverName(), asked(player, a, a.price)};
			case WAR -> new Object[] {a.enemy};
			case HALT, UNMASK -> new Object[] {realm};
			case GREET -> new Object[] {Identities.nameTo(player, a.faction)};
			default -> new Object[0];
		};
		Component said = null;
		PassingLines.Talk instead = null;
		if (a.topic == GREET && !a.foreign) {
			// (0.7.109) what they remember of you, and haven't yet said
			said = Recollections.remark(a.mob, player, level.getRandom());
			if (said != null) {
				more = "recall.jaymoskingdoms.more";
			}
		}
		if (a.topic == GOSSIP) {
			if (!a.enemy.isEmpty()) {
				// (0.5.52) word of what you are (Renown)
				line = key(a) + ".you." + a.enemy + "." + a.variant;
				more = key(a) + ".you." + a.enemy + ".more";
				args = new Object[] {name};
			} else {
				// (0.7.61) what you did for them (or elsewhere, as they've heard); (0.6.11) something strange seen lately;
				// (0.5.56) a monster of legend seen out there; (0.5.51) a butcher
				said = Deeds.gossip(level, player, f);
				if (said == null) {
					// (0.7.332) a suspicion against another player, by name (Suspicion)
					said = Suspicion.gossip(a.mob, player, level.getRandom());
				}
				if (said == null) {
					// (0.7.130) a purist realm's pride in its blood (or a grumble from one not of it)
					said = Purists.gossip(level, a.mob, player, ruler);
				}
				if (said == null) {
					// (0.7.221) a haven's people on why they left the humans, or anyone on the rivalry (Prejudice, Havens)
					said = Prejudice.gossip(level, a.mob, player);
				}
				if (said == null) {
					// (0.7.221) the ruler's answer to his people leaving (Reforms)
					said = Reforms.gossip(level, player, ruler);
				}
				if (said == null) {
					// (0.7.109) what they saw another player do
					said = Recollections.gossip(a.mob, player, level.getRandom());
				}
				if (said == null) {
					// someone who died, and what they did (PastLives)
					said = PastLives.gossip(level, a.mob);
				}
				if (said == null) {
					// the fairy people and the Rubber-folk, each on the other
					said = PinkCastle.gossip(level, a.mob, player);
				}
				if (said == null) {
					// now and then, their own blood (VillagerHeritage)
					said = VillagerHeritage.gossip(level, a.mob, player);
				}
				if (said == null) {
					// (0.7.91) or the bloods living round them
					said = VillagerHeritage.neighbours(level, a.mob, player);
				}
				if (said == null) {
					// the land east over the water, spoken of sideways (MohkneeTalk)
					said = MohkneeTalk.gossip(level, a.mob);
				}
				if (said == null) {
					// a place there is only one of, that nobody has on a map (FarPlaces)
					said = FarPlaces.gossip(level, a.mob);
				}
				if (said == null) {
					// the wood-wisps: just say "youth" (YouthWisp)
					said = com.jaymoskingdoms.inhabitants.YouthWisp.gossip(level);
				}
				if (said == null) {
					// what the blossom folk say of the night (NightThings), never more than a hint
					said = com.jaymoskingdoms.blossomland.NightThings.gossip(level, a.mob);
				}
				if (said == null) {
					said = Oddities.gossip(level, a.mob);
				}
				if (said == null) {
					// (0.7.66) old wives' talk of the night's gifts
					said = NightGifts.gossip(level, player);
				}
				if (said == null) {
					// (Night's Blood) half-heard tales of the old blood, never more than a hint
					said = OldBlood.gossip(level, a.mob);
				}
				if (said == null) {
					// the horn nobody was blowing (the Reaper's host), never more than a hint
					said = ReapedHost.gossip(level, a.mob.blockPosition());
				}
				if (said == null && level.getRandom().nextFloat() < Sightings.GOSSIP_CHANCE) {
					said = Sightings.gossip(level, a.mob);
				}
				if (said == null && level.getRandom().nextFloat() < BUTCHER_GOSSIP_CHANCE) {
					said = KitchenCompat.butcherGossip(player, a.mob);
				}
				if (said != null) {
					more = key(a) + ".more";
				} else {
					// (Andy's passing lines) a stock line, but only one that's so
					instead = PassingLines.gossip(level, a.mob, player, f, ruler);
				}
			}
		}
		if (a.topic == WARN || a.topic == CHILD) {
			instead = PassingLines.opening(player, a.mob, a.topic, a.variant, f, name);
		}
		// (0.7.171) a queen's guards and townsfolk speak of their queen
		a.line = instead != null ? instead.line() : said != null ? said : Component.translatable(Rulers.her(line, f), args);
		a.more = instead != null ? instead.more() : Component.translatable(Rulers.her(more, f), args);
		a.color = a.topic == ACCUSE ? Speech.RED : a.topic == HALT || a.topic == UNMASK || a.topic == WARN || a.topic == SEARCH || a.topic == TOLL || a.topic == LOYALTY ? Speech.YELLOW
			: a.topic == QUEST_OFFER || a.topic == QUEST_CHECK || a.topic == GIFT ? Speech.GOLD : Speech.WHITE;
		tell(level, a, a.line, a.color);
		if (a.topic == WARN) {
			// (Andy 2026-12-09) a warning stays the open topic between you: talk to them and you can thank them
			OpenTopics.open(a.mob, player, OpenTopics.Kind.WARNING, a.line);
		}
		// (0.7.449) later, "what's going on?" in their menu gets what more they had to say
		ComingOver.approached(a.mob, player, a.more);
		level.playSound(null, a.mob.getX(), a.mob.getY(), a.mob.getZ(), a.mob instanceof Villager ? SoundEvents.VILLAGER_AMBIENT : SoundEvents.VILLAGER_TRADE,
			SoundSource.NEUTRAL, 0.8F, a.mob.isBaby() ? 1.5F : 1.0F);
		if (a.foreign) {
			// (0.7.20) the words are lost on you, but not what they mean by them
			a.gesture = Component.translatable("language.jaymoskingdoms.gesture." + TOPICS[a.topic], switch (a.topic) {
				case BARGAIN -> new Object[] {a.goods.getCount(), a.goods.getHoverName(), asked(player, a, a.price)};
				case TOLL -> new Object[] {asked(player, a, a.price)};
				case BOUT -> new Object[] {asked(player, a, a.price)};
				default -> new Object[0];
			}).withStyle(ChatFormatting.ITALIC);
		}
		if (a.topic == GIFT) {
			ItemStack gift = new ItemStack(GIFTS.get(level.getRandom().nextInt(GIFTS.size())).get());
			if (!player.getInventory().add(gift)) {
				player.drop(gift, false, Prediction.SERVER_ONLY);
			}
			a.mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		}
		if (a.foreign) {
			player.sendOverlayMessage((asks(a.topic) ? Component.translatable("language.jaymoskingdoms.gesture.hint", a.gesture, Introductions.called(player, a.mob))
				: a.gesture.copy()).withStyle(ChatFormatting.GOLD));
		} else if (asks(a.topic)) {
			player.sendOverlayMessage(Component.translatable("talk.jaymoskingdoms.hint", Introductions.called(player, a.mob)).withStyle(ChatFormatting.GOLD));
		} else {
			player.sendOverlayMessage(Component.translatable("talk.jaymoskingdoms.hint.pardon", Introductions.called(player, a.mob)).withStyle(ChatFormatting.GRAY));
		}
		if (asks(a.topic) && a.topic != QUEST_OFFER && a.topic != QUEST_CHECK) {
			// (Andy 2026-12-10, a guard's bout: the hail wheel only had "Is that so? Go on.", and the talk was over) the question is
			// put to you as they ask it, a hail (AskHails): its answers are on the wheel's Reply ring at once, and a right click
			// opens the talk box on it. It used to wait for a right click to reach the server, which the wheel (up on them) takes.
			ask(player, a);
		}
	}

	/** The player right-clicked them: the answers (and, until they've said it, "tell me more"). */
	private static void ask(ServerPlayer player, Approach a) {
		PARDONING.remove(player.getUUID());
		List<Option> options = new ArrayList<>(options(player, a));
		if (!a.elaborated) {
			options.add(new Option(Component.translatable("talk.jaymoskingdoms.pardon.more"), true));
		}
		if (ServerPlayNetworking.canSend(player, TalkNet.Ask.TYPE)) {
			ServerPlayNetworking.send(player, new TalkNet.Ask(a.mob.getId(), Introductions.called(player, a.mob), heard(player, a),
				options.stream().map(Option::label).toList(), options.stream().map(Option::enabled).toList()));
		}
	}

	/** What they've told you: the line, and what more they said if you asked; (0.7.20) in a foreign tongue, gibberish and what they meant. */
	private static Component heard(ServerPlayer player, Approach a) {
		if (a.foreign) {
			return Component.translatable("language.jaymoskingdoms.gist", Languages.heard(player, a.mob, a.line), a.gesture);
		}
		// (a goblin's in its broken English: Dialects.broken)
		return a.elaborated ? Component.translatable("talk.jaymoskingdoms.pardon.both", goblin(a, a.line), goblin(a, a.more)) : goblin(a, a.line);
	}

	private static Component goblin(Approach a, Component words) {
		return words != null ? Dialects.voiced(a.mob, words) : null;
	}

	// ---- (0.6.2) begging their pardon --------------------------------------------------------------------------------

	/** The "pardon?" screen: before they've repeated it, what you can ask; after, what they said, and what more you can ask. */
	private static void pardonScreen(ServerPlayer player, Approach a) {
		pardonScreen(player, a, false);
	}

	private static void pardonScreen(ServerPlayer player, Approach a, boolean repeated) {
		if (!ServerPlayNetworking.canSend(player, TalkNet.Ask.TYPE)) {
			return;
		}
		List<Button> buttons = new ArrayList<>();
		if (!repeated && !a.elaborated) {
			buttons.add(Button.PARDON);
		}
		if (!a.elaborated) {
			buttons.add(Button.MORE);
		}
		buttons.add(Button.BYE);
		Component words = repeated || a.elaborated ? heard(player, a) : Component.translatable("talk.jaymoskingdoms.pardon.prompt", Introductions.called(player, a.mob));
		List<Component> labels = buttons.stream().map(b -> (Component) Component.translatable(switch (b) {
			case PARDON -> "talk.jaymoskingdoms.pardon.again";
			case MORE -> "talk.jaymoskingdoms.pardon.more";
			case BYE -> repeated || a.elaborated ? "talk.jaymoskingdoms.pardon.thanks" : "talk.jaymoskingdoms.pardon.never_mind";
		})).toList();
		PARDONING.put(player.getUUID(), new Pardon(a, buttons));
		ServerPlayNetworking.send(player, new TalkNet.Ask(a.mob.getId(), Introductions.called(player, a.mob), words, labels,
			labels.stream().map(l -> true).toList()));
	}

	/** The player picked {@code option} on the "pardon?" screen. */
	private static void pardoned(ServerLevel level, ServerPlayer player, Pardon p, int option) {
		Approach a = p.approach();
		if (option < 0 || option >= p.buttons().size() || p.buttons().get(option) == Button.BYE || !a.mob.isAlive()
			|| a.mob.distanceTo(player) > TALK_RANGE) {
			return;
		}
		long now = level.getGameTime();
		boolean more = p.buttons().get(option) == Button.MORE;
		if (more) {
			a.elaborated = true;
		}
		tell(level, a, more ? a.more : a.line, a.color);
		level.playSound(null, a.mob.getX(), a.mob.getY(), a.mob.getZ(), a.mob instanceof Villager ? SoundEvents.VILLAGER_AMBIENT : SoundEvents.VILLAGER_TRADE,
			SoundSource.NEUTRAL, 0.8F, a.mob.isBaby() ? 1.5F : 1.0F);
		Approach active = ACTIVE.get(a.player);
		if (active != null && active != a) {
			// (someone else is already on their way over: they just say it, and you read it here)
			pardonScreen(player, a, true);
			return;
		}
		if (active == null && talking(a.mob)) {
			pardonScreen(player, a, true);
			return;
		}
		// (they stay to say it; a question you walked off on is put to you again)
		RECENT.remove(a.player);
		a.done = false;
		a.until = now + (asks(a.topic) ? ASK_TICKS : PARDON_HOLD_TICKS);
		ACTIVE.put(a.player, a);
		hold(a.mob, player);
		if (!asks(a.topic)) {
			pardonScreen(player, a, true);
		} else if (a.topic == QUEST_OFFER || a.topic == QUEST_CHECK) {
			if (more) {
				pardonScreen(player, a, true);
			} else {
				a.done = true;
				a.answered = true;
				Quests.open(player, a.mob);
			}
		} else {
			ask(player, a);
		}
	}

	private static List<Option> options(ServerPlayer player, Approach a) {
		String k = key(a) + ".answer.";
		return switch (a.topic) {
			case ACCUSE -> List.of(new Option(Component.translatable(k + "confess", asked(player, a, FINE)), canPay(player, a, FINE)),
				new Option(Component.translatable(k + "deny"), true), new Option(Component.translatable(k + "threaten"), true));
			case HALT -> {
				List<Option> halt = new java.util.ArrayList<>(List.of(new Option(Component.translatable(k + "trade"), true),
					new Option(Component.translatable(k + "work"), true), new Option(Component.translatable(k + "rude"), true)));
				if (ForgedPapers.holds(player, ForgedPapers.PASS)) {
					halt.add(new Option(Component.translatable(k + "papers"), true));
				}
				yield halt;
			}
			case QUESTION -> a.own ? OwnWord.answers(player, a.mob).stream().map(s -> new Option(OwnWord.label(player, s), true)).toList()
				: List.of(new Option(Component.translatable("talk.jaymoskingdoms.question." + a.variant + ".warm"), true),
				new Option(Component.translatable("talk.jaymoskingdoms.question." + a.variant + ".plain"), true),
				new Option(Component.translatable("talk.jaymoskingdoms.question." + a.variant + ".rude"), true));
			case HUNGRY -> List.of(new Option(Component.translatable(k + "give"), !food(player).isEmpty()), new Option(Component.translatable(k + "refuse"), true));
			case BARGAIN -> List.of(new Option(Component.translatable(k + "buy", asked(player, a, a.price)), canPay(player, a, a.price)),
				new Option(Component.translatable(k + "refuse"), true));
			case WAR -> List.of(new Option(Component.translatable(k + "stand"), true), new Option(Component.translatable(k + "refuse"), true));
			case CHILD -> List.of(new Option(Component.translatable("talk.jaymoskingdoms.child." + a.variant + ".yes"), true),
				new Option(Component.translatable("talk.jaymoskingdoms.child.answer.no"), true));
			case SEARCH -> List.of(new Option(Component.translatable(k + "allow"), true), new Option(Component.translatable(k + "refuse"), true),
				new Option(Component.translatable(k + "bribe", asked(player, a, a.price)), canPay(player, a, a.price)));
			case TOLL -> List.of(new Option(Component.translatable(k + "pay", asked(player, a, a.price)), canPay(player, a, a.price)),
				new Option(Component.translatable(k + "haggle"), canPay(player, a, 1)), new Option(Component.translatable(k + "refuse"), true));
			case BOUT -> List.of(new Option(Component.translatable(k + "accept", asked(player, a, a.price)), canPay(player, a, a.price)),
				new Option(Component.translatable(k + "decline"), true), new Option(Component.translatable(k + "insult"), true));
			case LOYALTY -> List.of(new Option(Component.translatable(k + "praise"), true), new Option(Component.translatable(k + "silent"), true),
				new Option(Component.translatable(k + "ill"), true));
			case UNMASK -> List.of(new Option(Component.translatable(k + "lift"), true), new Option(Component.translatable(k + "search"), true),
				new Option(Component.translatable(k + "refuse"), true));
			default -> List.of();
		};
	}

	private static void answer(ServerPlayer player, TalkNet.Answer answer) {
		if (Menus.answer(player, answer)) {
			// a short menu of a feature (talking people round, a night out, lessons, papers)
			return;
		}
		if (Talks.answer(player, answer)) {
			// (0.7.523) a talk that matters: their answer to your reply
			return;
		}
		if (com.jaymoskingdoms.dragons.Disguises.answer(player, answer)) {
			// (0.7.141) a villager who isn't one, questioning you
			return;
		}
		if (Careers.answer(player, answer)) {
			// (0.7.220) a talk about work
			return;
		}
		if (ZFighterFolk.answer(player, answer)) {
			// (0.7.319) a talk with one of Powers' Z Fighter characters
			return;
		}
		if (ShipTalk.answer(player, answer)) {
			// (0.7.270) a talk about work aboard ship: your berth, your lay
			return;
		}
		if (SteamAirships.answer(player, answer)) {
			// a steam town's airship captain named his price for a flight
			return;
		}
		if (TraderRafts.answer(player, answer)) {
			// the raft trader named his price for her
			return;
		}
		if (ShipRounds.answer(player, answer)) {
			// a sailing ship's skipper named the fare for her next voyage (or a smack's trip out and back)
			return;
		}
		if (Ferries.answer(player, answer)) {
			// a boatman named his price for the isles (or home), or a Tideborn hers for a chart
			return;
		}
		if (BlossomTraders.answer(player, answer)) {
			// a blossom trader's captain named his price for the crossing
			return;
		}
		if (Helmsmen.answer(player, answer)) {
			// a helmsman asked for his course
			return;
		}
		if (Skills.answer(player, answer)) {
			// (0.5.52) a court wizard's offer to unmake your skills
			return;
		}
		Pardon pardon = PARDONING.remove(player.getUUID());
		if (pardon != null && pardon.approach().mob.getId() == answer.entityId()) {
			if (player.level() instanceof ServerLevel level) {
				pardoned(level, player, pardon, answer.option());
			}
			return;
		}
		Approach a = ACTIVE.get(player.getUUID());
		if (a == null || a.mob.getId() != answer.entityId() || !a.arrived || a.done || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		if (answer.option() < 0) {
			if (Conversations.brokeOff(player, a.mob.getId())) {
				// (the screen shut because something pulled them away, not you: nothing is held against you)
				a.brokenOff = true;
				return;
			}
			// (they closed the screen without answering: it's as good as walking off)
			a.done = true;
			walkedOff(level, a, player);
			return;
		}
		List<Option> options = options(player, a);
		if (answer.option() == options.size() && !a.elaborated && a.mob.distanceTo(player) <= TALK_RANGE) {
			// (0.6.2) "tell me more": they do, and wait on your answer a while longer
			a.elaborated = true;
			a.until = Math.max(a.until, level.getGameTime() + ASK_TICKS);
			tell(level, a, a.more, a.color);
			ask(player, a);
			return;
		}
		if (answer.option() >= options.size() || !options.get(answer.option()).enabled() || a.mob.distanceTo(player) > TALK_RANGE) {
			return;
		}
		if (a.topic == ACCUSE && answer.option() == 0 && !Vows.allows(player, "fine", false)) {
			// (a pact that forbids paying it, the Ash Whisperer's: they ask again; picked again, it's broken)
			ask(player, a);
			return;
		}
		a.done = true;
		a.answered = true;
		Faction f = Factions.get(level.getServer(), a.faction);
		if (f == null) {
			return;
		}
		answered(level, a, player, f, answer.option());
	}

	private static void reply(ServerLevel level, Approach a, String key, int color, Object... args) {
		tell(level, a, Component.translatable(Rulers.her(key, Factions.get(level.getServer(), a.faction)), args), color);
		// (0.7.109) and they remember how you answered
		Recollections.replied(a.mob, level.getServer().getPlayerList().getPlayer(a.player), key, a.enemy.isEmpty() ? null : a.enemy);
	}

	/** (0.7.51) What they say in an approach is said to the one they came to: only that player sees it. */
	private static void tell(ServerLevel level, Approach a, Component words, int color) {
		Speech.tell(level, a.mob, level.getServer().getPlayerList().getPlayer(a.player), words, color);
	}

	private static void answered(ServerLevel level, Approach a, ServerPlayer player, Faction f, int option) {
		String k = key(a) + ".reply.";
		RandomSource random = level.getRandom();
		switch (a.topic) {
			case ACCUSE -> {
				if (option == 0) {
					// (0.7.490) in the town's coin first, then emeralds
					Currencies.fine(level.getServer(), player, f, FINE);
					Reputation.change(player, f, CONFESS_REP);
					clearSuspicion(player, f.id());
					reply(level, a, k + "confess", Speech.WHITE);
				} else if (option == 1) {
					float chance = BELIEVED_CHANCE + (f.member(player.getUUID()) != null ? BELIEVED_SWORN : 0.0F) + Charm.sway(a.mob, player) + Presence.talk(player);
					if (random.nextFloat() < chance) {
						Reputation.change(player, f, BELIEVED_REP);
						AttributePractice.talked(player);
						clearSuspicion(player, f.id());
						reply(level, a, k + "believed", Speech.WHITE);
					} else {
						Reputation.change(player, f, LIE_REP);
						reply(level, a, k + "liar", Speech.RED);
					}
				} else {
					Reputation.change(player, f, THREATEN_REP);
					// (a guard doesn't call for guards: RunForHelp)
					reply(level, a, k + (Downed.isGuard(a.mob) ? "threatened_guard" : "threatened"), Speech.RED);
					RunForHelp.threatened(level, a.mob, player);
				}
			}
			case HALT -> {
				if (option == 0) {
					reply(level, a, k + "trade", Speech.YELLOW);
				} else if (option == 1) {
					Component giver = giver(level, a.mob, player);
					if (giver != null) {
						reply(level, a, k + "work", Speech.YELLOW, giver);
					} else {
						reply(level, a, k + "no_work", Speech.YELLOW);
					}
				} else if (option == 3) {
					// a forged pass shown at the checkpoint ({@link ForgedPapers}): the guard answers in his own words
					ForgedPapers.show(level, player, a.mob, f);
				} else {
					Reputation.change(player, f, RUDE_GUARD_REP);
					reply(level, a, k + "rude", Speech.RED);
				}
			}
			case QUESTION -> {
				if (a.own) {
					List<String> own = OwnWord.answers(player, a.mob);
					String said = own.get(Math.clamp(option, 0, own.size() - 1));
					tell(level, a, OwnWord.told(player, a.mob, said), Speech.WHITE);
					return;
				}
				String tone = option == 0 ? "warm" : option == 1 ? "plain" : "rude";
				if (option == 0) {
					McaCompat.hearts(a.mob, player, WARM_HEARTS);
					Reputation.change(player, f, WARM_REP);
				} else if (option == 2) {
					McaCompat.hearts(a.mob, player, RUDE_HEARTS);
					Reputation.change(player, f, RUDE_REP);
				}
				String answer = "talk.jaymoskingdoms.question." + a.variant + ".reply." + tone;
				if (option == 0 && TalkAsk.put(a.mob, player, Component.translatable(answer))) {
					// (Andy's dialogue review: a letter you offer to read is handed to you)
					Recollections.replied(a.mob, player, answer, null);
				} else {
					reply(level, a, answer, option == 2 ? Speech.RED : Speech.WHITE);
				}
			}
			case HUNGRY -> {
				ItemStack food = food(player);
				if (option == 0 && !food.isEmpty()) {
					// (Andy, 2026-11-26: "they should [eat] after receiving your items") they eat it there and then
					HandedFood.eat(a.mob, food);
					food.shrink(1);
					McaCompat.hearts(a.mob, player, FED_HEARTS);
					Reputation.change(player, f, FED_REP);
					reply(level, a, k + "fed", Speech.GOLD);
				} else {
					reply(level, a, k + "refused", Speech.WHITE);
				}
			}
			case BARGAIN -> {
				if (option == 0 && canPay(player, a, a.price) && a.scam && a.mob instanceof Villager crook) {
					// (0.7.126) paid for goods that will never come
					// (0.7.498) in the town's coin, then bits
					Currencies.fine(level.getServer(), player, f, a.price);
					Crooks.scammed(level, crook, player, f.id(), a.price);
				} else if (option == 0 && canPay(player, a, a.price)) {
					Currencies.fine(level.getServer(), player, f, a.price);
					ItemStack goods = a.goods.copy();
					if (!player.getInventory().add(goods)) {
						player.drop(goods, false, Prediction.SERVER_ONLY);
					}
					McaCompat.hearts(a.mob, player, BOUGHT_HEARTS);
					level.playSound(null, a.mob.getX(), a.mob.getY(), a.mob.getZ(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 0.8F, 1.0F);
					reply(level, a, k + "sold", Speech.GOLD);
				} else {
					reply(level, a, k + "refused", Speech.WHITE);
				}
			}
			case WAR -> {
				if (option == 0) {
					if (!Wars.enemy(player, f)) {
						Reputation.change(player, f, STAND_REP);
					}
					reply(level, a, k + "stand", Speech.GOLD);
				} else {
					reply(level, a, k + "refuse", Speech.WHITE);
				}
			}
			case CHILD -> {
				if (option == 0) {
					McaCompat.hearts(a.mob, player, PLAY_HEARTS);
					reply(level, a, "talk.jaymoskingdoms.child." + a.variant + ".reply", Speech.WHITE);
					if (a.variant == CHILD_TAG && a.mob instanceof PathfinderMob child) {
						// (0.6.9) a real game: you chase, they run, then they chase you
						Tag.start(level, child, player);
					}
				} else {
					reply(level, a, "talk.jaymoskingdoms.child.reply.no", Speech.WHITE);
				}
			}
			case SEARCH, TOLL, BOUT, LOYALTY -> guardsBusiness(level, a, player, f, option);
			case UNMASK -> unmask(level, a, player, f, option);
			default -> {
			}
		}
	}

	/**
	 * (0.7.62) The player answered a paranoid king's guard who wants to see under their mask: lift it for him (the
	 * realm knows who wears the costume from now on), let him search them masked, or refuse (and be sent off).
	 */
	private static void unmask(ServerLevel level, Approach a, ServerPlayer player, Faction f, int option) {
		String k = key(a) + ".reply.";
		long now = level.getGameTime();
		if (option == 0) {
			Identities.lifted(level, player, f);
			Identities.challenged(player, f, now, true);
			boolean trouble = Reputation.get(player, f.id()) <= Reputation.HOSTILE || Theft.wanted(player, f.id());
			reply(level, a, k + (trouble ? "lift_trouble" : "lift"), trouble ? Speech.RED : Speech.WHITE, Identities.trueName(player));
			if (trouble) {
				a.mob.setTarget(player);
			}
		} else if (option == 1) {
			if (CastleCourts.elves(f) && Identities.maskKey(player) instanceof String under) {
				// (the high elves look under it too)
				Identities.link(level, player, under, f, a.mob, "lifted");
			}
			// (Andy's picks p2-p4: past a fine, a find costs the cells or banishment, by what it's worth)
			StolenGoods.Haul haul = StolenGoods.haul(player, f);
			boolean sus = suspected(player, f.id(), now);
			if (StolenGoods.confiscate(level, player, f) > 0 && StolenGoods.punish(level, player, f, a.mob, haul)) {
				clearSuspicion(player, f.id());
				Reputation.change(player, f, SEARCH_FOUND_REP);
			} else if (sus || haul.any()) {
				// (0.7.490) in the town's coin first, then emeralds
				int fine = Currencies.fine(level.getServer(), player, f, FINE);
				toTreasury(level, f, fine);
				clearSuspicion(player, f.id());
				Reputation.change(player, f, SEARCH_FOUND_REP);
				reply(level, a, k + "search_found", Speech.RED, Currencies.asked(level.getServer(), f, fine));
				Theft.arrest(player, level, f, ARREST_TICKS);
			} else {
				Reputation.change(player, f, Identities.SEARCH_CLEAN_REP);
				Identities.challenged(player, f, now, true);
				reply(level, a, k + "search_clean", Speech.YELLOW);
			}
		} else {
			Reputation.change(player, f, Identities.REFUSE_REP);
			reply(level, a, k + "refuse", Speech.RED, f.name());
			Identities.sendOff(level, player, f);
		}
	}

	// ---- (0.6.2) the guards' business, by temper -----------------------------------------------------------------------

	/**
	 * (0.7.535) A bribe offered: it breaks the offerer's commandments, and a guard of The Truth won't take it (true if he
	 * might).
	 */
	private static boolean bribe(ServerPlayer player, Approach a) {
		Commandments.act(player, "bribe");
		return !Commandments.truth(a.mob);
	}

	/** A guard's search of {@code player}'s pack, allowed (or forced, for a haul no bribe covers): what turns up, and what it costs. */
	private static void searchPack(ServerLevel level, Approach a, ServerPlayer player, Faction f, int tv, String temper, String k, long now) {
		// (0.7.535) the Ash Whisperer's tenth: a pack opened to a guard
		Commandments.act(player, "searched");
		// (Andy's picks p2-p4: past a fine, a find costs the cells or banishment, by what it's worth; marked goods are taken
		// back whether or not they were suspected)
		StolenGoods.Haul haul = StolenGoods.haul(player, f);
		boolean sus = suspected(player, f.id(), now);
		if (StolenGoods.confiscate(level, player, f) > 0 && StolenGoods.punish(level, player, f, a.mob, haul)) {
			clearSuspicion(player, f.id());
			Reputation.change(player, f, SEARCH_FOUND_REP);
		} else if (sus || haul.any()) {
			// (what was taken turns up: what carries the realm's mark goes back, with a fine)
			// (0.7.490) in the town's coin first, then emeralds
			int fine = Currencies.fine(level.getServer(), player, f, FINE);
			toTreasury(level, f, fine);
			clearSuspicion(player, f.id());
			Reputation.change(player, f, SEARCH_FOUND_REP);
			reply(level, a, k + "found." + temper, Speech.RED, Currencies.asked(level.getServer(), f, fine));
			if (fine > 0) {
				// (Andy's noble tyrant, q30) a fine paid under his law
				NobleTyrants.finePaid(player, f);
			}
			if (fine < FINE && (tv == TYRANT || tv == PARANOID)) {
				// (and they can't pay it)
				Theft.arrest(player, level, f, ARREST_TICKS);
			}
		} else {
			Reputation.change(player, f, SEARCH_CLEAN_REP[tv]);
			if (tv == TYRANT && canPay(player, a, 1)) {
				// (a fee for the trouble of searching you, a coin's worth)
				toTreasury(level, f, Currencies.fine(level.getServer(), player, f, 1));
			}
			reply(level, a, k + "clean." + temper, Speech.WHITE);
		}
	}

	/** The player answered a guard's search, toll, bout or loyalty test: what comes of it depends on the king. */
	private static void guardsBusiness(ServerLevel level, Approach a, ServerPlayer player, Faction f, int option) {
		int tv = a.variant;
		String temper = TEMPERS[tv];
		String k = key(a) + ".reply.";
		RandomSource random = level.getRandom();
		long now = level.getGameTime();
		switch (a.topic) {
			case SEARCH -> {
				if (option == 0) {
					searchPack(level, a, player, f, tv, temper, k, now);
				} else if (option == 1) {
					Reputation.change(player, f, SEARCH_REFUSE_REP[tv]);
					reply(level, a, k + "refuse." + temper, tv == TYRANT || tv == PARANOID || tv == WARLORD || tv == PURIST ? Speech.RED : Speech.WHITE);
					if (tv == TYRANT || tv == PARANOID) {
						Theft.arrest(player, level, f, ARREST_TICKS);
					} else if (tv == PURIST) {
						// (0.7.130) shoved out of his way: he'll not lower himself to more
						Purists.shoulder(level, a.mob, player);
					}
				} else if (bribe(player, a) && (tv == TYRANT || tv == REVELER || tv == PLAIN || tv == PURIST_KIN)) {
					if (StolenGoods.banishable(level, player, f)) {
						// (Andy's pick p6) a haul worth banishment: no coin covers that, and he looks anyway
						tell(level, a, Component.translatable("stolen.jaymoskingdoms.verdict.bribe_big." + random.nextInt(StolenGoods.LINES)), Speech.RED);
						searchPack(level, a, player, f, tv, temper, k, now);
					} else {
						// (a bribe they'll take: whatever you carry, they never saw it)
						// (0.7.498) in the town's coin, then bits
						Currencies.fine(level.getServer(), player, f, a.price);
						clearSuspicion(player, f.id());
						reply(level, a, k + "bribe." + temper, Speech.WHITE);
					}
				} else if (Commandments.truth(a.mob)) {
					// (0.7.535) the Truth's guard won't lie for coin, whatever his king is like
					Reputation.change(player, f, BRIBE_REFUSED_REP);
					Commandments.refuse(a.mob, player, Commandments.TONGUE);
				} else if (Sparks.rescue(player)) {
					// (a spark: he still won't take it, but he lets it pass, no harm done and no search)
					reply(level, a, k + "bribe_spark." + temper, Speech.YELLOW);
				} else {
					Reputation.change(player, f, BRIBE_REFUSED_REP);
					int line = random.nextInt(BRIBE_REFUSED_LINES);
					reply(level, a, k + "bribe." + temper + (line == 0 ? "" : "." + line), Speech.RED);
					if (tv == PARANOID) {
						Theft.arrest(player, level, f, ARREST_TICKS);
					}
				}
			}
			case TOLL -> {
				if (option == 0 && canPay(player, a, a.price)) {
					Commandments.act(player, "toll");
					Sparks.act(player, Sparks.Act.PAID_TOLL, false);
					// (0.7.490) paid in the town's coin first, then emeralds
					toTreasury(level, f, Currencies.fine(level.getServer(), player, f, a.price));
					Reputation.change(player, f, tv == REVELER ? REVELER_TOLL_REP : TOLL_PAID_REP);
					if (tv == REVELER) {
						give(player, random.nextBoolean() ? new ItemStack(Items.COOKIE, 3) : new ItemStack(Items.HONEY_BOTTLE));
					}
					reply(level, a, k + "paid." + temper, Speech.GOLD);
				} else if (option == 1) {
					if (random.nextFloat() < Math.min(0.95F, HAGGLE_CHANCE[tv] + Charm.sway(a.mob, player) + LendAHand.haggle(level, player) + Presence.talk(player))) {
						int half = Currencies.fine(level.getServer(), player, f, Math.max(1, a.price / 2));
						toTreasury(level, f, half);
						reply(level, a, k + "haggled." + temper, Speech.WHITE, Currencies.asked(level.getServer(), f, half));
						AttributePractice.talked(player);
					} else if (tv == TYRANT) {
						// (no haggling with the king's men: they take it, and a slap for asking)
						toTreasury(level, f, Currencies.fine(level.getServer(), player, f, a.price));
						slap(level, a.mob, player);
						reply(level, a, k + "haggle_failed." + temper, Speech.RED);
					} else {
						Reputation.change(player, f, HAGGLE_FAILED_REP);
						reply(level, a, k + "haggle_failed." + temper, tv == PURIST ? Speech.RED : Speech.YELLOW);
						if (tv == PURIST) {
							// (0.7.130) haggling with his betters
							Purists.shoulder(level, a.mob, player);
						}
					}
				} else {
					Reputation.change(player, f, TOLL_REFUSE_REP[tv]);
					reply(level, a, k + "refuse." + temper, tv == TYRANT || tv == PARANOID || tv == PURIST ? Speech.RED : Speech.WHITE);
					if (tv == TYRANT) {
						Theft.arrest(player, level, f, ARREST_TICKS);
					} else if (tv == PURIST) {
						Purists.shoulder(level, a.mob, player);
					}
				}
			}
			case BOUT -> {
				if (option == 0 && canPay(player, a, a.price)) {
					float chance = BOUT_BASE + player.getArmorValue() * BOUT_ARMOUR + (float)player.getAttributeValue(Attributes.ATTACK_DAMAGE) * BOUT_ATTACK;
					a.mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					level.playSound(null, a.mob.getX(), a.mob.getY(), a.mob.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.NEUTRAL, 0.8F, 1.0F);
					if (random.nextFloat() < Math.clamp(chance, BOUT_MIN, BOUT_MAX)) {
						// (0.7.498) the winnings in the town's coin
						Money.pay(player, f, Money.worth(a.price));
						Reputation.change(player, f, BOUT_WON_REP[tv]);
						reply(level, a, k + "won." + temper, Speech.GOLD, asked(player, a, a.price));
					} else {
						Currencies.fine(level.getServer(), player, f, a.price);
						slap(level, a.mob, player);
						if (tv == WARLORD) {
							// (he respects anyone who'd step up)
							Reputation.change(player, f, 1);
						}
						reply(level, a, k + "lost." + temper, Speech.WHITE, asked(player, a, a.price));
					}
				} else if (option == 1) {
					if (tv == WARLORD) {
						Reputation.change(player, f, -2);
					}
					reply(level, a, k + "decline." + temper, Speech.WHITE);
				} else {
					Reputation.change(player, f, tv == TYRANT || tv == WARLORD || tv == PARANOID || tv == PURIST ? INSULT_REP : tv == REVELER ? -1 : -3);
					// (Andy's noble tyrant, q27) an insult to his men is a wrong done him
					NobleTyrants.insulted(player, f);
					reply(level, a, k + "insult." + temper, tv == REVELER || tv == NOBLE ? Speech.WHITE : Speech.RED);
					if (tv == TYRANT || tv == WARLORD || tv == PARANOID || tv == PURIST) {
						// (he draws on you: just him, and only till one of you yields)
						a.mob.setTarget(player);
					}
				}
			}
			case LOYALTY -> {
				if (option == 0) {
					if (tv == PARANOID && random.nextFloat() >= PARANOID_BELIEVES) {
						Reputation.change(player, f, -1);
						reply(level, a, k + "praise_doubted.paranoid", Speech.YELLOW);
					} else {
						Reputation.change(player, f, PRAISE_REP[tv]);
						if (tv == REVELER) {
							give(player, new ItemStack(Items.COOKIE, 2));
						}
						reply(level, a, k + "praise." + temper, Speech.GOLD);
					}
				} else if (option == 1) {
					Reputation.change(player, f, SILENT_REP[tv]);
					reply(level, a, k + "silent." + temper, tv == PARANOID || tv == PURIST ? Speech.YELLOW : Speech.WHITE);
				} else {
					Reputation.change(player, f, ILL_REP[tv]);
					NobleTyrants.insulted(player, f);
					reply(level, a, k + "ill." + temper, tv == REVELER || tv == NOBLE ? Speech.WHITE : Speech.RED);
					if (tv == TYRANT || tv == PURIST || tv == PURIST_KIN) {
						slap(level, a.mob, player);
					}
					if (tv == TYRANT || tv == PARANOID) {
						Theft.arrest(player, level, f, ARREST_TICKS);
					}
				}
			}
			default -> {
			}
		}
	}

	private static void toTreasury(ServerLevel level, Faction f, int n) {
		if (n > 0) {
			Factions.update(level.getServer(), f.id(), x -> x.withTreasury(x.treasury() + n));
		}
	}

	private static void give(ServerPlayer player, ItemStack stack) {
		if (!player.getInventory().add(stack)) {
			player.drop(stack, false, Prediction.SERVER_ONLY);
		}
	}

	/** A guard's open hand: a little hurt (never below {@link #SLAP_SPARES}) and a push. */
	private static void slap(ServerLevel level, Mob guard, ServerPlayer player) {
		guard.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		if (player.getHealth() > SLAP_SPARES) {
			player.hurtServer(level, level.damageSources().mobAttack(guard), SLAP);
		}
		Vec3 away = player.position().subtract(guard.position()).normalize().scale(0.6);
		player.push(away.x, 0.25, away.z);
		player.syncVelocity = true;
	}

	/** They asked and the player walked off (or shut them out). */
	private static void walkedOff(ServerLevel level, Approach a, ServerPlayer player) {
		if (asks(a.topic) && !a.snubbed) {
			// (Andy 2026-12-09) what they came to ask stays open: talk to them and they ask it again
			OpenTopics.open(a.mob, player, OpenTopics.Kind.ASKED, a.line);
		}
		// (0.6.2) asked again after begging their pardon: walking off a second time costs nothing more
		Faction f = a.snubbed ? null : Factions.get(level.getServer(), a.faction);
		a.snubbed = true;
		switch (a.topic) {
			case HALT -> {
				if (f != null) {
					Reputation.change(player, f, IGNORE_GUARD_REP);
				}
				reply(level, a, "talk.jaymoskingdoms.halt.ignored", Speech.RED);
			}
			case ACCUSE -> {
				if (f != null) {
					Reputation.change(player, f, IGNORE_ACCUSER_REP);
				}
				reply(level, a, "talk.jaymoskingdoms.accuse.ignored", Speech.RED);
			}
			case QUEST_OFFER, QUEST_CHECK -> {
			}
			case UNMASK -> {
				// (0.7.62) walking off on him is refusing
				if (f != null) {
					unmask(level, a, player, f, 2);
				} else {
					reply(level, a, "talk.jaymoskingdoms.halt.ignored", Speech.RED);
				}
			}
			case SEARCH, TOLL -> {
				// (0.6.2) walking off on a search or a toll is refusing it
				if (f != null) {
					guardsBusiness(level, a, player, f, a.topic == SEARCH ? 1 : 2);
				} else {
					reply(level, a, "talk.jaymoskingdoms.halt.ignored", Speech.RED);
				}
			}
			default -> reply(level, a, a.mob.isBaby() ? "talk.jaymoskingdoms.child.ignored" : "talk.jaymoskingdoms.ignored", Speech.WHITE);
		}
	}

	/** Someone near the guard with work on offer (the gold !), to send a stranger to. */
	private static @Nullable Component giver(ServerLevel level, Mob guard, ServerPlayer player) {
		return level.getEntitiesOfClass(Villager.class, guard.getBoundingBox().inflate(WORK_SEARCH), v -> Boolean.TRUE.equals(v.getAttached(Quests.MARK)))
			.stream().min(Comparator.comparingDouble(v -> v.distanceToSqr(player))).map(Villager::getDisplayName).orElse(null);
	}

	// ---- the player's pack ---------------------------------------------------------------------------------------------

	/** (0.7.490) {@code player} carries {@code emeralds} of worth that the realm of {@code a} takes: its coin, and emeralds. */
	private static boolean canPay(ServerPlayer player, Approach a, long emeralds) {
		MinecraftServer server = player.level().getServer();
		return Currencies.canPay(server, player, Factions.get(server, a.faction), emeralds);
	}

	/** (0.7.490) {@code emeralds} of worth as the realm of {@code a} asks it, in its own coin ("6 Realm Silver"). */
	private static Component asked(ServerPlayer player, Approach a, long emeralds) {
		MinecraftServer server = player.level().getServer();
		return Currencies.asked(server, Factions.get(server, a.faction), emeralds);
	}

	/** Something the player could hand a hungry villager (the first plain food in their pack), or empty. */
	private static ItemStack food(ServerPlayer player) {
		for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
			if (!stack.isEmpty() && stack.has(DataComponents.FOOD) && !NOT_FOOD.contains(stack.getItem())) {
				return stack;
			}
		}
		return ItemStack.EMPTY;
	}

	// ---- the test command ------------------------------------------------------------------------------------------------

	/** {@code /kingdom talk [topic]} (ops): the nearest who could, comes over now (about {@code topic}, if given). */
	static LiteralArgumentBuilder<CommandSourceStack> command() {
		return Commands.literal("talk").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> force(c, -1))
			.then(Commands.argument("topic", StringArgumentType.word()).suggests((c, b) -> {
				for (String t : TOPICS) {
					b.suggest(t);
				}
				return b.buildFuture();
			}).executes(c -> {
				String name = StringArgumentType.getString(c, "topic").toLowerCase(Locale.ROOT);
				for (int t = 0; t < TOPICS.length; t++) {
					if (TOPICS[t].equals(name)) {
						return force(c, t);
					}
				}
				c.getSource().sendFailure(Component.translatable("talk.jaymoskingdoms.command.unknown", name));
				return 0;
			}));
	}

	private static int force(CommandContext<CommandSourceStack> c, int topic) throws CommandSyntaxException {
		ServerPlayer player = c.getSource().getPlayerOrException();
		if (!(player.level() instanceof ServerLevel level)) {
			return 0;
		}
		Approach old = ACTIVE.remove(player.getUUID());
		if (old != null) {
			release(old);
		}
		if (!consider(level, player, level.getGameTime(), topic, true)) {
			c.getSource().sendFailure(Component.translatable("talk.jaymoskingdoms.command.nobody"));
			return 0;
		}
		Approach a = ACTIVE.get(player.getUUID());
		c.getSource().sendSuccess(() -> Component.translatable("talk.jaymoskingdoms.command.coming", a.mob.getDisplayName(), TOPICS[a.topic])
			.withStyle(ChatFormatting.GRAY), false);
		return 1;
	}
}
