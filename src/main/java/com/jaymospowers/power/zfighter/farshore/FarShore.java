package com.jaymospowers.power.zfighter.farshore;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.galaxy.Galaxy;
import com.jaymospowers.power.zfighter.hollow.Hollow;
import com.jaymospowers.power.zfighter.others.OtherSun;
import com.mojang.serialization.Codec;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Far Shore (Andy's picks, 2026-12-27; {@code docs/Far-Shore-Plan.md}): another galaxy, round a huge old red sun, that lies so far
 * out in the same deep space as ours that nobody could fly there. The way is a tear in the dark, out past the last of our worlds'
 * orbits, with its other end out past the last of theirs: fly into either and you come out of the other, still moving, in anything
 * that flies ({@link #through}). It's there from the start, for whoever goes out far enough.
 * <p>
 * If Oskar winds the old Overworld back ({@code farwatch.OskarsWay}), the tear closes behind him {@link #CLOSES} days later. Everyone is
 * told, and told again; whoever is still out there then is sent home, and what they built stays behind.
 */
public final class FarShore {
	// ---- tuning ----
	/** The middle of the red sun, how big it is, and how near its middle it burns (as {@link SpaceFlight#SUN_HEAT} does at ours). */
	public static final Vec3 SUN = new Vec3(120000.0, 0.0, 0.0);
	public static final double SUN_RADIUS = 620.0, SUN_HEAT = 900.0;
	/** The tear's two ends: past the last of our orbits, and past the last of theirs. */
	public static final Vec3 NEAR = new Vec3(4700.0, 140.0, 0.0), FAR = SUN.add(-3600.0, 120.0, 0.0);
	/** How near an end's middle takes you through, how far past the other end's middle you come out, and how slowly at the least (blocks, blocks a tick). */
	public static final double TEAR = 26.0;
	private static final double OUT = TEAR + 14.0, SLOWEST = 0.8;
	/** The other end is made ready with somebody this near one. */
	private static final double READY = 320.0;
	private static final int READY_EVERY = 20;
	/** After Oskar's winding the tear closes in this many days. */
	public static final int CLOSES = 3;
	private static final long DAY = 24000L;
	/** The last warning comes this long before. */
	private static final long LAST = 1200L;

	/** On the Overworld: when the tear closes (the game's time); {@link #SHUT} once it has; absent while it's open for good. */
	public static final AttachmentType<Long> CLOSING = AttachmentRegistry.create(JaymosPowers.id("far_shore_closing"), b -> b.persistent(Codec.LONG));
	private static final long SHUT = -1L;
	/** On a player: they've been out there, so its worlds are on their star map. Kept through death. */
	public static final AttachmentType<Boolean> BEEN = AttachmentRegistry.create(JaymosPowers.id("far_shore_been"), b -> b.persistent(Codec.BOOL).copyOnDeath());

	/** Server → client: whether the tear is open. */
	public record Open(boolean open) implements CustomPacketPayload {
		public static final Type<Open> TYPE = new Type<>(JaymosPowers.id("far_shore_open"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Open> CODEC = CustomPacketPayload.codec((p, buf) -> buf.writeBoolean(p.open), buf -> new Open(buf.readBoolean()));

		@Override
		public Type<Open> type() {
			return TYPE;
		}
	}

	/** The server's word on whether it's open, and the client's as last told. */
	private static volatile boolean open = true, seen = true;

	private FarShore() {
	}

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Open.TYPE, Open.CODEC);
		Registry.register(BuiltInRegistries.CHUNK_GENERATOR, JaymosPowers.id("far_shore"), ShoreGenerator.CODEC);
		TwainWeight.init();
		ShoreWeather.init();
		ShoreCradle.init();
		ShoreBladder.init();
		com.jaymospowers.power.zfighter.farshore.town.ShoreFolk.init();
		com.jaymospowers.power.zfighter.farshore.town.ShoreFolkTalk.init();
		com.jaymospowers.power.zfighter.farshore.town.ShoreThrowers.init();
		com.jaymospowers.power.zfighter.farshore.life.ShoreLife.init();
		ServerLifecycleEvents.SERVER_STARTED.register(server -> open = closing(server) != SHUT);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> open = true);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> tell(handler.player));
		ServerTickEvents.END_SERVER_TICK.register(FarShore::tick);
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> FarShoreCommand.register(dispatcher));
	}

	// ---------------------------------------------------------------- which side of the tear something is

	/** Whether {@code at} (in deep space) is out by the Far Shore, rather than by our own sun. */
	public static boolean over(Vec3 at) {
		return at.x > SUN.x * 0.5;
	}

	/** Whether {@code entity} is out there: in the dark by the red sun, or on one of its worlds. */
	public static boolean there(net.minecraft.world.entity.Entity entity) {
		return ShoreWorld.of(entity.level()) != null || entity.level().dimension() == SpaceFlight.DEEP_SPACE && over(entity.position());
	}

	/** The galaxies of deep space: ours, this one, the Black Reef's, which has no sun ({@link Hollow}), and one for each of the other Overworlds ({@link OtherSun}). */
	private static final int OURS = 0, SHORE = 1, REEF = 2, OTHERS = 3;

	private static int galaxy(Vec3 at) {
		OtherSun other = OtherSun.at(at);
		return over(at) ? SHORE : Hollow.over(at) ? REEF : other != null ? OTHERS + other.ordinal() : OURS;
	}

	/** The sun {@code at} is by (in the Reef's galaxy, one too far off to matter), how big it is, and how near its middle it burns. */
	public static Vec3 sun(Vec3 at) {
		OtherSun other = OtherSun.at(at);
		return over(at) ? SUN : Hollow.over(at) ? Hollow.NO_SUN : other != null ? other.sun : SpaceFlight.SUN;
	}

	public static double sunRadius(Vec3 at) {
		OtherSun other = OtherSun.at(at);
		return over(at) ? SUN_RADIUS : other != null ? other.sunRadius() : SpaceFlight.SUN_RADIUS;
	}

	public static double sunHeat(Vec3 at) {
		OtherSun other = OtherSun.at(at);
		return over(at) ? SUN_HEAT : other != null ? other.sunHeat() : SpaceFlight.SUN_HEAT;
	}

	/** Whether {@code a} and {@code b} are in the same galaxy. */
	public static boolean together(Vec3 a, Vec3 b) {
		return galaxy(a) == galaxy(b);
	}

	/** The end of the tear on {@code at}'s side. */
	public static Vec3 end(Vec3 at) {
		return over(at) ? FAR : NEAR;
	}

	/** Where to head for from {@code from}, bound for {@code to}: there, or what leads there when it's in another galaxy (this side's end of the tear, or the Hollow's). */
	public static Vec3 toward(Vec3 from, Vec3 to) {
		if (together(from, to)) {
			return to;
		}
		if (Galaxy.dark(from, to)) {
			return Galaxy.steer(from, to);
		}
		OtherSun out = OtherSun.at(from), in = OtherSun.at(to);
		return over(from) ? FAR : Hollow.over(from) ? Hollow.FAR : out != null ? out.far : over(to) ? NEAR : in != null ? in.near : Hollow.NEAR;
	}

	/** How far it is from {@code from} to {@code to}, by the tear and the Hollow if need be (blocks). */
	public static double way(Vec3 from, Vec3 to) {
		double far = 0.0;
		while (!together(from, to)) {
			if (Galaxy.dark(from, to)) {
				return far + Galaxy.far(from, to);
			}
			Vec3 gate = toward(from, to);
			far += from.distanceTo(gate);
			Vec3 other = OtherSun.other(gate);
			from = other != null ? other : gate == FAR ? NEAR : gate == NEAR ? FAR : gate == Hollow.FAR ? Hollow.NEAR : Hollow.FAR;
		}
		return far + from.distanceTo(to);
	}

	// ---------------------------------------------------------------- through it

	/** Whether {@code player} has ever been out there. */
	public static boolean been(ServerPlayer player) {
		return player.getAttachedOrElse(BEEN, false);
	}

	/** Whether it's open. */
	public static boolean open() {
		return open;
	}

	/** Whether it's shut, as far as this side knows (the server, or a client as last told). */
	public static boolean shut() {
		return !open || !seen;
	}

	/** (Client) Whether it's open, as last told. */
	public static boolean seenOpen() {
		return seen;
	}

	public static void seen(boolean now) {
		seen = now;
	}

	/** Where something at {@code at}, going {@code motion}, comes out: past the other end, the same way on. Null when it isn't in the tear. */
	public static @Nullable Vec3 through(Vec3 at, Vec3 motion) {
		Vec3 end = end(at);
		if (!open || at.distanceToSqr(end) > TEAR * TEAR) {
			return null;
		}
		Vec3 on = motion.lengthSqr() < 1.0E-4 ? end.subtract(at) : motion;
		on = on.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : on.normalize();
		return (over(at) ? NEAR : FAR).add(on.scale(OUT));
	}

	/** How it goes on from there: as it went in, but never so slowly that it hangs in the way. */
	public static Vec3 onward(Vec3 motion) {
		double speed = motion.length();
		return speed < 1.0E-3 ? new Vec3(SLOWEST, 0.0, 0.0) : motion.scale(Math.max(speed, SLOWEST) / speed);
	}

	/** The far end's chunks made ready for somebody nearing this one, now and then. */
	public static void ready(ServerLevel space, Vec3 at, int now) {
		if (open && now % READY_EVERY == 0 && at.distanceToSqr(end(at)) < READY * READY) {
			keep(space, over(at) ? NEAR : FAR);
		}
	}

	private static void keep(ServerLevel space, Vec3 at) {
		space.getChunkSource().addTicketWithRadius(SpaceFlight.KEEP, ChunkPos.containing(BlockPos.containing(at)), 3);
	}

	/** {@code player} has gone through and is at {@code at}: the sound of it, a ring of its light, and where they are now. */
	public static void came(ServerPlayer player, Vec3 at) {
		ServerLevel space = player.level();
		if (over(at)) {
			player.setAttached(BEEN, true);
		}
		space.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.AMBIENT, 1.2F, 0.5F);
		space.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.AMBIENT, 1.6F, 0.5F);
		MagicFx.ring(space, at, at.subtract(end(at)).normalize(), 12.0F, over(at) ? 0xFF6A3A : 0x9FD0FF, 20);
		player.sendOverlayMessage(Component.translatable(over(at) ? "message.jaymospowers.far_shore.there" : "message.jaymospowers.far_shore.back")
			.withStyle(over(at) ? ChatFormatting.RED : ChatFormatting.AQUA));
	}

	// ---------------------------------------------------------------- its closing

	private static long closing(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(CLOSING, 0L);
	}

	/** How many days are left till it closes, rounded up; 0 when it isn't closing (or has closed). */
	public static int daysLeft(MinecraftServer server) {
		long at = closing(server);
		return at <= 0L ? 0 : (int) Math.max(1L, (at - server.overworld().getGameTime() + DAY - 1L) / DAY);
	}

	/** Oskar has wound the old land back: the tear begins to close behind him. */
	public static void closes(MinecraftServer server) {
		if (closing(server) == 0L) {
			server.overworld().setAttached(CLOSING, server.overworld().getGameTime() + CLOSES * DAY);
		}
	}

	/** (An operator's) open for good, or shut now. */
	static void set(MinecraftServer server, boolean to) {
		if (to) {
			server.overworld().removeAttached(CLOSING);
		} else {
			server.overworld().setAttached(CLOSING, SHUT);
		}
		open = to;
		server.getPlayerList().getPlayers().forEach(FarShore::tell);
	}

	private static void tell(ServerPlayer player) {
		if (ServerPlayNetworking.canSend(player, Open.TYPE)) {
			ServerPlayNetworking.send(player, new Open(open));
		}
	}

	private static void tick(MinecraftServer server) {
		if (!open) {
			if (server.getTickCount() % 20 == 0) {
				sendHome(server);
			}
			return;
		}
		long at = closing(server);
		if (at <= 0L) {
			return;
		}
		long left = at - server.overworld().getGameTime();
		if (left <= 0L) {
			set(server, false);
			everyone(server, Component.translatable("message.jaymospowers.far_shore.shut"));
			sendHome(server);
			return;
		}
		// (a while after Oskar's gone, so it isn't lost in the rest of it; then each day, and at the last)
		if (left == CLOSES * DAY - LAST || left < CLOSES * DAY - LAST && left % DAY == 0L) {
			int days = daysLeft(server);
			everyone(server, days == 1 ? Component.translatable("message.jaymospowers.far_shore.closing.one") : Component.translatable("message.jaymospowers.far_shore.closing", days));
		} else if (left == LAST) {
			everyone(server, Component.translatable("message.jaymospowers.far_shore.closing.last"));
		}
	}

	private static void everyone(MinecraftServer server, Component words) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			player.sendSystemMessage(words.copy().withStyle(ChatFormatting.RED));
		}
	}

	/** Anyone still out there with the way shut wakes at home, unless they flew there across the dark and can fly back ({@link Galaxy}). (Whoever flies a pod or a ship is put out by our end of it, ship and all: {@code pod.PodSpace}.) */
	private static void sendHome(MinecraftServer server) {
		for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
			if (there(player) && !Galaxy.flew(player) && player.isAlive() && !player.isSpectator() && !player.isCreative() && !SpaceFlight.podded(player)) {
				player.stopRiding();
				player.teleport(player.findRespawnPositionAndUseSpawnBlock(false, TeleportTransition.DO_NOTHING));
				player.resetFallDistance();
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.far_shore.sent_home").withStyle(ChatFormatting.RED));
			}
		}
	}
}
