// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.entities.animation;

import org.jetbrains.annotations.Nullable;
import com.geckolib.animatable.GeoAnimatable;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.animation.state.AnimationPoint;
import com.geckolib.animation.state.AnimationTimeline;
import com.geckolib.animation.state.ControllerState;
import com.geckolib.loading.math.MolangQueries;
import com.geckolib.model.GeoModel;
import com.geckolib.renderer.base.GeoRenderState;

import java.util.Arrays;
import java.util.function.ToDoubleFunction;
import net.minecraft.world.entity.Entity;

/// Kingdoms: {@link AnimationClock}'s controller, which reads the render state, so it lives with the client.
public final class AnimationClockClient {
    private static final double TICKS_PER_SECOND = AnimationClock.TICKS_PER_SECOND;
    private static final double LOOP_EPSILON = AnimationClock.LOOP_EPSILON;

    private AnimationClockClient() {}

    public static void install() {
        AnimationClock.setFactory(new AnimationClock.Factory() {
            @Override
            public <T extends GeoAnimatable> AnimationController<T> make(
                    String name,
                    int transitionTicks,
                    AnimationController.AnimationStateHandler<T> handler,
                    @Nullable String offsetAnimation,
                    @Nullable ToDoubleFunction<T> startOffset
            ) {
                return new ClockController<>(name, transitionTicks, handler, offsetAnimation, startOffset);
            }

            @Override
            public void restart(AnimationController<?> controller) {
                if (controller instanceof ClockController<?> clock) {
                    clock.restart();
                }
            }
        });
    }

    private static final class ClockController<T extends GeoAnimatable> extends AnimationController<T> {
        @Nullable
        private final String offsetAnimation;
        @Nullable
        private final ToDoubleFunction<T> startOffset;
        @Nullable
        private String lastStarted;
        @Nullable
        private AnimationTimeline.Stage runningStage;
        private double lastAnimationTime;
        @Nullable
        private AnimationPoint returnFrom;
        private double returnStartAge;

        ClockController(
                String name,
                int transitionTicks,
                AnimationStateHandler<T> handler,
                @Nullable String offsetAnimation,
                @Nullable ToDoubleFunction<T> startOffset
        ) {
            super(name, transitionTicks, guard(handler));
            this.offsetAnimation = offsetAnimation;
            this.startOffset = startOffset;
            receiveTriggeredAnimations();
        }

        private static <T extends GeoAnimatable> AnimationStateHandler<T> guard(AnimationStateHandler<T> handler) {
            return test -> {
                AnimationController<T> controller = test.controller();

                if (controller instanceof ClockController<T> clock && clock.isRunningTriggeredClip()) {
                    return PlayState.CONTINUE;
                }

                boolean stopped = controller.getPlayState() == PlayState.STOP;
                RawAnimation previous = controller.getCurrentRawAnimation();
                PlayState result = handler.handle(test);

                if (stopped && result != PlayState.STOP && previous != null && previous.equals(controller.getCurrentRawAnimation())
                        && controller instanceof ClockController<T> clock) {
                    clock.resumeAfterStop(previous);
                }

                return result;
            };
        }

        void restart() {
            this.currentRawAnimation = null;
        }

        void resumeAfterStop(RawAnimation animation) {
            boolean finished = this.timelineTime <= 0;
            this.currentRawAnimation = null;
            setAnimation(animation);

            if (finished) {
                setTransitionTicks(0);
            }
        }

        /// The base check is false on the first frame of a trigger. animationPoint is still null then.
        boolean isRunningTriggeredClip() {
            if (this.triggeredAnimTime < 0) {
                return false;
            }

            return this.animationPoint == null || this.timeline != null && this.timelineTime >= 0 && this.timelineTime < this.timeline.lastAnimationEndTime();
        }

        @Override
        protected boolean checkControllerState(
                T animatable,
                GeoRenderState renderState,
                AnimatableManager<T> manager,
                GeoModel<T> geoModel
        ) {
            boolean wasStopped = this.playState == PlayState.STOP;
            AnimationPoint pointBeforeStop = this.animationPoint;

            super.checkControllerState(animatable, renderState, manager, geoModel);

            if (!wasStopped && this.playState == PlayState.STOP) {
                this.transitionFromPoint = null;
                this.animationPoint = pointBeforeStop;
                appendResetStage();
            }

            AnimationTimeline.Stage stage = currentAnimationStage();
            double offset = 0.0D;
            boolean keyframeZero = false;

            if (stage != null && stage != this.runningStage) {
                keyframeZero = true;
                offset = applyStartOffset(animatable, stage);
            } else if (stage != null && this.animationPoint.animTime() + LOOP_EPSILON < this.lastAnimationTime) {
                keyframeZero = true;
            }

            this.runningStage = stage;
            this.lastAnimationTime = stage == null ? 0.0D : this.animationPoint.animTime();

            if (keyframeZero && animatable instanceof AnimationClock.KeyframeZeroSink sink) {
                sink.keyframeZero(stage.animation().name(), offset);
            }

            if (animatable instanceof Entity entity && entity.level().isClientSide()) {
                AnimationClock.LAST_FRAME.put(entity, entity.tickCount);

                if (keyframeZero && AnimationClock.listener != null) {
                    AnimationClock.listener.keyframeZero(entity, stage.animation().name(), offset);
                }
            }

            return isAnimatingBones();
        }

        @Override
        protected void progressExistingAnimation(
                T animatable,
                GeoRenderState renderState,
                double prevTimelineTime,
                double timeAdvanced
        ) {
            if (this.playState != PlayState.STOP || timeAdvanced <= 0 || this.animationPoint == null || this.timeline == null) {
                super.progressExistingAnimation(animatable, renderState, prevTimelineTime, timeAdvanced);
                return;
            }

            // A stopped clip does not loop. Its reset transition runs instead.
            this.transitionFromPoint = null;

            if (this.timelineTime >= this.timeline.totalTime()) {
                this.timelineTime = FINISHED_ANIMATING;
            }
        }

        @Override
        @Nullable
        public ControllerState extractControllerState(
                T animatable,
                GeoRenderState renderState,
                AnimatableManager<T> manager,
                MolangQueries.Actor<T> actor,
                GeoModel<T> geoModel
        ) {
            ControllerState state = super.extractControllerState(animatable, renderState, manager, actor, geoModel);

            if (state != null && state.transitionTicks() == 0 && state.transitionTime() >= 0) {
                state = new ControllerState(
                        state.animationPoint(),
                        null,
                        state.transitionTime(),
                        this.transitionTicks,
                        state.additive(),
                        state.easingOverride(),
                        renderState,
                        state.queryValues()
                );
            }

            if (state == null || state.prevAnimationPoint() == null || state.transitionTime() >= 0 || state.transitionTicks() != 0) {
                this.returnFrom = null;
                return state;
            }

            AnimationPoint from = state.prevAnimationPoint();
            double age = renderState.getAnimatableAge();

            if (from != this.returnFrom) {
                this.returnFrom = from;
                this.returnStartAge = age;
            }

            double seconds = (age - this.returnStartAge) / TICKS_PER_SECOND;

            if (seconds < BoneReturn.TICKS / TICKS_PER_SECOND) {
                BoneReturn.add(
                        renderState,
                        new ControllerState(
                                from,
                                null,
                                seconds,
                                BoneReturn.TICKS,
                                state.additive(),
                                state.easingOverride(),
                                renderState,
                                state.queryValues()
                        )
                );
            }

            return state;
        }

        private void appendResetStage() {
            if (this.timeline == null || this.transitionTicks <= 0) {
                return;
            }

            AnimationTimeline.Stage[] stages = this.timeline.stages();
            AnimationTimeline.Stage last = stages[stages.length - 1];

            if (last.isTransition()) {
                return;
            }

            AnimationTimeline.Stage reset = new AnimationTimeline.Stage(
                    last.endTime(),
                    last.endTime() + this.transitionTicks / TICKS_PER_SECOND,
                    true,
                    last.animation(),
                    null
            );
            AnimationTimeline.Stage[] extended = Arrays.copyOf(stages, stages.length + 1);
            extended[stages.length] = reset;
            this.timeline = new AnimationTimeline(extended);
        }

        @Nullable
        private AnimationTimeline.Stage currentAnimationStage() {
            if (this.timeline == null || this.animationPoint == null || this.timelineTime < 0) {
                return null;
            }

            AnimationTimeline.Stage stage = this.timeline.getStage(this.timelineTime);
            return stage.isTransition() ? null : stage;
        }

        private double applyStartOffset(T animatable, AnimationTimeline.Stage stage) {
            String name = stage.animation().name();
            boolean firstStart = !name.equals(this.lastStarted);
            this.lastStarted = name;

            if (!firstStart || this.startOffset == null || !name.equals(this.offsetAnimation)) {
                return 0.0D;
            }

            double offset = Math.max(0.0D, this.startOffset.applyAsDouble(animatable));

            if (offset > 0.0D) {
                this.timelineTime = Math.min(stage.startTime() + offset / TICKS_PER_SECOND, stage.endTime());
                this.animationPoint = this.timeline.createAnimationPoint(this.timelineTime, this.animationPoint, this.easingOverride);
            }

            return offset;
        }
    }
}
