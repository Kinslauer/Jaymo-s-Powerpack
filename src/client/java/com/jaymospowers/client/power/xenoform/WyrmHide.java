package com.jaymospowers.client.power.xenoform;

import com.jaymospowers.JaymosPowers;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ReloadableTexture;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;

/**
 * The Xenoform Wyrm's and the Elder Wyrm's hide: the game's own ender dragon texture (looked up, never copied into the mod, so a
 * resource pack's dragon is theirs too), with a few plain patches put where the dragon's old wings were painted, which
 * {@link EnderBody} leaves off: the chest mark's green, horn, and spine.
 */
final class WyrmHide extends ReloadableTexture {
	static final Identifier DRAGON = Identifier.withDefaultNamespace("textures/entity/enderdragon/dragon.png");
	/** The dragon's glowing eyes, on the same layout. */
	static final Identifier EYES = Identifier.withDefaultNamespace("textures/entity/enderdragon/dragon_eyes.png");
	static final Identifier ID = JaymosPowers.id("textures/entity/xenoform_wyrm_hide");
	/** The layout's size (texels), a patch's, and where each patch is (u, v). */
	static final int SIZE = 256, PATCH = 32;
	static final int[] MARK = {0, 96}, HORN = {32, 96}, SPINE = {64, 96};
	private static final int HORN_COLOUR = 0xCEC0A6, SPINE_COLOUR = 0x7E708E;
	/** How dark the specks on horn and spine are. */
	private static final float SPECK = 0.84F;

	/** The same hide lifted out of the dark, for when it's drawn as light (the dial's hologram, the glow as a change ends): black adds none. */
	static final Identifier LIT = JaymosPowers.id("textures/entity/xenoform_wyrm_hide_lit");
	private static final int LEAST = 70, LIFT = 3;

	private static boolean there;

	private WyrmHide(Identifier id) {
		super(id);
	}

	/** The hide, put in with the game's textures (and its lit twin) the first time it's asked for. */
	static Identifier get() {
		if (!there) {
			there = true;
			Minecraft.getInstance().getTextureManager().registerAndLoad(ID, new WyrmHide(ID));
			Minecraft.getInstance().getTextureManager().registerAndLoad(LIT, new WyrmHide(LIT));
		}
		return ID;
	}

	@Override
	public TextureContents loadContents(ResourceManager manager) throws IOException {
		TextureContents dragon = TextureContents.load(manager, DRAGON);
		patch(dragon.image());
		if (this.resourceId().equals(LIT)) {
			lift(dragon.image());
		}
		return dragon;
	}

	private static void lift(NativeImage image) {
		for (int y = 0; y < image.getHeight(); y++) {
			for (int x = 0; x < image.getWidth(); x++) {
				int argb = image.getPixel(x, y);
				int r = Math.min(255, LEAST + LIFT * (argb >> 16 & 0xFF)), g = Math.min(255, LEAST + LIFT * (argb >> 8 & 0xFF)), b = Math.min(255, LEAST + LIFT * (argb & 0xFF));
				image.setPixel(x, y, argb & 0xFF000000 | r << 16 | g << 8 | b);
			}
		}
	}

	/** The patches, put on the dragon's own painting (at whatever size a resource pack has it). */
	static NativeImage patch(NativeImage dragon) {
		patch(dragon, MARK, XenoLooks.GREEN, false);
		patch(dragon, HORN, HORN_COLOUR, true);
		patch(dragon, SPINE, SPINE_COLOUR, true);
		return dragon;
	}

	private static void patch(NativeImage image, int[] at, int colour, boolean specks) {
		int grain = Math.max(1, image.getWidth() / SIZE);
		int dark = XenoLooks.mix(0, colour, SPECK);
		for (int y = at[1] * grain; y < Math.min(image.getHeight(), (at[1] + PATCH) * grain); y++) {
			for (int x = at[0] * grain; x < Math.min(image.getWidth(), (at[0] + PATCH) * grain); x++) {
				int spot = (x / grain) * 7 + (y / grain) * 11 + (x / grain) * (y / grain) * 3;
				image.setPixel(x, y, 0xFF000000 | (specks && spot % 13 < 2 ? dark : colour));
			}
		}
	}
}
