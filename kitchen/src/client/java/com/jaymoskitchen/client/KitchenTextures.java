package com.jaymoskitchen.client;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * Kitchen's painted textures (closed eyes, dressed bodies, cart covers) on 26.4, where DynamicTexture is gone: each image
 * is uploaded as its own texture under {@code id}, and kept here so it can be read back ({@link #pixels}) and freed when
 * replaced.
 */
public final class KitchenTextures {
	private record Made(NativeImage image, TextureResources resources) {
	}

	private static final Map<Identifier, Made> MADE = new HashMap<>();

	private KitchenTextures() {
	}

	/** Uploads {@code image} as {@code id} (render thread); the image is ours from now on. */
	public static void register(Identifier id, NativeImage image) {
		TextureManager textures = Minecraft.getInstance().getTextureManager();
		release(id);
		TextureResources resources = TextureResources.from2dImage(id::toString, image);
		textures.registerProvider(id, new ExternalTextureProvider(resources));
		MADE.put(id, new Made(image, resources));
	}

	/** Frees {@code id} if Kitchen made it. */
	public static void release(Identifier id) {
		Made was = MADE.remove(id);
		if (was != null) {
			Minecraft.getInstance().getTextureManager().release(id);
			was.resources().close();
			was.image().close();
		}
	}

	/** The pixels of a texture Kitchen made, or null for any other. */
	public static @Nullable NativeImage pixels(Identifier id) {
		Made made = MADE.get(id);
		return made == null ? null : made.image();
	}
}
