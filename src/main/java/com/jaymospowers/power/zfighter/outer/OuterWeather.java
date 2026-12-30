package com.jaymospowers.power.zfighter.outer;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.pod.PodEntity;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * The weather of the {@link OuterWorld}s: each kind has its own ({@link #spells}). It goes by the clock alone ({@link #at}), so both players
 * and both sides have the same without a word said: time runs in {@link #SPAN}s, and some of them have a spell of weather in them that
 * comes on slowly and goes the same way. Home's rain never reaches there.
 * <p>
 * All of it is out in the open: a roof keeps it off, and so does a ship.
 */
public final class OuterWeather {
	// ---- tuning ----
	/** One spell at the most to a span this long (ticks), for this share of them; how long it lasts, and how long it takes to come on. */
	private static final int SPAN = 9000, LASTS = 5200, COMES = 700;
	private static final double CHANCE = 0.5;
	/** Dust and ash hurt a bare face this often (ticks) once they're at more than this strength. */
	private static final int SCOURS = 100;
	private static final float STRONG = 0.55F;
	/** With lightning about, one comes down near each player once in this many ticks, this long after the ground begins to hum, no nearer than this. */
	private static final int STRIKES = 170, WARNS = 60;
	private static final double NEAR = 5.0, FAR = 30.0;

	/** What it can do. */
	public enum Spell {
		CLEAR(0.0F, 0, 0.0F, 0.0F),
		/** You can't see for it, it shoves, and it scours a bare face. */
		DUST(20.0F, 0xC89A5C, 0.022F, 0.0F),
		/** As on Cinder: it slows you, then it hurts. Water, shade and cool food are the answer. */
		HEAT(150.0F, 0xF0C890, 0.0F, 0.0F),
		/** Snow sideways, and the cold with it. */
		BLIZZARD(18.0F, 0xE4EEF6, 0.026F, 1.0F),
		DOWNPOUR(60.0F, 0x7A8C94, 0.0F, 1.0F),
		WIND(0.0F, 0, 0.034F, 0.0F),
		MIST(22.0F, 0x9AAA98, 0.0F, 0.0F),
		/** Spores by the cloud: you go light on your feet in them. */
		SPORES(38.0F, 0xA88ACC, 0.0F, 0.0F),
		/** Ash, still hot: as dust, and as heat. */
		ASH(24.0F, 0x3A3032, 0.008F, 0.0F),
		LIGHTNING(110.0F, 0x5A5078, 0.012F, 0.8F),
		/** Petals on a small warm wind. It does you good. */
		PETALS(0.0F, 0, 0.006F, 0.0F);

		/** How far you see at the worst of it (blocks; 0: as far as ever), the colour of the air, how hard it shoves, and how much falls. */
		public final float sight;
		public final int rgb;
		public final float shove, falls;

		Spell(float sight, int rgb, float shove, float falls) {
			this.sight = sight;
			this.rgb = rgb;
			this.shove = shove;
			this.falls = falls;
		}

		String key() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/** What it's doing: what, how much of it (0 to 1), and which way the wind goes (radians). */
	public record Now(Spell spell, float strength, double way) {
	}

	private static final Now CLEAR = new Now(Spell.CLEAR, 0.0F, 0.0);

	private static Spell[] spells(OuterWorld world) {
		return switch (world.kind) {
			case ICE, GLASS -> new Spell[] {Spell.BLIZZARD};
			case DESERT, MESA -> new Spell[] {Spell.DUST, Spell.HEAT};
			case JUNGLE -> new Spell[] {Spell.DOWNPOUR, Spell.DOWNPOUR, Spell.MIST};
			case PRAIRIE -> new Spell[] {Spell.WIND, Spell.DOWNPOUR, Spell.LIGHTNING};
			case MARSH -> new Spell[] {Spell.MIST, Spell.DOWNPOUR};
			case FUNGAL -> new Spell[] {Spell.SPORES};
			case VOLCANIC -> new Spell[] {Spell.ASH, Spell.HEAT};
			case GIANT -> world.look == 1 ? new Spell[] {Spell.BLIZZARD, Spell.WIND} : new Spell[] {Spell.LIGHTNING, Spell.WIND};
			case SLIME -> new Spell[] {Spell.DOWNPOUR, Spell.MIST};
			case HONEY -> new Spell[] {Spell.HEAT, Spell.WIND};
			case BLOSSOM -> new Spell[] {Spell.PETALS, Spell.PETALS, Spell.DOWNPOUR};
			case SHARD -> new Spell[] {Spell.LIGHTNING};
			case CORAL -> new Spell[] {Spell.DOWNPOUR, Spell.WIND};
			case GROVE -> new Spell[] {Spell.MIST, Spell.DOWNPOUR};
			case LIVING -> new Spell[] {Spell.PETALS, Spell.MIST};
		};
	}

	/** Server → client: a spell somebody called up on one of them ({@link OuterCommand}), and from when. */
	public record Called(int world, int spell, long from) implements CustomPacketPayload {
		public static final Type<Called> TYPE = new Type<>(JaymosPowers.id("outer_weather_called"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Called> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeVarInt(p.world);
			buf.writeVarInt(p.spell);
			buf.writeLong(p.from);
		}, buf -> new Called(buf.readVarInt(), buf.readVarInt(), buf.readLong()));

		@Override
		public Type<Called> type() {
			return TYPE;
		}
	}

	private static volatile Called called;

	private static double roll(int world, long span, int salt) {
		long h = world * 0x9E3779B97F4A7C15L + span * 0xC2B2AE3D27D4EB4FL + salt * 0x165667B19E3779F9L;
		h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
		h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
		return ((h ^ h >>> 31) >>> 11) * 0x1.0p-53;
	}

	/** What it's doing on {@code world} at game time {@code time}; the same on both sides. */
	public static Now at(OuterWorld world, long time) {
		Called now = called;
		if (now != null && now.world == world.ordinal() && time >= now.from && time < now.from + LASTS) {
			return swelling(Spell.values()[Math.floorMod(now.spell, Spell.values().length)], time - now.from, roll(now.world, now.from, 4));
		}
		long span = Math.floorDiv(time, SPAN);
		int which = world.ordinal();
		if (roll(which, span, 1) >= CHANCE) {
			return CLEAR;
		}
		long in = Math.floorMod(time, SPAN) - (long) ((SPAN - LASTS) * roll(which, span, 2));
		Spell[] all = spells(world);
		return in < 0 || in >= LASTS ? CLEAR : swelling(all[(int) (all.length * roll(which, span, 3))], in, roll(which, span, 4));
	}

	private static Now swelling(Spell spell, long in, double way) {
		float up = Math.clamp(Math.min(in, LASTS - in) / (float) COMES, 0.0F, 1.0F);
		return spell == Spell.CLEAR ? CLEAR : new Now(spell, up * up * (3.0F - 2.0F * up), way * Math.PI * 2.0);
	}

	/** Whether {@code player} is out in it: on foot, with nothing over them. */
	public static boolean open(Player player) {
		return !(player.getVehicle() instanceof PodEntity) && player.level().canSeeSky(player.blockPosition().above());
	}

	/** What it's doing where {@code player} is, or clear on none of these worlds. */
	public static Now at(Player player) {
		OuterWorld world = OuterWorld.of(player);
		// (nothing of a giant's weather gets down into the dark)
		return world == null || world.kind == OuterKind.GIANT && player.getY() < OuterAir.THICK ? CLEAR : at(world, player.level().getGameTime());
	}

	/** Whether it's as hot on {@code player} as on Cinder. */
	public static boolean hot(ServerPlayer player) {
		Now now = at(player);
		return (now.spell == Spell.HEAT || now.spell == Spell.ASH) && now.strength > STRONG && open(player);
	}

	/** How cold it is on {@code player}, as a share of Glacia's chill: a little on any of the frozen ones, much in a blizzard. */
	public static double cold(ServerPlayer player) {
		OuterWorld world = OuterWorld.of(player);
		if (world == null || world.kind != OuterKind.ICE && world.kind != OuterKind.GLASS && !(world.kind == OuterKind.GIANT && world.look == 1)) {
			return 0.0;
		}
		Now now = at(player);
		return 0.6 + (now.spell == Spell.BLIZZARD && open(player) ? 1.1 * now.strength : 0.0);
	}

	// ---------------------------------------------------------------- the server's part

	private static final class Strike {
		final BlockPos at;
		int left = WARNS;

		Strike(BlockPos at) {
			this.at = at;
		}
	}

	private static final List<Strike> COMING = new ArrayList<>();
	/** What each player was last told of. */
	private static final Map<UUID, Spell> TOLD = new HashMap<>();

	private OuterWeather() {
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Called.TYPE, Called.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			ServerLevel level = Outer.level(server);
			if (level != null) {
				tick(level);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			COMING.clear();
			TOLD.clear();
			called = null;
		});
	}

	/** (Client) */
	public static void calledUp(Called now) {
		called = now;
	}

	static void call(ServerLevel level, OuterWorld world, Spell spell) {
		called = new Called(world.ordinal(), spell.ordinal(), level.getGameTime());
		for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
			if (ServerPlayNetworking.canSend(player, Called.TYPE)) {
				ServerPlayNetworking.send(player, called);
			}
		}
	}

	private static void tick(ServerLevel level) {
		long time = level.getGameTime();
		RandomSource random = level.getRandom();
		if (time % 20 == 0) {
			TOLD.keySet().removeIf(id -> !(level.getServer().getPlayerList().getPlayer(id) instanceof ServerPlayer p && p.level() == level));
		}
		for (ServerPlayer player : level.players()) {
			if (!player.isAlive() || player.isSpectator()) {
				continue;
			}
			Now now = at(player);
			if (time % 20 == 0) {
				Spell told = TOLD.put(player.getUUID(), now.spell);
				if (now.spell != Spell.CLEAR && told != now.spell) {
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.outer.weather." + now.spell.key()).withStyle(ChatFormatting.GRAY));
				}
			}
			if (now.strength > STRONG && open(player)) {
				upon(level, player, now, time);
			}
			if (now.spell == Spell.LIGHTNING && now.strength > STRONG && random.nextInt(STRIKES) == 0) {
				double turn = random.nextDouble() * Math.PI * 2.0, off = NEAR + (FAR - NEAR) * random.nextDouble();
				int x = (int) Math.floor(player.getX() + Math.cos(turn) * off), z = (int) Math.floor(player.getZ() + Math.sin(turn) * off);
				BlockPos at = new BlockPos(x, player.getBlockY(), z);
				if (level.isLoaded(at) && level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) > level.getMinY() + 40) {
					at = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
					COMING.add(new Strike(at));
					level.playSound(null, at, SoundEvents.BEACON_POWER_SELECT, SoundSource.WEATHER, 2.0F, 0.5F);
				}
			}
		}
		for (Iterator<Strike> it = COMING.iterator(); it.hasNext(); ) {
			Strike strike = it.next();
			if (!level.isLoaded(strike.at)) {
				it.remove();
			} else if (strike.left-- > 0) {
				if (strike.left % 5 == 0) {
					level.sendParticles(ParticleTypes.ELECTRIC_SPARK, strike.at.getX() + 0.5, strike.at.getY() + 0.4, strike.at.getZ() + 0.5, 6, 0.7, 0.4, 0.7, 0.05);
				}
			} else {
				it.remove();
				LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.TRIGGERED);
				if (bolt != null) {
					bolt.snapTo(Vec3.atBottomCenterOf(strike.at));
					level.addFreshEntity(bolt);
				}
			}
		}
	}

	private static void upon(ServerLevel level, ServerPlayer player, Now now, long time) {
		switch (now.spell) {
			case DUST, ASH -> {
				if (time % SCOURS == 0 && !player.isCreative() && player.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) {
					player.hurtServer(level, player.damageSources().cactus(), 1.0F);
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.outer.weather.scours").withStyle(ChatFormatting.GOLD));
				}
			}
			case SPORES -> {
				if (time % 40 == 0) {
					player.addEffect(new MobEffectInstance(MobEffects.JUMP_BOOST, 80, 1, true, false, true));
					player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 80, 0, true, false, true));
				}
			}
			case PETALS -> {
				if (time % 80 == 0) {
					player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 100, 0, true, false, true));
				}
			}
			case DOWNPOUR -> player.clearFire();
			default -> {
			}
		}
	}
}
