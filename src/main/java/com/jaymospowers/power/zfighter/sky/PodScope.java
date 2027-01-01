package com.jaymospowers.power.zfighter.sky;

import com.jaymospowers.core.Solar;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.pod.PodLog;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Finding a world through a telescope. Each world whose chart is not read yet still shines somewhere in the night sky (the
 * places the sky draws a read world's light, {@code SkyPlanets}): point a telescope (a spyglass, or Jaymo's Kingdoms' telescope,
 * both in {@link #TELESCOPES}) at that light under the open night sky and keep it in view for {@link #WATCH_TICKS}, and the world is
 * recorded: its chart counts as read, so it is on the pod's map beside the ones bought. {@link #direction} is the one place the
 * sky's geometry lives, for the server's looking and the client's drawing; each world's place on the sky is
 * {@link Solar#SKY}, the one layout deep space and the star map read too.
 * <p>
 * A world that's falling can be watched the same way, over home or beside the light of the world it falls on ({@link #falling}): kept in
 * view, it shows who's on it, by its lights, its fires or nothing at all, and it goes in an Astronomer's Journal (Jaymo's Kingdoms'
 * {@code astronomy.FallPages}).
 */
public final class PodScope {
	// ---- tuning ----
	/** Telescopes in item tag form. */
	public static final TagKey<Item> TELESCOPES = TagKey.create(Registries.ITEM, JaymosPowers.id("telescopes"));
	/** How close (degrees) the view must be to the light, how long (ticks) it must stay there, and how often the view is looked at. */
	static final double AIM_DEGREES = 2.5;
	static final int WATCH_TICKS = 100, LOOK_EVERY = 5;
	/** The sky is dark enough when the sun is this far below the horizon (share of a quarter turn, as {@code SkyPlanets}). */
	static final double DUSK_AT = 0.05;
	/** How far (blocks) the line to the light must run clear of blocks. */
	static final double SEE_RANGE = 160.0;
	/** The best time of night a hint names (ticks of the day): sampled this often between dusk and dawn. */
	static final int HINT_FROM = 13000, HINT_TO = 23000, HINT_STEP = 250;
	/** The moon is lost in the sun's glare this close to it (degrees from the sun on the sky): two thirds of a day either side of new. */
	static final double MOON_GLARE = 30.0;

	/** One falling on another world hangs this far off that world's light in home's sky, as it first shows and as it touches (degrees); off the moon's wide face, further. */
	static final double BESIDE_FAR = 1.6, BESIDE_NEAR = 0.6, MOON_FACE = 4.0;

	/** By player: the falling world being watched (by the one it falls on), and for how long (ticks). */
	private static final Map<UUID, int[]> FALLING = new HashMap<>();
	/** By player: the world being watched and the looks it has had in a row. */
	private static final Map<UUID, int[]> WATCHING = new HashMap<>();

	private PodScope() {
	}

	/** Called once, from {@code PodTravel.init}. */
	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(PodScope::tick);
	}

	/** The turn of the sky from noon (radians): the sun is overhead at 0 and under the world at pi. */
	public static double turn(long clockTime, float partial) {
		return Math.PI * 2.0 * ((Math.floorMod(clockTime, 24000L) - 6000L + partial) / 24000.0);
	}

	/**
	 * The direction to {@code world}'s light at {@code turn}: east is +x, up is +y. Its right ascension is where it is now on
	 * its orbit as home sees it ({@link Solar#skyRa}, home's clock as deep space last saw it), so the lights wander slowly
	 * against the stars as the worlds go round. Not the Pale Moon's: see {@link #moon}.
	 */
	public static Vec3 direction(int world, double turn) {
		double ra = Math.toRadians(Solar.skyRa(world, SpaceFlight.clock())), dec = Math.toRadians(Solar.SKY[world][1]);
		double x0 = Math.cos(dec) * Math.sin(ra), y0 = Math.cos(dec) * Math.cos(ra), z0 = Math.sin(dec);
		double c = Math.cos(turn), s = Math.sin(turn);
		return new Vec3(x0 * c - y0 * s, x0 * s + y0 * c, z0);
	}

	/**
	 * The direction to the Pale Moon from {@code at} on {@code level}: the moon, where the sky draws it (east is +x, up is +y).
	 * With Jaymo's Kingdoms loaded that is its way round home on the eight-day month, the same as {@code core.Solar} and the
	 * moon's place in deep space; without it, the game's own moon, always opposite the sun. While a world
	 * is falling, off its way ({@code incursion.MoonDrift}).
	 */
	public static Vec3 moon(Level level, Vec3 at) {
		return com.jaymospowers.power.zfighter.incursion.MoonDrift.moon(level, at);
	}

	/** Whether the moon can be seen through a telescope: up, not lost in the sun's glare, and no rain. By day too, as the real one. */
	public static boolean moonSeen(Level level, Vec3 at, Vec3 dir) {
		float rad = level.environmentAttributes().getValue(EnvironmentAttributes.SUN_ANGLE, at) * Mth.DEG_TO_RAD;
		double fromSun = Math.toDegrees(Math.acos(Mth.clamp(dir.dot(new Vec3(-Mth.sin(rad), Mth.cos(rad), 0.0)), -1.0, 1.0)));
		return dir.y > 0.0 && fromSun > MOON_GLARE && !level.isRaining();
	}

	/** How dark the sky is, 0 (day) to 1, by the sun's depth. */
	public static boolean dark(Level level) {
		return -Math.cos(turn(level.getOverworldClockTime(), 0.0F)) > DUSK_AT && !level.isRaining();
	}

	/** Whether the world {@code world} has a light in home's sky to look beside: those farther out than these are lost in the sun's glare. */
	public static boolean lit(int world) {
		return world >= 0 && world < Charts.WORLDS;
	}

	/** The way from {@code at} on home to the one that {@code state} is (unit): where it hangs over home, or just beside the light of the world it's falling on, and nearer to it as it comes. */
	public static Vec3 falling(Level level, Vec3 at, Incursion.State state, double turn) {
		if (state.target() == SpaceFlight.HOME) {
			return Incursion.sky(state);
		}
		boolean moon = state.target() == ZFighterSpace.MOON;
		Vec3 light = (moon ? moon(level, at) : direction(state.target(), turn)).normalize();
		double off = Math.toRadians(Mth.lerp(state.near(), BESIDE_FAR, BESIDE_NEAR) + (moon ? MOON_FACE : 0.0));
		return light.scale(Math.cos(off)).add(light.cross(new Vec3(0.0, 0.0, 1.0)).normalize().scale(Math.sin(off)));
	}

	/** Whether the one that {@code state} is can be made out from {@code at} on home, if nothing stands in the way: over home by day too, as the moon. */
	public static boolean fallingSeen(Level level, Vec3 at, Incursion.State state) {
		if (state.target() == SpaceFlight.HOME) {
			return !level.isRaining();
		}
		return state.target() == ZFighterSpace.MOON ? moonSeen(level, at, moon(level, at)) : lit(state.target()) && dark(level);
	}

	// ---------------------------------------------------------------- looking

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % LOOK_EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.overworld().players()) {
			look(server.overworld(), player);
		}
		WATCHING.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
		FALLING.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
	}

	/** {@code player} has a telescope to their eye: one in the hand, or one on its stand (Jaymo's Kingdoms'). */
	private static boolean scoping(ServerPlayer player) {
		return player.isUsingItem() && player.getUseItem().is(TELESCOPES) || KingdomsCompat.atTelescope(player);
	}

	/** The falling world {@code look} is on, from {@code eye}; or {@link Incursion.State#QUIET}. */
	static Incursion.State aimed(ServerLevel level, ServerPlayer player, double turn, Vec3 eye, Vec3 look) {
		for (Incursion.State state : Incursion.all(level.getServer())) {
			if (!fallingSeen(level, eye, state)) {
				continue;
			}
			Vec3 to = falling(level, eye, state, turn);
			double aim = state.target() == SpaceFlight.HOME ? Math.max(AIM_DEGREES, Math.toDegrees(Incursion.halfWidth(state))) : AIM_DEGREES;
			if (to.y > 0.0 && Math.toDegrees(Math.acos(Mth.clamp(look.dot(to), -1.0, 1.0))) <= aim
				&& level.clip(new ClipContext(eye, eye.add(look.scale(SEE_RANGE)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS) {
				return state;
			}
		}
		return Incursion.State.QUIET;
	}

	/** {@code player} keeps a falling world in view: true till they've made it out and had time to read what it was. */
	private static boolean watchFalling(ServerLevel level, ServerPlayer player, double turn, Vec3 eye, Vec3 look) {
		Incursion.State state = Incursion.falling(level.getServer()) ? aimed(level, player, turn, eye, look) : Incursion.State.QUIET;
		if (!state.on()) {
			FALLING.remove(player.getUUID());
			return false;
		}
		int[] watch = FALLING.get(player.getUUID());
		if (watch == null || watch[0] != state.target()) {
			watch = new int[] {state.target(), 0};
			FALLING.put(player.getUUID(), watch);
			level.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.3F, 0.7F);
		}
		watch[1] += LOOK_EVERY;
		if (watch[1] == WATCH_TICKS) {
			madeOut(player, state);
		}
		return watch[1] < WATCH_TICKS * 2;
	}

	/** {@code player} has made out who's on it, and writes it down if they've a journal to write it in. */
	public static void madeOut(ServerPlayer player, Incursion.State state) {
		boolean written = KingdomsCompat.call("astronomy.FallPages", "watched", new Class<?>[] {ServerPlayer.class, int.class, int.class}, false,
			player, state.target(), state.kind()) instanceof Boolean wrote && wrote;
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.scope.falling." + state.what().name().toLowerCase(java.util.Locale.ROOT)).withStyle(ChatFormatting.AQUA));
		player.level().playSound(null, player.blockPosition(), written ? SoundEvents.VILLAGER_WORK_CARTOGRAPHER : SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.6F, 0.8F);
	}

	private static void look(ServerLevel level, ServerPlayer player) {
		if (!player.isAlive() || player.isSpectator() || !scoping(player)
			|| !level.canSeeSky(player.blockPosition().above())) {
			WATCHING.remove(player.getUUID());
			FALLING.remove(player.getUUID());
			return;
		}
		Vec3 look = player.getLookAngle();
		double turn = turn(level.getOverworldClockTime(), 0.0F);
		Vec3 eye = player.getEyePosition();
		if (watchFalling(level, player, turn, eye, look)) {
			// (one thing at a time: the world behind it is found after)
			WATCHING.remove(player.getUUID());
			return;
		}
		boolean dark = dark(level);
		int found = -1;
		for (int world = 0; world < Charts.WORLDS && found < 0; world++) {
			if (Charts.read(player, world)) {
				continue;
			}
			// the Pale Moon is the moon itself, seen by day as well; every other world is a faint light, seen only by night
			boolean moon = world == ZFighterSpace.MOON;
			Vec3 to = moon ? moon(level, eye) : direction(world, turn);
			if ((moon ? moonSeen(level, eye, to) : dark && to.y > 0.0) && Math.toDegrees(Math.acos(Mth.clamp(look.dot(to.normalize()), -1.0, 1.0))) <= AIM_DEGREES
				&& level.clip(new ClipContext(eye, eye.add(to.scale(SEE_RANGE)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS) {
				found = world;
			}
		}
		int[] watch = WATCHING.get(player.getUUID());
		if (found < 0) {
			WATCHING.remove(player.getUUID());
			return;
		}
		if (watch == null || watch[0] != found) {
			watch = new int[] {found, 0};
			WATCHING.put(player.getUUID(), watch);
			level.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.3F, 1.8F);
		}
		watch[1] += LOOK_EVERY;
		if (watch[1] < WATCH_TICKS) {
			return;
		}
		WATCHING.remove(player.getUUID());
		if (Charts.mark(player, found)) {
			PodLog.note(player, PodLog.Step.SCOPED);
			level.playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.5F, 1.6F);
			level.sendParticles(MagicFx.LIGHT, player.getX(), player.getEyeY() + 0.4, player.getZ(), 10, 0.3, 0.3, 0.3, 0.02);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.scope.found", Component.translatable("space.jaymospowers.dest." + ZFighterSpace.DESTS[found].key()))
				.withStyle(ChatFormatting.AQUA));
		}
	}

	// ---------------------------------------------------------------- the hint

	/** The compass point (0 north, 1 north-east ... 7 north-west) of a direction. */
	static int compass(Vec3 dir) {
		double bearing = Math.toDegrees(Math.atan2(dir.x, -dir.z));
		return Math.floorMod(Math.round(bearing / 45.0), 8);
	}

	/**
	 * Which part of the sky to search for {@code world}: where its light stands highest in the night (a compass point, low, middling
	 * or high, and early, deep or late in the night), as a line of talk. The Pale Moon has no fixed place: the hint says it is the moon.
	 */
	public static Component hint(int world) {
		if (world == ZFighterSpace.MOON) {
			return Component.translatable("talk.jaymospowers.stardust.hint_moon");
		}
		double bestHeight = -2.0;
		int bestTime = HINT_FROM;
		Vec3 best = direction(world, turn(HINT_FROM, 0.0F));
		for (int time = HINT_FROM; time <= HINT_TO; time += HINT_STEP) {
			Vec3 dir = direction(world, turn(time, 0.0F));
			if (dir.y > bestHeight) {
				bestHeight = dir.y;
				bestTime = time;
				best = dir;
			}
		}
		if (bestHeight <= 0.0) {
			return Component.translatable("talk.jaymospowers.stardust.hint_below", Component.translatable("space.jaymospowers.dest." + ZFighterSpace.DESTS[world].key()));
		}
		int height = bestHeight < 0.35 ? 0 : bestHeight < 0.7 ? 1 : 2;
		int night = bestTime < 16000 ? 0 : bestTime < 20000 ? 1 : 2;
		return Component.translatable("talk.jaymospowers.stardust.hint", Component.translatable("space.jaymospowers.dest." + ZFighterSpace.DESTS[world].key() + ".light"),
			Component.translatable("talk.jaymospowers.stardust.compass." + compass(best)), Component.translatable("talk.jaymospowers.stardust.height." + height),
			Component.translatable("talk.jaymospowers.stardust.night." + night));
	}
}
