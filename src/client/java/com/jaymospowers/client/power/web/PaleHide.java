package com.jaymospowers.client.power.web;

import com.jaymospowers.JaymosPowers;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ReloadableTexture;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;

/**
 * Raevyx's skin with the black gone out of it, for the pale drake: Leon Saint's own painting, looked up where Kingdoms ships it unedited,
 * and turned pearl as it's loaded. His file is never changed, nor a copy of it written.
 */
final class PaleHide extends ReloadableTexture {
	private static final Identifier ID = JaymosPowers.id("textures/entity/pale_raevyx");
	/** What his black turns to, by how light it is, and his red, by how red: each a level (0-255) and its colour. */
	private static final int[][] BLACK = {{8, 0x6F6A80}, {22, 0x8F8AA0}, {38, 0xAAA5B8}, {60, 0xC9C4D4}, {120, 0xE6E2EE}, {255, 0xFFFFFF}},
		RED = {{30, 0xA59BB8}, {90, 0xC8BCD8}, {160, 0xE6DCF0}, {255, 0xFBF5FF}};
	/** This much redder than it's anything else, it's all red. */
	private static final float ALL_RED = 110.0F;

	private static boolean there;

	private PaleHide() {
		super(ID);
	}

	/** The skin, put in with the game's textures the first time it's asked for. */
	static Identifier get() {
		if (!there) {
			there = true;
			Minecraft.getInstance().getTextureManager().registerAndLoad(ID, new PaleHide());
		}
		return ID;
	}

	@Override
	public TextureContents loadContents(ResourceManager manager) throws IOException {
		TextureContents his = TextureContents.load(manager, DrakeArt.skin("raevyx"));
		NativeImage image = his.image();
		for (int y = 0; y < image.getHeight(); y++) {
			for (int x = 0; x < image.getWidth(); x++) {
				int argb = image.getPixel(x, y);
				if (argb >>> 24 != 0) {
					image.setPixel(x, y, argb & 0xFF000000 | pale(argb));
				}
			}
		}
		return his;
	}

	/** A colour of his with the black gone out of it. */
	static int pale(int rgb) {
		int r = rgb >> 16 & 0xFF, g = rgb >> 8 & 0xFF, b = rgb & 0xFF;
		float red = Mth.clamp((r - Math.max(g, b)) / ALL_RED, 0.0F, 1.0F);
		return mix(ramp(BLACK, (r + g + b) / 3.0F), ramp(RED, r), red);
	}

	private static int ramp(int[][] stops, float level) {
		for (int i = 1; i < stops.length; i++) {
			if (level < stops[i][0]) {
				return mix(stops[i - 1][1], stops[i][1], Mth.clamp((level - stops[i - 1][0]) / (stops[i][0] - stops[i - 1][0]), 0.0F, 1.0F));
			}
		}
		return stops[stops.length - 1][1];
	}

	private static int mix(int from, int to, float t) {
		int r = (int) Mth.lerp(t, from >> 16 & 0xFF, to >> 16 & 0xFF), g = (int) Mth.lerp(t, from >> 8 & 0xFF, to >> 8 & 0xFF), b = (int) Mth.lerp(t, from & 0xFF, to & 0xFF);
		return r << 16 | g << 8 | b;
	}
}
