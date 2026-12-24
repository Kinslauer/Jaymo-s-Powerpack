package com.jaymoskitchen.client.snow.render;

import java.util.Map;
import com.jaymoskitchen.client.snow.render.SnowRenderData;

public interface SnowDataHolder {
    public Map<SnowRenderData.Key<?>, Object> snow$data();
}

