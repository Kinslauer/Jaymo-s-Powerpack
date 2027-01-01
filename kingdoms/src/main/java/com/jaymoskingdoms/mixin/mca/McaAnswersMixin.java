package com.jaymoskingdoms.mixin.mca;

import com.jaymoskingdoms.Audiences;
import com.jaymoskingdoms.Careers;
import com.jaymoskingdoms.GiftTales;
import com.jaymoskingdoms.HermitAlchemy;
import com.jaymoskingdoms.Hermits;
import com.jaymoskingdoms.Introductions;
import com.jaymoskingdoms.Languages;
import com.jaymoskingdoms.Rulers;
import com.jaymoskingdoms.SharedHistory;
import com.jaymoskingdoms.ShipTalk;
import com.jaymoskingdoms.Tails;
import com.jaymoskingdoms.VillagerHeritage;
import java.util.List;
import net.conczin.mca.entity.VillagerEntityMCA;
import net.conczin.mca.resources.data.dialogue.Question;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * (0.7.10) "Explain your tail" ({@link Tails#ANSWER}, added to MCA's {@code main} menu by our dialogue data) shows only
 * to a Warrior-born Z Fighter who hasn't yet told this villager, once they're close enough friends.
 * (0.7.138) "Seek an audience" ({@link Rulers#ANSWER}) shows only to a villager on a throne, (0.7.184) or a realm's guard.
 * (0.7.180) "Ask their name" ({@link Introductions#ANSWER}) shows only while you don't know it; (0.7.204) "Offer a
 * handshake" ({@link Introductions#HANDSHAKE}) too.
 * (0.7.215) "Ask about alchemy" ({@link HermitAlchemy#ANSWER}) shows only on a floating island's hermit.
 * (0.7.220) "Talk about work" ({@link Careers#ANSWER}) shows only on a grown villager of a settlement, (0.7.270) or one of a
 * ship's crew ({@link ShipTalk}).
 * (0.7.319) "Talk about work" also shows on Powers' Z Fighter characters ({@link com.jaymoskingdoms.ZFighterFolk}); "Talk
 * about training" only on a Z Fighter master.
 * (Solar day 8) "Ask about the tides" ({@link com.jaymoskingdoms.TideTables#ANSWER}) shows only on a Tideborn elder.
 * (0.7.384) "Ask about the stars" ({@link com.jaymoskingdoms.StarFolk#ANSWER}) shows only on a hermit or a stargazer.
 * (0.7.227) "Ask about their power" ({@link GiftTales#ANSWER}) shows only once you've seen their gift at work, until you ask.
 * (0.7.254) "Thank them", "Apologise", "Clear the air" and "Ask how they are" ({@link SharedHistory}) show only while
 * your history with them has something to take up; (0.7.380) only the one for the latest of it ({@link SharedHistory#current}).
 * (0.7.340) "Speak of the rescue" ({@link com.jaymoskingdoms.Captives#ANSWER}) shows only on a guard of a town that owes you a favour.
 * (0.7.454) "Seek an audience", a pedlar's wares, tribute and a sworn captain's orders moved to the Interact page
 * ({@link com.jaymoskingdoms.InteractActions}): never in the talk menu now.
 * (0.7.449) "Ask what's going on" ({@link com.jaymoskingdoms.ComingOver#ANSWER}) shows only on one who came over to you lately.
 * (0.7.449) "Accuse them of theft" ({@link com.jaymoskingdoms.Crooks#ACCUSE_ANSWER}) shows only after you've found you were robbed.
 * (0.7.555) On one of Powers' Z Fighter characters ({@link com.jaymoskingdoms.ZFighterFolk#keeps}) only their own menu, training,
 * a chat (and for a pilot or patrolman a joke and a story).
 * (Andy 2026-12-25) "I was taken" ({@link com.jaymoskingdoms.TakenHome#ANSWER}) shows only where you've an escape to tell.
 * (0.7.20) To a foreigner ({@link Languages}) a menu offers only what needs no words ({@link Languages#simpleDialogue}).
 */
@Mixin(Question.class)
abstract class McaAnswersMixin {
	@Inject(method = "getValidAnswers", at = @At("RETURN"))
	private void jaymoskingdoms$tail(ServerPlayer player, VillagerEntityMCA villager, CallbackInfoReturnable<List<String>> cir) {
		String name = ((Question)(Object)this).getName();
		if ("main".equals(name) && !com.jaymoskingdoms.TemperamentWays.awaitsBusiness(player, villager)) {
			// (temperament picks) only while a suspicious one waits to hear your business
			cir.getReturnValue().remove(com.jaymoskingdoms.TemperamentWays.BUSINESS);
			cir.getReturnValue().remove(com.jaymoskingdoms.TemperamentWays.NO_BUSINESS);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.TemperamentWays.sellsNews(player, villager)) {
			cir.getReturnValue().remove(com.jaymoskingdoms.TemperamentWays.PAY_NEWS);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.TemperamentWays.offersDuel(player, villager)) {
			cir.getReturnValue().remove(com.jaymoskingdoms.TemperamentWays.FEUD_DUEL);
		}
		if ("main".equals(name) && !Tails.canExplain(player, villager)) {
			cir.getReturnValue().remove(Tails.ANSWER);
		}
		if ("main".equals(name) && !VillagerHeritage.hasTale(villager)) {
			// a plain Heartlander has no blood to tell of
			cir.getReturnValue().remove(VillagerHeritage.ANSWER);
		}
		if ("main".equals(name) && !Rulers.is(villager) && !Audiences.canAsk(villager)) {
			// (0.7.138) only a ruler holds court; (0.7.184) a guard takes you to them
			cir.getReturnValue().remove(Rulers.ANSWER);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.TakenHome.offered(player, villager)) {
			// (Andy 2026-12-25) "I was taken" only to a guard, ruler or lord at home with an escape still to tell
			cir.getReturnValue().remove(com.jaymoskingdoms.TakenHome.ANSWER);
		}
		if ("main".equals(name) && com.jaymoskingdoms.Withholding.refused(player, villager)) {
			// (Andy's refusal picks n2) they've said no today: not asked again by mistake, only pressed
			cir.getReturnValue().remove(Introductions.ANSWER);
			cir.getReturnValue().remove(Introductions.HANDSHAKE);
		}
		if ("main".equals(name) && Introductions.knows(player, villager)) {
			// (0.7.180) you know their name already
			cir.getReturnValue().remove(Introductions.ANSWER);
			cir.getReturnValue().remove(Introductions.HANDSHAKE);
		}
		if ("main".equals(name) && !Careers.offersWork(villager) && !ShipTalk.offersWork(villager) && !com.jaymoskingdoms.ZFighterFolk.is(villager)) {
			// (0.7.220) only a grown villager of a settlement talks work; (0.7.270) or one of a ship's crew
			cir.getReturnValue().remove(Careers.ANSWER);
		}
		if ("main".equals(name)) {
			// (what you say for the two of them goes by where you both are) and only one with no work to speak of is asked
			// what they're doing here
			com.jaymoskingdoms.WhatHere.opens(player, villager);
			if (!com.jaymoskingdoms.WhatHere.canAsk(villager)) {
				cir.getReturnValue().remove(com.jaymoskingdoms.WhatHere.ANSWER);
			}
		}
		if ("main".equals(name) && !com.jaymoskingdoms.ZFighterFolk.trains(villager)) {
			// (0.7.319) only a Z Fighter master talks training
			cir.getReturnValue().remove(com.jaymoskingdoms.ZFighterFolk.TRAINING);
		}
		if ("main".equals(name) && !Hermits.is(villager)) {
			// (0.7.215) only the floating islands' hermits talk alchemy
			cir.getReturnValue().remove(HermitAlchemy.ANSWER);
		}
		if ("main".equals(name)) {
			// (Andy, 2026-12-01) a forest ranger's own answers, only on a ranger (the trade only to one with none, the charm
			// only with a bone in hand)
			for (String answer : com.jaymoskingdoms.ForestRangers.ANSWERS) {
				if (!com.jaymoskingdoms.ForestRangers.canAsk(player, villager, answer)) {
					cir.getReturnValue().remove(answer);
				}
			}
		}
		if ("main".equals(name) && !com.jaymoskingdoms.fieldguide.FieldGuideTies.canAskWild(villager)) {
			// (Field Guide) only a grove's old druid talks of the wild round her grove
			cir.getReturnValue().remove(com.jaymoskingdoms.fieldguide.FieldGuideTies.WILD_ANSWER);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.FisherTalk.canAsk(villager)) {
			// Powers' fishing: only a fisherman talks fish, the market and the contest
			cir.getReturnValue().remove(com.jaymoskingdoms.FisherTalk.ANSWER);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.FarPlaces.offers(player, villager)) {
			// only a priest is asked the way to the island cathedral, and only a mage or scholar sold the way to Ernmore
			cir.getReturnValue().remove(com.jaymoskingdoms.FarPlaces.ANSWER);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.ShipRounds.canAsk(villager)) {
			// only someone aboard a crewed ship is asked where she is bound
			cir.getReturnValue().remove(com.jaymoskingdoms.ShipRounds.ANSWER);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.TideTables.canAsk(villager)) {
			// (Solar day 8) only a Tideborn elder keeps the tide tables
			cir.getReturnValue().remove(com.jaymoskingdoms.TideTables.ANSWER);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.StarFolk.canAsk(villager)) {
			// (0.7.384) only a floating island's hermit or a stargazer talks of the stars (and sells their charts)
			cir.getReturnValue().remove(com.jaymoskingdoms.StarFolk.ANSWER);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.ManaFolk.canAsk(villager)) {
			// (0.7.244) only one who works magic talks of it
			cir.getReturnValue().remove(com.jaymoskingdoms.ManaFolk.ANSWER);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.ValorFolk.canAsk(player, villager)) {
			// (0.7.361) only a Valor you've seen
			cir.getReturnValue().remove(com.jaymoskingdoms.ValorFolk.TALE);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.ValorFolk.canSpar(player, villager)) {
			// (0.7.361) only one who's told you their tale, once you have Valor of your own
			cir.getReturnValue().remove(com.jaymoskingdoms.ValorFolk.SPAR);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.night.vampires.BloodAsk.canAsk(player, villager)) {
			// (Night's Blood) only a vampire, with a villager who knows or half-knows what they are
			cir.getReturnValue().remove(com.jaymoskingdoms.night.vampires.BloodAsk.ANSWER);
		}
		if ("main".equals(name) && !GiftTales.canAsk(player, villager)) {
			// (0.7.227) only a gift you've seen at work, and only until they've told you
			cir.getReturnValue().remove(GiftTales.ANSWER);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.equestrian.HorseRevival.canAsk(player, villager)) {
			// (Andy, 2026-11-12) a wizard or a necromancer, while you hold a mane lock
			cir.getReturnValue().remove(com.jaymoskingdoms.equestrian.HorseRevival.ANSWER);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.RubberNewborns.canAsk(villager)) {
			// (Andy, 2026-11-24) only a newborn Rubber-folk asks to be shown the way
			cir.getReturnValue().remove(com.jaymoskingdoms.RubberNewborns.ANSWER);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.StormChasers.canAsk(villager)) {
			// (Disasterpiece picks, n-chaser) only a storm-chaser talks storms
			cir.getReturnValue().remove(com.jaymoskingdoms.StormChasers.ANSWER);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.world.hunters.HuntTalk.canAsk(player, villager)) {
			// (Hunter's Road) only while a monster contract has something to ask of them
			cir.getReturnValue().remove(com.jaymoskingdoms.world.hunters.HuntTalk.ANSWER);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.Banks.canAsk(villager)) {
			// (Andy, 2026-11-23) a money-changer at a bank's counter
			cir.getReturnValue().remove(com.jaymoskingdoms.Banks.ANSWER);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.equestrian.HorseKit.canAsk(villager)) {
			// (Andy, 2026-11-14) only a court wizard sells enchanted tack
			cir.getReturnValue().remove(com.jaymoskingdoms.equestrian.HorseKit.ANSWER);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.TalkErrands.canAsk(villager)) {
			// (Andy, 2026-11-12) town business only with a realm's or a village's folk
			cir.getReturnValue().remove(com.jaymoskingdoms.TalkErrands.ANSWER);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.Mourning.canAsk(villager)) {
			// (Andy, 2026-11-12) only one who buried a companion speaks of their old adventures
			cir.getReturnValue().remove(com.jaymoskingdoms.Mourning.ANSWER);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.night.vampires.OldBlood.canAsk(player, villager)) {
			// (Night's Blood) only the Elder, and only to one who has seen enough of the other side
			cir.getReturnValue().remove(com.jaymoskingdoms.night.vampires.OldBlood.ANSWER);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.night.vampires.Accusations.canAccuse(player, villager)) {
			// (0.7.332) only a priest, with someone here to accuse
			cir.getReturnValue().remove(com.jaymoskingdoms.night.vampires.Accusations.ANSWER);
		}
		if ("main".equals(name)) {
			// (0.7.254) only what your history with them calls for; (0.7.380) and of that, only what answers the latest of it
			String current = SharedHistory.current(player, villager);
			if (SharedHistory.THANK.equals(current) && SharedHistory.fed(player, villager)) {
				// (Andy's f1, 2026-12-09) food or drink they handed you when you fainted: thanked for as that
				current = SharedHistory.THANK_FED;
			}
			for (String answer : List.of(SharedHistory.THANK, SharedHistory.THANK_FED, SharedHistory.APOLOGISE, SharedHistory.AIR,
				SharedHistory.ASK_AFTER)) {
				if (!answer.equals(current)) {
					cir.getReturnValue().remove(answer);
				}
			}
		}
		if ("main".equals(name) && !com.jaymoskingdoms.Crooks.canAccuse(player, villager)) {
			// (0.7.449) only while you've a theft to lay at someone's door, and not on one you've already accused
			cir.getReturnValue().remove(com.jaymoskingdoms.Crooks.ACCUSE_ANSWER);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.ComingOver.canAsk(player, villager)) {
			// (0.7.449) only one who came over to you lately
			cir.getReturnValue().remove(com.jaymoskingdoms.ComingOver.ANSWER);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.StoneTrims.canOffer(player, villager, false)) {
			// (heritage faces, 2026-12-11) only to a Stoneborn with stone to trim, from one who likes them or a mason
			cir.getReturnValue().remove(com.jaymoskingdoms.StoneTrims.ANSWER);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.StoneTrims.canOffer(player, villager, true)) {
			// (heritage faces) only to a Dryad with bark to trim, from one who likes them or a woodsman
			cir.getReturnValue().remove(com.jaymoskingdoms.StoneTrims.ANSWER_BARK);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.Talks.canOffer(player, villager)) {
			// (0.7.523) only when they have something to talk of
			cir.getReturnValue().remove(com.jaymoskingdoms.Talks.ANSWER);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.Captives.canSpeakOf(player, villager)) {
			// (0.7.340) only a guard of a town that owes you for one you brought home
			cir.getReturnValue().remove(com.jaymoskingdoms.Captives.ANSWER);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.forms.GuardDrills.canOffer(player, villager)) {
			// (0.7.381) only a veteran guard sets drills
			cir.getReturnValue().remove(com.jaymoskingdoms.forms.GuardDrills.ANSWER);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.player.training.DisciplineTeachers.canOffer(player, villager)) {
			// (defence disciplines) only a teacher of a discipline you lack offers to teach it
			cir.getReturnValue().remove(com.jaymoskingdoms.player.training.DisciplineTeachers.ANSWER);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.player.training.BoxingTeachers.canOffer(player, villager)) {
			// only one who teaches boxing speaks of the fist (the Fist school's master, elders and veteran guards of the peoples who box)
			cir.getReturnValue().remove(com.jaymoskingdoms.player.training.BoxingTeachers.ANSWER);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.forms.Schools.canTalk(player, villager)) {
			// (0.7.384) only a school master talks of the school
			cir.getReturnValue().remove(com.jaymoskingdoms.forms.Schools.ANSWER);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.forms.WizardTrials.canOffer(player, villager)) {
			// (0.7.384) only a court wizard (or a realm's necromancer) sets trials
			cir.getReturnValue().remove(com.jaymoskingdoms.forms.WizardTrials.ANSWER);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.forms.Duels.canOffer(player, villager)) {
			// (0.7.385) only a student of a school, or its master, fights an honour duel
			cir.getReturnValue().remove(com.jaymoskingdoms.forms.Duels.ANSWER);
		}
		if ("main".equals(name) && !com.jaymoskingdoms.forms.Bouts.canOffer(player, villager)) {
			// (0.7.385) only today's bout master of a realm at its festival
			cir.getReturnValue().remove(com.jaymoskingdoms.forms.Bouts.ANSWER);
		}
		if ("main".equals(name)) {
			// (0.7.425) a tribe's pedlar: his wares and the tribe's mood; tribute to a chief or the pedlar, owing a grudge
			if (!com.jaymoskingdoms.Pedlars.pedlar(villager)) {
				cir.getReturnValue().remove(com.jaymoskingdoms.Pedlars.WARES_ANSWER);
				cir.getReturnValue().remove(com.jaymoskingdoms.Pedlars.MOOD_ANSWER);
			}
			if (!com.jaymoskingdoms.SwornCaptains.takesOrders(player, villager)) {
				// (0.7.433) only a captain sworn to you, at your side, is sent spying or raiding
				cir.getReturnValue().remove(com.jaymoskingdoms.SwornCaptains.SPY_ANSWER);
				cir.getReturnValue().remove(com.jaymoskingdoms.SwornCaptains.RAID_ANSWER);
			}
			if (!com.jaymoskingdoms.Captains.pedlarHears(villager)) {
				// (0.7.431) only a tribe's pedlar has heard of its captains
				cir.getReturnValue().remove(com.jaymoskingdoms.Captains.PEDLAR_ANSWER);
			}
			if (!com.jaymoskingdoms.Trials.offers(player, villager)) {
				// (0.7.429) only a king's guard, to see the king
				cir.getReturnValue().remove(com.jaymoskingdoms.Trials.ANSWER);
			}
			if (!com.jaymoskingdoms.HavenGates.offers(player, villager)) {
				// (0.7.438) only a haven's grown folk, to a human, are asked to vouch at its gate
				cir.getReturnValue().remove(com.jaymoskingdoms.HavenGates.VOUCH_ANSWER);
			}
			if (!com.jaymoskingdoms.Tribes.takesTribute(player, villager)) {
				cir.getReturnValue().remove(com.jaymoskingdoms.Pedlars.TRIBUTE_ANSWER);
			}
		}
		if ("main".equals(name)) {
			// the Elder's offer to one of the Nightborn: only its two answers; otherwise never them
			if (com.jaymoskingdoms.night.vampires.NightbornBlood.offering(player, villager)) {
				cir.getReturnValue().removeIf(answer -> !com.jaymoskingdoms.night.vampires.NightbornBlood.ANSWERS.contains(answer));
			} else {
				cir.getReturnValue().removeAll(com.jaymoskingdoms.night.vampires.NightbornBlood.ANSWERS);
			}
		}
		if ("main".equals(name)) {
			// (0.7.424) held down for questioning: only the questions (those not yet asked); otherwise never them
			if (com.jaymoskingdoms.Questioning.active(player, villager)) {
				cir.getReturnValue().removeIf(answer -> !com.jaymoskingdoms.Questioning.offers(player, villager, answer));
			} else {
				cir.getReturnValue().removeAll(com.jaymoskingdoms.Questioning.ANSWERS);
			}
		}
		if ("main".equals(name)) {
			// (0.7.454) on the Interact page now (InteractActions): an audience, a pedlar's wares, tribute, a captain's orders
			cir.getReturnValue().removeAll(List.of(Rulers.ANSWER, com.jaymoskingdoms.Pedlars.WARES_ANSWER, com.jaymoskingdoms.Pedlars.TRIBUTE_ANSWER,
				com.jaymoskingdoms.SwornCaptains.SPY_ANSWER, com.jaymoskingdoms.SwornCaptains.RAID_ANSWER));
		}
		if ("main".equals(name) && !com.jaymoskingdoms.SolmeriKin.canAsk(player, villager)) {
			// only husband or wife, one of the Solmeri, is asked where the two of you live
			cir.getReturnValue().remove(com.jaymoskingdoms.SolmeriKin.WHERE);
		}
		if ("main".equals(name) && com.jaymoskingdoms.ZFighterFolk.is(villager)) {
			// (0.7.555) Andy: "no reason to tell rumors or hug them": their own menu, training, a chat
			cir.getReturnValue().removeIf(answer -> !com.jaymoskingdoms.ZFighterFolk.keeps(player, villager, answer));
		}
		if ("main".equals(name)) {
			// (Andy 2026-12-09) the answers to what's open between you ("Who let you in?"), only while it's open
			cir.getReturnValue().removeIf(answer -> com.jaymoskingdoms.OpenTopics.isAnswer(answer)
				&& !com.jaymoskingdoms.OpenTopics.offers(player, villager, answer));
		}
		if (!Languages.understands(player, villager)) {
			// (0.7.20) without their tongue, only what hands can say
			cir.getReturnValue().removeIf(answer -> !Languages.simpleDialogue(name, answer));
		}
	}
}
