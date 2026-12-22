package com.jaymospowers.power.nanite.tock;

import com.jaymospowers.core.Loaded;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.block.NanoBlocks;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.mixin.MannequinAccess;
import com.mojang.math.Transformation;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Tock at work outside a player: the Mad Tinkerer's own swarm (Andy's nanite picks A1, A2 and A7; lines S1 to S7, R1, R3). Everything
 * here is for show or short-lived, and none of it is saved: a swarm of small amethyst cubes that hangs beside him (and is what
 * speaks Tock's lines), a shield wall that really stops things for a few seconds, a bridge laid out and drawn back, a scan
 * pulse, and a decoy of him (a mannequin drawn as nanite cubes) that runs off and draws his attackers after it.
 */
public final class TockWorks {
	/** On every display and mannequin made here: any still around after a restart is cleared away as it loads. */
	public static final String TAG = "jaymosnanites_tock_bit";
	/** Tock's speech-bubble colour (amethyst). */
	public static final int COLOR = 0xD7A6FF;
	/** The swarm: how many cubes, how big, how far to his side, how high. */
	static final int SWARM_CUBES = 5;
	static final float CUBE = 0.14F;
	static final double SIDE = 0.75, HIGH = 1.25;
	/** A decoy of him runs this fast (blocks a tick) and lasts this long (ticks). */
	static final float DECOY_SPEED = 0.3F;
	static final int DECOY_TICKS = 160;
	/** The dust everything here leaves. */
	static final ParticleOptions DUST = com.jaymospowers.core.fx.MagicFx.mote(0xB23FFF, 0.9F);

	/** A swarm beside someone: its cubes and their phases. */
	private static final class Swarm {
		final List<Display.BlockDisplay> cubes = new ArrayList<>();
		final double[] phase = new double[SWARM_CUBES];
		long seen;
		@Nullable Vec3 pinned;
	}

	private record Held(ResourceKey<Level> dimension, BlockPos pos, long until, Display.@Nullable BlockDisplay look) {
	}

	private static final class Runner {
		final Mannequin body;
		final LivingEntity of;
		final @Nullable LivingEntity from;
		float heading;
		int age;

		Runner(final Mannequin body, final LivingEntity of, final @Nullable LivingEntity from, final float heading) {
			this.body = body;
			this.of = of;
			this.from = from;
			this.heading = heading;
		}
	}

	private record Flight(List<Display.BlockDisplay> bits, long until) {
	}

	private static final Map<UUID, Swarm> SWARMS = new HashMap<>();
	private static final List<Held> HELD = new ArrayList<>();
	private static final List<Runner> RUNNERS = new ArrayList<>();
	private static final List<Flight> FLIGHTS = new ArrayList<>();

	private TockWorks() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(TockWorks::tick);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(TAG) && !known(entity)) {
				entity.discard();
			}
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (entity instanceof Mannequin && entity.entityTags().contains(TAG)) {
				// a decoy hit falls apart
				for (Runner r : RUNNERS) {
					if (r.body == entity) {
						r.age = DECOY_TICKS;
					}
				}
				return false;
			}
			return true;
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(TockWorks::clearAll);
	}

	private static boolean known(final Entity entity) {
		for (Swarm s : SWARMS.values()) {
			if (s.cubes.contains(entity)) {
				return true;
			}
		}
		for (Held h : HELD) {
			if (h.look == entity) {
				return true;
			}
		}
		for (Runner r : RUNNERS) {
			if (r.body == entity) {
				return true;
			}
		}
		for (Flight f : FLIGHTS) {
			if (f.bits.contains(entity)) {
				return true;
			}
		}
		return false;
	}

	// ---- the swarm beside him ----------------------------------------------------------------------------------------

	/**
	 * Keeps {@code host}'s swarm hanging at their side (call it every few ticks while anyone is near; it goes by itself a
	 * little after the calls stop). Returns the cube that speaks for Tock.
	 */
	public static @Nullable Entity swarm(final LivingEntity host) {
		if (!(host.level() instanceof ServerLevel level)) {
			return null;
		}
		final Swarm swarm = SWARMS.computeIfAbsent(host.getUUID(), u -> new Swarm());
		swarm.seen = level.getGameTime();
		swarm.cubes.removeIf(c -> c.isRemoved() || c.level() != level);
		while (swarm.cubes.size() < SWARM_CUBES) {
			final int i = swarm.cubes.size();
			final Display.BlockDisplay cube = cube(level, home(host, swarm, i, level.getGameTime()), CUBE, 3);
			if (cube == null) {
				return null;
			}
			swarm.phase[i] = host.getRandom().nextDouble() * Math.PI * 2.0;
			swarm.cubes.add(cube);
		}
		return swarm.cubes.get(0);
	}

	/** Has the swarm hang over {@code at} (a bench, a box) instead of beside them, until {@link #unpin}. */
	public static void pin(final LivingEntity host, final Vec3 at) {
		final Swarm swarm = SWARMS.get(host.getUUID());
		if (swarm != null) {
			swarm.pinned = at;
		}
	}

	public static void unpin(final LivingEntity host) {
		final Swarm swarm = SWARMS.get(host.getUUID());
		if (swarm != null) {
			swarm.pinned = null;
		}
	}

	private static Vec3 home(final LivingEntity host, final Swarm swarm, final int i, final long now) {
		final Vec3 centre;
		if (swarm.pinned != null) {
			centre = swarm.pinned;
		} else {
			final float yaw = host.getYRot() * Mth.DEG_TO_RAD;
			// to his right, a little ahead
			centre = host.position().add(-Mth.cos(yaw) * SIDE - Mth.sin(yaw) * 0.3, HIGH, -Mth.sin(yaw) * SIDE + Mth.cos(yaw) * 0.3);
		}
		final double t = now * 0.12 + swarm.phase[i];
		final double r = 0.22 + 0.06 * Math.sin(t * 0.7);
		return centre.add(Math.cos(t + i * 1.257) * r, Math.sin(t * 1.3 + i) * 0.12, Math.sin(t + i * 1.257) * r);
	}

	private static Display.@Nullable BlockDisplay cube(final ServerLevel level, final Vec3 at, final float size, final int glide) {
		return display(level, at, NanoBlocks.NANITE_FOAM.defaultBlockState(), size, glide);
	}

	private static Display.@Nullable BlockDisplay display(final ServerLevel level, final Vec3 at, final BlockState state, final float size, final int glide) {
		final Display.BlockDisplay d = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, level);
		if (glide > 0) {
			final CompoundTag tag = new CompoundTag();
			tag.putInt("teleport_duration", glide);
			d.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
		}
		d.setBlockState(state);
		d.setTransformation(new Transformation(new Vector3f(-size / 2.0F, 0.0F, -size / 2.0F), new Quaternionf(), new Vector3f(size), null));
		d.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		d.addTag(TAG);
		return level.addFreshEntity(d) ? d : null;
	}

	// ---- a shield wall -----------------------------------------------------------------------------------------------

	/**
	 * A nanite wall three wide and three high, {@code out} blocks from {@code host} toward {@code toward}, up for {@code ticks}:
	 * solid (things stop at it) where the space was empty, amethyst to look at. Returns how many blocks went up.
	 */
	public static int wall(final LivingEntity host, final Vec3 toward, final double out, final int ticks) {
		if (com.jaymospowers.power.nanite.unbound.Unbound.shaken(host)) {
			return 0; // (someone's Unbound close by has the nanites loose)
		}
		if (!(host.level() instanceof ServerLevel level)) {
			return 0;
		}
		Vec3 d = toward.subtract(host.position()).multiply(1.0, 0.0, 1.0);
		if (d.lengthSqr() < 1.0E-4) {
			d = Vec3.directionFromRotation(0.0F, host.getYRot());
		}
		final Direction facing = Direction.getApproximateNearest(d.x, 0.0, d.z);
		final BlockPos middle = BlockPos.containing(host.position().add(d.normalize().scale(out)));
		final long until = level.getGameTime() + ticks;
		int up = 0;
		for (int across = -1; across <= 1; across++) {
			for (int high = 0; high <= 2; high++) {
				final BlockPos pos = middle.relative(facing.getClockWise(), across).above(high);
				if (!level.getBlockState(pos).canBeReplaced() || !level.getFluidState(pos).isEmpty()) {
					continue;
				}
				// held before it's set, so its first check finds it held
				final Held held = new Held(level.dimension(), pos.immutable(), until,
					display(level, Vec3.atBottomCenterOf(pos).add(0.0, 0.03, 0.0), NanoBlocks.NANITE_FOAM.defaultBlockState(), 0.94F, 0));
				HELD.add(held);
				level.setBlock(pos, NanoBlocks.NANITE.defaultBlockState(), 3);
				level.sendParticles(DUST, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 6, 0.3, 0.3, 0.3, 0.01);
				up++;
			}
		}
		if (up > 0) {
			level.playSound(null, middle, NanoSounds.WALL_UP, SoundSource.NEUTRAL, 0.9F, 1.0F);
		}
		return up;
	}

	/** Whether a nanite block at {@code pos} is one of Tock's walls (the block keeps itself while it is). */
	public static boolean holds(final ServerLevel level, final BlockPos pos) {
		for (Held h : HELD) {
			if (h.dimension == level.dimension() && h.pos.equals(pos)) {
				return true;
			}
		}
		return false;
	}

	// ---- a bridge, a crate carried back -------------------------------------------------------------------------------

	/**
	 * A bridge of nanites laid out from {@code from} toward {@code toward}, {@code length} blocks, one slab a few ticks, then
	 * {@code carried} (a crate, say) riding back along it; the lot gone after {@code ticks}. For show.
	 */
	public static void bridge(final ServerLevel level, final Vec3 from, final Vec3 toward, final int length, final @Nullable BlockState carried, final int ticks) {
		Vec3 d = toward.subtract(from).multiply(1.0, 0.0, 1.0);
		if (d.lengthSqr() < 1.0E-4) {
			return;
		}
		d = d.normalize();
		final List<Display.BlockDisplay> bits = new ArrayList<>();
		for (int i = 1; i <= length; i++) {
			final Vec3 at = from.add(d.scale(i));
			final Display.BlockDisplay slab = display(level, at, NanoBlocks.NANITE_FOAM.defaultBlockState(), 0.9F, 0);
			if (slab != null) {
				// flat, a bridge's deck
				slab.setTransformation(new Transformation(new Vector3f(-0.45F, 0.0F, -0.45F), new Quaternionf(), new Vector3f(0.9F, 0.18F, 0.9F), null));
				bits.add(slab);
			}
		}
		if (carried != null) {
			final Display.BlockDisplay crate = display(level, from.add(d.scale(length)).add(0.0, 0.18, 0.0), carried, 0.7F, length * 4);
			if (crate != null) {
				bits.add(crate);
				// rides back to the near end
				final Vec3 back = from.add(d.scale(1.0)).add(0.0, 0.18, 0.0);
				crate.snapTo(back.x, back.y, back.z, 0.0F, 0.0F);
			}
		}
		level.playSound(null, BlockPos.containing(from), NanoSounds.WALL_UP, SoundSource.NEUTRAL, 0.7F, 1.3F);
		FLIGHTS.add(new Flight(bits, level.getGameTime() + ticks));
	}

	/** Something set down for show (a box, a test piece) that goes after {@code ticks}. */
	public static Display.@Nullable BlockDisplay prop(final ServerLevel level, final Vec3 at, final BlockState state, final float size, final int ticks) {
		final Display.BlockDisplay d = display(level, at, state, size, 0);
		if (d != null) {
			FLIGHTS.add(new Flight(List.of(d), level.getGameTime() + ticks));
		}
		return d;
	}

	/** Lights {@code display} amethyst for a moment, as a scan pulse runs over it. */
	public static void light(final Display display) {
		display.setGlowingTag(true);
		display.setGlowColorOverride(0xB23FFF);
	}

	// ---- a scan pulse ------------------------------------------------------------------------------------------------

	/** An amethyst ring running out from {@code at}, {@code radius} blocks. */
	public static void pulse(final ServerLevel level, final Vec3 at, final double radius) {
		com.jaymospowers.core.fx.MagicFx.ring(level, at.add(0.0, 0.2, 0.0), (float) radius, 0xB23FFF);
		level.playSound(null, BlockPos.containing(at), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.NEUTRAL, 0.8F, 1.4F);
	}

	// ---- a decoy -----------------------------------------------------------------------------------------------------

	/**
	 * A decoy of {@code of}: a mannequin with their name and what they hold, drawn as nanite cubes, running off away from
	 * {@code from}; whatever was after them goes after it. It falls apart when hit or after a while.
	 */
	public static boolean decoy(final LivingEntity of, final @Nullable LivingEntity from) {
		if (com.jaymospowers.power.nanite.unbound.Unbound.shaken(of)) {
			return false; // (someone's Unbound close by has the nanites loose)
		}
		if (!(of.level() instanceof ServerLevel level)) {
			return false;
		}
		final Mannequin body = EntityTypes.MANNEQUIN.create(level, EntitySpawnReason.TRIGGERED);
		if (body == null) {
			return false;
		}
		float heading = of.getYRot();
		if (from != null) {
			heading = (float) (Mth.atan2(-(of.getX() - from.getX()), of.getZ() - from.getZ()) * Mth.RAD_TO_DEG);
		}
		body.snapTo(of.getX(), of.getY(), of.getZ(), heading, 0.0F);
		((MannequinAccess) body).nanotech$hideDescription(true);
		body.setCustomName(of.getDisplayName().copy());
		body.setCustomNameVisible(true);
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST}) {
			final ItemStack stack = of.getItemBySlot(slot);
			body.setItemSlot(slot, stack.copy());
		}
		// drawn as nanite cubes for as long as it lasts (an NPC's decoy: no player's skin to fill in as)
		body.setAttached(NanoAttachments.DECOY_OF, -1);
		body.addTag(TAG);
		final Runner runner = new Runner(body, of, from, heading);
		RUNNERS.add(runner);
		if (!level.addFreshEntity(body)) {
			RUNNERS.remove(runner);
			return false;
		}
		level.playSound(null, of.getX(), of.getY(), of.getZ(), NanoSounds.DECOY_SPLIT, SoundSource.NEUTRAL, 1.0F, 1.0F);
		lure(level, runner);
		return true;
	}

	private static void lure(final ServerLevel level, final Runner runner) {
		for (Mob mob : level.getEntitiesOfClass(Mob.class, runner.of.getBoundingBox().inflate(16.0), Mob::isAlive)) {
			if (mob.getTargetUnchecked() == runner.of || mob.getBrain().isMemoryValue(MemoryModuleType.ATTACK_TARGET, runner.of)) {
				mob.setTarget(runner.body);
				if (mob.getBrain().checkMemory(MemoryModuleType.ATTACK_TARGET, net.minecraft.world.entity.ai.memory.MemoryStatus.REGISTERED)) {
					mob.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, runner.body);
				}
			}
		}
	}

	// ---- every tick --------------------------------------------------------------------------------------------------

	private static void tick(final MinecraftServer server) {
		final long now = server.overworld().getGameTime();
		// swarms: drift round their host; gone a while after nobody keeps them
		for (Iterator<Map.Entry<UUID, Swarm>> it = SWARMS.entrySet().iterator(); it.hasNext();) {
			final Map.Entry<UUID, Swarm> e = it.next();
			final Swarm swarm = e.getValue();
			Entity host = null;
			for (Display.BlockDisplay c : swarm.cubes) {
				if (!c.isRemoved() && c.level() instanceof ServerLevel l) {
					host = l.getEntity(e.getKey());
					break;
				}
			}
			if (!(host instanceof LivingEntity living) || !living.isAlive() || now - swarm.seen > 60) {
				swarm.cubes.forEach(Entity::discard);
				it.remove();
				continue;
			}
			if (now % 2 == 0) {
				for (int i = 0; i < swarm.cubes.size(); i++) {
					final Vec3 at = home(living, swarm, i, now);
					swarm.cubes.get(i).teleportTo(at.x, at.y, at.z);
				}
			}
			if (now % 20 == 0) {
				final Vec3 at = swarm.cubes.get(0).position();
				((ServerLevel) living.level()).sendParticles(DUST, at.x, at.y, at.z, 2, 0.2, 0.15, 0.2, 0.0);
			}
		}
		// walls: down when their time's up
		for (Iterator<Held> it = HELD.iterator(); it.hasNext();) {
			final Held h = it.next();
			if (now < h.until) {
				continue;
			}
			final ServerLevel level = server.getLevel(h.dimension);
			if (level != null && level.isLoaded(h.pos) && !Loaded.made(level, h.pos)) {
				continue; // (its chunk is still being loaded: it comes down next tick)
			}
			it.remove();
			if (level != null && Loaded.made(level, h.pos) && level.getBlockState(h.pos).is(NanoBlocks.NANITE)) {
				level.removeBlock(h.pos, false);
				level.sendParticles(DUST, h.pos.getX() + 0.5, h.pos.getY() + 0.5, h.pos.getZ() + 0.5, 5, 0.3, 0.3, 0.3, 0.01);
			}
			if (h.look != null) {
				h.look.discard();
			}
		}
		// bridges and props
		for (Iterator<Flight> it = FLIGHTS.iterator(); it.hasNext();) {
			final Flight f = it.next();
			if (now >= f.until) {
				f.bits.forEach(Entity::discard);
				it.remove();
			}
		}
		// decoys
		for (Iterator<Runner> it = RUNNERS.iterator(); it.hasNext();) {
			final Runner r = it.next();
			r.age++;
			if (r.age >= DECOY_TICKS || r.body.isRemoved() || !r.of.isAlive()) {
				if (!r.body.isRemoved() && r.body.level() instanceof ServerLevel level) {
					level.sendParticles(DUST, r.body.getX(), r.body.getY(1.0), r.body.getZ(), 30, 0.35, 0.6, 0.35, 0.02);
					level.playSound(null, r.body.getX(), r.body.getY(), r.body.getZ(), NanoSounds.DECOY_RETURN, SoundSource.NEUTRAL, 1.0F, 1.0F);
				}
				r.body.discard();
				it.remove();
				continue;
			}
			run(r);
			if (r.age % 10 == 0 && r.body.level() instanceof ServerLevel level) {
				lure(level, r);
			}
		}
	}

	private static void run(final Runner r) {
		final Mannequin body = r.body;
		if (r.age % 30 == 0) {
			r.heading += (body.getRandom().nextFloat() - 0.5F) * 50.0F;
		}
		if (r.from != null && r.from.isAlive()) {
			final float away = (float) (Mth.atan2(-(body.getX() - r.from.getX()), body.getZ() - r.from.getZ()) * Mth.RAD_TO_DEG);
			r.heading += Mth.wrapDegrees(away - r.heading) * 0.1F;
		}
		if (body.horizontalCollision && body.onGround() && r.age % 8 == 0) {
			r.heading += 90.0F;
		}
		r.heading = Mth.wrapDegrees(r.heading);
		body.setYRot(r.heading);
		body.setYHeadRot(r.heading);
		body.setYBodyRot(r.heading);
		body.setSprinting(true);
		body.setSpeed(DECOY_SPEED);
		body.zza = 1.0F;
		body.xxa = 0.0F;
		body.setJumping(body.horizontalCollision && body.onGround());
	}

	private static void clearAll(final MinecraftServer server) {
		for (Swarm s : SWARMS.values()) {
			s.cubes.forEach(Entity::discard);
		}
		SWARMS.clear();
		for (Held h : HELD) {
			final ServerLevel level = server.getLevel(h.dimension);
			if (level != null && level.isLoaded(h.pos) && level.getBlockState(h.pos).is(NanoBlocks.NANITE)) {
				level.removeBlock(h.pos, false);
			}
			if (h.look != null) {
				h.look.discard();
			}
		}
		HELD.clear();
		RUNNERS.forEach(r -> r.body.discard());
		RUNNERS.clear();
		FLIGHTS.forEach(f -> f.bits.forEach(Entity::discard));
		FLIGHTS.clear();
	}

	/** Words in Tock's voice, as heard in the world (a speech bubble's text). */
	public static Component words(final String key) {
		return Component.translatable("tock.jaymosnanites." + key);
	}
}
