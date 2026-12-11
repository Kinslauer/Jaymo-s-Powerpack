package com.jaymoskingdoms.client.mixin.mca;

import net.conczin.mca.client.gui.VillagerEditorScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * (0.7.165) The page MCA's editor is on, so leaving the creator's name page can save the name ({@code McaDestinyNameMixin}).
 * Whether it's a layered-hair pick page too, which is drawn as a full-screen picker ({@code McaCreatorStyle}). Its Done
 * button, for the start-up creator's Back beside it.
 */
@Mixin(VillagerEditorScreen.class)
public interface McaEditorPageAccessor {
	@Accessor("page")
	String jaymoskingdoms$page();

	@Invoker("isLayeredHairPage")
	boolean jaymoskingdoms$layeredHairPage();

	/** MCA's Done under the figure, so the start-up creator's Back can stand beside it on every page ({@code McaDestinyBackMixin}). */
	@Accessor("doneWidget")
	net.conczin.mca.util.compat.@org.jspecify.annotations.Nullable ButtonWidget jaymoskingdoms$done();
}
