package com.jaymoskitchen.pw.combat;

import com.jaymoskitchen.pw.JaymosPowers;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.entity.LivingEntity;

/**
 * An enemy's poise catches a blow and everyone sees it do so (Andy, 2026-11-30: "they need to visibly block, wither with the
 * shield or the held weapon"): the arm with the shield, or the weapon, comes up ({@code client.combat.ReflexBlockPose}).
 * Only the look: it isn't a raised guard, so it stops nothing by itself and parries nothing. Kingdoms' {@code MobBlocks}
 * calls {@link #show} by reflection.
 */
public final class ReflexBlock {
	/** How long the arm is up (ticks). */
	public static final int TICKS = 12;

	/** The game time it caught the blow, doubled, and one more if with the off hand. Synced to everyone near, not saved. */
	public static final AttachmentType<Long> SHOWN = AttachmentRegistry.create(JaymosPowers.id("reflex_block"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG.cast(), AttachmentSyncPredicate.all()));

	private ReflexBlock() {
	}

	public static void show(LivingEntity body, boolean offHand) {
		body.setAttached(SHOWN, body.level().getGameTime() * 2L + (offHand ? 1L : 0L));
	}
}
