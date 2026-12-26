package com.jaymospowers.client.fight;

import com.jaymospowers.fight.Guard;
import com.jaymospowers.fight.GuardStance;
import com.jaymospowers.fight.School;
import com.jaymospowers.fight.Style;
import com.jaymospowers.fight.Swing;
import com.jaymospowers.fight.anim.BodyClips;
import com.google.common.collect.MapMaker;
import java.util.Map;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.Mob;

/** The same phase clock for practice figures and armed mobs. */
public final class MobSwingPose {
	private record Stroke(Swing.Phase phase, int start) {
	}

	private static final Map<Mob, Stroke> STROKES = new MapMaker().weakKeys().makeMap();

	private static final Map<Mob, GuardStance> GUARDS = new MapMaker().weakKeys().makeMap();
	private static final Map<Mob, Boolean> SHIELD_GUARDS = new MapMaker().weakKeys().makeMap();

	static void guard(Mob body, Guard.State state) {
		if (state.up()) {
			GUARDS.put(body, GuardStance.values()[state.stance()]);
			if (state.shield()) {
				SHIELD_GUARDS.put(body, Boolean.TRUE);
			} else {
				SHIELD_GUARDS.remove(body);
			}
		} else {
			GUARDS.remove(body);
			SHIELD_GUARDS.remove(body);
		}
	}

	static boolean shielding(Mob body, net.minecraft.world.item.ItemStack stack) {
		return Boolean.TRUE.equals(SHIELD_GUARDS.get(body)) && com.jaymospowers.fight.Shields.held(body) == stack;
	}

	static void phase(Mob body, Swing.Phase phase) {
		if (phase.state() == 0) {
			STROKES.remove(body);
		} else {
			STROKES.put(body, new Stroke(phase, body.tickCount - phase.elapsed()));
		}
	}

	public static void extract(Mob entity, HumanoidRenderState state, float partial) {
		state.setData(SwingPose.KEY, null);
		Stroke stroke = STROKES.get(entity);
		if ((stroke != null || GUARDS.containsKey(entity)) && !(entity instanceof com.jaymospowers.core.within.WithinShadow)
			&& com.jaymospowers.fight.ArmedHumanoids.disabled(entity)) {
			return;
		}
		if (stroke == null) {
			GuardStance stance = GUARDS.get(entity);
			Style held = stance == null ? null : Style.of(entity.getMainHandItem());
			if (held != null) {
				pose(entity, state, held, stance.pose(School.grip(entity, held)).clone());
			}
			return;
		}
		Style style = Style.values()[stroke.phase.style()];
		var move = stroke.phase.move() < 0 ? null : School.move(stroke.phase.move()) != null ? School.move(stroke.phase.move()) : style.move(stroke.phase.move());
		if (move == null) {
			return;
		}
		var clip = School.clip(style, move, stroke.phase.state() != 1);
		if (clip != null) {
			float[] pose = new float[BodyClips.CHANNELS];
			clip.sample(entity.tickCount + partial - stroke.start, pose);
			pose(entity, state, style, pose);
		}
	}

	static void clear() {
		STROKES.clear();
		GUARDS.clear();
		SHIELD_GUARDS.clear();
	}

	private static void pose(Mob entity, HumanoidRenderState state, Style style, float[] pose) {
		// (the greatsword's own sprite; a claymore or an odachi is drawn as the hand holds it)
		boolean great = com.jaymospowers.gear.Greatsword.is(entity.getMainHandItem());
		var grip = School.grip(entity, style);
		SwingPose.Posed posed = new SwingPose.Posed(pose, state.mainArm == net.minecraft.world.entity.HumanoidArm.RIGHT ? 1 : -1,
			false, state.yRot, state.xRot, grip, !entity.getOffhandItem().isEmpty(), great);
		if (great) {
			net.minecraft.client.Minecraft.getInstance().getItemModelResolver().updateForLiving(posed.blade, entity.getMainHandItem(),
				net.minecraft.world.item.ItemDisplayContext.NONE, entity);
		}
		// MCA submits its skin and clothing separately. Item submission can precede both model draws.
		posed.rig.standing().apply(pose, posed.hand, state.yRot, state.xRot, state.walkAnimationSpeed,
			entity.onGround(), entity.isCrouching(), entity.isPassenger(), false, grip, posed.offFree);
		posed.ready = true;
		state.setData(SwingPose.KEY, posed);
	}
}
