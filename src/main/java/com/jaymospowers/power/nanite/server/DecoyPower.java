package com.jaymospowers.power.nanite.server;

import com.jaymospowers.power.nanite.Txt;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.form.DecoyRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.mixin.MannequinAccess;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The decoy, world side: a mannequin wearing your skin, your name and copies of what you wear and hold, that runs off
 * the way you were looking (jumping up steps, turning away from walls, drops and water), drawing monsters after it.
 * While it's out you're see-through and mobs more than a few blocks away can't make you out (see DecoyRules). It
 * comes back after its time, when you press the key again, or when it's torn apart: it's gone where it stands, and
 * its cubes fly back to you (drawn by everyone's game). The copies of your things are only for show: it never drops
 * anything, and nothing of it is saved.
 */
public final class DecoyPower {
	private DecoyPower() {
	}

	/** Why a decoy came back. */
	public enum Ending {
		/** Its time was up. */
		TIME,
		/** You called it back. */
		CALLED,
		/** It was torn apart. */
		TORN,
		/** You left, died or went somewhere else: it just goes. */
		GONE
	}

	private static final class Decoy {
		final Mannequin body;
		final UUID owner;
		final int ownerId;
		final int startTick;
		float heading;
		int nextTurn;
		int stuckTicks;
		int age;

		Decoy(final Mannequin body, final ServerPlayer owner, final float heading) {
			this.body = body;
			this.owner = owner.getUUID();
			this.ownerId = owner.getId();
			this.startTick = owner.level().getServer().getTickCount();
			this.heading = heading;
			this.nextTurn = 30;
		}
	}

	/**
	 * Ticks it stays hidden as it sets off: long enough for everyone's game to hear it's a decoy (no plain mannequin
	 * for a moment), and to get a step ahead of you (so in first person it isn't seen from inside its head).
	 */
	private static final int SHOW_AFTER = 4;

	private static final Map<UUID, Decoy> DECOYS = new HashMap<>();
	/** The mannequins that are decoys (to tell one apart quickly when it's hit or dies). */
	private static final Set<UUID> BODIES = new HashSet<>();

	/** The decoy key: send one out, or call back the one that's out. */
	public static void toggle(final ServerPlayer player) {
		if (DECOYS.containsKey(player.getUUID())) {
			end(player.level().getServer(), player.getUUID(), Ending.CALLED);
			return;
		}
		final NanoState state = NanoAttachments.get(player);
		if (!state.feature(NanoFeatures.DECOY) || !DecoyRules.sendsFrom(state.form()) || !state.absorbed() || player.isSpectator() || !player.isAlive()) {
			return;
		}
		if (!NanoServer.affords(player, com.jaymospowers.power.nanite.form.EnergyRules.DECOY)) {
			return;
		}
		final ServerLevel level = player.level();
		final Mannequin body = EntityTypes.MANNEQUIN.create(level, EntitySpawnReason.TRIGGERED);
		if (body == null) {
			return;
		}
		final float yaw = player.getYRot();
		// half a step ahead of you if there's room (so it isn't born around your eyes); the room it needs is a whole
		// you-sized body, even when you're a ball or squeezed small right now. No room for one: no decoy.
		final Vec3 step = Vec3.directionFromRotation(0.0F, yaw).scale(0.6);
		final net.minecraft.world.phys.AABB standing = net.minecraft.world.entity.EntityTypes.PLAYER.getDimensions().scale(player.getScale())
			.makeBoundingBox(player.position());
		final Vec3 at;
		if (level.noCollision(player, standing.move(step))) {
			at = player.position().add(step);
		} else if (level.noCollision(player, standing)) {
			at = player.position();
		} else {
			player.sendOverlayMessage(Txt.t("decoy_power.no_room_for_a_decoy", "No room for a decoy here"));
			return;
		}
		body.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		body.setYHeadRot(yaw);
		body.setYBodyRot(yaw);
		// your skin (or the one you've copied), and the name over your head
		body.setComponent(DataComponents.PROFILE, state.mimic().orElseGet(() -> ResolvableProfile.createResolved(player.getGameProfile())));
		((MannequinAccess) body).nanotech$hideDescription(true);
		final String name = state.mimic().isPresent() && state.feature(NanoFeatures.COPY_NAME)
			? copiedName(player, state.mimic().get())
			: com.jaymospowers.core.Names.of(player).getString();
		body.setCustomName(Component.literal(name));
		body.setCustomNameVisible(true);
		body.setMainArm(player.getMainArm());
		// what you wear and hold, for show (a totem would only be used up)
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			if (slot.getType() == EquipmentSlot.Type.HUMANOID_ARMOR || slot.getType() == EquipmentSlot.Type.HAND) {
				final ItemStack stack = player.getItemBySlot(slot);
				body.setItemSlot(slot, stack.has(DataComponents.DEATH_PROTECTION) ? ItemStack.EMPTY : stack.copy());
			}
		}
		// your size too (a giant's decoy is a giant), and the stride and step that go with it
		setBase(body, net.minecraft.world.entity.ai.attributes.Attributes.SCALE, player.getScale());
		setBase(body, net.minecraft.world.entity.ai.attributes.Attributes.STEP_HEIGHT, player.maxUpStep());
		// sent out from the air (a glider, thrusters, a wall), it drops to the ground and runs on: nanites land softly
		setBase(body, net.minecraft.world.entity.ai.attributes.Attributes.FALL_DAMAGE_MULTIPLIER, 0.0);
		body.addTag(DecoyRules.TAG);
		// hidden for its first moment (see SHOW_AFTER)
		body.setInvisible(true);
		body.setAttached(NanoAttachments.DECOY_OF, player.getId());
		BODIES.add(body.getUUID()); // (before it's added: one that isn't known to be out is cleared away as it loads)
		if (!level.addFreshEntity(body)) {
			BODIES.remove(body.getUUID());
			return;
		}
		NanoServer.spend(player, com.jaymospowers.power.nanite.form.EnergyRules.DECOY);
		player.setAttached(NanoAttachments.DECOY, body.getId());
		final Decoy decoy = new Decoy(body, player, yaw);
		DECOYS.put(player.getUUID(), decoy);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), NanoSounds.DECOY_SPLIT, SoundSource.PLAYERS, 1.0F, 1.0F);
		final int drawn = lure(level, player, body, player.position(), DecoyRules.LURE);
		NaniteBody.event("[nanotech] {} sent out a decoy: drew {}", player.getName().getString(), drawn);
	}

	private static void setBase(final Mannequin body, final net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute,
		final double value) {
		final net.minecraft.world.entity.ai.attributes.AttributeInstance instance = body.getAttribute(attribute);
		if (instance != null) {
			instance.setBaseValue(value);
		}
	}

	/** Point monsters near {@code around} at the decoy: ones after you, and ones with nothing better to do. */
	private static int lure(final ServerLevel level, final ServerPlayer owner, final Mannequin body, final Vec3 around, final double range) {
		int drawn = 0;
		for (Mob mob : level.getEntitiesOfClass(Mob.class, new net.minecraft.world.phys.AABB(around, around).inflate(range), Mob::isAlive)) {
			final boolean afterYou = mob.getTargetUnchecked() == owner || mob.getBrain().isMemoryValue(MemoryModuleType.ATTACK_TARGET, owner);
			final boolean idleMonster = mob instanceof Enemy && !(mob instanceof NeutralMob) && mob.getTargetUnchecked() == null
				&& !mob.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET);
			if (!afterYou && !idleMonster || mob.getTargetUnchecked() == body) {
				continue;
			}
			if (idleMonster && !mob.hasLineOfSight(body) && mob.distanceToSqr(body) > 8.0 * 8.0) {
				continue; // a monster that hasn't seen it, off somewhere else
			}
			mob.setTarget(body);
			if (mob.getBrain().checkMemory(MemoryModuleType.ATTACK_TARGET, net.minecraft.world.entity.ai.memory.MemoryStatus.REGISTERED)) {
				mob.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, body);
			}
			drawn++;
		}
		return drawn;
	}

	/** Every tick: run each decoy on, and bring back the ones whose time is up. */
	public static void tick(final MinecraftServer server) {
		if (DECOYS.isEmpty()) {
			return;
		}
		final List<UUID> ending = new ArrayList<>();
		final List<UUID> gone = new ArrayList<>();
		for (Map.Entry<UUID, Decoy> entry : DECOYS.entrySet()) {
			final Decoy decoy = entry.getValue();
			final ServerPlayer owner = server.getPlayerList().getPlayer(entry.getKey());
			if (owner == null || !owner.isAlive() || decoy.body.isRemoved() || owner.level() != decoy.body.level()) {
				gone.add(entry.getKey());
				continue;
			}
			// (changing form doesn't bring it back: climbing or rolling away is what it buys you time for)
			final NanoState state = NanoAttachments.get(owner);
			if (!state.feature(NanoFeatures.DECOY) || owner.isSpectator()) {
				ending.add(entry.getKey());
				continue;
			}
			decoy.age++;
			if (decoy.age >= DecoyRules.TIME) {
				ending.add(entry.getKey());
				continue;
			}
			if (decoy.age == SHOW_AFTER) {
				decoy.body.setInvisible(false);
			}
			run(decoy, owner);
			if (decoy.age % 10 == 0) {
				// monsters it runs past go after it too
				lure(owner.level(), owner, decoy.body, decoy.body.position(), DecoyRules.DRAW);
			}
		}
		for (UUID owner : gone) {
			end(server, owner, Ending.GONE);
		}
		for (UUID owner : ending) {
			end(server, owner, Ending.TIME);
		}
	}

	/** Runs the decoy on: sprinting along its heading, jumping up steps, turning from walls, drops, water and lava. */
	private static void run(final Decoy decoy, final ServerPlayer owner) {
		final Mannequin body = decoy.body;
		final ServerLevel level = owner.level();
		// now and then a small change of course, so it doesn't run like it's on rails
		if (--decoy.nextTurn <= 0) {
			decoy.heading += (body.getRandom().nextFloat() - 0.5F) * 60.0F;
			decoy.nextTurn = 25 + body.getRandom().nextInt(30);
		}
		// close to you, it heads away from you
		final double awayX = body.getX() - owner.getX();
		final double awayZ = body.getZ() - owner.getZ();
		final double apart = Math.sqrt(awayX * awayX + awayZ * awayZ);
		if (apart > 0.5 && apart < 6.0) {
			final float away = (float) (Mth.atan2(-awayX, awayZ) * Mth.RAD_TO_DEG);
			decoy.heading += Mth.wrapDegrees(away - decoy.heading) * 0.08F;
		}
		// something in the way that it can't get over, or a drop, water or lava ahead: turn
		if (body.onGround() && badAhead(level, body, decoy.heading)) {
			final float left = decoy.heading - 70.0F;
			final float right = decoy.heading + 70.0F;
			final boolean leftBad = badAhead(level, body, left);
			final boolean rightBad = badAhead(level, body, right);
			if (!leftBad && (rightBad || body.getRandom().nextBoolean())) {
				decoy.heading = left;
			} else if (!rightBad) {
				decoy.heading = right;
			} else {
				decoy.heading += 180.0F;
			}
		}
		final Vec3 moved = body.getDeltaMovement();
		if (moved.horizontalDistanceSqr() < 0.01 * 0.01 && decoy.age > 6) {
			if (++decoy.stuckTicks > 8) {
				decoy.heading += 120.0F + body.getRandom().nextFloat() * 120.0F;
				decoy.stuckTicks = 0;
			}
		} else {
			decoy.stuckTicks = 0;
		}
		decoy.heading = Mth.wrapDegrees(decoy.heading);
		body.setYRot(decoy.heading);
		body.setYHeadRot(decoy.heading);
		body.setYBodyRot(decoy.heading);
		body.setSprinting(true);
		// as fast as you'd run at your size (a giant strides, a tiny you scurries)
		body.setSpeed(DecoyRules.SPEED * (float) Mth.clamp(owner.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED)
			/ 0.1, 0.5, 2.0));
		body.zza = 1.0F;
		body.xxa = 0.0F;
		body.setJumping(body.horizontalCollision && body.onGround());
	}

	/** Is the way ahead (a block and a bit along {@code heading}) a wall it can't jump, a big drop, water or lava? */
	private static boolean badAhead(final ServerLevel level, final Mannequin body, final float heading) {
		final double dx = -Mth.sin(heading * Mth.DEG_TO_RAD);
		final double dz = Mth.cos(heading * Mth.DEG_TO_RAD);
		final BlockPos feet = BlockPos.containing(body.getX() + dx * 1.2, body.getY() + 0.2, body.getZ() + dz * 1.2);
		// a wall two high (one block it can jump)
		if (solid(level, feet) && (solid(level, feet.above()) || solid(level, feet.above(2)))) {
			return true;
		}
		final BlockPos step = solid(level, feet) ? feet.above() : feet;
		if (!level.getFluidState(step).isEmpty() || !level.getFluidState(step.below()).isEmpty()) {
			return true;
		}
		// a drop of more than three blocks
		for (int down = 1; down <= 4; down++) {
			if (solid(level, step.below(down))) {
				return false;
			}
			if (!level.getFluidState(step.below(down)).isEmpty()) {
				return true;
			}
		}
		return true;
	}

	private static boolean solid(final ServerLevel level, final BlockPos pos) {
		final BlockState state = level.getBlockState(pos);
		return !state.getCollisionShape(level, pos).isEmpty();
	}

	/** Brings a decoy back: it's gone where it stands, and its cubes fly back to you. */
	public static void end(final MinecraftServer server, final UUID ownerId, final Ending ending) {
		final Decoy decoy = DECOYS.remove(ownerId);
		if (decoy == null) {
			return;
		}
		BODIES.remove(decoy.body.getUUID());
		final ServerPlayer owner = server.getPlayerList().getPlayer(ownerId);
		final Mannequin body = decoy.body;
		if (owner != null && ending != Ending.GONE && body.level() == owner.level() && !body.isRemoved()) {
			final Vec3 from = body.position().add(0.0, 1.0, 0.0);
			final NanoPayloads.DecoyBack back = new NanoPayloads.DecoyBack(decoy.ownerId, (float) from.x, (float) from.y, (float) from.z,
				ending == Ending.TORN);
			final Set<ServerPlayer> watchers = new HashSet<>(PlayerLookup.tracking(owner));
			watchers.addAll(PlayerLookup.tracking(body));
			watchers.add(owner);
			for (ServerPlayer watcher : watchers) {
				ServerPlayNetworking.send(watcher, back);
			}
			final ServerLevel level = owner.level();
			if (ending == Ending.TORN) {
				// (with the mod, the torn decoy's own cubes burst out: see DecoyStream; the game's dust only for the rest)
				final DustParticleOptions dust = new DustParticleOptions(0xB23FFF, 1.2F);
				for (ServerPlayer watcher : watchers) {
					if (!ServerPlayNetworking.canSend(watcher, NanoPayloads.DecoyBack.TYPE)) {
						level.sendParticles(watcher, dust, false, false, from.x, from.y, from.z, 30, 0.35, 0.6, 0.35, 0.02);
					}
				}
			}
			level.playSound(null, owner.getX(), owner.getY(), owner.getZ(), NanoSounds.DECOY_RETURN, SoundSource.PLAYERS, 1.0F, 1.0F);
			NaniteBody.event("[nanotech] {}'s decoy came back ({}) after {} ticks, {} blocks away", owner.getName().getString(),
				ending.name().toLowerCase(java.util.Locale.ROOT), decoy.age, String.format(java.util.Locale.ROOT, "%.1f", body.distanceTo(owner)));
		}
		if (!body.isRemoved()) {
			body.discard();
		}
		if (owner != null) {
			owner.removeAttached(NanoAttachments.DECOY);
		}
	}

	/** How many ticks this player's decoy has left before it comes back by itself (a big number if none is out). */
	public static int ticksLeft(final ServerPlayer player) {
		final Decoy decoy = DECOYS.get(player.getUUID());
		return decoy == null ? Integer.MAX_VALUE : DecoyRules.TIME - decoy.age;
	}

	/** Is this one of the decoys? */
	public static boolean isDecoy(final Entity entity) {
		return entity instanceof Mannequin && BODIES.contains(entity.getUUID());
	}

	/**
	 * A decoy can't die (that would leave a body and drop what it holds): when it would, it's torn apart instead, and
	 * goes back. Returns whether the death should go ahead.
	 */
	public static boolean allowDeath(final LivingEntity entity) {
		if (!(entity instanceof Mannequin) || !entity.entityTags().contains(DecoyRules.TAG)) {
			return true;
		}
		for (Map.Entry<UUID, Decoy> entry : DECOYS.entrySet()) {
			if (entry.getValue().body == entity) {
				end(entity.level().getServer(), entry.getKey(), Ending.TORN);
				return false;
			}
		}
		entity.discard(); // one nobody owns any more
		return false;
	}

	/** A decoy saved in a world (the game stopped while it was out) has nobody to go back to: cleared away as it loads. */
	public static void onLoad(final Entity entity) {
		if (entity instanceof Mannequin && entity.entityTags().contains(DecoyRules.TAG) && !BODIES.contains(entity.getUUID())) {
			entity.discard();
		}
	}

	/** A mob about to go after {@code target}: if it's a player whose decoy is out and who's too far off to make out, the decoy instead. */
	public static @Nullable LivingEntity redirect(final Mob mob, final @Nullable LivingEntity target) {
		if (!(target instanceof ServerPlayer player) || DECOYS.isEmpty()) {
			return target;
		}
		final Decoy decoy = DECOYS.get(player.getUUID());
		if (decoy == null || decoy.body.isRemoved() || decoy.body.level() != mob.level()) {
			return target;
		}
		if (mob.distanceToSqr(player) <= DecoyRules.SEEN_WITHIN * DecoyRules.SEEN_WITHIN) {
			return target;
		}
		return decoy.body;
	}

	/** Hooks it into the world's events. */
	/** The name a copied player goes by in play (their name over their head), else the copy's own. */
	private static String copiedName(final ServerPlayer player, final ResolvableProfile copied) {
		final java.util.UUID id = copied.partialProfile().id();
		final ServerPlayer them = id == null ? null : player.level().getServer().getPlayerList().getPlayer(id);
		return them != null ? them.getDisplayName().getString() : copied.name().orElse(com.jaymospowers.core.Names.of(player).getString());
	}

	public static void init() {
		net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> allowDeath(entity));
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> onLoad(entity));
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(DecoyPower::clear);
		// a hit on a decoy sounds like a hit on you (cubes cracking)
		net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (!blocked && taken > 0.0F && entity.isAlive() && isDecoy(entity)) {
				entity.level().playSound(null, entity.getX(), entity.getY(), entity.getZ(), NanoSounds.HIT, SoundSource.PLAYERS, 0.7F,
					0.9F + entity.getRandom().nextFloat() * 0.25F);
			}
		});
	}

	/** The game is stopping: every decoy just goes. */
	public static void clear(final MinecraftServer server) {
		for (UUID owner : new ArrayList<>(DECOYS.keySet())) {
			end(server, owner, Ending.GONE);
		}
	}
}
