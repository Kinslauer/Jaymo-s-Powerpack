package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Heritage;
import com.jaymoskingdoms.IllagerBlood;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Collections;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.api.EnvType;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * (Andy 2026-12-11, nonhuman starts b5: "The illager body should look just like the illagers, at the same height") An
 * illager-born player ({@link Heritage.Kind#ILLAGER}) is drawn as one of the illagers: the vanilla illager's boxes and
 * texture (a pillager's or a vindicator's, by their id: {@link IllagerBlood#pillager}), at the vanilla illager's size
 * ({@link IllagerBlood#SCALE_UP}: the player is made that tall on the server; the body is drawn back at its own size).
 * <ul>
 * <li>The body is a humanoid model built from the illager's boxes ({@link #mesh}: its tall head and nose, its robe, its
 * folded arms as a part of the body), submitted through the same path as the player's own, so the poses laid on any
 * player (emotes, crouching, crawling, swimming, a crossbow held, Kingdoms' and Powers' poses) reach it too.</li>
 * <li>The player's own model, MCA's skin, clothes, face and hair are left undrawn ({@link #apply}: the parts hidden); armour
 * stays on, fitted to the illager's longer head and deeper robe, and what's held sits in the same hands.</li>
 * <li>Arms hang and swing as the player's do; folded arms (the Fold arms gesture, {@link IllagerBlood.FoldArms}) show the
 * illager's crossed arms in their place.</li>
 * <li>In first person the hand is the illager's own ({@link #firstPerson}); with First-person Model, the body's arms hide
 * while it shows that hand instead, as the player's own would ({@link FirstPersonModel}).</li>
 * <li>The life story's figure of you and MCA's editor figure show it too ({@link EditorFigure}); a villager of the blood
 * keeps its MCA body.</li>
 * </ul>
 */
public final class IllagerPlayerBody {
	/** What a drawn illager-born body looks like: pillager or vindicator, arms folded. */
	record Look(boolean pillager, boolean folded) {
	}

	static final RenderStateDataKey<Look> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:illager_body");
	/**
	 * (Andy 2026-12-12: "the sword isnt held in hand as it moves, it floats in mid air") The player's own body as it was posed
	 * for the layers ({@link #follow}): head, body, arms and legs, each as x, y, z, xRot, yRot, zRot, xScale, yScale, zScale.
	 */
	static final RenderStateDataKey<float[][]> POSED = RenderStateDataKey.create(() -> "jaymoskingdoms:illager_body_posed");
	private static final Identifier PILLAGER = Identifier.fromNamespaceAndPath("minecraft", "textures/entity/illager/pillager.png");
	private static final Identifier VINDICATOR = Identifier.fromNamespaceAndPath("minecraft", "textures/entity/illager/vindicator.png");
	/** How the armour's boxes are stretched to wrap the illager's longer head and deeper robe and legs. */
	static final float HELMET_TALL = 1.25F, CHEST_DEEP = 1.3F, LEGS_DEEP = 1.3F;
	/** The body is drawn about this far down from the model origin to the feet (blocks), so it shrinks back onto the ground. */
	static final float FEET = 1.5F;

	/** Bodies whose parts were hidden for an illager, shown again when drawn for anyone else. */
	private static final java.util.Set<Model<?>> HIDDEN = Collections.newSetFromMap(new WeakHashMap<>());
	private static @Nullable HumanoidModel<HumanoidRenderState> body;

	private IllagerPlayerBody() {
	}

	public static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer.getModel() instanceof HumanoidModel<?>) {
				helper.register(create(renderer));
			}
		});
		// Jaymo's Powers' ] wheel: Fold arms, for the blood only
		var share = FabricLoader.getInstance().getObjectShare();
		share.put("jaymoskingdoms:fold_arms_has", (java.util.function.Predicate<Player>)IllagerBlood::has);
		share.put("jaymoskingdoms:fold_arms_use", (Runnable)() -> {
			if (ClientPlayNetworking.canSend(IllagerBlood.FoldArms.TYPE)) {
				ClientPlayNetworking.send(new IllagerBlood.FoldArms());
			}
		});
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static Layer<?> create(RenderLayerParent<?, ?> renderer) {
		return new Layer((RenderLayerParent)renderer);
	}

	/** From the living renderer's extractRenderState: an illager-born player's (or the story figure's) look, or none. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		boolean mine = Heritage.Kind.ILLAGER.key().equals(entity.getAttached(Heritage.HERITAGE))
			&& (entity instanceof Player || EditorFigure.current() == entity);
		state.setData(KEY, mine ? new Look(IllagerBlood.pillager(entity.getUUID()), entity.getAttachedOrElse(IllagerBlood.FOLDED, false)) : null);
	}

	private static Identifier texture(boolean pillager) {
		return pillager ? PILLAGER : VINDICATOR;
	}

	/**
	 * The vanilla illager's boxes (the same cubes and texture places as {@code IllagerModel}), laid out as a humanoid's bones so it is
	 * posed like a player: the head with its nose (and an empty hat), the body with its robe and, as a part of it, the crossed arms,
	 * the arms and the legs.
	 */
	static MeshDefinition mesh() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 0).addBox(-4.0F, -10.0F, -4.0F, 8.0F, 10.0F, 8.0F), PartPose.ZERO);
		head.addOrReplaceChild("hat", CubeListBuilder.create(), PartPose.ZERO);
		head.addOrReplaceChild("nose", CubeListBuilder.create().texOffs(24, 0).addBox(-1.0F, -1.0F, -6.0F, 2.0F, 4.0F, 2.0F), PartPose.offset(0.0F, -2.0F, 0.0F));
		PartDefinition bodyPart = root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(16, 20).addBox(-4.0F, 0.0F, -3.0F, 8.0F, 12.0F, 6.0F)
			.texOffs(0, 38).addBox(-4.0F, 0.0F, -3.0F, 8.0F, 20.0F, 6.0F, new CubeDeformation(0.5F)), PartPose.ZERO);
		PartDefinition arms = bodyPart.addOrReplaceChild("arms", CubeListBuilder.create().texOffs(44, 22).addBox(-8.0F, -2.0F, -2.0F, 4.0F, 8.0F, 4.0F)
			.texOffs(40, 38).addBox(-4.0F, 2.0F, -2.0F, 8.0F, 4.0F, 4.0F), PartPose.offsetAndRotation(0.0F, 3.0F, -1.0F, -0.75F, 0.0F, 0.0F));
		arms.addOrReplaceChild("left_shoulder", CubeListBuilder.create().texOffs(44, 22).mirror().addBox(4.0F, -2.0F, -2.0F, 4.0F, 8.0F, 4.0F), PartPose.ZERO);
		root.addOrReplaceChild("right_leg", CubeListBuilder.create().texOffs(0, 22).addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F), PartPose.offset(-2.0F, 12.0F, 0.0F));
		root.addOrReplaceChild("left_leg", CubeListBuilder.create().texOffs(0, 22).mirror().addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F), PartPose.offset(2.0F, 12.0F, 0.0F));
		root.addOrReplaceChild("right_arm", CubeListBuilder.create().texOffs(40, 46).addBox(-3.0F, -2.0F, -2.0F, 4.0F, 12.0F, 4.0F), PartPose.offset(-5.0F, 2.0F, 0.0F));
		root.addOrReplaceChild("left_arm", CubeListBuilder.create().texOffs(40, 46).mirror().addBox(-1.0F, -2.0F, -2.0F, 4.0F, 12.0F, 4.0F), PartPose.offset(5.0F, 2.0F, 0.0F));
		return mesh;
	}

	private static HumanoidModel<HumanoidRenderState> body() {
		if (body == null) {
			body = new HumanoidModel<>(LayerDefinition.create(mesh(), 64, 64).bakeRoot());
		}
		return body;
	}

	/** Whether {@code m} is an armour model (vanilla's, or another mod's by its name, MCA's too). */
	private static boolean armour(HumanoidModel<?> m) {
		return m.getClass() == HumanoidModel.class || m.getClass().getSimpleName().contains("Armor");
	}

	/**
	 * Right after a model was posed for {@code state} ({@link ModelPoses#after}): the illager body shows its crossed arms when folded; the
	 * player's own and MCA's bodies are left undrawn; armour is fitted to the illager's shape. Everything else is let be, and what was
	 * hidden is shown again for anyone else.
	 */
	public static void apply(Model<?> model, Object state) {
		if (!(model instanceof HumanoidModel<?> m)) {
			return;
		}
		Look look = state instanceof LivingEntityRenderState living ? living.getData(KEY) : null;
		if (model == body) {
			if (look != null) {
				// (Andy 2026-12-12: "my vanilla hands are drawn over my illager skin") First-person Model hides your body's arms
				// while it shows the first-person hands instead (something held, a map); its flags hid the illager body's arms
				// too, but they were shown again here, so both pairs drew
				boolean right = !FirstPersonModel.hides(state, true), left = !FirstPersonModel.hides(state, false);
				ModelPart arms = m.body.getChild("arms");
				arms.visible = look.folded() && right && left;
				m.rightArm.visible = !look.folded() && right;
				m.leftArm.visible = !look.folded() && left;
			}
			return;
		}
		if (look == null) {
			if (HIDDEN.remove(model)) {
				show(m);
			}
			return;
		}
		if (armour(m)) {
			m.head.yScale *= HELMET_TALL;
			m.body.zScale *= CHEST_DEEP;
			m.rightLeg.zScale *= LEGS_DEEP;
			m.leftLeg.zScale *= LEGS_DEEP;
			return;
		}
		set(m, false);
		HIDDEN.add(model);
	}

	/**
	 * (Andy 2026-12-12: "the sword isnt held in hand as it moves, it floats in mid air") What's held is drawn from the player's
	 * own (hidden) arm, as it was posed for the layers, with every swing and stance on it (Better Combat's attacks, the armed
	 * stance, the story figure's swings, MCA's). The illager body was posed again on its own when drawn, and the poses laid
	 * only on the player's model never reached it, so its arm stayed while the sword moved. Right after the reshapes
	 * ({@link ModelPoses#after}), the illager body takes that very pose, bone for bone, so the hand is where the sword is.
	 */
	public static void follow(Model<?> model, Object state) {
		if (model != body || !(model instanceof HumanoidModel<?> m) || !(state instanceof LivingEntityRenderState living)) {
			return;
		}
		float[][] posed = living.getData(POSED);
		if (posed == null) {
			return;
		}
		ModelPart[] parts = bones(m);
		for (int i = 0; i < parts.length; i++) {
			load(parts[i], posed[i]);
		}
	}

	private static ModelPart[] bones(HumanoidModel<?> m) {
		return new ModelPart[] {m.head, m.body, m.rightArm, m.leftArm, m.rightLeg, m.leftLeg};
	}

	private static float[] store(ModelPart p) {
		return new float[] {p.x, p.y, p.z, p.xRot, p.yRot, p.zRot, p.xScale, p.yScale, p.zScale};
	}

	private static void load(ModelPart p, float[] f) {
		p.x = f[0];
		p.y = f[1];
		p.z = f[2];
		p.xRot = f[3];
		p.yRot = f[4];
		p.zRot = f[5];
		p.xScale = f[6];
		p.yScale = f[7];
		p.zScale = f[8];
	}

	/**
	 * The illager body is drawn back from the player's height to its own, about the feet: so is what's held in its hands
	 * ({@code IllagerItemInHandLayerMixin}), so the grip stays in the hand.
	 */
	public static void drawnBack(LivingEntityRenderState state, PoseStack poseStack) {
		if (state.getData(KEY) == null || state.isInvisible) {
			return;
		}
		float back = state.scale >= 1.0F + (float)IllagerBlood.SCALE_UP - 0.001F ? 1.0F / (1.0F + (float)IllagerBlood.SCALE_UP) : 1.0F;
		if (back == 1.0F) {
			return;
		}
		poseStack.translate(0.0F, FEET, 0.0F);
		poseStack.scale(back, back, back);
		poseStack.translate(0.0F, -FEET, 0.0F);
	}

	private static void show(HumanoidModel<?> m) {
		set(m, true);
	}

	private static void set(HumanoidModel<?> m, boolean visible) {
		m.head.visible = visible;
		m.body.visible = visible;
		m.rightArm.visible = visible;
		m.leftArm.visible = visible;
		m.rightLeg.visible = visible;
		m.leftLeg.visible = visible;
	}

	/** First person: the local player's hand as the illager's (true if drawn, else vanilla draws theirs). */
	public static boolean firstPerson(PoseStack poseStack, SubmitNodeCollector collector, int light, boolean right) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || !IllagerBlood.has(minecraft.player)) {
			return false;
		}
		HumanoidModel<HumanoidRenderState> model = body();
		ModelPart arm = right ? model.rightArm : model.leftArm;
		arm.resetPose();
		arm.visible = true;
		arm.zRot = right ? 0.1F : -0.1F;
		collector.submitModelPart(arm, poseStack, RenderTypes.entityTranslucent(texture(IllagerBlood.pillager(minecraft.player.getUUID()))), light,
			OverlayTexture.NO_OVERLAY, null);
		return true;
	}

	/**
	 * First-person Model (tr7zw), if it's there: whether it hides an arm of {@code state}'s body, as it does on your own body in
	 * first person while the first-person hands show instead. Its {@code LivingEntityRenderStateAccess}, by reflection.
	 */
	static final class FirstPersonModel {
		private static final boolean LOADED = FabricLoader.getInstance().isModLoaded("firstperson");
		private static @Nullable Class<?> access;
		private static java.lang.invoke.@Nullable MethodHandle right, left;
		private static boolean looked;

		private FirstPersonModel() {
		}

		static boolean hides(Object state, boolean rightArm) {
			if (!LOADED) {
				return false;
			}
			if (!looked) {
				looked = true;
				try {
					access = Class.forName("dev.tr7zw.firstperson.access.LivingEntityRenderStateAccess");
					java.lang.invoke.MethodType type = java.lang.invoke.MethodType.methodType(boolean.class);
					right = java.lang.invoke.MethodHandles.publicLookup().findVirtual(access, "hideRightArm", type);
					left = java.lang.invoke.MethodHandles.publicLookup().findVirtual(access, "hideLeftArm", type);
				} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
					access = null;
				}
			}
			if (access == null || !access.isInstance(state)) {
				return false;
			}
			try {
				return (boolean)(rightArm ? right : left).invoke(state);
			} catch (Throwable e) {
				access = null;
				return false;
			}
		}
	}

	static final class Layer<S extends HumanoidRenderState> extends RenderLayer<S, HumanoidModel<S>> {
		Layer(RenderLayerParent<S, HumanoidModel<S>> renderer) {
			super(renderer);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
			Look look = state.getData(KEY);
			if (look == null || state.isInvisible) {
				return;
			}
			// the player's own body as it was posed for the layers, which what's held follows, for the illager body to take (follow)
			ModelPart[] parts = bones(this.getParentModel());
			float[][] posed = new float[parts.length][];
			for (int i = 0; i < parts.length; i++) {
				posed[i] = store(parts[i]);
			}
			state.setData(POSED, posed);
			// the player was made as tall as an illager; the illager's body is drawn back at its own size, standing on the same ground
			poseStack.pushPose();
			drawnBack(state, poseStack);
			collector.submitModel(body(), state, poseStack, RenderTypes.entityCutout(texture(look.pillager())), lightCoords,
				LivingEntityRenderer.getOverlayCoords(state, 0.0F), -1, null, state.outlineColor);
			poseStack.popPose();
		}
	}
}
