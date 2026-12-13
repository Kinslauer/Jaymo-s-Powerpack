package com.jaymospowers.power.arsenal;

import com.jaymospowers.core.AbilityPower;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.EnderscapeLoot;
import com.jaymospowers.compat.StellarityLoot;
import com.jaymospowers.core.Flames;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Relic weapons: one-of-a-kind arms the pocket dimension let slip, each with its own gift, each turning up where it
 * belongs ({@link #THEMES}). They're relics like any other ({@link ArsenalRelics#RELIC}): an Arsenal user who picks one
 * up claims it into the Rift Hoard (the old Pocket Stash), and Reach brings it out first. Anyone can swing one.
 * <ul>
 * <li><b>Dreaded Blade</b> (the Nether; id {@code soul_saber}, the old Soul Saber, drawn since 0.17.169 as capellastudio's
 * Weapon - Dreaded Blade (Animated), Blockbench Workshop, CC BY 4.0, its green runes alive and lit): drinks {@link #LIFE_STEAL} of the harm it does; right click looses a slash of
 * soul fire down your sight line.</li>
 * <li><b>Grand Shield</b> (mansions, outposts, strongholds): raised, it sends projectiles back where they came from.</li>
 * <li><b>Voidreaver</b> (End cities): blinds what it cuts; right click steps you through the void to behind your target.</li>
 * <li><b>Echo Cleaver</b> (ancient cities): right click lets out a warden's sonic boom along your sight.</li>
 * <li><b>Tidebreaker</b> (shipwrecks, buried treasure, ocean ruins): cuts harder in water or rain; right click hurls you
 * forward in a spinning riptide.</li>
 * <li><b>Sunfang</b> (desert and jungle temples): sets what it cuts alight; its art blasts a cone of scouring sand;
 * thrown (F + left click in the Close stance) it goes spinning: it hangs on the first foe it strikes, cutting every few ticks for
 * {@link #SPIN_GRIND} ticks (longer while you keep Sneak held), then comes back to the hand through a rift
 * ({@link #spin}; stylish combat, Andy's pick for the spinning throw).</li>
 * <li><b>The Long Vigil</b> (nowhere but in the fortress knight's hand; Kingdoms' {@code nether.FortressKnight}): a
 * greatsword that withers what it cuts; right click plants you in his stance: for a few seconds blows barely hurt you,
 * and your next cut inside it lands far harder.</li>
 * <li><b>Rimeclaw</b> (nowhere but off a fallen snow giant; Kingdoms' {@code wild.SnowGiant}): a clawed gauntlet of
 * the giant's own paw, quick as a dagger and one of the claw family (Kingdoms' claw forms work with it). It chills what
 * it cuts, frozen through and slowed; right click brings it down in the giant's slam, a ring of frost that hurts, throws
 * and chills everyone about you.</li>
 * </ul>
 * <b>Their arts</b> (Andy, 2026-12-02: "all weapon abilities should only be accessible through sword master", the melee
 * one of the Arsenal's four stances): every relic's art, and the Grand Shield's throwback, answer only an Arsenal in the
 * Close stance ({@link ArsenalLeaning}); their gifts on a hit (life drawn, fire, wither, chill) are anyone's. The arts
 * come on F + right click ({@link #art}, from {@link ArsenalClose}, where a blade that isn't a relic spins instead); F
 * itself is the guard in Close (Andy, 2026-12-12), and right click alone raises it too.
 */
public final class RelicWeapons {
	/** Sunfang's spinning throw: how fast it leaves the hand, what it deals, how long it grinds, and its cooldown (ticks). */
	static final float SPIN_SPEED = 1.5F, SPIN_DAMAGE = 7.0F;
	static final int SPIN_GRIND = 30, SPIN_COOLDOWN = 60;

	/** Whether the relics show {@code player} their arts: only an Arsenal in the Close stance. */
	public static boolean arts(Player player) {
		return ArsenalLeaning.close(player);
	}

	/** The hand holding a relic with an art (not the Grand Shield, raised on F like any shield), main hand first. */
	static @Nullable InteractionHand artHand(Player player) {
		for (InteractionHand hand : InteractionHand.values()) {
			if (player.getItemInHand(hand).getItem() instanceof Relic) {
				return hand;
			}
		}
		return null;
	}

	/** F + right click in the Close stance ({@link ArsenalClose#kick}): the held relic's art. False with no relic that has one in hand. */
	static boolean art(ServerPlayer player) {
		InteractionHand hand = artHand(player);
		if (hand == null || !arts(player) || !(player.getItemInHand(hand).getItem() instanceof Relic relic)) {
			return false;
		}
		relic.art(player.level(), player, hand);
		return true;
	}

	/** Whether {@code stack} is Sunfang, thrown spinning in the Close stance ({@link #throwSunfang}). */
	static boolean sunfang(ItemStack stack) {
		return stack.getItem() instanceof Relic relic && relic.kind == Kind.SUNFANG;
	}

	/** F + left click in the Close stance with Sunfang in the main hand ({@link ArsenalClose#tap}): thrown spinning, unless it's cooling. */
	static void throwSunfang(ServerPlayer player) {
		if (!arts(player) || !sunfang(player.getMainHandItem()) || player.getCooldowns().isOnCooldown(player.getMainHandItem())) {
			return;
		}
		Relic.spin(player.level(), player, InteractionHand.MAIN_HAND);
	}

	public enum Kind { SOUL_SABER, GRAND_SHIELD, VOIDREAVER, ECHO_CLEAVER, TIDEBREAKER, SUNFANG, LONG_VIGIL, RIMECLAW }

	/** Soul Saber: share of the damage dealt that heals you; the slash's reach, width, damage, cooldown. */
	static final float LIFE_STEAL = 0.3F;
	static final double SLASH_RANGE = 14.0, SLASH_WIDTH = 1.3;
	static final float SLASH_DAMAGE = 6.0F;
	static final int SLASH_COOLDOWN = 40;
	/** Soul Saber: seconds alight for everything the soul-fire slash passes through. */
	static final int SLASH_FIRE_SECONDS = 2;
	/** Grand Shield: how close a projectile has to come while it's raised to be sent back, and how much faster. */
	static final double REFLECT_RANGE = 3.5, REFLECT_SPEEDUP = 1.2;
	/** Voidreaver: blindness on a cut; the blink's reach and cooldown. */
	static final int REAVER_BLIND_TICKS = 40;
	static final double BLINK_RANGE = 16.0;
	static final int BLINK_COOLDOWN = 80;
	/** Echo Cleaver: the boom's reach, width, damage, cooldown. */
	static final double BOOM_RANGE = 15.0, BOOM_WIDTH = 1.5;
	static final float BOOM_DAMAGE = 8.0F;
	static final int BOOM_COOLDOWN = 120;
	/** Tidebreaker: the extra damage in water or rain; the riptide's length, damage and cooldown. */
	static final float TIDE_BONUS = 3.0F;
	static final int RIPTIDE_TICKS = 20, RIPTIDE_COOLDOWN = 60;
	static final float RIPTIDE_DAMAGE = 6.0F;
	static final double RIPTIDE_SPEED = 1.6;
	/** Sunfang: seconds alight on a cut; the sand blast's reach, cone, damage, cooldown. */
	static final int SUN_FIRE_SECONDS = 4;
	/** Sunfang: the flames of a cut lick this far (blocks) around what it struck, catching whatever's there. */
	static final double SUN_SPLASH = 1.0;
	static final double SAND_RANGE = 6.0, SAND_CONE = 0.6;
	static final float SAND_DAMAGE = 3.0F;
	static final int SAND_COOLDOWN = 80;

	/** The Long Vigil: wither on a cut (ticks); the stance's length, its resistance level, its cooldown, and what the cut inside it adds. */
	static final int VIGIL_WITHER_TICKS = 60, VIGIL_STANCE_TICKS = 80, VIGIL_RESISTANCE = 1, VIGIL_COOLDOWN = 260;
	static final float VIGIL_ANSWER = 7.0F;
	/** Who stands in the Long Vigil's stance, and until when (game time). */
	private static final Map<java.util.UUID, Long> VIGILS = new java.util.HashMap<>();

	/** Rimeclaw: how long a cut freezes and slows (ticks), the slowness level; the slam's reach, damage, lift and cooldown. */
	static final int RIME_CHILL_TICKS = 80, RIME_SLOW = 1, RIME_SLAM_COOLDOWN = 160;
	static final double RIME_SLAM_REACH = 4.5, RIME_SLAM_LIFT = 0.45;
	static final float RIME_SLAM_DAMAGE = 7.0F;

	static final Map<Kind, Item> ITEMS = new java.util.EnumMap<>(Kind.class);

	/** Where each turns up. Chests not listed here that hold relics give any of them. */
	static final Map<ResourceKey<LootTable>, Kind> THEMES = Map.ofEntries(
		Map.entry(BuiltInLootTables.BASTION_TREASURE, Kind.SOUL_SABER), Map.entry(BuiltInLootTables.BASTION_OTHER, Kind.SOUL_SABER),
		Map.entry(BuiltInLootTables.BASTION_BRIDGE, Kind.SOUL_SABER), Map.entry(BuiltInLootTables.BASTION_HOGLIN_STABLE, Kind.SOUL_SABER),
		Map.entry(BuiltInLootTables.NETHER_BRIDGE, Kind.SOUL_SABER), Map.entry(BuiltInLootTables.RUINED_PORTAL, Kind.SOUL_SABER),
		Map.entry(BuiltInLootTables.WOODLAND_MANSION, Kind.GRAND_SHIELD), Map.entry(BuiltInLootTables.PILLAGER_OUTPOST, Kind.GRAND_SHIELD),
		Map.entry(BuiltInLootTables.STRONGHOLD_CORRIDOR, Kind.GRAND_SHIELD), Map.entry(EnderscapeLoot.STRONGHOLD_ARMORY, Kind.GRAND_SHIELD),
		Map.entry(StellarityLoot.STRONGHOLD_CORRIDOR, Kind.GRAND_SHIELD), Map.entry(StellarityLoot.END_SHIP_TREASURE, Kind.VOIDREAVER),
		Map.entry(BuiltInLootTables.END_CITY_TREASURE, Kind.VOIDREAVER), Map.entry(EnderscapeLoot.END_CITY_CHEST, Kind.VOIDREAVER),
		Map.entry(BuiltInLootTables.ANCIENT_CITY, Kind.ECHO_CLEAVER),
		Map.entry(BuiltInLootTables.SHIPWRECK_TREASURE, Kind.TIDEBREAKER), Map.entry(BuiltInLootTables.BURIED_TREASURE, Kind.TIDEBREAKER),
		Map.entry(BuiltInLootTables.UNDERWATER_RUIN_BIG, Kind.TIDEBREAKER),
		Map.entry(BuiltInLootTables.DESERT_PYRAMID, Kind.SUNFANG), Map.entry(BuiltInLootTables.JUNGLE_TEMPLE, Kind.SUNFANG));

	private RelicWeapons() {
	}

	static void register() {
		item(Kind.SOUL_SABER, "soul_saber", new Item.Properties().sword(ToolMaterial.NETHERITE, 3.5F, -2.2F).fireResistant());
		item(Kind.GRAND_SHIELD, "grand_shield", new Item.Properties()
			.durability(1200)
			.repairable(ItemTags.IRON_TOOL_MATERIALS)
			.equippableUnswappable(EquipmentSlot.OFFHAND)
			.delayedComponent(DataComponents.BLOCKS_ATTACKS, context -> new BlocksAttacks(0.15F, 1.0F,
				List.of(new BlocksAttacks.DamageReduction(120.0F, Optional.empty(), 0.0F, 1.0F)),
				new BlocksAttacks.ItemDamageFunction(3.0F, 1.0F, 1.0F),
				Optional.of(context.getOrThrow(DamageTypeTags.BYPASSES_SHIELD)),
				Optional.of(SoundEvents.SHIELD_BLOCK), Optional.of(SoundEvents.SHIELD_BREAK)))
			.component(DataComponents.BREAK_SOUND, SoundEvents.SHIELD_BREAK));
		item(Kind.VOIDREAVER, "voidreaver", new Item.Properties().sword(ToolMaterial.NETHERITE, 3.0F, -2.4F));
		item(Kind.ECHO_CLEAVER, "echo_cleaver", new Item.Properties().sword(ToolMaterial.NETHERITE, 6.0F, -3.0F));
		item(Kind.TIDEBREAKER, "tidebreaker", new Item.Properties().sword(ToolMaterial.DIAMOND, 4.0F, -2.4F));
		item(Kind.SUNFANG, "sunfang", new Item.Properties().sword(ToolMaterial.DIAMOND, 3.5F, -2.2F));
		// (every one of them is a relic from the start: it's handed over by a fallen knight, never by a relic chest)
		item(Kind.LONG_VIGIL, "long_vigil", new Item.Properties().sword(ToolMaterial.NETHERITE, 6.0F, -2.9F).fireResistant()
			.component(ArsenalRelics.RELIC, true));
		item(Kind.RIMECLAW, "rimeclaw", new Item.Properties().sword(ToolMaterial.DIAMOND, 2.0F, -1.6F).component(ArsenalRelics.RELIC, true));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> ITEMS.values().forEach(output::accept));

		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (damageTaken <= 0.0F || !(source.getEntity() instanceof LivingEntity attacker) || source.getDirectEntity() != attacker
				|| !(entity.level() instanceof ServerLevel level)) {
				return;
			}
			Kind kind = kind(attacker.getMainHandItem());
			if (kind == null) {
				return;
			}
			switch (kind) {
				case SOUL_SABER -> {
					attacker.heal(damageTaken * LIFE_STEAL);
					level.sendParticles(ParticleTypes.SOUL, entity.getX(), entity.getY() + entity.getBbHeight() * 0.6, entity.getZ(), 4, 0.2, 0.3, 0.2, 0.02);
				}
				case VOIDREAVER -> entity.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, REAVER_BLIND_TICKS, 0), attacker);
				case TIDEBREAKER -> {
					if (attacker.isInWaterOrRain() && entity.isAlive()) {
						entity.setInvulnerableTime(0);
						entity.hurtServer(level, level.damageSources().magic(), TIDE_BONUS);
						level.sendParticles(ParticleTypes.SPLASH, entity.getX(), entity.getY() + entity.getBbHeight() * 0.6, entity.getZ(), 20, 0.3, 0.3, 0.3, 0.1);
					}
				}
				case SUNFANG -> {
					Flames.touch(level, entity, SUN_FIRE_SECONDS, attacker);
					Flames.area(level, entity.getBoundingBox().inflate(AbilityPower.size(attacker, SUN_SPLASH)), SUN_FIRE_SECONDS, attacker,
						e -> e != entity && !(e instanceof net.minecraft.world.entity.OwnableEntity pet && pet.getOwner() == attacker));
				}
				case RIMECLAW -> chill(level, entity, attacker);
				case LONG_VIGIL -> {
					entity.addEffect(new MobEffectInstance(MobEffects.WITHER, VIGIL_WITHER_TICKS, 0), attacker);
					Long until = VIGILS.remove(attacker.getUUID());
					if (until != null && until >= level.getGameTime() && entity.isAlive()) {
						entity.setInvulnerableTime(0);
						entity.hurtServer(level, level.damageSources().magic(), VIGIL_ANSWER);
						level.sendParticles(ParticleTypes.SOUL, entity.getX(), entity.getY() + entity.getBbHeight() * 0.6, entity.getZ(), 14, 0.3, 0.4, 0.3, 0.05);
						level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), SoundEvents.WITHER_BREAK_BLOCK, SoundSource.PLAYERS, 0.7F, 0.6F);
					}
				}
				default -> {
				}
			}
		});
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> VIGILS.clear());
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (player.isBlocking() && kind(player.getUseItem()) == Kind.GRAND_SHIELD && arts(player)) {
					reflect(player);
				}
			}
		});
	}

	private static void item(Kind kind, String name, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id(name));
		properties.setId(key).rarity(Rarity.EPIC).component(DataComponents.LORE, new ItemLore(List.of(
			Component.translatable("item.jaymospowers." + name + ".lore1").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC),
			Component.translatable("item.jaymospowers." + name + ".lore2").withStyle(ChatFormatting.DARK_PURPLE))));
		Item item = kind == Kind.GRAND_SHIELD ? new Shield(properties) : new Relic(properties, kind);
		ITEMS.put(kind, Registry.register(BuiltInRegistries.ITEM, key, item));
	}

	/** Rimeclaw's cold: frozen through and slowed. */
	private static void chill(ServerLevel level, LivingEntity entity, LivingEntity by) {
		entity.setTicksFrozen(Math.max(entity.getTicksFrozen(), entity.getTicksRequiredToFreeze() + RIME_CHILL_TICKS));
		entity.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, RIME_CHILL_TICKS, RIME_SLOW), by);
		level.sendParticles(ParticleTypes.SNOWFLAKE, entity.getX(), entity.getY() + entity.getBbHeight() * 0.6, entity.getZ(), 8, 0.3, 0.3, 0.3, 0.02);
	}

	/**
	 * A relic flying on its own (an Attendant Blade, {@code RiftBlade}) cut {@code entity} for {@code damage}: the gift it
	 * has in the hand goes with it. (The Long Vigil's stance answer stays in the hand.)
	 */
	public static void flyingCut(ServerLevel level, ItemStack relic, LivingEntity entity, LivingEntity owner, float damage) {
		Kind kind = kind(relic);
		if (kind == null) {
			return;
		}
		switch (kind) {
			case SOUL_SABER -> {
				owner.heal(damage * LIFE_STEAL);
				level.sendParticles(ParticleTypes.SOUL, entity.getX(), entity.getY() + entity.getBbHeight() * 0.6, entity.getZ(), 4, 0.2, 0.3, 0.2, 0.02);
			}
			case VOIDREAVER -> entity.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, REAVER_BLIND_TICKS, 0), owner);
			case TIDEBREAKER -> {
				if (entity.isInWaterOrRain() && entity.isAlive()) {
					entity.setInvulnerableTime(0);
					entity.hurtServer(level, level.damageSources().magic(), TIDE_BONUS);
					level.sendParticles(ParticleTypes.SPLASH, entity.getX(), entity.getY() + entity.getBbHeight() * 0.6, entity.getZ(), 20, 0.3, 0.3, 0.3, 0.1);
				}
			}
			case SUNFANG -> Flames.touch(level, entity, SUN_FIRE_SECONDS, owner);
			case RIMECLAW -> chill(level, entity, owner);
			case LONG_VIGIL -> entity.addEffect(new MobEffectInstance(MobEffects.WITHER, VIGIL_WITHER_TICKS, 0), owner);
			default -> {
			}
		}
	}

	/** Which relic weapon this is, if any. */
	static @Nullable Kind kind(ItemStack stack) {
		if (stack.getItem() instanceof Relic relic) {
			return relic.kind;
		}
		return stack.getItem() instanceof Shield ? Kind.GRAND_SHIELD : null;
	}

	/** A relic weapon for a chest of {@code table} (its own kind there, any kind elsewhere). */
	static ItemStack make(@Nullable ResourceKey<LootTable> table, RandomSource random) {
		Kind kind = table == null ? null : THEMES.get(table);
		while (kind == null || kind == Kind.LONG_VIGIL || kind == Kind.RIMECLAW) {
			kind = Kind.values()[random.nextInt(Kind.values().length)];
		}
		return new ItemStack(ITEMS.get(kind));
	}

	/** The Grand Shield raised: anything flying at you within reach turns back on whoever loosed it. */
	private static void reflect(ServerPlayer player) {
		ServerLevel level = player.level();
		for (Projectile projectile : level.getEntitiesOfClass(Projectile.class, player.getBoundingBox().inflate(REFLECT_RANGE),
			p -> p.getOwner() != player && p.isAlive())) {
			Vec3 v = projectile.getDeltaMovement();
			Vec3 toPlayer = player.getBoundingBox().getCenter().subtract(projectile.position());
			if (v.lengthSqr() < 1.0E-4 || v.dot(toPlayer) <= 0.0) {
				continue;
			}
			Entity shooter = projectile.getOwner();
			Vec3 back = shooter != null ? shooter.getEyePosition().subtract(projectile.position()).normalize().scale(v.length() * REFLECT_SPEEDUP)
				: v.scale(-REFLECT_SPEEDUP);
			projectile.setDeltaMovement(back);
			projectile.setOwner(player);
			projectile.syncVelocity = true;
			level.sendParticles(ParticleTypes.ENCHANTED_HIT, projectile.getX(), projectile.getY(), projectile.getZ(), 8, 0.2, 0.2, 0.2, 0.2);
			level.playSound(null, projectile.getX(), projectile.getY(), projectile.getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS, 1.0F, 1.5F);
		}
	}

	/** Every living thing near the line from {@code from} along {@code dir} for {@code range} (not {@code self}). */
	private static List<LivingEntity> alongLine(ServerLevel level, LivingEntity self, Vec3 from, Vec3 dir, double range, double width) {
		Vec3 to = from.add(dir.scale(range));
		return level.getEntitiesOfClass(LivingEntity.class, new AABB(from, to).inflate(width), e -> {
			return e != self && e.isAlive() && !e.isSpectator() && onLine(e, from, dir, range, width);
		});
	}

	private static boolean onLine(Entity e, Vec3 from, Vec3 dir, double range, double width) {
		Vec3 c = e.getBoundingBox().getCenter();
		double t = net.minecraft.util.Mth.clamp(c.subtract(from).dot(dir), 0.0, range);
		return c.distanceTo(from.add(dir.scale(t))) <= width + e.getBbWidth() * 0.5;
	}

	/** A relic sword: its gift on right click. */
	public static final class Relic extends Item {
		final Kind kind;

		Relic(Properties properties, Kind kind) {
			super(properties);
			this.kind = kind;
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			// the art is on F + right click in the Close stance (ArsenalClose), and right click alone raises the guard there
			// (GuardKeyClient); anyone else is told where the art is
			if (player instanceof ServerPlayer serverPlayer && !arts(serverPlayer) && !player.getCooldowns().isOnCooldown(player.getItemInHand(hand))) {
				serverPlayer.sendOverlayMessage(Component.translatable("message.jaymospowers.relic.no_arts", Component.keybind("key.jaymospowers.guard"))
					.withStyle(net.minecraft.ChatFormatting.GRAY));
			}
			return InteractionResult.PASS;
		}

		/** The relic's art, out of {@code hand}. */
		void art(ServerLevel server, ServerPlayer player, InteractionHand hand) {
			ItemStack stack = player.getItemInHand(hand);
			if (player.getCooldowns().isOnCooldown(stack)) {
				return;
			}
			int cooldown = switch (this.kind) {
				case SOUL_SABER -> slash(server, player);
				case VOIDREAVER -> blink(server, player);
				case ECHO_CLEAVER -> boom(server, player);
				case TIDEBREAKER -> riptide(server, player, stack);
				case SUNFANG -> sand(server, player);
				case LONG_VIGIL -> vigil(server, player);
				case RIMECLAW -> rimeSlam(server, player);
				default -> 0;
			};
			if (cooldown <= 0) {
				return;
			}
			player.getCooldowns().addCooldown(stack, cooldown);
			player.swing(hand, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		}

		private static int rimeSlam(ServerLevel level, ServerPlayer player) {
			for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(AbilityPower.size(player, RIME_SLAM_REACH), 1.0, AbilityPower.size(player, RIME_SLAM_REACH)),
				e -> e != player && e.isAlive() && !(e instanceof net.minecraft.world.entity.OwnableEntity pet && pet.getOwner() == player))) {
				if (target.hurtServer(level, level.damageSources().playerAttack(player), RIME_SLAM_DAMAGE)) {
					target.setDeltaMovement(target.getDeltaMovement().add(0.0, RIME_SLAM_LIFT, 0.0));
					target.needsSync = true;
					chill(level, target, player);
				}
			}
			level.sendParticles(ParticleTypes.SNOWFLAKE, player.getX(), player.getY() + 0.2, player.getZ(), 70, AbilityPower.size(player, RIME_SLAM_REACH) * 0.5, 0.15, AbilityPower.size(player, RIME_SLAM_REACH) * 0.5,
				0.06);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.2F, 0.5F);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 0.6F);
			return RIME_SLAM_COOLDOWN;
		}

		private static int vigil(ServerLevel level, ServerPlayer player) {
			player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, VIGIL_STANCE_TICKS, VIGIL_RESISTANCE, false, false, true));
			VIGILS.put(player.getUUID(), level.getGameTime() + VIGIL_STANCE_TICKS);
			level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, player.getX(), player.getY() + 0.1, player.getZ(), 24, 0.6, 0.05, 0.6, 0.02);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.NETHERITE_BLOCK_PLACE, SoundSource.PLAYERS, 1.2F, 0.5F);
			return VIGIL_COOLDOWN;
		}

		private static int slash(ServerLevel level, ServerPlayer player) {
			Vec3 eye = player.getEyePosition();
			Vec3 dir = player.getLookAngle();
			for (LivingEntity target : alongLine(level, player, eye, dir, SLASH_RANGE, SLASH_WIDTH)) {
				target.hurtServer(level, level.damageSources().playerAttack(player), SLASH_DAMAGE);
			}
			// the soul fire catches everything it passes through
			Flames.area(level, new AABB(eye, eye.add(dir.scale(SLASH_RANGE))).inflate(SLASH_WIDTH), SLASH_FIRE_SECONDS, player,
				e -> onLine(e, eye, dir, SLASH_RANGE, SLASH_WIDTH));
			for (double d = 1.0; d <= SLASH_RANGE; d += 0.5) {
				Vec3 at = eye.add(dir.scale(d));
				level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, at.x, at.y, at.z, 2, 0.25, 0.05, 0.25, 0.01);
			}
			level.sendParticles(ParticleTypes.SWEEP_ATTACK, eye.x + dir.x * 2.0, eye.y + dir.y * 2.0, eye.z + dir.z * 2.0, 1, 0.0, 0.0, 0.0, 0.0);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 0.6F);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 1.2F, 0.8F);
			return SLASH_COOLDOWN;
		}

		private static int blink(ServerLevel level, ServerPlayer player) {
			Entity target = com.jaymospowers.power.web.WebPower.entityInSight(player, BLINK_RANGE);
			if (!(target instanceof LivingEntity)) {
				return 0;
			}
			Vec3 facing = target.getLookAngle().horizontal();
			facing = facing.lengthSqr() < 1.0E-4 ? target.position().subtract(player.position()).horizontal().normalize() : facing.normalize();
			Vec3 behind = target.position().subtract(facing.scale(target.getBbWidth() * 0.5 + 1.0));
			if (!level.noCollision(player, player.getBoundingBox().move(behind.subtract(player.position())))) {
				behind = target.position().add(0.0, target.getBbHeight() + 0.1, 0.0);
			}
			level.sendParticles(MagicFx.VOID, player.getX(), player.getY() + 1.0, player.getZ(), 30, 0.3, 0.6, 0.3, 0.1);
			float yaw = (float)(net.minecraft.util.Mth.atan2(facing.z, facing.x) * net.minecraft.util.Mth.RAD_TO_DEG) - 90.0F;
			player.teleportTo(level, behind.x, behind.y, behind.z, Set.of(), yaw, player.getXRot(), false);
			level.sendParticles(MagicFx.VOID, behind.x, behind.y + 1.0, behind.z, 30, 0.3, 0.6, 0.3, 0.1);
			level.playSound(null, behind.x, behind.y, behind.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 1.0F, 0.6F);
			return BLINK_COOLDOWN;
		}

		private static int boom(ServerLevel level, ServerPlayer player) {
			Vec3 eye = player.getEyePosition();
			Vec3 dir = player.getLookAngle();
			for (LivingEntity target : alongLine(level, player, eye, dir, BOOM_RANGE, BOOM_WIDTH)) {
				target.hurtServer(level, level.damageSources().sonicBoom(player), BOOM_DAMAGE);
				Vec3 push = dir.scale(1.2).add(0.0, 0.3, 0.0);
				target.push(push.x, push.y, push.z);
				target.syncVelocity = true;
			}
			for (double d = 1.5; d <= BOOM_RANGE; d += 1.0) {
				Vec3 at = eye.add(dir.scale(d));
				level.sendParticles(ParticleTypes.SONIC_BOOM, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
			}
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 2.0F, 1.0F);
			com.jaymospowers.core.Shakes.heavy(player, player.getEyePosition().add(dir.scale(2.0)), BOOM_RANGE, 1.3F);
			return BOOM_COOLDOWN;
		}

		private static int riptide(ServerLevel level, ServerPlayer player, ItemStack stack) {
			float strength = player.isInWaterOrRain() ? 1.0F : 0.7F;
			Vec3 v = player.getLookAngle().scale(RIPTIDE_SPEED * strength).add(0.0, 0.2, 0.0);
			player.startAutoSpinAttack(RIPTIDE_TICKS, RIPTIDE_DAMAGE * strength, stack);
			player.setDeltaMovement(v);
			player.syncVelocity = true;
			net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player, new com.jaymospowers.power.web.WebNet.Nudge(v));
			level.sendParticles(ParticleTypes.SPLASH, player.getX(), player.getY() + 1.0, player.getZ(), 40, 0.4, 0.6, 0.4, 0.2);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_RIPTIDE_3, SoundSource.PLAYERS, 1.0F, 1.0F);
			return RIPTIDE_COOLDOWN;
		}

		/** Sunfang thrown spinning: out of the hand, it hangs on the first foe it strikes and comes back through a rift. */
		static boolean spin(ServerLevel level, ServerPlayer player, InteractionHand hand) {
			ItemStack blade = player.getItemInHand(hand);
			ItemStack thrownStack = blade.copyWithCount(1);
			player.getCooldowns().addCooldown(blade, SPIN_COOLDOWN);
			com.jaymospowers.armory.ThrownWeapon thrown = net.minecraft.world.entity.projectile.Projectile.spawnProjectileFromRotation(
				(l, owner, stack) -> new com.jaymospowers.armory.ThrownWeapon(l, owner, stack), level, thrownStack, player, 0.0F, SPIN_SPEED, 1.0F);
			thrown.hurled(SPIN_DAMAGE, true);
			thrown.grind(SPIN_GRIND);
			thrown.pickup = player.hasInfiniteMaterials() ? net.minecraft.world.entity.projectile.arrow.AbstractArrow.Pickup.CREATIVE_ONLY
				: net.minecraft.world.entity.projectile.arrow.AbstractArrow.Pickup.ALLOWED;
			blade.shrink(1);
			player.swing(hand, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_THROW.value(), SoundSource.PLAYERS, 1.0F, 0.8F);
			return true;
		}

		private static int sand(ServerLevel level, ServerPlayer player) {
			Vec3 eye = player.getEyePosition();
			Vec3 dir = player.getLookAngle();
			for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(SAND_RANGE),
				e -> e != player && e.isAlive() && !e.isSpectator())) {
				Vec3 to = target.getBoundingBox().getCenter().subtract(eye);
				if (to.length() > SAND_RANGE || to.normalize().dot(dir) < SAND_CONE) {
					continue;
				}
				target.hurtServer(level, level.damageSources().playerAttack(player), SAND_DAMAGE);
				target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 60, 0), player);
				target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 60, 1), player);
			}
			net.minecraft.core.particles.BlockParticleOption sandDust = new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.FALLING_DUST,
				net.minecraft.world.level.block.Blocks.SAND.defaultBlockState());
			for (double d = 1.0; d <= SAND_RANGE; d += 0.5) {
				Vec3 at = eye.add(dir.scale(d));
				level.sendParticles(sandDust, at.x, at.y, at.z, 6, d * 0.15, d * 0.1, d * 0.15, 0.0);
			}
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SAND_BREAK, SoundSource.PLAYERS, 1.5F, 0.6F);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.HUSK_AMBIENT, SoundSource.PLAYERS, 0.8F, 0.6F);
			return SAND_COOLDOWN;
		}
	}

	/** The Grand Shield: a shield (its gift is in {@link #reflect}). */
	public static final class Shield extends ShieldItem {
		Shield(Properties properties) {
			super(properties);
		}
	}
}
