package com.jaymospowers.power.zfighter;

import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.core.fx.MagicFx;
import com.mojang.math.Transformation;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.Style;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The Eternal Dragon's rising, its wish and its going (Andy's Z Fighter beat sheet, W4 to W6), played round
 * {@link ZFighterWishes}' summoning:
 * <ul>
 * <li><b>It rises</b> (W4): the sky goes dark green for everyone near ({@link ZFighterScenes#SKY}), the seven orbs lift
 * out of your pack into a ring at your feet, and the dragon uncoils upward out of them while everyone near watches in a
 * long shot that tilts slowly up its length ({@link ZFighterScenes#RISE}; three steps break out of it, nothing locks you).
 * The towns near talk of it the next day.</li>
 * <li><b>The wish</b> (W5): it asks for your wish in its deep voice, its words hanging in the air under it, and the wish
 * menu opens; it says your choice back in its own words before it grants it. A selfish wish is remembered by the
 * Lookout's Keeper ({@link #nameSelfish}: he names it at his next blessing, and his blessings are cool for a week after);
 * a wish for others is told in the towns near.</li>
 * <li><b>They scatter</b> (W6): seven lights shoot out of the ring, one toward each new shrine, arc over the land and
 * come down where they fall, a pillar of light marking each that lands in sight.</li>
 * </ul>
 */
public final class ZFighterDragonRise {
	// ---- tuning ----
	/** The orbs lift into their ring over this many ticks; then the dragon takes this long to rise (and the camera to tilt). */
	public static final int RING_TICKS = 40, RISE_TICKS = 150;
	/** It asks for the wish this long after it has risen; says your wish back this long before granting it. */
	public static final int ASK_AFTER = 10, SAY_TICKS = 60;
	/** The ring of orbs: its radius and height; the dragon's height. */
	static final double RING_RADIUS = 2.4, RING_UP = 1.4, DRAGON_HEIGHT = 28.0;
	/** Who sees the sky go green, and who is given the long shot. */
	static final double SKY_SEEN = 192.0, RISE_SEEN = 96.0;
	/** The towns this near talk of it (blocks), from the next day. */
	static final double TOWNS_NEAR = 640.0;
	/** A line of its voice hangs this long (ticks), this high over where it rose, this big. */
	static final int VOICE_TICKS = 110;
	static final double VOICE_UP = 9.0;
	static final float VOICE_SCALE = 2.6F;
	static final int VOICE_COLOR = 0x8CF0A0;
	/** The lights that scatter: their speed (blocks a tick), how high they arc at most, and the pillar where one lands. */
	static final double LIGHT_SPEED = 5.0, LIGHT_ARC = 90.0;
	static final int PILLAR_TICKS = 160, PILLAR_HEIGHT = 40;
	/** A light farther than this (blocks) comes down past the horizon, out of sight; a nearer one lands where its shrine is. */
	static final double LIGHT_SEEN = 480.0;
	static final int ORB_COLOR = 0xFFA030, LIGHT_COLOR = 0xFFD070;
	/** The Keeper's cool spell after naming a selfish wish (ticks: a week). */
	static final long COOL = 7L * 24000L;

	/** Wishes the Keeper calls selfish, and wishes for others that the towns tell of. */
	static final java.util.Set<String> SELFISH = java.util.Set.of("power", "riches", "armor_set", "fighter_weapon", "pod", "materials");
	static final java.util.Set<String> FOR_OTHERS = java.util.Set.of("revive", "revive_friends", "call_back", "blessing");

	// ---- per player notes (ZFighterMemory) ----
	static final String SELFISH_WISH = "selfishWish", COOL_UNTIL = "keeperCoolUntil";

	/** A light flying to its shrine: from, the shrine, when it set off; and the pillar once it's down. */
	private static final class Light {
		final ServerLevel level;
		final Vec3 from, to;
		final long start;
		long landed = -1L;
		/** The ground under where it landed (read once, and only if that ground is loaded). */
		double groundY;

		Light(ServerLevel level, Vec3 from, Vec3 to, long start) {
			this.level = level;
			this.from = from;
			this.to = to;
			this.start = start;
		}
	}

	private static final List<Light> LIGHTS = new ArrayList<>();
	/** The words hanging in the air, and when each goes. */
	private static final Map<Display.TextDisplay, Long> VOICES = new HashMap<>();

	private ZFighterDragonRise() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterDragonRise::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			LIGHTS.clear();
			for (Display.TextDisplay d : VOICES.keySet()) {
				d.discard();
			}
			VOICES.clear();
		});
	}

	// ---------------------------------------------------------------- W4: it rises

	/** (From the summoning) The sky goes green, the long shot begins once the ring is up, and the towns will talk. */
	static void begin(ServerPlayer player, ServerLevel level, Vec3 at, int waits) {
		for (ServerPlayer near : level.players()) {
			if (near.position().distanceToSqr(at) < SKY_SEEN * SKY_SEEN) {
				ZFighterScenes.sky(near, waits);
			}
		}
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 2.0F, 0.5F);
		ZFighterSagaBeats.later(RING_TICKS, () -> {
			for (ServerPlayer near : level.players()) {
				if (near.position().distanceToSqr(at) < RISE_SEEN * RISE_SEEN) {
					ZFighterScenes.rise(near, at, (float)DRAGON_HEIGHT);
				}
			}
			level.playSound(null, at.x, at.y, at.z, SoundEvents.ENDER_DRAGON_GROWL, SoundSource.PLAYERS, 4.0F, 0.6F);
		});
		ZFighterMemory.note(player, ZFighterOrbHunt.HUNTER, "1");
		int v = level.getRandom().nextInt(3);
		gossip(level.getServer(), at, List.of(Component.translatable("orbhunt.jaymospowers.gossip.seen." + v + ".a"),
			Component.translatable("orbhunt.jaymospowers.gossip.seen." + v + ".b")));
	}

	/** How far the dragon has risen at {@code age} ticks since the summoning (0 to 1). */
	static float risen(long age) {
		return Mth.clamp((age - RING_TICKS) / (float)RISE_TICKS, 0.0F, 1.0F);
	}

	/** Whether it has risen and asked ({@code age} ticks in). */
	static boolean asked(long age) {
		return age >= RING_TICKS + RISE_TICKS + ASK_AFTER;
	}

	/** Where orb {@code i} of the ring is at {@code age} ticks: lifting out of the pack, then turning slowly round at your feet. */
	static Vec3 ringOrb(Vec3 at, Vec3 summoner, int i, long age) {
		double lift = Mth.clamp(age / (double)RING_TICKS, 0.0, 1.0);
		lift = lift * lift * (3.0 - 2.0 * lift);
		double angle = Math.PI * 2.0 * i / ZFighterSites.ORBS + age * 0.02;
		Vec3 inRing = at.add(Math.cos(angle) * RING_RADIUS, RING_UP, Math.sin(angle) * RING_RADIUS);
		return summoner.add(0.0, 1.0, 0.0).lerp(inRing, lift);
	}

	/** The ring drawn: each orb a small warm sphere. */
	static void drawRing(ServerLevel level, Vec3 at, Vec3 summoner, long age) {
		for (int i = 0; i < ZFighterSites.ORBS; i++) {
			Vec3 p = ringOrb(at, summoner, i, age);
			MagicFx.orb(level, p, 0.22F, ORB_COLOR, 3);
			if (age % 4 == 0) {
				level.sendParticles(MagicFx.mote(ORB_COLOR, 0.5F), true, false, p.x, p.y, p.z, 1, 0.05, 0.05, 0.05, 0.0);
			}
		}
	}

	// ---------------------------------------------------------------- W5: the wish

	/** It asks: its deep voice, and its words hanging under it. */
	static void ask(ServerLevel level, Vec3 at) {
		voice(level, at, Component.translatable("orbhunt.jaymospowers.dragon.ask"));
	}

	/** It says {@code wish} back in its own words. */
	static void sayBack(ServerLevel level, Vec3 at, String wish) {
		voice(level, at, Component.translatable("orbhunt.jaymospowers.dragon.grant." + wish));
	}

	/** It can't grant that: it says so, and waits for another. */
	static void cannot(ServerLevel level, Vec3 at) {
		voice(level, at, Component.translatable("orbhunt.jaymospowers.dragon.cannot"));
	}

	private static void voice(ServerLevel level, Vec3 at, Component words) {
		level.playSound(null, at.x, at.y + 10.0, at.z, SoundEvents.ENDER_DRAGON_GROWL, SoundSource.PLAYERS, 3.0F, 0.4F);
		level.playSound(null, at.x, at.y + 10.0, at.z, SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 3.0F, 0.5F);
		for (Iterator<Map.Entry<Display.TextDisplay, Long>> it = VOICES.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Display.TextDisplay, Long> e = it.next();
			if (e.getKey().level() == level && e.getKey().position().distanceToSqr(at) < 64.0 * 64.0) {
				e.getKey().discard();
				it.remove();
			}
		}
		Display.TextDisplay d = EntityTypes.TEXT_DISPLAY.create(level, EntitySpawnReason.TRIGGERED);
		if (d == null) {
			return;
		}
		CompoundTag tag = new CompoundTag();
		Component text = words.copy().withStyle(Style.EMPTY.withColor(VOICE_COLOR).withBold(true));
		ComponentSerialization.CODEC.encodeStart(level.registryAccess().createSerializationContext(NbtOps.INSTANCE), text).result()
			.ifPresent(encoded -> tag.put("text", encoded));
		tag.putString("billboard", "center");
		tag.putInt("background", 0);
		tag.putBoolean("shadow", true);
		tag.putInt("line_width", 160);
		d.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
		d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(VOICE_SCALE), null));
		d.snapTo(at.x, at.y + VOICE_UP, at.z, 0.0F, 0.0F);
		if (level.addFreshEntity(d)) {
			VOICES.put(d, level.getGameTime() + VOICE_TICKS);
		}
	}

	/** (From the granting) What the wish leaves behind: the Hermit's memory of it, the Keeper's of a selfish one, the towns' of one for others. */
	static void granted(ServerPlayer player, String wish, Vec3 at) {
		long now = player.level().getGameTime();
		ZFighterMemory.note(player, ZFighterOrbHunt.WISHED, wish + "@" + now);
		if (SELFISH.contains(wish)) {
			ZFighterMemory.note(player, SELFISH_WISH, wish);
		}
		if (FOR_OTHERS.contains(wish)) {
			String name = player.getDisplayName().getString();
			gossip(player.level().getServer(), BlockPos.containing(at), List.of(Component.translatable("orbhunt.jaymospowers.gossip.wish." + wish + ".a", name),
				Component.translatable("orbhunt.jaymospowers.gossip.wish." + wish + ".b", name)));
		}
	}

	private static void gossip(MinecraftServer server, Vec3 at, List<Component> lines) {
		gossip(server, BlockPos.containing(at), lines);
	}

	private static void gossip(MinecraftServer server, BlockPos at, List<Component> lines) {
		KingdomsCompat.call("OrbHunt", "gossipNear", new Class<?>[] {MinecraftServer.class, BlockPos.class, double.class, List.class, int.class}, 0,
			server, at, TOWNS_NEAR, lines, 1);
	}

	/**
	 * (From {@link ZFighterBlessing#scene}) The selfish wish {@code player} made that the Keeper hasn't named yet, or null; asking
	 * marks it named, and his blessings go cool for a week from now.
	 */
	static @Nullable String nameSelfish(ServerPlayer player) {
		String wish = ZFighterMemory.note(player, SELFISH_WISH);
		if (wish.isEmpty()) {
			return null;
		}
		ZFighterMemory.note(player, SELFISH_WISH, "");
		ZFighterMemory.note(player, COOL_UNTIL, Long.toString(player.level().getGameTime() + COOL));
		return wish;
	}

	/** Whether the Keeper's blessings are still cool with {@code player} (a week after he named a selfish wish). */
	static boolean cool(ServerPlayer player) {
		try {
			String until = ZFighterMemory.note(player, COOL_UNTIL);
			return !until.isEmpty() && player.level().getGameTime() < Long.parseLong(until);
		} catch (NumberFormatException e) {
			return false;
		}
	}

	// ---------------------------------------------------------------- W6: they scatter

	/** (From the dragon's going) The sky comes back, and the seven lights fly from the ring to the seven new shrines. */
	static void scatter(ServerLevel level, Vec3 at, Vec3 summoner, long age, List<BlockPos> shrines) {
		for (ServerPlayer near : level.players()) {
			if (near.position().distanceToSqr(at) < SKY_SEEN * SKY_SEEN) {
				ZFighterScenes.sky(near, 0);
			}
		}
		long now = level.getGameTime();
		for (int i = 0; i < shrines.size(); i++) {
			BlockPos spot = shrines.get(i);
			LIGHTS.add(new Light(level, ringOrb(at, summoner, i, age), new Vec3(spot.getX() + 0.5, at.y, spot.getZ() + 0.5), now + i * 3L));
		}
		level.playSound(null, at.x, at.y, at.z, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 3.0F, 0.6F);
	}

	private static void tick(MinecraftServer server) {
		for (Iterator<Map.Entry<Display.TextDisplay, Long>> it = VOICES.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Display.TextDisplay, Long> e = it.next();
			if (e.getKey().isRemoved() || e.getKey().level().getGameTime() >= e.getValue()) {
				e.getKey().discard();
				it.remove();
			}
		}
		for (Iterator<Light> it = LIGHTS.iterator(); it.hasNext();) {
			Light light = it.next();
			long now = light.level.getGameTime();
			if (now < light.start) {
				continue;
			}
			if (light.landed >= 0L) {
				pillar(light, now);
				if (now - light.landed > PILLAR_TICKS) {
					it.remove();
				}
				continue;
			}
			double total = light.from.subtract(light.to).horizontalDistance();
			double span = Math.min(total, LIGHT_SEEN);
			double s = LIGHT_SPEED * (now - light.start);
			if (s >= span) {
				if (total > LIGHT_SEEN) {
					// it came down past the horizon, the way it went: no one sees where
					it.remove();
				} else {
					light.landed = now;
					int cx = net.minecraft.util.Mth.floor(light.to.x) >> 4, cz = net.minecraft.util.Mth.floor(light.to.z) >> 4;
					light.groundY = Loaded.made(light.level, cx << 4, cz << 4)
						? light.level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(light.to)).getY() : light.from.y - 2.0;
					light.level.playSound(null, light.to.x, light.from.y, light.to.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 3.0F, 0.6F);
				}
				continue;
			}
			double k = total < 1.0E-3 ? 1.0 : s / total;
			Vec3 flat = light.from.lerp(light.to, k);
			double arc = Math.min(LIGHT_ARC, span * 0.3);
			Vec3 p = new Vec3(flat.x, light.from.y + Math.sin(Math.PI * s / span) * arc, flat.z);
			light.level.sendParticles(MagicFx.wisp(LIGHT_COLOR, 4.0F), true, true, p.x, p.y, p.z, 4, 0.2, 0.2, 0.2, 0.0);
			light.level.sendParticles(MagicFx.mote(ORB_COLOR, 1.0F), true, true, p.x, p.y, p.z, 3, 0.4, 0.4, 0.4, 0.0);
		}
	}

	/** Where a light came down: a pillar of it standing from the ground a while, seen from far off. */
	private static void pillar(Light light, long now) {
		if ((now - light.landed) % 4 != 0) {
			return;
		}
		double fade = 1.0 - (now - light.landed) / (double)PILLAR_TICKS;
		int height = (int)Math.max(4, PILLAR_HEIGHT * fade);
		for (int y = 0; y < height; y += 2) {
			light.level.sendParticles(MagicFx.wisp(LIGHT_COLOR, 3.0F), true, true, light.to.x, light.groundY + y, light.to.z, 1, 0.1, 0.4, 0.1, 0.0);
		}
	}
}
