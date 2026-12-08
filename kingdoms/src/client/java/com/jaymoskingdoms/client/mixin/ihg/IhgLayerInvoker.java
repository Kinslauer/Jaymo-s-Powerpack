package com.jaymoskingdoms.client.mixin.ihg;

import de.immersivehairgrowth.client.HairLayer;
import de.immersivehairgrowth.client.JsonHairModel;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Immersive Hair Growth's own model lookup (and its cache, cleared on a resource reload), for the hair we draw on MCA looks. */
@Mixin(HairLayer.class)
public interface IhgLayerInvoker {
	@Invoker("resolve")
	static JsonHairModel jaymoskingdoms$resolve(List<String> candidates, boolean warnIfMissing) {
		throw new AssertionError();
	}
}
