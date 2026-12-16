package com.jaymospowers.compat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Carry;
import com.jaymospowers.core.OutOfPlay;
import com.jaymospowers.core.finisher.Finishers;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Combo Clash (HanHoYoung, "Combo Clash" by HanHoYoung; all rights reserved, shipped as its unmodified jar in this free
 * pack, which its licence allows with that credit on the pack page; nothing of it is copied here). Andy (2026-11-27):
 * "This is pretty much the EXACT combat system i am after ... I'd like dodges and 4 hit strings especially." Its combat
 * mode (its own key) gives the 4-hit M1 strings, uppercuts, downslams, block, perfect block, dashes and the evasive.
 * <p>
 * This side keeps its strings out of the hands of anyone who can't fight just now: someone downed or out cold, carried,
 * fainting, tied hand and foot, black while a new life is made ({@link OutOfPlay}), or crippled off their feet
 * ({@link Finishers#helpless}). It says so through Combo Clash's public M1 hook ({@code com.comboclash.api.ComboAPI},
 * {@code registerM1Hook}), reached by reflection, so nothing breaks when Combo Clash isn't installed. The client side
 * ({@code client.compat.ComboClashClient}) also turns its combat mode off for them, and steps our own swings, Alt dodge
 * and poses aside while it's on.
 * <p>
 * Andy (2026-11-28): "their dash was too long, the dash i want should be quick and short, and holding the button should
 * extend it into the long roll". Its dash is cut to {@link #DASH_TICKS} ticks at {@link #DASH_SCALE} of its speed (about
 * 2.3 blocks, where its own went nearly 5), the tick it starts and before it moves anyone; It's the air's alone now: on the
 * ground Alt is our own dodge ({@code stamina.Dodge}, {@link #dodged}).
 * <p>
 * Andy, the same day: "i like everything about except the air combos ... along with or enemy step for air combat". Its
 * air game is ours ({@code CombatManagerMixin}): every blow of its string counts as one on the ground (no hover in the
 * air, no air string, no downslam), its uppercut a plain blow ({@link #variant}; the launcher is a held blow with Jump held, {@link #landed}), and up
 * there the attack key is vanilla's and our air combo's (juggle, slam, enemy step; {@code ComboClashClient}). And "there
 * should also be ways to cancel your string into combos using moves": a move made mid-string cuts it ({@link #giveWay}).
 * <p>
 * Andy (2026-11-29): "the 4th hit should no longer knockback, instead the heavy attacks should knockback, meaning the
 * combo now infinitely loops through all your character's applicable combat animations". Its fourth blow only nudges
 * the foe as the others do ({@link #FINISHER_ALONG}, {@link #FINISHER_UP}) and is followed at the string's own pace, with
 * no finisher's wait ({@link #started}), so the string goes round and round. A held blow (a heavy, red) staggers the foe
 * and pushes it back by the player's Might, and throws it back as a ragdoll ({@link #HEAVY_ALONG}) only when it interrupts
 * the foe's own heavy or catches it getting up ({@code combat.HeavyBlows}), whoever throws it; with Jump held too it's the
 * launcher, for everyone ({@link #landed}, {@code mortal.AirCombo#launcher}). "Dashes used to start or mid combo cancel the
 * cooldown and hit recovery, so you can chain them together": a dash mid-swing ends the swing and goes, the string
 * keeping its place ({@link #beforeDash}), and a dash clears the wait before the next blow, the finisher's too
 * ({@link #afterDash}). The dash's own cooldown is {@link #DASH_COOLDOWN} ticks every way ("make it 30 standard"),
 * {@link #STRING_DASH_COOLDOWN} inside a string ("shorten it in combo"). A Z Fighter's blows are his own martial-arts
 * moves ({@link #ownSwing}, {@code ZFighterCombo#clashSwing}), and their riders (a sweep's trip, a knee's pop, a hook
 * kick's pull) go through the foe's held knock ({@link #knock}). So are the rest of our move sets ({@link ClashMoveSet},
 * asked in order, {@link #addSets}): the Great Ape's swipes, Chrono's overclocked flurry, Webbed Fists, Boxing's styles,
 * the katana forms, Sword Technique and Better Combat's weapon swings.
 */
public final class ComboClashCompat {
	public static final String MOD_ID = "comboclash";
	/** Its dash, cut short: this many ticks, at this share of its speed. Its own is 5 ticks at 0.95 blocks a tick. */
	static final int DASH_TICKS = 3;
	static final double DASH_SCALE = 0.8;
	/** The length Combo Clash sets a fresh dash to (a dash at this is one it has only just started). */
	private static final int CLASH_DASH_TICKS = 5;
	/**
	 * Its fourth blow's throw (blocks a tick along, up), and what each level of Knockback adds along: no more than its other
	 * blows' nudge. Its own: 1.45, 0.42, 0.45.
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
	/** The dash's cooldown (ticks): every way, and inside a string. Its own was 50 forward or back, 30 to the side. */
	public static final int DASH_COOLDOWN = 30, STRING_DASH_COOLDOWN = 12;
	/** A string is still going this long after its last blow (Combo Clash's own reset, {@code CombatTimings.M1_RESET}). */
	static final int STRING_TICKS = 26;
	/** A blow started this soon after a forward dash is thrown out of it (a Z Fighter's running jump kick). */
	static final int DASH_BLOW_TICKS = 8;

	private static Method peek, giveWay;
	/**
	 * Its string's variants ({@code CombatManager.startM1}): 3 the fourth blow (the foe sent flying), 4 that blow with jump
	 * held (its uppercut), 5 that blow in the air (its downslam). Below 3, the first three blows.
	 */
	public static final int FOURTH = 3, UPPERCUT = 4, DOWNSLAM = 5;
	/** Server: the player whose blow Combo Clash is starting just now ({@code CombatManagerMixin}), and when each last threw a jump finisher. */
	private static ServerPlayer starting;
	private static final java.util.Map<java.util.UUID, Long> JUMP_FINISHER = new java.util.HashMap<>();
	private static Field dashTicks, dashVec;
	/** Its state's string fields, for the dash cancel and the knock riders. */
	private static Field action, m1Ready, lastM1, dashReady, dashCooldown, heldKnock, m1Impact, lockUntil, actionStart, blocking,
		blockStart, perfectBlock;
	private static Object actionM1, actionNone;
	private static Method cancelAction, stunned, now, m1Interval;
	/** Server: whether the dash Combo Clash is working out just now is inside a string, and when each last dashed forward. */
	private static boolean dashInString;
	private static final java.util.Map<java.util.UUID, Long> DASHED_FORWARD = new java.util.HashMap<>();
	/** The variant of the blow being started ({@link #variant}), for {@link #ownSwing}. */
	private static int startingVariant;

	private ComboClashCompat() {
	}

	/** Whether {@code player} can't throw a blow just now (both sides use it). */
	public static boolean cantFight(Player player) {
		return OutOfPlay.is(player) || Carry.bound(player) || Finishers.incapacitated(player);
	}

	public static void init() {
		if (!FabricLoader.getInstance().isModLoaded(MOD_ID)) {
			return;
		}
		com.jaymospowers.combat.CombatStance.init();
		com.jaymospowers.combat.Tempo.init();
		// (Hellish Quart picks) a blow this close to landing as its striker falls still lands (combat.Afterblow)
		com.jaymospowers.combat.Afterblow.clock(p -> {
			Swing swing = SWINGS.get(p.getUUID());
			return swing == null || swing.charging ? -1L : swing.landsAt;
		});
		addSets();
		try {
			Class<?> api = Class.forName("com.comboclash.api.ComboAPI");
			Class<?> hook = Class.forName("com.comboclash.api.ComboAPI$M1Hook");
			InvocationHandler handler = (proxy, method, args) -> {
				if (method.getName().equals("allowed") && args != null && args.length == 1 && args[0] instanceof Player player) {
					// (Reason's own engine throws the string's blows: Combo Clash starts none of its own, combat.strings.StringEngine)
					return !com.jaymospowers.combat.strings.StringEngine.on() && !cantFight(player)
						&& !com.jaymospowers.power.chrono.ChronoFlow.stunned(player);
				}
				if (method.getName().equals("damage") && args != null && args.length == 4 && args[0] instanceof ServerPlayer player
					&& args[1] instanceof LivingEntity target && args[2] instanceof Integer variant && args[3] instanceof Float damage) {
					return damage(player, target, variant, damage);
				}
				if (method.getName().equals("landed") && args != null && args.length == 4 && args[0] instanceof ServerPlayer player
					&& args[1] instanceof LivingEntity target && args[2] instanceof Integer variant) {
					landed(player, target, variant, args[3] instanceof Float damage ? damage : 0.0F);
					return null;
				}
				if (method.isDefault()) {
					return InvocationHandler.invokeDefault(proxy, method, args);
				}
				return objectMethod(proxy, method, args);
			};
			Object m1Hook = Proxy.newProxyInstance(hook.getClassLoader(), new Class<?>[] {hook}, handler);
			api.getMethod("registerM1Hook", hook).invoke(null, m1Hook);
			giveWay = api.getMethod("giveWay", ServerPlayer.class);
		} catch (ReflectiveOperationException | LinkageError | IllegalArgumentException e) {
			JaymosPowers.LOGGER.warn("Couldn't reach Combo Clash's M1 hook (a newer Combo Clash?)", e);
		}
		try {
			peek = Class.forName("com.comboclash.combat.CombatManager").getMethod("peek", LivingEntity.class);
			Class<?> state = Class.forName("com.comboclash.combat.CombatState");
			dashTicks = state.getField("dashTicks");
			dashVec = state.getField("dashVec");
			anim = Class.forName("com.comboclash.combat.CombatManager").getMethod("anim", LivingEntity.class, String.class);
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosPowers.LOGGER.warn("Couldn't reach Combo Clash's dash (a newer Combo Clash?); it keeps its own length", e);
			return;
		}
		try {
			Class<?> state = Class.forName("com.comboclash.combat.CombatState");
			action = state.getField("action");
			m1Ready = state.getField("m1Ready");
			lastM1 = state.getField("lastM1");
			dashReady = state.getField("dashReady");
			dashCooldown = state.getField("dashCooldown");
			heldKnock = state.getField("heldKnock");
			m1Impact = state.getField("m1Impact");
			lockUntil = state.getField("lockUntil");
			actionStart = state.getField("actionStart");
			blocking = state.getField("blocking");
			blockStart = state.getField("blockStart");
			perfectBlock = Class.forName("com.comboclash.combat.CombatConfig").getField("perfectBlock");
			cancelAction = state.getMethod("cancelAction");
			stunned = state.getMethod("stunned", long.class);
			actionM1 = Class.forName("com.comboclash.combat.CombatState$Action").getField("M1").get(null);
			actionNone = actionM1.getClass().getField("NONE").get(null);
			now = Class.forName("com.comboclash.combat.CombatManager").getMethod("now", LivingEntity.class);
			m1Interval = Class.forName("com.comboclash.combat.CombatManager").getMethod("m1Interval", LivingEntity.class);
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosPowers.LOGGER.warn("Couldn't reach Combo Clash's string (a newer Combo Clash?); dashes won't cancel blows", e);
			action = null;
			heldKnock = null;
		}
		try {
			Class<?> manager = Class.forName("com.comboclash.combat.CombatManager");
			Class<?> state = Class.forName("com.comboclash.combat.CombatState");
			stateOf = manager.getMethod("state", LivingEntity.class);
			now = manager.getMethod("now", LivingEntity.class);
			evasiveMeter = state.getField("evasive");
			evasivePerHit = Class.forName("com.comboclash.combat.CombatConfig").getField("evasivePerHit");
			try {
				clashStun = manager.getMethod("stun", LivingEntity.class, int.class, String.class);
				clashBlock = manager.getMethod("block", ServerPlayer.class, boolean.class);
			} catch (NoSuchMethodException e) {
				JaymosPowers.LOGGER.warn("Couldn't reach Combo Clash's stun (a newer Combo Clash?); a mob's blow won't spoil a swing", e);
			}
			Method method = manager.getDeclaredMethod("evasive", ServerPlayer.class, state, long.class);
			method.setAccessible(true);
			evade = method;
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			evasiveLost(new RuntimeException(e));
		}
		if (action != null && stateOf != null && now != null) {
			// (the Within) Reason's strings run on our own engine, which keeps its blows in Combo Clash's state as its own
			// string did, so everything here that reads that state (heavies, feints, dashes, flinches) works on them
			com.jaymospowers.combat.strings.StringEngine.init();
		}
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			JUMP_FINISHER.remove(handler.player.getUUID());
			DASHED_FORWARD.remove(handler.player.getUUID());
			HELD_DOWN.remove(handler.player.getUUID());
			LAUNCH_ASKED.remove(handler.player.getUUID());
			SWINGS.remove(handler.player.getUUID());
			OWNERS.remove(handler.player.getUUID());
			STRING_BLOWS.remove(handler.player.getUUID());
			FINISHING.remove(handler.player.getUUID());
		});
		// before its own end of tick, which moves the dasher
		ServerTickEvents.END_SERVER_TICK.addPhaseOrdering(EARLY, Event.DEFAULT_PHASE);
		ServerTickEvents.END_SERVER_TICK.register(EARLY, server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (peek == null) {
					return;
				}
				shortenDash(player);
				heldTick(player);
			}
		});
		net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay().register(Held.TYPE, Held.CODEC);
		net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.registerGlobalReceiver(Held.TYPE, (payload, ctx) -> {
			if (payload.down()) {
				HELD_DOWN.add(ctx.player().getUUID());
			} else {
				HELD_DOWN.remove(ctx.player().getUUID());
			}
		});
		net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay().register(Launch.TYPE, Launch.CODEC);
		net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.registerGlobalReceiver(Launch.TYPE, (payload, ctx) -> launchAsked(ctx.player()));
	}

	// ---- held blows and lunges ----

	/**
	 * Andy (2026-11-29): "hold click should have other functionality across the board" and "the held versions should be
	 * unblockables (red) and the lunges yellow". The client says when the attack key goes down and up in combat mode
	 * ({@link Held}); a blow (one of our move sets', or Combo Clash's own) with it still down {@link #HOLD_TICKS} into the swing turns held: its
	 * wind-up lengthens by {@link #HELD_EXTRA} ticks, and as it lands no guard or block stops it and
	 * it can't be parried, only dodged ({@link #beforeHit}). Its red star shows only as it comes out ({@link #release}), not as
	 * the charge starts: Andy (2026-12-02) "the red glint should appear right before the attack comes out ... not at the
	 * beginning. so the timings can get very unpredictable from skilled players". The set decides what else a held blow does
	 * ({@code ZFighterCombo#clashHeld}). A blow thrown out of a forward dash (a lunge) shows a yellow star and goes through
	 * a plain block, though a parry in its window still meets it. Andy (2026-11-29): a held blow throws the foe back
	 * ({@link #HEAVY_ALONG}). The launcher is Shift + attack now ({@link Launch}), not Jump held with a heavy.
	 */
	public record Held(boolean down) implements net.minecraft.network.protocol.common.custom.CustomPacketPayload {
		public static final Type<Held> TYPE = new Type<>(JaymosPowers.id("combo_clash_held"));
		public static final net.minecraft.network.codec.StreamCodec<io.netty.buffer.ByteBuf, Held> CODEC =
			net.minecraft.network.codec.ByteBufCodecs.BOOL.map(Held::new, Held::down);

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
	/** How far round the striker a block is looked for as a held blow or a lunge lands (blocks). */
	static final double BLOCK_SEARCH = 9.0;
	private static final java.util.Set<java.util.UUID> HELD_DOWN = new java.util.HashSet<>();

	/**
	 * Client → server: Shift and a click came together, in combat mode on the ground (Andy, 2026-12-12: "change the launcher
	 * to a buffered crouch (shift) + attack, like deepwoken does it, so there is an animated unique launcher attack per
	 * weapon or power"; the client keeps the 0.3 s buffer, {@code ComboClashClient#LAUNCHER_WINDOW}). Sent just before
	 * Combo Clash's own click, so the blow it starts next is the launcher; sent as Shift goes down just after a click, the
	 * blow under way turns into it if it hasn't landed ({@link #launchAsked}).
	 */
	public record Launch() implements net.minecraft.network.protocol.common.custom.CustomPacketPayload {
		public static final Type<Launch> TYPE = new Type<>(JaymosPowers.id("combo_clash_launch"));
		public static final net.minecraft.network.codec.StreamCodec<io.netty.buffer.ByteBuf, Launch> CODEC =
			net.minecraft.network.codec.StreamCodec.unit(new Launch());

		@Override
		public Type<Launch> type() {
			return TYPE;
		}
	}

	/** Whether the blow {@link #ownSwing} is starting now was asked for as the launcher. */
	private static boolean startingLaunch;
	/** When each player last asked for the launcher with no blow to turn (game time): the next blow started soon after is it. */
	private static final java.util.Map<java.util.UUID, Long> LAUNCH_ASKED = new java.util.HashMap<>();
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
			if (com.jaymospowers.combat.Launchers.ready(player)) {
				// its own motion takes over from the blow's: the set that threw that one stops drawing it first (the Great
				// Ape's pose is the same one his swipe was drawn with)
				Owned owned = OWNERS.remove(player.getUUID());
				if (owned != null) {
					owned.set().cancelled(player);
				}
				com.jaymospowers.combat.Launchers.play(player, toLand);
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
		com.jaymospowers.combat.AttackTells.tellYellow(player.level(), player, Math.max(1, toLand));
	}

	/** A blow of one of our move sets under way: when it started (Combo Clash's clock), and whether it's held or a lunge. */
	private static final class Swing {
		final long started;
		final boolean lunge;
		boolean held;
		/** Thrown with Shift (or turned by a Shift just after the click): the launcher ({@link Launch}). */
		boolean launch;
		/** A heavy still wound up (the key not yet let go), since when, and how long after it lands the next blow may go. */
		boolean charging;
		long chargedAt, gap;
		/** The swing's start (game time), its own ticks to the blow, and whether it has been let go (it's not caught again). */
		long start;
		int impact;
		boolean let;
		/** Wound up, a dash carried it along: when (game time; -1 none). It goes as that comes to a stop. */
		long dashedAt = -1L;
		/** The dash being worked out just now is this heavy's: its blow is set aside till the dash has gone. */
		boolean setAside;
		/** That dash was Combo Clash's own, whose clip takes the place of the swing's. */
		boolean airDash;
		/** A riposte ({@code combat.Tempo}): quicker, and nothing spoils its wind-up. */
		boolean riposte;
		/** Whether the swing has been heard ({@link #swingArm}): it waits on the let-go of a held blow. */
		boolean swung;
		/** Combo Clash's own swing sound for this blow, kept back till then ({@link #swingSound}), and its volume and pitch. */
		net.minecraft.sounds.@org.jspecify.annotations.Nullable SoundEvent whoosh;
		float whooshVolume, whooshPitch;
		/** When its blow lands (game time), for an afterblow ({@code combat.Afterblow}). */
		long landsAt = -1L;

		Swing(long started, boolean lunge) {
			this.started = started;
			this.lunge = lunge;
		}
	}

	private static final java.util.Map<java.util.UUID, Swing> SWINGS = new java.util.HashMap<>();
	/** Blocks held down for the blow landing just now (put back as it's done), and whether the striker was tagged. */
	private static final java.util.List<Object> LIFTED = new java.util.ArrayList<>();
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

	/** Whether {@code player}'s blow under way is a lunge (out of a forward dash). */
	public static boolean lunge(ServerPlayer player) {
		Swing swing = SWINGS.get(player.getUUID());
		return swing != null && swing.lunge;
	}

	/** Combo Clash just started a blow on {@code player} (one of our move sets', or its own); {@code lunge}, out of a dash. */
	private static void swingStarted(ServerPlayer player, boolean lunge) {
		if (action == null) {
			return;
		}
		try {
			Object state = peek.invoke(null, player);
			if (state == null) {
				return;
			}
			long at = (long)now.invoke(null, player);
			Swing swing = new Swing(at, lunge);
			swing.riposte = riposting;
			SWINGS.put(player.getUUID(), swing);
			int impact = m1Impact.getInt(state);
			int duration = Math.max(impact, (int) (m1Ready.getLong(state) - at));
			// (the whoosh waits for the swing to go: a key still down then holds the blow wound up, and it's heard on the let-go; swingArm)
			com.jaymospowers.combat.Grounded.begin(player, Math.max(1, duration), false);
			if (HELD_DOWN.contains(player.getUUID()) && impact <= com.jaymospowers.combat.HeavyHold.CATCH) {
				// fast weapons/ripostes still give heldTick room to catch a held LMB before firing
				impact = com.jaymospowers.combat.HeavyHold.CATCH + 1;
				m1Impact.setInt(state, impact);
			}
			// (committed: no guard from here to its blow)
			com.jaymospowers.combat.Tempo.lockGuard(player, Math.max(1, impact) + 1, true);
			swing.landsAt = player.level().getGameTime() + Math.max(1, impact);
			// (Hellish Quart picks) back held as it starts: a blow at the legs coming in is slipped (combat.Footwork)
			com.jaymospowers.combat.Footwork.swung(player);
			com.jaymospowers.power.darktide.DarktidePower.stir(player);
			// (Hellish Quart picks) the first blow steps the way they hold, a feint step's real cut steps in (combat.StepBlows)
			com.jaymospowers.combat.StepBlows.swung(player, blowNumber(player), lunge);
			// (and the manner fought in steps around, rocks or lurches: combat.Manners)
			com.jaymospowers.combat.Manners.swung(player, blowNumber(player), lunge);
			if (lunge) {
				com.jaymospowers.combat.AttackTells.tellYellow(player.level(), player, Math.max(1, m1Impact.getInt(state)));
				// (the dash gives way to the dash attack's carry: combat.DashAttack)
				endDash(player, state);
				com.jaymospowers.combat.DashAttack.lunge(player);
			} else if (startingLaunch) {
				launch(player, swing, Math.max(1, m1Impact.getInt(state)));
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't follow Combo Clash's blow", e);
			action = null;
		}
	}

	/**
	 * Every tick, per player. Andy (2026-11-30): "heavy attacks should fire when released, and can be held up to 8s", "the hit
	 * should be held, gradually getting to the end of the windup animation, then firing the damage window". A blow with the key
	 * still down {@link HeavyHold#CATCH} ticks in slows where it is; with it down {@link #HOLD_TICKS} in it's a heavy (let go
	 * before that, it goes on as the plain blow it was). It waits wound up until the key is let go or for {@link #CHARGE_MOST},
	 * and the same motion runs on into its blow ({@link #release}). You can walk with it; a stun or a move ends it as it does
	 * any blow. The same day: "you should be able to dash with a heavy held, but it fires as you come to a stop": a dash
	 * carries it along ({@link #beforeDash}), and one let go during it goes as the dash, or the roll or flip it goes on
	 * into, ends ({@link #stopping}); one still held at the stop waits on for the key. It never goes, and its red star never
	 * shows, while the key is down (bar the {@link #CHARGE_MOST} cap). With Jump held too as it's let go it's the launcher.
	 */
	private static void heldTick(ServerPlayer player) {
		com.jaymospowers.combat.HeavyHold.Hold hold = player.getAttached(com.jaymospowers.combat.HeavyHold.HOLD);
		if (hold != null && (hold.released() >= 0L && player.level().getGameTime() - hold.released() - hold.left() > HOLD_OVER
			|| hold.released() < 0L && !SWINGS.containsKey(player.getUUID()))) {
			// its motion is long over: nothing after it is kept back
			player.removeAttached(com.jaymospowers.combat.HeavyHold.HOLD);
		}
		Swing swing = SWINGS.get(player.getUUID());
		if (swing == null || action == null) {
			return;
		}
		try {
			Object state = peek.invoke(null, player);
			if (state == null || action.get(state) != actionM1) {
				SWINGS.remove(player.getUUID());
				if (swing.launch) {
					// (a launcher that missed starts the string over too)
					restartString(player);
				}
				if (swing.charging) {
					// cut short: it isn't held any more
					player.removeAttached(com.jaymospowers.combat.HeavyHold.HOLD);
				}
				return;
			}
			long at = (long)now.invoke(null, player);
			long age = at - actionStart.getLong(state);
			int impact = m1Impact.getInt(state);
			if (age < impact) {
				com.jaymospowers.combat.Tempo.lockGuard(player, (int)(impact - age) + 1, true);
			}
			// (the launcher is a quick blow with its yellow star: the key held on doesn't wind it into a heavy)
			boolean down = HELD_DOWN.contains(player.getUUID()) && !swing.launch;
			if (!swing.charging) {
				if (!swing.let && down && age >= com.jaymospowers.combat.HeavyHold.CATCH && age < impact) {
					swing.charging = true;
					swing.impact = impact;
					swing.start = player.level().getGameTime() - age;
					swing.chargedAt = at;
					swing.gap = Math.max(0L, m1Ready.getLong(state) - (actionStart.getLong(state) + impact));
					player.setAttached(com.jaymospowers.combat.HeavyHold.HOLD, new com.jaymospowers.combat.HeavyHold.Hold(swing.start, impact, -1L, 0));
					wait(player, state, at, age, swing);
				} else if (age >= com.jaymospowers.combat.HeavyHold.CATCH) {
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
			boolean dashing = swing.dashedAt >= 0L && !stopping(player, state, swing.dashedAt);
			if (!dashing && (!down || at - swing.chargedAt >= CHARGE_MOST)) {
				release(player, state, swing, at, age);
			} else {
				wait(player, state, at, age, swing);
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't hold Combo Clash's blow", e);
			action = null;
		}
	}

	/**
	 * The held blow goes no nearer to landing this tick, and nothing follows it. The blow's committed step goes on too, so
	 * the view stays as narrow as it went for the blow while it's held (as in Vanilla+, Andy 2026-12-10: "your fov should
	 * stay focused while you have an attack charged"): it widened again once the step ran out under a long hold.
	 */
	private static void wait(ServerPlayer player, Object state, long at, long age, Swing swing) throws ReflectiveOperationException {
		m1Impact.setInt(state, (int)age + HELD_EXTRA);
		m1Ready.setLong(state, at + HELD_EXTRA + swing.gap);
		com.jaymospowers.combat.Grounded.extend(player, HELD_EXTRA + (int)swing.gap);
	}

	/**
	 * The swing is heard, Combo Clash's own whoosh and ours: as a plain blow goes, or as a held one is let go (Andy,
	 * 2026-12-11: holding a heavy "doesn't ... fire on release", as it does in Vanilla+). Both used to sound as the key
	 * went down, so a heavy seemed to go at once and its let-go was silent.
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
			player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), net.minecraft.sounds.SoundEvents.PLAYER_BREATH,
				net.minecraft.sounds.SoundSource.PLAYERS, tired ? 0.48F : 0.24F, tired ? 0.78F : 1.55F);
		}
		if (swing.whoosh != null) {
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), swing.whoosh, net.minecraft.sounds.SoundSource.PLAYERS,
				swing.whooshVolume, swing.whooshPitch);
		}
		com.jaymospowers.combat.FieryCombat.feedback(player, "swing", 1.0F);
	}

	/**
	 * From {@code CombatManagerMixin}: Combo Clash plays its swing sound as it starts {@code player}'s blow. It's kept for
	 * {@link #swingArm} when the blow is one we follow (true); otherwise it plays as ever (false).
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
	 * Whether the dodge {@code player} made at {@code dashedAt} is so near its stop that a heavy let go now lands as it comes to
	 * it: a dash not gone on into a roll by then, a roll as it's onto its feet, a flip turned. (A dash in the air, or one a
	 * backflip took over, goes by the clock.)
	 */
	private static boolean stopping(ServerPlayer player, Object state, long dashedAt) throws ReflectiveOperationException {
		long time = player.level().getGameTime();
		int lead = com.jaymospowers.combat.HeavyHold.RELEASE;
		com.jaymospowers.stamina.Dodge.Rolling roll = player.getAttached(com.jaymospowers.stamina.Dodge.ROLLING);
		if (roll == null || roll.start() < dashedAt) {
			return dashTicks.getInt(state) <= 0 && time - dashedAt >= DASH_STOP - lead;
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
	private static void release(ServerPlayer player, Object state, Swing swing, long at, long age) throws ReflectiveOperationException {
		Owned owned = OWNERS.get(player.getUUID());
		swing.charging = false;
		swing.let = true;
		// (a plain blow only lost the tick or two it was looked at)
		int left = swing.held ? com.jaymospowers.combat.HeavyHold.RELEASE
			: Math.max(1, swing.impact - com.jaymospowers.combat.HeavyHold.CATCH);
		if (owned == null && swing.airDash) {
			// Combo Clash's own clip gave way to the dash's: the same one again, from the start of its wind-up
			left = Math.max(1, swing.impact);
			player.removeAttached(com.jaymospowers.combat.HeavyHold.HOLD);
			Object moveset = state.getClass().getField("moveset").get(state);
			if (anim != null && moveset != null) {
				anim.invoke(null, player, moveset.getClass().getMethod("clip", int.class).invoke(moveset, state.getClass().getField("variant").getInt(state)));
			}
		} else {
			player.setAttached(com.jaymospowers.combat.HeavyHold.HOLD,
				new com.jaymospowers.combat.HeavyHold.Hold(swing.start, swing.impact, player.level().getGameTime(), left));
		}
		m1Impact.setInt(state, (int)age + left);
		swing.landsAt = player.level().getGameTime() + left;
		m1Ready.setLong(state, at + left + swing.gap);
		swingArm(player, swing);
		com.jaymospowers.combat.Grounded.begin(player, Math.max(1, left + (int)swing.gap), false);
		lockUntil.setLong(state, Math.max(lockUntil.getLong(state), at + left));
		if (swing.held) {
			// the one red star, just before the blow comes out, held till it lands
			com.jaymospowers.combat.AttackTells.tell(player.level(), player, true, left);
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
	 * From {@code CombatManagerMixin}, as Combo Clash's blow of {@code player}'s lands: a held one goes through every
	 * guard, block and parry (it's tagged {@code Guard.UNBLOCKABLE_TAG} and {@code Guard.UNPARRYABLE_TAG}, and Combo Clash's
	 * block is let down for it); a lunge goes through a plain block (tagged unblockable), not a parry in its window. Then
	 * the set's own reach (a Verdant's stretch) lands its blow.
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
		if (!swing.held && !swing.lunge && !swing.launch) {
			reach(player);
			return;
		}
		taggedBlock = player.addTag(com.jaymospowers.combat.Guard.UNBLOCKABLE_TAG);
		taggedParry = swing.held && player.addTag(com.jaymospowers.combat.Guard.UNPARRYABLE_TAG);
		try {
			if (action != null) {
				long at = (long)now.invoke(null, player);
				int window = perfectBlock.getInt(null);
				for (LivingEntity near : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(BLOCK_SEARCH), e -> e != player)) {
					Object state = peek.invoke(null, near);
					if (state == null || !blocking.getBoolean(state)) {
						continue;
					}
					if (!swing.held && at - blockStart.getLong(state) <= window) {
						// a parry in its window still meets a lunge or the launcher
						continue;
					}
					blocking.setBoolean(state, false);
					LIFTED.add(state);
				}
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't let Combo Clash's block down for a held blow", e);
			action = null;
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

	/** From {@code CombatManagerMixin}, as that blow is done: the blocks go back up, the tags come off. */
	public static void afterHit(ServerPlayer player) {
		for (Object state : LIFTED) {
			try {
				blocking.setBoolean(state, true);
			} catch (ReflectiveOperationException | RuntimeException e) {
				JaymosPowers.LOGGER.warn("Couldn't put Combo Clash's block back", e);
			}
		}
		LIFTED.clear();
		if (taggedBlock) {
			player.removeTag(com.jaymospowers.combat.Guard.UNBLOCKABLE_TAG);
		}
		if (taggedParry) {
			player.removeTag(com.jaymospowers.combat.Guard.UNPARRYABLE_TAG);
		}
		taggedBlock = taggedParry = false;
		boolean landed = stringLanded;
		stringBlow = null;
		stringLanded = false;
		recover(player, landed);
	}

	/** Server: the player whose string blow is landing just now ({@code m1Hit}), and whether it met anyone. */
	private static @org.jspecify.annotations.Nullable ServerPlayer stringBlow;
	private static boolean stringLanded;
	/** Combo Clash's own stun ({@code CombatManager.stun}): its flinch, which cuts a blow under way short. */
	private static @org.jspecify.annotations.Nullable Method clashStun;

	/**
	 * {@code player}'s blow has landed ({@code met}: on someone, blocked or not) or missed: the recovery before the next
	 * ({@code combat.Tempo}). After a hit the guard is back a few ticks in; after a miss there's no guard and no dodge for
	 * all of it, and the mobs after them punish it.
	 */
	private static void recover(ServerPlayer player, boolean met) {
		if (action == null || peek == null) {
			return;
		}
		try {
			Object state = peek.invoke(null, player);
			if (state == null) {
				return;
			}
			boolean heavy = held(player);
			int recovery = met ? heavy ? com.jaymospowers.combat.Tempo.HEAVY_RECOVERY_HIT : com.jaymospowers.combat.Tempo.RECOVERY_HIT
				: heavy ? com.jaymospowers.combat.Tempo.HEAVY_RECOVERY_MISS : com.jaymospowers.combat.Tempo.RECOVERY_MISS;
			long at = (long)now.invoke(null, player);
			if (m1Ready.getLong(state) < at + recovery) {
				m1Ready.setLong(state, at + recovery);
			}
			if (action.get(state) == actionM1) {
				com.jaymospowers.combat.Grounded.extend(player, Math.max(1, (int) (m1Ready.getLong(state) - at)));
			}
			if (met) {
				com.jaymospowers.combat.Tempo.lockGuard(player, com.jaymospowers.combat.Tempo.GUARD_BACK, true);
			} else {
				// (Andy, 2026-12-01: a dash still cancels it, "cancelling windups and recoveries with dashes")
				com.jaymospowers.combat.Tempo.lockGuard(player, recovery, true);
				com.jaymospowers.combat.Tempo.punish(player);
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't set Combo Clash's recovery", e);
			action = null;
		}
	}

	/**
	 * {@code player} pressed the guard key mid wind-up ({@code combat.Tempo#FEINT_COST}): the swing is drawn back unthrown,
	 * for its feathers, and the guard is free at once (a hand with nothing that blocks raises Combo Clash's block). Too late
	 * (its release), not swinging, or short of feathers: nothing.
	 */
	public static void feint(ServerPlayer player) {
		if (action == null || peek == null || !com.jaymospowers.combat.CombatStance.on(player)) {
			return;
		}
		try {
			Object state = peek.invoke(null, player);
			if (state == null || action.get(state) != actionM1) {
				return;
			}
			long at = (long)now.invoke(null, player);
			if (at - actionStart.getLong(state) >= m1Impact.getInt(state) - com.jaymospowers.combat.Tempo.FEINT_LATE
				|| !com.jaymospowers.stamina.Feathers.spend(player, com.jaymospowers.combat.Tempo.FEINT_COST)) {
				return;
			}
			giveWay(player);
			cancelAction.invoke(state);
			ClashMoveSet owner = owner(player);
			SWINGS.remove(player.getUUID());
			player.removeAttached(com.jaymospowers.combat.HeavyHold.HOLD);
			if (owner != null) {
				owner.cancelled(player);
			}
			m1Ready.setLong(state, at + com.jaymospowers.combat.Tempo.FEINT_RECOVERY);
			com.jaymospowers.combat.Tempo.freeGuard(player);
			// (Hellish Quart picks) a side-stepping first blow feinted: the next is the feint step's real cut (combat.StepBlows)
			com.jaymospowers.combat.StepBlows.feinted(player);
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_NODAMAGE,
				net.minecraft.sounds.SoundSource.PLAYERS, 0.5F, 1.3F);
			if (!com.jaymospowers.combat.GuardKey.guards(player) && clashBlock != null) {
				clashBlock.invoke(null, player, true);
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't feint Combo Clash's blow", e);
			clashBlock = null;
		}
	}

	/** Combo Clash's block ({@code CombatManager.block}), raised after a feint by a hand with nothing that blocks. */
	private static @org.jspecify.annotations.Nullable Method clashBlock;

	/** Whether {@code player} is winding up a riposte just now (nothing spoils it). */
	private static boolean riposting(ServerPlayer player, Object state, long at) throws ReflectiveOperationException {
		Swing swing = SWINGS.get(player.getUUID());
		return swing != null && swing.riposte && action.get(state) == actionM1 && at - actionStart.getLong(state) < m1Impact.getInt(state);
	}

	/**
	 * {@code player} flinches ({@code combat.Tempo}): no attack for {@code FLINCH_ATTACK} ticks, no guard or dodge for
	 * {@code FLINCH_GUARD}. {@code spoiled}: the swing they were winding up is lost (Combo Clash's stun cuts it).
	 */
	private static void flinch(ServerPlayer player, Object state, long at, boolean spoiled) throws ReflectiveOperationException {
		if (m1Ready.getLong(state) < at + com.jaymospowers.combat.Tempo.FLINCH_ATTACK) {
			m1Ready.setLong(state, at + com.jaymospowers.combat.Tempo.FLINCH_ATTACK);
		}
		com.jaymospowers.combat.Tempo.lockGuard(player, com.jaymospowers.combat.Tempo.FLINCH_GUARD, spoiled);
		com.jaymospowers.combat.Tempo.lockDodge(player, com.jaymospowers.combat.Tempo.FLINCH_GUARD);
		if (spoiled) {
			com.jaymospowers.combat.Grounded.end(player);
			ClashMoveSet owner = owner(player);
			SWINGS.remove(player.getUUID());
			player.removeAttached(com.jaymospowers.combat.HeavyHold.HOLD);
			if (owner != null) {
				owner.cancelled(player);
			}
		}
	}

	/**
	 * {@code player} is dazed ({@code combat.Tempo#daze}): no attack for {@code ticks}, and a swing they were winding up is
	 * lost (a riposte's too: a daze isn't a flinch).
	 */
	public static void daze(ServerPlayer player, int ticks) {
		com.jaymospowers.combat.Grounded.end(player);
		if (action == null || peek == null) {
			return;
		}
		try {
			Object state = peek.invoke(null, player);
			if (state == null) {
				return;
			}
			long at = (long)now.invoke(null, player);
			if (action.get(state) == actionM1) {
				giveWay(player);
				cancelAction.invoke(state);
				ClashMoveSet owner = owner(player);
				SWINGS.remove(player.getUUID());
				player.removeAttached(com.jaymospowers.combat.HeavyHold.HOLD);
				if (owner != null) {
					owner.cancelled(player);
				}
			}
			if (m1Ready.getLong(state) < at + ticks) {
				m1Ready.setLong(state, at + ticks);
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't daze a player in Combo Clash", e);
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
		if (action == null || peek == null) {
			return false;
		}
		try {
			Object state = peek.invoke(null, player);
			if (state == null || action.get(state) != actionM1) {
				return false;
			}
			long at = (long)now.invoke(null, player);
			return at - actionStart.getLong(state) < m1Impact.getInt(state);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/** Whether a blow of {@code player}'s string is under way just now (server), its wind-up or its swing. */
	public static boolean swinging(ServerPlayer player) {
		if (action == null || peek == null) {
			return false;
		}
		try {
			Object state = peek.invoke(null, player);
			return state != null && action.get(state) == actionM1;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/** Whether {@code player} holds Combo Clash's block up just now (server). */
	public static boolean blocking(ServerPlayer player) {
		if (blocking == null || peek == null) {
			return false;
		}
		try {
			Object state = peek.invoke(null, player);
			return state != null && blocking.getBoolean(state);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/** Combo Clash's block, if {@code player} has it up, is knocked down ({@code combat.Bash}'s kick). True if it was up. */
	public static boolean breakBlock(ServerPlayer player) {
		if (!blocking(player)) {
			return false;
		}
		Method block = clashBlock;
		if (block != null) {
			try {
				block.invoke(null, player, false);
			} catch (ReflectiveOperationException | RuntimeException e) {
				JaymosPowers.LOGGER.warn("Couldn't knock Combo Clash's block down", e);
			}
		}
		return true;
	}

	/**
	 * {@code player} is stunned {@code ticks} ({@code combat.Bash}: a shove, bash or kick caught their attack): a swing they
	 * were winding up is lost, no blow for that long, and Combo Clash's own stun (its flinch; its evasive still breaks it).
	 */
	public static void stun(ServerPlayer player, int ticks) {
		daze(player, ticks);
		Method stun = clashStun;
		if (stun == null || !com.jaymospowers.combat.CombatStance.on(player)) {
			return;
		}
		try {
			stun.invoke(null, player, ticks, null);
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't stun a player in Combo Clash", e);
		}
	}

	/**
	 * A mob's blow landed on {@code player} (not blocked; {@code combat.Tempo}). A riposte's wind-up goes on; a blow in its
	 * release trades (both land, neither is spoiled); otherwise they flinch, and a swing they were winding up is spoiled.
	 */
	public static void struck(ServerPlayer player) {
		if (action == null || peek == null || landingOn(player) || !com.jaymospowers.combat.CombatStance.on(player)) {
			return;
		}
		try {
			Object state = peek.invoke(null, player);
			if (state == null) {
				return;
			}
			long at = (long)now.invoke(null, player);
			boolean swinging = action.get(state) == actionM1;
			if (swinging) {
				if (riposting(player, state, at)) {
					return;
				}
				if (at - actionStart.getLong(state) >= m1Impact.getInt(state) - 1) {
					// its release: a trade
					return;
				}
				if (com.jaymospowers.combat.HyperArmor.absorbs(player, actionStart.getLong(state))) {
					// (Andy, 2026-12-08) their armour carries them through it: the swing goes on
					return;
				}
			}
			Method stun = clashStun;
			if (stun != null) {
				stun.invoke(null, player, com.jaymospowers.combat.Tempo.FLINCH_GUARD, null);
			} else if (swinging) {
				giveWay(player);
				cancelAction.invoke(state);
			}
			flinch(player, state, at, swinging);
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't flinch a player in Combo Clash", e);
			clashStun = null;
		}
	}


	// ---- the blow landing: poise, and how loud it is ----

	/**
	 * Andy (2026-11-29): "tame the hit sounds and reactions. they are quite loud and dont scale with impact". Combo
	 * Clash's sounds for a blow landing are played at {@link #HIT_VOLUME} of their own, less again for a lighter blow
	 * (down to {@link #HIT_LEAST} of it for one that does little, all of it at {@link #HIT_FULL_DAMAGE} and over), a
	 * touch higher as they're lighter. Only a heavy (held) blow keeps its heavy thud and boom; any other, its fourth blow
	 * too, sounds as a plain blow does.
	 */
	public static final float HIT_VOLUME = 0.5F, HIT_LEAST = 0.3F, HIT_FULL_DAMAGE = 8.0F, HIT_LIGHT_PITCH = 0.2F;

	/** The blow Combo Clash is landing just now ({@code CombatManager.hit}): by whom, on whom, its damage, and whether held. */
	private static @org.jspecify.annotations.Nullable LivingEntity hitBy, hitOn;
	private static float hitDamage;
	/** How that foe was moving before the blow (kept till the next one lands, for {@link #landed}). */
	private static Vec3 hitMoving = Vec3.ZERO;

	/**
	 * Andy (2026-11-30): "they should get invulnerability from knockback for 5s after a knockback". Thrown back by a heavy
	 * blow, nothing knocks them back again for this long (ticks): no heavy, no blow of a string, no plain knockback
	 * ({@code KnockApartMixin}). The launcher still lifts them.
	 */
	public static final int STEADY_TICKS = 100;
	/** Server: until when (game time) each foe thrown back can't be knocked back again. */
	private static final java.util.Map<LivingEntity, Long> STEADY = new java.util.WeakHashMap<>();

	/** Whether {@code target} was thrown back so lately that nothing knocks it back ({@link #STEADY_TICKS}). */
	public static boolean steady(LivingEntity target) {
		if (STEADY.isEmpty()) {
			return false;
		}
		Long until = STEADY.get(target);
		return until != null && target.level().getGameTime() < until;
	}
	private static boolean hitHeavy, hitHeavyImpact;
	private static Method specDamage, specImpact;

	/** From {@code CombatManagerMixin}, as Combo Clash lands a blow ({@code spec}, its {@code HitSpec}) of {@code attacker}'s on {@code target}. */
	public static void hitting(LivingEntity attacker, LivingEntity target, Object spec) {
		float damage = HIT_FULL_DAMAGE;
		boolean heavyKind = true, heavyImpact = true;
		try {
			if (specDamage == null) {
				specDamage = spec.getClass().getMethod("damage");
				specImpact = spec.getClass().getMethod("impact");
			}
			damage = (float)specDamage.invoke(spec);
			String impact = String.valueOf(specImpact.invoke(spec));
			heavyKind = !impact.equals("LIGHT");
			heavyImpact = impact.equals("HEAVY");
		} catch (ReflectiveOperationException | RuntimeException e) {
			// (its full weight, then)
		}
		hitting(attacker, target, damage, heavyKind, heavyImpact);
	}

	/**
	 * From {@code combat.strings.StringEngine}, as a blow of {@code player}'s string lands on {@code target} for
	 * {@code damage}: what {@link #hitting(LivingEntity, LivingEntity, Object)} is told by Combo Clash's own hit, so the poise,
	 * the flinch, the sounds, the floor and the Killing Cleave go by it the same way. {@link #hitDone} after.
	 */
	public static void hittingOurs(ServerPlayer player, LivingEntity target, float damage) {
		boolean heavy = held(player);
		hitting(player, target, damage, heavy, heavy);
	}

	private static void hitting(LivingEntity attacker, LivingEntity target, float damage, boolean heavyKind, boolean heavyImpact) {
		if (attacker == stringBlow && target != attacker) {
			stringLanded = true;
		}
		hitBy = attacker;
		hitOn = target;
		hitMoving = target.getDeltaMovement();
		hitDamage = damage;
		hitHeavyImpact = heavyImpact;
		// a player's blow is heavy when it's held; anyone else's (a fighter's skill) by its own kind
		hitHeavy = attacker instanceof ServerPlayer player ? held(player) : heavyKind;
		if (attacker instanceof ServerPlayer player && target != attacker && held(player) && !launching(player)) {
			// a player's heavy (not the launcher): Kitchen's big-hit floor leaves it to landed, and whether it floors the foe
			// is seen now, before it lands and spoils the foe's own wind-up (combat.HeavyBlows)
			if (target instanceof net.minecraft.world.entity.Mob mob) {
				com.jaymospowers.power.web.KitchenCompat.heavyBlow(mob);
			}
			if (com.jaymospowers.combat.HeavyBlows.floors(target)) {
				FLOORS.put(target, target.level().getGameTime());
			} else {
				FLOORS.remove(target);
			}
			// the Killing Cleave (Kingdoms' perk): if this blow kills, it carries straight on into an execution
			com.jaymospowers.core.finisher.KillingCleave.striking(player, target);
		}
	}

	/** Server: the foes a player's heavy landing this tick (game time) floors ({@code combat.HeavyBlows#floors}). */
	private static final java.util.Map<LivingEntity, Long> FLOORS = new java.util.WeakHashMap<>();

	/** Whether the heavy landing now on {@code target} floors it ({@link #FLOORS}); asked once, as it lands. */
	private static boolean floors(LivingEntity target) {
		Long at = FLOORS.remove(target);
		return at != null && at == target.level().getGameTime();
	}

	/** From {@code CombatManagerMixin}, as that blow is done. */
	public static void hitDone() {
		hitBy = hitOn = null;
	}

	/**
	 * From {@code CombatManagerMixin}: Combo Clash would stagger {@code entity} for {@code ticks} (its flinch and stun); the
	 * ticks it gets, or -1 for none. For the foe of the blow landing now ({@code combat.Tempo}): a light blow of a player's
	 * string flinches a player only {@code FLINCH_GUARD} ticks (and no attack for longer), never one winding up a riposte;
	 * a mob's poise takes the blow ({@link com.jaymospowers.combat.ClashPoise}), twitches ({@link com.jaymospowers.core.HitReactions#twitch})
	 * and swings back, and the blow that breaks
	 * it flinches it {@code MOB_FLINCH} ticks and spoils its wind-up. Heavies stagger as Combo Clash has it.
	 */
	public static int stunTicks(LivingEntity entity, int ticks) {
		if (entity != hitOn || hitBy == null) {
			return ticks;
		}
		boolean light = hitBy == stringBlow && !hitHeavy;
		if (entity instanceof ServerPlayer victim) {
			if (action == null || peek == null) {
				return ticks;
			}
			try {
				Object state = peek.invoke(null, victim);
				if (state == null) {
					return ticks;
				}
				long at = (long)now.invoke(null, victim);
				if (riposting(victim, state, at)) {
					return -1;
				}
				if (action.get(state) == actionM1 && at - actionStart.getLong(state) < m1Impact.getInt(state) - 1
					&& com.jaymospowers.combat.HyperArmor.absorbs(victim, hitBy, actionStart.getLong(state))) {
					// (Andy, 2026-12-08) winding up in armour heavy enough to carry them through it: no flinch, no stun,
					// only the twitch that shows the blow landed (Andy, 2026-12-11)
					com.jaymospowers.core.HitReactions.twitch(victim, hitBy);
					return -1;
				}
				flinch(victim, state, at, action.get(state) == actionM1);
				return light ? com.jaymospowers.combat.Tempo.FLINCH_GUARD : ticks;
			} catch (ReflectiveOperationException | RuntimeException e) {
				JaymosPowers.LOGGER.warn("Couldn't flinch a player in Combo Clash", e);
				action = null;
				return ticks;
			}
		}
		if (!com.jaymospowers.combat.ClashPoise.absorbs(entity, hitBy, hitHeavy)) {
			if (entity instanceof net.minecraft.world.entity.Mob mob) {
				com.jaymospowers.combat.Tempo.spoil(mob);
			}
			return light ? com.jaymospowers.combat.Tempo.MOB_FLINCH : ticks;
		}
		if (entity instanceof net.minecraft.world.entity.Mob mob) {
			com.jaymospowers.combat.Tempo.answer(mob, hitBy);
		}
		// its poise took it: no stagger and its swing goes on, but it twitches, so the blow reads as landed (Andy, 2026-12-11:
		// "theres no hit feedback on a poise hit so the player thinks thayre doing no damage")
		com.jaymospowers.core.HitReactions.twitch(entity, hitBy);
		return -1;
	}


	/** Whether a Combo Clash blow is landing on {@code entity} right now (its poise answers for the flinch). */
	public static boolean landingOn(LivingEntity entity) {
		return entity == hitOn;
	}

	/** From {@code CombatManagerMixin}: the sound Combo Clash plays for the blow landing now, or null for none. */
	public static net.minecraft.sounds.@org.jspecify.annotations.Nullable SoundEvent hitSound(net.minecraft.sounds.SoundEvent sound) {
		if (hitHeavy || sound == net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_STRONG || sound == net.minecraft.sounds.SoundEvents.ANVIL_PLACE) {
			return sound;
		}
		// a blow that isn't heavy: its heavy thud is a plain one's, and no boom
		return sound == net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_KNOCKBACK ? net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_STRONG : null;
	}

	/** A plain blow's hit-stop as its clients feel it (Combo Clash's light one, ticks). */
	public static final int LIGHT_STOP = 2;

	/**
	 * From {@code CombatManagerMixin}: how long Combo Clash holds the one struck by the blow landing now (ticks). A player's
	 * heavy that isn't (its fourth blow, unheld) is held as long as a plain one, {@link #LIGHT_STOP}, which is what every
	 * client is told it was ({@link #hitKind}); before, the target was held 4 ticks while everyone saw 2.
	 */
	public static int holdTicks(int ticks) {
		return hitBy instanceof ServerPlayer && !hitHeavy && hitHeavyImpact ? Math.min(ticks, LIGHT_STOP) : ticks;
	}

	/**
	 * From {@code CombatManagerMixin}: the kind ({@code S2CHit.Kind}) every client is told the blow landing now was. A
	 * heavy one that isn't (its fourth blow, unheld) is told as a plain one, so the shakes and the camera kick go by how
	 * heavy the blow really is.
	 */
	@SuppressWarnings({"unchecked", "rawtypes"})
	public static Object hitKind(Object kind) {
		if (hitHeavy || !(kind instanceof Enum<?> e) || !e.name().equals("HEAVY")) {
			return kind;
		}
		try {
			return Enum.valueOf((Class)e.getDeclaringClass(), "LIGHT");
		} catch (IllegalArgumentException ex) {
			return kind;
		}
	}

	/** How loud (a share of its own) the blow landing now is ({@link #HIT_VOLUME}). */
	public static float hitVolume() {
		return HIT_VOLUME * weight();
	}

	/** How much higher the blow landing now sounds (a lighter one higher). */
	public static float hitPitch() {
		return HIT_LIGHT_PITCH * (1.0F - weight());
	}

	/** The blow landing now, from {@link #HIT_LEAST} (it does little) to 1 ({@link #HIT_FULL_DAMAGE} and over, or heavy). */
	private static float weight() {
		return hitHeavy ? 1.0F : net.minecraft.util.Mth.clamp(hitDamage / HIT_FULL_DAMAGE, HIT_LEAST, 1.0F);
	}

	/** Combo Clash's damage for {@code player}'s blow {@code variant} on {@code target}, as our move sets change it. */
	private static float damage(ServerPlayer player, LivingEntity target, int variant, float damage) {
		ClashMoveSet owner = owner(player);
		// (the Within: what the foe was doing as the blow came, for a stopping move's, combat.moves.MoveEffects)
		com.jaymospowers.combat.moves.MoveEffects.aimed(player, target);
		return owner == null ? damage : owner.damage(player, target, variant, damage, held(player));
	}

	/**
	 * Andy (2026-11-28): "there should also be ways to cancel your string into combos using moves". {@code player}'s
	 * string, if one is under way, gives way at once (its swing stops, nothing buffered follows), so a move made now
	 * plays clean: any power key, a combat art, the air combo's launcher, pull-up and enemy step. Nothing without Combo Clash.
	 */
	public static void giveWay(ServerPlayer player) {
		com.jaymospowers.combat.Grounded.end(player);
		if (giveWay == null) {
			return;
		}
		try {
			giveWay.invoke(null, player);
			// a swing cut short takes its star, and the cue of whoever it was coming at, with it (Crowd-Fights-Plan step 4)
			com.jaymospowers.combat.AttackTells.cancel(player);
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't cut Combo Clash's string short", e);
			giveWay = null;
		}
	}

	/**
	 * From {@code CombatManagerMixin}, as Combo Clash has started a blow on {@code player}: a fourth blow is followed at the
	 * string's own pace (Andy, 2026-11-29: "the combo now infinitely loops"), not after its finisher's wait.
	 */
	public static void started(ServerPlayer player) {
		if (action == null || m1Interval == null || startingVariant < FOURTH) {
			return;
		}
		try {
			Object state = peek.invoke(null, player);
			if (state == null || action.get(state) != actionM1) {
				return;
			}
			long ready = actionStart.getLong(state) + (int)m1Interval.invoke(null, player);
			if (m1Ready.getLong(state) > ready) {
				m1Ready.setLong(state, ready);
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't take Combo Clash's finisher wait off", e);
			m1Interval = null;
		}
	}

	/** From {@code CombatManagerMixin}: Combo Clash is starting a blow of {@code player}'s. */
	public static void starting(ServerPlayer player) {
		starting = player;
	}

	/**
	 * Andy (2026-11-29): "When z fighters enter a mode they get an extra attack per string. So super 1 is 5 hits then
	 * finisher, super 2 is 6 etc". From {@code CombatManagerMixin}: where Combo Clash's string stands ({@code index}, 0 to 3,
	 * 3 its fourth blow) for the blow it's starting on {@link #starting}. While the string is shorter than
	 * {@link #FOURTH} + 1 + the extra blows {@code player} has ({@code ZFighterCombo#clashExtraBlows}: a Z Fighter's mode,
	 * one a tier), its fourth is held back and thrown as one more light blow (its place stays at the fourth, so the next
	 * blow is asked again), and the finisher ends the longer string. A pause or a cut string starts the count again.
	 */
	public static int comboIndex(int index) {
		ServerPlayer player = starting;
		if (player == null) {
			return index;
		}
		java.util.UUID id = player.getUUID();
		int blows = index == 0 ? 1 : STRING_BLOWS.getOrDefault(id, index) + 1;
		STRING_BLOWS.put(id, blows);
		if (index == FOURTH && blows <= FOURTH + com.jaymospowers.power.zfighter.ZFighterCombo.clashExtraBlows(player)) {
			return FOURTH - 1;
		}
		return index;
	}

	/** Server: when each player last started the finisher (the fourth blow) of a string, until their next blow starts. */
	private static final java.util.Map<java.util.UUID, Long> FINISHING = new java.util.HashMap<>();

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
	private static final java.util.Map<java.util.UUID, Integer> STRING_BLOWS = new java.util.HashMap<>();

	/**
	 * From {@code CombatManagerMixin}: the variant Combo Clash picked for the blow it's starting, and the one it gets. Its
	 * uppercut and downslam (Andy: "i like everything about except the air combos") are a plain fourth blow; the uppercut's
	 * jump is remembered for the move sets ({@link ClashMoveSet.Blow#jump}). The launcher is a held blow with Jump held, on
	 * any blow of the string ({@link #landed}).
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
	 * From {@code CombatManagerMixin}, as Combo Clash is about to play its motion for the blow it's starting on
	 * {@code player}: the rate it plays at. A riposte ({@code combat.Tempo#takeRiposte}) lands in
	 * {@code Tempo.RIPOSTE_WINDUP} ticks, its motion played that much quicker.
	 */
	public static float swingRate(ServerPlayer player, float rate) {
		riposting = false;
		if (action == null || peek == null) {
			return rate;
		}
		if (!com.jaymospowers.combat.Tempo.takeRiposte(player)) {
			return gripRate(player, rate);
		}
		try {
			Object state = peek.invoke(null, player);
			if (state == null) {
				return rate;
			}
			riposting = true;
			int impact = m1Impact.getInt(state);
			if (impact <= com.jaymospowers.combat.Tempo.RIPOSTE_WINDUP) {
				return rate;
			}
			m1Impact.setInt(state, com.jaymospowers.combat.Tempo.RIPOSTE_WINDUP);
			return rate * impact / com.jaymospowers.combat.Tempo.RIPOSTE_WINDUP;
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't quicken a riposte", e);
			return rate;
		}
	}

	/**
	 * A blow {@code player} starts in the other grip ({@code combat.Grip#pace}): its wind-up takes that much longer (two
	 * hands on a one-hander) or shorter (one hand on a great weapon), and its motion plays to match.
	 */
	private static float gripRate(ServerPlayer player, float rate) {
		float pace = com.jaymospowers.combat.Grip.pace(player);
		if (pace == 1.0F) {
			return rate;
		}
		try {
			Object state = peek.invoke(null, player);
			if (state == null) {
				return rate;
			}
			int impact = m1Impact.getInt(state);
			int paced = Math.max(1, Math.round(impact * pace));
			if (impact <= 0 || paced == impact) {
				return rate;
			}
			m1Impact.setInt(state, paced);
			return rate * impact / paced;
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't pace a blow by its grip", e);
			return rate;
		}
	}

	/**
	 * From {@code CombatManagerMixin}: Combo Clash is about to play its motion for the blow it's starting on {@code player}.

	 * True when one of our own move sets throws it instead ({@link #SETS}, asked in order, the first to take it owning the
	 * blow), so its motion is left out.
	 */
	public static boolean ownSwing(ServerPlayer player, float rate) {
		java.util.UUID id = player.getUUID();
		Long asked = LAUNCH_ASKED.remove(id);
		startingLaunch = asked != null && player.level().getGameTime() - asked <= LAUNCH_ASK_WAIT && mayLaunch(player);
		SWINGS.remove(id);
		OWNERS.remove(id);
		// (the Within: whichever set throws this blow says which move it is, combat.moves.MoveData)
		com.jaymospowers.combat.moves.MoveData.clear(player);
		player.removeAttached(com.jaymospowers.combat.HeavyHold.HOLD);
		Long jumped = JUMP_FINISHER.get(id);
		boolean fourth = startingVariant >= FOURTH;
		if (fourth) {
			FINISHING.put(id, player.level().getGameTime());
		} else {
			FINISHING.remove(id);
		}
		if (startingLaunch && com.jaymospowers.combat.Launchers.play(player, impact(player))) {
			// the launcher's own motion for what's in hand, in place of the string's (combat.Launchers); it's no finisher
			FINISHING.remove(id);
			swingStarted(player, false);
			return true;
		}
		ClashMoveSet.Blow blow = new ClashMoveSet.Blow(fourth, fourth && jumped != null && jumped == player.level().getGameTime(),
			rate, recentForwardDash(player), impact(player));
		for (ClashMoveSet set : SETS) {
			int thrown;
			try {
				thrown = set.swing(player, blow);
			} catch (RuntimeException e) {
				JaymosPowers.LOGGER.warn("A move set couldn't throw Combo Clash's blow", e);
				continue;
			}
			if (thrown != NOT_OURS) {
				OWNERS.put(id, new Owned(set, player.level().getGameTime()));
				swingStarted(player, thrown == LUNGE);
				return true;
			}
		}
		// (Combo Clash's own motion: it can still be held into a heavy, or the launcher)
		swingStarted(player, false);
		return false;
	}

	/**
	 * Our move sets in Combo Clash's string, in the order they're asked (the first to take a blow throws it): what a
	 * player has become or turned on just now (the Great Ape, Overclock, Webbed Fists) before what they hold (fist gear,
	 * a bare hand, a katana, a blade, any other weapon Better Combat knows). Each set says itself whether a blow is its.
	 */
	private static final java.util.List<ClashMoveSet> SETS = new java.util.ArrayList<>();
	/** Server: the set that threw each player's blow under way. */
	private static final java.util.Map<java.util.UUID, Owned> OWNERS = new java.util.HashMap<>();

	/** A set's blow: which set, and when it started (game time). */
	private record Owned(ClashMoveSet set, long at) {
	}

	/** A blow is its set's for this long after it starts (ticks): past it, the string is over (Combo Clash's own reset, and then some). */
	static final int OWNED_TICKS = 2 * STRING_TICKS;

	/** The set that threw {@code player}'s blow under way, or null (none, or that blow is long over). */
	private static ClashMoveSet owner(Player player) {
		Owned owned = OWNERS.get(player.getUUID());
		return owned == null || player.level().getGameTime() - owned.at() - com.jaymospowers.combat.HeavyHold.delay(player, owned.at(), 0.0F) > OWNED_TICKS ? null : owned.set();
	}

	/** Our move sets, in the order they're asked ({@link #SETS}). */
	private static void addSets() {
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
		addSet(com.jaymospowers.combat.KatanaForms.CLASH_SET);
		addSet(com.jaymospowers.power.zfighter.ZFighterSwordTechnique.CLASH_SET);
		// (the empty bayonet musket, which Better Combat doesn't know)
		if (com.jaymospowers.armory.TaczGuns.LOADED) {
			addSet(com.jaymospowers.armory.BayonetClash.SET);
		}
		if (BetterCombatWeapons.LOADED) {
			BetterCombatClash.init();
			addSet(BetterCombatClash.SET);
		}
	}

	/** Adds a move set to the string, asked after those added before it ({@link #SETS}). */
	public static void addSet(ClashMoveSet set) {
		SETS.add(set);
	}

	/** Whether {@code set} threw {@code player}'s blow under way (server). */
	public static boolean ownedBy(Player player, ClashMoveSet set) {
		return owner(player) == set;
	}

	/** Ticks until the blow Combo Clash is starting on {@code player} lands, or {@link #FALLBACK_IMPACT} if that can't be read. */
	private static int impact(ServerPlayer player) {
		try {
			Object state = action == null ? null : peek.invoke(null, player);
			int impact = state == null ? 0 : m1Impact.getInt(state);
			return impact > 0 ? impact : FALLBACK_IMPACT;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return FALLBACK_IMPACT;
		}
	}

	/** A blow's wind-up when Combo Clash's can't be read (ticks; its blows land about this far in). */
	static final int FALLBACK_IMPACT = 5;

	/** What a move set did with Combo Clash's blow: not its, thrown as one of its moves, or thrown as its lunge. */
	public static final int NOT_OURS = 0, THROWN = 1, LUNGE = 2;

	/** Whether {@code player} dashed forward a moment ago ({@link #DASH_BLOW_TICKS}); asked once, the blow after it. */
	private static boolean recentForwardDash(ServerPlayer player) {
		Long at = DASHED_FORWARD.remove(player.getUUID());
		// (Hellish Quart picks) or a blow straight out of a dodge back: the leap-back thrust (combat.Footwork)
		return at != null && player.level().getGameTime() - at <= DASH_BLOW_TICKS || com.jaymospowers.combat.DashAttack.chained(player)
			|| com.jaymospowers.combat.Footwork.backThrust(player);
	}

	/**
	 * From {@code CombatManagerMixin}, as Combo Clash's dash ({@code dir}: 0 forward, 1 back, 2 and 3 the sides) starts
	 * working: a swing under way ends (nothing buffered follows, the string keeps its place, so the next click throws the
	 * next blow), and inside a string the dash is ready again {@link #STRING_DASH_COOLDOWN} ticks after the last one.
	 */
	public static boolean beforeDash(ServerPlayer player, int dir) {
		dashInString = false;
		if (com.jaymospowers.combat.Tempo.dodgeLocked(player) && !clashStunned(player)) {
			// (a miss's recovery, or a flinch: no dash out of it; stunned, its dash is the evasive, which still goes)
			return false;
		}
		if (action == null || peek == null) {
			return true;
		}
		try {
			Object state = peek.invoke(null, player);
			if (state == null) {
				return true;
			}
			long at = (long)now.invoke(null, player);
			if ((boolean)stunned.invoke(state, at)) {
				// stunned, its dash is the evasive: left as it is, and it vents (combat.Vent: everyone near thrown off you)
				if (evasiveFull(player)) {
					com.jaymospowers.combat.Vent.soon(player);
				}
				return true;
			}
			long last = lastM1.getLong(state);
			// (a dash in the air in your own air combo is a cancel inside it, as one in a string is)
			dashInString = last > 0L && at - last <= STRING_TICKS || !player.onGround() && com.jaymospowers.mortal.AirCombo.inCombo(player);
			long ready = dashReady.getLong(state);
			if (dashInString && ready > at) {
				ready = Math.min(ready, ready - dashCooldown.getInt(state) + STRING_DASH_COOLDOWN);
				dashReady.setLong(state, ready);
			}
			if (at < ready) {
				// still cooling down: no dash, and the swing goes on
				return true;
			}
			Swing swing = SWINGS.get(player.getUUID());
			if (swing != null && swing.charging && swing.held && action.get(state) == actionM1) {
				// a heavy still wound up goes along: Combo Clash dashes only with no blow under way, so it's set aside for this
				// call and put back after it (afterDash)
				swing.setAside = true;
				action.set(state, actionNone);
				// (its motion isn't cut: the dash is drawn over it, and it's there again after)
				return true;
			}
			if (action.get(state) == actionM1) {
				giveWay(player);
				cancelAction.invoke(state);
			}
			// the body is the dash's now: a blow of ours still being drawn would set the limbs over a leaning body
			com.jaymospowers.combat.Tempo.freeGuard(player);
			ClashMoveSet owner = owner(player);
			SWINGS.remove(player.getUUID());
			player.removeAttached(com.jaymospowers.combat.HeavyHold.HOLD);
			if (owner != null) {
				owner.cancelled(player);
			}
			if (dir == 0) {
				DASHED_FORWARD.put(player.getUUID(), player.level().getGameTime());
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't cancel Combo Clash's blow for a dash", e);
			action = null;
		}
		return true;
	}

	private static Field evasiveMeter, evasivePerHit;
	private static Method stateOf, evade;
	/** Combo Clash's full evasive meter. */
	private static final float EVASIVE_FULL = 100.0F;

	/** Whether there's an evasive meter to break a stun by: Combo Clash is here and its evasive can be reached. */
	public static boolean hasEvasive() {
		return evade != null;
	}

	/** A blow that isn't Combo Clash's landed on {@code player}: their evasive meter fills by what one of its blows fills it. */
	public static void fillEvasive(ServerPlayer player) {
		if (evade == null) {
			return;
		}
		try {
			Object state = stateOf.invoke(null, player);
			evasiveMeter.setFloat(state, Math.min(EVASIVE_FULL, evasiveMeter.getFloat(state) + evasivePerHit.getFloat(null)));
		} catch (ReflectiveOperationException | RuntimeException e) {
			evasiveLost(e);
		}
	}

	/** {@code player}'s evasive goes, whatever holds them, if its meter is full (it's spent). False (and nothing done) if not. */
	public static boolean evasive(ServerPlayer player) {
		if (evade == null) {
			return false;
		}
		try {
			Object state = stateOf.invoke(null, player);
			if (evasiveMeter.getFloat(state) < EVASIVE_FULL) {
				return false;
			}
			evade.invoke(null, player, state, (long)now.invoke(null, player));
			return true;
		} catch (ReflectiveOperationException | RuntimeException e) {
			evasiveLost(e);
			return false;
		}
	}

	/** Whether {@code player}'s evasive meter is full (server). False without Combo Clash. */
	public static boolean evasiveFull(ServerPlayer player) {
		if (evade == null) {
			return false;
		}
		try {
			return evasiveMeter.getFloat(stateOf.invoke(null, player)) >= EVASIVE_FULL;
		} catch (ReflectiveOperationException | RuntimeException e) {
			evasiveLost(e);
			return false;
		}
	}

	/** Empties {@code player}'s full evasive meter for a vent of ours ({@code combat.Vent}); false (nothing spent) if it isn't full. */
	public static boolean spendEvasive(ServerPlayer player) {
		if (!evasiveFull(player)) {
			return false;
		}
		try {
			evasiveMeter.setFloat(stateOf.invoke(null, player), 0.0F);
			return true;
		} catch (ReflectiveOperationException | RuntimeException e) {
			evasiveLost(e);
			return false;
		}
	}

	private static void evasiveLost(Exception e) {
		JaymosPowers.LOGGER.warn("Couldn't use Combo Clash's evasive (a newer Combo Clash?); Time Flow throws a player every fourth blow instead", e);
		evade = null;
	}

	/** From {@code CombatManagerMixin}: the cooldown (ticks, before its own config scale) for the dash being worked out. */
	public static int dashCooldown() {
		return dashInString ? STRING_DASH_COOLDOWN : DASH_COOLDOWN;
	}

	/** Our forward and back dash's motions ({@code assets/jaymospowers/animations/clash_dash.json}, tools/gen_clash_dash.py). */
	public static final String DASH_FRONT = "jaymospowers:dash_front", DASH_BACK = "jaymospowers:dash_back";
	/**
	 * From {@code CombatManagerMixin}: the motion Combo Clash is about to play for a dash, and the one it plays. Andy
	 * (2026-11-29): dashes are "not very smooth other than the sidesteps and backflip". Its forward motion is 7 ticks and
	 * starts settling at 5, over before the glide is, where its sidesteps' is 10; and its back one is a backflip for everyone, which is
	 * ours to learn (20 Agility, Jump just after). Both are our own upright motions, as long as its sidesteps.
	 */
	public static String dashMotion(String clip) {
		return switch (clip) {
			case "dash_front" -> DASH_FRONT;
			case "dash_back" -> DASH_BACK;
			default -> clip;
		};
	}

	/** Whether Combo Clash has {@code player} stunned (server): the way out of that is its evasive. */
	public static boolean clashStunned(ServerPlayer player) {
		if (action == null || peek == null) {
			return false;
		}
		try {
			Object state = peek.invoke(null, player);
			return state != null && (boolean)stunned.invoke(state, (long)now.invoke(null, player));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/**
	 * {@code player} dodges on the ground (our own dodge, in its dash's place): a swing of theirs under way ends, the string
	 * keeping its place, and there's no wait before the next blow. {@code forward}: the blow after it is a lunge.
	 */
	public static void dodged(ServerPlayer player, boolean forward) {
		if (action == null || peek == null) {
			return;
		}
		try {
			Object state = peek.invoke(null, player);
			if (state == null) {
				return;
			}
			Swing swing = SWINGS.get(player.getUUID());
			if (swing != null && swing.charging && swing.held && action.get(state) == actionM1) {
				// a heavy held goes along, and goes as the dodge comes to a stop
				swing.dashedAt = player.level().getGameTime();
				swing.airDash = false;
				return;
			}
			long at = (long)now.invoke(null, player);
			if (action.get(state) == actionM1) {
				giveWay(player);
				cancelAction.invoke(state);
			}
			if (blocking.getBoolean(state)) {
				blocking.setBoolean(state, false);
			}
			com.jaymospowers.combat.Tempo.freeGuard(player);
			ClashMoveSet owner = owner(player);
			SWINGS.remove(player.getUUID());
			player.removeAttached(com.jaymospowers.combat.HeavyHold.HOLD);
			if (owner != null) {
				owner.cancelled(player);
			}
			if (m1Ready.getLong(state) > at) {
				m1Ready.setLong(state, at);
			}
			if (forward) {
				DASHED_FORWARD.put(player.getUUID(), player.level().getGameTime());
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't cancel Combo Clash's blow for a dodge", e);
			action = null;
		}
	}

	/**
	 * {@code player}'s forward dash on the ground in combat mode (our own dodge, {@code Dodge#LOOK_CLASH}) shows Combo
	 * Clash's own forward dash motion (Andy, 2026-12-13, picking it back), for everyone: its own clip, not ours
	 * ({@link #dashMotion} is only for the dash it works out itself). False if it couldn't be played.
	 */
	public static boolean clashDash(ServerPlayer player) {
		if (anim == null || clashDashLost) {
			return false;
		}
		try {
			anim.invoke(null, player, "dash_front");
			return true;
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't play Combo Clash's dash motion; dashes are drawn as our own", e);
			clashDashLost = true;
			return false;
		}
	}

	private static boolean clashDashLost;

	/** Combo Clash's way to play a motion on someone, for everyone. */
	private static Method anim;
	/** Combo Clash's own "stop the motion" clip name (its clients end whatever is playing on it). */
	public static final String GIVE_WAY = "!give_way";

	/** From {@code CombatManagerMixin}, as the dash call ends: a dash that went clears the wait before the next blow. */
	public static void afterDash(ServerPlayer player) {
		if (action == null || peek == null) {
			return;
		}
		try {
			Object state = peek.invoke(null, player);
			Swing swing = SWINGS.get(player.getUUID());
			if (state != null && swing != null && swing.setAside) {
				swing.setAside = false;
				action.set(state, actionM1);
				if (dashTicks.getInt(state) == CLASH_DASH_TICKS) {
					swing.dashedAt = player.level().getGameTime();
					swing.airDash = true;
				}
			}
			if (state == null || dashTicks.getInt(state) != CLASH_DASH_TICKS) {
				return;
			}
			long at = (long)now.invoke(null, player);
			if (m1Ready.getLong(state) > at) {
				m1Ready.setLong(state, at);
			}
			if (!player.onGround()) {
				// (Andy, 2026-11-29: "they can enemy step or air dash cancel and continue comboing from there")
				com.jaymospowers.mortal.AirCombo.airDash(player);
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't clear Combo Clash's blow wait after a dash", e);
			action = null;
		}
	}

	/**
	 * A weapon change mid-string ({@code combat.SwapString}): if {@code player}'s string is still going (its last blow
	 * within {@link #STRING_TICKS}), its clock starts again from now, so the next blow keeps the string's place however
	 * long the swap took. True if there was a string to keep.
	 */
	public static boolean keepString(ServerPlayer player) {
		if (action == null || peek == null) {
			return false;
		}
		try {
			Object state = peek.invoke(null, player);
			if (state == null) {
				return false;
			}
			long at = (long)now.invoke(null, player);
			if (at - lastM1.getLong(state) > STRING_TICKS) {
				return false;
			}
			lastM1.setLong(state, at);
			return true;
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't keep Combo Clash's string through a weapon change", e);
			action = null;
			return false;
		}
	}

	/** The launcher's string is over: the next blow is the first of a new one (Combo Clash's own reset, {@link #STRING_TICKS}). */
	private static void restartString(ServerPlayer player) {
		STRING_BLOWS.remove(player.getUUID());
		if (action == null || peek == null) {
			return;
		}
		try {
			Object state = peek.invoke(null, player);
			if (state != null) {
				lastM1.setLong(state, (long)now.invoke(null, player) - STRING_TICKS - 1L);
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't start Combo Clash's string over after the launcher", e);
			action = null;
		}
	}

	/**
	 * The jump cancel ({@code combat.SwapString}): Jump pressed in a blow's recovery clears the wait before the next blow,
	 * as a dash does ({@link #afterDash}). True if there was a wait to clear.
	 */
	public static boolean jumpCancel(ServerPlayer player) {
		if (action == null || peek == null) {
			return false;
		}
		try {
			Object state = peek.invoke(null, player);
			if (state == null) {
				return false;
			}
			long at = (long)now.invoke(null, player);
			// (the recovery only: a blow still on its way in isn't cut by a jump)
			if (m1Ready.getLong(state) <= at || lockUntil.getLong(state) > at || at - lastM1.getLong(state) > STRING_TICKS) {
				return false;
			}
			m1Ready.setLong(state, at);
			return true;
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't clear Combo Clash's blow wait for a jump", e);
			action = null;
			return false;
		}
	}

	/**
	 * Changes how {@code target} is thrown by the blow that just landed on it: Combo Clash holds the throw through the
	 * hit-stop and lets it go after ({@code heldKnock}), so a rider changes that; with none held, it's the motion now.
	 */
	public static void knock(LivingEntity target, java.util.function.UnaryOperator<Vec3> change) {
		try {
			Object state = peek == null || heldKnock == null ? null : peek.invoke(null, target);
			if (state != null && heldKnock.get(state) instanceof Vec3 held) {
				heldKnock.set(state, change.apply(held));
				return;
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't change Combo Clash's knock", e);
			heldKnock = null;
		}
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
		if (launching(player) && target != player) {
			restartString(player);
			com.jaymospowers.combat.Launchers.landed(player, target);
			Vec3 up = com.jaymospowers.mortal.AirCombo.launcher(player, target);
			if (up != null) {
				// (its own throw, let go after the hit-stop, would put it back down)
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
			// (laid out where it falls: nothing of Combo Clash's throw holds it up)
			dropKnock(target);
			return;
		}
		if (cleave == com.jaymospowers.core.finisher.KillingCleave.AGAIN) {
			hold(target);
			if (target.level() instanceof net.minecraft.server.level.ServerLevel level) {
				com.jaymospowers.combat.Stagger.heavy(level, target, player, 0);
			}
			return;
		}
		// (a heavy that interrupts the foe's own heavy, or catches it getting up, floors it even if it was thrown lately)
		boolean floors = heavy && (floors(target) | cleave == com.jaymospowers.core.finisher.KillingCleave.FLOOR);
		boolean steady = target != player && steady(target) && !floors;
		if (steady) {
			hold(target);
			return;
		}
		if (!heavy) {
			return;
		}
		// (thrown or pushed into a wall, it bangs on it: combat.WallBang)
		com.jaymospowers.combat.WallBang.knocked(target, player);
		Vec3 away = target.position().subtract(player.position());
		away = new Vec3(away.x, 0.0, away.z);
		away = away.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, player.getYRot()) : away.normalize();
		if (floors && target instanceof net.minecraft.world.entity.Mob mob) {
			// it goes limp and is thrown as its ragdoll (combat.HeavyBlows); one that can't (a boss, in water) is staggered below
			double upgrade = net.minecraft.util.Mth.clamp(
				player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_KNOCKBACK) / HEAVY_FULL, 0.0, 1.0);
			double along = net.minecraft.util.Mth.lerp(upgrade, HEAVY_ALONG, HEAVY_ALONG_MOST);
			Vec3 thrown = new Vec3(away.x * along, net.minecraft.util.Mth.lerp(upgrade, HEAVY_UP, HEAVY_UP_MOST), away.z * along);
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
		if (target.level() instanceof net.minecraft.server.level.ServerLevel level) {
			com.jaymospowers.combat.Stagger.heavy(level, target, player, 0);
		}
		// on its feet, unless its set lifted it: then it flies that high, and lands as far back as it would have slid
		double lift = setLift;
		double push = lift > 0.0 ? com.jaymospowers.combat.HeavyBlows.pushSpeed(player, lift)
			: com.jaymospowers.combat.HeavyBlows.pushSpeed(player);
		Vec3 before = hitMoving, pushed = away.scale(push);
		knock(target, v -> new Vec3(pushed.x, lift > 0.0 ? Math.max(v.y, lift) : Math.min(v.y, Math.max(before.y, 0.0)), pushed.z));
	}

	/** How {@code target} is to be thrown by the blow that just landed, so far ({@link #knock}'s held throw, else its motion now). */
	private static Vec3 knockSoFar(LivingEntity target) {
		Vec3[] seen = {target.getDeltaMovement()};
		knock(target, v -> {
			seen[0] = v;
			return v;
		});
		return seen[0];
	}

	/** The blow that just landed doesn't move {@code target}: it goes on as it was (a ragdoll in flight flies on). */
	private static void hold(LivingEntity target) {
		dropKnock(target);
		target.setDeltaMovement(hitMoving);
		target.syncVelocity = true;
	}

	/** Combo Clash lets go of {@code target}: its held throw (and the stillness before it) would stop the ragdoll in the air. */
	private static void dropKnock(LivingEntity target) {
		try {
			Object state = peek == null || heldKnock == null ? null : peek.invoke(null, target);
			if (state != null) {
				heldKnock.set(state, null);
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't let go of Combo Clash's knock", e);
			heldKnock = null;
		}
	}

	/** A phase of the server's end of tick that runs before Combo Clash's own (which is in the default phase). */
	public static final net.minecraft.resources.Identifier EARLY = JaymosPowers.id("before_combo_clash");

	/** A dash Combo Clash has only just started on {@code player}: cut short. */
	/** Ends Combo Clash's dash under way on {@code state} ({@code player}'s), so a dash attack's carry takes over. */
	private static void endDash(ServerPlayer player, Object state) {
		if (dashTicks == null) {
			return;
		}
		try {
			dashTicks.setInt(state, 0);
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't end Combo Clash's dash for a dash attack", e);
		}
	}

	private static void shortenDash(ServerPlayer player) {
		try {
			Object state = peek.invoke(null, player);
			if (state == null || dashTicks.getInt(state) != CLASH_DASH_TICKS || !(dashVec.get(state) instanceof Vec3 vec)) {
				return;
			}
			dashTicks.setInt(state, DASH_TICKS);
			dashVec.set(state, vec.scale(DASH_SCALE));
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't cut Combo Clash's dash short", e);
			peek = null;
		}
	}

	/**
	 * From {@code CombatManagerMixin}: Combo Clash's own block met a blow ({@code kind}: its {@code S2CHit.Kind}). Only a
	 * weapon our guard can't raise (a trident, a spear) still blocks its way: it sparks or splinters like any other, and a
	 * parry jolts. {@code first} is the attacker, except of a parry, where it's the one who parried.
	 */
	public static void feel(Object kind, LivingEntity first, LivingEntity second) {
		String name = String.valueOf(kind);
		boolean parry = name.equals("PARRY");
		if (first == null || second == null || !parry && !name.equals("BLOCK") && !name.equals("GUARD_BREAK")) {
			return;
		}
		LivingEntity defender = parry ? first : second, attacker = parry ? second : first;
		if (parry && defender instanceof ServerPlayer parrier) {
			// (its perfect block is a parry: the next blow is a riposte, and Fiery's opening applies too)
			com.jaymospowers.combat.Tempo.riposteReady(parrier, com.jaymospowers.combat.Guard.PARRY_RIPOSTE_TICKS);
			com.jaymospowers.combat.FieryCombat.parried(parrier, attacker, false);
		}
		if (name.equals("GUARD_BREAK")) {
			// (2026-12-09) its guard gauge is folded into the posture bar (Andy's page, n3): run out, it breaks the posture
			com.jaymospowers.combat.Poise.guardBroken(defender, attacker);
		} else if (name.equals("BLOCK") && !com.jaymospowers.combat.Poise.handledNow(defender, attacker)) {
			// (and a blow on its block fills the posture bar, as one on our own guard does)
			com.jaymospowers.combat.Poise.hit(defender, attacker, false);
		}
		net.minecraft.world.item.ItemStack guard = defender.getMainHandItem();
		if (!guard.has(net.minecraft.core.component.DataComponents.WEAPON) || !(defender.level() instanceof net.minecraft.server.level.ServerLevel level)) {
			return;
		}
		com.jaymospowers.combat.ClashFx.met(level, defender, guard, attacker, attacker.getEyePosition(),
			parry ? com.jaymospowers.combat.ClashFx.PARRY_SPARKS : com.jaymospowers.combat.ClashFx.BLOCK_SPARKS,
			parry ? com.jaymospowers.combat.ClashFx.PARRY_SCALE : com.jaymospowers.combat.ClashFx.BLOCK_SCALE, parry ? 3 : 2);
		if (parry && defender instanceof ServerPlayer player) {
			com.jaymospowers.combat.ParryImpact.felt(player, guard, attacker, attacker.getEyePosition(), false);
		}
	}

	// ---- Reason's own string engine (combat.strings.StringEngine) ----
	//
	// The engine throws the string's blows itself (Combo Clash starts none: its M1 hook says no, and its own landing of a blow
	// stands aside, CombatManagerMixin). It keeps each blow in Combo Clash's state, as Combo Clash's own string did, so the
	// heavies, feints, ripostes, dashes, flinches and recoveries above go on reading and changing it as before.

	/**
	 * Whether Combo Clash's state can still be read and set as the engine needs: lose it (a newer Combo Clash, say) and the
	 * strings go back to Combo Clash's own ({@code StringEngine#on}), so a fighter is never left without blows.
	 */
	public static boolean engineReady() {
		return action != null && stateOf != null && peek != null && m1Impact != null && m1Ready != null && lastM1 != null
			&& actionStart != null && lockUntil != null;
	}

	/** Combo Clash's clock for {@code entity} (its state's times go by it), or the game time where it can't be read. */
	public static long clashNow(LivingEntity entity) {
		Method clock = now;
		if (clock != null) {
			try {
				return (long)clock.invoke(null, entity);
			} catch (ReflectiveOperationException | RuntimeException e) {
				// (the game time, then)
			}
		}
		return entity.level().getGameTime();
	}

	/**
	 * The engine starts a blow of {@code player}'s: Combo Clash's state is set as its own string's start set it (its blow
	 * under way since now, landing {@code impact} ticks on, the next ready {@code recovery} after that, the string's last
	 * blow now, and the body held to it till it lands). Returns its start on Combo Clash's clock, or {@link Long#MIN_VALUE}
	 * if the state couldn't be set (no blow).
	 */
	public static long engineBlow(ServerPlayer player, int variant, int impact, int recovery) {
		if (action == null || stateOf == null) {
			return Long.MIN_VALUE;
		}
		try {
			Object state = stateOf.invoke(null, player);
			if (state == null) {
				return Long.MIN_VALUE;
			}
			long at = clashNow(player);
			action.set(state, actionM1);
			actionStart.setLong(state, at);
			m1Impact.setInt(state, impact);
			m1Ready.setLong(state, at + impact + recovery);
			lastM1.setLong(state, at);
			lockUntil.setLong(state, at + impact);
			try {
				state.getClass().getField("variant").setInt(state, variant);
			} catch (ReflectiveOperationException | RuntimeException e) {
				// (only its own motion reads it)
			}
			return at;
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't set a blow in Combo Clash's state", e);
			return Long.MIN_VALUE;
		}
	}

	/** When {@code player}'s blow under way started (Combo Clash's clock), or {@link Long#MIN_VALUE}: none, or it was cut. */
	public static long blowStart(ServerPlayer player) {
		if (action == null || peek == null) {
			return Long.MIN_VALUE;
		}
		try {
			Object state = peek.invoke(null, player);
			return state != null && action.get(state) == actionM1 ? actionStart.getLong(state) : Long.MIN_VALUE;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return Long.MIN_VALUE;
		}
	}

	/** Ticks from {@code player}'s blow's start to its landing as Combo Clash's state has it now (a held heavy pushes it on), or -1. */
	public static int blowImpact(ServerPlayer player) {
		if (action == null || peek == null) {
			return -1;
		}
		try {
			Object state = peek.invoke(null, player);
			return state == null ? -1 : m1Impact.getInt(state);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return -1;
		}
	}

	/** When {@code player}'s next blow may start (Combo Clash's clock; flinches, dazes, feints and dashes move it), or 0. */
	public static long blowReady(ServerPlayer player) {
		if (action == null || peek == null) {
			return 0L;
		}
		try {
			Object state = peek.invoke(null, player);
			return state == null ? 0L : m1Ready.getLong(state);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return 0L;
		}
	}

	/** Sets when {@code player}'s next blow may start (Combo Clash's clock). */
	public static void readyAt(ServerPlayer player, long at) {
		if (action == null || peek == null) {
			return;
		}
		try {
			Object state = peek.invoke(null, player);
			if (state != null) {
				m1Ready.setLong(state, at);
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't set when the next blow may go", e);
		}
	}

	/**
	 * When {@code player}'s string last threw a blow (Combo Clash's clock): a weapon change keeps it fresh and the launcher
	 * puts it back ({@link #keepString}, {@link #restartString}). {@link Long#MIN_VALUE} where it can't be read.
	 */
	public static long lastBlow(ServerPlayer player) {
		if (action == null || peek == null) {
			return Long.MIN_VALUE;
		}
		try {
			Object state = peek.invoke(null, player);
			return state == null ? Long.MIN_VALUE : lastM1.getLong(state);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return Long.MIN_VALUE;
		}
	}

	/** {@code player}'s blow that started at {@code start} is over (landed, and its recovery done): Combo Clash's state is let go of it. */
	public static void blowOver(ServerPlayer player, long start) {
		if (action == null || peek == null) {
			return;
		}
		try {
			Object state = peek.invoke(null, player);
			if (state != null && action.get(state) == actionM1 && actionStart.getLong(state) == start) {
				action.set(state, actionNone);
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't end a blow in Combo Clash's state", e);
		}
	}

	/** Whether {@code player} holds the attack key down in combat mode just now ({@link Held}). */
	public static boolean attackDown(ServerPlayer player) {
		return HELD_DOWN.contains(player.getUUID());
	}

	/**
	 * The motion of the engine's blow, for everyone: Combo Clash's "give way" where one of our move sets draws it
	 * ({@code ours}, so whatever of its own was playing ends and ours shows), else its own clip for the blow, as its string
	 * played it, at {@code rate}; a plain arm swing where that can't be played.
	 */
	public static void clashMotion(ServerPlayer player, boolean ours, int variant, float rate) {
		try {
			if (anim == null) {
				throw new IllegalStateException("no motion");
			}
			if (ours) {
				anim.invoke(null, player, GIVE_WAY);
				return;
			}
			Object state = peek == null ? null : peek.invoke(null, player);
			Object moveset = state == null ? null : state.getClass().getField("moveset").get(state);
			Object clip = moveset == null ? null : moveset.getClass().getMethod("clip", int.class).invoke(moveset, variant);
			if (clip instanceof String name) {
				if (animAt == null) {
					Method method = Class.forName("com.comboclash.combat.CombatManager").getDeclaredMethod("anim", LivingEntity.class, String.class, float.class);
					method.setAccessible(true);
					animAt = method;
				}
				animAt.invoke(null, player, name, rate);
				return;
			}
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			if (!ours) {
				player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			}
			return;
		}
		player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
	}

	/** Combo Clash's way to play a motion on someone at a rate ({@link #clashMotion}). */
	private static @org.jspecify.annotations.Nullable Method animAt;

	/** The damage of the engine's blow {@code variant} of {@code player}'s on {@code target}, as the set that threw it changes it. */
	public static float blowDamage(ServerPlayer player, LivingEntity target, int variant, float damage) {
		return damage(player, target, variant, damage);
	}

	/** The engine's blow of {@code player}'s landed on {@code target}: what a set, the move and a heavy do as it lands ({@link #landed}). */
	public static void landedOn(ServerPlayer player, LivingEntity target, int variant, float damage) {
		landed(player, target, variant, damage);
	}

	/** Whether {@code defender} raised Combo Clash's block so lately that a blow meeting it now is parried (its perfect block). */
	public static boolean parryWindow(ServerPlayer defender) {
		if (blocking == null || blockStart == null || perfectBlock == null || peek == null) {
			return false;
		}
		try {
			Object state = peek.invoke(null, defender);
			return state != null && blocking.getBoolean(state) && clashNow(defender) - blockStart.getLong(state) <= perfectBlock.getInt(null);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/** Combo Clash's stun on {@code target} for {@code ticks} (its flinch; for a player, its evasive breaks it). */
	public static void clashStun(LivingEntity target, int ticks) {
		Method stun = clashStun;
		if (stun == null) {
			return;
		}
		try {
			stun.invoke(null, target, ticks, null);
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't stun with Combo Clash's stun", e);
		}
	}

	/**
	 * Every client feels a blow as Combo Clash's hits are felt ({@code kind}: {@code LIGHT}, {@code HEAVY}, {@code BLOCK} or
	 * {@code PARRY}; {@code first} the attacker, or of a parry the one who parried), with {@code stop} ticks of hit stop. Its
	 * block and parry also throw off what the held weapon does ({@link #feel}), here too where its feel can't be reached.
	 */
	@SuppressWarnings({"unchecked", "rawtypes"})
	public static void clashFeel(String kind, LivingEntity first, LivingEntity second, int stop) {
		if (!feelLost) {
			try {
				if (feelMethod == null) {
					Class<?> kinds = Class.forName("com.comboclash.net.S2CHit$Kind");
					Method method = Class.forName("com.comboclash.combat.CombatManager").getDeclaredMethod("feel", kinds, LivingEntity.class,
						LivingEntity.class, int.class);
					method.setAccessible(true);
					feelKinds = kinds;
					feelMethod = method;
				}
				feelMethod.invoke(null, Enum.valueOf((Class)feelKinds, kind), first, second, stop);
				return;
			} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
				JaymosPowers.LOGGER.warn("Couldn't reach Combo Clash's hit feel; blows land without its shake", e);
				feelLost = true;
			}
		}
		feel(kind, first, second);
	}

	private static @org.jspecify.annotations.Nullable Method feelMethod;
	private static @org.jspecify.annotations.Nullable Class<?> feelKinds;
	private static boolean feelLost;

	/** {@code equals}, {@code hashCode} and {@code toString} for the proxy. */
	private static Object objectMethod(Object proxy, Method method, Object[] args) {
		return switch (method.getName()) {
			case "equals" -> args != null && args.length == 1 && proxy == args[0];
			case "hashCode" -> System.identityHashCode(proxy);
			case "toString" -> "Jaymo's Powers' Combo Clash hook";
			default -> null;
		};
	}
}
