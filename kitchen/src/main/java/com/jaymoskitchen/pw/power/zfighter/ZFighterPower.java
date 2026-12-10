package com.jaymoskitchen.pw.power.zfighter;

import net.fabricmc.fabric.api.attachment.v1.AttachmentType;

/** Stand-in for Powers' ZFighterPower in Kitchen's port: Vanilla+ has none of it. */
public final class ZFighterPower implements com.jaymoskitchen.pw.api.Power {
	private ZFighterPower() {}

	public static final AttachmentType<Integer> FORM = null;
	public static final ZFighterPower INSTANCE = null;

	@Override
	public int color() {
		return 0;
	}
}
