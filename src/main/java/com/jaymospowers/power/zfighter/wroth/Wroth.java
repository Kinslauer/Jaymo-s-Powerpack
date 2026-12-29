package com.jaymospowers.power.zfighter.wroth;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.Stacked;
import com.jaymospowers.core.wounds.Mortality;
import com.jaymospowers.mixin.MobGoalsAccessor;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.golem.AbstractGolem;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Wroth (Andy, 2026-12-25: "an alternate overworld, introduced with very low chance by an incursion... a super hostile
 * version of the world, everything out to kill or be killed, and evil is the norm"). It's your own Overworld's double, the same
 * land from the same seed, gone to ash ({@link WrothLand}): burnt for {@link #STANDS} blocks round where the world begins, and
 * past that nothing's left standing. Its humans, its other bloods and its monsters go for each other on sight
 * ({@link WrothSides}). Its beasts are as they are anywhere, and nobody goes for them (Andy, 2026-12-26: "Wroth peaceful mobs
 * should stay peaceful").
 * <p>
 * About one falling world in twenty is the Wroth ({@code incursion.Comings}): come down on that one and this is where you are,
 * its heart where our world begins. Whoever only came down on it is out in the dark when it's over; whoever's from there stays
 * ({@link #OF_IT}).
 */
public final class Wroth {
	// ---- tuning ----
	/** Its towns and woods stand this far from where the world begins (blocks). */
	public static final int STANDS = 3000;
	/** How far off a monster or an illager goes for somebody (blocks). */
	private static final double SEES = 14.0;

	public static final ResourceKey<Level> LEVEL = ResourceKey.create(Registries.DIMENSION, JaymosPowers.id("wroth"));

	/** On a player who's from there (the Vile soul's start) or was put there by an operator: they aren't thrown out of it. */
	public static final AttachmentType<Boolean> OF_IT = AttachmentRegistry.create(JaymosPowers.id("wroth_of_it"), b -> b.persistent(Codec.BOOL).copyOnDeath());

	/** A visiting runner's way home, kept through a death there. Separate from being native and from the Future's return point. */
	public static final AttachmentType<Vec3> WORMHOLE_HOME = AttachmentRegistry.create(JaymosPowers.id("wroth_wormhole_home"),
		b -> b.persistent(Vec3.CODEC).copyOnDeath());

	/** On everyone of its holds ({@code WrothHolds}): they do their own fighting. */
	public static final String FOLK = "jaymospowers_wroth_folk";

	/** On those of other worlds who stand up to it ({@code WrothWorlds}; Kingdoms' {@code WrothFolk} has the same). */
	static final String DEFENDER = "jaymospowers_wroth_defender";

	private static final List<Entity> STALE = new ArrayList<>();
	/** The ground's height under the heart, worked out once a run. */
	private static final Map<ResourceKey<Level>, Integer> GROUND = new HashMap<>();

	private Wroth() {
	}

	public static void init() {
		ServerChunkEvents.CHUNK_LOAD.register(WrothLand::onLoad);
		net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, from, to) -> {
			if (to.dimension() == Level.OVERWORLD) {
				visited(player);
			}
		});
		// (waking somewhere else after a death isn't always a change of level)
		ServerPlayerEvents.AFTER_RESPAWN.register((old, now, alive) -> {
			if (now.level().dimension() != LEVEL) {
				visited(now);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Wroth::tick);
		WrothThings.register();
		WrothHolds.init();
		WrothBlood.init();
		WrothWays.init();
		WrothUrge.init();
		WrothTwin.init();
		WrothWorlds.init();
		WrothHunted.init();
		ServerEntityEvents.ENTITY_LOAD.register(Wroth::loaded);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			STALE.clear();
			GROUND.clear();
			WrothLand.clear();
			WrothHolds.clear();
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> WrothCommand.register(dispatcher));
	}

	private static void tick(MinecraftServer server) {
		List.copyOf(STALE).forEach(Entity::discard);
		STALE.clear();
		WrothLand.tick(server);
		WrothHolds.tick(server);
		WrothUrge.tick(server);
		WrothTwin.tick(server);
		WrothWorlds.tick(server);
		WrothHunted.tick(server);
	}

	public static @Nullable ServerLevel level(MinecraftServer server) {
		return server.getLevel(LEVEL);
	}

	/** Where the world begins, there as here (its height is our own ground's). */
	public static BlockPos middle(MinecraftServer server) {
		return server.overworld().getRespawnData().pos();
	}

	/** Whether what's at (x, z) still stands. */
	static boolean stands(MinecraftServer server, double x, double z) {
		BlockPos middle = middle(server);
		return Math.hypot(x - middle.getX(), z - middle.getZ()) < STANDS;
	}

	/** The ground's height at its middle, whether or not anybody has been there. */
	public static int ground(MinecraftServer server) {
		ServerLevel level = level(server);
		if (level == null) {
			return 64;
		}
		return GROUND.computeIfAbsent(LEVEL, key -> {
			BlockPos middle = middle(server);
			Stacked.Ground land = Stacked.ground(level, LEVEL);
			int y = land.generator().getBaseHeight(middle.getX(), middle.getZ(), Heightmap.Types.WORLD_SURFACE_WG, land.heights(), land.randomState());
			return Math.max(y, land.generator().getSeaLevel()) + land.shift();
		});
	}

	/** A visiting runner's visit is over: the way home is used up, and a bed there no longer calls them back. */
	static void visited(ServerPlayer player) {
		if (player.removeAttached(WORMHOLE_HOME) != null && !player.getAttachedOrElse(OF_IT, false)) {
			forgetBed(player);
		}
	}

	/** {@code player} no longer wakes in the Wroth: whoever can't stay would only be thrown out again each time. */
	public static void forgetBed(ServerPlayer player) {
		ServerPlayer.RespawnConfig bed = player.getRespawnConfig();
		if (bed != null && bed.respawnData().dimension() == LEVEL) {
			player.setRespawnPosition(null, false);
		}
	}

	/** Dry ground to come home to, at {@code left} or near it; where the world begins if there's only lava or the void there. */
	public static Vec3 homeGround(ServerLevel home, Vec3 left) {
		BlockPos spot = Mortality.safe(home, BlockPos.containing(left));
		if (home.getFluidState(spot).is(FluidTags.LAVA) || home.getFluidState(spot.below()).is(FluidTags.LAVA)
			|| home.getHeight(Heightmap.Types.MOTION_BLOCKING, spot.getX(), spot.getZ()) <= home.getMinY()) {
			spot = Mortality.safe(home, home.getRespawnData().pos());
		}
		return Vec3.atBottomCenterOf(spot);
	}

	/** Whether {@code player} stays there whatever hangs in our sky. */
	public static boolean stays(ServerPlayer player) {
		return player.isCreative() || player.isSpectator() || player.getAttachedOrElse(OF_IT, false) || player.hasAttached(WORMHOLE_HOME)
			|| com.jaymospowers.power.zfighter.others.WorldDoors.visiting(player);
	}

	// ---------------------------------------------------------------- who goes for whom

	private static void loaded(Entity entity, ServerLevel level) {
		if (level.dimension() != LEVEL || entity.entityTags().contains(DEFENDER)) {
			return;
		}
		if (WrothBlood.stale(entity)) {
			// (a hold's beast or captive from when the world was last saved: put out again the same way)
			STALE.add(entity);
			return;
		}
		if (entity.entityTags().contains(FOLK)) {
			// (one left standing when the world was last saved: the hold has them, and puts them out again)
			if (WrothHolds.id(entity) != null && !WrothHolds.about(entity)) {
				STALE.add(entity);
			}
			return;
		}
		if (entity instanceof AbstractVillager || entity instanceof AbstractGolem) {
			// (nobody there is a peaceable villager, nor has a golem to mind them: a hold's own people come instead)
			if (!WrothSides.follows(level, entity)) {
				STALE.add(entity);
			}
			return;
		}
		if (!(entity instanceof PathfinderMob mob) || !monster(mob) && !WrothSides.illager(mob) || entity.entityTags().contains(com.jaymospowers.power.zfighter.incursion.Landing.TAG)) {
			return;
		}
		if (!Stacked.in(entity, LEVEL)) {
			// (what lives in the realms over and under its land is as it is over and under ours)
			return;
		}
		if (WrothSides.illager(mob)) {
			// (they'd go for anybody at all: here only for the other two sides, and strangers)
			((MobGoalsAccessor) mob).jaymospowers$targets().removeAllGoals(goal -> goal instanceof NearestAttackableTargetGoal);
		}
		((MobGoalsAccessor) mob).jaymospowers$targets().addGoal(5, new NearestAttackableTargetGoal<>(mob, LivingEntity.class, 10, true, false, (target, at) -> goesFor(mob, target)));
	}

	/** Whether {@code e} is one of the monsters. */
	static boolean monster(Entity e) {
		return e instanceof Mob && !WrothSides.illager(e) && (e instanceof Enemy || e.getType().getCategory() == MobCategory.MONSTER);
	}

	/** Whether {@code e} is a beast: it does as its kind does anywhere, and neither the holds nor the monsters go for it. */
	static boolean beast(Entity e) {
		return e instanceof Mob && !monster(e) && !WrothSides.illager(e) && !(e instanceof AbstractVillager) && e.getType().getCategory() != MobCategory.MISC;
	}

	/** Whether {@code mob}, a monster or an illager, goes for {@code target}: anybody near of another side, or of none, who isn't a beast. */
	static boolean goesFor(Mob mob, LivingEntity target) {
		WrothSides.Side side = WrothSides.of(mob);
		return side != null && target.distanceToSqr(mob) < SEES * SEES && WrothSides.foes(side, target);
	}
}
