package com.jaymoskitchen.client.snow.anim;

import com.zigythebird.playeranim.accessors.IAvatarAnimationState;
import net.fabricmc.loader.api.FabricLoader;

/** Whether Player Animation Library is drawing a body for first person, read only when PAL is installed (Kitchen runs without it). */
public final class PalFirstPerson {
    public static final boolean PAL = FabricLoader.getInstance().isModLoaded("player_animation_library");

    private PalFirstPerson() {
    }

    public static boolean pass(Object renderState) {
        return PAL && Pal.pass(renderState);
    }

    private static final class Pal {
        static boolean pass(Object renderState) {
            return renderState instanceof IAvatarAnimationState state && state.playerAnimLib$isFirstPersonPass();
        }
    }
}
