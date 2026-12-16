package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Harness;
import com.jaymoskingdoms.HeraldryArmour;
import java.util.List;
import java.util.Set;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.item.ItemStack;

/**
 * Whether something drawn on a head covers the hair and whatever else grows from the head: a helmet or anything else in
 * the head slot (an archer's hood lowered onto the back isn't, its cloak layer takes it off the head), a hood, hat or coif
 * of the harness ({@link HeraldryLayer}), or a costume's mask or hood (Jaymo's Powers, {@link PowersCover#head}). Andy
 * (2026-12-04), of a villager in a harness hood: "this MCA head clips through the hood". Immersive Hair Growth's 3D hair
 * stands up to two pixels off the head and its fringe hangs before the face, where a hood fitted close ({@link HarnessFit})
 * sits under one pixel off it: under any of these the 3D hair is tucked away along with the base and wigs.
 * {@code McaHoodHairMixin} leaves the beard visible.
 * The beast and sea ears, horns and fins ({@link BeastParts}, {@link SeaParts}), the Tideborn's head fins
 * ({@link HeritageLooks}) and the Verdant's antennae ({@link VerdantLook}) went only by the head slot or a costume, and
 * poked through the harness's hoods the same way.
 */
public final class HairCover {
	/** The harness's head pieces that leave the hair free: a wreath sits round it. */
	private static final Set<String> OPEN = Set.of("laurel_wreath");

	private HairCover() {
	}

	/** Whether the hair of the one {@code state} draws is under something. */
	public static boolean covered(HumanoidRenderState state) {
		if (!state.headEquipment.isEmpty() || PowersCover.head(state)) {
			return true;
		}
		List<ItemStack> harness = state.getData(HeraldryLayer.HARNESS);
		if (harness == null || PowersCover.costume(state)) {
			// (over a costume the harness's hood isn't drawn: the costume's mask says for itself)
			return false;
		}
		HeraldryArmour.Piece hood = HeraldryArmour.of(harness.get(Harness.Slot.HOOD.ordinal()));
		return hood != null && !hood.model().isEmpty() && !OPEN.contains(hood.name());
	}
}
