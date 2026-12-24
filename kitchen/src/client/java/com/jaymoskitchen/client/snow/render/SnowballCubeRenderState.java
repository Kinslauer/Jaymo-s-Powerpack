package com.jaymoskitchen.client.snow.render;

import net.minecraft.client.renderer.entity.state.ThrownItemRenderState;

public class SnowballCubeRenderState extends ThrownItemRenderState {
    public float spinOffset;
    public boolean hidden;
    /** A real snowball, drawn as a cube of snow; anything else wearing the snowball entity (a rock, a smoke bomb, an ice shard) keeps its own look. */
    public boolean snow;
}
