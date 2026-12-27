package com.jaymoskingdoms;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

/** Game tests for how {@link PregenPacing} holds pre-generation back while the server's memory is full, and which land it makes next. */
public final class PregenPacingTests {
	private static final long SECOND = 1_000_000_000L;

	/** Memory that stays full through its collections pauses it, and only once it has come well down does it carry on. */
	@GameTest
	public void pausesWhileTheHeapStaysFull(GameTestHelper helper) {
		PregenPacing.HeapBrake brake = new PregenPacing.HeapBrake();
		for (int s = 0; s < 10; s++) {
			helper.assertFalse(brake.look(0.9, s * SECOND), "paused after " + s + " s of a full heap");
		}
		helper.assertTrue(brake.look(0.9, 10 * SECOND), "not paused after 10 s of a full heap");
		helper.assertTrue(brake.look(0.7, 11 * SECOND), "carried on with the heap still 70% full");
		helper.assertFalse(brake.look(0.5, 12 * SECOND), "still paused with the heap half empty");
		helper.succeed();
	}

	/** A heap that fills and is emptied by every collection, as a healthy one does, never pauses it. */
	@GameTest
	public void healthySwingsDoNotPause(GameTestHelper helper) {
		PregenPacing.HeapBrake brake = new PregenPacing.HeapBrake();
		for (int s = 0; s < 120; s++) {
			helper.assertFalse(brake.look(s % 6 == 0 ? 0.5 : 0.95, s * SECOND), "paused by a swing at " + s + " s");
		}
		helper.succeed();
	}

	/** Two looks far apart, with ticks far behind, are too few to go by. */
	@GameTest
	public void tooFewLooksDoNotPause(GameTestHelper helper) {
		PregenPacing.HeapBrake brake = new PregenPacing.HeapBrake();
		brake.look(0.95, 0);
		helper.assertFalse(brake.look(0.95, 30 * SECOND), "paused on two looks");
		helper.assertTrue(brake.look(0.95, 60 * SECOND), "not paused on three full looks over a minute");
		helper.succeed();
	}

	private static final PregenPlan.Place SPAWN = new PregenPlan.Place(40, -120);

	/** With nobody staying anywhere, land is made from spawn out, once each, and stops 6,000 blocks off. */
	@GameTest
	public void makesLandFromSpawnOut(GameTestHelper helper) {
		PregenPlan plan = new PregenPlan();
		double last = 0;
		int made = 0;
		for (PregenPlan.Tile tile; (tile = plan.next(SPAWN, List.of())) != null; made++) {
			double far = Math.hypot(tile.midX() - SPAWN.x(), tile.midZ() - SPAWN.z());
			helper.assertTrue(far >= last, "went back from " + last + " to " + far + " blocks off spawn");
			helper.assertTrue(made < 1000, "never stopped");
			last = far;
			plan.made(tile);
		}
		helper.assertTrue(made >= 23 * 23 && made <= 24 * 24, made + " tiles made round spawn");
		helper.succeed();
	}

	/** Land round where someone is staying comes before spawn's, then round where they stayed before. */
	@GameTest
	public void makesLandWherePeopleStayFirst(GameTestHelper helper) {
		PregenPlan plan = new PregenPlan();
		PregenPlan.Place home = new PregenPlan.Place(-9000, 4000), camp = new PregenPlan.Place(15000, 15000);
		helper.assertTrue(plan.stay(home), "home wasn't a new place");
		helper.assertTrue(plan.stay(camp), "the camp wasn't a new place");
		helper.assertFalse(plan.stay(new PregenPlan.Place(15300, 14800)), "a step from the camp was a new place");
		PregenPlan.Place atHome = new PregenPlan.Place(-9100, 4200);
		helper.assertTrue(PregenPlan.Tile.at(home.x(), home.z()).equals(plan.next(SPAWN, List.of(atHome))), "not the player's own land first");
		helper.assertTrue(PregenPlan.Tile.at(camp.x(), camp.z()).equals(plan.next(SPAWN, List.of())), "not the last place first with nobody on");
		int away = 0;
		for (PregenPlan.Tile tile; Math.abs((tile = plan.next(SPAWN, List.of(atHome))).midX()) > PregenPlan.WIDE + PregenPlan.TILE; away++) {
			plan.made(tile);
		}
		// (3,000 blocks across is 5 or 6 tiles)
		helper.assertTrue(away >= 50 && away <= 72, away + " tiles made round the two places");
		helper.assertTrue(PregenPlan.Tile.at(SPAWN.x(), SPAWN.z()).equals(plan.next(SPAWN, List.of())), "spawn wasn't next");
		helper.succeed();
	}

	/** What was made and where people stay are read back as they were written, and the word off is kept. */
	@GameTest
	public void remembersWhatWasMade(GameTestHelper helper) {
		try {
			Path file = Files.createTempFile("pregen", ".txt");
			Files.writeString(file, "Chunky was started here once.\n");
			PregenPlan plan = PregenPlan.read(file);
			helper.assertTrue(!plan.off() && plan.places().isEmpty(), "an older world's file said something");
			PregenPlan.Tile first = plan.next(SPAWN, List.of());
			plan.stay(new PregenPlan.Place(-7000, 12));
			plan.made(first);
			plan.write(file);
			PregenPlan again = PregenPlan.read(file);
			helper.assertTrue(again.places().equals(plan.places()), "read back " + again.places());
			helper.assertTrue(plan.next(SPAWN, List.of()).equals(again.next(SPAWN, List.of())), "a different tile is next");
			Files.writeString(file, Files.readString(file) + "off\n");
			helper.assertTrue(PregenPlan.read(file).off(), "off wasn't read");
			Files.delete(file);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		helper.succeed();
	}
}
