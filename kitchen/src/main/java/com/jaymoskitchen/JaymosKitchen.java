package com.jaymoskitchen;

import com.jaymoskitchen.cooking.Grill;
import com.jaymoskitchen.corpse.CorpseEntity;
import com.jaymoskitchen.corpse.Corpses;
import com.jaymoskitchen.corpse.PlayerCorpses;
import com.jaymoskitchen.horse.Saddlebags;
import com.jaymoskitchen.farm.Sowing;
import com.jaymoskitchen.mill.Mill;
import com.jaymoskitchen.table.Tables;
import com.jaymoskitchen.cooking.Kitchen;
import com.jaymoskitchen.cooking.Prep;
import com.jaymoskitchen.cooking.Sear;
import com.jaymoskitchen.cooking.Smoke;
import com.jaymoskitchen.cooking.Station;
import com.jaymoskitchen.net.Payloads;
import com.jaymoskitchen.quiver.Quivers;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class JaymosKitchen implements ModInitializer {
	public static final String MOD_ID = "jaymoskitchen";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	@Override
	public void onInitialize() {
		// payload types first: Fabric refuses a receiver for a payload it doesn't know yet (Butchers' butcher_deal
		// crashed the game at startup in 0.4.32)
		Payloads.register();
		// Powers' freerunning, for players without Powers (off when Powers is installed)
		com.jaymoskitchen.freerun.KitchenFreerun.init();
		// and its combat (lock-ons, guards, clashes, Kitchen's own combat mode and strings), likewise
		com.jaymoskitchen.combat.KitchenCombat.init();
		// snow play: scooping, sized and packed snowballs, rolled balls, snow on bodies (port of Snownanigans, MIT)
		com.jaymoskitchen.snow.SnowFabric.init();
		com.jaymoskitchen.blood.Splatter.init();
		// writing in blood, for everyone (with or without Powers)
		com.jaymoskitchen.blood.BloodWriting.init();
		com.jaymoskitchen.rest.KitchenRest.init();
		com.jaymoskitchen.fishing.KitchenFishing.init();
		// (with Jaymo's Powers) a tap on a dead body opens the body menu, with the rows the dead have
		com.jaymoskitchen.corpse.CorpseMenu.register();
		com.jaymoskitchen.interact.Interact.register();
		com.jaymoskitchen.cooking.PlacedSlabs.register();
		com.jaymoskitchen.cooking.hands.HandsOn.register();
		com.jaymoskitchen.ragdoll.RagdollNet.register();
		// (0.5.1) living players going limp (its LIMP attachment is class-loaded here, on both sides)
		com.jaymoskitchen.ragdoll.LivingRagdolls.register();
		com.jaymoskitchen.ragdoll.LearnedRigs.register();
		// mobs knocked limp by heavy blows and big blades (its LIMP attachment is class-loaded here, on both sides)
		com.jaymoskitchen.ragdoll.MobRagdolls.register();
		com.jaymoskitchen.ragdoll.BalanceShoves.register();
		com.jaymoskitchen.ragdoll.GetUp.register();
		// a player down picks how they get up: the roll, the guard, the rising kicks, the toe kick from the floor
		com.jaymoskitchen.ragdoll.RiseMoves.register();
		// dead bodies block the living's way (walk over one slowly, jump or vault a heap), and mobs' paths go round them
		com.jaymoskitchen.ragdoll.BodyBlocks.register();
		// Ragdollified plays a dying body's fall (the corpse lies down where it lands)
		com.jaymoskitchen.compat.RagdollifiedCompat.register();
		// (the shulker bowl first: the End dishes served in it leave one behind)
		com.jaymoskitchen.delight.EnderDelight.registerBowl();
		ModItems.register();
		// (0.5.29) Pmeh grows wild only in jungles and savannas (no more from tall grass)
		com.jaymoskitchen.herb.PmehFarming.register();
		com.jaymoskitchen.fishing.Bait.register();
		Quivers.register();
		com.jaymoskitchen.archery.LegShots.register();
		com.jaymoskitchen.archery.WallPins.register();
		// (0.5.84) the risen dead get up from where they lay
		com.jaymoskitchen.corpse.Reanimation.register();
		com.jaymoskitchen.corpse.RisenBones.register();
		com.jaymoskitchen.archery.StuckArrows.register();
		Corpses.register();
		com.jaymoskitchen.corpse.GoreRules.register();
		// (0.5.18) spiders crushed flat leave loose legs, not a corpse
		com.jaymoskitchen.corpse.SpiderCrush.register();
		// (0.5.21) bodies blown apart by blasts leave flying chunks, not a corpse
		com.jaymoskitchen.corpse.Gibs.register();
		com.jaymoskitchen.corpse.Butchers.register();
		com.jaymoskitchen.corpse.Scavengers.register();
		// zombies bend down over the body they gnaw (GnawPose)
		com.jaymoskitchen.corpse.Gnawing.register();
		PlayerCorpses.register();
		Saddlebags.register();
		// echoes for the layered sounds
		com.jaymoskitchen.sound.Soundscape.register();
		Mill.register();
		// grapes and the vintner's things first: the brews are made from them
		com.jaymoskitchen.vintner.Vintner.register();
		com.jaymoskitchen.brewing.Brewing.register();
		// (k7) the olive and its oil, the amphora, marble
		com.jaymoskitchen.olive.Olives.register();
		com.jaymoskitchen.kitchen.KitchenBlocks.register();
		com.jaymoskitchen.cooking.spit.SpitBlock.register();
		// (0.5.28) Farmer's Delight's pot and pan over a fire, cutting board, feasts, Comfort, cabbages and rice
		com.jaymoskitchen.delight.Delight.register();
		com.jaymoskitchen.delight.BlockBoard.register();
		com.jaymoskitchen.delight.EnderDelight.register();
		// (0.5.33) Farmer's Delight's skillet, stove, cabinets, crates, baskets, canvas, tatami, safety net and canvas signs
		com.jaymoskitchen.delight.DelightHome.register();
		com.jaymoskitchen.delight.HomeComfort.register();
		// (0.5.33) the rest of Farmer's Delight's food: slices, milk bottle, ham, dog food and horse feed, and its pies
		com.jaymoskitchen.delight.DelightDishes.register();
		// (0.5.33) Farmer's Delight's tomatoes, onions, rope, wild crops, rich soil, compost, mushroom colonies, villages
		com.jaymoskitchen.delight.DelightFarm.register();
		com.jaymoskitchen.wok.WokBowl.register();
		// the forager: wild mushrooms, truffles, mycelial soil, cultivation logs and the knife; the Harvest Hive and Bee Jar
		com.jaymoskitchen.forage.Forage.register();
		com.jaymoskitchen.kitchen.OvenHob.register();
		com.jaymoskitchen.cooking.ExplodingPot.register();
		com.jaymoskitchen.kitchen.HobQueue.register();
		com.jaymoskitchen.kitchen.CookingTableBridge.register();
		Tables.register();
		Sowing.register();
		com.jaymoskitchen.farm.Hemp.register();
		// fat, tallow, bark and tanning (its SOAKS attachment is class-loaded here)
		com.jaymoskitchen.tanning.Tanning.register();
		com.jaymoskitchen.tanning.Hides.register();
		// (0.5.51) meat hooks, blood grates and bottled blood (corpse/Hanging does the butchering)
		com.jaymoskitchen.butchery.Butchery.register();
		// poisoned sweets: the toxic cake, chocolates and the gift box
		com.jaymoskitchen.cooking.PoisonedSweets.register();
		// (Butchery picks) the mincer and mince, the butcher's display, head mounts, the barrel of bones
		com.jaymoskitchen.butchery.ButcherShop.register();
		com.jaymoskitchen.butchery.Skeletons.register();
		// rats after food left out, and the traps for them
		com.jaymoskitchen.rats.Rats.register();
		com.jaymoskitchen.farm.Manure.register();
		com.jaymoskitchen.farm.TiredSoil.register();
		// (GT New Horizons picks) slow herds and crowded pens; before Familiarity, so a milked cow gives no extra bucket
		com.jaymoskitchen.farm.Herds.register();
		// (Raw Milk's idea) milk is raw till it's heated
		com.jaymoskitchen.farm.RawMilk.register();
		com.jaymoskitchen.farmwater.FarmWater.register();
		com.jaymoskitchen.farm.Familiarity.register();
		// (GT New Horizons picks) farmland only near water, seeds scratched from dry grass
		com.jaymoskitchen.farm.DryFields.register();
		com.jaymoskitchen.farm.LayingHens.register();
		com.jaymoskitchen.stomach.Stomach.register();
		com.jaymoskitchen.stomach.Bites.register();
		// (GT New Horizons picks) a heart for a varied diet, its food journal (its attachment is class-loaded here), the lunch box
		com.jaymoskitchen.stomach.Variety.register();
		LessonSteps.init();
		com.jaymoskitchen.stomach.LunchBox.register();
		com.jaymoskitchen.hardcore.Hardcore.register();
		com.jaymoskitchen.hardcore.SurvivalPreset.register();
		com.jaymoskitchen.fresh.Freshness.register();
		com.jaymoskitchen.fresh.Curing.register();
		com.jaymoskitchen.fresh.Cheese.register();
		com.jaymoskitchen.season.Seasons.register();
		// (0.5.25) thirst and body heat (their attachments are class-loaded there; its block use goes before the kitchen's)
		com.jaymoskitchen.climate.Climate.register();
		com.jaymoskitchen.stomach.RawFood.register();

		// sneak + right-click with an empty hand: a lit campfire, furnace, smoker or blast furnace opens the kitchen;
		// the top of a wood, stone or slab block opens the prep board (also with Pmeh in hand, to roll a joint)
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || player.isSpectator()) {
				return InteractionResult.PASS;
			}
			// (0.5.31) dragging a carcass: onto a butcher table near it, or let go
			CorpseEntity dragged = CorpseEntity.draggedBy(player);
			if (dragged != null) {
				if (!level.isClientSide()) {
					dragged.dragOnto(player, hit.getBlockPos(), hit.getLocation());
				}
				return InteractionResult.SUCCESS;
			}
			// carrying a corpse: right-clicking a block sets it down there (on top, for a butcher block)
			CorpseEntity carried = CorpseEntity.carriedBy(player);
			if (carried != null) {
				if (!level.isClientSide()) {
					BlockPos clicked = hit.getBlockPos();
					BlockPos hook = com.jaymoskitchen.corpse.Hanging.hookAt(level, clicked, hit.getLocation());
					if (hook != null) {
						// (0.5.51) hung up on a meat hook by its hind legs
						com.jaymoskitchen.corpse.Hanging.hang(carried, player, hook);
						return InteractionResult.SUCCESS;
					}
					BlockState clickedState = level.getBlockState(clicked);
					if (com.jaymoskitchen.cooking.spit.GreatSpitBlock.is(clickedState)) {
						// a dressed carcass heaved onto the great spit, to turn there whole
						com.jaymoskitchen.cooking.spit.GreatSpitBlock.skewer(carried, player, clicked);
						return InteractionResult.SUCCESS;
					}
					if (clickedState.is(net.minecraft.tags.BlockTags.CAMPFIRES) && carried.oneHanded()) {
						// (0.5.77) a small animal laid on the campfire to roast whole (see CorpseEntity#roast)
						carried.putDown(Vec3.atBottomCenterOf(clicked).add(0.0, clickedState.getShape(level, clicked).max(net.minecraft.core.Direction.Axis.Y), 0.0),
							player.getYRot() + 90.0F);
						return InteractionResult.SUCCESS;
					}
					Vec3 at;
					if (Corpses.isButcherBlock(clickedState)) {
						at = CorpseEntity.tableSpot(level, clicked, hit.getLocation(), carried.isBigCarcass());
						if (at == null) {
							player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.corpse.big_table"));
							return InteractionResult.SUCCESS;
						}
					} else {
						// anywhere else it just drops from the arms
						carried.drop(player);
						return InteractionResult.SUCCESS;
					}
					carried.putDown(at, player.getYRot() + 90.0F);
				}
				return InteractionResult.SUCCESS;
			}
			Station heat = Station.of(level, hit.getBlockPos());
			if (player instanceof ServerPlayer reheater && heat != null && heat.heats()
				&& Kitchen.reheat(reheater, hit.getBlockPos(), player.getMainHandItem())) {
				return InteractionResult.SUCCESS;
			}
			boolean sneakingEmptyHanded = player.isShiftKeyDown() && player.getMainHandItem().isEmpty();
			boolean holdingPmeh = player.getMainHandItem().is(ModItems.PMEH);
			if (!sneakingEmptyHanded && !holdingPmeh) {
				return InteractionResult.PASS;
			}
			BlockPos pos = hit.getBlockPos();
			BlockState state = level.getBlockState(pos);
			Station station = Station.of(level, pos);
			if (station == null && sneakingEmptyHanded && state.getBlock() instanceof net.blay09.mods.cookingforblockheads.block.OvenBlock
				&& hit.getDirection() != net.minecraft.core.Direction.UP) {
				// an oven that's off: fall through to its own sneak-click (the door), with a reminder
				if (player instanceof ServerPlayer serverPlayer) {
					serverPlayer.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("message.jaymoskitchen.oven_off"));
				}
				return InteractionResult.PASS;
			}
			if (station == null && sneakingEmptyHanded && state.getBlock() instanceof com.jaymoskitchen.delight.CookwareBlock) {
				// a pot or pan with no fire under it
				if (player instanceof ServerPlayer serverPlayer) {
					serverPlayer.sendOverlayMessage(Component.translatable("message.jaymoskitchen.cookware_cold"));
				}
				return InteractionResult.SUCCESS;
			}
			// cooking by hand: sneaking empty-handed opens the station's recipes, and the one picked is done at the block
			if (com.jaymoskitchen.cooking.hands.HandsOn.on(level)) {
				if (sneakingEmptyHanded && (station != null || Prep.isPrepSurface(level, pos, state, hit.getDirection()))) {
					if (player instanceof ServerPlayer serverPlayer) {
						if (station != null && station != Station.BOARD) {
							com.jaymoskitchen.cooking.hands.HandsOn.menu(serverPlayer, pos, station);
						} else {
							com.jaymoskitchen.cooking.hands.HandsOn.prepMenu(serverPlayer, pos);
						}
					}
					return InteractionResult.SUCCESS;
				}
				return InteractionResult.PASS;
			}
			// a cutting board opens the prep screen below, which has the chopping on it
			if (station != null && station != Station.BOARD && sneakingEmptyHanded) {
				if (player instanceof ServerPlayer serverPlayer) {
					ServerPlayNetworking.send(serverPlayer, new Payloads.OpenKitchen(pos, station.ordinal(), Kitchen.stocked(serverPlayer, pos, station)));
				}
				return InteractionResult.SUCCESS;
			}
			if (Prep.isPrepSurface(level, pos, state, hit.getDirection())) {
				if (player instanceof ServerPlayer serverPlayer) {
					// with Pmeh in hand, go straight to rolling
					int recipe = holdingPmeh ? Prep.Recipe.JOINT.ordinal() : -1;
					ServerPlayNetworking.send(serverPlayer, new Payloads.OpenPrep(pos, recipe, Prep.stocked(serverPlayer, pos)));
				}
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});

		// (0.4.48) carrying a body, right-click a horse (a donkey, mule, llama, camel): it's slung over its back
		net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || player.isSpectator()
				|| !(entity instanceof net.minecraft.world.entity.animal.equine.AbstractHorse horse)) {
				return InteractionResult.PASS;
			}
			CorpseEntity carried = CorpseEntity.carriedBy(player);
			if (carried == null) {
				return InteractionResult.PASS;
			}
			if (!level.isClientSide()) {
				carried.slingOnto(player, horse);
			}
			return InteractionResult.SUCCESS;
		});
		ServerPlayNetworking.registerGlobalReceiver(Payloads.LootBody.TYPE, (payload, ctx) -> {
			if (ctx.player().level().getEntity(payload.entity()) instanceof CorpseEntity corpse) {
				if (payload.sneak()) {
					corpse.sneakTap(ctx.player());
				} else {
					corpse.lootGesture(ctx.player());
				}
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(Payloads.TapBody.TYPE, (payload, ctx) -> {
			if (ctx.player().level().getEntity(payload.entity()) instanceof CorpseEntity corpse) {
				if (payload.second()) {
					corpse.doubleTapped(ctx.player());
				} else {
					corpse.tapTake(ctx.player());
				}
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(Payloads.TossHold.TYPE, (payload, ctx) -> {
			CorpseEntity carried = CorpseEntity.carriedBy(ctx.player());
			if (carried != null) {
				carried.tossHold(ctx.player(), payload.down());
			}
		});
		// Shift + right-click lifts a dragged body. In the arms it opens the body menu.
		ServerPlayNetworking.registerGlobalReceiver(Payloads.HeldMenu.TYPE, (payload, ctx) -> {
			CorpseEntity body = CorpseEntity.carriedBy(ctx.player());
			if (body == null) {
				CorpseEntity dragged = CorpseEntity.draggedBy(ctx.player());
				if (dragged != null) {
					dragged.liftFromDrag(ctx.player());
				}
				return;
			}
			if (body != null && net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().get("jaymos:body_menu_open")
				instanceof java.util.function.Consumer<?> open) {
				@SuppressWarnings("unchecked")
				java.util.function.Consumer<Object[]> opens = (java.util.function.Consumer<Object[]>) open;
				opens.accept(new Object[] {ctx.player(), body});
			}
		});
		// (Andy, 2026-12-04) a right-click while dragging a body heaves it a little way ahead
		ServerPlayNetworking.registerGlobalReceiver(Payloads.HeaveDragged.TYPE, (payload, ctx) -> {
			CorpseEntity dragged = CorpseEntity.draggedBy(ctx.player());
			if (dragged != null) {
				dragged.heaveHold(ctx.player(), payload.down());
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(Payloads.HoldScroll.TYPE, (payload, ctx) -> {
			CorpseEntity dragged = CorpseEntity.draggedBy(ctx.player());
			if (dragged != null) {
				dragged.scrollHold(Math.max(-3, Math.min(3, payload.out())));
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(Payloads.DropCarried.TYPE, (payload, ctx) -> {
			net.minecraft.server.level.ServerPlayer player = ctx.player();
			// the spot pointed at, if any (and within reach: never further than the hand goes)
			Vec3 at = payload.aimed() ? new Vec3(payload.x(), payload.y(), payload.z()) : null;
			if (at != null && (!Double.isFinite(at.x) || !Double.isFinite(at.y) || !Double.isFinite(at.z)
				|| player.getEyePosition().distanceTo(at) > player.blockInteractionRange() + 1.0)) {
				at = null;
			}
			CorpseEntity dragged = CorpseEntity.draggedBy(player);
			if (dragged != null) {
				if (payload.toss()) {
					// Andy (2026-12-01): "make it consistent": sneak + click while dragging takes it up into your arms, as it does
					// someone downed (thrown from there; or "Throw" on the body menu, tapping the body being dragged)
					dragged.liftFromDrag(player);
				} else if (at != null) {
					// "or at least dropping them where your cursor is": swung over onto the block pointed at (Vanilla+: sneak +
					// right-click, Andy 2026-12-12, "telling you if it is too heavy to do so")
					dragged.setDownFromDrag(player, at);
				} else {
					// (0.5.31) let go of a carcass being dragged
					dragged.stopDrag();
				}
				return;
			}
			CorpseEntity carried = CorpseEntity.carriedBy(player);
			if (carried != null) {
				if (!payload.toss() && player.getVehicle() instanceof net.minecraft.world.entity.animal.equine.AbstractHorse horse) {
					// (0.4.48) in the saddle: thrown up over your horse's back behind you (or, too big, it stays in your arms)
					carried.slingOnto(player, horse);
				} else if (payload.toss()) {
					carried.toss(player);
				} else if (at != null) {
					// set down on the block pointed at, not at your feet
					carried.setDownAt(player, at);
				} else {
					carried.drop(player);
				}
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(Payloads.HangOn.TYPE, (payload, ctx) -> {
			// a meat hook clicked while carrying or dragging a carcass: hung there, never let go of
			net.minecraft.server.level.ServerPlayer player = ctx.player();
			CorpseEntity body = CorpseEntity.draggedBy(player);
			if (body == null) {
				body = CorpseEntity.carriedBy(player);
			}
			BlockPos hook = payload.pos();
			if (body == null || !com.jaymoskitchen.butchery.Butchery.isHook(player.level().getBlockState(hook))) {
				return;
			}
			if (!player.isWithinBlockInteractionRange(hook, 1.0)) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.hook.closer"));
				return;
			}
			com.jaymoskitchen.corpse.Hanging.hang(body, player, hook);
		});
		ServerPlayNetworking.registerGlobalReceiver(Payloads.StartCooking.TYPE,
			(payload, ctx) -> Kitchen.start(ctx.player(), payload.pos(), payload.dish(), payload.station()));
		ServerPlayNetworking.registerGlobalReceiver(Payloads.PressStep.TYPE,
			(payload, ctx) -> Kitchen.press(ctx.player(), payload.step()));
		ServerPlayNetworking.registerGlobalReceiver(Payloads.Abandon.TYPE,
			(payload, ctx) -> Kitchen.abandon(ctx.player()));
		ServerPlayNetworking.registerGlobalReceiver(Payloads.GrillAction.TYPE, (payload, ctx) -> {
			if (payload.action() == Payloads.GrillAction.FLIP) {
				Grill.flip(ctx.player());
			} else if (payload.action() == Payloads.GrillAction.SERVE) {
				Grill.serve(ctx.player());
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(Payloads.StartPrep.TYPE,
			(payload, ctx) -> Prep.start(ctx.player(), payload.pos(), Prep.Recipe.byIndex(payload.recipe())));
		ServerPlayNetworking.registerGlobalReceiver(Payloads.FinishRoll.TYPE, (payload, ctx) ->
			Prep.finishRoll(ctx.player(), payload.ground(), payload.evenness(), payload.tears(), payload.rolled()));
		ServerPlayNetworking.registerGlobalReceiver(Payloads.FinishPrep.TYPE,
			(payload, ctx) -> Prep.finish(ctx.player(), payload.water(), payload.oil(), payload.kneaded()));
		ServerPlayNetworking.registerGlobalReceiver(Payloads.SmokeFinish.TYPE,
			(payload, ctx) -> Smoke.finish(ctx.player(), payload.scorchTicks(), payload.coldTicks(), payload.cured()));
		ServerPlayNetworking.registerGlobalReceiver(Payloads.SearFinish.TYPE,
			(payload, ctx) -> Sear.finish(ctx.player(), payload.perfects(), payload.goods(), payload.misses()));
		ServerPlayNetworking.registerGlobalReceiver(Payloads.MinigameFinish.TYPE,
			(payload, ctx) -> com.jaymoskitchen.cooking.Minigames.finish(ctx.player(), payload.a(), payload.b(), payload.c(), payload.d()));
		ServerTickEvents.END_SERVER_TICK.register(Kitchen::tick);
		// The screen's Abandon never arrives when the connection drops, so these sessions would block every station
		// ("station gone") until a restart; Kitchen's own sessions are dropped the same way in Kitchen.tick.
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			java.util.UUID id = handler.player.getUUID();
			com.jaymoskitchen.cooking.Minigames.forget(id);
			Sear.forget(id);
			Smoke.forget(id);
		});
		com.jaymoskitchen.corpse.RodFall.register();
		ServerTickEvents.END_SERVER_TICK.register(Quivers::tick);
		ServerTickEvents.END_SERVER_TICK.register(Grill::tick);
	}
}
