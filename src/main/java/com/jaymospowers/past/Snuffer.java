package com.jaymospowers.past;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterPatrol;
import com.jaymospowers.power.zfighter.farwatch.FarwatchRecovers;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * A snuffer: a long brass one, for candles, and what the Farwatch put things out with (Andy's picks, 2026-12-29).
 * <ul>
 * <li>The one they give you ({@link #ITEM}, at your third standing) puts out something small with a blow, and anybody else once they're nearly
 * beaten: they go to the {@link Guttering}, players too.</li>
 * <li>One taken off a Snuffer ({@link #TAKEN}) removes something small outright, and does nothing else.</li>
 * </ul>
 * The Snuffers themselves come with one of the Farwatch when somebody won't give back what they carried out of a day ({@link FarwatchRecovers}).
 * Whoever they beat isn't dead: they're put out.
 */
public final class Snuffer extends Item {
	// ---- tuning ----
	/** Our marks that say only what's happened to a body, not whose story it's in. */
	private static final List<String> HURTS = List.of("jaymospowers_guttering", "jaymospowers_crippled", "jaymospowers_singed", "jaymospowers_bandaged", "jaymospowers_treated", "jaymospowers_freerun",
		"jaymospowers_fire_lit", "jaymospowers_knocked_out", "jaymospowers_brewing", "jaymospowers_rust_rolled", "jaymospowers_alchemy_spent", "jaymospowers_fortitude_spent");
	/** What counts as small (most health, widest), how little health is nearly beaten, what's too much for it ever, and the rests (ticks). */
	private static final float SMALL = 20.0F, WIDE = 1.0F, BEATEN = 1.0F / 3.0F, MOST = 220.0F;
	private static final int RESTS = 40, RESTS_LONG = 200;
	private static final double DAMAGE = 5.0, SPEED = -2.6;
	/** The Snuffers: how many come, how tough, how hard they hit, how long they keep at it, and the chance one lets go of theirs. */
	private static final int COME = 2, KEEP = 6000, LINES = 3, COLOR = 0xFFD8C27A;
	private static final double HEALTH = 60.0, FROM = 7.0, LOST = 110.0;
	private static final float BLOW = 6.0F, DROPS = 0.5F;
	private static final String TAG = "jaymospowers_snuffer";

	public static Item ITEM, TAKEN;

	private record Comes(PathfinderMob mob, UUID player, int until) {
	}

	private static final List<Comes> HERE = new ArrayList<>();
	private static boolean making;

	private Snuffer(Properties properties) {
		super(properties);
	}

	static void init() {
		ITEM = item("snuffer", 1);
		TAKEN = item("taken_snuffer", 2);
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> {
			output.accept(ITEM);
			output.accept(TAKEN);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> HERE.clear());
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (!making && entity.entityTags().contains(TAG) && HERE.stream().noneMatch(one -> one.mob() == entity)) {
				level.getServer().execute(entity::discard);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((dead, source) -> {
			if (dead.entityTags().contains(TAG) && dead.level() instanceof ServerLevel level && source.getEntity() instanceof Player && dead.getRandom().nextFloat() < DROPS) {
				dead.spawnAtLocation(level, new ItemStack(TAKEN));
			}
		});
	}

	private static Item item(String id, int lines) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id(id));
		List<Component> lore = new ArrayList<>();
		for (int i = 0; i < lines; i++) {
			lore.add(Component.translatable("item.jaymospowers." + id + ".desc." + i).withStyle(style -> style.withItalic(false).withColor(ChatFormatting.GRAY)));
		}
		return Registry.register(BuiltInRegistries.ITEM, key, new Snuffer(new Item.Properties().setId(key).stacksTo(1).rarity(Rarity.RARE).fireResistant()
			.component(DataComponents.LORE, new ItemLore(lore))
			.attributes(ItemAttributeModifiers.builder()
				.add(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_ID, DAMAGE, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.add(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_ID, SPEED, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND).build())));
	}

	static boolean carried(ServerPlayer player) {
		return player.getInventory().contains(stack -> stack.is(ITEM));
	}

	/** {@code player} is given theirs, if they've none on them. */
	public static void give(ServerPlayer player) {
		if (!carried(player)) {
			player.getInventory().placeItemBackInInventory(new ItemStack(ITEM), net.minecraft.util.Prediction.SERVER_ONLY);
		}
	}

	/** Whether {@code player} has stood long enough with them for one, and hasn't theirs. */
	public static boolean wants(ServerPlayer player) {
		return Cases.rank(player) >= 2 && !carried(player);
	}

	// ---------------------------------------------------------------- a blow

	static boolean small(LivingEntity target) {
		return !(target instanceof Player) && target.getMaxHealth() <= SMALL && target.getBbWidth() <= WIDE;
	}

	/** Whether {@code target} is nobody a snuffer should touch: somebody's own, townspeople who aren't after {@code by}, or one of those our stories need (marked, and made to
	 * stay). */
	static boolean spared(LivingEntity target, LivingEntity by) {
		return target instanceof AbstractVillager && !Cases.about(target) && !(target instanceof Mob foe && foe.getTarget() == by) || target instanceof OwnableEntity owned && owned.getOwnerReference() != null || target.getMaxHealth() > MOST
			|| target.isPermanentlyInvulnerable() || target.hasCustomName() && !(target instanceof Player) && !Cases.about(target)
			|| !Cases.about(target) && (!(target instanceof Mob mob) || mob.isPersistenceRequired()) && target.entityTags().stream().anyMatch(tag -> tag.startsWith("jaymospowers_") && HURTS.stream().noneMatch(tag::startsWith));
	}

	@Override
	public void hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
		super.hurtEnemy(stack, target, attacker);
		if (!(target.level() instanceof ServerLevel level) || !target.isAlive() || attacker instanceof Player player && player.getCooldowns().isOnCooldown(stack)) {
			return;
		}
		boolean small = small(target), taken = stack.is(TAKEN);
		if (spared(target, attacker) || !small && (taken || target.getHealth() > target.getMaxHealth() * BEATEN)) {
			return;
		}
		if (target instanceof ServerPlayer other) {
			if (attacker instanceof ServerPlayer by && by.canHarmPlayer(other) && Guttering.sends(other)) {
				by.getCooldowns().addCooldown(stack, RESTS_LONG);
			}
			return;
		}
		if (!(target instanceof Mob mob)) {
			return;
		}
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.CANDLE_EXTINGUISH, SoundSource.PLAYERS, 1.6F, small ? 1.0F : 0.6F);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, target.getX(), target.getY(0.5), target.getZ(), small ? 10 : 26, target.getBbWidth() * 0.3, target.getBbHeight() * 0.3, target.getBbWidth() * 0.3, 0.01);
		level.sendParticles(ParticleTypes.SMALL_FLAME, target.getX(), target.getY(0.9), target.getZ(), 4, 0.1, 0.1, 0.1, 0.01);
		if (taken) {
			mob.discard();
		} else {
			boolean about = attacker instanceof ServerPlayer && Cases.about(mob);
			Guttering.sends(level, mob);
			if (about) {
				Cases.gone((ServerPlayer) attacker, mob);
			}
		}
		if (attacker instanceof Player player) {
			player.getCooldowns().addCooldown(stack, small ? RESTS : RESTS_LONG);
		}
	}

	// ---------------------------------------------------------------- the Snuffers

	/** Two of them come to stand by {@code with}, who's fighting {@code player}. */
	public static void come(ServerPlayer player, PathfinderMob with) {
		ServerLevel level = player.level();
		RandomSource random = player.getRandom();
		for (int i = 0; i < COME; i++) {
			double a = random.nextDouble() * Math.PI * 2.0;
			int x = (int) Math.floor(with.getX() + Math.cos(a) * FROM), z = (int) Math.floor(with.getZ() + Math.sin(a) * FROM), y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			Vec3 at = Math.abs(y - with.getY()) > 8.0 ? with.position() : new Vec3(x + 0.5, y, z + 0.5);
			PathfinderMob mob = somebody(level, at, random);
			if (mob == null) {
				return;
			}
			HERE.add(new Comes(mob, player.getUUID(), level.getServer().getTickCount() + KEEP));
			level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y + 1.0, at.z, 24, 0.3, 0.8, 0.3, 0.01);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.CANDLE_EXTINGUISH, SoundSource.HOSTILE, 1.6F, 0.6F);
			if (i == 0) {
				ZFighterKingdoms.say(mob, Component.translatable("talk.jaymospowers.snuffer.comes." + random.nextInt(LINES)), COLOR, 48.0);
			}
		}
	}

	private static @org.jspecify.annotations.Nullable PathfinderMob somebody(ServerLevel level, Vec3 at, RandomSource random) {
		making = true;
		try {
			if (!(KingdomsCompat.call("WrothFolk", "defender", new Class<?>[] {ServerLevel.class, Vec3.class, float.class, boolean.class, String.class, String.class, CompoundTag.class}, null,
				level, at, random.nextFloat() * 360.0F, random.nextBoolean(), "", "", new CompoundTag()) instanceof PathfinderMob mob)) {
				return null;
			}
			mob.addTag(TAG);
			var most = mob.getAttribute(Attributes.MAX_HEALTH);
			if (most != null) {
				most.setBaseValue(HEALTH);
				mob.setHealth(mob.getMaxHealth());
			}
			mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(ITEM));
			for (Item piece : new Item[] {Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS}) {
				ItemStack worn = new ItemStack(piece);
				worn.set(DataComponents.DYED_COLOR, new DyedItemColor(DyeColor.BLACK.getTextureDiffuseColor() & 0xFFFFFF));
				mob.setItemSlot(mob.getEquipmentSlotForItem(worn), worn);
			}
			for (EquipmentSlot slot : EquipmentSlot.values()) {
				mob.setDropChance(slot, 0.0F);
			}
			return mob;
		} finally {
			making = false;
		}
	}

	/** Whether {@code by} puts out whoever they beat. What {@code player} had kept is taken back with them. */
	static boolean puts(@org.jspecify.annotations.Nullable Entity by, ServerPlayer player) {
		if (by == null || !by.entityTags().contains(TAG)) {
			return false;
		}
		FarwatchRecovers.putOut(player);
		return true;
	}

	static void tick(MinecraftServer server) {
		if (HERE.isEmpty() || server.getTickCount() % 5 != 0) {
			return;
		}
		HERE.removeIf(one -> {
			ServerPlayer player = server.getPlayerList().getPlayer(one.player());
			PathfinderMob mob = one.mob();
			if (mob.isRemoved() || !mob.isAlive()) {
				return true;
			}
			// (once it's been given back, or the one they came with is beaten or gone, they go)
			if (player == null || !player.isAlive() || player.level() != mob.level() || mob.distanceTo(player) > LOST || server.getTickCount() > one.until() || !player.hasAttached(PastLuggage.TAKEN)) {
				((ServerLevel) mob.level()).sendParticles(ParticleTypes.LARGE_SMOKE, mob.getX(), mob.getY() + 1.0, mob.getZ(), 24, 0.3, 0.8, 0.3, 0.01);
				mob.discard();
				return true;
			}
			ZFighterPatrol.brawl((ServerLevel) mob.level(), mob, player, BLOW, 2);
			return false;
		});
	}
}
