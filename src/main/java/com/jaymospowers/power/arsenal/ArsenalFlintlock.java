package com.jaymospowers.power.arsenal;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Fate;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The Void Armory's flintlocks (ascended and corrupted): a pair of single-shot pistols out of the rift. Reach sometimes
 * brings the pair ({@link #PAIR_CHANCE}; always the first time). Pinned (Sneak + Reach holding one), they're the only
 * thing the rift gives you, a pair every Reach. Fire one (right-click, and it goes off as you let go), drop it spent, and a fresh loaded one is
 * already in your hand: no Reach, no wait.
 * <p>(0.10.43) With TaCZ installed the pair were TaCZ guns ({@code jaymospowers:void_flintlock}); (0.15.118) Andy
 * didn't like the TaCZ flintlocks, so it was always this item. Andy, 2026-12-18 ("make all the medieval weapons into
 * tacz, so that it is consistent"): with TaCZ in, they're our gunpack's void flintlock again ({@link #TACZ}, the belt
 * pistol drawn in the void's colours), the power's rules kept: out of the rift loaded, never reloaded (its reload is
 * refused, {@code TaczBulletAmmoMixin}), fired with TaCZ's trigger (its shot is this one, {@link #taczFired}, TaCZ's own
 * a harmless puff), dropped spent for a loaded one in the hand. In the Far stance it charges while it's held up at the
 * eye ({@link ArsenalFar}) and is never spent. This item stays for a pack without TaCZ.
 */
public final class ArsenalFlintlock {
	/** The shot: reach, damage (the void adds its share), how far it throws. */
	static final double RANGE = 48.0;
	static final float DAMAGE = 9.0F;
	static final double KNOCKBACK = 0.5;
	/** Chance a Reach in the Void Armory brings the pair (unpinned). */
	static final float PAIR_CHANCE = 0.35F;

	public static Item FLINTLOCK;
	/** The void flintlock's name in our TaCZ gunpack. */
	public static final String TACZ = "void_flintlock";
	/** {@code jaymospowers:spent}: this flintlock has been fired. */
	public static DataComponentType<Boolean> SPENT;
	/** The Void Armory has found its flintlocks (the first Reach there brings them). Saved. */
	static final AttachmentType<Boolean> FOUND = AttachmentRegistry.create(JaymosPowers.id("arsenal_flintlocks_found"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath());

	private ArsenalFlintlock() {
	}

	static void register() {
		SPENT = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("spent"),
			DataComponentType.<Boolean>builder().persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL).build());
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id("flintlock"));
		FLINTLOCK = Registry.register(BuiltInRegistries.ITEM, key, new Flintlock(new Item.Properties().setId(key).stacksTo(1)
			.rarity(Rarity.EPIC)
			.component(DataComponents.LORE, new ItemLore(List.of(
				Component.translatable("item.jaymospowers.flintlock.lore").withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.ITALIC))))));
	}

	/** In the Void Armory: ascended and corrupted. */
	static boolean armory(Player player) {
		return Fate.isAscended(player) && Fate.isCorrupted(player);
	}

	/**
	 * What a Reach in the Void Armory brings, if it's the flintlocks: the pair when they're pinned, the first time,
	 * or by chance. Null for the usual pull.
	 */
	static List<ItemStack> pairFor(ServerPlayer player, RandomSource random) {
		if (ArsenalLeaning.in(player, ArsenalLeaning.FAR) && !isFlintlock(player.getMainHandItem()) && !isFlintlock(player.getOffhandItem())) {
			// the Far stance: the pair every time (ArsenalFar)
			player.setAttached(FOUND, true);
			return new ArrayList<>(List.of(fresh(), fresh()));
		}
		if (!armory(player)) {
			return null;
		}
		boolean pinned = ArsenalArmory.pinned(player) == FLINTLOCK;
		boolean first = player.getAttached(FOUND) == null;
		if (!pinned && !first && (ArsenalArmory.pinned(player) != null || random.nextFloat() >= PAIR_CHANCE)) {
			return null;
		}
		player.setAttached(FOUND, true);
		List<ItemStack> pair = new ArrayList<>();
		pair.add(fresh());
		pair.add(fresh());
		return pair;
	}

	/** A loaded flintlock: our TaCZ void flintlock with its ball in, or (without TaCZ) this item. */
	static ItemStack fresh() {
		ItemStack tacz = com.jaymospowers.armory.TaczGuns.LOADED ? com.jaymospowers.armory.TaczGuns.flintlock(TACZ, 1) : ItemStack.EMPTY;
		return tacz.isEmpty() ? new ItemStack(FLINTLOCK) : tacz;
	}

	/** Whether {@code stack} is the Void Armory's flintlock, the TaCZ one or this item. */
	public static boolean isFlintlock(ItemStack stack) {
		return FLINTLOCK != null && stack.is(FLINTLOCK) || isTacz(stack);
	}

	/** Whether {@code stack} is the Void Armory's TaCZ flintlock. */
	public static boolean isTacz(ItemStack stack) {
		return TACZ.equals(com.jaymospowers.armory.TaczGuns.flintlockName(stack));
	}

	/** Whether the Void Armory's flintlock {@code stack} has been fired (the TaCZ one: its ball gone). */
	public static boolean spent(ItemStack stack) {
		return isTacz(stack) ? com.jaymospowers.armory.TaczGuns.ammo(stack) <= 0 : Boolean.TRUE.equals(stack.get(SPENT));
	}

	/** Marks the Void Armory's flintlock {@code stack} fired, or loaded again. */
	public static void setSpent(ItemStack stack, boolean spent) {
		if (isTacz(stack)) {
			int in = com.jaymospowers.armory.TaczGuns.ammo(stack);
			if (spent) {
				while (in-- > 0) {
					com.jaymospowers.armory.TaczGuns.spendRound(stack);
				}
			} else if (in <= 0) {
				com.jaymospowers.armory.TaczGuns.loadRounds(stack, 1);
			}
		} else if (spent) {
			stack.set(SPENT, true);
		} else {
			stack.remove(SPENT);
		}
	}

	/** The Far stance's TaCZ flintlocks fired this tick, loaded again next (TaCZ takes its ball out after the shot). */
	/** Per player: when the Far stance's fired flintlock is loaded again, and whether it's the off hand's (0 main, 1 off). */
	private static final java.util.Map<java.util.UUID, long[]> REFILL = new java.util.HashMap<>();

	/**
	 * {@code player} fired the TaCZ void flintlock in their main hand (TaCZ's GunFireEvent, on the server, from
	 * {@code armory/TaczFlintlocks}): the power's own shot, with what the Far stance's aim gathered.
	 */
	public static void taczFired(ServerPlayer player) {
		ServerLevel level = player.level();
		boolean far = ArsenalFar.far(player);
		float charge = far ? ArsenalFar.aimedCharge(player) : 0.0F;
		// (from the off hand when it's the second of a brace: armory/TwinGuns)
		Flintlock.fire(level, player, com.jaymospowers.armory.TwinGuns.shotHand(), charge);
		if (far) {
			// the Far stance channels the next ball in: never spent
			REFILL.put(player.getUUID(), new long[] {level.getGameTime() + 1, com.jaymospowers.armory.TwinGuns.shotHand() == InteractionHand.OFF_HAND ? 1 : 0});
		}
	}

	/** Each tick: the Far stance's fired TaCZ flintlocks loaded again. */
	static void tick(net.minecraft.server.MinecraftServer server) {
		if (REFILL.isEmpty()) {
			return;
		}
		var it = REFILL.entrySet().iterator();
		while (it.hasNext()) {
			var entry = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			if (player == null) {
				it.remove();
				continue;
			}
			if (player.level().getGameTime() < entry.getValue()[0]) {
				continue;
			}
			it.remove();
			ItemStack held = entry.getValue()[1] == 1 ? player.getOffhandItem() : player.getMainHandItem();
			if (isTacz(held) && spent(held)) {
				setSpent(held, false);
			}
		}
	}

	/**
	 * A summoned flintlock hit the ground: spent, it's swapped for a loaded one
	 * straight into its owner's hand (it dissolves either way). Returns true if it did.
	 */
	public static boolean reloadOnDrop(ServerLevel level, ItemStack stack, Summoned summoned, Vec3 at) {
		if (!isFlintlock(stack) || !spent(stack)) {
			return false;
		}
		ServerPlayer owner = level.getServer().getPlayerList().getPlayer(summoned.owner());
		if (owner == null || !armory(owner) || !owner.isAlive()) {
			return false;
		}
		ItemStack fresh = fresh();
		fresh.set(Summoned.TYPE, summoned);
		if (owner.getMainHandItem().isEmpty()) {
			owner.setItemInHand(InteractionHand.MAIN_HAND, fresh);
		} else if (owner.getOffhandItem().isEmpty()) {
			owner.setItemInHand(InteractionHand.OFF_HAND, fresh);
		} else if (!owner.getInventory().add(fresh)) {
			return false;
		}
		level.sendParticles(ParticleTypes.SMOKE, at.x, at.y + 0.2, at.z, 6, 0.1, 0.05, 0.1, 0.01);
		level.playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.CROSSBOW_LOADING_END.value(), SoundSource.PLAYERS, 1.0F, 1.3F);
		level.playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.4F, 1.8F);
		return true;
	}

	/**
	 * The player is dropping (Q) what's in their main hand: if it's a summoned flintlock and the off hand holds the
	 * other of the pair, that goes down with it, so the pair is dropped together (a spent one comes back loaded, see
	 * {@link #reloadOnDrop}).
	 */
	public static void dropPartner(ServerPlayer player) {
		ItemStack main = player.getMainHandItem();
		ItemStack off = player.getOffhandItem();
		if (!isFlintlock(main) || !isFlintlock(off) || !Summoned.is(main) || !Summoned.is(off)) {
			return;
		}
		player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
		player.drop(off, true, net.minecraft.util.Prediction.PREDICTED);
	}

	/** A single-shot pistol. */
	public static final class Flintlock extends Item {
		Flintlock(Properties properties) {
			super(properties);
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			ItemStack stack = player.getItemInHand(hand);
			if (Boolean.TRUE.equals(stack.get(SPENT)) && ArsenalFar.far(player)) {
				// the Far stance channels the next ball in
				stack.remove(SPENT);
			}
			if (Boolean.TRUE.equals(stack.get(SPENT))) {
				// spent: drop it for another
				level.playSound(player, player.getX(), player.getY(), player.getZ(), SoundEvents.DISPENSER_FAIL, SoundSource.PLAYERS, 0.6F, 1.6F);
				return InteractionResult.FAIL;
			}
			// held ready: the shot goes as the click is let go (Andy: "it should release the shot as you release right click")
			player.startUsingItem(hand);
			return InteractionResult.CONSUME;
		}

		@Override
		public int getUseDuration(ItemStack stack, net.minecraft.world.entity.LivingEntity user) {
			return 72000;
		}

		@Override
		public boolean releaseUsing(ItemStack stack, Level level, net.minecraft.world.entity.LivingEntity user, int remaining) {
			if (!(user instanceof Player player) || Boolean.TRUE.equals(stack.get(SPENT))) {
				return false;
			}
			if (level instanceof ServerLevel server) {
				InteractionHand hand = player.getUsedItemHand();
				// the Far stance: never spent, and the shot is as strong as the hold was long (ArsenalFar)
				float charge = ArsenalFar.far(player) ? ArsenalFar.charge(getUseDuration(stack, user) - remaining) : 0.0F;
				if (!ArsenalFar.far(player)) {
					stack.set(SPENT, true);
				}
				fire(server, player, hand, charge);
				player.swing(hand, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			}
			return true;
		}

		static void fire(ServerLevel level, Player player, InteractionHand hand, float charge) {
			Vec3 eye = player.getEyePosition();
			Vec3 dir = player.getLookAngle();
			HitResult block = level.clip(new ClipContext(eye, eye.add(dir.scale(RANGE)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
			double reach = block.getType() == HitResult.Type.MISS ? RANGE : block.getLocation().distanceTo(eye);
			LivingEntity hit = null;
			double best = reach;
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(eye, eye.add(dir.scale(reach))).inflate(1.0),
				e -> e != player && e.isAlive() && !e.isSpectator())) {
				var clip = e.getBoundingBox().inflate(0.2).clip(eye, eye.add(dir.scale(reach)));
				if (clip.isPresent() && clip.get().distanceTo(eye) < best) {
					best = clip.get().distanceTo(eye);
					hit = e;
				}
			}
			float damage = DAMAGE * (Fate.isCorrupted(player) ? ArsenalVoid.DAMAGE_MULTIPLIER : 1.0F) * ArsenalFar.damageFactor(charge);
			if (hit != null) {
				hit.hurtServer(level, level.damageSources().playerAttack(player), damage);
				// (0.20.41) the ball's blood, in and out the far side
				if (hit instanceof net.minecraft.world.entity.LivingEntity shot) {
					com.jaymospowers.core.BladeBlood.shot(shot, player, damage);
				}
				hit.push(dir.x * KNOCKBACK, 0.15, dir.z * KNOCKBACK);
				hit.syncVelocity = true;
				level.sendParticles(ParticleTypes.CRIT, hit.getX(), hit.getY() + hit.getBbHeight() * 0.6, hit.getZ(), 12, 0.2, 0.2, 0.2, 0.3);
			} else if (block.getType() != HitResult.Type.MISS) {
				Vec3 at = block.getLocation();
				level.sendParticles(ParticleTypes.SMOKE, at.x, at.y, at.z, 6, 0.05, 0.05, 0.05, 0.02);
			}
			if (charge > 0.0F) {
				ArsenalFar.landed(level, player, hit, eye.add(dir.scale(best)), charge);
			}
			// the trail and the muzzle's flash and smoke
			for (double d = 1.0; d < best; d += 1.5) {
				Vec3 at = eye.add(dir.scale(d));
				level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
			}
			// the flash, fire and smoke every flintlock makes (and the pistol's fire animation), with the void's own sparks
			com.jaymospowers.armory.GunBlast.fired(player, hand, com.jaymospowers.armory.GunBlast.Gun.FLINTLOCK);
			Vec3 muzzle = eye.add(dir.scale(0.9)).add(0.0, -0.2, 0.0);
			level.sendParticles(MagicFx.VOID, muzzle.x, muzzle.y, muzzle.z, 10, 0.1, 0.1, 0.1, 0.05);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.7F, 1.9F);
			if (player instanceof net.minecraft.server.level.ServerPlayer shooter) {
				com.jaymospowers.core.Shakes.send(shooter, 0.5F, muzzle);
			}
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CROSSBOW_SHOOT, SoundSource.PLAYERS, 1.0F, 0.6F);
		}
	}
}
