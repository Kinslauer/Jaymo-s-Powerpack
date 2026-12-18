package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.phys.Vec3;

/**
 * (Andy, 2026-12-18, with a clip of a blast felling a stand of trees: "an explosion and tree felling like this should be
 * heard from this many blocks away") Blasts, falling trees and collapsing buildings carry far. Vanilla tells only the
 * players within 64 blocks that an explosion went off, and a tree's crash or a wall's fall is an ordinary sound, heard
 * 16 to 38 blocks off. So a long way off you saw the smoke and the trees come down in silence.
 * <p>
 * Now the server sends players farther away a far sound of their own ({@link Far}): a blast's long rumble
 * ({@code blast.far}), a trunk giving way ({@code fall.far_crack}) or something heavy landing ({@code fall.far_thud}).
 * How far each carries goes by its size (Andy's picks on the question page):
 * <ul>
 * <li><b>an explosion</b> by its radius ({@link #blastReach}): a creeper about 96 blocks, TNT about 160, the biggest
 * (a charged creeper, a meteor, a stack of TNT) up to 256. Tiny ones (wind charges, fireballs) don't carry.</li>
 * <li><b>a tree</b> by its logs, <b>a building</b> by the blocks coming down ({@link #fallReach}): about 48 blocks for a
 * small one, 96 for a big one, 128 for a giant.</li>
 * </ul>
 * The client ({@code client.sound.Blasts#far}) holds each back until it would reach you (sound runs about 17 blocks a
 * tick, so you see the tree go first), dulls its top end with distance, and plays it at the "Far sounds" setting.
 * <p>
 * <b>What's between</b> (a hill, the rock over a cave) muffles it through Sound Physics Remastered, which muffles every
 * sound the game plays; the Craft Guide's rule is that we build no occlusion of our own on top of it.
 * <p>
 * Kingdoms sends its trees and collapses through the object share {@link #SHARE}, as {@code {level, at, kind, blocks}}.
 * Mobs don't hear these (Andy: only what players hear).
 */
public final class FarSounds {
	/** The object share Kingdoms sends through: a {@code Consumer<Object[]>} taking {level, at (Vec3), kind (String), blocks (Integer)}. */
	public static final String SHARE = "jaymospowers:far_sound";

	public static final Identifier BLAST = JaymosPowers.id("blast.far"), CRACK = JaymosPowers.id("fall.far_crack"),
		THUD = JaymosPowers.id("fall.far_thud");

	// ---- tuning ----
	/** An explosion's reach: this many blocks for a creeper's radius (3), this many more per point of radius, within these. */
	static final double BLAST_BASE = 96.0, BLAST_PER_RADIUS = 64.0, BLAST_MIN = 64.0, BLAST_MAX = 256.0;
	/** Smaller explosions than this (wind charges, ghast fireballs) don't carry past vanilla's own. */
	static final float BLAST_SMALLEST = 2.0F;
	/** Players nearer than this hear a blast's near sounds and the client's own layers; the far rumble starts here. */
	static final double BLAST_FROM = 20.0;
	/** A fall's reach: this many blocks for a small tree (FALL_SMALL logs or fewer), this many more per block, at most FALL_MAX. */
	static final double FALL_BASE = 48.0, FALL_PER_BLOCK = 3.0, FALL_MAX = 128.0;
	static final int FALL_SMALL = 5;
	/** Players nearer than this hear a fall's own sounds well enough. */
	static final double FALL_FROM = 24.0;
	/** One far sound of a kind within this many blocks of another in this many ticks is the same one (a meteor's ring of blasts, a house's every wall). */
	static final double SAME_NEAR = 12.0;
	static final long SAME_TICKS = 10L;

	private record Sent(Identifier sound, Vec3 at, double reach, long tick) {
	}

	private static final Map<ServerLevel, List<Sent>> RECENT = new IdentityHashMap<>();

	private FarSounds() {
	}

	/** Server → client: {@code sound} at {@code at}, carrying {@code reach} blocks, at {@code pitch}. */
	public record Far(Identifier sound, Vec3 at, float reach, float pitch) implements CustomPacketPayload {
		public static final Type<Far> TYPE = new Type<>(JaymosPowers.id("far_sound"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Far> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeIdentifier(p.sound);
				Vec3.STREAM_CODEC.encode(buf, p.at);
				buf.writeFloat(p.reach);
				buf.writeFloat(p.pitch);
			},
			buf -> new Far(buf.readIdentifier(), Vec3.STREAM_CODEC.decode(buf), buf.readFloat(), buf.readFloat()));

		@Override
		public Type<Far> type() {
			return TYPE;
		}
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Far.TYPE, Far.CODEC);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> RECENT.clear());
		FabricLoader.getInstance().getObjectShare().put(SHARE, (Consumer<Object[]>) FarSounds::shared);
	}

	/** Kingdoms' trees and buildings: {level, at, kind ("crack" or "thud"), blocks}. */
	private static void shared(Object[] args) {
		if (args.length >= 4 && args[0] instanceof ServerLevel level && args[1] instanceof Vec3 at && args[2] instanceof String kind
			&& args[3] instanceof Integer blocks) {
			fall(level, at, kind.equals("crack"), blocks);
		}
	}

	// ---- reach by size ----

	/** How far an explosion of {@code radius} carries (blocks); 0 for one too small to carry. */
	public static double blastReach(float radius) {
		return radius < BLAST_SMALLEST ? 0.0 : Mth.clamp(BLAST_BASE + (radius - 3.0) * BLAST_PER_RADIUS, BLAST_MIN, BLAST_MAX);
	}

	/** How far a tree of {@code blocks} logs (or a building's {@code blocks} coming down) carries. */
	public static double fallReach(int blocks) {
		return Math.min(FALL_MAX, FALL_BASE + Math.max(0, blocks - FALL_SMALL) * FALL_PER_BLOCK);
	}

	// ---- the sounds ----

	/** (ServerExplosion.explode) An explosion goes off: those past its near sounds hear its rumble, out to its reach. */
	public static void explosion(ServerExplosion explosion) {
		float radius = explosion.radius();
		double reach = blastReach(radius);
		if (reach <= 0.0) {
			return;
		}
		// bigger is lower, as the near layers are (Blasts)
		float size = Mth.clamp(radius / 4.0F, 0.5F, 2.0F);
		float pitch = (0.8F + explosion.level().getRandom().nextFloat() * 0.2F) / (float)Math.sqrt(size);
		send(explosion.level(), explosion.center(), BLAST, BLAST_FROM, reach, pitch);
	}

	/** A tree (or a building) gives way ({@code crack}) or lands, {@code blocks} of it. */
	public static void fall(ServerLevel level, Vec3 at, boolean crack, int blocks) {
		double reach = fallReach(blocks);
		// a big trunk is deeper
		float pitch = Mth.clamp(1.1F - (float)(reach - FALL_BASE) / 200.0F, 0.6F, 1.1F) * (0.92F + level.getRandom().nextFloat() * 0.16F);
		send(level, at, crack ? CRACK : THUD, FALL_FROM, reach, pitch);
	}

	/** {@code sound} at {@code at} to everyone between {@code from} and {@code reach} blocks off. */
	static void send(ServerLevel level, Vec3 at, Identifier sound, double from, double reach, float pitch) {
		if (level.players().isEmpty() || again(level, at, sound, reach)) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			Vec3 ear = player.getEyePosition();
			double d = ear.distanceTo(at);
			if (d < from || d > reach) {
				continue;
			}
			ServerPlayNetworking.send(player, new Far(sound, at, (float)reach, Mth.clamp(pitch, 0.5F, 2.0F)));
		}
	}

	/** Whether this is the same far sound as one just sent near it (a smaller or equal one is dropped). */
	private static boolean again(ServerLevel level, Vec3 at, Identifier sound, double reach) {
		long now = level.getGameTime();
		List<Sent> recent = RECENT.computeIfAbsent(level, l -> new ArrayList<>());
		recent.removeIf(s -> now - s.tick > SAME_TICKS);
		for (Sent s : recent) {
			if (s.sound.equals(sound) && s.reach >= reach && s.at.distanceToSqr(at) < SAME_NEAR * SAME_NEAR) {
				return true;
			}
		}
		recent.add(new Sent(sound, at, reach, now));
		return false;
	}
}
