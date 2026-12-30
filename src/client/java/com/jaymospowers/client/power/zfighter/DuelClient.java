package com.jaymospowers.client.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.UiStyle;
import com.jaymospowers.client.wreaths.WreathFlightClient;
import com.jaymospowers.power.zfighter.pod.PodFlight;
import com.jaymospowers.power.zfighter.pod.SpaceSolo;
import com.jaymospowers.wreaths.SigilWreath;
import com.jaymospowers.wreaths.SigilWreaths;
import com.jaymospowers.wreaths.WreathDuel;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Out in deep space on a sigil wreath, among the ships ({@link SpaceSolo}): each of them framed, the one you're locking on to with a frame
 * that closes on it in the wreath's own light, how far one has got with a lock on you, and the moment to throw yourself aside. The ships
 * themselves are drawn by {@code pod.PodSpaceClient}, as for somebody at the helm of one.
 */
public final class DuelClient {
	/** With nothing heard for so long (ticks) they're gone. */
	private static final int SILENCE = 10;
	/** How wide a lock's frame starts (pixels), and how often it sounds as one that follows you comes in (ticks). */
	private static final float OPENS = 34.0F;
	private static final int PINGS = 4;
	private static final int BAR = 90;

	private static SpaceSolo.@Nullable Near last, prev;
	private static int age, ticks;
	private static boolean lockWas, markedWas;

	private DuelClient() {
	}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(SpaceSolo.Near.TYPE, (near, context) -> {
			prev = last;
			last = near;
			age = 0;
		});
		ClientPlayNetworking.registerGlobalReceiver(WreathDuel.Slip.TYPE, (slip, context) -> WreathFlightClient.slip(new Vec3(slip.x(), slip.y(), slip.z())));
		ClientTickEvents.END_CLIENT_TICK.register(DuelClient::tick);
		HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, JaymosPowers.id("wreath_duel"), DuelClient::hud);
	}

	/** What is out there as it was last told, or null. */
	public static SpaceSolo.@Nullable Near now() {
		return last;
	}

	public static SpaceSolo.@Nullable Near before() {
		return prev;
	}

	/** How far (0 to 1) this frame is from the one before to the last. */
	public static float between(float partial) {
		return Mth.clamp(age + partial, 0.0F, 1.0F);
	}

	private static void tick(Minecraft minecraft) {
		if (last == null) {
			return;
		}
		if (minecraft.level == null || minecraft.player == null || ++age > SILENCE) {
			last = prev = null;
			lockWas = markedWas = false;
			return;
		}
		ticks++;
		boolean lock = last.mark() >= 0 && last.lock() >= 1.0F, marked = last.marked() > 0.15F;
		if (lock && !lockWas) {
			ping(minecraft, 1.5F, 0.35F);
		}
		if (last.dodge() && ticks % PINGS == 0) {
			ping(minecraft, 1.9F, 0.5F);
		} else if (marked && (!markedWas || ticks % 12 == 0)) {
			ping(minecraft, 0.8F + 0.5F * last.marked(), 0.35F);
		}
		lockWas = lock;
		markedWas = marked;
	}

	private static void ping(Minecraft minecraft, float pitch, float volume) {
		minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING.value(), pitch, volume));
	}

	private static void hud(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		SpaceSolo.Near near = last;
		if (near == null || FlightClient.inSpace() || minecraft.player == null || minecraft.gui.screen() != null) {
			return;
		}
		int w = graphics.guiWidth(), h = graphics.guiHeight();
		float partial = delta.getGameTimeDeltaPartialTick(false);
		FlightClient.View view = FlightClient.View.of(minecraft, w, h, partial);
		if (view == null) {
			return;
		}
		Font font = minecraft.font;
		SigilWreath wreath = SigilWreaths.working(minecraft.player);
		int own = 0xFF000000 | (wreath == null ? 0xFFFFFF : wreath.color);
		float t = between(partial);
		for (PodFlight.Obj o : near.objs()) {
			PodFlight.Obj was = o;
			if (prev != null) {
				for (PodFlight.Obj each : prev.objs()) {
					if (each.id() == o.id()) {
						was = each;
						break;
					}
				}
			}
			float[] p = view.project(new Vec3(Mth.lerp(t, was.x(), o.x()), Mth.lerp(t, was.y(), o.y()), Mth.lerp(t, was.z(), o.z())));
			if (p == null) {
				continue;
			}
			float r = Math.max(4.0F, o.r() * p[2]) * 1.4F + 4.0F;
			switch (o.kind()) {
				case PodFlight.RAIDER, PodFlight.LINER, PodFlight.BREACHER -> FlightClient.bracket(graphics, p[0], p[1], r, o.f() >= 0.99F ? FlightClient.WARN : 0xFFFFB040);
				case PodFlight.RAID_SHIP -> FlightClient.bracket(graphics, p[0], p[1], r, (o.tag() & 15) == 0 ? FlightClient.WARN : FlightClient.GREEN);
				case PodFlight.CUTTER -> FlightClient.bracket(graphics, p[0], p[1], r, (o.tag() & 15) == 1 ? FlightClient.WARN : FlightClient.LIT);
				case PodFlight.BOLT -> {
					// (the big ones follow you)
					if (o.r() > 2.0F && o.tag() == 0) {
						FlightClient.diamond(graphics, p[0], p[1], 5 + ticks / 2 % 3, FlightClient.WARN);
					}
				}
				default -> {
				}
			}
			if (o.id() == near.mark()) {
				lock(graphics, font, near, p, r, own);
			}
		}
		int y = Math.round(h * 0.68F);
		if (near.dodge()) {
			if (ticks / 3 % 2 == 0) {
				UiStyle.lineCentred(graphics, font, Component.translatable("hud.jaymospowers.wreath_duel.dodge"), w / 2, y, w - 80, FlightClient.WARN);
			}
		} else if (near.marked() > 0.0F) {
			UiStyle.lineCentred(graphics, font, Component.translatable("hud.jaymospowers.wreath_duel.marked"), w / 2, y, w - 80, FlightClient.WARN);
			UiStyle.bar(graphics, w / 2 - BAR / 2, y + 11, BAR, 3, near.marked(), FlightClient.WARN);
		}
	}

	/** A frame of four corners turned on its point that closes on what you're locking on to, and how far off it is once it has. */
	private static void lock(GuiGraphicsExtractor graphics, Font font, SpaceSolo.Near near, float[] p, float r, int colour) {
		boolean done = near.lock() >= 1.0F;
		int out = Math.round(r + 6.0F + OPENS * (1.0F - near.lock())), x = Math.round(p[0]), y = Math.round(p[1]), arm = Math.max(4, out / 4);
		for (int i = 0; i <= arm; i++) {
			for (int sx = -1; sx <= 1; sx += 2) {
				for (int sy = -1; sy <= 1; sy += 2) {
					graphics.fill(x + sx * i, y + sy * (out - i), x + sx * i + 1, y + sy * (out - i) + 1, colour);
					graphics.fill(x + sx * (out - i), y + sy * i, x + sx * (out - i) + 1, y + sy * i + 1, colour);
				}
			}
		}
		if (done) {
			UiStyle.lineCentred(graphics, font, Component.translatable("hud.jaymospowers.wreath_duel.locked", Math.round(p[3])), x, y + out + 5, 160, colour);
		}
	}
}
