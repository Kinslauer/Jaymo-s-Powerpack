package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.BetterCombatClash;
import com.jaymospowers.compat.BetterCombatWeapons;
import com.jaymospowers.compat.BloodClash;
import com.jaymospowers.compat.ClashMoveSet;
import com.jaymospowers.core.Carry;
import com.jaymospowers.core.HitStop;
import com.jaymospowers.core.OutOfPlay;
import com.jaymospowers.core.finisher.Finishers;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Reason's own fight core: combat mode's state for every fighter, and the string's blows, dashes, stuns and evasive that
 * go by it. Andy (2026-11-27) picked Combo Clash's combat ("This is pretty much the EXACT combat system i am after ... I'd
 * like dodges and 4 hit strings especially"), and the pack ran on that mod's jar for a while. Andy (2026-12-16, "Finish the
 * two things missing") took it out: everything it still did is ours here, by the same rules, and nothing of it is copied
 * (it was all rights reserved).
 * <ul>
 * <li><b>The string</b> is thrown by our engine ({@code combat.strings.StringEngine}); this keeps each blow's state
 * ({@link State}: under way since, landing at, next ready at) and everything that reads and changes it: held heavies, the
 * launcher, lunges, feints, ripostes, flinches, recoveries, the grip's pace and our move sets ({@link ClashMoveSet}, asked
 * in order, {@link #addSets}). Andy (2026-11-29): "the 4th hit should no longer knockback, instead the heavy attacks should
 * knockback, meaning the combo now infinitely loops"; a held blow (red) staggers the foe and pushes it back by the
 * player's Might, and throws it limp only when it interrupts the foe's own heavy or catches it getting up
 * ({@code combat.HeavyBlows}).</li>
 * <li><b>Dashes</b>: on the ground Alt is our own dodge ({@code stamina.Dodge}, {@link #dodged}); in the air it's the short
 * dash ({@link #airDash}: {@link #AIR_DASH_TICKS} ticks, about 2.3 blocks), once a jump (Andy's pick, 2026-12-16). Either
 * cuts a swing under way and clears the wait before the next blow, the string keeping its place; its cooldown is
 * {@link #DASH_COOLDOWN} ticks, {@link #STRING_DASH_COOLDOWN} inside a string.</li>
 * <li><b>Stuns and the evasive</b>: a stunned fighter can't move, strike or dash ({@link #clashStun}); a stunned player's Alt
 * is the evasive, a hop back out of it that throws off whatever held them, on its own meter ({@link #EVASIVE_FULL}),
 * filling with time and with blows taken (Andy's pick: "keep the evasive on its own meter").</li>
 * <li><b>Bare hands' block</b> is our bare guard ({@link BareGuard}), its first moments our parry.</li>
 * <li><b>How a blow feels</b>: the hit-stop and the tamed camera kick ({@code core.HitStop}), the stars, the sounds
 * ({@link #clashFeel}).</li>
 * </ul>
 * Anyone who can't fight just now (downed or out cold, carried, fainting, tied, black while a new life is made,
 * {@link OutOfPlay}, or crippled off their feet, {@link Finishers#helpless}) throws no blows ({@link #cantFight}).
 */
public final class Fighting {
	/**
	 * Its fourth blow's throw (blocks a tick along, up), and what each level of Knockback adds along: no more than its other
	 * blows' nudge.
	 */
	public static final double FINISHER_ALONG = 0.18, FINISHER_UP = 0.0, FINISHER_KNOCKBACK_LEVEL = 0.0;
	/**
	 * A held (heavy) blow's throw of the foe it floors ({@code combat.HeavyBlows}: its own heavy interrupted, or caught
	 * getting up; blocks a tick along, up) with no upgrades, the most it can be, and
	 * the attack knockback that takes it there. Andy (2026-11-30): "knocked back less now. the current should be the maximum
	 * with upgrades, and they should ragdoll upon knockback". All three ranks of Bulldozer are exactly {@link #HEAVY_FULL}.
	 */
	public static final double HEAVY_ALONG = 0.7, HEAVY_UP = 0.25, HEAVY_ALONG_MOST = 1.45, HEAVY_UP_MOST = 0.42, HEAVY_FULL = 0.75;
	/**
	 * A ragdoll's share of that speed along: it loses little to the air (0.985 a tick, a living thing 0.91), so at the same
	 * speed it would fly half as far again. Andy (2026-12-12), of a heavy that floors: "make them half as far" (it was 0.6).
	 */
	public static final double HEAVY_LIMP = 0.3;
	/**
	 * The dash's cooldown (ticks): every way, and inside a string. Andy (2026-11-29): "make it 30 standard", "shorten it in
	 * combo".
	 */
	public static final int DASH_COOLDOWN = 30, STRING_DASH_COOLDOWN = 12;
	/** A string is still going this long after its last blow (ticks). */
	static final int STRING_TICKS = 26;
	/** A blow started this soon after a forward dash is thrown out of it (a lunge; a Z Fighter's running jump kick). */
	static final int DASH_BLOW_TICKS = 8;
	/**
	 * The air dash (Andy, 2026-11-28: "the dash i want should be quick and short"): this many ticks at this speed (blocks a
	 * tick), and the body is held to it this long (no blow starts sooner).
	 */
	static final int AIR_DASH_TICKS = 3, DASH_LOCK = 3;
	static final double AIR_DASH_SPEED = 0.76;
	/** How long a dash's motion (or the evasive's) is shown (ticks). */
	public static final int DASH_SHOWN = 10, EVASIVE_SHOWN = 12;
	/**
	 * The string's variants: 3 the fourth blow, 4 that blow with jump held (the launcher's old place), 5 that blow in the air.
	 * Below 3, the first three blows.
	 */
	public static final int FOURTH = 3, UPPERCUT = 4, DOWNSLAM = 5;
	/** The evasive's meter: full at this, filling this much a tick (full in 20 s) and this much for each blow taken. */
	public static final float EVASIVE_FULL = 100.0F, EVASIVE_REGEN = 0.25F, EVASIVE_PER_HIT = 8.0F;
	/** The evasive: untouchable this long, held to it this long (ticks), and thrown back and up this hard (blocks a tick). */
	static final int EVASIVE_IFRAMES = 12, EVASIVE_LOCK = 6;
	static final double EVASIVE_BACK = 1.0, EVASIVE_UP = 0.45;
	/**
	 * No fall damage in a fight (as combat mode always had it): this long after being hurt or landing a blow, or after a
	 * blow or dash of your own (ticks).
	 */
	static final int NO_FALL_HURT = 100, NO_FALL_ACTION = 60;
	/** A stunned mob's movement (all of it gone), by this modifier. */
	private static final Identifier STUN_SLOW = JaymosPowers.id("fight_stun");

	/** Server: the player whose blow the engine is starting just now, and when each last threw a jump finisher. */
	private static @Nullable ServerPlayer starting;
	private static final Map<UUID, Long> JUMP_FINISHER = new HashMap<>();
	/** Server: whether the dash being worked out just now is inside a string, and when each last dashed forward. */
	private static boolean dashInString;
	private static final Map<UUID, Long> DASHED_FORWARD = new HashMap<>();
	/** The variant of the blow being started ({@link #variant}), for {@link #ownSwing}. */
	private static int startingVariant;

	private Fighting() {
	}

	/** Whether {@code player} can't throw a blow just now (both sides use it). */
	public static boolean cantFight(Player player) {
		return OutOfPlay.is(player) || Carry.bound(player) || Finishers.incapacitated(player);
	}

	// ---- a fighter's state ----

	/** One fighter's state (server; the clock is the game time). */
	static final class State {
		/** A blow of the string under way: since when, ticks to its landing, when the next may go, and its variant. */
		boolean swinging;
		long actionStart;
		int impact;
		long ready;
		int variant;
		/** A fist's blow: its own recovery after landing (ticks, boxing/FistPace), or 0 for any other blow (combat.Tempo's). */
		int fistRecovery;
		/** When the string last threw a blow, and until when the body is held to a blow or a dash (no other starts). */
		long lastBlow = Long.MIN_VALUE / 2;
		long lockUntil;
		/** Stunned till then: no moving, striking or dashing; a player's way out is the evasive. */
		long stunUntil;
		/** The evasive's meter ({@link #EVASIVE_FULL} full), and untouchable till then (after one). */
		float evasive;
		long iframesUntil;
		/** The next dash may go at; the dash under way's ticks left and its speed; dashed in the air since last on the ground. */
		long dashReady;
		int dashTicks;
		Vec3 dashVec = Vec3.ZERO;
		boolean airDashed;
		/** When last hurt, last landed a blow, and last struck or dashed (for no fall damage in a fight). */
		long lastHurt = Long.MIN_VALUE / 2, lastLanded = Long.MIN_VALUE / 2, lastAction = Long.MIN_VALUE / 2;

		boolean stunned(long now) {
			return now < stunUntil;
		}

		void cancelAction() {
			swinging = false;
		}
	}

	private static final Map<LivingEntity, State> STATES = new WeakHashMap<>();

	/** {@code entity}'s state if it has one (server). */
	static @Nullable State peek(LivingEntity entity) {
		return entity.level().isClientSide() ? null : STATES.get(entity);
	}

	/** {@code entity}'s state, made if it has none (server). */
	static State state(LivingEntity entity) {
		return STATES.computeIfAbsent(entity, e -> new State());
	}

	/** The fight's clock for {@code entity} (the game time). */
	public static long clashNow(LivingEntity entity) {
		return entity.level().getGameTime();
	}

	/**
	 * What a player's own client needs of their state, synced to them alone: stunned till, held to a blow or dash till
	 * (slowed, the hotbar kept), the evasive's meter (a whole share of {@link #EVASIVE_FULL}), and the next dash at.
	 */
	public record Shown(long stunUntil, long lockUntil, int evasive, long dashReady) {
		public static final StreamCodec<ByteBuf, Shown> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, Shown::stunUntil,
			ByteBufCodecs.VAR_LONG, Shown::lockUntil, ByteBufCodecs.VAR_INT, Shown::evasive, ByteBufCodecs.VAR_LONG, Shown::dashReady,
			Shown::new);
	}

	public static final AttachmentType<Shown> SHOWN = AttachmentRegistry.create(JaymosPowers.id("fight_shown"),
		builder -> builder.syncWith(Shown.CODEC, AttachmentSyncPredicate.targetOnly()));

	/**
	 * A dash or the evasive being shown on someone, for everyone: when, and which ({@link #FRONT} and the rest, or
	 * {@link #EVASIVE}). Its clip is played by the client ({@code CoreMotionPal}, {@code tools/gen_fight_motions.py}).
	 */
	public record Dashed(long start, int way) {
		public static final StreamCodec<ByteBuf, Dashed> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, Dashed::start,
			ByteBufCodecs.VAR_INT, Dashed::way, Dashed::new);
	}

	public static final AttachmentType<Dashed> DASHED = AttachmentRegistry.create(JaymosPowers.id("fight_dashed"),
		builder -> builder.syncWith(Dashed.CODEC, AttachmentSyncPredicate.all()));
	/** A dash's ways (as the client sends them), and the evasive's hop back. */
	public static final int FRONT = 0, BACK = 1, LEFT = 2, RIGHT = 3, EVASIVE = 4;
	/**
	 * (Andy's Spirit of Fight pick a8) A heavy dodge's ways are these past a dash's ({@code HEAVY + FRONT} and the rest): a
	 * hammer's or war axe's dash drawn with their heavy dodge clip that way, our distance and frames kept.
	 */
	public static final int HEAVY = 8;
	private static final String[] HEAVY_CLIPS = {"sof_hammer_dodge_forward", "sof_hammer_dodge_backward", "sof_hammer_dodge_left",
		"sof_hammer_dodge_right"};

	/** The clip shown for a dash or the evasive {@code way} ({@link Dashed}), with its namespace. */
	public static String dashId(int way) {
		return way >= HEAVY ? "jaymoskingdoms:" + dashClip(way) : JaymosPowers.MOD_ID + ":" + dashClip(way);
	}

	/** The clip shown for a dash or the evasive {@code way} ({@link Dashed}), its name only ({@link #dashId} has its namespace). */
	public static String dashClip(int way) {
		if (way >= HEAVY) {
			return HEAVY_CLIPS[Math.clamp(way - HEAVY, 0, HEAVY_CLIPS.length - 1)];
		}
		return switch (way) {
			case BACK -> "fight_dash_back";
			case LEFT -> "fight_dash_left";
			case RIGHT -> "fight_dash_right";
			case EVASIVE -> "fight_evasive";
			default -> "fight_dash_front";
		};
	}

	/** How long a {@link Dashed} of this way is shown (ticks). */
	public static int dashShown(int way) {
		// (a heavy dodge is shown over the whole dash as it's drawn)
		return way >= HEAVY ? com.jaymospowers.stamina.Dodge.DASH_TICKS : way == EVASIVE ? EVASIVE_SHOWN : DASH_SHOWN;
	}

	// ---- the client's asks ----

	/**
	 * Client to server: Alt in combat mode that's ours here, {@code way} as {@link #FRONT} and the rest (by the movement keys
	 * held): stunned, the evasive; in the air, the air dash ({@link #dashAsked}).
	 */
	public record Dash(int way) implements CustomPacketPayload {
		public static final Type<Dash> TYPE = new Type<>(JaymosPowers.id("fight_dash"));
		public static final StreamCodec<ByteBuf, Dash> CODEC = ByteBufCodecs.VAR_INT.map(Dash::new, Dash::way);

		@Override
		public Type<Dash> type() {
			return TYPE;
		}
	}

	/**
	 * Client to server: the guard key held for bare hands' block, or let go ({@link BareGuard}). The client says only when
	 * nothing else takes the key (a power's own guard or counter, something in hand that blocks).
	 */
	public record Block(boolean up) implements CustomPacketPayload {
		public static final Type<Block> TYPE = new Type<>(JaymosPowers.id("fight_block"));
		public static final StreamCodec<ByteBuf, Block> CODEC = ByteBufCodecs.BOOL.map(Block::new, Block::up);

		@Override
		public Type<Block> type() {
			return TYPE;
		}
	}

	public static void init() {
		CombatStance.init();
		StandDown.init();
		Tempo.init();
		BareGuard.init();
		// (Hellish Quart picks) a blow this close to landing as its striker falls still lands (combat.Afterblow)
		Afterblow.clock(p -> {
			Swing swing = SWINGS.get(p.getUUID());
			return swing == null || swing.charging ? -1L : swing.landsAt;
		});
		addSets();
		PayloadTypeRegistry.serverboundPlay().register(Held.TYPE, Held.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Held.TYPE, (payload, ctx) -> {
			if (payload.down()) {
				HELD_DOWN.add(ctx.player().getUUID());
			} else {
				HELD_DOWN.remove(ctx.player().getUUID());
			}
		});
		PayloadTypeRegistry.serverboundPlay().register(Launch.TYPE, Launch.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Launch.TYPE, (payload, ctx) -> launchAsked(ctx.player()));
		PayloadTypeRegistry.serverboundPlay().register(Dash.TYPE, Dash.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Dash.TYPE, (payload, ctx) -> dashAsked(ctx.player(), payload.way()));
		PayloadTypeRegistry.serverboundPlay().register(Block.TYPE, Block.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Block.TYPE, (payload, ctx) -> BareGuard.held(ctx.player(), payload.up()));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID id = handler.player.getUUID();
			JUMP_FINISHER.remove(id);
			DASHED_FORWARD.remove(id);
			HELD_DOWN.remove(id);
			LAUNCH_ASKED.remove(id);
			SWINGS.remove(id);
			OWNERS.remove(id);
			STRING_BLOWS.remove(id);
			FINISHING.remove(id);
			STATES.remove(handler.player);
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			STATES.clear();
			STUNNED_MOBS.clear();
		});
		// the held heavies first (before the engine's landing, combat.strings.StringEngine), then the dashes, stuns and meters
		ServerTickEvents.END_SERVER_TICK.addPhaseOrdering(EARLY, Event.DEFAULT_PHASE);
		ServerTickEvents.END_SERVER_TICK.register(EARLY, server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				heldTick(player);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				tick(player);
			}
			mobsTick();
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(Fighting::allowDamage);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (taken > 0.0F) {
				State state = peek(entity);
				if (state != null) {
					state.lastHurt = clashNow(entity);
				}
				if (source.getEntity() instanceof LivingEntity attacker && attacker != entity) {
					State theirs = peek(attacker);
					if (theirs != null) {
						theirs.lastLanded = clashNow(attacker);
					}
				}
			}
		});
		// (the Within) Reason's strings run on our own engine
		com.jaymospowers.combat.strings.StringEngine.init();
		// (abilities in strings: their keys met with the blow, their places, and how each is thrown)
		com.jaymospowers.combat.strings.AbilityLinks.init();
		com.jaymospowers.combat.strings.AbilityPlaces.init();
		com.jaymospowers.combat.strings.AbilityStarts.init();
	}

	/**
	 * Every blow, before it lands: one from a stunned fighter is dropped (its arm stopped), one on a fighter just out of the
	 * evasive misses, and in a fight a fall doesn't hurt ({@link #NO_FALL_HURT}).
	 */
	private static boolean allowDamage(LivingEntity victim, DamageSource source, float amount) {
		long now = clashNow(victim);
		if (source.getEntity() instanceof LivingEntity attacker && attacker != victim) {
			State theirs = peek(attacker);
			if (theirs != null && theirs.stunned(clashNow(attacker))) {
				return false;
			}
			State state = peek(victim);
			if (state != null && now < state.iframesUntil) {
				return false;
			}
		}
		if (source.is(DamageTypeTags.IS_FALL)) {
			State state = peek(victim);
			if (state != null && (now - state.lastHurt < NO_FALL_HURT || now - state.lastLanded < NO_FALL_HURT
				|| now - state.lastAction < NO_FALL_ACTION)) {
				return false;
			}
		}
		return true;
	}

	// ---- held blows and lunges ----

	/**
	 * Andy (2026-11-29): "hold click should have other functionality across the board" and "the held versions should be
	 * unblockables (red) and the lunges yellow". The client says when the attack key goes down and up in combat mode
	 * ({@link Held}); a blow with it still down {@link #HOLD_TICKS} into the swing turns held: its wind-up lengthens by
	 * {@link #HELD_EXTRA} ticks, and as it lands no guard or block stops it and it can't be parried, only dodged
	 * ({@link #beforeHit}). Its red star shows only as it comes out ({@link #release}), not as the charge starts: Andy
	 * (2026-12-02) "the red glint should appear right before the attack comes out ... not at the beginning. so the timings can
	 * get very unpredictable from skilled players". The set decides what else a held blow does ({@code ZFighterCombo#clashHeld}).
	 * A blow thrown out of a forward dash (a lunge) shows a yellow star and goes through a plain block, though a parry in its
	 * window still meets it. The launcher is Shift + attack ({@link Launch}).
	 */
	public record Held(boolean down) implements CustomPacketPayload {
		public static final Type<Held> TYPE = new Type<>(JaymosPowers.id("string_held"));
		public static final StreamCodec<ByteBuf, Held> CODEC = ByteBufCodecs.BOOL.map(Held::new, Held::down);

		@Override
		public Type<Held> type() {
			return TYPE;
		}
	}

	/** Held this long into a swing (ticks), it's a held blow; that blow's wind-up is this much longer. */
	public static final int HOLD_TICKS = 3, HELD_EXTRA = 6;
	/** A heavy wound up this long (ticks: 8 s) goes by itself. */
	public static final int CHARGE_MOST = 160;
	/** A heavy's motion is over this long after its blow (ticks). */
	static final int HOLD_OVER = 15;
	/** A dash and its glide are over this long after it starts (ticks): a heavy carried through it lands then. */
	static final int DASH_STOP = 10;
	/** A dash held on into a roll is heard of by this long after it is (ticks). */
	static final int ROLL_HEARD = 2;
	private static final Set<UUID> HELD_DOWN = new HashSet<>();

	/**
	 * Client to server: Shift and a click came together, in combat mode on the ground (Andy, 2026-12-12: "change the launcher
	 * to a buffered crouch (shift) + attack, like deepwoken does it, so there is an animated unique launcher attack per
	 * weapon or power"; the client keeps the 0.3 s buffer, {@code FightingClient#LAUNCHER_WINDOW}). Sent just before the
	 * click's blow, so the blow started next is the launcher; sent as Shift goes down just after a click, the blow under way
	 * turns into it if it hasn't landed ({@link #launchAsked}).
	 */
	public record Launch() implements CustomPacketPayload {
		public static final Type<Launch> TYPE = new Type<>(JaymosPowers.id("string_launch"));
		public static final StreamCodec<ByteBuf, Launch> CODEC = StreamCodec.unit(new Launch());

		@Override
		public Type<Launch> type() {
			return TYPE;
		}
	}

	/** Whether the blow {@link #ownSwing} is starting now was asked for as the launcher. */
	private static boolean startingLaunch;
	/** When each player last asked for the launcher with no blow to turn (game time): the next blow started soon after is it. */
	private static final Map<UUID, Long> LAUNCH_ASKED = new HashMap<>();
	/** How long an ask waits for its blow to start (ticks): the click comes in right behind it. */
	private static final int LAUNCH_ASK_WAIT = 4;

	/**
	 * Whether {@code player} may throw the launcher just now: on their feet on the ground, able to fight, and its wait since
	 * the last one over ({@code AirCombo#launcherReady}). If not, the blow is a plain one.
	 */
	private static boolean mayLaunch(ServerPlayer player) {
		return player.onGround() && !player.isPassenger() && !player.isSpectator() && !cantFight(player)
			&& com.jaymospowers.mortal.AirCombo.launcherReady(player);
	}

	/** The launcher's ask came in: the blow under way turns into it if it's still on its way in, else the next one is it. */
	private static void launchAsked(ServerPlayer player) {
		if (!mayLaunch(player)) {
			return;
		}
		Swing swing = SWINGS.get(player.getUUID());
		long time = player.level().getGameTime();
		if (swing != null && !swing.launch && !swing.held && !swing.charging && swing.landsAt > time) {
			int toLand = (int)(swing.landsAt - time);
			if (Launchers.ready(player)) {
				// its own motion takes over from the blow's: the set that threw that one stops drawing it first (the Great
				// Ape's pose is the same one his swipe was drawn with)
				Owned owned = OWNERS.remove(player.getUUID());
				if (owned != null) {
					owned.set().cancelled(player);
				}
				Launchers.play(player, toLand);
			}
			launch(player, swing, toLand);
			return;
		}
		LAUNCH_ASKED.put(player.getUUID(), time);
	}

	/** {@code swing} is the launcher: a yellow star till it lands ({@link #beforeHit}); its motion is {@code combat.Launchers}'. */
	private static void launch(ServerPlayer player, Swing swing, int toLand) {
		swing.launch = true;
		LAUNCH_ASKED.remove(player.getUUID());
		AttackTells.tellYellow(player.level(), player, Math.max(1, toLand));
	}

	/** A blow of the string under way: when it started, and whether it's held or a lunge. */
	private static final class Swing {
		final long started;
		final boolean lunge;
		boolean held;
		/** Thrown with Shift (or turned by a Shift just after the click): the launcher ({@link Launch}). */
		boolean launch;
		/** Thrown sprinting: a sprint attack ({@code combat.SprintAttacks}). */
		boolean sprint;
		/** A heavy still wound up (the key not yet let go), since when, and how long after it lands the next blow may go. */
		boolean charging;
		long chargedAt, gap;
		/** The swing's start (game time), its own ticks to the blow, and whether it has been let go (it's not caught again). */
		long start;
		int impact;
		boolean let;
		/** Wound up, a dash carried it along: when (game time; -1 none). It goes as that comes to a stop. */
		long dashedAt = -1L;
		/** That dash was the air dash (it goes by the dash's own clock, not a dodge's). */
		boolean airDash;
		/** A riposte ({@code combat.Tempo}): quicker, and nothing spoils its wind-up. */
		boolean riposte;
		/** Whether the swing has been heard ({@link #swingArm}): it waits on the let-go of a held blow. */
		boolean swung;
		/** The swing's whoosh, kept back till then ({@link #swingSound}), and its volume and pitch. */
		net.minecraft.sounds.@Nullable SoundEvent whoosh;
		float whooshVolume, whooshPitch;
		/** When its blow lands (game time), for an afterblow ({@code combat.Afterblow}). */
		long landsAt = -1L;

		Swing(long started, boolean lunge) {
			this.started = started;
			this.lunge = lunge;
		}
	}

	private static final Map<UUID, Swing> SWINGS = new HashMap<>();
	/** Whether the striker of the blow landing just now was tagged unblockable or unparryable for it (taken off after). */
	private static boolean taggedBlock, taggedParry;

	/** Whether {@code player}'s blow under way is a held one. */
	public static boolean held(ServerPlayer player) {
		Swing swing = SWINGS.get(player.getUUID());
		return swing != null && swing.held;
	}

	/** Whether {@code player} has a heavy under way: wound up and held, or let go and not yet landed (not the launcher). */
	public static boolean heavyUnderWay(ServerPlayer player) {
		Swing swing = SWINGS.get(player.getUUID());
		return swing != null && (swing.charging || swing.held) && !swing.launch;
	}

	/** Whether {@code player}'s blow under way is the launcher ({@link Launch}). */
	public static boolean launching(ServerPlayer player) {
		Swing swing = SWINGS.get(player.getUUID());
		return swing != null && swing.launch;
	}

	/** Whether {@code player}'s blow under way is a sprint attack ({@code combat.SprintAttacks}). */
	public static boolean sprintAttacking(ServerPlayer player) {
		Swing swing = SWINGS.get(player.getUUID());
		return swing != null && swing.sprint;
	}

	/** Whether {@code player}'s blow under way is a lunge (out of a forward dash). */
	public static boolean lunge(ServerPlayer player) {
		Swing swing = SWINGS.get(player.getUUID());
		return swing != null && swing.lunge;
	}

	/** A blow of {@code player}'s has just started (one of our move sets', or the plain one); {@code lunge}, out of a dash. */
	private static void swingStarted(ServerPlayer player, boolean lunge) {
		State state = peek(player);
		if (state == null) {
			return;
		}
		long at = clashNow(player);
		Swing swing = new Swing(at, lunge);
		swing.riposte = riposting;
		SWINGS.put(player.getUUID(), swing);
		int impact = state.impact;
		int duration = Math.max(impact, (int) (state.ready - at));
		// (the whoosh waits for the swing to go: a key still down then holds the blow wound up, and it's heard on the let-go; swingArm)
		Grounded.begin(player, Math.max(1, duration), false);
		if (HELD_DOWN.contains(player.getUUID()) && impact <= HeavyHold.CATCH) {
			// fast weapons/ripostes still give heldTick room to catch a held LMB before firing
			impact = HeavyHold.CATCH + 1;
			state.impact = impact;
		}
		// (committed: no guard from here to its blow)
		Tempo.lockGuard(player, Math.max(1, impact) + 1, true);
		swing.landsAt = player.level().getGameTime() + Math.max(1, impact);
		// (Hellish Quart picks) back held as it starts: a blow at the legs coming in is slipped (combat.Footwork)
		Footwork.swung(player);
		com.jaymospowers.power.darktide.DarktidePower.stir(player);
		// (Hellish Quart picks) the first blow steps the way they hold, a feint step's real cut steps in (combat.StepBlows)
		StepBlows.swung(player, blowNumber(player), lunge);
		// (and the manner fought in steps around, rocks or lurches: combat.Manners)
		Manners.swung(player, blowNumber(player), lunge);
		if (lunge) {
			AttackTells.tellYellow(player.level(), player, Math.max(1, state.impact));
			// (the dash gives way to the dash attack's carry: combat.DashAttack)
			state.dashTicks = 0;
			DashAttack.lunge(player);
		} else if (startingLaunch) {
			launch(player, swing, Math.max(1, state.impact));
		}
	}

	/**
	 * Every tick, per player. Andy (2026-11-30): "heavy attacks should fire when released, and can be held up to 8s", "the hit
	 * should be held, gradually getting to the end of the windup animation, then firing the damage window". A blow with the key
	 * still down {@link HeavyHold#CATCH} ticks in slows where it is; with it down {@link #HOLD_TICKS} in it's a heavy (let go
	 * before that, it goes on as the plain blow it was). It waits wound up until the key is let go or for {@link #CHARGE_MOST},
	 * and the same motion runs on into its blow ({@link #release}). You can walk with it; a stun or a move ends it as it does
	 * any blow. The same day: "you should be able to dash with a heavy held, but it fires as you come to a stop": a dash
	 * carries it along ({@link #airDash}, {@link #dodged}), and one let go during it goes as the dash, or the roll or flip it
	 * goes on into, ends ({@link #stopping}); one still held at the stop waits on for the key. It never goes, and its red star
	 * never shows, while the key is down (bar the {@link #CHARGE_MOST} cap).
	 */
	private static void heldTick(ServerPlayer player) {
		HeavyHold.Hold hold = player.getAttached(HeavyHold.HOLD);
		if (hold != null && (hold.released() >= 0L && player.level().getGameTime() - hold.released() - hold.left() > HOLD_OVER
			|| hold.released() < 0L && !SWINGS.containsKey(player.getUUID()))) {
			// its motion is long over: nothing after it is kept back
			player.removeAttached(HeavyHold.HOLD);
		}
		Swing swing = SWINGS.get(player.getUUID());
		if (swing == null) {
			return;
		}
		State state = peek(player);
		if (state == null || !state.swinging) {
			SWINGS.remove(player.getUUID());
			if (swing.launch) {
				// (a launcher that missed starts the string over too)
				restartString(player);
			}
			if (swing.charging) {
				// cut short: it isn't held any more
				player.removeAttached(HeavyHold.HOLD);
			}
			return;
		}
		long at = clashNow(player);
		long age = at - state.actionStart;
		int impact = state.impact;
		if (age < impact) {
			Tempo.lockGuard(player, (int)(impact - age) + 1, true);
		}
		// (the launcher is a quick blow with its yellow star: the key held on doesn't wind it into a heavy)
		boolean down = HELD_DOWN.contains(player.getUUID()) && !swing.launch;
		if (!swing.charging) {
			if (!swing.let && down && age >= HeavyHold.CATCH && age < impact) {
				swing.charging = true;
				swing.impact = impact;
				swing.start = player.level().getGameTime() - age;
				swing.chargedAt = at;
				swing.gap = Math.max(0L, state.ready - (state.actionStart + impact));
				player.setAttached(HeavyHold.HOLD, new HeavyHold.Hold(swing.start, impact, -1L, 0));
				wait(player, state, at, age, swing);
			} else if (age >= HeavyHold.CATCH) {
				// a plain click: the swing is heard now
				swingArm(player, swing);
			}
			return;
		}
		if (!swing.held && down && age >= HOLD_TICKS) {
			// no star yet: it shows only as the blow comes out (release)
			swing.held = true;
		}
		// It goes only once the key is let go (or at CHARGE_MOST), never on a guess: Andy (2026-12-03) "the red glint should
		// flash after players let go of the button". A dash it's carried through holds it back till the dash comes to
		// its stop, but a key still down past the stop keeps it wound up.
		boolean dashing = swing.dashedAt >= 0L && !stopping(player, state, swing);
		if (!dashing && (!down || at - swing.chargedAt >= CHARGE_MOST)) {
			release(player, state, swing, at, age);
		} else {
			wait(player, state, at, age, swing);
		}
	}

	/**
	 * The held blow goes no nearer to landing this tick, and nothing follows it. The blow's committed step goes on too, so
	 * the view stays as narrow as it went for the blow while it's held (as in Vanilla+, Andy 2026-12-10: "your fov should
	 * stay focused while you have an attack charged"): it widened again once the step ran out under a long hold.
	 */
	private static void wait(ServerPlayer player, State state, long at, long age, Swing swing) {
		state.impact = (int)age + HELD_EXTRA;
		state.ready = at + HELD_EXTRA + swing.gap;
		Grounded.extend(player, HELD_EXTRA + (int)swing.gap);
	}

	/**
	 * The swing is heard, its whoosh and its breath: as a plain blow goes, or as a held one is let go (Andy, 2026-12-11:
	 * holding a heavy "doesn't ... fire on release"). Both used to sound as the key went down, so a heavy seemed to go at once
	 * and its let-go was silent.
	 */
	private static void swingArm(ServerPlayer player, Swing swing) {
		if (swing.swung) {
			return;
		}
		swing.swung = true;
		if (!swing.held) {
			// One breath when the arm actually moves. A heavy already grunts with its red tell.
			var stamina = com.jaymospowers.stamina.Feathers.view(player);
			boolean tired = stamina.exhausted() || stamina.shortOfBreath() || stamina.strain() > 0;
			player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.PLAYER_BREATH,
				SoundSource.PLAYERS, tired ? 0.48F : 0.24F, tired ? 0.78F : 1.55F);
		}
		if (swing.whoosh != null) {
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), swing.whoosh, SoundSource.PLAYERS,
				swing.whooshVolume, swing.whooshPitch);
		}
		FieryCombat.feedback(player, "swing", 1.0F);
	}

	/**
	 * The whoosh of {@code player}'s blow being started: kept for {@link #swingArm} when the blow is one we follow (true);
	 * otherwise the caller plays it as ever (false).
	 */
	public static boolean swingSound(ServerPlayer player, net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
		Swing swing = SWINGS.get(player.getUUID());
		if (swing == null || swing.swung) {
			return false;
		}
		swing.whoosh = sound;
		swing.whooshVolume = volume;
		swing.whooshPitch = pitch;
		return true;
	}

	/**
	 * Whether the dash or dodge {@code swing} was carried through is so near its stop that a heavy let go now lands as it
	 * comes to it: an air dash run out, a dodge not gone on into a roll by then, a roll as it's onto its feet, a flip turned.
	 */
	private static boolean stopping(ServerPlayer player, State state, Swing swing) {
		long time = player.level().getGameTime();
		int lead = HeavyHold.RELEASE;
		com.jaymospowers.stamina.Dodge.Rolling roll = player.getAttached(com.jaymospowers.stamina.Dodge.ROLLING);
		if (swing.airDash || roll == null || roll.start() < swing.dashedAt) {
			return state.dashTicks <= 0 && time - swing.dashedAt >= DASH_STOP - lead;
		}
		int stop = switch (roll.kind()) {
			// (the key held goes on into the roll: that has to have been heard first)
			case com.jaymospowers.stamina.Dodge.DASH -> Math.max(com.jaymospowers.stamina.Dodge.DASH_SPEED.length - lead,
				com.jaymospowers.stamina.Dodge.ROLL_HOLD_TICKS + ROLL_HEARD);
			case com.jaymospowers.stamina.Dodge.ROLL -> com.jaymospowers.stamina.Dodge.ROLL_SPEED.length - lead;
			default -> com.jaymospowers.stamina.Dodge.drawn(roll.kind()) - lead;
		};
		return time - roll.start() >= stop;
	}

	/** {@code player}'s held blow is let go: the same motion runs on from where it waited, into the blow. */
	private static void release(ServerPlayer player, State state, Swing swing, long at, long age) {
		Owned owned = OWNERS.get(player.getUUID());
		swing.charging = false;
		swing.let = true;
		// (a heavy lands as fast as its motion runs from where it waited: a short blow's from near its peak, HeavyHold#release)
		// (Andy, 2026-12-20: "combat feels really bad and unresponsive") a plain click, let go before it turned heavy, lands
		// when it would have had it never been looked at, or the tick after if that's past. It used to run its whole wind-up
		// again from the catch (impact - CATCH), so every click held a tick or two, as clicks are, plus the key's trip to the
		// server, landed that much later than its swing, and the arm stalled on the way.
		int left = swing.held ? HeavyHold.release(swing.impact) : Math.max(1, swing.impact - (int)age);
		player.setAttached(HeavyHold.HOLD, new HeavyHold.Hold(swing.start, swing.impact, player.level().getGameTime(), left));
		state.impact = (int)age + left;
		swing.landsAt = player.level().getGameTime() + left;
		state.ready = at + left + swing.gap;
		swingArm(player, swing);
		Grounded.begin(player, Math.max(1, left + (int)swing.gap), false);
		state.lockUntil = Math.max(state.lockUntil, at + left);
		if (swing.held) {
			// the one red star, just before the blow comes out, held till it lands
			AttackTells.tell(player.level(), player, true, left);
		}
		if (owned != null) {
			// (the set's still, though it was held longer than a blow is its set's)
			OWNERS.put(player.getUUID(), new Owned(owned.set(), player.level().getGameTime()));
			if (swing.held) {
				owned.set().held(player, left);
			}
		}
	}

	/**
	 * From {@code StringEngine}, as {@code player}'s blow lands: a held one goes through every guard, block and parry (it's
	 * tagged {@link Guard#UNBLOCKABLE_TAG} and {@link Guard#UNPARRYABLE_TAG}); a lunge or the launcher goes through a plain
	 * block (tagged unblockable), not a parry in its window ({@link #blocks}). Then the set's own reach (a Verdant's stretch)
	 * lands its blow.
	 */
	public static void beforeHit(ServerPlayer player) {
		stringBlow = player;
		stringLanded = false;
		Swing swing = SWINGS.get(player.getUUID());
		if (swing == null) {
			return;
		}
		// (a blow quicker than the look at the key is heard as it lands)
		swingArm(player, swing);
		if (swing.held || swing.lunge || swing.launch) {
			taggedBlock = player.addTag(Guard.UNBLOCKABLE_TAG);
			taggedParry = swing.held && player.addTag(Guard.UNPARRYABLE_TAG);
		}
		reach(player);
	}

	/** The set that owns {@code player}'s blow reaches out as it lands ({@link ClashMoveSet#reach}). */
	private static void reach(ServerPlayer player) {
		ClashMoveSet owner = owner(player);
		if (owner != null) {
			owner.reach(player);
		}
	}

	/** From {@code StringEngine}, as that blow is done: the tags come off, and the recovery before the next is set. */
	public static void afterHit(ServerPlayer player) {
		if (taggedBlock) {
			player.removeTag(Guard.UNBLOCKABLE_TAG);
		}
		if (taggedParry) {
			player.removeTag(Guard.UNPARRYABLE_TAG);
		}
		taggedBlock = taggedParry = false;
		boolean landed = stringLanded;
		stringBlow = null;
		stringLanded = false;
		recover(player, landed);
	}

	/** Server: the player whose string blow is landing just now, and whether it met anyone. */
	private static @Nullable ServerPlayer stringBlow;
	private static boolean stringLanded;

	/**
	 * {@code player}'s blow has landed ({@code met}: on someone, blocked or not) or missed: the recovery before the next
	 * ({@code combat.Tempo}). After a hit the guard is back a few ticks in; after a miss there's no guard and no dodge for
	 * all of it, and the mobs after them punish it.
	 */
	private static void recover(ServerPlayer player, boolean met) {
		State state = peek(player);
		if (state == null) {
			return;
		}
		boolean heavy = held(player);
		// (Andy's unarmed picks, 2026-12-18) a fist's blow keeps its own quick recovery, and a whiff costs twice that
		int recovery = heavy ? met ? Tempo.HEAVY_RECOVERY_HIT : Tempo.HEAVY_RECOVERY_MISS
			: state.fistRecovery > 0 ? met ? state.fistRecovery : Math.round(state.fistRecovery * com.jaymospowers.boxing.FistPace.MISS)
			: met ? Tempo.RECOVERY_HIT : Tempo.RECOVERY_MISS;
		long at = clashNow(player);
		if (state.ready < at + recovery) {
			state.ready = at + recovery;
		}
		if (state.swinging) {
			Grounded.extend(player, Math.max(1, (int) (state.ready - at)));
		}
		if (met) {
			Tempo.lockGuard(player, Tempo.GUARD_BACK, true);
		} else {
			// (Andy, 2026-12-01: a dash still cancels it, "cancelling windups and recoveries with dashes")
			Tempo.lockGuard(player, recovery, true);
			Tempo.punish(player);
		}
	}

	/** Takes {@code player}'s blow under way off its set, and its held heavy with it (cut short: a dash, a flinch, a feint). */
	private static void dropSwing(ServerPlayer player) {
		ClashMoveSet owner = owner(player);
		SWINGS.remove(player.getUUID());
		player.removeAttached(HeavyHold.HOLD);
		if (owner != null) {
			owner.cancelled(player);
		}
	}

	/**
	 * {@code player} pressed the guard key mid wind-up ({@code combat.Tempo#FEINT_COST}): the swing is drawn back unthrown,
	 * for its feathers, and the guard is free at once (bare hands' block comes up if the key is still held). Too late (its
	 * release), not swinging, or short of feathers: nothing.
	 */
	public static void feint(ServerPlayer player) {
		if (!CombatStance.on(player)) {
			return;
		}
		State state = peek(player);
		if (state == null || !state.swinging) {
			return;
		}
		long at = clashNow(player);
		// (Andy's riposte chains r3) a riposte, once started, can't be feinted
		if (riposting(player, state, at) || RiposteChains.riposting(player)
			|| at - state.actionStart >= state.impact - Tempo.FEINT_LATE || !com.jaymospowers.stamina.Feathers.spend(player, Tempo.FEINT_COST)) {
			return;
		}
		giveWay(player);
		dropSwing(player);
		state.ready = at + Tempo.FEINT_RECOVERY;
		Tempo.freeGuard(player);
		// (Hellish Quart picks) a side-stepping first blow feinted: the next is the feint step's real cut (combat.StepBlows)
		StepBlows.feinted(player);
		// (a trained foe bites on the line it showed: combat.OpenLines)
		OpenLines.feinted(player);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE,
			SoundSource.PLAYERS, 0.5F, 1.3F);
	}

	/** Whether {@code player} is winding up a riposte just now (nothing spoils it). */
	private static boolean riposting(ServerPlayer player, State state, long at) {
		Swing swing = SWINGS.get(player.getUUID());
		return swing != null && swing.riposte && state.swinging && at - state.actionStart < state.impact;
	}

	/**
	 * {@code player} flinches ({@code combat.Tempo}): no attack and no guard for {@code HIT_STOP} ticks (Andy's KingdomCome
	 * pick a4), no dodge for {@code FLINCH_GUARD}. {@code spoiled}: the swing they were winding up is lost.
	 */
	private static void flinch(ServerPlayer player, State state, long at, boolean spoiled) {
		if (state.ready < at + Tempo.HIT_STOP) {
			state.ready = at + Tempo.HIT_STOP;
		}
		Tempo.lockGuard(player, Tempo.HIT_STOP, spoiled);
		Tempo.lockDodge(player, Tempo.FLINCH_GUARD);
		if (spoiled) {
			Grounded.end(player);
			state.cancelAction();
			dropSwing(player);
		}
	}

	/**
	 * {@code player} is dazed ({@code combat.Tempo#daze}): no attack for {@code ticks}, and a swing they were winding up is
	 * lost (a riposte's too: a daze isn't a flinch).
	 */
	public static void daze(ServerPlayer player, int ticks) {
		Grounded.end(player);
		State state = state(player);
		long at = clashNow(player);
		if (state.swinging) {
			giveWay(player);
			state.cancelAction();
			dropSwing(player);
		}
		if (state.ready < at + ticks) {
			state.ready = at + ticks;
		}
	}

	/** {@code player}'s daze is over at once (they parried the riposte that followed being parried: {@code RiposteChains}). */
	public static void undaze(ServerPlayer player) {
		State state = peek(player);
		long at = clashNow(player);
		if (state != null && !state.swinging && state.ready > at) {
			state.ready = at;
		}
	}

	/**
	 * Whether {@code player} is winding up a blow of the string just now (server): its blow still to land, or a heavy still
	 * held ({@code combat.Bash}: a charged bash caught there knocks them down).
	 */
	public static boolean windingUp(ServerPlayer player) {
		Swing swing = SWINGS.get(player.getUUID());
		if (swing != null && swing.charging) {
			return true;
		}
		State state = peek(player);
		return state != null && state.swinging && clashNow(player) - state.actionStart < state.impact;
	}

	/** Whether a blow of {@code player}'s string is under way just now (server), its wind-up or its swing. */
	public static boolean swinging(ServerPlayer player) {
		State state = peek(player);
		return state != null && state.swinging;
	}

	/** Whether {@code player} holds bare hands' block up just now (server; {@link BareGuard}). */
	public static boolean blocking(ServerPlayer player) {
		return BareGuard.up(player);
	}

	/**
	 * Whether {@code defender}'s bare hands' block meets {@code striker}'s blow of the string landing now: up, facing it, and
	 * the blow not one that goes through a block (a heavy goes through everything; a lunge or the launcher only a parry
	 * in its window stops, {@link #beforeHit}).
	 */
	public static boolean blocks(ServerPlayer defender, LivingEntity striker) {
		if (!BareGuard.up(defender) || !BareGuard.ahead(defender, striker)) {
			return false;
		}
		if (!striker.entityTags().contains(Guard.UNBLOCKABLE_TAG)) {
			return true;
		}
		return !striker.entityTags().contains(Guard.UNPARRYABLE_TAG) && BareGuard.parryWindow(defender);
	}

	/** Bare hands' block, if {@code player} has it up, is knocked down ({@code combat.Bash}'s kick). True if it was up. */
	public static boolean breakBlock(ServerPlayer player) {
		return BareGuard.knockDown(player);
	}

	/**
	 * {@code player} is stunned {@code ticks} ({@code combat.Bash}: a shove, bash or kick caught their attack): a swing they
	 * were winding up is lost, no blow for that long, and in combat mode the stun itself (the evasive still breaks it).
	 */
	public static void stun(ServerPlayer player, int ticks) {
		daze(player, ticks);
		if (CombatStance.on(player)) {
			clashStun(player, ticks);
		}
	}

	/**
	 * A mob's blow landed on {@code player} (not blocked; {@code combat.Tempo}). A riposte's wind-up goes on; a blow in its
	 * release trades (both land, neither is spoiled); otherwise they flinch, and a swing they were winding up is spoiled.
	 */
	public static void struck(ServerPlayer player) {
		if (landingOn(player) || !CombatStance.on(player)) {
			return;
		}
		State state = state(player);
		long at = clashNow(player);
		boolean swinging = state.swinging;
		if (swinging) {
			if (riposting(player, state, at)) {
				return;
			}
			if (at - state.actionStart >= state.impact - 1) {
				// its release: a trade
				return;
			}
			if (HyperArmor.absorbs(player, state.actionStart)) {
				// (Andy, 2026-12-08) their armour carries them through it: the swing goes on
				return;
			}
		}
		clashStun(player, Tempo.FLINCH_GUARD);
		flinch(player, state, at, swinging);
	}

	// ---- the blow landing: poise, and how loud it is ----

	/**
	 * Andy (2026-11-29): "tame the hit sounds and reactions. they are quite loud and dont scale with impact". A blow of the
	 * string is heard at {@link #HIT_VOLUME}, less again for a lighter blow (down to {@link #HIT_LEAST} of it for one that
	 * does little, all of it at {@link #HIT_FULL_DAMAGE} and over), a touch higher as it's lighter. Only a heavy (held) blow
	 * has the heavy thud.
	 */
	public static final float HIT_VOLUME = 0.5F, HIT_LEAST = 0.3F, HIT_FULL_DAMAGE = 8.0F, HIT_LIGHT_PITCH = 0.2F;

	/** The blow landing just now: by whom, on whom, and whether heavy. */
	private static @Nullable LivingEntity hitBy, hitOn;
	private static boolean hitHeavy;
	/** How that foe was moving before the blow (kept till the next one lands, for {@link #landed}). */
	private static Vec3 hitMoving = Vec3.ZERO;

	/**
	 * Andy (2026-11-30): "they should get invulnerability from knockback for 5s after a knockback". Thrown back by a heavy
	 * blow, nothing knocks them back again for this long (ticks): no heavy, no blow of a string, no plain knockback
	 * ({@code KnockApartMixin}). The launcher still lifts them.
	 */
	public static final int STEADY_TICKS = 100;
	/** Server: until when (game time) each foe thrown back can't be knocked back again. */
	private static final Map<LivingEntity, Long> STEADY = new WeakHashMap<>();

	/** Whether {@code target} was thrown back so lately that nothing knocks it back ({@link #STEADY_TICKS}). */
	public static boolean steady(LivingEntity target) {
		if (STEADY.isEmpty()) {
			return false;
		}
		Long until = STEADY.get(target);
		return until != null && target.level().getGameTime() < until;
	}

	/**
	 * From {@code combat.strings.StringEngine}, as a blow of {@code player}'s string lands on {@code target} for
	 * {@code damage}: the poise, the flinch, the sounds, the floor and the Killing Cleave go by it. {@link #hitDone} after.
	 */
	public static void hittingOurs(ServerPlayer player, LivingEntity target, float damage) {
		if (player == stringBlow && target != player) {
			stringLanded = true;
		}
		hitBy = player;
		hitOn = target;
		hitMoving = target.getDeltaMovement();
		hitHeavy = held(player);
		if (target != player && hitHeavy && !launching(player)) {
			// a player's heavy (not the launcher): Kitchen's big-hit floor leaves it to landed, and whether it floors the foe
			// is seen now, before it lands and spoils the foe's own wind-up (combat.HeavyBlows)
			if (target instanceof Mob mob) {
				com.jaymospowers.power.web.KitchenCompat.heavyBlow(mob);
			}
			if (HeavyBlows.floors(target)) {
				FLOORS.put(target, target.level().getGameTime());
			} else {
				FLOORS.remove(target);
			}
			// the Killing Cleave (Kingdoms' perk): if this blow kills, it carries straight on into an execution
			com.jaymospowers.core.finisher.KillingCleave.striking(player, target);
		}
	}

	/** Server: the foes a player's heavy landing this tick (game time) floors ({@code combat.HeavyBlows#floors}). */
	private static final Map<LivingEntity, Long> FLOORS = new WeakHashMap<>();

	/** Whether the heavy landing now on {@code target} floors it ({@link #FLOORS}); asked once, as it lands. */
	private static boolean floors(LivingEntity target) {
		Long at = FLOORS.remove(target);
		return at != null && at == target.level().getGameTime();
	}

	/** As the blow landing now is done. */
	public static void hitDone() {
		hitBy = hitOn = null;
	}

	/**
	 * The blow landing now would stun {@code entity} for {@code ticks}; the ticks it gets, or -1 for none ({@code
	 * combat.Tempo}): a light blow of a player's string flinches a player only {@code FLINCH_GUARD} ticks (and no attack for
	 * longer), never one winding up a riposte; a mob's poise takes the blow ({@link ClashPoise}), twitches
	 * ({@link com.jaymospowers.core.HitReactions#twitch}) and swings back, and the blow that breaks it flinches it
	 * {@code MOB_FLINCH} ticks and spoils its wind-up. Heavies stagger for all of it.
	 */
	public static int stunTicks(LivingEntity entity, int ticks) {
		if (entity != hitOn || hitBy == null) {
			return ticks;
		}
		boolean light = hitBy == stringBlow && !hitHeavy;
		if (entity instanceof ServerPlayer victim) {
			State state = state(victim);
			long at = clashNow(victim);
			if (riposting(victim, state, at)) {
				return -1;
			}
			if (state.swinging && at - state.actionStart < state.impact - 1 && HyperArmor.absorbs(victim, hitBy, state.actionStart)) {
				// (Andy, 2026-12-08) winding up in armour heavy enough to carry them through it: no flinch, no stun,
				// only the twitch that shows the blow landed (Andy, 2026-12-11)
				com.jaymospowers.core.HitReactions.twitch(victim, hitBy);
				return -1;
			}
			flinch(victim, state, at, state.swinging);
			return light ? Tempo.FLINCH_GUARD : ticks;
		}
		if (!ClashPoise.absorbs(entity, hitBy, hitHeavy)) {
			if (entity instanceof Mob mob) {
				Tempo.spoil(mob);
			}
			return light ? Tempo.MOB_FLINCH : ticks;
		}
		if (entity instanceof Mob mob) {
			Tempo.answer(mob, hitBy);
		}
		// its poise took it: no stagger and its swing goes on, but it twitches, so the blow reads as landed (Andy, 2026-12-11:
		// "theres no hit feedback on a poise hit so the player thinks thayre doing no damage")
		com.jaymospowers.core.HitReactions.twitch(entity, hitBy);
		return -1;
	}

	/** Whether a blow of the string is landing on {@code entity} right now (its poise answers for the flinch). */
	public static boolean landingOn(LivingEntity entity) {
		return entity == hitOn;
	}

	/** A plain blow's hit-stop (ticks). */
	public static final int LIGHT_STOP = 2;

	/** The damage for {@code player}'s blow {@code variant} on {@code target}, as our move sets change it. */
	private static float damage(ServerPlayer player, LivingEntity target, int variant, float damage) {
		ClashMoveSet owner = owner(player);
		// (the Within: what the foe was doing as the blow came, for a stopping move's, combat.moves.MoveEffects)
		com.jaymospowers.combat.moves.MoveEffects.aimed(player, target);
		float dealt = owner == null ? damage : owner.damage(player, target, variant, damage, held(player));
		// (a sprint attack lands a quarter harder, combat.SprintAttacks)
		dealt = sprintAttacking(player) ? dealt * SprintAttacks.HARDER : dealt;
		// (and so does a blow on the line the foe's guard leaves open, combat.OpenLines)
		return OpenLines.damage(player, target, dealt);
	}

	/**
	 * Andy (2026-11-28): "there should also be ways to cancel your string into combos using moves". {@code player}'s
	 * string, if one is under way, gives way at once (its swing stops, nothing buffered follows), so a move made now
	 * plays clean: any power key, a combat art, the air combo's launcher, pull-up and enemy step.
	 */
	public static void giveWay(ServerPlayer player) {
		if (com.jaymospowers.combat.strings.AbilityStarts.starting()) {
			// (abilities in strings) the ability is this place's blow: the string goes on
			return;
		}
		Grounded.end(player);
		State state = peek(player);
		if (state != null && state.swinging) {
			state.cancelAction();
			state.lockUntil = Math.min(state.lockUntil, clashNow(player));
		}
		com.jaymospowers.combat.strings.StringEngine.dropBuffered(player);
		// a swing cut short takes its star, and the cue of whoever it was coming at, with it (Crowd-Fights-Plan step 4)
		AttackTells.cancel(player);
	}

	/** From {@code StringEngine}: a blow of {@code player}'s is being started. */
	public static void starting(ServerPlayer player) {
		starting = player;
	}

	/**
	 * Andy (2026-11-29): "When z fighters enter a mode they get an extra attack per string. So super 1 is 5 hits then
	 * finisher, super 2 is 6 etc". Where the string stands ({@code index}, 0 to 3, 3 its fourth blow) for the blow being
	 * started on {@link #starting}. While the string is shorter than {@link #FOURTH} + 1 + the extra blows {@code player}
	 * has ({@code ZFighterCombo#clashExtraBlows}: a Z Fighter's mode, one a tier), its fourth is held back and thrown as one
	 * more light blow (its place stays at the fourth, so the next blow is asked again), and the finisher ends the longer
	 * string. A pause or a cut string starts the count again.
	 */
	public static int comboIndex(int index) {
		ServerPlayer player = starting;
		if (player == null) {
			return index;
		}
		UUID id = player.getUUID();
		int blows = index == 0 ? 1 : STRING_BLOWS.getOrDefault(id, index) + 1;
		STRING_BLOWS.put(id, blows);
		if (index == FOURTH && blows <= FOURTH + com.jaymospowers.power.zfighter.ZFighterCombo.clashExtraBlows(player)) {
			return FOURTH - 1;
		}
		return index;
	}

	/** Server: when each player last started the finisher (the fourth blow) of a string, until their next blow starts. */
	private static final Map<UUID, Long> FINISHING = new HashMap<>();

	/** Whether the blow {@code player} is throwing or landing just now is the finisher of a string (server). */
	public static boolean finishing(ServerPlayer player) {
		Long at = FINISHING.get(player.getUUID());
		return at != null && player.level().getGameTime() - at <= OWNED_TICKS;
	}

	/** Which blow of the string {@code player}'s is, counting from 1 (server; the blow being started, as a set is asked for it). */
	public static int blowNumber(ServerPlayer player) {
		return STRING_BLOWS.getOrDefault(player.getUUID(), 0);
	}

	/** Server: how many blows each player's string under way has thrown, this one included ({@link #comboIndex}). */
	private static final Map<UUID, Integer> STRING_BLOWS = new HashMap<>();

	/**
	 * The variant picked for the blow being started, and the one it gets. The uppercut and downslam of the old air game are a
	 * plain fourth blow (Andy: "i like everything about except the air combos"); the uppercut's jump is remembered for the
	 * move sets ({@link ClashMoveSet.Blow#jump}).
	 */
	public static int variant(int variant) {
		if (variant == UPPERCUT && starting != null) {
			JUMP_FINISHER.put(starting.getUUID(), starting.level().getGameTime());
		}
		startingVariant = variant == UPPERCUT || variant == DOWNSLAM ? FOURTH : variant;
		return startingVariant;
	}

	/** Whether the blow being started now is a riposte ({@link #swingRate}), for {@link #swingStarted}. */
	private static boolean riposting;

	/**
	 * The rate the motion of the blow being started on {@code player} plays at. A riposte ({@code combat.Tempo#takeRiposte})
	 * lands in {@code Tempo.RIPOSTE_WINDUP} ticks, its motion played that much quicker.
	 */
	public static float swingRate(ServerPlayer player, float rate) {
		riposting = false;
		if (!Tempo.takeRiposte(player)) {
			return gripRate(player, rate);
		}
		State state = state(player);
		riposting = true;
		int impact = state.impact;
		if (impact <= Tempo.RIPOSTE_WINDUP) {
			RiposteChains.playerStarted(player, impact);
			return rate;
		}
		state.impact = Tempo.RIPOSTE_WINDUP;
		// (Andy's riposte chains r2/r3) a true blow: it glints like any, and its line is fixed as it starts
		RiposteChains.playerStarted(player, Tempo.RIPOSTE_WINDUP);
		return rate * impact / Tempo.RIPOSTE_WINDUP;
	}

	/**
	 * A blow {@code player} starts in the other grip ({@code combat.Grip#pace}): its wind-up takes that much longer (two
	 * hands on a one-hander) or shorter (one hand on a great weapon), and its motion plays to match.
	 */
	private static float gripRate(ServerPlayer player, float rate) {
		float pace = Grip.pace(player);
		if (pace == 1.0F) {
			return rate;
		}
		State state = state(player);
		int impact = state.impact;
		int paced = Math.max(1, Math.round(impact * pace));
		if (impact <= 0 || paced == impact) {
			return rate;
		}
		state.impact = paced;
		return rate * impact / paced;
	}

	/**
	 * The motion for the blow being started on {@code player}: our move sets are asked in order ({@link #SETS}), the first to
	 * take it owning the blow, and the last of them throws any blow at all ({@link #PLAIN}), so this is true whenever a
	 * motion was played for it.
	 */
	public static boolean ownSwing(ServerPlayer player, float rate) {
		UUID id = player.getUUID();
		Long asked = LAUNCH_ASKED.remove(id);
		startingLaunch = asked != null && player.level().getGameTime() - asked <= LAUNCH_ASK_WAIT && mayLaunch(player);
		SWINGS.remove(id);
		OWNERS.remove(id);
		// (a blow out of a dash cuts the dash's motion)
		player.removeAttached(DASHED);
		// (the Within: whichever set throws this blow says which move it is, combat.moves.MoveData)
		com.jaymospowers.combat.moves.MoveData.clear(player);
		if (BetterCombatWeapons.LOADED) {
			// (the swing it's drawn with says the blow's path, strings.SwingPath: none yet for this one)
			BetterCombatClash.forget(player);
		}
		player.removeAttached(HeavyHold.HOLD);
		Long jumped = JUMP_FINISHER.get(id);
		boolean fourth = startingVariant >= FOURTH;
		if (fourth) {
			FINISHING.put(id, player.level().getGameTime());
		} else {
			FINISHING.remove(id);
		}
		if (startingLaunch && Launchers.play(player, impact(player))) {
			// the launcher's own motion for what's in hand, in place of the string's (combat.Launchers); it's no finisher
			FINISHING.remove(id);
			swingStarted(player, false);
			return true;
		}
		if (SprintAttacks.starting() && SprintAttacks.play(player, impact(player))) {
			// a sprint attack's own motion for what's in hand (combat.SprintAttacks): it opens the string, the run carrying it
			FINISHING.remove(id);
			swingStarted(player, false);
			Swing swing = SWINGS.get(id);
			if (swing != null) {
				swing.sprint = true;
			}
			SprintAttacks.started(player);
			return true;
		}
		ClashMoveSet.Blow blow = new ClashMoveSet.Blow(fourth, fourth && jumped != null && jumped == player.level().getGameTime(),
			rate, recentForwardDash(player), impact(player));
		for (ClashMoveSet set : SETS) {
			int thrown;
			try {
				thrown = set.swing(player, blow);
			} catch (RuntimeException e) {
				JaymosPowers.LOGGER.warn("A move set couldn't throw a blow of the string", e);
				continue;
			}
			if (thrown != NOT_OURS) {
				OWNERS.put(id, new Owned(set, player.level().getGameTime()));
				swingStarted(player, thrown == LUNGE);
				return true;
			}
		}
		swingStarted(player, false);
		return false;
	}

	/**
	 * Our move sets in the string, in the order they're asked (the first to take a blow throws it): what a player has become
	 * or turned on just now (the Great Ape, Overclock, Webbed Fists) before what they hold (fist gear, a bare hand, a katana,
	 * a blade, any other weapon Better Combat knows), and last the plain blows, which take anything ({@link #PLAIN}).
	 */
	private static final java.util.List<ClashMoveSet> SETS = new java.util.ArrayList<>();
	/** Server: the set that threw each player's blow under way. */
	private static final Map<UUID, Owned> OWNERS = new HashMap<>();

	/** A set's blow: which set, and when it started (game time). */
	private record Owned(ClashMoveSet set, long at) {
	}

	/** A blow is its set's for this long after it starts (ticks): past it, the string is over (its own reset, and then some). */
	static final int OWNED_TICKS = 2 * STRING_TICKS;

	/** The set that threw {@code player}'s blow under way, or null (none, or that blow is long over). */
	private static @Nullable ClashMoveSet owner(Player player) {
		Owned owned = OWNERS.get(player.getUUID());
		return owned == null || player.level().getGameTime() - owned.at() - HeavyHold.delay(player, owned.at(), 0.0F) > OWNED_TICKS ? null : owned.set();
	}

	/** Our move sets, in the order they're asked ({@link #SETS}). */
	private static void addSets() {
		// (abilities in strings) an ability, or a whole string's move, set in the blow's place goes first
		addSet(com.jaymospowers.combat.strings.AbilityPlaces.SET);
		// (Andy's tail fighting picks) a tail move placed in a string is thrown whatever the hands hold
		addSet(com.jaymospowers.combat.tail.TailClash.SET);
		addSet(com.jaymospowers.power.zfighter.ApeClash.SET);
		// (a blood's own move is one blow of any bare-handed string, whatever power the rest of it comes from)
		addSet(BloodClash.SET);
		addSet(com.jaymospowers.power.chrono.ChronoClash.SET);
		addSet(com.jaymospowers.power.web.WebClash.SET);
		// (spring blades out of an empty hand's arm before that hand's fists)
		addSet(com.jaymospowers.implant.SpringBlades.SET);
		addSet(com.jaymospowers.boxing.BoxingClash.SET);
		addSet(com.jaymospowers.power.zfighter.ZFighterCombo.CLASH_SET);
		addSet(KatanaForms.CLASH_SET);
		addSet(com.jaymospowers.power.zfighter.ZFighterSwordTechnique.CLASH_SET);
		// (the empty bayonet musket, which Better Combat doesn't know)
		if (com.jaymospowers.armory.TaczGuns.LOADED) {
			addSet(com.jaymospowers.armory.BayonetClash.SET);
		}
		// (Andy's bow picks) a bow's string: shots, the limb jab and the kick (combat.BowSet; Better Combat doesn't know bows)
		addSet(BowSet.SET);
		if (BetterCombatWeapons.LOADED) {
			BetterCombatClash.init();
			addSet(BetterCombatClash.SET);
		}
		addSet(PLAIN);
	}

	/**
	 * The plain blows, for whatever no other set throws: anything in hand (Fiery Combat's sword swings, as Vanilla+ throws
	 * them), round and round the string. Andy's pick (2026-12-16): "use Vanilla+'s motions". Drawn by Better Combat's player
	 * ({@link BetterCombatClash#launcher}); without it, the arm's own swing. Bare fists aren't here: they box
	 * ({@code boxing.BoxingClash}, plain punches without a style) since Fiery's spinning gauntlet clips came out (Andy,
	 * 2026-12-18: "remove whatever disjointed animations there are"); bare hands that don't box (a Z Fighter's, when his
	 * own set passes) get the arm's own swing.
	 */
	private static final ClashMoveSet PLAIN = new ClashMoveSet() {
		@Override
		public int swing(ServerPlayer player, Blow blow) {
			if (player.getMainHandItem().isEmpty()) {
				player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				return blow.outOfDash() && player.onGround() ? LUNGE : THROWN;
			}
			// (steered by a movement key, combat.strings.Steer: the light clip of the key's place)
			int keyed = blow.fourth() ? -1 : com.jaymospowers.combat.strings.StringEngine.steeredPlace(player);
			int at = blow.fourth() ? PLAIN_SWORD.length - 1 : Math.floorMod(keyed >= 0 ? keyed : blowNumber(player) - 1, PLAIN_SWORD.length - 1);
			if (!BetterCombatClash.launcher(player, JaymosPowers.MOD_ID + ":" + PLAIN_SWORD[at], Math.max(1, blow.impact()),
				PLAIN_SWORD_PEAKS[at] / PLAIN_SWORD_LENGTHS[at], -1.0)) {
				player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			}
			return blow.outOfDash() && player.onGround() ? LUNGE : THROWN;
		}
	};
	/** The plain blows' clips (Fiery Combat's, ported with permission: licenses/fiery-combat), each one's peak and length (ticks). */
	private static final String[] PLAIN_SWORD = {"fiery_sword_attack_1", "fiery_sword_attack_2", "fiery_sword_attack_3"};
	private static final int[] PLAIN_SWORD_PEAKS = {9, 7, 7};
	private static final float[] PLAIN_SWORD_LENGTHS = {25.83F, 25.83F, 25.83F};

	/** Adds a move set to the string, asked after those added before it ({@link #SETS}). */
	public static void addSet(ClashMoveSet set) {
		SETS.add(Math.max(0, SETS.indexOf(PLAIN) < 0 ? SETS.size() : SETS.indexOf(PLAIN)), set);
	}

	/** Whether {@code set} threw {@code player}'s blow under way (server). */
	public static boolean ownedBy(Player player, ClashMoveSet set) {
		return owner(player) == set;
	}

	/** Ticks until the blow being started on {@code player} lands, or {@link #FALLBACK_IMPACT} if it has none set. */
	private static int impact(ServerPlayer player) {
		State state = peek(player);
		int impact = state == null ? 0 : state.impact;
		return impact > 0 ? impact : FALLBACK_IMPACT;
	}

	/** A blow's wind-up when none is set (ticks). */
	static final int FALLBACK_IMPACT = 5;

	/** What a move set did with a blow of the string: not its, thrown as one of its moves, or thrown as its lunge. */
	public static final int NOT_OURS = 0, THROWN = 1, LUNGE = 2;

	/** Whether {@code player} dashed forward a moment ago ({@link #DASH_BLOW_TICKS}), leaving it to be asked by the blow after it. */
	public static boolean dashedForward(ServerPlayer player) {
		Long at = DASHED_FORWARD.get(player.getUUID());
		return at != null && player.level().getGameTime() - at <= DASH_BLOW_TICKS || DashAttack.chained(player);
	}

	/** Whether {@code player} dashed forward a moment ago ({@link #DASH_BLOW_TICKS}); asked once, the blow after it. */
	private static boolean recentForwardDash(ServerPlayer player) {
		Long at = DASHED_FORWARD.remove(player.getUUID());
		// (Hellish Quart picks) or a blow straight out of a dodge back: the leap-back thrust (combat.Footwork)
		return at != null && player.level().getGameTime() - at <= DASH_BLOW_TICKS || DashAttack.chained(player)
			|| Footwork.backThrust(player);
	}

	// ---- dashes and the evasive ----

	/**
	 * Alt in combat mode, as the client sends it ({@link Dash}): in a Time Flow stun, its escape; stunned, the evasive (and
	 * its vent, {@code combat.Vent}); in the air, the air dash. On the ground the dash is our own dodge ({@link #dodged}).
	 */
	private static void dashAsked(ServerPlayer player, int way) {
		if (!player.isAlive() || player.isSpectator() || !CombatStance.on(player)) {
			return;
		}
		if (com.jaymospowers.power.chrono.ChronoFlow.stunned(player)) {
			com.jaymospowers.power.chrono.ChronoFlow.escape(player);
			return;
		}
		State state = state(player);
		long now = clashNow(player);
		if (state.stunned(now)) {
			if (evasiveFull(player)) {
				// (it vents too: everyone near is thrown off you, combat.Vent)
				Vent.soon(player);
				evasive(player);
			}
			return;
		}
		if (!player.onGround() && !player.isInWater() && !player.getAbilities().flying) {
			airDash(player, state, way, now);
		}
	}

	/**
	 * The air dash, once a jump (Andy's pick, 2026-12-16: "keep one air dash per jump"): {@link #AIR_DASH_TICKS} ticks at
	 * {@link #AIR_DASH_SPEED} the way the keys say, no lower than the fall it cuts. A swing under way ends (the string keeps
	 * its place, a heavy wound up is carried), and the wait before the next blow is gone, so the air combo goes on from it
	 * (Andy, 2026-11-29: "they can enemy step or air dash cancel and continue comboing from there").
	 */
	private static void airDash(ServerPlayer player, State state, int way, long now) {
		if (state.airDashed || cantFight(player) || Tempo.dodgeLocked(player) || now < state.lockUntil) {
			return;
		}
		// (inside a string, or your own air combo, the dash is ready again sooner)
		dashInString = now - state.lastBlow <= STRING_TICKS || com.jaymospowers.mortal.AirCombo.inCombo(player);
		if (dashInString && state.dashReady > now) {
			state.dashReady = Math.min(state.dashReady, state.dashReady - DASH_COOLDOWN + STRING_DASH_COOLDOWN);
		}
		if (now < state.dashReady) {
			return;
		}
		Swing swing = SWINGS.get(player.getUUID());
		if (swing != null && swing.charging && swing.held && state.swinging) {
			// a heavy still wound up goes along, and goes as the dash comes to a stop
			swing.dashedAt = player.level().getGameTime();
			swing.airDash = true;
		} else {
			cutSwing(player, state);
			if (way == FRONT) {
				DASHED_FORWARD.put(player.getUUID(), player.level().getGameTime());
			}
		}
		Vec3 forward = Vec3.directionFromRotation(0.0F, player.getYRot());
		Vec3 along = switch (way) {
			case BACK -> forward.reverse();
			case LEFT -> new Vec3(forward.z, 0.0, -forward.x);
			case RIGHT -> new Vec3(-forward.z, 0.0, forward.x);
			default -> forward;
		};
		state.dashVec = along.scale(AIR_DASH_SPEED);
		state.dashTicks = AIR_DASH_TICKS;
		state.dashReady = now + (dashInString ? STRING_DASH_COOLDOWN : DASH_COOLDOWN);
		state.lockUntil = Math.max(state.lockUntil, now + DASH_LOCK);
		state.airDashed = true;
		state.lastAction = now;
		if (state.ready > now) {
			state.ready = now;
		}
		Vec3 v = player.getDeltaMovement();
		player.setDeltaMovement(state.dashVec.x, Math.min(v.y, 0.05), state.dashVec.z);
		player.syncVelocity = true;
		ServerLevel level = player.level();
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PHANTOM_FLAP, SoundSource.PLAYERS, 0.7F, 1.6F);
		level.sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 0.3, player.getZ(), 6, 0.2, 0.1, 0.2, 0.02);
		player.setAttached(DASHED, new Dashed(player.level().getGameTime(), Mth.clamp(way, FRONT, RIGHT)));
		com.jaymospowers.mortal.AirCombo.airDash(player);
	}

	/**
	 * A swing of {@code player}'s under way ends for a dash, a dodge or the evasive: nothing buffered follows, the string
	 * keeps its place, the body is free (a blow still being drawn would set the limbs over a leaning body).
	 */
	private static void cutSwing(ServerPlayer player, State state) {
		if (state.swinging) {
			giveWay(player);
			state.cancelAction();
		}
		Tempo.freeGuard(player);
		dropSwing(player);
	}

	/** Whether there's an evasive meter to break a stun by (there always is now). */
	public static boolean hasEvasive() {
		return true;
	}

	/** A blow landed on {@code player}: their evasive meter fills ({@link #EVASIVE_PER_HIT}). */
	public static void fillEvasive(ServerPlayer player) {
		State state = state(player);
		state.evasive = Math.min(EVASIVE_FULL, state.evasive + EVASIVE_PER_HIT);
	}

	/**
	 * {@code player}'s evasive goes, whatever holds them, if its meter is full (it's spent): out of the stun, untouchable for
	 * {@link #EVASIVE_IFRAMES} ticks, hopping back and up. False (and nothing done) if it isn't full.
	 */
	public static boolean evasive(ServerPlayer player) {
		State state = state(player);
		if (state.evasive < EVASIVE_FULL) {
			return false;
		}
		long now = clashNow(player);
		state.evasive = 0.0F;
		state.stunUntil = now;
		state.iframesUntil = now + EVASIVE_IFRAMES;
		cutSwing(player, state);
		state.lockUntil = Math.max(state.lockUntil, now + EVASIVE_LOCK);
		state.dashTicks = 0;
		state.lastAction = now;
		Vec3 back = Vec3.directionFromRotation(0.0F, player.getYRot()).reverse().scale(EVASIVE_BACK);
		player.setDeltaMovement(back.x, EVASIVE_UP, back.z);
		player.syncVelocity = true;
		ServerLevel level = player.level();
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.8F, 1.6F);
		level.sendParticles(ParticleTypes.POOF, player.getX(), player.getY() + 0.8, player.getZ(), 16, 0.3, 0.4, 0.3, 0.03);
		player.setAttached(DASHED, new Dashed(player.level().getGameTime(), EVASIVE));
		return true;
	}

	/** Whether {@code player}'s evasive meter is full (server). */
	public static boolean evasiveFull(ServerPlayer player) {
		State state = peek(player);
		return state != null && state.evasive >= EVASIVE_FULL;
	}

	/** Empties {@code player}'s full evasive meter for a vent of ours ({@code combat.Vent}); false (nothing spent) if it isn't full. */
	public static boolean spendEvasive(ServerPlayer player) {
		State state = peek(player);
		if (state == null || state.evasive < EVASIVE_FULL) {
			return false;
		}
		state.evasive = 0.0F;
		return true;
	}

	/** The dash's cooldown just worked out (ticks): shorter inside a string. */
	public static int dashCooldown() {
		return dashInString ? STRING_DASH_COOLDOWN : DASH_COOLDOWN;
	}

	/** Whether {@code player} is stunned (server): the way out of that is the evasive. */
	public static boolean clashStunned(ServerPlayer player) {
		State state = peek(player);
		return state != null && state.stunned(clashNow(player));
	}

	/**
	 * {@code player} dodges on the ground (our own dodge is combat mode's dash there): a swing of theirs under way ends, the
	 * string keeping its place, and there's no wait before the next blow. {@code forward}: the blow after it is a lunge.
	 */
	public static void dodged(ServerPlayer player, boolean forward) {
		State state = state(player);
		Swing swing = SWINGS.get(player.getUUID());
		if (swing != null && swing.charging && swing.held && state.swinging) {
			// a heavy held goes along, and goes as the dodge comes to a stop
			swing.dashedAt = player.level().getGameTime();
			swing.airDash = false;
			return;
		}
		long at = clashNow(player);
		cutSwing(player, state);
		if (state.ready > at) {
			state.ready = at;
		}
		state.lastAction = at;
		if (forward) {
			DASHED_FORWARD.put(player.getUUID(), player.level().getGameTime());
		}
	}

	/**
	 * {@code player}'s forward dash on the ground in combat mode (our own dodge, {@code Dodge#LOOK_CLASH}) shows the fight's
	 * forward dash motion for everyone ({@code fight_dash_front}); with a hammer or a war axe in hand, any dash going
	 * {@code dir} shows their heavy dodge that way (Andy's a8, {@link #HEAVY}). Always true: it can always be shown.
	 */
	public static boolean clashDash(ServerPlayer player, net.minecraft.world.phys.Vec3 dir) {
		int way = FRONT;
		if (HammerSet.heavyDodge(player)) {
			net.minecraft.world.phys.Vec3 facing = net.minecraft.world.phys.Vec3.directionFromRotation(0.0F, player.getYRot());
			// (the right of where they face: forward turned a quarter clockwise seen from above)
			double along = dir.x * facing.x + dir.z * facing.z, right = -dir.x * facing.z + dir.z * facing.x;
			way = HEAVY + (Math.abs(along) >= Math.abs(right) ? along >= 0.0 ? FRONT : BACK : right >= 0.0 ? RIGHT : LEFT);
		}
		player.setAttached(DASHED, new Dashed(player.level().getGameTime(), way));
		return true;
	}

	/**
	 * A weapon change mid-string ({@code combat.SwapString}): if {@code player}'s string is still going (its last blow
	 * within {@link #STRING_TICKS}), its clock starts again from now, so the next blow keeps the string's place however
	 * long the swap took. True if there was a string to keep.
	 */
	public static boolean keepString(ServerPlayer player) {
		State state = peek(player);
		if (state == null) {
			return false;
		}
		long at = clashNow(player);
		if (at - state.lastBlow > STRING_TICKS) {
			return false;
		}
		state.lastBlow = at;
		return true;
	}

	/** The launcher's string is over: the next blow is the first of a new one ({@link #STRING_TICKS}). */
	private static void restartString(ServerPlayer player) {
		STRING_BLOWS.remove(player.getUUID());
		State state = peek(player);
		if (state != null) {
			state.lastBlow = clashNow(player) - STRING_TICKS - 1L;
		}
	}

	/**
	 * The jump cancel ({@code combat.SwapString}): Jump pressed in a blow's recovery clears the wait before the next blow,
	 * as a dash does. True if there was a wait to clear.
	 */
	public static boolean jumpCancel(ServerPlayer player) {
		State state = peek(player);
		if (state == null) {
			return false;
		}
		long at = clashNow(player);
		// (the recovery only: a blow still on its way in isn't cut by a jump)
		if (state.ready <= at || state.lockUntil > at || at - state.lastBlow > STRING_TICKS) {
			return false;
		}
		state.ready = at;
		return true;
	}

	// ---- how a blow throws ----

	/**
	 * Changes how {@code target} is thrown by the blow that just landed on it. Its knockback is its motion now: the hit-stop
	 * holds it still and gives it back after ({@code core.HitStop}).
	 */
	public static void knock(LivingEntity target, java.util.function.UnaryOperator<Vec3> change) {
		target.setDeltaMovement(change.apply(target.getDeltaMovement()));
		target.syncVelocity = true;
	}

	/**
	 * One of its blows landed on {@code target}. Andy (2026-11-29): "the heavy attacks should knockback". A held blow
	 * staggers it and pushes it back by the player's Might; one that interrupts its own heavy or catches it getting up
	 * throws it back limp instead ({@link #HEAVY_ALONG}, {@code combat.HeavyBlows}). The launcher ({@link Launch}) throws it
	 * up ({@code AirCombo#launcher}) if it can be, else it lands as a plain blow; either way the string starts over after it
	 * (the picks, 2026-12-13: "the string starts over after it").
	 */
	private static void landed(ServerPlayer player, LivingEntity target, int variant, float damage) {
		ClashMoveSet owner = owner(player);
		// a set's own lift (a held dragon fist's, a knee's) carries a staggered foe up still (Andy: "it should still do that")
		double setLift = -1.0;
		double liftBefore = knockSoFar(target).y;
		if (owner != null) {
			owner.landed(player, target, variant, damage);
		}
		// (the Within: the effects built into the move that landed, combat.moves.MoveEffects; a launch lifts as a set's does)
		com.jaymospowers.combat.moves.MoveEffects.landed(player, target, damage);
		double liftAfter = knockSoFar(target).y;
		if (liftAfter > liftBefore + 1.0E-4 && liftAfter > 0.0) {
			setLift = liftAfter;
		}
		JUMP_FINISHER.remove(player.getUUID());
		if (sprintAttacking(player) && target != player) {
			// (it staggers, a power's element bursts, a ninjato's second slash follows: combat.SprintAttacks)
			SprintAttacks.landed(player, target, damage);
		}
		// (on the open line it staggers, and at the head it dazes: combat.OpenLines)
		OpenLines.landed(player, target);
		if (launching(player) && target != player) {
			restartString(player);
			Launchers.landed(player, target);
			Vec3 up = com.jaymospowers.mortal.AirCombo.launcher(player, target);
			if (up != null) {
				// (held by the hit-stop, it would be put back down: it flies now)
				dropKnock(target);
				knock(target, v -> up);
				return;
			}
			if (steady(target)) {
				hold(target);
			}
			return;
		}
		boolean heavy = held(player) && target != player;
		// the Killing Cleave (Kingdoms' perk): it floors whatever it hits; held to the end of its wind-up (or raging) it's
		// two blows, and the first only holds them; a kill has already gone on into its execution
		int cleave = heavy ? com.jaymospowers.core.finisher.KillingCleave.landed(player, target, damage)
			: com.jaymospowers.core.finisher.KillingCleave.PLAIN;
		if (cleave == com.jaymospowers.core.finisher.KillingCleave.EXECUTED) {
			// (laid out where it falls: nothing holds it up)
			dropKnock(target);
			return;
		}
		if (cleave == com.jaymospowers.core.finisher.KillingCleave.AGAIN) {
			hold(target);
			if (target.level() instanceof ServerLevel level) {
				Stagger.heavy(level, target, player, 0);
			}
			return;
		}
		// (a heavy that interrupts the foe's own heavy, or catches it getting up, floors it even if it was thrown lately)
		boolean floors = heavy && (floors(target) | cleave == com.jaymospowers.core.finisher.KillingCleave.FLOOR);
		// (2026-12-17, combat.HeavyBlows) a broken posture, this blow's break too, always goes limp, a player's as well, even
		// thrown lately; one still standing may by the weapon's heft and the Might edge, unless it was thrown lately
		boolean broken = heavy && !floors && Poise.brokenNow(target);
		boolean rolled = heavy && !floors && !broken && !steady(target) && HeavyBlows.rolls(player, target);
		boolean steady = target != player && steady(target) && !floors && !broken;
		if (steady) {
			hold(target);
			return;
		}
		if (!heavy) {
			return;
		}
		// (thrown or pushed into a wall, it bangs on it: combat.WallBang)
		WallBang.knocked(target, player);
		Vec3 away = target.position().subtract(player.position());
		away = new Vec3(away.x, 0.0, away.z);
		away = away.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, player.getYRot()) : away.normalize();
		if ((broken || rolled) && HeavyBlows.throwLimp(player, target, away)) {
			// thrown limp (dropped where it stands below 50 Might with no knockback); one that can't is staggered below
			STEADY.put(target, target.level().getGameTime() + STEADY_TICKS);
			dropKnock(target);
			return;
		}
		if (floors && target instanceof Mob mob) {
			// it goes limp and is thrown as its ragdoll (combat.HeavyBlows); one that can't (a boss, in water) is staggered below
			double upgrade = Mth.clamp(player.getAttributeValue(Attributes.ATTACK_KNOCKBACK) / HEAVY_FULL, 0.0, 1.0);
			double along = Mth.lerp(upgrade, HEAVY_ALONG, HEAVY_ALONG_MOST);
			Vec3 thrown = new Vec3(away.x * along, Mth.lerp(upgrade, HEAVY_UP, HEAVY_UP_MOST), away.z * along);
			// (a set's lift on it, a held dragon fist's, is kept if it's higher)
			Vec3[] thrownAs = {thrown};
			knock(target, v -> thrownAs[0] = new Vec3(thrown.x, Math.max(v.y, thrown.y), thrown.z));
			if (com.jaymospowers.power.web.KitchenCompat.knockBackLimp(mob, thrown.x * HEAVY_LIMP, thrownAs[0].y, thrown.z * HEAVY_LIMP)) {
				STEADY.put(target, target.level().getGameTime() + STEADY_TICKS);
				dropKnock(target);
				return;
			}
		}
		// any other heavy: the stronger stagger, and a push back on its feet by the player's Might (combat.HeavyBlows)
		if (target.level() instanceof ServerLevel level) {
			Stagger.heavy(level, target, player, 0);
		}
		// on its feet, unless its set lifted it: then it flies that high, and lands as far back as it would have slid
		double lift = setLift;
		double push = lift > 0.0 ? HeavyBlows.pushSpeed(player, lift) : HeavyBlows.pushSpeed(player);
		Vec3 before = hitMoving, pushed = away.scale(push);
		knock(target, v -> new Vec3(pushed.x, lift > 0.0 ? Math.max(v.y, lift) : Math.min(v.y, Math.max(before.y, 0.0)), pushed.z));
	}

	/** How {@code target} is to be thrown by the blow that just landed, so far (its motion now). */
	private static Vec3 knockSoFar(LivingEntity target) {
		return target.getDeltaMovement();
	}

	/** The blow that just landed doesn't move {@code target}: it goes on as it was (a ragdoll in flight flies on). */
	private static void hold(LivingEntity target) {
		dropKnock(target);
		target.setDeltaMovement(hitMoving);
		target.syncVelocity = true;
	}

	/** The hit-stop lets go of {@code target} at once: held still, a ragdoll would stop in the air. */
	private static void dropKnock(LivingEntity target) {
		HitStop.release(target);
	}

	/** A phase of the server's end of tick that runs before the engine's landing and the fight's own tick. */
	public static final Identifier EARLY = JaymosPowers.id("fight_early");

	/**
	 * A blow met a block ({@code kind}: {@code BLOCK}, {@code PARRY} or {@code GUARD_BREAK}): it sparks or splinters off the
	 * held weapon, a parry jolts and readies the riposte, and the posture bar takes it. {@code first} is the attacker, except
	 * of a parry, where it's the one who parried.
	 */
	public static void feel(String kind, LivingEntity first, LivingEntity second) {
		boolean parry = kind.equals("PARRY");
		if (first == null || second == null || !parry && !kind.equals("BLOCK") && !kind.equals("GUARD_BREAK")) {
			return;
		}
		LivingEntity defender = parry ? first : second, attacker = parry ? second : first;
		if (parry && defender instanceof ServerPlayer parrier) {
			// (a bare parry readies the riposte, and Fiery's opening applies too)
			Tempo.riposteReady(parrier, Guard.PARRY_RIPOSTE_TICKS);
			FieryCombat.parried(parrier, attacker, false);
		}
		if (kind.equals("GUARD_BREAK")) {
			// (its guard gauge is the posture bar: run out, it breaks the posture)
			Poise.guardBroken(defender, attacker);
		} else if (kind.equals("BLOCK") && !Poise.handledNow(defender, attacker)) {
			// (a blow on raised fists fills the posture bar, as one on a weapon's guard does)
			Poise.hit(defender, attacker, false);
		}
		net.minecraft.world.item.ItemStack guard = defender.getMainHandItem();
		if (!guard.has(net.minecraft.core.component.DataComponents.WEAPON) || !(defender.level() instanceof ServerLevel level)) {
			return;
		}
		ClashFx.met(level, defender, guard, attacker, attacker.getEyePosition(), parry ? ClashFx.PARRY_SPARKS : ClashFx.BLOCK_SPARKS,
			parry ? ClashFx.PARRY_SCALE : ClashFx.BLOCK_SCALE, parry ? 3 : 2);
		if (parry && defender instanceof ServerPlayer player) {
			ParryImpact.felt(player, guard, attacker, attacker.getEyePosition(), false);
		}
	}

	// ---- Reason's string engine (combat.strings.StringEngine) ----
	//
	// The engine throws the string's blows itself and keeps each in this state, so the heavies, feints, ripostes, dashes,
	// flinches and recoveries above read and change it.

	/** Whether the engine can run (always: the state is ours). */
	public static boolean engineReady() {
		return true;
	}

	/**
	 * The engine starts a blow of {@code player}'s: under way since now, landing {@code impact} ticks on, the next ready
	 * {@code recovery} after that, the string's last blow now, and the body held to it till it lands. Returns its start.
	 */
	public static long engineBlow(ServerPlayer player, int variant, int impact, int recovery) {
		State state = state(player);
		long at = clashNow(player);
		state.swinging = true;
		state.actionStart = at;
		state.impact = impact;
		state.ready = at + impact + recovery;
		state.fistRecovery = 0;
		state.lastBlow = at;
		state.lockUntil = Math.max(state.lockUntil, at + impact);
		state.variant = variant;
		state.lastAction = at;
		return at;
	}

	/**
	 * The blow of {@code player}'s just started ({@link #engineBlow}) lands {@code impact} ticks from its start instead, the
	 * next ready {@code recovery} after that: a set with its own timing (combat.HammerSet), as it throws the blow.
	 */
	public static void retime(ServerPlayer player, int impact, int recovery) {
		State state = state(player);
		long at = state.actionStart;
		state.impact = Math.max(1, impact);
		state.ready = at + state.impact + Math.max(1, recovery);
		state.lockUntil = Math.max(state.lockUntil, at + state.impact);
	}

	/**
	 * The engine's blow of {@code player}'s just started ({@link #engineBlow}) is a fist's ({@code boxing/FistPace}): after it
	 * lands, the next may go {@code recovery} ticks on (twice that after a miss), not combat.Tempo's weapon recoveries.
	 */
	public static void fistBlow(ServerPlayer player, int recovery) {
		state(player).fistRecovery = Math.max(1, recovery);
	}

	/** When {@code player}'s blow under way started, or {@link Long#MIN_VALUE}: none, or it was cut. */
	public static long blowStart(ServerPlayer player) {
		State state = peek(player);
		return state != null && state.swinging ? state.actionStart : Long.MIN_VALUE;
	}

	/** Ticks from {@code player}'s blow's start to its landing as it stands now (a held heavy pushes it on), or -1. */
	public static int blowImpact(ServerPlayer player) {
		State state = peek(player);
		return state == null ? -1 : state.impact;
	}

	/** When {@code player}'s next blow may start (flinches, dazes, feints and dashes move it), or 0. */
	public static long blowReady(ServerPlayer player) {
		State state = peek(player);
		return state == null ? 0L : state.ready;
	}

	/** Sets when {@code player}'s next blow may start. */
	public static void readyAt(ServerPlayer player, long at) {
		state(player).ready = at;
	}

	/** When {@code player}'s string last threw a blow ({@link #keepString}, {@link #restartString}), or {@link Long#MIN_VALUE}. */
	public static long lastBlow(ServerPlayer player) {
		State state = peek(player);
		return state == null ? Long.MIN_VALUE : state.lastBlow;
	}

	/** {@code player}'s blow that started at {@code start} is over (landed, and its recovery done): the state lets go of it. */
	public static void blowOver(ServerPlayer player, long start) {
		State state = peek(player);
		if (state != null && state.swinging && state.actionStart == start) {
			state.swinging = false;
		}
	}

	/** Whether {@code player} holds the attack key down in combat mode just now ({@link Held}). */
	public static boolean attackDown(ServerPlayer player) {
		return HELD_DOWN.contains(player.getUUID());
	}

	/**
	 * The motion of the engine's blow, for everyone. One of our move sets or the plain blows ({@link #PLAIN}) always draws it
	 * ({@code ours}); if none could, the arm's own swing.
	 */
	public static void clashMotion(ServerPlayer player, boolean ours, int variant, float rate) {
		if (!ours) {
			player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		}
	}

	/** The damage of the engine's blow {@code variant} of {@code player}'s on {@code target}, as the set that threw it changes it. */
	public static float blowDamage(ServerPlayer player, LivingEntity target, int variant, float damage) {
		return damage(player, target, variant, damage);
	}

	/** The engine's blow of {@code player}'s landed on {@code target}: what a set, the move and a heavy do as it lands ({@link #landed}). */
	public static void landedOn(ServerPlayer player, LivingEntity target, int variant, float damage) {
		landed(player, target, variant, damage);
	}

	/** Whether {@code defender} raised their bare guard so lately that a blow meeting it now is parried. */
	public static boolean parryWindow(ServerPlayer defender) {
		return BareGuard.parryWindow(defender);
	}

	// ---- stuns and hit feel ----

	/** Mobs stunned just now (their movement taken), let go as it ends ({@link #mobsTick}). */
	private static final Set<Mob> STUNNED_MOBS = new HashSet<>();

	/**
	 * Stuns {@code target} for {@code ticks}: no moving, striking or dashing (a mob stands, its path dropped), and a blow under
	 * way is cut. For a player, the evasive breaks it.
	 */
	public static void clashStun(LivingEntity target, int ticks) {
		if (ticks <= 0 || target.level().isClientSide()) {
			return;
		}
		State state = state(target);
		long now = clashNow(target);
		state.stunUntil = Math.max(state.stunUntil, now + ticks);
		state.dashTicks = 0;
		if (target instanceof ServerPlayer player) {
			if (state.swinging) {
				giveWay(player);
				state.cancelAction();
			}
			dropSwing(player);
		} else if (target instanceof Mob mob) {
			STUNNED_MOBS.add(mob);
			AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
			if (speed != null && !speed.hasModifier(STUN_SLOW)) {
				speed.addTransientModifier(new AttributeModifier(STUN_SLOW, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			}
			mob.getNavigation().stop();
		}
	}

	/** Stunned mobs stand still; let go once it's over. */
	private static void mobsTick() {
		if (STUNNED_MOBS.isEmpty()) {
			return;
		}
		for (Iterator<Mob> it = STUNNED_MOBS.iterator(); it.hasNext();) {
			Mob mob = it.next();
			State state = peek(mob);
			if (!mob.isRemoved() && mob.isAlive() && state != null && state.stunned(clashNow(mob))) {
				mob.getNavigation().stop();
				continue;
			}
			it.remove();
			AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
			if (speed != null) {
				speed.removeModifier(STUN_SLOW);
			}
		}
	}

	/**
	 * Every client feels a blow ({@code kind}: {@code LIGHT}, {@code HEAVY}, {@code BLOCK}, {@code PARRY} or
	 * {@code GUARD_BREAK}; {@code first} the attacker, or of a parry the one who parried), with {@code stop} ticks of
	 * hit-stop and the tamed camera kick ({@code core.HitStop}) and its stars (one's own crits and enchanted stars stay out of
	 * one's own eyes, {@code combat.OwnSparks}). A block or parry also throws off what the held weapon does ({@link #feel}).
	 */
	public static void clashFeel(String kind, LivingEntity first, LivingEntity second, int stop) {
		if (first == null || second == null || !(second.level() instanceof ServerLevel level)) {
			return;
		}
		HitStop.hit(first, second, stop);
		LivingEntity attacker = kind.equals("PARRY") ? second : first;
		Vec3 at = second.position().add(0.0, second.getBbHeight() * 0.6, 0.0);
		OwnSparks.as(attacker, () -> {
			switch (kind) {
				case "HEAVY" -> {
					sparks(level, ParticleTypes.CRIT, at, 12);
					sparks(level, ParticleTypes.POOF, at, 3);
				}
				case "BLOCK" -> {
					sparks(level, ParticleTypes.CRIT, at, 4);
					sparks(level, ParticleTypes.SMOKE, at, 2);
				}
				case "PARRY" -> {
					sparks(level, ParticleTypes.ENCHANTED_HIT, at, 14);
					sparks(level, ParticleTypes.CRIT, at, 6);
				}
				case "GUARD_BREAK" -> sparks(level, ParticleTypes.CRIT, at, 16);
				default -> sparks(level, ParticleTypes.CRIT, at, 7);
			}
			return null;
		});
		feel(kind, first, second);
	}

	private static void sparks(ServerLevel level, ParticleOptions particle, Vec3 at, int count) {
		level.sendParticles(particle, at.x, at.y, at.z, count, 0.25, 0.25, 0.25, 0.15);
	}

	// ---- every tick ----

	/** {@code player}'s fight each tick: the dash under way, the blow's end at its landing, the evasive's meter, what's shown. */
	private static void tick(ServerPlayer player) {
		State state = peek(player);
		if (state == null) {
			if (!CombatStance.on(player)) {
				return;
			}
			state = state(player);
		}
		long now = clashNow(player);
		if (state.dashTicks > 0) {
			state.dashTicks--;
			Vec3 v = player.getDeltaMovement();
			player.setDeltaMovement(state.dashVec.x, Math.min(v.y, 0.05), state.dashVec.z);
			player.syncVelocity = true;
		}
		// (a blow is under way till it lands: its recovery is the wait before the next, not the body held to it)
		if (state.swinging && state.impact >= 0 && now - state.actionStart >= state.impact) {
			state.swinging = false;
		}
		if (player.onGround() || player.isInWater() || player.onClimbable()) {
			state.airDashed = false;
		}
		if (state.evasive < EVASIVE_FULL && player.isAlive()) {
			state.evasive = Math.min(EVASIVE_FULL, state.evasive + EVASIVE_REGEN);
		}
		Dashed dashed = player.getAttached(DASHED);
		if (dashed != null && player.level().getGameTime() - dashed.start() > dashShown(dashed.way())) {
			player.removeAttached(DASHED);
		}
		Shown shown = new Shown(state.stunUntil, state.lockUntil, (int) state.evasive, state.dashReady);
		if (!shown.equals(player.getAttached(SHOWN))) {
			player.setAttached(SHOWN, shown);
		}
	}
}
