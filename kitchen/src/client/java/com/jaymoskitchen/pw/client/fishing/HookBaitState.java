package com.jaymoskitchen.pw.client.fishing;

import net.minecraft.client.renderer.item.ItemStackRenderState;

/** (0.21.62) The bait drawn under a fishing hook, carried on its render state ({@link com.jaymoskitchen.pw.client.fishing.mixin.FishingHookRenderStateMixin}). */
public interface HookBaitState {
    ItemStackRenderState jaymoskitchen$fish_bait();

    /** The dye bead fitted as a float, drawn over the bobber. */
    ItemStackRenderState jaymoskitchen$fish_bead();

    /** (F6) The hanging line's points ({@link HangingLine#points}), or null to draw vanilla's. */
    float @org.jspecify.annotations.Nullable [] jaymoskitchen$fish_line();

    void jaymoskitchen$fish_setLine(float @org.jspecify.annotations.Nullable [] line);
}
