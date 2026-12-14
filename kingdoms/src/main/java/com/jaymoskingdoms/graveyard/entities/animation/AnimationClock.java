// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.entities.animation;

import org.jetbrains.annotations.Nullable;
import com.geckolib.animatable.GeoAnimatable;
import com.geckolib.animation.AnimationController;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.ToDoubleFunction;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;

/// Reports keyframe 0 of each animation start and each loop restart.
public final class AnimationClock {
    private static final int RENDER_GRACE_TICKS = 2;
    static final double TICKS_PER_SECOND = 20.0D;
    static final double LOOP_EPSILON = 1.0E-6D;
    static final Map<Entity, Integer> LAST_FRAME = new WeakHashMap<>();
    @Nullable
    static Listener listener;
    /// Kingdoms: the controllers that report keyframe zero and blend back are drawn on the client only (they read the
    /// render state), so the client hands them in (AnimationClockClient); a server makes plain ones.
    @Nullable
    private static Factory factory;

    private AnimationClock() {}

    public interface Listener {
        void keyframeZero(Entity entity, String animation, double startOffsetTicks);

        void playTracked(Entity entity, @Nullable SoundEvent sound);

        void playDetached(Entity entity, @Nullable SoundEvent sound);
    }

    interface KeyframeZeroSink {
        void keyframeZero(String animation, double startOffsetTicks);
    }

    /// Makes the client's clock controllers, and restarts one.
    public interface Factory {
        <T extends GeoAnimatable> AnimationController<T> make(
                String name,
                int transitionTicks,
                AnimationController.AnimationStateHandler<T> handler,
                @Nullable String offsetAnimation,
                @Nullable ToDoubleFunction<T> startOffset
        );

        void restart(AnimationController<?> controller);
    }

    public static void setFactory(Factory value) {
        factory = value;
    }

    public static void setListener(@Nullable Listener value) {
        listener = value;
    }

    public static boolean isRendered(Entity entity) {
        Integer frame = LAST_FRAME.get(entity);
        return frame != null && entity.tickCount - frame <= RENDER_GRACE_TICKS;
    }

    public static void playTracked(Entity entity, @Nullable SoundEvent sound) {
        if (listener != null) {
            listener.playTracked(entity, sound);
        }
    }

    public static void playDetached(Entity entity, @Nullable SoundEvent sound) {
        if (listener != null && sound != null) {
            listener.playDetached(entity, sound);
        }
    }

    /// Restarts the running clip with a blend from the current pose.
    public static void restart(AnimationController<?> controller) {
        if (factory != null) {
            factory.restart(controller);
        }
    }

    public static <T extends GeoAnimatable> AnimationController<T> controller(
            String name,
            int transitionTicks,
            AnimationController.AnimationStateHandler<T> handler
    ) {
        return controller(name, transitionTicks, handler, null, null);
    }

    public static <T extends GeoAnimatable> AnimationController<T> controller(
            String name,
            int transitionTicks,
            AnimationController.AnimationStateHandler<T> handler,
            @Nullable String offsetAnimation,
            @Nullable ToDoubleFunction<T> startOffset
    ) {
        if (factory != null) {
            return factory.make(name, transitionTicks, handler, offsetAnimation, startOffset);
        }

        AnimationController<T> plain = new AnimationController<>(name, transitionTicks, handler);
        plain.receiveTriggeredAnimations();
        return plain;
    }
}
