package com.jaymospowers.client.power.web.model;

import com.jaymospowers.power.web.WebSymbioteStrain;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.InputStream;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.ARGB;
import org.jspecify.annotations.Nullable;

/**
 * The colour a ported mutation's tendrils take. Andy (2026-12-07): "i also need the tendrils to adopt whatever color the
 * strain is" (a red-strain villager in the teal Cyanide form lashed with plain red tendrils). The strain's own forms
 * (SymbioteModelSpec#defaultFor: Predator, Guardian, Ravok, Praetyr) are already the strain's colour, so their tendrils
 * stay as they are; any other mutation's tendrils are drawn from the pale strain's texture tinted with the average colour
 * of the mutation's own skin (read once from its texture, kept).
 */
public final class SymbioteFormTint {
	/** Pixels at least this opaque count toward the average. */
	private static final int SOLID_ALPHA = 128;
	private static final Map<SymbioteModelSpec, Integer> TINTS = new EnumMap<>(SymbioteModelSpec.class);

	private SymbioteFormTint() {
	}

	/** The ARGB tint for tendrils on a host wearing {@code form} of {@code strain}; 0 when they keep the strain's own look. */
	public static int of(@Nullable SymbioteModelSpec form, WebSymbioteStrain strain) {
		if (form == null || form == SymbioteModelSpec.defaultFor(strain, false) || form == SymbioteModelSpec.defaultFor(strain, true)) {
			return 0;
		}
		return TINTS.computeIfAbsent(form, SymbioteFormTint::average);
	}

	/** The average colour of {@code form}'s skin (opaque pixels only), opaque; 0 if it can't be read. */
	private static int average(SymbioteModelSpec form) {
		Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(form.texture);
		if (resource.isEmpty()) {
			return 0;
		}
		try (InputStream in = resource.get().open(); NativeImage image = NativeImage.read(in)) {
			long r = 0L, g = 0L, b = 0L, n = 0L;
			for (int y = 0; y < image.getHeight(); y++) {
				for (int x = 0; x < image.getWidth(); x++) {
					int pixel = image.getPixel(x, y);
					if (ARGB.alpha(pixel) >= SOLID_ALPHA) {
						r += ARGB.red(pixel);
						g += ARGB.green(pixel);
						b += ARGB.blue(pixel);
						n++;
					}
				}
			}
			return n == 0L ? 0 : ARGB.color(255, (int)(r / n), (int)(g / n), (int)(b / n));
		} catch (Exception e) {
			com.jaymospowers.JaymosPowers.LOGGER.warn("Couldn't read symbiote form texture {}", form.texture, e);
			return 0;
		}
	}
}
