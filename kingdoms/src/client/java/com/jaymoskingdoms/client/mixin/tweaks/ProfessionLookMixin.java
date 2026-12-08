package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.ProfessionLooks;
import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.renderer.entity.layers.VillagerProfessionLayer;
import net.minecraft.client.resources.metadata.animation.VillagerMetadataSection;
import net.minecraft.core.Holder;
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
 * A villager or zombie villager whose job has no clothes drawn for the game's model wears the nearest of the game's
 * own ({@link ProfessionLooks}), clothes and hat both, instead of the missing texture.
 */
@Mixin(VillagerProfessionLayer.class)
abstract class ProfessionLookMixin {
	@Shadow
	@Final
	private ResourceManager resourceManager;
	@Shadow
	@Final
	private String path;

	/** Each job's stand-in on this layer's model (empty: it has its own), looked up once (the layer is remade on a reload). */
	@Unique
	private final Map<ResourceKey<?>, Optional<Holder<VillagerProfession>>> jaymoskingdoms$standIns = new HashMap<>();

	@Shadow
	private Identifier getIdentifier(String kind, Identifier id) {
		throw new AssertionError();
	}

	@Shadow
	public abstract <K> VillagerMetadataSection.Hat getHatData(Object2ObjectMap<ResourceKey<K>, VillagerMetadataSection.Hat> cache, String kind,
		Holder<K> holder);

	@Inject(method = "getIdentifier(Ljava/lang/String;Lnet/minecraft/core/Holder;)Lnet/minecraft/resources/Identifier;", at = @At("HEAD"),
		cancellable = true)
	private void jaymoskingdoms$standInClothes(String kind, Holder<?> holder, CallbackInfoReturnable<Identifier> cir) {
		Holder<VillagerProfession> standIn = jaymoskingdoms$standIn(kind, holder);
		if (standIn != null) {
			standIn.unwrapKey().ifPresent(key -> cir.setReturnValue(getIdentifier(kind, key.identifier())));
		}
	}

	@Inject(method = "getHatData", at = @At("HEAD"), cancellable = true)
	@SuppressWarnings({"unchecked", "rawtypes"})
	private void jaymoskingdoms$standInHat(Object2ObjectMap cache, String kind, Holder holder, CallbackInfoReturnable<VillagerMetadataSection.Hat> cir) {
		Holder<VillagerProfession> standIn = jaymoskingdoms$standIn(kind, holder);
		if (standIn != null) {
			cir.setReturnValue(getHatData(cache, kind, standIn));
		}
	}

	@Unique
	private Holder<VillagerProfession> jaymoskingdoms$standIn(String kind, Holder<?> holder) {
		if (!"profession".equals(kind)) {
			return null;
		}
		Optional<? extends ResourceKey<?>> key = holder.unwrapKey();
		if (key.isEmpty()) {
			return null;
		}
		return jaymoskingdoms$standIns.computeIfAbsent(key.get(),
			k -> Optional.ofNullable(ProfessionLooks.standIn(resourceManager, path, kind, holder))).orElse(null);
	}
}
