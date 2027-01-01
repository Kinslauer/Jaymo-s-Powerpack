package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.incursion.Comings;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * The black over our own sky (Andy's picks, 2026-12-29). The Reef is the King's cage: beat him down there and it opens, and
 * {@link #AFTER} later the black comes for us; if nobody ever goes, he gets out by himself once the world is {@link #LATE_DAYS} old.
 * His drakes weave a shell over the sky that closes in {@link #CLOSES}, till noon is as dark as midnight: monsters come out at all
 * hours and don't burn, and nothing grows. It stays until somebody beats him ({@link #breaks}). What he does by night is
 * {@link ShellNights}; the shell itself is drawn by the client ({@code client.power.web.ShellSky}).
 */
public final class BlackShell {
	// ---- tuning ----
	/** From the first of it to the sky all shut (ticks: three days), and from the cage opening to the first of it (half a day). */
	static final int CLOSES = 72_000, AFTER = 12_000;
	/** He gets out by himself once the world has run this many days. */
	static final int LATE_DAYS = 150;
	/** How often the sky is sent, and how often it's asked whether he's out (ticks). */
	private static final int SENDS = 40, LOOKS = 200;
	/** From this much of it, nothing grows and what burns by day doesn't. */
	static final float STOPS = 0.5F;
	/** The light the sky gives under all of it (the game's own midnight), for monsters and for the eye. */
	private static final float NIGHT_LIGHT = 4.0F, NIGHT_SHINE = 0.24F;
	/** Gone through by somebody with him in hand, no more of it than this is left. */
	private static final double TORN = 0.45;
	private static final int SKY = 0x050308, FOG = 0x0B070E;
	/** How fast the client's sky follows what it's told (a tick): torn open, it takes about ten seconds. */
	private static final float FOLLOWS = 0.005F;

	/** On the Overworld: when the black gets here (the game's time); when it did; that the cage has been opened; and that he's finished for good. */
	static final AttachmentType<Long> COMES = AttachmentRegistry.create(JaymosPowers.id("black_shell_comes"), b -> b.persistent(Codec.LONG));
	static final AttachmentType<Long> SINCE = AttachmentRegistry.create(JaymosPowers.id("black_shell_since"), b -> b.persistent(Codec.LONG));
	static final AttachmentType<Boolean> OPENED = AttachmentRegistry.create(JaymosPowers.id("reef_cage_opened"), b -> b.persistent(Codec.BOOL));
	static final AttachmentType<Boolean> FINISHED = AttachmentRegistry.create(JaymosPowers.id("reef_king_finished"), b -> b.persistent(Codec.BOOL));

	/** Server to player: how much of the sky is shut. */
	public record Sync(float over) implements CustomPacketPayload {
		public static final Type<Sync> TYPE = new Type<>(JaymosPowers.id("black_shell"));
		public static final StreamCodec<ByteBuf, Sync> CODEC = StreamCodec.composite(ByteBufCodecs.FLOAT, Sync::over, Sync::new);

		@Override
		public Type<Sync> type() {
			return TYPE;
		}
	}

	/** The client's: what it was last told, what it shows (eased towards that), and how much of that its eye is under (none from above the sky). */
	private static volatile float told, shown, under;
	private static float sent = -1.0F;

	private BlackShell() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Sync.TYPE, Sync.CODEC);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> ServerPlayNetworking.send(handler.player, new Sync(over(server))));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> sent = -1.0F);
		ServerTickEvents.END_SERVER_TICK.register(BlackShell::tick);
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> ShellCommand.register(dispatcher));
		ShellNights.register();
		ShellThings.register();
		ShellHoles.register();
		ShellSpire.register();
		KingSeized.register();
		ReefCrown.register();
	}

	// ---- how much of it there is -----------------------------------------------------------------------------------

	/** Whether the black is here. */
	public static boolean here(MinecraftServer server) {
		return server.overworld().hasAttached(SINCE);
	}

	/** How much of the sky is shut (0 to 1). */
	public static float over(MinecraftServer server) {
		// (its sky is asked for once while the Overworld itself is still being made)
		ServerLevel home = server.overworld();
		Long since = home == null ? null : home.getAttached(SINCE);
		return since == null ? 0.0F : (float) Mth.clamp((home.getGameTime() - since) / (double) CLOSES, 0.02, 1.0);
	}

	/** How much of the sky is shut over {@code level}, on whichever side it is. */
	public static float over(Level level) {
		if (level.dimension() != Level.OVERWORLD) {
			return 0.0F;
		}
		return level instanceof ServerLevel server ? over(server.getServer()) : under;
	}

	/** Whether nothing grows on {@code level} for want of a sun. */
	public static boolean stunts(ServerLevel level) {
		return level.dimension() == Level.OVERWORLD && level.hasAttached(SINCE) && over(level.getServer()) >= STOPS;
	}

	/** Whether nothing grows at {@code pos} for want of a sun: not where a hole's been rung in it ({@link ShellHoles}). */
	public static boolean stunts(ServerLevel level, net.minecraft.core.BlockPos pos) {
		return stunts(level) && !ShellHoles.over(level, Vec3.atCenterOf(pos));
	}

	public static boolean finished(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(FINISHED, false);
	}

	/** Whether the cage has ever been opened. */
	public static boolean opened(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(OPENED, false);
	}

	/** How it stands with him, for what's said of it: {@code shut}, {@code open} (he's on his way), {@code here}, {@code back} (beaten home again) or {@code finished}. */
	public static String stands(MinecraftServer server) {
		return finished(server) ? "finished" : here(server) ? "here" : server.overworld().hasAttached(COMES) ? "open" : opened(server) ? "back" : "shut";
	}

	// ---- its coming and going ---------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % SENDS == 0) {
			float over = over(server);
			if (over != sent) {
				sent = over;
				for (ServerPlayer player : server.getPlayerList().getPlayers()) {
					ServerPlayNetworking.send(player, new Sync(over));
				}
			}
		}
		if (server.getTickCount() % LOOKS != 0 || here(server) || finished(server) || server.getPlayerList().getPlayers().isEmpty()) {
			return;
		}
		ServerLevel home = server.overworld();
		Long comes = home.getAttached(COMES);
		if (comes == null) {
			if (!home.getAttachedOrElse(OPENED, false) && home.getGameTime() >= LATE_DAYS * 24_000L && Comings.quiet(server)) {
				open(server, 0);
			}
		} else if (home.getGameTime() >= comes && Comings.quiet(server)) {
			comes(server);
		}
	}

	/** The cage is open: the black gets here in {@code ticks}. */
	static void open(MinecraftServer server, int ticks) {
		if (finished(server) || here(server)) {
			return;
		}
		ServerLevel home = server.overworld();
		home.setAttached(OPENED, true);
		home.setAttached(COMES, home.getGameTime() + ticks);
	}

	/** It's here. */
	static void comes(MinecraftServer server) {
		ServerLevel home = server.overworld();
		home.removeAttached(COMES);
		home.setAttached(OPENED, true);
		home.setAttached(SINCE, home.getGameTime());
		ShellNights.begins(server);
		for (ServerPlayer player : home.players()) {
			home.playSound(null, player.getX(), player.getY() + 30.0, player.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.AMBIENT, 3.0F, 0.5F);
			home.playSound(null, player.getX(), player.getY() + 30.0, player.getZ(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.AMBIENT, 2.0F, 0.5F);
		}
	}

	/** He's beaten: the shell tears open and the day comes in. */
	static void breaks(MinecraftServer server) {
		ServerLevel home = server.overworld();
		home.removeAttached(COMES);
		if (home.removeAttached(SINCE) == null) {
			return;
		}
		ShellNights.ends(server);
		com.jaymospowers.compat.KingdomsCompat.call("night.vampires.ShutSky", "broke", new Class<?>[] {ServerLevel.class}, null, home);
		com.jaymospowers.compat.KingdomsCompat.call("ShellHunters", "broke", new Class<?>[] {ServerLevel.class}, null, home);
		for (ServerPlayer player : home.players()) {
			Vec3 at = player.position();
			MagicFx.beam(home, at.add(0.0, 90.0, 0.0), at.add(0.0, 40.0, 0.0), 6.0F, 0xFFF0C8, 60);
			home.playSound(null, at.x, at.y + 20.0, at.z, SoundEvents.END_PORTAL_SPAWN, SoundSource.AMBIENT, 1.5F, 1.4F);
		}
	}

	/** Somebody has gone out through it with him in hand: half of it comes away. */
	static void torn(MinecraftServer server) {
		ServerLevel home = server.overworld();
		if (over(server) > TORN) {
			home.setAttached(SINCE, home.getGameTime() - (long) (CLOSES * TORN));
		}
	}

	/** He got away from whoever had him: back to his throne, and the shell comes down with nobody to hold it up. */
	static void away(MinecraftServer server) {
		breaks(server);
		ServerLevel reef = server.getLevel(ZFighterSpace.DESTS[ZFighterSpace.REEF].level());
		if (reef != null) {
			ReefWorld.kingBeaten(reef);
		}
	}

	/** That's the end of him. */
	static void finish(MinecraftServer server) {
		server.overworld().setAttached(FINISHED, true);
		breaks(server);
	}

	/** The King is down, wherever he was: on his throne that opens the cage, and out here it breaks the shell and sends him back to it. */
	static void beaten(ServerLevel level) {
		MinecraftServer server = level.getServer();
		if (ReefWorld.is(level)) {
			open(server, AFTER);
		} else if (level == server.overworld() && here(server)) {
			away(server);
		}
	}

	// ---- what's seen of it --------------------------------------------------------------------------------------------

	/** (Client) What the server says. */
	public static void hear(float over) {
		told = over;
	}

	/** (Client, every tick) Eases the sky towards what was said; {@code beneath}: how much of it this eye is under (0 to 1). */
	public static void ease(float beneath) {
		float to = told;
		shown = to > shown ? Math.min(to, shown + FOLLOWS) : Math.max(to, shown - FOLLOWS);
		under = shown * beneath;
	}

	/** (Client) Out of the world: there's nothing over it. */
	public static void forget() {
		told = shown = under = 0.0F;
	}

	/** (Client) How much of the sky is shut over this eye. Kingdoms' dark nights read it by reflection, for the lightmap and shader packs. */
	public static float dark() {
		return under;
	}

	/** (From the environment's own layers, for every level as it's made.) The sky and its light as the shell leaves them, for both sides. */
	public static void addLayers(EnvironmentAttributeSystem.Builder builder, Level level) {
		if (level.dimension() != Level.OVERWORLD) {
			return;
		}
		builder.addTimeBasedLayer(EnvironmentAttributes.SKY_LIGHT_LEVEL, (light, tick) -> {
			float over = over(level);
			return over <= 0.0F ? light : Mth.lerp(over, light, Math.min(light, NIGHT_LIGHT));
		});
		builder.addTimeBasedLayer(EnvironmentAttributes.MONSTERS_BURN, (burn, tick) -> burn && over(level) < STOPS);
		if (!level.isClientSide()) {
			return;
		}
		Vector3f black = ARGB.vector3fFromRGB24(SKY), haze = ARGB.vector3fFromRGB24(FOG);
		builder.addTimeBasedLayer(EnvironmentAttributes.SKY_LIGHT_FACTOR, (shine, tick) -> {
			float over = under;
			return over <= 0.0F ? shine : Mth.lerp(over, shine, Math.min(shine, NIGHT_SHINE));
		});
		builder.addTimeBasedLayer(EnvironmentAttributes.STAR_BRIGHTNESS, (stars, tick) -> stars * (1.0F - under));
		builder.addTimeBasedLayer(EnvironmentAttributes.SKY_COLOR, (sky, tick) -> under <= 0.0F ? sky : ARGB.srgbLerp(under, sky, black));
		builder.addTimeBasedLayer(EnvironmentAttributes.FOG_COLOR, (fog, tick) -> under <= 0.0F ? fog : ARGB.srgbLerp(under * 0.94F, fog, haze));
		builder.addTimeBasedLayer(EnvironmentAttributes.CLOUD_COLOR, (cloud, tick) -> {
			float over = under * 0.9F;
			return over <= 0.0F ? cloud : new Vector4f(Mth.lerp(over, cloud.x(), black.x), Mth.lerp(over, cloud.y(), black.y), Mth.lerp(over, cloud.z(), black.z), cloud.w());
		});
		builder.addTimeBasedLayer(EnvironmentAttributes.SUNRISE_SUNSET_COLOR, (glow, tick) -> under <= 0.0F ? glow : new Vector4f(glow.x(), glow.y(), glow.z(), glow.w() * (1.0F - under)));
	}
}
