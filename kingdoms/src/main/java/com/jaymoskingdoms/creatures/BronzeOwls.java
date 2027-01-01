package com.jaymoskingdoms.creatures;

import com.jaymoskingdoms.player.skills.ClassTrees;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.tinker.MimicBench;
import com.jaymoskingdoms.tinker.MimicStudy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * The bronze owls (Mythos track k6, {@link BronzeOwl}): their entity, sounds (Mythos &amp; Mortals', MIT), the bronze core
 * that wakes one ({@link #CORE}: the labyrinth minotaur's drop, and now and then in a temple, a Pillared tomb or a harpies'
 * nest), the owl folded into an item ({@link #FOLDED}), and the two fittings.
 * <p>
 * The fittings (Andy, 2026-12-09: "Tinkerers + Mad Tinkerer"). A Tinkerer learns how a bronze owl is made by watching a woken
 * one at work, {@link MimicStudy#STUDY_TICKS} looking on calmly within {@link #STUDY_RANGE} blocks, as they study anything; then,
 * by a bench, they fit their own owl with the parts in hand: the <b>owl's eye</b> ({@link Fitting#EYE}: a spyglass, an amethyst
 * shard and {@link #FIT_BRONZE} bronze ingots) or the <b>bronze horn</b> ({@link Fitting#HORN}: an echo shard and
 * {@link #FIT_BRONZE} bronze ingots), Mythos' own recipes in bronze for its copper. Anyone else pays the Mad Tinkerer
 * {@link #FIT_SILVER} silver a fitting (his talk menu, in Jaymo's Powers, {@link #madTinkererFit}).
 * <p>
 * Seeing through it ({@link Sight}, {@link Pilot}): its owner sneaks and uses a spyglass with their eyed owl within
 * {@link #SIGHT_REACH} blocks, and looks out through it and flies it for 30 s (Mythos' numbers), with night vision; the body
 * stays where it stood. Drop (Q) comes back early, and so does a blow to the body.
 */
public final class BronzeOwls {
	static final double STUDY_RANGE = 16.0, CALM_SPEED = 0.03, SIGHT_REACH = 16.0;
	public static final int FIT_BRONZE = 2, FIT_SILVER = 20;
	/** The study's key in a Tinkerer's notebook ({@link MimicStudy#STUDIED}). */
	public static final String STUDY_KEY = "bronze_owl";
	static final Identifier BRONZE_INGOT = Identifier.fromNamespaceAndPath("jaymospowers", "bronze_ingot");

	public static EntityType<BronzeOwl> BRONZE_OWL;
	public static Item CORE, FOLDED, EGG;
	public static SoundEvent AMBIENT, AWAKE, DEATH, DIVE, FLAP, HURT, PERCH, RELEASE, SCREECH_CHARGE, SCREECH_RELEASE, STORE;

	/** Who looks through which owl now. */
	private static final Map<UUID, BronzeOwl> SEEING = new HashMap<>();

	/** The two fittings, and the part held in the hand that fits each. */
	public enum Fitting {
		EYE(Items.SPYGLASS), HORN(Items.ECHO_SHARD);

		final Item held;

		Fitting(Item held) {
			this.held = held;
		}

		static @Nullable Fitting of(ItemStack stack) {
			for (Fitting f : values()) {
				if (stack.is(f.held)) {
					return f;
				}
			}
			return null;
		}

		String key() {
			return this == EYE ? "eye" : "horn";
		}
	}

	/** Server → owner: look out through owl {@code entity} (-1: come home). */
	public record Sight(int entity) implements CustomPacketPayload {
		public static final Type<Sight> TYPE = new Type<>(JaymosKingdoms.id("bronze_owl_sight"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Sight> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Sight::entity, Sight::new);

		@Override
		public Type<Sight> type() {
			return TYPE;
		}
	}

	/** Owner → server, each tick while looking through it: where they look, the keys held, and what they did. */
	public record Pilot(float yaw, float pitch, int keys, int act) implements CustomPacketPayload {
		public static final int FORWARD = 1, BACK = 2, LEFT = 4, RIGHT = 8, UP = 16, DOWN = 32;
		public static final int STRIKE = 1, SCREECH = 2, END = 4;
		public static final Type<Pilot> TYPE = new Type<>(JaymosKingdoms.id("bronze_owl_pilot"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Pilot> CODEC = StreamCodec.composite(ByteBufCodecs.FLOAT, Pilot::yaw,
			ByteBufCodecs.FLOAT, Pilot::pitch, ByteBufCodecs.VAR_INT, Pilot::keys, ByteBufCodecs.VAR_INT, Pilot::act, Pilot::new);

		@Override
		public Type<Pilot> type() {
			return TYPE;
		}
	}

	private BronzeOwls() {
	}

	public static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("bronze_owl"));
		BRONZE_OWL = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.of(BronzeOwl::new, MobCategory.MISC)
			.sized(0.6F, 0.9F).fireImmune().clientTrackingRange(10).build(key));
		FabricDefaultAttributeRegistry.register(BRONZE_OWL, BronzeOwl.createAttributes());

		AMBIENT = sound("ambient");
		AWAKE = sound("awake");
		DEATH = sound("death");
		DIVE = sound("dive");
		FLAP = sound("flap");
		HURT = sound("hurt");
		PERCH = sound("perch");
		RELEASE = sound("release");
		SCREECH_CHARGE = sound("screech_charge");
		SCREECH_RELEASE = sound("screech_release");
		STORE = sound("store");

		CORE = item("bronze_core", new Item.Properties().stacksTo(16), Item::new);
		FOLDED = item("folded_bronze_owl", new Item.Properties().stacksTo(1).fireResistant(), FoldedOwl::new);
		ResourceKey<Item> egg = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("bronze_owl_spawn_egg"));
		EGG = Registry.register(BuiltInRegistries.ITEM, egg, new SpawnEggItem(new Item.Properties().spawnEgg(BRONZE_OWL).setId(egg)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(output -> output.accept(EGG));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> output.accept(CORE));

		PayloadTypeRegistry.clientboundPlay().register(Sight.TYPE, Sight.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Pilot.TYPE, Pilot.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Pilot.TYPE, (payload, context) -> {
			BronzeOwl owl = SEEING.get(context.player().getUUID());
			if (owl == null) {
				return;
			}
			if ((payload.act() & Pilot.END) != 0) {
				endSight(owl);
			} else {
				owl.pilotInput(payload.yaw(), payload.pitch(), payload.keys(), payload.act());
			}
		});
		// sneak and use a spyglass: look out through your owl
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (level.isClientSide() || !(player instanceof ServerPlayer sp) || !sp.isShiftKeyDown() || !player.getItemInHand(hand).is(Items.SPYGLASS)) {
				return InteractionResult.PASS;
			}
			BronzeOwl owl = nearestOwn(sp, SIGHT_REACH, true);
			if (owl == null) {
				return InteractionResult.PASS;
			}
			startSight(sp, owl);
			return InteractionResult.SUCCESS_SERVER;
		});
		// a blow to the body left standing brings its mind home
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof ServerPlayer player && taken > 0.0F) {
				BronzeOwl owl = SEEING.get(player.getUUID());
				if (owl != null) {
					endSight(owl);
				}
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			BronzeOwl owl = SEEING.get(handler.player.getUUID());
			if (owl != null) {
				endSight(owl);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(BronzeOwls::study);
	}

	private static SoundEvent sound(String name) {
		Identifier id = JaymosKingdoms.id("bronze_owl." + name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}

	private static Item item(String name, Item.Properties properties, java.util.function.Function<Item.Properties, Item> make) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, make.apply(properties.setId(key)));
	}

	/** Whether {@code stack} is a bronze ingot (Jaymo's Powers'), which heals an owl and goes into its fittings. */
	static boolean bronze(ItemStack stack) {
		return !stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(BRONZE_INGOT);
	}

	/** {@code player}'s nearest woken owl within {@code reach} blocks (with the eye fitted, if {@code eyed}), or null. */
	static @Nullable BronzeOwl nearestOwn(ServerPlayer player, double reach, boolean eyed) {
		BronzeOwl best = null;
		double bestDist = Double.MAX_VALUE;
		for (BronzeOwl owl : player.level().getEntitiesOfClass(BronzeOwl.class, player.getBoundingBox().inflate(reach),
			o -> o.isAlive() && o.ownedBy(player) && !o.dormant() && !o.waking())) {
			if (eyed && !owl.hasEye()) {
				continue;
			}
			double d = owl.distanceToSqr(player);
			if (d < bestDist) {
				best = owl;
				bestDist = d;
			}
		}
		return best;
	}

	// ---- seeing through it ---------------------------------------------------------------------------------------------

	static void startSight(ServerPlayer player, BronzeOwl owl) {
		if (SEEING.containsKey(player.getUUID()) || owl.pilot != null) {
			return;
		}
		if (owl.sightCooldown > 0) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.bronze_owl.sight_tired"));
			return;
		}
		player.stopUsingItem();
		SEEING.put(player.getUUID(), owl);
		owl.possess(player);
		player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, BronzeOwl.SIGHT_TICKS + 20, 0, false, false, true));
		ServerPlayNetworking.send(player, new Sight(owl.getId()));
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.bronze_owl.sight"));
	}

	/** Whoever looks through {@code owl} comes home. */
	static void endSight(BronzeOwl owl) {
		ServerPlayer player = owl.pilot;
		owl.release();
		if (player == null) {
			return;
		}
		SEEING.remove(player.getUUID());
		player.removeEffect(MobEffects.NIGHT_VISION);
		if (!player.hasDisconnected()) {
			ServerPlayNetworking.send(player, new Sight(-1));
		}
	}

	// ---- folding --------------------------------------------------------------------------------------------------------

	/** {@code owl} folds itself away into an item in its owner's hand. */
	static void fold(ServerPlayer player, BronzeOwl owl) {
		if (owl.pilot != null || !(owl.level() instanceof ServerLevel level)) {
			return;
		}
		TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
		if (!owl.saveAsPassenger(out)) {
			return;
		}
		CompoundTag body = out.buildResult();
		ItemStack stack = new ItemStack(FOLDED);
		CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.put("Owl", body));
		owl.playSound(STORE, 1.0F, 1.0F);
		owl.discard();
		if (!player.getInventory().add(stack)) {
			player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
	}

	/** An owl folded small: set it down on a block and it unfolds there, its owner's still. */
	static final class FoldedOwl extends Item {
		FoldedOwl(Item.Properties properties) {
			super(properties);
		}

		@Override
		public InteractionResult useOn(UseOnContext context) {
			if (!(context.getPlayer() instanceof ServerPlayer player) || !(context.getLevel() instanceof ServerLevel level)) {
				return InteractionResult.SUCCESS;
			}
			ItemStack stack = context.getItemInHand();
			CustomData data = stack.get(DataComponents.CUSTOM_DATA);
			CompoundTag body = data == null ? null : data.copyTag().getCompound("Owl").orElse(null);
			if (body == null) {
				return InteractionResult.FAIL;
			}
			String owner = body.getStringOr("OwlOwner", "");
			if (!owner.isEmpty() && !owner.equals(player.getUUID().toString()) && !player.isCreative()) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.bronze_owl.not_yours"));
				return InteractionResult.FAIL;
			}
			BlockPos at = context.getClickedPos().relative(context.getClickedFace());
			Entity loaded = EntityType.loadEntityRecursive(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), body), level,
				EntitySpawnReason.LOAD, e -> {
					e.snapTo(at.getX() + 0.5, at.getY() + 0.2, at.getZ() + 0.5, player.getYRot() + 180.0F, 0.0F);
					return e;
				});
			if (!(loaded instanceof BronzeOwl owl)) {
				return InteractionResult.FAIL;
			}
			// a fresh one, not the old body come back (two of it must never be in the world at once)
			owl.setUUID(UUID.randomUUID());
			if (!level.addFreshEntity(owl)) {
				return InteractionResult.FAIL;
			}
			owl.playSound(RELEASE, 1.0F, 1.0F);
			stack.consume(1, player);
			return InteractionResult.SUCCESS_SERVER;
		}
	}

	// ---- study and fittings -----------------------------------------------------------------------------------------

	/** Whether {@code player} knows how a bronze owl is made. */
	public static boolean knows(Player player) {
		return player.isCreative() || player.getAttachedOrElse(MimicStudy.STUDIED, Map.<String, Integer>of()).getOrDefault(STUDY_KEY, 0) >= MimicStudy.STUDY_TICKS;
	}

	/** Each second, a Tinkerer looking on calmly at a woken owl at work studies it. */
	private static void study(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!(player.level() instanceof ServerLevel level) || !player.isAlive() || player.isSpectator()
				|| (level.getGameTime() + player.getId()) % 20 != 0 || !Classes.is(player, PlayerClass.TINKERER) || knows(player)) {
				continue;
			}
			boolean calm = player.isShiftKeyDown() || player.getDeltaMovement().horizontalDistance() < CALM_SPEED || com.jaymoskingdoms.fight.pathing.Pace.slow(player);
			if (!calm) {
				continue;
			}
			List<BronzeOwl> seen = level.getEntitiesOfClass(BronzeOwl.class, player.getBoundingBox().inflate(STUDY_RANGE),
				o -> o.isAlive() && !o.dormant() && !o.waking() && player.hasLineOfSight(o));
			if (seen.isEmpty()) {
				continue;
			}
			int ticks = com.jaymoskingdoms.player.skills.TinkerPerks.study(player, 20);
			Map<String, Integer> studied = new HashMap<>(player.getAttachedOrElse(MimicStudy.STUDIED, Map.<String, Integer>of()));
			int before = studied.getOrDefault(STUDY_KEY, 0);
			studied.put(STUDY_KEY, Math.min(MimicStudy.STUDY_TICKS, before + ticks));
			player.setAttached(MimicStudy.STUDIED, studied);
			if (before + ticks >= MimicStudy.STUDY_TICKS) {
				ClassTrees.give(player, PlayerClass.TINKERER, ClassTrees.XP_STUDIED);
				level.sendParticles(ParticleTypes.WAX_ON, player.getX(), player.getY(1.0), player.getZ(), 14, 0.4, 0.5, 0.4, 0.02);
				level.playSound(null, player.getX(), player.getY(), player.getZ(), net.minecraft.sounds.SoundEvents.BOOK_PAGE_TURN,
					net.minecraft.sounds.SoundSource.PLAYERS, 1.0F, 1.0F);
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.bronze_owl.studied"));
			}
		}
	}

	/** A Tinkerer, part in hand, fits their own owl at a bench. */
	static void benchFit(ServerPlayer player, BronzeOwl owl, Fitting fitting) {
		String said;
		if (!Classes.is(player, PlayerClass.TINKERER) && !player.isCreative()) {
			said = "not_tinkerer";
		} else if (!knows(player)) {
			said = "unstudied";
		} else if (!MimicBench.nearBench(player)) {
			said = "no_bench";
		} else if (fitting == Fitting.EYE ? owl.hasEye() : owl.hasHorn()) {
			said = "has_" + fitting.key();
		} else if (!hasParts(player, fitting)) {
			said = "parts_" + fitting.key();
		} else {
			if (!player.hasInfiniteMaterials()) {
				take(player, fitting.held, 1);
				if (fitting == Fitting.EYE) {
					take(player, Items.AMETHYST_SHARD, 1);
				}
				take(player, BuiltInRegistries.ITEM.getValue(BRONZE_INGOT), FIT_BRONZE);
			}
			owl.fit(fitting);
			ClassTrees.give(player, PlayerClass.TINKERER, ClassTrees.XP_MADE);
			said = "fitted_" + fitting.key();
		}
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.bronze_owl." + said));
	}

	private static boolean hasParts(ServerPlayer player, Fitting fitting) {
		if (player.hasInfiniteMaterials()) {
			return true;
		}
		Item bronze = BuiltInRegistries.ITEM.getValue(BRONZE_INGOT);
		return count(player, fitting.held) >= 1 && count(player, bronze) >= FIT_BRONZE
			&& (fitting != Fitting.EYE || count(player, Items.AMETHYST_SHARD) >= 1);
	}

	private static int count(Player player, Item item) {
		int n = 0;
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			ItemStack s = player.getInventory().getItem(i);
			if (s.is(item)) {
				n += s.getCount();
			}
		}
		return n;
	}

	private static void take(Player player, Item item, int n) {
		for (int i = 0; i < player.getInventory().getContainerSize() && n > 0; i++) {
			ItemStack s = player.getInventory().getItem(i);
			if (s.is(item)) {
				int t = Math.min(n, s.getCount());
				s.shrink(t);
				n -= t;
			}
		}
	}

	// ---- the Mad Tinkerer (Jaymo's Powers calls these by reflection, from his talk menu) -----------------------------------

	/** Whether {@code player} has a woken owl of their own near to show him. */
	public static boolean hasOwlNear(ServerPlayer player) {
		return nearestOwn(player, SIGHT_REACH, false) != null;
	}

	/** His price for one fitting, in the coin of the place. */
	public static Component fitPrice(ServerPlayer player) {
		return Money.text(player, Money.worth(FIT_SILVER));
	}

	/**
	 * He fits {@code player}'s nearest owl with the eye ({@code which} 0) or the horn (1), for {@link #FIT_SILVER} silver: what he
	 * says back.
	 */
	public static Component madTinkererFit(ServerPlayer player, LivingEntity npc, int which) {
		Fitting fitting = which == 0 ? Fitting.EYE : Fitting.HORN;
		BronzeOwl owl = nearestOwn(player, SIGHT_REACH, false);
		if (owl == null || !npc.isAlive() || npc.distanceTo(player) > 8.0) {
			return Component.translatable("talk.jaymoskingdoms.bronze_owl.tinkerer.no_owl");
		}
		if (fitting == Fitting.EYE ? owl.hasEye() : owl.hasHorn()) {
			return Component.translatable("talk.jaymoskingdoms.bronze_owl.tinkerer.has_" + fitting.key());
		}
		if (!Money.charge(player, Money.worth(FIT_SILVER))) {
			return Component.translatable("talk.jaymoskingdoms.bronze_owl.tinkerer.poor");
		}
		owl.fit(fitting);
		return Component.translatable("talk.jaymoskingdoms.bronze_owl.tinkerer.fitted_" + fitting.key());
	}
}
