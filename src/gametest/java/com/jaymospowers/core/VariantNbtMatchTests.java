package com.jaymospowers.core;

import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.advancements.predicates.NbtPredicate;
import net.minecraft.advancements.predicates.entity.EntityNbtPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;

/**
 * The variant-only NBT check ({@link VariantNbtMatch}) gives the same answer as saving the whole animal and comparing,
 * for every one of the six animals, through both ways a predicate asks (an entity predicate's {@code nbt} field and its
 * {@code "minecraft:nbt"} sub-predicate), and leaves every other check to the full save.
 */
public final class VariantNbtMatchTests {
	private record Kind(EntityType<? extends Mob> type, DataComponentType<? extends Holder<?>> variant) {
	}

	private static final List<Kind> KINDS = List.of(
		new Kind(EntityTypes.CAT, DataComponents.CAT_VARIANT),
		new Kind(EntityTypes.CHICKEN, DataComponents.CHICKEN_VARIANT),
		new Kind(EntityTypes.COW, DataComponents.COW_VARIANT),
		new Kind(EntityTypes.FROG, DataComponents.FROG_VARIANT),
		new Kind(EntityTypes.PIG, DataComponents.PIG_VARIANT),
		new Kind(EntityTypes.WOLF, DataComponents.WOLF_VARIANT));

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static CompoundTag variant(final String id) {
		final CompoundTag tag = new CompoundTag();
		tag.put("variant", StringTag.valueOf(id));
		return tag;
	}

	/** The vanilla answer: the whole entity saved, then compared. */
	private static boolean saved(final CompoundTag tag, final Entity entity) {
		return NbtUtils.compareNbt(tag, NbtPredicate.getEntityTagToCompare(entity), true);
	}

	private static void same(final GameTestHelper helper, final CompoundTag tag, final Entity entity, final Boolean expected) {
		final boolean full = saved(tag, entity);
		final boolean viaField = new NbtPredicate(tag).matches(entity);
		final boolean viaSub = new EntityNbtPredicate(new NbtPredicate(tag)).matches(entity, helper.getLevel(), entity.position());
		check(helper, expected == null || full == expected, "the full save of %s against %s should be %s", entity.getType(), tag, expected);
		check(helper, viaField == full, "%s against %s: nbt field %s, full save %s", entity.getType(), tag, viaField, full);
		check(helper, viaSub == full, "%s against %s: nbt sub-predicate %s, full save %s", entity.getType(), tag, viaSub, full);
	}

	@GameTest
	public void variantOnlyChecksMatchAFullSave(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(x, 0, z, Blocks.STONE);
			}
		}
		int x = 1;
		for (final Kind kind : KINDS) {
			final Mob mob = helper.spawnWithNoFreeWill(kind.type(), new BlockPos(x, 1, 1));
			x++;
			final Holder<?> holder = mob.get(kind.variant());
			check(helper, holder != null && holder.unwrapKey().isPresent(), "%s should have a registered variant", kind.type());
			final String own = holder.unwrapKey().get().identifier().toString();
			check(helper, VariantNbtMatch.matches(variant(own), mob) != null, "%s's variant check should be answered directly", kind.type());
			same(helper, variant(own), mob, true);
			same(helper, variant("stellarity:end"), mob, false);
			same(helper, variant("minecraft:not_a_variant"), mob, false);
			// more than the variant asked: left to the full save
			final CompoundTag more = variant(own);
			more.putBoolean("PersistenceRequired", mob.isPersistenceRequired());
			check(helper, VariantNbtMatch.matches(more, mob) == null, "a check of more than the variant is left to the full save");
			same(helper, more, mob, null);
		}
		// another animal with a "variant" isn't answered (its own save decides)
		final Mob axolotl = helper.spawnWithNoFreeWill(EntityTypes.AXOLOTL, new BlockPos(1, 1, 3));
		check(helper, VariantNbtMatch.matches(variant("lucy"), axolotl) == null, "an axolotl is left to the full save");
		helper.succeed();
	}
}
