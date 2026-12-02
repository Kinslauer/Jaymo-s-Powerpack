package com.jaymospowers.power.zfighter;

import com.jaymospowers.core.Powers;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Training shown, not counted (Andy's Z Fighter beat sheet, Z6): in place of "raise your stats", the master sets a real
 * task you can see, says why the story needs it, and ends it with a nod.
 * <ul>
 * <li><b>Dodge:</b> he flicks river stones at you; {@link #DODGE_NEED} in a row get past you.</li>
 * <li><b>Stance:</b> crouch where you stand and hold it {@link #STANCE_TICKS} while he shoves you; give ground and it starts over.</li>
 * <li><b>Boulder:</b> carry the boulder he gives you {@link #BOULDER_RISE} blocks up the hill (it weighs you down).</li>
 * <li><b>Waterfall:</b> stand under falling water {@link #FALL_TICKS} while it drains you.</li>
 * <li><b>Horse:</b> catch and ride a wild horse without using ki.</li>
 * </ul>
 * A task is a chain of these; the last one done, {@code done} runs (a saga's step moves on). The old counter stays the
 * fallback: a step done by its count ends the task too. Progress goes over the action bar, never into chat.
 */
public final class ZFighterTasks {
	public enum Kind { DODGE, STANCE, BOULDER, WATERFALL, HORSE }

	/** Told each time a task is done, before the next (the sagas' pupils race you: ZFighterAshes). */
	static final List<java.util.function.BiConsumer<ServerPlayer, @Nullable LivingEntity>> FINISHED = new java.util.ArrayList<>();

	static final int DODGE_NEED = 10, THROW_EVERY = 28, STONE_LIFE = 30;
	static final double STONE_SPEED = 0.9, STONE_HIT = 0.35;
	static final float STONE_HURT = 1.0F;
	static final int STANCE_TICKS = 400, SHOVE_EVERY = 60;
	static final double STANCE_GIVE = 1.5, SHOVE = 0.45;
	static final int BOULDER_RISE = 10;
	static final int FALL_TICKS = 600;
	static final float FALL_DRAIN = 0.08F;
	/** He must be this near for his part of it (blocks). */
	static final double MASTER_NEAR = 16.0;
	static final String BOULDER_KEY = "jaymospowers_training_boulder";

	private static final class Task {
		final UUID master;
		final List<Kind> chain;
		final String why;
		final Runnable done;
		int at;
		int count, ticks;
		@Nullable Vec3 spot;
		double startY;
		float ki;
		final List<Stone> stones = new ArrayList<>();

		Task(UUID master, List<Kind> chain, String why, Runnable done) {
			this.master = master;
			this.chain = chain;
			this.why = why;
			this.done = done;
		}

		Kind kind() {
			return this.chain.get(this.at);
		}
	}

	private static final class Stone {
		Vec3 at, velocity;
		int life;

		Stone(Vec3 at, Vec3 velocity) {
			this.at = at;
			this.velocity = velocity;
			this.life = STONE_LIFE;
		}
	}

	private static final Map<UUID, Task> TASKS = new HashMap<>();

	private ZFighterTasks() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterTasks::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> TASKS.clear());
	}

	/**
	 * {@code master} sets {@code player} the tasks {@code chain}; {@code why} names the lang line he says of why the story
	 * needs it. {@code done} runs once the last is done.
	 */
	public static void set(ServerPlayer player, LivingEntity master, List<Kind> chain, String why, Runnable done) {
		if (chain.isEmpty()) {
			return;
		}
		Task task = new Task(master.getUUID(), List.copyOf(chain), why, done);
		TASKS.put(player.getUUID(), task);
		say(player, master, Component.translatable(why));
		begin(player, master, task);
	}

	/** Whether {@code player} has a task running. */
	public static boolean busy(ServerPlayer player) {
		return TASKS.containsKey(player.getUUID());
	}

	/** {@code player}'s task is no longer needed (the step was done some other way). */
	public static void drop(ServerPlayer player) {
		Task task = TASKS.remove(player.getUUID());
		if (task != null) {
			takeBoulder(player);
		}
	}

	private static void begin(ServerPlayer player, LivingEntity master, Task task) {
		task.count = 0;
		task.ticks = 0;
		task.stones.clear();
		task.spot = player.position();
		task.startY = player.getY();
		task.ki = Powers.has(player, ZFighterPower.INSTANCE) ? ZFighterPower.live(player).ki : 0.0F;
		say(player, master, Component.translatable("task.jaymospowers.zfighter." + kindKey(task.kind()) + ".start"));
		if (task.kind() == Kind.BOULDER) {
			ItemStack boulder = new ItemStack(Items.COBBLESTONE);
			boulder.set(DataComponents.CUSTOM_NAME, Component.translatable("item.jaymospowers.training_boulder"));
			CompoundTag tag = new CompoundTag();
			tag.putBoolean(BOULDER_KEY, true);
			boulder.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
			if (!player.getInventory().add(boulder)) {
				player.drop(boulder, false, net.minecraft.util.Prediction.SERVER_ONLY);
			}
		}
	}

	private static String kindKey(Kind kind) {
		return kind.name().toLowerCase(java.util.Locale.ROOT);
	}

	private static void tick(MinecraftServer server) {
		Iterator<Map.Entry<UUID, Task>> it = TASKS.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, Task> entry = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			Task task = entry.getValue();
			if (player == null) {
				it.remove();
				continue;
			}
			ServerLevel level = player.level();
			LivingEntity master = level.getEntity(task.master) instanceof LivingEntity living && living.isAlive() ? living : null;
			if (!player.isAlive()) {
				continue;
			}
			task.ticks++;
			boolean finished = switch (task.kind()) {
				case DODGE -> dodge(player, master, task, level);
				case STANCE -> stance(player, master, task, level);
				case BOULDER -> boulder(player, task);
				case WATERFALL -> waterfall(player, task);
				case HORSE -> horse(player, master, task);
			};
			if (!finished) {
				continue;
			}
			// a nod from him, and on to the next
			if (master != null) {
				if (master instanceof Mob mob) {
					mob.getLookControl().setLookAt(player);
				}
				say(player, master, Component.translatable("task.jaymospowers.zfighter.nod." + player.getRandom().nextInt(3)));
			}
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.5F, 1.6F);
			for (java.util.function.BiConsumer<ServerPlayer, @Nullable LivingEntity> listener : FINISHED) {
				listener.accept(player, master);
			}
			if (task.kind() == Kind.BOULDER) {
				takeBoulder(player);
			}
			task.at++;
			if (task.at >= task.chain.size()) {
				it.remove();
				task.done.run();
			} else if (master != null) {
				begin(player, master, task);
			} else {
				task.count = 0;
				task.ticks = 0;
			}
		}
	}

	/** River stones flicked at you; dodged ones count, a hit starts the run over. */
	private static boolean dodge(ServerPlayer player, @Nullable LivingEntity master, Task task, ServerLevel level) {
		if (master != null && master.distanceTo(player) <= MASTER_NEAR && task.ticks % THROW_EVERY == 0) {
			Vec3 hand = master.getEyePosition().add(master.getLookAngle().scale(0.4)).add(0.0, -0.3, 0.0);
			Vec3 aim = player.getBoundingBox().getCenter().add(player.getDeltaMovement().scale(6.0));
			Vec3 velocity = aim.subtract(hand).normalize().scale(STONE_SPEED);
			task.stones.add(new Stone(hand, velocity));
			if (master instanceof Mob mob) {
				mob.getLookControl().setLookAt(player);
			}
			master.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			level.playSound(null, master.getX(), master.getY(), master.getZ(), SoundEvents.SNOWBALL_THROW, SoundSource.NEUTRAL, 0.6F, 0.6F);
		}
		BlockParticleOption stoneLook = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.STONE.defaultBlockState());
		Iterator<Stone> it = task.stones.iterator();
		while (it.hasNext()) {
			Stone stone = it.next();
			stone.at = stone.at.add(stone.velocity);
			stone.velocity = stone.velocity.add(0.0, -0.02, 0.0);
			level.sendParticles(stoneLook, stone.at.x, stone.at.y, stone.at.z, 2, 0.02, 0.02, 0.02, 0.0);
			if (player.getBoundingBox().inflate(STONE_HIT).contains(stone.at)) {
				it.remove();
				player.hurtServer(level, master != null ? level.damageSources().mobAttack(master) : level.damageSources().generic(), STONE_HURT);
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.STONE_HIT, SoundSource.PLAYERS, 0.8F, 1.2F);
				task.count = 0;
				bar(player, Component.translatable("task.jaymospowers.zfighter.dodge.hit"));
			} else if (--stone.life <= 0 || !level.getBlockState(BlockPos.containing(stone.at)).isAir()) {
				it.remove();
				task.count++;
				bar(player, Component.translatable("task.jaymospowers.zfighter.dodge.count", task.count, DODGE_NEED));
			}
		}
		return task.count >= DODGE_NEED;
	}

	/** Crouched, giving no ground while he shoves. */
	private static boolean stance(ServerPlayer player, @Nullable LivingEntity master, Task task, ServerLevel level) {
		if (task.spot == null) {
			task.spot = player.position();
		}
		if (!player.isShiftKeyDown() || player.position().distanceTo(task.spot) > STANCE_GIVE) {
			if (task.count > 40) {
				bar(player, Component.translatable("task.jaymospowers.zfighter.stance.gave"));
			}
			task.count = 0;
			task.spot = player.position();
			return false;
		}
		task.count++;
		if (master != null && master.distanceTo(player) <= MASTER_NEAR && task.count % SHOVE_EVERY == 0) {
			Vec3 push = player.position().subtract(master.position()).horizontal();
			push = push.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : push.normalize();
			player.push(push.x * SHOVE, 0.05, push.z * SHOVE);
			player.syncVelocity = true;
			master.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.6F, 0.8F);
		}
		if (task.count % 20 == 0) {
			bar(player, Component.translatable("task.jaymospowers.zfighter.stance.count", task.count / 20, STANCE_TICKS / 20));
		}
		return task.count >= STANCE_TICKS;
	}

	/** The boulder carried up: it weighs on you all the way. */
	private static boolean boulder(ServerPlayer player, Task task) {
		boolean holding = isBoulder(player.getMainHandItem());
		if (holding && task.ticks % 20 == 0) {
			player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 30, 1, false, false));
			player.addEffect(new MobEffectInstance(MobEffects.MINING_FATIGUE, 30, 1, false, false));
		}
		if (holding && task.ticks % 40 == 0) {
			bar(player, Component.translatable("task.jaymospowers.zfighter.boulder.count", Math.max(0, (int)Math.floor(player.getY() - task.startY)), BOULDER_RISE));
		}
		return holding && player.onGround() && player.getY() - task.startY >= BOULDER_RISE;
	}

	/** Under falling water, holding it while it drains you. */
	private static boolean waterfall(ServerPlayer player, Task task) {
		ServerLevel level = player.level();
		BlockPos above = BlockPos.containing(player.getEyePosition()).above();
		boolean under = player.isInWater() && !player.isEyeInFluid(FluidTags.WATER) && level.getFluidState(above).is(FluidTags.WATER);
		if (!under) {
			if (task.count > 40) {
				bar(player, Component.translatable("task.jaymospowers.zfighter.waterfall.gave"));
			}
			task.count = 0;
			return false;
		}
		task.count++;
		player.causeFoodExhaustion(FALL_DRAIN);
		if (task.count % 20 == 0) {
			bar(player, Component.translatable("task.jaymospowers.zfighter.waterfall.count", task.count / 20, FALL_TICKS / 20));
		}
		return task.count >= FALL_TICKS;
	}

	/** A wild horse caught and ridden, no ki used: use any and it starts over. */
	private static boolean horse(ServerPlayer player, @Nullable LivingEntity master, Task task) {
		if (Powers.has(player, ZFighterPower.INSTANCE)) {
			float ki = ZFighterPower.live(player).ki;
			if (ki < task.ki - 2.0F) {
				bar(player, Component.translatable("task.jaymospowers.zfighter.horse.ki"));
			}
			task.ki = ki;
		}
		return player.getVehicle() instanceof AbstractHorse horse && horse.isTamed() && horse.getOwner() == player;
	}

	private static boolean isBoulder(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && data.copyTag().getBooleanOr(BOULDER_KEY, false);
	}

	private static void takeBoulder(ServerPlayer player) {
		var inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			if (isBoulder(inventory.getItem(i))) {
				inventory.setItem(i, ItemStack.EMPTY);
			}
		}
	}

	private static void bar(ServerPlayer player, Component line) {
		player.sendOverlayMessage(line);
	}

	/** The master says it: a bubble with Kingdoms, over the bar without. */
	private static void say(ServerPlayer player, LivingEntity master, Component line) {
		if (!ZFighterKingdoms.say(master, line, 0xFFFFFF, MASTER_NEAR * 1.5)) {
			player.sendOverlayMessage(Component.translatable("words.jaymospowers.said", master.getDisplayName(), line));
		}
	}
}
