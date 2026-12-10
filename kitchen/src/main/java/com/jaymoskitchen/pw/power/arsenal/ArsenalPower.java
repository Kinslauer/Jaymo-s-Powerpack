package com.jaymoskitchen.pw.power.arsenal;



/** Stand-in for Powers' ArsenalPower in Kitchen's port: Vanilla+ has none of it. */
public final class ArsenalPower implements com.jaymoskitchen.pw.api.Power {
	private ArsenalPower() {}

	public static final ArsenalPower INSTANCE = null;

	@Override
	public int color() {
		return 0;
	}
}
