package com.jaymoskingdoms.films;

import com.jaymoskingdoms.Ford;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.LoreBooks;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Lore films: the old stories played as short films, never told in words on screen (Andy's rule: lore is found, not
 * stated). Andy (2026-11-10, Jujutsu Five picks): "The lore film should play upon discovery of a lore book, or being told
 * the story by an elder mage or demon". A film plays for one player, on their own game ({@code LoreFilmClient}); the
 * server only says which and when.
 * <ul>
 * <li><b>A lore book:</b> the first time you open a book that carries a film ({@link #BOOK_FILMS}), the film plays
 * instead of the pages; after that the book reads as any other.</li>
 * <li><b>An elder mage or a demon:</b> a kingdom's court wizard offers "Ask About the Old War" on MCA's Interact page
 * ({@code InteractActions#STORY}), and a demon master asks whether you want the story when you talk to them
 * ({@code ZFighterFolk#talk}). Told, it plays every time you ask.</li>
 * <li>Ops: {@code /kingdom film <film> [player]}.</li>
 * </ul>
 * The first film is {@link #LONG_DEFENCE}: the night the dead rose out of the shadows behind a sorcerer, and five mages held
 * the line (the grue, and Ambrose, Grimsby, Thessaly and Varro alive, and one more nobody names).
 */
public final class LoreFilms {
	/** The films there are. */
	public static final String LONG_DEFENCE = "long_defence";
	/**
	 * The closing of the Second Defence ({@code SecondDefence}): dawn over the ford that was held, the light still burning
	 * in the keep, the last of the old legion going back into the ground. No words. It plays at the ford itself.
	 */
	public static final String SECOND_DEFENCE = "second_defence";
	/**
	 * The Reason teaser, staged in the game for whoever records it (Andy, 2026-12-23: "can you do an in game render for
	 * both now?"; by command only: no book or teller plays it). Its first part is the frozen field: two hosts run at each
	 * other, time is stopped a step before they meet and one knight walks out between them; then time runs on. It is
	 * played where the player stands, on the world's own ground, facing the way they face (the men come from behind
	 * them, the orcs from ahead), always at a clear dawn. {@code /kingdom film place teaser} finds open ground for it.
	 */
	public static final String TEASER = "teaser";
	/**
	 * The teaser's city shots, in a real capital (Andy's picks, 2026-12-23: "In real places of a world prepared for
	 * filming: a real capital"; "In two halves, each merged so I can watch it: the city first (the dawn and the court, the
	 * festival, the four seasons, the stolen crown, the dragon)"): the capital the player stands in or near
	 * ({@link com.jaymoskingdoms.FilmCity}). {@code /kingdom film place teaser_city} takes them to the nearest.
	 */
	public static final String TEASER_CITY = "teaser_city";
	public static final List<String> ALL = List.of(LONG_DEFENCE, SECOND_DEFENCE, TEASER, TEASER_CITY);
	/** Lore books that carry a film: the book's id ({@link LoreBooks#idOf}) to the film it plays the first time it's opened. */
	static final Map<String, String> BOOK_FILMS = Map.of(JaymosKingdoms.id("the_long_defence").toString(), LONG_DEFENCE);

	/**
	 * How long a film runs on the player's game (ticks; {@code LoreFilmClient.LENGTH}). Andy's rule for our films: the
	 * player takes no harm while one plays, since their keys don't answer. The protection ends early once they strike a blow
	 * or walk off from where it began (a skipped film), so it can't be used as a shield.
	 */
	public static final int FILM_TICKS = 2347, SECOND_TICKS = 320, TEASER_TICKS = 724, TEASER_CITY_TICKS = 872;
	/**
	 * The Long Defence lays its ground on the player's game before it starts, and waits in the dark until that is drawn:
	 * this long at the most (ticks). The player is kept from harm through the wait as well.
	 */
	public static final int SETTLE_TICKS = 60;
	/** The Second Defence's closing is set at the ford when the player is within this of it; else where they stand, a keep taken to be this far behind them. */
	static final double SITE_NEAR = 96.0;
	static final int NO_KEEP_BACK = 30;
	/**
	 * Andy: "take an area outside of an actually generated kingdom seat, and set the stage there". The Long Defence is staged
	 * on the land outside the nearest kingdom's seat when one is within {@link #SEAT_NEAR} of the player (its ground is
	 * loaded and real), the seat standing in the distance as the film's Keep, {@link #SEAT_BACK} behind the stage's origin
	 * (the film's own Keep stood that far back).
	 */
	static final double SEAT_NEAR = 110.0;
	static final int SEAT_BACK = 62;
	static final double LEFT_SPOT = 1.5;
	/** (Server) players in a film just now: until when (game time), and where they stood. */
	private static final Map<java.util.UUID, Long> WATCHING = new java.util.HashMap<>();
	private static final Map<java.util.UUID, net.minecraft.world.phys.Vec3> WATCHING_AT = new java.util.HashMap<>();

	/** On a player: the films they have seen from a book. Saved, kept through death. */
	static final AttachmentType<List<String>> SEEN = AttachmentRegistry.create(JaymosKingdoms.id("lore_films_seen"),
		builder -> builder.persistent(Codec.STRING.listOf()).copyOnDeath());

	/**
	 * Tells a player's game to play a film. {@code seat}: the Long Defence is staged on a kingdom's seat ({@link #seatStage}):
	 * {@code ford} is the stage's origin, on the land outside the seat, and {@code keep} is the seat itself, which stands
	 * where the film's Keep does (so the film does not build one of its own). {@code site}: the capital the teaser's city
	 * shots are set in ({@link com.jaymoskingdoms.FilmCity#site}); empty for every other film.
	 */
	public record Play(String film, BlockPos ford, BlockPos keep, boolean seat, List<Integer> site) implements CustomPacketPayload {
		public static final Type<Play> TYPE = new Type<>(JaymosKingdoms.id("lore_film"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Play> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Play::film,
			BlockPos.STREAM_CODEC, Play::ford, BlockPos.STREAM_CODEC, Play::keep, ByteBufCodecs.BOOL, Play::seat,
			ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(com.jaymoskingdoms.FilmCity.SIZE)), Play::site, Play::new);

		@Override
		public Type<Play> type() {
			return TYPE;
		}
	}

	/**
	 * (From a player's game) The film they are watching has its camera somewhere else in the capital than they stand: a
	 * game is only sent the land round its player, so the film asks for them to be stood at {@code at} while it is there
	 * ({@link #stand}). {@code back}: the film is over, and they go back to where they were.
	 */
	public record Stand(BlockPos at, boolean back) implements CustomPacketPayload {
		public static final Type<Stand> TYPE = new Type<>(JaymosKingdoms.id("lore_film_stand"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Stand> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Stand::at,
			ByteBufCodecs.BOOL, Stand::back, Stand::new);

		@Override
		public Type<Stand> type() {
			return TYPE;
		}
	}

	/** Someone a film carries about its capital: where they were and how they faced when it began, the capital's bell, and when their game last asked. */
	private record Carried(net.minecraft.world.phys.Vec3 from, float yaw, float pitch, BlockPos bell, long heard) {
	}

	/** (Server) players the teaser's city shots carry about ({@link Stand}). */
	private static final Map<java.util.UUID, Carried> CARRIED = new java.util.HashMap<>();
	/** A film may stand its viewer this far from the capital's bell at the most (blocks); one whose game hasn't asked for this long (ticks) is taken to be done. */
	static final double CARRY_REACH = 420.0;
	static final int CARRY_QUIET = 400;

	private LoreFilms() {
	}

	/** The sorcerer's fire: soul fire, but black (drawn by the client's ShadowFlameParticle). */
	public static net.minecraft.core.particles.SimpleParticleType SHADOWFLAME;

	public static void register() {
		SHADOWFLAME = net.minecraft.core.Registry.register(net.minecraft.core.registries.BuiltInRegistries.PARTICLE_TYPE, JaymosKingdoms.id("shadowflame"),
			net.fabricmc.fabric.api.particle.v1.FabricParticleTypes.simple(true));
		JaymosKingdoms.LOGGER.debug("lore film attachment: {}", SEEN);
		FilmActor.register();
		PayloadTypeRegistry.clientboundPlay().register(Play.TYPE, Play.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Stand.TYPE, Stand.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Stand.TYPE, (payload, context) -> context.server().execute(() -> stand(context.player(), payload)));
		net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DAMAGE.register(LoreFilms::harm);
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			WATCHING.remove(handler.player.getUUID());
			WATCHING_AT.remove(handler.player.getUUID());
			LOOKING.remove(handler.player.getUUID());
			// (gone in the middle of the city shots: they are saved where they stood when it began)
			Carried carried = CARRIED.remove(handler.player.getUUID());
			if (carried != null) {
				handler.player.snapTo(carried.from(), carried.yaw(), carried.pitch());
			}
		});
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(LoreFilms::look);
		UseItemCallback.EVENT.register((player, level, hand) -> {
			ItemStack stack = player.getItemInHand(hand);
			if (!stack.is(Items.WRITTEN_BOOK)) {
				return InteractionResult.PASS;
			}
			String film = BOOK_FILMS.get(LoreBooks.idOf(stack));
			if (film == null) {
				return InteractionResult.PASS;
			}
			if (level.isClientSide()) {
				// the server decides: a book already seen opens as a book (the server's own use sends the screen)
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer sp && !seen(sp, film) && canPlay(sp)) {
				List<String> seen = new ArrayList<>(sp.getAttachedOrElse(SEEN, List.of()));
				seen.add(film);
				sp.setAttached(SEEN, List.copyOf(seen));
				play(sp, film);
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> dispatcher.register(Commands.literal("kingdom")
			.then(Commands.literal("film").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.literal("place").then(Commands.literal(TEASER).executes(c -> place(c.getSource().getPlayerOrException())))
					.then(Commands.literal(TEASER_CITY).executes(c -> placeCity(c.getSource().getPlayerOrException()))))
				.then(Commands.argument("film", StringArgumentType.word()).suggests((c, b) -> {
					ALL.forEach(b::suggest);
					return b.buildFuture();
				})
					.executes(c -> command(List.of(c.getSource().getPlayerOrException()), StringArgumentType.getString(c, "film")))
					.then(Commands.argument("players", EntityArgument.players())
						.executes(c -> command(EntityArgument.getPlayers(c, "players"), StringArgumentType.getString(c, "film"))))))));
	}

	/**
	 * {@code /kingdom film place teaser}: finds open ground for the frozen field ({@link FilmFields}) and takes the player
	 * there, facing the way the film will (east, where the sun comes up behind the orcs). It plays nothing: the film's own
	 * command does, once they have looked the place over.
	 */
	private static int place(ServerPlayer player) {
		net.minecraft.server.level.ServerLevel level = player.level();
		if (level.dimension() != net.minecraft.world.level.Level.OVERWORLD) {
			player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("commands.jaymoskingdoms.film.place.not_here"));
			return 0;
		}
		FilmFields.Field field = FilmFields.frozenField(level, player.blockPosition());
		if (field == null) {
			player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("commands.jaymoskingdoms.film.place.none", FilmFields.FARTHEST));
			return 0;
		}
		BlockPos at = field.at();
		int far = (int)Math.round(Math.sqrt(at.distSqr(player.blockPosition())));
		player.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, java.util.Set.of(), -90.0F, 0.0F, true);
		player.sendSystemMessage(net.minecraft.network.chat.Component.translatable(
			field.hill() ? "commands.jaymoskingdoms.film.place.hill" : "commands.jaymoskingdoms.film.place.level", far, TEASER));
		if (!field.bare()) {
			player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("commands.jaymoskingdoms.film.place.trees"));
		}
		return 1;
	}

	/**
	 * {@code /kingdom film place teaser_city}: takes the player to the bell of the nearest capital the city shots can be set
	 * in ({@link com.jaymoskingdoms.FilmCity#capital}), and says what it lacks once its land is there to be read. It plays
	 * nothing.
	 */
	private static int placeCity(ServerPlayer player) {
		net.minecraft.server.level.ServerLevel level = player.level();
		if (level.dimension() != net.minecraft.world.level.Level.OVERWORLD) {
			player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("commands.jaymoskingdoms.film.place.not_here"));
			return 0;
		}
		com.jaymoskingdoms.Faction realm = com.jaymoskingdoms.FilmCity.finest(level, player.blockPosition(), com.jaymoskingdoms.FilmCity.FARTHEST);
		if (realm == null) {
			player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("commands.jaymoskingdoms.film.place.city.none",
				com.jaymoskingdoms.FilmCity.FARTHEST));
			return 0;
		}
		int far = (int)Math.round(com.jaymoskingdoms.FilmCity.far(realm, player.blockPosition()));
		// (its land may not be loaded yet: the bell's own place, and the ground is found once they are there)
		BlockPos at = com.jaymoskingdoms.FilmCity.stand(level, realm);
		player.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, java.util.Set.of(), player.getYRot(), 0.0F, true);
		player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("commands.jaymoskingdoms.film.place.city", realm.name(), far, TEASER_CITY));
		LOOKING.put(player.getUUID(), level.getGameTime() + LOOK_AFTER);
		return 1;
	}

	/** (Server) players the city finder has just moved: when (game time) to look at where they are and say what it lacks. */
	private static final Map<java.util.UUID, Long> LOOKING = new java.util.HashMap<>();
	static final int LOOK_AFTER = 60;

	/** Tells players the city finder moved what their capital lacks, now its land has had time to load. */
	private static void look(net.minecraft.server.MinecraftServer server) {
		if (!CARRIED.isEmpty() && server.getTickCount() % 20 == 0) {
			// (a film that never said it was over: its player's game crashed out of it, or has no such film)
			for (Map.Entry<java.util.UUID, Carried> e : List.copyOf(CARRIED.entrySet())) {
				ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
				if (player == null) {
					CARRIED.remove(e.getKey());
				} else if (player.level().getGameTime() - e.getValue().heard() > CARRY_QUIET) {
					home(player, e.getValue());
				}
			}
		}
		if (LOOKING.isEmpty()) {
			return;
		}
		for (java.util.Iterator<Map.Entry<java.util.UUID, Long>> it = LOOKING.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<java.util.UUID, Long> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player == null) {
				it.remove();
				continue;
			}
			if (player.level().getGameTime() < e.getValue()) {
				continue;
			}
			it.remove();
			com.jaymoskingdoms.Faction realm = com.jaymoskingdoms.FilmCity.capital(player.level(), player.blockPosition(), com.jaymoskingdoms.FilmCity.NEAR);
			int[] site = realm == null ? null : com.jaymoskingdoms.FilmCity.site(player.level(), realm);
			if (site != null && site[com.jaymoskingdoms.FilmCity.GATE_OUT] == com.jaymoskingdoms.FilmCity.NO_WALL) {
				player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("commands.jaymoskingdoms.film.place.city.no_wall"));
			}
			if (site != null) {
				// (set down on the ground by the bell, now that it can be read)
				BlockPos at = com.jaymoskingdoms.FilmCity.stand(player.level(), realm);
				player.teleportTo(player.level(), at.getX() + 0.5, at.getY(), at.getZ() + 0.5, java.util.Set.of(), player.getYRot(), 0.0F, true);
			}
		}
	}

	private static int command(java.util.Collection<ServerPlayer> players, String film) {
		if (!ALL.contains(film)) {
			return 0;
		}
		int n = 0;
		for (ServerPlayer p : players) {
			if (canPlay(p)) {
				n += play(p, film) ? 1 : 0;
			}
		}
		return n;
	}

	public static boolean seen(ServerPlayer player, String film) {
		return player.getAttachedOrElse(SEEN, List.of()).contains(film);
	}

	/** Whether {@code player}'s game has the film player (Kingdoms on the client). */
	public static boolean canPlay(ServerPlayer player) {
		return ServerPlayNetworking.canSend(player, Play.TYPE);
	}

	/** How long {@code film} runs (ticks). */
	public static int ticks(String film) {
		return SECOND_DEFENCE.equals(film) ? SECOND_TICKS : TEASER.equals(film) ? TEASER_TICKS : TEASER_CITY.equals(film) ? TEASER_CITY_TICKS : FILM_TICKS;
	}

	/**
	 * The teaser's city shots for {@code player}: set in the capital they stand in or near. A capital is wider than the
	 * land a game is sent round its player, so while it plays their game asks for them to be stood near wherever its
	 * camera is ({@link Stand}), and they are put back where they were when it ends. False (and they are told) where no
	 * capital is near.
	 */
	private static boolean playCity(ServerPlayer player) {
		net.minecraft.server.level.ServerLevel level = player.level();
		com.jaymoskingdoms.Faction realm = com.jaymoskingdoms.FilmCity.capital(level, player.blockPosition(), com.jaymoskingdoms.FilmCity.NEAR);
		int[] site = realm == null ? null : com.jaymoskingdoms.FilmCity.site(level, realm);
		if (site == null) {
			player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("commands.jaymoskingdoms.film.city.none",
				(int)com.jaymoskingdoms.FilmCity.NEAR, TEASER_CITY));
			return false;
		}
		ServerPlayNetworking.send(player, new Play(TEASER_CITY, realm.seat(), realm.seat(), false, java.util.Arrays.stream(site).boxed().toList()));
		CARRIED.put(player.getUUID(), new Carried(player.position(), player.getYRot(), player.getXRot(), realm.seat(), level.getGameTime()));
		WATCHING.put(player.getUUID(), level.getGameTime() + CARRY_QUIET);
		WATCHING_AT.put(player.getUUID(), player.position());
		return true;
	}

	/**
	 * A carried player's game asks for them to be stood somewhere in the capital, or says its film is over. They are
	 * moved only while the city shots play for them and only about that capital; each asking keeps them from harm a
	 * little longer (the film runs by their game's clock, which a slow game stretches).
	 */
	private static void stand(ServerPlayer player, Stand asked) {
		Carried carried = CARRIED.get(player.getUUID());
		if (carried == null) {
			return;
		}
		if (asked.back()) {
			home(player, carried);
			return;
		}
		net.minecraft.server.level.ServerLevel level = player.level();
		BlockPos at = asked.at();
		double dx = at.getX() - carried.bell().getX(), dz = at.getZ() - carried.bell().getZ();
		if (dx * dx + dz * dz > CARRY_REACH * CARRY_REACH || at.getY() < level.getMinY() || at.getY() > level.getMaxY()) {
			return;
		}
		net.minecraft.world.phys.Vec3 to = new net.minecraft.world.phys.Vec3(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
		if (player.position().distanceToSqr(to) > 1.0) {
			player.teleportTo(level, to.x, to.y, to.z, java.util.Set.of(), player.getYRot(), player.getXRot(), false);
		}
		CARRIED.put(player.getUUID(), new Carried(carried.from(), carried.yaw(), carried.pitch(), carried.bell(), level.getGameTime()));
		WATCHING.put(player.getUUID(), level.getGameTime() + CARRY_QUIET);
		WATCHING_AT.put(player.getUUID(), to);
	}

	/** A carried player back where they stood when the film began. */
	private static void home(ServerPlayer player, Carried carried) {
		CARRIED.remove(player.getUUID());
		WATCHING.remove(player.getUUID());
		WATCHING_AT.remove(player.getUUID());
		player.teleportTo(player.level(), carried.from().x, carried.from().y, carried.from().z, java.util.Set.of(), carried.yaw(), carried.pitch(), false);
	}

	/** Plays {@code film} for {@code player}; false if it could not be. */
	public static boolean play(ServerPlayer player, String film) {
		if (TEASER_CITY.equals(film)) {
			return canPlay(player) && playCity(player);
		}
		if (canPlay(player)) {
			// (a film set at a place of the world's is told where: the ford and the keep, when the player is there)
			BlockPos ford = player.blockPosition(), keep = ford.relative(player.getDirection().getOpposite(), NO_KEEP_BACK);
			Ford.Site site = Ford.site(player.level().getServer());
			if (site != null && player.level().dimension() == net.minecraft.world.level.Level.OVERWORLD && site.ford().closerToCenterThan(player.position(), SITE_NEAR)) {
				ford = site.ford();
				keep = site.keep();
			}
			boolean seat = false;
			if (LONG_DEFENCE.equals(film)) {
				BlockPos[] stage = seatStage(player);
				if (stage != null) {
					ford = stage[0];
					keep = stage[1];
					seat = true;
				}
			}
			ServerPlayNetworking.send(player, new Play(film, ford, keep, seat, List.of()));
			WATCHING.put(player.getUUID(), player.level().getGameTime() + ticks(film) + (LONG_DEFENCE.equals(film) ? SETTLE_TICKS : 0));
			WATCHING_AT.put(player.getUUID(), player.position());
			return true;
		}
		return false;
	}

	/**
	 * The stage on a kingdom's seat: {the stage's origin, the seat}, or null when no realm's seat is within {@link #SEAT_NEAR}
	 * of {@code player} on the Overworld. The origin lies {@link #SEAT_BACK} from the seat, on the side the player is on (the
	 * way they face if they stand at the seat itself), on the ground there.
	 */
	static BlockPos @org.jspecify.annotations.Nullable [] seatStage(ServerPlayer player) {
		if (player.level().dimension() != net.minecraft.world.level.Level.OVERWORLD) {
			return null;
		}
		net.minecraft.server.MinecraftServer server = player.level().getServer();
		com.jaymoskingdoms.Faction best = null;
		double bestD = SEAT_NEAR * SEAT_NEAR;
		for (com.jaymoskingdoms.Faction f : com.jaymoskingdoms.Factions.all(server)) {
			if (!f.type().isRealm() || f.fallen()) {
				continue;
			}
			double dx = f.seat().getX() + 0.5 - player.getX(), dz = f.seat().getZ() + 0.5 - player.getZ(), d = dx * dx + dz * dz;
			if (d < bestD) {
				best = f;
				bestD = d;
			}
		}
		if (best == null) {
			return null;
		}
		BlockPos seat = best.seat();
		double dx = player.getX() - (seat.getX() + 0.5), dz = player.getZ() - (seat.getZ() + 0.5), len = Math.sqrt(dx * dx + dz * dz);
		if (len < 8.0) {
			net.minecraft.world.phys.Vec3 look = player.getLookAngle();
			dx = look.x;
			dz = look.z;
			len = Math.max(1.0E-3, Math.sqrt(dx * dx + dz * dz));
		}
		int x = (int)Math.floor(seat.getX() + 0.5 + dx / len * SEAT_BACK), z = (int)Math.floor(seat.getZ() + 0.5 + dz / len * SEAT_BACK);
		net.minecraft.server.level.ServerLevel level = player.level();
		if (!com.jaymoskingdoms.Loaded.made(level, new BlockPos(x, seat.getY(), z))) {
			return null;
		}
		int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
		return new BlockPos[] {new BlockPos(x, y, z), seat};
	}

	/**
	 * Whether {@code player}'s film still has them: its time is not up and they stand where it holds them. While it does
	 * they pick nothing up ({@code FilmNoPickupMixin}): a film that carries them under its camera walks them over
	 * whatever lies on a town's ground, and nothing of the place should end up in their pack for having watched.
	 */
	public static boolean watching(net.minecraft.world.entity.player.Player player) {
		if (WATCHING.isEmpty()) {
			return false;
		}
		Long until = WATCHING.get(player.getUUID());
		net.minecraft.world.phys.Vec3 at = WATCHING_AT.get(player.getUUID());
		return until != null && at != null && player.level().getGameTime() < until && player.position().distanceTo(at) <= LEFT_SPOT;
	}

	/** No harm to a player while their film plays; a blow they strike, or walking away from the spot, ends that. */
	private static boolean harm(LivingEntity victim, net.minecraft.world.damagesource.DamageSource source, float amount) {
		if (WATCHING.isEmpty()) {
			return true;
		}
		if (source.getEntity() instanceof ServerPlayer striker) {
			WATCHING.remove(striker.getUUID());
		}
		Long until = WATCHING.get(victim.getUUID());
		if (until == null) {
			return true;
		}
		net.minecraft.world.phys.Vec3 at = WATCHING_AT.get(victim.getUUID());
		if (victim.level().getGameTime() >= until || at == null || victim.position().distanceTo(at) > LEFT_SPOT) {
			WATCHING.remove(victim.getUUID());
			WATCHING_AT.remove(victim.getUUID());
			return true;
		}
		return false;
	}

	/** An elder mage or a demon tells {@code player} the story: the old war, as a film. */
	public static void told(ServerPlayer player, LivingEntity teller) {
		play(player, LONG_DEFENCE);
		com.jaymoskingdoms.StoryRoads.told(player);
	}
}
