package com.jaymoskingdoms.client.hair;

import com.jaymoskingdoms.HairGrowth;
import com.jaymoskingdoms.HairSalon;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;

/** Hair on the client ({@link HairGrowth}): cut textures, the tailor's chair, and what the H menu's Hair page shows. Needs MCA. */
public final class HairClient {
	/** The last word from the server on your hair (the Hair page asks for it when it opens). */
	static HairGrowth.@Nullable Info info;

	private HairClient() {
	}

	public static void register() {
		if (!FabricLoader.getInstance().isModLoaded("mca")) {
			return;
		}
		HairCutTextures.register();
		ClientPlayNetworking.registerGlobalReceiver(HairSalon.Open.TYPE, (payload, context) -> {
			if (context.client().player == null) {
				return;
			}
			if (HairGrowth.IHG) {
				// Immersive Hair Growth's editor in the chair (Andy: its full menu opens there and in the creator)
				IhgHair.openSalon(payload.fee(), payload.dyeFee());
			} else {
				context.client().gui.setScreen(new SalonScreen(context.client().player.getUUID(), payload.fee(), payload.dyeFee()));
			}
		});
		// someone you agreed to is combing your hair: MCA's comb screen on your own look
		ClientPlayNetworking.registerGlobalReceiver(com.jaymoskingdoms.HairStyling.Comb.TYPE, (payload, context) -> {
			if (context.client().player != null) {
				context.client().gui.setScreen(new CombedScreen(context.client().player.getUUID()));
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(HairGrowth.Info.TYPE, (payload, context) -> info = payload);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> info = null);
	}
}
