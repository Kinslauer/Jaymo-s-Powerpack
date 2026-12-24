package com.jaymoskingdoms.wild;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.primal.EagleNests;
import com.jaymoskingdoms.primal.LogSnake;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBiomeTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.TurtleEggBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Primal's snake ways (Andy's picks {@code ot_music}, {@code ot_chest} and {@code ot_eggs}), on the pack's snakes
 * ({@code nature/snakes}):
 * <ul>
 * <li><b>Music.</b> A jukebox, a note block, a horn, a bard's lute or a whistle within {@link #HEARS} holds a snake: it sways,
 * faces it, forgets whom it was after and bites nobody till the music stops. A blow breaks it, for {@link #DEAF}.</li>
 * <li><b>The chest.</b> One old chest in {@link #CHEST_ODDS} in a ruin, a temple, a tomb or a mine has a snake in it, that
 * comes out as you first open it ({@link #old}); never in homes or towns.</li>
 * <li><b>Eggs.</b> A hungry one creeps to eggs near it: an eagle's nest, turtles' eggs, or a hen's egg lying about, and
 * swallows one. An eagle whose nest it robs goes for it.</li>
 * </ul>
 */
public final class SnakeWays {
	static final double HEARS = 12.0;
	/** How long each keeps it swaying (ticks): a jukebox (which sounds each second), a note, a horn or a whistle. */
	static final int JUKEBOX = 45, NOTE = 80, HORN = 200, WHISTLE = 100;
	static final long DEAF = 200L;
	static final int CHEST_ODDS = 10;
	static final int LOOK_EVERY = 100, EGG_LOOK = 8, EGG_UP = 4, TRIP = 300;
	static final double CREEP = 0.8, REACH = 1.2;

	private static final List<String> OLD = List.of("temple", "ruin", "tomb", "crypt", "catacomb", "mineshaft", "mine", "dungeon", "pyramid",
		"stronghold", "cairn");
	private static final List<String> LIVED_IN = List.of("village", "town", "home", "house", "camp", "sky", "future", "nether", "bastion", "sentry",
		"trial", "underwater", "sunken", "ocean", "toxic", "irradiated", "igloo");
	private static final TagKey<net.minecraft.world.item.Item> EGG_ITEMS = TagKey.create(Registries.ITEM, JaymosKingdoms.id("snake_eggs"));
	private static final Identifier HISS = Identifier.fromNamespaceAndPath("naturalist", "entity.snake.hiss");

	private static final Identifier ANACONDA = Identifier.fromNamespaceAndPath("alexsmobs", "anaconda");

	/** Snakes swaying: toward where. */
	private static final Map<Mob, Vec3> SWAYING = new WeakHashMap<>();
	private static final Map<Mob, Long> DEAF_TILL = new WeakHashMap<>();

	private SnakeWays() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(SnakeWays::tick);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(source.getEntity() instanceof Mob m && swaying(m)));
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (taken > 0.0F && entity instanceof Mob snake && SWAYING.remove(snake) != null) {
				DEAF_TILL.put(snake, snake.level().getGameTime() + DEAF);
				Postures.release(snake);
			}
		});
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
			if (table.unwrapKey().filter(k -> old(k.identifier())).isEmpty() || !(context.getOptional(LootContextParams.THIS_ENTITY) instanceof ServerPlayer opener)) {
				return;
			}
			Vec3 at = context.getOptional(LootContextParams.ORIGIN);
			ServerLevel level = context.getLevel();
			if (at == null || level.dimension() != Level.OVERWORLD || context.getRandom().nextInt(CHEST_ODDS) != 0) {
				return;
			}
			BlockState chest = level.getBlockState(BlockPos.containing(at));
			if (chest.getBlock() instanceof ChestBlock || chest.getBlock() instanceof BarrelBlock
				// (a mineshaft's chests stand in minecarts)
				|| !level.getEntitiesOfClass(MinecartChest.class, AABB.ofSize(at, 1.0, 1.0, 1.0)).isEmpty()) {
				inTheChest(level, BlockPos.containing(at), opener);
			}
		});
	}

	// ---- music -------------------------------------------------------------------------------------------------------

	/** (From every game event, {@code Awareness.heard}) music, if it is any. */
	public static void heard(ServerLevel level, Holder<GameEvent> event, Vec3 at) {
		int ticks = event == GameEvent.JUKEBOX_PLAY ? JUKEBOX : event == GameEvent.NOTE_BLOCK_PLAY ? NOTE : event == GameEvent.INSTRUMENT_PLAY ? HORN : 0;
		if (ticks > 0) {
			music(level, at, ticks);
		}
	}

	/** (From {@code Hearing.emote}) somebody whistles. */
	public static void whistled(ServerLevel level, Vec3 at) {
		music(level, at, WHISTLE);
	}

	/** Music at {@code at}, for {@code ticks}: every snake that hears it sways. */
	public static void music(ServerLevel level, Vec3 at, int ticks) {
		for (Mob snake : Nature.of(Nature.SNAKES)) {
			if (snake.level() == level && snake.position().distanceToSqr(at) <= HEARS * HEARS) {
				sway(snake, at, ticks);
			}
		}
	}

	static void sway(Mob snake, Vec3 at, int ticks) {
		if (snake.isNoAi() || snake.isPassenger() || DEAF_TILL.getOrDefault(snake, Long.MIN_VALUE) > snake.level().getGameTime()) {
			return;
		}
		SWAYING.put(snake, at);
		// (the anaconda is drawn in many parts that don't turn together: it only lies still; the log snake has a dance of its own)
		Postures.hold(snake, snake instanceof LogSnake || ANACONDA.equals(BuiltInRegistries.ENTITY_TYPE.getKey(snake.getType())) ? Postures.Kind.STILL : Postures.Kind.SWAY, ticks);
		Postures.forget(snake);
	}

	/** Whether {@code m} is a snake held by music. */
	public static boolean swaying(Mob m) {
		return !SWAYING.isEmpty() && SWAYING.containsKey(m);
	}

	private static void tick(MinecraftServer server) {
		int t = server.getTickCount();
		if (!SWAYING.isEmpty()) {
			for (Mob snake : SWAYING.keySet().toArray(Mob[]::new)) {
				if (snake == null) {
					continue;
				}
				if (!snake.isAlive() || !Postures.held(snake)) {
					SWAYING.remove(snake);
					continue;
				}
				Vec3 at = SWAYING.get(snake);
				snake.getLookControl().setLookAt(at.x, at.y, at.z);
				Postures.forget(snake);
				if (t % 20 == 0 && snake.level() instanceof ServerLevel level) {
					level.sendParticles(ParticleTypes.NOTE, snake.getX(), snake.getY() + snake.getBbHeight() + 0.3, snake.getZ(), 1, 0.2, 0.1, 0.2, 1.0);
				}
			}
		}
		if (t % LOOK_EVERY == 0) {
			for (Mob snake : Nature.of(Nature.SNAKES)) {
				if (snake.level() instanceof ServerLevel level) {
					eggs(level, snake);
				}
			}
		}
	}

	// ---- eggs --------------------------------------------------------------------------------------------------------

	static void eggs(ServerLevel level, Mob snake) {
		if (!Nature.free(snake) || Trips.on(snake) || snake.isSleeping() || FedPredators.fed(snake)) {
			return;
		}
		ItemEntity lying = null;
		for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, snake.getBoundingBox().inflate(EGG_LOOK), e -> e.isAlive() && egg(e))) {
			if (lying == null || e.distanceToSqr(snake) < lying.distanceToSqr(snake)) {
				lying = e;
			}
		}
		if (lying != null) {
			ItemEntity one = lying;
			Trips.go(snake, one.position(), REACH, CREEP, TRIP, () -> {
				if (one.isAlive() && egg(one)) {
					one.getItem().shrink(1);
					if (one.getItem().isEmpty()) {
						one.discard();
					} else {
						one.setItem(one.getItem().copy());
					}
					swallow(level, snake);
				}
			});
			return;
		}
		if (!level.getGameRules().get(GameRules.MOB_GRIEFING)) {
			return;
		}
		BlockPos nest = Trips.nearest(snake.blockPosition(), EGG_LOOK, EGG_UP, p -> Loaded.made(level, p) && clutch(level, p));
		if (nest != null) {
			Trips.go(snake, Vec3.atBottomCenterOf(nest), REACH, CREEP, TRIP, () -> {
				if (!clutch(level, nest)) {
					return;
				}
				BlockState state = level.getBlockState(nest);
				if (state.is(Blocks.TURTLE_EGG)) {
					int eggs = state.getValue(TurtleEggBlock.EGGS);
					if (eggs > 1) {
						level.setBlock(nest, state.setValue(TurtleEggBlock.EGGS, eggs - 1), 2);
					} else {
						level.destroyBlock(nest, false, snake);
					}
				} else {
					EagleNests.eggTaken(level, nest, snake);
				}
				swallow(level, snake);
			});
		}
	}

	private static boolean egg(ItemEntity e) {
		return e.getItem().is(ItemTags.EGGS) || e.getItem().is(EGG_ITEMS);
	}

	private static boolean clutch(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.is(Blocks.TURTLE_EGG) || EagleNests.eggsIn(state);
	}

	private static void swallow(ServerLevel level, Mob snake) {
		level.playSound(null, snake.getX(), snake.getY(), snake.getZ(), SoundEvents.TURTLE_EGG_BREAK, SoundSource.NEUTRAL, 0.7F, 0.8F);
		FedPredators.feed(snake);
	}

	// ---- the chest ---------------------------------------------------------------------------------------------------

	/** Whether {@code table} fills the chests of some old, empty place: by its name, so other mods' ruins count too. */
	static boolean old(Identifier table) {
		String path = table.getPath().toLowerCase(Locale.ROOT);
		if (!path.contains("chest") || LIVED_IN.stream().anyMatch(path::contains)) {
			return false;
		}
		return OLD.stream().anyMatch(path::contains);
	}

	/** A snake comes up out of {@code chest} at {@code opener}. */
	private static void inTheChest(ServerLevel level, BlockPos chest, ServerPlayer opener) {
		EntityType<?> type = kind(level, chest);
		if (type == null || !(type.create(level, EntitySpawnReason.TRIGGERED) instanceof Mob snake)) {
			return;
		}
		Vec3 up = Vec3.atBottomCenterOf(chest.above());
		snake.snapTo(up.x, up.y, up.z, opener.getYRot() + 180.0F, 0.0F);
		if (!level.noCollision(snake)) {
			Vec3 before = opener.position().add(up.subtract(opener.position()).multiply(0.5, 0.0, 0.5));
			snake.snapTo(before.x, before.y, before.z, opener.getYRot() + 180.0F, 0.0F);
		}
		snake.finalizeSpawn(level, level.getCurrentDifficultyAt(chest), EntitySpawnReason.TRIGGERED, null);
		snake.setBaby(false);
		if (!level.addFreshEntity(snake)) {
			return;
		}
		Vec3 out = opener.position().subtract(snake.position()).multiply(1.0, 0.0, 1.0).normalize().scale(0.2);
		snake.setDeltaMovement(out.x, 0.25, out.z);
		snake.needsSync = true;
		SoundEvent hiss = BuiltInRegistries.SOUND_EVENT.getOptional(HISS).orElse(SoundEvents.CAT_HISS_BABY.value());
		level.playSound(null, snake.getX(), snake.getY(), snake.getZ(), hiss, SoundSource.HOSTILE, 1.2F, 1.0F);
		if (!opener.isCreative() && !opener.isSpectator()) {
			snake.setTarget(opener);
		}
	}

	/** The snake of that country: a rattlesnake where it's dry, else Naturalist's (whose colours go by the land). Null without any. */
	private static @Nullable EntityType<?> kind(ServerLevel level, BlockPos at) {
		var biome = level.getBiome(at);
		List<Identifier> kinds = new ArrayList<>();
		Identifier natural = Identifier.fromNamespaceAndPath("naturalist", "snake");
		if (biome.is(ConventionalBiomeTags.IS_DESERT) || biome.is(BiomeTags.IS_BADLANDS)) {
			kinds.add(Identifier.fromNamespaceAndPath("cubeanimals", "rattlesnake"));
			kinds.add(Identifier.fromNamespaceAndPath("alexsmobs", "rattlesnake"));
			kinds.add(natural);
		} else {
			kinds.add(natural);
			kinds.add(Identifier.fromNamespaceAndPath("cubeanimals", "rattlesnake"));
			kinds.add(Identifier.fromNamespaceAndPath("alexsmobs", "rattlesnake"));
		}
		for (Identifier id : kinds) {
			EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
			if (type != null) {
				return type;
			}
		}
		return null;
	}
}
