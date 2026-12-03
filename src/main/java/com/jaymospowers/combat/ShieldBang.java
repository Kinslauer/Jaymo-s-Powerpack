package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.gear.shield.ShieldMoves;
import com.jaymospowers.power.darktide.DarktideStatus;
import com.jaymospowers.power.web.WebSymbiote;
import com.jaymospowers.power.web.WebSymbioteBlob;
import com.jaymospowers.stamina.Feathers;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.ambient.AmbientCreature;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;

/**
 * (0.20.3) Andy: "while holding a shield and wielding a weapon, left click slams the shield generating noise and
 * attracting mobs (or repelling sensitive ones...)". With a shield raised in the off hand and a weapon in the main hand,
 * a left click (which does nothing while you block) bangs the weapon on the shield: a loud clang, the weapon arm swings,
 * a vibration for sculk and wardens. Hostile mobs that hear it and aren't already fighting come to see what made it
 * ({@link #DRAW_RANGE}); wild animals, bats and fish bolt away from it ({@link #STARTLE_RANGE}). Neutral mobs (wolves,
 * bees, bears, golems) and anything tamed, ridden or leashed don't care. One bang per click, {@link #COOLDOWN} apart.
 * <p>
 * Andy, later: "the shield bash sould be a single click, instead of the hold. the throw should be charged instead", and of
 * metal on metal: "it should also deter the symbiote if metal weapons and shields are clanged together".
 * <ul>
 * <li>A click shorter than {@link #THROW_MIN} ticks, with anyone in front within {@link #BASH_REACH}, is the bash: you step
 * in, and they're struck, shoved back, staggered, and a raised shield knocked aside. It costs {@link #BASH_FEATHERS}
 * feathers. Bare-handed or armed.</li>
 * <li>The same click with nobody in reach is the bang (the taunt), with a weapon in the main hand to bang with.</li>
 * <li>Held longer, a bar fills (full at {@link #THROW_FULL}), and letting go throws the shield, harder and to more foes the
 * fuller it was ({@link ShieldMoves#hurl}).</li>
 * <li>A metal weapon banged on a metal shield ({@link #metal}: iron, steel, gold, copper, netherite and the like by name,
 * or the {@link #CLANGING_METAL} tag, which holds the iron-rimmed vanilla shield) is a noise the symbiote can't bear:
 * every host within {@link #SYMBIOTE_RANGE} flinches as from a bell, and loose symbiotes run from it.</li>
 * </ul>
 * The bang and the bash throw sparks and splinters by what met ({@link ClashFx#clang}). The client spots the click and times the hold ({@code client/combat/ShieldBangClient}); the server checks the hands
 * again and times the charge itself.
 */
public final class ShieldBang {
	/** Hostiles this far (blocks) come to the noise; skittish mobs this far run from it. */
	public static final double DRAW_RANGE = 24.0, STARTLE_RANGE = 16.0;
	/** Ticks between bangs (and bashes). */
	public static final int COOLDOWN = 10;
	/** Walking pace of a drawn hostile, the sprint of a startled animal (navigation speed factors). */
	public static final double DRAW_SPEED = 1.0, FLEE_SPEED = 1.8;
	/** How far (blocks) a startled mob runs, and how far up or down it may look for the spot. */
	public static final int FLEE_DISTANCE = 14, FLEE_HEIGHT = 6;
	/** Metal on metal: symbiote hosts this close flinch, loose symbiotes this close run. */
	public static final double SYMBIOTE_RANGE = 12.0;
	/** A hold this long (ticks) charges the throw rather than bashing; it's full at the second. */
	public static final int THROW_MIN = 6, THROW_FULL = 30;
	/** The bash: reach (blocks), shove, lift and step in (blocks a tick), damage, a shield knocked aside (seconds), stagger and wait (ticks). */
	public static final double BASH_REACH = 2.8, BASH_SHOVE = 0.95, BASH_LIFT = 0.27, BASH_STEP = 0.4;
	public static final float BASH_DAMAGE = 3.0F, BASH_DISABLE = 2.0F;
	public static final int BASH_STUN = 18, BASH_COOLDOWN = 24;
	/** How wide the bash reaches round your front (degrees each side). */
	public static final double BASH_ANGLE = 50.0;
	public static final int BASH_FEATHERS = 2;
	/** Items that ring as metal whatever they're called. */
	public static final TagKey<Item> CLANGING_METAL = TagKey.create(Registries.ITEM, JaymosPowers.id("clanging_metal"));
	/** Words in an item's name that make it metal. */
	private static final java.util.Set<String> METALS = java.util.Set.of("iron", "steel", "gold", "golden", "copper",
		"netherite", "bronze", "silver", "tin", "brass", "chain", "chainmail", "metal", "cobalt", "mithril", "tungsten",
		"titanium", "platinum", "nickel", "electrum", "manyullyn", "rose", "orichalcum", "adamantite", "palladium");

	/** Client → server: a short click with the shield up (a bash, or the bang with nobody in reach). */
	public record Click() implements CustomPacketPayload {
		public static final Click INSTANCE = new Click();
		public static final Type<Click> TYPE = new Type<>(JaymosPowers.id("shield_click"));
		public static final StreamCodec<ByteBuf, Click> CODEC = StreamCodec.unit(INSTANCE);

		@Override
		public Type<Click> type() {
			return TYPE;
		}
	}

	/** Client → server: the click is held, a throw charging ({@code start}), or let go to throw ({@code !start}). */
	public record Throw(boolean start) implements CustomPacketPayload {
		public static final Type<Throw> TYPE = new Type<>(JaymosPowers.id("shield_charge_throw"));
		public static final StreamCodec<ByteBuf, Throw> CODEC = ByteBufCodecs.BOOL.map(Throw::new, Throw::start);

		@Override
		public Type<Throw> type() {
			return TYPE;
		}
	}

	/** When each player may bang or bash again (game time). */
	private static final Map<UUID, Long> NEXT = new HashMap<>();
	/** When each charging player's hold began (game time). */
	private static final Map<UUID, Long> CHARGING = new HashMap<>();

	private ShieldBang() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Click.TYPE, Click.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Throw.TYPE, Throw.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Click.TYPE, (payload, context) -> click(context.player()));
		ServerPlayNetworking.registerGlobalReceiver(Throw.TYPE, (payload, context) -> charge(context.player(), payload.start()));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			NEXT.remove(handler.player.getUUID());
			CHARGING.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			NEXT.clear();
			CHARGING.clear();
		});
	}

	/**
	 * Whether the attack key is the shield's right now (both sides): a shield (something that blocks and isn't a weapon) is
	 * raised, in either hand, whatever the other holds.
	 */
	public static boolean ready(Player player) {
		return !player.isSpectator() && Guard.raised(player) && !Guard.weaponGuard(player.getUseItem());
	}

	/** Whether a click at nobody bangs (the taunt): {@link #ready} in the off hand, with a weapon to bang the shield with. */
	public static boolean bangs(Player player) {
		return ready(player) && player.getUsedItemHand() == InteractionHand.OFF_HAND && player.getMainHandItem().has(DataComponents.WEAPON);
	}

	/** Whether {@code stack} rings as metal: the {@link #CLANGING_METAL} tag, or a metal's name in its id. */
	public static boolean metal(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		if (stack.is(CLANGING_METAL)) {
			return true;
		}
		String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().toLowerCase(Locale.ROOT);
		for (String word : path.split("[_./]")) {
			if (METALS.contains(word)) {
				return true;
			}
		}
		return false;
	}

	/** Whether {@code player} may bang or bash again (a couple of ticks' grace for network jitter). */
	private static boolean waiting(ServerPlayer player) {
		Long next = NEXT.get(player.getUUID());
		return next != null && player.level().getGameTime() < next - 2;
	}

	/** A short click: the bash if anyone is in front within reach, else the bang. */
	private static void click(ServerPlayer player) {
		CHARGING.remove(player.getUUID());
		if (!ready(player) || waiting(player)) {
			return;
		}
		List<LivingEntity> near = inReach(player);
		boolean tired = !Feathers.canSpend(player, BASH_FEATHERS);
		// a weapon in hand and nobody to bash, or no feathers to bash with: the bang
		if (bangs(player) && (near.isEmpty() || tired) || tired || !Feathers.spend(player, BASH_FEATHERS)) {
			if (bangs(player)) {
				bang(player);
			}
			return;
		}
		bash(player, near);
	}

	private static void bang(ServerPlayer player) {
		ServerLevel level = player.level();
		NEXT.put(player.getUUID(), level.getGameTime() + COOLDOWN);
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		float pitch = 0.75F + level.getRandom().nextFloat() * 0.2F;
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 2.0F, pitch);
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.35F, 1.4F + pitch * 0.3F);
		Vec3 at = player.getEyePosition().add(player.getLookAngle().scale(0.6)).add(0.0, -0.4, 0.0);
		ClashFx.clang(level, at, player.getLookAngle(), player.getUseItem(), player.getMainHandItem());
		level.gameEvent(GameEvent.ENTITY_ACTION, player.position(), GameEvent.Context.of(player));
		boolean clang = metal(player.getMainHandItem()) && metal(player.getUseItem());
		if (clang) {
			// metal on metal: the ring the symbiote can't bear
			level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 0.6F, 1.6F + pitch * 0.4F);
			WebSymbiote.noise(level, player.position(), SYMBIOTE_RANGE);
		}
		Vec3 from = player.position();
		for (Mob mob : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(DRAW_RANGE), mob -> mob.isAlive() && !mob.isNoAi())) {
			double distance = mob.distanceToSqr(player);
			if (mob instanceof WebSymbioteBlob blob) {
				if (clang && distance <= SYMBIOTE_RANGE * SYMBIOTE_RANGE) {
					blob.startle(from);
				}
			} else if (skittish(mob)) {
				if (distance <= STARTLE_RANGE * STARTLE_RANGE && mob instanceof PathfinderMob runner) {
					Vec3 away = DefaultRandomPos.getPosAway(runner, FLEE_DISTANCE, FLEE_HEIGHT, from);
					if (away != null) {
						send(mob, away, FLEE_SPEED);
					}
				}
			} else if (mob instanceof Enemy && !(mob instanceof NeutralMob) && mob.getTarget() == null && distance <= DRAW_RANGE * DRAW_RANGE) {
				send(mob, from, DRAW_SPEED);
			}
		}
	}

	/** Who a bash would strike: anyone in front within {@link #BASH_REACH}, in sight. Never your own pets or what you ride. */
	private static List<LivingEntity> inReach(ServerPlayer player) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = Vec3.directionFromRotation(0.0F, player.getYRot());
		return player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(BASH_REACH), e -> {
			if (e == player || !e.isAlive() || e.isSpectator() || player.isAlliedTo(e) || e.getRootVehicle() == player.getRootVehicle()
				|| e instanceof TamableAnimal pet && pet.isOwnedBy(player)) {
				return false;
			}
			Vec3 to = e.getBoundingBox().getCenter().subtract(player.position());
			Vec3 flat = new Vec3(to.x, 0.0, to.z);
			return Math.sqrt(e.getBoundingBox().distanceToSqr(eye)) <= BASH_REACH && flat.lengthSqr() >= 1.0E-4
				&& flat.normalize().dot(look) >= Math.cos(Math.toRadians(BASH_ANGLE)) && player.hasLineOfSight(e);
		});
	}

	/** The bash, its feathers paid. */
	private static void bash(ServerPlayer player, List<LivingEntity> near) {
		ServerLevel level = player.level();
		NEXT.put(player.getUUID(), level.getGameTime() + BASH_COOLDOWN);
		ItemStack shield = player.getUseItem();
		player.swing(player.getUsedItemHand(), SwingAnimation.DEFAULT, true);
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 0.8F);
		Vec3 look = Vec3.directionFromRotation(0.0F, player.getYRot());
		if (player.onGround() && !player.isPassenger()) {
			player.setDeltaMovement(look.x * BASH_STEP, player.getDeltaMovement().y, look.z * BASH_STEP);
			player.syncVelocity = true;
		}
		for (LivingEntity target : near) {
			if (target.isBlocking()) {
				// a shield bash knocks a raised shield aside, as an axe does
				ItemStack guard = target.getUseItem();
				BlocksAttacks blocks = guard.get(DataComponents.BLOCKS_ATTACKS);
				if (blocks != null) {
					blocks.disable(level, target, BASH_DISABLE, guard);
				}
				target.stopUsingItem();
			}
			target.hurtServer(level, level.damageSources().playerAttack(player), BASH_DAMAGE);
			Vec3 away = target.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
			away = away.lengthSqr() < 1.0E-4 ? look : away.normalize();
			target.push(away.x * BASH_SHOVE, BASH_LIFT, away.z * BASH_SHOVE);
			target.needsSync = true;
			DarktideStatus.stun(target, BASH_STUN);
			Vec3 at = target.getBoundingBox().getCenter().subtract(away.scale(target.getBbWidth() * 0.5));
			// (the basher's own clang isn't shown to them)
			OwnSparks.as(player, () -> ClashFx.clang(level, at, look, shield, target.getMainHandItem()));
		}
		if (!near.isEmpty()) {
			level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 1.4F, 0.6F);
			level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.0F, 0.7F);
		}
	}

	/** The held click: {@code start} marks the charge's beginning, its end throws the shield. */
	private static void charge(ServerPlayer player, boolean start) {
		long now = player.level().getGameTime();
		if (start) {
			if (ready(player)) {
				CHARGING.put(player.getUUID(), now);
			}
			return;
		}
		Long began = CHARGING.remove(player.getUUID());
		if (began != null && ready(player)) {
			// (the client sends the start after THROW_MIN ticks of holding)
			ShieldMoves.hurl(player, Math.clamp((now - began) / (float) (THROW_FULL - THROW_MIN), 0.0F, 1.0F));
		}
	}

	/** Wild, untamed, unridden animals, bats and fish: they run from the noise. */
	private static boolean skittish(Mob mob) {
		MobCategory category = mob.getType().getCategory();
		boolean shy = mob instanceof Animal || mob instanceof AmbientCreature
			|| category == MobCategory.WATER_AMBIENT || category == MobCategory.WATER_CREATURE;
		if (!shy || mob instanceof Enemy || mob instanceof NeutralMob || mob.isLeashed() || mob.isVehicle() || mob.isPassenger()) {
			return false;
		}
		return !(mob instanceof TamableAnimal pet && pet.isTame() || mob instanceof AbstractHorse horse && horse.isTamed());
	}

	/** Walk (or run) {@code mob} to {@code to}: its navigation for goal mobs, its walk target for brain mobs. */
	private static void send(Mob mob, Vec3 to, double speed) {
		mob.getNavigation().moveTo(to.x, to.y, to.z, speed);
		// a brain that doesn't keep a walk target ignores this
		mob.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(to, (float) speed, 2));
	}
}
