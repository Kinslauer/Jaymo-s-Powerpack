package com.jaymoskingdoms.client.mixin.spellengine;

import com.jaymoskingdoms.client.forms.SkillBar;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.List;
import net.minecraft.client.player.LocalPlayer;
import net.spell_engine.client.input.SpellHotbar;
import net.spell_engine.internals.casting.SpellCast;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Spell Engine's bar in the order, and without the skills, the player set on the Skill Bar page ({@link SkillBar}). */
@Mixin(value = SpellHotbar.class, remap = false)
abstract class SpellHotbarMixin {
	@ModifyExpressionValue(method = "update", at = @At(value = "INVOKE",
		target = "Lnet/spell_engine/client/casting/ClientCastController;displayOptions()Ljava/util/List;"))
	private List<SpellCast.Option> jaymoskingdoms$arranged(List<SpellCast.Option> options, @Local(argsOnly = true) LocalPlayer player) {
		return SkillBar.arrange(player, options);
	}
}
