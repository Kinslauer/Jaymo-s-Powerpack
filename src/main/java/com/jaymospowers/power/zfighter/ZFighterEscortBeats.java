package com.jaymospowers.power.zfighter;

import com.jaymospowers.core.Carry;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The escort jobs' beats (Z Fighter beat sheet, E1-E6), on top of {@link ZFighterEscorts}' walks.
 * <ul>
 * <li><b>E1, the courier</b> carries something that matters ({@link #REASONS}: wedding letters, a sick child's medicine, a
 * debt paid, a love letter), keeps your pace (walks when you walk, runs when you run), talks on the road now and then and
 * asks about you. Halfway, they ask to rest: say yes and they sit a minute and tell you more, and the lackeys can catch you
 * both there; say no and they walk on, more tired (they can't keep up a run so well).</li>
 * <li><b>E2, the lure</b>: if you didn't rest, a little further on a man by an overturned cart flags you down, and the
 * Ash Rival's lackeys wait behind it. A Ki Sense or a roll catches the tell (your eye goes to one of them a moment early),
 * so you can strike first or take the courier another way. In the fight the courier hides behind you, trembling; after,
 * they ask you not to tell the master they screamed.</li>
 * <li><b>E3, the vigil</b>: the pupil waits at the stone's foot until there's a fire lit below it and night falls, then
 * climbs it. Through the night they talk down to you between the waves, in order (home, then fear, then what they want to
 * become), and a hail answers each. At midnight they wobble and lose focus: hail them calm or friendly and they steady;
 * leave it and they climb down early (the job fails, but they're alive).</li>
 * <li><b>E4, dawn</b>: your eye goes up to them as the sun comes; they stand on top and take their first real stance, climb
 * down and walk back with you to show the master, who looks at you, not them.</li>
 * <li><b>E5, the caravan</b>: near the sleeping Giant the trader whispers and crouches, its breath drains the colour a
 * moment, and the mule balks: its halter comes to you to lead it past. Wake the Giant and the goods spill on the road;
 * whatever you pick up and give back the trader pays for at the town.</li>
 * <li><b>E6, the fallen</b>: no place given: you feel for their ki, fading, weaker each minute. Round them are the signs
 * of who did it (scorched ground for a tyrant; trampled ground for the Rival's lot). Brought round, they say who:
 * a tyrant come down nearby (felt, and waiting where they said), or, on the Rival's Road, the Rival hunting fighters.</li>
 * </ul>
 * What a walk has been through is kept while the server runs ({@link Walk}); after a restart the walk goes on without it.
 */
final class ZFighterEscortBeats {
	static final int REASONS = 4;
	/** The courier: a line every so often; when they ask to rest (share of the way left); how long they rest; their run. */
	static final int LINE_EVERY = 20 * 40, LINES = 5;
	static final float REST_AT = 0.5F, LURE_AT = 0.4F;
	static final int REST_TICKS = 20 * 60;
	static final double RUN_SPEED = 1.1, TIRED_RUN = 0.9;
	/** The lure: how far ahead the cart stands, how far behind it the lackeys wait, when they spring, when they give up. */
	static final double LURE_AHEAD = 24.0, HIDE_BEHIND = 4.0, SPRING_NEAR = 6.0, TELL_NEAR = 24.0, GIVE_UP = 40.0;
	static final int SPRING_AFTER = 20 * 90;
	/** The vigil: a fire this near the foot; a line every so often; the climb (blocks a step); how long the wobble waits for a word. */
	static final int FIRE_NEAR = 8, VIGIL_LINES = 6, VIGIL_LINE_EVERY = 20 * 75, WOBBLE_WAIT = 20 * 60;
	static final long MIDNIGHT = 18000L;
	static final int CLIMB_MOST = 16;
	/** The caravan: the trader crouches and whispers within this of the Giant; the mule balks within that; TP for each piece given back. */
	static final double HUSH = 40.0, BALK = 30.0;
	static final int TP_PER_PIECE = 3;
	/** The fallen: felt every minute, fading this much a minute, never under that; signs placed when you're this near. */
	static final int FEEL_EVERY = 20 * 60;
	static final float FADE = 0.04F, FAINTEST = 0.15F;
	static final double SIGNS_NEAR = 48.0;
	/** The tyrant they name comes down this far off, when you're within that of where. */
	static final int TYRANT_MIN = 120, TYRANT_MAX = 200;
	static final double TYRANT_COMES = 64.0;
	static final int SAID = 0xFFFFFF, WHISPER = 0xB8C4CC;

	/** What a walk has been through (kept while the server runs). */
	static final class Walk {
		int said, heard, cause = -1;
		long nextLine, restUntil = -1L, wobbleAt = -1L, lurePlaced = -1L, lastFelt = -1000000L;
		boolean asked, rested, tired, lureDone, sprung, warned, scared, after, fireAsked, climbed, wobbled, steady, dawn, returning,
			shown, whispered, balked, signs, spilledOut;
		boolean awaiting, reached;
		@Nullable UUID man, cart;
		final List<UUID> lackeys = new ArrayList<>();
		final List<BlockPos> hay = new ArrayList<>();
		@Nullable Vec3 top;
		final Map<Item, Integer> spilled = new LinkedHashMap<>();
		int returned;
		@Nullable BlockPos tyrantAt;
	}

	private static final Map<UUID, Walk> WALKS = new HashMap<>();
	/** Tyrants named by a fallen fighter, waiting to come down: player, where. */
	private static final Map<UUID, BlockPos> TYRANTS = new HashMap<>();

	private ZFighterEscortBeats() {
	}

	static void init() {
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			WALKS.clear();
			TYRANTS.clear();
		});
	}

	static Walk walk(ServerPlayer player) {
		return WALKS.computeIfAbsent(player.getUUID(), id -> new Walk());
	}

	// ---------------------------------------------------------------- setting out

	/** The master sends you off: who it is and why, which way (in words, no numbers on screen but the distance said). */
	static void begun(ServerPlayer player, Entity giver, LivingEntity ward, ZFighterEscorts.Escort e) {
		WALKS.remove(player.getUUID());
		Walk w = walk(player);
		w.nextLine = player.level().getGameTime() + LINE_EVERY;
		if (e.variant() != ZFighterEscorts.FALLEN) {
			ward.addTag(ZFighterWords.TAG);
		}
		BlockPos from = ward.blockPosition();
		Component way = way(from, e.dest());
		int far = (int)Math.round(Math.sqrt(from.distSqr(e.dest())) / 10.0) * 10;
		switch (e.variant()) {
			case ZFighterEscorts.COURIER -> ZFighterTales.tell(player, giver, Component.translatable("escort.jaymospowers.set.courier." + e.reason(),
				ward.getDisplayName(), way, far));
			case ZFighterEscorts.VIGIL -> ZFighterTales.tell(player, giver, Component.translatable("escort.jaymospowers.set.vigil", ward.getDisplayName(), way, far));
			case ZFighterEscorts.CARAVAN -> ZFighterTales.tell(player, giver, Component.translatable("escort.jaymospowers.set.caravan", ward.getDisplayName(), way, far));
			default -> {
				ZFighterTales.tell(player, giver, Component.translatable("escort.jaymospowers.set.fallen"));
				w.cause = cause(player);
				feel(player, e, w, player.level().getGameTime());
			}
		}
	}

	/** Which way {@code to} lies from {@code from}, in words (north, north-east...). */
	static Component way(BlockPos from, BlockPos to) {
		double angle = Math.toDegrees(Math.atan2(to.getX() - from.getX(), -(to.getZ() - from.getZ())));
		int eighth = Math.floorMod((int)Math.round(angle / 45.0), 8);
		return Component.translatable("escort.jaymospowers.way." + eighth);
	}

	/** The fallen fighter's beating: 1 the Rival's lot (only on the Rival's Road), else 0 a tyrant. */
	private static int cause(ServerPlayer player) {
		boolean onRoad = !ZFighterMemory.note(player, ZFighterRival.BOULDER).isEmpty() && ZFighterRival.road(player).isEmpty();
		return onRoad && player.getRandom().nextBoolean() ? 1 : 0;
	}

	// ---------------------------------------------------------------- the courier (E1, E2)

	/** The ward's pace: they walk when you walk and run when you run (a tired courier not so fast). */
	static double pace(ServerPlayer player) {
		Walk w = WALKS.get(player.getUUID());
		if (!player.isSprinting()) {
			return ZFighterEscorts.WALK_SPEED;
		}
		return w != null && w.tired ? TIRED_RUN : RUN_SPEED;
	}

	/** Whether the ward is to stay put (resting, or hiding behind you in a fight). */
	static boolean held(ServerPlayer player) {
		Walk w = WALKS.get(player.getUUID());
		return w != null && (w.restUntil >= 0L || w.scared);
	}

	/** A tick of the courier's walk. Answers the escort, with {@link ZFighterEscorts#AMBUSHED} once the lackeys are done with. */
	static ZFighterEscorts.Escort courier(ServerLevel level, ServerPlayer player, LivingEntity ward, ZFighterEscorts.Escort e, double toDest, long now) {
		Walk w = walk(player);
		// the rest by the water
		if (w.restUntil >= 0L) {
			still(ward, player);
			if (now >= w.restUntil) {
				w.restUntil = -1L;
				ZFighterTales.tell(player, ward, Component.translatable("escort.jaymospowers.courier.rested." + e.reason()));
			} else if (!w.lureDone && !w.sprung && now >= w.restUntil - REST_TICKS / 2) {
				// (the lackeys catch you both there)
				ambushAt(level, player, ward, w);
			}
		} else if (!w.asked && e.span() > 0 && toDest <= e.span() * (1.0F - REST_AT)) {
			w.asked = true;
			ZFighterNpcs.ask(player, ward, Component.translatable("escort.jaymospowers.courier.rest_ask"), List.of(
				ZFighterNpcs.Option.of("escort.jaymospowers.courier.rest_yes", true, () -> {
					w.rested = true;
					w.restUntil = player.level().getGameTime() + REST_TICKS;
					ZFighterTales.tell(player, ward, Component.translatable("escort.jaymospowers.courier.story." + e.reason()));
				}),
				ZFighterNpcs.Option.of("escort.jaymospowers.courier.rest_no", true, () -> {
					w.tired = true;
					ZFighterTales.tell(player, ward, Component.translatable("escort.jaymospowers.courier.sigh"));
				})));
		}
		// a line on the road now and then (the second asks about you)
		if (w.restUntil < 0L && !w.scared && now >= w.nextLine && w.said < LINES) {
			w.nextLine = now + LINE_EVERY;
			if (w.said == 1) {
				ZFighterNpcs.ask(player, ward, Component.translatable("escort.jaymospowers.courier.ask_you"), List.of(
					ZFighterNpcs.Option.of("escort.jaymospowers.courier.you.master", true,
						() -> ZFighterTales.tell(player, ward, Component.translatable("escort.jaymospowers.courier.you.master.reply"))),
					ZFighterNpcs.Option.of("escort.jaymospowers.courier.you.fights", true,
						() -> ZFighterTales.tell(player, ward, Component.translatable("escort.jaymospowers.courier.you.fights.reply"))),
					ZFighterNpcs.Option.of("escort.jaymospowers.courier.you.nothing", true,
						() -> ZFighterTales.tell(player, ward, Component.translatable("escort.jaymospowers.courier.you.nothing.reply")))));
			} else {
				ZFighterTales.tell(player, ward, Component.translatable("escort.jaymospowers.courier.road." + e.reason() + "." + w.said));
			}
			w.said++;
		}
		// the lure, further on, if you never stopped
		if (!w.rested && !w.lureDone && w.man == null && !w.sprung && e.span() > 0 && toDest <= e.span() * (1.0F - REST_AT - LURE_AT * (1.0F - REST_AT))) {
			lure(level, player, ward, e, w);
		}
		if (w.man != null || w.sprung) {
			lureTick(level, player, ward, w, now);
		}
		return w.lureDone && (e.stage() & ZFighterEscorts.AMBUSHED) == 0 ? e.with(e.stage() | ZFighterEscorts.AMBUSHED) : e;
	}

	private static void still(LivingEntity ward, ServerPlayer player) {
		if (ward instanceof PathfinderMob mob) {
			mob.getNavigation().stop();
			mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
		}
	}

	/** The man by the overturned cart, up the road, with the lackeys waiting behind it. */
	private static void lure(ServerLevel level, ServerPlayer player, LivingEntity ward, ZFighterEscorts.Escort e, Walk w) {
		Vec3 road = Vec3.atBottomCenterOf(e.dest()).subtract(ward.position()).multiply(1.0, 0.0, 1.0);
		if (road.lengthSqr() < 1.0) {
			w.lureDone = true;
			return;
		}
		road = road.normalize();
		Vec3 at = ground(level, ward.position().add(road.scale(LURE_AHEAD)));
		LivingEntity man = ZFighterNpcs.villager(level, at, (float)Math.toDegrees(Math.atan2(-road.x, road.z)) + 180.0F, ZFighterEscorts.WARD_TAG,
			"entity.jaymospowers.escort.carter", false);
		if (man == null || ZFighterRaids.ROGUE == null) {
			if (man != null) {
				man.discard();
			}
			// no one to play it: the lackeys simply jump you, as they always did
			ambushAt(level, player, ward, w);
			return;
		}
		w.man = man.getUUID();
		if (man instanceof Mob mob) {
			mob.setPersistenceRequired();
		}
		Vec3 side = new Vec3(-road.z, 0.0, road.x);
		var cart = EntityTypes.CHEST_MINECART.create(level, EntitySpawnReason.EVENT);
		if (cart != null) {
			Vec3 c = ground(level, at.add(side.scale(1.8)));
			cart.snapTo(c.x, c.y, c.z, (float)Math.toDegrees(Math.atan2(-road.x, road.z)), 0.0F);
			level.addFreshEntity(cart);
			w.cart = cart.getUUID();
		}
		// the load spilt round it (only into open air; taken up again after)
		for (int i = 0; i < 3; i++) {
			BlockPos hay = BlockPos.containing(ground(level, at.add(side.scale(2.5 + i * 0.8)).add(road.scale(i - 1.0))));
			if (level.getBlockState(hay).isAir()) {
				level.setBlockAndUpdate(hay, Blocks.HAY_BLOCK.defaultBlockState());
				w.hay.add(hay);
			}
		}
		for (int i = 0; i < ZFighterEscorts.LACKEYS; i++) {
			Vec3 behind = ground(level, at.add(side.scale(2.0)).add(road.scale(HIDE_BEHIND + i * 1.5)));
			ZFighterRogue lackey = lackey(level, behind, player);
			if (lackey != null) {
				lackey.setNoAi(true);
				lackey.setShiftKeyDown(true);
				w.lackeys.add(lackey.getUUID());
			}
		}
		w.lurePlaced = level.getGameTime();
		ZFighterTales.tell(player, man, Component.translatable("escort.jaymospowers.lure.call"));
	}

	private static Vec3 ground(ServerLevel level, Vec3 at) {
		BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(at));
		return Vec3.atBottomCenterOf(top);
	}

	private static @Nullable ZFighterRogue lackey(ServerLevel level, Vec3 at, ServerPlayer player) {
		if (ZFighterRaids.ROGUE == null) {
			return null;
		}
		ZFighterRogue lackey = ZFighterRaids.ROGUE.create(level, EntitySpawnReason.EVENT);
		if (lackey == null) {
			return null;
		}
		lackey.snapTo(at.x, at.y, at.z, player.getYRot() + 180.0F, 0.0F);
		lackey.setCustomName(Component.translatable("entity.jaymospowers.escort.lackey"));
		lackey.addTag(ZFighterEscorts.LACKEY_TAG);
		var health = lackey.getAttribute(Attributes.MAX_HEALTH);
		if (health != null) {
			health.setBaseValue(ZFighterEscorts.LACKEY_HEALTH);
		}
		lackey.setHealth((float)ZFighterEscorts.LACKEY_HEALTH);
		level.addFreshEntity(lackey);
		return lackey;
	}

	/** The lackeys catch you both where you are (resting by the water): out of hiding behind you. */
	private static void ambushAt(ServerLevel level, ServerPlayer player, LivingEntity ward, Walk w) {
		Vec3 back = player.getLookAngle().multiply(-1.0, 0.0, -1.0).normalize().scale(10.0);
		for (int i = 0; i < ZFighterEscorts.LACKEYS; i++) {
			ZFighterRogue lackey = lackey(level, ground(level, ward.position().add(back).add((i - 0.5) * 4.0, 0.0, 0.0)), player);
			if (lackey != null) {
				lackey.setTarget(i == 0 ? player : ward);
				w.lackeys.add(lackey.getUUID());
				if (i == 0 && ZFighterScenes.sense(player, lackey.position(), 0.5F, true)) {
					ZFighterScenes.glance(player, lackey);
				}
			}
		}
		w.sprung = true;
		w.restUntil = -1L;
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 0.8F, 1.4F);
	}

	/** The lure waits, the tell is caught (or not), it springs, the courier hides; and after, their small favour. */
	private static void lureTick(ServerLevel level, ServerPlayer player, LivingEntity ward, Walk w, long now) {
		Entity man = w.man == null ? null : level.getEntity(w.man);
		List<ZFighterRogue> lackeys = new ArrayList<>();
		for (UUID id : w.lackeys) {
			if (level.getEntity(id) instanceof ZFighterRogue r && r.isAlive()) {
				lackeys.add(r);
			}
		}
		if (!w.sprung) {
			if (man == null || lackeys.isEmpty()) {
				w.lureDone = true;
				clearLure(level, w);
				return;
			}
			double d = player.distanceTo(man);
			if (!w.warned && d <= TELL_NEAR) {
				w.warned = true;
				// (Ki Sense on, or a roll: your eye goes to them a moment early)
				if (ZFighterScenes.sense(player, lackeys.get(0).position(), 0.45F, true)) {
					ZFighterScenes.glance(player, lackeys.get(0));
				}
			}
			boolean struck = false;
			for (ZFighterRogue r : lackeys) {
				struck |= r.getHealth() < r.getMaxHealth();
			}
			if (d <= SPRING_NEAR || struck || ward.distanceTo(man) <= SPRING_NEAR || now - w.lurePlaced >= SPRING_AFTER && d <= GIVE_UP) {
				w.sprung = true;
				for (int i = 0; i < lackeys.size(); i++) {
					ZFighterRogue r = lackeys.get(i);
					r.setNoAi(false);
					r.setShiftKeyDown(false);
					r.setTarget(i == 0 ? player : ward);
				}
				ZFighterTales.tell(player, man, Component.translatable("escort.jaymospowers.lure.sprung"));
				if (man instanceof PathfinderMob runner) {
					Vec3 away = runner.position().subtract(player.position()).normalize().scale(30.0).add(runner.position());
					runner.getNavigation().moveTo(away.x, away.y, away.z, 1.2);
				}
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 0.8F, 1.4F);
			} else if (d > GIVE_UP && ward.distanceTo(man) > GIVE_UP && w.warned) {
				// you took the courier another way: they give it up
				w.lureDone = true;
				for (ZFighterRogue r : lackeys) {
					r.discard();
				}
				clearLure(level, w);
				ZFighterTales.tell(player, ward, Component.translatable("escort.jaymospowers.courier.went_round"));
			}
			return;
		}
		// sprung: the courier hides behind you, trembling, till it's over
		if (!lackeys.isEmpty()) {
			w.scared = true;
			ZFighterRogue nearest = lackeys.get(0);
			Vec3 behind = player.position().add(player.position().subtract(nearest.position()).multiply(1.0, 0.0, 1.0).normalize().scale(1.5));
			if (ward instanceof PathfinderMob mob) {
				mob.getNavigation().moveTo(behind.x, behind.y, behind.z, 1.1);
			}
			ward.setShiftKeyDown(now / 10 % 2 == 0);
			return;
		}
		if (w.scared) {
			w.scared = false;
			ward.setShiftKeyDown(false);
			ZFighterTales.tell(player, ward, Component.translatable("escort.jaymospowers.courier.screamed"));
		}
		w.lureDone = true;
		if (man != null && man.isAlive()) {
			man.discard();
		}
		clearLure(level, w);
	}

	private static void clearLure(ServerLevel level, Walk w) {
		if (w.cart != null && level.getEntity(w.cart) instanceof Entity cart) {
			cart.discard();
		}
		w.cart = null;
		for (BlockPos hay : w.hay) {
			if (level.getBlockState(hay).is(Blocks.HAY_BLOCK)) {
				level.removeBlock(hay, false);
			}
		}
		w.hay.clear();
		if (w.man != null && level.getEntity(w.man) instanceof Entity man && !w.sprung) {
			man.discard();
		}
	}

	// ---------------------------------------------------------------- the vigil (E3, E4)

	/**
	 * A tick of the vigil, once the pupil is at the stone: waits for fire and night, climbs, talks, wobbles at midnight,
	 * and at dawn stands, climbs down and walks back to the master. Answers how it ended ("done", "left") or null.
	 */
	static @Nullable String vigil(ServerLevel level, ServerPlayer player, LivingEntity ward, ZFighterEscorts.Escort e, long now) {
		Walk w = walk(player);
		w.reached = true;
		BlockPos foot = e.dest();
		if (w.returning) {
			return back(level, player, ward, e, w);
		}
		if (!w.climbed) {
			// (after a restart mid-vigil they start again from the foot)
			ward.setNoGravity(false);
			if (ward instanceof PathfinderMob mob) {
				mob.getNavigation().moveTo(foot.getX() + 0.5, foot.getY(), foot.getZ() + 0.5, ZFighterEscorts.WALK_SPEED);
			}
			boolean fire = fire(level, foot);
			if (!fire && !w.fireAsked && ward.blockPosition().distSqr(foot) < 36.0) {
				w.fireAsked = true;
				ZFighterTales.tell(player, ward, Component.translatable("escort.jaymospowers.vigil.fire"));
			}
			if (!fire || !level.isDarkOutside()) {
				return null;
			}
			w.climbed = true;
			w.top = top(level, foot);
			w.nextLine = now + VIGIL_LINE_EVERY;
			ZFighterTales.tell(player, ward, Component.translatable("escort.jaymospowers.vigil.climb"));
			return null;
		}
		// climbing (up the stone's side, a step at a time), or sat on top
		if (w.top != null && !w.dawn) {
			climbToward(ward, w.top);
		}
		if (level.isBrightOutside()) {
			if (!w.dawn) {
				w.dawn = true;
				Vec3 at = ward.position().add(0.0, 1.0, 0.0);
				ZFighterScenes.look(player, at, 80);
				ward.setShiftKeyDown(false);
				ward.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				ZFighterTales.tell(player, ward, Component.translatable("escort.jaymospowers.vigil.dawn"));
				level.playSound(null, ward.getX(), ward.getY(), ward.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.NEUTRAL, 1.0F, 1.2F);
				w.nextLine = now + 80;
				return null;
			}
			if (now >= w.nextLine) {
				// down, and back to the yard with you
				ward.setNoGravity(false);
				Vec3 down = Vec3.atBottomCenterOf(foot);
				ward.snapTo(down.x, down.y, down.z, ward.getYRot(), 0.0F);
				w.returning = true;
				if (e.home().isEmpty()) {
					return "done";
				}
			}
			return null;
		}
		// the talk through the night, between the waves
		if (now >= w.nextLine && w.heard < VIGIL_LINES && !w.wobbled) {
			w.nextLine = now + VIGIL_LINE_EVERY;
			ZFighterTales.tell(player, ward, Component.translatable("escort.jaymospowers.vigil.night." + w.heard));
			w.heard++;
			w.awaiting = true;
		}
		// midnight: they wobble
		long time = Math.floorMod(level.getOverworldClockTime(), 24000L);
		if (!w.wobbled && time >= MIDNIGHT && time < 23000L) {
			w.wobbled = true;
			w.wobbleAt = now;
			ward.setShiftKeyDown(true);
			ZFighterTales.tell(player, ward, Component.translatable("escort.jaymospowers.vigil.wobble"));
		}
		if (w.wobbled && !w.steady) {
			ward.setShiftKeyDown(now / 10 % 2 == 0);
			if (now - w.wobbleAt >= WOBBLE_WAIT) {
				ward.setShiftKeyDown(false);
				ward.setNoGravity(false);
				Vec3 down = Vec3.atBottomCenterOf(foot);
				ward.snapTo(down.x, down.y, down.z, ward.getYRot(), 0.0F);
				ZFighterTales.tell(player, ward, Component.translatable("escort.jaymospowers.vigil.gave_up"));
				return "left";
			}
		}
		return null;
	}

	/** Whether the pupil has reached the stone (and from there on walks their own way, back home too). */
	static boolean reached(ServerPlayer player) {
		Walk w = WALKS.get(player.getUUID());
		return w != null && w.reached;
	}

	/** Whether the pupil sits up on the stone through the night (the time the monsters come for them). */
	static boolean sitting(ServerPlayer player) {
		Walk w = WALKS.get(player.getUUID());
		return w != null && w.climbed && !w.dawn && !w.returning;
	}

	/** A lit campfire within {@link #FIRE_NEAR} of the stone's foot. */
	private static boolean fire(ServerLevel level, BlockPos foot) {
		for (BlockPos p : BlockPos.betweenClosed(foot.offset(-FIRE_NEAR, -3, -FIRE_NEAR), foot.offset(FIRE_NEAR, 3, FIRE_NEAR))) {
			BlockState s = level.getBlockState(p);
			if (s.is(BlockTags.CAMPFIRES) && s.getValue(CampfireBlock.LIT)) {
				return true;
			}
		}
		return false;
	}

	/** Where the pupil sits: the top of the tallest column next to the foot (within {@link #CLIMB_MOST}), else the foot. */
	private static Vec3 top(ServerLevel level, BlockPos foot) {
		BlockPos best = foot;
		for (int dx = -2; dx <= 2; dx++) {
			for (int dz = -2; dz <= 2; dz++) {
				BlockPos t = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, foot.offset(dx, 0, dz));
				if (t.getY() > best.getY() && t.getY() - foot.getY() <= CLIMB_MOST) {
					best = t;
				}
			}
		}
		return Vec3.atBottomCenterOf(best);
	}

	private static void climbToward(LivingEntity ward, Vec3 top) {
		if (ward.position().distanceToSqr(top) < 0.3) {
			ward.setDeltaMovement(Vec3.ZERO);
			return;
		}
		ward.setNoGravity(true);
		if (ward instanceof PathfinderMob mob) {
			mob.getNavigation().stop();
		}
		Vec3 to = top.subtract(ward.position());
		Vec3 step = ward.getY() < top.y - 0.1 ? new Vec3(0.0, Math.min(0.5, to.y), 0.0) : to.multiply(1.0, 0.0, 1.0).scale(0.5);
		ward.snapTo(ward.getX() + step.x, ward.getY() + step.y, ward.getZ() + step.z, ward.getYRot(), 0.0F);
		ward.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
	}

	/** E4: back at the yard, the pupil shows the master; he looks at you. */
	private static @Nullable String back(ServerLevel level, ServerPlayer player, LivingEntity ward, ZFighterEscorts.Escort e, Walk w) {
		BlockPos home = e.home().orElse(null);
		if (home == null) {
			return "done";
		}
		if (ward.blockPosition().distSqr(home) > 8.0 * 8.0) {
			ZFighterEscorts.follow(ward, player);
			return null;
		}
		LivingEntity master = null;
		for (LivingEntity m : level.getEntitiesOfClass(LivingEntity.class, new AABB(home).inflate(24.0),
			m -> m.isAlive() && (m.entityTags().contains(ZFighterMasters.TAG) || m.entityTags().contains(ZFighterMasters.DARK_TAG)))) {
			master = m;
		}
		ward.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		ZFighterTales.tell(player, ward, Component.translatable("escort.jaymospowers.vigil.show"));
		if (master != null) {
			if (master instanceof Mob mob) {
				mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
			}
			ZFighterScenes.glance(player, master);
			ZFighterTales.tell(player, master, Component.translatable("escort.jaymospowers.vigil.master"));
		}
		return "done";
	}

	// ---------------------------------------------------------------- the caravan (E5)

	/** A tick of the caravan near its sleeping Giant: the hush, the balking mule, the spilt goods handed back. */
	static void caravan(ServerLevel level, ServerPlayer player, LivingEntity ward, ZFighterEscorts.Escort e, long now) {
		Walk w = walk(player);
		Entity giant = e.giant().map(level::getEntity).orElse(null);
		Entity mule = e.mule().map(level::getEntity).orElse(null);
		boolean asleep = giant instanceof Mob g && g.isNoAi() && g.isAlive();
		double d = giant == null ? Double.MAX_VALUE : ward.distanceTo(giant);
		if (asleep && d <= HUSH) {
			ward.setShiftKeyDown(true);
			if (!w.whispered) {
				w.whispered = true;
				ZFighterKingdoms.say(ward, Component.translatable("escort.jaymospowers.caravan.whisper"), WHISPER, 8.0);
				ZFighterScenes.dread(player);
			}
			if (now % 60 < ZFighterEscorts.CHECK_TICKS) {
				level.playSound(null, giant.getX(), giant.getEyeY(), giant.getZ(), SoundEvents.BEACON_AMBIENT, SoundSource.HOSTILE, 0.6F, 0.5F);
			}
		} else if (w.whispered) {
			ward.setShiftKeyDown(false);
		}
		if (mule instanceof Mob m) {
			if (asleep && d <= BALK && !w.balked) {
				w.balked = true;
				m.setLeashedTo(player, true);
				m.playSound(SoundEvents.MULE_ANGRY, 0.8F, 1.0F);
				ZFighterKingdoms.say(ward, Component.translatable("escort.jaymospowers.caravan.balk"), WHISPER, 8.0);
			} else if (w.balked && (d > HUSH + 5.0 || !asleep) && m.getLeashHolder() == player) {
				m.setLeashedTo(ward, true);
			}
		}
		// what's been spilt, given back
		if (!w.spilled.isEmpty() && player.distanceTo(ward) <= 3.0) {
			int gave = 0;
			for (Map.Entry<Item, Integer> s : w.spilled.entrySet()) {
				if (s.getValue() <= 0) {
					continue;
				}
				int took = ZFighterSideQuests.take(player, BuiltInRegistries.ITEM.getKey(s.getKey()).toString(), s.getValue());
				s.setValue(s.getValue() - took);
				gave += took;
			}
			if (gave > 0) {
				w.returned += gave;
				ward.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				ZFighterTales.tell(player, ward, Component.translatable("escort.jaymospowers.caravan.given_back"));
			}
		}
	}

	/** The Giant woke: the caravan's goods spill across the road. */
	static void woke(Mob giant) {
		if (!(giant.level() instanceof ServerLevel level)) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			ZFighterEscorts.Escort e = player.getAttached(ZFighterEscorts.ESCORT);
			if (e == null || e.giant().isEmpty() || !e.giant().get().equals(giant.getUUID())) {
				continue;
			}
			Walk w = walk(player);
			if (w.spilledOut) {
				return;
			}
			w.spilledOut = true;
			Entity mule = e.mule().map(level::getEntity).orElse(null);
			Entity ward = level.getEntity(e.ward());
			Entity from = mule != null ? mule : ward;
			if (from == null) {
				return;
			}
			RandomSource random = level.getRandom();
			Item[] goods = {Items.WHEAT, Items.LEATHER, Items.STRING, Items.GLASS_BOTTLE, Items.IRON_NUGGET, Items.BREAD};
			for (Item item : goods) {
				int n = 2 + random.nextInt(4);
				w.spilled.merge(item, n, Integer::sum);
				ItemEntity drop = new ItemEntity(level, from.getX(), from.getY() + 1.0, from.getZ(), new ItemStack(item, n));
				drop.setDeltaMovement(random.nextGaussian() * 0.2, 0.3, random.nextGaussian() * 0.2);
				level.addFreshEntity(drop);
			}
			if (ward != null) {
				ZFighterTales.tell(player, ward, Component.translatable("escort.jaymospowers.caravan.spilt"));
			}
			return;
		}
	}

	// ---------------------------------------------------------------- the fallen (E6)

	/** A tick of the search: their ki felt each minute, fading; the signs round them laid when you near. */
	static void fallen(ServerLevel level, ServerPlayer player, LivingEntity ward, ZFighterEscorts.Escort e, long now) {
		Walk w = walk(player);
		if (Carry.isCarried(ward) || player.distanceTo(ward) < 12.0) {
			placeSigns(level, ward, w);
			return;
		}
		feel(player, e, w, now);
		if (player.distanceTo(ward) <= SIGNS_NEAR) {
			placeSigns(level, ward, w);
		}
	}

	private static void feel(ServerPlayer player, ZFighterEscorts.Escort e, Walk w, long now) {
		if (now - w.lastFelt < FEEL_EVERY) {
			return;
		}
		w.lastFelt = now;
		BlockPos spot = e.spot().orElse(null);
		if (spot == null) {
			return;
		}
		float minutes = (now - e.started()) / 1200.0F;
		ZFighterScenes.sense(player, Vec3.atCenterOf(spot), Math.max(FAINTEST, 1.0F - FADE * minutes), false);
	}

	private static void placeSigns(ServerLevel level, LivingEntity ward, Walk w) {
		if (w.signs) {
			return;
		}
		w.signs = true;
		if (w.cause < 0) {
			w.cause = 0;
		}
		RandomSource random = level.getRandom();
		BlockPos at = ward.blockPosition();
		for (int i = 0; i < 14; i++) {
			double angle = random.nextDouble() * Mth.TWO_PI;
			double r = w.cause == 0 ? 2.0 + random.nextDouble() * 3.0 : 1.0 + i * 0.6;
			BlockPos column = w.cause == 0 ? at.offset((int)Math.round(Math.cos(angle) * r), 0, (int)Math.round(Math.sin(angle) * r))
				: at.offset((int)Math.round(Math.cos(i * 0.3) * r), 0, (int)Math.round(Math.sin(i * 0.3) * r));
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column).below();
			BlockState s = level.getBlockState(ground);
			if (s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.DIRT) || s.is(Blocks.PODZOL)) {
				level.setBlockAndUpdate(ground, w.cause == 0 ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.DIRT_PATH.defaultBlockState());
			}
		}
	}

	/** Brought round, they say who did it; a tyrant named waits where they said, to come down when you near. */
	static void broughtRound(ServerPlayer player, LivingEntity ward) {
		Walk w = WALKS.get(player.getUUID());
		int cause = w == null || w.cause < 0 ? 0 : w.cause;
		if (cause == 1) {
			ZFighterTales.tell(player, ward, Component.translatable("escort.jaymospowers.fallen.rival"));
			return;
		}
		RandomSource random = player.getRandom();
		double angle = random.nextDouble() * Mth.TWO_PI;
		int far = TYRANT_MIN + random.nextInt(TYRANT_MAX - TYRANT_MIN + 1);
		BlockPos at = BlockPos.containing(ward.getX() + Math.cos(angle) * far, ward.getY(), ward.getZ() + Math.sin(angle) * far);
		TYRANTS.put(player.getUUID(), at);
		ZFighterTales.tell(player, ward, Component.translatable("escort.jaymospowers.fallen.tyrant", way(ward.blockPosition(), at)));
		ZFighterScenes.sense(player, Vec3.atCenterOf(at), 0.8F, false);
	}

	/** A tyrant a fallen fighter named comes down once you're near where they said. */
	static void tyrants(ServerPlayer player, long now) {
		BlockPos at = TYRANTS.get(player.getUUID());
		if (at == null || ZFighterRaids.ROGUE == null) {
			return;
		}
		ServerLevel level = player.level();
		double d = Math.sqrt(player.blockPosition().distSqr(new BlockPos(at.getX(), player.getBlockY(), at.getZ())));
		if (d > TYRANT_COMES) {
			if (now % FEEL_EVERY < ZFighterEscorts.CHECK_TICKS) {
				ZFighterScenes.sense(player, Vec3.atCenterOf(at), 0.8F, false);
			}
			return;
		}
		TYRANTS.remove(player.getUUID());
		Vec3 land = ground(level, Vec3.atCenterOf(at).add(player.position().subtract(Vec3.atCenterOf(at)).multiply(1.0, 0.0, 1.0).normalize().scale(24.0)));
		ZFighterRogue tyrant = ZFighterRaids.ROGUE.create(level, EntitySpawnReason.EVENT);
		if (tyrant == null) {
			return;
		}
		tyrant.snapTo(land.x, land.y, land.z, player.getYRot() + 180.0F, 0.0F);
		Component name = Component.translatable("entity.jaymospowers.escort.tyrant");
		tyrant.become(ZFighterRogue.TYRANT, name);
		level.addFreshEntity(tyrant);
		tyrant.setTarget(player);
		ZFighterScenes.arrive(player, tyrant, name, ZFighterScenes.Entrance.DROP);
	}

	// ---------------------------------------------------------------- hails, and the end

	/** A hail to the ward (through Jaymo's Kingdoms' wheel): the vigil's answers and its midnight word. True if answered. */
	static boolean hailed(ServerPlayer player, LivingEntity who, String act) {
		ZFighterEscorts.Escort e = player.getAttached(ZFighterEscorts.ESCORT);
		Walk w = WALKS.get(player.getUUID());
		if (e == null || w == null || !e.ward().equals(who.getUUID())) {
			return false;
		}
		boolean warm = switch (act) {
			case "greet", "wave", "compliment", "thank", "encourage", "joke", "defuse", "apologise", "stand_down" -> true;
			default -> false;
		};
		boolean mean = switch (act) {
			case "antagonize", "mock", "rude_gesture", "tease", "laugh" -> true;
			default -> false;
		};
		if (e.variant() == ZFighterEscorts.VIGIL && w.wobbled && !w.steady) {
			if (warm) {
				w.steady = true;
				who.setShiftKeyDown(false);
				ZFighterTales.tell(player, who, Component.translatable("escort.jaymospowers.vigil.steady"));
			} else if (mean) {
				ZFighterTales.tell(player, who, Component.translatable("escort.jaymospowers.vigil.stung"));
			}
			return true;
		}
		if (e.variant() == ZFighterEscorts.VIGIL && w.awaiting) {
			w.awaiting = false;
			ZFighterTales.tell(player, who, Component.translatable("escort.jaymospowers.vigil.answer." + (mean ? "mean" : warm ? "warm" : "plain") + "." + (w.heard - 1)));
			return true;
		}
		if (e.variant() == ZFighterEscorts.COURIER && (warm || mean)) {
			ZFighterTales.tell(player, who, Component.translatable("escort.jaymospowers.courier.hail." + (warm ? "warm" : "mean")));
			return true;
		}
		return false;
	}

	/** The escort is over: the caravan's pay for what came back, the lure taken down; the walk forgotten. */
	static void ended(ServerPlayer player, ZFighterEscorts.Escort e, boolean done, @Nullable LivingEntity ward) {
		Walk w = WALKS.remove(player.getUUID());
		if (w == null) {
			return;
		}
		ServerLevel level = player.level();
		clearLure(level, w);
		for (UUID id : w.lackeys) {
			if (level.getEntity(id) instanceof ZFighterRogue r && r.isNoAi()) {
				r.discard();
			}
		}
		if (done && e.variant() == ZFighterEscorts.CARAVAN && w.returned > 0) {
			int tp = w.returned * TP_PER_PIECE;
			ZFighterTraining.grant(player, tp);
			if (ward != null) {
				ZFighterTales.tell(player, ward, Component.translatable("escort.jaymospowers.caravan.paid", w.returned));
			}
			player.sendOverlayMessage(Component.translatable("jobs.jaymospowers.tp", tp).withStyle(ChatFormatting.GOLD));
		}
	}
}
