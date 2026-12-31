package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.CombatArts;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Earth's six arts ({@link ElementArts}, RPG classes patch 7, E9 to E14):
 * <ul>
 * <li><b>Stone Skin</b> (E9, held): the caster and the friends near them harden like stone for {@link #SKIN_TICKS}: more armour
 * and harder to knock about (an attribute modifier of the caster's own, taken off only from what it was put on).</li>
 * <li><b>Impale</b> (E10): a spike of stone bursts up under the foe in sight and pins it where it stands.</li>
 * <li><b>Stone Ring</b> (E11, held): a ring of earthen wall rises round the caster, two blocks high, and crumbles back when the
 * spell ends. They are real blocks ({@link #RING_BLOCK}): put only where there was air or a small plant (the plant comes back
 * after), never in ground the caster may not build in (spawn protection, a claim, a realm's settlement), never left behind
 * (they crumble on the spell's end, when the world stops, and by themselves if they outlast their spell), and they drop
 * nothing.</li>
 * <li><b>Shatter Stone</b> (E12): a stone flung where you look bursts into shards that cut and leave foes bleeding.</li>
 * <li><b>Earthquake</b> (E13, held): the ground shakes round where you look, wider and wider as long as it's held: foes on
 * it stagger, are struck and slowed, and everyone near feels it.</li>
 * <li><b>Earth Golem</b> (E14, held): a golem of earth ({@link EarthGolem}) fights at your side, one at a time; it crumbles
 * after 60 s.</li>
 * </ul>
 */
public final class EarthArts {
	static final int COLOUR = ElementArts.EARTH;

	/** Stone Skin: how long, how far it reaches to friends, the armour and the steadiness it gives (at power 1), the armour at most. */
	static final int SKIN_TICKS = 20 * 30;
	static final double SKIN_RADIUS = 6.0, SKIN_ARMOR = 6.0, SKIN_ARMOR_MOST = 10.0, SKIN_STEADY = 0.5;

	/** Impale: its reach, the blow, the pin (ticks), the spike's height and the lift it gives. */
	static final double SPIKE_REACH = 16.0, SPIKE_HEIGHT = 2.6, SPIKE_LIFT = 0.25;
	static final float SPIKE_DAMAGE = 7.0F;
	static final int SPIKE_PIN = 60;

	/** Stone Ring: how wide, how high, how long it stands at power 1 (ticks), how far down it looks for footing. */
	static final double RING_RADIUS = 4.0;
	static final int RING_HEIGHT = 2, RING_TICKS = 20 * 15, RING_FOOTING = 3;
	/**
	 * How often each ring block asks whether a spell still holds it (ticks). The ask is a block tick saved with the chunk, so a
	 * block left by a crash or a kill is gone within this long of its ground loading again.
	 */
	static final int RING_CHECK = 40;
	/** No ring within this far of a realm's settlement: that ground is claimed. */
	static final double CLAIMED_REACH = 64.0;

	/** Shatter Stone: its speed, fall and flight, the burst's reach, the blow and the bleeding (seconds). */
	static final double STONE_SPEED = 1.3, STONE_DROP = 0.03, SHARDS_RADIUS = 3.5;
	static final int STONE_FLIGHT = 25, BLEED_SECONDS = 4;
	static final float SHARDS_DAMAGE = 4.0F;

	/** Earthquake: how far it is set, how long it is held, its reach at the start and at most, how fast it grows (blocks a second), its blow and push. */
	static final double QUAKE_REACH = 16.0, QUAKE_START = 2.0, QUAKE_MOST = 8.0, QUAKE_GROWTH = 1.0, QUAKE_PUSH = 0.35;
	static final int QUAKE_TICKS = 20 * 8, QUAKE_EVERY = 10;
	static final float QUAKE_DAMAGE = 1.5F;
	/** How far the caster may go from their quake before it stops (blocks). */
	static final double QUAKE_LEASH = 32.0;

	/** The ring's wall: packed earth that drops nothing, can't be pushed, and crumbles if it has no spell holding it. */
	public static Block RING_BLOCK;

	/** One block of a ring, and what stood there before. */
	private record Raised(BlockPos pos, BlockState was) {
	}

	private record Ring(ServerLevel level, List<Raised> blocks, long until) {
	}

	private record Skin(ServerLevel level, long until, List<UUID> on) {
	}

	private static final class Quake {
		final ServerLevel level;
		final Vec3 at;
		final long start, until;
		final float power;

		Quake(ServerLevel level, Vec3 at, long start, long until, float power) {
			this.level = level;
			this.at = at;
			this.start = start;
			this.until = until;
			this.power = power;
		}
	}

	private static final Map<UUID, Ring> RINGS = new HashMap<>();
	/** Every ring block standing now, wherever: what {@link RingBlock#randomTick} asks. */
	private static final Set<GlobalPos> STANDING = new HashSet<>();
	/** Ring blocks whose ground was unloaded when they should have crumbled: tried again. */
	private static final List<Ring> PENDING = new ArrayList<>();
	private static final Map<UUID, Skin> SKINS = new HashMap<>();
	private static final Map<UUID, Quake> QUAKES = new HashMap<>();
	private static final Map<UUID, UUID> GOLEMS = new HashMap<>();

	private EarthArts() {
	}

	static void register() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id("stone_ring"));
		RING_BLOCK = Registry.register(BuiltInRegistries.BLOCK, key, new RingBlock(BlockBehaviour.Properties.of().mapColor(MapColor.DIRT)
			.strength(2.0F, 1200.0F).sound(SoundType.PACKED_MUD).noLootTable().randomTicks().pushReaction(PushReaction.IMMOVEABLE).setId(key)));
		EarthGolem.register();
		ServerTickEvents.END_SERVER_TICK.register(EarthArts::tick);
		// the world stopping: every ring comes down before it is saved
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (Ring ring : RINGS.values()) {
				crumble(ring, true);
			}
			for (Ring ring : PENDING) {
				crumble(ring, true);
			}
			RINGS.clear();
			PENDING.clear();
			for (UUID id : new ArrayList<>(SKINS.keySet())) {
				endSkin(id);
			}
			clear();
		});
	}

	static void clear() {
		RINGS.clear();
		PENDING.clear();
		STANDING.clear();
		SKINS.clear();
		QUAKES.clear();
		GOLEMS.clear();
	}

	static boolean ours(String spell) {
		return switch (spell) {
			case ElementArts.STONE_SKIN, ElementArts.IMPALE, ElementArts.STONE_RING, ElementArts.SHATTER_STONE, ElementArts.EARTHQUAKE,
				ElementArts.EARTH_GOLEM -> true;
			default -> false;
		};
	}

	static boolean cast(String spell, ServerLevel level, Player caster, float power) {
		return switch (spell) {
			case ElementArts.STONE_SKIN -> skin(level, caster, power);
			case ElementArts.IMPALE -> impale(level, caster, power);
			case ElementArts.STONE_RING -> ring(level, caster, power);
			case ElementArts.SHATTER_STONE -> shatter(level, caster, power);
			case ElementArts.EARTHQUAKE -> quake(level, caster, power);
			case ElementArts.EARTH_GOLEM -> golem(level, caster, power);
			default -> false;
		};
	}

	private static BlockParticleOption dust(BlockState state) {
		return new BlockParticleOption(ParticleTypes.BLOCK, state.isAir() ? Blocks.PACKED_MUD.defaultBlockState() : state);
	}

	// ---- stone skin ----------------------------------------------------------------------------------------------------------

	private static Identifier skinId(UUID caster) {
		return JaymosKingdoms.id("stone_skin/" + caster);
	}

	private static boolean skin(ServerLevel level, Player caster, float power) {
		endSkin(caster.getUUID());
		Identifier id = skinId(caster.getUUID());
		double armor = Math.min(SKIN_ARMOR_MOST, SKIN_ARMOR * power);
		List<UUID> on = new ArrayList<>();
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, caster.getBoundingBox().inflate(SKIN_RADIUS), e -> ElementArts.friend(caster, e))) {
			AttributeInstance a = e.getAttribute(Attributes.ARMOR);
			AttributeInstance k = e.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
			if (a == null) {
				continue;
			}
			a.removeModifier(id);
			a.addTransientModifier(new AttributeModifier(id, armor, AttributeModifier.Operation.ADD_VALUE));
			if (k != null) {
				k.removeModifier(id);
				k.addTransientModifier(new AttributeModifier(id, SKIN_STEADY, AttributeModifier.Operation.ADD_VALUE));
			}
			on.add(e.getUUID());
			Fx.orb(level, e.getBoundingBox().getCenter(), e.getBbHeight() * 0.6F, COLOUR, 20);
			level.sendParticles(dust(Blocks.STONE.defaultBlockState()), e.getX(), e.getY(0.5), e.getZ(), 20, 0.3, 0.5, 0.3, 0.05);
			if (e != caster && caster instanceof ServerPlayer sp) {
				Avatar.landed(sp, level, e, "earth");
			}
		}
		int lasts = Math.round(SKIN_TICKS * Math.max(0.5F, power));
		UUID cid = caster.getUUID();
		Skin skin = new Skin(level, level.getGameTime() + lasts, on);
		SKINS.put(cid, skin);
		// only this cast's own skin: an older hold, ended as this one begins, leaves the new stone on
		Concentration.hold(caster, ElementArts.STONE_SKIN, lasts, () -> {
			if (SKINS.get(cid) == skin) {
				endSkin(cid);
			}
		});
		level.playSound(null, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.STONE_PLACE, SoundSource.PLAYERS, 1.2F, 0.6F);
		return true;
	}

	/** The stone goes from everyone {@code caster}'s skin was put on, and only their own modifier. */
	private static void endSkin(UUID caster) {
		Skin skin = SKINS.remove(caster);
		if (skin == null) {
			return;
		}
		Identifier id = skinId(caster);
		for (UUID who : skin.on()) {
			// wherever they are now: a friend who went through a portal keeps no stone of ours
			if (find(skin.level(), who) instanceof LivingEntity e) {
				AttributeInstance a = e.getAttribute(Attributes.ARMOR);
				AttributeInstance k = e.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
				if (a != null) {
					a.removeModifier(id);
				}
				if (k != null) {
					k.removeModifier(id);
				}
				if (e.level() instanceof ServerLevel there) {
					there.sendParticles(dust(Blocks.STONE.defaultBlockState()), e.getX(), e.getY(0.5), e.getZ(), 10, 0.3, 0.5, 0.3, 0.05);
				}
			}
		}
	}

	/** The entity {@code id}, in {@code level} first and then in any other. */
	private static @Nullable Entity find(ServerLevel level, UUID id) {
		Entity e = level.getEntity(id);
		if (e != null) {
			return e;
		}
		for (ServerLevel other : level.getServer().getAllLevels()) {
			e = other == level ? null : other.getEntity(id);
			if (e != null) {
				return e;
			}
		}
		return null;
	}

	// ---- impale --------------------------------------------------------------------------------------------------------------

	private static boolean impale(ServerLevel level, Player caster, float power) {
		LivingEntity target = Arcana.sighted(caster);
		if (target == null || caster.distanceTo(target) > SPIKE_REACH || !ElementArts.foe(caster, target)) {
			return false;
		}
		Vec3 foot = target.position();
		BlockState ground = level.getBlockState(target.blockPosition().below());
		Fx.beam(level, foot.add(0.0, -0.3, 0.0), foot.add(0.0, SPIKE_HEIGHT, 0.0), 0.3F, COLOUR, 30);
		Fx.boulder(level, foot.add(0.0, -0.4, 0.0), foot.add(0.0, SPIKE_HEIGHT * 0.75, 0.0), 0.75F, COLOUR, 12);
		Fx.shardBurst(level, foot.add(0.0, 0.5, 0.0), 5, 1.8F, 0.8F, COLOUR, 10);
		Fx.ring(level, foot.add(0.0, 0.05, 0.0), 1.2F, COLOUR);
		level.sendParticles(dust(ground), foot.x, foot.y + 0.2, foot.z, 30, 0.4, 0.3, 0.4, 0.15);
		ElementArts.harm(level, caster, target, SPIKE_DAMAGE * power);
		target.setDeltaMovement(0.0, SPIKE_LIFT, 0.0);
		target.syncVelocity = true;
		ElementArts.hold(target, caster, "spell_engine:immobilize", Math.round(SPIKE_PIN * Math.max(0.5F, power)));
		level.playSound(null, foot.x, foot.y, foot.z, SoundEvents.POINTED_DRIPSTONE_LAND, SoundSource.PLAYERS, 1.3F, 0.5F);
		return true;
	}

	// ---- stone ring ----------------------------------------------------------------------------------------------------------

	/** Whether a ring block may go at {@code pos}: ground the caster may build in, and nothing there but air or a small plant. */
	private static boolean mayRaise(ServerLevel level, ServerPlayer caster, BlockPos pos) {
		if (!caster.mayBuild() || !level.mayInteract(caster, pos) || !level.getWorldBorder().isWithinBounds(pos) || !Loaded.made(level, pos)) {
			return false;
		}
		BlockState state = level.getBlockState(pos);
		if (state.isAir()) {
			return true;
		}
		return state.canBeReplaced() && state.getFluidState().isEmpty() && !state.hasBlockEntity() && !(state.getBlock() instanceof DoublePlantBlock)
			&& (state.getBlock() instanceof VegetationBlock || state.is(BlockTags.REPLACEABLE_BY_TREES) || state.is(BlockTags.SAPLINGS));
	}

	private static boolean ring(ServerLevel level, Player caster, float power) {
		if (!(caster instanceof ServerPlayer sp)) {
			return false;
		}
		BlockPos centre = caster.blockPosition();
		if (TownWork.realm(level, centre) != null || Factions.around(level.getServer(), level, centre, CLAIMED_REACH) != null) {
			caster.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("message.jaymoskingdoms.element_arts.claimed"));
			return false;
		}
		Set<Long> columns = new HashSet<>();
		List<Raised> raised = new ArrayList<>();
		int steps = (int) Math.ceil(RING_RADIUS * 2.0 * Math.PI * 2.0);
		for (int i = 0; i < steps; i++) {
			double a = i * Math.PI * 2.0 / steps;
			int x = centre.getX() + (int) Math.round(Math.cos(a) * RING_RADIUS), z = centre.getZ() + (int) Math.round(Math.sin(a) * RING_RADIUS);
			if (!columns.add(BlockPos.asLong(x, 0, z))) {
				continue;
			}
			BlockPos base = footing(level, new BlockPos(x, centre.getY(), z));
			if (base == null) {
				continue;
			}
			for (int h = 0; h < RING_HEIGHT; h++) {
				BlockPos pos = base.above(h);
				if (!mayRaise(level, sp, pos) || !level.getEntitiesOfClass(LivingEntity.class, new AABB(pos), LivingEntity::isAlive).isEmpty()) {
					break;
				}
				raised.add(new Raised(pos.immutable(), level.getBlockState(pos)));
				level.setBlock(pos, RING_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
				STANDING.add(GlobalPos.of(level.dimension(), pos.immutable()));
				level.scheduleTick(pos, RING_BLOCK, RING_CHECK);
				level.sendParticles(dust(Blocks.PACKED_MUD.defaultBlockState()), pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 6, 0.3, 0.3, 0.3, 0.05);
			}
		}
		if (raised.isEmpty()) {
			return false;
		}
		UUID id = caster.getUUID();
		Ring old = RINGS.remove(id);
		if (old != null) {
			crumble(old, false);
		}
		int lasts = Math.round(RING_TICKS * Math.max(0.5F, power));
		Ring ring = new Ring(level, raised, level.getGameTime() + lasts);
		RINGS.put(id, ring);
		Concentration.hold(caster, ElementArts.STONE_RING, lasts, () -> {
			if (RINGS.get(id) == ring) {
				RINGS.remove(id);
				crumble(ring, false);
			}
		});
		Fx.ring(level, caster.position(), (float) RING_RADIUS, COLOUR);
		PowersCompat.shakeAround(level, caster.position(), RING_RADIUS + 6.0, 0.5F);
		level.playSound(null, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.ROOTED_DIRT_PLACE, SoundSource.PLAYERS, 1.5F, 0.5F);
		return true;
	}

	/** The lowest free spot over firm ground near {@code at} (within {@link #RING_FOOTING} up or down), or null. */
	private static BlockPos footing(ServerLevel level, BlockPos at) {
		if (!Loaded.made(level, at.getX(), at.getZ())) {
			return null;
		}
		for (int i = 0; i <= RING_FOOTING * 2; i++) {
			int dy = (i % 2 == 0 ? 1 : -1) * ((i + 1) / 2);
			BlockPos pos = at.above(dy);
			BlockState below = level.getBlockState(pos.below());
			if (Loaded.made(level, pos) && below.isFaceSturdy(level, pos.below(), Direction.UP) && !level.getBlockState(pos).isFaceSturdy(level, pos, Direction.UP)) {
				return pos;
			}
		}
		return null;
	}

	/** A ring comes down: each of its blocks still standing goes back to what was there ({@code force}: even in unloaded ground). */
	private static void crumble(Ring ring, boolean force) {
		List<Raised> left = new ArrayList<>();
		for (Raised r : ring.blocks()) {
			if (!force && !Loaded.made(ring.level(), r.pos())) {
				left.add(r);
				continue;
			}
			STANDING.remove(GlobalPos.of(ring.level().dimension(), r.pos()));
			if (ring.level().getBlockState(r.pos()).is(RING_BLOCK)) {
				ring.level().setBlock(r.pos(), r.was().canSurvive(ring.level(), r.pos()) ? r.was() : Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
				ring.level().sendParticles(dust(Blocks.PACKED_MUD.defaultBlockState()), r.pos().getX() + 0.5, r.pos().getY() + 0.5, r.pos().getZ() + 0.5,
					8, 0.3, 0.3, 0.3, 0.05);
			}
		}
		if (!ring.blocks().isEmpty()) {
			Raised first = ring.blocks().getFirst();
			ring.level().playSound(null, first.pos(), SoundEvents.ROOTED_DIRT_BREAK, SoundSource.PLAYERS, 1.2F, 0.7F);
		}
		if (!left.isEmpty()) {
			PENDING.add(new Ring(ring.level(), left, 0L));
		}
	}

	/**
	 * The ring's wall. Mined, it gives nothing; a block of it no spell holds crumbles by itself: it asks every {@link #RING_CHECK}
	 * ticks (a block tick, kept with the chunk, so one left behind by a crash asks again as soon as its ground loads), and on
	 * any random tick too.
	 */
	static final class RingBlock extends Block {
		RingBlock(BlockBehaviour.Properties properties) {
			super(properties);
		}

		@Override
		protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
			if (STANDING.contains(GlobalPos.of(level.dimension(), pos))) {
				level.scheduleTick(pos, this, RING_CHECK);
			} else {
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			}
		}

		@Override
		protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
			if (!STANDING.contains(GlobalPos.of(level.dimension(), pos))) {
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			}
		}
	}

	// ---- shatter stone -------------------------------------------------------------------------------------------------------

	private static boolean shatter(ServerLevel level, Player caster, float power) {
		Vec3 from = caster.getEyePosition().add(caster.getLookAngle().scale(0.7)).add(0.0, -0.25, 0.0);
		ArtFlights.fly(level, caster, from, caster.getLookAngle().scale(STONE_SPEED), STONE_DROP, STONE_FLIGHT,
			at -> {
				Fx.orb(level, at, 0.3F, COLOUR, 2);
				level.sendParticles(dust(Blocks.STONE.defaultBlockState()), at.x, at.y, at.z, 2, 0.05, 0.05, 0.05, 0.0);
			},
			(target, at) -> shards(level, caster, at, power),
			at -> shards(level, caster, at, power));
		level.playSound(null, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.STONE_HIT, SoundSource.PLAYERS, 1.0F, 0.6F);
		return true;
	}

	private static void shards(ServerLevel level, Player caster, Vec3 at, float power) {
		Fx.blast(level, at, (float) SHARDS_RADIUS * 0.7F, COLOUR);
		Fx.burst(level, at.x, at.y, at.z, COLOUR, 0.8F, 20, SHARDS_RADIUS * 0.4, SHARDS_RADIUS * 0.3, SHARDS_RADIUS * 0.4);
		level.sendParticles(dust(Blocks.STONE.defaultBlockState()), at.x, at.y, at.z, 30, 0.6, 0.6, 0.6, 0.25);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(SHARDS_RADIUS), e -> ElementArts.foe(caster, e))) {
			if (e.distanceToSqr(at) > SHARDS_RADIUS * SHARDS_RADIUS) {
				continue;
			}
			e.damageCooldownTime = 0;
			if (ElementArts.harm(level, caster, e, SHARDS_DAMAGE * power)) {
				PowersCompat.cut(e);
				if (caster instanceof ServerPlayer sp) {
					CombatArts.bleed(level, sp, e, BLEED_SECONDS);
				}
			}
		}
		level.playSound(null, at.x, at.y, at.z, SoundEvents.STONE_BREAK, SoundSource.PLAYERS, 1.4F, 0.7F);
	}

	// ---- earthquake ----------------------------------------------------------------------------------------------------------

	private static boolean quake(ServerLevel level, Player caster, float power) {
		Vec3 at = NewSpells.aim(level, caster, QUAKE_REACH);
		long now = level.getGameTime();
		UUID id = caster.getUUID();
		Quake q = new Quake(level, at, now, now + QUAKE_TICKS, power);
		QUAKES.put(id, q);
		Concentration.hold(caster, ElementArts.EARTHQUAKE, QUAKE_TICKS, () -> {
			if (QUAKES.get(id) == q) {
				QUAKES.remove(id);
			}
		});
		Fx.sigil(level, at.add(0.0, 0.05, 0.0), (float) QUAKE_START, COLOUR, 30);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_EMERGE, SoundSource.PLAYERS, 0.8F, 0.6F);
		return true;
	}

	/** One tick of a quake: false once it is over. */
	private static boolean shake(Quake q, Player caster, long now) {
		if (now >= q.until || caster.position().distanceTo(q.at) > QUAKE_LEASH) {
			return false;
		}
		double r = Math.min(QUAKE_MOST, QUAKE_START + QUAKE_GROWTH * (now - q.start) / 20.0);
		ServerLevel level = q.level;
		RandomSource random = level.getRandom();
		for (int i = 0; i < 3; i++) {
			double a = random.nextDouble() * Math.PI * 2.0, d = random.nextDouble() * r;
			Vec3 p = q.at.add(Math.cos(a) * d, 0.1, Math.sin(a) * d);
			level.sendParticles(Fx.miasma(COLOUR, 1.2F), p.x, p.y, p.z, 1, 0.2, 0.05, 0.2, 0.0);
			BlockState ground = level.getBlockState(BlockPos.containing(p).below());
			level.sendParticles(dust(ground), p.x, p.y, p.z, 2, 0.2, 0.05, 0.2, 0.05);
		}
		if ((now - q.start) % QUAKE_EVERY != 0) {
			return true;
		}
		Fx.ring(level, q.at.add(0.0, 0.05, 0.0), (float) r, COLOUR);
		PowersCompat.shakeAround(level, q.at, r + 8.0, 0.4F + (float) (r / QUAKE_MOST) * 0.6F);
		level.playSound(null, q.at.x, q.at.y, q.at.z, SoundEvents.ROOTED_DIRT_BREAK, SoundSource.PLAYERS, 1.2F, 0.4F);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(q.at, q.at).inflate(r, 3.0, r), e -> ElementArts.foe(caster, e))) {
			double dx = e.getX() - q.at.x, dz = e.getZ() - q.at.z;
			if (dx * dx + dz * dz > r * r || !e.onGround()) {
				continue;
			}
			e.damageCooldownTime = 0;
			ElementArts.harm(level, caster, e, QUAKE_DAMAGE * q.power);
			e.push((random.nextDouble() - 0.5) * QUAKE_PUSH * 2.0, 0.2, (random.nextDouble() - 0.5) * QUAKE_PUSH * 2.0);
			e.syncVelocity = true;
			e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, QUAKE_EVERY * 3, 1), caster);
		}
		return true;
	}

	// ---- the golem -----------------------------------------------------------------------------------------------------------

	private static boolean golem(ServerLevel level, Player caster, float power) {
		UUID id = caster.getUUID();
		UUID had = GOLEMS.remove(id);
		if (had != null && level.getEntity(had) instanceof EarthGolem old) {
			old.crumble();
		}
		EarthGolem golem = EarthGolem.TYPE.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (golem == null) {
			return false;
		}
		Vec3 at = Sorcery.groundNear(level, caster);
		golem.snapTo(at.x, at.y, at.z, caster.getYRot(), 0.0F);
		golem.owner(id);
		AttributeInstance health = golem.getAttribute(Attributes.MAX_HEALTH);
		if (health != null) {
			health.setBaseValue(EarthGolem.HEALTH * Math.max(0.75F, Math.min(1.5F, power)));
			golem.setHealth(golem.getMaxHealth());
		}
		level.addFreshEntity(golem);
		GOLEMS.put(id, golem.getUUID());
		UUID golemId = golem.getUUID();
		Concentration.hold(caster, ElementArts.EARTH_GOLEM, EarthGolem.LIFE, () -> {
			if (level.getEntity(golemId) instanceof EarthGolem g) {
				g.crumble();
			}
			GOLEMS.remove(id, golemId);
		});
		Fx.ring(level, at.add(0.0, 0.05, 0.0), 2.0F, COLOUR);
		level.sendParticles(dust(level.getBlockState(BlockPos.containing(at).below())), at.x, at.y + 0.5, at.z, 60, 0.6, 0.8, 0.6, 0.15);
		PowersCompat.shakeAround(level, at, 10.0, 0.6F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.IRON_GOLEM_REPAIR, SoundSource.PLAYERS, 1.2F, 0.5F);
		return true;
	}

	// ---- the tick ------------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (!PENDING.isEmpty() && server.getTickCount() % 40 == 0) {
			List<Ring> again = new ArrayList<>(PENDING);
			PENDING.clear();
			for (Ring ring : again) {
				crumble(ring, false);
			}
		}
		if (!RINGS.isEmpty() && server.getTickCount() % 10 == 0) {
			for (Iterator<Map.Entry<UUID, Ring>> it = RINGS.entrySet().iterator(); it.hasNext();) {
				Map.Entry<UUID, Ring> e = it.next();
				Ring ring = e.getValue();
				Player caster = ring.level().getPlayerByUUID(e.getKey());
				if (caster == null || !caster.isAlive() || ring.level().getGameTime() >= ring.until()) {
					it.remove();
					crumble(ring, false);
				}
			}
		}
		if (!SKINS.isEmpty() && server.getTickCount() % 20 == 0) {
			for (UUID id : new ArrayList<>(SKINS.keySet())) {
				Skin s = SKINS.get(id);
				if (s.level().getGameTime() >= s.until()) {
					endSkin(id);
				}
			}
		}
		for (Iterator<Map.Entry<UUID, Quake>> it = QUAKES.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Quake> e = it.next();
			Player caster = e.getValue().level.getPlayerByUUID(e.getKey());
			if (caster == null || !caster.isAlive() || !shake(e.getValue(), caster, e.getValue().level.getGameTime())) {
				it.remove();
			}
		}
	}
}
