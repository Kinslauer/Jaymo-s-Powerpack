package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Harness;
import com.jaymoskingdoms.HeraldryArmour;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.Ranks;
import com.jaymoskingdoms.client.disasters.CloudDecks;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Ranks you can see (Andy's pick c5): a soldier's rank ({@link Ranks}) stands on their helm, so a knight or a leader
 * stands out in a line. A militia wears nothing; a soldier a short tuft; an archer a feather at the side of the hood; a
 * knight a tall plume tipped in a second colour; a veteran a crest running front to back with a tail down the back; a
 * leader a bigger crest and a tall plume rising from its front, which reads from across a field. In the realm's colours
 * (its field, the plume or tip its charge), else each rank's plain wool; the server sends them ({@link Ranks#CREST}).
 * <p>
 * Our own cubes, tinted vanilla white wool, on the head bone, so they follow every pose, on anything humanoid (MCA's
 * villagers, with MCA's head size, our folk, others). Drawn only over a helm, sat on its crown (a harness helm's crown is
 * lifted as its crests are, {@link HeraldryArmour.Piece#crestRise}), except a leader's, which shows bare-headed too. Not
 * drawn where the helm already carries raised pieces of its own (an Armory set's crest or horns) or the harness's crest
 * is worn; not past {@link #FAR} blocks, nor in low-end mode.
 */
public final class RankCrests<S extends HumanoidRenderState> extends RenderLayer<S, HumanoidModel<S>> {
	static final RenderStateDataKey<Long> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:rank_crest");
	/** Past this (blocks), no crests are drawn: the server keeps them up this far round its players too. */
	static final double FAR = 48.0;
	static final Identifier WOOL = Identifier.withDefaultNamespace("textures/block/white_wool.png");
	/** A helm's crown, and the bare head's top, above the head's pivot (model pixels, up being minus). */
	static final float HELM_TOP = -9.0F, HEAD_TOP = -8.0F;
	/** How often low-end mode is looked up again (it's read by reflection), in nanoseconds. */
	static final long LOW_END_EVERY = 1_000_000_000L;
	static final int SOLDIER = 0, ARCHER = 1, KNIGHT = 2, VETERAN = 3, LEADER = 4;

	private static boolean lowEndOn;
	private static long lowEndAt;
	private static boolean lowEndRead;
	/** Each look's pieces in the crest's colour, and in the plume's (null where it has none), made the first time one is drawn. */
	private static final ModelPart[] MAIN = new ModelPart[5];
	private static final @Nullable ModelPart[] SECOND = new ModelPart[5];
	private static boolean built;

	private RankCrests(RenderLayerParent<S, HumanoidModel<S>> renderer) {
		super(renderer);
	}

	static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer.getModel() instanceof HumanoidModel<?>) {
				helper.register(create(renderer));
			}
		});
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static RankCrests<?> create(LivingEntityRenderer<?, ?, ?> renderer) {
		return new RankCrests((RenderLayerParent) renderer);
	}

	/** From the living renderer's extractRenderState: {@code entity}'s crest, or nothing (none, a child, too far, low-end mode). */
	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		Long crest = entity.getAttached(Ranks.CREST);
		if (crest == null || state.isBaby || state.distanceToCameraSq > FAR * FAR || lowEnd()) {
			state.setData(KEY, null);
			return;
		}
		state.setData(KEY, crest);
	}

	/** Low-end mode, looked up at most once a second. */
	private static boolean lowEnd() {
		long now = System.nanoTime();
		if (!lowEndRead || now - lowEndAt > LOW_END_EVERY) {
			lowEndOn = CloudDecks.lowEnd();
			lowEndAt = now;
			lowEndRead = true;
		}
		return lowEndOn;
	}

	/** Which look rank {@code code} wears ({@link #SOLDIER}...), or -1 for a militia's nothing. */
	static int look(int code) {
		return switch (Ranks.step(code)) {
			case Ranks.SOLDIER -> SOLDIER;
			case Ranks.KNIGHT -> Ranks.bow(code) ? ARCHER : KNIGHT;
			case Ranks.VETERAN -> VETERAN;
			case Ranks.LEADER -> LEADER;
			default -> -1;
		};
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
		Long crest = state.getData(KEY);
		if (crest == null || state.isInvisible) {
			return;
		}
		long bits = crest;
		int look = look((int)(bits & 0xFFL));
		HumanoidModel<S> model = this.getParentModel();
		if (look < 0 || !model.head.visible) {
			return;
		}
		ItemStack helm = state.headEquipment;
		float top;
		if (helm.isEmpty()) {
			if (look != LEADER) {
				return;
			}
			top = HEAD_TOP;
		} else {
			if (ArmoryLayer.raisedHead(helm) || harnessCrest(state)) {
				return;
			}
			HeraldryArmour.Piece piece = HeraldryArmour.of(helm);
			top = HELM_TOP - (piece == null ? 0.0F : piece.crestRise());
		}
		build();
		poseStack.pushPose();
		model.root().translateAndRotate(poseStack);
		if (McaCompat.LOADED) {
			mcaHead(model, state, poseStack);
		} else {
			model.head.translateAndRotate(poseStack);
		}
		poseStack.translate(0.0F, top / 16.0F, 0.0F);
		collector.submitModelPart(MAIN[look], poseStack, RenderTypes.entityCutout(WOOL), lightCoords, OverlayTexture.NO_OVERLAY, null,
			ARGB.opaque((int)(bits >>> 8 & 0xFFFFFFL)));
		ModelPart second = SECOND[look];
		if (second != null) {
			collector.submitModelPart(second, poseStack, RenderTypes.entityCutout(WOOL), lightCoords, OverlayTexture.NO_OVERLAY, null,
				ARGB.opaque((int)(bits >>> 32 & 0xFFFFFFL)));
		}
		poseStack.popPose();
	}

	/** Whether the harness's own crest (a beast on a torse) is on the helm already. */
	private static boolean harnessCrest(HumanoidRenderState state) {
		List<ItemStack> harness = state.getData(HeraldryLayer.HARNESS);
		return harness != null && harness.size() > Harness.Slot.CREST.ordinal() && !harness.get(Harness.Slot.CREST.ordinal()).isEmpty();
	}

	/**
	 * Onto the head as MCA draws it, scaled by the wearer's head gene ({@link McaHeadSize}): the head part is put that
	 * way for the move and set back straight after, so nothing else drawn sees it changed.
	 */
	private static void mcaHead(HumanoidModel<?> model, HumanoidRenderState state, PoseStack poseStack) {
		ModelPart head = model.head;
		float x = head.x, y = head.y, z = head.z, sx = head.xScale, sy = head.yScale, sz = head.zScale;
		McaHeadSize.apply(model, state);
		head.translateAndRotate(poseStack);
		head.x = x;
		head.y = y;
		head.z = z;
		head.xScale = sx;
		head.yScale = sy;
		head.zScale = sz;
	}

	/**
	 * The looks, each in the crown's space: its middle at 0, up is -y, the front -z, the left side +x; a helm spans x and z
	 * from -5 to 5 and reaches 10 below the crown. The wool is 16 pixels square, laid over a 32 sheet.
	 */
	private static void build() {
		if (built) {
			return;
		}
		built = true;
		// a soldier: a peg and a short tuft swept back
		MAIN[SOLDIER] = bake(root -> {
			root.addOrReplaceChild("peg", CubeListBuilder.create().texOffs(0, 0).addBox(-0.5F, -1.0F, -0.5F, 1.0F, 1.0F, 1.0F), PartPose.ZERO);
			root.addOrReplaceChild("tuft", CubeListBuilder.create().texOffs(0, 0).addBox(-1.0F, -3.0F, -1.0F, 2.0F, 3.0F, 2.0F),
				PartPose.offsetAndRotation(0.0F, -1.0F, 0.5F, -0.35F, 0.0F, 0.0F));
		});
		// an archer: one long feather tucked in at the left of the hood, leaning out and back
		MAIN[ARCHER] = bake(root -> {
			PartDefinition quill = root.addOrReplaceChild("quill", CubeListBuilder.create().texOffs(0, 0).addBox(-0.5F, -1.5F, -0.5F, 1.0F, 1.5F, 1.0F,
				new CubeDeformation(-0.2F)), PartPose.offsetAndRotation(4.8F, 2.5F, 1.5F, -0.6F, 0.0F, 0.3F));
			quill.addOrReplaceChild("vane", CubeListBuilder.create().texOffs(0, 8).addBox(-0.5F, -6.0F, -1.0F, 1.0F, 6.0F, 2.0F, new CubeDeformation(-0.25F)),
				PartPose.offsetAndRotation(0.0F, -1.2F, 0.0F, -0.15F, 0.0F, 0.0F));
		});
		// a knight: a socket, a tall plume swept back, and its tip, swept further, in the second colour
		MAIN[KNIGHT] = bake(root -> {
			root.addOrReplaceChild("socket", CubeListBuilder.create().texOffs(0, 0).addBox(-1.0F, -1.0F, -1.0F, 2.0F, 1.0F, 2.0F), PartPose.ZERO);
			root.addOrReplaceChild("plume", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -5.0F, -1.5F, 3.0F, 5.0F, 3.0F),
				PartPose.offsetAndRotation(0.0F, -1.0F, 0.0F, -0.2F, 0.0F, 0.0F));
		});
		SECOND[KNIGHT] = bake(root -> root.addOrReplaceChild("plume", CubeListBuilder.create(), PartPose.offsetAndRotation(0.0F, -1.0F, 0.0F, -0.2F, 0.0F, 0.0F))
			.addOrReplaceChild("tip", CubeListBuilder.create().texOffs(0, 0).addBox(-1.0F, -4.0F, -1.0F, 2.0F, 4.0F, 2.5F),
				PartPose.offsetAndRotation(0.0F, -5.0F, 0.0F, -0.35F, 0.0F, 0.0F)));
		// a veteran: a ridge from brow to nape, and its tail down the back of the helm
		MAIN[VETERAN] = bake(root -> {
			root.addOrReplaceChild("ridge", CubeListBuilder.create().texOffs(0, 0).addBox(-0.75F, -3.0F, -4.5F, 1.5F, 3.0F, 9.0F), PartPose.ZERO);
			root.addOrReplaceChild("tail", CubeListBuilder.create().texOffs(0, 14).addBox(-0.75F, -3.0F, 4.5F, 1.5F, 6.0F, 1.0F), PartPose.ZERO);
		});
		// a leader: the veteran's crest made bigger, and a tall plume standing from its front in the second colour
		MAIN[LEADER] = bake(root -> {
			root.addOrReplaceChild("ridge", CubeListBuilder.create().texOffs(0, 0).addBox(-1.0F, -4.0F, -5.0F, 2.0F, 4.0F, 10.0F), PartPose.ZERO);
			root.addOrReplaceChild("tail", CubeListBuilder.create().texOffs(0, 14).addBox(-1.0F, -4.0F, 5.0F, 2.0F, 8.0F, 1.0F), PartPose.ZERO);
		});
		SECOND[LEADER] = bake(root -> root.addOrReplaceChild("plume", CubeListBuilder.create().texOffs(0, 0).addBox(-1.0F, -9.0F, -1.0F, 2.0F, 9.0F, 2.0F),
				PartPose.offsetAndRotation(0.0F, -4.0F, -3.5F, -0.15F, 0.0F, 0.0F))
			.addOrReplaceChild("top", CubeListBuilder.create().texOffs(0, 14).addBox(-1.0F, -3.0F, -1.0F, 2.0F, 3.0F, 2.5F),
				PartPose.offsetAndRotation(0.0F, -9.0F, 0.0F, -0.5F, 0.0F, 0.0F)));
	}

	private static ModelPart bake(java.util.function.Consumer<PartDefinition> pieces) {
		MeshDefinition mesh = new MeshDefinition();
		pieces.accept(mesh.getRoot());
		return LayerDefinition.create(mesh, 32, 32).bakeRoot();
	}
}
