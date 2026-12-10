package com.jaymoskitchen.pw.power.web;

import com.jaymoskitchen.pw.JaymosPowers;
import com.jaymoskitchen.pw.api.Power;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * What the freerunning borrows from Powers' Web Slinger: the whole-body trick pose (flips, rolls, the hero landing) that
 * the freerun moves set and every client draws ({@code WebTrickClient}). Kitchen has no Web Slinger power.
 */
public final class WebPower implements Power {
	public static final WebPower INSTANCE = new WebPower();
	/** A whole-body move under way, for everyone to draw. */
	public static final AttachmentType<WebPose> POSE = AttachmentRegistry.create(JaymosPowers.id("web_pose"),
		builder -> builder.syncWith(WebPose.STREAM_CODEC, AttachmentSyncPredicate.all()));
	/** Never set in Kitchen (the web's wings). */
	public static final AttachmentType<Boolean> WINGS = AttachmentRegistry.create(JaymosPowers.id("web_wings"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	private WebPower() {
	}

	@Override
	public int color() {
		return 0xC8102E;
	}

	public static void pose(ServerPlayer player, int kind, int side) {
		player.setAttached(POSE, new WebPose(kind, player.level().getGameTime(), side));
	}

	/** Whether this player lies in the web's own ragdoll: never in Kitchen. */
	public static boolean ragdolled(Player player) {
		return false;
	}
}
