package com.jaymospowers.client.implant;

/** The client's half of brass implants: the fitting menu, and the parts drawn on the body. */
public final class ImplantClient {
	private ImplantClient() {
	}

	public static void register() {
		FittingScreen.register();
		ImplantLayer.register();
		GearFeverClient.register();
		ArmToolsClient.register();
	}
}
