package com.jaymospowers.client.power.web;

import com.jaymospowers.api.PowerKey;
import com.jaymospowers.client.JaymosPowersClient;
import com.jaymospowers.client.PowerClient;
import com.jaymospowers.client.PowerClients;
import com.jaymospowers.core.Powers;
import com.jaymospowers.power.web.WebAnchors;
import com.jaymospowers.power.web.WebCooldowns;
import com.jaymospowers.power.web.WebNet;
import com.jaymospowers.power.web.WebPower;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import java.util.Locale;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/** Web Slinger, client side: swing physics (see {@link WebSwing}), the web lines, and the HUD. */
public final class WebPowerClient implements PowerClient {
	public static final WebPowerClient INSTANCE = new WebPowerClient();

	public final WebSwing swing = new WebSwing();
	private final WebWallRunClient wallRun = new WebWallRunClient();
	private final WebParkourClient parkour = new WebParkourClient();
	private final WebDiveRoll diveRoll = new WebDiveRoll();
	/** What the swing key would stick to right now, for the reticle (refreshed every other tick). */
	private WebAnchors.@Nullable Anchor preview;

	/** The barrage (by its start) we've already told the server we let go of. */
	private static long barrageReleased = Long.MIN_VALUE;

	/** The weapon arm's left click is held down (the symbiote gathering into the arm). */
	private static boolean morphHeld;

	private WebPowerClient() {
	}

	/** Called once from {@link com.jaymospowers.client.JaymosPowersClient}: renderers, client packets, the PowerClient. */
	public static void init() {
		// (Black Panther port, row B7) the Black Reef's drakes and Xenophage hunters
		net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(com.jaymospowers.power.web.ReefWorld.DRAKE, ReefDrakeRenderer::new);
		net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(com.jaymospowers.power.web.PaleDrake.TYPE, PaleDrakeRenderer::new);
		net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(com.jaymospowers.power.web.ReefWorld.GREAT, GreatDrakeRenderer::new);
		PallbearerClient.init();
		net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(com.jaymospowers.power.web.ReefWorld.XENOPHAGE, XenophageRenderer::new);
		net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(com.jaymospowers.power.web.PaleHound.TYPE, PaleHoundRenderer::new);
		net.minecraft.client.renderer.blockentity.BlockEntityRenderers.register(com.jaymospowers.power.web.WebSymbioteLab.ENTITY,
			com.jaymospowers.client.power.web.model.SymbioteLabRenderer::new);
		WebCutClient.register();
		WebFistsClient.register();
		WebBruteClient.register();
		WebSuitMovesClient.register();
		WebZipMarker.init();
		WebGooClient.init();
		// a Verdant or Frost-born with the suit: the plain left click is the weapon arm's, sneak + left hold the race's
		com.jaymospowers.client.power.zfighter.RaceHoldClient.powerWants(com.jaymospowers.power.web.WebMorph::usable);
		// a chunk of wall in a tendril's grip: left click swings the main one's, right click the other's; with the
		// tendrils full (two creatures, debris and a creature, two clumps), left click is a combo instead
		net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback.EVENT.register(net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE, (minecraft, player, clicks) -> {
			if (WebSymbioteClient.inputLocked()) {
				// the symbiote has the body: a click only struggles against it
				if (clicks > 0) {
					WebSymbioteClient.struggle();
				}
				return true;
			}
			if (WebBrutePose.onAttack(player, clicks)) {
				// a chunk or tree held overhead: the click throws it
				return true;
			}
			if (com.jaymospowers.power.web.WebHeldGrab.holding(player) || com.jaymospowers.power.web.WebLatch.latched(player)) {
				// something held up in the left hand: the click mauls it; latched on a mount's back: it bites (a friend
				// over the shoulders is thrown with right click instead, and left click does nothing)
				if (clicks > 0 && !com.jaymospowers.power.web.WebHeldGrab.carrying(player)) {
					ClientPlayNetworking.send(new WebNet.HeldAttack());
				}
				return true;
			}
			com.jaymospowers.power.web.WebTendrils.Grips grips = player.getAttached(com.jaymospowers.power.web.WebTendrils.GRIPS);
			if (grips != null && com.jaymospowers.power.web.WebTendrilCombos.active(player)) {
				// mid-combo: the click is swallowed
				return true;
			}
			if (clicks > 0 && grips != null) {
				int kind = com.jaymospowers.power.web.WebTendrilCombos.kind(player, null);
				net.minecraft.world.entity.LivingEntity target = null;
				if (kind < 0) {
					target = com.jaymospowers.power.web.WebTendrilCombos.crosshairTarget(player);
					kind = com.jaymospowers.power.web.WebTendrilCombos.kind(player, target);
				}
				if (kind >= 0) {
					ClientPlayNetworking.send(new com.jaymospowers.power.web.WebTendrilCombos.Attack(target == null ? -1 : target.getId()));
					return true;
				}
			}
			if (clicks > 0 && holdsChunk(player, WebNet.MAIN)) {
				ClientPlayNetworking.send(new com.jaymospowers.power.web.WebTendrils.Smash(WebNet.MAIN));
				return true;
			}
			if (clicks > 0 && isActive(player) && WebAirStrikesClient.onAttack(player, INSTANCE.swing, INSTANCE.swing.tricks())) {
				// (after the tendrils' own clicks) let go of a swing and still in the air: the click is a rising blow, a spinning strike or a dive kick
				return true;
			}
			// (a Verdant's or Frost-born's race move is sneak + left hold here: RaceHoldClient.secondary)
			if (com.jaymospowers.power.web.WebMorph.usable(player) && !com.jaymospowers.client.power.zfighter.RaceHoldClient.first(minecraft, player)
				&& (grips == null || grips.get(WebNet.MAIN) < 0 && grips.get(WebNet.OFF) < 0)) {
				// the suit, an empty hand: the arm goes out as a weapon (a block under the crosshair is still mined)
				net.minecraft.world.phys.HitResult hit = minecraft.hitResult;
				net.minecraft.world.entity.LivingEntity aimed = com.jaymospowers.power.web.WebMorph.aim(player);
				boolean block = hit != null && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK
					&& (aimed == null || hit.getLocation().distanceToSqr(player.getEyePosition()) < aimed.distanceToSqr(player.getEyePosition()));
				if (block && !player.isShiftKeyDown() && hit instanceof net.minecraft.world.phys.BlockHitResult blockHit
					&& player.level().getBlockState(blockHit.getBlockPos()).is(net.minecraft.tags.BlockTags.LOGS)
					&& hit.getLocation().distanceToSqr(player.getEyePosition()) <= com.jaymospowers.power.web.WebMorph.REACH * com.jaymospowers.power.web.WebMorph.REACH) {
					// a tree under the crosshair: the arm forms its axe on it (sneak to still mine the log by hand)
					block = false;
				}
				if (!block && clicks > 0 && !morphHeld) {
					// pressed: it gathers into the arm while held, and strikes when let go (see below)
					morphHeld = true;
					ClientPlayNetworking.send(new com.jaymospowers.power.web.WebMorph.Gather());
					return true;
				}
				if (!block || morphHeld) {
					return true;
				}
			}
			return false;
		});
		// the weapon arm: let go of the attack key and it strikes at whatever's under the crosshair then
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			LocalPlayer player = minecraft.player;
			if (!morphHeld) {
				return;
			}
			if (player == null) {
				morphHeld = false;
			} else if (!minecraft.options.keyAttack.isDown()) {
				morphHeld = false;
				// the whip-blade and the hook claw reach further (the weapon forming is synced, so it's known here)
				net.minecraft.world.entity.LivingEntity aimed = com.jaymospowers.power.web.WebMorph.aim(player,
					com.jaymospowers.power.web.WebMorph.reachNow(player));
				com.jaymospowers.power.web.WebMorph.Charge charge = player.getAttached(com.jaymospowers.power.web.WebMorph.CHARGE);
				ClientPlayNetworking.send(new com.jaymospowers.power.web.WebMorph.Strike(aimed == null ? -1 : aimed.getId()));
				if (charge == null || !charge.tendril()) {
					// on a tendril, the arm stays put: the tendril does the striking
					player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
				}
			}
		});
		// a barrage lasts while the attack key is held: let go, and it stops
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			LocalPlayer player = minecraft.player;
			com.jaymospowers.power.web.WebTendrils.Combo combo = player == null ? null : player.getAttached(com.jaymospowers.power.web.WebTendrils.COMBO);
			if (combo == null || combo.kind() != com.jaymospowers.power.web.WebTendrilCombos.BARRAGE) {
				barrageReleased = Long.MIN_VALUE;
				return;
			}
			if (!minecraft.options.keyAttack.isDown() && barrageReleased != combo.start()) {
				barrageReleased = combo.start();
				ClientPlayNetworking.send(new com.jaymospowers.power.web.WebTendrilCombos.Release());
			}
		});
		// just after a Spider-Sense dodge, the guard key (F) is a counter (and nothing else)
		ClientTickEvents.START_CLIENT_TICK.register(minecraft -> {
			LocalPlayer player = minecraft.player;
			if (!isActive(player) || minecraft.gui.screen() != null || WebSymbioteClient.inputLocked()
				|| !com.jaymospowers.power.web.WebCounter.ready(player)) {
				return;
			}
			if (com.jaymospowers.client.fight.GuardKeyClient.pressed()) {
				ClientPlayNetworking.send(new com.jaymospowers.power.web.WebCounter.Strike());
			}
		});
		// a friend over the shoulders: right click throws them (the server's HeldAttack throws a carried friend)
		ClientTickEvents.START_CLIENT_TICK.register(minecraft -> {
			LocalPlayer player = minecraft.player;
			if (player == null || minecraft.gui.screen() != null || WebSymbioteClient.inputLocked()
				|| !com.jaymospowers.power.web.WebHeldGrab.carrying(player)) {
				return;
			}
			boolean pressed = false;
			while (minecraft.options.keyUse.consumeClick()) {
				pressed = true;
			}
			minecraft.options.keyUse.setDown(false);
			if (pressed) {
				ClientPlayNetworking.send(new WebNet.HeldAttack());
			}
		});
		// a tendril holding a corpse: plain right click takes it into your arms
		ClientTickEvents.START_CLIENT_TICK.register(minecraft -> {
			LocalPlayer player = minecraft.player;
			// (any symbiote host's tendrils, web slinger or not)
			if (player == null || !isActive(player) && !com.jaymospowers.power.web.WebSymbiote.isBonded(player) && !com.jaymospowers.rig.RigOcto.out(player)
				|| minecraft.gui.screen() != null
				|| WebSymbioteClient.inputLocked() || com.jaymospowers.power.web.KitchenCompat.isCarryingCorpse(player)) {
				return;
			}
			int hand = holdsCorpse(player, WebNet.MAIN) ? WebNet.MAIN : holdsCorpse(player, WebNet.OFF) ? WebNet.OFF : -1;
			if (hand < 0) {
				return;
			}
			boolean pressed = false;
			while (minecraft.options.keyUse.consumeClick()) {
				pressed = true;
			}
			if (pressed) {
				ClientPlayNetworking.send(new com.jaymospowers.power.web.WebTendrils.CarryHeld(hand));
			}
		});
		ClientTickEvents.START_CLIENT_TICK.register(minecraft -> {
			LocalPlayer player = minecraft.player;
			// (the Octo Core's arms: right click is the throw's, RigOctoClient.throwKey)
			if (player == null || minecraft.gui.screen() != null || WebSymbioteClient.inputLocked() || !holdsChunk(player, WebNet.OFF)
				|| com.jaymospowers.power.web.WebTendrils.machine(player)) {
				return;
			}
			boolean pressed = false;
			while (minecraft.options.keyUse.consumeClick()) {
				pressed = true;
			}
			if (pressed) {
				ClientPlayNetworking.send(new com.jaymospowers.power.web.WebTendrils.Smash(WebNet.OFF));
			}
		});
		PowerClients.register(WebPower.ID, INSTANCE);
		WebSymbioteClient.init();
		WebSkimClient.init();
		WebBehemothClient.init();
		EntityRenderers.register(com.jaymospowers.power.web.WebSymbioteBlob.TYPE, WebBlobRenderer::new);
		EntityRenderers.register(WebPower.WEB_BALL, context -> new ThrownItemRenderer<>(context, 0.85F, false));
		LevelRenderEvents.COLLECT_SUBMITS.register(WebLineRenderer::render);
		WebShootersClient.init();
		WebShieldClient.init();
		WebMeetingClient.init();
		LevelRenderEvents.COLLECT_SUBMITS.register(WebSenseBolts::render);
		WebSenseGlance.init();
		// every player's arms and legs (theirs and others'), whether or not we're a web slinger ourselves
		ClientTickEvents.END_CLIENT_TICK.register(WebArms::tick);
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			// the walking tendrils' cracks fade (the server's own fade on the server)
			if (minecraft.level != null && !minecraft.isPaused()) {
				com.jaymospowers.power.web.WebCracks.tick(minecraft.level);
				// your own walking tendrils step (and crack what they grab) even when your body isn't drawn
				if (minecraft.player != null && minecraft.options.getCameraType().isFirstPerson() && !FirstPersonCompat.bodyShown()
					&& com.jaymospowers.power.web.WebSymbiote.isBonded(minecraft.player) && WebTendrilWalk.climbing(minecraft.player)) {
					WebTendrilLayer.walk(minecraft.player, 1.0F);
				}
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(WebLineRenderer::tick);
		// a line broke somewhere in sight: it leaves its spent halves behind (anyone sees them, power or not)
		ClientPlayNetworking.registerGlobalReceiver(WebNet.LineSnap.TYPE, (payload, context) -> WebSpentLines.snapped(payload));
		ClientPlayNetworking.registerGlobalReceiver(WebNet.SwingReject.TYPE, (payload, context) -> {
			if (isActive(context.player()) || com.jaymospowers.power.web.WebSymbiote.isBonded(context.player())) {
				INSTANCE.swing.rejected(context.player(), payload.hand());
			}
		});
		WebSmashClient.init();
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(WebView::tick);
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(SpiderBiteClient::tick);
		// the whip (or its pry) took both swing webs over: stop swinging on them
		ClientPlayNetworking.registerGlobalReceiver(com.jaymospowers.power.web.WebWhip.Taken.TYPE, (payload, context) -> {
			if (isActive(context.player())) {
				INSTANCE.swing.handedOver(context.player());
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(WebNet.Pull.TYPE, (payload, context) -> {
			if (isActive(context.player())) {
				INSTANCE.swing.startPull(context.player(), payload);
			}
		});
	}

	/**
	 * (0.14.3) The local web slinger is swinging, being pulled, on the wings, in a parkour move or running along a wall:
	 * freerunning ({@code FreerunClient}) stands aside.
	 */
	public static boolean parkourBusy() {
		return INSTANCE.parkour.active() || INSTANCE.wallRun.running() || INSTANCE.swing.attached() || INSTANCE.swing.pull != null
			|| INSTANCE.swing.wingsTicks != 0 || INSTANCE.swing.lineRide.active();
	}

	static boolean isActive(@Nullable LocalPlayer player) {
		return player != null && Powers.has(player, WebPower.INSTANCE);
	}

	@Override
	public net.minecraft.network.chat.@Nullable Component extraToggleName(LocalPlayer player) {
		return net.minecraft.network.chat.Component.translatable("screen.jaymospowers.toggle.web_dark_sense");
	}

	@Override
	public net.minecraft.network.chat.Component extraToggleDesc(LocalPlayer player) {
		return net.minecraft.network.chat.Component.translatable("screen.jaymospowers.toggle.web_dark_sense."
			+ (com.jaymospowers.power.web.WebDarkSense.on(player) ? "on" : "off"));
	}

	@Override
	public void extraToggle(LocalPlayer player) {
		ClientPlayNetworking.send(new com.jaymospowers.power.web.WebDarkSense.Toggle());
	}

	@Override
	public void onActiveChanged(LocalPlayer player, boolean active) {
		swing.reset();
		wallRun.reset();
		parkour.reset();
		diveRoll.reset();
		WebZipMarker.clear();
		preview = null;
		WebSymbioteClient.reset();
	}

	/** Game time the local player started charging a Web Shot (-1 when not), and when the last shot went off. */
	private long shotChargeStart = -1;
	private long shotFiredAt;
	/** The V held now is organic web's Web Dressing (Sneak + V), whose bar fills over its own time. */
	private boolean dressing;

	@Override
	public void onKey(LocalPlayer player, PowerKey key, boolean down) {
		if (player.isSpectator()) {
			return;
		}
		if (key == PowerKey.ABILITY_3) {
			long now = player.level().getGameTime();
			if (down) {
				dressing = false;
				shotChargeStart = -1;
				if (player.isShiftKeyDown()) {
					// Sneak + V: the V wheel, to load a move on V
					WebWheelScreen.open(player);
					return;
				}
				int move = com.jaymospowers.power.web.WebWheel.current(player);
				if (com.jaymospowers.power.web.WebWheel.charged(move)) {
					// out of a parry the server starts the charge half way (the special cancel): the bar does too
					shotChargeStart = now - 0L;
				} else if (move == com.jaymospowers.power.web.WebWheel.DRESS) {
					dressing = true;
					shotChargeStart = now;
				} else if (move >= 0 && move != com.jaymospowers.power.web.WebWheel.WEBLINE) {
					// a quick one (snatch, pellets, bomb): no bar, but the chip's cooldown counts from it
					shotChargeStart = Long.MAX_VALUE;
				}
			} else {
				if (shotChargeStart >= 0 && !dressing) {
					shotFiredAt = now;
				}
				shotChargeStart = -1;
				dressing = false;
			}
			return;
		}
		int hand;
		// sprinting G at something big: leap onto its back (latch, or ride and maul in the big suit); G while latched lets go
		net.minecraft.world.entity.LivingEntity latchTarget = key == PowerKey.ABILITY_2 && down && player.isSprinting()
			&& !com.jaymospowers.power.web.WebHeldGrab.holding(player) ? com.jaymospowers.power.web.WebLatch.aimed(player) : null;
		// a sneaking friend close by, with Living Armor or the big suit on: G carries them over the shoulders
		net.minecraft.world.entity.Entity friend = key == PowerKey.ABILITY_2 && down && latchTarget == null
			&& !com.jaymospowers.power.web.WebHeldGrab.holding(player) && com.jaymospowers.power.web.WebSymbiote.livingArmor(player) ? grabTarget(player) : null;
		if (friend != null && !com.jaymospowers.power.web.WebHeldGrab.canCarry(player, friend)) {
			friend = null;
		}
		if (key == PowerKey.ABILITY_2 && !down && heldGrabKey) {
			heldGrabKey = false;
			return;
		}
		if (key == PowerKey.ABILITY_2 && down && com.jaymospowers.power.web.WebLatch.latched(player)) {
			heldGrabKey = true;
			net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new WebNet.HeldSeize(-1));
			return;
		}
		if (latchTarget != null || friend != null) {
			heldGrabKey = true;
			net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new WebNet.HeldSeize((latchTarget != null ? latchTarget : friend).getId()));
			return;
		}
		// only Living Armor's tendrils grab (or theirs while they hold you off a wall); the plain suit just swings (on black ropes)
		boolean tendrils = com.jaymospowers.power.web.WebSymbiote.tendrilKeys(player);
		if (key == PowerKey.ABILITY_1) {
			hand = WebNet.MAIN;
		} else if (key == PowerKey.ABILITY_2 && (!down || tendrils || WebPower.offHandFree(player))) {
			// G is the off-hand web (it needs an empty off hand)
			hand = WebNet.OFF;
		} else {
			return;
		}
		// the big suit's rip and throw: G drops what is held, and its release is not a swing's
		if (hand == WebNet.OFF && WebBrutePose.earlyKey(player, down)) {
			return;
		}
		// (0.16.7) G with the tendrils out: the left hand takes something living close by, no bigger than a cow, or lets go
		// of what it holds (WebHeldGrab); bigger or further things fall through to the tendril's far grab below
		if (hand == WebNet.OFF && tendrils) {
			if (!down) {
				if (heldGrabKey) {
					heldGrabKey = false;
					return;
				}
			} else if (com.jaymospowers.power.web.WebHeldGrab.holding(player)) {
				heldGrabKey = true;
				net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new WebNet.HeldSeize(-1));
				return;
			} else {
				net.minecraft.world.entity.Entity close = grabTarget(player);
				if (close != null && com.jaymospowers.power.web.WebHeldGrab.canSeize(player, close)) {
					heldGrabKey = true;
					net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new WebNet.HeldSeize(close.getId()));
					return;
				}
			}
		}
		// Living Armor up: the keys are tendrils. On something grabbable, they grab it (and throw it on release)
		if (tendrils && down) {
			net.minecraft.world.entity.Entity target = grabTarget(player);
			if (target != null) {
				grabbing[hand] = true;
				net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new com.jaymospowers.power.web.WebTendrils.Grab(hand, target.getId()));
				return;
			}
			if (hand == WebNet.OFF && WebBrutePose.startKey(player)) {
				// the big suit's rip and throw, ground tear or tree lift
				return;
			}
			if (player.isShiftKeyDown() && aimedBlock(player)) {
				// sneaking at a wall or the ground: the tendril tears a chunk of it loose
				grabbing[hand] = true;
				net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
					new com.jaymospowers.power.web.WebTendrils.Grab(hand, com.jaymospowers.power.web.WebTendrils.GRAB_BLOCK));
				return;
			}
		}
		if (!down && grabbing[hand]) {
			grabbing[hand] = false;
			net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new com.jaymospowers.power.web.WebTendrils.Grab(hand, -1));
			return;
		}
		if (!isActive(player) && !tendrils && down) {
			// a symbiote host who isn't a web slinger swings on the tendrils (Andy, 2026-12-24), not on webs: only with them out
			return;
		}
		if (down) {
			swing.press(player, hand);
		} else {
			swing.releaseKey(player, hand);
		}
	}

	/** R and G held by a symbiote host's tendrils ({@link #routeHostKey}), and whether each was down last tick. */
	private static final boolean[] HOST_HELD = new boolean[2], HOST_WAS = new boolean[2];

	/**
	 * From the power keys' tick, before they're reported (as {@code FlameAvatarClient.route}): a symbiote host who isn't a
	 * web slinger (Andy: "if the symbiote attaches to you, you should still get that whole suite. just no specific web
	 * powers") has R and G as the tendrils' keys while they're out, as a web slinger does: grab, seize, throw, tear, and (Andy, 2026-12-24)
	 * swing on them.
	 * {@code physical} is whether the key is down, {@code powerHeld} whether their own power already holds it. Returns
	 * whether the tendrils hold it now (then their power is told it's up).
	 */
	public static boolean routeHostKey(LocalPlayer player, PowerKey key, boolean physical, boolean powerHeld) {
		if (key != PowerKey.ABILITY_1 && key != PowerKey.ABILITY_2) {
			return false;
		}
		int i = key == PowerKey.ABILITY_1 ? 0 : 1;
		boolean pressed = physical && !HOST_WAS[i];
		HOST_WAS[i] = physical;
		if (HOST_HELD[i]) {
			if (!physical) {
				HOST_HELD[i] = false;
				INSTANCE.onKey(player, key, false);
			}
			return HOST_HELD[i];
		}
		if (pressed && !powerHeld && !isActive(player) && !player.isSpectator() && com.jaymospowers.power.web.WebSymbiote.isBonded(player)
			&& com.jaymospowers.power.web.WebSymbiote.tendrilKeys(player)) {
			HOST_HELD[i] = true;
			INSTANCE.onKey(player, key, true);
		}
		return HOST_HELD[i];
	}

	/** Which tendril is holding something (so its key's release throws instead of ending a swing). */
	private final boolean[] grabbing = new boolean[2];
	/** G went to the left hand's grab (WebHeldGrab): its release is nothing. */
	private boolean heldGrabKey;

	/** What a tendril would grab: the creature, player, item or corpse under the crosshair, close by. */
	/** What R or G's grab would take for {@code player} (the tendrils' aim; the Octo Core's arms aim the same way). */
	public static net.minecraft.world.entity.@org.jspecify.annotations.Nullable Entity tendrilTarget(LocalPlayer player) {
		return grabTarget(player);
	}

	/** A block within a grab's reach under the crosshair, for Sneak + R or G's tear. */
	public static boolean tendrilBlock(LocalPlayer player) {
		return aimedBlock(player);
	}

	private static net.minecraft.world.entity.@org.jspecify.annotations.Nullable Entity grabTarget(LocalPlayer player) {
		net.minecraft.world.phys.Vec3 eye = player.getEyePosition();
		net.minecraft.world.phys.Vec3 look = player.getViewVector(1.0F);
		net.minecraft.world.phys.Vec3 end = eye.add(look.scale(com.jaymospowers.power.web.WebTendrils.GRAB_RANGE));
		net.minecraft.world.phys.BlockHitResult block = player.level().clip(new net.minecraft.world.level.ClipContext(eye, end,
			net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, player));
		if (block.getType() != net.minecraft.world.phys.HitResult.Type.MISS) {
			end = block.getLocation();
		}
		// a generous aim: every candidate's box is fattened up for the tendrils
		net.minecraft.world.entity.Entity best = null;
		double bestDistance = eye.distanceToSqr(end);
		for (net.minecraft.world.entity.Entity e : player.level().getEntities(player,
			player.getBoundingBox().expandTowards(look.scale(com.jaymospowers.power.web.WebTendrils.GRAB_RANGE)).inflate(GRAB_AIM_INFLATE + 1.0),
			e -> com.jaymospowers.power.web.WebTendrils.grabbable(player, e) && !holding(player, e))) {
			java.util.Optional<net.minecraft.world.phys.Vec3> at = e.getBoundingBox().inflate(GRAB_AIM_INFLATE).clip(eye, end);
			if (at.isPresent() && eye.distanceToSqr(at.get()) < bestDistance) {
				bestDistance = eye.distanceToSqr(at.get());
				best = e;
			}
		}
		return best;
	}

	/** A block within a tendril's reach under the crosshair. */
	private static boolean aimedBlock(LocalPlayer player) {
		net.minecraft.world.phys.Vec3 eye = player.getEyePosition();
		return player.level().clip(new net.minecraft.world.level.ClipContext(eye,
			eye.add(player.getViewVector(1.0F).scale(com.jaymospowers.power.web.WebTendrils.GRAB_RANGE)),
			net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, player)).getType()
			== net.minecraft.world.phys.HitResult.Type.BLOCK;
	}

	/** The chunk of wall a tendril holds (main or off), if it's holding one. */
	static boolean holdsChunk(LocalPlayer player, int hand) {
		com.jaymospowers.power.web.WebTendrils.Grips grips = player.getAttached(com.jaymospowers.power.web.WebTendrils.GRIPS);
		return grips != null && grips.get(hand) >= 0
			&& player.level().getEntity(grips.get(hand)) instanceof com.jaymospowers.core.BlockCluster;
	}

	public static boolean holdsCorpse(LocalPlayer player, int hand) {
		com.jaymospowers.power.web.WebTendrils.Grips grips = player.getAttached(com.jaymospowers.power.web.WebTendrils.GRIPS);
		return grips != null && grips.get(hand) >= 0 && player.level().getEntity(grips.get(hand)) instanceof net.minecraft.world.entity.Entity held
			&& com.jaymospowers.power.gravity.GravityPower.isCorpse(held);
	}

	private static boolean holding(LocalPlayer player, net.minecraft.world.entity.Entity e) {
		com.jaymospowers.power.web.WebTendrils.Grips grips = player.getAttached(com.jaymospowers.power.web.WebTendrils.GRIPS);
		return grips != null && (grips.right() == e.getId() || grips.left() == e.getId());
	}

	/** How much fatter things are to the tendrils' aim (blocks, each side). */
	private static final double GRAB_AIM_INFLATE = 0.7;
	/** What the tendrils would grab right now (worked out each tick, for the red crosshair). */
	private net.minecraft.world.entity.@org.jspecify.annotations.Nullable Entity grabAim;
	/** What an R/G web would stick to right now (a creature, player or corpse near the crosshair), for the lit crosshair. */
	private net.minecraft.world.entity.@org.jspecify.annotations.Nullable Entity webAim;

	/** Z: Web Zip is fired by the server; here only whether the key is held matters (letting go is the tug). */
	@Override
	public void onMode(LocalPlayer player, boolean down) {
		swing.zipKey(down);
	}

	@Override
	public void tick(Minecraft minecraft, LocalPlayer player) {
		swing.tick(minecraft, player);
		// riding a webline, and bending it to fling off (WebLineRideClient)
		swing.lineRide.tick(minecraft, player, swing);
		wallRun.tick(player, swing);
		parkour.tick(player, swing, wallRun);
		// barrel rolls in a dive after a release (WebDiveRoll), and the ring where a zip would land (WebZipMarker)
		diveRoll.tick(minecraft, player, swing);
		swing.smash.tick(player, swing);
		WebZipMarker.tick(player, swing);
		grabAim = com.jaymospowers.power.web.WebSymbiote.tendrilKeys(player) ? grabTarget(player) : null;
		webAim = grabAim != null || com.jaymospowers.power.web.WebSymbiote.tendrilKeys(player) || player.isSpectator()
			|| !JaymosPowersClient.isUnlocked(PowerKey.ABILITY_1) || swing.pull != null ? null : WebAnchors.entityTarget(player);
		WebSymbioteClient.tick(minecraft, player, swing);
		if (swing.attached() || swing.pull != null || player.isSpectator()) {
			preview = null;
		} else if (player.tickCount % 2 == 0) {
			preview = WebAnchors.find(player);
		}
	}

	/**
	 * Each tick for a symbiote host who isn't a web slinger (whose own power's ticks run instead of {@link #tick}): the
	 * symbiote's side of it still runs, or a takeover locks their keys and never steers them nor counts down, and they
	 * stand frozen till it's over. The red mark on what the tendrils would grab too, and the swing on the tendrils ({@code WebSwing#hostTick}).
	 */
	public static void hostTick(Minecraft minecraft, LocalPlayer player) {
		if (isActive(player)) {
			return;
		}
		if (!com.jaymospowers.power.web.WebSymbiote.isBonded(player)) {
			if (INSTANCE.swing.attached()) {
				// the symbiote left mid-swing: the tendril lines go with it
				INSTANCE.swing.hostTick(player);
			}
			return;
		}
		// (Andy, 2026-12-24) every host swings on the tendrils, web slinger or not
		INSTANCE.swing.hostTick(player);
		INSTANCE.swing.smash.tick(player, INSTANCE.swing);
		INSTANCE.grabAim = com.jaymospowers.power.web.WebSymbiote.tendrilKeys(player) ? grabTarget(player) : null;
		WebSymbioteClient.tick(minecraft, player, INSTANCE.swing);
	}

	// ---- HUD --------------------------------------------------------------------------------------------------------

	private static final int RETICLE_LIVE = 0xFFFFFFFF;
	private static final int RETICLE_ASSIST = 0xFFF06A72;
	private static final int RETICLE_ATTACHED = 0xFFE0303A;
	/** A creature, player or corpse an R/G web would stick to. */
	private static final int RETICLE_TARGET = 0xFFFFD040;
	/** Something the tendrils can take. */
	private static final int RETICLE_GRAB = 0xFFE02020;
	/**
	 * How far out the corner ticks sit (gui pixels): clear of the plain crosshair's arms (vanilla's reach 7 from the middle),
	 * so the two never touch (Andy's pick w1, 2026-12-19).
	 */
	static final int RETICLE_REACH = 11;

	/**
	 * Andy (2026-12-19, "the crosshair with web is too busy"; picks w1 to w3): Web's mark is one thing, the four corner ticks
	 * round your usual crosshair, and what it means is told by their colour alone: white a web anchor in reach, pink an
	 * assisted one, red while a web holds (a swing or a pull), gold a creature, player or corpse an R or G web would stick
	 * to, and red one the tendrils would grab. No diamond and no second cross on top any more. On foot the anchor's white
	 * and pink show only while a web key (R, G, V, or Z) is held; gold and red show on foot too. None of it in combat mode
	 * (pick c5), nor while you're downed, out cold or carried.
	 */
	private int reticleColour(LocalPlayer player) {
		if (!reticleUp(player)) {
			return 0;
		}
		if (grabAim != null) {
			return RETICLE_GRAB;
		}
		if (webAim != null) {
			return RETICLE_TARGET;
		}
		if (swing.attached() || swing.pull != null) {
			return RETICLE_ATTACHED;
		}
		if (preview == null || player.onGround() && !webKeyHeld()) {
			return 0;
		}
		return preview.assisted() ? RETICLE_ASSIST : RETICLE_LIVE;
	}

	/** Whether any of Web's marks can show: out of combat mode, and not downed, knocked out, fainted or carried. */
	private static boolean reticleUp(LocalPlayer player) {
		return !com.jaymospowers.client.fight.FightModeClient.active() && !com.jaymospowers.core.wounds.Downed.isDowned(player)
			&& com.jaymospowers.core.wounds.Downed.awake(player) && !com.jaymospowers.core.wounds.Fainting.is(player)
			&& !com.jaymospowers.core.Carry.isCarried(player);
	}

	/** A web key held: R or G (the webs), V (the loaded move) or Z (the zip). */
	private static boolean webKeyHeld() {
		net.minecraft.client.KeyMapping mode = JaymosPowersClient.modeKey();
		return JaymosPowersClient.keyMapping(PowerKey.ABILITY_1).isDown() || JaymosPowersClient.keyMapping(PowerKey.ABILITY_2).isDown()
			|| JaymosPowersClient.keyMapping(PowerKey.ABILITY_3).isDown() || mode != null && mode.isDown();
	}

	/**
	 * Whether Web's ticks are gold or red now (a creature in a web's reach, or one the tendrils would grab): the action hint
	 * beside the crosshair ({@code ContextHints}) stands aside then (Andy's pick w4, 2026-12-19).
	 */
	public static boolean ticksLit(@Nullable LocalPlayer player) {
		if (player == null || INSTANCE.grabAim == null && (INSTANCE.webAim == null || !isActive(player))) {
			return false;
		}
		return reticleUp(player) && (isActive(player) || com.jaymospowers.power.web.WebSymbiote.isBonded(player));
	}

	/** The four corner ticks round the middle, in {@code color}. */
	private static void ticks(GuiGraphicsExtractor graphics, int color) {
		int cx = graphics.guiWidth() / 2, cy = graphics.guiHeight() / 2, r = RETICLE_REACH;
		corner(graphics, cx - r, cy - r, 1, 1, color);
		corner(graphics, cx + r, cy - r, -1, 1, color);
		corner(graphics, cx - r, cy + r, 1, -1, color);
		corner(graphics, cx + r, cy + r, -1, -1, color);
	}

	/**
	 * The HUD for a symbiote host who isn't a web slinger ({@link #hostTick}): a takeover's dark and its struggle bar,
	 * the fight for the suit, and the red mark on what the tendrils would grab.
	 */
	public static void hostHud(GuiGraphicsExtractor graphics, LocalPlayer player) {
		if (isActive(player) || !com.jaymospowers.power.web.WebSymbiote.isBonded(player)) {
			return;
		}
		if (INSTANCE.grabAim != null && reticleUp(player)) {
			ticks(graphics, RETICLE_GRAB);
		}
		WebSymbioteClient.renderHud(graphics, player);
	}

	@Override
	public void renderHud(GuiGraphicsExtractor graphics, DeltaTracker delta, LocalPlayer player) {
		Minecraft minecraft = Minecraft.getInstance();

		// Web's mark: the four corner ticks round the crosshair, their colour saying what a web would do (reticleColour)
		int color = reticleColour(player);
		if (color != 0) {
			ticks(graphics, color);
		}

		// cooldown chips right of the hotbar (same corner and style as Wind Control's)
		WebCooldowns cooldowns = player.getAttached(WebPower.COOLDOWNS);
		if (cooldowns == null) {
			cooldowns = WebCooldowns.NONE;
		}
		long now = player.level().getGameTime();
		Font font = minecraft.font;
		int width = graphics.guiWidth();
		int height = graphics.guiHeight();
		WebSymbioteClient.renderHud(graphics, player);
		WebFuryClient.renderHud(graphics, player);
		WebSkimClient.renderHud(graphics, player);
		WebSenseBolts.renderHud(graphics, player);
		// the ascended ability (Web Strike) joins the end of the row once you have it
		boolean ascended = com.jaymospowers.core.Fate.isAscended(player);
		int chips = ascended ? 6 : 5;
		int total = CHIP * chips + CHIP_GAP * (chips - 1);
		// (HUD rework) the right dock's power block: its bottom edge
		int[] dock = com.jaymospowers.client.hud.PowerDock.origin(CHIP);
		int x = dock[0];
		int y = dock[1];
		// web wings (hold Jump in mid-air): lit while spread, shaded through their cooldown
		wingsChip(graphics, font, minecraft, x, y);
		x += CHIP + CHIP_GAP;
		// G: the off-hand web (no cooldown; lit while it's out, dimmed while the off hand is full)
		chip(graphics, font, x, y, PowerKey.ABILITY_2, Items.STRING, 0L, 1);
		if (swing.strands[WebNet.OFF].attached) {
			graphics.fill(x + 1, y + CHIP - 3, x + CHIP - 1, y + CHIP - 1, 0xFF000000 | CHIP_COLOR);
		} else if (!WebPower.offHandFree(player)) {
			graphics.fill(x + 1, y + 1, x + CHIP - 1, y + CHIP - 1, 0x90000000);
		}
		// Z: Web Zip, at the end of the row (then C, once ascended)
		zipChip(graphics, font, x + (CHIP + CHIP_GAP) * 3, y, cooldowns.zip() - now, com.jaymospowers.power.web.WebSymbiote.zipCooldown(player));
		if (ascended) {
			Long ready = player.getAttached(com.jaymospowers.power.web.WebAscension.STRIKE_READY);
			strikeChip(graphics, font, x + (CHIP + CHIP_GAP) * 4, y, ready == null ? 0L : ready - now);
		}
		// V: the move loaded from the V wheel (Sneak + V) shows on its chip
		chip(graphics, font, x + CHIP + CHIP_GAP, y, PowerKey.ABILITY_3, WebWheelScreen.icon(com.jaymospowers.power.web.WebWheel.current(player)),
			cooldowns.shot() - now, (int)Math.max(1L, cooldowns.shot() - shotFiredAt));
		if (shotChargeStart >= 0 && shotChargeStart != Long.MAX_VALUE && (dressing || now >= cooldowns.shot())) {
			// charging (or packing a Web Dressing on organic web): a bar fills under the chip, flashing when full
			float charge = Math.min(1.0F, (now - shotChargeStart) / (float)(dressing ? com.jaymospowers.power.web.WebOrganic.DRESS_TICKS : WebPower.SHOT_CHARGE_TICKS));
			int bx = x + CHIP + CHIP_GAP;
			int barColor = charge >= 1.0F && (now / 3) % 2 == 0 ? 0xFFFFFFFF : 0xFF000000 | CHIP_COLOR;
			graphics.fill(bx + 1, y + CHIP - 3, bx + 1 + Math.round((CHIP - 2) * charge), y + CHIP - 1, barColor);
		}
		chip(graphics, font, x + (CHIP + CHIP_GAP) * 2, y, PowerKey.ABILITY_4, Items.LEAD, cooldowns.yank() - now, WebPower.YANK_COOLDOWN);
		if (player.getAttached(WebPower.TETHER) != null) {
			// holding something on the line
			int bx = x + (CHIP + CHIP_GAP) * 2;
			graphics.fill(bx + 1, y + CHIP - 3, bx + CHIP - 1, y + CHIP - 1, 0xFF000000 | CHIP_COLOR);
		}
		// (0.12.3) web shooters' fluid: on the end of the row, or above its start if the row reaches the screen's edge
		int gaugeX = x - CHIP - CHIP_GAP + total + CHIP_GAP;
		int gaugeY = y;
		if (gaugeX + CHIP > width - 2) {
			gaugeX = x - CHIP - CHIP_GAP;
			gaugeY = y - CHIP - CHIP_GAP;
		}
		WebShootersClient.renderHud(graphics, font, player, gaugeX, gaugeY, CHIP, CHIP_COLOR);
	}

	/** Web Strike's chip (the ascended ability, on the ultimate key). */
	private static void strikeChip(GuiGraphicsExtractor graphics, Font font, int x, int y, long left) {
		String label = font.plainSubstrByWidth(JaymosPowersClient.ultimateKey().getTranslatedKeyMessage().getString(), CHIP - 2);
		boolean ready = left <= 0;
		graphics.fill(x, y, x + CHIP, y + CHIP, 0x90000000);
		graphics.outline(x, y, CHIP, CHIP, ready ? 0xFFFFD040 : 0xA0505050);
		graphics.item(new ItemStack(Items.LEATHER_BOOTS), x + 2, y + 2);
		if (!ready) {
			int shade = (int)Math.ceil(16 * Math.min(1.0, left / (double)com.jaymospowers.power.web.WebAscension.STRIKE_COOLDOWN));
			graphics.fill(x + 2, y + 2 + 16 - shade, x + 18, y + 18, 0xB0000000);
			String seconds = String.format(Locale.ROOT, "%.1f", left / 20.0);
			graphics.text(font, seconds, x + CHIP / 2 - font.width(seconds) / 2, y + 4, 0xFFFFFFFF);
		}
		graphics.text(font, label, x + CHIP - 1 - font.width(label), y + CHIP - 8, ready ? 0xFFFFFFFF : 0xFF909090);
	}

	/** Web Zip's chip: its own key, unlocked along with G. */
	private static void zipChip(GuiGraphicsExtractor graphics, Font font, int x, int y, long left, int totalTicks) {
		String label = font.plainSubstrByWidth(JaymosPowersClient.modeKey().getTranslatedKeyMessage().getString(), CHIP - 2);
		if (!JaymosPowersClient.isUnlocked(PowerKey.ABILITY_2)) {
			graphics.fill(x, y, x + CHIP, y + CHIP, 0xB0000000);
			graphics.outline(x, y, CHIP, CHIP, 0x60505050);
			graphics.text(font, label, x + CHIP - 1 - font.width(label), y + CHIP - 8, 0xFF505050);
			return;
		}
		boolean ready = left <= 0;
		graphics.fill(x, y, x + CHIP, y + CHIP, 0x90000000);
		graphics.outline(x, y, CHIP, CHIP, ready ? 0xFF000000 | CHIP_COLOR : 0xA0505050);
		graphics.item(new ItemStack(Items.FISHING_ROD), x + 2, y + 2);
		if (!ready) {
			int shade = (int)Math.ceil(16 * Math.min(1.0, left / (double)Math.max(1, totalTicks)));
			graphics.fill(x + 2, y + 2 + 16 - shade, x + 18, y + 18, 0xB0000000);
			String seconds = String.format(Locale.ROOT, "%.1f", left / 20.0);
			graphics.text(font, seconds, x + CHIP / 2 - font.width(seconds) / 2, y + 4, 0xFFFFFFFF);
		}
		graphics.text(font, label, x + CHIP - 1 - font.width(label), y + CHIP - 8, ready ? 0xFFFFFFFF : 0xFF909090);
	}

	private void wingsChip(GuiGraphicsExtractor graphics, Font font, Minecraft minecraft, int x, int y) {
		boolean open = swing.wingsTicks > 0;
		boolean cooling = false;
		graphics.fill(x, y, x + CHIP, y + CHIP, 0x90000000);
		graphics.outline(x, y, CHIP, CHIP, 0xFF000000 | CHIP_COLOR);
		graphics.item(new ItemStack(Items.PHANTOM_MEMBRANE), x + 2, y + 2);
		if (open) {
			int w = CHIP - 2;
			graphics.fill(x + 1, y + CHIP - 3, x + 1 + w, y + CHIP - 1, 0xFF000000 | CHIP_COLOR);
		}
		String label = font.plainSubstrByWidth(minecraft.options.keyJump.getTranslatedKeyMessage().getString(), CHIP - 2);
		graphics.text(font, label, x + CHIP - 1 - font.width(label), y + CHIP - 8, cooling ? 0xFF909090 : 0xFFFFFFFF);
	}

	private static final int CHIP = 20;
	private static final int CHIP_GAP = 2;
	private static final int CHIP_COLOR = 0xE0303A;

	private static void corner(GuiGraphicsExtractor graphics, int x, int y, int dx, int dy, int color) {
		// an L of two 3px arms from the pixel (x, y), pointing along dx and dy
		int x0 = dx > 0 ? x : x - 2;
		int y0 = dy > 0 ? y : y - 2;
		graphics.fill(x0, y, x0 + 3, y + 1, color);
		graphics.fill(x, y0, x + 1, y0 + 3, color);
	}

	private static void chip(GuiGraphicsExtractor graphics, Font font, int x, int y, PowerKey key, Item icon, long left, int total) {
		if (!JaymosPowersClient.isUnlocked(key)) {
			// not mastered yet: an empty dark slot with just the key
			graphics.fill(x, y, x + CHIP, y + CHIP, 0xB0000000);
			graphics.outline(x, y, CHIP, CHIP, 0x60505050);
			String label = font.plainSubstrByWidth(JaymosPowersClient.keyMapping(key).getTranslatedKeyMessage().getString(), CHIP - 2);
			graphics.text(font, label, x + CHIP - 1 - font.width(label), y + CHIP - 8, 0xFF505050);
			return;
		}
		boolean ready = left <= 0;
		graphics.fill(x, y, x + CHIP, y + CHIP, 0x90000000);
		graphics.outline(x, y, CHIP, CHIP, ready ? 0xFF000000 | CHIP_COLOR : 0xA0505050);
		graphics.item(new ItemStack(icon), x + 2, y + 2);
		if (!ready) {
			int shade = (int)Math.ceil(16 * Math.min(1.0, left / (double)total));
			graphics.fill(x + 2, y + 2 + 16 - shade, x + 18, y + 18, 0xB0000000);
			String seconds = left >= 200 ? Long.toString((left + 19) / 20) : String.format(Locale.ROOT, "%.1f", left / 20.0);
			graphics.text(font, seconds, x + CHIP / 2 - font.width(seconds) / 2, y + 4, 0xFFFFFFFF);
		}
		// the bound key, bottom-right like an item count
		String label = font.plainSubstrByWidth(JaymosPowersClient.keyMapping(key).getTranslatedKeyMessage().getString(), CHIP - 2);
		graphics.text(font, label, x + CHIP - 1 - font.width(label), y + CHIP - 8, ready ? 0xFFFFFFFF : 0xFF909090);
	}
}
