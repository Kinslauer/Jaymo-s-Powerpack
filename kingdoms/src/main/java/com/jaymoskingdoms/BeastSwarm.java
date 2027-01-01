package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.player.skills.Classes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Druid's swarm (Andy's pick from Integrated Superheroes, our own code): a rite that calls {@link #COUNT} small beasts
 * of the wild (rabbits and foxes) out of the brush for {@link #TICKS}. They do as they're told. Say the rite again while
 * they're out and the order moves on, round the four:
 * <ul>
 * <li><b>Defend:</b> they keep at your heels and go for whatever hurts you, whatever you strike, and any hostile thing that
 * comes close, nipping for {@link #BITE} a bite.</li>
 * <li><b>Forage:</b> they spread out about you and now and then one brings back something found in the brush.</li>
 * <li><b>Gnaw:</b> they go to the wood, leaves or wool where you look and chew it away, a block at a time (where you may
 * break it).</li>
 * <li><b>Stay:</b> they sit where they are.</li>
 * </ul>
 * Said while sneaking, it sends them back to the wild. They can be hurt and killed, drop nothing, and scatter when the rite
 * runs out, when you're downed or gone, or when the server stops.
 */
public final class BeastSwarm {
	public static final String SPELL = "beast_swarm";
	static final String TAG = "jaymoskingdoms_beast_swarm";
	/** How many come, for how long (ticks), how far from you they come out (blocks). */
	static final int COUNT = 5, TICKS = 20 * 60 * 3;
	/** After they scatter, how long before the wild answers again (ticks). The rite itself waits only a moment, for orders. */
	static final int AGAIN = 20 * 60;
	static final double OUT = 4.0;
	/** Defending: how far they look for trouble (blocks), their bite, how often each bites (ticks), and their reach. */
	static final double GUARD = 10.0, REACH = 1.6;
	static final float BITE = 2.0F;
	static final int BITE_EVERY = 20;
	/** Foraging: how far they spread (blocks), and how often one brings something back (ticks). */
	static final double FORAGE = 10.0;
	static final int FIND_EVERY = 20 * 25;
	/** Gnawing: how far you may point them (blocks), how far round that spot they chew (blocks), and ticks a block. */
	static final double GNAW_REACH = 16.0;
	static final int GNAW_ROUND = 2, GNAW_TICKS = 60;
	static final int GREEN = 0x7BC96A;

	/** The orders, in the round the rite moves them on. */
	enum Order {
		DEFEND, FORAGE, GNAW, STAY;

		Order next() {
			return values()[(ordinal() + 1) % values().length];
		}

		String key() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	private static final class Swarm {
		final List<Mob> beasts = new ArrayList<>();
		final Map<Mob, Long> bitAt = new HashMap<>();
		Order order = Order.DEFEND;
		long until;
		long foundAt;
		@Nullable BlockPos gnawAt;
		@Nullable BlockPos chewing;
		long chewFrom;
	}

	private static final Map<UUID, Swarm> SWARMS = new HashMap<>();
	/** When each Druid's swarm scattered. Not saved. */
	private static final Map<UUID, Long> SCATTERED = new HashMap<>();
	private static final Item[] FINDS = {Items.SWEET_BERRIES, Items.BROWN_MUSHROOM, Items.RED_MUSHROOM, Items.WHEAT_SEEDS, Items.CARROT, Items.APPLE,
		Items.BONE, Items.STICK, Items.FEATHER, Items.RABBIT_HIDE};

	private BeastSwarm() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(BeastSwarm::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (Swarm swarm : SWARMS.values()) {
				swarm.beasts.forEach(Mob::discard);
			}
			SWARMS.clear();
			SCATTERED.clear();
		});
		// (left over from before the server stopped)
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob mob && mob.entityTags().contains(TAG) && SWARMS.values().stream().noneMatch(s -> s.beasts.contains(mob))) {
				mob.discard();
			}
		});
	}

	/** One of a Druid's swarm. */
	public static boolean is(@Nullable LivingEntity entity) {
		return entity != null && entity.entityTags().contains(TAG);
	}

	static boolean cast(ServerLevel level, ServerPlayer caster) {
		if (!Classes.is(caster, PlayerClass.DRUID)) {
			caster.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.beast_swarm.druids"));
			return false;
		}
		Swarm swarm = SWARMS.get(caster.getUUID());
		if (swarm != null) {
			if (caster.isShiftKeyDown()) {
				scatter(caster.getUUID(), swarm);
				caster.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.beast_swarm.gone"));
				return true;
			}
			swarm.order = swarm.order.next();
			swarm.gnawAt = swarm.order == Order.GNAW ? aim(level, caster) : null;
			swarm.chewing = null;
			for (Mob beast : swarm.beasts) {
				beast.getNavigation().stop();
				level.sendParticles(ParticleTypes.NOTE, beast.getX(), beast.getY() + beast.getBbHeight() + 0.3, beast.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
			}
			caster.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.beast_swarm." + swarm.order.key()));
			return true;
		}
		if (level.getGameTime() - SCATTERED.getOrDefault(caster.getUUID(), Long.MIN_VALUE / 2) < AGAIN) {
			caster.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.beast_swarm.resting"));
			return false;
		}
		swarm = new Swarm();
		swarm.until = level.getGameTime() + TICKS;
		swarm.foundAt = level.getGameTime();
		for (int i = 0; i < COUNT; i++) {
			EntityType<? extends Mob> type = i < 3 ? EntityTypes.RABBIT : EntityTypes.FOX;
			Mob beast = type.create(level, EntitySpawnReason.MOB_SUMMONED);
			if (beast == null) {
				continue;
			}
			double a = caster.getRandom().nextDouble() * Math.PI * 2.0;
			Vec3 at = caster.position().add(Math.cos(a) * OUT, 0.0, Math.sin(a) * OUT);
			BlockPos ground = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(at));
			if (Math.abs(ground.getY() - caster.getY()) > 4) {
				ground = caster.blockPosition();
			}
			beast.snapTo(at.x, ground.getY(), at.z, caster.getRandom().nextFloat() * 360.0F, 0.0F);
			beast.addTag(TAG);
			beast.setPersistenceRequired();
			if (level.addFreshEntity(beast)) {
				swarm.beasts.add(beast);
				level.sendParticles(ParticleTypes.HAPPY_VILLAGER, beast.getX(), beast.getY(0.5), beast.getZ(), 6, 0.3, 0.3, 0.3, 0.0);
			}
		}
		if (swarm.beasts.isEmpty()) {
			return false;
		}
		SWARMS.put(caster.getUUID(), swarm);
		Fx.ring(level, caster.position().add(0.0, 0.1, 0.0), (float)OUT, GREEN);
		level.playSound(null, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.FOX_AMBIENT, SoundSource.PLAYERS, 1.0F, 1.1F);
		level.playSound(null, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.GRASS_BREAK, SoundSource.PLAYERS, 1.0F, 0.8F);
		caster.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.beast_swarm.come"));
		return true;
	}

	/** The block where the Druid looks, within reach; null if none. */
	private static @Nullable BlockPos aim(ServerLevel level, ServerPlayer caster) {
		Vec3 eye = caster.getEyePosition();
		BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(caster.getLookAngle().scale(GNAW_REACH)), ClipContext.Block.OUTLINE,
			ClipContext.Fluid.NONE, caster));
		return hit.getType() == HitResult.Type.BLOCK ? hit.getBlockPos() : null;
	}

	private static void tick(MinecraftServer server) {
		if (SWARMS.isEmpty()) {
			return;
		}
		for (Map.Entry<UUID, Swarm> entry : new ArrayList<>(SWARMS.entrySet())) {
			ServerPlayer owner = server.getPlayerList().getPlayer(entry.getKey());
			Swarm swarm = entry.getValue();
			swarm.beasts.removeIf(b -> b.isRemoved() || !b.isAlive());
			if (owner == null || !owner.isAlive() || swarm.beasts.isEmpty() || Downed.isDowned(owner)
				|| swarm.beasts.getFirst().level() != owner.level() || owner.level().getGameTime() >= swarm.until) {
				scatter(entry.getKey(), swarm);
				continue;
			}
			step(owner.level(), owner, swarm);
		}
	}

	private static void step(ServerLevel level, ServerPlayer owner, Swarm swarm) {
		long now = level.getGameTime();
		LivingEntity trouble = swarm.order == Order.DEFEND ? trouble(level, owner) : null;
		for (int i = 0; i < swarm.beasts.size(); i++) {
			Mob beast = swarm.beasts.get(i);
			beast.setTarget(null);
			if (beast.distanceToSqr(owner) > 48.0 * 48.0) {
				// left far behind: it finds its way back
				beast.snapTo(owner.getX(), owner.getY(), owner.getZ(), beast.getYRot(), 0.0F);
				beast.getNavigation().stop();
			}
			switch (swarm.order) {
				case DEFEND -> {
					if (trouble != null) {
						go(beast, trouble.position(), 1.6, now);
						if (beast.distanceTo(trouble) <= REACH + trouble.getBbWidth() * 0.5 && now - swarm.bitAt.getOrDefault(beast, 0L) >= BITE_EVERY) {
							swarm.bitAt.put(beast, now);
							beast.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
							trouble.hurtServer(level, level.damageSources().mobAttack(beast), BITE);
							level.playSound(null, beast.getX(), beast.getY(), beast.getZ(), SoundEvents.FOX_BITE, SoundSource.NEUTRAL, 0.8F, 1.2F);
						}
					} else if (beast.distanceToSqr(owner) > 9.0) {
						go(beast, owner.position(), 1.3, now);
					}
				}
				case FORAGE -> {
					if (beast.getNavigation().isDone() && beast.getRandom().nextInt(40) == 0) {
						double a = beast.getRandom().nextDouble() * Math.PI * 2.0, r = 3.0 + beast.getRandom().nextDouble() * (FORAGE - 3.0);
						go(beast, owner.position().add(Math.cos(a) * r, 0.0, Math.sin(a) * r), 1.0, now);
					}
				}
				case GNAW -> {
					if (swarm.gnawAt != null) {
						go(beast, Vec3.atCenterOf(swarm.gnawAt), 1.2, now);
					}
				}
				case STAY -> {
					beast.getNavigation().stop();
					beast.setDeltaMovement(beast.getDeltaMovement().multiply(0.0, 1.0, 0.0));
				}
			}
		}
		if (swarm.order == Order.FORAGE && now - swarm.foundAt >= FIND_EVERY) {
			swarm.foundAt = now;
			Mob finder = swarm.beasts.get(owner.getRandom().nextInt(swarm.beasts.size()));
			ItemStack found = new ItemStack(FINDS[owner.getRandom().nextInt(FINDS.length)]);
			ItemEntity drop = new ItemEntity(level, owner.getX(), owner.getY() + 0.3, owner.getZ(), found);
			drop.setDefaultPickUpDelay();
			level.addFreshEntity(drop);
			level.sendParticles(ParticleTypes.HAPPY_VILLAGER, finder.getX(), finder.getY(0.5), finder.getZ(), 4, 0.2, 0.2, 0.2, 0.0);
			owner.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.beast_swarm.found", found.getHoverName()));
		}
		if (swarm.order == Order.GNAW && swarm.gnawAt != null) {
			gnaw(level, owner, swarm, now);
		}
	}

	/** Walk it on toward {@code to} (a new path now and then). */
	private static void go(Mob beast, Vec3 to, double speed, long now) {
		if (now % 10 == beast.getId() % 10 || beast.getNavigation().isDone()) {
			beast.getNavigation().moveTo(to.x, to.y, to.z, speed);
		}
	}

	/** Whatever hurt the Druid lately, whatever they last struck, or a hostile thing come near; null if none. */
	private static @Nullable LivingEntity trouble(ServerLevel level, ServerPlayer owner) {
		LivingEntity hurtBy = owner.getLastHurtByMob();
		if (hurtBy != null && hurtBy.isAlive() && !is(hurtBy) && hurtBy.distanceTo(owner) <= GUARD * 2.0) {
			return hurtBy;
		}
		LivingEntity struck = owner.getLastHurtMob();
		if (struck != null && struck.isAlive() && !is(struck) && struck.distanceTo(owner) <= GUARD * 2.0
			&& owner.tickCount - owner.getLastHurtMobTimestamp() < 200) {
			return struck;
		}
		return level.getEntitiesOfClass(Mob.class, owner.getBoundingBox().inflate(GUARD), m -> m instanceof Enemy && m.isAlive() && !is(m))
			.stream().min(java.util.Comparator.comparingDouble(owner::distanceToSqr)).orElse(null);
	}

	/** The swarm chews away the wood, leaves or wool round the spot, a block at a time. */
	private static void gnaw(ServerLevel level, ServerPlayer owner, Swarm swarm, long now) {
		if (swarm.chewing == null || !chewable(level.getBlockState(swarm.chewing))) {
			swarm.chewing = null;
			for (BlockPos p : BlockPos.betweenClosed(swarm.gnawAt.offset(-GNAW_ROUND, -GNAW_ROUND, -GNAW_ROUND), swarm.gnawAt.offset(GNAW_ROUND, GNAW_ROUND, GNAW_ROUND))) {
				if (chewable(level.getBlockState(p)) && (swarm.chewing == null || p.distSqr(swarm.gnawAt) < swarm.chewing.distSqr(swarm.gnawAt))) {
					swarm.chewing = p.immutable();
				}
			}
			swarm.chewFrom = now;
			if (swarm.chewing == null) {
				// nothing left there to chew
				swarm.order = Order.STAY;
				swarm.gnawAt = null;
				owner.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.beast_swarm.chewed"));
				return;
			}
		}
		BlockPos at = swarm.chewing;
		boolean near = swarm.beasts.stream().anyMatch(b -> b.distanceToSqr(Vec3.atCenterOf(at)) < 3.5 * 3.5);
		if (!near) {
			swarm.chewFrom = now;
			return;
		}
		BlockState state = level.getBlockState(at);
		if (now % 5 == 0) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 3, 0.3, 0.3, 0.3, 0.0);
			level.playSound(null, at, state.getSoundType().getHitSound(), SoundSource.NEUTRAL, 0.5F, 1.4F);
		}
		if (now - swarm.chewFrom >= GNAW_TICKS) {
			swarm.chewFrom = now;
			// only where the Druid could break it themselves (claims and the like have their say)
			if (level.mayInteract(owner, at)
				&& PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(level, owner, at, state, level.getBlockEntity(at))) {
				level.destroyBlock(at, true, owner);
			} else {
				swarm.order = Order.STAY;
				swarm.gnawAt = null;
				owner.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.beast_swarm.not_here"));
			}
			swarm.chewing = null;
		}
	}

	private static boolean chewable(BlockState state) {
		return state.is(BlockTags.LOGS) || state.is(BlockTags.PLANKS) || state.is(BlockTags.LEAVES) || state.is(BlockTags.WOOL)
			|| state.is(BlockTags.WOODEN_DOORS) || state.is(BlockTags.WOODEN_FENCES) || state.is(BlockTags.WOODEN_TRAPDOORS)
			|| state.is(BlockTags.WOODEN_SLABS) || state.is(BlockTags.WOODEN_STAIRS) || state.is(BlockTags.FENCE_GATES);
	}

	/** Back to the wild, in a puff of leaves. */
	private static void scatter(UUID owner, Swarm swarm) {
		for (Mob beast : swarm.beasts) {
			if (beast.level() instanceof ServerLevel level && !beast.isRemoved()) {
				level.sendParticles(ParticleTypes.POOF, beast.getX(), beast.getY(0.5), beast.getZ(), 6, 0.2, 0.2, 0.2, 0.02);
			}
			beast.discard();
		}
		SWARMS.remove(owner);
		if (!swarm.beasts.isEmpty()) {
			SCATTERED.put(owner, swarm.beasts.getFirst().level().getGameTime());
		}
	}
}
