package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.world.animals.Encounters;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Paired work (Andy's pick D9, after Fable's paired quests; Andy's answer: "About 1 in 5 board jobs comes as a pair, the dark
 * half posted in the speakeasy; taking one removes the other, and the town talks about which"). In a town with a speakeasy of
 * its own ({@link Underworld}), about one board job in five ({@link #CHANCE}) is one of two that have a dark half:
 * <ul>
 * <li><b>Escort the witness</b> ({@code work.witness}, walked like any traveller: {@link Quest#TREK}) or <b>silence them</b>
 * ({@link Quest#SILENCE}): someone would rather the witness never reached the court. They lie low out of town, and are there
 * only so long ({@link #LAPSE_DAYS}).</li>
 * <li><b>Guard the grain cart</b> ({@link Quest#CART}) or <b>rob it</b> ({@link Quest#ROB}): a farming fief's levy cart
 * ({@link Caravans}) leaves when the work is taken. Ride with it and be there when it comes in, or break a cart of it open on
 * the road (or be near when one is lost).</li>
 * </ul>
 * The board half is on the town board as ever. The dark half is the fixer's ({@link Fixers}), at the back of the town's
 * speakeasy: talk to them and they offer the quiet work going while its board notice is still up. Taking either takes the
 * other down. Done, the dark half is brought back to the fixer, pays better than the board, and is no good deed
 * ({@link #MALICE}); either way the town talks about which was done ({@link Overheard#gossip}).
 */
final class PairedWork {
	// ---- tuning ----
	/** The share of a den town's board work that comes as a pair. */
	static final float CHANCE = 0.2F;
	/** The board kinds that have a dark half. */
	static final Set<String> PAIRED = Set.of("witness", "cart");
	/** What the dark halves pay for each star (an emerald's worth each): more than the board's, for the risk. */
	static final int SILENCE_PAY = 9, ROB_PAY = 8;
	/** The fixer offers at most this many at once. */
	static final int SHOWN = 2;
	/** A witness lies low this many days, then is gone (the silencing failed). */
	static final long LAPSE_DAYS = 3L;
	/** Where a witness lies low: this far out of town at least, at most. */
	static final int HIDE_NEAR = 44, HIDE_FAR = 90;
	/** A lost cart this near you counts as robbed by you; you were with the cart if you're this near when it comes in. */
	static final double ROB_NEAR = 32.0, GUARD_NEAR = 64.0;
	/** Brigands come for a guarded cart once: when you're this near it, it's this far from both ends, one check in this many. */
	static final double AMBUSH_NEAR = 24.0, AMBUSH_CLEAR = 60.0;
	static final int AMBUSH_ONE_IN = 60, AMBUSH_BASE = 2, AMBUSH_TICKS = 20 * 120;
	/** Karma: what the dark half done weighs. */
	static final float MALICE = 3.0F;
	/** How often the work is watched (ticks); the pos kept on a cart's work moves when it's this far behind. */
	static final int WATCH_TICKS = 20;
	static final double POS_LAG = 8.0;
	/** A grain cart's target: this, then the caravan's id. */
	static final String CARAVAN = "caravan:";
	/** The gossip each way: how many lines; one time in this many someone says who they think did the dark half. */
	static final int TALK_LINES = 2, SUSPECT_ONE_IN = 3;

	private PairedWork() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(PairedWork::tick);
		ServerLivingEntityEvents.AFTER_DEATH.register(PairedWork::died);
	}

	static boolean dark(Quest q) {
		return q.kind() == Quest.SILENCE || q.kind() == Quest.ROB;
	}

	private static boolean witness(Quest q) {
		return q.kind() == Quest.TREK && "witness".equals(BoardWork.kind(q.template()));
	}

	// ---- posting ------------------------------------------------------------------------------------------------------------

	/**
	 * A paired kind {@code f}'s board could post now, or null: only a town with a speakeasy of its own, only one of each up at a
	 * time; a witness only where there's another town far enough off to be bound for, a grain cart only where a farming fief
	 * sends its levy to its lord.
	 */
	static @Nullable String pick(ServerLevel level, Faction f, Set<String> up, RandomSource random) {
		MinecraftServer server = level.getServer();
		if (!f.type().isRealm() || Underworld.builtDen(server, f) == null) {
			return null;
		}
		List<String> can = new ArrayList<>();
		for (String kind : PAIRED) {
			if (up.stream().anyMatch(k -> TownNotices.is(k) && k.startsWith("town|work." + kind + "."))) {
				continue;
			}
			if (kind.equals("witness") ? boundFor(server, f) != null : fief(server, f) != null) {
				can.add(kind);
			}
		}
		return can.isEmpty() ? null : can.get(random.nextInt(can.size()));
	}

	/** The town a witness from {@code f} is bound for: the nearest far enough off for the walk, or null. */
	private static @Nullable Faction boundFor(MinecraftServer server, Faction f) {
		Faction to = Tales.nearest(server, f.seat(), f, false);
		return to != null && to.seat().distSqr(f.seat()) >= BoardWork.TREK_LEAST * BoardWork.TREK_LEAST ? to : null;
	}

	/** The farming fief whose grain cart {@code f}'s work is about: {@code f} itself, or one of its own fiefs. Null if none at peace. */
	private static @Nullable Faction fief(MinecraftServer server, Faction f) {
		if (sends(server, f)) {
			return f;
		}
		if (f.type() != FactionType.KINGDOM) {
			return null;
		}
		for (Faction each : Factions.all(server)) {
			if (each.overlord() == f.id() && sends(server, each)) {
				return each;
			}
		}
		return null;
	}

	private static boolean sends(MinecraftServer server, Faction f) {
		Faction lord = f.type() == FactionType.FIEFDOM && !f.fallen() ? Relations.overlord(server, f) : null;
		return lord != null && !lord.fallen() && Focus.of(server, f) == Focus.Kind.FARMING && Economy.atPeace(server, f) && !Economy.atWar(server, lord);
	}

	/** (BoardWork, the fixer) {@code f}'s grain cart sets out now: the caravan, or null if none can go. */
	static Caravans.@Nullable Caravan sendCart(ServerLevel level, Faction f) {
		Faction from = fief(level.getServer(), f);
		return from == null ? null : Caravans.start(level, from, true);
	}

	// ---- the fixer's quiet work ------------------------------------------------------------------------------------------------

	/** The realm whose speakeasy {@code fixer} works in, or null. */
	static @Nullable Faction denOf(ServerLevel level, Villager fixer) {
		MinecraftServer server = level.getServer();
		for (Underworld.Den d : Factions.level(server).getAttachedOrElse(Underworld.DENS, Map.of()).values()) {
			if (d.has() && d.built() && Speakeasy.room(d.hatch()).inflate(2.0).contains(fixer.position())) {
				Faction f = Factions.get(server, d.realm());
				return f == null || f.fallen() ? null : f;
			}
		}
		return null;
	}

	/** The board notices of paired work up in {@code realm}'s town, whose dark halves the fixer there has to offer. */
	static List<String> offered(ServerLevel level, Faction realm) {
		List<String> keys = new ArrayList<>();
		MinecraftServer server = level.getServer();
		for (Map.Entry<String, String> e : Bounties.pinned(level).entrySet()) {
			String key = e.getValue();
			String[] p = key.split("\\|");
			if (!TownNotices.is(key) || p.length < 4 || !PAIRED.contains(String.valueOf(BoardWork.kind(p[1]))) || keys.contains(key)) {
				continue;
			}
			BlockPos board;
			try {
				board = BlockPos.of(Long.parseLong(e.getKey()));
			} catch (NumberFormatException x) {
				continue;
			}
			Faction town = Factions.around(server, level, board, Villages.VILLAGE_RADIUS);
			if (town != null && town.id() == realm.id()) {
				keys.add(key);
			}
		}
		return keys.subList(0, Math.min(SHOWN, keys.size()));
	}

	/** How the fixer puts the dark half of the board notice {@code key}. */
	static Component pitch(String key) {
		String kind = BoardWork.kind(key.split("\\|")[1]);
		return Component.translatable("speech.jaymoskingdoms.fixer.quiet." + kind, "★".repeat(BoardWork.stars(key.split("\\|")[1])));
	}

	/**
	 * {@code player} takes the dark half of {@code key} from the fixer {@code fixer} in {@code realm}'s speakeasy: it's a quest
	 * from them, and the board notice comes down.
	 */
	static void take(ServerLevel level, ServerPlayer player, Villager fixer, Faction realm, String key) {
		if (!Bounties.pinned(level).containsValue(key)) {
			// (somebody took the board half first)
			Speech.tell(level, fixer, player, Component.translatable("speech.jaymoskingdoms.fixer.quiet.gone"), Speech.WHITE);
			return;
		}
		MinecraftServer server = level.getServer();
		RandomSource random = level.getRandom();
		String template = key.split("\\|")[1];
		String kind = BoardWork.kind(template);
		int stars = BoardWork.stars(template);
		String id = UUID.randomUUID().toString();
		Quest q;
		if ("witness".equals(kind)) {
			Faction to = boundFor(server, realm);
			if (to == null) {
				Speech.tell(level, fixer, player, Component.translatable("speech.jaymoskingdoms.fixer.quiet.gone"), Speech.WHITE);
				return;
			}
			List<String> names = random.nextBoolean() ? BoardWork.WOMEN : BoardWork.MEN;
			String name = names.get(random.nextInt(names.size()));
			BlockPos hide = Tales.wild(level, realm.seat(), HIDE_NEAR + random.nextInt(HIDE_FAR - HIDE_NEAR), random);
			long milli = Money.worth(SILENCE_PAY * stars) + random.nextInt(BoardWork.PAY_JITTER);
			q = new Quest(id, Quest.SILENCE, "work.silence." + stars, giver(fixer, realm),
				new Quest.Objective("", 1, 0, Optional.of(hide), Optional.empty(), name, to.name(), false), Economy.pay(milli, List.of(), 0, 0), 0L);
		} else {
			Caravans.Caravan c = sendCart(level, realm);
			if (c == null) {
				Speech.tell(level, fixer, player, Component.translatable("speech.jaymoskingdoms.fixer.quiet.no_cart"), Speech.WHITE);
				return;
			}
			long milli = Money.worth(ROB_PAY * stars) + random.nextInt(BoardWork.PAY_JITTER);
			q = new Quest(id, Quest.ROB, "work.rob." + stars, giver(fixer, realm),
				new Quest.Objective(CARAVAN + c.id(), 1, 0, Optional.of(c.at()), Optional.empty(), Caravans.nameOf(server, c.home()),
					Caravans.nameOf(server, c.lord()), false), Economy.pay(milli, List.of(), 0, 0), 0L);
		}
		if (!Quests.takeFromBoard(level, player, q)) {
			return;
		}
		Bounties.unpinAll(level, key);
		Speech.tell(level, fixer, player, Component.translatable("speech.jaymoskingdoms.fixer.quiet.taken." + random.nextInt(2)), Speech.GOLD);
	}

	private static Quest.Giver giver(Villager fixer, Faction realm) {
		return new Quest.Giver(fixer.getUUID(), fixer.getName().getString(), realm.id(), false, "fixer");
	}

	/** (Fixers) The dark work {@code player} has done for {@code realm}'s fixer, ready to be paid for, or null. */
	static @Nullable Quest ready(ServerPlayer player, Faction realm) {
		for (Quest q : Quests.log(player)) {
			if (dark(q) && q.giver().faction() == realm.id() && Quests.ready(player, q)) {
				return q;
			}
		}
		return null;
	}

	// ---- watching -----------------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % WATCH_TICKS != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		for (ServerPlayer player : new ArrayList<>(level.players())) {
			if (player.isSpectator() || !player.isAlive()) {
				continue;
			}
			for (Quest q : new ArrayList<>(Quests.log(player))) {
				if (q.counted()) {
					continue;
				}
				switch (q.kind()) {
					case Quest.SILENCE -> lyingLow(level, player, q);
					case Quest.CART, Quest.ROB -> onTheRoad(level, player, q);
					default -> {
					}
				}
			}
		}
	}

	/** A witness to silence: there when you come near, gone after {@link #LAPSE_DAYS}. */
	private static void lyingLow(ServerLevel level, ServerPlayer player, Quest q) {
		if (level.getGameTime() - q.givenAt() > LAPSE_DAYS * 24000L) {
			failDark(level, player, q, "witness_gone");
			return;
		}
		Quest.Objective o = q.objective();
		BlockPos at = o.pos().orElse(null);
		if (o.spawned() || at == null || player.distanceToSqr(Vec3.atCenterOf(at)) > QuestJobs.SET_OUT * QuestJobs.SET_OUT
			|| !level.isPositionEntityTicking(at)) {
			return;
		}
		BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
		Villager w = McaCompat.talePerson(level, Vec3.atBottomCenterOf(ground), null, BoardWork.WOMEN.contains(o.otherName()), o.otherName(), false);
		if (w == null) {
			return;
		}
		w.setPersistenceRequired();
		w.setCustomName(Component.literal(o.otherName()));
		TaleCast.adopt(w, "work:" + q.id(), "witness");
		QuestJobs.save(player, q.withSpawned(Optional.of(w.getUUID())));
	}

	private static int caravanOf(Quest q) {
		String t = q.objective().target();
		try {
			return t.startsWith(CARAVAN) ? Integer.parseInt(t.substring(CARAVAN.length())) : -1;
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	/** A grain cart guarded or hunted: where it is now, brigands once on the way, and gone if the caravan is. */
	private static void onTheRoad(ServerLevel level, ServerPlayer player, Quest q) {
		MinecraftServer server = level.getServer();
		Caravans.Caravan c = Caravans.get(server, caravanOf(q));
		if (c == null || c.back()) {
			// (broken up on the road, or come in and turned for home without us hearing)
			if (q.kind() == Quest.CART) {
				QuestJobs.fail(level, player, q, "cart_lost");
			} else {
				failDark(level, player, q, "cart_through");
			}
			return;
		}
		Quest.Objective o = q.objective();
		if (o.pos().map(p -> p.distSqr(c.at()) > POS_LAG * POS_LAG).orElse(true)) {
			q = q.withObjective(new Quest.Objective(o.target(), o.count(), o.progress(), Optional.of(c.at()), o.other(), o.otherName(), o.place(), o.spawned()));
			QuestJobs.save(player, q);
			o = q.objective();
		}
		if (q.kind() != Quest.CART || o.spawned()) {
			return;
		}
		Faction home = Factions.get(server, c.home()), lord = Factions.get(server, c.lord());
		if (home == null || lord == null) {
			return;
		}
		Vec3 cart = Vec3.atCenterOf(c.at());
		if (player.position().distanceTo(cart) <= AMBUSH_NEAR && Math.sqrt(c.at().distSqr(home.seat())) > AMBUSH_CLEAR
			&& Math.sqrt(c.at().distSqr(lord.seat())) > AMBUSH_CLEAR && level.getRandom().nextInt(AMBUSH_ONE_IN) == 0) {
			// (brigands who knew which cart to watch for)
			BoardScenes.treeAcross(level, player);
			List<Mob> band = Encounters.send(level, player, EntityTypes.PILLAGER, AMBUSH_BASE + BoardWork.stars(q.template()), AMBUSH_TICKS);
			BoardScenes.voice(level, band);
			QuestJobs.save(player, q.withSpawned(Optional.empty()));
		}
	}

	// ---- the hooks -------------------------------------------------------------------------------------------------------------------

	/** (Caravans) {@code c} has come in at its lord's town: the guard who rode with it has done their work, the robber has missed it. */
	static void arrived(ServerLevel level, Caravans.Caravan c) {
		for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
			for (Quest q : new ArrayList<>(Quests.log(player))) {
				if (q.counted() || caravanOf(q) != c.id()) {
					continue;
				}
				if (q.kind() == Quest.CART) {
					if (player.level() == level && player.position().distanceTo(Vec3.atCenterOf(c.at())) <= GUARD_NEAR) {
						finish(level, player, q);
					} else {
						QuestJobs.fail(level, player, q, "cart_absent");
					}
				} else if (q.kind() == Quest.ROB) {
					failDark(level, player, q, "cart_through");
				}
			}
		}
	}

	/** (Caravans) {@code by} broke a cart of caravan {@code id} open. */
	static void robbed(ServerLevel level, int id, ServerPlayer by) {
		for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
			for (Quest q : new ArrayList<>(Quests.log(player))) {
				if (q.counted() || caravanOf(q) != id) {
					continue;
				}
				if (q.kind() == Quest.CART) {
					QuestJobs.fail(level, player, q, "cart_robbed");
				} else if (q.kind() == Quest.ROB && player == by) {
					finish(level, player, q);
				}
			}
		}
	}

	/** (Caravans) A cart of caravan {@code id} was lost at {@code at} (its horse or carter killed): robbed, as far as the work goes. */
	static void cartLost(ServerLevel level, int id, BlockPos at) {
		for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
			for (Quest q : new ArrayList<>(Quests.log(player))) {
				if (q.counted() || caravanOf(q) != id) {
					continue;
				}
				if (q.kind() == Quest.CART) {
					QuestJobs.fail(level, player, q, "cart_robbed");
				} else if (q.kind() == Quest.ROB && player.level() == level && player.position().distanceTo(Vec3.atCenterOf(at)) <= ROB_NEAR) {
					finish(level, player, q);
				}
			}
		}
	}

	/** A witness to be silenced has died, by anyone's hand. */
	private static void died(LivingEntity entity, DamageSource source) {
		if (!(entity.level() instanceof ServerLevel level)) {
			return;
		}
		UUID id = entity.getUUID();
		for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
			for (Quest q : new ArrayList<>(Quests.log(player))) {
				if (q.kind() == Quest.SILENCE && !q.counted() && q.objective().other().map(id::equals).orElse(false)) {
					finish(level, player, q);
				}
			}
		}
	}

	private static void finish(ServerLevel level, ServerPlayer player, Quest q) {
		Quest next = QuestJobs.progress(q, q.objective().count());
		QuestJobs.save(player, next);
		QuestJobs.done(level, player, next);
	}

	/** Dark work that can't be done any more: no word to the town of it, only the job gone from the log. */
	private static void failDark(ServerLevel level, ServerPlayer player, Quest q, String why) {
		Component said = Component.translatable("work.jaymoskingdoms.failed." + why);
		player.sendOverlayMessage(said.copy().withStyle(ChatFormatting.RED));
		QuestJobs.over(level, player, q);
		Quests.drop(player, q.id());
		QuestPast.add(player, Quests.title(q), QuestPast.FAILED, said);
		Quests.sync(player, true);
	}

	/** (QuestJobs.over) Work over: a witness left lying low goes their own way. */
	static void over(ServerLevel level, Quest q) {
		if (q.kind() == Quest.SILENCE) {
			if (q.objective().other().isPresent() && level.getEntity(q.objective().other().get()) instanceof Villager w && w.isAlive() && !q.counted()) {
				w.discard();
			}
			TaleCast.ended(level, "work:" + q.id());
		}
	}

	// ---- the town talks ---------------------------------------------------------------------------------------------------------------

	/**
	 * (Quests.complete) Paired work handed in: the town of {@code f} talks about which half was done. The board half names who
	 * did it; the dark half only now and then names who folk think did it.
	 */
	static void handedIn(ServerLevel level, ServerPlayer player, Faction f, Quest q) {
		String kind = witness(q) ? "witness" : switch (q.kind()) {
			case Quest.CART -> "cart";
			case Quest.SILENCE -> "silence";
			case Quest.ROB -> "rob";
			default -> null;
		};
		if (kind == null) {
			return;
		}
		Component who = Post.nameOf(player);
		String other = q.objective().otherName(), place = q.objective().place();
		List<Component> said = new ArrayList<>();
		for (int i = 0; i < TALK_LINES; i++) {
			said.add(Component.translatable("gossip.jaymoskingdoms.paired." + kind + "." + i, who, other, place));
		}
		if (dark(q) && level.getRandom().nextInt(SUSPECT_ONE_IN) == 0) {
			said.add(Component.translatable("gossip.jaymoskingdoms.paired." + kind + ".suspect", who, other, place));
		}
		Overheard.gossip(level.getServer(), f.id(), said);
		level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.6F, 0.8F);
	}
}
