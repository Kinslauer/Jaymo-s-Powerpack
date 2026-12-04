package com.jaymoskingdoms.client.mixin;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.entity.layers.VillagerProfessionLayer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A plain villager or zombie villager with one of our trades (a cloudwright, a sexton, a cook) has no outfit drawn for it:
 * the risen dead of the blight (BlightSpread), a vanilla zombie villager that picks a trade at random, wore the
 * missing-texture checks (Andy, 2026-12-04: "it looks like a vanilla villager with a hat"). A trade with no outfit of its
 * own is drawn in the outfit of the vanilla trade that works with the same sound (a cloudwright, who works like a
 * shepherd, in the shepherd's), or the nitwit's if none does. MCA's people are drawn by MCA and never come here.
 */
@Mixin(VillagerProfessionLayer.class)
abstract class ProfessionStandInMixin {
	@Shadow
	@Final
	private ResourceManager resourceManager;

	@Shadow
	protected abstract Identifier getIdentifier(String folder, Identifier key);

	/** Per trade (and folder: villager or zombie villager), the outfit it's drawn in when it has none: its stand-in's key. */
	@Unique
	private final Map<ResourceKey<VillagerProfession>, Identifier> jaymoskingdoms$standIns = new HashMap<>();

	@Inject(method = "getIdentifier(Ljava/lang/String;Lnet/minecraft/core/Holder;)Lnet/minecraft/resources/Identifier;", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$standIn(String folder, Holder<?> holder, CallbackInfoReturnable<Identifier> cir) {
		if (!"profession".equals(folder) || !(holder.value() instanceof VillagerProfession profession)) {
			return;
		}
		@SuppressWarnings("unchecked")
		ResourceKey<VillagerProfession> key = (ResourceKey<VillagerProfession>) holder.unwrapKey().orElse(null);
		if (key == null || "minecraft".equals(key.identifier().getNamespace())) {
			return;
		}
		Identifier standIn = this.jaymoskingdoms$standIns.computeIfAbsent(key, k -> {
			Identifier own = this.getIdentifier(folder, k.identifier());
			return this.resourceManager.getResource(own).isPresent() ? k.identifier() : jaymoskingdoms$like(profession);
		});
		if (!standIn.equals(key.identifier())) {
			cir.setReturnValue(this.getIdentifier(folder, standIn));
		}
	}

	/** The vanilla trade that works with {@code profession}'s sound; the nitwit if none does. */
	@Unique
	private static Identifier jaymoskingdoms$like(VillagerProfession profession) {
		if (profession.workSound() != null) {
			for (Map.Entry<ResourceKey<VillagerProfession>, VillagerProfession> e : BuiltInRegistries.VILLAGER_PROFESSION.entrySet()) {
				Identifier id = e.getKey().identifier();
				if ("minecraft".equals(id.getNamespace()) && e.getValue().workSound() == profession.workSound()) {
					return id;
				}
			}
		}
		return VillagerProfession.NITWIT.identifier();
	}
}
