package com.jaymospowers.client;

import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.Vaporize;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;

/**
 * A body being vaporized ({@link Vaporize}), drawn: over its death it's unmade piece by piece where it stands, not
 * toppling. The arms and legs shrink away from their ends (hands and feet first) to the shoulder and hip, then the trunk
 * from the waist up, the head last; each part gives off grey ash as it goes, drifting off and settling. Shrunk right
 * after the model animates and put back once it's drawn ({@link #restore}), like every part {@link Dismembered} hides.
 */
final class Vaporized {
	/** On a body's render state: how far its unmaking has gone, 0 to 1. */
	static final RenderStateDataKey<Float> PROGRESS = RenderStateDataKey.create(() -> "jaymospowers:vaporized");
	/** On a body being unmade that isn't built like a person (a llama, a wolf): the rest of its model goes with its trunk. */
	static final RenderStateDataKey<Boolean> BEAST = RenderStateDataKey.create(() -> "jaymospowers:vaporized_beast");
	/** When each part is gone (a share of the unmaking): the limbs by here, the trunk from and by these, the head from and by these. */
	static final float LIMBS_GONE = 0.55F, TRUNK_FROM = 0.4F, TRUNK_GONE = 0.8F, HEAD_FROM = 0.7F, HEAD_GONE = 1.0F;
	/** Ash given off each tick while it's unmade, and a few more for each part as it goes. */
	static final int ASH_PER_TICK = 6, ASH_BURST = 12;
	private static final String[] TRUNK = {"body", "torso", "upper_body", "chest", "abdomen"};
	private static final int[] LIMBS = {Dismember.RIGHT_ARM, Dismember.LEFT_ARM, Dismember.RIGHT_LEG, Dismember.LEFT_LEG};
	/** Parts shrunk for the model being drawn, with the scales to put back. */
	private static final List<ModelPart> SHRUNK = new ArrayList<>();
	private static final List<float[]> SCALES = new ArrayList<>();
	/** Each body's last tick ash was given off, and how far it had gone then. */
	private static final Map<LivingEntity, float[]> ASHED = new WeakHashMap<>();

	private Vaporized() {
	}

	/** Onto {@code state}: how far {@code entity}'s unmaking has gone (it stands where it died instead of toppling), and its ash. */
	static void extract(LivingEntity entity, EntityRenderState state) {
		if (!Vaporize.vaporizing(entity) || !(state instanceof LivingEntityRenderState living) || living.deathTime <= 0.0F) {
			state.setData(PROGRESS, null);
			state.setData(BEAST, null);
			return;
		}
		float progress = Mth.clamp(living.deathTime / Vaporize.TICKS, 0.0F, 1.0F);
		state.setData(PROGRESS, progress);
		state.setData(BEAST, Dismember.canLoseParts(entity) ? null : Boolean.TRUE);
		// unmade where it stands: no topple, no red flash
		living.deathTime = 0.0F;
		living.hasRedOverlay = false;
		ash(entity, progress);
	}

	/** Right after a model animates: the parts the unmaking has reached shrunk away. */
	static void crumble(ModelPart root, Object state) {
		if (!(state instanceof EntityRenderState renderState)) {
			return;
		}
		Float progress = renderState.getData(PROGRESS);
		if (progress == null) {
			return;
		}
		// parts the blast missed have fallen off already (each lies by itself): gone from the body at once
		Integer fallen = renderState.getData(Dismembered.MISSING);
		for (int part : Dismember.PARTS) {
			if (fallen != null && (fallen & part) != 0) {
				Dismembered.hidePart(Dismembered.limb(root, part));
			}
		}
		float limbs = 1.0F - Mth.clamp(progress / LIMBS_GONE, 0.0F, 1.0F);
		for (int part : LIMBS) {
			ModelPart limb = Dismembered.limb(root, part);
			if (limb != null) {
				// about its pivot (the shoulder, the hip): the hand or foot end goes first
				scale(limb, 1.0F, limbs, 1.0F);
			}
		}
		float trunk = 1.0F - Mth.clamp((progress - TRUNK_FROM) / (TRUNK_GONE - TRUNK_FROM), 0.0F, 1.0F);
		for (String name : TRUNK) {
			ModelPart found = Dismembered.find(root, name);
			if (found != null) {
				// about its pivot at the neck: from the waist up
				scale(found, 1.0F, trunk, 1.0F);
				break;
			}
		}
		float head = 1.0F - Mth.clamp((progress - HEAD_FROM) / (HEAD_GONE - HEAD_FROM), 0.0F, 1.0F);
		ModelPart found = Dismembered.limb(root, Dismember.HEAD);
		if (found != null) {
			scale(found, head, head, head);
		}
		if (renderState.getData(BEAST) != null) {
			// what no name above covers (packs, tails, necks, whole bodies under another name) shrinks away with the trunk
			Set<ModelPart> done = Collections.newSetFromMap(new IdentityHashMap<>());
			done.add(root);
			done.addAll(SHRUNK);
			if (found != null) {
				done.addAll(found.getAllParts());
			}
			for (ModelPart part : root.getAllParts()) {
				if (!done.contains(part)) {
					scale(part, trunk, trunk, trunk);
				}
			}
		}
	}

	private static void scale(ModelPart part, float x, float y, float z) {
		if (x >= 1.0F && y >= 1.0F && z >= 1.0F) {
			return;
		}
		SHRUNK.add(part);
		SCALES.add(new float[] {part.xScale, part.yScale, part.zScale});
		if (y <= 0.001F) {
			// gone: drawn as nothing at all (a zero scale can't be inverted for its lighting)
			Dismembered.hidePart(part);
			return;
		}
		part.xScale *= x;
		part.yScale *= y;
		part.zScale *= z;
	}

	/** Once the model's drawn: every shrunk part its own size again. */
	static void restore() {
		if (SHRUNK.isEmpty()) {
			return;
		}
		for (int i = 0; i < SHRUNK.size(); i++) {
			ModelPart part = SHRUNK.get(i);
			float[] was = SCALES.get(i);
			part.xScale = was[0];
			part.yScale = was[1];
			part.zScale = was[2];
		}
		SHRUNK.clear();
		SCALES.clear();
	}

	/**
	 * Grey ash off the parts the unmaking is at (once a tick, however often it's drawn): low and at the shoulders while the
	 * limbs go, the middle while the trunk does, the top for the head; a burst each time a part has just gone.
	 */
	private static void ash(LivingEntity entity, float progress) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			return;
		}
		float[] last = ASHED.get(entity);
		if (last != null && (int) last[0] == entity.tickCount) {
			return;
		}
		float before = last == null ? 0.0F : last[1];
		ASHED.put(entity, new float[] {entity.tickCount, progress});
		RandomSource random = entity.getRandom();
		double h = entity.getBbHeight(), w = entity.getBbWidth();
		int bursts = (crossed(before, progress, LIMBS_GONE) ? ASH_BURST : 0) + (crossed(before, progress, TRUNK_GONE) ? ASH_BURST : 0)
			+ (crossed(before, progress, HEAD_GONE - 0.05F) ? ASH_BURST : 0);
		for (int i = 0; i < ASH_PER_TICK + bursts; i++) {
			double share = progress < LIMBS_GONE ? (random.nextBoolean() ? 0.1 + random.nextDouble() * 0.3 : 0.55 + random.nextDouble() * 0.2)
				: progress < TRUNK_GONE ? 0.4 + random.nextDouble() * 0.35 : 0.8 + random.nextDouble() * 0.2;
			double x = entity.getX() + (random.nextDouble() - 0.5) * w * 1.2, y = entity.getY() + h * share, z = entity.getZ() + (random.nextDouble() - 0.5) * w * 1.2;
			// grey flakes that drift down and settle; now and then a wisp of smoke
			level.addParticle(random.nextInt(3) == 0 ? ParticleTypes.WHITE_ASH : ParticleTypes.ASH, x, y, z,
				(random.nextDouble() - 0.5) * 0.04, 0.01 + random.nextDouble() * 0.03, (random.nextDouble() - 0.5) * 0.04);
			if (random.nextInt(8) == 0) {
				level.addParticle(ParticleTypes.SMOKE, x, y, z, 0.0, 0.02, 0.0);
			}
		}
	}

	private static boolean crossed(float before, float now, float mark) {
		return before < mark && now >= mark;
	}
}
