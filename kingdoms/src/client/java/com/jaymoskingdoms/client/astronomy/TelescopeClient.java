package com.jaymoskingdoms.client.astronomy;

import com.jaymoskingdoms.astronomy.TelescopeBlock;
import com.jaymoskingdoms.astronomy.Telescopes;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

/** The client's part in looking through a telescope on its stand ({@link Telescopes}): while your eye is to one you count as looking through a spyglass ({@code TelescopeScopingMixin}, {@code TelescopeFovMixin}). */
public final class TelescopeClient {
	private static @Nullable BlockPos at;

	private TelescopeClient() {
	}

	public static void register() {
		BlockEntityRenderers.register(TelescopeBlock.ENTITY, TelescopeRenderer::new);
		ClientPlayNetworking.registerGlobalReceiver(Telescopes.Look.TYPE, (payload, context) -> at = payload.pos().orElse(null));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> at = null);
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			// (gone to another world, or the telescope's gone: the server says so too, a moment later)
			if (at != null && (client.level == null || !client.level.getBlockState(at).is(TelescopeBlock.BLOCK))) {
				at = null;
			}
		});
	}

	/** Whether the player {@code who} is this client's, with their eye to one. */
	public static boolean looking(Object who) {
		return at != null && who == Minecraft.getInstance().player;
	}

	/** Whether it's the one at {@code pos} they're looking through: it isn't drawn in front of their own eye. */
	static boolean through(BlockPos pos) {
		return pos.equals(at) && Minecraft.getInstance().options.getCameraType().isFirstPerson();
	}
}
