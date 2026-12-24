package com.jaymospowers.client.power.nanite;

import com.jaymospowers.power.nanite.Txt;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.ChatFormatting;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import java.util.function.Consumer;
import com.jaymospowers.client.power.nanite.cloud.CloudRegistry;
import com.jaymospowers.client.power.nanite.cloud.FormClock;
import com.jaymospowers.power.nanite.form.BodyText;
import com.jaymospowers.power.nanite.form.ClimbRules;
import com.jaymospowers.power.nanite.form.FormRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import com.jaymospowers.client.power.nanite.look.TileTextures;
import com.jaymospowers.client.power.nanite.voxel.VoxelLevels;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Input;
import net.minecraft.network.chat.Component;

/**
 * Client entry point. Registers the /nano chat command:
 *   /nano                        show what's on
 *   /nano menu                   the powers and settings screen (also its key, I, and the H menu's tab)
 *   /nano on|off                 the cube look (only on your screen)
 *   /nano shimmer|hands|armor on|off
 *   /nano glow on|off            the nanites' light (between the cubes, sparks, shockwaves, trails)
 *   /nano climbview on|off       climbing in first person, the view eases back so you can see yourself crawl
 *   /nano detail on|off          the machined look of each cube up close
 *   /nano fill 0.5-1             how much of each slot a cube fills (1 = no gaps)
 *   /nano powers                 list the powers and whether each is on
 *   /nano power <name> on|off    switch a power (all, block, boat, glider, cushion, squeeze)
 *   /nano expel                  take your nanites back out (they return as an item)
 *   /nano mannequins on|off      draw mannequins as cubes too
 *   /nano say <text>             your body spells it out in giant letters above you for a few seconds
 *   /nano emote <picture>        the same with a picture (heart, smile, star, or your own face)
 */
public class NaniteBodyClient implements ClientModInitializer {
	@SuppressWarnings({"unchecked", "rawtypes"})
	private static net.minecraft.client.renderer.entity.layers.RenderLayer naniteLayer(final net.minecraft.client.renderer.entity.LivingEntityRenderer living) {
		return new com.jaymospowers.client.power.nanite.look.NaniteMobLayer(living);
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static net.minecraft.client.renderer.entity.layers.RenderLayer swallowedLayer(final net.minecraft.client.renderer.entity.SlimeRenderer slime) {
		return new com.jaymospowers.client.power.nanite.look.SwallowedLook((net.minecraft.client.renderer.entity.RenderLayerParent) slime);
	}

	@Override
	public void onInitializeClient() {
		com.jaymospowers.client.power.nanite.cloud.CloudCapture.register();
		FormRules.clientHasPowers = NanoInput::worldHasMod;
		com.jaymospowers.power.nanite.form.SwarmRules.clientLatticeRide = com.jaymospowers.client.power.nanite.look.LatticeRide::travel;
		ClimbRules.clientInput = player -> player instanceof LocalPlayer local ? local.input.keyPresses : Input.EMPTY;
		RubberShapesClient.register();
		NanoSettings.load();
		// Tock: a scan pulse asked for in chat, or a tip card on a power the first time it's useful
		ClientPlayNetworking.registerGlobalReceiver(NanoPayloads.TockOrder.TYPE, (payload, context) -> {
			if (payload.what() == NanoPayloads.TockOrder.SCAN) {
				if (com.jaymospowers.client.power.nanite.look.ScanPulse.ready()) {
					com.jaymospowers.client.power.nanite.look.ScanPulse.start(context.client());
				}
			} else if (payload.what() == NanoPayloads.TockOrder.TEACH) {
				for (PowerGuide.Power power : PowerGuide.everyPower()) {
					if (power.bit() == payload.arg()) {
						com.jaymospowers.client.hud.TipCard.show(net.minecraft.network.chat.Component.translatable("tock.jaymosnanites.teach.title", power.name()),
							net.minecraft.network.chat.Component.translatable("tock.jaymosnanites.teach").append(" ").append(power.how()));
						break;
					}
				}
			} else if (payload.what() == NanoPayloads.TockOrder.OPENED) {
				// (Andy's nanite pick B5) a power opened while Tock sleeps (a Swarm who hasn't met the Tinkerer): the card alone
				for (PowerGuide.Power power : PowerGuide.everyPower()) {
					if (power.bit() == payload.arg()) {
						com.jaymospowers.client.hud.TipCard.show(net.minecraft.network.chat.Component.literal(power.name()),
							net.minecraft.network.chat.Component.literal(power.how()));
						break;
					}
				}
			}
		});
		// a nanite spider's strand (see StrandLook)
		ClientPlayNetworking.registerGlobalReceiver(NanoPayloads.Strand.TYPE, (payload, context) -> com.jaymospowers.client.power.nanite.look.StrandLook.receive(payload));
		ClientPlayNetworking.registerGlobalReceiver(NanoPayloads.SwarmFx.TYPE, (payload, context) -> com.jaymospowers.client.power.nanite.look.SwarmShotLook.receive(payload));
		ClientPlayNetworking.registerGlobalReceiver(NanoPayloads.InsideFx.TYPE, (payload, context) -> com.jaymospowers.client.power.nanite.look.TakeLook.receive(payload));
		// where home is, with each scan, and what's after you, for the visor's threat arrows
		ClientPlayNetworking.registerGlobalReceiver(NanoPayloads.Home.TYPE, (payload, context) -> com.jaymospowers.client.power.nanite.look.ScanPulse.home(payload));
		ClientPlayNetworking.registerGlobalReceiver(NanoPayloads.Threats.TYPE, (payload, context) ->
			com.jaymospowers.client.power.nanite.look.ThreatArrows.receive(payload.ids()));
		// drops coming to you, and junk eaten
		ClientPlayNetworking.registerGlobalReceiver(NanoPayloads.Pull.TYPE, (payload, context) -> com.jaymospowers.client.power.nanite.look.PullLook.receive(payload));
		ClientPlayNetworking.registerGlobalReceiver(NanoPayloads.JunkAte.TYPE, (payload, context) -> com.jaymospowers.client.power.nanite.pickup.PickupScreen.ate(payload));
		// the grapple arm on a mob: what each player's arm has hold of (see GrappleLook)
		ClientPlayNetworking.registerGlobalReceiver(NanoPayloads.YankArm.TYPE, (payload, context) ->
			com.jaymospowers.client.power.nanite.look.GrappleLook.yank(payload.playerId(), payload.entityId(), payload.start()));
		ClientPlayNetworking.registerGlobalReceiver(NanoPayloads.Firework.TYPE, (payload, context) -> com.jaymospowers.client.power.nanite.look.FireworkLook.receive(payload));
		ClientPlayNetworking.registerGlobalReceiver(NanoPayloads.UpgradeFx.TYPE, (payload, context) -> com.jaymospowers.client.power.nanite.look.UpgradeLook.receive(payload));
		ClientPlayNetworking.registerGlobalReceiver(NanoPayloads.Splat.TYPE, (payload, context) ->
			CloudRegistry.splat(payload.entityId(), payload.speed(), payload.dirX(), payload.dirZ()));
		// an arrow slipping through someone (ArrowRules): the hole in their cubes. Your own game sees an arrow reach someone the
		// moment it does, so the hole opens right then, not when the world says so
		ClientPlayNetworking.registerGlobalReceiver(NanoPayloads.ArrowThrough.TYPE, (payload, context) ->
			CloudRegistry.part(payload.entityId(), payload.arrowId(), payload.x(), payload.y(), payload.z(), payload.dirX(), payload.dirY(), payload.dirZ()));
		com.jaymospowers.power.nanite.form.ArrowRules.clientParted = (player, arrow, at) -> {
			final net.minecraft.world.phys.Vec3 way = arrow.getDeltaMovement();
			CloudRegistry.part(player.getId(), arrow.getId(), at.x, at.y, at.z, (float) way.x, (float) way.y, (float) way.z);
		};
		ClientPlayNetworking.registerGlobalReceiver(NanoPayloads.LavaShell.TYPE, (payload, context) ->
			com.jaymospowers.client.power.nanite.look.LavaShellLook.receive(payload));
		ClientPlayNetworking.registerGlobalReceiver(NanoPayloads.Blast.TYPE, (payload, context) ->
			com.jaymospowers.client.power.nanite.look.KineticLook.blast(payload.entityId(), payload.power(), payload.reach(), payload.spread(), payload.flame()));
		// the powers this world has switched off for everyone (forgotten on leaving it)
		ClientPlayNetworking.registerGlobalReceiver(NanoPayloads.WorldOff.TYPE, (payload, context) -> {
			com.jaymospowers.power.nanite.form.WorldPowers.off = payload.off();
			com.jaymospowers.power.nanite.form.WorldPowers.setFlags(payload.flags());
		});

		net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			com.jaymospowers.client.power.nanite.seed.SeedClient.clear();
			com.jaymospowers.client.power.nanite.seed.SeedLook.clear();
			com.jaymospowers.client.power.nanite.seed.MassSwarms.clear();
			com.jaymospowers.client.power.nanite.look.Dust.clear();
			com.jaymospowers.client.power.nanite.look.GrabLook.clear();
			com.jaymospowers.client.power.nanite.look.GrappleLook.forgetYanks();
			com.jaymospowers.client.power.nanite.look.SoakLook.clear();
			com.jaymospowers.client.power.nanite.look.SuitSealClient.clear();
			com.jaymospowers.client.power.nanite.world.FlowEvents.clear();
			com.jaymospowers.client.power.nanite.gadget.CoolLight.clear();
			com.jaymospowers.client.power.nanite.look.StrandLook.clear();
			com.jaymospowers.client.power.nanite.look.HorizonMarks.clear();
			com.jaymospowers.client.power.nanite.look.ThreatArrows.clear();
			com.jaymospowers.client.power.nanite.look.PullLook.clear();
			com.jaymospowers.client.power.nanite.pickup.PickupScreen.clear();
			com.jaymospowers.client.power.nanite.look.ScanPulse.clear();
			com.jaymospowers.client.power.nanite.look.SuitHud.forgetBiome();
			com.jaymospowers.client.power.nanite.look.FootstepLook.clear();
			com.jaymospowers.client.power.nanite.look.UpgradeLook.clear();
			com.jaymospowers.client.power.nanite.look.TakeLook.clear();
			com.jaymospowers.client.power.nanite.look.FireworkLook.clear();
			com.jaymospowers.client.power.nanite.look.LavaShellLook.clear();
			com.jaymospowers.client.power.nanite.look.SwarmShotLook.clear();
			com.jaymospowers.power.nanite.form.WorldPowers.off = 0;
			com.jaymospowers.power.nanite.form.WorldPowers.setFlags(0);
		});
		ClientPlayNetworking.registerGlobalReceiver(NanoPayloads.Soak.TYPE, (payload, context) ->
			com.jaymospowers.client.power.nanite.look.SoakLook.start(payload.playerId(), payload.mainHand()));
		ClientPlayNetworking.registerGlobalReceiver(NanoPayloads.Grab.TYPE, (payload, context) ->
			com.jaymospowers.client.power.nanite.look.GrabLook.start(payload.playerId(), new net.minecraft.world.phys.Vec3(payload.x(), payload.y(), payload.z()),
				payload.items()));
		// (Andy's nanite suit picks v1, a1) a swarm spilling into or out of a Nanite Chamber or a pod
		ClientPlayNetworking.registerGlobalReceiver(NanoPayloads.Spill.TYPE, (payload, context) ->
			com.jaymospowers.client.power.nanite.look.DecoyStream.start(payload.entityId(), payload.x(), payload.y(), payload.z(), false, payload.into()));
		// (Andy's nanite suit pick a4) "take me home": Tock's course, flown by the thrusters (ThrustRules)
		ClientPlayNetworking.registerGlobalReceiver(com.jaymospowers.power.nanite.tock.TockPilot.Course.TYPE,
			(payload, context) -> com.jaymospowers.power.nanite.tock.TockPilot.course = payload.to().orElse(null));
		com.jaymospowers.power.nanite.tock.TockPilot.cancelled =
			() -> ClientPlayNetworking.send(new com.jaymospowers.power.nanite.tock.TockPilot.Cancel());
		ClientPlayNetworking.registerGlobalReceiver(NanoPayloads.DecoyBack.TYPE, (payload, context) -> {
			com.jaymospowers.client.power.nanite.cloud.CloudRegistry.decoyBack(payload.ownerId(), payload.x(), payload.y(), payload.z(), payload.torn());
			com.jaymospowers.client.power.nanite.look.DecoyStream.start(payload.ownerId(), payload.x(), payload.y(), payload.z(), payload.torn());
		});
		ClientPlayNetworking.registerGlobalReceiver(NanoPayloads.Slam.TYPE, (payload, context) -> {
			CloudRegistry.slam(payload.entityId(), payload.power(), payload.radius());
			if (context.player() != null && context.player().getId() == payload.entityId()) {
				NanoInput.label(Txt.s("label.landing", "Superhero landing"));
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(NanoPayloads.SoftLanding.TYPE, (payload, context) ->
			CloudRegistry.softLanding(payload.entityId(), payload.power()));
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			com.jaymospowers.client.power.nanite.look.NaniteMobTells.tick(minecraft);
			com.jaymospowers.client.power.nanite.look.SheepWool.tick(minecraft);
			com.jaymospowers.client.power.nanite.look.FootstepLook.tick(minecraft);
			com.jaymospowers.client.power.nanite.look.UpgradeLook.tick(minecraft);
			com.jaymospowers.client.power.nanite.look.TakeLook.tick(minecraft);
			com.jaymospowers.client.power.nanite.look.FireworkLook.tick(minecraft);
			com.jaymospowers.client.power.nanite.look.OverchargeLook.tick(minecraft);
			com.jaymospowers.client.power.nanite.look.ChillLook.tick(minecraft);
			com.jaymospowers.client.power.nanite.look.LavaShellLook.tick(minecraft);
			com.jaymospowers.client.power.nanite.look.SwarmShotLook.tick(minecraft);
			FormClock.tick(minecraft);
			NanoInput.tick(minecraft);
			com.jaymospowers.client.power.nanite.look.FlowLook.tick(minecraft);
			com.jaymospowers.client.power.nanite.world.FlowEvents.tick(minecraft);
			com.jaymospowers.client.power.nanite.seed.SeedClient.tick(minecraft);
			com.jaymospowers.client.power.nanite.seed.SeedLook.tick(minecraft);
			LoopSounds.tick(minecraft);
			com.jaymospowers.client.power.nanite.look.SkyView.tick(minecraft);
			com.jaymospowers.client.power.nanite.look.VisorZoom.tick(minecraft);
			com.jaymospowers.client.power.nanite.look.LavaSense.tick(minecraft);
			com.jaymospowers.client.power.nanite.look.ScanPulse.tick(minecraft);
			com.jaymospowers.client.power.nanite.look.CocoonLook.tick(minecraft);
			com.jaymospowers.client.power.nanite.look.GrabLook.tick(minecraft);
		});

		net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.registerKeyMapping(NanoInput.EMOTE_KEY);
		net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.registerKeyMapping(NanoInput.SCAN_KEY);
		net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.registerKeyMapping(NanoInput.SUIT_KEY);
		for (net.minecraft.client.KeyMapping key : NanoInput.PIECE_KEYS) {
			net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.registerKeyMapping(key);
		}
		net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.registerKeyMapping(NanoInput.DECOY_KEY);
		net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.registerKeyMapping(NanoInput.SIZE_KEY);
		net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.registerKeyMapping(NanoInput.MENU_KEY);
		net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.registerKeyMapping(NanoInput.WHEEL_KEY);
		for (net.minecraft.client.KeyMapping key : NanoInput.GESTURE_KEYS) {
			net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.registerKeyMapping(key);
		}
		// on joining, tell the world which gestures are on (it checks the bridge's and the wall climber's itself) and the suit's colors and look
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.JOIN.register(
			(handler, sender, client) -> client.execute(() -> {
				NanoInput.sendGestures();
				NanoInput.sendSuitColors();
				NanoInput.sendLooks();
				if (NanoSettings.threats) {
					NanoInput.sendThreats();
				}
				KeyClash.check(client); // keys shared with another mod: said once, the first world each time
			}));
		// (Andy 2026-12-10) no Nanites button on the pause menu: the powers screen opens from the H menu's tab, its key or /nano menu
		com.jaymospowers.client.power.nanite.look.SuitHud.register();
		com.jaymospowers.client.power.nanite.look.HorizonMarks.register();
		com.jaymospowers.client.power.nanite.look.LavaSense.register();
		com.jaymospowers.client.power.nanite.look.ChillLook.register();
		com.jaymospowers.client.power.nanite.look.LavaShellLook.register();
		com.jaymospowers.client.power.nanite.look.NaniteMobTells.register();
		com.jaymospowers.client.power.nanite.look.SuitSealClient.init();
		com.jaymospowers.client.power.nanite.look.BackUnitLook.init();
		com.jaymospowers.client.power.nanite.look.ControlHints.register();
		// what the nanites item is for, on its tooltip
		net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback.EVENT.register((stack, tooltipContext, flag, lines) -> {
			if (stack.is(com.jaymospowers.power.nanite.item.NanoItems.NANITES)) {
				lines.add(Txt.t("tooltip.nanites.absorb", "Right-click to absorb them:").withStyle(ChatFormatting.GRAY));
				lines.add(Txt.t("tooltip.nanites.becomes", "your body becomes nanite cubes").withStyle(ChatFormatting.GRAY));
				// what's enchanted onto them, by the suit pieces it works on, each once (the game's own list is hidden)
				final net.minecraft.world.item.enchantment.ItemEnchantments enchantments = com.jaymospowers.power.nanite.form.SuitEnchants.of(stack);
				if (!enchantments.isEmpty()) {
					lines.add(Component.empty());
					lines.add(Txt.t("tooltip.nanites.enchantments", "Suit enchantments:").withStyle(ChatFormatting.DARK_PURPLE));
					lines.addAll(com.jaymospowers.power.nanite.form.SuitEnchants.describe(enchantments, com.jaymospowers.power.nanite.form.SuitEnchants.offOn(stack)));
				}
				// what they've grown by being fed (Upgrades), each track once
				final int grown = stack.getOrDefault(com.jaymospowers.power.nanite.item.NanoItems.UPGRADES, 0);
				if (grown != 0) {
					lines.add(Component.empty());
					lines.add(Txt.t("tooltip.nanites.grown", "Grown:").withStyle(ChatFormatting.DARK_PURPLE));
					for (com.jaymospowers.power.nanite.form.Upgrades.Track track : com.jaymospowers.power.nanite.form.Upgrades.Track.values()) {
						final int level = com.jaymospowers.power.nanite.form.Upgrades.level(grown, track);
						if (level > 0) {
							lines.add(Component.literal(" ").append(com.jaymospowers.power.nanite.server.UpgradeServer.name(track))
								.append(" " + com.jaymospowers.power.nanite.server.UpgradeServer.roman(level)).withStyle(ChatFormatting.GRAY));
						}
					}
				}
				// what's inside them (they carry it along, see InsideServer.out)
				final java.util.List<net.minecraft.world.item.ItemStack> carried = com.jaymospowers.power.nanite.server.InsideServer.carried(stack);
				if (!carried.isEmpty()) {
					lines.add(Component.empty());
					lines.add(Txt.t("tooltip.nanites.inside", "Inside them:").withStyle(ChatFormatting.DARK_PURPLE));
					for (net.minecraft.world.item.ItemStack one : carried) {
						lines.add(Component.literal(" ").append(one.getHoverName()).withStyle(ChatFormatting.GRAY));
					}
				}
			} else if (com.jaymospowers.power.nanite.server.InsideHand.is(stack)) {
				lines.add(Math.min(1, lines.size()), Txt.t("tooltip.formed", "Printed by nanites: put away or dropped, it goes back inside")
					.withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.ITALIC));
			} else if (stack.is(com.jaymospowers.power.nanite.item.NanoItems.SWARM_HEART)) {
				lines.add(Txt.t("tooltip.swarm_heart.what", "What's left of a nest's heart").withStyle(ChatFormatting.GRAY));
				lines.add(Txt.t("tooltip.swarm_heart.use", "Feeds one thing your nanites have grown from III to IV").withStyle(ChatFormatting.GRAY));
			}
		});
		// the thrusters' jets, drawn on every player (and mannequin) the game draws
		net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> {
			if (renderer instanceof net.minecraft.client.renderer.entity.player.AvatarRenderer<?> avatar) {
				helper.register(new com.jaymospowers.client.power.nanite.look.ThrustJets(jetParent(avatar)));
				helper.register(com.jaymospowers.client.power.nanite.look.NaniteArmor.layer(jetParent(avatar), context));
				helper.register(new com.jaymospowers.client.power.nanite.look.NaniteCape(jetParent(avatar)));
				helper.register(new com.jaymospowers.client.power.nanite.look.NaniteCompanion(jetParent(avatar)));
				helper.register(new com.jaymospowers.client.power.nanite.look.WildSuitLook.Layer(jetParent(avatar)));
				helper.register(new com.jaymospowers.client.power.nanite.look.GrappleStrand(jetParent(avatar)));
				helper.register(new com.jaymospowers.client.power.nanite.look.GrabStrand(jetParent(avatar)));
				// what's inside you, sheathed on your body
				helper.register(new com.jaymospowers.client.power.nanite.look.InsideOnBody(jetParent(avatar)));
			} else if (renderer instanceof net.minecraft.client.renderer.entity.LivingEntityRenderer<?, ?, ?> living) {
				// nanite mobs' loose cubes, on every other kind of creature
				helper.register(naniteLayer(living));
				if (renderer instanceof net.minecraft.client.renderer.entity.SlimeRenderer slime) {
					// what a nanite slime has swallowed, in its jelly
					helper.register(swallowedLayer(slime));
				}
			}
		});
		// the grapple arm's strand in first person (your arm is out of sight, so it's drawn out in the world)
		net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.COLLECT_SUBMITS.register(com.jaymospowers.client.power.nanite.look.GrappleStrand::firstPerson);
		// the long punch and barrage: your left hold, the barrage's fists and ring, and nanite folk's strands (Andy 2026-12-10)
		PunchClient.register();
		net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.COLLECT_SUBMITS.register(com.jaymospowers.client.power.nanite.look.BarrageLook::draw);
		// the nano tool's other hand: drops popping out of dug blocks, and in first person your grabbing arm
		net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.COLLECT_SUBMITS.register(com.jaymospowers.client.power.nanite.look.GrabStrand::draw);
		// the legs form's tail of cubes (and its changes), out in the world so it shows whoever draws the body, first person too
		net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.COLLECT_SUBMITS.register(com.jaymospowers.client.power.nanite.look.NaniteTail::draw);
		// the four legs out of your back (Andy's nanite suit picks, 2026-12-16): hanging, the tug, and their look
		BackLegsClient.register();
		net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.COLLECT_SUBMITS.register(com.jaymospowers.client.power.nanite.look.BackLegsLook::draw);
		// a decoy's cubes flying back, out in the world (they show from anywhere, first person too)
		net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.COLLECT_SUBMITS.register(com.jaymospowers.client.power.nanite.look.DecoyStream::draw);
		net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.COLLECT_SUBMITS.register(com.jaymospowers.client.power.nanite.seed.SeedLook::draw);
		net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.COLLECT_SUBMITS.register(com.jaymospowers.client.power.nanite.seed.MassSwarms::draw);
		net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.COLLECT_SUBMITS.register(com.jaymospowers.client.power.nanite.look.Dust::draw);
		net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.COLLECT_SUBMITS.register(com.jaymospowers.client.power.nanite.look.StrandLook::draw);
		// footsteps of light: wild nanites' strains and the Tinkerer's suit (Andy's nanite mob picks f4, f5)
		net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.COLLECT_SUBMITS.register(com.jaymospowers.client.power.nanite.look.FootstepLook::draw);
		// swarm shots flying out, stinging and streaming back
		net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.COLLECT_SUBMITS.register(com.jaymospowers.client.power.nanite.look.SwarmShotLook::draw);
		// nanites growing a level: what they ate, over the player's head
		net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.COLLECT_SUBMITS.register(com.jaymospowers.client.power.nanite.look.UpgradeLook::draw);
		// a thing breaking into cubes and going in, or printing out of your hand
		net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.COLLECT_SUBMITS.register(com.jaymospowers.client.power.nanite.look.TakeLook::draw);
		net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.COLLECT_SUBMITS.register(com.jaymospowers.client.power.nanite.look.FireworkLook::draw);
		net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.COLLECT_SUBMITS.register(com.jaymospowers.client.power.nanite.look.PullLook::draw);
		net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.COLLECT_SUBMITS.register(com.jaymospowers.client.power.nanite.look.ShareStream::draw);
		com.jaymospowers.client.power.nanite.look.ReachLook.init();
		com.jaymospowers.client.power.nanite.seed.SeedClient.init();
		com.jaymospowers.client.power.nanite.gadget.GadgetClient.init();
		com.jaymospowers.client.power.nanite.unbound.UnboundClient.init();

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> dispatcher.register(
			ClientCommands.literal("nano")
				.executes(NaniteBodyClient::status)
				.then(toggle("on", on -> NanoSettings.enabled = true))
				.then(toggle("off", off -> NanoSettings.enabled = false))
				.then(onOff("shimmer", value -> NanoSettings.shimmer = value))
				.then(onOff("glow", value -> NanoSettings.glow = value))
				.then(onOff("climbview", value -> NanoSettings.climbView = value))
				.then(onOff("swarmview", value -> NanoSettings.swarmView = value))
				.then(onOff("labels", value -> NanoSettings.labels = value))
				.then(onOff("hints", value -> NanoSettings.hints = value))
				.then(ClientCommands.literal("help").executes(NaniteBodyClient::help))
				.then(ClientCommands.literal("keys").executes(ctx -> {
					// (after the chat closes, or it would close this too)
					final Minecraft minecraft = Minecraft.getInstance();
					minecraft.execute(() -> minecraft.gui.setScreen(new net.minecraft.client.gui.screens.options.controls.KeyBindsScreen(
						null, minecraft.options)));
					return 1;
				}))
				.then(ClientCommands.literal("menu").executes(ctx -> {
					// (after the chat closes, or it would close this too)
					final Minecraft minecraft = Minecraft.getInstance();
					if (!hasNanites(minecraft)) {
						return 0;
					}
					minecraft.execute(() -> minecraft.gui.setScreen(new NanoScreen(null)));
					return 1;
				}))
				.then(onOff("detail", value -> {
					NanoSettings.detail = value;
					TileTextures.clear();
				}))
				.then(onOff("hands", value -> NanoSettings.cubeHands = value))
				.then(onOff("armor", value -> NanoSettings.cubeArmor = value))
				.then(onOff("mannequins", value -> NanoSettings.cubeMannequins = value))
				.then(ClientCommands.literal("expel").executes(NaniteBodyClient::expel))
				.then(ClientCommands.literal("quality")
					.then(ClientCommands.literal("high").executes(ctx -> quality(ctx, VoxelLevels.HIGH)))
					.then(ClientCommands.literal("normal").executes(ctx -> quality(ctx, VoxelLevels.NORMAL)))
					.then(ClientCommands.literal("low").executes(ctx -> quality(ctx, VoxelLevels.LOW))))
				.then(ClientCommands.literal("fill")
					.then(ClientCommands.argument("amount", FloatArgumentType.floatArg(0.5F, 1.0F))
						.executes(ctx -> {
							NanoSettings.cubeFill = FloatArgumentType.getFloat(ctx, "amount");
							return status(ctx);
						})))
				.then(ClientCommands.literal("say")
					.then(ClientCommands.argument("text", StringArgumentType.greedyString())
						.executes(ctx -> say(ctx, StringArgumentType.getString(ctx, "text")))))
				.then(ClientCommands.literal("emote")
					.then(ClientCommands.argument("picture", StringArgumentType.word())
						.suggests((ctx, builder) -> {
							BodyText.PICTURES.forEach(builder::suggest);
							return builder.buildFuture();
						})
						.executes(ctx -> {
							final String name = StringArgumentType.getString(ctx, "picture").toLowerCase(java.util.Locale.ROOT);
							if (!BodyText.PICTURES.contains(name)) {
								ctx.getSource().sendError(Txt.t("command.no_picture", "No picture called \"%s\". Try: %s", name, String.join(", ", BodyText.PICTURES)));
								return 0;
							}
							return say(ctx, "*" + name);
						})))
				.then(ClientCommands.literal("powers").executes(NaniteBodyClient::powers))
				.then(ClientCommands.literal("power")
					.then(ClientCommands.argument("name", StringArgumentType.word())
						.suggests((ctx, builder) -> {
							builder.suggest("all");
							NanoFeatures.NAMES.forEach(builder::suggest);
							return builder.buildFuture();
						})
						.then(ClientCommands.literal("on").executes(ctx -> power(ctx, true)))
						.then(ClientCommands.literal("off").executes(ctx -> power(ctx, false)))))
		));
	}

	/** Have you nanites in you? The nanite settings (menu key, /nano menu) only show then. */
	static boolean hasNanites(final Minecraft minecraft) {
		return minecraft.player != null && NanoAttachments.get(minecraft.player).absorbed();
	}

	private static int power(final CommandContext<FabricClientCommandSource> ctx, final boolean on) {
		final String name = StringArgumentType.getString(ctx, "name");
		final long bit = NanoFeatures.byName(name);
		if (bit == 0) {
			ctx.getSource().sendError(Txt.t("command.no_power", "No power called \"%s\". Try: all, %s", name, String.join(", ", NanoFeatures.NAMES)));
			return 0;
		}
		if (!NanoInput.worldHasMod()) {
			ctx.getSource().sendError(Txt.t("command.no_mod", "This world doesn't have Nanites, so powers can't be used here (the cube look still works)."));
			return 0;
		}
		NanoInput.send(new NanoPayloads.Toggle(bit, on));
		ctx.getSource().sendFeedback((name.equals("all") ? (on ? Txt.t("command.all_on", "All powers switched on") : Txt.t("command.all_off", "All powers switched off"))
			: (on ? Txt.t("command.power_on", "Power \"%s\" switched on", name) : Txt.t("command.power_off", "Power \"%s\" switched off", name))));
		return 1;
	}

	/** Body text: sends it to the world (which checks it again), and remembers it for the emote key. */
	private static int say(final CommandContext<FabricClientCommandSource> ctx, final String raw) {
		if (!NanoInput.worldHasMod()) {
			ctx.getSource().sendError(Txt.t("command.no_mod", "This world doesn't have Nanites, so powers can't be used here (the cube look still works)."));
			return 0;
		}
		final String text = BodyText.clean(raw);
		if (text.isEmpty()) {
			ctx.getSource().sendError(Txt.t("command.nothing_to_say", "Nothing to spell out: use letters, numbers and a few marks (<3 makes a heart)."));
			return 0;
		}
		NanoInput.say(text);
		return 1;
	}

	private static int expel(final CommandContext<FabricClientCommandSource> ctx) {
		if (!NanoInput.worldHasMod()) {
			ctx.getSource().sendError(Txt.t("command.no_mod_expel", "This world doesn't have Nanites, so there are no nanites to take out."));
			return 0;
		}
		NanoInput.send(new NanoPayloads.Action(NanoPayloads.Action.EXPEL));
		return 1;
	}

	private static int powers(final CommandContext<FabricClientCommandSource> ctx) {
		final var player = Minecraft.getInstance().player;
		if (player == null) {
			return 0;
		}
		final NanoState state = NanoAttachments.get(player);
		final StringBuilder text = new StringBuilder(Txt.s("command.powers_all", "Powers: all %s", word((state.features() & NanoFeatures.MASTER) != 0)));
		for (String name : NanoFeatures.NAMES) {
			text.append(" | ").append(name).append(' ').append(word((state.features() & NanoFeatures.byName(name)) != 0));
		}
		text.append(Txt.s("command.right_now", " | right now: %s", state.absorbed() ? state.form().name().toLowerCase()
			: Txt.s("command.none_absorbed", "no nanites absorbed")));
		if (!NanoInput.worldHasMod()) {
			text.append(Txt.s("command.world_without_mod", " (this world doesn't have the mod, so powers are off here)"));
		}
		ctx.getSource().sendFeedback(Component.literal(text.toString()));
		return 1;
	}

	private static LiteralArgumentBuilder<FabricClientCommandSource> toggle(final String word, final Consumer<Boolean> action) {
		return ClientCommands.literal(word).executes(ctx -> {
			action.accept(true);
			return status(ctx);
		});
	}

	@SuppressWarnings("unchecked")
	private static net.minecraft.client.renderer.entity.RenderLayerParent<net.minecraft.client.renderer.entity.state.AvatarRenderState,
		net.minecraft.client.model.player.PlayerModel> jetParent(final net.minecraft.client.renderer.entity.player.AvatarRenderer<?> avatar) {
		return (net.minecraft.client.renderer.entity.RenderLayerParent<net.minecraft.client.renderer.entity.state.AvatarRenderState,
			net.minecraft.client.model.player.PlayerModel>) (Object) avatar;
	}

	/**
	 * Every power and how to start it, short enough to fit in chat (two short ones share a line); point at one (chat
	 * open) for more. The same words as the powers screen ({@link PowerGuide}).
	 */
	private static int help(final CommandContext<FabricClientCommandSource> context) {
		final String menuKey = NanoInput.MENU_KEY.getTranslatedKeyMessage().getString();
		context.getSource().sendFeedback(Txt.t("help.title", "Nanites powers (point at one for more, or press %s for the powers screen):", menuKey).withStyle(ChatFormatting.AQUA));
		if (!NanoInput.WHEEL_KEY.isUnbound()) {
			context.getSource().sendFeedback(Txt.t("help.wheel", "Hold %s for the power wheel: everything you can do right now, around your crosshair.",
				NanoInput.WHEEL_KEY.getTranslatedKeyMessage().getString()).withStyle(ChatFormatting.WHITE));
		}
		final net.minecraft.client.player.LocalPlayer me = net.minecraft.client.Minecraft.getInstance().player;
		if (me != null && com.jaymospowers.power.nanite.form.EnergyRules.fair(me)) {
			context.getSource().sendFeedback(Txt.t("help.energy", "Energy: powers cost some (point at one to see how much).")
				.withStyle(ChatFormatting.WHITE)
				.withStyle(style -> style.withHoverEvent(new HoverEvent.ShowText(Component.literal(PowerGuide.energy())))));
		}
		context.getSource().sendFeedback(Txt.t("help.cold", "Cold: a snowball or powder snow chills your nanites a moment (point at this for more).")
			.withStyle(ChatFormatting.WHITE)
			.withStyle(style -> style.withHoverEvent(new HoverEvent.ShowText(Component.literal(PowerGuide.cold())))));
		net.minecraft.network.chat.MutableComponent line = null;
		String lineText = "";
		// two share a line only if they fit across the chat (in letters, and in width: Chinese characters are wider)
		final net.minecraft.client.gui.Font font = net.minecraft.client.Minecraft.getInstance().font;
		for (PowerGuide.Power power : PowerGuide.powers()) {
			final String text = power.name() + ": " + power.how();
			final net.minecraft.network.chat.MutableComponent part = Component.literal(power.name() + ": ").withStyle(ChatFormatting.WHITE)
				.append(Component.literal(power.how()).withStyle(ChatFormatting.GRAY))
				.withStyle(style -> style.withHoverEvent(new HoverEvent.ShowText(Component.literal(power.more()))));
			if (line != null && lineText.length() + text.length() <= 56 && font.width(lineText + "   " + text) <= 310) {
				line.append(Component.literal("   ")).append(part);
				context.getSource().sendFeedback(line);
				line = null;
				lineText = "";
			} else {
				if (line != null) {
					context.getSource().sendFeedback(line);
				}
				line = Component.empty().append(part);
				lineText = text;
			}
		}
		if (line != null) {
			context.getSource().sendFeedback(line);
		}
		return 1;
	}

	private static LiteralArgumentBuilder<FabricClientCommandSource> onOff(final String name, final Consumer<Boolean> setter) {
		return ClientCommands.literal(name)
			.then(ClientCommands.literal("on").executes(ctx -> {
				setter.accept(true);
				return status(ctx);
			}))
			.then(ClientCommands.literal("off").executes(ctx -> {
				setter.accept(false);
				return status(ctx);
			}));
	}

	private static int quality(final CommandContext<FabricClientCommandSource> ctx, final int level) {
		NanoSettings.quality = level;
		return status(ctx);
	}

	private static int status(final CommandContext<FabricClientCommandSource> ctx) {
		NanoSettings.save();
		ctx.getSource().sendFeedback(Component.literal(
			Txt.s("status.title", "Nanotech body: %s", word(NanoSettings.enabled))
				+ " | shimmer " + word(NanoSettings.shimmer)
				+ " | glow " + word(NanoSettings.glow)
				+ " | climb view " + word(NanoSettings.climbView)
				+ " | swarm view " + word(NanoSettings.swarmView)
				+ " | labels " + word(NanoSettings.labels)
				+ " | hints " + word(NanoSettings.hints)
				+ " | detail " + word(NanoSettings.detail)
				+ " | hands " + word(NanoSettings.cubeHands)
				+ " | armor " + word(NanoSettings.cubeArmor)
				+ " | fill " + String.format("%.2f", NanoSettings.cubeFill)
				+ " | quality " + VoxelLevels.NAMES[NanoSettings.quality]
				+ Txt.s("status.where", "   (everything in one place: press %s or /nano menu; controls: /nano help)",
					NanoInput.MENU_KEY.getTranslatedKeyMessage().getString())
		));
		return 1;
	}

	private static String word(final boolean value) {
		return value ? Txt.s("word.on", "on") : Txt.s("word.off", "off");
	}
}
