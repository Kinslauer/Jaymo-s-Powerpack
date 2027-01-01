package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Things happen in the street (Andy, 2026-12-22: "an extensive addition to NPC actions, talk, behavior ... rival the AAA
 * interactions seen in games like GTA6"). Now and then, with a player in a town, one of its own people (never a spawned
 * stand-in) starts something the rest of the street takes notice of, and that you can walk past or walk into:
 * <ul>
 * <li><b>A busker</b>: someone with the time for it stops and plays. Passers-by gather in a ring and clap at the end,
 * and a coin or two goes their way. Drop a coin at their feet and they thank you by name and play you a flourish; stand
 * and listen to the end without paying and the sharper ones say so.</li>
 * <li><b>An escaped hen</b>: a farmer's or butcher's hen gets loose and they chase it down the street shouting, the
 * children joining in. Grab it (use it) and they come puffing up to thank you with eggs; kill it and you've made an
 * enemy; leave it and they catch it themselves, or lose it.</li>
 * <li><b>A soapbox</b>: when the town has a real trouble ({@link TownTroubles}) someone hot enough about it stands up
 * and says so, to nods and shaken heads. Stay to the end and they put it to you: stand with them (and they'll tell you
 * what needs doing, {@link LifeTalks}'s trouble talk), tell them to mind their tongue, or leave it.</li>
 * <li><b>The night's last drinker</b>: after dark someone weaves home singing; they take you for an old friend, get your
 * name wrong, and tell you what the town really says of you ({@link Deeds#gossip}) before a guard sends them home.</li>
 * <li><b>Hawkers</b>: a tradesperson at their work calls their real trade's wares to you as you walk by.</li>
 * </ul>
 * One scene at a time in a town, at most {@link #MOST} in the world, some minutes apart ({@link #GAP}); nothing starts with
 * nobody near, and everything is let go when it ends. Cost: towns with players are considered every {@link #THINK} ticks;
 * a running scene steps every {@link #STEP} ticks.
 */
public final class StreetScenes {
	static final String KEY = "street_scene.jaymoskingdoms.";
	static final int THINK = 40, STEP = 5, MOST = 3;
	/** Between scenes in one town (ticks), and up to this much more; the chance a town with a player starts one when it may. */
	static final int GAP = 20 * 60 * 6, GAP_MORE = 20 * 60 * 6, FIRST = 20 * 90;
	static final int START_ODDS = 3;
	/** How far from a player a scene's star is looked for, and no nearer than this (blocks). */
	static final double STAR_RANGE = 22.0, STAR_NEAREST = 4.0;
	static final long DAY_FROM = 2500L, DAY_TO = 11500L, NIGHT_FROM = 13000L, NIGHT_TO = 17500L;
	/** The ring of listeners: how many, how far they come from, how far off they stand. */
	static final int RING = 5;
	static final double RING_FROM = 12.0, RING_AT = 3.0;
	static final int BUSK_TICKS = 20 * 50, NOTE_EVERY = 5, HEN_TICKS = 20 * 70, SOAP_BEAT = 20 * 6, DRUNK_TICKS = 20 * 70;
	static final String HEN_TAG = "jk_street_hen";
	/** A watcher who stayed this long (ticks) heard it out. */
	static final int HEARD_OUT = 20 * 15;
	/** Hawkers: how near you pass, how often one calls to you, and how often anyone does. */
	static final double HAWK_RANGE = 6.0;
	static final long HAWK_GAP = 20L * 240, HAWK_PLAYER_GAP = 20L * 45;
	static final Set<String> HAWKED = Set.of("farmer", "fisherman", "shepherd", "fletcher", "librarian", "cartographer", "cleric", "armorer",
		"weaponsmith", "toolsmith", "butcher", "leatherworker", "mason");
	/** A little tune in a five-note scale (semitones above the note block's low F sharp), and its flourish. */
	static final int[] TUNE = { 6, 9, 11, 13, 16, 13, 11, 9, 6, 9, 13, 11, 9, 6, 4, 6, 9, 11, 13, 16, 18, 16, 13, 11, 13, 9, 11, 6, -1, -1 };
	static final int[] FLOURISH = { 6, 9, 13, 18, 21, 18, 21, 23 };

	enum Kind { BUSKER, HEN, SOAPBOX, DRUNK }

	private static final class Scene {
		final Kind kind;
		final Villager star;
		final int faction;
		final long started;
		long until, next;
		int beat;
		final int tint;
		final List<Villager> ring = new ArrayList<>();
		/** Players watching, and for how long (ticks). */
		final Map<UUID, Integer> watched = new HashMap<>();
		final Set<UUID> tipped = new HashSet<>();
		int flourish = -1;
		@Nullable Chicken hen;
		@Nullable UUID catcher;
		@Nullable String trouble;
		boolean asked, greeted, moved;
		final List<Villager> chasers = new ArrayList<>();

		Scene(Kind kind, Villager star, int faction, long now, int ticks, int tint) {
			this.kind = kind;
			this.star = star;
			this.faction = faction;
			this.started = now;
			this.until = now + ticks;
			this.next = now;
			this.tint = tint;
		}
	}

	private static final List<Scene> SCENES = new ArrayList<>();
	/** Town → when its next scene may start (game time). */
	private static final Map<Integer, Long> NEXT = new HashMap<>();

	private StreetScenes() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(StreetScenes::tick);
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> world.isClientSide() || !(entity instanceof Chicken hen)
			|| !hen.entityTags().contains(HEN_TAG) || !(player instanceof ServerPlayer sp) ? InteractionResult.PASS : caught(sp, hen));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SCENES.clear();
			NEXT.clear();
		});
	}

	/** Whether {@code v} is the star of a scene, or stood in its ring. */
	static boolean in(Villager v) {
		for (Scene s : SCENES) {
			if (s.star == v || s.ring.contains(v) || s.chasers.contains(v)) {
				return true;
			}
		}
		return false;
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		int tick = server.getTickCount();
		if (tick % THINK == 0) {
			think(level);
		}
		if (SCENES.isEmpty() || tick % STEP != 0) {
			return;
		}
		long now = level.getGameTime();
		for (Iterator<Scene> it = SCENES.iterator(); it.hasNext();) {
			Scene s = it.next();
			boolean over = !s.star.isAlive() || s.star.isRemoved() || s.star.level() != level || !StreetFolk.aware(s.star, null) || now >= s.until
				|| level.getNearestPlayer(s.star, 48.0) == null;
			if (!over) {
				over = switch (s.kind) {
					case BUSKER -> busk(level, s, now);
					case HEN -> hen(level, s, now);
					case SOAPBOX -> soapbox(level, s, now);
					case DRUNK -> drunk(level, s, now);
				};
			}
			if (over) {
				end(level, s, now);
				it.remove();
			}
		}
	}

	// ---- starting -----------------------------------------------------------------------------------------------------

	private static void think(ServerLevel level) {
		long now = level.getGameTime();
		long time = level.getOverworldClockTime() % 24000L;
		boolean day = time >= DAY_FROM && time <= DAY_TO, night = time >= NIGHT_FROM && time <= NIGHT_TO;
		RandomSource random = level.getRandom();
		for (ServerPlayer player : level.players()) {
			if (!Loaded.under(player)) {
				continue;
			}
			if (player.isSpectator() || !player.isAlive()) {
				continue;
			}
			hawk(level, player, time, now);
			if (!day && !night || SCENES.size() >= MOST) {
				continue;
			}
			Faction f = StreetFolk.town(level, player.blockPosition());
			if (f == null) {
				continue;
			}
			Long next = NEXT.get(f.id());
			if (next == null) {
				// (not the moment you walk in)
				NEXT.put(f.id(), now + FIRST + random.nextInt(FIRST));
				continue;
			}
			if (now < next) {
				continue;
			}
			if (random.nextInt(START_ODDS) != 0 || level.isRaining() || Festivals.keeping(level, f) || MoonFestival.keeping(f)) {
				NEXT.put(f.id(), now + 20L * 30);
				continue;
			}
			List<String> troubles = TownTroubles.of(level.getServer(), f.id());
			List<Kind> kinds = new ArrayList<>();
			if (night) {
				kinds.add(Kind.DRUNK);
			} else {
				kinds.add(Kind.BUSKER);
				kinds.add(Kind.HEN);
				if (!troubles.isEmpty()) {
					kinds.add(Kind.SOAPBOX);
					kinds.add(Kind.SOAPBOX);
				}
			}
			Kind kind = kinds.get(random.nextInt(kinds.size()));
			Villager star = star(level, player, kind, time);
			if (star == null) {
				NEXT.put(f.id(), now + 20L * 30);
				continue;
			}
			NEXT.put(f.id(), now + GAP + random.nextInt(GAP_MORE));
			start(level, new Scene(kind, star, f.id(), now, switch (kind) {
				case BUSKER -> BUSK_TICKS;
				case HEN -> HEN_TICKS;
				case SOAPBOX -> SOAP_BEAT * 6;
				case DRUNK -> DRUNK_TICKS;
			}, Chats.colour(random)), troubles);
		}
	}

	private static @Nullable Villager star(ServerLevel level, ServerPlayer player, Kind kind, long time) {
		Villager best = null;
		double bestD = Double.MAX_VALUE;
		for (Villager v : StreetFolk.near(level, player.position(), STAR_RANGE, player, v -> !v.isBaby() && !StreetFolk.guard(v))) {
			double d = v.distanceToSqr(player);
			if (d < STAR_NEAREST * STAR_NEAREST || d >= bestD || !level.canSeeSky(v.blockPosition().above()) || !StreetFolk.free(v, player) || in(v)) {
				continue;
			}
			Temperaments.Temperament t = Temperaments.of(v);
			String job = BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value()).getPath();
			boolean fits = switch (kind) {
				case BUSKER -> Routines.free(v, time) && t != Temperaments.Temperament.TIMID && t != Temperaments.Temperament.GLOOMY
					&& t != Temperaments.Temperament.SUSPICIOUS && t != Temperaments.Temperament.SPITEFUL;
				case HEN -> job.equals("farmer") || job.equals("butcher");
				case SOAPBOX -> Routines.free(v, time) && (t == Temperaments.Temperament.HOTHEADED || t == Temperaments.Temperament.PROUD
					|| t == Temperaments.Temperament.BRAVE || t == Temperaments.Temperament.DEVOUT || t == Temperaments.Temperament.SPITEFUL
					|| t == Temperaments.Temperament.DUTIFUL);
				case DRUNK -> t != Temperaments.Temperament.DEVOUT && t != Temperaments.Temperament.DUTIFUL && t != Temperaments.Temperament.TIMID;
			};
			if (fits) {
				best = v;
				bestD = d;
			}
		}
		return best;
	}

	private static void start(ServerLevel level, Scene s, List<String> troubles) {
		SCENES.add(s);
		Villager star = s.star;
		StreetFolk.hold(star, (int)(s.until - s.started) + 40);
		StreetFolk.stop(star);
		switch (s.kind) {
			case BUSKER -> Chats.say(level, star, StreetFolk.line(KEY + "busk.open", star), s.tint, Chats.Emote.GESTURE);
			case HEN -> {
				Chicken hen = EntityTypes.CHICKEN.create(level, EntitySpawnReason.EVENT);
				if (hen == null) {
					s.until = 0;
					return;
				}
				Vec3 at = star.position().add(star.getLookAngle().multiply(1.2, 0.0, 1.2));
				hen.snapTo(at.x, star.getY() + 0.1, at.z, star.getYRot(), 0.0F);
				hen.addTag(HEN_TAG);
				level.addFreshEntity(hen);
				s.hen = hen;
				hen.playAmbientSound();
				Chats.emote(level, star, Chats.Emote.POINT);
				ServerPlayer by = level.getNearestPlayer(star, 16.0) instanceof ServerPlayer p && !p.isSpectator() && !Hails.foe(star, p) ? p : null;
				if (by != null) {
					Speech.sayTo(level, star, by, StreetFolk.line(KEY + "hen.help", star), Speech.YELLOW);
				} else {
					Chats.say(level, star, StreetFolk.line(KEY + "hen.help", star), s.tint, null);
				}
			}
			case SOAPBOX -> {
				s.trouble = troubles.isEmpty() ? null : troubles.getFirst();
				Chats.say(level, star, StreetFolk.line(KEY + "soapbox.open", star), s.tint, Chats.Emote.CLAP);
				s.next = s.started + SOAP_BEAT / 2;
			}
			case DRUNK -> {
				Chats.say(level, star, Component.translatable(KEY + "drunk.song." + star.getRandom().nextInt(6)), s.tint, Chats.Emote.HUM);
				s.next = s.started + 30;
			}
		}
		if (s.kind == Kind.BUSKER || s.kind == Kind.SOAPBOX) {
			gather(level, s);
		}
	}

	/** Passers-by with the time for it come and stand round {@code s}'s star. */
	private static void gather(ServerLevel level, Scene s) {
		if (s.ring.size() >= RING) {
			return;
		}
		long time = level.getOverworldClockTime() % 24000L;
		for (Villager v : StreetFolk.near(level, s.star.position(), RING_FROM, null, v -> v != s.star && !StreetFolk.guard(v))) {
			if (s.ring.size() >= RING) {
				break;
			}
			if (s.ring.contains(v) || !StreetFolk.free(v, null) || !Routines.free(v, time) || in(v) || Temperaments.is(v, Temperaments.Temperament.GLOOMY)) {
				continue;
			}
			double angle = (s.ring.size() * 2.0 * Math.PI / RING) + s.star.getId();
			BlockPos spot = BlockPos.containing(s.star.getX() + Math.cos(angle) * RING_AT, s.star.getY(), s.star.getZ() + Math.sin(angle) * RING_AT);
			s.ring.add(v);
			StreetFolk.hold(v, (int)(s.until - level.getGameTime()) + 20);
			StreetFolk.walk(v, spot, 0.5F, 0);
		}
	}

	private static void watchers(ServerLevel level, Scene s, double range) {
		for (ServerPlayer p : level.players()) {
			if (!p.isSpectator() && p.distanceTo(s.star) <= range) {
				s.watched.merge(p.getUUID(), STEP, Integer::sum);
			}
		}
		for (Villager v : s.ring) {
			if (v.distanceTo(s.star) <= RING_AT + 2.0) {
				StreetFolk.face(v, s.star, 20);
			}
		}
	}

	private static void end(ServerLevel level, Scene s, long now) {
		StreetFolk.release(s.star);
		for (Villager v : s.ring) {
			StreetFolk.release(v);
		}
		for (Villager v : s.chasers) {
			StreetFolk.release(v);
		}
		if (s.hen != null && s.hen.isAlive()) {
			// (nobody caught it: it's any hen now)
			s.hen.removeTag(HEN_TAG);
		}
	}

	// ---- the busker ---------------------------------------------------------------------------------------------------

	private static boolean busk(ServerLevel level, Scene s, long now) {
		Villager star = s.star;
		watchers(level, s, 7.0);
		long into = now - s.started;
		if (into == 20 * 10 || into == 20 * 20) {
			gather(level, s);
		}
		// (the tune: a note each few ticks, a rest where the tune has one; a flourish for a tip cuts in)
		if (into % NOTE_EVERY == 0) {
			int note;
			if (s.flourish >= 0) {
				note = FLOURISH[s.flourish];
				s.flourish = s.flourish + 1 >= FLOURISH.length ? -1 : s.flourish + 1;
			} else {
				note = TUNE[(int)(into / NOTE_EVERY) % TUNE.length];
			}
			if (note >= 0) {
				float pitch = (float)Math.pow(2.0, (note - 12) / 12.0);
				level.playSound(null, star.getX(), star.getY(), star.getZ(), SoundEvents.NOTE_BLOCK_GUITAR.value(), SoundSource.RECORDS, 0.9F, pitch);
				if (into % (NOTE_EVERY * 4) == 0) {
					level.sendParticles(ParticleTypes.NOTE, star.getX(), star.getEyeY() + 0.55, star.getZ(), 0, note / 24.0, 0.0, 0.0, 1.0);
				}
			}
		}
		if (into % 80 == 0) {
			Chats.emote(level, star, Chats.Emote.HUM);
		}
		if (into % 20 == 0) {
			tips(level, s);
		}
		if (now + STEP < s.until - 60) {
			return false;
		}
		if (s.asked) {
			return false;
		}
		// (the end of it: a bow, the ring claps, a coin or two)
		s.asked = true;
		Chats.say(level, star, StreetFolk.line(KEY + "busk.close", star), s.tint, Chats.Emote.NOD);
		int coins = 0;
		for (Villager v : s.ring) {
			if (v.distanceTo(star) > RING_AT + 3.0) {
				continue;
			}
			Chats.emote(level, v, Chats.Emote.CLAP);
			if (coins < 2 && !Temperaments.is(v, Temperaments.Temperament.GREEDY) && v.getRandom().nextBoolean()) {
				coins++;
				v.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, Items.GOLD_NUGGET), star.getX(), star.getY() + 0.3, star.getZ(), 3, 0.15, 0.1, 0.15,
					0.03);
				level.playSound(null, star.getX(), star.getY(), star.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.NEUTRAL, 0.4F, 1.8F);
			}
		}
		for (Map.Entry<UUID, Integer> e : s.watched.entrySet()) {
			ServerPlayer p = level.getServer().getPlayerList().getPlayer(e.getKey());
			if (p == null || p.level() != level || p.distanceTo(star) > 8.0 || e.getValue() < HEARD_OUT || s.tipped.contains(e.getKey())) {
				continue;
			}
			// (heard it all and paid nothing: the sharp ones say so, the rest are glad you stayed)
			boolean sharp = StreetFolk.voice(star).equals("hard") || Temperaments.is(star, Temperaments.Temperament.GREEDY);
			StreetFolk.tell(level, star, p, KEY + (sharp ? "busk.cheap" : "busk.stayed"), sharp ? Speech.YELLOW : Speech.WHITE, Recollections.nameTo(p, star));
			break;
		}
		return false;
	}

	/** Coins (or an emerald) a player dropped at the busker's feet are theirs: thanks by name, and a flourish. */
	private static void tips(ServerLevel level, Scene s) {
		Villager star = s.star;
		for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, star.getBoundingBox().inflate(3.0),
			e -> e.isAlive() && e.getOwner() instanceof ServerPlayer && (CoinToss.isCoin(e.getItem()) || e.getItem().is(Items.EMERALD)))) {
			ServerPlayer giver = (ServerPlayer)item.getOwner();
			ItemStack coin = item.getItem().copy();
			item.discard();
			if (star instanceof InventoryCarrier carrier) {
				carrier.getInventory().addItem(coin);
			}
			level.playSound(null, star.getX(), star.getY(), star.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.NEUTRAL, 0.5F, 1.8F);
			s.flourish = 0;
			Chats.emote(level, star, Chats.Emote.NOD);
			if (s.tipped.add(giver.getUUID())) {
				StreetFolk.tell(level, star, giver, KEY + "busk.tip", Speech.GOLD, Recollections.nameTo(giver, star));
				McaCompat.hearts(star, giver, 1);
				Bearings.move(star, giver, 0, 0, 1);
				for (Villager v : s.ring) {
					Bearings.move(v, giver, 0, 1, 0);
				}
			}
		}
	}

	// ---- the escaped hen ----------------------------------------------------------------------------------------------

	private static InteractionResult caught(ServerPlayer player, Chicken hen) {
		for (Scene s : SCENES) {
			if (s.hen == hen && s.catcher == null) {
				s.catcher = player.getUUID();
				ServerLevel level = player.level();
				hen.playAmbientSound();
				level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, Items.FEATHER), hen.getX(), hen.getY() + 0.4, hen.getZ(), 6, 0.2, 0.2, 0.2, 0.05);
				hen.discard();
				s.until = Math.max(s.until, level.getGameTime() + 20L * 20);
				player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				return InteractionResult.SUCCESS;
			}
		}
		return InteractionResult.PASS;
	}

	private static boolean hen(ServerLevel level, Scene s, long now) {
		Villager star = s.star;
		Chicken hen = s.hen;
		if (hen == null) {
			return true;
		}
		if (s.catcher != null) {
			// (you have it: they come to you for it)
			ServerPlayer p = level.getServer().getPlayerList().getPlayer(s.catcher);
			if (p == null || p.level() != level || !p.isAlive()) {
				return true;
			}
			if (star.distanceTo(p) <= 2.8) {
				StreetFolk.stop(star);
				Component name = Recollections.nameTo(p, star);
				StreetFolk.tell(level, star, p, KEY + "hen.thanks", Speech.GOLD, name);
				ItemStack eggs = new ItemStack(Items.EGG, 2);
				if (!p.getInventory().add(eggs) && !eggs.isEmpty()) {
					p.drop(eggs, false, net.minecraft.util.Prediction.SERVER_ONLY);
				}
				McaCompat.hearts(star, p, 2);
				Bearings.move(star, p, 1, 0, 2);
				return true;
			}
			star.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			star.getNavigation().moveTo(p, 0.75);
			return false;
		}
		if (!hen.isAlive()) {
			// (dead in the street: whoever did it hears about it)
			if (hen.getLastHurtByMob() instanceof ServerPlayer killer && killer.level() == level && killer.distanceTo(star) <= 24.0) {
				Chats.emote(level, star, Chats.Emote.GASP);
				StreetFolk.tell(level, star, killer, KEY + "hen.killed", Speech.RED, Recollections.nameTo(killer, star));
				Hails.nudge(star, killer, 2.5F);
				McaCompat.hearts(star, killer, -2);
				Bearings.move(star, killer, -1, 0, -2);
			}
			return true;
		}
		if (star.distanceTo(hen) <= 1.5 || now + STEP >= s.until) {
			boolean got = star.distanceTo(hen) <= 4.0;
			if (got) {
				hen.playAmbientSound();
				hen.discard();
			}
			Chats.say(level, star, StreetFolk.line(KEY + (got ? "hen.got" : "hen.gone"), star), s.tint, got ? Chats.Emote.LAUGH : Chats.Emote.RUB_HEAD);
			return true;
		}
		long into = now - s.started;
		if (into % 10 == 0) {
			// (the hen runs from whoever is nearest: its owner, a child after it, you)
			Vec3 from = star.position();
			double nearest = star.distanceToSqr(hen);
			ServerPlayer by = level.getNearestPlayer(hen, 5.0) instanceof ServerPlayer p ? p : null;
			if (by != null && by.distanceToSqr(hen) < nearest) {
				from = by.position();
				nearest = by.distanceToSqr(hen);
			}
			for (Villager c : s.chasers) {
				if (c.distanceToSqr(hen) < nearest) {
					from = c.position();
					nearest = c.distanceToSqr(hen);
				}
			}
			Vec3 away = hen.position().subtract(from).multiply(1.0, 0.0, 1.0);
			away = away.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : away.normalize();
			// (jinking, as hens do)
			double turn = (hen.getRandom().nextDouble() - 0.5) * 1.6;
			Vec3 to = hen.position().add(away.yRot((float)turn).scale(6.0));
			hen.getNavigation().moveTo(to.x, to.y, to.z, 1.5);
			star.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			star.getNavigation().moveTo(hen, 0.72);
			for (Villager c : s.chasers) {
				c.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
				c.getNavigation().moveTo(hen, 0.7);
			}
		}
		if (into == 40 && s.chasers.isEmpty()) {
			for (Villager c : StreetFolk.near(level, star.position(), 12.0, null, Villager::isBaby)) {
				if (s.chasers.size() < 2 && StreetFolk.free(c, null) && !in(c)) {
					s.chasers.add(c);
					StreetFolk.hold(c, (int)(s.until - now));
					Chats.emote(level, c, Chats.Emote.LAUGH);
				}
			}
		}
		if (into > 0 && into % 120 == 0) {
			Chats.say(level, star, StreetFolk.line(KEY + "hen.chase", star), s.tint, null);
		}
		return false;
	}

	// ---- the soapbox --------------------------------------------------------------------------------------------------

	private static boolean soapbox(ServerLevel level, Scene s, long now) {
		Villager star = s.star;
		watchers(level, s, 7.0);
		if (now < s.next || s.trouble == null) {
			return s.trouble == null;
		}
		s.next = now + SOAP_BEAT;
		int beat = s.beat++;
		if (beat == 1) {
			gather(level, s);
		}
		if (beat < 3) {
			Faction f = Factions.get(level.getServer(), s.faction);
			String[] sides = TownTroubles.parties(level.getServer(), s.faction, s.trouble);
			Chats.say(level, star, Component.translatable(KEY + "soapbox." + s.trouble + "." + beat, f == null ? "" : f.name(), sides.length > 0 ? sides[0] : "",
				sides.length > 1 ? sides[1] : ""), s.tint, beat == 0 ? Chats.Emote.POINT : beat == 1 ? Chats.Emote.GESTURE : Chats.Emote.PLEAD);
			// (the ring makes its mind up as it goes: most nod, the sour shake their heads)
			for (Villager v : s.ring) {
				if (v.distanceTo(star) <= RING_AT + 3.0 && v.getRandom().nextInt(3) != 0) {
					Chats.emote(level, v, Temperaments.warmth(v) < 0 || Neighbours.regard(v, star) < 0 ? Chats.Emote.SHAKE : Chats.Emote.NOD);
				}
			}
			return false;
		}
		if (beat == 3) {
			// (anyone who's heard it out is asked where they stand, as a hail: the talk box never opens by itself)
			for (Map.Entry<UUID, Integer> e : s.watched.entrySet()) {
				ServerPlayer p = level.getServer().getPlayerList().getPlayer(e.getKey());
				if (p == null || p.level() != level || p.distanceTo(star) > 7.0 || e.getValue() < SOAP_BEAT * 2 || Menus.asking(p) || Conversations.busy(p)
					|| Hails.foe(star, p) || !Languages.understands(p, star)) {
					continue;
				}
				ask(level, s, p);
				s.until = Math.max(s.until, now + 20L * 25);
				return false;
			}
			Chats.say(level, star, StreetFolk.line(KEY + "soapbox.close", star), s.tint, Chats.Emote.FOLD);
			return false;
		}
		if (s.asked && beat < 6) {
			return false;
		}
		Villager guard = null;
		for (Villager g : StreetFolk.near(level, star.position(), 16.0, null, StreetFolk::guard)) {
			guard = g;
			break;
		}
		if (guard != null) {
			StreetFolk.face(guard, star, 60);
			Chats.say(level, guard, StreetFolk.line(KEY + "soapbox.guard", guard), s.tint, Chats.Emote.POINT);
		}
		return true;
	}

	private static void ask(ServerLevel level, Scene s, ServerPlayer p) {
		Villager star = s.star;
		s.asked = true;
		StreetFolk.face(star, p, 100);
		Chats.emote(level, star, Chats.Emote.POINT);
		Component name = Recollections.nameTo(p, star);
		Menus.ask(p, star, StreetFolk.line(KEY + "soapbox.ask", star, name), List.of(
			Menus.Choice.of(Component.translatable(KEY + "soapbox.a.aye"), x -> {
				Bearings.move(star, x, 1, 0, 2);
				for (Villager v : s.ring) {
					Chats.emote(level, v, Chats.Emote.NOD);
					Bearings.move(v, x, 0, 1, 0);
				}
				// (and what needs doing: the trouble talk of their own, when there's one to have)
				TalkThreads.Thread t = TalkThreads.start(LifeTalks.KIND, star, x, LifeTalks.WEIGHT);
				if (t != null) {
					t.data.put("about", "trouble");
					TalkThreads.put(t, x);
				} else {
					StreetFolk.tell(level, star, x, KEY + "soapbox.aye", Speech.GOLD, name);
				}
			}),
			Menus.Choice.of(Component.translatable(KEY + "soapbox.a.hush"), x -> {
				Chats.emote(level, star, Chats.Emote.FOLD);
				StreetFolk.tell(level, star, x, KEY + "soapbox.hush", Speech.RED, name);
				Hails.nudge(star, x, 2.0F);
				Bearings.move(star, x, 0, 0, -2);
				for (Villager g : StreetFolk.near(level, star.position(), 16.0, x, StreetFolk::guard)) {
					Bearings.move(g, x, 0, 1, 0);
				}
			}),
			Menus.Choice.of(Component.translatable(KEY + "soapbox.a.leave"), x ->
				StreetFolk.tell(level, star, x, KEY + "soapbox.leave", Speech.WHITE, name))));
	}

	// ---- the night's last drinker -------------------------------------------------------------------------------------

	private static boolean drunk(ServerLevel level, Scene s, long now) {
		Villager star = s.star;
		long into = now - s.started;
		if (into % 30 == 0) {
			// (weaving: roughly homeward, never straight)
			Vec3 home = star.getBrain().getMemory(MemoryModuleType.HOME).map(g -> Vec3.atCenterOf(g.pos())).orElse(null);
			Vec3 dir = home == null || home.distanceToSqr(star.position()) < 9.0 ? star.getLookAngle() : home.subtract(star.position());
			dir = dir.multiply(1.0, 0.0, 1.0);
			dir = dir.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : dir.normalize();
			double turn = (star.getRandom().nextDouble() - 0.5) * 2.2;
			Vec3 to = star.position().add(dir.yRot((float)turn).scale(4.0));
			StreetFolk.walk(star, BlockPos.containing(to), 0.35F, 0);
		}
		if (now >= s.next) {
			s.next = now + 20 * 7 + star.getRandom().nextInt(20 * 5);
			boolean hic = star.getRandom().nextInt(3) == 0;
			Chats.say(level, star, Component.translatable(KEY + (hic ? "drunk.hic." + star.getRandom().nextInt(3) : "drunk.song." + star.getRandom().nextInt(6))),
				s.tint, hic ? Chats.Emote.RUB_HEAD : Chats.Emote.HUM);
		}
		if (!s.greeted) {
			ServerPlayer p = level.getNearestPlayer(star, 4.0) instanceof ServerPlayer sp && !sp.isSpectator() && !Hails.foe(star, sp)
				&& Languages.understands(sp, star) ? sp : null;
			if (p != null) {
				s.greeted = true;
				s.catcher = p.getUUID();
				s.beat = (int)into + 70;
				StreetFolk.stop(star);
				Chats.emote(level, star, Chats.Emote.EMBRACE);
				Speech.sayTo(level, star, p, Component.translatable(KEY + "drunk.greet." + star.getRandom().nextInt(3),
					Component.translatable(KEY + "drunk.name." + star.getRandom().nextInt(6))), Speech.WHITE);
			}
		} else if (!s.asked && into >= s.beat && s.catcher != null) {
			// (in their cups they say what the town says of you, if it says anything; else something of their own)
			s.asked = true;
			ServerPlayer p = level.getServer().getPlayerList().getPlayer(s.catcher);
			if (p != null && p.level() == level && p.distanceTo(star) <= 8.0) {
				Faction f = Factions.get(level.getServer(), s.faction);
				Component word = f == null ? null : Deeds.gossip(level, p, f);
				StreetFolk.face(star, p, 80);
				Speech.sayTo(level, star, p, word != null ? Component.translatable(KEY + "drunk.word", word)
					: Component.translatable(KEY + "drunk.secret." + star.getRandom().nextInt(4)), Speech.WHITE);
			}
		}
		if (!s.moved && into >= 20 * 30) {
			for (Villager g : StreetFolk.near(level, star.position(), 10.0, null, StreetFolk::guard)) {
				s.moved = true;
				StreetFolk.face(g, star, 60);
				Chats.say(level, g, StreetFolk.line(KEY + "drunk.guard", g), s.tint, Chats.Emote.POINT);
				s.until = Math.min(s.until, now + 20L * 12);
				break;
			}
		}
		return false;
	}

	// ---- hawkers ------------------------------------------------------------------------------------------------------

	private static void hawk(ServerLevel level, ServerPlayer player, long time, long now) {
		if (time < Routines.WORK_FROM || time >= Routines.WORK_TO || StreetFolk.waiting("hawk", player.getUUID(), null, now)) {
			return;
		}
		for (Villager v : StreetFolk.near(level, player.position(), HAWK_RANGE, player, v -> !v.isBaby() && !v.isTrading() && !StreetFolk.guard(v))) {
			String job = BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value()).getPath();
			if (!HAWKED.contains(job) || StreetFolk.held(v) || !StreetFolk.sees(v, player) || Bearings.cold(v, player) || Introductions.wary(player, v)) {
				continue;
			}
			Temperaments.Temperament t = Temperaments.of(v);
			if (t == Temperaments.Temperament.GLOOMY || t == Temperaments.Temperament.TIMID || t == Temperaments.Temperament.SUSPICIOUS) {
				continue;
			}
			// (at their work: by their own bench)
			boolean atWork = v.getBrain().getMemory(MemoryModuleType.JOB_SITE).map(g -> g.pos().closerThan(v.blockPosition(), 5.0)).orElse(false);
			if (!atWork || !StreetFolk.due("hawk", v.getUUID(), player.getUUID(), now, HAWK_GAP)) {
				continue;
			}
			StreetFolk.due("hawk", player.getUUID(), null, now, HAWK_PLAYER_GAP);
			Chats.emote(level, v, Chats.Emote.GESTURE);
			StreetFolk.face(v, player, 60);
			Speech.sayTo(level, v, player, Component.translatable(KEY + "hawk." + job + "." + v.getRandom().nextInt(3), Recollections.nameTo(player, v)),
				StreetFolk.MILD);
			return;
		}
	}

	/** (Tests) Starts {@code kind} with {@code star} at once, whatever the hour. */
	static boolean stage(ServerLevel level, Villager star, Kind kind, int faction) {
		if (in(star)) {
			return false;
		}
		long now = level.getGameTime();
		Scene s = new Scene(kind, star, faction, now, switch (kind) {
			case BUSKER -> BUSK_TICKS;
			case HEN -> HEN_TICKS;
			case SOAPBOX -> SOAP_BEAT * 6;
			case DRUNK -> DRUNK_TICKS;
		}, Chats.colour(level.getRandom()));
		start(level, s, kind == Kind.SOAPBOX ? TownTroubles.of(level.getServer(), faction) : List.of());
		return SCENES.contains(s);
	}

	static int running() {
		return SCENES.size();
	}

	/** (Tests) The hen loose in a scene {@code star} is the star of, or null. */
	static @Nullable Chicken henOf(Villager star) {
		for (Scene s : SCENES) {
			if (s.star == star) {
				return s.hen;
			}
		}
		return null;
	}
}
