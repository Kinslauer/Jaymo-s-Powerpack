package com.jaymospowers.test.nanite.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import java.nio.file.Path;
import net.fabricmc.fabric.impl.client.gametest.screenshot.TestScreenshotCommonOptionsImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Test-only: Fabric's test pictures never give back the picture's memory once it's saved (about 3.7 MB each, outside
 * Java's own memory), so a long run of them runs the test game out of memory. Our tests only save pictures (they never
 * compare them with others), so each picture can go as soon as it's written.
 */
@Mixin(targets = "net.fabricmc.fabric.impl.client.gametest.context.ClientGameTestContextImpl")
public abstract class ScreenshotMemoryMixin {
	@Inject(method = "saveScreenshot", at = @At("RETURN"))
	private static void nanotechTest$free(final NativeImage image, final String name, final TestScreenshotCommonOptionsImpl<?> options,
		final CallbackInfoReturnable<Path> cir) {
		image.close();
	}
}
