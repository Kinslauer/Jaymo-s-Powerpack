package com.jaymoskitchen.pw.power.zfighter;

import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.world.entity.player.Player;

/** Stand-in for Powers' ZFighterLineage in Kitchen's port: Vanilla+ has none of it. */
public final class ZFighterLineage {
	private ZFighterLineage() {}

	public static final AttachmentType<Boolean> GREAT_APE = null;
	public static boolean ape(Player player) { return false; }
}
