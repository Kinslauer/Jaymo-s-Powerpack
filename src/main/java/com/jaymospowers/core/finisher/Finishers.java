package com.jaymospowers.core.finisher;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.armory.TaczGuns;
import com.jaymospowers.core.BladeBlood;
import com.jaymospowers.core.Carry;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.LimbBoxes;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.wounds.BodyPlan;
import com.jaymospowers.core.wounds.Breaks;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.power.arsenal.ArsenalFlintlock;
import com.jaymospowers.power.darktide.DarktideStatus;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.15.98) Finishers. Andy: "every weapon should be able to right click and hold a downed enemy, and then do a unique
 * finisher animation". Hold use (not sneaking: sneak + use stays the revive and the pick-up) on someone downed for
 * a hold and you finish them: one move per kind of weapon in your main hand ({@link Kind}), read off the
 * item's tags and name, so a weapon forged at the Tinker Station or another mod's falls in with its kind.
 * <p>
 * (0.15.110) Andy: "make the execution only possible with bare hands, and only activated after tapping the target three
 * times. this is to prevent accidental neck snaps. Also make all the other executions unlocked in the combat arts tree
 * replacing the current executioner function". So the neck snap is bare hands only, on the {@link #TAPS}th quick tap (a
 * hold does nothing), and anything else that isn't a weapon (a torch, a loaf) finishes nobody. The weapons' finishers
 * are Kingdoms' Combat Arts perk Executioner ({@link #weaponsUnlocked}); without it a hold with a weapon does nothing.
 * <p>
 * The move plays out on its own once begun: you stand rooted facing them (no walking, jumping, swinging or using), the
 * body drawn by {@code FinisherPose} on every client, and the blows land on its beats (sound, blood or bone, a jolt
 * through the body). The last blow is their death, credited to you ({@link Downed#execute}); an axe takes the head
 * first. It stops, sparing them, if you're downed or die, or they get up, are carried off or end up out of reach.
 * <p>
 * Not on tamed animals (someone's dog or horse), and only one finisher on a body at a time. A plain tap on a downed
 * guard still has Kingdoms take its weapons first.
 * <p>
 * (0.15.114) Andy: "the pointblank finisher should use a bullet and actually play the blast", and "neck break should take
 * 5s to finish". Guns (our TaCZ flintlocks, TaCZ's own, the Void Armory's) have their own finisher, {@link Kind#GUN}: it
 * needs a round in the gun, spends it, and fires with the gun's own shot (through TaCZ), flash and smoke. A bow or
 * crossbow likewise needs an arrow and spends it ({@link #loaded}, {@link #spend}). The neck snap is a slow strangle-hold
 * now, the snap {@link Kind#FIST}'s 100th tick.
 * <p>
 * (0.15.146) Andy: "add a basic execution to weapons that is available to all, and faster than a bare hand neck snap? a
 * wild slam with anything blunt, (using tools like a bow or fishing rod heavily damages them), and stabbing through with
 * a struggle to remove the weapon with anything bladed. Axes slam too. Also the player should be in the correct area for
 * a neck snap, like near the head on any humanoid". Without Executioner a held weapon now plays a basic move
 * ({@link #basic}): {@link Kind#IMPALE} for a blade, {@link Kind#SLAM} for everything else, axes and guns included, and
 * any tool that wears (a bow, a fishing rod, a shovel) slams too, taking {@link #IMPROVISED_WEAR} of its durability a
 * blow ({@link #wear}). A bow or crossbow with nothing to shoot slams even with Executioner. The neck snap's taps only
 * count kneeling at a person's head ({@link #atHead}).
 * <p>
 * (0.16.8) Andy: "the suits should have their own executions". With the symbiote suit showing (any form) and nothing in
 * the main hand, the hold is a weapon's (no Executioner: the suit is the weapon) and plays
 * one of {@code WebExecutions}' moves instead of the neck snap; its own attachment counts as {@link #busy} and
 * {@link #targeted} here, so the roots, the camera and the body lying still are shared.
 * <p>
 * (0.17.7) Andy: "maybe execution should be on left click hold for 1.5s to confirm?", then "change it to shift + m1 hold. This
 * is so it doesnt interfere with z fighters". It is: <b>sneak + hold attack</b> on someone
 * downed or crippled (once {@link #COMMIT_TICKS}), any weapon and bare hands alike (the neck snap still only at the head; the
 * three taps are gone, the hold is the confirmation). (0.17.97: the click that starts it no longer
 * lands a blow, and no swing repeats while it charges: {@code FinisherClient.holdsAttack}.) Right-click held on
 * the downed is the revive now, and sneak + right-click held the lift, so none of the three is taken for another. Holding
 * attack on an entity repeats nothing in vanilla (only digging a block does), so the hold is free; the client says when it
 * starts and stops ({@link Execute}, from {@code FinisherClient}), and Z Fighter's held-attack combos stand aside while
 * it's aimed at someone helpless.
 * <p>
 * (0.17.181) Andy: "add a smashing execution with a rock". A loose rock ({@code GroundRocks}) in the main hand plays
 * {@link Kind#ROCK}, everyone's (no Executioner: anyone can pick up a rock): down on a knee at their head, the off hand
 * pinning them, the rock brought down again and again, the last with both hands, which breaks it (one rock is used up).
 * <p>
 * (0.18.46) Andy: "z fighter needs at least 3 bare handed executions, maybe more with different forms, for example
 * frostborn should use the beam". A Z Fighter's empty hands play one of the {@code Z_*} kinds ({@link Strike#KI}) instead
 * of the neck snap, as the suit's play its own: no Executioner, anywhere round the body. What they pick, cost and look like
 * is {@code ZFighterExecutions}'; the hold, roots and poses are the same as every finisher's.
 * <p>
 * (0.19.78) Andy: "executions need a button, or a better indicator. it should be 3 bars that fill ... maybe we try a double
 * left click as the override? im trying to stay away from buttons". The hold's the same 1.5 s, drawn as {@link #HOLD_BARS}
 * bars under the crosshair (the old Charge) in place of the action-bar dots; the third filled, it plays. Sneak + a double
 * click on them fills it at once (the old Rush): the same checks, only no wait, and the kill (questioning still takes the hold).
 * Andy: "you must sneak and double click + hold, now releasing the hold before the execution kills, will cancel it": the
 * double click's execution goes on only while its second press is held ({@link Playing#held}); let go before the killing
 * blow and it's off, the body spared.
 * <p>
 * Andy (2026-12-02): "Executions should lock in the same way grabs do, if they manage to move you hit the ground and they
 * are spared, but the input is definite enough that it doesnt need the buffer loading bar anymore ... Same for stealth
 * kills and takedowns." The bars, the double click and letting go to call it off are gone: the press on someone you could
 * finish begins it at once (held while you close in, it begins the moment they're in reach: {@link #COMMIT_TICKS}), and
 * from then you're committed and they're held, as in a grapple ({@link ExecutionLock}). Moved off your spot before the
 * killing blow, by anything, or thrown off by them (a player mashing Sneak, a mob on its feet heaving), you hit the ground
 * and they're spared. The choice to question still comes up on the press, for those who may.
 */
public final class Finishers {
	/**
	 * How long attack must be held on someone you could finish before it begins (ticks). Andy, 2026-12-02: "the input is
	 * definite enough that it doesnt need the buffer loading bar anymore", so none: the press does it. (It was 30, drawn as
	 * three bars.) Raise it to bring a wait back; nothing draws it now.
	 */
	public static final int COMMIT_TICKS = 0;
	/** Held in the wrong place (the neck snap away from the head, bare hands on a machine): when the first reminder comes (ticks). */
	static final int HINT_AFTER = 6;
	/** (0.17.7) Held at the wrong end for the neck snap: the reminder comes this often (ticks). */
	static final int HEAD_HINT_EVERY = 20;
	/** (0.15.110) The Combat Arts perk (Jaymo's Kingdoms) that unlocks every weapon's finisher; bare hands need none. */
	static final String UNLOCK_PERK = "executioner";
	/** How far they may be from you for it to go on (blocks, past your reach for the use). */
	static final double SLACK = 1.0, MAX_DISTANCE = 4.0;
	/** Screen shake on a blow for you and the one being finished, and the last blow's for both and those around. */
	static final float BEAT_SHAKE = 0.6F, KILL_SHAKE = 1.4F, AROUND_SHAKE = 0.8F;
	static final double AROUND_RANGE = 10.0;
	/** (0.15.114) How far the point-blank shot is heard through TaCZ (blocks), and its shake for those around. */
	static final int SHOT_HEARD = 64;
	/** (0.20.100) Rounds a future gun needs in it for the three shots (fewer, and it's the one to the head). */
	static final int BURST_ROUNDS = 3;
	/** (0.20.100) How often an untrained one-handed shot ({@link Kind#FUTURE_WILD}) misses, and how far off it goes (blocks). */
	static final float WILD_MISS = 0.4F;
	static final double WILD_OFF = 0.45;
	/**
	 * (0.20.100) Where a future gun's one-handed muzzle is: this far from the eyes toward the shot (blocks, at most), this far
	 * out to the gun hand's side, and this far below the eyes (the arm's straight out from the shoulder).
	 */
	static final double ONE_HAND_REACH = 0.95, ONE_HAND_SIDE = 0.35, ONE_HAND_DROP = 0.3;
	static final float SHOT_AROUND_SHAKE = 0.5F;
	/**
	 * (0.15.146) The neck snap: how near their head your feet must be (blocks, across the ground), and where the head of
	 * someone downed lies from their middle, as a share of their height (a crawler's ahead, one on its back behind).
	 */
	static final double HEAD_REACH = 1.25, DOWNED_HEAD = 0.32, DOWNED_FEET = 0.555;
	/** (0.15.146) A basic move's wear on a tool that isn't made for it (share of its durability a blow, at least the minimum), and on a weapon. */
	static final float IMPROVISED_WEAR = 0.12F;
	static final int IMPROVISED_WEAR_MIN = 4, WEAPON_WEAR = 1;
	/** (0.18.97) How long you may hold someone for questioning (ticks), and when their talk opens (once the pose has settled). */
	public static final int QUESTION_TICKS = 20 * 60;
	static final int QUESTION_OPEN = 10;
	/**
	 * (2026-12-13: "npc's will notice a bow isnt a threat that close and turn on you during the interrogation") A bow drawn
	 * in the choke hold can't be loosed at the head it's pressed to: this many ticks into the questioning they see it,
	 * throw you off and go for you. A crossbow or a gun is a threat at any range, and holds them.
	 */
	static final int BOW_NO_THREAT = 50;
	/**
	 * (0.18.97) Kingdoms' perks that let you question the downed (any one): Strength's Rough Questions, Stealth's Quiet Word,
	 * Will's Interrogation. Andy: "it should be early on the tree, and available in stealth and strength as well".
	 */
	static final String ROUGH_PERK = "rough_questions", QUIET_PERK = "quiet_word", WILL_PERK = "interrogation";
	/** (0.18.97) Quiet Word's choke hold: how far round behind them you must be (degrees off the way they face). */
	static final float BEHIND_DEGREES = 110.0F;
	/**
	 * The stealth kill, everyone's ({@link #stealthKind}): sneak + hold attack from behind ({@link #BEHIND_DEGREES}) on one
	 * on their feet who hasn't noticed you, a weapon in hand, and they die where they stand, quietly. Someone asleep
	 * ({@link #asleep}) is taken the same way from any side, where they lie ({@link Kind#sleeper}), and never throws you off. How long the hold is
	 * at each rank of Kingdoms' Quick Work (ticks: none, one, two), and the biggest one it takes at each rank of Bigger Game:
	 * most health, tallest and widest (blocks). Bare hands do it only with Silent Snap; Into the Dark is Kingdoms' own.
	 * There's no hold to shorten now: Quick Work cuts the mark's chance to throw you off instead
	 * ({@link ExecutionLock#QUICK_WORK_HEAVE}).
	 */
	static final float[] STEALTH_HEALTH = {40.0F, 80.0F, 150.0F};
	static final float[] STEALTH_HEIGHT = {2.5F, 3.2F, 4.2F}, STEALTH_WIDTH = {1.0F, 1.6F, 2.2F};
	/** The Kingdoms (Stealth, Rogue's Arts) perks that better it. */
	static final String QUICK_WORK = "quick_work", BIGGER_GAME = "bigger_game", SILENT_SNAP = "silent_snap";
	/** Put on the player for each stealth kill, for Kingdoms (its Stealth experience and Into the Dark); taken off as it's read. */
	public static final String STEALTH_KILL_TAG = "jaymospowers_stealth_kill";
	/** Put beside {@link #STEALTH_KILL_TAG} for a loud stealth kill ({@link StealthArms.Loudness#LOUD}): Kingdoms gives no Into the Dark after it. */
	public static final String STEALTH_KILL_LOUD_TAG = "jaymospowers_stealth_kill_loud";
	/** A small body, finished with a blade, is sliced ({@link Kind#SLICE}): at most this tall and this wide standing (blocks, at its scale). */
	static final float SMALL_HEIGHT = 1.2F, SMALL_WIDTH = 1.0F;

	/** How a blow lands: what it sounds and looks like. */
	public enum Strike { CUT, STAB, CRUSH, PIERCE, SHOT, BOLT, BLAST, SNAP, KI, POWER,
		/** (0.18.97) No blow at all: they're held where they lie and questioned ({@link Kind#questioning}). */
		HOLD,
		/** A stealth kill's: taken from behind on their feet, quietly ({@link Kind#stealth}). */
		SILENT }

	/**
	 * One finisher per kind of weapon: how long it plays (ticks), the beats its blows land on (the last is the kill), how
	 * each lands, and what is heard as it begins. The poses are the client's ({@code FinisherPose}), keyed by name.
	 */
	public enum Kind {
		/** Run Through: the blade turned point down in both hands, raised, driven in, twisted and wrenched free. */
		SWORD(38, new int[] {17, 28}, Strike.STAB),
		/** Headsman's Stroke: a two-handed blade swung up over the shoulder and down in one great cleave. */
		GREATSWORD(36, new int[] {20}, Strike.CUT),
		/** Mercy Stroke: down on a knee, three quick stabs, and the throat drawn across. */
		DAGGER(40, new int[] {10, 14, 18, 28}, Strike.STAB),
		/** Executioner: feet planted, the axe raised high and brought down on the neck. The head comes off. */
		AXE(36, new int[] {21}, Strike.CUT),
		/** Skull Crusher: a blow, the weapon heaved up again, and a second brought down with everything behind it. */
		BLUNT(44, new int[] {14, 31}, Strike.CRUSH),
		/** Pinned: the spear turned point down, driven through, leant on, and wrenched out. */
		SPEAR(36, new int[] {14, 27}, Strike.PIERCE),
		/** Reaping: the polearm swept round behind, and down in a wide arc across them. */
		POLEARM(34, new int[] {20}, Strike.CUT),
		/** The staff twirled, then the butt driven down twice. */
		STAFF(38, new int[] {18, 27}, Strike.CRUSH),
		/** Loosed Close: an arrow nocked, drawn slow, aimed straight down, loosed. (0.15.114) Spends an arrow. */
		BOW(32, new int[] {22}, Strike.SHOT),
		/** A bolt to the heart: the crossbow levelled at them, and the trigger pulled. (0.15.114) Spends its bolt. */
		CROSSBOW(26, new int[] {13}, Strike.BOLT),
		/** (0.15.114) Point Blank: the gun brought up, cocked, aimed down at the head at arm's length, and fired. Spends a round. */
		GUN(30, new int[] {20}, Strike.BLAST),
		/**
		 * (0.20.100) Andy: "future guns should all have an execution, choosing from a single point blank shot to the head, or
		 * three shots with a semi or full auto weapon. it should use ammunition accurately and animate a one handed blast".
		 * Head Shot, a future gun's that works its own action (bolt, pump, break, single shot), or one with under three
		 * rounds left: stood over their head, the gun swung up in one hand, the arm straight down at it, one round, the kick.
		 */
		FUTURE_SHOT(28, new int[] {16}, Strike.BLAST),
		/** (0.20.100) Three Shots, a self-loading future gun's on semi: one-handed, two into the chest and one into the head, a beat apart. */
		FUTURE_BURST(34, new int[] {14, 18, 22}, Strike.BLAST),
		/** (0.20.100) Three Shots, a future gun's set to full auto (or burst): one-handed, the three ripped off on the trigger at once. */
		FUTURE_AUTO(30, new int[] {14, 16, 18}, Strike.BLAST),
		/**
		 * (0.20.100) Andy: "an empty gun fires once and can miss ... not empty, someone without executioner". Snap Shot, a
		 * loaded future gun's without the Executioner perk: one-handed, one round, and {@link #WILD_MISS} of the time it goes
		 * into the ground beside their head and they live.
		 */
		FUTURE_WILD(26, new int[] {14}, Strike.BLAST),
		/**
		 * Bare hands: kneel, take the head in both hands, and twist. (0.15.114) Andy: "neck break should take 5s to finish":
		 * a hold that strains twice against them before the snap at 5 s.
		 */
		FIST(118, new int[] {40, 70, 100}, Strike.SNAP),
		/** (0.15.146) Wild Slam, everyone's: whatever's in hand brought down on them three times, fast and hard. */
		SLAM(36, new int[] {10, 19, 28}, Strike.CRUSH),
		/**
		 * (0.15.146) Stabbed Through, everyone's: the blade driven down through them, then stuck, tugged at three times
		 * and wrenched free ({@link #after}, once they're dead).
		 */
		IMPALE(46, new int[] {12}, Strike.STAB, new int[] {21, 28, 34, 40}),
		/**
		 * (0.15.148) Ball and Chain, a flail's, (0.16.1) Executioner only: the ball whirled up overhead on its chain and brought down on
		 * them, whirled again, and down once more with everything behind it.
		 */
		FLAIL(46, new int[] {18, 36}, Strike.CRUSH),
		/**
		 * (0.15.148) Garrotte, the leather whip's, (0.16.1) Executioner only: the lash cracked round their neck ({@link #WHIP_CRACK}), then
		 * hauled tight, leaning back on it, until the neck goes.
		 */
		WHIP(64, new int[] {24, 42, 58}, Strike.SNAP),
		/**
		 * (0.17.181) Stoned, a loose rock's, everyone's: knelt at their head, the off hand pinning them, the rock raised and
		 * brought down three times, then lifted high in both hands and dropped onto the skull with everything behind it.
		 */
		ROCK(52, new int[] {12, 20, 28, 40}, Strike.CRUSH),
		// ---- (0.18.46) a Z Fighter's bare hands (ZFighterExecutions) ----------------------------------------------------
		/** Point-Blank: stood over them, a palm thrust down at the chest, the ki gathered in it, and let go. */
		Z_PALM(34, new int[] {22}, Strike.KI),
		/** Flurry: down on a knee, both fists into them too fast to count, and the last one, with ki, into the ground. */
		Z_FLURRY(46, new int[] {8, 11, 14, 17, 20, 23, 26, 36}, Strike.KI),
		/** Hammer Fist: both fists clasped overhead and brought down, heaved up again, and down hard enough to crack the ground. */
		Z_HAMMER(40, new int[] {14, 30}, Strike.KI),
		/** Cupped Wave, an Earthling's: the hands cupped at the hip, the ki gathered there, and thrust down at them in a beam. */
		Z_WAVE(46, new int[] {30}, Strike.KI),
		/** Crimson Cannon, a Warrior-born's: the arms flung wide as it gathers, the palms slammed together, and a heavy beam. */
		Z_CANNON(44, new int[] {28}, Strike.KI),
		/** Spiral Lance, a Verdant's: two fingers to the brow, crackling, then pointed down, and the spiral beam through them. */
		Z_LANCE(42, new int[] {30}, Strike.KI),
		/** Frost Needle, a Frost-born's: unhurried, one finger, a hair-thin beam through a leg, an arm, and then the head. */
		Z_NEEDLE(48, new int[] {12, 22, 36}, Strike.KI),
		/** Supernova Palm, in a Super form: on a knee, the palm on their chest, the aura poured through it until nothing's left. */
		Z_NOVA(44, new int[] {30}, Strike.KI),
		// ---- (0.18.97) questioning (Andy: "different animations for each weapon"): held over them, no blow, till it's over ------
		/** At Their Throat: down on a knee at their head, the edge laid against the throat, the off hand in their collar. */
		Q_BLADE(QUESTION_TICKS, new int[0], Strike.HOLD),
		/** Raised Over Them: stood over them, the weapon held high and ready to come down. */
		Q_BLUNT(QUESTION_TICKS, new int[0], Strike.HOLD),
		/** At Their Face: the bow drawn, the crossbow or gun levelled at their face from a pace off. */
		Q_AIM(QUESTION_TICKS, new int[0], Strike.HOLD),
		/** By the Collar: down on a knee, both fists in their collar, their head hauled up off the ground. */
		Q_GRIP(QUESTION_TICKS, new int[0], Strike.HOLD),
		/** (Quiet Word) The Choke Hold: taken from behind on their feet, an arm round the throat, the blade or fist at their ribs. */
		Q_CHOKE(QUESTION_TICKS, new int[0], Strike.HOLD),
		// ---- bare hands on a zombie (Andy, on fifth edition's Undead Fortitude: "add a zombie head smash or stomp execution,
		// that plays at random if you are unarmed") ----------------------------------------------------------------------
		/** Stamped Out: stood over the head, the foot lifted and brought down on it twice, then raised high and stamped through. */
		STOMP(38, new int[] {13, 23, 33}, Strike.CRUSH),
		/** Head on the Stone: down on a knee, the head taken in both hands, lifted and beaten on the ground three times. */
		HEAD_SMASH(46, new int[] {18, 30, 40}, Strike.CRUSH),
		// ---- a power holder's empty hands (PowerFinishers; Andy: "a qte finisher per power per enemy type"): two blows each, a
		// key asked before both (Prompts). Three shapes: a hand held out at them, a hand raised and brought down, both hands
		// out and hauled apart ---------------------------------------------------------------------------------------------
		/** Whatever Answers (Pocket Arsenal): a hand held out, the rift open over them; a blade drops to pin them, then a greater one through them. */
		P_ARSENAL(42, new int[] {16, 32}, Strike.POWER),
		/** Borrowed Hour (Chronokinesis): a hand held out, their time drawn off them in a pull, then all the rest of it. */
		P_CHRONO(42, new int[] {16, 32}, Strike.POWER),
		/** Deep Frost (Cryokinesis): a hand held out, frost up over them till they're frozen through, then broken like ice. */
		P_CRYO(42, new int[] {16, 32}, Strike.POWER),
		/** Breaking Pitch (Resonance): a hand held out, the note closing on their pitch, then sung through them. */
		P_RESONANCE(42, new int[] {16, 32}, Strike.POWER),
		/** Last Breath (Smoke): a hand held out, smoke run into their mouth, and out of them all at once. */
		P_SMOKE(42, new int[] {16, 32}, Strike.POWER),
		/** Star-Metal (Xenoform): the band hand held out, its light through them as a thread, then the whole of it. */
		P_XENOFORM(42, new int[] {16, 32}, Strike.POWER),
		/** Dead Weight (Gravity): a hand raised and brought down, their own weight piled on them, twice. */
		P_GRAVITY(44, new int[] {18, 34}, Strike.POWER),
		/** Emptied Sky (Wind Control): a hand raised, the air pulled up out of them; brought down, all of it on them. */
		P_WIND(44, new int[] {18, 34}, Strike.POWER),
		/** Cocoon (Web Slinger, no suit showing): both hands out, wound in silk, and the lines hauled apart. */
		P_WEB(40, new int[] {14, 30}, Strike.POWER),
		/** Undertow (Darktide): both hands out, the pool open under them, and one stroke of the tide across them. */
		P_DARKTIDE(40, new int[] {14, 30}, Strike.POWER),
		// ---- stealth kills ({@link Finishers#stealthKind}): one on their feet who never saw you, taken from behind -----------
		/** Silent Blade: the off hand clamped over the mouth from behind, the blade driven in under the skull, and them let down. */
		S_BLADE(28, new int[] {14}, Strike.SILENT),
		/** Lights Out: a hand on the shoulder, the weapon raised, one blow to the back of the head, and them let down. */
		S_BLUNT(26, new int[] {13}, Strike.SILENT),
		/** (Silent Snap) Bare hands: both on the head from behind, one sharp twist, and them let down. */
		S_SNAP(26, new int[] {14}, Strike.SILENT),
		// ---- standing finishers (2026-12-09): one whose posture is broken, reeling on a knee in front of you ({@link Finishers#finishBroken}).
		// Andy: "add a chance to do new standing finishers as well, so it randomly chooses from a pool of ~5" ------------------
		/** Through the Guard, a blade's: the off hand on their shoulder, the blade driven in under the ribs, turned, and a boot sends them off it. */
		B_THRUST(30, new int[] {14}, Strike.STAB),
		/** Collarbone, a blade's: the weapon swung up over the shoulder and brought down slantwise into the neck, and wrenched free. */
		B_CLEAVE(32, new int[] {18}, Strike.CUT),
		/** Back and Across, a blade's: a backhand cut across them, and the forehand straight back across the throat. */
		B_CROSS(30, new int[] {9, 19}, Strike.CUT),
		/** Brought Down, a club's or anything heavy: heaved high in both hands and brought down on the crown of the bowed head. */
		B_SKULL(34, new int[] {20}, Strike.CRUSH),
		/** Knee and Hilt, anyone's (bare hands too): their head hauled down onto a rising knee, then the hilt or fist hammered onto the back of the neck. */
		B_KNEE(36, new int[] {12, 24}, Strike.CRUSH),
		// ---- drop attacks ({@link DropAttacks}): a player who falls onto a foe lands on them, and they're down -----------------
		/** Driven Down, a blade's: landed on one knee on their back, arms out, the blade raised point down and driven through. */
		D_BLADE(36, new int[] {3, 16}, Strike.STAB),
		/** Brought Down, a club's or an axe's: landed with it high in both hands, down on the back of the head, and once more. */
		D_BLUNT(34, new int[] {3, 14}, Strike.CRUSH),
		/** Pinned From Above, a spear's: landed point first through them, leant on, and wrenched out. */
		D_SPEAR(36, new int[] {2, 20}, Strike.PIERCE),
		/** Kneed Down, bare hands: a knee into the back as you land, then the head taken in both hands and slammed on the ground. */
		D_FIST(38, new int[] {3, 20}, Strike.CRUSH),
		/**
		 * The Hidden Blade's (Kingdoms): arms flung wide on landing astride their back, the off hand pinning the shoulders,
		 * the blade plunged into the neck, a beat held over them, and up again.
		 */
		D_HIDDEN_BLADE(40, new int[] {4, 18}, Strike.STAB),
		/**
		 * (Andy, 2026-11-23, "small mob chop": "you wont need to stab through something like that when a small slice ... shows")
		 * Cut Down, a blade's on a small body ({@link Finishers#small}: a digger, a fox, a chicken): one quick slice across it,
		 * no stabbing through and wrenching free.
		 */
		SLICE(18, new int[] {8}, Strike.CUT),
		/** (Andy, 2026-11-23: the single smash) Smashed, a club's or a staff's on a small body: one blow straight down on it. */
		SMASH(16, new int[] {7}, Strike.CRUSH),
		// ---- stealth kills on someone asleep ({@link Finishers#asleep}), from any side. Andy, 2026-12-12 (picks page "Stealth
		// kills on sleepers"): any side of the bed, bed and camp sleepers, new moves over the bed, the same size limits, and a
		// sleeper never throws you off. Kept last so no other kind's number moves -------------------------------------------
		/** Across the Throat, a blade's: leant over them, the off hand pressed over the mouth, the blade drawn across the throat. */
		SL_BLADE(30, new int[] {16}, Strike.SILENT),
		/** Never Woke, anything else that kills: leant over them, the weapon raised over the bed and brought down once on the head. */
		SL_BLUNT(28, new int[] {15}, Strike.SILENT),
		/** (Silent Snap) Hand Over the Mouth: one hand pressed over the mouth, the other on the brow, held, and one sharp twist. */
		SL_SNAP(30, new int[] {17}, Strike.SILENT),
		// ---- each weapon's own stealth kill ({@link StealthMoves}, with Kingdoms' Tools of the Trade). Dege, 2026-12-12 (picks
		// page "Stealth kills for every weapon"): some quieter than others, the silent ones slowest and the loud ones quickest;
		// daggers, swords and axes get two each. Kept last so no other kind's number moves ----------------------------------
		/** Cut Throat, a dagger's: the off hand over the mouth from behind, the blade drawn across the throat, and them lowered. */
		S_THROAT(36, new int[] {22}, Strike.SILENT),
		/** Behind the Ear, a dagger's: the off hand over the mouth, a quick stab under the ear and two more into the neck. */
		S_EAR(36, new int[] {14, 20, 25}, Strike.SILENT),
		/** Run Through, a sword's: the off hand on the shoulder, the blade through the back and out of the chest, and them eased off it. */
		S_RUN_THROUGH(30, new int[] {15}, Strike.SILENT),
		/** Headsman's Turn, a greatsword's: one full two-handed swing from behind, and the head comes off. */
		S_HEADSMAN(24, new int[] {14}, Strike.SILENT),
		/** Hatchet to the Skull: a hand on the shoulder, one chop into the back of the head, and them let down. */
		S_HATCHET(28, new int[] {14}, Strike.SILENT),
		/** Hooked, a hatchet's: the beard hooked round the throat from behind, yanked back and drawn across. */
		S_HOOKED(30, new int[] {18}, Strike.SILENT),
		/** Felled, a great axe's: swung from behind into the neck, and the head comes off. */
		S_FELLED(24, new int[] {14}, Strike.SILENT),
		/** Split, a great axe's: heaved up and brought down two-handed between the shoulders. */
		S_SPLIT(22, new int[] {13}, Strike.SILENT),
		/** Pole-axed, a heavy hammer's: heaved overhead in both hands and brought down on the crown, and they drop flat. */
		S_POLEAXED(22, new int[] {13}, Strike.SILENT),
		/** Skewered, a spear's: the off hand over the mouth, the spear driven through the back, and them lowered off the point. */
		S_SKEWERED(30, new int[] {15}, Strike.SILENT),
		/** Reaped, a polearm's: the blade hooked round the front of the throat from behind, and drawn back hard. */
		S_REAPED(30, new int[] {17}, Strike.SILENT),
		/** Barred, a staff's: the staff across the throat from behind, hauled back until they go limp. */
		S_BARRED(30, new int[] {22}, Strike.SILENT),
		/** A rock's: a hand on the shoulder, and the rock brought down twice on the back of the head. */
		S_ROCK(28, new int[] {12, 19}, Strike.SILENT),
		/** Bowstring, a bow's: the bow brought down over the head, the string across the throat, and pulled back until it's over. */
		S_BOWSTRING(36, new int[] {26}, Strike.SILENT),
		/** Bolt Behind the Ear, a crossbow's (a loaded one, or one with bolts to load): its head to the back of the skull, and loosed. */
		S_BOLT(28, new int[] {15}, Strike.SILENT),
		/** Butt Stroke, a gun's: turned about and the stock brought down on the back of the head; no shot. */
		S_BUTT(26, new int[] {13}, Strike.SILENT),
		/** Garrotte, a flail's or a whip's: the chain or the lash round the throat from behind, crossed and hauled tight. */
		S_GARROTTE(30, new int[] {22}, Strike.SILENT),
		/** Claws drawn across the throat from behind. */
		S_CLAWS(28, new int[] {15}, Strike.SILENT),
		/** Knuckles or a gauntlet: a hand on the shoulder, and one hammer blow behind the ear. */
		S_KNUCKLES(26, new int[] {13}, Strike.SILENT),
		// ---- the Killing Cleave's kills ({@link KillingCleave}, Kingdoms' Combat Arts perk): the heavy that killed carries
		// straight on into one of these on the foe it has just laid out, one for each family of weapon. Kept last so no
		// other kind's number moves -------------------------------------------------------------------------------------
		/** Cleaved Through, a blade's: the follow-through turned into a high two-handed grip, point down, driven in, and ripped out sideways. */
		K_BLADE(34, new int[] {13, 22}, Strike.STAB),
		/** Felled, an axe's or a great weapon's: carried round over the shoulder from the swing, and one chop down through the neck. */
		K_HEAVY(34, new int[] {18}, Strike.CUT),
		/** Hammered Flat, a club's or anything blunt: brought down on the chest, heaved up again, and down on the head. */
		K_BLUNT(38, new int[] {12, 25}, Strike.CRUSH),
		/** Beaten Down, bare hands: dropped to a knee over them, two hammer fists, and both fists together on the last. */
		K_FIST(38, new int[] {9, 15, 26}, Strike.CRUSH),
		// ---- the spare's knockouts (Shift + right click; picks page "Rebind and takedowns windows"): non-lethal, and they're left out
		// cold where they drop, sleeping it off. Kept last so no other kind's number moves -------------------------------
		/** Choked Out: an arm hooked round the throat from behind, the other hand over the mouth, held through the struggle till they go limp. */
		KO_CHOKE(56, new int[] {18, 32, 46}, Strike.SILENT),
		/** Smothered: one lying there (asleep or down), a hand pressed over mouth and nose, the other on their chest, held till they're still. */
		KO_SMOTHER(46, new int[] {14, 26, 38}, Strike.SILENT),
		// ---- a raging Brute's or an orc's bare hands on a downed person ({@link Tears}; Andy: "it should also be an execution
		// for a raging brute or Orc", and "Split a body in half by hand ... as a raging brute or orc execution"). Kept last so
		// no other kind's number moves --------------------------------------------------------------------------------
		/**
		 * Torn Off: down on a knee at the head, both hands locked under the jaw and round the skull, hauled up off the ground
		 * with a foot on the shoulder, the neck stretched twice as they fight it, and the head wrenched off with the spine
		 * coming out after it ({@link com.jaymospowers.core.Dismember#tearHeadWithSpine}).
		 */
		TEAR_HEAD(72, new int[] {26, 44, 60}, Strike.SNAP),
		/**
		 * Torn in Two: astride the head, both hands on the skull, the thumbs dug in at the crown, pulled apart till it cracks,
		 * the arms hauled wide as the tear runs down through the chest and the belly, and the two halves thrown down to
		 * either side ({@link com.jaymospowers.core.Dismember#tearInTwo}).
		 */
		TEAR_SPLIT(80, new int[] {28, 46, 64}, Strike.SNAP);

		/** (0.15.148) The tick the whip's crack lands round the neck. */
		public static final int WHIP_CRACK = 8;

		public final int length;
		public final int[] beats;
		public final Strike strike;
		/** (0.15.146) Beats after the kill, on the body where it died (the stuck blade's tugs; the last one pulls it free). */
		public final int[] after;

		Kind(int length, int[] beats, Strike strike) {
			this(length, beats, strike, new int[0]);
		}

		Kind(int length, int[] beats, Strike strike, int[] after) {
			this.length = length;
			this.beats = beats;
			this.strike = strike;
			this.after = after;
		}

		/** The beat its kill lands on (a questioning has none: its whole length). */
		public int kill() {
			return this.beats.length == 0 ? this.length : this.beats[this.beats.length - 1];
		}

		/**
		 * Ticks the death waits after the last blow (Dege's picks): a stealth kill taken on their feet slumps back against
		 * you first, and one asleep jerks once under it. Zero for the rest, which die on the blow.
		 */
		public int settle() {
			return switch (this) {
				case S_BLADE, S_BLUNT, S_SNAP -> SLUMP_TICKS;
				case SL_BLADE, SL_BLUNT, SL_SNAP -> JERK_TICKS;
				default -> 0;
			};
		}

		/** The tick they die: on the last blow, or {@link #settle} after it. */
		public int dies() {
			return kill() + settle();
		}

		/** (0.18.97) One of the questioning holds: nobody dies of it. */
		public boolean questioning() {
			return this.strike == Strike.HOLD;
		}

		/** One of the stealth kills: taken from behind on their feet, or ({@link #sleeper}) asleep from any side. */
		public boolean stealth() {
			return this.strike == Strike.SILENT;
		}

		/** One of the stealth kills on someone asleep ({@link Finishers#asleep}): played leant over them where they lie. */
		public boolean sleeper() {
			return this.name().startsWith("SL_");
		}

		/** The stealth kill on someone asleep that this standing one becomes (itself if it isn't one of the three). */
		public Kind asleep() {
			return switch (this) {
				case S_BLADE -> SL_BLADE;
				case S_BLUNT -> SL_BLUNT;
				case S_SNAP -> SL_SNAP;
				default -> this;
			};
		}

		/** (2026-12-09) One of the standing finishers: played on one whose posture is broken, on a knee in front of you. */
		public boolean standing() {
			return this.name().startsWith("B_");
		}

		/** One of the drop attacks ({@link DropAttacks}): played astride one just landed on. */
		public boolean drop() {
			return this.name().startsWith("D_");
		}

		/** One of the Killing Cleave's kills ({@link KillingCleave}): played on the foe the cleave has just laid out. */
		public boolean cleave() {
			return this.name().startsWith("K_");
		}

		/** One of the takedowns' knockouts: nobody dies of it; on its last beat they're out cold ({@link com.jaymospowers.core.wounds.Knockout#chokedOut}). */
		public boolean knockout() {
			return this.name().startsWith("KO_");
		}

		/** One of the raging Brute's or orc's tearing kills ({@link Tears}): the head torn off with the spine, or the body torn in two. */
		public boolean tear() {
			return this == TEAR_HEAD || this == TEAR_SPLIT;
		}

		/** Played leant over one lying where they are, at their head: a stealth kill on a sleeper, or the smothering knockout. */
		public boolean overBody() {
			return sleeper() || this == KO_SMOTHER;
		}

		public static Kind of(int ordinal) {
			Kind[] all = values();
			return all[Math.floorMod(ordinal, all.length)];
		}
	}

	/** Name words for each kind, checked in this order (a poleaxe is a polearm before it's an axe). */
	private static final String[] POLEARM_WORDS = {"glaive", "halberd", "scythe", "naginata", "bardiche", "poleaxe", "pole_axe", "partisan",
		"guisarme", "voulge", "billhook"};
	private static final String[] STAFF_WORDS = {"staff", "quarterstaff", "bo_staff"};
	private static final String[] SPEAR_WORDS = {"spear", "lance", "pike", "trident", "javelin", "pilum", "pitchfork"};
	private static final String[] DAGGER_WORDS = {"dagger", "knife", "kunai", "tanto", "dirk", "stiletto", "misericorde", "shiv", "athame", "kama"};
	private static final String[] GREATSWORD_WORDS = {"claymore", "longsword", "greatsword", "great_sword", "broadsword", "zweihander", "flamberge",
		"bastard_sword"};
	private static final String[] SWORD_WORDS = {"sword", "katana", "saber", "sabre", "rapier", "cutlass", "scimitar", "falchion", "machete",
		"wakizashi", "ninjato", "blade", "estoc"};
	private static final String[] AXE_WORDS = {"axe", "hatchet", "cleaver", "tomahawk"};
	/** (0.15.114) Another mod's gun, by name (TaCZ's and ours are known by their gun id). */
	private static final String[] GUN_WORDS = {"musket", "blunderbuss", "flintlock", "pistol", "rifle", "revolver", "arquebus", "handgun",
		"shotgun"};
	private static final String[] BLUNT_WORDS = {"mace", "hammer", "cudgel", "club", "flail", "morningstar", "morning_star", "maul", "sledge",
		"mattock", "pickaxe", "scepter", "sceptre", "excavator", "battlesign"};

	/**
	 * The finisher being played: which, since when (game time), and on whom (entity id); how long (ticks) prompts have held
	 * it still in all ({@link Prompts#HOLD}), and whether one holds it now; and whether the execution camera films it (the
	 * last foe of a fight: {@link #lastInFight}). Synced to everyone, not saved.
	 */
	public record Finish(int kind, long start, int target, int held, boolean holding, boolean film) {
		public static final StreamCodec<ByteBuf, Finish> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Finish::kind,
			ByteBufCodecs.VAR_LONG, Finish::start, ByteBufCodecs.VAR_INT, Finish::target, ByteBufCodecs.VAR_INT, Finish::held,
			ByteBufCodecs.BOOL, Finish::holding, ByteBufCodecs.BOOL, Finish::film, Finish::new);

		public Kind type() {
			return Kind.of(this.kind);
		}

		/** Ticks into the finisher at {@code gameTime} (and {@code partial} of the next): time held at prompts doesn't count, and while held it stands still. */
		public float at(long gameTime, float partial) {
			return gameTime - this.start - this.held + (this.holding ? 0.0F : partial);
		}
	}

	public static final AttachmentType<Finish> FINISHING = AttachmentRegistry.create(JaymosPowers.id("finishing"),
		builder -> builder.syncWith(Finish.STREAM_CODEC, AttachmentSyncPredicate.all()));

	// ---- the last foe (the execution camera's film) ----------------------------------------------------------------------

	/** Blocks round the executor in which another foe still in the fight keeps the execution off film. */
	public static final double FIGHT_RANGE = 24.0;
	/** A hostile this close (blocks), busy or not, is still in the fight. */
	public static final double FIGHT_NEAR = 10.0;
	/** A mob and a player count as fighting if either hit the other within this many ticks. */
	public static final int FIGHT_TICKS = 100;

	/**
	 * Whether {@code body} is the last foe of the fight, so the execution gets the camera's scene and black bars (Andy,
	 * 2026-12-12: "executions during combat shouldnt get a scene or letterboxing until its the last enemy in the fight").
	 * The kill moment's rule ({@code KillMoment}), wider: no other living mob within {@link #FIGHT_RANGE} blocks that is
	 * after a player, has traded blows with the executor within {@link #FIGHT_TICKS}, or is a hostile within
	 * {@link #FIGHT_NEAR} blocks. One still downed but in the fight counts, so with three down only the third is filmed.
	 * Out of a fight there are none, and every execution is filmed as before.
	 */
	public static boolean lastInFight(ServerPlayer player, LivingEntity body) {
		for (Mob other : player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(FIGHT_RANGE),
			m -> m != body && m.isAlive() && !m.isSpectator())) {
			if (other instanceof TamableAnimal tame && tame.isTame()) {
				continue;
			}
			boolean hostile = other instanceof net.minecraft.world.entity.monster.Enemy;
			boolean after = other.getTarget() instanceof Player;
			boolean traded = other.getLastHurtByMob() == player && other.tickCount - other.getLastHurtByMobTimestamp() < FIGHT_TICKS
				|| player.getLastHurtByMob() == other && player.tickCount - player.getLastHurtByMobTimestamp() < FIGHT_TICKS;
			if (after || traded || hostile && other.distanceToSqr(player) < FIGHT_NEAR * FIGHT_NEAR) {
				return false;
			}
		}
		return true;
	}

	/** Rooted while it plays: walking and jumping gone (the finisher, and a downed player being finished). */
	static final Identifier ROOT_ID = JaymosPowers.id("finisher_root"), JUMP_ID = JaymosPowers.id("finisher_jump");

	/**
	 * Use held on a downed one: on whom, since when, and when use last came; (0.15.110) bare-handed, the taps so far and
	 * when this press began.
	 */
	/** (0.17.7) Attack held on someone: who, and since when it counted (they were helpless, and you in place). */
	private static final class Hold {
		final LivingEntity body;
		long start;

		Hold(LivingEntity body, long start) {
			this.body = body;
			this.start = start;
		}
	}

	/** (0.17.7) Client → server: attack is held on this entity (its id), or let go / aimed away (-1). */
	public record Execute(int target) implements CustomPacketPayload {
		public static final Type<Execute> TYPE = new Type<>(JaymosPowers.id("finisher_execute"));
		public static final StreamCodec<ByteBuf, Execute> CODEC = ByteBufCodecs.VAR_INT.map(Execute::new, Execute::target);

		@Override
		public Type<Execute> type() {
			return TYPE;
		}
	}

	/**
	 * Client → server: a takedown on the body (entity id) while the hint offers one: {@code lethal} (Shift + left click: the
	 * stealth kill or the execution) or not (Shift + right click, "Spare": put out cold, held for questioning, Quiet Word's
	 * hold, or the power's takedown). Andy (2026-12-17): "its too hectic to turn the screen during a fight, kill should be
	 * accessed through shift left click and non lethal through shift right click". {@code question} (the picks: "Shift +
	 * right tap puts them out cold, Shift + right hold (0.5 s) questions them"): the spare held on, to question them.
	 */
	public record Takedown(int target, boolean lethal, boolean question) implements CustomPacketPayload {
		public static final Type<Takedown> TYPE = new Type<>(JaymosPowers.id("takedown_pick"));
		public static final StreamCodec<ByteBuf, Takedown> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Takedown::target, ByteBufCodecs.BOOL,
			Takedown::lethal, ByteBufCodecs.BOOL, Takedown::question, Takedown::new);

		@Override
		public Type<Takedown> type() {
			return TYPE;
		}
	}

	private static final boolean KINGDOMS = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jaymoskingdoms");
	private static final java.lang.reflect.@Nullable Method KINGDOMS_RANK;
	/** Kingdoms' {@code Commandments.forbids(Player, String)}: a patron's law that forbids an act (synced, so both sides). */
	private static final java.lang.reflect.@Nullable Method KINGDOMS_FORBIDS;

	static {
		java.lang.reflect.Method rank = null, forbids = null;
		if (KINGDOMS) {
			try {
				rank = Class.forName("com.jaymoskingdoms.Skills").getMethod("rank", Player.class, String.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				rank = null;
			}
			try {
				forbids = Class.forName("com.jaymoskingdoms.Commandments").getMethod("forbids", Player.class, String.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				forbids = null;
			}
		}
		KINGDOMS_RANK = rank;
		KINGDOMS_FORBIDS = forbids;
	}

	/**
	 * Whether {@code player} is sworn to a patron whose law forbids striking from behind (the Crowned Sun's: a blow is dealt
	 * face to face). They never learned the stealth kill, as they never learned the backstab: nothing new rewards what their
	 * law forbids, and nothing new breaks it for them by accident.
	 */
	static boolean swornFaceToFace(Player player) {
		if (KINGDOMS_FORBIDS == null) {
			return false;
		}
		try {
			return (boolean) KINGDOMS_FORBIDS.invoke(null, player, "sneak_attack");
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/** A finisher playing: who, on whom, and whether they were downed. */
	private static final class Playing {
		final ServerPlayer player;
		final LivingEntity body;
		final boolean downed;

		Playing(ServerPlayer player, LivingEntity body, boolean downed) {
			this.player = player;
			this.body = body;
			this.downed = downed;
		}

		ServerPlayer player() {
			return this.player;
		}

		LivingEntity body() {
			return this.body;
		}

		boolean downed() {
			return this.downed;
		}
	}

	private static final Map<UUID, Hold> HOLDING = new HashMap<>();
	private static final Map<UUID, Playing> PLAYING = new HashMap<>();
	/** The bodies being finished, by entity UUID, and by whom. */
	private static final Map<UUID, UUID> TARGETED = new HashMap<>();
	/** The bodies a stealth kill made silent (no cry, no hurt sound), to be given their voices back if they live through it. */
	private static final java.util.Set<UUID> SILENCED = new java.util.HashSet<>();
	/** Players whose drop attack only puts them down: its last beat is a blow, not their death ({@link #drop}). */
	private static final java.util.Set<UUID> DROP_SPARED = new java.util.HashSet<>();

	private Finishers() {
	}

	public static void register() {
		// (0.16.8) the symbiote's own executions play out on their own loop, begun from the hold below
		com.jaymospowers.power.web.WebExecutions.register();
		// (0.18.46) and a Z Fighter's bare hands
		com.jaymospowers.power.zfighter.ZFighterExecutions.register();
		// the timed keys of a prompted finisher
		Prompts.register();
		// landing on a foe from a height
		DropAttacks.register();
		// the Killing Cleave (Kingdoms' Combat Arts): a kill with it carries straight on into an execution
		KillingCleave.register();
		// (0.17.7) the hold is attack's: the client says when it's held on someone and when it's let go
		PayloadTypeRegistry.serverboundPlay().register(Execute.TYPE, Execute.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Execute.TYPE, (payload, ctx) -> {
			attackHeld(ctx.player(), payload.target());
			if (payload.target() == LET_GO_ID) {
				for (java.util.function.Consumer<ServerPlayer> listener : LET_GO) {
					listener.accept(ctx.player());
				}
			}
		});
		// held in, both sides, till the killing blow (and the held one's struggle)
		ExecutionLock.register();
		// Shift + left or right click on someone the hint offers a takedown on: kill or spare
		PayloadTypeRegistry.serverboundPlay().register(Takedown.TYPE, Takedown.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Takedown.TYPE, (payload, ctx) -> takedown(ctx.player(), payload.target(), payload.lethal(), payload.question()));
		PlayerQuestioning.register();
		// (busy: a use still held from before does nothing to them either)
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer sp && questioning(sp)) {
				// (0.18.97) use while you hold them for questioning: you let them go
				questionDone(sp, false);
			}
			return busy(player) ? InteractionResult.SUCCESS : InteractionResult.PASS;
		});
		// rooted and busy: nothing else from your hands while it plays
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (player instanceof ServerPlayer sp && questioning(sp)) {
				// (0.18.97) a blow while you hold them for questioning: you've heard enough, and finish them
				questionDone(sp, true);
			}
			return busy(player) ? InteractionResult.FAIL : InteractionResult.PASS;
		});
		AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> busy(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> busy(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer sp && questioning(sp)) {
				questionDone(sp, false);
			}
			return busy(player) ? InteractionResult.FAIL : InteractionResult.PASS;
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			holds(server);
			sweeps(server);
			walks(server);
			plays(server);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SWEEPS.clear();
			HOLDING.clear();
			PLAYING.clear();
			WALKING.clear();
			TARGETED.clear();
			SILENCED.clear();
		});
	}

	// ---- queries (both sides: the attachment is synced) ------------------------------------------------------------------

	/** The finisher {@code player} is playing, or null. */
	public static @Nullable Finish of(Entity player) {
		return player.getAttached(FINISHING);
	}

	/** Whether {@code player} is in the middle of a finisher (rooted, hands busy). */
	public static boolean busy(Entity player) {
		return player.hasAttached(FINISHING) || player.hasAttached(APPROACH) || com.jaymospowers.power.web.WebExecutions.busy(player);
	}

	/** Server side: whether someone is finishing {@code body} just now (it lies still for it: {@code Downed.step}). */
	public static boolean targeted(Entity body) {
		return TARGETED.containsKey(body.getUUID()) || com.jaymospowers.power.web.WebExecutions.targeted(body);
	}

	/** The finisher a player holding {@code stack} plays. */
	public static Kind kind(ItemStack stack) {
		if (stack.isEmpty()) {
			return Kind.FIST;
		}
		// (0.15.148) the flail (before "flail" makes it a club) and the whip have their own
		if (com.jaymospowers.armory.Lash.isFlail(stack)) {
			return Kind.FLAIL;
		}
		if (com.jaymospowers.armory.Lash.isWhip(stack)) {
			return Kind.WHIP;
		}
		if (com.jaymospowers.ground.FirstTools.rock(stack)) {
			// (0.17.181) a loose rock is a rock, whatever its name says
			return Kind.ROCK;
		}
		if (gun(stack)) {
			return Kind.GUN;
		}
		if (stack.getItem() instanceof CrossbowItem) {
			return Kind.CROSSBOW;
		}
		if (stack.getItem() instanceof BowItem) {
			return Kind.BOW;
		}
		if (stack.is(Items.TRIDENT) || stack.is(ItemTags.SPEARS)) {
			return Kind.SPEAR;
		}
		if (stack.is(Items.MACE)) {
			return Kind.BLUNT;
		}
		String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
		if (path.contains("crossbow")) {
			return Kind.CROSSBOW;
		}
		if (path.endsWith("bow") && !path.endsWith("elbow") || path.contains("longbow") || path.contains("shortbow")) {
			return Kind.BOW;
		}
		if (any(path, POLEARM_WORDS)) {
			return Kind.POLEARM;
		}
		if (any(path, STAFF_WORDS)) {
			return Kind.STAFF;
		}
		if (any(path, SPEAR_WORDS)) {
			return Kind.SPEAR;
		}
		if (any(path, DAGGER_WORDS)) {
			return Kind.DAGGER;
		}
		if (any(path, GREATSWORD_WORDS)) {
			return Kind.GREATSWORD;
		}
		if (sword(stack) || any(path, SWORD_WORDS)) {
			return Kind.SWORD;
		}
		if (stack.is(ItemTags.PICKAXES)) {
			return Kind.BLUNT;
		}
		if (stack.is(ItemTags.AXES) || any(path, AXE_WORDS)) {
			return Kind.AXE;
		}
		if (any(path, BLUNT_WORDS)) {
			return Kind.BLUNT;
		}
		return Kind.FIST;
	}

	/**
	 * A sword by its tag, but not a crushing weapon that sits in the swords tag (the flanged mace, the cudgels, the Anvil
	 * Father's hammer, the Ogre King's maul): those are blunt, and never stab anyone through.
	 */
	private static boolean sword(ItemStack stack) {
		return stack.is(ItemTags.SWORDS) && !stack.is(com.jaymospowers.core.Fractures.CRUSHING);
	}

	/** (0.15.114) A gun: TaCZ's (any with a gun id), the Void Armory's flintlock, or another mod's by name. */
	static boolean gun(ItemStack stack) {
		if (!TaczGuns.gunId(stack).isEmpty() || ArsenalFlintlock.FLINTLOCK != null && stack.is(ArsenalFlintlock.FLINTLOCK)) {
			return true;
		}
		String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
		return path.endsWith("_gun") || any(path, GUN_WORDS);
	}

	/**
	 * (0.15.114) Whether {@code player}'s {@code stack} has what its finisher shoots: a round in the gun (TaCZ's, or the
	 * Void Armory flintlock unspent; another mod's gun we can't read, so yes), an arrow for the bow, the crossbow loaded
	 * or an arrow for it. Anything else needs nothing.
	 */
	static boolean loaded(Player player, ItemStack stack, Kind kind) {
		return switch (kind) {
			case GUN -> !TaczGuns.gunId(stack).isEmpty() ? TaczGuns.ammo(stack) > 0
				: !(ArsenalFlintlock.FLINTLOCK != null && stack.is(ArsenalFlintlock.FLINTLOCK)) || !Boolean.TRUE.equals(stack.get(ArsenalFlintlock.SPENT));
			case BOW, CROSSBOW -> player.hasInfiniteMaterials() || charged(stack) || !player.getProjectile(stack).isEmpty();
			default -> true;
		};
	}

	/**
	 * (0.15.116) The move {@code player} plays with {@code stack}: its kind's, but a gun with no round in it (Andy: "with no
	 * ammunition it should just run though with the blade") runs them through with the bayonet, the sword's Run Through.
	 */
	static @Nullable Kind move(Player player, ItemStack stack) {
		if (stack.isEmpty()) {
			return Kind.FIST;
		}
		Kind kind = kind(stack);
		if (kind == Kind.FIST) {
			// (0.15.146) not a weapon: a tool that wears slams (a fishing rod, a shovel); a torch or a loaf finishes nobody
			return stack.isDamageableItem() ? Kind.SLAM : null;
		}
		if (kind == Kind.ROCK) {
			// (0.17.181) anyone can bring a rock down on someone
			return kind;
		}
		// (Andy's weapon requirements, 2026-12-17) short of what the weapon asks: no execution with it
		if (!player.isCreative() && com.jaymospowers.compat.KingdomsCompat.weaponShort(player)) {
			return null;
		}
		if (!weaponsUnlocked(player)) {
			// (0.20.100) a loaded future gun fires once anyway, and may miss
			return kind == Kind.GUN && TaczGuns.isModern(stack) && loaded(player, stack, kind) ? Kind.FUTURE_WILD : basic(kind);
		}
		if (kind == Kind.GUN && !loaded(player, stack, kind)) {
			return Kind.SWORD;
		}
		if (kind == Kind.GUN) {
			return gunMove(stack);
		}
		// (0.15.146) a bow with no arrow is only something to hit them with
		return (kind == Kind.BOW || kind == Kind.CROSSBOW) && !loaded(player, stack, kind) ? Kind.SLAM : kind;
	}

	/**
	 * Andy (2026-12-17), on a sword's Run Through: "this finisher looks awful, replace it with a head stomp". His picks: the
	 * stomp ({@link Kind#STOMP}, Stamped Out) is a fallen-foe finisher for every weapon, no perk needed; with nothing picked
	 * on the Within's Executions page a sword always stomps, and anything else in hand plays its own move or the stomp, one
	 * in {@link #STOMP_SHARE} at random. Bare hands keep theirs (the neck snap; a zombie's stamp or head on the stone).
	 */
	public static final float STOMP_SHARE = 0.5F;

	/** Whether a weapon of this hand's kind may stomp the head of a fallen foe (anything that finishes anyone but bare hands). */
	public static boolean stomps(ItemStack stack) {
		return !stack.isEmpty() && (kind(stack) != Kind.FIST || stack.isDamageableItem());
	}

	/** Whether the stomp is all {@code stack} plays with nothing picked (a sword's), rather than one of two at random. */
	public static boolean alwaysStomps(ItemStack stack) {
		return !stack.isEmpty() && kind(stack) == Kind.SWORD;
	}

	/** The fallen-foe finisher with nothing picked: the head stomp ({@link #STOMP_SHARE}), or the hand's usual ({@link #move}). */
	static @Nullable Kind usualDowned(Player player, ItemStack stack, net.minecraft.util.RandomSource random) {
		Kind own = move(player, stack);
		if (own == null || !stomps(stack)) {
			return own;
		}
		return alwaysStomps(stack) || random.nextFloat() < STOMP_SHARE ? Kind.STOMP : own;
	}

	/**
	 * (0.20.100) A loaded gun's move: a future gun's (TaCZ's own) one-handed {@link Kind#FUTURE_SHOT}, or three shots when
	 * it loads itself and has {@link #BURST_ROUNDS} in it ({@link Kind#FUTURE_AUTO} on full auto or burst, else
	 * {@link Kind#FUTURE_BURST}); any other gun's Point Blank.
	 */
	static Kind gunMove(ItemStack stack) {
		if (!TaczGuns.isModern(stack)) {
			return Kind.GUN;
		}
		if (com.jaymospowers.power.chrono.future.FutureGuns.manualAction(TaczGuns.gunId(stack)) || TaczGuns.ammo(stack) < BURST_ROUNDS) {
			return Kind.FUTURE_SHOT;
		}
		String mode = TaczGuns.fireMode(stack);
		return "AUTO".equals(mode) || "BURST".equals(mode) ? Kind.FUTURE_AUTO : Kind.FUTURE_BURST;
	}

	/** (0.20.100) A future gun's three shots: one of these shot kinds. */
	static boolean futureGun(Kind kind) {
		return kind == Kind.FUTURE_SHOT || kind == Kind.FUTURE_BURST || kind == Kind.FUTURE_AUTO || kind == Kind.FUTURE_WILD;
	}

	/** (0.15.146) Everyone's move with a weapon of {@code kind}: a blade stabs through, the rest (axes too) slam. */
	static Kind basic(Kind kind) {
		return switch (kind) {
			case SWORD, GREATSWORD, DAGGER, SPEAR, POLEARM -> Kind.IMPALE;
			default -> Kind.SLAM;
		};
	}

	/** (0.15.146) A tool not made for hitting anyone: a bow, a crossbow, a fishing rod, a shovel, a hoe, shears. */
	static boolean improvised(ItemStack stack) {
		Kind kind = kind(stack);
		// (0.16.1) Andy: "untrained slams w the whip damage it": a whip's no club (its Garrotte needs Executioner)
		return kind == Kind.WHIP || kind == Kind.BOW || kind == Kind.CROSSBOW || kind == Kind.FIST || stack.is(ItemTags.SHOVELS) || stack.is(ItemTags.HOES);
	}

	/** (0.15.146) A basic move's blow wears what struck it: a tool heavily ({@link #IMPROVISED_WEAR}), a weapon as a hit. */
	static void wear(ServerPlayer player) {
		ItemStack stack = player.getMainHandItem();
		if (stack.isEmpty() || !stack.isDamageableItem()) {
			return;
		}
		int wear = improvised(stack) ? Math.max(IMPROVISED_WEAR_MIN, Math.round(stack.getMaxDamage() * IMPROVISED_WEAR)) : WEAPON_WEAR;
		stack.hurtAndBreak(wear, player, EquipmentSlot.MAINHAND);
	}

	/** A stealth kill on their feet: how long they slump back against you before they die (ticks); and a sleeper's one jerk. */
	public static final int SLUMP_TICKS = 6, JERK_TICKS = 4;
	/** How fast they're sagging back into you as they die (blocks a tick): their body falls that way, at your feet. */
	static final double SLUMP_FALL = 0.05;

	/** How far ahead a move reaches (blocks): the executioner is stood this far from what it aims at ({@link #aimedAt}). */
	public static final float REACH = 1.3F;
	/** A stealth kill's reach: close behind the one taken. */
	public static final float STEALTH_REACH = 0.6F;
	/** A stealth kill on someone asleep: how far from their head it's done, leant over them where they lie (blocks). */
	public static final float SLEEPER_REACH = 0.75F;
	/** (2026-12-09) A standing finisher's reach: one on a knee in front, broken (finishBroken). */
	public static final float STANDING_REACH = 1.05F;
	/** A drop attack's reach: on top of them. */
	public static final float DROP_REACH = 0.0F;

	/** How far {@code kind} reaches from what it aims at (blocks): where its executioner stands. */
	public static float reach(Kind kind) {
		// (the choke hold is close behind them, as a stealth kill is)
		return kind.drop() ? DROP_REACH : kind.overBody() ? SLEEPER_REACH : kind.stealth() || kind == Kind.Q_CHOKE ? STEALTH_REACH
			: kind.standing() ? STANDING_REACH : REACH;
	}

	/** What {@code kind} is done to on {@code body}: the head for the moves at the head (a neck snap, a rock, a stomp...), else their middle. */
	public static Vec3 aimedAt(LivingEntity body, Kind kind) {
		boolean head = kind == Kind.FIST || kind == Kind.ROCK || kind == Kind.Q_BLADE || kind == Kind.STOMP || kind == Kind.HEAD_SMASH
			|| kind == Kind.Q_GRIP || kind == Kind.FUTURE_SHOT || kind == Kind.FUTURE_BURST || kind == Kind.FUTURE_AUTO
			|| kind == Kind.FUTURE_WILD || kind.overBody() || kind.tear();
		return head ? headAt(body) : body.position();
	}

	/** How far off the move's reach the executioner may be before it walks in (blocks), and the turns tried around them (degrees). */
	static final double STAND_SLACK = 0.15;
	static final int[] STAND_TURNS = {0, 30, -30, 60, -60, 90, -90, 120, -120, 150, -150, 180};
	/**
	 * Dege's pick: the walk in to that spot before the move begins, at a walk (blocks a tick), and the most it may take
	 * (ticks) before the executioner is put there instead (a step too high, something in the way).
	 */
	public static final double WALK_SPEED = 0.2;
	static final int WALK_MAX = 20, WALK_SPARE = 4;

	/** Server → client: walk to this spot, facing {@code target} (an entity id), before the finisher begins. */
	public record Approach(double x, double y, double z, int target) {
		public static final StreamCodec<ByteBuf, Approach> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.DOUBLE, Approach::x,
			ByteBufCodecs.DOUBLE, Approach::y, ByteBufCodecs.DOUBLE, Approach::z, ByteBufCodecs.VAR_INT, Approach::target, Approach::new);
	}

	/** Walking in to a finisher just now (synced to that player: their own client walks them there, {@code FinisherApproach}). */
	public static final AttachmentType<Approach> APPROACH = AttachmentRegistry.create(JaymosPowers.id("finisher_approach"),
		builder -> builder.syncWith(Approach.STREAM_CODEC, AttachmentSyncPredicate.targetOnly()));

	/** A walk in under way: who, to whom, the move it's for, where to, whether they lay downed, and the tick it gives up. */
	private record Walking(ServerPlayer player, LivingEntity body, Kind kind, Vec3 spot, boolean downed, long until) {
	}

	private static final Map<UUID, Walking> WALKING = new HashMap<>();

	/**
	 * Where the executioner stands for the move: at its reach from what it aims at, on the side they came from, or the
	 * nearest way round it that has room and a floor. Null for a drop attack (on top of them), a power's or a Z Fighter's
	 * own scene, anyone riding, or nowhere free to stand (the client's step in covers that).
	 */
	static @Nullable Vec3 standSpot(ServerLevel level, ServerPlayer player, LivingEntity body, Kind kind) {
		if (kind.drop() || kind.strike == Strike.POWER || kind.strike == Strike.KI || player.isPassenger()) {
			return null;
		}
		Vec3 at = aimedAt(body, kind);
		double reach = reach(kind);
		Vec3 from = new Vec3(player.getX() - at.x, 0.0, player.getZ() - at.z);
		double off = from.length();
		if (Math.abs(off - reach) <= STAND_SLACK) {
			return player.position();
		}
		if (off < 1.0E-3) {
			from = Vec3.directionFromRotation(0.0F, player.getYRot()).reverse();
		}
		if (kind == Kind.Q_CHOKE || kind == Kind.KO_CHOKE) {
			// (2026-12-13) the choke hold is taken from straight behind them, pressed against their back (the side you came
			// from could leave you stood off at their shoulder, a step away)
			from = Vec3.directionFromRotation(0.0F, body.yBodyRot).reverse();
		}
		from = new Vec3(from.x, 0.0, from.z).normalize();
		double[] floors = {player.getY(), body.getY()};
		for (int turn : STAND_TURNS) {
			Vec3 way = from.yRot((float) Math.toRadians(turn)).scale(reach);
			for (double y : floors) {
				Vec3 spot = new Vec3(at.x + way.x, y, at.z + way.z);
				if (standable(level, player, spot)) {
					return spot;
				}
			}
		}
		return null;
	}

	/**
	 * Dege: "the executor always moves to the proper position before the scene plays so everything is always visible".
	 * Off that spot by more than a little: the walk in starts, and the move begins once they're there; else it begins now.
	 */
	private static void begin(ServerLevel level, ServerPlayer player, LivingEntity body, Kind kind) {
		if (pressedKill(kind) && !vowsAllow(player, body)) {
			return;
		}
		Vec3 spot = standSpot(level, player, body, kind);
		if (spot != null) {
			double dx = spot.x - player.getX(), dz = spot.z - player.getZ();
			double off = Math.sqrt(dx * dx + dz * dz);
			if (off > STAND_SLACK) {
				int ticks = Math.min(WALK_MAX, Mth.ceil(off / WALK_SPEED)) + WALK_SPARE;
				WALKING.put(player.getUUID(), new Walking(player, body, kind, spot, Downed.isDowned(body), level.getGameTime() + ticks));
				TARGETED.put(body.getUUID(), player.getUUID());
				player.setAttached(APPROACH, new Approach(spot.x, spot.y, spot.z, body.getId()));
				player.stopUsingItem();
				player.setSprinting(false);
				// (rooted, so the keys don't fight the walk: their client moves them, FinisherApproach)
				root(player, true);
				return;
			}
			face(player, aimedAt(body, kind));
		}
		play(level, player, body, kind);
	}

	/** A kill set off by a press (not a questioning hold, a knockout, a drop attack or the Killing Cleave's, which come of a blow). */
	private static boolean pressedKill(Kind kind) {
		return !kind.questioning() && !kind.knockout() && !kind.drop() && !kind.cleave();
	}

	/**
	 * Whether {@code player}'s vows let them finish {@code body} (Kingdoms' {@code Vows.mayFinish}: the Truth, an oath of
	 * Mercy, a pact against blows on the downed), asked on the press, before anything plays. Refused, the action bar says
	 * why and nothing plays; the same press again breaks the vow on purpose. Andy (2026-12-17): the execution played out
	 * on one out cold, then "failed", because the Truth refused only its last blow.
	 */
	static boolean vowsAllow(ServerPlayer player, LivingEntity body) {
		return !Boolean.FALSE.equals(com.jaymospowers.compat.KingdomsCompat.call("Vows", "mayFinish",
			new Class<?>[] {ServerPlayer.class, LivingEntity.class}, true, player, body));
	}

	/** Each tick: the walks in. There: the move begins. Out of time: put on the spot if it's free, and begun. Gone: called off. */
	private static void walks(MinecraftServer server) {
		if (WALKING.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Walking>> it = WALKING.entrySet().iterator(); it.hasNext();) {
			var e = it.next();
			Walking w = e.getValue();
			ServerPlayer player = w.player();
			LivingEntity body = w.body();
			boolean online = server.getPlayerList().getPlayer(e.getKey()) == player;
			if (!online || !(player.level() instanceof ServerLevel level) || !player.isAlive() || Downed.isDowned(player) || !body.isAlive()
				|| body.isRemoved() || body.level() != level || Carry.isCarried(body) || player.distanceTo(body) > MAX_DISTANCE
				|| w.downed() && !Downed.isDowned(body) || w.kind().sleeper() && !asleep(body)) {
				it.remove();
				walked(player, body);
				root(player, false);
				continue;
			}
			if (!w.downed() && body instanceof Mob mob) {
				// (held where they are while you close in, as through the move)
				mob.getNavigation().stop();
				mob.setTarget(null);
				mob.setDeltaMovement(0.0, Math.min(0.0, mob.getDeltaMovement().y), 0.0);
			}
			Vec3 spot = w.spot();
			double dx = spot.x - player.getX(), dz = spot.z - player.getZ();
			boolean there = dx * dx + dz * dz <= STAND_SLACK * STAND_SLACK && Math.abs(spot.y - player.getY()) < 0.6;
			if (!there && level.getGameTime() < w.until()) {
				continue;
			}
			it.remove();
			walked(player, body);
			if (!there && standable(level, player, spot)) {
				player.teleportTo(level, spot.x, spot.y, spot.z, java.util.Set.of(), player.getYRot(), player.getXRot(), false);
			}
			face(player, aimedAt(body, w.kind()));
			play(level, player, body, w.kind());
		}
	}

	/** The walk in is over (begun or called off). */
	private static void walked(ServerPlayer player, LivingEntity body) {
		player.removeAttached(APPROACH);
		TARGETED.remove(body.getUUID(), player.getUUID());
	}

	/** Whether {@code player} fits at {@code spot} with a floor under its feet. */
	private static boolean standable(ServerLevel level, ServerPlayer player, Vec3 spot) {
		net.minecraft.world.phys.AABB box = player.getBoundingBox().move(spot.subtract(player.position()));
		if (!level.noCollision(player, box)) {
			return false;
		}
		net.minecraft.world.phys.AABB under = new net.minecraft.world.phys.AABB(box.minX, box.minY - 0.1, box.minZ, box.maxX, box.minY, box.maxZ);
		return !level.noCollision(player, under);
	}

	/** Turns {@code body} to face straight away from {@code from}, head and all (one held from behind). */
	static void faceAway(LivingEntity body, Entity from) {
		double dx = body.getX() - from.getX(), dz = body.getZ() - from.getZ();
		if (dx * dx + dz * dz < 1.0E-6) {
			return;
		}
		float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
		body.setYRot(yaw);
		body.yBodyRot = yaw;
		body.setYHeadRot(yaw);
		body.setXRot(0.0F);
	}

	/** Turns {@code player} where it stands to face {@code at}. */
	private static void face(ServerPlayer player, Vec3 at) {
		float yaw = (float) (Mth.atan2(at.z - player.getZ(), at.x - player.getX()) * Mth.RAD_TO_DEG) - 90.0F;
		player.teleportTo((ServerLevel) player.level(), player.getX(), player.getY(), player.getZ(), java.util.Set.of(), yaw, player.getXRot(), false);
		player.setYHeadRot(yaw);
		player.yBodyRot = yaw;
	}

	/**
	 * (0.15.146) Where {@code body}'s head is, about: someone downed lying on the ground (DownedPose lays a crawler face
	 * down with its head ahead, the rest on their backs with it behind), else its head's hitbox ({@link LimbBoxes}), else
	 * its eyes. Both sides (the client's finisher kneels to it).
	 */
	public static Vec3 headAt(LivingEntity body) {
		if (!(body instanceof Player) && Downed.isDowned(body) && !Carry.isCarried(body)) {
			Vec3 forward = Vec3.directionFromRotation(0.0F, body.yBodyRot);
			return body.position().add(forward.scale((Downed.crawls(body) ? 1.0 : -1.0) * DOWNED_HEAD * body.getDimensions(Pose.STANDING).height()));
		}
		for (LimbBoxes.Box box : LimbBoxes.of(body)) {
			if (box.part() == Dismember.HEAD) {
				return box.center();
			}
		}
		return body.getEyePosition();
	}

	/**
	 * (0.15.146) Andy: "the player should be in the correct area for a neck snap, like near the head on any humanoid":
	 * your feet within {@link #HEAD_REACH} of a person's head across the ground, and nearer it than their feet. Anything
	 * not built like a person can be taken from anywhere.
	 */
	static boolean atHead(Player player, LivingEntity body) {
		if (BodyPlan.of(body) != BodyPlan.HUMANOID) {
			return true;
		}
		Vec3 head = headAt(body);
		double dx = head.x - player.getX(), dz = head.z - player.getZ();
		if (dx * dx + dz * dz > HEAD_REACH * HEAD_REACH) {
			return false;
		}
		// the far end: the feet of one lying down (through the middle from the head), under one standing
		Vec3 middle = body.position();
		Vec3 feet = middle.add(middle.subtract(head).multiply(1.0, 0.0, 1.0).scale(DOWNED_FEET / DOWNED_HEAD));
		return head.distanceToSqr(player.getX(), head.y, player.getZ()) <= feet.distanceToSqr(player.getX(), feet.y, player.getZ());
	}

	private static boolean charged(ItemStack stack) {
		ChargedProjectiles charge = stack.get(DataComponents.CHARGED_PROJECTILES);
		return charge != null && !charge.isEmpty();
	}

	/** (0.15.114) The shot's spent: the gun's round, the crossbow's bolt, or an arrow (Infinity and creative keep theirs). */
	static void spend(ServerLevel level, Player player, ItemStack stack, Kind kind) {
		switch (kind) {
			case GUN, FUTURE_SHOT, FUTURE_BURST, FUTURE_AUTO, FUTURE_WILD -> {
				if (!TaczGuns.spendRound(stack) && ArsenalFlintlock.FLINTLOCK != null && stack.is(ArsenalFlintlock.FLINTLOCK)) {
					stack.set(ArsenalFlintlock.SPENT, true);
				}
			}
			case BOW, CROSSBOW -> {
				if (kind == Kind.CROSSBOW && charged(stack)) {
					stack.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY);
					return;
				}
				if (player.hasInfiniteMaterials()) {
					return;
				}
				ItemStack arrow = player.getProjectile(stack);
				if (!arrow.isEmpty()) {
					arrow.shrink(EnchantmentHelper.processAmmoUse(level, stack, arrow, 1));
				}
			}
			default -> {
			}
		}
	}

	private static boolean any(String path, String[] words) {
		for (String word : words) {
			if (path.contains(word)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * (0.15.110) Whether {@code player} has the weapons' finishers: Andy, "make all the other executions unlocked in the combat
	 * arts tree replacing the current executioner function". Kingdoms' Executioner perk (read by reflection, as Freerun
	 * reads its perks); everyone in creative, and everyone if Kingdoms isn't loaded.
	 */
	public static boolean weaponsUnlocked(Player player) {
		if (player.isCreative() || !KINGDOMS) {
			return true;
		}
		if (KINGDOMS_RANK == null) {
			return false;
		}
		try {
			return (int) KINGDOMS_RANK.invoke(null, player, UNLOCK_PERK) > 0;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/** Physically unable to fight, without treating a timed Vulnerable opening as an attack lockout. */
	public static boolean incapacitated(LivingEntity body) {
		return Downed.isDowned(body) || DarktideStatus.crippled(body) || Breaks.crawlOnly(body) || com.jaymospowers.core.wounds.Tripped.tripped(body)
			|| (Dismember.missing(body) & (Dismember.LEFT_LEG | Dismember.RIGHT_LEG)) != 0;
	}

	/**
	 * Down for a finisher: physically helpless, or knocked off their feet just now. (2026-12-09) A parry's, stun's or guard
	 * break's opening on someone still standing is crits only, not a finisher: Andy saw an execution fire on a pillager that
	 * "wasn't downed" (press fires since #2596, so a held swing on a stunned foe became the kill).
	 */
	public static boolean helpless(LivingEntity body) {
		return incapacitated(body) || com.jaymospowers.combat.Vulnerable.floored(body);
	}

	/** Whether {@code player} may finish {@code body}: downed, not themselves, not someone's tamed animal, and not already being finished. */
	static boolean finishable(Player player, Entity entity) {
		return entity instanceof LivingEntity body && body != player && body.isAlive()
			&& (incapacitated(body) || com.jaymospowers.combat.Vulnerable.floored(body) || Prompts.open(body)
				|| com.jaymospowers.combat.Vulnerable.broken(body)) && !Carry.isCarried(body)
			&& !(body instanceof TamableAnimal tame && tame.isTame()) && !(body instanceof AbstractHorse horse && horse.isTamed())
			&& !targeted(body);
	}

	// ---- the hold ---------------------------------------------------------------------------------------------------------

	/** Told when a player lets go of attack (the symbiote's executions stop on it, {@code WebExecutions}). */
	public static final java.util.List<java.util.function.Consumer<ServerPlayer>> LET_GO = new java.util.ArrayList<>();
	/** The id {@link Execute} carries when attack itself is let go (not just aimed off). */
	public static final int LET_GO_ID = -2;

	/** (0.17.7) {@code player}'s attack is held on the entity {@code id} now (-1: let go). */
	private static void attackHeld(ServerPlayer player, int id) {
		if (id < 0 || player.isSpectator() || Downed.isDowned(player) || busy(player)) {
			HOLDING.remove(player.getUUID());
			return;
		}
		Hold held = HOLDING.get(player.getUUID());
		if (held != null && held.body.getId() == id) {
			return;
		}
		if (player.level().getEntity(id) instanceof LivingEntity body && body != player) {
			HOLDING.put(player.getUUID(), new Hold(body, player.level().getGameTime()));
		} else {
			HOLDING.remove(player.getUUID());
		}
	}

	private static void holds(MinecraftServer server) {
		if (HOLDING.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Hold>> it = HOLDING.entrySet().iterator(); it.hasNext();) {
			var e = it.next();
			Hold hold = e.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player == null || !(player.level() instanceof ServerLevel level) || hold.body.level() != level || !player.isAlive()
				|| hold.body.isRemoved() || !hold.body.isAlive() || Downed.isDowned(player) || busy(player)) {
				it.remove();
				continue;
			}
			long now = level.getGameTime();
			// (0.21.22) a full hit streak: a quick kill on one still standing, dropped where he stands and finished at once
			boolean quick = player.isShiftKeyDown() && player.isWithinEntityInteractionRange(hold.body, SLACK) && !finishable(player, hold.body)
				&& quickKillable(player, hold.body) && move(player, player.getMainHandItem()) != null
				&& com.jaymospowers.combat.HitStreak.fell(level, player, hold.body);
			// (Andy, 2026-11-20: "Holding left click should execute period, ive found it isnt intuitive enough right now for new
			// players") on someone down, a hold of attack is the execution with no sneak; taking one on their feet from behind
			// (and the hit streak's quick kill, above) still wants sneak, so a held swing in a fight stays a swing.
			// The stealth kill, everyone's: one on their feet who never saw you, taken from behind with a weapon in hand. Attack
			// only ever kills (Andy, 2026-12-17): Quiet Word's choke hold is Shift + right click's ({@link #takedown})
			boolean stealth = !quick && player.isShiftKeyDown() && !finishable(player, hold.body) && stealthKillable(player, hold.body)
				&& unaware(player, hold.body);
			if (!player.isWithinEntityInteractionRange(hold.body, SLACK) || !finishable(player, hold.body) && !stealth && !quick) {
				// (still on their feet, or not yet in reach: it counts from when they're down in front of you)
				hold.start = now;
				continue;
			}
			long held = now - hold.start;
			if (stealth) {
				Kind kind = stealthKind(player);
				if (kind != null && asleep(hold.body)) {
					// asleep: the same kill, played leant over them where they lie
					kind = kind.asleep();
				}
				// (no question put: with Quiet Word, the choke hold to question them in is Shift + right click's)
				if (held >= COMMIT_TICKS && kind != null) {
					it.remove();
					// (the one picked for this weapon in the Within's editor; asleep, only one with a kill over the bed)
					Kind picked = ExecutionPicks.choose(player, ExecutionPicks.BEHIND, player.getMainHandItem(), level.getRandom());
					if (picked == Kind.S_BOLT && !loaded(player, player.getMainHandItem(), Kind.CROSSBOW)) {
						picked = null;
					}
					if (picked != null && kind.sleeper()) {
						picked = picked.asleep().sleeper() ? picked.asleep() : null;
					}
					// (one on their feet: the weapon's own, with Tools of the Trade)
					Kind own = picked != null || kind.sleeper() ? picked : StealthMoves.move(player, level.getRandom());
					begin(level, player, hold.body, own != null ? own : kind);
				}
				continue;
			}
			if (standingBroken(hold.body)) {
				// (2026-12-09) broken and on a knee in front of you: the same press, no question put
				if (held >= COMMIT_TICKS) {
					it.remove();
					finishBroken(level, player, hold.body);
				}
				continue;
			}
			ItemStack stack = player.getMainHandItem();
			// (0.16.8) with the symbiote suit showing, empty hands are its own: no neck snap, one of WebExecutions' moves
			boolean suit = stack.isEmpty() && com.jaymospowers.power.web.WebExecutions.applies(player);
			// (0.18.46) and a Z Fighter's are his own: no neck snap, one of ZFighterExecutions' moves, from anywhere round them
			boolean fighter = stack.isEmpty() && !suit && com.jaymospowers.power.zfighter.ZFighterExecutions.applies(player);
			// and a power holder's are the power's: no neck snap, the power's own move (PowerFinishers), from anywhere round them
			boolean powered = stack.isEmpty() && !suit && !fighter && PowerFinishers.kind(player) != null;
			boolean bare = stack.isEmpty() && !suit && !fighter && !powered;
			if (!suit && move(player, stack) == null) {
				// (0.15.110) a torch or a loaf finishes nobody
				hold.start = now;
				continue;
			}
			if (bare && com.jaymospowers.core.wounds.Malfunction.is(hold.body)) {
				// (0.19.32) a machine has no neck to snap: only a weapon finishes it
				if ((now - hold.start) % HEAD_HINT_EVERY == HINT_AFTER) {
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.finisher.machine", hold.body.getDisplayName()).withStyle(ChatFormatting.GRAY));
				}
				continue;
			}
			if (bare && !atHead(player, hold.body)) {
				// (0.15.146) the neck snap is done kneeling at their head
				if ((now - hold.start) % HEAD_HINT_EVERY == HINT_AFTER) {
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.finisher.head", hold.body.getDisplayName()).withStyle(ChatFormatting.GRAY));
				}
				continue;
			}
			// (Andy, 2026-12-17: no turning to choose in a fight) attack is the kill; questioning is Shift + right click's
			if (held >= COMMIT_TICKS) {
				it.remove();
				kill(level, player, hold.body);
			}
		}
	}

	/** The kill the hold was for: the suit's, a Z Fighter's, or the move for what's in hand. */
	private static void kill(ServerLevel level, ServerPlayer player, LivingEntity body) {
		ItemStack stack = player.getMainHandItem();
		boolean suit = stack.isEmpty() && com.jaymospowers.power.web.WebExecutions.applies(player);
		if (suit) {
			if (vowsAllow(player, body)) {
				com.jaymospowers.power.web.WebExecutions.begin(level, player, body);
			}
			return;
		}
		if (stack.isEmpty() && com.jaymospowers.power.zfighter.ZFighterExecutions.applies(player)) {
			begin(level, player, body, com.jaymospowers.power.zfighter.ZFighterExecutions.pick(player));
			return;
		}
		if (stack.isEmpty() && PowerFinishers.kind(player) != null) {
			begin(level, player, body, PowerFinishers.kind(player));
			return;
		}
		// (the one picked for this weapon in the Within's editor: its own goes as it always has, ammunition and all)
		Kind picked = ExecutionPicks.choose(player, ExecutionPicks.DOWNED, stack, level.getRandom());
		if (picked != null && picked.tear() && !(Tears.able(player) && Tears.tearable(body, picked))) {
			// (a tear picked, but the rage is spent or this body can't be torn: the usual plays)
			picked = null;
		}
		if (picked == null && stack.isEmpty()) {
			// a raging Brute's or an orc's bare hands, with nothing picked: now and then one of the two tears
			picked = Tears.usual(player, body, level.getRandom());
		}
		if (picked == null && stack.isEmpty() && com.jaymospowers.core.wounds.UndeadFortitude.zombie(body)) {
			// a zombie, bare-handed: the stamp, the head on the ground, or the neck snap, at random
			int pick = level.getRandom().nextInt(3);
			begin(level, player, body, pick == 0 ? Kind.STOMP : pick == 1 ? Kind.HEAD_SMASH : Kind.FIST);
			return;
		}
		// (0.15.146) without Executioner, everyone's basic move; (0.15.114) with it, a bow with nothing to shoot slams
		Kind kind = picked == null ? usualDowned(player, stack, level.getRandom()) : picked == kind(stack) ? move(player, stack) : picked;
		if (kind != null && small(body) && sliced(kind)) {
			// (2026-11-23) a small body isn't stabbed through: one quick slice
			kind = Kind.SLICE;
		} else if (kind != null && small(body) && smashed(kind)) {
			// (2026-11-23) nor beaten again and again: one blow
			kind = Kind.SMASH;
		}
		if (kind != null) {
			begin(level, player, body, kind);
		}
	}

	// ---- a broken posture (2026-12-09) ---------------------------------------------------------------------------------------

	/**
	 * How often a finisher on one whose posture is broken is one of the standing finishers ({@link Kind#standing}); the rest
	 * of the time they're swept to the ground first and the usual finisher follows. Andy, on his posture page: "the same
	 * press as on a downed foe: you shove or sweep them to the ground in one quick move and the usual execution follows",
	 * and "add a chance to do new standing finishers as well, so it randomly chooses from a pool of ~5".
	 */
	public static final float STANDING_CHANCE = 0.4F;
	/** The sweep: how long they lie (ticks, more than the finisher needs), and how soon after it the finisher begins. */
	static final int SWEPT_TICKS = 80, SWEEP_TICKS = 7;
	/** A boss isn't finished by one: the finisher's last blow takes this share of its health and throws it back (Andy's page, b8). */
	public static final float BOSS_SHARE = 1.0F / 3.0F;
	static final double BOSS_THROW = 1.2;

	/** {@code spare}: what follows the sweep is the spare (Shift + right click: {@link #spare}), not the kill; {@code question}: held to question them. */
	private record Sweep(LivingEntity body, long at, boolean spare, boolean question) {
	}

	/** Player → the body they've just swept to the ground, and when the finisher (or the spare) follows. */
	private static final Map<UUID, Sweep> SWEEPS = new HashMap<>();

	/** Broken and reeling on a knee, but on their feet: not downed, tripped or otherwise flat already. */
	static boolean standingBroken(LivingEntity body) {
		return com.jaymospowers.combat.Vulnerable.broken(body) && !incapacitated(body) && !com.jaymospowers.combat.Vulnerable.floored(body)
			&& !Prompts.open(body);
	}

	/** The press on one whose posture is broken: a standing finisher, or a sweep to the ground and the usual one after. */
	static void finishBroken(ServerLevel level, ServerPlayer player, LivingEntity body) {
		if (!vowsAllow(player, body)) {
			// (refused before the sweep, too: nobody's knocked down for a kill that won't come)
			return;
		}
		Kind standing = standingKind(level, player);
		if (standing != null && (com.jaymospowers.core.wounds.Mortality.boss(body) || !com.jaymospowers.core.wounds.Tripped.sweepable(body)
			|| level.getRandom().nextFloat() < STANDING_CHANCE)) {
			com.jaymospowers.combat.Poise.holdBroken(body, standing.length + 10);
			begin(level, player, body, standing);
			return;
		}
		sweep(level, player, body, false, false);
	}

	/**
	 * One quick move on one whose posture is broken: a shove and a hooked leg, and they're on the ground in front of you;
	 * once they've landed ({@link #SWEEP_TICKS}) the kill follows, or with {@code spare} the spare (Shift + right click).
	 * False if they couldn't be swept.
	 */
	static boolean sweep(ServerLevel level, ServerPlayer player, LivingEntity body, boolean spare, boolean question) {
		if (!com.jaymospowers.core.wounds.Tripped.knockDown(body, SWEPT_TICKS)) {
			return false;
		}
		player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		level.playSound(null, body.getX(), body.getY() + 0.5, body.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 0.8F);
		level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.GENERIC_BIG_FALL, SoundSource.PLAYERS, 0.8F, 0.9F);
		TARGETED.put(body.getUUID(), player.getUUID());
		root(player, true);
		SWEEPS.put(player.getUUID(), new Sweep(body, level.getGameTime() + SWEEP_TICKS, spare, question));
		return true;
	}

	/** The usual finisher after a sweep, once they've landed. */
	private static void sweeps(MinecraftServer server) {
		if (SWEEPS.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Sweep>> it = SWEEPS.entrySet().iterator(); it.hasNext();) {
			var e = it.next();
			Sweep sweep = e.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player == null || !(player.level() instanceof ServerLevel level)) {
				TARGETED.remove(sweep.body().getUUID());
				it.remove();
				continue;
			}
			if (level.getGameTime() < sweep.at()) {
				continue;
			}
			it.remove();
			TARGETED.remove(sweep.body().getUUID());
			root(player, false);
			LivingEntity body = sweep.body();
			if (player.isAlive() && !Downed.isDowned(player) && !busy(player) && body.isAlive() && body.level() == level
				&& player.distanceTo(body) <= MAX_DISTANCE && finishable(player, body)) {
				if (sweep.spare()) {
					spare(level, player, body, sweep.question());
				} else {
					kill(level, player, body);
				}
			}
		}
	}

	/**
	 * Which standing finisher {@code player}'s hand makes: the one they picked for this kind of weapon in the Within
	 * ({@link ExecutionPicks}, one of a mix), else one at random from its pool ({@link #standingPool}). Null if nothing in hand finishes
	 * anyone (a torch, a loaf).
	 */
	static @Nullable Kind standingKind(ServerLevel level, Player player) {
		ItemStack stack = player.getMainHandItem();
		List<Kind> pool = standingPool(stack);
		if (pool.isEmpty()) {
			return null;
		}
		Kind picked = ExecutionPicks.choose(player, ExecutionPicks.BROKEN, stack, level.getRandom());
		return picked != null && pool.contains(picked) ? picked : pool.get(level.getRandom().nextInt(pool.size()));
	}

	/**
	 * The standing finishers a hand holding {@code stack} can make: a blade's (Through the Guard, Collarbone, Back and
	 * Across, Knee and Hilt), anything blunt's (Brought Down, Knee and Hilt), another sword or axe's (Collarbone, Through
	 * the Guard), bare hands' and anything else that finishes (Knee and Hilt). Empty if nothing in hand finishes anyone.
	 * Either side (the Within's editor lists them).
	 */
	public static List<Kind> standingPool(ItemStack stack) {
		if (stack.isEmpty()) {
			return List.of(Kind.B_KNEE);
		}
		Kind kind = kind(stack);
		if (kind == Kind.FIST && !stack.isDamageableItem()) {
			return List.of();
		}
		return switch (kind) {
			case SWORD, GREATSWORD, DAGGER, AXE, SPEAR, POLEARM -> List.of(Kind.B_THRUST, Kind.B_CLEAVE, Kind.B_CROSS, Kind.B_KNEE);
			case BLUNT, STAFF, FLAIL -> List.of(Kind.B_SKULL, Kind.B_KNEE);
			default -> sword(stack) || stack.is(ItemTags.AXES) ? List.of(Kind.B_CLEAVE, Kind.B_THRUST) : List.of(Kind.B_KNEE);
		};
	}

	/**
	 * (2026-12-09) A boss's last blow: a third of its health and thrown back, not its end (Andy's page: "a finisher on one
	 * takes a third of its health and knocks it back instead of ending it, so it takes several breaks"). The last third ends it.
	 */
	private static boolean bossBlow(ServerLevel level, ServerPlayer player, LivingEntity body) {
		if (!com.jaymospowers.core.wounds.Mortality.boss(body) || incapacitated(body)) {
			return false;
		}
		float share = body.getMaxHealth() * BOSS_SHARE;
		if (body.getHealth() <= share + 0.5F) {
			return false;
		}
		body.setHealth(body.getHealth() - share);
		Vec3 away = body.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
		away = away.lengthSqr() < 1.0E-4 ? player.getLookAngle().multiply(1.0, 0.0, 1.0).normalize() : away.normalize();
		body.push(away.x * BOSS_THROW, 0.35, away.z * BOSS_THROW);
		body.needsSync = true;
		level.playSound(null, body.getX(), body.getY() + 1.0, body.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 0.6F);
		return true;
	}

	/** Whether {@code body} is small: at most {@link #SMALL_HEIGHT} tall and {@link #SMALL_WIDTH} wide standing, at its scale (never a player). */
	static boolean small(LivingEntity body) {
		if (body instanceof Player) {
			return false;
		}
		net.minecraft.world.entity.EntityDimensions size = body.getType().getDimensions();
		float scale = body.getScale();
		return size.height() * scale <= SMALL_HEIGHT && size.width() * scale <= SMALL_WIDTH;
	}

	/** Whether {@code kind} is a blade's stab or cut, which a small body takes as a slice instead. */
	static boolean sliced(Kind kind) {
		return switch (kind) {
			case IMPALE, SWORD, DAGGER, GREATSWORD -> true;
			default -> false;
		};
	}

	/** Whether {@code kind} is a club's, a staff's or everyone's wild slam, which a small body takes as a single smash instead. */
	static boolean smashed(Kind kind) {
		return switch (kind) {
			case BLUNT, SLAM, STAFF -> true;
			default -> false;
		};
	}

	// ---- (0.18.97) question or kill ---------------------------------------------------------------------------------------

	/**
	 * (0.18.97) Whether {@code player} may hold {@code body} for questioning (Shift + right click, once they're down): Andy, "you can question downed
	 * humanoids, unlocked in the tree ... goblins, orcs and players count". Kingdoms' Interrogation perk (Will); a player
	 * always can be questioned, and the rest only if Kingdoms says they can talk ({@code Questioning.questionable}).
	 */
	public static boolean mayQuestion(Player player, LivingEntity body) {
		if (!KINGDOMS || KINGDOMS_RANK == null || player.isSpectator()) {
			return false;
		}
		if (!player.isCreative() && !questionPerk(player, ROUGH_PERK) && !questionPerk(player, QUIET_PERK) && !questionPerk(player, WILL_PERK)) {
			return false;
		}
		return body instanceof Player || KingdomsQuestioning.questionable(body);
	}

	/** (0.18.97) {@code player} has the Kingdoms perk {@code key} (one of the questioning perks). */
	public static boolean questionPerk(Player player, String key) {
		if (KINGDOMS_RANK == null) {
			return false;
		}
		try {
			return (int) KINGDOMS_RANK.invoke(null, player, key) > 0;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/**
	 * (0.18.97) Quiet Word: {@code body} is one who talks, on their feet, and {@code player} has Quiet Word and stands behind
	 * them. (Also asked on the client, so the hold doesn't swing at them.)
	 */
	public static boolean chokeable(Player player, Entity entity) {
		// (a weapon in hand, or Silent Snap's bare hands, makes it the choice: the choke hold or the stealth kill, below)
		return canChoke(player, entity) && stealthKind(player) == null;
	}

	/**
	 * (2026-12-13) Quiet Word's choke hold could be put on {@code entity}, whatever is in hand: one who talks, on their feet,
	 * and {@code player} has Quiet Word and stands behind them. Shift + right click puts it on (whatever is in hand); with a
	 * weapon (or Silent Snap), Shift + left click is the stealth kill instead.
	 */
	public static boolean canChoke(Player player, Entity entity) {
		if (!(entity instanceof LivingEntity body) || body instanceof Player || !body.isAlive() || helpless(body) || targeted(body) || Carry.isCarried(body)
			|| asleep(body) || !KingdomsQuestioning.questionable(body) || !questionPerk(player, QUIET_PERK)) {
			return false;
		}
		return behind(player, body);
	}

	/** Whether {@code player} stands behind {@code body}: {@link #BEHIND_DEGREES} or more round from the way its head faces. */
	static boolean behind(Player player, LivingEntity body) {
		float toPlayer = (float) (Mth.atan2(player.getZ() - body.getZ(), player.getX() - body.getX()) * Mth.RAD_TO_DEG) - 90.0F;
		return Math.abs(Mth.wrapDegrees(toPlayer - body.getYHeadRot())) >= BEHIND_DEGREES;
	}

	/**
	 * The stealth kill {@code player}'s main hand makes: a blade's {@link Kind#S_BLADE}, anything else that finishes anyone
	 * ({@link #move}: a club, a bow, a gun, a tool that wears) {@link Kind#S_BLUNT}, bare hands {@link Kind#S_SNAP} with
	 * Kingdoms' Silent Snap; null with a torch or a loaf, or bare hands without it. No Executioner: it's everyone's.
	 */
	public static @Nullable Kind stealthKind(Player player) {
		ItemStack stack = player.getMainHandItem();
		if (stack.isEmpty()) {
			// (spring blades out of the arm kill as a blade does)
			return com.jaymospowers.implant.SpringBlades.out(player) ? Kind.S_BLADE : questionPerk(player, SILENT_SNAP) ? Kind.S_SNAP : null;
		}
		return stealthBase(stack);
	}

	/**
	 * The plain stealth kill a hand holding {@code stack} makes: {@link Kind#S_SNAP} bare (it needs Silent Snap), a blade's
	 * {@link Kind#S_BLADE}, anything else that finishes anyone {@link Kind#S_BLUNT}; null with a torch or a loaf. Either side.
	 */
	public static @Nullable Kind stealthBase(ItemStack stack) {
		if (stack.isEmpty()) {
			return Kind.S_SNAP;
		}
		Kind kind = kind(stack);
		if (kind == Kind.FIST && !stack.isDamageableItem()) {
			return null;
		}
		return switch (kind) {
			case SWORD, GREATSWORD, DAGGER, AXE, SPEAR, POLEARM -> Kind.S_BLADE;
			default -> sword(stack) || stack.is(ItemTags.AXES) ? Kind.S_BLADE : Kind.S_BLUNT;
		};
	}

	/**
	 * The drop attack {@code player}'s main hand makes ({@link DropAttacks}): a blade's {@link Kind#D_BLADE}, a spear's or
	 * a polearm's {@link Kind#D_SPEAR}, bare hands {@link Kind#D_FIST}, and anything else (a club, an axe, a bow, a torch)
	 * {@link Kind#D_BLUNT}. The hidden blade's is Kingdoms' to ask for.
	 */
	public static Kind dropKind(Player player) {
		ItemStack stack = player.getMainHandItem();
		// (the one picked for this weapon in the Within's editor)
		Kind picked = ExecutionPicks.choose(player, ExecutionPicks.DROP, stack, player.getRandom());
		if (picked != null) {
			return picked;
		}
		if (stack.isEmpty()) {
			return com.jaymospowers.implant.SpringBlades.out(player) ? Kind.D_BLADE : Kind.D_FIST;
		}
		return dropBase(stack);
	}

	/** The drop attack a hand holding {@code stack} makes (bare: {@link Kind#D_FIST}), as {@link #dropKind} reads it. Either side. */
	public static Kind dropBase(ItemStack stack) {
		if (stack.isEmpty()) {
			return Kind.D_FIST;
		}
		return switch (kind(stack)) {
			case SWORD, GREATSWORD, DAGGER -> Kind.D_BLADE;
			case SPEAR, POLEARM -> Kind.D_SPEAR;
			default -> sword(stack) ? Kind.D_BLADE : Kind.D_BLUNT;
		};
	}

	/**
	 * {@code player} has just landed on {@code body}, already laid out ({@link DropAttacks}): {@code kind} plays on them,
	 * and its last beat is their death if {@code kill}, else only a blow (they stay down).
	 */
	public static void drop(ServerLevel level, ServerPlayer player, LivingEntity body, Kind kind, boolean kill) {
		begin(level, player, body, kind);
		if (!kill) {
			DROP_SPARED.add(player.getUUID());
		}
	}

	/**
	 * The Killing Cleave's kill ({@link KillingCleave}): {@code player}'s main hand's family's move ({@link #cleaveKind}) plays
	 * at once on {@code body}, already laid out by the blow; its last beat is their death.
	 */
	static void cleave(ServerLevel level, ServerPlayer player, LivingEntity body) {
		begin(level, player, body, cleaveKind(player));
	}

	/**
	 * Which of the Killing Cleave's kills {@code player}'s main hand makes: bare hands (or fist gear) {@link Kind#K_FIST},
	 * an axe or a greatsword {@link Kind#K_HEAVY}, any other blade {@link Kind#K_BLADE}, and anything else (a club, a staff,
	 * a flail, a tool) {@link Kind#K_BLUNT}.
	 */
	public static Kind cleaveKind(Player player) {
		ItemStack stack = player.getMainHandItem();
		Kind own = cleaveKind(stack, stack.isEmpty() && com.jaymospowers.implant.SpringBlades.out(player));
		// (the Within) the kill picked for this kind of weapon in its editor, where there's a choice (ExecutionPicks)
		Kind picked = ExecutionPicks.choose(player, ExecutionPicks.CLEAVE, stack, player.getRandom());
		return picked != null && ExecutionPicks.cleaveOptions(own).contains(picked) ? picked : own;
	}

	/** The Killing Cleave's own kill for a hand holding {@code stack} ({@code bladesOut}: bare, with spring blades out). Either side. */
	public static Kind cleaveKind(ItemStack stack, boolean bladesOut) {
		if (stack.isEmpty()) {
			return bladesOut ? Kind.K_BLADE : Kind.K_FIST;
		}
		if (com.jaymospowers.boxing.BoxingGear.isGear(stack)) {
			return Kind.K_FIST;
		}
		return switch (kind(stack)) {
			case AXE, GREATSWORD -> Kind.K_HEAVY;
			case SWORD, DAGGER, SPEAR, POLEARM -> Kind.K_BLADE;
			default -> stack.is(ItemTags.AXES) ? Kind.K_HEAVY : sword(stack) ? Kind.K_BLADE : Kind.K_BLUNT;
		};
	}

	/** {@code player}'s rank of a Kingdoms perk by key (0 without Kingdoms). */
	public static int perkRank(Player player, String key) {
		if (KINGDOMS_RANK == null) {
			return 0;
		}
		try {
			return (int) KINGDOMS_RANK.invoke(null, player, key);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return 0;
		}
	}

	/** The share of a stealth kill's mark's chance to throw {@code player} off ({@link ExecutionLock}): less with Quick Work. */
	public static float stealthHeave(Player player) {
		return ExecutionLock.QUICK_WORK_HEAVE[Mth.clamp(perkRank(player, QUICK_WORK), 0, ExecutionLock.QUICK_WORK_HEAVE.length - 1)];
	}

	/**
	 * Whether {@code player} could take {@code entity} with a stealth kill from where they stand (sneaking aside, which the
	 * hold asks for): a monster or a person (not a player, an animal, a boss or someone's pet), not riding, small enough for
	 * Bigger Game's rank, with something in hand that kills ({@link #stealthKind}), and either on their feet with
	 * {@code player} behind them or asleep ({@link #asleep}), when any side will do. Also asked on the client, so the hold
	 * doesn't swing at them and the prompt shows; the server asks {@link #unaware} too.
	 */
	public static boolean stealthKillable(Player player, Entity entity) {
		if (!(entity instanceof Mob body) || !body.isAlive() || helpless(body) || targeted(body) || Carry.isCarried(body)
			|| body.isPassenger() || com.jaymospowers.core.wounds.Mortality.boss(body) || body instanceof TamableAnimal tame && tame.isTame()
			|| !(body instanceof net.minecraft.world.entity.monster.Enemy || Carry.isVillager(body) || DarktideStatus.humanoid(body))
			|| stealthKind(player) == null || swornFaceToFace(player)) {
			return false;
		}
		int rank = Mth.clamp(perkRank(player, BIGGER_GAME), 0, STEALTH_HEALTH.length - 1);
		if (!player.isCreative() && (body.getMaxHealth() > STEALTH_HEALTH[rank] || body.getBbHeight() > STEALTH_HEIGHT[rank]
			|| body.getBbWidth() > STEALTH_WIDTH[rank])) {
			return false;
		}
		return asleep(body) || behind(player, body);
	}

	/** Kingdoms' camp sleepers, through Fabric Loader's object share: a {@code Predicate<Entity>}, true while one lies or dozes asleep. */
	public static final String CAMP_ASLEEP_SHARE = "jaymoskingdoms:camp_asleep";

	/**
	 * Whether {@code body} is asleep: in a bed, or (Kingdoms) lying or dozing at a camp's night. Both sides (the camp's mark
	 * is synced).
	 */
	@SuppressWarnings("unchecked")
	public static boolean asleep(LivingEntity body) {
		if (body.isSleeping()) {
			return true;
		}
		Object camp = net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().get(CAMP_ASLEEP_SHARE);
		return camp instanceof java.util.function.Predicate<?> p && ((java.util.function.Predicate<Entity>) p).test(body);
	}

	/**
	 * (0.21.22) A quick kill ({@link com.jaymospowers.combat.HitStreak}): {@code player}'s hit streak is full, they have the
	 * Executioner perk and a weapon in hand, and {@code entity} is one still on his feet, small and frail enough to drop.
	 * (Also asked on the client, so the hold doesn't swing at them.)
	 */
	public static boolean quickKillable(Player player, Entity entity) {
		return entity instanceof LivingEntity body && body.isAlive() && !helpless(body) && !targeted(body) && !Carry.isCarried(body)
			&& com.jaymospowers.combat.HitStreak.ready(player) && com.jaymospowers.combat.HitStreak.droppable(body)
			&& !player.getMainHandItem().isEmpty() && weaponsUnlocked(player);
	}

	// ---- kill and spare: Shift + left and right click (Andy, 2026-12-17; was the Takedowns window) ----------------------

	/**
	 * Whether Shift + left click has a lethal takedown ("Kill") for {@code entity} close by (either side; the client's guess at
	 * {@link #unaware} is looser, the server decides): the execution on one down in front of you, with something that
	 * finishes them, or the stealth kill on one who hasn't seen you (with what's in hand, or the weapon's own).
	 */
	public static boolean lethalTakedown(Player player, Entity entity) {
		if (!(entity instanceof LivingEntity body) || body == player || !body.isAlive() || !player.isWithinEntityInteractionRange(body, SLACK)) {
			return false;
		}
		if (finishable(player, body)) {
			ItemStack stack = player.getMainHandItem();
			return stack.isEmpty() ? !com.jaymospowers.core.wounds.Malfunction.is(body) : move(player, stack) != null;
		}
		return stealthKillable(player, body) && unaware(player, body);
	}

	/**
	 * Whether Shift + right click has a close non-lethal takedown ("Spare") for {@code entity}: one down in front of you held
	 * for questioning (a questioning perk) or put out cold, Quiet Word's choke hold, or the choke-out (smothered, if they lie
	 * asleep) on one who hasn't seen you. The power's own
	 * takedowns, further off, are {@code combat.Takedowns#powerTakedown}'s.
	 */
	public static boolean quietTakedown(Player player, Entity entity) {
		if (!(entity instanceof LivingEntity body) || body == player || !body.isAlive() || !player.isWithinEntityInteractionRange(body, SLACK)) {
			return false;
		}
		return questionTakedown(player, body) || outColdTakedown(player, body);
	}

	/** The spare's short hold on {@code entity}: one down put out cold, or one unaware choked (Quiet Word's hold, or the choke-out). */
	public static boolean outColdTakedown(Player player, Entity entity) {
		if (!(entity instanceof LivingEntity body) || body == player || !body.isAlive() || !player.isWithinEntityInteractionRange(body, SLACK)) {
			return false;
		}
		if (finishable(player, body)) {
			return !(body instanceof Player) && com.jaymospowers.core.wounds.Knockout.chokeable(body);
		}
		return unaware(player, body) && (canChoke(player, body) || knockoutable(player, body));
	}

	/** The spare held on ({@link Takedown#question}): one down in front of you held for questioning, with a questioning perk. */
	public static boolean questionTakedown(Player player, Entity entity) {
		return entity instanceof LivingEntity body && body != player && body.isAlive() && player.isWithinEntityInteractionRange(body, SLACK)
			&& finishable(player, body) && mayQuestion(player, body);
	}

	/**
	 * Whether {@code entity} could be choked out cold from where {@code player} stands: as {@link #stealthKillable}, but
	 * with nothing in hand needed (everyone's), and only a mob a blow could knock out ({@code Knockout#chokeable}).
	 */
	public static boolean knockoutable(Player player, Entity entity) {
		if (!(entity instanceof Mob body) || !com.jaymospowers.core.wounds.Knockout.chokeable(body) || helpless(body) || targeted(body)
			|| Carry.isCarried(body) || body.isPassenger() || com.jaymospowers.core.wounds.Mortality.boss(body)
			|| body instanceof TamableAnimal tame && tame.isTame()
			|| !(body instanceof net.minecraft.world.entity.monster.Enemy || Carry.isVillager(body) || DarktideStatus.humanoid(body))) {
			return false;
		}
		int rank = Mth.clamp(perkRank(player, BIGGER_GAME), 0, STEALTH_HEALTH.length - 1);
		if (!player.isCreative() && (body.getMaxHealth() > STEALTH_HEALTH[rank] || body.getBbHeight() > STEALTH_HEIGHT[rank]
			|| body.getBbWidth() > STEALTH_WIDTH[rank])) {
			return false;
		}
		return asleep(body) || behind(player, body);
	}

	/** Shift + left or right click on someone the hint offers a takedown on, on the server: what it asked for if it's still there to do, else nothing. */
	private static void takedown(ServerPlayer player, int id, boolean lethal, boolean question) {
		if (!(player.level() instanceof ServerLevel level) || !player.isAlive() || Downed.isDowned(player) || busy(player) || player.isSpectator()
			|| !(level.getEntity(id) instanceof LivingEntity body) || body == player || !body.isAlive()) {
			return;
		}
		HOLDING.remove(player.getUUID());
		if (lethal) {
			if (!lethalTakedown(player, body)) {
				return;
			}
			if (standingBroken(body)) {
				finishBroken(level, player, body);
				return;
			}
			if (finishable(player, body)) {
				kill(level, player, body);
				return;
			}
			Kind kind = stealthKind(player);
			if (kind == null) {
				return;
			}
			if (asleep(body)) {
				kind = kind.asleep();
			}
			// (one on their feet: the weapon's own, with Tools of the Trade)
			Kind own = kind.sleeper() ? null : StealthMoves.move(player, level.getRandom());
			begin(level, player, body, own != null ? own : kind);
			return;
		}
		if (question ? questionTakedown(player, body) : outColdTakedown(player, body)) {
			if (standingBroken(body)) {
				// (broken, on a knee: swept to the ground first, as the kill does, then spared there)
				if (!sweep(level, player, body, true, question)) {
					// (too big to sweep: spared where they kneel)
					spare(level, player, body, question);
				}
			} else if (finishable(player, body)) {
				spare(level, player, body, question);
			} else if (canChoke(player, body)) {
				begin(level, player, body, Kind.Q_CHOKE);
			} else {
				begin(level, player, body, asleep(body) ? Kind.KO_SMOTHER : Kind.KO_CHOKE);
			}
			return;
		}
		if (!question) {
			com.jaymospowers.combat.Takedowns.powerTakedown(player, body);
		}
	}

	/**
	 * Sparing one down in front of you: with {@code question}, held for questioning if you may ({@link #mayQuestion}; the
	 * hold for what's in hand), else put out cold.
	 */
	private static void spare(ServerLevel level, ServerPlayer player, LivingEntity body, boolean question) {
		if (question && mayQuestion(player, body)) {
			begin(level, player, body, questioner(player));
		} else if (!(body instanceof Player) && com.jaymospowers.core.wounds.Knockout.chokeable(body)) {
			begin(level, player, body, Kind.KO_SMOTHER);
		}
	}

	/** (0.18.97) {@code body} hasn't noticed {@code player}: not after them, and not hurt by them lately. */
	static boolean unaware(Player player, LivingEntity body) {
		return !(body instanceof Mob mob && mob.getTarget() == player) && body.getLastHurtByMob() != player;
	}

	/** (0.18.97) A questioning is over, however it ended: Kingdoms remembers it, and a player's screens close. */
	private static void questionEnded(ServerPlayer player, LivingEntity body, boolean spared) {
		KingdomsQuestioning.ended(player, body, spared);
		PlayerQuestioning.ended(player, body);
	}

	/** (0.18.97) How {@code player} holds someone for questioning, by what's in hand. */
	static Kind questioner(Player player) {
		return holdFor(player.getMainHandItem());
	}

	/**
	 * How {@code stack} holds someone for questioning: {@link Kind#Q_GRIP} bare-handed (or a whip), {@link Kind#Q_AIM} a bow
	 * or gun, {@link Kind#Q_BLADE} a blade, else {@link Kind#Q_BLUNT}. (Also asked by the client, which draws the choke hold
	 * from behind with what's in hand: a hand over the mouth, a blade at the throat, a gun to the head.)
	 */
	public static Kind holdFor(ItemStack stack) {
		if (stack.isEmpty() || com.jaymospowers.armory.Lash.isWhip(stack)) {
			return Kind.Q_GRIP;
		}
		return switch (kind(stack)) {
			case BOW, CROSSBOW, GUN, FUTURE_SHOT, FUTURE_BURST, FUTURE_AUTO, FUTURE_WILD -> Kind.Q_AIM;
			case SWORD, GREATSWORD, DAGGER, AXE, SPEAR, POLEARM -> Kind.Q_BLADE;
			default -> sword(stack) || stack.is(ItemTags.AXES) ? Kind.Q_BLADE : Kind.Q_BLUNT;
		};
	}

	/** (0.18.97) Whether {@code player} is holding someone for questioning just now. */
	public static boolean questioning(Entity player) {
		Finish finish = of(player);
		return finish != null && finish.type().questioning();
	}

	/**
	 * (0.18.97) The questioning is over (Kingdoms' "Finish them" or "Let them go", a blow, or use): {@code kill} plays the
	 * move for what's in hand; else they're let go where they lie.
	 */
	public static void questionDone(ServerPlayer player, boolean kill) {
		Playing p = PLAYING.get(player.getUUID());
		if (p == null || !questioning(player) || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		PLAYING.remove(player.getUUID());
		end(player, p.body());
		questionEnded(player, p.body(), !kill);
		if (kill && p.body().isAlive() && finishable(player, p.body())) {
			kill(level, player, p.body());
		}
	}

	// ---- playing it out ---------------------------------------------------------------------------------------------------

	/** The move itself, from where the executioner now stands ({@link #begin} walks them there first). */
	private static void play(ServerLevel level, ServerPlayer player, LivingEntity body, Kind kind) {
		// (filmed only when it ends the fight, judged as the move starts, once they're in place: lastInFight)
		player.setAttached(FINISHING, new Finish(kind.ordinal(), level.getGameTime(), body.getId(), 0, false, lastInFight(player, body)));
		PLAYING.put(player.getUUID(), new Playing(player, body, Downed.isDowned(body)));
		TARGETED.put(body.getUUID(), player.getUUID());
		// both held in till the killing blow: moved off your spot, or thrown off by them, and they're spared
		// (a sleeper never wakes in time to throw you off)
		ExecutionLock.lock(player, body, kind.questioning() || kind.overBody() ? 0.0F : kind.stealth() ? stealthHeave(player) : 1.0F);
		Prompts.begin(player, body, kind);
		player.stopUsingItem();
		player.setSprinting(false);
		if (kind == Kind.FLAIL) {
			// (0.15.148) the ball's out on its chain (drawn by LashRenderer), not in the hand
			com.jaymospowers.armory.Lash.flailThrown(player, true);
		}
		root(player, true);
		if (body instanceof Player || !Downed.isDowned(body)) {
			// (0.15.114) a crippled one is held where it is too
			root(body, true);
		}
		if (kind.stealth() && !body.isSilent()) {
			// a stealth kill makes no noise: no cry from them, no hurt sound on the blow
			body.setSilent(true);
			SILENCED.add(body.getUUID());
		}
		if (kind.strike == Strike.POWER) {
			// (Andy: "nothing labels them": a power's own has no name, on screen or off)
			PowerFinishers.begin(level, player, body, kind);
			return;
		}
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.finisher." + kind.name().toLowerCase(java.util.Locale.ROOT),
			body.getDisplayName()).withStyle(ChatFormatting.DARK_RED));
		if (kind.strike == Strike.KI) {
			// (0.18.46) a Z Fighter's: the ki paid, and his own opening
			com.jaymospowers.power.zfighter.ZFighterExecutions.begin(level, player, body, kind);
			return;
		}
		if ((kind == Kind.GUN || futureGun(kind)) && TaczGuns.gunSound(player, TaczGuns.gunId(player.getMainHandItem()), "fire_select", 16, 1.0F, 1.0F)) {
			// (0.15.114) the gun's own cock
			return;
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), opening(kind), SoundSource.PLAYERS, kind.stealth() ? 0.25F : 0.8F,
			0.9F + level.getRandom().nextFloat() * 0.2F);
	}

	private static void plays(MinecraftServer server) {
		if (PLAYING.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Playing>> it = PLAYING.entrySet().iterator(); it.hasNext();) {
			var e = it.next();
			Playing p = e.getValue();
			ServerPlayer player = p.player();
			LivingEntity body = p.body();
			Finish finish = of(player);
			boolean online = server.getPlayerList().getPlayer(e.getKey()) == player;
			if (finish == null || !online || !(player.level() instanceof ServerLevel level) || !player.isAlive() || Downed.isDowned(player)) {
				it.remove();
				end(player, body);
				continue;
			}
			Kind kind = finish.type();
			int t = (int) finish.at(level.getGameTime(), 0.0F);
			// (0.15.114) a crippled one stays held till it's over; a downed one that gets up is spared
			boolean present = body.isAlive() && !body.isRemoved() && body.level() == level && (!p.downed() || Downed.isDowned(body)) && !Carry.isCarried(body)
				&& player.distanceTo(body) <= MAX_DISTANCE;
			if (present && (t < kind.kill() || kind.questioning()) && ExecutionLock.broken(level, body)) {
				// (Andy, 2026-12-02) moved off your spot, or thrown off: you hit the ground, and they're spared
				it.remove();
				end(player, body);
				if (kind.questioning()) {
					questionEnded(player, body, true);
				}
				ExecutionLock.throwOff(level, player, body);
				continue;
			}
			if (t < kind.kill() && !present) {
				// (up, carried off or gone: spared)
				it.remove();
				end(player, body);
				if (kind.questioning()) {
					questionEnded(player, body, true);
				}
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.finisher.stopped", body.getDisplayName()).withStyle(ChatFormatting.GRAY));
				continue;
			}
			if (present && Prompts.missed(player, kind, t)) {
				// a prompted finisher's key missed: thrown off, and they live
				it.remove();
				end(player, body);
				Prompts.miss(level, player, body);
				continue;
			}
			// rooted where they stand, facing the body
			player.setDeltaMovement(0.0, Math.min(0.0, player.getDeltaMovement().y), 0.0);
			if (!p.downed() && body instanceof Mob mob) {
				// (0.15.114) a crippled mob, held: no crawling off, no fighting back
				mob.getNavigation().stop();
				mob.setTarget(null);
				mob.setDeltaMovement(0.0, Math.min(0.0, mob.getDeltaMovement().y), 0.0);
			}
			// (Andy, 2026-11-17: "players need more time to complete the qte finishers") a prompt that has just come up holds
			// the finisher still till its key is pressed, for at most Prompts#HOLD: the blows wait and its clock doesn't count
			boolean hold = present && Prompts.holds(player, kind, t);
			if (hold || finish.holding()) {
				player.setAttached(FINISHING, new Finish(finish.kind(), finish.start(), finish.target(), finish.held() + (hold ? 1 : 0), hold, finish.film()));
			}
			if (hold) {
				continue;
			}
			if (kind == Kind.WHIP && t == Kind.WHIP_CRACK && present) {
				// (0.15.148) the lash cracks round the neck
				level.playSound(null, body.getX(), body.getY() + 0.3, body.getZ(), SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.PLAYERS, 0.9F, 1.9F);
				level.playSound(null, body.getX(), body.getY() + 0.3, body.getZ(), SoundEvents.LEAD_TIED, SoundSource.PLAYERS, 1.0F, 1.1F);
			}
			if (kind.strike == Strike.POWER) {
				PowerFinishers.tick(level, player, body, kind, t, present);
			}
			if (kind.strike == Strike.KI) {
				// (0.18.46) the ki gathering, the film, the beam held on them
				com.jaymospowers.power.zfighter.ZFighterExecutions.tick(level, player, body, kind, t, present);
			}
			if (kind.questioning() && t == QUESTION_OPEN && present) {
				// (0.18.97) Andy: "it opens the talk menu with the relevant options"; a player held so hears it from you
				if (body instanceof ServerPlayer held) {
					// (0.18.97) Andy: "can you make one?": their own screen to answer from, and yours to ask
					held.sendOverlayMessage(Component.translatable("message.jaymospowers.finisher.questioned", player.getDisplayName()).withStyle(ChatFormatting.RED));
					PlayerQuestioning.open(player, held);
				} else {
					KingdomsQuestioning.open(player, body, kind == Kind.Q_CHOKE);
				}
			}
			if (kind.questioning() && body instanceof Mob mob) {
				// (held: they stop what they were about)
				mob.setTarget(null);
				mob.getNavigation().stop();
			}
			if (kind == Kind.Q_CHOKE && present && t >= BOW_NO_THREAT && Kind.BOW == kind(player.getMainHandItem())) {
				// (a bow's no threat that close: they throw you off and turn on you, the questioning over)
				it.remove();
				end(player, body);
				questionEnded(player, body, true);
				ExecutionLock.throwOff(level, player, body);
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.finisher.bow_no_threat", body.getDisplayName())
					.withStyle(ChatFormatting.RED));
				if (body instanceof Mob mob) {
					mob.setTarget(player);
				}
				continue;
			}
			if ((kind == Kind.Q_CHOKE || kind == Kind.KO_CHOKE) && present) {
				// (2026-12-13) held from behind, they face the way you do: nobody turns round in a choke hold to look at you
				faceAway(body, player);
			}
			if (kind.questioning() && t >= kind.length - 1 && present) {
				// (held as long as you may: you let them go)
				it.remove();
				end(player, body);
				questionEnded(player, body, true);
				continue;
			}
			boolean spared = DROP_SPARED.contains(player.getUUID());
			for (int beat : kind.beats) {
				if (t == beat && present) {
					// (a death that waits, kind#settle: the blow lands now, and they die once they've slumped or jerked)
					blow(level, player, body, kind, beat == kind.kill() && !spared && kind.settle() == 0 && !kind.knockout());
					if (kind.knockout() && beat == kind.kill() && !spared) {
						// (a takedown's knockout: they go limp, out cold, and sleep it off where they drop)
						com.jaymospowers.core.wounds.Knockout.chokedOut(level, body, player.position());
					}
				}
			}
			if (kind.settle() > 0 && t == kind.dies() && present && !spared) {
				dies(level, player, body, kind);
			}
			for (int i = 0; i < kind.after.length; i++) {
				if (t == kind.after[i]) {
					tug(level, player, body, i == kind.after.length - 1);
				}
			}
			if (t >= kind.length) {
				it.remove();
				end(player, body);
			}
		}
	}

	/** One of the finisher's blows: the sound and the gore, the body jolting; the last one is their death. */
	private static void blow(ServerLevel level, ServerPlayer player, LivingEntity body, Kind kind, boolean kill) {
		double x = body.getX(), y = body.getY() + 0.3, z = body.getZ();
		var random = level.getRandom();
		float pitch = 0.85F + random.nextFloat() * 0.3F;
		switch (kind.strike) {
			case CUT -> {
				level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, pitch * 0.8F);
				level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 0.9F, pitch);
				BladeBlood.splash(body, kill ? 12.0F : 6.0F);
			}
			case STAB -> {
				level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.9F, pitch * 1.1F);
				level.playSound(null, x, y, z, SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 0.5F, pitch * 1.3F);
				BladeBlood.splash(body, kill ? 9.0F : 4.0F);
			}
			case PIERCE -> {
				level.playSound(null, x, y, z, SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 1.0F, pitch * 0.8F);
				level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.8F, pitch * 0.9F);
				BladeBlood.splash(body, kill ? 10.0F : 6.0F);
			}
			case CRUSH -> {
				level.playSound(null, x, y, z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, kill ? 1.0F : 0.7F, pitch * 0.9F);
				level.playSound(null, x, y, z, SoundEvents.SKELETON_HURT, SoundSource.PLAYERS, 0.6F, pitch * 0.6F);
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, body.getBlockStateOn().isAir() ? Blocks.DIRT.defaultBlockState()
					: body.getBlockStateOn()), x, body.getY() + 0.05, z, kill ? 30 : 14, 0.5, 0.05, 0.5, 0.15);
				if (kill) {
					BladeBlood.crushed(body);
				} else {
					BladeBlood.blunt(body, 7.0F);
				}
			}
			case SHOT -> {
				spend(level, player, player.getMainHandItem(), kind);
				level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS, 1.0F, pitch);
				level.playSound(null, x, y, z, SoundEvents.ARROW_HIT, SoundSource.PLAYERS, 1.0F, pitch * 0.8F);
				level.sendParticles(ParticleTypes.CRIT, x, y + 0.2, z, 12, 0.2, 0.2, 0.2, 0.3);
				BladeBlood.splash(body, 6.0F);
			}
			case BOLT -> {
				spend(level, player, player.getMainHandItem(), kind);
				level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.CROSSBOW_SHOOT, SoundSource.PLAYERS, 1.0F, pitch);
				level.playSound(null, x, y, z, SoundEvents.ARROW_HIT, SoundSource.PLAYERS, 1.0F, pitch * 0.7F);
				level.sendParticles(ParticleTypes.CRIT, x, y + 0.2, z, 16, 0.2, 0.2, 0.2, 0.35);
				BladeBlood.splash(body, 7.0F);
			}
			case BLAST -> {
				ItemStack gun = player.getMainHandItem();
				if (futureGun(kind)) {
					// (0.20.100) a future gun's: a real round a shot, one-handed
					if (!futureShot(level, player, body, gun, kind, kill)) {
						return;
					}
					break;
				}
				spend(level, player, gun, kind);
				// the muzzle at arm's length toward their head, the ball's smoke into them
				Vec3 eye = player.getEyePosition();
				Vec3 head = new Vec3(x, y + 0.1, z);
				Vec3 dir = head.subtract(eye).normalize();
				Vec3 muzzle = eye.add(dir.scale(Math.min(1.0, eye.distanceTo(head) * 0.6)));
				level.sendParticles(ColorParticleOption.create(ParticleTypes.FLASH, 0xFFFFE0A0), muzzle.x, muzzle.y, muzzle.z, 1, 0.0, 0.0, 0.0, 0.0);
				level.sendParticles(ParticleTypes.FLAME, muzzle.x, muzzle.y, muzzle.z, 4, 0.05, 0.05, 0.05, 0.02);
				level.sendParticles(ParticleTypes.LARGE_SMOKE, muzzle.x, muzzle.y, muzzle.z, 10, 0.12, 0.12, 0.12, 0.03);
				for (double d = 0.0, len = muzzle.distanceTo(head); d < len; d += 0.3) {
					Vec3 at = muzzle.add(dir.scale(d));
					level.sendParticles(ParticleTypes.SMOKE, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
				}
				level.sendParticles(ParticleTypes.CRIT, x, y + 0.1, z, 14, 0.15, 0.15, 0.15, 0.3);
				String id = TaczGuns.gunId(gun);
				if (!TaczGuns.gunSound(player, id, "shoot_3p", SHOT_HEARD, 1.0F, 0.95F + random.nextFloat() * 0.1F)) {
					level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.9F, 1.7F);
					level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.CROSSBOW_SHOOT, SoundSource.PLAYERS, 1.0F, 0.6F);
				}
				if (!TaczGuns.gunSound(body, id, "flesh_hit", 16, 1.0F, 0.9F)) {
					level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.8F, pitch * 0.8F);
				}
				BladeBlood.splash(body, 10.0F);
				Shakes.around(level, muzzle, AROUND_RANGE, SHOT_AROUND_SHAKE);
			}
			// (0.18.46) a Z Fighter's: his ki, his fists
			case KI -> com.jaymospowers.power.zfighter.ZFighterExecutions.blow(level, player, body, kind, kill);
			case POWER -> PowerFinishers.blow(level, player, body, kind, kill);
			case SILENT -> {
				// a stealth kill: heard only close by (a weapon's own: StealthMoves)
				if (StealthMoves.blow(level, player, body, kind, kill, x, y, z, pitch)) {
					// (its own sound and blood)
				} else if (kind == Kind.S_BLADE || kind == Kind.SL_BLADE) {
					level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.3F, pitch * 0.8F);
					BladeBlood.splash(body, 5.0F);
				} else if (kind.knockout()) {
					// (the struggle in the hold: muffled, heard only close by)
					level.playSound(null, x, y, z, SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.35F, 0.7F + random.nextFloat() * 0.1F);
				} else if (kind == Kind.S_BLUNT || kind == Kind.SL_BLUNT) {
					level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.35F, pitch * 0.7F);
					BladeBlood.blunt(body, 4.0F);
				} else {
					level.playSound(null, x, y, z, SoundEvents.SKELETON_HURT, SoundSource.PLAYERS, 0.4F, 0.5F);
				}
			}
			case SNAP -> {
				if (kind.tear()) {
					// (the neck or the skull straining in the hands, and at the last it gives: Tears)
					Tears.blow(level, body, kind, kill);
				} else if (kill) {
					level.playSound(null, x, y, z, SoundEvents.SKELETON_HURT, SoundSource.PLAYERS, 1.0F, 0.5F);
					level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.8F, 0.6F);
				} else {
					// (0.15.114) the hold tightens: they struggle, the neck strains
					level.playSound(null, x, y, z, SoundEvents.SKELETON_HURT, SoundSource.PLAYERS, 0.35F, 0.85F + random.nextFloat() * 0.1F);
					level.playSound(null, x, y, z, SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.7F, 0.7F);
				}
			}
		}
		if (kind == Kind.ROCK) {
			// (0.17.181) stone on bone: the rock's crack, and chips of it
			level.playSound(null, x, y, z, SoundEvents.STONE_BREAK, SoundSource.PLAYERS, kill ? 1.0F : 0.8F, pitch * 0.7F);
			if (player.getMainHandItem().getItem() instanceof net.minecraft.world.item.BlockItem rock) {
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, rock.getBlock().defaultBlockState()), x, y + 0.2, z, kill ? 16 : 8,
					0.15, 0.1, 0.15, 0.1);
			}
			if (kill && !player.hasInfiniteMaterials()) {
				// (0.17.181) Andy: "the rock is used up": it breaks on the last blow
				player.getMainHandItem().shrink(1);
			}
		}
		if (kind == Kind.SLAM || kind == Kind.IMPALE || kind == Kind.SMASH) {
			// (0.15.146) Andy: "using tools like a bow or fishing rod heavily damages them"
			wear(player);
		}
		// (the body jolts with it; no damage: the last blow is the death outright)
		level.broadcastDamageEvent(body, level.damageSources().playerAttack(player));
		if (!kill) {
			Shakes.send(player, BEAT_SHAKE, body.position());
			if (body instanceof ServerPlayer victim) {
				Shakes.send(victim, BEAT_SHAKE, player.position());
			}
			return;
		}
		dies(level, player, body, kind);
	}

	/** The death itself: on the killing blow, or a little after it for a move that lets them slump or jerk first ({@link Kind#settle}). */
	private static void dies(ServerLevel level, ServerPlayer player, LivingEntity body, Kind kind) {
		Shakes.send(player, KILL_SHAKE, body.position());
		if (body instanceof ServerPlayer victim) {
			Shakes.send(victim, KILL_SHAKE, player.position());
		}
		if (kind.stealth() && !kind.sleeper()) {
			// (Dege's pick: slumped back against you, they go down at your feet: their body falls the way they're sagging)
			Vec3 back = new Vec3(player.getX() - body.getX(), 0.0, player.getZ() - body.getZ());
			if (back.lengthSqr() > 1.0E-6) {
				back = back.normalize().scale(SLUMP_FALL);
				body.setDeltaMovement(back.x, body.getDeltaMovement().y, back.z);
			}
		}
		// the last blow pushes your view in a touch (HitWeight); Fiery's impact frame belongs to this blow
		com.jaymospowers.combat.FieryCombat.event(player, "finisher", 3);
		if (kind.strike == Strike.CRUSH || kind == Kind.SLAM || kind == Kind.SMASH) {
			com.jaymospowers.combat.FieryCombat.feedback(body, "slam", 1.0F);
		}
		com.jaymospowers.combat.HitWeight.push(player, body);
		if (kind.strike == Strike.CRUSH) {
			Shakes.around(level, body.position(), AROUND_RANGE, AROUND_SHAKE);
		}
		if (bossBlow(level, player, body)) {
			return;
		}
		if ((kind == Kind.AXE || kind == Kind.K_HEAVY || StealthMoves.beheads(kind)) && Dismember.canLoseParts(body)) {
			// the head comes off first (Kitchen's corpse goes without it)
			Dismember.sever(body, Dismember.HEAD, player);
		}
		if (kind == Kind.STOMP && Dismember.canLoseParts(body)) {
			// (Andy, 2026-12-17) the last stamp caves the skull in: bone, brain matter, the helmet off
			Dismember.crushSkull(body, player);
		}
		if (kind == Kind.TEAR_HEAD) {
			// the head wrenched off, the whole spine coming out after it (always: no chance to it, as there is for a blow)
			Dismember.tearHeadWithSpine(body, player);
		} else if (kind == Kind.TEAR_SPLIT) {
			// torn down the middle, head to groin: the two halves go down to either side
			Dismember.tearInTwo(body, player);
		}
		Downed.execute(level, body, player);
		if (kind.stealth() || kind == Kind.D_HIDDEN_BLADE) {
			// (Kingdoms' Stealth experience, and Into the Dark; the hidden blade's drop kill is an assassination too)
			player.addTag(STEALTH_KILL_TAG);
		}
		if (kind.stealth()) {
			// each weapon's stealth kill is as loud as the weapon (StealthArms): heard by Kingdoms' listeners, and a loud one
			// is no Into the Dark
			// (the rock's kill uses the rock up on its last blow, before this: an empty hand would read as silent hands)
			StealthArms.Family family = kind == Kind.S_ROCK ? StealthArms.Family.ROCK : StealthArms.family(player);
			StealthArms.noise(player, family);
			if (family.loudness == StealthArms.Loudness.LOUD) {
				player.addTag(STEALTH_KILL_LOUD_TAG);
			}
		}
		// (0.18.118) now and then the blade stays in them (less, the more you've done this)
		com.jaymospowers.armory.Lodged.killingStroke(level, player, body, kind);
		if (kind.strike == Strike.CRUSH || kind == Kind.GREATSWORD || kind == Kind.S_POLEAXED
			|| com.jaymospowers.power.zfighter.ZFighterExecutions.crushes(kind)) {
			// (0.15.117) a spider under it is crushed flat: legs, no body (Kitchen); a greatsword is heavy enough too (Andy)
			com.jaymospowers.core.Crushing.mark(body);
		}
	}

	/**
	 * (0.20.100) One of a future gun's shots, one-handed: a round out of the gun (none left, and it only clicks: false), TaCZ's
	 * report for that gun, its muzzle flash, the bullet's smoke line into them, blood. The burst's first two go into the
	 * chest, the last (and the Head Shot's one) into the head.
	 */
	private static boolean futureShot(ServerLevel level, ServerPlayer player, LivingEntity body, ItemStack gun, Kind kind, boolean kill) {
		String id = TaczGuns.gunId(gun);
		var random = level.getRandom();
		if (!TaczGuns.spendRound(gun)) {
			if (!TaczGuns.gunSound(player, id, "dry_fire", 16, 1.0F, 1.0F)) {
				level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.DISPENSER_FAIL, SoundSource.PLAYERS, 0.8F, 1.6F);
			}
			return kill;
		}
		Vec3 hit = kill ? headAt(body) : body.position().add(0.0, Downed.isDowned(body) ? 0.25 : body.getBbHeight() * 0.6, 0.0);
		// (0.20.100) an untrained snap shot can go wide: into the ground beside the head, and they live
		boolean missed = kind == Kind.FUTURE_WILD && random.nextFloat() < WILD_MISS;
		if (missed) {
			double turn = random.nextFloat() * Math.PI * 2.0;
			hit = new Vec3(hit.x + Math.cos(turn) * WILD_OFF, body.getY() + 0.02, hit.z + Math.sin(turn) * WILD_OFF);
		}
		Vec3 eye = player.getEyePosition();
		Vec3 dir = hit.subtract(eye).normalize();
		Vec3 right = dir.cross(new Vec3(0.0, 1.0, 0.0));
		right = right.lengthSqr() < 1.0E-4 ? Vec3.ZERO : right.normalize();
		double side = (player.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT ? -ONE_HAND_SIDE : ONE_HAND_SIDE) * player.getScale();
		Vec3 muzzle = eye.add(dir.scale(Math.min(ONE_HAND_REACH * player.getScale(), eye.distanceTo(hit) * 0.7))).add(right.scale(side))
			.add(0.0, -ONE_HAND_DROP * player.getScale(), 0.0);
		Vec3 line = hit.subtract(muzzle);
		Vec3 along = line.normalize();
		com.jaymospowers.power.chrono.future.MuzzleFlash.execution(level, gun, muzzle, along);
		for (double d = 0.0, len = line.length(); d < len; d += 0.3) {
			Vec3 at = muzzle.add(along.scale(d));
			level.sendParticles(ParticleTypes.SMOKE, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
		}
		if (!TaczGuns.gunSound(player, id, "shoot_3p", SHOT_HEARD, 1.0F, 0.95F + random.nextFloat() * 0.1F)) {
			level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.7F, 1.9F);
		}
		if (missed) {
			// the round in the dirt: a spray of it, a ricochet's whine, and they're spared
			net.minecraft.world.level.block.state.BlockState ground = body.getBlockStateOn().isAir() ? Blocks.DIRT.defaultBlockState() : body.getBlockStateOn();
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), hit.x, hit.y, hit.z, 16, 0.08, 0.02, 0.08, 0.15);
			level.playSound(null, hit.x, hit.y, hit.z, SoundEvents.ARROW_HIT, SoundSource.PLAYERS, 0.9F, 1.6F);
			Shakes.around(level, muzzle, AROUND_RANGE, SHOT_AROUND_SHAKE * 0.5F);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.finisher.missed", body.getDisplayName()).withStyle(ChatFormatting.GRAY));
			return false;
		}
		level.sendParticles(ParticleTypes.CRIT, hit.x, hit.y, hit.z, kill ? 14 : 8, 0.12, 0.12, 0.12, 0.3);
		if (!TaczGuns.gunSound(body, id, "flesh_hit", 16, 1.0F, 0.9F + random.nextFloat() * 0.1F)) {
			level.playSound(null, hit.x, hit.y, hit.z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.8F, 0.8F);
		}
		BladeBlood.splash(body, kill ? 10.0F : 5.0F);
		Shakes.around(level, muzzle, AROUND_RANGE, kill ? SHOT_AROUND_SHAKE : SHOT_AROUND_SHAKE * 0.5F);
		return true;
	}

	/**
	 * (0.15.146) Stabbed Through's blade, stuck in them: a tug against it (flesh giving, a jolt for you), and the last one
	 * wrenches it free with a gout of blood. Heard where they died, whatever's become of the body.
	 */
	private static void tug(ServerLevel level, ServerPlayer player, LivingEntity body, boolean free) {
		double x = body.getX(), y = body.getY() + 0.3, z = body.getZ();
		float pitch = 0.85F + level.getRandom().nextFloat() * 0.3F;
		if (free) {
			level.playSound(null, x, y, z, SoundEvents.TRIDENT_RETURN, SoundSource.PLAYERS, 0.8F, pitch * 0.7F);
			level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.6F, pitch * 0.6F);
			BladeBlood.splash(body, 6.0F);
			Shakes.send(player, BEAT_SHAKE, new Vec3(x, y, z));
			return;
		}
		level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.PLAYERS, 0.7F, pitch * 0.55F);
		level.playSound(null, x, y, z, SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.6F, pitch * 0.6F);
		Shakes.send(player, BEAT_SHAKE * 0.5F, new Vec3(x, y, z));
	}

	/** What's heard as it begins: steel drawn, a bowstring, a crossbow wound, cracking knuckles. */
	private static SoundEvent opening(Kind kind) {
		return switch (kind) {
			case BOW -> SoundEvents.ARROW_SHOOT;
			case CROSSBOW -> SoundEvents.CROSSBOW_LOADING_END.value();
			case FIST, S_SNAP, SL_SNAP, S_CLAWS, S_KNUCKLES, S_BARRED, KO_CHOKE, KO_SMOTHER -> SoundEvents.ARMOR_EQUIP_LEATHER.value();
			case S_GARROTTE -> SoundEvents.ARMOR_EQUIP_CHAIN.value();
			case S_BOLT -> SoundEvents.CROSSBOW_LOADING_END.value();
			case BLUNT, STAFF, SLAM, FLAIL, SMASH, K_BLUNT -> SoundEvents.ARMOR_EQUIP_CHAIN.value();
			case K_FIST -> SoundEvents.ARMOR_EQUIP_LEATHER.value();
			case ROCK -> SoundEvents.STONE_HIT;
			case STOMP, HEAD_SMASH -> SoundEvents.ZOMBIE_AMBIENT;
			// (a raging Brute's or an orc's snarl as the hands go on the head)
			case TEAR_HEAD, TEAR_SPLIT -> SoundEvents.PIGLIN_BRUTE_ANGRY;
			case WHIP -> SoundEvents.FISHING_BOBBER_THROW;
			default -> SoundEvents.ARMOR_EQUIP_IRON.value();
		};
	}

	/** It's over (played out, or stopped): the marks off, the roots gone. */
	private static void end(ServerPlayer player, LivingEntity body) {
		Finish finish = of(player);
		if (finish != null && finish.type() == Kind.FLAIL) {
			com.jaymospowers.armory.Lash.flailThrown(player, false);
		}
		if (finish != null && finish.type().strike == Strike.KI) {
			com.jaymospowers.power.zfighter.ZFighterExecutions.end(body);
		}
		player.removeAttached(FINISHING);
		DROP_SPARED.remove(player.getUUID());
		Prompts.end(player);
		root(player, false);
		TARGETED.remove(body.getUUID());
		ExecutionLock.release(body);
		// (unrooting one that never was is nothing)
		root(body, false);
		if (SILENCED.remove(body.getUUID()) && body.isAlive()) {
			// (a stealth kill that came to nothing: their voice back)
			body.setSilent(false);
		}
	}

	private static void root(LivingEntity entity, boolean on) {
		AttributeInstance speed = entity.getAttribute(Attributes.MOVEMENT_SPEED);
		AttributeInstance jump = entity.getAttribute(Attributes.JUMP_STRENGTH);
		if (on) {
			if (speed != null) {
				speed.addOrUpdateTransientModifier(new AttributeModifier(ROOT_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			}
			if (jump != null) {
				jump.addOrUpdateTransientModifier(new AttributeModifier(JUMP_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			}
		} else {
			if (speed != null) {
				speed.removeModifier(ROOT_ID);
			}
			if (jump != null) {
				jump.removeModifier(JUMP_ID);
			}
		}
	}
}
