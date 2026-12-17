package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-15, Naina's clip): "if i revive her, she thanks me and offers me coin, insisting i take it, then maybe say
 * why she fell". The conversation someone you got back on their feet has with you ({@link TalkThreads}), his picks r1 to
 * r5, r9, r11 and f2:
 * <ul>
 * <li>No pay done to you on the spot. On their feet, they turn to you and thank you with a hail, and hold out what they have
 * (r1): coin from one with work or a traveller's purse, else a bite from their pack, else a trinket. Take it, Refuse it, or
 * Ask for something else.</li>
 * <li>Refused, they insist once by their temper (r2): the kind press it on you, the proud won't owe you, the greedy are
 * relieved and pocket it. Refused twice, they keep it and think the better of you (respect, a heart).</li>
 * <li>Walk off on the offer and they call "Wait!" and come after you once (r3); keep going and they keep it, owe you, and
 * bring it up next time you meet ({@link #OWE}).</li>
 * <li>Then why they went down ({@link DownCauses}, r5), in their own temper; the proud or ashamed may brush it off until
 * you press them. One with no work to get back to points you at the town (r9).</li>
 * <li>Next time you meet they remember you as the one who got them up (r11, {@link #AFTER}).</li>
 * </ul>
 * The karma and hearts for the rescue itself stay as they were (r4). It's the one thanks (f2): {@code Rescues} no longer says
 * its own got-up line when this is had.
 */
public final class RescueTalk {
	public static final String KIND = "rescue", OWED = "rescue_owed", AFTER_KIND = "rescue_after";
	/** How much a rescue matters against anything else on their mind; owed and remembered after it. */
	static final int WEIGHT = 90, OWED_WEIGHT = 60, AFTER_WEIGHT = 40;
	/** Their bearing's marks: they owe you for it; they've something to say of it next time (the day, and the cause). */
	static final String OWE = "#rescue_owe", AFTER = "#rescue_after", CAUSE = "#rescue_cause";
	/** How often the folk near each player are looked at for what they owe or remember (ticks), and how near. */
	static final int LOOK_EVERY = 40;
	static final double LOOK_RANGE = 8.0;
	/** What one with work gives (thousandths of a coin): a copper bit. */
	static final long TIP = Money.worth(1) / 4;
	/** Lines per set. */
	static final int LINES = 3;
	/** A proud one tells you why they fell when pressed only if they like you this well (MCA hearts) or trust you. */
	static final int TRUSTED_HEARTS = 20;
	static final String KEY = "talk_thread.jaymoskingdoms.rescue.";

	private RescueTalk() {
	}

	static void register() {
		TalkThreads.script(KIND, new Rescue());
		TalkThreads.script(OWED, new Owed());
		TalkThreads.script(AFTER_KIND, new After());
		ServerTickEvents.END_SERVER_TICK.register(RescueTalk::tick);
	}

	// ---- starting ------------------------------------------------------------------------------------------------------

	/**
	 * (From {@code Rescues}) {@code player} got {@code who} back on their feet: their thanks and offer are on their mind.
	 * False when it can't be had (no talk shared, nobody who'd say it), so the old word on the spot is said instead.
	 */
	static boolean gotUp(ServerPlayer player, LivingEntity who) {
		if (!Recollections.rememberer(who) || !Languages.understands(player, who)) {
			return false;
		}
		if (TalkThreads.has(who, player, KIND)) {
			// (already had from the other side: a traveller's moment and the revive both call this)
			return true;
		}
		TalkThreads.Thread t = TalkThreads.start(KIND, who, player, WEIGHT);
		if (t == null) {
			return false;
		}
		t.data.put("cause", DownCauses.of(who));
		gift(t);
		settle(who, player);
		return true;
	}

	/** Far enough off that whoever hurt them is no danger to them now (blocks). */
	static final double HURTER_GONE = 16.0;

	/**
	 * (Andy's pick f2, 2026-12-17) Up on their feet, they don't panic at nothing: whoever hurt them is forgotten if it's
	 * {@code player} (who just got them up), or downed, tied, dead or far off; and a fright with no danger left in sight is
	 * over. MCA's panic lasted while whoever hurt them was within 6 blocks, so it flickered as you moved, and cut the thanks.
	 */
	static void settle(LivingEntity who, ServerPlayer player) {
		if (who instanceof net.minecraft.world.entity.Mob m) {
			var brain = m.getBrain();
			java.util.Optional<LivingEntity> hurter = brain.getMemoryInternal(net.minecraft.world.entity.ai.memory.MemoryModuleType.HURT_BY_ENTITY);
			if (hurter != null && hurter.isPresent()) {
				LivingEntity h = hurter.get();
				if (h == player || !h.isAlive() || Downed.isDowned(h) || Captives.bound(h) || h.distanceTo(who) > HURTER_GONE) {
					brain.eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.HURT_BY_ENTITY);
					brain.eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.HURT_BY);
				}
			}
		}
		if (Frights.scared(who.getUUID()) && Emergencies.threatSeen(who) == null) {
			Frights.calm(who.getUUID());
		}
	}

	/**
	 * (Andy's pick f2) {@code who} has their thanks to give {@code player}, and nothing real in sight to run from: their own
	 * fright or watching for danger doesn't keep them from it ({@link TalkBusy}).
	 */
	static boolean thanking(LivingEntity who, ServerPlayer player) {
		return TalkThreads.has(who, player, KIND) && Emergencies.threatSeen(who) == null
			&& !(who instanceof net.minecraft.world.entity.Mob m && Conversations.danger(m, player));
	}

	/**
	 * (Andy's pick f2) Whether {@code t}'s thanks can be put now: not with a fight on them or danger in sight. Danger in sight
	 * the first time: "Not here!", and they get clear of it; the thanks waits till it's calm, so no hail is put to be cut.
	 */
	private static boolean ready(TalkThreads.Thread t, ServerPlayer player) {
		LivingEntity who = t.who;
		settle(who, player);
		net.minecraft.world.phys.Vec3 threat = Emergencies.threatSeen(who);
		boolean fight = who instanceof net.minecraft.world.entity.PathfinderMob pm && TalkBusy.fighting(pm);
		boolean close = who instanceof net.minecraft.world.entity.Mob m && Conversations.danger(m, player);
		if (threat == null && !fight && !close) {
			return true;
		}
		if (threat != null && !t.is("not_here")) {
			t.data.put("not_here", true);
			TalkThreads.say(who, player, line("not_here." + tone(who), t, player));
			if (who instanceof Villager v && who.level() instanceof ServerLevel level) {
				Frights.scare(level, v, threat);
			}
		}
		return false;
	}

	/**
	 * (From {@code Moments}) The hurt traveller is up: {@code purse} is all they have, and once the talk is over they walk on
	 * ({@code then}). Started here if nothing else started it (a power's mend, which isn't a revive).
	 */
	static void traveller(ServerPlayer player, LivingEntity who, List<ItemStack> purse, Runnable then) {
		TalkThreads.Thread t = TalkThreads.of(who, player);
		if ((t == null || !t.kind.equals(KIND)) && !gotUp(player, who)) {
			then.run();
			return;
		}
		t = TalkThreads.of(who, player);
		if (t == null) {
			then.run();
			return;
		}
		t.data.put("gift", purse);
		t.data.put("fromPack", false);
		t.data.put("traveller", true);
		t.after(then);
	}

	/** What {@code t}'s speaker has to give: a traveller's purse is set by the moment; one with work, a coin; else a bite, else a trinket. */
	private static void gift(TalkThreads.Thread t) {
		LivingEntity who = t.who;
		ItemStack food = food(who, false);
		t.data.put("fromPack", false);
		if (!working(who) && !food.isEmpty()) {
			t.data.put("fromPack", true);
			t.data.put("gift", List.of(food));
			return;
		}
		t.data.put("gift", things(who));
	}

	private static boolean working(LivingEntity who) {
		return who instanceof Villager v && !v.isBaby() && !v.getVillagerData().profession().is(VillagerProfession.NONE)
			&& !v.getVillagerData().profession().is(VillagerProfession.NITWIT);
	}

	/** A coin from one with work, else a trinket. */
	private static List<ItemStack> things(LivingEntity who) {
		if (who instanceof Villager v && !v.isBaby() && !v.getVillagerData().profession().is(VillagerProfession.NONE)
			&& !v.getVillagerData().profession().is(VillagerProfession.NITWIT) && who.level() instanceof ServerLevel level) {
			return Money.stacks(level, who.blockPosition(), TIP);
		}
		ItemStack[] trinkets = { new ItemStack(Items.POPPY), new ItemStack(Items.DANDELION), new ItemStack(Items.FEATHER),
			new ItemStack(Items.AMETHYST_SHARD), new ItemStack(Items.STRING) };
		return List.of(trinkets[who.getRandom().nextInt(trinkets.length)]);
	}

	/** A bite of food from {@code who}'s pack (one; taken out if {@code take}), or empty. */
	private static ItemStack food(LivingEntity who, boolean take) {
		if (!(who instanceof InventoryCarrier carrier)) {
			return ItemStack.EMPTY;
		}
		var pack = carrier.getInventory();
		for (int i = 0; i < pack.getContainerSize(); i++) {
			ItemStack s = pack.getItem(i);
			if (!s.isEmpty() && s.has(net.minecraft.core.component.DataComponents.FOOD) && !Approaches.NOT_FOOD.contains(s.getItem())) {
				return take ? pack.removeItem(i, 1) : s.copyWithCount(1);
			}
		}
		return ItemStack.EMPTY;
	}

	/** How long after their thanks is first put to you that a talk of theirs cut off by their going down comes back (ticks). */
	static final int COMEBACK_AFTER = 80;

	/**
	 * (Andy's pick f1, 2026-12-17: "both, one after the other") {@code who} is to thank {@code player} for getting them up:
	 * a talk of theirs that broke off when they went down waits till they have, and a few seconds more ({@link CutTalks}).
	 */
	static boolean holdsComeback(LivingEntity who, ServerPlayer player, long now) {
		TalkThreads.Thread t = TalkThreads.of(who, player);
		if (t == null || !t.kind.equals(KIND)) {
			return false;
		}
		return t.firstPutAt < 0 || now - t.firstPutAt < COMEBACK_AFTER;
	}

	// ---- the conversation ---------------------------------------------------------------------------------------------

	private static String tone(LivingEntity who) {
		return SharedHistory.toneNoGreed(who).key();
	}

	private static Component line(String set, TalkThreads.Thread t, ServerPlayer player, Object... more) {
		Object[] args = new Object[more.length + 1];
		args[0] = Recollections.nameTo(player, t.who);
		System.arraycopy(more, 0, args, 1, more.length);
		return Component.translatable(KEY + set + "." + t.who.getRandom().nextInt(LINES), args);
	}

	private static Temperaments.@Nullable Temperament temper(LivingEntity who) {
		return Temperaments.of(who);
	}

	@SuppressWarnings("unchecked")
	private static List<ItemStack> gifts(TalkThreads.Thread t) {
		Object g = t.data.get("gift");
		return g instanceof List<?> l ? (List<ItemStack>)l : List.of();
	}

	/** What they hold out, in words: "a copper bit", "some bread". */
	private static Component giftName(List<ItemStack> gifts) {
		if (gifts.isEmpty()) {
			return Component.translatable(KEY + "nothing");
		}
		// (Andy's pick f4, 2026-12-17) coin said as it's said aloud: "two copper bits", not "2 Copper Bit"
		return com.jaymoskingdoms.Currencies.said(gifts);
	}

	/** (b11) What they hold out shows in their hand while the offer stands. */
	private static void holdOut(TalkThreads.Thread t, boolean out) {
		List<ItemStack> gifts = gifts(t);
		if (gifts.isEmpty() || !(t.who instanceof Villager v)) {
			return;
		}
		if (out) {
			if (!t.data.containsKey("held")) {
				t.data.put("held", v.getItemBySlot(EquipmentSlot.MAINHAND).copy());
				v.setItemSlot(EquipmentSlot.MAINHAND, gifts.getFirst().copyWithCount(1));
				// (however it ends, their own thing goes back in their hand)
				t.after(() -> holdOut(t, false));
			}
		} else if (t.data.containsKey("held")) {
			v.setItemSlot(EquipmentSlot.MAINHAND, (ItemStack)t.data.remove("held"));
		}
	}

	/** They hand it over: it's in your pack (or at your feet), from their hand. */
	private static void handOver(TalkThreads.Thread t, ServerPlayer player) {
		holdOut(t, false);
		if (Boolean.TRUE.equals(t.data.get("fromPack"))) {
			food(t.who, true);
		}
		for (ItemStack s : gifts(t)) {
			ItemStack give = s.copy();
			if (!player.getInventory().add(give)) {
				player.spawnAtLocation(player.level(), give);
			}
		}
		player.getInventory().setChanged();
		t.who.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.5F, 1.2F);
		t.data.put("settled", true);
	}

	/** The gift's matter is settled without it changing hands: they put it away. */
	private static void putAway(TalkThreads.Thread t) {
		holdOut(t, false);
		t.data.put("settled", true);
	}

	private static final class Rescue implements TalkThreads.Script {
		@Override
		public TalkThreads.@Nullable Step step(TalkThreads.Thread t, ServerPlayer player) {
			LivingEntity who = t.who;
			String tone = tone(who);
			if (t.step.startsWith(TroubleTalk.PREFIX)) {
				// (Andy's pick t5) the town's trouble, and something to do about it
				return TroubleTalk.step(t, player, x -> line("bye." + tone, x, player));
			}
			Component gift = giftName(gifts(t));
			return switch (t.step) {
				case "start" -> {
					// (r1) thanks, and what they have held out to you
					holdOut(t, true);
					String set = t.is("traveller") ? "thanks.traveller." + tone : "thanks." + tone;
					yield TalkThreads.Step.of(line(set, t, player), List.of(line("offer." + tone, t, player, gift)),
						TalkThreads.Answer.of(KEY + "a.take", RescueTalk::take),
						TalkThreads.Answer.of(KEY + "a.refuse", RescueTalk::refuse),
						TalkThreads.Answer.of(KEY + "a.instead", x -> x.go("instead")));
				}
				case "insist" -> {
					holdOut(t, true);
					yield TalkThreads.Step.of(line("insist." + insistWay(who), t, player, gift),
						TalkThreads.Answer.of(KEY + "a.give_in", RescueTalk::take),
						TalkThreads.Answer.of(KEY + "a.refuse_again", RescueTalk::refuse));
				}
				case "instead" -> TalkThreads.Step.of(line("instead." + tone, t, player),
					TalkThreads.Answer.of(KEY + "a.tell_me", x -> {
						putAway(x);
						x.data.put("pressed", true);
						Bearings.move(x.who, player, 1, 0, 2);
						x.go("cause", line("instead.tell." + tone, x, player));
					}),
					TalkThreads.Answer.of(KEY + "a.owe_me", x -> {
						putAway(x);
						owe(x.who, player);
						Bearings.move(x.who, player, 1, 1, 0);
						x.go("cause", line("instead.owe." + tone, x, player));
					}),
					TalkThreads.Answer.of(KEY + "a.take_after_all", RescueTalk::take));
				case "cause" -> causeStep(t, player);
				case "next" -> nextStep(t, player);
				case "help" -> helpStep(t, player);
				case "robbed" -> robbedStep(t, player);
				default -> null;
			};
		}

		@Override
		public boolean chases(TalkThreads.Thread t) {
			// (r3) only over the offer: once it's settled, walking off just leaves the rest for later
			return !t.is("settled") && !Downed.isDowned(t.who);
		}

		@Override
		public boolean coldWhenWalked(TalkThreads.Thread t) {
			return false;
		}

		@Override
		public boolean ready(TalkThreads.Thread t, ServerPlayer player) {
			return RescueTalk.ready(t, player);
		}

		@Override
		public void walked(TalkThreads.Thread t, ServerPlayer player) {
			if (!t.is("settled") && t.chased) {
				// (r3) you kept going: they keep it, and owe you, and say so next time
				putAway(t);
				owe(t.who, player);
				remember(t, player);
				t.end(null);
			}
		}
	}

	/** How {@code who} insists (r2): pressing it on you, not owing you, timidly, or plainly. */
	private static String insistWay(LivingEntity who) {
		Temperaments.Temperament temper = temper(who);
		if (temper == null) {
			return "plain";
		}
		return switch (temper) {
			case KINDHEARTED, CHEERFUL, DEVOUT -> "press";
			case PROUD, DUTIFUL, BRAVE -> "owe";
			case TIMID -> "timid";
			default -> "plain";
		};
	}

	private static void take(TalkThreads.Thread t) {
		ServerPlayer player = t.player();
		if (player == null) {
			return;
		}
		handOver(t, player);
		t.go("cause", line("taken." + tone(t.who), t, player));
	}

	private static void refuse(TalkThreads.Thread t) {
		ServerPlayer player = t.player();
		if (player == null) {
			return;
		}
		int refused = t.data.containsKey("refused") ? (Integer)t.data.get("refused") : 0;
		t.data.put("refused", refused + 1);
		if (temper(t.who) == Temperaments.Temperament.GREEDY) {
			// (r2) relieved, and it goes back in their pocket
			putAway(t);
			t.go("cause", line("pocketed", t, player));
			return;
		}
		if (refused == 0) {
			t.go("insist");
			return;
		}
		// (r2) refused twice: they keep it, and think the better of you for it
		putAway(t);
		Bearings.move(t.who, player, 1, 2, 1);
		McaCompat.hearts(t.who, player, 1);
		t.go("cause", line("kept." + tone(t.who), t, player));
	}

	/** (r5) Why they went down: told, or brushed off by the proud and the ashamed until pressed. */
	private static TalkThreads.@Nullable Step causeStep(TalkThreads.Thread t, ServerPlayer player) {
		DownCauses.Cause cause = t.get("cause");
		if (cause == null) {
			cause = DownCauses.Cause.UNKNOWN;
		}
		String tone = tone(t.who);
		Temperaments.Temperament temper = temper(t.who);
		boolean ashamed = cause.shaming() && (temper == Temperaments.Temperament.PROUD || temper == Temperaments.Temperament.HOTHEADED
			|| temper == Temperaments.Temperament.SUSPICIOUS || Bearings.trust(t.who, player) < 0);
		if (ashamed && !t.is("pressed")) {
			return TalkThreads.Step.of(line("brush." + tone, t, player),
				TalkThreads.Answer.of(KEY + "a.press", x -> {
					x.data.put("pressed", true);
					if (temper == Temperaments.Temperament.PROUD && Bearings.trust(x.who, player) < Bearings.RUMOUR_TRUST
						&& !(x.who instanceof Villager v && McaCompat.heartsOf(v, player) >= TRUSTED_HEARTS)) {
						// (not yet: they don't trust you that far)
						remember(x, player);
						x.end(line("brush.still", x, player));
						return;
					}
					x.go("cause");
				}),
				TalkThreads.Answer.of(KEY + "a.let_be", x -> {
					Bearings.move(x.who, player, 0, 1, 1);
					remember(x, player);
					x.end(line("brush.thanks." + tone, x, player));
				}));
		}
		DownCauses.told(t.who);
		String told = KEY + "cause." + cause.key() + "." + tone + "." + t.who.getRandom().nextInt(LINES);
		List<TalkThreads.Answer> answers = new ArrayList<>();
		// (picks r7 and r10) what got them down is something you can do something about
		String errand = CauseErrands.of(t.who, cause, t.is("traveller"));
		if (errand != null) {
			t.data.put("errand", errand);
			answers.add(TalkThreads.Answer.of(KEY + "a.help." + errand, x -> x.go("help")));
		}
		answers.add(TalkThreads.Answer.of(KEY + "a.care", x -> {
			Bearings.move(x.who, player, 0, 0, 2);
			remember(x, player);
			x.end(line("care." + tone, x, player));
		}));
		answers.add(TalkThreads.Answer.of(KEY + "a.what_now", x -> x.go("next")));
		return new TalkThreads.Step(Component.translatable(told, Recollections.nameTo(player, t.who)), List.of(), answers);
	}

	/** (r7, r10) What they'd have you do about it: their work finished, food, water, a remedy, the robbers seen to. */
	private static TalkThreads.@Nullable Step helpStep(TalkThreads.Thread t, ServerPlayer player) {
		String errand = t.get("errand");
		if (errand == null) {
			return nextStep(t, player);
		}
		String tone = tone(t.who);
		return TalkThreads.Step.of(line("help." + errand + "." + tone, t, player, CauseErrands.named(CauseErrands.spec(t.who, errand))),
			TalkThreads.Answer.of(KEY + "a.agree", x -> {
				if (!CauseErrands.take(player, x, errand)) {
					x.go("next");
					return;
				}
				Bearings.move(x.who, player, 1, 1, 1);
				if (errand.equals(CauseErrands.ROBBERS)) {
					// (they wait here for you)
					x.await("robbed", line("help.robbers.go." + tone, x, player), () -> CauseErrands.robbersDealt(x));
					return;
				}
				remember(x, player);
				x.end(line("help.agreed." + tone, x, player));
			}),
			TalkThreads.Answer.of(KEY + "a.decline", x -> x.go("next", line("help.declined." + tone, x, player))));
	}

	/** (r8) The robbers seen to: the traveller was waiting, and is glad of it. */
	private static TalkThreads.Step robbedStep(TalkThreads.Thread t, ServerPlayer player) {
		String tone = tone(t.who);
		return TalkThreads.Step.of(line("robbed." + tone, t, player),
			TalkThreads.Answer.of(KEY + "a.keep_safe", x -> {
				Bearings.move(x.who, player, 2, 2, 2);
				McaCompat.hearts(x.who, player, CauseErrands.HEARTS);
				remember(x, player);
				x.end(line("robbed.bye." + tone, x, player));
			}),
			TalkThreads.Answer.of(KEY + "a.glad", x -> {
				Bearings.move(x.who, player, 2, 2, 2);
				McaCompat.hearts(x.who, player, CauseErrands.HEARTS);
				remember(x, player);
				x.end(line("robbed.bye." + tone, x, player));
			}));
	}


	/** (r9) What now: back to their work, or, with none to go back to, what's going on in town that could use you. */
	private static TalkThreads.@Nullable Step nextStep(TalkThreads.Thread t, ServerPlayer player) {
		String tone = tone(t.who);
		boolean jobless = !(t.who instanceof Villager v) || v.getVillagerData().profession().is(VillagerProfession.NONE)
			|| v.getVillagerData().profession().is(VillagerProfession.NITWIT) || t.is("traveller");
		Component words;
		if (!jobless) {
			words = line("next.work." + tone, t, player);
		} else {
			words = townPointer(t, player);
		}
		List<TalkThreads.Answer> answers = new ArrayList<>();
		if (jobless && troubled(t)) {
			// (Andy's pick t5) they can give you something to do about the town's trouble there and then
			answers.add(TalkThreads.Answer.of(KEY + "a.what_needs", x -> {
				remember(x, player);
				if (!TroubleTalk.begin(x, player)) {
					x.end(line("bye." + tone, x, player));
				}
			}));
		}
		answers.add(TalkThreads.Answer.of(KEY + "a.will_look", x -> {
				Bearings.move(x.who, player, 1, 0, 1);
				remember(x, player);
				x.end(line("bye." + tone, x, player));
			}));
		answers.add(TalkThreads.Answer.of(KEY + "a.mind_yourself", x -> {
				Bearings.move(x.who, player, 0, 0, 1);
				remember(x, player);
				x.end(line("bye." + tone, x, player));
			}));
		return TalkThreads.Step.of(words, answers.toArray(TalkThreads.Answer[]::new));
	}

	/** The town where they stand has a trouble, and no festival to talk of first (the pointer's line is about the trouble). */
	private static boolean troubled(TalkThreads.Thread t) {
		if (!(t.who.level() instanceof ServerLevel level)) {
			return false;
		}
		Faction f = Factions.at(level.getServer(), level, t.who.blockPosition());
		return f != null && !Festivals.keeping(level, f) && !TownTroubles.of(level.getServer(), f.id()).isEmpty();
	}

	/** (r9) Something real going on in the town where they stand: its festival today, its worst trouble, else its board and tavern. */
	private static Component townPointer(TalkThreads.Thread t, ServerPlayer player) {
		Component name = Recollections.nameTo(player, t.who);
		if (t.who.level() instanceof ServerLevel level) {
			Faction f = Factions.at(level.getServer(), level, t.who.blockPosition());
			if (f != null) {
				if (Festivals.keeping(level, f)) {
					return Component.translatable(KEY + "town.festival", name, f.name());
				}
				List<String> troubles = TownTroubles.of(level.getServer(), f.id());
				if (!troubles.isEmpty()) {
					String[] sides = TownTroubles.parties(level.getServer(), f.id(), troubles.getFirst());
					return Component.translatable(KEY + "town.trouble." + troubles.getFirst(), name, f.name(), sides.length > 0 ? sides[0] : "",
						sides.length > 1 ? sides[1] : "");
				}
				return Component.translatable(KEY + "town.board." + t.who.getRandom().nextInt(LINES), name, f.name());
			}
		}
		return Component.translatable(KEY + "town.none." + t.who.getRandom().nextInt(LINES), name);
	}

	/** (r11) The talk's over: next time you meet, they've a word about it (and why they went down). */
	private static void remember(TalkThreads.Thread t, ServerPlayer player) {
		DownCauses.Cause cause = t.get("cause");
		long today = Deeds.today(player.level().getServer());
		mark(t.who, player, AFTER, today);
		mark(t.who, player, CAUSE, cause == null ? DownCauses.Cause.UNKNOWN.ordinal() : cause.ordinal());
	}

	private static void owe(LivingEntity who, ServerPlayer player) {
		mark(who, player, OWE, Deeds.today(player.level().getServer()));
	}

	private static void mark(LivingEntity who, ServerPlayer player, String key, long value) {
		Recollections.bear(who, player, b -> {
			Map<String, Long> m = new HashMap<>(b.talks());
			if (value < 0) {
				m.remove(key);
			} else {
				m.put(key, value);
			}
			return new Recollections.Bearing(b.trust(), b.respect(), b.warmth(), b.settled(), Map.copyOf(m), b.quarrel());
		});
	}

	private static @Nullable Long marked(LivingEntity who, ServerPlayer player, String key) {
		return Recollections.bearingOf(who, player).talks().get(key);
	}

	// ---- owed, and remembered -----------------------------------------------------------------------------------------

	/** (r3) They kept what they held out when you walked off: next time, they bring it to you. */
	private static final class Owed implements TalkThreads.Script {
		@Override
		public TalkThreads.@Nullable Step step(TalkThreads.Thread t, ServerPlayer player) {
			if (!t.data.containsKey("gift")) {
				gift(t);
			}
			holdOut(t, true);
			String tone = tone(t.who);
			return TalkThreads.Step.of(line("owed." + tone, t, player, giftName(gifts(t))),
				TalkThreads.Answer.of(KEY + "a.take", x -> {
					handOver(x, player);
					mark(x.who, player, OWE, -1);
					x.end(line("taken." + tone, x, player));
				}),
				TalkThreads.Answer.of(KEY + "a.square", x -> {
					putAway(x);
					mark(x.who, player, OWE, -1);
					Bearings.move(x.who, player, 1, 2, 1);
					McaCompat.hearts(x.who, player, 1);
					x.end(line("kept." + tone, x, player));
				}));
		}

		@Override
		public boolean coldWhenWalked(TalkThreads.Thread t) {
			return false;
		}
	}

	/** (r11) The next time you meet: they remember you got them up, and how they've been since. */
	private static final class After implements TalkThreads.Script {
		@Override
		public TalkThreads.@Nullable Step step(TalkThreads.Thread t, ServerPlayer player) {
			mark(t.who, player, AFTER, -1);
			Long c = marked(t.who, player, CAUSE);
			mark(t.who, player, CAUSE, -1);
			DownCauses.Cause[] all = DownCauses.Cause.values();
			DownCauses.Cause cause = c == null || c < 0 || c >= all.length ? DownCauses.Cause.UNKNOWN : all[c.intValue()];
			String tone = tone(t.who);
			List<Component> more = new ArrayList<>();
			String since = KEY + "after.since." + cause.key();
			if (net.minecraft.locale.Language.getInstance().has(since + ".0")) {
				more.add(Component.translatable(since + "." + t.who.getRandom().nextInt(LINES)));
			}
			return TalkThreads.Step.of(line("after." + tone, t, player), more,
				TalkThreads.Answer.of(KEY + "a.glad", x -> {
					Bearings.move(x.who, player, 0, 0, 1);
					x.end(line("after.glad." + tone, x, player));
				}),
				TalkThreads.Answer.of(KEY + "a.mind_yourself", x -> x.end(line("after.mind." + tone, x, player))));
		}

		@Override
		public boolean coldWhenWalked(TalkThreads.Thread t) {
			return false;
		}
	}

	/** Each player's neighbours who owe them, or have the rescue to bring up, start on it when the player's near. */
	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % LOOK_EVERY != 0) {
			return;
		}
		long today = Deeds.today(server);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isSpectator() || !player.isAlive()) {
				continue;
			}
			for (Villager v : player.level().getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(LOOK_RANGE),
				v -> v.isAlive() && !v.isBaby() && !v.isSleeping())) {
				if (TalkThreads.of(v, player) != null) {
					continue;
				}
				Map<String, Long> talks = Recollections.bearingOf(v, player).talks();
				if (talks.containsKey(OWE)) {
					TalkThreads.start(OWED, v, player, OWED_WEIGHT);
				} else if (talks.containsKey(AFTER) && talks.get(AFTER) < today) {
					// (a day on, at the soonest)
					TalkThreads.start(AFTER_KIND, v, player, AFTER_WEIGHT);
				}
			}
		}
	}
}
