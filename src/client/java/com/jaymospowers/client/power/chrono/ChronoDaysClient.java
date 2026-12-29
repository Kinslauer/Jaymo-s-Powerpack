package com.jaymospowers.client.power.chrono;

import com.jaymospowers.power.chrono.future.FutureWindUp;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;

/** While your leap winds up, the mouse wheel turns it to a day gone by ({@link FutureWindUp}); any other time it is the hotbar's. Called from {@code ChronoScrollMixin}. */
public final class ChronoDaysClient {
	/** How long it's believed without being told again (ticks), should word of its end be lost. */
	private static final long LONGEST = 600L;
	private static boolean winds;
	private static long since;

	private ChronoDaysClient() {
	}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(FutureWindUp.Winds.TYPE, (payload, context) -> {
			winds = payload.on();
			since = context.client().level == null ? 0L : context.client().level.getGameTime();
		});
	}

	/** True if the scroll turned the leap (the hotbar must not see it). */
	public static boolean scroll(double yOffset) {
		Minecraft minecraft = Minecraft.getInstance();
		if (!winds || yOffset == 0.0 || minecraft.level == null || minecraft.player == null || minecraft.gui.screen() != null
			|| Math.abs(minecraft.level.getGameTime() - since) > LONGEST || !ClientPlayNetworking.canSend(FutureWindUp.Turn.TYPE)) {
			return false;
		}
		ClientPlayNetworking.send(new FutureWindUp.Turn(yOffset > 0.0));
		return true;
	}
}
