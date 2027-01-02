package com.jaymospowers.power.nanite.server;

import com.jaymospowers.core.Loaded;
import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.power.nanite.form.NanoTools;
import net.minecraft.world.InteractionResult;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import com.jaymospowers.power.nanite.block.NanoBlocks;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import java.util.Map;
import java.util.UUID;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.form.BodyText;
import com.jaymospowers.power.nanite.form.ClimbRules;
import com.jaymospowers.power.nanite.form.NanoArms;
import com.jaymospowers.power.nanite.form.Gestures;
import com.jaymospowers.power.nanite.form.GrappleHold;
import com.jaymospowers.power.nanite.form.GrappleRules;
import com.jaymospowers.power.nanite.form.FormRules;
import com.jaymospowers.power.nanite.form.FormSwitch;
import com.jaymospowers.power.nanite.form.ChameleonRules;
import com.jaymospowers.power.nanite.form.ChillRules;
import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.ThrustRules;
import com.jaymospowers.power.nanite.form.SizeRules;
import com.jaymospowers.power.nanite.form.KineticRules;
import com.jaymospowers.power.nanite.form.LandingRules;
import com.jaymospowers.power.nanite.form.MobCopy;
import com.jaymospowers.power.nanite.form.MobCopyRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.item.NanoItems;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.Prediction;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The world's side of the nanite body: decides when forms start and end,
 * checks requests from players, and applies each form's powers.
 */
public final class NanoServer {
	private NanoServer() {
	}

	/** How far away (blocks) you can copy a block from. */
	public static final double DISGUISE_RANGE = 16.0;
	/** Ticks to wait before trying the boat again where it didn't fit. */
	private static final int BOAT_RETRY = 10;
	/** A press of jump this short (ticks) is a tap: it brings back a boat you jumped out of (holding jump just swims up). */
	private static final int BOAT_TAP = 5;
	/** Out of the water this long (ticks), and the boat comes by itself again next time. */
	private static final int BOAT_OFF_RESET = 10;
	/**
	 * Under the water this long (ticks) without crouching, and the boat gives up and you swim (pushed under, say). Not at
	 * once: a boat made from a swimmer treading water starts low, with its top under the water, and floats up in about
	 * half a second; seeing that as a dive turned it straight back into you, over and over, so the boat never came.
	 */
	private static final int BOAT_SUNK = 30;

	private static final Identifier BOAT_SPEED = id("boat_speed");
	private static final Identifier BOAT_WATER = id("boat_water");
	private static final Identifier CUSHION_FALL = id("cushion_fall");
	private static final Identifier LEGS_FALL = id("legs_fall");
	/**
	 * The legs form rising at a wall: how squarely you must face it (1 = straight at it), how long you push into it in the air
	 * after a jump before the legs rise and climb, and how long walking into it on the ground does the same (ticks).
	 */
	public static final double CLIMB_FACING = 0.7;
	private static final int CLIMB_PUSH = 2;
	private static final int CLIMB_WALK = 6;
	/** ...within this long of pressing jump (ticks: about one jump's time in the air). */
	private static final int CLIMB_JUMPED = 12;
	private static final Identifier BLADE_DAMAGE = id("nano_blade_damage");
	private static final Identifier BLADE_SPEED = id("nano_blade_speed");
	private static final Identifier SUIT_ARMOR = id("nano_suit_armor");
	private static final Identifier SUIT_TOUGHNESS = id("nano_suit_toughness");
	/** The suit's night vision: kept topped up while suited (shown as an effect, no swirls). */
	private static final int SUIT_SIGHT = 400;
	/** How long body text lasts (ticks): about a second to flow up, three to read, then it pours back. */
	private static final int SAY_TICKS = 90;
	/** Moving ends body text early, but not in the first moment (keys still held from before). */
	private static final int SAY_GRACE = 12;

	/** Little per-player counters that don't need saving or syncing. */
	private static final class Counters {
		int dryTicks;
		boolean jumpWasDown = true;
		int sprintTicks = 1000;
		/** Charged Lattice within reach, as of the last look (every half second). */
		boolean byCharged;
		int bridgeTicks;
		/** A bridge you changed form off with someone still on it: it stays up under them till they're off. */
		boolean bridgeLeft;
		/** The building platform: its middle, when it last moved, and how long crouch and jump have been held on it. */
		BlockPos platformMiddle = BlockPos.ZERO;
		int platformMoved;
		int platformCrouch;
		int platformJump;
		/** When the platform last came in under you (its soft landing waits for the ground, up to PLATFORM_DROP ticks). */
		int platformDrop = -1000;
		/** When anything was last on your bridge (or you, still at your end), and whether anyone else has used it. */
		int bridgeBusy;
		boolean bridgeShared;
		int sayTicks;
		/** How long this swarm has been out (ticks; it mends the body after SwarmMend.AFTER). */
		int swarmTicks;
		/** How long this flight on thrusters has lasted, and how many ticks in a row it's been touching the ground. */
		int thrustTicks;
		int thrustGround;
		/** How long the grapple arm has had hold (ticks). */
		int grappleTicks;
		/** Was the grapple arm fired from the legs form? (Then you land back in it.) */
		boolean grappleFromLegs;
		/** Is the arm still hauling them along (see GrappleRules.hauls)? And have they let go of crouch since it fired? */
		boolean grappleHauls;
		boolean grappleCrouchFree;
		/** When a grapple shot was last paid for (the world's clock): a double-click at a mob gets its first click's back. */
		long grapplePaid = Long.MIN_VALUE / 2;
		/** How long you've been pushing into a climbable wall in the legs form (ticks; the legs rise after CLIMB_PUSH / CLIMB_WALK). */
		int climbPush;
		/** When jump was last held (the player's own tick count). */
		int lastJump = -1000;
		/** When the player last right-clicked a block (placing blocks at an edge is building, not bridging). */
		int lastBuild = -1000;
		int suspicion;
		/** Counts up to the copied mob's next noise (a mob copy makes that mob's sounds now and then). */
		int ambient;
		/** No room for the boat last time (a narrow channel): don't try again until this tick. */
		int boatRetry;
		/** Jumped out of the boat: it stays off for the rest of this swim (out of the water, or a quick tap of jump, brings it back). */
		boolean boatOff;
		/** Jump in the water: down last tick, when it went down, and whether that press was used up (by jumping out of the boat). */
		boolean boatJump;
		int boatJumpAt = -1000;
		boolean boatJumpUsed;
		/** Ticks out of the water in a row. */
		int boatDry;
		/** Ticks in a row the boat has been under the water (a new boat rises to the top first: see BOAT_SUNK). */
		int boatUnder;
		/** Ticks spent crouched and still in your own shape (the chameleon blends you in after a moment). */
		int blendStill;
		/** The gestures this player has switched on (Gestures bits): the world checks the bridge's and the climber's. */
		int gestures = Gestures.DEFAULT;
		/** Your height over the last 3 seconds of flight (thrusters or the glider), for a superhero landing out of the sky. */
		final double[] flightY = new double[60];
		int flightCount;
		double lastX;
		double lastZ;
		/** When energy was last spent (the player's own tick count): it starts refilling a second after. */
		int lastSpend = -1000;
		/** Flying together with a friend (see ShareRules.flocking), as of the last look; and when they were last told. */
		boolean flocking;
		int flockSaid = -1000;
		/** Told already that energy is running low (until it's back up). */
		boolean lowWarned;
		/** The tick a fall's landing is softened with energy on (the cushion, a superhero landing). */
		int softLanding = -1000;
		/** The tick a landing came while the nanites were chilled (too stiff to take in more than half of it). */
		int coldLanding = -1000;
	}

	private static final Map<UUID, Counters> COUNTERS = new HashMap<>();

	/** A bridge, its anchor and the blocks to restore when it folds. */
	private record Works(ResourceKey<Level> dimension, Set<BlockPos> blocks, Vec3 anchor, Map<BlockPos, BlockState> originals) {}

	private static final Map<UUID, Works> WORKS = new HashMap<>();

	public static void init() {
		SuitWork.init();
		SuitSeal.init();
		ServerTickEvents.END_SERVER_TICK.register(NanoServer::tick);
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (player instanceof ServerPlayer serverPlayer) {
				counters(serverPlayer).lastBuild = serverPlayer.tickCount;
			}
			return InteractionResult.PASS;
		});
		hurtSounds();
		DecoyPower.init();
		ChillServer.init();
		LavaShellServer.init();
		SwarmShotServer.init();
		CocoonServer.init();
		HomeServer.init();
		ThreatServer.init();
		PullServer.init();
		ShareServer.init();
		BoatRide.init();
		JunkServer.init();
		ReachPower.init();
		com.jaymospowers.power.nanite.pickup.Belongings.init();
		YankServer.init();
		LightningRodServer.init();
		InsideServer.init();
		WorldRules.init();
		// the long punch and the barrage (Andy 2026-12-10), and the nanite folk using them
		com.jaymospowers.power.nanite.form.PunchRules.init();
		NanoPunch.init();
		NanoNpcs.init();
		ServerPlayerEvents.JOIN.register(player -> {
			player.refreshDimensions();
			giveStarterNanites(player);
			com.jaymospowers.power.nanite.form.Inside.show(player);
		});
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
			// A new life counts its ticks from 0 again, so times kept from the last life (when the boat may try again,
			// when you last jumped or built) would sit far in the future and switch things off for as long as you'd
			// played: the boat wouldn't come. Start the counters fresh (keeping the gestures you chose).
			final Counters old = COUNTERS.remove(newPlayer.getUUID());
			if (old != null) {
				counters(newPlayer).gestures = old.gestures;
			}
			SizePower.forget(newPlayer);
			SuitEnchanting.forget(newPlayer);
			SuitSeal.reset(newPlayer);
			com.jaymospowers.power.nanite.form.Inside.show(newPlayer);
			setForm(newPlayer, NanoAttachments.get(newPlayer).withForm(NanoForm.HUMAN).withSuited(false).withMimic(java.util.Optional.empty()));
		});
		ServerPlayerEvents.LEAVE.register(player -> {
			com.jaymospowers.power.nanite.form.LatticeRideRules.off(player);
			InsideHand.recallAll(player);
			PocketServer.forget(player);
			takeDown(player);
			DecoyPower.end(player.level().getServer(), player.getUUID(), DecoyPower.Ending.GONE);
			SizePower.forget(player);
			SuitEnchanting.forget(player);
			SuitSeal.forget(player.getUUID());
			COUNTERS.remove(player.getUUID());
		});

		ServerPlayNetworking.registerGlobalReceiver(NanoPayloads.Disguise.TYPE, (payload, context) -> disguise(context.player(), payload.pos()));
		ServerPlayNetworking.registerGlobalReceiver(NanoPayloads.Action.TYPE, (payload, context) -> action(context.player(), payload.action()));
		ServerPlayNetworking.registerGlobalReceiver(NanoPayloads.PickupSet.TYPE, (payload, context) ->
			context.player().setAttached(NanoAttachments.PICKUP, payload.filter()));
		ServerPlayNetworking.registerGlobalReceiver(NanoPayloads.Toggle.TYPE, (payload, context) -> toggle(context.player(), payload.feature(), payload.on()));
		ServerPlayNetworking.registerGlobalReceiver(NanoPayloads.SuitEnchant.TYPE, (payload, context) ->
			SuitEnchanting.toggle(context.player(), payload.enchantment(), payload.on()));
		ServerPlayNetworking.registerGlobalReceiver(NanoPayloads.GestureBits.TYPE,
			(payload, context) -> counters(context.player()).gestures = payload.bits() & Gestures.ALL);
		ServerPlayNetworking.registerGlobalReceiver(NanoPayloads.SuitColorPick.TYPE, (payload, context) -> {
			final int packed = com.jaymospowers.power.nanite.form.SuitColors.clean(payload.packed());
			if (com.jaymospowers.power.nanite.form.SuitColors.of(context.player()) != packed || context.player().getAttached(NanoAttachments.SUIT_COLORS) == null) {
				context.player().setAttached(NanoAttachments.SUIT_COLORS, packed);
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(NanoPayloads.LookPick.TYPE, (payload, context) -> pickLook(context.player(), payload.packed()));
		ServerPlayNetworking.registerGlobalReceiver(NanoPayloads.Say.TYPE, (payload, context) -> say(context.player(), payload.text()));
		ServerPlayNetworking.registerGlobalReceiver(NanoPayloads.Mimic.TYPE, (payload, context) -> mimic(context.player(), payload.entityId()));
		ServerPlayNetworking.registerGlobalReceiver(NanoPayloads.Grapple.TYPE, (payload, context) -> grapple(context.player(), payload.point()));
		ServerPlayNetworking.registerGlobalReceiver(NanoPayloads.CopyMob.TYPE, (payload, context) -> copyMob(context.player(), payload.entityId()));
	}

	/** Someone picked how their suit looks: kept with anything that isn't a look put right, and everyone sees it. */
	public static void pickLook(final ServerPlayer player, final int packed) {
		final int look = com.jaymospowers.power.nanite.form.Looks.clean(packed);
		final Integer had = player.getAttached(NanoAttachments.LOOKS);
		if (had == null ? look != 0 : had != look) {
			player.setAttached(NanoAttachments.LOOKS, look);
		}
	}

	// ---------------------------------------------------------------- requests

	private static void disguise(final ServerPlayer player, final BlockPos pos) {
		if (com.jaymospowers.power.nanite.unbound.Unbound.shaken(player)) {
			return; // someone's Unbound has these nanites shaken loose
		}
		final NanoState state = NanoAttachments.get(player);
		if (!state.feature(NanoFeatures.BLOCK) || player.isSpectator()) {
			return;
		}
		if (state.form() != NanoForm.BLOCK && !startsFrom(player, state, NanoForm.BLOCK) || onElytra(player, state)) {
			return; // boats win over block disguises, and up in the air on your own power you'd only fall as a block
		}
		if (!mayLeave(player, state, NanoForm.BLOCK)) {
			return;
		}
		if (player.getEyePosition().distanceTo(Vec3.atCenterOf(pos)) > DISGUISE_RANGE + 1.0 || !Loaded.made(player.level(), pos)) {
			return;
		}
		final BlockState copied = player.level().getBlockState(pos);
		if (copied.isAir() || !copied.isCollisionShapeFullBlock(player.level(), pos)) {
			player.sendOverlayMessage(Txt.t("nano_server.nanites_can_only_copy_full", "Nanites can only copy full blocks"));
			return;
		}
		final boolean unnoticed = FormRules.watchingMobs(player, 24.0).isEmpty();
		if (!switchTo(player, state, state.asBlock(copied, unnoticed))) {
			return;
		}
		counters(player).suspicion = 0;
		if (unnoticed) {
			for (Mob mob : player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(32.0), mob -> mob.getTarget() == player)) {
				mob.setTarget(null);
			}
		}
		player.sendOverlayMessage(Txt.t("nano_server.disguised", "Disguised: %s", copied.getBlock().getName()));
	}

	/** Does what the key for {@code action} (a {@link NanoPayloads.Action} code) does: Tock, asked in chat, uses this. */
	public static void act(final ServerPlayer player, final int action) {
		action(player, action);
	}

	private static void action(final ServerPlayer player, final int action) {
		if (com.jaymospowers.power.nanite.unbound.Unbound.shaken(player)) {
			return; // someone's Unbound has these nanites shaken loose
		}
		final NanoState state = NanoAttachments.get(player);
		if (state.absorbed()) {
			com.jaymospowers.power.nanite.form.NanoOpening.used(player); // (B5) a day of use toward the next power
		}
		switch (action) {
			case NanoPayloads.Action.SNAP -> {
				if (state.form() == NanoForm.BLOCK && player.onGround()) {
					final double x = Mth.floor(player.getX()) + 0.5;
					final double z = Mth.floor(player.getZ()) + 0.5;
					final double y = Mth.floor(player.getY() + 0.01);
					final AABB target = NanoForm.BLOCK.dimensions().makeBoundingBox(x, y, z).deflate(1.0E-4);
					if (player.level().noCollision(player, target)) {
						player.connection.teleport(x, y, z, player.getYRot(), player.getXRot());
						setForm(player, state.withSnapped(true));
						player.sendOverlayMessage(Txt.t("nano_server.locked_to_the_grid", "Locked to the grid"));
					}
				}
			}
			case NanoPayloads.Action.UNDISGUISE -> {
				if (state.form() == NanoForm.BLOCK) {
					if (FormRules.roomToStand(player)) {
						setForm(player, state.withForm(NanoForm.HUMAN));
					} else {
						player.sendOverlayMessage(Txt.t("nano_server.no_room_to_change_back", "No room to change back here"));
					}
				}
			}
			case NanoPayloads.Action.EXPEL -> {
				if (state.absorbed() && com.jaymospowers.power.nanite.wild.WildNanites.wild(player)) {
					// (wild nanites can't be shrugged off: they leave only when starved, or are settled in a Nanite Chamber)
					play(player, NanoSounds.HIT, 0.7F, 0.6F);
					player.sendOverlayMessage(Txt.t("nano_server.wild_wont_leave", "The wild nanites won't come out"));
					return;
				}
				if (state.chilled()) {
					// (or taking them out and straight back in would shake off any chill)
					play(player, net.minecraft.sounds.SoundEvents.PLAYER_HURT_FREEZE, 0.5F, 1.5F);
					player.sendOverlayMessage(Txt.t("chill.too_cold_to_come_out", "Too cold to come out: wait for them to thaw"));
					return;
				}
				if (state.absorbed()) {
					if (state.form() != NanoForm.HUMAN && !FormRules.roomToStand(player)) {
						player.sendOverlayMessage(Txt.t("nano_server.no_room_to_change_back", "No room to change back here"));
						return;
					}
					setForm(player, state.withAbsorbed(false));
					// (carrying the suit's enchantments: absorb it again and they're back)
					giveOrDrop(player, SuitEnchanting.expelled(player));
					play(player, NanoSounds.EXPEL, 0.9F, 1.0F);
					player.sendOverlayMessage(Txt.t("nano_server.your_nanites_are_back_in", "Your nanites are back in your inventory"));
				}
			}
			case NanoPayloads.Action.SQUEEZE -> {
				if (state.form() == NanoForm.HUMAN && state.feature(NanoFeatures.SQUEEZE) && player.isShiftKeyDown() && gapAhead(player)) {
					setForm(player, state.withForm(NanoForm.SQUEEZE));
				}
			}
			case NanoPayloads.Action.SWARM -> {
				if (startsFrom(player, state, NanoForm.SWARM) && state.feature(NanoFeatures.SWARM) && !onElytra(player, state) && !player.isPassenger()
					&& !(player.isInWater() && player.getFluidHeight(FluidTags.WATER) > 0.35)) {
					if (!affords(player, EnergyRules.SWARM_START) || !mayLeave(player, state, NanoForm.SWARM)) {
						return;
					}
					if (!switchTo(player, state, state.withForm(NanoForm.SWARM))) {
						return; // no room for it (or a collar holds it together)
					}
					spend(player, EnergyRules.SWARM_START);
					counters(player).swarmTicks = 0;
					// a cloud of tiny cubes: whatever was after you loses track of you
					for (Mob mob : player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(32.0), mob -> mob.getTarget() == player)) {
						mob.setTarget(null);
					}
				}
			}
			case NanoPayloads.Action.UNSWARM -> {
				if (com.jaymospowers.power.nanite.unbound.Unbound.on(player)) {
					com.jaymospowers.power.nanite.unbound.Unbound.end(player); // The Unbound first, back to the scout swarm
				} else if (state.form() == NanoForm.SWARM) {
					if (FormRules.roomToStand(player)) {
						setForm(player, state.withForm(NanoForm.HUMAN));
					} else {
						player.sendOverlayMessage(Txt.t("nano_server.no_room_to_pull_back", "No room to pull back together here"));
					}
				}
			}
			case NanoPayloads.Action.DART -> SuitSkin.fire(player);
			case NanoPayloads.Action.UNBOUND -> com.jaymospowers.power.nanite.unbound.Unbound.begin(player);
			case NanoPayloads.Action.UNBOUND_FIRE -> com.jaymospowers.power.nanite.unbound.Unbound.fire(player, true);
			case NanoPayloads.Action.UNBOUND_UNFIRE -> com.jaymospowers.power.nanite.unbound.Unbound.fire(player, false);
			case NanoPayloads.Action.UNBOUND_AIM -> com.jaymospowers.power.nanite.unbound.Unbound.aim(player, true);
			case NanoPayloads.Action.UNBOUND_UNAIM -> com.jaymospowers.power.nanite.unbound.Unbound.aim(player, false);
			case NanoPayloads.Action.UNBOUND_SPLIT -> com.jaymospowers.power.nanite.unbound.Unbound.split(player);
			// (Andy's nanite suit picks a1, f9) the pod: your resting swarm called to you, sent to a friend, or called back off them
			case NanoPayloads.Action.POD_CALL -> com.jaymospowers.power.nanite.chamber.NanitePod.call(player);
			case NanoPayloads.Action.POD_SEND -> com.jaymospowers.power.nanite.chamber.NanitePod.send(player);
			case NanoPayloads.Action.POD_RECALL -> com.jaymospowers.power.nanite.chamber.NanitePod.recall(player);
			case NanoPayloads.Action.PLATFORM -> {
				if (state.form() == NanoForm.PLATFORM) {
					NaniteBody.event("[nanotech] {} picked the building platform again: it comes in", player.getName().getString());
					takeDown(player);
					setForm(player, state.withForm(NanoForm.HUMAN));
				} else if (startsFrom(player, state, NanoForm.PLATFORM) && state.feature(NanoFeatures.PLATFORM) && !onElytra(player, state)
					&& !player.isPassenger() && !player.getAbilities().flying) {
					if (!affords(player, EnergyRules.PLATFORM_START) || !mayLeave(player, state, NanoForm.PLATFORM)) {
						return;
					}
					final Works before = WORKS.get(player.getUUID());
					if (raisePlatform(player)) {
						final Works pad = WORKS.remove(player.getUUID());
						if (switchTo(player, state, state.withForm(NanoForm.PLATFORM))) {
							WORKS.put(player.getUUID(), pad);
							spend(player, EnergyRules.PLATFORM_START);
							NaniteBody.event("[nanotech] {} raised a building platform at {}", player.getName().getString(),
								counters(player).platformMiddle.toShortString());
						} else {
							WORKS.put(player.getUUID(), pad);
							takeDown(player);
						}
					} else {
						if (before != null && !WORKS.containsKey(player.getUUID())) {
							WORKS.put(player.getUUID(), before);
						}
						player.sendOverlayMessage(Txt.t("nano_server.no_room_for_a_platform", "No room for a platform here"));
					}
				}
			}
			case NanoPayloads.Action.UNPLATFORM -> {
				if (state.form() == NanoForm.PLATFORM) {
					NaniteBody.event("[nanotech] {} took the building platform in", player.getName().getString());
					takeDown(player);
					setForm(player, state.withForm(NanoForm.HUMAN));
				}
			}
			case NanoPayloads.Action.PLATFORM_SLIDE, NanoPayloads.Action.PLATFORM_SLIDE + 1, NanoPayloads.Action.PLATFORM_SLIDE + 2,
				NanoPayloads.Action.PLATFORM_SLIDE + 3 -> {
				if (state.form() == NanoForm.PLATFORM) {
					final Works works = WORKS.get(player.getUUID());
					if (works != null) {
						movePlatform(player, works, counters(player), Direction.from2DDataValue(action - NanoPayloads.Action.PLATFORM_SLIDE));
					}
				}
			}
			case NanoPayloads.Action.LATTICE_RIDE -> com.jaymospowers.power.nanite.form.LatticeRideRules.board(player);
			case NanoPayloads.Action.LATTICE_OFF -> com.jaymospowers.power.nanite.form.LatticeRideRules.off(player);
			case NanoPayloads.Action.UNWALL -> {
				if (state.form() == NanoForm.WALL) {
					takeDown(player);
					setForm(player, state.withForm(NanoForm.HUMAN));
				}
			}
			case NanoPayloads.Action.SOAK -> SuitEnchanting.soak(player);
			case NanoPayloads.Action.FEED -> UpgradeServer.feedFromHand(player);
			case NanoPayloads.Action.GROW, NanoPayloads.Action.GROW + 1, NanoPayloads.Action.GROW + 2, NanoPayloads.Action.GROW + 3,
				NanoPayloads.Action.GROW + 4 -> UpgradeServer.feedFromInventory(player,
					com.jaymospowers.power.nanite.form.Upgrades.Track.values()[action - NanoPayloads.Action.GROW]);
			case NanoPayloads.Action.PUNCH -> NanoPunch.punch(player);
			case NanoPayloads.Action.BARRAGE -> NanoPunch.startBarrage(player);
			case NanoPayloads.Action.UNBARRAGE -> NanoPunch.stopBarrage(player);
			case NanoPayloads.Action.UPLOAD -> {
				// (Andy's nanite pick Q9) once every power is open: a copy of you as you are now, for a new life (Kingdoms' Swarms)
				if (state.absorbed() && com.jaymospowers.power.nanite.form.NanoOpening.mastered(player)
					&& com.jaymospowers.compat.KingdomsCompat.call("Swarms", "upload", new Class<?>[] {ServerPlayer.class}, false, player) instanceof Boolean b && b) {
					player.sendOverlayMessage(Txt.t("nano_server.stack_uploaded", "Stack uploaded"));
					play(player, NanoSounds.ABSORB, 0.6F, 1.4F);
				}
			}
			// the whole suit (or the rest of it, when only some pieces are on), and each piece by itself (SuitCall)
			case NanoPayloads.Action.SUIT -> SuitCall.whole(player, state);
			case NanoPayloads.Action.SUIT_HELMET, NanoPayloads.Action.SUIT_CHEST, NanoPayloads.Action.SUIT_LEGS,
				NanoPayloads.Action.SUIT_BOOTS, NanoPayloads.Action.SUIT_GLOVES, NanoPayloads.Action.SUIT_FLIGHT -> SuitCall.piece(player, state, SuitCall.bitFor(action));
			case NanoPayloads.Action.THRUST -> {
				// jump twice in the air (or jump while gliding): the jets light and you fly. From most other forms too (a disguise,
				// the swarm...), and from the key or the wheel on the ground (your game hops you up first)
				// (the limb thrusters: a new host's scout swarm lights them too, until the real ones open; see ThrustRules)
				if (startsFrom(player, state, NanoForm.THRUST) && ThrustRules.usable(player, state) && (!player.onGround() || state.form() != NanoForm.HUMAN)
					&& !player.isPassenger() && !player.isSpectator() && !player.getAbilities().flying
					&& !FormRules.hasRealGlider(player)) {
					if (!affords(player, EnergyRules.THRUST_START) || !mayLeave(player, state, NanoForm.THRUST)) {
						return;
					}
					if (player.isFallFlying()) {
						player.stopFallFlying();
					}
					final Counters counters = counters(player);
					counters.thrustTicks = 0;
					counters.thrustGround = 0;
					if (switchTo(player, state, state.withForm(NanoForm.THRUST))) {
						com.jaymospowers.core.WaterTakeOff.begin(player);
						spend(player, EnergyRules.THRUST_START);
						if (player.onGround()) {
							// (still standing, in a shape that can't hop: the jets lift you, so they don't just land)
							final Vec3 motion = player.getKnownMovement();
							player.setDeltaMovement(motion.x, Math.max(motion.y, 0.42), motion.z);
							player.needsSync = true;
							player.syncVelocity = true;
						}
					}
				}
			}
			case NanoPayloads.Action.UNTHRUST -> {
				if (state.form() == NanoForm.THRUST) {
					setForm(player, state.withForm(NanoForm.HUMAN));
				}
			}
			case NanoPayloads.Action.UNGRAPPLE -> {
				if (state.form() == NanoForm.GRAPPLE) {
					setForm(player, state.withForm(afterGrapple(player, state)));
				}
			}
			case NanoPayloads.Action.YANK_PULL -> YankServer.pull(player);
			case NanoPayloads.Action.YANK_HOLD -> YankServer.hold(player);
			case NanoPayloads.Action.UNYANK -> YankServer.letGo(player);
			case NanoPayloads.Action.GRAPPLE_ARRIVED -> {
				if (state.form() == NanoForm.GRAPPLE) {
					setForm(player, arrive(player, state));
				}
			}
			case NanoPayloads.Action.UNMIMIC -> {
				if (state.mimic().isPresent()) {
					setForm(player, state.withMimic(java.util.Optional.empty()));
					play(player, NanoSounds.UNMIMIC, 0.8F, 1.0F);
				}
			}
			case NanoPayloads.Action.KINETIC -> {
				if (state.feature(NanoFeatures.KINETIC) && KineticRules.releasesFrom(state.form()) && player.isShiftKeyDown()
					&& NanoAttachments.charge(player) >= KineticRules.MIN_RELEASE) {
					blast(player);
				}
			}
			case NanoPayloads.Action.SCAN -> {
				// your game drew the pulse (it checked there was enough); the world takes what it costs
				if (state.feature(NanoFeatures.SCAN) && !player.isSpectator()) {
					spend(player, EnergyRules.SCAN);
					NaniteDeeds.scanned(player);
					HomeServer.scanned(player);
				}
			}
			case NanoPayloads.Action.THREATS_ON -> ThreatServer.want(player, true);
			case NanoPayloads.Action.SHARE -> ShareServer.toggle(player);
			case NanoPayloads.Action.THREATS_OFF -> ThreatServer.want(player, false);
			case NanoPayloads.Action.DECOY -> DecoyPower.toggle(player);
			case NanoPayloads.Action.SIZE -> SizePower.toggle(player);
			case NanoPayloads.Action.SIZE_GIANT -> SizePower.toggle(player, false);
			case NanoPayloads.Action.SIZE_TINY -> SizePower.toggle(player, true);
			case NanoPayloads.Action.RISE -> {
				// (Andy's picks r1, r2) in the legs form: rise up onto the six legs, or settle back down onto two
				if (state.form() == NanoForm.LEGS) {
					rise(player, state, true);
				} else if (state.form() == NanoForm.RISEN) {
					setForm(player, state.withForm(NanoForm.LEGS));
				}
			}
			case NanoPayloads.Action.GLIDE -> {
				// the glider's own key: open it in mid-air, no fall needed first
				if (startsFrom(player, state, NanoForm.GLIDER) && state.feature(NanoFeatures.GLIDER) && !player.onGround() && !player.isPassenger()
					&& !player.isInWater() && !player.getAbilities().flying && !player.hasEffect(net.minecraft.world.effect.MobEffects.LEVITATION)
					&& !onElytra(player, state) && mayLeave(player, state, NanoForm.GLIDER) && switchTo(player, state, state.withForm(NanoForm.GLIDER))) {
					player.startFallFlying();
				}
			}
			case NanoPayloads.Action.KINETIC_KEY -> {
				// the blast's own key: no crouch needed
				if (state.feature(NanoFeatures.KINETIC) && KineticRules.releasesFrom(state.form())
					&& NanoAttachments.charge(player) >= KineticRules.MIN_RELEASE) {
					blast(player);
				}
			}
			case NanoPayloads.Action.BRIDGE -> {
				// the bridge's own key: stretch out a bridge the way you look (to what you're looking at, up or down a slope);
				// again to pull it back in
				if (state.form() == NanoForm.BRIDGE) {
					leaveBridge(player, false); // (anyone else still on it keeps it up under them until they're off)
					setForm(player, state.withForm(NanoForm.HUMAN));
				} else if (startsFrom(player, state, NanoForm.BRIDGE) && state.feature(NanoFeatures.BRIDGE) && player.onGround() && !player.isPassenger()
					&& mayLeave(player, state, NanoForm.BRIDGE)) {
					final int raised = raiseBridge(player);
					if (raised > 0) {
						if (!switchTo(player, state, state.withForm(NanoForm.BRIDGE))) {
							takeDown(player);
						}
					} else if (raised == 0) {
						player.sendOverlayMessage(Txt.t("nano_server.no_room_for_a_bridge", "No room for a bridge that way"));
					}
				}
			}
			// (Andy's nanite suit picks x1, x5, x7, r2) the four back legs
			case NanoPayloads.Action.BACK_LEGS -> BackLegsServer.toggle(player);
			case NanoPayloads.Action.ELYTRA_BOOST -> ElytraServer.boost(player);
			case NanoPayloads.Action.ALL_OUT -> BackLegsServer.toggleAllOut(player);
			case NanoPayloads.Action.TUG -> BackLegsServer.tug(player);
			case NanoPayloads.Action.UNTUG -> BackLegsServer.untug(player);
			case NanoPayloads.Action.HANG -> BackLegsServer.hang(player, true);
			case NanoPayloads.Action.UNHANG -> BackLegsServer.hang(player, false);
			case NanoPayloads.Action.LEGS -> {
				// (Andy's pick l1) the legs form: your lower half pours into nanites, and back
				if (NanoArms.legsForm(state.form())) {
					setForm(player, state.withForm(NanoForm.HUMAN));
				} else if (startsFrom(player, state, NanoForm.LEGS) && state.feature(NanoFeatures.LEGS) && !player.isPassenger() && !onElytra(player, state)
					&& mayLeave(player, state, NanoForm.LEGS)) {
					switchTo(player, state, state.withForm(NanoForm.LEGS));
				}
			}
			case NanoPayloads.Action.UNMOB -> {
				if (state.form() == NanoForm.MOB) {
					if (FormRules.roomToStand(player)) {
						setForm(player, state.withForm(NanoForm.HUMAN));
					} else {
						player.sendOverlayMessage(Txt.t("nano_server.no_room_to_change_back", "No room to change back here"));
					}
				}
			}
			default -> {
			}
		}
	}

	/** Body text: the whole body flows up into giant letters (or a picture) above you for a few seconds. */
	private static void say(final ServerPlayer player, final String raw) {
		if (com.jaymospowers.power.nanite.unbound.Unbound.shaken(player)) {
			return; // someone's Unbound has these nanites shaken loose
		}
		final NanoState state = NanoAttachments.get(player);
		if (!state.feature(NanoFeatures.SAY) || player.isSpectator()) {
			return;
		}
		final String text = BodyText.clean(raw);
		if (text.isEmpty()) {
			player.sendOverlayMessage(Txt.t("nano_server.nothing_to_spell_out_letters", "Nothing to spell out (letters, numbers and a few marks only)"));
			return;
		}
		if (state.form() != NanoForm.SAY && !startsFrom(player, state, NanoForm.SAY)) {
			return; // busy being something else (a boat, or up in the air)
		}
		if (!player.onGround() || player.isPassenger() || player.isFallFlying() || player.isInWater() || player.getAbilities().flying) {
			player.sendOverlayMessage(Txt.t("nano_server.stand_on_the_ground_to", "Stand on the ground to do that"));
			return;
		}
		if (!mayLeave(player, state, NanoForm.SAY)) {
			return;
		}
		counters(player).sayTicks = 0;
		switchTo(player, state, state.asSay(text));
		// like chat, what people spell out shows in the server's log
		NaniteBody.event("{} spelled out: {}", player.getName().getString(), text);
	}

	/**
	 * Mimic: the cubes copy the skin of a player (or a mannequin) you're looking at, nearby and in plain view.
	 * Your name tag stays your own, so nobody is really fooled for long. Like chat, it shows in the server's log.
	 */
	private static void mimic(final ServerPlayer player, final int entityId) {
		if (com.jaymospowers.power.nanite.unbound.Unbound.shaken(player)) {
			return; // someone's Unbound has these nanites shaken loose
		}
		final NanoState state = NanoAttachments.get(player);
		if (!state.feature(NanoFeatures.MIMIC) || player.isSpectator()) {
			return;
		}
		final net.minecraft.world.entity.Entity target = player.level().getEntity(entityId);
		if (!(target instanceof net.minecraft.world.entity.Avatar) || target == player || !target.isAlive() || target.isSpectator()
			|| player.getEyePosition().distanceTo(target.position()) > DISGUISE_RANGE + 2.0 || !player.hasLineOfSight(target)) {
			return;
		}
		final net.minecraft.world.item.component.ResolvableProfile profile = profileOf(target);
		if (profile == null) {
			return;
		}
		setForm(player, state.withMimic(java.util.Optional.of(profile)));
		play(player, NanoSounds.MIMIC, 0.8F, 1.0F);
		NaniteBody.event("{} copied the skin of {}", player.getName().getString(), target.getName().getString());
	}

	/**
	 * Mob copy: the body becomes a nanite copy of the mob you're looking at (nearby, in plain view, and no bigger
	 * than an iron golem), down to its color and name. Mobs of that kind take you for one of their own, except any
	 * that were after you and watched you change. Like chat, it shows in the server's log.
	 */
	public static void copyMob(final ServerPlayer player, final int entityId) {
		if (com.jaymospowers.power.nanite.unbound.Unbound.shaken(player)) {
			return; // someone's Unbound has these nanites shaken loose
		}
		final NanoState state = NanoAttachments.get(player);
		if (!state.feature(NanoFeatures.MOB_COPY) || player.isSpectator() || player.isPassenger() || onElytra(player, state)
			|| state.form() != NanoForm.MOB && !startsFrom(player, state, NanoForm.MOB)) {
			return;
		}
		final net.minecraft.world.entity.Entity target = player.level().getEntity(entityId);
		if (target == null || !MobCopy.copyable(target) || player.getEyePosition().distanceTo(target.position()) > DISGUISE_RANGE + 2.0
			|| !player.hasLineOfSight(target)) {
			return;
		}
		final MobCopy copy = MobCopy.of((Mob) target);
		if (state.form() == NanoForm.MOB && state.mob().isPresent() && state.mob().get().equals(copy)) {
			return; // already that
		}
		if (FormRules.roomFor(player, copy.dimensions()) == null) {
			player.sendOverlayMessage(Txt.t("nano_server.no_room_to_become_that", "No room to become that here"));
			return;
		}
		if (!affords(player, EnergyRules.MOB_START) || !mayLeave(player, state, NanoForm.MOB)) {
			return;
		}
		switchTo(player, state, state.asMob(copy));
		final NanoState now = NanoAttachments.get(player);
		if (now.form() != NanoForm.MOB || !now.mob().equals(java.util.Optional.of(copy))) {
			return; // no room for it after all
		}
		spend(player, EnergyRules.MOB_START);
		counters(player).ambient = 0;
		// the ones of that kind that were after you, and saw you change, know it's really you
		for (Mob mob : player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(32.0), mob -> mob.getType() == copy.type()
			&& (mob.getTargetUnchecked() == player || mob.getBrain().isMemoryValue(net.minecraft.world.entity.ai.memory.MemoryModuleType.ATTACK_TARGET,
				(net.minecraft.world.entity.LivingEntity) player))
			&& mob.hasLineOfSight(player))) {
			MobCopyRules.expose(player, mob);
		}
		player.sendOverlayMessage(Txt.t("nano_server.copied", "Copied: %s", target.getType().getDescription()));
		NaniteBody.event("{} copied a {}", player.getName().getString(), target.getType().getDescription().getString());
	}

	/**
	 * The grapple arm: an empty hand right-clicked at a far block. The world checks the spot for itself (in
	 * reach, in plain sight from where you are) before the arm goes. Firing again while it holds grabs the new spot.
	 */
	public static void grapple(final ServerPlayer player, final Vec3 point) {
		if (com.jaymospowers.power.nanite.unbound.Unbound.shaken(player)) {
			return; // someone's Unbound has these nanites shaken loose
		}
		final NanoState state = NanoAttachments.get(player);
		final NanoForm form = state.form();
		if (!state.feature(NanoFeatures.GRAPPLE) || player.isSpectator() || player.isPassenger() || player.getAbilities().flying
			|| form != NanoForm.GRAPPLE && !startsFrom(player, state, NanoForm.GRAPPLE) || onElytra(player, state)) {
			return;
		}
		final Vec3 eye = player.getEyePosition();
		final Vec3 toward = point.subtract(eye);
		final double length = toward.length();
		if (length < 1.0 || length > GrappleRules.range() + 2.0) {
			return;
		}
		// (the blocks' own shapes, not the ones a player who can slip through leaves and bars gets: those still hold the arm)
		net.minecraft.world.phys.BlockHitResult hit = null;
		for (int k = 0; k <= 4 && hit == null; k++) {
			// (swinging, you've moved on by the time the world hears of it: from where your eyes were a moment ago too)
			final Vec3 from = eye.subtract(player.getKnownMovement().scale(k));
			final Vec3 way = point.subtract(from);
			final net.minecraft.world.phys.BlockHitResult seen = player.level().clip(new net.minecraft.world.level.ClipContext(
				from, from.add(way.scale((way.length() + 1.5) / Math.max(0.1, way.length()))), net.minecraft.world.level.ClipContext.Block.COLLIDER,
				net.minecraft.world.level.ClipContext.Fluid.NONE, net.minecraft.world.phys.shapes.CollisionContext.empty()));
			if (seen.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK && seen.getLocation().distanceTo(point) <= 1.5) {
				hit = seen;
			}
		}
		if (hit == null) {
			return;
		}
		if (!affords(player, EnergyRules.GRAPPLE) || !mayLeave(player, state, NanoForm.GRAPPLE)) {
			return;
		}
		fired(player, form, 0);
		if (!switchTo(player, state, state.asGrapple(new GrappleHold(hit.getLocation(), hit.getBlockPos(), hit.getDirection(), player.level().getGameTime())))) {
			return;
		}
		spend(player, EnergyRules.GRAPPLE);
		counters(player).grapplePaid = player.level().getGameTime();
		play(player, NanoSounds.GRAPPLE_SHOOT, 0.8F, 0.95F + player.getRandom().nextFloat() * 0.1F);
	}

	/** The arm's gone out {@code ticks} ago, from this form. */
	private static void fired(final ServerPlayer player, final NanoForm from, final int ticks) {
		final Counters counters = counters(player);
		counters.grappleTicks = ticks;
		counters.grappleHauls = true;
		counters.grappleCrouchFree = false;
		if (from != NanoForm.GRAPPLE) {
			counters.grappleFromLegs = NanoArms.legsForm(from);
		}
	}

	/** A double-click pulling a mob, whose first click went for the block behind it: that one's paid back. */
	static void grappleRefund(final ServerPlayer player) {
		final Counters counters = counters(player);
		if (player.level().getGameTime() - counters.grapplePaid <= GrappleRules.DOUBLE + 4 && EnergyRules.fair(player)) {
			NanoAttachments.setEnergy(player, Math.max(NanoAttachments.energy(player),
				Math.min(EnergyRules.MAX, NanoAttachments.energy(player) + EnergyRules.GRAPPLE)));
		}
		counters.grapplePaid = Long.MIN_VALUE / 2;
	}

	/** One click at a mob, held (see YankServer): you're put on its strand as the grapple arm, the arm already out ({@code ticks} ago). */
	static boolean holdMob(final ServerPlayer player, final GrappleHold hold, final int ticks) {
		final NanoState state = NanoAttachments.get(player);
		if (!com.jaymospowers.power.nanite.form.YankRules.from(state.form()) && state.form() != NanoForm.GRAPPLE) {
			return false;
		}
		if (player.isFallFlying()) {
			player.stopFallFlying();
		}
		fired(player, state.form(), ticks);
		setForm(player, state.asGrapple(hold));
		return true;
	}

	/** What letting go of the grapple arm's hold leaves you as: fired from the legs form, you land back in it. */
	private static NanoForm afterGrapple(final ServerPlayer player, final NanoState state) {
		return counters(player).grappleFromLegs && state.feature(NanoFeatures.LEGS) ? NanoForm.LEGS : NanoForm.HUMAN;
	}

	/**
	 * The legs form rises onto six legs (Andy's picks r1, r2): from the ground they lift you two blocks up and walk you, at a wall
	 * they climb it. Needs energy to start ({@code asked}: the player asked for it, so say why it can't).
	 */
	private static void rise(final ServerPlayer player, final NanoState state, final boolean asked) {
		if (state.form() != NanoForm.LEGS || !state.feature(NanoFeatures.LEGS) || !ClimbRules.canHold(player) || !canRise(player, state)) {
			return;
		}
		if (!affords(player, EnergyRules.ARMS * 2.0F)) {
			if (asked) {
				player.sendOverlayMessage(Txt.t("energy.out", "Out of energy"));
			}
			return;
		}
		final Counters counters = counters(player);
		counters.climbPush = 0;
		setForm(player, state.withForm(NanoForm.RISEN));
	}

	/**
	 * Whether {@code player} may rise onto the six legs: (Andy's nanite suit pick f1) only once a second, bigger crisis has
	 * opened them ({@link NanoFeatures#SIX_LEGS}).
	 */
	public static boolean canRise(final ServerPlayer player, final NanoState state) {
		return state.feature(NanoFeatures.SIX_LEGS) && com.jaymospowers.power.nanite.form.NanoOpening.open(player, NanoFeatures.SIX_LEGS);
	}

	/** Reeled in all the way up against a wall: your nanite legs rise and take hold of it; anywhere else you're just you again. */
	private static NanoState arrive(final ServerPlayer player, final NanoState state) {
		final GrappleHold hold = state.grapple().orElse(null);
		if (hold != null && GrappleRules.wall(player.level(), hold) && state.feature(NanoFeatures.LEGS) && canRise(player, state) && ClimbRules.canHold(player)
			&& ClimbRules.wall(player) != null) {
			return state.withForm(NanoForm.RISEN);
		}
		return state.withForm(afterGrapple(player, state));
	}

	/** What someone looks like right now (a player copying someone else's skin is copied as they look). */
	private static net.minecraft.world.item.component.@org.jspecify.annotations.Nullable ResolvableProfile profileOf(final net.minecraft.world.entity.Entity target) {
		if (target instanceof net.minecraft.world.entity.player.Player other) {
			final NanoState theirs = NanoAttachments.get(other);
			return theirs.mimic().orElseGet(() -> net.minecraft.world.item.component.ResolvableProfile.createResolved(other.getGameProfile()));
		}
		if (target instanceof net.minecraft.world.entity.decoration.Mannequin mannequin) {
			return mannequin.getProfile();
		}
		return null;
	}

	// ---------------------------------------------------------------- form to form (see FormSwitch)

	/**
	 * Can a power's start take you into that form from the one you're in? As yourself always, and straight from most forms;
	 * never out of The Unbound (it ends its own way).
	 */
	private static boolean startsFrom(final ServerPlayer player, final NanoState state, final NanoForm to) {
		return !com.jaymospowers.power.nanite.unbound.Unbound.on(player) && (state.form() == NanoForm.HUMAN || FormSwitch.byKey(state.form(), to));
	}

	/** Flying on a real elytra (the nanite glider is a form, and you can switch out of it). */
	private static boolean onElytra(final ServerPlayer player, final NanoState state) {
		return player.isFallFlying() && state.form() != NanoForm.GLIDER;
	}

	/**
	 * The world's own check before leaving one form for another: out of something smaller (the swarm, a block, a mob copy, a
	 * squeeze) into a shape your own size needs room to stand, and a bridge you left that's still up under
	 * someone has to come in before you raise another bridge or a building platform. It says why not.
	 */
	private static boolean mayLeave(final ServerPlayer player, final NanoState state, final NanoForm next) {
		if (state.form() != NanoForm.HUMAN && state.form() != next && next.dimensions() == null && next != NanoForm.MOB
			&& !FormRules.roomToStand(player)) {
			player.sendOverlayMessage(Txt.t("nano_server.no_room_to_change_back", "No room to change back here"));
			return false;
		}
		if ((next == NanoForm.BRIDGE || next == NanoForm.PLATFORM) && counters(player).bridgeLeft) {
			player.sendOverlayMessage(Txt.t("nano_server.bridge_still_up", "Your bridge is still up under someone: it comes in once they're off"));
			return false;
		}
		return true;
	}

	/**
	 * Changes into the new state straight from the form you're in. The old form lets go first (a bridge comes in or
	 * stays up under whoever's on it, the building platform comes in, a glide ends); if the new shape
	 * doesn't fit after all, you're your own self again rather than stuck half out of the old one. True if it changed.
	 */
	private static boolean switchTo(final ServerPlayer player, final NanoState state, final NanoState next) {
		final NanoForm from = state.form();
		if (from != next.form()) {
			switch (from) {
				case BRIDGE -> leaveBridge(player, true);
				case PLATFORM -> takeDown(player);
				case GLIDER -> {
					if (player.isFallFlying()) {
						player.stopFallFlying();
					}
				}
				default -> {
				}
			}
		}
		setForm(player, next);
		final NanoState now = NanoAttachments.get(player);
		if (now.form() == next.form()) {
			return true;
		}
		if (from == NanoForm.BRIDGE || from == NanoForm.GLIDER || from == NanoForm.PLATFORM) {
			setForm(player, now.withForm(NanoForm.HUMAN));
		}
		return false;
	}

	/**
	 * Out of the bridge: it comes back in, unless someone's on it. Then it stays up under them until they're off (see the
	 * tick). Going into another form, you count too: you won't drop into the river as a cow. Pulling it in on purpose
	 * (its key), only the others count.
	 */
	private static void leaveBridge(final ServerPlayer player, final boolean youCount) {
		final Works works = WORKS.get(player.getUUID());
		final Counters counters = counters(player);
		if (works != null && works.dimension() == player.level().dimension()
			&& (youCount && onBridge(player, works) || othersOnBridge(player, works))) {
			counters.bridgeLeft = true;
			counters.bridgeBusy = player.tickCount;
		} else {
			takeDown(player);
		}
	}

	private static void toggle(final ServerPlayer player, final long feature, final boolean on) {
		if (feature == 0) {
			return;
		}
		final NanoState state = NanoAttachments.get(player);
		if (on && !com.jaymospowers.power.nanite.form.NanoOpening.open(player, feature)) {
			return; // (Andy's nanite pick B5) not open to you yet
		}
		final long features = on ? state.features() | feature : state.features() & ~feature;
		setForm(player, state.withFeatures(features));
	}

	// ---------------------------------------------------------------- energy (see EnergyRules)

	/**
	 * Pays for a power where powers cost energy: true when paid (or when nothing costs anything here), false (and the
	 * player is told what it takes) when there isn't enough.
	 */
	public static boolean spend(final ServerPlayer player, float cost) {
		cost = cost; // a linked ability costs less
		if (cost <= 0.0F || !EnergyRules.fair(player)) {
			return true;
		}
		final float energy = NanoAttachments.energy(player);
		if (energy < cost - 1.0E-3F) {
			tooLow(player, cost, energy);
			return false;
		}
		NanoAttachments.setEnergy(player, energy - cost);
		counters(player).lastSpend = player.tickCount;
		return true;
	}

	/**
	 * Pays for throwing something (lifted blocks): free with Infinity in the suit, though there has to be that much energy
	 * there; otherwise spent like anything else.
	 */
	public static boolean spendShot(final ServerPlayer player, final float cost) {
		if (com.jaymospowers.power.nanite.form.SuitEnchants.level(player, com.jaymospowers.power.nanite.form.SuitEnchants.Part.BLAST,
			net.minecraft.world.item.enchantment.Enchantments.INFINITY) > 0) {
			return affords(player, cost);
		}
		return spend(player, cost);
	}

	/** The same, for something that happens to you rather than something you do: not enough, and nobody says so. */
	static boolean drain(final ServerPlayer player, final float cost) {
		if (!EnergyRules.fair(player)) {
			return true;
		}
		final float energy = NanoAttachments.energy(player);
		if (energy < cost - 1.0E-3F) {
			return false;
		}
		NanoAttachments.setEnergy(player, Math.max(0.0F, energy - cost));
		counters(player).lastSpend = player.tickCount;
		return true;
	}

	/** Sends this to everyone who can see the player, and to them too. */
	static void show(final ServerPlayer player, final net.minecraft.network.protocol.common.custom.CustomPacketPayload payload) {
		final java.util.Set<ServerPlayer> watchers = new HashSet<>(PlayerLookup.tracking(player));
		watchers.add(player);
		for (ServerPlayer watcher : watchers) {
			if (ServerPlayNetworking.canSend(watcher, payload.type())) {
				ServerPlayNetworking.send(watcher, payload);
			}
		}
	}

	/** Is there enough for this (paying comes after, once it's sure to happen)? The player is told when there isn't. */
	static boolean affords(final ServerPlayer player, final float cost) {
		if (EnergyRules.affords(player, cost)) {
			return true;
		}
		tooLow(player, cost, NanoAttachments.energy(player));
		return false;
	}

	private static void tooLow(final ServerPlayer player, final float cost, final float energy) {
		player.sendOverlayMessage(Txt.t("energy.not_enough", "Not enough energy (needs %s, you have %s)", Mth.ceil(cost), Mth.floor(energy)));
		notify(player, NanoSounds.ENERGY_LOW, 0.6F, 1.0F);
	}

	/** A sound only this player hears. */
	private static void notify(final ServerPlayer player, final SoundEvent sound, final float volume, final float pitch) {
		player.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
			net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound), SoundSource.PLAYERS,
			player.getX(), player.getEyeY(), player.getZ(), volume, pitch, player.getRandom().nextLong()));
	}

	/**
	 * Where powers cost energy, a fall's landing softened by the nanites (the cushion, a ball's bounce, a superhero
	 * landing, or the cushion in a crash into a wall) is paid for: energy for each point of damage it soaks up
	 * (EnergyRules.perDamage). What there isn't enough energy for still hurts. Where powers are free, nothing changes here (the
	 * cushion and the ball take falls for free, see applyPowers).
	 */
	public static float soften(final ServerPlayer player, final float damage, final boolean crash) {
		if (damage <= 0.0F) {
			return damage;
		}
		final NanoState state = NanoAttachments.get(player);
		final Counters counters = counters(player);
		final boolean stiff = state.chilled() || !crash && counters.coldLanding == player.tickCount;
		if (!EnergyRules.fair(player)) {
			// (free here: chilled nanites only take part of a crash, and of a fall by applyPowers)
			return crash && stiff && state.feature(NanoFeatures.CUSHION) ? damage * (1.0F - ChillRules.CUSHION_SHARE) : damage;
		}
		final boolean soft = crash ? state.feature(NanoFeatures.CUSHION) : counters.softLanding == player.tickCount;
		counters.softLanding = -1000;
		if (!soft) {
			return damage;
		}
		final float energy = NanoAttachments.energy(player);
		final float each = EnergyRules.perDamage(player);
		// whole points for a fall (the game counts falls in whole points), any amount for a crash
		// (chilled nanites are stiff: they only soften part of it)
		final float wanted = stiff ? damage * ChillRules.CUSHION_SHARE : damage;
		float soaked = Math.min(wanted, energy / each);
		if (!crash) {
			soaked = (float) Math.floor(soaked);
		}
		if (soaked > 0.0F) {
			NanoAttachments.setEnergy(player, energy - soaked * each);
			counters.lastSpend = player.tickCount;
			if (soaked >= com.jaymospowers.power.nanite.tock.TockMind.CAUGHT) {
				com.jaymospowers.power.nanite.tock.TockMind.caught(player);
			}
		}
		if (stiff) {
			player.sendOverlayMessage(Txt.t("chill.too_cold_to_soften", "Too cold to soften all of that"));
		} else if (soaked < damage - 1.0E-3F) {
			player.sendOverlayMessage((soaked > 0.0F ? Txt.t("energy.not_enough_to_soften", "Not enough energy to soften all of that") : Txt.t("energy.none_to_soften", "No energy left to soften that")));
		}
		NaniteBody.event("[nanotech] {} softened {} of {} damage with energy ({} left)", player.getName().getString(),
			String.format("%.1f", soaked), String.format("%.1f", damage), String.format("%.1f", NanoAttachments.energy(player)));
		return damage - soaked;
	}

	/** Is the player on something they could stand on or hold (not up in the air)? Energy only refills then. */
	private static boolean grounded(final ServerPlayer player, final NanoState state) {
		return player.onGround() || player.isInWater() || player.isPassenger() || player.onClimbable() || state.form() == NanoForm.RISEN
			|| state.form() == NanoForm.BLOCK;
	}

	/**
	 * Every tick, where powers cost energy: the power you're in takes its share, the pool refills when nothing is
	 * running (a second after you last spent any, and only when you're not up in the air), and running out ends what
	 * you're in, safely. Returns the state to go on with.
	 */
	private static NanoState energy(final ServerPlayer player, NanoState state, final Counters counters) {
		if (com.jaymospowers.power.nanite.unbound.Unbound.on(player)) {
			return state; // (The Unbound took it all: what shows is its core)
		}
		if (!EnergyRules.fair(player)) {
			if (NanoAttachments.energy(player) < EnergyRules.MAX) {
				NanoAttachments.setEnergy(player, EnergyRules.MAX); // free here: always full (and full when costs come back)
			}
			counters.lowWarned = false;
			return state;
		}
		// beside charged Lattice: a little energy every tick, even while a power runs (it costs no minerals)
		if (player.tickCount % 10 == 0) {
			counters.byCharged = state.absorbed() && com.jaymospowers.power.nanite.nest.LatticeStorms.chargedNear(player);
		}
		if (counters.byCharged && NanoAttachments.energy(player) < EnergyRules.max(player)) {
			NanoAttachments.setEnergy(player, Math.min(EnergyRules.max(player), NanoAttachments.energy(player) + com.jaymospowers.power.nanite.nest.LatticeStorms.FEED));
		}
		float energy = NanoAttachments.energy(player);
		final int size = SizeRules.size(player);
		final Input input = player.getLastClientInput();
		float upkeep = state.absorbed() ? EnergyRules.upkeep(player, state, size, input.sprint() && input.forward()) : 0.0F;
		// flying together: with a friend flying within 6 blocks, the thrusters and the swarm cost a quarter less
		if (player.tickCount % 10 == 0) {
			final boolean now = com.jaymospowers.power.nanite.form.ShareRules.flocking(player, player.level().players());
			if (now && !counters.flocking && player.tickCount - counters.flockSaid > 600) {
				counters.flockSaid = player.tickCount;
				player.sendOverlayMessage(Txt.t("share.flock", "Flying together: a quarter less energy while you stay close"));
			}
			counters.flocking = now;
			NaniteDeeds.together(player, now);
		}
		if (counters.flocking && upkeep > 0.0F && (state.form() == NanoForm.THRUST || state.form() == NanoForm.SWARM)) {
			final float giant = size == SizeRules.GIANT ? EnergyRules.GIANT : 0.0F;
			upkeep = (upkeep - giant) * com.jaymospowers.power.nanite.form.ShareRules.FLOCK_SHARE + giant;
		}
		if (upkeep > 0.0F) {
			energy = Math.max(0.0F, energy - upkeep);
			counters.lastSpend = player.tickCount;
			NanoAttachments.setEnergy(player, energy);
			if (energy <= EnergyRules.LOW && !counters.lowWarned) {
				counters.lowWarned = true;
				player.sendOverlayMessage(Txt.t("energy.low", "Energy low"));
				notify(player, NanoSounds.ENERGY_LOW, 0.45F, 1.25F);
			}
			if (energy <= 0.0F) {
				state = outOfEnergy(player, state, size);
			}
			return state;
		}
		if (energy > EnergyRules.LOW + 10.0F) {
			counters.lowWarned = false;
		}
		final float most = EnergyRules.max(player);
		if (energy > most && !NanoAttachments.overcharged(player)) {
			energy = most; // (a cocoon holds part of the pool, or they left while overcharged)
			NanoAttachments.setEnergy(player, energy);
		}
		if (energy < most && player.tickCount - counters.lastSpend >= EnergyRules.REFILL_DELAY && grounded(player, state)) {
			// (Andy's nanite note on I1, pick Q3) the pool refills from the minerals the host has eaten, not their food
			final float added = com.jaymospowers.power.nanite.form.Minerals.draw(player, Math.min(EnergyRules.refill(player), most - energy));
			if (added > 0.0F) {
				NanoAttachments.setEnergy(player, energy + added);
			}
		}
		return state;
	}

	/** Out of energy: whatever was running ends, safely (in the air, thrusters and the swarm turn into the glider). */
	private static NanoState outOfEnergy(final ServerPlayer player, NanoState state, final int size) {
		final NanoForm form = state.form();
		boolean ended = false;
		if (size == SizeRules.GIANT) {
			SizePower.toggle(player, false); // back to your own size
			ended = true;
		}
		if (form == NanoForm.THRUST || form == NanoForm.SWARM) {
			// up in the air (nothing to stand on within 3 blocks below): the glider; just above the ground, you simply drop
			final boolean high = !player.onGround() && !player.isInWater()
				&& player.level().noCollision(player, player.getBoundingBox().expandTowards(0.0, -3.0, 0.0));
			if (high && state.feature(NanoFeatures.GLIDER) && !player.isPassenger()) {
				player.resetFallDistance();
				player.startFallFlying();
				state = state.withForm(NanoForm.GLIDER);
				ended = true;
			} else if (FormRules.roomToStand(player)) {
				state = state.withForm(NanoForm.HUMAN);
				ended = true;
			}
		} else if (form == NanoForm.WALL) {
			takeDown(player);
			state = state.withForm(NanoForm.HUMAN);
			ended = true;
		} else if (form == NanoForm.MOB && FormRules.roomToStand(player)) {
			state = state.withForm(NanoForm.HUMAN);
			ended = true;
		} else if (form == NanoForm.PLATFORM) {
			takeDown(player); // (you come down softly: see onLanding)
			state = state.withForm(NanoForm.HUMAN);
			ended = true;
		} else if (form == NanoForm.RISEN) {
			// (Andy's pick r6) the six legs set you down safely and stay two
			player.resetFallDistance();
			state = state.withForm(NanoForm.LEGS);
			ended = true;
		}
		if (ended) {
			player.sendOverlayMessage((form == NanoForm.THRUST && state.form() == NanoForm.GLIDER
				? Txt.t("energy.out_gliding", "Out of energy: the jets cut out, gliding") : Txt.t("energy.out", "Out of energy")));
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), NanoSounds.ENERGY_OUT, SoundSource.PLAYERS, 0.8F, 1.0F);
			NaniteBody.event("[nanotech] {} ran out of energy: {} -> {}", player.getName().getString(), form, state.form());
		}
		return state;
	}

	// ---------------------------------------------------------------- every tick

	private static void tick(final MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			tickPlayer(player);
			// (a Rubber-folk under their canopy lands softly however far they drifted down)
			if (com.jaymospowers.power.nanite.form.RubberRules.chuting(player) && player.getY() - player.yo > -0.25) {
				player.resetFallDistance();
			}
		}
		DecoyPower.tick(server);
		SwarmShotServer.tick(server);
		ElytraServer.tick(server);
		SizePower.tick(server);
		DropGrab.forget();
	}

	/** One player's tick (the game tests tick their stand-ins with it: those aren't in the player list). */
	public static void tickPlayer(final ServerPlayer player) {
		ChillServer.tick(player); // (first: what the chill stops, the rest of this sees stopped)
		SuitSkin.tick(player);
		SuitSeal.tick(player);
		NanoState state = NanoAttachments.get(player);
		final Counters counters = counters(player);
		final NanoForm form = state.form();
		counters.sprintTicks = player.isSprinting() ? 0 : Math.min(counters.sprintTicks + 1, 1000);

		if (state.suited() && (!state.feature(NanoFeatures.SUIT) || player.isSpectator())) {
			state = state.withSuited(false);
		}
		if (state.mimic().isPresent() && (!state.feature(NanoFeatures.MIMIC) || player.isSpectator())) {
			state = state.withMimic(java.util.Optional.empty());
		}
		if (!state.feature(NanoFeatures.MASTER) || player.isSpectator()) {
			if (form != NanoForm.HUMAN && FormRules.roomToStand(player)) {
				state = state.withForm(NanoForm.HUMAN);
			}
		} else {
			state = autoForms(player, state, counters);
		}

		if (com.jaymospowers.power.nanite.unbound.Unbound.shaken(player)) {
			// someone's Unbound close by: out of whatever they were in, and no copies or blending in
			if (state.form() != NanoForm.HUMAN && FormRules.roomToStand(player)) {
				state = state.withForm(NanoForm.HUMAN);
			}
			state = state.withMimic(java.util.Optional.empty());
		} else {
			state = blend(player, state, counters);
		}
		state = energy(player, state, counters);
		setForm(player, state);
		// (what actually happened: a change with no room for it didn't)
		applyPowers(player, NanoAttachments.get(player));
		// a bridge or the building platform is the body: any change out of it takes it down. A bridge left for another form
		// with someone on it (you too: see leaveBridge) stays up until they're off, then comes in
		final NanoForm now = NanoAttachments.get(player).form();
		final Works left = WORKS.get(player.getUUID());
		if (now != NanoForm.BRIDGE && now != NanoForm.PLATFORM && left != null) {
			if (counters.bridgeLeft && left.dimension() == player.level().dimension() && (onBridge(player, left) || othersOnBridge(player, left))) {
				counters.bridgeBusy = player.tickCount;
			} else if (!counters.bridgeLeft || left.dimension() != player.level().dimension() || player.tickCount - counters.bridgeBusy > BRIDGE_LINGER) {
				takeDown(player);
			}
		}
		com.jaymospowers.power.nanite.form.LatticeRideRules.tick(player);
		counters.lastX = player.getX();
		counters.lastZ = player.getZ();
		YankServer.tick(player);
	}

	/**
	 * The chameleon: crouched and perfectly still in your own shape for a moment, you blend in (see
	 * {@link ChameleonRules}). Moving, standing up, jumping, swinging, using an item or getting hurt ends it.
	 */
	/** No blending in for this long after right-clicking a block (ticks). */
	private static final int BLEND_AFTER_BUILD = 60;

	private static NanoState blend(final ServerPlayer player, final NanoState state, final Counters counters) {
		final Input input = player.getLastClientInput();
		final boolean calm = state.feature(NanoFeatures.CHAMELEON) && !player.isSpectator() && player.isAlive()
			&& !input.forward() && !input.backward() && !input.left() && !input.right() && !input.jump()
			&& !player.isSwinging() && !player.isUsingItem() && player.hurtTime == 0 && !player.isPassenger()
			// someone crouched while placing blocks is building, not hiding (no blending in and out between blocks)
			&& player.tickCount - counters.lastBuild > BLEND_AFTER_BUILD;
		// crouched and still on the ground, or still on a wall (there crouch would let go, so no crouch needed)
		final boolean still = calm && (state.form() == NanoForm.HUMAN && input.shift() && player.onGround()
				&& player.getDeltaMovement().horizontalDistanceSqr() < 1.0E-4
			|| state.form() == NanoForm.RISEN && player.getDeltaMovement().lengthSqr() < 1.0E-4);
		counters.blendStill = still ? Math.min(counters.blendStill + 1, 1000) : 0;
		final boolean blending = counters.blendStill >= ChameleonRules.STILL_TICKS;
		if (blending == state.blending()) {
			return state;
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), blending ? NanoSounds.CHAMELEON_ON : NanoSounds.CHAMELEON_OFF,
			SoundSource.PLAYERS, blending ? 0.5F : 0.45F, 0.95F + player.getRandom().nextFloat() * 0.1F);
		return state.withBlending(blending);
	}

	private static NanoState autoForms(final ServerPlayer player, NanoState state, final Counters counters) {
		final NanoForm form = state.form();
		final boolean floating = player.isInWater() && player.getFluidHeight(FluidTags.WATER) > 0.35 && !player.isPassenger();
		// crouching in the water dives: you swim down as yourself, and stay yourself under the water (and swimming). Only up
		// at the surface (eyes out of the water, not plunging in from a fall) does the body float as a boat.
		final boolean diving = player.getLastClientInput().shift() || player.isEyeInFluid(FluidTags.WATER) || player.isSwimming()
			|| player.getDeltaMovement().y < -0.25;

		// Jump switches the boat: in the boat, pressing jump gets you out of it to swim as yourself, and it stays off for
		// the rest of that swim; a quick tap of jump brings it back (holding jump to swim up doesn't). Out of the water,
		// it's back to coming by itself.
		final boolean waterJump = player.getLastClientInput().jump();
		final boolean waterJumpPressed = waterJump && !counters.boatJump;
		if (waterJumpPressed) {
			counters.boatJumpAt = player.tickCount;
			counters.boatJumpUsed = false;
		}
		final boolean waterJumpTapped = !waterJump && counters.boatJump && !counters.boatJumpUsed && player.tickCount - counters.boatJumpAt <= BOAT_TAP;
		counters.boatJump = waterJump;
		counters.boatDry = player.isInWater() ? 0 : Math.min(counters.boatDry + 1, 1000);
		if (counters.boatOff && (counters.boatDry > BOAT_OFF_RESET || waterJumpTapped && player.isInWater())) {
			counters.boatOff = false;
		}

		// Water: at the surface the body becomes a boat (this beats a block disguise or a squeeze). A giant (or a tiny
		// you) swims instead, and stays that size. Thrusters lit in the water carry you out of it first.
		final boolean jetsRising = form == NanoForm.THRUST && com.jaymospowers.core.WaterTakeOff.rising(player);
		if (state.feature(NanoFeatures.BOAT) && floating && !diving && form != NanoForm.BOAT && form != NanoForm.GLIDER && form != NanoForm.MOB
			&& !jetsRising && !counters.boatOff && player.tickCount >= counters.boatRetry
			&& com.jaymospowers.power.nanite.form.SizeRules.size(player) == com.jaymospowers.power.nanite.form.SizeRules.NORMAL) {
			counters.dryTicks = 0;
			counters.boatUnder = 0;
			return state.withForm(NanoForm.BOAT);
		}
		if (form == NanoForm.BOAT && waterJumpPressed && player.isInWater() && FormRules.roomToStand(player)) {
			// (your screen says how to get back in: see NanoInput)
			counters.boatOff = true;
			counters.boatJumpUsed = true;
			return state.withForm(NanoForm.HUMAN);
		}
		if (form == NanoForm.BOAT) {
			counters.boatUnder = player.isEyeInFluid(FluidTags.WATER) ? Math.min(counters.boatUnder + 1, 1000) : 0;
		}
		if (form == NanoForm.BOAT && player.isInWater() && (player.getLastClientInput().shift() || counters.boatUnder > BOAT_SUNK)
			&& FormRules.roomToStand(player)) {
			// crouch to dive: out of the boat and down you go (back to a boat once you're up at the surface again)
			counters.boatRetry = player.tickCount + 10;
			return state.withForm(NanoForm.HUMAN);
		}
		if (form == NanoForm.BOAT) {
			counters.dryTicks = player.isInWater() ? 0 : counters.dryTicks + 1;
			if ((!state.feature(NanoFeatures.BOAT) || counters.dryTicks > 8) && FormRules.roomToStand(player)) {
				return state.withForm(NanoForm.HUMAN);
			}
			return state;
		}

		// Gliding without an elytra: show the cube glider for as long as the flight lasts.
		final boolean nanoGliding = player.isFallFlying() && !FormRules.hasRealGlider(player);
		if (nanoGliding && form != NanoForm.GLIDER) {
			return state.withForm(NanoForm.GLIDER);
		}
		if (form == NanoForm.GLIDER && !nanoGliding) {
			if (player.onGround()) {
				flightLanding(player, state, counters);
			}
			counters.flightCount = 0;
			return state.withForm(NanoForm.HUMAN);
		}
		if (form == NanoForm.GLIDER) {
			ElytraServer.wear(player); // (gliding on an elytra inside wears it)
			counters.flightY[counters.flightCount++ % counters.flightY.length] = player.getY();
			// gliding into a tall wall while pushing toward it: the legs pour out, catch hold of it and climb (glide, grab, climb in one go)
			if (player.getLastClientInput().forward() && state.feature(NanoFeatures.LEGS) && canRise(player, state) && (counters.gestures & Gestures.CLIMB) != 0
				&& !player.isPassenger() && !player.isInWater() && FormRules.roomToStandUp(player)) {
				final ClimbRules.Wall wall = ClimbRules.wall(player);
				if (wall != null && ClimbRules.facing(player, wall) > CLIMB_FACING && ClimbRules.tallWall(player, wall)) {
					player.stopFallFlying();
					player.setDeltaMovement(Vec3.ZERO);
					player.needsSync = true;
					player.syncVelocity = true;
					counters.climbPush = 0;
					counters.flightCount = 0;
					NaniteBody.event("[nanotech] {} glided into a wall and caught hold", player.getName().getString());
					return state.withForm(NanoForm.RISEN);
				}
			}
		}

		final Input input = player.getLastClientInput();
		counters.jumpWasDown = input.jump();

		// The grapple arm: it holds on until you let go (your game says when), the block or mob it has hold of is gone, or you're
		// somehow far past its reach.
		// Nothing pulls you down while it holds you, so no fall builds up.
		if (form == NanoForm.GRAPPLE) {
			counters.grappleTicks++;
			player.resetFallDistance();
			final GrappleHold hold = state.grapple().orElse(null);
			final Vec3 anchor = hold == null ? null : GrappleRules.anchor(player.level(), hold);
			if (hold == null || anchor == null || !state.feature(NanoFeatures.GRAPPLE) || player.isPassenger() || player.getAbilities().flying
				|| !Loaded.made(player.level(), BlockPos.containing(anchor))
				|| !hold.onMob() && player.level().getBlockState(hold.block()).getCollisionShape(player.level(), hold.block()).isEmpty()
				|| player.getEyePosition().distanceTo(anchor) > GrappleRules.range() + GrappleRules.LOST) {
				return state.withForm(afterGrapple(player, state));
			}
			if (counters.grappleTicks == GrappleRules.shoot(player)) {
				// the hand grabs hold: a clank where it grabbed
				player.level().playSound(null, anchor.x, anchor.y, anchor.z, NanoSounds.GRAPPLE_LATCH, SoundSource.PLAYERS, 0.9F,
					0.95F + player.getRandom().nextFloat() * 0.1F);
			}
			// reeling in (jump held, not there yet) costs a little energy as it goes, and so does being hauled along (to something
			// too level with you to swing from, till it isn't, or you crouch: see GrappleRules.HAUL)
			counters.grappleCrouchFree |= !input.shift();
			if (counters.grappleTicks > GrappleRules.shoot(player)) {
				counters.grappleHauls &= !(input.shift() && counters.grappleCrouchFree) && GrappleRules.hauls(player, hold, anchor);
				if (counters.grappleHauls || input.jump() && !GrappleRules.arrived(player, hold)) {
					drain(player, GrappleRules.REEL_COST);
				}
			}
			return state;
		}

		// Thrusters: you fly until you land (touch the ground without holding jump) or cut them off.
		// They never fall, so the fall never builds up (or hurts when you land).
		if (form == NanoForm.THRUST) {
			counters.thrustTicks++;
			player.resetFallDistance();
			counters.thrustGround = player.onGround() && counters.thrustTicks > 5 && !input.jump() ? counters.thrustGround + 1 : 0;
			if (!ThrustRules.allowed(state) || player.isPassenger() || player.getAbilities().flying || counters.thrustGround > 1) {
				if (counters.thrustGround > 1) {
					flightLanding(player, state, counters);
				}
				counters.flightCount = 0;
				return state.withForm(NanoForm.HUMAN);
			}
			counters.flightY[counters.flightCount++ % counters.flightY.length] = player.getY();
			if (counters.thrustTicks % 2 == 0 && !ThrustRules.limbs(state)) {
				// (Andy's nanite pick D6) the Rig Thrusters' flames under the soles and palms, the nanite spray on top (the limb
				// thrusters burn nothing: their hands and feet are streams of cubes, drawn in each game)
				com.jaymospowers.rig.RigActives.naniteJets(player, player.getDeltaMovement().horizontalDistanceSqr() > 0.04);
			}
			return state;
		}

		// Body text: lasts a few seconds; moving (or switching it off, or getting carried off) pours it back early.
		if (form == NanoForm.SAY) {
			counters.sayTicks++;
			final boolean moving = counters.sayTicks > SAY_GRACE
				&& (input.forward() || input.backward() || input.left() || input.right() || input.jump() || input.shift());
			if (!state.feature(NanoFeatures.SAY) || counters.sayTicks > SAY_TICKS || moving || player.isPassenger() || player.getAbilities().flying) {
				return state.withForm(NanoForm.HUMAN);
			}
			return state;
		}
		// A mob copy: lasts until you change back (or switch it off). Now and then it makes the mob's own noises,
		// like the real thing does (not while you sneak).
		if (form == NanoForm.MOB) {
			if (!state.feature(NanoFeatures.MOB_COPY) || state.mob().isEmpty()) {
				return FormRules.roomToStand(player) ? state.withForm(NanoForm.HUMAN) : state;
			}
			final Mob standIn = MobCopyRules.standIn(player);
			if (standIn != null && player.isAlive() && !player.isShiftKeyDown() && player.getRandom().nextInt(1000) < counters.ambient++) {
				counters.ambient = -standIn.getAmbientSoundInterval();
				standIn.playAmbientSound();
			}
			return state;
		}
		// (Andy's nanite picks D5, Q6; legs picks r1-r7) up on the six legs: they walk you by the Octo Core's arm walk rules (your
		// game moves you: walls, ceilings, Sneak to get lower, the stride across gaps), two blocks up and quicker than a Core's.
		// They stay up until you settle them, run dry of energy, or can't hold on (riding, swimming, flying).
		if (form == NanoForm.RISEN) {
			if (!state.feature(NanoFeatures.LEGS) || !ClimbRules.canHold(player)) {
				player.resetFallDistance();
				return state.withForm(NanoForm.LEGS);
			}
			if (com.jaymospowers.rig.RigOcto.clinging(player) || com.jaymospowers.rig.RigOcto.onCeiling(player) || com.jaymospowers.rig.RigOcto.carried(player)) {
				// the legs have the wall or the ceiling, or hold you up: no fall to take
				player.resetFallDistance();
			}
			return state;
		}
		// In the legs form the legs rise and climb only when you mean it (Andy's picks r1, u3): walking into a wall that's taller
		// than you can step or jump (not a step on a hill or in a cave) for a moment, or jumping at one while pushing toward it.
		if (input.jump()) {
			counters.lastJump = player.tickCount;
		}
		if (form == NanoForm.LEGS) {
			player.resetFallDistance(); // (pick l4: the legs take any fall)
			boolean pushing = false;
			int needs = CLIMB_WALK;
			if (state.feature(NanoFeatures.LEGS) && (counters.gestures & Gestures.CLIMB) != 0 && input.forward() && !input.shift()
				&& ClimbRules.canHold(player)) {
				final ClimbRules.Wall wall = ClimbRules.wall(player);
				pushing = wall != null && ClimbRules.facing(player, wall) > CLIMB_FACING && ClimbRules.tallWall(player, wall)
					&& ClimbRules.beyondFlow(player, wall);
				if (!player.onGround() && player.tickCount - counters.lastJump <= CLIMB_JUMPED) {
					needs = CLIMB_PUSH;
				}
			}
			counters.climbPush = pushing ? counters.climbPush + 1 : 0;
			if (counters.climbPush >= needs) {
				rise(player, state, false);
				return NanoAttachments.get(player);
			}
			return state;
		}
		counters.climbPush = 0;

		// Old saves can still carry the retired form.
		if (form == NanoForm.WALL) return state.withForm(NanoForm.HUMAN);

		// The building platform: stays put under you; jump held raises it, crouch held lowers it, a block a second.
		// Off it (pushed, the power switched off, another world, riding): it comes in.
		if (counters.platformDrop > -1000 && (form != NanoForm.HUMAN && form != NanoForm.PLATFORM || player.isInWater()
			|| player.tickCount - counters.platformDrop > PLATFORM_DROP)) {
			counters.platformDrop = -1000; // (its soft landing is only for the fall straight after it)
		}
		if (form == NanoForm.PLATFORM) {
			final Works works = WORKS.get(player.getUUID());
			final String off = works == null ? "no pad" : !state.feature(NanoFeatures.PLATFORM) ? "switched off"
				: works.dimension() != player.level().dimension() ? "another dimension" : player.isPassenger() ? "riding"
				: player.getAbilities().flying ? "flying" : Math.hypot(player.getX() - counters.platformMiddle.getX() - 0.5,
					player.getZ() - counters.platformMiddle.getZ() - 0.5) > 2.2 ? "off its side"
				: player.getY() < counters.platformMiddle.getY() + 0.5 ? "below it" : player.getY() > counters.platformMiddle.getY() + 4.0 ? "far above it" : null;
			if (off != null) {
				NaniteBody.event("[nanotech] {}'s building platform came in: {} (at {}, its middle {})", player.getName().getString(), off,
					player.blockPosition().toShortString(), counters.platformMiddle.toShortString());
				takeDown(player);
				return state.withForm(NanoForm.HUMAN);
			}
			counters.platformCrouch = input.shift() ? counters.platformCrouch + 1 : 0;
			counters.platformJump = input.jump() ? counters.platformJump + 1 : 0;
			if (player.tickCount - counters.platformMoved >= PLATFORM_STEP) {
				if (counters.platformJump >= PLATFORM_HOLD) {
					movePlatform(player, works, counters, Direction.UP);
				} else if (counters.platformCrouch >= PLATFORM_HOLD) {
					movePlatform(player, works, counters, Direction.DOWN);
				}
			}
			return state;
		}

		// The bridge: lasts while anyone is on it (you, a friend, a horse), or you're still at your end of it. Once
		// it's clear it pulls in after you: straight away if only you used it, after a moment if others did (so the
		// last one across isn't dropped). Wander off from it and it comes back to you.
		if (form == NanoForm.BRIDGE) {
			final Works works = WORKS.get(player.getUUID());
			if (works == null || !state.feature(NanoFeatures.BRIDGE) || works.dimension() != player.level().dimension() || player.isPassenger()
				|| player.getAbilities().flying || !nearBridge(player, works, BRIDGE_LEASH)) {
				takeDown(player);
				return state.withForm(NanoForm.HUMAN);
			}
			final boolean atStart = player.position().distanceTo(works.anchor()) < 1.3 && player.onGround();
			final boolean ownerOn = onBridge(player, works);
			final boolean othersOn = othersOnBridge(player, works);
			if (othersOn) {
				counters.bridgeShared = true;
			}
			if (ownerOn || othersOn || atStart) {
				counters.bridgeBusy = player.tickCount;
			}
			if (player.tickCount - counters.bridgeBusy > (counters.bridgeShared ? BRIDGE_LINGER : BRIDGE_OWN_LINGER)) {
				takeDown(player);
				return state.withForm(NanoForm.HUMAN);
			}
			return state;
		}

		// Making a bridge: crouch at the edge of a drop and keep pushing forward for a moment.
		if (form == NanoForm.HUMAN && !counters.bridgeLeft && state.feature(NanoFeatures.BRIDGE) && (counters.gestures & Gestures.BRIDGE) != 0
			&& player.onGround() && input.shift() && input.forward()
			&& !input.backward() && player.tickCount - counters.lastBuild > BUILD_PAUSE && dropAhead(player)) {
			if (++counters.bridgeTicks == BRIDGE_AFTER) {
				final int raised = raiseBridge(player);
				if (raised > 0) {
					counters.bridgeTicks = 0;
					return state.withForm(NanoForm.BRIDGE);
				}
				if (raised == 0) {
					player.sendOverlayMessage(Txt.t("nano_server.no_room_for_a_bridge", "No room for a bridge that way"));
				}
			}
		} else {
			counters.bridgeTicks = 0;
		}

		// The scout swarm: comes apart with crouch + jump (see the SWARM request), and back the same way.
		if (form == NanoForm.SWARM) {
			player.resetFallDistance(); // sinking slowly to the ground isn't a fall
			// come apart, the body is whole again: the swarm rebuilds any limb it had lost as it pulls back together
			if (++counters.swarmTicks >= com.jaymospowers.power.nanite.form.SwarmMend.AFTER) {
				counters.swarmTicks = com.jaymospowers.power.nanite.form.SwarmMend.AFTER;
				com.jaymospowers.power.nanite.form.SwarmMend.rebuild(player);
			}
			if (!state.feature(NanoFeatures.SWARM) && FormRules.roomToStand(player)) {
				return state.withForm(NanoForm.HUMAN);
			}
			return state;
		}

		if (form == NanoForm.CUSHION) {
			return state.withForm(NanoForm.HUMAN); // (the old cushion shape, from a world saved mid-landing: gone now)
		}

		if (form == NanoForm.SQUEEZE && (!player.isShiftKeyDown() || !state.feature(NanoFeatures.SQUEEZE)) && FormRules.roomToStand(player)) {
			return state.withForm(NanoForm.HUMAN);
		}

		if (form == NanoForm.BLOCK) {
			if (!state.feature(NanoFeatures.BLOCK) && FormRules.roomToStand(player)) {
				return state.withForm(NanoForm.HUMAN);
			}
			final double moved = Math.hypot(player.getX() - counters.lastX, player.getZ() - counters.lastZ);
			if (state.snapped() && moved > 0.05) {
				state = state.withSnapped(false);
			}
			if (state.hidden()) {
				final boolean seen = moved > 0.03 && !FormRules.watchingMobs(player, 8.0).isEmpty();
				counters.suspicion = seen ? counters.suspicion + 2 : Math.max(0, counters.suspicion - 1);
				if (counters.suspicion > 30) {
					state = state.withHidden(false);
					player.sendOverlayMessage(Txt.t("nano_server.youve_been_spotted", "You've been spotted!"));
				}
			}
		}
		return state;
	}

	/**
	 * Called when a player lands; a big fall turns into a cube splash (and, with the cushion on, no damage), or, holding
	 * crouch, a superhero landing. True when it was a superhero landing (no fall damage then).
	 */
	public static boolean onLanding(final ServerPlayer player, final double fallDistance) {
		final boolean fair = EnergyRules.fair(player);
		final Counters counters = counters(player);
		if (NanoAttachments.get(player).chilled()) {
			counters.coldLanding = player.tickCount; // (they were stiff as you hit the ground...)
			ChillServer.landed(player, fallDistance); // (...and a big fall jolts them warm)
		}
		final NanoState state = NanoAttachments.get(player);
		if (player.tickCount - counters.platformDrop <= PLATFORM_DROP) {
			// the building platform came in under you: what's left of it catches you (free: you paid to be up there),
			// unless you're crouching for a superhero landing
			counters.platformDrop = -1000;
			if (!(state.feature(NanoFeatures.LANDING) && fallDistance > LandingRules.MIN_FALL && player.isShiftKeyDown())) {
				if (fallDistance > LandingRules.SOFT_FALL) {
					final NanoPayloads.SoftLanding soft = new NanoPayloads.SoftLanding(player.getId(), LandingRules.softPower(fallDistance));
					for (ServerPlayer watcher : PlayerLookup.tracking(player)) {
						// (with the cushion on, your own game shows its own soft landing straight away)
						if ((watcher != player || !state.feature(NanoFeatures.CUSHION)) && ServerPlayNetworking.canSend(watcher, NanoPayloads.SoftLanding.TYPE)) {
							ServerPlayNetworking.send(watcher, soft);
						}
					}
					if (!state.feature(NanoFeatures.CUSHION) && ServerPlayNetworking.canSend(player, NanoPayloads.SoftLanding.TYPE)) {
						ServerPlayNetworking.send(player, soft);
					}
				}
				return true;
			}
		}
		// where powers cost energy, a landing the nanites soften is paid for (see soften); where they're free, it just doesn't hurt
		if (fair && state.absorbed() && state.feature(NanoFeatures.CUSHION)) {
			counters.softLanding = player.tickCount;
		}
		if (NanoArms.legs(player) && fallDistance > 0.45) {
			// (Andy's pick l4) the nanite legs give like springs: no damage, a soft crystal give everyone hears
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_FALL,
				SoundSource.PLAYERS, (float) Math.min(0.2 + fallDistance * 0.04, 0.7), 1.2F);
			return false;
		}
		if (state.feature(NanoFeatures.LANDING) && fallDistance > LandingRules.MIN_FALL && state.form() == NanoForm.HUMAN && player.isShiftKeyDown()
			&& !player.isPassenger() && !player.isSpectator() && player.isAlive()) {
			slam(player, fallDistance);
			if (fair) {
				counters.softLanding = player.tickCount;
				return false;
			}
			return true;
		}
		if (state.feature(NanoFeatures.CUSHION) && fallDistance > LandingRules.SOFT_FALL && state.form() == NanoForm.HUMAN) {
			// a soft landing: no change of shape, just the body giving at the knees and a few cubes splashing out at the
			// feet (your own game sees its own landing straight away; this is for everyone watching)
			final NanoPayloads.SoftLanding soft = new NanoPayloads.SoftLanding(player.getId(), LandingRules.softPower(fallDistance));
			for (ServerPlayer watcher : PlayerLookup.tracking(player)) {
				if (watcher != player && ServerPlayNetworking.canSend(watcher, NanoPayloads.SoftLanding.TYPE)) {
					ServerPlayNetworking.send(watcher, soft);
				}
			}
		}
		return false;
	}

	/**
	 * Coming down out of the sky on thrusters or the glider holding crouch: the superhero landing, as hard as the drop
	 * over the last few seconds (the way a fall's height sets it). Flying keeps no fall distance, so this is how a
	 * landing from flight is measured.
	 */
	private static void flightLanding(final ServerPlayer player, final NanoState state, final Counters counters) {
		if (!state.feature(NanoFeatures.LANDING) || !player.getLastClientInput().shift() || counters.flightCount == 0 || player.isPassenger()) {
			return;
		}
		double top = player.getY();
		for (int k = 0; k < Math.min(counters.flightCount, counters.flightY.length); k++) {
			top = Math.max(top, counters.flightY[k]);
		}
		final double drop = top - player.getY();
		if (drop > LandingRules.MIN_FALL) {
			slam(player, drop);
		}
	}

	/** Kinetic charge: a hit you took soaks into the nanites (blows, shots and blasts; not burning, drowning and such). */
	public static void shieldHit(ServerPlayer player, net.minecraft.world.damagesource.DamageSource source, float blocked) {
		spend(player, 2);
		if (source.is(net.minecraft.tags.DamageTypeTags.IS_PROJECTILE)) chargeUp(player, source, blocked);
	}

	private static void chargeUp(final ServerPlayer player, final net.minecraft.world.damagesource.DamageSource source, final float damageTaken) {
		final NanoState state = NanoAttachments.get(player);
		// (every form you can be hit in soaks it up: a ball, a climber, a glider, a mob copy...)
		if (!state.feature(NanoFeatures.KINETIC) || !KineticRules.charges(source)) {
			return;
		}
		final int before = NanoAttachments.charge(player);
		if (before >= KineticRules.MAX) {
			return;
		}
		// Quick Charge (on the blast): each hit charges it more, half again as much for each level
		final int quick = com.jaymospowers.power.nanite.form.SuitEnchants.level(player, com.jaymospowers.power.nanite.form.SuitEnchants.Part.BLAST,
			net.minecraft.world.item.enchantment.Enchantments.QUICK_CHARGE);
		final int after = Math.min(KineticRules.MAX, before + Math.round(KineticRules.gain(damageTaken) * (1.0F + 0.5F * quick)));
		NanoAttachments.setCharge(player, after);
		if (after >= KineticRules.MAX) {
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), NanoSounds.KINETIC_FULL, SoundSource.PLAYERS, 0.8F, 1.0F);
		} else {
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), NanoSounds.KINETIC_CHARGE, SoundSource.PLAYERS, 0.5F,
				0.85F + 0.3F * KineticRules.power(after));
		}
	}

	/**
	 * Kinetic charge let out: a blast in front of you, as far and as hard as the charge you stored. Everything in it is
	 * thrown away from you and up (monsters are hurt too; other players only where players can hurt each other); the
	 * charge is used up.
	 */
	private static void blast(final ServerPlayer player) {
		blast(player, player.getLookAngle());
	}

	/** The blast, aimed this way (where you look). */
	private static void blast(final ServerPlayer player, final Vec3 look) {
		ChillServer.warm(player, "a kinetic blast"); // (all that energy let out at once warms the nanites up)
		final ServerLevel level = player.level();
		final int charge = NanoAttachments.charge(player);
		NaniteDeeds.blasted(player, charge);
		final float power = KineticRules.power(charge);
		// the blast's enchantments (see SuitEnchants): Piercing reaches farther, Multishot spreads wider, Power hits harder,
		// Punch throws farther, Flame sets things alight, Channeling calls lightning down in a thunderstorm
		final com.jaymospowers.power.nanite.form.SuitEnchants.Part part = com.jaymospowers.power.nanite.form.SuitEnchants.Part.BLAST;
		final int piercing = com.jaymospowers.power.nanite.form.SuitEnchants.level(player, part, net.minecraft.world.item.enchantment.Enchantments.PIERCING);
		final int multishot = com.jaymospowers.power.nanite.form.SuitEnchants.level(player, part, net.minecraft.world.item.enchantment.Enchantments.MULTISHOT);
		final int powerLevel = com.jaymospowers.power.nanite.form.SuitEnchants.level(player, part, net.minecraft.world.item.enchantment.Enchantments.POWER);
		final int punch = com.jaymospowers.power.nanite.form.SuitEnchants.level(player, part, net.minecraft.world.item.enchantment.Enchantments.PUNCH);
		final boolean flame = com.jaymospowers.power.nanite.form.SuitEnchants.level(player, part, net.minecraft.world.item.enchantment.Enchantments.FLAME) > 0;
		// (overcharged by lightning, Channeling needs no storm, and calls down all its bolts: see the end)
		final boolean overcharged = NanoAttachments.overcharged(player);
		final boolean channeling = com.jaymospowers.power.nanite.form.SuitEnchants.level(player, part, net.minecraft.world.item.enchantment.Enchantments.CHANNELING) > 0
			&& (level.isThundering() || overcharged);
		final double range = KineticRules.range(power) * (1.0 + 0.15 * piercing);
		final double halfAngle = multishot > 0 ? KineticRules.MULTISHOT_HALF_ANGLE : KineticRules.HALF_ANGLE;
		final Vec3 eye = player.getEyePosition();
		final Vec3 flat = new Vec3(look.x, 0.0, look.z).lengthSqr() > 1.0E-6 ? new Vec3(look.x, 0.0, look.z).normalize() : new Vec3(0.0, 0.0, 1.0);
		final double cosHalf = Math.cos(Math.toRadians(halfAngle));
		final net.minecraft.world.damagesource.DamageSource source = player.damageSources().playerAttack(player);
		int thrown = 0;
		int bolts = 0;
		for (net.minecraft.world.entity.LivingEntity target : level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
			player.getBoundingBox().inflate(range), e -> e != player && e.isAlive() && !e.isSpectator()
				&& !(e instanceof net.minecraft.world.entity.decoration.ArmorStand))) {
			final Vec3 to = target.getBoundingBox().getCenter().subtract(eye);
			final double distance = to.length();
			if (distance > range) {
				continue;
			}
			// in front of you (anything right up against you counts too)
			if (distance > 1.5 && to.normalize().dot(look) < cosHalf) {
				continue;
			}
			if (target instanceof net.minecraft.world.entity.player.Player other && !player.canHarmPlayer(other)) {
				continue;
			}
			final double near = 1.0 - distance / range;
			// (Power: a quarter more for each level, and a quarter, the way it is on a bow)
			final float damage = KineticRules.damage(power, near) * (powerLevel > 0 ? 1.0F + 0.25F * (powerLevel + 1) : 1.0F);
			final boolean hurts = target instanceof net.minecraft.world.entity.monster.Enemy || target instanceof net.minecraft.world.entity.player.Player;
			if (hurts) {
				target.hurtServer(level, source, damage);
			}
			// thrown the way you punched, and up (Punch: farther, the way it pushes an arrow's target)
			target.knockback(KineticRules.push(power, near) + 0.6 * punch, -flat.x, -flat.z, source, damage);
			final Vec3 motion = target.getDeltaMovement();
			target.setDeltaMovement(motion.x, Math.max(motion.y, KineticRules.lift(power, near) + Math.max(0.0, look.y) * 0.5), motion.z);
			target.needsSync = true;
			if (flame && hurts && !target.fireImmune()) {
				target.igniteForSeconds(5.0F);
			}
			// Channeling, in a thunderstorm: lightning on what it hits out under the sky (not near enough for it to catch you too)
			if (channeling && bolts < KineticRules.MAX_BOLTS && target.position().subtract(player.position()).horizontalDistance() > KineticRules.BOLT_CLEAR
				&& level.canSeeSky(target.blockPosition())) {
				final net.minecraft.world.entity.LightningBolt bolt = net.minecraft.world.entity.EntityTypes.LIGHTNING_BOLT.create(level,
					net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
				if (bolt != null) {
					bolt.snapTo(Vec3.atBottomCenterOf(target.blockPosition()));
					bolt.setCause(player);
					level.addFreshEntity(bolt);
					level.playSound(null, target.getX(), target.getY(), target.getZ(), net.minecraft.sounds.SoundEvents.TRIDENT_THUNDER, SoundSource.WEATHER, 5.0F, 1.0F);
					bolts++;
				}
			}
			thrown++;
		}
		// overcharged, with Channeling: the rest of its bolts come down too, on the ground across the blast (beyond the
		// clear space round you, out under the sky)
		if (channeling && overcharged) {
			final net.minecraft.util.RandomSource random = level.getRandom();
			for (int tries = 0; bolts < KineticRules.MAX_BOLTS && tries < KineticRules.MAX_BOLTS * 4; tries++) {
				final double yaw = Math.toRadians((random.nextDouble() * 2.0 - 1.0) * halfAngle);
				final double along = KineticRules.BOLT_CLEAR + random.nextDouble() * Math.max(1.0, range - KineticRules.BOLT_CLEAR);
				final Vec3 way = new Vec3(flat.x * Math.cos(yaw) - flat.z * Math.sin(yaw), 0.0, flat.x * Math.sin(yaw) + flat.z * Math.cos(yaw));
				final net.minecraft.core.BlockPos spot = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,
					net.minecraft.core.BlockPos.containing(player.position().add(way.scale(along))));
				if (!level.canSeeSky(spot)) {
					continue;
				}
				final net.minecraft.world.entity.LightningBolt bolt = net.minecraft.world.entity.EntityTypes.LIGHTNING_BOLT.create(level,
					net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
				if (bolt != null) {
					bolt.snapTo(Vec3.atBottomCenterOf(spot));
					bolt.setCause(player);
					level.addFreshEntity(bolt);
					bolts++;
				}
			}
			level.playSound(null, player.getX(), player.getY(), player.getZ(), net.minecraft.sounds.SoundEvents.TRIDENT_THUNDER, SoundSource.WEATHER, 5.0F, 0.8F);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), NanoSounds.KINETIC_BLAST, SoundSource.PLAYERS, 0.8F + 0.6F * power, 1.1F - 0.25F * power);
		if (flame) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), net.minecraft.sounds.SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.7F, 1.1F);
		}
		NanoAttachments.setCharge(player, 0);
		// everyone with the mod sees the blast itself: the fist's nanites shot out the way you punched, flying back into
		// the hand after (see KineticLook); anyone without it gets the game's own rings of force and violet sparks
		final NanoPayloads.Blast blast = new NanoPayloads.Blast(player.getId(), power, (float) range, (float) halfAngle, flame);
		final Set<ServerPlayer> watchers = new HashSet<>(PlayerLookup.tracking(player));
		watchers.add(player);
		final net.minecraft.core.particles.DustParticleOptions violet = new net.minecraft.core.particles.DustParticleOptions(0x9B5CFF, 1.4F);
		for (ServerPlayer watcher : watchers) {
			if (ServerPlayNetworking.canSend(watcher, NanoPayloads.Blast.TYPE)) {
				ServerPlayNetworking.send(watcher, blast);
				continue;
			}
			final int rings = Math.max(2, (int) Math.round(range / 1.6));
			for (int k = 1; k <= rings; k++) {
				final Vec3 at = eye.add(look.scale(range * k / (rings + 0.5)));
				level.sendParticles(watcher, net.minecraft.core.particles.ParticleTypes.SONIC_BOOM, false, false, at.x, at.y - 0.2, at.z, 1, 0.0, 0.0, 0.0, 0.0);
			}
			for (int k = 0; k < 24 + Math.round(36 * power); k++) {
				final double along = range * (0.15 + 0.85 * level.getRandom().nextDouble());
				final double spread = along * Math.tan(Math.toRadians(halfAngle)) * 0.7;
				final Vec3 at = eye.add(look.scale(along)).add((level.getRandom().nextDouble() - 0.5) * spread,
					(level.getRandom().nextDouble() - 0.5) * spread * 0.6, (level.getRandom().nextDouble() - 0.5) * spread);
				level.sendParticles(watcher, violet, false, false, at.x, at.y - 0.2, at.z, 1, 0.0, 0.0, 0.0, 0.0);
			}
		}
		NaniteBody.event("[nanotech] {} let out a kinetic blast: charge {} of {}, reach {} blocks, threw {}{}", player.getName().getString(), charge,
			KineticRules.MAX, String.format("%.1f", range), thrown, bolts > 0 ? ", " + bolts + " lightning" : "");
	}

	/**
	 * The superhero landing: everything near you but pets, townsfolk and the like (Friendly) is thrown back (monsters are hurt
	 * too; other players only where players can hurt each other; with a mace inside, everything it hits), the ground's dust flies up in a ring, and everyone sees your legs burst out across the ground.
	 */
	private static void slam(final ServerPlayer player, final double fallDistance) {
		NaniteDeeds.landed(player, fallDistance);
		final ServerLevel level = player.level();
		final float power = LandingRules.power(fallDistance);
		// with a mace inside: a real smash (see MaceSmash), its damage the mace's own, over an area that grows with the fall
		final ItemStack mace = MaceSmash.mace(player);
		final boolean smash = !mace.isEmpty();
		final double radius = smash ? MaceSmash.radius(fallDistance) : LandingRules.radius(power);
		final net.minecraft.world.damagesource.DamageSource source = player.damageSources().playerAttack(player);
		// the landing's enchantments (see SuitEnchants): Density hits harder the farther you fell, Breach gets through armor
		// (the hits count as made with them, so the game works armor out its own way), Wind Burst bounces you back up
		final ItemStack landing = smash ? MaceSmash.weapon(player, mace) : com.jaymospowers.power.nanite.form.SuitEnchants.landing(player);
		final int density = com.jaymospowers.power.nanite.form.SuitEnchants.level(player, com.jaymospowers.power.nanite.form.SuitEnchants.Part.LANDING,
			net.minecraft.world.item.enchantment.Enchantments.DENSITY);
		int thrown = 0;
		com.jaymospowers.power.nanite.form.SuitEnchants.strike(player, landing);
		try {
			for (net.minecraft.world.entity.LivingEntity target : level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
				player.getBoundingBox().inflate(radius, 2.0, radius), e -> MaceSmash.hits(player, e))) {
				final double dx = target.getX() - player.getX();
				final double dz = target.getZ() - player.getZ();
				final double distance = Math.sqrt(dx * dx + dz * dz);
				if (distance > radius || target instanceof net.minecraft.world.entity.player.Player other && !player.canHarmPlayer(other)) {
					continue;
				}
				final double near = 1.0 - distance / radius;
				final float damage = smash ? MaceSmash.damage(mace, fallDistance, density, near)
					: LandingRules.damage(power, near) + LandingRules.density(density, fallDistance, near);
				if (smash || target instanceof net.minecraft.world.entity.monster.Enemy || target instanceof net.minecraft.world.entity.player.Player) {
					target.hurtServer(level, source, damage);
				}
				// thrown away from where you landed, and up off the ground
				target.knockback(LandingRules.push(power, near), player.getX() - target.getX(), player.getZ() - target.getZ(), source, damage);
				final Vec3 motion = target.getDeltaMovement();
				target.setDeltaMovement(motion.x, Math.max(motion.y, LandingRules.lift(power, near)), motion.z);
				target.needsSync = true;
				thrown++;
			}
		} finally {
			com.jaymospowers.power.nanite.form.SuitEnchants.strike(player, null);
		}
		if (landing != null && thrown > 0) {
			windBurst(player, landing); // (like a mace's, only when it hits something: no bouncing on forever on empty ground)
		}
		if (smash) {
			if (thrown > 0) {
				MaceSmash.wear(player, mace);
			}
			MaceSmash.crater(player, fallDistance);
			MaceSmash.sound(player, fallDistance);
		}
		// (the ground's dust and the ring of nanites racing out over it are drawn by players' games, see LandingLook); and the
		// pack's one landing look on top, in the nanites' amethyst (Andy's nanite picks D2, F3, Q7: every power lands with it)
		com.jaymospowers.core.fx.LandingFx.land(player, power, com.jaymospowers.power.nanite.form.SuitColors.OWN_LIGHTS);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), NanoSounds.LANDING_SLAM, SoundSource.PLAYERS,
			0.9F + 0.6F * power, 1.05F - 0.2F * power);
		final NanoPayloads.Slam slam = new NanoPayloads.Slam(player.getId(), power, (float) radius);
		final Set<ServerPlayer> watchers = new HashSet<>(PlayerLookup.tracking(player));
		watchers.add(player);
		for (ServerPlayer watcher : watchers) {
			if (ServerPlayNetworking.canSend(watcher, NanoPayloads.Slam.TYPE)) {
				ServerPlayNetworking.send(watcher, slam);
			}
		}
		NaniteBody.event("[nanotech] {} made a superhero landing after falling {} blocks: power {}, reach {} blocks, threw {}",
			player.getName().getString(), String.format("%.1f", fallDistance), String.format("%.2f", power), String.format("%.1f", radius), thrown);
	}

	/**
	 * Wind Burst on the landing: the burst of wind the game sets off under a mace that's just smashed down (its own,
	 * level for level, the way the enchantment says), throwing you back up into the air.
	 */
	private static void windBurst(final ServerPlayer player, final ItemStack landing) {
		for (it.unimi.dsi.fastutil.objects.Object2IntMap.Entry<net.minecraft.core.Holder<net.minecraft.world.item.enchantment.Enchantment>> entry
			: com.jaymospowers.power.nanite.form.SuitEnchants.of(landing).entrySet()) {
			if (!entry.getKey().is(net.minecraft.world.item.enchantment.Enchantments.WIND_BURST)) {
				continue;
			}
			for (net.minecraft.world.item.enchantment.TargetedConditionalEffect<net.minecraft.world.item.enchantment.effects.EnchantmentEntityEffect> effect
				: entry.getKey().value().getEffects(net.minecraft.world.item.enchantment.EnchantmentEffectComponents.POST_ATTACK)) {
				if (effect.affected() == net.minecraft.world.item.enchantment.EnchantmentTarget.ATTACKER) {
					effect.effect().apply(player.level(), entry.getIntValue(),
						new net.minecraft.world.item.enchantment.EnchantedItemInUse(landing, net.minecraft.world.entity.EquipmentSlot.MAINHAND, player),
						player, player.position());
				}
			}
			NaniteBody.event("[nanotech] {} bounced back up off a superhero landing (Wind Burst {})", player.getName().getString(), entry.getIntValue());
		}
	}

	/** Gliding into a wall: with the cushion on it doesn't hurt (see LivingEntityMixin); either way, everyone sees the splat. */
	public static void onWallCrash(final ServerPlayer player, final double speed, final Vec3 flight) {
		if (!NanoAttachments.get(player).absorbed()) {
			return;
		}
		final double length = Math.sqrt(flight.x * flight.x + flight.z * flight.z);
		final float dirX = length > 1.0E-4 ? (float) (flight.x / length) : 0.0F;
		final float dirZ = length > 1.0E-4 ? (float) (flight.z / length) : 0.0F;
		final NanoPayloads.Splat splat = new NanoPayloads.Splat(player.getId(), (float) speed, dirX, dirZ);
		final Set<ServerPlayer> watchers = new HashSet<>(PlayerLookup.tracking(player));
		watchers.add(player);
		for (ServerPlayer watcher : watchers) {
			if (ServerPlayNetworking.canSend(watcher, NanoPayloads.Splat.TYPE)) {
				ServerPlayNetworking.send(watcher, splat);
			}
		}
		final float loudness = (float) Mth.clamp(speed / 12.0, 0.3, 1.5);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
			NanoSounds.SPLAT, SoundSource.PLAYERS, loudness, 1.15F - 0.25F * loudness);
	}

	/** How long to lean over an edge before the bridge goes across (ticks), and the longest bridge (blocks, along the ground). */
	private static final int BRIDGE_AFTER = 10;
	public static final int BRIDGE_SPAN = 28;
	/** How long a clear bridge stays (ticks): after you're off it, and after the last of anyone else is. */
	private static final int BRIDGE_OWN_LINGER = 6;
	private static final int BRIDGE_LINGER = 40;
	/** Farther than this from your bridge (blocks) and it comes back to you. */
	private static final double BRIDGE_LEASH = 8.0;
	/** The steepest a bridge goes: one block up (or down) for each block along. */
	private static final double BRIDGE_STEEPEST = 1.0;
	/** No bridge for this long after right-clicking a block: someone placing blocks at an edge is building their own. */
	private static final int BUILD_PAUSE = 20;

	/**
	 * The floor block the player is standing on. Crouched at an edge, their middle can hang a little out over
	 * the drop, so the block under their middle may be empty: then it's the one just behind.
	 */
	private static BlockPos standingFloor(final ServerPlayer player) {
		final ServerLevel level = player.level();
		final BlockPos floor = BlockPos.containing(player.getX(), player.getY() - 0.2, player.getZ());
		return level.getBlockState(floor).getCollisionShape(level, floor).isEmpty() ? floor.relative(player.getDirection().getOpposite()) : floor;
	}

	/** Is there a drop right past the edge in front of the player (no floor there, and nothing below it either)? */
	private static boolean dropAhead(final ServerPlayer player) {
		final ServerLevel level = player.level();
		final BlockPos gap = standingFloor(player).relative(player.getDirection());
		return level.getBlockState(gap).getCollisionShape(level, gap).isEmpty()
			&& level.getBlockState(gap.below()).getCollisionShape(level, gap.below()).isEmpty()
			&& level.getBlockState(gap.above()).getCollisionShape(level, gap.above()).isEmpty();
	}


	// ---------------------------------------------------------------- the building platform 

	/**
	 * A block a second up or down; jump or crouch has to be held this long first (a quick crouch to place a block doesn't
	 * sink it, and jumping twice to take it in doesn't lift it).
	 */
	private static final int PLATFORM_STEP = 20;
	/** How long after the platform comes in its soft landing still waits for the ground (30 seconds). */
	private static final int PLATFORM_DROP = 600;
	private static final int PLATFORM_HOLD = 7;

	/** Can a pad cell go here: empty (or grass, snow, water, what a block would replace), with nobody in it (those riding the pad aside)? */
	private static boolean padFits(final ServerLevel level, final ServerPlayer player, final BlockPos pos, final Set<BlockPos> own,
		final List<net.minecraft.world.entity.LivingEntity> riders) {
		final BlockState there = level.getBlockState(pos);
		if (!(own.contains(pos) && there.is(NanoBlocks.NANITE)) && !there.isAir() && !there.canBeReplaced()) {
			return false;
		}
		return level.getEntities(player, new net.minecraft.world.phys.AABB(pos), e -> !e.isSpectator() && e.isPickable() && !riders.contains(e)).isEmpty()
			&& level.mayInteract(player, pos);
	}

	/**
	 * The platform: your legs spread into a 3 by 3 pad of nanite blocks under your feet (in the air, just under you; on
	 * the ground, where you stand, lifting you a block). Its middle has to fit; the other cells go where they fit.
	 */
	private static boolean raisePlatform(final ServerPlayer player) {
		takeDown(player);
		final ServerLevel level = player.level();
		final BlockPos feet = player.blockPosition();
		int y = player.onGround() ? feet.getY() : feet.getY() - 1;
		if (!player.onGround() && !padFits(level, player, feet.below(), Set.of(), List.of())) {
			y = feet.getY();
		}
		final BlockPos middle = new BlockPos(feet.getX(), y, feet.getZ());
		if (!padFits(level, player, middle, Set.of(), List.of())) {
			return false;
		}
		final double lift = y + 1.0 - player.getY();
		if (lift > 0.0 && !level.noCollision(player, player.getBoundingBox().move(0.0, lift, 0.0))) {
			return false;
		}
		final Set<BlockPos> cells = new HashSet<>();
		final Map<BlockPos, BlockState> originals = new HashMap<>();
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				final BlockPos pos = middle.offset(dx, 0, dz);
				if (pos.equals(middle) || padFits(level, player, pos, Set.of(), List.of())) {
					cells.add(pos.immutable());
					if (!level.getBlockState(pos).isAir()) {
						originals.put(pos.immutable(), level.getBlockState(pos));
					}
				}
			}
		}
		WORKS.put(player.getUUID(), new Works(level.dimension(), cells, player.position(), originals));
		for (BlockPos pos : cells) {
			level.setBlock(pos, NanoBlocks.NANITE.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_ALL);
		}
		final Counters counters = counters(player);
		counters.platformMiddle = middle;
		counters.platformMoved = player.tickCount;
		if (lift > 0.0) {
			player.connection.teleport(player.getX(), y + 1.0, player.getZ(), player.getYRot(), player.getXRot());
		}
		return true;
	}

	/** Everyone else (friends, animals, whoever) standing on the platform. */
	private static List<net.minecraft.world.entity.LivingEntity> padRiders(final ServerPlayer player, final Works works) {
		final List<net.minecraft.world.entity.LivingEntity> riders = new ArrayList<>();
		final BlockPos middle = counters(player).platformMiddle;
		for (net.minecraft.world.entity.LivingEntity other : player.level().getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
			new AABB(middle).inflate(2.0, 1.0, 2.0), e -> e != player && e.isAlive() && !e.isSpectator() && !e.isPassenger())) {
			if (other.getY() > middle.getY() + 0.9 && (works.blocks().contains(other.getOnPos())
				|| works.blocks().contains(BlockPos.containing(other.getX(), other.getY() - 0.2, other.getZ())))) {
				riders.add(other);
			}
		}
		return riders;
	}

	/** The platform moves a block (up, down, or along), you and whoever's on it with it; it stays where it is if any of that won't fit. */
	private static void movePlatform(final ServerPlayer player, final Works works, final Counters counters, final Direction way) {
		final ServerLevel level = player.level();
		final Set<BlockPos> moved = new HashSet<>();
		for (BlockPos pos : works.blocks()) {
			moved.add(pos.relative(way).immutable());
		}
		counters.platformMoved = player.tickCount;
		final List<net.minecraft.world.entity.LivingEntity> riders = padRiders(player, works);
		for (BlockPos pos : moved) {
			if (!padFits(level, player, pos, works.blocks(), riders)) {
				return;
			}
		}
		// you go with it (up: room over your head)
		final net.minecraft.world.phys.AABB box = player.getBoundingBox().move(way.getStepX(), way.getStepY(), way.getStepZ());
		if (way != Direction.DOWN && !level.noCollision(player, box)) {
			return;
		}
		for (net.minecraft.world.entity.LivingEntity rider : riders) {
			if (way != Direction.DOWN && !level.noCollision(rider, rider.getBoundingBox().move(way.getStepX(), way.getStepY(), way.getStepZ()))) {
				return;
			}
		}
		if (!works.blocks().isEmpty()) {
			for (BlockPos pos : works.blocks()) {
				if (!moved.contains(pos) && level.getBlockState(pos).is(NanoBlocks.NANITE)) {
					final BlockState was = works.originals().get(pos);
					level.setBlock(pos, was != null ? was : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),
						net.minecraft.world.level.block.Block.UPDATE_ALL);
				}
			}
		}
		final Map<BlockPos, BlockState> originals = new HashMap<>();
		for (BlockPos pos : moved) {
			final BlockState there = level.getBlockState(pos);
			if (works.blocks().contains(pos)) {
				final BlockState was = works.originals().get(pos);
				if (was != null) {
					originals.put(pos, was);
				}
			} else if (!there.isAir()) {
				originals.put(pos, there);
			}
		}
		WORKS.put(player.getUUID(), new Works(works.dimension(), moved, works.anchor().add(way.getStepX(), way.getStepY(), way.getStepZ()), originals));
		for (BlockPos pos : moved) {
			level.setBlock(pos, NanoBlocks.NANITE.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_ALL);
		}
		counters.platformMiddle = counters.platformMiddle.relative(way);
		if (way != Direction.DOWN) {
			player.connection.teleport(player.getX() + way.getStepX(), player.getY() + way.getStepY(), player.getZ() + way.getStepZ(),
				player.getYRot(), player.getXRot());
			for (net.minecraft.world.entity.LivingEntity rider : riders) {
				if (rider instanceof ServerPlayer other) {
					other.connection.teleport(other.getX() + way.getStepX(), other.getY() + way.getStepY(), other.getZ() + way.getStepZ(),
						other.getYRot(), other.getXRot());
				} else {
					rider.setPos(rider.getX() + way.getStepX(), rider.getY() + way.getStepY(), rider.getZ() + way.getStepZ());
				}
			}
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), NanoSounds.SHIFT, SoundSource.PLAYERS, 0.5F, way == Direction.DOWN ? 0.8F : 1.2F);
	}

	/**
	 * Stretches a bridge out the way the player looks, from the edge of the floor they stand on, up to {@link #BRIDGE_SPAN}
	 * blocks: across a gap, over water or lava, up to a ledge or down to one. Looking at somewhere you could stand (no
	 * steeper than one block up or down for each block along), it runs straight there and meets it; otherwise it runs
	 * level until it meets something. Each block of it goes into an empty space (or water, lava, grass or flowers, which
	 * come back when it's gone) with room to walk above it.
	 *
	 * @return 1 when it's up, 0 with no room for one that way, -1 with not enough energy (the player was told)
	 */
	private static int raiseBridge(final ServerPlayer player) {
		takeDown(player);
		final ServerLevel level = player.level();
		final BlockPos floor = standingFloor(player);
		// which way: toward what you're looking at, if you could stand there and it's in reach; otherwise straight ahead, level
		double dirX = -Mth.sin(player.getYRot() * Mth.DEG_TO_RAD);
		double dirZ = Mth.cos(player.getYRot() * Mth.DEG_TO_RAD);
		double slope = 0.0;
		double reach = BRIDGE_SPAN;
		final Vec3 eye = player.getEyePosition();
		// (what you see: leaves and bars stop the aim, even though you could slip through them)
		final net.minecraft.world.phys.BlockHitResult hit = level.clip(new net.minecraft.world.level.ClipContext(eye,
			eye.add(player.getLookAngle().scale(BRIDGE_SPAN + 8.0)), net.minecraft.world.level.ClipContext.Block.COLLIDER,
			net.minecraft.world.level.ClipContext.Fluid.NONE, net.minecraft.world.phys.shapes.CollisionContext.empty()));
		if (hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
			final BlockPos target = standable(level, hit.getBlockPos());
			if (target != null) {
				final double toX = target.getX() + 0.5 - player.getX();
				final double toZ = target.getZ() + 0.5 - player.getZ();
				final double along = Math.sqrt(toX * toX + toZ * toZ);
				final double rise = target.getY() - floor.getY();
				if (along > 1.2 && along <= BRIDGE_SPAN + 1.0 && Math.abs(rise) <= along * BRIDGE_STEEPEST) {
					dirX = toX / along;
					dirZ = toZ / along;
					slope = rise / along;
					reach = along;
				}
			}
		}
		// the blocks, in order out from your edge: a line of them (side by side where it runs on a slant, so there are
		// no corner-to-corner gaps), each up to a block higher or lower than the last on a slope
		final List<BlockPos> path = new ArrayList<>();
		BlockPos last = floor;
		for (double t = 0.5; t <= reach + 0.25; t += 0.2) {
			// (never more than a block up or down from the last one: every step of it walkable)
			final int y = Mth.clamp(floor.getY() + (int) Math.round(slope * t), last.getY() - 1, last.getY() + 1);
			final BlockPos at = BlockPos.containing(player.getX() + dirX * t, y, player.getZ() + dirZ * t);
			if (at.getX() == last.getX() && at.getZ() == last.getZ()) {
				continue; // (the same column: a slope's new height shows at the next one)
			}
			if (at.getX() != last.getX() && at.getZ() != last.getZ()) {
				path.add(new BlockPos(at.getX(), at.getY(), last.getZ()));
			}
			path.add(at);
			last = at;
		}
		final Set<BlockPos> span = new java.util.LinkedHashSet<>();
		final Map<BlockPos, BlockState> originals = new HashMap<>();
		for (BlockPos at : path) {
			final BlockState was = level.getBlockState(at);
			final boolean open = was.isAir() || bridgeable(level, at, was);
			final boolean headroom = level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty()
				&& level.getBlockState(at.above(2)).getCollisionShape(level, at.above(2)).isEmpty()
				|| span.contains(at.above());
			if (!open && span.isEmpty() && at.getY() <= floor.getY() && headroom) {
				continue; // still your own ground under the way it goes (a ramp starting from flat ground): walk on that
			}
			if (!open || !headroom || !level.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new AABB(at),
				e -> !e.isSpectator() && e.isPickable()).isEmpty()) {
				break; // the far side (or something in the way): the bridge meets it here
			}
			span.add(at.immutable());
			if (!was.isAir()) {
				originals.put(at.immutable(), was);
			}
		}
		if (span.isEmpty()) {
			return 0;
		}
		if (!spend(player, span.size() * EnergyRules.BRIDGE_PER_BLOCK)) {
			return -1;
		}
		// claim them first, so their own checks find them held up
		WORKS.put(player.getUUID(), new Works(level.dimension(), span, player.position(), originals));
		for (BlockPos pos : span) {
			level.setBlock(pos, NanoBlocks.NANITE.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_ALL);
		}
		final Counters counters = counters(player);
		counters.bridgeBusy = player.tickCount;
		counters.bridgeShared = false;
		NaniteBody.event("[nanotech] {} stretched a bridge {} blocks long, rising {} (slope {}){}", player.getName().getString(), span.size(),
			span.isEmpty() ? 0 : ((BlockPos) span.toArray()[span.size() - 1]).getY() - floor.getY(), String.format("%.2f", slope),
			originals.isEmpty() ? "" : ", over " + originals.size() + " blocks of water, lava or plants");
		return 1;
	}

	/** What a bridge block can go in besides air (and comes back afterwards): water, lava, grass, flowers, snow. */
	private static boolean bridgeable(final ServerLevel level, final BlockPos pos, final BlockState state) {
		if (state.is(NanoBlocks.NANITE) || state.hasBlockEntity()) {
			return false;
		}
		if (state.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) {
			return true;
		}
		return state.canBeReplaced() && state.getCollisionShape(level, pos).isEmpty();
	}

	/**
	 * Where you'd stand looking at this block: the block itself if there's room to stand on it, or the first one above it
	 * that has room (up to two blocks up: the top of a low wall you're looking at the side of). Null if there's none.
	 */
	private static @org.jspecify.annotations.Nullable BlockPos standable(final ServerLevel level, final BlockPos looked) {
		for (int up = 0; up <= 2; up++) {
			final BlockPos at = looked.above(up);
			final BlockPos head = at.above();
			// (somewhere dry: the bottom of a pond isn't somewhere to go)
			if (!level.getBlockState(at).getCollisionShape(level, at).isEmpty()
				&& level.getBlockState(head).getCollisionShape(level, head).isEmpty() && level.getFluidState(head).isEmpty()
				&& level.getBlockState(head.above()).getCollisionShape(level, head.above()).isEmpty() && level.getFluidState(head.above()).isEmpty()) {
				return at;
			}
		}
		return null;
	}

	/** Is this player standing on their own bridge? */
	private static boolean onBridge(final ServerPlayer player, final Works works) {
		return player.onGround() && works.blocks().contains(player.getOnPos());
	}

	/** Is anyone else (a player, a mob, a horse) standing on this player's bridge? */
	private static boolean othersOnBridge(final ServerPlayer player, final Works works) {
		AABB area = null;
		for (BlockPos pos : works.blocks()) {
			area = area == null ? new AABB(pos) : area.minmax(new AABB(pos));
		}
		if (area == null) {
			return false;
		}
		for (net.minecraft.world.entity.LivingEntity other : player.level().getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
			area.inflate(0.5, 2.0, 0.5), e -> e != player && e.isAlive() && !e.isSpectator())) {
			if (works.blocks().contains(other.getOnPos()) || works.blocks().contains(BlockPos.containing(other.getX(), other.getY() - 0.2, other.getZ()))) {
				return true;
			}
		}
		return false;
	}

	/** Is this player within {@code reach} blocks of any block of their bridge? */
	private static boolean nearBridge(final ServerPlayer player, final Works works, final double reach) {
		for (BlockPos pos : works.blocks()) {
			if (pos.distToCenterSqr(player.position()) < (reach + 0.5) * (reach + 0.5)) {
				return true;
			}
		}
		return false;
	}

	/** Takes down whatever nanite blocks this player was holding up. */
	private static void takeDown(final ServerPlayer player) {
		final Works works = WORKS.remove(player.getUUID());
		final Counters counters = COUNTERS.get(player.getUUID());
		if (counters != null) {
			counters.bridgeLeft = false;
			if (works != null && NanoAttachments.get(player).form() == NanoForm.PLATFORM) {
				counters.platformDrop = player.tickCount; // the soft landing (see onLanding)
			}
		}
		if (works == null) {
			return;
		}
		final ServerLevel level = player.level().getServer().getLevel(works.dimension());
		if (level == null) {
			return;
		}
		for (BlockPos pos : works.blocks()) {
			if (level.getBlockState(pos).is(NanoBlocks.NANITE)) {
				// whatever was there before (the water, the lava, the grass) comes back
				final BlockState was = works.originals().get(pos);
				if (was != null) {
					level.setBlock(pos, was, net.minecraft.world.level.block.Block.UPDATE_ALL);
				} else {
					level.removeBlock(pos, false);
				}
			}
		}
	}

	/** Is somebody holding up a nanite block here? (Each nanite block asks this now and then.) */
	public static boolean holdsUp(final ServerLevel level, final BlockPos pos) {
		if (com.jaymospowers.power.nanite.tock.TockWorks.holds(level, pos)) {
			return true; // a wall Tock put up for the Mad Tinkerer
		}
		for (Works works : WORKS.values()) {
			if (works.dimension() == level.dimension() && works.blocks().contains(pos)) {
				return true;
			}
		}
		return false;
	}

	// ---------------------------------------------------------------- items

	/** The mod's free Nanites on a first join, switched off for the pack (the Mad Tinkerer gives them, to Tinkerers only). */
	static final boolean STARTER_OFF = true;

	private static void giveStarterNanites(final ServerPlayer player) {
		final NanoState state = NanoAttachments.get(player);
		// In the pack nobody gets free nanites on joining: they come from the Mad Tinkerer, to Tinkerers only.
		if (STARTER_OFF || state.starterGiven()) {
			return;
		}
		NanoAttachments.set(player, state.withStarterGiven());
		if (!state.absorbed()) {
			giveOrDrop(player, new ItemStack(NanoItems.NANITES));
		}
	}

	private static void giveOrDrop(final ServerPlayer player, final ItemStack stack) {
		if (!player.getInventory().add(stack) && !stack.isEmpty()) {
			player.drop(stack, false, Prediction.SERVER_ONLY);
		}
	}

	// ---------------------------------------------------------------- powers

	private static void applyPowers(final ServerPlayer player, final NanoState state) {
		final boolean boat = state.form() == NanoForm.BOAT;
		modifier(player, Attributes.MOVEMENT_SPEED, BOAT_SPEED, boat ? 0.6 : 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
		modifier(player, Attributes.WATER_MOVEMENT_EFFICIENCY, BOAT_WATER, boat ? 1.0 : 0.0, AttributeModifier.Operation.ADD_VALUE);
		final boolean fair = EnergyRules.fair(player);
		// Where powers are free, the cushion is a creative toy: with it switched on, falls never hurt. Where they cost
		// energy, the cushion pays for each fall instead (see soften).
		modifier(player, Attributes.FALL_DAMAGE_MULTIPLIER, CUSHION_FALL,
			!fair && state.feature(NanoFeatures.CUSHION) ? state.chilled() ? -ChillRules.CUSHION_SHARE : -1.0 : 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		// (Andy's pick l4) nanite legs, on the ground or risen, take any fall for free.
		modifier(player, Attributes.FALL_DAMAGE_MULTIPLIER, LEGS_FALL, state.absorbed() && NanoArms.legsForm(state.form()) ? -1.0 : 0.0,
			AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		// Nano tools: an empty hand that hits becomes a blade: the best sword you carry (a stone one with none) where tools
		// have to be earned; where powers are free, as strong as a netherite sword and as quick as a bare fist.
		final boolean blade = NanoTools.active(player);
		modifier(player, Attributes.ATTACK_DAMAGE, BLADE_DAMAGE, blade ? NanoTools.bladeDamage(player) : 0.0, AttributeModifier.Operation.ADD_VALUE);
		modifier(player, Attributes.ATTACK_SPEED, BLADE_SPEED, blade ? NanoTools.bladeSpeed(player) : 0.0, AttributeModifier.Operation.ADD_VALUE);
		// The suit: armor plating, a sealed helmet and night vision. Where powers are free, plating like iron and you never run
		// out of air; where they cost energy, plating like gold and your air lasts twice as long.
		final boolean suit = state.suited() && state.feature(NanoFeatures.SUIT);
		// the suit's nanite pieces, in the armor slots you've left empty (real armor counts for itself, as always)
		modifier(player, Attributes.ARMOR, SUIT_ARMOR, suit ? com.jaymospowers.power.nanite.form.SuitRules.armor(player, fair) : 0.0, AttributeModifier.Operation.ADD_VALUE);
		modifier(player, Attributes.ARMOR_TOUGHNESS, SUIT_TOUGHNESS, 0.0, AttributeModifier.Operation.ADD_VALUE);
		final MobEffectInstance sight = player.getEffect(MobEffects.NIGHT_VISION);
		// Helmet + chest sealed with air left in the store keeps underwater air full; night vision stays with the helmet.
		final boolean helm = suit && (com.jaymospowers.power.nanite.form.SuitRules.built(player) & com.jaymospowers.power.nanite.form.SuitRules.bit(net.minecraft.world.entity.EquipmentSlot.HEAD)) != 0;
		if (SuitSeal.protectsAir(player) && player.isEyeInFluid(FluidTags.WATER)) {
			player.setAirSupply(player.getMaxAirSupply());
		}
		if (helm) {
			if (sight == null || sight.getDuration() < SUIT_SIGHT - 100 && sight.isAmbient()) {
				player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, SUIT_SIGHT, 0, true, false, true));
			}
		} else if (sight != null && sight.isAmbient() && sight.getDuration() <= SUIT_SIGHT && !sight.isVisible()) {
			// the suit's own night vision goes with it (a potion's stays)
			player.removeEffect(MobEffects.NIGHT_VISION);
		}
		// what the suit's enchantments do through the body's own numbers (Respiration, Swift Sneak and so on)
		SuitEnchanting.tick(player);
	}

	private static void modifier(
		final ServerPlayer player, final Holder<Attribute> attribute, final Identifier id, final double amount, final AttributeModifier.Operation operation
	) {
		final AttributeInstance instance = player.getAttribute(attribute);
		if (instance == null) {
			return;
		}
		if (amount == 0.0) {
			if (instance.hasModifier(id)) {
				instance.removeModifier(id);
			}
		} else {
			final AttributeModifier existing = instance.getModifier(id);
			if (existing == null || existing.amount() != amount) {
				instance.addOrUpdateTransientModifier(new AttributeModifier(id, amount, operation));
			}
		}
	}

	// ---------------------------------------------------------------- helpers

	/** Saves the new state (which syncs it) and resizes the hitbox when the form changed. */
	public static void setForm(final ServerPlayer player, final NanoState next) {
		final NanoState current = NanoAttachments.get(player);
		if (current.equals(next)) {
			return;
		}
		if (next.form() == NanoForm.SWARM && current.form() != NanoForm.SWARM && com.jaymospowers.power.nanite.form.HeldRules.held(player, com.jaymospowers.power.nanite.form.HeldRules.TETHERED)) {
			// a captive's collar or rope holds the nanites together until it's broken (Andy's nanite pick Q4)
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), net.minecraft.sounds.SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.8F, 0.9F);
			return;
		}
		if (!com.jaymospowers.power.nanite.form.SizeRules.keepsSize(next.form())) {
			SizePower.resetNow(player); // a form with a shape of its own: your own size first
		}
		if ((current.form() != next.form() || !current.mob().equals(next.mob())) && !makeRoom(player, next)) {
			return; // no room for that shape here: stay as you are
		}
		NanoAttachments.set(player, next);
		if (current.form() != next.form()) {
			BackLegsServer.formChanged(player, next.form()); // (the four back legs go in out of the legs form)
		}
		if (!current.mob().equals(next.mob())) {
			MobCopyRules.forget(player); // a new copy (or none): every mob is fooled again
		}
		if (current.form() != next.form() || !current.mob().equals(next.mob())) {
			player.refreshDimensions();
			NaniteDeeds.became(player, next);
			NaniteBody.LOG.debug("{} -> {}", player.getName().getString(), next.form());
			if (current.absorbed() && next.absorbed()) {
				formSound(player, current.form(), next.form());
				// (Andy's nanite picks B5, Q12) a day of use toward the next power; and folk who see the body change react
				com.jaymospowers.power.nanite.form.NanoOpening.used(player);
				// (rising onto the six legs is a change folk can see too: Andy's legs pick l5)
				if (current.form() == NanoForm.HUMAN || next.form() == NanoForm.HUMAN || next.form() == NanoForm.RISEN) {
					com.jaymospowers.compat.KingdomsCompat.call("Swarms", "morphed", new Class<?>[] {ServerPlayer.class}, null, player);
				}
			}
		}
	}

	/**
	 * A change of shape can make the body bigger: a block, a ball and a boat are all wider than you are (and a copied
	 * mob can be bigger every way). The game doesn't push a player out of a wall when they get bigger (it does for
	 * mobs), so changing next to a wall would leave you partly inside it, suffocating. So the body first steps aside
	 * to where the new shape fits (a fraction of a block, never through anything); with no room close by, the change
	 * doesn't happen (and you're told, if you asked for it). Changing back to your own size always happens (the
	 * callers check there's room to stand or at least crouch): you come back crouching if there's no room to stand,
	 * rather than with your head in the ceiling.
	 */
	private static boolean makeRoom(final ServerPlayer player, final NanoState next) {
		if (player.isPassenger() || player.isSpectator()) {
			return true; // a ride holds you where you are
		}
		final EntityDimensions size = next.form() == NanoForm.MOB && next.mob().isPresent() ? next.mob().get().dimensions() : next.form().dimensions();
		if (size == null) {
			if (!FormRules.roomToStandUp(player)) {
				player.setPose(net.minecraft.world.entity.Pose.CROUCHING);
			}
			return true;
		}
		final Vec3 room = FormRules.roomFor(player, size);
		if (room == null) {
			if (next.form() == NanoForm.BOAT) {
				counters(player).boatRetry = player.tickCount + BOAT_RETRY; // a channel too narrow for a boat: you just swim
			} else {
				player.sendOverlayMessage(Txt.t("nano_server.no_room_to_change_shape", "No room to change shape here"));
			}
			return false;
		}
		if (room.distanceToSqr(player.position()) > 1.0E-10) {
			player.connection.teleport(new net.minecraft.world.entity.PositionMoveRotation(room, Vec3.ZERO, 0.0F, 0.0F),
				net.minecraft.world.entity.Relative.union(net.minecraft.world.entity.Relative.DELTA, net.minecraft.world.entity.Relative.ROTATION));
		}
		return true;
	}

	/** The sound of changing form (everyone nearby hears it). */
	private static void formSound(final ServerPlayer player, final NanoForm from, final NanoForm to) {
		// (Andy 2026-12-11, pick c5) every change, both ways, carries the swarm's soft rustle of cubes under its own sound
		final boolean swarmy = to == NanoForm.SWARM || to == NanoForm.SAY
			|| to == NanoForm.HUMAN && (from == NanoForm.SWARM || from == NanoForm.WALL || from == NanoForm.BRIDGE || from == NanoForm.PLATFORM || from == NanoForm.SAY);
		if (!swarmy) {
			play(player, NanoSounds.GATHER, 0.28F, 1.3F + player.getRandom().nextFloat() * 0.15F);
		}
		switch (to) {
			// (the everyday ones are quieter: they happen all the time while moving about)
			case GLIDER -> play(player, NanoSounds.GLIDE, 0.55F, 0.95F + player.getRandom().nextFloat() * 0.1F);
			case LEGS -> {
				if (from == NanoForm.RISEN) {
					play(player, NanoSounds.STRAND, 0.45F, 0.85F); // the six legs draw back into two
				} else {
					play(player, NanoSounds.SHIFT, 0.5F, 1.05F + player.getRandom().nextFloat() * 0.1F);
				}
			}
			case RISEN -> play(player, NanoSounds.GRAB, 0.55F, 0.9F + player.getRandom().nextFloat() * 0.2F);
			case SWARM -> play(player, NanoSounds.SCATTER, 0.85F, 0.95F + player.getRandom().nextFloat() * 0.1F);
			case WALL -> play(player, NanoSounds.WALL_UP, 0.85F, 0.95F + player.getRandom().nextFloat() * 0.1F);
			case BRIDGE, PLATFORM -> play(player, NanoSounds.WALL_UP, 0.8F, 0.8F + player.getRandom().nextFloat() * 0.08F);
			case SAY -> play(player, NanoSounds.SCATTER, 0.8F, 1.25F + player.getRandom().nextFloat() * 0.1F);
			case THRUST -> {
				if (ThrustRules.limbs(NanoAttachments.get(player))) {
					// the limb thrusters: hands and feet come apart into streams of cubes, no jets lighting
					play(player, NanoSounds.SCATTER, 0.6F, 1.2F + player.getRandom().nextFloat() * 0.1F);
				} else {
					play(player, NanoSounds.THRUST_START, 0.9F, 0.95F + player.getRandom().nextFloat() * 0.1F);
				}
			}
			case GRAPPLE -> {
				// (the arm shooting out has its own sound, played when it fires)
			}
			case HUMAN -> {
				if (from == NanoForm.GRAPPLE) {
					play(player, NanoSounds.GRAPPLE_RELEASE, 0.75F, 0.95F + player.getRandom().nextFloat() * 0.1F);
				} else if (from == NanoForm.THRUST && !NanoAttachments.get(player).feature(NanoFeatures.THRUST)) {
					play(player, NanoSounds.GATHER, 0.6F, 1.2F + player.getRandom().nextFloat() * 0.1F); // the limb thrusters pour back
				} else if (from == NanoForm.THRUST) {
					play(player, NanoSounds.THRUST_STOP, 0.8F, 0.95F + player.getRandom().nextFloat() * 0.1F);
				} else if (from == NanoForm.SWARM || from == NanoForm.WALL || from == NanoForm.BRIDGE || from == NanoForm.PLATFORM || from == NanoForm.SAY) {
					play(player, NanoSounds.GATHER, 0.85F, from == NanoForm.WALL ? 1.1F : 0.95F + player.getRandom().nextFloat() * 0.1F);
				} else if (from == NanoForm.RISEN) {
					play(player, NanoSounds.STRAND, 0.4F, 0.8F);
				} else if (from != NanoForm.GLIDER && from != NanoForm.CUSHION) {
					play(player, NanoSounds.SHIFT, 0.4F, 1.15F);
				}
			}
			default -> play(player, NanoSounds.SHIFT, 0.8F, 0.92F + player.getRandom().nextFloat() * 0.16F);
		}
	}

	private static void play(final ServerPlayer player, final SoundEvent sound, final float volume, final float pitch) {
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
	}

	/** Getting hurt knocks cubes off (crack), and dying powers the nanites down. */
	private static void hurtSounds() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (damageTaken > 0 && !blocked && source.getDirectEntity() instanceof net.minecraft.world.entity.LivingEntity attacker
				&& (source.is(net.minecraft.world.damagesource.DamageTypes.PLAYER_ATTACK) || source.is(net.minecraft.world.damagesource.DamageTypes.MOB_ATTACK))) SuitWork.strike(attacker, entity);
			if (source.getEntity() instanceof ServerPlayer attacker && entity instanceof Mob hit) {
				final MobCopy copy = MobCopyRules.copying(attacker);
				if (copy != null && copy.type() == hit.getType()) {
					MobCopyRules.expose(attacker, hit); // you hit one of "your own": that one knows it's you now
				}
			}
			if (entity instanceof ServerPlayer player && !blocked && damageTaken > 0.0F && entity.isAlive()
				&& NanoAttachments.get(player).absorbed() && NanoAttachments.get(player).form() != NanoForm.BLOCK
				&& NanoAttachments.get(player).form() != NanoForm.MOB) {
				play(player, NanoSounds.HIT, 0.7F, 0.9F + player.getRandom().nextFloat() * 0.25F);
				chargeUp(player, source, damageTaken);
				if (NanoAttachments.get(player).form() == NanoForm.SAY) {
					// a hit knocks the letters apart: back into your body
					setForm(player, NanoAttachments.get(player).withForm(NanoForm.HUMAN));
				}
				if (ThrustRules.limbs(NanoAttachments.get(player)) && damageTaken >= ThrustRules.LIMBS_KNOCKOUT) {
					// a big hit scatters the limb thrusters' streams: they pour back into your hands and feet and you drop
					setForm(player, NanoAttachments.get(player).withForm(NanoForm.HUMAN));
					player.sendOverlayMessage(Txt.t("nano_server.limbs_scattered", "The hit scattered your limb thrusters"));
					NaniteBody.event("[nanotech] {} knocked off the limb thrusters by {} damage", player.getName().getString(), damageTaken);
				}
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				takeDown(player);
				DecoyPower.end(player.level().getServer(), player.getUUID(), DecoyPower.Ending.GONE);
				if (NanoAttachments.get(player).absorbed()) {
					play(player, NanoSounds.POWER_DOWN, 1.0F, 1.0F);
				}
			}
		});
	}

	/** Is there a gap in front that a crouching player can't fit through but a squeezed one can? */
	private static boolean gapAhead(final ServerPlayer player) {
		final Vec3 look = Vec3.directionFromRotation(0.0F, player.getYRot());
		final Vec3 ahead = player.position().add(look.scale(0.55));
		final EntityDimensions squeezed = NanoForm.SQUEEZE.dimensions();
		final AABB small = squeezed.makeBoundingBox(ahead).deflate(1.0E-3);
		final AABB crouch = EntityDimensions.scalable(0.6F, 1.5F).makeBoundingBox(ahead).deflate(1.0E-3);
		return player.level().noCollision(player, small) && !player.level().noCollision(player, crouch);
	}

	private static Counters counters(final ServerPlayer player) {
		return COUNTERS.computeIfAbsent(player.getUUID(), uuid -> new Counters());
	}

	private static Identifier id(final String path) {
		return Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, path);
	}
}
