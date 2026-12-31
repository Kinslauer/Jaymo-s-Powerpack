package com.jaymoskingdoms;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The first time another world falls that can be seen from home, a hermit comes to your door (Andy's Sky-watchers picks, 2026-12-30):
 * somebody you've most likely never met, who has walked a long way with the oldest of their charts under one arm, because they'd sooner you
 * heard it from a person. They come up on foot while you're at home (or out of doors, if it's closing in and you haven't been), knock if
 * there's a door in the way, say what's coming, give you the chart, and can be asked all a hermit can ({@link SkyWatchers}). Then they walk
 * off, and from then on it's they who write ({@link SkyLetters}). Once for each player, ever.
 */
final class HermitCaller {
	/** On the one who has come. */
	static final String TAG = "jaymoskingdoms.hermit_caller";
	// ---- tuning ----
	private static final int EVERY = 10, LOOK_EVERY = 100;
	/** At home is this near your bed (blocks). */
	private static final double AT_HOME = 24.0;
	/** They come from between this far off and so much farther (blocks), and are gone for good this far off again, or after so long (ticks). */
	private static final int FROM = 18, FROM_MORE = 12;
	private static final double GONE = 28.0;
	private static final int LEAVES = 900;
	/** Near enough to speak; near enough to knock at whatever is between; how often they knock; and how long they'll look for you (ticks). */
	private static final double SPEAKS = 3.2, KNOCKS = 9.0;
	private static final int KNOCK_EVERY = 80, LOOKS_FOR = 2400;
	/** They stay for this long after you've stopped asking (ticks). */
	private static final int STAYS = 160;
	private static final int LINES = 2;
	private static final double SPEECH = 16.0;
	private static final String K = "talk.jaymoskingdoms.watch.caller.";
	/** The chart they leave with you (a lore book). */
	static final String CHART = "an_old_sky_chart";

	/** On a player: a hermit has been to their door. */
	static final AttachmentType<Boolean> CALLED = AttachmentRegistry.create(JaymosKingdoms.id("hermit_called"), b -> b.persistent(Codec.BOOL).copyOnDeath());

	private static final class Call {
		final UUID hermit;
		final long since;
		/** When they last knocked, when they last had something to say to you or you to them (0: not yet met), and when they turned to go (0: not yet). */
		long knocked, spoke, left;

		Call(UUID hermit, long since) {
			this.hermit = hermit;
			this.since = since;
		}
	}

	/** Who's been called on just now, by player. */
	private static final Map<UUID, Call> CALLS = new HashMap<>();

	private HermitCaller() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("hermit caller attachment: {}", CALLED);
		ServerTickEvents.END_SERVER_TICK.register(HermitCaller::tick);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			// (one the server was stopped on: they'll come again)
			if (is(entity) && CALLS.values().stream().noneMatch(c -> c.hermit.equals(entity.getUUID()))) {
				level.getServer().execute(() -> {
					if (!entity.isRemoved() && CALLS.values().stream().noneMatch(c -> c.hermit.equals(entity.getUUID()))) {
						McaCompat.vanish(entity);
					}
				});
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> CALLS.clear());
	}

	static boolean is(net.minecraft.world.entity.Entity e) {
		return e.entityTags().contains(TAG);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		if (!CALLS.isEmpty()) {
			step(level);
		}
		if (server.getTickCount() % LOOK_EVERY != 0 || !McaCompat.LOADED) {
			return;
		}
		List<SkyWord.Fall> falls = null;
		for (ServerPlayer player : level.players()) {
			if (Boolean.TRUE.equals(player.getAttached(CALLED)) || CALLS.containsKey(player.getUUID())) {
				continue;
			}
			falls = falls == null ? SkyWord.falls(server) : falls;
			if (falls.isEmpty()) {
				return;
			}
			if (due(level, player, falls.stream().anyMatch(f -> f.stage() > 1))) {
				call(level, player);
			}
		}
	}

	/** Whether now's the time: {@code player} is at home, or out of doors with it {@code closing} in, and has nothing else on their hands. */
	private static boolean due(ServerLevel level, ServerPlayer player, boolean closing) {
		if (!player.isAlive() || player.isSpectator() || player.isPassenger() || Crowd.fighting(player) || Menus.asking(player) || StoryScenes.playing(player)) {
			return false;
		}
		ServerPlayer.RespawnConfig bed = player.getRespawnConfig();
		boolean home = bed != null && bed.respawnData().dimension() == Level.OVERWORLD && bed.respawnData().pos().closerToCenterThan(player.position(), AT_HOME);
		return home || (closing || bed == null) && player.onGround() && level.canSeeSky(player.blockPosition().above());
	}

	/** A hermit sets out for {@code player}'s door; null if there's nowhere they could come from. */
	static @Nullable PathfinderMob call(ServerLevel level, ServerPlayer player) {
		BlockPos from = from(level, player);
		if (from == null) {
			return null;
		}
		RandomSource random = level.getRandom();
		PathfinderMob hermit = McaBridge.visitingHermit(level, Vec3.atBottomCenterOf(from), player.blockPosition(), FROM + FROM_MORE + 16, random.nextInt(3), TAG,
			id -> CALLS.put(player.getUUID(), new Call(id, level.getGameTime())));
		if (hermit == null) {
			CALLS.remove(player.getUUID());
		}
		return hermit;
	}

	/** Open ground some way off from {@code player}, about as high as they are. */
	private static @Nullable BlockPos from(ServerLevel level, ServerPlayer player) {
		RandomSource random = level.getRandom();
		for (int i = 0; i < 16; i++) {
			double a = random.nextDouble() * Math.PI * 2.0, r = FROM + random.nextInt(FROM_MORE + 1);
			BlockPos at = BlockPos.containing(player.getX() + Math.cos(a) * r, player.getY(), player.getZ() + Math.sin(a) * r);
			if (!Loaded.made(level, at)) {
				continue;
			}
			at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
			if (Math.abs(at.getY() - player.getBlockY()) <= 8 && level.getFluidState(at.below()).isEmpty() && level.getBlockState(at.below()).isFaceSturdy(level, at.below(), net.minecraft.core.Direction.UP)) {
				return at;
			}
		}
		return null;
	}

	// ---- the call --------------------------------------------------------------------------------------------------------

	private static void step(ServerLevel level) {
		long now = level.getGameTime();
		for (Iterator<Map.Entry<UUID, Call>> it = CALLS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Call> e = it.next();
			Call c = e.getValue();
			if (!(level.getEntity(c.hermit) instanceof PathfinderMob hermit) || !hermit.isAlive()) {
				it.remove();
				continue;
			}
			ServerPlayer player = level.getServer().getPlayerList().getPlayer(e.getKey());
			boolean here = player != null && player.level() == level && player.isAlive() && !player.isSpectator();
			if (c.left == 0 && (!here || c.spoke == 0 && now - c.since > LOOKS_FOR || c.spoke != 0 && player.distanceTo(hermit) > GONE
				|| c.spoke != 0 && !Menus.askedBy(player, hermit) && now - c.spoke > STAYS)) {
				c.left = now;
				if (here && c.spoke != 0) {
					Speech.sayTo(level, hermit, player, line("bye", hermit), Hermits.COLOR);
				}
			}
			if (c.left != 0) {
				if (!here || now - c.left > LEAVES || hermit.distanceTo(player) > GONE && !player.hasLineOfSight(hermit)) {
					McaCompat.vanish(hermit);
					it.remove();
				} else {
					Vec3 off = hermit.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
					Shadowers.walk(hermit, BlockPos.containing(hermit.position().add((off.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : off.normalize()).scale(12.0))), 0.6F);
				}
				continue;
			}
			if (c.spoke != 0) {
				Approaches.hold(hermit, player);
				if (Menus.askedBy(player, hermit)) {
					c.spoke = now;
				}
				continue;
			}
			if (player.distanceTo(hermit) <= SPEAKS && hermit.hasLineOfSight(player)) {
				c.spoke = now;
				meet(level, player, hermit);
				continue;
			}
			Approaches.walk(hermit, player);
			if (now - c.knocked >= KNOCK_EVERY && player.distanceTo(hermit) <= KNOCKS && !hermit.hasLineOfSight(player)) {
				BlockPos door = door(level, hermit.blockPosition());
				if (door != null) {
					if (c.knocked == 0) {
						Speech.say(level, hermit, line("knock", hermit), Hermits.COLOR, SPEECH);
					}
					c.knocked = now;
					Knocking.rap(level, door);
				}
			}
		}
	}

	/** A shut door by {@code at}, or null. */
	private static @Nullable BlockPos door(ServerLevel level, BlockPos at) {
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-3, -1, -3), at.offset(3, 2, 3))) {
			BlockState state = level.getBlockState(p);
			if (state.getBlock() instanceof DoorBlock && !state.getValue(DoorBlock.OPEN)) {
				return p.immutable();
			}
		}
		return null;
	}

	/** They say what they came to say, and hand over the chart. */
	private static void meet(ServerLevel level, ServerPlayer player, PathfinderMob hermit) {
		player.setAttached(CALLED, true);
		if (!player.hasAttached(SkyLetters.FRIEND)) {
			SkyLetters.met(player, hermit);
		}
		List<SkyWord.Fall> falls = SkyWord.falls(level.getServer());
		SkyWord.Fall fall = falls.stream().filter(SkyWord.Fall::home).findFirst().orElse(falls.isEmpty() ? null : falls.get(0));
		Component what = fall == null || fall.home() ? line("home", hermit) : Component.translatable(K + "world." + hermit.getRandom().nextInt(LINES), SkyWord.name(fall.target()));
		ItemStack chart = LoreBooks.book(CHART);
		if (!chart.isEmpty()) {
			player.getInventory().placeItemBackInInventory(chart, Prediction.SERVER_ONLY);
		}
		Approaches.hold(hermit, player);
		List<Menus.Choice> choices = new ArrayList<>();
		choices.add(Menus.Choice.of(Component.translatable(K + "ask"), p -> SkyWatchers.open(p, hermit)));
		choices.add(Menus.Choice.of(Component.translatable(K + "why"), p -> Menus.ask(p, hermit, line("because", hermit), List.of(
			Menus.Choice.of(Component.translatable(K + "ask"), q -> SkyWatchers.open(q, hermit)), Menus.Choice.of(Component.translatable(K + "thanks"), q -> {
			})))));
		choices.add(Menus.Choice.of(Component.translatable(K + "thanks"), p -> {
		}));
		Menus.askNow(player, hermit, line("hello", hermit), List.of(what, line("chart", hermit)), choices);
	}

	private static Component line(String key, PathfinderMob hermit) {
		return Component.translatable(K + key + "." + hermit.getRandom().nextInt(LINES));
	}

	/** An operator's {@code /skywatch caller}: one comes now, been before or not. */
	static LiteralArgumentBuilder<CommandSourceStack> command() {
		return Commands.literal("caller").executes(c -> {
			ServerPlayer player = c.getSource().getPlayerOrException();
			return !CALLS.containsKey(player.getUUID()) && call(player.level(), player) != null ? 1 : 0;
		});
	}
}
