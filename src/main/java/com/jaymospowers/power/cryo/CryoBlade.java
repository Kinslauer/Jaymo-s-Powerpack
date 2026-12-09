package com.jaymospowers.power.cryo;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.Training;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Power parity 3 (Andy's picks, 2026-12-09): the ice blade. F (the guard key) with an empty main hand forms a sword of
 * ice in it and raises its guard in the same press ({@link #draw}, sent by the client as {@link CryoNet.DrawBlade}).
 * <ul>
 * <li>It hits like an iron sword at a fresh awakening and like a netherite one at Paragon, the steps between spread over
 * the four abilities unlocking and the five Mastery ranks ({@link #step}), as Darktide's blades grow: a transient
 * attack-damage modifier on its Cryokinesis owner while it is in hand ({@link #tick}).</li>
 * <li>It melts {@link #MELT_TICKS} (15 s) after it was last used ({@link #MELTS_AT} on the stack, pushed back by every
 * blow it lands and every tick its guard is up), wherever it is carried.</li>
 * <li>Dropped, it lies {@link #DROP_LEAST}-{@link #DROP_MOST} ticks (8-10 s) and melts down into an ice dagger, which
 * is gone {@link #DAGGER_TICKS} (3 s) later, on the ground or in a hand.</li>
 * </ul>
 * Its look is the Ice/Water sword of Mikiz's ELEMENTS Sword Pack (CC0, {@code licenses/elements-sword-pack}); the dagger
 * is the same sprite drawn smaller.
 */
public final class CryoBlade {
	/** The blade: an iron sword's blow (6) in the hand; the dagger an iron knife's (4). */
	static final float BLADE_DAMAGE = 3.0F, BLADE_SPEED = -2.4F, DAGGER_DAMAGE = 1.0F, DAGGER_SPEED = -1.8F;
	/** How much more than an iron sword the blade hits at Paragon (netherite: 8 against iron's 6). */
	static final double MASTERED_BONUS = 2.0;
	/** The steps from a fresh awakening to Paragon: four abilities, then five ranks. */
	static final int STEPS = Mastery.ALL + Training.RANKS;
	/** It melts this long after it was last used (ticks: 15 s). */
	static final int MELT_TICKS = 300;
	/** Dropped, it melts into the dagger after 8-10 s, and the dagger is gone 3 s after that (ticks). */
	static final int DROP_LEAST = 160, DROP_MOST = 200, DAGGER_TICKS = 60;
	static final Identifier EDGE_ID = JaymosPowers.id("cryo_blade_edge");

	public static Item BLADE;
	public static Item DAGGER;
	/** On an ice blade or dagger: the game time it melts away at. */
	public static DataComponentType<Long> MELTS_AT;

	/** The blades and daggers lying on the ground, watched until they melt. */
	private static final List<ItemEntity> DROPPED = new ArrayList<>();

	private CryoBlade() {
	}

	static void init() {
		MELTS_AT = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("cryo_melts_at"),
			DataComponentType.<Long>builder().persistent(Codec.LONG).networkSynchronized(ByteBufCodecs.VAR_LONG).build());
		BLADE = item("cryo_ice_blade", BLADE_DAMAGE, BLADE_SPEED);
		DAGGER = item("cryo_ice_dagger", DAGGER_DAMAGE, DAGGER_SPEED);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof ItemEntity drop && ice(drop.getItem())) {
				dropped(drop, level);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(CryoBlade::tickDropped);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> DROPPED.clear());
	}

	private static Item item(String name, float damage, float speed) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new IceItem(new Item.Properties().setId(key).stacksTo(1)
			.sword(ToolMaterial.IRON, damage, speed)));
	}

	/** An ice blade or dagger. */
	public static boolean ice(ItemStack stack) {
		return !stack.isEmpty() && (stack.is(BLADE) || stack.is(DAGGER));
	}

	/** Whether {@code player} would draw the blade with F just now (either side): a Cryokinesis user, main hand empty. */
	public static boolean wouldDraw(Player player) {
		return Powers.has(player, CryoPower.INSTANCE) && player.getMainHandItem().isEmpty() && player.isAlive() && !player.isSpectator()
			&& !com.jaymospowers.core.wounds.Downed.isDowned(player);
	}

	/** F pressed with an empty main hand ({@link CryoNet.DrawBlade}): the blade forms in it. Its guard comes up from F, held. */
	static void draw(ServerPlayer player) {
		if (!wouldDraw(player) || Powers.paused(player)) {
			return;
		}
		ServerLevel level = player.level();
		ItemStack blade = new ItemStack(BLADE);
		blade.set(MELTS_AT, level.getGameTime() + MELT_TICKS);
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, blade);
		Vec3 hand = player.getEyePosition().add(player.getViewVector(1.0F).scale(0.6)).add(0.0, -0.4, 0.0);
		level.sendParticles(ParticleTypes.SNOWFLAKE, hand.x, hand.y, hand.z, 12, 0.15, 0.3, 0.15, 0.02);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ICE.defaultBlockState()), hand.x, hand.y, hand.z, 6, 0.1, 0.25, 0.1, 0.05);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GLASS_PLACE, SoundSource.PLAYERS, 0.9F, 1.5F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.POWDER_SNOW_PLACE, SoundSource.PLAYERS, 0.7F, 1.2F);
	}

	/** The blade was used just now: it holds {@link #MELT_TICKS} more. */
	static void used(ItemStack stack, long now) {
		if (stack.is(BLADE)) {
			stack.set(MELTS_AT, now + MELT_TICKS);
		}
	}

	/** How far {@code player} has grown into Cryokinesis: 0 at a fresh awakening, {@link #STEPS} at Paragon. */
	static int step(Player player) {
		return Math.min(Mastery.unlocked(player), Mastery.ALL) + Math.min(Mastery.rank(player), Training.RANKS);
	}

	/** Each tick of a Cryokinesis user (CryoPower#tick): a raised guard keeps the blade, and the blade hits for their step. */
	static void tick(ServerPlayer player) {
		ItemStack main = player.getMainHandItem();
		boolean blade = main.is(BLADE);
		if (blade && player.isUsingItem() && player.getUseItem() == main) {
			used(main, player.level().getGameTime());
		}
		edge(player, blade ? MASTERED_BONUS * Math.max(0, Math.min(STEPS, step(player))) / STEPS : 0.0);
	}

	/** Puts the blade's growth on {@code player} ({@code bonus} more attack damage; 0 takes it off). */
	static void edge(ServerPlayer player, double bonus) {
		AttributeInstance attack = player.getAttribute(Attributes.ATTACK_DAMAGE);
		if (attack == null) {
			return;
		}
		AttributeModifier now = attack.getModifier(EDGE_ID);
		if (bonus < 1.0E-4) {
			if (now != null) {
				attack.removeModifier(EDGE_ID);
			}
		} else if (now == null || Math.abs(now.amount() - bonus) > 1.0E-4) {
			attack.addOrUpdateTransientModifier(new AttributeModifier(EDGE_ID, bonus, AttributeModifier.Operation.ADD_VALUE));
		}
	}

	/** A blade or dagger came to lie on the ground: the blade melts down into the dagger in 8-10 s. */
	private static void dropped(ItemEntity drop, ServerLevel level) {
		ItemStack stack = drop.getItem();
		if (stack.is(BLADE)) {
			ItemStack lying = stack.copy();
			lying.set(MELTS_AT, level.getGameTime() + DROP_LEAST + level.getRandom().nextInt(DROP_MOST - DROP_LEAST + 1));
			drop.setItem(lying);
		} else if (!stack.has(MELTS_AT)) {
			ItemStack lying = stack.copy();
			lying.set(MELTS_AT, level.getGameTime() + DAGGER_TICKS);
			drop.setItem(lying);
		}
		if (!DROPPED.contains(drop)) {
			DROPPED.add(drop);
		}
	}

	private static void tickDropped(MinecraftServer server) {
		if (DROPPED.isEmpty()) {
			return;
		}
		for (Iterator<ItemEntity> it = DROPPED.iterator(); it.hasNext();) {
			ItemEntity drop = it.next();
			if (drop.isRemoved() || !(drop.level() instanceof ServerLevel level) || !ice(drop.getItem())) {
				it.remove();
				continue;
			}
			ItemStack stack = drop.getItem();
			long now = level.getGameTime();
			if (now < stack.getOrDefault(MELTS_AT, now)) {
				if (now % 10 == 0) {
					level.sendParticles(ParticleTypes.DRIPPING_WATER, drop.getX(), drop.getY() + 0.2, drop.getZ(), 1, 0.1, 0.05, 0.1, 0.0);
				}
				continue;
			}
			if (stack.is(BLADE)) {
				// melted down to a dagger, which is gone in 3 s
				ItemStack dagger = new ItemStack(DAGGER);
				dagger.set(MELTS_AT, now + DAGGER_TICKS);
				drop.setItem(dagger);
				meltFx(level, drop.position(), false);
			} else {
				meltFx(level, drop.position(), true);
				drop.discard();
				it.remove();
			}
		}
	}

	/** The ice melting ({@code gone}: all of it). */
	static void meltFx(ServerLevel level, Vec3 at, boolean gone) {
		level.sendParticles(ParticleTypes.SPLASH, at.x, at.y + 0.2, at.z, gone ? 10 : 6, 0.2, 0.1, 0.2, 0.05);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ICE.defaultBlockState()), at.x, at.y + 0.2, at.z, gone ? 8 : 4, 0.15, 0.1,
			0.15, 0.05);
		level.playSound(null, at.x, at.y, at.z, gone ? SoundEvents.FIRE_EXTINGUISH : SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.4F, 1.6F);
	}

	/** The blade and the dagger: ice that melts away when its time comes, wherever it's carried. */
	static final class IceItem extends Item {
		IceItem(Properties properties) {
			super(properties);
		}

		@Override
		public void inventoryTick(ItemStack stack, ServerLevel level, Entity owner, @Nullable EquipmentSlot slot) {
			long now = level.getGameTime();
			Long at = stack.get(MELTS_AT);
			if (at == null) {
				// (one from creative or a command: it starts its clock now)
				stack.set(MELTS_AT, now + (stack.is(DAGGER) ? DAGGER_TICKS : MELT_TICKS));
				return;
			}
			if (now >= at) {
				stack.setCount(0);
				meltFx(level, owner.position().add(0.0, 1.0, 0.0), true);
				if (owner instanceof ServerPlayer player) {
					edge(player, 0.0);
				}
			}
		}

		@Override
		public void postHurtEnemy(ItemStack stack, LivingEntity mob, LivingEntity attacker) {
			used(stack, attacker.level().getGameTime());
		}
	}
}
