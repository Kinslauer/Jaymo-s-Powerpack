package com.jaymospowers.power.zfighter.solmere;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.brawl.Brawl;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.vehicle.ContainerEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * How the {@link Solmeri} take a visitor to Solmere (Andy, 2026-12-23: "they also really dont like visitors, as they want to
 * keep the place a secret"). A visitor is told to go as soon as one of them can say it, has a day, is told again near its end,
 * and is set upon when it is up. Coming back doesn't start a new day until they have been away three. Before that, a visitor
 * crosses them by striking one of them, by stealing (what is in their chests, or the gold and gems out of their walls) within
 * sight of one, or by setting foot in the great castle uninvited; elsewhere they are only warned off. Once crossed, the city is
 * after them until they leave Solmere or die. Whoever has beaten a warrior in a fair duel ({@link SolmereDuel}) may stay as long
 * as they like and walk into the castle; whoever holds the throne ({@link SolmereThrone}) is one they obey. Whoever
 * carries the unanswered letter ({@link SolmereHearing}) gets a hearing: only a blow crosses them. One
 * born Solmeri is one of their own, and may do all that from the start.
 */
public final class SolmereVisitors {
	/** The great castle (its walls and towers; the causeway up to it is outside). */
	static final int CASTLE_X0 = -606, CASTLE_X1 = -296, CASTLE_Z0 = -156, CASTLE_Z1 = 74;
	/** This near its walls a visitor is told to turn back. */
	static final int CASTLE_WARNS = 48;
	/** A visitor's day, when they are told again, and how long away (ticks) starts a new one. */
	static final int DAY = 24000, TOLD_AGAIN = 18000;
	static final long AWAY = 3 * 24000L;
	/** One of them this near sees a theft. */
	static final double SEES = 32.0;
	/** One this near is sent over to tell a visitor what they are to be told, and says it from here. */
	static final double SENT = 80.0, SAYS_FROM = 5.0;
	/** Between warnings at the castle, and between sneers (ticks). */
	static final int WARN_GAP = 200, SNEER_GAP = 1200;
	/** What they would call stealing out of their walls. */
	static final TagKey<Block> VALUABLES = TagKey.create(Registries.BLOCK, JaymosPowers.id("solmere_valuables"));

	/**
	 * A visitor: how long they have been here (ticks, this day of theirs), when they were last here, how much they have been told
	 * (0 nothing, 1 to go, 2 that their day is nearly up, 3 that it is up), whether they have crossed anyone, and whether they won the right to stay.
	 */
	record Visit(int here, long last, int told, boolean crossed, boolean earned) {
		static final Codec<Visit> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("here").forGetter(Visit::here),
			Codec.LONG.fieldOf("last").forGetter(Visit::last),
			Codec.INT.fieldOf("told").forGetter(Visit::told),
			Codec.BOOL.fieldOf("crossed").forGetter(Visit::crossed),
			Codec.BOOL.fieldOf("earned").forGetter(Visit::earned)).apply(i, Visit::new));
		static final Visit NONE = new Visit(0, 0L, 0, false, false);

		Visit crossed(boolean yes) {
			return new Visit(here, last, told, yes, earned);
		}
	}

	static final AttachmentType<Visit> VISIT = AttachmentRegistry.create(JaymosPowers.id("solmere_visit"),
		builder -> builder.persistent(Visit.CODEC).copyOnDeath());

	/** Whoever is on their way to tell a visitor something. */
	private static final Map<UUID, UUID> SENT_TO = new HashMap<>();
	private static final Map<UUID, Long> WARNED = new HashMap<>(), SNEERED = new HashMap<>();
	/** An open chest of theirs: the menu, and how much was in it at the last look. */
	private record Open(AbstractContainerMenu menu, int count) {
	}

	private static final Map<UUID, Open> OPEN = new HashMap<>();
	private static @Nullable Method byPlayer;

	static {
		if (FabricLoader.getInstance().isModLoaded("jaymoskingdoms")) {
			try {
				byPlayer = Class.forName("com.jaymoskingdoms.Placed").getMethod("any", ServerLevel.class, BlockPos.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				byPlayer = null;
			}
		}
	}

	private SolmereVisitors() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(SolmereVisitors::tick);
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> {
			if (player instanceof ServerPlayer p && level instanceof ServerLevel server) {
				broke(server, p, pos, state, blockEntity);
			}
			return true;
		});
		ServerPlayerEvents.AFTER_RESPAWN.register((was, now, alive) -> forgive(now));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SENT_TO.clear();
			WARNED.clear();
			SNEERED.clear();
			OPEN.clear();
		});
	}

	// ---- where they stand -------------------------------------------------------------------------------------------------

	public static boolean inCastle(BlockPos at) {
		return at.getX() >= CASTLE_X0 && at.getX() <= CASTLE_X1 && at.getZ() >= CASTLE_Z0 && at.getZ() <= CASTLE_Z1 && at.getY() > 64;
	}

	private static boolean byCastle(BlockPos at) {
		return at.getX() >= CASTLE_X0 - CASTLE_WARNS && at.getX() <= CASTLE_X1 + CASTLE_WARNS && at.getZ() >= CASTLE_Z0 - CASTLE_WARNS
			&& at.getZ() <= CASTLE_Z1 + CASTLE_WARNS && at.getY() > 64;
	}

	static Visit of(ServerPlayer player) {
		return player.getAttachedOrElse(VISIT, Visit.NONE);
	}

	/** Whether the Solmeri are after {@code player}. */
	static boolean crossed(ServerPlayer player) {
		return of(player).crossed() && !SolmereThrone.holds(player) && !SolmereChild.carries(player);
	}

	/** Kingdoms' tag on a player born Solmeri: one of their own, who needs nobody's leave. */
	static final String BLOOD_TAG = "jaymoskingdoms_heritage_solmeri";

	/** Whether {@code player} beat a warrior, or was born one of them. */
	static boolean earned(ServerPlayer player) {
		return of(player).earned() || player.entityTags().contains(BLOOD_TAG);
	}

	/** Whether {@code player} beat a warrior, was born here, or holds the throne: they may stay, and go into the castle. */
	static boolean welcome(ServerPlayer player) {
		return earned(player) || SolmereThrone.holds(player);
	}

	static void earn(ServerPlayer player) {
		Visit v = of(player);
		player.setAttached(VISIT, new Visit(v.here(), v.last(), v.told(), false, true));
	}

	/** Whatever they did, it is over: they are gone, or dead. */
	private static void forgive(ServerPlayer player) {
		Visit v = of(player);
		if (v.crossed()) {
			player.setAttached(VISIT, v.crossed(false));
		}
	}

	/** {@code player} has crossed them; {@code key}: what the nearest of them says to it. */
	static void cross(ServerPlayer player, String key) {
		Visit v = of(player);
		if (SolmereChild.carries(player)) {
			// (nobody lifts a hand to whoever has the child with them)
			return;
		}
		if (SolmereHearing.carries(player) && !key.equals("struck") && !key.equals("child")) {
			return;
		}
		if (v.crossed() || SolmereThrone.holds(player) || player.isCreative() || player.isSpectator()) {
			return;
		}
		player.setAttached(VISIT, v.crossed(true));
		SENT_TO.remove(player.getUUID());
		SolmereDuel.broken(player);
		PathfinderMob near = Solmeri.nearest(player.level(), player, SEES);
		if (near != null) {
			Solmeri.say(near, Solmeri.line(near, "crossed." + key, 2));
		}
	}

	// ---- what crosses them ------------------------------------------------------------------------------------------------

	/** {@code player} struck {@code victim}, one of them. */
	static void struck(ServerPlayer player, LivingEntity victim) {
		if (!SolmereDuel.allowed(player, victim) && !SolmereTesters.struck(player, victim) && !SolmereThrone.allowed(player, victim)) {
			cross(player, Solmeri.child(victim) ? "child" : "struck");
		}
	}

	/** Whether one of them is near enough to see what {@code player} does. */
	private static boolean seen(ServerPlayer player) {
		return Solmeri.nearest(player.level(), player, SEES) != null;
	}

	private static void broke(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state, @Nullable BlockEntity block) {
		if (level.dimension() == Solmere.LEVEL && Solmere.inHomeland(pos.getX(), pos.getZ()) && (state.is(VALUABLES) || block instanceof Container c && !c.isEmpty())
			&& !players(level, pos) && !SolmereReturn.ours(player, pos) && seen(player)) {
			cross(player, "stole");
		}
	}

	/** Whether some player put the block at {@code pos} there. */
	private static boolean players(ServerLevel level, BlockPos pos) {
		if (byPlayer == null) {
			return false;
		}
		try {
			return Boolean.TRUE.equals(byPlayer.invoke(null, level, pos));
		} catch (ReflectiveOperationException | RuntimeException e) {
			byPlayer = null;
			return false;
		}
	}

	/** Every tick with a chest of theirs open: less in it than a moment ago is a theft. */
	private static void chest(ServerLevel level, ServerPlayer player) {
		AbstractContainerMenu menu = player.containerMenu;
		if (menu == player.inventoryMenu || !Solmere.inHomeland(player.getBlockX(), player.getBlockZ())) {
			OPEN.remove(player.getUUID());
			return;
		}
		int count = 0;
		boolean theirs = false;
		for (Slot slot : menu.slots) {
			if (slot.container instanceof BlockEntity block ? !players(level, block.getBlockPos()) : slot.container instanceof CompoundContainer
				|| slot.container instanceof ContainerEntity) {
				theirs = true;
				count += slot.getItem().getCount();
			}
		}
		Open was = OPEN.get(player.getUUID());
		if (theirs && was != null && was.menu() == menu && count < was.count() && !SolmereReturn.ours(player, player.blockPosition()) && seen(player)) {
			cross(player, "stole");
		}
		if (theirs) {
			OPEN.put(player.getUUID(), new Open(menu, count));
		}
	}

	// ---- their day here ---------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		boolean second = server.getTickCount() % 20 == 0;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.level().dimension() != Solmere.LEVEL) {
				if (second && player.hasAttached(VISIT)) {
					forgive(player);
				}
				continue;
			}
			chest(player.level(), player);
			if (second && !player.isSpectator() && player.isAlive()) {
				visit(player.level(), player);
			}
		}
	}

	private static void visit(ServerLevel level, ServerPlayer player) {
		long now = level.getGameTime();
		Visit v = of(player);
		if (v.last() == 0L || now - v.last() > AWAY) {
			// (a new day of theirs)
			v = new Visit(0, now, 0, false, v.earned());
		}
		if (SolmereChild.carries(player) || SolmereHearing.carries(player) && !v.crossed()) {
			// (whoever brings the letter is heard first, and whoever brings the child sees her home: their day waits)
			player.setAttached(VISIT, new Visit(v.here(), now, v.told(), false, v.earned()));
			return;
		}
		v = new Visit(Math.min(v.here() + 20, DAY * 2), now, v.told(), v.crossed(), v.earned());
		player.setAttached(VISIT, v);
		if (player.isCreative() || v.crossed()) {
			return;
		}
		if (welcome(player)) {
			if (SolmereArms.ringward(player) && !SolmereThrone.holds(player)) {
				sneer(level, player, now, "sneer.ringward", 4);
			}
			return;
		}
		if (inCastle(player.blockPosition())) {
			cross(player, "castle");
			return;
		}
		if (byCastle(player.blockPosition()) && now - WARNED.getOrDefault(player.getUUID(), -10000L) > WARN_GAP) {
			PathfinderMob guard = Solmeri.nearest(level, player, SEES);
			if (guard != null) {
				WARNED.put(player.getUUID(), now);
				guard.getLookControl().setLookAt(player, 30.0F, 30.0F);
				Solmeri.say(guard, Solmeri.line(guard, "warn.castle", 3));
			}
			return;
		}
		if (due(v) > v.told()) {
			PathfinderMob teller = Solmeri.nearest(level, player, SENT);
			if (teller != null && !SolmereDuel.dueling(teller) && !teller.isPassenger()) {
				SENT_TO.put(player.getUUID(), teller.getUUID());
			}
		} else {
			sneer(level, player, now, "sneer", 8);
		}
	}

	/** Now and then whoever is near has something to say of {@code player}: one of {@code n} ways to say {@code key}. */
	private static void sneer(ServerLevel level, ServerPlayer player, long now, String key, int n) {
		if (now - SNEERED.getOrDefault(player.getUUID(), now - SNEER_GAP / 2) > SNEER_GAP) {
			PathfinderMob near = Solmeri.nearest(level, player, 10.0);
			if (near != null) {
				SNEERED.put(player.getUUID(), now);
				Solmeri.say(near, Solmeri.line(near, key, n));
			}
		} else {
			SNEERED.putIfAbsent(player.getUUID(), now);
		}
	}

	/** What a visitor ought to have been told by now. */
	static int due(Visit v) {
		return v.here() >= DAY ? 3 : v.here() >= TOLD_AGAIN ? 2 : 1;
	}

	/** Whether {@code mob} is off to tell a visitor something: they fly over and say it. */
	static boolean errand(ServerLevel level, PathfinderMob mob, long now) {
		if (SENT_TO.isEmpty()) {
			return false;
		}
		for (Map.Entry<UUID, UUID> e : SENT_TO.entrySet()) {
			if (!e.getValue().equals(mob.getUUID())) {
				continue;
			}
			if (!(level.getPlayerByUUID(e.getKey()) instanceof ServerPlayer player) || !player.isAlive() || SolmereHearing.carries(player) || SolmereChild.carries(player) || mob.distanceTo(player) > SENT * 1.5) {
				SENT_TO.remove(e.getKey());
				return false;
			}
			if (mob.distanceTo(player) > SAYS_FROM) {
				Brawl.flyTo(mob, player);
				return true;
			}
			SENT_TO.remove(e.getKey());
			Visit v = of(player);
			int due = due(v);
			mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
			if (due == 3) {
				player.setAttached(VISIT, new Visit(v.here(), v.last(), due, false, v.earned()));
				cross(player, "day");
			} else {
				Solmeri.say(mob, Solmeri.line(mob, due == 1 ? "warn.go" : "warn.soon", 3));
				player.setAttached(VISIT, new Visit(v.here(), v.last(), due, v.crossed(), v.earned()));
			}
			return true;
		}
		return false;
	}
}
