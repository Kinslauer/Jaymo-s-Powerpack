package com.jaymospowers.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.regex.Pattern;
import net.minecraft.client.renderer.ShaderManager;
import net.minecraft.server.packs.resources.Resource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * (2026-12-02) A shader that names a variable {@code cast} is renamed as it loads, so 26.3's shader compiler takes it.
 * <p>
 * {@code cast} is a word GLSL keeps for itself, so it can't name a variable. Some graphics drivers let it pass, but 26.3
 * compiles every shader through its own strict compiler, which stops at it. Living Horizons' sun-light pass
 * ({@code livinghorizons:shaders/post/world_light.fsh}, line 341: {@code float cast = 1.0;}) does exactly that: its world
 * light never compiled, and the game tried again every frame, filling the log with ~60 lines a frame until Prism stopped
 * reading it at 100,000 lines (Andy's latest.log: 285 MB, 3 million lines, 52,851 tries in 26 minutes).
 * <p>
 * The source text is changed in memory as the game reads it; Living Horizons' jar (all rights reserved) is not touched.
 * The word can never be valid GLSL, so renaming it (comments included) changes nothing else in any shader.
 */
@Mixin(ShaderManager.class)
abstract class ShaderReservedWordMixin {
	@Unique
	private static final Pattern JAYMOSPOWERS_CAST = Pattern.compile("\\bcast\\b");

	@WrapOperation(method = "loadShader", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/server/packs/resources/Resource;readAllAsString()Ljava/lang/String;"))
	private static String jaymospowers$renameReservedWord(Resource resource, Operation<String> original) {
		String source = original.call(resource);
		return source == null || !source.contains("cast") ? source : JAYMOSPOWERS_CAST.matcher(source).replaceAll("jaymospowersCast");
	}
}
