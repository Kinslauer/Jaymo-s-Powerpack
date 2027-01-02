package com.jaymospowers.client;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.api.Power;
import com.jaymospowers.api.PowerKey;
import com.jaymospowers.client.power.arsenal.ArsenalPowerClient;
import com.jaymospowers.client.power.chrono.ChronoPowerClient;
import com.jaymospowers.client.power.gravity.GravityPowerClient;
import com.jaymospowers.client.power.web.WebPowerClient;
import com.jaymospowers.client.power.wind.WindPowerClient;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Powers;
import com.jaymospowers.net.PowerPayloads;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

public class JaymosPowersClient implements ClientModInitializer {
	public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(JaymosPowers.id("powers"));
	private static final int[] DEFAULT_KEYS = {InputConstants.KEY_R, InputConstants.KEY_G, InputConstants.KEY_V, InputConstants.KEY_B};
	private static final KeyMapping[] ABILITY_KEYS = new KeyMapping[PowerKey.values().length];
	private static KeyMapping menuKey;
	/** The ascended ability's key (C by default): silent until the power ascends. */
	private static KeyMapping ultimateKey;
	private static boolean ultimateWasDown;
	/** The Power Mode key (Z by default): each power's own special (Web's Zip, Wind's modes...). */
	private static KeyMapping modeKey;
	private static boolean modeWasDown;

	private static final boolean[] wasDown = new boolean[PowerKey.values().length];
	/** (0.15.147) Keys the powers screen pressed for you (the abilities, then Z, then C): ticks left held down. */
	private static final int[] tapped = new int[PowerKey.values().length + 2];
	/** Ticks until a key queued by {@link #tapLater} is tapped (0: none queued). */
	private static final int[] tapDelay = new int[PowerKey.values().length + 2];
	public static final int TAP_MODE = PowerKey.values().length, TAP_ULTIMATE = TAP_MODE + 1;
	/** How long a press from the screen holds the key. */
	private static final int TAP_TICKS = 3;
	private static @Nullable Identifier lastPower;
	private static boolean affinityPending;

	@Override
	public void onInitializeClient() {
		new com.jaymospowers.client.power.nanite.NaniteBodyClient().onInitializeClient();
		// the power guide's camera (its pictures are taken a few seconds after its button)
		com.jaymospowers.client.guide.GuidePictures.register();
		// (Andy's menu picks) our items' long tooltip lines wait behind Shift: after every other tooltip listener
		net.minecraft.resources.Identifier fold = net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymospowers", "fold_tooltip");
		net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback.EVENT.addPhaseOrdering(net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE, fold);
		net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback.EVENT.register(fold, (stack, context, flag, lines) -> UiStyle.foldTooltip(stack, lines));
		com.jaymospowers.armory.PatronWeapons.VIEWER = () -> Minecraft.getInstance().player;
		// (0.17.67) after every mod's main entrypoint (TaCZ's vanilla registry lookup), for singleplayer worlds
		com.jaymospowers.power.zfighter.ZFighterDemonRealm.addBiomes();
		// (and the tundra's place in the Overworld, for the same reason)
		com.jaymospowers.tundra.world.TundraWorld.place();
		com.jaymospowers.frost.IceCaves.place();
		// (0.15.147) the inventory's tab to the powers screen
		PowerInventoryTab.init();
		// a frame of a second or more writes what the game was doing to the log ([stall])
		Runnable stallBeat = com.jaymospowers.core.StallWatch.client();
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client -> stallBeat.run());
		DreamView.init();
		// how a downed body lies, for the interact key's outline (Kitchen)
		com.jaymospowers.client.wounds.LyingBox.register();
		net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(com.jaymospowers.core.SpiritPanther.TYPE, SpiritPantherRenderer::new);
		// Powers' training on the experience meter (Kingdoms' SkillMeter)
		com.jaymospowers.client.hud.MeterFeed.init();
		com.jaymospowers.client.hud.TipCard.init();
		com.jaymospowers.client.hud.MessageLine.init();
		com.jaymospowers.client.hud.PlaceTitle.init();
		// (Andy's UI overhaul picks d2, d3, l3) HUD-less play: hold Caps Lock to glance at every number; the body block
		com.jaymospowers.client.hud.Glance.init();
		com.jaymospowers.client.hud.BodyBlock.init();
		com.jaymospowers.client.hud.LookWord.init();
		// (Andy, 2026-11-27) /autohud on|off
		com.jaymospowers.client.compat.AutoHudToggle.init();
		com.jaymospowers.client.hud.PowerTips.init();
		// the UI tutorial: a card the first time each part of the screen shows
		com.jaymospowers.client.hud.UiTips.init();
		com.jaymospowers.client.hud.TitleCard.init();
		com.jaymospowers.client.hud.DreadVignette.init();
		// (Z Fighter beat sheet V1) the demons' country: the dark at the edges, and the chant as you cross
		com.jaymospowers.client.power.zfighter.DemonRealmClient.init();
		com.jaymospowers.client.hud.MoveHints.init();
		com.jaymospowers.client.combat.FlourishAuraClient.init();
		com.jaymospowers.client.menu.MinimapHud.init();
		// Ember's Atlas's minimap in the top-left corner pushes the badge rail down under it
		EmbersAtlasHud.init();
		// a server's new world gets a blank Ember's Atlas map (the old world's map is deleted)
		EmbersAtlasWorlds.init();
		com.jaymospowers.client.hud.BirdCallHud.init();
		ExpressionBuild.init();
		com.jaymospowers.client.hud.AdvancementPins.init();
		com.jaymospowers.client.hud.PackWeightClient.init();
		// (Andy, 2026-11-23) what the keys do to whoever's under the crosshair: stealth kill, a body, Kingdoms' lines
		com.jaymospowers.client.hud.ContextHints.init();
		// (Andy, 2026-11-20) a tap of use on a body: the body menu
		com.jaymospowers.client.bodymenu.BodyMenuClient.init();
		// (Andy, 2026-11-20) first-time cards for the body menu, executions, the lasso, being downed and the wall sit
		com.jaymospowers.client.hud.BodyTips.init();
		com.jaymospowers.client.hud.LessonBox.init();
		// (Andy, 2026-11-26) first-time cards for loading the Ship's Cannon and the Field Mortar
		com.jaymospowers.client.hud.GunTips.init();
		// biome name, use bar, chat mentions and Shift+T item sharing (client/bits)
		com.jaymospowers.client.bits.BiomeTitle.init();
		com.jaymospowers.client.bits.UseBar.init();
		com.jaymospowers.client.farland.FarLandClient.init();
		TerrainAhead.init();
		AfkCinematicFishing.init();
		HandsOff.register();
		com.jaymospowers.client.bits.Mentions.init();
		com.jaymospowers.client.bits.ItemShareClient.init();
		com.jaymospowers.client.bits.TooltipInspect.init();
		// wheels that open on a tap and stay open (Andy's accessibility picks, 2026-12-19)
		WheelMode.init();
		com.jaymospowers.client.bits.PullApartClient.init();
		com.jaymospowers.client.bits.BurningBodies.init();
		// the Verdant World's sky: the blue giant and its ring
		com.jaymospowers.client.eden.VerdantSkyClient.init();
		com.jaymospowers.client.eden.EdenWindClient.init();
		com.jaymospowers.client.eden.EdenPlantsClient.init();
		com.jaymospowers.client.eden.EdenChestClient.init();
		com.jaymospowers.client.eden.DiskwingClient.init();
		com.jaymospowers.client.dino.DinoClient.init();
		// (0.21.60) the character menu's tabs (Kingdoms adds its own through com.jaymoskingdoms.client.MenuCompat)
		com.jaymospowers.client.menu.MenuTabs.init();
		for (PowerKey key : PowerKey.values()) {
			ABILITY_KEYS[key.ordinal()] = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.jaymospowers." + key.id(), DEFAULT_KEYS[key.ordinal()], CATEGORY));
		}
		menuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.menu", InputConstants.KEY_H, CATEGORY));
		ultimateKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.ultimate", InputConstants.KEY_C, CATEGORY));
		modeKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.mode", InputConstants.KEY_Z, CATEGORY));
		// (Andy, 2026-12-08) a power key picked on the ] wheel's Powers ring, used from one key of the player's own (unbound at first)
		ReadyMove.init();
		// power keys and saved stances on Kingdoms' skill bar (picks page "Rebind and takedowns windows")
		BarKeysClient.init();
		net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(com.jaymospowers.core.BlockCluster.TYPE, BlockClusterRenderer::new);
		net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(com.jaymospowers.core.hats.LooseHat.TYPE, com.jaymospowers.client.hats.LooseHatRenderer::new);
		net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(com.jaymospowers.core.SeveredPart.TYPE, SeveredPartRenderer::new);
		net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(com.jaymospowers.rough.HotAirBalloon.TYPE,
			com.jaymospowers.client.rough.HotAirBalloonRenderer::new);
		ClientTickEvents.END_CLIENT_TICK.register(Dismembered::tick);
		com.jaymospowers.client.blood.BloodClient.init();
		// (0.20.51) Subtle Effects' skeleton bone sprites off, and again now and then (the server's config syncs on join)
		if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("subtle_effects")) {
			net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client -> {
				if (client.level != null && client.level.getGameTime() % 200L == 0L) {
					com.jaymospowers.compat.SubtleEffectsCompat.noBones();
				}
			});
		}
		// (0.20.41) blood splashed on bodies
		com.jaymospowers.client.blood.BloodCoatLayer.register();
		com.jaymospowers.client.mutation.TwoHeadLayer.register();
		com.jaymospowers.client.wounds.WoundMarksLayer.register();
		// a blunt blow's x-ray through the body (XRayHits)
		com.jaymospowers.client.wounds.XRayLayer.register();
		// (medieval picks) webbed up: the wrap everyone sees, the strands across your own view
		com.jaymospowers.client.power.web.WebbedLook.register();
		com.jaymospowers.client.power.web.MuzzleLook.register();
		com.jaymospowers.client.power.web.WebbedView.register();
		// jump, sneak, a walk key or a swing at nothing struggles against any hold
		StruggleKeys.register();
		// (a clash of blows: the attack key held mashes steadily)
		com.jaymospowers.client.blood.Flies.register();
		com.jaymospowers.client.blood.BloodScreen.init();
		com.jaymospowers.client.blood.WeaponDrips.register();
		com.jaymospowers.client.sound.SpotSounds.register();
		// (0.19.63) drips, rain puddles, underwater light shafts, dirty armour's tooltip
		com.jaymospowers.client.wet.WetClient.init();
		com.jaymospowers.client.wet.PuddlesClient.init();
		com.jaymospowers.client.air.AirClient.init();
		com.jaymospowers.client.wet.ArmourGrimeTextures.init();
		com.jaymospowers.client.wet.CharTextures.init();
		com.jaymospowers.client.wounds.DressingsLayer.register();
		com.jaymospowers.client.armory.LodgedLayer.register();
		com.jaymospowers.client.armory.LeadLayer.register();
		net.minecraft.client.renderer.entity.EntityRenderers.register(com.jaymospowers.armory.LeadShot.TYPE, com.jaymospowers.client.armory.LeadShotRenderer::new);
		com.jaymospowers.client.armory.TaczReloadPaceClient.register();
		// thrown soft things' marks on blocks, and ink in your face (armory.Splats)
		com.jaymospowers.client.blood.SplatMark.init();
		com.jaymospowers.client.armory.InkScreen.init();
		com.jaymospowers.client.armory.TaczOneHand.register();
		com.jaymospowers.client.armory.TwinGunsClient.init();
		com.jaymospowers.client.armory.TaczRepeatersClient.register();
		com.jaymospowers.client.wounds.ProstheticLayer.register();
		// brass implants: the fitting menu, and the parts drawn on the body
		com.jaymospowers.client.implant.ImplantClient.register();
		// (0.18.71) a bolas' cord on a tripped body's legs
		com.jaymospowers.client.wounds.TrippedPose.register();
		com.jaymospowers.client.finisher.FinisherPose.register();
		// the execution camera's cuts round an execution (yours, or one done to you)
		com.jaymospowers.client.finisher.ExecutionCamera.register();
		com.jaymospowers.client.finisher.FinisherClient.register();
		// (Andy, 2026-12-17) kill and spare: Shift + left click kills, Shift + right click spares
		com.jaymospowers.client.finisher.TakedownsClient.register();
		DragLetGoClient.register();
		com.jaymospowers.client.HeldInput.register();
		com.jaymospowers.client.hud.HudBars.register();
		// (0.18.12) no body in the logout panorama
		com.jaymospowers.client.power.web.FirstPersonCompat.hideInPanoramas();
		com.jaymospowers.client.power.web.FirstPersonCompat.placeOnBack();
		com.jaymospowers.client.armory.GunOnBack.init();
		LockOnClient.init();
		// the speedster's Slow time and Mark keys (lost in a merge, put back)
		com.jaymospowers.client.power.chrono.ChronoSpeedKeys.init();
		// (2026-12-25) combat mode, the first module of the new fight, and F for the powers' own guards while the fight is rebuilt
		com.jaymospowers.client.fight.FightModeClient.init();
		com.jaymospowers.client.fight.DodgeClient.init();
		com.jaymospowers.client.fight.GuardKeyClient.init();
		com.jaymospowers.client.fight.SwingClient.init();
		com.jaymospowers.client.fight.GrabKeyClient.init();
		com.jaymospowers.client.tundra.SnowMote.register();
		com.jaymospowers.client.tundra.TundraGrass.register();
		com.jaymospowers.client.body.BodyClient.init();
		com.jaymospowers.client.gear.shield.NetheriteShieldRenderer.init(); // (medieval picks) the netherite shield and its trims
		com.jaymospowers.client.gear.shield.BronzeRoundShieldRenderer.init(); // Pillared bronze dished round shield with realm sigil
		com.jaymospowers.client.collide.CollisionsClient.init();
		com.jaymospowers.client.fx.MagicFxClient.init();
		com.jaymospowers.client.fx.CutStormRenderer.init();
		com.jaymospowers.client.fx.EarthDrillRenderer.init();
		com.jaymospowers.client.power.zfighter.RaceHoldClient.register();
		com.jaymospowers.client.power.ember.EmberKindleClient.init();
		com.jaymospowers.client.power.ember.FlameAvatarClient.init();
		com.jaymospowers.client.power.ember.RunningHotClient.init();
		com.jaymospowers.client.power.heritage.HeritageMovesClient.init();
		com.jaymospowers.client.tinkering.TinkeringClient.init();
		// (Visceral track 8) the ops-only gore reader
		com.jaymospowers.client.reader.GoreReaderScreen.register();
		// mixed slabs: the two slabs of one block, drawn by their block entity
		net.minecraft.client.renderer.blockentity.BlockEntityRenderers.register(com.jaymospowers.buildblocks.MixedSlabs.ENTITY,
			com.jaymospowers.client.buildblocks.MixedSlabRenderer::new);
		// (0.15.58) the Aether: the rising gravitite block, quicksoil's speed cap
		com.jaymospowers.client.aether.AetherClient.init();
		com.jaymospowers.client.frost.FrostClient.init();
		net.minecraft.client.gui.screens.MenuScreens.register(com.jaymospowers.enchanting.Enchanting.MENU,
			com.jaymospowers.client.enchanting.EnchantingScreen::new);
		// (BWM port) enchanted books say what gear each enchantment goes on
		com.jaymospowers.client.enchanting.EnchantSlotTooltip.init();
		com.jaymospowers.client.enchanting.InscriptionScreen.register(); // (medieval picks) the Inscription Table
		net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(com.jaymospowers.armory.ArmoryEntities.THROWN_WEAPON,
			com.jaymospowers.client.armory.ThrownWeaponRenderer::new);
		// (Hunter's Road 8) the crossbow bolts, each kind in its own texture
		net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(com.jaymospowers.armory.ArmoryEntities.BOLT,
			com.jaymospowers.client.armory.BoltRenderer::new);
		// (0.18.47) the clockwork hornets: small brass drones, drawn as their item sprite
		net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(com.jaymospowers.alchemy.gear.ClockworkHornets.TYPE,
			context -> new net.minecraft.client.renderer.entity.ThrownItemRenderer<>(context, 0.55F, true));
		// a sigil wreath come for somebody, glowing in the air
		net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(com.jaymospowers.wreaths.CallingWreath.TYPE,
			context -> new net.minecraft.client.renderer.entity.ThrownItemRenderer<>(context, 1.1F, true));
		// (0.13.7) the bomb glider: its renderer, hold screen and drop keys
		com.jaymospowers.client.armory.BombGliderClient.init();
		// (0.15.148) the flail's chain and ball, the whip's lash
		com.jaymospowers.client.armory.LashRenderer.init();
		// (0.17.98) the warhammer smash swings down from overhead
		// (the Within) the string editor, opened at the realm's weapon rack
		com.jaymospowers.client.fight.StringScreen.register();
		net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(com.jaymospowers.core.within.WithinPractice.SHADOW,
			com.jaymospowers.client.fight.WithinShadowRenderer::new);
		// (0.18.75) the Fang Gauntlets worn on the hands
		com.jaymospowers.client.armory.FangGauntletsClient.init();
		// once per install: move other mods' (and vanilla's) defaults off the power keys
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STARTED.register(KeyConflicts::resolveOnce);
		// a new install starts with low-end mode on and the vanilla texture look; registered first, so it runs before
		// the pack's resource packs are switched on and before low-end mode's own first-launch check
		NewPlayerDefaults.init();
		// once per install: switch on the pack's resource packs (medieval MCA villagers, Fresh Animations' player) the
		// CurseForge import downloaded
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STARTED.register(PackResourcePacks::enableOnce);
		// (0.17.56) shaders off and Fast graphics on weak PCs, once per install; /lowend on|off
		LowEndMode.init();
		// (2026-12-03) Distant Horizons' far land fogs over when our weather closes the view in (rain, sea fog, dust)
		DhWeatherFog.init();
		// /texturelook vanilla|reason: the pack's retexture packs off for vanilla's own look, or back on
		TextureLook.init();
		// /uilook dark|light (and the pause menu's corner button): the vanilla look's screens in charcoal, from the next start
		UiLook.init();
		com.jaymospowers.client.hud.HudLook.init();
		// (0.15.124) Iris (with a shader pack on) first asks for the enchantment glint textures while a render pass is
		// open, and loading them then crashes the game ("Close the existing render pass"). Load them up front instead.
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
			for (String glint : new String[] {"textures/misc/enchanted_glint_item.png", "textures/misc/enchanted_glint_armor.png"}) {
				client.getTextureManager().getTexture(Identifier.withDefaultNamespace(glint));
			}
		});

		// Balkon's guns get solid 3D models in hand (an always-on built-in pack, above WeaponMod's own assets)
		net.fabricmc.fabric.api.resource.v1.ResourceLoader.registerBuiltinPack(JaymosPowers.id("held_guns"),
			net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer(JaymosPowers.MOD_ID).orElseThrow(),
			net.minecraft.network.chat.Component.literal("Jaymo's Powers: 3D guns"),
			net.fabricmc.fabric.api.resource.v1.pack.PackActivationType.ALWAYS_ENABLED);
		// the Reason look: the pack's own art style, clean vanilla-plus, over our mods and other mods' script-made or
		// off-style textures (tools/vanilla_style, docs/Vanilla-Style.md). Its id stays vanilla_style so players' choice
		// carries over; on by default, and switching it off in Resource Packs shows each mod's own art again
		net.fabricmc.fabric.api.resource.v1.ResourceLoader.registerBuiltinPack(JaymosPowers.id("vanilla_style"),
			net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer(JaymosPowers.MOD_ID).orElseThrow(),
			net.minecraft.network.chat.Component.literal("Reason look"),
			net.fabricmc.fabric.api.resource.v1.pack.PackActivationType.DEFAULT_ENABLED);
		// (Motion patch 5) vanilla tools, bow, compass, clock, totem, brush, saddle and bottles solid in hand, 3D mushrooms
		// and dripstone (tools/gen_held_3d.py); on by default, switched off in Resource Packs for the flat look
		net.fabricmc.fabric.api.resource.v1.ResourceLoader.registerBuiltinPack(JaymosPowers.id("held_3d"),
			net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer(JaymosPowers.MOD_ID).orElseThrow(),
			net.minecraft.network.chat.Component.literal("Jaymo's Powers: 3D items and plants"),
			net.fabricmc.fabric.api.resource.v1.pack.PackActivationType.DEFAULT_ENABLED);
		// the longsword trial (tools/combat_trial): off, the longsword moves keyed in Blockbench; on, the same moves keyed
		// in Blender, so the two can be compared in game
		net.fabricmc.fabric.api.resource.v1.ResourceLoader.registerBuiltinPack(JaymosPowers.id("longsword_blender"),
			net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer(JaymosPowers.MOD_ID).orElseThrow(),
			net.minecraft.network.chat.Component.literal("Jaymo's Powers: longsword trial, Blender moves"),
			net.fabricmc.fabric.api.resource.v1.pack.PackActivationType.NORMAL);
		// Klei_Wright's own tundra art (CC BY-NC-SA 4.0, resourcepacks/klei_tundra/CREDITS.txt) over ours for the tundra's
		// blocks, lichen and phosphor; on by default, switched off in Resource Packs for our own art
		net.fabricmc.fabric.api.resource.v1.ResourceLoader.registerBuiltinPack(JaymosPowers.id("klei_tundra"),
			net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer(JaymosPowers.MOD_ID).orElseThrow(),
			net.minecraft.network.chat.Component.literal("Klei_Wright's Tundra art"),
			net.fabricmc.fabric.api.resource.v1.pack.PackActivationType.DEFAULT_ENABLED);
		// the Medieval Music pack empties the warped forest's music: this gives it three Nether tracks of the pack's. Not on by
		// default: PackResourcePacks puts it just above the music pack when that is switched on (it points at that pack's files)
		net.fabricmc.fabric.api.resource.v1.ResourceLoader.registerBuiltinPack(JaymosPowers.id("medieval_music_gaps"),
			net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer(JaymosPowers.MOD_ID).orElseThrow(),
			net.minecraft.network.chat.Component.literal("Jaymo's Powers: warped forest music"),
			net.fabricmc.fabric.api.resource.v1.pack.PackActivationType.NORMAL);
		// (0.19.63) bushy leaves (tools/bushy_leaves.py: every vanilla leaf block also draws two crossed planes reaching past
		// it) and grass and snow lips leaning over open ledges (tools/grass_edges.py); on by default, switched off in
		// Resource Packs. Our own take on Recrafted's bushy leaves and overlays (nothing copied).
		net.fabricmc.fabric.api.resource.v1.ResourceLoader.registerBuiltinPack(JaymosPowers.id("living_world"),
			net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer(JaymosPowers.MOD_ID).orElseThrow(),
			net.minecraft.network.chat.Component.literal("Jaymo's Powers: bushy leaves, grass and snow edges"),
			net.fabricmc.fabric.api.resource.v1.pack.PackActivationType.DEFAULT_ENABLED);
		// (Motion patch 5) the iron golem's eyes glow
		com.jaymospowers.client.glow.GolemEyes.init();
		// (Motion patch 6) pets acting like pets, and wet coats that shake dry
		com.jaymospowers.client.pets.PetPoses.init();
		com.jaymospowers.client.pets.WetCoats.init();
		ClientTickEvents.END_CLIENT_TICK.register(JaymosPowersClient::tick);
		UnboundKeyAsk.register();
		KeyClashes.register();
		ClientTickEvents.END_CLIENT_TICK.register(SeasonAura::tick);
		// the affinity choice waits until no other screen is open
		ClientPlayNetworking.registerGlobalReceiver(PowerPayloads.OpenAffinity.TYPE, (payload, context) -> affinityPending = true);
		// /unlockall owes a pick of any power: the powers screen, on every power
		ClientPlayNetworking.registerGlobalReceiver(PowerPayloads.OpenPowerPick.TYPE, (payload, context) -> context.client().gui.setScreen(new PowerScreen()));
		HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS, JaymosPowers.id("power_hud"), PowerHud::render);
		// (Andy 2026-12-13) every power's controls, top left, the way the nanites show theirs
		PowerControls.register();

		ScreenShake.init();
		BlindedHud.init();
		com.jaymospowers.client.sound.Blasts.init();
		com.jaymospowers.client.blast.BlastFx.init();
		com.jaymospowers.client.sound.ShellWhistle.init();
		PanicCam.init();
		com.jaymospowers.client.water.BoatWakes.init();
		com.jaymospowers.client.water.CurrentsClient.init();
		BeamClashClient.init();
		BeamCinematic.init();
		com.jaymospowers.client.power.zfighter.solmere.HomeFlightClient.init();
		UltimateCinematic.init();
		com.jaymospowers.client.sound.SceneMusic.register();
		com.jaymospowers.client.compat.FreecamCompat.init();
		FrontCamera.init();
		AimCrosshair.init();
		GreatHelmView.init();
		MoveCamera.init();
		Ambience.init();
		// our own take on ImmersiveFX's sounds: footsteps, armour, water, jets, stations, drops, beds, the sound browser
		com.jaymospowers.client.sound.ImmersiveSounds.init();
		LeafRustle.init();
		CarryClient.init();
		// (Andy, 2026-12-13) attack with an animal or a fish hung by the tail: a click shakes it, a hold kills it
		TailHoldClient.init();
		PursuitClient.init();
		WakingClient.init();
		BlockLiftHold.register();
		SlingPose.init();
		com.jaymospowers.client.limbs.LimbPose.init();
		PerchClient.init();
		// (Andy, 2026-12-16) moves that read the sprint key work while running: sprint is off Left Ctrl
		Running.init();
		// boxing: the blur a counter leaves
		com.jaymospowers.client.boxing.BoxingBlur.init();
		com.jaymospowers.client.divine.DivineSenseClient.init();
		SneakZoom.init();
		com.jaymospowers.client.stamina.FeathersHud.init();
		JeiCheats.init();
		EmfCompat.init();
		WornView.init();
		com.jaymospowers.client.compat.FreshAnimationsEnderman.init();
		MountClimbPose.init();
		SeatSteps.init();
		com.jaymospowers.client.armory.TaczFirstPerson.init();
		com.jaymospowers.client.armory.FlintlockStringClient.init();
		com.jaymospowers.client.armory.BayonetClient.init();
		com.jaymospowers.client.armory.GunLaserClient.init();
		com.jaymospowers.client.armory.GunHandling.init();
		com.jaymospowers.client.armory.GunKeys.init();
		com.jaymospowers.client.armory.MusketSights.init();
		com.jaymospowers.client.armory.BodyWeaponsLayer.init();
		com.jaymospowers.client.armory.KatanaSheathLayer.init();
		com.jaymospowers.client.rig.SteamHarnessLayer.init();
		com.jaymospowers.client.armory.WeaponWheelScreen.register();
		com.jaymospowers.client.armory.ToolbeltScreen.register();
		com.jaymospowers.client.armory.guns.AnimatedGunModel.init();
		com.jaymospowers.client.soulslike.SoulsGeoModel.init();
		com.jaymospowers.client.armory.HeldItems.init();
		// after every mod's main entrypoint (TaCZ adds its modern pack there), before resources load
		com.jaymospowers.armory.TaczGuns.trimDefaultPack();
		CrawlTaps.init();
		com.jaymospowers.client.moving.LateJumps.init();
		com.jaymospowers.client.moving.BodyWeight.init();
		com.jaymospowers.client.jump.PowerJumpClient.init();
		com.jaymospowers.client.jump.SteamThrustClient.init();
		com.jaymospowers.client.jump.BulletJumpClient.init();
		com.jaymospowers.client.moving.AutoWalk.init();
		StanceScroll.init();
		ProneTransition.init();
		StanceHud.init();
		com.jaymospowers.client.wounds.WoundsHud.init();
		com.jaymospowers.client.wounds.DownedHud.init();
		com.jaymospowers.client.wounds.DownFeel.init();
		// (Andy, 2026-12-17) the eyes opening on every wake, and lying down on the back for it
		com.jaymospowers.client.wounds.WakeEyes.init();
		com.jaymospowers.client.wounds.CarriedEyes.init();
		com.jaymospowers.client.wounds.BlackoutHush.init();
		com.jaymospowers.client.wounds.LimboHud.init();
		com.jaymospowers.client.wounds.ReincarnateLink.init();
		com.jaymospowers.client.wounds.RevivalClient.init();
		com.jaymospowers.client.wounds.OutOfBodyClient.init();
		com.jaymospowers.client.wounds.DownedOrbit.register();
		com.jaymospowers.client.wounds.OutColdTwitchClient.register();
		com.jaymospowers.client.wounds.MedicineHud.init();
		com.jaymospowers.client.wounds.HeartHud.init();
		LedgeClient.init();
		ProneHaulClient.init();
		PullOutClient.init();
		MeditateClient.init();
		WheelRepeat.init();
		ActionWheelScreen.registerBack();
		FreefallDiveClient.init();
		com.jaymospowers.client.compat.TakeASeatPoses.init();
		SwallowedPowerClient.init();
		HiddenArmorClient.init();
		com.jaymospowers.client.costume.CostumeClient.init();
		com.jaymospowers.client.wardrobe.WardrobeClient.init();
		// (0.19.49) a dead player's body still wears their costume (Kitchen's corpse)
		com.jaymospowers.client.costume.CorpseCostumeClient.init();
		com.jaymospowers.client.rig.RigClient.init();
		// AAA polish: the white flash, the light hold, the finishing push, the music in a fight, the warm-up
		com.jaymospowers.client.sound.MusicFilter.init();
		com.jaymospowers.client.Warmup.init();
		// a screen effect that failed to build is tried again after each resource reload
		com.jaymospowers.client.PostEffectGuard.init();
		HitReactionsClient.init();
		KillMomentClient.init();
		PickupSettings.init();
		com.jaymospowers.client.hud.HudArrange.register();
		com.jaymospowers.client.backpack.BackpackClient.init();
		com.jaymospowers.client.gear.GearClient.init();
		com.jaymospowers.client.fighting.ArrowPickClient.init();
		com.jaymospowers.client.baubles.BaublesClient.init();
		// (0.19.87) the jeweller's bench screen, the lapidary wheel's cut screen and cutting bar
		com.jaymospowers.client.jewellery.JewelleryClient.init();
		// (Motion patch 4) lanterns worn at the hip (belt slot) and on a pole on the back (body slot)
		com.jaymospowers.client.baubles.WornLanterns.init();
		com.jaymospowers.client.alchemy.AlchemyClient.init();
		// (Andy's pick D3) corruption shows on the body: veins by the meter's stage, bright once purified
		CorruptionLook.init();
		WindPowerClient.init();
		ArsenalPowerClient.init();
		WebPowerClient.init();
		ChronoPowerClient.init();
		GravityPowerClient.init();
		com.jaymospowers.client.power.resonance.ResonancePowerClient.init();
		com.jaymospowers.client.power.darktide.DarktidePowerClient.init();
		com.jaymospowers.client.power.xenoform.XenoformPowerClient.init();
		com.jaymospowers.client.power.zfighter.ZFighterPowerClient.init();
		// (Awakening picks) the power trials page and the pinned trial
		com.jaymospowers.client.trials.TrialsScreen.register();
		com.jaymospowers.client.level.LevelScreen.register();
		com.jaymospowers.client.power.nanite.NanoScreen.registerTab();
		com.jaymospowers.client.boss.BossShareCard.register();
		com.jaymospowers.client.bonebond.BoneironClient.init();
		// (0.20.52) the stacked Aether hidden from under the clouds
		com.jaymospowers.client.aether.AetherVeil.init();
		com.jaymospowers.client.aether.CloudSeaWind.init();
		com.jaymospowers.client.aether.halcyon.HalcyonClient.init();
		com.jaymospowers.client.aether.CloudFloor.init();
		com.jaymospowers.client.power.smoke.SmokePowerClient.init();
		com.jaymospowers.client.power.cryo.CryoPowerClient.init();
		com.jaymospowers.client.power.blindness.BlindnessPowerClient.init();
		// (0.21.51) realistic fishing: client sends the reel input packet and draws the tension HUD
		com.jaymospowers.client.fishing.FishingRealClient.init();
		// (0.14.3) freerunning: after the powers' own tick (a web slinger's parkour goes first) and the ledge grab's
		com.jaymospowers.client.freerun.FreerunClient.init();
		com.jaymospowers.client.freerun.CoreMotionClient.init();
		com.jaymospowers.client.freerun.moves.RunMovesClient.init();
		com.jaymospowers.client.freerun.moves.AimGlideClient.init();
		com.jaymospowers.client.freerun.CameraFollow.init();
		// (0.19.24) campfire embers and hot spring steam
		com.jaymospowers.client.wounds.RestClient.init();
		// floating sleep Zs above knocked-out NPCs
		com.jaymospowers.client.wounds.SleepZClient.init();
	}

	/** Steering one of Jaymo's Kingdoms' dragons (R breathes its fire then), told by its id alone, so no compile-time tie. */
	private static boolean steeringDragon(net.minecraft.world.entity.player.Player player) {
		net.minecraft.world.entity.Entity mount = player.getVehicle();
		if (mount == null || mount.getControllingPassenger() != player) {
			return false;
		}
		net.minecraft.resources.Identifier id = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(mount.getType());
		return id.getNamespace().equals("jaymoskingdoms") && id.getPath().endsWith("_dragon");
	}

	/** The key mapping for an ability key (to show its bound key in a HUD, say). */
	public static KeyMapping keyMapping(PowerKey key) {
		return ABILITY_KEYS[key.ordinal()];
	}

	/**
	 * Whether any power key (an ability, Power Mode or the ascended ability) is held or being tapped for you this tick; a
	 * Sneak press with one of them is a combo's, not a tap on its own ({@code AirFlipClient}).
	 */
	public static boolean anyPowerKeyDown() {
		for (KeyMapping key : ABILITY_KEYS) {
			if (key != null && key.isDown()) {
				return true;
			}
		}
		for (int tap : tapped) {
			if (tap > 0) {
				return true;
			}
		}
		return modeKey != null && modeKey.isDown() || ultimateKey != null && ultimateKey.isDown();
	}

	/** The Power Mode key mapping. */
	public static KeyMapping modeKey() {
		return modeKey;
	}

	/**
	 * (0.15.147) Presses a key for you, as if tapped, once no screen is open: an ability ({@link PowerKey#ordinal}),
	 * {@link #TAP_MODE} or {@link #TAP_ULTIMATE}. The powers screen closes first so it lands in the world.
	 */
	public static void tap(int key) {
		tapped[key] = TAP_TICKS;
	}

	/** (0.16.6) {@link #tap} {@code key} once {@code ticks} have passed (a key after another: Z, then C). */
	public static void tapLater(int key, int ticks) {
		tapDelay[key] = ticks;
	}

	/** The ascended ability's key mapping. */
	public static KeyMapping ultimateKey() {
		return ultimateKey;
	}

	/** Whether this key does anything for the local player yet (an unlocked ability, or the starter's key); HUDs dim the rest. */
	public static boolean isUnlocked(PowerKey key) {
		LocalPlayer player = Minecraft.getInstance().player;
		return player == null || Mastery.isUsable(player, key);
	}

	/** True while the local player has only their power's starter (a fresh awakening). */
	public static boolean starterOnly() {
		LocalPlayer player = Minecraft.getInstance().player;
		return player != null && Mastery.starterOnly(player);
	}

	/** The local player's power's client half, or null. */
	public static @Nullable PowerClient active(LocalPlayer player) {
		Power power = Powers.of(player);
		return power == null ? null : PowerClients.get(power.id());
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			lastPower = null;
			return;
		}
		Power power = Powers.of(player);
		if (affinityPending && minecraft.gui.screen() == null) {
			affinityPending = false;
			if (power == null && !player.isCreative() && !com.jaymospowers.core.Affinity.chosen(player)) {
				minecraft.gui.setScreen(new AffinityScreen());
			}
		}
		while (menuKey.consumeClick()) {
			// (0.21.60) the character menu, on the tab you had open last; an unmade affinity choice still comes first
			if (power == null && !player.isCreative() && com.jaymospowers.core.Affinity.ENABLED && !com.jaymospowers.core.Affinity.chosen(player)) {
				minecraft.gui.setScreen(new AffinityScreen());
			} else {
				com.jaymospowers.client.menu.MenuTabs.openLast();
			}
		}

		Identifier powerId = power == null ? null : power.id();
		if (!java.util.Objects.equals(powerId, lastPower)) {
			PowerClient old = PowerClients.get(lastPower);
			if (old != null) {
				old.onActiveChanged(player, false);
			}
			PowerClient now = PowerClients.get(powerId);
			if (now != null) {
				now.onActiveChanged(player, true);
			}
			lastPower = powerId;
		}
		// (the Reef's star has put its moves on the keys: their own power's half of them is still)
		power = Powers.keyed(player);
		PowerClient client = power == null ? null : PowerClients.get(powerId);

		// while the symbiote holds the body every power key is "up" and a fresh press struggles against it instead
		boolean seized = com.jaymospowers.client.power.web.WebSymbioteClient.inputLocked();
		if (seized) {
			for (PowerKey key : PowerKey.values()) {
				com.jaymospowers.client.power.web.WebSymbioteClient.strugglePowerKey(key.ordinal(), ABILITY_KEYS[key.ordinal()].isDown());
			}
			com.jaymospowers.client.power.web.WebSymbioteClient.strugglePowerKey(6, modeKey.isDown());
			com.jaymospowers.client.power.web.WebSymbioteClient.strugglePowerKey(7, ultimateKey.isDown());
		}
		// inside someone else's Hush every power key goes dead (counts as released); the symbiote acts on its own regardless
		boolean hushed = power != null && com.jaymospowers.client.power.resonance.ResonanceHushClient.silenced(player);
		seized |= hushed;
		// a prompted finisher's keys are its answers, not abilities
		seized |= false;
		// report ability key changes (a key held while a screen opens counts as released)
		for (PowerKey key : PowerKey.values()) {
			// a locked ability's key does nothing here; the server still says it's locked when it's pressed
			// (0.13.7) on a bomb glider, ability 1 drops its dynamite instead (BombGliderClient)
			boolean physical = !seized && minecraft.gui.screen() == null && (ABILITY_KEYS[key.ordinal()].isDown() || tapped[key.ordinal()] > 0);
			// (0.15.151) a Flame Avatar's R, G and B (sneak + the key beside a power) go to the avatar instead
			boolean avatar = com.jaymospowers.client.power.ember.FlameAvatarClient.route(player, key, physical, wasDown[key.ordinal()]);
			// (Jung) a Wind user's crouch + V is the airflow sense, not V's channel
			boolean sensing = com.jaymospowers.client.power.wind.WindAirSense.route(player, key, physical, wasDown[key.ordinal()]);
			// a symbiote host who isn't a web slinger: with the tendrils out, R and G are theirs
			boolean tendrils = !avatar && !sensing
				&& com.jaymospowers.client.power.web.WebPowerClient.routeHostKey(player, key, physical, wasDown[key.ordinal()]);
			// the Octo Core's arms out (and no symbiote tendrils): R and G are the upper arms, as the tendrils' keys
			boolean arms = !avatar && !sensing && !tendrils
				&& com.jaymospowers.client.rig.RigOctoClient.routeKey(player, key, physical, wasDown[key.ordinal()]);
			// (Andy's picks, 2026-12-24) one born to the Solmeri blood has no power, and the Gravitas moves on these keys
			boolean down = (power != null || com.jaymospowers.mortal.gravitas.GravitasKit.has(player)) && physical && !avatar && !sensing && !tendrils && !arms
				&& !(key == PowerKey.ABILITY_1 && com.jaymospowers.client.armory.BombGliderClient.riding(player) != null)
				// (0.15.53) steering a Kingdoms dragon, ability 1's key (R) is its breath
				&& !(key == PowerKey.ABILITY_1 && steeringDragon(player));
			if (down != wasDown[key.ordinal()]) {
				wasDown[key.ordinal()] = down;
				if (down && power == null && com.jaymospowers.mortal.gravitas.GravitasKit.has(player)) {
					// (Andy, 2026-12-30) Grab and Carry, on whichever key it sits, takes what the crosshair is on
					com.jaymospowers.client.fight.GrabAimClient.send(minecraft);
				}
				ClientPlayNetworking.send(new PowerPayloads.KeyInput(key.ordinal(), down));
				if (down && key == PowerKey.ABILITY_1) {
					com.jaymospowers.client.hud.LessonBox.step(player, com.jaymospowers.client.hud.LessonBox.Lesson.POWER, "first");
				}
				if (client != null && Mastery.isUsable(player, key)) {
					// (0.15.136) a broken limb throws the aim off (LimbUse); the server throws its own
					boolean pressed = down;
					com.jaymospowers.core.wounds.LimbUse.aimed(player, com.jaymospowers.core.wounds.LimbUse.need(power, player, key.id()),
						() -> client.onKey(player, key, pressed));
				}
			}
		}
		// Arsenal's Z is held back a moment: a tap goes through (Pocket Dimension), held it opens the Travel wheel
		boolean modeHeld = com.jaymospowers.client.power.arsenal.ArsenalTravelScreen.filter(minecraft, player, modeKey.isDown(),
			seized || minecraft.gui.screen() != null);
		boolean mode = power != null && !seized && minecraft.gui.screen() == null && (modeHeld || tapped[TAP_MODE] > 0);
		if (mode != modeWasDown) {
			modeWasDown = mode;
			ClientPlayNetworking.send(new PowerPayloads.ModeKey(mode));
			if (client != null) {
				boolean pressed = mode;
				com.jaymospowers.core.wounds.LimbUse.aimed(player, com.jaymospowers.core.wounds.LimbUse.need(power, player, "mode"),
					() -> client.onMode(player, pressed));
			}
		}
		// (0.17.194) a Z Fighter's C is held back a moment: a tap goes through, held it opens the form menu
		boolean ultimateHeld = com.jaymospowers.client.power.zfighter.ZFighterFormMenu.filter(minecraft, player, ultimateKey.isDown(),
			seized || minecraft.gui.screen() != null);
		// (Andy's nanite mob pick u2) Back + C as the scout swarm, and C as The Unbound, are the nanites'
		// (Andy's picks, 2026-12-24) the Solmeri blood, with no power: C is All of It once it has woken or as it wakes, and a lodestone's is Lodestar's pole
		boolean ultimate = (power != null && power.ultimateAnswers(player) || power == null && (com.jaymospowers.mortal.gravitas.Lodestones.has(player)
			|| com.jaymospowers.mortal.gravitas.WholeGold.has(player) || com.jaymospowers.power.web.StarHost.sun(player) || WakingClient.ultimate()))
			&& !com.jaymospowers.client.power.nanite.unbound.UnboundClient.takes(player) && !seized && minecraft.gui.screen() == null && (ultimateHeld || tapped[TAP_ULTIMATE] > 0);
		if (ultimate != ultimateWasDown) {
			ultimateWasDown = ultimate;
			ClientPlayNetworking.send(new PowerPayloads.UltimateKey(ultimate));
			if (client != null) {
				boolean pressed = ultimate;
				com.jaymospowers.core.wounds.LimbUse.aimed(player, com.jaymospowers.core.wounds.LimbUse.need(power, player, "ultimate"),
					() -> client.onUltimate(player, pressed));
			}
		}
		if (minecraft.gui.screen() == null) {
			for (int i = 0; i < tapped.length; i++) {
				tapped[i] = Math.max(0, tapped[i] - 1);
				if (tapDelay[i] > 0 && --tapDelay[i] == 0) {
					tapped[i] = TAP_TICKS;
				}
			}
		}
		PowerClient ticks = PowerClients.get(powerId);
		if (ticks != null && !minecraft.isPaused()) {
			ticks.tick(minecraft, player);
		}
		if (!minecraft.isPaused()) {
			// a symbiote in someone who isn't a web slinger still drives, hangs and crawls them (a web slinger's ticks above)
			com.jaymospowers.client.power.web.WebPowerClient.hostTick(minecraft, player);
		}
		// (0.11.87) the Rig's hover and full flight, before the roll too
		com.jaymospowers.client.rig.RigClient.motion(minecraft, player);
		if (!minecraft.isPaused()) {
			com.jaymospowers.client.wreaths.WreathFlightClient.tick(minecraft, player);
			// after the flight has set this tick's velocity: a barrel roll slides on top of it
			FlightRolls.tick(minecraft, player);
			// (0.15.136) then broken and severed limbs make flying and gliding harder
			com.jaymospowers.client.wounds.LimbMotion.tick(player);
		}
	}
}
