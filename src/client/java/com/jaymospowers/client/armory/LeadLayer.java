package com.jaymospowers.client.armory;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.armory.LeadShot;
import com.jaymospowers.client.Dismembered;
import com.jaymospowers.client.blood.BloodCoatLayer;
import com.jaymospowers.client.blood.BloodSettings;
import com.jaymospowers.core.BladeBlood;
import com.jaymospowers.core.wounds.BodyPart;
import com.jaymospowers.core.wounds.Breaks;
import com.jaymospowers.core.wounds.WoundMarks;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The old guns' shot still in a body ({@link WoundMarks.Mark#lead}): a ball of lead standing half out of its hole, where
 * it struck, moving with the part it's in. On a body built like a person that's worked out from the part, the side and the
 * place on it; on any other the ball is laid on the first of the model's own cubes its line meets, and kept there. A
 * corpse shows the ones it died with. Over armour it sits in the armour.
 * <p>Costs nothing on a body with no lead in it.
 */
public final class LeadLayer {
	static final RenderStateDataKey<Shown> KEY = RenderStateDataKey.create(() -> "jaymospowers:lead");
	/** How far armour stands off the body (model pixels). */
	private static final float ARMOUR_OFF = 1.0F;
	/** The dark blood round a ball on a body whose skin the hole can't be painted where it struck: how much wider than the ball. */
	private static final float RING = 1.8F;
	/** Places on other bodies' models remembered at most. */
	private static final int REMEMBERED = 256;

	/** The lead in a body: whose (its id), each ball's mark, which are over armour, and the body's blood (or {@code NO_BLOOD}). */
	record Shown(int body, List<WoundMarks.Mark> marks, int armoured, int blood) {
	}

	/** Which ball in which body. */
	private record Which(int body, long shape) {
	}

	/** Where on a model a ball sits: the cube (its part's path and its place in it), the point on it, and the face's axis (0 x, 1 y, 2 z). */
	private record Anchor(String path, int cube, float x, float y, float z, int axis) {
	}

	private static final Map<Which, Anchor> ANCHORS = new LinkedHashMap<>() {
		@Override
		protected boolean removeEldestEntry(Map.Entry<Which, Anchor> eldest) {
			return this.size() > REMEMBERED;
		}
	};

	private LeadLayer() {
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	public static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> helper.register((RenderLayer) new Layer(renderer)));
		if (!FabricLoader.getInstance().isModLoaded("jaymoskitchen")) {
			return;
		}
		try {
			Class<?> dressing = Class.forName("com.jaymoskitchen.client.corpse.CorpseDressing");
			((List<BiConsumer<Entity, EntityRenderState>>) dressing.getField("BODY").get(null)).add(LeadLayer::corpse);
			((List<BiConsumer<Entity, AvatarRenderState>>) dressing.getField("EXTRACT").get(null)).add(LeadLayer::corpse);
			((List<BiConsumer<AvatarRenderState, Object[]>>) dressing.getField("SUBMIT").get(null)).add(LeadLayer::submitPlayerCorpse);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosPowers.LOGGER.warn("Jaymo's Kitchen has no body hook (older Kitchen?): corpses are drawn without the lead in them", e);
		}
	}

	/** From every living renderer's extractRenderState. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		state.setData(KEY, shown(entity, WoundMarks.marks(entity), entity));
	}

	private static void corpse(Entity corpse, EntityRenderState state) {
		state.setData(KEY, shown(corpse, WoundMarks.corpseMarks(corpse), null));
	}

	private static @Nullable Shown shown(Entity body, List<WoundMarks.Mark> marks, @Nullable LivingEntity worn) {
		List<WoundMarks.Mark> lead = null;
		int armoured = 0;
		for (WoundMarks.Mark mark : marks) {
			if (mark.lead() == null) {
				continue;
			}
			if (lead == null) {
				lead = new ArrayList<>(4);
			}
			if (worn != null && !worn.getItemBySlot(slot(mark.part())).isEmpty()) {
				armoured |= 1 << lead.size();
			}
			lead.add(mark);
		}
		if (lead == null) {
			return null;
		}
		int blood = worn == null || BloodSettings.off() || BloodSettings.streamerSafe() ? BladeBlood.NO_BLOOD : BladeBlood.color(worn);
		return new Shown(body.getId(), lead, armoured, blood);
	}

	private static EquipmentSlot slot(BodyPart part) {
		return switch (part) {
			case HEAD -> EquipmentSlot.HEAD;
			case LEFT_LEG, RIGHT_LEG -> EquipmentSlot.LEGS;
			case LEFT_FOOT, RIGHT_FOOT -> EquipmentSlot.FEET;
			default -> EquipmentSlot.CHEST;
		};
	}

	static final class Layer<S extends LivingEntityRenderState, M extends EntityModel<? super S>> extends RenderLayer<S, M> {
		Layer(LivingEntityRenderer<?, S, M> renderer) {
			super(renderer);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
			Shown shown = state.getData(KEY);
			if (shown == null || state.isInvisible || state.getData(Dismembered.ONLY) != null) {
				return;
			}
			if (this.getParentModel() instanceof HumanoidModel<?> person) {
				person(shown, person, poseStack, collector, lightCoords, BloodCoatLayer.gone(state));
			} else {
				other(shown, this.getParentModel(), poseStack, collector, lightCoords, state);
			}
		}
	}

	private static void submitPlayerCorpse(AvatarRenderState avatar, Object[] args) {
		Shown shown = avatar.getData(KEY);
		if (shown != null && args.length >= 4 && args[0] instanceof HumanoidModel<?> body && args[1] instanceof PoseStack poseStack
			&& args[2] instanceof SubmitNodeCollector collector && args[3] instanceof Integer light) {
			person(shown, body, poseStack, collector, light, BloodCoatLayer.gone(avatar));
		}
	}

	// ---- a person --------------------------------------------------------------------------------------------------------

	private static void person(Shown shown, HumanoidModel<?> model, PoseStack poseStack, SubmitNodeCollector collector, int light, int gone) {
		for (int i = 0; i < shown.marks().size(); i++) {
			WoundMarks.Mark mark = shown.marks().get(i);
			LeadShot.Kind kind = mark.lead();
			if (kind == null || (gone & Breaks.limb(mark.part())) != 0) {
				continue;
			}
			ModelPart part = switch (mark.part()) {
				case HEAD -> model.head;
				case RIGHT_ARM -> model.rightArm;
				case LEFT_ARM -> model.leftArm;
				case RIGHT_LEG, RIGHT_FOOT -> model.rightLeg;
				case LEFT_LEG, LEFT_FOOT -> model.leftLeg;
				default -> model.body;
			};
			float[] at = place(mark, (shown.armoured() >> i & 1) != 0 ? ARMOUR_OFF : 0.0F);
			float half = LeadCube.half(kind);
			poseStack.pushPose();
			model.root().translateAndRotate(poseStack);
			part.translateAndRotate(poseStack);
			collector.submitCustomGeometry(poseStack, LeadCube.TYPE,
				(pose, to) -> LeadCube.box(to, pose, at[0] / 16.0F, at[1] / 16.0F, at[2] / 16.0F, half, half, half, LeadCube.LEAD, light));
			poseStack.popPose();
		}
	}

	/** Where {@code mark} lies on its part of a person's model (pixels, in the part's own space), {@code off} the skin. */
	static float[] place(WoundMarks.Mark mark, float off) {
		// the part's box: least x, width, top (y down), height, half its depth
		float least = -4.0F, wide = 8.0F, top = 0.0F, tall = 12.0F, deep = 2.0F;
		switch (mark.part()) {
			case HEAD -> {
				top = -8.0F;
				tall = 8.0F;
				deep = 4.0F;
			}
			case RIGHT_ARM -> {
				least = -3.0F;
				wide = 4.0F;
				top = -2.0F;
			}
			case LEFT_ARM -> {
				least = -1.0F;
				wide = 4.0F;
				top = -2.0F;
			}
			case RIGHT_LEG, LEFT_LEG -> {
				least = -2.0F;
				wide = 4.0F;
			}
			case RIGHT_FOOT, LEFT_FOOT -> {
				least = -2.0F;
				wide = 4.0F;
				top = 8.0F;
				tall = 4.0F;
			}
			default -> {
			}
		}
		float y = top + tall * mark.down(), across = mark.across();
		return switch (mark.side()) {
			case WoundMarks.BACK -> new float[] {least + wide * (1.0F - across), y, deep + off};
			case WoundMarks.RIGHT -> new float[] {least - off, y, deep - 2.0F * deep * across};
			case WoundMarks.LEFT -> new float[] {least + wide + off, y, -deep + 2.0F * deep * across};
			default -> new float[] {least + wide * across, y, -deep - off};
		};
	}

	// ---- any other body --------------------------------------------------------------------------------------------------

	private static void other(Shown shown, EntityModel<?> model, PoseStack poseStack, SubmitNodeCollector collector, int light, LivingEntityRenderState state) {
		List<WoundMarks.Mark> marks = shown.marks();
		Anchor[] anchors = new Anchor[marks.size()];
		float scale = Math.max(state.scale, 0.01F), high = state.boundingBoxHeight / scale, wide = state.boundingBoxWidth / scale;
		for (int i = 0; i < anchors.length; i++) {
			Which which = new Which(shown.body(), marks.get(i).shape());
			Anchor anchor = ANCHORS.get(which);
			if (anchor == null) {
				anchor = find(model, marks.get(i), high, wide);
				if (anchor == null) {
					continue;
				}
				ANCHORS.put(which, anchor);
			}
			anchors[i] = anchor;
		}
		model.root().visit(poseStack, (pose, path, index, cube) -> {
			for (int i = 0; i < anchors.length; i++) {
				Anchor anchor = anchors[i];
				LeadShot.Kind kind = marks.get(i).lead();
				if (anchor == null || kind == null || anchor.cube() != index || !anchor.path().equals(path)) {
					continue;
				}
				float half = LeadCube.half(kind), ring = half * RING, flat = half * 0.25F;
				PoseStack at = new PoseStack();
				at.last().set(pose);
				collector.submitCustomGeometry(at, LeadCube.TYPE, (drawn, to) -> {
					LeadCube.box(to, drawn, anchor.x(), anchor.y(), anchor.z(), half, half, half, LeadCube.LEAD, light);
					if (shown.blood() != BladeBlood.NO_BLOOD) {
						LeadCube.box(to, drawn, anchor.x(), anchor.y(), anchor.z(), anchor.axis() == 0 ? flat : ring, anchor.axis() == 1 ? flat : ring,
							anchor.axis() == 2 ? flat : ring, dark(shown.blood()), light);
					}
				});
			}
		});
	}

	private static int dark(int rgb) {
		return 0xFF000000 | (rgb >> 16 & 0xFF) / 2 << 16 | (rgb >> 8 & 0xFF) / 2 << 8 | (rgb & 0xFF) / 2;
	}

	/** The first cube of {@code model} the ball's line meets, coming in from {@code mark}'s side of the body's box, or (when it meets none) one nearer the middle's. */
	private static @Nullable Anchor find(EntityModel<?> model, WoundMarks.Mark mark, float high, float wide) {
		for (float in = 0.0F; in <= 1.0F; in += 0.25F) {
			// (a model hangs down from 1.501 blocks above the feet, y down, its front to -z and its right to -x)
			float across = (mark.across() - 0.5F) * (1.0F - in) * wide;
			float y = 1.501F - high * (1.0F - (mark.down() + (0.5F - mark.down()) * in));
			float far = wide * 2.0F + 1.0F;
			Vector3f from = switch (mark.side()) {
				case WoundMarks.BACK -> new Vector3f(-across, y, far);
				case WoundMarks.RIGHT -> new Vector3f(-far, y, -across);
				case WoundMarks.LEFT -> new Vector3f(far, y, across);
				default -> new Vector3f(across, y, -far);
			};
			Vector3f way = switch (mark.side()) {
				case WoundMarks.BACK -> new Vector3f(0.0F, 0.0F, -1.0F);
				case WoundMarks.RIGHT -> new Vector3f(1.0F, 0.0F, 0.0F);
				case WoundMarks.LEFT -> new Vector3f(-1.0F, 0.0F, 0.0F);
				default -> new Vector3f(0.0F, 0.0F, 1.0F);
			};
			Anchor[] best = new Anchor[1];
			float[] nearest = {Float.MAX_VALUE};
			model.root().visit(new PoseStack(), (pose, path, index, cube) -> {
				Matrix4f back = pose.pose().invert(new Matrix4f());
				Vector3f o = back.transformPosition(new Vector3f(from)), d = back.transformDirection(new Vector3f(way));
				float enter = 0.0F, leave = Float.MAX_VALUE;
				int axis = -1;
				for (int a = 0; a < 3; a++) {
					float least = (a == 0 ? cube.minX : a == 1 ? cube.minY : cube.minZ) / 16.0F, most = (a == 0 ? cube.maxX : a == 1 ? cube.maxY : cube.maxZ) / 16.0F;
					if (Math.abs(d.get(a)) < 1.0E-6F) {
						if (o.get(a) < least || o.get(a) > most) {
							return;
						}
						continue;
					}
					float t0 = (least - o.get(a)) / d.get(a), t1 = (most - o.get(a)) / d.get(a);
					if (Math.min(t0, t1) > enter) {
						enter = Math.min(t0, t1);
						axis = a;
					}
					leave = Math.min(leave, Math.max(t0, t1));
				}
				if (axis >= 0 && enter <= leave && enter < nearest[0]) {
					nearest[0] = enter;
					best[0] = new Anchor(path, index, o.x + d.x * enter, o.y + d.y * enter, o.z + d.z * enter, axis);
				}
			});
			if (best[0] != null) {
				return best[0];
			}
		}
		return null;
	}
}
