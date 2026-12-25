package com.jaymoskingdoms.client;

import java.lang.reflect.Method;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * Jaymo's Kitchen (optional) marks the render state of a body lying dead with the parts it has lost
 * ({@code Severed.KEY}: head, right arm, left arm, right leg, left leg, lowest bit first). Vanilla-modelled bodies are
 * drawn without them by Kitchen itself; our GeckoLib mobs read the bits here and hide their own bones. The rot, char and
 * frost on it ({@code Dressed}) are read here too, for the risen bodies ({@link RisenBodyLayer}).
 */
public final class KitchenParts {
	private static final @Nullable RenderStateDataKey<Integer> KEY = key();

	private KitchenParts() {
	}

	@SuppressWarnings("unchecked")
	private static @Nullable RenderStateDataKey<Integer> key() {
		if (!FabricLoader.getInstance().isModLoaded("jaymoskitchen")) {
			return null;
		}
		try {
			return (RenderStateDataKey<Integer>) Class.forName("com.jaymoskitchen.client.corpse.Severed").getField("KEY").get(null);
		} catch (ReflectiveOperationException | ClassCastException e) {
			return null;
		}
	}

	/** How {@code state}'s body lies dressed, rotted, eaten or burnt ({@code Dressed.KEY}); null without Kitchen. */
	private static final @Nullable RenderStateDataKey<Integer> DRESSED = dressedKey();
	/** {@code Dressed.texture(Object, Identifier)}: a texture with all that painted on it; null without Kitchen. */
	private static final @Nullable Method PAINT = paint();
	/** Where in {@code Dressed.KEY} its wear starts, and in that how bare to the bone it is ({@code Dressed.WEAR_SHIFT}, {@code Wear.BARE}). */
	private static final int WEAR_SHIFT = 12, BARE = 6;

	@SuppressWarnings("unchecked")
	private static @Nullable RenderStateDataKey<Integer> dressedKey() {
		if (KEY == null) {
			return null;
		}
		try {
			return (RenderStateDataKey<Integer>) Class.forName("com.jaymoskitchen.client.corpse.Dressed").getField("KEY").get(null);
		} catch (ReflectiveOperationException | ClassCastException e) {
			return null;
		}
	}

	private static @Nullable Method paint() {
		if (KEY == null) {
			return null;
		}
		try {
			return Class.forName("com.jaymoskitchen.client.corpse.Dressed").getMethod("texture", Object.class, Identifier.class);
		} catch (ReflectiveOperationException e) {
			return null;
		}
	}

	/** Whether {@code state}'s body has rotted or been eaten to the bone somewhere. */
	static boolean bared(EntityRenderState state) {
		Integer dressed = DRESSED == null ? null : state.getData(DRESSED);
		return dressed != null && (dressed >> WEAR_SHIFT + BARE & 7) > 0;
	}

	/** {@code texture} with the rot, char or frost of {@code state}'s body on it (itself, for the living). */
	static Identifier dressed(EntityRenderState state, Identifier texture) {
		if (PAINT == null || DRESSED == null || state.getData(DRESSED) == null) {
			return texture;
		}
		try {
			return PAINT.invoke(null, state, texture) instanceof Identifier painted ? painted : texture;
		} catch (ReflectiveOperationException e) {
			return texture;
		}
	}

	/** The parts {@code state}'s body has lost (0 for the living, and without Kitchen). */
	public static int missing(Object state) {
		if (KEY == null || !(state instanceof EntityRenderState entity)) {
			return 0;
		}
		Integer lost = entity.getData(KEY);
		return lost == null ? 0 : lost;
	}
}
