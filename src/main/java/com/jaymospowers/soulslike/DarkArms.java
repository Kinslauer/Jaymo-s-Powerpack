package com.jaymospowers.soulslike;

import com.jaymospowers.JaymosPowers;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Unit;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.entity.projectile.hurtingprojectile.DragonFireball;
import net.minecraft.world.entity.projectile.hurtingprojectile.SmallFireball;
import net.minecraft.world.entity.projectile.hurtingprojectile.WitherSkull;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.component.Weapon;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The night bosses' weapons (their WeaponRegistry), with the old mod's stats and moves: the Night Prowler's Soul Reaper and
 * Forlorn Scythe, the Returning Knight's Nightfall, the Monarch of Chaos's Withered Whimstaff and the Old Champion's
 * Draugr. Summons are Kingdoms' soul creatures, raised as the wielder's allies ({@link SoulHarvest}).
 */
public final class DarkArms {
	public static final TagKey<Item> LOST_SOUL_TOOL_MATERIALS = TagKey.create(Registries.ITEM, JaymosPowers.id("lost_soul_tool_materials"));
	public static final TagKey<Item> IRON_BLOCK_TOOL_MATERIALS = TagKey.create(Registries.ITEM, JaymosPowers.id("iron_block_tool_materials"));
	/** Their lost-soul scythe (1537 uses, enchantability 14) and iron-block hammer (1537 uses, enchantability 16). */
	static final ToolMaterial LOST_SOUL = new ToolMaterial(BlockTags.INCORRECT_FOR_DIAMOND_TOOL, 1537, 9.0F, -1.0F, 14, LOST_SOUL_TOOL_MATERIALS);
	static final ToolMaterial IRON_BLOCK = new ToolMaterial(BlockTags.INCORRECT_FOR_DIAMOND_TOOL, 1537, 6.0F, -1.0F, 16, IRON_BLOCK_TOOL_MATERIALS);
	/** The Forlorn Scythe's skull's mana, the Whimstaff's bolt's. */
	static final float SKULL_MANA = 5.0F, WHIM_MANA = 6.0F;

	public static Item SOUL_REAPER, FORLORN_SCYTHE, NIGHTFALL, WITHERED_WHIMSTAFF, DRAUGR;
	/** The Draugr's look at night (its item model's condition). */
	public static net.minecraft.core.component.DataComponentType<Unit> DRAUGR_NIGHT;

	private DarkArms() {
	}

	static void init() {
		SoulHarvest.init();
		// the skull count toward a charged one is kept over a rejoin (so play is the same), and dropped when the server stops
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> SKULLS.clear());
		DRAUGR_NIGHT = net.minecraft.core.Registry.register(net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_TYPE,
			JaymosPowers.id("draugr_night"),
			net.minecraft.core.component.DataComponentType.<Unit>builder().persistent(Unit.CODEC).networkSynchronized(Unit.STREAM_CODEC).build());
		SOUL_REAPER = weapon("soul_reaper", SoulsArms.MOONSTONE_OR_VERGLAS, 11, 1.0F, false, new SoulsWeapon.Moves()
			.kill(SoulHarvest::harvest).use(DarkArms::soulRelease).ability(SoulHarvest::gather)
			.tip("soul_harvest", 1).tip("soul_release", 2).tip("soul_gather", 1));
		FORLORN_SCYTHE = weapon("forlorn_scythe", LOST_SOUL, 11, 1.0F, false, new SoulsWeapon.Moves()
			.kill(SoulHarvest::harvest).use(DarkArms::witherRelease)
			.tip("soul_harvest", 1).tip("soul_release_wither", 3, MoonlightSword.fmt(SKULL_MANA)));
		NIGHTFALL = weapon("nightfall", IRON_BLOCK, 11, 1.0F, true, new SoulsWeapon.Moves()
			.hit(BossArms::ultraHeavy).hold(DarkArms::obliterate).ability(DarkArms::unbreakable).kill(DarkArms::raiseRemnant)
			.tip("ultra_heavy", 2).tip("obliterate", 1).tip("unbreakable", 1).tip("remnants", 1));
		WITHERED_WHIMSTAFF = weapon("withered_whimstaff", SoulsArms.MOONSTONE_OR_VERGLAS, 8, 1.2F, false, new SoulsWeapon.Moves()
			.use(DarkArms::whim).tip("whimsy", 2, MoonlightSword.fmt(WHIM_MANA)));
		DRAUGR = weapon("draugr", SoulsArms.MOONSTONE_OR_VERGLAS, 1, 1.6F, false, new SoulsWeapon.Moves()
			.bonus(DarkArms::draugrNight).tick(DarkArms::draugrLook).tip("draugr", 1));
	}

	private static Item weapon(String id, ToolMaterial material, int damage, float speed, boolean ultraHeavy, SoulsWeapon.Moves moves) {
		return SoulsLevel.melee(Soulslike.item(id, p -> new SoulsWeapon(p, moves), p -> {
			Item.Properties q = p.sword(material, damage, speed - SoulsArms.BASE_SPEED).rarity(Rarity.EPIC).fireResistant();
			return ultraHeavy ? q.component(DataComponents.WEAPON, new Weapon(1, BossArms.ULTRA_HEAVY_SHIELD)) : q;
		}));
	}

	// ---- the Soul Reaper ----

	/** What the Soul Reaper raises for its souls: the most it can afford (sneaking, the next below). */
	private static final int[] COSTS = {3, 10, 30};
	private static final String[] KINDS = {"familiar_ghost", "forlorn", "soulmass"};

	/**
	 * Soul Release: spends souls on the strongest soul it can afford, raised three blocks ahead as an ally, its health and
	 * strike raised by the souls held (more with each level).
	 */
	static boolean soulRelease(ServerPlayer player, ItemStack stack) {
		int souls = SoulHarvest.of(stack);
		int pick = -1;
		for (int i = 0; i < COSTS.length; i++) {
			if (souls >= COSTS[i] || player.isCreative()) {
				pick = i;
			}
		}
		if (pick < 0) {
			return false;
		}
		if (player.isShiftKeyDown() && pick > 0) {
			pick--;
		}
		int lvl = SoulsLevel.of(stack);
		float health = Math.min(50.0F, souls * (1.0F + 0.2F * lvl));
		float attack = Math.min(15.0F, souls * (0.1F + 0.05F * lvl));
		Vec3 at = player.getLookAngle().scale(3.0).add(player.position());
		Entity summon = SoulHarvest.summon(player, KINDS[pick], at.x, player.getY() + 0.1, at.z, health, attack, COSTS[pick]);
		if (summon == null) {
			return false;
		}
		if (!player.isCreative()) {
			SoulHarvest.add(stack, -COSTS[pick]);
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.EVOKER_PREPARE_SUMMON, SoundSource.PLAYERS, 0.8F, 1.0F);
		stack.hurtAndBreak(3, player, SoulsWeapon.slot(player, stack));
		return true;
	}

	// ---- the Forlorn Scythe ----

	/** Each player's last skull, and how many they've loosed since a charged one. */
	private static final Map<UUID, UUID> LAST_SKULL = new HashMap<>();
	private static final Map<UUID, Integer> SKULLS = new HashMap<>();

	/**
	 * Soul Release (wither): the last skull still flying bursts, and a wither skull flies, every third one charged (a
	 * bigger burst). Each costs a soul and mana.
	 */
	static boolean witherRelease(ServerPlayer player, ItemStack stack) {
		if (!(player.level() instanceof ServerLevel level) || SoulHarvest.of(stack) < 1 && !player.isCreative() || !SoulsMagic.pay(player, SKULL_MANA)) {
			return false;
		}
		UUID last = LAST_SKULL.remove(player.getUUID());
		if (last != null && level.getEntity(last) instanceof WitherSkull old && old.isAlive()) {
			level.explode(old, old.getX(), old.getY(), old.getZ(), old.isDangerous() ? 2.0F : 1.0F, Level.ExplosionInteraction.MOB);
			old.discard();
		}
		int count = SKULLS.getOrDefault(player.getUUID(), 1);
		boolean charged = count >= 3;
		SKULLS.put(player.getUUID(), charged ? 1 : count + 1);
		Vec3 dir = player.getLookAngle();
		WitherSkull skull = new WitherSkull(level, player, dir.scale(3.0));
		skull.setPos(player.getX() + dir.x, player.getEyeY() - 0.1 + dir.y, player.getZ() + dir.z);
		skull.setDangerous(charged);
		level.addFreshEntity(skull);
		LAST_SKULL.put(player.getUUID(), skull.getUUID());
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WITHER_SHOOT, SoundSource.PLAYERS, 0.6F, 1.2F);
		if (!player.isCreative()) {
			SoulHarvest.add(stack, -1);
		}
		player.getCooldowns().addCooldown(stack, 10);
		stack.hurtAndBreak(1, player, SoulsWeapon.slot(player, stack));
		return true;
	}

	// ---- Nightfall ----

	/**
	 * Obliterate: held and let go, the hammer comes down three blocks ahead, striking all there for 18 (+2 a level) and
	 * throwing them up. Fifteen seconds' rest (less a level).
	 */
	static boolean obliterate(ServerPlayer player, ItemStack stack, int held) {
		if (held < BossArms.CHARGED || !(player.level() instanceof ServerLevel level)) {
			return false;
		}
		int lvl = SoulsLevel.of(stack);
		Vec3 look = player.getLookAngle();
		Vec3 at = player.position().add(look.x * 3.0, 0.0, look.z * 3.0);
		AABB box = new AABB(at.x - 3.0, at.y - 1.0, at.z - 3.0, at.x + 3.0, at.y + 3.0, at.z + 3.0);
		for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, box, e -> e != player && e.isAlive() && !e.isAlliedTo(player))) {
			if (victim.hurtServer(level, level.damageSources().playerAttack(player), 18.0F + 2.0F * lvl)) {
				victim.push(0.0, 0.5, 0.0);
				victim.needsSync = true;
			}
		}
		level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, at.x, at.y + 0.2, at.z, 120, 1.5, 0.2, 1.5, 0.1);
		level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y + 0.5, at.z, 4, 1.0, 0.3, 1.0, 0.0);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.0F, 0.8F);
		player.getCooldowns().addCooldown(stack, player.isCreative() ? 10 : Math.max(80, 300 - 50 * lvl));
		stack.hurtAndBreak(3, player, SoulsWeapon.slot(player, stack));
		return true;
	}

	/** Unbreakable (the ability key): Absorption III and Resistance for ten seconds. */
	static boolean unbreakable(ServerPlayer player, ItemStack stack) {
		player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 200, 2));
		player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 200, 0));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ANVIL_USE, SoundSource.PLAYERS, 0.8F, 0.8F);
		player.getCooldowns().addCooldown(stack, player.isCreative() ? 10 : Math.max(60, 500 - 70 * SoulsLevel.of(stack)));
		stack.hurtAndBreak(3, player, SoulsWeapon.slot(player, stack));
		return true;
	}

	/** An undead slain with Nightfall may (three in ten) rise again as a Remnant fighting for its slayer. */
	static void raiseRemnant(ServerPlayer player, ItemStack stack, LivingEntity victim) {
		if (victim.is(EntityTypeTags.UNDEAD) && player.getRandom().nextDouble() < 0.3) {
			SoulHarvest.summon(player, "remnant", victim.getX(), victim.getY() + 0.1, victim.getZ(), 0.0F, 0.0F, 0);
		}
	}

	// ---- the Withered Whimstaff ----

	/**
	 * Whimsy (their Wabbajack): looses something at random, worse or better by luck (more with each level): an arrow, a
	 * snowball, a fire charge or a wither skull; a dragon's fireball; or at best a charged wither skull. Each costs mana.
	 * TODO: their Wabbajack bolt (random effects, bats, lightning) isn't ported; a charged wither skull stands in for it.
	 */
	static boolean whim(ServerPlayer player, ItemStack stack) {
		if (!(player.level() instanceof ServerLevel level) || !SoulsMagic.pay(player, WHIM_MANA)) {
			return false;
		}
		float luck = 0.4F * SoulsLevel.of(stack) + (float) player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.LUCK);
		double roll = player.getRandom().nextDouble() + luck * 0.05;
		Vec3 dir = player.getLookAngle();
		Projectile shot;
		if (roll < 0.55) {
			shot = switch (player.getRandom().nextInt(4)) {
				case 0 -> {
					Arrow arrow = new Arrow(level, player, new ItemStack(Items.ARROW), null);
					arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
					yield arrow;
				}
				case 1 -> new Snowball(level, player, new ItemStack(Items.SNOWBALL));
				case 2 -> new SmallFireball(level, player, dir.scale(1.5));
				default -> new WitherSkull(level, player, dir.scale(1.5));
			};
		} else if (roll < 0.9) {
			shot = new DragonFireball(level, player, dir.scale(1.5));
		} else {
			WitherSkull skull = new WitherSkull(level, player, dir.scale(1.5));
			skull.setDangerous(true);
			shot = skull;
		}
		shot.setPos(player.getX() + dir.x, player.getEyeY() - 0.1 + dir.y, player.getZ() + dir.z);
		if (shot instanceof Arrow || shot instanceof Snowball) {
			shot.shootFromRotation(player, player.getXRot(), player.getYRot(), 0.0F, 1.5F, 1.0F);
		}
		level.addFreshEntity(shot);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.EVOKER_CAST_SPELL, SoundSource.PLAYERS, 0.8F, 1.3F);
		player.getCooldowns().addCooldown(stack, 4);
		stack.hurtAndBreak(1, player, SoulsWeapon.slot(player, stack));
		return true;
	}

	// ---- the Draugr ----

	/** Whether it's night where {@code player} is (a world with a sky). */
	static boolean night(ServerPlayer player) {
		return player.level().dimensionType().hasSkyLight() && player.level().isDarkOutside();
	}

	/** The Draugr wakes at night: ten more damage (+0.5 a level). */
	static float draugrNight(ServerPlayer player, ItemStack stack, LivingEntity target) {
		return night(player) ? 10.0F + 0.5F * SoulsLevel.of(stack) : 0.0F;
	}

	/** Its look follows the night. */
	static void draugrLook(ServerPlayer player, ItemStack stack, boolean held) {
		boolean night = night(player);
		if (night != stack.has(DRAUGR_NIGHT)) {
			if (night) {
				stack.set(DRAUGR_NIGHT, Unit.INSTANCE);
			} else {
				stack.remove(DRAUGR_NIGHT);
			}
		}
	}
}
