package com.jaymospowers.client.power.nanite.gadget;

import com.jaymospowers.client.power.nanite.seed.SeedLook;
import com.jaymospowers.power.nanite.gadget.MendingNanitesItem;
import com.jaymospowers.power.nanite.gadget.ThrownNaniteFoam;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** The look of the nanite gadgets: a thrown can of Nanite Foam, and Mending Nanites streaming onto what they mend. */
public final class GadgetClient {
	private GadgetClient() {
	}

	/** Mending Nanites: silver, with a few lit. */
	private static final int[] SILVER = {0xFFE2E8EC, 0xFFC4CCD2, 0xFFA9B2BA, 0xFF8C96A0};

	public static void init() {
		EntityRendererRegistry.register(ThrownNaniteFoam.TYPE, ThrownItemRenderer::new);
		EntityRendererRegistry.register(com.jaymospowers.power.nanite.gadget.Gadgets.TRACKER_DART_ENTITY, ThrownItemRenderer::new);
		EntityRendererRegistry.register(com.jaymospowers.power.nanite.gadget.Gadgets.TRACKER_ARROW_ENTITY, TrackerArrowRenderer::new);
		EntityRendererRegistry.register(com.jaymospowers.power.nanite.gadget.Gadgets.NANITEBALL_ENTITY, ThrownItemRenderer::new);
		EntityRendererRegistry.register(com.jaymospowers.power.nanite.gadget.Gadgets.NANITE_GOO_ENTITY,
			context -> new ThrownItemRenderer<>(context, 0.75F, false));
		EntityRendererRegistry.register(com.jaymospowers.power.nanite.gadget.Gadgets.NANITE_ARROW_ENTITY, NaniteArrowRenderer::new);
		EntityRendererRegistry.register(com.jaymospowers.power.nanite.mob.Swarms.NANITE_SWARM,
			com.jaymospowers.client.power.nanite.look.NaniteSwarmRenderer::new);
		com.jaymospowers.client.power.nanite.nest.NestClient.init();
		// a Naniteball's nanites on creatures
		net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.COLLECT_SUBMITS.register(NaniteCoatLook::draw);
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> NaniteCoatLook.clear());
		ClientTickEvents.END_CLIENT_TICK.register(GadgetClient::tick);
		// Glow Nanites' cool light
		ClientTickEvents.END_CLIENT_TICK.register(CoolLight::tick);
		net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.COLLECT_SUBMITS.register(CoolLight::draw);
	}

	private static void tick(final Minecraft minecraft) {
		if (minecraft.level == null || minecraft.isPaused()) {
			return;
		}
		hubs(minecraft);
		naniteballs(minecraft);
		for (Player player : minecraft.level.players()) {
			if (player.isUsingItem() && player.getUseItem().getItem() instanceof com.jaymospowers.power.nanite.gadget.RecallTonicItem) {
				tonic(minecraft, player);
				continue;
			}
			if (player.isUsingItem() && player.getUseItem().getItem() instanceof com.jaymospowers.power.nanite.gadget.NaniteBrushItem) {
				brushing(minecraft, player);
				continue;
			}
			if (!player.isUsingItem() || !(player.getUseItem().getItem() instanceof MendingNanitesItem)) {
				continue;
			}
			// a stream of nanites from the vial onto what's in the other hand
			final boolean vialInMain = player.getUsedItemHand() == InteractionHand.MAIN_HAND;
			final ItemStack target = player.getItemInHand(vialInMain ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
			if (!MendingNanitesItem.mendable(target)) {
				continue;
			}
			final boolean close = player == minecraft.player && minecraft.options.getCameraType().isFirstPerson();
			final Vec3 from = SeedLook.hand(minecraft, player, vialInMain);
			final Vec3 to = SeedLook.hand(minecraft, player, !vialInMain);
			SeedLook.stream(from, to, close ? 4 : 5, SILVER, 0.35F, close ? 0.04 : 0.08, 0.05F, 0.22F, close ? 0.014F : 0.03F);
			// and crawling over it from all round, closing in
			final double round = close ? 0.12 : 0.3;
			for (int i = 0; i < 3; i++) {
				final Vec3 off = new Vec3(Math.random() - 0.5, Math.random() - 0.5, Math.random() - 0.5).normalize().scale(round);
				SeedLook.stream(to.add(off), to, 1, SILVER, 0.5F, 0.0, 0.05F, 0.25F, close ? 0.01F : 0.022F);
			}
		}
	}

	/** Naniteballs in flight leave a little trail of grey nanites dropping off them. */
	private static void naniteballs(final Minecraft minecraft) {
		final Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		for (net.minecraft.world.entity.Entity entity : minecraft.level.entitiesForRendering()) {
			if (entity instanceof com.jaymospowers.power.nanite.gadget.Naniteball ball && ball.position().distanceToSqr(eye) < 48.0 * 48.0) {
				final Vec3 at = ball.position().add(0.0, 0.1, 0.0);
				final Vec3 drop = at.add((Math.random() - 0.5) * 0.12, -0.12 - Math.random() * 0.1, (Math.random() - 0.5) * 0.12);
				SeedLook.stream(at, drop, 2, com.jaymospowers.client.power.nanite.seed.SeedLook.GOO, 0.25F, 0.08, 0.0F, 0.35F, 0.022F);
			}
		}
	}

	/** Someone using a Nanite Brush: nanites in the dye's color streaming from the brush to where it touches. */
	private static void brushing(final Minecraft minecraft, final Player player) {
		final net.minecraft.world.item.DyeColor dye = com.jaymospowers.power.nanite.gadget.NaniteBrushItem.dye(player, player.getUsedItemHand());
		if (dye == null) {
			return;
		}
		final net.minecraft.world.phys.HitResult hit = player.pick(player.blockInteractionRange(), 1.0F, false);
		if (hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK) {
			return;
		}
		final boolean close = player == minecraft.player && minecraft.options.getCameraType().isFirstPerson();
		final Vec3 from = SeedLook.hand(minecraft, player, player.getUsedItemHand() == InteractionHand.MAIN_HAND);
		final int color = 0xFF000000 | (dye.getTextureDiffuseColor() & 0xFFFFFF);
		SeedLook.stream(from, hit.getLocation(), close ? 3 : 4, new int[] {color, color, SILVER[0]}, 0.3F, close ? 0.04 : 0.08, 0.05F, 0.25F,
			close ? 0.014F : 0.03F);
	}

	/** Violet nanites (the recall vials'). */
	private static final int[] VIOLET = {0xFFB25CE2, 0xFF7436A8, 0xFFD6A0FA, 0xFFA9B2BA};

	/** Drinking a Recall Tonic: nanites gathering round you, more and faster as it works. */
	private static void tonic(final Minecraft minecraft, final Player player) {
		final float done = Math.min(1.0F, player.getTicksUsingItem() / (float) com.jaymospowers.power.nanite.gadget.Recall.TONIC);
		final int count = 1 + Math.round(done * 4.0F);
		final Vec3 middle = player.position().add(0.0, player.getBbHeight() * 0.5, 0.0);
		for (int i = 0; i < count; i++) {
			final double angle = Math.random() * Math.PI * 2.0;
			final double out = 0.9 + Math.random() * 0.5;
			final Vec3 from = player.position().add(Math.cos(angle) * out, Math.random() * player.getBbHeight(), Math.sin(angle) * out);
			SeedLook.stream(from, middle, 1, VIOLET, 0.35F, 0.0, 0.0F, 0.35F, 0.03F);
		}
	}

	/** Your Recall Vials' hubs glint now and then (only for you). */
	private static void hubs(final Minecraft minecraft) {
		if (minecraft.player == null || minecraft.level.getGameTime() % 10 != 0) {
			return;
		}
		final net.minecraft.world.entity.player.Inventory inventory = minecraft.player.getInventory();
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			final net.minecraft.core.GlobalPos hub = inventory.getItem(slot).get(com.jaymospowers.power.nanite.gadget.Recall.HUB);
			if (hub != null && hub.dimension() == minecraft.level.dimension() && hub.pos().closerToCenterThan(minecraft.player.position(), 64.0)) {
				SeedLook.glints(hub.pos(), 2, 0.9F);
			}
		}
	}
}
