package com.jaymospowers.client.compat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.armory.Lash;
import com.jaymospowers.client.LockOnClient;
import com.jaymospowers.client.combat.GuardKeyClient;
import com.jaymospowers.client.dino.DinoClient;
import com.jaymospowers.client.finisher.FinisherClient;
import com.jaymospowers.client.power.chrono.ChronoFlowClient;
import com.jaymospowers.client.power.web.WebSymbioteClient;
import com.jaymospowers.client.power.zfighter.ApeSmashClient;
import com.jaymospowers.client.power.zfighter.RaceHoldClient;
import com.jaymospowers.client.power.zfighter.ZFighterPowerClient;
import com.jaymospowers.combat.Guard;
import com.jaymospowers.combat.GuardKey;
import com.jaymospowers.compat.ComboClashCompat;
import com.jaymospowers.core.Ledge;
import com.jaymospowers.power.chrono.ChronoFlow;
import com.jaymospowers.power.gravity.GravityPower;
import com.jaymospowers.power.wind.WindStaffSurge;
import com.jaymospowers.power.zfighter.ZFighterGrab;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Our side of Combo Clash (shipped as its unmodified jar, "Combo Clash" by HanHoYoung; see {@link ComboClashCompat}).
 * <p>
 * Andy (2026-11-28): "the "combat mode" should be standard, and what chrono drops into when he uses time flow". Andy
 * (2026-12-01) turned that round: "now combat mode should be off by default. you can turn it on with the key, toolbelt, or
 * hostile lock on". So its combat mode is off when you join; its own key (the grave key, set by {@code KeyConflicts})
 * turns it on and off for the rest of the session, and so does the ] wheel's Combat Mode slot ({@link #toggle}). Picking
 * a weapon from the toolbelt or the weapon wheel no longer turns it on (Andy, 2026-12-07: Tab "constantly switches and
 * the input gets lost"); a hit or a hostile in sight puts it on for a while instead ({@link #rouse}). Chrono's Time Flow puts it on
 * whatever that key said, and when the flow ends it goes back to the player's choice. Andy (2026-11-29): "combat mode
 * should be enabled whenever you lock on, if it wasnt already. and it should turn back off after the lock on if you had
 * it disabled": a lock-on puts it on the same way ({@link LockOnClient#fightLock}). Andy (2026-12-01): "outside of combat
 * mode, the lock on is a single small dot, only to signify what you are looking at, from there you can greet antagonize or
 * compliment npcs": so only a lock on a monster, or on someone already set on a fight, puts it on; a lock on someone you
 * might talk to leaves it as the player has it, and the lock is the social one ({@link LockOnClient#soft}). Anyone who can't fight just now
 * ({@link ComboClashCompat#cantFight}: downed, carried, fainting, tied hand and foot, crippled) is out of it until they can.
 * It's set straight on its own flag (Combo Clash tells its server itself), so the camera is left as the player has it.
 * <p>
 * While it's on its 4-hit strings, dash and block are the fight, and the rest of ours steps around it:
 * <ul>
 * <li>The attack key is still ours (and vanilla's) where its string has nothing to do ({@link #yieldsAttack}, asked by
 * {@code ClientCombatMixin} both for the click and for the key held): in the air (the air combo's juggle, slam and enemy
 * step are the air game; its server keeps every blow of its string on the ground, {@code CombatManagerMixin}), digging a
 * block with no fight about, at someone downed or helpless, unaware, chokeable or worn down for a quick kill (the
 * finishers and the Quiet Word, {@link FinisherClient#aimingAtHelpless}), a flail or whip, an item in use or a
 * guard up, riding a dinosaur, a gravity grip, a ledge, the symbiote's hold, and the powers' own held moves (a Z Fighter's
 * grab, ape smash and race hold, Time Flow's lunges, the Staff Surge). Our own attack callbacks also run first
 * ({@link #BEFORE_CLASH}). Our move sets are the string's blows instead ({@code ComboClashCompat}'s sets): a Z Fighter's
 * martial arts (his hold combo stands aside), Webbed Fists, Boxing's styles (its own click-a-punch stands aside), the
 * katana forms, Chrono's overclocked flurry (its held flurry stands aside), Sword Technique, the Great Ape's swipes and
 * Better Combat's weapon swings.</li>
 * <li>Q drops what's in hand as ever (Combo Clash's dash is on Left Alt here, so it no longer needs Q).</li>
 * <li>F is its block, unless one of the powers has it for a guard or counter ({@link GuardKeyClient#powerOwns}) or
 * something that blocks is in hand ({@link GuardKey#guards}): its shield block turned the shield aside, and its weapon
 * block went round our guard, so there were no sparks, no parry and no shield moves.</li>
 * <li>Better Combat's swings and our region swings: Better Combat sees no weapon in the hand ({@code ToolSwingGateMixin}).</li>
 * <li>Alt is its dash, cut short on the server ({@link ComboClashCompat}); held, it goes on into our long roll, crouch
 * and prone ({@code DodgeClient}).</li>
 * <li>Our arm and body poses give way while one of its motions is playing on that player ({@link #moving}).</li>
 * </ul>
 * Everything is reached by reflection or by {@code @Pseudo} mixins, so nothing breaks when Combo Clash isn't installed.
 */
public final class ComboClashClient {
	/** A phase of the client's tick and attack events that runs before Combo Clash's (which is in the default phase). */
	public static final Identifier BEFORE_CLASH = JaymosPowers.id("before_combo_clash");

	static {
		ClientTickEvents.START_CLIENT_TICK.addPhaseOrdering(BEFORE_CLASH, Event.DEFAULT_PHASE);
		ClientPreAttackCallback.EVENT.addPhaseOrdering(BEFORE_CLASH, Event.DEFAULT_PHASE);
	}

	/**
	 * Off the ground this many ticks (or flying), the attack key is vanilla's and our air combo's (Andy, 2026-11-28: "i
	 * like everything about except the air combos ... along with or enemy step for air combat"); a hop over a step stays its.
	 */
	private static final int AIR_TICKS = 3;
	private static int airTicks;

	/** How near a foe makes a click at a block the string's rather than a dig (blocks). */
	private static final double FIGHT_NEAR = 6.0;

	private static Field combatMode, syncState;
	private static Method syncStun;
	private static KeyMapping toggle;
	private static Field clickCount;
	private static Method playing;
	/** Combat mode as we left it last tick, whether the player wants it on (its key, the toolbelt), and whether they pressed its key this tick. */
	private static boolean seen, playerOn, togglePressed;
	/** {@link #yieldsAttack}, worked out once a tick. */
	private static long yieldTick = Long.MIN_VALUE;
	private static boolean yieldCached;

	private ComboClashClient() {
	}

	public static void init() {
		if (!FabricLoader.getInstance().isModLoaded(ComboClashCompat.MOD_ID)) {
			return;
		}
		try {
			Class<?> combat = Class.forName("com.comboclash.client.ClientCombat");
			combatMode = combat.getField("combatMode");
			toggle = (KeyMapping) combat.getField("TOGGLE").get(null);
			clickCount = KeyMapping.class.getDeclaredField("clickCount");
			clickCount.setAccessible(true);
			syncState = combat.getField("state");
			syncStun = Class.forName("com.comboclash.net.S2CSync").getMethod("stun");
			playing = Class.forName("com.comboclash.client.CombatAnim").getMethod("playing", AbstractClientPlayer.class);
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't reach Combo Clash's client (a newer Combo Clash?); our combat won't step aside for it", e);
			combatMode = null;
			playing = null;
			return;
		}
		ClientTickEvents.START_CLIENT_TICK.register(BEFORE_CLASH, minecraft -> {
			// its key's press is still waiting for its own tick: a press now is the player's choice
			try {
				togglePressed = clickCount.getInt(toggle) > 0;
			} catch (ReflectiveOperationException | RuntimeException e) {
				togglePressed = false;
			}
			shiftTick(minecraft);
			syncHeld(minecraft, active());
		});
		ClientPreAttackCallback.EVENT.register(BEFORE_CLASH, (minecraft, player, clickCountArg) -> {
			// the launcher's ask goes first too, so the blow Combo Clash starts on it is the launcher from its first tick
			if (clickCountArg > 0) {
				launcherClick(minecraft, player);
			}
			// send Held(true) before Combo Clash's own pre-attack sends C2SAction(M1), so the server knows LMB is held on tick 0
			syncHeld(minecraft, active());
			if (clickCountArg > 0) {
				stringBlow(minecraft);
			}
			// (busy-fighting picks) a swing raises a lowered guard: combat mode is back on for the lock
			LockOnClient.guardDown = -1;
			return false;
		});
		ClientTickEvents.END_CLIENT_TICK.register(ComboClashClient::tick);
		ClientPlayConnectionEvents.JOIN.register((handler, sender, minecraft) -> {
			seen = false;
			// off till the player puts it on
			playerOn = false;
			rousedUntil = 0L;
			calmUntil = 0L;
			lastHurtTime = 0;
			heldSent = false;
			stanceSent = false;
			shiftWas = false;
			shiftPressedAt = Long.MIN_VALUE;
			clickedAt = Long.MIN_VALUE;
			launchAskedAt = Long.MIN_VALUE;
		});
	}

	/** Whether Combo Clash's combat mode is on for us. */
	public static boolean active() {
		if (combatMode == null) {
			return false;
		}
		try {
			return combatMode.getBoolean(null);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/**
	 * The player's own switch (Andy, 2026-12-07: "it should no longer fire on tab because it constantly switches and the
	 * input gets lost. Can it be on a button in the gesture wheel or a free button"): the ] wheel's Combat Mode slot, and
	 * Combo Clash's own key (the grave key). The toolbelt (Tab) and the weapon wheel no longer touch it. Turning it off also
	 * ends a spell it was put on for by a hit or a hostile in sight ({@link #roused}).
	 */
	public static void toggle() {
		boolean on = !(playerOn || active());
		playerOn = on;
		if (!on) {
			calm();
			// (busy-fighting picks) locked on one of the people fighting you: your guard goes down to them, to talk
			LockOnClient.lowerGuard();
		} else {
			LockOnClient.guardDown = -1;
		}
	}

	/** Turned off by hand: a spell it was put on for ends, and a hostile merely in sight doesn't put it back on for a while. */
	private static void calm() {
		rousedUntil = 0L;
		Minecraft minecraft = Minecraft.getInstance();
		calmUntil = minecraft.level == null ? 0L : minecraft.level.getGameTime() + ROUSE_TICKS;
	}

	/** Whether Combo Clash is here, so combat mode can be switched (the ] wheel greys its slot out without it). */
	public static boolean present() {
		return combatMode != null;
	}

	/**
	 * Andy (2026-12-07): it should "auto activate if you are hit or targeting a hostile". Struck by something living (a
	 * mob, a player, or what one of them shot or threw), or looking at a hostile within {@link #ROUSE_SIGHT} blocks in plain
	 * view, it goes on for {@link #ROUSE_TICKS}, kept going while the fight does, then back to the player's choice.
	 */
	private static void rouse(Minecraft minecraft, LocalPlayer player) {
		long now = player.level().getGameTime();
		if (LockOnClient.guardLowered()) {
			// (busy-fighting picks) guard lowered to talk: nothing rouses it until it's raised again
			rousedUntil = 0L;
			lastHurtTime = player.hurtTime;
			return;
		}
		boolean hit = player.hurtTime > lastHurtTime && player.getLastDamageSource() != null
			&& player.getLastDamageSource().getEntity() instanceof net.minecraft.world.entity.LivingEntity by && by != player;
		lastHurtTime = player.hurtTime;
		if (hit || now >= calmUntil && (now + player.getId()) % ROUSE_EVERY == 0 && aimingAtHostile(player)) {
			rousedUntil = now + ROUSE_TICKS;
		}
	}

	/** Whether {@code player} looks straight at a hostile (a monster, or a mob set on a fight) within sight, nothing between. */
	private static boolean aimingAtHostile(LocalPlayer player) {
		net.minecraft.world.phys.Vec3 eye = player.getEyePosition();
		net.minecraft.world.phys.Vec3 reach = player.getLookAngle().scale(ROUSE_SIGHT);
		net.minecraft.world.phys.Vec3 end = eye.add(reach);
		BlockHitResult wall = player.level().clip(new net.minecraft.world.level.ClipContext(eye, end, net.minecraft.world.level.ClipContext.Block.COLLIDER,
			net.minecraft.world.level.ClipContext.Fluid.NONE, player));
		if (wall.getType() != HitResult.Type.MISS) {
			end = wall.getLocation();
		}
		net.minecraft.world.phys.EntityHitResult seen = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(player, eye, end,
			player.getBoundingBox().expandTowards(reach).inflate(1.0), e -> e instanceof Mob mob && mob.isAlive() && (mob instanceof Enemy || mob.isAggressive()),
			eye.distanceToSqr(end));
		return seen != null;
	}

	/** How long (ticks) a hit or a hostile in sight keeps combat mode on, how far it looks (blocks), and how often (ticks). */
	private static final int ROUSE_TICKS = 200, ROUSE_EVERY = 4;
	private static final double ROUSE_SIGHT = 16.0;
	/** Until when (game time) a hit or a hostile in sight has it on, and the hurt time last tick (a rise is a new hit). */
	private static long rousedUntil, calmUntil;
	private static int lastHurtTime;

	/** Whether Combo Clash is here and its combat mode is off for us (the lock is then the social one, {@code LockOnClient#soft}). */
	public static boolean off() {
		return combatMode != null && !active();
	}

	/** Whether Combo Clash has us stunned: Alt is its evasive then, not our dodge. */
	public static boolean stunned() {
		if (combatMode == null || syncStun == null) {
			return false;
		}
		try {
			Object state = syncState.get(null);
			return active() && state != null && (int)syncStun.invoke(state) > 0;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/** Whether one of Combo Clash's motions is playing on the player drawn as {@code state}. */
	public static boolean moving(AvatarRenderState state) {
		return moving(state, false);
	}

	public static boolean moving(AvatarRenderState state, boolean allowRun) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null || !(minecraft.level.getEntity(state.id) instanceof AbstractClientPlayer player)) {
			return false;
		}
		String clip = motion(player);
		return clip != null && !(allowRun && clip.equals("run"));
	}

	/** The Combo Clash motion playing on {@code player} ("dash_front", "m1_2" and so on), or null for none. */
	public static String motion(AbstractClientPlayer player) {
		if (playing == null) {
			return null;
		}
		try {
			Object name = playing.invoke(null, player);
			return name == null ? null : name.toString();
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	/** Whether Combo Clash is playing a dash on {@code player} (its sidesteps, or our forward and back ones). */
	public static boolean dashing(AbstractClientPlayer player) {
		String name = motion(player);
		return name != null && (name.startsWith("dash_") || name.startsWith("jaymospowers:dash_"));
	}

	private static Method giveWay;
	private static boolean cutLost;

	/**
	 * Our own dodge is starting on {@code player} (Andy, 2026-12-03: "the cancel should actually cancel the previous
	 * animation and clearly play the dash"): the blow Combo Clash is drawing stops here and now, the same cut its server
	 * sends everyone a moment later ({@code ComboClashCompat#dodged}), so the dash is drawn clean from its first frame. A
	 * heavy still held is carried through the dodge (its server keeps it) and is left: it isn't drawn under the dodge
	 * ({@code PlayerPoserMixin}) and is there again after.
	 */
	public static void cutForDodge(AbstractClientPlayer player) {
		if (cutLost || motion(player) == null) {
			return;
		}
		com.jaymospowers.combat.HeavyHold.Hold heavy = player.getAttached(com.jaymospowers.combat.HeavyHold.HOLD);
		if (heavy != null && heavy.released() < 0L) {
			return;
		}
		try {
			if (giveWay == null) {
				giveWay = Class.forName("com.comboclash.client.CombatAnim").getMethod("giveWay", AbstractClientPlayer.class);
			}
			giveWay.invoke(null, player);
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't cut Combo Clash's motion for a dodge", e);
			cutLost = true;
		}
	}

	/**
	 * From {@code PlayerPoserMixin}: whether Combo Clash's motion isn't drawn on {@code player} just now, because one of our
	 * dodges has the body (a swing it cancelled, or a heavy carried through it, stays out from under the dash). Your own arms
	 * seen from your eyes are left to it.
	 */
	public static boolean dodgeHasBody(AbstractClientPlayer player) {
		Minecraft minecraft = Minecraft.getInstance();
		if (player == minecraft.player && minecraft.options.getCameraType().isFirstPerson()) {
			return false;
		}
		return com.jaymospowers.client.stamina.EvadePose.holdsBody(player);
	}

	/**
	 * From {@code CombatAnimMixin}: how many ticks Combo Clash fades a motion it's starting on {@code player} in over. A
	 * blow out of a dash (one of our dodges, or its own dash in the air) is a hard cut, none (Andy, 2026-12-03: "the dash
	 * itself can be canceled into the punch animation, dont try to blend it"); anything else as it would.
	 */
	public static int fadeIn(AbstractClientPlayer player, int ticks) {
		return dashing(player) || com.jaymospowers.client.stamina.EvadePose.cutIn(player) ? 0 : ticks;
	}

	/**
	 * Whether Combo Clash's block (on F) stands aside for a power's own guard or counter, our raise of what's held, or a bash
	 * or kick letting the guard down, just now; and always out of combat mode, where F only swaps hands ({@code GuardKeyClient}).
	 */
	public static boolean blockYields() {
		LocalPlayer player = Minecraft.getInstance().player;
		return player != null && (!active() || GuardKeyClient.powerOwns(player) || GuardKey.guards(player) || com.jaymospowers.client.combat.BashClient.guardDown());
	}

	/**
	 * Whether the attack key is ours (or vanilla's) just now rather than Combo Clash's string: its click goes on to vanilla
	 * and our own callbacks, and holding it sends no string. See the class note for the list.
	 */
	public static boolean yieldsAttack() {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player == null || minecraft.level == null) {
			return false;
		}
		long now = minecraft.level.getGameTime();
		if (now != yieldTick) {
			yieldTick = now;
			yieldCached = yields(minecraft, player);
		}
		return yieldCached;
	}

	private static boolean yields(Minecraft minecraft, LocalPlayer player) {
		ItemStack main = player.getMainHandItem();
		// (Shift held is the launcher's here, not a reason to step aside: launcherClick)
		return airTicks >= AIR_TICKS || player.getAbilities().flying || digging(minecraft, player, main) || FinisherClient.aimingAtHelpless(minecraft)
			|| Lash.isFlail(main) || Lash.isWhip(main) || com.jaymospowers.client.combat.SpearCouch.spear(main) || player.isUsingItem() || Guard.raised(player)
			|| DinoClient.riddenDino() != null || player.getAttached(GravityPower.GRIP) != null && !com.jaymospowers.client.power.gravity.GravityPowerClient.juggleBlow(minecraft, player) || Ledge.onLedge(player)
			|| WebSymbioteClient.inputLocked()
			|| ZFighterGrab.holding(player) || ApeSmashClient.holdsAttack(minecraft) || RaceHoldClient.holding() || ZFighterPowerClient.holdCombo()
			|| ChronoFlowClient.ownsAttack(player) || WindStaffSurge.eligible(player) || com.jaymospowers.combat.Seize.grappling(player)
			|| com.jaymospowers.client.combat.BashClient.holdsAttack(minecraft)
			|| com.jaymospowers.client.implant.ArmToolsClient.holdsAttack(minecraft) || com.jaymospowers.client.TailHoldClient.active(minecraft)
			|| com.jaymospowers.client.power.darktide.DarktidePowerClient.holdingStrong()
			|| com.jaymospowers.client.armory.BayonetClient.ownsAttack(player);
	}

	/** At a block: a pick, shovel or hoe always digs it; anything else does when there's no fight about. */
	private static boolean digging(Minecraft minecraft, LocalPlayer player, ItemStack main) {
		if (!(minecraft.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
			return false;
		}
		if (main.is(ItemTags.PICKAXES) || main.is(ItemTags.SHOVELS) || main.is(ItemTags.HOES)) {
			return true;
		}
		if (LockOnClient.locked() != null) {
			return false;
		}
		return player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(FIGHT_NEAR),
			mob -> mob.isAlive() && (mob instanceof Enemy || mob.isAggressive())).isEmpty();
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || combatMode == null) {
			return;
		}
		airTicks = player.onGround() || player.isInWater() || player.isPassenger() || player.onClimbable() ? 0 : airTicks + 1;
		boolean mode = active();
		if (mode != seen && togglePressed) {
			// its own key: the player's choice for the rest of the session
			playerOn = mode;
			if (!mode) {
				calm();
				// (busy-fighting picks) locked on one of the people fighting you: your guard goes down to them, to talk
				LockOnClient.lowerGuard();
			} else {
				LockOnClient.guardDown = -1;
			}
		}
		if (LockOnClient.guardDown >= 0 && !LockOnClient.guardLowered()) {
			// the lock let go of them, or moved on: the guard is up again
			LockOnClient.guardDown = -1;
		}
		boolean fit = !player.isSpectator() && !ComboClashCompat.cantFight(player);
		rouse(minecraft, player);
		// (busy-fighting picks) your guard lowered to talk: their blows don't put it back up, only your swing, the key, or a new lock
		boolean roused = !LockOnClient.guardLowered() && player.level().getGameTime() < rousedUntil;
		// a lock on someone who means to fight (a monster, or anyone set on a fight) puts it on; a lock on someone to talk to
		// leaves it as the player has it, the social lock's dot (LockOnClient#soft)
		boolean want = fit && (playerOn || roused || ChronoFlow.on(player) || LockOnClient.fightLock());
		if (want != mode) {
			try {
				combatMode.setBoolean(null, want);
			} catch (ReflectiveOperationException | RuntimeException e) {
				JaymosPowers.LOGGER.warn("Couldn't set Combo Clash's combat mode", e);
				combatMode = null;
				return;
			}
		}
		seen = want;
		boolean stance = want;
		if (stance != stanceSent && net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.canSend(com.jaymospowers.combat.CombatStance.Mode.TYPE)) {
			stanceSent = stance;
			net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new com.jaymospowers.combat.CombatStance.Mode(stance));
		}
		syncHeld(minecraft, want);
	}

	private static void syncHeld(Minecraft minecraft, boolean want) {
		if (minecraft.player == null) {
			return;
		}
		// the attack key held in combat mode makes a blow a held one (ComboClashCompat.Held)
		// (once it's held it stays so till let go: looking at a block, say, doesn't let a heavy fly)
		boolean down = want && minecraft.options.keyAttack.isDown() && minecraft.gui.screen() == null && (heldSent || !yieldsAttack());
		if (down != heldSent && net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.canSend(ComboClashCompat.Held.TYPE)) {
			heldSent = down;
			net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new ComboClashCompat.Held(down));
		}
	}

	/**
	 * A click that is the string's: the next blow, for Reason's own string engine ({@code combat.strings.StringEngine}),
	 * which throws the strings in place of Combo Clash (its own click still goes, and the server turns it down). At what's
	 * aimed at, with Jump held or not. Sent after the launcher's ask, so the blow it starts can be the launcher.
	 */
	private static void stringBlow(Minecraft minecraft) {
		if (minecraft.player == null || combatMode == null || !active() || minecraft.gui.screen() != null || yieldsAttack()
			|| !net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.canSend(com.jaymospowers.combat.strings.StringEngine.Blow.TYPE)) {
			return;
		}
		int target = minecraft.hitResult instanceof net.minecraft.world.phys.EntityHitResult hit ? hit.getEntity().getId()
			: com.jaymospowers.combat.strings.StringEngine.NO_TARGET;
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
			new com.jaymospowers.combat.strings.StringEngine.Blow(target, minecraft.options.keyJump.isDown()));
	}

	/** Whether this client is currently holding LMB in combat mode for a charged heavy. */
	public static boolean attackHeld() {
		return heldSent;
	}

	/** Whether the server was last told the attack key is held. */
	private static boolean heldSent;
	/** Whether the server was last told combat mode is on ({@code CombatStance}). */
	private static boolean stanceSent;

	/**
	 * The launcher's buffer (Andy, 2026-12-12: "change the launcher to a buffered crouch (shift) + attack, like deepwoken
	 * does it"; the picks, 2026-12-13): in combat mode, on the ground, Shift and a click within this many ticks of each
	 * other (0.3 s), in either order, throw the launcher. Shift held down counts the whole time it's held.
	 */
	public static final int LAUNCHER_WINDOW = 6;
	/** Shift as it was last tick, and when it last went down (game time). */
	private static boolean shiftWas;
	private static long shiftPressedAt = Long.MIN_VALUE;
	/** When a click last went to the string on the ground (game time), and when the launcher was last asked for. */
	private static long clickedAt = Long.MIN_VALUE, launchAskedAt = Long.MIN_VALUE;

	/**
	 * Whether Shift is the launcher's just now: in combat mode, on the ground (not hopping), nothing else in front, and Shift
	 * held or pressed within {@link #LAUNCHER_WINDOW}. A finisher, a stealth kill, a choke or a quick kill on the one in the
	 * crosshair comes first (they're in {@link #yields}: "a foe who hasn't seen you still gets the stealth kill").
	 */
	private static boolean launcherShift(Minecraft minecraft, LocalPlayer player, long now) {
		return combatMode != null && active() && minecraft.gui.screen() == null && airTicks == 0 && player.onGround() && !player.isPassenger()
			&& (minecraft.options.keyShift.isDown() || now - shiftPressedAt <= LAUNCHER_WINDOW) && !yieldsAttack();
	}

	/** A click (before Combo Clash's own): with Shift the launcher's, it's asked for; otherwise it's kept for a Shift just after. */
	private static void launcherClick(Minecraft minecraft, LocalPlayer player) {
		if (minecraft.level == null || combatMode == null || !active()) {
			return;
		}
		long now = minecraft.level.getGameTime();
		if (launcherShift(minecraft, player, now)) {
			askLauncher(now);
		} else if (player.onGround() && !yieldsAttack()) {
			clickedAt = now;
		}
	}

	/** Every tick: Shift going down just after a click on the ground turns that blow into the launcher, if it hasn't landed yet. */
	private static void shiftTick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || minecraft.level == null) {
			return;
		}
		boolean shift = minecraft.options.keyShift.isDown() && minecraft.gui.screen() == null;
		long now = minecraft.level.getGameTime();
		if (shift && !shiftWas) {
			shiftPressedAt = now;
			if (now - clickedAt <= LAUNCHER_WINDOW && clickedAt > launchAskedAt && launcherShift(minecraft, player, now)) {
				askLauncher(now);
			}
		}
		shiftWas = shift;
	}

	private static void askLauncher(long now) {
		launchAskedAt = now;
		clickedAt = Long.MIN_VALUE;
		if (net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.canSend(ComboClashCompat.Launch.TYPE)) {
			net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new ComboClashCompat.Launch());
		}
	}
}
