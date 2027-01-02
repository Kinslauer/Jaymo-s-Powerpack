package com.jaymoskingdoms.client;

import com.jaymoskingdoms.DialogueCue;
import com.jaymoskingdoms.FactionType;
import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.JaymosKingdoms;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.DyeColor;

/** The client: how a faction's people look (a guard, the king with his crown, a lord in his overlord's colours, builders by style). */
public final class JaymosKingdomsClient implements ClientModInitializer {
	/**
	 * Skins for roles this client doesn't draw itself (role id → its skin for a render state). Camps and later roles add
	 * theirs here.
	 */
	public static final Map<Integer, Function<FolkState, Identifier>> SKINS = new HashMap<>();

	@Override
	public void onInitializeClient() {
		// Field Guide (in Powers' pack): our badges, seasons and words on its pages
		if (com.jaymoskingdoms.fieldguide.FieldGuide.ON) {
			com.jaymoskingdoms.client.fieldguide.FieldGuideClientTies.init();
		}
		// the Inspect key held on a beast you've locked onto studies it
		com.jaymoskingdoms.client.fieldguide.StudyClient.init();
		// (Andy's menu picks) our items' long tooltip lines wait behind Shift: after every other tooltip listener
		net.minecraft.resources.Identifier fold = net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymoskingdoms", "fold_tooltip");
		net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback.EVENT.addPhaseOrdering(net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE, fold);
		net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback.EVENT.register(fold, (stack, context, flag, lines) -> Ui.foldTooltip(stack, lines));
		// (captive escapes) Powers' kneel stands aside for a captive curled up faking sick
		FeignPose.init();
		// the shape and horse wheels follow Powers' Wheels setting: held or tapped open (Andy's accessibility picks, 2026-12-19)
		WheelTap.init();
		// the pale grove joins the Nether's biomes once every mod's main entrypoint has run
		com.jaymoskingdoms.blossomland.BlossomWilds.addBiomes();
		com.jaymoskingdoms.wild.nest.SilkDeeps.place();
		// (0.7.180) whose names this client's player knows
		com.jaymoskingdoms.Introductions.viewer = () -> net.minecraft.client.Minecraft.getInstance().player;
		// (Andy, 2026-11-23) greeting, bowing, talking and pickpocketing in Powers' list of keys by the crosshair
		com.jaymoskingdoms.ContextLines.register();
		// (Andy, 2026-12-01) what to say to whoever the social lock holds (Hails)
		HailsClient.register();
		HeartPopsClient.register();
		// (Andy 2026-12-15) conversations left unfinished: the wheels' Matter slice
		TalkThreadsClient.register();
		// (Andy, 2026-11-26) and who is too busy to talk just now, as the server tells it
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(com.jaymoskingdoms.ContextBusy.Busy.TYPE,
			(payload, context) -> com.jaymoskingdoms.ContextBusy.heard(payload));
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> com.jaymoskingdoms.ContextBusy.clear());
		// and lines naming someone they don't know call them what they are
		IntroNames.register();
		// great foes' themes, and the trophy stand's item
		com.jaymoskingdoms.client.music.FoeMusicClient.register();
		com.jaymoskingdoms.client.music.SkirmishMusic.register();
		com.jaymoskingdoms.client.music.SceneMusic.register();
		com.jaymoskingdoms.client.music.PlaceMusic.register();
		com.jaymoskingdoms.client.trophies.TrophyStandRenderer.register();
		// the trade cities: a market stall's ware on its counter, and the stall's and order board's card
		ShopStallRenderer.register();
		CityCardScreen.register();
		// a shopkeeper's own window, in place of the plain trade screen
		ShopScreen.register();
		// the name of someone who matters, as they give it
		NameCardClient.register();
		EntityRenderers.register(JaymosKingdoms.FOLK, FolkRenderer::new);
		// the Mohknee tribes red iron shield
		RedIronShieldRenderer.init();
		// (Andy, 2026-11-06) what is beyond this player's tier, off JEI and the recipe book
		TierHidingClient.register();
		// sparkles in the glow-woods at night
		GlowSparkles.register();
		com.jaymoskingdoms.client.glowwood.GlowCreaturesClient.register();
		LocksClient.register();
		BoardTermsClient.register();
		ImpactFxClient.register();
		// a blast's fireball, cloud and dust, by Incoming's laws
		com.jaymoskingdoms.client.blast.BlastSmokeClient.register();
		// (0.7.329) the second batch of Blockbench Workshop creatures
		com.jaymoskingdoms.client.beasts.BeastsClient.register();
		EntityRenderers.register(com.jaymoskingdoms.world.woodland.FallingTree.TYPE, FallingTreeRenderer::new);
		EntityRenderers.register(com.jaymoskingdoms.fight.blasts.ThrownBlock.TYPE, ThrownBlockRenderer::new);
		// 0.7.7: ships under sail, and the client's part in sailing
		EntityRenderers.register(com.jaymoskingdoms.sailing.Ship.TYPE, ShipRenderer::new);
		EntityRenderers.register(com.jaymoskingdoms.sailing.ShipShot.TYPE, context -> new net.minecraft.client.renderer.entity.ThrownItemRenderer<>(context, 1.2F, false));
		ShipClient.init();
		BlockEntityRenderers.register(com.jaymoskingdoms.world.woodland.ChoppedLog.ENTITY, ChoppedLogRenderer::new);
		BlockEntityRenderers.register(com.jaymoskingdoms.world.woodland.TreeStump.ENTITY, ChoppedLogRenderer::new);
		// (Immersive Pillagers picks) the illager caches' Reinforced Chest
		BlockEntityRenderers.register(com.jaymoskingdoms.ReinforcedChest.ENTITY, ReinforcedChestRenderer::new);
		// the armillary sphere's animated rings and its screen
		BlockEntityRenderers.register(com.jaymoskingdoms.astronomy.ArmillarySphereBlock.ENTITY, com.jaymoskingdoms.client.astronomy.ArmillaryBlockEntityRenderer::new);
		com.jaymoskingdoms.client.astronomy.TelescopeClient.register();
		// the scrying orb's living miniature
		// the scrying orb's vision, and the views the server sends of it
		BlockEntityRenderers.register(com.jaymoskingdoms.ScryingOrbBlock.ENTITY, ScryingOrbRenderer::new);
		ScryingOrbRenderer.register();
		ClientPlayNetworking.registerGlobalReceiver(com.jaymoskingdoms.astronomy.ArmillaryNet.Open.TYPE,
				(payload, context) -> context.client().gui.setScreen(new com.jaymoskingdoms.client.astronomy.ArmillaryScreen(payload.pos())));
		// (batch 4) plot stakes' lines, path and grass slabs, wind chimes, the rope lift
		BuildingClient.register();
		EntityRenderers.register(com.jaymoskingdoms.Wagon.TYPE, WagonRenderer::new);
		// 0.5.64: the richest kingdoms' cannons and their balls
		EntityRenderers.register(com.jaymoskingdoms.Cannon.TYPE, CannonRenderer::new);
		// a war party's mangonel and its stone
		EntityRenderers.register(com.jaymoskingdoms.Mangonel.TYPE, MangonelRenderer::new);
		EntityRenderers.register(com.jaymoskingdoms.FieldMortar.TYPE, FieldMortarRenderer::new);
		// the siege engines players build: their models, the gunner's loose and the arc of the shot
		EntityRenderers.register(com.jaymoskingdoms.Trebuchet.TYPE, TrebuchetRenderer::new);
		EntityRenderers.register(com.jaymoskingdoms.BoltThrower.TYPE, BoltThrowerRenderer::new);
		EntityRenderers.register(com.jaymoskingdoms.SiegeBolt.TYPE, SiegeBoltRenderer::new);
		EntityRenderers.register(com.jaymoskingdoms.Bombard.TYPE, BombardRenderer::new);
		EntityRenderers.register(com.jaymoskingdoms.ArrowCart.TYPE, ArrowCartRenderer::new);
		EntityRenderers.register(com.jaymoskingdoms.CoveredRam.TYPE, CoveredRamRenderer::new);
		EntityRenderers.register(com.jaymoskingdoms.Mantlet.TYPE, MantletRenderer::new);
		EntityRenderers.register(com.jaymoskingdoms.SiegeTower.TYPE, SiegeTowerRenderer::new);
		EntityRenderers.register(com.jaymoskingdoms.SiegeTower.GREAT_TYPE, SiegeTowerRenderer::great);
		EntityRenderers.register(com.jaymoskingdoms.FieldMangonel.TYPE, FieldMangonelRenderer::new);
		SiegeEngineClient.register();
		EntityRenderers.register(com.jaymoskingdoms.SiegeStone.TYPE, context -> new net.minecraft.client.renderer.entity.ThrownItemRenderer<>(context, 1.6F, false));
		// (0.7.326) the clockwork golem
		EntityRenderers.register(com.jaymoskingdoms.ClockworkGolem.TYPE, ClockworkGolemRenderer::new);
		// (goblin extras) the goblins' robot (a patched clockwork golem), and the decoy: the sack in the air, the scarecrow on the ground
		EntityRenderers.register(com.jaymoskingdoms.GoblinRobot.ROBOT, ClockworkGolemRenderer::new);
		EntityRenderers.register(com.jaymoskingdoms.GoblinDecoy.SACK, context -> new net.minecraft.client.renderer.entity.ThrownItemRenderer<>(context, 0.9F, false));
		EntityRenderers.register(com.jaymoskingdoms.GoblinDecoy.DUMMY, net.minecraft.client.renderer.entity.ArmorStandRenderer::new);
		EntityRenderers.register(com.jaymoskingdoms.ScoutDrones.DRONE, ScoutDroneRenderer::new);
		EntityRenderers.register(com.jaymoskingdoms.spared.SparedGate.MACHINE_TYPE, SparedMachineRenderer::new);
		EntityRenderers.register(com.jaymoskingdoms.spared.SparedFoundry.ARMS_TYPE, SparedArmsRenderer::new);
		// (0.7.529) town golems
		EntityRenderers.register(com.jaymoskingdoms.TownGolem.TYPE, TownGolemRenderer::new);
		// RPG classes patch 7: an earth Sorcerer's golem
		EntityRenderers.register(com.jaymoskingdoms.EarthGolem.TYPE, EarthGolemRenderer::new);
		// rpg-classes-8: a Sorcerer's summoned spirit (fire spirit, frost wraith, storm hawk...)
		EntityRenderers.register(com.jaymoskingdoms.ArtSpirit.TYPE, ArtSpiritRenderer::new);
		// GeckoLib mobs: the barrow beetle, the draugr, the silver skeleton and the Skeleton Lord
		com.jaymoskingdoms.client.inhabitants.InhabitantsClient.register();
		// the storm's cloud and elemental (storm.StormEntities, with Spell Engine only)
		if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("spell_engine")) {
			com.jaymoskingdoms.client.storm.StormClient.register();
		}
		EntityRenderers.register(com.jaymoskingdoms.films.FilmActor.TYPE, com.jaymoskingdoms.client.films.FilmActorRenderer::new);
		// staged bosses' bars (before the films, so a film still hides them) and the Elemental Titans
		com.jaymoskingdoms.client.bosses.TitansClient.register();
		// the officer's armour and the future's gear (Armor Model API only)
		if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("armor_model_api")) {
			com.jaymoskingdoms.client.officer.OfficerArmourClient.register();
			// and the future's people's helmets, carriers, masks and vests
			com.jaymoskingdoms.client.future.FutureGearClient.register();
		}
		// the Lost Ender Empire's and the great foes' renderers (ported from Celestial Ascent)
		com.jaymoskingdoms.client.bosses.SkyBossesClient.register();
		com.jaymoskingdoms.client.films.LoreFilmClient.register();
		com.jaymoskingdoms.client.films.BossIntroClient.register();
		com.jaymoskingdoms.client.films.PlaceIntroClient.register();
		HandsOff.register();
		LogCarryClient.register();
		// the Family farmhand's wake-up talk, letterboxed (FarmhandWake)
		com.jaymoskingdoms.client.films.FarmWakeFilmClient.register();
		com.jaymoskingdoms.client.scenes.StorySceneClient.register();
		com.jaymoskingdoms.client.scenes.SpokenSpells.register();
		EntityRenderers.register(com.jaymoskingdoms.Cannonball.TYPE, context -> new net.minecraft.client.renderer.entity.ThrownItemRenderer<>(context, 1.4F, false));
		// a handgonne's or an arquebus's ball (EarlyGuns)
		EntityRenderers.register(com.jaymoskingdoms.GunBall.TYPE, context -> new net.minecraft.client.renderer.entity.ThrownItemRenderer<>(context, 0.5F, false));
		// (0.7.237) a spirit's javelin is its trail: nothing to draw
		EntityRenderers.register(com.jaymoskingdoms.spirits.SpiritJavelin.TYPE, net.minecraft.client.renderer.entity.NoopRenderer::new);
		// (0.7.279) a spirit's floating hand (far hand, catch)
		com.jaymoskingdoms.client.spirits.SpiritHandRenderer.register();
		EntityRenderers.register(com.jaymoskingdoms.Dynamite.TYPE, context -> new net.minecraft.client.renderer.entity.ThrownItemRenderer<>(context, 0.9F, false));
		// (0.7.310) a Bio-built's buds, small copies of their maker
		BioBudRenderer.register();
		RisenOrcRenderer.register();
		LongDefenceFighterRenderer.register();
		// (Awakening pick) the Cordon
		CordonRenderer.register();
		CampSkins.register();
		GoblinSkins.register();
		// 0.5.45: orcs
		OrcSkins.register();
		// (0.7.42) pirates and the kingdoms' sailors
		PirateSkins.register();
		// 0.5.37: the casters
		SorcerySkins.register();
		com.jaymoskingdoms.client.lootgoblins.LootGoblinRenderer.register();
		com.jaymoskingdoms.client.wild.WildRenderer.register();
		com.jaymoskingdoms.client.monsters.LegendRenderer.register();
		com.jaymoskingdoms.client.monsters.MocBeastsClient.register();
		com.jaymoskingdoms.client.monsters.MimeRenderer.register();
		com.jaymoskingdoms.client.monsters.MireMonstersClient.register();
		com.jaymoskingdoms.client.monsters.CorpseEatersClient.register();
		com.jaymoskingdoms.client.monsters.BurrowImpsClient.register();
		com.jaymoskingdoms.client.monsters.FrostGiantsClient.register();
		com.jaymoskingdoms.client.seas.BosunAnchorRenderer.register();
		com.jaymoskingdoms.client.soulslike.SoulsClient.register();
		// Bosses of Mass Destruction (LGPL-3.0, miyo6032)
		com.jaymoskingdoms.client.bomd.BomdClient.register();
		com.jaymoskingdoms.client.starlight.StarlightClient.register();
		// The Graveyard, folded in: its renderers, screens, particles and the chronicle
		new com.jaymoskingdoms.graveyard.fabric.GraveyardClientFabric().onInitializeClient();
		// (0.7.145) the Aether's Giants
		com.jaymoskingdoms.client.remnants.GiantRenderer.register();
		com.jaymoskingdoms.client.nightfall.NightfallClient.register();
		com.jaymoskingdoms.client.reaped.ReapedClient.register();
		com.jaymoskingdoms.client.illagers.IllagerKindsClient.register();
		com.jaymoskingdoms.client.creatures.CreaturesClient.register();
		com.jaymoskingdoms.client.deep.DeepBeastRenderer.register();
		// 0.7.131: the Hornkin of the Nether
		com.jaymoskingdoms.client.nether.HornkinRenderer.register();
		com.jaymoskingdoms.client.nether.ImpRenderer.register();
		com.jaymoskingdoms.client.powder.ExplosivesClient.register();
		// (0.7.518) the patron champions
		com.jaymoskingdoms.client.champions.ChampionRenderer.register();
		// the patrons' colossi (the strike and the hunt)
		com.jaymoskingdoms.client.champions.ColossusRenderer.register();
		// the patrons' shades (the haunting)
		com.jaymoskingdoms.client.champions.ShadeRenderer.register();
		GreatNecromancerRenderer.register();
		// medieval picks: the old age's rulers and their guard
		com.jaymoskingdoms.client.oldage.OldAgeClient.register();
		// (0.7.206) whaling: great whales, their carcasses, harpoons and their lines
		com.jaymoskingdoms.client.whaling.GreatWhaleRenderer.register();
		com.jaymoskingdoms.client.nethermaw.NethermawRenderer.register();
		AnglerFloatRenderer.register();
		RodHands.register();
		MobAnimations.register();
		PullerPose.register();
		// 0.5.50: a pickpocket's arm in the pocket
		PickpocketPose.register();
		// (0.7.184) handshakes: the arms, and your own as a film
		HandshakePose.register();
		// a caster's hands at their work
		CastPose.register();
		GunAimPose.register();
		TalkPose.register();
		com.jaymoskingdoms.client.scenes.ScenePose.register();
		TalkMarks.register();
		// a horde's dead: how they move (HordeKinds)
		HordePoses.register();
		// (0.7.290) a Rubber-folk swallowing: the rubber over the foe, the swell after
		RubberEngulf.register();
		// the level's entities walked once a frame for the effects drawn over them
		FrameEntities.register();
		ShackleTether.register();
		StoneSenseClient.register();
		ScreenGlowClient.register();
		BioTailEngulf.register();
		RubberStomachView.register();
		HandshakeCinematic.register();
		PrivateWordsClient.register();
		GlimpseClient.register();
		// a villager and a player talking: letterbox bars and a camera on whoever speaks
		DialogueCinematic.register();
		TalkBreak.register();
		SpeechBubbles.register();
		DownedSubtitles.register();
		Earshot.register();
		// (0.7.454) which Interact-page actions a villager offers
		InteractActionsClient.register();
		// 0.5.29: quest givers' screens, marks and the tracker
		QuestClient.register();
		// (0.7.264, Andy's NOEA picks) the party list on the HUD
		PartyClient.register();
		CompanionsScreen.register();
		// 0.5.50: the traveller's journal on M
		JournalClient.register();
		// toasts and the life aim's page wait for the first steps after joining, and for any film's end
		FirstSteps.register();
		AimPageClient.register();
		// (village mods 5) what the town is doing, on a book page
		TownDoingsClient.register();
		// lightweight villager thought bubbles over heads
		ThoughtBubblesClient.register();
		// 0.7.649: Kingdoms' tabs on Jaymo's Powers' character menu (H), when Powers is loaded
		MenuCompat.register();
		// (0.7.490) Hordes, Orc war journals: the Lore Codex screen
		LoreCodexClient.register();
		// 0.7.55: the wardrobe (MCA's editor, clothes only) from the inventory
		Wardrobe.register();
		// hair that grows, the tailor's chair, and cut hair drawn from whatever texture the packs give (with MCA)
		com.jaymoskingdoms.client.hair.HairClient.register();
		// 0.5.52: the skill tree (K)
		SkillScreen.register();
		// 0.7.220: players' job titles (over their heads and in the tab list)
		JobTitles.register();
		// Esc on character creation opens the pause menu, and the screen comes back after it (first, so the screen that
		// was up comes back before the screens' own ticks open them anew)
		CreationPause.register();
		// 0.6.0: the class screen (on first joining, and after a Writ of Rebirth)
		ClassScreen.register();
		HeritageScreen.register();
		LifeStoryScreen.register();
		StoryHoldScreen.register();
		// "Who are you?" typed on black on a first join and a first rebirth, before the story
		StoryIntroScreen.register();
		SignInScreen.register();
		// 0.7.238: black over the world from the story until MCA's creator
		StoryCurtain.register();
		KeptMusicSetting.register();
		NarratorSetting.register();
		LineageScreen.register();
		// (0.7.519) an envoy's offer, and the sovereign's desk
		EnvoyScreen.register();
		// the sentence paper at the end of a hearing (Hearings)
		SentencePaperScreen.register();
		RulersDeskScreen.register();
		// 0.7.201: letters and messenger pigeons
		LetterScreen.register();
		// (0.7.535) a patron's book of commandments
		CommandmentsScreen.register();
		// (0.7.234) the Pin and Rotary lockpicking games
		LockpickScreen.register();
		// (0.7.266) the road screen a ride to another settlement goes by on
		TravelScreen.register();
		PigeonRenderer.register();
		// 0.7.82: the world tier screen (from the skill screen, or its own key)
		TierScreen.register();
		FollowersScreen.register();
		HostOrdersScreen.register();
		QuickOrderKeys.register();
		// (medieval picks) who holds what, on Xaero's Minimap when it's loaded
		XaeroRealms.register();
		// a new life starts with a blank Ember's Atlas map, and death markers stay out of the world
		LifeMarksClient.register();
		QuestMarksClient.register();
		TableTalkScreen.register();
		LoanScreen.register();
		ClassKeys.register();
		DarkvisionSetting.share();
		MagicKeys.register();
		// Mutant Monsters' mutant zombie dressed as one of the present's old dead, not in the game's cyan and blue
		// (kingdoms/tools/gen_mutant_dead.py; the pack's texture is drawn over the mod's own)
		if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("mutantmonsters")) {
			net.fabricmc.fabric.api.resource.v1.ResourceLoader.registerBuiltinPack(JaymosKingdoms.id("mutant_dead"),
				net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer(JaymosKingdoms.MOD_ID).orElseThrow(),
				net.minecraft.network.chat.Component.literal("Jaymo's Kingdoms: the mutant zombie as one of the old dead"),
				net.fabricmc.fabric.api.resource.v1.pack.PackActivationType.ALWAYS_ENABLED);
		}
		// whom a harness piece was fitted to (Fitting)
		net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
			java.util.UUID to = stack.get(com.jaymoskingdoms.Fitting.FITTED);
			net.minecraft.client.player.LocalPlayer me = net.minecraft.client.Minecraft.getInstance().player;
			if (to != null) {
				lines.add(net.minecraft.network.chat.Component.translatable(me != null && me.getUUID().equals(to) ? "tooltip.jaymoskingdoms.fitted.you"
					: "tooltip.jaymoskingdoms.fitted.other").withStyle(net.minecraft.ChatFormatting.GRAY));
			}
		});
		// where a thing came from, stolen marks, heirlooms (Provenance)
		ProvenanceTooltips.register();
		// what a weapon has done, and a relic's carvings (WeaponDeeds)
		WeaponDeedsTooltips.register();
		// what a weapon asks of its wielder and how it grows with them (GearDemands)
		GearDemandsTooltips.register();
		CreativeRelicTooltips.register();
		// the dog: its whistle wheel, tricks drawn, looks (DogTricks, Hounds)
		com.jaymoskingdoms.client.dog.DogTricksClient.register();
		FamiliarClient.register();
		ThrallRideClient.register();
		com.jaymoskingdoms.client.mythos.OwlSightClient.register();
		// the hanging tree's crows, in the familiar raven's coat
		EntityRenderers.register(com.jaymoskingdoms.world.animals.Crow.TYPE, CrowRenderer::new);
		com.jaymoskingdoms.client.harvest.HarvestClient.register();
		CombatArtKey.register();
		// (0.7.381) Weapon Forms: the belt strip, the chain counter, the belt screen
		com.jaymoskingdoms.client.forms.FormsClient.register();
		// (0.7.550) Spell Engine's skill bar placed as the left dock's lowest row, under the body row
		com.jaymoskingdoms.client.hud.SkillBarDock.register();
		// the experience meter: drops in at the top when a skill pillar or a job gains experience
		com.jaymoskingdoms.client.hud.SkillMeter.register();
		// (0.7.361) Valor: the N key, the pool's bar, Senses
		ValorClient.register();
		GravitasClient.register();
		SolmeriRings.register();
		LighthouseBeams.register();
		// (0.7.383) the Knife school's marked quarry and thrown bolas
		com.jaymoskingdoms.client.forms.KnifeClient.register();
		// the spell tomes left click (press and release go to the server)
		TomeClient.register();
		PurseCoins.register();
		// the worn purse's icon in the inventory, with every coin you carry
		PurseIcon.init();
		TomeFloat.register();
		WerewolfKey.register();
		PaceKey.register();
		FrostPrisonKey.register();
		KeyLive.register();
		HeritageWheelClient.register();
		SorcererJumpClient.register();
		MageMantleClient.register();
		LeanClient.register();
		WallLeanPose.register();
		NightGiftsClient.register();
		VampireBloodHud.register();
		BloodVision.register();
		// (0.7.471) blood thirst: veins creep in from the screen edges
		ThirstVeins.register();
		// 0.7.185: the blood fever's and the wolf's holds (they walk you; each key a heave against them)
		SeizureClient.register();
		// (0.7.465) the Grue driving its host
		com.jaymoskingdoms.client.spirits.GrueClient.register();
		// 0.7.332: the blood turns your head toward a player in sight; a torch-holder sees a vampire's shadow lag
		BloodTurn.register();
		HunterSense.register();
		// 0.7.332: a werewolf's own screen (mood, the moon's pull, the morning after), the scent trail, and the tells others can spot
		WolfScreen.register();
		ScentClient.register();
		WolfTells.register();
		ClothesColourClient.register();
		MasonScreen.register();
		// a realm's town plan, from a blank building plan or a mason's table on its land
		TownPlanScreen.register();
		// a building seen before it's hired, or a design at the mason's table, as a turnable model
		HouseViewScreen.register();
		// a landmark's name and kind (Wayfarers)
		LandmarkScreen.register();
		PlanGhosts.register();
		// a held plan's plot outlined, before it's laid and after
		MasonPreview.register();
		// (Andy's pick c2) the marshal's staff: those picked outlined, and the ghost of an order held down
		MarshalStaffClient.register();
		// 0.7.332: the victim's memory of the biter, and kin heard in each other
		VictimClient.register();
		KinshipClient.register();
		WarriorFury.register();
		BruteRageHud.register();
		DeedWordsClient.register();
		ComposureHud.register();
		SparkCrystalHud.register();
		OwnSpeechHud.register();
		BloodReservoirHud.register();
		// (defence disciplines) a locked-on enemy's passive blocks
		// BWM batch 5: the gloom's whispers and dark edges
		GloomClient.register();
		// the scourge's green, stuttering view
		ScourgeClient.register();
		FifthClient.register();
		// occult exposure (unease, ethereal sight, the unveiled) and the living nightmare's phantoms
		OccultClient.register();
		NightmareClient.register();
		// (Andy's pick B1) echoes, called up with a soul fire lantern
		EchoesClient.register();
		// (0.7.330) a werewolf's, an ape's or a disguise's voice, through Simple Voice Voice Changer when loaded
		VoiceMaskClient.register();
		// 0.7.111: the awareness gauge (mob senses)
		SensesClient.register();
		HiddenBladeClient.register();
		CaseMarkClient.register();
		VampireLooks.register();
		StakeLayer.register();
		// (Andy's pick c5) a soldier's rank on their helm: a plume, a feather or a crest
		RankCrests.register();
		TalkScreen.register();
		AskHails.register();
		TaleBookShot.register();
		WakeShot.register();
		ErrandShots.register();
		TaleBeatsClient.register();
		IllagerTalkScreen.register();
		GameScreen.register();
		RecallScreen.register();
		RenegeScreen.register();
		VowBookScreen.register();
		ChalkClient.register();
		ResearchScreen.register();
		MimicBenchScreen.register();
		BoutBracketScreen.register();
		MaskedFacesClient.register();
		CelebrationsClient.register();
		CastOutMap.register();
		// 0.6.6: lunar events' colours
		MoonClient.register();
		// the Wither's night: the sky stays dark while one lives
		WitherNightClient.register();
		// the Wither's own look, animations and glow
		com.jaymoskingdoms.client.wither.WitherRenderer.register();
		HordeDaysClient.register();
		// the real night sky: the HYG catalog's stars and the 88 constellation figures,
		// drawn as camera-centred sky geometry at night (never replaces the vanilla sky renderer)
		com.jaymoskingdoms.client.astronomy.SkyClient.register();
		// the Astronomer's Journal, and the armillary's reading answers
		com.jaymoskingdoms.client.astronomy.AstronomersJournalClient.register();
		// a click on the Sun (dazzling before Optics)
		com.jaymoskingdoms.client.astronomy.SunMoonClient.register();
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(DarkNights::tick);
		// (Andy, 2026-12-16) mounts and flight gallop on a double tap of W too: sprint is off Left Ctrl
		Running.init();
		// 0.7.5: bed rest and the timelapse night (the bed's darkness, the Sleep button)
		RestClient.register();
		CuddleClient.register();
		// (Andy, 2026-12-09) C with no power: a fire Sorcerer's Rain of Fire (Powers runs this on the press; the server checks the rest)
		net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().put("jaymoskingdoms:powerless_ultimate", (Runnable) () -> {
			if (net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.canSend(com.jaymoskingdoms.RainOfFire.Key.TYPE)) {
				net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new com.jaymoskingdoms.RainOfFire.Key());
			}
		});
		ArmoryLayer.register();
		QuiverLayer.register();
		WaistDrum.register();
		// (0.7.478) the suit leggings bring with them when nothing covers the chest
		UnderArmourLayer.register();
		// (0.7.326) the Reverent Warplate
		ReverentLayer.register();
		// the late-medieval harness: its layer, its screen and tab, the visor key and the view through a lowered visor
		HeraldryLayer.register();
		CapeLayer.register();
		// (fighting AI patch 7) a bandit's or assassin's shield, or put-away blade, on the back
		BackGearLayer.register();
		GolemLiveryLayer.register();
		ShorePaint.register();
		GolemGearLayer.register();
		HeraldryClient.register();
		// (Andy, 2026-10-29) the Mad Tinkerer's sanguine outfit (an MCA villager's)
		TinkererOutfit.register();
		PatrolUniformLayer.register();
		// 0.7.23: Verdants' antennae
		VerdantLook.register();
		// 0.7.75: the Emberborn's glowing embers and eyes, and flames off their hands
		EmberLook.register();
		WrothLook.register();
		BlightLook.register();
		FarmerDirtLook.register();
		KarmaLook.register();
		ValorLook.register();
		ValorWingsLook.register();
		// 0.7.79: every other heritage's look (Heartlander and Warrior-born aside)
		HeritageLooks.register();
		IllagerPlayerBody.register();
		// ((Andy's slip pick u1, 2026-12-18) Jaymo's Powers' ] wheel: Slip the shackle, in Utility, only while you're in one)
		net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().put("jaymoskingdoms:slip_shackle_has",
			(java.util.function.Predicate<net.minecraft.world.entity.player.Player>) player -> com.jaymoskingdoms.StoryHard.shackledHere(player));
		net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().put("jaymoskingdoms:slip_shackle_use", (Runnable) () -> {
			if (net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.canSend(com.jaymoskingdoms.StoryHard.SlipShackle.TYPE)) {
				net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new com.jaymoskingdoms.StoryHard.SlipShackle());
			}
		});
		ManaClient.register();
		PupfishGlow.register();
		// 0.7.415: the moon-cursed's red screen under a blood moon
		MoonCurseClient.register();
		com.jaymoskingdoms.client.spirits.SpiritKey.register();
		com.jaymoskingdoms.client.spirits.SpiritArms.register();
		com.jaymoskingdoms.client.spirits.SpiritManifest.register();
		com.jaymoskingdoms.client.spirits.ReaperClient.register();
		com.jaymoskingdoms.client.spirits.ManaWings.register();
		com.jaymoskingdoms.client.spirits.SpiritHud.register();
		com.jaymoskingdoms.client.spirits.SpiritVoiceSound.register();
		com.jaymoskingdoms.client.spirits.ClashCinematic.register();
		// (0.7.467) the barrage clash: the key read every frame, the beat, the drum track
		com.jaymoskingdoms.client.spirits.BarrageClient.register();
		// villagers' heritage looks (MCA's and the folk)
		VillagerLooks.register();
		MutationLooks.register();
		// a flogged back's welts until they heal (Hearings)
		WeltsLook.register();
		BrandLook.register();
		CrestLook.register();
		DarkEyes.register();
		// the old dead's eyes that glow at night, and Tissou's Zombie Pack kept to the future
		DeadEyes.register();
		// and the pieces of those that rose in a body of their own (the Gravebound, the Starveling, the Fallen Soldier)
		RisenBodyLayer.register();
		BoneBodyLayer.register();
		TissouPack.register();
		// (0.7.490) the Beastfolk's ears, tails, wings and legs, the fae's wings and sprigs (players and villagers)
		BeastParts.register();
		FrostTechLayer.register();
		// (0.7.486) the sea-blooded Tideborn's parts (players and villagers)
		SeaParts.register();
		// snouts, beaks, fangs and horns on the looks whose faces were only painted (players and villagers)
		FaceParts.register();
		// (heritage faces, 2026-12-11) a Stoneborn's stones over the head and arms, as grown (players and villagers)
		StoneLook.register();
		// (heritage faces, 2026-12-11) every other look's raised parts, and the zombies' new head
		HeritageFaces.register();
		// (heritage faces) the Emberborn's crackle and pop, the Ashen's falling ash
		EmberAmbience.register();
		// (0.7.292) goblins and orcs as MCA villagers
		GreenskinLooks.register();
		// a Hornkin player's bull head
		HornkinPlayerLook.register();
		// (0.7.616, Rivals patch 1) the marks captains carry back
		CaptainMarks.register();
		StoryChains.register();
		// (0.7.619) the brand of your Bane-to-be, seen by you alone
		BaneBrand.register();
		// (0.7.620) the marks that end it, carved at a grindstone
		BaneMarksScreen.register();
		// (0.7.618, Rivals patch 3) the ladder screen
		LadderScreen.register();
		// 0.5.34: Jaymo's Equestrian (gaits, the stamina HUD, coats, war elephants)
		com.jaymoskingdoms.client.equestrian.EquestrianClient.register();
		// 0.7.137: the wind dragons (Notus: its model, flight, breath key, trust and stamina HUD)
		com.jaymoskingdoms.client.dragons.DragonsClient.register();
		// 0.6.12: storm clouds, tornado funnels and the rain under a storm
		com.jaymoskingdoms.client.disasters.StormsClient.register();
		// the sea's own weather: fog banks, whirlpools, the glowing tide
		StackTop.register();
		SeaEventsClient.register();
		SeaSwell.register();
		// 0.7.31: sandstorms, blizzards and hail (stage 2)
		com.jaymoskingdoms.client.disasters.CalamitiesClient.register();
		// the Last Bell's map and visions, and the great disasters' sky
		com.jaymoskingdoms.client.disasters.LastBellClient.register();
		// downpours, morning mist, sand winds, auroras and livelier fire
		com.jaymoskingdoms.client.disasters.SkiesClient.register();
		com.jaymoskingdoms.client.disasters.SnowfallClient.register();
		com.jaymoskingdoms.client.disasters.SnowPowderClient.register();
		com.jaymoskingdoms.client.disasters.SnowSoundsClient.register();
		com.jaymoskingdoms.client.disasters.WindSigns.register();
		com.jaymoskingdoms.client.disasters.WindFeel.register();
		com.jaymoskingdoms.client.disasters.WindSounds.register();
		com.jaymoskingdoms.client.disasters.SunShade.register();
		// sunbeams down through shallow water
		SeaLight.register();
		// layered clouds instead of the game's single sheet
		com.jaymoskingdoms.client.disasters.CloudDecks.register();
		com.jaymoskingdoms.client.disasters.CloudFog.register();
		com.jaymoskingdoms.client.disasters.RainVeils.register();
		com.jaymoskingdoms.client.disasters.TornadoFunnels.register();
		com.jaymoskingdoms.client.disasters.QuakeSway.register();
		com.jaymoskingdoms.client.disasters.ShockwavesClient.register();
		com.jaymoskingdoms.client.disasters.PlantBend.register();
		// 0.7.509: the patrons screen, the boon menu and the boon key
		PatronKeys.register();
		// the four art keys (Soul, Claw, Wild, Sun)
		ArtKeysClient.register();
		HeldThrowClient.register();
		// the Hunter's five sign keys
		HunterSignsClient.register();
		// the Hunter's senses, adrenaline pips and swords' key (after the signs, whose key heading it shares)
		HunterWaysClient.register();
		// the Monk's Way of Force: the force bar, and the class key held for Hundred Fists
		WayOfForceClient.register();
		// the grave knight (RPG classes patch 6): a carved blade's path in its tooltip
		GraveKnightClient.register();
		// the Ranger's archer crossroads: the crafted arrows, the venom flask and the decoys
		ArcherWaysClient.register();
		com.jaymoskingdoms.client.nightforms.NightFormsClient.register();
		// the Cleric's medallion board
		MedallionClient.register();
		// 0.5.47: stablehands' and farriers' screens (the scroll kept when one comes again after a button)
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(com.jaymoskingdoms.StableNet.Open.TYPE, (payload, context) -> {
			int scroll = context.client().gui.screen() instanceof StableScreen was && was.workerId() == payload.workerId() ? was.scroll() : 0;
			context.client().gui.setScreen(new StableScreen(payload, scroll));
		});
		// the server says whose turn it is in an NPC talk: swap the letterbox camera
		ClientPlayNetworking.registerGlobalReceiver(DialogueCue.TYPE, (payload, context) -> {
			context.client().execute(() -> {
				if (payload.speaker() == null) {
					DialogueCinematic.stop(context.client());
				} else if (payload.speaker() == DialogueCue.Speaker.BROKEN) {
					// (something pulled them away: the talk ends now, their last words left in view a moment)
					DialogueCinematic.broken(context.client(), payload.villager());
				} else if (payload.speaker() == DialogueCue.Speaker.SETTLED) {
					// (you've had your answer: the talk closes by itself if you leave it be)
					TalkRest.settled(payload.villager());
				} else {
					DialogueCinematic.cue(context.client(), payload.villager(), payload.speaker());
				}
			});
		});
	}

	/** Their render state: which of them it is, its faction's style (type ordinal), and the dye it wears (-1 for none). */
	public static final class FolkState extends HumanoidRenderState {
		public int role;
		public int style;
		public int color = -1;
		/** Its land's skin group ({@link com.jaymoskingdoms.Climate#skinGroup}), and which face it has (from its UUID, the same on every client). */
		public int skinGroup;
		public int variant;
	}

	/** Humanoid, in armour (theirs is real armour), with a skin per role, style and colour. */
	static final class FolkRenderer extends HumanoidMobRenderer<Folk, FolkState, HumanoidModel<FolkState>> {
		/** Skin groups' folder names (by {@link com.jaymoskingdoms.Climate#skinGroup}), and faces drawn per group ({@code tools/gen_folk.py}). */
		private static final String[] LANDS = {"temperate", "sunny", "cold"};
		static final int GUARD_FACES = 4, KING_FACES = 2;
		private static final Identifier[][] GUARDS = new Identifier[LANDS.length][GUARD_FACES];
		private static final Identifier[][] KINGS = new Identifier[LANDS.length][KING_FACES];
		/** By land, then dye (temperate: the original skins). */
		private static final Identifier[][] LORDS = new Identifier[LANDS.length][DyeColor.values().length];
		private static final Identifier[][] KINGDOM_FOREMEN = new Identifier[LANDS.length][DyeColor.values().length];
		private static final Identifier[][] KINGDOM_WORKERS = new Identifier[LANDS.length][DyeColor.values().length];
		private static final Identifier VILLAGE_FOREMAN = JaymosKingdoms.id("textures/entity/builder/village_foreman.png");
		private static final Identifier VILLAGE_WORKER = JaymosKingdoms.id("textures/entity/builder/village_worker.png");
		private static final Identifier BARBARIAN_FOREMAN = JaymosKingdoms.id("textures/entity/builder/barbarian_foreman.png");
		private static final Identifier BARBARIAN_WORKER = JaymosKingdoms.id("textures/entity/builder/barbarian_worker.png");

		static {
			for (int land = 0; land < LANDS.length; land++) {
				String sub = land == 0 ? "" : LANDS[land] + "/";
				for (int i = 0; i < GUARD_FACES; i++) {
					GUARDS[land][i] = JaymosKingdoms.id("textures/entity/guard/" + LANDS[land] + "_" + i + ".png");
				}
				for (int i = 0; i < KING_FACES; i++) {
					KINGS[land][i] = JaymosKingdoms.id("textures/entity/king/" + LANDS[land] + "_" + i + ".png");
				}
				for (DyeColor dye : DyeColor.values()) {
					LORDS[land][dye.getId()] = JaymosKingdoms.id("textures/entity/lord/" + sub + dye.getName() + ".png");
					KINGDOM_FOREMEN[land][dye.getId()] = JaymosKingdoms.id("textures/entity/builder/" + sub + "kingdom_foreman_" + dye.getName() + ".png");
					KINGDOM_WORKERS[land][dye.getId()] = JaymosKingdoms.id("textures/entity/builder/" + sub + "kingdom_worker_" + dye.getName() + ".png");
				}
			}
		}

		FolkRenderer(EntityRendererProvider.Context context) {
			super(context, new HumanoidModel<>(context.bakeLayer(ModelLayers.ZOMBIE)), 0.5F);
			this.addLayer(new HumanoidArmorLayer<>(this, ArmorModelSet.bake(ModelLayers.ZOMBIE_ARMOR, context.getModelSet(), HumanoidModel::new),
				context.getEquipmentRenderer()));
			// (0.5.27) goblins' long ears and hooked noses
			this.addLayer(new GoblinSkins.Features(this));
			// (0.5.45) orcs' tusks, brows and ears
			this.addLayer(new OrcSkins.Features(this));
			// (0.5.37) a court wizard's pointed hat
			this.addLayer(new SorcerySkins.Hat(this));
		}

		@Override
		protected void scale(FolkState state, com.mojang.blaze3d.vertex.PoseStack poseStack) {
			super.scale(state, poseStack);
			// (0.5.45) orcs are broader than men
			OrcSkins.broaden(state, poseStack);
		}

		@Override
		public FolkState createRenderState() {
			return new FolkState();
		}

		@Override
		public void extractRenderState(Folk entity, FolkState state, float partialTicks) {
			super.extractRenderState(entity, state, partialTicks);
			state.role = entity.role();
			state.style = entity.style().ordinal();
			state.color = entity.colorId();
			state.skinGroup = Math.clamp(entity.climate().skinGroup(), 0, LANDS.length - 1);
			java.util.UUID uuid = entity.getUUID();
			state.variant = (int)((uuid.getMostSignificantBits() ^ uuid.getLeastSignificantBits()) >>> 33);
		}

		@Override
		public Identifier getTextureLocation(FolkState state) {
			Function<FolkState, Identifier> custom = SKINS.get(state.role);
			if (custom != null) {
				return custom.apply(state);
			}
			int dye = state.color >= 0 && state.color < DyeColor.values().length ? state.color : DyeColor.WHITE.getId();
			int land = state.skinGroup;
			return switch (state.role) {
				case Folk.KING -> KINGS[land][state.variant % KING_FACES];
				case Folk.LORD -> LORDS[land][dye];
				// (a farmer wears a worker's clothes)
				case Folk.FOREMAN, Folk.WORKER, Folk.FARMER, Folk.MINER, Folk.WOODCUTTER, Folk.CARTER, Folk.PULLER, Folk.STABLEHAND, Folk.FARRIER -> builder(state, land, dye);
				default -> GUARDS[land][state.variant % GUARD_FACES];
			};
		}

		private static Identifier builder(FolkState state, int land, int dye) {
			boolean foreman = state.role == Folk.FOREMAN;
			if (state.style == FactionType.VILLAGE.ordinal()) {
				return foreman ? VILLAGE_FOREMAN : VILLAGE_WORKER;
			} else if (state.style == FactionType.BARBARIAN.ordinal()) {
				return foreman ? BARBARIAN_FOREMAN : BARBARIAN_WORKER;
			}
			return foreman ? KINGDOM_FOREMEN[land][dye] : KINGDOM_WORKERS[land][dye];
		}
	}
}
