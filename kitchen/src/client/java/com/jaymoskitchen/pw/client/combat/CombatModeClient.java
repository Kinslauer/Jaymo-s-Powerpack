package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.pw.JaymosPowers;
import com.jaymoskitchen.pw.armory.Lash;
import com.jaymoskitchen.pw.client.JaymosPowersClient;
import com.jaymoskitchen.pw.client.LockOnClient;
import com.jaymoskitchen.pw.client.finisher.FinisherClient;
import com.jaymoskitchen.pw.combat.CombatMode;
import com.jaymoskitchen.pw.combat.CombatStance;
import com.jaymoskitchen.pw.combat.Guard;
import com.jaymoskitchen.pw.core.Ledge;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

/**
 * The client of Kitchen's own combat mode ({@link CombatMode}; Andy's Vanilla+ pick, 2026-12-10: "build our own combat
 * mode and 3 to 4 hit strings in Kitchen"). It works as Powers' did:
 * <ul>
 * <li>Off the first time, then as you last left it. Only its key (the grave key, as in Powers) and the ] wheel's Combat
 * Mode slot ({@link #toggle}) turn it on and off (Andy's Vanilla+ pick, 2026-12-11: hits, hostiles in sight and locks no
 * longer do). Off, you fight as in vanilla ({@code combat.Fights}). Anyone who can't fight just now is out of it until they can.</li>
 * <li>While it's on, a click is the string's next blow ({@link CombatMode.Blow}, at the lock-on or what's under the
 * crosshair), and the key held makes it a heavy. Holding the key never throws another blow.</li>
 * <li>On the ground, Shift and a click within {@link #LAUNCHER_WINDOW} of each other, in either order, are the launcher
 * ({@link CombatMode.Launch}; Andy, 2026-12-12: "change the launcher to a buffered crouch (shift) + attack, like
 * deepwoken does it"). Jump is only ever a jump.</li>
 * <li>The click is still vanilla's (and our other moves') where the string has nothing to do ({@link #yieldsAttack}): in
 * the air, digging a block with no fight about (a weapon only one it's the tool for, or anything with Shift held), an
 * execution (Shift at someone helpless), a flail or whip, a couched spear, an item
 * in use or a guard up, on a ledge, in a grapple, or a bash held. Our own attack callbacks run first ({@link
 * #BEFORE_CLASH}).</li>
 * </ul>
 */
public final class CombatModeClient {
	/** A phase of the client's tick and attack events that runs before the string's (which is in the default phase). */
	public static final Identifier BEFORE_CLASH = JaymosPowers.id("before_combat_mode");

	static {
		ClientTickEvents.START_CLIENT_TICK.addPhaseOrdering(BEFORE_CLASH, Event.DEFAULT_PHASE);
		ClientPreAttackCallback.EVENT.addPhaseOrdering(BEFORE_CLASH, Event.DEFAULT_PHASE);
	}

	/** Off the ground this many ticks (or flying), the attack key is vanilla's; a hop over a step stays the string's. */
	private static final int AIR_TICKS = 3;
	/** How near a foe makes a click at a block the string's rather than a dig (blocks). */
	private static final double FIGHT_NEAR = 6.0;
	/** The sounds of the switch: a blade drawn as it goes on, sheathed as it goes off (heard by you only). */
	private static final net.minecraft.sounds.SoundEvent DRAW = net.minecraft.sounds.SoundEvent.createVariableRangeEvent(JaymosPowers.id("armed.draw")),
		SHEATHE = net.minecraft.sounds.SoundEvent.createVariableRangeEvent(JaymosPowers.id("armed.sheathe"));

	private static @Nullable KeyMapping key;
	private static int airTicks;
	/** Whether combat mode is on, and whether the player wants it on (its key, the wheel). */
	private static boolean on, playerOn;
	/** {@link #yieldsAttack}, worked out once a tick. */
	private static long yieldTick = Long.MIN_VALUE;
	private static boolean yieldCached, helplessCached;
	/** What the server was last told: the attack key held, and combat mode on. */
	private static boolean heldSent, stanceSent;
	/**
	 * The launcher's buffer (Andy's picks, 2026-12-13): in combat mode, on the ground, Shift and a click within this many
	 * ticks of each other (0.3 s), in either order, throw the launcher. Shift held down counts the whole time it's held.
	 */
	public static final int LAUNCHER_WINDOW = 6;
	/** Shift as it was last tick, and when it last went down (game time). */
	private static boolean shiftWas;
	private static long shiftPressedAt = Long.MIN_VALUE;
	/** When a click last went to the string on the ground (game time), and when the launcher was last asked for. */
	private static long clickedAt = Long.MIN_VALUE, launchAskedAt = Long.MIN_VALUE;
	/**
	 * The body that was told combat mode is on. A respawn gives you a new one on both sides, and the server's new one starts
	 * out of combat mode, so it's told again ({@link #tick}).
	 */
	private static @Nullable LocalPlayer toldFor;

	private CombatModeClient() {
	}

	public static void init() {
		key = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymoskitchen.combat_mode", InputConstants.KEY_GRAVE,
			JaymosPowersClient.CATEGORY));
		ClientTickEvents.START_CLIENT_TICK.register(BEFORE_CLASH, minecraft -> {
			KeyMapping k = key;
			while (k != null && k.consumeClick()) {
				if (minecraft.player != null) {
					toggle();
				}
			}
			shiftTick(minecraft);
			syncHeld(minecraft);
		});
		ClientPreAttackCallback.EVENT.register(BEFORE_CLASH, (minecraft, player, clicks) -> {
			// (sent before the blow, so the server knows the key is held from its first tick)
			syncHeld(minecraft);
			if (clicks > 0) {
				// a swing raises a lowered guard: combat mode is back on for the lock
				LockOnClient.guardDown = -1;
				// (asked for before the blow is sent, so the server knows the blow is the launcher)
				launcherClick(minecraft, player);
			}
			return false;
		});
		ClientPreAttackCallback.EVENT.register(CombatModeClient::attack);
		ClientTickEvents.END_CLIENT_TICK.register(CombatModeClient::tick);
		ClientPlayConnectionEvents.JOIN.register((handler, sender, minecraft) -> {
			on = false;
			// (Vanilla+) as you last left it: off the first time
			playerOn = com.jaymoskitchen.pw.client.ViewToggles.combatMode();
			heldSent = false;
			stanceSent = false;
			shiftWas = false;
			shiftPressedAt = clickedAt = launchAskedAt = Long.MIN_VALUE;
			toldFor = null;
		});
	}

	/** Whether combat mode is on for us. */
	public static boolean active() {
		return on;
	}

	/** Whether combat mode is off for us (the lock is then the social one). */
	public static boolean off() {
		return !on;
	}

	/**
	 * The player's own switch: its key and the ] wheel's Combat Mode slot, the only things that turn it on or off (Andy's
	 * Vanilla+ pick, 2026-12-11). It's remembered on this PC ({@link com.jaymoskitchen.pw.client.ViewToggles#combatMode}),
	 * and a blade is heard drawn as it goes on, sheathed as it goes off; nothing is shown.
	 */
	public static void toggle() {
		boolean want = !playerOn;
		playerOn = want;
		com.jaymoskitchen.pw.client.ViewToggles.combatMode(want);
		if (!want) {
			// locked on one of the people fighting you: your guard goes down to them, to talk
			LockOnClient.lowerGuard();
		} else {
			LockOnClient.guardDown = -1;
		}
		LocalPlayer player = Minecraft.getInstance().player;
		if (player != null) {
			player.level().playLocalSound(player.getX(), player.getY(), player.getZ(), want ? DRAW : SHEATHE,
				net.minecraft.sounds.SoundSource.PLAYERS, 0.6F, want ? 1.0F : 0.95F, false);
		}
	}

	/** The attack key: in combat mode, and where the string has something to do, the next blow (vanilla's attack and digging stand aside). */
	private static boolean attack(Minecraft minecraft, LocalPlayer player, int clicks) {
		// (at someone helpless the click is still a blow, a plain one: held there, it's the execution's: FinisherClient)
		if (!on || yieldsClick()) {
			return false;
		}
		if (clicks > 0 && ClientPlayNetworking.canSend(CombatMode.Blow.TYPE)) {
			ClientPlayNetworking.send(new CombatMode.Blow(target(minecraft)));
		}
		// (held: the server makes the blow a heavy; holding never throws another)
		return true;
	}

	/** The blow's target: the lock-on, else what's under the crosshair, else none (the server looks along the swing). */
	private static int target(Minecraft minecraft) {
		LivingEntity locked = LockOnClient.locked();
		if (locked != null && locked.isAlive()) {
			return locked.getId();
		}
		Entity aimed = minecraft.hitResult instanceof EntityHitResult hit ? hit.getEntity() : minecraft.crosshairPickEntity;
		return aimed != null && aimed.isAlive() ? aimed.getId() : CombatMode.NO_TARGET;
	}

	/**
	 * Whether the attack key held is ours (or vanilla's) just now rather than the string's: {@link #yieldsClick}, or the
	 * crosshair on someone helpless with Sneak held, where it's the execution's ({@code FinisherClient#aimingAtHelpless}).
	 * See the class note for the list.
	 */
	public static boolean yieldsAttack() {
		return yieldsClick() || helplessCached;
	}

	/**
	 * Whether a click is ours (or vanilla's) just now rather than the string's next blow. A click at someone helpless is
	 * still a blow (Andy, Vanilla+ 2026-12-11: "COMBAT MODE IS still broken, after a swing or two the animations no longer
	 * show": a foe knocked down under a third of its health, or with its posture broken, took every click for an
	 * execution, and a tap there drew nothing). Only Sneak with the press executes (Andy, 2026-12-12: "shift m1 in combat"),
	 * and that click is vanilla's ({@code yields}); any other click with Shift is the launcher's.
	 */
	public static boolean yieldsClick() {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player == null || minecraft.level == null) {
			return false;
		}
		long now = minecraft.level.getGameTime();
		if (now != yieldTick) {
			yieldTick = now;
			yieldCached = yields(minecraft, player);
			helplessCached = FinisherClient.aimingAtHelpless(minecraft);
		}
		return yieldCached;
	}

	private static boolean yields(Minecraft minecraft, LocalPlayer player) {
		ItemStack main = player.getMainHandItem();
		return FinisherClient.aimingAtHelpless(minecraft) || airTicks >= AIR_TICKS || player.getAbilities().flying || digging(minecraft, player, main)
			|| Lash.isFlail(main.getItem()) || Lash.isWhip(main) || SpearCouch.spear(main)
			|| player.isUsingItem() || Guard.raised(player) || Ledge.onLedge(player) || com.jaymoskitchen.pw.combat.Seize.grappling(player)
			|| BashClient.holdsAttack(minecraft) || ShieldBangClient.holdsAttack(minecraft);
	}

	/**
	 * At a block: a pick, shovel or hoe always digs it; anything else does when there's no fight about, but a weapon only
	 * at a block it's the tool for (an axe at a log). Swung at the ground or the grass it's the string's blow (Andy,
	 * Vanilla+ 2026-12-11: "the combat animations stopped showing after the first few strikes": the axe swung at the
	 * grass with no foe near was taken for a dig, and the dig drew nothing). Sneaking still digs anything with no fight about;
	 * in one, Shift and a click are the launcher.
	 */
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
		if (!player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(FIGHT_NEAR),
			mob -> mob.isAlive() && (mob instanceof Enemy || mob.isAggressive())).isEmpty()) {
			return false;
		}
		if (player.isShiftKeyDown() || com.jaymoskitchen.pw.combat.Armed.kind(main) == null) {
			return true;
		}
		BlockState block = player.level().getBlockState(hit.getBlockPos());
		return block.getDestroySpeed(player.level(), hit.getBlockPos()) > 0.0F
			&& (main.isCorrectToolForDrops(block) || main.getDestroySpeed(block) > 1.0F);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			return;
		}
		if (player != toldFor) {
			// a new body (a respawn): the server knows nothing of what the last one was told (left as it was, combat mode
			// stayed on here and off there, and every click was swallowed with nothing thrown)
			// (the held key is kept by name over there, so it stands as it was told)
			toldFor = player;
			stanceSent = false;
		}
		airTicks = player.onGround() || player.isInWater() || player.isPassenger() || player.onClimbable() ? 0 : airTicks + 1;
		if (LockOnClient.guardDown >= 0 && !LockOnClient.guardLowered()) {
			// the lock let go of them, or moved on: the guard is up again
			LockOnClient.guardDown = -1;
		}
		boolean fit = !player.isSpectator() && !CombatMode.cantFight(player);
		// (Vanilla+, Andy's pick, 2026-12-11) only your own switch puts it on: no hit, hostile in sight or lock does
		on = fit && playerOn;
		if (on != stanceSent && ClientPlayNetworking.canSend(CombatStance.Mode.TYPE)) {
			stanceSent = on;
			ClientPlayNetworking.send(new CombatStance.Mode(on));
		}
		syncHeld(minecraft);
	}

	private static void syncHeld(Minecraft minecraft) {
		if (minecraft.player == null) {
			return;
		}
		// the attack key held in combat mode makes a blow a held one (once it's held it stays so till let go: looking at a
		// block, say, doesn't let a heavy fly)
		boolean down = on && minecraft.options.keyAttack.isDown() && minecraft.gui.screen() == null && (heldSent || !yieldsAttack());
		if (down != heldSent && ClientPlayNetworking.canSend(CombatMode.Held.TYPE)) {
			heldSent = down;
			ClientPlayNetworking.send(new CombatMode.Held(down));
		}
	}

	/**
	 * Whether the arm is the string's just now: the attack key held in combat mode for a blow (a heavy charging, from the
	 * press on, before the server has caught it as held), or a heavy still held on the server. Holding it digs nothing and
	 * uses nothing (Andy, Vanilla+ 2026-12-11: "held heavy attacks still let blocks break and other interactions, it should
	 * be held as the arm is in use charging an attack"; {@code HeldInputMixin}).
	 */
	public static boolean armCharging(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || !on) {
			return false;
		}
		if (minecraft.options.keyAttack.isDown() && minecraft.gui.screen() == null && (heldSent || !yieldsAttack())) {
			return true;
		}
		com.jaymoskitchen.pw.combat.HeavyHold.Hold hold = player.getAttached(com.jaymoskitchen.pw.combat.HeavyHold.HOLD);
		return hold != null && hold.released() < 0L;
	}

	/** Whether this client is holding the attack key in combat mode, for a heavy. */
	public static boolean attackHeld() {
		return heldSent;
	}

	/**
	 * Whether Shift is the launcher's just now: in combat mode, on the ground (not hopping), nothing else in front, and Shift
	 * held or pressed within {@link #LAUNCHER_WINDOW}. An execution on the one in the crosshair comes first (it's in
	 * {@link #yields}: "a foe who is helpless still gets the finisher").
	 */
	private static boolean launcherShift(Minecraft minecraft, LocalPlayer player, long now) {
		return on && minecraft.gui.screen() == null && airTicks == 0 && player.onGround() && !player.isPassenger()
			&& (minecraft.options.keyShift.isDown() || now - shiftPressedAt <= LAUNCHER_WINDOW) && !yieldsAttack();
	}

	/** A click (before the string's): with Shift the launcher's, it's asked for; otherwise it's kept for a Shift just after. */
	private static void launcherClick(Minecraft minecraft, LocalPlayer player) {
		if (minecraft.level == null || !on) {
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
		if (ClientPlayNetworking.canSend(CombatMode.Launch.TYPE)) {
			ClientPlayNetworking.send(new CombatMode.Launch());
		}
	}
}
