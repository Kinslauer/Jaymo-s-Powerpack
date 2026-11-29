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
 * {@link #HOLD_TICKS} and you finish them: one move per kind of weapon in your main hand ({@link Kind}), read off the
 * item's tags and name, so a weapon forged at the Tool Station or another mod's falls in with its kind.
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
 * the main hand, the hold is a weapon's ({@link #HOLD_TICKS}, no Executioner: the suit is the weapon) and plays
 * one of {@code WebExecutions}' moves instead of the neck snap; its own attachment counts as {@link #busy} and
 * {@link #targeted} here, so the roots, the camera and the body lying still are shared.
 * <p>
 * (0.17.7) Andy: "maybe execution should be on left click hold for 1.5s to confirm?", then "change it to shift + m1 hold. This
 * is so it doesnt interfere with z fighters". It is: <b>sneak + hold attack</b> on someone
 * downed or crippled for {@link #HOLD_TICKS}, any weapon and bare hands alike (the neck snap still only at the head; the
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
 * bars under the crosshair ({@link Charge}) in place of the action-bar dots; the third filled, it plays. Sneak + a double
 * click on them fills it at once ({@link Rush}): the same checks, only no wait, and the kill (questioning still takes the hold).
 * Andy: "you must sneak and double click + hold, now releasing the hold before the execution kills, will cancel it": the
 * double click's execution goes on only while its second press is held ({@link Playing#held}); let go before the killing
 * blow and it's off, the body spared.
 */
public final class Finishers {
	/** (0.17.7) How long attack is held on the downed before a finisher begins (ticks; Andy's 1.5 s), and when its bar shows (a click is just a blow). */
	public static final int HOLD_TICKS = 30, BAR_AFTER = 6;
	/** (0.17.7) Held at the wrong end for the neck snap: the reminder comes this often (ticks). */
	static final int HEAD_HINT_EVERY = 20;
	/** (0.15.110) The Combat Arts perk (Jaymo's Kingdoms) that unlocks every weapon's finisher; bare hands need none. */
	static final String UNLOCK_PERK = "executioner";
	/** How far they may be from you for it to go on (blocks, past your reach for the use). */
	static final double SLACK = 1.0, MAX_DISTANCE = 4.0;
	/**
	 * (0.19.78) Andy: "it should be 3 bars that fill, and once the third is filled the execution plays, it should take about
	 * the same time as before, just gives more certainty". The hold's {@link #HOLD_TICKS} drawn as this many bars under the
	 * crosshair ({@link Charge}, {@code FinisherClient}), each a third of it.
	 */
	public static final int HOLD_BARS = 3;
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
	/**
	 * (0.18.97) Question or kill: once the hold is full, how far you turn your view to choose (degrees: left questions,
	 * right kills), and how long the choice waits before you're taken to have thought better of it (ticks).
	 */
	public static final float CHOOSE_DEGREES = 14.0F;
	static final int CHOOSE_TICKS = 100;
	/** (0.18.97) How long you may hold someone for questioning (ticks), and when their talk opens (once the pose has settled). */
	public static final int QUESTION_TICKS = 20 * 60;
	static final int QUESTION_OPEN = 10;
	/**
	 * (0.18.97) Kingdoms' perks that let you question the downed (any one): Strength's Rough Questions, Stealth's Quiet Word,
	 * Will's Interrogation. Andy: "it should be early on the tree, and available in stealth and strength as well".
	 */
	static final String ROUGH_PERK = "rough_questions", QUIET_PERK = "quiet_word", WILL_PERK = "interrogation";
	/** (0.18.97) Quiet Word's choke hold: how far round behind them you must be (degrees off the way they face). */
	static final float BEHIND_DEGREES = 110.0F;
	/**
	 * The stealth kill, everyone's ({@link #stealthKind}): sneak + a click of attack while the prompt shows it ({@link
	 * Click}; Andy, 2026-11-29, it was a hold) from behind ({@link #BEHIND_DEGREES}) on one on their feet who hasn't noticed
	 * you, a weapon or bare hands (Andy: "the kill should be unlocked"), and they die where they stand, quietly. The biggest
	 * one it takes at each rank of Kingdoms' Bigger Game: most health, tallest and widest (blocks). Into the Dark is
	 * Kingdoms' own.
	 */
	static final float[] STEALTH_HEALTH = {40.0F, 80.0F, 150.0F};
	static final float[] STEALTH_HEIGHT = {2.5F, 3.2F, 4.2F}, STEALTH_WIDTH = {1.0F, 1.6F, 2.2F};
	/**
	 * Andy (2026-11-29): "Sneak right click should be the new stealth takedown bind, and only accesible when the prompt shows
	 * ... Shift right click can be non lethal, and shift left click a stealth kill ... the takedown goes for anyone unseen
	 * behind an enemy". How long the takedown leaves them out cold (ticks).
	 */
	static final int TAKEDOWN_OUT_TICKS = 1200;
	/** The Kingdoms (Stealth, Rogue's Arts) perk that betters it. */
	static final String BIGGER_GAME = "bigger_game";
	/** Put on the player for each stealth kill, for Kingdoms (its Stealth experience and Into the Dark); taken off as it's read. */
	public static final String STEALTH_KILL_TAG = "jaymospowers_stealth_kill";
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
		/** Bare hands: both on the head from behind, one sharp twist, and them let down. */
		S_SNAP(26, new int[] {14}, Strike.SILENT),
		/**
		 * The stealth takedown, nobody dies of it ({@link #takedownable}): an arm hooked round the throat from behind, held
		 * till they go limp, and them let down out cold ({@link #TAKEDOWN_OUT_TICKS}). Its one beat is the knockout.
		 */
		S_TAKEDOWN(30, new int[] {24}, Strike.SILENT),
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
		SMASH(16, new int[] {7}, Strike.CRUSH);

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

		/** (0.18.97) One of the questioning holds: nobody dies of it. */
		public boolean questioning() {
			return this.strike == Strike.HOLD;
		}

		/** One of the stealth kills: taken standing, from behind. */
		public boolean stealth() {
			return this.strike == Strike.SILENT;
		}

		/** One of the drop attacks ({@link DropAttacks}): played astride one just landed on. */
		public boolean drop() {
			return this.name().startsWith("D_");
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
	 * it still in all ({@link Prompts#HOLD}), and whether one holds it now. Synced to everyone, not saved.
	 */
	public record Finish(int kind, long start, int target, int held, boolean holding) {
		public static final StreamCodec<ByteBuf, Finish> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Finish::kind,
			ByteBufCodecs.VAR_LONG, Finish::start, ByteBufCodecs.VAR_INT, Finish::target, ByteBufCodecs.VAR_INT, Finish::held,
			ByteBufCodecs.BOOL, Finish::holding, Finish::new);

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
		/** (0.18.97) When the choice (question or kill) was put to them, or -1 while the hold still fills. */
		long choosing = -1L;
		/** (0.19.78) A double click filled it at once: it stands though attack is let go, and ends if it can't go on. */
		boolean rushed;
		/** A single click ({@link Click}) filled it: it plays out though attack is already let go. */
		boolean tapped;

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
	 * (0.19.78) Client → server: attack was double-clicked on this entity (its id): fill the hold at once. -1: the double
	 * click's press was let go (before the kill, that calls the execution off).
	 */
	public record Rush(int target) implements CustomPacketPayload {
		public static final Type<Rush> TYPE = new Type<>(JaymosPowers.id("finisher_rush"));
		public static final StreamCodec<ByteBuf, Rush> CODEC = ByteBufCodecs.VAR_INT.map(Rush::new, Rush::target);

		@Override
		public Type<Rush> type() {
			return TYPE;
		}
	}

	/**
	 * Client → server: one click on this entity (its id), sent only while the context prompt shows it (Andy, 2026-11-29:
	 * "only accesible when the prompt shows, so there arent mis inputs"). {@code lethal}: attack, the execution of someone
	 * down or, sneaking, the stealth kill; else use, sneaking: the stealth takedown.
	 */
	public record Click(int target, boolean lethal) implements CustomPacketPayload {
		public static final Type<Click> TYPE = new Type<>(JaymosPowers.id("finisher_click"));
		public static final StreamCodec<ByteBuf, Click> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Click::target,
			ByteBufCodecs.BOOL, Click::lethal, Click::new);

		@Override
		public Type<Click> type() {
			return TYPE;
		}
	}

	/**
	 * (0.19.78) Server → client: the hold on this body (entity id) has run this many ticks of {@link #HOLD_TICKS}, sent each
	 * tick it fills; the client draws it as {@link #HOLD_BARS} bars. A choke hold is {@code choke}.
	 */
	public record Charge(int target, int held, boolean choke) implements CustomPacketPayload {
		public static final Type<Charge> TYPE = new Type<>(JaymosPowers.id("finisher_charge"));
		public static final StreamCodec<ByteBuf, Charge> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Charge::target,
			ByteBufCodecs.VAR_INT, Charge::held, ByteBufCodecs.BOOL, Charge::choke, Charge::new);

		@Override
		public Type<Charge> type() {
			return TYPE;
		}
	}

	/** (0.18.97) Server → client: the hold on this body is full; question (turn left) or kill (turn right). -1: the choice is gone. */
	public record Choose(int target) implements CustomPacketPayload {
		public static final Type<Choose> TYPE = new Type<>(JaymosPowers.id("finisher_choose"));
		public static final StreamCodec<ByteBuf, Choose> CODEC = ByteBufCodecs.VAR_INT.map(Choose::new, Choose::target);

		@Override
		public Type<Choose> type() {
			return TYPE;
		}
	}

	/** (0.18.97) Client → server: what was chosen for the body (entity id): question them, or kill them. */
	public record Pick(int target, boolean question) implements CustomPacketPayload {
		public static final Type<Pick> TYPE = new Type<>(JaymosPowers.id("finisher_pick"));
		public static final StreamCodec<ByteBuf, Pick> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Pick::target, ByteBufCodecs.BOOL,
			Pick::question, Pick::new);

		@Override
		public Type<Pick> type() {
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

	/** A finisher playing: who, on whom. */
	/** A finisher playing; (0.19.78) {@code held}: begun by a double click, and only goes on while that click is held. */
	private static final class Playing {
		final ServerPlayer player;
		final LivingEntity body;
		final boolean downed;
		boolean held;
		/** (0.19.78) The double click's press was let go before the kill. */
		boolean released;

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
		// (0.19.78) the three bars, and the double click that fills them at once
		PayloadTypeRegistry.serverboundPlay().register(Rush.TYPE, Rush.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Rush.TYPE, (payload, ctx) -> rushed(ctx.player(), payload.target()));
		// one click: the execution, the stealth kill, the stealth takedown
		PayloadTypeRegistry.serverboundPlay().register(Click.TYPE, Click.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Click.TYPE, (payload, ctx) -> struck(ctx.player(), payload.target(), payload.lethal()));
		PayloadTypeRegistry.clientboundPlay().register(Charge.TYPE, Charge.CODEC);
		// (0.18.97) question or kill
		PayloadTypeRegistry.clientboundPlay().register(Choose.TYPE, Choose.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Pick.TYPE, Pick.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Pick.TYPE, (payload, ctx) -> picked(ctx.player(), payload.target(), payload.question()));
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
			plays(server);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HOLDING.clear();
			PLAYING.clear();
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
		return player.hasAttached(FINISHING) || com.jaymospowers.power.web.WebExecutions.busy(player);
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
	public static @Nullable Kind move(Player player, ItemStack stack) {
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

	/**
	 * (0.15.114) Whether {@code body} is down for a finisher: downed, or (Andy: "crippled enemies should be executable too")
	 * crippled, off its feet: Darktide's crawl, both legs broken ({@link Breaks#crawlOnly}), or a leg cut off. (0.18.71) Or
	 * tripped by a bolas, face down with its legs bound ({@code Tripped}).
	 */
	public static boolean helpless(LivingEntity body) {
		return Downed.isDowned(body) || DarktideStatus.crippled(body) || Breaks.crawlOnly(body) || com.jaymospowers.core.wounds.Tripped.tripped(body)
			|| (Dismember.missing(body) & (Dismember.LEFT_LEG | Dismember.RIGHT_LEG)) != 0;
	}

	/** Whether {@code player} may finish {@code body}: downed, not themselves, not someone's tamed animal, and not already being finished. */
	public static boolean finishable(Player player, Entity entity) {
		return entity instanceof LivingEntity body && body != player && body.isAlive() && (helpless(body) || Prompts.open(body)) && !Carry.isCarried(body)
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
		if (id < 0 && held != null && held.rushed) {
			// (0.19.78) the double click's second press may already be let go: the rushed hold goes on regardless
			return;
		}
		if (player.level().getEntity(id) instanceof LivingEntity body && body != player) {
			HOLDING.put(player.getUUID(), new Hold(body, player.level().getGameTime()));
		} else {
			HOLDING.remove(player.getUUID());
		}
	}

	/**
	 * (0.19.78) Andy: "maybe we try a double left click as the override". Sneak + a double click on someone you could finish
	 * fills the hold at once: the same checks as a full hold (in reach, sneaking, at the head for the neck snap, the choice
	 * to question), only no wait.
	 */
	private static void rushed(ServerPlayer player, int id) {
		if (id < 0) {
			// (0.19.78) Andy: "you must sneak and double click + hold, now releasing the hold before the execution kills, will cancel it"
			Hold waiting = HOLDING.get(player.getUUID());
			if (waiting != null && waiting.rushed) {
				HOLDING.remove(player.getUUID());
			}
			Playing playing = PLAYING.get(player.getUUID());
			if (playing != null && playing.held) {
				playing.released = true;
			}
			return;
		}
		if (player.isSpectator() || Downed.isDowned(player) || busy(player)
			|| !(player.level().getEntity(id) instanceof LivingEntity body) || body == player) {
			return;
		}
		Hold held = HOLDING.get(player.getUUID());
		if (held == null || held.body != body) {
			held = new Hold(body, 0L);
			HOLDING.put(player.getUUID(), held);
		}
		if (held.choosing < 0L) {
			held.start = player.level().getGameTime() - HOLD_TICKS;
			held.rushed = true;
		}
	}

	/**
	 * One click ({@link Click}) on {@code id}: someone down for it is executed at once (the same checks as a full hold, no
	 * choice to question: that stays the hold's); sneaking, one on their feet who never saw you is the stealth kill
	 * ({@code lethal}) or the takedown.
	 */
	private static void struck(ServerPlayer player, int id, boolean lethal) {
		if (player.isSpectator() || Downed.isDowned(player) || busy(player) || !(player.level() instanceof ServerLevel level)
			|| !(level.getEntity(id) instanceof LivingEntity body) || body == player || !player.isWithinEntityInteractionRange(body, SLACK)) {
			return;
		}
		if (!lethal) {
			if (player.isShiftKeyDown() && takedownable(player, body) && unaware(player, body)) {
				HOLDING.remove(player.getUUID());
				begin(level, player, body, Kind.S_TAKEDOWN);
			}
			return;
		}
		if (finishable(player, body)) {
			Hold hold = new Hold(body, level.getGameTime() - HOLD_TICKS);
			hold.rushed = true;
			hold.tapped = true;
			HOLDING.put(player.getUUID(), hold);
			return;
		}
		Kind kind = stealthKind(player);
		if (kind != null && player.isShiftKeyDown() && stealthKillable(player, body) && unaware(player, body)) {
			HOLDING.remove(player.getUUID());
			begin(level, player, body, kind);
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
			if (player.isShiftKeyDown() && player.isWithinEntityInteractionRange(hold.body, SLACK) && !finishable(player, hold.body)
				&& quickKillable(player, hold.body) && move(player, player.getMainHandItem()) != null
				&& com.jaymospowers.combat.HitStreak.fell(level, player, hold.body)) {
				hold.start = now - HOLD_TICKS;
				hold.rushed = true;
			}
			// (0.18.97) Quiet Word: one on their feet who hasn't noticed you, taken from behind
			// (Andy, 2026-11-20: "Holding left click should execute period, ive found it isnt intuitive enough right now for new
			// players") on someone down, a hold of attack is the execution with no sneak; taking one on their feet from behind
			// (and the hit streak's quick kill, above) still wants sneak, so a held swing in a fight stays a swing
			boolean choke = player.isShiftKeyDown() && !finishable(player, hold.body) && chokeable(player, hold.body) && unaware(player, hold.body);
			// (the stealth kill is a click now, not this hold: struck)
			if (!player.isWithinEntityInteractionRange(hold.body, SLACK) || !finishable(player, hold.body) && !choke) {
				// (still on their feet, or not yet in reach: it counts from when they're down in front of you)
				if (hold.rushed) {
					// ((0.19.78) a double click that came to nothing: no hold left to count)
					it.remove();
					continue;
				}
				hold.start = now;
				continue;
			}
			if (choke) {
				if (now - hold.start >= HOLD_TICKS) {
					it.remove();
					begin(level, player, hold.body, Kind.Q_CHOKE);
				} else {
					ServerPlayNetworking.send(player, new Charge(hold.body.getId(), (int) (now - hold.start), true));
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
				if (hold.rushed) {
					it.remove();
					continue;
				}
				hold.start = now;
				continue;
			}
			if (hold.rushed && bare && (com.jaymospowers.core.wounds.Malfunction.is(hold.body) || !atHead(player, hold.body))) {
				// ((0.19.78) a double click in the wrong place: the reminder, and no hold left over)
				it.remove();
				player.sendOverlayMessage(Component.translatable(com.jaymospowers.core.wounds.Malfunction.is(hold.body)
					? "message.jaymospowers.finisher.machine" : "message.jaymospowers.finisher.head", hold.body.getDisplayName()).withStyle(ChatFormatting.GRAY));
				continue;
			}
			if (bare && com.jaymospowers.core.wounds.Malfunction.is(hold.body)) {
				// (0.19.32) a machine has no neck to snap: only a weapon finishes it
				if ((now - hold.start) % HEAD_HINT_EVERY == BAR_AFTER) {
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.finisher.machine", hold.body.getDisplayName()).withStyle(ChatFormatting.GRAY));
				}
				continue;
			}
			if (bare && !atHead(player, hold.body)) {
				// (0.15.146) the neck snap is done kneeling at their head
				if ((now - hold.start) % HEAD_HINT_EVERY == BAR_AFTER) {
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.finisher.head", hold.body.getDisplayName()).withStyle(ChatFormatting.GRAY));
				}
				continue;
			}
			long held = now - hold.start;
			// ((0.19.78) a double click is the kill: questioning takes the full hold, and the turn to choose)
			if (held >= HOLD_TICKS && hold.choosing < 0L && !hold.rushed && mayQuestion(player, hold.body)) {
				// (0.18.97) Andy: "holding right click for the execution now has you select either question or kill dragging
				// either left or right": the hold's full; the client shows the choice and says which way you turned
				hold.choosing = now;
				ServerPlayNetworking.send(player, new Choose(hold.body.getId()));
				continue;
			}
			if (hold.choosing >= 0L) {
				if (now - hold.choosing > CHOOSE_TICKS) {
					// (you thought better of it)
					it.remove();
					ServerPlayNetworking.send(player, new Choose(-1));
				}
				continue;
			}
			if (held >= HOLD_TICKS) {
				it.remove();
				kill(level, player, hold.body);
				Playing playing = PLAYING.get(player.getUUID());
				if (hold.rushed && !hold.tapped && playing != null && playing.body == hold.body) {
					// (0.19.78) the double click's: it plays only while that click is held
					playing.held = true;
				}
				continue;
			}
			// (0.19.78) the three bars, from the first tick: the client draws them
			ServerPlayNetworking.send(player, new Charge(hold.body.getId(), (int) held, false));
		}
	}

	/** The kill the hold was for: the suit's, a Z Fighter's, or the move for what's in hand. */
	private static void kill(ServerLevel level, ServerPlayer player, LivingEntity body) {
		ItemStack stack = player.getMainHandItem();
		boolean suit = stack.isEmpty() && com.jaymospowers.power.web.WebExecutions.applies(player);
		if (suit) {
			com.jaymospowers.power.web.WebExecutions.begin(level, player, body);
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
		if (stack.isEmpty() && com.jaymospowers.core.wounds.UndeadFortitude.zombie(body)) {
			// a zombie, bare-handed: the stamp, the head on the ground, or the neck snap, at random
			int pick = level.getRandom().nextInt(3);
			begin(level, player, body, pick == 0 ? Kind.STOMP : pick == 1 ? Kind.HEAD_SMASH : Kind.FIST);
			return;
		}
		// (0.15.146) without Executioner, everyone's basic move; (0.15.114) with it, a bow with nothing to shoot slams
		Kind kind = move(player, stack);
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
	 * (0.18.97) Whether the full hold on {@code body} puts the choice to {@code player}: Andy, "you can question downed
	 * humanoids, unlocked in the tree ... goblins, orcs and players count". Kingdoms' Interrogation perk (Will); a player
	 * always can be questioned, and the rest only if Kingdoms says they can talk ({@code Questioning.questionable}).
	 */
	static boolean mayQuestion(ServerPlayer player, LivingEntity body) {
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
		if (!(entity instanceof LivingEntity body) || body instanceof Player || !body.isAlive() || helpless(body) || targeted(body) || Carry.isCarried(body)
			|| !KingdomsQuestioning.questionable(body) || !questionPerk(player, QUIET_PERK)) {
			return false;
		}
		// (a weapon in hand: the choke hold is the empty hand's; an empty hand's click is still the stealth kill)
		if (!player.getMainHandItem().isEmpty() && stealthKind(player) != null) {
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
	 * ({@link #move}: a club, a bow, a gun, a tool that wears) {@link Kind#S_BLUNT}, bare hands {@link Kind#S_SNAP}; null
	 * with a torch or a loaf. No Executioner, no perk: it's everyone's.
	 */
	public static @Nullable Kind stealthKind(Player player) {
		ItemStack stack = player.getMainHandItem();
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

	/** {@code player}'s rank of a Kingdoms perk by key (0 without Kingdoms). */
	static int perkRank(Player player, String key) {
		if (KINGDOMS_RANK == null) {
			return 0;
		}
		try {
			return (int) KINGDOMS_RANK.invoke(null, player, key);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return 0;
		}
	}

	/**
	 * Whether {@code player} could take {@code entity} with a stealth kill from where they stand (sneaking aside, which the
	 * hold asks for): a monster or a person (not a player, an animal, a boss or someone's pet), on their feet, awake and not
	 * riding, small enough for Bigger Game's rank, with {@code player} behind them and something in hand that kills
	 * ({@link #stealthKind}). Also asked on the client, so the hold doesn't swing at them; the server asks {@link #unaware} too.
	 */
	public static boolean stealthKillable(Player player, Entity entity) {
		if (!(entity instanceof Mob body) || !body.isAlive() || helpless(body) || targeted(body) || Carry.isCarried(body) || body.isSleeping()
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
		return behind(player, body);
	}

	/**
	 * Whether {@code player} could take {@code entity} down from where they stand with the stealth takedown ({@link
	 * Kind#S_TAKEDOWN}; sneaking aside, which the click asks for): anyone's, with anything in hand. The same people as the
	 * stealth kill (a monster or a person on their feet, awake, not riding, not a boss or someone's pet), any size that can
	 * be laid out cold ({@link Downed#downable}, {@link Downed#stunnable}), with {@code player} behind them. Also asked on
	 * the client for the prompt; the server asks {@link #unaware} too.
	 */
	public static boolean takedownable(Player player, Entity entity) {
		return entity instanceof Mob body && body.isAlive() && !helpless(body) && !targeted(body) && !Carry.isCarried(body) && !body.isSleeping()
			&& !body.isPassenger() && !com.jaymospowers.core.wounds.Mortality.boss(body) && !(body instanceof TamableAnimal tame && tame.isTame())
			&& (body instanceof net.minecraft.world.entity.monster.Enemy || Carry.isVillager(body) || DarktideStatus.humanoid(body))
			&& (Downed.downable(body) || Downed.stunnable(body)) && !swornFaceToFace(player) && behind(player, body);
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

	/** (0.18.97) {@code body} hasn't noticed {@code player}: not after them, and not hurt by them lately. */
	static boolean unaware(Player player, LivingEntity body) {
		return !(body instanceof Mob mob && mob.getTarget() == player) && body.getLastHurtByMob() != player;
	}

	/** (0.18.97) A questioning is over, however it ended: Kingdoms remembers it, and a player's screens close. */
	private static void questionEnded(ServerPlayer player, LivingEntity body, boolean spared) {
		KingdomsQuestioning.ended(player, body, spared);
		PlayerQuestioning.ended(player, body);
	}

	/** (0.18.97) The client's pick for the body it was asked about: question or kill. */
	private static void picked(ServerPlayer player, int target, boolean question) {
		Hold hold = HOLDING.get(player.getUUID());
		if (hold == null || hold.choosing < 0L || hold.body.getId() != target || !(player.level() instanceof ServerLevel level)
			|| !hold.body.isAlive() || !finishable(player, hold.body)) {
			return;
		}
		HOLDING.remove(player.getUUID());
		if (question) {
			begin(level, player, hold.body, questioner(player));
		} else {
			kill(level, player, hold.body);
		}
	}

	/** (0.18.97) How {@code player} holds someone for questioning, by what's in hand. */
	static Kind questioner(Player player) {
		ItemStack stack = player.getMainHandItem();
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

	private static void begin(ServerLevel level, ServerPlayer player, LivingEntity body, Kind kind) {
		player.setAttached(FINISHING, new Finish(kind.ordinal(), level.getGameTime(), body.getId(), 0, false));
		PLAYING.put(player.getUUID(), new Playing(player, body, Downed.isDowned(body)));
		TARGETED.put(body.getUUID(), player.getUUID());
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
			if (p.released && t < kind.kill() && !kind.questioning()) {
				// (0.19.78) the double click let go before the kill: called off, they're spared
				it.remove();
				end(player, body);
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.finisher.called_off", body.getDisplayName()).withStyle(ChatFormatting.GRAY));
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
				player.setAttached(FINISHING, new Finish(finish.kind(), finish.start(), finish.target(), finish.held() + (hold ? 1 : 0), hold));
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
			if (kind.questioning() && t >= kind.length - 1 && present) {
				// (held as long as you may: you let them go)
				it.remove();
				end(player, body);
				questionEnded(player, body, true);
				continue;
			}
			for (int beat : kind.beats) {
				if (t == beat && present && kind == Kind.S_TAKEDOWN) {
					takenDown(level, player, body);
				} else if (t == beat && present) {
					blow(level, player, body, kind, beat == kind.kill() && !DROP_SPARED.contains(player.getUUID()));
				}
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

	/** The takedown's beat ({@link Kind#S_TAKEDOWN}): they go limp in the hold, out cold, and nobody near hears much. */
	private static void takenDown(ServerLevel level, ServerPlayer player, LivingEntity body) {
		level.playSound(null, body.getX(), body.getEyeY(), body.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.5F, 0.7F);
		level.playSound(null, body.getX(), body.getEyeY(), body.getZ(), SoundEvents.PLAYER_BREATH, SoundSource.PLAYERS, 0.3F, 0.6F);
		Downed.knockOut(level, body, TAKEDOWN_OUT_TICKS, true, "message.jaymospowers.takedown.out");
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
				// a stealth kill: heard only close by
				if (kind == Kind.S_BLADE) {
					level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.3F, pitch * 0.8F);
					BladeBlood.splash(body, 5.0F);
				} else if (kind == Kind.S_BLUNT) {
					level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.35F, pitch * 0.7F);
					BladeBlood.blunt(body, 4.0F);
				} else {
					level.playSound(null, x, y, z, SoundEvents.SKELETON_HURT, SoundSource.PLAYERS, 0.4F, 0.5F);
				}
			}
			case SNAP -> {
				if (kill) {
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
		Shakes.send(player, kill ? KILL_SHAKE : BEAT_SHAKE, body.position());
		if (body instanceof ServerPlayer victim) {
			Shakes.send(victim, kill ? KILL_SHAKE : BEAT_SHAKE, player.position());
		}
		if (!kill) {
			return;
		}
		if (kind.strike == Strike.CRUSH) {
			Shakes.around(level, body.position(), AROUND_RANGE, AROUND_SHAKE);
		}
		if (kind == Kind.AXE && Dismember.canLoseParts(body)) {
			// the head comes off first (Kitchen's corpse goes without it)
			Dismember.sever(body, Dismember.HEAD, player);
		}
		Downed.execute(level, body, player);
		if (kind.stealth() || kind == Kind.D_HIDDEN_BLADE) {
			// (Kingdoms' Stealth experience, and Into the Dark; the hidden blade's drop kill is an assassination too)
			player.addTag(STEALTH_KILL_TAG);
		}
		// (0.18.118) now and then the blade stays in them (less, the more you've done this)
		com.jaymospowers.armory.Lodged.killingStroke(level, player, body, kind);
		if (kind.strike == Strike.CRUSH || kind == Kind.GREATSWORD || com.jaymospowers.power.zfighter.ZFighterExecutions.crushes(kind)) {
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
			case FIST, S_SNAP -> SoundEvents.ARMOR_EQUIP_LEATHER.value();
			case BLUNT, STAFF, SLAM, FLAIL, SMASH -> SoundEvents.ARMOR_EQUIP_CHAIN.value();
			case ROCK -> SoundEvents.STONE_HIT;
			case STOMP, HEAD_SMASH -> SoundEvents.ZOMBIE_AMBIENT;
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
