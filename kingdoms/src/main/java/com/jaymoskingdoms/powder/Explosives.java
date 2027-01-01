package com.jaymoskingdoms.powder;

import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.player.skills.ClassTrees;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.sailing.Bombardment;
import com.jaymoskingdoms.tinker.MimicBench;
import com.jaymoskingdoms.tinker.MimicStudy;
import com.mojang.serialization.Codec;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The powder explosives (Mythos track p4, Mercenaries &amp; Artificers' trap, mine, bomb and mortar, CC0; Andy's picks of
 * 2026-12-09). All are real powder, bought from a realm's powder maker; a Tinkerer who takes one apart at a bench learns to
 * make that kind ({@link #study}) and crafts it from gunpowder, iron and paper ({@link #mayCraft}).
 * <ul>
 * <li><b>Trap</b> ({@link PowderTrap}): set on the ground. Whoever steps on it, its setter too, sets it off: a blast of
 * {@link #TRAP_DAMAGE} in {@link #TRAP_RADIUS} that leaves the ground whole, and they are held fast for {@link #HOLD_TICKS}.
 * Beyond {@link #TRAP_HIDDEN} blocks no one but its setter can see it.</li>
 * <li><b>Mine</b> ({@link PowderMine}): stuck to the ground or a wall. Stepped on (anyone), or set off with the
 * {@link #DETONATOR}: all of yours within {@link #DETONATOR_RANGE}, newest first, {@link #DETONATE_EVERY} ticks apart (4 a
 * second). {@link #MINE_DAMAGE} in {@link #MINE_RADIUS}, and a small crater ({@link #SMALL_CRATER}, half a TNT's).</li>
 * <li><b>Powder bomb</b> ({@link PowderBomb}): thrown, it bursts on what it hits: {@link #BOMB_DAMAGE} in
 * {@link #BOMB_RADIUS}, and the same small crater.</li>
 * <li><b>Pocket mortar</b> ({@link PocketMortar}): set down, it shells the spot you were looking at when you set it, one
 * field-mortar shell a second taken from your pack, for {@link PocketMortar#LIFE} ticks, then folds back into your pack.</li>
 * </ul>
 * Blasts hurt everyone in them, their owner too. At most {@link #MOST_MINES} mines, {@link #MOST_TRAPS} traps and one mortar
 * of yours are out at once: setting another takes the oldest back into your pack. Sneak and use one of yours to take it back.
 * <p><b>Blueprints:</b> a Sorcerer holding a blank blueprint casts (the class key) one of five elements onto it
 * ({@link #inscribe}); in a crafting grid, blueprint and trap, mine or bomb make one that carries the spell
 * ({@link #SPELL}), which goes off with its blast ({@link #spell}).
 */
public final class Explosives {
	// ---- the blasts (Andy's picks) ----
	public static final float TRAP_DAMAGE = 6.0F, MINE_DAMAGE = 12.0F, BOMB_DAMAGE = 8.0F;
	public static final double TRAP_RADIUS = 2.5, MINE_RADIUS = 3.0, BOMB_RADIUS = 3.5;
	/** A trap holds whoever set it off this long (ticks), and can't be seen from further than this but by its setter. */
	public static final int HOLD_TICKS = 60;
	public static final double TRAP_HIDDEN = 8.0;
	/** Mines' and bombs' crater: about half a TNT blast's ({@link Bombardment#FIELD} is about a TNT's). */
	static final Bombardment.Crater SMALL_CRATER = new Bombardment.Crater(1.6, 1, 1, 4.5F, Bombardment.Strip.STRUCTURES, 12, false);
	/** How many of each one player may have out at once. */
	static final int MOST_MINES = 8, MOST_TRAPS = 4, MOST_MORTARS = 1;
	/** The detonator's reach (blocks) and its pace (ticks between mines). */
	static final double DETONATOR_RANGE = 64.0;
	static final int DETONATE_EVERY = 5;
	/** A placed trap or mine can't be set off for this long after it is laid (ticks), so it isn't stepped on as it's set. */
	static final int ARM_TICKS = 40;

	// ---- the blueprint spells ("Mid") ----
	static final double FROST_RADIUS = 6.0;
	static final int FROST_TICKS = 60;
	static final double FLAME_RADIUS = 3.5;
	static final int FLAME_SECONDS = 4, FLAME_BURSTS = 3;
	static final float FLAME_BURST_DAMAGE = 3.0F;
	static final double FLAME_BURST_RADIUS = 1.5;
	/** Launch: what it throws up (a speed that carries a body about 6 blocks up). */
	static final double LAUNCH_SPEED = 1.05;
	static final double STONE_RADIUS = 6.0, STONE_HIT = 1.2;
	static final int STONES = 6;
	static final float STONE_DAMAGE = 4.0F;
	static final double SKY_RADIUS = 6.0;
	static final int SKY_BOLTS = 3;
	static final float SKY_DAMAGE = 4.0F;

	/** The five elements a blueprint takes, and what each blueprint is called. */
	public static final List<String> ELEMENTS = List.of("ice", "fire", "air", "earth", "lightning");

	/** The spell an explosive carries (an element of {@link #ELEMENTS}), from its blueprint. */
	public static final DataComponentType<String> SPELL = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosKingdoms.id("blueprint_spell"),
		DataComponentType.<String>builder().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build());

	public static Item TRAP, MINE, BOMB, MORTAR, DETONATOR, BLUEPRINT;
	/** The inscribed blueprints, by element. */
	public static final Map<String, Item> BLUEPRINTS = new HashMap<>();
	public static EntityType<PowderTrap> TRAP_TYPE;
	public static EntityType<PowderMine> MINE_TYPE;
	public static EntityType<PowderBomb> BOMB_TYPE;
	public static EntityType<PocketMortar> MORTAR_TYPE;

	/** Each owner's placed charges and mortar, oldest first (entity ids). */
	private static final Map<UUID, Deque<UUID>> OUT = new HashMap<>();
	/** Mines waiting to go off from a detonator, per owner, in order; when the next may go. */
	private static final Map<UUID, Deque<UUID>> FIRING = new HashMap<>();
	/** Who a trap holds, until when (game time), and where. */
	private record Hold(ServerLevel level, long until, Vec3 at) {
	}

	private static final Map<UUID, Hold> HELD = new HashMap<>();
	/** Later blows of a spell (fire's extra bursts, falling stones): when, and what. */
	private record Later(ServerLevel level, long at, Runnable run) {
	}

	private static final List<Later> LATER = new ArrayList<>();

	private Explosives() {
	}

	public static void register() {
		TRAP_TYPE = type("powder_trap", EntityType.Builder.<PowderTrap>of(PowderTrap::new, MobCategory.MISC).sized(0.8F, 0.25F)
			.clientTrackingRange(8).updateInterval(20));
		MINE_TYPE = type("powder_mine", EntityType.Builder.<PowderMine>of(PowderMine::new, MobCategory.MISC).sized(0.5F, 0.2F)
			.clientTrackingRange(8).updateInterval(20));
		BOMB_TYPE = type("powder_bomb", EntityType.Builder.<PowderBomb>of(PowderBomb::new, MobCategory.MISC).sized(0.3F, 0.3F)
			.clientTrackingRange(4).updateInterval(10));
		MORTAR_TYPE = type("pocket_mortar", EntityType.Builder.<PocketMortar>of(PocketMortar::new, MobCategory.MISC).sized(0.8F, 0.8F)
			.clientTrackingRange(10).updateInterval(5));

		TRAP = item("powder_trap", p -> new ExplosiveItems.Charge(p, ExplosiveItems.Kind.TRAP), 16);
		MINE = item("powder_mine", p -> new ExplosiveItems.Charge(p, ExplosiveItems.Kind.MINE), 16);
		BOMB = item("powder_bomb", ExplosiveItems.Bomb::new, 16);
		MORTAR = item("pocket_mortar", ExplosiveItems.Mortar::new, 1);
		DETONATOR = item("remote_detonator", ExplosiveItems.Detonator::new, 1);
		BLUEPRINT = item("blueprint", Item::new, 16);
		for (String element : ELEMENTS) {
			BLUEPRINTS.put(element, item(blueprintName(element), p -> new ExplosiveItems.Blueprint(p, element), 16));
		}
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> {
			output.accept(TRAP);
			output.accept(MINE);
			output.accept(BOMB);
			output.accept(MORTAR);
			output.accept(DETONATOR);
			output.accept(BLUEPRINT);
			for (String element : ELEMENTS) {
				output.accept(BLUEPRINTS.get(element));
			}
		});

		ServerTickEvents.END_SERVER_TICK.register(Explosives::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			OUT.clear();
			FIRING.clear();
			HELD.clear();
			LATER.clear();
		});
	}

	/** The item name of {@code element}'s blueprint. */
	static String blueprintName(String element) {
		return switch (element) {
			case "ice" -> "frost_blueprint";
			case "fire" -> "flame_blueprint";
			case "air" -> "launch_blueprint";
			case "earth" -> "stone_rain_blueprint";
			default -> "sky_burst_blueprint";
		};
	}

	private static <T extends Entity> EntityType<T> type(String name, EntityType.Builder<T> builder) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.noLootTable().build(key));
	}

	private static Item item(String name, Function<Item.Properties, Item> make, int stack) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, make.apply(new Item.Properties().setId(key).stacksTo(stack)));
	}

	/** How fast a wrist mortar's bomb leaves the arm (a thrown one leaves at 1.1). */
	static final float ARM_SPEED = 1.7F;

	/**
	 * Powers' wrist mortar (its steam town implants): fires one of the powder bombs {@code player} carries from {@code from}
	 * (their forearm) where they look, a little faster and flatter than a throw. A creative player's bomb isn't used up.
	 * Answers whether one was fired (none carried, none fired).
	 */
	public static boolean armFire(ServerPlayer player, Vec3 from) {
		if (BOMB == null || !(player.level() instanceof ServerLevel level)) {
			return false;
		}
		ItemStack carried = ItemStack.EMPTY;
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			ItemStack stack = player.getInventory().getItem(i);
			if (stack.is(BOMB)) {
				carried = stack;
				break;
			}
		}
		if (carried.isEmpty()) {
			return false;
		}
		PowderBomb bomb = new PowderBomb(player, level, carried.copyWithCount(1));
		bomb.setPos(from.x, from.y, from.z);
		bomb.shootFromRotation(player, player.getXRot() - 2.0F, player.getYRot(), 0.0F, ARM_SPEED, 0.6F);
		level.addFreshEntity(bomb);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 0.8F, 0.7F);
		level.sendParticles(ParticleTypes.SMOKE, from.x, from.y, from.z, 6, 0.08, 0.08, 0.08, 0.02);
		if (!player.getAbilities().instabuild) {
			carried.shrink(1);
		}
		return true;
	}

	/** {@code stack}'s spell (an element), or null. */
	public static @Nullable String spellOf(ItemStack stack) {
		return stack.get(SPELL);
	}

	// ---- placing, limits and taking back ----

	/** {@code id} (owned by {@code owner}) is out: counted, and if the owner has too many of its kind the oldest comes back. */
	static void placed(ServerLevel level, UUID owner, Entity entity) {
		Deque<UUID> out = OUT.computeIfAbsent(owner, k -> new ArrayDeque<>());
		if (out.contains(entity.getUUID())) {
			return;
		}
		out.addLast(entity.getUUID());
		int most = entity instanceof PowderMine ? MOST_MINES : entity instanceof PowderTrap ? MOST_TRAPS : MOST_MORTARS;
		List<Entity> same = new ArrayList<>();
		for (UUID id : out) {
			Entity e = level.getEntity(id);
			if (e != null && e.getClass() == entity.getClass()) {
				same.add(e);
			}
		}
		for (int i = 0; i < same.size() - most; i++) {
			takeBack(same.get(i));
		}
	}

	/** A charge or mortar is gone (went off, taken back): no longer counted. */
	static void gone(@Nullable UUID owner, Entity entity) {
		if (owner != null && OUT.get(owner) instanceof Deque<UUID> out) {
			out.remove(entity.getUUID());
		}
	}

	/** {@code entity} folds back into an item and goes to its owner's pack (or drops where it is). */
	static void takeBack(Entity entity) {
		if (!(entity.level() instanceof ServerLevel level)) {
			return;
		}
		ItemStack item;
		UUID owner;
		if (entity instanceof PlacedCharge charge) {
			item = charge.asItem();
			owner = charge.owner();
		} else if (entity instanceof PocketMortar mortar) {
			item = new ItemStack(MORTAR);
			owner = mortar.owner();
		} else {
			return;
		}
		gone(owner, entity);
		entity.discard();
		Player player = owner == null ? null : level.getServer().getPlayerList().getPlayer(owner);
		if (player == null || !player.getInventory().add(item)) {
			entity.spawnAtLocation(level, item);
		}
		level.playSound(null, entity.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.5F, 1.2F);
	}

	// ---- the detonator ----

	/** {@code player} presses the detonator: their mines within reach go off, newest first. */
	static int detonate(ServerPlayer player) {
		ServerLevel level = player.level();
		List<PowderMine> mines = new ArrayList<>();
		for (PowderMine mine : level.getEntitiesOfClass(PowderMine.class, player.getBoundingBox().inflate(DETONATOR_RANGE),
			m -> player.getUUID().equals(m.owner()) && m.distanceToSqr(player) <= DETONATOR_RANGE * DETONATOR_RANGE)) {
			mines.add(mine);
		}
		mines.sort(Comparator.comparingLong(PlacedCharge::laidAt).reversed());
		Deque<UUID> queue = FIRING.computeIfAbsent(player.getUUID(), k -> new ArrayDeque<>());
		for (PowderMine mine : mines) {
			if (!queue.contains(mine.getUUID())) {
				queue.addLast(mine.getUUID());
			}
		}
		return mines.size();
	}

	// ---- the Tinkerer's study ----

	/** The study key of {@code item}'s kind, or null if it is no explosive. */
	static @Nullable String studyKey(Item item) {
		return item == TRAP ? "powder_trap" : item == MINE ? "powder_mine" : item == BOMB ? "powder_bomb" : item == MORTAR ? "pocket_mortar"
			: item == DETONATOR ? "remote_detonator" : null;
	}

	/** Whether {@code player} has learned to make {@code item}'s kind. */
	public static boolean knows(Player player, Item item) {
		String key = studyKey(item);
		return key == null || player.isCreative()
			|| player.getAttachedOrElse(MimicStudy.STUDIED, Map.<String, Integer>of()).getOrDefault(key, 0) >= MimicStudy.STUDY_TICKS;
	}

	/**
	 * A Tinkerer sneaks and uses an explosive they haven't learned, by a bench: they take it apart (it's used up) and know
	 * how it's made. True if that happened (or was refused with a word), so the item does nothing else.
	 */
	static boolean study(ServerPlayer player, ItemStack stack) {
		String key = studyKey(stack.getItem());
		if (key == null || !player.isShiftKeyDown() || !Classes.is(player, PlayerClass.TINKERER) || knows(player, stack.getItem())) {
			return false;
		}
		if (!MimicBench.nearBench(player)) {
			return false;
		}
		Map<String, Integer> studied = new HashMap<>(player.getAttachedOrElse(MimicStudy.STUDIED, Map.<String, Integer>of()));
		studied.put(key, MimicStudy.STUDY_TICKS);
		player.setAttached(MimicStudy.STUDIED, studied);
		stack.consume(1, player);
		ClassTrees.give(player, PlayerClass.TINKERER, ClassTrees.XP_STUDIED);
		player.level().playSound(null, player.blockPosition(), SoundEvents.SMITHING_TABLE_USE, SoundSource.PLAYERS, 0.8F, 1.2F);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.explosives.studied", stack.getHoverName()));
		return true;
	}

	/**
	 * (From {@code TreeLocks.mayCraft}) whether {@code player} may take {@code result} out of a crafting grid holding
	 * {@code grid}: an explosive made from powder only by a Tinkerer who has studied its kind. Fitting a blueprint to one
	 * (a blueprint in the grid) is anyone's.
	 */
	public static boolean mayCraft(Player player, ItemStack result, Iterable<ItemStack> grid) {
		if (studyKey(result.getItem()) == null || player.isCreative()) {
			return true;
		}
		for (ItemStack stack : grid) {
			if (stack.getItem() instanceof ExplosiveItems.Blueprint) {
				return true;
			}
		}
		boolean ok = Classes.is(player, PlayerClass.TINKERER) && knows(player, result.getItem());
		if (!ok && player instanceof ServerPlayer sp) {
			sp.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.explosives.unknown", result.getHoverName()));
		}
		return ok;
	}

	// ---- the Sorcerer's blueprint ----

	/**
	 * (From the Sorcerer's class key, {@code Spellcraft.sorcerer}) a Sorcerer of {@code element} holding a blank blueprint
	 * casts the element onto it. True if they did (the key does nothing else).
	 */
	public static boolean inscribe(ServerPlayer player, String element) {
		ItemStack held = player.getMainHandItem();
		if (!held.is(BLUEPRINT)) {
			return false;
		}
		Item into = BLUEPRINTS.get(element);
		if (into == null) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.explosives.no_blueprint_element"));
			return true;
		}
		held.consume(1, player);
		ItemStack inscribed = new ItemStack(into);
		if (held.isEmpty()) {
			player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, inscribed);
		} else if (!player.getInventory().add(inscribed)) {
			player.spawnAtLocation(player.level(), inscribed);
		}
		ServerLevel level = player.level();
		Fx.sigil(level, player.position().add(0.0, 0.05, 0.0), 0.8F, com.jaymoskingdoms.Absorption.colour(element), 20);
		level.playSound(null, player.blockPosition(), SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 0.8F, 1.1F);
		return true;
	}

	// ---- the blast ----

	/**
	 * A powder blast at {@code at} from {@code source} (the charge, owned by {@code owner}): {@code damage} to every living
	 * thing within {@code radius} (less towards the edge), its owner too, a shove out, and {@code crater} if not null; then its
	 * {@code spell}.
	 */
	static void blast(ServerLevel level, Vec3 at, Entity source, @Nullable Entity owner, float damage, double radius,
		Bombardment.@Nullable Crater crater, @Nullable String spell) {
		level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y + 0.3, at.z, 3, radius * 0.25, 0.2, radius * 0.25, 0.0);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y + 0.3, at.z, 14, radius * 0.3, 0.3, radius * 0.3, 0.02);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 1.6F, 1.1F + level.getRandom().nextFloat() * 0.2F);
		DamageSource hurt = level.damageSources().explosion(source, owner);
		for (LivingEntity hit : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(radius), LivingEntity::isAlive)) {
			double d = hit.position().add(0.0, hit.getBbHeight() * 0.5, 0.0).distanceTo(at);
			if (d > radius || hit.isSpectator()) {
				continue;
			}
			float share = (float) (1.0 - 0.5 * (d / radius));
			hit.hurtServer(level, hurt, damage * share);
			Vec3 away = hit.position().subtract(at);
			away = away.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 1.0, 0.0) : away.normalize();
			hit.push(away.x * 0.6 * share, 0.3 * share, away.z * 0.6 * share);
			hit.needsSync = true;
		}
		if (crater != null) {
			Bombardment.crater(level, at, crater, owner != null ? owner : source);
		}
		if (spell != null) {
			spell(level, at, spell, source, owner, radius);
		}
	}

	/** A trap's hold on {@code body}: it can't move for {@link #HOLD_TICKS}. */
	static void hold(ServerLevel level, LivingEntity body) {
		HELD.put(body.getUUID(), new Hold(level, level.getGameTime() + HOLD_TICKS, body.position()));
		body.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, HOLD_TICKS, 6, false, false));
		level.playSound(null, body.blockPosition(), SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 1.0F, 0.7F);
	}

	/** {@code spell} (an element of {@link #ELEMENTS}) goes off with a blast at {@code at}. */
	static void spell(ServerLevel level, Vec3 at, String spell, Entity source, @Nullable Entity owner, double radius) {
		int colour = com.jaymoskingdoms.Absorption.colour(spell);
		long now = level.getGameTime();
		switch (spell) {
			case "ice" -> {
				// frost ring: everything within reach frozen fast for a while
				Fx.ring(level, at.add(0.0, 0.1, 0.0), (float) FROST_RADIUS, colour);
				for (LivingEntity hit : within(level, at, FROST_RADIUS)) {
					hit.setTicksFrozen(Math.max(hit.getTicksFrozen(), hit.getTicksRequiredToFreeze() + FROST_TICKS));
					hit.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, FROST_TICKS, 6, false, true));
				}
			}
			case "fire" -> {
				// flame blast: everything near set alight, and a few more bursts round it
				Fx.blast(level, at.add(0.0, 0.4, 0.0), (float) FLAME_RADIUS, colour);
				for (LivingEntity hit : within(level, at, FLAME_RADIUS)) {
					hit.igniteForSeconds(FLAME_SECONDS);
				}
				for (int i = 1; i <= FLAME_BURSTS; i++) {
					double a = level.getRandom().nextDouble() * Mth.TWO_PI, r = 1.0 + level.getRandom().nextDouble() * (FLAME_RADIUS - 1.0);
					Vec3 p = at.add(Math.cos(a) * r, 0.0, Math.sin(a) * r);
					later(level, now + i * 5L, () -> {
						Fx.blast(level, p.add(0.0, 0.3, 0.0), (float) FLAME_BURST_RADIUS, colour);
						level.playSound(null, p.x, p.y, p.z, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 0.8F, 1.0F);
						DamageSource burn = level.damageSources().explosion(source, owner);
						for (LivingEntity hit : within(level, p, FLAME_BURST_RADIUS)) {
							hit.hurtServer(level, burn, FLAME_BURST_DAMAGE);
							hit.igniteForSeconds(FLAME_SECONDS);
						}
					});
				}
			}
			case "air" -> {
				// launch: everything in the blast thrown high
				Fx.ring(level, at.add(0.0, 0.1, 0.0), (float) radius, colour);
				level.sendParticles(ParticleTypes.GUST_EMITTER_SMALL, at.x, at.y + 0.5, at.z, 1, 0.0, 0.0, 0.0, 0.0);
				for (LivingEntity hit : within(level, at, radius)) {
					Vec3 v = hit.getDeltaMovement();
					hit.setDeltaMovement(v.x, LAUNCH_SPEED, v.z);
					hit.needsSync = true;
				}
			}
			case "earth" -> {
				// stone rain: stones fall on what is near, one after another
				List<LivingEntity> near = within(level, at, STONE_RADIUS);
				for (int i = 0; i < STONES; i++) {
					Vec3 p;
					if (!near.isEmpty() && level.getRandom().nextBoolean()) {
						p = near.get(level.getRandom().nextInt(near.size())).position();
					} else {
						double a = level.getRandom().nextDouble() * Mth.TWO_PI, r = level.getRandom().nextDouble() * STONE_RADIUS;
						p = at.add(Math.cos(a) * r, 0.0, Math.sin(a) * r);
					}
					Vec3 fall = p;
					later(level, now + 6L + i * 4L, () -> {
						Fx.boulder(level, fall.add(0.0, 9.0, 0.0), fall, 0.8F, colour, 10);
						later(level, level.getGameTime() + 10L, () -> {
							level.playSound(null, fall.x, fall.y, fall.z, SoundEvents.STONE_BREAK, SoundSource.BLOCKS, 1.0F, 0.7F);
							level.sendParticles(ParticleTypes.CLOUD, fall.x, fall.y + 0.2, fall.z, 4, 0.4, 0.1, 0.4, 0.01);
							DamageSource stone = level.damageSources().fallingStalactite(owner != null ? owner : source);
							for (LivingEntity hit : within(level, fall, STONE_HIT)) {
								hit.hurtServer(level, stone, STONE_DAMAGE);
							}
						});
					});
				}
			}
			case "lightning" -> {
				// sky bursts: bolts down on the nearest
				List<LivingEntity> near = within(level, at, SKY_RADIUS);
				near.sort(Comparator.comparingDouble(e -> e.distanceToSqr(at)));
				DamageSource shock = level.damageSources().lightningBolt();
				for (int i = 0; i < Math.min(SKY_BOLTS, near.size()); i++) {
					LivingEntity hit = near.get(i);
					later(level, now + 4L + i * 4L, () -> {
						if (!hit.isAlive()) {
							return;
						}
						Vec3 p = hit.position();
						Fx.bolt(level, p.add(0.0, 12.0, 0.0), p, 0.35F, colour, 8);
						level.playSound(null, p.x, p.y, p.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.WEATHER, 1.0F, 1.2F);
						hit.hurtServer(level, shock, SKY_DAMAGE);
					});
				}
			}
			default -> {
			}
		}
	}

	private static List<LivingEntity> within(ServerLevel level, Vec3 at, double radius) {
		return new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(radius),
			e -> e.isAlive() && !e.isSpectator() && e.distanceToSqr(at) <= radius * radius));
	}

	private static void later(ServerLevel level, long at, Runnable run) {
		LATER.add(new Later(level, at, run));
	}

	// ---- every tick ----

	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		// the detonator's mines, one at a time
		if (now % DETONATE_EVERY == 0) {
			for (Iterator<Map.Entry<UUID, Deque<UUID>>> it = FIRING.entrySet().iterator(); it.hasNext();) {
				Deque<UUID> queue = it.next().getValue();
				while (!queue.isEmpty()) {
					UUID id = queue.pollFirst();
					PowderMine mine = find(server, id);
					if (mine != null) {
						mine.explode();
						break;
					}
				}
				if (queue.isEmpty()) {
					it.remove();
				}
			}
		}
		// the trapped stay put
		for (Iterator<Map.Entry<UUID, Hold>> it = HELD.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Hold> entry = it.next();
			Hold hold = entry.getValue();
			Entity body = hold.level().getEntity(entry.getKey());
			if (!(body instanceof LivingEntity living) || !living.isAlive() || hold.level().getGameTime() >= hold.until()) {
				it.remove();
				continue;
			}
			Vec3 v = living.getDeltaMovement();
			living.setDeltaMovement(0.0, Math.min(v.y, 0.0), 0.0);
			if (living.position().distanceToSqr(hold.at()) > 0.04) {
				living.teleportTo(hold.at().x, living.getY(), hold.at().z);
			}
			living.needsSync = true;
		}
		// spells' later blows
		if (!LATER.isEmpty()) {
			List<Later> due = new ArrayList<>();
			LATER.removeIf(l -> {
				if (l.level().getGameTime() >= l.at()) {
					due.add(l);
					return true;
				}
				return false;
			});
			due.forEach(l -> l.run().run());
		}
	}

	private static @Nullable PowderMine find(MinecraftServer server, UUID id) {
		for (ServerLevel level : server.getAllLevels()) {
			if (level.getEntity(id) instanceof PowderMine mine) {
				return mine;
			}
		}
		return null;
	}
}
