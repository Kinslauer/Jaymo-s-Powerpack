package com.jaymospowers.client.fight;

import com.jaymospowers.client.ScreenShake;
import com.jaymospowers.fight.FightModules;
import com.jaymospowers.fight.Fists;
import com.jaymospowers.fight.Style;
import com.jaymospowers.fight.Swing;
import com.jaymospowers.fight.Wield;
import com.jaymospowers.gear.Greatsword;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

/**
 * Your side of the new fight's swings: a click with a weapon in combat mode is sent to the server as a swing
 * instead of vanilla's (no mining with it either), the server's word on every swing drives {@link SwingAnim}, a blow
 * that lands kicks the camera, and the use key picks up a dropped greatsword you look at.
 */
public final class SwingClient {
	/** The camera's kick when your blade lands (degrees at its peak), more for each body after the first, and how long. */
	static final float KICK = 0.9F, KICK_EACH = 0.35F;
	static final int KICK_TICKS = 5;

	/** The attack button is down on a click that was a swing, and the server hasn't heard it come up. */
	private static boolean down;
	/** That click was the use button's (a pair's right hand), not the attack button's; and the use button is still down on one. */
	private static boolean byUse, useHeld;

	private SwingClient() {
	}

	public static void init() {
		if (!FightModules.SWINGS) {
			// (Enemy Step works without swings, off a foe a power launched)
			AirFightClient.init();
			EnemyStepClient.init();
			return;
		}
		SwingAnim.init();
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(SwingClient::tick);
		ContactClient.init();
		SwingTrails.init();
		GuardClient.init();
		AirFightClient.init();
		EnemyStepClient.init();
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> MobSwingPose.clear());
		ClientPlayNetworking.registerGlobalReceiver(Swing.Phase.TYPE, (payload, context) -> {
			var local = context.client().player;
			if (payload.parried() && local != null && payload.id() == local.getId()) {
				com.jaymospowers.fight.Dodge.predictParry(local);
			}
			if (context.client().level != null && context.client().level.getEntity(payload.id()) instanceof net.minecraft.world.entity.Mob body) {
				MobSwingPose.phase(body, payload);
			} else {
				SwingAnim.phase(payload);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(Swing.Landed.TYPE, (payload, context) -> {
			if (!FightModules.HIT_FEEL) {
				return;
			}
			float bodies = Math.min(3, Math.max(1, payload.count()));
			ScreenShake.add((KICK + KICK_EACH * (bodies - 1)) * payload.weight(), KICK_TICKS, null);
		});
	}

	/** Whether a click now is a swing on the new core, a weapon's or a bare fist's. */
	public static boolean claims(Minecraft client) {
		LocalPlayer player = client.player;
		return FightModules.SWINGS && player != null && client.gui.screen() == null && FightModeClient.active() && Swing.armed(player)
			&& !player.isUsingItem() && !player.isSpectator();
	}

	/** A left click with a weapon, or into a raised shield: true if it was the new core's (and vanilla's attack is skipped). */
	public static boolean attack(Minecraft client) {
		if (GuardClient.bashClaim(client)) {
			ClientPlayNetworking.send(new Swing.Press(com.jaymospowers.fight.Strings.NONE, Wield.ANY));
			return true;
		}
		return (shoots(client) || claims(client) && Fists.style(client.player) != Style.FIST) && press(client, false);
	}

	/** Whether a click now looses an arrow, out of the bow's aimed stance. */
	private static boolean shoots(Minecraft client) {
		return client.player != null && client.gui.screen() == null && FightModeClient.active() && com.jaymospowers.fight.BowStance.shoots(client.player);
	}

	/** A left click with bare hands that nothing else took: true if it was a punch. */
	public static boolean punch(Minecraft client) {
		return claims(client) && Fists.style(client.player) == Style.FIST && press(client, false);
	}

	/** With a weapon in each hand the attack button is the left one's and the use button the right one's, whichever is the main hand. */
	private static byte hand(LocalPlayer player, boolean use) {
		return !Wield.eachHand(player) ? Wield.ANY
			: use == (player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT) ? Wield.MAIN : Wield.OFF;
	}

	private static boolean press(Minecraft client, boolean use) {
		var keys = client.options;
		int direction = com.jaymospowers.fight.Strings.direction(keys.keyUp.isDown(), keys.keyDown.isDown(), keys.keyLeft.isDown(), keys.keyRight.isDown());
		ClientPlayNetworking.send(new Swing.Press(direction, hand(client.player, use)));
		down = true;
		byUse = use;
		return true;
	}

	/** Lets the held blow go when the button comes up, or when something else of yours has taken the hold. */
	private static void tick(Minecraft client) {
		useHeld &= client.options.keyUse.isDown();
		if (!down) {
			return;
		}
		if (client.player == null) {
			down = false;
		} else if (!(byUse ? client.options.keyUse : client.options.keyAttack).isDown() || client.gui.screen() != null || elsewhere()) {
			down = false;
			ClientPlayNetworking.send(new Swing.Release());
		}
	}

	/** A power's or a blood's own hold of the attack button is under way: the click under it stays a click. */
	private static boolean elsewhere() {
		return com.jaymospowers.client.power.zfighter.RaceHoldClient.holding() || com.jaymospowers.client.power.nanite.PunchClient.holding()
			|| com.jaymospowers.client.power.nanite.BackLegsClient.tugging() || com.jaymospowers.client.rig.RigOctoArmsClient.tugging()
			|| com.jaymospowers.client.power.darktide.DarktidePowerClient.holdingStrong();
	}

	/** While the button is held: no mining with a weapon in combat mode, or while holding up a shield. */
	public static boolean holdsAttack(Minecraft client) {
		return claims(client) || shoots(client) || GuardClient.bashClaim(client);
	}

	/**
	 * A right click: true if it picked up a dropped greatsword you were looking at, or was the right hand's swing with a weapon in
	 * each hand. Held, it's one swing. The guard is the guard key's ({@link GuardKeyClient}).
	 */
	public static boolean use(Minecraft client) {
		LocalPlayer player = client.player;
		if (!FightModules.SWINGS || player == null || client.level == null || player.isSpectator()) {
			return false;
		}
		ItemEntity item = aimed(client, player);
		if (item == null) {
			if (!claims(client) || !Wield.eachHand(player)) {
				return false;
			}
			if (!useHeld) {
				useHeld = true;
				press(client, true);
			}
			return true;
		}
		ClientPlayNetworking.send(new Greatsword.Pick(item.getId()));
		return true;
	}

	/** The nearest dropped greatsword you look at within reach, not behind the block you look at. */
	private static @Nullable ItemEntity aimed(Minecraft client, LocalPlayer player) {
		double reach = Greatsword.PICK_REACH;
		if (client.hitResult instanceof BlockHitResult block && block.getType() == HitResult.Type.BLOCK) {
			reach = Math.min(reach, block.getLocation().distanceTo(player.getEyePosition()) + 0.6);
		}
		ItemEntity best = null;
		double bestDistance = Double.MAX_VALUE;
		for (ItemEntity item : client.level.getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(reach + 1.0), e -> Greatsword.is(e.getItem()))) {
			double distance = item.distanceTo(player);
			if (distance <= reach + 0.8 && distance < bestDistance && Greatsword.reaches(player, item)) {
				best = item;
				bestDistance = distance;
			}
		}
		return best;
	}
}
