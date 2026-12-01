package com.jaymospowers.power.darktide;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.web.KitchenCompat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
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
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownSplashPotion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What the risen do besides follow and fight, from Andy's ShadowsZ picks (ideas only; that mod is All Rights Reserved):
 * <ul>
 * <li><b>Ranks</b>: a shadow counts its kills ({@link DarktideShadow#kills}); at {@link DarktideShadow#RANK_KILLS} it rises a
 * rank, with more health ({@link #RANK_HEALTH}), harder hits ({@link #RANK_DAMAGE}) and armour ({@link #RANK_ARMOR}).</li>
 * <li><b>Names and gear</b>: it rises under the name it was given in the soul menu, wearing what it was handed (sneak + use
 * an item on your risen shadow; empty-handed, you take it all back). The gear sinks with it and drops only if it dies.</li>
 * <li><b>Spoils</b>: what your shadows (and an evoker shadow's vexes) kill drops at your feet.</li>
 * <li><b>Last breath</b>: a risen shadow that dies bursts into ink that blinds the foes around it.</li>
 * <li><b>Casters</b>: an evoker shadow's vexes spare you and yours; a witch shadow throws regeneration at you when you're hurt.</li>
 * <li><b>The guard bond</b>: sneak + Z at a villager, another player or one of your animals sinks your newest risen shadow
 * into their shadow. When they're hurt it surfaces and fights for them, and when it's calm again it sinks back. It wears
 * your stamina like any risen shadow and comes back to you at dawn (or when you leave).</li>
 * <li><b>The great ones fight back</b>: taking the shadow of a great body or a villager is a roll ({@link #arises}).</li>
 * <li><b>Shadows linger</b>: a body keeps its shadow {@link #LINGER_TICKS}, and only a corrupted Darktide user sees it, as
 * an ink wisp over the corpse.</li>
 * </ul>
 */
final class DarktideArmy {
	// ---- tuning ----
	static final double RANK_HEALTH = 0.25, RANK_DAMAGE = 0.2, RANK_ARMOR = 2.0;
	static final Identifier RANK_ID = JaymosPowers.id("shadow_rank");
	/** Spoils: how far from the kill drops are gathered (blocks), and the furthest master they are sent to. */
	static final double SPOILS_REACH = 2.0, SPOILS_MAX = 64.0;
	static final int SPOILS_LATE = 3;
	/** Last breath: radius (blocks) and how long the blindness lasts (ticks). */
	static final double LAST_BREATH_RADIUS = 4.0;
	static final int LAST_BREATH_TICKS = 60;
	/** Witch shadows: below this share of health their master is splashed, at most this often (ticks), from this near. */
	static final float WITCH_HURT = 0.7F;
	static final int WITCH_EVERY = 80;
	static final double WITCH_REACH = 12.0;
	/** Fierce or guarding shadows look this far for monsters (blocks) and drop one that strays this far from home. */
	static final double FIERCE_REACH = 12.0, FIERCE_LEASH = 18.0;
	/** The bond: how far from the ward a surfaced guard fights, and how long without a foe before it sinks back (ticks). */
	static final double WARD_REACH = 16.0, WARD_FOLLOW = 3.0, WARD_TELEPORT = 20.0;
	static final int WARD_CALM = 200;
	/** The great ones: up to this many tries, and the odds (see {@link #arises}). */
	static final int ARISE_TRIES = 3;
	static final String TRY_TAG = "jaymospowers_shadow_try_";
	/** How long a body keeps its shadow (ticks), how far a Darktide user sees it, and how often the wisps are sent. */
	static final int LINGER_TICKS = 6000, WISP_EVERY = 20;
	static final double WISP_REACH = 16.0;

	private record Bond(UUID owner, UUID ward, String shadow) {
	}

	private record Spoils(ServerLevel level, Vec3 at, UUID owner, long until) {
	}

	private static final List<Bond> BONDS = new ArrayList<>();
	/** Surfaced guard → its ward. */
	private static final Map<UUID, UUID> WARD = new HashMap<>();
	/** Surfaced guard → when it last had a foe (game time). */
	private static final Map<UUID, Long> WARD_FOUGHT = new HashMap<>();
	private static final List<Spoils> SPOILS = new ArrayList<>();

	private DarktideArmy() {
	}

	static void init() {
		ServerLivingEntityEvents.AFTER_DEATH.register(DarktideArmy::afterDeath);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> wardHurt(entity, source));
		ServerTickEvents.END_SERVER_TICK.register(DarktideArmy::tick);
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (player instanceof ServerPlayer sp && hand == InteractionHand.MAIN_HAND && sp.isShiftKeyDown() && entity instanceof Mob mob
				&& DarktideTide.risenOf(mob, sp)) {
				return hand(sp, mob);
			}
			return InteractionResult.PASS;
		});
	}

	static void clear() {
		BONDS.clear();
		WARD.clear();
		WARD_FOUGHT.clear();
		SPOILS.clear();
	}

	// ---- names, gear and ranks ----------------------------------------------------------------------------------------

	/** A risen shadow as its record says: its name, its gear, its rank. */
	static void dress(Mob mob, DarktideShadow shadow, ServerLevel level) {
		// it never picks things up, so nothing it was handed is pushed out of its hands and lost
		mob.setCanPickUpLoot(false);
		if (!shadow.name.isEmpty()) {
			mob.setCustomName(Component.literal(shadow.name));
		}
		shadow.items(level.registryAccess()).forEach((slot, stack) -> {
			mob.setItemSlot(slot, stack);
			mob.setDropChance(slot, 0.0F);
		});
		rank(mob, shadow.rank());
		mob.setHealth(mob.getMaxHealth());
	}

	/** Its record takes back what it holds in the slots it was handed something for (worn, maybe swapped). */
	static void undress(Mob mob, DarktideShadow shadow) {
		for (EquipmentSlot slot : List.copyOf(shadow.gear.keySet())) {
			shadow.hold(slot, mob.getItemBySlot(slot), mob.level().registryAccess());
		}
	}

	private static void rank(Mob mob, int rank) {
		modify(mob, Attributes.MAX_HEALTH, rank * RANK_HEALTH, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		modify(mob, Attributes.ATTACK_DAMAGE, rank * RANK_DAMAGE, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		modify(mob, Attributes.ARMOR, rank * RANK_ARMOR, AttributeModifier.Operation.ADD_VALUE);
	}

	private static void modify(Mob mob, Holder<Attribute> attribute, double amount, AttributeModifier.Operation operation) {
		AttributeInstance instance = mob.getAttribute(attribute);
		if (instance == null) {
			return;
		}
		instance.removeModifier(RANK_ID);
		if (amount > 0.0) {
			instance.addTransientModifier(new AttributeModifier(RANK_ID, amount, operation));
		}
	}

	/** Sneak + use on your own risen shadow: hand it what you hold, or (empty-handed) take back all it was handed. */
	private static InteractionResult hand(ServerPlayer player, Mob mob) {
		DarktideShadow shadow = DarktideTide.shadowOf(mob);
		// a mount or a pet has its own saddle, armour and chest
		if (shadow == null || mob instanceof AbstractHorse || mob instanceof TamableAnimal) {
			return InteractionResult.PASS;
		}
		ItemStack held = player.getMainHandItem();
		if (held.isEmpty()) {
			if (shadow.gear.isEmpty()) {
				return InteractionResult.PASS;
			}
			for (EquipmentSlot slot : List.copyOf(shadow.gear.keySet())) {
				give(player, mob.getItemBySlot(slot));
				mob.setItemSlot(slot, ItemStack.EMPTY);
				shadow.gear.remove(slot);
			}
		} else {
			EquipmentSlot slot = mob.getEquipmentSlotForItem(held);
			if (shadow.gear.containsKey(slot)) {
				// what you gave it before comes back; what it rose with is only shadow, and goes
				give(player, mob.getItemBySlot(slot));
			}
			ItemStack one = held.copyWithCount(1);
			held.shrink(1);
			mob.setItemSlot(slot, one);
			mob.setDropChance(slot, 0.0F);
			shadow.hold(slot, one, player.level().registryAccess());
		}
		mob.level().playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.ARMOR_EQUIP_GENERIC.value(), SoundSource.PLAYERS, 0.8F, 0.8F);
		((ServerLevel) mob.level()).sendParticles(MagicFx.miasma(DarktideLooks.INK, 1.2F), mob.getX(), mob.getY() + mob.getBbHeight() * 0.5, mob.getZ(),
			6, 0.3, 0.4, 0.3, 0.01);
		return InteractionResult.SUCCESS;
	}

	static void give(Player player, ItemStack stack) {
		if (!stack.isEmpty() && !player.addItem(stack)) {
			player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
	}

	// ---- deaths: kills, spoils, last breath -----------------------------------------------------------------------------

	/** The risen shadow a blow by {@code by} counts for: the shadow itself, or the evoker shadow whose vex it was. */
	private static @Nullable Mob creditFor(@Nullable Entity by) {
		if (by instanceof Vex vex && vex.getOwner() instanceof Mob caster) {
			by = caster;
		}
		return by instanceof Mob mob && DarktideTide.shadowOf(mob) != null ? mob : null;
	}

	private static void afterDeath(LivingEntity entity, DamageSource source) {
		if (!(entity.level() instanceof ServerLevel level)) {
			return;
		}
		wardDied(entity, level.getServer());
		Mob shadowMob = creditFor(source.getEntity());
		ServerPlayer owner = shadowMob == null ? null : DarktideTide.masterOf(shadowMob, level.getServer());
		if (shadowMob == null || owner == null) {
			return;
		}
		DarktideShadow shadow = DarktideTide.shadowOf(shadowMob);
		if (shadow != null && shadowMob.isAlive()) {
			int before = shadow.rank();
			shadow.kills++;
			if (shadow.rank() > before) {
				// it rises a rank
				float share = shadowMob.getHealth() / shadowMob.getMaxHealth();
				rank(shadowMob, shadow.rank());
				shadowMob.setHealth(shadowMob.getMaxHealth() * share);
				MagicFx.ring(level, shadowMob.position().add(0.0, 0.1, 0.0), (float) shadowMob.getBbWidth() + 1.0F, DarktideLooks.INK);
				level.sendParticles(ParticleTypes.SOUL, shadowMob.getX(), shadowMob.getY() + shadowMob.getBbHeight() * 0.5, shadowMob.getZ(), 12, 0.3, 0.5, 0.3, 0.03);
				level.playSound(null, shadowMob.getX(), shadowMob.getY(), shadowMob.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.0F, 0.8F);
				owner.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.rank_up", shadowMob.getDisplayName(), shadow.rank())
					.withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
			}
		}
		// the spoils come home: now, and once more a moment later for anything that drops late
		if (owner.level() == level && owner.distanceTo(entity) <= SPOILS_MAX) {
			Spoils spoils = new Spoils(level, entity.position(), owner.getUUID(), level.getGameTime() + SPOILS_LATE);
			gather(spoils, owner);
			SPOILS.add(spoils);
		}
	}

	private static void gather(Spoils spoils, ServerPlayer owner) {
		AABB box = new AABB(spoils.at, spoils.at).inflate(SPOILS_REACH);
		boolean any = false;
		for (Entity loot : spoils.level.getEntities((Entity) null, box, e -> (e instanceof ItemEntity || e instanceof ExperienceOrb) && e.tickCount <= SPOILS_LATE + 2)) {
			spoils.level.sendParticles(MagicFx.miasma(DarktideLooks.INK, 1.0F), loot.getX(), loot.getY() + 0.2, loot.getZ(), 3, 0.1, 0.1, 0.1, 0.0);
			loot.teleportTo(owner.getX(), owner.getY() + 0.3, owner.getZ());
			loot.setDeltaMovement(Vec3.ZERO);
			any = true;
		}
		if (any) {
			spoils.level.sendParticles(MagicFx.miasma(DarktideLooks.INK, 1.2F), owner.getX(), owner.getY() + 0.2, owner.getZ(), 6, 0.3, 0.1, 0.3, 0.0);
		}
	}

	/** A risen shadow dies (and melts): what it was handed drops, and it goes out in a burst of blinding ink. */
	static void fallen(Mob mob, @Nullable DarktideShadow shadow, @Nullable UUID owner) {
		if (!(mob.level() instanceof ServerLevel level)) {
			return;
		}
		if (shadow == null || owner == null) {
			forget(mob);
			return;
		}
		for (EquipmentSlot slot : shadow.gear.keySet()) {
			ItemStack stack = mob.getItemBySlot(slot);
			if (!stack.isEmpty()) {
				mob.spawnAtLocation(level, stack.copy());
				mob.setItemSlot(slot, ItemStack.EMPTY);
			}
		}
		Vec3 at = mob.getBoundingBox().getCenter();
		UUID ward = WARD.get(mob.getUUID());
		level.sendParticles(MagicFx.miasma(DarktideLooks.INK, 2.0F), at.x, at.y, at.z, 30, LAST_BREATH_RADIUS * 0.4, 0.6, LAST_BREATH_RADIUS * 0.4, 0.05);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.SQUID_SQUIRT, SoundSource.PLAYERS, 1.0F, 0.6F);
		for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(LAST_BREATH_RADIUS),
				e -> e != mob && e.isAlive() && !e.getUUID().equals(owner) && !e.getUUID().equals(ward) && foe(e, owner))) {
			near.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, LAST_BREATH_TICKS, 0), mob);
		}
		forget(mob);
	}

	/**
	 * Whether {@code e} counts as a foe to {@code owner}'s last breath: not one of their shadows, not a villager, not
	 * their animal, and a player only if it's the one they're fighting.
	 */
	private static boolean foe(LivingEntity e, UUID owner) {
		if (owner.equals(DarktideTide.ownerId(e)) || e instanceof AbstractVillager) {
			return false;
		}
		if (e instanceof TamableAnimal pet && pet.getOwnerReference() != null && owner.equals(pet.getOwnerReference().getUUID())) {
			return false;
		}
		return !(e instanceof Player) || DarktideTide.fighting(owner, e);
	}

	// ---- casters, tempers ---------------------------------------------------------------------------------------------

	/** Each tick for a risen shadow: a witch's tends its master. */
	static void casters(Mob mob, ServerPlayer owner) {
		if (!(mob instanceof Witch) || mob.tickCount % WITCH_EVERY != 0 || owner.getHealth() >= owner.getMaxHealth() * WITCH_HURT
			|| mob.distanceTo(owner) > WITCH_REACH || !mob.hasLineOfSight(owner) || !(mob.level() instanceof ServerLevel level)) {
			return;
		}
		ItemStack potion = PotionContents.createItemStack(Items.SPLASH_POTION, Potions.REGENERATION);
		Vec3 d = owner.position().add(owner.getDeltaMovement()).subtract(mob.getEyePosition());
		double flat = Math.sqrt(d.x * d.x + d.z * d.z);
		Projectile.spawnProjectileUsingShoot(new ThrownSplashPotion(level, mob, potion), level, potion, d.x, d.y + owner.getBbHeight() * 0.5 + flat * 0.2,
			d.z, 0.75F, 2.0F);
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.WITCH_THROW, SoundSource.HOSTILE, 1.0F, 0.8F);
	}

	/** For a fierce or guarding shadow with nothing to fight: the monster it keeps after or goes for, near {@code home}. */
	static @Nullable LivingEntity monsterNear(Mob mob, ServerPlayer owner, Vec3 home) {
		LivingEntity now = mob.getTarget();
		if (now != null && now.isAlive() && now instanceof net.minecraft.world.entity.monster.Enemy && now.position().distanceTo(home) <= FIERCE_LEASH
			&& !DarktideTide.risenOf(now, owner)) {
			return now;
		}
		if (mob.tickCount % 10 != 0) {
			return null;
		}
		LivingEntity best = null;
		double bestD = Double.MAX_VALUE;
		for (LivingEntity e : mob.level().getEntitiesOfClass(LivingEntity.class, new AABB(home, home).inflate(FIERCE_REACH),
				e -> e.isAlive() && e instanceof net.minecraft.world.entity.monster.Enemy && e != mob && !DarktideTide.risenOf(e, owner)
					&& !DarktideTide.spares(mob, e))) {
			double d = e.distanceToSqr(mob);
			if (d < bestD && mob.hasLineOfSight(e)) {
				best = e;
				bestD = d;
			}
		}
		return best;
	}

	// ---- the great ones -----------------------------------------------------------------------------------------------

	/**
	 * Z held on a body whose shadow is still in it, done: whether the shadow comes. Anything under
	 * {@link DarktideSouls#GREAT_HEALTH} that isn't a villager always comes. A great body or a villager comes on a roll:
	 * 90%, less 1% for each 5 health it had, up to 20% more for Flow and 15% more in the dark (10% to 95%). Each miss is
	 * one of {@link #ARISE_TRIES}; after the last its shadow is gone.
	 */
	static boolean arises(ServerPlayer player, DarktideLive live, ServerLevel level, Entity corpse, EntityType<?> type, boolean villagerLook) {
		Entity sample = type.create(level, EntitySpawnReason.LOAD);
		boolean villager = villagerLook || sample instanceof AbstractVillager;
		float health = sample instanceof LivingEntity living ? living.getMaxHealth() : 20.0F;
		if (sample != null) {
			sample.discard();
		}
		if (!villager && health < DarktideSouls.GREAT_HEALTH) {
			return true;
		}
		boolean dark = level.getMaxLocalRawBrightness(corpse.blockPosition()) <= DarktideDark.DARK_LIGHT;
		double chance = 0.9 - health / 500.0 + live.flow / DarktideFlow.MAX * 0.2 + (dark ? 0.15 : 0.0);
		chance = Math.max(0.1, Math.min(0.95, chance));
		if (level.getRandom().nextDouble() < chance) {
			return true;
		}
		int tries = 1;
		while (corpse.entityTags().contains(TRY_TAG + tries)) {
			tries++;
		}
		corpse.addTag(TRY_TAG + tries);
		Vec3 at = corpse.getBoundingBox().getCenter();
		level.sendParticles(MagicFx.miasma(DarktideLooks.INK, 1.6F), at.x, at.y, at.z, 16, 0.4, 0.3, 0.4, 0.06);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 1.0F, 1.4F);
		if (tries >= ARISE_TRIES) {
			// it slips away for good
			corpse.addTag(DarktideSouls.TAKEN_TAG);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.shadow_escapes").withStyle(ChatFormatting.GRAY));
		} else {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.shadow_resists", ARISE_TRIES - tries)
				.withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
		}
		return false;
	}

	/** Whether the shadow in {@code corpse} has had time to leave it. */
	static boolean lingered(Entity corpse) {
		return corpse.tickCount >= LINGER_TICKS;
	}

	// ---- the guard bond -----------------------------------------------------------------------------------------------

	/** Whether sneak + Z at {@code target} sets a guard on it rather than sending the army at it. */
	static boolean friend(ServerPlayer player, LivingEntity target) {
		if (target instanceof Player) {
			return target != player;
		}
		if (target instanceof AbstractVillager) {
			return true;
		}
		if (target instanceof TamableAnimal pet) {
			return pet.isOwnedBy(player);
		}
		return target instanceof AbstractHorse horse && horse.isTamed() && horse.getOwnerReference() != null
			&& player.getUUID().equals(horse.getOwnerReference().getUUID());
	}

	/** Sinks {@code player}'s newest risen shadow into {@code ward}'s shadow. False if none is up to send. */
	static boolean bond(ServerPlayer player, LivingEntity ward) {
		List<Mob> risen = DarktideTide.risenMobs(player);
		risen.removeIf(mob -> WARD.containsKey(mob.getUUID()) || mob.hasPassenger(player));
		if (risen.isEmpty()) {
			return false;
		}
		Mob guard = risen.getLast();
		// it runs to them through the dark
		MagicFx.stroke((ServerLevel) player.level(), guard.position().add(0.0, 0.1, 0.0), ward.position().add(0.0, 0.1, 0.0), null,
			DarktideLooks.BLADE_STROKE, DarktideLooks.INK, 12);
		submerge(guard, player, ward);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.order_bond", guard.getDisplayName(), ward.getDisplayName())
			.withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
		return true;
	}

	/** {@code mob} (out of the risen list already) sinks into {@code ward}'s shadow, kept there for {@code owner}. */
	static void submerge(Mob mob, ServerPlayer owner, LivingEntity ward) {
		DarktideShadow shadow = DarktideTide.lift(mob);
		WARD.remove(mob.getUUID());
		WARD_FOUGHT.remove(mob.getUUID());
		DarktidePower.live(owner).risen.remove(Integer.valueOf(mob.getId()));
		if (mob.level() instanceof ServerLevel level) {
			level.sendParticles(MagicFx.miasma(DarktideLooks.INK, 1.6F), mob.getX(), mob.getY() + 0.3, mob.getZ(), 12, 0.3, 0.2, 0.3, 0.03);
			DarktideLooks.pool(level, ward.position(), DarktideLooks.BODY_POOL * 0.6F, 20);
			level.playSound(null, ward.getX(), ward.getY(), ward.getZ(), SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 0.5F, 0.7F);
		}
		mob.discard();
		if (shadow != null) {
			BONDS.add(new Bond(owner.getUUID(), ward.getUUID(), shadow.write()));
		}
	}

	/** {@code mob} is gone from the risen: it guards no one. */
	static void forget(Mob mob) {
		WARD.remove(mob.getUUID());
		WARD_FOUGHT.remove(mob.getUUID());
	}

	/** The keys of {@code player}'s shadows sunk into someone's shadow. */
	static List<String> bondKeys(ServerPlayer player) {
		List<String> out = new ArrayList<>();
		for (Bond bond : BONDS) {
			if (bond.owner.equals(player.getUUID())) {
				out.add(DarktideShadow.read(bond.shadow).key);
			}
		}
		return out;
	}

	static int bondCount(ServerPlayer player) {
		int n = 0;
		for (Bond bond : BONDS) {
			if (bond.owner.equals(player.getUUID())) {
				n++;
			}
		}
		return n;
	}

	/** A ward died: the shadows set to guard them go back to their masters. */
	private static void wardDied(LivingEntity ward, MinecraftServer server) {
		for (Iterator<Bond> it = BONDS.iterator(); it.hasNext(); ) {
			Bond bond = it.next();
			if (!bond.ward.equals(ward.getUUID())) {
				continue;
			}
			it.remove();
			ServerPlayer owner = server.getPlayerList().getPlayer(bond.owner);
			if (owner != null) {
				List<String> shadows = DarktideState.mutable(DarktideState.save(owner).shadows());
				shadows.add(bond.shadow);
				owner.setAttached(DarktideState.SAVE, DarktideState.save(owner).withShadows(shadows));
			}
		}
	}

	/** Every bond of {@code player}'s lifts: the shadows come back to them (dawn, leaving, death). */
	static void releaseBonds(ServerPlayer player) {
		for (Iterator<Bond> it = BONDS.iterator(); it.hasNext(); ) {
			Bond bond = it.next();
			if (bond.owner.equals(player.getUUID())) {
				it.remove();
				// a shadow coming back always has its place (it was counted when it was taken)
				List<String> shadows = DarktideState.mutable(DarktideState.save(player).shadows());
				shadows.add(bond.shadow);
				player.setAttached(DarktideState.SAVE, DarktideState.save(player).withShadows(shadows));
			}
		}
	}

	/** The ward of the surfaced guard {@code mob} (alive, here), or null: a guard whose ward is gone follows its master again. */
	static @Nullable LivingEntity wardOf(Mob mob) {
		UUID id = WARD.get(mob.getUUID());
		if (id == null) {
			return null;
		}
		if (mob.level() instanceof ServerLevel level && level.getEntity(id) instanceof LivingEntity ward && ward.isAlive()) {
			return ward;
		}
		WARD.remove(mob.getUUID());
		WARD_FOUGHT.remove(mob.getUUID());
		return null;
	}

	/** Each tick for a surfaced guard: it fights for its ward and stays by them. True once it's been calm long enough to sink back. */
	static boolean tickWarded(Mob mob, ServerPlayer owner, LivingEntity ward) {
		long now = mob.level().getGameTime();
		LivingEntity foe = mob.getTarget();
		if (foe == null || !foe.isAlive() || foe.distanceTo(ward) > WARD_REACH) {
			LivingEntity last = ward.getLastHurtByMob();
			foe = last != null && last.isAlive() && last != owner && !DarktideTide.risenOf(last, owner) && last.distanceTo(ward) <= WARD_REACH
				&& ward.tickCount - ward.getLastHurtByMobTimestamp() < WARD_CALM ? last : null;
		}
		if (mob.getTarget() != foe) {
			mob.setTarget(foe);
		}
		if (foe != null) {
			WARD_FOUGHT.put(mob.getUUID(), now);
			return false;
		}
		double d = mob.distanceTo(ward);
		if (d > WARD_TELEPORT) {
			mob.snapTo(ward.getX(), ward.getY(), ward.getZ());
			mob.getNavigation().stop();
		} else if (d > WARD_FOLLOW && mob.tickCount % 10 == 0) {
			mob.getNavigation().moveTo(ward, DarktideTide.RISEN_SPEED);
		}
		return now - WARD_FOUGHT.getOrDefault(mob.getUUID(), now) >= WARD_CALM;
	}

	/** Someone hurt: a shadow bonded to them surfaces and goes for whoever did it. */
	private static void wardHurt(LivingEntity ward, DamageSource source) {
		if (BONDS.isEmpty() || !(ward.level() instanceof ServerLevel level) || !(source.getEntity() instanceof LivingEntity attacker)
			|| !ward.isAlive()) {
			return;
		}
		for (Iterator<Bond> it = BONDS.iterator(); it.hasNext(); ) {
			Bond bond = it.next();
			if (!bond.ward.equals(ward.getUUID()) || attacker.getUUID().equals(bond.owner)) {
				continue;
			}
			ServerPlayer owner = level.getServer().getPlayerList().getPlayer(bond.owner);
			if (owner == null || owner.level() != level || !DarktidePower.corrupted(owner) || DarktideTide.risenOf(attacker, owner)) {
				continue;
			}
			Mob guard = DarktideTide.raiseAt(owner, bond.shadow, ward.blockPosition());
			if (guard == null) {
				continue;
			}
			it.remove();
			WARD.put(guard.getUUID(), ward.getUUID());
			WARD_FOUGHT.put(guard.getUUID(), level.getGameTime());
			guard.setTarget(attacker);
			DarktideLooks.pool(level, ward.position(), DarktideLooks.BODY_POOL, 24);
			return;
		}
	}

	// ---- ticking ------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (!SPOILS.isEmpty()) {
			for (Iterator<Spoils> it = SPOILS.iterator(); it.hasNext(); ) {
				Spoils spoils = it.next();
				if (spoils.level.getGameTime() < spoils.until) {
					continue;
				}
				it.remove();
				ServerPlayer owner = server.getPlayerList().getPlayer(spoils.owner);
				if (owner != null && owner.level() == spoils.level) {
					gather(spoils, owner);
				}
			}
		}
		if (!BONDS.isEmpty()) {
			// a bond lifts at dawn (the corruption lifts) or when its master is gone from the world
			for (Iterator<Bond> it = BONDS.iterator(); it.hasNext(); ) {
				Bond bond = it.next();
				ServerPlayer owner = server.getPlayerList().getPlayer(bond.owner);
				if (owner == null) {
					it.remove();
				} else if (!DarktidePower.has(owner) || !DarktidePower.corrupted(owner)) {
					it.remove();
					List<String> shadows = DarktideState.mutable(DarktideState.save(owner).shadows());
					shadows.add(bond.shadow);
					owner.setAttached(DarktideState.SAVE, DarktideState.save(owner).withShadows(shadows));
				}
			}
		}
		if (server.getTickCount() % WISP_EVERY == 0) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (DarktidePower.has(player) && DarktidePower.corrupted(player)) {
					wisps(player);
				}
			}
		}
	}

	/** The shadows still in the bodies near {@code player}, shown to them alone. */
	private static void wisps(ServerPlayer player) {
		ServerLevel level = (ServerLevel) player.level();
		for (Entity corpse : level.getEntities((Entity) null, player.getBoundingBox().inflate(WISP_REACH),
				e -> !DarktideSouls.taken(e) && !lingered(e) && KitchenCompat.freeCorpseOf(e) != null)) {
			Vec3 at = corpse.getBoundingBox().getCenter().add(0.0, 0.3, 0.0);
			level.sendParticles(player, MagicFx.miasma(DarktideLooks.INK, 1.3F), true, false, at.x, at.y, at.z, 3, 0.15, 0.25, 0.15, 0.01);
			level.sendParticles(player, ParticleTypes.SOUL, true, false, at.x, at.y + 0.2, at.z, 1, 0.1, 0.2, 0.1, 0.01);
		}
	}
}
