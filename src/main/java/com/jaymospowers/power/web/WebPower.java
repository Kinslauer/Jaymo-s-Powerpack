package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.api.Power;
import com.jaymospowers.api.PowerKey;
import com.jaymospowers.core.PowerInput;
import com.jaymospowers.core.Powers;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Web Slinger, server side. Swinging itself is simulated on the client (player motion is client-authoritative); the
 * server checks each swing web the client reports, shows the line to everyone, keeps the swinger from being kicked
 * for flying, and cancels fall damage until they land. Zip, Web Shot and Yank are decided here.
 */
public final class WebPower implements Power {
	public static final WebPower INSTANCE = new WebPower();
	public static final Identifier ID = JaymosPowers.id("web");

	/** Cooldowns, in ticks. */
	public static final int ZIP_COOLDOWN = 40;
	/** Cooldown ticks shaved off Zip and Yank each second per Flourish tier. */
	public static final int FLOURISH_HASTE = 3;
	public static final int SHOT_COOLDOWN = 30;
	/** Web Shot charges for up to this long (hold V); the cooldown grows from SHOT_COOLDOWN to this at a full charge. */
	public static final int SHOT_CHARGE_TICKS = 60;
	public static final int SHOT_COOLDOWN_MAX = 100;
	/**
	 * The V wheel's shots ({@link WebWheel}). Pellets: {@code PELLET_SPEED}, one per tap, as fast as you can tap (Andy):
	 * only {@code PELLET_COOLDOWN} ticks apart at least, an anti-spam floor of the pellet's own that doesn't touch V's
	 * cooldown (so the chip doesn't flicker). Pellet hits stack, and five web the target up (see
	 * {@link WebStrength#shotHit}). The blast (or the suit's black mass) charges from when V was pressed. A V press let go
	 * before {@code SHOT_TAP_TICKS} is a tap (Web Snatch's, on your own web).
	 * <p>Shots only leave a web shooter (Andy: "only when you have web shooters equipped and spare web in the
	 * canisters"): every pellet, bomb and blast uses one web from a wrist with fluid (the main hand's first, see
	 * {@link WebShooters#shotHand}); without, the wheel has only your own web's moves. The symbiote's black mass isn't
	 * web, so the suit's needs no shooters.
	 */
	public static final int SHOT_TAP_TICKS = 20, PELLET_COOLDOWN = 2;
	public static final float PELLET_SPEED = 3.6F;
	public static final int YANK_COOLDOWN = 80;
	/** From this level (abilities unlocked) B strings weblines, before Yank itself unlocks; kept for good after. */
	public static final int WEBLINE_LEVEL = 1;
	/** Zip reach, and how fast the client reels you in (blocks/tick; used here to time the zip). */
	public static final double ZIP_RANGE = 48.0;
	public static final double ZIP_SPEED = 1.8;
	/** A zip taken while gliding tows you for this long (ticks, 1.5 s), then lets go and the line falls limp. */
	static final int GLIDE_ZIP_TICKS = 30;
	/** Yank reach, and how much a slinger can haul (bounding-box volume; see {@link WebHeft}): heavier, you fly to it. Player = 0.65. */
	public static final double YANK_RANGE = 24.0;
	public static final double YANK_HEAVY_VOLUME = 4.0;
	/**
	 * Holding Yank keeps the web stuck to its target like a lead: past {@code TETHER_LENGTH} it's pulled back toward
	 * you (springy, at most {@code TETHER_MAX_PULL} b/t a tick), so you can drag it along or let it hang under you. The
	 * line snaps if it's stretched past {@code TETHER_BREAK} (a mob: for {@code WebLead.MOB_SNAP_TICKS} in a row), or if
	 * a held player hits something or swings (a mob's attacks don't break it; see {@link WebLead}).
	 */
	public static final double TETHER_LENGTH = 3.0;
	public static final double TETHER_SPRING = 0.25;
	public static final double TETHER_MAX_PULL = 1.1;
	public static final double TETHER_BREAK = 4.5;
	/**
	 * A swing web stuck to a creature (see {@link WebAnchors#entityTarget}) lets go past this many times its reach, and
	 * only drags creatures up to this big (width × height, blocks²: a horse is about 2.2, an iron golem 3.8).
	 */
	static final double ENTITY_WEB_BREAK = 1.5;
	static final double ENTITY_WEB_MAX_SIZE = 4.5;
	/**
	 * Both swing webs on small things (see {@link WebAnchors#reelable}) and Sneak held: you reel them in, hand over
	 * hand, at {@code REEL_SPEED} b/t (lifted a little off the ground so they don't snag), until they're
	 * {@code REEL_HOLD} blocks off, where they're held at your feet (an item is close enough to pick up). Bigger
	 * catches are a slingshot as before.
	 */
	public static final double REEL_MAX_SIZE = 1.0;
	static final double REEL_SPEED = 0.55, REEL_LIFT = 0.12, REEL_HOLD = 1.2;
	/**
	 * Double-tap Sneak (two presses within {@code REEL_TAP_TICKS}) while reeling: a hard yank, the catch snapped in at
	 * {@code REEL_YANK_SPEED} b/t (with {@code REEL_YANK_LIFT}) for up to {@code REEL_YANK_TICKS}, Sneak held or not.
	 */
	static final int REEL_TAP_TICKS = 6, REEL_YANK_TICKS = 8;
	static final double REEL_YANK_SPEED = 1.6, REEL_YANK_LIFT = 0.3;
	/**
	 * A <i>player</i> on the Yank line can fight it: they're pulled more gently than a mob ({@code PLAYER_TETHER_*}),
	 * so they can lean away against it, and holding it stretched past {@code TETHER_LENGTH + PLAYER_STRAIN_OVER} for
	 * {@code PLAYER_STRAIN_TICKS} snaps it. Attacking (a swing) breaks it outright, as before.
	 */
	public static final double PLAYER_TETHER_SPRING = 0.08;
	public static final double PLAYER_TETHER_MAX_PULL = 0.22;
	public static final double PLAYER_STRAIN_OVER = 1.5;
	public static final int PLAYER_STRAIN_TICKS = 30;
	/** Landing out of a wing glide doesn't hurt: fall damage is cut by this fraction while spread (and a moment after folding). */
	public static final double WINGS_FEATHER_FALLING = 1.0;
	public static final int WINGS_FEATHER_LINGER = 10;
	private static final Identifier FEATHER_ID = JaymosPowers.id("web_wings_feather");
	/** Web Shot launch speed (a snowball is 1.5). */
	public static final float SHOT_SPEED = 2.4F;
	/** Fall-damage grace after a swing/zip lasts until you land, or this long at most. */
	private static final int GRACE_MAX_TICKS = 1200;

	private static final Identifier SAFE_FALL_ID = JaymosPowers.id("web_safe_fall");
	/** A web slinger is a little floatier than anyone else: this much less gravity, always (time to aim the next web). */
	public static final double FLOAT_GRAVITY = -0.2;
	private static final Identifier FLOAT_ID = JaymosPowers.id("web_float");

	/** The web line a player has out from their main hand (swing, zip or yank), for everyone to draw. */
	public static final AttachmentType<WebLine> LINE = AttachmentRegistry.create(JaymosPowers.id("web_line"),
		builder -> builder.syncWith(WebLine.STREAM_CODEC, AttachmentSyncPredicate.all()));
	/** Web wings spread (glide), for everyone to draw. */
	/** The suit's charged jump is coiling (synced to everyone, who see the crouch). */
	public static final AttachmentType<Boolean> CHARGING = AttachmentRegistry.create(JaymosPowers.id("web_charging"),
		builder -> builder.syncWith(net.minecraft.network.codec.ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	public static final AttachmentType<Boolean> WINGS = AttachmentRegistry.create(JaymosPowers.id("web_wings"),
		builder -> builder.syncWith(net.minecraft.network.codec.ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	/** Spread wings flared to airbrake (Sneak while gliding), for everyone to draw. */
	public static final AttachmentType<Boolean> WINGS_BRAKE = AttachmentRegistry.create(JaymosPowers.id("web_wings_brake"),
		builder -> builder.syncWith(net.minecraft.network.codec.ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	/** Hanging head down from a swing line above (everyone draws it; see {@link WebHanging}). */
	public static final AttachmentType<Boolean> UPSIDE = AttachmentRegistry.create(JaymosPowers.id("web_upside"),
		builder -> builder.syncWith(net.minecraft.network.codec.ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	/** Settled into a balanced crouch on a narrow top (everyone draws it; see {@link WebPerch}). */
	public static final AttachmentType<Boolean> PERCH = AttachmentRegistry.create(JaymosPowers.id("web_perch"),
		builder -> builder.syncWith(net.minecraft.network.codec.ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	/** Wings last a few seconds; the server folds them itself after this long in case the client never says so. */
	public static final int WINGS_TICKS = 80;
	public static final int WINGS_COOLDOWN = 60;
	/** The entity a player's Yank web is holding (entity id), for everyone to draw. */
	public static final AttachmentType<Integer> TETHER = AttachmentRegistry.create(JaymosPowers.id("web_tether"),
		builder -> builder.syncWith(net.minecraft.network.codec.ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	/** On a creature held by someone's Yank web: it's being dragged (clients ragdoll it). */
	public static final AttachmentType<Boolean> HELD = AttachmentRegistry.create(JaymosPowers.id("web_held"),
		builder -> builder.syncWith(net.minecraft.network.codec.ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	/** On a creature hitched to a block by a web: where the line is tied (clients draw it, and ragdoll the creature). */
	public static final AttachmentType<java.util.List<WebHitches.Line>> HITCH = AttachmentRegistry.create(JaymosPowers.id("web_hitch"),
		builder -> builder.syncWith(WebHitches.Line.STREAM_CODEC.apply(net.minecraft.network.codec.ByteBufCodecs.list()), AttachmentSyncPredicate.all()));
	/** Reach for tying a held creature off to a block (release Yank while aiming at it). */
	public static final double HITCH_REACH = 24.0;
	/** The off-hand swing web, if one's out. */
	public static final AttachmentType<WebLine> LINE_OFF = AttachmentRegistry.create(JaymosPowers.id("web_line_off"),
		builder -> builder.syncWith(WebLine.STREAM_CODEC, AttachmentSyncPredicate.all()));
	/** How much line each hand's swing web has out (blocks), for everyone to draw it hanging (see WebRopeSim). */
	public static final AttachmentType<Float> ROPE = AttachmentRegistry.create(JaymosPowers.id("web_rope"),
		builder -> builder.syncWith(net.minecraft.network.codec.ByteBufCodecs.FLOAT, AttachmentSyncPredicate.all()));
	public static final AttachmentType<Float> ROPE_OFF = AttachmentRegistry.create(JaymosPowers.id("web_rope_off"),
		builder -> builder.syncWith(net.minecraft.network.codec.ByteBufCodecs.FLOAT, AttachmentSyncPredicate.all()));
	/** The corners each hand's swing web is bent round, anchor end first ({@link WebBends}), for everyone to draw. */
	public static final AttachmentType<java.util.List<Vec3>> BENDS = AttachmentRegistry.create(JaymosPowers.id("web_bends"),
		builder -> builder.syncWith(Vec3.STREAM_CODEC.apply(net.minecraft.network.codec.ByteBufCodecs.list(WebBends.MAX)), AttachmentSyncPredicate.all()));
	public static final AttachmentType<java.util.List<Vec3>> BENDS_OFF = AttachmentRegistry.create(JaymosPowers.id("web_bends_off"),
		builder -> builder.syncWith(Vec3.STREAM_CODEC.apply(net.minecraft.network.codec.ByteBufCodecs.list(WebBends.MAX)), AttachmentSyncPredicate.all()));
	/** A whole-body move under way (a Spider-Sense dodge, a ragdoll), for everyone to draw. */
	public static final AttachmentType<WebPose> POSE = AttachmentRegistry.create(JaymosPowers.id("web_pose"),
		builder -> builder.syncWith(WebPose.STREAM_CODEC, AttachmentSyncPredicate.all()));
	/**
	 * Yank: a tap of B pulls the creature in (flung to land in front of you) and lets go. Held past
	 * {@code YANK_TAP_TICKS}, the web stays on it like a lead (and is tied off to the block you aim at when you let go).
	 * For the first {@code TETHER_SETTLE_TICKS} the pull is still bringing it in, so the line can't snap from distance.
	 */
	public static final int YANK_TAP_TICKS = 6, TETHER_SETTLE_TICKS = 20;
	/** Cooldown end times, for the owner's HUD. */
	public static final AttachmentType<WebCooldowns> COOLDOWNS = AttachmentRegistry.create(JaymosPowers.id("web_cooldowns"),
		builder -> builder.syncWith(WebCooldowns.STREAM_CODEC, AttachmentSyncPredicate.targetOnly()));
	/** Server-only bookkeeping (not saved, not synced). */
	private static final AttachmentType<State> STATE = AttachmentRegistry.create(JaymosPowers.id("web_state"));

	public static Item WEB_BALL_ITEM;
	/** The suit's V: a black symbiote mass instead of a web ball. */
	public static Item SYMBIOTE_MASS_ITEM;
	/** The symbiote's black webs (left where its shots and traps catch something; temporary, like the cobwebs). */
	public static net.minecraft.world.level.block.Block SYMBIOTE_WEB;
	public static EntityType<WebBall> WEB_BALL;
	/** The symbiote's goo, found at the heart of a meteor crater. */
	public static net.minecraft.world.level.block.Block GOO;
	/** The red symbiote's goo ("Red Ooze"), at the heart of the rarer red craters. */
	public static net.minecraft.world.level.block.Block RED_GOO;

	private static final class State {
		/** Which hands have a swing web stuck ({@link WebNet#MAIN}, {@link WebNet#OFF}). */
		final boolean[] swinging = new boolean[2];
		/** The creature, player or corpse each hand's swing web is stuck to (-1: a block), and the line's length then. */
		final int[] swingEntity = {-1, -1};
		final double[] swingLength = new double[2];
		/** Ticks left of a zip / yank-to pull the client is doing. */
		int pullTicks;
		/** No fall damage until landing. */
		boolean grace;
		int graceTicks;
		/** Ticks left on a zip/yank line (swing lines last while swinging). */
		int lineTicks;
		/** Ticks the wings have been spread (0 = folded). */
		int wingsTicks;
		/** Ticks left of the wings' Feather Falling (it lingers a moment past folding, for the landing). */
		int featherTicks;
		/** Reeling: whether Sneak was down last tick, the game time of the last Sneak press, and ticks left of a hard yank. */
		boolean reelSneak;
		long reelPressAt = Long.MIN_VALUE / 2;
		int reelYank;
		/** Ticks a player on the Yank line has held it stretched. */
		int tetherStrain;
		/** The suit's charged jump is held: a fall caught in it doesn't count. */
		boolean chargeHold;
		/** A webline's first end, while B is held aimed at a block (null otherwise). */
		@org.jspecify.annotations.Nullable Vec3 weblineFrom;
		/** The webline being strung was started on V (organic web, {@link WebOrganic}), so V's release ends it, not B's. */
		boolean weblineOnV;
		/** Game time a Web Shot charge started, or -1. */
		long shotChargeStart = -1;
		/** Game time the next pellet may go (the anti-spam floor, {@link #PELLET_COOLDOWN}). */
		long pelletReady;
		/** The entity held by the Yank web (-1 for none), and whether it was mid-swing when caught. */
		int tetherId = -1;
		boolean tetherWasSwinging;
		/** Game time the Yank web caught what it holds (a release soon after is a tap: a pull). */
		long tetherSince;
		/** What the Yank web holds weighs this share of what you (and anyone helping) can haul (see {@link WebHeft}). */
		double tetherLoad;
	}

	/** Starts a whole-body move ({@link WebPose}) everyone sees. */
	public static void pose(ServerPlayer player, int kind, int side) {
		player.setAttached(POSE, new WebPose(kind, player.level().getGameTime(), side));
	}

	/** A ragdolled player (the lines snapped under them) has no control for a moment. */
	public static boolean ragdolled(Player player) {
		WebPose pose = player.getAttached(POSE);
		return pose != null && pose.kind() == WebPose.RAGDOLL && player.level().getGameTime() - pose.start() < WebPose.RAGDOLL_TICKS;
	}

	private WebPower() {
	}

	/** Called once from {@link JaymosPowers#onInitialize()}: register the power and everything it needs. */
	public static void init() {
		Powers.register(INSTANCE);
		// (0.17.3) what a gifted villager does with Web
		WebGift.init();

		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, JaymosPowers.id("web_ball"));
		WEB_BALL_ITEM = Registry.register(BuiltInRegistries.ITEM, itemKey, new Item(new Item.Properties().setId(itemKey)));
		ResourceKey<Item> massKey = ResourceKey.create(Registries.ITEM, JaymosPowers.id("web_symbiote_mass"));
		SYMBIOTE_MASS_ITEM = Registry.register(BuiltInRegistries.ITEM, massKey, new Item(new Item.Properties().setId(massKey)));
		ResourceKey<net.minecraft.world.level.block.Block> webKey = ResourceKey.create(Registries.BLOCK, JaymosPowers.id("web_symbiote_web"));
		SYMBIOTE_WEB = Registry.register(BuiltInRegistries.BLOCK, webKey, new net.minecraft.world.level.block.WebBlock(
			net.minecraft.world.level.block.state.BlockBehaviour.Properties.ofFullCopy(net.minecraft.world.level.block.Blocks.COBWEB)
				.mapColor(net.minecraft.world.level.material.MapColor.COLOR_BLACK)
				.noLootTable()
				.setId(webKey)));
		ResourceKey<EntityType<?>> entityKey = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("web_ball"));
		WEB_BALL = Registry.register(BuiltInRegistries.ENTITY_TYPE, entityKey,
			EntityType.Builder.<WebBall>of(WebBall::new, MobCategory.MISC)
				.noLootTable()
				.sized(0.3F, 0.3F)
				.clientTrackingRange(4)
				.updateInterval(10)
				.build(entityKey));

		// the symbiote's goo, and the meteor craters it's found in
		ResourceKey<net.minecraft.world.level.block.Block> gooKey = ResourceKey.create(Registries.BLOCK, JaymosPowers.id("web_symbiote_goo"));
		GOO = Registry.register(BuiltInRegistries.BLOCK, gooKey, new WebSymbioteGooBlock(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()
			.mapColor(net.minecraft.world.level.material.MapColor.COLOR_BLACK)
			.strength(-1.0F, 3600000.0F)
			.noLootTable()
			.noOcclusion()
			.sound(net.minecraft.world.level.block.SoundType.HONEY_BLOCK)
			.pushReaction(net.minecraft.world.level.material.PushReaction.IMMOVEABLE)
			.setId(gooKey)));
		ResourceKey<net.minecraft.world.level.block.Block> redGooKey = ResourceKey.create(Registries.BLOCK, JaymosPowers.id("web_symbiote_red_goo"));
		RED_GOO = Registry.register(BuiltInRegistries.BLOCK, redGooKey, new WebSymbioteGooBlock(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()
			.mapColor(net.minecraft.world.level.material.MapColor.COLOR_RED)
			.strength(-1.0F, 3600000.0F)
			.noLootTable()
			.noOcclusion()
			.sound(net.minecraft.world.level.block.SoundType.HONEY_BLOCK)
			.pushReaction(net.minecraft.world.level.material.PushReaction.IMMOVEABLE)
			.setId(redGooKey), WebSymbioteStrain.RED));
		Registry.register(BuiltInRegistries.FEATURE_TYPE, JaymosPowers.id("web_crater"), WebCraterFeature.CODEC);
		Registry.register(BuiltInRegistries.FEATURE_TYPE, JaymosPowers.id("web_red_crater"), WebRedCraterFeature.CODEC);
		net.fabricmc.fabric.api.biome.v1.BiomeModifications.addFeature(
			net.fabricmc.fabric.api.biome.v1.BiomeSelectors.foundInOverworld()
				.and(net.fabricmc.fabric.api.biome.v1.BiomeSelectors.tag(net.minecraft.tags.BiomeTags.IS_OCEAN).negate())
				.and(net.fabricmc.fabric.api.biome.v1.BiomeSelectors.tag(net.minecraft.tags.BiomeTags.IS_DEEP_OCEAN).negate())
				.and(net.fabricmc.fabric.api.biome.v1.BiomeSelectors.tag(net.minecraft.tags.BiomeTags.IS_RIVER).negate())
				.and(net.fabricmc.fabric.api.biome.v1.BiomeSelectors.tag(net.minecraft.tags.BiomeTags.IS_BEACH).negate()),
			net.minecraft.world.level.levelgen.GenerationStep.Decoration.VEGETAL_DECORATION,
			ResourceKey.create(Registries.PLACED_FEATURE, JaymosPowers.id("web_crater")));
		// the red symbiote's craters: the same sites, far rarer (WebSymbioteStrains.RED_CRATER_RARITY)
		net.fabricmc.fabric.api.biome.v1.BiomeModifications.addFeature(
			net.fabricmc.fabric.api.biome.v1.BiomeSelectors.foundInOverworld()
				.and(net.fabricmc.fabric.api.biome.v1.BiomeSelectors.tag(net.minecraft.tags.BiomeTags.IS_OCEAN).negate())
				.and(net.fabricmc.fabric.api.biome.v1.BiomeSelectors.tag(net.minecraft.tags.BiomeTags.IS_DEEP_OCEAN).negate())
				.and(net.fabricmc.fabric.api.biome.v1.BiomeSelectors.tag(net.minecraft.tags.BiomeTags.IS_RIVER).negate())
				.and(net.fabricmc.fabric.api.biome.v1.BiomeSelectors.tag(net.minecraft.tags.BiomeTags.IS_BEACH).negate()),
			net.minecraft.world.level.levelgen.GenerationStep.Decoration.VEGETAL_DECORATION,
			ResourceKey.create(Registries.PLACED_FEATURE, JaymosPowers.id("web_red_crater")));

		WebNet.register();
		WebCut.register();
		WebSmash.register();
		WebSeals.register();
		WebShotAim.register();
		WebCatch.register();
		SpiderBite.register();
		WebSymbioteTrace.register();
		WebTricks.register();
		WebAirStrikes.register();
		WebWhip.register();
		WebSlam.register();
		WebBrute.register();
		WebBruteArts.register();
		WebWallRun.register();
		WebParkour.register();
		WebStrain.register();
		WebTraps.register();
		Webbed.register();
		WebHitches.register();
		WebBridges.register();
		WebLineRide.register();
		WebTendrils.register();
		WebSymbioteCollect.register();
		WebSymbioteMind.register();
		WebSymbioteMemory.register();
		WebSymbioteBody.register();
		WebSymbioteArm.register();
		WebSymbioteChests.register();
		WebSymbioteMolt.register();
		WebSymbioteStride.register();
		WebSymbioteBloom.register();
		WebStamina.register();
		WebSymbioteSettings.register();
		WebSymbioteWords.register();
		WebArmSwap.register();
		WebSymbioteLife.register();
		WebStrength.register();
		WebDown.register();
		WebShooters.register();
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			WebTendrils.releaseAll(handler.player, false);
			WebTendrils.forget(handler.player);
			com.jaymospowers.core.CutStorm.lost(handler.player);
			WebWhip.forget(handler.player);
			WebSlam.forget(handler.player);
			WebSmash.forget(handler.player);
			WebCatch.forget(handler.player);
			WebBrute.forget(handler.player);
			WebSymbioteCollect.forget(handler.player);
			WebRedToy.forget(handler.player);
			WebSymbioteWings.forget(handler.player);
			WebSymbioteJar.forget(handler.player);
			WebSymbioteHunger.forget(handler.player);
			WebSymbioteSteed.forget(handler.player);
			SWUNG.remove(handler.player.getUUID());
		});
		WebSymbiote.register();
		WebSymbioteInfection.register();
		WebSymbioteMend.register();
		WebCracks.register();
		WebMorph.register();
		WebSymbioteBlob.init();
		WebBehemoth.register();
		WebInhabit.register();
		WebSymbioteVault.register();
		WebHive.register();
		ReefWorld.register();
		WebRedHunt.register();
		WebAscension.register();
		WebDarkSense.register();
		WebShield.register();
		WebBlossom.register();
		WebOrganic.register();
		WebWheel.register();
		WebAttacks.register();
		WebDebugCommand.register();
		ServerPlayNetworking.registerGlobalReceiver(WebNet.Swing.TYPE, (payload, ctx) -> INSTANCE.onSwing(ctx.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(WebNet.Rope.TYPE, (payload, ctx) -> {
			State state = ctx.player().getAttached(STATE);
			int hand = payload.hand();
			if (state != null && (hand == WebNet.MAIN || hand == WebNet.OFF) && state.swinging[hand] && Float.isFinite(payload.length())) {
				ctx.player().setAttached(rope(hand), Mth.clamp(payload.length(), 0.0F, 128.0F));
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(WebNet.Bends.TYPE, (payload, ctx) -> {
			State state = ctx.player().getAttached(STATE);
			int hand = payload.hand();
			WebLine line = hand == WebNet.MAIN || hand == WebNet.OFF ? ctx.player().getAttached(line(hand)) : null;
			if (state == null || line == null || line.kind() != WebLine.SWING || !state.swinging[hand] || !WebBends.sane(payload.points(), line.anchor(), 128.0)) {
				return;
			}
			if (payload.points().isEmpty()) {
				ctx.player().removeAttached(bends(hand));
			} else {
				ctx.player().setAttached(bends(hand), java.util.List.copyOf(payload.points()));
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(WebNet.Fists.TYPE, (payload, ctx) -> {
			if (Powers.has(ctx.player(), INSTANCE) && ctx.player().isAlive() && !ctx.player().isSpectator() && !Powers.silenced(ctx.player())) {
				WebStrength.fists(ctx.player());
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(WebNet.Wings.TYPE, (payload, ctx) -> INSTANCE.onWings(ctx.player(), payload.open()));
		WebHanging.register();
		WebMuzzle.register();
		WebPerch.register();
		WebFear.register();
		WebGrudges.register();
		WebSymbioteTalk.register();
		WebMeeting.register();
		WebFury.register();
		WebCarapace.register();
		WebAegis.register();
		WebRupture.register();
		WebOnslaught.register();
		WebSlamReflex.register();
		WebGoo.register();
		ServerPlayNetworking.registerGlobalReceiver(WebNet.WingsBrake.TYPE, (payload, ctx) -> INSTANCE.onWingsBrake(ctx.player(), payload.on()));
		ServerPlayNetworking.registerGlobalReceiver(WebNet.ChargeHold.TYPE, (payload, ctx) -> {
			if (Powers.has(ctx.player(), INSTANCE)) {
				state(ctx.player()).chargeHold = payload.held() && (WebSymbiote.leapBody(ctx.player()) || WebSymbiote.driving(ctx.player()));

			}
		});
		// a held player who hits anything breaks free (a mob's attacks don't: see WebLead)
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			Entity attacker = source.getEntity();
			if (attacker == null || !WebLead.fightsFree(attacker) || !(entity.level() instanceof ServerLevel level)) {
				return;
			}
			for (ServerPlayer caster : level.players()) {
				State state = caster.getAttached(STATE);
				if (state != null && state.tetherId == attacker.getId()) {
					snapTether(caster, state, null, true);
				}
			}
		});
		WebLead.register();
		// (0.21.23, Rivals patch 9) takedowns, wall pins, strung up from a perch
		WebTakedowns.register();
		WebGlideKick.register();
	}

	@Override
	public Identifier id() {
		return ID;
	}

	/**
	 * Swinging, the second web, Yank, and the charged web blast last. Before the first (level 0) there are only webbed
	 * fists (X) and web wings (hold Jump falling), which never lock; from level 1 B strings weblines (see
	 * {@link #usableEarly}), and Yank builds on that at its level (B aimed at a block still strings a webline), so
	 * nothing learned is ever taken away.
	 */
	@Override
	public PowerKey[] unlockOrder() {
		return new PowerKey[] {PowerKey.ABILITY_1, PowerKey.ABILITY_2, PowerKey.ABILITY_4, PowerKey.ABILITY_3};
	}

	@Override
	public int color() {
		return 0xE0303A;
	}

	@Override
	public ItemStack icon() {
		return new ItemStack(Items.COBWEB);
	}

	// ---- lifecycle ------------------------------------------------------------------------------------------------

	@Override
	public void onGained(ServerPlayer player) {
		ensurePassive(player);
		WebStrength.physique(player);
		// corrupted Web comes from all symbiote strains except Anti (WHITE)
		if (WebSymbiote.isBonded(player) && WebSymbioteStrains.of(player) != WebSymbioteStrain.WHITE) {
			com.jaymospowers.core.Fate.corrupt(player);
		}
	}

	@Override
	public void flourish(ServerPlayer player, int tier) {
		hasten(player, FLOURISH_HASTE * tier);
	}

	/** Brings Zip and Yank cooldowns (those still cooling down) {@code ticks} nearer ready: the Flourish meter's payout. */
	public static void hasten(ServerPlayer player, int ticks) {
		WebCooldowns cd = cooldowns(player);
		long now = player.level().getGameTime();
		if (cd.zip() <= now && cd.yank() <= now) {
			return;
		}
		player.setAttached(COOLDOWNS, new WebCooldowns(
			cd.zip() <= now ? cd.zip() : Math.max(now, cd.zip() - ticks),
			cd.shot(),
			cd.yank() <= now ? cd.yank() : Math.max(now, cd.yank() - ticks)));
	}

	/** (0.15.31) Downed: what was running ends. */
	@Override
	public void onDowned(ServerPlayer player) {
		WebBruteArts.forget(player);
		com.jaymospowers.core.CutStorm.lost(player);
		// the lines and ropes are let go, the wings fold, whatever the tendrils hold is dropped (the symbiote acts on its own)
		player.removeAttached(LINE);
		player.removeAttached(ROPE);
		player.removeAttached(TETHER);
		player.removeAttached(WINGS);
		WebTendrils.releaseAll(player, false);
		WebAttacks.forget(player);
	}

	@Override
	public void onLost(ServerPlayer player) {
		WebBruteArts.forget(player);
		com.jaymospowers.core.CutStorm.lost(player);
		AttributeInstance gravity = player.getAttribute(Attributes.GRAVITY);
		if (gravity != null) {
			gravity.removeModifier(FLOAT_ID);
		}
		AttributeInstance safeFall = player.getAttribute(Attributes.SAFE_FALL_DISTANCE);
		if (safeFall != null) {
			safeFall.removeModifier(SAFE_FALL_ID);
		}
		feather(player, false);
		WebStrength.onLost(player);
		player.removeAttached(STATE);
		player.removeAttached(LINE);
		player.removeAttached(LINE_OFF);
		player.removeAttached(ROPE);
		player.removeAttached(ROPE_OFF);
		player.removeAttached(BENDS);
		player.removeAttached(BENDS_OFF);
		player.removeAttached(WINGS);
		player.removeAttached(TETHER);
		player.removeAttached(COOLDOWNS);
		player.removeAttached(POSE);
		WebTendrils.releaseAll(player, false);
		WebSymbiote.onLost(player);
		WebAscension.onLost(player);
		WebSkim.forget(player);
		WebAirStrikes.forget(player);
		WebBlossom.forget(player);
		WebOrganic.forget(player);
		WebAttacks.forget(player);
	}

	/** Bonded to a symbiote, the badge says so (and something worse once ascended too). */
	@Override
	public String statusSuffix(Player player) {
		if (!WebSymbiote.isBonded(player)) {
			return null;
		}
		return com.jaymospowers.core.Fate.isAscended(player) ? ".symbiote_ascended" : ".symbiote";
	}

	@Override
	public boolean slotUnlocked(Player player, String slot) {
		return !"mode".equals(slot) || com.jaymospowers.core.Mastery.isUnlocked(player, PowerKey.ABILITY_2);
	}

	/** The Power Mode key (Z) is Web Zip; it unlocks with the second web (G). */
	@Override
	public void onMode(ServerPlayer player, boolean down) {
		if (!down) {
			return;
		}
		if (!com.jaymospowers.core.Mastery.isUnlocked(player, PowerKey.ABILITY_2)) {
			player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("message.jaymospowers.locked")
				.withStyle(net.minecraft.ChatFormatting.GRAY));
			return;
		}
		zip(player);
	}

	/**
	 * The ascended ability (C): Web Strike. (0.17.150) With a symbiote, C answers before that: it feeds the meat in your
	 * hands or Consumes what you hold ({@link WebSymbioteBody#onUltimate}); the ascended strike is what's left.
	 */
	@Override
	public void onUltimate(ServerPlayer player, boolean down) {
		// (its last cut comes before meat in the hand; bringing it out comes after)
		if (player.hasAttached(com.jaymospowers.core.CutStorm.STORM) && WebRedHarvest.key(player, down)
			|| WebSymbioteBody.onUltimate(player, down) || WebRedHarvest.key(player, down)) {
			return;
		}
		if (down && mastered(player) && !player.isShiftKeyDown() && player.getLastClientInput().backward()) {
			// Back + Jump + C: Web Storm, the dome that draws them in; Back + C with a foe locked on: the Hunting Dive.
			// Each takes the key only when it starts; otherwise C does what it always did
			if (player.getLastClientInput().jump() && WebStorm.use(player) || WebHunt.begin(player)) {
				return;
			}
		}
		if (down && player.isShiftKeyDown() && mastered(player)) {
			// Sneak + C: Web Blossom, as it always was
			WebBlossom.use(player);
			return;
		}
		if (com.jaymospowers.core.Fate.isAscended(player) && (!down || WebAscension.strikeReady(player))) {
			WebAscension.ultimate(player, down);
			return;
		}
		// C on a creature: zip feet-first into a staggering kick, staying airborne for a jump cancel
		if (down && com.jaymospowers.core.Mastery.isUnlocked(player, PowerKey.ABILITY_2)) {
			long now = player.level().getGameTime();
			WebCooldowns cooldowns = cooldowns(player);
			if (now >= cooldowns.zip() && !WebShooters.blocked(player, WebNet.MAIN) && WebZipStrike.start(player, true)) {
				player.setAttached(COOLDOWNS, new WebCooldowns(now + WebSymbiote.zipCooldown(player), cooldowns.shot(), cooldowns.yank()));
				thwip(player);
			}
		}
	}

	/** C answers once Zip (ABILITY_2) is unlocked for entity zip-kick, for symbiote feeding, when mastered, or ascended. */
	@Override
	public boolean ultimateAnswers(Player player) {
		return Power.super.ultimateAnswers(player) || WebSymbiote.isBonded(player) || mastered(player)
			|| com.jaymospowers.core.Mastery.isUnlocked(player, PowerKey.ABILITY_2);
	}

	private static boolean swinging(State state) {
		return state.swinging[WebNet.MAIN] || state.swinging[WebNet.OFF];
	}

	/** (Power trials) How far each slinger has come on their webs since they last touched the ground. */
	private static final java.util.Map<java.util.UUID, Double> SWUNG = new java.util.HashMap<>();

	/** Counts a swing's run of ground covered, and the time spent hanging, for the trials. */
	private static void swingTrial(ServerPlayer player, @org.jspecify.annotations.Nullable State state) {
		if (player.tickCount % 20 == 0 && WebHanging.hanging(player)) {
			com.jaymospowers.core.trials.PowerTrials.count(player, "web.hang", 1);
		}
		if (player.onGround() || player.isInWater() || player.isPassenger() || !player.isAlive()) {
			SWUNG.remove(player.getUUID());
		} else if (state != null && swinging(state)) {
			double far = SWUNG.merge(player.getUUID(), player.getKnownMovement().horizontalDistance(), Double::sum);
			if (player.tickCount % 10 == 0) {
				com.jaymospowers.core.trials.PowerTrials.reach(player, "web.swing_far", (int)far);
				com.jaymospowers.core.trials.PowerTrials.reach(player, "web.swing_marathon", (int)far);
			}
		}
	}

	/** The synced line for a hand's web. */
	public static AttachmentType<WebLine> line(int hand) {
		return hand == WebNet.OFF ? LINE_OFF : LINE;
	}

	/** The corners that hand's swing web is bent round (unset while it's straight). */
	public static AttachmentType<java.util.List<Vec3>> bends(int hand) {
		return hand == WebNet.OFF ? BENDS_OFF : BENDS;
	}

	public static AttachmentType<Float> rope(int hand) {
		return hand == WebNet.OFF ? ROPE_OFF : ROPE;
	}

	/** The off-hand web needs a free hand to shoot from. */
	public static boolean offHandFree(Player player) {
		return player.getOffhandItem().isEmpty();
	}

	private static void ensurePassive(ServerPlayer player) {
		AttributeInstance gravity = player.getAttribute(Attributes.GRAVITY);
		if (gravity != null && !gravity.hasModifier(FLOAT_ID)) {
			gravity.addTransientModifier(new AttributeModifier(FLOAT_ID, FLOAT_GRAVITY, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
		AttributeInstance safeFall = player.getAttribute(Attributes.SAFE_FALL_DISTANCE);
		// (there used to be a safe-fall bonus; fall damage now always applies, so clear it off anyone who has it)
		if (safeFall != null && safeFall.hasModifier(SAFE_FALL_ID)) {
			safeFall.removeModifier(SAFE_FALL_ID);
		}
	}

	private static void feather(ServerPlayer player, boolean on) {
		AttributeInstance fall = player.getAttribute(Attributes.FALL_DAMAGE_MULTIPLIER);
		if (fall == null) {
			return;
		}
		if (on) {
			fall.addOrUpdateTransientModifier(new AttributeModifier(FEATHER_ID, -WINGS_FEATHER_FALLING, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		} else {
			fall.removeModifier(FEATHER_ID);
		}
	}

	private static State state(ServerPlayer player) {
		State state = player.getAttached(STATE);
		if (state == null) {
			state = new State();
			player.setAttached(STATE, state);
		}
		return state;
	}

	private static boolean inGrace(ServerPlayer player) {
		State state = player.getAttached(STATE);
		return state != null && (state.grace || swinging(state) || state.pullTicks > 0);
	}

	@Override
	public boolean allowsFloating(ServerPlayer player) {
		return inGrace(player) || WebSymbiote.allowsFloating(player) || WebParkour.clinging(player) || WebSkim.skimming(player) || WebLineRide.riding(player);
	}

	@Override
	public boolean skipsMovementCheck(ServerPlayer player) {
		return inGrace(player) || WebSkim.skimming(player) || WebAirStrikes.diving(player) || WebAttacks.moving(player) || WebSymbioteWings.out(player) || WebLineRide.riding(player);
	}

	@Override
	public void tick(ServerPlayer player) {
		if (player.tickCount % 20 == 0) {
			ensurePassive(player);
			WebStrength.physique(player);
		}
		com.jaymospowers.core.CutStorm.tick(player, WebRedHarvest.MOVE);
		State state = player.getAttached(STATE);
		swingTrial(player, state);
		WebSymbiote.tick(player);
		WebTendrils.tick(player);
		SuitFinishers.tick(player);
		WebImpacts.tick(player);
		WebWhip.tick(player);
		WebBlossom.tick(player);
		WebOrganic.tick(player);
		WebCatch.tick(player);
		WebAttacks.tick(player);
		WebSlam.tick(player);
		WebBrute.tick(player);
		WebMorph.tick(player);
		WebAscension.tick(player, state != null && swinging(state));
		boolean swingingNow = state != null && swinging(state);
		WebAirStrikes.tick(player, swingingNow);
		WebStunts.tick(player, swingingNow);
		WebSkim.tick(player);
		WebPose pose = player.getAttached(POSE);
		if (pose != null && player.level().getGameTime() - pose.start() - 0L >= pose.ticks()) {
			player.removeAttached(POSE);
		}
		if (state == null) {
			return;
		}
		if (!player.isAlive() || player.isSpectator()) {
			if (state.featherTicks > 0) {
				feather(player, false);
			}
			player.removeAttached(STATE);
			player.removeAttached(LINE);
			player.removeAttached(LINE_OFF);
			player.removeAttached(ROPE);
			player.removeAttached(ROPE_OFF);
		player.removeAttached(BENDS);
		player.removeAttached(BENDS_OFF);
			player.removeAttached(WINGS);
			player.removeAttached(WINGS_BRAKE);
			player.removeAttached(TETHER);
			return;
		}
		if (state.tetherId >= 0) {
			tickTether(player, state);
		}
		// everyone sees the suit coil for a charged leap while it's held on the ground (suit or Living Armor)
		boolean coiling = state.chargeHold && player.onGround();
		if (coiling && player.getAttached(CHARGING) == null) {
			player.setAttached(CHARGING, true);
		} else if (!coiling && player.getAttached(CHARGING) != null) {
			player.removeAttached(CHARGING);
		}
		if (state.chargeHold && !WebSymbiote.bulked(player)) {
			// the thin suit braces for the landing
			player.resetFallDistance();
			if (player.tickCount % 3 == 0) {
				player.level().sendParticles(WebSymbiote.dust(1.0F), player.getX(), player.getY() + 0.2, player.getZ(), 2, 0.3, 0.05, 0.3, 0.0);
			}
		}
		if (state.wingsTicks > 0 && (player.isInWater() || player.onGround() && ++state.wingsTicks > 3)) {
			state.wingsTicks = 0;
			player.removeAttached(WINGS);
			player.removeAttached(WINGS_BRAKE);
		}
		// a landing out of a wing glide doesn't hurt
		if (player.getAttached(WINGS) != null) {
			if (state.featherTicks == 0) {
				feather(player, true);
			}
			state.featherTicks = WINGS_FEATHER_LINGER;
		} else if (state.featherTicks > 0 && --state.featherTicks == 0) {
			feather(player, false);
		}
		if (state.pullTicks > 0) {
			state.pullTicks--;
		}
		if (state.lineTicks > 0 && --state.lineTicks == 0 && !state.swinging[WebNet.MAIN]) {
			player.removeAttached(LINE);
		}
		tickLines(player, state);
	}

	/**
	 * The swing lines held, every tick: what breaks them (burnt through, stretched past what they hold, the block gone), bracing on
	 * Jump, and the grace that keeps the movement check off till you land. A web slinger's, and (Andy, 2026-12-24) any symbiote
	 * host's swinging on the tendrils ({@link #hostTick}).
	 */
	private static void tickLines(ServerPlayer player, State state) {
		tickReelTaps(player, state);
		for (int hand = WebNet.MAIN; hand <= WebNet.OFF; hand++) {
			if (!state.swinging[hand]) {
				continue;
			}
			boolean broken = false;
			// (0.19.70) how it broke, for the spent line it leaves (a plain let-go leaves none)
			WebLine was = player.getAttached(line(hand));
			Vec3 burnt = player.tickCount % WebHeft.BURN_EVERY == 0 ? burnsThrough(player, hand) : null;
			if (burnt != null) {
				broken = true;
				if (WebSymbiote.suitShown(player)) {
					// (0.19.71) a symbiote's cord is alive: it doesn't burn, it recoils into you
					WebHeft.recoilFx(player.level(), burnt);
				} else {
					WebHeft.burnFx(player.level(), burnt);
					if (was != null) {
						WebNet.snap(player, hand, lineAnchor(player, was), burnt, WebNet.SNAPPED);
					}
				}
			} else if (state.swingEntity[hand] >= 0) {
				Entity on = player.level().getEntity(state.swingEntity[hand]);
				broken = !tickEntityWeb(player, state, hand);
				if (broken && was != null && on != null && on.isAlive() && !on.isRemoved()) {
					// stretched past what it holds: it parts somewhere along the middle
					Vec3 from = player.position().add(0.0, player.getBbHeight() * 0.7, 0.0), to = on.getBoundingBox().getCenter();
					WebNet.snap(player, hand, to, from.lerp(to, 0.35 + player.getRandom().nextDouble() * 0.3), WebNet.SNAPPED);
				}
			} else if (player.tickCount % 10 == 0) {
				// the block it was stuck to is gone
				broken = was == null || !WebAnchors.nearSolid(player.level(), was.anchor());
				if (broken && was != null) {
					WebNet.snap(player, hand, was.anchor(), was.anchor(), WebNet.FREED);
				}
			}
			if (broken || hand == WebNet.OFF && !offHandFree(player)) {
				dropSwing(player, state, hand);
				ServerPlayNetworking.send(player, new WebNet.SwingReject(hand));
			}
		}
		if (swinging(state) && player.getLastClientInput().jump()) {
			// holding Jump on a web braces you: no fall damage while you do
			player.resetFallDistance();
		}
		if (state.grace || swinging(state) || state.pullTicks > 0) {
			// fall damage always applies (bar Jump held on a web, above); only a wing glide (slower than 0.5 b/t down) isn't a fall, as with an elytra
			if (player.getAttached(WINGS) != null && player.getY() - player.yo > -0.5) {
				player.fallDistance = Math.min(player.fallDistance, 1.0);
			}
			state.graceTicks++;
			boolean landed = player.onGround() || player.isInWater() || player.isInLava() || player.getAbilities().flying
				|| player.isPassenger() || player.onClimbable();
			if (!swinging(state) && state.pullTicks == 0 && (landed && state.graceTicks > 3 || state.graceTicks > GRACE_MAX_TICKS)) {
				state.grace = false;
			}
		}
	}

	/**
	 * Each tick for a symbiote host who isn't a web slinger (from {@code WebSymbioteInfection}): the lines they swing on with the
	 * tendrils (Andy, 2026-12-24: "they can still use the tendrils for webswinging and combat despite not having web, like all hosts
	 * should"). The tendrils drawn in, or the symbiote gone, and they let go.
	 */
	static void hostTick(ServerPlayer player) {
		// the tendrils' suit moves pose them too (WebGrind, WebTempest, WebLunge): the pose ends when its time is up, as a slinger's
		WebPose pose = player.getAttached(POSE);
		if (pose != null && player.level().getGameTime() - pose.start() - 0L >= pose.ticks()) {
			player.removeAttached(POSE);
		}
		State state = player.getAttached(STATE);
		if (state == null) {
			return;
		}
		if (!player.isAlive() || player.isSpectator()) {
			player.removeAttached(STATE);
			player.removeAttached(LINE);
			player.removeAttached(LINE_OFF);
			player.removeAttached(ROPE);
			player.removeAttached(ROPE_OFF);
		player.removeAttached(BENDS);
		player.removeAttached(BENDS_OFF);
			return;
		}
		if (!hostSwings(player)) {
			for (int hand = WebNet.MAIN; hand <= WebNet.OFF; hand++) {
				if (state.swinging[hand]) {
					dropSwing(player, state, hand);
					ServerPlayNetworking.send(player, new WebNet.SwingReject(hand));
				}
			}
		}
		if (state.lineTicks > 0 && --state.lineTicks == 0 && !state.swinging[WebNet.MAIN]) {
			player.removeAttached(LINE);
		}
		tickLines(player, state);
	}

	/** Whether {@code player}, no web slinger, may swing: a symbiote host with the tendrils out. */
	static boolean hostSwings(Player player) {
		return !Powers.has(player, INSTANCE) && WebSymbiote.isBonded(player) && WebSymbiote.tendrilKeys(player);
	}

	/**
	 * Server: a symbiote host (no web slinger) swinging on the tendrils or just off them, or hauled along by a tendril move (Grind's
	 * drag, the feeding lunge): the movement check leaves them be.
	 */
	public static boolean hostMoving(ServerPlayer player) {
		return !Powers.has(player, INSTANCE) && (inGrace(player) || WebGrind.dragging(player) || WebLunge.flying(player));
	}

	// ---- swing (reported by the client) -----------------------------------------------------------------------------

	private void onSwing(ServerPlayer player, WebNet.Swing payload) {
		int hand = payload.hand();
		if (hand != WebNet.MAIN && hand != WebNet.OFF) {
			return;
		}
		// (Andy, 2026-12-24) a symbiote host who isn't a web slinger swings too, on the tendrils
		boolean host = !Powers.has(player, this) && hostSwings(player);
		if (!Powers.has(player, this) && !host || !player.isAlive() || player.isSpectator()) {
			if (payload.attach()) {
				ServerPlayNetworking.send(player, new WebNet.SwingReject(hand));
			}
			if (!payload.attach() && player.getAttached(STATE) != null) {
				// a let-go from a host whose tendrils just went in: that line goes too
				State was = player.getAttached(STATE);
				if (was.swinging[hand]) {
					dropSwing(player, was, hand);
				}
			}
			return;
		}
		State state = state(player);
		if (!payload.attach()) {
			if (state.swinging[hand]) {
				dropSwing(player, state, hand);
			} else if (hand == WebNet.MAIN && state.pullTicks > 0) {
				// a Zip let go of early (the tug): the line goes now, not when the pull would have run out. The flight it sends
				// you on starts here, so being on the ground at this moment doesn't count as having landed from it
				state.pullTicks = 0;
				state.graceTicks = 0;
				state.lineTicks = 1;
			}
			return;
		}
		Vec3 anchor = payload.anchor();
		Entity stuckTo = null;
		if (payload.entityId() >= 0) {
			// stuck to a creature, a player or a corpse: it must be one, in reach and in sight
			stuckTo = player.level().getEntity(payload.entityId());
			if (!WebAnchors.webbable(player, stuckTo)
				|| stuckTo.distanceTo(player) > WebAnchors.ENTITY_RANGE * WebSymbiote.reachScale(player) + 4.0 || !player.hasLineOfSight(stuckTo)
				|| hand == WebNet.OFF && !offHandFree(player)) {
				ServerPlayNetworking.send(player, new WebNet.SwingReject(hand));
				return;
			}
			anchor = stuckTo.getBoundingBox().getCenter();
		} else if (!WebAnchors.valid(player, anchor, WebAnchors.SWING_RANGE * WebSymbiote.reachScale(player) * WebShooters.serverRangeScale(player) + 4.0)
			|| hand == WebNet.OFF && !offHandFree(player)) {
			ServerPlayNetworking.send(player, new WebNet.SwingReject(hand));
			return;
		}
		if (WebShooters.blocked(player, hand)) {
			// shooters required, and this wrist is dry
			WebShooters.fire(player, hand, true);
			ServerPlayNetworking.send(player, new WebNet.SwingReject(hand));
			return;
		}
		state.swingEntity[hand] = stuckTo == null ? -1 : stuckTo.getId();
		state.swingLength[hand] = stuckTo == null ? 0.0 : Math.max(2.0, stuckTo.distanceTo(player));
		// a swing web going out lets go of a whip
		WebWhip.cancel(player);
		state.swinging[hand] = true;
		state.grace = true;
		state.graceTicks = 0;
		state.pullTicks = 0;
		if (hand == WebNet.MAIN) {
			state.lineTicks = 0;
		}
		player.removeAttached(bends(hand));
		player.setAttached(line(hand), new WebLine(WebLine.SWING, anchor, stuckTo == null ? -1 : stuckTo.getId()));
		player.setAttached(rope(hand), (float)anchor.distanceTo(player.position().add(0.0, 1.2, 0.0)));
		ServerLevel level = player.level();
		if (stuckTo != null) {
			level.playSound(null, stuckTo.getX(), stuckTo.getY(), stuckTo.getZ(), SoundEvents.SLIME_SQUISH_SMALL, SoundSource.PLAYERS, 0.8F, 1.2F);
		}
		// the swinger hears their own thwip client-side; this is for everyone else (and from a shooter, its fluid is used; a host's
		// tendril takes nothing from one)
		if (!host) {
			WebShooters.fire(player, hand, true);
		}
		level.playSound(player, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.FISHING_BOBBER_THROW, SoundSource.PLAYERS, 0.8F, 1.8F);
		level.sendParticles(ParticleTypes.ITEM_COBWEB, anchor.x, anchor.y, anchor.z, 5, 0.15, 0.15, 0.15, 0.01);
	}

	private void onWings(ServerPlayer player, boolean open) {
		if (!Powers.has(player, this) || !player.isAlive() || player.isSpectator()) {
			return;
		}
		if (open && !com.jaymospowers.core.wounds.LimbUse.usable(player, com.jaymospowers.core.wounds.LimbUse.BOTH_ARMS)) {
			// (0.15.136) spread between the arms: not with one gone
			return;
		}
		if (open && com.jaymospowers.core.ArmsFull.both(player)) {
			// nor with both arms full of what you lift
			return;
		}
		State state = state(player);
		if (open) {
			state.wingsTicks = 1;
			state.grace = true;
			state.graceTicks = 0;
			player.setAttached(WINGS, true);
			// the starter (with webbed fists): spreading them is practice
			com.jaymospowers.core.Mastery.used(player);
			ServerLevel level = player.level();
			level.playSound(player, player.getX(), player.getY(), player.getZ(), SoundEvents.PHANTOM_FLAP, SoundSource.PLAYERS, 0.7F, 1.4F);
			level.sendParticles(ParticleTypes.ITEM_COBWEB, player.getX(), player.getY() + 1.2, player.getZ(), 10, 0.6, 0.2, 0.6, 0.02);
		} else {
			state.wingsTicks = 0;
			player.removeAttached(WINGS);
			player.removeAttached(WINGS_BRAKE);
		}
	}

	private void onWingsBrake(ServerPlayer player, boolean on) {
		if (!on || player.getAttached(WINGS) == null) {
			player.removeAttached(WINGS_BRAKE);
			return;
		}
		if (player.getAttached(WINGS_BRAKE) == null) {
			player.setAttached(WINGS_BRAKE, true);
			player.level().playSound(player, player.getX(), player.getY(), player.getZ(), SoundEvents.PHANTOM_FLAP, SoundSource.PLAYERS, 0.6F, 0.9F);
		}
	}

	/** Where a line is stuck now (on a creature: its middle). */
	private static Vec3 lineAnchor(ServerPlayer player, WebLine line) {
		Entity on = line.entityId() >= 0 ? player.level().getEntity(line.entityId()) : null;
		return on != null ? on.getBoundingBox().getCenter() : line.anchor();
	}

	/** Someone punched one of this player's lines (the one ending near {@code end}) at {@code at}: it breaks there. */
	static boolean cutLine(ServerPlayer player, Vec3 end, Vec3 at) {
		State state = player.getAttached(STATE);
		for (int hand = WebNet.MAIN; hand <= WebNet.OFF; hand++) {
			WebLine line = player.getAttached(line(hand));
			if (line == null) {
				continue;
			}
			Vec3 anchor = line.entityId() >= 0 && player.level().getEntity(line.entityId()) != null
				? player.level().getEntity(line.entityId()).getBoundingBox().getCenter() : line.anchor();
			// (a web bent round a corner may be cut on any stretch, so what's hit may end at a corner)
			if (anchor.distanceTo(end) > 2.5 && player.getAttachedOrElse(bends(hand), java.util.List.of()).stream().noneMatch(p -> p.distanceTo(end) <= 2.5)) {
				continue;
			}
			WebNet.snap(player, hand, anchor, at, WebNet.SNAPPED);
			if (state != null && state.swinging[hand]) {
				dropSwing(player, state, hand);
				ServerPlayNetworking.send(player, new WebNet.SwingReject(hand));
			} else {
				player.removeAttached(line(hand));
				if (hand == WebNet.MAIN && state != null) {
					state.lineTicks = 0;
				}
			}
			if (hand == WebNet.MAIN && state != null && state.tetherId >= 0) {
				// (the cut above already told everyone where it broke)
				snapTether(player, state, null, false);
			}
			return true;
		}
		return false;
	}

	/** Both swing lines snap at once (the floor gave way under a slingshot). */
	static void snapLines(ServerPlayer player) {
		State state = player.getAttached(STATE);
		for (int hand = WebNet.MAIN; hand <= WebNet.OFF; hand++) {
			WebLine was = player.getAttached(line(hand));
			if (was != null) {
				// what they were stuck to went: the whole line falls
				WebNet.snap(player, hand, lineAnchor(player, was), lineAnchor(player, was), WebNet.FREED);
			}
			if (state != null && state.swinging[hand]) {
				dropSwing(player, state, hand);
			} else {
				player.removeAttached(line(hand));
			}
			ServerPlayNetworking.send(player, new WebNet.SwingReject(hand));
		}
		if (state != null) {
			state.lineTicks = 0;
		}
	}

	/** A swing line from {@code hand} runs through fire (or is stuck to something burning): it burns through, here (else null). */
	private static @org.jspecify.annotations.Nullable Vec3 burnsThrough(ServerPlayer player, int hand) {
		WebLine line = player.getAttached(line(hand));
		if (line == null) {
			return null;
		}
		Entity stuckTo = line.entityId() >= 0 ? player.level().getEntity(line.entityId()) : null;
		Vec3 to = stuckTo != null ? stuckTo.getBoundingBox().getCenter() : line.anchor();
		Vec3 at = WebHeft.burning(player.level(), player.position().add(0.0, player.getBbHeight() * 0.7, 0.0), to, stuckTo);
		return at;
	}

	/** Adds to {@code player}'s velocity (their motion is theirs to simulate, so it goes to their client). */
	static void shove(ServerPlayer player, Vec3 add) {
		ServerPlayNetworking.send(player, new WebNet.Shove(add));
	}

	/**
	 * A swing web stuck to a creature, a player or a corpse holds both ends: you swing from it, and if you pull it
	 * taut past the length it had when it stuck, it's dragged after you (gently for a player, not at all for anything
	 * too big or heavy to move). False when it's gone, dead or out of reach: the web lets go.
	 */
	private static boolean tickEntityWeb(ServerPlayer player, State state, int hand) {
		Entity target = player.level().getEntity(state.swingEntity[hand]);
		if (!WebAnchors.webbable(player, target)
			|| target.distanceTo(player) > WebAnchors.ENTITY_RANGE * WebSymbiote.reachScale(player) * ENTITY_WEB_BREAK) {
			return false;
		}
		boolean held = KitchenCompat.heldLimp(target);
		if (!held && reeling(player, state)) {
			// Sneak with both webs on small things: hauled in (once per catch, if both webs share one)
			if (hand == WebNet.MAIN || state.swingEntity[WebNet.MAIN] != state.swingEntity[WebNet.OFF]) {
				reel(player, state, target);
			}
			state.swingLength[hand] = Math.max(REEL_HOLD, Math.min(state.swingLength[hand], target.distanceTo(player)));
			return true;
		}
		double over = target.distanceTo(player) - state.swingLength[hand];
		boolean movable = !held && !KitchenCompat.isHeavy(target) && target.getBbWidth() * target.getBbHeight() <= ENTITY_WEB_MAX_SIZE
			&& !(target instanceof Player other && (other.isCreative() || other.isSpectator()));
		if (over > 0.0 && movable) {
			boolean isPlayer = target instanceof ServerPlayer;
			Vec3 pull = player.getBoundingBox().getCenter().subtract(target.getBoundingBox().getCenter()).normalize()
				.scale(Math.min(over * (isPlayer ? PLAYER_TETHER_SPRING : TETHER_SPRING), isPlayer ? PLAYER_TETHER_MAX_PULL : TETHER_MAX_PULL));
			target.setDeltaMovement(target.getDeltaMovement().add(pull));
			target.resetFallDistance();
			target.needsSync = true;
			target.syncVelocity = true;
		}
		return true;
	}

	/** Both swing webs stuck to things small enough to reel in, and Sneak held. */
	private static boolean reeling(ServerPlayer player, State state) {
		if (!player.getLastClientInput().shift() && state.reelYank == 0) {
			return false;
		}
		for (int hand = WebNet.MAIN; hand <= WebNet.OFF; hand++) {
			if (!state.swinging[hand] || state.swingEntity[hand] < 0 || !WebAnchors.reelable(player.level().getEntity(state.swingEntity[hand]))) {
				return false;
			}
		}
		return true;
	}

	/** Sneak pressed twice quickly with both webs on small things: a hard yank starts. Once a tick, before the webs. */
	private static void tickReelTaps(ServerPlayer player, State state) {
		boolean sneak = player.getLastClientInput().shift();
		long now = player.level().getGameTime();
		if (state.reelYank > 0) {
			state.reelYank--;
		}
		if (sneak && !state.reelSneak) {
			if (now - state.reelPressAt <= REEL_TAP_TICKS && reeling(player, state)) {
				state.reelYank = REEL_YANK_TICKS;
				state.reelPressAt = Long.MIN_VALUE / 2;
				player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.8F, 1.3F);
				player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.PLAYERS, 1.0F, 0.7F);
			} else {
				state.reelPressAt = now;
			}
		}
		state.reelSneak = sneak;
	}

	/** One tick of reeling {@code target} in: toward you, a little up, and held at your feet once it's there. */
	private static void reel(ServerPlayer player, State state, Entity target) {
		boolean yank = state.reelYank > 0;
		Vec3 to = player.position().add(0.0, 0.3, 0.0).subtract(target.position());
		double distance = to.length();
		Vec3 v;
		if (distance <= REEL_HOLD) {
			v = target.getDeltaMovement().scale(0.3);
		} else {
			double lift = yank ? REEL_YANK_LIFT : REEL_LIFT;
			v = to.scale(Math.min(yank ? REEL_YANK_SPEED : REEL_SPEED, distance - REEL_HOLD * 0.5) / distance);
			if (target.onGround() || v.y < lift) {
				v = new Vec3(v.x, Math.max(v.y, lift), v.z);
			}
		}
		target.setDeltaMovement(v);
		target.resetFallDistance();
		target.needsSync = true;
		target.syncVelocity = true;
		if (player.tickCount % 6 == 0 && distance > REEL_HOLD) {
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FISHING_BOBBER_RETRIEVE,
				SoundSource.PLAYERS, 0.6F, 1.1F + player.getRandom().nextFloat() * 0.3F);
		}
	}

	/** The whip (or its pry) takes both swing webs over: no longer swinging on them (their lines become its lines). */
	static void handOverSwings(ServerPlayer player) {
		State state = state(player);
		for (int hand = WebNet.MAIN; hand <= WebNet.OFF; hand++) {
			player.removeAttached(rope(hand));
			player.removeAttached(bends(hand));
			state.swingEntity[hand] = -1;
			state.swinging[hand] = false;
		}
		state.graceTicks = 0;
	}

	private static void dropSwing(ServerPlayer player, State state, int hand) {
		player.removeAttached(rope(hand));
		player.removeAttached(bends(hand));
		state.swingEntity[hand] = -1;
		state.swinging[hand] = false;
		state.graceTicks = 0;
		if (hand == WebNet.OFF || state.lineTicks == 0) {
			player.removeAttached(line(hand));
		}
	}

	// ---- abilities --------------------------------------------------------------------------------------------------

	@Override
	public void onKey(ServerPlayer player, PowerKey key, boolean down) {
		if (key == PowerKey.ABILITY_3) {
			// V charges on the way down and fires on the way up
			if (down) {
				State held = player.getAttached(STATE);
				if (held != null && held.tetherId >= 0) {
					// the Yank web holds something: V sends a shock down it instead
					Entity target = player.level().getEntity(held.tetherId);
					if (target != null) {
						WebStrength.shock(player, target);
					}
					return;
				}
				if (player.isShiftKeyDown()) {
					// Sneak + V is the V wheel's (client side): the move it loads is what V does (WebWheel)
					return;
				}
				WebShooters.refillShot(player);
				int move = WebWheel.current(player);
				if (move == WebWheel.WEBLINE) {
					startWeblineOnV(player);
				} else if (WebWheel.shot(move)) {
					startShot(player, move);
				} else if (move >= 0) {
					WebOrganic.press(player, move);
				}
			} else if (!WebOrganic.release(player)) {
				shoot(player, WebWheel.current(player));
			}
			return;
		}
		if (key == PowerKey.ABILITY_4 && !down) {
			State state = player.getAttached(STATE);
			// a webline being strung: let go aimed at its other end (one started on V ends on V's release)
			if (state != null && state.weblineFrom != null && !state.weblineOnV) {
				finishWebline(player, state);
				return;
			}
			// letting go of Yank lets go of whatever it's holding; aimed at a block, it ties it off there instead
			if (state != null && state.tetherId >= 0) {
				Entity target = player.level().getEntity(state.tetherId);
				boolean tap = player.level().getGameTime() - state.tetherSince < YANK_TAP_TICKS;
				releaseTether(player, state);
				if (tap && target instanceof LivingEntity tapped && WebRisingKick.applies(player, tapped)) {
					// a tap on a foe already wrapped in web: both webs pull it in and the rising drop kick follows
					WebRisingKick.start(player, tapped);
				}
				if (!tap && target != null && target.isAlive()) {
					// (a tap only pulls it in: nothing is kept, or tied off)
					Vec3 eye = player.getEyePosition();
					BlockHitResult hit = WebAnchors.clip(player, eye, eye.add(player.getViewVector(1.0F).scale(HITCH_REACH * WebSymbiote.reachScale(player))));
					if (hit.getType() == HitResult.Type.BLOCK) {
						WebHitches.hitch(player.level(), player, target, hit.getLocation(), hit.getBlockPos(), hit.getDirection());
						thwip(player);
					}
				}
			}
			return;
		}
		if (!down) {
			return;
		}
		if (key == PowerKey.ABILITY_4 && WebHanging.webUp(player)) {
			// hanging head down: B webs up a creature below to the ceiling
			return;
		}
		if (key == PowerKey.ABILITY_4 && !com.jaymospowers.core.Mastery.isUnlocked(player, PowerKey.ABILITY_4)) {
			// (the weblines B strung before Yank are the V wheel's now)
			return;
		}
		switch (key) {
			// G is the off-hand swing web (all client-side); Zip is on the Power Mode key (see onMode)
			case ABILITY_4 -> yank(player);
			default -> {
			}
		}
	}

	/** Mastered (every ability): B has no cooldown at all, and up to five lines can be out (see WebHitches). */
	static boolean mastered(Player player) {
		return com.jaymospowers.core.Mastery.unlocked(player) >= com.jaymospowers.core.Mastery.ALL;
	}

	static int yankCooldown(Player player) {
		return mastered(player) ? 0 : YANK_COOLDOWN;
	}

	/**
	 * (Andy) No starter key: before level 1 a web slinger has only webbed fists (X) and web wings (hold Jump falling),
	 * neither of which ever locks. The key guide's starter line says so.
	 */
	@Override
	public @org.jspecify.annotations.Nullable PowerKey starterKey() {
		return null;
	}

	/**
	 * V strings weblines from level 1, before its own moves unlock (they were B's: B was the starter, and lost them at
	 * level 1; now they're on the V wheel, {@link WebWheel#WEBLINE}, kept when V unlocks).
	 */
	@Override
	public boolean usableEarly(Player player, PowerKey key) {
		return key == PowerKey.ABILITY_3 && com.jaymospowers.core.Mastery.unlocked(player) >= WEBLINE_LEVEL;
	}

	/**
	 * Organic web: no shooter with web to fire and no suit, so the V wheel has only your own web's moves
	 * ({@link WebOrganic}). Both sides.
	 */
	public static boolean organicV(Player player) {
		return !shotLoaded(player);
	}

	/** V down with the webline loaded, aimed at a block: the webline's first end sticks there, and the line pays out from your hand. */
	static void startWebline(ServerPlayer player) {
		long now = player.level().getGameTime();
		if (now < cooldowns(player).yank()) {
			return;
		}
		Vec3 eye = player.getEyePosition();
		BlockHitResult hit = WebAnchors.clip(player, eye, eye.add(player.getViewVector(1.0F).scale(WebBridges.REACH * WebSymbiote.reachScale(player))));
		if (hit.getType() != HitResult.Type.BLOCK) {
			fwip(player);
			return;
		}
		State state = state(player);
		state.weblineFrom = hit.getLocation();
		showLine(player, new WebLine(WebLine.ZIP, hit.getLocation(), -1), 200);
		thwip(player);
	}

	/** V down with the webline loaded ({@link WebWheel#WEBLINE}): a webline's first end, which V's release finishes. */
	static void startWeblineOnV(ServerPlayer player) {
		startWebline(player);
		State state = player.getAttached(STATE);
		if (state != null) {
			state.weblineOnV = state.weblineFrom != null;
		}
	}

	/** V let go: finishes a webline started on V. Returns whether there was one. */
	static boolean finishWeblineOnV(ServerPlayer player) {
		State state = player.getAttached(STATE);
		if (state == null || state.weblineFrom == null || !state.weblineOnV) {
			return false;
		}
		finishWebline(player, state);
		return true;
	}

	/** V's cooldown (Web Shot's, which the organic moves share) runs until {@code until}. */
	static void shotCooldown(ServerPlayer player, long until) {
		WebCooldowns cooldowns = cooldowns(player);
		player.setAttached(COOLDOWNS, new WebCooldowns(cooldowns.zip(), until, cooldowns.yank()));
	}

	/** B (or V) let go: aimed at a second block within reach, the line is pulled taut between the two and becomes walkable. */
	static void finishWebline(ServerPlayer player, State state) {
		Vec3 from = state.weblineFrom;
		state.weblineFrom = null;
		state.weblineOnV = false;
		state.lineTicks = 1;
		Vec3 eye = player.getEyePosition();
		BlockHitResult hit = WebAnchors.clip(player, eye, eye.add(player.getViewVector(1.0F).scale(WebBridges.REACH * WebSymbiote.reachScale(player))));
		// a symbiote strings its own: black rope from the suit, tendrils from Living Armor
		int style = WebSymbiote.armored(player) ? WebBridgeBlock.TENDRIL : WebSymbiote.suitShown(player) ? WebBridgeBlock.ROPE : WebBridgeBlock.WEB;
		// (Black Panther port, row A4) strung while sneaking, it's a shock tripwire: a bare line that springs on whatever crosses it
		boolean trip = player.isShiftKeyDown();
		if (from == null || hit.getType() != HitResult.Type.BLOCK
			|| !(trip ? WebBridges.trip(player.level(), from, hit.getLocation(), player) : WebBridges.string(player.level(), from, hit.getLocation(), style, player.getUUID()))) {
			fwip(player);
			return;
		}
		com.jaymospowers.core.trials.PowerTrials.count(player, "web.bridge", 1);
		WebCooldowns cooldowns = cooldowns(player);
		player.setAttached(COOLDOWNS, new WebCooldowns(cooldowns.zip(), cooldowns.shot(),
			player.level().getGameTime() + (mastered(player) ? 0 : WebBridges.COOLDOWN)));
		thwip(player);
	}

	static WebCooldowns cooldowns(ServerPlayer player) {
		WebCooldowns cooldowns = player.getAttached(COOLDOWNS);
		return cooldowns == null ? WebCooldowns.NONE : cooldowns;
	}

	static void fwip(ServerPlayer player) {
		player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.FISHING_BOBBER_THROW, SoundSource.PLAYERS, 0.4F, 2.0F);
	}

	/** A web fired from the main hand (Zip, Yank, a webline, a hitch): its thwip, and a shot from that wrist's shooter. */
	private static void thwip(ServerPlayer player) {
		WebShooters.fire(player, WebNet.MAIN, false);
		player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.FISHING_BOBBER_THROW, SoundSource.PLAYERS, 0.9F, 1.7F);
	}

	/** The Yank web holding on: a lead-like pull back toward you past its length, or a snap. */
	private static void tickTether(ServerPlayer player, State state) {
		Entity target = player.level().getEntity(state.tetherId);
		if (target == null || !target.isAlive() || target.isRemoved() || target.level() != player.level()
			|| !PowerInput.isDown(player, PowerKey.ABILITY_4)) {
			releaseTether(player, state);
			return;
		}
		Vec3 hand = player.position().add(0.0, player.getBbHeight() * 0.7, 0.0);
		if (KitchenCompat.heldLimp(target)) {
			// somebody took hold of it: the line lets go
			releaseTether(player, state);
			return;
		}
		Vec3 to = hand.subtract(target.position().add(0.0, target.getBbHeight() * 0.5, 0.0));
		double distance = to.length();
		if (player.tickCount % WebHeft.BURN_EVERY == 0) {
			Vec3 burn = WebHeft.burning(player.level(), hand, target.getBoundingBox().getCenter(), target);
			if (burn != null) {
				if (WebSymbiote.suitShown(player)) {
					// (0.19.71) a symbiote's cord recoils from the fire and lets go
					WebHeft.recoilFx(player.level(), burn);
					releaseTether(player, state);
				} else {
					// it burns through
					WebHeft.burnFx(player.level(), burn);
					snapTether(player, state, burn, true);
				}
				return;
			}
		}
		// (only a caught player's swing fights it off: a mob attacking stays on the lead, see WebLead)
		boolean swinging = WebLead.fightsFree(target) && target instanceof LivingEntity living && living.isSwinging();
		boolean settling = player.level().getGameTime() - state.tetherSince < TETHER_SETTLE_TICKS;
		boolean player2 = target instanceof Player;
		boolean tooFar = distance > TETHER_BREAK && !settling;
		if (tooFar && !player2) {
			// a mob knocked past the break length (a punch, a fall) only snaps it if it stays out there
			tooFar = ++state.tetherStrain >= WebLead.MOB_SNAP_TICKS;
		} else if (!player2 && state.tetherStrain > 0) {
			state.tetherStrain--;
		}
		if (tooFar || swinging && !state.tetherWasSwinging) {
			// pulled too far, or a player fought it off
			snapTether(player, state, null, true);
			return;
		}
		state.tetherWasSwinging = swinging;
		// a caught player can lean away against the line until it gives
		if (player2 && distance > TETHER_LENGTH + PLAYER_STRAIN_OVER) {
			if (++state.tetherStrain >= PLAYER_STRAIN_TICKS) {
				snapTether(player, state, null, true);
				return;
			}
		} else if (player2 && state.tetherStrain > 0) {
			state.tetherStrain--;
		}
		if (distance > TETHER_LENGTH) {
			if (target instanceof LivingEntity body) {
				// (a taut lead tears it off the ground it was webbed to)
				WebDown.tear(body);
			}
			Vec3 dir = to.scale(1.0 / distance);
			Vec3 v = target.getDeltaMovement();
			double inward = v.dot(dir);
			// a heavy catch fights the line, and drags you along when it pulls away
			double keep = WebHeft.drag(player, target, state.tetherLoad, distance - TETHER_LENGTH, swinging(state));
			double want = keep * (player2
				? Math.min((distance - TETHER_LENGTH) * PLAYER_TETHER_SPRING, PLAYER_TETHER_MAX_PULL)
				: Math.min((distance - TETHER_LENGTH) * TETHER_SPRING, TETHER_MAX_PULL));
			if (inward < want) {
				target.setDeltaMovement(v.add(dir.scale(want - inward)));
				target.needsSync = true;
				target.syncVelocity = true;
			}
			if (target instanceof Mob mob) {
				mob.getNavigation().stop();
			}
		}
		// on the lead it steps up full blocks, and is hauled up taller faces it's pulled at
		WebLead.hold(target, distance < 1.0E-4 ? Vec3.ZERO : to.scale(1.0 / distance), distance > TETHER_LENGTH);
		if (player.tickCount % 6 == 0) {
			Vec3 mid = target.position().add(0.0, target.getBbHeight() * 0.5, 0.0).add(to.scale(0.5));
			player.level().sendParticles(ParticleTypes.ITEM_COBWEB, mid.x, mid.y, mid.z, 1, 0.05, 0.05, 0.05, 0.0);
		}
	}

	private static void releaseTether(ServerPlayer player, State state) {
		state.tetherStrain = 0;
		state.tetherLoad = 0.0;
		Entity target = player.level().getEntity(state.tetherId);
		if (target != null) {
			target.removeAttached(HELD);
		}
		state.tetherId = -1;
		player.removeAttached(TETHER);
	}

	/**
	 * The line breaks under strain (somewhere along the middle), or at {@code where} (burnt through there). {@code tell}:
	 * let everyone see it part (a cut has told them already).
	 */
	private static void snapTether(ServerPlayer player, State state, @org.jspecify.annotations.Nullable Vec3 where, boolean tell) {
		Entity target = player.level().getEntity(state.tetherId);
		releaseTether(player, state);
		Vec3 at = target == null ? player.position() : target.position().add(0.0, target.getBbHeight() * 0.5, 0.0);
		if (tell && target != null) {
			Vec3 hand = player.position().add(0.0, player.getBbHeight() * 0.7, 0.0);
			WebNet.snap(player, WebNet.MAIN, at, where != null ? where : hand.lerp(at, 0.35 + player.getRandom().nextDouble() * 0.3), WebNet.SNAPPED);
		}
		player.level().playSound(null, at.x, at.y, at.z, SoundEvents.LEAD_BREAK, SoundSource.PLAYERS, 1.0F, 1.0F);
		player.level().sendParticles(ParticleTypes.ITEM_COBWEB, at.x, at.y, at.z, 10, 0.2, 0.2, 0.2, 0.05);
	}

	/** Web Zip (Z): fire a web at the crosshair block. Held, it reels you in; a tap or letting go tugs you toward it and lets go (the client's part). */
	private void zip(ServerPlayer player) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		WebCooldowns cooldowns = cooldowns(player);
		if (now < cooldowns.zip()) {
			return;
		}
		if (WebShooters.blocked(player, WebNet.MAIN)) {
			WebShooters.fire(player, WebNet.MAIN, false);
			return;
		}
		if (WebDiveSlam.start(player) || WebZipStrike.start(player)) {
			// Sneak + Zip looking down in the air is the dive slam; Zip at a webbed foe is the zip strike
			player.setAttached(COOLDOWNS, new WebCooldowns(now + WebSymbiote.zipCooldown(player), cooldowns.shot(), cooldowns.yank()));
			thwip(player);
			WebSenseCue.take(player);
			return;
		}
		Vec3 eye = player.getEyePosition();
		BlockHitResult hit = WebAnchors.clip(player, eye, eye.add(player.getViewVector(1.0F).scale(ZIP_RANGE * WebSymbiote.reachScale(player)
			* WebShooters.rangeScale(player, WebNet.MAIN))));
		if (hit.getType() == HitResult.Type.MISS) {
			fwip(player);
			return;
		}
		if (!WebStamina.pay(player, WebStamina.ZIP)) {
			return;
		}
		pullToBlock(player, hit, true);
		WebSenseCue.take(player);
		player.setAttached(COOLDOWNS, new WebCooldowns(now + WebSymbiote.zipCooldown(player), cooldowns.shot(), cooldowns.yank()));
		thwip(player);
		Vec3 anchor = hit.getLocation();
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_RIPTIDE_1, SoundSource.PLAYERS, 0.6F, 1.5F);
		level.sendParticles(ParticleTypes.ITEM_COBWEB, anchor.x, anchor.y, anchor.z, 6, 0.15, 0.15, 0.15, 0.01);
	}

	/** Web Zip's pull: the line stuck where {@code hit} landed, and you reeled in to stand on it (or hang below, or perch on a ledge). {@code keyed}: while the key is held. */
	private static void pullToBlock(ServerPlayer player, BlockHitResult hit, boolean keyed) {
		Vec3 anchor = hit.getLocation();
		Direction face = hit.getDirection();
		Vec3 target;
		if (face == Direction.UP) {
			target = anchor.add(0.0, 0.05, 0.0);
		} else if (face == Direction.DOWN) {
			target = anchor.add(0.0, -player.getBbHeight() - 0.1, 0.0);
		} else {
			// hang on the wall with the hands at the hit point; the client hops up onto the ledge at the end
			target = anchor.add(face.getUnitVec3().scale(player.getBbWidth() * 0.5 + 0.2)).add(0.0, -1.3, 0.0);
		}
		int maxTicks = Mth.ceil(target.distanceTo(player.position()) / ZIP_SPEED) + 12;
		if (player.getAttached(WINGS) != null) {
			// gliding, the zip is a boost: it tows you toward the web this long, then lets go with a kick up (wings still out)
			maxTicks = Math.min(maxTicks, GLIDE_ZIP_TICKS);
		}
		startPull(player, new WebNet.Pull(anchor, target, -1, maxTicks, (byte)face.ordinal(), keyed), new WebLine(WebLine.ZIP, anchor, -1));
	}

	/**
	 * A takeover's zip (see {@link WebTakeoverPath#ZIP_EVERY}): the symbiote fires it, not you, so no cooldown and no
	 * shooters (its own cord: drawn as the suit's tendril line while the suit shows, a web otherwise), but the same
	 * pull and line as Web Zip.
	 */
	static void takeoverZip(ServerPlayer player, BlockHitResult hit) {
		pullToBlock(player, hit, false);
		ServerLevel level = player.level();
		Vec3 anchor = hit.getLocation();
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.SLIME_JUMP, SoundSource.PLAYERS, 0.7F, 0.7F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_RIPTIDE_1, SoundSource.PLAYERS, 0.6F, 1.3F);
		net.minecraft.core.particles.ParticleOptions puff = WebSymbiote.suitShown(player) ? WebSymbiote.dust(1.0F) : ParticleTypes.ITEM_COBWEB;
		level.sendParticles(puff, anchor.x, anchor.y, anchor.z, 6, 0.15, 0.15, 0.15, 0.01);
	}

	/** A zip (or yank-to) is reeling this player in right now. */
	/** Whether a swing web of {@code player}'s is stuck right now (to a block or a creature). */
	static boolean swingingNow(ServerPlayer player) {
		State state = player.getAttached(STATE);
		return state != null && (state.swinging[WebNet.MAIN] || state.swinging[WebNet.OFF]);
	}

	static boolean pulling(ServerPlayer player) {
		State state = player.getAttached(STATE);
		return state != null && state.pullTicks > 0;
	}

	/** The entity under the crosshair within {@code range} (not behind a block), or null. */
	public static @org.jspecify.annotations.Nullable Entity entityInSight(ServerPlayer player, double range) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F);
		Vec3 end = eye.add(look.scale(range));
		BlockHitResult block = WebAnchors.clip(player, eye, end);
		if (block.getType() != HitResult.Type.MISS) {
			end = block.getLocation();
		}
		Vec3 to = end;
		AABB box = player.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0);
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, to, box,
			e -> !e.isSpectator() && e.isPickable() && e != player.getVehicle() && !player.hasPassenger(e), eye.distanceToSqr(to));
		return hit == null ? null : hit.getEntity();
	}

	/** Shows a (zip/yank-style) line from the main hand for {@code ticks}, unless a swing web is out. */
	static void showLine(ServerPlayer player, WebLine line, int ticks) {
		State state = state(player);
		if (state.swinging[WebNet.MAIN]) {
			return;
		}
		state.lineTicks = ticks;
		player.setAttached(LINE, line);
	}

	static void startPull(ServerPlayer player, WebNet.Pull pull, WebLine line) {
		if (!Powers.has(player, INSTANCE)) {
			// (0.15.52) a symbiote in someone who isn't a web slinger: nothing of theirs would reel them in
			return;
		}
		State state = state(player);
		state.swinging[WebNet.MAIN] = false;
		state.swinging[WebNet.OFF] = false;
		player.removeAttached(LINE_OFF);
		player.removeAttached(ROPE);
		player.removeAttached(ROPE_OFF);
		player.removeAttached(BENDS);
		player.removeAttached(BENDS_OFF);
		state.pullTicks = pull.maxTicks() + 5;
		state.lineTicks = pull.maxTicks() + 2;
		state.grace = true;
		state.graceTicks = 0;
		player.setAttached(LINE, line);
		ServerPlayNetworking.send(player, pull);
	}

	/** The suit's V: the symbiote's black mass (not web, so no shooters needed). */
	static boolean darkShot(Player player) {
		return WebSymbiote.suitShown(player) || WebSymbiote.isToggled(player, WebSymbioteState.ARMOR);
	}

	/** Whether V can fire now as far as web goes: the suit's mass, or a shooter with fluid. Both sides (the HUD asks). */
	public static boolean shotLoaded(Player player) {
		return darkShot(player) || WebShooters.shotHand(player) >= 0;
	}

	/** V with no shooter web to fire: a dry click, and why on the action bar. */
	private static void dryShot(ServerPlayer player) {
		boolean worn = WebShooters.worn(player) != null;
		player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable(worn
			? "message.jaymospowers.web_shot.dry" : "message.jaymospowers.web_shot.no_shooters").withStyle(net.minecraft.ChatFormatting.GRAY));
		player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.DISPENSER_FAIL, SoundSource.PLAYERS, 0.35F, 1.8F);
	}

	/** V down with a shot loaded ({@link WebWheel}): start charging (if it's ready, and there's shooter web or the suit's mass to fire). */
	private void startShot(ServerPlayer player, int move) {
		long now = player.level().getGameTime();
		if (now < cooldowns(player).shot()) {
			return;
		}
		if (!shotLoaded(player)) {
			dryShot(player);
			return;
		}
		// straight out of a parry (the special cancel) the shot starts half charged (the client's bar asks Tempo.skipped too)
		state(player).shotChargeStart = now - Math.round(SHOT_CHARGE_TICKS * (1.0F - 1.0F));
		if (WebWheel.charged(move)) {
			player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.CROSSBOW_LOADING_START.value(), SoundSource.PLAYERS, 0.6F, 1.4F);
		}
	}

	/** V up: fire the loaded shot ({@link WebWheel}): a pellet, a bomb, or the blast (or the suit's mass) as strong as it was charged. */
	private void shoot(ServerPlayer player, int move) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		State state = player.getAttached(STATE);
		if (state == null || state.shotChargeStart < 0) {
			return;
		}
		long held = now - state.shotChargeStart;
		float charge = Math.min(1.0F, held / (float)SHOT_CHARGE_TICKS);
		// (0.21.23, Rivals patch 9) a shot mid-fight keeps the streak going
		com.jaymospowers.combat.HitStreak.kept(player);
		state.shotChargeStart = -1;
		WebCooldowns cooldowns = cooldowns(player);
		if (now < cooldowns.shot()) {
			return;
		}
		// wearing the suit, it's a black mass of the symbiote instead
		boolean dark = darkShot(player);
		boolean pellet = move == WebWheel.PELLETS && !dark;
		boolean bomb = move == WebWheel.BOMB;
		if (pellet && now < state.pelletReady) {
			// tapped faster than the anti-spam floor
			return;
		}
		// everything but the suit's mass leaves a web shooter, one web a shot (the wrists may have run dry while it charged)
		int wrist = dark ? -1 : WebShooters.shotHand(player);
		// (Web cartridges) the kind of web in that wrist's cartridge
		int kind = dark ? WebKinds.STICKY : WebShooters.kind(player, wrist);
		if (!dark) {
			if (wrist < 0) {
				dryShot(player);
				return;
			}
			WebShooters.fire(player, wrist, false);
		}
		if (bomb) {
			// the Web Bomb, lobbed
			Projectile.spawnProjectileFromRotation((lvl, owner, stack) -> new WebBall(lvl, owner, stack).bomb(), level,
				new ItemStack(dark ? SYMBIOTE_MASS_ITEM : WEB_BALL_ITEM), player, -8.0F, WebStrength.BOMB_SPEED, 0.5F);
			player.setAttached(COOLDOWNS, new WebCooldowns(cooldowns.zip(), now + WebStrength.BOMB_COOLDOWN, cooldowns.yank()));
			level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.SNOWBALL_THROW, SoundSource.PLAYERS, 0.9F, 0.6F);
			return;
		}
		if (pellet) {
			// the pellets: one per tap (no V cooldown, just the floor)
			Projectile.spawnProjectileFromRotation((lvl, owner, stack) -> new WebBall(lvl, owner, stack).pellet().kind(kind), level,
				new ItemStack(WEB_BALL_ITEM), player, 0.0F, PELLET_SPEED, 0.3F);
			state.pelletReady = now + PELLET_COOLDOWN;
			level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.FISHING_BOBBER_THROW, SoundSource.PLAYERS, 0.6F, 1.9F);
			return;
		}
		if (WebSymbioteStrains.mends(player)) {
			// the white symbiote's Mending Shot: it heals what it hits (WebSymbioteStrains.mend)
			Projectile.spawnProjectileFromRotation((lvl, owner, stack) -> new WebBall(lvl, owner, stack).mending(), level,
				new ItemStack(WEB_BALL_ITEM), player, 0.0F, SHOT_SPEED, 0.5F);
			player.setAttached(COOLDOWNS, new WebCooldowns(cooldowns.zip(), now + SHOT_COOLDOWN, cooldowns.yank()));
			level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.FISHING_BOBBER_THROW, SoundSource.PLAYERS, 1.0F, 1.5F);
			level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.6F, 1.6F);
			return;
		}
		if (kind == WebKinds.SPLITTER) {
			// a Splitter cartridge: the shot leaves the nozzle as three, fanned
			for (int i = 0; i < WebKinds.SPLIT; i++) {
				WebBall ball = new WebBall(level, player, new ItemStack(WEB_BALL_ITEM)).charged(charge);
				ball.shootFromRotation(player, player.getXRot(), player.getYRot() + (i - (WebKinds.SPLIT - 1) / 2.0F) * WebKinds.SPLIT_SPREAD, 0.0F,
					SHOT_SPEED, 0.5F);
				Projectile.spawnProjectile(ball, level, new ItemStack(WEB_BALL_ITEM));
			}
		} else {
			Projectile.spawnProjectileFromRotation((lvl, owner, stack) -> new WebBall(lvl, owner, stack).charged(charge).kind(kind), level,
				new ItemStack(dark ? SYMBIOTE_MASS_ITEM : WEB_BALL_ITEM), player, 0.0F, SHOT_SPEED, 0.5F);
		}
		int cooldown = Mth.lerpInt(charge, SHOT_COOLDOWN, SHOT_COOLDOWN_MAX);
		player.setAttached(COOLDOWNS, new WebCooldowns(cooldowns.zip(), now + cooldown, cooldowns.yank()));
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.FISHING_BOBBER_THROW, SoundSource.PLAYERS, 1.0F, 1.3F);
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.SNOWBALL_THROW, SoundSource.PLAYERS, 0.5F, 0.7F);
	}

	/** Yank's pull: {@code target} flies on a rough ballistic arc to land a couple of blocks in front of {@code player}. */
	static void pullIn(Entity target, ServerPlayer player) {
		if (target instanceof LivingEntity body) {
			WebDown.tear(body);
		}
		Vec3 to = player.position().subtract(target.position());
		double horizontal = to.horizontalDistance();
		double speed = Math.min(2.0, Math.max(0.0, horizontal - 2.0) * 0.14 + 0.15);
		double up = Mth.clamp(0.42 + to.y * 0.08 + horizontal * 0.008, 0.25, 1.1);
		Vec3 flat = horizontal < 1.0E-4 ? Vec3.ZERO : new Vec3(to.x, 0.0, to.z).normalize().scale(speed);
		if (target instanceof Mob mob) {
			mob.getNavigation().stop();
		}
		target.setDeltaMovement(flat.x, up, flat.z);
		target.needsSync = true;
		target.syncVelocity = true;
		if (target instanceof ServerPlayer other) {
			ServerPlayNetworking.send(other, new WebNet.Nudge(new Vec3(flat.x, up, flat.z)));
		}
		player.level().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.LEAD_BREAK, SoundSource.PLAYERS, 0.6F, 1.6F);
	}

	/** How heavy {@code target} is against how much can haul on it: you, and anyone else already holding it on their line. Over 1, it won't budge. */
	private static double yankLoad(ServerPlayer player, Entity target) {
		double strength = WebHeft.strength(player);
		for (ServerPlayer other : player.level().players()) {
			State theirs = other == player ? null : other.getAttached(STATE);
			if (theirs != null && theirs.tetherId == target.getId()) {
				strength += WebHeft.strength(other);
			}
		}
		return WebHeft.weight(target) / strength;
	}

	/** B: web the entity under the crosshair (a tap pulls it in, a hold leads it; if it's big, pull yourself to it). */
	private void yank(ServerPlayer player) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		WebCooldowns cooldowns = cooldowns(player);
		if (now < cooldowns.yank()) {
			return;
		}
		if (WebShooters.blocked(player, WebNet.MAIN)) {
			WebShooters.fire(player, WebNet.MAIN, false);
			return;
		}
		if (WebCatch.grab(player, WebSymbiote.reachScale(player) * WebShooters.rangeScale(player, WebNet.MAIN))) {
			// a bomb, a potion or lit TNT in the air: caught, swung round and thrown back
			player.setAttached(COOLDOWNS, new WebCooldowns(cooldowns.zip(), cooldowns.shot(), now + yankCooldown(player)));
			thwip(player);
			return;
		}
		if (WebHeft.topple(player)) {
			// a pile, a lantern, a brazier, a keg: down on whoever it's over or beside
			player.setAttached(COOLDOWNS, new WebCooldowns(cooldowns.zip(), cooldowns.shot(), now + yankCooldown(player)));
			thwip(player);
			return;
		}
		// (aimed like a swing web: the creature nearest the crosshair, not only one dead under it)
		Entity target = WebLead.aim(player, YANK_RANGE * WebSymbiote.reachScale(player) * WebShooters.rangeScale(player, WebNet.MAIN));
		if (target == null) {
			// aimed at a torch, lantern or bell, the web tears it off (weblines are the V wheel's: at any other block B misses)
			if (WebHeft.ripOut(player)) {
				player.setAttached(COOLDOWNS, new WebCooldowns(cooldowns.zip(), cooldowns.shot(), now + Math.min(yankCooldown(player), WebHeft.RIP_COOLDOWN)));
				thwip(player);
			} else {
				fwip(player);
			}
			return;
		}
		if (KitchenCompat.heldLimp(target) && yankLoad(player, target) <= 1.0) {
			// limp in somebody's hands or held up by telekinesis: it isn't pulled away from them
			fwip(player);
			return;
		}
		if (!WebStamina.pay(player, WebStamina.YANK)) {
			return;
		}
		// (0.21.23) a Yank mid-fight keeps the streak going
		com.jaymospowers.combat.HitStreak.kept(player);
		// a rider is plucked off their mount
		target = WebHeft.pluck(player, target);
		if (target instanceof LivingEntity shielded && com.jaymospowers.fight.Shields.tear(shielded, player)) {
			// a shield is torn from its arm instead (a mob's, or Kingdoms' armoured ogre's): that's the Yank
			player.setAttached(COOLDOWNS, new WebCooldowns(cooldowns.zip(), cooldowns.shot(), now + yankCooldown(player)));
			thwip(player);
			level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.LEAD_BREAK, SoundSource.PLAYERS, 1.0F, 0.8F);
			return;
		}
		if (player.isShiftKeyDown() && target instanceof LivingEntity victim && WebLead.yankUp(player, victim)) {
			// Sneak + B: yank the foe upward into the air; hits hold them up briefly, and manual midair B yanks them back up
			player.setAttached(COOLDOWNS, new WebCooldowns(cooldowns.zip(), cooldowns.shot(), now + yankCooldown(player)));
			thwip(player);
			return;
		}
		// midair B: manually yank the foe back up to you to keep the air combo going
		if (!player.onGround() && !player.isInWater() && target instanceof LivingEntity living && WebLead.yankToAir(player, living)) {
			player.setAttached(COOLDOWNS, new WebCooldowns(cooldowns.zip(), cooldowns.shot(),
				now + Math.min(yankCooldown(player), WebLead.AIR_YANK_COOLDOWN)));
			thwip(player);
			level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.LEAD_TIED, SoundSource.PLAYERS, 1.0F, 1.3F);
			level.sendParticles(ParticleTypes.ITEM_COBWEB, target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(), 8, 0.2, 0.2, 0.2, 0.02);
			return;
		}
		Vec3 center = target.getBoundingBox().getCenter();
		double load = yankLoad(player, target);
		if (load > 1.0) {
			// too big to budge: reel yourself in instead
			int maxTicks = Mth.ceil(center.distanceTo(player.position()) / ZIP_SPEED) + 12;
			startPull(player, new WebNet.Pull(center, target.position(), target.getId(), maxTicks, (byte)-1),
				new WebLine(WebLine.YANK, center, target.getId()));
		} else {
			if (target instanceof Mob mob) {
				mob.getNavigation().stop();
			}
			// the web catches it and pulls it in; let go at once (a tap) and that's all, keep holding and it's on a lead
			pullIn(target, player);
			if (target instanceof LivingEntity living) {
				// yanked from mid-air: up to you instead, into your air combo
			}
			// the heavier it is, the harder it hauls back on you
			WebHeft.recoil(player, target, load);
			State state = state(player);
			state.tetherLoad = load;
			state.tetherSince = now;
			state.tetherId = target.getId();
			com.jaymospowers.core.trials.PowerTrials.count(target instanceof LivingEntity ? player : null, "web.yank", 1);
			state.tetherWasSwinging = target instanceof LivingEntity living && living.isSwinging();
			player.setAttached(TETHER, target.getId());
			target.setAttached(HELD, true);
		}
		player.setAttached(COOLDOWNS, new WebCooldowns(cooldowns.zip(), cooldowns.shot(), now + yankCooldown(player)));
		thwip(player);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.LEAD_TIED, SoundSource.PLAYERS, 1.0F, 1.2F);
		level.sendParticles(ParticleTypes.ITEM_COBWEB, center.x, center.y, center.z, 8, 0.2, 0.2, 0.2, 0.02);
	}

	/** (Andy's pick D4, draining) every cooldown it has running ends now. */
	@Override
	public void refresh(ServerPlayer player) {
		player.setAttached(COOLDOWNS, WebCooldowns.NONE);
	}
}
