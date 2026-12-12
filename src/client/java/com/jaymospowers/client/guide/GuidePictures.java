package com.jaymospowers.client.guide;

import com.jaymospowers.JaymosPowers;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * The power guide's pictures (Andy's pick: an in-game camera). Each page's picture is, first, one taken with the page's
 * camera button on this computer ({@code jaymospowers/guide/<power>/<picture>.png}), else one that ships with the mod
 * ({@code textures/gui/guide/<power>/<picture>.png}), else the page's plain line's, else none.
 * <p>
 * The camera: the guide closes, a count of {@link #COUNT_TICKS} runs on the action bar so you can use the power, the HUD
 * goes for the shot, the middle of the frame is cut to 16:9 and saved at {@link #W}x{@link #H}, and the guide opens again
 * on the same page. A picture taken here can be added to the mod's own as it is.
 */
public final class GuidePictures {
	/** A saved picture's size (16:9), and the count before the shot (ticks): three seconds. */
	public static final int W = 320, H = 180, COUNT_TICKS = 60;
	/** The HUD is hidden this many ticks before the shot, so the frame taken has none. */
	private static final int HIDE_TICKS = 3;
	private static final Path DIR = FabricLoader.getInstance().getGameDir().resolve("jaymospowers").resolve("guide");
	/** Each picture looked up (its texture, or null for none), by power and name. */
	private static final Map<String, @Nullable Identifier> LOADED = new HashMap<>();

	private static @Nullable String shooting;
	private static @Nullable Screen back;
	private static int count;
	private static boolean hudWasHidden;

	private GuidePictures() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(GuidePictures::tick);
	}

	/** Whether the camera's count is running. */
	public static boolean shooting() {
		return shooting != null;
	}

	/** The picture for {@code entry} of {@code power} (its path), or null if there's none. */
	public static @Nullable Identifier picture(String power, GuideBook.Entry entry) {
		Identifier own = find(power, entry.picture());
		return own != null || entry.picture().equals(entry.basePicture()) ? own : find(power, entry.basePicture());
	}

	private static @Nullable Identifier find(String power, String name) {
		String key = power + "/" + name;
		if (LOADED.containsKey(key)) {
			return LOADED.get(key);
		}
		Identifier found = null;
		Path file = DIR.resolve(power).resolve(name + ".png");
		Minecraft minecraft = Minecraft.getInstance();
		if (Files.exists(file)) {
			try (InputStream in = Files.newInputStream(file)) {
				NativeImage image = NativeImage.read(in);
				Identifier id = JaymosPowers.id("guide_shot/" + power + "/" + name);
				minecraft.getTextureManager().register(id, new DynamicTexture(id::toString, image));
				found = id;
			} catch (IOException ignored) {
				// (a picture that won't read is shown as none)
			}
		}
		if (found == null) {
			Identifier shipped = JaymosPowers.id("textures/gui/guide/" + power + "/" + name + ".png");
			if (minecraft.getResourceManager().getResource(shipped).isPresent()) {
				found = shipped;
			}
		}
		LOADED.put(key, found);
		return found;
	}

	/** Starts the camera for {@code entry}: the guide on {@code screen} closes and opens again once the picture is taken. */
	public static void shoot(String power, GuideBook.Entry entry, @Nullable Screen screen) {
		Minecraft minecraft = Minecraft.getInstance();
		shooting = power + "/" + entry.picture();
		back = screen;
		count = COUNT_TICKS;
		hudWasHidden = minecraft.gui.hud.isHidden();
		minecraft.gui.setScreen(null);
	}

	private static void tick(Minecraft minecraft) {
		if (shooting == null) {
			return;
		}
		if (minecraft.player == null) {
			shooting = null;
			return;
		}
		count--;
		if (count > HIDE_TICKS) {
			if (count % 20 == 0 || count == COUNT_TICKS - 1) {
				minecraft.gui.hud.setOverlayMessage(Component.translatable("screen.jaymospowers.guide.camera.count", (count + 19) / 20), false);
			}
			return;
		}
		if (!minecraft.gui.hud.isHidden()) {
			minecraft.gui.hud.toggle();
		}
		if (count > 0) {
			return;
		}
		String name = shooting;
		shooting = null;
		Screenshot.takeScreenshot(minecraft.gameRenderer.mainRenderTarget(), image -> save(name, image));
		if (minecraft.gui.hud.isHidden() != hudWasHidden) {
			minecraft.gui.hud.toggle();
		}
		Screen screen = back;
		back = null;
		if (screen != null) {
			minecraft.gui.setScreen(screen);
		}
	}

	/** Cuts the middle of the frame to 16:9, shrinks it to {@link #W}x{@link #H} and saves it as the page's picture. */
	private static void save(String name, NativeImage frame) {
		try (frame; NativeImage out = new NativeImage(W, H, false)) {
			int fw = frame.getWidth(), fh = frame.getHeight();
			int cw = Math.min(fw, fh * 16 / 9), ch = cw * 9 / 16;
			int x0 = (fw - cw) / 2, y0 = (fh - ch) / 2;
			for (int y = 0; y < H; y++) {
				for (int x = 0; x < W; x++) {
					out.setPixel(x, y, average(frame, x0 + x * cw / W, y0 + y * ch / H, Math.max(1, cw / W), Math.max(1, ch / H)));
				}
			}
			Path file = DIR.resolve(name + ".png");
			Files.createDirectories(file.getParent());
			out.writeToFile(file);
			LOADED.remove(name);
			Minecraft.getInstance().gui.hud.setOverlayMessage(Component.translatable("screen.jaymospowers.guide.camera.saved"), false);
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("Couldn't save the power guide's picture {}", name, e);
		}
	}

	/** The average colour of a {@code w}x{@code h} box of {@code image} (its channels, whatever their order). */
	private static int average(NativeImage image, int x0, int y0, int w, int h) {
		long a = 0, b = 0, c = 0;
		int n = 0;
		for (int y = y0; y < y0 + h && y < image.getHeight(); y++) {
			for (int x = x0; x < x0 + w && x < image.getWidth(); x++) {
				int p = image.getPixel(x, y);
				a += p >>> 16 & 0xFF;
				b += p >>> 8 & 0xFF;
				c += p & 0xFF;
				n++;
			}
		}
		if (n == 0) {
			return 0xFF000000;
		}
		return 0xFF000000 | (int)(a / n) << 16 | (int)(b / n) << 8 | (int)(c / n);
	}
}
