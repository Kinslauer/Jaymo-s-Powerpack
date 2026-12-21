package com.jaymoskitchen.client.gore.torn;

import java.util.Locale;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import org.jspecify.annotations.Nullable;

/**
 * What a body tears in ({@link TornMesh}): the same kinds as Jaymo's Powers' cut faces ({@code Dismembered.CutKind}, by
 * name). Flesh (in its blood's colour) tears into skin, meat, sinew and a broken bone; a skeleton's bone cracks and
 * splinters, its marrow showing; everything else (stone, metal, slime, magma, snow, wood, spirit, sap) tears the same
 * ragged way all through in what it's made of.
 */
public enum TornKind {
	FLESH(Style.FLESH, 0xFFFFFF, 0xFFFFFF, null),
	ROTTEN(Style.FLESH, 0xA8B87A, 0xD8CF9A, null),
	ENDER(Style.FLESH, 0xB070D8, 0xE0D0F0, null),
	DARK(Style.FLESH, 0x6E5A6E, 0xC8C0C0, null),
	BUG(Style.FLESH, 0xC8D060, 0xE8E0A0, null),
	GOLD(Style.FLESH, 0xF0C860, 0xFFF0B0, null),
	BONE(Style.BONE, 0xFFFFFF, 0xFFFFFF, null),
	WITHER_BONE(Style.BONE, 0x505050, 0x585858, null),
	STONE(Style.SOLID, 0xFFFFFF, 0xFFFFFF, TornTile.STONE),
	OBSIDIAN(Style.SOLID, 0xFFFFFF, 0xFFFFFF, TornTile.OBSIDIAN),
	IRON(Style.SOLID, 0xFFFFFF, 0xFFFFFF, TornTile.IRON),
	COPPER(Style.SOLID, 0xFFFFFF, 0xFFFFFF, TornTile.COPPER),
	GOO(Style.SOLID, 0xFFFFFF, 0xFFFFFF, TornTile.GOO),
	MAGMA(Style.SOLID, 0xFFFFFF, 0xFFFFFF, TornTile.MAGMA),
	SNOW(Style.SOLID, 0xFFFFFF, 0xFFFFFF, TornTile.SNOW),
	WOOD(Style.SOLID, 0xFFFFFF, 0xFFFFFF, TornTile.WOOD),
	SPIRIT(Style.SOLID, 0xFFFFFF, 0xFFFFFF, TornTile.SPIRIT),
	SAP(Style.SOLID, 0xFFFFFF, 0xFFFFFF, TornTile.SAP);

	/** How a kind tears: meat round a bone, bone through and through, or one material all through. */
	public enum Style {
		FLESH, BONE, SOLID
	}

	final Style style;
	/** The meat's tint and the bone's (RGB, multiplied into the sheet's own colours). */
	final int fleshTint, boneTint;
	/** What a solid kind is made of (null for flesh and bone). */
	final @Nullable TornTile solid;

	TornKind(Style style, int fleshTint, int boneTint, @Nullable TornTile solid) {
		this.style = style;
		this.fleshTint = fleshTint;
		this.boneTint = boneTint;
		this.solid = solid;
	}

	public Style style() {
		return this.style;
	}

	/** The kind of that name (a Powers cut face's), or flesh. */
	public static TornKind named(@Nullable String name) {
		if (name != null) {
			try {
				return valueOf(name.toUpperCase(Locale.ROOT));
			} catch (IllegalArgumentException e) {
				// a kind this Kitchen doesn't know: flesh
			}
		}
		return FLESH;
	}

	/**
	 * What {@code body} tears in, as the Kitchen sees it alone (Vanilla+; with Jaymo's Powers its own reading replaces
	 * this): bones, golems, slimes, magma, snow, wood (an armour stand too) and spirits by their kind, the undead's rot, an enderman's, the rest flesh.
	 */
	public static TornKind of(@Nullable Entity body) {
		if (body == null) {
			return FLESH;
		}
		EntityType<?> type = body.getType();
		if (type == EntityTypes.WITHER_SKELETON || type == EntityTypes.WITHER) {
			return WITHER_BONE;
		}
		if (type.builtInRegistryHolder().is(EntityTypeTags.SKELETONS)) {
			return BONE;
		}
		if (type == EntityTypes.IRON_GOLEM) {
			return IRON;
		}
		if (type == EntityTypes.SNOW_GOLEM) {
			return SNOW;
		}
		if (type == EntityTypes.SLIME) {
			return GOO;
		}
		if (type == EntityTypes.MAGMA_CUBE || type == EntityTypes.BLAZE) {
			return MAGMA;
		}
		// an armour stand is wood: it splinters (pw.core.ArmourStands)
		if (type == EntityTypes.CREAKING || type == EntityTypes.ARMOR_STAND) {
			return WOOD;
		}
		if (type == EntityTypes.VEX || type == EntityTypes.ALLAY || type == EntityTypes.BREEZE) {
			return SPIRIT;
		}
		if (type == EntityTypes.ENDERMAN || type == EntityTypes.ENDERMITE) {
			return ENDER;
		}
		String path = BuiltInRegistries.ENTITY_TYPE.getKey(type).getPath();
		if (path.contains("copper_golem")) {
			return COPPER;
		}
		if (path.contains("golem") || path.contains("stone")) {
			return STONE;
		}
		if (type.builtInRegistryHolder().is(EntityTypeTags.UNDEAD)) {
			return ROTTEN;
		}
		return FLESH;
	}
}
