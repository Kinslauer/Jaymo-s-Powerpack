package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * Everything the two Blossom clans ({@link BlossomClans}) dress and arm their men in, and the standards they raise, is
 * found by its id: a wrong one would leave a rank bare or a village without its standards, silently.
 */
public final class BlossomClansTests {
	@GameTest
	public void everyClanPieceExists(final GameTestHelper helper) {
		final List<String> missing = new ArrayList<>();
		for (BlossomClans.Clan clan : BlossomClans.Clan.values()) {
			final String lacquer = clan.lacquer();
			if (!lacquer.equals(clan == BlossomClans.Clan.AKANE ? "red" : "black")) {
				throw helper.assertionException("the %s's lacquer should be its colour, not %s", clan.key, lacquer);
			}
			final List<String> pieces = new ArrayList<>(List.of("sandogasa", "light_ashigaru_armour_" + lacquer, "ashigaru_leggings_" + lacquer,
				"samurai_armour_" + lacquer, "samurai_leggings_" + lacquer, "kabuto_" + lacquer + "_menpo", "kabuto_" + lacquer + "_horned",
				"daimyo_samurai_armour_" + lacquer));
			for (int n = 1; n <= 7; n++) {
				pieces.add("daimyo_kabuto_" + lacquer + "_horned" + n);
			}
			for (final String piece : pieces) {
				if (BlossomArmour.piece(piece).isEmpty()) {
					missing.add(piece);
				}
			}
			final var standard = BuiltInRegistries.BLOCK.getOptional(JaymosKingdoms.id("sashimono_big_" + lacquer));
			if (standard.isEmpty() || !standard.get().defaultBlockState().hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
				missing.add("standard sashimono_big_" + lacquer);
			}
		}
		for (final String arm : List.of("yari", "katana", "odachi", "tachi")) {
			for (final String metal : List.of("iron_", "steel_")) {
				if (EasternArms.stack(metal + arm).isEmpty()) {
					missing.add(metal + arm);
				}
			}
		}
		if (EasternArms.stack("yumi").isEmpty()) {
			missing.add("yumi");
		}
		if (!missing.isEmpty()) {
			throw helper.assertionException("clan pieces with no item: %s", missing);
		}
		helper.succeed();
	}
}
