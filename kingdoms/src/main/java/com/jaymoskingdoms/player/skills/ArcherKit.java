package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.ArtKeys;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Spellcraft;
import com.jaymoskingdoms.fight.combat.HeldFast;
import com.jaymoskingdoms.fight.combat.Poisons;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What the archer crossroads makes and leaves behind (RPG classes patch 5, {@link ArcherWays}): items anyone may make and use, and
 * the Ranger's decoys. Every one is a real thing, made and spent (Andy's rule: every shot spends real arrows or real items).
 * <ul>
 * <li><b>Gas arrow</b> (A4): an arrow with a poison vial bound to its head. Where it strikes, it breaks into a cloud of that
 * poison ({@link Poisons}: the gas bottle's cloud). Four are made at a crafting table from four arrows and a plain poison vial;
 * any of the other vials used with arrows in the other hand coats them with its own poison, as a bottle is filled with gas
 * ({@code PoisonItems.Vial}).</li>
 * <li><b>Venom flask</b> (A4): a stoppered flask of deathcap venom, thrown. It breaks into a wide cloud
 * ({@link #VENOM_RADIUS} blocks) that doses those in it with poison (a poison save turns it shorter, {@link Poisons#dose}) and
 * gnaws at them as Jaymo's Kitchen's deathcap does ({@link #VENOM_LEVEL}). Made from Kitchen's deathcaps (or poisonous potatoes
 * without Kitchen: {@code #jaymoskingdoms:venom_makings}).</li>
 * <li><b>Crystal arrow</b> (A8): an arrow tipped with amethyst and packed ice. The foe it strikes is stunned
 * ({@link HeldFast}, a Grit save shakes it off) and frozen through.</li>
 * <li><b>Decoy</b> (A5, {@link Decoy}): the Ranger's vanish leaves two, cloaks on a stick. Not an item: nothing to pick up.</li>
 * </ul>
 * The arrows fly with the vanilla arrow's look; their item pictures come from {@code tools/rpg_art/archers.py}.
 */
public final class ArcherKit {
	/** Crystal arrow: how long its foe is stunned (ticks). */
	static final int CRYSTAL_STUN = 30;
	/** Venom flask: the throw's speed and spread, the wait between throws (ticks). */
	static final float THROW_POWER = 0.9F, THROW_SPREAD = 1.0F;
	static final int THROW_COOLDOWN = 20;
	/** Venom flask: the cloud's radius (blocks), its life (ticks), how often it gnaws (ticks), and the gnawing: Kitchen's deathcap's (ticks, level). */
	static final double VENOM_RADIUS = 4.0;
	static final int VENOM_TICKS = 20 * 15, VENOM_EVERY = 20, VENOM_POISON_TICKS = 20 * 5, VENOM_LEVEL = 1;
	/** Venom flask: the green of its cloud. */
	static final int VENOM = 0x5E8A2A;
	/** A decoy: its life (ticks), how far it draws foes (blocks), how near a foe sets it off (blocks). */
	static final int DECOY_LIFE = 20 * 10;
	static final double DECOY_LURE = 12.0, DECOY_REACH = 1.8;
	/** A decoy gone: how far round it (blocks) whatever was after it is let go. */
	static final double DECOY_FORGET = 32.0;
	/** A decoy's burst: its reach (blocks), harm, and the choke it lays (ticks). */
	static final double BURST_REACH = 3.0;
	static final float BURST_HARM = 4.0F;
	static final int BURST_CHOKE = 60;
	/** A decoy's cloak and hood: a ranger's greens and browns. */
	static final int CLOAK = 0x3E5A32, HOOD = 0x2E4226, LEGS = 0x5A4630;

	public static Item GAS_ARROW, CRYSTAL_ARROW, VENOM_FLASK;
	public static EntityType<CraftedArrow> GAS_ARROW_ENTITY, CRYSTAL_ARROW_ENTITY;
	public static EntityType<VenomFlask> VENOM_FLASK_ENTITY;
	public static EntityType<Decoy> DECOY;

	/** A venom cloud hanging: where, until when (game time). */
	private record Cloud(ServerLevel level, Vec3 at, long until) {
	}

	private static final List<Cloud> CLOUDS = new ArrayList<>();

	private ArcherKit() {
	}

	public static void register() {
		GAS_ARROW = item("gas_arrow", key -> new CraftedArrowItem(new Item.Properties().setId(key), () -> GAS_ARROW_ENTITY));
		CRYSTAL_ARROW = item("crystal_arrow", key -> new CraftedArrowItem(new Item.Properties().setId(key), () -> CRYSTAL_ARROW_ENTITY));
		VENOM_FLASK = item("venom_flask", key -> new VenomFlaskItem(new Item.Properties().setId(key).stacksTo(8)));
		GAS_ARROW_ENTITY = arrow("gas_arrow");
		CRYSTAL_ARROW_ENTITY = arrow("crystal_arrow");
		ResourceKey<EntityType<?>> flask = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("venom_flask"));
		VENOM_FLASK_ENTITY = Registry.register(BuiltInRegistries.ENTITY_TYPE, flask, EntityType.Builder.<VenomFlask>of(VenomFlask::new, MobCategory.MISC)
			.noLootTable().sized(0.25F, 0.25F).clientTrackingRange(4).updateInterval(10).build(flask));
		ResourceKey<EntityType<?>> decoy = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("ranger_decoy"));
		DECOY = Registry.register(BuiltInRegistries.ENTITY_TYPE, decoy, EntityType.Builder.<Decoy>of(Decoy::new, MobCategory.MISC)
			.noLootTable().noSave().sized(0.5F, 1.975F).clientTrackingRange(10).build(decoy));
		FabricDefaultAttributeRegistry.register(DECOY, ArmorStand.createAttributes().add(Attributes.KNOCKBACK_RESISTANCE, 1.0));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> {
			output.insertAfter(Items.SPECTRAL_ARROW, GAS_ARROW);
			output.insertAfter(GAS_ARROW, CRYSTAL_ARROW);
			output.accept(VENOM_FLASK);
		});
		ServerTickEvents.END_SERVER_TICK.register(ArcherKit::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> CLOUDS.clear());
	}

	private static Item item(String name, java.util.function.Function<ResourceKey<Item>, Item> make) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, make.apply(key));
	}

	private static EntityType<CraftedArrow> arrow(String name) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<CraftedArrow>of(CraftedArrow::new, MobCategory.MISC)
			.sized(0.5F, 0.5F).eyeHeight(0.13F).clientTrackingRange(4).updateInterval(20).build(key));
	}

	// ---- the arrows --------------------------------------------------------------------------------------------------------

	/** A gas or crystal arrow: shot from any bow or crossbow (it is in {@code #minecraft:arrows}) or a dispenser. */
	static final class CraftedArrowItem extends ArrowItem {
		private final Supplier<EntityType<CraftedArrow>> type;

		CraftedArrowItem(Properties properties, Supplier<EntityType<CraftedArrow>> type) {
			super(properties);
			this.type = type;
		}

		@Override
		public AbstractArrow createArrow(Level level, ItemStack arrow, LivingEntity shooter, @Nullable ItemStack weapon) {
			return new CraftedArrow(this.type.get(), level, shooter, arrow.copyWithCount(1), weapon);
		}

		@Override
		public Projectile asProjectile(Level level, Position pos, ItemStack stack, Direction direction) {
			CraftedArrow arrow = new CraftedArrow(this.type.get(), level, pos.x(), pos.y(), pos.z(), stack.copyWithCount(1));
			arrow.pickup = AbstractArrow.Pickup.ALLOWED;
			return arrow;
		}
	}

	/** A gas arrow or a crystal arrow in flight: what it does where it strikes is its kind's. */
	public static final class CraftedArrow extends AbstractArrow {
		public CraftedArrow(EntityType<? extends CraftedArrow> type, Level level) {
			super(type, level);
		}

		CraftedArrow(EntityType<CraftedArrow> type, Level level, LivingEntity shooter, ItemStack pickup, @Nullable ItemStack weapon) {
			super(type, shooter, level, pickup, weapon);
		}

		CraftedArrow(EntityType<CraftedArrow> type, Level level, double x, double y, double z, ItemStack pickup) {
			super(type, x, y, z, level, pickup, null);
		}

		private boolean gas() {
			return this.getType() == GAS_ARROW_ENTITY;
		}

		/** The poison bound to a gas arrow's head (a plain poison if it carries none). */
		private Poisons.Kind poison() {
			Poisons.Kind kind = Poisons.KIND == null ? null : Poisons.Kind.of(this.getPickupItemStackOrigin().get(Poisons.KIND));
			return kind == null ? Poisons.Kind.PLAIN : kind;
		}

		@Override
		protected void doPostHurtEffects(LivingEntity hit) {
			super.doPostHurtEffects(hit);
			if (!(this.level() instanceof ServerLevel level)) {
				return;
			}
			if (this.gas()) {
				Poisons.cloud(level, hit.position(), this.poison());
				return;
			}
			// the crystal: a stun, and frozen through
			HeldFast.afflict(hit, CRYSTAL_STUN);
			if (this.getOwner() instanceof ServerPlayer by) {
				ArcherWays.chill(level, by, hit, ArcherWays.CHILL_FREEZE_AT);
			}
			hit.setTicksFrozen(Math.max(hit.getTicksFrozen(), hit.getTicksRequiredToFreeze() + Spellcraft.ICE_FREEZE));
			level.sendParticles(ParticleTypes.SNOWFLAKE, hit.getX(), hit.getY(0.6), hit.getZ(), 20, 0.3, 0.4, 0.3, 0.05);
			level.playSound(null, hit.getX(), hit.getY(), hit.getZ(), SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1.0F, 1.4F);
		}

		@Override
		protected void onHitBlock(BlockHitResult hit) {
			super.onHitBlock(hit);
			if (this.level() instanceof ServerLevel level && this.gas() && !this.isRemoved()) {
				// the vial breaks on the ground: its cloud hangs there, and the arrow is spent
				Poisons.cloud(level, hit.getLocation(), this.poison());
				this.discard();
			}
		}

		@Override
		protected ItemStack getDefaultPickupItem() {
			return new ItemStack(this.gas() ? GAS_ARROW : CRYSTAL_ARROW);
		}
	}

	// ---- the venom flask ---------------------------------------------------------------------------------------------------

	/** A venom flask in hand: use it to throw it. */
	static final class VenomFlaskItem extends Item {
		VenomFlaskItem(Properties properties) {
			super(properties);
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			ItemStack held = player.getItemInHand(hand);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SPLASH_POTION_THROW, SoundSource.PLAYERS, 0.6F, 0.7F);
			if (level instanceof ServerLevel server) {
				Projectile.spawnProjectileFromRotation(VenomFlask::new, server, held, player, -10.0F, THROW_POWER, THROW_SPREAD);
			}
			player.getCooldowns().addCooldown(held, THROW_COOLDOWN);
			held.consume(1, player);
			return InteractionResult.SUCCESS;
		}
	}

	/** A venom flask in the air: it breaks where it lands into a wide venom cloud. */
	public static final class VenomFlask extends ThrowableItemProjectile {
		public VenomFlask(EntityType<? extends VenomFlask> type, Level level) {
			super(type, level);
		}

		public VenomFlask(ServerLevel level, LivingEntity owner, ItemStack stack) {
			super(VENOM_FLASK_ENTITY, owner, level, stack);
		}

		@Override
		protected Item getDefaultItem() {
			return VENOM_FLASK;
		}

		@Override
		protected void onHit(HitResult hit) {
			super.onHit(hit);
			if (this.level() instanceof ServerLevel level && !this.isRemoved()) {
				Vec3 at = hit.getLocation();
				CLOUDS.add(new Cloud(level, at, level.getGameTime() + VENOM_TICKS));
				level.playSound(null, at.x, at.y, at.z, SoundEvents.GLASS_BREAK, SoundSource.NEUTRAL, 1.0F, 0.7F);
				for (LivingEntity e : breathing(level, at)) {
					Poisons.dose(e, Poisons.Kind.PLAIN);
				}
				this.discard();
			}
		}
	}

	/** Those breathing the venom cloud at {@code at}. */
	private static List<LivingEntity> breathing(ServerLevel level, Vec3 at) {
		return level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(VENOM_RADIUS, 1.5, VENOM_RADIUS),
			e -> e.isAlive() && !e.isUnderWater() && e.position().distanceToSqr(at) <= VENOM_RADIUS * VENOM_RADIUS);
	}

	/** The venom clouds: seen, and gnawing as the deathcap does. */
	private static void tick(MinecraftServer server) {
		if (CLOUDS.isEmpty() || server.getTickCount() % VENOM_EVERY != 0) {
			return;
		}
		for (Cloud c : List.copyOf(CLOUDS)) {
			if (c.level.getGameTime() >= c.until) {
				CLOUDS.remove(c);
				continue;
			}
			c.level.sendParticles(Fx.miasma(VENOM, 2.0F), c.at.x, c.at.y + 0.8, c.at.z, 12, VENOM_RADIUS * 0.4, 0.5, VENOM_RADIUS * 0.4, 0.01);
			for (LivingEntity e : breathing(c.level, c.at)) {
				if (!(e instanceof Player p && (p.isCreative() || p.isSpectator()))) {
					e.addEffect(new MobEffectInstance(MobEffects.POISON, VENOM_POISON_TICKS, VENOM_LEVEL));
				}
			}
		}
	}

	// ---- the decoy -------------------------------------------------------------------------------------------------------

	/**
	 * A Ranger's decoy (Vanish, {@link ArcherSkills}): a cloak and hood on a stick (an armour stand that takes any blow). For
	 * {@link #DECOY_LIFE} ticks it draws the monsters and whatever was after its Ranger; when one reaches it, it bursts in a choking
	 * puff that harms and blinds what is near. Never saved, never dropped: it is gone when it bursts, its time is up, its Ranger
 * leaves the game or its ground is unloaded, and what it drew is let go.
	 */
	public static final class Decoy extends ArmorStand {
		private @Nullable UUID owner;

		public Decoy(EntityType<? extends Decoy> type, Level level) {
			super(type, level);
		}

		/** Whose decoy it is. */
		@Nullable UUID owner() {
			return this.owner;
		}

		/** Dressed as a ranger in green and brown, and set to draw foes off {@code owner}. */
		void dress(UUID owner) {
			this.owner = owner;
			this.setNoBasePlate(true);
			this.setShowArms(true);
			this.setItemSlot(EquipmentSlot.HEAD, dyed(Items.LEATHER_HELMET, HOOD));
			this.setItemSlot(EquipmentSlot.CHEST, dyed(Items.LEATHER_CHESTPLATE, CLOAK));
			this.setItemSlot(EquipmentSlot.LEGS, dyed(Items.LEATHER_LEGGINGS, LEGS));
		}

		private static ItemStack dyed(Item item, int rgb) {
			ItemStack stack = new ItemStack(item);
			stack.set(DataComponents.DYED_COLOR, new DyedItemColor(rgb));
			return stack;
		}

		/** Nobody undresses it. */
		@Override
		public InteractionResult interact(Player player, InteractionHand hand, Vec3 location) {
			return InteractionResult.PASS;
		}

		/** Any blow sets it off; a fall, a fire or the like leaves it be, and the void takes it. */
		@Override
		public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
			if (this.isRemoved()) {
				return false;
			}
			if (source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
				this.discard();
				return true;
			}
			if (source.getEntity() == null && source.getDirectEntity() == null) {
				return false;
			}
			this.burst(level);
			return true;
		}

		/** Put down any other way, it is gone with nothing left behind. */
		@Override
		public void kill(ServerLevel level, @Nullable Entity by) {
			this.discard();
		}

		/** Never dies into drops: whatever brings it down, it is simply gone. */
		@Override
		public void die(DamageSource source) {
			this.discard();
		}

		/** Gone (burst, its time up, its Ranger gone): what was after it is let go, to look for a foe of its own again. */
		@Override
		public void remove(Entity.RemovalReason reason) {
			if (!this.isRemoved() && this.level() instanceof ServerLevel level) {
				for (Mob m : level.getEntitiesOfClass(Mob.class, this.getBoundingBox().inflate(DECOY_FORGET), m -> m.getTarget() == this)) {
					m.setTarget(null);
				}
			}
			super.remove(reason);
		}

		/** Whether {@code m} goes for the decoy: a monster, or anything that was after its Ranger. */
		private boolean drawn(Mob m, @Nullable ServerPlayer ranger) {
			return m.isAlive() && !m.isNoAi() && (m instanceof Enemy || ranger != null && m.getTarget() == ranger);
		}

		@Override
		public void tick() {
			super.tick();
			if (!(this.level() instanceof ServerLevel level) || this.isRemoved()) {
				return;
			}
			ServerPlayer ranger = this.owner == null ? null : level.getServer().getPlayerList().getPlayer(this.owner);
			if (ranger == null || this.tickCount >= DECOY_LIFE) {
				// its time is up, or its Ranger has left the game
				level.sendParticles(ParticleTypes.POOF, this.getX(), this.getY(0.5), this.getZ(), 10, 0.2, 0.5, 0.2, 0.02);
				this.discard();
				return;
			}
			if (this.tickCount % 5 != 0) {
				return;
			}
			for (Mob m : level.getEntitiesOfClass(Mob.class, this.getBoundingBox().inflate(DECOY_LURE), m -> this.drawn(m, ranger))) {
				if (m.distanceTo(this) <= DECOY_REACH) {
					this.burst(level);
					return;
				}
				if (m.getTarget() == null || m.getTarget() == ranger) {
					m.setTarget(this);
				}
			}
		}

		/** The choking puff: harm, blindness and a stagger to the foes near, and the decoy is gone. */
		private void burst(ServerLevel level) {
			ServerPlayer ranger = this.owner == null ? null : level.getServer().getPlayerList().getPlayer(this.owner);
			for (Mob m : level.getEntitiesOfClass(Mob.class, this.getBoundingBox().inflate(BURST_REACH), m -> this.drawn(m, ranger))) {
				if (ranger != null && ArtKeys.mine(ranger, m)) {
					continue;
				}
				m.hurtServer(level, level.damageSources().explosion(this, ranger), BURST_HARM);
				m.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, BURST_CHOKE, 0), ranger);
				m.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, BURST_CHOKE, 1), ranger);
				if (m.getTarget() == this) {
					m.setTarget(null);
				}
			}
			level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY(0.5), this.getZ(), 30, 0.6, 0.6, 0.6, 0.03);
			level.sendParticles(ParticleTypes.POOF, this.getX(), this.getY(0.5), this.getZ(), 20, 0.5, 0.6, 0.5, 0.05);
			level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.NEUTRAL, 0.8F, 1.6F);
			level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.WOOL_BREAK, SoundSource.NEUTRAL, 1.0F, 0.7F);
			this.discard();
		}
	}
}
