package com.jaymospowers.client.armory.guns;

import com.geckolib.animatable.GeoAnimatable;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.animation.state.AnimationTest;
import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.util.GeckoLibUtil;
import com.jaymospowers.armory.Cyclebow;

/**
 * One of the flintlock guns as GeckoLib animates it: one per gun model, with an animation state for each hand holding
 * one (the renderer's instance id). Two controllers: {@code state} holds the gun loaded, spent, aimed or reloading, and
 * plays the draw when it comes into the hand; {@code shot} plays the fire (hammer, flash, kick) over it when a shot
 * lands, and keys only those bones, so whatever the state holds carries on underneath.
 */
final class GunAnimatable implements GeoAnimatable {
	static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle");
	static final RawAnimation SPENT = RawAnimation.begin().thenLoop("spent");
	static final RawAnimation AIM = RawAnimation.begin().thenLoop("aim");
	static final RawAnimation RELOAD = RawAnimation.begin().thenLoop("reload");
	static final RawAnimation DRAW = RawAnimation.begin().thenPlay("draw");
	static final RawAnimation FIRE = RawAnimation.begin().thenPlay("fire");
	/** The cyclebow's held poses by what it holds: string spanned with three, two, one bolts, and slack with none, one, two. */
	static final RawAnimation IDLE_2 = RawAnimation.begin().thenLoop("idle_2");
	static final RawAnimation IDLE_1 = RawAnimation.begin().thenLoop("idle_1");
	static final RawAnimation LOADING_1 = RawAnimation.begin().thenLoop("loading_1");
	static final RawAnimation LOADING_2 = RawAnimation.begin().thenLoop("loading_2");
	/** Ticks the state controller takes to blend from one held pose to the next. */
	static final int BLEND_TICKS = 3;

	/** Per hand, kept between frames: the shot last played, and a draw waiting to start. */
	private static final DataTicket<Long> PLAYED_SHOT = DataTicket.create("jaymospowers_gun_played_shot", Long.class);
	private static final DataTicket<Long> PLAYED_MOVE = DataTicket.create("jaymospowers_gun_played_move", Long.class);
	private static final DataTicket<Long> PLAYED_DRAW = DataTicket.create("jaymospowers_gun_played_draw", Long.class);

	final String name;
	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

	GunAnimatable(String name) {
		this.name = name;
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<>("state", BLEND_TICKS, this::state));
		controllers.add(new AnimationController<GunAnimatable>("shot", 0, this::shot));
		controllers.add(new AnimationController<GunAnimatable>("move", 0, this::move));
	}

	private PlayState state(AnimationTest<GunAnimatable> test) {
		long draw = test.getDataOrDefault(GunRenderer.DRAW_START, -1L);
		GunState.Cycle cycle = test.getDataOrDefault(GunRenderer.CYCLE, GunState.Cycle.NONE);
		Long played = test.manager().getAnimatableData(PLAYED_DRAW);
		if (draw >= 0 && (played == null || played != draw)) {
			test.manager().setAnimatableData(PLAYED_DRAW, draw);
			if (cycle.rounds() < 0 || (cycle.drawn() && cycle.rounds() == Cyclebow.CHAMBERS)) {
				test.controller().reset();
				return test.setAndContinue(DRAW);
			}
		}
		if (test.isCurrentAnimation(DRAW) && !test.controller().hasAnimationFinished()) {
			return PlayState.CONTINUE;
		}
		if (cycle.rounds() >= 0) {
			return test.setAndContinue(held(cycle));
		}
		GunState.Pose pose = test.getDataOrDefault(GunRenderer.POSE, GunState.Pose.LOADED);
		if (pose == GunState.Pose.RELOAD) {
			return test.setAndContinue(RELOAD);
		}
		if (test.getDataOrDefault(GunRenderer.AIMING, false)) {
			return test.setAndContinue(AIM);
		}
		return test.setAndContinue(pose == GunState.Pose.SPENT ? SPENT : IDLE);
	}

	/** The pose the cyclebow holds for what is in it. */
	private static RawAnimation held(GunState.Cycle cycle) {
		int n = cycle.rounds();
		if (cycle.drawn()) {
			return n >= 3 ? IDLE : n == 2 ? IDLE_2 : IDLE_1;
		}
		return n <= 0 ? SPENT : n == 1 ? LOADING_1 : LOADING_2;
	}

	/** The cyclebow's last move (load, span, fire, cartridge) over the pose, started once and played through; it keys every bone. */
	private PlayState move(AnimationTest<GunAnimatable> test) {
		GunState.Cycle cycle = test.getDataOrDefault(GunRenderer.CYCLE, GunState.Cycle.NONE);
		Long played = test.manager().getAnimatableData(PLAYED_MOVE);
		if (cycle.moveStart() >= 0 && (played == null || played != cycle.moveStart())) {
			test.manager().setAnimatableData(PLAYED_MOVE, cycle.moveStart());
			test.controller().reset();
			return test.setAndContinue(RawAnimation.begin().thenPlay(cycle.move()));
		}
		if (cycle.moveStart() >= 0 && !test.controller().hasAnimationFinished()) {
			return PlayState.CONTINUE;
		}
		return PlayState.STOP;
	}

	private PlayState shot(AnimationTest<GunAnimatable> test) {
		long shot = test.getDataOrDefault(GunRenderer.SHOT_START, -1L);
		Long played = test.manager().getAnimatableData(PLAYED_SHOT);
		if (shot >= 0 && (played == null || played != shot)) {
			test.manager().setAnimatableData(PLAYED_SHOT, shot);
			test.controller().reset();
			return test.setAndContinue(FIRE);
		}
		if (test.isCurrentAnimation(FIRE) && !test.controller().hasAnimationFinished()) {
			return PlayState.CONTINUE;
		}
		return PlayState.STOP;
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}
}
