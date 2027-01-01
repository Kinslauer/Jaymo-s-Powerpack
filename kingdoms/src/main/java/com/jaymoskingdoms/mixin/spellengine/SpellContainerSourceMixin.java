package com.jaymoskingdoms.mixin.spellengine;

import com.jaymoskingdoms.player.skills.ArcherSkills;
import com.jaymoskingdoms.player.skills.BruteSkills;
import com.jaymoskingdoms.player.skills.ForceSkills;
import com.jaymoskingdoms.forms.FormSkills;
import com.jaymoskingdoms.forms.Forms;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.spell_engine.api.spell.Spell;
import net.spell_engine.api.spell.container.SpellContainer;
import net.spell_engine.internals.container.SpellContainerSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * (0.7.550) Weapon Forms on Spell Engine's skill bar ({@link FormSkills}). Spell Engine only fills the bar when the held
 * item carries a spell container that resolves spells, and only with the spells that container takes.
 * <ul>
 * <li>A form weapon with no such container (a vanilla sword, a spear, a claw; a bare hand while locked on), held by
 * someone who knows a form for it, is given one that takes only {@code #jaymoskingdoms:weapon_forms}: their RPG Series class skills still need their own
 * weapons.</li>
 * <li>Any resolving container takes the form spells too, so a Rogues dagger shows its class skills and its forms; the
 * forms source only ever offers forms that fit the hand.</li>
 * </ul>
 * (0.7.625) The same for Powers' takedowns on a bare hand (in Time Flow, or locked on).
 * <p>
 * The lightning tome in the main hand takes the storm spells its holder has learned ({@code #jaymoskingdoms:lightning_tome}:
 * Chain Lightning, the Nova, the Strike, the Thunderstorm, the Elemental), so they sit on the skill bar with the tome as with a
 * staff. The tome's own clicks stay its own. Checked before the forms, which a tome doesn't have.
 * The same for a Monk's Way of Force skills ({@link ForceSkills}) with the fists free or in knuckles, and a Brute's skills
 * ({@link BruteSkills}) with a form weapon (an axe) in hand: both are in {@code #jaymoskingdoms:weapon_forms} too, or the
 * container would turn them away. A grave knight's skills ({@link com.jaymoskingdoms.player.skills.GraveSkills}) the same, with a sword or an axe.
 * A Ranger's archer skills ({@link ArcherSkills}) with a bow or crossbow in hand: Spell Engine gives every bow and crossbow its
 * ranged fallback (an ARCHERY container, which resolves; {@code WeaponCompatibility}, on unless its fallback config is turned
 * off), and that takes them as it takes the forms; a bow with no container (the fallback off) is given the forms' container,
 * and they are in the tag too.
 * Runs on both sides, as Spell Engine does.
 */
@Mixin(value = SpellContainerSource.class, remap = false)
abstract class SpellContainerSourceMixin {
	/** The storm spells the lightning tome takes. */
	private static final String LIGHTNING_TOME = "jaymoskingdoms:lightning_tome";

	@ModifyExpressionValue(method = "update", at = @At(value = "INVOKE",
		target = "Lnet/spell_engine/api/spell/container/SpellContainerHelper;containerFromItemStack(Lnet/minecraft/world/item/ItemStack;)Lnet/spell_engine/api/spell/container/SpellContainer;"))
	private static SpellContainer jaymoskingdoms$formWeapon(SpellContainer held, @Local(argsOnly = true) Player player) {
		if (player != null && com.jaymoskingdoms.forms.Forms.barOff(player)) {
			// the chain axe without a lock: not even its own weapon skill, which would take right click from the throw
			return null;
		}
		if (player != null && held != null && com.jaymoskingdoms.player.gear.GearDemands.shortNow(player)) {
			// (weapon requirements) short of what the weapon asks: not its weapon art (the class's skills stay)
			held = null;
		}
		if (player != null && (held == null || !held.isResolver()) && player.getMainHandItem().is(com.jaymoskingdoms.Tomes.TOMES.get("lightning"))) {
			return new SpellContainer(SpellContainer.ContentType.TAG, LIGHTNING_TOME, "", "", 0, List.of(), 0);
		}
		if (player == null || held != null && held.isResolver() || FormSkills.spells(player).isEmpty() && ForceSkills.spells(player).isEmpty()
			&& !(Forms.formWeapon(player.getMainHandItem()) && (!BruteSkills.spells(player).isEmpty()
				// rpg-classes-6: a grave knight's skills with a sword or an axe
				|| !com.jaymoskingdoms.player.skills.GraveSkills.spells(player).isEmpty()))
			// RPG classes patch 5: a Ranger's archer skills with a bow in hand
			&& ArcherSkills.spells(player).isEmpty()) {
			return held;
		}
		return new SpellContainer(SpellContainer.ContentType.TAG, FormSkills.TAG, "", "", 0, List.of(), 0);
	}

	@Inject(method = "spellMatchesContentType", at = @At("HEAD"), cancellable = true)
	private static void jaymoskingdoms$formsFitAny(Holder<Spell> spell, SpellContainer.ContentType type, TagKey<Spell> tag,
		CallbackInfoReturnable<Boolean> cir) {
		net.minecraft.resources.Identifier id = spell.unwrapKey().map(key -> key.identifier()).orElse(null);
		if (type != SpellContainer.ContentType.NONE && (FormSkills.ours(id) || ArcherSkills.ours(id))) {
			cir.setReturnValue(true);
		}
	}
}
