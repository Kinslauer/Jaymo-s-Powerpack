package com.jaymospowers.tinkering.smithing;

import com.jaymospowers.tinkering.PartType;
import com.jaymospowers.tinkering.TinkerMaterial;
import com.jaymospowers.tinkering.WeaponPartItem;
import com.jaymospowers.tinkering.WeaponParts;
import com.jaymostinkering.api.TinkerEvents;
import java.util.Set;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import slimeknights.tconstruct.library.materials.MaterialVariantId;
import slimeknights.tconstruct.library.tools.part.IMaterialItem;

/**
 * (Smithing) What the casting table may still do. The longest blades are hammer-only: no cast is made from them and
 * nothing pours into their casts. Every other head can still be cast: a cast head comes out Well Forged; a cast copied
 * from a graded head remembers its grade and pours heads one grade lower. Tinkers' casting asks
 * here ({@link TinkerEvents}).
 */
public final class CastRules {
	/** Weapon heads ({@link WeaponParts.Kind#part()}) too long to cast. */
	public static final Set<String> HAMMER_ONLY_WEAPONS = Set.of("claymore_blade", "broadsword_blade", "longsword_blade", "katana_blade",
		"ninjato_blade", "war_scythe_blade", "glaive_blade", "halberd_head");
	/** Tool heads too long to cast (in metal; stone ones are shaped at the Part Builder). */
	public static final Set<PartType> HAMMER_ONLY_PARTS = Set.of(PartType.BROAD_BLADE, PartType.LARGE_PLATE);
	/** The grade a head poured from a plain cast has. */
	public static final Grade CAST_GRADE = Grade.WELL;

	private CastRules() {
	}

	static void register() {
		TinkerEvents.MAY_CAST.register(CastRules::mayCast);
		TinkerEvents.CAST_MADE.register((level, pos, recipe, cast, made) -> made(cast, made));
	}

	/** Whether a weapon head of this kind is hammer-only. */
	public static boolean hammerOnly(WeaponParts.@Nullable Kind kind) {
		return kind != null && HAMMER_ONLY_WEAPONS.contains(kind.part());
	}

	/** Whether this is a metal head that can only be hammered. */
	public static boolean hammerOnly(ItemStack stack) {
		if (stack.getItem() instanceof WeaponPartItem weapon) {
			return hammerOnly(weapon.kind) && WeaponPartItem.metal(stack) != WeaponParts.Metal.STONE;
		}
		PartType part = PartType.of(stack);
		TinkerMaterial material = part == null ? null : PartType.material(stack);
		return material != null && HAMMER_ONLY_PARTS.contains(part) && material.metal();
	}

	/** Whether {@code stack} is a head, which has a grade. */
	static boolean head(ItemStack stack) {
		PartType part = PartType.of(stack);
		return stack.getItem() instanceof WeaponPartItem || part != null && part.head();
	}

	/** (Tinkers' casting) Whether {@code part} may be poured of {@code material}. */
	private static boolean mayCast(IMaterialItem part, MaterialVariantId material) {
		PartType type = PartType.of(part.asItem());
		TinkerMaterial metal = type == null || !HAMMER_ONLY_PARTS.contains(type) ? null : TinkerMaterial.of(material);
		return metal == null || !metal.metal();
	}

	/**
	 * What came off the casting table: a head poured in a cast takes its grade, a new cast remembers the grade of the head it was
	 * made from.
	 */
	private static ItemStack made(ItemStack cast, ItemStack made) {
		if (head(cast)) {
			Grade grade = Grades.of(cast);
			if (grade != null && !head(made)) {
				made.set(Finishing.CAST_GRADE, grade.id);
			}
		} else if (head(made)) {
			Grade remembered = Grade.byId(cast.get(Finishing.CAST_GRADE));
			Grades.set(made, remembered == null ? CAST_GRADE : remembered.lower());
		}
		return made;
	}
}
