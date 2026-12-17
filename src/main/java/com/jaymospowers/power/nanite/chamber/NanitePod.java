package com.jaymospowers.power.nanite.chamber;

import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The pod (Andy's nanite suit picks a1, a2, f9): a resting swarm called out of its Nanite Chamber, from the power wheel's pod page
 * or by asking Tock. A gunmetal pod launches from the chamber and flies to you, about a block a tick, and docks on your back: the
 * swarm is in you again. Over land nobody has loaded it flies unseen at the same pace and shows where the land is loaded again.
 *
 * <p>It can be sent to someone else instead: aim at a friend (another player, or a villager who trusts you) and it pours a
 * sealed helmet and chest on them ({@link LentSuit}) that stay until you call it back, when it comes off them and flies to you.
 *
 * <p>Docking, its booster and shell break off and crumble into dust as they fall (a2): nothing to pick up.
 */
public final class NanitePod {
	private NanitePod() {
	}

	/** How fast it flies (blocks a tick), how near counts as docked (blocks), and the longest a flight may last (ticks). */
	static final double SPEED = 1.0, DOCK = 0.9;
	static final int LONGEST = 20 * 60 * 3;
	/** How far you can aim it at a friend (blocks), and how far off the line of your aim they may stand (degrees). */
	static final double AIM = 48.0, AIM_CONE = 7.0;
	/** Called back from a friend who isn't anywhere loaded, it comes down out of the sky this far above you (blocks). */
	static final double FROM_SKY = 40.0;
	/** Marks its display, so one left by a stop is cleared away when it loads. */
	static final String TAG = "jaymosnanites_pod";

	/** One pod in the air: whose swarm, where it is, who it's flying to (its owner, or a friend). */
	private static final class Flight {
		final UUID owner;
		final ResourceKey<Level> dimension;
		final UUID target;
		final boolean toOwner;
		Vec3 at;
		int age;
		Display.@Nullable ItemDisplay look;

		Flight(final UUID owner, final ResourceKey<Level> dimension, final Vec3 at, final UUID target, final boolean toOwner) {
			this.owner = owner;
			this.dimension = dimension;
			this.at = at;
			this.target = target;
			this.toOwner = toOwner;
		}
	}

	private static final Map<UUID, Flight> FLIGHTS = new HashMap<>();

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(NanitePod::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (Flight flight : FLIGHTS.values()) {
				if (flight.look != null) {
					flight.look.discard();
				}
			}
			FLIGHTS.clear();
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Display.ItemDisplay && entity.entityTags().contains(TAG) && !mine(entity)) {
				entity.discard();
			}
		});
	}

	private static boolean mine(final Entity display) {
		for (Flight flight : FLIGHTS.values()) {
			if (flight.look == display) {
				return true;
			}
		}
		return false;
	}

	/** Whether {@code owner}'s pod is in the air now. */
	static boolean flying(final UUID owner) {
		return FLIGHTS.containsKey(owner);
	}

	// ---- orders ------------------------------------------------------------------------------------------------------------

	/** The wheel's (or Tock's) "call the pod": out of its chamber to you; or, lent to a friend, back off them to you. */
	public static boolean call(final ServerPlayer owner) {
		final NaniteChamber.Home home = NaniteChamber.home(owner.level().getServer(), owner.getUUID());
		if (home == null) {
			owner.sendOverlayMessage(Txt.t("pod.none", "Your swarm isn't resting in a chamber"));
			return false;
		}
		if (home.where() == NaniteChamber.LENT) {
			return recall(owner);
		}
		if (home.where() != NaniteChamber.HOME) {
			owner.sendOverlayMessage(Txt.t("pod.on_its_way", "The pod is on its way"));
			return false;
		}
		return launch(owner, home, owner, true);
	}

	/** The wheel's "send it to them": out of its chamber to the friend {@code owner} aims at. */
	public static boolean send(final ServerPlayer owner) {
		final NaniteChamber.Home home = NaniteChamber.home(owner.level().getServer(), owner.getUUID());
		if (home == null || home.where() != NaniteChamber.HOME) {
			owner.sendOverlayMessage(home == null ? Txt.t("pod.none", "Your swarm isn't resting in a chamber")
				: Txt.t("pod.busy", "Your swarm is out already"));
			return false;
		}
		final LivingEntity friend = aimed(owner);
		if (friend == null) {
			owner.sendOverlayMessage(Txt.t("pod.no_friend", "Aim at a friend: another player, or a villager who trusts you"));
			return false;
		}
		return launch(owner, home, friend, false);
	}

	/** Lent to a friend: it comes off them and flies to {@code owner}. */
	public static boolean recall(final ServerPlayer owner) {
		final MinecraftServer server = owner.level().getServer();
		final NaniteChamber.Home home = NaniteChamber.home(server, owner.getUUID());
		if (home == null || home.where() != NaniteChamber.LENT) {
			return false;
		}
		final LivingEntity friend = home.friend().map(id -> find(server, id)).orElse(null);
		Vec3 from;
		if (friend != null && friend.level() == owner.level()) {
			LentSuit.strip(friend);
			from = friend.position().add(0.0, friend.getBbHeight() * 0.7, 0.0);
		} else {
			// (a friend gone off somewhere unloaded or another world: the suit comes off them when they're next about, see LentSuit)
			if (friend != null) {
				LentSuit.strip(friend);
			}
			from = owner.position().add(0.0, FROM_SKY, 0.0);
		}
		NaniteChamber.put(server, owner.getUUID(), home.where(NaniteChamber.FLYING, Optional.empty()));
		FLIGHTS.put(owner.getUUID(), new Flight(owner.getUUID(), owner.level().dimension(), from, owner.getUUID(), true));
		owner.sendOverlayMessage(Txt.t("pod.recalled", "Your swarm leaves them and flies back to you"));
		return true;
	}

	private static boolean launch(final ServerPlayer owner, final NaniteChamber.Home home, final LivingEntity to, final boolean toOwner) {
		final MinecraftServer server = owner.level().getServer();
		if (home.dimension() != to.level().dimension()) {
			owner.sendOverlayMessage(Txt.t("pod.other_world", "Your chamber is in another world: the pod can't reach you here"));
			return false;
		}
		if (toOwner && NanoAttachments.get(owner).absorbed()) {
			owner.sendOverlayMessage(Txt.t("chamber.full_already", "There's a swarm in you already"));
			return false;
		}
		final ServerLevel level = server.getLevel(home.dimension());
		final Vec3 from = Vec3.atBottomCenterOf(home.pos()).add(0.0, 1.0, 0.0);
		if (level != null && com.jaymospowers.core.Loaded.made(level, home.pos())) {
			NaniteChamber.setFull(level, home.pos(), false);
			NaniteChamber.stream(level, to, Vec3.atCenterOf(home.pos()), false);
			level.playSound(null, home.pos(), NanoSounds.THRUST_START, SoundSource.BLOCKS, 1.0F, 0.8F);
		}
		NaniteChamber.put(server, owner.getUUID(), home.where(NaniteChamber.FLYING, Optional.empty()));
		FLIGHTS.put(owner.getUUID(), new Flight(owner.getUUID(), home.dimension(), from, to.getUUID(), toOwner));
		owner.sendOverlayMessage(toOwner ? Txt.t("pod.launched", "The pod launches from your chamber (%s blocks off)", Math.round(Math.sqrt(home.pos().distSqr(owner.blockPosition()))))
			: Txt.t("pod.sent", "The pod launches for %s", to.getDisplayName()));
		NaniteBody.event("[nanotech] {}'s pod launched for {}", owner.getScoreboardName(), to.getScoreboardName());
		return true;
	}

	// ---- in the air --------------------------------------------------------------------------------------------------------

	private static void tick(final MinecraftServer server) {
		if (FLIGHTS.isEmpty()) {
			return;
		}
		for (Iterator<Flight> it = FLIGHTS.values().iterator(); it.hasNext();) {
			final Flight flight = it.next();
			if (step(server, flight)) {
				if (flight.look != null) {
					flight.look.discard();
				}
				it.remove();
			}
		}
	}

	/** One tick of a flight: true once it's over (docked, or gone home). */
	private static boolean step(final MinecraftServer server, final Flight flight) {
		final ServerLevel level = server.getLevel(flight.dimension);
		final NaniteChamber.Home home = NaniteChamber.home(server, flight.owner);
		if (level == null || home == null) {
			return true;
		}
		final LivingEntity target = find(server, flight.target);
		flight.age++;
		if (target == null || !target.isAlive() || target.level() != level || flight.age > LONGEST && !flight.toOwner) {
			// nobody there to dock on: home it goes
			NaniteChamber.rest(server, flight.owner, home);
			return true;
		}
		// it docks between their shoulders
		final float yaw = target.getYRot() * Mth.DEG_TO_RAD;
		final Vec3 back = target.position().add(Mth.sin(yaw) * 0.35, target.getBbHeight() * 0.72, -Mth.cos(yaw) * 0.35);
		final Vec3 to = back.subtract(flight.at);
		final double distance = to.length();
		if (distance <= DOCK || flight.age > LONGEST) {
			dock(server, level, flight, home, target);
			return true;
		}
		flight.at = flight.at.add(to.scale(Math.min(SPEED, distance) / distance));
		final BlockPos at = BlockPos.containing(flight.at);
		if (level.isPositionEntityTicking(at)) {
			if (flight.look == null || flight.look.isRemoved()) {
				flight.look = display(level, flight.at);
			}
			if (flight.look != null) {
				flight.look.teleportTo(flight.at.x, flight.at.y, flight.at.z);
				flight.look.setYRot((float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F);
				flight.look.setXRot((float) -(Mth.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z)) * Mth.RAD_TO_DEG));
			}
			// the booster's trail
			final Vec3 tail = flight.at.subtract(to.scale(0.4 / distance));
			level.sendParticles(ParticleTypes.SMOKE, tail.x, tail.y, tail.z, 1, 0.03, 0.03, 0.03, 0.0);
			if (flight.age % 3 == 0) {
				level.sendParticles(ParticleTypes.ELECTRIC_SPARK, tail.x, tail.y, tail.z, 1, 0.02, 0.02, 0.02, 0.0);
			}
			if (flight.age % 20 == 0) {
				level.playSound(null, flight.at.x, flight.at.y, flight.at.z, NanoSounds.THRUST_LOOP, SoundSource.PLAYERS, 0.6F, 1.2F);
			}
		} else if (flight.look != null) {
			// over land nobody has loaded: on it flies, unseen
			flight.look.discard();
			flight.look = null;
		}
		return false;
	}

	/** Docked: the shell and booster crumble away, and the swarm goes into its owner, or pours a suit on the friend. */
	private static void dock(final MinecraftServer server, final ServerLevel level, final Flight flight, final NaniteChamber.Home home, final LivingEntity target) {
		crumble(level, flight.at);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), NanoSounds.SUIT_UP, SoundSource.PLAYERS, 1.0F, 0.9F);
		if (flight.toOwner && target instanceof ServerPlayer owner) {
			NaniteChamber.stream(level, owner, flight.at, false);
			if (!NaniteChamber.takeBack(owner, home, flight.at, true)) {
				NaniteChamber.rest(server, flight.owner, home);
			}
			return;
		}
		if (LentSuit.lend(target, flight.owner)) {
			NaniteChamber.put(server, flight.owner, home.where(NaniteChamber.LENT, Optional.of(target.getUUID())));
			final ServerPlayer owner = server.getPlayerList().getPlayer(flight.owner);
			if (owner != null) {
				owner.sendOverlayMessage(Txt.t("pod.on_friend", "Your swarm is on %s: sealed, and it'll catch their falls", target.getDisplayName()));
			}
		} else {
			NaniteChamber.rest(server, flight.owner, home);
		}
	}

	/** The booster and shell breaking off as it docks, falling away as nanite dust (a2): nothing left to pick up. */
	static void crumble(final ServerLevel level, final Vec3 at) {
		level.sendParticles(new BlockParticleOption(ParticleTypes.FALLING_DUST, Blocks.NETHERITE_BLOCK.defaultBlockState()), at.x, at.y, at.z,
			14, 0.25, 0.2, 0.25, 0.0);
		level.sendParticles(new BlockParticleOption(ParticleTypes.FALLING_DUST, Blocks.AMETHYST_BLOCK.defaultBlockState()), at.x, at.y, at.z,
			8, 0.2, 0.15, 0.2, 0.0);
		level.sendParticles(ParticleTypes.SMOKE, at.x, at.y, at.z, 4, 0.15, 0.1, 0.15, 0.01);
		level.playSound(null, at.x, at.y, at.z, NanoSounds.SCATTER, SoundSource.PLAYERS, 0.6F, 1.4F);
	}

	private static Display.@Nullable ItemDisplay display(final ServerLevel level, final Vec3 at) {
		final Display.ItemDisplay d = new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY, level);
		final CompoundTag tag = new CompoundTag();
		tag.putInt("teleport_duration", 1);
		d.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
		d.setItemStack(new ItemStack(Chambers.POD));
		d.setItemTransform(ItemDisplayContext.FIXED);
		d.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		d.addTag(TAG);
		return level.addFreshEntity(d) ? d : null;
	}

	// ---- who ---------------------------------------------------------------------------------------------------------------

	/** The living thing with this id, in any loaded world (a player wherever they are). */
	static @Nullable LivingEntity find(final MinecraftServer server, final UUID id) {
		final ServerPlayer player = server.getPlayerList().getPlayer(id);
		if (player != null) {
			return player;
		}
		for (ServerLevel level : server.getAllLevels()) {
			if (level.getEntity(id) instanceof LivingEntity living) {
				return living;
			}
		}
		return null;
	}

	/** The friend {@code owner} aims at, near the line of their look and in sight: another player, or a villager who trusts them. */
	static @Nullable LivingEntity aimed(final ServerPlayer owner) {
		final Vec3 eye = owner.getEyePosition();
		final Vec3 look = owner.getLookAngle();
		final AABB along = owner.getBoundingBox().expandTowards(look.scale(AIM)).inflate(2.0);
		final double cone = Math.cos(Math.toRadians(AIM_CONE));
		LivingEntity best = null;
		double bestDot = cone;
		for (LivingEntity e : owner.level().getEntitiesOfClass(LivingEntity.class, along, e -> e != owner && e.isAlive() && friend(owner, e))) {
			final Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
			final double length = to.length();
			if (length > AIM || length < 1.0E-3) {
				continue;
			}
			final double dot = to.scale(1.0 / length).dot(look);
			if (dot > bestDot && owner.hasLineOfSight(e)) {
				bestDot = dot;
				best = e;
			}
		}
		return best;
	}

	/** Whom a pod may suit up: another player, or a villager on good terms with {@code owner}. */
	static boolean friend(final ServerPlayer owner, final LivingEntity e) {
		if (e instanceof ServerPlayer other) {
			return !other.isSpectator() && !NanoAttachments.get(other).absorbed() && !LentSuit.wearing(other);
		}
		return e instanceof Villager villager && !villager.isBaby() && !LentSuit.wearing(villager)
			&& com.jaymospowers.power.zfighter.ZFighterVillagerFusion.trusts(villager, owner);
	}
}
