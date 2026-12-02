package com.jaymospowers.client.combat;

import com.jaymospowers.JaymosPowers;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.KineticWeapon;

/**
 * A spear held couched in first person: levelled under the arm, the point out ahead at what you're looking at, the way
 * the game itself holds one through a spear charge (Andy: "it should couch in fpv"). Every spear: the game's own (the
 * {@code #minecraft:spears} tag), ours (the primitive, leaf and Huntsman's spears) and Balkon's WeaponMod spears.
 * <ul>
 * <li><b>Held.</b> The game's full-raised charge pose ({@code SpearAnimations.firstPersonUse} at its end), from the
 * upright first-person hold every spear's model has ({@code firstperson_righthand} rotation -20, 90, -35 on the
 * game's own, mirrored on ours, whose point is drawn top-right).</li>
 * <li><b>A blow.</b> A jab straight ahead along the shaft (the game's spear stab, {@code SpearAnimations.firstPersonAttack})
 * in place of the hand's sideways swing, so a couched spear thrusts rather than sweeps.</li>
 * <li><b>A charge</b> (the game's spears, right click held): starts already couched, without first standing the spear up
 * and lowering it again ({@link #chargeTicks}).</li>
 * </ul>
 * Using anything else with it (a raised guard, a block) leaves the hold to that. First-person Model draws the game's own
 * first-person hands while a spear is out ({@code FirstPersonModelMountedHandsMixin}): on its own body's arm the spear
 * was the third-person one, standing at the side.
 */
public final class SpearCouch {
	// ===== the knobs: the game's own charge at full raise ===========================================================
	/** The levelling turn (degrees) about the point {@link #TILT_PIVOT_Y} up from the hand. */
	static final float TILT = -65.0F, TILT_PIVOT_Y = 0.1F;
	/** The turn that brings the point round in front (degrees, weapon side) about the point {@link #TURN_PIVOT_X} out to that side. */
	static final float TURN = 90.0F, TURN_PIVOT_X = 0.15F;
	/** How far the hold sits out to the weapon side. */
	static final float SHIFT_X = 0.1F;
	// ================================================================================================================

	private SpearCouch() {
	}

	/** A spear of any kind (the game's, ours, WeaponMod's), the lance and the javelin aside. */
	public static boolean spear(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		if (stack.is(ItemTags.SPEARS)) {
			return true;
		}
		Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		return id.getNamespace().equals(JaymosPowers.MOD_ID)
			? id.getPath().equals("primitive_spear") || id.getPath().equals("leaf_spear") || id.getPath().equals("huntsmans_spear")
			: id.getNamespace().equals("weaponmod") && id.getPath().startsWith("spear.");
	}

	/** Levels the spear drawn next on {@code pose} ahead, from its upright first-person hold. */
	public static void couch(PoseStack pose, HumanoidArm arm) {
		float side = arm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
		pose.translate(side * SHIFT_X, 0.0F, 0.0F);
		pose.rotateAround(Axis.XP.rotationDegrees(TILT), 0.0F, TILT_PIVOT_Y, 0.0F);
		pose.rotateAround(Axis.YN.rotationDegrees(-side * TURN), side * TURN_PIVOT_X, 0.0F, 0.0F);
	}

	/**
	 * The ticks a spear charge has run, as the game's charge animation is handed them: never short of the raise, so the
	 * spear, already couched, stays couched. The later parts (the lowering as it tires, the lift when spent) come at
	 * their own times.
	 */
	public static float chargeTicks(float ticks, ItemStack stack) {
		KineticWeapon kinetic = stack.get(DataComponents.KINETIC_WEAPON);
		return kinetic == null ? ticks : Math.max(ticks, kinetic.delayTicks());
	}
}
