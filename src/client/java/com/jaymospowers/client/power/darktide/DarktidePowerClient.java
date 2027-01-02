package com.jaymospowers.client.power.darktide;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.JaymosPowersClient;
import com.jaymospowers.client.PowerClient;
import com.jaymospowers.client.PowerClients;
import com.jaymospowers.power.darktide.DarktideMove;
import com.jaymospowers.power.darktide.DarktideNet;
import com.jaymospowers.power.darktide.DarktidePower;
import com.jaymospowers.power.darktide.DarktideState;
import com.jaymospowers.power.darktide.DarktideStatus;
import com.jaymospowers.power.darktide.DarktideWeapons;
import com.jaymospowers.power.web.WebSymbiote;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import org.jspecify.annotations.Nullable;

/**
 * Darktide's client half: the guard (right click held, sent to the server), the Power Skill key X for Gedan (taken
 * before the symbiote's menu sees it, the way Wind takes it for the Tempest Kick), C while Darktide's own corruption
 * holds before ascending (Drown: the core only forwards C for ascended or Fate-corrupted powers), and the HUD. Effects and poses everyone sees are in {@link DarktideFx}
 * and {@link DarktidePose}.
 */
public final class DarktidePowerClient implements PowerClient {
	/** The power skill key's mapping (registered in {@code WebSymbioteClient}). */
	private static final String SKILL_KEY = "key.jaymospowers.web_symbiote";

	private static @Nullable KeyMapping skillKey;
	private static boolean skillWasDown;
	private static boolean guardWasUp;
	private static boolean nightWasDown;
	private static int strongTicks;
	private static boolean strongSent;
	private static boolean detonateWasDown;
	private static int surfHoldTicks;
	private static boolean surfSent;

	/** Whether Darktide is currently charging its hold-LMB strong attack (the string stands aside). */
	public static boolean holdingStrong() {
		return strongSent;
	}

	private DarktidePowerClient() {
	}

	public static void init() {
		PowerClients.register(DarktidePower.ID, new DarktidePowerClient());
		ClientTickEvents.START_CLIENT_TICK.register(DarktidePowerClient::skillInput);
		ClientPlayNetworking.registerGlobalReceiver(DarktideNet.Fx.TYPE, (payload, context) -> DarktideFx.receive(payload));
		// the soul menu (sprint + Z)
		DarktideSoulScreen.register();
		HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS, JaymosPowers.id("darktide_fx"), DarktideFx::renderOverlay);
		ClientTickEvents.END_CLIENT_TICK.register(DarktideFx::tick);
		net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.COLLECT_SUBMITS.register(DarktideFx::renderWorld);
		DarktideMirrorClient.init();
		DarktideUnderClient.init();
		DarktideWaterClient.init();
		DarktideEyes.register();
	}

	static boolean isActive(LocalPlayer player) {
		return DarktidePower.has(player);
	}

	static @Nullable KeyMapping skillKey(Minecraft minecraft) {
		if (skillKey == null) {
			for (KeyMapping mapping : minecraft.options.keyMappings) {
				if (SKILL_KEY.equals(mapping.getName())) {
					skillKey = mapping;
					break;
				}
			}
		}
		return skillKey;
	}

	/** X for a Darktide user: Gedan's hold and release. Its presses are taken here so the symbiote's menu never opens. */
	private static void skillInput(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		KeyMapping mapping = skillKey(minecraft);
		if (mapping == null || player == null || !isActive(player) || WebSymbiote.isBonded(player)) {
			skillWasDown = false;
			return;
		}
		while (mapping.consumeClick()) {
			// taken
		}
		boolean down = mapping.isDown() && minecraft.gui.screen() == null && !player.isSpectator();
		if (down != skillWasDown) {
			skillWasDown = down;
			ClientPlayNetworking.send(new DarktideNet.Skill(down));
		}
	}

	/** Whether the local player is rooted (stunned, holding the Gedan stance, rising as a shade or taking shadows in). */
	public static boolean inputLocked() {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) {
			return false;
		}
		if (DarktideStatus.stunned(player)) {
			return true;
		}
		DarktideState.Move move = DarktideMove.current(player);
		return move != null && (move.kind() == DarktideMove.STANCE || move.kind() == DarktideMove.STILLWATER || move.kind() == DarktideMove.FLURRY
			|| move.kind() == DarktideMove.GO_UNDER || move.kind() == DarktideMove.RISE || move.kind() == DarktideMove.ABSORB);
	}

	@Override
	public void tick(Minecraft minecraft, LocalPlayer player) {
		// the guard: the guard key (F) held, with hands that can guard (Andy, 2026-11-28: blocking on F)
		boolean guard = com.jaymospowers.client.fight.GuardKeyClient.down() && minecraft.gui.screen() == null && !player.isSpectator()
			&& DarktideWeapons.canGuard(player) && !(player.isShiftKeyDown() && DarktideWeapons.isKnife(player.getMainHandItem()));
		if (guard != guardWasUp) {
			guardWasUp = guard;
			ClientPlayNetworking.send(new DarktideNet.Guard(guard));
		}
		// F + LMB while guarding detonates Ink Marks (F + RMB stays kick)
		boolean detonateDown = guard && minecraft.options.keyAttack.isDown();
		if (detonateDown && !detonateWasDown) {
			while (minecraft.options.keyAttack.consumeClick()) {
				// taken for mark detonation
			}
			ClientPlayNetworking.send(new DarktideNet.Detonate());
		}
		detonateWasDown = detonateDown;

		// Hold LMB (>= 7 ticks) without guard: strong attack (Dark Strike / Pounce / Water Beam)
		boolean canStrong = !guard && minecraft.gui.screen() == null && !player.isSpectator() && player.isAlive()
			&& (DarktideWeapons.canGuard(player) || DarktideState.hud(player).arms() == DarktideState.ARMS_FISTS)
			&& !(minecraft.hitResult instanceof net.minecraft.world.phys.BlockHitResult bhr
				&& bhr.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK
				&& DarktideWeapons.kit(player) == DarktideWeapons.Kit.UNARMED);
		if (canStrong && minecraft.options.keyAttack.isDown()) {
			if (++strongTicks >= 7 && !strongSent) {
				strongSent = true;
				ClientPlayNetworking.send(new DarktideNet.Strong(true));
			}
		} else {
			strongTicks = 0;
			if (strongSent) {
				strongSent = false;
				ClientPlayNetworking.send(new DarktideNet.Strong(false));
			}
		}

		// Sprint + hold Space (>= 6 ticks): Surf
		boolean wantsSurf = minecraft.gui.screen() == null && !player.isSpectator() && player.isAlive()
			&& !player.isShiftKeyDown() && !player.getAbilities().flying
			&& player.isSprinting() && minecraft.options.keyJump.isDown()
			&& com.jaymospowers.core.Mastery.isUnlocked(player, com.jaymospowers.api.PowerKey.ABILITY_2);
		if (wantsSurf) {
			if (++surfHoldTicks >= 6 && !surfSent) {
				surfSent = true;
				ClientPlayNetworking.send(new DarktideNet.Surf(true));
			}
		} else {
			surfHoldTicks = 0;
			if (surfSent) {
				surfSent = false;
				ClientPlayNetworking.send(new DarktideNet.Surf(false));
			}
		}

		// C in the Drowned Dark when the core doesn't forward it (not ascended, not Fate-corrupted): Drown
		boolean night = !DarktidePower.coreRoutesUltimate(player) && DarktidePower.corrupted(player) && minecraft.gui.screen() == null
			&& JaymosPowersClient.ultimateKey().isDown();
		if (night != nightWasDown) {
			nightWasDown = night;
			ClientPlayNetworking.send(new DarktideNet.NightKey(night));
		}
	}

	@Override
	public void renderHud(GuiGraphicsExtractor graphics, DeltaTracker delta, LocalPlayer player) {
		DarktideHud.render(graphics, delta, player);
	}

	@Override
	public void onActiveChanged(LocalPlayer player, boolean active) {
		if (guardWasUp) {
			guardWasUp = false;
			ClientPlayNetworking.send(new DarktideNet.Guard(false));
		}
		if (strongSent) {
			strongSent = false;
			ClientPlayNetworking.send(new DarktideNet.Strong(false));
		}
		if (surfSent) {
			surfSent = false;
			ClientPlayNetworking.send(new DarktideNet.Surf(false));
		}
		strongTicks = 0;
		surfHoldTicks = 0;
		detonateWasDown = false;
		skillWasDown = false;
		nightWasDown = false;
	}
}
