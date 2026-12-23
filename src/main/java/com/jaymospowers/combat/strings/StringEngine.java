package com.jaymospowers.combat.strings;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.combat.StringPicks;
import com.jaymospowers.combat.moves.MoveData;
import com.jaymospowers.compat.BetterCombatClash;
import com.jaymospowers.compat.BetterCombatWeapons;
import com.jaymospowers.combat.Fighting;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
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
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Reason's own string engine (the Within, docs/Within-Strings-Plan.md; Andy's picks, 2026-12-14: "Reason's strings move
 * off Combo Clash onto our own engine"). A click in combat mode ({@link Blow}, sent by {@code client.combat.FightingClient}) is the string's next blow, round and round, four places as before (a Z
 * Fighter's mode adds light blows before the fourth, {@link Fighting#comboIndex}). The engine decides the blow:
 * its place, the move it is, how long it winds up and recovers (from the move's speed),
 * who it lands on and when ({@link #land}), and what its move does to the body (ducking, hopping, sidestep). Reason's move
 * sets still draw and shape each blow ({@code compat.ClashMoveSet}, asked in order by {@link Fighting#ownSwing}),
 * and the landing goes through {@code Fighting}'s hooks, so the poise, the flinch, the heavy's throw, the
 * launcher, the Killing Cleave and the move's own effects ({@code combat.moves.MoveEffects}) land as they did.
 *
 * <p><b>The fight's state.</b> The engine keeps each blow in the fight's own state ({@code combat.Fighting}: the blow
 * under way, when it lands and when the next may go, {@link Fighting#engineBlow}): the held heavy, the feint, the riposte,
 * the dash and dodge cancels, the flinch and the recovery all read and change it. Combat mode's switch, bare hands' block
 * and parry ({@code combat.BareGuard}), the air dash, the evasive, the stun and the hit feel are the fight's too. Combo
 * Clash, which all of this once ran on, is out (Andy, 2026-12-16).
 *
 * <p><b>Timing from the move data.</b> A blow's wind-up comes from the {@code speed} of the move it will be
 * ({@link #predict}: quick, medium or heavy, {@link #IMPACT}) and the weapon's attack speed ({@link #pace}); a riposte or
 * the other grip still quickens or slows it ({@link Fighting#swingRate}). After a blow that met someone, the
 * wait before the next goes by the speed of the move it turned out to be ({@link #RECOVERY}); a miss and a heavy keep
 * their own recoveries ({@code combat.Tempo}).
 *
 * <p><b>Properties that move the body.</b> A {@code ducking} move lets high blows pass over in its active frames, a
 * {@code hopping} one low blows under ({@link #evades}), and a {@code sidestep} one steps off the line as it starts.
 *
 * <p><b>Abilities in strings</b> (Andy's picks, 2026-12-16). The engine says where in a blow a player is
 * ({@link #window}), lets an ability cut the blow where that's allowed and keep the string's place ({@link #cancelInto},
 * {@link #keep}), and tells listeners as each blow starts and comes through ({@link #onBlow}). An ability's key meets the
 * blow through {@link AbilityLinks}; an ability, or a whole string's move, set in a place is thrown there by
 * {@link AbilityPlaces}.
 */
public final class StringEngine {
	/**
	 * A string is still going this long after its last blow started (ticks): past it the next blow is the first again. Room
	 * for a heavy's wind-up and its recovery, and a beat to click.
	 */
	public static final int STRING_TICKS = 34;
	/** After an ability cut into a string, the string keeps its place this long for the next click (ticks, {@link #keep}). */
	static final int KEEP_TICKS = 60;
	/** The places of the string before it goes round: three blows and the finisher. */
	public static final int PLACES = 4;
	/** A click this many ticks or less before the next blow may go waits for it and goes then. */
	static final int BUFFER = 5;
	/** No target sent with a blow. */
	public static final int NO_TARGET = -1;
	/**
	 * Ticks from a blow's start to its landing, by its move's speed (quick, medium, heavy), at {@link #PACE_SPEED}: 0.4, 0.5 and
	 * 0.8 s (Andy's pick a3, 2026-12-23: twice what they were, "the damage is either instant or unreadably fast"), so the
	 * blade is seen to wind up and come across ({@link SwingArc}).
	 */
	static final int[] IMPACT = {8, 10, 16};
	/** Where in its clip a blow's swing lands at its own pace (ticks): its clip plays slower to land on the blow's impact. */
	static final int CLIP_IMPACT = 5;
	/** Ticks from a blow that met someone to the next one's start, by the speed of the move it was, at {@link #PACE_SPEED}. */
	static final int[] RECOVERY = {4, 6, 9};
	/** The attack speed {@link #IMPACT} and {@link #RECOVERY} are for (a sword's); a weapon goes quicker or slower within these bounds. */
	static final float PACE_SPEED = 1.6F, PACE_MIN = 0.75F, PACE_MAX = 1.35F;
	/** The string's reach beyond the weapon's own (blocks), and how far off the look a foe can be and still be struck. */
	static final double REACH_SLACK = 0.5, CONE_COS = 0.55;
	/** The most bodies one blow lands on. */
	static final int MOST_STRUCK = 4;
	/** A light blow's stagger, and a heavy's (ticks, through the poise and the flinch: {@link Fighting#stunTicks}). */
	static final int LIGHT_STUN = com.jaymospowers.combat.Tempo.MOB_FLINCH, HEAVY_STUN = 14;
	/** A blow's hit stop as every client feels it (ticks): a plain one's, a heavy's. */
	static final int LIGHT_STOP = Fighting.LIGHT_STOP, HEAVY_STOP = 4;
	/** A blow's push on what it lands on (blocks a tick along): only a nudge, so the next blow still reaches. */
	static final double NUDGE = Fighting.FINISHER_ALONG;
	/** How far a sidestep move steps off the line (blocks a tick, along the ground). */
	static final double SIDESTEP = 0.45;
	/** A move's active frames: from this many ticks before it lands until this many after. */
	static final int ACTIVE_BEFORE = 3, ACTIVE_AFTER = 2;

	/**
	 * Client to server: the attack key in combat mode, the next blow: at {@code target} (an entity id, or {@link #NO_TARGET}),
	 * Jump held or not, steered by the movement key held as it was clicked ({@link Steer}: W, A, D, S, or {@link Steer#NONE}).
	 */
	public record Blow(int target, boolean jump, int steer) implements CustomPacketPayload {
		public static final Type<Blow> TYPE = new Type<>(JaymosPowers.id("string_blow"));
		public static final StreamCodec<ByteBuf, Blow> CODEC = StreamCodec.composite(ByteBufCodecs.INT, Blow::target, ByteBufCodecs.BOOL,
			Blow::jump, ByteBufCodecs.VAR_INT, Blow::steer, Blow::new);

		@Override
		public Type<Blow> type() {
			return TYPE;
		}
	}

	/** Where in a blow a player is ({@link #window}): an ability may cut or follow a blow by these. */
	public enum Window {
		/** No blow under way, and the last one's recovery is over. */
		NONE,
		/** The blow is on its way in (or a heavy is held wound up): a cancel takes it back unthrown. */
		WIND_UP,
		/** The blow is coming out: nothing cuts it. */
		ACTIVE,
		/** After the blow, before the next may start: a cancel or a link goes from here. */
		RECOVERY
	}

	/** Told as a blow of a player's string starts and as it comes through ({@link #onBlow}). */
	public interface Listener {
		/** {@code player}'s blow started; {@code move} the move it is (null where the move data doesn't know it); {@code fourth}, a finisher. */
		default void started(ServerPlayer player, MoveData.@Nullable Move move, boolean fourth) {
		}

		/** {@code player}'s blow came through: {@code struck} how many it landed on (0, a miss). */
		default void landed(ServerPlayer player, MoveData.@Nullable Move move, int struck) {
		}
	}

	/** Each player's string. Times are on the fight's clock ({@link Fighting#clashNow}) unless said otherwise. */
	private static final class State {
		/** The string's place of the last blow (-1: none yet). */
		int index = -1;
		/** When the blow under way started ({@link Long#MIN_VALUE}: none), and whether it has come through (or was cut). */
		long start = Long.MIN_VALUE;
		boolean landed = true;
		/** When it came through. */
		long landedAt = Long.MIN_VALUE;
		/** Its variant as the move sets are told it, and its target as clicked. */
		int variant;
		int target = NO_TARGET;
		/** How many the last blow landed on. */
		int struck;
		/** How much quicker than {@link #PACE_SPEED} the weapon went as the blow started. */
		float pace = 1.0F;
		/** The blow under way is a fist's: its recovery after landing (ticks, {@code boxing/FistPace}), or 0. */
		int fistRecovery;
		/** The fist pace's part-ticks carried to the next blow, so the rhythm holds on average. */
		float fistCarry;
		/** The move under way, as the move data knows it (null: unknown). */
		MoveData.@Nullable Move move;
		/** A click waiting for its turn: its target, Jump, its key ({@link Steer}), and when it was made (game time; -1: none). */
		int buffered = NO_TARGET;
		boolean bufferedJump;
		int bufferedSteer = Steer.NONE;
		long bufferedAt = -1L;
		/** A click too early even to wait, with the key still held: it goes as the blow before is done, if still held. */
		boolean early;
		int earlyTarget = NO_TARGET;
		boolean earlyJump;
		int earlySteer = Steer.NONE;
		/**
		 * The key the blow under way (or being started) was steered by ({@link Steer}; {@link Steer#NONE} for none, and for
		 * the finisher, which goes by no key).
		 */
		int steer = Steer.NONE;
		/** Whether a blow is being started just now (its sets are asking for its picks). */
		boolean starting;
		/** Until when (game time) the string keeps its place after an ability cut into it ({@link #keep}). */
		long keptUntil = Long.MIN_VALUE;
		/** The blow under way is an ability thrown from its place ({@code AbilityPlaces}): it lands no blow of its own. */
		boolean ability;
		/** The blow under way is one of the hammer set's (combat.HammerSet, {@link #retime}), or null. */
		com.jaymospowers.combat.HammerSet.@Nullable Swing hammer;
		/** Its recovery after landing on someone (ticks), set with its timing, or 0: the move's own. */
		int ownRecovery;
		/** How much of their own pace its turns go at ({@link #retime}), and how many further turns have landed. */
		float turnPace = 1.0F;
		int turns;
		/** The blow under way's path, as told to its thrower's first-person view ({@link SwingArc}; null: none drawn). */
		SwingPath.@Nullable Path path;
		/** Those a sweep reaches after the first, still to be struck: each with the time (the fight's clock) it gets there (SwingPath). */
		final List<Pending> pending = new ArrayList<>();

		/** Nothing under way, waiting or kept: the tick passes it by. */
		boolean idle() {
			return this.landed && this.start == Long.MIN_VALUE && this.index < 0 && this.bufferedAt < 0L && !this.early && this.pending.isEmpty();
		}
	}

	private static final Map<UUID, State> STATES = new HashMap<>();
	private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();
	private static boolean running;

	private StringEngine() {
	}

	/** The phase of the server's end of tick the engine's blows land in: after {@link Fighting#EARLY}, before the fight's own tick. */
	static final net.minecraft.resources.Identifier LANDING = JaymosPowers.id("string_landing");

	/** Whether the engine runs Reason's strings (once {@link Fighting#init} has started it). */
	public static boolean on() {
		return running && Fighting.engineReady();
	}

	/** From {@code Fighting.init}: the engine takes Reason's strings. */
	public static void init() {
		if (running) {
			return;
		}
		running = true;
		PayloadTypeRegistry.serverboundPlay().register(Blow.TYPE, Blow.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Blow.TYPE, (payload, ctx) -> clicked(ctx.player(), payload.target(), payload.jump(),
			Steer.key(payload.steer()) ? payload.steer() : Steer.NONE));
		// After the fight's early phase (which holds a heavy wound up before this looks at its landing) and before the fight's
		// own tick, in the default phase: that one ends the blow as it lands (Fighting#tick), so run after it this would read
		// every blow as cut short (blowStart no longer its start) and none would ever land.
		ServerTickEvents.END_SERVER_TICK.addPhaseOrdering(Fighting.EARLY, LANDING);
		ServerTickEvents.END_SERVER_TICK.addPhaseOrdering(LANDING, net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE);
		ServerTickEvents.END_SERVER_TICK.register(LANDING, server -> {
			if (STATES.isEmpty()) {
				return;
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				tick(player);
			}
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(StringEngine::allowDamage);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> STATES.remove(handler.player.getUUID()));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				STATES.remove(player.getUUID());
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> STATES.clear());
	}

	private static State state(ServerPlayer player) {
		return STATES.computeIfAbsent(player.getUUID(), id -> new State());
	}

	/** Tells {@code listener} as blows start and come through, for abilities worked into strings. */
	public static void onBlow(Listener listener) {
		LISTENERS.add(listener);
	}

	// ---- the string -------------------------------------------------------------------------------------------------

	/** The attack key in combat mode: the next blow now, or as soon as it may go. */
	private static void clicked(ServerPlayer player, int target, boolean jump, int steer) {
		if (!on() || !mayStrike(player)) {
			return;
		}
		// (Andy's Kingdom Come pick m1, KingdomCome: Combat - Continue pick a5) a click from the side of a blow just starting
		// at you is a master strike instead
		if (com.jaymospowers.combat.MasterStrike.clicked(player, steer)) {
			return;
		}
		State state = state(player);
		long wait = waitFor(player, state);
		if (wait <= 0L) {
			start(player, state, target, jump, steer);
			return;
		}
		// (Andy's d8: the key held at the click goes with it, even when the blow waits its turn)
		if (wait <= BUFFER) {
			state.buffered = target;
			state.bufferedJump = jump;
			state.bufferedSteer = steer;
			state.bufferedAt = player.level().getGameTime();
		} else {
			state.early = true;
			state.earlyTarget = target;
			state.earlyJump = jump;
			state.earlySteer = steer;
		}
	}

	/** Whether {@code player} may start a blow of the string just now . */
	private static boolean mayStrike(ServerPlayer player) {
		return player.isAlive() && com.jaymospowers.combat.CombatStance.on(player) && !player.isSpectator() && !Fighting.cantFight(player)
			&& !com.jaymospowers.power.chrono.ChronoFlow.stunned(player) && !Fighting.clashStunned(player)
			&& !com.jaymospowers.core.finisher.Finishers.busy(player);
	}

	/** Ticks until {@code player}'s next blow may start (0 or less: now). */
	private static long waitFor(ServerPlayer player, State state) {
		long now = Fighting.clashNow(player);
		long wait = Fighting.blowReady(player) - now;
		if (!state.landed && Fighting.blowStart(player) == state.start) {
			// (a blow still on its way in: at least until it lands, and a tick more)
			int impact = Fighting.blowImpact(player);
			wait = Math.max(wait, state.start + Math.max(impact, 0) - now + 1L);
		}
		return wait;
	}

	private static void start(ServerPlayer player, State state, int target, boolean jump, int steer) {
		state.buffered = NO_TARGET;
		state.bufferedAt = -1L;
		state.early = false;
		long now = Fighting.clashNow(player);
		// (Andy, 2026-12-17: a click sprinting opens the string with the sprint attack, blow 1: combat.SprintAttacks)
		boolean sprint = com.jaymospowers.combat.SprintAttacks.may(player);
		boolean going = !sprint && state.index >= 0 && (now - Fighting.lastBlow(player) <= STRING_TICKS
			|| player.level().getGameTime() <= state.keptUntil);
		state.keptUntil = Long.MIN_VALUE;
		if (!going) {
			stringOver(state);
		}
		int place = going ? (state.index + 1) % PLACES : 0;
		// (a Z Fighter's mode holds the fourth back for its extra light blows: the place it gives is the one kept)
		Fighting.starting(player);
		place = Fighting.comboIndex(place);
		// (Andy, 2026-12-17: the finisher "always plays as the 4th hit, regardless of where you start"; the keys steer the rest)
		boolean fourth = place == PLACES - 1;
		state.steer = fourth || sprint ? Steer.NONE : steer;
		state.starting = true;
		int variant = Fighting.variant(fourth ? jump ? Fighting.UPPERCUT : Fighting.FOURTH : place);
		MoveData.Move predicted = predict(player, Fighting.blowNumber(player), fourth);
		int speed = speed(predicted);
		float pace = pace(player);
		int impact = Math.max(1, Math.round(IMPACT[speed] / pace));
		int recovery = Math.max(1, Math.round(RECOVERY[speed] / pace));
		// (Andy, 2026-12-18) fists go at their own pace, near vanilla's, by Finesse, armour and wind (boxing/FistPace)
		boolean fist = com.jaymospowers.boxing.FistPace.fists(player);
		if (fist) {
			float cycle = com.jaymospowers.boxing.FistPace.cycle(player) + state.fistCarry;
			int whole = Math.max(2, (int) cycle);
			state.fistCarry = Mth.clamp(cycle - whole, 0.0F, 1.0F);
			impact = com.jaymospowers.boxing.FistPace.impact(whole);
			recovery = whole - impact;
		}
		long started = Fighting.engineBlow(player, variant, impact, recovery);
		if (started == Long.MIN_VALUE) {
			state.starting = false;
			state.steer = Steer.NONE;
			return;
		}
		// (Andy's KingdomCome: Combat - Continue pick a2) every blow costs feathers, an overhead or thrust more
		com.jaymospowers.combat.BlowCosts.pay(player, Steer.key(state.steer) ? state.steer : fourth ? Steer.NONE : place);
		state.fistRecovery = fist ? recovery : 0;
		state.hammer = null;
		state.ownRecovery = 0;
		state.turns = 0;
		if (fist) {
			Fighting.fistBlow(player, recovery);
		}
		state.index = place;
		state.start = started;
		state.landed = false;
		state.landedAt = Long.MIN_VALUE;
		state.variant = variant;
		state.target = target;
		state.struck = 0;
		state.pace = pace;
		state.ability = false;
		try {
			// (a riposte is quicker, the other grip slower or quicker: they set the landing themselves, and the rate the motion plays at)
			float rate = Fighting.swingRate(player, (float) CLIP_IMPACT / impact);
			com.jaymospowers.combat.SprintAttacks.starting(sprint);
			boolean ours = Fighting.ownSwing(player, rate);
			Fighting.clashMotion(player, ours, variant, rate);
			// (the whoosh waits for the swing to go: a key still down then holds the blow wound up, and it's heard on the let-go)
			float pitch = 1.3F + player.getRandom().nextFloat() * 0.2F;
			if (!Fighting.swingSound(player, SoundEvents.PLAYER_ATTACK_SWEEP, 0.35F, pitch)) {
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS,
					0.35F, pitch);
			}
		} finally {
			com.jaymospowers.combat.SprintAttacks.starting(false);
			state.starting = false;
		}
		MoveData.Thrown thrown = MoveData.current(player);
		state.move = thrown != null ? thrown.move : predicted;
		// (an ability thrown from its place: it lands nothing of the weapon's, and the next blow waits for it to be done)
		AbilityPlaces.Thrown ability = AbilityPlaces.thrown(player, started);
		if (ability != null) {
			state.ability = true;
			state.move = ability.move();
			Fighting.readyAt(player, Fighting.clashNow(player) + Math.max(impact, ability.busy())
				+ Math.max(1, Math.round(RECOVERY[speed(ability.move())] / pace)));
		}
		// (Andy's picks a1/a5, 2026-12-23) the blade drawn across the first-person view as it goes; fists keep their own (w1)
		if (!fist && ability == null && !com.jaymospowers.combat.BowSet.bow(state.hammer)) {
			state.path = SwingPath.of(player);
			SwingArc.shown(player, started, started + Math.max(1, Fighting.blowImpact(player)), state.path);
		} else {
			state.path = null;
			SwingArc.cut(player);
		}
		if (state.move != null && state.move.has("sidestep")) {
			sidestep(player);
		}
		// (Andy's s4: W, A and D carry you a short step their way; S doesn't, and you walk on through it)
		if (ability == null && !Fighting.lunge(player) && !Fighting.launching(player) && !Fighting.sprintAttacking(player)
			&& !com.jaymospowers.combat.BlowLunge.start(player)) {
			steerStep(player, state.steer);
		}
		for (Listener listener : LISTENERS) {
			listener.started(player, state.move, fourth);
		}
	}

	/** How much quicker than {@link #PACE_SPEED} {@code player}'s weapon goes (within {@link #PACE_MIN} and {@link #PACE_MAX}). */
	private static float pace(ServerPlayer player) {
		return Mth.clamp((float) player.getAttributeValue(Attributes.ATTACK_SPEED) / PACE_SPEED, PACE_MIN, PACE_MAX);
	}

	/** One a sweep reaches after the first it met: who, when (the fight's clock), for the blow that started then, and its path. */
	private record Pending(LivingEntity target, long at, long blow, SwingPath.Path path) {
	}

	private static void tick(ServerPlayer player) {
		State state = STATES.get(player.getUUID());
		if (state == null || state.idle()) {
			return;
		}
		long now = Fighting.clashNow(player);
		if (!state.pending.isEmpty()) {
			reach(player, state, now);
		}
		if (!state.landed) {
			if (Fighting.blowStart(player) != state.start) {
				// cut short before it landed (a dodge, a dash, a feint, a flinch, a daze, a move): the string keeps its place
				state.landed = true;
				state.start = Long.MIN_VALUE;
				SwingArc.cut(player);
			} else if (!com.jaymospowers.combat.CombatStance.on(player) || Fighting.cantFight(player)
				|| com.jaymospowers.core.finisher.Finishers.busy(player)) {
				// (out of combat mode, out of the fight, or into an execution: the blow under way goes)
				Fighting.daze(player, 0);
				Fighting.blowOver(player, state.start);
				state.landed = true;
				state.start = Long.MIN_VALUE;
				SwingArc.cut(player);
			} else {
				int impact = Fighting.blowImpact(player);
				// (a sweep comes through on its start side before the middle: SwingArc.LEAD)
				int lead = state.path == null ? 0 : SwingArc.lead(state.path);
				if (impact >= 0 && now - state.start >= impact - lead) {
					land(player, state, now);
				} else if (impact >= 0 && state.path != null) {
					// (a held heavy pushes its landing on: the view's arc goes with it)
					SwingArc.shown(player, state.start, state.start + impact, state.path);
				}
			}
		}
		if (state.landed && state.hammer != null && state.start != Long.MIN_VALUE && state.landedAt != Long.MIN_VALUE
			&& state.turns < state.hammer.turns().length
			&& now - state.landedAt >= Math.round(state.hammer.turns()[state.turns] * state.turnPace)) {
			// (the whirlwind) it lands again on each turn round, on all about it
			state.turns++;
			turn(player, state);
		}
		if (state.landed && state.start != Long.MIN_VALUE && now >= Fighting.blowReady(player)) {
			// its recovery is over: the fight's state lets go of it
			Fighting.blowOver(player, state.start);
			state.start = Long.MIN_VALUE;
		}
		if (state.landed && state.index >= 0 && now - Fighting.lastBlow(player) > STRING_TICKS
			&& player.level().getGameTime() > state.keptUntil) {
			stringOver(state);
		}
		long time = player.level().getGameTime();
		if (state.bufferedAt >= 0L) {
			if (time - state.bufferedAt > BUFFER + 1) {
				state.bufferedAt = -1L;
			} else if (waitFor(player, state) <= 0L && mayStrike(player)) {
				start(player, state, state.buffered, state.bufferedJump, state.bufferedSteer);
				return;
			}
		}
		if (state.early) {
			if (!Fighting.attackDown(player)) {
				// let go before its turn: it was only an early click
				state.early = false;
			} else if (waitFor(player, state) <= 0L && mayStrike(player)) {
				start(player, state, state.earlyTarget, state.earlyJump, state.earlySteer);
			}
		}
	}

	/** The string is over (a pause, or the launcher): the next blow is the first. */
	private static void stringOver(State state) {
		state.index = -1;
	}

	/**
	 * The blow being started is {@code swing} of the hammer set (combat.HammerSet), thrown at {@code pace} of its own
	 * timing: it lands {@code impact} ticks from its start, the next may start {@code recovery} after it lands on someone,
	 * and its further turns come round at the same pace. Only while a blow is being started.
	 */
	public static void retime(ServerPlayer player, com.jaymospowers.combat.HammerSet.Swing swing, int impact, int recovery, float pace) {
		State state = STATES.get(player.getUUID());
		if (state == null || !state.starting) {
			return;
		}
		Fighting.retime(player, impact, recovery);
		state.hammer = swing;
		state.ownRecovery = Math.max(1, recovery);
		state.turnPace = pace;
		state.turns = 0;
		// (Andy's Spirit of Fight picks m2/m3) its steps, carry and hop (combat.SetMotion)
		com.jaymospowers.combat.SetMotion.started(player, swing, impact, pace);
	}

	/**
	 * The sweep under way reaches those it hadn't yet ({@link SwingPath#delay}): each is struck when it gets to them, if
	 * they're still on its path and in reach. A blow cut short (a dodge, the next blow) reaches nobody more.
	 */
	private static void reach(ServerPlayer player, State state, long now) {
		long going = Fighting.blowStart(player);
		if (going != Long.MIN_VALUE && going != state.pending.get(0).blow()) {
			// (the next blow has started: this one's sweep is over)
			state.pending.clear();
			return;
		}
		List<LivingEntity> due = new ArrayList<>();
		SwingPath.Path path = state.pending.get(0).path();
		for (java.util.Iterator<Pending> it = state.pending.iterator(); it.hasNext();) {
			Pending p = it.next();
			if (now >= p.at()) {
				it.remove();
				due.add(p.target());
			}
		}
		if (due.isEmpty()) {
			return;
		}
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		double reach = reach(player);
		Fighting.beforeHit(player);
		try {
			ServerLevel level = player.level();
			for (LivingEntity target : due) {
				if (fits(player, target, eye, look, reach, true) && SwingPath.on(player, target, path, eye, look) && strike(level, player, state, target)) {
					state.struck++;
				}
			}
		} finally {
			Fighting.afterHit(player);
		}
	}

	/** {@code player}'s blow's reach (blocks): the weapon's, with the string's slack. */
	private static double reach(ServerPlayer player) {
		ItemStack held = player.getMainHandItem();
		return Math.max(player.entityInteractionRange(), BetterCombatWeapons.LOADED && !held.isEmpty()
			? BetterCombatWeapons.reach(player, held) : 0.0) + REACH_SLACK;
	}

	/** A further turn of a blow that turns (the whirlwind): it lands again on everyone in reach, all round. */
	private static void turn(ServerPlayer player, State state) {
		long ready = Fighting.blowReady(player);
		com.jaymospowers.combat.HammerSet.wield(player);
		// (the axe's further cuts each step in, combat.SetMotion)
		com.jaymospowers.combat.SetMotion.stepped(player, state.hammer);
		Fighting.beforeHit(player);
		try {
			ServerLevel level = player.level();
			for (LivingEntity target : targets(player, NO_TARGET, true)) {
				strike(level, player, state, target);
			}
		} finally {
			Fighting.afterHit(player);
		}
		// (a turn lands no sooner end to the blow than the first did)
		Fighting.readyAt(player, Math.max(ready, Fighting.blowReady(player)));
	}

	// ---- the blow landing -------------------------------------------------------------------------------------------

	/** The blow comes through: on everyone it takes in, in front within reach, the one locked onto or aimed at first. */
	private static void land(ServerPlayer player, State state, long now) {
		state.landed = true;
		state.landedAt = now;
		if (state.ability) {
			// (an ability thrown from its place lands as itself: nothing of the weapon's, no miss's recovery; its wait is set)
			state.struck = 0;
			Combos.broken(player);
			for (Listener listener : LISTENERS) {
				listener.landed(player, state.move, 0);
			}
			return;
		}
		if (com.jaymospowers.combat.BowSet.shot(state.hammer)) {
			// (Andy's bow picks b2) a shot of the bow's string looses its arrow and strikes nothing up close
			com.jaymospowers.combat.BowSet.loose(player);
			state.struck = 0;
			for (Listener listener : LISTENERS) {
				listener.landed(player, state.move, 0);
			}
			return;
		}
		int struck = 0;
		List<LivingEntity> met = new ArrayList<>();
		if (state.hammer != null && !com.jaymospowers.combat.BowSet.bow(state.hammer)) {
			// (their swing's whoosh comes with the blow, as in their timeline; its step in, combat.SetMotion)
			com.jaymospowers.combat.HammerSet.wield(player);
			com.jaymospowers.combat.SetMotion.stepped(player, state.hammer);
		}
		Fighting.beforeHit(player);
		try {
			ServerLevel level = player.level();
			// (Andy's m4/q5) what the weapon's path takes in: all at once for a thrust or a chop, a sweep going round to the rest
			SwingPath.Path path = SwingPath.of(player);
			List<LivingEntity> taken = targets(player, state.target, false, path);
			Vec3 look = player.getLookAngle();
			// (drawn across the view, a sweep came through here on its start side: each is struck as the blade gets to them)
			double first = state.path != null && SwingArc.lead(state.path) > 0 ? 0.0
				: taken.isEmpty() ? 0.0 : SwingPath.share(player, taken.get(0), path, look);
			state.pending.clear();
			for (LivingEntity target : taken) {
				int later = SwingPath.delay(player, target, path, look, first);
				if (later > 0) {
					state.pending.add(new Pending(target, now + later, state.start, path));
					continue;
				}
				if (strike(level, player, state, target)) {
					struck++;
					met.add(target);
				}
			}
			if (state.hammer == com.jaymospowers.combat.HammerSet.SLAM) {
				// (Andy's m1 and m6) the slam's ring round where the head lands, and its dust, gust and shake
				com.jaymospowers.combat.SetMotion.slammed(player, met, state.variant);
			}
		} finally {
			// (the recovery before the next blow, combat.Tempo: a quick one after a hit, a long one after a miss)
			Fighting.afterHit(player);
		}
		state.struck = struck;
		if (struck == 0) {
			// (Andy's Kingdom Come pick m2) a miss breaks a combo's run
			Combos.broken(player);
		}
		if (struck > 0 && !Fighting.held(player)) {
			// (after a blow that met someone the wait goes by the move it turned out to be; a heavy keeps its own)
			Fighting.readyAt(player, now + (state.fistRecovery > 0 ? state.fistRecovery : state.ownRecovery > 0 ? state.ownRecovery
				: Math.max(1, Math.round(RECOVERY[speed(state.move)] / state.pace))));
		}
		for (Listener listener : LISTENERS) {
			listener.landed(player, state.move, struck);
		}
	}

	/** {@code player}'s blow on {@code target}: true if it landed on it (or met bare hands' block). */
	private static boolean strike(ServerLevel level, ServerPlayer player, State state, LivingEntity target) {
		boolean heavy = Fighting.held(player);
		ItemStack weapon = player.getMainHandItem();
		DamageSource source = player.damageSources().playerAttack(player);
		float base = (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE);
		base = EnchantmentHelper.modifyDamage(level, weapon, target, source, Math.max(0.0F, base));
		// (a blade's blow answers to where along it it meets the body, Andy's swing picks: the tip full, near the hilt half and
		// no cut, and a body too close for it only shoved, combat.Blows#edge)
		com.jaymospowers.combat.Blows.Edge edge = com.jaymospowers.combat.Blows.edge(player, target, weapon);
		if (edge == com.jaymospowers.combat.Blows.Edge.CLOSE) {
			com.jaymospowers.combat.Blows.shove(player, target);
			Combos.broken(player);
			return true;
		}
		if (edge == com.jaymospowers.combat.Blows.Edge.HILT) {
			base *= com.jaymospowers.combat.Blows.HILT_SHARE;
		}
		float damage = Fighting.blowDamage(player, target, state.variant, base);
		Fighting.hittingOurs(player, target, damage);
		com.jaymospowers.combat.Blows.hilt(edge == com.jaymospowers.combat.Blows.Edge.HILT ? target : null,
			edge == com.jaymospowers.combat.Blows.Edge.HILT ? source : null);
		try {
			// (Andy's Kingdom Come pick m2) the last blow of a named combo knocks their guard aside or bursts their posture first
			boolean finisher = state.variant >= Fighting.FOURTH;
			Combos.Combo ended = Combos.ending(level, player, target, state.steer, finisher);
			if (target instanceof ServerPlayer defender && Fighting.blocks(defender, player)) {
				// (bare hands' block, combat.BareGuard, meets the blow: parried in its first moments, else stopped for feathers;
				// a heavy goes through it, a lunge or the launcher only a parry stops, Fighting#blocks)
				boolean parry = Fighting.parryWindow(defender) && !player.entityTags().contains(com.jaymospowers.combat.Guard.UNPARRYABLE_TAG);
				if (com.jaymospowers.combat.BareGuard.meet(defender, player, damage, parry, player.getEyePosition())) {
					level.playSound(null, defender.getX(), defender.getY(), defender.getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS,
						0.7F, parry ? 1.4F : 1.0F);
					if (parry) {
						Fighting.daze(player, com.jaymospowers.combat.Tempo.FLINCH_ATTACK);
					}
					Combos.broken(player);
					return true;
				}
				// (run out of feathers: the guard broke, and the blow lands)
			}
			Vec3 moving = target.getDeltaMovement();
			// (Andy's Kingdom Come pick m1) a master or veteran may turn it with a master strike of their own
			if (com.jaymospowers.combat.MasterStrike.npcCatches(player, target, heavy)) {
				Combos.broken(player);
				return false;
			}
			target.setInvulnerableTime(0);
			if (!target.hurtServer(level, source, damage)) {
				Combos.broken(player);
				return false;
			}
			player.setLastHurtMob(target);
			if (state.hammer != null && !com.jaymospowers.combat.BowSet.bow(state.hammer)) {
				// (their heavy impact where it lands)
				com.jaymospowers.combat.HammerSet.impact(player, target);
			}
			EnchantmentHelper.doPostAttackEffectsWithItemSource(level, target, source, weapon);
			if (!weapon.isEmpty() && weapon.isDamageableItem()) {
				weapon.hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
			}
			if (target instanceof ServerPlayer victim) {
				// (a blow taken fills the evasive meter)
				Fighting.fillEvasive(victim);
			}
			// the flinch, through the poise (a mob's poise takes the first few; a player winding up a riposte trades)
			int stun = Fighting.stunTicks(target, heavy ? HEAVY_STUN : LIGHT_STUN);
			if (stun > 0) {
				Fighting.clashStun(target, stun);
			}
			Fighting.clashFeel(heavy ? "HEAVY" : "LIGHT", player, target, heavy ? HEAVY_STOP : LIGHT_STOP);
			sound(level, target, heavy, damage);
			// (only a nudge: the string's next blow still reaches; the heavy's and the sets' throws are landedOn's)
			Vec3 away = new Vec3(target.getX() - player.getX(), 0.0, target.getZ() - player.getZ());
			away = away.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, player.getYRot()) : away.normalize();
			Vec3 nudge = Fighting.steady(target) ? Vec3.ZERO : away.scale(NUDGE);
			target.setDeltaMovement(moving.x * 0.5 + nudge.x, Math.min(target.getDeltaMovement().y, Math.max(moving.y, 0.0)), moving.z * 0.5 + nudge.z);
			target.syncVelocity = true;
			Fighting.landedOn(player, target, state.variant, damage);
			// (Andy's Kingdom Come pick t2) a lesson counts steered blows and finishers on its trainer
			com.jaymospowers.combat.Coaching.struck(player, target, state.steer, finisher);
			Combos.landed(player, target, state.steer, finisher, ended);
			if (state.variant >= Fighting.FOURTH && !heavy) {
				finisherThrow(player, target);
			}
			return true;
		} finally {
			com.jaymospowers.combat.Blows.hilt(null, null);
			Fighting.hitDone();
		}
	}

	/**
	 * The finisher's throw (Andy, 2026-12-17: "it just knocksback or ragdolls anyone significantly weaker", then, on the
	 * ragdoll picks: "heavy enough weapons or more powerful characters (might stat) do it more often and on their finisher
	 * knockback", one rule for both). Whoever has any chance at all of throwing this foe limp ({@code HeavyBlows#chance}: the
	 * weapon's heft and their Might over the foe's) knocks it back as a heavy does, 1 to 3 blocks by Might, and rolls that
	 * chance to throw it limp instead ({@code HeavyBlows#throwLimp}); anyone else only nudges it, as every blow does. Nothing
	 * for one thrown just now ({@link Fighting#steady}). A held heavy finisher keeps the heavy's own throw.
	 */
	private static void finisherThrow(ServerPlayer player, LivingEntity target) {
		if (!target.isAlive() || Fighting.steady(target) || com.jaymospowers.combat.HeavyBlows.chance(player, target) <= 0.0F) {
			return;
		}
		Vec3 away = com.jaymospowers.combat.HeavyBlows.away(player, target);
		com.jaymospowers.core.HitStop.release(target);
		if (com.jaymospowers.combat.HeavyBlows.rolls(player, target) && com.jaymospowers.combat.HeavyBlows.throwLimp(player, target, away)) {
			return;
		}
		// (as a heavy that doesn't floor: the stronger stagger, and the push back on its feet)
		if (target.level() instanceof ServerLevel level) {
			com.jaymospowers.combat.Stagger.heavy(level, target, player, 0);
		}
		Vec3 pushed = away.scale(com.jaymospowers.combat.HeavyBlows.pushSpeed(player));
		target.setDeltaMovement(pushed.x, target.getDeltaMovement().y, pushed.z);
		target.syncVelocity = true;
	}

	// ---- steering ---------------------------------------------------------------------------------------------------

	/**
	 * The place ({@link Steer}: W 0, A 1, D 2, S 3) {@code player}'s blow is steered to, while it's being started or under
	 * way; -1 for a blow with no key, the finisher, or none. {@link StringPicks} throws that place's pick.
	 */
	public static int steeredPlace(Player player) {
		if (!(player instanceof ServerPlayer server)) {
			return -1;
		}
		State state = STATES.get(server.getUUID());
		if (state == null || !Steer.key(state.steer) || !state.starting && state.start == Long.MIN_VALUE) {
			return -1;
		}
		return state.steer;
	}

	/** W, A and D carry {@code player} a short step their way as the blow starts ({@link Steer#STEP}); S and no key, none. */
	private static void steerStep(ServerPlayer player, int steer) {
		float turn = switch (steer) {
			case Steer.W -> 0.0F;
			case Steer.A -> -90.0F;
			case Steer.D -> 90.0F;
			default -> Float.NaN;
		};
		if (Float.isNaN(turn) || !player.onGround() || com.jaymospowers.combat.Sides.of(player) != com.jaymospowers.combat.Sides.NONE) {
			// (a flicked side's blow takes no sideways step: the side is the mouse's, not the feet's)
			return;
		}
		Vec3 way = Vec3.directionFromRotation(0.0F, player.getYRot() + turn);
		player.push(way.x * Steer.STEP, 0.0, way.z * Steer.STEP);
		player.syncVelocity = true;
	}

	/** How it sounds as it lands: quieter and higher the less it does ({@link Fighting#HIT_VOLUME}), a heavy's thud whole. */
	private static void sound(ServerLevel level, LivingEntity target, boolean heavy, float damage) {
		float weight = heavy ? 1.0F : Mth.clamp(damage / Fighting.HIT_FULL_DAMAGE, Fighting.HIT_LEAST, 1.0F);
		level.playSound(null, target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(),
			heavy ? SoundEvents.PLAYER_ATTACK_KNOCKBACK : SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS,
			Fighting.HIT_VOLUME * weight, 1.0F + Fighting.HIT_LIGHT_PITCH * (1.0F - weight));
	}

	/**
	 * Who {@code player}'s blow takes in: the one locked onto, then the one aimed at, if in reach; then the rest in front
	 * within reach, most in front first, at most {@link #MOST_STRUCK}. A bystander the swing passes over
	 * ({@code combat.StrayBlows}) and, locked on, anyone but the locked foe ({@code combat.LockedSwings}) are left out.
	 */
	private static List<LivingEntity> targets(ServerPlayer player, int aimed, boolean around) {
		return targets(player, aimed, around, null);
	}

	/**
	 * As {@link #targets(ServerPlayer, int, boolean)}, taking in only those on the weapon's {@code path} ({@link SwingPath}; null:
	 * the old cone in front): the lock and the aim no longer pull a blow onto a foe off its path, and a sweep's are in the
	 * order it reaches them.
	 */
	private static List<LivingEntity> targets(ServerPlayer player, int aimed, boolean around, SwingPath.@Nullable Path path) {
		double reach = reach(player);
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		boolean anyway = around || path != null;
		java.util.function.Predicate<LivingEntity> inPath = e -> path == null || around || SwingPath.on(player, e, path, eye, look);
		List<LivingEntity> out = new ArrayList<>();
		LivingEntity locked = com.jaymospowers.core.LockOn.target(player);
		if (locked != null && fits(player, locked, eye, look, reach, anyway) && inPath.test(locked)) {
			out.add(locked);
		}
		if (aimed != NO_TARGET && player.level().getEntity(aimed) instanceof LivingEntity living && !out.contains(living)
			&& fits(player, living, eye, look, reach, anyway) && inPath.test(living) && com.jaymospowers.combat.LockedSwings.strikes(player, living)) {
			out.add(living);
		}
		List<LivingEntity> near = new ArrayList<>(player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(reach),
			e -> !out.contains(e) && fits(player, e, eye, look, reach, anyway) && inPath.test(e) && com.jaymospowers.combat.LockedSwings.strikes(player, e)
				&& !com.jaymospowers.combat.StrayBlows.spared(player, e)));
		near.sort((a, b) -> Double.compare(facing(b, eye, look), facing(a, eye, look)));
		for (LivingEntity e : near) {
			if (out.size() >= MOST_STRUCK) {
				break;
			}
			out.add(e);
		}
		if (path != null && path.shape() == SwingPath.Shape.SWEEP) {
			// (a sweep meets them in the order it goes round)
			out.sort((a, b) -> SwingPath.order(player, path, look, a, b));
		}
		return out;
	}

	/** How straight in front of {@code eye}'s {@code look} {@code e} stands (1 dead ahead). */
	private static double facing(LivingEntity e, Vec3 eye, Vec3 look) {
		Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
		return to.lengthSqr() < 1.0E-6 ? 1.0 : to.normalize().dot(look);
	}

	private static boolean fits(ServerPlayer player, LivingEntity target, Vec3 eye, Vec3 look, double reach, boolean around) {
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
		if (!around && to.lengthSqr() > 1.0E-4 && to.normalize().dot(look) < CONE_COS && !box.inflate(0.3).contains(eye.add(look.scale(Math.min(reach, to.length()))))) {
			return false;
		}
		return player.hasLineOfSight(target);
	}

	// ---- timing from the move data ----------------------------------------------------------------------------------

	/** A move's speed as a place in {@link #IMPACT} and {@link #RECOVERY}: quick 0, medium 1 (and unknown), heavy 2. */
	static int speed(MoveData.@Nullable Move move) {
		return move == null ? 1 : move.quick() ? 0 : move.heavy() ? 2 : 1;
	}

	/**
	 * The move {@code player}'s {@code blow}th blow (from 1) will be, before its set throws it, where that can be told
	 * ahead: the pick for its place in the string of a weapon Better Combat knows, a Z
	 * Fighter's picked move, a boxing style's picked punch. Null otherwise (the weapon's own string, a set's own choice):
	 * that blow then winds up at medium pace, and its recovery still goes by the move it turned out to be.
	 */
	static MoveData.@Nullable Move predict(ServerPlayer player, int blow, boolean fourth) {
		try {
			ItemStack held = player.getMainHandItem();
			if (!held.isEmpty()) {
				List<String> attacks = BetterCombatClash.attacks(held);
				int own = BetterCombatClash.own(held);
				if (own <= 0) {
					return null;
				}
				String group = MoveData.betterCombat(attacks.subList(0, own));
				Integer picked = group == null ? null : StringPicks.picked(player, held, blow, fourth, attacks.size());
				int keyed = fourth ? -1 : steeredPlace(player);
				if (group != null && picked == null && keyed >= 0) {
					// (steered and left on default: the swing of the key's shape, Steer; a stock one has no move data)
					Steer.Shaped shaped = BetterCombatClash.steered(held, keyed);
					picked = shaped == null || shaped.index() < 0 ? null : shaped.index();
				}
				return group != null && picked != null && picked < own ? MoveData.move(group, picked) : null;
			}
			String kind = StringPicks.activeKind(player);
			if (kind.equals(StringPicks.ZFIGHTER)) {
				Integer move = StringPicks.zPicked(player, blow, fourth, com.jaymospowers.power.zfighter.ZFighterCombo.pickableMoves(player));
				return move == null ? null : MoveData.move("zfighter_bare", move);
			}
			com.jaymospowers.boxing.Boxing.Style style = com.jaymospowers.boxing.Boxing.style(player);
			if (style != null && kind.equals(StringPicks.fistKind(style))) {
				com.jaymospowers.boxing.Boxing.Punch punch = StringPicks.fistPicked(player, style, blow, fourth);
				int keyed = fourth ? -1 : steeredPlace(player);
				if (punch == null && keyed >= 0) {
					punch = style.own(keyed);
				}
				MoveData.Group group = MoveData.group("boxing_" + style.id);
				return punch == null || group == null ? null : group.move(group.index("Boxing.Punch." + punch.name()));
			}
		} catch (RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't tell which move a blow will be; it goes at medium pace", e);
		}
		return null;
	}

	/** Whether {@code player} is in a blow of the string (till it lands). */
	public static boolean busy(ServerPlayer player) {
		State state = STATES.get(player.getUUID());
		return state != null && !state.landed && Fighting.blowStart(player) == state.start;
	}

	// ---- properties that move the body ------------------------------------------------------------------------------

	/** A sidestep move steps off the line as it starts, to the right. */
	private static void sidestep(ServerPlayer player) {
		Vec3 side = Vec3.directionFromRotation(0.0F, player.getYRot() + 90.0F);
		player.push(side.x * SIDESTEP, 0.0, side.z * SIDESTEP);
		player.syncVelocity = true;
	}

	/**
	 * Whether {@code player}'s blow lets {@code source} pass: a ducking move under a high blow, a hopping one over a low
	 * blow, in its active frames ({@link #ACTIVE_BEFORE} ticks before it lands until {@link #ACTIVE_AFTER} after).
	 */
	public static boolean evades(ServerPlayer player, DamageSource source) {
		State state = STATES.get(player.getUUID());
		if (state == null || state.move == null || state.start == Long.MIN_VALUE) {
			return false;
		}
		boolean ducking = state.move.has("ducking"), hopping = state.move.has("hopping");
		if (!ducking && !hopping) {
			return false;
		}
		long now = Fighting.clashNow(player);
		if (state.landed) {
			if (state.landedAt == Long.MIN_VALUE || now - state.landedAt > ACTIVE_AFTER) {
				return false;
			}
		} else if (Fighting.blowStart(player) != state.start || now < state.start + Fighting.blowImpact(player) - ACTIVE_BEFORE) {
			return false;
		}
		int line = com.jaymospowers.combat.GuardStances.line(player, source);
		return ducking && line == com.jaymospowers.combat.GuardStances.HIGH || hopping && line == com.jaymospowers.combat.GuardStances.LOW;
	}

	private static boolean allowDamage(LivingEntity entity, DamageSource source, float amount) {
		if (!(entity instanceof ServerPlayer player) || STATES.isEmpty() || !(source.getEntity() instanceof LivingEntity attacker)
			|| source.getDirectEntity() != attacker || attacker == player || !evades(player, source)) {
			return true;
		}
		// (it passes over or under: a whiff, heard)
		player.level().playSound(null, player.getX(), player.getY() + 0.5, player.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE, attacker.getSoundSource(),
			0.8F, 0.8F);
		return false;
	}

	// ---- cancels and links ------------------------------------------------------------------------------------------

	/** A blow of {@code player}'s was cut short (a dash, a dodge, a stun): no click kept for later follows it. */
	public static void dropBuffered(ServerPlayer player) {
		State state = STATES.get(player.getUUID());
		if (state != null) {
			state.buffered = NO_TARGET;
			state.bufferedAt = -1L;
			state.early = false;
		}
	}

	/** Where in a blow {@code player} is just now. */
	public static Window window(ServerPlayer player) {
		State state = STATES.get(player.getUUID());
		if (state == null || state.start == Long.MIN_VALUE) {
			return Window.NONE;
		}
		long now = Fighting.clashNow(player);
		if (!state.landed) {
			if (Fighting.blowStart(player) != state.start) {
				return Window.NONE;
			}
			return Fighting.heavyUnderWay(player) || now < state.start + Fighting.blowImpact(player) - ACTIVE_BEFORE
				? Window.WIND_UP : Window.ACTIVE;
		}
		return now < Fighting.blowReady(player) ? Window.RECOVERY : Window.NONE;
	}

	/** Whether a link may go from {@code player}'s blow just now: in its recovery, after a blow that landed on someone. */
	public static boolean linkable(ServerPlayer player) {
		State state = STATES.get(player.getUUID());
		return state != null && state.struck > 0 && window(player) == Window.RECOVERY;
	}

	/** After an ability cut into the string: it keeps its place for the next click, a while longer than a pause would allow. */
	public static void keep(ServerPlayer player) {
		State state = STATES.get(player.getUUID());
		if (state != null && state.index >= 0) {
			state.keptUntil = player.level().getGameTime() + KEEP_TICKS;
		}
	}

	/**
	 * A move cuts {@code player}'s blow to go itself (an ability worked into the string): in its wind-up or its recovery, not
	 * as it comes out. A blow on its way in is drawn back (nothing of it lands), the wait before the next blow is gone, and
	 * the string keeps its place, so the next click throws its next blow. True if the move may go now (also with no blow
	 * under way); false, and nothing done, while the blow is coming out.
	 */
	public static boolean cancelInto(ServerPlayer player) {
		Window window = window(player);
		if (window == Window.ACTIVE) {
			return false;
		}
		State state = STATES.get(player.getUUID());
		if (window == Window.WIND_UP) {
			Fighting.daze(player, 0);
		}
		if (state != null && window != Window.NONE) {
			Fighting.blowOver(player, state.start);
			Fighting.readyAt(player, Fighting.clashNow(player));
			state.landed = true;
			state.start = Long.MIN_VALUE;
		}
		return true;
	}
}
