package com.jaymoskingdoms.client.spirits;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.spirits.Move;
import com.jaymoskingdoms.spirits.ReaperStand;
import com.jaymoskingdoms.spirits.SpiritStance;
import com.jaymoskingdoms.spirits.SpiritState;
import com.jaymoskingdoms.spirits.Spirits;
import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/**
 * (0.7.245) The spirit key. Andy: "a mage hand type of ability that mimics the way stands work ... use of the mage hands calls
 * upon a mana spirit". {@code L} (the only free letter): a tap calls the spirit when it is not out, and casts the selected
 * move when it is, the ticks the key was held going with the cast so a charging move (the javelin) knows how hard to hit;
 * sneak and tap picks the next move; sneak and hold {@link #DISMISS_TICKS} sends it away. What is out is read from the synced
 * {@link Spirits#SPIRIT} state, so the key never needs to ask.
 * <p>
 * The server keeps the cooldowns ({@code Moves}) and does not sync them, so the HUD greys a move by a copy kept here: set when
 * a cast is sent. A cast that did nothing (no target) did not really start its cooldown, so the grey can run a little long.
 */
public final class SpiritKey {
	/**
	 * Sneak and hold the key this many ticks and let go for the next stance (spirit-stands b4: half a second, with a soft click
	 * when it's reached); this many to send the spirit away (b4: a second and a half, longer than before).
	 */
	static final int STANCE_TICKS = 10, DISMISS_TICKS = 30;
	/** The empty hand's jab and coated swings go before Jaymo's Powers' own left clicks (its fists, the string). */
	public static final net.minecraft.resources.Identifier JAB_PHASE = JaymosKingdoms.id("spirit_jab");
	static final net.minecraft.resources.Identifier POWERS_FIRST = net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymospowers", "before_combo_clash");
	/**
	 * Once per install, vanilla's Advancements comes off L while the spirit key is on it (Advancements stays on the pause
	 * menu): with both on L the advancements screen opens on the press and the spirit never hears the release. Powers'
	 * KeyConflicts did this, but only on installs that hadn't already run its v4 pass, and not in a Kingdoms-only game.
	 */
	private static final String KEY_MARKER = "jaymoskingdoms-spirit-key-v1";

	private static KeyMapping key;
	private static boolean was, sneakPress, sent, keysChecked;
	private static int held;
	/** The Reaper's strike (spirit-stands r2): an empty-hand left click taken for it, and how long it has been held. */
	private static boolean scythe;
	private static int scytheHeld;
	/** Game time each move's cooldown (as the HUD believes it) ends, by move id. */
	private static final Map<String, Long> READY = new HashMap<>();

	private SpiritKey() {
	}

	public static void register() {
		key = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymoskingdoms.spirit", InputConstants.KEY_L,
			KeyMapping.Category.register(JaymosKingdoms.id("spirits"))));
		ClientTickEvents.END_CLIENT_TICK.register(SpiritKey::tick);
		ClientPreAttackCallback.EVENT.addPhaseOrdering(JAB_PHASE, POWERS_FIRST);
		ClientPreAttackCallback.EVENT.addPhaseOrdering(JAB_PHASE, Event.DEFAULT_PHASE);
		ClientPreAttackCallback.EVENT.register(JAB_PHASE, SpiritKey::attack);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			READY.clear();
			was = false;
			held = 0;
		});
	}

	/** Ticks left on the HUD's belief of {@code move}'s cooldown (0 ready). */
	static long wait(Move move, long now) {
		Long at = READY.get(move.id());
		return at == null ? 0L : Math.max(0L, at - now);
	}

	/** The spirit key itself (the barrage reads its presses every frame). */
	static KeyMapping mapping() {
		return key;
	}

	/** How many ticks the key has been held right now (0 if it isn't). */
	static int held() {
		return was ? held : 0;
	}

	private static void tick(Minecraft minecraft) {
		if (!keysChecked && minecraft.options != null) {
			keysChecked = true;
			advancementsOffL(minecraft);
		}
		LocalPlayer player = minecraft.player;
		scytheTick(minecraft, player);
		while (key.consumeClick()) {
			// the press is read from isDown below; drain the clicks so they don't pile up
		}
		if (player == null || minecraft.gui.screen() != null) {
			was = false;
			held = 0;
			return;
		}
		boolean down = key.isDown();
		if (BarrageClient.active()) {
			// (0.7.467) in a barrage the key beats time: the press is read every frame (BarrageClient), and the release casts nothing
			was = down;
			held = 0;
			sent = true;
			return;
		}
		if (down && !was) {
			held = 0;
			sent = false;
			sneakPress = player.isShiftKeyDown();
		}
		if (down) {
			held++;
			if (sneakPress && !sent && held == STANCE_TICKS && (Spirits.state(player) != null || ReaperStand.out(player))) {
				// let go now for the next stance
				minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
					net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_HIT, 1.6F, 0.35F));
			}
			if (sneakPress && !sent && held >= DISMISS_TICKS && Spirits.out(player)) {
				send(Spirits.DISMISS, 0, true);
				sent = true;
			}
			if (!sneakPress && held == ReaperStand.WIND_FULL && Spirits.state(player) == null && ReaperStand.out(player)) {
				// (spirit-stands r5) the Reaper's sweep is wound full: let go
				minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
					net.minecraft.sounds.SoundEvents.WARDEN_HEARTBEAT, 0.7F, 0.6F));
			}
		} else if (was && !sent) {
			boolean sneak = sneakPress || player.isShiftKeyDown();
			boolean out = Spirits.out(player);
			if (sneak && held >= STANCE_TICKS && (Spirits.state(player) != null || ReaperStand.out(player))) {
				send(Spirits.STANCE, 0, true);
			} else if (sneak) {
				if (out) {
					send(Spirits.NEXT, 0, true);
				} else if (com.jaymoskingdoms.night.undead.Reaper.has(player)) {
					// (the Reaper's sneak moves: Harvest, Death's Company)
					send(Spirits.SUMMON, 0, true);
				}
			} else if (!out) {
				// (a Reaper's keeper: how long it was held winds its sweep, spirit-stands r5)
				send(Spirits.SUMMON, held, false);
			} else {
				cast(player, held);
			}
		}
		was = down;
	}

	/** The ] wheel's stance pick (Jaymo's Powers calls this): {@code stance}, a {@link SpiritStance} stance. */
	public static void stance(int stance) {
		send(Spirits.SET_STANCE, stance, false);
	}

	/** The ] wheel's Death's ground (Jaymo's Powers calls this): the Reaper's ring of grave-mist where you look (spirit-stands r6). */
	public static void ground() {
		send(Spirits.GROUND, 0, false);
	}

	/** The ] wheel's alarm thread (Jaymo's Powers calls this): Thessaly strings a thread where you look (spirit-stands t7). */
	public static void thread() {
		send(Spirits.THREAD, 0, false);
	}

	/** The ] wheel's other Reaper moves (Jaymo's Powers calls this): {@code id}'s press and letting go, as from the skill bar. */
	public static void bar(String id) {
		if (net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.canSend(com.jaymoskingdoms.player.skills.BarAbilities.Use.TYPE)) {
			for (boolean down : new boolean[] {true, false}) {
				net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new com.jaymoskingdoms.player.skills.BarAbilities.Use(id, down));
			}
		}
	}

	/** Whether the ] wheel offers {@code id}: the skill bar could (Jaymo's Powers asks). */
	public static boolean barOffered(String id) {
		LocalPlayer player = Minecraft.getInstance().player;
		return player != null && com.jaymoskingdoms.player.skills.BarAbilities.of(player).contains(id);
	}

	/** Whether the ] wheel offers the alarm thread: Thessaly is out (Jaymo's Powers asks). */
	public static boolean threadOffered() {
		LocalPlayer player = Minecraft.getInstance().player;
		SpiritState state = player == null ? null : Spirits.state(player);
		return state != null && state.out() && state.kind() == Spirits.THESSALY;
	}

	/** Whether the ] wheel offers Death's ground (Jaymo's Powers asks). */
	public static boolean groundOffered() {
		LocalPlayer player = Minecraft.getInstance().player;
		return player != null && ReaperStand.groundOffered(player);
	}

	/**
	 * The Reaper's strike, each tick a click was taken for it ({@link #attack}): let go before the barrage's hold and it's the
	 * scythe's cut; held that long, a short cue, and let go it whirls (the server reads the ticks).
	 */
	private static void scytheTick(Minecraft minecraft, @org.jspecify.annotations.Nullable LocalPlayer player) {
		if (!scythe) {
			return;
		}
		if (player == null || minecraft.gui.screen() != null) {
			scythe = false;
			return;
		}
		if (minecraft.options.keyAttack.isDown()) {
			scytheHeld++;
			if (scytheHeld == HOLD_CUE) {
				minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
					net.minecraft.sounds.SoundEvents.WARDEN_HEARTBEAT, 0.9F, 0.5F));
			}
			return;
		}
		scythe = false;
		send(Spirits.JAB, scytheHeld, false);
	}

	/** Held this long, the Reaper's strike is its barrage (as the server's own hold, SpiritPunch's). */
	static final int HOLD_CUE = 14;

	/**
	 * A left click (spirit-stands b5, b8). A Valor-coated swing at nothing that crosses another keeper's stepped-out figure
	 * strikes it; with the spirit out in the command stance and the main hand empty, the click is the spirit's jab and your
	 * fist stays still (a block under the crosshair is still dug as ever). True takes the click.
	 */
	private static boolean attack(Minecraft minecraft, LocalPlayer player, int clicks) {
		if (minecraft.gui.screen() != null || BarrageClient.active()) {
			return false;
		}
		net.minecraft.world.phys.HitResult hit = minecraft.hitResult;
		if (hit != null && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
			return false;
		}
		if (clicks > 0 && (hit == null || hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS) && com.jaymoskingdoms.Valor.armed(player)) {
			net.minecraft.world.entity.LivingEntity keeper = figureAhead(player);
			if (keeper != null) {
				send(Spirits.STRIKE_FIGURE, keeper.getId(), false);
				player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
				return true;
			}
		}
		SpiritState state = Spirits.state(player);
		if (state == null && ReaperStand.out(player) && player.getMainHandItem().isEmpty() && SpiritStance.stance(player) == SpiritStance.COMMAND) {
			// (spirit-stands r2) the Reaper's strike: the press starts it, the hold is read each tick (scytheTick)
			if (clicks > 0 && !scythe) {
				scythe = true;
				scytheHeld = 0;
			}
			return scythe;
		}
		if (state == null || !state.out() || !player.getMainHandItem().isEmpty() || com.jaymoskingdoms.spirits.Grue.born(state)
			|| SpiritStance.effective(player, state) != SpiritStance.COMMAND) {
			return false;
		}
		if (clicks > 0) {
			send(Spirits.JAB, 0, false);
		}
		return true;
	}

	/** The keeper whose stepped-out figure is in {@code player}'s aim within reach, or null. */
	private static net.minecraft.world.entity.@org.jspecify.annotations.Nullable LivingEntity figureAhead(LocalPlayer player) {
		net.minecraft.world.phys.Vec3 eye = player.getEyePosition();
		net.minecraft.world.phys.Vec3 end = eye.add(player.getLookAngle().scale(FIGURE_REACH));
		net.minecraft.world.entity.LivingEntity best = null;
		double bestD = Double.MAX_VALUE;
		for (net.minecraft.world.entity.LivingEntity e : player.level().getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
			player.getBoundingBox().inflate(FIGURE_REACH + 1.0), e -> e != player && e.isAlive())) {
			net.minecraft.world.phys.AABB box = SpiritStance.figureBox(e);
			java.util.Optional<net.minecraft.world.phys.Vec3> at = box == null ? java.util.Optional.empty() : box.clip(eye, end);
			if (at.isPresent() && at.get().distanceToSqr(eye) < bestD) {
				bestD = at.get().distanceToSqr(eye);
				best = e;
			}
		}
		return best;
	}

	/** How far a swing reaches a figure (blocks; the server checks its own). */
	static final double FIGURE_REACH = 3.5;

	private static void advancementsOffL(Minecraft minecraft) {
		Path marker = FabricLoader.getInstance().getConfigDir().resolve(KEY_MARKER);
		if (Files.exists(marker)) {
			return;
		}
		KeyMapping advancements = minecraft.options.keyAdvancements;
		boolean moved = advancements.saveString().equals(key.saveString());
		if (moved) {
			advancements.setKey(InputConstants.UNKNOWN);
			KeyMapping.resetMapping();
			minecraft.options.save();
		}
		try {
			Files.writeString(marker, "Jaymo's Kingdoms " + (moved ? "unbound Advancements (it shared the spirit key)" : "found no clash on the spirit key")
				+ ". Delete this file to check again.\n");
		} catch (IOException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't write {}", marker, e);
		}
	}

	private static void cast(LocalPlayer player, int ticks) {
		SpiritState state = Spirits.state(player);
		Move move = state == null ? null : Spirits.selected(state);
		if (move != null) {
			long now = player.level().getGameTime();
			if (wait(move, now) <= 0L) {
				READY.put(move.id(), now + move.cooldown());
			}
		}
		send(Spirits.CAST, ticks, false);
	}

	private static void send(int action, int ticks, boolean sneak) {
		if (ClientPlayNetworking.canSend(Spirits.Key.TYPE)) {
			ClientPlayNetworking.send(new Spirits.Key(action, ticks, sneak));
		}
	}
}
