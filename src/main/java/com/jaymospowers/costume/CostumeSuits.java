package com.jaymospowers.costume;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;

/**
 * The ready-made suits the designer offers (Andy, 2026-12-29: "keep them all as costume options in the tailor table"): a
 * whole design each, its cut, mask, cape and three dyes. Picking one only fills in the designer, so any part of it can still
 * be changed, and it is sewn, paid for and checked like any other design. Drawn in {@code tools/costume_gen/slingers.py}.
 */
public final class CostumeSuits {
	/** One suit: {@code key} names it in the lang file ({@code costume.jaymospowers.ready.<key>}). */
	public record Suit(String key, CostumeDesign design) {
		public Component title() {
			return Component.translatable("costume.jaymospowers.ready." + this.key);
		}

		/** The suit as a design to go on with, called by its own name when {@code now} hasn't been given one. */
		public CostumeDesign onto(CostumeDesign now, String title) {
			boolean named = !now.name().isEmpty() && ALL.stream().noneMatch(s -> s.title().getString().equals(now.name()));
			return this.design.withName(named ? now.name() : title);
		}
	}

	public static final List<Suit> ALL = List.of(
		suit(CostumeDesign.Cut.TURNCOAT, CostumeDesign.Mask.LINED_MASK, DyeColor.BLACK, DyeColor.GRAY, DyeColor.YELLOW, CostumeDesign.Cape.NONE),
		suit(CostumeDesign.Cut.NIGHTWORK, CostumeDesign.Mask.NIGHT_MASK, DyeColor.GRAY, DyeColor.BLACK, DyeColor.BLACK, CostumeDesign.Cape.NONE),
		suit(CostumeDesign.Cut.MANTLED, CostumeDesign.Mask.WIDE_EYED_MASK, DyeColor.RED, DyeColor.BLACK, DyeColor.LIGHT_GRAY, CostumeDesign.Cape.NONE),
		suit(CostumeDesign.Cut.ROAD_JACKET, CostumeDesign.Mask.WIDE_EYED_MASK, DyeColor.RED, DyeColor.BLACK, DyeColor.BLACK, CostumeDesign.Cape.NONE),
		suit(CostumeDesign.Cut.COURT_DOUBLET, CostumeDesign.Mask.SPECTACLED_MASK, DyeColor.BLUE, DyeColor.BROWN, DyeColor.BLACK, CostumeDesign.Cape.NONE),
		suit(CostumeDesign.Cut.SCRAP_ARM, CostumeDesign.Mask.PATCHED_MASK, DyeColor.RED, DyeColor.BLUE, DyeColor.YELLOW, CostumeDesign.Cape.NONE),
		suit(CostumeDesign.Cut.RIBBED, CostumeDesign.Mask.WIDE_EYED_MASK, DyeColor.GRAY, DyeColor.RED, DyeColor.RED, CostumeDesign.Cape.NONE),
		suit(CostumeDesign.Cut.PALE_VIGIL, CostumeDesign.Mask.VIGIL_HOOD, DyeColor.WHITE, DyeColor.RED, DyeColor.BLACK, CostumeDesign.Cape.LONG),
		suit(CostumeDesign.Cut.JUMP_RIG, CostumeDesign.Mask.FRAMED_MASK, DyeColor.RED, DyeColor.BLUE, DyeColor.GREEN, CostumeDesign.Cape.NONE),
		suit(CostumeDesign.Cut.EMBERLINE, CostumeDesign.Mask.WIDE_EYED_MASK, DyeColor.RED, DyeColor.BLACK, DyeColor.LIGHT_GRAY, CostumeDesign.Cape.NONE),
		suit(CostumeDesign.Cut.TORN_VEST, CostumeDesign.Mask.WIDE_EYED_MASK, DyeColor.RED, DyeColor.LIGHT_BLUE, DyeColor.RED, CostumeDesign.Cape.NONE),
		suit(CostumeDesign.Cut.GILT_BANDED, CostumeDesign.Mask.WIDE_EYED_MASK, DyeColor.RED, DyeColor.BLACK, DyeColor.YELLOW, CostumeDesign.Cape.NONE),
		// the slinger's first suit: the Web set's own pieces, so only for someone who has that power
		new Suit("slinger", design(CostumeDesign.Cut.WEBBED, CostumeDesign.Mask.WEB_MASK, DyeColor.YELLOW, DyeColor.GRAY, DyeColor.GRAY,
			CostumeDesign.Cape.NONE)));

	private CostumeSuits() {
	}

	private static Suit suit(CostumeDesign.Cut cut, CostumeDesign.Mask mask, DyeColor primary, DyeColor secondary, DyeColor trim, CostumeDesign.Cape cape) {
		return new Suit(cut.getSerializedName(), design(cut, mask, primary, secondary, trim, cape));
	}

	private static CostumeDesign design(CostumeDesign.Cut cut, CostumeDesign.Mask mask, DyeColor primary, DyeColor secondary, DyeColor trim,
		CostumeDesign.Cape cape) {
		return CostumeDesign.DEFAULT.withCut(cut).withMask(mask).withCape(cape).withPrimary(primary).withSecondary(secondary)
			.withKit(CostumeKit.NONE.withTrim(trim == secondary ? null : trim));
	}

	/** Whether {@code mask} was made for one of these suits (and isn't a power's own). */
	public static boolean owns(CostumeDesign.Mask mask) {
		return mask.power == null && ALL.stream().anyMatch(s -> s.design().mask() == mask);
	}

	/** The suits {@code player} may have sewn. */
	public static List<Suit> open(Player player) {
		return ALL.stream().filter(s -> CostumeSets.allowed(player, s.design())).toList();
	}
}
