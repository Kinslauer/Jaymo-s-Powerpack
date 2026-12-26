package com.jaymospowers.client.jump;

import com.jaymospowers.client.baubles.ArtifactBaublesClient;
import com.jaymospowers.client.freerun.FreerunClient;
import com.jaymospowers.client.freerun.moves.CoyoteTimeClient;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * Immersive Armors' steampunk leggings (Conczin's, shipped unchanged) puff a jet of steam for a second jump in the air.
 * Andy (Immersive Armors pick ar3): keep it, and make it work alongside our air jumps and dodges. His leggings ask the
 * Jump key straight out, every tick, whatever else the press was for; here they are asked through this instead
 * ({@code compat/immersivearmors/SteamThrustMixin}):
 * <ul>
 * <li><b>A press of its own.</b> The jet goes on a fresh press of Jump in the air, {@link #AIR_TICKS} after leaving the
 * ground, and never on the press that left it. A press that another move takes is that move's: a bullet jump, a
 * freerun cling or wall move, a late jump off an edge (coyote time), a kick off a foe in an air combo.</li>
 * <li><b>One each, never two on a press.</b> With a cloud in a bottle, the cloud's jump goes first; then the jet; then
 * a power's second jump (Wind's air hops after it), each on a press of its own ({@link #took}, read by
 * {@code PowerJumpClient}).</li>
 * <li><b>Not in a flight.</b> In a power's flight, on a web line, gliding, on a ride or a ladder or in water the jet
 * keeps still: Jump there is the flight's ({@link PowerJumpClient#busy}).</li>
 * <li><b>Only your own legs.</b> His leggings asked the local player's Jump key for anyone wearing them, so a steam
 * town guard in steampunk leggings hopped on your screen when you jumped in the air near him. Now only the leggings
 * you wear answer your key ({@link #ticking}).</li>
 * </ul>
 * The dodges are on their own keys and the jet doesn't touch them; his boots' fall brake and fall-damage guard are kept
 * as he made them.
 */
public final class SteamThrustClient {
	/** His steampunk leggings. */
	static final Identifier LEGGINGS = Identifier.fromNamespaceAndPath("immersive_armors", "steampunk_leggings");
	/** Ticks off the ground before a press counts (a late jump just off a ledge is a plain jump's). */
	static final int AIR_TICKS = 5;

	/** The entity whose armour is ticking just now (set around his armour effect's tick). */
	private static @Nullable LivingEntity ticking;
	/** Jump held at the end of the last tick; ticks in the air; the jet used since last standing on something. */
	private static boolean wasJump, spent;
	private static int air;
	/** The tick this tick's question was answered in, and its answer; the tick the jet went. */
	private static int askedTick = -1, tookTick = -1;
	private static boolean answer;

	private SteamThrustClient() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(SteamThrustClient::tick);
	}

	/** (From the mixin) {@code entity}'s armour is ticking; null when it's done. */
	public static void ticking(@Nullable LivingEntity entity) {
		ticking = entity;
	}

	/** Whether the jet went this tick: a power's second jump waits for the next press. */
	public static boolean took(LocalPlayer player) {
		return tookTick == player.tickCount;
	}

	/**
	 * (From the mixin, in place of his "is Jump held") Whether the leggings now ticking fire their jet this tick. Only
	 * the local player's, only on a press of Jump that is theirs.
	 */
	public static boolean jumping() {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player == null || ticking != player) {
			return false;
		}
		if (askedTick != player.tickCount) {
			askedTick = player.tickCount;
			answer = decide(minecraft, player);
			if (answer) {
				spent = true;
				tookTick = player.tickCount;
			}
		}
		return answer;
	}

	private static boolean decide(Minecraft minecraft, LocalPlayer player) {
		boolean jump = minecraft.options.keyJump.isDown() && minecraft.gui.screen() == null;
		if (!jump || wasJump || spent || air < AIR_TICKS || !wears(player)) {
			return false;
		}
		if (player.onGround() || player.isInWater() || player.isInLava() || player.getAbilities().flying || player.isPassenger()
			|| player.onClimbable() || PowerJumpClient.busy(player)) {
			return false;
		}
		// another move's press, or the cloud's turn first
		return !FreerunClient.clinging() && !BulletJumpClient.launchedNow(player) && !BulletJumpClient.takes(player)
			&& !com.jaymospowers.client.fight.EnemyStepClient.takes(player) && !CoyoteTimeClient.justTook(player) && !ArtifactBaublesClient.cloudJump(player);
	}

	private static boolean wears(LocalPlayer player) {
		return LEGGINGS.equals(BuiltInRegistries.ITEM.getKey(player.getItemBySlot(EquipmentSlot.LEGS).getItem()));
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			wasJump = false;
			spent = false;
			air = 0;
			return;
		}
		wasJump = minecraft.options.keyJump.isDown() && minecraft.gui.screen() == null;
		if (player.onGround() || player.isInWater() || player.isInLava() || player.getAbilities().flying || player.isPassenger()
			|| player.onClimbable()) {
			spent = false;
			air = 0;
		} else {
			air++;
		}
	}
}
