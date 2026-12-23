package com.jaymospowers.test;

import com.jaymospowers.power.nanite.form.Looks;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.form.SuitColors;
import com.jaymospowers.power.nanite.server.NanoServer;
import com.jaymospowers.power.nanite.wild.WildNanites;
import com.jaymospowers.power.nanite.wild.WildStrain;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;

/** Game tests for how the nanite suit looks: every part of a look and the 216 colours more, packed, kept and seen by others. */
public final class NaniteLooksTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void everyPartOfALookIsItsOwn(final GameTestHelper helper) {
		int all = 0;
		for (final Looks.Part part : Looks.Part.values()) {
			for (int value = 0; value < part.choices; value++) {
				final int packed = part.with(0, value);
				check(helper, Looks.clean(packed) == packed, "%s %s stays as it is", part, value);
				for (final Looks.Part other : Looks.Part.values()) {
					check(helper, other.in(packed) == (other == part ? value : 0), "%s %s leaves %s alone", part, value, other);
				}
			}
			check(helper, part.in(part.with(0, part.choices)) == 0, "%s has no choice past its last", part);
			all = part.with(all, part.choices - 1);
		}
		for (final Looks.Part part : Looks.Part.values()) {
			check(helper, part.in(all) == part.choices - 1, "%s keeps its last choice with everything else picked", part);
		}
		check(helper, Looks.clean(-1) == Looks.clean(Looks.clean(-1)), "a tampered look is put right once");
		check(helper, Looks.clean(-1) >>> 17 == 0, "and carries nothing else along");
		helper.succeed();
	}

	@GameTest
	public void thePaletteKeepsItsColors(final GameTestHelper helper) {
		final java.util.Set<Integer> seen = new java.util.HashSet<>();
		for (int hue = 0; hue < SuitColors.HUES; hue++) {
			for (int shade = 0; shade < SuitColors.SHADES; shade++) {
				final int index = SuitColors.paletteIndex(hue, shade);
				final int packed = SuitColors.pack(index, index, SuitColors.STEPS_RIPPLES);
				check(helper, SuitColors.clean(packed) == packed && SuitColors.plates(packed) == index && SuitColors.lights(packed) == index
					&& SuitColors.steps(packed) == SuitColors.STEPS_RIPPLES, "colour %s survives the trip with the footsteps", index);
				check(helper, SuitColors.dye(index) == null, "colour %s is no dye", index);
				seen.add(SuitColors.lightColor(index));
			}
		}
		check(helper, seen.size() == SuitColors.PALETTE_COUNT, "all %s colours differ, not %s", SuitColors.PALETTE_COUNT, seen.size());
		check(helper, SuitColors.valid(SuitColors.COUNT) == 0 && SuitColors.valid(SuitColors.PALETTE - 1) == 0
			&& SuitColors.valid(SuitColors.PALETTE + SuitColors.PALETTE_COUNT) == 0, "between and past them there are none");
		check(helper, SuitColors.lightPaint(0, Looks.LAYERED) == SuitColors.OWN_LIGHTS && SuitColors.platePaint(0, Looks.LAYERED) == SuitColors.OWN_PLATES,
			"the usual look keeps the suit's own colours");
		helper.succeed();
	}

	@GameTest
	public void aPickedLookIsKeptAndWildNanitesCoverIt(final GameTestHelper helper) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		NanoAttachments.set(player, NanoState.DEFAULT.withAbsorbed(true).withFeatures(NanoFeatures.ALL).withSuited(true));
		check(helper, Looks.of(player) == 0, "nothing picked is the usual look");
		int look = Looks.Part.STYLE.with(0, Looks.SYMBIOTE);
		look = Looks.Part.EYES.with(look, Looks.EYES_T);
		look = Looks.Part.CAPE.with(look, Looks.CAPE_SPLIT);
		look = Looks.Part.COMPANION.with(look, Looks.COMPANION_RING);
		NanoServer.pickLook(player, look | 1 << 30);
		check(helper, Looks.of(player) == look, "it's kept, without what isn't a look");
		player.setAttached(WildNanites.STRAIN, WildStrain.values()[0].ordinal());
		if (WildNanites.wild(player)) {
			final int wild = Looks.of(player);
			check(helper, Looks.style(wild) == Looks.LAYERED && Looks.Part.EYES.in(wild) == Looks.EYES_SLITS, "wild nanites dress their host themselves");
			check(helper, Looks.Part.CAPE.in(wild) == Looks.CAPE_SPLIT, "but the cape is still the host's");
		} else {
			throw helper.assertionException("the player should count as a wild host");
		}
		player.removeAttached(WildNanites.STRAIN);
		check(helper, Looks.of(player) == look, "and the pick comes back with them gone");
		helper.succeed();
	}
}
