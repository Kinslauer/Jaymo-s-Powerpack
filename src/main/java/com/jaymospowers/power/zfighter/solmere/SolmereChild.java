package com.jaymospowers.power.zfighter.solmere;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Carry;
import com.jaymospowers.core.Perch;
import com.jaymospowers.core.brawl.Brawl;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.jaymospowers.power.zfighter.ZFighterNpcs.Option;
import com.jaymospowers.power.zfighter.ZFighterPodTrip;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Child Who Fell (Andy's tale, 2026-12-24; Jaymo's Kingdoms tells it, {@code the_child_who_fell}): Tavi, a child of the
 * {@link Solmeri}, who flew up past the top of the sky on a dare and could not tell which star was hers.
 * <ul>
 * <li><b>With you</b> ({@link With}). From the farm to her mother's door she is on the back of whoever takes her (beside them, in a pod).
 * It is kept on the player who she is and how she looks; her body is made again wherever they are, so no door between worlds loses her.
 * Nothing hurts her, nobody strikes them while she is there, and their day as a visitor waits.</li>
 * <li><b>Coming down</b> ({@link Scene}). Three warriors meet them, and she picks one of them up.</li>
 * <li><b>Home</b> is an ordinary house, where her mother stands at the door; <b>the gate</b> is the nearest warriors' post. Gold motes
 * drift toward the one, white ones toward the other.</li>
 * <li><b>Afterwards</b> she flies to the player who took her home whenever they visit, stands by a door if she was left at the gate, or
 * lives on the farm ({@link Farm}) and grows up there. She never fights.</li>
 * </ul>
 */
public final class SolmereChild {
	static final String TALE = "the_child_who_fell";
	/** On her while she travels, on her mother and the warriors on Solmere, and on her when she is met there: none of them is kept. */
	static final String GUEST_TAG = "jaymospowers_solmeri_child_guest";
	/** Taken up from this near her; put back up this often (ticks), and everything else looked at as often. */
	static final double TAKEN = 48.0;
	static final int LOOKS = 10;
	/** What is said: this long between (ticks). */
	static final int SAYS = 80;
	/** The warriors: how many, from how far and how high they come, how near they stand, and how long they are waited for (ticks). */
	static final int GUARDS = 3, WAITED = 300;
	static final double COMES = 22.0, HIGH = 14.0, STANDS = 3.5;
	/** The player counts as down with the ground this near under them. */
	static final double DOWN = 3.0;
	/** The house and the gate: no higher than these, and the house at least this far from where they came down. */
	static final int HOUSE_HIGH = 100, GATE_HIGH = 130, HOUSE_FAR = 30;
	/** People are at the house and the gate with a player this near; her mother speaks from here. */
	static final double THERE = 72.0, MEETS = 5.0;
	/** Motes, this often (ticks). */
	static final int MOTES = 6;
	private static final DustParticleOptions GOLD = new DustParticleOptions(0xFFC84A, 1.0F);
	/** Met again: from how far she comes, and how near she keeps. */
	static final double AGAIN = 20.0, KEEPS = 9.0;
	/** At the farm: how far she strolls, how far off she turns back, and about how often she strolls (steps of {@link Solmeri#STEP}). */
	static final double STROLL = 8.0, STRAYS = 26.0;
	static final int IDLE_EVERY = 30;

	/** How far along it is: set off, said her piece among the stars, saw which it was, thought about it, met, with her mother, left at the gate. */
	static final int SET_OFF = 0, STARS = 1, SIGHT = 2, CROSS = 3, MET = 4, HOME = 5, GATE = 6;

	/** On a player: she is with them. Which telling of the tale, who she is, how far along it is, and where her house and the gate are. */
	record With(String instance, String name, CompoundTag look, int said, Optional<BlockPos> house, Optional<BlockPos> gate) {
		static final Codec<With> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("instance").forGetter(With::instance),
			Codec.STRING.fieldOf("name").forGetter(With::name),
			CompoundTag.CODEC.fieldOf("look").forGetter(With::look),
			Codec.INT.fieldOf("said").forGetter(With::said),
			BlockPos.CODEC.optionalFieldOf("house").forGetter(With::house),
			BlockPos.CODEC.optionalFieldOf("gate").forGetter(With::gate)).apply(i, With::new));

		With said(int now) {
			return new With(instance, name, look, now, house, gate);
		}
	}

	/** How it ended. */
	enum How {
		HOME, GATE, STAY;

		static final Codec<How> CODEC = Codec.STRING.xmap(s -> valueOf(s.toUpperCase(Locale.ROOT)), h -> h.name().toLowerCase(Locale.ROOT));
	}

	/** On a player: how it ended for them, who she is, and where her house is. */
	record Known(How how, String name, CompoundTag look, Optional<BlockPos> house) {
		static final Codec<Known> CODEC = RecordCodecBuilder.create(i -> i.group(
			How.CODEC.fieldOf("how").forGetter(Known::how),
			Codec.STRING.fieldOf("name").forGetter(Known::name),
			CompoundTag.CODEC.fieldOf("look").forGetter(Known::look),
			BlockPos.CODEC.optionalFieldOf("house").forGetter(Known::house)).apply(i, Known::new));
	}

	/** On her, if she stayed: where the yard is, and what the farmer is called. */
	record Farm(BlockPos yard, String farmer) {
		static final Codec<Farm> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("yard").forGetter(Farm::yard),
			Codec.STRING.fieldOf("farmer").forGetter(Farm::farmer)).apply(i, Farm::new));
	}

	static final AttachmentType<With> WITH = AttachmentRegistry.create(JaymosPowers.id("solmere_child_with"),
		builder -> builder.persistent(With.CODEC).copyOnDeath());
	static final AttachmentType<Known> KNOWN = AttachmentRegistry.create(JaymosPowers.id("solmere_child_known"),
		builder -> builder.persistent(Known.CODEC).copyOnDeath());
	static final AttachmentType<Farm> FARM = AttachmentRegistry.create(JaymosPowers.id("solmere_child_farm"), builder -> builder.persistent(Farm.CODEC));

	/** Something being said, with the player's child down off their back for some of it. */
	private static final class Scene {
		final boolean mother;
		final long since;
		final Vec3 at;
		int line;
		long next;
		/** She is off their back. */
		boolean off;

		Scene(boolean mother, Vec3 at, long now) {
			this.mother = mother;
			this.at = at;
			this.since = now;
		}
	}

	/** By player: her body, what is being said, when she says the next thing, the warriors, her mother, and her as she is met again. */
	private static final Map<UUID, PathfinderMob> BODIES = new HashMap<>(), MOTHERS = new HashMap<>(), AGAINS = new HashMap<>();
	private static final Map<UUID, Scene> SCENES = new HashMap<>();
	private static final Map<UUID, Long> NEXT = new HashMap<>();
	private static final Map<UUID, List<PathfinderMob>> WARRIORS = new HashMap<>();
	/** Those a warrior has carried off, till they are out of sight. */
	private static final Set<PathfinderMob> CARRIED_OFF = new HashSet<>();
	/** Said a moment after what came before it. */
	private record After(PathfinderMob who, Component words, long at) {
	}

	private static final List<After> AFTERS = new ArrayList<>();
	private static final Set<PathfinderMob> GREETED = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
	private static boolean making;

	private SolmereChild() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(SolmereChild::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.getPlayer().getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			BODIES.clear();
			MOTHERS.clear();
			AGAINS.clear();
			SCENES.clear();
			NEXT.clear();
			WARRIORS.clear();
			CARRIED_OFF.clear();
			AFTERS.clear();
		});
	}

	/** Called by Kingdoms (reflection): her for the tale, at {@code at}. Null without MCA. */
	public static @Nullable PathfinderMob body(ServerLevel level, Vec3 at, float yaw, boolean female) {
		return Solmeri.make(level, at, yaw, Solmeri.CHILD, female);
	}

	// ---- what the others ask ------------------------------------------------------------------------------------------------

	/** Whether she is with {@code player}, on the way home. */
	static boolean carries(ServerPlayer player) {
		With w = player.getAttached(WITH);
		return w != null && w.said() < HOME;
	}

	/** Whether {@code player} could take her up past the sky. */
	public static boolean reaches(ServerPlayer player) {
		return SolmereHearing.reaches(player);
	}

	/** Whether {@code mob} is hers or herself, once the tale has left the farm: nothing hurts them, and they fight nobody. */
	static boolean is(Entity mob) {
		return mob.entityTags().contains(GUEST_TAG) || mob.hasAttached(FARM);
	}

	/** One of them left over from before the server stopped, or a player went. */
	static boolean astray(PathfinderMob mob) {
		return !making && mob.entityTags().contains(GUEST_TAG) && !tracked(mob);
	}

	private static boolean tracked(PathfinderMob mob) {
		return BODIES.containsValue(mob) || MOTHERS.containsValue(mob) || AGAINS.containsValue(mob) || CARRIED_OFF.contains(mob)
			|| WARRIORS.values().stream().anyMatch(l -> l.contains(mob));
	}

	private static Component words(String key) {
		return Component.translatable("talk.jaymospowers.solmeri.child." + key);
	}

	private static void say(Entity who, String key) {
		Solmeri.say(who, words(key));
	}

	// ---- the tale's steps ---------------------------------------------------------------------------------------------------

	/**
	 * Whether {@code op} is one of the tale's: {@code child_sky} ({@code done} once they can get out past the sky), {@code child_fly}
	 * ({@code landed} once the warriors have met them), {@code child_home} ({@code home} or {@code gate}), {@code child_end} (its {@code arg} is how).
	 */
	public static boolean op(String op) {
		return op.equals("child_sky") || op.equals("child_fly") || op.equals("child_home") || op.equals("child_end");
	}

	public static @Nullable String check(ServerPlayer player, String op, String arg) {
		String instance = SolmereCameDown.told(player, TALE, "instance");
		if (instance.isEmpty()) {
			return null;
		}
		if (op.equals("child_sky")) {
			return reaches(player) ? "done" : null;
		}
		if (op.equals("child_end")) {
			return end(player, instance, How.valueOf(arg.toUpperCase(Locale.ROOT))) ? "done" : null;
		}
		ServerPlayer has = with(player.level().getServer(), instance);
		if (has == null) {
			take(player, instance);
			return null;
		}
		int said = has.getAttached(WITH).said();
		if (op.equals("child_fly")) {
			return said >= MET ? "landed" : null;
		}
		// (once they are out of sight with her)
		return said == HOME ? "home" : said == GATE && !WARRIORS.containsKey(has.getUUID()) ? "gate" : null;
	}

	/** Whoever of those who share {@code instance} has her with them. */
	private static @Nullable ServerPlayer with(MinecraftServer server, String instance) {
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			With w = p.getAttached(WITH);
			if (w != null && w.instance().equals(instance)) {
				return p;
			}
		}
		return null;
	}

	/** {@code player}, by the farm, takes her up on their back. */
	private static void take(ServerPlayer player, String instance) {
		PathfinderMob tavi = SolmereCameDown.needed(player, TALE, "tavi", "hay");
		com.jaymospowers.JaymosPowers.LOGGER.info("[probe] take {} t{}: tavi {} off {} rides {}", instance, player.level().getServer().getTickCount(), tavi, tavi == null ? -1 : tavi.distanceTo(player), rides(player));
		if (tavi != null && tavi.level() == player.level() && tavi.distanceTo(player) < TAKEN && rides(player)) {
			With w = new With(instance, tavi.getName().getString(), Solmeri.look(tavi), SET_OFF, Optional.empty(), Optional.empty());
			KingdomsCompat.call("CameDown", "taken", new Class<?>[] {PathfinderMob.class}, null, tavi);
			player.setAttached(WITH, w);
			carry(player, w, player.level().getGameTime());
		}
	}

	/** It has ended {@code how} for everyone who shares {@code instance}. False if she was to stay, and isn't there yet. */
	private static boolean end(ServerPlayer player, String instance, How how) {
		MinecraftServer server = player.level().getServer();
		List<ServerPlayer> all = new ArrayList<>();
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (p == player || SolmereCameDown.told(p, TALE, "instance").equals(instance)) {
				all.add(p);
			}
		}
		ServerPlayer has = with(server, instance);
		With w = has == null ? null : has.getAttached(WITH);
		Known known;
		if (how == How.STAY) {
			PathfinderMob tavi = SolmereCameDown.needed(player, TALE, "tavi", "hay");
			BlockPos yard = SolmereCameDown.place(player, TALE, "hay");
			if (tavi == null || yard == null) {
				return false;
			}
			known = new Known(how, tavi.getName().getString(), Solmeri.look(tavi), Optional.empty());
			settle(tavi, new Farm(yard, SolmereCameDown.told(player, TALE, "giver")));
		} else {
			known = w == null ? null : new Known(how, w.name(), w.look(), w.house());
		}
		for (ServerPlayer p : all) {
			if (known != null) {
				p.setAttached(KNOWN, known);
			}
			if (how == How.HOME) {
				SolmereVisitors.earn(p);
			}
		}
		if (has != null) {
			com.jaymospowers.JaymosPowers.LOGGER.info("[probe] WITH ended {} for {}", how, w);
			has.removeAttached(WITH);
			UUID id = has.getUUID();
			SCENES.remove(id);
			PathfinderMob body = BODIES.remove(id);
			if (body != null && !CARRIED_OFF.contains(body)) {
				if (how == How.HOME && !body.isRemoved()) {
					// (she is home, and that is where she is met from now on)
					GREETED.add(body);
					AGAINS.put(id, body);
				} else {
					body.discard();
				}
			}
		}
		return true;
	}

	/** She stays: out of the tale, and the farm's, growing up from today. */
	static void settle(PathfinderMob tavi, Farm farm) {
		KingdomsCompat.call("CameDown", "release", new Class<?>[] {PathfinderMob.class, BlockPos.class}, null, tavi, farm.yard());
		tavi.setAttached(FARM, farm);
		tavi.setAttached(Solmeri.BORN, tavi.level().getGameTime());
		tavi.setPersistenceRequired();
	}

	// ---- with you ------------------------------------------------------------------------------------------------------------

	private static boolean rides(ServerPlayer player) {
		return player.isAlive() && !player.isSpectator() && !player.isSleeping() && !Carry.isCarried(player);
	}

	private static @Nullable PathfinderMob guest(ServerLevel level, Vec3 at, int standing, boolean female) {
		making = true;
		try {
			PathfinderMob mob = Solmeri.make(level, at, level.getRandom().nextFloat() * 360.0F, standing, female);
			if (mob != null) {
				mob.addTag(GUEST_TAG);
			}
			return mob;
		} finally {
			making = false;
		}
	}

	private static @Nullable PathfinderMob her(ServerLevel level, Vec3 at, String name, CompoundTag look) {
		PathfinderMob mob = guest(level, at, Solmeri.CHILD, true);
		if (mob != null) {
			Solmeri.seenBefore(mob, name, look);
		}
		return mob;
	}

	/** Her body is up on {@code player}'s back, made again if it was left behind. */
	private static @Nullable PathfinderMob up(ServerPlayer player, With w) {
		PathfinderMob body = BODIES.get(player.getUUID());
		if (body != null && (body.isRemoved() || !body.isAlive() || body.level() != player.level())) {
			body.discard();
			body = null;
		}
		if (body == null) {
			body = her(player.level(), player.position(), w.name(), w.look());
			if (body == null) {
				BODIES.remove(player.getUUID());
				return null;
			}
			BODIES.put(player.getUUID(), body);
		}
		if (body.getVehicle() != player) {
			body.stopRiding();
			body.ejectPassengers();
			// (she holds on, and looks about)
			body.setNoAi(true);
			body.snapTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), 0.0F);
			Perch.onBack(player, body);
		}
		// (gold hands in your collar)
		SolmereArms.show(body, LOOKS * 3);
		return body;
	}

	/** One look at {@code player}, who has her with them. */
	private static void carry(ServerPlayer player, With w, long now) {
		UUID id = player.getUUID();
		Scene scene = SCENES.get(id);
		if (w.said() >= HOME) {
			return;
		}
		if (!rides(player)) {
			SCENES.remove(id);
			return;
		}
		PathfinderMob body = scene != null && scene.off ? BODIES.get(id) : up(player, w);
		if (body == null) {
			return;
		}
		boolean solmere = player.level().dimension() == Solmere.LEVEL, space = player.level().dimension() == SpaceFlight.DEEP_SPACE;
		boolean pod = ZFighterPodTrip.flying(player);
		if (now < NEXT.getOrDefault(id, 0L) && NEXT.get(id) - now <= SAYS) {
			return;
		}
		if (w.said() < STARS && (space || pod && player.getY() > player.level().getMaxY())) {
			line(player, w.said(STARS), body, "stars", now);
		} else if (w.said() < SIGHT && (solmere || space && player.position().distanceTo(Solmere.centre()) - Solmere.RADIUS < Solmere.PLAIN_AT)) {
			line(player, w.said(SIGHT), body, "sight", now);
		} else if (w.said() == SIGHT) {
			line(player, w.said(CROSS), body, "cross", now);
		} else if (solmere && scene != null) {
			step(player, w, scene, body, now);
		} else if (solmere && w.said() == CROSS && !pod && down(player)) {
			meet(player, now);
		} else if (solmere && w.said() == MET) {
			wayHome(player, w, now);
		}
	}

	private static void line(ServerPlayer player, With w, PathfinderMob body, String key, long now) {
		player.setAttached(WITH, w);
		say(body, key);
		NEXT.put(player.getUUID(), now + SAYS);
	}

	private static boolean down(ServerPlayer player) {
		return Solmere.inHomeland(player.getBlockX(), player.getBlockZ())
			&& (player.onGround() || !player.level().noCollision(player, player.getBoundingBox().expandTowards(0.0, -DOWN, 0.0)));
	}

	// ---- coming down -----------------------------------------------------------------------------------------------------------

	/** The warriors come, out of the sky all round. */
	private static void meet(ServerPlayer player, long now) {
		ServerLevel level = player.level();
		List<PathfinderMob> warriors = new ArrayList<>();
		double turn = level.getRandom().nextDouble() * Math.PI * 2.0;
		for (int i = 0; i < GUARDS; i++) {
			double a = turn + i * Math.PI * 2.0 / GUARDS;
			PathfinderMob mob = guest(level, player.position().add(Math.cos(a) * COMES, HIGH, Math.sin(a) * COMES), Solmeri.WARRIOR, level.getRandom().nextBoolean());
			if (mob != null) {
				warriors.add(mob);
			}
		}
		clear(WARRIORS.put(player.getUUID(), warriors));
		SCENES.put(player.getUUID(), new Scene(false, player.position(), now));
	}

	private static void clear(@Nullable List<PathfinderMob> were) {
		if (were != null) {
			were.forEach(Entity::discard);
		}
	}

	/** The next of what is said. */
	private static void step(ServerPlayer player, With w, Scene s, PathfinderMob body, long now) {
		UUID id = player.getUUID();
		if (now < s.next) {
			return;
		}
		s.next = now + SAYS;
		if (s.mother) {
			PathfinderMob mother = MOTHERS.get(id);
			if (mother == null || mother.isRemoved()) {
				SCENES.remove(id);
				return;
			}
			athome(player, w, s, body, mother);
			return;
		}
		List<PathfinderMob> warriors = WARRIORS.getOrDefault(id, List.of());
		PathfinderMob first = warriors.stream().filter(m -> !m.isRemoved()).findFirst().orElse(null);
		if (first != null && s.line == 0 && first.distanceTo(player) > STANDS * 2.0 && now - s.since < WAITED) {
			s.next = now;
			return;
		}
		switch (s.line++) {
			case 0 -> sayOr(first, body, "warrior.down");
			case 1 -> say(body, "went");
			case 2 -> sayOr(first, body, "warrior.bread");
			case 3 -> {
				say(body, "look");
				if (first != null) {
					// (down off your back, and the warrior up over her head)
					s.off = true;
					body.stopRiding();
					Vec3 at = first.position().lerp(player.position(), 0.35);
					body.snapTo(at.x, player.getY(), at.z, first.getYRot() + 180.0F, 0.0F);
					SolmereArms.show(body, SAYS * 2);
					first.getNavigation().stop();
					first.startRiding(body, true, true);
				}
			}
			case 4 -> say(body, "weak");
			default -> {
				if (first != null) {
					first.stopRiding();
				}
				s.off = false;
				SCENES.remove(id);
				player.setAttached(WITH, new With(w.instance(), w.name(), w.look(), MET, house(player.blockPosition()), gate(player.blockPosition())));
			}
		}
	}

	/** {@code who} says it, or, with none of them there, nobody does. */
	private static void sayOr(@Nullable PathfinderMob who, PathfinderMob body, String key) {
		if (who != null) {
			who.getLookControl().setLookAt(body, 30.0F, 30.0F);
			say(who, key);
		}
	}

	private static Optional<BlockPos> nearest(BlockPos from, int standing, int high, double least) {
		return Solmeri.HOMES.stream().filter(h -> h.standing() == standing && h.at().getY() <= high && !SolmereVisitors.inCastle(h.at()) && flat(h.at(), from) >= least)
			.map(Solmeri.Home::at).min(java.util.Comparator.comparingDouble(p -> flat(p, from)));
	}

	private static double flat(BlockPos a, BlockPos b) {
		return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ());
	}

	/** Her house, for someone who came down at {@code from}: the nearest where ordinary people live. */
	static Optional<BlockPos> house(BlockPos from) {
		return nearest(from, Solmeri.ORDINARY, HOUSE_HIGH, HOUSE_FAR);
	}

	/** The gate, for the same: the nearest post where warriors stand. */
	static Optional<BlockPos> gate(BlockPos from) {
		return nearest(from, Solmeri.WARRIOR, GATE_HIGH, 0.0);
	}

	// ---- to her mother, or to the gate -------------------------------------------------------------------------------------------

	private static void wayHome(ServerPlayer player, With w, long now) {
		ServerLevel level = player.level();
		UUID id = player.getUUID();
		BlockPos house = w.house().orElse(null), gate = w.gate().orElse(null);
		PathfinderMob mother = MOTHERS.get(id);
		if (mother == null && by(level, player, house)) {
			mother = guest(level, Vec3.atBottomCenterOf(door(level, house)), Solmeri.ORDINARY, true);
			if (mother != null) {
				Solmeri.seenBefore(mother, "Hesta", Solmeri.look(mother));
				MOTHERS.put(id, mother);
			}
		}
		if (mother != null && mother.distanceTo(player) < MEETS) {
			SCENES.put(id, new Scene(true, player.position(), now));
			return;
		}
		List<PathfinderMob> warriors = WARRIORS.computeIfAbsent(id, k -> new ArrayList<>());
		warriors.removeIf(Entity::isRemoved);
		if (by(level, player, gate) && warriors.stream().noneMatch(m -> m.blockPosition().closerThan(gate, THERE))) {
			clear(warriors);
			warriors.clear();
			for (int i = 0; i < 2; i++) {
				BlockPos at = beside(level, gate, i);
				PathfinderMob mob = guest(level, Vec3.atBottomCenterOf(at), Solmeri.WARRIOR, level.getRandom().nextBoolean());
				if (mob != null) {
					warriors.add(mob);
				}
			}
		}
	}

	private static boolean by(ServerLevel level, ServerPlayer player, @Nullable BlockPos at) {
		return at != null && flat(at, player.blockPosition()) < THERE && level.isPositionEntityTicking(at);
	}

	private static BlockPos door(ServerLevel level, BlockPos house) {
		BlockPos at = SolmereCameDown.door(level, new Solmeri.Home(house, Solmeri.ORDINARY), 0);
		return at == null ? house : at;
	}

	private static BlockPos beside(ServerLevel level, BlockPos post, int which) {
		for (BlockPos p : List.of(post.east(1 + which), post.west(1 + which), post.south(1 + which), post.north(1 + which))) {
			if (SolmereCameDown.stands(level, p)) {
				return p;
			}
		}
		return post;
	}

	/** At her mother's door. */
	private static void athome(ServerPlayer player, With w, Scene s, PathfinderMob body, PathfinderMob mother) {
		int line = s.line++;
		mother.getLookControl().setLookAt(line == 0 ? body : player, 30.0F, 30.0F);
		switch (line) {
			case 0 -> {
				s.off = true;
				body.stopRiding();
				Vec3 at = mother.position().lerp(player.position(), 0.4);
				body.setNoAi(false);
				body.snapTo(at.x, mother.getY(), at.z, mother.getYRot() + 180.0F, 0.0F);
				// (she turns her hands over, and counts the fingers)
				SolmereArms.show(body, SAYS * 2);
				mother.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			}
			case 1 -> say(body, "checked");
			case 2 -> say(mother, "mother.gone");
			case 3 -> say(mother, "mother.arms");
			case 4 -> {
				say(mother, "mother.eat");
				mother.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				player.getInventory().placeItemBackInInventory(new ItemStack(Items.MUSHROOM_STEW), Prediction.SERVER_ONLY);
				if (!SolmereHearing.known(player.level().getServer())) {
					s.line++;
				}
			}
			case 5 -> say(mother, "mother.letter");
			default -> {
				SCENES.remove(player.getUUID());
				player.setAttached(WITH, w.said(HOME));
			}
		}
	}

	/** A warrior at the gate takes her from {@code player}. */
	static void leave(ServerPlayer player, PathfinderMob warrior) {
		With w = player.getAttached(WITH);
		PathfinderMob body = BODIES.get(player.getUUID());
		if (w == null || w.said() != MET || SCENES.containsKey(player.getUUID())) {
			return;
		}
		player.setAttached(WITH, w.said(GATE));
		long now = player.level().getGameTime();
		if (body != null) {
			body.stopRiding();
			body.startRiding(warrior, true, true);
			CARRIED_OFF.add(body);
			AFTERS.add(new After(body, words("gate"), now + 20));
		}
		NEXT.put(player.getUUID(), now + SAYS + 20);
	}

	/** Whether {@code mob} has something to do here, and does it. */
	static boolean leads(ServerLevel level, PathfinderMob mob, long now) {
		Farm farm = mob.getAttached(FARM);
		if (farm != null) {
			atFarm(level, mob, farm);
			return true;
		}
		if (!mob.entityTags().contains(GUEST_TAG)) {
			// (where the tale has her, Kingdoms walks her)
			return Solmeri.child(mob) && Solmeri.home(mob) == null && SolmereCameDown.cast(mob);
		}
		if (mob.isPassenger() || mob.isNoAi()) {
			return true;
		}
		for (Map.Entry<UUID, List<PathfinderMob>> e : WARRIORS.entrySet()) {
			if (e.getValue().contains(mob)) {
				warrior(level, mob, e.getKey());
				return true;
			}
		}
		for (Map.Entry<UUID, PathfinderMob> e : AGAINS.entrySet()) {
			if (e.getValue() == mob && level.getPlayerByUUID(e.getKey()) instanceof ServerPlayer player) {
				again(mob, player);
				return true;
			}
		}
		Player near = level.getNearestPlayer(mob, 16.0);
		if (near != null) {
			mob.getLookControl().setLookAt(near, 30.0F, 30.0F);
		}
		return true;
	}

	private static void warrior(ServerLevel level, PathfinderMob mob, UUID id) {
		With w = level.getPlayerByUUID(id) instanceof ServerPlayer p ? p.getAttached(WITH) : null;
		if (w == null) {
			return;
		}
		Player player = level.getPlayerByUUID(id);
		Scene s = SCENES.get(id);
		if (s != null && !s.mother || w.said() < MET) {
			toward(mob, player, STANDS);
			return;
		}
		BlockPos gate = w.gate().orElse(null);
		if (gate != null && !mob.blockPosition().closerThan(gate, 6.0)) {
			Brawl.flyOver(mob, Vec3.atBottomCenterOf(gate), Solmeri.STEP + 4);
		} else {
			mob.getNavigation().stop();
			mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
		}
	}

	private static void toward(PathfinderMob mob, Player player, double near) {
		double d = mob.distanceTo(player);
		mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
		if (d > near * 3.0 || Brawl.flying(mob) && d > near) {
			Brawl.flyTo(mob, player);
		} else if (d > near) {
			mob.getNavigation().moveTo(player, 0.9);
		} else {
			mob.getNavigation().stop();
		}
	}

	// ---- afterwards ------------------------------------------------------------------------------------------------------------

	/** Met again: taken home, she comes to {@code player} and keeps about them; left at the gate, she stays by the door she is at. */
	private static void again(PathfinderMob mob, ServerPlayer player) {
		Known k = player.getAttached(KNOWN);
		if (k == null || k.how() != How.HOME) {
			if (mob.distanceTo(player) < 10.0F) {
				mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
			}
			return;
		}
		if (mob.distanceTo(player) > KEEPS || Brawl.flying(mob)) {
			toward(mob, player, 2.5);
		} else {
			mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
			if (GREETED.add(mob)) {
				say(mob, "after.home");
			}
		}
	}

	private static void atFarm(ServerLevel level, PathfinderMob mob, Farm farm) {
		Player near = level.getNearestPlayer(mob, 8.0);
		if (near != null) {
			mob.getLookControl().setLookAt(near, 30.0F, 30.0F);
		}
		Vec3 at = Vec3.atBottomCenterOf(farm.yard());
		if (mob.position().distanceTo(at) > STRAYS) {
			Brawl.flyOver(mob, at, Solmeri.STEP + 4);
		} else if (!Brawl.flying(mob) && mob.getNavigation().isDone() && mob.getRandom().nextInt(IDLE_EVERY) == 0) {
			RandomSource random = mob.getRandom();
			mob.getNavigation().moveTo(at.x + (random.nextDouble() * 2.0 - 1.0) * STROLL, at.y, at.z + (random.nextDouble() * 2.0 - 1.0) * STROLL / 2.0, 0.7);
		}
	}

	/** {@code npc}'s talk screen, if it is one of them with something of their own to say to {@code player}, or nothing. */
	static boolean talk(ServerPlayer player, PathfinderMob npc) {
		if (npc.hasAttached(FARM)) {
			ZFighterNpcs.ask(player, npc, Component.translatable("talk.jaymospowers.solmeri.child.after.farm", npc.getAttached(FARM).farmer()), List.of());
			return true;
		}
		if (!npc.entityTags().contains(GUEST_TAG)) {
			// (her mother, at the edge of the field, has nothing to say to anybody)
			return !Solmeri.child(npc) && npc == SolmereCameDown.who(player, TALE, "hesta");
		}
		UUID id = player.getUUID();
		With w = player.getAttached(WITH);
		if (w != null && w.said() == MET && !SCENES.containsKey(id) && WARRIORS.getOrDefault(id, List.of()).contains(npc)) {
			if (w.gate().isPresent() && npc.blockPosition().closerThan(w.gate().get(), 12.0)) {
				ZFighterNpcs.ask(player, npc, words("warrior.never"), List.of(Option.of("talk.jaymospowers.solmeri.child.ask.leave", true, () -> leave(player, npc))));
			}
			return true;
		}
		Known k = player.getAttached(KNOWN);
		if (k != null && AGAINS.get(id) == npc) {
			ZFighterNpcs.ask(player, npc, words(k.how() == How.HOME ? "after.home" : "after.gate"), List.of());
			if (k.how() == How.GATE) {
				AFTERS.add(new After(npc, words("after.calf"), npc.level().getGameTime() + SAYS));
			}
		}
		return true;
	}

	// ---- every tick --------------------------------------------------------------------------------------------------------------

	private static void forget(UUID id) {
		for (Map<UUID, PathfinderMob> map : List.of(BODIES, MOTHERS, AGAINS)) {
			PathfinderMob mob = map.remove(id);
			if (mob != null) {
				mob.discard();
			}
		}
		clear(WARRIORS.remove(id));
		SCENES.remove(id);
		NEXT.remove(id);
	}

	private static void tick(MinecraftServer server) {
		int ticks = server.getTickCount();
		AFTERS.removeIf(a -> {
			if (a.who().isRemoved()) {
				return true;
			}
			if (a.who().level().getGameTime() < a.at()) {
				return false;
			}
			Solmeri.say(a.who(), a.words());
			return true;
		});
		boolean look = ticks % LOOKS == 4, motes = ticks % MOTES == 0;
		if (!look && !motes) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			With w = player.getAttached(WITH);
			if (w == null) {
				continue;
			}
			long now = player.level().getGameTime();
			if (motes && w.said() == MET && player.level().dimension() == Solmere.LEVEL && !SCENES.containsKey(player.getUUID())) {
				motes(player, w);
			}
			if (!look) {
				continue;
			}
			if (!SolmereCameDown.told(player, TALE, "instance").equals(w.instance())) {
				// (the tale is over without them)
				com.jaymospowers.JaymosPowers.LOGGER.info("[probe] WITH dropped: told {} has {}", SolmereCameDown.told(player, TALE, "instance"), w);
				player.removeAttached(WITH);
				forget(player.getUUID());
				continue;
			}
			if (w.said() == GATE && now >= NEXT.getOrDefault(player.getUUID(), 0L)) {
				List<PathfinderMob> warriors = WARRIORS.remove(player.getUUID());
				if (warriors != null) {
					warriors.stream().filter(m -> !m.isRemoved()).forEach(m -> SolmereThrone.go(m, now));
				}
			}
			carry(player, w, now);
		}
		if (look) {
			gone(server);
			meetAgain(server);
		}
	}

	/** A few motes for {@code player} alone: gold toward her house, white toward the gate. */
	private static void motes(ServerPlayer player, With w) {
		ServerLevel level = player.level();
		Vec3 eye = player.getEyePosition();
		RandomSource random = player.getRandom();
		for (int i = 0; i < 2; i++) {
			boolean home = i == 0;
			BlockPos to = (home ? w.house() : w.gate()).orElse(null);
			if (to == null) {
				continue;
			}
			Vec3 way = Vec3.atCenterOf(to).subtract(eye).normalize();
			double off = 2.0 + random.nextDouble() * 5.0;
			Vec3 at = eye.add(way.scale(off)).add((random.nextDouble() - 0.5) * 0.8, (random.nextDouble() - 0.5) * 0.8, (random.nextDouble() - 0.5) * 0.8);
			if (home) {
				level.sendParticles(player, GOLD, true, false, at.x, at.y, at.z, 2, 0.08, 0.08, 0.08, 0.0);
			} else {
				level.sendParticles(player, ParticleTypes.END_ROD, true, false, at.x, at.y, at.z, 0, way.x, way.y, way.z, 0.1);
			}
		}
	}

	private static void gone(MinecraftServer server) {
		CARRIED_OFF.removeIf(mob -> {
			if (!mob.isRemoved() && mob.getVehicle() != null) {
				return false;
			}
			mob.discard();
			return true;
		});
		for (Iterator<Map.Entry<UUID, PathfinderMob>> it = MOTHERS.entrySet().iterator(); it.hasNext();) {
			PathfinderMob mob = it.next().getValue();
			if (mob.isRemoved() || !(mob.level() instanceof ServerLevel level) || level.getNearestPlayer(mob, Solmeri.AWAKE) == null) {
				mob.discard();
				it.remove();
			}
		}
		for (Iterator<Map.Entry<UUID, List<PathfinderMob>>> it = WARRIORS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, List<PathfinderMob>> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			boolean over = player == null || !player.hasAttached(WITH) || player.level().dimension() != Solmere.LEVEL;
			e.getValue().removeIf(m -> {
				if (!m.isRemoved() && !over && m.level() instanceof ServerLevel level && level.getNearestPlayer(m, Solmeri.AWAKE) != null) {
					return false;
				}
				m.discard();
				return true;
			});
			if (over) {
				it.remove();
			}
		}
	}

	/** Whoever knows her, and is on Solmere: she is there. */
	private static void meetAgain(MinecraftServer server) {
		ServerLevel solmere = server.getLevel(Solmere.LEVEL);
		AGAINS.entrySet().removeIf(e -> {
			PathfinderMob mob = e.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (!mob.isRemoved() && player != null && player.level() == mob.level() && mob.distanceTo(player) < Solmeri.AWAKE) {
				return false;
			}
			mob.discard();
			return true;
		});
		if (solmere == null || !SolmereMap.ready()) {
			return;
		}
		for (ServerPlayer player : solmere.players()) {
			Known k = player.getAttached(KNOWN);
			if (k == null || k.how() == How.STAY || AGAINS.containsKey(player.getUUID()) || player.hasAttached(WITH) || SolmereVisitors.crossed(player) || !rides(player)
				|| ZFighterPodTrip.flying(player) || !down(player)) {
				continue;
			}
			Vec3 at = null;
			if (k.how() == How.HOME) {
				double turn = player.getRandom().nextDouble() * Math.PI * 2.0;
				Vec3 off = player.position().add(Math.cos(turn) * AGAIN, 12.0, Math.sin(turn) * AGAIN);
				// (out of the sky; indoors, she waits till they are out again)
				at = solmere.canSeeSky(player.blockPosition().above()) && solmere.canSeeSky(BlockPos.containing(off)) ? off : null;
			} else {
				BlockPos door = SolmereCameDown.door(solmere, player, "tavi");
				at = door == null ? null : Vec3.atBottomCenterOf(door);
			}
			PathfinderMob mob = at == null ? null : her(solmere, at, k.name(), k.look());
			if (mob != null) {
				AGAINS.put(player.getUUID(), mob);
			}
		}
	}
}
