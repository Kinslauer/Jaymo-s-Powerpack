package com.jaymospowers.core.hats;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.BladeBlood;
import com.jaymospowers.core.wounds.BodyPart;
import com.jaymospowers.core.wounds.Downed;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Hats that come off, yours and everyone's ({@link LooseHat} is one once it's off). Andy picked every way of it:
 * <ul>
 * <li><b>A blow to the head</b> ({@link #onHit}): an arrow, a bullet or a heavy blow always takes a hat, a light one mostly. A
 * helmet stays on for anything but a heavy blow.</li>
 * <li><b>Going down</b> ({@link #thrown}): knocked flat, swept or thrown.</li>
 * <li><b>Dying</b> ({@link #died}): before the loot and the corpse, so a hat lies beside its dead owner.</li>
 * <li><b>A near miss</b> ({@link #passed}): an arrow or a bullet through the air just over or beside the head.</li>
 * <li><b>A hard wind</b> ({@link #windy}): a storm's gusts, and always a tornado's. Kingdoms' wind, so none without it.</li>
 * </ul>
 * What counts as a hat is {@link #HATS}; a helmet is {@link #HELMETS}. Hoods, masks, coifs and crowns are in neither. One that's
 * cursed to stay on stays on.
 */
public final class Hats {
	// ===== the knobs ================================================================================================
	/** How often a light blow to the head takes a hat (an arrow, a bullet or a heavy blow always does). */
	static final float LIGHT_CHANCE = 0.6F;
	/** A blow to the head is heavy from this share of the whole body's health, or from a heavy blunt weapon ({@link BladeBlood#heavyBlunt}). */
	static final float HEAVY_SHARE = 0.25F;
	/** How often the dying lose theirs, when the blow that killed them didn't take it. */
	static final float DYING_CHANCE = 0.85F;
	/** How near the crown a shot must pass to take a hat (blocks, round the hat's own box). */
	static final double NEAR = 0.3;
	/** How often people out in a hard wind lose theirs (the chance each look), and the ticks between looks. */
	static final float WIND_CHANCE = 0.12F;
	static final int WIND_EVERY = 20;
	/** How far from a player the wind is looked for (blocks). */
	static final double WIND_RANGE = 32.0;
	/** How hard a hat flies (blocks a tick, along the ground and up). */
	static final double FLING = 0.22, FLING_UP = 0.26, FALL_FLING = 0.1;
	/** A shot slower than this (blocks a tick) has stopped; one is followed this long at the most (ticks). */
	static final double SHOT_STOPPED = 0.05;
	static final int SHOT_TIMEOUT = 100;
	// ================================================================================================================

	/** Cloth, straw and leather hats: anything that hits the head, a fall, the wind or a near miss takes one off. */
	public static final TagKey<Item> HATS = TagKey.create(Registries.ITEM, JaymosPowers.id("hats"));
	/** Helmets a heavy blow knocks off; {@link #STAY_ON} are the ones that are fastened to the rest of a suit. */
	public static final TagKey<Item> HELMETS = TagKey.create(Registries.ITEM, JaymosPowers.id("helmets_knocked_off"));
	public static final TagKey<Item> STAY_ON = TagKey.create(Registries.ITEM, JaymosPowers.id("helmets_stay_on"));
	/** The head slot among the baubles. */
	static final int HEAD_BAUBLE = List.of(Baubles.SLOTS).indexOf(Baubles.Kind.HEAD);

	/** An arrow or the like in the air, where it was a tick ago and whom it has passed. */
	private static final class Shot {
		final Projectile projectile;
		Vec3 last;
		int age;

		Shot(Projectile projectile) {
			this.projectile = projectile;
			this.last = projectile.position();
		}
	}

	private static final List<Shot> SHOTS = new ArrayList<>();

	private Hats() {
	}

	public static void init() {
		LooseHat.register();
		HatPickup.register();
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Projectile projectile && projectile.getDeltaMovement().lengthSqr() > 0.25) {
				SHOTS.add(new Shot(projectile));
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Hats::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> SHOTS.clear());
	}

	// ---- what's worn -----------------------------------------------------------------------------------------------

	static boolean hat(ItemStack stack) {
		return !stack.isEmpty() && stack.is(HATS);
	}

	static boolean helmet(ItemStack stack) {
		return !stack.isEmpty() && stack.is(HELMETS) && !stack.is(STAY_ON) && !stack.is(HATS);
	}

	/** The hat {@code wearer} has on (a player's head bauble first, it sits over the helmet), or empty. */
	public static ItemStack worn(LivingEntity wearer) {
		if (wearer instanceof ServerPlayer player && hat(Baubles.at(player, HEAD_BAUBLE))) {
			return Baubles.at(player, HEAD_BAUBLE);
		}
		ItemStack head = wearer.getItemBySlot(EquipmentSlot.HEAD);
		return hat(head) ? head : ItemStack.EMPTY;
	}

	/** Takes the hat off {@code wearer} (or, {@code heavy}, the helmet if there's no hat over it) and returns it; empty if there's nothing that comes off. */
	private static ItemStack take(LivingEntity wearer, boolean heavy) {
		if (wearer instanceof ServerPlayer player) {
			ItemStack bauble = Baubles.at(player, HEAD_BAUBLE);
			if (hat(bauble) && !sticks(wearer, bauble)) {
				ItemStack taken = bauble.copy();
				List<ItemStack> worn = Baubles.worn(player);
				worn.set(HEAD_BAUBLE, ItemStack.EMPTY);
				Baubles.setWorn(player, worn);
				return taken;
			}
		}
		ItemStack head = wearer.getItemBySlot(EquipmentSlot.HEAD);
		if (!(hat(head) || heavy && helmet(head)) || sticks(wearer, head)) {
			return ItemStack.EMPTY;
		}
		ItemStack taken = head.copy();
		wearer.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
		return taken;
	}

	private static boolean sticks(LivingEntity wearer, ItemStack stack) {
		return EnchantmentHelper.has(stack, EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE)
			|| wearer instanceof Player player && KingdomsCompat.clings(player, stack);
	}

	// ---- the ways it comes off -------------------------------------------------------------------------------------

	/** A blow has landed on {@code landed} for {@code loss} of {@code max} (from {@code Wounds}, the one that kills as well). */
	public static void onHit(LivingEntity victim, DamageSource source, @Nullable BodyPart landed, float loss, float max) {
		if (landed != BodyPart.HEAD || loss <= 0.0F || !Downed.attack(source)) {
			return;
		}
		boolean heavy = loss >= HEAVY_SHARE * max || BladeBlood.heavyBlunt(source, loss);
		boolean shot = source.is(DamageTypeTags.IS_PROJECTILE);
		if (heavy || shot || victim.getRandom().nextFloat() < LIGHT_CHANCE) {
			knock(victim, source.getSourcePosition(), FLING, heavy);
		}
	}

	/** {@code body} goes down, knocked flat or thrown: its hat tumbles off as it lands. */
	public static void thrown(LivingEntity body) {
		knock(body, null, FALL_FLING, false);
	}

	/** {@code body} dies (before its loot and its corpse). A player keeps theirs where the dead keep their things. */
	public static void died(LivingEntity body) {
		if (!(body.level() instanceof ServerLevel level) || body instanceof Player && level.getGameRules().get(GameRules.KEEP_INVENTORY)
			|| !(body instanceof Player) && !level.getGameRules().get(GameRules.MOB_DROPS) || body.getRandom().nextFloat() >= DYING_CHANCE) {
			return;
		}
		knock(body, null, FALL_FLING, false);
	}

	/**
	 * A shot from {@code from} to {@code to} has gone by: whoever's hat was that near it, and wasn't hit, loses it. The hat goes
	 * the shot's way.
	 */
	public static void passed(ServerLevel level, @Nullable LivingEntity shooter, Vec3 from, Vec3 to) {
		for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, new AABB(from, to).inflate(1.0),
			e -> e != shooter && e.isAlive() && !worn(e).isEmpty())) {
			AABB body = near.getBoundingBox();
			double half = near.getBbWidth() * 0.5;
			AABB crown = new AABB(near.getX() - half, body.maxY - 0.25, near.getZ() - half, near.getX() + half, body.maxY + 0.15, near.getZ() + half).inflate(NEAR);
			if (body.clip(from, to).isEmpty() && crown.clip(from, to).isPresent()) {
				knock(near, near.position().subtract(to.subtract(from).normalize()), FLING, false);
			}
		}
	}

	/** Knocks the hat off {@code wearer} (a helmet too if {@code heavy}), away from {@code from} (null: any way). Null if nothing came off. */
	public static @Nullable LooseHat knock(LivingEntity wearer, @Nullable Vec3 from, double fling, boolean heavy) {
		if (!(wearer.level() instanceof ServerLevel level) || wearer instanceof Player player && (player.isCreative() || player.isSpectator())
			|| com.jaymospowers.core.within.WithinShadow.disarmed(wearer) || HatPickup.at(wearer) != null) {
			return null;
		}
		ItemStack taken = take(wearer, heavy);
		if (taken.isEmpty()) {
			return null;
		}
		RandomSource random = wearer.getRandom();
		Vec3 away = from == null ? Vec3.ZERO : wearer.position().subtract(from).multiply(1.0, 0.0, 1.0);
		away = away.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, random.nextFloat() * 360.0F) : away.normalize();
		// a helmet is heavy: it drops nearer
		double hard = hat(taken) ? 1.0 : 0.6;
		Vec3 motion = wearer.getDeltaMovement().multiply(0.5, 0.0, 0.5).add(away.x * fling * hard + (random.nextDouble() - 0.5) * 0.08,
			FLING_UP * hard * (0.8 + random.nextDouble() * 0.4), away.z * fling * hard + (random.nextDouble() - 0.5) * 0.08);
		LooseHat loose = new LooseHat(LooseHat.TYPE, level);
		loose.off(wearer, taken, motion);
		level.addFreshEntity(loose);
		level.playSound(null, loose.getX(), loose.getY(), loose.getZ(), hat(taken) ? SoundEvents.ARMOR_EQUIP_LEATHER.value() : SoundEvents.ARMOR_EQUIP_IRON.value(),
			SoundSource.PLAYERS, 0.7F, 1.3F);
		return loose;
	}

	// ---- shots in the air, and the wind ----------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		for (int i = SHOTS.size() - 1; i >= 0; i--) {
			Shot shot = SHOTS.get(i);
			Projectile p = shot.projectile;
			if (p.isRemoved() || ++shot.age > SHOT_TIMEOUT || shot.age > 3 && p.getDeltaMovement().lengthSqr() < SHOT_STOPPED * SHOT_STOPPED
				|| !(p.level() instanceof ServerLevel level)) {
				SHOTS.remove(i);
				continue;
			}
			Vec3 from = shot.last, to = p.position();
			shot.last = to;
			if (from.distanceToSqr(to) > 0.04) {
				passed(level, p.getOwner() instanceof LivingEntity owner ? owner : null, from, to);
			}
		}
		if (server.getTickCount() % WIND_EVERY == 0) {
			for (ServerLevel level : server.getAllLevels()) {
				windy(level);
			}
		}
	}

	/** The wind hard enough to take a hat at {@code who} (which way and how hard, 0-1: 1 a tornado's), or null. Kingdoms' ({@code Winds.hatWind}). */
	static @Nullable Vec3 wind(net.minecraft.world.entity.Entity who) {
		return KingdomsCompat.call("sailing.Winds", "hatWind", new Class<?>[] {net.minecraft.world.entity.Entity.class}, null, who) instanceof Vec3 wind ? wind : null;
	}

	private static void windy(ServerLevel level) {
		Set<LivingEntity> out = new HashSet<>();
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator()) {
				continue;
			}
			out.add(player);
			// (the same sky over everyone this near: no looking round in still air, and a roof over the player isn't one over the rest)
			out.addAll(level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(WIND_RANGE), m -> m.isAlive() && hat(m.getItemBySlot(EquipmentSlot.HEAD))));
		}
		for (LivingEntity who : out) {
			if (worn(who).isEmpty()) {
				continue;
			}
			Vec3 wind = wind(who);
			if (wind != null && who.getRandom().nextFloat() < WIND_CHANCE + (wind.length() >= 0.99 ? 1.0F : 0.0F)) {
				knock(who, who.position().subtract(wind), FLING, false);
			}
		}
	}
}
