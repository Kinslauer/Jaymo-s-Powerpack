package com.jaymoskingdoms.mixin.paintings;

import com.jaymoskingdoms.ImmersiveArt;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.conczin.immersive_paintings.entity.ImmersivePaintingEntity;
import net.conczin.immersive_paintings.network.payload.c2s.PaintingEditPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Choosing the picture in Immersive Paintings' screen (GPL-3.0-only, by Conczin), on the server: a canvas off our easel
 * takes only its painter's own upload, only while blank, and then is set for good; graffiti on a realm's wall is
 * vandalism ({@link ImmersiveArt#mayChoose}, {@link ImmersiveArt#chosen}).
 */
@Mixin(PaintingEditPayload.class)
public abstract class PaintingEditPayloadMixin {
	@WrapOperation(method = "lambda$handle$1", at = @At(value = "INVOKE",
		target = "Lnet/conczin/immersive_paintings/entity/ImmersivePaintingEntity;setMotive(Lnet/minecraft/resources/Identifier;)V"))
	private static void jaymoskingdoms$choose(ImmersivePaintingEntity painting, Identifier motive, Operation<Void> original, Player player) {
		if (!ImmersiveArt.mayChoose(player, painting, motive)) {
			return;
		}
		original.call(painting, motive);
		ImmersiveArt.chosen(player, painting, motive);
	}
}
