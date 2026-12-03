package com.jaymoskingdoms.storm;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.disasters.Storms;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.spell_engine.api.spell.Spell;
import net.spell_engine.entity.SpellCloud;
import net.spell_engine.internals.SpellExecution;
import org.jspecify.annotations.Nullable;

/**
 * The Thunderstorm's cloud: a Spell Engine cloud (its data, timing and impacts) that floats over the ground it strikes.
 * Ported from Stormcaller's StormCloudEntity (MIT, Drehverschluss).
 * <ul>
 * <li><b>Height</b>: {@link #PREFERRED_BASE} blocks up, lower under a low roof (caves); both sides work it out the same way
 * from the blocks ({@link #cloudBase}).</li>
 * <li><b>Where it strikes</b>: a column from the ground up to the cloud instead of Spell Engine's ball round the ground
 * point, so what hovers (a blaze, a vex) is struck too ({@code mixin.spellengine.StormSpellImpactsMixin}), and at most the
 * spell's {@code max_targets} a strike ({@link MaxTargets}).</li>
 * <li><b>Fed by a storm</b> (ours): cast under one of the drifting storm fronts ({@link Storms#cover}) or in a thunderstorm
 * under open sky, it lasts {@link #FED_LIFE} times as long and strikes {@link #FED_PACE} times as often.</li>
 * <li><b>Looks</b>: a ring of lightning on the ground as it forms; the cloud and the arcs in it are drawn by the client
 * ({@code client.storm.StormCloudRenderer}), the bolt to each foe by the {@code fx_cloud_bolt} impact, and now and then a
 * bolt to the ground that harms nothing ({@link #groundBolt}).</li>
 * </ul>
 */
public class StormCloudEntity extends SpellCloud {
	public static final double PREFERRED_BASE = 5.0, MIN_BASE = 1.6, THICKNESS = 1.5;
	/** What's further below the ground point than this isn't struck. */
	private static final double COLUMN_BELOW = 1.0;
	private static final int BASE_REFRESH_TICKS = 40;
	/** A storm-fed cloud's life and pace, times a plain one's; its strikes never come closer than this (ticks). */
	static final float FED_LIFE = 1.5F, FED_PACE = 1.5F;
	static final int FASTEST = 8;
	/** How much of a storm front must be overhead to feed it. */
	static final float FED_COVER = 0.5F;
	/** Bolts to the ground that strike nothing, a tick, for a cloud of radius 4 (one every second or two), and their width. */
	static final float GROUND_BOLT_RATE = 1.0F / 35.0F, CLOUD_GROUND_BOLT = 1.2F;

	private double cachedBase = -1.0;
	private int cachedAt;
	private boolean ringSent;
	/** Pulses so far (Rolling Thunder's count) and the game tick of the last one. */
	private int pulses;
	private long lastPulseTime = -1L;
	private boolean fed;
	private Spell.Delivery.@Nullable Cloud fedData;
	/** Client: the tick its fading was first seen, -1 before. */
	public int clientDespawnStart = -1;

	public StormCloudEntity(EntityType<? extends SpellCloud> type, Level level) {
		super(type, level);
	}

	/** Its radius (Spell Engine syncs it as the box's width). */
	public float radius() {
		return getBbWidth() * 0.5F;
	}

	/** How high its base sits over its ground point, refreshed every two seconds. */
	/**
	 * This pulse's number, counting from 1: every foe struck in one game tick is struck by the same pulse. Rolling Thunder
	 * ({@code StormPerks}) doubles every third. Stormcaller's StormCloudEntity.pulse.
	 */
	public int pulse(long gameTime) {
		if (gameTime != this.lastPulseTime) {
			this.lastPulseTime = gameTime;
			this.pulses++;
		}
		return this.pulses;
	}

	public double cloudBase() {
		if (cachedBase < 0.0 || tickCount - cachedAt >= BASE_REFRESH_TICKS) {
			cachedBase = computeBase(level(), position(), radius());
			cachedAt = tickCount;
		}
		return cachedBase;
	}

	/** {@link #PREFERRED_BASE}, or lower so the cloud's body stays under a roof: looks straight up from the middle and four points round it. */
	public static double computeBase(Level level, Vec3 ground, double radius) {
		double free = PREFERRED_BASE + THICKNESS + 0.3;
		double r = radius * 0.6;
		double[][] offsets = {{0.0, 0.0}, {r, 0.0}, {-r, 0.0}, {0.0, r}, {0.0, -r}};
		for (double[] offset : offsets) {
			Vec3 from = ground.add(offset[0], 0.2, offset[1]);
			BlockPos start = BlockPos.containing(from);
			if (!level.getBlockState(start).getCollisionShape(level, start).isEmpty()) {
				continue;
			}
			BlockHitResult hit = level.clip(new ClipContext(from, from.add(0.0, free, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
				CollisionContext.empty()));
			if (hit.getType() != HitResult.Type.MISS) {
				free = Math.min(free, hit.getLocation().y - ground.y);
			}
		}
		return Math.max(MIN_BASE, Math.min(PREFERRED_BASE, free - THICKNESS));
	}

	/**
	 * One strike's targets in the column under the cloud, at most the spell's limit. {@code lookup} is Spell Engine's own
	 * search for a range (line of sight, spectators).
	 */
	public List<Entity> columnTargets(Vec3 origin, float radius, Function<Float, List<Entity>> lookup, @Nullable Holder<Spell> spell,
		@Nullable LivingEntity caster) {
		double top = cloudBase();
		float range = (float)Math.sqrt(radius * radius + (top + 1.0) * (top + 1.0)) + 0.5F;
		List<Entity> result = new ArrayList<>();
		for (Entity entity : lookup.apply(range)) {
			double dx = entity.getX() - origin.x, dz = entity.getZ() - origin.z;
			if (dx * dx + dz * dz > radius * radius) {
				continue;
			}
			double feet = entity.getY() - origin.y, head = entity.getBoundingBox().maxY - origin.y;
			if (feet < top && head > -COLUMN_BELOW) {
				result.add(entity);
			}
		}
		return MaxTargets.limit(result, caster, MaxTargets.of(spell), getRandom());
	}

	/** Whether a storm feeds a cloud cast by {@code owner}: a storm front overhead, or a thunderstorm under open sky. */
	static boolean fedAt(Level level, Entity owner) {
		return Storms.cover(level, owner.getX(), owner.getZ()) > FED_COVER
			|| level.isThundering() && level.canSeeSky(owner.blockPosition().above());
	}

	@Override
	public void onCreatedFromSpell(Identifier spellId, Spell.Delivery.Cloud cloudData, SpellExecution.ImpactContext context, float seconds,
		Spell.Modifier.Cloud modifier) {
		Entity owner = getOwner();
		this.fed = owner != null && fedAt(level(), owner);
		// the spell's own data goes on (Spell Engine finds which of its clouds this is by it)
		super.onCreatedFromSpell(spellId, cloudData, context, this.fed ? seconds * FED_LIFE : seconds, modifier);
	}

	@Override
	public Spell.Delivery.Cloud getCloudData() {
		Spell.Delivery.Cloud data = super.getCloudData();
		if (!this.fed || data == null) {
			return data;
		}
		if (this.fedData == null) {
			this.fedData = quicker(data);
		}
		return this.fedData;
	}

	/** {@code data} with its strikes {@link #FED_PACE} times as often. */
	private static Spell.Delivery.Cloud quicker(Spell.Delivery.Cloud data) {
		Spell.Delivery.Cloud copy = new Spell.Delivery.Cloud();
		copy.entity_type_id = data.entity_type_id;
		copy.spawn_ticks = data.spawn_ticks;
		copy.despawn_ticks = data.despawn_ticks;
		copy.volume = data.volume;
		copy.time_to_live_seconds = data.time_to_live_seconds;
		copy.growth = data.growth;
		copy.impact_tick_interval = Math.max(Math.min(FASTEST, data.impact_tick_interval), Math.round(data.impact_tick_interval / FED_PACE));
		copy.impact_cap = data.impact_cap;
		copy.impact = data.impact;
		copy.delay_ticks = data.delay_ticks;
		copy.placement_delay_stacks = data.placement_delay_stacks;
		copy.placement = data.placement;
		copy.additional_placements = data.additional_placements;
		copy.presence_sound = data.presence_sound;
		copy.client_data = data.client_data;
		copy.spawn = data.spawn;
		copy.despawn = data.despawn;
		return copy;
	}

	@Override
	public void tick() {
		super.tick();
		if (isRemoved()) {
			return;
		}
		if (level() instanceof ServerLevel server) {
			if (!this.ringSent) {
				this.ringSent = true;
				refreshDimensions();
				Fx.spectacle("D1", server, position(), "nextsoft01/magicthunder", 0.32F, 22); // D1
				StormFx.ring(server, position().add(0.0, 0.15, 0.0), radius());
			}
			float r = radius();
			// now and then a bolt to the ground that strikes nothing, more often from a bigger cloud
			if (isActive() && r > 0.1F && random.nextFloat() < GROUND_BOLT_RATE * Math.max(0.5F, r * r / 16.0F)) {
				groundBolt(server, r);
			}
		} else if (isDespawning() && this.clientDespawnStart < 0) {
			this.clientDespawnStart = this.tickCount;
		}
	}

	/** A bolt from the cloud's base down to the ground under a random spot of it: only seen, it harms nothing. */
	private void groundBolt(ServerLevel server, float r) {
		double angle = random.nextDouble() * Math.PI * 2.0, distance = Math.sqrt(random.nextDouble()) * r * 0.85;
		Vec3 top = position().add(Math.cos(angle) * distance, cloudBase() + 0.2, Math.sin(angle) * distance);
		BlockHitResult hit = server.clip(new ClipContext(top, new Vec3(top.x, getY() - 3.0, top.z), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY,
			CollisionContext.empty()));
		if (hit.getType() == HitResult.Type.MISS || top.y - hit.getLocation().y < 1.0) {
			return;
		}
		Vec3 end = hit.getLocation();
		StormFx.arc(server, top.add((random.nextDouble() - 0.5) * 0.8, 0.0, (random.nextDouble() - 0.5) * 0.8), end, CLOUD_GROUND_BOLT);
		StormFx.flash(server, end.add(0.0, 0.15, 0.0), 0.7F);
	}

	/** The cloud floats above its box: its renderer culls by this, so it is drawn while only the cloud is in view. */
	public AABB cullingBox() {
		AABB box = getBoundingBox();
		return new AABB(box.minX, box.minY, box.minZ, box.maxX, box.minY + PREFERRED_BASE + THICKNESS + 1.0, box.maxZ).inflate(1.5, 0.0, 1.5);
	}
}
