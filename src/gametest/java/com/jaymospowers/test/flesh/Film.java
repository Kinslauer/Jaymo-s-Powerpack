package com.jaymospowers.test.flesh;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/** Test-only: one camera's film, its pictures sent to ffmpeg as they come back from the graphics card, in order. */
public final class Film {
	final String name;
	private final int width, height;
	private final Process process;
	private final OutputStream out;
	private int asked, got;

	Film(final String name, final Path file, final int width, final int height, final int rate) throws IOException {
		this.name = name;
		this.width = width;
		this.height = height;
		this.process = new ProcessBuilder(List.of("ffmpeg", "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "rgba", "-s", width + "x" + height, "-r", String.valueOf(rate),
			"-i", "-", "-an", "-c:v", "libx264", "-preset", "veryfast", "-crf", "18", "-pix_fmt", "yuv420p", "-movflags", "+faststart", file.toString()))
			.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.INHERIT).start();
		this.out = new BufferedOutputStream(this.process.getOutputStream(), 1 << 20);
	}

	/** Draws the world through the pinned camera as it stands at this tick's end, without letting the game go on. */
	static void draw(final Minecraft client) {
		draw(client, 1.0F, 1.0F);
	}

	/** The same, {@code partial} of the way from the last tick to this one, {@code passed} ticks after the picture before. */
	static void draw(final Minecraft client, final float partial, final float passed) {
		// (never a whole 1: GeckoLib takes that for a stopped game, and notes the time as passed without moving its clips on)
		now = new Moment(Math.min(partial, 0.9999F), passed);
		try {
			client.gameRenderer.update(now);
			client.gameRenderer.extract(now, true);
			client.gameRenderer.render();
			RenderSystem.getDevice().createCommandEncoder().submit();
		} finally {
			now = null;
		}
	}

	/** The moment being drawn, or null: whoever asks the game itself for it is told the same (MomentMixin). */
	public static DeltaTracker now;

	private record Moment(float partial, float passed) implements DeltaTracker {
		@Override
		public float getGameTimeDeltaTicks() {
			return this.passed;
		}

		@Override
		public float getGameTimeDeltaPartialTick(final boolean ignoreFrozen) {
			return this.partial;
		}

		@Override
		public float getRealtimeDeltaTicks() {
			return this.passed;
		}
	}

	/** The picture just drawn goes in the film, and to {@code still} if there is one. */
	void take(final Minecraft client, final Path still) {
		this.asked++;
		Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), image -> {
			try (image) {
				this.frame(image);
				if (still != null) {
					image.writeToFile(still);
				}
			} catch (IOException e) {
				throw new IllegalStateException(e);
			}
			this.got++;
		});
	}

	private void frame(final NativeImage image) throws IOException {
		if (image.getWidth() != this.width || image.getHeight() != this.height) {
			throw new IllegalStateException("Picture of " + image.getWidth() + "x" + image.getHeight());
		}
		final int[] pixels = image.getPixelsABGR();
		final ByteBuffer bytes = ByteBuffer.allocate(pixels.length * 4).order(ByteOrder.LITTLE_ENDIAN);
		bytes.asIntBuffer().put(pixels);
		this.out.write(bytes.array());
	}

	boolean done() {
		return this.got == this.asked;
	}

	void close() throws IOException, InterruptedException {
		this.out.close();
		if (this.process.waitFor() != 0) {
			throw new IOException("ffmpeg stopped with " + this.process.exitValue() + " on " + this.name);
		}
	}
}
