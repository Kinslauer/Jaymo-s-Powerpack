package com.jaymoskingdoms.client;

import com.jaymoskingdoms.GunAim;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;

/**
 * A gunner's gun at his shoulder ({@link GunAim}): while the server keeps saying he aims, both arms lie along the gun as a
 * crossbow is held (the gun hand out along the eye, the other under the barrel), following his head, eased up over {@link #IN}
 * ticks and down over {@link #OUT} once the word stops. Laid over the model right after it's posed, like {@link CastPose}.
 */
public final class GunAimPose {
	/** Easing up and down (ticks). */
	static final float IN = 4.0F, OUT = 5.0F;
	/** The most gunners remembered at once. */
	static final int MOST = 64;

	/** This frame's weight for an aiming gunner, on his render state. */
	static final RenderStateDataKey<Float> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:gun_aim");

	/** Entity id → {the entity's age when the gun came up, the age it is held to}. */
	private static final Int2ObjectMap<float[]> AIMING = new Int2ObjectOpenHashMap<>();

	private GunAimPose() {
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(GunAim.Aim.TYPE, (payload, context) -> {
			Minecraft minecraft = context.client();
			Entity entity = minecraft.level == null ? null : minecraft.level.getEntity(payload.entity());
			if (entity == null) {
				return;
			}
			float[] was = AIMING.get(payload.entity());
			float age = entity.tickCount;
			if (was != null && age <= was[1] && age >= was[0]) {
				// still up: held longer
				was[1] = age + payload.ticks();
			} else {
				if (AIMING.size() >= MOST) {
					// (gunners gone out of sight are only forgotten when drawn: a long fight's leftovers, dropped)
					AIMING.clear();
				}
				AIMING.put(payload.entity(), new float[] {age, age + payload.ticks()});
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> AIMING.clear());
	}

	/** The gun's weight for {@code entity} now (0 when it isn't aiming), forgetting one whose aim is over. */
	private static float weight(Entity entity, float partialTicks) {
		float[] aim = AIMING.get(entity.getId());
		if (aim == null) {
			return 0.0F;
		}
		float age = entity.tickCount + partialTicks;
		if (age < aim[0] || age >= aim[1] + OUT || entity.isRemoved()) {
			AIMING.remove(entity.getId());
			return 0.0F;
		}
		return Math.min(ease((age - aim[0]) / IN), ease((aim[1] + OUT - age) / OUT));
	}

	private static float ease(float t) {
		t = Mth.clamp(t, 0.0F, 1.0F);
		return t * t * (3.0F - 2.0F * t);
	}

	/** Render-state extraction: an aiming gunner's weight for this frame. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		if (AIMING.isEmpty()) {
			return;
		}
		float w = weight(entity, partialTicks);
		if (w > 0.0F) {
			state.setData(KEY, w);
		}
	}

	/** Right after a model was posed for this state: the gun up at the shoulder. */
	public static void apply(Model<?> model, Object state) {
		if (!(state instanceof LivingEntityRenderState living) || !(model instanceof HumanoidModel<?> m)) {
			return;
		}
		Float w = living.getData(KEY);
		if (w == null) {
			return;
		}
		boolean left = state instanceof HumanoidRenderState h && h.mainArm == HumanoidArm.LEFT;
		ModelPart lead = left ? m.leftArm : m.rightArm, other = left ? m.rightArm : m.leftArm;
		float side = left ? -1.0F : 1.0F;
		// (as vanilla holds a loaded crossbow: the gun hand along the eye and a little in, the other reaching under the barrel)
		set(lead, -Mth.HALF_PI + m.head.xRot + 0.1F, -0.3F * side + m.head.yRot, 0.0F, w);
		set(other, -1.5F + m.head.xRot, 0.6F * side + m.head.yRot, 0.0F, w);
	}

	private static void set(ModelPart part, float x, float y, float z, float w) {
		part.xRot = Mth.lerp(w, part.xRot, x);
		part.yRot = Mth.lerp(w, part.yRot, y);
		part.zRot = Mth.lerp(w, part.zRot, z);
	}
}
