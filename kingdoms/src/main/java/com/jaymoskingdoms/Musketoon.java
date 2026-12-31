package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.Deafened;
import com.jaymoskingdoms.fight.tactics.MobAmmo;
import com.jaymoskingdoms.fight.tactics.MobCombat;
import com.jaymoskingdoms.fight.tactics.Sidearms;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Andy: "call the other a musketoon and give it to the caravan guards, it should fire the cannonballs. long reload time,
 * high damage." A short, fat hand gun (drawn as the Firecannon of cleannrooster's Frontier Armaments, MIT) that throws a
 * {@link Cannonball}.
 * <ul>
 * <li><b>In a player's hands</b>: hold use to load it ({@link #RELOAD} ticks, then let go); it takes one ball
 * ({@link #SHOT}) out of the pack, and nothing loads without one. Use it again to fire. The ball hits for
 * {@link #DAMAGE}, bursts like a wall gun's and leaves a pit ({@link #PIT}).</li>
 * <li><b>The caravans' guards</b> ({@link #arm}): every guard a realm or village hires for its carts and its roaming
 * merchants carries one, with a few balls ({@link MobAmmo.Kind#BALLS}). He fires at a foe in sight from
 * {@link #NEAREST} to {@link #FURTHEST} blocks, then is {@link #GUARD_RELOAD} ticks loading, fighting with the butt
 * meanwhile. His shot spares his own side ({@link Javelins#harms}) and his own realm's ground, as a wall gun's does.</li>
 * </ul>
 * With TaCZ in (Andy, 2026-12-09: "everyone uses it"), the gun is Jaymo's Powers' TaCZ musketoon ({@link #TACZ}) in
 * everyone's hands: a guard is handed that one, and a player's loads with R from the cannonballs in the pack (7 s) and
 * fires with the click; its shot is still this ball, thrown here as TaCZ fires it ({@link #taczFired}), with the kick
 * and the shove. Kingdoms' own item is only for a pack without TaCZ (Jaymo's Powers swaps any that turns up).
 */
public final class Musketoon {
	/** A player holds use this long (ticks) to load it. */
	static final int RELOAD = 100;
	/** After a shot (or a load) it can't be used for this long (ticks). */
	static final int SETTLE = 10;
	/** Its ball's blow on a direct hit (a wall gun's is {@link Cannonball#DAMAGE}). */
	static final float DAMAGE = 18.0F;
	/** How far the shot throws its shooter's aim up (degrees), and shoves him back (blocks per tick). */
	static final float KICK = 6.0F;
	static final double RECOIL = 0.35;
	/** How many shots one lasts. */
	static final int DURABILITY = 200;
	/** A guard fires from this far to this far (blocks). */
	static final double NEAREST = 5.0, FURTHEST = 28.0;
	/** A guard is this long loading (ticks), plus up to {@link #JITTER} more. */
	static final int GUARD_RELOAD = 240, JITTER = 80;
	/** A dead guard's chance to drop his (over 1: always, and undamaged). */
	static final float DROP = 2.0F;
	/** How often (ticks) each armed guard is looked at. */
	static final int CHECK = 5;
	/** The pit a hand gun's ball leaves: smaller than a field gun's. */
	static final com.jaymoskingdoms.sailing.Bombardment.Crater PIT = new com.jaymoskingdoms.sailing.Bombardment.Crater(1.6, 1, 1,
		5.0F, com.jaymoskingdoms.sailing.Bombardment.Strip.STRUCTURES, 8, false);

	/** What it's loaded with (WeaponMod's cannonball). */
	public static final TagKey<Item> SHOT = TagKey.create(Registries.ITEM, JaymosKingdoms.id("musketoon_shot"));

	public static Item ITEM;
	/** Jaymo's Powers' TaCZ musketoon's gun name. */
	static final String TACZ = "musketoon";

	/** The guards carrying one, and when each may fire next (game time). */
	private static final Map<PathfinderMob, Long> GUNNERS = new WeakHashMap<>();

	private Musketoon() {
	}

	static void register() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("musketoon"));
		ITEM = Registry.register(BuiltInRegistries.ITEM, key, new Gun(new Item.Properties().setId(key).durability(DURABILITY)));
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof PathfinderMob mob && mob instanceof Worker && is(mob.getMainHandItem())) {
				GUNNERS.putIfAbsent(mob, 0L);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Musketoon::tick);
		hookTacz();
	}

	/** A musketoon: Kingdoms' own, or the TaCZ one. */
	public static boolean is(ItemStack stack) {
		return ITEM != null && stack.is(ITEM) || TaczGuns.is(stack, TACZ);
	}

	/** One to hand a guard: the TaCZ musketoon with TaCZ in, else Kingdoms' own. */
	static ItemStack stack() {
		ItemStack gun = TaczGuns.gun(TACZ);
		return gun.isEmpty() ? new ItemStack(ITEM) : gun;
	}

	/** TaCZ's gun fire, heard by reflection (nothing of TaCZ is compiled against): a player's TaCZ musketoon going off. */
	private static void hookTacz() {
		if (!TaczGuns.LOADED) {
			return;
		}
		try {
			Class<?> event = Class.forName("com.tacz.guns.api.event.common.GunFireEvent");
			Class<?> callback = Class.forName("com.tacz.guns.api.event.common.GunFireEvent$Callback");
			java.lang.reflect.Method shooter = event.getMethod("getShooter"), stack = event.getMethod("getGunItemStack"),
				side = event.getMethod("getLogicalSide");
			Object listener = java.lang.reflect.Proxy.newProxyInstance(Musketoon.class.getClassLoader(), new Class<?>[] {callback}, (proxy, method, args) -> {
				if (method.getDeclaringClass() == Object.class) {
					return switch (method.getName()) {
						case "hashCode" -> System.identityHashCode(proxy);
						case "equals" -> proxy == args[0];
						default -> "Musketoon";
					};
				}
				try {
					Object fired = args[0];
					if ("SERVER".equals(String.valueOf(side.invoke(fired))) && shooter.invoke(fired) instanceof Player who
						&& who.level() instanceof ServerLevel level && stack.invoke(fired) instanceof ItemStack held && TaczGuns.is(held, TACZ)) {
						taczFired(level, who, held);
					}
				} catch (ReflectiveOperationException | RuntimeException e) {
					// never get in the way of the shot itself
				}
				return null;
			});
			@SuppressWarnings("unchecked")
			net.fabricmc.fabric.api.event.Event<Object> hook = (net.fabricmc.fabric.api.event.Event<Object>)event.getField("CALLBACK").get(null);
			hook.register(listener);
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't hook TaCZ's gun fire for the musketoon's ball: {}", e.toString());
		}
	}

	/**
	 * A player's TaCZ musketoon went off (TaCZ's own shot is a harmless puff; its sound, flash and Jaymo's Powers' blast are
	 * already TaCZ's): the ball, the deafening, the kick up and the shove back.
	 */
	static void taczFired(ServerLevel level, Player player, ItemStack gun) {
		Vec3 dir = player.getLookAngle();
		Vec3 muzzle = player.getEyePosition().add(dir.scale(1.0)).add(0.0, -0.15, 0.0);
		Cannonball.shot(level, player, muzzle, dir, DAMAGE, PIT);
		Deafened.blast(level, muzzle, Deafened.MUZZLE);
		kick(player);
		player.awardStat(Stats.ITEM_USED.get(gun.getItem()));
	}

	/** The shot throws {@code player}'s aim up and shoves him back. */
	private static void kick(Player player) {
		player.setXRot(player.getXRot() - KICK);
		Vec3 back = player.getLookAngle().scale(-RECOIL);
		player.push(back.x, 0.05, back.z);
		player.syncVelocity = true;
	}

	static boolean loaded(ItemStack stack) {
		return !stack.getOrDefault(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY).isEmpty();
	}

	/** Out of {@code shooter}'s hands: the ball, the kick, the noise, and (with Jaymo's Powers) the blast at its muzzle. */
	private static void fire(ServerLevel level, LivingEntity shooter, ItemStack gun, Vec3 dir) {
		// a tuning key's jam (Jaymo's Powers): a click, nothing fired
		if (GunJams.jammed(shooter)) {
			GunJams.misfire(level, shooter);
			return;
		}
		Vec3 muzzle = shooter.getEyePosition().add(dir.scale(1.0)).add(0.0, -0.15, 0.0);
		Cannonball.shot(level, shooter, muzzle, dir, DAMAGE, PIT);
		if (!PowersCompat.gunFired(shooter, gun)) {
			level.sendParticles(ParticleTypes.LARGE_SMOKE, muzzle.x, muzzle.y, muzzle.z, 12, 0.15, 0.15, 0.15, 0.03);
			level.sendParticles(ParticleTypes.FLAME, muzzle.x, muzzle.y, muzzle.z, 5, 0.08, 0.08, 0.08, 0.02);
		}
		level.playSound(null, shooter.getX(), shooter.getY(), shooter.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS,
			1.4F, 1.1F + level.getRandom().nextFloat() * 0.2F);
		Deafened.blast(level, muzzle, Deafened.MUZZLE);
	}

	// ---- the caravans' guards ----------------------------------------------------------------------------------------------

	/** A caravan's guard takes up a musketoon (his blade put away) and his few balls. */
	static void arm(ServerLevel level, PathfinderMob guard) {
		guard.setItemSlot(EquipmentSlot.MAINHAND, stack());
		guard.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
		// (a guard who's killed leaves his gun where he falls, whole: the only way to come by one)
		guard.setDropChance(EquipmentSlot.MAINHAND, DROP);
		MobAmmo.left(guard, MobAmmo.Kind.BALLS);
		GUNNERS.put(guard, level.getGameTime() + level.getRandom().nextInt(JITTER));
	}

	/** Whether {@code mob} carries one. */
	public static boolean holds(LivingEntity mob) {
		// (or slung at the belt while the sidearm is out: Sidearms)
		return is(mob.getMainHandItem()) || is(Sidearms.belt(mob));
	}

	private static void tick(MinecraftServer server) {
		if (GUNNERS.isEmpty() || server.getTickCount() % CHECK != 0) {
			return;
		}
		for (Iterator<Map.Entry<PathfinderMob, Long>> it = GUNNERS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<PathfinderMob, Long> e = it.next();
			PathfinderMob guard = e.getKey();
			if (guard.isRemoved() || !guard.isAlive() || !holds(guard)) {
				it.remove();
				continue;
			}
			if (!(guard.level() instanceof ServerLevel level) || Downed.isDowned(guard) || Sidearms.drawn(guard)) {
				continue;
			}
			long now = level.getGameTime();
			LivingEntity foe = Rulers.target(guard);
			if (now < e.getValue() || foe == null || !foe.isAlive()) {
				continue;
			}
			double d = guard.distanceTo(foe);
			if (d < NEAREST || d > FURTHEST || !guard.hasLineOfSight(foe) || !MobCombat.aimed(level, guard, foe)
				|| !MobAmmo.spend(guard, MobAmmo.Kind.BALLS)) {
				continue;
			}
			e.setValue(now + FrontierPerks.reload(guard, GUARD_RELOAD) + level.getRandom().nextInt(JITTER));
			aimAndFire(level, guard, foe);
		}
	}

	private static void aimAndFire(ServerLevel level, PathfinderMob guard, LivingEntity foe) {
		guard.getLookControl().setLookAt(foe, 30.0F, 30.0F);
		// (the ball drops as it flies: aimed a little over him, more the further he is)
		Vec3 from = guard.getEyePosition();
		Vec3 to = new Vec3(foe.getX(), foe.getY(0.5), foe.getZ());
		double flat = Math.sqrt((to.x - from.x) * (to.x - from.x) + (to.z - from.z) * (to.z - from.z));
		double time = flat / Cannonball.SPEED;
		Vec3 dir = to.add(0.0, 0.5 * Cannonball.GRAVITY * time * time, 0.0).subtract(from).normalize();
		fire(level, guard, guard.getMainHandItem(), dir);
	}

	/** ({@link DownedGuns}) One shot from the floor, a ball spent. Ticks to reload. */
	static int shoot(ServerLevel level, PathfinderMob guard, LivingEntity foe) {
		if (MobAmmo.spend(guard, MobAmmo.Kind.BALLS)) {
			aimAndFire(level, guard, foe);
		}
		return FrontierPerks.reload(guard, GUARD_RELOAD) + level.getRandom().nextInt(JITTER);
	}

	// ---- the gun -----------------------------------------------------------------------------------------------------------

	/** The item: loaded by holding use (let go early and it isn't), fired as the click on it loaded is let go. */
	static final class Gun extends Item {
		Gun(Item.Properties properties) {
			super(properties);
		}

		/** The first ball in {@code player}'s pack (his other hand first), or empty. */
		private static ItemStack ball(Player player) {
			for (InteractionHand hand : InteractionHand.values()) {
				if (player.getItemInHand(hand).is(SHOT)) {
					return player.getItemInHand(hand);
				}
			}
			for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
				ItemStack stack = player.getInventory().getItem(i);
				if (stack.is(SHOT)) {
					return stack;
				}
			}
			return ItemStack.EMPTY;
		}

		private static ItemStack spare() {
			for (net.minecraft.core.Holder<Item> any : BuiltInRegistries.ITEM.getTagOrEmpty(SHOT)) {
				return new ItemStack(any);
			}
			return new ItemStack(net.minecraft.world.item.Items.IRON_NUGGET);
		}

		@Override
		public ItemUseAnimation getUseAnimation(ItemStack stack) {
			return loaded(stack) ? ItemUseAnimation.NONE : ItemUseAnimation.CROSSBOW;
		}

		@Override
		public int getUseDuration(ItemStack stack, LivingEntity user) {
			return 72000;
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			ItemStack gun = player.getItemInHand(hand);
			if (!loaded(gun)) {
				if (ball(player).isEmpty() && !player.hasInfiniteMaterials()) {
					return InteractionResult.FAIL;
				}
				player.startUsingItem(hand);
				return InteractionResult.CONSUME;
			}
			// loaded: held ready, and the shot goes as the click is let go (releaseUsing)
			player.startUsingItem(hand);
			return InteractionResult.CONSUME;
		}

		/** The shot, as the click on a loaded gun is let go (Andy: "it should release the shot as you release right click"). */
		private void shoot(Level level, Player player, ItemStack gun) {
			if (level instanceof ServerLevel server) {
				gun.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY);
				fire(server, player, gun, player.getLookAngle());
				kick(player);
				player.awardStat(Stats.ITEM_USED.get(this));
				gun.hurtAndBreak(1, player, player.getUsedItemHand());
			}
			player.getCooldowns().addCooldown(gun, SETTLE);
		}

		@Override
		public void onUseTick(Level level, LivingEntity user, ItemStack stack, int remaining) {
			if (loaded(stack)) {
				// (held ready to fire, not loading)
				return;
			}
			int held = this.getUseDuration(stack, user) - remaining;
			// (quicker in the Ranger's harness: FrontierPerks)
			int load = FrontierPerks.reload(user, RELOAD);
			if (level instanceof ServerLevel && (held == load / 3 || held == load * 2 / 3)) {
				// the ramrod going home
				level.playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.CROSSBOW_LOADING_MIDDLE.value(), SoundSource.PLAYERS, 0.7F, 0.6F);
			} else if (level instanceof ServerLevel && held == load) {
				level.playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.CROSSBOW_LOADING_END.value(), SoundSource.PLAYERS, 1.0F, 0.6F);
			}
		}

		@Override
		public boolean releaseUsing(ItemStack stack, Level level, LivingEntity user, int remaining) {
			if (user instanceof Player shooter && loaded(stack)) {
				shoot(level, shooter, stack);
				return true;
			}
			// unloaded: the reload hold, which a let-go before it's done throws away
			if (!(user instanceof Player player) || loaded(stack) || this.getUseDuration(stack, user) - remaining < FrontierPerks.reload(user, RELOAD)) {
				return false;
			}
			ItemStack ball = ball(player);
			if (ball.isEmpty() && !player.hasInfiniteMaterials()) {
				return false;
			}
			if (level instanceof ServerLevel) {
				// (in creative with none in the pack, a ball from nowhere)
				ItemStack one = ball.isEmpty() ? spare() : ball.copyWithCount(1);
				ball.consume(1, player);
				stack.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.ofNonEmpty(List.of(one)));
				player.getCooldowns().addCooldown(stack, SETTLE);
			}
			return true;
		}
	}
}
