package com.jaymoskitchen.wok;

/** The wok's and the steamer's doneness marks, shared by the runs (cooking/hands) and the client's readouts. */
public final class WokTuning {
	/** Wok doneness: below COOKED it's undercooked; GOLDEN_FROM to GOLDEN_TO is a Perfect; past BURNT it's burnt; at ASH it's done for. */
	public static final float WOK_COOKED = 0.8F, WOK_GOLDEN_FROM = 0.95F, WOK_GOLDEN_TO = 1.15F, WOK_BURNT = 1.35F, WOK_ASH = 1.6F;
	/** Steamer progress: lifted before READY it's undercooked; the golden band is a Perfect; past SOGGY it's spoilt; at LIMIT it's left. */
	public static final float STEAM_READY = 0.9F, STEAM_GOLDEN_FROM = 1.0F, STEAM_GOLDEN_TO = 1.15F, STEAM_SOGGY = 1.3F, STEAM_LIMIT = 1.6F;

	private WokTuning() {
	}
}
