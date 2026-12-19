package com.jaymospowers.soulslike;

import com.jaymospowers.JaymosPowers;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.util.Unit;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.component.Weapon;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Soulslike blades of blood, light and moon (their WeaponRegistry), with the old mod's stats and moves: the Bloodletter,
 * Wraithbane, Glimmerfang, the Hallowed Moon Sword and Greatsword (one trick weapon), the Sealing Sword and the Heap of
 * Raw Iron.
 */
public final class HolyArms {
	/** A lit look (Glimmerfang near foes, the Sealing Sword at full health): its item model's condition. */
	public static net.minecraft.core.component.DataComponentType<Unit> LIT;
	/** The Hallowed Moon blades' essence for Moonfall, and Moonfall's and a sword beam's mana. */
	static final int MOON_ESSENCE = 50;
	static final float MOONFALL_MANA = 20.0F, BEAM_MANA = 4.0F;

	public static Item BLOODLETTER, WRAITHBANE, GLIMMERFANG, HALLOWED_MOON_SWORD, HALLOWED_MOON_GREATSWORD, SEALING_SWORD, HEAP_OF_RAW_IRON;

	private HolyArms() {
	}

	static void init() {
		// the life steal's wait, one entry a player, else kept for everyone who ever swung it
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> BLOOD.remove(handler.player.getUUID()));
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> BLOOD.clear());
		LIT = net.minecraft.core.Registry.register(net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("souls_lit"),
			net.minecraft.core.component.DataComponentType.<Unit>builder().persistent(Unit.CODEC).networkSynchronized(Unit.STREAM_CODEC).build());
		BLOODLETTER = weapon("bloodletter", BossArms.CRIMSON, 8, 1.6F, false, new SoulsWeapon.Moves()
			.hit(HolyArms::lifeSteal).tip("life_steal", 1).tip("overheal", 1));
		WRAITHBANE = weapon("wraithbane", SoulsArms.MOONSTONE_OR_VERGLAS, 7, 1.6F, false, new SoulsWeapon.Moves()
			.hit(HolyArms::spellblade).hit(BossArms::blazingBlade).hit(Echo::mark)
			.tip("spellblade", 1).tip("blazing_blade", 2).tip("echo", 2));
		GLIMMERFANG = weapon("glimmerfang", SoulsArms.MOONSTONE_OR_VERGLAS, 6, 1.6F, false, new SoulsWeapon.Moves()
			.bonus((p, s, t) -> t.is(EntityTypeTags.ARTHROPOD) ? SoulsLevel.scaled(s, 4.0F, 1.0F) : 0.0F)
			.tick((p, s, held) -> {
				if (p.tickCount % 10 == 0) {
					lit(s, foesNear(p, 16.0));
				}
			})
			.tip("spiders_bane", 1).tip("luminate", 1));
		HALLOWED_MOON_SWORD = weapon("hallowed_moon_sword", SoulsArms.MOONSTONE_OR_VERGLAS, 7, 1.6F, false, new SoulsWeapon.Moves()
			.bonus(HolyArms::righteous).bonus((p, s, t) -> 2.0F * Math.min(1.0F, Essence.of(s) / (float) MOON_ESSENCE))
			.hit((p, s, t) -> Essence.add(s, 1 + 2 * SoulsLevel.of(s), MOON_ESSENCE)).trick(() -> HolyArms.HALLOWED_MOON_GREATSWORD)
			.tip("righteous", 1).tip("moon_essence", 1));
		HALLOWED_MOON_GREATSWORD = weapon("hallowed_moon_greatsword", SoulsArms.MOONSTONE_OR_VERGLAS, 10, 1.2F, false, new SoulsWeapon.Moves()
			.bonus(HolyArms::righteous).hit((p, s, t) -> Essence.add(s, 3 + 3 * SoulsLevel.of(s), MOON_ESSENCE))
			.hold(HolyArms::moonfall).trick(() -> HolyArms.HALLOWED_MOON_SWORD)
			.tip("righteous", 1).tip("moonfall", 2, MoonlightSword.fmt(MOONFALL_MANA)));
		SEALING_SWORD = weapon("sealing_sword", SoulsArms.MOONSTONE_OR_VERGLAS, 8, 1.6F, false, new SoulsWeapon.Moves()
			.bonus(HolyArms::righteous).swing(HolyArms::skywardStrike)
			.tick((p, s, held) -> lit(s, p.getHealth() >= p.getMaxHealth() || SoulsLevel.of(s) >= SoulsLevel.MAX))
			.tip("righteous", 1).tip("skyward_strikes", 2, MoonlightSword.fmt(BEAM_MANA)));
		HEAP_OF_RAW_IRON = weapon("heap_of_raw_iron", DarkArms.IRON_BLOCK, 10, 1.0F, true, new SoulsWeapon.Moves()
			.hit(BossArms::ultraHeavy).bonus(HolyArms::dragonsScourge).ability(HolyArms::rage)
			.tip("ultra_heavy", 2).tip("dragons_scourge", 1).tip("rage", 1));
		ServerTickEvents.END_SERVER_TICK.register(server -> Echo.tick());
	}

	private static Item weapon(String id, ToolMaterial material, int damage, float speed, boolean ultraHeavy, SoulsWeapon.Moves moves) {
		Rarity rarity = id.equals("glimmerfang") ? Rarity.RARE : Rarity.EPIC;
		return SoulsLevel.melee(Soulslike.item(id, p -> new SoulsWeapon(p, moves), p -> {
			Item.Properties q = p.sword(material, damage, speed - SoulsArms.BASE_SPEED).rarity(rarity);
			if (!id.equals("glimmerfang") && !id.equals("heap_of_raw_iron")) {
				q = q.fireResistant();
			}
			return ultraHeavy ? q.component(DataComponents.WEAPON, new Weapon(1, BossArms.ULTRA_HEAVY_SHIELD)) : q;
		}));
	}

	/** Sets or clears {@code stack}'s lit look. */
	static void lit(ItemStack stack, boolean lit) {
		if (lit != stack.has(LIT)) {
			if (lit) {
				stack.set(LIT, Unit.INSTANCE);
			} else {
				stack.remove(LIT);
			}
		}
	}

	static boolean foesNear(ServerPlayer player, double range) {
		return !player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(range), e -> e instanceof Enemy && e.isAlive())
			.isEmpty();
	}

	/** Righteous: two more (+0.5 a level) on the undead. */
	static float righteous(ServerPlayer player, ItemStack stack, LivingEntity target) {
		return target.is(EntityTypeTags.UNDEAD) ? SoulsLevel.scaled(stack, 2.0F, 0.5F) : 0.0F;
	}

	// ---- the Bloodletter ----

	private static final Map<UUID, Long> BLOOD = new HashMap<>();

	/**
	 * Life Steal: a strike heals 2 (+0.5 a level); Overheal: at full health it shields instead (Absorption, 5 s). At most
	 * every 3 s (less a level).
	 */
	static void lifeSteal(ServerPlayer player, ItemStack stack, LivingEntity target) {
		long now = player.level().getGameTime();
		Long next = BLOOD.get(player.getUUID());
		if (next != null && now < next) {
			return;
		}
		int lvl = SoulsLevel.of(stack);
		if (player.getHealth() >= player.getMaxHealth()) {
			player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 100 + 10 * lvl, (int) (0.5F * lvl)));
		} else {
			player.heal(SoulsLevel.scaled(stack, 2.0F, 0.5F));
		}
		BLOOD.put(player.getUUID(), now + Math.max(10, 60 - 10 * lvl));
	}

	// ---- Wraithbane ----

	/** Spellblade: each strike adds 2 magic damage (+0.5 a level), half on a player. */
	static void spellblade(ServerPlayer player, ItemStack stack, LivingEntity target) {
		if (player.level() instanceof ServerLevel level && target.isAlive()) {
			float magic = SoulsLevel.scaled(stack, 2.0F, 0.5F) * (target instanceof Player ? 0.5F : 1.0F);
			target.setInvulnerableTime(0);
			target.hurtServer(level, level.damageSources().indirectMagic(player, player), magic);
		}
	}

	/**
	 * Echo (their effect): a strike marks the foe for 2 s (+0.3 a level); when it ends, half (+a tenth a level) of all it
	 * took meanwhile strikes it again. Once every 7 s (less a level). Held here, not as an effect.
	 */
	static final class Echo {
		private record Mark(ServerPlayer by, LivingEntity target, float health, float share, long until) {
		}

		private static final List<Mark> MARKS = new ArrayList<>();
		private static final Map<UUID, Long> NEXT = new HashMap<>();

		static void mark(ServerPlayer player, ItemStack stack, LivingEntity target) {
			long now = player.level().getGameTime();
			Long next = NEXT.get(player.getUUID());
			if (next != null && now < next) {
				return;
			}
			int lvl = SoulsLevel.of(stack);
			MARKS.add(new Mark(player, target, target.getHealth(), 0.5F + 0.1F * lvl, now + 40 + 6 * lvl));
			NEXT.put(player.getUUID(), now + Math.max(60, 140 - 20 * lvl));
		}

		static void tick() {
			if (MARKS.isEmpty()) {
				return;
			}
			for (Mark mark : new ArrayList<>(MARKS)) {
				LivingEntity target = mark.target();
				if (!target.isAlive() || mark.by().isRemoved()) {
					MARKS.remove(mark);
					continue;
				}
				if (target.level().getGameTime() < mark.until() || !(target.level() instanceof ServerLevel level)) {
					continue;
				}
				MARKS.remove(mark);
				float taken = mark.health() - target.getHealth();
				if (taken > 0.0F) {
					target.setInvulnerableTime(0);
					target.hurtServer(level, level.damageSources().indirectMagic(mark.by(), mark.by()), taken * mark.share());
					level.sendParticles(ParticleTypes.SCULK_SOUL, target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(), 12, 0.3, 0.4,
						0.3, 0.02);
				}
			}
		}
	}

	// ---- the Hallowed Moon Greatsword ----

	/**
	 * Moonfall: held and let go once full of essence (or at the top level), moonlight strikes three blocks ahead for 20
	 * (+4 a level), and pillars of it erupt in a line beyond, 8 (+1 a level). The essence is spent.
	 */
	static boolean moonfall(ServerPlayer player, ItemStack stack, int held) {
		int lvl = SoulsLevel.of(stack);
		if (held < BossArms.CHARGED || lvl < SoulsLevel.MAX && Essence.of(stack) < MOON_ESSENCE || !(player.level() instanceof ServerLevel level)
			|| !SoulsMagic.pay(player, MOONFALL_MANA)) {
			return false;
		}
		float power = 20.0F + 4.0F * lvl;
		Vec3 look = player.getLookAngle();
		Vec3 at = player.position().add(look.x * 3.0, 0.0, look.z * 3.0);
		for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(3.0),
			e -> e != player && e.isAlive() && !e.isAlliedTo(player))) {
			if (victim.hurtServer(level, level.damageSources().playerAttack(player), power)) {
				victim.push(0.0, 0.3 + 0.1 * lvl, 0.0);
				victim.needsSync = true;
			}
		}
		Vec3 flat = new Vec3(look.x, 0.0, look.z);
		flat = flat.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, player.getYRot()) : flat.normalize();
		int ruptures = 8 + lvl;
		for (int i = 0; i < ruptures; i++) {
			Vec3 p = player.position().add(flat.scale(4.0 + 1.75 * i));
			SoulsMagic.moonPillar(player, p.x, Mth.floor(player.getY()), p.z, power, 1.85F, i * 2);
		}
		level.sendParticles(ParticleTypes.END_ROD, at.x, at.y + 0.3, at.z, 100, 1.5, 0.3, 1.5, 0.15);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.0F, 1.3F);
		if (lvl < SoulsLevel.MAX) {
			Essence.spend(stack);
		}
		player.getCooldowns().addCooldown(stack, player.isCreative() ? 10 : Math.max(60, 150 - 30 * lvl));
		stack.hurtAndBreak(5, player, SoulsWeapon.slot(player, stack));
		return true;
	}

	// ---- the Sealing Sword ----

	/**
	 * Skyward Strikes: at full health (or at the top level), each swing looses blades of moonlight: one (+0.4 a level),
	 * 11 damage (+3 a level), each for mana.
	 */
	static boolean skywardStrike(ServerPlayer player, ItemStack stack) {
		int lvl = SoulsLevel.of(stack);
		if (player.getHealth() < player.getMaxHealth() && lvl < SoulsLevel.MAX) {
			return false;
		}
		int beams = (int) (1 + 0.4F * lvl);
		boolean any = false;
		for (int i = 0; i < beams; i++) {
			if (!SoulsMagic.pay(player, BEAM_MANA)) {
				break;
			}
			int pair = (i + 1) / 2;
			float yaw = i == 0 ? 0.0F : (i % 2 == 1 ? -pair : pair) * MoonlightSword.SPREAD;
			any |= SoulsMagic.shoot(player, "moonlight", 11.0F + 3.0F * lvl, yaw, 1.5F);
		}
		if (any) {
			player.getCooldowns().addCooldown(stack, 10);
		}
		return any;
	}

	// ---- the Heap of Raw Iron ----

	/** Dragon's Scourge: three more (+2 a level) on dragons. */
	static float dragonsScourge(ServerPlayer player, ItemStack stack, LivingEntity target) {
		return target.getType() == net.minecraft.world.entity.EntityTypes.ENDER_DRAGON ? SoulsLevel.scaled(stack, 3.0F, 2.0F) : 0.0F;
	}

	/**
	 * Rage (the ability key): Strength (+0.4 a level) for 10 s (+1 a level). TODO: their Bloodthirsty effect isn't ported;
	 * the rage gives only Strength until it is.
	 */
	static boolean rage(ServerPlayer player, ItemStack stack) {
		int lvl = SoulsLevel.of(stack);
		player.addEffect(new MobEffectInstance(MobEffects.STRENGTH, 200 + 20 * lvl, (int) (0.4F * lvl)));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.RAVAGER_ROAR, SoundSource.PLAYERS, 0.8F, 1.2F);
		player.getCooldowns().addCooldown(stack, player.isCreative() ? 10 : Math.max(40, 200 - 20 * lvl));
		return true;
	}
}
