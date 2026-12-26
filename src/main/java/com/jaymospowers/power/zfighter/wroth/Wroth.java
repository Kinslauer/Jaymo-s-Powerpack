package com.jaymospowers.power.zfighter.wroth;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.mixin.MobGoalsAccessor;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.golem.AbstractGolem;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * The Wroth (Andy, 2026-12-25: "an alternate overworld, introduced with very low chance by an incursion... a super hostile
 * version of the world, everything out to kill or be killed, and evil is the norm"). It's your own Overworld's double, the same
 * land from the same seed, gone to ash ({@link WrothLand}): burnt for {@link #STANDS} blocks round where the world begins, and
 * past that nothing's left standing. Everything alive there goes for everything else on sight, the beasts too.
 * <p>
 * About one falling world in twenty is the Wroth ({@code incursion.Comings}): come down on that one and this is where you are,
 * its heart where our world begins. Whoever only came down on it is out in the dark when it's over; whoever's from there stays
 * ({@link #OF_IT}).
 */
public final class Wroth {
	// ---- tuning ----
	/** Its towns and woods stand this far from where the world begins (blocks). */
	public static final int STANDS = 3000;
	/** A beast's bite by its size (damage a block of height), how far off it goes for something, and how often it bites (ticks). */
	private static final float BITE = 2.4F;
	private static final double SEES = 14.0;
	private static final int BITES_EVERY = 20;

	public static final ResourceKey<Level> LEVEL = ResourceKey.create(Registries.DIMENSION, JaymosPowers.id("wroth"));

	/** On a player who's from there (the Vile soul's start) or was put there by an operator: they aren't thrown out of it. */
	public static final AttachmentType<Boolean> OF_IT = AttachmentRegistry.create(JaymosPowers.id("wroth_of_it"), b -> b.persistent(Codec.BOOL).copyOnDeath());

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
		ServerTickEvents.END_SERVER_TICK.register(Wroth::tick);
		WrothHolds.init();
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
			int y = level.getChunkSource().getGenerator().getBaseHeight(middle.getX(), middle.getZ(), Heightmap.Types.WORLD_SURFACE_WG, level, level.getChunkSource().randomState());
			return Math.max(y, level.getSeaLevel());
		});
	}

	/** Whether {@code player} stays there whatever hangs in our sky. */
	public static boolean stays(ServerPlayer player) {
		return player.isCreative() || player.isSpectator() || player.getAttachedOrElse(OF_IT, false);
	}

	// ---------------------------------------------------------------- everything goes for everything

	private static void loaded(Entity entity, ServerLevel level) {
		if (level.dimension() != LEVEL || entity.entityTags().contains(DEFENDER)) {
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
			STALE.add(entity);
			return;
		}
		if (!(entity instanceof PathfinderMob mob) || entity.entityTags().contains(com.jaymospowers.power.zfighter.incursion.Landing.TAG)) {
			return;
		}
		MobGoalsAccessor goals = (MobGoalsAccessor) mob;
		goals.jaymospowers$targets().addGoal(5, new NearestAttackableTargetGoal<>(mob, LivingEntity.class, 10, true, false, (target, at) -> goesFor(mob, target)));
		if (!(mob instanceof Enemy)) {
			goals.jaymospowers$goals().addGoal(0, new Rend(mob));
		}
	}

	/** Whether {@code mob} goes for {@code target}: anything near that isn't its own kind. */
	static boolean goesFor(Mob mob, LivingEntity target) {
		return target.isAlive() && target.getType() != mob.getType() && target.distanceToSqr(mob) < SEES * SEES
			&& !(target instanceof Player player && (player.isCreative() || player.isSpectator()));
	}

	/** A beast with nothing of its own to fight with runs at what it's after and bites. */
	private static final class Rend extends Goal {
		private final PathfinderMob mob;
		private int next;

		Rend(PathfinderMob mob) {
			this.mob = mob;
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			LivingEntity target = this.mob.getTarget();
			return target != null && target.isAlive();
		}

		@Override
		public void stop() {
			this.mob.getNavigation().stop();
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			LivingEntity target = this.mob.getTarget();
			if (target == null || !(this.mob.level() instanceof ServerLevel level)) {
				return;
			}
			this.mob.getLookControl().setLookAt(target, 30.0F, 30.0F);
			if (this.mob.tickCount % 10 == 0) {
				this.mob.getNavigation().moveTo(target, 1.5);
			}
			double reach = this.mob.getBbWidth() * 1.5 + target.getBbWidth();
			if (this.mob.tickCount >= this.next && this.mob.distanceToSqr(target) < reach * reach + 1.0) {
				this.next = this.mob.tickCount + BITES_EVERY;
				this.mob.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				target.hurtServer(level, this.mob.damageSources().mobAttack(this.mob), Math.max(1.0F, this.mob.getBbHeight() * BITE));
			}
		}
	}
}
