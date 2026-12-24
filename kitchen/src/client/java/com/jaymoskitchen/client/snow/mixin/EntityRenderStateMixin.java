package com.jaymoskitchen.client.snow.mixin;

import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import com.jaymoskitchen.client.snow.render.SnowDataHolder;
import com.jaymoskitchen.client.snow.render.SnowRenderData;

@Mixin(value={EntityRenderState.class})
public class EntityRenderStateMixin
implements SnowDataHolder {
    @Unique
    private Map<SnowRenderData.Key<?>, Object> snow$data;

    @Override
    public Map<SnowRenderData.Key<?>, Object> snow$data() {
        if (this.snow$data == null) {
            this.snow$data = new IdentityHashMap();
        }
        return this.snow$data;
    }
}

