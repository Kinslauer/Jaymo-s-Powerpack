package com.jaymospowers.client.fight;

import com.jaymospowers.fight.FightMode;
import com.jaymospowers.fight.FightModules;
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

	private static final Map<Mob, Integer> FISTS_UNTIL = new MapMaker().weakKeys().makeMap();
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
			if (GUARDS.remove(body) != null && body.getMainHandItem().isEmpty()) {
				FISTS_UNTIL.put(body, body.tickCount + FightMode.FIST_TICKS);
			}
			SHIELD_GUARDS.remove(body);
		}
	}

	static boolean shielding(Mob body, net.minecraft.world.item.ItemStack stack) {
		return Boolean.TRUE.equals(SHIELD_GUARDS.get(body)) && com.jaymospowers.fight.Shields.held(body) == stack;
	}

	static void phase(Mob body, Swing.Phase phase) {
		if (phase.state() == 0) {
			Stroke ended = STROKES.remove(body);
			if (ended != null && ended.phase.style() == Style.FIST.ordinal()) {
				FISTS_UNTIL.put(body, body.tickCount + FightMode.FIST_TICKS);
			}
		} else {
			STROKES.put(body, new Stroke(phase, body.tickCount - phase.elapsed()));
		}
	}

	public static void extract(Mob entity, HumanoidRenderState state, float partial) {
		state.setData(SwingPose.KEY, null);
		Stroke stroke = STROKES.get(entity);
		GuardStance stance = GUARDS.get(entity);
		boolean fists = FightModules.FISTS && (entity.getMainHandItem().isEmpty()
			|| com.jaymospowers.boxing.BoxingKit.wornHeld(entity, entity.getMainHandItem()));
		int boxer = fists && FightModules.BOXING ? com.jaymospowers.compat.KingdomsCompat.recentBoxer(entity, FightMode.FIST_TICKS) : -1;
		int until = fists ? FISTS_UNTIL.getOrDefault(entity, 0) : 0;
		boolean recent = boxer >= 0 || entity.tickCount < until;
		boolean acting = fists && (stance != null || stroke != null && stroke.phase.style() == Style.FIST.ordinal()
			|| SwingAnim.usingHands(entity)
			|| entity.isSwinging() && FightMode.fighting(entity) && !(entity instanceof net.minecraft.world.entity.monster.zombie.Zombie));
		if ((stroke != null || stance != null || acting || recent) && !(entity instanceof com.jaymospowers.core.within.WithinShadow)
			&& com.jaymospowers.fight.ArmedHumanoids.disabled(entity)) {
			return;
		}
		if (acting && until != entity.tickCount + FightMode.FIST_TICKS) {
			FISTS_UNTIL.put(entity, entity.tickCount + FightMode.FIST_TICKS);
		}
		if (stroke == null) {
			if (stance == null && recent && !entity.isSwinging() && !entity.isUsingItem() && !entity.isPassenger()) {
				// FightPit's Arrow Slit, Long Guard and Bastion use the same guards as a player.
				GuardStance guard = switch (boxer) {
					case 0 -> GuardStance.HIGH;
					case 1 -> GuardStance.MIDDLE;
					case 2 -> GuardStance.LOW;
					default -> null;
				};
				float[] idle = guard == null ? com.jaymospowers.fight.Wield.rest(Style.FIST, new float[BodyClips.CHANNELS])
					: guard.pose(com.jaymospowers.fight.anim.BodyRig.Grip.FISTS).clone();
				pose(entity, state, Style.FIST, idle, null, 1);
				return;
			}
			Style held = stance == null ? null : fists ? Style.FIST : HeldKinds.style(entity.getMainHandItem());
			boolean shield = stance != null && shieldSide(entity, state) != 0;
			if (held == null && shield) {
				held = Style.FIST; // (nothing to fight with in the main hand, as a player behind a shield)
			}
			if (held != null) {
				float[] pose = (shield ? stance.shieldPose(School.grip(entity, held)) : stance.pose(School.grip(entity, held))).clone();
				pose(entity, state, held, pose, !shield && com.jaymospowers.fight.Wield.pair(entity) ? pose.clone() : null, 2 + stance.ordinal());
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
			float since = entity.tickCount + partial - stroke.start;
			int which = 16 + (stroke.start * 2 + (stroke.phase.state() == 1 ? 0 : 1) & 0xFFFFFF);
			float pace = Swing.pace(stroke.phase.paced(), move);
			if (stroke.phase.held()) {
				clip.sample(stroke.phase.ahead(), pose);
			} else if (stroke.phase.state() == 1 && style != Style.FIST) {
				SwingAnim.gathered(clip, since * pace + stroke.phase.ahead(), pace, pose);
			} else {
				clip.sample(since * pace + stroke.phase.ahead(), pose);
			}
			if (stroke.phase.held()) {
				SwingAnim.shake(pose, since, entity.tickCount + partial);
			}
			if (com.jaymospowers.fight.Wield.pair(entity)) {
				float[] body = new float[BodyClips.CHANNELS], other = new float[BodyClips.CHANNELS];
				com.jaymospowers.fight.Wield.split(pose, stroke.phase.hands(), com.jaymospowers.fight.Wield.rest(style, new float[BodyClips.CHANNELS]), body, other);
				pose(entity, state, style, body, other, which);
			} else {
				pose(entity, state, style, pose, null, which);
			}
		}
	}

	static void clear() {
		FISTS_UNTIL.clear();
		STROKES.clear();
		GUARDS.clear();
		SHIELD_GUARDS.clear();
	}

	/** Which arm {@code entity} holds a raised shield on (-1 right, 1 left), or 0. */
	private static int shieldSide(Mob entity, HumanoidRenderState state) {
		net.minecraft.world.InteractionHand hand = Boolean.TRUE.equals(SHIELD_GUARDS.get(entity)) ? com.jaymospowers.fight.Shields.hand(entity) : null;
		if (hand == null) {
			return 0;
		}
		boolean main = hand == net.minecraft.world.InteractionHand.MAIN_HAND;
		return main == (state.mainArm == net.minecraft.world.entity.HumanoidArm.RIGHT) ? -1 : 1;
	}

	/** {@code second}: a pair's off hand's frame. {@code clip}: tells this pose from the one before, to ease between them. */
	private static void pose(Mob entity, HumanoidRenderState state, Style style, float[] pose, float @org.jspecify.annotations.Nullable [] second, int clip) {
		// (the greatsword's own sprite; a claymore or an odachi is drawn as the hand holds it)
		boolean great = com.jaymospowers.gear.Greatsword.is(entity.getMainHandItem());
		var grip = School.grip(entity, style);
		SwingPose.Posed posed = new SwingPose.Posed(pose, state.mainArm == net.minecraft.world.entity.HumanoidArm.RIGHT ? 1 : -1,
			false, state.yRot, state.xRot, grip, !entity.getOffhandItem().isEmpty(), great);
		if (great) {
			net.minecraft.client.Minecraft.getInstance().getItemModelResolver().updateForLiving(posed.blade, entity.getMainHandItem(),
				net.minecraft.world.item.ItemDisplayContext.NONE, entity);
		}
		posed.rig.second = second;
		posed.clip = clip * 16 + style.ordinal();
		posed.blow = STROKES.get(entity) != null && STROKES.get(entity).phase.state() == 1;
		posed.rest = STROKES.get(entity) == null && GUARDS.get(entity) == null;
		posed.mainWeapon = HeldKinds.fights(entity.getMainHandItem());
		GuardStance raised = GUARDS.get(entity);
		if (raised != null && STROKES.get(entity) == null) {
			posed.shieldSide = shieldSide(entity, state);
			posed.shieldStance = raised;
		}
		// MCA submits its skin and clothing separately. Item submission can precede both model draws.
		posed.rig.standing().apply(pose, posed.hand, state.yRot, state.xRot, state.walkAnimationSpeed,
			entity.onGround(), entity.isCrouching(), entity.isPassenger(), false, grip, posed.offFree);
		if (posed.shieldSide != 0) {
			posed.rig.poseShieldArm(posed.shieldSide, posed.shieldStance, 0.0F, false, false);
		}
		posed.ready = true;
		state.setData(SwingPose.KEY, posed);
	}
}
