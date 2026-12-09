package com.jaymospowers.client.power.nanite.look;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PlayerSkinRenderCache;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.component.ResolvableProfile;
import org.jspecify.annotations.Nullable;

/**
 * Mimic: a player whose cubes have copied someone else's skin (a player's or a mannequin's) is drawn with that
 * skin, everywhere the game draws them (their own first-person arm too). Only the skin itself and its arm shape
 * are copied; the name tag, cape and everything else stay their own.
 *
 * When the skin changes, the change runs down the body (or back up, going back to your own) as a band of
 * light, with the cubes above it already in the new colors: that's {@link Sweep}, worked out here per player.
 */
public final class MimicLook {
	private MimicLook() {
	}

	/** How long the band of light takes to run the whole body (seconds). */
	public static final float SWEEP_TIME = 0.9F;

	/**
	 * A change of skin in progress.
	 *
	 * @param from    the skin it's changing from (the new one is the one being drawn)
	 * @param seconds how long since it started
	 * @param down    head to toe (copying someone) or toe to head (going back to your own)
	 */
	public record Sweep(Identifier from, float seconds, boolean down) {
	}

	/** The skin to draw for this player: the one they've copied (once it has loaded), or their own. */
	public static PlayerSkin skin(final Player player, final PlayerSkin own) {
		final Optional<ResolvableProfile> mimic = NanoAttachments.get(player).mimic();
		if (mimic.isEmpty()) {
			return own;
		}
		final PlayerSkin copied = Minecraft.getInstance().playerSkinRenderCache().lookup(mimic.get()).getNow(Optional.empty())
			.map(PlayerSkinRenderCache.RenderInfo::playerSkin).orElse(null);
		if (copied == null) {
			return own; // still loading: your own skin until it's ready (then the change runs)
		}
		return new PlayerSkin(copied.body(), own.cape(), own.elytra(), copied.model(), own.secure());
	}

	/** After changing back into your body from another form, how long the cubes take to settle before a copy can go seamless (seconds). */
	private static final float SETTLE = 1.3F;

	/** Is this player's copy of someone's skin loaded and ready to show? */
	public static boolean ready(final Player player) {
		final Optional<ResolvableProfile> mimic = NanoAttachments.get(player).mimic();
		return mimic.isPresent() && Minecraft.getInstance().playerSkinRenderCache().lookup(mimic.get()).getNow(Optional.empty()).isPresent();
	}

	/**
	 * A finished copy (think Mystique): copying someone, standing as yourself, the change has run all the way
	 * down and the cubes have settled. Then the player is drawn as a normal player in that skin: no cubes, no
	 * shimmer, no light between them. Any other form, or a change running, shows the nanites again.
	 */
	public static boolean perfect(final Player player) {
		final NanoState nano = NanoAttachments.get(player);
		if (nano.mimic().isEmpty() || nano.form() != NanoForm.HUMAN || !ready(player)
			|| com.jaymospowers.client.power.nanite.cloud.FormClock.secondsSinceChange(player.getId()) < SETTLE) {
			return false;
		}
		final State state = STATES.get(player.getId());
		if (state == null) {
			return false;
		}
		final float seconds = (player.tickCount - state.changedTick) / 20.0F;
		return state.from == null || seconds >= SWEEP_TIME || seconds < 0.0F;
	}

	private static final class State {
		Identifier shown;
		@Nullable Identifier from;
		int changedTick;
		boolean down;
		long seenNanos;

		State(final Identifier shown) {
			this.shown = shown;
		}
	}

	private static final Map<Integer, State> STATES = new HashMap<>();
	private static long lastCleanup;

	/** The change of skin running on this player right now, if any ({@code texture}: the skin being drawn now). */
	public static @Nullable Sweep update(final Player player, final Identifier texture, final float partialTicks) {
		final long now = System.nanoTime();
		if (now - lastCleanup > 5_000_000_000L) {
			lastCleanup = now;
			final Iterator<State> it = STATES.values().iterator();
			while (it.hasNext()) {
				if (now - it.next().seenNanos > 10_000_000_000L) {
					it.remove();
				}
			}
		}
		State state = STATES.get(player.getId());
		if (state == null) {
			// seen for the first time: already looking however they look
			state = new State(texture);
			STATES.put(player.getId(), state);
		}
		state.seenNanos = now;
		if (!texture.equals(state.shown)) {
			state.from = state.shown;
			state.shown = texture;
			state.changedTick = player.tickCount;
			state.down = NanoAttachments.get(player).mimic().isPresent();
		}
		final float seconds = (player.tickCount - state.changedTick + partialTicks) / 20.0F;
		if (state.from == null || seconds >= SWEEP_TIME || seconds < 0.0F) {
			return null;
		}
		return new Sweep(state.from, seconds, state.down);
	}
}
