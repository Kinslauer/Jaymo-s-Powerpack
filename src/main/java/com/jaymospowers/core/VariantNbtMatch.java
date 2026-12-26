package com.jaymospowers.core;

import java.util.Map;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import org.jspecify.annotations.Nullable;

/**
 * Answers an entity NBT predicate that asks only for an animal's variant ({@code {variant:"stellarity:end"}}) from the
 * animal's variant itself, instead of saving the whole entity to NBT to read one string back.
 * <p>
 * Stellarity's tick function asks this of every loaded cat, chicken, cow, frog, pig and wolf that isn't one of its End
 * animals, twenty times a second ({@code stellarity:entity/main}, predicate {@code stellarity:entity/end_variant_animals}),
 * and a full save of a mob (with every mod's attached data) is the dearest check there is. On the Deck the datapack
 * functions went from about 1% to 8% of the server's time once Andy was out exploring with more animals loaded, most of
 * it {@code stellarity:main}.
 * <p>
 * Kept exact: those six animals save {@code variant} as their variant's registry id, written by
 * {@code VariantUtils.writeVariant} from the same holder {@code get(DataComponents.X_VARIANT)} returns, and leave it out
 * when the holder has no key; the predicate compares string to string. Only those six vanilla types are answered (a
 * modded subtype has its own type and may save differently), and only a predicate whose whole tag is that one string.
 * Anything else returns null and is checked the vanilla way.
 */
public final class VariantNbtMatch {
	private static final Map<EntityType<?>, DataComponentType<? extends Holder<?>>> VARIANTS = Map.of(
		EntityTypes.CAT, DataComponents.CAT_VARIANT,
		EntityTypes.CHICKEN, DataComponents.CHICKEN_VARIANT,
		EntityTypes.COW, DataComponents.COW_VARIANT,
		EntityTypes.FROG, DataComponents.FROG_VARIANT,
		EntityTypes.PIG, DataComponents.PIG_VARIANT,
		EntityTypes.WOLF, DataComponents.WOLF_VARIANT);

	private VariantNbtMatch() {
	}

	/** Whether {@code entity}'s saved data would match {@code tag}, or null if this can't tell without saving it. */
	public static @Nullable Boolean matches(CompoundTag tag, @Nullable Entity entity) {
		if (entity == null || tag.size() != 1 || !(tag.get("variant") instanceof StringTag(String wanted))) {
			return null;
		}
		DataComponentType<? extends Holder<?>> component = VARIANTS.get(entity.getType());
		if (component == null) {
			return null;
		}
		Holder<?> variant = entity.get(component);
		if (variant == null) {
			return null;
		}
		Optional<? extends ResourceKey<?>> key = variant.unwrapKey();
		return key.isPresent() && key.get().identifier().toString().equals(wanted);
	}
}
