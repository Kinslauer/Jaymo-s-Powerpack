package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Townsfolk read what you're doing (Andy, 2026-12-22: "an extensive addition to NPC actions, talk, behavior ... rival the
 * AAA interactions seen in games like GTA6"): the people of a street react to how you carry yourself in it, each by their
 * temper, each line said to you in a bubble you can answer from the hail wheel's Reply, never in chat.
 * <ul>
 * <li><b>Tailing</b>: walk close behind someone for a while and they stop and ask what you want; keep at it and the timid
 * hurry off, the hot-tempered square up, and the rest call a guard's eye onto you. One fond of you just asks if you're
 * walking their way.</li>
 * <li><b>Crowding</b>: stand nose to nose with someone and say nothing, and they step back and say so.</li>
 * <li><b>Hopping about</b>: jump up and down in front of people and the children laugh and hop with you; their elders
 * have a word for it.</li>
 * <li><b>Galloping</b>: ride hard through a town's streets and the people in your way leap aside and shout after you; a
 * guard tells you to walk the horse.</li>
 * <li><b>On fire</b>: burn in front of townsfolk and the bold run over and beat the flames out; the rest shout what to
 * do, and the spiteful enjoy it.</li>
 * <li><b>Dropped goods</b>: drop something and walk off, and an honest soul who saw it runs it back to you. A greedy one
 * pockets it if you aren't looking, and hands it over sheepishly if you come and stare at them.</li>
 * <li><b>Aimed at</b>: hold a drawn bow or a loaded crossbow on someone and their hands go up; the timid bolt, a guard
 * tells you to lower it, and holding it there frightens the street as a swing does ({@link ArmedFright}).</li>
 * <li><b>Hurt</b>: walk about badly hurt and the kind ask after you; one who's fond of you presses bread on you.</li>
 * <li><b>Eating</b>: eat in front of the hungry or a child and they watch every bite, and say so.</li>
 * <li><b>On the furniture</b>: stand on someone's table, workbench or bed and you're told to get down; the one whose
 * bench it is takes it personally.</li>
 * <li><b>Loitering</b>: stand about in one spot for a long while and a passer-by asks if you're waiting for someone; at
 * night a guard asks your business.</li>
 * <li><b>A nod</b>: someone who knows you and likes you nods as you pass.</li>
 * </ul>
 * Cost: each player is looked at every {@link #EVERY} ticks (one box query for the townsfolk near, none when nobody's
 * near), the jumps are counted from two booleans a tick, and dropped things are only searched for with townsfolk in sight.
 */
public final class StreetSense {
	static final String KEY = "street.jaymoskingdoms.";
	/** How often each player is looked at (ticks); how far the street takes notice (blocks). */
	static final int EVERY = 10;
	static final double NOTICE = 12.0;

	// tailing
	static final double TAIL_NEAR = 1.2, TAIL_FAR = 5.0;
	static final int TAIL_TICKS = 20 * 8;
	static final long TAIL_GAP = 20L * 45, TAIL_FORGET = 20L * 120;
	// crowding
	static final double CROWD = 1.4;
	static final int CROWD_TICKS = 20 * 5;
	static final long CROWD_GAP = 20L * 90;
	// hopping
	static final int HOPS = 5, HOP_WINDOW = 20 * 6;
	static final long HOP_GAP = 20L * 120;
	// galloping (blocks a tick, over the ground)
	static final double GALLOP = 0.36, LEAP_RANGE = 3.5;
	static final long GALLOP_GAP = 20L * 20;
	// fire
	static final double FIRE_HELP = 10.0, FIRE_REACH = 2.4;
	static final long FIRE_GAP = 20L * 15;
	// dropped goods
	static final int DROP_MIN_AGE = 40, DROP_MAX_AGE = 20 * 30;
	static final double DROP_LEFT = 6.0, DROP_SEEN = 9.0;
	static final long DROP_GAP = 20L * 120;
	static final int FETCH_TICKS = 20 * 30, KEPT_TICKS = 20 * 20;
	static final String DROP_TAG = "jk_street_drop";
	// aimed at
	static final double AIM_RANGE = 14.0, AIM_COS = 0.985;
	static final int AIM_TICKS = 20, AIM_FRIGHT_TICKS = 20 * 3;
	static final long AIM_GAP = 20L * 30;
	/** How long one who dares you to shoot, or pleads, stays put once you no longer aim at them (ticks). */
	static final int AIM_HOLD = 60;
	// hurt
	static final float HURT_SHARE = 0.4F;
	static final long HURT_GAP = 20L * 90, HURT_GIFT_GAP = 24000L;
	// eating
	static final double EAT_RANGE = 5.0;
	static final long EAT_GAP = 20L * 300, EAT_PLAYER_GAP = 20L * 60;
	// furniture
	static final long FURNITURE_GAP = 20L * 60;
	// loitering
	static final int LOITER_TICKS = 20 * 75;
	static final double LOITER_MOVED = 2.0;
	// a nod
	static final double NOD_RANGE = 3.5;
	static final long NOD_GAP = 20L * 150;

	/** What's being kept track of for one player. */
	private static final class Watch {
		@Nullable UUID tailed;
		int tailTicks;
		@Nullable UUID crowded;
		int crowdTicks;
		boolean wasGround = true;
		double groundY;
		boolean rose;
		int hops;
		long hopsFrom;
		@Nullable Vec3 last;
		@Nullable Vec3 stoodAt;
		int stood;
		boolean loitered;
		@Nullable UUID aimed;
		int aimTicks;
		/** Who stays put while aimed at, having dared them to shoot or pleaded; an aim that strays off them for a moment frees nobody. */
		@Nullable UUID stays;
	}

	/** Someone going after a thing a player dropped: to hand it back, or to keep it. */
	private static final class Fetch {
		final UUID item, player;
		final boolean keeps;
		ItemStack got = ItemStack.EMPTY;
		long until;
		/** (kept) seen with it: they give it up. */
		boolean caught;

		Fetch(UUID item, UUID player, boolean keeps, long until) {
			this.item = item;
			this.player = player;
			this.keeps = keeps;
			this.until = until;
		}
	}

	/** Someone running to a burning player. */
	private record Douse(UUID player, long until) {
	}

	private static final Map<UUID, Watch> WATCHES = new HashMap<>();
	private static final Map<Villager, Fetch> FETCHES = new WeakHashMap<>();
	private static final Map<Villager, Douse> DOUSERS = new WeakHashMap<>();

	private StreetSense() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(StreetSense::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID id = handler.getPlayer().getUUID();
			server.execute(() -> WATCHES.remove(id));
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			WATCHES.clear();
			FETCHES.clear();
			DOUSERS.clear();
		});
	}

	private static void tick(MinecraftServer server) {
		int tick = server.getTickCount();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!Loaded.under(player)) {
				continue;
			}
			if (player.isSpectator() || !player.isAlive() || Downed.isDowned(player)) {
				continue;
			}
			Watch w = WATCHES.computeIfAbsent(player.getUUID(), id -> new Watch());
			hops(player, w);
			if ((tick + player.getId()) % EVERY == 0) {
				look(player, w);
			}
		}
		if (!FETCHES.isEmpty() && tick % 5 == 0) {
			fetches(server);
		}
		if (!DOUSERS.isEmpty() && tick % 5 == 0) {
			dousers(server);
		}
	}

	/** One look at {@code player} and the street round them. */
	private static void look(ServerPlayer player, Watch w) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Vec3 at = player.position();
		Vec3 moved = w.last == null ? Vec3.ZERO : at.subtract(w.last);
		w.last = at;
		List<Villager> near = StreetFolk.near(level, at, NOTICE, player, v -> true);
		if (near.isEmpty()) {
			w.tailed = null;
			w.crowded = null;
			w.aimed = null;
			w.hops = 0;
			w.stood = 0;
			return;
		}
		double speed = Math.sqrt(moved.x * moved.x + moved.z * moved.z) / EVERY;
		if (player.isOnFire() && !player.fireImmune() && !player.hasEffect(MobEffects.FIRE_RESISTANCE) && !player.isInWaterOrRain()) {
			onFire(level, player, near, now);
			return;
		}
		if (player.isPassenger()) {
			if (speed >= GALLOP && player.getVehicle() instanceof LivingEntity && StreetFolk.town(level, player.blockPosition()) != null) {
				gallop(level, player, near, moved, now);
			}
			w.tailed = null;
			w.crowded = null;
			return;
		}
		if (aimed(level, player, w, near, speed, now)) {
			return;
		}
		tail(level, player, w, near, speed, now);
		crowd(level, player, w, near, speed, now);
		if (w.hops >= HOPS) {
			w.hops = 0;
			hopped(level, player, near, now);
		}
		dropped(level, player, near, now);
		hurt(level, player, near, now);
		eating(level, player, near, now);
		furniture(level, player, near, now);
		loiter(level, player, w, near, now);
		nod(level, player, near, speed, now);
	}

	// ---- tailing ------------------------------------------------------------------------------------------------------

	private static void tail(ServerLevel level, ServerPlayer player, Watch w, List<Villager> near, double speed, long now) {
		Villager tailed = null;
		if (speed > 0.03 && !player.isShiftKeyDown()) {
			double best = Double.MAX_VALUE;
			for (Villager v : near) {
				double d = v.distanceTo(player);
				if (d < TAIL_NEAR || d > TAIL_FAR || !v.getNavigation().isInProgress() || StreetFolk.guard(v) || v.isBaby()) {
					continue;
				}
				// (behind them: they walk away from you, and you're not in what they see ahead)
				Vec3 ahead = v.getLookAngle().multiply(1.0, 0.0, 1.0).normalize();
				Vec3 toYou = player.position().subtract(v.position()).multiply(1.0, 0.0, 1.0).normalize();
				if (ahead.dot(toYou) > -0.4) {
					continue;
				}
				if (v.getUUID().equals(w.tailed)) {
					tailed = v;
					break;
				}
				if (d < best) {
					best = d;
					tailed = v;
				}
			}
		}
		if (tailed == null || leads(tailed, player)) {
			w.tailed = null;
			w.tailTicks = 0;
			return;
		}
		if (!tailed.getUUID().equals(w.tailed)) {
			w.tailed = tailed.getUUID();
			w.tailTicks = 0;
		}
		w.tailTicks += EVERY;
		if (w.tailTicks < TAIL_TICKS) {
			return;
		}
		w.tailTicks = 0;
		if (!StreetFolk.due("tail", tailed.getUUID(), player.getUUID(), now, TAIL_GAP)) {
			return;
		}
		StreetFolk.stop(tailed);
		StreetFolk.hold(tailed, 60);
		Component name = Recollections.nameTo(player, tailed);
		if (Bearings.fond(tailed, player)) {
			StreetFolk.tell(level, tailed, player, KEY + "tail.fond", Speech.WHITE, name);
			return;
		}
		// (the second time inside a couple of minutes they've had enough)
		boolean again = StreetFolk.waiting("tail_first", tailed.getUUID(), player.getUUID(), now);
		if (!again) {
			StreetFolk.due("tail_first", tailed.getUUID(), player.getUUID(), now, TAIL_FORGET);
			Chats.emote(level, tailed, Chats.Emote.LIFT);
			StreetFolk.tell(level, tailed, player, KEY + "tail.first", Speech.YELLOW, name);
			Hails.nudge(tailed, player, 0.5F);
			return;
		}
		Temperaments.Temperament t = Temperaments.of(tailed);
		if (t == Temperaments.Temperament.TIMID || t == Temperaments.Temperament.GLOOMY) {
			StreetFolk.tell(level, tailed, player, KEY + "tail.flee", Speech.YELLOW, name);
			StreetFolk.release(tailed);
			StreetFolk.backOff(tailed, player, 14.0, 0.8F);
			Hails.nudge(tailed, player, 1.0F);
		} else if (t == Temperaments.Temperament.HOTHEADED || t == Temperaments.Temperament.PROUD || t == Temperaments.Temperament.BRAVE
			|| t == Temperaments.Temperament.SPITEFUL) {
			Chats.emote(level, tailed, Chats.Emote.POINT);
			StreetFolk.tell(level, tailed, player, KEY + "tail.square", Speech.RED, name);
			Hails.nudge(tailed, player, 2.0F);
		} else {
			StreetFolk.tell(level, tailed, player, KEY + "tail.guard", Speech.YELLOW, name);
			Hails.nudge(tailed, player, 1.0F);
			Villager guard = nearestGuard(level, tailed, player, 24.0);
			if (guard != null) {
				StreetFolk.tell(level, guard, player, KEY + "tail.watch", Speech.YELLOW);
				Hails.nudge(guard, player, 1.0F);
			}
		}
	}

	/** {@code v} is walking with {@code player} of their own accord: family, a follower, a guide, a hand held. */
	private static boolean leads(Villager v, ServerPlayer player) {
		return McaCompat.family(v, player) || player.getUUID().equals(McaCompat.following(v)) || Directions.guiding(v) || HandInHand.held(v)
			|| Admirers.following(v) || PrivateWords.busy(player.getUUID());
	}

	private static @Nullable Villager nearestGuard(ServerLevel level, Entity from, ServerPlayer player, double range) {
		Villager best = null;
		double bestD = range * range;
		for (Villager g : StreetFolk.near(level, from.position(), range, player, StreetFolk::guard)) {
			double d = g.distanceToSqr(from);
			if (d < bestD) {
				bestD = d;
				best = g;
			}
		}
		return best;
	}

	// ---- crowding -----------------------------------------------------------------------------------------------------

	private static void crowd(ServerLevel level, ServerPlayer player, Watch w, List<Villager> near, double speed, long now) {
		Villager crowded = null;
		if (speed < 0.02 && !player.isShiftKeyDown()) {
			Vec3 look = player.getLookAngle();
			for (Villager v : near) {
				if (v.distanceTo(player) > CROWD || v.getNavigation().isInProgress() || v.isBaby() || v.isTrading() || StreetFolk.held(v)
					|| GroundSeats.sitting(v) || McaCompat.family(v, player) || McaCompat.interactingWith(v, player)) {
					continue;
				}
				Vec3 to = v.getEyePosition().subtract(player.getEyePosition()).normalize();
				if (look.dot(to) > 0.8) {
					crowded = v;
					break;
				}
			}
		}
		if (crowded == null) {
			w.crowded = null;
			w.crowdTicks = 0;
			return;
		}
		if (!crowded.getUUID().equals(w.crowded)) {
			w.crowded = crowded.getUUID();
			w.crowdTicks = 0;
		}
		w.crowdTicks += EVERY;
		if (w.crowdTicks < CROWD_TICKS) {
			return;
		}
		w.crowdTicks = 0;
		if (!StreetFolk.due("crowd", crowded.getUUID(), player.getUUID(), now, CROWD_GAP)) {
			return;
		}
		Component name = Recollections.nameTo(player, crowded);
		if (Bearings.fond(crowded, player)) {
			Chats.emote(level, crowded, Chats.Emote.LIFT);
			StreetFolk.tell(level, crowded, player, KEY + "crowd.fond", Speech.WHITE, name);
			return;
		}
		StreetFolk.tell(level, crowded, player, KEY + "crowd", Speech.YELLOW, name);
		StreetFolk.hold(crowded, 40);
		StreetFolk.backOff(crowded, player, 2.5, 0.5F);
		if (StreetFolk.voice(crowded).equals("hard")) {
			Hails.nudge(crowded, player, 0.5F);
		}
	}

	// ---- hopping about ------------------------------------------------------------------------------------------------

	/** Counts {@code player}'s jumps: off the ground and up most of a block, each time. */
	private static void hops(ServerPlayer player, Watch w) {
		boolean ground = player.onGround();
		if (ground) {
			w.groundY = player.getY();
			w.rose = false;
		} else if (w.wasGround) {
			w.rose = false;
		} else if (!w.rose && player.getY() - w.groundY > 0.9 && !player.isPassenger() && !player.isFallFlying() && !player.isInWater()
			&& !player.onClimbable() && !player.getAbilities().flying) {
			w.rose = true;
			long now = player.level().getGameTime();
			if (now - w.hopsFrom > HOP_WINDOW) {
				w.hopsFrom = now;
				w.hops = 0;
			}
			w.hops++;
		}
		w.wasGround = ground;
	}

	private static void hopped(ServerLevel level, ServerPlayer player, List<Villager> near, long now) {
		if (!StreetFolk.due("hop", player.getUUID(), null, now, HOP_GAP)) {
			return;
		}
		Villager speaker = null;
		for (Villager v : near) {
			if (v.distanceTo(player) > 8.0 || !StreetFolk.sees(v, player)) {
				continue;
			}
			StreetFolk.face(v, player, 80);
			if (v.isBaby()) {
				// (the children think it's a fine game)
				Chats.emote(level, v, Chats.Emote.LAUGH);
				v.getJumpControl().jump();
				Opinions.laughed(v, player);
				if (speaker == null || !speaker.isBaby()) {
					speaker = v;
				}
			} else if (speaker == null && !StreetFolk.guard(v)) {
				speaker = v;
			}
		}
		if (speaker != null) {
			if (!speaker.isBaby() && Temperaments.is(speaker, Temperaments.Temperament.CHEERFUL)) {
				Chats.emote(level, speaker, Chats.Emote.LAUGH);
				Opinions.laughed(speaker, player);
			}
			StreetFolk.tell(level, speaker, player, KEY + "hop", Speech.WHITE, Recollections.nameTo(player, speaker));
		}
	}

	// ---- galloping ----------------------------------------------------------------------------------------------------

	private static void gallop(ServerLevel level, ServerPlayer player, List<Villager> near, Vec3 moved, long now) {
		Vec3 dir = moved.multiply(1.0, 0.0, 1.0).normalize();
		Villager shouter = null;
		for (Villager v : near) {
			Vec3 to = v.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
			double ahead = to.dot(dir);
			if (ahead < 0.0 || ahead > LEAP_RANGE * 2 || v.isPassenger() || GroundSeats.sitting(v)) {
				continue;
			}
			// (how far off the line you're riding they stand)
			Vec3 off = to.subtract(dir.scale(ahead));
			if (off.length() > 1.6 || !StreetFolk.due("leap", v.getUUID(), null, now, 100L)) {
				continue;
			}
			Vec3 side = off.lengthSqr() < 1.0E-3 ? new Vec3(-dir.z, 0.0, dir.x) : off.normalize();
			v.push(side.x * 0.55, 0.28, side.z * 0.55);
			v.needsSync = true;
			StreetFolk.stop(v);
			StreetFolk.hold(v, 50);
			StreetFolk.face(v, player, 60);
			Chats.emote(level, v, Chats.Emote.GASP);
			if (shouter == null && !v.isBaby()) {
				shouter = v;
			}
		}
		if (shouter == null || !StreetFolk.due("gallop", player.getUUID(), null, now, GALLOP_GAP)) {
			return;
		}
		StreetFolk.tell(level, shouter, player, KEY + "gallop", Speech.YELLOW);
		Hails.nudge(shouter, player, 1.0F);
		Villager guard = nearestGuard(level, player, player, 16.0);
		if (guard != null && guard != shouter) {
			Chats.emote(level, guard, Chats.Emote.POINT);
			StreetFolk.tell(level, guard, player, KEY + "gallop.guard", Speech.YELLOW);
			Hails.nudge(guard, player, 0.5F);
		}
	}

	// ---- on fire ------------------------------------------------------------------------------------------------------

	private static void onFire(ServerLevel level, ServerPlayer player, List<Villager> near, long now) {
		for (Douse d : DOUSERS.values()) {
			if (d.player.equals(player.getUUID())) {
				return;
			}
		}
		if (!StreetFolk.due("fire", player.getUUID(), null, now, FIRE_GAP)) {
			return;
		}
		Villager helper = null, shouter = null;
		double best = FIRE_HELP * FIRE_HELP;
		for (Villager v : near) {
			if (!StreetFolk.sees(v, player)) {
				continue;
			}
			Temperaments.Temperament t = Temperaments.of(v);
			boolean helps = !v.isBaby() && t != Temperaments.Temperament.TIMID && t != Temperaments.Temperament.GLOOMY
				&& t != Temperaments.Temperament.SPITEFUL && !Bearings.cold(v, player) && StreetFolk.free(v, player);
			double d = v.distanceToSqr(player);
			if (helps && d < best) {
				best = d;
				helper = v;
			} else if (shouter == null) {
				shouter = v;
			}
		}
		if (helper != null) {
			DOUSERS.put(helper, new Douse(player.getUUID(), now + 20L * 8));
			StreetFolk.hold(helper, 20 * 8);
			Speech.urgent(level, helper, StreetFolk.line(KEY + "fire.coming", helper), Speech.RED, StreetFolk.SAY_RANGE, CutTalks.Cause.FIRE);
		}
		if (shouter != null) {
			StreetFolk.face(shouter, player, 80);
			boolean jeers = Temperaments.is(shouter, Temperaments.Temperament.SPITEFUL) || Bearings.cold(shouter, player);
			Chats.emote(level, shouter, jeers ? Chats.Emote.LAUGH : Chats.Emote.GASP);
			Speech.sayTo(level, shouter, player, jeers ? Component.translatable(KEY + "fire.jeer." + shouter.getRandom().nextInt(3))
				: StreetFolk.line(KEY + "fire.shout", shouter), jeers ? Speech.YELLOW : Speech.RED);
		}
	}

	private static void dousers(MinecraftServer server) {
		for (Iterator<Map.Entry<Villager, Douse>> it = DOUSERS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Villager, Douse> e = it.next();
			Villager v = e.getKey();
			Douse d = e.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(d.player);
			if (!(v.level() instanceof ServerLevel level) || player == null || player.level() != level || !v.isAlive() || level.getGameTime() > d.until
				|| !StreetFolk.aware(v, null)) {
				StreetFolk.release(v);
				it.remove();
				continue;
			}
			if (!player.isOnFire()) {
				// (out by itself, or by water, before they got there)
				StreetFolk.release(v);
				it.remove();
				StreetFolk.tell(level, v, player, KEY + "fire.out", Speech.WHITE, Recollections.nameTo(player, v));
				continue;
			}
			if (v.distanceTo(player) <= FIRE_REACH) {
				it.remove();
				StreetFolk.release(v);
				StreetFolk.stop(v);
				player.clearFire();
				v.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.NEUTRAL, 0.7F, 1.1F);
				level.sendParticles(ParticleTypes.SMOKE, player.getX(), player.getY() + 1.0, player.getZ(), 10, 0.3, 0.5, 0.3, 0.01);
				StreetFolk.tell(level, v, player, KEY + "fire.doused", Speech.WHITE, Recollections.nameTo(player, v));
				continue;
			}
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			v.getNavigation().moveTo(player, 1.0);
		}
	}

	// ---- dropped goods ------------------------------------------------------------------------------------------------

	private static void dropped(ServerLevel level, ServerPlayer player, List<Villager> near, long now) {
		if (StreetFolk.waiting("drop", player.getUUID(), null, now)) {
			return;
		}
		List<ItemEntity> mine = level.getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(NOTICE + 4.0),
			e -> e.isAlive() && e.getOwner() == player && !e.entityTags().contains(DROP_TAG));
		if (mine.isEmpty()) {
			return;
		}
		if (mine.size() > 2) {
			// (emptying a pack on the ground isn't losing something: nobody runs after you with it)
			for (ItemEntity e : mine) {
				e.addTag(DROP_TAG);
			}
			return;
		}
		for (ItemEntity item : mine) {
			if (item.getAge() < DROP_MIN_AGE || item.getItem().getItem() instanceof BlockItem) {
				continue;
			}
			if (item.getAge() > DROP_MAX_AGE) {
				item.addTag(DROP_TAG);
				continue;
			}
			if (item.distanceTo(player) < DROP_LEFT) {
				continue;
			}
			Villager finder = null;
			double best = DROP_SEEN * DROP_SEEN;
			for (Villager v : near) {
				double d = v.distanceToSqr(item);
				if (d < best && !StreetFolk.guard(v) && !FETCHES.containsKey(v) && StreetFolk.free(v, player) && StreetFolk.sees(v, item)) {
					best = d;
					finder = v;
				}
			}
			if (finder == null) {
				continue;
			}
			item.addTag(DROP_TAG);
			StreetFolk.due("drop", player.getUUID(), null, now, DROP_GAP);
			Temperaments.Temperament t = Temperaments.of(finder);
			boolean keeps = !finder.isBaby() && !Bearings.fond(finder, player) && (t == Temperaments.Temperament.GREEDY || t == Temperaments.Temperament.SPITEFUL
				|| t == Temperaments.Temperament.SUSPICIOUS && finder.getRandom().nextBoolean()) && !looksAt(player, finder);
			FETCHES.put(finder, new Fetch(item.getUUID(), player.getUUID(), keeps, now + FETCH_TICKS));
			StreetFolk.hold(finder, FETCH_TICKS);
			StreetFolk.face(finder, item, 40);
			return;
		}
	}

	private static boolean looksAt(ServerPlayer player, Entity at) {
		Vec3 to = at.getEyePosition().subtract(player.getEyePosition()).normalize();
		return player.getLookAngle().dot(to) > 0.6 && player.hasLineOfSight(at);
	}

	private static void fetches(MinecraftServer server) {
		for (Iterator<Map.Entry<Villager, Fetch>> it = FETCHES.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Villager, Fetch> e = it.next();
			Villager v = e.getKey();
			Fetch f = e.getValue();
			if (!(v.level() instanceof ServerLevel level) || !v.isAlive() || !StreetFolk.aware(v, null)) {
				giveUp(v, f);
				it.remove();
				continue;
			}
			long now = level.getGameTime();
			ServerPlayer player = server.getPlayerList().getPlayer(f.player);
			if (f.got.isEmpty()) {
				// (on their way to where it lies)
				if (!(level.getEntity(f.item) instanceof ItemEntity item) || !item.isAlive() || now > f.until) {
					StreetFolk.release(v);
					it.remove();
					continue;
				}
				if (v.distanceTo(item) <= 1.8) {
					f.got = item.getItem().copy();
					item.discard();
					v.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
					level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.5F, 1.1F);
					f.until = now + (f.keeps ? KEPT_TICKS : FETCH_TICKS);
					StreetFolk.hold(v, f.keeps ? KEPT_TICKS : FETCH_TICKS);
					if (f.keeps && player != null) {
						Speech.mutter(level, v, player, StreetFolk.line(KEY + "drop.kept", v, f.got.getHoverName()), StreetFolk.MILD, 8.0);
					} else if (player != null && player.level() == level) {
						Speech.sayTo(level, v, player, StreetFolk.line(KEY + "drop.call", v, Recollections.nameTo(player, v)), Speech.WHITE);
					}
				} else {
					v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
					v.getNavigation().moveTo(item, 0.7);
				}
				continue;
			}
			if (player == null || player.level() != level || !player.isAlive()) {
				giveUp(v, f);
				it.remove();
				continue;
			}
			if (f.keeps) {
				// (they have it: it's theirs unless you come and look them in the eye before they're off with it)
				if (v.distanceTo(player) <= 3.5 && looksAt(player, v)) {
					it.remove();
					StreetFolk.release(v);
					StreetFolk.stop(v);
					hand(level, v, player, f.got);
					Chats.emote(level, v, Chats.Emote.RUB_HEAD);
					StreetFolk.tell(level, v, player, KEY + "drop.caught", Speech.YELLOW, f.got.getHoverName());
					Bearings.move(v, player, 0, 1, 0);
				} else if (now > f.until) {
					it.remove();
					StreetFolk.release(v);
					stow(v, f.got);
				}
				continue;
			}
			if (v.distanceTo(player) <= 2.6) {
				it.remove();
				StreetFolk.release(v);
				StreetFolk.stop(v);
				hand(level, v, player, f.got);
				StreetFolk.tell(level, v, player, KEY + "drop.back", Speech.WHITE, f.got.getHoverName(), Recollections.nameTo(player, v));
				continue;
			}
			if (now > f.until) {
				// (couldn't catch you up: it's left where they stand, yours still)
				giveUp(v, f);
				it.remove();
				continue;
			}
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			v.getNavigation().moveTo(player, 0.85);
		}
	}

	/** {@code v} hands {@code stack} to {@code player}: into their pack, or at their feet when it's full. */
	private static void hand(ServerLevel level, Villager v, ServerPlayer player, ItemStack stack) {
		v.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		ItemStack given = stack.copy();
		if (!player.getInventory().add(given) && !given.isEmpty()) {
			player.drop(given, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.5F, 1.0F);
	}

	/** What {@code v} picked up is set down where they are (never lost), and they're let go. */
	private static void giveUp(Villager v, Fetch f) {
		StreetFolk.release(v);
		if (!f.got.isEmpty() && v.level() instanceof ServerLevel level) {
			ItemEntity back = new ItemEntity(level, v.getX(), v.getY() + 0.5, v.getZ(), f.got.copy());
			back.addTag(DROP_TAG);
			level.addFreshEntity(back);
			f.got = ItemStack.EMPTY;
		}
	}

	/** A kept thing goes into {@code v}'s own pockets (where a pickpocket could find it again), else at their feet. */
	private static void stow(Villager v, ItemStack stack) {
		ItemStack left = v instanceof InventoryCarrier carrier ? carrier.getInventory().addItem(stack.copy()) : stack.copy();
		if (!left.isEmpty() && v.level() instanceof ServerLevel level) {
			ItemEntity back = new ItemEntity(level, v.getX(), v.getY() + 0.5, v.getZ(), left);
			back.addTag(DROP_TAG);
			level.addFreshEntity(back);
		}
	}

	// ---- aimed at -----------------------------------------------------------------------------------------------------

	/** Whether {@code player} has a drawn bow up, or stands still with a loaded crossbow levelled. */
	private static boolean aiming(ServerPlayer player, double speed) {
		if (player.isUsingItem() && player.getUseItem().getItem() instanceof BowItem) {
			return true;
		}
		ItemStack held = player.getMainHandItem();
		return speed < 0.02 && held.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(held) && Math.abs(player.getXRot()) < 30.0F;
	}

	private static boolean aimed(ServerLevel level, ServerPlayer player, Watch w, List<Villager> near, double speed, long now) {
		if (!aiming(player, speed)) {
			w.aimed = null;
			w.aimTicks = 0;
			return false;
		}
		Vec3 look = player.getLookAngle();
		Villager target = null;
		double best = AIM_COS;
		for (Villager v : near) {
			Vec3 to = v.getEyePosition().subtract(player.getEyePosition());
			if (to.lengthSqr() > AIM_RANGE * AIM_RANGE) {
				continue;
			}
			double dot = look.dot(to.normalize());
			if (dot > best && player.hasLineOfSight(v)) {
				best = dot;
				target = v;
			}
		}
		if (target == null) {
			w.aimed = null;
			w.aimTicks = 0;
			return false;
		}
		if (!target.getUUID().equals(w.aimed)) {
			w.aimed = target.getUUID();
			w.aimTicks = 0;
		}
		w.aimTicks += EVERY;
		if (w.aimTicks == AIM_FRIGHT_TICKS) {
			// (held on them: the street takes it as it takes a swing)
			ArmedFright.swung(player);
		}
		if (target.getUUID().equals(w.stays)) {
			StreetFolk.stop(target);
			StreetFolk.hold(target, AIM_HOLD);
		}
		if (w.aimTicks < AIM_TICKS || !StreetFolk.due("aim", target.getUUID(), player.getUUID(), now, AIM_GAP)) {
			return true;
		}
		StreetFolk.stop(target);
		Component name = Recollections.nameTo(player, target);
		if (StreetFolk.guard(target)) {
			Chats.emote(level, target, Chats.Emote.POINT);
			StreetFolk.tell(level, target, player, KEY + "aim.guard", Speech.RED, name);
			Hails.nudge(target, player, 2.0F);
			return true;
		}
		Temperaments.Temperament t = Temperaments.of(target);
		if (target.isBaby() || t == Temperaments.Temperament.TIMID) {
			Chats.emote(level, target, Chats.Emote.GASP);
			StreetFolk.tell(level, target, player, KEY + "aim.flee", Speech.RED, name);
			StreetFolk.backOff(target, player, 14.0, 0.9F);
		} else if (t == Temperaments.Temperament.BRAVE || t == Temperaments.Temperament.HOTHEADED || t == Temperaments.Temperament.PROUD) {
			Chats.emote(level, target, Chats.Emote.FOLD);
			StreetFolk.hold(target, AIM_HOLD);
			w.stays = target.getUUID();
			StreetFolk.tell(level, target, player, KEY + "aim.dare", Speech.RED, name);
		} else {
			Chats.emote(level, target, Chats.Emote.PLEAD);
			StreetFolk.hold(target, AIM_HOLD);
			w.stays = target.getUUID();
			StreetFolk.tell(level, target, player, KEY + "aim", Speech.RED, name);
		}
		Hails.nudge(target, player, 1.5F);
		Opinions.move(target, player, 1, 0);
		return true;
	}

	// ---- hurt ---------------------------------------------------------------------------------------------------------

	private static void hurt(ServerLevel level, ServerPlayer player, List<Villager> near, long now) {
		if (player.getHealth() > player.getMaxHealth() * HURT_SHARE || player.hurtTime > 0 || Approaches.fighting(player)
			|| StreetFolk.waiting("hurt", player.getUUID(), null, now)) {
			return;
		}
		for (Villager v : near) {
			if (v.isBaby() || v.distanceTo(player) > 6.0 || !StreetFolk.free(v, player) || !StreetFolk.sees(v, player)) {
				continue;
			}
			Temperaments.Temperament t = Temperaments.of(v);
			boolean fond = Bearings.fond(v, player) || McaCompat.family(v, player);
			boolean cares = fond || t == Temperaments.Temperament.KINDHEARTED || t == Temperaments.Temperament.DEVOUT
				|| t == Temperaments.Temperament.CHEERFUL || t == Temperaments.Temperament.DUTIFUL;
			if (!cares || Bearings.cold(v, player)) {
				continue;
			}
			StreetFolk.due("hurt", player.getUUID(), null, now, HURT_GAP);
			StreetFolk.stop(v);
			StreetFolk.hold(v, 60);
			Chats.emote(level, v, Chats.Emote.GASP);
			Component name = Recollections.nameTo(player, v);
			if ((fond || t == Temperaments.Temperament.KINDHEARTED) && StreetFolk.due("hurt_gift", v.getUUID(), player.getUUID(), now, HURT_GIFT_GAP)) {
				StreetFolk.tell(level, v, player, KEY + "hurt.gift", Speech.WHITE, name);
				BehaviorUtils.throwItem(v, new ItemStack(Items.BREAD), player.position());
			} else {
				StreetFolk.tell(level, v, player, KEY + "hurt", Speech.WHITE, name);
			}
			return;
		}
	}

	// ---- eating -------------------------------------------------------------------------------------------------------

	private static void eating(ServerLevel level, ServerPlayer player, List<Villager> near, long now) {
		if (!player.isUsingItem() || !player.getUseItem().has(DataComponents.FOOD) || StreetFolk.waiting("eat", player.getUUID(), null, now)) {
			return;
		}
		for (Villager v : near) {
			if (v.distanceTo(player) > EAT_RANGE || StreetFolk.guard(v) || !StreetFolk.sees(v, player)) {
				continue;
			}
			boolean hungry = Needs.pressing(v) == Needs.Need.HUNGER;
			if (!hungry && !(v.isBaby() && v.getRandom().nextInt(3) == 0)) {
				continue;
			}
			if (!StreetFolk.due("eat", v.getUUID(), player.getUUID(), now, EAT_GAP)) {
				continue;
			}
			StreetFolk.due("eat", player.getUUID(), null, now, EAT_PLAYER_GAP);
			StreetFolk.tell(level, v, player, KEY + "eat", StreetFolk.MILD, player.getUseItem().getHoverName(), Recollections.nameTo(player, v));
			return;
		}
	}

	// ---- on the furniture ---------------------------------------------------------------------------------------------

	private static void furniture(ServerLevel level, ServerPlayer player, List<Villager> near, long now) {
		if (!player.onGround() || StreetFolk.waiting("furniture", player.getUUID(), null, now)) {
			return;
		}
		BlockPos under = player.getOnPos();
		BlockState state = level.getBlockState(under);
		boolean bed = state.getBlock() instanceof BedBlock;
		if (!bed && !Tables.isTable(level, under) && PoiTypes.forState(state).isEmpty()) {
			return;
		}
		if (StreetFolk.town(level, under) == null) {
			return;
		}
		Villager speaker = null;
		boolean own = false;
		for (Villager v : near) {
			if (v.isBaby() || v.distanceTo(player) > 8.0 || !StreetFolk.sees(v, player)) {
				continue;
			}
			boolean theirs = v.getBrain().getMemory(MemoryModuleType.JOB_SITE).map(g -> g.pos().equals(under)).orElse(false)
				|| v.getBrain().getMemory(MemoryModuleType.HOME).map(g -> g.pos().closerThan(under, 1.5)).orElse(false);
			if (theirs || speaker == null) {
				speaker = v;
				own = theirs;
				if (theirs) {
					break;
				}
			}
		}
		if (speaker == null) {
			return;
		}
		StreetFolk.due("furniture", player.getUUID(), null, now, FURNITURE_GAP);
		Chats.emote(level, speaker, Chats.Emote.POINT);
		StreetFolk.tell(level, speaker, player, KEY + (own ? "furniture.own" : "furniture"), Speech.YELLOW, state.getBlock().getName(),
			Recollections.nameTo(player, speaker));
		Hails.nudge(speaker, player, own ? 1.5F : 0.5F);
	}

	// ---- loitering ----------------------------------------------------------------------------------------------------

	private static void loiter(ServerLevel level, ServerPlayer player, Watch w, List<Villager> near, long now) {
		Vec3 at = player.position();
		if (w.stoodAt == null || w.stoodAt.distanceToSqr(at) > LOITER_MOVED * LOITER_MOVED || player.isSleeping() || player.isShiftKeyDown()
			|| player.isUsingItem()) {
			w.stoodAt = at;
			w.stood = 0;
			w.loitered = false;
			return;
		}
		w.stood += EVERY;
		if (w.loitered || w.stood < LOITER_TICKS || !level.canSeeSky(player.blockPosition().above()) || StreetFolk.town(level, player.blockPosition()) == null) {
			return;
		}
		boolean night = level.getOverworldClockTime() % 24000L >= 13000L;
		for (Villager v : near) {
			if (v.isBaby() || v.distanceTo(player) > 7.0 || StreetFolk.guard(v) != night || !StreetFolk.sees(v, player)
				|| !night && !StreetFolk.free(v, player)) {
				continue;
			}
			w.loitered = true;
			StreetFolk.tell(level, v, player, KEY + (night ? "loiter.guard" : "loiter"), night ? Speech.YELLOW : Speech.WHITE, Recollections.nameTo(player, v));
			return;
		}
	}

	// ---- a nod --------------------------------------------------------------------------------------------------------

	private static void nod(ServerLevel level, ServerPlayer player, List<Villager> near, double speed, long now) {
		if (speed < 0.03) {
			return;
		}
		for (Villager v : near) {
			if (v.distanceTo(player) > NOD_RANGE || !v.getNavigation().isInProgress() || !Bearings.fond(v, player) || !StreetFolk.sees(v, player)
				|| !StreetFolk.due("nod", v.getUUID(), player.getUUID(), now, NOD_GAP)) {
				continue;
			}
			StreetFolk.face(v, player, 30);
			Chats.emote(level, v, Chats.Emote.NOD);
			return;
		}
	}

	/** (For the other street-life systems) {@code v} is on one of this class's errands: fetching a dropped thing or running to a fire. */
	static boolean busy(Villager v) {
		return FETCHES.containsKey(v) || DOUSERS.containsKey(v);
	}

	/** (Tests) How many are after dropped things just now. */
	static int fetching() {
		return FETCHES.size();
	}

	static List<Villager> fetchers() {
		return new ArrayList<>(FETCHES.keySet());
	}
}
