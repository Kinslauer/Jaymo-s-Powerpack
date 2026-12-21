package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.pw.combat.Guard;
import com.jaymoskitchen.pw.combat.GuardForms;
import com.jaymoskitchen.pw.combat.GuardStances;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.ShieldItem;
import org.joml.Vector3f;

/**
 * Where a weapon lies in first person in each of the five guards ({@code GuardFirstPersonMixin}), set the way the spear is
 * couched ({@link SpearCouch#lay}): the hand at a place in the view, the blade along a line from it.
 * <ul>
 * <li><b>Middle</b>: across the view, a little under the crosshair.</li>
 * <li><b>High</b>: across over the crosshair, covering the head.</li>
 * <li><b>Low</b>: kendo's gedan, the hand low in front, the point forward and down at the foe's knees (Andy, 2026-12-21).</li>
 * <li><b>Long</b>: couched as the spear is, the hilt at the hip and the point up at the foe's face (Andy, 2026-12-21).</li>
 * <li><b>Hanging</b>: the hand high, the point hanging forward and down to the crosshair.</li>
 * </ul>
 * The game turns a blocking weapon itself before the item's own hold ({@code submitArmWithItem}, everything but a shield);
 * that turn is taken back out first, or the two together point the blade down out of the view. A long or hanging guard
 * held after the guard comes down ({@link GuardForms#held}) stays drawn. Stepping between guards eases ({@link #EASE}).
 */
public final class GuardHold {
	// ===== the knobs (blocks from your eye, right hand; the left hand is the mirror): the hand's place, then the blade's line ===
	static final float[] MIDDLE = {0.42F, -0.4F, -0.75F, -0.85F, 0.3F, -0.3F};
	static final float[] HIGH = {0.42F, 0.16F, -0.75F, -0.95F, 0.12F, -0.25F};
	static final float[] LOW = {0.22F, -0.38F, -0.62F, -0.08F, -0.2F, -1.0F};
	static final float[] LONG = {0.34F, -0.4F, -0.62F, -0.2F, 0.26F, -1.0F};
	static final float[] HANGING = {0.4F, 0.26F, -0.7F, -0.3F, -0.35F, -0.9F};
	/** How fast the blade goes from guard to guard (per second). */
	static final float EASE = 18.0F;
	// ================================================================================================================

	/** The guard shown just now, eased from one to the next, and when it was last drawn. */
	private static final float[] shown = new float[6];
	private static long lastNanos;

	private GuardHold() {
	}

	/** Whether {@code hand}'s {@code stack} is drawn in a guard: raised, or a long or hanging guard held lowered. */
	public static boolean holds(LocalPlayer player, InteractionHand hand, ItemStack stack) {
		if (!Guard.weaponGuard(stack)) {
			return false;
		}
		if (player.isUsingItem()) {
			return player.getUsedItemHand() == hand;
		}
		// (not with the wheel's Stance Hands switch off)
		return hand == InteractionHand.MAIN_HAND && GuardForms.held(player) && com.jaymoskitchen.pw.client.ViewToggles.stance();
	}

	/**
	 * Lays the weapon drawn next on {@code pose} in the player's guard. {@code pose} is as the game leaves it just before the
	 * item's own hold. {@code moved} shifts it across, up and toward you (blocks); {@code turned} turns it about the hand:
	 * yaw, pitch and roll (degrees).
	 */
	public static void pose(LocalPlayer player, ItemStack stack, PoseStack pose, float side, float[] moved, float[] turned) {
		if (player.isUsingItem() && stack.getUseAnimation() == ItemUseAnimation.BLOCK && !(stack.getItem() instanceof ShieldItem)) {
			// (the game's own block turn, undone last step first)
			pose.rotateDegrees(Axis.ZP, side * -78.05F);
			pose.rotateDegrees(Axis.YP, side * -13.365F);
			pose.rotateDegrees(Axis.XP, 102.25F);
			pose.translate(side * 0.14142136F, -0.08F, -0.14142136F);
		}
		float[] to = switch (GuardStances.form(player)) {
			case GuardStances.HIGH -> HIGH;
			case GuardStances.LOW -> LOW;
			case GuardStances.LONG -> LONG;
			case GuardStances.HANGING -> HANGING;
			default -> MIDDLE;
		};
		long now = System.nanoTime();
		float gap = lastNanos == 0L ? 1.0F : (now - lastNanos) / 1.0E9F;
		lastNanos = now;
		// (just raised: straight there)
		float step = gap > 0.25F ? 1.0F : 1.0F - (float) Math.exp(-EASE * gap);
		for (int i = 0; i < shown.length; i++) {
			shown[i] = Mth.lerp(step, shown[i], to[i]);
		}
		Vector3f grip = new Vector3f(shown[0], shown[1], shown[2]);
		SpearCouch.Hold hold = SpearCouch.lay(side, SpearCouch.spear(stack), grip, new Vector3f(shown[3], shown[4], shown[5]));
		float x = side * (grip.x - SpearCouch.HAND.x), y = grip.y - SpearCouch.HAND.y, z = grip.z - SpearCouch.HAND.z;
		pose.translate(x + moved[0], y + moved[1], z + moved[2]);
		pose.rotateDegrees(Axis.YP, turned[0]);
		pose.rotateDegrees(Axis.XP, turned[1]);
		pose.rotateDegrees(Axis.ZP, turned[2]);
		pose.translate(hold.shift().x - x, hold.shift().y - y, hold.shift().z - z);
		pose.rotate(hold.turn());
	}
}
