package com.jaymoskitchen.pw.client.fishing.mixin;

import com.jaymoskitchen.pw.client.fishing.HookBaitState;
import net.minecraft.client.renderer.entity.state.FishingHookRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** (0.21.62) Gives a fishing hook's render state room for the bait on the hook. */
@Mixin(FishingHookRenderState.class)
public abstract class FishingHookRenderStateMixin implements HookBaitState {
    @Unique
    private final ItemStackRenderState jaymoskitchen$fish_bait = new ItemStackRenderState();

    @Unique
    private final ItemStackRenderState jaymoskitchen$fish_bead = new ItemStackRenderState();

    @Unique
    private float[] jaymoskitchen$fish_line;

    @Override
    public float[] jaymoskitchen$fish_line() {
        return this.jaymoskitchen$fish_line;
    }

    @Override
    public void jaymoskitchen$fish_setLine(float[] line) {
        this.jaymoskitchen$fish_line = line;
    }

    @Override
    public ItemStackRenderState jaymoskitchen$fish_bead() {
        return this.jaymoskitchen$fish_bead;
    }

    @Override
    public ItemStackRenderState jaymoskitchen$fish_bait() {
        return this.jaymoskitchen$fish_bait;
    }
}
