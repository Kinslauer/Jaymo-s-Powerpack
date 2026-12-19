package com.jaymospowers.client.sound;

import com.jaymospowers.JaymosPowers;
import com.mojang.blaze3d.audio.Channel;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import net.minecraft.client.sounds.ChannelAccess;

/**
 * Every sound that starts waits on the game's thread while the sound thread hands it a channel. Normally that takes well
 * under a millisecond, but when the sound thread is held up, by a wireless headset dropping out or a PC short of memory,
 * the whole game waits with it: Andy's spark profile of 2026-12-03 (tlVHvAZYLt) caught the game frozen about 3 seconds
 * in 38 waiting on it, in freezes of up to 2 seconds while he walked through a forest.
 *
 * <p>Here a sound waits at most {@link #WAIT_MS}. Past that it isn't played; the channel, when it does come, is stopped
 * and given back by the sound thread, and until then every new sound is skipped at once instead of queueing more work on the
 * stuck thread. So a stuck sound thread costs a moment of silence, not a frozen game. Logged once a session.
 */
public final class SoundStall {
	/**
	 * How long a sound may wait for its channel: far above the under-a-millisecond a healthy sound thread takes. It was 50
	 * ms, a whole frame at 20 frames a second; Andy's spark profile of 2026-12-19 (Z6TOyWNoRh, a PC short of memory)
	 * still spent 4 s of 200 in these waits, a stutter each, so it's 10 ms now (his pick).
	 */
	private static final long WAIT_MS = 10L;

	/** A channel asked for that hasn't come yet, after its wait ran out. Read and written on the game's thread. */
	private static CompletableFuture<ChannelAccess.ChannelHandle> pending;
	private static boolean logged;

	private SoundStall() {
	}

	/** The channel for a sound starting now, or a finished null one (vanilla's "not started") when the sound thread is stuck. */
	public static CompletableFuture<ChannelAccess.ChannelHandle> handle(Supplier<CompletableFuture<ChannelAccess.ChannelHandle>> create) {
		if (pending != null) {
			if (!pending.isDone()) {
				return CompletableFuture.completedFuture(null);
			}
			pending = null;
		}
		CompletableFuture<ChannelAccess.ChannelHandle> future = create.get();
		try {
			future.get(WAIT_MS, TimeUnit.MILLISECONDS);
			return future;
		} catch (TimeoutException e) {
			pending = future;
			// not played: once the channel comes, it's stopped on the sound thread, and the sound thread's own tick then
			// gives it back as it does any finished sound
			future.thenAccept(handle -> {
				if (handle != null) {
					handle.execute(Channel::stop);
				}
			});
			if (!logged) {
				logged = true;
				JaymosPowers.LOGGER.warn("The sound thread took over {} ms to hand out a channel; sounds are skipped until it "
					+ "catches up so the game doesn't freeze (a wireless headset dropping out, or the PC short of memory?)", WAIT_MS);
			}
			return CompletableFuture.completedFuture(null);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return future;
		} catch (ExecutionException e) {
			return future;
		}
	}
}
