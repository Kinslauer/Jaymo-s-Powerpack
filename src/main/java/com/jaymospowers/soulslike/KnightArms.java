package com.jaymospowers.soulslike;

import com.jaymospowers.JaymosPowers;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.component.Weapon;
import net.minecraft.world.phys.Vec3;

/**
 * Soulslike knightly arms (their WeaponRegistry), with the old mod's stats and moves: the Chapel Hammer, the Silver Sword
 * and Beastwarden's Blade (trick weapons that share the Silver Sword), the Furyblade, Duskedge, Mistveil and Excalibur.
 */
public final class KnightArms {
	public static final TagKey<Item> ECHO_SHARD_TOOL_MATERIALS = TagKey.create(Registries.ITEM, JaymosPowers.id("echo_shard_tool_materials"));
	static final ToolMaterial ECHO_SHARD = new ToolMaterial(BlockTags.INCORRECT_FOR_NETHERITE_TOOL, 2548, 10.0F, -1.0F, 10, ECHO_SHARD_TOOL_MATERIALS);
	/** Mana for Duskedge's ring or line of blades, Mistveil's wave and Excalibur's sonic boom. */
	static final float EDGE_MANA = 15.0F, WAVE_MANA = 8.0F, BOOM_MANA = 10.0F;

	public static Item CHAPEL_HAMMER, SILVER_SWORD, BEASTWARDENS_BLADE, FURYBLADE, DUSKEDGE, MISTVEIL, EXCALIBUR;

	private KnightArms() {
	}

	static void init() {
		CHAPEL_HAMMER = weapon("chapel_hammer", Rarity.RARE, DarkArms.IRON_BLOCK, 9, 1.0F, true, false, new SoulsWeapon.Moves()
			.hit(BossArms::ultraHeavy).trick(() -> KnightArms.SILVER_SWORD).tip("ultra_heavy", 2));
		SILVER_SWORD = weapon("silver_sword", Rarity.RARE, DarkArms.IRON_BLOCK, 6, 1.6F, false, false, new SoulsWeapon.Moves()
			.bonus(HolyArms::righteous).trickBack(() -> KnightArms.CHAPEL_HAMMER).tip("righteous", 1));
		BEASTWARDENS_BLADE = weapon("beastwardens_blade", Rarity.RARE, DarkArms.IRON_BLOCK, 8, 1.2F, false, false, new SoulsWeapon.Moves()
			.bonus(HolyArms::righteous).trick(() -> KnightArms.SILVER_SWORD).tip("righteous", 1));
		FURYBLADE = weapon("furyblade", Rarity.EPIC, SoulsArms.MOONSTONE_OR_VERGLAS, 7, 1.6F, false, true, new SoulsWeapon.Moves()
			.hit(KnightArms::fury).tick(KnightArms::soulOfCinder).tip("fury", 1).tip("soul_of_cinder", 1));
		DUSKEDGE = weapon("duskedge", Rarity.EPIC, SoulsArms.MOONSTONE_OR_VERGLAS, 10, 1.2F, false, true, new SoulsWeapon.Moves()
			.hit(KnightArms::taintedEdge).hold(KnightArms::edgeLine).ability(KnightArms::edgeRing)
			.tip("tainted_edge", 2).tip("edge_of_night", 2, MoonlightSword.fmt(EDGE_MANA)));
		MISTVEIL = weapon("mistveil", Rarity.EPIC, SoulsArms.MOONSTONE_OR_VERGLAS, 9, 1.6F, false, true, new SoulsWeapon.Moves()
			.hold(KnightArms::moonveilWave).tip("bleed", 1).tip("moonveil", 2, MoonlightSword.fmt(WAVE_MANA)));
		EXCALIBUR = weapon("excalibur", Rarity.EPIC, ECHO_SHARD, 8, 1.6F, false, true, new SoulsWeapon.Moves()
			.guard(KnightArms::lifeGuard).hold(KnightArms::sonicBoom).tick(KnightArms::lightbringer)
			.tip("life_guard", 2).tip("sonic_boom", 1, MoonlightSword.fmt(BOOM_MANA)).tip("lightbringer", 1));
	}

	private static Item weapon(String id, Rarity rarity, ToolMaterial material, int damage, float speed, boolean ultraHeavy, boolean fireproof,
		SoulsWeapon.Moves moves) {
		return SoulsLevel.melee(Soulslike.item(id, p -> new SoulsWeapon(p, moves), p -> {
			Item.Properties q = p.sword(material, damage, speed - SoulsArms.BASE_SPEED).rarity(rarity);
			if (fireproof) {
				q = q.fireResistant();
			}
			return ultraHeavy ? q.component(DataComponents.WEAPON, new Weapon(1, BossArms.ULTRA_HEAVY_SHIELD)) : q;
		}));
	}

	// ---- the Furyblade ----

	/** Fury: each strike quickens you (Haste), a step more each time, up to Haste IV (more with upgrade levels). */
	static void fury(ServerPlayer player, ItemStack stack, LivingEntity target) {
		int lvl = SoulsLevel.of(stack);
		MobEffectInstance haste = player.getEffect(MobEffects.HASTE);
		int amp = haste == null ? 0 : Math.min((int) (3 + 0.8F * lvl), haste.getAmplifier() + (int) (1 + 0.4F * lvl));
		player.addEffect(new MobEffectInstance(MobEffects.HASTE, 60 + 10 * lvl, amp));
	}

	/**
	 * Soul of Cinder: held while burning, it strengthens you. TODO: their Soul of Cinder effect (+2 attack damage an
	 * amplifier, 4 to start) isn't ported; Strength II (+6) stands in for it.
	 */
	static void soulOfCinder(ServerPlayer player, ItemStack stack, boolean held) {
		if (held && player.tickCount % 20 == 0 && player.isOnFire()) {
			int lvl = SoulsLevel.of(stack);
			player.addEffect(new MobEffectInstance(MobEffects.STRENGTH, 200 + 40 * lvl, 1));
		}
	}

	// ---- Duskedge ----

	/** A blighted body: armour shields it less (theirs was an effect; held here), and when it decays its armour wears. */
	private record Blight(int amp, long until, long decayUntil) {
	}

	private static final Map<LivingEntity, Blight> BLIGHTS = new WeakHashMap<>();

	/**
	 * Tainted Edge: each strike blights the foe a step deeper for 3 s (+0.5 s a level); past ten steps, a player's armour
	 * decays as well. TODO: their Blight and Decay effects aren't ported; both are kept here (Decay wears the armour at
	 * once, as much as their effect would over its time).
	 */
	static void taintedEdge(ServerPlayer player, ItemStack stack, LivingEntity target) {
		int lvl = SoulsLevel.of(stack);
		long now = target.level().getGameTime();
		Blight old = BLIGHTS.get(target);
		boolean on = old != null && now < old.until();
		int amp = on ? Math.min(255, old.amp() + (int) (1 + 0.4F * lvl)) : 0;
		long decayUntil = old == null ? 0L : old.decayUntil();
		if (amp >= 10 && now >= decayUntil && target instanceof Player) {
			int decayAmp = (int) (0.4F * lvl);
			int ticks = 80 + 20 * lvl;
			int wear = ticks / Math.max(1, 10 - 2 * decayAmp) * (decayAmp + 1);
			for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
				ItemStack armour = target.getItemBySlot(slot);
				if (!armour.isEmpty()) {
					armour.hurtAndBreak(wear, target, slot);
				}
			}
			decayUntil = now + ticks;
		}
		BLIGHTS.put(target, new Blight(amp, now + 60 + 10 * lvl, decayUntil));
	}

	/** Blights {@code target} at least {@code amp} deep for {@code ticks} (the Sword of the Nightlord's). */
	static void blight(LivingEntity target, int amp, int ticks) {
		long now = target.level().getGameTime();
		Blight old = BLIGHTS.get(target);
		int deep = old != null && now < old.until() ? Math.max(amp, old.amp()) : amp;
		BLIGHTS.put(target, new Blight(deep, now + ticks, old == null ? 0L : old.decayUntil()));
	}

	/** What a blighted body takes: more, the deeper the blight and the more armour it wears. */
	static float blighted(LivingEntity victim, float damage) {
		if (BLIGHTS.isEmpty()) {
			return damage;
		}
		Blight blight = BLIGHTS.get(victim);
		if (blight == null || victim.level().getGameTime() >= blight.until() || victim.getArmorValue() <= 0) {
			return damage;
		}
		return damage + (float) (damage * Math.log(blight.amp() + 1) * victim.getArmorValue() / 60.0);
	}

	/** Edge of Night (held, then let go): blades of night rise in a line ahead, 10 (+2 a level), 10 damage (+2 a level). */
	static boolean edgeLine(ServerPlayer player, ItemStack stack, int held) {
		if (held < BossArms.CHARGED || !SoulsMagic.pay(player, EDGE_MANA)) {
			return false;
		}
		int lvl = SoulsLevel.of(stack);
		Vec3 ahead = Vec3.directionFromRotation(0.0F, player.getYRot());
		int count = 10 + 2 * lvl;
		for (int i = 0; i < count; i++) {
			Vec3 at = player.position().add(ahead.scale(4.0 + 1.25 * i));
			SoulsMagic.nightsEdge(player, at.x, Mth.floor(player.getY()), at.z, 10.0F + 2.0F * lvl, i);
		}
		return edgeDone(player, stack, lvl);
	}

	/** Edge of Night (the ability key): a ring of blades of night rises round you, 3 (+0.6 a level), 10 damage (+2 a level). */
	static boolean edgeRing(ServerPlayer player, ItemStack stack) {
		if (!SoulsMagic.pay(player, EDGE_MANA)) {
			return false;
		}
		int lvl = SoulsLevel.of(stack);
		int count = (int) (3 + 0.6F * lvl);
		for (int i = 0; i < count; i++) {
			float yaw = player.getYRot() + 360.0F * i / count;
			Vec3 at = player.position().add(Vec3.directionFromRotation(0.0F, yaw).scale(1.75));
			SoulsMagic.nightsEdge(player, at.x, Mth.floor(player.getY()), at.z, 10.0F + 2.0F * lvl, 0);
		}
		return edgeDone(player, stack, lvl);
	}

	private static boolean edgeDone(ServerPlayer player, ItemStack stack, int lvl) {
		player.getCooldowns().addCooldown(stack, player.isCreative() ? 10 : Math.max(40, 120 - 8 * lvl));
		stack.hurtAndBreak(1, player, SoulsWeapon.slot(player, stack));
		return true;
	}

	// ---- Mistveil ----

	/**
	 * Moonveil (held, then let go): a wave of moonlight flies flat ahead, 8 damage (+2.5 a level); sneak to send a tall
	 * one further, 12 (+3 a level).
	 */
	static boolean moonveilWave(ServerPlayer player, ItemStack stack, int held) {
		if (held < BossArms.CHARGED || !SoulsMagic.pay(player, WAVE_MANA)) {
			return false;
		}
		int lvl = SoulsLevel.of(stack);
		boolean tall = player.isShiftKeyDown();
		SoulsMagic.moonveil(player, tall ? 12.0F + 3.0F * lvl : 8.0F + 2.5F * lvl, tall ? 15 : 6, tall);
		int cooldown = Math.max(0, 30 - 10 * lvl);
		if (cooldown > 0) {
			player.getCooldowns().addCooldown(stack, cooldown);
		}
		stack.hurtAndBreak(3, player, SoulsWeapon.slot(player, stack));
		return true;
	}

	// ---- Excalibur ----

	/**
	 * Life Guard: held, it takes 30% (+4% a level) of each blow on itself, in wear; a blow that would kill you may (30%,
	 * +2% a level) be thrown back instead, in a burst round you, 10 damage (+3 a level), at a heavy cost in wear.
	 */
	static float lifeGuard(ServerPlayer player, ItemStack stack, DamageSource source, float damage) {
		if (damage <= 0.0F || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || player.damageCooldownTime > 10
			|| !(player.level() instanceof ServerLevel level)) {
			return damage;
		}
		int lvl = SoulsLevel.of(stack);
		int wear = Math.round(damage);
		float left = damage * (1.0F - (0.3F + 0.04F * lvl));
		if (player.getHealth() - left <= 0.0F && player.getRandom().nextFloat() < 0.3F + 0.02F * lvl) {
			float range = 2.5F + 0.5F * lvl;
			for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(range),
				e -> e != player && e.isAlive() && !e.isAlliedTo(player))) {
				near.hurtServer(level, level.damageSources().explosion(player, player), 10.0F + 3.0F * lvl);
				shove(near, player, 1.0 + 0.2 * lvl);
			}
			level.sendParticles(ParticleTypes.SCULK_SOUL, player.getX(), player.getY() + 1.0, player.getZ(), 80, 1.0, 1.0, 1.0, 0.1);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 1.0F, 1.0F);
			left = 0.0F;
			wear += 20 - 2 * lvl;
		}
		level.sendParticles(ParticleTypes.SOUL, player.getX(), player.getY() + 1.0, player.getZ(), Math.min(10, Math.round(damage)), 0.4, 0.6, 0.4,
			0.0);
		if (wear > 0) {
			stack.hurtAndBreak(wear, player, SoulsWeapon.slot(player, stack));
		}
		return left;
	}

	/**
	 * Sonic Boom (held, then let go): a warden's boom strikes your foe, or the nearest one within 16 blocks (+2 a level),
	 * for 10 (+3 a level), through armour and walls.
	 */
	static boolean sonicBoom(ServerPlayer player, ItemStack stack, int held) {
		if (held < BossArms.CHARGED || !(player.level() instanceof ServerLevel level)) {
			return false;
		}
		int lvl = SoulsLevel.of(stack);
		double maxRange = 40.0 + 5.0 * lvl, search = 16.0 + 2.0 * lvl;
		LivingEntity target = player.getLastHurtMob();
		if (target == null || !target.isAlive() || target.isAlliedTo(player) || player.distanceToSqr(target) > maxRange * maxRange) {
			target = null;
			double best = search * search;
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(search),
				e -> e != player && e.isAlive() && !e.isAlliedTo(player) && !(e instanceof ArmorStand))) {
				double d = player.distanceToSqr(e);
				if (d <= best) {
					best = d;
					target = e;
				}
			}
		}
		if (target == null || !SoulsMagic.pay(player, BOOM_MANA)) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.PLAYERS, 0.6F, 1.6F);
			return false;
		}
		Vec3 from = player.getEyePosition();
		Vec3 to = target.position().add(0.0, target.getBbHeight() * 0.5, 0.0);
		Vec3 step = to.subtract(from);
		int n = Mth.floor(step.length()) + 7;
		Vec3 dir = step.normalize();
		for (int i = 1; i < n; i++) {
			Vec3 p = from.add(dir.scale(i));
			level.sendParticles(ParticleTypes.SONIC_BOOM, p.x, p.y, p.z, 1, 0.0, 0.0, 0.0, 0.0);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 3.0F, 1.0F);
		if (target.hurtServer(level, level.damageSources().sonicBoom(player), 10.0F + 3.0F * lvl)) {
			double push = 0.5 + 0.1 * lvl;
			target.push(dir.x * 2.5 * push, 0.5 * push, dir.z * 2.5 * push);
			target.needsSync = true;
		}
		player.getCooldowns().addCooldown(stack, player.isCreative() ? 10 : Math.max(40, 100 - 8 * lvl));
		stack.hurtAndBreak(1, player, SoulsWeapon.slot(player, stack));
		return true;
	}

	/** Throws {@code target} back from {@code from} by {@code strength}, as a knockback would. */
	static void shove(LivingEntity target, LivingEntity from, double strength) {
		Vec3 away = new Vec3(target.getX() - from.getX(), 0.0, target.getZ() - from.getZ());
		away = away.lengthSqr() < 1.0E-4 ? Vec3.ZERO : away.normalize().scale(strength * 0.5);
		target.push(away.x, Math.min(0.4, 0.1 + strength * 0.2), away.z);
		target.needsSync = true;
		target.syncVelocity = true;
	}

	/** Lightbringer: in hand, darkness and blindness don't hold you; shaking one off brings Night Vision, Speed and Strength. */
	static void lightbringer(ServerPlayer player, ItemStack stack, boolean held) {
		if (!held && player.getOffhandItem() != stack || player.tickCount % 5 != 0) {
			return;
		}
		boolean shook = player.removeEffect(MobEffects.DARKNESS) | player.removeEffect(MobEffects.BLINDNESS);
		if (shook) {
			int ticks = 300 + 30 * SoulsLevel.of(stack);
			player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, ticks, 0));
			player.addEffect(new MobEffectInstance(MobEffects.SPEED, ticks, 0));
			player.addEffect(new MobEffectInstance(MobEffects.STRENGTH, ticks, 0));
		}
	}
}
