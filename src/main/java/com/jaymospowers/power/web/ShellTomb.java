package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Something wakes in a crypt (Andy's pick, 2026-12-30): a killer buried long ago gets up wearing the black. An old tomb comes up out of
 * the ground near town, its lid off, and he stands in it with his arms out, drinking the life out of everybody round him in red threads:
 * it slows them, and heals him, and nobody dies of it. Light (a torch by him, fire, the white's light, the star's) or a loud noise breaks
 * the threads, and for {@link #REELS} ticks he can be hurt as anybody can. At dawn he and his tomb go back down.
 */
final class ShellTomb implements ShellThings.Thing {
	// ---- tuning ----
	/** How far off it comes up (blocks). */
	private static final double FROM = 16.0, TO = 34.0;
	/** Him: health (and more each night), blow, pace and height. */
	private static final double HEALTH = 110.0, MORE = 14.0, BLOW = 9.0, PACE = 0.27, TALL = 0.45;
	/** The threads: how far they reach, how often they pull (ticks), what they take and how much of that he keeps, and what's left somebody at the least. */
	static final double REACH = 13.0;
	private static final int PULLS = 12, THREADS = 3;
	private static final float TAKES = 1.0F, KEEPS = 1.5F, LEAVES = 4.0F;
	/** This much light on him breaks them, for this long (ticks); and how much more a blow does then. */
	private static final int BRIGHT = 12;
	static final int REELS = 160;
	private static final float OPEN = 0.6F;
	private static final int BLACK = 0x16121C, RED = 0xD91622;

	/** On him; and on the Overworld, the blocks of his tomb. */
	static final AttachmentType<Boolean> KILLER = AttachmentRegistry.create(JaymosPowers.id("shell_tomb_killer"), b -> b.persistent(Codec.BOOL));
	private static final AttachmentType<List<BlockPos>> STONES = AttachmentRegistry.create(JaymosPowers.id("shell_tomb_stones"), b -> b.persistent(BlockPos.CODEC.listOf()));

	/** Him, and till when the threads are broken. */
	private static final WeakHashMap<Mob, Long> THEM = new WeakHashMap<>();

	private @Nullable Mob killer;

	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob mob && mob.hasAttached(KILLER) && !THEM.containsKey(mob)) {
				if (level.dimension() == net.minecraft.world.level.Level.OVERWORLD && BlackShell.here(level.getServer())) {
					THEM.putIfAbsent(mob, 0L);
				} else {
					mob.discard();
				}
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!THEM.isEmpty()) {
				for (Mob mob : new ArrayList<>(THEM.keySet())) {
					if (mob.isRemoved() || !mob.isAlive() || !(mob.level() instanceof ServerLevel level)) {
						THEM.remove(mob);
					} else {
						drinks(level, mob);
					}
				}
			}
			if (server.getTickCount() % 100 == 0 && THEM.isEmpty() && server.overworld().hasAttached(STONES) && !"tomb".equals(ShellThings.on())) {
				// (the server stopped with it up)
				sinks(server.overworld());
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> THEM.clear());
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, dealt, taken, blocked) -> {
			if (taken > 0.0F && entity instanceof Mob mob && mob.isAlive() && reeling(mob)) {
				mob.setHealth(Math.max(1.0F, mob.getHealth() - taken * OPEN));
			}
		});
	}

	static boolean reeling(Mob mob) {
		return THEM.getOrDefault(mob, 0L) > mob.level().getGameTime();
	}

	@Override
	public boolean begins(ServerLevel home, ShellThings.Night night) {
		for (int i = 0; i < 16; i++) {
			double turn = home.getRandom().nextDouble() * Math.PI * 2.0, away = FROM + home.getRandom().nextDouble() * (TO - FROM);
			BlockPos at = ShellNights.ground(home, night.at.add(Math.cos(turn) * away, 0.0, Math.sin(turn) * away));
			if (at != null && level(home, at)) {
				sinks(home);
				rises(home, at);
				this.killer = wakes(home, Vec3.atBottomCenterOf(at), night.number);
				return this.killer != null;
			}
		}
		return false;
	}

	private static boolean level(ServerLevel home, BlockPos at) {
		for (int dx = -2; dx <= 2; dx++) {
			for (int dz = -3; dz <= 3; dz++) {
				BlockPos pos = at.offset(dx, 0, dz);
				if (!home.getBlockState(pos).canBeReplaced() || !home.getBlockState(pos.above()).canBeReplaced() || !home.getFluidState(pos).isEmpty()
					|| !home.getBlockState(pos.below()).isFaceSturdy(home, pos.below(), Direction.UP)) {
					return false;
				}
			}
		}
		return true;
	}

	/** His tomb: a stone box with its lid thrown off, a post with a lamp at each corner. Only where there was nothing. */
	static void rises(ServerLevel home, BlockPos at) {
		List<BlockPos> stones = new ArrayList<>();
		for (int dx = -2; dx <= 2; dx++) {
			for (int dz = -3; dz <= 3; dz++) {
				boolean corner = Math.abs(dx) == 2 && Math.abs(dz) == 3, side = Math.abs(dx) == 1 && Math.abs(dz) <= 2 || dx == 0 && Math.abs(dz) == 2;
				BlockPos pos = at.offset(dx, 0, dz);
				if (corner) {
					put(home, stones, pos, Blocks.POLISHED_DEEPSLATE_WALL.defaultBlockState());
					put(home, stones, pos.above(), Blocks.POLISHED_DEEPSLATE_WALL.defaultBlockState());
					put(home, stones, pos.above(2), Blocks.SOUL_LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, false));
				} else if (side) {
					put(home, stones, pos, Blocks.DEEPSLATE_BRICK_SLAB.defaultBlockState());
				} else if (dx == 2 && Math.abs(dz) <= 1) {
					// the lid, against its side
					put(home, stones, pos, Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState());
				}
			}
		}
		home.setAttached(STONES, List.copyOf(stones));
		Vec3 c = Vec3.atBottomCenterOf(at);
		MagicFx.pool(home, c.add(0.0, 0.05, 0.0), 4.0F, BLACK, 80);
		home.playSound(null, c.x, c.y, c.z, SoundEvents.DEEPSLATE_BREAK, SoundSource.HOSTILE, 3.0F, 0.5F);
	}

	private static void put(ServerLevel home, List<BlockPos> stones, BlockPos pos, BlockState state) {
		if (home.getBlockState(pos).canBeReplaced()) {
			home.setBlock(pos, state, Block.UPDATE_CLIENTS);
			stones.add(pos.immutable());
		}
	}

	/** It goes back down: only what's still his stone. */
	static void sinks(ServerLevel home) {
		List<BlockPos> stones = home.removeAttached(STONES);
		if (stones == null) {
			return;
		}
		Set<Block> his = new HashSet<>(List.of(Blocks.POLISHED_DEEPSLATE_WALL, Blocks.SOUL_LANTERN, Blocks.DEEPSLATE_BRICK_SLAB, Blocks.CRACKED_DEEPSLATE_BRICKS));
		List<BlockPos> down = new ArrayList<>(stones);
		Collections.reverse(down);
		for (BlockPos pos : down) {
			if (his.contains(home.getBlockState(pos).getBlock())) {
				home.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			}
		}
	}

	static @Nullable Mob wakes(ServerLevel level, Vec3 at, int night) {
		Mob body = EntityTypes.HUSK.create(level, EntitySpawnReason.EVENT);
		if (body == null) {
			return null;
		}
		body.snapTo(at.x, at.y + 0.6, at.z, level.getRandom().nextFloat() * 360.0F, 0.0F);
		body.setAttached(KILLER, true);
		body.setPersistenceRequired();
		body.setCanPickUpLoot(false);
		THEM.put(body, 0L);
		if (!level.addFreshEntity(body)) {
			THEM.remove(body);
			return null;
		}
		body.setBaby(false);
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			body.setItemSlot(slot, ItemStack.EMPTY);
		}
		WebInhabit.inhabit(level, body, WebSymbioteStrain.BLACK);
		set(body, Attributes.MAX_HEALTH, HEALTH + MORE * Math.max(0, night) - WebInhabit.HEALTH_BONUS);
		set(body, Attributes.ATTACK_DAMAGE, BLOW);
		set(body, Attributes.MOVEMENT_SPEED, PACE);
		set(body, Attributes.KNOCKBACK_RESISTANCE, 0.7);
		set(body, Attributes.SCALE, 1.0 + TALL);
		body.setHealth(body.getMaxHealth());
		level.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 1.6F, 1.4F);
		return body;
	}

	private static void set(Mob mob, Holder<Attribute> attribute, double value) {
		AttributeInstance instance = mob.getAttribute(attribute);
		if (instance != null) {
			instance.setBaseValue(value);
		}
	}

	// ---- what he does ------------------------------------------------------------------------------------------------

	private static void drinks(ServerLevel level, Mob mob) {
		if (reeling(mob)) {
			if (mob.tickCount % 10 == 0) {
				level.sendParticles(MagicFx.wisp(BLACK, 1.2F), mob.getX(), mob.getY() + 1.6, mob.getZ(), 8, 0.4, 0.8, 0.4, 0.02);
			}
			return;
		}
		if ((mob.tickCount + mob.getId()) % PULLS != 0 || Downed.isDowned(mob)) {
			return;
		}
		if (lit(level, mob)) {
			breaks(level, mob);
			return;
		}
		Vec3 chest = mob.position().add(0.0, mob.getBbHeight() * 0.7, 0.0);
		boolean any = false;
		for (LivingEntity body : level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(REACH), body -> drinkable(mob, body))) {
			Vec3 at = body.position().add(0.0, body.getBbHeight() * 0.6, 0.0);
			threads(level, at, chest);
			body.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, PULLS * 3, 2, false, false), mob);
			if (body.getHealth() > LEAVES) {
				// (it's drawn out of them, not struck: armour's no help, and it doesn't kill)
				body.setHealth(Math.max(LEAVES, body.getHealth() - TAKES));
				mob.heal(KEEPS);
			}
			any = true;
		}
		if (any) {
			// (drinking, he stands where he is, and little hurts him)
			mob.getNavigation().stop();
			mob.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, PULLS + 6, 2, false, false));
			mob.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, PULLS + 2, 3, false, false));
			level.playSound(null, chest.x, chest.y, chest.z, SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 1.6F, 0.6F);
		}
	}

	/** The life drawn out of somebody at {@code from}: thin red threads, each with a sag or a bow of its own. */
	private static void threads(ServerLevel level, Vec3 from, Vec3 to) {
		Vec3 way = to.subtract(from).normalize(), side = new Vec3(-way.z, 0.0, way.x);
		for (int i = 0; i < THREADS; i++) {
			double off = i - (THREADS - 1) / 2.0;
			// (from just before them, or the one drunk from has it across their whole view)
			Vec3 at = from.add(way.scale(0.7)).add(side.scale(off * 0.16)).add(0.0, off * off * -0.08, 0.0);
			MagicFx.stroke(level, at, to, side.scale(off * 0.5).add(0.0, 0.5 - 0.35 * i, 0.0), 0.05F, RED, PULLS + 4);
		}
	}

	private static boolean drinkable(Mob mob, LivingEntity body) {
		return body != mob && body.isAlive() && !body.isSpectator() && !(body instanceof Player player && player.isCreative()) && !(body instanceof Enemy) && !Taken.is(body)
			&& !WebInhabit.isHost(body) && !Downed.isDowned(body) && !WhiteCapsule.on(body) && body.distanceTo(mob) <= REACH && mob.hasLineOfSight(body);
	}

	private static boolean lit(ServerLevel level, Mob mob) {
		if (mob.isOnFire() || level.getBrightness(LightLayer.BLOCK, BlockPos.containing(mob.getEyePosition())) >= BRIGHT || ShellHoles.over(level, mob.position())) {
			return true;
		}
		for (Player player : level.getEntitiesOfClass(Player.class, mob.getBoundingBox().inflate(6.0))) {
			if (WhiteCapsule.on(player) || StarHost.is(player)) {
				return true;
			}
		}
		return false;
	}

	private static void breaks(ServerLevel level, Mob mob) {
		THEM.put(mob, level.getGameTime() + REELS);
		mob.removeEffect(MobEffects.RESISTANCE);
		mob.removeEffect(MobEffects.SLOWNESS);
		Vec3 at = mob.position().add(0.0, mob.getBbHeight() * 0.6, 0.0);
		MagicFx.blast(level, at, 3.0F, RED);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_HURT, SoundSource.HOSTILE, 2.0F, 1.3F);
	}

	/** Something loud at {@code pos} (a bell, a blast, a horn): the threads break. Called by {@link WebSymbiote#noise}. */
	static void heard(ServerLevel level, Vec3 pos, double range) {
		for (Mob mob : new ArrayList<>(THEM.keySet())) {
			if (mob.level() == level && mob.isAlive() && !reeling(mob) && mob.position().distanceToSqr(pos) <= range * range) {
				breaks(level, mob);
			}
		}
	}

	@Override
	public boolean tick(ServerLevel home, ShellThings.Night night) {
		return this.killer != null && this.killer.isAlive() && !this.killer.isRemoved();
	}

	@Override
	public void ends(ServerLevel home, ShellThings.Night night) {
		if (this.killer != null) {
			if (!this.killer.isRemoved() && this.killer.isAlive()) {
				MagicFx.pool(home, this.killer.position().add(0.0, 0.05, 0.0), 2.4F, BLACK, 50);
				this.killer.discard();
			}
			this.killer = null;
		}
		sinks(home);
	}
}
