package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;

/** Mohknee's ronin ({@link RoadRonin}) and road bandits ({@link Highwaymen}): dressed, armed, and on the right side of the law. */
public final class RoadFolkTests {
	@GameTest
	public void everyPieceTheyWearExists(final GameTestHelper helper) {
		final List<String> missing = new ArrayList<>();
		final List<String> pieces = new ArrayList<>(List.of(Highwaymen.RAGS));
		pieces.addAll(List.of(Highwaymen.MENPO));
		pieces.addAll(List.of("headband", "travellers_leggings", "ronin_mino"));
		for (final String hat : RoadRonin.HATS) {
			if (!hat.isEmpty()) {
				pieces.add(hat);
			}
		}
		for (final String attire : RoadRonin.ATTIRE) {
			pieces.add("ronin_attire_" + attire);
		}
		for (final String piece : pieces) {
			if (BlossomArmour.piece(piece).isEmpty()) {
				missing.add(piece);
			}
		}
		for (final String arm : List.of("iron_katana", "steel_katana", "iron_ninjato", "yumi")) {
			if (EasternArms.stack(arm).isEmpty()) {
				missing.add(arm);
			}
		}
		for (final String habit : GuardianMonks.HABITS) {
			if (BlossomArmour.piece(habit).isEmpty()) {
				missing.add(habit);
			}
		}
		if (EasternArms.stack(GuardianMonks.ARM).isEmpty()) {
			missing.add(GuardianMonks.ARM);
		}
		if (!missing.isEmpty()) {
			throw helper.assertionException("road folk's pieces with no item: %s", missing);
		}
		helper.succeed();
	}

	@GameTest
	public void banditsAreOutlawsAndRoninAreForHire(final GameTestHelper helper) {
		if (!McaCompat.LOADED) {
			helper.succeed();
			return;
		}
		final BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
		final Mob bandit = Highwaymen.make(helper.getLevel(), at, false), ronin = RoadRonin.make(helper.getLevel(), at.east(3), false);
		try {
			if (bandit == null || ronin == null) {
				throw helper.assertionException("a bandit and a ronin should both come into the world");
			}
			if (!Highwaymen.is(bandit) || !Outlaws.is(bandit) || !WorldTiers.hostile(bandit)) {
				throw helper.assertionException("a road bandit is an outlaw and a foe");
			}
			if (!RoadRonin.is(ronin) || Outlaws.is(ronin) || WorldTiers.hostile(ronin)) {
				throw helper.assertionException("a ronin of the roads is for hire, and nobody's foe");
			}
			if (Comrades.side(bandit).equals(Comrades.side(ronin))) {
				throw helper.assertionException("a ronin is not on the bandits' side");
			}
			for (final Mob m : new Mob[] {bandit, ronin}) {
				if (m.getMainHandItem().isEmpty() || m.getItemBySlot(EquipmentSlot.CHEST).isEmpty()) {
					throw helper.assertionException("%s should be armed and dressed", m.getItemBySlot(EquipmentSlot.CHEST));
				}
			}
		} finally {
			if (bandit != null) {
				bandit.discard();
			}
			if (ronin != null) {
				ronin.discard();
			}
		}
		helper.succeed();
	}

	@GameTest
	public void monksKeepTheirPostWithAGlaive(final GameTestHelper helper) {
		if (!McaCompat.LOADED) {
			helper.succeed();
			return;
		}
		final BlockPos post = helper.absolutePos(new BlockPos(1, 2, 1));
		final Mob monk = GuardianMonks.make(helper.getLevel(), post);
		if (monk == null) {
			throw helper.assertionException("a guardian monk should come into the world");
		}
		try {
			if (!GuardianMonks.is(monk) || !post.equals(monk.getAttached(GuardianMonks.POST)) || !GuardianMonks.SIDE.equals(Comrades.side(monk)) || Outlaws.is(monk)) {
				throw helper.assertionException("a monk keeps his post, on the monks' side");
			}
			if (!monk.getMainHandItem().is(EasternArms.stack(GuardianMonks.ARM).getItem()) || monk.getItemBySlot(EquipmentSlot.CHEST).isEmpty()) {
				throw helper.assertionException("a monk carries a glaive and wears the habit, not %s", monk.getMainHandItem());
			}
		} finally {
			monk.discard();
		}
		helper.succeed();
	}
}
