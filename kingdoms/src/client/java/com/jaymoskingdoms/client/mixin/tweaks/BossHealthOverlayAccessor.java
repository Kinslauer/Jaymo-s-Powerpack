package com.jaymoskingdoms.client.mixin.tweaks;

import java.util.Map;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.world.BossEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * The boss bars showing now, so the experience meter ({@code SkillMeter}) drops in under them; and vanilla's own drawing of
 * one bar, for the bars a staged boss's bar ({@code StagedBossBars}) draws round.
 */
@Mixin(BossHealthOverlay.class)
public interface BossHealthOverlayAccessor {
	@Accessor("events")
	Map<UUID, LerpingBossEvent> jaymoskingdoms$events();

	@Invoker("extractBar")
	void jaymoskingdoms$extractBar(GuiGraphicsExtractor graphics, int x, int y, BossEvent event);
}
