package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * The Z Fighter's shared scene tools (Andy's Z Fighter beat sheet, 2026-12-02, rows Z2 and Z3): the small cinematic
 * moments every quest of the fighter's can call on, sent to the one player's game ({@code ZFighterScenesClient} plays
 * them).
 * <ul>
 * <li><b>Sensing a power far off</b> ({@link #sense}, Z2): in place of a line that says "about 300 blocks to the
 * north-east", the view turns a moment toward the source, a faint roll of ki comes in from that side and a low thrum
 * sounds. No text. Stronger sources turn the view further and sound louder. A power held down ({@code hidden}) is felt
 * only with Ki Sense on or on a lucky roll, and the roll is heard either way (Andy's note on the Kingdoms sheet: a sound
 * on success and on failure).</li>
 * <li><b>A foe lands</b> ({@link #arrive}, Z3): bars slide in, the view swings to him as he comes down, his name and
 * his music. Movement is never locked: three steps break out of it, the bars go and the name and music play on (Andy's
 * X10 note). Each foe lands his own way ({@link Entrance}): dropping from a height, out of a heat haze, in lightning,
 * or simply there (a door, a ring).</li>
 * </ul>
 */
public final class ZFighterScenes {
	/** What a {@link Shot} plays ({@link #GLANCE}: the view swings to someone a moment, no bars or name). */
	public static final int SENSE = 0, SENSE_MISS = 1, ARRIVAL = 2, GLANCE = 3, WORDS = 4;
	/**
	 * (the sagas' scenes) {@link #LOOK}: the view is drawn to a place a while (its ticks are the shot's strength);
	 * {@link #ORBIT}: bars, and the camera goes once round a spot (its radius is the strength); {@link #DREAD}: the colour
	 * drains from the edges of the screen a moment; {@link #SCOPE}: a look through a spyglass at a far place.
	 */
	public static final int LOOK = 5, ORBIT = 6, DREAD = 7, SCOPE = 8;
	/** {@link #VISTA}: bars, and a long shot from behind someone looking out (the Chamber-Worn at the Lookout's edge), the wind. */
	public static final int VISTA = 9;
	/** {@link #WAKE}: the screen black a while, then the world fading back in (coming to after the ape lets go). */
	public static final int WAKE = 10;
	/**
	 * (the Lookout's rites) {@link #LOW}: bars, and the camera set low and still at a spot, looking up at someone (a
	 * blessing, a rising); {@link #WHITE}: the screen goes white and fades back (pulled through the Chamber door);
	 * {@link #NIGHT}: the sky on your screen runs the night through to dawn ({@code 0} ticks stops it).
	 */
	public static final int LOW = 11, WHITE = 12, NIGHT = 13;
	/** (the Android rebuild) {@link #MUFFLE}: the world's sounds go dull a while, all but the Tinkerer's humming ({@code 0} lifts it). */
	public static final int MUFFLE = 14;
	/**
	 * (the wish orbs) {@link #RISE}: a long shot from behind you, the view tilting slowly up something tall rising at a
	 * spot (the dragon uncoiling), never locking you in; {@link #SKY}: the sky on your screen goes dark green ({@code 0}
	 * ticks gives it back).
	 */
	public static final int RISE = 15, SKY = 16;
	/** How strong a sense is at most, and the share of it a roll for a hidden power needs to beat (with Ki Sense off). */
	static final float STRONGEST = 1.0F, HIDDEN_ROLL = 0.35F;
	/** Who sees an arrival: players within this many blocks of where he lands. */
	static final double ARRIVAL_SEEN = 64.0;
	/** A dropping foe starts this far above where he lands; a hazy one this far off, walking in. */
	static final int DROP_HEIGHT = 12;
	static final double HAZE_FAR = 20.0;
	/** How long the haze hangs round a foe walking out of it (ticks). */
	static final int HAZE_TICKS = 60;

	/** How a foe comes in. */
	public enum Entrance {
		/** From above: he drops onto the spot, and the ground rings when he lands. */
		DROP,
		/** Out of a heat haze some way off, walking in. */
		HAZE,
		/** Down in a bolt of lightning (never a fire-starting one). */
		LIGHTNING,
		/** Already standing there: a door opened, a bell rang. */
		STANDING
	}

	/** Server → one player: a scene shot ({@link #SENSE}, {@link #SENSE_MISS}, {@link #ARRIVAL}). */
	public record Shot(int kind, int entity, double x, double y, double z, float strength, Component name) implements CustomPacketPayload {
		public static final Type<Shot> TYPE = new Type<>(JaymosPowers.id("zfighter_scene_shot"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Shot> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Shot::kind,
			ByteBufCodecs.VAR_INT, Shot::entity,
			ByteBufCodecs.DOUBLE, Shot::x,
			ByteBufCodecs.DOUBLE, Shot::y,
			ByteBufCodecs.DOUBLE, Shot::z,
			ByteBufCodecs.FLOAT, Shot::strength,
			ComponentSerialization.TRUSTED_STREAM_CODEC, Shot::name,
			Shot::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** A foe still coming in: the one dropping (till he lands), or walking out of a haze (till it lifts). */
	private record Landing(LivingEntity foe, Entrance entrance, long until) {
	}

	private static final List<Landing> LANDING = new ArrayList<>();

	private ZFighterScenes() {
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Shot.TYPE, Shot.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(ZFighterScenes::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> LANDING.clear());
	}

	// ---- sensing ------------------------------------------------------------------------------------------------------

	/**
	 * {@code player} feels a power at {@code at}, {@code strength} 0 to 1 (how big it is; a sleeping Giant or the sky's
	 * stone are near 1, a man's ki much less). {@code hidden}: a power held down, felt only with Ki Sense on or on a roll.
	 * True when it was felt.
	 */
	public static boolean sense(ServerPlayer player, Vec3 at, float strength, boolean hidden) {
		strength = Math.clamp(strength, 0.1F, STRONGEST);
		boolean felt = !hidden || ZFighterKiSense.isOn(player) || player.getRandom().nextFloat() < strength * HIDDEN_ROLL + 0.15F;
		send(player, new Shot(felt ? SENSE : SENSE_MISS, -1, at.x, at.y, at.z, strength, Component.empty()));
		return felt;
	}

	/** Nothing to feel ({@code player} reached for a power and found none): the miss's thin sound, no turn. */
	public static void nothing(ServerPlayer player) {
		send(player, new Shot(SENSE_MISS, -1, player.getX(), player.getY(), player.getZ(), 0.1F, Component.empty()));
	}

	/** {@code foe} holds off to talk with {@code player} ({@code on}) or is done talking: a lock on him stays social meanwhile (Z4). */
	static void words(ServerPlayer player, net.minecraft.world.entity.Entity foe, boolean on) {
		send(player, new Shot(WORDS, foe.getId(), foe.getX(), foe.getY(), foe.getZ(), on ? 1.0F : 0.0F, Component.empty()));
	}

	/** {@code player}'s view swings a moment to {@code who} and back to them: no bars, no name (a friend running in). */
	public static void glance(ServerPlayer player, net.minecraft.world.entity.Entity who) {
		send(player, new Shot(GLANCE, who.getId(), who.getX(), who.getY(), who.getZ(), 1.0F, Component.empty()));
	}

	/** {@code player}'s view is drawn to {@code at} for {@code ticks} and given back (a master points; a far light rises). */
	public static void look(ServerPlayer player, Vec3 at, int ticks) {
		send(player, new Shot(LOOK, -1, at.x, at.y, at.z, ticks, Component.empty()));
	}

	/** The camera goes once round {@code centre} at {@code radius} blocks, bars in (the sky's stone hums). */
	public static void orbit(ServerPlayer player, Vec3 centre, float radius) {
		send(player, new Shot(ORBIT, -1, centre.x, centre.y, centre.z, radius, Component.empty()));
	}

	/**
	 * Bars in, and the camera stands behind {@code who} and draws slowly back as he looks out the way he faces, the
	 * wind loud, for {@code ticks}. Three steps break out of it, as with every shot.
	 */
	public static void vista(ServerPlayer player, net.minecraft.world.entity.Entity who, int ticks) {
		send(player, new Shot(VISTA, who.getId(), who.getX(), who.getY(), who.getZ(), ticks, Component.empty()));
	}

	/** {@code player}'s screen goes black for {@code ticks}, the last third of it fading back to the world: coming to. */
	public static void wake(ServerPlayer player, int ticks) {
		send(player, new Shot(WAKE, -1, player.getX(), player.getY(), player.getZ(), ticks, Component.empty()));
	}

	/** The colour goes from the edges of {@code player}'s sight a moment: something is coming. */
	public static void dread(ServerPlayer player) {
		send(player, new Shot(DREAD, -1, player.getX(), player.getY(), player.getZ(), 1.0F, Component.empty()));
	}

	/**
	 * Bars in, and {@code player}'s camera stands still at {@code camera} (low, near the floor) looking up at {@code who}
	 * for {@code ticks}, following him if he rises. Three steps break out of it.
	 */
	public static void low(ServerPlayer player, Vec3 camera, net.minecraft.world.entity.Entity who, int ticks) {
		send(player, new Shot(LOW, who.getId(), camera.x, camera.y, camera.z, ticks, Component.empty()));
	}

	/** {@code player}'s screen goes white quickly and fades back over {@code ticks}: a blur of light. */
	public static void white(ServerPlayer player, int ticks) {
		send(player, new Shot(WHITE, -1, player.getX(), player.getY(), player.getZ(), ticks, Component.empty()));
	}

	/**
	 * The sky on {@code player}'s screen runs from now to dawn over {@code ticks} (stars wheeling, the moon going down, the
	 * east paling), holds the dawn a moment and gives the real sky back; the world's own time is untouched. Sent again,
	 * it starts over; {@code 0} stops it.
	 */
	public static void night(ServerPlayer player, int ticks) {
		send(player, new Shot(NIGHT, -1, player.getX(), player.getY(), player.getZ(), ticks, Component.empty()));
	}

	/** {@code player} hears the world dull and far for {@code ticks}, all but a hummed tune (on the Tinkerer's table); {@code 0} lifts it. */
	public static void muffle(ServerPlayer player, int ticks) {
		send(player, new Shot(MUFFLE, -1, player.getX(), player.getY(), player.getZ(), ticks, Component.empty()));
	}

	/**
	 * Bars in, and {@code player}'s camera stands back behind them and tilts slowly up from {@code base} to {@code height}
	 * blocks above it ({@code ZFighterScenesClient} times it): the dragon rising. Three steps break out of it.
	 */
	public static void rise(ServerPlayer player, Vec3 base, float height) {
		send(player, new Shot(RISE, -1, base.x, base.y, base.z, height, Component.empty()));
	}

	/** The sky on {@code player}'s screen fades to a dark green for {@code ticks} and back; {@code 0} gives it back now. */
	public static void sky(ServerPlayer player, int ticks) {
		send(player, new Shot(SKY, -1, player.getX(), player.getY(), player.getZ(), ticks, Component.empty()));
	}

	/** {@code player} looks through a spyglass at {@code at}: the view is drawn there, ringed in black, for {@code ticks}. */
	public static void scope(ServerPlayer player, Vec3 at, int ticks) {
		send(player, new Shot(SCOPE, -1, at.x, at.y, at.z, ticks, Component.empty()));
	}

	// ---- arrivals -----------------------------------------------------------------------------------------------------

	/**
	 * {@code foe} comes in to meet {@code player} by {@code entrance}, his name {@code name}: he is staged (dropped from
	 * above, sent out of a haze, struck in by lightning) and every player near where he lands gets the shot.
	 */
	public static void arrive(ServerPlayer player, LivingEntity foe, Component name, Entrance entrance) {
		ServerLevel level = player.level();
		Vec3 land = foe.position();
		switch (entrance) {
			case DROP -> {
				BlockPos above = BlockPos.containing(land).above(DROP_HEIGHT);
				if (level.noCollision(foe, foe.getBoundingBox().move(0.0, DROP_HEIGHT, 0.0))) {
					foe.teleportTo(land.x, above.getY(), land.z);
				}
				LANDING.add(new Landing(foe, entrance, level.getGameTime() + 200));
			}
			case HAZE -> {
				Vec3 from = player.position().subtract(land).horizontal();
				Vec3 back = from.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : from.normalize().scale(-1.0);
				Vec3 far = land.add(back.scale(HAZE_FAR - land.distanceTo(player.position()) > 0 ? HAZE_FAR - land.distanceTo(player.position()) : 0.0));
				BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(far));
				foe.teleportTo(far.x, ground.getY(), far.z);
				LANDING.add(new Landing(foe, entrance, level.getGameTime() + HAZE_TICKS));
				if (foe instanceof net.minecraft.world.entity.Mob mob) {
					mob.getNavigation().moveTo(player, 0.8);
				}
			}
			case LIGHTNING -> {
				LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.TRIGGERED);
				if (bolt != null) {
					bolt.snapTo(land);
					bolt.setVisualOnly(true);
					level.addFreshEntity(bolt);
				}
				ring(level, land);
			}
			case STANDING -> {
			}
		}
		for (ServerPlayer near : level.players()) {
			if (near.distanceToSqr(land) <= ARRIVAL_SEEN * ARRIVAL_SEEN) {
				send(near, new Shot(ARRIVAL, foe.getId(), land.x, land.y, land.z, 1.0F, name));
			}
		}
	}

	private static void tick(MinecraftServer server) {
		Iterator<Landing> it = LANDING.iterator();
		while (it.hasNext()) {
			Landing l = it.next();
			LivingEntity foe = l.foe();
			ServerLevel level = (ServerLevel)foe.level();
			long now = level.getGameTime();
			if (!foe.isAlive() || now > l.until()) {
				it.remove();
				continue;
			}
			if (l.entrance() == Entrance.DROP) {
				// (a fall he meant to take: it doesn't hurt him)
				foe.resetFallDistance();
				if (foe.onGround()) {
					ring(level, foe.position());
					it.remove();
				}
			} else if (l.entrance() == Entrance.HAZE && now % 2 == 0) {
				// the air round him wavers like heat over a road
				level.sendParticles(ParticleTypes.SMOKE, foe.getX(), foe.getY() + 1.0, foe.getZ(), 4, 0.6, 0.9, 0.6, 0.01);
				level.sendParticles(ParticleTypes.WHITE_ASH, foe.getX(), foe.getY() + 1.2, foe.getZ(), 3, 0.8, 1.0, 0.8, 0.0);
			}
		}
	}

	/** Where a foe comes down: the ground's own dust thrown out in a ring, a thud, a faint ring of his ki. */
	static void ring(ServerLevel level, Vec3 at) {
		BlockState under = level.getBlockState(BlockPos.containing(at).below());
		if (!under.isAir()) {
			BlockParticleOption dust = new BlockParticleOption(ParticleTypes.BLOCK, under);
			for (int i = 0; i < 24; i++) {
				double angle = Math.PI * 2.0 * i / 24.0;
				level.sendParticles(dust, at.x + Math.cos(angle) * 1.2, at.y + 0.1, at.z + Math.sin(angle) * 1.2, 2,
					Math.cos(angle) * 0.4, 0.05, Math.sin(angle) * 0.4, 0.15);
			}
		}
		MagicFx.ring(level, at.add(0.0, 0.1, 0.0), 2.5F, 0xFFE8C8);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.HOSTILE, 1.0F, 0.8F);
	}

	private static void send(ServerPlayer player, Shot shot) {
		if (ServerPlayNetworking.canSend(player, Shot.TYPE)) {
			ServerPlayNetworking.send(player, shot);
		}
	}
}
