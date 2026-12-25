package com.jaymoskingdoms;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

/** Game tests for how {@link PregenPacing} holds pre-generation back while the server's memory is full. */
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
}
