package com.jaymoskingdoms.client.hair;

import com.jaymoskingdoms.HairGrowth;
import com.jaymoskingdoms.HairSalon;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

/** Hair on the client ({@link HairGrowth}): cut textures, the tailor's chair, and what the H menu's Hair page shows. Needs MCA. */
public final class HairClient {
	/** The last word from the server on your hair (the Hair page asks for it when it opens). */
	static HairGrowth.@Nullable Info info;

	private HairClient() {
	}

	/** The tailor's chair on MCA's own hair: MCA's comb editor with the chair's work beside it. */
	static void openClassicSalon(int fee, int dyeFee) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			mc.gui.setScreen(new SalonScreen(mc.player.getUUID(), fee, dyeFee));
		}
	}

	public static void register() {
		if (!FabricLoader.getInstance().isModLoaded("mca")) {
			return;
		}
		HairCutTextures.register();
		if (HairGrowth.IHG) {
			IhgHair.register();
		}
		ClientPlayNetworking.registerGlobalReceiver(HairSalon.Open.TYPE, (payload, context) -> {
			if (context.client().player == null) {
				return;
			}
			// the chair opens on the kind of hair you wear, with a button to the other (Andy's pick)
			if (HairGrowth.IHG && !IhgHair.classic(context.client().player.getUUID())) {
				IhgHair.openSalon(payload.fee(), payload.dyeFee());
			} else {
				openClassicSalon(payload.fee(), payload.dyeFee());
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
