package com.jaymoskingdoms.fight.blasts;

import com.jaymoskingdoms.Soundscape.Layer;
import com.jaymoskingdoms.Soundscape;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.PointedDripstoneBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What falling blocks sound like (Andy, 2026-11-29: "when blocks fall, either from a burning tree or collapsing block
 * after an explosion, they play the same sound looped, it should be a larger variety per material that changes in pitch
 * and volume based on distance traveled and speed").
 * <p>
 * Every falling block that lands ({@code FallingBlockLandMixin}: a building coming down ({@link Collapse}), loose logs
 * ({@link LooseWood}), sand, gravel, a quake's rubble, anyone's) strikes with its material's sound: wood, stone, metal,
 * glass, loose earth or something soft. Each is a stack of {@link Layer}s: the block's own break sound with others of its
 * kind (so spruce, brick and deepslate each sound their own), a crack, a heavy thud for a long hard fall, and the rubble
 * settling after it. How hard it struck, from its speed, sets the volume and lowers the pitch: a block dropped one
 * block clatters, quiet and high, and one from a tower's top booms. A long fall brings in the thud.
 * <p>
 * Blocks landing together in one {@link #CELL}-block cube in one tick strike as one, louder and lower the more there
 * are, so a falling house is a roar, not hundreds of the same click (and no more than {@link #GROUPS_PER_TICK} strikes
 * play a tick). What comes down burning crackles and hisses as it lands. The moment a building gives way
 * ({@link #givingWay}) and a falling tree's crash ({@link #crash}) use the same sounds. Anvils and pointed dripstone keep
 * vanilla's own landing sounds. Only vanilla sound events are used; tuning is here.
 */
public final class FallSounds {
	/** Speed (blocks a tick) of a full-force strike: a block that's fallen some twenty blocks. */
	static final float FULL_SPEED = 1.4F;
	/** The softest strike counts as at least this hard (a block slipping off a ledge is still heard). */
	static final float SOFTEST = 0.08F;
	/** A fall this many blocks long or longer brings the heavy thud in fully. */
	static final float FAR_FALL = 16.0F;
	/** The more blocks strike together, the louder (by this times the log of how many), up to this much. */
	static final float MASS_GAIN = 0.35F, MASS_MOST = 2.4F;
	/** And the lower (by this times the log of how many). */
	static final float MASS_LOWER = 0.07F;
	/** The size (blocks) of the cubes blocks landing in one tick are grouped by. */
	static final int CELL = 4;
	/** The most strikes played a tick across every world (the loudest go first; the rest are lost in the din). */
	static final int GROUPS_PER_TICK = 10;
	/** Landings waiting for the tick's end, at most (a collapse past this many in one tick is heard well enough already). */
	static final int WAITING_MOST = 2048;

	/** What a falling block is made of, for its sound. */
	enum Kind {
		WOOD(1.0F, 1.0F), STONE(1.1F, 0.95F), METAL(0.9F, 1.0F), GLASS(0.9F, 1.1F), LOOSE(0.85F, 1.0F), SOFT(0.6F, 1.05F);

		/** How loud and how high this material strikes, against the others. */
		final float loud, pitch;

		Kind(float loud, float pitch) {
			this.loud = loud;
			this.pitch = pitch;
		}
	}

	/** A material's sounds: the strike's body, a crack, a heavy thud (null for none), and rubble settling. */
	private record Sounds(SoundEvent[] body, SoundEvent[] crack, SoundEvent @Nullable [] heavy, SoundEvent[] settle) {
	}

	private static final Map<Kind, Sounds> SOUNDS = Map.of(
		Kind.WOOD, new Sounds(
			pool(SoundEvents.WOOD_BREAK, SoundEvents.WOOD_HIT, SoundEvents.WOOD_FALL),
			pool(SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, SoundEvents.LADDER_BREAK, SoundEvents.BAMBOO_WOOD_BREAK, SoundEvents.CHERRY_WOOD_BREAK,
				SoundEvents.NETHER_WOOD_BREAK),
			pool(SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundEvents.BARREL_CLOSE, SoundEvents.CHEST_CLOSE),
			pool(SoundEvents.WOOD_STEP, SoundEvents.LADDER_STEP, SoundEvents.WOOD_FALL)),
		Kind.STONE, new Sounds(
			pool(SoundEvents.STONE_BREAK, SoundEvents.DEEPSLATE_BREAK, SoundEvents.TUFF_BREAK),
			pool(SoundEvents.STONE_HIT, SoundEvents.BASALT_BREAK, SoundEvents.CALCITE_BREAK, SoundEvents.DEEPSLATE_BRICKS_BREAK,
				SoundEvents.NETHER_BRICKS_BREAK, SoundEvents.POLISHED_DEEPSLATE_BREAK),
			pool(SoundEvents.GENERIC_EXPLODE.value(), SoundEvents.POINTED_DRIPSTONE_LAND, SoundEvents.HEAVY_CORE_BREAK),
			pool(SoundEvents.GRAVEL_FALL, SoundEvents.GRAVEL_BREAK, SoundEvents.STONE_FALL)),
		Kind.METAL, new Sounds(
			pool(SoundEvents.METAL_BREAK, SoundEvents.COPPER_BREAK, SoundEvents.CHAIN_BREAK),
			pool(SoundEvents.IRON_TRAPDOOR_CLOSE, SoundEvents.METAL_FALL),
			pool(SoundEvents.ANVIL_LAND),
			pool(SoundEvents.CHAIN_BREAK, SoundEvents.METAL_FALL)),
		Kind.GLASS, new Sounds(
			pool(SoundEvents.GLASS_BREAK),
			pool(SoundEvents.AMETHYST_CLUSTER_BREAK, SoundEvents.DECORATED_POT_SHATTER),
			pool(SoundEvents.GLASS_BREAK),
			pool(SoundEvents.AMETHYST_CLUSTER_BREAK)),
		Kind.LOOSE, new Sounds(
			pool(SoundEvents.SAND_BREAK, SoundEvents.GRAVEL_BREAK, SoundEvents.ROOTED_DIRT_BREAK, SoundEvents.PACKED_MUD_BREAK),
			pool(SoundEvents.SAND_FALL, SoundEvents.GRAVEL_FALL),
			pool(SoundEvents.ROOTED_DIRT_BREAK, SoundEvents.MUD_BRICKS_BREAK),
			pool(SoundEvents.SAND_FALL, SoundEvents.GRAVEL_FALL)),
		Kind.SOFT, new Sounds(
			pool(SoundEvents.WOOL_FALL, SoundEvents.AZALEA_LEAVES_BREAK, SoundEvents.GRASS_BREAK),
			pool(SoundEvents.AZALEA_LEAVES_FALL, SoundEvents.WOOL_BREAK),
			null,
			pool(SoundEvents.AZALEA_LEAVES_FALL)));

	/** What comes down burning: the crackle, and embers hissing out. */
	static final Layer EMBERS = Layer.of(0.35F, 0.6F, 0.8F, 1.2F, SoundEvents.FIRE_AMBIENT, SoundEvents.FIRE_EXTINGUISH).chance(0.6F);

	/** Landings this tick, per world, grouped by cell and material. */
	private static final Map<ServerLevel, Map<Long, Group>> WAITING = new IdentityHashMap<>();
	private static int waiting;

	/** Blocks landing together: how many, where (summed), how hard and far the hardest came, and one of them. */
	private static final class Group {
		final Kind kind;
		final BlockState sample;
		int count;
		double x, y, z;
		double speed, fell;
		boolean burning;

		Group(Kind kind, BlockState sample) {
			this.kind = kind;
			this.sample = sample;
		}

		Vec3 middle() {
			return new Vec3(this.x / this.count, this.y / this.count, this.z / this.count);
		}

		/** Which strikes are heard first when there are too many: the most blocks, hardest. */
		double weight() {
			return this.count * (0.2 + Math.min(1.0, this.speed / FULL_SPEED));
		}
	}

	private FallSounds() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(FallSounds::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			WAITING.clear();
			waiting = 0;
		});
	}

	private static SoundEvent[] pool(SoundEvent... sounds) {
		return sounds;
	}

	/** What {@code state} is made of, for its sound; null for blocks that make their own landing sound. */
	static @Nullable Kind kind(BlockState state) {
		if (state.is(BlockTags.ANVIL) || state.getBlock() instanceof PointedDripstoneBlock) {
			return null;
		}
		SoundType t = state.getSoundType();
		if (t == SoundType.GLASS || t == SoundType.AMETHYST || t == SoundType.AMETHYST_CLUSTER || state.is(BlockTags.IMPERMEABLE)) {
			return Kind.GLASS;
		}
		if (t == SoundType.METAL || t == SoundType.IRON || t == SoundType.ANVIL || t == SoundType.CHAIN || t == SoundType.LANTERN
			|| t == SoundType.COPPER || t == SoundType.COPPER_BULB || t == SoundType.COPPER_GRATE || t == SoundType.NETHERITE_BLOCK
			|| t == SoundType.HEAVY_CORE) {
			return Kind.METAL;
		}
		if (state.is(BlockTags.LEAVES) || state.is(BlockTags.WOOL) || t == SoundType.WOOL || t == SoundType.GRASS || t == SoundType.SNOW
			|| t == SoundType.POWDER_SNOW || t == SoundType.MOSS || t == SoundType.SPONGE || t == SoundType.WET_SPONGE
			|| t == SoundType.SLIME_BLOCK || t == SoundType.HONEY_BLOCK || t == SoundType.AZALEA_LEAVES || t == SoundType.CHERRY_LEAVES) {
			return Kind.SOFT;
		}
		if (state.is(BlockTags.MINEABLE_WITH_SHOVEL) || t == SoundType.SAND || t == SoundType.GRAVEL || t == SoundType.SUSPICIOUS_SAND
			|| t == SoundType.SUSPICIOUS_GRAVEL || t == SoundType.SOUL_SAND || t == SoundType.SOUL_SOIL || t == SoundType.ROOTED_DIRT
			|| t == SoundType.MUD) {
			return Kind.LOOSE;
		}
		if (state.is(BlockTags.LOGS) || state.is(BlockTags.PLANKS) || state.is(BlockTags.MINEABLE_WITH_AXE) || t == SoundType.WOOD
			|| t == SoundType.NETHER_WOOD || t == SoundType.BAMBOO_WOOD || t == SoundType.CHERRY_WOOD || t == SoundType.LADDER
			|| t == SoundType.SCAFFOLDING) {
			return Kind.WOOD;
		}
		if (state.is(BlockTags.MINEABLE_WITH_HOE)) {
			// (hay, sponge, sculk, moss and the like)
			return Kind.SOFT;
		}
		return Kind.STONE;
	}

	/**
	 * (from the falling block's landing) {@code state} has come down at {@code at} at {@code speed} blocks a tick, having
	 * fallen {@code fell} blocks: it strikes at the tick's end, with whatever else landed beside it.
	 */
	public static void landed(ServerLevel level, Vec3 at, BlockState state, double speed, double fell, boolean burning) {
		Kind kind = kind(state);
		if (kind == null || waiting >= WAITING_MOST) {
			return;
		}
		long cx = Math.floorDiv(Mth.floor(at.x), CELL), cy = Math.floorDiv(Mth.floor(at.y), CELL), cz = Math.floorDiv(Mth.floor(at.z), CELL);
		long cell = cx & 0xFFFFFL | (cz & 0xFFFFFL) << 20 | (cy & 0xFFFL) << 40 | (long)kind.ordinal() << 52;
		Group g = WAITING.computeIfAbsent(level, l -> new HashMap<>()).computeIfAbsent(cell, c -> new Group(kind, state));
		g.count++;
		g.x += at.x;
		g.y += at.y;
		g.z += at.z;
		g.speed = Math.max(g.speed, speed);
		g.fell = Math.max(g.fell, fell);
		g.burning |= burning;
		waiting++;
	}

	private static void tick(MinecraftServer server) {
		if (WAITING.isEmpty()) {
			return;
		}
		record Strike(ServerLevel level, Group group) {
		}
		List<Strike> all = new ArrayList<>();
		WAITING.forEach((level, groups) -> groups.values().forEach(g -> all.add(new Strike(level, g))));
		WAITING.clear();
		waiting = 0;
		all.sort((a, b) -> Double.compare(b.group().weight(), a.group().weight()));
		for (int i = 0; i < all.size() && i < GROUPS_PER_TICK; i++) {
			Group g = all.get(i).group();
			strike(all.get(i).level(), g.middle(), g.kind, g.sample, g.count, g.speed, g.fell, g.burning);
			// a building coming down is heard far off, a block of sand isn't (FarHeard)
			if (g.count >= FarHeard.FEWEST) {
				FarHeard.thud(all.get(i).level(), g.middle(), g.count);
			}
		}
	}

	/** How hard a strike at {@code speed} blocks a tick is, from {@link #SOFTEST} to 1. */
	static float hardness(double speed) {
		return Mth.clamp((float)speed / FULL_SPEED, SOFTEST, 1.0F);
	}

	/** How much louder {@code count} blocks together are than one. */
	static float mass(int count) {
		return Math.min(MASS_MOST, 1.0F + MASS_GAIN * (float)Math.log(Math.max(1, count)));
	}

	/**
	 * {@code count} blocks of {@code sample}'s material strike at {@code at}: louder and lower the harder ({@code speed})
	 * and the more of them, the heavy thud likelier the further they fell ({@code fell}).
	 */
	static void strike(ServerLevel level, Vec3 at, Kind kind, BlockState sample, int count, double speed, double fell, boolean burning) {
		Sounds s = SOUNDS.get(kind);
		float hard = hardness(speed);
		float far = Mth.clamp((float)fell / FAR_FALL, 0.0F, 1.0F);
		float mass = mass(count);
		float volume = kind.loud * (0.3F + 0.8F * hard) * mass;
		float pitch = Mth.clamp(kind.pitch * (1.18F - 0.32F * hard - MASS_LOWER * (float)Math.log(Math.max(1, count))), 0.5F, 1.6F);
		SoundType own = sample.getSoundType();
		List<Layer> layers = new ArrayList<>(5);
		layers.add(layer(volume * 0.85F, volume * 1.05F, pitch * 0.92F, pitch * 1.08F, with(own.getBreakSound(), s.body())));
		layers.add(layer(volume * 0.5F, volume * 0.7F, pitch * 0.95F, pitch * 1.15F, with(own.getHitSound(), s.crack())).chance(0.25F + 0.55F * hard));
		if (s.heavy() != null && (far > 0.3F || count >= 4)) {
			layers.add(layer(volume * 0.55F, volume * 0.8F, pitch * 0.7F, pitch * 0.85F, s.heavy()).chance(Math.max(far, Math.min(1.0F, count / 24.0F)) * hard));
		}
		layers.add(layer(volume * 0.25F, volume * 0.4F, pitch * 1.15F, pitch * 1.35F, with(own.getFallSound(), s.settle())).chance(Math.min(0.9F, 0.2F + 0.12F * count)));
		if (burning) {
			layers.add(EMBERS.louder(mass));
		}
		Soundscape.play(level, at, SoundSource.BLOCKS, layers.toArray(Layer[]::new));
	}

	/**
	 * A building gives way ({@link Collapse}): {@code count} blocks, mostly like {@code sample}, lose their hold at once.
	 * Its material groans, cracks and starts to slide, low and slow, louder the more is coming down; by fire, it crackles.
	 */
	public static void givingWay(ServerLevel level, Vec3 at, BlockState sample, int count, boolean fire) {
		Kind kind = kind(sample);
		if (kind == null) {
			kind = Kind.METAL;
		}
		Sounds s = SOUNDS.get(kind);
		float mass = mass(count);
		float volume = kind.loud * 0.7F * mass;
		float pitch = kind.pitch * Mth.clamp(0.75F - MASS_LOWER * (float)Math.log(Math.max(1, count)), 0.45F, 0.8F);
		List<Layer> layers = new ArrayList<>(4);
		layers.add(layer(volume * 0.8F, volume * 1.0F, pitch * 0.85F, pitch * 1.1F, with(sample.getSoundType().getBreakSound(), s.crack())));
		if (s.heavy() != null) {
			layers.add(layer(volume * 0.5F, volume * 0.75F, pitch * 0.8F, pitch * 0.95F, s.heavy()).chance(Math.min(1.0F, count / 16.0F)));
		}
		layers.add(layer(volume * 0.3F, volume * 0.5F, pitch * 1.2F, pitch * 1.5F, s.settle()).chance(0.7F));
		if (fire) {
			layers.add(EMBERS);
		}
		Soundscape.play(level, at, SoundSource.BLOCKS, layers.toArray(Layer[]::new));
		FarHeard.crack(level, at, count);
	}

	/**
	 * A falling tree's {@code logs} of {@code wood} crash down at {@code at}, their tips moving {@code speed} blocks a tick,
	 * {@code leafy} if its crown came with it.
	 */
	public static void crash(ServerLevel level, Vec3 at, BlockState wood, int logs, double speed, boolean leafy, boolean burning) {
		Kind kind = kind(wood);
		strike(level, at, kind == null ? Kind.WOOD : kind, wood, Math.max(1, logs), speed, FAR_FALL * hardness(speed), burning);
		FarHeard.thud(level, at, Math.max(1, logs));
		if (leafy) {
			float hard = hardness(speed);
			Soundscape.play(level, at, SoundSource.BLOCKS, Layer.of(0.5F + 0.6F * hard, 0.8F + 0.7F * hard, 0.7F, 0.95F,
				SoundEvents.AZALEA_LEAVES_BREAK, SoundEvents.AZALEA_LEAVES_FALL, SoundEvents.GRASS_BREAK));
		}
	}

	private static Layer layer(float volumeMin, float volumeMax, float pitchMin, float pitchMax, SoundEvent[] pool) {
		return new Layer(pool, volumeMin, volumeMax, pitchMin, pitchMax, 1.0F);
	}

	/** {@code pool} with the block's own {@code sound} in it too (twice, so it comes up more often than any one of the rest). */
	private static SoundEvent[] with(SoundEvent sound, SoundEvent[] pool) {
		SoundEvent[] out = new SoundEvent[pool.length + 2];
		out[0] = sound;
		out[1] = sound;
		System.arraycopy(pool, 0, out, 2, pool.length);
		return out;
	}
}
