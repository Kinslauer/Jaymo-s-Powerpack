package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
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
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.Nullable;

/**
 * (Andy, 2026-12-11, heritage faces mockups 1-3) A Stoneborn's stones "grow like hair so they can trim too, with pickaxes,
 * especially when it grows too much for them to wear armor". Four stages: just trimmed (level with the rock layer over the
 * whole body), grown in, grown long and overgrown; one stage every {@link #STAGE_DAYS} in-game days (Andy's pick: two).
 * Grown long and overgrown are a little natural armour and a little slower ({@link #ARMOUR}, {@link #SLOW}); overgrown,
 * the crags on the crown and the boulders on the shoulders push a helmet and a chestplate off into the bag (or onto the
 * ground when it's full) and won't let one stay on. Each trim takes it back a stage ({@link StoneTrims}) and drops a little:
 * cobblestone, now and then obsidian off an Obsidian, magma cream off a Magmavein, an amethyst shard off one attuned.
 * <p>
 * Villagers grow too and keep themselves trimmed: one with a home trims back once it's grown long; one with none lets it
 * run long or overgrown. The stage is synced to everyone (the client draws it, {@code client/StoneLook}). Every Stoneborn
 * look grows (the Obsidian and the Magmavein too).
 * <p>
 * The Dryad's bark grows the same way ("Dryad bark trimmed with axes"; {@code client/HeritageFaces} draws it): half the
 * armour and half the slowing (Andy's pick), only the helmet pushed off when overgrown (the branches up through the
 * leaves), and a trim drops sticks and now and then a sapling.
 */
public final class StoneGrowth {
	/** The stages. */
	public static final int TRIMMED = 0, GROWN = 1, LONG = 2, OVERGROWN = 3;
	/** In-game days a stage takes to grow. */
	static final int STAGE_DAYS = 2;
	static final long STAGE_TICKS = STAGE_DAYS * 24000L;
	/** Natural armour and speed lost, by stage (Andy's pick: +2 and 5% slower grown long, +4 and 10% overgrown). */
	static final double[] ARMOUR = {0.0, 0.0, 2.0, 4.0};
	static final double[] SLOW = {0.0, 0.0, -0.05, -0.10};
	/** Every this many ticks players are looked at; villagers every {@link #VILLAGER_EVERY}. */
	static final int PLAYER_EVERY = 20, VILLAGER_EVERY = 400;
	/** What a trim drops: cobblestone each stage, and the chances of the rest. */
	static final int COBBLE_MIN = 1, COBBLE_MAX = 2;
	static final float OBSIDIAN_CHANCE = 0.25F, MAGMA_CHANCE = 0.25F, AMETHYST_CHANCE = 0.3F;
	/** What a bark trim drops: sticks each stage, and the chance of a sapling. */
	static final int STICKS_MIN = 1, STICKS_MAX = 3;
	static final float SAPLING_CHANCE = 0.3F;
	/** The Dryad's share of the stone's armour and slowing (Andy's pick: half). */
	static final double BARK_SHARE = 0.5;

	/** The stage now. Saved, kept through death, synced to everyone. */
	public static final AttachmentType<Integer> STAGE = AttachmentRegistry.create(JaymosKingdoms.id("stone_growth"),
		builder -> builder.persistent(Codec.INT).copyOnDeath().syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	/** The game time the stage last changed. Saved, kept through death. */
	static final AttachmentType<Long> SINCE = AttachmentRegistry.create(JaymosKingdoms.id("stone_growth_since"),
		builder -> builder.persistent(Codec.LONG).copyOnDeath());

	private static final Identifier ARMOUR_ID = JaymosKingdoms.id("stone_growth_armour"), SLOW_ID = JaymosKingdoms.id("stone_growth_slow");

	private StoneGrowth() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(StoneGrowth::tick);
		StoneTrims.register();
	}

	/** Whether {@code entity} grows stone: a Stoneborn player or villager, any of its looks. */
	public static boolean stone(Entity entity) {
		return entity instanceof Player player ? Heritage.of(player) == Heritage.Kind.STONEBORN
			: entity instanceof LivingEntity && VillagerHeritage.of(entity) == Heritage.Kind.STONEBORN;
	}

	/** Whether {@code entity} grows bark: a Dryad, player or villager. */
	public static boolean bark(Entity entity) {
		return entity instanceof LivingEntity && HeritageVariants.of(entity) == HeritageVariants.Variant.DRYAD;
	}

	/** Whether {@code entity} grows anything to trim: stone or bark. */
	public static boolean grows(Entity entity) {
		return stone(entity) || bark(entity);
	}

	/** {@code entity}'s stage (grown in for one never trimmed). */
	public static int stage(Entity entity) {
		return Math.clamp(entity.getAttachedOrElse(STAGE, GROWN), TRIMMED, OVERGROWN);
	}

	private static void tick(MinecraftServer server) {
		int t = server.getTickCount();
		if (t % PLAYER_EVERY == 0) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				update(player);
			}
		}
		if (t % VILLAGER_EVERY == 0) {
			for (ServerLevel level : server.getAllLevels()) {
				for (Entity e : level.getAllEntities()) {
					if (e instanceof Villager v && v.isAlive() && grows(v)) {
						update(v);
					}
				}
			}
		}
	}

	/** Grows {@code entity} a stage when it's due, keeps a villager's trimmed, and sets the armour, the pace and what can be worn. */
	static void update(LivingEntity entity) {
		if (!grows(entity)) {
			modifiers(entity, TRIMMED);
			return;
		}
		long now = entity.level().getGameTime();
		Long since = entity.getAttached(SINCE);
		if (since == null) {
			entity.setAttached(SINCE, now);
			since = now;
		}
		int stage = stage(entity);
		if (now - since >= STAGE_TICKS && stage < cap(entity)) {
			stage++;
			set(entity, stage, now);
		}
		if (entity instanceof Villager v && housed(v) && stage >= LONG) {
			// one with a home keeps it short: chips it back themselves
			chip(v);
			stage = TRIMMED;
			set(entity, stage, now);
		}
		modifiers(entity, stage);
		if (stage >= OVERGROWN) {
			shed(entity, EquipmentSlot.HEAD);
			if (!bark(entity)) {
				shed(entity, EquipmentSlot.CHEST);
			}
		}
	}

	/** How far {@code entity} grows: all the way for a player and one without a home; a housed villager trims before. */
	private static int cap(LivingEntity entity) {
		if (entity instanceof Villager v && !housed(v)) {
			// a wild or poor one lets it run: long or overgrown, by who they are
			return (v.getUUID().getLeastSignificantBits() & 1L) == 0 ? LONG : OVERGROWN;
		}
		return OVERGROWN;
	}

	private static boolean housed(Villager v) {
		return v.getBrain().getMemoryInternal(MemoryModuleType.HOME).isPresent();
	}

	static void set(LivingEntity entity, int stage, long now) {
		entity.setAttached(STAGE, stage);
		entity.setAttached(SINCE, now);
		modifiers(entity, stage);
	}

	private static void modifiers(LivingEntity entity, int stage) {
		double share = bark(entity) ? BARK_SHARE : 1.0;
		modifier(entity.getAttribute(Attributes.ARMOR), ARMOUR_ID, ARMOUR[stage] * share, AttributeModifier.Operation.ADD_VALUE);
		modifier(entity.getAttribute(Attributes.MOVEMENT_SPEED), SLOW_ID, SLOW[stage] * share, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
	}

	private static void modifier(@Nullable AttributeInstance attribute, Identifier id, double amount, AttributeModifier.Operation op) {
		if (attribute == null) {
			return;
		}
		AttributeModifier now = attribute.getModifier(id);
		if (amount == 0.0) {
			if (now != null) {
				attribute.removeModifier(id);
			}
		} else if (now == null || now.amount() != amount) {
			attribute.addOrUpdateTransientModifier(new AttributeModifier(id, amount, op));
		}
	}

	/** Overgrown: what's worn in {@code slot} is pushed off, into the bag (or onto the ground when it's full). */
	private static void shed(LivingEntity entity, EquipmentSlot slot) {
		ItemStack worn = entity.getItemBySlot(slot);
		if (worn.isEmpty()) {
			return;
		}
		entity.setItemSlot(slot, ItemStack.EMPTY);
		if (entity instanceof ServerPlayer player) {
			if (!player.getInventory().add(worn)) {
				player.spawnAtLocation((ServerLevel) player.level(), worn);
			}
		} else {
			entity.spawnAtLocation((ServerLevel) entity.level(), worn);
		}
		entity.level().playSound(null, entity.getX(), entity.getY(), entity.getZ(), bark(entity) ? SoundEvents.WOOD_BREAK : SoundEvents.STONE_BREAK,
			SoundSource.PLAYERS, 0.8F, 0.7F);
	}

	/**
	 * Takes {@code entity}'s stone back a stage; drops what comes off at its feet.
	 * False when there's nothing to trim.
	 */
	static boolean trim(LivingEntity entity) {
		int stage = stage(entity);
		if (!grows(entity) || stage <= TRIMMED) {
			return false;
		}
		set(entity, stage - 1, entity.level().getGameTime());
		chip(entity);
		ServerLevel level = (ServerLevel) entity.level();
		var random = entity.getRandom();
		if (bark(entity)) {
			drop(level, entity, new ItemStack(Items.STICK, STICKS_MIN + random.nextInt(STICKS_MAX - STICKS_MIN + 1)));
			if (random.nextFloat() < SAPLING_CHANCE) {
				drop(level, entity, new ItemStack(Items.OAK_SAPLING));
			}
			return true;
		}
		drop(level, entity, new ItemStack(Items.COBBLESTONE, COBBLE_MIN + random.nextInt(COBBLE_MAX - COBBLE_MIN + 1)));
		HeritageVariants.Variant variant = HeritageVariants.of(entity);
		if (variant == HeritageVariants.Variant.OBSIDIAN && random.nextFloat() < OBSIDIAN_CHANCE) {
			drop(level, entity, new ItemStack(Items.OBSIDIAN));
		} else if (variant == HeritageVariants.Variant.MAGMAVEIN && random.nextFloat() < MAGMA_CHANCE) {
			drop(level, entity, new ItemStack(Items.MAGMA_CREAM));
		}
		if (Mana.attuned(entity) && random.nextFloat() < AMETHYST_CHANCE) {
			drop(level, entity, new ItemStack(Items.AMETHYST_SHARD));
		}
		return true;
	}

	/** The sound and the chips of a trim. */
	static void chip(LivingEntity entity) {
		ServerLevel level = (ServerLevel) entity.level();
		level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), bark(entity) ? SoundEvents.WOOD_BREAK : SoundEvents.STONE_BREAK,
			SoundSource.PLAYERS, 1.0F, 0.9F);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, stoneOf(entity).defaultBlockState()), entity.getX(),
			entity.getY() + entity.getBbHeight() * 0.8, entity.getZ(), 14, 0.3, 0.3, 0.3, 0.05);
	}

	/** The block a Stoneborn's chips look like (a Dryad's: bark). */
	static net.minecraft.world.level.block.Block stoneOf(Entity entity) {
		HeritageVariants.Variant variant = HeritageVariants.of(entity);
		if (variant == HeritageVariants.Variant.DRYAD) {
			return Blocks.OAK_LOG;
		}
		return variant == HeritageVariants.Variant.OBSIDIAN ? Blocks.OBSIDIAN : variant == HeritageVariants.Variant.MAGMAVEIN ? Blocks.MAGMA_BLOCK : Blocks.STONE;
	}

	private static void drop(ServerLevel level, LivingEntity at, ItemStack stack) {
		ItemEntity item = new ItemEntity(level, at.getX(), at.getY() + 0.5, at.getZ(), stack);
		item.setDefaultPickUpDelay();
		level.addFreshEntity(item);
	}

	/** For the talk: whether {@code player} has stone (or, {@code bark}, bark) to trim. */
	static boolean trimmable(ServerPlayer player, boolean bark) {
		return (bark ? bark(player) : stone(player)) && stage(player) > TRIMMED;
	}
}
