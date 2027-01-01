package com.jaymoskingdoms.mixin.mca;

import com.jaymoskingdoms.DialogueCue;
import com.jaymoskingdoms.Audiences;
import com.jaymoskingdoms.Careers;
import com.jaymoskingdoms.EmberHugs;
import com.jaymoskingdoms.Emigrants;
import com.jaymoskingdoms.FightPit;
import com.jaymoskingdoms.GiftTales;
import com.jaymoskingdoms.Handshakes;
import com.jaymoskingdoms.HermitAlchemy;
import com.jaymoskingdoms.Hermits;
import com.jaymoskingdoms.Introductions;
import com.jaymoskingdoms.Languages;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.Prejudice;
import com.jaymoskingdoms.Recollections;
import com.jaymoskingdoms.Rulers;
import com.jaymoskingdoms.SharedHistory;
import com.jaymoskingdoms.ShipTalk;
import com.jaymoskingdoms.SkinTones;
import com.jaymoskingdoms.Tails;
import com.jaymoskingdoms.VillagerHeritage;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.conczin.mca.entity.VillagerEntityMCA;
import net.conczin.mca.resources.Dialogues;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * (0.5.44) Chatting with a newcomer or an immigrant: now and then they talk about where their family is from
 * ({@link SkinTones#ORIGIN}) instead of MCA's own small talk. Said the way MCA says a line with no follow-up question.
 * (0.5.62) A floating island's hermit ({@link Hermits}) mostly talks of why they live up there.
 * (0.7.10) "Explain your tail" ({@link Tails}): the villager understands the Z Fighter is no monster.
 * (0.7.20) A foreigner ({@link Languages}) gets a shrug for anything that takes words ({@link Languages#simpleDialogue}).
 * "Ask about their blood" ({@link VillagerHeritage#ANSWER}), and now and then in a chat: what blood they are, and a
 * Warrior-born why there's no tail to see.
 * (0.7.109) What they remember of you ({@link Recollections}): how a chat, joke, story, hug, flirt or kiss went is
 * remembered; one who bears you too much ill will won't have any of it; and in a chat they bring up what they
 * remember and haven't said yet.
 * (0.7.102) A hug where one of you is Emberborn and the other has no fire resistance ({@link EmberHugs}): whoever isn't
 * safe is burned and pulls away, and the villager says so.
 * (0.7.138) "Seek an audience" ({@link Rulers#ANSWER}) with a villager ruler: as with a folk ruler. (0.7.184) Asked of a
 * realm's guard, he takes you to the ruler ({@link Audiences}).
 * (0.7.180) "Ask their name" ({@link Introductions#ANSWER}): they tell you (a ruler with their title), and their
 * nametag shows for you from then on.
 * (0.7.221) A chat, joke, story, hug, flirt or kiss with one who looks down on your blood wins fewer hearts ({@link Prejudice#hearts}).
 * (0.7.221) In a chat, one who moved here tells where from and why; one of a settlement away from any kingdom, of their
 * family's leaving ({@link Emigrants#tell}).
 * (0.7.204) "Offer a handshake" ({@link Introductions#HANDSHAKE}, needs no words): they may take it ({@link Handshakes#offerTo}).
 * (0.7.230) The stranger page's Introduce ({@link Introductions#INTRODUCE}): asks their name, or offers a handshake without a shared tongue.
 * (0.7.227) "Ask about their power" ({@link GiftTales#ANSWER}): they tell of it, and it's on your MCA screen from then.
 * (0.7.246) Opening the menu on a shipmate, or on one who knows how your story started ({@link com.jaymoskingdoms.StoryTalk}): they say so, never MCA's stranger's greeting.
 * (0.7.332) "Accuse someone here" with a priest ({@link com.jaymoskingdoms.night.vampires.Accusations}).
 * (0.7.254) "Thank them", "Apologise", "Clear the air", "Ask how they are" ({@link SharedHistory}): what your history with them calls for.
 * Andy (2026-11-27): the talk wheel's first spoke answers what they just said ({@link com.jaymoskingdoms.Replies}); they answer back.
 * (0.7.397) Opening the menu on an outlaw ({@link com.jaymoskingdoms.Outlaws}): a curt word, never MCA's stranger's welcome.
 * (0.7.424) Held down on the execution hold for questioning ({@link com.jaymoskingdoms.Questioning}): the questions only.
 * (0.7.405) Opening it on a Z Fighter character ({@link com.jaymoskingdoms.ZFighterFolk}): a line of their own, likewise.
 * (2026-11-19) Opening it on an old druid ({@link com.jaymoskingdoms.Groves}): who she is, her grove, and her want, likewise.
 * (0.7.597) Opening it on one wary of you ({@link Introductions#wary}): the cold word they'd give for your name, likewise
 * (once a day: after that a look, {@link Introductions#waryOpening}). Opening it on one who turned their back on you for
 * asking again ({@link Introductions#shuns}): it closes, and costs hearts ({@link Introductions#shunned}).
 * (0.7.380) Opening the menu just after something passed between you (carried out, got up, a monster drawn off, a blow):
 * they open with that ({@link Recollections#opening}).
 * Opening it on one still shaken from crying out ({@link com.jaymoskingdoms.Outcry}): they bring that up first.
 * (0.7.340) "Speak of the rescue" ({@link com.jaymoskingdoms.Captives#ANSWER}): a guard of a town that owes you says what it means.
 * (0.7.220) "Talk about work" ({@link Careers#ANSWER}): their town's jobs, your orders, your work there ({@link Careers#talk}).
 * (0.7.270) Asked of a ship's crew ({@link ShipTalk#talk}): your berth aboard, her voyage, your lay.
 * (0.7.319) Asked of one of Powers' Z Fighter characters ({@link com.jaymoskingdoms.ZFighterFolk}): their talk screen; "Talk
 * about training" with a town's Z Fighter master, too.
 */
@Mixin(Dialogues.class)
abstract class McaDialogueMixin {
	/** (0.7.109) The talk that's remembered by how it went (MCA's question for each), and the main menu's answers a grudge refuses. */
	@Unique
	private static final Set<String> SOCIAL = Set.of("chat", "joke", "story", "hug", "flirt", "kiss");
	/** (0.7.109) "villager/player" → their hearts as an answer to one of those began (to see how it went). */
	@Unique
	private static final Map<String, Integer> BEFORE = new HashMap<>();

	@Inject(method = "selectAnswer", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$homeTalk(VillagerEntityMCA villager, ServerPlayer player, String question, String answer, CallbackInfo ci) {
		if ("main".equals(question)) {
			// (letterbox cutscene) the player picked an answer: they're speaking now
			DialogueCue.cue(player, villager, DialogueCue.Speaker.PLAYER);
		}
		if ("main".equals(question) && com.jaymoskingdoms.Conversations.GOODBYE.equals(answer)) {
			// (Andy 2026-11-27) "Take your leave": the player ends the talk; they bid you goodbye (in their tongue's
			// gestures if you share none) and that's the end of it
			com.jaymoskingdoms.Conversations.goodbye(player, villager);
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if ("root".equals(question) && McaCompat.nightkinOpening(villager, player)) {
			// the Elder's offer to one of the Nightborn: he says it, and only its two answers show (NightbornBlood)
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.night.vampires.NightbornBlood.ANSWERS.contains(answer)) {
			// a neck bared, or a back turned
			com.jaymoskingdoms.night.vampires.NightbornBlood.answered(player, villager, answer);
			ci.cancel();
			return;
		}
		if ("root".equals(question) && McaCompat.shunOpening(villager, player)) {
			// one who turned their back on you for pestering them won't talk yet (Introductions#shunned)
			com.jaymoskingdoms.Conversations.refusedTalk(player, villager);
			ci.cancel();
			return;
		}
		if ("root".equals(question) && McaCompat.questioningOpening(villager, player)) {
			// (0.7.424) held down for questioning: they beg or glare, and only the questions show
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.Questioning.ANSWERS.contains(answer)) {
			// (0.7.424) a question, a threat, let go or finished ({@link com.jaymoskingdoms.Questioning})
			com.jaymoskingdoms.Questioning.select(player, villager, answer);
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.Questioning.active(player, villager)) {
			// held down for questioning, only the questions are answered: anything else on the menu (a stranger's Confront, in
			// the 2026-12-12 clip) is no talk to have with someone in a choke hold; the questions are put back up
			McaCompat.questioningOpening(villager, player);
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.OpenTopics.isAnswer(answer)) {
			// (Andy 2026-12-09) an answer to what's open between you ("Who let you in?"): their reply, then back to the wheel
			com.jaymoskingdoms.OpenTopics.answer(player, villager, answer);
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if ("root".equals(question)) {
			// (a new talk: "Is that so?" is about what they open it with, not the last one: GoOn)
			com.jaymoskingdoms.GoOn.opened(villager, player, null);
		}
		if ("root".equals(question) && (McaCompat.visitOpening(villager, player) || McaCompat.cutOpening(villager, player) || McaCompat.afterTalkOpening(villager, player) || McaCompat.threadOpening(villager, player) || McaCompat.topicOpening(villager, player) || McaCompat.bubbleOpening(villager, player) || McaCompat.keeperOpening(villager, player) || McaCompat.dealingOpening(villager, player) || McaCompat.outcryOpening(villager, player)
			|| McaCompat.storyOpening(villager, player)
			|| McaCompat.outlawOpening(villager, player) || McaCompat.zfighterOpening(villager, player)
			|| McaCompat.druidOpening(villager, player) || McaCompat.rangerOpening(villager, player) || McaCompat.smallTalkOpening(villager, player) || McaCompat.temperOpening(villager, player) || McaCompat.forwardOpening(villager, player)
			|| McaCompat.waryOpening(villager, player) || McaCompat.matterOpening(villager, player))) {
			// one who came to see you about something: that, before all else; (Andy 2026-12-10) a talk cut from outside they never came back to: why it stopped; (Andy's pick c1) just after
			// a talk with you: what it was about (AfterTalks);
			// (0.7.380) just after something passed between you: they open with that; (0.7.246) a shipmate, or one who knows
			// how your story started: they open with that, and never as to a stranger; (0.7.397) an outlaw: a curt word;
			// (0.7.405) a Z Fighter character: a line of their own; (0.7.597) one wary of you: the same cold word as for your name;
			// a ruin keeper: the next tale of their city; one still shaken from crying out: what it was (Outcry)
			// (Andy's picks b3, b4) just after they said something to you: that line, no new greeting; a matter open
			// between you (a faint, a revive, an offer, a quest): a plain word, not MCA's remark on the weather or the hour
			// (Andy 2026-12-15) something on their mind with you (TalkThreads): its step, its answers first on Reply; and with
			// nothing else, now and then, small talk about what's going on round them (SmallTalk)
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.Pedlars.WARES_ANSWER.equals(answer)) {
			// (0.7.425) a pedlar's wares
			villager.getInteractions().stopInteracting();
			com.jaymoskingdoms.Pedlars.trade(player, villager);
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.Pedlars.MOOD_ANSWER.equals(answer) && Languages.understands(player, villager)) {
			// (0.7.425) how his tribe takes to you, as the pedlar puts it
			villager.sendChatMessage(com.jaymoskingdoms.Pedlars.mood(player, villager), player);
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if ("main".equals(question) && (com.jaymoskingdoms.SwornCaptains.SPY_ANSWER.equals(answer) || com.jaymoskingdoms.SwornCaptains.RAID_ANSWER.equals(answer))
			&& com.jaymoskingdoms.SwornCaptains.takesOrders(player, villager)) {
			// (0.7.433) a sworn captain sent off spying on his old tribe, or to raid it
			villager.sendChatMessage(com.jaymoskingdoms.SwornCaptains.order(player, villager, answer), player);
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.Captains.PEDLAR_ANSWER.equals(answer) && Languages.understands(player, villager)) {
			// (0.7.431) what the pedlar's heard of the tribe's captains, for a few emeralds
			villager.sendChatMessage(com.jaymoskingdoms.Captains.pedlarTells(player, villager), player);
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.FarPlaces.ANSWER.equals(answer) && Languages.understands(player, villager)
			&& com.jaymoskingdoms.FarPlaces.offers(player, villager)) {
			// a far place: the way to the island cathedral asked, or the way to Ernmore sold
			villager.sendChatMessage(com.jaymoskingdoms.FarPlaces.answer(player, villager), player);
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.HavenGates.VOUCH_ANSWER.equals(answer) && Languages.understands(player, villager)
			&& com.jaymoskingdoms.HavenGates.offers(player, villager)) {
			// (0.7.438) asked to vouch for a human at their haven's gate: a token, if they think well enough of you
			villager.sendChatMessage(com.jaymoskingdoms.HavenGates.vouch(player, villager), player);
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.Trials.ANSWER.equals(answer) && Languages.understands(player, villager)) {
			// (0.7.429) asked to see the king: a trial is set
			villager.sendChatMessage(com.jaymoskingdoms.Trials.ask(player, villager), player);
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.Pedlars.TRIBUTE_ANSWER.equals(answer)) {
			// (0.7.425) emeralds toward the tribe's grudge
			villager.sendChatMessage(com.jaymoskingdoms.Tribes.tribute(player, villager), player);
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.Withholding.is(answer)) {
			// (Andy's refusal picks, 2026-12-17) one who kept their name: Let it be, What do I call you?, What would it take?...
			com.jaymoskingdoms.Withholding.Said said = com.jaymoskingdoms.Withholding.pick(player, villager, answer);
			if (said.line() != null && said.carryOn()) {
				McaCompat.withheldMain(villager, player, said.line());
			} else if (said.line() != null) {
				villager.sendChatMessage(said.line(), player);
			}
			ci.cancel();
			return;
		}
		if ("main".equals(question) && (Introductions.INTRODUCE.equals(answer) || com.jaymoskingdoms.IntroTones.is(answer))) {
			// (0.7.230) the stranger page's Introduce: their name if you share a tongue, else a hand held out (the screen stays
			// open, and fills in once you know them)
			// (Andy 2026-12-07) or the Friendly or Confront introduction (IntroTones)
			boolean confront = com.jaymoskingdoms.IntroTones.CONFRONT.equals(answer);
			if (!confront && Rulers.is(villager) && !Introductions.knows(player, villager) && Handshakes.bowTo(player, villager, true)) {
				// (0.7.504) to a ruler you bow (a bow needs no words): the screen closes for it and opens again after
				villager.getInteractions().stopInteracting();
			} else if (com.jaymoskingdoms.IntroTones.is(answer)) {
				Component said = com.jaymoskingdoms.IntroTones.pick(player, villager, answer);
				if (said != null) {
					villager.sendChatMessage(said, player);
				}
			} else if (Languages.understands(player, villager)) {
				villager.sendChatMessage(com.jaymoskingdoms.IntroTones.askName(player, villager), player);
			} else {
				Handshakes.offerTo(player, villager);
			}
			ci.cancel();
			return;
		}
		if (!Languages.simpleDialogue(question, answer) && !Languages.understands(player, villager)) {
			// (0.7.20) that takes words you don't share
			Languages.shrug(player, villager);
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if ("main".equals(question) && (SOCIAL.contains(answer) || com.jaymoskingdoms.Replies.is(answer)) && Recollections.refuses(villager, player)) {
			// (0.7.109) they remember too much ill of you for that
			villager.sendChatMessage(Component.translatable("recall.jaymoskingdoms.refuse." + villager.getRandom().nextInt(Recollections.REFUSALS),
				Recollections.nameTo(player, villager)), player);
			// (refusal hints) and the worst of it, or what they bear you
			com.jaymoskingdoms.RefusalHints.hintStanding(player, villager);
			// (Andy 2026-11-27) they refuse to talk to you: the talk ends here, not back on the wheel
			com.jaymoskingdoms.Conversations.refusedTalk(player, villager);
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.Replies.is(answer)) {
			// (Andy 2026-11-27) the first spoke: an answer to what they just said, and theirs back; then back to the wheel
			Component back = com.jaymoskingdoms.Replies.reply(player, villager, answer);
			villager.getInteractions().stopInteracting();
			if (back != null) {
				// (one that asks something back waits on your answer: TalkAsk)
				if (!com.jaymoskingdoms.TalkAsk.put(villager, player, back)) {
					villager.sendChatMessage(back, player);
				}
			} else {
				// (Andy 2026-12-09) their answer is an offer, with your answers to it: the talk box carries it
				com.jaymoskingdoms.Replies.offer(player, villager);
			}
			ci.cancel();
			return;
		}
		if ("main".equals(question) && (com.jaymoskingdoms.StoneTrims.ANSWER.equals(answer) || com.jaymoskingdoms.StoneTrims.ANSWER_BARK.equals(answer))) {
			// (heritage faces, 2026-12-11) "Trim my stone": they chip a stage off you, a mason for a coin if they don't know you
			// well; "Trim my bark" the same for a Dryad, a woodsman for the coin
			villager.getInteractions().stopInteracting();
			villager.sendChatMessage(com.jaymoskingdoms.StoneTrims.byTalk(player, villager, com.jaymoskingdoms.StoneTrims.ANSWER_BARK.equals(answer)), player);
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.Talks.ANSWER.equals(answer)) {
			// (0.7.523) "Have a word": a short talk on the talk screen, or nothing much to say today
			villager.getInteractions().stopInteracting();
			if (!com.jaymoskingdoms.Talks.open(player, villager, false)) {
				villager.sendChatMessage(com.jaymoskingdoms.Talks.nothing(player, villager), player);
			}
			ci.cancel();
			return;
		}
		if ("main".equals(question) && "chat".equals(answer) && com.jaymoskingdoms.Talks.canChatTalk(player, villager)) {
			// (0.7.523) now and then a chat turns into a talk (close MCA's screen first, then open ours)
			villager.getInteractions().stopInteracting();
			if (com.jaymoskingdoms.Talks.openFromChat(player, villager)) {
				ci.cancel();
				return;
			}
		}
		if ("main".equals(question) && "hug".equals(answer)) {
			// (0.7.102) an Emberborn is too hot to hold without fire resistance (either of you)
			LivingEntity burned = EmberHugs.burned(player, villager);
			if (burned != null) {
				EmberHugs.burn((ServerLevel) villager.level(), burned == player ? villager : player, burned);
				villager.sendChatMessage(player, burned == player ? "dialogue.chat.jaymoskingdoms.ember_hug_you" : "dialogue.chat.jaymoskingdoms.ember_hug_me");
				villager.getInteractions().stopInteracting();
				ci.cancel();
				return;
			}
		}
		if ("main".equals(question) && Tails.ANSWER.equals(answer)) {
			// (0.7.10) a Z Fighter tells them about the tail: they understand, and fear it no more
			if (Tails.canExplain(player, villager)) {
				villager.sendChatMessage(player, "dialogue.chat.jaymoskingdoms.tail_explained");
				Tails.explain(player, villager);
			}
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.TakenHome.ANSWER.equals(answer)) {
			// (Andy 2026-12-25) you tell them you were taken: they hear you out on the talk screen (TakenHome)
			if (!com.jaymoskingdoms.TakenHome.tellInTalk(player, villager)) {
				villager.getInteractions().stopInteracting();
			}
			ci.cancel();
			return;
		}
		if ("main".equals(question) && Rulers.ANSWER.equals(answer)) {
			// (0.7.138) an audience with a villager ruler (the talk ends for it)
			com.jaymoskingdoms.Conversations.ends(player, villager);
			villager.getInteractions().stopInteracting();
			if (Rulers.is(villager)) {
				Rulers.audience(player, villager);
			} else {
				// (0.7.184) a guard walks you to the ruler
				Audiences.request(player, villager);
			}
			ci.cancel();
			return;
		}
		if ("main".equals(question) && (com.jaymoskingdoms.TemperamentWays.BUSINESS.equals(answer) || com.jaymoskingdoms.TemperamentWays.NO_BUSINESS.equals(answer))) {
			// (temperament picks) a suspicious one asked your business first
			villager.getInteractions().stopInteracting();
			com.jaymoskingdoms.TemperamentWays.business(player, villager, com.jaymoskingdoms.TemperamentWays.BUSINESS.equals(answer));
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.TemperamentWays.PAY_NEWS.equals(answer)) {
			// (temperament picks) a greedy one's news, for coin
			villager.getInteractions().stopInteracting();
			com.jaymoskingdoms.TemperamentWays.payNews(player, villager);
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.TemperamentWays.FEUD_DUEL.equals(answer)) {
			// (temperament picks) a brave one who minds your blood: a fair fight settles it
			villager.getInteractions().stopInteracting();
			com.jaymoskingdoms.TemperamentWays.duel(player, villager);
			ci.cancel();
			return;
		}
		if ("main".equals(question) && Introductions.HANDSHAKE.equals(answer)) {
			// (0.7.204) a hand held out: they think it over, and take it or don't
			villager.getInteractions().stopInteracting();
			Handshakes.offerTo(player, villager);
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.ForestRangers.ANSWERS.contains(answer)) {
			// (Andy, 2026-12-01) a forest ranger's own: a lesson, their trade, a leaf cloak, a bone charm; then back to the wheel
			villager.getInteractions().stopInteracting();
			com.jaymoskingdoms.ForestRangers.answered(player, villager, answer, words -> villager.sendChatMessage(words, player));
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.fieldguide.FieldGuideTies.WILD_ANSWER.equals(answer)) {
			// (Field Guide) a grove's old druid writes in the pages of the beasts round her grove; then back to the wheel
			villager.getInteractions().stopInteracting();
			villager.sendChatMessage(com.jaymoskingdoms.fieldguide.FieldGuideTies.taught(player, villager, com.jaymoskingdoms.fieldguide.FieldGuideTies.DRUID_WORD), player);
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.FisherTalk.ANSWER.equals(answer)) {
			// Powers' fishing: the fisherman's screen (selling fish by weight, the contest, the water's legend)
			villager.getInteractions().stopInteracting();
			com.jaymoskingdoms.FisherTalk.talk(player, villager);
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.ShipRounds.ANSWER.equals(answer)) {
			// anyone aboard a crewed ship: where she is bound, which way, how far and when she sails; then back to the wheel
			villager.getInteractions().stopInteracting();
			com.jaymoskingdoms.ShipRounds.answer(player, villager, words -> villager.sendChatMessage(words, player));
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.WhatHere.ANSWER.equals(answer)) {
			// one with no work to speak of, asked what they're doing here; then back to the wheel
			villager.getInteractions().stopInteracting();
			villager.sendChatMessage(com.jaymoskingdoms.WhatHere.answer(player.level(), villager), player);
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.TideTables.ANSWER.equals(answer)) {
			// (Solar day 8) a Tideborn elder asked about the tides: a written tide table, or why not
			villager.getInteractions().stopInteracting();
			com.jaymoskingdoms.TideTables.answer(player, villager, words -> villager.sendChatMessage(words, player));
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.StarFolk.ANSWER.equals(answer)) {
			// (0.7.384) asked about the stars: a few words about the sky, and the star charts for sale on the talk screen
			villager.getInteractions().stopInteracting();
			com.jaymoskingdoms.StarFolk.talk(player, villager);
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.ManaFolk.ANSWER.equals(answer)) {
			// (0.7.244) asked about their magic: how strong it is, and how it measures against yours
			com.jaymoskingdoms.ManaFolk.answer(player, villager, words -> villager.sendChatMessage(words, player));
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if ("main".equals(question) && HermitAlchemy.ANSWER.equals(answer)) {
			// (0.7.215) a hermit asked about alchemy: eager words and a hint at what to try next
			if (villager.level() instanceof net.minecraft.server.level.ServerLevel level) {
				HermitAlchemy.answer(level, player, words -> villager.sendChatMessage(words, player));
			}
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if ("main".equals(question) && Careers.ANSWER.equals(answer)) {
			// (0.7.220) a talk about work: what their town has for you; (0.7.270) aboard ship, your berth and her voyage
			villager.getInteractions().stopInteracting();
			if (com.jaymoskingdoms.ZFighterFolk.is(villager)) {
				// (0.7.319) one of Powers' Z Fighter characters: what they have for you, on the talk screen
				com.jaymoskingdoms.ZFighterFolk.talk(player, villager);
			} else if (ShipTalk.offersWork(villager)) {
				ShipTalk.talk(player, villager);
			} else {
				Careers.talk(player, villager);
			}
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.ZFighterFolk.TRAINING.equals(answer)) {
			// (0.7.319) a town's Z Fighter master: lessons, the sagas and their jobs, on the talk screen
			villager.getInteractions().stopInteracting();
			com.jaymoskingdoms.ZFighterFolk.talk(player, villager);
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.ValorFolk.TALE.equals(answer)) {
			// (0.7.361) asked about the Valor you saw: how it woke, and how long it took
			villager.sendChatMessage(com.jaymoskingdoms.ValorFolk.tale(player, villager), player);
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.ValorFolk.SPAR.equals(answer)) {
			// (0.7.361) a spar with a Valor villager who's told you their tale
			villager.getInteractions().stopInteracting();
			com.jaymoskingdoms.ValorFolk.startSpar(player, villager);
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.night.vampires.BloodAsk.ANSWER.equals(answer)) {
			// (Night's Blood) a vampire asks a villager who knows or half-knows what they are for a drink: paid, or refused
			villager.sendChatMessage(com.jaymoskingdoms.night.vampires.BloodAsk.ask(player, villager), player);
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if ("main".equals(question) && GiftTales.ANSWER.equals(answer)) {
			// (0.7.227) asked about the power you saw: what they say of it
			villager.sendChatMessage(GiftTales.ask(player, villager), player);
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.night.vampires.OldBlood.ANSWER.equals(answer)) {
			// (Night's Blood) a bargain with the Elder: a bottle of his blood for silver, or why not
			villager.sendChatMessage(com.jaymoskingdoms.night.vampires.OldBlood.bargain(player, villager), player);
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.night.vampires.Accusations.ANSWER.equals(answer)) {
			// (0.7.332) the nearest other player named to the priest, who tests them with holy water
			villager.getInteractions().stopInteracting();
			com.jaymoskingdoms.night.vampires.Accusations.accuse(player, villager);
			ci.cancel();
			return;
		}
		if ("main".equals(question) && (SharedHistory.THANK.equals(answer) || SharedHistory.THANK_FED.equals(answer))) {
			// (0.7.254) thanks for getting you up, or for walking you to the ruler
			villager.sendChatMessage(SharedHistory.thank(player, villager), player);
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if ("main".equals(question) && SharedHistory.APOLOGISE.equals(answer)) {
			// (0.7.254) sorry for the latest wrong they hold against you: taken, or not
			villager.sendChatMessage(SharedHistory.apologise(player, villager), player);
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if ("main".equals(question) && SharedHistory.AIR.equals(answer)) {
			// (0.7.254) the shove, the search, the stop in the street, had out
			villager.sendChatMessage(SharedHistory.air(player, villager), player);
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.Crooks.ACCUSE_ANSWER.equals(answer)) {
			// (0.7.449) the one you think robbed you: the thief is confronted, anyone else takes it badly
			villager.getInteractions().stopInteracting();
			com.jaymoskingdoms.Crooks.accuse(player, villager);
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.ComingOver.ANSWER.equals(answer)) {
			// (0.7.449) why they came over to you: in their words, or (no shared tongue) their hands
			Component why = com.jaymoskingdoms.ComingOver.ask(player, villager);
			if (Languages.understands(player, villager)) {
				villager.sendChatMessage(why, player);
			} else {
				player.sendSystemMessage(why.copy().withStyle(net.minecraft.ChatFormatting.GRAY, net.minecraft.ChatFormatting.ITALIC));
			}
			com.jaymoskingdoms.ComingOver.answered(player, villager);
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.equestrian.HorseRevival.ANSWER.equals(answer)) {
			// (Andy, 2026-11-12) a horse raised from its mane lock
			villager.getInteractions().stopInteracting();
			com.jaymoskingdoms.equestrian.HorseRevival.open(player, villager);
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.RubberNewborns.ANSWER.equals(answer)) {
			// (Andy, 2026-11-24) a newborn Rubber-folk's request: take it to a town, or point the way
			villager.getInteractions().stopInteracting();
			com.jaymoskingdoms.RubberNewborns.open(player, villager);
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.StormChasers.ANSWER.equals(answer)) {
			// (Disasterpiece picks, n-chaser) the storm-chaser's sky reading, and what storms leave behind
			villager.getInteractions().stopInteracting();
			com.jaymoskingdoms.StormChasers.talk(player, villager);
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.world.hunters.HuntTalk.ANSWER.equals(answer)) {
			// (Hunter's Road) a monster contract's questions, answers and fee
			villager.getInteractions().stopInteracting();
			com.jaymoskingdoms.world.hunters.HuntTalk.open(player, villager);
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.Banks.ANSWER.equals(answer)) {
			// (Andy, 2026-11-23) banking at the counter
			villager.getInteractions().stopInteracting();
			com.jaymoskingdoms.Banks.open(player, villager);
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.equestrian.HorseKit.ANSWER.equals(answer)) {
			// (Andy, 2026-11-14) the court wizard's enchanted tack
			villager.getInteractions().stopInteracting();
			com.jaymoskingdoms.equestrian.HorseKit.open(player, villager);
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.TalkErrands.ANSWER.equals(answer)) {
			// (Andy, 2026-11-12) festivals, war parties, plots and couriers, on a talk screen
			villager.getInteractions().stopInteracting();
			com.jaymoskingdoms.TalkErrands.open(player, villager);
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.Mourning.ANSWER.equals(answer)) {
			// (Andy, 2026-11-12) a companion they buried, brought up
			villager.sendChatMessage(com.jaymoskingdoms.Mourning.tale(player, villager), player);
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if ("main".equals(question) && SharedHistory.ASK_AFTER.equals(answer)) {
			// (0.7.254) one you saved, freed or brought home: how they are
			villager.sendChatMessage(SharedHistory.askAfter(player, villager), player);
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.Captives.ANSWER.equals(answer)) {
			// (0.7.340) a guard of a town that owes you for one you brought home: what that buys you there
			villager.sendChatMessage(com.jaymoskingdoms.Captives.speakOf(player, villager), player);
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.forms.GuardDrills.ANSWER.equals(answer)) {
			// (0.7.381) a veteran guard sets today's drill (Weapon Forms)
			com.jaymoskingdoms.forms.GuardDrills.offer(player, villager);
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.player.training.DisciplineTeachers.ANSWER.equals(answer)) {
			// (defence disciplines) a teacher opens the discipline you lack, for a fee
			com.jaymoskingdoms.player.training.DisciplineTeachers.teach(player, villager);
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.player.training.BoxingTeachers.ANSWER.equals(answer)) {
			// a boxing teacher: a task, a style learned, or how you stand (Jaymo's Powers' fist styles)
			com.jaymoskingdoms.player.training.BoxingTeachers.teach(player, villager);
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.forms.Schools.ANSWER.equals(answer)) {
			// (0.7.384) a school master: join, a lesson, or how you stand (Weapon Forms)
			com.jaymoskingdoms.forms.Schools.talk(player, villager);
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.forms.Duels.ANSWER.equals(answer)) {
			// (0.7.385) a student (or a master) takes up an honour duel, or is challenged to one
			com.jaymoskingdoms.forms.Duels.offer(player, villager);
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.forms.WizardTrials.ANSWER.equals(answer)) {
			// (0.7.384) a court wizard sets today's trial (Weapon Forms)
			com.jaymoskingdoms.forms.WizardTrials.offer(player, villager);
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.forms.Bouts.ANSWER.equals(answer)) {
			// (0.7.385) the bout master at a festival draws the bracket
			com.jaymoskingdoms.forms.Bouts.offer(player, villager);
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if ("main".equals(question) && Introductions.ANSWER.equals(answer)) {
			// (0.7.180) asked their name: they say it, and you know it from now on
			// ((0.7.504) a ruler you've not met you bow to first, and they name themselves after: Handshakes#bowTo)
			if (!Rulers.is(villager) || Introductions.knows(player, villager) || !Handshakes.bowTo(player, villager, false)) {
				villager.sendChatMessage(Introductions.askName(player, villager), player);
			}
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if ("main".equals(question) && com.jaymoskingdoms.SolmeriKin.WHERE.equals(answer)) {
			// a Solmeri husband or wife: home with you, or back to Solmere
			villager.getInteractions().stopInteracting();
			com.jaymoskingdoms.SolmeriKin.move(player, villager);
			ci.cancel();
			return;
		}
		if ("main".equals(question) && VillagerHeritage.ANSWER.equals(answer)) {
			// asked about their blood: what they are (a Warrior-born: why there's no tail to see)
			String blood = VillagerHeritage.talkKey(villager);
			if (blood != null) {
				villager.sendChatMessage(player, blood);
			}
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if (!"chat.topic".equals(question)) {
			return;
		}
		if (villager.getRandom().nextFloat() < Recollections.CHAT_REMARK_CHANCE) {
			// (0.7.109) something they remember of you, and haven't said yet
			Component remark = Recollections.remark(villager, player, villager.getRandom());
			if (remark != null) {
				villager.sendChatMessage(remark, player);
				villager.getInteractions().stopInteracting();
				ci.cancel();
				return;
			}
		}
		{
			// (Andy 2026-12-03) one far from their land's climate misses it; or remarks how far the player is from theirs
			Component astray = com.jaymoskingdoms.OutOfPlace.chat(villager, player);
			if (astray != null) {
				villager.sendChatMessage(astray, player);
				villager.getInteractions().stopInteracting();
				ci.cancel();
				return;
			}
		}
		if (villager.getRandom().nextFloat() < VillagerHeritage.chatChance(villager)) {
			// now and then they talk of their blood
			String blood = VillagerHeritage.talkKey(villager);
			if (blood != null) {
				villager.sendChatMessage(player, blood);
				villager.getInteractions().stopInteracting();
				ci.cancel();
				return;
			}
		}
		if (Hermits.is(villager) && villager.level() instanceof net.minecraft.server.level.ServerLevel level) {
			// (0.7.215) a hermit can't keep from talking alchemy with someone who has started on it
			Component words = HermitAlchemy.chat(level, player, villager.getRandom());
			if (words != null) {
				villager.sendChatMessage(words, player);
				villager.getInteractions().stopInteracting();
				ci.cancel();
				return;
			}
		}
		// (0.7.547) one who knows of the heavens overhead hints at them, and never says it outright
		Component heavens = com.jaymoskingdoms.Heavens.chat(villager, player);
		if (heavens != null) {
			villager.sendChatMessage(heavens, player);
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		// (0.7.224) a pit fighter with wins to his name (a champion, a retired one) brags of them
		Component bout = FightPit.tell(villager, player);
		if (bout != null) {
			villager.sendChatMessage(bout, player);
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		// (0.7.221) one who moved here tells why; one of a settlement away from any kingdom, of their family's leaving
		Component moved = Emigrants.tell(villager, player);
		if (moved != null) {
			villager.sendChatMessage(moved, player);
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		if (Hermits.is(villager) && villager.getRandom().nextFloat() < Hermits.CHAT_CHANCE) {
			// (0.5.62) a floating island's hermit talks of why they're up there
			villager.sendChatMessage(player, "dialogue.chat.jaymoskingdoms.hermit_" + Hermits.story(villager));
			villager.getInteractions().stopInteracting();
			ci.cancel();
			return;
		}
		String kind = SkinTones.originTalk(villager);
		if (kind != null && villager.getRandom().nextFloat() < SkinTones.ORIGIN_TALK_CHANCE) {
			villager.sendChatMessage(player, "dialogue.chat.jaymoskingdoms." + kind, SkinTones.originLand(villager));
			villager.getInteractions().stopInteracting();
			ci.cancel();
		}
	}

	/** (0.7.109) Note their hearts as a chat, joke, story, hug, flirt or kiss begins (after anything above has had its say). */
	@Inject(method = "selectAnswer", at = @At("HEAD"))
	private void jaymoskingdoms$before(VillagerEntityMCA villager, ServerPlayer player, String question, String answer, CallbackInfo ci) {
		if (SOCIAL.contains(question)) {
			BEFORE.put(villager.getUUID() + "/" + player.getUUID(), villager.getVillagerBrain().getMemoriesForPlayer(player).getHearts());
		}
	}

	/** (0.7.109) And how it went: they remember it. */
	@Inject(method = "selectAnswer", at = @At("RETURN"))
	private void jaymoskingdoms$after(VillagerEntityMCA villager, ServerPlayer player, String question, String answer, CallbackInfo ci) {
		if (!SOCIAL.contains(question)) {
			return;
		}
		Integer before = BEFORE.remove(villager.getUUID() + "/" + player.getUUID());
		if (before != null) {
			int gained = villager.getVillagerBrain().getMemoriesForPlayer(player).getHearts() - before;
			// (0.7.221) one who looks down on your blood warms to you slower
			int taken = Prejudice.hearts(villager, player, gained) + com.jaymoskingdoms.player.faith.Faiths.hearts(villager, player, gained);
			// and one who sees mud on you warms to you slower
			taken = Math.min(gained, taken + com.jaymoskingdoms.Stench.hearts(villager, player, gained));
			if (taken > 0) {
				villager.getVillagerBrain().getMemoriesForPlayer(player).modHearts(-taken);
				gained -= taken;
			}
			// (0.7.509) The Truth's flock warm to one of their own sooner
			int warm = com.jaymoskingdoms.player.faith.Blessings.flockHearts(villager, player, gained) + com.jaymoskingdoms.player.faith.Faiths.kinHearts(villager, player, gained);
			if (warm > 0) {
				villager.getVillagerBrain().getMemoriesForPlayer(player).modHearts(warm);
				gained += warm;
			}
			// (Andy's pick E3) courting lands better with one who finds you attractive, worse with one who finds you ugly
			int court = com.jaymoskingdoms.Opinions.courting(villager, player, question, gained);
			if (court != 0) {
				villager.getVillagerBrain().getMemoriesForPlayer(player).modHearts(court);
				gained += court;
			}
			// (Andy's pick E13) a flirt or a kiss behind a spouse's back, or one lover too many, wears at purity
			com.jaymoskingdoms.Purity.courted(villager, player, question);
			Recollections.socialised(villager, player, question, gained);
		}
	}

	/** (letterbox cutscene) the villager answers back after the player's pick, or the idle chat loops around. */
	@Inject(method = "selectAnswer", at = @At("RETURN"))
	private void jaymoskingdoms$reply(VillagerEntityMCA villager, ServerPlayer player, String question, String answer, CallbackInfo ci) {
		if ("main".equals(question) || "chat.topic".equals(question)) {
			DialogueCue.cue(player, villager, DialogueCue.Speaker.VILLAGER);
		}
	}
}
