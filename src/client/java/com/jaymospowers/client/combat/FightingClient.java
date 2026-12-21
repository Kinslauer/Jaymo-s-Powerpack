package com.jaymospowers.client.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.armory.Lash;
import com.jaymospowers.client.JaymosPowersClient;
import com.jaymospowers.client.LockOnClient;
import com.jaymospowers.client.dino.DinoClient;
import com.jaymospowers.client.finisher.FinisherClient;
import com.jaymospowers.client.power.chrono.ChronoFlowClient;
import com.jaymospowers.client.power.web.WebSymbioteClient;
import com.jaymospowers.client.power.zfighter.ApeSmashClient;
import com.jaymospowers.client.power.zfighter.RaceHoldClient;
import com.jaymospowers.client.power.zfighter.ZFighterPowerClient;
import com.jaymospowers.combat.CombatStance;
import com.jaymospowers.combat.Fighting;
import com.jaymospowers.combat.Guard;
import com.jaymospowers.combat.GuardKey;
import com.jaymospowers.combat.StandDown;
import com.jaymospowers.core.Ledge;
import com.jaymospowers.power.chrono.ChronoFlow;
import com.jaymospowers.power.gravity.GravityPower;
import com.jaymospowers.power.wind.WindStaffSurge;
import com.jaymospowers.power.zfighter.ZFighterGrab;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

/**
 * Combat mode on this side: our own switch now (Andy, 2026-12-16: "combat mode keeps the same rules and key, now our own
 * switch"; it was Combo Clash's flag until it came out, {@link Fighting}).
 * <p>
 * Andy (2026-11-28): "the "combat mode" should be standard, and what chrono drops into when he uses time flow". Andy
 * (2026-12-01) turned that round: "now combat mode should be off by default. you can turn it on with the key, toolbelt, or
 * hostile lock on". So it's off when you join; its key (the grave key, {@link #KEY}) turns it on and off for the rest of
 * the session, and so does the ] wheel's Combat Mode slot ({@link #toggle}). A hit or a hostile in sight
 * puts it on for a while ({@link #rouse}). Andy (2026-12-20): "I want combat mode entered immediately when striking with
 * any weapon or fists, and upon selecting a weapon with tab": a swing with fists or a weapon at anything but a block puts
 * it on before that very click is read, so the click is already the string's blow ({@link #struck}), for as long as a hit
 * would; a weapon drawn from the toolbelt puts it on as the key does ({@link #beltDrew}).
 * Chrono's Time Flow puts it on whatever that key said,
 * and when the flow ends it goes back to the player's choice. Andy (2026-11-29): "combat mode should be enabled whenever
 * you lock on, if it wasnt already. and it should turn back off after the lock on if you had it disabled": a lock-on puts
 * it on the same way ({@link LockOnClient#fightLock}). Andy (2026-12-01): "outside of combat mode, the lock on is a single
 * small dot": only a lock on a monster, or on someone already set on a fight, puts it on ({@link LockOnClient#soft}). A
 * training spar puts it on too. Anyone who can't fight just now ({@link Fighting#cantFight}) is out of it until they can.
 * <p>
 * While it's on, the string, the dash and bare hands' block are the fight, and the rest of ours steps around them:
 * <ul>
 * <li>A click is the string's next blow ({@code combat.strings.StringEngine}), and vanilla's own attack doesn't go; the
 * attack key is still ours (and vanilla's) where the string has nothing to do ({@link #yieldsAttack}): in the air (the air
 * combo's juggle, slam and enemy step), at someone downed or helpless, unaware, chokeable or worn down for a quick kill
 * ({@link FinisherClient#aimingAtHelpless}), a flail or whip, an item in use or a guard up, riding a dinosaur, a gravity
 * grip, a ledge, the symbiote's hold, and the powers' own held moves. Our own attack callbacks run first
 * ({@link #BEFORE_CLASH}).</li>
 * <li>F with nothing in hand that blocks is bare hands' block ({@code combat.BareGuard}), unless a power has the key for
 * its guard or counter ({@link GuardKeyClient#powerOwns}) or a bash or kick has the guard down.</li>
 * <li>Alt on the ground is our dodge; in the air, the air dash once a jump; stunned, the evasive ({@code DodgeClient}
 * sends {@link Fighting.Dash}).</li>
 * <li>Stunned, you can't move, jump, strike or use anything; with bare fists up you walk slowly and can't jump; held to a
 * blow or a dash you walk slowly, and the hotbar keeps its slot ({@code FightInputMixin}).</li>
 * </ul>
 * Under the crosshair, the evasive's meter and the dash's cooldown, while either is filling ({@link #hud}).
 */
public final class FightingClient {
	/** A phase of the client's tick and attack events that runs before the fight's own (which is in the default phase). */
	public static final Identifier BEFORE_CLASH = JaymosPowers.id("before_fight");

	static {
		ClientTickEvents.START_CLIENT_TICK.addPhaseOrdering(BEFORE_CLASH, Event.DEFAULT_PHASE);
		ClientPreAttackCallback.EVENT.addPhaseOrdering(BEFORE_CLASH, Event.DEFAULT_PHASE);
	}

	/** Combat mode's key: the grave key (`, left of 1), where it always was. */
	public static @Nullable KeyMapping KEY;

	/**
	 * Off the ground this many ticks (or flying), the attack key is vanilla's and our air combo's (Andy, 2026-11-28: "i like
	 * everything about except the air combos ... along with or enemy step for air combat"); a hop over a step stays the string's.
	 */
	private static final int AIR_TICKS = 3;
	private static int airTicks;
	/** Combat mode now, and whether the player wants it on (its key, the ] wheel). */
	private static boolean on, playerOn;
	/** {@link #yieldsAttack}, worked out once a tick. */
	private static long yieldTick = Long.MIN_VALUE;
	private static boolean yieldCached;
	/** Whether the server was last told bare hands' block is asked for. */
	private static boolean blockSent;
	/** The hotbar slot held to a blow, and until when (game time) a click holds it. */
	private static int keptSlot = -1;
	private static long clickHold = Long.MIN_VALUE;
	/** After a click, the hotbar slot is kept this long besides the blow itself (ticks). */
	private static final int CLICK_HOLD = 4;

	private FightingClient() {
	}

	public static void init() {
		KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.combat_mode", InputConstants.KEY_GRAVE,
			JaymosPowersClient.CATEGORY));
		ClientTickEvents.START_CLIENT_TICK.register(BEFORE_CLASH, minecraft -> {
			shiftTick(minecraft);
			syncHeld(minecraft, active());
			if (stunned()) {
				// (stunned: no blow, no right click, nothing kept for later)
				while (minecraft.options.keyUse.consumeClick()) {
					// spent
				}
			}
		});
		ClientPreAttackCallback.EVENT.register(BEFORE_CLASH, (minecraft, player, clicks) -> {
			// (Andy's Kingdom Come pick m3) bound blade to blade, a click is a push, nothing else
			if (BladeBindClient.bound()) {
				if (clicks > 0) {
					BladeBindClient.mash();
				}
				return true;
			}
			if (clicks > 0) {
				// (Andy, 2026-12-20) a swing with fists or a weapon puts combat mode on first, so this click is the string's
				struck(minecraft, player);
			}
			// the launcher's ask goes first, so the blow the click starts is the launcher from its first tick
			if (clicks > 0) {
				launcherClick(minecraft, player);
			}
			// Held(true) before the blow, so the server knows the key is down on its first tick
			syncHeld(minecraft, active());
			if (clicks > 0) {
				stringBlow(minecraft);
				masterStrike(minecraft);
			}
			// (busy-fighting picks) a swing raises a lowered guard: combat mode is back on for the lock
			LockOnClient.guardDown = -1;
			return false;
		});
		// in combat mode a click is the string's, not vanilla's attack (where it's ours, it goes on: yieldsAttack)
		ClientPreAttackCallback.EVENT.register((minecraft, player, clicks) -> {
			if (!active() || yieldsAttack()) {
				return false;
			}
			if (clicks > 0) {
				clickHold = player.level().getGameTime() + CLICK_HOLD;
			}
			return true;
		});
		ClientTickEvents.END_CLIENT_TICK.register(FightingClient::tick);
		ClientPlayConnectionEvents.JOIN.register((handler, sender, minecraft) -> {
			on = false;
			// off till the player puts it on
			playerOn = false;
			rousedUntil = 0L;
			struckUntil = 0L;
			beltDrawUntil = Long.MIN_VALUE;
			calmUntil = 0L;
			lastHurtTime = 0;
			heldSent = false;
			stanceSent = false;
			blockSent = false;
			shiftWas = false;
			shiftPressedAt = Long.MIN_VALUE;
			clickedAt = Long.MIN_VALUE;
			launchAskedAt = Long.MIN_VALUE;
			keptSlot = -1;
			lastSteer = com.jaymospowers.combat.strings.Steer.NONE;
			lastSteerAt = Long.MIN_VALUE;
			askedAt = Long.MIN_VALUE;
			sprintStopAt = Long.MIN_VALUE;
			sprintHeldOff = false;
		});
		HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, JaymosPowers.id("fight_meters"), FightingClient::hud);
	}

	/** Whether combat mode is on for us. */
	public static boolean active() {
		return on;
	}

	/**
	 * The player's own switch (Andy, 2026-12-07: "it should no longer fire on tab ... Can it be on a button in the gesture
	 * wheel or a free button"): the ] wheel's Combat Mode slot, and the key. Turning it off also ends a spell it was put on
	 * for by a hit or a hostile in sight ({@link #rouse}).
	 */
	public static void toggle() {
		boolean want = !(playerOn || active());
		playerOn = want;
		if (!want) {
			calm();
			// (busy-fighting picks) locked on one of the people fighting you: your guard goes down to them, to talk
			LockOnClient.lowerGuard();
			// (Andy, 2026-12-17) turned off by hand mid-fight: you stand down, and those who can be are calmed (StandDown)
			standDown();
			if (ClientPlayNetworking.canSend(StandDown.Off.TYPE)) {
				ClientPlayNetworking.send(StandDown.Off.INSTANCE);
			}
		} else {
			LockOnClient.guardDown = -1;
		}
	}

	/**
	 * Andy (2026-12-17): "holstering during a fight, or exiting combat mode should calm those who can be". Combat mode put off
	 * by hand, or a weapon put away by Tab's bare hands with it off ({@code ToolbeltScreen}): the server is told (bare hands
	 * tell it themselves) and, while those near make up their minds ({@link #stoodDown}), a blow taken or a hostile in sight
	 * doesn't put combat mode back on ({@link #rouse}).
	 */
	public static void standDown() {
		Minecraft minecraft = Minecraft.getInstance();
		askedAt = minecraft.level == null ? Long.MIN_VALUE : minecraft.level.getGameTime();
		rousedUntil = 0L;
	}

	/**
	 * Whether we've just stood down: while those near make up their minds ({@link StandDown#WAIT}, by the server's word, or
	 * {@link #ASK_TICKS} after we asked), a blow taken doesn't put combat mode back on. One taken after that does, as ever,
	 * and that ends the standing down.
	 */
	public static boolean stoodDown(LocalPlayer player) {
		long now = player.level().getGameTime(), since = StandDown.since(player);
		return since >= 0L && now - since <= StandDown.WAIT || askedAt != Long.MIN_VALUE && now - askedAt <= ASK_TICKS;
	}

	/** When (game time) we last stood down, and how long that alone holds it before the server's word comes back (ticks). */
	private static long askedAt = Long.MIN_VALUE;
	private static final int ASK_TICKS = 10;

	/** Turned off by hand: a spell it was put on for ends, and a hostile merely in sight doesn't put it back on for a while. */
	private static void calm() {
		rousedUntil = 0L;
		struckUntil = 0L;
		beltDrawUntil = Long.MIN_VALUE;
		Minecraft minecraft = Minecraft.getInstance();
		calmUntil = minecraft.level == null ? 0L : minecraft.level.getGameTime() + ROUSE_TICKS;
	}

	/**
	 * A swing was clicked (Andy, 2026-12-20: "combat mode entered immediately when striking with any weapon or fists"): with
	 * bare fists or a weapon in hand ({@code Armed#kind}), at anything but a block (digging stays vanilla's), combat mode goes
	 * on now, and stays on {@link #ROUSE_TICKS} past the last such swing. It's put on here and the server told before the
	 * click is read, so that first click is already the string's blow and not vanilla's swing. A swing also ends a stand-down.
	 */
	private static void struck(Minecraft minecraft, LocalPlayer player) {
		if (minecraft.gui.screen() != null || player.isSpectator() || Fighting.cantFight(player)
			|| minecraft.hitResult != null && minecraft.hitResult.getType() == HitResult.Type.BLOCK) {
			return;
		}
		ItemStack main = player.getMainHandItem();
		if (!main.isEmpty() && com.jaymospowers.combat.Armed.kind(main) == null) {
			return;
		}
		struckUntil = player.level().getGameTime() + ROUSE_TICKS;
		askedAt = Long.MIN_VALUE;
		if (!on) {
			on = true;
			// (read fresh: the cached answer was worked out with combat mode off)
			yieldTick = Long.MIN_VALUE;
			sendStance();
		}
	}

	/**
	 * A weapon was drawn from the toolbelt, by its menu or a tap of Tab (Andy, 2026-12-20: combat mode "upon selecting a
	 * weapon with tab"): once it's in hand ({@link #BELT_DRAW_TICKS} to arrive from the server), combat mode goes on as its
	 * key puts it on, until it's put off. Bare hands or a tool drawn leave it as it is, and so does a weapon put away into
	 * an empty slot (only a hand whose item changed counts).
	 */
	public static void beltDrew() {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player == null) {
			beltDrawUntil = Long.MIN_VALUE;
			return;
		}
		beltDrawUntil = player.level().getGameTime() + BELT_DRAW_TICKS;
		beltMain = player.getMainHandItem().copy();
		beltOff = player.getOffhandItem().copy();
	}

	/** Until when (game time) a toolbelt draw may still put combat mode on as its weapon arrives, and how long it waits (ticks). */
	private static long beltDrawUntil = Long.MIN_VALUE;
	/** What each hand held as the draw was asked for: only a hand that changes since has drawn something. */
	private static ItemStack beltMain = ItemStack.EMPTY, beltOff = ItemStack.EMPTY;
	private static final int BELT_DRAW_TICKS = 10;

	/** Whether {@code stack} is a weapon drawn from the belt that puts combat mode on: a melee weapon, a bow or crossbow, a trident, a thrown weapon. */
	private static boolean beltWeapon(ItemStack stack) {
		return !stack.isEmpty() && (com.jaymospowers.combat.Armed.kind(stack) != null
			|| stack.getItem() instanceof net.minecraft.world.item.ProjectileWeaponItem || stack.is(net.minecraft.world.item.Items.TRIDENT)
			|| stack.getItem() instanceof com.jaymospowers.armory.ThrowingWeaponItem);
	}

	/** Tells the server whether combat mode is on, if that changed. */
	private static void sendStance() {
		if (on != stanceSent && ClientPlayNetworking.canSend(CombatStance.Mode.TYPE)) {
			stanceSent = on;
			ClientPlayNetworking.send(new CombatStance.Mode(on));
		}
	}

	/** Whether combat mode can be switched (always: it's ours). */
	public static boolean present() {
		return true;
	}

	/**
	 * Andy (2026-12-07): it should "auto activate if you are hit or targeting a hostile". Struck by something living, or
	 * looking at a hostile within {@link #ROUSE_SIGHT} blocks in plain view, it goes on for {@link #ROUSE_TICKS}, kept going
	 * while the fight does, then back to the player's choice.
	 */
	private static void rouse(LocalPlayer player) {
		long now = player.level().getGameTime();
		if (LockOnClient.guardLowered() || stoodDown(player)) {
			// (busy-fighting picks) guard lowered to talk: nothing rouses it until it's raised again; nor while stood down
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
	/** Until when (game time) a swing of fists or a weapon keeps it on ({@link #struck}). */
	private static long struckUntil;
	private static int lastHurtTime;

	/** Whether combat mode is off for us (the lock is then the social one, {@code LockOnClient#soft}). */
	public static boolean off() {
		return !active();
	}

	/** What the server last said of our fight ({@link Fighting.Shown}), or null. */
	private static Fighting.@Nullable Shown shown() {
		LocalPlayer player = Minecraft.getInstance().player;
		return player == null ? null : player.getAttached(Fighting.SHOWN);
	}

	/** Whether we're stunned in combat mode: Alt is the evasive then, not our dodge. */
	public static boolean stunned() {
		Minecraft minecraft = Minecraft.getInstance();
		Fighting.Shown shown = shown();
		return active() && shown != null && minecraft.level != null && minecraft.level.getGameTime() < shown.stunUntil();
	}

	/** Whether we're held to a blow or a dash just now (slowed, the hotbar kept). */
	public static boolean locked() {
		Minecraft minecraft = Minecraft.getInstance();
		Fighting.Shown shown = shown();
		return active() && shown != null && minecraft.level != null && minecraft.level.getGameTime() < shown.lockUntil();
	}

	/** Whether bare hands' block is asked for just now (slowed, no jump). */
	public static boolean blocking() {
		return blockSent;
	}

	/** Whether a dash or the evasive is being shown on the player drawn as {@code state}. */
	public static boolean moving(AvatarRenderState state) {
		return moving(state, false);
	}

	public static boolean moving(AvatarRenderState state, boolean allowRun) {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.level != null && minecraft.level.getEntity(state.id) instanceof AbstractClientPlayer player && motion(player) != null;
	}

	/**
	 * The fight's own motion being shown on {@code player} (a dash's or the evasive's clip, {@code fight_dash_front} and the
	 * rest; drawn by {@code CoreMotionPal}), or null for none. The string's blows are drawn as Better Combat's swings.
	 */
	public static @Nullable String motion(AbstractClientPlayer player) {
		Fighting.Dashed dashed = player.getAttached(Fighting.DASHED);
		if (dashed == null || player.level().getGameTime() - dashed.start() > Fighting.dashShown(dashed.way())) {
			return null;
		}
		return Fighting.dashClip(dashed.way());
	}

	/** Whether a dash (not the evasive) is being shown on {@code player}. */
	public static boolean dashing(AbstractClientPlayer player) {
		Fighting.Dashed dashed = player.getAttached(Fighting.DASHED);
		return dashed != null && dashed.way() != Fighting.EVASIVE && player.level().getGameTime() - dashed.start() <= Fighting.dashShown(dashed.way());
	}

	/**
	 * Our own dodge is starting on {@code player} (Andy, 2026-12-03: "the cancel should actually cancel the previous
	 * animation and clearly play the dash"): the blow being drawn stops here and now, as the server cuts it a moment later
	 * ({@code Fighting#dodged}), so the dash is drawn clean from its first frame. A heavy still held is carried through the
	 * dodge and is left.
	 */
	public static void cutForDodge(AbstractClientPlayer player) {
		com.jaymospowers.combat.HeavyHold.Hold heavy = player.getAttached(com.jaymospowers.combat.HeavyHold.HOLD);
		if (!active() || heavy != null && heavy.released() < 0L) {
			return;
		}
		com.jaymospowers.client.compat.BetterCombatClashClient.stop(player);
	}

	/** Whether bare hands' block stands aside just now: a power's guard or counter, something in hand that blocks, a bash. */
	public static boolean blockYields() {
		LocalPlayer player = Minecraft.getInstance().player;
		return player == null || !active() || GuardKeyClient.powerOwns(player) || GuardKey.guards(player) || BashClient.guardDown();
	}

	/**
	 * Whether the attack key is ours (or vanilla's) just now rather than the string's: its click goes on to vanilla and our
	 * own callbacks, and holding it sends nothing. See the class note for the list.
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
		return airTicks >= AIR_TICKS || player.getAbilities().flying || FinisherClient.aimingAtHelpless(minecraft)
			|| Lash.isFlail(main) || Lash.isWhip(main) || SpearCouch.spear(main) || player.isUsingItem() || Guard.raised(player)
			|| DinoClient.riddenDino() != null || player.getAttached(GravityPower.GRIP) != null && !com.jaymospowers.client.power.gravity.GravityPowerClient.juggleBlow(minecraft, player) || Ledge.onLedge(player)
			|| WebSymbioteClient.inputLocked()
			|| ZFighterGrab.holding(player) || ApeSmashClient.holdsAttack(minecraft) || RaceHoldClient.holding() || ZFighterPowerClient.holdCombo()
			|| ChronoFlowClient.ownsAttack(player) || WindStaffSurge.eligible(player) || com.jaymospowers.combat.Seize.grappling(player)
			|| BashClient.holdsAttack(minecraft)
			|| com.jaymospowers.client.implant.ArmToolsClient.holdsAttack(minecraft) || com.jaymospowers.client.TailHoldClient.active(minecraft)
			|| com.jaymospowers.client.power.darktide.DarktidePowerClient.holdingStrong()
			|| com.jaymospowers.client.armory.BayonetClient.ownsAttack(player);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			return;
		}
		airTicks = player.onGround() || player.isInWater() || player.isPassenger() || player.onClimbable() ? 0 : airTicks + 1;
		sprintTick(minecraft, player);
		while (KEY != null && KEY.consumeClick()) {
			if (minecraft.gui.screen() == null) {
				toggle();
			}
		}
		if (LockOnClient.guardDown >= 0 && !LockOnClient.guardLowered()) {
			// the lock let go of them, or moved on: the guard is up again
			LockOnClient.guardDown = -1;
		}
		boolean fit = !player.isSpectator() && !Fighting.cantFight(player);
		long time = player.level().getGameTime();
		if (beltDrawUntil != Long.MIN_VALUE) {
			if (time > beltDrawUntil || time < beltDrawUntil - BELT_DRAW_TICKS) {
				beltDrawUntil = Long.MIN_VALUE;
			} else if (beltWeapon(player.getMainHandItem()) && !ItemStack.matches(player.getMainHandItem(), beltMain)
				|| beltWeapon(player.getOffhandItem()) && !ItemStack.matches(player.getOffhandItem(), beltOff)) {
				// the weapon from the belt is in hand: combat mode on, as its key puts it
				beltDrawUntil = Long.MIN_VALUE;
				if (fit && !playerOn) {
					playerOn = true;
					LockOnClient.guardDown = -1;
				}
			}
		}
		rouse(player);
		// (busy-fighting picks) your guard lowered to talk: their blows don't put it back up, only your swing, the key, or a new lock
		boolean roused = !LockOnClient.guardLowered() && player.level().getGameTime() < rousedUntil;
		// a lock on someone who means to fight puts it on; a lock on someone to talk to leaves it as the player has it
		// (Andy, 2026-12-15) a training spar puts it on for the session (CombatStance.SPAR), whatever the lock
		on = fit && (playerOn || roused || time < struckUntil || ChronoFlow.on(player) || LockOnClient.fightLock()
			|| CombatStance.sparPartner(player) >= 0);
		sendStance();
		syncHeld(minecraft, on);
		// bare hands' block: F held, nothing in hand that blocks, nothing else taking the key
		boolean block = on && GuardKey.localHeld && minecraft.gui.screen() == null && player.getMainHandItem().isEmpty() && !blockYields();
		if (block != blockSent && ClientPlayNetworking.canSend(Fighting.Block.TYPE)) {
			blockSent = block;
			ClientPlayNetworking.send(new Fighting.Block(block));
		}
		// the hotbar keeps its slot through a blow, and a moment after a click
		long now = player.level().getGameTime();
		int slot = player.getInventory().getSelectedSlot();
		if (on && (locked() || now < clickHold)) {
			if (keptSlot < 0) {
				keptSlot = slot;
			} else if (slot != keptSlot) {
				player.getInventory().setSelectedSlot(keptSlot);
			}
		} else {
			keptSlot = -1;
		}
	}

	private static void syncHeld(Minecraft minecraft, boolean want) {
		if (minecraft.player == null) {
			return;
		}
		// the attack key held in combat mode makes a blow a held one (Fighting.Held)
		// (once it's held it stays so till let go: looking at a block, say, doesn't let a heavy fly)
		boolean down = want && minecraft.options.keyAttack.isDown() && minecraft.gui.screen() == null && (heldSent || !yieldsAttack());
		if (down != heldSent && ClientPlayNetworking.canSend(Fighting.Held.TYPE)) {
			heldSent = down;
			ClientPlayNetworking.send(new Fighting.Held(down));
		}
	}

	/**
	 * A click that is the string's: the next blow, for Reason's string engine ({@code combat.strings.StringEngine}). At what's
	 * aimed at, with Jump held or not. Sent after the launcher's ask, so the blow it starts can be the launcher.
	 */
	/**
	 * (Andy's Kingdom Come pick m1) A click with the weapon guard up goes to the server as a master strike's, with the key
	 * held: the string takes no blows while the guard is up, so this is the only way it hears the click.
	 */
	private static void masterStrike(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || !active() || minecraft.gui.screen() != null || stunned() || !Guard.raised(player)
			|| !ClientPlayNetworking.canSend(com.jaymospowers.combat.MasterStrike.Click.TYPE)) {
			return;
		}
		net.minecraft.world.entity.player.Input keys = player.input.keyPresses;
		// (Andy's KingdomCome picks) locked on, the side the mouse flicked the weapon to is the key
		int steer = FlickStanceClient.flicking() ? FlickStanceClient.place()
			: com.jaymospowers.combat.strings.Steer.of(keys.forward(), keys.backward(), keys.left(), keys.right());
		if (com.jaymospowers.combat.strings.Steer.key(steer)) {
			ClientPlayNetworking.send(new com.jaymospowers.combat.MasterStrike.Click(steer));
		}
	}

	private static void stringBlow(Minecraft minecraft) {
		if (minecraft.player == null || !active() || minecraft.gui.screen() != null || yieldsAttack() || stunned()
			|| !ClientPlayNetworking.canSend(com.jaymospowers.combat.strings.StringEngine.Blow.TYPE)) {
			return;
		}
		int target = minecraft.hitResult instanceof net.minecraft.world.phys.EntityHitResult hit ? hit.getEntity().getId()
			: com.jaymospowers.combat.strings.StringEngine.NO_TARGET;
		// (Andy, 2026-12-17: the movement key held at the click steers the blow: W, A, D or S; none goes on in order)
		net.minecraft.world.entity.player.Input keys = minecraft.player.input.keyPresses;
		// (Andy's KingdomCome picks s1, s3) locked on in combat mode, the side the mouse flicked the weapon to steers the
		// blow (up W, left A, right D, down S) and the keys only walk; unlocked, the keys steer as before
		boolean flicked = FlickStanceClient.flicking();
		int steer = flicked ? FlickStanceClient.place()
			: com.jaymospowers.combat.strings.Steer.of(keys.forward(), keys.backward(), keys.left(), keys.right());
		lastSteer = steer;
		lastSteerAt = minecraft.player.level().getGameTime();
		LocalPlayer player = minecraft.player;
		if (player.isSprinting() && player.onGround() && !player.isInWater() && !player.isPassenger()) {
			// (a sprint attack, combat.SprintAttacks: the run carries through it, then the sprint stops till it's started again)
			sprintStopAt = player.level().getGameTime() + com.jaymospowers.combat.SprintAttacks.CARRY_TICKS;
			sprintHeldOff = true;
		}
		ClientPlayNetworking.send(new com.jaymospowers.combat.strings.StringEngine.Blow(target, minecraft.options.keyJump.isDown(), steer));
		FlickStanceClient.blowClicked(player);
		if (flicked && !Guard.raised(player)) {
			// (s5) the swing carries the weapon round to the other side for the next blow (with the guard up the click is a
			// master strike's, masterStrike, and the side stays)
			FlickStanceClient.blown();
		}
	}

	/** When a sprint attack's carry ends and the sprint with it (game time), or {@link Long#MIN_VALUE}. */
	private static long sprintStopAt = Long.MIN_VALUE;
	/** After a sprint attack, the sprint key doesn't start a sprint till it, or the forward key, is let go and pressed again. */
	private static boolean sprintHeldOff;

	/** Whether the sprint is held off just now, after a sprint attack ({@code FightInputMixin}). */
	public static boolean sprintHeldOff() {
		return sprintHeldOff;
	}

	/** A sprint attack's sprint stops as its carry ends, and stays off till it's started afresh (Andy's t4). */
	private static void sprintTick(Minecraft minecraft, LocalPlayer player) {
		if (sprintStopAt != Long.MIN_VALUE && player.level().getGameTime() >= sprintStopAt) {
			sprintStopAt = Long.MIN_VALUE;
			player.setSprinting(false);
		}
		if (sprintHeldOff && sprintStopAt == Long.MIN_VALUE
			&& (!minecraft.options.keyUp.isDown() || !minecraft.options.keySprint.isDown())) {
			sprintHeldOff = false;
		}
	}

	/** The key the last click was steered by ({@code Steer}), and when (game time). */
	private static int lastSteer = com.jaymospowers.combat.strings.Steer.NONE;
	private static long lastSteerAt = Long.MIN_VALUE;
	/** How long after an S click the blow it throws may still be under way (ticks): a buffered one waits a blow. */
	private static final int S_WALK_TICKS = 2 * com.jaymospowers.combat.strings.StringEngine.STRING_TICKS;

	/**
	 * Whether the blow we're held to is an S one, which you walk on through at full pace (Andy's s4: "all except backward,
	 * you can keep moving"); a dash or the evasive still holds you.
	 */
	public static boolean walksOn() {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		return player != null && lastSteer == com.jaymospowers.combat.strings.Steer.S
			&& player.level().getGameTime() - lastSteerAt <= S_WALK_TICKS && motion(player) == null;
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
	 * other (0.3 s), in either order, throw the launcher. Shift held down counts the whole time it's held, but only with no
	 * movement key down ({@link #steering}: Andy, 2026-12-17, W/A/D/S steer wins over the launcher).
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
	 * crosshair comes first (they're in {@link #yields}).
	 */
	private static boolean launcherShift(Minecraft minecraft, LocalPlayer player, long now) {
		return active() && minecraft.gui.screen() == null && airTicks == 0 && player.onGround() && !player.isPassenger()
			// (a Shift never pressed yet is Long.MIN_VALUE: now minus it overflowed below the window, so every click before the
			// first Shift of a session was the launcher)
			&& (minecraft.options.keyShift.isDown() || shiftPressedAt != Long.MIN_VALUE && now - shiftPressedAt <= LAUNCHER_WINDOW)
			&& !yieldsAttack() && !steering(player);
	}

	/**
	 * Whether a movement key is held (Andy, 2026-12-17, his launcher pick l1: "Only Shift + click with no other key held
	 * (W/A/D/S steer wins over the launcher)"): a crouched click with W, A, D or S down is that key's steered blow, not the
	 * launcher.
	 */
	private static boolean steering(LocalPlayer player) {
		net.minecraft.world.entity.player.Input keys = player.input.keyPresses;
		return keys.forward() || keys.backward() || keys.left() || keys.right();
	}

	/** A click: with Shift the launcher's, it's asked for; otherwise it's kept for a Shift just after. */
	private static void launcherClick(Minecraft minecraft, LocalPlayer player) {
		if (minecraft.level == null || !active()) {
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
		if (ClientPlayNetworking.canSend(Fighting.Launch.TYPE)) {
			ClientPlayNetworking.send(new Fighting.Launch());
		}
	}

	// ---- the meters under the crosshair ----

	/** The meters' size (gui pixels) and how far under the crosshair. */
	static final int METER_WIDTH = 24, METER_HEIGHT = 1, METER_BELOW = 10;
	static final int BACK = 0x101010, EVASIVE = 0xE8E2D0, EVASIVE_FULL = 0xF2C14E, DASH = 0x9CC7E8;

	/**
	 * In combat mode, under the crosshair: the evasive's meter while it fills (gold once full, for a moment, then gone), and
	 * the dash's cooldown while it runs. Nothing when both are ready, so the screen stays clear.
	 */
	private static void hud(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		Fighting.Shown shown = shown();
		if (minecraft.player == null || minecraft.level == null || shown == null || !active()) {
			return;
		}
		long now = minecraft.level.getGameTime();
		int x = graphics.guiWidth() / 2 - METER_WIDTH / 2;
		int y = graphics.guiHeight() / 2 + METER_BELOW;
		float evasive = Mth.clamp(shown.evasive() / Fighting.EVASIVE_FULL, 0.0F, 1.0F);
		if (evasive < 1.0F || stunned()) {
			meter(graphics, x, y, evasive, evasive >= 1.0F ? EVASIVE_FULL : EVASIVE);
			y += METER_HEIGHT + 2;
		}
		if (now < shown.dashReady()) {
			float left = Mth.clamp((shown.dashReady() - now) / (float) Fighting.DASH_COOLDOWN, 0.0F, 1.0F);
			meter(graphics, x, y, 1.0F - left, DASH);
		}
	}

	private static void meter(GuiGraphicsExtractor graphics, int x, int y, float fill, int colour) {
		graphics.fill(x - 1, y - 1, x + METER_WIDTH + 1, y + METER_HEIGHT + 1, 0xA0000000 | BACK);
		int filled = Math.round(METER_WIDTH * fill);
		if (filled > 0) {
			graphics.fill(x, y, x + filled, y + METER_HEIGHT, 0xFF000000 | colour);
		}
	}
}
