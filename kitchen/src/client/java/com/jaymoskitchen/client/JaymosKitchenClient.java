package com.jaymoskitchen.client;

import com.jaymoskitchen.client.corpse.CorpseRenderer;
import com.jaymoskitchen.client.corpse.ZombiePlayerModel;
import com.jaymoskitchen.client.corpse.ZombiePlayerRenderer;
import com.jaymoskitchen.corpse.PlayerCorpses;
import com.jaymoskitchen.client.horse.CartClient;
import com.jaymoskitchen.client.mill.MachineRenderer;
import com.jaymoskitchen.client.table.CraftingTableRenderer;
import com.jaymoskitchen.client.horse.SaddlebagLayer;
import com.jaymoskitchen.client.horse.SaddlebagModel;
import com.jaymoskitchen.client.quiver.QuiverLayer;
import com.jaymoskitchen.client.quiver.QuiverModel;
import com.jaymoskitchen.cooking.Prep;
import com.jaymoskitchen.cooking.Station;
import com.jaymoskitchen.corpse.Corpses;
import com.jaymoskitchen.horse.Saddlebags;
import com.jaymoskitchen.mill.Mill;
import com.jaymoskitchen.table.Tables;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import com.jaymoskitchen.net.Payloads;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.renderer.entity.AbstractHorseRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.EquineRenderState;
import net.minecraft.world.entity.EntityTypes;

public class JaymosKitchenClient implements ClientModInitializer {
	@SuppressWarnings("unchecked")
	private static SaddlebagLayer saddlebagLayer(Object renderer, EntityModelSet models) {
		return new SaddlebagLayer((RenderLayerParent<EquineRenderState, EntityModel<EquineRenderState>>) renderer, models);
	}

	@Override
	public void onInitializeClient() {
		// the one message line (the UI overhaul's queue) for Vanilla+: Powers runs its own when it's installed
		if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			com.jaymoskitchen.client.hud.MessageLine.init();
		}
		// the rotted copies of skins and hides aren't kept past the world they were painted for
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
			(handler, client) -> client.execute(com.jaymoskitchen.client.corpse.Dressed::clear));
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client -> com.jaymoskitchen.client.corpse.Dressed.trim());
		// Powers' freerunning, for players without Powers (off when Powers is installed)
		com.jaymoskitchen.client.freerun.KitchenFreerunClient.init();
		com.jaymoskitchen.client.combat.KitchenCombatClient.init();
		com.jaymoskitchen.client.rest.KitchenRestClient.init();
		com.jaymoskitchen.client.fishing.KitchenFishingClient.init();
		com.jaymoskitchen.client.snow.SnowFabricClient.init();
		// Trash Slot's slot beside the helmet, when it's installed
		com.jaymoskitchen.client.compat.TrashSlotSpot.init();
		// (Andy's menu picks) our items' long tooltip lines wait behind Shift: after every other tooltip listener
		net.minecraft.resources.Identifier fold = net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymoskitchen", "fold_tooltip");
		net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback.EVENT.addPhaseOrdering(net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE, fold);
		net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback.EVENT.register(fold, (stack, context, flag, lines) -> KitchenUi.foldTooltip(stack, lines));
		// a corpse is named to the one looking at it only if they can read it (CorpseEntity#reads)
		com.jaymoskitchen.corpse.CorpseEntity.viewer = () -> net.minecraft.client.Minecraft.getInstance().player;
		com.jaymoskitchen.client.corpse.LootGesture.register();
		com.jaymoskitchen.client.corpse.TossHoldClient.register();
		com.jaymoskitchen.client.corpse.SneakPressClient.register();
		com.jaymoskitchen.client.corpse.CarryCard.register();
		// lost limbs drawn as torn stumps, cut clean where a blade took them (ported from Limb by Limb)
		com.jaymoskitchen.client.gore.torn.TornDraw.register();
		com.jaymoskitchen.client.interact.InteractKey.register();
		// (Andy, 2026-12-04) left click held on a body takes hold of it
		com.jaymoskitchen.client.corpse.DragLetGoClient.register();
		com.jaymoskitchen.client.corpse.HeaveHoldClient.register();
		com.jaymoskitchen.client.hands.HandsClient.register();
		com.jaymoskitchen.client.splat.SplatClient.register();
		// Limb by Limb's tear: the jolt, cry and crack, bits of flesh, the heartbeat's spurts and drips, the run down the side
		com.jaymoskitchen.client.gore.blood.TearClient.register();
		com.jaymoskitchen.client.stomach.StomachHud.register();
		com.jaymoskitchen.client.stomach.BitesHud.register();
		// (0.5.25) thirst row, thermometer, heat edges, sips
		com.jaymoskitchen.client.climate.ClimateHud.register();
		// (Hardrock picks) a familiar farm animal shows its hearts
		com.jaymoskitchen.client.farm.FamiliarityHud.register();
		com.jaymoskitchen.client.fresh.FreshTooltip.register();
		com.jaymoskitchen.client.tanning.HideTooltip.register();
		com.jaymoskitchen.client.butchery.BoneStandRenderer.register();
		// (0.5.43) low on water: faint veins at the screen edges
		com.jaymoskitchen.client.climate.DryVeins.register();
		com.jaymoskitchen.client.climate.ParasiteHud.register();
		com.jaymoskitchen.client.climate.ShiverView.register();
		com.jaymoskitchen.client.climate.HeatSway.register();
		com.jaymoskitchen.client.climate.coldsweat.ColdSweatArmourClient.register();
		// (Andy's water picks) scum and midges over foul water, a glint on clear running water
		com.jaymoskitchen.client.climate.WaterSigns.register();
		com.jaymoskitchen.client.herb.PmehTooltip.register();
		com.jaymoskitchen.client.vintner.VintageTooltip.register();
		com.jaymoskitchen.client.olive.OliveTooltips.register();
		// (0.5.1) ragdolls: the bodies the server (or this client, for its own limp player) simulates, drawn here
		com.jaymoskitchen.client.ragdoll.ClientRagdolls.register();
		com.jaymoskitchen.client.ragdoll.RigMeasure.register();
		// (0.5.45) a dragged body follows the hand this client draws
		com.jaymoskitchen.client.ragdoll.DragSim.register();
		com.jaymoskitchen.client.ragdoll.LimpController.register();
		// a shoved person catches their balance
		com.jaymoskitchen.client.ragdoll.BalanceClient.register();
		// Ragdollified plays a dying body's fall; the corpse takes its place where it lands
		com.jaymoskitchen.client.ragdoll.RagdollifiedBridge.register();
		// drinking: the view sways when you're drunk
		com.jaymoskitchen.client.brewing.DrunkSway.register();
		// corpses look like the mob they were; dead players can get back up as zombies wearing their skin
		EntityRendererRegistry.register(Corpses.CORPSE, CorpseRenderer::new);
		EntityRendererRegistry.register(PlayerCorpses.ZOMBIE_PLAYER, ZombiePlayerRenderer::new);
		// rats, and the traps for them
		com.jaymoskitchen.client.rats.RatsClient.register();
		// (0.5.18) a crushed spider's loose legs
		EntityRendererRegistry.register(com.jaymoskitchen.corpse.SpiderCrush.SPIDER_LEG, com.jaymoskitchen.client.corpse.SpiderLegRenderer::new);
		// (0.5.21) chunks of a body blown apart
		EntityRendererRegistry.register(com.jaymoskitchen.corpse.Gibs.GIB, com.jaymoskitchen.client.corpse.GibRenderer::new);
		// their blood drips and spatters only for a player shown the gore
		com.jaymoskitchen.corpse.Gib.drips = gib -> !com.jaymoskitchen.client.corpse.GibRenderer.bloodOff()
			&& !com.jaymoskitchen.client.corpse.StreamerSafe.on() && (!gib.brutal() || com.jaymoskitchen.client.corpse.GibRenderer.brutal());
		ModelLayerRegistry.registerModelLayer(CorpseRenderer.PLAYER_BODY, () -> CorpseRenderer.playerBody(false));
		ModelLayerRegistry.registerModelLayer(CorpseRenderer.PLAYER_BODY_SLIM, () -> CorpseRenderer.playerBody(true));
		ModelLayerRegistry.registerArmorModelLayers(CorpseRenderer.PLAYER_ARMOUR, CorpseRenderer::playerArmour);
		ModelLayerRegistry.registerModelLayer(ZombiePlayerModel.TATTERS, () -> ZombiePlayerModel.tatters(false));
		ModelLayerRegistry.registerModelLayer(ZombiePlayerModel.TATTERS_SLIM, () -> ZombiePlayerModel.tatters(true));

		// the horse drop: wagons and carriages, and saddlebags drawn on horses wearing them
		CartClient.register();
		// (GT New Horizons picks) the food journal and the lunch box
		com.jaymoskitchen.stomach.FoodJournalItem.openScreen = com.jaymoskitchen.client.stomach.FoodJournalScreen::open;
		net.minecraft.client.gui.screens.MenuScreens.register(com.jaymoskitchen.stomach.LunchBox.MENU,
			com.jaymoskitchen.client.stomach.LunchBoxScreen::new);
		// a body's loot screen
		net.minecraft.client.gui.screens.MenuScreens.register(com.jaymoskitchen.corpse.Corpses.LOOT_MENU,
			com.jaymoskitchen.client.corpse.CorpseLootScreen::new);
		// the mill machines' moving parts, loads and leads
		BlockEntityRenderers.register(Mill.MACHINE_ENTITY, MachineRenderer::new);
		// windmills and waterwheels turning
		BlockEntityRenderers.register(com.jaymoskitchen.mill.power.Power.ROTOR_ENTITY, com.jaymoskitchen.client.mill.RotorRenderer::new);
		// (GT New Horizons picks, patch 8) the windsock's sock, and the steam engine's flywheel
		BlockEntityRenderers.register(com.jaymoskitchen.mill.power.Power.WINDSOCK_ENTITY, com.jaymoskitchen.client.mill.WindsockRenderer::new);
		BlockEntityRenderers.register(com.jaymoskitchen.mill.steam.Steam.ENGINE_ENTITY, com.jaymoskitchen.client.mill.SteamEngineRenderer::new);
		// the potter's wheel turning
		BlockEntityRenderers.register(com.jaymoskitchen.mill.machines.PowerMachines.POTTERS_WHEEL_ENTITY, com.jaymoskitchen.client.mill.PottersWheelRenderer::new);
		// the spit: what's roasting on it, turning over the fire
		BlockEntityRenderers.register(com.jaymoskitchen.cooking.spit.SpitBlock.ENTITY,
			com.jaymoskitchen.client.spit.SpitBlockEntityRenderer::new);
		// what's left on crafting tables
		BlockEntityRenderers.register(Tables.CRAFTING_TABLE, CraftingTableRenderer::new);
		// (0.5.28) what's lying on a cutting board
		BlockEntityRenderers.register(com.jaymoskitchen.delight.Delight.CUTTING_BOARD_ENTITY,
			com.jaymoskitchen.client.delight.CuttingBoardRenderer::new);
		com.jaymoskitchen.client.delight.DelightFarmClient.register();
		// the thrown toxic cake, drawn as the cake item
		net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(com.jaymoskitchen.cooking.PoisonedSweets.CAKE_ENTITY,
			net.minecraft.client.renderer.entity.ThrownItemRenderer::new);
		// the stove's grill, and the skillet's models
		com.jaymoskitchen.client.delight.DelightHomeClient.register();
		// (0.5.27) hides hanging on drying racks
		BlockEntityRenderers.register(com.jaymoskitchen.tanning.Hides.DRYING_RACK_ENTITY, com.jaymoskitchen.client.tanning.DryingRackRenderer::new);
		BlockEntityRenderers.register(com.jaymoskitchen.butchery.ButcherShop.BUTCHER_DISPLAY_ENTITY, com.jaymoskitchen.client.butchery.ButcherDisplayRenderer::new);
		ModelLayerRegistry.registerModelLayer(SaddlebagModel.LAYER, SaddlebagModel::createLayer);

		// the quiver worn on players' backs
		ModelLayerRegistry.registerModelLayer(QuiverModel.LAYER, QuiverModel::createLayer);
		ModelLayerRegistry.registerModelLayer(QuiverModel.FLETCHING_LAYER, QuiverModel::createFletchingLayer);
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> {
			if (renderer instanceof AvatarRenderer<?> avatarRenderer) {
				helper.register(new QuiverLayer(avatarRenderer, context.getModelSet()));
			} else {
				// (0.5.23) arrows stuck in creatures (players have the game's own)
				helper.register(stuckArrows(renderer, context));
			}
			// by type: tags aren't loaded yet while renderers are being made
			if (renderer instanceof AbstractHorseRenderer<?, ?, ?> && (entityType == EntityTypes.HORSE
				|| entityType == EntityTypes.ZOMBIE_HORSE || entityType == EntityTypes.SKELETON_HORSE)) {
				helper.register(saddlebagLayer(renderer, context.getModelSet()));
			}
		});

		com.jaymoskitchen.client.season.SeasonTints.register();
		com.jaymoskitchen.client.season.SeasonTooltip.register();
		ClientPlayNetworking.registerGlobalReceiver(Payloads.OpenButcher.TYPE, (payload, ctx) -> ctx.client().gui.setScreen(new ButcherScreen(payload)));
		ClientPlayNetworking.registerGlobalReceiver(Payloads.OpenKitchen.TYPE, (payload, ctx) -> {
			Station station = Station.byIndex(payload.station());
			if (station != null) {
				ctx.client().gui.setScreen(new CookingScreen(payload.pos(), station, payload.stocked()));
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(Payloads.CookUpdate.TYPE, (payload, ctx) -> {
			if (ctx.client().gui.screen() instanceof CookingScreen screen) {
				screen.onUpdate(payload);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(Payloads.OpenPrep.TYPE, (payload, ctx) -> ctx.client().gui.setScreen(
			payload.recipe() == Prep.Recipe.JOINT.ordinal() ? new RollingScreen(payload.pos()) : new PrepScreen(payload.pos(), payload.stocked())));
		ClientPlayNetworking.registerGlobalReceiver(Payloads.PrepUpdate.TYPE, (payload, ctx) -> {
			if (ctx.client().gui.screen() instanceof PrepScreen screen) {
				screen.onUpdate(payload);
			} else if (ctx.client().gui.screen() instanceof RollingScreen screen) {
				screen.onUpdate(payload);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(Payloads.SimUpdate.TYPE, (payload, ctx) -> {
			if (ctx.client().gui.screen() instanceof CookingScreen screen) {
				screen.onSimUpdate(payload);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(Payloads.GrillUpdate.TYPE, (payload, ctx) -> {
			if (ctx.client().gui.screen() instanceof CookingScreen screen) {
				screen.onGrillUpdate(payload);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(Payloads.SpitRip.TYPE, (payload, ctx) -> {
			net.minecraft.client.multiplayer.ClientLevel level = net.minecraft.client.Minecraft.getInstance().level;
			if (level != null) {
				com.jaymoskitchen.client.spit.SpitBlockEntityRenderer.ripAt(payload.pos(), level.getGameTime());
				com.jaymoskitchen.client.spit.TearPose.start(payload.by(), payload.pos(), level.getGameTime());
			}
		});
		}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static net.minecraft.client.renderer.entity.layers.RenderLayer stuckArrows(net.minecraft.client.renderer.entity.LivingEntityRenderer<?, ?, ?> renderer,
		net.minecraft.client.renderer.entity.EntityRendererProvider.Context context) {
		return new com.jaymoskitchen.client.archery.StuckArrowsLayer((net.minecraft.client.renderer.entity.RenderLayerParent) renderer, context);
	}
}
