package com.jaymoskingdoms.films;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.PowersCompat;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (Evenfall picks, patch 1) A place's entrance: the first time the journal writes down a kind of place you've walked
 * into ({@code JournalLog}: the "places you've visited" entry), your game plays a short establishing film of it
 * ({@code PlaceIntroClient}): the camera leaves your eyes and flies out to the place's heart (its {@link Play#focus}: the
 * first piece a structure was built from, a village's meeting point), drifts round it, then comes back over your shoulder
 * and into your eyes, and a track of its own; its name is written on in the journal's hand as the bars go only for a tale's
 * place ({@link #arrival}) or one someone pointed you to ({@link #TOLD}), never a guess from the structure's id. Once for the first of each kind (by
 * structure id), kept through death. In the way of {@link BossIntros}:
 * <ul>
 * <li>It waits while you are fighting, monsters are near or something is hunting you, then offers again.</li>
 * <li>It waits while you aren't on firm footing ({@link #steady}): swimming, under water, climbing, hanging from a ledge
 * or in the air. Andy, 2026-12-11 (clip: climbing out of the water onto a fishing boat, the film began, held him
 * still and he sank under its hull).</li>
 * <li>It's written down as seen only when your game says the film began; it couldn't play (a screen, another film), it's offered again.</li>
 * <li><b>No harm while it plays</b>; a blow you strike or a step off the spot ends that, and the film can be skipped.</li>
 * <li>Ops: {@code /kingdom placeintro} plays the film of the place you stand in (or the nearest one you've been to);
 * {@code /kingdom placeintro reset} forgets which you've seen.</li>
 * </ul>
 */
public final class PlaceIntros {
	// ---- tuning ----
	/** How long the film runs (ticks): Andy's 7 seconds at most for a film in the scene (2026-12-04). */
	public static final int FILM_TICKS = 140;
	/** How often players with a place waiting are looked over (ticks); how near monsters keep it waiting (blocks). */
	static final int LOOK_EVERY = 20;
	static final double HOSTILE_RANGE = 20.0;
	/** After a film is offered: how long the game has to say it began (ticks), and how long until another is offered. */
	static final int ANSWER_TICKS = 40, OFFER_GAP = 200;
	/** A place waits this long (ticks) to be filmed before it's dropped (you've long since left it). */
	static final int PENDING_TICKS = 20 * 60 * 3;
	/** Stepping this far (blocks) from where the film began ends its protection. */
	static final double LEFT_SPOT = 1.5;
	/** How far (blocks) {@code /kingdom placeintro} looks for a place you've been to. */
	static final double REPLAY_RANGE = 256.0;
	/**
	 * Andy, 2026-12-11 ("area cutscenes within 30 blocks of each other should play at the same time, so you dont get a
	 * bunch in a row"): places waiting for a film whose boxes come within GROUP_RANGE blocks of each other (edge to edge)
	 * are filmed as one; a new place that near one filmed in the last RECENT_TICKS counts as seen with no film. Farther off, but
	 * within AREA_RANGE of it, a new place gets no film either, but its kind isn't written down: the next one elsewhere does.
	 */
	static final double GROUP_RANGE = 30.0;
	static final double AREA_RANGE = 500.0;
	static final long RECENT_TICKS = 20 * 60 * 10;
	/** A blow given or taken this lately (ticks) is a fight. */
	static final int COMBAT_TICKS = 20 * 10;
	/** A group film runs this much longer for each place past the first (ticks), up to GROUP_MAX_TICKS (Andy: 2 s each, up to 11 s). */
	static final int GROUP_EXTRA_TICKS = 40, GROUP_MAX_TICKS = 220;

	/** On a player: the kinds of place (structure ids) whose film they've seen. Saved, kept through death. */
	static final AttachmentType<List<String>> SEEN = AttachmentRegistry.create(JaymosKingdoms.id("place_intros_seen"),
		builder -> builder.persistent(Codec.STRING.listOf()).copyOnDeath());
	/**
	 * Andy, 2026-12-07: "the place films should stop showing the names afterward. it is telling the player info they
	 * shouldn't know, and is often inaccurate. they should be named if they were sent there by an npc or for a quest". On
	 * a player: the places folk have pointed them to ({@link #toldOf}: a rumour's treasure, ruin, hold or cairn), the last
	 * {@link #TOLD_KEPT}. A place's film is named only when it's one of these, or a tale's ({@link #arrival}). Saved, kept
	 * through death.
	 */
	static final AttachmentType<List<BlockPos>> TOLD = AttachmentRegistry.create(JaymosKingdoms.id("place_intros_told"),
		builder -> builder.persistent(BlockPos.CODEC.listOf()).copyOnDeath());
	/** How many told-of places are kept, and how near (blocks) a place's box must come to one to be it (a rumour's spot is rough). */
	static final int TOLD_KEPT = 16, TOLD_SLACK = 48;

	/**
	 * Tells a player's game to film a place: its kind, its name, its box, and its heart ({@code focus}: what the camera
	 * flies out to; for a structure the middle of the piece it was started from, a village's meeting point), and how long
	 * it runs (ticks). A group's film ({@link #GROUP_RANGE}) has the box round them all, the middle of their hearts, and
	 * each named place's name on a line of its own ({@code name} split on newlines).
	 */
	public record Play(String kind, String name, BlockPos min, BlockPos max, BlockPos focus, int length) implements CustomPacketPayload {
		public static final Type<Play> TYPE = new Type<>(JaymosKingdoms.id("place_intro"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Play> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Play::kind,
			ByteBufCodecs.STRING_UTF8, Play::name, BlockPos.STREAM_CODEC, Play::min, BlockPos.STREAM_CODEC, Play::max, BlockPos.STREAM_CODEC, Play::focus,
			ByteBufCodecs.VAR_INT, Play::length, Play::new);

		@Override
		public Type<Play> type() {
			return TYPE;
		}
	}

	/** The player's game answers: the film {@link #BEGAN}, {@link #ENDED} (played out or skipped), or {@link #REFUSED} (it couldn't play now). */
	public record State(String kind, int what) implements CustomPacketPayload {
		public static final int BEGAN = 0, ENDED = 1, REFUSED = 2;
		public static final Type<State> TYPE = new Type<>(JaymosKingdoms.id("place_intro_state"));
		public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, State::kind,
			ByteBufCodecs.VAR_INT, State::what, State::new);

		@Override
		public Type<State> type() {
			return TYPE;
		}
	}

	/** A place waiting for its film, and its heart (see {@link Play#focus}). */
	private record Pending(String kind, ResourceKey<Level> dimension, BoundingBox box, long since, boolean replay, String name, BlockPos focus) {
		Pending(String kind, ResourceKey<Level> dimension, StructureStart start, long since, boolean replay) {
			this(kind, dimension, start.getBoundingBox(), since, replay, "", heart(start));
		}

		/** Named as the journal names its kind if someone pointed {@code player} here ({@link #TOLD}); else left unnamed. */
		Pending named(ServerPlayer player) {
			if (!this.name.isEmpty() || told(player, this.box) == null) {
				return this;
			}
			return new Pending(this.kind, this.dimension, this.box, this.since, this.replay, pretty(this.kind.substring(this.kind.indexOf(':') + 1)), this.focus);
		}
	}

	/** A structure's heart: the middle of the first piece it was built from (a village's meeting point), else of its box. */
	static BlockPos heart(StructureStart start) {
		return start.getPieces().isEmpty() ? start.getBoundingBox().getCenter() : start.getPieces().get(0).getBoundingBox().getCenter();
	}

	/** A film offered or playing: the first place (its kind keys the answers), every place in it, and how long it runs. */
	private static final class Watch {
		final Pending place;
		final List<Pending> group;
		final Vec3 at;
		final int length;
		long until;
		boolean began;

		Watch(List<Pending> group, Vec3 at, long until, int length) {
			this.place = group.get(0);
			this.group = group;
			this.at = at;
			this.until = until;
			this.length = length;
		}
	}

	/** A place filmed lately, and when (game time): a new place in its area gets no film ({@link #RECENT_TICKS}). */
	private record Filmed(ResourceKey<Level> dimension, BoundingBox box, long at) {
	}

	/** The places waiting for a film, oldest first (Andy 2026-12-11: none dropped because another was waiting). */
	private static final Map<UUID, List<Pending>> PENDING = new HashMap<>();
	private static final Map<UUID, List<Filmed>> RECENT = new HashMap<>();
	private static final Map<UUID, Watch> WATCHING = new HashMap<>();
	private static final Map<UUID, Long> NEXT_OFFER = new HashMap<>();

	private PlaceIntros() {
	}

	public static void register() {
		JaymosKingdoms.LOGGER.debug("place intro attachment: {}", SEEN);
		PayloadTypeRegistry.clientboundPlay().register(Play.TYPE, Play.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(State.TYPE, State.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(State.TYPE, (payload, context) -> answer(context.player(), payload));
		ServerTickEvents.END_SERVER_TICK.register(PlaceIntros::tick);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(PlaceIntros::harm);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID id = handler.player.getUUID();
			PENDING.remove(id);
			WATCHING.remove(id);
			NEXT_OFFER.remove(id);
			RECENT.remove(id);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			PENDING.clear();
			WATCHING.clear();
			NEXT_OFFER.clear();
			RECENT.clear();
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> dispatcher.register(Commands.literal("kingdom")
			.then(Commands.literal("placeintro").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.executes(c -> replay(c.getSource().getPlayerOrException()))
				.then(Commands.literal("reset").executes(c -> {
					c.getSource().getPlayerOrException().removeAttached(SEEN);
					return 1;
				})))));
	}

	/** Whether {@code player} is watching a place's film (no other film should start). */
	public static boolean watching(ServerPlayer player) {
		Watch w = WATCHING.get(player.getUUID());
		return w != null && w.began;
	}

	/**
	 * The journal has just written down a new place for {@code player} ({@code JournalLog}): if its kind has no film
	 * yet, it waits for one.
	 */
	public static void noted(ServerPlayer player, String kind, StructureStart start) {
		if (player.getAttachedOrElse(SEEN, List.of()).contains(kind)) {
			return;
		}
		wait(player, new Pending(kind, player.level().dimension(), start, player.level().getGameTime(), false));
	}

	/**
	 * {@code place} waits its turn for a film, unless its kind already waits, or it lies in the area of a place filmed
	 * lately: then it gets no film ({@link #passOver}).
	 */
	private static void wait(ServerPlayer player, Pending place) {
		List<Pending> queue = PENDING.computeIfAbsent(player.getUUID(), id -> new ArrayList<>());
		for (Pending p : queue) {
			if (p.kind.equals(place.kind)) {
				return;
			}
		}
		long now = player.level().getGameTime();
		List<Filmed> recent = RECENT.get(player.getUUID());
		if (recent != null) {
			recent.removeIf(f -> now - f.at > RECENT_TICKS);
			for (Filmed f : recent) {
				if (sameArea(f.dimension, f.box, place)) {
					passOver(player, f.box, place);
					if (queue.isEmpty()) {
						PENDING.remove(player.getUUID());
					}
					return;
				}
			}
		}
		queue.add(place);
	}

	/** Keep the camera group tight, but allow only one automatic film in the surrounding area. */
	private static boolean sameArea(ResourceKey<Level> dimension, BoundingBox a, Pending place) {
		if (!dimension.equals(place.dimension)) {
			return false;
		}
		BoundingBox b = place.box;
		BlockPos first = a.getCenter(), second = b.getCenter();
		double dx = (double) first.getX() - second.getX();
		double dz = (double) first.getZ() - second.getZ();
		return dx * dx + dz * dz <= AREA_RANGE * AREA_RANGE || apart(a, b) <= GROUP_RANGE;
	}

	/**
	 * {@code place} gets no film, being in the area of {@code filmed}. Its kind counts as seen only if it's near enough to have
	 * been in that film ({@link #GROUP_RANGE}), or it's a tale's place (there's only the one); else the next of its kind,
	 * somewhere else, still gets its film.
	 */
	private static void passOver(ServerPlayer player, BoundingBox filmed, Pending place) {
		if (apart(filmed, place.box) <= GROUP_RANGE || place.kind.startsWith("tale:")) {
			seen(player, place.kind);
		}
	}

	/** How far apart two boxes are (blocks), edge to edge: 0 where they touch or overlap. */
	static double apart(BoundingBox a, BoundingBox b) {
		double dx = Math.max(0, Math.max(a.minX() - b.maxX(), b.minX() - a.maxX()));
		double dy = Math.max(0, Math.max(a.minY() - b.maxY(), b.minY() - a.maxY()));
		double dz = Math.max(0, Math.max(a.minZ() - b.maxZ(), b.minZ() - a.maxZ()));
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	/** Writes {@code kind} down as filmed for {@code player}. */
	private static void seen(ServerPlayer player, String kind) {
		List<String> seen = new ArrayList<>(player.getAttachedOrElse(SEEN, List.of()));
		if (!seen.contains(kind)) {
			seen.add(kind);
			player.setAttached(SEEN, List.copyOf(seen));
		}
	}

	/**
	 * Someone has pointed {@code player} to a place at {@code at} (a rumour: {@code Rumours#tell}): if they reach it, its
	 * film is named ({@link #TOLD}).
	 */
	public static void toldOf(ServerPlayer player, BlockPos at) {
		List<BlockPos> told = new ArrayList<>(player.getAttachedOrElse(TOLD, List.of()));
		told.remove(at);
		told.add(at.immutable());
		while (told.size() > TOLD_KEPT) {
			told.remove(0);
		}
		player.setAttached(TOLD, List.copyOf(told));
	}

	/** The told-of place ({@link #TOLD}) that {@code box} is, or null: none was pointed out near it. */
	private static @Nullable BlockPos told(ServerPlayer player, BoundingBox box) {
		for (BlockPos at : player.getAttachedOrElse(TOLD, List.<BlockPos>of())) {
			if (box.inflatedBy(TOLD_SLACK).isInside(at)) {
				return at;
			}
		}
		return null;
	}

	/**
	 * A tale's key place reached for the first time (Andy's beat sheet, arrival shots): {@code player} gets its film,
	 * named {@code name}, as for a new kind of place; {@code kind} keys it, so each is filmed once.
	 */
	public static void arrival(ServerPlayer player, String kind, String name, BoundingBox box) {
		if (player.getAttachedOrElse(SEEN, List.of()).contains(kind)) {
			return;
		}
		wait(player, new Pending(kind, player.level().dimension(), box, player.level().getGameTime(), false, name, box.getCenter()));
	}

	/** "village_plains" as "Village Plains" (the journal's way of naming a place). */
	public static String pretty(String path) {
		StringBuilder out = new StringBuilder();
		for (String word : path.split("[_/]")) {
			if (word.isEmpty()) {
				continue;
			}
			if (out.length() > 0) {
				out.append(' ');
			}
			out.append(word.substring(0, 1).toUpperCase(Locale.ROOT)).append(word.substring(1));
		}
		return out.toString();
	}

	private static void tick(MinecraftServer server) {
		if (!WATCHING.isEmpty()) {
			watch(server);
		}
		if (PENDING.isEmpty() || server.getTickCount() % LOOK_EVERY != 0) {
			return;
		}
		for (Map.Entry<UUID, List<Pending>> entry : List.copyOf(PENDING.entrySet())) {
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			if (player == null) {
				PENDING.remove(entry.getKey());
				continue;
			}
			long now = player.level().getGameTime();
			List<Pending> queue = entry.getValue();
			queue.removeIf(p -> now - p.since > PENDING_TICKS);
			if (queue.isEmpty()) {
				PENDING.remove(entry.getKey());
				continue;
			}
			if (player.isSpectator() || !player.isAlive() || player.isSleeping() || WATCHING.containsKey(player.getUUID())
				|| !ServerPlayNetworking.canSend(player, Play.TYPE) || threatened(player) || !steady(player)
				|| com.jaymoskingdoms.StoryScenes.playing(player)) {
				continue;
			}
			Long next = NEXT_OFFER.get(player.getUUID());
			if (next != null && now < next) {
				continue;
			}
			offer(player, group(queue));
		}
	}

	/** The oldest waiting place and every other waiting place within {@link #GROUP_RANGE} of the group, as it grows. */
	private static List<Pending> group(List<Pending> queue) {
		List<Pending> group = new ArrayList<>();
		group.add(queue.get(0));
		boolean grew = true;
		while (grew) {
			grew = false;
			for (Pending p : queue) {
				if (group.contains(p) || !p.dimension.equals(group.get(0).dimension)) {
					continue;
				}
				for (Pending g : group) {
					if (apart(g.box, p.box) <= GROUP_RANGE) {
						group.add(p);
						grew = true;
						break;
					}
				}
			}
		}
		return group;
	}

	/**
	 * Whether {@code player} stands on firm footing, or rides, so the film's first second can hold them still: not
	 * afloat or swimming (held still in the water they sink), not under water, not on a ladder, a ledge or in the air.
	 */
	public static boolean steady(net.minecraft.world.entity.player.Player player) {
		if (player.isUnderWater() || player.isSwimming() || player.isInLava() || player.onClimbable() || player.isFallFlying()) {
			return false;
		}
		return player.isPassenger() || player.getAbilities().flying || player.onGround();
	}

	/** Recent blows still count when the attacker has fallen or Kingdoms is running alone. */
	static boolean inCombat(ServerPlayer player) {
		return lately(player, player.getLastHurtMobTimestamp()) || lately(player, player.getLastHurtByMobTimestamp()) || PowersCompat.inCombat(player);
	}

	/** Whether a blow struck at {@code stamp} (the player's own ticks; 0 for none) is recent enough to still be a fight. */
	static boolean lately(ServerPlayer player, int stamp) {
		return stamp > 0 && player.tickCount - stamp < COMBAT_TICKS;
	}

	/** Monsters near, or anything hunting them: the film waits. */
	private static boolean threatened(ServerPlayer player) {
		return inCombat(player) || !player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(HOSTILE_RANGE),
			m -> m.isAlive() && (m instanceof Enemy || m.getTarget() == player)).isEmpty();
	}

	private static void offer(ServerPlayer player, List<Pending> places) {
		List<Pending> group = new ArrayList<>();
		for (Pending p : places) {
			group.add(p.named(player));
		}
		long now = player.level().getGameTime();
		Pending first = group.get(0);
		int minX = first.box.minX(), minY = first.box.minY(), minZ = first.box.minZ(), maxX = first.box.maxX(), maxY = first.box.maxY(), maxZ = first.box.maxZ();
		long fx = 0, fy = 0, fz = 0;
		List<String> names = new ArrayList<>();
		for (Pending p : group) {
			minX = Math.min(minX, p.box.minX());
			minY = Math.min(minY, p.box.minY());
			minZ = Math.min(minZ, p.box.minZ());
			maxX = Math.max(maxX, p.box.maxX());
			maxY = Math.max(maxY, p.box.maxY());
			maxZ = Math.max(maxZ, p.box.maxZ());
			fx += p.focus.getX();
			fy += p.focus.getY();
			fz += p.focus.getZ();
			// (no name unless a tale or someone's word sent them here: Pending#named; the film shows the place, not what it's called)
			if (!p.name.isEmpty() && !names.contains(p.name)) {
				names.add(p.name);
			}
		}
		int n = group.size();
		BlockPos focus = n == 1 ? first.focus : new BlockPos((int)(fx / n), (int)(fy / n), (int)(fz / n));
		int length = Math.min(GROUP_MAX_TICKS, FILM_TICKS + GROUP_EXTRA_TICKS * (n - 1));
		ServerPlayNetworking.send(player, new Play(first.kind, String.join("\n", names), new BlockPos(minX, minY, minZ), new BlockPos(maxX, maxY, maxZ),
			focus, length));
		WATCHING.put(player.getUUID(), new Watch(group, player.position(), now + ANSWER_TICKS, length));
		NEXT_OFFER.put(player.getUUID(), now + OFFER_GAP);
	}

	/** {@code /kingdom placeintro}: the film of the place {@code player} stands in, or the nearest one they've been to; never written as seen. */
	private static int replay(ServerPlayer player) {
		if (!ServerPlayNetworking.canSend(player, Play.TYPE) || WATCHING.containsKey(player.getUUID())) {
			return 0;
		}
		ServerLevel level = player.level();
		var registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		BlockPos at = player.blockPosition();
		for (java.util.Map.Entry<Structure, StructureStart> here : com.jaymoskingdoms.Loaded.structuresWithPieceAt(level, at).entrySet()) {
			Structure structure = here.getKey();
			StructureStart start = here.getValue();
			Identifier id = registry.getKey(structure);
			if (start != null && start.isValid() && id != null) {
				offer(player, List.of(new Pending(id.toString(), level.dimension(), start, level.getGameTime(), true)));
				return 1;
			}
		}
		// the nearest place in the journal
		double best = REPLAY_RANGE * REPLAY_RANGE;
		Pending found = null;
		for (String p : com.jaymoskingdoms.JournalLog.places(player)) {
			String[] parts = p.split("\\|");
			if (parts.length != 4) {
				continue;
			}
			BlockPos pos = new BlockPos(Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3]));
			double d = pos.distSqr(at);
			Structure structure = registry.getValue(Identifier.tryParse(parts[0]));
			if (d >= best || structure == null) {
				continue;
			}
			StructureStart start = level.structureManager().getStructureAt(pos, structure);
			if (start.isValid()) {
				best = d;
				found = new Pending(parts[0], level.dimension(), start, level.getGameTime(), true);
			}
		}
		if (found == null) {
			return 0;
		}
		offer(player, List.of(found));
		return 1;
	}

	private static void answer(ServerPlayer player, State state) {
		Watch watch = WATCHING.get(player.getUUID());
		if (watch == null || !watch.place.kind.equals(state.kind())) {
			return;
		}
		long now = player.level().getGameTime();
		if (state.what() == State.BEGAN && !watch.began) {
			watch.began = true;
			watch.until = now + watch.length;
			if (!watch.place.replay) {
				List<Pending> queue = PENDING.get(player.getUUID());
				List<Filmed> recent = RECENT.computeIfAbsent(player.getUUID(), id -> new ArrayList<>());
				for (Pending p : watch.group) {
					if (queue != null) {
						// Includes discoveries queued during combat or while the client was answering.
						queue.removeIf(q -> {
							if (q.kind.equals(p.kind)) {
								return true;
							}
							if (sameArea(p.dimension, p.box, q)) {
								passOver(player, p.box, q);
								return true;
							}
							return false;
						});
					}
					seen(player, p.kind);
					recent.add(new Filmed(p.dimension, p.box, now));
				}
				if (queue != null && queue.isEmpty()) {
					PENDING.remove(player.getUUID());
				}
			}
		} else if (state.what() == State.ENDED && watch.began || state.what() == State.REFUSED && !watch.began) {
			WATCHING.remove(player.getUUID());
		}
	}

	private static void watch(MinecraftServer server) {
		for (Map.Entry<UUID, Watch> entry : List.copyOf(WATCHING.entrySet())) {
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			if (player == null || player.level().getGameTime() >= entry.getValue().until) {
				WATCHING.remove(entry.getKey());
			}
		}
	}

	/** No harm to a player while the film plays; a blow they strike, or leaving the spot, ends that. */
	private static boolean harm(LivingEntity victim, DamageSource source, float amount) {
		if (WATCHING.isEmpty()) {
			return true;
		}
		if (source.getEntity() instanceof ServerPlayer striker) {
			Watch own = WATCHING.get(striker.getUUID());
			if (own != null && own.began) {
				WATCHING.remove(striker.getUUID());
			}
		}
		Watch watch = WATCHING.get(victim.getUUID());
		if (watch == null || !watch.began) {
			return true;
		}
		if (victim.level().getGameTime() >= watch.until || victim.position().distanceTo(watch.at) > LEFT_SPOT) {
			WATCHING.remove(victim.getUUID());
			return true;
		}
		return false;
	}
}
