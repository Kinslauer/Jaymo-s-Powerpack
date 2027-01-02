package com.jaymospowers.client;

import com.jaymospowers.client.mixin.LivingRendererScaleInvoker;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * How tall a body is drawn next to a plain player's. MCA draws everyone by their genes, up to a fifth shorter or taller, and the
 * body's own numbers (its box, its scale) say nothing of it: what has to lie on someone's palms or head is placed by this.
 */
public final class DrawnHeight {
	/** How a plain player's renderer scales its model. */
	private static final float PLAYER = 0.9375F;
	/** Looked at again after this many ticks: genes hardly ever change. */
	private static final int KEEPS = 40;

	private record Seen(float share, int at) {
	}

	private static final Map<LivingEntity, Seen> SEEN = new WeakHashMap<>();

	private DrawnHeight() {
	}

	/** {@code body}'s drawn height over a plain player's (1 when nothing draws it otherwise); its scale attribute isn't in it. */
	public static float share(LivingEntity body, float partialTicks) {
		Seen seen = SEEN.get(body);
		if (seen == null || body.tickCount - seen.at >= KEEPS || body.tickCount < seen.at) {
			seen = new Seen(look(body, partialTicks), body.tickCount);
			SEEN.put(body, seen);
		}
		return seen.share;
	}

	private static float look(LivingEntity body, float partialTicks) {
		EntityRenderer<? super Entity, ?> renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(body);
		if (!(renderer instanceof LivingRendererScaleInvoker scaling)) {
			return 1.0F;
		}
		EntityRenderState state = renderer.createRenderState(body, partialTicks);
		if (!(state instanceof LivingEntityRenderState living)) {
			return 1.0F;
		}
		PoseStack own = new PoseStack();
		scaling.jaymospowers$scale(living, own);
		float tall = Math.abs(own.last().pose().m11()) / PLAYER;
		return tall > 0.0F ? tall : 1.0F;
	}
}
