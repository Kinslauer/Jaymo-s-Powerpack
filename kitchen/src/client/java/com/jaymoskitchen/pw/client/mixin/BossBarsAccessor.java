package com.jaymoskitchen.pw.client.mixin;

import java.util.Map;
import java.util.UUID;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.LerpingBossEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The boss bars showing now, so the locked foe's bar ({@code PostureBar}) keeps under them and never doubles one. */
@Mixin(BossHealthOverlay.class)
public interface BossBarsAccessor {
	@Accessor("events")
	Map<UUID, LerpingBossEvent> jaymoskitchen$bossBars();
}
