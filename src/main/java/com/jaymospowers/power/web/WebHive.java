package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.aether.world.SkySpringFeature;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.mixin.MobGoalsAccessor;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.gossip.GossipType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The symbiote meteor and its hive (Black Panther port, row B4). Once the world has reached Dread (nothing comes out of the
 * sky before it: {@link SkySpringFeature#dread()}), one in {@link #ONE_IN} of the stars that fall ({@code FallingStars})
 * is a seed of the symbiotes' world instead: in the crater's heart a {@link #HEART} with a spire of {@link #STONE living
 * stone} over it.
 * <ul>
 * <li><b>The spread.</b> The living stone creeps over the natural ground round it (one block next to one it already
 * holds, every {@link #SPREAD_EVERY} ticks), out to a reach that grows with how much it holds ({@link #MASS_PER_RADIUS}).
 * <li><b>Crawlers and brutes.</b> Taken spiders, and now and then a swollen zombie, come up out of the stone (the
 * symbiote's own {@link WebInhabit} look and strength). Near the heart they never waste; wander off and they do.
 * <li><b>Taking.</b> Folk and herds they beat down to {@link #TAKE_BELOW} of their health aren't killed: they're wound
 * into a {@link #COCOON} by the spire and kept alive (laid by as hosts: the symbiote never feeds on the living). Each one
 * strengthens the hive ({@link #FED_VILLAGER}, {@link #FED_ANIMAL}): more spreading tries, more crawlers. The feedback
 * loop: the more it takes, the faster it grows and the more it can take. A hive that catches nothing for a day loses a
 * little of that strength.
 * <li><b>Purifying.</b> Only what made the anti works on the heart: the white strain's pale wash
 * ({@link WebSymbioteCleanse}) or thrown purifying salts within reach of the heart ({@link #purify}). A cocoon cut open by
 * hand lets its captive go too, but the hive can take them again.
 * <li><b>Stewardship.</b> A cleansed heart lets everyone go (villagers remember who freed them), its crawlers are let go
 * as plain beasts, and its stone dies back into earth that comes back better: grass with flowers and tall grass on it
 * ({@link #BLOOM_ONE_IN}). What was in the heart is left as a pale (white) symbiote, free to bond.
 * </ul>
 */
public final class WebHive {
	// ---- tuning ----
	/** One in this many of the stars that fall after Dread is a hive. */
	public static final int ONE_IN = 4;
	/** The spire over the heart: its height, and how tall its wide (3x3) foot is (blocks). */
	static final int SPIRE_HEIGHT = 7, SPIRE_FOOT = 3;
	/** Its reach: starts at this, grows a block per this many blocks it holds, never past the most (blocks). */
	static final int BASE_RADIUS = 4, MASS_PER_RADIUS = 12, MAX_RADIUS = 28;
	/** It spreads this often (ticks): one try, plus one per this much strength (what it holds), up to the most. */
	static final int SPREAD_EVERY = 60, FED_PER_TRY = 3, MAX_TRIES = 8;
	/** A hive grows, breeds and takes only with a player this near (blocks). */
	static final double PLAYERS_NEAR = 96.0;
	/** Its crawlers and brutes: checked this often (ticks); this many at least, one more per this much strength, never more than the most. */
	static final int SPAWN_EVERY = 400, BASE_MOBS = 2, FED_PER_MOB = 4, MAX_MOBS = 8;
	/** One in this many is a brute, once the hive holds this many blocks; a brute is this much bigger (scale) and this much tougher (health). */
	static final int BRUTE_ONE_IN = 4, BRUTE_MASS = 40;
	static final double BRUTE_SCALE = 0.6, BRUTE_HEALTH = 30.0;
	/** Its crawlers and brutes don't waste within this of the heart (blocks). */
	static final double LEASH = 40.0;
	/** Prey beaten below this share of its health is taken, not killed; the strength each adds; the most cocoons one hive keeps. */
	static final float TAKE_BELOW = 0.5F;
	static final int FED_VILLAGER = 3, FED_ANIMAL = 1, MAX_CAPTIVES = 12;
	/** A day with no catch and its strength falls by one (ticks). */
	static final int STARVE_EVERY = 24000;
	/** How far past a purifying's own radius it still reaches the heart (blocks). */
	static final double PURIFY_REACH = 3.0;
	/** The healing after a purifying: columns a tick, how far below and above the heart it looks; one in this many grows a flower or grass. */
	static final int HEAL_COLUMNS = 24, HEAL_BELOW = 16, HEAL_ABOVE = 24, BLOOM_ONE_IN = 5;
	/** A freed villager's thanks (major positive gossip about whoever freed them). */
	static final int THANKS = 20;
	/** The look: the hive's colour, and the pale wash's. */
	private static final int BLACK = 0x15131C, PALE = 0xF2F0E4;

	public static Block STONE, HEART, COCOON;

	/**
	 * One hive: its heart, the blocks it holds, how strong what it holds makes it, when it last caught something, its
	 * captives by cocoon, and its red one ({@link WebHiveBoss}: 0 asleep in the heart, 1 risen, 2 beaten).
	 */
	record Hive(BlockPos heart, int mass, int fed, long lastFed, Map<String, CompoundTag> captives, int boss) {
		static final Codec<Hive> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("heart").forGetter(Hive::heart),
			Codec.INT.fieldOf("mass").forGetter(Hive::mass),
			Codec.INT.fieldOf("fed").forGetter(Hive::fed),
			Codec.LONG.fieldOf("last_fed").forGetter(Hive::lastFed),
			Codec.unboundedMap(Codec.STRING, CompoundTag.CODEC).fieldOf("captives").forGetter(Hive::captives),
			Codec.INT.optionalFieldOf("boss", 0).forGetter(Hive::boss)
		).apply(i, Hive::new));

		String key() {
			return Long.toString(this.heart.asLong());
		}

		Hive with(int mass, int fed, long lastFed) {
			return new Hive(this.heart, mass, fed, lastFed, this.captives, this.boss);
		}

		Hive boss(int boss) {
			return new Hive(this.heart, this.mass, this.fed, this.lastFed, this.captives, boss);
		}

		Hive captives(Map<String, CompoundTag> captives) {
			return new Hive(this.heart, this.mass, this.fed, this.lastFed, captives, this.boss);
		}
	}

	/** On the overworld: every hive, by its heart. */
	public static final AttachmentType<Map<String, Hive>> HIVES = AttachmentRegistry.create(JaymosPowers.id("web_hives"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Hive.CODEC).xmap(HashMap::new, m -> m)).initializer(HashMap::new));
	/** On a crawler or brute: the heart it came out of. */
	public static final AttachmentType<Long> HIVE_OF = AttachmentRegistry.create(JaymosPowers.id("web_hive_of"),
		b -> b.persistent(Codec.LONG));

	/** A cleansed hive's stone dying back: the heart, and the next column to look at. */
	private static final class Heal {
		final BlockPos heart;
		int next;

		Heal(BlockPos heart) {
			this.heart = heart;
		}
	}

	private static final List<Heal> HEALING = new ArrayList<>();

	private WebHive() {
	}

	static void register() {
		ResourceKey<Block> stoneKey = ResourceKey.create(Registries.BLOCK, JaymosPowers.id("web_hive_stone"));
		STONE = Registry.register(BuiltInRegistries.BLOCK, stoneKey, new Block(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
			.strength(1.5F, 6.0F).noLootTable().sound(SoundType.SCULK).setId(stoneKey)));
		ResourceKey<Block> heartKey = ResourceKey.create(Registries.BLOCK, JaymosPowers.id("web_hive_heart"));
		HEART = Registry.register(BuiltInRegistries.BLOCK, heartKey, new HeartBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
			.strength(-1.0F, 3600000.0F).noLootTable().lightLevel(s -> 4).sound(SoundType.HONEY_BLOCK).pushReaction(PushReaction.IMMOVEABLE).setId(heartKey)));
		ResourceKey<Block> cocoonKey = ResourceKey.create(Registries.BLOCK, JaymosPowers.id("web_hive_cocoon"));
		COCOON = Registry.register(BuiltInRegistries.BLOCK, cocoonKey, new Block(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
			.strength(2.0F, 1200.0F).noLootTable().sound(SoundType.WOOL).pushReaction(PushReaction.IMMOVEABLE).setId(cocoonKey)));

		ServerTickEvents.END_SERVER_TICK.register(WebHive::tick);
		WebHiveBoss.register();
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> HEALING.clear());
		// its crawlers and brutes go after herds and folk (goals aren't saved: given again on every load)
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob mob && mob.hasAttached(HIVE_OF)) {
				((MobGoalsAccessor)mob).jaymospowers$targets().addGoal(3, new NearestAttackableTargetGoal<>(mob, LivingEntity.class, 10, true, false,
					(target, l) -> prey(target)));
			}
		});
		// beaten down by one of them: taken, not killed
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (!(source.getEntity() instanceof Mob taker) || !(entity.level() instanceof ServerLevel level) || !prey(entity)
				|| entity.getHealth() - amount > entity.getMaxHealth() * TAKE_BELOW) {
				return true;
			}
			Hive hive = hiveOf(level, taker);
			return hive == null || !take(level, hive, (Mob)entity);
		});
		// a cocoon cut open by hand lets its captive go
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (state.is(COCOON) && level instanceof ServerLevel server) {
				free(server, pos, player instanceof ServerPlayer p ? p : null);
			}
		});
	}

	// ---- the fall --------------------------------------------------------------------------------------------------

	/** This star is a hive (only once the world has reached Dread). */
	public static boolean rolls(ServerLevel level) {
		return level.dimension() == Level.OVERWORLD && SkySpringFeature.dread() && level.getRandom().nextInt(ONE_IN) == 0;
	}

	/** A hive takes root with its heart at {@code at} (a fallen star's place in its crater; or the debug command). */
	public static void seed(ServerLevel level, BlockPos at) {
		BlockPos heart = at.immutable();
		level.setBlock(heart, HEART.defaultBlockState(), Block.UPDATE_ALL);
		BlockState stone = STONE.defaultBlockState();
		int mass = 0;
		// the spire: a wide foot, then a single column, a little crooked
		RandomSource random = level.getRandom();
		int lean = 0;
		for (int y = 1; y <= SPIRE_HEIGHT; y++) {
			if (y <= SPIRE_FOOT) {
				for (int dx = -1; dx <= 1; dx++) {
					for (int dz = -1; dz <= 1; dz++) {
						if ((dx == 0 && dz == 0 || y < SPIRE_FOOT || random.nextBoolean()) && level.getBlockState(heart.offset(dx, y, dz)).canBeReplaced()) {
							level.setBlock(heart.offset(dx, y, dz), stone, Block.UPDATE_ALL);
							mass++;
						}
					}
				}
			} else {
				if (random.nextInt(3) == 0) {
					lean = Math.max(-1, Math.min(1, lean + (random.nextBoolean() ? 1 : -1)));
				}
				BlockPos p = heart.offset(lean, y, 0);
				if (level.getBlockState(p).canBeReplaced()) {
					level.setBlock(p, stone, Block.UPDATE_ALL);
					mass++;
				}
			}
		}
		// and the crater floor round the heart already its own
		for (BlockPos p : BlockPos.betweenClosed(heart.offset(-2, -1, -2), heart.offset(2, 0, 2))) {
			if (!p.equals(heart) && natural(level.getBlockState(p))) {
				level.setBlock(p, stone, Block.UPDATE_ALL);
				mass++;
			}
		}
		Map<String, Hive> all = hives(level);
		Hive hive = new Hive(heart, mass, 0, level.getGameTime(), new HashMap<>(), 0);
		all.put(hive.key(), hive);
		level.setAttached(HIVES, all);
		Vec3 c = Vec3.atCenterOf(heart);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.HOSTILE, 3.0F, 0.5F);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 3.0F, 0.6F);
		level.sendParticles(ParticleTypes.SQUID_INK, c.x, c.y + 2.0, c.z, 60, 1.0, 2.0, 1.0, 0.08);
	}

	/** A hive with its red one already risen (the debug command). */
	public static void seedRisen(ServerLevel level, BlockPos at) {
		seed(level, at);
		if (WebHiveBoss.rise(level, at.immutable())) {
			Map<String, Hive> all = hives(level);
			Hive hive = all.get(Long.toString(at.asLong()));
			if (hive != null) {
				all.put(hive.key(), hive.boss(1));
				level.setAttached(HIVES, all);
			}
		}
	}

	// ---- living ----------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = server.overworld();
		heal(level);
		long now = level.getGameTime();
		boolean spread = now % SPREAD_EVERY == 0, spawn = now % SPAWN_EVERY == 0;
		if (!spread && !spawn) {
			return;
		}
		Map<String, Hive> all = level.getAttached(HIVES);
		if (all == null || all.isEmpty()) {
			return;
		}
		boolean changed = false;
		for (Iterator<Map.Entry<String, Hive>> it = all.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<String, Hive> entry = it.next();
			Hive hive = entry.getValue();
			BlockPos heart = hive.heart();
			// (isLoaded / hasChunkAt are also true of land still being made, and reading that waits on the server thread)
			if (!Loaded.made(level, heart) || level.getNearestPlayer(heart.getX() + 0.5, heart.getY() + 0.5, heart.getZ() + 0.5, PLAYERS_NEAR, false) == null) {
				continue;
			}
			if (!level.getBlockState(heart).is(HEART)) {
				// (its heart gone some other way: a creative player, a command) nothing left to grow from
				it.remove();
				changed = true;
				continue;
			}
			int fed = hive.fed();
			long lastFed = hive.lastFed();
			if (now - lastFed > STARVE_EVERY) {
				fed = Math.max(0, fed - 1);
				lastFed = now;
			}
			int mass = hive.mass();
			if (spread) {
				mass += spread(level, hive, Math.min(MAX_TRIES, 1 + fed / FED_PER_TRY));
				if (level.getRandom().nextInt(4) == 0) {
					level.playSound(null, heart, SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 1.5F, 0.6F);
				}
			}
			if (spawn) {
				breed(level, hive);
			}
			int boss = hive.boss();
			if (spread && boss == 0 && WebHiveBoss.wakes(level, hive) && WebHiveBoss.rise(level, heart)) {
				// the red one in its heart rises (WebHiveBoss)
				boss = 1;
			}
			if (mass != hive.mass() || fed != hive.fed() || lastFed != hive.lastFed() || boss != hive.boss()) {
				entry.setValue(hive.with(mass, fed, lastFed).boss(boss));
				changed = true;
			}
		}
		if (changed) {
			level.setAttached(HIVES, all);
		}
	}

	/** Whether {@code pos} is part of the spire over a hive's heart, or the heart itself. */
	static boolean spire(ServerLevel level, BlockPos pos) {
		Map<String, Hive> all = level.getAttached(HIVES);
		BlockState state = level.getBlockState(pos);
		if (all == null || !state.is(STONE) && !state.is(HEART)) {
			return false;
		}
		for (Hive hive : all.values()) {
			int up = pos.getY() - hive.heart().getY();
			if (up >= 0 && up <= SPIRE_HEIGHT && Math.abs(pos.getX() - hive.heart().getX()) <= 1 && Math.abs(pos.getZ() - hive.heart().getZ()) <= 1) {
				return true;
			}
		}
		return false;
	}

	/** Its reach now (blocks). */
	static int radius(Hive hive) {
		return Math.min(MAX_RADIUS, BASE_RADIUS + hive.mass() / MASS_PER_RADIUS);
	}

	/** Ground the living stone can take: earth, sand, gravel and the land's own stone, nothing anyone built. */
	static boolean natural(BlockState state) {
		return state.is(BlockTags.DIRT) || state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.SAND) || state.is(Blocks.GRAVEL)
			|| state.is(Blocks.COARSE_DIRT) || state.is(Blocks.BLACKSTONE) || state.is(Blocks.BASALT) || state.is(Blocks.MAGMA_BLOCK);
	}

	/** {@code tries} tries at the ground's top near the living stone it holds; how many blocks it took. */
	private static int spread(ServerLevel level, Hive hive, int tries) {
		RandomSource random = level.getRandom();
		int r = radius(hive), took = 0;
		BlockPos heart = hive.heart();
		BlockState stone = STONE.defaultBlockState();
		for (int i = 0; i < tries; i++) {
			int dx = random.nextInt(r * 2 + 1) - r, dz = random.nextInt(r * 2 + 1) - r;
			if (dx * dx + dz * dz > r * r) {
				continue;
			}
			int x = heart.getX() + dx, z = heart.getZ() + dz;
			// (the column and those beside it made and loaded: touches and the block updates read a block round it)
			if (!Loaded.made(level, x - 1, z - 1, x + 1, z + 1)) {
				continue;
			}
			BlockPos p = new BlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z);
			// (down past the grass and flowers on it)
			for (int k = 0; k < 2 && level.getBlockState(p).canBeReplaced() && level.getFluidState(p).isEmpty(); k++) {
				p = p.below();
			}
			if (!natural(level.getBlockState(p)) || !touches(level, p)) {
				continue;
			}
			level.setBlock(p, stone, Block.UPDATE_ALL);
			BlockState above = level.getBlockState(p.above());
			if (!above.isAir() && above.canBeReplaced() && level.getFluidState(p.above()).isEmpty()) {
				level.removeBlock(p.above(), false);
			}
			level.sendParticles(new DustParticleOptions(BLACK, 1.2F), p.getX() + 0.5, p.getY() + 1.05, p.getZ() + 0.5, 6, 0.3, 0.05, 0.3, 0.0);
			took++;
		}
		return took;
	}

	/** Living stone beside {@code p} (round it, a block up or down). */
	private static boolean touches(ServerLevel level, BlockPos p) {
		for (BlockPos q : BlockPos.betweenClosed(p.offset(-1, -1, -1), p.offset(1, 1, 1))) {
			if (level.getBlockState(q).is(STONE) || level.getBlockState(q).is(HEART)) {
				return true;
			}
		}
		return false;
	}

	/** Up out of the stone: a crawler (a taken spider), or now and then a brute (a swollen taken zombie). */
	private static void breed(ServerLevel level, Hive hive) {
		BlockPos heart = hive.heart();
		int r = radius(hive);
		AABB box = new AABB(heart).inflate(r + 24);
		long key = heart.asLong();
		int have = level.getEntitiesOfClass(Mob.class, box, m -> m.isAlive() && m.getAttachedOrElse(HIVE_OF, Long.MIN_VALUE) == key).size();
		if (have >= Math.min(MAX_MOBS, BASE_MOBS + hive.fed() / FED_PER_MOB)) {
			return;
		}
		RandomSource random = level.getRandom();
		for (int i = 0; i < 8; i++) {
			int x = heart.getX() + random.nextInt(r * 2 + 1) - r, z = heart.getZ() + random.nextInt(r * 2 + 1) - r;
			if (!Loaded.made(level, x, z)) {
				continue;
			}
			BlockPos ground = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1, z);
			if (!level.getBlockState(ground).is(STONE) || !level.getBlockState(ground.above()).isAir() || !level.getBlockState(ground.above(2)).isAir()) {
				continue;
			}
			boolean brute = hive.mass() >= BRUTE_MASS && random.nextInt(BRUTE_ONE_IN) == 0;
			Mob mob = (brute ? net.minecraft.world.entity.EntityTypes.ZOMBIE : net.minecraft.world.entity.EntityTypes.SPIDER).create(level, EntitySpawnReason.EVENT);
			if (mob == null) {
				return;
			}
			mob.snapTo(x + 0.5, ground.getY() + 1.0, z + 0.5, random.nextFloat() * 360.0F, 0.0F);
			if (brute) {
				boost(mob, Attributes.SCALE, "hive_brute_scale", BRUTE_SCALE);
				boost(mob, Attributes.MAX_HEALTH, "hive_brute_health", BRUTE_HEALTH);
				mob.setHealth(mob.getMaxHealth());
			}
			mob.setAttached(HIVE_OF, key);
			if (!level.addFreshEntity(mob)) {
				return;
			}
			WebInhabit.inhabit(level, mob);
			level.sendParticles(ParticleTypes.SQUID_INK, x + 0.5, ground.getY() + 1.1, z + 0.5, 30, 0.4, 0.2, 0.4, 0.06);
			level.playSound(null, ground.above(), SoundEvents.SCULK_BLOCK_BREAK, SoundSource.HOSTILE, 1.4F, 0.5F);
			return;
		}
	}

	private static void boost(Mob mob, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute, String id, double amount) {
		AttributeInstance instance = mob.getAttribute(attribute);
		if (instance != null && !instance.hasModifier(JaymosPowers.id(id))) {
			instance.addPermanentModifier(new AttributeModifier(JaymosPowers.id(id), amount, AttributeModifier.Operation.ADD_VALUE));
		}
	}

	// ---- its crawlers and brutes -----------------------------------------------------------------------------------

	/** The hive {@code mob} came out of, if it still stands. */
	static @Nullable Hive hiveOf(ServerLevel level, Entity mob) {
		Long key = mob.getAttached(HIVE_OF);
		if (key == null) {
			return null;
		}
		Map<String, Hive> all = level.getServer().overworld().getAttached(HIVES);
		return all == null ? null : all.get(Long.toString(key));
	}

	/** One of a hive's own, and near enough to it not to waste ({@link WebInhabit}'s ticking asks). */
	static boolean kept(ServerLevel level, Mob host) {
		if (!host.hasAttached(HIVE_OF) || level.dimension() != Level.OVERWORLD) {
			return false;
		}
		Hive hive = hiveOf(level, host);
		return hive != null && host.distanceToSqr(Vec3.atCenterOf(hive.heart())) <= LEASH * LEASH;
	}

	/** The red one of the hive at {@code heart} beaten ({@link WebHiveBoss}): it never rises from that heart again. */
	static void bossBeaten(ServerLevel level, long heart) {
		Map<String, Hive> all = hives(level);
		Hive hive = all.get(Long.toString(heart));
		if (hive != null) {
			all.put(hive.key(), hive.boss(2));
			level.getServer().overworld().setAttached(HIVES, all);
		}
	}

	/** Came out of a hive (its death leaves no loose symbiote: it sinks back into the stone). */
	static boolean spawned(Entity entity) {
		return entity.hasAttached(HIVE_OF);
	}

	/** What a hive takes: villagers and the herds (never a player, never someone's pet). */
	static boolean prey(Entity entity) {
		return entity.isAlive() && !(entity instanceof Player) && !entity.hasAttached(HIVE_OF) && !WebInhabit.isHost(entity)
			&& (entity instanceof AbstractVillager || entity instanceof Animal && !(entity instanceof TamableAnimal t && t.isTame()));
	}

	/** {@code prey} wound into a cocoon by the spire and kept. False if there's no room for one more. */
	private static boolean take(ServerLevel level, Hive hive, Mob prey) {
		if (hive.captives().size() >= MAX_CAPTIVES) {
			return false;
		}
		BlockPos spot = cocoonSpot(level, hive.heart());
		if (spot == null) {
			return false;
		}
		prey.stopRiding();
		prey.ejectPassengers();
		TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
		if (!prey.saveAsPassenger(out)) {
			return false;
		}
		Vec3 was = prey.position();
		level.sendParticles(ParticleTypes.SQUID_INK, was.x, was.y + prey.getBbHeight() * 0.5, was.z, 30, 0.4, 0.5, 0.4, 0.05);
		prey.discard();
		level.setBlock(spot, COCOON.defaultBlockState(), Block.UPDATE_ALL);
		Map<String, CompoundTag> captives = new HashMap<>(hive.captives());
		captives.put(Long.toString(spot.asLong()), out.buildResult());
		int fed = hive.fed() + (prey instanceof AbstractVillager ? FED_VILLAGER : FED_ANIMAL);
		Map<String, Hive> all = hives(level);
		all.put(hive.key(), hive.captives(captives).with(hive.mass(), fed, level.getGameTime()));
		level.setAttached(HIVES, all);
		level.playSound(null, spot, SoundEvents.SLIME_SQUISH, SoundSource.HOSTILE, 1.5F, 0.4F);
		level.playSound(null, spot, SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.HOSTILE, 1.5F, 0.6F);
		return true;
	}

	/** Room for a cocoon by the heart: open air on solid ground, nearest first. */
	private static @Nullable BlockPos cocoonSpot(ServerLevel level, BlockPos heart) {
		for (int ring = 2; ring <= 5; ring++) {
			for (int dx = -ring; dx <= ring; dx++) {
				for (int dz = -ring; dz <= ring; dz++) {
					if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) {
						continue;
					}
					for (int dy = -2; dy <= 3; dy++) {
						BlockPos p = heart.offset(dx, dy, dz);
						if (level.getBlockState(p).isAir() && level.getBlockState(p.below()).isSolid()) {
							return p;
						}
					}
				}
			}
		}
		return null;
	}

	/** The cocoon at {@code pos} is open: its captive walks out (dazed), if it held one. */
	private static void free(ServerLevel level, BlockPos pos, @Nullable ServerPlayer by) {
		Map<String, Hive> all = hives(level);
		String spot = Long.toString(pos.asLong());
		for (Map.Entry<String, Hive> entry : all.entrySet()) {
			Hive hive = entry.getValue();
			CompoundTag body = hive.captives().get(spot);
			if (body == null) {
				continue;
			}
			Map<String, CompoundTag> captives = new HashMap<>(hive.captives());
			captives.remove(spot);
			entry.setValue(hive.captives(captives));
			level.setAttached(HIVES, all);
			release(level, pos, body, by);
			return;
		}
	}

	private static void release(ServerLevel level, BlockPos pos, CompoundTag body, @Nullable ServerPlayer by) {
		if (level.getBlockState(pos).is(COCOON)) {
			level.removeBlock(pos, false);
		}
		Entity loaded = EntityType.loadEntityRecursive(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), body), level,
			EntitySpawnReason.LOAD, e -> {
				e.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, e.getYRot(), e.getXRot());
				return e;
			});
		if (loaded == null || !level.addFreshEntity(loaded)) {
			return;
		}
		if (loaded instanceof LivingEntity living) {
			living.addEffect(new MobEffectInstance(MobEffects.NAUSEA, 160, 0));
			living.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 400, 0));
		}
		if (loaded instanceof Villager villager && by != null) {
			villager.getGossips().add(by.getUUID(), GossipType.MAJOR_POSITIVE, THANKS);
		}
		level.sendParticles(ParticleTypes.SQUID_INK, pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5, 20, 0.3, 0.4, 0.3, 0.04);
		level.playSound(null, pos, SoundEvents.WOOL_BREAK, SoundSource.BLOCKS, 1.0F, 0.6F);
	}

	// ---- purifying -------------------------------------------------------------------------------------------------

	/**
	 * Something that purifies landed at {@code centre} with {@code radius} (the anti's pale wash, thrown purifying salts):
	 * the living stone in reach dies back, and a heart in reach (with {@link #PURIFY_REACH} more) is cleansed. {@code by}
	 * is who did it, for the freed folk's thanks.
	 */
	public static void purify(ServerLevel level, BlockPos centre, double radius, @Nullable Entity by) {
		if (level.dimension() != Level.OVERWORLD) {
			return;
		}
		ServerPlayer player = by instanceof ServerPlayer p ? p : null;
		Map<String, Hive> all = level.getAttached(HIVES);
		if (all != null) {
			double reach = radius + PURIFY_REACH;
			for (Hive hive : new ArrayList<>(all.values())) {
				if (hive.heart().distSqr(centre) <= reach * reach) {
					cleanse(level, hive, player);
				}
			}
		}
		int r = (int)Math.ceil(radius);
		for (BlockPos p : BlockPos.betweenClosed(centre.offset(-r, -r, -r), centre.offset(r, r, r))) {
			if (p.distSqr(centre) <= radius * radius && level.getBlockState(p).is(STONE)) {
				healed(level, p.immutable(), centre.getY());
			}
		}
	}

	/** A heart cleansed: everyone it kept let go, its own let go as plain beasts, the pale one left, the stone set to die back. */
	private static void cleanse(ServerLevel level, Hive hive, @Nullable ServerPlayer by) {
		Map<String, Hive> all = hives(level);
		all.remove(hive.key());
		level.setAttached(HIVES, all);
		BlockPos heart = hive.heart();
		for (Map.Entry<String, CompoundTag> captive : hive.captives().entrySet()) {
			release(level, BlockPos.of(Long.parseLong(captive.getKey())), captive.getValue(), by);
		}
		long key = heart.asLong();
		for (Mob mob : level.getEntitiesOfClass(Mob.class, new AABB(heart).inflate(MAX_RADIUS + 24), m -> m.getAttachedOrElse(HIVE_OF, Long.MIN_VALUE) == key)) {
			mob.removeAttached(HIVE_OF);
			if (WebInhabit.isHost(mob)) {
				WebInhabit.loosen(level, mob);
			}
		}
		// the spire falls in
		for (BlockPos p : BlockPos.betweenClosed(heart.offset(-2, 1, -2), heart.offset(2, SPIRE_HEIGHT + 1, 2))) {
			if (level.getBlockState(p).is(STONE)) {
				level.removeBlock(p, false);
			}
		}
		level.setBlock(heart, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		Vec3 c = Vec3.atBottomCenterOf(heart);
		WebSymbioteStrains.mark(WebSymbioteBlob.release(level, c), WebSymbioteStrain.WHITE);
		MagicFx.blast(level, c.add(0.0, 1.0, 0.0), 6.0F, PALE);
		MagicFx.ring(level, c, 10.0F, PALE);
		level.playSound(null, heart, SoundEvents.BELL_RESONATE, SoundSource.BLOCKS, 2.0F, 0.8F);
		level.playSound(null, heart, SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.HOSTILE, 1.5F, 1.4F);
		HEALING.add(new Heal(heart));
	}

	/** One block of living stone dies back: grass in the open (now and then a flower on it), dirt under cover, stone deep. */
	private static void healed(ServerLevel level, BlockPos p, int heartY) {
		boolean open = level.getBlockState(p.above()).isAir() && level.canSeeSky(p.above());
		BlockState into = open ? Blocks.GRASS_BLOCK.defaultBlockState() : p.getY() < heartY - 3 ? Blocks.STONE.defaultBlockState() : Blocks.DIRT.defaultBlockState();
		level.setBlock(p, into, Block.UPDATE_ALL);
		RandomSource random = level.getRandom();
		if (open && random.nextInt(BLOOM_ONE_IN) == 0) {
			Block bloom = switch (random.nextInt(5)) {
				case 0 -> Blocks.POPPY;
				case 1 -> Blocks.DANDELION;
				case 2 -> Blocks.CORNFLOWER;
				case 3 -> Blocks.OXEYE_DAISY;
				default -> Blocks.SHORT_GRASS;
			};
			level.setBlock(p.above(), bloom.defaultBlockState(), Block.UPDATE_ALL);
		}
		if (random.nextInt(3) == 0) {
			level.sendParticles(MagicFx.LIGHT, p.getX() + 0.5, p.getY() + 1.1, p.getZ() + 0.5, 2, 0.3, 0.1, 0.3, 0.01);
		}
	}

	/** The cleansed hives' stone dying back, a few columns a tick. */
	private static void heal(ServerLevel level) {
		int side = MAX_RADIUS * 2 + 1;
		for (Iterator<Heal> it = HEALING.iterator(); it.hasNext(); ) {
			Heal heal = it.next();
			for (int n = 0; n < HEAL_COLUMNS && heal.next < side * side; n++, heal.next++) {
				int x = heal.heart.getX() + heal.next % side - MAX_RADIUS, z = heal.heart.getZ() + heal.next / side - MAX_RADIUS;
				// (land not made and loaded yet, the column or one beside it that the block updates touch: wait for it,
				// and go on from this column another tick)
				if (!Loaded.made(level, x - 1, z - 1, x + 1, z + 1)) {
					break;
				}
				for (int y = heal.heart.getY() - HEAL_BELOW; y <= heal.heart.getY() + HEAL_ABOVE; y++) {
					BlockPos p = new BlockPos(x, y, z);
					if (level.getBlockState(p).is(STONE)) {
						healed(level, p, heal.heart.getY());
					}
				}
			}
			if (heal.next >= side * side) {
				it.remove();
			}
		}
	}

	private static Map<String, Hive> hives(ServerLevel level) {
		return new HashMap<>(level.getServer().overworld().getAttachedOrElse(HIVES, Map.of()));
	}

	/** The heart: it beats, and breathes out dark motes. */
	static final class HeartBlock extends Block {
		HeartBlock(Properties properties) {
			super(properties);
		}

		@Override
		public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
			if (random.nextFloat() < 0.7F) {
				level.addParticle(new DustParticleOptions(random.nextInt(4) == 0 ? WebSymbioteStrains.sheen(WebSymbioteStrain.BLACK) : BLACK, 0.9F),
					pos.getX() + 0.5 + (random.nextDouble() - 0.5), pos.getY() + 1.0 + random.nextDouble() * 2.0, pos.getZ() + 0.5 + (random.nextDouble() - 0.5),
					0.0, 0.03, 0.0);
			}
		}
	}
}
