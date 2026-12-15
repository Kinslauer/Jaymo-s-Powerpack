package com.jaymoskingdoms.client.mixin.mca;

import java.util.Map;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The pictures a render type binds, by sampler name, for {@code FigureDrawLog}. */
@Mixin(RenderSetup.class)
public interface McaRenderSetupTexturesAccessor {
	@Accessor("textures")
	Map<String, ?> jaymoskingdoms$textures();
}
