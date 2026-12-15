package com.jaymoskingdoms.client.mixin.mca;

import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** What a render type draws with, for {@code FigureDrawLog} to name its picture. */
@Mixin(RenderType.class)
public interface McaRenderTypeSetupAccessor {
	@Accessor("state")
	RenderSetup jaymoskingdoms$state();
}
