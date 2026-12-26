package com.jaymospowers.power.zfighter.solmere;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Solar;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.serialization.Codec;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Solmere, the hidden world of the Solmeri (Andy's picks, 2026-12-23; {@code docs/Hidden-World-Plan.md}): one homeland of
 * great cities, a sea its own people carved round it to keep it safe and unseen, and big wild islands beyond, on ground that
 * pulls half as hard again as home's.
 * <ul>
 * <li><b>Its place.</b> Out past the Hollow, holding still against the sun ({@link #RA}, {@link Solar#SOLMERE_ORBIT}). It is on nobody's
 * star map and never marked in deep space; it only comes up out of the dark, faint and then clear, for someone who flies
 * out that way ({@link #seen}). Nearing it charts it ({@link #CHARTED}): from then on it is marked, and pods will fly there.</li>
 * <li><b>Its ground.</b> The homeland is Silveran666's Fantasy Universe City, fetched when first needed ({@link SolmereMap});
 * till it is in place Solmere's air lets nobody in. The sea, the islands and their beasts are our own
 * ({@code tools/gen_solmere.py}, Jaymo's Kingdoms' {@code SolmereBeasts}).</li>
 * <li><b>Coming down.</b> Always in the homeland, on one of its open places ({@link #LANDINGS}); nothing is ever built there.</li>
 * </ul>
 */
public final class Solmere {
	public static final ResourceKey<Level> LEVEL = ResourceKey.create(Registries.DIMENSION, JaymosPowers.id("solmere"));

	// ---- tuning ----
	/** Its place in deep space: right ascension and declination (degrees; the first is the star map's too), how far out, how big. */
	public static final double RA = Solar.SOLMERE_RA, DEC = 30.0, RADIUS = 80.0;
	/** A flyer needs this vanilla experience level to come down through its air. */
	public static final int FLYER_LEVEL = 40;
	/** Its pull (share of home's), and the jump that still climbs a whole block under it. */
	public static final double GRAVITY = 1.5, JUMP = 0.15;
	/** Uncharted, it begins to show this far off its face (blocks), is plain this near, and is charted this near. */
	static final double SEEN_FROM = 1500.0, PLAIN_AT = 500.0, CHART_AT = 320.0;
	/** The homeland's ground (block columns): the map's finished chunks lie within it. */
	public static final int MIN_X = -1136, MAX_X = 911, MIN_Z = -832, MAX_Z = 1007;
	/** Open, level places in the homeland (x, z), away from its streets. */
	private static final int[][] LANDINGS = {{302, -356}, {-56, 411}, {-338, 145}, {277, -248}, {-148, 222}, {204, -356}, {92, 326}};
	/** How often (ticks) it is looked whether anyone is out in deep space, so the homeland may be wanted. */
	private static final int LOOK_EVERY = 100;

	/** On a player: Solmere is on their star map, and marked in deep space. Synced to them. */
	public static final AttachmentType<Boolean> CHARTED = AttachmentRegistry.create(JaymosPowers.id("solmere_charted"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath().syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly()));

	private Solmere() {
	}

	public static void init() {
		ServerLifecycleEvents.SERVER_STARTING.register(SolmereMap::starting);
		ServerLifecycleEvents.SERVER_STARTED.register(SolmereMap::started);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> SolmereMap.stopped());
		ServerTickEvents.END_SERVER_TICK.register(Solmere::tick);
		Solmeri.init();
		SolmereThrows.init();
		SolmereVisitors.init();
		SolmereReturn.init();
		SolmereDuel.init();
		SolmereThrone.init();
		SolmereTesters.init();
		SolmereHearing.init();
		SolmereCameDown.init();
		SolmereChild.init();
		SolmereBell.init();
		SolmereCampaign.init();
		SolmereScouts.init();
		SolmereWatch.init();
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> commands(dispatcher));
	}

	/** Anyone out in deep space may be on the way: the homeland is fetched, and whoever comes near enough has found it. */
	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 20 != 0) {
			return;
		}
		ServerLevel space = server.getLevel(SpaceFlight.DEEP_SPACE);
		if (space == null || space.players().isEmpty()) {
			return;
		}
		if (server.getTickCount() % LOOK_EVERY == 0) {
			SolmereMap.begin(server, false);
		}
		for (ServerPlayer player : space.players()) {
			if (!player.isSpectator() && !SolmereScouts.passenger(player) && player.position().distanceTo(centre()) - RADIUS < CHART_AT) {
				chart(player);
			}
		}
	}

	// ---- its place ----------------------------------------------------------------------------------------------------

	/** Its middle in deep space: it holds still against the sun, so its place on the star map never moves. */
	public static Vec3 centre() {
		double[] p = Solar.mapPlace(ZFighterSpace.SOLMERE, 0L);
		return new Vec3(p[0] * Solar.SCALE, SpaceFlight.BASE_Y + DEC * SpaceFlight.RISE_PER_DEGREE, p[1] * Solar.SCALE);
	}

	public static boolean charted(Player player) {
		return player.isCreative() || player.getAttachedOrElse(CHARTED, false);
	}

	/** Puts Solmere on {@code player}'s star map; true if it was new. */
	public static boolean chart(ServerPlayer player) {
		if (player.getAttachedOrElse(CHARTED, false)) {
			return false;
		}
		player.setAttached(CHARTED, true);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.solmere.charted").withStyle(ChatFormatting.GOLD));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.8F, 0.6F);
		return true;
	}

	/** How plainly {@code player} sees Solmere from {@code eye} in deep space: 0 not at all, 1 plainly. */
	public static float seen(Player player, Vec3 eye) {
		return charted(player) ? 1.0F : seen(eye.distanceTo(centre()) - RADIUS);
	}

	/** The same for someone it is uncharted to, {@code off} blocks off its face: a long faint glimmer first, then it comes clear. */
	static float seen(double off) {
		float near = (float)Mth.clamp((SEEN_FROM - off) / (SEEN_FROM - PLAIN_AT), 0.0, 1.0);
		return near * near;
	}

	/** Whether the column (x, z) of Solmere is the homeland's. */
	public static boolean inHomeland(int x, int z) {
		return x >= MIN_X && x <= MAX_X && z >= MIN_Z && z <= MAX_Z;
	}

	// ---- coming down --------------------------------------------------------------------------------------------------

	/** One of the homeland's open places, on its ground. */
	public static BlockPos landing(ServerLevel level) {
		int[] at = LANDINGS[level.getRandom().nextInt(LANDINGS.length)];
		level.getChunk(at[0] >> 4, at[1] >> 4);
		return new BlockPos(at[0], level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at[0], at[1]), at[1]);
	}

	/** How far out past the ring of sea the wild islands are looked over for a place to stand, and how high above the sea it may be (blocks). */
	private static final int ISLES_FROM = 1300, ISLES_TO = 2600, ISLE_LOW = 2, ISLE_HIGH = 40, ISLE_TRIES = 200;

	/** Dry ground on one of the wild islands, or null if none was found. */
	public static @Nullable BlockPos isle(ServerLevel level) {
		RandomSource random = level.getRandom();
		ChunkGenerator generator = level.getChunkSource().getGenerator();
		int sea = generator.getSeaLevel() - 1, made = 0;
		for (int tries = 0; tries < ISLE_TRIES && made < 8; tries++) {
			double turn = random.nextDouble() * Math.PI * 2.0, off = ISLES_FROM + random.nextDouble() * (ISLES_TO - ISLES_FROM);
			int x = (MIN_X + MAX_X) / 2 + (int)(Math.cos(turn) * off), z = (MIN_Z + MAX_Z) / 2 + (int)(Math.sin(turn) * off);
			// (asked of the generator first, which makes no land)
			int bed = generator.getFirstOccupiedHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, level.getChunkSource().randomState());
			if (inHomeland(x, z) || bed < sea + ISLE_LOW || bed > sea + ISLE_HIGH) {
				continue;
			}
			made++;
			level.getChunk(x >> 4, z >> 4);
			BlockPos feet = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
			if (level.getFluidState(feet.below()).isEmpty() && level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)
				&& level.getBlockState(feet).getCollisionShape(level, feet).isEmpty() && level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty()) {
				return feet;
			}
		}
		return null;
	}

	/** Why nobody can come down just now, or null if they can. Asking sets the fetch going. */
	public static @Nullable Component closed(MinecraftServer server) {
		if (SolmereMap.ready()) {
			return null;
		}
		SolmereMap.begin(server, false);
		if (SolmereMap.gaveUp()) {
			return Component.translatable("message.jaymospowers.solmere.failed");
		}
		if (SolmereMap.stage() == SolmereMap.Stage.WAITING_FOR_RESTART) {
			return Component.translatable("message.jaymospowers.solmere.restart");
		}
		return Component.translatable("message.jaymospowers.solmere.waiting", SolmereMap.percent());
	}

	// ---- an operator's commands ---------------------------------------------------------------------------------------

	private static void commands(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("solmere")
			.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.literal("fetch").executes(c -> {
				SolmereMap.begin(c.getSource().getServer(), true);
				return status(c.getSource());
			}))
			.then(Commands.literal("status").executes(c -> status(c.getSource())))
			.then(Commands.literal("chart").then(Commands.argument("player", EntityArgument.player()).executes(c ->
				chart(EntityArgument.getPlayer(c, "player")) ? 1 : 0)))
			.then(Commands.literal("throne").executes(c -> {
				SolmereThrone.crown(c.getSource().getPlayerOrException());
				return 1;
			}))
			.then(Commands.literal("letter").then(Commands.argument("fate", StringArgumentType.word())
				.suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(SolmereLetter.Fate.values()).map(f -> f.name().toLowerCase(Locale.ROOT)), b))
				.executes(c -> {
					String fate = StringArgumentType.getString(c, "fate").toUpperCase(Locale.ROOT);
					for (SolmereLetter.Fate f : SolmereLetter.Fate.values()) {
						if (f.name().equals(fate)) {
							SolmereLetter.set(c.getSource().getServer(), c.getSource().getPlayer(), f);
							return 1;
						}
					}
					return 0;
				})))
			.then(Commands.literal("challenger").executes(c -> SolmereThrone.hasten(c.getSource().getServer()) ? 1 : 0))
			.then(Commands.literal("scouts").executes(c ->
				closed(c.getSource().getServer()) == null && SolmereScouts.come(c.getSource().getPlayerOrException()) ? 1 : 0))
			.then(Commands.literal("tester").executes(c -> SolmereTesters.come(c.getSource().getPlayerOrException()) ? 1 : 0))
			.then(Commands.literal("go").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				ServerLevel level = c.getSource().getServer().getLevel(LEVEL);
				Component closed = closed(c.getSource().getServer());
				if (level == null || closed != null) {
					c.getSource().sendFailure(closed == null ? Component.translatable("message.jaymospowers.space_unreachable") : closed);
					return 0;
				}
				BlockPos at = landing(level);
				player.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, Set.of(), player.getYRot(), player.getXRot(), true);
				return 1;
			})));
	}

	private static int status(CommandSourceStack source) {
		String failure = SolmereMap.failure();
		source.sendSuccess(() -> Component.literal("Solmere: " + SolmereMap.stage() + " " + SolmereMap.percent() + "%" + (failure.isEmpty() ? "" : " (" + failure + ")")), false);
		return 1;
	}
}
