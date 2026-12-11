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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

/**
 * The client of Kitchen's own combat mode ({@link CombatMode}; Andy's Vanilla+ pick, 2026-12-10: "build our own combat
 * mode and 3 to 4 hit strings in Kitchen"). It works as Powers' did:
 * <ul>
 * <li>Off when you join. Its key (the grave key, as in Powers) and the ] wheel's Combat Mode slot ({@link #toggle}) turn
 * it on and off for the rest of the session. A hit, or a hostile in plain sight, puts it on for a while ({@link #rouse});
 * so does a lock-on onto someone set on a fight ({@link LockOnClient#fightLock}). Anyone who can't fight just now is out
 * of it until they can.</li>
 * <li>While it's on, a click is the string's next blow ({@link CombatMode.Blow}, at the lock-on or what's under the
 * crosshair), and the key held makes it a heavy; Jump held with it is the launcher (its jump is left out, {@link
 * #launcherHold}). Holding the key never throws another blow.</li>
 * <li>The click is still vanilla's (and our other moves') where the string has nothing to do ({@link #yieldsAttack}): in
 * the air, digging a block with no fight about, sneaking, at someone helpless, a flail or whip, a couched spear, an item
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
	/** How long (ticks) a hit or a hostile in sight keeps combat mode on, how far it looks (blocks), and how often (ticks). */
	private static final int ROUSE_TICKS = 200, ROUSE_EVERY = 4;
	private static final double ROUSE_SIGHT = 16.0;

	private static @Nullable KeyMapping key;
	private static int airTicks;
	/** Whether combat mode is on, and whether the player wants it on (its key, the wheel). */
	private static boolean on, playerOn;
	/** Until when (game time) a hit or a hostile in sight has it on, until when a hostile in sight doesn't, and the hurt time last tick. */
	private static long rousedUntil, calmUntil;
	private static int lastHurtTime;
	/** {@link #yieldsAttack}, worked out once a tick. */
	private static long yieldTick = Long.MIN_VALUE;
	private static boolean yieldCached;
	/** What the server was last told: the attack key held, Jump with it, and combat mode on. */
	private static boolean heldSent, heldJumpSent, stanceSent;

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
			syncHeld(minecraft);
		});
		ClientPreAttackCallback.EVENT.register(BEFORE_CLASH, (minecraft, player, clicks) -> {
			// (sent before the blow, so the server knows the key is held from its first tick)
			syncHeld(minecraft);
			if (clicks > 0) {
				// a swing raises a lowered guard: combat mode is back on for the lock
				LockOnClient.guardDown = -1;
			}
			return false;
		});
		ClientPreAttackCallback.EVENT.register(CombatModeClient::attack);
		ClientTickEvents.END_CLIENT_TICK.register(CombatModeClient::tick);
		ClientPlayConnectionEvents.JOIN.register((handler, sender, minecraft) -> {
			on = false;
			playerOn = false;
			rousedUntil = 0L;
			calmUntil = 0L;
			lastHurtTime = 0;
			heldSent = false;
			heldJumpSent = false;
			stanceSent = false;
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

	/** The player's own switch: its key and the ] wheel's Combat Mode slot. Turning it off ends a spell a hit or a hostile put it on for. */
	public static void toggle() {
		boolean want = !(playerOn || on);
		playerOn = want;
		if (!want) {
			calm();
			// locked on one of the people fighting you: your guard goes down to them, to talk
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

	/** Struck by something living, or looking at a hostile in plain view, it goes on for {@link #ROUSE_TICKS}. */
	private static void rouse(LocalPlayer player) {
		long now = player.level().getGameTime();
		if (LockOnClient.guardLowered()) {
			// guard lowered to talk: nothing rouses it until it's raised again
			rousedUntil = 0L;
			lastHurtTime = player.hurtTime;
			return;
		}
		boolean hit = player.hurtTime > lastHurtTime && player.getLastDamageSource() != null
			&& player.getLastDamageSource().getEntity() instanceof LivingEntity by && by != player;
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
		EntityHitResult seen = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(player, eye, end,
			player.getBoundingBox().expandTowards(reach).inflate(1.0), e -> e instanceof Mob mob && mob.isAlive() && (mob instanceof Enemy || mob.isAggressive()),
			eye.distanceToSqr(end));
		return seen != null;
	}

	/** The attack key: in combat mode, and where the string has something to do, the next blow (vanilla's attack and digging stand aside). */
	private static boolean attack(Minecraft minecraft, LocalPlayer player, int clicks) {
		if (!on || yieldsAttack()) {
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

	/** Whether the attack key is ours (or vanilla's) just now rather than the string's. See the class note for the list. */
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
		return player.isShiftKeyDown() || airTicks >= AIR_TICKS || player.getAbilities().flying || digging(minecraft, player, main)
			|| FinisherClient.aimingAtHelpless(minecraft) || Lash.isFlail(main.getItem()) || Lash.isWhip(main) || SpearCouch.spear(main)
			|| player.isUsingItem() || Guard.raised(player) || Ledge.onLedge(player) || com.jaymoskitchen.pw.combat.Seize.grappling(player)
			|| BashClient.holdsAttack(minecraft) || ShieldBangClient.holdsAttack(minecraft);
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
		if (player == null) {
			return;
		}
		airTicks = player.onGround() || player.isInWater() || player.isPassenger() || player.onClimbable() ? 0 : airTicks + 1;
		if (LockOnClient.guardDown >= 0 && !LockOnClient.guardLowered()) {
			// the lock let go of them, or moved on: the guard is up again
			LockOnClient.guardDown = -1;
		}
		boolean fit = !player.isSpectator() && !CombatMode.cantFight(player);
		rouse(player);
		// your guard lowered to talk: their blows don't put it back up, only your swing, the key, or a new lock
		boolean roused = !LockOnClient.guardLowered() && player.level().getGameTime() < rousedUntil;
		on = fit && (playerOn || roused || LockOnClient.fightLock());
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
		// the attack key held in combat mode makes a blow a held one, and Jump held with it the launcher (once it's held it
		// stays so till let go: looking at a block, say, doesn't let a heavy fly)
		boolean down = on && minecraft.options.keyAttack.isDown() && minecraft.gui.screen() == null && (heldSent || !yieldsAttack());
		boolean jump = down && minecraft.options.keyJump.isDown();
		if ((down != heldSent || jump != heldJumpSent) && ClientPlayNetworking.canSend(CombatMode.Held.TYPE)) {
			heldSent = down;
			heldJumpSent = jump;
			ClientPlayNetworking.send(new CombatMode.Held(down, jump));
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
	 * Whether Jump held now is the launcher's: in combat mode, on the ground, with the attack key held for the string. The
	 * jump itself is left out then ({@code CombatLauncherInputMixin}), so holding both doesn't hop you out of the string.
	 */
	public static boolean launcherHold(LocalPlayer player) {
		Minecraft minecraft = Minecraft.getInstance();
		return on && player.onGround() && minecraft.gui.screen() == null && minecraft.options.keyAttack.isDown()
			&& minecraft.options.keyJump.isDown() && !yieldsAttack();
	}
}
