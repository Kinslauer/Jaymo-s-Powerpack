package com.jaymoskingdoms;

import com.jaymoskingdoms.Temperaments.Temperament;
import com.jaymoskingdoms.fight.combat.Yielding;
import com.jaymoskingdoms.fight.pathing.Courses;
import com.jaymoskingdoms.fight.stealth.Senses;
import com.jaymoskingdoms.fight.stealth.ThinkFirst;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.night.undead.Thralls;
import com.jaymoskingdoms.night.undead.UnlitTalk;
import com.jaymoskingdoms.player.faith.Confessions;
import com.jaymoskingdoms.player.training.ExpressionLessons;
import com.jaymoskingdoms.player.training.LessonSteps;
import com.jaymoskingdoms.player.training.TrainingPartners;
import com.jaymoskingdoms.player.training.WithinTalk;
import com.jaymoskingdoms.world.animals.AnimalHails;
import com.jaymoskingdoms.world.woodland.LogHauls;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-01): "locking on to anyone, and outside of combat mode, the lock on is a single small dot, only to signify
 * what you are looking at, from there you can greet antagonize or compliment npcs and humanoids you encounter. this way talk
 * can ensue through chat bubbles, tensions can rise and fall, and fights can be ended before conflict arises, especially if
 * you were to get the drop on them."
 * <p>
 * Out of combat mode Powers' lock-on is the social lock (a dot, {@code LockOnClient#soft}). Held on a humanoid within
 * {@link #RANGE}, a talk wheel beside the dot holds what you can say, by {@link Topic} ({@code client.HailsClient}: the
 * scroll wheel turns it, right click opens a topic or says a line, from well outside talking reach; within reach of one you
 * can talk to, the usual right click is its last spoke). MCA's talk wheel carries the acts it lacks too
 * ({@code client.TalkFirst}). The server says which of
 * {@link Act} fit ({@link Offer}): you say your line in a bubble over your head, and a moment later ({@link #REPLY_TICKS})
 * they answer in their own manner ({@link Temperaments}), over theirs.
 * <p>
 * Each of them keeps a <b>tension</b> with you (0 to {@link #MOST}, in memory only, easing off by itself at their
 * temperament's pace: {@link #coolTicks}), shown only by what they say and by the dot's colour on your screen.
 * It starts where the marks Karma leaves on you put it ({@link KarmaMarks#lean}, Andy's pick A2): a step up for each dark
 * stage that shows, a step down from the second stage of light, a masked stranger's step under a full mask.
 * <ul>
 * <li><b>Greet</b> eases it a little. Someone who can't stand you ({@link Recollections#refuses}) answers coldly.</li>
 * <li><b>Compliment</b> eases it more as their nature takes praise ({@link #easing}); the first that lands each day is
 * remembered as kind words ({@link Recollections.Kind#KIND}) and is worth a heart with MCA's folk. Past
 * {@link #FLATTERY_MOST} in {@link #FLATTERY_TICKS} it's flattery and does nothing.</li>
 * <li><b>Antagonize</b> raises it as their nature takes a slight ({@link #rising}); the first each day is remembered as
 * rudeness ({@link Recollections.Kind#RUDE}) and costs a heart. Below {@link #TENSE} they answer back; to {@link #SQUARE}
 * they warn you; past it they square up (they stop and face you, {@link #SQUARE_TICKS}), the timid run and the mild walk
 * off; past {@link #BLOWS} the bold, proud and spiteful throw the first punch ({@link Retaliation#provoked}: one on one,
 * and no crime of yours, since they started it), a guard shoves you back, and the rest are done with you.</li>
 * <li><b>Wave, thank, encourage, joke, tease</b> go down as their nature takes each ({@link #liking}): liked, they ease it
 * and are worth a heart a day each; disliked, they put a little on (a tease taken badly costs a heart). The same again
 * straight off wears thin. <b>Mock</b> and a <b>rude gesture</b> are slights, a mock deeper and a gesture less.</li>
 * <li><b>Defuse</b> (once it's {@link #TENSE}), or <b>apologise</b> (a little likelier), brings it down if they'll have it ({@link #calming}): squaring up ends, and a
 * fight they picked over words ends before it's begun ({@link Retaliation#talkedDown}).</li>
 * <li><b>Stand down</b> (a weapon in hand, at a foe or anyone squaring up) makes them back off if they believe you. Got
 * the drop on them (not yet set on you, and you behind them or them still thinking you over, {@link ThinkFirst}), most
 * do ({@link #yieldingCaught}); face to face, few ({@link #yieldingFaced}). It's a threat all the same
 * ({@link Recollections.Kind#THREATENED}).</li>
 * </ul>
 * A foe (a raider, an illager, anyone set on you: {@link #foe}) can be talked to as well: a greeting, a compliment or
 * defusing is a parley ({@link #parleying}), and if it takes they leave you be for {@link #TRUCE_TICKS} ({@link #truce},
 * which {@link ThinkFirst} heeds), until you strike them. Fail, or antagonize one, and they come for you.
 * <p>
 * Another player gets your line and answers for themselves.
 * <p>
 * Whoever is hailed stops and faces you, and right click gets their attention with a wave or a "Hey!": {@link HailAttention}.
 * <p>
 * An animal hears you too (Andy, 2026-12-04: "you can speak to them too, and pet your pets from there"): what it can be
 * told, and how it answers, are {@link AnimalHails}'.
 */
public final class Hails {
	/** How near (blocks) someone must be to hear you. */
	public static final double RANGE = 12.0;
	/** The server allows this much more, so the two sides never disagree at the edge. */
	static final double SLACK = 2.0;
	/** The furthest anyone hears you, both sides ({@link #within}). */
	public static final double EARSHOT = RANGE + SLACK;
	/** How far (blocks) the words are seen, yours and theirs. */
	static final double SPEECH_RANGE = 16.0;
	/** Ticks between two things you say (and the most one held use key can say). */
	static final int SAY_TICKS = 30;
	/** Ticks before they answer. */
	static final int REPLY_TICKS = 14;
	/** Tension: the most, and where it's tense (defusing offered, a cool greeting), where they square up, where blows come. */
	public static final int MOST = 6, TENSE = 2, SQUARE = 4, BLOWS = 6;
	/** How long squaring up lasts (ticks), and past what distance it lapses. */
	static final int SQUARE_TICKS = 20 * 12;
	static final double SQUARE_REACH = 16.0;
	/** Compliments past this many within this many ticks are flattery. */
	static final int FLATTERY_MOST = 2, FLATTERY_TICKS = 20 * 120;
	/** Ticks a parley or a stand-down buys from a foe. */
	static final int TRUCE_TICKS = 20 * 60, TRUCE_YIELD_TICKS = 20 * 90;
	/** How much one point of what they remember of you (leaning) eases a slight, and the most it can. */
	static final float LEANING_EASE = 0.1F, LEANING_MOST = 1.0F;
	/** A defusing is this much less likely for each point of tension past {@link #TENSE}. */
	static final float CALM_PER_POINT = 0.08F;
	/** A stand-down is this much likelier on one hurt to under half health. */
	static final float HURT_YIELD = 0.15F;
	/** How far (blocks) one who yields backs off. */
	static final int BACK_OFF = 10;
	/** The same act again within this many ticks wears thin. */
	static final int AGAIN_TICKS = 20 * 40;
	/** How much a mock and a rude gesture raise tension, against a plain slight. */
	static final float MOCK_RISE = 1.25F, GESTURE_RISE = 0.75F;
	/** An apology is this much likelier than a plain defusing to be taken. */
	static final float APOLOGY_BONUS = 0.1F;
	/** Lines: your own for each act, theirs per temperament (greetings, compliments), retorts, and the rest. */
	static final int YOU_LINES = 4, NATURE_LINES = 3, RETORT_LINES = 2, LINES = 3;
	/** (Andy's Kingdom Come pick w3) Lines for greeting a filthy, and a bloodied, player. */
	static final int UNKEMPT_LINES = 4;

	/**
	 * Andy (2026-12-01): "the sections of the talk wheel should branch based on topic like the gif instead of scrolling
	 * tabs". What can be said, by topic: the wheel ({@code client.HailsClient}) shows the topics first and opens one to its
	 * acts.
	 */
	public enum Topic {
		FRIENDLY, FUNNY, MEAN, CALM,
		/** (Andy, 2026-12-03) one captive to another, in chains together ({@link PrisonTalk}). */
		PRISON,
		/** (Andy, 2026-12-03) a captive to their captors: begging, and a bribe ({@link CaptorTalk}). */
		BEG, BRIBE,
		/** (Andy, 2026-12-03) a captive calling to anyone near for help ({@link CallForHelp}). */
		HELP,
		/** (Andy's picks E5, C1, E2, E11) getting to know someone: what they like, the news, a lesson, a crier's titles. */
		KNOW,
		/**
		 * (Andy, 2026-12-04) your own pet: sit or stand, and come ({@link AnimalHails}); and a petting, on a topic of its own so
		 * it's always a spoke of the wheel's first ring.
		 */
		PETTING, PET, SIGNS,
		/** (Andy's pick b2) thanks for a favour, on the wheel's Reply once you're up ({@link BubbleTalk}). */
		WORDS,
		/** (Andy's picks b2, f4) what a downed player can say from the ground ({@link BubbleTalk}). */
		DOWNED,
		/** (Andy's Within picks, 2026-12-14) a guard or a monk training with you ({@link TrainingPartners}). */
		TRAIN;

		public String key() {
			return this.name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/** What you can say to someone you hold with the social lock, in wheel order within each {@link Topic}. */
	public enum Act {
		GREET(Topic.FRIENDLY), WAVE(Topic.FRIENDLY), COMPLIMENT(Topic.FRIENDLY), THANK(Topic.FRIENDLY), ENCOURAGE(Topic.FRIENDLY),
		JOKE(Topic.FUNNY), TEASE(Topic.FUNNY),
		ANTAGONIZE(Topic.MEAN), MOCK(Topic.MEAN), RUDE_GESTURE(Topic.MEAN),
		DEFUSE(Topic.CALM), APOLOGISE(Topic.CALM), STAND_DOWN(Topic.CALM),
		// (the ] wheel's Laugh, here too: Andy, 2026-12-03, "also accessible through hails"; last, so the numbers above stay put)
		LAUGH(Topic.MEAN),
		// (Andy, 2026-12-03: "hail other prisoners and chat with them") a fellow captive's plotting, PrisonTalk; last again
		ASK_WATCH(Topic.PRISON), ASK_WAY(Topic.PRISON), STIR(Topic.PRISON), TEACH(Topic.PRISON),
		// (Andy, 2026-12-03: beg, bribe and lie to your captors) a captive to the camp holding them, CaptorTalk; last again
		BEG_WATER(Topic.BEG), BEG_FOOD(Topic.BEG), BRIBE(Topic.BRIBE),
		// (Andy, 2026-12-03: fellow captives paid and passing things) PrisonTalk again; last again
		GIVE(Topic.PRISON), ASK_PASS(Topic.PRISON),
		// (Andy, 2026-12-03: a breakout planned with fellow captives, and its signal) PrisonTalk again; last again
		TOGETHER_SCENE(Topic.PRISON), TOGETHER_RUN(Topic.PRISON), NOW(Topic.PRISON),
		// (Andy, 2026-12-03: a captive shouts for help, heard far off: CallForHelp) last again
		HELP(Topic.HELP),
		// (Andy's picks A11, E5, C1, E2, E11: social life) hand in hand, what they like, news, a lesson, a title; last again.
		// (32 of them filled the int that carried them; the bits are a long now)
		TAKE_HAND(Topic.FRIENDLY), ASK_LIKES(Topic.KNOW), TELL_NEWS(Topic.KNOW), SHOW_ME(Topic.KNOW), BUY_TITLE(Topic.KNOW),
		// (Andy's picks B2, B3, B4: crumbs) a scrap, a named piece or a paper handed over; "I know about..." with a paper; last again
		HAND_OVER(Topic.KNOW), KNOW_ABOUT(Topic.MEAN),
		// (Andy's pick B5) asking someone a rumour chain led you to what they heard; last again
		ASK_HEARD(Topic.KNOW),
		// (Andy's picks A9, C3) a boast staked on a job, and a confession to a priest; last again
		BOAST(Topic.FUNNY), CONFESS(Topic.CALM),
		// (Andy, 2026-12-04: "you can speak to them too, and pet your pets from there") to an animal, AnimalHails; last again
		SOOTHE(Topic.FRIENDLY), SHOO(Topic.MEAN), OFFER_FOOD(Topic.FRIENDLY), PET(Topic.PETTING), SIT(Topic.PET), COME(Topic.PET),
		SIGN_HOUSE_WHERE(Topic.SIGNS), SIGN_HOUSE_PAST(Topic.SIGNS), SIGN_HOUSE_TELL(Topic.SIGNS),
		SIGN_ROAD_WHERE(Topic.SIGNS), SIGN_ROAD_PAST(Topic.SIGNS), SIGN_ROAD_TELL(Topic.SIGNS),
		SIGN_WATCH_WHERE(Topic.SIGNS), SIGN_WATCH_PAST(Topic.SIGNS), SIGN_WATCH_TELL(Topic.SIGNS),
		// (Andy's Traveller NPC picks, 2026-12-06) asking a visiting wayfarer to stay at your home, Wayfarers; last again
		ASK_STAY(Topic.FRIENDLY),
		/** (a wayfarer who lives with you, by their calling: WayfarerHelp) the Nurse's care, the Explorer's places, the Guide's teaching. */
		WAYFARER_TREAT(Topic.FRIENDLY), WAYFARER_EXPLORE(Topic.KNOW), WAYFARER_TEACH(Topic.KNOW),
		/**
		 * (Andy, 2026-12-07: "your hails should be able to reference the icons that appear") what's on their mind, the thought
		 * bubble over them ({@link ThoughtBubbles#current}); and (the same day: "ask if there are any free rooms or if i can
		 * spend the night") a bed for the night ({@link Lodging}). Last again.
		 */
		ASK_DOING(Topic.KNOW), ASK_ROOM(Topic.KNOW),
		/** (Andy's water picks a10 and w8) asking someone to spare some water, and buying a drink at a stall ({@link WaterAsks}). */
		SPARE_WATER(Topic.KNOW), BUY_WATER(Topic.KNOW),
		/** (Andy's leather picks b8, b10) hides left with a tanner to tan, and hides bought or sold at a camp or a lodge ({@link LeatherTrade}). */
		TAN_HIDES(Topic.KNOW), BUY_HIDES(Topic.KNOW), SELL_HIDES(Topic.KNOW),
		/** (Andy's Traveller NPC picks, patch 4) the Necromancer wayfarer's: bring back the body lying near her (WayfarerNecromancer). Last again. */
		WAYFARER_RAISE(Topic.CALM),
		/** (Andy's Traveller NPC picks, patch 6) the Dog Whisperer's and Cat Fanatic's: where a breed lives, and a young one trained (WayfarerBreeds). Last again. */
		WAYFARER_BREED(Topic.KNOW), WAYFARER_TRAIN(Topic.FRIENDLY),
		/** (Andy's Traveller NPC picks, patch 7) a wayfarer living with you who's feuding: talk them round (WayfarerBonds). Last again. */
		WAYFARER_MAKE_UP(Topic.FRIENDLY),
		/** (Andy's Traveller NPC picks, patch 8) the Mender's gear mended, the Storyteller's tale, the Hunter taking you on a hunt (WayfarerCallings). Last again. */
		WAYFARER_MEND(Topic.FRIENDLY), WAYFARER_TALE(Topic.KNOW), WAYFARER_HUNT(Topic.FRIENDLY),
		/** (Andy's pick C4) holding one of their side at blade's point, to the rest: back off, and let me go ({@link Hostages}). Last again. */
		HOSTAGE_BACK(Topic.MEAN), HOSTAGE_PASS(Topic.MEAN),
		/** (Andy's pick D6) a choice in the moment: help out, or take your cut ({@link Moments}). Last again. */
		MOMENT_HELP(Topic.FRIENDLY), MOMENT_TAKE(Topic.MEAN),
		/** (Andy's pick A13) a town's steward's houses and shops for sale and to rent, and your own properties ({@link Landlord}). Last again. */
		PROPERTY(Topic.KNOW),
		/**
		 * (Andy's kitchen and table-talk picks w2, a4) asking about what you overheard in a quiet talk, and to one who shoved you
		 * away from theirs: Sorry, or Push back ({@link Overhearing}). Last again.
		 */
		ASK_OVERHEARD(Topic.KNOW), SAY_SORRY(Topic.CALM), PUSH_BACK(Topic.MEAN),
		/** (Andy's Cuddle Together picks) asking your spouse to come to bed with you tonight ({@link SharedBeds#callToBed}). Last again. */
		COME_TO_BED(Topic.FRIENDLY),
		/**
		 * (Andy's picks b2, f4, BubbleTalk) Thank them for a favour, once you're up; and downed: Help me, I can manage, Watch out
		 * (a foe near), Leave me. Last again.
		 */
		THANK_HELP(Topic.WORDS), HELP_ME(Topic.DOWNED), MANAGE(Topic.DOWNED), WATCH_OUT(Topic.DOWNED), LEAVE_ME(Topic.DOWNED),
		/** (Andy's house commission picks) a town's foreman at work: have its builders put up a house for you ({@link HouseOrders}). Last again. */
		HOUSE_ORDER(Topic.KNOW),
		ASK_RULES(Topic.KNOW), ASK_GEAR(Topic.KNOW),
		/** (Andy's Within picks, 2026-12-14) asking a monk or a fist teacher about the Within, Powers' place gone into from meditation ({@link WithinTalk}). Last again. */
		ASK_WITHIN(Topic.KNOW),
		/**
		 * (Andy's Within picks, 2026-12-14) a guard or a monk training with you: spar, harder or easier, repeat one attack, just
		 * block, and enough ({@link TrainingPartners}). Last again.
		 */
		TRAIN_SPAR(Topic.TRAIN), TRAIN_HARDER(Topic.TRAIN), TRAIN_LIGHTER(Topic.TRAIN), TRAIN_REPEAT(Topic.TRAIN), TRAIN_BLOCK(Topic.TRAIN),
		TRAIN_STOP(Topic.TRAIN),
		/** (Andy's guard-search picks g1, g2) pointing someone out to a guard, to have their pockets searched for stolen goods ({@link GuardSearches}). Last again. */
		CALL_GUARD(Topic.MEAN),
		/**
		 * (Andy's smeltery picks u1, u2) a town smith with a smeltery by them: hire it until you walk off, or have them smelt
		 * the metal you hold out ({@link SmelteryWork}). Last again.
		 */
		HIRE_SMELTERY(Topic.KNOW), SMELT_FOR_ME(Topic.KNOW),
		/** (Andy's pick k4) one who asked you for a death: call a guard on them for plotting ({@link Hits#report}). Last again. */
		REPORT_PLOT(Topic.MEAN),
		/**
		 * (Andy's picks h7, h9) held for a hearing: coin to the jailer to lose a charge; one who saw your crime: paid, or
		 * frightened, into keeping quiet at your hearing ({@link Hearings}). Last again.
		 */
		BRIBE_JAILER(Topic.KNOW), HUSH_WITNESS(Topic.KNOW), SCARE_WITNESS(Topic.MEAN),
		/**
		 * (Andy's picks b1, b5, b6, b7) the cells' ways out: coin to the jailer to open the door, his key lifted through the bars,
		 * a prisoner's fine paid at the guard room, speaking for one before their hearing, begging the ruler's pardon for one,
		 * asking a prisoner what they're in for, and pressing the one they say did it ({@link Breakouts}, {@link JailQuests}). Last again.
		 */
		BRIBE_OUT(Topic.KNOW), LIFT_KEYS(Topic.MEAN), PAY_FINE_FOR(Topic.KNOW), SPEAK_FOR(Topic.FRIENDLY), BEG_PARDON_FOR(Topic.KNOW),
		HEAR_PRISONER(Topic.KNOW), PRESS_CULPRIT(Topic.MEAN),
		/** (Andy's Kingdom Come pick t2) a veteran or a school master: take me up the lesson ladder ({@code forms.LessonLadder}). Last again. */
		TRAIN_LADDER(Topic.TRAIN),
		/** (Andy's Kingdom Come pick m4) a training partner: hand me a waster, and spar with wasters ({@code forms.Wasters}). Last again. */
		TRAIN_WASTER(Topic.TRAIN),
		/** (Andy's Kingdom Come pick m5) one who has yielded to you, kneeling: spare them, or rob them ({@link Yielding}). Last again. */
		YIELD_SPARE(Topic.FRIENDLY), YIELD_ROB(Topic.MEAN),
		/** (Andy's Kingdom Come pick a2) a cocky recruit's side bet on your drill, and a town archer's match at the butts ({@link YardLife}). Last again. */
		TAKE_BET(Topic.FRIENDLY), ARCHERY_MATCH(Topic.TRAIN),
		/** (Andy's Kingdom Come pick w1) a scribe: teach me letters, sell me a fight manual ({@code forms.FightManuals}). Last again. */
		LEARN_LETTERS(Topic.TRAIN), BUY_MANUAL(Topic.FRIENDLY),
		/**
		 * (Andy's riposte chains pick n3) a partner repeating one attack: riposte each time I parry it, or stop doing so
		 * ({@link TrainingPartners}, Powers' {@code RiposteChains}). Last again.
		 */
		TRAIN_RIPOSTE(Topic.TRAIN), TRAIN_NO_RIPOSTE(Topic.TRAIN),
		/** (Andy's A-Life pick w1) "Any news?": word from the road, to anyone who's heard some ({@link RoadWord}). Last again. */
		ASK_NEWS(Topic.KNOW),
		/**
		 * (Andy's A-Life picks n3) one of a named party: who are you lot, selling anything, may I walk with you, I'll go my own
		 * way ({@link NamedParties}). Last again.
		 */
		PARTY_WHO(Topic.KNOW), PARTY_TRADE(Topic.FRIENDLY), PARTY_WALK(Topic.FRIENDLY), PARTY_PART(Topic.CALM),
		/**
		 * (Andy's A-Life pick c5) a caravan's carter or guard, a band's leader: can I ride with you, wake me when we're
		 * there, I'll get down here ({@link RideAlong}). Last again.
		 */
		RIDE_ALONG(Topic.FRIENDLY), RIDE_SLEEP(Topic.CALM), RIDE_LEAVE(Topic.CALM),
		/**
		 * (Andy's Unlit pick d7) to one of the Unlit, as one who walks near their road: let me out of your cell, and I've one
		 * for you, to sell ({@link UnlitTalk}). Last again; these fill the two words of acts (128): another act needs a third.
		 */
		UNLIT_FREE(Topic.CALM), UNLIT_SELL(Topic.KNOW),
		/**
		 * (Andy's Villager Legion pick r1) a recruiting hall's recruiter: hire a squad of the town's levy ({@link RecruitingHalls}).
		 * The first act of the third word ({@link Offer#last}, {@link #lastBit}). Last again.
		 */
		RECRUIT_SQUAD(Topic.KNOW),
		/**
		 * (Andy's log-carry pick n2) to a grown townsperson, holding a log or standing by one: take the other end
		 * ({@link LogHauls#askHand}). Last again.
		 */
		GIVE_HAND(Topic.FRIENDLY),
		/**
		 * (Andy's foes picks h1, c2, h3) to one who's backed down from you or whom you spared: offer a truce ({@link Truces#offer});
		 * to one who knew someone lately dead: ask where and when they're buried ({@link Funerals#ask}); to one fond of you after a
		 * truce or a fight side by side: ask them to come with you ({@link Truces#join}).
		 */
		OFFER_TRUCE(Topic.CALM), ASK_BURIAL(Topic.KNOW), ASK_JOIN(Topic.FRIENDLY),
		/**
		 * (Andy 2026-12-25) got loose of a camp's chains: tell a guard, ruler or lord at home what happened ({@link TakenHome#tell}).
		 * Last again.
		 */
		TELL_TAKEN(Topic.KNOW);
		// (the 65th act to the 128th ride in Offer#more: hiBit; the 129th and on in Offer#last: lastBit)

		public final Topic topic;

		Act(Topic topic) {
			this.topic = topic;
		}

		/** This act's bit among the first 64 ({@link Offer#acts}); 0 for the 65th act and on, which go by {@link #hiBit}. */
		public long bit() {
			return this.ordinal() < Long.SIZE ? 1L << this.ordinal() : 0L;
		}

		/** The 65th act to the 128th: its bit in the second word ({@link Offer#more}); 0 for the others. */
		public long hiBit() {
			return this.ordinal() < Long.SIZE || this.ordinal() >= 2 * Long.SIZE ? 0L : 1L << (this.ordinal() - Long.SIZE);
		}

		/** The 129th act and on: its bit in the third word ({@link Offer#last}); 0 for the first 128. */
		public long lastBit() {
			return this.ordinal() < 2 * Long.SIZE ? 0L : 1L << (this.ordinal() - 2 * Long.SIZE);
		}

		/** Whether {@code acts} (the first 64) or {@code more} (the 65th to the 128th) holds this act. */
		public boolean in(long acts, long more) {
			return (acts & this.bit()) != 0 || (more & this.hiBit()) != 0;
		}

		/** Whether {@code acts}, {@code more} or {@code last} (the 129th and on) holds this act. */
		public boolean in(long acts, long more, long last) {
			return this.in(acts, more) || (last & this.lastBit()) != 0;
		}

		public String key() {
			return this.name().toLowerCase(java.util.Locale.ROOT);
		}

		public static @Nullable Act of(int i) {
			return i >= 0 && i < values().length ? values()[i] : null;
		}

		/** The act named {@code key} ({@link #key}), or null. */
		public static @Nullable Act of(String key) {
			for (Act a : values()) {
				if (a.key().equals(key)) {
					return a;
				}
			}
			return null;
		}

		/** A slight: said in red, and taken as one. */
		public boolean mean() {
			return this.topic == Topic.MEAN;
		}
	}

	/** Client to server: say {@code act} to entity {@code id} (the one the social lock holds). */
	public record Hail(int id, int act) implements CustomPacketPayload {
		public static final Type<Hail> TYPE = new Type<>(JaymosKingdoms.id("hail"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Hail> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.id);
				buf.writeVarInt(p.act);
			},
			buf -> new Hail(buf.readVarInt(), buf.readVarInt()));

		@Override
		public Type<Hail> type() {
			return TYPE;
		}
	}

	/**
	 * Server to client: what can be said to entity {@code id}, the one the social lock holds ({@code acts}: {@link Act#bit}s),
	 * and how tense they are with you (0 to {@link #MOST}); {@code id} -1: no one. {@code known}: what you've found out of
	 * what they like ({@link Likes#packed}), for the wheel's middle. {@code more}: the 65th act to the 128th ({@link Act#hiBit}s);
	 * {@code last}: the 129th and on ({@link Act#lastBit}s).
	 */
	public record Offer(int id, int tension, long acts, long known, long more, boolean captor, long last) implements CustomPacketPayload {
		public static final Type<Offer> TYPE = new Type<>(JaymosKingdoms.id("hail_offer"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Offer> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.id);
				buf.writeVarInt(p.tension);
				buf.writeVarLong(p.acts);
				buf.writeVarLong(p.known);
				buf.writeVarLong(p.more);
				buf.writeBoolean(p.captor);
				buf.writeVarLong(p.last);
			},
			buf -> new Offer(buf.readVarInt(), buf.readVarInt(), buf.readVarLong(), buf.readVarLong(), buf.readVarLong(), buf.readBoolean(),
				buf.readVarLong()));

		public static final Offer NONE = new Offer(-1, 0, 0, 0L, 0L, false, 0L);

		/** Whether {@code act} is offered. */
		public boolean has(Act act) {
			return act.in(this.acts, this.more, this.last);
		}

		@Override
		public Type<Offer> type() {
			return TYPE;
		}
	}

	/**
	 * Server to client: what you picked for entity {@code id} wasn't said: they couldn't hear it ({@code far}), or it wasn't a
	 * thing to say to them any more. Andy (2026-12-31): "Too often will i try to interact and it gets stuck": it went only to
	 * the server's log, and the choices stayed away as if it had been said.
	 */
	public record Unsaid(int id, boolean far) implements CustomPacketPayload {
		public static final Type<Unsaid> TYPE = new Type<>(JaymosKingdoms.id("hail_unsaid"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Unsaid> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.id);
				buf.writeBoolean(p.far);
			},
			buf -> new Unsaid(buf.readVarInt(), buf.readBoolean()));

		@Override
		public Type<Unsaid> type() {
			return TYPE;
		}
	}

	/** One's tension with one player, and what's been said between them lately. */
	private static final class Mood {
		/** Tension as of {@link #at}; it eases from there. */
		float level;
		long at;
		int flattery;
		long flatteryAt;
		long squaredUntil;
		/** The days a compliment and a slight were last remembered (once a day each). */
		long keptDay = -1L, rudeDay = -1L, threatDay = -1L;
		/** The last {@link Act} said to them and when (the same again straight off wears thin, {@link #AGAIN_TICKS}). */
		int lastAct = -1;
		long lastActAt;
		/** The day the acts in {@link #heartActs} ({@link Act#bit}s) were each worth a heart (or cost one). */
		long heartDay = -1L;
		long heartActs, heartMore;
		/** Where they start with this player before a word is said (KarmaMarks#lean: the marks on them, a mask), as of the last look. */
		float lean;
	}

	private record Reply(UUID player, UUID who, Act act, long at) {
	}

	/** What a player picked too soon after their last words ({@link #SAY_TICKS}), said once they've had their moment. */
	private record Next(int id, int act, long at) {
	}

	/** Someone → each player → their mood with them. */
	private static final Map<UUID, Map<UUID, Mood>> MOODS = new HashMap<>();
	/** A foe → each player → the game time the truce lasts till. */
	private static final Map<UUID, Map<UUID, Long>> TRUCES = new HashMap<>();
	private static final List<Reply> REPLIES = new ArrayList<>();
	/** Player → when they last said something. */
	private static final Map<UUID, Long> SAID = new HashMap<>();
	/** Player → what they'll say next (the last thing they picked too soon). */
	private static final Map<UUID, Next> NEXT = new HashMap<>();
	/** Player → what they were last told they could say. */
	private static final Map<UUID, Offer> OFFERED = new HashMap<>();
	/** Player → whom their social lock was last looked at on, between the fifth ticks ({@link #tick}). */
	private static final Map<UUID, UUID> LOOKED = new HashMap<>();
	/** Someone → the players who have hailed them (so their thought bubbles show to them: ThoughtBubbles#met). */
	private static final Map<UUID, java.util.Set<UUID>> HAILED = new HashMap<>();

	private Hails() {
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Hail.TYPE, Hail.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Offer.TYPE, Offer.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Unsaid.TYPE, Unsaid.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Hail.TYPE, (payload, context) -> hail(context.player(), payload.id(), payload.act(), null));
		ServerTickEvents.END_SERVER_TICK.register(Hails::tick);
		shareSenses();
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			SAID.remove(handler.player.getUUID());
			NEXT.remove(handler.player.getUUID());
			LOOKED.remove(handler.player.getUUID());
			OFFERED.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			MOODS.clear();
			TRUCES.clear();
			REPLIES.clear();
			HAILED.clear();
			SAID.clear();
			NEXT.clear();
			LOOKED.clear();
			OFFERED.clear();
		});
	}

	/**
	 * Andy (2026-12-01): "even in combat mode, the lock on changes to a dot if you are unseen by the target". Powers draws the
	 * dot while {@code LockOn.unseen} says so; this hands it our senses for the mobs they watch over ({@link Senses#unaware}:
	 * not after you, and you out of its view or it searching), and leaves Powers' own test for the rest.
	 */
	@SuppressWarnings("unchecked")
	private static void shareSenses() {
		if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			java.lang.reflect.Field field = Class.forName("com.jaymospowers.core.LockOn").getField("unseen");
			java.util.function.BiPredicate<ServerPlayer, LivingEntity> theirs = (java.util.function.BiPredicate<ServerPlayer, LivingEntity>)field.get(null);
			java.util.function.BiPredicate<ServerPlayer, LivingEntity> ours = (player, target) -> target instanceof Mob mob && Senses.sensing(mob)
				? Senses.unaware(target, player) && mob.getLastHurtByMob() != player
				: theirs.test(player, target);
			field.set(null, ours);
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no unseen lock (older Powers?)", e);
		}
	}

	// ---- who can be spoken to, and what to ---------------------------------------------------------------------------

	/** {@code who}, held with {@code player}'s social lock, can hear them now: a player or a humanoid, awake and on its feet, near. */
	static boolean hears(ServerPlayer player, LivingEntity who) {
		return !Downed.isDowned(player) && within(player, who);
	}

	/**
	 * {@code who} could hear {@code player} were they up: a player or a humanoid, awake and on its feet, near ({@link #hears};
	 * downed, {@link BubbleTalk#hearsDowned}).
	 */
	static boolean within(ServerPlayer player, LivingEntity who) {
		// ((Andy 2026-12-18) through bars, grates, glass and open doors, and a wall one block thick close by: PowersCompat#hailSight)
		if (!who.isAlive() || who == player || who.level() != player.level() || player.distanceTo(who) > RANGE + SLACK
			|| PowersCompat.hailSight(player, who) == PowersCompat.SIGHT_NONE) {
			return false;
		}
		if (who instanceof Player other) {
			return !other.isSpectator() && !Downed.isDowned(other);
		}
		if (who instanceof Mob beast && AnimalHails.animal(beast)) {
			// ((Andy, 2026-12-04) an animal, awake)
			return AnimalHails.hears(beast);
		}
		// (a Z Fighter foe of Jaymo's Powers stopped to talk before the fight, PowersCompat#WORDS_TAG, hears too)
		// ((Andy, 2026-12-03) a captive still in chains hears you too, though they've no AI to turn their head: PrisonTalk)
		// ((Z Fighter beat sheet V5) and one beaten who still holds words: the Master of the Abyss's last offer, made from the floor)
		// ((Andy 2026-12-11) a Hornkin of the wastes and a scalebane sellsword hear a hail too, so they can be met: RaisedPeoples)
		return who instanceof Mob mob && (Temperaments.humanoid(mob) || mob.entityTags().contains(PowersCompat.WORDS_TAG) || RaisedPeoples.hailable(mob))
			&& !mob.isSleeping()
			&& (!Downed.isDowned(mob) || mob.entityTags().contains(PowersCompat.WORDS_TAG))
			&& (Captives.bound(mob) || !mob.isNoAi() && !mob.hasAttached(Captives.CAPTIVE)) && !Thralls.isThrall(mob);
	}

	/** {@code player} has said something to {@code who} with a hail. */
	static boolean hailed(net.minecraft.world.entity.Entity who, ServerPlayer player) {
		java.util.Set<UUID> by = HAILED.get(who.getUUID());
		return by != null && by.contains(player.getUUID());
	}

	/** {@code mob} means {@code player} harm: set on them, or a monster, a raider, an illager. */
	public static boolean foe(Mob mob, ServerPlayer player) {
		return Comrades.target(mob) == player || mob instanceof Enemy || mob instanceof Folk folk && Barbarians.isRaider(folk);
	}

	/** (busy-fighting pick s2) What can be said to one of the people fighting you, besides a pay-off in a scrap. */
	static final long FIGHT_WAY_OUT = Act.STAND_DOWN.bit() | Act.APOLOGISE.bit();

	/** The friendly, funny and mean acts: there's always room for those. */
	static final long FRIENDLY = Act.GREET.bit() | Act.WAVE.bit() | Act.COMPLIMENT.bit() | Act.THANK.bit() | Act.ENCOURAGE.bit(),
		FUNNY = Act.JOKE.bit() | Act.TEASE.bit(), MEAN = Act.ANTAGONIZE.bit() | Act.MOCK.bit() | Act.RUDE_GESTURE.bit()
			| Act.LAUGH.bit();

	/**
	 * What {@code player} can say to {@code who} just now ({@link Act#bit}s). A captive in chains, not gagged, can always shout
	 * for help ({@link Act#HELP}, {@link CallForHelp}), whoever they're looking at: everyone near hears it.
	 */
	static long acts(ServerPlayer player, LivingEntity who) {
		long help = StoryHard.shackled(player) && !Gags.gagged(player) ? Act.HELP.bit() : 0;
		long spoken = said(player, who);
		long signs = spoken != 0 && (who instanceof Player || who instanceof Mob mob && Temperaments.humanoid(mob))
			&& player.distanceToSqr(who) <= 64 ? DeepbornSigns.knownActs(player) : 0;
		return spoken | signs | help;
	}

	/**
	 * The acts past the 64th ({@link Act#hiBit}s) {@code player} can say to {@code who} just now: a wayfarer's help, offered
	 * where the social acts are ({@link #social}, grown and not a foe: "what do you like" is offered to every wayfarer there).
	 */
	static long more(ServerPlayer player, LivingEntity who) {
		// (thanks for a favour, once you're up: BubbleTalk)
		return wayfarers(player, who) | BubbleTalk.more(player, who);
	}

	/**
	 * The acts past the 128th ({@link Act#lastBit}s) {@code player} can say to {@code who} just now: a recruiter's squad for
	 * hire ({@link RecruitingHalls}), a hand with a log ({@link LogHauls}).
	 */
	static long last(ServerPlayer player, LivingEntity who) {
		return (RecruitingHalls.offered(player, who) ? Act.RECRUIT_SQUAD.lastBit() : 0L)
			| (LogHauls.handOffered(player, who) || SnowHands.offered(player, who) ? Act.GIVE_HAND.lastBit() : 0L)
			| (Truces.offered(player, who) ? Act.OFFER_TRUCE.lastBit() : 0L)
			| (Funerals.offered(player, who) ? Act.ASK_BURIAL.lastBit() : 0L)
			| (Truces.joinOffered(player, who) ? Act.ASK_JOIN.lastBit() : 0L)
			| (TakenHome.offered(player, who) ? Act.TELL_TAKEN.lastBit() : 0L);
	}

	/** The third word of {@link #sayable}'s answer: the acts past the 128th, where it has them (0 where it gives only two words). */
	static long last(long[] can) {
		return can.length > 2 ? can[2] : 0L;
	}

	/**
	 * What {@code player} can say to {@code who} just now, the first 64 acts, the 65th to the 128th and the rest ({@link Act#bit}s,
	 * {@link Act#hiBit}s, {@link Act#lastBit}s; some answers give only the first two words); null when they can't be heard.
	 * Downed, only the downed answers ({@link BubbleTalk}).
	 */
	static long @Nullable [] sayable(ServerPlayer player, LivingEntity who) {
		if (Downed.isDowned(player)) {
			return BubbleTalk.hearsDowned(player, who) ? new long[] { 0L, BubbleTalk.downedMore(player, who) } : null;
		}
		if (!hears(player, who)) {
			return null;
		}
		if (who instanceof Mob mob && CaptorTalk.holds(player, mob)) {
			if (Engaged.with(mob, player)) {
				// A fight still allows surrender, but never opens up the social topics.
				long exits = said(player, mob) & (FIGHT_WAY_OUT | Act.BRIBE.bit());
				return new long[] { Gags.gagged(player) ? 0 : exits | Act.HELP.bit(), 0L };
			}
			// Keep the restriction even when a gag leaves the captive with nothing to say.
			return CaptorTalk.options(player, mob);
		}
		return new long[] { acts(player, who), more(player, who), last(player, who) };
	}

	/** The acts {@link #answer} hears from someone too busy to stop, before it comes to that. */
	private static final java.util.Set<Act> HEARD_BUSY = java.util.EnumSet.of(Act.HELP, Act.THANK_HELP, Act.HELP_ME, Act.MANAGE, Act.WATCH_OUT,
		Act.LEAVE_ME, Act.YIELD_SPARE, Act.YIELD_ROB, Act.LEARN_LETTERS, Act.BUY_MANUAL, Act.TAKE_BET, Act.ARCHERY_MATCH, Act.MOMENT_HELP,
		Act.MOMENT_TAKE, Act.SAY_SORRY, Act.PUSH_BACK, Act.HOSTAGE_BACK, Act.HOSTAGE_PASS);

	/**
	 * {@code can} ({@link #sayable}) less what would come to nothing with {@code who} just now, for the hail's choices. Andy
	 * (2026-12-31): "there arent applicable selections on the list". Someone too busy to stop ({@link TalkBusy#turnsAway})
	 * answers everything with the one line, so a greeting is left to get it, and what they do hear ({@link #HEARD_BUSY}). To
	 * one who doesn't share your tongue ({@link Languages#sharesTongue}) a thing asked is lost, so only words whose tone
	 * carries ({@link #misheard}) and those that need no words are left. One already in it with you (a fight, chains, a tale
	 * waiting on a word) has only what fits as it is. Only the choices shown are fewer: anything in {@code can} said all the
	 * same (from a talk's wheel) is answered as ever.
	 */
	static long[] fitting(ServerPlayer player, LivingEntity who, long[] can) {
		if (!(who instanceof Mob mob) || Downed.isDowned(player) || AnimalHails.animal(mob) || Captives.bound(mob) || Engaged.with(mob, player)
			|| CaptorTalk.holds(player, mob) || CellTalk.talks(player, mob) || TaleBeats.awaits(player, mob)
			|| mob.entityTags().contains(PowersCompat.WORDS_TAG)) {
			return can;
		}
		boolean foe = foe(mob, player);
		if (!foe && mob instanceof PathfinderMob pm && TalkBusy.turnsAway(pm, player)) {
			return only(can, act -> act == Act.GREET || HEARD_BUSY.contains(act) || act.topic == Topic.TRAIN || act.topic == Topic.SIGNS);
		}
		if (!Languages.sharesTongue(player, mob)) {
			return only(can, act -> !SPOKEN.contains(act) || !foe && TONED.contains(act));
		}
		return can;
	}

	/** {@code can} with only the acts {@code keep} says yes to. */
	private static long[] only(long[] can, java.util.function.Predicate<Act> keep) {
		long[] out = new long[3];
		for (Act act : Act.values()) {
			if (act.in(can[0], can[1], last(can)) && keep.test(act)) {
				out[0] |= act.bit();
				out[1] |= act.hiBit();
				out[2] |= act.lastBit();
			}
		}
		return out;
	}

	private static long wayfarers(ServerPlayer player, LivingEntity who) {
		if (who instanceof Mob mob && Hostages.facing(player, mob)) {
			// (one of theirs at your blade's point: only the demands)
			return Act.HOSTAGE_BACK.hiBit() | Act.HOSTAGE_PASS.hiBit();
		}
		// (a town's steward deals in property: Landlord)
		long moment = Moments.offered(player, who) | (Landlord.offered(player, who) ? Act.PROPERTY.hiBit() : 0L)
			// (a town's foreman takes orders for houses: HouseOrders)
			| (HouseOrders.offered(player, who) ? Act.HOUSE_ORDER.hiBit() : 0L)
			// (a monk or a fist teacher can tell you of the Within: WithinTalk)
			| (WithinTalk.offered(player, who) ? Act.ASK_WITHIN.hiBit() : 0L)
			// (a guard or a monk trains with you, and mid-session hears how: TrainingPartners)
			| TrainingPartners.offered(player, who)
			// (one beaten who has yielded to you: spare or rob them, Yielding)
			| Yielding.offered(player, who)
			// (the drill yard: a recruit's side bet, an archer's match at the butts, YardLife)
			| YardLife.offered(player, who)
			// (a scribe: letters and fight manuals, forms.FightManuals)
			| com.jaymoskingdoms.forms.FightManuals.offered(player, who)
			// (what you overheard of them, and a shove to answer: Overhearing)
			| Overhearing.more(player, who)
			// (a guard near to set on them, to search their pockets for stolen goods: GuardSearches)
			| (GuardSearches.offered(player, who) ? Act.CALL_GUARD.hiBit() : 0L)
			// (a town smith with a smeltery by them hires it out, and smelts for you: SmelteryWork)
			| (who instanceof Mob smith && SmelteryWork.offered(player, smith) ? Act.HIRE_SMELTERY.hiBit() | Act.SMELT_FOR_ME.hiBit() : 0L)
			// (one who asked you for a death, a guard near: Hits)
			| (Hits.reportable(player, who) ? Act.REPORT_PLOT.hiBit() : 0L)
			// (one who saw your crime, to keep quiet at your hearing; the jailer, while you're held: Hearings)
			| Hearings.offered(player, who)
			// (the cells' ways out: the jailer, a prisoner, the ruler, one a prisoner named: Breakouts, JailQuests)
			| Breakouts.offered(player, who)
			// (word from the road, to anyone who's heard some: RoadWord)
			| RoadWord.offered(player, who)
			// (one of a named party on the road: NamedParties)
			| NamedParties.offered(player, who)
			// (riding with a caravan or a band: RideAlong)
			| RideAlong.offered(player, who)
			// (one of the Unlit, to one who walks near their road: UnlitTalk)
			| UnlitTalk.offered(player, who);
		// (your spouse, of an evening: come to bed, SharedBeds)
		if (SharedBeds.bedCallOffered(player, who)) {
			moment |= Act.COME_TO_BED.hiBit();
		}
		if (!(who instanceof Mob mob) || !Wayfarers.is(mob) || (said(player, who) & Act.ASK_LIKES.bit()) == 0) {
			return moment;
		}
		long more = moment;
		for (WayfarerHelp.Help help : WayfarerHelp.offered(player, mob)) {
			more |= act(help).hiBit();
		}
		if (WayfarerBonds.offered(player, mob)) {
			more |= Act.WAYFARER_MAKE_UP.hiBit();
		}
		return more;
	}

	/** The act that asks for {@code help}. */
	static Act act(WayfarerHelp.Help help) {
		return switch (help) {
			case TREAT -> Act.WAYFARER_TREAT;
			case EXPLORE -> Act.WAYFARER_EXPLORE;
			case TEACH -> Act.WAYFARER_TEACH;
			case RAISE -> Act.WAYFARER_RAISE;
			case BREED -> Act.WAYFARER_BREED;
			case TRAIN -> Act.WAYFARER_TRAIN;
			case MEND -> Act.WAYFARER_MEND;
			case TALE -> Act.WAYFARER_TALE;
			case HUNT -> Act.WAYFARER_HUNT;
		};
	}

	/** What {@code player} can say to {@code who} just now, besides a shout for help. */
	private static long said(ServerPlayer player, LivingEntity who) {
		if (who instanceof Player) {
			return FRIENDLY | FUNNY | MEAN | Act.APOLOGISE.bit();
		}
		if (!(who instanceof Mob mob)) {
			return 0;
		}
		if (AnimalHails.animal(mob)) {
			// (an animal: a soft word, a shoo, food, and for your own a petting and orders)
			return Engaged.with(mob, player) ? 0 : AnimalHails.acts(player, mob);
		}
		if (Captives.bound(mob)) {
			// (in chains: what a captive can be told, PrisonTalk)
			return PrisonTalk.acts(player, mob);
		}
		if (CellTalk.talks(player, mob)) {
			// (Andy's pick b4: held in the cells, another held there is a fellow prisoner)
			return CellTalk.acts(player, mob);
		}
		if (Engaged.with(mob, player) && mob.entityTags().contains(PowersCompat.WORDS_TAG)) {
			// (a Z Fighter foe Jaymo's Powers has opened to words mid-fight, the Keeper's pupil spent in his trial: The
			// Chamber-Worn's Years, a calm word is the one thing to say)
			return Act.DEFUSE.bit() | Act.APOLOGISE.bit() | Act.STAND_DOWN.bit();
		}
		if (Engaged.with(mob, player)) {
			// (Andy 2026-12-02: Grigory swung at him, then "well met, traveller") in direct combat there's no small talk: right
			// click does no greeting; (busy-fighting pick s2) to one of the people fighting you, only a way out of it: stand
			// down, say sorry, or (in a scrap) pay them off
			return TalkBusy.person(mob) ? FIGHT_WAY_OUT | (Retaliation.brawlingWith(mob, player) ? Act.BRIBE.bit() : 0) : 0;
		}
		if (mob.isBaby()) {
			return Act.GREET.bit() | Act.WAVE.bit() | Act.COMPLIMENT.bit() | Act.JOKE.bit() | social(player, mob, false);
		}
		long now = player.level().getGameTime();
		Mood m = mood(mob, player, false);
		float tension = m == null ? KarmaMarks.lean(player, mob) : level(m, mob, now);
		boolean squared = m != null && m.squaredUntil > now;
		boolean foe = foe(mob, player);
		long acts;
		if (foe) {
			// a foe: a greeting, a compliment or a defusing is a parley, and the mean ones are what they'd expect
			acts = Act.GREET.bit() | Act.COMPLIMENT.bit() | MEAN | Act.DEFUSE.bit();
		} else {
			acts = FRIENDLY | FUNNY | MEAN;
			if (tension >= TENSE) {
				acts |= Act.DEFUSE.bit();
			}
			if (tension >= 1.0F) {
				acts |= Act.APOLOGISE.bit();
			}
		}
		if (TalkBusy.armed(player) && (foe || squared || tension >= SQUARE)) {
			acts |= Act.STAND_DOWN.bit();
		}
		if (!foe) {
			acts |= social(player, mob, true);
		}
		return acts;
	}

	/**
	 * (Andy's picks A11, E5, C1, E2, E11) The social life's acts {@code player} can offer {@code mob} (not a foe): a hand to
	 * hold, what they like, news, a lesson, a title for sale; for a child ({@code grown} false) only the hand and a lesson.
	 */
	private static long social(ServerPlayer player, Mob mob, boolean grown) {
		long acts = 0;
		if (HandInHand.offered(player, mob)) {
			acts |= Act.TAKE_HAND.bit();
		}
		if (ExpressionLessons.offered(player, mob)) {
			acts |= Act.SHOW_ME.bit();
		}
		if (!grown) {
			return acts;
		}
		if (Likes.of(mob) != null) {
			acts |= Act.ASK_LIKES.bit();
		}
		if (News.offered(player, mob)) {
			acts |= Act.TELL_NEWS.bit();
		}
		if (mob instanceof Villager v && CrierTitles.offered(player, v)) {
			acts |= Act.BUY_TITLE.bit();
		}
		// (Andy's picks B2, B3, B4) something in hand that's theirs or their kin's, or a paper of theirs to hold over them
		if (Scraps.offered(player, mob)) {
			acts |= Act.HAND_OVER.bit();
		}
		if (mob instanceof Villager v && PrivatePapers.blackmailable(player, v)) {
			acts |= Act.KNOW_ABOUT.bit();
		}
		if (RumourChains.offered(player, mob)) {
			acts |= Act.ASK_HEARD.bit();
		}
		// (Andy's picks A9, C3) a job to boast of, to whoever gave it or in a tavern; a priest of a court you've wronged
		if (Boasts.offered(player, mob)) {
			acts |= Act.BOAST.bit();
		}
		if (Confessions.offered(player, mob)) {
			acts |= Act.CONFESS.bit();
		}
		// (a wayfarer visiting near your Home landmark: Wayfarers)
		if (Wayfarers.offered(player, mob)) {
			acts |= Act.ASK_STAY.bit();
		}
		// (making it up with a feuding wayfarer is past the 64th act: more)
		for (WayfarerHelp.Help help : WayfarerHelp.offered(player, mob)) {
			// (the 65th act and on ride in the second word: more)
			acts |= act(help).bit();
		}
		// (what their thought bubble shows, once you know them; a bed for the night)
		// ((r11) or the day they have planned: DayPlans)
		if (ThoughtBubbles.current(player, mob) > 0 || ThoughtBubbles.met(player, mob) && DayPlans.has(player.level(), mob)) {
			acts |= Act.ASK_DOING.bit();
		}
		if (Lodging.offered(player, mob)) {
			acts |= Act.ASK_ROOM.bit();
		}
		// (water: spared by a friend, sold at a stall)
		if (WaterAsks.spareOffered(player, mob)) {
			acts |= Act.SPARE_WATER.bit();
		}
		if (WaterAsks.sellOffered(player, mob)) {
			acts |= Act.BUY_WATER.bit();
		}
		// (hides: a tanner tans them, a camp or a lodge buys and sells them)
		if (LeatherTrade.tanOffered(player, mob)) {
			acts |= Act.TAN_HIDES.bit();
		}
		if (LeatherTrade.tradeOffered(player, mob)) {
			acts |= Act.BUY_HIDES.bit() | Act.SELL_HIDES.bit();
		}
		return acts;
	}

	/**
	 * What a plain right click does to {@code person}, last on the client's list when they're within its reach (as
	 * {@link ContextLines} has it): "talk" to one you know, "bow" to a ruler you don't, "introduce" yourself to anyone else of
	 * MCA's; null for anyone right click doesn't talk to. Either side.
	 */
	public static @Nullable String talk(LivingEntity person) {
		if (person.isBaby() || person.isSleeping() || !(person instanceof Villager || person instanceof Folk) || !McaCompat.isMca(person)) {
			return null;
		}
		boolean known = Introductions.knownHere(person);
		return Rulers.is(person) ? known ? "talk" : "bow" : known || Outlaws.is(person) ? "talk" : "introduce";
	}

	/** {@code mob} won't set on {@code player} just now: a parley or a stand-down took ({@link ThinkFirst}). */
	public static boolean truce(Mob mob, ServerPlayer player) {
		Map<UUID, Long> truces = TRUCES.get(mob.getUUID());
		Long until = truces == null ? null : truces.get(player.getUUID());
		return until != null && until > mob.level().getGameTime();
	}

	// ---- standing down (HolsterCalm) -------------------------------------------------------------------------------

	/**
	 * {@code player} stood down ({@link HolsterCalm}): if {@code mob} is squared up or tense with them, squaring up ends and
	 * the tension drops a step. True if there was anything to ease.
	 */
	static boolean ease(Mob mob, ServerPlayer player) {
		long now = player.level().getGameTime();
		Mood m = mood(mob, player, false);
		if (m == null) {
			return false;
		}
		boolean squared = m.squaredUntil > now;
		float tension = level(m, mob, now);
		if (!squared && tension < TENSE) {
			return false;
		}
		m.squaredUntil = 0L;
		set(m, tension - 1.0F, now);
		return true;
	}

	/** (HolsterCalm) Whether {@code mob} is squared up or tense with {@code player} just now ({@link #ease} would ease it). */
	static boolean tense(Mob mob, ServerPlayer player) {
		long now = player.level().getGameTime();
		Mood m = mood(mob, player, false);
		return m != null && (m.squaredUntil > now || level(m, mob, now) >= TENSE);
	}

	/** (HolsterCalm) A foe who took {@code player}'s standing down as a parley: they leave them be a while, as a parley that took. */
	public static void parleyTaken(Mob mob, ServerPlayer player) {
		truce(mob, player, TRUCE_TICKS);
	}

	/** (HolsterCalm) Calmed: back to their day, a few steps away from {@code player}. */
	public static void settle(Mob mob, ServerPlayer player) {
		calm(mob);
		backOff(mob, player);
	}

	/** (HolsterCalm) Whether {@code player} has the drop on {@code mob}, as a stand-down has it. */
	static boolean caught(ServerPlayer player, Mob mob) {
		return Comrades.target(mob) != player && (behind(player, mob) || ThinkFirst.share(mob, player) > 0.0);
	}

	/** (HolsterCalm) {@code mob} says {@code key} (under {@code hail.jaymoskingdoms.}) to {@code player}. */
	static void sayTo(ServerLevel level, ServerPlayer player, Mob mob, String key, int color) {
		say(level, player, mob, key, color);
	}

	// ---- tension ---------------------------------------------------------------------------------------------------

	/** How on edge {@code who} is with {@code player} just now, 0 to {@link #MOST} ({@link #SQUARE}: squaring up). */
	static float tension(LivingEntity who, ServerPlayer player) {
		Mood m = mood(who, player, false);
		return m == null ? 0.0F : level(m, who, player.level().getGameTime());
	}

	private static @Nullable Mood mood(LivingEntity who, ServerPlayer player, boolean make) {
		Map<UUID, Mood> moods = make ? MOODS.computeIfAbsent(who.getUUID(), k -> new HashMap<>()) : MOODS.get(who.getUUID());
		if (moods == null) {
			return null;
		}
		Mood m = make ? moods.computeIfAbsent(player.getUUID(), k -> new Mood()) : moods.get(player.getUUID());
		if (m != null) {
			m.lean = KarmaMarks.lean(player, who);
		}
		return m;
	}

	/**
	 * The tension now, eased since it was set, on top of where they start with you ({@link Mood#lean}, Andy's pick A2: the
	 * marks Karma leaves on you). A light one can sit a step under nothing: it takes a slight more to make them tense.
	 */
	private static float level(Mood m, LivingEntity who, long now) {
		return Math.min(MOST, Math.max(0.0F, m.level - (now - m.at) / (float)coolTicks(who)) + m.lean);
	}

	private static void set(Mood m, float level, long now) {
		m.level = Mth.clamp(level - m.lean, 0.0F, MOST);
		m.at = now;
	}

	/**
	 * {@code who}'s tension with {@code player} moved {@code by} (up for a slight, down for something liked) by something
	 * other than words: an expression ({@link Crowd}), a bump ({@link Bumps}), a hand pulled ({@link HandInHand}).
	 */
	public static void nudge(LivingEntity who, ServerPlayer player, float by) {
		if (by == 0.0F) {
			return;
		}
		long now = player.level().getGameTime();
		Mood m = mood(who, player, true);
		set(m, level(m, who, now) + by, now);
	}

	/**
	 * Ticks for one point of tension to ease off, by nature: the cheerful and the hotheaded flare and cool fast, the
	 * spiteful and the gloomy hold on to it, the proud a while.
	 */
	static int coolTicks(LivingEntity who) {
		Temperament t = Temperaments.of(who);
		return t == null ? 20 * 30 : switch (t) {
			case CHEERFUL, HOTHEADED -> 20 * 15;
			case KINDHEARTED -> 20 * 20;
			case PROUD -> 20 * 45;
			case GLOOMY -> 20 * 60;
			case SPITEFUL -> 20 * 90;
			default -> 20 * 30;
		};
	}

	/** How much a slight raises it, by nature. */
	static float rising(@Nullable Temperament t) {
		return t == null ? 1.5F : switch (t) {
			case HOTHEADED -> 3.0F;
			case PROUD, SPITEFUL, BRAVE -> 2.0F;
			case SUSPICIOUS, DUTIFUL, TIMID -> 1.5F;
			default -> 1.0F;
		};
	}

	/** How much a compliment eases it, by nature (0: it doesn't land). */
	static float easing(@Nullable Temperament t, float tension) {
		return t == null ? 1.0F : switch (t) {
			case PROUD -> 3.0F;
			case CHEERFUL, KINDHEARTED -> 2.0F;
			case DEVOUT, TIMID -> 1.5F;
			case DUTIFUL, BRAVE, GREEDY -> 1.0F;
			case GLOOMY -> 0.5F;
			case HOTHEADED -> tension < TENSE ? 1.0F : 0.0F;
			case SUSPICIOUS, SPITEFUL -> 0.0F;
		};
	}

	/** The chance they let it go when you try to defuse it, by nature. */
	static float calming(@Nullable Temperament t) {
		return t == null ? 0.6F : switch (t) {
			case CHEERFUL, KINDHEARTED, TIMID -> 0.9F;
			case DEVOUT -> 0.8F;
			case DUTIFUL, GLOOMY -> 0.7F;
			case GREEDY, BRAVE -> 0.6F;
			case SUSPICIOUS -> 0.5F;
			case PROUD -> 0.4F;
			case HOTHEADED -> 0.35F;
			case SPITEFUL -> 0.3F;
		};
	}

	/** The chance a foe takes your parley, by nature. */
	static float parleying(@Nullable Temperament t) {
		return t == null ? 0.3F : switch (t) {
			case KINDHEARTED -> 0.7F;
			case CHEERFUL -> 0.6F;
			case DEVOUT, TIMID -> 0.5F;
			case GREEDY, GLOOMY -> 0.4F;
			case DUTIFUL, BRAVE -> 0.3F;
			case SUSPICIOUS, PROUD -> 0.2F;
			case HOTHEADED, SPITEFUL -> 0.1F;
		};
	}

	/** The chance they back down from a weapon when you've the drop on them, by nature. */
	static float yieldingCaught(@Nullable Temperament t) {
		return t == null ? 0.8F : switch (t) {
			case TIMID -> 0.98F;
			case CHEERFUL, KINDHEARTED -> 0.9F;
			case DEVOUT, GLOOMY, GREEDY -> 0.85F;
			case DUTIFUL, SUSPICIOUS -> 0.8F;
			case PROUD, SPITEFUL -> 0.6F;
			case BRAVE -> 0.55F;
			case HOTHEADED -> 0.45F;
		};
	}

	/** The chance they back down from a weapon face to face, by nature. */
	static float yieldingFaced(@Nullable Temperament t) {
		return t == null ? 0.3F : switch (t) {
			case TIMID -> 0.7F;
			case KINDHEARTED, GREEDY -> 0.45F;
			case CHEERFUL, GLOOMY -> 0.4F;
			case DEVOUT -> 0.35F;
			case DUTIFUL, SUSPICIOUS -> 0.3F;
			case SPITEFUL -> 0.2F;
			case PROUD -> 0.15F;
			case BRAVE -> 0.1F;
			case HOTHEADED -> 0.05F;
		};
	}

	/** They'll throw a punch over words: the bold (brave, hotheaded), the proud and the spiteful. */
	static boolean fightsOverWords(Mob mob) {
		return Temperaments.bold(mob) || Temperaments.is(mob, Temperament.PROUD) || Temperaments.is(mob, Temperament.SPITEFUL);
	}

	/** They walk away from a slight rather than square up: the kindhearted, cheerful, devout and gloomy. */
	static boolean walksOff(@Nullable Temperament t) {
		return t == Temperament.KINDHEARTED || t == Temperament.CHEERFUL || t == Temperament.DEVOUT || t == Temperament.GLOOMY;
	}

	/**
	 * How {@code act} (wave, thank, encourage, joke, tease) goes down with their nature: 1 they like it, 0 it's neither here
	 * nor there, -1 it rubs them up the wrong way.
	 */
	static int liking(Act act, @Nullable Temperament t) {
		if (t == null) {
			return act == Act.TEASE ? -1 : act == Act.WAVE ? 0 : 1;
		}
		return switch (act) {
			case WAVE -> switch (t) {
				case CHEERFUL, KINDHEARTED, TIMID -> 1;
				case SPITEFUL, SUSPICIOUS -> -1;
				default -> 0;
			};
			case THANK -> switch (t) {
				case KINDHEARTED, DEVOUT, DUTIFUL, PROUD, GREEDY -> 1;
				case SPITEFUL -> -1;
				default -> 0;
			};
			case ENCOURAGE -> switch (t) {
				case TIMID, GLOOMY, BRAVE, DUTIFUL, KINDHEARTED -> 1;
				case PROUD, SPITEFUL -> -1;
				default -> 0;
			};
			case JOKE -> switch (t) {
				case CHEERFUL, HOTHEADED, GREEDY, BRAVE -> 1;
				case GLOOMY, DEVOUT, PROUD -> -1;
				default -> 0;
			};
			case TEASE -> switch (t) {
				case CHEERFUL, BRAVE -> 1;
				case PROUD, SPITEFUL, HOTHEADED, TIMID -> -1;
				default -> 0;
			};
			default -> 0;
		};
	}

	// ---- saying it --------------------------------------------------------------------------------------------------

	/** A choice from a server-created menu. Check the offer again in case the player got loose. */
	static void fromMenu(ServerPlayer player, Mob speaker, Act act) {
		hail(player, speaker.getId(), act.ordinal(), speaker);
	}

	static void hail(ServerPlayer player, int id, int actIndex, @Nullable Mob speaker) {
		Act act = Act.of(actIndex);
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Long last = SAID.get(player.getUUID());
		if (act == null || player.isSpectator()) {
			return;
		}
		if (last != null && now - last < SAY_TICKS) {
			if (speaker == null) {
				// (too soon after the last: it's said once that has had its moment, the newest picked if there were more. It used
				// to come to nothing, with the choices away as if it had been said)
				NEXT.put(player.getUUID(), new Next(id, actIndex, last + SAY_TICKS));
			}
			return;
		}
		NEXT.remove(player.getUUID());
		// Only a server-created menu supplies a speaker. Network hails need a social lock or an active conversation.
		LivingEntity who = speaker != null ? speaker : PowersCompat.lockFocus(player);
		boolean locked = speaker != null || who != null && who.getId() == id && PowersCompat.lockTarget(player) == null;
		if (!locked && level.getEntity(id) instanceof LivingEntity talking && Conversations.talking(player, talking)) {
			who = talking;
			locked = true;
		}
		long[] can = locked ? sayable(player, who) : null;
		if (can == null || !act.in(can[0], can[1], last(can))) {
			ignored(player, level, id, act, locked ? who : null, can);
			if (speaker == null && ServerPlayNetworking.canSend(player, Unsaid.TYPE)) {
				ServerPlayNetworking.send(player, new Unsaid(id, locked && can == null));
			}
			return;
		}
		SAID.put(player.getUUID(), now);
		// (the guided first hour's lesson before you leave the house: LessonSteps)
		LessonSteps.did(player, "hail.wheel");
		if (HAILED.size() < 4096 || HAILED.containsKey(who.getUUID())) {
			HAILED.computeIfAbsent(who.getUUID(), k -> new java.util.HashSet<>()).add(player.getUUID());
		}
		// (they stay to hear more: HailAttention)
		HailAttention.said(player, who, act);
		// (a word back answers whatever they'd brought up with you: Mentions)
		Mentions.answered(player, who);
		// (Andy 2026-12-11) a word with one of a people opens their start (RaisedPeoples)
		RaisedPeoples.meet(player, who);
		if (act.topic == Topic.SIGNS) {
			DeepbornSigns.perform(player, who, act);
			return;
		}
		if (BubbleTalk.handles(act)) {
			// (Andy's picks b2, f4: downed, and thanks once up)
			BubbleTalk.hailed(level, player, who, act);
			return;
		}
		RandomSource random = level.getRandom();
		if (act == Act.HELP) {
			// (a shout, heard far off by anyone, the camp too: CallForHelp)
			Speech.say(level, player, Component.translatable("hail.jaymoskingdoms.you.help." + random.nextInt(YOU_LINES)), Speech.RED, CallForHelp.SHOUT_HEARD);
			CallForHelp.shouted(player);
			// (a quiet raid's signal to go in: CampRaids)
			CampRaids.signal(player);
			return;
		}
		int color = act.mean() ? Speech.RED : act == Act.STAND_DOWN ? Speech.GOLD : Speech.WHITE;
		if (act != Act.LAUGH || !PowersCompat.laugh(player)) {
			// (a laugh is the ] wheel's, its sound and pose, when Jaymo's Powers is there)
			// (a hand you hold already: the act lets go, and you say so)
			// (Sit to a pet told to sit already: you tell it to get up)
			// (Give me a hand, with a ball of snow in your arms: it isn't a log you mean)
			String said = act == Act.TAKE_HAND && HandInHand.heldBy(who, player) ? "take_hand.let_go"
				: act == Act.GIVE_HAND && SnowHands.offered(player, who) ? "give_hand.snow" : AnimalHails.said(who, act);
			int line = random.nextInt(YOU_LINES);
			Speech.say(level, player, Component.translatable("hail.jaymoskingdoms.you." + said + "." + line), color, SPEECH_RANGE);
			// (Andy, 2026-12-12: "can you make talk/ hail options that make you emote actually do the emote?") a wave or a
			// rude gesture is acted out too, everyone seeing it, the words kept as the bubble over it: the slight matching
			// the line said (a thumb to the nose, a spit, a sneering wave off)
			if (act == Act.WAVE) {
				PowersCompat.emote(player, PowersCompat.WAVE_EMOTE);
			} else if (act == Act.RUDE_GESTURE) {
				PowersCompat.emote(player, line == 2 ? PowersCompat.SPIT_EMOTE : line == 3 ? PowersCompat.WAVE_OFF_EMOTE : PowersCompat.RUDE_EMOTE);
			}
		}
		if (PowersCompat.ringHailed(player, who, act.key())) {
			// (Z Fighter beat sheet T6) a fighter in a last-one-standing fight, offered an alliance: Jaymo's Powers answers it
			return;
		}
		if (who instanceof ServerPlayer other && act == Act.SPEAK_FOR) {
			// (Andy's pick b7: a player held for a hearing, spoken for by another)
			Breakouts.speakFor(level, player, other);
			return;
		}
		if (who instanceof Mob) {
			REPLIES.add(new Reply(player.getUUID(), who.getUUID(), act, now + REPLY_TICKS));
		}
	}

	/**
	 * (Andy 2026-12-12: Antagonize and Mock did nothing in a talk on the Deck, with nothing in the client's log) Why a hail
	 * {@code act} to entity {@code id} went unsaid, one line in the server log: no one held or talked to, or what about the one
	 * that kept them from hearing it, or that it isn't a thing to say to them just now. The player gets {@link Unsaid}.
	 */
	private static void ignored(ServerPlayer player, ServerLevel level, int id, Act act, @Nullable LivingEntity who, long @Nullable [] can) {
		String from = player.getName().getString();
		if (who == null) {
			net.minecraft.world.entity.Entity e = level.getEntity(id);
			LivingEntity focus = PowersCompat.lockFocus(player);
			JaymosKingdoms.LOGGER.info("Hail {} from {} to #{} ({}) ignored: not held by the social lock (lock on {}, fight lock {}) and no talk with them",
				act.key(), from, id, e == null ? "gone" : e.getName().getString(), focus == null ? "no one" : focus.getName().getString() + " #" + focus.getId(),
				PowersCompat.lockTarget(player) != null);
			return;
		}
		String to = who.getName().getString() + " #" + id;
		if (can != null) {
			JaymosKingdoms.LOGGER.info("Hail {} from {} to {} ignored: not one they can be told now (foe {}, engaged {}, talking {})", act.key(),
				from, to, who instanceof Mob mob && foe(mob, player), Engaged.with(who, player), Conversations.talking(player, who));
			return;
		}
		JaymosKingdoms.LOGGER.info("Hail {} from {} to {} ignored: they can't hear it (downed {}, alive {}, same level {}, distance {}, "
				+ "hail sight {}, sleeping {}, no AI {}, captive {}, thrall {}, humanoid {})", act.key(), from, to, Downed.isDowned(player),
			who.isAlive(), who.level() == player.level(), String.format(java.util.Locale.ROOT, "%.1f", player.distanceTo(who)),
			PowersCompat.hailSight(player, who), who.isSleeping(), who instanceof Mob m && m.isNoAi(), who.hasAttached(Captives.CAPTIVE),
			Thralls.isThrall(who), Temperaments.humanoid(who));
	}

	/** {@code mob} answers {@code act} from {@code player}. */
	private static void answer(ServerLevel level, ServerPlayer player, Mob mob, Act act) {
		if (hears(player, mob) && mob.entityTags().contains(PowersCompat.WORDS_TAG) && PowersCompat.wordsHailed(player, mob, act.key())) {
			// (a Z Fighter foe's words before the fight, or a calm word to one spent mid-fight: Jaymo's Powers answers, and
			// says itself whether blows traded have ended the talk)
			return;
		}
		if (!hears(player, mob)) {
			return;
		}
		if (TrainingPartners.hailed(level, player, mob, act)) {
			// (Andy's Within picks: training, answered mid-spar too, before blows traded end the talk)
			return;
		}
		if (Yielding.hailed(level, player, mob, act)) {
			// (Andy's Kingdom Come pick m5: one who yielded to you, spared or robbed)
			return;
		}
		if (com.jaymoskingdoms.forms.FightManuals.hailed(level, player, mob, act)) {
			// (Andy's Kingdom Come pick w1: letters learnt, a manual bought)
			return;
		}
		if (YardLife.hailed(level, player, mob, act)) {
			// (Andy's Kingdom Come pick a2: a side bet taken, an archery match begun)
			return;
		}
		if (act == Act.MOMENT_HELP || act == Act.MOMENT_TAKE) {
			// (Andy's pick D6: the choice made)
			Moments.hailed(level, player, mob, act == Act.MOMENT_HELP);
			return;
		}
		if (act == Act.SAY_SORRY || act == Act.PUSH_BACK) {
			// (Andy's pick a4: shoved away from a quiet talk, the answer to it)
			Overhearing.shoveAnswered(level, player, mob, act == Act.PUSH_BACK);
			return;
		}
		if (act == Act.MOCK || act == Act.ANTAGONIZE || act == Act.RUDE_GESTURE || act == Act.LAUGH) {
			// (to the beggar, or the one being stoned: a choice too; the answer goes on as ever)
			Moments.mean(player, mob);
		}
		if (act == Act.HOSTAGE_BACK || act == Act.HOSTAGE_PASS) {
			// (Andy's pick C4: weighed by their temper, whoever's fighting whom)
			Hostages.demand(level, player, mob, act == Act.HOSTAGE_PASS);
			return;
		}
		if (Engaged.with(mob, player)) {
			// (a blow traded since the words were said: no answer to them), unless (busy-fighting pick s2) it was a way out of
			// the fight, said to one of the people
			if (TalkBusy.person(mob) && (act.in(FIGHT_WAY_OUT, 0L) || act == Act.BRIBE)) {
				wayOut(level, player, mob, act);
			}
			return;
		}
		if (TaleBeats.hailed(level, player, mob, act)) {
			// (a tale's own answer: a searcher steered, someone called in, a heckler answered)
			return;
		}
		if (BioFarmhand.hailed(level, player, mob, act)) {
			// (the Tinkerer's runaway unit: a friendly word from the one it's been told to go with, and it follows)
			return;
		}
		if (AnimalHails.animal(mob)) {
			// (an animal answers in its own way: a look, its sound, what it does)
			AnimalHails.answer(level, player, mob, act);
			return;
		}
		if (CellTalk.talks(player, mob) && CellTalk.answers(act) && mob instanceof Villager fellow) {
			// (Andy's pick b4: a fellow prisoner in the cells answers as a fellow captive would)
			CellTalk.answer(level, player, fellow, act);
			return;
		}
		if (mob instanceof PathfinderMob pm && !foe(mob, player) && TalkBusy.turnsAway(pm, player)) {
			// in the middle of something that can't wait: (busy-fighting pick s3) they say so in the one line a right click
			// gets, the foe named if it's a fight, and the hail goes no further (their talk with you is no such thing: the
			// talk wheel's Friendly, Funny and Mean picks are said to them, TalkFirst)
			TalkBusy.hailed(level, player, pm);
			return;
		}
		if (Captives.bound(mob)) {
			// (one in chains answers as a captive would, PrisonTalk)
			PrisonTalk.answer(level, player, mob, act);
			return;
		}
		if (act.topic == Topic.BEG || act.topic == Topic.BRIBE || act == Act.ASK_RULES || act == Act.ASK_GEAR) {
			// (a captor answers his captive's begging or bribe, CaptorTalk)
			CaptorTalk.answer(level, player, mob, act);
			return;
		}
		if (SPOKEN.contains(act) && !Languages.sharesTongue(player, mob)) {
			// (Andy's picks "hails=tone", "say=plain": words without a shared tongue don't land, only their tone a little)
			misheard(level, player, mob, act);
			return;
		}
		mob.getLookControl().setLookAt(player);
		if (Foes.answer(level, player, mob, act)) {
			// (a foe who came to have it out with you: this was your answer)
			return;
		}
		switch (act) {
			case GREET -> {
				LessonSteps.did(player, "talk.greet");
				greet(level, player, mob);
			}
			case COMPLIMENT -> compliment(level, player, mob);
			case WAVE, THANK, ENCOURAGE, JOKE, TEASE -> social(level, player, mob, act);
			case ANTAGONIZE -> antagonize(level, player, mob, 1.0F);
			case MOCK -> antagonize(level, player, mob, MOCK_RISE);
			case RUDE_GESTURE -> antagonize(level, player, mob, GESTURE_RISE);
			case LAUGH -> antagonize(level, player, mob, MOCK_RISE);
			case DEFUSE -> defuse(level, player, mob, 0.0F);
			case APOLOGISE -> defuse(level, player, mob, APOLOGY_BONUS);
			case STAND_DOWN -> standDown(level, player, mob);
			case TAKE_HAND -> {
				if (mob instanceof Villager v) {
					HandInHand.take(level, player, v);
				}
			}
			case ASK_LIKES -> Likes.ask(level, player, mob);
			case TELL_NEWS -> {
				if (mob instanceof Villager v) {
					News.tell(level, player, v);
				}
			}
			case SHOW_ME -> {
				if (mob instanceof Villager v) {
					ExpressionLessons.teach(level, player, v);
				}
			}
			case BUY_TITLE -> {
				if (mob instanceof Villager v) {
					CrierTitles.sell(level, player, v);
				}
			}
			case HAND_OVER -> Scraps.handOver(level, player, mob);
			case ASK_HEARD -> RumourChains.ask(level, player, mob);
			case ASK_NEWS -> RoadWord.tell(level, player, mob);
			case PARTY_WHO -> NamedParties.who(level, player, mob);
			case PARTY_TRADE -> NamedParties.trade(level, player, mob);
			case PARTY_WALK -> NamedParties.walk(level, player, mob);
			case PARTY_PART -> NamedParties.part(level, player, mob);
			case RIDE_ALONG -> RideAlong.along(level, player, mob);
			case RIDE_SLEEP -> RideAlong.sleep(level, player, mob);
			case RIDE_LEAVE -> RideAlong.leave(level, player, mob);
			case UNLIT_FREE -> UnlitTalk.free(level, player, mob);
			case UNLIT_SELL -> UnlitTalk.sell(level, player, mob);
			case BOAST -> Boasts.boast(level, player, mob);
			case CONFESS -> Confessions.confess(level, player, mob);
			case ASK_STAY -> Wayfarers.ask(level, player, mob);
			case WAYFARER_TREAT -> WayfarerHelp.ask(level, player, mob, WayfarerHelp.Help.TREAT);
			case WAYFARER_EXPLORE -> WayfarerHelp.ask(level, player, mob, WayfarerHelp.Help.EXPLORE);
			case WAYFARER_TEACH -> WayfarerHelp.ask(level, player, mob, WayfarerHelp.Help.TEACH);
			case WAYFARER_RAISE -> WayfarerHelp.ask(level, player, mob, WayfarerHelp.Help.RAISE);
			case WAYFARER_BREED -> WayfarerHelp.ask(level, player, mob, WayfarerHelp.Help.BREED);
			case WAYFARER_TRAIN -> WayfarerHelp.ask(level, player, mob, WayfarerHelp.Help.TRAIN);
			case WAYFARER_MAKE_UP -> WayfarerBonds.makeUp(level, player, mob);
			case WAYFARER_MEND -> WayfarerHelp.ask(level, player, mob, WayfarerHelp.Help.MEND);
			case WAYFARER_TALE -> WayfarerHelp.ask(level, player, mob, WayfarerHelp.Help.TALE);
			case WAYFARER_HUNT -> WayfarerHelp.ask(level, player, mob, WayfarerHelp.Help.HUNT);
			case ASK_DOING -> doing(level, player, mob);
			case ASK_ROOM -> Lodging.ask(level, player, mob);
			case PROPERTY -> Landlord.ask(level, player, mob);
			case HOUSE_ORDER -> HouseOrders.ask(level, player, mob);
			case RECRUIT_SQUAD -> RecruitingHalls.ask(level, player, mob);
			case GIVE_HAND -> {
				if (!SnowHands.ask(level, player, mob)) {
					LogHauls.askHand(level, player, mob);
				}
			}
			case OFFER_TRUCE -> Truces.offer(level, player, mob);
			case ASK_BURIAL -> Funerals.ask(level, player, mob);
			case ASK_JOIN -> Truces.join(level, player, mob);
			case TELL_TAKEN -> TakenHome.tell(level, player, mob);
			case ASK_WITHIN -> WithinTalk.ask(level, player, mob);
			case CALL_GUARD -> GuardSearches.accuse(level, player, mob);
			case HIRE_SMELTERY -> SmelteryWork.hire(level, player, mob);
			case SMELT_FOR_ME -> SmelteryWork.smelt(level, player, mob);
			case REPORT_PLOT -> Hits.report(level, player, mob);
			case BRIBE_JAILER -> Hearings.bribeJailer(level, player, mob);
			case HUSH_WITNESS -> Hearings.hush(level, player, mob);
			case SCARE_WITNESS -> Hearings.scare(level, player, mob);
			case BRIBE_OUT, LIFT_KEYS, PAY_FINE_FOR, SPEAK_FOR, BEG_PARDON_FOR -> Breakouts.hailed(level, player, mob, act);
			case HEAR_PRISONER -> JailQuests.hear(level, player, mob);
			case PRESS_CULPRIT -> JailQuests.press(level, player, mob);
			case ASK_OVERHEARD -> Overhearing.ask(level, player, mob);
			case COME_TO_BED -> SharedBeds.callToBed(level, player, mob);
			case SPARE_WATER -> WaterAsks.spare(level, player, mob);
			case BUY_WATER -> WaterAsks.buy(level, player, mob);
			case TAN_HIDES -> LeatherTrade.tan(level, player, mob);
			case BUY_HIDES -> LeatherTrade.buy(level, player, mob);
			case SELL_HIDES -> LeatherTrade.sell(level, player, mob);
			case KNOW_ABOUT -> {
				if (mob instanceof Villager v) {
					PrivatePapers.blackmail(level, player, v);
				}
			}
			case ASK_RULES, ASK_GEAR, ASK_WATCH, ASK_WAY, STIR, TEACH, BEG_WATER, BEG_FOOD, BRIBE, GIVE, ASK_PASS, TOGETHER_SCENE, TOGETHER_RUN, NOW, HELP, SOOTHE, SHOO, OFFER_FOOD, PET, SIT,
				COME -> {
				// (only ever offered to one in chains, or by one in chains to their captors, or to an animal: answered above; a shout
				// for help never waits on an answer)
			}
		}
	}

	/**
	 * A wave, thanks, encouragement, a joke or a tease: how it goes down is their nature's ({@link #liking}). Liked, it eases
	 * tension a point and (the first time each day for each act) is worth a heart with MCA's folk; neither here nor there,
	 * half a point; disliked, it puts half a point on, and a tease that lands badly costs a heart. The same act again
	 * straight off wears thin ({@link #AGAIN_TICKS}); someone who can't stand you, or already squaring up, isn't having it.
	 */
	/**
	 * (Andy, 2026-12-12: NPCs "should have to know the illager tounge and any other language to converse with you") The acts
	 * that are words: said to someone who doesn't share a tongue with you ({@link Languages#sharesTongue}) they don't land,
	 * and they say they don't understand ({@link #misheard}). A greeting, a wave, thanks, a laugh, a rude gesture, standing
	 * down, a hand taken, something handed over, a petting and food held out need no words and go on as ever.
	 */
	static final java.util.Set<Act> SPOKEN = java.util.EnumSet.of(Act.COMPLIMENT, Act.ENCOURAGE, Act.JOKE, Act.TEASE, Act.ANTAGONIZE,
		Act.MOCK, Act.DEFUSE, Act.APOLOGISE, Act.ASK_LIKES, Act.TELL_NEWS, Act.SHOW_ME, Act.BUY_TITLE, Act.ASK_HEARD, Act.BOAST,
		Act.CONFESS, Act.ASK_STAY, Act.WAYFARER_TREAT, Act.WAYFARER_EXPLORE, Act.WAYFARER_TEACH, Act.WAYFARER_RAISE, Act.WAYFARER_BREED,
		Act.WAYFARER_TRAIN, Act.WAYFARER_MAKE_UP, Act.WAYFARER_MEND, Act.WAYFARER_TALE, Act.WAYFARER_HUNT, Act.ASK_DOING, Act.ASK_ROOM,
		Act.PROPERTY, Act.HOUSE_ORDER, Act.ASK_OVERHEARD, Act.SPARE_WATER, Act.BUY_WATER, Act.TAN_HIDES, Act.BUY_HIDES, Act.SELL_HIDES,
		Act.KNOW_ABOUT, Act.ASK_WITHIN, Act.HIRE_SMELTERY, Act.SMELT_FOR_ME, Act.REPORT_PLOT,
		Act.BRIBE_JAILER, Act.HUSH_WITNESS, Act.BRIBE_OUT, Act.PAY_FINE_FOR, Act.SPEAK_FOR, Act.BEG_PARDON_FOR, Act.HEAR_PRISONER, Act.PRESS_CULPRIT,
		Act.ASK_NEWS, Act.PARTY_WHO, Act.PARTY_TRADE, Act.PARTY_WALK, Act.PARTY_PART, Act.RIDE_ALONG, Act.RIDE_SLEEP, Act.RIDE_LEAVE,
		Act.UNLIT_FREE, Act.UNLIT_SELL, Act.RECRUIT_SQUAD, Act.GIVE_HAND, Act.OFFER_TRUCE, Act.ASK_BURIAL, Act.ASK_JOIN, Act.TELL_TAKEN);
	/** Of those, the ones whose tone does something not understood ({@link #misheard}). */
	private static final java.util.Set<Act> TONED = java.util.EnumSet.of(Act.COMPLIMENT, Act.ENCOURAGE, Act.JOKE, Act.APOLOGISE, Act.DEFUSE,
		Act.ANTAGONIZE, Act.MOCK);
	/** Words not understood still carry their tone: this share of what the words would have done to their tension. */
	static final float TONE_SHARE = 0.25F;

	/**
	 * {@code act}, words {@code mob} doesn't understand: a warm voice (a compliment, encouragement, a joke, an apology, a calming
	 * word) eases their tension by {@link #TONE_SHARE} of a point, a cold one (an insult, a mock) puts that share of the
	 * usual rise on, and nothing else comes of it; they say they don't understand ({@link Languages#notUnderstood}). A foe
	 * isn't parleyed with this way.
	 */
	private static void misheard(ServerLevel level, ServerPlayer player, Mob mob, Act act) {
		if (!foe(mob, player)) {
			float by = switch (act) {
				case COMPLIMENT, ENCOURAGE, JOKE, APOLOGISE, DEFUSE -> -TONE_SHARE;
				case ANTAGONIZE -> rising(Temperaments.of(mob)) * TONE_SHARE;
				case MOCK -> rising(Temperaments.of(mob)) * MOCK_RISE * TONE_SHARE;
				default -> 0.0F;
			};
			nudge(mob, player, by);
		}
		Languages.notUnderstood(player, mob);
	}

	private static void social(ServerLevel level, ServerPlayer player, Mob mob, Act act) {
		RandomSource random = level.getRandom();
		long now = level.getGameTime();
		Mood m = mood(mob, player, true);
		float tension = level(m, mob, now);
		if (Recollections.rememberer(mob) && Recollections.refuses(mob, player)) {
			say(level, player, mob, "greet.cold." + random.nextInt(LINES), Speech.YELLOW);
			return;
		}
		if (tension >= SQUARE) {
			say(level, player, mob, "greet.tense." + random.nextInt(LINES), Speech.YELLOW);
			return;
		}
		boolean again = m.lastAct == act.ordinal() && now - m.lastActAt < AGAIN_TICKS;
		m.lastAct = act.ordinal();
		m.lastActAt = now;
		if (again) {
			say(level, player, mob, "again." + random.nextInt(LINES), Speech.YELLOW);
			return;
		}
		int liking = liking(act, Temperaments.of(mob));
		set(m, tension + (liking > 0 ? -1.0F : liking < 0 ? 0.5F : -0.5F), now);
		String tone = liking > 0 ? "liked" : liking < 0 ? "disliked" : "flat";
		say(level, player, mob, act.key() + "." + tone + "." + random.nextInt(LINES), liking < 0 ? Speech.YELLOW : Speech.WHITE);
		long day = Deeds.today(level.getServer());
		if (m.heartDay != day) {
			m.heartDay = day;
			m.heartActs = 0;
			m.heartMore = 0;
		}
		if (liking == 0 || act.in(m.heartActs, m.heartMore)) {
			return;
		}
		m.heartActs |= act.bit();
		m.heartMore |= act.hiBit();
		if (liking > 0) {
			if (act == Act.JOKE || act == Act.TEASE) {
				// (Andy's pick E3) a joke that lands: they find you a little funnier
				Opinions.laughed(mob, player);
			}
			if (m.keptDay != day && Recollections.rememberer(mob)) {
				Recollections.remember(mob, player, Recollections.Kind.KIND, Component.empty());
			}
			m.keptDay = day;
			McaCompat.hearts(mob, player, 1);
		} else if (act == Act.TEASE) {
			if (m.rudeDay != day && Recollections.rememberer(mob)) {
				Recollections.remember(mob, player, Recollections.Kind.RUDE, Component.empty());
			}
			m.rudeDay = day;
			McaCompat.hearts(mob, player, -1);
		}
	}

	/** Asked what's on their mind: they answer to the thought bubble over them ({@link ThoughtBubbles}). */
	private static void doing(ServerLevel level, ServerPlayer player, Mob mob) {
		RandomSource random = level.getRandom();
		if (Recollections.rememberer(mob) && Recollections.refuses(mob, player)) {
			say(level, player, mob, "greet.cold." + random.nextInt(LINES), Speech.YELLOW);
			return;
		}
		// ((b3) on an errand, or stopped from one a moment ago: where they're off to: Courses)
		Component where = Courses.line(mob);
		if (where != null) {
			Speech.sayTo(level, mob, player, where, Speech.WHITE);
			return;
		}
		// ((Andy's picks w3, g1) at their trade's bench, or on the way to market and back: their own words for it)
		Component trade = SteadingTrips.line(level, mob);
		if (trade == null && mob instanceof Villager out) {
			trade = Lumberjacks.line(level, out);
			if (trade == null) {
				trade = Trappers.line(level, out);
			}
			if (trade == null) {
				trade = SteadingRounds.line(level, out);
			}
			// ((p2) a prospector tells you roughly where they saw ore showing)
			if (trade == null && (!WorkScenes.working(out) || random.nextBoolean())) {
				trade = Prospectors.told(level, out);
			}
		}
		if (trade == null && mob instanceof Villager worker && WorkScenes.working(worker) && HomesteadTrades.of(worker) != null) {
			trade = Component.translatable("hail.jaymoskingdoms.doing.work." + HomesteadTrades.of(worker).id() + "." + random.nextInt(LINES));
		}
		if (trade != null) {
			Speech.sayTo(level, mob, player, trade, Speech.WHITE);
			return;
		}
		byte icon = ThoughtBubbles.current(player, mob);
		// ((r11) what's next in their day, unless something's pressing on them: DayPlans)
		Component plan = icon == ThoughtBubbles.HUNGRY || icon == ThoughtBubbles.FRIGHTENED ? null : DayPlans.line(level, mob);
		if (plan != null) {
			Speech.sayTo(level, mob, player, plan, Speech.WHITE);
			return;
		}
		String about = switch (icon) {
			case ThoughtBubbles.HUNGRY -> "hungry";
			case ThoughtBubbles.MISSING_TOOL -> "idle";
			case ThoughtBubbles.CHATTING -> "chatting";
			case ThoughtBubbles.SLEEPY -> "sleepy";
			case ThoughtBubbles.FRIGHTENED -> "frightened";
			case ThoughtBubbles.HAPPY -> "happy";
			case ThoughtBubbles.PONDERING -> "pondering";
			case ThoughtBubbles.SHOOING -> "stray";
			case ThoughtBubbles.FIRE -> "fire";
			default -> "nothing";
		};
		Component read = about.equals("nothing") && mob instanceof Villager reader ? ErrandWork.readLine(reader) : null;
		if (read != null) {
			// ((Andy's pick e7) nothing much on: what they read lately)
			Speech.sayTo(level, mob, player, read, Speech.WHITE);
			return;
		}
		say(level, player, mob, "doing." + about + "." + random.nextInt(LINES), Speech.WHITE);
	}

	private static void greet(ServerLevel level, ServerPlayer player, Mob mob) {
		if (foe(mob, player)) {
			parley(level, player, mob, 1.0F);
			return;
		}
		// (Andy's pick A12) a neighbour a friend asked you to say hello to
		FriendAsks.greeted(player, mob);
		// (one fond of you may let slip a habit of a foe of yours they're close to)
		FoeHabits.gossip(level, player, mob);
		// (Andy's pick E5) and they take in how you look
		Likes.lookedAt(level, player, mob);
		long now = level.getGameTime();
		Mood m = mood(mob, player, true);
		float tension = level(m, mob, now);
		// (Andy's Kingdom Come pick w3) one who looks filthy or bloodied is greeted colder, and the greeting eases nothing
		String unkempt = Stench.unkempt(mob, player);
		set(m, unkempt != null ? tension : tension - 1.0F, now);
		Temperament t = Temperaments.of(mob);
		Component follow = AfterTalks.followUp(player, mob);
		if (follow != null) {
			// (Andy's pick c1, 2026-12-17) just after a talk: they pick up what it was about, not a fresh greeting
			Speech.sayTo(level, mob, player, follow, Speech.WHITE);
		} else if (Recollections.rememberer(mob) && Recollections.refuses(mob, player)) {
			say(level, player, mob, "greet.cold." + level.getRandom().nextInt(LINES), Speech.YELLOW);
		} else if (tension >= TENSE) {
			say(level, player, mob, "greet.tense." + level.getRandom().nextInt(LINES), Speech.YELLOW);
		} else if (Brands.wary(mob, player)) {
			// (Andy's Kingdom Come pick w5) one their court branded: greeted as the known crook they are
			say(level, player, mob, "greet.branded." + level.getRandom().nextInt(UNKEMPT_LINES), Speech.YELLOW);
		} else if ("bloodied".equals(unkempt)) {
			say(level, player, mob, "greet.bloodied." + level.getRandom().nextInt(UNKEMPT_LINES), Speech.YELLOW);
		} else if ("filthy".equals(unkempt)) {
			say(level, player, mob, "greet.filthy." + level.getRandom().nextInt(UNKEMPT_LINES), Speech.YELLOW);
		} else if (KarmaMarks.seenLight(player) >= 2 && level.getRandom().nextBoolean()) {
			// (Andy's pick A2) folk nod to one whose good shows on them
			say(level, player, mob, "greet.honoured." + level.getRandom().nextInt(LINES), Speech.WHITE);
		} else if (NobleTyrants.hail(level, mob, player) instanceof String plain) {
			// (Andy's noble tyrant, q29) plain words about law and truth; "not your fight" to a woman sworn to him
			say(level, player, mob, plain, Speech.WHITE);
		} else if (t != null) {
			say(level, player, mob, "greet." + t.key() + "." + level.getRandom().nextInt(NATURE_LINES), Speech.WHITE);
		}
	}

	private static void compliment(ServerLevel level, ServerPlayer player, Mob mob) {
		if (foe(mob, player)) {
			parley(level, player, mob, 0.8F);
			return;
		}
		long now = level.getGameTime();
		Mood m = mood(mob, player, true);
		float tension = level(m, mob, now);
		if (now - m.flatteryAt > FLATTERY_TICKS) {
			m.flattery = 0;
		}
		m.flattery++;
		m.flatteryAt = now;
		Temperament t = Temperaments.of(mob);
		boolean refuses = Recollections.rememberer(mob) && Recollections.refuses(mob, player);
		if (refuses) {
			say(level, player, mob, "greet.cold." + level.getRandom().nextInt(LINES), Speech.YELLOW);
			return;
		}
		if (m.flattery > FLATTERY_MOST || t == Temperament.SUSPICIOUS && m.flattery > 1) {
			say(level, player, mob, "compliment.flattery." + level.getRandom().nextInt(LINES), Speech.YELLOW);
			return;
		}
		float ease = easing(t, tension);
		set(m, tension - ease, now);
		if (t != null) {
			say(level, player, mob, "compliment." + t.key() + "." + level.getRandom().nextInt(NATURE_LINES), ease > 0.0F ? Speech.WHITE : Speech.YELLOW);
		}
		long day = Deeds.today(level.getServer());
		if (ease >= 1.0F && m.keptDay != day) {
			// the first that lands each day: kind words remembered, and a heart with MCA's folk
			m.keptDay = day;
			if (Recollections.rememberer(mob)) {
				Recollections.remember(mob, player, Recollections.Kind.KIND, Component.empty());
			}
			McaCompat.hearts(mob, player, 1);
		}
	}

	/** A slight ({@code weight}: a mock cuts deeper, a rude gesture less than words). */
	private static void antagonize(ServerLevel level, ServerPlayer player, Mob mob, float weight) {
		RandomSource random = level.getRandom();
		if (foe(mob, player)) {
			// a foe needs no more reason than that
			say(level, player, mob, "antagonize.foe." + random.nextInt(LINES), Speech.RED);
			untruce(mob, player);
			Comrades.aim(mob, player);
			return;
		}
		long now = level.getGameTime();
		Mood m = mood(mob, player, true);
		float tension = level(m, mob, now);
		Temperament t = Temperaments.of(mob);
		// what they think of you takes the edge off a slight, or puts one on it
		float lean = Recollections.rememberer(mob) ? Mth.clamp(Recollections.leaning(mob, player) * LEANING_EASE, -LEANING_MOST, LEANING_MOST) : 0.0F;
		float rise = Math.max(0.5F, rising(t) - lean) * weight;
		if (t == Temperament.CHEERFUL && tension < 0.5F) {
			// the cheerful laugh off the first
			rise = 0.5F;
		}
		float now2 = tension + rise;
		set(m, now2, now);
		long day = Deeds.today(level.getServer());
		if (m.rudeDay != day) {
			m.rudeDay = day;
			if (Recollections.rememberer(mob)) {
				Recollections.remember(mob, player, Recollections.Kind.RUDE, Component.empty());
			}
			McaCompat.hearts(mob, player, -1);
		}
		// ((Andy's pick c1) the next thing they say to you is about it: a cold look)
		AfterTalks.about(player, mob, AfterTalks.Subject.INSULT, level.getGameTime() + AfterTalks.FOLLOW_TICKS);
		if (now2 >= BLOWS) {
			blows(level, player, mob, m, t);
		} else if (now2 >= SQUARE) {
			squareUp(level, player, mob, m, t);
		} else if (now2 >= TENSE) {
			say(level, player, mob, "antagonize.warn." + random.nextInt(LINES), Speech.YELLOW);
		} else if (t != null) {
			say(level, player, mob, "antagonize." + t.key() + "." + random.nextInt(RETORT_LINES), Speech.YELLOW);
		}
	}

	/** Pushed far enough: they square up, or (by nature) run or walk off. */
	private static void squareUp(ServerLevel level, ServerPlayer player, Mob mob, Mood m, @Nullable Temperament t) {
		// (a talk under way ends here: no more chat once it has come to this)
		Conversations.ends(player, mob);
		RandomSource random = level.getRandom();
		if (t == Temperament.TIMID) {
			run(level, player, mob);
			return;
		}
		if (walksOff(t)) {
			say(level, player, mob, "antagonize.walk_off." + random.nextInt(LINES), Speech.YELLOW);
			backOff(mob, player);
			return;
		}
		say(level, player, mob, "antagonize.square." + random.nextInt(LINES), Speech.RED);
		m.squaredUntil = level.getGameTime() + SQUARE_TICKS;
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1.0F, 0.8F);
	}

	/** Past bearing: the bold, proud and spiteful swing first, a guard shoves you back, the rest are done with you. */
	private static void blows(ServerLevel level, ServerPlayer player, Mob mob, Mood m, @Nullable Temperament t) {
		// (a talk under way ends here: no more chat once it has come to this)
		Conversations.ends(player, mob);
		RandomSource random = level.getRandom();
		m.squaredUntil = 0L;
		if (t == Temperament.TIMID) {
			run(level, player, mob);
			return;
		}
		if (mob instanceof Folk folk && folk.combatant()) {
			shove(level, player, mob);
			set(m, SQUARE, level.getGameTime());
			return;
		}
		if (fightsOverWords(mob) && Retaliation.provoked(player, level, mob)) {
			say(level, player, mob, "antagonize.punch." + random.nextInt(LINES), Speech.RED);
			return;
		}
		say(level, player, mob, "antagonize.walk_off." + random.nextInt(LINES), Speech.YELLOW);
		backOff(mob, player);
	}

	/** Talking it down ({@code bonus}: an apology is likelier to be taken). */
	private static void defuse(ServerLevel level, ServerPlayer player, Mob mob, float bonus) {
		if (foe(mob, player)) {
			parley(level, player, mob, 1.2F);
			return;
		}
		long now = level.getGameTime();
		Mood m = mood(mob, player, true);
		float tension = level(m, mob, now);
		float lean = Recollections.rememberer(mob) ? Mth.clamp(Recollections.leaning(mob, player) * 0.03F, -0.2F, 0.2F) : 0.0F;
		float chance = calming(Temperaments.of(mob)) - CALM_PER_POINT * Math.max(0.0F, tension - TENSE) + lean + bonus;
		if (level.getRandom().nextFloat() < chance) {
			set(m, tension - 3.0F, now);
			m.squaredUntil = 0L;
			if (!Retaliation.talkedDown(player, level, mob)) {
				Retaliation.letGo(player, level, mob);
			}
			calm(mob);
			// (a grudge they hold eases a little for it)
			Foes.eased(mob, player, Foes.DEFUSED);
			say(level, player, mob, "defuse.ok." + level.getRandom().nextInt(LINES), Speech.WHITE);
		} else {
			set(m, tension + 0.5F, now);
			say(level, player, mob, "defuse.no." + level.getRandom().nextInt(LINES), Speech.RED);
		}
	}

	/**
	 * (busy-fighting pick s2) A way out said to one of the people fighting {@code player}: stand down and sorry go as they
	 * would with anyone set on you ({@link #standDown}, {@link #defuse}); an offer in a scrap is the pay-off a purse in hand
	 * makes ({@link Retaliation#offered}). Taken, they let the scrap go ({@link Retaliation#letGo}).
	 */
	private static void wayOut(ServerLevel level, ServerPlayer player, Mob mob, Act act) {
		if (mob instanceof PathfinderMob pm) {
			TalkBusy.logFight(pm, player, new TalkBusy.Fight(player, "hailed with " + act.key()));
		}
		mob.getLookControl().setLookAt(player);
		switch (act) {
			case STAND_DOWN -> standDown(level, player, mob);
			case APOLOGISE -> defuse(level, player, mob, APOLOGY_BONUS);
			case BRIBE -> {
				if (!Retaliation.offered(player, level, mob)) {
					say(level, player, mob, "parley.no." + level.getRandom().nextInt(LINES), Speech.RED);
				}
			}
			default -> {
			}
		}
	}

	private static void standDown(ServerLevel level, ServerPlayer player, Mob mob) {
		// (a talk under way ends here: no more chat once it has come to this)
		Conversations.ends(player, mob);
		RandomSource random = level.getRandom();
		long now = level.getGameTime();
		boolean foe = foe(mob, player);
		Temperament t = Temperaments.of(mob);
		// got the drop on them: not set on you yet, and you behind them or them still making up their mind
		boolean caught = Comrades.target(mob) != player && (behind(player, mob) || ThinkFirst.share(mob, player) > 0.0);
		float chance = caught ? yieldingCaught(t) : yieldingFaced(t);
		if (mob.getHealth() < mob.getMaxHealth() * 0.5F) {
			chance += HURT_YIELD;
		}
		long day = Deeds.today(level.getServer());
		Mood m = mood(mob, player, true);
		if (!foe && m.threatDay != day) {
			m.threatDay = day;
			if (Recollections.rememberer(mob)) {
				Recollections.remember(mob, player, Recollections.Kind.THREATENED, Component.empty());
			}
		}
		if (random.nextFloat() < chance) {
			say(level, player, mob, "stand_down.yield." + random.nextInt(LINES), Speech.YELLOW);
			if (foe) {
				truce(mob, player, TRUCE_YIELD_TICKS);
				Retaliation.letGo(player, level, mob);
			} else {
				set(m, TENSE - 1, now);
				m.squaredUntil = 0L;
				Retaliation.talkedDown(player, level, mob);
			}
			calm(mob);
			if (t == Temperament.TIMID && mob instanceof Villager v) {
				Frights.scare(level, v, player.position());
			} else {
				backOff(mob, player);
			}
			return;
		}
		say(level, player, mob, "stand_down.no." + random.nextInt(LINES), Speech.RED);
		if (foe) {
			untruce(mob, player);
			Comrades.aim(mob, player);
		} else if (t == Temperament.TIMID) {
			run(level, player, mob);
		} else if (fightsOverWords(mob) && Retaliation.provoked(player, level, mob)) {
			m.squaredUntil = 0L;
		} else {
			backOff(mob, player);
		}
	}

	/** A foe's parley: if it takes ({@link #parleying}, halved for one already set on you), they leave you be a while. */
	private static void parley(ServerLevel level, ServerPlayer player, Mob mob, float weight) {
		RandomSource random = level.getRandom();
		if (IllagerBlood.kin(mob, player)) {
			// (Dege, 2026-12-12) an illager hailed by one of its own blood greets them as kin: nothing to parley
			Speech.sayTo(level, mob, player, IllagerTalk.kinGreeting(random), Speech.WHITE);
			return;
		}
		boolean after = Comrades.target(mob) == player;
		float chance = parleying(Temperaments.of(mob)) * weight * (after ? 0.5F : 1.0F);
		if (random.nextFloat() < chance) {
			truce(mob, player, TRUCE_TICKS);
			Retaliation.letGo(player, level, mob);
			calm(mob);
			say(level, player, mob, "parley.ok." + random.nextInt(LINES), Speech.WHITE);
		} else {
			say(level, player, mob, "parley.no." + random.nextInt(LINES), Speech.RED);
			untruce(mob, player);
			Comrades.aim(mob, player);
		}
	}

	// ---- what they do ------------------------------------------------------------------------------------------------

	private static void say(ServerLevel level, ServerPlayer player, Mob mob, String key, int color) {
		// (in their tongue, a goblin's broken and an old-tongued knight's old: Speech.sayTo, Languages.heard)
		Speech.sayTo(level, mob, player, Component.translatable("hail.jaymoskingdoms." + key), color);
	}

	private static void truce(Mob mob, ServerPlayer player, int ticks) {
		TRUCES.computeIfAbsent(mob.getUUID(), k -> new HashMap<>()).put(player.getUUID(), mob.level().getGameTime() + ticks);
		if (Comrades.target(mob) == player) {
			Comrades.stand(mob);
		}
	}

	private static void untruce(Mob mob, ServerPlayer player) {
		Map<UUID, Long> truces = TRUCES.get(mob.getUUID());
		if (truces != null) {
			truces.remove(player.getUUID());
		}
	}

	/** Back to their day: no squaring up, nowhere to walk to that was about you. */
	private static void calm(Mob mob) {
		if (mob instanceof Villager v) {
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		} else {
			mob.getNavigation().stop();
		}
	}

	/** A timid one runs off with a cry. */
	private static void run(ServerLevel level, ServerPlayer player, Mob mob) {
		// (a talk under way ends here: no more chat once it has come to this)
		Conversations.ends(player, mob);
		say(level, player, mob, "antagonize.flee." + level.getRandom().nextInt(LINES), Speech.YELLOW);
		if (mob instanceof Villager v) {
			Frights.scare(level, v, player.position());
		} else {
			backOff(mob, player);
		}
	}

	/** They step away from you a few blocks. */
	private static void backOff(Mob mob, ServerPlayer player) {
		HailAttention.let(mob);
		if (mob instanceof PathfinderMob pm && !(mob instanceof Villager)) {
			Vec3 to = DefaultRandomPos.getPosAway(pm, BACK_OFF, 4, player.position());
			if (to != null) {
				pm.getNavigation().moveTo(to.x, to.y, to.z, 1.0);
			}
		}
	}

	/** A guard's shove: a push back and a word, no harm done. */
	private static void shove(ServerLevel level, ServerPlayer player, Mob mob) {
		say(level, player, mob, "antagonize.shove." + level.getRandom().nextInt(LINES), Speech.RED);
		mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		player.knockback(0.8, mob.getX() - player.getX(), mob.getZ() - player.getZ(), level.damageSources().mobAttack(mob), 0.0F);
		player.needsSync = true;
		player.syncVelocity = true;
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.PLAYERS, 0.8F, 0.8F);
	}

	/** {@code player} stands behind {@code mob} (out of the front half of its view). */
	private static boolean behind(ServerPlayer player, Mob mob) {
		Vec3 facing = Vec3.directionFromRotation(0.0F, mob.getYHeadRot());
		Vec3 to = player.position().subtract(mob.position()).multiply(1.0, 0.0, 1.0);
		return to.lengthSqr() > 1.0E-4 && facing.dot(to.normalize()) < 0.0;
	}

	// ---- every tick --------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel overworld = server.overworld();
		long now = overworld.getGameTime();
		// answers that are due
		for (Iterator<Reply> it = REPLIES.iterator(); it.hasNext();) {
			Reply r = it.next();
			if (r.at > now) {
				continue;
			}
			it.remove();
			ServerPlayer player = server.getPlayerList().getPlayer(r.player);
			if (player != null && player.level().getEntity(r.who) instanceof Mob mob) {
				answer(player.level(), player, mob, r.act);
			}
		}
		// what they picked too soon after their last words, now it's time
		if (!NEXT.isEmpty()) {
			for (Map.Entry<UUID, Next> e : List.copyOf(NEXT.entrySet())) {
				ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
				if (player == null) {
					NEXT.remove(e.getKey());
				} else if (e.getValue().at <= now) {
					NEXT.remove(e.getKey());
					hail(player, e.getValue().id, e.getValue().act, null);
				}
			}
		}
		// what each player can say to whom their social lock holds; somebody new at once, not up to five ticks on
		boolean fifth = now % 5L == 0L;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			LivingEntity who = PowersCompat.lockFocus(player);
			if (!fifth) {
				if (who == null) {
					LOOKED.remove(player.getUUID());
					continue;
				}
				if (who.getUUID().equals(LOOKED.put(player.getUUID(), who.getUUID()))) {
					continue;
				}
			}
			Offer offer = Offer.NONE;
			long[] can = who != null && PowersCompat.lockTarget(player) == null ? sayable(player, who) : null;
			if (can != null) {
				can = fitting(player, who, can);
				Mood m = mood(who, player, false);
				int tension = (int)Math.max(0.0F, m == null ? KarmaMarks.lean(player, who) : level(m, who, player.level().getGameTime()));
				// (an animal's middle of the wheel: whose it is, and how it feels about you)
				long known = who instanceof Mob beast && AnimalHails.animal(beast) ? AnimalHails.packed(player, beast) : Likes.packed(player, who);
				offer = new Offer(who.getId(), tension, can[0], known, can[1], who instanceof Mob mob && CaptorTalk.holds(player, mob), last(can));
			}
			if (!offer.equals(OFFERED.get(player.getUUID())) && ServerPlayNetworking.canSend(player, Offer.TYPE)) {
				OFFERED.put(player.getUUID(), offer);
				ServerPlayNetworking.send(player, offer);
			}
		}
		if (!fifth) {
			return;
		}
		// those squaring up stand and face you
		for (var e : MOODS.entrySet()) {
			for (var pm : e.getValue().entrySet()) {
				Mood m = pm.getValue();
				if (m.squaredUntil <= now) {
					continue;
				}
				ServerPlayer player = server.getPlayerList().getPlayer(pm.getKey());
				if (player == null || !(player.level().getEntity(e.getKey()) instanceof Mob mob) || !mob.isAlive() || mob.distanceTo(player) > SQUARE_REACH
					|| Retaliation.brawling(mob)) {
					m.squaredUntil = 0L;
					continue;
				}
				mob.getLookControl().setLookAt(player);
				calm(mob);
			}
		}
		if (now % 1200L == 0L) {
			// forget what has long cooled off, and truces run out
			MOODS.values().removeIf(moods -> {
				moods.values().removeIf(m -> now - m.at > 20L * 60 * 10 && m.squaredUntil <= now);
				return moods.isEmpty();
			});
			TRUCES.values().removeIf(truces -> {
				truces.values().removeIf(until -> until <= now);
				return truces.isEmpty();
			});
		}
	}
}
