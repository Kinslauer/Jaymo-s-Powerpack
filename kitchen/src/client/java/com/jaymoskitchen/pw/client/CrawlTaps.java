package com.jaymoskitchen.pw.client;

import com.jaymoskitchen.pw.core.Crawl;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/**
 * Kitchen's cut-down prone (Powers' CrawlTaps without the double tap, the rolls and lying on your back): the ledge's
 * pull-in under a one-block gap, a slide held on into prone and a roll held on into it put you on your belly; you get up
 * by yourself once there's room to stand and you're not holding Sneak, as the server does ({@link Crawl}).
 */
public final class CrawlTaps {
	/** Ticks the server gets to agree before a missing flag counts as the crawl being over. */
	private static final int SERVER_GRACE_TICKS = 10;
	private static boolean crawling, whileSneaking;
	private static int ticks;

	private CrawlTaps() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> tick(minecraft));
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (!crawling) {
			return;
		}
		if (player == null) {
			stop();
			return;
		}
		ticks++;
		boolean sneakHeld = player.input.keyPresses.shift();
		if (whileSneaking && !sneakHeld) {
			whileSneaking = false;
		}
		if (!Crawl.canCrawl(player) || ticks > SERVER_GRACE_TICKS && !player.hasAttached(Crawl.CRAWLING)
			|| !whileSneaking && !sneakHeld && !com.jaymoskitchen.pw.core.Ledge.proneClimbing(player) && Crawl.fitsStanding(player) && ticks > 2) {
			stop();
			ClientPlayNetworking.send(new Crawl.Key(false));
		}
	}

	/** Down onto the belly ({@code whileSneaking}: held there till Sneak is let go). */
	public static void goProne(LocalPlayer player, boolean whileSneaking) {
		if (crawling || !Crawl.canCrawl(player)) {
			return;
		}
		crawling = true;
		ticks = 0;
		CrawlTaps.whileSneaking = whileSneaking;
		Crawl.localCrawler = player.getId();
		ClientPlayNetworking.send(new Crawl.Key(true));
	}

	/** Kitchen has no lying on your back: a no-op. */
	public static void turnOver(LocalPlayer player, boolean back) {
	}

	/** Kitchen has no leg blows to roll up from. */
	public static boolean rollUp(LocalPlayer player) {
		return false;
	}

	public static boolean prone() {
		return crawling;
	}

	private static void stop() {
		crawling = false;
		whileSneaking = false;
		Crawl.localCrawler = -1;
	}
}
