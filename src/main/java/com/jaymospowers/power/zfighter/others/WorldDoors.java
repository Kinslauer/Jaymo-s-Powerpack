package com.jaymospowers.power.zfighter.others;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.Stacked;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.past.Candlehall;
import com.jaymospowers.past.Cases;
import com.jaymospowers.past.PastDays;
import com.jaymospowers.past.PastVisits;
import com.jaymospowers.power.arsenal.ArsenalPlaces;
import com.jaymospowers.power.arsenal.ArsenalPower;
import com.jaymospowers.power.arsenal.ArsenalStanding;
import com.jaymospowers.power.chrono.future.Future;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.farwatch.FarwatchJoining;
import com.jaymospowers.power.zfighter.farwatch.FarwatchRecovers;
import com.jaymospowers.power.zfighter.farwatch.hold.FarwatchHold;
import com.jaymospowers.power.zfighter.farwatch.hold.HoldDoors;
import com.jaymospowers.power.zfighter.farwatch.hold.HoldPlan;
import com.jaymospowers.power.zfighter.farshore.FarShore;
import com.jaymospowers.power.zfighter.farshore.ShoreWorld;
import com.jaymospowers.power.zfighter.incursion.LostWorlds;
import com.jaymospowers.power.zfighter.wroth.Wroth;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A door from one world to another (Andy's picks, 2026-12-29; {@code docs/Other-Overworlds-Plan.md}), opened with the Latchlight or
 * the Waydial ({@link DoorThings}), or by an Arsenal who has learned how with neither.
 * <ul>
 * <li><b>Where to</b>: any world you've stood in ({@link #STOOD}), and the Hush, which nobody was ever there to shut; and
 * with a Waydial, the Farwatch's hold ({@link FarwatchHold}). Not a room
 * out of the world, the dark between the worlds, or another time ({@link #SHUT}).</li>
 * <li><b>Where it comes out</b>: between two worlds of the same land ({@link Others#SAME_LAND}) the very spot you're standing on;
 * anywhere else, where you last stood there. Always the nearest open, solid ground ({@link WayOut}); if that spot is under the
 * sea, the nearest shore.</li>
 * <li><b>How long</b>: it opens at once, even in a fight, stands {@link #OPEN} ticks from when the far side is ready, and you
 * wait {@link #REST} ticks for your next. Anybody and anything goes through, both ways ({@link ArsenalStanding#through}).</li>
 * </ul>
 * Nothing waits on land being made: the far side is asked for and looked at once it's there. Doors aren't saved; a stopping server
 * shuts them.
 */
public final class WorldDoors {
	// ---- tuning ----
	/** How long it stands open, how long till the next, and how long the far side may take to be ready (ticks). */
	static final int OPEN = 400, REST = 6000, LATEST = 900;
	/** How often it's noted where each player stands, and how far they must have moved for it (blocks). */
	private static final int LOOKS = 100;
	private static final double MOVED = 8.0;
	/** Looking for a shore: how far apart the looks are (blocks), how many there are in all, and how many a tick. */
	private static final int SHORE_STEP = 48, SHORE_LOOKS = 625, SHORE_TICK = 12;
	/** How far off a door is drawn (blocks), how often it's told of, and how often its land is asked for again (ticks). */
	private static final double SEEN = 96.0;
	private static final int TELLS = 5, KEEPS = 40;
	/** An Arsenal learns to do it with bare hands by going through so many doors of their own. */
	static final int LEARNS = 3;

	/** How it was opened. */
	public static final int LATCH = 0, DIAL = 1, HANDS = 2;
	/** Or by one of the round doors in the Farwatch's hold ({@link HoldDoors}): what a Waydial finds, without one. */
	public static final int GATE = 3;

	/** Where no door goes: rooms outside the world, the dark between worlds, a falling one, a trial, and other times. */
	private static final Set<String> SHUT = Set.of("jaymospowers:arsenal_pocket", "jaymospowers:best_day", "jaymospowers:time_chamber", "jaymospowers:deep_space", "jaymospowers:falling_world", "jaymospowers:inside_black", "jaymospowers:parthenon",
		"jaymospowers:pangaea_trial", "jaymospowers:future", "jaymospowers:past", "jaymospowers:past_too", "jaymospowers:guttering", "jaymospowers:tinkerer_years", "jaymoskingdoms:long_defence", "jaymospowers:high_sky", "jaymoskingdoms:pocket", "jaymoskingdoms:proving_grounds");

	/** On a player: every world they've stood in, by its id, and where they last did. Kept through death. */
	public static final AttachmentType<Map<String, Vec3>> STOOD = AttachmentRegistry.create(JaymosPowers.id("world_stood"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Vec3.CODEC)).copyOnDeath());
	/** On an Arsenal: how many of their own doors they've been through. */
	public static final AttachmentType<Integer> LEARNED = AttachmentRegistry.create(JaymosPowers.id("world_door_learned"),
		b -> b.persistent(Codec.INT).copyOnDeath().syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));
	/** On whoever came to the Wroth by a door: it doesn't put them out ({@link Wroth#stays}). Gone once they leave. */
	public static final AttachmentType<Boolean> VISITS = AttachmentRegistry.create(JaymosPowers.id("wroth_by_door"), b -> b.persistent(Codec.BOOL).copyOnDeath());

	/** Server → client: choose a world, for a door opened {@code how}; or, on a Waydial with a second ring, a day from {@code first} to {@code last} (none if that's before it; those before {@code thin} are thinned: {@link PastDays#near}), or one of the {@code times} outside those ({@link #TIME}). */
	public record Menu(int how, List<String> worlds, int first, int last, int thin, List<String> times) implements CustomPacketPayload {
		public static final Type<Menu> TYPE = new Type<>(JaymosPowers.id("world_door_menu"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Menu> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Menu::how,
			ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Menu::worlds,
			ByteBufCodecs.VAR_INT, Menu::first,
			ByteBufCodecs.VAR_INT, Menu::last,
			ByteBufCodecs.INT, Menu::thin,
			ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Menu::times,
			Menu::new);

		@Override
		public Type<Menu> type() {
			return TYPE;
		}
	}

	/** A Waydial turned to a day has this before its number, in place of a world. */
	public static final String DAY = "day ";
	/** And one turned to a time outside the days that are kept has this before what it's called ({@link PastVisits#TIMES}, {@link #CITY}, {@link #BACK}). */
	public static final String TIME = "time ", CITY = "city", BACK = "back";

	/** Client → server: a door to {@code world} (or a day: {@link #DAY}); with none, an Arsenal asks for the menu. */
	public record Pick(int how, String world) implements CustomPacketPayload {
		public static final Type<Pick> TYPE = new Type<>(JaymosPowers.id("world_door_pick"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Pick> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Pick::how,
			ByteBufCodecs.STRING_UTF8, Pick::world,
			Pick::new);

		@Override
		public Type<Pick> type() {
			return TYPE;
		}
	}

	/** A door as it's drawn: where it stands and faces, how it was opened, the light of the world through it, and when it opened and shuts (the Overworld's game time; {@code shuts} 0: the far side isn't ready). */
	public record Seen(Vec3 at, float yaw, int how, int light, long opened, long shuts) {
		static final StreamCodec<RegistryFriendlyByteBuf, Seen> CODEC = StreamCodec.of((buf, s) -> {
			Vec3.STREAM_CODEC.encode(buf, s.at);
			buf.writeFloat(s.yaw);
			buf.writeByte(s.how);
			buf.writeInt(s.light);
			buf.writeVarLong(s.opened);
			buf.writeVarLong(s.shuts);
		}, buf -> new Seen(Vec3.STREAM_CODEC.decode(buf), buf.readFloat(), buf.readByte(), buf.readInt(), buf.readVarLong(), buf.readVarLong()));
	}

	/** Server → client: the doors near you. */
	public record Near(List<Seen> doors) implements CustomPacketPayload {
		public static final Type<Near> TYPE = new Type<>(JaymosPowers.id("world_doors"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Near> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeVarInt(p.doors.size());
			p.doors.forEach(d -> Seen.CODEC.encode(buf, d));
		}, buf -> {
			int n = Math.min(buf.readVarInt(), 64);
			List<Seen> doors = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				doors.add(Seen.CODEC.decode(buf));
			}
			return new Near(doors);
		});

		@Override
		public Type<Near> type() {
			return TYPE;
		}
	}

	/** One door: this side of it, and the far side once there is one. */
	private static final class Door {
		final UUID owner;
		final int how, began;
		final long opened;
		final ArsenalStanding.End near;
		final ResourceKey<Level> from, to;
		final float yaw;
		Vec3 want;
		/** The far side ({@code null} until its land is ready), and when it shuts (the server's tick). */
		ArsenalStanding.@Nullable End far;
		int shuts;
		/** How many places have been looked at for a shore; -1: none yet. */
		int shore = -1;

		Door(UUID owner, int how, int began, long opened, ArsenalStanding.End near, ResourceKey<Level> from, ResourceKey<Level> to, Vec3 want, float yaw) {
			this.owner = owner;
			this.how = how;
			this.began = began;
			this.opened = opened;
			this.near = near;
			this.from = from;
			this.to = to;
			this.want = want;
			this.yaw = yaw;
		}
	}

	private static final List<Door> DOORS = new ArrayList<>();
	/** When each player may open their next (the server's tick), and who has been told of doors they can see. */
	private static final Map<UUID, Integer> READY = new HashMap<>();
	private static final Set<UUID> TOLD = new java.util.HashSet<>();

	private WorldDoors() {
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Menu.TYPE, Menu.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Near.TYPE, Near.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Pick.TYPE, Pick.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Pick.TYPE, (payload, ctx) -> picked(ctx.player(), payload));
		ServerTickEvents.END_SERVER_TICK.register(WorldDoors::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			DOORS.clear();
			READY.clear();
			TOLD.clear();
		});
	}

	// ---------------------------------------------------------------- which worlds

	private static ResourceKey<Level> realm(String id) {
		int colon = id.indexOf(':');
		return ResourceKey.create(Registries.DIMENSION, colon < 0 ? Identifier.withDefaultNamespace(id) : Identifier.fromNamespaceAndPath(id.substring(0, colon), id.substring(colon + 1)));
	}

	/** A world's name, wherever it's shown (both sides). */
	public static Component name(String id) {
		if (id.startsWith(DAY)) {
			return Component.translatable("world_door.jaymospowers.day", id.substring(DAY.length()));
		}
		if (id.startsWith(TIME)) {
			return Component.translatable("world_door.jaymospowers.time." + id.substring(TIME.length()));
		}
		String key = "world_door.jaymospowers." + id.replace(':', '.').replace('/', '.');
		String path = id.substring(id.indexOf(':') + 1).replace('_', ' ').replace('/', ' ');
		return Component.translatableWithFallback(key, path.isEmpty() ? id : Character.toUpperCase(path.charAt(0)) + path.substring(1));
	}

	/** The light that comes through a door to {@code realm}. */
	static int light(ResourceKey<Level> realm) {
		return switch (realm.identifier().toString()) {
			case "minecraft:overworld" -> 0xBFE3FF;
			case "jaymospowers:hush" -> 0xA9E6B4;
			case "jaymospowers:wroth" -> 0xE0503A;
			case "jaymoskingdoms:spared" -> 0xE8D9A8;
			case "minecraft:the_nether" -> 0xFF7A3A;
			case "minecraft:the_end" -> 0xC9A9F0;
			case "jaymospowers:aether" -> 0xFFF0C0;
			case "jaymospowers:candlehall" -> 0xFFC46A;
			case "jaymospowers:farwatch_hold" -> 0xC8B4FF;
			default -> 0xCFD8E8;
		};
	}

	/** Whether {@code realm} is a world, and none of the {@link #SHUT}. */
	public static boolean outside(ResourceKey<Level> realm) {
		return !SHUT.contains(realm.identifier().toString()) && realm != FarwatchHold.LEVEL;
	}

	/** Whether a door can go to {@code realm}: it's there, it isn't one of the {@link #SHUT}, and nothing has become of it. */
	private static boolean open(MinecraftServer server, ResourceKey<Level> realm) {
		if (SHUT.contains(realm.identifier().toString()) || Stacked.level(server, realm) == null) {
			return false;
		}
		for (int i = 0; i < ZFighterSpace.DESTS.length; i++) {
			if (ZFighterSpace.DESTS[i].level() == realm && (LostWorlds.is(server, i) || ShoreWorld.is(i) && !FarShore.open())) {
				return false;
			}
		}
		return true;
	}

	/** Whether {@code player} has ever stood in {@code realm}. */
	static boolean been(ServerPlayer player, ResourceKey<Level> realm) {
		return player.getAttachedOrElse(STOOD, Map.of()).containsKey(realm.identifier().toString());
	}

	/** The same, by a door opened {@code how}: only a Waydial finds the hour the Farwatch have hidden their hold in. */
	static List<ResourceKey<Level>> worlds(ServerPlayer player, int how) {
		List<ResourceKey<Level>> all = worlds(player);
		if (how != DIAL || FarwatchHold.inside(player) || player.level().getServer().getLevel(FarwatchHold.LEVEL) == null) {
			return all;
		}
		List<ResourceKey<Level>> more = new ArrayList<>(all);
		more.add(FarwatchHold.LEVEL);
		return List.copyOf(more);
	}

	/** Every world {@code player} can open a door to from here: those of our own land first. */
	public static List<ResourceKey<Level>> worlds(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		Set<String> stood = player.getAttachedOrElse(STOOD, Map.of()).keySet();
		Set<ResourceKey<Level>> all = new LinkedHashSet<>();
		for (ResourceKey<Level> realm : Others.SAME_LAND) {
			if (realm == Level.OVERWORLD || realm == Others.HUSH || stood.contains(realm.identifier().toString())) {
				all.add(realm);
			}
		}
		stood.stream().sorted().map(WorldDoors::realm).forEach(all::add);
		if (Candlehall.opens(player)) {
			all.add(Candlehall.LEVEL);
		}
		ResourceKey<Level> here = Stacked.realm(player);
		all.removeIf(realm -> realm == here || !open(server, realm));
		return List.copyOf(all);
	}

	/** Where each player stands is noted, for the way back there. */
	private static void note(ServerPlayer player) {
		ResourceKey<Level> here = Stacked.realm(player);
		if (player.hasAttached(VISITS) && here != Wroth.LEVEL) {
			player.removeAttached(VISITS);
		}
		String id = here.identifier().toString();
		if (!outside(here) || !player.isAlive() || player.isSpectator()) {
			return;
		}
		Map<String, Vec3> stood = player.getAttachedOrElse(STOOD, Map.of());
		Vec3 last = stood.get(id);
		// (the first time counts in the air or the water too; after that, only where there's ground under you)
		if (last == null || player.onGround() && last.distanceToSqr(player.position()) > MOVED * MOVED) {
			Map<String, Vec3> now = new HashMap<>(stood);
			now.put(id, player.position());
			player.setAttached(STOOD, Map.copyOf(now));
		}
	}

	/** Where {@code player} last stood in {@code realm}, or, never having been, where a door there would come out. */
	public static Vec3 stood(ServerPlayer player, ResourceKey<Level> realm) {
		return want(player.level().getServer(), player, Stacked.realm(player), realm);
	}

	/** Whether {@code player} came to the Wroth by a door. */
	public static boolean visiting(ServerPlayer player) {
		return player.hasAttached(VISITS);
	}

	// ---------------------------------------------------------------- opening one

	/** (Both sides) Whether {@code player} is an Arsenal who can open one with bare hands. */
	public static boolean learned(Player player) {
		return player.getAttachedOrElse(LEARNED, 0) >= LEARNS && Powers.has(player, ArsenalPower.INSTANCE) && ArsenalPlaces.unlocked(player);
	}

	private static boolean may(ServerPlayer player, int how) {
		return player.isAlive() && !player.isSpectator() && (how == HANDS ? learned(player) : how == GATE ? HoldDoors.by(player) != null : DoorThings.holds(player, how));
	}

	private static void picked(ServerPlayer player, Pick pick) {
		if (!may(player, pick.how())) {
			return;
		}
		if (pick.world().isEmpty()) {
			ask(player, pick.how());
			return;
		}
		if (pick.world().startsWith(DAY) || pick.world().startsWith(TIME)) {
			if (dials(pick.how())) {
				day(player, pick.world(), pick.how());
			}
			return;
		}
		for (ResourceKey<Level> realm : worlds(player, pick.how())) {
			if (realm.identifier().toString().equals(pick.world())) {
				if (pick.how() == DIAL) {
					DoorThings.set(player, pick.world());
				}
				open(player, realm, pick.how());
				return;
			}
		}
	}

	/** Whether a door opened {@code how} has a Waydial's second ring. */
	private static boolean dials(int how) {
		return how == DIAL || how == GATE;
	}

	/** Where one opened {@code how} would stand: the round door they're at, or in front of them; null when there's no room. */
	private static ArsenalStanding.@Nullable End place(ServerPlayer player, int how) {
		return how == GATE ? HoldDoors.by(player) : ArsenalStanding.near(player);
	}

	/** {@code player} is shown the worlds they can open a door to. */
	public static void ask(ServerPlayer player, int how) {
		if (resting(player)) {
			return;
		}
		List<ResourceKey<Level>> worlds = worlds(player, how);
		int[] days = dials(how) ? days(player) : new int[] {1, 0};
		List<String> times = dials(how) ? times(player) : List.of();
		if (worlds.isEmpty() && days[1] < days[0] && times.isEmpty()) {
			say(player, Component.translatable("message.jaymospowers.world_door.none"));
		} else if (ServerPlayNetworking.canSend(player, Menu.TYPE)) {
			ServerPlayNetworking.send(player, new Menu(how, worlds.stream().map(w -> w.identifier().toString()).toList(), days[0], days[1], PastDays.thin(), times));
		}
	}

	/** The times outside the days that are kept that the second ring turns to as well; in the ruined city, only the way back from it. */
	private static List<String> times(ServerPlayer player) {
		if (!FarwatchJoining.joined(player) || FarwatchRecovers.barred(player)) {
			return List.of();
		}
		if (player.level().dimension() == Future.FUTURE) {
			return List.of(TIME + BACK);
		}
		if (SHUT.contains(Stacked.realm(player).identifier().toString())) {
			return List.of();
		}
		List<String> times = new ArrayList<>(PastVisits.times(player.level().getServer()));
		// (the city after its people, and the oldest last)
		times.add(times.contains("tink") ? 1 : 0, CITY);
		return times.stream().map(TIME::concat).toList();
	}

	/** The first and last day the second ring of {@code player}'s Waydial turns to (none, the last before the first): the Farwatch fit one for their own, and it turns further as they're promoted. */
	private static int[] days(ServerPlayer player) {
		if (!FarwatchJoining.joined(player) || FarwatchRecovers.barred(player) || SHUT.contains(Stacked.realm(player).identifier().toString())) {
			return new int[] {1, 0};
		}
		int[] all = PastVisits.days(player);
		int reach = Cases.reach(player);
		return reach == 0 || all[1] < all[0] ? all : new int[] {Math.max(all[0], all[1] + 1 - reach), all[1]};
	}

	/** A gate to a day gone by, or to another of the {@link #times}, in front of {@code player}. False if there's none such for them (any other reason, they're told). */
	static boolean day(ServerPlayer player, String which) {
		return day(player, which, DIAL);
	}

	private static boolean day(ServerPlayer player, String which, int how) {
		String key = which.startsWith(TIME) ? which.substring(TIME.length()) : null;
		int[] days = days(player);
		int day = 0;
		if (key != null) {
			if (!times(player).contains(which)) {
				return false;
			}
			PastVisits.Time time = PastVisits.time(key);
			day = time == null ? 0 : time.day();
		} else {
			try {
				day = Integer.parseInt(which.substring(DAY.length()));
			} catch (NumberFormatException e) {
				return false;
			}
			if (day < days[0] || day > days[1]) {
				return false;
			}
			day = PastDays.near(day);
		}
		if (resting(player)) {
			return true;
		}
		ArsenalStanding.End near = place(player, how);
		boolean city = CITY.equals(key) || BACK.equals(key);
		if (near == null) {
			say(player, Component.translatable("message.jaymospowers.world_door.no_room"));
			return true;
		}
		if (city) {
			if (CITY.equals(key) && !Future.stands(player)) {
				return true;
			}
			PastVisits.city(player, near);
		} else if (!PastVisits.gate(player, near, day)) {
			say(player, Component.translatable("message.jaymospowers.past.busy"));
			return true;
		}
		if (how == DIAL) {
			DoorThings.set(player, which);
		}
		READY.put(player.getUUID(), player.level().getServer().getTickCount() + REST);
		DoorThings.wait(player, REST);
		player.level().playSound(null, near.pos().x, near.pos().y, near.pos().z, SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1.0F, 0.6F);
		player.level().playSound(null, near.pos().x, near.pos().y, near.pos().z, SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 1.0F, 0.6F);
		say(player, key == null ? Component.translatable("message.jaymospowers.past.opens", day) : Component.translatable("message.jaymospowers.past.opens." + (BACK.equals(key) ? BACK : "time"), name(which)));
		return true;
	}

	/** Whether {@code player} must still wait for their next door (and they're told how long). */
	static boolean resting(ServerPlayer player) {
		int left = READY.getOrDefault(player.getUUID(), 0) - player.level().getServer().getTickCount();
		if (left <= 0 || player.isCreative()) {
			return false;
		}
		int seconds = (left + 19) / 20;
		say(player, Component.translatable("message.jaymospowers.world_door.rests", seconds / 60, String.format(java.util.Locale.ROOT, "%02d", seconds % 60)));
		return true;
	}

	/** (An operator's) {@code player} needn't wait for their next. */
	static void rested(ServerPlayer player) {
		READY.remove(player.getUUID());
		DoorThings.wait(player, 0);
	}

	/** A door to {@code to}, in front of {@code player}. False when none opened (and they're told why). */
	public static boolean open(ServerPlayer player, ResourceKey<Level> to, int how) {
		MinecraftServer server = player.level().getServer();
		if (resting(player)) {
			return false;
		}
		ResourceKey<Level> from = Stacked.realm(player);
		if (from == to || !open(server, to) || SHUT.contains(from.identifier().toString())) {
			say(player, Component.translatable("message.jaymospowers.world_door.not_from_here"));
			return false;
		}
		ArsenalStanding.End near = place(player, how);
		if (near == null) {
			say(player, Component.translatable("message.jaymospowers.world_door.no_room"));
			return false;
		}
		stand(player, from, to, how == GATE ? DIAL : how, near);
		return true;
	}

	/** One stood up for {@code player} by the Farwatch, at {@code near}: to the world a case is on ({@code past.Cases}). */
	public static void open(ServerPlayer player, ResourceKey<Level> to, ArsenalStanding.End near) {
		ResourceKey<Level> from = Stacked.realm(player);
		if (from == to || !open(player.level().getServer(), to)) {
			say(player, Component.translatable("message.jaymospowers.world_door.not_from_here"));
		} else {
			stand(player, from, to, DIAL, near);
		}
	}

	private static void stand(ServerPlayer player, ResourceKey<Level> from, ResourceKey<Level> to, int how, ArsenalStanding.End near) {
		MinecraftServer server = player.level().getServer();
		int now = server.getTickCount();
		DOORS.add(new Door(player.getUUID(), how, now, server.overworld().getGameTime(), near, from, to, want(server, player, from, to), player.getYRot()));
		READY.put(player.getUUID(), now + REST);
		DoorThings.wait(player, REST);
		player.level().playSound(null, near.pos().x, near.pos().y, near.pos().z, how == DIAL ? SoundEvents.CHAIN_PLACE : SoundEvents.FLINTANDSTEEL_USE, SoundSource.PLAYERS, 1.0F, 0.7F);
		player.level().playSound(null, near.pos().x, near.pos().y, near.pos().z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.2F, how == DIAL ? 0.7F : 1.1F);
		say(player, Component.translatable("message.jaymospowers.world_door.opens", name(to.identifier().toString())));
	}

	/** The spot in {@code to}, in that level's own heights, that a door from where {@code player} stands should come out by. */
	private static Vec3 want(MinecraftServer server, ServerPlayer player, ResourceKey<Level> from, ResourceKey<Level> to) {
		if (to == Candlehall.LEVEL) {
			return Candlehall.DOOR;
		}
		if (to == FarwatchHold.LEVEL) {
			return FarwatchHold.at(HoldPlan.door());
		}
		Map<String, Vec3> stood = player.getAttachedOrElse(STOOD, Map.of());
		if (Others.sameLand(to)) {
			if (Others.sameLand(from)) {
				return player.position();
			}
			// (from somewhere else: where you last stood there, or on any of this land)
			for (ResourceKey<Level> realm : List.of(to, Level.OVERWORLD, Others.HUSH, Others.SPARED, Wroth.LEVEL)) {
				Vec3 last = stood.get(realm.identifier().toString());
				if (last != null) {
					return last;
				}
			}
		}
		Vec3 last = stood.get(to.identifier().toString());
		return last != null ? last : Vec3.atBottomCenterOf(server.overworld().getRespawnData().pos());
	}

	private static void say(ServerPlayer player, MutableComponent words) {
		player.sendOverlayMessage(words.withStyle(ChatFormatting.GOLD));
	}

	// ---------------------------------------------------------------- while they stand

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if ((now + player.getId()) % LOOKS == 0) {
				note(player);
			}
		}
		if (now % REST == 0) {
			READY.values().removeIf(at -> at <= now);
		}
		if (DOORS.isEmpty() && TOLD.isEmpty() && !PastVisits.any()) {
			return;
		}
		for (Door door : List.copyOf(DOORS)) {
			if (!stands(server, door, now)) {
				DOORS.remove(door);
			}
		}
		if (now % TELLS == 0 || DOORS.isEmpty() && !PastVisits.any()) {
			tell(server, now);
		}
	}

	/** One door, for one tick. False once it's shut. */
	private static boolean stands(MinecraftServer server, Door door, int now) {
		ServerLevel here = server.getLevel(door.near.dimension()), there = Stacked.level(server, door.to);
		if (here == null || there == null) {
			return false;
		}
		if ((now - door.began) % KEEPS == 0) {
			keep(here, door.near.pos());
			keep(there, door.far == null ? door.want : door.far.pos());
		}
		if (door.far == null) {
			if (now - door.began > LATEST || !seek(server, there, door, now)) {
				fails(server, here, door);
				return false;
			}
			return true;
		}
		if (now >= door.shuts) {
			shut(here, door.near, door.how);
			shut(there, door.far, door.how);
			return false;
		}
		passed(door, ArsenalStanding.through(here, door.near, there, door.far, now), door.to);
		passed(door, ArsenalStanding.through(there, door.far, here, door.near, now), door.from);
		return true;
	}

	private static void keep(ServerLevel level, Vec3 at) {
		level.getChunkSource().addTicketWithRadius(SpaceFlight.KEEP, ChunkPos.containing(BlockPos.containing(at)), 2);
	}

	/** The far side is looked for, once its land is there. False when there's nowhere for it. */
	private static boolean seek(MinecraftServer server, ServerLevel there, Door door, int now) {
		if (door.shore >= 0 && door.shore < SHORE_LOOKS) {
			return shore(there, door);
		}
		int x = Mth.floor(door.want.x), z = Mth.floor(door.want.z), round = WayOut.NEAR + 2;
		if (!Loaded.made(there, x - round, z - round, x + round, z + round)) {
			return true;
		}
		boolean ours = there.dimension() == door.to;
		int lo = ours ? Stacked.own(there)[0] : Stacked.minY(server, door.to), hi = ours ? Stacked.own(there)[1] : Stacked.maxY(server, door.to) + 1;
		ArsenalStanding.End far = WayOut.find(there, lo, hi, there.dimensionType().hasCeiling() || door.to == Level.NETHER, door.want, door.yaw);
		if (far != null) {
			door.far = far;
			door.shuts = now + OPEN;
			there.playSound(null, far.pos().x, far.pos().y, far.pos().z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.2F, 1.0F);
			return true;
		}
		if (door.shore >= 0 || !Others.sameLand(door.to)) {
			return false;
		}
		// under the sea: the nearest shore instead, by how the land is made (none of it need be there yet)
		door.shore = 0;
		return true;
	}

	/** A few more looks for a shore; when one's found the door asks for its land, and looks again there. False when there's none. */
	private static boolean shore(ServerLevel there, Door door) {
		Stacked.Ground land = Stacked.ground(there, door.to);
		int sea = land.generator().getSeaLevel();
		for (int i = 0; i < SHORE_TICK && door.shore < SHORE_LOOKS; i++) {
			int[] step = WayOut.spiral(++door.shore);
			int x = Mth.floor(door.want.x) + step[0] * SHORE_STEP, z = Mth.floor(door.want.z) + step[1] * SHORE_STEP;
			if (land.generator().getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, land.heights(), land.randomState()) > sea) {
				door.want = new Vec3(x + 0.5, sea + land.shift(), z + 0.5);
				door.shore = SHORE_LOOKS;
				keep(there, door.want);
				return true;
			}
		}
		return door.shore < SHORE_LOOKS;
	}

	/** No far side to it: it goes out, and the next needn't be waited for. */
	private static void fails(MinecraftServer server, ServerLevel here, Door door) {
		shut(here, door.near, door.how);
		READY.remove(door.owner);
		ServerPlayer player = server.getPlayerList().getPlayer(door.owner);
		if (player != null) {
			DoorThings.wait(player, 0);
			say(player, Component.translatable("message.jaymospowers.world_door.no_ground"));
		}
	}

	private static void shut(ServerLevel level, ArsenalStanding.End end, int how) {
		Vec3 at = end.pos();
		level.playSound(null, at.x, at.y + 1.0, at.z, how == DIAL ? SoundEvents.CHAIN_BREAK : SoundEvents.CANDLE_EXTINGUISH, SoundSource.PLAYERS, 1.0F, 0.8F);
		MagicFx.ring(level, at.add(0.0, 1.05, 0.0), 1.1F, 0xFFD08A);
	}

	/** Those who've just gone out into {@code realm} by {@code door}. */
	private static void passed(Door door, List<Entity> went, ResourceKey<Level> realm) {
		for (Entity entity : went) {
			if (!(entity instanceof ServerPlayer player)) {
				continue;
			}
			if (realm == Wroth.LEVEL && !player.getAttachedOrElse(Wroth.OF_IT, false)) {
				player.setAttached(VISITS, true);
			}
			note(player);
			if (!player.getUUID().equals(door.owner) || door.how == HANDS || !Powers.has(player, ArsenalPower.INSTANCE)) {
				continue;
			}
			int been = player.getAttachedOrElse(LEARNED, 0);
			if (been < LEARNS) {
				player.setAttached(LEARNED, been + 1);
				if (learned(player)) {
					say(player, Component.translatable("message.jaymospowers.world_door.learned"));
				}
			}
		}
	}

	/** Each player is told of the doors they can see, and once more when there are none left. */
	private static void tell(MinecraftServer server, int now) {
		long time = server.overworld().getGameTime();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			List<Seen> seen = new ArrayList<>();
			for (Door door : DOORS) {
				long shuts = door.far == null ? 0L : time + door.shuts - now;
				see(player, door.near, door.how, light(door.to), door.opened, shuts, seen);
				if (door.far != null) {
					see(player, door.far, door.how, light(door.from), time + door.shuts - now - OPEN, shuts, seen);
				}
			}
			PastVisits.doors(player, time, seen);
			boolean told = TOLD.remove(player.getUUID());
			if (!seen.isEmpty()) {
				TOLD.add(player.getUUID());
			}
			if ((told || !seen.isEmpty()) && ServerPlayNetworking.canSend(player, Near.TYPE)) {
				ServerPlayNetworking.send(player, new Near(seen));
			}
		}
		if (DOORS.isEmpty() && !PastVisits.any()) {
			// (whoever left before they could be told)
			TOLD.clear();
		}
	}

	private static void see(ServerPlayer player, ArsenalStanding.End end, int how, int light, long opened, long shuts, List<Seen> seen) {
		if (end.dimension() == player.level().dimension() && end.pos().distanceToSqr(player.position()) < SEEN * SEEN) {
			seen.add(new Seen(end.pos(), end.yaw(), how, light, opened, shuts));
		}
	}
}
