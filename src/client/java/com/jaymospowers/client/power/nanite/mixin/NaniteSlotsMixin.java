package com.jaymospowers.client.power.nanite.mixin;

import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.form.SuitRules;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ArmorSlot;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Suited up, the armor slots you've left empty show the nanite piece the suit built there (instead of
 * the faint outline of an empty slot). It's a picture, not an item: nothing to drop, store or duplicate,
 * and putting real armor in the slot works the same as always.
 */
@Mixin(ArmorSlot.class)
public abstract class NaniteSlotsMixin {
	@Shadow
	@Final
	private LivingEntity owner;

	@Shadow
	@Final
	private EquipmentSlot slot;

	@Inject(method = "getNoItemIcon", at = @At("HEAD"), cancellable = true)
	private void nanotech$naniteIcon(final CallbackInfoReturnable<@Nullable Identifier> cir) {
		if (!(this.owner instanceof Player player)) {
			return;
		}
		final NanoState state = NanoAttachments.get(player);
		if (!state.suited() || !state.feature(NanoFeatures.SUIT) || (SuitRules.built(player) & SuitRules.bit(this.slot)) == 0) {
			return;
		}
		final String piece = switch (this.slot) {
			case HEAD -> "nanite_helmet";
			case CHEST -> "nanite_chestplate";
			case LEGS -> "nanite_leggings";
			case FEET -> "nanite_boots";
			default -> null;
		};
		if (piece != null) {
			cir.setReturnValue(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "container/slot/" + piece));
		}
	}
}
