package com.jaymoskingdoms.client;

import com.jaymoskingdoms.McaCompat;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.BiFunction;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.RandomSource;
import org.jspecify.annotations.Nullable;

/**
 * Immersive Armors' sets (Conczin's, shipped unchanged) fitted to the body they're drawn on. Andy (Immersive Armors pick
 * ar1, and his rule that everything drawn on a body fits the skin as drawn): his pieces copy their pose from the
 * player model and are drawn as raw boxes, so on a body MCA draws they missed what MCA gives its own armour, and his
 * thinnest layers sat inside the skin's outer layer. Through {@code client/mixin/armors}:
 * <ul>
 * <li><b>MCA's pose and build.</b> On a body MCA draws, every piece takes its pose from MCA's armour model set up for
 * that body ({@link #posed}), as MCA's own chestplates do: MCA's captured pose, not the bare player model's.</li>
 * <li><b>Head size.</b> MCA scales the head about the neck by the wearer's build; helmets are scaled with it
 * ({@link #headScale}), so they don't float on a small head or sink into a big one.</li>
 * <li><b>Breasts.</b> MCA draws a woman's breasts out past the chest; his chestplates have no part for them, so the skin
 * and her clothes came through the plate. Each chest layer now gets a cover where MCA puts its own, cut from the same
 * patch of his texture as MCA's chestplates use, over her clothes and in the layer's order ({@link #breastCover}).</li>
 * <li><b>Clear of the skin.</b> His body and leg layers start at 0.125 and 0.25 out. A skin's outer layer is at 0.25
 * (MCA's clothes' outer layer at 0.3125), so the lowest of them flickered against it or vanished under it. On a body
 * that has one (every player, MCA's people) his body and leg layers are drawn {@link #CLEAR} further out, keeping their
 * order and their gaps ({@link #cleared}).</li>
 * </ul>
 * Mobs without a skin layer (zombies, skeletons, illagers) keep his sizes. Costs a few sums a piece; the models are
 * built once and kept ({@link #CLEARED}, {@link #COVERS}).
 */
public final class ArmourFit {
	/** How much further out his body and leg layers go on a body with a skin's outer layer (model pixels). */
	public static final float CLEAR = 0.25F;

	/** His layer model → the same, {@link #CLEAR} further out (his models are a few statics). */
	private static final Map<HumanoidModel<?>, HumanoidModel<?>> CLEARED = new IdentityHashMap<>();
	/** A breast cover, by its depth. */
	private static final Map<Float, ModelPart> COVERS = new java.util.HashMap<>();

	private ArmourFit() {
	}

	/** The model {@code state}'s pieces take their pose from: MCA's armour model for a body MCA draws, else {@code parent}. */
	@SuppressWarnings({"unchecked", "rawtypes"})
	public static HumanoidModel<HumanoidRenderState> posed(HumanoidRenderState state, HumanoidModel<HumanoidRenderState> parent) {
		if (!McaCompat.LOADED) {
			return parent;
		}
		HumanoidModel mca = McaArmourFit.model(state);
		return mca != null ? mca : parent;
	}

	/** How much a helmet is scaled about the neck on {@code posed} (from {@link #posed}): MCA's head size, else 1. */
	public static float headScale(HumanoidModel<?> posed) {
		return McaCompat.LOADED ? McaArmourFit.head(posed) : 1.0F;
	}

	/** Whether {@code state}'s body has a skin's outer layer that his thinnest layers must clear: a player, or MCA's people. */
	public static boolean skinned(HumanoidRenderState state) {
		return state instanceof AvatarRenderState || McaCompat.LOADED && McaArmourFit.model(state) != null;
	}

	/**
	 * His layer model {@code model}, {@link #CLEAR} further out in body and legs (the head as it was), built by
	 * {@code build} (his own builder: body depth, head depth).
	 */
	public static HumanoidModel<?> cleared(HumanoidModel<?> model, BiFunction<Float, Float, HumanoidModel<?>> build) {
		return CLEARED.computeIfAbsent(model, m -> build.apply(depth(m.body, 2.0F, true) + CLEAR, depth(m.head, 8.0F, false)));
	}

	/** How far out {@code part}'s box was grown: its front past {@code half} (z), or its top past {@code half} (y). */
	private static float depth(ModelPart part, float half, boolean front) {
		ModelPart.Cube cube = part.getRandomCube(RandomSource.create(0L));
		float least = Float.MAX_VALUE;
		for (ModelPart.Polygon polygon : cube.polygons) {
			for (ModelPart.Vertex vertex : polygon.vertices()) {
				least = Math.min(least, front ? vertex.z() : vertex.y());
			}
		}
		return Math.max(0.0F, -least - half);
	}

	/** The breasts' size on {@code posed} as MCA draws them; 0 for none (or no MCA). */
	public static float breasts(HumanoidModel<?> posed) {
		return McaCompat.LOADED ? McaArmourFit.breasts(posed) : 0.0F;
	}

	/**
	 * A breast cover {@code depth} out (as MCA's chestplate builds its breasts: the patch of the chest's texture at 18, 21),
	 * posed as {@code posed}'s breasts are; null without MCA.
	 */
	public static @Nullable ModelPart breastCover(HumanoidModel<?> posed, float depth) {
		PartPose pose = McaCompat.LOADED ? McaArmourFit.breastPose(posed) : null;
		if (pose == null) {
			return null;
		}
		ModelPart cover = COVERS.computeIfAbsent(depth, d -> {
			MeshDefinition mesh = new MeshDefinition();
			mesh.getRoot().addOrReplaceChild("breasts", CubeListBuilder.create().texOffs(18, 21)
				.addBox(-3.25F, -1.25F, -1.5F, 6.0F, 3.0F, 3.0F, new CubeDeformation(d)), PartPose.ZERO);
			return LayerDefinition.create(mesh, 64, 32).bakeRoot().getChild("breasts");
		});
		cover.loadPose(pose);
		cover.visible = true;
		return cover;
	}

	/** Least depth of a breast cover: just over MCA's clothes' outer layer (0.3125), which MCA draws on breasts too. */
	private static final float OVER_CLOTHES = 0.35F;

	/**
	 * How far out a cover for a layer {@code depth} out goes on breasts of size {@code size}. MCA stretches breasts after
	 * growing them, so a cover grown the layer's full depth would reach past the back and shoulders of his heavy sets;
	 * it's grown by the depth over that stretch, never under MCA's clothes.
	 */
	public static float coverDepth(float depth, float size) {
		return Math.max(depth / (size * 0.75F + 0.75F), OVER_CLOTHES);
	}

	/** The body-relative stretch MCA gives breasts of size {@code size} (wide, then tall and deep). */
	public static float[] breastStretch(float size) {
		return new float[] {size * 0.2F + 1.05F, size * 0.75F + 0.75F, size * 0.75F + 0.75F};
	}

	/** How far out {@code model}'s body box was grown (his layer models; after {@link #cleared}, the cleared depth). */
	public static float bodyDepth(HumanoidModel<?> model) {
		return depth(model.body, 2.0F, true);
	}
}
