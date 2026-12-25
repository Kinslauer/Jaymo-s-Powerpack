package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * Andy's picks k1 to k11 (2026-12-16, asked "Is there a quest that starts from a branching talk to kill someone?", then "I
 * want both"): hits, asked for in talk.
 * <ul>
 * <li><b>Who asks</b> (k1, k2): someone with a real grievance ({@link #wantOf}): a neighbour they hate ({@link Neighbours}),
 * a crook who robbed or beat them ({@link #wronged}), a named killer of their kin ({@link #died}), the crier who cried their
 * kin's sentence ({@link CrierGrudges}), someone in the rival town of a feud ({@link TownTroubles}), or whoever paid for the
 * death of their kin ({@link #aftermath}). Only the spiteful, hotheaded, greedy and proud ask for a death, and wronged kin
 * unless they're kind, cheerful, timid or devout; the timid ask for a beating at most, and the kind just want it heard.</li>
 * <li><b>How it comes up</b> (k3): first a hint, as a hail now and then or when you talk with them; ask what they mean, and
 * if they trust you enough they take you somewhere quiet ({@link PrivateWords}) and say it plainly.</li>
 * <li><b>Your answers</b> (k4): take it (a death, a beating or a lure), haggle, talk them out of it (their hate cools), or
 * refuse. Either way you know now: warn the target when you next talk with them, or hail the one who asked and call a guard
 * on them ({@link Hails.Act#REPORT_PLOT}): they're taken for plotting, if the guard believes you.</li>
 * <li><b>The target</b> (k5, k8): a real person. Killing them, or downing and finishing them, counts; seen, it's murder
 * like any other ({@link Justice}); unseen, the town just finds a body. Either way it darkens you (malice here, blood from
 * {@link Justice}). Talk with them first and they may sense it: they plead, pay you more to let them go (and hand you
 * something of theirs to lie with), say the one who asked is lying (press the asker to find out), go to the guard
 * themselves, or run for good.</li>
 * <li><b>Proof and pay</b> (k6, k7): half up front, half on proof: a keepsake off the body (or their head, Jaymo's Powers),
 * or the word of a death that was seen. A keepsake can be lied with; a head can't. A greedy one may stiff you: make them pay
 * up, or let it go.</li>
 * <li><b>After</b> (k9): the town mourns. Kin may learn who did it, and a blade comes for you ({@link Assassins#laidOn}), or
 * who paid, and want them dead: the next hit.</li>
 * <li><b>Rare</b> (k10): a death is asked for at most once a week in a town, and never by someone you've only just met.</li>
 * <li><b>The old grudges</b> (k11): a hater's grudge ({@link Grudges#brew}) comes up this way now, and offers a beating, a
 * lure or (in the right temper) a death.</li>
 * </ul>
 */
public final class Hits {
	public static final String KIND = "hit";
	static final String KEY = "talk_thread.jaymoskingdoms.hit.";
	/** A hit's quest: a {@link Quest#GRUDGE} with this objective target. */
	static final String HIT = "hit";
	static final int LINES = 3;
	/** Weightier than life talks ({@link LifeTalks#LOST_WEIGHT}). */
	static final int WEIGHT = 35;
	/** Trust they need in you: to hint, to say it plainly (the greedy trust coin, the suspicious no one). */
	static final int HINT_TRUST = 5, ASK_TRUST = 15, GREEDY_ASK_TRUST = 8, SUSPICIOUS_ASK_TRUST = 25;
	/** Days between hints from one asker to one player; between deaths asked for in one town; a grievance's life. */
	static final long HINT_EVERY_DAYS = 3, KILL_EVERY_DAYS = 7, WANT_DAYS = 14;
	/** A hint hails you of itself: looked for this often (ticks), this near (blocks), at this chance. */
	static final int LOOK_EVERY = 20 * 30;
	static final double LOOK_RANGE = 10.0;
	static final float HINT_HAIL = 0.05F;
	/** A death's price (an emerald's worth each), haggled up by this much. */
	static final int KILL_PRICE = 12, KILL_MORE = 9;
	static final float HAGGLE_UP = 1.25F;
	/** Chances: a greedy asker stiffs you; a target senses it (a suspicious one more); talking an asker round. */
	/** Respect that makes a stiffing asker pay up when told to. */
	static final int PAY_UP_RESPECT = 20;
	static final float STIFF_CHANCE = 0.35F, SENSE_CHANCE = 0.4F, SENSE_SUSPICIOUS = 0.75F, TALK_OUT = 0.3F;
	/** How much darker a paid death makes you. */
	static final float MALICE = 4.0F;
	/** Seen within this (blocks); mourned within this. */
	static final double WITNESS_RANGE = 20.0, MOURN_RANGE = 24.0;
	/** Kin learn who did it (seen, unseen), and who paid. */
	static final float LEARN_DOER_SEEN = 0.6F, LEARN_DOER = 0.15F, LEARN_PAYER = 0.25F;
	static final int MOST_WANTS = 4;
	/** On a keepsake off a body: whose; on a severed head (Jaymo's Powers): whose. */
	static final String KEEPSAKE_OF = "jk_keepsake_of", HEAD_OF = "head_of";
	/** Running for good: walking off for at most this long (ticks), gone once no one is this near (blocks). */
	static final int FLEE_TICKS = 20 * 120;
	static final double FLEE_UNSEEN = 32.0;

	/** Why someone wants someone dead. */
	static final String NEIGHBOUR = "neighbour", ROBBED = "robbed", KIN_KILLED = "kin_killed", SENTENCED = "sentenced", FEUD = "feud",
		VENGEANCE = "vengeance";
	/** The weightiest first. */
	static final List<String> REASONS = List.of(VENGEANCE, KIN_KILLED, SENTENCED, ROBBED, NEIGHBOUR, FEUD);
	static final String KILL = "kill", BEAT = "beat", LURE = "lure";

	/** On a villager: their grievances, each "reason\ttarget uuid\ttarget name\textra\tday". Saved. */
	static final AttachmentType<List<String>> WANTS = AttachmentRegistry.create(JaymosKingdoms.id("hit_wants"),
		builder -> builder.persistent(Codec.STRING.listOf()));
	/** On the Overworld: town id → the day a death was last asked for there. Saved. */
	static final AttachmentType<Map<String, Long>> KILLS = AttachmentRegistry.create(JaymosKingdoms.id("hit_kills"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	/** A grievance: against {@code target} (null: anyone of town {@code town}), {@code name}, and what it's about ({@code extra}). */
	record Want(String reason, @Nullable UUID target, String name, String extra, int town) {
	}

	/** A hit you know of: asked of you, taken or not. */
	static final class Plot {
		final UUID hirer;
		final String hirerName;
		final @Nullable UUID target;
		final String targetName;
		final String reason;
		final int faction;
		/** Whether what the target says against the asker is true (k8). */
		final boolean claimTrue;
		@Nullable String quest;
		boolean warned, pressed;
		/** The day the target last had the chance to hear it from you (once a day). */
		long raised = -1L;

		Plot(UUID hirer, String hirerName, @Nullable UUID target, String targetName, String reason, int faction, @Nullable String quest) {
			this.hirer = hirer;
			this.hirerName = hirerName;
			this.target = target;
			this.targetName = targetName;
			this.reason = reason;
			this.faction = faction;
			this.quest = quest;
			int roll = Math.floorMod(hirer.hashCode() * 31 + (target == null ? 0 : target.hashCode()), 100);
			this.claimTrue = roll < switch (reason) {
				case SENTENCED -> 100;
				case FEUD -> 70;
				case ROBBED -> 20;
				case KIN_KILLED -> 10;
				default -> 50;
			};
		}
	}

	/** Player → the hits they know of. */
	private static final Map<UUID, List<Plot>> PLOTS = new HashMap<>();
	/** Targets running for good → until when they walk. */
	private static final Map<UUID, Long> FLEEING = new HashMap<>();
	/** Targets gone for good (fled), so no grievance waits on them. */
	private static final Set<UUID> GONE = new HashSet<>();
	/** Hits whose stiffing is settled: handed in for pay without another try. */
	private static final Set<String> SETTLED = new HashSet<>();

	private Hits() {
	}

	static void register() {
		TalkThreads.script(KIND, new Script());
		ServerLivingEntityEvents.AFTER_DEATH.register(Hits::died);
		ServerTickEvents.END_SERVER_TICK.register(Hits::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			PLOTS.clear();
			FLEEING.clear();
			GONE.clear();
			SETTLED.clear();
		});
	}

	// ---- grievances -----------------------------------------------------------------------------------------------------

	/** {@code v} has a grievance against {@code target}: kept a while ({@link #WANT_DAYS}). */
	static void want(Villager v, String reason, LivingEntity target, String extra) {
		if (v == target || v.isBaby() || !(v.level() instanceof ServerLevel level)) {
			return;
		}
		long today = Deeds.today(level.getServer());
		List<String> list = new ArrayList<>(v.getAttachedOrElse(WANTS, List.of()));
		String id = target.getStringUUID();
		list.removeIf(s -> s.split("\t", -1).length < 5 || s.split("\t", -1)[1].equals(id));
		list.add(0, String.join("\t", reason, id, CharacterNames.nameOf(target).getString(), extra.replace('\t', ' '), Long.toString(today)));
		while (list.size() > MOST_WANTS) {
			list.removeLast();
		}
		v.setAttached(WANTS, List.copyOf(list));
	}

	/** (From {@link Crooks} and {@link Outcry}) {@code crook} robbed or beat {@code victim}: they'd see them paid back. */
	static void wronged(LivingEntity victim, LivingEntity crook) {
		if (victim instanceof Villager v) {
			want(v, ROBBED, crook, "");
		}
	}

	/** (From {@link CrierGrudges}) {@code kin} heard {@code crier} cry their kin's sentence. */
	static void sentenced(Villager kin, Villager crier) {
		want(kin, SENTENCED, crier, "");
	}

	/** (From {@link Grudges#brew}, k11) {@code hater}'s grudge against {@code enemy} has come to a head: it comes up in talk. */
	static void brewed(Villager hater, Villager enemy) {
		want(hater, NEIGHBOUR, enemy, "");
	}

	private static void forget(Villager v, @Nullable UUID target) {
		if (target == null) {
			return;
		}
		String id = target.toString();
		List<String> list = new ArrayList<>(v.getAttachedOrElse(WANTS, List.of()));
		if (list.removeIf(s -> s.split("\t", -1).length >= 2 && s.split("\t", -1)[1].equals(id))) {
			v.setAttached(WANTS, List.copyOf(list));
		}
	}

	/** {@code v}'s weightiest grievance now, or null. */
	static @Nullable Want wantOf(ServerLevel level, Villager v) {
		MinecraftServer server = level.getServer();
		long today = Deeds.today(server);
		Map<String, Want> found = new HashMap<>();
		List<Want> all = new ArrayList<>();
		for (String s : v.getAttachedOrElse(WANTS, List.of())) {
			String[] p = s.split("\t", -1);
			if (p.length < 5) {
				continue;
			}
			UUID target;
			long day;
			try {
				target = UUID.fromString(p[1]);
				day = Long.parseLong(p[4]);
			} catch (IllegalArgumentException e) {
				continue;
			}
			if (today - day > WANT_DAYS || GONE.contains(target)) {
				continue;
			}
			Entity e = level.getEntity(target);
			if (e != null && (!e.isAlive() || e instanceof Player)) {
				continue;
			}
			Want w = new Want(p[0], target, p[2], p[3], -1);
			if (found.putIfAbsent(p[1], w) == null) {
				all.add(w);
			}
		}
		// a neighbour they've come to hate, still about
		for (Map.Entry<UUID, Integer> r : v.getAttachedOrElse(Neighbours.REGARD, Map.<UUID, Integer>of()).entrySet()) {
			if (r.getValue() <= Neighbours.HATE && !found.containsKey(r.getKey().toString()) && level.getEntity(r.getKey()) instanceof Villager other
				&& other.isAlive() && !other.isBaby()) {
				Want w = new Want(NEIGHBOUR, other.getUUID(), other.getName().getString(), "", -1);
				found.put(r.getKey().toString(), w);
				all.add(w);
			}
		}
		// the rival town, in a feud
		Faction f = Quests.settlement(level, v);
		Faction rival = f == null ? null : TownTroubles.rival(server, f.id());
		if (rival != null) {
			all.add(new Want(FEUD, null, rival.name(), rival.name(), rival.id()));
		}
		Want best = null;
		for (Want w : all) {
			if (best == null || REASONS.indexOf(w.reason()) < REASONS.indexOf(best.reason())) {
				best = w;
			}
		}
		return best;
	}

	/** What {@code v} would ask done about {@code w}, by their temper (k1): a death, a beating, a lure; none to be only heard. */
	static List<String> jobs(ServerLevel level, Villager v, Want w) {
		Temperaments.Temperament t = Temperaments.of(v);
		if (t == Temperaments.Temperament.KINDHEARTED || t == Temperaments.Temperament.CHEERFUL || t == Temperaments.Temperament.DEVOUT) {
			return List.of();
		}
		boolean wronged = w.reason().equals(KIN_KILLED) || w.reason().equals(SENTENCED) || w.reason().equals(VENGEANCE);
		boolean dark = t == Temperaments.Temperament.SPITEFUL || t == Temperaments.Temperament.HOTHEADED || t == Temperaments.Temperament.GREEDY
			|| t == Temperaments.Temperament.PROUD;
		List<String> out = new ArrayList<>();
		Faction f = Quests.settlement(level, v);
		if ((dark || wronged && t != Temperaments.Temperament.TIMID) && f != null && killFree(level, f.id())) {
			out.add(KILL);
		}
		if (w.target() != null && !w.reason().equals(KIN_KILLED) && level.getEntity(w.target()) instanceof Villager other && other.isAlive()) {
			out.add(BEAT);
			if (w.reason().equals(NEIGHBOUR)) {
				out.add(LURE);
			}
		}
		return out;
	}

	private static boolean kind(Villager v) {
		Temperaments.Temperament t = Temperaments.of(v);
		return t == Temperaments.Temperament.KINDHEARTED || t == Temperaments.Temperament.CHEERFUL || t == Temperaments.Temperament.DEVOUT;
	}

	private static boolean killFree(ServerLevel level, int town) {
		Long last = level.getServer().overworld().getAttachedOrElse(KILLS, Map.<String, Long>of()).get(Integer.toString(town));
		return last == null || Deeds.today(level.getServer()) - last >= KILL_EVERY_DAYS;
	}

	private static void killTaken(ServerLevel level, int town) {
		ServerLevel overworld = level.getServer().overworld();
		Map<String, Long> m = new HashMap<>(overworld.getAttachedOrElse(KILLS, Map.<String, Long>of()));
		m.put(Integer.toString(town), Deeds.today(level.getServer()));
		overworld.setAttached(KILLS, Map.copyOf(m));
	}

	// ---- bringing it up -------------------------------------------------------------------------------------------------

	/**
	 * (From {@link SmallTalk#open}) {@code player} talks with {@code v}: one they know a hit on may sense it (k8), and one with
	 * a grievance may hint at it (k3). Started and put; whether it was.
	 */
	static boolean open(ServerPlayer player, Villager v, Consumer<Component> first) {
		if (!(v.level() instanceof ServerLevel level) || v.isBaby() || TalkThreads.of(v, player) != null) {
			return false;
		}
		Plot plot = plotOn(player, v);
		long today = Deeds.today(level.getServer());
		if (plot != null && !plot.warned && plot.raised != today) {
			plot.raised = today;
			TalkThreads.Thread t = TalkThreads.start(KIND, v, player, WEIGHT);
			if (t == null) {
				return false;
			}
			t.data.put("mode", "target");
			t.data.put("plot", plot);
			float sense = Temperaments.is(v, Temperaments.Temperament.SUSPICIOUS) ? SENSE_SUSPICIOUS : SENSE_CHANCE;
			t.data.put("sensed", plot.quest != null && v.getRandom().nextFloat() < sense);
			TalkThreads.put(t, player, first);
			return true;
		}
		Want w = hintable(level, player, v);
		if (w == null) {
			return false;
		}
		TalkThreads.Thread t = hint(player, v, w);
		if (t == null) {
			return false;
		}
		TalkThreads.put(t, player, first);
		return true;
	}

	/** {@code v}'s grievance, if they'd hint at it to {@code player} now (k3, k10). */
	private static @Nullable Want hintable(ServerLevel level, ServerPlayer player, Villager v) {
		if (v.isBaby() || Quests.matter(player, v) || Menus.askedBy(player, v) || !Introductions.knows(player, v) || Introductions.wary(player, v)
			|| Bearings.trust(v, player) < HINT_TRUST || Downed.isDowned(v) || Arrests.held(v) || Grudges.busy(v)) {
			return null;
		}
		Long last = Recollections.bearingOf(v, player).talks().get("#hit");
		if (last != null && Deeds.today(level.getServer()) - last < HINT_EVERY_DAYS) {
			return null;
		}
		Want w = wantOf(level, v);
		if (w == null || jobs(level, v, w).isEmpty() && !kind(v)) {
			// (nothing they'd ask, and not one to just talk it out: they keep it to themselves)
			return null;
		}
		return w;
	}

	private static TalkThreads.@Nullable Thread hint(ServerPlayer player, Villager v, Want w) {
		TalkThreads.Thread t = TalkThreads.start(KIND, v, player, WEIGHT);
		if (t == null) {
			return null;
		}
		t.data.put("mode", "hint");
		t.data.put("want", w);
		long today = Deeds.today(player.level().getServer());
		Recollections.bear(v, player, b -> {
			Map<String, Long> m = new HashMap<>(b.talks());
			m.put("#hit", today);
			return new Recollections.Bearing(b.trust(), b.respect(), b.warmth(), b.settled(), Map.copyOf(m), b.quarrel());
		});
		return t;
	}

	// ---- what you know --------------------------------------------------------------------------------------------------

	private static List<Plot> plots(ServerPlayer player) {
		List<Plot> list = PLOTS.computeIfAbsent(player.getUUID(), k -> new ArrayList<>());
		// (a hit you took outlives a restart in your quest log: known again from it)
		for (Quest q : Quests.log(player)) {
			if (!is(q) || q.objective().other().isEmpty() && q.objective().place().isEmpty()) {
				continue;
			}
			if (list.stream().noneMatch(p -> q.id().equals(p.quest))) {
				list.add(new Plot(q.giver().uuid(), q.giver().name(), q.objective().other().orElse(null), q.objective().otherName(), reasonOf(q),
					q.giver().faction(), q.id()));
			}
		}
		list.removeIf(p -> p.quest != null && Quests.quest(player, p.quest) == null);
		return list;
	}

	private static void know(ServerPlayer player, Plot plot) {
		List<Plot> list = plots(player);
		list.removeIf(p -> p.hirer.equals(plot.hirer) && java.util.Objects.equals(p.target, plot.target));
		list.add(plot);
	}

	/** A hit {@code player} knows of on {@code v}, or null. */
	private static @Nullable Plot plotOn(ServerPlayer player, LivingEntity v) {
		for (Plot p : plots(player)) {
			if (v.getUUID().equals(p.target)) {
				return p;
			}
		}
		return null;
	}

	/** A hit {@code player} knows {@code v} asked for, or null. */
	private static @Nullable Plot plotBy(ServerPlayer player, LivingEntity v) {
		for (Plot p : plots(player)) {
			if (v.getUUID().equals(p.hirer)) {
				return p;
			}
		}
		return null;
	}

	private static void unknow(ServerPlayer player, Plot plot) {
		plots(player).remove(plot);
	}

	// ---- the quest ------------------------------------------------------------------------------------------------------

	/** {@code q} is a hit. */
	static boolean is(Quest q) {
		return q.kind() == Quest.GRUDGE && HIT.equals(q.objective().target());
	}

	private static String reasonOf(Quest q) {
		String t = q.template();
		return t.startsWith("hit.") ? t.substring(4) : NEIGHBOUR;
	}

	/** A hit's quest from {@code v}: {@code w}'s target dead, for {@code price} (half of it paid now). */
	private static Quest make(Villager v, Faction f, Want w, int price) {
		Quest.Giver who = new Quest.Giver(v.getUUID(), v.getName().getString(), f.id(), false, QuestBoard.job(v));
		Quest.Objective o = new Quest.Objective(HIT, 1, 0, Optional.empty(), Optional.ofNullable(w.target()), w.name(),
			w.town() >= 0 ? Integer.toString(w.town()) : "", false);
		Quest.Reward r = new Quest.Reward(price - price / 2, List.of(), Optional.empty(), Optional.empty(), 0, 0, 0);
		return new Quest(UUID.randomUUID().toString(), Quest.GRUDGE, "hit." + w.reason(), who, o, r, 0L);
	}

	/** (From {@link Quests}) Done: the target dead (or gone), and the proof on you, or the word out. */
	static boolean ready(ServerPlayer player, Quest q) {
		return q.counted() && (q.objective().spawned() || proof(player, q) >= 0);
	}

	/** (From {@link Quests}) What's left of {@code q}. */
	static Component objective(Quest q) {
		Quest.Objective o = q.objective();
		if (o.progress() >= o.count()) {
			return Component.translatable("quest.jaymoskingdoms.objective.hit_proof", o.otherName(), q.giver().name());
		}
		return Component.translatable(o.other().isEmpty() ? "quest.jaymoskingdoms.objective.hit_town" : "quest.jaymoskingdoms.objective.hit", o.otherName());
	}

	/** The slot of what proves {@code q} done on {@code player}: a keepsake off the body, or the head; -1 without. */
	private static int proof(ServerPlayer player, Quest q) {
		String of = q.objective().other().map(UUID::toString).orElse("");
		if (of.isEmpty()) {
			return -1;
		}
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			ItemStack stack = player.getInventory().getItem(i);
			CustomData data = stack.get(DataComponents.CUSTOM_DATA);
			if (data != null) {
				var tag = data.copyTag();
				if (of.equals(tag.getStringOr(KEEPSAKE_OF, "")) || of.equals(tag.getStringOr(HEAD_OF, ""))) {
					return i;
				}
			}
			// (a head drawn as they looked keeps whose it is in its profile, set down as a block and taken up again too)
			var profile = stack.get(DataComponents.PROFILE);
			if (profile != null && of.equals(String.valueOf(profile.partialProfile().id()))) {
				return i;
			}
		}
		return -1;
	}

	/** (From {@link Quests#complete}) The proof is handed over. */
	static void handIn(ServerPlayer player, Quest q) {
		if (!q.objective().spawned()) {
			int slot = proof(player, q);
			if (slot >= 0) {
				player.getInventory().getItem(slot).shrink(1);
			}
		}
		SETTLED.remove(q.id());
		Plot p = null;
		for (Plot each : plots(player)) {
			if (q.id().equals(each.quest)) {
				p = each;
			}
		}
		if (p != null) {
			unknow(player, p);
		}
		if (player.level() instanceof ServerLevel level && level.getEntity(q.giver().uuid()) instanceof Villager hirer) {
			q.objective().other().ifPresent(t -> forget(hirer, t));
		}
	}

	/** What the asker says, paying: for a death, or for one who ran for good. */
	static Component paidLine(LivingEntity giver, Quest q) {
		return Component.translatable(KEY + (q.objective().spawned() && q.objective().pos().isEmpty() && fled(q) ? "paid_fled." : "paid.")
			+ giver.getRandom().nextInt(LINES), q.objective().otherName());
	}

	private static boolean fled(Quest q) {
		return q.objective().other().map(GONE::contains).orElse(false);
	}

	/**
	 * (From {@link Quests#turnIn}) A greedy asker may stiff you (k7): the hit's kept, and they say they never asked you
	 * anything; you can make them pay up. True if so.
	 */
	static boolean stiffs(ServerLevel level, ServerPlayer player, LivingEntity giver, Quest q) {
		if (!is(q) || SETTLED.contains(q.id()) || !Temperaments.is(giver, Temperaments.Temperament.GREEDY)) {
			return false;
		}
		if (Math.floorMod(q.id().hashCode(), 100) >= (int)(STIFF_CHANCE * 100)) {
			return false;
		}
		if (!TalkThreads.has(giver, player, KIND)) {
			TalkThreads.Thread t = TalkThreads.start(KIND, giver, player, WEIGHT + 5);
			if (t == null) {
				return false;
			}
			t.data.put("mode", "stiff");
			t.data.put("quest", q.id());
			TalkThreads.put(t, player);
		}
		return true;
	}

	/** Kept from {@code player} for good (warned off, talked out, turned in): no pay. */
	private static void drop(ServerPlayer player, @Nullable String quest) {
		if (quest != null && Quests.quest(player, quest) != null) {
			Quests.drop(player, quest);
			Quests.sync(player, true);
		}
	}

	/** The one {@code plot} is on is gone for good: done, with the word out ({@code word}) or only what they gave you to show. */
	private static void gone(ServerPlayer player, Plot plot, boolean word) {
		Quest q = plot.quest == null ? null : Quests.quest(player, plot.quest);
		if (q == null) {
			return;
		}
		Quest.Objective o = q.objective();
		Quest next = q.withObjective(new Quest.Objective(o.target(), o.count(), o.count(), o.pos(), o.other(), o.otherName(), o.place(), word));
		Quests.put(player, next);
		if (player.level() instanceof ServerLevel level) {
			player.sendOverlayMessage(Quests.objective(level, player, next).copy().withStyle(ChatFormatting.GREEN));
		}
		Quests.sync(player, true);
	}

	// ---- deaths ---------------------------------------------------------------------------------------------------------

	private static void died(LivingEntity entity, DamageSource source) {
		if (!(entity.level() instanceof ServerLevel level)) {
			return;
		}
		Entity by = source.getEntity();
		if (entity instanceof Villager v && by instanceof LivingEntity killer && !(killer instanceof Player) && killer != v) {
			killedKin(level, v, killer);
		}
		for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
			for (Quest q : List.copyOf(Quests.log(p))) {
				if (!is(q) || q.counted() || !aimedAt(level, q, entity)) {
					continue;
				}
				if (by != p) {
					if (q.objective().other().isPresent()) {
						// (dead by other hands: nothing of yours to show for it, and what you were paid is yours)
						Quests.drop(p, q.id());
						Quests.sync(p, true);
						p.sendOverlayMessage(Component.translatable("quest.jaymoskingdoms.hit.other_hands", q.objective().otherName())
							.withStyle(ChatFormatting.GRAY));
					}
					continue;
				}
				boolean seen = witnessed(level, entity, p);
				Quest.Objective o = q.objective();
				Quest next = q.withObjective(new Quest.Objective(o.target(), o.count(), o.count(), o.pos(), Optional.of(entity.getUUID()),
					o.other().isPresent() ? o.otherName() : CharacterNames.nameOf(entity).getString(), o.place(), seen));
				Quests.put(p, next);
				p.sendOverlayMessage(Quests.objective(level, p, next).copy().withStyle(ChatFormatting.YELLOW));
				Quests.sync(p, true);
				keepsake(level, entity);
				Karma.malice(p, MALICE, "hit");
				aftermath(level, entity, p, q, seen);
			}
		}
	}

	/** {@code entity} is what {@code q} wants dead: its one target, or (a feud's) anyone grown of the rival town. */
	private static boolean aimedAt(ServerLevel level, Quest q, LivingEntity entity) {
		Quest.Objective o = q.objective();
		if (o.other().isPresent()) {
			return o.other().get().equals(entity.getUUID());
		}
		if (o.place().isEmpty() || !(entity instanceof Villager v) || v.isBaby()) {
			return false;
		}
		Faction at = Quests.settlement(level, v);
		return at != null && Integer.toString(at.id()).equals(o.place());
	}

	/** Someone saw {@code player} do it. */
	private static boolean witnessed(ServerLevel level, LivingEntity dead, ServerPlayer player) {
		return !level.getEntitiesOfClass(LivingEntity.class, dead.getBoundingBox().inflate(WITNESS_RANGE),
			e -> e != dead && e.isAlive() && !(e instanceof Player) && Temperaments.humanoid(e) && !e.isSleeping() && !Downed.isDowned(e)
				&& e.hasLineOfSight(player)).isEmpty();
	}

	/** Something of theirs, by the body: proof for the one who asked (and the thing to lie with, from one who ran). */
	private static void keepsake(ServerLevel level, LivingEntity who) {
		ItemEntity item = new ItemEntity(level, who.getX(), who.getY() + 0.3, who.getZ(), keepsakeOf(who));
		item.setDefaultPickUpDelay();
		level.addFreshEntity(item);
	}

	static ItemStack keepsakeOf(LivingEntity who) {
		int i = Math.floorMod(who.getUUID().hashCode(), LifeTalks.THINGS.length);
		ItemStack stack = new ItemStack(LifeTalks.LOOKS[i]);
		stack.set(DataComponents.CUSTOM_NAME, Component.translatable(LifeTalks.KEY + "lost.thing." + LifeTalks.THINGS[i], CharacterNames.nameOf(who).getString()));
		String id = who.getStringUUID();
		CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putString(KEEPSAKE_OF, id));
		return stack;
	}

	/** (k9) The town mourns; kin may learn who did it, or who paid. */
	private static void aftermath(ServerLevel level, LivingEntity dead, ServerPlayer player, Quest q, boolean seen) {
		RandomSource random = level.getRandom();
		int said = 0;
		for (Villager v : level.getEntitiesOfClass(Villager.class, dead.getBoundingBox().inflate(MOURN_RANGE), v -> v != dead && v.isAlive()
			&& !v.isBaby() && !v.isSleeping() && !v.getUUID().equals(q.giver().uuid()))) {
			Speech.say(level, v, Component.translatable(KEY + "mourn." + random.nextInt(4), CharacterNames.nameOf(dead).getString()), Speech.WHITE, 16.0);
			if (++said >= 2) {
				break;
			}
		}
		boolean doer = false;
		for (String[] kin : McaCompat.family(dead)) {
			UUID id;
			try {
				id = UUID.fromString(kin[0]);
			} catch (IllegalArgumentException e) {
				continue;
			}
			if (!(level.getEntity(id) instanceof Villager k) || !k.isAlive() || k.isBaby()) {
				continue;
			}
			if (!doer && random.nextFloat() < (seen ? LEARN_DOER_SEEN : LEARN_DOER)) {
				doer = true;
				Assassins.laidOn(player, VENGEANCE);
			}
			if (random.nextFloat() < LEARN_PAYER && level.getEntity(q.giver().uuid()) instanceof Villager hirer && hirer.isAlive()) {
				want(k, VENGEANCE, hirer, CharacterNames.nameOf(dead).getString());
			}
		}
	}

	/** {@code killer} (a named one: a captain, a villager) killed {@code dead}: their kin want them dead. */
	private static void killedKin(ServerLevel level, Villager dead, LivingEntity killer) {
		if (!(killer.hasCustomName() || killer instanceof Villager) || Downed.isGuard(killer) || Crooks.isCriminal(dead)) {
			return;
		}
		for (String[] kin : McaCompat.family(dead)) {
			try {
				if (level.getEntity(UUID.fromString(kin[0])) instanceof Villager k && k.isAlive() && k != killer) {
					want(k, KIN_KILLED, killer, dead.getName().getString());
				}
			} catch (IllegalArgumentException ignored) {
				// (not a villager's id)
			}
		}
	}

	// ---- running for good -----------------------------------------------------------------------------------------------

	private static void flee(ServerLevel level, Villager v) {
		FLEEING.put(v.getUUID(), level.getGameTime() + FLEE_TICKS);
		GONE.add(v.getUUID());
		Frights.scare(level, v, v.position());
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		if (!FLEEING.isEmpty() && server.getTickCount() % 20 == 0) {
			long now = level.getGameTime();
			for (Iterator<Map.Entry<UUID, Long>> it = FLEEING.entrySet().iterator(); it.hasNext();) {
				Map.Entry<UUID, Long> e = it.next();
				if (!(level.getEntity(e.getKey()) instanceof Villager v) || !v.isAlive()) {
					it.remove();
					continue;
				}
				if (level.getNearestPlayer(v, FLEE_UNSEEN) == null || now > e.getValue()) {
					// (out of sight on the road: gone for good)
					it.remove();
					Crooks.vanish(v);
					v.discard();
					continue;
				}
				Faction f = Quests.settlement(level, v);
				BlockPos from = f == null ? v.blockPosition() : f.seat();
				double dx = v.getX() - from.getX(), dz = v.getZ() - from.getZ();
				double len = Math.max(1.0, Math.sqrt(dx * dx + dz * dz));
				BlockPos to = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
					BlockPos.containing(v.getX() + dx / len * 24.0, v.getY(), v.getZ() + dz / len * 24.0));
				BehaviorUtils.setWalkAndLookTargetMemories(v, to, 0.7F, 2);
			}
		}
		if (server.getTickCount() % LOOK_EVERY != 0) {
			return;
		}
		// (k3) a hint hails you of itself now and then, from someone you know with a grievance
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isSpectator() || !player.isAlive() || player.level() != level || player.getRandom().nextFloat() >= HINT_HAIL) {
				continue;
			}
			for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(LOOK_RANGE), v -> v.isAlive() && !v.isBaby()
				&& !v.isSleeping() && TalkThreads.of(v, player) == null && Recollections.rememberer(v) && Languages.understands(player, v))) {
				Want w = hintable(level, player, v);
				if (w != null && hint(player, v, w) != null) {
					break;
				}
			}
		}
	}

	// ---- reporting ------------------------------------------------------------------------------------------------------

	/** (From {@link Hails}) {@code player} knows {@code who} asked for a death, and a guard is near to tell. */
	static boolean reportable(ServerPlayer player, LivingEntity who) {
		if (!(player.level() instanceof ServerLevel level) || !(who instanceof Villager)) {
			return false;
		}
		Plot p = plotBy(player, who);
		return p != null && GuardSearches.guard(level, p.faction, who, GuardSearches.GUARD_RANGE) != null;
	}

	/** (From {@link Hails}) {@code player} calls a guard on {@code who} for plotting (k4): taken, if the guard believes them. */
	static void report(ServerLevel level, ServerPlayer player, Mob who) {
		Plot p = plotBy(player, who);
		Faction f = p == null ? null : Factions.get(level.getServer(), p.faction);
		PathfinderMob guard = f == null ? null : GuardSearches.guard(level, f.id(), who, GuardSearches.GUARD_RANGE);
		if (p == null || guard == null || !(who instanceof Villager hirer)) {
			return;
		}
		unknow(player, p);
		drop(player, p.quest);
		float believe = (Reputation.get(player, f.id()) > 0 ? 0.75F : 0.4F) + Bearings.trust(guard, player) / 200.0F;
		guard.getLookControl().setLookAt(player, 30.0F, 30.0F);
		if (level.getRandom().nextFloat() < believe && Arrests.arrest(level, hirer, f, "plotting")) {
			Speech.sayTo(level, guard, player, line(guard, "report.believed"), Speech.WHITE);
			Speech.say(level, hirer, line(hirer, "report.caught"), Speech.RED, 16.0);
			Karma.light(player, Karma.QUEST, "reported_plot");
			if (p.target != null) {
				forget(hirer, p.target);
			}
		} else {
			Speech.sayTo(level, guard, player, line(guard, "report.doubted"), Speech.WHITE);
			Bearings.move(hirer, player, -5, 0, -5);
		}
	}

	// ---- the talks ------------------------------------------------------------------------------------------------------

	private static Component line(LivingEntity who, String set, Object... args) {
		return Component.translatable(KEY + set + "." + who.getRandom().nextInt(LINES), args);
	}

	/** One of theirs to {@code player}: their name for you first, then {@code more}. */
	private static Component line(TalkThreads.Thread t, ServerPlayer player, String set, Object... more) {
		Object[] args = new Object[more.length + 1];
		args[0] = Recollections.nameTo(player, t.who);
		System.arraycopy(more, 0, args, 1, more.length);
		return Component.translatable(KEY + set + "." + t.who.getRandom().nextInt(LINES), args);
	}

	private static TalkThreads.Answer answer(String key, Consumer<TalkThreads.Thread> then, Object... args) {
		return TalkThreads.Answer.of(KEY + "a." + key, then, args);
	}

	private static final class Script implements TalkThreads.Script {
		@Override
		public TalkThreads.@Nullable Step step(TalkThreads.Thread t, ServerPlayer player) {
			if (!(t.who instanceof Villager v) || !(v.level() instanceof ServerLevel level)) {
				return null;
			}
			String mode = t.get("mode");
			if (mode == null) {
				return null;
			}
			return switch (mode) {
				case "hint" -> asker(t, player, level, v);
				case "target" -> target(t, player, level, v);
				case "stiff" -> stiff(t, player, level, v);
				case "press" -> press(t, player, v);
				default -> null;
			};
		}

		@Override
		public boolean coldWhenWalked(TalkThreads.Thread t) {
			// (a hint walked off on is let lie; a stiffing or a press is yours to walk from)
			return false;
		}
	}

	// ---- the one asking -------------------------------------------------------------------------------------------------

	private static TalkThreads.@Nullable Step asker(TalkThreads.Thread t, ServerPlayer player, ServerLevel level, Villager v) {
		Want w = t.get("want");
		if (w == null) {
			return null;
		}
		String r = w.reason();
		return switch (t.step) {
			case "start" -> TalkThreads.Step.of(line(t, player, "hint." + r, w.name(), w.extra()),
				answer("dig", x -> dig(x, player, level, v, w)),
				answer("leave", x -> x.end(line(x, player, "leave"))));
			case "heard" -> TalkThreads.Step.of(line(t, player, "heard." + r, w.name(), w.extra()),
				answer("comfort", x -> {
					Bearings.move(v, player, 1, 0, 3);
					McaCompat.hearts(v, player, 1);
					cool(level, v, w);
					x.end(line(x, player, "comforted"));
				}),
				answer("harden", x -> x.end(line(x, player, "hardened"))));
			case "ask" -> ask(t, player, level, v, w);
			case "how" -> {
				List<String> jobs = t.get("jobs");
				List<TalkThreads.Answer> answers = new ArrayList<>();
				for (String job : jobs == null ? List.<String>of() : jobs) {
					answers.add(answer(job, x -> take(x, player, level, v, w, job)));
				}
				yield new TalkThreads.Step(line(t, player, "how", w.name()), List.of(), answers);
			}
			default -> null;
		};
	}

	/** (k3) What do they mean? Said plainly, somewhere quiet, if they trust you enough; else let drop. */
	private static void dig(TalkThreads.Thread t, ServerPlayer player, ServerLevel level, Villager v, Want w) {
		int need = Temperaments.is(v, Temperaments.Temperament.GREEDY) ? GREEDY_ASK_TRUST
			: Temperaments.is(v, Temperaments.Temperament.SUSPICIOUS) ? SUSPICIOUS_ASK_TRUST : ASK_TRUST;
		if (Bearings.trust(v, player) < need) {
			t.end(line(t, player, "shy"));
			return;
		}
		if (kind(v)) {
			t.go("heard");
			return;
		}
		List<String> jobs = jobs(level, v, w);
		if (jobs.isEmpty()) {
			t.end(line(t, player, "shy"));
			return;
		}
		t.data.put("jobs", jobs);
		t.data.put("price", KILL_PRICE + v.getRandom().nextInt(KILL_MORE));
		Component aside = line(t, player, "aside");
		if (PrivateWords.begin(player, v, PrivateWords.Why.ERRAND, p -> {
			t.data.put("aside", true);
			TalkThreads.put(t, p);
		})) {
			t.await("ask", aside, () -> t.is("aside"));
		} else {
			t.go("ask", line(t, player, "low"));
		}
	}

	/** (k4) Said plainly: take it, haggle, talk them out of it, or no. */
	private static TalkThreads.Step ask(TalkThreads.Thread t, ServerPlayer player, ServerLevel level, Villager v, Want w) {
		List<String> jobs = t.get("jobs");
		if (jobs == null) {
			jobs = jobs(level, v, w);
		}
		List<String> js = jobs;
		List<TalkThreads.Answer> answers = new ArrayList<>();
		answers.add(answer("take", x -> {
			if (js.size() == 1) {
				take(x, player, level, v, w, js.getFirst());
			} else {
				x.go("how");
			}
		}));
		if (js.contains(KILL) && !t.is("haggled")) {
			answers.add(answer("haggle", x -> haggle(x, player, level, v)));
		}
		if (!t.is("talked")) {
			answers.add(answer("talk_out", x -> talkOut(x, player, level, v, w)));
		}
		answers.add(answer("refuse", x -> {
			Faction f = Quests.settlement(level, v);
			know(player, new Plot(v.getUUID(), v.getName().getString(), w.target(), w.name(), w.reason(), f == null ? -1 : f.id(), null));
			Bearings.move(v, player, 0, 0, -1);
			x.end(line(x, player, "refused", w.name()));
		}));
		String set = js.contains(KILL) ? "ask." : "ask_beat.";
		return new TalkThreads.Step(line(t, player, set + w.reason(), w.name(), w.extra()), List.of(), answers);
	}

	private static void haggle(TalkThreads.Thread t, ServerPlayer player, ServerLevel level, Villager v) {
		t.data.put("haggled", true);
		Integer price = t.get("price");
		Faction f = Quests.settlement(level, v);
		if (price == null || Temperaments.is(v, Temperaments.Temperament.GREEDY) || Temperaments.is(v, Temperaments.Temperament.PROUD)) {
			t.go("ask", line(t, player, "haggle.no"));
			return;
		}
		int more = Math.round(price * HAGGLE_UP);
		t.data.put("price", more);
		t.go("ask", line(t, player, "haggle.yes", Money.text(f, Money.worth(more - more / 2))));
	}

	/** Talked out of it: their hate cools (k4); or they won't be. */
	private static void talkOut(TalkThreads.Thread t, ServerPlayer player, ServerLevel level, Villager v, Want w) {
		t.data.put("talked", true);
		float chance = TALK_OUT + Bearings.warmth(v, player) / 200.0F + Bearings.respect(v, player) / 200.0F;
		if (Temperaments.is(v, Temperaments.Temperament.HOTHEADED) || Temperaments.is(v, Temperaments.Temperament.SPITEFUL)
			|| w.reason().equals(KIN_KILLED) || w.reason().equals(VENGEANCE)) {
			chance -= 0.15F;
		}
		if (v.getRandom().nextFloat() >= chance) {
			t.go("ask", line(t, player, "hot"));
			return;
		}
		cool(level, v, w);
		Bearings.move(v, player, 1, 1, 1);
		t.end(line(t, player, "cooled", w.name()));
	}

	/** Their grievance against {@code w}'s target cools. */
	private static void cool(ServerLevel level, Villager v, Want w) {
		forget(v, w.target());
		if (w.target() != null && level.getEntity(w.target()) instanceof Villager other) {
			int r = Neighbours.regard(v, other);
			if (r <= Neighbours.HATE) {
				Neighbours.shift(v, other, Neighbours.DISLIKE - r);
			}
		}
	}

	/** Taken (k4, k7): a death (half paid now), a beating, or a lure. */
	private static void take(TalkThreads.Thread t, ServerPlayer player, ServerLevel level, Villager v, Want w, String job) {
		Faction f = Quests.settlement(level, v);
		if (f == null) {
			t.end(line(t, player, "leave"));
			return;
		}
		Quest q;
		if (job.equals(KILL)) {
			Integer price = t.get("price");
			q = make(v, f, w, price == null ? KILL_PRICE : price);
		} else if (w.target() != null && level.getEntity(w.target()) instanceof Villager enemy && enemy.isAlive()) {
			q = Grudges.make(level, v, enemy, f, job.equals(BEAT));
		} else {
			t.end(line(t, player, "leave"));
			return;
		}
		Quests.offerNow(level, v, q);
		Quests.acceptQuietly(level, player, v, q.id());
		if (Quests.quest(player, q.id()) == null) {
			t.end(line(t, player, "full"));
			return;
		}
		Bearings.move(v, player, 2, 0, 1);
		if (job.equals(KILL)) {
			know(player, new Plot(v.getUUID(), v.getName().getString(), w.target(), w.name(), w.reason(), f.id(), q.id()));
			Integer price = t.get("price");
			long now = Money.worth((price == null ? KILL_PRICE : price) / 2), rest = Money.worth(q.reward().emeralds());
			Money.pay(player, f, now);
			killTaken(level, f.id());
			forget(v, w.target());
			t.end(line(t, player, "taken.kill", Money.text(f, now), Money.text(f, rest)));
		} else {
			t.end(line(t, player, "taken." + job, w.name()));
		}
	}

	// ---- the target -----------------------------------------------------------------------------------------------------

	private static TalkThreads.@Nullable Step target(TalkThreads.Thread t, ServerPlayer player, ServerLevel level, Villager v) {
		Plot plot = t.get("plot");
		if (plot == null) {
			return null;
		}
		boolean sensed = t.is("sensed");
		return switch (t.step) {
			case "start" -> TalkThreads.Step.of(line(t, player, sensed ? "target.sense" : "target.open"),
				answer("warn", x -> react(x, player, level, v, plot), plot.hirerName),
				answer("nothing", x -> {
					if (sensed) {
						Bearings.move(v, player, -3, 0, -1);
					}
					x.end(line(x, player, sensed ? "target.wary" : "target.nothing"));
				}));
			case "plead" -> TalkThreads.Step.of(line(t, player, "target.plead"),
				answer("spare", x -> {
					unknow(player, plot);
					drop(player, plot.quest);
					McaCompat.hearts(v, player, 2);
					Bearings.move(v, player, 2, 1, 3);
					x.end(line(x, player, "target.spared"));
				}),
				answer("cold", x -> {
					x.end(line(x, player, "target.flees"));
					flee(level, v);
				}));
			case "bribe" -> {
				Integer pay = t.get("pay");
				Faction f = Quests.settlement(level, v);
				long milli = Money.worth(pay == null ? KILL_PRICE : pay);
				yield TalkThreads.Step.of(line(t, player, "target.bribe", Money.text(f, milli)),
					answer("take_bribe", x -> {
						Money.pay(player, f, milli);
						Quests.give(player, keepsakeOf(v));
						plot.warned = true;
						gone(player, plot, false);
						x.end(line(x, player, "target.bought"));
						flee(level, v);
					}),
					answer("cold", x -> {
						x.end(line(x, player, "target.flees"));
						flee(level, v);
					}));
			}
			case "lies" -> TalkThreads.Step.of(line(t, player, "target.lies." + plot.reason, plot.hirerName),
				answer("believe", x -> {
					unknow(player, plot);
					drop(player, plot.quest);
					if (plot.claimTrue) {
						Karma.light(player, Karma.QUEST, "spared_innocent");
					}
					Bearings.move(v, player, 2, 0, 2);
					x.end(line(x, player, "target.believed"));
				}),
				answer("doubt", x -> {
					x.end(line(x, player, "target.doubted", plot.hirerName));
					if (plot.quest != null && !plot.pressed && level.getEntity(plot.hirer) instanceof Villager hirer && hirer.isAlive()) {
						// (the truth's to be had from the one who asked: put it to them)
						TalkThreads.Thread press = TalkThreads.start(KIND, hirer, player, WEIGHT);
						if (press != null) {
							press.data.put("mode", "press");
							press.data.put("plot", plot);
						}
					}
				}));
			default -> null;
		};
	}

	/** (k8) Warned: what they do, by their temper. */
	private static void react(TalkThreads.Thread t, ServerPlayer player, ServerLevel level, Villager v, Plot plot) {
		plot.warned = true;
		Temperaments.Temperament temper = Temperaments.of(v);
		String how = temper == null ? "plead" : switch (temper) {
			case TIMID, GLOOMY, KINDHEARTED -> "plead";
			case GREEDY, PROUD -> "bribe";
			case SUSPICIOUS, SPITEFUL, HOTHEADED -> "lies";
			case BRAVE, DUTIFUL, DEVOUT -> "guard";
			case CHEERFUL -> "run";
		};
		if (!how.equals("guard") && temper != Temperaments.Temperament.BRAVE && v.getRandom().nextFloat() < 0.25F) {
			how = "run";
		}
		switch (how) {
			case "bribe" -> {
				Quest q = plot.quest == null ? null : Quests.quest(player, plot.quest);
				int was = q == null ? KILL_PRICE / 2 : q.reward().emeralds();
				t.data.put("pay", was * 2);
				t.go("bribe");
			}
			case "guard" -> {
				// they go to the watch about the one who asked, themselves
				unknow(player, plot);
				drop(player, plot.quest);
				Faction f = Factions.get(level.getServer(), plot.faction);
				t.end(line(t, player, "target.guard", plot.hirerName));
				if (f != null && level.getEntity(plot.hirer) instanceof Villager hirer && hirer.isAlive()) {
					Arrests.arrest(level, hirer, f, "plotting");
				}
			}
			case "run" -> {
				t.end(line(t, player, "target.run"));
				gone(player, plot, true);
				flee(level, v);
			}
			default -> t.go(how);
		}
	}

	// ---- after: stiffed, or pressing the asker ---------------------------------------------------------------------------

	private static TalkThreads.@Nullable Step stiff(TalkThreads.Thread t, ServerPlayer player, ServerLevel level, Villager v) {
		String id = t.get("quest");
		Quest q = id == null ? null : Quests.quest(player, id);
		if (q == null || !t.step.equals("start")) {
			return null;
		}
		return TalkThreads.Step.of(line(t, player, "stiff", q.objective().otherName()),
			answer("pay_up", x -> settle(x, player, level, v, q, Bearings.respect(v, player) >= PAY_UP_RESPECT || v.getRandom().nextFloat() < 0.4F)),
			answer("watch", x -> settle(x, player, level, v, q, v.getRandom().nextFloat() < 0.7F)),
			answer("let_go", x -> {
				drop(player, q.id());
				x.end(line(x, player, "stiff.dropped"));
			}));
	}

	/** Made to pay up, or not: paid, the hit handed in; else they laugh you off, and it's over. */
	private static void settle(TalkThreads.Thread t, ServerPlayer player, ServerLevel level, Villager v, Quest q, boolean pays) {
		if (!pays) {
			drop(player, q.id());
			t.end(line(t, player, "stiff.laugh"));
			return;
		}
		SETTLED.add(q.id());
		t.end(line(t, player, "stiff.paid"));
		Faction f = Quests.settlement(level, v);
		Quest now = Quests.quest(player, q.id());
		if (f != null && now != null && Quests.ready(player, now)) {
			Quests.handInHit(level, player, v, f, now);
		}
	}

	/** (k8) The target said the asker lies: put it to them, and the truth shows. */
	private static TalkThreads.@Nullable Step press(TalkThreads.Thread t, ServerPlayer player, Villager v) {
		Plot plot = t.get("plot");
		if (plot == null || !t.step.equals("start") || plot.quest == null || Quests.quest(player, plot.quest) == null) {
			return null;
		}
		return TalkThreads.Step.of(line(t, player, "press", plot.targetName),
			answer("press", x -> {
				plot.pressed = true;
				if (plot.claimTrue) {
					unknow(player, plot);
					drop(player, plot.quest);
					x.end(line(x, player, "press.true", plot.targetName));
				} else {
					x.end(line(x, player, "press.false", plot.targetName));
				}
			}, plot.targetName),
			answer("not_yet", x -> x.end(line(x, player, "press.wait"))));
	}
}
