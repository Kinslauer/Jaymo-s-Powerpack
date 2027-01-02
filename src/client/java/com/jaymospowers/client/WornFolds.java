package com.jaymospowers.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Which armour folds at the elbow and the knee with the one in it. Folds are laid on a {@link HumanoidModel} as it's drawn ({@link LimbBends}), so
 * whatever draws itself another way keeps straight limbs: raw geometry (GeckoLib's sets and others), or a model that only copies another's
 * pose. That is seen as each item is first drawn, whosever it is, and kept: nothing here goes by a mod's name.
 */
public final class WornFolds {
	/** The elbow and the knee, this far down the limb, and so much further a piece that stays with the upper half may hang (pixels). */
	private static final float ELBOW = 4.0F, KNEE = KneeBend.KNEE, HANGS = 3.0F;
	/** So far out from its joint a shoulder guard goes that an arm's own plate doesn't (pixels). */
	private static final float GUARD = 4.6F;
	private static final int STIFF = 1, GUARDED = 2, SURE = 4;

	/** So often alike, it stays what it was seen as: looking on costs every frame. */
	private static final int OFTEN = 20, LOOK = 8;

	/** What each piece of armour turned out to be, and how often in a row it was seen as that. */
	private static final Map<Item, Integer> SEEN = new IdentityHashMap<>();
	private static @Nullable Item drawing;
	private static EquipmentSlot slot = EquipmentSlot.CHEST;
	private static boolean any, raw, folds, rigid, guard;

	private WornFolds() {
	}

	/** Whether the sleeves of what's worn on the chest stay straight. */
	public static boolean stiffArms(HumanoidRenderState state) {
		return has(state.chestEquipment, STIFF);
	}

	/** Whether those sleeves have guards on the shoulders, or may have. */
	public static boolean guarded(HumanoidRenderState state) {
		return has(state.chestEquipment, STIFF) && has(state.chestEquipment, GUARDED);
	}

	/** Whether the leggings or the boots keep the legs straight. */
	public static boolean stiffLegs(HumanoidRenderState state) {
		return has(state.legsEquipment, STIFF) || has(state.feetEquipment, STIFF);
	}

	private static boolean has(ItemStack stack, int what) {
		return !stack.isEmpty() && (SEEN.getOrDefault(stack.getItem(), 0) & what) != 0;
	}

	/** Before a piece of armour is drawn, by whichever mod. Once it was a model, that's what it is. */
	public static void start(ItemStack stack, EquipmentSlot on, HumanoidRenderState state) {
		// (a suit in nanites is drawn in cubes, whatever it is)
		if (stack.isEmpty() || on == EquipmentSlot.HEAD || state.isBaby || (SEEN.getOrDefault(stack.getItem(), 0) & SURE) != 0
			|| Boolean.TRUE.equals(state.getData(com.jaymospowers.client.power.nanite.cloud.CloudRegistry.CUBES))) {
			return;
		}
		drawing = stack.getItem();
		slot = on;
		any = raw = folds = rigid = guard = false;
	}

	/** After it. What drew nothing (armour that's hidden) is asked again. */
	public static void end() {
		Item item = drawing;
		drawing = null;
		if (item == null || !any) {
			return;
		}
		// (boots of raw geometry go along with the shin: GeoArmorPoseMixin)
		boolean own = raw && !folds && slot != EquipmentSlot.FEET;
		int is = (rigid || own ? STIFF : 0) | (guard || own ? GUARDED : 0) | (folds || rigid ? SURE : 0), was = SEEN.getOrDefault(item, 0);
		int looks = (was & LOOK - 1) == is ? was / LOOK + 1 : 0;
		SEEN.put(item, looks >= OFTEN ? is | SURE : is | looks * LOOK);
	}

	/** While it's drawn: a model of it. */
	public static void model(Model<?> model, @Nullable Object state) {
		if (drawing == null) {
			return;
		}
		any = true;
		boolean arm = slot == EquipmentSlot.CHEST, laid = model instanceof HumanoidModel<?> && state instanceof HumanoidRenderState;
		ModelPart limb = model instanceof HumanoidModel<?> h ? arm ? h.rightArm : h.rightLeg
			: model.root().hasChild(arm ? "right_arm" : "right_leg") ? model.root().getChild(arm ? "right_arm" : "right_leg") : null;
		if (limb == null) {
			return;
		}
		float joint = arm ? ELBOW : KNEE;
		PoseStack poses = new PoseStack();
		limb.translateAndRotate(poses);
		Matrix4f out = new Matrix4f(poses.last().pose()).invert(), in = new Matrix4f();
		Vector3f corner = new Vector3f();
		limb.visit(new PoseStack(), (pose, path, index, cube) -> {
			if (hidden(limb, path)) {
				return;
			}
			out.mul(pose.pose(), in);
			// (a hair off it is still on it)
			boolean on = in.getTranslation(corner).length() * 16.0F < 0.3F && in.setTranslation(0.0F, 0.0F, 0.0F).equals(STRAIGHT, 1.0E-4F);
			in.setTranslation(corner);
			float low = -Float.MAX_VALUE;
			for (int i = 0; i < 8; i++) {
				in.transformPosition(corner.set((i & 1) == 0 ? cube.minX : cube.maxX, (i & 2) == 0 ? cube.minY : cube.maxY, (i & 4) == 0 ? cube.minZ : cube.maxZ).div(16.0F)).mul(16.0F);
				low = Math.max(low, corner.y);
				guard |= arm && corner.x < -GUARD;
			}
			// (KneeBend folds what hangs on the limb just as the limb itself does)
			if (laid && on) {
				folds |= low > joint;
			} else {
				rigid |= low > joint + HANGS;
			}
		});
	}

	/** Whether what's at {@code path} under {@code limb} isn't shown (the same model may have the leggings and the boots). */
	private static boolean hidden(ModelPart limb, String path) {
		ModelPart part = limb;
		for (String name : path.split("/")) {
			if (!name.isEmpty()) {
				if (!part.hasChild(name)) {
					return false;
				}
				part = part.getChild(name);
				if (!part.visible) {
					return true;
				}
			}
		}
		return false;
	}

	private static final Matrix4f STRAIGHT = new Matrix4f();

	/** While it's drawn: some of it that isn't a model. */
	public static void raw() {
		if (drawing != null) {
			any = raw = true;
		}
	}
}
