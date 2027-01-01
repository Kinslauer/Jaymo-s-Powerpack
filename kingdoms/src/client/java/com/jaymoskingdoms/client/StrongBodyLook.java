package com.jaymoskingdoms.client;

import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.player.skills.StrongBodies;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.jspecify.annotations.Nullable;

/**
 * A body drawn with its Might ({@link StrongBodies}; Andy: "taller and more muscular, so you can see strength at a glance").
 * <ul>
 * <li>Taller ({@link #extract}): the whole body drawn {@link StrongBodies#HEIGHT} taller at the full look. The box's own growth
 * ({@code Attributes.SCALE}) is drawn already; only what it lacks is added (all of it on a figure that has no box, like
 * the creator's, or a corpse rebuilt from the dead one's saved data).</li>
 * <li>Drawn up, not out ({@link #apply}): the box's growth and the drawn height scale the whole body evenly, so the body, arms
 * and legs are drawn narrower and shallower by as much again, pulled in toward the middle (Andy, 2026-12-09: "the npc bulk
 * looks too wide, they should be taller and less wide"). The head keeps its even growth.</li>
 * <li>More muscular ({@link #apply}): at the full look the shoulders {@link #SHOULDERS} broader,
 * the chest {@link #CHEST} deeper, the arms {@link #ARMS} and the thighs {@link #LEGS} thicker, each arm and leg moved out
 * so it sits against the broader body. Women carry {@link #WOMEN} of the bulk at the same height. It's done to every body
 * posed for the drawing: the body itself, MCA's skin, clothes and hair bodies, and every armour piece, so whatever is worn
 * follows it. MCA's layers take the pose with the move already made (their scale left out), so they're only scaled.</li>
 * <li>What's held stays its own shape in the thicker fist ({@link #hand}), and what's carried on the back its own on the
 * broader back ({@link #back}).</li>
 * <li>Your own arms in first person are as thick as everyone sees them ({@link #firstPerson}).</li>
 * </ul>
 * The look follows what the server sends, eased so a shrink plays out over its few seconds rather than in steps.
 */
public final class StrongBodyLook {
	/**
	 * At the full look: how much broader the shoulders, deeper the chest, thicker the arms and thighs (Andy's "heroic" pick was
	 * 0.45/0.4/0.7/0.4 on top of the even height growth; 2026-12-09 "too wide": about half, with the height drawn up only).
	 */
	static final float SHOULDERS = 0.2F, CHEST = 0.2F, ARMS = 0.35F, LEGS = 0.2F;
	/** A woman's share of the bulk (the same height). */
	static final float WOMEN = 2.0F / 3.0F;
	/** A man's half-width at the shoulders, how far an arm reaches in from its pivot, and a leg (pixels). */
	static final float HALF_WIDTH = 4.0F, ARM_IN = 1.0F, LEG_IN = 2.0F;
	/** How fast the drawn look catches up with the sent one (a share of the full look a tick). */
	static final float EASE = 1.0F / 60.0F;

	/** The look this frame (0 to 1), and the bulk as drawn (a woman's share taken). */
	static final RenderStateDataKey<Float> LOOK = RenderStateDataKey.create(() -> "jaymoskingdoms:strong_look");
	static final RenderStateDataKey<Float> BULK = RenderStateDataKey.create(() -> "jaymoskingdoms:strong_bulk");

	/** Per body: the look drawn, and when (ticks). */
	private static final Map<Entity, float[]> DRAWN = new WeakHashMap<>();
	/** Whether you were last drawn as a woman, for your own first-person arms. */
	private static boolean ownWoman;

	private StrongBodyLook() {
	}

	// ---- the frame's look -------------------------------------------------------------------------------------------

	/** Render-state extraction: the look this frame, and the body drawn taller by what the box lacks of it. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		Minecraft minecraft = Minecraft.getInstance();
		// the creator's figure shows your own build
		Entity source = EditorFigure.is(entity) && minecraft.player != null ? minecraft.player : entity;
		if (!StrongBodies.grows(source)) {
			state.setData(LOOK, null);
			return;
		}
		float look = eased(entity, StrongBodies.build(source).shown(), entity.tickCount + partialTicks);
		if (look <= 0.001F) {
			state.setData(LOOK, null);
			return;
		}
		state.setData(LOOK, look);
		float extra = (1.0F + StrongBodies.HEIGHT * look) / (float) (1.0 + boxGrowth(entity));
		if (Math.abs(extra - 1.0F) > 0.002F) {
			state.scale *= extra;
		}
	}

	/** How much taller the box already is for the build (the server's {@link StrongBodies#HEIGHT_ID}). */
	private static double boxGrowth(LivingEntity entity) {
		AttributeInstance scale = entity.getAttribute(Attributes.SCALE);
		AttributeModifier mine = scale == null ? null : scale.getModifier(StrongBodies.HEIGHT_ID);
		return mine == null ? 0.0 : mine.amount();
	}

	/** {@code target} eased toward from what {@code entity} was last drawn with. */
	private static float eased(Entity entity, float target, float now) {
		float[] drawn = DRAWN.get(entity);
		if (drawn == null) {
			DRAWN.put(entity, new float[] {target, now});
			return target;
		}
		float since = now - drawn[1];
		drawn[1] = now;
		if (since < 0.0F || since > 40.0F) {
			drawn[0] = target;
		} else {
			float most = EASE * since;
			drawn[0] = drawn[0] + Math.max(-most, Math.min(most, target - drawn[0]));
		}
		return drawn[0];
	}

	// ---- the bulk -----------------------------------------------------------------------------------------------------

	/**
	 * Right after {@code model} was posed for {@code state}: its body broader and its limbs thicker. {@code move}: whether the
	 * arms and legs are moved out too (not when the pose was handed on with the move already made).
	 */
	public static void apply(Model<?> model, Object state, boolean move) {
		if (!(state instanceof LivingEntityRenderState living)) {
			return;
		}
		Float look = living.getData(LOOK);
		if (look == null) {
			return;
		}
		boolean woman = McaCompat.LOADED && McaLookModels.female(state);
		float bulk = look * (woman ? WOMEN : 1.0F);
		living.setData(BULK, bulk);
		if (state instanceof AvatarRenderState avatar && Minecraft.getInstance().player != null && avatar.id == Minecraft.getInstance().player.getId()) {
			ownWoman = woman;
		}
		// a goblin's body is reshaped onto its own pivots: only made thicker where it stands, and grown evenly
		boolean goblin = GoblinBody.goblin(state);
		boolean moves = move && !goblin;
		float slim = goblin ? 1.0F : slim(look);
		if (model instanceof HumanoidModel<?> m) {
			bulk(m.body, m.rightArm, m.leftArm, m.rightLeg, m.leftLeg, bulk, slim, moves);
			if (McaCompat.LOADED) {
				McaLookModels.strongChest(m, (1.0F + SHOULDERS * bulk) * slim, (1.0F + CHEST * bulk) * slim);
			}
			return;
		}
		// the humanoids drawn without the humanoid model: illagers, witches, a plain villager
		ModelPart root = model.root();
		ModelPart body = child(root, "body");
		if (body == null) {
			return;
		}
		bulk(body, child(root, "right_arm"), child(root, "left_arm"), child(root, "right_leg"), child(root, "left_leg"), bulk, slim, moves);
		ModelPart folded = child(root, "arms");
		if (folded != null) {
			// arms folded across the chest: as broad as the body, as thick as an arm
			folded.xScale *= (1.0F + SHOULDERS * bulk) * slim;
			folded.yScale *= 1.0F + ARMS * bulk;
			folded.zScale *= (1.0F + ARMS * bulk) * slim;
			if (moves) {
				folded.z *= slim;
			}
		}
	}

	/** What takes the even growth of the height back off the width and depth (1 and under): the body drawn up, not out. */
	static float slim(float look) {
		return 1.0F / (1.0F + StrongBodies.HEIGHT * look);
	}

	private static @Nullable ModelPart child(ModelPart root, String name) {
		return root.hasChild(name) ? root.getChild(name) : null;
	}

	private static void bulk(ModelPart body, @Nullable ModelPart rightArm, @Nullable ModelPart leftArm, @Nullable ModelPart rightLeg,
		@Nullable ModelPart leftLeg, float bulk, float slim, boolean move) {
		float shoulders = 1.0F + SHOULDERS * bulk, arms = 1.0F + ARMS * bulk, legs = 1.0F + LEGS * bulk;
		body.xScale *= shoulders * slim;
		body.zScale *= (1.0F + CHEST * bulk) * slim;
		if (move) {
			body.x *= slim;
			body.z *= slim;
		}
		// an arm's inside edge kept against the broader body
		float armOut = HALF_WIDTH * (shoulders - 1.0F) + ARM_IN * (arms - 1.0F), legOut = LEG_IN * (legs - 1.0F);
		limb(rightArm, arms, slim, -armOut, move);
		limb(leftArm, arms, slim, armOut, move);
		limb(rightLeg, legs, slim, -legOut, move);
		limb(leftLeg, legs, slim, legOut, move);
	}

	/** A limb thicker by {@code thick}, slimmed back, and (when moving) set out by {@code out} then drawn in with the body. */
	private static void limb(@Nullable ModelPart limb, float thick, float slim, float out, boolean move) {
		if (limb == null) {
			return;
		}
		limb.xScale *= thick * slim;
		limb.zScale *= thick * slim;
		if (move) {
			limb.x = (limb.x + out) * slim;
			limb.z *= slim;
		}
	}

	// ---- what's held and carried --------------------------------------------------------------------------------------

	/** Inside the fist (after the arm's place is taken, ItemInHandLayer): what's held back to its own shape. */
	public static void hand(Object state, PoseStack poseStack) {
		// (a goblin's fist takes its whole arm's scale off already: GoblinBody#hand)
		if (GoblinBody.goblin(state)) {
			return;
		}
		float bulk = bulk(state), slim = slim(state);
		if (bulk > 0.0F || slim < 1.0F) {
			// the item keeps the body's even growth, as the head does
			float arms = (1.0F + ARMS * bulk) * slim;
			poseStack.scale(1.0F / arms, 1.0F, 1.0F / arms);
		}
	}

	/** On the back (after the place on it is taken): what's carried there back to its own shape. */
	public static void back(Object state, PoseStack poseStack) {
		float bulk = bulk(state), slim = GoblinBody.goblin(state) ? 1.0F : slim(state);
		if (bulk > 0.0F || slim < 1.0F) {
			poseStack.scale(1.0F / ((1.0F + SHOULDERS * bulk) * slim), 1.0F, 1.0F / ((1.0F + CHEST * bulk) * slim));
		}
	}

	private static float slim(Object state) {
		Float look = state instanceof LivingEntityRenderState living ? living.getData(LOOK) : null;
		return look == null ? 1.0F : slim(look);
	}

	private static float bulk(Object state) {
		Float bulk = state instanceof LivingEntityRenderState living ? living.getData(BULK) : null;
		return bulk == null ? 0.0F : bulk;
	}

	/** Your own arm in first person, freshly reset: as thick as everyone sees it. */
	public static void firstPerson(ModelPart arm) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || !StrongBodies.grows(minecraft.player)) {
			return;
		}
		float bulk = StrongBodies.build(minecraft.player).shown() * (ownWoman ? WOMEN : 1.0F);
		if (bulk > 0.0F) {
			arm.xScale *= 1.0F + ARMS * bulk;
			arm.zScale *= 1.0F + ARMS * bulk;
		}
	}
}
