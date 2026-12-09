package com.jaymospowers.mixin;

import com.jaymospowers.JaymosPowers;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * The tinkered knife was folded into the tinkered dagger (the same blade and handle; the dagger now carries its head
 * metal's mark and cuts on Kitchen's board). The 26.3 registries have no rename table, so a knife read from a save is
 * looked up as a dagger: its materials and stats come along in its components.
 */
@Mixin(MappedRegistry.class)
abstract class OldTinkerKnifeMixin<T> {
	@ModifyVariable(method = "get(Lnet/minecraft/resources/Identifier;)Ljava/util/Optional;", at = @At("HEAD"), argsOnly = true)
	private Identifier jaymospowers$oldKnifeGet(Identifier id) {
		return jaymospowers$rename(id);
	}

	@ModifyVariable(method = "getValue(Lnet/minecraft/resources/Identifier;)Ljava/lang/Object;", at = @At("HEAD"), argsOnly = true)
	private Identifier jaymospowers$oldKnifeValue(Identifier id) {
		return jaymospowers$rename(id);
	}

	private Identifier jaymospowers$rename(Identifier id) {
		if (id != null && id.getNamespace().equals(JaymosPowers.MOD_ID) && id.getPath().equals("tinker_knife")
			&& ((MappedRegistry<?>) (Object) this).key() == Registries.ITEM) {
			return JaymosPowers.id("tinker_dagger");
		}
		return id;
	}
}
