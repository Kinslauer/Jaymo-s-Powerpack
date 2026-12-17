package com.jaymospowers.power.zfighter;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.LockOn;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.wounds.Breaks;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The hold combo (left mouse held, bare-handed): a run of martial-arts blows thrown one after another on their own,
 * ending in a finisher that sends the foe flying. It grows with him ({@link #tier}): a fresh fighter steps in with a jab,
 * a reverse punch, an elbow and a chi palm; a seasoned one adds knees, sweeps, crescent, axe and spinning kicks, throws
 * them faster and hits harder, up to a ten-blow string ending in the rising dragon fist. Holding on, he starts again
 * after a breath.
 * <p>
 * Every blow is stepped into ({@link #STEP_IN}): a small real step toward the foe (or ahead, at nothing), never over a
 * ledge; a foe a little out of reach gets a proper lunge. Each blow is a real punch (the fists' damage, ki per punch, TP,
 * mastery); between blows the foe is held reeling so the string lands. The leg sweep trips it, the double palm shoves it
 * back, knees pop it up. Everyone sees the moves ({@link #MOVE}); the client draws them ({@code ZFighterComboPose}), and
 * shadowboxing ({@code Shadowbox}) practises the same set.
 * <p>
 * With combat mode on, the hold combo stands aside: his moves are thrown as its 4-hit string's blows
 * instead ({@link #clashSwing}).
 */
public final class ZFighterCombo {
	/**
	 * The moves (the martial-arts set the client's pose table and shadowboxing share): the lead jab (a step in), the reverse
	 * punch (hip turned through), the rear elbow, the chi palm (open-hand thrust, a puff of light), the rising knee, the
	 * front snap kick, the roundhouse, the leg sweep (trips the foe), the crescent kick, the axe kick, the spinning back
	 * kick, the spinning hook kick, the double palm (a heavy shove), the flying knee, the flying double kick and the rising
	 * dragon fist (a jumping uppercut that lifts the foe high).
	 */
	public static final int JAB = 0, REVERSE_PUNCH = 1, ELBOW = 2, CHI_PALM = 3, RISING_KNEE = 4, FRONT_KICK = 5, ROUNDHOUSE = 6,
		LEG_SWEEP = 7, CRESCENT_KICK = 8, AXE_KICK = 9, SPIN_BACK_KICK = 10, SPIN_HOOK_KICK = 11, DOUBLE_PALM = 12, FLYING_KNEE = 13,
		FLYING_DOUBLE_KICK = 14, DRAGON_FIST = 15, TORNADO_KICK = 16;
	public static final int MOVES = 17;

	/** Each tier's string, the last move its finisher. */
	static final int[][] STRINGS = {
		{JAB, REVERSE_PUNCH, ELBOW, CHI_PALM},
		{JAB, REVERSE_PUNCH, FRONT_KICK, ROUNDHOUSE, DOUBLE_PALM},
		{JAB, REVERSE_PUNCH, RISING_KNEE, LEG_SWEEP, AXE_KICK, SPIN_BACK_KICK},
		{JAB, REVERSE_PUNCH, ELBOW, CRESCENT_KICK, ROUNDHOUSE, FLYING_KNEE, TORNADO_KICK, CHI_PALM, SPIN_HOOK_KICK},
		{JAB, REVERSE_PUNCH, ELBOW, RISING_KNEE, LEG_SWEEP, CRESCENT_KICK, SPIN_BACK_KICK, DOUBLE_PALM, TORNADO_KICK, FLYING_DOUBLE_KICK, DRAGON_FIST},
	};
	/**
	 * (0.18.47, Andy: "Kicks only") Each tier's string with both arms broken ({@link Breaks#armless}): the hands can't
	 * hit, so it's all knees and kicks, the last its finisher. Kicks never lose damage to broken arms ({@link #fists}).
	 */
	static final int[][] KICK_STRINGS = {
		{FRONT_KICK, FRONT_KICK, ROUNDHOUSE},
		{FRONT_KICK, ROUNDHOUSE, LEG_SWEEP, ROUNDHOUSE},
		{RISING_KNEE, FRONT_KICK, LEG_SWEEP, AXE_KICK, SPIN_BACK_KICK},
		{RISING_KNEE, CRESCENT_KICK, ROUNDHOUSE, FLYING_KNEE, LEG_SWEEP, TORNADO_KICK, SPIN_HOOK_KICK},
		{RISING_KNEE, LEG_SWEEP, CRESCENT_KICK, SPIN_BACK_KICK, FLYING_KNEE, AXE_KICK, ROUNDHOUSE, TORNADO_KICK, FLYING_DOUBLE_KICK},
	};
	/**
	 * Ticks a blow takes, by tier (the finisher takes {@link #FINISHER_LENGTH} times as long). (0.13.34) Twice as slow
	 * as they were: the blows ran into each other and the animations stumbled over one another. Finesse speeds them
	 * back up ({@link #speed}).
	 */
	static final int[] STEP_TICKS = {16, 14, 12, 10, 8};
	static final float FINISHER_LENGTH = 1.6F;
	/** Ticks to catch his breath after a finisher before the string starts over, by tier. */
	static final int[] RECOVER_TICKS = {24, 22, 20, 18, 16};
	/**
	 * (0.13.34) Finesse (Jaymo's Kingdoms' attribute, read off its attack-speed share: 2.5% a point, 10 at most)
	 * quickens the string: this much faster per share of attack speed it gives (6 makes each point 15% faster, 10
	 * points two and a half times as fast, past the old speed). A blow never takes fewer than {@code MIN_STEP_TICKS}.
	 */
	static final double FINESSE_SPEED = 6.0;
	static final int MIN_STEP_TICKS = 3;
	private static final net.minecraft.resources.Identifier FINESSE_MODIFIER =
		net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymoskingdoms", "stat_finesse");
	/**
	 * A blow hits for this share of his fists, by tier: less each tier, since the strings get longer and faster (about
	 * 1.5 fists a second at the start, 1.7 at the top, before kicks)...
	 */
	static final float[] HIT_SHARE = {0.6F, 0.52F, 0.45F, 0.4F, 0.34F};
	/** ...times the move's own weight (punches 1, kicks harder), in move order. */
	static final float[] MOVE_WEIGHT = {1.0F, 1.0F, 1.1F, 1.0F, 1.15F, 1.25F, 1.3F, 1.15F, 1.25F, 1.35F, 1.4F, 1.4F, 1.1F, 1.3F, 1.35F, 1.2F, 1.45F};
	/** The finisher hits for this many fists, by tier, and throws the foe this far (horizontal, up). */
	static final float[] FINISHER_SHARE = {1.4F, 1.45F, 1.5F, 1.55F, 1.6F};
	static final double[] FINISHER_PUSH = {1.4, 1.6, 1.9, 2.2, 2.7};
	static final double[] FINISHER_LIFT = {0.4, 0.45, 0.5, 0.55, 0.7};
	/** The rising dragon fist (a finisher) throws the foe mostly up: this far along, this high (about 5 blocks). */
	static final double DRAGON_PUSH = 0.5;
	static final double DRAGON_LIFT = 1.0;
	/** Knees pop the foe up this much (the rising knee, the flying knee). */
	static final double KNEE_LIFT = 0.3;
	static final double FLYING_KNEE_LIFT = 0.25;
	/** The leg sweep trips it: off its feet (popped up this much, its sliding stopped) and slowed hard this long. */
	static final double SWEEP_POP = 0.22;
	static final int SWEEP_TICKS = 20;
	static final int SWEEP_SLOW = 4;
	/** The double palm (mid-string) shoves the foe back this far and up; the next blow chases it. */
	static final double PALM_SHOVE = 0.7;
	static final double PALM_SHOVE_LIFT = 0.15;
	/** Reach past his own interaction range, and how far he steps in after a foe a little out of reach. */
	static final double REACH_BONUS = 0.3;
	static final double LUNGE_RANGE = 2.5;
	static final double LUNGE_SPEED = 0.28;
	static final double LUNGE_PER_TIER = 0.05;
	/**
	 * The step into every blow, by move (blocks a tick added to his motion; on the ground that carries him about
	 * {@link #STEP_PROBE} times as far: a fifth to a quarter of a block). Flying moves go further, through the air.
	 */
	static final double[] STEP_IN = {0.1, 0.08, 0.09, 0.1, 0.07, 0.06, 0.06, 0.04, 0.06, 0.07, 0.04, 0.05, 0.12, 0.08, 0.08, 0.1, 0.08};
	/** Closer than this (centre to the foe's edge) he doesn't step any more: the step is all in the hips. */
	static final double STEP_MIN_GAP = 0.9;
	/** A hop up into the flying knee and the flying double kick, and the dragon fist's jump (about 3/4 of a block). */
	static final double HOP_FLYING = 0.25;
	static final double HOP_DRAGON = 0.34;
	/** How far ahead he looks for ground before a step (times the step), on the ground and for a hop. */
	/**
	 * The hooking kicks pull the foe in toward him as they land (a share of a block's travel, by move; 0: none), and the
	 * tornado kick also catches whoever stands round him ({@link #TORNADO_RADIUS}, {@link #TORNADO_SHARE} of its blow).
	 */
	static final double PULL_CRESCENT = 0.35, PULL_HOOK = 0.45, PULL_TORNADO = 0.55;
	/** Closer than this (blocks, flat) a foe is no longer pulled. */
	static final double PULL_MIN_GAP = 1.1;
	static final double TORNADO_RADIUS = 2.4;
	static final float TORNADO_SHARE = 0.6F;
	/**
	 * Sprinting into a string opens it with a running two-footed jump kick (the flying double kick, thrown from a dash): how
	 * fast he goes in, the hop, and how long before the next one (ticks).
	 */
	static final double DASH_SPEED = 0.5, HOP_DASH = 0.3;
	static final int DASH_COOLDOWN = 120;
	/** How much a finisher weighs in a clash of blows, times its damage. */
	static final float CLASH_STRENGTH = 1.5F;
	static final double STEP_PROBE = 2.5;
	static final double HOP_PROBE = 5.0;
	/** A step is only taken if there's ground ahead no more than this many blocks down. */
	static final int LEDGE_DROP = 1;
	/** How much of a struck foe's sliding is left between blows (it reels on the spot). */
	static final double REEL = 0.15;
	/** Food each blow costs. */
	static final float EXHAUSTION = 0.06F;
	/** Screen shake: each blow (his own screen), and the finisher (everyone near). */
	static final float HIT_SHAKE = 0.12F;
	static final float HIT_SHAKE_PER_TIER = 0.03F;
	static final float FINISHER_SHAKE = 0.6F;
	static final float FINISHER_SHAKE_PER_TIER = 0.15F;
	/**
	 * (0.16.10, Andy: Viltrumite-style fights) The foe a finisher sends flying slams into the wall or ground it meets
	 * for this share of his fists more ({@link ZFighterImpact}); holding on, he rushes after it once he's caught his
	 * breath, if it's no further than {@code CHASE_RANGE} and he can see it, at this many blocks a tick by tier, for
	 * at most {@code RUSH_TICKS}, and the next string starts on it.
	 */
	static final float SLAM_SHARE = 0.6F;
	static final double CHASE_RANGE = 14.0;
	static final double[] RUSH_SPEED = {0.8, 0.9, 1.0, 1.15, 1.3};
	static final int RUSH_TICKS = 14;
	/** No fall damage this long after a rush (he may have rushed up into the air after a foe). */
	static final int RUSH_SAFE_TICKS = 60;

	/** Tier gates: abilities unlocked for tiers 1 and 2; tier 3 once ascended; tier 4 once Super 2 is learned. */
	static final int TIER1_UNLOCKED = 2;
	static final int TIER2_UNLOCKED = Mastery.ALL;
	static final int TIER4_FORMS = 2;

	/**
	 * The move he's throwing, for everyone's client: {@code serial << 16 | ticks << 8 | move}. The serial changes with
	 * every blow, so the same move twice still starts over. Not saved.
	 */
	public static final AttachmentType<Integer> MOVE = AttachmentRegistry.create(JaymosPowers.id("zfighter_combo"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	public static int move(int packed) {
		return packed & 0xFF;
	}

	public static int ticks(int packed) {
		return Math.max(1, packed >> 8 & 0xFF);
	}

	public static int serial(int packed) {
		return packed >>> 16;
	}

	/** Thrown with a leg (no hand swings in first person; a heavier sound). */
	public static boolean kick(int move) {
		return switch (move) {
			case RISING_KNEE, FRONT_KICK, ROUNDHOUSE, LEG_SWEEP, CRESCENT_KICK, AXE_KICK, SPIN_BACK_KICK, SPIN_HOOK_KICK, FLYING_KNEE,
				FLYING_DOUBLE_KICK, TORNADO_KICK -> true;
			default -> false;
		};
	}

	/** A string in progress. */
	private static final class Run {
		final int tier;
		/** The moves this string throws ({@link #STRINGS}, or {@link #KICK_STRINGS} with both arms broken). */
		final int[] string;
		int step;
		long stepAt;
		int length;
		boolean struck;
		/** Until when he catches his breath after a finisher (-1: he isn't). */
		long recoverUntil = -1L;
		@Nullable UUID target;
		int serial;
		/** A Verdant's blow stretching (the limb, {@link ZFighterStretchCombo}; -1: a plain blow), and whether it's snapped back. */
		int limb = -1;
		boolean snapped;
		/** The foe the finisher sent flying (chased after the breath), and until when he's rushing after it (-1: he isn't). */
		@Nullable UUID chase;
		long rushUntil = -1L;
		long rushedAt = -1L;
		/** The string opens with a running jump kick. */
		final boolean dash;

		Run(ServerPlayer player) {
			this.tier = tier(player);
			// no arms to strike with, or both full of what he's carrying (ArmsFull): his legs do it all
			int[] base = (Breaks.armless(player) || com.jaymospowers.core.ArmsFull.both(player) ? KICK_STRINGS : STRINGS)[this.tier];
			long now = player.level().getGameTime();
			this.dash = player.isSprinting() && player.onGround() && this.tier >= 1 && now >= DASHED.getOrDefault(player.getUUID(), 0L);
			if (this.dash) {
				DASHED.put(player.getUUID(), now + DASH_COOLDOWN);
				int[] opened = new int[base.length + 1];
				opened[0] = FLYING_DOUBLE_KICK;
				System.arraycopy(base, 0, opened, 1, base.length);
				this.string = opened;
			} else {
				this.string = base;
			}
		}
	}

	private static final Map<UUID, Boolean> HELD = new HashMap<>();
	private static final Map<UUID, Run> RUNS = new HashMap<>();
	/** When each fighter may open a string with a running jump kick again (game time). */
	private static final Map<UUID, Long> DASHED = new HashMap<>();

	private ZFighterCombo() {
	}

	static void init() {
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			HELD.remove(handler.player.getUUID());
			RUNS.remove(handler.player.getUUID());
			DASHED.remove(handler.player.getUUID());
			CLASH.remove(handler.player.getUUID());
		});
	}

	// ---- in the string ----

	/**
	 * Andy (2026-11-29): "the z fighter hold attack animations should instead be mapped into the 4 hit combo system, and
	 * loop through their unlocked animations". With combat mode on, his blows are its 4-hit string (its
	 * timing, reach and damage), each thrown as one of his moves: the first three step through the light moves he has
	 * unlocked ({@link #clashMoves}), the fourth through his finishers, each picking up where the last string left off. A
	 * blow thrown out of a forward dash is the running jump kick ("the jump kick works as a dash extender",
	 * {@link #CLASH_DASH_SPEED}). The moves keep what they do as they land ({@link #clashLanded}).
	 */
	private static final class Clash {
		int light;
		int finisher;
		/** The move his last blow threw (-1: none yet), whether it was the fourth, and until when it's drawn. */
		int move = -1;
		boolean fourth;
		long until;
		int serial;
		/** The blow whose tornado kick has already caught everyone round him (it hits several foes, the ring once). */
		int ringSerial = -1;
		/** The blow whose food, mastery and trial count are already paid (it may land on several foes). */
		int paidSerial = -1;
		/** A Verdant's limb stretching out on this blow (-1: none), the foe it's going for, and whether it has struck. */
		int limb = -1;
		@Nullable UUID reachFor;
		boolean reached;
		/** This blow is held, with ki behind it (paid). */
		boolean kiCharged;
	}

	/**
	 * Andy (2026-11-29): "the verdant should have the flashy stretches in his strings, by holding the button it should
	 * extend the limb per strike, so they can alternate on the fly", and every set's held blow is red and gets through
	 * guards ({@code Fighting}). A Verdant's held blow shoots its arm (a leg for kicks, both arms for the double
	 * palm and the finishers) out to the foe he's on, up to {@link ZFighterStretchCombo#STRETCH_RANGE} blocks, and lands
	 * there; a tap stays a plain blow in reach. Anyone else's held blow is ki-charged: {@link #HELD_KI} ki for
	 * {@link #HELD_KI_DAMAGE} more, with a flash of his aura. A Verdant's dash attack is the jump kick with the leg stretched
	 * out to the foe.
	 */
	static final float HELD_KI = 4.0F, HELD_KI_DAMAGE = 0.3F;
	/** Closer than this (blocks, to the foe's edge) the string's own blow hits it, so a stretch leaves it to that. */
	static final double CLASH_REACH = 2.0;

	private static final Map<UUID, Clash> CLASH = new HashMap<>();

	/** His martial arts as a move set of the string ({@code Fighting}): bare-handed, not the Great Ape. */
	public static final com.jaymospowers.compat.ClashMoveSet CLASH_SET = new com.jaymospowers.compat.ClashMoveSet() {
		@Override
		public int swing(ServerPlayer player, Blow blow) {
			return clashSwing(player, blow.variant(), blow.rate(), blow.outOfDash());
		}

		@Override
		public void held(ServerPlayer player, int left) {
			clashHeld(player, left);
		}

		@Override
		public void cancelled(ServerPlayer player) {
			Clash clash = CLASH.get(player.getUUID());
			if (clash != null) {
				clash.until = Long.MIN_VALUE;
				clashTick(player);
			}
		}

		@Override
		public void reach(ServerPlayer player) {
			clashReach(player);
		}

		@Override
		public float damage(ServerPlayer player, LivingEntity target, int variant, float damage, boolean held) {
			return clashDamage(player, target, variant, damage, held);
		}

		@Override
		public void landed(ServerPlayer player, LivingEntity target, int variant, float damage) {
			clashLanded(player, target, variant, damage);
		}
	};
	/** A blow is drawn this long, a fourth this long, at the string's own speed (its blow lands halfway, as ours do). */
	static final int CLASH_BLOW_TICKS = 10, CLASH_FOURTH_TICKS = 12;
	/**
	 * The running jump kick out of a forward dash: how fast it carries him on at most (blocks a tick; less as the foe is
	 * nearer) and the hop into it, kept low so he's down again before the next click (off the ground three ticks, the
	 * attack key is the air combo's, {@code FightingClient}).
	 */
	static final double CLASH_DASH_SPEED = 0.5, CLASH_DASH_HOP = 0.12;
	/** The rising dragon fist as a fourth blow: what's left of the throw along, and the lift (the string's throw is low). */
	static final double CLASH_DRAGON_ALONG = 0.5, CLASH_DRAGON_LIFT = 0.55;

	/**
	 * His moves at his tier, in the order the strings bring them in (each once): the light ones (every move of a string
	 * but its last) or the finishers (each string's last). Kicks only with no arms to strike with, or both full.
	 */
	/**
	 * The blows each movement key throws by shape ({@code combat.strings.Steer}), the first he knows: W the jab in, A the
	 * elbow or a kick round from the left, D the reverse punch from the right, S a kick that reaches.
	 */
	private static final int[][] STEERED = {
		{JAB, FRONT_KICK, RISING_KNEE},
		{ELBOW, ROUNDHOUSE, CRESCENT_KICK, LEG_SWEEP},
		{REVERSE_PUNCH, ROUNDHOUSE, SPIN_BACK_KICK, CRESCENT_KICK},
		{FRONT_KICK, SPIN_BACK_KICK, AXE_KICK, ROUNDHOUSE},
	};

	/** The light blow a {@code keyed} click (W 0, A 1, D 2, S 3) throws of {@code moves}: its shape's, else its place's. */
	static int steered(int[] moves, int keyed) {
		for (int wanted : STEERED[keyed]) {
			for (int move : moves) {
				if (move == wanted) {
					return move;
				}
			}
		}
		return moves[Math.floorMod(keyed, moves.length)];
	}

	static int[] clashMoves(ServerPlayer player, int tier, boolean finishers) {
		int[][] strings = Breaks.armless(player) || com.jaymospowers.core.ArmsFull.both(player) ? KICK_STRINGS : STRINGS;
		java.util.LinkedHashSet<Integer> moves = new java.util.LinkedHashSet<>();
		for (int t = 0; t <= tier; t++) {
			int[] string = strings[t];
			if (finishers) {
				moves.add(string[string.length - 1]);
			} else {
				for (int i = 0; i < string.length - 1; i++) {
					moves.add(string[i]);
				}
			}
		}
		return moves.stream().mapToInt(Integer::intValue).toArray();
	}

	/**
	 * Andy (2026-11-29): "When z fighters enter a mode they get an extra attack per string". The blows a Z Fighter's mode
	 * adds to each of the strings before its finisher ({@code Fighting#comboIndex}): one a tier of the form
	 * he's in (Super 1 one, Super 2 two, and so on; the newer forms their set tier, {@link ZFighterForms#tier}), none in
	 * base form. Whatever he holds and whichever move set throws the blows.
	 */
	public static int clashExtraBlows(ServerPlayer player) {
		if (!Powers.has(player, ZFighterPower.INSTANCE)) {
			return 0;
		}
		ZFighterPower.Live live = ZFighterPower.live(player);
		return live.form == 0 ? 0 : Math.max(0, live.tier());
	}

	/**
	 * The moves {@code player}'s bare-handed string can be set to (Andy, 2026-12-10: "let him pick his string from his own
	 * combo blows too"): every move his strings have brought in at his tier, light or finisher, in the order they came. Either side.
	 */
	public static int[] pickableMoves(Player player) {
		int tier = tier(player);
		java.util.LinkedHashSet<Integer> moves = new java.util.LinkedHashSet<>();
		for (int t = 0; t <= tier && t < STRINGS.length; t++) {
			for (int move : STRINGS[t]) {
				moves.add(move);
			}
		}
		return moves.stream().mapToInt(Integer::intValue).toArray();
	}

	/** Whether the string's blow is his to throw as one of his moves: a Z Fighter, bare-handed, not the Great Ape. */
	private static boolean clashes(ServerPlayer player) {
		return Powers.has(player, ZFighterPower.INSTANCE) && player.getMainHandItem().isEmpty() && !ZFighterLineage.ape(player)
			&& !Powers.silenced(player) && !running(player);
	}

	/**
	 * From {@code Fighting#ownSwing}: The string is starting blow {@code variant} (3 the fourth) at {@code rate}
	 * (its speed, 1 normal); {@code outOfDash}, he dashed forward a moment ago. True if he throws it as one of his moves
	 * (drawn on everyone's client through {@link #MOVE}), so its own motion is left out: {@code Fighting.THROWN},
	 * or {@code LUNGE} for the jump kick out of a dash; {@code NOT_OURS} if it isn't his.
	 */
	public static int clashSwing(ServerPlayer player, int variant, float rate, boolean outOfDash) {
		if (!clashes(player)) {
			return com.jaymospowers.combat.Fighting.NOT_OURS;
		}
		Clash clash = CLASH.computeIfAbsent(player.getUUID(), id -> new Clash());
		int tier = tier(player);
		boolean fourth = variant >= com.jaymospowers.combat.Fighting.FOURTH;
		int move;
		boolean lunge = outOfDash && tier >= 1 && player.onGround();
		ZFighterStretchCombo.clear(player);
		clash.limb = -1;
		clash.reachFor = null;
		clash.reached = false;
		clash.kiCharged = false;
		if (lunge) {
			// the running jump kick, carried on out of the dash: no further than the foe, never over a ledge
			move = FLYING_DOUBLE_KICK;
			boolean verdant = ZFighterStretchCombo.verdant(player);
			LivingEntity foe = inFront(player, verdant ? ZFighterStretchCombo.STRETCH_RANGE : far(player));
			if (verdant && foe != null) {
				// a Verdant's leg goes the rest of the way
				stretchAt(player, clash, foe, ZFighterStretchCombo.RIGHT_LEG, Math.round(2 * CLASH_BLOW_TICKS / Math.max(0.1F, rate)));
			}
			Vec3 dir = foe == null ? Vec3.directionFromRotation(0.0F, player.getYRot()) : foe.position().subtract(player.position());
			dir = new Vec3(dir.x, 0.0, dir.z);
			double speed = CLASH_DASH_SPEED;
			if (foe != null) {
				double gap = player.position().distanceTo(foe.position()) - foe.getBbWidth() * 0.5;
				speed = net.minecraft.util.Mth.clamp((gap - STEP_MIN_GAP) / STEP_PROBE, 0.0, CLASH_DASH_SPEED);
			}
			if (dir.lengthSqr() < 1.0E-4 || !footing(player, dir.normalize(), speed * HOP_PROBE + player.getBbWidth() * 0.5)) {
				speed = 0.0;
			} else {
				dir = dir.normalize();
			}
			player.setDeltaMovement(player.getDeltaMovement().add(dir.x * speed, CLASH_DASH_HOP, dir.z * speed));
			player.syncVelocity = true;
		} else {
			int[] moves = clashMoves(player, tier, fourth);
			int at = fourth ? clash.finisher++ : clash.light++;
			move = moves[Math.floorMod(at, moves.length)];
			// (steered by a movement key, combat.strings.Steer: the blow of that key's shape he knows)
			int keyed = fourth ? -1 : com.jaymospowers.combat.strings.StringEngine.steeredPlace(player);
			if (keyed >= 0) {
				move = steered(moves, keyed);
			}
			// (his string picked on the menu's page for his bare hands: combat.StringPicks; with no arms to strike with, kicks as ever)
			if (!Breaks.armless(player) && !com.jaymospowers.core.ArmsFull.both(player)) {
				Integer picked = com.jaymospowers.combat.StringPicks.zPicked(player, com.jaymospowers.combat.Fighting.blowNumber(player), fourth,
					pickableMoves(player));
				if (picked != null) {
					move = picked;
				}
			}
		}
		int ticks = Math.max(MIN_STEP_TICKS, Math.round((fourth ? CLASH_FOURTH_TICKS : CLASH_BLOW_TICKS) / Math.max(0.1F, rate)));
		// (the Within: his move by its number, combat.moves.MoveData)
		com.jaymospowers.combat.moves.MoveData.thrown(player, "zfighter_bare", move);
		clash.serial = clash.serial + 1 & 0x7FFF;
		clash.move = move;
		clash.fourth = fourth;
		clash.until = player.level().getGameTime() + ticks;
		player.setAttached(MOVE, clash.serial << 16 | Math.min(255, ticks) << 8 | move);
		if (!kick(move)) {
			player.swing(move == JAB ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		}
		return lunge ? com.jaymospowers.combat.Fighting.LUNGE : com.jaymospowers.combat.Fighting.THROWN;
	}

	/** His limb starts out toward {@code foe} over {@code ticks} (it's furthest out halfway, as the blow lands). */
	private static void stretchAt(ServerPlayer player, Clash clash, LivingEntity foe, int limb, int ticks) {
		clash.limb = limb;
		clash.reachFor = foe.getUUID();
		ZFighterStretchCombo.begin(player, limb, Math.max(MIN_STEP_TICKS, ticks), foe);
	}

	/**
	 * From {@code Fighting}: his blow turned held, {@code left} ticks before it lands (its wind-up already made
	 * longer). A Verdant's limb goes out to the foe; anyone else puts ki behind it.
	 */
	public static void clashHeld(ServerPlayer player, int left) {
		Clash clash = CLASH.get(player.getUUID());
		if (clash == null || clash.move < 0 || !Powers.has(player, ZFighterPower.INSTANCE)) {
			return;
		}
		ServerLevel level = player.level();
		ZFighterPower.Live live = ZFighterPower.live(player);
		if (ZFighterStretchCombo.verdant(player)) {
			LivingEntity locked = LockOn.target(player);
			LivingEntity foe = locked != null && valid(player, locked) && ZFighterStretchCombo.reaches(player, locked) ? locked
				: inFront(player, ZFighterStretchCombo.STRETCH_RANGE);
			if (foe != null) {
				int limb = clash.fourth && clash.move != DRAGON_FIST || clash.move == DOUBLE_PALM ? ZFighterStretchCombo.BOTH_ARMS
					: kick(clash.move) ? ZFighterStretchCombo.RIGHT_LEG : clash.move == JAB ? ZFighterStretchCombo.LEFT_ARM : ZFighterStretchCombo.RIGHT_ARM;
				stretchAt(player, clash, foe, limb, 2 * left);
			}
		} else if (ZFighterPower.spend(player, live, HELD_KI)) {
			clash.kiCharged = true;
			Vec3 at = player.getBoundingBox().getCenter();
			level.sendParticles(ZFighterPower.dust(live), true, false, at.x, at.y, at.z, 14, 0.4, 0.6, 0.4, 0.05);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.4F, 1.6F);
		}
	}

	/**
	 * From {@code Fighting}, as his blow lands (before the string's own hit): a stretched limb strikes the foe it
	 * went out to, if that's past the string's reach and still in sight (one in reach is the string's to hit). Its damage
	 * is the hold combo's stretched blow's.
	 */
	public static void clashReach(ServerPlayer player) {
		Clash clash = CLASH.get(player.getUUID());
		if (clash == null || clash.limb < 0 || clash.reached || clash.reachFor == null) {
			return;
		}
		clash.reached = true;
		ServerLevel level = player.level();
		LivingEntity foe = level.getEntity(clash.reachFor) instanceof LivingEntity living && valid(player, living) ? living : null;
		ZFighterStretchCombo.Reach reach = player.getAttached(ZFighterStretchCombo.REACH);
		if (foe == null || !ZFighterStretchCombo.reaches(player, foe)) {
			if (reach != null) {
				ZFighterStretchCombo.whiff(player, reach);
			}
			ZFighterStretchCombo.snap(player);
			return;
		}
		ZFighterStretchCombo.snap(player);
		if (player.distanceTo(foe) - foe.getBbWidth() * 0.5 <= CLASH_REACH) {
			// close enough for the string's own blow
			return;
		}
		int tier = tier(player);
		double fists = fists(player, clash.move);
		float damage = (float)fists * (clash.fourth ? FINISHER_SHARE[tier] : HIT_SHARE[tier] * MOVE_WEIGHT[clash.move]) * ZFighterStretchCombo.STRETCH_DAMAGE;
		Vec3 at = foe.getBoundingBox().getCenter();
		foe.setInvulnerableTime(0);
		if (!foe.hurtServer(level, player.damageSources().playerAttack(player), damage)) {
			return;
		}
		ZFighterStretchCombo.impact(player, clash.limb, at, clash.fourth);
		if (clash.fourth) {
			// struck from afar: thrown along the line from him, as the string's finisher throws
			Vec3 line = at.subtract(player.getEyePosition());
			ZFighterKi.push(foe, line, com.jaymospowers.combat.Fighting.FINISHER_ALONG, com.jaymospowers.combat.Fighting.FINISHER_UP);
		}
		clashLanded(player, foe, clash.fourth ? com.jaymospowers.combat.Fighting.FOURTH : 0, damage);
	}

	/** the string's damage for his blow, from {@code Fighting}: a ki-charged held blow hits harder. */
	public static float clashDamage(ServerPlayer player, LivingEntity target, int variant, float damage, boolean held) {
		Clash clash = CLASH.get(player.getUUID());
		return clash != null && held && clash.kiCharged ? damage * (1.0F + HELD_KI_DAMAGE) : damage;
	}

	/** Every tick: a blow of the string that's done stops being drawn (the cycle keeps its place). */
	private static void clashTick(ServerPlayer player) {
		Clash clash = CLASH.get(player.getUUID());
		if (clash != null && clash.move >= 0 && player.level().getGameTime() - com.jaymospowers.combat.HeavyHold.delay(player, 0.0F) > clash.until && !running(player)) {
			clash.move = -1;
			clash.limb = -1;
			player.removeAttached(MOVE);
			ZFighterStretchCombo.clear(player);
		}
	}

	/**
	 * From {@code Fighting}: one of the string's blows landed on {@code target} for {@code damage}. If it was one of
	 * his moves, it does what that move does: the sweep trips, knees pop the foe up, the double palm shoves it, the hooking
	 * kicks drag it in, the tornado kick catches everyone round him, the chi palm puffs light, the dragon fist lifts it.
	 */
	public static void clashLanded(ServerPlayer player, LivingEntity target, int variant, float damage) {
		Clash clash = CLASH.get(player.getUUID());
		if (clash == null || clash.move < 0 || !Powers.has(player, ZFighterPower.INSTANCE)) {
			return;
		}
		ServerLevel level = player.level();
		ZFighterPower.Live live = ZFighterPower.live(player);
		int move = clash.move;
		int tier = tier(player);
		Vec3 look = player.getViewVector(1.0F);
		Vec3 at = target.getBoundingBox().getCenter();
		boolean first = clash.paidSerial != clash.serial;
		if (first) {
			clash.paidSerial = clash.serial;
			if (!player.isCreative()) {
				player.causeFoodExhaustion(EXHAUSTION);
			}
			Mastery.used(player);
		}
		if (move == CHI_PALM) {
			chi(level, live, at, look, clash.fourth);
		}
		if (clash.fourth) {
			if (first) {
				com.jaymospowers.core.trials.PowerTrials.count(player, "zfighter.finisher", 1);
			}
			if (move == DRAGON_FIST) {
				// (Andy, 2026-11-29: the 4th blow throws no one) only a held one lifts it, and the heavy's throw carries
				// it back from there (Fighting#landed)
				if (com.jaymospowers.combat.Fighting.held(player)) {
					com.jaymospowers.combat.Fighting.knock(target,
						v -> new Vec3(v.x * CLASH_DRAGON_ALONG, Math.max(v.y, CLASH_DRAGON_LIFT), v.z * CLASH_DRAGON_ALONG));
				}
				level.sendParticles(ZFighterPower.dust(live), true, false, at.x, at.y + 0.8, at.z, 20, 0.15, 1.0, 0.15, 0.05);
			}
			level.sendParticles(ZFighterPower.dust(live), true, false, at.x, at.y, at.z, 16 + 4 * tier, 0.3, 0.3, 0.3, 0.2);
			Shakes.felt(player, at, 12.0, FINISHER_SHAKE + FINISHER_SHAKE_PER_TIER * tier, Shakes.ticksFor(FINISHER_SHAKE));
			ZFighterSenses.impactFrame(level, at);
			// thrown into a wall or the ground, it takes the slam too
			ZFighterImpact.launched(target, player, (float)fists(player, move) * SLAM_SHARE);
			ZFighterChase.opened(player, target);
			return;
		}
		if (move == LEG_SWEEP) {
			// tripped: swept off its feet, its sliding stopped, slowed hard while it gets up
			com.jaymospowers.combat.Fighting.knock(target, v -> new Vec3(v.x * REEL, SWEEP_POP, v.z * REEL));
			target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, SWEEP_TICKS, SWEEP_SLOW, false, false), player);
			if (target instanceof Mob mob) {
				mob.getNavigation().stop();
			}
			level.sendParticles(ParticleTypes.SWEEP_ATTACK, true, false, target.getX(), target.getY() + 0.2, target.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
		} else if (move == DOUBLE_PALM) {
			// a heavy shove: back it goes
			Vec3 flat = new Vec3(look.x, 0.0, look.z);
			Vec3 shove = flat.lengthSqr() < 1.0E-6 ? Vec3.ZERO : flat.normalize().scale(PALM_SHOVE);
			com.jaymospowers.combat.Fighting.knock(target, v -> new Vec3(v.x * REEL + shove.x, PALM_SHOVE_LIFT, v.z * REEL + shove.z));
			level.sendParticles(ParticleTypes.CLOUD, true, false, at.x, at.y, at.z, 6, 0.2, 0.2, 0.2, 0.08);
		} else if (move == RISING_KNEE || move == FLYING_KNEE) {
			double lift = move == RISING_KNEE ? KNEE_LIFT : FLYING_KNEE_LIFT;
			com.jaymospowers.combat.Fighting.knock(target, v -> new Vec3(v.x, Math.max(v.y, lift), v.z));
		}
		double pull = move == CRESCENT_KICK ? PULL_CRESCENT : move == SPIN_HOOK_KICK ? PULL_HOOK : move == TORNADO_KICK ? PULL_TORNADO : 0.0;
		Vec3 toward = player.position().subtract(target.position()).multiply(1.0, 0.0, 1.0);
		if (pull > 0.0 && toward.length() > PULL_MIN_GAP) {
			// a hooking kick drags the foe in toward him
			Vec3 drag = toward.normalize().scale(pull);
			com.jaymospowers.combat.Fighting.knock(target, v -> v.add(drag.x, 0.0, drag.z));
		}
		if (move == TORNADO_KICK && clash.ringSerial != clash.serial) {
			clash.ringSerial = clash.serial;
			tornado(player, level, target, damage, live);
		}
		if (tier >= 3) {
			level.sendParticles(ZFighterPower.dust(live), true, false, at.x, at.y, at.z, 3, 0.15, 0.15, 0.15, 0.05);
		}
	}

	/** How far along his fists are (0-4): abilities unlocked, then ascension, then Super 2. */
	public static int tier(Player player) {
		int forms = ZFighterTraining.formsOpen(player);
		if (forms >= TIER4_FORMS) {
			return 4;
		}
		if (forms >= 1) {
			return 3;
		}
		int unlocked = Mastery.unlocked(player);
		return unlocked >= TIER2_UNLOCKED ? 2 : unlocked >= TIER1_UNLOCKED ? 1 : 0;
	}

	/** (0.13.34) How much faster than {@link #STEP_TICKS} his string runs: 1, plus his Finesse ({@link #FINESSE_SPEED}). */
	static double speed(Player player) {
		var speed = player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_SPEED);
		var finesse = speed == null ? null : speed.getModifier(FINESSE_MODIFIER);
		return 1.0 + Math.max(0.0, finesse == null ? 0.0 : finesse.amount()) * FINESSE_SPEED;
	}

	/** Whether a string is going (the old five-punch finisher stands aside). */
	static boolean running(ServerPlayer player) {
		return RUNS.containsKey(player.getUUID());
	}

	/** From the client: left mouse held (bare-handed, not at a block) or let go. */
	static void hold(ServerPlayer player, boolean down) {
		if (down) {
			HELD.put(player.getUUID(), true);
		} else {
			HELD.remove(player.getUUID());
		}
	}

	private static boolean able(ServerPlayer player, ZFighterPower.Live live) {
		return player.isAlive() && !player.isSpectator() && player.getMainHandItem().isEmpty() && !Powers.silenced(player) && !com.jaymospowers.core.BlowClash.locked(player)
			&& !ZFighterLineage.ape(player) && !live.guarding && !live.charging && live.spiritFrom < 0 && live.waveFrom < 0
			&& live.barrageFrom < 0 && !player.isSleeping()
			&& !ZFighterRush.active(player) && !ZFighterGrab.holding(player) && !ZFighterPoise.stunned(player);
	}

	/** Every tick, from {@link ZFighterPower#tick}. */
	static void tick(ServerPlayer player, ZFighterPower.Live live) {
		clashTick(player);
		UUID id = player.getUUID();
		Run run = RUNS.get(id);
		boolean held = HELD.containsKey(id) && able(player, live);
		long now = player.level().getGameTime();
		if (run == null) {
			if (held) {
				run = new Run(player);
				RUNS.put(id, run);
				begin(player, run, 0, now);
			}
			return;
		}
		if (!held) {
			stop(player);
			return;
		}
		if (run.rushedAt >= 0 && now - run.rushedAt < RUSH_SAFE_TICKS) {
			player.resetFallDistance();
		}
		if (run.rushUntil >= 0) {
			LivingEntity foe = run.target == null ? null : player.level().getEntity(run.target) instanceof LivingEntity living ? living : null;
			if (foe == null || !valid(player, foe) || now >= run.rushUntil
				|| ZFighterImpact.rush(player, foe, RUSH_SPEED[run.tier], player.entityInteractionRange() * 0.6)) {
				// there (or it got away): the string starts on it
				run.rushUntil = -1L;
				begin(player, run, 0, now);
			}
			return;
		}
		if (run.recoverUntil >= 0) {
			if (now >= run.recoverUntil) {
				// a breath taken: the string starts over, as strong as he is now
				Run next = new Run(player);
				next.serial = run.serial;
				next.target = run.target;
				RUNS.put(id, next);
				LivingEntity chased = chased(player, run.chase);
				if (chased != null) {
					// after the foe he sent flying
					next.target = chased.getUUID();
					next.rushUntil = now + RUSH_TICKS;
					next.rushedAt = now;
					ZFighterImpact.rushSound(player);
				} else {
					begin(player, next, 0, now);
				}
			}
			return;
		}
		long age = now - run.stepAt;
		if (!run.struck && age >= run.length / 2) {
			run.struck = true;
			strike(player, live, run);
		}
		if (run.limb >= 0 && !run.snapped && age >= run.length * ZFighterStretchCombo.SNAP_AT) {
			run.snapped = true;
			ZFighterStretchCombo.snap(player);
		}
		if (age >= run.length) {
			int[] string = run.string;
			if (run.step >= string.length - 1) {
				run.recoverUntil = now + Math.max(MIN_STEP_TICKS, Math.round(RECOVER_TICKS[run.tier] / speed(player)));
			} else {
				begin(player, run, run.step + 1, now);
			}
		}
	}

	private static void begin(ServerPlayer player, Run run, int step, long now) {
		int[] string = run.string;
		boolean finisher = step == string.length - 1;
		run.step = step;
		run.stepAt = now;
		run.struck = false;
		run.snapped = false;
		run.length = Math.max(MIN_STEP_TICKS, (int)Math.round(STEP_TICKS[run.tier] * (finisher ? FINISHER_LENGTH : 1.0F) / speed(player)));
		run.serial = run.serial + 1 & 0x7FFF;
		int move = string[step];
		LivingEntity target = target(player, run);
		// a Verdant's blow may stretch out to the foe (a little slower, and different each time)
		run.limb = ZFighterStretchCombo.limb(player, target, move, step, finisher, REACH_BONUS);
		if (run.limb >= 0) {
			run.length = ZFighterStretchCombo.length(player, run.length);
			ZFighterStretchCombo.begin(player, run.limb, run.length, target);
		} else {
			ZFighterStretchCombo.clear(player);
		}
		player.setAttached(MOVE, run.serial << 16 | Math.min(255, run.length) << 8 | move);
		// the striking hand swings in first person too (kicks don't): the lead jab is the left
		if (!kick(move)) {
			InteractionHand hand = move == JAB ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
			player.swing(hand, SwingAnimation.DEFAULT, true);
		}
		travel(player, run, move, target);
	}

	/**
	 * Every blow is stepped into: a little real travel toward the foe (or straight ahead, at nothing), a proper lunge
	 * after a foe a little out of reach, a hop for the flying moves. Never over a ledge; in the air only the lunge.
	 */
	private static void travel(ServerPlayer player, Run run, int move, @Nullable LivingEntity target) {
		boolean verdant = ZFighterStretchCombo.verdant(player);
		boolean grounded = player.onGround();
		double speed = grounded ? STEP_IN[move] : 0.0;
		Vec3 dir;
		if (target != null) {
			Vec3 to = target.position().subtract(player.position());
			dir = new Vec3(to.x, 0.0, to.z);
			double reach = player.entityInteractionRange();
			double gap = player.position().distanceTo(target.position()) - target.getBbWidth() * 0.5;
			if (run.limb >= 0) {
				// the arm does the reaching: only a lean into it
				speed = gap < STEP_MIN_GAP ? 0.0 : speed * ZFighterStretchCombo.STEP_SHARE;
			} else if (gap > reach * 0.6) {
				speed = Math.max(speed, (LUNGE_SPEED + LUNGE_PER_TIER * run.tier) * (verdant ? ZFighterStretchCombo.LUNGE_SHARE : 1.0));
			} else if (gap < STEP_MIN_GAP) {
				speed = 0.0;
			}
		} else {
			dir = Vec3.directionFromRotation(0.0F, player.getYRot());
			dir = new Vec3(dir.x, 0.0, dir.z);
		}
		double hop = !grounded ? 0.0 : move == DRAGON_FIST ? HOP_DRAGON : move == FLYING_KNEE || move == FLYING_DOUBLE_KICK || move == TORNADO_KICK ? HOP_FLYING : 0.0;
		if (run.dash && run.step == 0 && grounded) {
			// the running jump kick: in fast and up
			speed = Math.max(speed, DASH_SPEED);
			hop = HOP_DASH;
		}
		if (dir.lengthSqr() < 1.0E-4) {
			speed = 0.0;
		} else {
			dir = dir.normalize();
		}
		if (speed > 0.0 && grounded && !footing(player, dir, speed * (hop > 0.0 ? HOP_PROBE : STEP_PROBE) + player.getBbWidth() * 0.5)) {
			speed = 0.0;
		}
		if (speed <= 0.0 && hop <= 0.0) {
			return;
		}
		player.setDeltaMovement(player.getDeltaMovement().add(dir.x * speed, hop, dir.z * speed));
		player.syncVelocity = true;
	}

	/** Ground to land on {@code ahead} blocks along {@code dir}: something solid underfoot there, at most a step down. */
	private static boolean footing(ServerPlayer player, Vec3 dir, double ahead) {
		ServerLevel level = player.level();
		double x = player.getX() + dir.x * ahead;
		double z = player.getZ() + dir.z * ahead;
		for (int down = 0; down <= LEDGE_DROP; down++) {
			BlockPos pos = BlockPos.containing(x, player.getY() - 0.5 - down, z);
			if (!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) {
				return true;
			}
		}
		return false;
	}

	/** The blow lands (or whiffs) halfway through the move. */
	private static void strike(ServerPlayer player, ZFighterPower.Live live, Run run) {
		ServerLevel level = player.level();
		int[] string = run.string;
		int move = string[run.step];
		boolean finisher = run.step == string.length - 1;
		if (!player.isCreative()) {
			player.causeFoodExhaustion(EXHAUSTION);
		}
		LivingEntity target = target(player, run);
		boolean stretched = run.limb >= 0;
		if (stretched && target != null && !ZFighterStretchCombo.reaches(player, target)) {
			target = null;
		} else if (!stretched && target != null && ZFighterStretchCombo.verdant(player)
			&& !player.isWithinEntityInteractionRange(target, REACH_BONUS + LUNGE_RANGE)) {
			// (a plain blow reaches no further than anyone's, however far he keeps hold of the foe)
			target = null;
		}
		if (target == null) {
			ZFighterStretchCombo.Reach reach = player.getAttached(ZFighterStretchCombo.REACH);
			if (stretched && reach != null) {
				ZFighterStretchCombo.whiff(player, reach);
			}
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.PLAYERS, 0.6F,
				kick(move) ? 0.8F : 1.3F);
			return;
		}
		run.target = target.getUUID();
		double fists = fists(player, move);
		if (finisher && com.jaymospowers.core.BlowClash.meets(player, target.position().subtract(player.position()), (float)fists * FINISHER_SHARE[run.tier] * CLASH_STRENGTH)) {
			// met by another great blow (BlowClash)
			return;
		}
		if (finisher) {
			fists = ZFighterTraining.strikeFists(player);
		}
		float damage = (float)fists * (finisher ? FINISHER_SHARE[run.tier] : HIT_SHARE[run.tier] * MOVE_WEIGHT[move]);
		if (stretched && !finisher) {
			damage *= ZFighterStretchCombo.STRETCH_DAMAGE;
		}
		Vec3 look = player.getViewVector(1.0F);
		Vec3 at = target.getBoundingBox().getCenter();
		if (stretched) {
			// struck from afar: thrown along the line from him, not along wherever he's looking
			Vec3 line = at.subtract(player.getEyePosition());
			if (line.lengthSqr() > 1.0E-4) {
				look = line.normalize();
			}
		}
		target.setInvulnerableTime(0);
		boolean hurt = target.hurtServer(level, player.damageSources().playerAttack(player), damage);
		Mastery.used(player);
		if (!hurt) {
			level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.PLAYERS, 0.8F, 1.0F);
			return;
		}
		if (move == CHI_PALM) {
			chi(level, live, at, look, finisher);
		}
		if (stretched) {
			ZFighterStretchCombo.impact(player, run.limb, at, finisher);
		}
		if (finisher) {
			com.jaymospowers.core.trials.PowerTrials.count(player, "zfighter.finisher", 1);
			if (move == DRAGON_FIST) {
				// up off the rising fist: its sliding stopped, then thrown high
				Vec3 motion = target.getDeltaMovement();
				target.setDeltaMovement(motion.x * REEL, Math.max(0.0, motion.y), motion.z * REEL);
				ZFighterKi.push(target, look, DRAGON_PUSH, DRAGON_LIFT);
				level.sendParticles(ZFighterPower.dust(live), true, false, at.x, at.y + 0.8, at.z, 20, 0.15, 1.0, 0.15, 0.05);
				level.sendParticles(ParticleTypes.CLOUD, true, false, player.getX(), player.getY() + 0.1, player.getZ(), 8, 0.4, 0.05, 0.4, 0.05);
			} else {
				ZFighterKi.push(target, look, FINISHER_PUSH[run.tier], FINISHER_LIFT[run.tier]);
			}
			level.sendParticles(ParticleTypes.EXPLOSION, true, false, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
			level.sendParticles(ZFighterPower.dust(live), true, false, at.x, at.y, at.z, 16 + 4 * run.tier, 0.3, 0.3, 0.3, 0.2);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 0.7F);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.4F, 1.6F);
			Shakes.felt(player, at, 12.0, FINISHER_SHAKE + FINISHER_SHAKE_PER_TIER * run.tier, Shakes.ticksFor(FINISHER_SHAKE));
			ZFighterSenses.impactFrame(level, at);
			ZFighterImpact.launched(target, player, (float)fists * SLAM_SHARE);
			ZFighterChase.opened(player, target);
			run.chase = target.getUUID();
			run.target = null;
			return;
		}
		Vec3 motion = target.getDeltaMovement();
		if (move == LEG_SWEEP) {
			// tripped: swept off its feet, its sliding stopped, slowed hard while it gets up
			target.setDeltaMovement(motion.x * REEL, SWEEP_POP, motion.z * REEL);
			target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, SWEEP_TICKS, SWEEP_SLOW, false, false), player);
			if (target instanceof Mob mob) {
				mob.getNavigation().stop();
			}
			level.sendParticles(ParticleTypes.SWEEP_ATTACK, true, false, target.getX(), target.getY() + 0.2, target.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.8F, 0.8F);
		} else if (move == DOUBLE_PALM) {
			// a heavy shove: back it goes, and the next blow chases it
			target.setDeltaMovement(motion.x * REEL, Math.min(motion.y, 0.1), motion.z * REEL);
			ZFighterKi.push(target, look, PALM_SHOVE, PALM_SHOVE_LIFT);
			level.sendParticles(ParticleTypes.CLOUD, true, false, at.x, at.y, at.z, 6, 0.2, 0.2, 0.2, 0.08);
		} else {
			// it reels where it stands, so the next blow lands; a knee pops it up
			double lift = move == RISING_KNEE ? KNEE_LIFT : move == FLYING_KNEE ? FLYING_KNEE_LIFT : Math.min(motion.y, 0.1);
			target.setDeltaMovement(motion.x * REEL, lift, motion.z * REEL);
		}
		double pull = move == CRESCENT_KICK ? PULL_CRESCENT : move == SPIN_HOOK_KICK ? PULL_HOOK : move == TORNADO_KICK ? PULL_TORNADO : 0.0;
		Vec3 toward = player.position().subtract(target.position()).multiply(1.0, 0.0, 1.0);
		if (pull > 0.0 && toward.length() > PULL_MIN_GAP) {
			// a hooking kick drags the foe in toward him
			Vec3 drag = toward.normalize().scale(pull);
			target.setDeltaMovement(target.getDeltaMovement().add(drag.x, 0.0, drag.z));
		}
		if (move == TORNADO_KICK) {
			tornado(player, level, target, damage, live);
		}
		target.syncVelocity = true;
		level.sendParticles(ParticleTypes.CRIT, true, false, at.x, at.y, at.z, 4 + run.tier, 0.2, 0.2, 0.2, 0.25);
		if (run.tier >= 3) {
			level.sendParticles(ZFighterPower.dust(live), true, false, at.x, at.y, at.z, 3, 0.15, 0.15, 0.15, 0.05);
		}
		level.playSound(null, at.x, at.y, at.z, kick(move) ? SoundEvents.PLAYER_ATTACK_STRONG : SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS,
			0.8F, 0.9F + 0.08F * run.tier + level.getRandom().nextFloat() * 0.15F);
		Shakes.send(player, HIT_SHAKE + HIT_SHAKE_PER_TIER * run.tier, at);
	}

	/** The tornado kick's turn catches everyone else round him too, for a share of its blow, and flings them off. */
	private static void tornado(ServerPlayer player, ServerLevel level, LivingEntity hit, float damage, ZFighterPower.Live live) {
		for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(TORNADO_RADIUS, 1.0, TORNADO_RADIUS),
			e -> e != player && e != hit && valid(player, e))) {
			other.setInvulnerableTime(0);
			if (other.hurtServer(level, player.damageSources().playerAttack(player), damage * TORNADO_SHARE)) {
				Vec3 away = other.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
				if (away.lengthSqr() > 1.0E-4) {
					ZFighterKi.push(other, away.normalize(), 0.7, 0.2);
				}
			}
		}
		level.sendParticles(ParticleTypes.SWEEP_ATTACK, true, false, player.getX(), player.getY() + 1.0, player.getZ(), 3, 1.2, 0.2, 1.2, 0.0);
		level.sendParticles(ZFighterPower.dust(live), true, false, player.getX(), player.getY() + 0.9, player.getZ(), 12, 1.4, 0.3, 1.4, 0.05);
	}

	/** His fists' damage for {@code move}: a kick never loses any to broken arms (0.18.47). */
	static double fists(ServerPlayer player, int move) {
		double fists = player.getAttributeValue(Attributes.ATTACK_DAMAGE);
		double arms = kick(move) ? Breaks.armDamageShare(player) : 0.0;
		return arms < 0.0 && arms > -1.0 ? fists / (1.0 + arms) : fists;
	}

	/** The chi palm's puff of light off the open hand (bigger as a finisher). */
	private static void chi(ServerLevel level, ZFighterPower.Live live, Vec3 at, Vec3 look, boolean finisher) {
		Vec3 puff = at.subtract(look.scale(0.4));
		level.sendParticles(MagicFx.LIGHT, true, false, puff.x, puff.y, puff.z, finisher ? 14 : 6, 0.15, 0.15, 0.15, 0.06);
		level.sendParticles(ZFighterPower.dust(live), true, false, puff.x, puff.y, puff.z, finisher ? 10 : 5, 0.2, 0.2, 0.2, 0.02);
		level.playSound(null, puff.x, puff.y, puff.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, finisher ? 1.0F : 0.6F, 1.6F);
	}

	/** Who he's hitting: the foe he's been on if it's still in reach, else whatever is nearest in front of him. */
	private static @Nullable LivingEntity target(ServerPlayer player, Run run) {
		double keep = REACH_BONUS + LUNGE_RANGE;
		double far = far(player);
		// (0.17.45) locked on: he fights the one he locked
		LivingEntity locked = LockOn.target(player);
		if (locked != null && valid(player, locked) && player.isWithinEntityInteractionRange(locked, far)) {
			return locked;
		}
		if (ZFighterStretchCombo.verdant(player)) {
			// a Verdant keeps hold of a foe as far as his arms stretch
			keep = Math.max(keep, ZFighterStretchCombo.lockBonus(player));
			far = Math.max(far, ZFighterStretchCombo.STRETCH_RANGE);
		}
		if (run.target != null && player.level().getEntity(run.target) instanceof LivingEntity last && valid(player, last)
			&& player.isWithinEntityInteractionRange(last, keep)) {
			return last;
		}
		return inFront(player, far);
	}

	/** How far the hold combo reaches for a foe in front of him (plain reach, a little more, and the lunge). */
	public static double far(Player player) {
		return player.entityInteractionRange() + REACH_BONUS + LUNGE_RANGE;
	}

	/**
	 * (0.18.47) Whatever the hold combo would go after: the nearest foe in front of him within {@code far}, seen. Both
	 * sides: the client asks it too, so a race's left hold (Frost-born, Emberborn, Stormborn, Dawnborn) doesn't take the
	 * click from the combo just because the crosshair isn't on the foe.
	 */
	public static @Nullable LivingEntity inFront(Player player, double far) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F);
		LivingEntity best = null;
		double bestScore = Double.MAX_VALUE;
		for (Entity entity : player.level().getEntities(player, new AABB(eye, eye).inflate(far))) {
			if (!(entity instanceof LivingEntity living) || !valid(player, living)) {
				continue;
			}
			Vec3 to = living.getBoundingBox().getCenter().subtract(eye);
			double distance = to.length();
			if (distance > far + living.getBbWidth() * 0.5 || distance < 1.0E-3) {
				continue;
			}
			double facing = to.scale(1.0 / distance).dot(look);
			if (facing < 0.55) {
				continue;
			}
			double score = distance * (2.0 - facing);
			if (score < bestScore && player.hasLineOfSight(living)) {
				best = living;
				bestScore = score;
			}
		}
		return best;
	}

	/** The foe he sent flying, if it's worth rushing after: alive, seen, not too far, and out of reach. */
	private static @Nullable LivingEntity chased(ServerPlayer player, @Nullable UUID id) {
		if (id == null || !(player.level().getEntity(id) instanceof LivingEntity foe) || !valid(player, foe)) {
			return null;
		}
		double distance = player.distanceTo(foe);
		if (distance > CHASE_RANGE || player.isWithinEntityInteractionRange(foe, REACH_BONUS) || !player.hasLineOfSight(foe)) {
			return null;
		}
		return foe;
	}

	private static boolean valid(Player player, LivingEntity living) {
		if (living == player || !living.isAlive() || !living.isAttackable() || living.isSpectator() || living.isPassengerOfSameVehicle(player)) {
			return false;
		}
		return !(living instanceof Player other) || player.canHarmPlayer(other);
	}

	/** Let go, or no longer able: the string ends where it is. */
	static void stop(ServerPlayer player) {
		RUNS.remove(player.getUUID());
		player.removeAttached(MOVE);
		ZFighterStretchCombo.clear(player);
	}

	/** The power went, or he died. */
	static void drop(ServerPlayer player) {
		HELD.remove(player.getUUID());
		CLASH.remove(player.getUUID());
		stop(player);
	}
}
