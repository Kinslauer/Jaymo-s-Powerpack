package com.jaymoskingdoms.spared;

import com.jaymoskingdoms.SparedPeople;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.spared.Spared.Side;
import com.jaymoskingdoms.spared.SparedBook.Standing;
import com.jaymoskingdoms.spared.SparedFolk.Post;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** What the people of the {@link Spared} say, and what you can say to them. */
public final class SparedTalk {
	private static final String SAYS = "talk.jaymoskingdoms.spared.", YOU = "talk.jaymoskingdoms.spared.you.";
	/** Bread for the free town: how much of it at a time. */
	private static final int LOAVES = 12;

	/** One answer and what comes of it. */
	private record Answer(Component words, Runnable then) {
	}

	private SparedTalk() {
	}

	/** {@code player} talks to {@code speaker}, one of that land's. */
	public static void talk(ServerPlayer player, LivingEntity speaker) {
		Post post = SparedFolk.post(speaker);
		if (post == null || !(speaker.level() instanceof ServerLevel level)) {
			SparedPrison.talk(player, speaker);
			return;
		}
		Standing now = SparedBook.of(player);
		if (SparedLaw.wants(post.side(), player) && post.role() != SparedFolk.Role.CLERK && post.role() != SparedFolk.Role.HEAD && post.role() != SparedFolk.Role.HEALER) {
			tell(level, player, speaker, post.side() == Side.EAST ? "wanted" : "hunted");
			return;
		}
		if (road(level, player, speaker, now, post)) {
			return;
		}
		if (after(level, player, speaker, post)) {
			return;
		}
		switch (post.role()) {
			case GUARD, CAPTAIN -> {
				if (post.place() == SparedPlan.Place.CITY && !SparedGate.papers(player, now) && com.jaymoskingdoms.ForgedPapers.pass(player)) {
					menu(player, speaker, words("papers"), List.of(new Answer(you("papers"), () -> tell(level, player, speaker, SparedGate.show(level, player, speaker) ? "papers.held" : "papers.spotted")),
						new Answer(you("no_papers"), () -> tell(level, player, speaker, "papers.none"))));
				} else {
					line(level, player, speaker, post);
				}
			}
			case SEER -> tell(level, player, speaker, "seer");
			case BUYER, SELLER -> trade(level, player, speaker, now, post.side());
			case ROBBER -> robber(level, player, speaker);
			case FOREMAN -> foreman(level, player, speaker, now, post);
			case BOSS -> tell(level, player, speaker, SparedFoundry.free(level) ? "boss.free" : "boss");
			case CLERK -> clerk(level, player, speaker, now);
			case LORD -> lord(level, player, speaker, now);
			case HEAD -> head(level, player, speaker, now);
			case GREETER -> menu(player, speaker, words("greeter"), List.of(
				new Answer(you("rules"), () -> tell(level, player, speaker, "greeter.rules")),
				new Answer(you("where_head"), () -> tell(level, player, speaker, "greeter.head", name(level, SparedFolk.HEAD))),
				new Answer(you("line"), () -> tell(level, player, speaker, "greeter.line"))));
			case HEALER -> {
				if (com.jaymoskingdoms.PowersCompat.silenced(player)) {
					tell(level, player, speaker, "healer.silenced");
				} else if (player.getHealth() < player.getMaxHealth()) {
					player.heal(player.getMaxHealth());
					tell(level, player, speaker, "healer.mends");
				} else {
					tell(level, player, speaker, "healer");
				}
			}
			case MOURNER -> tell(level, player, speaker, SparedParley.stage(level) >= SparedParley.SHOTS ? "mourner.saved" : "mourner");
			case SHOOTER -> shooter(level, player, speaker);
			case ELDER -> elder(level, player, speaker);
			case FACE -> tell(level, player, speaker, "face");
			case OTHER -> other(level, player, speaker, now);
			default -> line(level, player, speaker, post);
		}
	}

	private static void line(ServerLevel level, ServerPlayer player, LivingEntity speaker, Post post) {
		if (post.id().startsWith("freed_")) {
			tell(level, player, speaker, "prison." + post.id().substring(6) + ".after");
			return;
		}
		tell(level, player, speaker, post.role().name().toLowerCase(java.util.Locale.ROOT) + "." + Math.floorMod(speaker.getUUID().hashCode() + SparedLaw.day(level), 4));
	}

	/** What they've to say once it's settled, or while the two in charge wait to be told how it ends. Whether that's all there is. */
	private static boolean after(ServerLevel level, ServerPlayer player, LivingEntity speaker, Post post) {
		if (post.role() == SparedFolk.Role.PLANTER) {
			tell(level, player, speaker, "planter." + Math.floorMod(speaker.getUUID().hashCode() + SparedLaw.day(level), 3));
			return true;
		}
		if (post.role() == SparedFolk.Role.CHAMPION) {
			tell(level, player, speaker, "champion");
			return true;
		}
		boolean lord = post.role() == SparedFolk.Role.LORD, head = post.role() == SparedFolk.Role.HEAD, clerk = post.role() == SparedFolk.Role.CLERK;
		if (SparedEnd.waiting(level) && (lord || head)) {
			tell(level, player, speaker, "end_waits");
			return true;
		}
		if (SparedEnd.end(level).equals(SparedEnd.ONE) && post.role() == (SparedParley.saved(level) ? SparedFolk.Role.MOURNER : SparedFolk.Role.HEALER) && !com.jaymoskingdoms.PowersCompat.silenced(player)
			&& player.getHealth() >= player.getMaxHealth()) {
			// (whoever it was that they went and asked)
			tell(level, player, speaker, "asked");
			return true;
		}
		if (SparedEnd.over(level) && (lord || head || clerk && SparedEnd.open(level))) {
			tell(level, player, speaker, (lord ? "lord" : head ? "head" : "clerk") + ".end." + (clerk ? "open" : SparedEnd.end(level)));
			return true;
		}
		return false;
	}

	// ---------------------------------------------------------------- the road

	/** The robber's been brought to somebody who wants them, or word that they're dead. Whether that was it. */
	private static boolean road(ServerLevel level, ServerPlayer player, LivingEntity speaker, Standing now, Post post) {
		boolean clerk = post.role() == SparedFolk.Role.CLERK, head = post.role() == SparedFolk.Role.HEAD;
		if ((clerk || head) && SparedRoad.brings(player, speaker.position())) {
			menu(player, speaker, words(clerk ? "clerk.sees_robber" : "head.sees_robber"), List.of(new Answer(you(clerk ? "robber_sell" : "robber_give"), () -> {
				if (!SparedRoad.brings(player, speaker.position())) {
					return;
				}
				SparedRoad.gone(level, level.getGameTime());
				if (clerk) {
					SparedRoad.paid(player, true);
				} else {
					SparedRoad.taken(player);
				}
				tell(level, player, speaker, clerk ? "clerk.robber" : "head.robber");
			}), new Answer(you("not_yet"), () -> {
			})));
			return true;
		}
		if (clerk && SparedRoad.dead(now)) {
			SparedRoad.paid(player, false);
			tell(level, player, speaker, "clerk.robber_dead");
			return true;
		}
		if ((clerk || head) && SparedRoll.has(player)) {
			menu(player, speaker, words(clerk ? "clerk.sees_roll" : "head.sees_roll"), List.of(new Answer(you(clerk ? "roll_back" : "roll_burn"), () -> {
				if (SparedRoll.has(player)) {
					if (clerk) {
						SparedRoll.back(player);
					} else {
						SparedRoll.burn(player);
					}
					tell(level, player, speaker, clerk ? "clerk.roll" : "head.roll");
				}
			}), new Answer(you("not_yet"), () -> {
			})));
			return true;
		}
		return false;
	}

	/** One of the watch, to somebody whose name's come up. */
	static void called(ServerLevel level, ServerPlayer player, LivingEntity watch) {
		menu(player, watch, words("called"), List.of(new Answer(you("called_go"), () -> {
			SparedRoll.goes(player);
			tell(level, player, watch, "called.goes");
		}), new Answer(you("called_no"), () -> tell(level, player, watch, SparedRoll.refuses(player) ? "called.struck" : "called.no"))));
	}

	private static void robber(ServerLevel level, ServerPlayer player, LivingEntity speaker) {
		if (!SparedRoad.caught()) {
			menu(player, speaker, words("robber"), List.of(new Answer(you("robber_who"), () -> tell(level, player, speaker, "robber.who")),
				new Answer(you("robber_come"), () -> {
					SparedFolk.provoke(player);
					tell(level, player, speaker, "robber.no");
				}), new Answer(you("bye"), () -> {
				})));
			return;
		}
		menu(player, speaker, words("robber.beaten"), List.of(new Answer(you("robber_walk"), () -> {
			SparedRoad.walk();
			tell(level, player, speaker, "robber.walks");
		}), new Answer(you("robber_go"), () -> {
			tell(level, player, speaker, "robber.goes");
			SparedRoad.gone(level, level.getGameTime());
		})));
	}

	/** Work at the foundry under a name that isn't yours, and what it's worth at the end of the day. */
	private static void foreman(ServerLevel level, ServerPlayer player, LivingEntity speaker, Standing now, Post post) {
		if (!SparedFoundry.named(player, now)) {
			menu(player, speaker, words("foreman"), List.of(new Answer(you("false_name"), () -> {
				SparedFoundry.hire(player);
				tell(level, player, speaker, "foreman.hired", SparedFoundry.LOADS);
			}), new Answer(you("bye"), () -> line(level, player, speaker, post))));
			return;
		}
		int done = SparedFoundry.loads(now);
		if (done >= SparedFoundry.LOADS) {
			SparedFoundry.wage(player);
			tell(level, player, speaker, "foreman.paid");
		} else if (done < 0) {
			tell(level, player, speaker, "foreman.tomorrow");
		} else {
			tell(level, player, speaker, "foreman.left", SparedFoundry.LOADS - done);
		}
	}

	private static void trade(ServerLevel level, ServerPlayer player, LivingEntity speaker, Standing now, Side side) {
		String who = side == Side.EAST ? "buyer" : "seller";
		if (SparedRoad.sell(player, side) > 0) {
			tell(level, player, speaker, who + ".sold");
			return;
		}
		if (SparedRoad.left(level, now) == 0) {
			tell(level, player, speaker, who + ".none");
			return;
		}
		menu(player, speaker, words(who), List.of(new Answer(you("crate", com.jaymoskingdoms.money.Money.text(player, com.jaymoskingdoms.money.Money.worth(SparedRoad.COST))), () ->
			tell(level, player, speaker, SparedRoad.buy(level, player, side) ? who + ".bought" : who + ".short")), new Answer(you("why_short"), () -> tell(level, player, speaker, who + ".why")),
			new Answer(you("bye"), () -> {
			})));
	}

	// ---------------------------------------------------------------- the east

	private static void clerk(ServerLevel level, ServerPlayer player, LivingEntity speaker, Standing now) {
		if (now.signed) {
			job(level, player, speaker, now, Side.EAST, new Answer(you("strike"), () -> menu(player, speaker, words("clerk.strike"), List.of(
				new Answer(you("strike_yes"), () -> {
					SparedLaw.strike(player);
					tell(level, player, speaker, "clerk.struck");
				}), new Answer(you("strike_no"), () -> tell(level, player, speaker, "clerk.wise"))))));
			return;
		}
		if (!SparedLaw.gifted(player)) {
			tell(level, player, speaker, "clerk.plain");
			return;
		}
		menu(player, speaker, words(now.wanted ? "clerk.wanted" : "clerk.offer"), List.of(
			new Answer(you("sign"), () -> {
				SparedLaw.sign(player);
				tell(level, player, speaker, "clerk.signed", player.getDisplayName());
			}),
			new Answer(you("what_roll"), () -> menu(player, speaker, words("clerk.what"), List.of(
				new Answer(you("sign"), () -> {
					SparedLaw.sign(player);
					tell(level, player, speaker, "clerk.signed", player.getDisplayName());
				}), new Answer(you("no_sign"), () -> refuse(level, player, speaker))))),
			new Answer(you("no_sign"), () -> refuse(level, player, speaker))));
	}

	private static void refuse(ServerLevel level, ServerPlayer player, LivingEntity speaker) {
		SparedLaw.refuse(player);
		tell(level, player, speaker, "clerk.refused");
	}

	/** What either leader can be asked about the talks: to come to them, or to look at who was paid to end them. */
	private static void parley(ServerLevel level, ServerPlayer player, LivingEntity speaker, Standing now, Side side, List<Answer> answers) {
		String who = side == Side.EAST ? "lord" : "head", other = side == Side.EAST ? SparedFolk.HEAD : SparedFolk.LORD;
		if (SparedParley.may(level, now)) {
			answers.add(new Answer(you("talks", name(level, other)), () -> {
				SparedParley.ask(level);
				tell(level, player, speaker, who + ".talks", name(level, other));
			}));
		} else if (SparedParley.stage(level) == SparedParley.SET) {
			answers.add(new Answer(you("talks_when"), () -> tell(level, player, speaker, "talks_when")));
		}
		if (SparedParley.tells(level, player, side)) {
			answers.add(new Answer(you("letter", name(level, other)), () -> {
				if (SparedParley.tells(level, player, side)) {
					SparedParley.shown(level, player, side);
					tell(level, player, speaker, who + ".letter", name(level, other));
				}
			}));
		}
		faces(level, player, speaker, now, side, answers);
	}

	/** What either leader can be asked once it's plain that it was neither of them: who else there is, who anybody is, and to put on a battle. */
	private static void faces(ServerLevel level, ServerPlayer player, LivingEntity speaker, Standing now, Side side, List<Answer> answers) {
		String who = side == Side.EAST ? "lord" : "head";
		int stage = SparedFaces.stage(level);
		if (SparedFaces.guesses(level)) {
			answers.add(new Answer(you("who_else"), () -> {
				SparedFaces.guess(level);
				tell(level, player, speaker, who + ".who_else");
			}));
		} else if (stage == SparedFaces.GUESSED && side == Side.EAST && !SparedFaces.vouched(now)) {
			answers.add(new Answer(you("how_know"), () -> menu(player, speaker, words("lord.how_know"), List.of(
				new Answer(you("let_in"), () -> tell(level, player, speaker, SparedFaces.vouch(level, player) ? "lord.vouched" : "lord.shut")),
				new Answer(you("not_let"), () -> tell(level, player, speaker, "lord.not_let"))))));
		} else if (stage == SparedFaces.GUESSED && side == Side.WEST) {
			answers.add(new Answer(you("let_look"), () -> {
				if (SparedFaces.vouched(SparedBook.of(player))) {
					SparedFaces.look(level);
					tell(level, player, speaker, "head.looks", name(level, SparedFolk.LORD));
				} else {
					tell(level, player, speaker, "head.you_first");
				}
			}));
		} else if (stage == SparedFaces.SURE && !SparedFaces.agreed(level, side) || stage == SparedFaces.FEINT && !SparedFaces.feinting(level)) {
			answers.add(new Answer(you("feint"), () -> {
				if (SparedFaces.stage(level) == SparedFaces.FEINT) {
					SparedFaces.feint(level);
				} else {
					SparedFaces.agree(level, side);
				}
				tell(level, player, speaker, who + (SparedFaces.feinting(level) ? ".feint_now" : ".feint"), name(level, side == Side.EAST ? SparedFolk.HEAD : SparedFolk.LORD));
			}));
		}
	}

	/** What's pinned to the board behind the war table. */
	static void reports(ServerLevel level, ServerPlayer player) {
		// (whoever's nearest reads it out with them)
		LivingEntity reader = level.getEntitiesOfClass(net.minecraft.world.entity.PathfinderMob.class, player.getBoundingBox().inflate(28.0), m -> m.isAlive() && SparedFolk.post(m) != null).stream()
			.min(java.util.Comparator.comparingDouble(m -> m.distanceToSqr(player))).orElse(null);
		Standing now = SparedBook.of(player);
		List<Answer> answers = new ArrayList<>();
		for (int i = 0; i < SparedFaces.REPORTS; i++) {
			int n = i;
			if (SparedFaces.came(level, now, i)) {
				answers.add(new Answer(you("report." + i), () -> {
					SparedFaces.read(level, n);
					menu(player, reader, words("report." + n), List.of(new Answer(you("report_next"), () -> reports(level, player)), new Answer(you("bye"), () -> {
					})));
				}));
			}
		}
		if (answers.isEmpty() || reader == null) {
			SparedLaw.say(player, "no_reports", net.minecraft.ChatFormatting.GRAY);
			return;
		}
		answers.add(new Answer(you("bye"), () -> {
		}));
		menu(player, reader, words("reports"), answers);
	}

	private static void elder(ServerLevel level, ServerPlayer player, LivingEntity speaker) {
		if (!SparedFaces.yielded(level) || SparedFaces.stage(level) == SparedFaces.OVER) {
			tell(level, player, speaker, SparedFaces.stage(level) == SparedFaces.OVER ? "elder.after" : "elder.no");
			return;
		}
		menu(player, speaker, words("elder"), List.of(new Answer(you("elder_why"), () -> menu(player, speaker, words("elder.why"), List.of(
			new Answer(you("elder_trees"), () -> {
				SparedFaces.trees(level);
				SparedFaces.over(level, player, speaker.position());
				tell(level, player, speaker, "elder.trees");
			}), new Answer(you("elder_give"), () -> {
				SparedFaces.over(level, player, speaker.position());
				tell(level, player, speaker, "elder.gives");
			}))))));
	}

	/** In the middle of the talks, both of them look at whoever got them there. */
	static void term(ServerPlayer player, LivingEntity speaker) {
		ServerLevel level = player.level();
		List<Answer> answers = new ArrayList<>();
		for (int i = 1; i <= 3; i++) {
			int n = i;
			answers.add(new Answer(you("term." + i), () -> SparedParley.term(level, n)));
		}
		menu(player, speaker, words("talks.term"), answers);
	}

	private static void shooter(ServerLevel level, ServerPlayer player, LivingEntity speaker) {
		if (!SparedParley.yielded(level)) {
			return;
		}
		menu(player, speaker, words("shooter"), List.of(new Answer(you("shooter_who"), () -> menu(player, speaker, words("shooter.who", name(level, SparedFolk.LORD)), List.of(
			new Answer(you("shooter_letter"), () -> {
				SparedParley.letter(level, player);
				tell(level, player, speaker, "shooter.letter");
			}))))));
	}

	private static void lord(ServerLevel level, ServerPlayer player, LivingEntity speaker, Standing now) {
		List<Answer> answers = new ArrayList<>();
		parley(level, player, speaker, now, Side.EAST, answers);
		answers.add(new Answer(you("why_roll"), () -> tell(level, player, speaker, "lord.why")));
		answers.add(new Answer(you("about", name(level, SparedFolk.HEAD)), () -> tell(level, player, speaker, "lord.head", name(level, SparedFolk.HEAD))));
		if (home(level, SparedFolk.LORD)) {
			answers.add(new Answer(you("seen_you"), () -> tell(level, player, speaker, "lord.home")));
		}
		menu(player, speaker, words(now.signed ? "lord.signed" : "lord"), answers);
	}

	// ---------------------------------------------------------------- the west

	private static void head(ServerLevel level, ServerPlayer player, LivingEntity speaker, Standing now) {
		List<Answer> talks = new ArrayList<>();
		parley(level, player, speaker, now, Side.WEST, talks);
		if (!talks.isEmpty() && !now.hunted) {
			// (what matters most first, and whatever they came for after it)
			talks.add(new Answer(you("something_else"), () -> town(level, player, speaker, SparedBook.of(player))));
			menu(player, speaker, words("head.talks"), talks);
			return;
		}
		town(level, player, speaker, now);
	}

	private static void town(ServerLevel level, ServerPlayer player, LivingEntity speaker, Standing now) {
		if (now.side == Side.WEST) {
			job(level, player, speaker, now, Side.WEST, new Answer(you("about", name(level, SparedFolk.LORD)), () -> tell(level, player, speaker, "head.lord", name(level, SparedFolk.LORD))));
			return;
		}
		List<Answer> answers = new ArrayList<>();
		if (now.hunted) {
			menu(player, speaker, words("head.blood"), List.of(new Answer(you("make_good"), () -> job(level, player, speaker, SparedBook.of(player), Side.WEST, null)),
				new Answer(you("no_sorry"), () -> tell(level, player, speaker, "head.go"))));
			return;
		}
		answers.add(new Answer(you("join"), () -> {
			SparedLaw.join(player);
			tell(level, player, speaker, "head.joined");
		}));
		answers.add(new Answer(you("rules"), () -> tell(level, player, speaker, "head.rules")));
		answers.add(new Answer(you("about", name(level, SparedFolk.LORD)), () -> tell(level, player, speaker, "head.lord", name(level, SparedFolk.LORD))));
		if (home(level, SparedFolk.HEAD)) {
			answers.add(new Answer(you("seen_you"), () -> tell(level, player, speaker, "head.home")));
		}
		menu(player, speaker, words("head"), answers);
	}

	/** The other you, who took the other side. */
	private static void other(ServerLevel level, ServerPlayer player, LivingEntity speaker, Standing now) {
		String side = now.side == Side.WEST ? "east" : "west";
		menu(player, speaker, words("other." + side), List.of(
			new Answer(you("other_why"), () -> tell(level, player, speaker, "other." + side + ".why")),
			new Answer(you("other_home"), () -> tell(level, player, speaker, "other." + side + ".home")),
			new Answer(you("other_nothing"), () -> tell(level, player, speaker, "other." + side + ".bye"))));
	}

	// ---------------------------------------------------------------- work, on either side

	private static void job(ServerLevel level, ServerPlayer player, LivingEntity speaker, Standing now, Side side, @org.jspecify.annotations.Nullable Answer more) {
		String who = side == Side.EAST ? "clerk" : "head";
		if (!now.job.isEmpty()) {
			if (now.job.equals("foundry")) {
				if (SparedFoundry.parts(player) >= SparedFoundry.WANTS) {
					SparedFoundry.hand(player);
					SparedLaw.done(player, side);
					tell(level, player, speaker, "head.foundry.paid");
				} else {
					menu(player, speaker, words("head.foundry.left", SparedFoundry.WANTS - SparedFoundry.parts(player)), List.of(new Answer(you("band"), () ->
						tell(level, player, speaker, SparedFoundry.band(level, player) ? "head.foundry.band" : "head.foundry.nobody")), new Answer(you("bye"), () -> {
						})));
				}
				return;
			}
			boolean bread = now.job.equals("bread");
			if (bread ? count(player) >= LOAVES : SparedLaw.left(now) == 0) {
				if (bread) {
					spend(player);
				}
				SparedLaw.done(player, side);
				tell(level, player, speaker, who + ".paid");
			} else {
				tell(level, player, speaker, who + "." + now.job + ".left", bread ? LOAVES : SparedLaw.left(now));
			}
			return;
		}
		List<Answer> answers = new ArrayList<>();
		if (SparedLaw.work(level, player)) {
			answers.add(new Answer(you("road"), () -> {
				SparedLaw.take(player, "road");
				tell(level, player, speaker, who + ".road");
			}));
			if (side == Side.WEST) {
				answers.add(new Answer(you("bread"), () -> {
					SparedLaw.take(player, "bread");
					tell(level, player, speaker, "head.bread", LOAVES);
				}));
				answers.add(new Answer(you("foundry"), () -> {
					SparedLaw.take(player, "foundry");
					menu(player, speaker, words("head.foundry", SparedFoundry.WANTS), List.of(new Answer(you("band"), () ->
						tell(level, player, speaker, SparedFoundry.band(level, player) ? "head.foundry.band" : "head.foundry.nobody")),
						new Answer(you("alone"), () -> tell(level, player, speaker, "head.foundry.alone"))));
				}));
			}
		}
		if (more != null) {
			answers.add(more);
		}
		answers.add(new Answer(you("bye"), () -> {
		}));
		menu(player, speaker, words(who + (SparedLaw.work(level, player) ? ".work" : ".rest")), answers);
	}

	private static int count(ServerPlayer player) {
		int n = 0;
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			ItemStack stack = player.getInventory().getItem(i);
			n += stack.is(Items.BREAD) ? stack.getCount() : 0;
		}
		return n;
	}

	private static void spend(ServerPlayer player) {
		int left = LOAVES;
		for (int i = 0; i < player.getInventory().getContainerSize() && left > 0; i++) {
			ItemStack stack = player.getInventory().getItem(i);
			if (stack.is(Items.BREAD)) {
				int n = Math.min(left, stack.getCount());
				stack.shrink(n);
				left -= n;
			}
		}
	}

	// ---------------------------------------------------------------- words

	static Component words(String key, Object... with) {
		return Component.translatable(SAYS + key, with);
	}

	private static Component you(String key, Object... with) {
		return Component.translatable(YOU + key, with);
	}

	static void tell(ServerLevel level, ServerPlayer player, LivingEntity speaker, String key, Object... with) {
		Speech.tell(level, speaker, player, words(key, with), Speech.WHITE);
	}

	private static void menu(ServerPlayer player, LivingEntity speaker, Component words, List<Answer> answers) {
		SparedPeople.ask(player, speaker, words, answers.stream().map(Answer::words).toList(), pick -> {
			if (pick >= 0 && pick < answers.size()) {
				answers.get(pick).then().run();
			}
		});
	}

	/** What {@code id}, one of the two in charge, is called. */
	static Component name(ServerLevel level, String id) {
		CompoundTag who = SparedBook.person(level, id);
		String name = who.getStringOr("name", SparedKnown.from(level, id).getStringOr("name", ""));
		return name.isEmpty() ? words("name." + id) : Component.literal(name);
	}

	/** Whether {@code id} has the face of somebody from home. */
	private static boolean home(ServerLevel level, String id) {
		return SparedBook.person(level, id).getBooleanOr("known", false);
	}
}
