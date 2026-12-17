package com.jaymoskitchen.pw.combat;

import com.jaymoskitchen.pw.JaymosPowers;
import com.jaymoskitchen.pw.core.Carry;
import com.jaymoskitchen.pw.core.LockOn;
import com.jaymoskitchen.pw.core.OutOfPlay;
import com.jaymoskitchen.pw.mixin.AttackTickerAccessor;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.UnaryOperator;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Kitchen's own combat mode and strings (Andy's Vanilla+ pick, 2026-12-10: "Build our own combat mode and 3 to 4 hit
 * strings in Kitchen, so Vanilla+ never needs Combo Clash"). Powers gets this from Combo Clash; here it's all ours, built
 * to the same rules Powers set for it, so the rest of the combat (the tells, the tempo, the bash, the heavy hold) works
 * on it as it does there.
 * <ul>
 * <li><b>Combat mode</b> is a switch (its key, the ] wheel's slot, a fight lock or a hit puts it on: the client,
 * {@code CombatModeClient}); the server knows it from {@link CombatStance#MODE}. In it the attack key throws the string.</li>
 * <li><b>The string:</b> each click is the next blow ({@link Blow}), round and round: three for swords and great weapons,
 * four for rapiers, spears, daggers and fists, each its own Fiery Combat swing ({@link Family}). A blow lands
 * {@link Family#impact} ticks in (quicker with a quicker weapon, slower in the other grip), on the foe aimed at or locked
 * onto, and nudges it only a little ({@link #NUDGE_ALONG}) so the next one reaches. A pause of {@link #STRING_TICKS}
 * starts it again. A click a moment early waits for its turn ({@link #BUFFER}).</li>
 * <li><b>Held blows:</b> the key still down {@link HeavyHold#CATCH} ticks in, the blow waits wound up (up to
 * {@link #CHARGE_MOST}), and let go it's a heavy: red, unblockable and unparryable, it staggers the foe and pushes it
 * back by the player's Might; it throws it back as a ragdoll ({@link #HEAVY_ALONG}) only when it interrupts the foe's own
 * heavy or catches it getting up ({@link HeavyBlows}).</li>
 * <li><b>The launcher:</b> Shift and a click within the client's buffer of each other (0.3 s, either order; Andy,
 * 2026-12-12: "change the launcher to a buffered crouch (shift) + attack, like deepwoken does it, so there is an animated
 * unique launcher attack per weapon") throw the blow as the launcher ({@link Launch}): yellow, its weapon's own swing
 * ({@link StringMoves#launcher}), up into the air ({@link #LAUNCH_UP}, {@code AirCombo}), and the string starts over
 * after it. It can't be held into a heavy.</li>
 * <li><b>Cancels:</b> a dodge ends a swing (the string keeps its place) and clears the wait before the next blow; one
 * forward makes the next blow a lunge (yellow, through a plain block). A wound-up heavy is carried through a dodge and
 * goes as it stops ({@link #dodged}). Jump in a blow's recovery clears the wait too ({@link #jumpCancel}).</li>
 * <li><b>Being hit:</b> a mob's blow landing flinches a player and spoils a swing being wound up ({@link #struck}), a riposte
 * or a swing already coming out aside; a blow of the string flinches what it lands on unless its poise holds
 * ({@link ClashPoise}).</li>
 * </ul>
 * Kitchen's evasive, guard and dash are its own already (the dodge, {@link Guard}), so there's no second block and no
 * evasive meter here.
 */
public final class CombatMode {
	/** A string is still going this long after its last blow (ticks). */
	public static final int STRING_TICKS = 26;
	/** A click this many ticks or less before the next blow is ready waits for it and goes then. */
	static final int BUFFER = 5;
	/** Held this long into a swing (ticks), it's a held blow; a wound-up blow is pushed back this far each tick it waits. */
	public static final int HOLD_TICKS = 3, HELD_EXTRA = 6;
	/** A heavy wound up this long (ticks: 8 s) goes by itself. */
	public static final int CHARGE_MOST = 160;
	/** A heavy's motion is over this long after its blow (ticks). */
	static final int HOLD_OVER = 15;
	/** A dodge is over this long after it starts (ticks): a heavy carried through it lands then. */
	static final int DASH_STOP = 10;
	/** A dodge held on into a roll is heard of by this long after it is (ticks). */
	static final int ROLL_HEARD = 2;
	/** A blow started this soon after a forward dodge is thrown out of it: a lunge. */
	static final int DASH_BLOW_TICKS = 8;
	/** A string blow's push on what it lands on (blocks a tick along, up): only a nudge, so the next blow still reaches. */
	public static final double NUDGE_ALONG = 0.18, NUDGE_UP = 0.0;
	/**
	 * A held (heavy) blow's throw of the foe it lands on (blocks a tick along, up) with no Knockback, the most it can be,
	 * and the attack knockback that takes it there.
	 */
	public static final double HEAVY_ALONG = 0.7, HEAVY_UP = 0.25, HEAVY_ALONG_MOST = 1.45, HEAVY_UP_MOST = 0.42, HEAVY_FULL = 0.75;
	/**
	 * A ragdoll's share of that speed along: it loses little to the air, so at the same speed it would fly half as far again.
	 * Andy (2026-12-12), of a heavy that floors: "make them half as far" (it was 0.6).
	 */
	public static final double HEAVY_LIMP = 0.3;
	/** The launcher's lift (blocks a tick up) and its little push along. */
	public static final double LAUNCH_UP = 0.85, LAUNCH_ALONG = 0.1;
	/** Thrown back by a heavy blow, nothing throws it back again for this long (ticks). */
	public static final int STEADY_TICKS = 100;
	/** The string's reach beyond the weapon's own (blocks), and how far off the look a foe can be and still be struck. */
	static final double REACH_SLACK = 0.5, CONE_COS = 0.55;
	/** How long (ticks) a swing's motion is shown after its blow, if no other follows. */
	static final int SHOWN_AFTER = 30;
	/** Blows taken that fill the vent's evasive ({@link #spendEvasive}). */
	static final int EVASIVE_FULL = 4;
	/** No target sent with a blow. */
	public static final int NO_TARGET = -1;
	/** The overhead slam's raise ({@code fiery_greatsword_slam_attack_0}, half a second): its blow comes as the raise ends (ticks). */
	public static final int SLAM_PEAK = 10;

	/**
	 * The four families of Fiery Combat's swings (fieryabyss, ported with permission: licenses/fiery-combat), and which
	 * weapons swing as which (Andy's pick, 2026-12-10): swords as the sword; axes, maces, hammers, staves and polearms as
	 * the greatsword; rapiers, spears and daggers as the rapier; fists and claws as the gauntlet. Each blow lands where its
	 * swing's arm comes through ({@link #peak}, ticks at its own pace).
	 */
	public enum Family {
		SWORD("sword", new int[] {9, 7, 7}, 4, 1.6F, 5),
		GREATSWORD("greatsword", new int[] {13, 12, 15}, -1, 0.9F, 8),
		RAPIER("rapier", new int[] {7, 5, 6, 4}, 4, 1.8F, 4),
		GAUNTLET("gauntlet", new int[] {4, 3, 3, 3}, 4, 2.4F, 3);

		public final String clip;
		/** Ticks from each blow's start to its blow at the clip's own pace, and the sprint (lunge) swing's (-1: none). */
		final int[] peak;
		final int sprintPeak;
		/** The attack speed its clips are paced for, and the recovery after each blow (ticks at that speed). */
		final float speed;
		final int recovery;

		Family(String clip, int[] peak, int sprintPeak, float speed, int recovery) {
			this.clip = clip;
			this.peak = peak;
			this.sprintPeak = sprintPeak;
			this.speed = speed;
			this.recovery = recovery;
		}

		/** How many blows its string has. */
		public int blows() {
			return peak.length;
		}

		/**
		 * How many swings can be picked for a place of its string ({@code StringPicks}; Andy's Vanilla+ Strings pick k1): its
		 * string's own, then its lunge (the sprint attack, where it has one), then the greatsword's overhead slam.
		 */
		public int moves() {
			return blows() + (sprintPeak > 0 ? 1 : 0) + (this == GREATSWORD ? 1 : 0);
		}

		/** Whether swing {@code index} is its lunge swing, picked into the string (past the string's own swings). */
		public boolean lungeMove(int index) {
			return index == blows() && sprintPeak > 0;
		}

		/** Whether swing {@code index} is the overhead slam ({@link #SLAM_PEAK}): the raise, then the crash ({@code FieryCombatClient}). */
		public boolean slam(int index) {
			return this == GREATSWORD && index == blows() + (sprintPeak > 0 ? 1 : 0);
		}

		/**
		 * Ticks to the blow of its {@code index}th swing at the clip's own pace ({@link Shown#SPRINT}: the lunge's; an extra
		 * swing's own clip, {@link StringMoves}).
		 */
		public int peak(int index) {
			StringMoves extra = StringMoves.of(index);
			if (extra != null) {
				return extra.clipPeak;
			}
			if (index == Shown.SPRINT || lungeMove(index)) {
				return sprintPeak > 0 ? sprintPeak : peak[0];
			}
			return slam(index) ? SLAM_PEAK : peak[Math.floorMod(index, peak.length)];
		}

		/**
		 * Ticks to the blow of its {@code index}th swing as it's thrown, before its weapon's speed: its clip's own pace, or for
		 * an extra swing ({@link StringMoves}) its family's first swing's, so it's as quick as the family's own.
		 */
		public int pace(int index) {
			StringMoves extra = StringMoves.of(index);
			if (extra != null) {
				// (a punch keeps its own: they're all paced to the gauntlet's; the double jab is a tick longer for its flick)
				return extra.punch() ? extra.clipPeak : peak[0];
			}
			return peak(index);
		}

		/**
		 * The clip of its {@code index}th swing: {@code fiery_<family>_attack_<n>}, its sprint attack, the slam's raise
		 * (its crash, {@code _slam_attack_1}, is played after the blow), or an extra swing's own ({@link StringMoves#clip}).
		 */
		public String clip(int index) {
			StringMoves extra = StringMoves.of(index);
			if (extra != null) {
				return extra.clip();
			}
			if (index == Shown.SPRINT || lungeMove(index)) {
				return sprintPeak > 0 ? "fiery_" + clip + "_sprint_attack" : "fiery_" + clip + "_attack_1";
			}
			if (slam(index)) {
				return "fiery_" + clip + "_slam_attack_0";
			}
			return "fiery_" + clip + "_attack_" + (Math.floorMod(index, peak.length) + 1);
		}
	}

	/**
	 * The family a weapon of {@code kind} swings as in its own grip. An axe is a one-hander: the sword's stance, walk and
	 * swings, and the great weapon's once it's taken in both hands ({@link Grip}, {@link #family}; Andy, Vanilla+
	 * 2026-12-11: "THE AXE ONLY SEEMS TO HAVE ONE GRIP. it should use the one handed stance and over the shoulder carry,
	 * then the two handed grip and animations when in that mode"). A great axe Better Combat holds in both hands is still
	 * the great weapon's.
	 */
	public static Family home(WeaponKind kind) {
		return switch (kind) {
			case SWORD, AXE -> Family.SWORD;
			case GREATSWORD, MACE, HAMMER, STAFF, POLEARM, POLEHAMMER -> Family.GREATSWORD;
			case RAPIER, SPEAR, DAGGER -> Family.RAPIER;
			case FIST, CLAW -> Family.GAUNTLET;
		};
	}

	/** The family {@code player} swings what's in hand as, in the grip they hold it (two hands on a sword: the great weapon's). */
	public static Family family(Player player) {
		ItemStack main = player.getMainHandItem();
		WeaponKind kind = WeaponKind.of(main);
		Armed.Kind grip = Grip.kind(player);
		if (kind == null) {
			return main.isEmpty() || grip == null ? Family.GAUNTLET : grip == Armed.Kind.ONE_HAND ? Family.SWORD : Family.GREATSWORD;
		}
		Family family = home(kind);
		if (grip == Armed.Kind.TWO_HAND && family == Family.SWORD) {
			return Family.GREATSWORD;
		}
		return grip == Armed.Kind.ONE_HAND && family == Family.GREATSWORD && Grip.swapped(player) ? Family.SWORD : family;
	}

	/**
	 * A swing under way, for everyone to draw (its clip, timed so its blow comes through at {@code impact} ticks): when it
	 * started (game time), its family and blow ({@link #SPRINT} for a lunge), its ticks to the blow as first thrown, and
	 * whether the off hand of a pair throws it (its clip mirrored; {@link DualWield}).
	 */
	public record Shown(long start, int family, int index, int impact, boolean off) {
		public static final int SPRINT = -1;
		public static final StreamCodec<ByteBuf, Shown> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, Shown::start,
			ByteBufCodecs.VAR_INT, Shown::family, ByteBufCodecs.INT, Shown::index, ByteBufCodecs.VAR_INT, Shown::impact,
			ByteBufCodecs.BOOL, Shown::off, Shown::new);

		public Family kind() {
			return Family.values()[Math.floorMod(family, Family.values().length)];
		}

		/** How fast its clip plays so the blow comes through at {@link #impact}. */
		public float rate() {
			return impact <= 0 ? 1.0F : (float) kind().peak(index) / impact;
		}
	}

	/** On a player: the swing of their string under way (or just over), synced to everyone. */
	public static final AttachmentType<Shown> SWING = AttachmentRegistry.create(JaymosPowers.id("string_swing"),
		builder -> builder.syncWith(Shown.CODEC, AttachmentSyncPredicate.all()));

	/** Client to server: the attack key, in combat mode: the next blow, at {@code target} (an entity id, or {@link #NO_TARGET}). */
	public record Blow(int target) implements CustomPacketPayload {
		public static final Type<Blow> TYPE = new Type<>(JaymosPowers.id("string_blow"));
		public static final StreamCodec<ByteBuf, Blow> CODEC = StreamCodec.composite(ByteBufCodecs.INT, Blow::target, Blow::new);

		@Override
		public Type<Blow> type() {
			return TYPE;
		}
	}

	/** Client to server: the attack key went down or up in combat mode. */
	public record Held(boolean down) implements CustomPacketPayload {
		public static final Type<Held> TYPE = new Type<>(JaymosPowers.id("string_held"));
		public static final StreamCodec<ByteBuf, Held> CODEC = ByteBufCodecs.BOOL.map(Held::new, Held::down);

		@Override
		public Type<Held> type() {
			return TYPE;
		}
	}

	/**
	 * Client to server: Shift and a click went together on the ground in combat mode (the client's buffer): the blow they
	 * throw is the launcher, and a blow under way that hasn't landed yet turns into it ({@link #launchAsked}).
	 */
	public record Launch() implements CustomPacketPayload {
		public static final Type<Launch> TYPE = new Type<>(JaymosPowers.id("string_launch"));
		public static final StreamCodec<ByteBuf, Launch> CODEC = StreamCodec.unit(new Launch());

		@Override
		public Type<Launch> type() {
			return TYPE;
		}
	}

	/** A blow of the string under way. */
	private static final class Swing {
		final long start;
		final Family family;
		final int index;
		final boolean lunge, riposte;
		final int target;
		/** Ticks from the start to its blow (pushed back while it's wound up), and to it as first thrown (the motion's). */
		int impact;
		final int motion;
		/** The wait from its blow to the next one. */
		int gap;
		/** How hard it lands against a plain blow: an off-hand blow's share, a technique's bonus ({@link DualWield}, {@link Bind}). */
		float share = 1.0F;
		boolean held, launch, charging, let, landed;
		/** Whether the arm's swing has been shown (it waits on the let-go of a held blow). */
		boolean swung;
		long chargedAt = -1L;
		/** Wound up, a dodge carried it along: when (game time; -1 none). It goes as that comes to a stop. */
		long dashedAt = -1L;

		Swing(long start, Family family, int index, boolean lunge, boolean riposte, int target, int impact, int gap) {
			this.start = start;
			this.family = family;
			this.index = index;
			this.lunge = lunge;
			this.riposte = riposte;
			this.target = target;
			this.impact = impact;
			this.motion = impact;
			this.gap = gap;
		}
	}

	/** Each player's string. */
	private static final class State {
		/** When the next blow may start, when the last one did, and until when nothing cuts the one coming out. */
		long readyAt, lastBlowAt = Long.MIN_VALUE / 2, lockUntil;
		/** The last blow's place in the string (-1: none yet), and how many blows the string has thrown. */
		int index = -1, blows;
		@Nullable Swing swing;
		/** A click waiting for its turn: its target, and when it was made (-1: none). */
		int buffered = NO_TARGET;
		long bufferedAt = -1L;
		/**
		 * A click too early even to wait ({@link #BUFFER}) with the key still held: its target, or -2 for none. It goes as
		 * soon as the blow before is done, if the key is down then, so holding through a heavy's recovery charges the next
		 * one (Andy, Vanilla+ 2026-12-11: "I was only able to charge one heavy axe swing").
		 */
		int early = -2;
		/** The vent's evasive: blows taken towards {@link #EVASIVE_FULL}. */
		int evasive;
	}

	private static final Map<UUID, State> STATES = new HashMap<>();
	private static final Set<UUID> HELD_DOWN = new HashSet<>();
	/** When each player last asked for the launcher with no blow to turn into it yet (game time): their next blow is it. */
	private static final Map<UUID, Long> LAUNCH_ASKED = new HashMap<>();
	/**
	 * How long an ask waits for its blow to start (ticks): the click comes in right behind it, or waits its turn
	 * ({@link #BUFFER}).
	 */
	static final int LAUNCH_ASK_WAIT = 4 + BUFFER;
	/** When each player last dodged forward (for the lunge). */
	private static final Map<UUID, Long> DASHED_FORWARD = new HashMap<>();
	/** Until when (game time) each foe thrown back can't be thrown back again. */
	private static final Map<LivingEntity, Long> STEADY = new WeakHashMap<>();
	/** The blow landing just now: by whom, on whom, whether held, and how the foe was moving before it. */
	private static @Nullable LivingEntity hitBy, hitOn;
	private static boolean hitHeavy;
	/** The share the blow landing just now hits for ({@link Swing#share}). */
	private static float hitShare = 1.0F;
	private static Vec3 hitMoving = Vec3.ZERO;
	/** Whether the heavy landing just now floors its foe ({@link HeavyBlows#floors}), seen before it landed. */
	private static boolean hitFloors;

	private CombatMode() {
	}

	/** Whether {@code player} can't throw a blow just now (both sides use it). */
	public static boolean cantFight(Player player) {
		return OutOfPlay.is(player) || Carry.bound(player);
	}

	public static void init() {
		CombatStance.init();
		Tempo.init();
		// (Hellish Quart picks) a blow this close to landing as its striker falls still lands (Afterblow)
		Afterblow.clock(p -> {
			State state = STATES.get(p.getUUID());
			Swing swing = state == null ? null : state.swing;
			return swing == null || swing.landed || swing.charging ? -1L : swing.start + swing.impact;
		});
		PayloadTypeRegistry.serverboundPlay().register(Blow.TYPE, Blow.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Held.TYPE, Held.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Launch.TYPE, Launch.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Blow.TYPE, (payload, ctx) -> clicked(ctx.player(), payload.target()));
		ServerPlayNetworking.registerGlobalReceiver(Held.TYPE, (payload, ctx) -> {
			UUID id = ctx.player().getUUID();
			if (payload.down()) {
				HELD_DOWN.add(id);
			} else {
				HELD_DOWN.remove(id);
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(Launch.TYPE, (payload, ctx) -> launchAsked(ctx.player()));
		com.jaymoskitchen.pw.stamina.Dodge.onDodge((player, dir) -> {
			Vec3 facing = Vec3.directionFromRotation(0.0F, player.getYRot());
			dodged(player, dir.dot(facing) > -com.jaymoskitchen.pw.stamina.Dodge.BACKWARD_COS);
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				tick(player);
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.player.getUUID()));
		// (Reason clip 2026-12-11, "Received attachment change for unknown target! jaymoskitchen:string_swing") a player who
		// dies mid-swing kept it shown until it timed out, about 1.5 s on, after the other clients had already taken the
		// body away, so its removal reached them for an entity they no longer had: the swing goes with its fighter
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				died(player);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			STATES.clear();
			HELD_DOWN.clear();
			LAUNCH_ASKED.clear();
			DASHED_FORWARD.clear();
			STEADY.clear();
		});
	}

	private static void forget(UUID id) {
		STATES.remove(id);
		HELD_DOWN.remove(id);
		LAUNCH_ASKED.remove(id);
		DASHED_FORWARD.remove(id);
	}

	/** {@code player} died: a swing under way is cut, and what everyone was shown of it goes at once. */
	private static void died(ServerPlayer player) {
		State state = STATES.get(player.getUUID());
		if (state != null && state.swing != null && !state.swing.landed) {
			cut(player, state);
		}
		if (player.hasAttached(SWING)) {
			player.removeAttached(SWING);
		}
		if (player.hasAttached(HeavyHold.HOLD)) {
			player.removeAttached(HeavyHold.HOLD);
		}
	}

	private static State state(ServerPlayer player) {
		return STATES.computeIfAbsent(player.getUUID(), id -> new State());
	}

	// ---- the string ----

	/** The attack key in combat mode: the next blow now, or as soon as it may go. */
	private static void clicked(ServerPlayer player, int target) {
		if (!CombatStance.on(player) || player.isSpectator() || cantFight(player)
			|| com.jaymoskitchen.pw.power.darktide.DarktideStatus.stunned(player) || com.jaymoskitchen.pw.core.finisher.Finishers.busy(player)) {
			return;
		}
		State state = state(player);
		long now = player.level().getGameTime();
		if (state.swing != null && !state.swing.landed || now < state.readyAt) {
			if (state.readyAt - now <= BUFFER) {
				state.buffered = target;
				state.bufferedAt = now;
			} else {
				state.early = target;
			}
			return;
		}
		start(player, state, target);
	}

	private static void start(ServerPlayer player, State state, int target) {
		long now = player.level().getGameTime();
		state.buffered = NO_TARGET;
		state.bufferedAt = -1L;
		state.early = -2;
		Family family = family(player);
		boolean going = now - state.lastBlowAt <= STRING_TICKS && state.index >= 0;
		int index = going ? (state.index + 1) % family.blows() : 0;
		state.blows = going ? state.blows + 1 : 1;
		Long asked = LAUNCH_ASKED.remove(player.getUUID());
		boolean launch = asked != null && now - asked <= LAUNCH_ASK_WAIT && mayLaunch(player);
		Long dashed = DASHED_FORWARD.remove(player.getUUID());
		// (Hellish Quart picks) or a blow straight out of a dodge back: the leap-back thrust (Footwork)
		boolean lunge = !launch && (dashed != null && now - dashed <= DASH_BLOW_TICKS || DashAttack.chained(player) || Footwork.backThrust(player));
		// (the place's own swing, or the one picked for it: StringPicks)
		int shownIndex = lunge ? Shown.SPRINT : StringPicks.swing(player, family, index);
		if (!lunge && shownIndex == index && index < family.blows() - 1 && family.blows() > 1 && Manners.drunk(player)) {
			// (Hellish Quart picks) the drunken sway's own swings come in no order; a picked one still comes where it was put (Manners)
			shownIndex = player.getRandom().nextInt(family.blows() - 1);
		}
		float share = 1.0F;
		boolean off = false;
		// (2026-12-12) out of a bind, after a guard turned the blow before: the manuals' answer for the weapon (Bind)
		StringMoves technique = lunge || launch ? null : techniqueFor(player);
		// (Hellish Quart picks) the foe inside arm's length: a knee, an elbow, a pommel strike in turn (CloseBlows)
		CloseBlows.Move close = technique != null || launch ? null : CloseBlows.take(player, state.blows, index == family.blows() - 1, lunge);
		StringMoves picked = StringMoves.of(shownIndex);
		if (launch) {
			// its weapon's own launcher swing (bare hands: the fist's); anything else in hand throws its family's own
			shownIndex = launcherSwing(player, shownIndex);
		} else if (technique != null) {
			shownIndex = technique.code();
			share = Bind.BONUS * (technique == StringMoves.OFFHAND_CUT ? DualWield.offShare(player) : 1.0F);
		} else if (close != null) {
			shownIndex = (switch (close) {
				case KNEE -> StringMoves.KNEE_STRIKE;
				case ELBOW -> StringMoves.ELBOW_STRIKE;
				case POMMEL -> StringMoves.POMMEL_STRIKE;
			}).code();
			share = close.share;
		} else if (picked != null && !picked.quart().isEmpty()) {
			// (Hellish Quart picks) the wrist cut and the hanging blow (QuartCuts)
			share = QuartCuts.share(picked.quart());
			QuartCuts.thrown(player, picked.quart());
		} else if (!lunge && DualWield.pair(player) && index % 2 == 1 && index < family.blows() - 1) {
			// (2026-12-12) a pair swings hand about: the off hand throws every other blow but the last, mirrored (DualWield)
			off = true;
			share = DualWield.offShare(player);
		}
		// a quicker weapon swings quicker (within reason), the other grip slower or quicker, a riposte quickest of all
		float rate = Mth.clamp((float) player.getAttributeValue(Attributes.ATTACK_SPEED) / family.speed, 0.75F, 1.35F);
		float pace = Grip.pace(player);
		int impact = Math.max(1, Math.round(family.pace(shownIndex) / rate * pace));
		int gap = Math.max(1, Math.round(family.recovery / rate * pace));
		boolean riposte = Tempo.takeRiposte(player);
		if (riposte && impact > Tempo.RIPOSTE_WINDUP) {
			impact = Tempo.RIPOSTE_WINDUP;
		}
		if (HELD_DOWN.contains(player.getUUID()) && impact <= HeavyHold.CATCH) {
			// (room to catch a held key before a quick blow goes)
			impact = HeavyHold.CATCH + 1;
		}
		Swing swing = new Swing(now, family, shownIndex, lunge, riposte, target, impact, gap);
		swing.launch = launch;
		// (Hellish Quart picks) the manner fought in lands harder or lighter (Manners)
		swing.share = share * Manners.damage(player);
		state.swing = swing;
		state.index = index;
		state.lastBlowAt = now;
		state.readyAt = now + impact + gap;
		player.removeAttached(HeavyHold.HOLD);
		player.setAttached(SWING, new Shown(now, family.ordinal(), shownIndex, impact, off));
		// (Hellish Quart picks) the first blow steps the way they hold, a feint step's real cut steps in (StepBlows)
		StepBlows.swung(player, state.blows, lunge);
		// (and the manner fought in steps around, rocks or lurches: Manners)
		Manners.swung(player, state.blows, lunge);
		// (the whoosh waits for the arm's swing: swingArm)
		Grounded.begin(player, impact + gap, false);
		// (committed: no guard from here to its blow)
		Tempo.lockGuard(player, impact + 1, true);
		// (Hellish Quart picks) back held as it starts: a blow at the legs coming in is slipped (Footwork)
		Footwork.swung(player);
		// (the arm's swing waits a tick: a key still down then holds the blow wound up, and it swings on the let-go; swingArm)
		if (lunge) {
			AttackTells.tellYellow(player.level(), player, impact);
			DashAttack.lunge(player);
		} else if (launch) {
			// (unblockable but parryable, as a lunge: land)
			AttackTells.tellYellow(player.level(), player, impact);
		}
	}

	// ---- the launcher ----

	/** Whether {@code player} may throw the launcher just now: on their feet on the ground, in combat mode, and its wait since the last one done. */
	private static boolean mayLaunch(ServerPlayer player) {
		return player.onGround() && !player.isPassenger() && !player.isSpectator() && !cantFight(player) && CombatStance.on(player)
			&& com.jaymoskitchen.pw.mortal.AirCombo.launcherReady(player);
	}

	/** The swing {@code player}'s launcher throws: their weapon's own ({@link StringMoves#launcher}), or {@code otherwise}. */
	private static int launcherSwing(ServerPlayer player, int otherwise) {
		ItemStack main = player.getMainHandItem();
		WeaponKind kind = WeaponKind.of(main);
		return main.isEmpty() || kind != null ? StringMoves.launcher(kind).code() : otherwise;
	}

	/**
	 * Shift and a click went together ({@link Launch}): a blow under way that hasn't landed (or been held) turns into the
	 * launcher; otherwise the next blow is it, if it starts within {@link #LAUNCH_ASK_WAIT}.
	 */
	private static void launchAsked(ServerPlayer player) {
		if (!mayLaunch(player)) {
			return;
		}
		long now = player.level().getGameTime();
		State state = STATES.get(player.getUUID());
		Swing swing = state == null ? null : state.swing;
		// (a click waiting its turn is the one the ask is for)
		if (swing != null && !swing.landed && !swing.launch && !swing.held && !swing.lunge && state.bufferedAt < 0L
			&& now - swing.start < swing.impact) {
			swing.launch = true;
			Shown shown = player.getAttached(SWING);
			if (shown != null && shown.start() == swing.start) {
				int index = launcherSwing(player, shown.index());
				player.setAttached(SWING, new Shown(shown.start(), shown.family(), index, shown.impact(), false));
			}
			AttackTells.tellYellow(player.level(), player, Math.max(1, (int) (swing.impact - (now - swing.start))));
			return;
		}
		LAUNCH_ASKED.put(player.getUUID(), now);
	}

	private static void tick(ServerPlayer player) {
		HeavyHold.Hold hold = player.getAttached(HeavyHold.HOLD);
		long now = player.level().getGameTime();
		State state = STATES.get(player.getUUID());
		Swing swing = state == null ? null : state.swing;
		if (hold != null && (hold.released() >= 0L && now - hold.released() - hold.left() > HOLD_OVER
			|| hold.released() < 0L && (swing == null || !swing.charging))) {
			// its motion is long over: nothing after it is kept back
			player.removeAttached(HeavyHold.HOLD);
		}
		if (state == null) {
			return;
		}
		// (an execution begun by holding attack on someone down cuts the blow the click threw)
		if (!CombatStance.on(player) || cantFight(player) || com.jaymoskitchen.pw.core.finisher.Finishers.busy(player)) {
			if (swing != null && !swing.landed) {
				cut(player, state);
			}
		}
		swing = state.swing;
		if (swing != null && !swing.landed) {
			long age = now - swing.start;
			if (age < swing.impact) {
				Tempo.lockGuard(player, (int) (swing.impact - age) + 1, true);
			}
			held(player, state, swing, now, age);
			if (!swing.charging && now - swing.start >= swing.impact) {
				land(player, state, swing);
			}
		}
		Shown shown = player.getAttached(SWING);
		if (shown != null && (state.swing == null || state.swing.landed) && now - state.lastBlowAt > SHOWN_AFTER + shown.impact()) {
			player.removeAttached(SWING);
		}
		if (state.bufferedAt >= 0L) {
			if (now - state.bufferedAt > BUFFER + 1) {
				state.bufferedAt = -1L;
			} else if (now >= state.readyAt && (state.swing == null || state.swing.landed) && CombatStance.on(player) && !cantFight(player)) {
				start(player, state, state.buffered);
			}
		}
		if (state.early != -2) {
			if (!HELD_DOWN.contains(player.getUUID())) {
				// let go before its turn: it was only an early click
				state.early = -2;
			} else if (now >= state.readyAt && (state.swing == null || state.swing.landed) && CombatStance.on(player) && !cantFight(player)) {
				start(player, state, state.early);
			}
		}
	}

	/**
	 * A blow with the key still down {@link HeavyHold#CATCH} ticks in slows where it is; with it down {@link #HOLD_TICKS}
	 * in it's a heavy (let go before that, it goes on as the plain blow it was). It waits wound up until the key is let go
	 * or for {@link #CHARGE_MOST}, and the same motion runs on into its blow. A dodge carries it along, and it goes as the
	 * dodge comes to a stop.
	 */
	private static void held(ServerPlayer player, State state, Swing swing, long now, long age) {
		// (the launcher is never held into a heavy)
		boolean down = HELD_DOWN.contains(player.getUUID()) && !swing.launch;
		if (!swing.charging) {
			if (!swing.let && down && age >= HeavyHold.CATCH && age < swing.impact) {
				swing.charging = true;
				swing.chargedAt = now;
				player.setAttached(HeavyHold.HOLD, new HeavyHold.Hold(swing.start, swing.motion, -1L, 0));
				hold(player, state, swing, now, age);
			} else if (age >= HeavyHold.CATCH) {
				// a plain click: the arm swings now
				swingArm(player, swing);
			}
			return;
		}
		if (!swing.held && down && age >= HOLD_TICKS) {
			// no star yet: it shows only as the blow comes out
			swing.held = true;
		}
		boolean dashing = swing.dashedAt >= 0L && !stopping(player, swing.dashedAt);
		if (!dashing && (!down || now - swing.chargedAt >= CHARGE_MOST)) {
			release(player, state, swing, now, age);
		} else {
			hold(player, state, swing, now, age);
		}
	}

	/**
	 * The held blow goes no nearer to landing this tick, and nothing follows it. The swing's committed step goes on too, so
	 * the view stays as narrow as it went for the blow while it's held (Andy, Vanilla+ 2026-12-10: "your fov should stay
	 * focused while you have an attack charged"): it widened when the step ran out under a long hold.
	 */
	private static void hold(ServerPlayer player, State state, Swing swing, long now, long age) {
		swing.impact = (int) age + HELD_EXTRA;
		state.readyAt = now + HELD_EXTRA + swing.gap;
		Grounded.extend(player, HELD_EXTRA + swing.gap);
	}

	/** Whether the dodge made at {@code dashedAt} is so near its stop that a heavy let go now lands as it comes to it. */
	private static boolean stopping(ServerPlayer player, long dashedAt) {
		long time = player.level().getGameTime();
		int lead = HeavyHold.RELEASE;
		com.jaymoskitchen.pw.stamina.Dodge.Rolling roll = player.getAttached(com.jaymoskitchen.pw.stamina.Dodge.ROLLING);
		if (roll == null || roll.start() < dashedAt) {
			return time - dashedAt >= DASH_STOP - lead;
		}
		int stop = switch (roll.kind()) {
			case com.jaymoskitchen.pw.stamina.Dodge.DASH -> Math.max(com.jaymoskitchen.pw.stamina.Dodge.DASH_SPEED.length - lead,
				com.jaymoskitchen.pw.stamina.Dodge.ROLL_HOLD_TICKS + ROLL_HEARD);
			case com.jaymoskitchen.pw.stamina.Dodge.ROLL -> com.jaymoskitchen.pw.stamina.Dodge.ROLL_SPEED.length - lead;
			default -> com.jaymoskitchen.pw.stamina.Dodge.drawn(roll.kind()) - lead;
		};
		return time - roll.start() >= stop;
	}

	/**
	 * The arm's swing, seen in first person and by everyone, and heard: as a plain blow goes, or as a held one is let go
	 * (Andy, 2026-12-10: "charged attacks fire immediately when they should play the windup, then attack on release").
	 */
	private static void swingArm(ServerPlayer player, Swing swing) {
		if (swing.swung) {
			return;
		}
		swing.swung = true;
		if (!swing.held) {
			// One breath when the arm actually moves. A heavy already grunts with its red tell.
			player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), net.minecraft.sounds.SoundEvents.PLAYER_BREATH,
				net.minecraft.sounds.SoundSource.PLAYERS, 0.24F, 1.55F);
		}
		player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS,
			0.35F, 1.3F + player.getRandom().nextFloat() * 0.2F);
		FieryCombat.feedback(player, "swing", 1.0F);
	}

	/** {@code player}'s held blow is let go: the same motion runs on from where it waited, into the blow. */
	private static void release(ServerPlayer player, State state, Swing swing, long now, long age) {
		swing.charging = false;
		swing.let = true;
		swingArm(player, swing);
		// (a plain blow only lost the tick or two it was looked at)
		int left = swing.held ? HeavyHold.RELEASE : Math.max(1, swing.motion - HeavyHold.CATCH);
		player.setAttached(HeavyHold.HOLD, new HeavyHold.Hold(swing.start, swing.motion, now, left));
		swing.impact = (int) age + left;
		state.readyAt = now + left + swing.gap;
		state.lastBlowAt = now;
		Grounded.begin(player, Math.max(1, left + swing.gap), false);
		state.lockUntil = Math.max(state.lockUntil, now + left);
		if (swing.held) {
			// the one red star, just before the blow comes out, held till it lands
			AttackTells.tell(player.level(), player, true, left);
		}
	}

	/** The swing under way is cut short (a dodge, a flinch, a daze, a feint): nothing of it lands. */
	private static void cut(ServerPlayer player, State state) {
		state.swing = null;
		state.buffered = NO_TARGET;
		state.bufferedAt = -1L;
		state.early = -2;
		player.removeAttached(HeavyHold.HOLD);
		player.removeAttached(SWING);
		Grounded.end(player);
		// a swing cut short takes its star with it
		AttackTells.cancel(player);
	}

	// ---- the blow landing ----

	/** {@code swing}'s blow comes through: on the foe it was aimed at, or the one most in front within reach. */
	private static void land(ServerPlayer player, State state, Swing swing) {
		swing.landed = true;
		swingArm(player, swing);
		if (swing.launch) {
			// (the string starts over after the launcher)
			state.index = -1;
		}
		LivingEntity target = target(player, swing.target);
		if (target == null) {
			recover(player, state, swing, false);
			return;
		}
		boolean tagBlock = (swing.held || swing.lunge || swing.launch) && player.addTag(Guard.UNBLOCKABLE_TAG);
		boolean tagParry = swing.held && player.addTag(Guard.UNPARRYABLE_TAG);
		hitBy = player;
		hitOn = target;
		hitHeavy = swing.held;
		hitShare = swing.share;
		hitMoving = target.getDeltaMovement();
		// a heavy (not the launcher): Kitchen's big-hit floor leaves it to landed, and whether it floors the foe is seen now,
		// before it lands and spoils the foe's own wind-up (HeavyBlows)
		boolean heavy = swing.held && !swing.launch;
		if (heavy && target instanceof Mob mob) {
			com.jaymoskitchen.ragdoll.MobRagdolls.heavyBlow(mob);
		}
		hitFloors = heavy && HeavyBlows.floors(target);
		try {
			// the string's own pace stands in for the attack charge: every blow of it lands whole
			((AttackTickerAccessor) player).jaymoskitchen$setAttackStrengthTicker(1000);
			player.attack(target);
			player.resetOnlyAttackStrengthTicker();
			flinch(player, target, swing.held, bodyShot(swing));
			landed(player, target, swing);
		} finally {
			hitBy = hitOn = null;
			hitShare = 1.0F;
			hitFloors = false;
			if (tagBlock) {
				player.removeTag(Guard.UNBLOCKABLE_TAG);
			}
			if (tagParry) {
				player.removeTag(Guard.UNPARRYABLE_TAG);
			}
		}
		recover(player, state, swing, true);
	}

	/** Who {@code player}'s blow lands on: the one they aimed at or are locked onto if it's in reach, else the one most in front. */
	private static @Nullable LivingEntity target(ServerPlayer player, int aimed) {
		double reach = player.entityInteractionRange() + REACH_SLACK;
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		LivingEntity locked = LockOn.target(player);
		if (locked != null && fits(player, locked, eye, look, reach)) {
			return locked;
		}
		if (aimed != NO_TARGET && player.level().getEntity(aimed) instanceof LivingEntity living && fits(player, living, eye, look, reach)) {
			return living;
		}
		LivingEntity best = null;
		double bestScore = -1.0;
		AABB around = player.getBoundingBox().inflate(reach);
		for (LivingEntity near : player.level().getEntitiesOfClass(LivingEntity.class, around, e -> fits(player, e, eye, look, reach))) {
			Vec3 to = near.getBoundingBox().getCenter().subtract(eye).normalize();
			double score = to.dot(look);
			if (score > bestScore) {
				bestScore = score;
				best = near;
			}
		}
		return best;
	}

	private static boolean fits(ServerPlayer player, LivingEntity target, Vec3 eye, Vec3 look, double reach) {
		if (target == player || !target.isAlive() || target.isSpectator() || !target.isPickable() || target.isPassengerOfSameVehicle(player)
			|| target instanceof net.minecraft.world.entity.decoration.ArmorStand && target.isInvisible()) {
			return false;
		}
		AABB box = target.getBoundingBox();
		Vec3 nearest = new Vec3(Mth.clamp(eye.x, box.minX, box.maxX), Mth.clamp(eye.y, box.minY, box.maxY), Mth.clamp(eye.z, box.minZ, box.maxZ));
		if (nearest.distanceToSqr(eye) > reach * reach) {
			return false;
		}
		Vec3 to = box.getCenter().subtract(eye);
		if (to.lengthSqr() > 1.0E-4 && to.normalize().dot(look) < CONE_COS && !box.inflate(0.3).contains(eye.add(look.scale(Math.min(reach, to.length()))))) {
			return false;
		}
		return player.hasLineOfSight(target);
	}

	/**
	 * What the blow did to {@code target}: a player flinches (a riposte, or a swing already coming out, trades instead); a
	 * mob's poise takes the blow ({@link ClashPoise}), twitches ({@code HitReactions#twitch}) and swings back, and the blow
	 * that breaks it flinches it and spoils its wind-up.
	 */
	/** Whether {@code swing} is a body shot ({@link StringMoves#body}): it counts {@link StringMoves#BODY_POISE} times against poise. */
	private static boolean bodyShot(Swing swing) {
		StringMoves extra = StringMoves.of(swing.index);
		return extra != null && extra.body;
	}

	private static void flinch(ServerPlayer player, LivingEntity target, boolean heavy, boolean body) {
		if (target instanceof ServerPlayer victim) {
			State state = STATES.get(victim.getUUID());
			Swing swing = state == null ? null : state.swing;
			long now = victim.level().getGameTime();
			if (swing != null && !swing.landed && (swing.riposte && now - swing.start < swing.impact
				|| now - swing.start >= swing.impact - 1)) {
				return;
			}
			if (swing != null && !swing.landed && HyperArmor.absorbs(victim, player, swing.start)) {
				// armour heavy enough to carry the wind-up through it: no flinch, only the twitch that shows the blow landed
				com.jaymoskitchen.pw.core.HitReactions.twitch(victim, player);
				return;
			}
			flinchPlayer(victim, swing != null && !swing.landed);
			return;
		}
		if (!(target instanceof Mob mob)) {
			return;
		}
		if (!ClashPoise.absorbs(mob, player, heavy, body ? StringMoves.BODY_POISE : 1.0F)) {
			Tempo.spoil(mob);
			com.jaymoskitchen.pw.power.darktide.DarktideStatus.stun(mob, Tempo.MOB_FLINCH);
		} else {
			Tempo.answer(mob, player);
			// its poise took it: no stagger and its swing goes on, but it twitches, so the blow reads as landed (Andy,
			// 2026-12-11: "theres no hit feedback on a poise hit so the player thinks thayre doing no damage")
			com.jaymoskitchen.pw.core.HitReactions.twitch(mob, player);
		}
	}

	/** {@code player} flinches: no attack for a moment, no guard or dodge for less; {@code spoiled}: their swing is lost. */
	private static void flinchPlayer(ServerPlayer player, boolean spoiled) {
		State state = state(player);
		long now = player.level().getGameTime();
		state.readyAt = Math.max(state.readyAt, now + Tempo.FLINCH_ATTACK);
		Tempo.lockGuard(player, Tempo.FLINCH_GUARD, spoiled);
		Tempo.lockDodge(player, Tempo.FLINCH_GUARD);
		if (spoiled) {
			cut(player, state);
		}
	}

	/**
	 * The blow landed on {@code target}: a plain one only nudges it (the next reaches it still); a held one staggers it and
	 * pushes it back by the player's Might, or, interrupting its own heavy or catching it getting up, throws it back as a
	 * ragdoll ({@link #HEAVY_ALONG}, {@link HeavyBlows}); the launcher throws it up instead ({@link #LAUNCH_UP}).
	 */
	private static void landed(ServerPlayer player, LivingEntity target, Swing swing) {
		if (com.jaymoskitchen.pw.mortal.AirCombo.owns(target)) {
			// up in an air combo, or slammed down: its flight is the combo's (the juggle's bump, the slam's drive)
			return;
		}
		Vec3 away = target.position().subtract(player.position());
		away = new Vec3(away.x, 0.0, away.z);
		away = away.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, player.getYRot()) : away.normalize();
		// (a heavy that interrupts the foe's own heavy, or catches it getting up, floors it even if it was thrown lately)
		boolean floors = swing.held && !swing.launch && hitFloors;
		// (2026-12-17, HeavyBlows) a broken posture, this blow's break too, always goes limp under a heavy, a player's as well,
		// even thrown lately; one still standing may by the weapon's heft and the Might edge, unless it was thrown lately. The
		// string's last blow rolls the same, and pushes like a heavy for whoever has any chance at all
		boolean heavy = swing.held && !swing.launch;
		boolean finisher = !swing.held && !swing.launch && !swing.lunge && swing.family.blows() > 1
			&& state(player).index == swing.family.blows() - 1 && HeavyBlows.chance(player, target) > 0.0F;
		boolean broken = heavy && !floors && Poise.brokenNow(target);
		boolean rolled = (heavy || finisher) && !floors && !broken && !steady(target) && HeavyBlows.rolls(player, target);
		boolean steady = steady(target) && !floors && !broken;
		if (swing.launch) {
			// the air combo takes it from here (the juggle, the slam, the enemy step); too big or too soon, it's only thrown up
			Vec3 launched = com.jaymoskitchen.pw.mortal.AirCombo.launcher(player, target);
			Vec3 up = launched != null ? launched : new Vec3(away.x * LAUNCH_ALONG, LAUNCH_UP, away.z * LAUNCH_ALONG);
			knock(target, v -> up);
			return;
		}
		if (!swing.held && !finisher || steady) {
			// (nothing but a nudge: the string's next blow still reaches; one thrown back lately isn't moved at all)
			Vec3 nudge = steady ? Vec3.ZERO : new Vec3(away.x * NUDGE_ALONG, NUDGE_UP, away.z * NUDGE_ALONG);
			Vec3 before = hitMoving;
			knock(target, v -> new Vec3(before.x * 0.5 + nudge.x, Math.min(v.y, Math.max(before.y, 0.0) + nudge.y), before.z * 0.5 + nudge.z));
			return;
		}
		// (thrown or pushed into a wall, it bangs on it)
		WallBang.knocked(target, player);
		if ((broken || rolled) && HeavyBlows.throwLimp(player, target, away)) {
			// thrown limp (dropped where it stands below 50 Might with no knockback); one that can't is staggered below
			STEADY.put(target, target.level().getGameTime() + STEADY_TICKS);
			return;
		}
		if (floors && target instanceof Mob mob) {
			// it goes limp and is thrown as its ragdoll (HeavyBlows); one that can't (a boss, in water) is staggered below
			double upgrade = Mth.clamp(player.getAttributeValue(Attributes.ATTACK_KNOCKBACK) / HEAVY_FULL, 0.0, 1.0);
			double along = Mth.lerp(upgrade, HEAVY_ALONG, HEAVY_ALONG_MOST);
			Vec3 thrown = new Vec3(away.x * along, Mth.lerp(upgrade, HEAVY_UP, HEAVY_UP_MOST), away.z * along);
			knock(target, v -> new Vec3(thrown.x, Math.max(v.y, thrown.y), thrown.z));
			if (com.jaymoskitchen.pw.power.web.KitchenCompat.knockBackLimp(mob, thrown.x * HEAVY_LIMP, thrown.y, thrown.z * HEAVY_LIMP)) {
				STEADY.put(target, target.level().getGameTime() + STEADY_TICKS);
				return;
			}
		}
		// any other heavy: the stronger stagger, and a push back on its feet by the player's Might (HeavyBlows)
		if (target.level() instanceof ServerLevel level) {
			Stagger.heavy(level, target, player, 0);
		}
		double push = HeavyBlows.pushSpeed(player);
		Vec3 before = hitMoving, pushed = away.scale(push);
		knock(target, v -> new Vec3(pushed.x, Math.min(v.y, Math.max(before.y, 0.0)), pushed.z));
	}

	/** Changes how {@code target} is thrown by the blow that just landed on it. */
	public static void knock(LivingEntity target, UnaryOperator<Vec3> change) {
		target.setDeltaMovement(change.apply(target.getDeltaMovement()));
		target.needsSync = true;
	}

	/** Whether {@code target} was thrown back so lately that nothing throws it back again ({@link #STEADY_TICKS}). */
	public static boolean steady(LivingEntity target) {
		if (STEADY.isEmpty()) {
			return false;
		}
		Long until = STEADY.get(target);
		return until != null && target.level().getGameTime() < until;
	}

	/**
	 * The recovery after {@code player}'s blow: after a hit the guard is back a few ticks in; after a miss there's no guard
	 * and no dodge for all of it, and the mobs after them punish it.
	 */
	private static void recover(ServerPlayer player, State state, Swing swing, boolean met) {
		int recovery = met ? swing.held ? Tempo.HEAVY_RECOVERY_HIT : Tempo.RECOVERY_HIT
			: swing.held ? Tempo.HEAVY_RECOVERY_MISS : Tempo.RECOVERY_MISS;
		long now = player.level().getGameTime();
		// (a hit's recovery is no longer than the weapon's own pace; a miss is punished whatever the weapon)
		long ready = now + (met ? Math.min(recovery, swing.gap) : recovery);
		state.readyAt = Math.max(state.readyAt, ready);
		Grounded.extend(player, Math.max(1, (int) (state.readyAt - now)));
		if (met) {
			Tempo.lockGuard(player, Tempo.GUARD_BACK, true);
		} else {
			// (a dodge still cancels it)
			Tempo.lockGuard(player, recovery, true);
			Tempo.punish(player);
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.PLAYERS, 0.6F, 1.0F);
		}
	}

	// ---- what the rest of the combat asks ----

	/** Whether {@code player}'s blow under way is a held one (server). */
	public static boolean held(ServerPlayer player) {
		Swing swing = swing(player);
		return swing != null && swing.held;
	}

	/** Whether {@code player}'s blow under way is the launcher (Shift with the click). */
	public static boolean launching(ServerPlayer player) {
		Swing swing = swing(player);
		return swing != null && swing.launch;
	}

	/** Whether {@code player}'s blow under way is a lunge (out of a forward dodge). */
	public static boolean lunge(ServerPlayer player) {
		Swing swing = swing(player);
		return swing != null && swing.lunge;
	}

	private static @Nullable Swing swing(ServerPlayer player) {
		State state = STATES.get(player.getUUID());
		return state == null || state.swing == null || state.swing.landed ? null : state.swing;
	}

	/** Whether {@code player} is winding up a blow of the string just now (server): its blow still to land, or a heavy still held. */
	public static boolean windingUp(ServerPlayer player) {
		Swing swing = swing(player);
		return swing != null && (swing.charging || player.level().getGameTime() - swing.start < swing.impact);
	}

	/** Whether a blow of {@code player}'s string is under way just now (server), its wind-up or its swing. */
	public static boolean swinging(ServerPlayer player) {
		State state = STATES.get(player.getUUID());
		return state != null && state.swing != null && (!state.swing.landed || player.level().getGameTime() < state.readyAt);
	}

	/** Which blow of the string {@code player}'s is, counting from 1 (server). */
	public static int blowNumber(ServerPlayer player) {
		State state = STATES.get(player.getUUID());
		return state == null ? 0 : state.blows;
	}

	/** {@code damage} to {@code entity}, as the string's blow landing on it just now hits for (an off-hand blow, a technique's bonus). */
	public static float share(LivingEntity entity, net.minecraft.world.damagesource.DamageSource source, float damage) {
		return entity == hitOn && hitBy != null && source.getEntity() == hitBy ? damage * hitShare : damage;
	}

	/** The technique {@code player}'s next blow comes out of a bind as, or null ({@link Bind}). */
	private static @Nullable StringMoves techniqueFor(ServerPlayer player) {
		String clip = Bind.take(player);
		return clip == null ? null : StringMoves.technique(clip);
	}

	/** Whether a blow of the string is landing on {@code entity} right now. */
	public static boolean landingOn(LivingEntity entity) {
		return entity == hitOn;
	}

	/** Kitchen's second block: bare fists raised ({@link BareGuard}); any guard held in hand is {@link Guard}'s. */
	public static boolean blocking(ServerPlayer player) {
		return BareGuard.up(player);
	}

	/** Kitchen has no second block of its own to knock down. */
	public static boolean breakBlock(ServerPlayer player) {
		return false;
	}

	/**
	 * The vent's evasive ({@code Vent}): a meter of its own, unseen, that fills as blows land on you ({@link #struck},
	 * {@link #EVASIVE_FULL} of them) and is spent whole by a vent. True if it was full, and is spent now.
	 */
	public static boolean spendEvasive(ServerPlayer player) {
		State state = STATES.get(player.getUUID());
		if (state == null || state.evasive < EVASIVE_FULL) {
			return false;
		}
		state.evasive = 0;
		return true;
	}

	/** The string, if one is under way, gives way at once (its swing stops, nothing buffered follows), so a move made now plays clean. */
	public static void giveWay(ServerPlayer player) {
		Grounded.end(player);
		State state = STATES.get(player.getUUID());
		if (state != null && state.swing != null && !state.swing.landed) {
			cut(player, state);
		}
	}

	/** {@code player} is dazed: no attack for {@code ticks}, and a swing they were winding up is lost (a riposte's too). */
	public static void daze(ServerPlayer player, int ticks) {
		Grounded.end(player);
		State state = state(player);
		if (state.swing != null && !state.swing.landed) {
			cut(player, state);
		}
		state.readyAt = Math.max(state.readyAt, player.level().getGameTime() + ticks);
	}

	/** {@code player} is stunned {@code ticks} (a shove, bash or kick caught their attack): as a daze. */
	public static void stun(ServerPlayer player, int ticks) {
		daze(player, ticks);
	}

	/**
	 * A mob's blow landed on {@code player} (not blocked; {@code Tempo}). A riposte's wind-up goes on; a blow in its release
	 * trades (both land, neither is spoiled); heavy armour carries a swing through it; otherwise they flinch, and a swing
	 * they were winding up is spoiled.
	 */
	public static void struck(ServerPlayer player) {
		if (!CombatStance.on(player)) {
			return;
		}
		State state = state(player);
		state.evasive = Math.min(EVASIVE_FULL, state.evasive + 1);
		Swing swing = state.swing != null && !state.swing.landed ? state.swing : null;
		long now = player.level().getGameTime();
		if (swing != null) {
			if (swing.riposte && now - swing.start < swing.impact || now - swing.start >= swing.impact - 1) {
				return;
			}
			if (HyperArmor.absorbs(player, swing.start)) {
				// carried through in heavy armour: only the twitch that shows the blow landed
				com.jaymoskitchen.pw.core.HitReactions.twitch(player, null);
				return;
			}
		}
		flinchPlayer(player, swing != null);
	}

	/**
	 * {@code player} pressed the guard key mid wind-up ({@code Tempo#FEINT_COST}): the swing is drawn back unthrown and the
	 * guard is free at once. Too late (its release) or not swinging: nothing.
	 */
	public static void feint(ServerPlayer player) {
		State state = STATES.get(player.getUUID());
		Swing swing = state == null ? null : state.swing;
		long now = player.level().getGameTime();
		if (!CombatStance.on(player) || swing == null || swing.landed || !swing.charging && now - swing.start >= swing.impact - Tempo.FEINT_LATE
			|| !com.jaymoskitchen.pw.stamina.Feathers.spend(player, Tempo.FEINT_COST)) {
			return;
		}
		cut(player, state);
		state.readyAt = now + Tempo.FEINT_RECOVERY;
		Tempo.freeGuard(player);
		// (Hellish Quart picks) a side-stepping first blow feinted: the next is the feint step's real cut (StepBlows)
		StepBlows.feinted(player);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.PLAYERS, 0.5F, 1.3F);
	}

	/**
	 * {@code player} dodges: a swing of theirs under way ends, the string keeping its place, and there's no wait before the
	 * next blow. {@code forward}: the blow after it is a lunge. A heavy held goes along, and goes as the dodge stops.
	 */
	public static void dodged(ServerPlayer player, boolean forward) {
		State state = state(player);
		Swing swing = state.swing;
		long now = player.level().getGameTime();
		if (swing != null && !swing.landed && swing.charging && swing.held) {
			swing.dashedAt = now;
			return;
		}
		if (swing != null && !swing.landed) {
			cut(player, state);
		}
		Tempo.freeGuard(player);
		if (state.readyAt > now) {
			state.readyAt = now;
		}
		if (forward) {
			DASHED_FORWARD.put(player.getUUID(), now);
		}
	}

	/**
	 * A weapon change mid-string ({@code SwapString}): if the string is still going, its clock starts again from now, so the
	 * next blow keeps its place however long the swap took. True if there was a string to keep.
	 */
	public static boolean keepString(ServerPlayer player) {
		State state = STATES.get(player.getUUID());
		long now = player.level().getGameTime();
		if (state == null || state.index < 0 || now - state.lastBlowAt > STRING_TICKS) {
			return false;
		}
		state.lastBlowAt = now;
		return true;
	}

	/** The jump cancel ({@code SwapString}): Jump pressed in a blow's recovery clears the wait before the next. True if there was one. */
	public static boolean jumpCancel(ServerPlayer player) {
		State state = STATES.get(player.getUUID());
		long now = player.level().getGameTime();
		// (the recovery only: a blow still on its way in isn't cut by a jump)
		if (state == null || state.readyAt <= now || state.lockUntil > now || state.swing != null && !state.swing.landed
			|| now - state.lastBlowAt > STRING_TICKS) {
			return false;
		}
		state.readyAt = now;
		return true;
	}

	/** The body {@code entity}'s string blow is landing from, if one is landing just now. */
	public static @Nullable Entity striking() {
		return hitBy;
	}
}
