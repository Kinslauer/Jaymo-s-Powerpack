package com.jaymospowers.power.chrono;

import com.jaymospowers.core.AbilityPower;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Fate;
import com.jaymospowers.core.Powers;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;

/**
 * Time Flow, the mode (Z) of a Timeless (ascended) Chrono: free-flowing combat, the way a
 * brawler fights a crowd. Time bends around the fight.
 * <ul>
 * <li><b>Strikes:</b> attack toward an enemy (within {@link #RANGE}, roughly where you look) and you're carried to it:
 * a jab, hook or uppercut up close, a lunging punch from further, a flying kick from far. Each landed blow raises the
 * combo, and the combo raises the damage.</li>
 * <li><b>Counters:</b> an enemy's blow doesn't land at once. Time holds it for {@link #PARRY_WINDOW} ticks, a diamond with
 * your guard key in it over the attacker ({@link #MARKS}; others see a white flash); press it inside that window (or just before the blow) and you counter it: the blow is
 * turned aside and they're struck and staggered. Every blow held at that moment is countered together.</li>
 * <li><b>The mark comes with the wind-up</b> (docs/Crowd-Fights-Plan.md, step 2): a blow told to you as it winds up
 * ({@link #coming}, from {@code IncomingBlows}) is marked from then, the mark's edge running out over the wind-up and the
 * hold together; the key answers it in the wind-up's last {@link #PARRY_AHEAD} ticks, and the blow is never held.</li>
 * <li><b>Red asks for something else</b> (step 3; Andy: yes): a red blow (one that can't be parried) is marked with a red
 * crown and your Dodge key. The guard key leaves it; the Dodge key answers it ({@link #slip}) and slips you round to its back.</li>
 * <li><b>Counter to counter</b> (step 5): within {@link #NEXT_TICKS} of a counter, with another blow winding up at you from
 * within {@link #NEXT_REACH}, the guard key answers it at once and the counter carries you to its attacker, if the way there
 * is safe footing ({@link #safeWay}).</li>
 * <li><b>The loop:</b> no blow shoves: each stuns ({@link #STUN_TICKS}, refreshed each blow: a mob's AI and movement
 * stop, a player's movement keys go dead and no attack of theirs starts or lands), round and round; only counters and the barrage's last punch throw. Andy
 * (2026-11-30): "time flow should infinite loop as well"; players "have an evasive meter ... thats how players can break
 * combos". Each blow fills the struck player's meter (Combo Clash's), and the dodge key with it full breaks the stun
 * ({@link #escape}). Without Combo Clash there's no meter, so for a player every {@link #SET_SIZE}th blow still throws.</li>
 * <li><b>Counter variants:</b> against a single attacker the counter is one of six longer moves: {@link #CIRCLE} (round to its back, then the blow), {@link #SLIP} (sidestep, then a body blow),
 * {@link #DEFLECT} (one of {@link #DEFLECTS} arm parries, the attacker staggers, then the riposte), {@link #VAULT}
 * (over its head, then a hammer fist from behind), {@link #SWEEP} (drop and spin, its legs swept, then a rising palm
 * that launches it) or {@link #THROW} (catch the arm, turn in, and throw it over your shoulder).</li>
 * <li><b>Locked animations:</b> a counter plays through before you can strike again; only another counter (a blow
 * held on you mid-move, answered) cuts it short. Counters in quick succession ({@link #CHAIN_TICKS}), or against several
 * attackers at once, also knock everything in a short cone in front of you away.</li>
 * <li><b>Barrage:</b> C in Time Flow locks onto the enemy you look at for a flurry of {@link #BARRAGE_PUNCHES} punches
 * (only a counter breaks it off); the last one knocks everything in front of you away.</li>
 * <li><b>Intangible (0.11.40):</b> every right-click counter that lands leaves you intangible for {@link #INTANGIBLE_TICKS}:
 * blows pass straight through you. One that does flashes your screen red and puts a Space cue over your head for
 * {@link #DODGE_TICKS}: press Space and you answer it with {@link #SPIN}, a spinning kick that throws everything around
 * you away. Space again during or just after it ({@link #FOLLOW_TICKS}) spends one of the {@link #ROLL_CHARGES} roll
 * charges you get each time you enter Time Flow on {@link #PUSH}: both arms pushed out, and time stops all round you
 * (a Stasis Field where you stand).</li>
 * <li>Getting hit for real, or {@link #COMBO_TIMEOUT} without a blow, ends the combo.</li>
 * </ul>
 * The client finds the target and carries you there (movement is the client's); the server checks it and lands the
 * blow when it's due.
 */
public final class ChronoFlow {
	/** How far a strike reaches for its target (blocks), and how far the blow lands from (with slack for lag). */
	public static final double RANGE = 9.0, HIT_REACH = 3.8;
	/** Distance bands: up close a plain blow; then a lunge; beyond that a flying kick. */
	public static final double CLOSE = 2.4, MID = 5.0;
	/** Styles (animations): close blows, the lunge, the flying kick, the counter, Chrono Punch's quick jabs, and its Time Flow barrage. */
	public static final int JAB = 0, HOOK = 1, UPPERCUT = 2, LUNGE = 3, KICK = 4, COUNTER = 5, RAPID = 6, BARRAGE = 7, SPIN = 8, PUSH = 9;
	/** The barrage (C in Time Flow): this many punches, one every so many ticks, at the target it locked onto (in reach of it). */
	public static final int BARRAGE_PUNCHES = 10, BARRAGE_EVERY = 2;
	/** How long each style's animation runs, and when its blow lands (ticks). */
	public static final int[] DURATION = {6, 7, 8, 9, 12, 10, 3, BARRAGE_PUNCHES * BARRAGE_EVERY, 14, 14};
	public static final int[] HIT_AT = {2, 3, 4, 5, 8, 4, 1, 0, 6, 5};
	/** Each style's damage (before the combo): low, so a zombie takes eight or nine blows from a fresh combo. */
	static final float[] DAMAGE = {1.5F, 1.75F, 2.0F, 2.0F, 2.5F, 2.5F, 0.0F, 0.0F, 4.0F, 0.0F};
	/** (0.11.40) After a right-click counter you're intangible this long; a blow through you opens the Space cue this long. */
	public static final int INTANGIBLE_TICKS = 40, DODGE_TICKS = 20;
	/** Roll charges on entering Time Flow: each time stop after a Space counter spends one. */
	public static final int ROLL_CHARGES = 3;
	/** (0.15.5) Golden feathers a time-bender holds ({@code stamina.Feathers}; half-feathers: two more dodges). */
	public static final int DODGE_BONUS = 12;
	/** The time stop follows the Space counter: Space again while it plays or this many ticks after. */
	public static final int FOLLOW_TICKS = 12;
	/** The time stop's Stasis Field lasts this many times as long as G's (3-6 s, by abilities unlocked). */
	static final int TIME_STOP_SCALE = 2;
	/** (0.16.24) Going into Time Flow: the zoom out and back in (ticks), then the chime. */
	static final int ENTER_FILM_TICKS = 32;
	/** The time stop's burst: this many enchanting glyphs flung out from you, up to this far (blocks). */
	static final int GLYPH_BURST = 320;
	static final double GLYPH_BURST_RADIUS = 7.0;
	/** The Space counter's spinning kick: how far round you it reaches, and how hard it throws. */
	static final double SPIN_RADIUS = 5.0, SPIN_PUSH = 1.2, SPIN_LIFT = 0.5;
	/** Screen shake: the right-click counter, the Space counter (cast and landing), and the barrage (first punch, then more each). */
	static final float COUNTER_SHAKE = 0.5F, SPIN_SHAKE = 0.9F, SPIN_LAND_SHAKE = 1.2F, BARRAGE_SHAKE = 0.15F, BARRAGE_SHAKE_STEP = 0.06F;
	/** The combo adds this share per blow, up to {@code COMBO_MAX_BONUS} (triple damage from blow 17 on). */
	static final float COMBO_BONUS = 0.12F, COMBO_MAX_BONUS = 2.0F;
	/** A held weapon adds this share of its damage above the bare fist's 1 (a diamond sword: +1.5). */
	static final float WEAPON_SHARE = 0.25F;
	static final int COMBO_TIMEOUT = 80;
	/** How long a held blow waits for the counter, and how early a right click still counts. */
	public static final int PARRY_WINDOW = 14, PARRY_EARLY = 5;
	/** A blow marked as it winds up ({@link #coming}) is answered by the key in its last this-many ticks before it lands. */
	public static final int PARRY_AHEAD = 8;
	/** Blows winding up at you are marked only from attackers this near (blocks): a gunner aiming from afar isn't a blow to meet. */
	static final double COMING_REACH = 6.0;
	/** Counter to counter: this soon (ticks) after a counter began, a blow winding up from this near (blocks) is gone to and answered. */
	public static final int NEXT_TICKS = 40;
	public static final double NEXT_REACH = 5.0;
	/** A blow answered before it landed is shed if it arrives anyway (a swing no one can stop) up to this long past its landing (ticks). */
	static final int ANSWERED_SLACK = 6;
	/** How far off your look the barrage's target can be (cosine). */
	static final double LOCK_CONE = 0.55;
	/** A countered attacker is staggered: Slowness and Weakness this long. */
	static final int STAGGER_TICKS = 40;
	/** Out of a stun by the evasive, no Time Flow blow or stun touches you for this long (ticks; Combo Clash's own safe ticks). */
	static final int ESCAPE_TICKS = 12;
	/** Each blow stuns for this long (refreshed each blow); a player with no evasive meter (no Combo Clash) is thrown by every {@code SET_SIZE}th. */
	public static final int STUN_TICKS = 15, SET_SIZE = 4;
	static final double FINISHER_PUSH = 1.3;
	/**
	 * Counter variants (single attacker): the old quick counter (a crowd), circle to the back, slip aside, deflect, vault
	 * over, leg sweep, shoulder throw.
	 */
	public static final int CROWD = 0, CIRCLE = 1, SLIP = 2, DEFLECT = 3, VAULT = 4, SWEEP = 5, THROW = 6;
	/** Deflects: high forearm block, outside sweep, slap-down, cross block, elbow guard. */
	public static final int HIGH_BLOCK = 0, OUTSIDE_SWEEP = 1, SLAP_DOWN = 2, CROSS_BLOCK = 3, ELBOW_GUARD = 4, DEFLECTS = 5;
	/** Each counter variant's length and when its blow lands (ticks); the crowd counter matches {@code COUNTER}'s. */
	public static final int[] COUNTER_DURATION = {10, 24, 20, 26, 24, 22, 26};
	public static final int[] COUNTER_HIT_AT = {4, 17, 12, 18, 16, 13, 17};
	/** The countered attacker stays stunned this many ticks past the blow; a deflect knocks it back this hard. */
	static final int COUNTER_STUN_SLACK = 3;
	static final double DEFLECT_SHOVE = 0.25;
	/** The sweep's rising palm launches its target (lift, small push); the throw sends it back over you (push, lift). */
	static final double SWEEP_LIFT = 0.75, SWEEP_PUSH = 0.2, THROW_PUSH = 0.85, THROW_LIFT = 0.5;
	/** A counter this soon after the last one (ticks) is a chain: it knocks the cone in front of you away. */
	static final int CHAIN_TICKS = 30;
	/** That cone: how far it reaches (blocks), how wide (cosine of the half-angle, about 60°), and how hard it throws. */
	static final double SHOVE_REACH = 4.0, SHOVE_CONE = 0.5, SHOVE_PUSH = 1.0, SHOVE_LIFT = 0.3;
	/** The barrage's last punch throws its target this hard (the cone around it gets the shove above). */
	static final double BARRAGE_FINISH_PUSH = 1.3, BARRAGE_FINISH_LIFT = 0.45;
	/** The barrage is a grab: its target must be this close (blocks from your eyes, plus half its width). */
	static final double GRAB_RANGE = 3.0;
	/** Each barrage punch leaves a faint clock face over the hit, its hand ticking on a twelfth each punch: its size. */
	static final double CLOCK_RADIUS = 0.35;

	/** The barrage's blurred fists: where the fist starts in front of you, and each stroke's spread and length. */
	static final double BARRAGE_FIST_AHEAD = 1.4, BARRAGE_FIST_DOWN = 0.3;
	static final double BARRAGE_STROKE_SIDE = 0.18, BARRAGE_STROKE_UP = 0.12, BARRAGE_STROKE_AHEAD = 0.15, BARRAGE_STROKE_LENGTH = 0.7;
	static final float BARRAGE_STROKE_WIDTH = 0.35F;
	static final int BARRAGE_STROKE_COLOR = 0xFFE08A;
	static final int BARRAGE_SPARK_COUNT = 6;
	/** Reactions on whoever's hit: a flinch from a blow that holds them ({@code FLINCH_TICKS}), a ragdoll when thrown
	 * (until they land, {@code FLUNG_MIN}..{@code FLUNG_TICKS}). */
	public static final int FLINCH = 0, FLUNG = 1;
	public static final int FLINCH_TICKS = 7, FLUNG_MIN = 5, FLUNG_TICKS = 40;
	/** A blitz strike's reel: one of {@link #STRIKE_POSES} poses, held {@link #STRIKE_TICKS} ({@code ChronoBlitz}). */
	public static final int STRIKE = 2;
	public static final int STRIKE_TICKS = 14, STRIKE_POSES = 6;
	/** A time echo's blow has this chance to pour Time Flow into a Chrono who hasn't earned it, for this long (5 min). */
	static final float GRANT_CHANCE = 0.5F;
	static final int GRANT_TICKS = 6000;
	/** A combo this long, in Time Flow, corrupts the power outright. */
	static final int CORRUPT_COMBO = 50;
	/** The mode's hunger, per tick. */
	static final float EXHAUSTION = 0.006F;

	private static final ParticleOptions GOLD = MagicFx.wisp(0xFFE08A, 1.0F);
	private static final ParticleOptions CLOCK_FACE = MagicFx.wisp(0xFFE8A0, 0.45F);
	private static final ParticleOptions CLOCK_HAND = MagicFx.wisp(0xFFFFFF, 0.5F);
	private static final ColorParticleOption FLASH = ColorParticleOption.create(ParticleTypes.FLASH, 0xFFFFFFFF);
	private static final ColorParticleOption GOLD_FLASH = ColorParticleOption.create(ParticleTypes.FLASH, 0xFFFFD27A);

	/** On a player in Time Flow (synced to everyone). */
	public static final AttachmentType<Boolean> ON = AttachmentRegistry.create(JaymosPowers.id("chrono_flow"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	/**
	 * A blow under way: its style, when it began (game time), at whom, and with which hand (1 right, -1 left). A counter
	 * also has its variant ({@link #CROWD}..{@link #THROW}) and, for a deflect, which parry. Synced to all, who see it.
	 */
	public record Move(int style, long start, int target, int side, int variant, int deflect) {
		public static final StreamCodec<ByteBuf, Move> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Move::style,
			ByteBufCodecs.VAR_LONG, Move::start, ByteBufCodecs.VAR_INT, Move::target, ByteBufCodecs.VAR_INT, Move::side,
			ByteBufCodecs.VAR_INT, Move::variant, ByteBufCodecs.VAR_INT, Move::deflect, Move::new);

		public Move(int style, long start, int target, int side) {
			this(style, start, target, side, CROWD, 0);
		}

		/** How long this move's animation runs (ticks). */
		public int duration() {
			return style == COUNTER ? COUNTER_DURATION[Math.clamp(variant, CROWD, THROW)] : DURATION[style];
		}

		/** When its blow lands (ticks after the start). */
		public int hitAt() {
			return style == COUNTER ? COUNTER_HIT_AT[Math.clamp(variant, CROWD, THROW)] : HIT_AT[style];
		}
	}

	/** Stunned by a Time Flow blow until this game time (synced to all: a stunned player's own client locks their keys). */
	public static final AttachmentType<Long> STUN = AttachmentRegistry.create(JaymosPowers.id("chrono_flow_stun"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

	public static final AttachmentType<Move> MOVE = AttachmentRegistry.create(JaymosPowers.id("chrono_flow_move"),
		builder -> builder.syncWith(Move.STREAM_CODEC, AttachmentSyncPredicate.all()));
	/** The combo so far (synced to its owner, for the HUD). */
	public static final AttachmentType<Integer> COMBO = AttachmentRegistry.create(JaymosPowers.id("chrono_flow_combo"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));

	/** How a creature reels from a Time Flow blow: {@link #FLINCH} or {@link #FLUNG}, since {@code start}, jolted to {@code side}. */
	public record Reel(long start, int kind, int side, int pose) {
		public static final StreamCodec<ByteBuf, Reel> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, Reel::start,
			ByteBufCodecs.VAR_INT, Reel::kind, ByteBufCodecs.VAR_INT, Reel::side, ByteBufCodecs.VAR_INT, Reel::pose, Reel::new);

		public Reel(long start, int kind, int side) {
			this(start, kind, side, 0);
		}
	}

	/** (0.11.40) A blow passed through an intangible player: the Space cue is up until this game time (synced to all, who see it). */
	public static final AttachmentType<Long> DODGE = AttachmentRegistry.create(JaymosPowers.id("chrono_flow_dodge"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	/**
	 * An attacker (entity id) whose blow is coming at someone in Time Flow or held off them: marked since {@code start}, landing
	 * for good at {@code due} (game time) if it isn't answered, and {@code red} (the Dodge key answers it, not the guard).
	 */
	public record Mark(int attacker, long start, long due, boolean red) {
		public static final StreamCodec<ByteBuf, Mark> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Mark::attacker,
			ByteBufCodecs.VAR_LONG, Mark::start, ByteBufCodecs.VAR_LONG, Mark::due, ByteBufCodecs.BOOL, Mark::red, Mark::new);
	}

	/** The blows held off a player in Time Flow (synced to them alone, whose client marks each attacker with the counter's key). */
	public static final AttachmentType<List<Mark>> MARKS = AttachmentRegistry.create(JaymosPowers.id("chrono_flow_marks"),
		builder -> builder.syncWith(Mark.STREAM_CODEC.apply(ByteBufCodecs.list()), AttachmentSyncPredicate.targetOnly()));
	/** Roll charges left (synced to its owner, for the HUD). */
	public static final AttachmentType<Integer> CHARGES = AttachmentRegistry.create(JaymosPowers.id("chrono_flow_charges"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));

	/** On whoever a Time Flow blow hits (synced to all, who draw the flinch or the ragdoll). */
	public static final AttachmentType<Reel> REEL = AttachmentRegistry.create(JaymosPowers.id("chrono_flow_reel"),
		builder -> builder.syncWith(Reel.STREAM_CODEC, AttachmentSyncPredicate.all()));

	/** Client → server: strike {@code target} in {@code style}. */
	public record Strike(int target, int style) implements CustomPacketPayload {
		public static final Type<Strike> TYPE = new Type<>(JaymosPowers.id("chrono_strike"));
		public static final StreamCodec<ByteBuf, Strike> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Strike::target,
			ByteBufCodecs.VAR_INT, Strike::style, Strike::new);

		@Override
		public Type<Strike> type() {
			return TYPE;
		}
	}

	/** Client → server: right click, the counter. */
	public record Parry() implements CustomPacketPayload {
		public static final Type<Parry> TYPE = new Type<>(JaymosPowers.id("chrono_parry"));
		public static final StreamCodec<ByteBuf, Parry> CODEC = StreamCodec.unit(new Parry());

		@Override
		public Type<Parry> type() {
			return TYPE;
		}
	}

	/** Client → server: Space, the counter to a blow that passed through you. */
	public record Spin() implements CustomPacketPayload {
		public static final Type<Spin> TYPE = new Type<>(JaymosPowers.id("chrono_spin"));
		public static final StreamCodec<ByteBuf, Spin> CODEC = StreamCodec.unit(new Spin());

		@Override
		public Type<Spin> type() {
			return TYPE;
		}
	}

	/** Client → server: Space again after the Space counter, the time stop (a roll charge). */
	public record TimeStop() implements CustomPacketPayload {
		public static final Type<TimeStop> TYPE = new Type<>(JaymosPowers.id("chrono_time_stop"));
		public static final StreamCodec<ByteBuf, TimeStop> CODEC = StreamCodec.unit(new TimeStop());

		@Override
		public Type<TimeStop> type() {
			return TYPE;
		}
	}

	/** Client → server: the dodge key in a Time Flow stun with Combo Clash's combat mode off (in it, its own dash key asks). */
	public record Escape() implements CustomPacketPayload {
		public static final Type<Escape> TYPE = new Type<>(JaymosPowers.id("chrono_escape"));
		public static final StreamCodec<ByteBuf, Escape> CODEC = StreamCodec.unit(new Escape());

		@Override
		public Type<Escape> type() {
			return TYPE;
		}
	}

	/** Client → server: the Dodge key while a red blow is marked on you, the answer to it ({@link #slip}). */
	public record Slip() implements CustomPacketPayload {
		public static final Type<Slip> TYPE = new Type<>(JaymosPowers.id("chrono_slip"));
		public static final StreamCodec<ByteBuf, Slip> CODEC = StreamCodec.unit(new Slip());

		@Override
		public Type<Slip> type() {
			return TYPE;
		}
	}

	/** The close camera on a killing blow lasts this long (ticks), and the crowd holds its wind-ups for as long. */
	public static final int KILL_SHOT_TICKS = 12;

	/** Server → the killer: the last killing blow fell on whoever stood at {@code (x, y, z)}; their view comes in on it. */
	public record KillShot(double x, double y, double z) implements CustomPacketPayload {
		public static final Type<KillShot> TYPE = new Type<>(JaymosPowers.id("chrono_kill_shot"));
		public static final StreamCodec<ByteBuf, KillShot> CODEC = StreamCodec.composite(ByteBufCodecs.DOUBLE, KillShot::x,
			ByteBufCodecs.DOUBLE, KillShot::y, ByteBufCodecs.DOUBLE, KillShot::z, KillShot::new);

		@Override
		public Type<KillShot> type() {
			return TYPE;
		}
	}

	/** A blow held in time, waiting for the counter: marked since {@code start}; {@code red}: only the Dodge key answers it. */
	private record Held(UUID victim, int attacker, DamageSource source, float amount, long start, long due, boolean red) {
	}

	/** A blow winding up at someone in Time Flow: told at {@code start}, landing at {@code lands}. */
	private record Coming(UUID victim, int attacker, long start, long lands, boolean red) {
	}

	/** A blow answered before it landed: shed if it arrives on {@code victim} anyway before {@code until}. */
	private record Answered(UUID victim, int attacker, long until) {
	}

	/** A blow on its way: lands at {@code due} if the target's still in reach. */
	private record Blow(UUID player, int target, int style, int variant, long due) {
	}

	/** A chained counter's cone shove, due when the counter's blow lands. */
	private record Shove(UUID player, long due) {
	}

	/** The Space counter's kick, due to land. */
	private record SpinKick(UUID player, long due, boolean stop) {
	}

	private static final class Fighter {
		int combo;
		/** (0.11.40) Blows pass through until then; the Space cue is open until {@code dodgeUntil}. */
		long intangibleUntil = -100;
		long dodgeUntil = -100;
		/** A time stop can follow the Space counter until then. */
		long followUntil = -100;
		int charges;
		long lastBlow;
		/** A guard raised against nothing yet (a blow coming within {@link #PARRY_EARLY} is countered at once). */
		long parryAt = -100;
		/** When the last counter began (for chains). */
		long lastCounter = -100;
		/** No strikes until then: a counter's or the barrage's animation playing through. */
		long busyUntil;
		/** The barrage under way: its target (-1 for none) and when it began. */
		int barrageTarget = -1;
		long barrageStart;
	}

	private static final List<Held> HELD = new ArrayList<>();
	private static final List<Coming> COMING = new ArrayList<>();
	private static final List<Answered> ANSWERED = new ArrayList<>();
	private static final List<Blow> BLOWS = new ArrayList<>();
	private static final List<Shove> SHOVES = new ArrayList<>();
	private static final List<SpinKick> SPINS = new ArrayList<>();
	/** Everything reeling, so the reel is taken off when it's over. */
	private static final List<LivingEntity> REELING = new ArrayList<>();
	/** Chronos lent Time Flow by an echo's blow, until this game time. */
	private static final java.util.Map<UUID, Long> GRANTED = new java.util.HashMap<>();
	private static final java.util.Map<UUID, Fighter> FIGHTERS = new java.util.HashMap<>();
	/** Everything carrying a stun, so it's taken off when it runs out. */
	private static final List<LivingEntity> STUNNED = new ArrayList<>();
	/** Players out of a stun by the evasive, and until when (game time) Time Flow can't touch them. */
	private static final java.util.Map<UUID, Long> ESCAPED = new java.util.HashMap<>();
	/** True while a held blow is let through (so it isn't held again). */
	private static boolean landing;

	private ChronoFlow() {
	}

	static void init() {
		com.jaymospowers.stamina.Feathers.addBonus(player -> Powers.has(player, ChronoPower.INSTANCE) ? DODGE_BONUS : 0);
		PayloadTypeRegistry.serverboundPlay().register(Strike.TYPE, Strike.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Parry.TYPE, Parry.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Spin.TYPE, Spin.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Spin.TYPE, (payload, ctx) -> spin(ctx.player()));
		PayloadTypeRegistry.serverboundPlay().register(TimeStop.TYPE, TimeStop.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(TimeStop.TYPE, (payload, ctx) -> timeStop(ctx.player()));
		ServerPlayNetworking.registerGlobalReceiver(Strike.TYPE, (payload, ctx) -> strike(ctx.player(), payload.target(), payload.style()));
		ServerPlayNetworking.registerGlobalReceiver(Parry.TYPE, (payload, ctx) -> parry(ctx.player()));
		PayloadTypeRegistry.serverboundPlay().register(Escape.TYPE, Escape.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Escape.TYPE, (payload, ctx) -> escape(ctx.player()));
		PayloadTypeRegistry.serverboundPlay().register(Slip.TYPE, Slip.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Slip.TYPE, (payload, ctx) -> slip(ctx.player()));
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(ChronoFlow::allowDamage);
		PayloadTypeRegistry.clientboundPlay().register(KillShot.TYPE, KillShot.CODEC);
		ServerLivingEntityEvents.AFTER_DEATH.register(ChronoFlow::killed);
		ServerTickEvents.END_SERVER_TICK.register(ChronoFlow::tick);
	}

	public static boolean on(net.minecraft.world.entity.player.Player player) {
		return player.getAttached(ON) != null;
	}

	/** Whether a Time Flow blow has this entity stunned (either side: the stun is synced). */
	public static boolean stunned(LivingEntity entity) {
		Long until = entity.getAttached(STUN);
		return until != null && entity.level().getGameTime() < until;
	}

	/**
	 * {@code player}'s dodge key in a Time Flow stun: with a full evasive meter the evasive goes, the stun ends, and for
	 * {@link #ESCAPE_TICKS} no Time Flow blow or stun touches them. Nothing with the meter short, or for anyone who can't
	 * fight (out cold, bound).
	 */
	public static void escape(ServerPlayer player) {
		if (!stunned(player) || !player.isAlive() || com.jaymospowers.compat.ComboClashCompat.cantFight(player)
			|| !com.jaymospowers.compat.ComboClashCompat.evasive(player)) {
			return;
		}
		ESCAPED.put(player.getUUID(), player.level().getGameTime() + ESCAPE_TICKS);
		unstun(player);
		player.removeAttached(REEL);
		// (the evasive vents: everyone near thrown off you, combat.Vent)
		com.jaymospowers.combat.Vent.soon(player);
	}

	/** Whose own blow {@code source} is: not an arrow's, an explosion's, or thorns', which need nothing of them now. Null if it isn't one. */
	private static Entity attackOf(DamageSource source) {
		return source.is(net.minecraft.world.damagesource.DamageTypes.THORNS) || source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION)
			|| source.is(net.minecraft.tags.DamageTypeTags.IS_PROJECTILE) || source.getDirectEntity() != source.getEntity() ? null : source.getEntity();
	}

	/**
	 * Andy (2026-11-30), on what the close camera goes on: "Last killing blow". A foe killed by your own blow in Time Flow
	 * (Combo Clash's string close in too) while no one else's blow is held off you.
	 */
	private static void killed(LivingEntity victim, DamageSource source) {
		if (!(attackOf(source) instanceof ServerPlayer player) || player == victim || !on(player)
			|| !(victim instanceof ServerPlayer || victim instanceof net.minecraft.world.entity.monster.Enemy
				|| victim instanceof net.minecraft.world.entity.Mob mob && mob.getTarget() == player)) {
			return;
		}
		for (Held held : HELD) {
			if (held.victim().equals(player.getUUID()) && held.attacker() != victim.getId()) {
				return;
			}
		}
		com.jaymospowers.combat.Crowds.hold(player, KILL_SHOT_TICKS);
		if (ServerPlayNetworking.canSend(player, KillShot.TYPE)) {
			ServerPlayNetworking.send(player, new KillShot(victim.getX(), victim.getY(), victim.getZ()));
		}
	}

	private static boolean escaped(Entity entity) {
		Long until = ESCAPED.get(entity.getUUID());
		if (until != null && entity.level().getGameTime() >= until) {
			ESCAPED.remove(entity.getUUID());
			return false;
		}
		return until != null;
	}

	/** Stuns {@code target} for {@code ticks} (or longer, if it's already stunned longer): it stops where it stands. */
	static void stun(LivingEntity target, int ticks) {
		if (escaped(target)) {
			return;
		}
		// a boss shrugs off its first stuns (Kingdoms' legendary resistances)
		if (!stunned(target) && com.jaymospowers.compat.KingdomsCompat.shrugs(target)) {
			return;
		}
		long until = target.level().getGameTime() + ticks;
		Long now = target.getAttached(STUN);
		if (now != null && now >= until) {
			return;
		}
		if (now == null) {
			STUNNED.add(target);
			// ((0.21.22) a stun shakes a shield loose: Kingdoms' armoured ogres)
			com.jaymospowers.combat.Shields.stunned(target);
		}
		target.setAttached(STUN, until);
		if (target instanceof net.minecraft.world.entity.Mob mob) {
			mob.getNavigation().stop();
		}
	}

	private static void unstun(LivingEntity target) {
		if (target.removeAttached(STUN) != null) {
			STUNNED.remove(target);
		}
	}

	/** {@code target} reels: a flinch (jolted to {@code side}) or, thrown, a ragdoll until it lands. */
	static void reel(LivingEntity target, int kind, int side) {
		reel(target, kind, side, 0);
	}

	/** The same, in one of a blitz's {@link #STRIKE_POSES} (for {@link #STRIKE}; the others ignore it). */
	static void reel(LivingEntity target, int kind, int side, int pose) {
		if (target.getAttached(REEL) == null) {
			REELING.add(target);
		}
		target.setAttached(REEL, new Reel(target.level().getGameTime(), kind, side, pose));
	}

	/** Whether a Time Flow blow has this creature flying, limp (either side: the reel is synced). */
	public static boolean flung(LivingEntity entity) {
		Reel reel = entity.getAttached(REEL);
		return reel != null && reel.kind() == FLUNG && entity.level().getGameTime() - reel.start() < FLUNG_TICKS;
	}

	/** Whether the power can enter Time Flow: Timeless (since 0.15.143, corrupted or not), or lent it by an echo's blow. */
	static boolean available(ServerPlayer player) {
		return Fate.isAscended(player) || granted(player);
	}

	private static boolean granted(ServerPlayer player) {
		Long until = GRANTED.get(player.getUUID());
		return until != null && player.level().getGameTime() < until;
	}

	/**
	 * A time echo's blow landed on {@code player}: if they're a Chrono without Time Flow of their own, there's a
	 * {@link #GRANT_CHANCE} it pours into them, switched on, for up to {@link #GRANT_TICKS} (Z ends it early).
	 */
	static void echoStruck(ServerPlayer player) {
		if (!Powers.has(player, ChronoPower.INSTANCE) || on(player) || available(player) || player.isSpectator()
			|| player.getRandom().nextFloat() >= GRANT_CHANCE) {
			return;
		}
		GRANTED.put(player.getUUID(), player.level().getGameTime() + GRANT_TICKS);
		enter(player);
		player.sendSystemMessage(Component.translatable("message.jaymospowers.chrono_flow_lent").withStyle(ChatFormatting.GOLD));
	}

	/** Z: in or out. */
	static void toggle(ServerPlayer player) {
		ServerLevel level = player.level();
		if (on(player)) {
			stop(player);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.7F, 1.6F);
			return;
		}
		if (!available(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.chrono_flow_unavailable").withStyle(ChatFormatting.GOLD));
			return;
		}
		enter(player);
	}

	private static void enter(ServerPlayer player) {
		ServerLevel level = player.level();
		player.setAttached(ON, true);
		Fighter fighter = fighter(player);
		fighter.charges = ROLL_CHARGES;
		player.setAttached(CHARGES, ROLL_CHARGES);
		MagicFx.spectacle("A4", level, player.position(), "andrewfm01/magic_circle", 1.5F, 24); // A4
		// (0.16.24) the view pulls out and rushes back in, and the chime rings as it lands
		com.jaymospowers.core.UltimateFilm.play(player, com.jaymospowers.core.UltimateFilm.ZOOM, ENTER_FILM_TICKS, 0.0);
		com.jaymospowers.core.UltimateFilm.later(player, ENTER_FILM_TICKS, p -> {
			p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 1.0F, 0.5F);
			p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.8F, 1.8F);
		});
		for (int i = 0; i < 24; i++) {
			double a = i / 24.0 * Math.PI * 2.0;
			ChronoFx.particles(level, player, GOLD, player.getX() + Math.cos(a) * 1.2, player.getY() + 0.1, player.getZ() + Math.sin(a) * 1.2, 1, 0.0, 0.0, 0.0, 0.0);
		}
	}

	static void stop(ServerPlayer player) {
		// a lent flow, once it ends, is gone
		GRANTED.remove(player.getUUID());
		player.removeAttached(ON);
		player.removeAttached(MOVE);
		player.removeAttached(COMBO);
		player.removeAttached(DODGE);
		player.removeAttached(CHARGES);
		FIGHTERS.remove(player.getUUID());
		SPINS.removeIf(k -> k.player().equals(player.getUUID()));
		// anything held on them lands now
		release(player);
	}

	/** Per tick for a chrono player: the mode's upkeep. */
	static void tickPlayer(ServerPlayer player) {
		if (!on(player)) {
			return;
		}
		if (!available(player) || !player.isAlive() || player.isSpectator()) {
			if (GRANTED.containsKey(player.getUUID()) && player.isAlive()) {
				player.sendSystemMessage(Component.translatable("message.jaymospowers.chrono_flow_drained").withStyle(ChatFormatting.GRAY));
			}
			stop(player);
			return;
		}
		if (!player.isCreative()) {
			player.causeFoodExhaustion(EXHAUSTION);
		}
		Fighter fighter = fighter(player);
		long now = player.level().getGameTime();
		if (fighter.combo > 0 && now - fighter.lastBlow > COMBO_TIMEOUT) {
			setCombo(player, fighter, 0);
		}
		if (player.tickCount % 8 == 0) {
			// a faint golden shimmer: time bending around them
			ChronoFx.particles(player.level(), player, GOLD, player.getX(), player.getY() + 1.0, player.getZ(), 1, 0.35, 0.6, 0.35, 0.0);
		}
		if (fighter.barrageTarget >= 0) {
			tickBarrage(player, fighter, now);
		}
		if (fighter.dodgeUntil > 0 && now >= fighter.dodgeUntil) {
			fighter.dodgeUntil = -100;
			player.removeAttached(DODGE);
		}
		if (now < fighter.intangibleUntil && player.tickCount % 2 == 0) {
			// out of step with time: a faint golden afterimage
			ChronoFx.particles(player.level(), player, MagicFx.PALE, player.getX(), player.getY() + 1.0, player.getZ(), 2, 0.3, 0.6, 0.3, 0.0);
		}
	}

	private static Fighter fighter(ServerPlayer player) {
		return FIGHTERS.computeIfAbsent(player.getUUID(), id -> new Fighter());
	}

	/** (0.21.23) {@code player}'s Time Flow combo (0 out of it). */
	public static int combo(ServerPlayer player) {
		Fighter f = FIGHTERS.get(player.getUUID());
		return f == null || !on(player) ? 0 : f.combo;
	}

	/** (0.21.23) Spends {@code n} of the combo (Rivals patch 9's takedowns and blink). */
	public static void spendCombo(ServerPlayer player, int n) {
		Fighter f = FIGHTERS.get(player.getUUID());
		if (f != null) {
			setCombo(player, f, Math.max(0, f.combo - n));
		}
	}

	/** (0.21.23) A dodge, vault or takedown mid-fight: the combo holds, its timeout put off. */
	public static void keepCombo(ServerPlayer player) {
		Fighter f = FIGHTERS.get(player.getUUID());
		if (f != null && f.combo > 0 && on(player)) {
			f.lastBlow = player.level().getGameTime();
		}
	}

	/** (0.21.23) Counts one more for the combo (a ground takedown, the blink's blow), as a landed blow does. */
	static void addCombo(ServerPlayer player) {
		Fighter f = fighter(player);
		f.lastBlow = player.level().getGameTime();
		setCombo(player, f, f.combo + 1);
	}

	private static void setCombo(ServerPlayer player, Fighter fighter, int combo) {
		fighter.combo = combo;
		if (combo >= CORRUPT_COMBO && !Fate.isCorrupted(player)) {
			// that many blows strung through bent time: the timeline fractures, and the power with it
			Fate.corrupt(player);
		}
		if (combo <= 0) {
			player.removeAttached(COMBO);
		} else {
			player.setAttached(COMBO, combo);
		}
	}

	// ---------------------------------------------------------------- strikes

	private static void strike(ServerPlayer player, int targetId, int style) {
		if (!on(player) || !player.isAlive() || stunned(player) || style < JAB || style > KICK) {
			return;
		}
		ServerLevel level = player.level();
		Entity target = level.getEntity(targetId);
		if (!(target instanceof LivingEntity living) || !living.isAlive() || living.distanceTo(player) > RANGE + 2.0) {
			return;
		}
		long now = level.getGameTime();
		if (now < fighter(player).busyUntil) {
			return; // a counter or the barrage is still playing through
		}
		int side = level.getRandom().nextBoolean() ? 1 : -1;
		player.setAttached(MOVE, new Move(style, now, targetId, side));
		BLOWS.add(new Blow(player.getUUID(), targetId, style, CROWD, now + HIT_AT[style]));
		if (style >= LUNGE) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.5F, 1.6F);
			ChronoFx.particles(level, player, GOLD, player.getX(), player.getY() + 1.0, player.getZ(), 8, 0.3, 0.5, 0.3, 0.0);
		}
	}

	/** A blow comes due: if the target's still in reach it lands, harder with the combo (a counter's by its variant). */
	private static void land(ServerPlayer player, LivingEntity target, int style, int variant) {
		ServerLevel level = player.level();
		if (!target.isAlive() || target.distanceTo(player) - target.getBbWidth() * 0.5 > HIT_REACH) {
			return;
		}
		Fighter fighter = fighter(player);
		if (style != COUNTER && ChronoTakedowns.grounded(player, target)) {
			// (0.21.23, Rivals patch 9) one already down is finished in passing, and the flow goes on
			return;
		}
		if (style != COUNTER && ChronoTakedowns.shieldStun(player, target)) {
			// (0.21.23) a raised shield: time slows round it, and its bearer's left reeling
			return;
		}
		float bonus = Math.min(COMBO_MAX_BONUS, fighter.combo * COMBO_BONUS);
		float weapon = Math.max(0.0F, (float)player.getAttributeValue(Attributes.ATTACK_DAMAGE) - 1.0F) * WEAPON_SHARE;
		float damage = (DAMAGE[style] + weapon) * (1.0F + bonus);
		// every blow stuns and only a counter's answer throws (with no evasive meter to break out by, so does a player's fourth)
		boolean finisher = target instanceof ServerPlayer && !com.jaymospowers.compat.ComboClashCompat.hasEvasive()
			&& (fighter.combo + 1) % SET_SIZE == 0;
		boolean pushes = finisher || style == COUNTER;
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		target.setInvulnerableTime(0);
		Vec3 before = target.getDeltaMovement();
		if (!target.hurtServer(level, player.damageSources().playerAttack(player), damage)) {
			return;
		}
		fillEvasive(target);
		if (pushes) {
			Vec3 away = target.position().subtract(player.position()).horizontal();
			away = away.lengthSqr() < 1.0E-4 ? player.getLookAngle().horizontal() : away.normalize();
			double push = switch (style) {
				case KICK -> 1.1;
				case LUNGE, COUNTER -> 0.7;
				default -> 0.35;
			};
			if (finisher && style != COUNTER) {
				push *= FINISHER_PUSH;
			}
			double lift = style == UPPERCUT ? 0.55 : style == KICK ? 0.3 : 0.12;
			if (style == COUNTER && variant == SWEEP) {
				push = SWEEP_PUSH;
				lift = SWEEP_LIFT;
			} else if (style == COUNTER && variant == THROW) {
				// over the shoulder: back past you, not away
				push = -THROW_PUSH;
				lift = THROW_LIFT;
			}
			unstun(target);
			target.setDeltaMovement(before.add(away.scale(push)).add(0.0, lift, 0.0));
			reel(target, FLUNG, 0);
		} else {
			// no shove, no lift (the hit's own knockback undone too): they're stopped where they stand
			target.setDeltaMovement(0.0, Math.min(0.0, before.y), 0.0);
			stun(target, STUN_TICKS);
			reel(target, FLINCH, player.getRandom().nextBoolean() ? 1 : -1);
		}
		target.syncVelocity = true;
		fighter.lastBlow = level.getGameTime();
		setCombo(player, fighter, fighter.combo + 1);
		Vec3 at = target.getBoundingBox().getCenter();
		ChronoFx.crackSound(level, player, at.x, at.y, at.z);
		ChronoFx.particles(level, player, ParticleTypes.CRIT, at.x, at.y, at.z, 8, 0.25, 0.3, 0.25, 0.3);
		ChronoFx.particles(level, player, GOLD, at.x, at.y, at.z, 6, 0.2, 0.3, 0.2, 0.0);
		level.playSound(null, at.x, at.y, at.z, pushes ? SoundEvents.PLAYER_ATTACK_KNOCKBACK : SoundEvents.PLAYER_ATTACK_STRONG,
			SoundSource.PLAYERS, 1.0F, 0.8F + Math.min(0.6F, fighter.combo * 0.04F));
		if (finisher && style != COUNTER) {
			level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.0F, 0.7F);
			com.jaymospowers.core.Shakes.send(player, 0.8F, at);
			ChronoFx.particles(level, player, ParticleTypes.SWEEP_ATTACK, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
		}
		if (fighter.combo % 5 == 0) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.9F,
				1.0F + Math.min(0.8F, fighter.combo * 0.03F));
		}
	}

	/** A Time Flow blow landed on {@code target}: a player's evasive meter fills, as any blow of Combo Clash's fills it. */
	private static void fillEvasive(LivingEntity target) {
		if (target instanceof ServerPlayer struck) {
			com.jaymospowers.compat.ComboClashCompat.fillEvasive(struck);
		}
	}

	// ---------------------------------------------------------------- counters

	/** A blow on someone in Time Flow is held for the counter (or countered at once, if they pressed just before). */
	private static boolean allowDamage(LivingEntity entity, DamageSource source, float amount) {
		if (source.getEntity() instanceof ServerPlayer striker && on(striker) && escaped(entity)) {
			// just out of the stun by the evasive: nothing of the flow's lands yet
			return false;
		}
		if (attackOf(source) instanceof ServerPlayer attacker && stunned(attacker)) {
			// Andy (2026-11-30): "block attacks": a player stunned by a Chrono lands no blow, one under way as they were caught too
			return false;
		}
		if (landing || !(entity instanceof ServerPlayer player) || !on(player)) {
			return true;
		}
		// (0.18.8) a Valor-coated blow lands anyway
		if (source.getEntity() != null && source.getEntity() != player && !com.jaymospowers.core.wounds.ValorSkill.pierces(source)
			&& intangible(player, source.getEntity())) {
			return false; // it passed straight through
		}
		if (!(source.getEntity() instanceof LivingEntity attacker) || source.getDirectEntity() != attacker || attacker == player) {
			return true;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Fighter fighter = fighter(player);
		if (answered(player, attacker, now)) {
			return false; // answered as it wound up: it never lands
		}
		// a red blow (one no guard turns) is held all the same, but only the Dodge key answers it
		Coming coming = takeComing(player, attacker);
		boolean red = attacker.entityTags().contains(com.jaymospowers.combat.Guard.UNPARRYABLE_TAG) || coming != null && coming.red();
		// (guard stances) the counter's windows grow on the line the stance covers and shrink on the one it leaves open
		int shift = com.jaymospowers.combat.GuardStances.powerWindow(player, source);
		if (!red && now - fighter.parryAt <= PARRY_EARLY + shift) {
			// they saw it coming (mid-move too: the counter cuts it short)
			counter(player, List.of(attacker));
			mark(player);
			return false;
		}
		for (Held held : HELD) {
			if (held.victim().equals(player.getUUID()) && held.attacker() == attacker.getId()) {
				mark(player);
				return false; // already held: one blow at a time from each
			}
		}
		HELD.add(new Held(player.getUUID(), attacker.getId(), source, amount, coming != null ? coming.start() : now, now + PARRY_WINDOW + shift, red));
		mark(player);
		flash(level, player, attacker);
		player.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
			SoundEvents.NOTE_BLOCK_BELL, SoundSource.PLAYERS, player.getX(), player.getY(), player.getZ(), 0.8F, 1.9F,
			level.getRandom().nextLong()));
		return false;
	}

	/**
	 * (0.11.40) While intangible, a blow (from anyone, by any means) passes through you; the first opens the Space cue
	 * (red flash on your screen, the cue over your head). True if it passed through.
	 */
	private static boolean intangible(ServerPlayer player, Entity attacker) {
		Fighter fighter = fighter(player);
		ServerLevel level = player.level();
		long now = level.getGameTime();
		if (now >= fighter.intangibleUntil) {
			return false;
		}
		if (now >= fighter.dodgeUntil) {
			fighter.dodgeUntil = now + DODGE_TICKS;
			player.setAttached(DODGE, fighter.dodgeUntil);
			player.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
				SoundEvents.NOTE_BLOCK_BASEDRUM, SoundSource.PLAYERS, player.getX(), player.getY(), player.getZ(), 1.0F, 0.7F,
				level.getRandom().nextLong()));
		}
		ChronoCalculation.feed(player, ChronoCalculation.FEED_PASS);
		ChronoFx.particles(level, player, MagicFx.PALE, player.getX(), player.getY() + 1.0, player.getZ(), 8, 0.35, 0.6, 0.35, 0.0);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 0.6F, 1.7F);
		return true;
	}

	/**
	 * Space while the cue is open: a spinning kick that throws everything round you away (free). The move cuts whatever
	 * was playing short, and you stay intangible until it's done; a time stop can follow it.
	 */
	private static void spin(ServerPlayer player) {
		if (!on(player) || !player.isAlive()) {
			return;
		}
		Fighter fighter = fighter(player);
		ServerLevel level = player.level();
		long now = level.getGameTime();
		if (now >= fighter.dodgeUntil) {
			return;
		}
		fighter.dodgeUntil = -100;
		player.removeAttached(DODGE);
		UUID id = player.getUUID();
		BLOWS.removeIf(b -> b.player().equals(id));
		SHOVES.removeIf(k -> k.player().equals(id));
		fighter.barrageTarget = -1;
		fighter.parryAt = -100;
		Move move = new Move(SPIN, now, -1, 1);
		fighter.busyUntil = now + move.duration();
		fighter.intangibleUntil = Math.max(fighter.intangibleUntil, now + move.duration());
		player.setAttached(MOVE, move);
		SPINS.add(new SpinKick(id, now + move.hitAt(), false));
		fighter.followUntil = now + move.duration() + FOLLOW_TICKS;
		com.jaymospowers.core.Shakes.send(player, SPIN_SHAKE);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.2F, 0.5F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 0.9F, 0.8F);
	}

	/**
	 * Space again after the Space counter: a roll charge spent on stopping time all round you. Both arms pushed out, and
	 * when they're out a Stasis Field opens where you stand (a kick still on its way lands all the same).
	 */
	private static void timeStop(ServerPlayer player) {
		if (!on(player) || !player.isAlive()) {
			return;
		}
		Fighter fighter = fighter(player);
		ServerLevel level = player.level();
		long now = level.getGameTime();
		if (now >= fighter.followUntil || fighter.charges <= 0) {
			return;
		}
		fighter.charges--;
		player.setAttached(CHARGES, fighter.charges);
		fighter.followUntil = -100;
		UUID id = player.getUUID();
		Move move = new Move(PUSH, now, -1, 1);
		fighter.busyUntil = now + move.duration();
		fighter.intangibleUntil = Math.max(fighter.intangibleUntil, now + move.duration());
		player.setAttached(MOVE, move);
		SPINS.add(new SpinKick(id, now + move.hitAt(), true));
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 1.0F, 0.6F);
	}

	/** The time stop lands: arms out, time stops round you. */
	private static void stopTime(ServerPlayer player) {
		ServerLevel level = player.level();
		ChronoPower.flowTimeStop(player, TIME_STOP_SCALE);
		ChronoFx.particles(level, player, GOLD_FLASH, player.getX(), player.getY() + 1.0, player.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
		glyphBurst(level, player.position().add(0.0, 1.0, 0.0));
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 1.2F, 0.5F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 1.5F, 0.6F);
		com.jaymospowers.core.Shakes.send(player, SPIN_LAND_SHAKE);
	}

	/**
	 * A sphere of enchanting glyphs blown out from {@code center}. An enchant particle flies from (position + motion) to
	 * its position, so each is sent at its end point with the motion pointing back to the centre.
	 */
	private static void glyphBurst(ServerLevel level, Vec3 center) {
		net.minecraft.util.RandomSource random = level.getRandom();
		for (int i = 0; i < GLYPH_BURST; i++) {
			// a random direction, flattened a little so more of the burst runs along the ground
			Vec3 dir = new Vec3(random.nextGaussian(), random.nextGaussian() * 0.6, random.nextGaussian());
			if (dir.lengthSqr() < 1.0E-4) {
				continue;
			}
			Vec3 to = dir.normalize().scale(GLYPH_BURST_RADIUS * (0.35 + random.nextDouble() * 0.65));
			level.sendParticles(MagicFx.GLYPH, center.x + to.x, center.y + to.y, center.z + to.z, 0, -to.x, -to.y, -to.z, 1.0);
		}
	}

	/** The spinning kick lands: everything hostile round you is struck and thrown away. */
	private static void spinKick(ServerPlayer player) {
		ServerLevel level = player.level();
		Fighter fighter = fighter(player);
		float weapon = Math.max(0.0F, (float)player.getAttributeValue(Attributes.ATTACK_DAMAGE) - 1.0F) * WEAPON_SHARE;
		float damage = (DAMAGE[SPIN] + weapon) * (1.0F + Math.min(COMBO_MAX_BONUS, fighter.combo * COMBO_BONUS));
		int struck = 0;
		for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(AbilityPower.size(player, SPIN_RADIUS) + 1.0),
			e -> e != player && e.isAlive() && !e.isSpectator() && !(e instanceof ArmorStand) && !player.isAlliedTo(e)
				&& !(e instanceof TamableAnimal pet && pet.isOwnedBy(player)))) {
			Vec3 to = target.position().subtract(player.position()).horizontal();
			double distance = to.length();
			if (distance - target.getBbWidth() * 0.5 > AbilityPower.size(player, SPIN_RADIUS) || !player.hasLineOfSight(target)) {
				continue;
			}
			target.setInvulnerableTime(0);
			if (!target.hurtServer(level, player.damageSources().playerAttack(player), damage)) {
				continue;
			}
			Vec3 away = distance < 1.0E-3 ? player.getLookAngle().horizontal() : to.scale(1.0 / distance);
			unstun(target);
			target.setDeltaMovement(away.scale(SPIN_PUSH).add(0.0, SPIN_LIFT, 0.0));
			target.syncVelocity = true;
			reel(target, FLUNG, 0);
			Vec3 at = target.getBoundingBox().getCenter();
			ChronoFx.crackSound(level, player, at.x, at.y, at.z);
			ChronoFx.particles(level, player, ParticleTypes.CRIT, at.x, at.y, at.z, 8, 0.25, 0.3, 0.25, 0.3);
			struck++;
		}
		if (struck > 0) {
			fighter.lastBlow = level.getGameTime();
			setCombo(player, fighter, fighter.combo + struck);
		}
		// a golden ring thrown out at waist height
		for (int i = 0; i < 32; i++) {
			double a = i / 32.0 * Math.PI * 2.0;
			for (double r = 1.0; r <= AbilityPower.size(player, SPIN_RADIUS); r += 2.0) {
				ChronoFx.particles(level, player, GOLD, player.getX() + Math.cos(a) * r, player.getY() + 0.8, player.getZ() + Math.sin(a) * r, 1, 0.0, 0.0, 0.0, 0.0);
			}
		}
		ChronoFx.particles(level, player, ParticleTypes.SWEEP_ATTACK, player.getX(), player.getY() + 0.9, player.getZ(), 4, 1.2, 0.1, 1.2, 0.0);
		ChronoFx.particles(level, player, GOLD_FLASH, player.getX(), player.getY() + 1.0, player.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.3F, 0.6F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.5F, 1.6F);
		com.jaymospowers.core.Shakes.send(player, SPIN_LAND_SHAKE);
		com.jaymospowers.core.Shakes.around(level, player.position(), AbilityPower.size(player, SPIN_RADIUS) * 2.0, 0.6F, com.jaymospowers.core.Shakes.ticksFor(0.6F), player);
	}

	/**
	 * Right click: every blow held on you is countered, even mid-move (the counter cuts the move short); with none yet,
	 * and nothing playing through, a guard is raised for one about to come.
	 */
	private static void parry(ServerPlayer player) {
		if (!on(player) || !player.isAlive()) {
			return;
		}
		Fighter fighter = fighter(player);
		ServerLevel level = player.level();
		long now = level.getGameTime();
		List<LivingEntity> attackers = new ArrayList<>();
		boolean red = false;
		for (Iterator<Held> it = HELD.iterator(); it.hasNext(); ) {
			Held held = it.next();
			if (held.victim().equals(player.getUUID())) {
				if (held.red()) {
					red = true; // the guard leaves a red blow: only the Dodge key answers it
					continue;
				}
				it.remove();
				if (level.getEntity(held.attacker()) instanceof LivingEntity attacker && attacker.isAlive()) {
					attackers.add(attacker);
				}
			}
		}
		if (attackers.isEmpty()) {
			// (step 2) a blow still winding up, in its last ticks: met as it comes, never held
			for (Coming coming : List.copyOf(COMING)) {
				if (coming.victim().equals(player.getUUID()) && !coming.red() && coming.lands() - now <= PARRY_AHEAD && coming.lands() >= now
					&& level.getEntity(coming.attacker()) instanceof LivingEntity attacker && attacker.isAlive()) {
					answer(player, coming);
					attackers.add(attacker);
				}
			}
		}
		if (attackers.isEmpty() && now - fighter.lastCounter <= NEXT_TICKS) {
			// (step 5) counter to counter: the next blow winding up near you is gone to and answered now
			Coming next = null;
			LivingEntity nextAttacker = null;
			for (Coming coming : COMING) {
				if (coming.victim().equals(player.getUUID()) && !coming.red() && coming.lands() >= now && (next == null || coming.lands() < next.lands())
					&& level.getEntity(coming.attacker()) instanceof LivingEntity attacker && attacker.isAlive()
					&& attacker.distanceTo(player) - attacker.getBbWidth() * 0.5 <= NEXT_REACH && safeWay(level, player, attacker)) {
					next = coming;
					nextAttacker = attacker;
				}
			}
			if (next != null) {
				answer(player, next);
				mark(player);
				ChronoCalculation.feed(player, ChronoCalculation.FEED_COUNTER);
				// one of the counters that closes in: round to its back, over its head, or in for the throw
				int[] closing = {CIRCLE, VAULT, THROW};
				counterOne(player, nextAttacker, closing[level.getRandom().nextInt(closing.length)]);
				return;
			}
		}
		if (attackers.isEmpty() && !red) {
			for (Coming coming : COMING) {
				red |= coming.victim().equals(player.getUUID()) && coming.red();
			}
		}
		mark(player);
		if (!attackers.isEmpty()) {
			counter(player, attackers);
		} else if (red) {
			// a red blow marked on you: the guard key doesn't meet it (a dull click says so); the Dodge key does
			player.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
				net.minecraft.core.Holder.direct(SoundEvents.COMPARATOR_CLICK), SoundSource.PLAYERS, player.getX(), player.getY(), player.getZ(), 0.7F, 0.5F,
				level.getRandom().nextLong()));
		} else if (level.getGameTime() >= fighter.busyUntil) {
			// a guard raised against nothing (yet)
			fighter.parryAt = level.getGameTime();
			player.setAttached(MOVE, new Move(COUNTER, level.getGameTime(), -1, 1));
		}
	}

	/**
	 * A counter begins: whatever was playing (a blow, a counter, the barrage) is cut short, and the counter locks out strikes
	 * until it has played through. Chained to the last counter, or against several attackers, it also shoves the cone in
	 * front of you away when its blow lands.
	 */
	private static void beginCounter(ServerPlayer player, Move move, boolean crowd) {
		// (a Chrono who answers another's held blow is out of any stun, or the answer would land nothing)
		unstun(player);
		Fighter fighter = fighter(player);
		long now = move.start();
		UUID id = player.getUUID();
		BLOWS.removeIf(b -> b.player().equals(id));
		SHOVES.removeIf(s -> s.player().equals(id));
		fighter.barrageTarget = -1;
		fighter.parryAt = -100;
		fighter.busyUntil = now + move.duration();
		if (crowd || now - fighter.lastCounter <= CHAIN_TICKS) {
			SHOVES.add(new Shove(id, now + move.hitAt()));
		}
		fighter.lastCounter = now;
		player.setAttached(MOVE, move);
		// (0.11.40) a counter that lands leaves you out of step with time for a moment, and shakes the screen
		fighter.intangibleUntil = Math.max(fighter.intangibleUntil, now + INTANGIBLE_TICKS);
		com.jaymospowers.core.Shakes.send(player, COUNTER_SHAKE);
	}

	/** Everything hostile in a short cone in front of {@code player} is knocked away. */
	private static void shoveCone(ServerPlayer player, double push, double lift) {
		ServerLevel level = player.level();
		Vec3 look = player.getLookAngle().horizontal();
		look = look.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, player.getYRot()) : look.normalize();
		boolean any = false;
		for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(SHOVE_REACH + 1.0),
			e -> e != player && e.isAlive() && !e.isSpectator() && !(e instanceof ArmorStand) && !player.isAlliedTo(e)
				&& !(e instanceof TamableAnimal pet && pet.isOwnedBy(player)))) {
			Vec3 to = target.position().subtract(player.position()).horizontal();
			double distance = to.length();
			if (distance - target.getBbWidth() * 0.5 > SHOVE_REACH || distance > 1.0E-3 && to.scale(1.0 / distance).dot(look) < SHOVE_CONE
				|| !player.hasLineOfSight(target)) {
				continue;
			}
			Vec3 away = distance < 1.0E-3 ? look : to.scale(1.0 / distance);
			unstun(target);
			target.setDeltaMovement(target.getDeltaMovement().add(away.scale(push)).add(0.0, lift, 0.0));
			target.syncVelocity = true;
			reel(target, FLUNG, 0);
			any = true;
		}
		Vec3 at = player.position().add(look.scale(1.5)).add(0.0, 1.0, 0.0);
		ChronoFx.particles(level, player, ParticleTypes.SWEEP_ATTACK, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
		ChronoFx.particles(level, player, GOLD, at.x, at.y, at.z, 12, 0.8, 0.4, 0.8, 0.0);
		if (any) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 0.7F);
		}
	}

	// ---------------------------------------------------------------- barrage

	/**
	 * C in Time Flow, a grab: locks onto the enemy you look at, within {@link #GRAB_RANGE}, for a barrage of punches. The
	 * client holds you on it; only a counter breaks it off. Returns false (nothing happens, no cooldown) with no one close.
	 */
	static boolean barrage(ServerPlayer player) {
		if (!on(player) || !player.isAlive() || stunned(player)) {
			return false;
		}
		LivingEntity target = lockOn(player);
		if (target == null) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.chrono_grab_none").withStyle(ChatFormatting.GOLD));
			return false;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Fighter fighter = fighter(player);
		UUID id = player.getUUID();
		BLOWS.removeIf(b -> b.player().equals(id));
		Move move = new Move(BARRAGE, now, target.getId(), 1);
		player.setAttached(MOVE, move);
		fighter.barrageTarget = target.getId();
		fighter.barrageStart = now;
		fighter.busyUntil = now + move.duration();
		stun(target, move.duration() + COUNTER_STUN_SLACK);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 1.0F, 1.8F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 0.7F, 1.6F);
		return true;
	}

	/** The enemy nearest where you look (and nearest you), within grabbing reach and in sight. */
	private static LivingEntity lockOn(ServerPlayer player) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		LivingEntity best = null;
		double bestScore = Double.MAX_VALUE;
		for (LivingEntity e : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(GRAB_RANGE + 1.0),
			e -> e != player && e.isAlive() && !e.isSpectator() && !(e instanceof ArmorStand) && !player.isAlliedTo(e)
				&& !(e instanceof TamableAnimal pet && pet.isOwnedBy(player)))) {
			Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
			double distance = to.length();
			if (distance > GRAB_RANGE + e.getBbWidth() * 0.5 || distance < 1.0E-3) {
				continue;
			}
			double aim = to.scale(1.0 / distance).dot(look);
			if (aim < LOCK_CONE || !player.hasLineOfSight(e)) {
				continue;
			}
			double score = (1.0 - aim) + distance * 0.05;
			if (score < bestScore) {
				bestScore = score;
				best = e;
			}
		}
		return best;
	}

	/** One tick of the barrage: a punch every {@link #BARRAGE_EVERY} ticks, the last one throwing everything in front away. */
	private static void tickBarrage(ServerPlayer player, Fighter fighter, long now) {
		ServerLevel level = player.level();
		long t = now - fighter.barrageStart;
		Entity found = level.getEntity(fighter.barrageTarget);
		boolean lost = !(found instanceof LivingEntity living) || !living.isAlive() || escaped(living) || stunned(player)
			|| living.distanceTo(player) - living.getBbWidth() * 0.5 > HIT_REACH + 3.0;
		int n = (int)(t / BARRAGE_EVERY);
		if (lost) {
			// gone (dead, or carried off): the barrage ends on its finishing shove
			fighter.barrageTarget = -1;
			fighter.busyUntil = now;
			player.removeAttached(MOVE);
			shoveCone(player, SHOVE_PUSH, SHOVE_LIFT);
			return;
		}
		LivingEntity target = (LivingEntity)found;
		stun(target, BARRAGE_EVERY + COUNTER_STUN_SLACK);
		if (t % BARRAGE_EVERY != 0 || n >= BARRAGE_PUNCHES) {
			if (n >= BARRAGE_PUNCHES) {
				fighter.barrageTarget = -1;
			}
			return;
		}
		boolean last = n == BARRAGE_PUNCHES - 1;
		player.swing(n % 2 == 0 ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
		float damage = (ChronoPunch.DAMAGE_BASE + ChronoPunch.DAMAGE_PER_LEVEL * com.jaymospowers.core.Mastery.unlocked(player))
			* (1.0F + ChronoPunch.RAMP * n);
		boolean hit = false;
		if (target.distanceTo(player) - target.getBbWidth() * 0.5 <= HIT_REACH) {
			target.setInvulnerableTime(0);
			Vec3 before = target.getDeltaMovement();
			hit = target.hurtServer(level, player.damageSources().playerAttack(player), damage);
			if (hit) {
				if (n == 0) {
					// (the whole barrage fills the meter as one blow)
					fillEvasive(target);
				}
				Vec3 away = target.position().subtract(player.position()).horizontal();
				away = away.lengthSqr() < 1.0E-4 ? player.getLookAngle().horizontal() : away.normalize();
				if (last) {
					unstun(target);
					target.setDeltaMovement(away.scale(BARRAGE_FINISH_PUSH).add(0.0, BARRAGE_FINISH_LIFT, 0.0));
					reel(target, FLUNG, 0);
					// the final blast: one big flash, a burst, a boom
					Vec3 mid = target.getBoundingBox().getCenter();
					ChronoFx.particles(level, player, GOLD_FLASH, mid.x, mid.y, mid.z, 1, 0.0, 0.0, 0.0, 0.0);
					ChronoFx.particles(level, player, ParticleTypes.EXPLOSION, mid.x, mid.y, mid.z, 1, 0.0, 0.0, 0.0, 0.0);
					level.playSound(null, mid.x, mid.y, mid.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.8F, 1.3F);
					com.jaymospowers.core.Shakes.around(level, mid, 12.0, 0.9F);
				} else {
					// held in the moment: no knockback, no lift, a jolt of pain
					target.setDeltaMovement(0.0, Math.min(0.0, before.y), 0.0);
					reel(target, FLINCH, n % 2 == 0 ? 1 : -1);
				}
				clockFace(level, player, target, n);
				// each punch shakes harder than the last
				com.jaymospowers.core.Shakes.send(player, BARRAGE_SHAKE + BARRAGE_SHAKE_STEP * n);
				// blurred fists and sparks, like Chrono Punch's flurry
				Vec3 eye = player.getEyePosition();
				Vec3 look = player.getLookAngle();
				Vec3 fist = eye.add(look.scale(BARRAGE_FIST_AHEAD)).add(0.0, -BARRAGE_FIST_DOWN, 0.0);
				Vec3 side = new Vec3(-look.z, 0.0, look.x);
				if (side.lengthSqr() < 1.0E-6) {
					side = new Vec3(1.0, 0.0, 0.0);
				}
				for (int k = 0; k < 4; k++) {
					Vec3 off = side.scale((k - 1) * BARRAGE_STROKE_SIDE).add(0.0, BARRAGE_STROKE_UP * k, 0.0).add(look.scale(BARRAGE_STROKE_AHEAD * k));
					MagicFx.stroke(level, fist.add(off), fist.add(off).add(look.scale(BARRAGE_STROKE_LENGTH)), BARRAGE_STROKE_WIDTH, BARRAGE_STROKE_COLOR);
				}
				Vec3 atPos = target.getBoundingBox().getCenter();
				ChronoFx.particles(level, player, MagicFx.spark(0xFFE08A, 1.0F), atPos.x, atPos.y, atPos.z, BARRAGE_SPARK_COUNT, 0.2, 0.2, 0.2, 0.2);
				target.syncVelocity = true;
				fighter.lastBlow = now;
				setCombo(player, fighter, fighter.combo + 1);
				Vec3 at = target.getBoundingBox().getCenter();
				ChronoFx.crackSound(level, player, at.x, at.y, at.z);
				ChronoFx.particles(level, player, ParticleTypes.CRIT, at.x, at.y, at.z, 4, 0.25, 0.3, 0.25, 0.25);
				ChronoFx.particles(level, player, GOLD, at.x, at.y, at.z, 3, 0.2, 0.3, 0.2, 0.0);
			}
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), hit ? SoundEvents.PLAYER_ATTACK_STRONG : SoundEvents.PLAYER_ATTACK_WEAK,
			SoundSource.PLAYERS, last ? 1.2F : 0.7F, 1.0F + n * 0.06F);
		if (last) {
			fighter.barrageTarget = -1;
			shoveCone(player, SHOVE_PUSH, SHOVE_LIFT);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 0.8F, 1.5F);
		}
	}

	/** A faint clock face over the hit, facing the puncher, its hand a twelfth further round each punch, and its tick. */
	private static void clockFace(ServerLevel level, ServerPlayer player, LivingEntity target, int n) {
		Vec3 at = target.getBoundingBox().getCenter();
		Vec3 facing = at.subtract(player.getEyePosition()).horizontal();
		facing = facing.lengthSqr() < 1.0E-4 ? player.getLookAngle().horizontal() : facing.normalize();
		// a hair in front of the target, toward you
		Vec3 c = at.subtract(facing.scale(target.getBbWidth() * 0.5 + 0.1));
		Vec3 right = new Vec3(-facing.z, 0.0, facing.x);
		for (int i = 0; i < 12; i++) {
			double a = i / 12.0 * Math.PI * 2.0;
			Vec3 p = c.add(right.scale(Math.sin(a) * CLOCK_RADIUS)).add(0.0, Math.cos(a) * CLOCK_RADIUS, 0.0);
			ChronoFx.particles(level, player, CLOCK_FACE, p.x, p.y, p.z, 1, 0.0, 0.0, 0.0, 0.0);
		}
		double hand = n / 12.0 * Math.PI * 2.0;
		for (int i = 1; i <= 3; i++) {
			double r = CLOCK_RADIUS * i / 4.0;
			Vec3 p = c.add(right.scale(Math.sin(hand) * r)).add(0.0, Math.cos(hand) * r, 0.0);
			ChronoFx.particles(level, player, CLOCK_HAND, p.x, p.y, p.z, 1, 0.0, 0.0, 0.0, 0.0);
		}
		level.playSound(null, c.x, c.y, c.z, SoundEvents.COMPARATOR_CLICK, SoundSource.PLAYERS, 0.6F, n % 2 == 0 ? 1.9F : 1.6F);
	}

	/** Turned aside: each attacker is struck and staggered, the first with the counter's blow. One attacker gets a longer counter. */
	private static void counter(ServerPlayer player, List<LivingEntity> attackers) {
		ChronoCalculation.feed(player, ChronoCalculation.FEED_COUNTER);
		if (attackers.size() == 1) {
			counterOne(player, attackers.get(0));
			return;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		beginCounter(player, new Move(COUNTER, now, attackers.get(0).getId(), 1), true);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS, 1.0F, 1.4F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 0.7F, 1.8F);
		for (LivingEntity attacker : attackers) {
			attacker.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, STAGGER_TICKS, 3, false, false, false), player);
			attacker.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, STAGGER_TICKS, 1, false, false, false), player);
			BLOWS.add(new Blow(player.getUUID(), attacker.getId(), COUNTER, CROWD, now + HIT_AT[COUNTER]));
			Vec3 at = attacker.getEyePosition();
			ChronoFx.particles(level, player, MagicFx.LIGHT, at.x, at.y + 0.3, at.z, 8, 0.2, 0.2, 0.2, 0.05);
		}
	}

	/**
	 * A single attacker's counter: circle to its back, slip aside or deflect (picked at random), then the blow. The attacker
	 * is stunned until the blow lands; a blow from anyone else is held as usual, and countering it cuts this one short. The
	 * client moves the caster (circle, slip) from the synced move.
	 */
	private static void counterOne(ServerPlayer player, LivingEntity attacker) {
		counterOne(player, attacker, CIRCLE + player.level().getRandom().nextInt(THROW - CROWD));
	}

	/** {@link #counterOne(ServerPlayer, LivingEntity)} as {@code variant} ({@link #CIRCLE}..{@link #THROW}). */
	private static void counterOne(ServerPlayer player, LivingEntity attacker, int variant) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		var random = level.getRandom();
		int deflect = random.nextInt(DEFLECTS);
		int side = random.nextBoolean() ? 1 : -1;
		Move move = new Move(COUNTER, now, attacker.getId(), side, variant, deflect);
		beginCounter(player, move, false);
		BLOWS.add(new Blow(player.getUUID(), attacker.getId(), COUNTER, variant, now + move.hitAt()));
		attacker.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, STAGGER_TICKS, 3, false, false, false), player);
		attacker.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, STAGGER_TICKS, 1, false, false, false), player);
		stun(attacker, move.hitAt() + COUNTER_STUN_SLACK);
		Vec3 eye = attacker.getEyePosition();
		ChronoFx.particles(level, player, MagicFx.LIGHT, eye.x, eye.y + 0.3, eye.z, 8, 0.2, 0.2, 0.2, 0.05);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 0.7F, 1.8F);
		switch (variant) {
			case CIRCLE -> {
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.8F, 0.7F);
				ChronoFx.particles(level, player, GOLD, player.getX(), player.getY() + 1.0, player.getZ(), 10, 0.4, 0.5, 0.4, 0.0);
			}
			case SLIP -> level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.PLAYERS, 1.0F, 0.8F);
			case VAULT -> {
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.8F, 1.3F);
				ChronoFx.particles(level, player, GOLD, player.getX(), player.getY() + 0.2, player.getZ(), 12, 0.4, 0.1, 0.4, 0.0);
			}
			case SWEEP -> {
				// the legs taken out: a low sweep along the ground
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 0.6F);
				ChronoFx.particles(level, player, ParticleTypes.SWEEP_ATTACK, attacker.getX(), attacker.getY() + 0.3, attacker.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
			}
			case THROW -> level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.PLAYERS, 1.0F, 0.6F);
			default -> {
				// the blow knocked aside: the attacker reels back a step
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS, 1.0F, 1.2F);
				Vec3 away = attacker.position().subtract(player.position()).horizontal();
				if (away.lengthSqr() > 1.0E-4) {
					attacker.setDeltaMovement(attacker.getDeltaMovement().add(away.normalize().scale(DEFLECT_SHOVE)));
					attacker.syncVelocity = true;
				}
				Vec3 at = player.getEyePosition().add(player.getLookAngle().scale(0.6));
				ChronoFx.particles(level, player, ParticleTypes.CRIT, at.x, at.y - 0.3, at.z, 6, 0.15, 0.15, 0.15, 0.2);
			}
		}
	}

	/**
	 * (From {@code IncomingBlows}) A blow winds up at {@code target}, landing in {@code ticks}; {@code red}: it can't be parried.
	 * In Time Flow it's marked from now (step 2), from an attacker within {@link #COMING_REACH}.
	 */
	public static void coming(ServerPlayer target, LivingEntity attacker, int ticks, boolean red) {
		if (!on(target) || attacker == target || !attacker.isAlive() || attacker.level() != target.level()
			|| attacker.distanceTo(target) - attacker.getBbWidth() * 0.5 > COMING_REACH) {
			return;
		}
		long now = target.level().getGameTime();
		UUID id = target.getUUID();
		COMING.removeIf(c -> c.victim().equals(id) && c.attacker() == attacker.getId());
		COMING.add(new Coming(id, attacker.getId(), now, now + Math.max(1, ticks), red));
		mark(target);
	}

	/** The blow winding up from {@code attacker} at {@code player}, taken off the list as it arrives; null if none was told. */
	private static Coming takeComing(ServerPlayer player, LivingEntity attacker) {
		for (Iterator<Coming> it = COMING.iterator(); it.hasNext(); ) {
			Coming coming = it.next();
			if (coming.victim().equals(player.getUUID()) && coming.attacker() == attacker.getId()) {
				it.remove();
				return coming;
			}
		}
		return null;
	}

	/** Whether {@code attacker}'s blow on {@code player} was answered as it wound up (and so is shed as it arrives). */
	private static boolean answered(ServerPlayer player, LivingEntity attacker, long now) {
		for (Answered a : ANSWERED) {
			if (a.victim().equals(player.getUUID()) && a.attacker() == attacker.getId() && now < a.until()) {
				return true;
			}
		}
		return false;
	}

	/**
	 * {@code coming} is answered before it lands: off the list, its wind-up spoiled (its star and cue go too) where it's a
	 * mob's, and shed if it arrives anyway (a swing nothing stops).
	 */
	private static void answer(ServerPlayer player, Coming coming) {
		COMING.remove(coming);
		ANSWERED.add(new Answered(player.getUUID(), coming.attacker(), coming.lands() + ANSWERED_SLACK));
		Entity attacker = player.level().getEntity(coming.attacker());
		if (attacker instanceof net.minecraft.world.entity.Mob mob) {
			// (ours or a Kingdoms fighter's swing; either way its star goes)
			com.jaymospowers.combat.Tempo.spoil(mob);
			com.jaymospowers.combat.AttackTells.cancel(mob);
		} else if (attacker instanceof LivingEntity living) {
			com.jaymospowers.combat.AttackTells.cancel(living);
		}
	}

	/**
	 * (Step 3) The Dodge key while a red blow is marked on {@code player}: the soonest is answered, and the counter slips them
	 * round to its attacker's back ({@link #CIRCLE}) for the blow. Nothing with no red blow marked.
	 */
	private static void slip(ServerPlayer player) {
		if (!on(player) || !player.isAlive()) {
			return;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		UUID id = player.getUUID();
		Held held = null;
		for (Held h : HELD) {
			if (h.victim().equals(id) && h.red() && (held == null || h.due() < held.due())) {
				held = h;
			}
		}
		LivingEntity attacker = null;
		if (held != null) {
			HELD.remove(held);
			attacker = level.getEntity(held.attacker()) instanceof LivingEntity living && living.isAlive() ? living : null;
		} else {
			Coming coming = null;
			for (Coming c : COMING) {
				if (c.victim().equals(id) && c.red() && c.lands() >= now && (coming == null || c.lands() < coming.lands())) {
					coming = c;
				}
			}
			if (coming != null && level.getEntity(coming.attacker()) instanceof LivingEntity living && living.isAlive()) {
				answer(player, coming);
				attacker = living;
			}
		}
		mark(player);
		if (attacker != null) {
			ChronoCalculation.feed(player, ChronoCalculation.FEED_COUNTER);
			counterOne(player, attacker, CIRCLE);
		}
	}

	/**
	 * Whether the ground between {@code player} and {@code attacker} is safe to be carried over (step 5): every step of the way
	 * has something solid under it within three blocks, and no lava or fire. A counter that would carry you off a ledge or
	 * into lava isn't made.
	 */
	static boolean safeWay(ServerLevel level, ServerPlayer player, LivingEntity attacker) {
		Vec3 from = player.position(), to = attacker.position();
		double length = to.subtract(from).horizontalDistance();
		int steps = Math.max(1, (int)Math.ceil(length / 0.5));
		for (int i = 1; i <= steps; i++) {
			Vec3 at = from.lerp(to, i / (double)steps);
			net.minecraft.core.BlockPos feet = net.minecraft.core.BlockPos.containing(at.x, at.y + 0.1, at.z);
			boolean floor = false;
			for (int down = 0; down <= 3; down++) {
				net.minecraft.core.BlockPos pos = feet.below(down);
				var state = level.getBlockState(pos);
				if (level.getFluidState(pos).is(net.minecraft.tags.FluidTags.LAVA) || state.is(net.minecraft.tags.BlockTags.FIRE)) {
					return false;
				}
				if (down > 0 && !state.getCollisionShape(level, pos).isEmpty()) {
					floor = true;
					break;
				}
			}
			if (!floor) {
				return false;
			}
		}
		return true;
	}

	/** The blows held off {@code player} as they stand now, told to their client ({@link #MARKS}). */
	private static void mark(ServerPlayer player) {
		List<Mark> marks = new ArrayList<>();
		for (Held held : HELD) {
			if (held.victim().equals(player.getUUID())) {
				marks.add(new Mark(held.attacker(), held.start(), held.due(), held.red()));
			}
		}
		for (Coming coming : COMING) {
			if (coming.victim().equals(player.getUUID())) {
				// marked from its wind-up to the end of the hold it would get when it lands
				marks.add(new Mark(coming.attacker(), coming.start(), coming.lands() + PARRY_WINDOW, coming.red()));
			}
		}
		if (marks.isEmpty()) {
			player.removeAttached(MARKS);
		} else if (!marks.equals(player.getAttached(MARKS))) {
			player.setAttached(MARKS, List.copyOf(marks));
		}
	}

	/** A flash over {@code attacker}, its blow held, for everyone near but {@code player}, who sees the counter's mark there. */
	private static void flash(ServerLevel level, ServerPlayer player, LivingEntity attacker) {
		double x = attacker.getX(), y = attacker.getY() + attacker.getBbHeight() + 0.6, z = attacker.getZ();
		for (ServerPlayer viewer : level.players()) {
			if (viewer != player) {
				level.sendParticles(viewer, FLASH, false, false, x, y, z, 1, 0.0, 0.0, 0.0, 0.0);
				level.sendParticles(viewer, MagicFx.LIGHT, false, false, x, y, z, 3, 0.1, 0.1, 0.1, 0.01);
			}
		}
	}

	/** Everything held on {@code player} lands now (the mode ended). */
	private static void release(ServerPlayer player) {
		List<Held> due = new ArrayList<>();
		HELD.removeIf(h -> h.victim().equals(player.getUUID()) && due.add(h));
		COMING.removeIf(c -> c.victim().equals(player.getUUID()));
		mark(player);
		for (Held held : due) {
			hit(player, held);
		}
	}

	private static void hit(ServerPlayer player, Held held) {
		landing = true;
		try {
			player.hurtServer(player.level(), held.source(), held.amount());
		} finally {
			landing = false;
		}
	}

	private static void tick(MinecraftServer server) {
		if (!STUNNED.isEmpty()) {
			for (Iterator<LivingEntity> it = STUNNED.iterator(); it.hasNext(); ) {
				LivingEntity entity = it.next();
				Long until = entity.getAttached(STUN);
				if (until == null || entity.isRemoved() || !entity.isAlive() || entity.level().getGameTime() >= until) {
					it.remove();
					entity.removeAttached(STUN);
				}
			}
		}
		if (!REELING.isEmpty()) {
			for (Iterator<LivingEntity> it = REELING.iterator(); it.hasNext(); ) {
				LivingEntity entity = it.next();
				Reel reel = entity.getAttached(REEL);
				long t = reel == null ? 0 : entity.level().getGameTime() - reel.start();
				boolean over = reel == null || entity.isRemoved() || !entity.isAlive()
					|| (reel.kind() == FLINCH ? t >= FLINCH_TICKS : reel.kind() == STRIKE ? t >= STRIKE_TICKS : t >= FLUNG_TICKS || t >= FLUNG_MIN && entity.onGround());
				if (over) {
					it.remove();
					entity.removeAttached(REEL);
				}
			}
		}
		if (!HELD.isEmpty()) {
			// walk a copy: a lethal held blow downs the player, and Chrono's onDowned calls stop(), whose release()
			// takes that player's other held blows out of HELD mid-walk
			for (Held held : new ArrayList<>(HELD)) {
				if (!HELD.contains(held)) {
					continue;
				}
				ServerPlayer player = server.getPlayerList().getPlayer(held.victim());
				if (player == null || !player.isAlive()) {
					HELD.remove(held);
					if (player != null) {
						mark(player);
					}
					continue;
				}
				ServerLevel level = player.level();
				Entity attacker = level.getEntity(held.attacker());
				long now = level.getGameTime();
				if (attacker == null || !attacker.isAlive()) {
					HELD.remove(held);
					mark(player);
					continue;
				}
				if (now < held.due()) {
					if ((held.due() - now) % 3 == 0 && attacker instanceof LivingEntity living) {
						flash(level, player, living);
					}
					continue;
				}
				// too late: it lands, and the combo breaks
				HELD.remove(held);
				mark(player);
				hit(player, held);
				Fighter fighter = FIGHTERS.get(player.getUUID());
				if (fighter != null) {
					setCombo(player, fighter, 0);
				}
			}
		}
		if (!COMING.isEmpty()) {
			for (Iterator<Coming> it = COMING.iterator(); it.hasNext(); ) {
				Coming coming = it.next();
				ServerPlayer player = server.getPlayerList().getPlayer(coming.victim());
				Entity attacker = player == null ? null : player.level().getEntity(coming.attacker());
				// past its landing with nothing arriving (it whiffed or was called off), or its attacker gone
				if (player == null || !player.isAlive() || !on(player) || attacker == null || !attacker.isAlive()
					|| player.level().getGameTime() > coming.lands() + 3) {
					it.remove();
					if (player != null) {
						mark(player);
					}
				}
			}
		}
		if (!ANSWERED.isEmpty()) {
			ANSWERED.removeIf(a -> {
				ServerPlayer player = server.getPlayerList().getPlayer(a.victim());
				return player == null || player.level().getGameTime() >= a.until();
			});
		}
		if (!BLOWS.isEmpty()) {
			// walk a copy: a landed blow on a Chrono player who parried runs counter(), which adds to and
			// removes from BLOWS mid-walk
			for (Blow blow : new ArrayList<>(BLOWS)) {
				if (!BLOWS.contains(blow)) {
					continue;
				}
				ServerPlayer player = server.getPlayerList().getPlayer(blow.player());
				if (player == null) {
					BLOWS.remove(blow);
					continue;
				}
				if (player.level().getGameTime() < blow.due()) {
					continue;
				}
				BLOWS.remove(blow);
				if (player.level().getEntity(blow.target()) instanceof LivingEntity target) {
					land(player, target, blow.style(), blow.variant());
				}
			}
		}
		if (!SPINS.isEmpty()) {
			// walk a copy: a spin kick that downs another Chrono player runs their stop(), which takes their
			// kicks out of SPINS mid-walk
			for (SpinKick kick : new ArrayList<>(SPINS)) {
				if (!SPINS.contains(kick)) {
					continue;
				}
				ServerPlayer player = server.getPlayerList().getPlayer(kick.player());
				if (player == null || !on(player) || !player.isAlive()) {
					SPINS.remove(kick);
				} else if (player.level().getGameTime() >= kick.due()) {
					SPINS.remove(kick);
					if (kick.stop()) {
						stopTime(player);
					} else {
						spinKick(player);
					}
				}
			}
		}
		if (!SHOVES.isEmpty()) {
			for (Iterator<Shove> it = SHOVES.iterator(); it.hasNext(); ) {
				Shove shove = it.next();
				ServerPlayer player = server.getPlayerList().getPlayer(shove.player());
				if (player == null || !on(player)) {
					it.remove();
				} else if (player.level().getGameTime() >= shove.due()) {
					it.remove();
					shoveCone(player, SHOVE_PUSH, SHOVE_LIFT);
				}
			}
		}
	}

	static void clear() {
		HELD.clear();
		COMING.clear();
		ANSWERED.clear();
		BLOWS.clear();
		SHOVES.clear();
		SPINS.clear();
		REELING.clear();
		GRANTED.clear();
		FIGHTERS.clear();
		STUNNED.clear();
		ESCAPED.clear();
	}

	/** A strike's style for a target this far away (and the n-th close blow of the combo). */
	public static int styleFor(double distance, int n) {
		if (distance > MID) {
			return KICK;
		}
		if (distance > CLOSE) {
			return LUNGE;
		}
		return n % 3 == 0 ? JAB : n % 3 == 1 ? HOOK : UPPERCUT;
	}
}
