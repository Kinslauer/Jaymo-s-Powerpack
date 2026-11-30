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
 * 2.3 blocks, where its own went nearly 5), the tick it starts and before it moves anyone; held, our long roll takes over
 * from it ({@code stamina.Dodge#clashRoll}).
 * <p>
 * Andy, the same day: "i like everything about except the air combos ... along with or enemy step for air combat". Its
 * air game is ours ({@code CombatManagerMixin}): every blow of its string counts as one on the ground (no hover in the
 * air, no air string, no downslam), its uppercut is our launcher ({@link #variant}, {@code mortal.AirCombo}), and up
 * there the attack key is vanilla's and our air combo's (juggle, slam, enemy step; {@code ComboClashClient}). And "there
 * should also be ways to cancel your string into combos using moves": a move made mid-string cuts it ({@link #giveWay}).
 * <p>
 * Andy (2026-11-29): "far less knockback on the last hit in a combo": its fourth blow throws the foe
 * {@link #FINISHER_ALONG} along and {@link #FINISHER_UP} up (about 2 blocks; its own was 1.45 and 0.42), and the
 * Knockback enchantment adds {@link #FINISHER_KNOCKBACK_LEVEL} a level. "Dashes used to start or mid combo cancel the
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
	/** Its fourth blow's throw (blocks a tick along, up), and what each level of Knockback adds along. Its own: 1.45, 0.42, 0.45. */
	public static final double FINISHER_ALONG = 0.5, FINISHER_UP = 0.2, FINISHER_KNOCKBACK_LEVEL = 0.15;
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
	private static Object actionM1;
	private static Method cancelAction, stunned, now;
	/** Server: whether the dash Combo Clash is working out just now is inside a string, and when each last dashed forward. */
	private static boolean dashInString;
	private static final java.util.Map<java.util.UUID, Long> DASHED_FORWARD = new java.util.HashMap<>();
	/** The variant of the blow being started ({@link #variant}), for {@link #ownSwing}. */
	private static int startingVariant;

	private ComboClashCompat() {
	}

	/** Whether {@code player} can't throw a blow just now (both sides use it). */
	public static boolean cantFight(Player player) {
		return OutOfPlay.is(player) || Carry.bound(player) || Finishers.helpless(player);
	}

	public static void init() {
		if (!FabricLoader.getInstance().isModLoaded(MOD_ID)) {
			return;
		}
		addSets();
		try {
			Class<?> api = Class.forName("com.comboclash.api.ComboAPI");
			Class<?> hook = Class.forName("com.comboclash.api.ComboAPI$M1Hook");
			InvocationHandler handler = (proxy, method, args) -> {
				if (method.getName().equals("allowed") && args != null && args.length == 1 && args[0] instanceof Player player) {
					return !cantFight(player);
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
			now = Class.forName("com.comboclash.combat.CombatManager").getMethod("now", LivingEntity.class);
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosPowers.LOGGER.warn("Couldn't reach Combo Clash's string (a newer Combo Clash?); dashes won't cancel blows", e);
			action = null;
			heldKnock = null;
		}
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			JUMP_FINISHER.remove(handler.player.getUUID());
			DASHED_FORWARD.remove(handler.player.getUUID());
			BACK_DASHED.remove(handler.player.getUUID());
			HELD_DOWN.remove(handler.player.getUUID());
			SWINGS.remove(handler.player.getUUID());
			OWNERS.remove(handler.player.getUUID());
			STRING_BLOWS.remove(handler.player.getUUID());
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
	}

	// ---- held blows and lunges ----

	/**
	 * Andy (2026-11-29): "hold click should have other functionality across the board" and "the held versions should be
	 * unblockables (red) and the lunges yellow". The client says when the attack key goes down and up in combat mode
	 * ({@link Held}); a blow of one of our move sets with it still down {@link #HOLD_TICKS} into the swing turns held: its
	 * wind-up lengthens by {@link #HELD_EXTRA} ticks, a red star warns of it, and as it lands no guard or block stops it and
	 * it can't be parried, only dodged ({@link #beforeHit}). The set decides what else a held blow does
	 * ({@code ZFighterCombo#clashHeld}). A blow thrown out of a forward dash (a lunge) shows a yellow star and goes through
	 * a plain block, though a parry in its window still meets it.
	 */
	public record Held(boolean down) implements net.minecraft.network.protocol.common.custom.CustomPacketPayload {
		public static final Type<Held> TYPE = new Type<>(JaymosPowers.id("combo_clash_held"));
		public static final net.minecraft.network.codec.StreamCodec<io.netty.buffer.ByteBuf, Held> CODEC =
			net.minecraft.network.codec.StreamCodec.composite(net.minecraft.network.codec.ByteBufCodecs.BOOL, Held::down, Held::new);

		@Override
		public Type<Held> type() {
			return TYPE;
		}
	}

	/** Held this long into a swing (ticks), it's a held blow; that blow's wind-up is this much longer. */
	public static final int HOLD_TICKS = 3, HELD_EXTRA = 6;
	/** How far round the striker a block is looked for as a held blow or a lunge lands (blocks). */
	static final double BLOCK_SEARCH = 9.0;
	private static final java.util.Set<java.util.UUID> HELD_DOWN = new java.util.HashSet<>();

	/** A blow of one of our move sets under way: when it started (Combo Clash's clock), and whether it's held or a lunge. */
	private static final class Swing {
		final long started;
		final boolean lunge;
		boolean held;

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

	/** Whether {@code player}'s blow under way is a lunge (out of a forward dash). */
	public static boolean lunge(ServerPlayer player) {
		Swing swing = SWINGS.get(player.getUUID());
		return swing != null && swing.lunge;
	}

	/** One of our move sets throws the blow Combo Clash just started on {@code player}; {@code lunge}, out of a dash. */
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
			SWINGS.put(player.getUUID(), new Swing(at, lunge));
			if (lunge) {
				com.jaymospowers.combat.AttackTells.tellYellow(player.level(), player, Math.max(1, m1Impact.getInt(state)));
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't follow Combo Clash's blow", e);
			action = null;
		}
	}

	/** Every tick, per player: a blow of ours with the key still down {@link #HOLD_TICKS} in turns held. */
	private static void heldTick(ServerPlayer player) {
		Swing swing = SWINGS.get(player.getUUID());
		if (swing == null || action == null) {
			return;
		}
		try {
			Object state = peek.invoke(null, player);
			if (state == null || action.get(state) != actionM1) {
				SWINGS.remove(player.getUUID());
				return;
			}
			long at = (long)now.invoke(null, player);
			long age = at - actionStart.getLong(state);
			int impact = m1Impact.getInt(state);
			if (swing.held || !HELD_DOWN.contains(player.getUUID()) || age < HOLD_TICKS || age >= impact) {
				return;
			}
			swing.held = true;
			m1Impact.setInt(state, impact + HELD_EXTRA);
			lockUntil.setLong(state, lockUntil.getLong(state) + HELD_EXTRA);
			m1Ready.setLong(state, m1Ready.getLong(state) + HELD_EXTRA);
			int left = (int)(impact + HELD_EXTRA - age);
			com.jaymospowers.combat.AttackTells.tell(player.level(), player, true, left);
			ClashMoveSet owner = owner(player);
			if (owner != null) {
				owner.held(player, left);
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't hold Combo Clash's blow", e);
			action = null;
		}
	}

	/**
	 * From {@code CombatManagerMixin}, as Combo Clash's blow of {@code player}'s lands: a held one goes through every
	 * guard, block and parry (it's tagged {@code Guard.UNBLOCKABLE_TAG} and {@code Guard.UNPARRYABLE_TAG}, and Combo Clash's
	 * block is let down for it); a lunge goes through a plain block (tagged unblockable), not a parry in its window. Then
	 * the set's own reach (a Verdant's stretch) lands its blow.
	 */
	public static void beforeHit(ServerPlayer player) {
		Swing swing = SWINGS.get(player.getUUID());
		if (swing == null) {
			return;
		}
		if (!swing.held && !swing.lunge) {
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
						// a parry in its window still meets a lunge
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
	}

	/** Combo Clash's damage for {@code player}'s blow {@code variant} on {@code target}, as our move sets change it. */
	private static float damage(ServerPlayer player, LivingEntity target, int variant, float damage) {
		ClashMoveSet owner = owner(player);
		return owner == null ? damage : owner.damage(player, target, variant, damage, held(player));
	}

	/**
	 * Andy (2026-11-28): "there should also be ways to cancel your string into combos using moves". {@code player}'s
	 * string, if one is under way, gives way at once (its swing stops, nothing buffered follows), so a move made now
	 * plays clean: any power key, a combat art, the air combo's launcher, pull-up and enemy step. Nothing without Combo Clash.
	 */
	public static void giveWay(ServerPlayer player) {
		if (giveWay == null) {
			return;
		}
		try {
			giveWay.invoke(null, player);
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't cut Combo Clash's string short", e);
			giveWay = null;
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

	/** Server: how many blows each player's string under way has thrown, this one included ({@link #comboIndex}). */
	private static final java.util.Map<java.util.UUID, Integer> STRING_BLOWS = new java.util.HashMap<>();

	/**
	 * From {@code CombatManagerMixin}: the variant Combo Clash picked for the blow it's starting, and the one it gets. Its
	 * uppercut and downslam (Andy: "i like everything about except the air combos") are a plain fourth blow; the uppercut's
	 * jump is remembered, and as that blow lands it's our launcher instead ({@link #landed}).
	 */
	public static int variant(int variant) {
		if (variant == UPPERCUT && starting != null) {
			JUMP_FINISHER.put(starting.getUUID(), starting.level().getGameTime());
		}
		startingVariant = variant == UPPERCUT || variant == DOWNSLAM ? FOURTH : variant;
		return startingVariant;
	}

	/**
	 * From {@code CombatManagerMixin}: Combo Clash is about to play its motion for the blow it's starting on {@code player}.
	 * True when one of our own move sets throws it instead ({@link #SETS}, asked in order, the first to take it owning the
	 * blow), so its motion is left out.
	 */
	public static boolean ownSwing(ServerPlayer player, float rate) {
		java.util.UUID id = player.getUUID();
		SWINGS.remove(id);
		OWNERS.remove(id);
		Long jumped = JUMP_FINISHER.get(id);
		boolean fourth = startingVariant >= FOURTH;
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
		return owned == null || player.level().getGameTime() - owned.at() > OWNED_TICKS ? null : owned.set();
	}

	/** Our move sets, in the order they're asked ({@link #SETS}). */
	private static void addSets() {
		addSet(com.jaymospowers.power.zfighter.ApeClash.SET);
		addSet(com.jaymospowers.power.chrono.ChronoClash.SET);
		addSet(com.jaymospowers.power.web.WebClash.SET);
		addSet(com.jaymospowers.boxing.BoxingClash.SET);
		addSet(com.jaymospowers.power.zfighter.ZFighterCombo.CLASH_SET);
		addSet(com.jaymospowers.combat.KatanaForms.CLASH_SET);
		addSet(com.jaymospowers.power.zfighter.ZFighterSwordTechnique.CLASH_SET);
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
		return at != null && player.level().getGameTime() - at <= DASH_BLOW_TICKS;
	}

	/**
	 * From {@code CombatManagerMixin}, as Combo Clash's dash ({@code dir}: 0 forward, 1 back, 2 and 3 the sides) starts
	 * working: a swing under way ends (nothing buffered follows, the string keeps its place, so the next click throws the
	 * next blow), and inside a string the dash is ready again {@link #STRING_DASH_COOLDOWN} ticks after the last one.
	 */
	public static void beforeDash(ServerPlayer player, int dir) {
		dashInString = false;
		if (action == null || peek == null) {
			return;
		}
		try {
			Object state = peek.invoke(null, player);
			if (state == null) {
				return;
			}
			long at = (long)now.invoke(null, player);
			if ((boolean)stunned.invoke(state, at)) {
				// stunned, its dash is the evasive: left as it is
				return;
			}
			long last = lastM1.getLong(state);
			dashInString = last > 0L && at - last <= STRING_TICKS;
			long ready = dashReady.getLong(state);
			if (dashInString && ready > at) {
				ready = Math.min(ready, ready - dashCooldown.getInt(state) + STRING_DASH_COOLDOWN);
				dashReady.setLong(state, ready);
			}
			if (at < ready) {
				// still cooling down: no dash, and the swing goes on
				return;
			}
			if (action.get(state) == actionM1) {
				giveWay(player);
				cancelAction.invoke(state);
			}
			// the body is the dash's now: a blow of ours still being drawn would set the limbs over a leaning body
			ClashMoveSet owner = owner(player);
			SWINGS.remove(player.getUUID());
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
	}

	/** From {@code CombatManagerMixin}: the cooldown (ticks, before its own config scale) for the dash being worked out. */
	public static int dashCooldown() {
		return dashInString ? STRING_DASH_COOLDOWN : DASH_COOLDOWN;
	}

	/** Our forward and back dash's motions ({@code assets/jaymospowers/animations/clash_dash.json}, tools/gen_clash_dash.py). */
	public static final String DASH_FRONT = "jaymospowers:dash_front", DASH_BACK = "jaymospowers:dash_back";
	/** Server: when each player's last dash went, if it went back (the backflip is chained on it). */
	private static final java.util.Map<java.util.UUID, Long> BACK_DASHED = new java.util.HashMap<>();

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

	/** Whether {@code player} dashed back in Combo Clash's combat mode no more than {@code ticks} ago (server). */
	public static boolean backDashed(ServerPlayer player, int ticks) {
		Long at = BACK_DASHED.get(player.getUUID());
		return at != null && player.level().getGameTime() - at <= ticks;
	}

	/** A dash of Combo Clash's under way ends here (the backflip off it goes now): it pushes no further, and its motion eases out. */
	public static void endDash(ServerPlayer player) {
		BACK_DASHED.remove(player.getUUID());
		if (peek == null || anim == null) {
			return;
		}
		try {
			Object state = peek.invoke(null, player);
			if (state != null) {
				dashTicks.setInt(state, 0);
			}
			anim.invoke(null, player, GIVE_WAY);
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't end Combo Clash's dash", e);
			anim = null;
		}
	}

	private static Method anim;
	/** Combo Clash's own "stop the motion" clip name (its clients end whatever is playing on it). */
	public static final String GIVE_WAY = "!give_way";

	/** From {@code CombatManagerMixin}, as the dash call ends: a dash that went clears the wait before the next blow. */
	public static void afterDash(ServerPlayer player, int dir) {
		if (action == null || peek == null) {
			return;
		}
		try {
			Object state = peek.invoke(null, player);
			if (state == null || dashTicks.getInt(state) != CLASH_DASH_TICKS) {
				return;
			}
			long at = (long)now.invoke(null, player);
			if (m1Ready.getLong(state) > at) {
				m1Ready.setLong(state, at);
			}
			BACK_DASHED.remove(player.getUUID());
			if (dir == 1) {
				BACK_DASHED.put(player.getUUID(), player.level().getGameTime());
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't clear Combo Clash's blow wait after a dash", e);
			action = null;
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

	/** One of its blows landed on {@code target}: a jump finisher launches it as our air combo does. */
	private static void landed(ServerPlayer player, LivingEntity target, int variant, float damage) {
		ClashMoveSet owner = owner(player);
		if (owner != null) {
			owner.landed(player, target, variant, damage);
		}
		Long at = JUMP_FINISHER.get(player.getUUID());
		if (variant != FOURTH || at == null) {
			return;
		}
		JUMP_FINISHER.remove(player.getUUID());
		if (player.level().getGameTime() - at <= 20) {
			com.jaymospowers.mortal.AirCombo.finisherLaunch(player, target);
		}
	}

	private static final net.minecraft.resources.Identifier EARLY = JaymosPowers.id("before_combo_clash");

	/** A dash Combo Clash has only just started on {@code player}: cut short. */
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
