package com.jaymoskingdoms.client.mixin.spellengine;

import com.jaymoskingdoms.client.forms.CombatBar;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.spell_engine.client.input.SpellHotbar;
import net.spell_engine.internals.casting.SpellCaster;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Andy (2026-12-23): "skills should not be accessible outside combat mode, sometimes i switch to my 1 slot item and it throws
 * the whirlwind". Out of Jaymo's Powers' combat mode ({@link CombatBar#shut}) no key casts from the skill bar: not the number
 * keys, not right click (the first skill on right click, Spell Engine's setting, is what threw the big axe's Whirlwind), and
 * not a bar key bound of its own. Every one of Spell Engine's bar keys is read here (its use-key path too), so a press finds
 * nothing to cast, and right click goes on to the item as ever. A cast still going as combat mode ends (a held Whirlwind,
 * say) is called off. Without Powers the bar is never shut.
 */
@Mixin(value = SpellHotbar.class, remap = false)
abstract class SkillBarShutMixin {
	@Inject(method = "handleSlotsInternal", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$shutOutOfCombat(LocalPlayer player, List<SpellHotbar.Slot> slots, Options options, List<KeyMapping> exclude,
		CallbackInfoReturnable<SpellHotbar.Handle> cir) {
		if (!CombatBar.shut()) {
			return;
		}
		if (player instanceof SpellCaster.Client caster && caster.getSpellCastProcess() != null) {
			caster.cancelSpellCast();
		}
		cir.setReturnValue(null);
	}
}
