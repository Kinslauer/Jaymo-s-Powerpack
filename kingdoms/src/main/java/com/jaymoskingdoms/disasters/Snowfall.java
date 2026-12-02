package com.jaymoskingdoms.disasters;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.KitchenCompat;
import com.jaymoskingdoms.sailing.Winds;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.Vec3;

/**
 * Grades of snowfall (after Hoarfrost by Pocky, MIT: its seven snow kinds; our own code and numbers). Where the land is
 * cold enough to snow, how hard it snows is no longer just "snowing" or "a blizzard" but a grade from {@link #LIGHT} to
 * {@link #WHITEOUT}, worked out by both sides from what they already share (the rain, the storm cells, the blizzards, the
 * wind, the season), so it blends from one into the next:
 * <ol>
 * <li>light snow, 2. snow, 3. heavy snow, 4. large flakes: a snowy spell picks one of these for each stretch of a few
 * hours and each patch of land some {@link #PATCH} blocks across, deep winter leaning heavier;</li>
 * <li value="5">a light blizzard: heavy snow in a strong wind, or under a thunderstorm;</li>
 * <li value="6">a blizzard, 7. a whiteout: the land's blizzards ({@link Calamities}), a whiteout at their heart.</li>
 * </ol>
 * In the cold north light snow also falls under a clear sky now and then ({@link #FLURRY_SPELLS}), with clear spells
 * between. The client draws the flakes, haze and blown snow ({@code SnowfallClient}); the server lets a whiteout hide
 * people ({@link #sight}, read by {@code Senses}). {@code /kingdom disaster snow <grade> [seconds]} sets a grade for a while.
 * The Overworld only.
 */
public final class Snowfall {
	/** The grades. */
	public static final int NONE = 0, LIGHT = 1, SNOW = 2, HEAVY = 3, LARGE_FLAKES = 4, LIGHT_BLIZZARD = 5, BLIZZARD = 6, WHITEOUT = 7;
	public static final String[] NAMES = {"none", "light_snow", "snow", "heavy_snow", "large_flakes", "light_blizzard", "blizzard", "whiteout"};

	/** How long (ticks) a snowy spell keeps its grade, and how big (blocks) a patch of land that shares one is. */
	static final long SPELL_TICKS = 6000L;
	static final double PATCH = 384.0;
	/** The odds a spell picks light snow, snow, heavy snow or large flakes (deep winter shifts them heavier). */
	static final float[] ODDS = {0.32F, 0.36F, 0.18F, 0.14F};
	static final float[] WINTER_ODDS = {0.18F, 0.34F, 0.28F, 0.20F};
	/** From this wind (Winds' "strong") heavy snow and large flakes turn to a light blizzard. */
	static final float BLIZZARD_WIND = 1.0F;
	/** Under clear skies in the cold, this many spells in {@link #FLURRY_OF} bring light flurries. */
	static final int FLURRY_SPELLS = 1, FLURRY_OF = 3;
	static final float FLURRY = 0.8F;
	/** In a whiteout a mob sees a player at this share of its usual range; a blizzard at {@link #BLIZZARD_SIGHT}. */
	public static final double WHITEOUT_SIGHT = 0.3, BLIZZARD_SIGHT = 0.6;
	/** How often (ticks) the season is asked of Kitchen again. */
	static final int SEASON_EVERY = 200;

	/** A grade set by an op, and until when (game time); on the client, the server's copy. */
	static float forced = NONE;
	static long forcedUntil = Long.MIN_VALUE;
	public static volatile float clientForced = NONE;
	public static volatile long clientForcedUntil = Long.MIN_VALUE;

	private static boolean winter;
	private static long winterAt = Long.MIN_VALUE;

	private Snowfall() {
	}

	// ---- the grade ---------------------------------------------------------------------------------------------------

	/**
	 * How hard it snows at (x, y, z), 0 (none) to 7 (a whiteout), blending between grades. Not indoors-aware: a roof
	 * keeps the snow off, but it's still snowing outside. 0 where it rains instead, and outside the Overworld.
	 */
	public static float grade(Level level, double x, double y, double z) {
		if (level.dimension() != Level.OVERWORLD) {
			return NONE;
		}
		BlockPos at = BlockPos.containing(x, y, z);
		Biome biome = level.getBiome(at).value();
		if (biome.getPrecipitationAt(at, level.getSeaLevel()) != Biome.Precipitation.SNOW) {
			return NONE;
		}
		long now = level.getGameTime();
		float set = level.isClientSide() ? clientForced : forced;
		long until = level.isClientSide() ? clientForcedUntil : forcedUntil;
		if (until > now) {
			return set;
		}
		float rain = Math.max(level.getRainLevel(1.0F), Storms.cover(level, x, z));
		float thunder = Math.max(level.getThunderLevel(1.0F), Storms.thunder(level, x, z));
		float grade = 0.0F;
		if (rain > 0.02F) {
			int kind = spellKind(level, x, z, now);
			float g = kind;
			// a strong wind whips heavy snow into a light blizzard
			float wind = level.isClientSide() ? Winds.clientStrength(level, x, z) : Winds.strength(level, x, z);
			if (kind >= HEAVY && wind >= BLIZZARD_WIND) {
				g = Mth.lerp(Mth.clamp((wind - BLIZZARD_WIND) / 0.3F, 0.0F, 1.0F), g, LIGHT_BLIZZARD);
			}
			g = Math.max(g, Mth.lerp(thunder, g, LIGHT_BLIZZARD));
			grade = g * Mth.clamp(rain * 1.5F, 0.0F, 1.0F);
		} else if (flurries(level, now)) {
			grade = FLURRY * flurryRamp(now);
		}
		float blizzard = Calamities.cover(level, Calamity.BLIZZARD, x, z);
		if (blizzard > 0.02F) {
			// the edge of a land blizzard is a light blizzard, its body a blizzard, its heart a whiteout
			grade = Math.max(grade, blizzard < 0.5F ? Mth.lerp(blizzard * 2.0F, grade, BLIZZARD) : Mth.lerp((blizzard - 0.5F) * 2.0F, BLIZZARD, WHITEOUT));
		}
		return Mth.clamp(grade, NONE, WHITEOUT);
	}

	/** The grade this spell picks for this patch of land: light snow to large flakes. */
	static int spellKind(Level level, double x, double z, long now) {
		long spell = Math.floorDiv(now, SPELL_TICKS);
		long px = (long)Math.floor(x / PATCH), pz = (long)Math.floor(z / PATCH);
		long h = spell * 0x9E3779B97F4A7C15L ^ px * 0xC2B2AE3D27D4EB4FL ^ pz * 0x165667B19E3779F9L;
		h ^= h >>> 29;
		h *= 0xBF58476D1CE4E5B9L;
		h ^= h >>> 32;
		float roll = (h & 0xFFFFFF) / (float)0x1000000;
		float[] odds = winter(level) ? WINTER_ODDS : ODDS;
		for (int i = 0; i < odds.length; i++) {
			roll -= odds[i];
			if (roll < 0.0F) {
				return LIGHT + i;
			}
		}
		return LARGE_FLAKES;
	}

	/** Whether this spell brings flurries under a clear sky. */
	static boolean flurries(Level level, long now) {
		long spell = Math.floorDiv(now, SPELL_TICKS);
		return Math.floorMod(spell * 7L + 2L, (long)FLURRY_OF) < FLURRY_SPELLS;
	}

	/** Flurries come and go gently over their spell. */
	static float flurryRamp(long now) {
		float t = Math.floorMod(now, SPELL_TICKS) / (float)SPELL_TICKS;
		return Mth.sin(t * Mth.PI);
	}

	private static boolean winter(Level level) {
		long now = level.getGameTime();
		if (now - winterAt >= SEASON_EVERY || now < winterAt) {
			winterAt = now;
			winter = "winter".equals(KitchenCompat.season(level));
		}
		return winter;
	}

	/** The grade's whole number, for names and sounds. */
	public static int named(float grade) {
		return Mth.clamp(Math.round(grade), NONE, WHITEOUT);
	}

	/**
	 * How far a mob sees a player at {@code eye} through the snow, as a share of its usual range: 1 in light snow, less in
	 * a blizzard, least in a whiteout ({@code Senses}). Under a roof the snow hides nothing.
	 */
	public static double sight(Level level, Vec3 eye) {
		float g = grade(level, eye.x, eye.y, eye.z);
		if (g <= LIGHT_BLIZZARD || !level.canSeeSky(BlockPos.containing(eye))) {
			return 1.0;
		}
		return g <= BLIZZARD ? Mth.lerp(g - LIGHT_BLIZZARD, 1.0, BLIZZARD_SIGHT) : Mth.lerp(g - BLIZZARD, BLIZZARD_SIGHT, WHITEOUT_SIGHT);
	}

	// ---- an op's grade -----------------------------------------------------------------------------------------------

	/** Sets the snow to {@code grade} everywhere cold for {@code seconds} (0 clears it), and tells every client. */
	public static void force(MinecraftServer server, int grade, int seconds) {
		forced = grade;
		forcedUntil = seconds <= 0 ? Long.MIN_VALUE : server.overworld().getGameTime() + seconds * 20L;
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			ServerPlayNetworking.send(p, new Forced(forced, forcedUntil));
		}
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Forced.TYPE, Forced.CODEC);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			if (forcedUntil > server.overworld().getGameTime()) {
				sender.sendPacket(new Forced(forced, forcedUntil));
			}
		});
	}

	/** Server → client: an op's snow grade, and until when. */
	public record Forced(float grade, long until) implements CustomPacketPayload {
		public static final Type<Forced> TYPE = new Type<>(JaymosKingdoms.id("snow_grade"));
		public static final StreamCodec<FriendlyByteBuf, Forced> CODEC = StreamCodec.of(
			(buf, p) -> {
				buf.writeFloat(p.grade);
				buf.writeLong(p.until);
			},
			buf -> new Forced(buf.readFloat(), buf.readLong()));

		@Override
		public Type<Forced> type() {
			return TYPE;
		}
	}
}
