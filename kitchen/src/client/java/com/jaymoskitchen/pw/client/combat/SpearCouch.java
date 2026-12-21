package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.pw.JaymosPowers;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Ease;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * A spear held couched in first person: the shaft levelled along your view, coming in from the bottom corner on your
 * weapon side with the point out ahead, just under what you're looking at (Andy: "it should couch in fpv"). Every
 * spear: the game's own (the {@code #minecraft:spears} tag), ours (the primitive, leaf and Huntsman's spears) and
 * Balkon's WeaponMod spears.
 * <ul>
 * <li><b>Held.</b> The whole hold is set here from where the shaft should lie in your view ({@link #GRIP}, {@link #AIM}),
 * not by turning the spear's own upright first-person hold about the hand. Turning that hold the way the game's spear
 * charge does (levelled 65 degrees, swung 90 round) left the butt end behind your eye, so the spear filled the side of
 * the screen as one huge flat sprite (Andy's clips, 2026-12-03).</li>
 * <li><b>A blow.</b> A short draw back, then a thrust straight out along the shaft, then back to the couch
 * ({@link #jab}), in place of the hand's sideways swing and the game's upright stab.</li>
 * <li><b>A charge</b> (the game's spears, right click held): stays couched and pushes a little forward, braced, without
 * first standing the spear up and lowering it again.</li>
 * </ul>
 * Every spear model's first-person hold is the game's own one ({@code firstperson_righthand} rotation -20, 90, -35) or
 * its mirror on a sprite drawn the other way round (ours, whose point is top-right), which lands the shaft in the same
 * place, so one couch fits them all. Using anything else with it (a raised guard, a block) leaves the hold to that.
 * First-person Model shows the game's first-person hands and hides your body's arms while a spear is out
 * ({@code FirstPersonModelMountedHandsMixin}): before, both were drawn and a second spear stood on the body's arm.
 */
public final class SpearCouch {
	// ===== the knobs (blocks from your eye, right hand; the left hand is the mirror) ================================
	/** Where the hand holds the shaft: out to the weapon side, low, a little ahead. */
	static final Vector3f GRIP = new Vector3f(0.36F, -0.42F, -0.62F);
	/** The line the shaft lies along, butt to point: ahead, a little in toward the middle and up. */
	static final Vector3f AIM = new Vector3f(-0.17F, 0.14F, -1.0F);
	/** How far up the shaft from the butt the hand holds it (0 the butt, 1 the point). */
	static final float GRIP_ALONG = 0.3F;
	/** A blow: how far the spear draws back before the thrust, and how far the thrust carries it out (blocks). */
	static final float JAB_BACK = 0.15F, JAB_OUT = 0.5F;
	/** A charge: how far forward the braced spear sits. */
	static final float CHARGE_PUSH = 0.12F;
	// ================================================================================================================

	/** The game's hold for any other weapon (models/item/handheld.json, firstperson_righthand; the left hand's turns the same way), its point top-right on the sprite, and how far up it the hilt is held. */
	private static final float SWORD_Y = -90.0F, SWORD_Z = 25.0F, SWORD_ALONG = 0.18F;
	private static final Vector3f SWORD_SHIFT = new Vector3f(1.13F / 16.0F, 3.2F / 16.0F, 1.13F / 16.0F);
	private static final Vector3f SWORD_SCALE = new Vector3f(0.68F, 0.68F, 0.68F);
	/** The game's spear first-person hold (models/item/spear_in_hand.json, firstperson_righthand). */
	private static final float HOLD_X = -20.0F, HOLD_Y = 90.0F, HOLD_Z = -35.0F;
	private static final Vector3f HOLD_SHIFT = new Vector3f(3.13F / 16.0F, 2.0F / 16.0F, 0.13F / 16.0F);
	private static final Vector3f HOLD_SCALE = new Vector3f(1.36F, 1.36F, 0.68F);
	/** Where the game puts the first-person hand before an item's own hold ({@code applyItemArmTransform}). */
	static final Vector3f HAND = new Vector3f(0.56F, -0.52F, -0.72F);

	private static final Hold RIGHT = lay(1.0F, true, GRIP, AIM), LEFT = lay(-1.0F, true, GRIP, AIM);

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

	/**
	 * Lays the spear drawn next on {@code pose} couched, pushed {@code reach} blocks out along the shaft (a jab or a
	 * braced charge; negative draws it back). {@code pose} is at the first-person hand, as the game leaves it just before
	 * the item's own hold.
	 */
	public static void couch(PoseStack pose, HumanoidArm arm, float reach) {
		Hold hold = arm == HumanoidArm.RIGHT ? RIGHT : LEFT;
		pose.translate(hold.shift.x + hold.along.x * reach, hold.shift.y + hold.along.y * reach, hold.shift.z + hold.along.z * reach);
		pose.rotate(hold.turn);
	}

	/** How far out along the shaft a blow carries the spear, {@code attack} through it (0 to 1). */
	public static float jab(float attack) {
		float draw = Ease.inOutSine(progress(attack, 0.0F, 0.1F));
		float thrust = Ease.outBack(progress(attack, 0.1F, 0.3F));
		float back = Ease.inOutSine(progress(attack, 0.45F, 1.0F));
		return -JAB_BACK * draw * (1.0F - thrust) + JAB_OUT * thrust * (1.0F - back);
	}

	/** A charge's brace: eased in over its first few ticks. */
	public static float charge(float ticksUsing) {
		return CHARGE_PUSH * Ease.inOutSine(Mth.clamp(ticksUsing / 5.0F, 0.0F, 1.0F));
	}

	private static float progress(float t, float from, float to) {
		return Mth.clamp((t - from) / (to - from), 0.0F, 1.0F);
	}

	/** A hold for one hand: the turn and shift that carry the item's own hold onto a line in the view. */
	record Hold(Quaternionf turn, Vector3f shift, Vector3f along) {
	}

	/**
	 * The hold that puts a weapon's grip at {@code gripAt} and lays it along {@code aim}, both as the right hand's (blocks from
	 * your eye) and mirrored for the left ({@code side} -1): a {@code spear}'s, or any other weapon's ({@link GuardHold}).
	 */
	static Hold lay(float side, boolean spear, Vector3f gripAt, Vector3f aim) {
		// the item's own hold on this hand (a spear's left one mirrors it; a sword's turns the same way in both, as the game has it)
		Quaternionf own = spear
			? new Quaternionf().rotationXYZ(HOLD_X * Mth.DEG_TO_RAD, side * HOLD_Y * Mth.DEG_TO_RAD, side * HOLD_Z * Mth.DEG_TO_RAD)
			: new Quaternionf().rotationXYZ(0.0F, SWORD_Y * Mth.DEG_TO_RAD, SWORD_Z * Mth.DEG_TO_RAD);
		Vector3f holdShift = spear ? HOLD_SHIFT : SWORD_SHIFT;
		Vector3f ownShift = new Vector3f(side * holdShift.x, holdShift.y, holdShift.z);
		// the game's spear sprite: point top-left, butt bottom-right; a sword's: point top-right; the face looks out along z
		float lean = spear ? -1.0F : 1.0F;
		Vector3f shaft = own.transform(new Vector3f(lean, 1.0F, 0.0F)).normalize();
		Vector3f face = own.transform(new Vector3f(0.0F, 0.0F, 1.0F));
		// where it should lie: along the aim, its face turned as far toward your eye as the shaft allows
		Vector3f grip = new Vector3f(side * gripAt.x, gripAt.y, gripAt.z);
		Vector3f along = new Vector3f(side * aim.x, aim.y, aim.z).normalize();
		Vector3f toEye = new Vector3f(grip).negate().normalize();
		Vector3f facing = new Vector3f(toEye).fma(-toEye.dot(along), along).normalize();
		Matrix3f to = new Matrix3f(along, facing, new Vector3f(along).cross(facing));
		Matrix3f from = new Matrix3f(shaft, face, new Vector3f(shaft).cross(face));
		Quaternionf turn = new Quaternionf().setFromNormalized(to.mul(from.transpose()));
		// the grip point on the sprite (texture corner to corner), through the item's own hold, turned, set at the grip
		float at = (spear ? GRIP_ALONG : SWORD_ALONG) - 0.5F;
		Vector3f onSprite = new Vector3f(lean * at, at, 0.0F).mul(spear ? HOLD_SCALE : SWORD_SCALE);
		Vector3f held = own.transform(onSprite).add(ownShift);
		Vector3f shift = new Vector3f(grip).sub(side * HAND.x, HAND.y, HAND.z).sub(turn.transform(held));
		return new Hold(turn, shift, along);
	}
}
