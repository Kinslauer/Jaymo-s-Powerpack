package com.jaymoskingdoms.equestrian;

import com.jaymoskingdoms.JaymosKingdoms;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * The wild pegasi (Mythos track k4, {@link Pegasus}): their entity, sounds (Mythos &amp; Mortals', MIT), spawn egg, the
 * golden bridle that wins one, and its Wind Surge. They spawn on their own in {@link #HAUNTS} (meadows, groves, jagged and
 * stony peaks, windswept hills: Mythos' biomes) at {@link #WEIGHT}, one at a time, and only at {@link #MIN_SPAWN_Y} and over
 * under open sky. The golden bridle comes from the labyrinth's minotaur (its loot table).
 * <p>The Wind Surge: flying a tamed, saddled pegasus, press sprint and it bursts forward for {@link #SURGE_TICKS}, ramming
 * what it meets ({@link #SURGE_DAMAGE} and a shove, once each); then {@link #SURGE_COOLDOWN} before the next. The rider's
 * client drives the burst (it steers the flight, {@code MythicMountsClient}) and asks here; this side checks it, times it
 * and deals the blows.
 */
public final class Pegasi {
	public static final TagKey<Biome> HAUNTS = TagKey.create(Registries.BIOME, JaymosKingdoms.id("pegasus_haunts"));
	/** Mythos' spawn weight and group, and its height rule. */
	static final int WEIGHT = 5, GROUP_MIN = 1, GROUP_MAX = 1;
	public static final int MIN_SPAWN_Y = 100;
	/** The Wind Surge: how long (ticks), its ram and shove, and the wait before the next (ticks). */
	public static final int SURGE_TICKS = 8;
	static final float SURGE_DAMAGE = 6.0F;
	static final double SURGE_KNOCKBACK = 1.2;
	public static final int SURGE_COOLDOWN = 6 * 20;

	public static EntityType<Pegasus> PEGASUS;
	public static Item PEGASUS_EGG, GOLDEN_BRIDLE;
	public static SoundEvent AMBIENT, DASH, LANDING, TAKE_OFF, WING_FLAP;

	/** Surges under way (pegasus id to ticks left), what each has struck, and when each may surge again (game time). */
	private static final Map<UUID, Integer> SURGING = new HashMap<>();
	private static final Map<UUID, Set<UUID>> STRUCK = new HashMap<>();
	private static final Map<UUID, Long> READY = new HashMap<>();

	/** Rider to server: the Wind Surge was called. */
	public record Surge() implements CustomPacketPayload {
		public static final Type<Surge> TYPE = new Type<>(JaymosKingdoms.id("pegasus_surge"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Surge> CODEC = StreamCodec.unit(new Surge());

		@Override
		public Type<Surge> type() {
			return TYPE;
		}
	}

	private Pegasi() {
	}

	public static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("pegasus"));
		PEGASUS = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.of(Pegasus::new, MobCategory.CREATURE)
			.sized(1.3964844F, 1.6F).eyeHeight(1.52F).clientTrackingRange(10).build(key));
		FabricDefaultAttributeRegistry.register(PEGASUS, Pegasus.createAttributes());
		SpawnPlacements.register(PEGASUS, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Pegasus::canSpawn);
		BiomeModifications.addSpawn(BiomeSelectors.tag(HAUNTS), MobCategory.CREATURE, PEGASUS, WEIGHT, GROUP_MIN, GROUP_MAX);

		AMBIENT = sound("ambient");
		DASH = sound("dash");
		LANDING = sound("landing");
		TAKE_OFF = sound("take_off");
		WING_FLAP = sound("wing_flap");

		ResourceKey<Item> egg = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("pegasus_spawn_egg"));
		PEGASUS_EGG = Registry.register(BuiltInRegistries.ITEM, egg, new SpawnEggItem(new Item.Properties().spawnEgg(PEGASUS).setId(egg)));
		ResourceKey<Item> bridle = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("golden_bridle"));
		GOLDEN_BRIDLE = Registry.register(BuiltInRegistries.ITEM, bridle, new Item(new Item.Properties().stacksTo(1).setId(bridle)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(output -> output.accept(PEGASUS_EGG));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> output.accept(GOLDEN_BRIDLE));

		// fitting the bridle: use it on its back while it bucks
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (!player.getItemInHand(hand).is(GOLDEN_BRIDLE) || !(player.getVehicle() instanceof Pegasus pegasus)) {
				return InteractionResult.PASS;
			}
			if (!(player instanceof ServerPlayer rider)) {
				return InteractionResult.SUCCESS;
			}
			if (pegasus.bridle(rider)) {
				player.getItemInHand(hand).consume(1, player);
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});

		PayloadTypeRegistry.serverboundPlay().register(Surge.TYPE, Surge.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Surge.TYPE, (payload, context) -> surge(context.player()));
		ServerTickEvents.END_SERVER_TICK.register(Pegasi::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SURGING.clear();
			STRUCK.clear();
			READY.clear();
		});
	}

	private static SoundEvent sound(String name) {
		Identifier id = JaymosKingdoms.id("pegasus." + name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}

	/** Whether {@code pegasus} can carry its rider in flight: tamed and saddled (the reins to steer it by). */
	public static boolean flies(Pegasus pegasus) {
		return pegasus.isTamed() && pegasus.isSaddled();
	}

	/** The rider calls the Wind Surge: it must be flying their own saddled pegasus, and rested from the last. */
	static void surge(ServerPlayer player) {
		if (!(player.getVehicle() instanceof Pegasus pegasus) || pegasus.getControllingPassenger() != player || !flies(pegasus)
			|| pegasus.onGround() || !pegasus.isNoGravity() || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		UUID id = pegasus.getUUID();
		long now = level.getGameTime();
		if (SURGING.containsKey(id) || now < READY.getOrDefault(id, 0L)) {
			return;
		}
		SURGING.put(id, SURGE_TICKS);
		STRUCK.put(id, new HashSet<>());
		READY.put(id, now + SURGE_COOLDOWN);
		level.playSound(null, pegasus.blockPosition(), DASH, SoundSource.NEUTRAL, 1.2F, 1.0F);
	}

	private static void tick(MinecraftServer server) {
		for (Iterator<Map.Entry<UUID, Integer>> it = SURGING.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Integer> entry = it.next();
			Pegasus pegasus = find(server, entry.getKey());
			int left = entry.getValue() - 1;
			if (pegasus == null || left < 0 || !pegasus.isAlive()) {
				it.remove();
				STRUCK.remove(entry.getKey());
				continue;
			}
			entry.setValue(left);
			ram((ServerLevel) pegasus.level(), pegasus, STRUCK.computeIfAbsent(entry.getKey(), k -> new HashSet<>()));
		}
		long now = server.overworld().getGameTime();
		READY.values().removeIf(at -> at < now - 20L * 60L);
	}

	private static Pegasus find(MinecraftServer server, UUID id) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.getVehicle() instanceof Pegasus pegasus && pegasus.getUUID().equals(id)) {
				return pegasus;
			}
		}
		return null;
	}

	/** One tick of the surge: a wake of wind, and a blow to whatever it runs into. */
	private static void ram(ServerLevel level, Pegasus pegasus, Set<UUID> struck) {
		Vec3 ahead = pegasus.getLookAngle().multiply(1.0, 0.0, 1.0);
		ahead = ahead.lengthSqr() < 1.0E-4 ? Vec3.ZERO : ahead.normalize();
		level.sendParticles(ParticleTypes.CLOUD, pegasus.getX() - ahead.x, pegasus.getY(0.6), pegasus.getZ() - ahead.z, 4, 0.6, 0.3, 0.6, 0.02);
		LivingEntity rider = pegasus.getControllingPassenger();
		for (LivingEntity hit : level.getEntitiesOfClass(LivingEntity.class, pegasus.getBoundingBox().inflate(0.8).expandTowards(ahead),
			e -> e != pegasus && e != rider && !e.isPassengerOfSameVehicle(pegasus) && e.isAlive() && !struck.contains(e.getUUID()))) {
			struck.add(hit.getUUID());
			var source = rider instanceof ServerPlayer p ? level.damageSources().playerAttack(p) : level.damageSources().mobAttack(pegasus);
			hit.hurtServer(level, source, SURGE_DAMAGE);
			hit.knockback(SURGE_KNOCKBACK, -ahead.x, -ahead.z, source, SURGE_DAMAGE);
			level.sendParticles(ParticleTypes.GUST, hit.getX(), hit.getY(0.5), hit.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
		}
	}
}
