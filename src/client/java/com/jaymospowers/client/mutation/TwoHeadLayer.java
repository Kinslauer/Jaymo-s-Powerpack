package com.jaymospowers.client.mutation;

import com.jaymospowers.client.Dismembered;
import com.jaymospowers.mutation.TwoHeads;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.EntityModel;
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
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * A two-headed zombie's second head ({@link TwoHeads}), drawn on zombies, husks and drowned: the zombie's own head and
 * hat boxes, from its own texture (no new art), on a short neck at the shoulder or snug beside the main head, sized and
 * moving as its style says.
 * <p>
 * It is its own small model whose trunk copies the zombie's each draw, with the head a child of the trunk, and it's
 * submitted with the zombie's render state: so whatever poses the trunk after the model animates (a corpse's ragdoll, a
 * carried body's hang, Kitchen's and Powers' poses) poses it too, and the head stays on the shoulder.
 * <p>
 * How it moves: {@link TwoHeads#OWN_LOOK} heads turn to the nearest player (or else mob) in {@link #LOOK_RANGE} blocks
 * and otherwise drift about idly; {@link TwoHeads#FOLLOWS} heads follow the main head a beat late. A dead body's head
 * lolls outward and down.
 */
public final class TwoHeadLayer {
	/** On a zombie's render state: its second head's style and where it looks (relative to the body, degrees). */
	public static final RenderStateDataKey<Look> KEY = RenderStateDataKey.create(() -> "jaymospowers:two_heads");

	public record Look(int style, float yaw, float pitch) {
	}

	/** How far an own-look head looks for something to stare at (blocks), and how often it looks again (ticks). */
	static final double LOOK_RANGE = 12.0;
	static final int RESCAN = 20;
	/** How far it can turn and nod (degrees). */
	static final float MAX_YAW = 75.0F, MAX_PITCH = 40.0F;
	/** How quickly it catches up with where it wants to look, per tick: an own-look head, and a following one (a beat late). */
	static final float OWN_EASE = 0.2F, FOLLOW_EASE = 0.1F;
	/** A dead body's head: turned out and hung down (degrees). */
	static final float DEAD_YAW = 25.0F, DEAD_PITCH = 30.0F;
	/** How far it tips out from the main head (degrees): on a shoulder, and beside it. */
	static final float SHOULDER_TILT = 12.0F, BESIDE_TILT = 5.0F;

	/** Per zombie on screen: yaw, pitch, last draw time, the id it stares at (or -1), and when it looks again. */
	private static final Map<Entity, float[]> LOOKS = Collections.synchronizedMap(new WeakHashMap<>());
	private static final Map<Model<?>, HeadModel> MODELS = Collections.synchronizedMap(new WeakHashMap<>());

	private TwoHeadLayer() {
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	public static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (type == EntityTypes.ZOMBIE || type == EntityTypes.HUSK || type == EntityTypes.DROWNED) {
				helper.register((RenderLayer) new Layer(renderer));
			}
		});
	}

	/** From the living renderer's extractRenderState: the second head, if {@code entity} has one, and where it looks. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		Integer style = entity.getAttached(TwoHeads.STYLE);
		if (style == null || state.isBaby) {
			state.setData(KEY, null);
			return;
		}
		float side = outwards(TwoHeads.place(style));
		// a corpse's body is rebuilt from its saved look and never in the world: its head hangs
		if (!entity.isAlive() && entity.deathTime == 0 || entity.level().getEntity(entity.getId()) != entity) {
			state.setData(KEY, new Look(style, DEAD_YAW * side, DEAD_PITCH));
			return;
		}
		float[] look = LOOKS.computeIfAbsent(entity, e -> new float[] {0.0F, 0.0F, -1.0F, -1.0F, 0.0F});
		float time = entity.tickCount + partialTicks;
		float dt = look[2] < 0.0F ? 1.0F : Mth.clamp(time - look[2], 0.0F, 5.0F);
		look[2] = time;
		float yaw, pitch, ease;
		if (!entity.isAlive()) {
			yaw = DEAD_YAW * side;
			pitch = DEAD_PITCH;
			ease = FOLLOW_EASE;
		} else if (TwoHeads.move(style) == TwoHeads.FOLLOWS) {
			yaw = state.yRot;
			pitch = state.xRot;
			ease = FOLLOW_EASE;
		} else {
			Entity target = stareAt(entity, look);
			if (target != null) {
				double dx = target.getX() - entity.getX(), dz = target.getZ() - entity.getZ();
				double dy = target.getEyeY() - entity.getEyeY();
				float world = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
				yaw = Mth.wrapDegrees(world - state.bodyRot);
				pitch = (float) (-Mth.atan2(dy, Math.sqrt(dx * dx + dz * dz)) * Mth.RAD_TO_DEG);
			} else {
				// nothing about: it drifts, out of step with the main head
				int id = entity.getId();
				yaw = 35.0F * Mth.sin(time * 0.035F + id) + 15.0F * Mth.sin(time * 0.11F + id * 3);
				pitch = 5.0F + 10.0F * Mth.sin(time * 0.05F + id * 7);
			}
			ease = OWN_EASE;
		}
		yaw = Mth.clamp(yaw, -MAX_YAW, MAX_YAW);
		pitch = Mth.clamp(pitch, -MAX_PITCH, MAX_PITCH);
		float share = 1.0F - (float) Math.pow(1.0F - ease, dt);
		look[0] += (yaw - look[0]) * share;
		look[1] += (pitch - look[1]) * share;
		state.setData(KEY, new Look(style, look[0], look[1]));
	}

	/** What an own-look head stares at: the nearest player in range, or else the nearest other mob; looked for again now and then. */
	private static @Nullable Entity stareAt(LivingEntity entity, float[] look) {
		if (entity.tickCount >= look[4]) {
			look[4] = entity.tickCount + RESCAN;
			AABB box = entity.getBoundingBox().inflate(LOOK_RANGE);
			LivingEntity best = null;
			double bestDistance = Double.MAX_VALUE;
			boolean bestPlayer = false;
			for (LivingEntity other : entity.level().getEntitiesOfClass(LivingEntity.class, box,
				e -> e != entity && e.isAlive() && !e.isSpectator() && !e.isInvisible() && e.getVehicle() != entity)) {
				boolean player = other instanceof Player;
				double distance = other.distanceToSqr(entity);
				if (player && !bestPlayer || player == bestPlayer && distance < bestDistance) {
					best = other;
					bestDistance = distance;
					bestPlayer = player;
				}
			}
			look[3] = best == null ? -1 : best.getId();
		}
		if (look[3] < 0) {
			return null;
		}
		Entity target = entity.level().getEntity((int) look[3]);
		return target != null && target.isAlive() && target.distanceToSqr(entity) <= LOOK_RANGE * LOOK_RANGE * 1.5 ? target : null;
	}

	/** +1 for a head on the zombie's left (the model's +x), -1 for its right. */
	static float outwards(int place) {
		return place == TwoHeads.LEFT_SHOULDER || place == TwoHeads.BESIDE_LEFT ? 1.0F : -1.0F;
	}

	static final class Layer<S extends LivingEntityRenderState, M extends EntityModel<? super S>> extends RenderLayer<S, M> {
		private final LivingEntityRenderer<?, S, M> renderer;

		Layer(LivingEntityRenderer<?, S, M> renderer) {
			super(renderer);
			this.renderer = renderer;
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
			if (state.getData(KEY) == null || state.isInvisible || state.getData(Dismembered.ONLY) != null) {
				return;
			}
			HeadModel model = MODELS.computeIfAbsent(this.getParentModel(), HeadModel::new);
			collector.order(1).submitModel(model, state, poseStack, RenderTypes.entityCutout(this.renderer.getTextureLocation(state)),
				lightCoords, LivingEntityRenderer.getOverlayCoords(state, 0.0F), state.outlineColor);
		}
	}

	/** The second head: a trunk (drawing nothing) copying the zombie's, the head and hat on it, and its short neck. */
	static final class HeadModel extends EntityModel<LivingEntityRenderState> {
		private final Model<?> parent;
		private final @Nullable ModelPart parentBody;
		private final ModelPart body, head, neck;

		HeadModel(Model<?> parent) {
			super(bake());
			this.parent = parent;
			ModelPart root = parent.root();
			this.parentBody = root.hasChild("body") ? root.getChild("body") : null;
			this.body = root().getChild("body");
			this.head = this.body.getChild("jaymospowers_second_head");
			this.neck = this.head.getChild("neck");
		}

		private static ModelPart bake() {
			MeshDefinition mesh = new MeshDefinition();
			PartDefinition body = mesh.getRoot().addOrReplaceChild("body", CubeListBuilder.create(), PartPose.ZERO);
			// the zombie's own head (0, 0) and hat (32, 0), the vanilla boxes
			PartDefinition head = body.addOrReplaceChild("jaymospowers_second_head",
				CubeListBuilder.create().texOffs(0, 0).addBox(-4.0F, -8.0F, -4.0F, 8.0F, 8.0F, 8.0F), PartPose.ZERO);
			head.addOrReplaceChild("hat", CubeListBuilder.create().texOffs(32, 0).addBox(-4.0F, -8.0F, -4.0F, 8.0F, 8.0F, 8.0F,
				new CubeDeformation(0.5F)), PartPose.ZERO);
			// a short neck under it, cut from the skin on the side and back of the head
			head.addOrReplaceChild("neck", CubeListBuilder.create().texOffs(16, 9).addBox(-1.5F, 0.0F, -1.5F, 3.0F, 2.0F, 3.0F),
				PartPose.ZERO);
			return LayerDefinition.create(mesh, 64, 64).bakeRoot();
		}

		@Override
		@SuppressWarnings({"unchecked", "rawtypes"})
		public void setupAnim(LivingEntityRenderState state) {
			resetPose();
			Look look = state.getData(KEY);
			if (look == null) {
				this.body.visible = false;
				return;
			}
			this.body.visible = true;
			this.body.skipDraw = true;
			if (this.parentBody != null) {
				// the zombie's trunk as it's posed for this body (the parent model last posed another, maybe)
				try {
					((Model) this.parent).setupAnim(state);
				} catch (RuntimeException ignored) {
				}
				this.body.x = this.parentBody.x;
				this.body.y = this.parentBody.y;
				this.body.z = this.parentBody.z;
				this.body.xRot = this.parentBody.xRot;
				this.body.yRot = this.parentBody.yRot;
				this.body.zRot = this.parentBody.zRot;
			}
			int place = TwoHeads.place(look.style());
			float size = TwoHeads.size(look.style()), side = outwards(place);
			boolean shoulder = place == TwoHeads.LEFT_SHOULDER || place == TwoHeads.RIGHT_SHOULDER;
			float half = 4.0F * size;
			if (shoulder) {
				// over the arm's top, sunk a little, on its neck
				this.head.x = side * (4.0F + half * 0.75F + 0.5F);
				this.head.y = -1.5F;
				this.head.zRot = side * SHOULDER_TILT * Mth.DEG_TO_RAD;
			} else {
				// snug against the main head, at its height (its neck in the trunk)
				this.head.x = side * (4.0F + half + 0.25F);
				this.head.y = 0.0F;
				this.head.zRot = side * BESIDE_TILT * Mth.DEG_TO_RAD;
			}
			this.neck.visible = shoulder;
			this.head.xScale = size;
			this.head.yScale = size;
			this.head.zScale = size;
			this.head.yRot = look.yaw() * Mth.DEG_TO_RAD;
			this.head.xRot = look.pitch() * Mth.DEG_TO_RAD;
		}
	}
}
