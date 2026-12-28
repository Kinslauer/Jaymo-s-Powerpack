package com.jaymospowers.tinkering;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.armory.ThrownWeapon;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.farshore.ShoreWorld;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import slimeknights.tconstruct.library.tools.helper.ToolDamageUtil;
import slimeknights.tconstruct.library.tools.stack.ToolStack;

/**
 * What the Far Shore's six metals do ({@link Trait}), by what's in the main hand:
 * <ul>
 * <li><b>Duskward</b> (duskiron): a blow under a bright sky hurts {@link #DAY_DAMAGE} more; out of the light it swings and digs quicker.</li>
 * <li><b>Tidal</b> (tidesteel): digs under water as if it weren't there, and a blow struck from the water hurts {@link #WATER_DAMAGE} more.</li>
 * <li><b>Twinned</b> (twinsilver): Sneak and right click throws it; it strikes what it meets and flies back to the hand.</li>
 * <li><b>Gathering</b> (stormglass): every {@link #COUNT}th blow lets go of a charge, at what it hits and at whatever hostile stands near it.</li>
 * <li><b>Knitting</b> (marrowsteel): each blow mends it by {@link #MENDS}.</li>
 * <li><b>Wound</b> (gearbrass): Sneak and right click winds it up: {@link #WOUND_TICKS} of quick work, then a rest.</li>
 * </ul>
 */
public final class ShoreTraits {
	static final float DAY_DAMAGE = 3.0F, WATER_DAMAGE = 3.0F, CHARGE = 8.0F;
	/** How much quicker: out of the light, and wound up. */
	static final double DARK_SWING = 0.25, DARK_DIG = 0.25, WOUND_SWING = 0.6, WOUND_DIG = 1.0;
	/** The share of its speed on land a tool keeps under water without help is a fifth: this makes up the rest. */
	static final double WATER_DIG = 0.8;
	static final int COUNT = 10, MENDS = 2, WOUND_TICKS = 600, REST_TICKS = 1800, THROW_REST = 30;
	static final double CHARGE_REACH = 4.0;
	static final int LIT = 11, LOOKS_EVERY = 5;
	private static final float THROW_SPEED = 1.7F;
	private static final Identifier ID = JaymosPowers.id("shore_trait");

	private static final Map<UUID, Integer> SAVED = new HashMap<>();
	private static final Map<UUID, Long> WOUND_UNTIL = new HashMap<>();
	private static boolean landing;

	private ShoreTraits() {
	}

	static void init() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((target, source, base, taken, blocked) -> {
			if (landing || blocked || taken <= 0.0F || !(source.getEntity() instanceof ServerPlayer player) || source.getDirectEntity() != player || target == player
				|| !(target.level() instanceof ServerLevel level)) {
				return;
			}
			ItemStack held = player.getMainHandItem();
			if (held.isEmpty() || !ToolStats.tool(held) || ToolStats.isBroken(held)) {
				return;
			}
			landing = true;
			try {
				struck(level, player, target, held);
			} finally {
				landing = false;
			}
		});
		UseItemCallback.EVENT.register(ShoreTraits::used);
		ServerTickEvents.END_SERVER_TICK.register(ShoreTraits::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SAVED.clear();
			WOUND_UNTIL.clear();
		});
	}

	/** Whether {@code at} is in the light of day: a sun over it, and nothing much in the way. */
	public static boolean lit(Level level, BlockPos at) {
		if (ShoreWorld.of(level) == ShoreWorld.HALFDAY) {
			return ShoreWorld.day(at.getX()) > 0.5 && level.canSeeSky(at.above());
		}
		return level.isBrightOutside() && level.getMaxLocalRawBrightness(at) >= LIT;
	}

	private static void struck(ServerLevel level, ServerPlayer player, LivingEntity target, ItemStack held) {
		if (Trait.DUSKWARD.level(held) > 0 && target.isAlive() && lit(level, player.blockPosition())) {
			more(level, player, target, DAY_DAMAGE);
		}
		if (Trait.TIDAL.level(held) > 0 && target.isAlive() && player.isInWater()) {
			more(level, player, target, WATER_DAMAGE);
		}
		if (Trait.KNITTING.level(held) > 0) {
			ToolDamageUtil.repair(ToolStack.from(held), MENDS);
		}
		if (Trait.GATHERING.level(held) > 0) {
			int saved = SAVED.merge(player.getUUID(), 1, Integer::sum);
			if (saved >= COUNT) {
				SAVED.remove(player.getUUID());
				letGo(level, player, target);
			}
		}
	}

	private static void more(ServerLevel level, ServerPlayer player, LivingEntity target, float amount) {
		target.damageCooldownTime = 0;
		target.hurtServer(level, level.damageSources().playerAttack(player), amount);
	}

	private static void letGo(ServerLevel level, ServerPlayer player, LivingEntity target) {
		Vec3 at = target.position().add(0.0, target.getBbHeight() * 0.6, 0.0);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 0.6F, 1.5F);
		MagicFx.blast(level, at, 1.6F, 0xD8FFF4);
		for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(CHARGE_REACH),
			e -> e != player && e.isAlive() && (e == target || e instanceof net.minecraft.world.entity.monster.Enemy))) {
			if (near != target) {
				MagicFx.bolt(level, at, near.position().add(0.0, near.getBbHeight() * 0.6, 0.0), 0.08F, 0xD8FFF4, 8);
			}
			near.damageCooldownTime = 0;
			near.hurtServer(level, level.damageSources().indirectMagic(player, player), CHARGE);
		}
	}

	private static InteractionResult used(Player who, Level level, InteractionHand hand) {
		if (hand != InteractionHand.MAIN_HAND || !who.isShiftKeyDown() || who.isSpectator()) {
			return InteractionResult.PASS;
		}
		ItemStack held = who.getItemInHand(hand);
		if (held.isEmpty() || !ToolStats.tool(held) || ToolStats.isBroken(held) || who.getCooldowns().isOnCooldown(held)) {
			return InteractionResult.PASS;
		}
		boolean twinned = Trait.TWINNED.level(held) > 0;
		if (!twinned && Trait.WOUND.level(held) <= 0) {
			return InteractionResult.PASS;
		}
		if (!(who instanceof ServerPlayer player)) {
			return InteractionResult.SUCCESS;
		}
		if (twinned) {
			thrown(player, player.level(), held);
		} else {
			player.getCooldowns().addCooldown(held, REST_TICKS);
			WOUND_UNTIL.put(player.getUUID(), player.level().getGameTime() + WOUND_TICKS);
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CROSSBOW_LOADING_END.value(), SoundSource.PLAYERS, 1.0F, 0.7F);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.gearbrass.wound").withStyle(ChatFormatting.GOLD));
		}
		return InteractionResult.SUCCESS;
	}

	private static void thrown(ServerPlayer player, ServerLevel level, ItemStack held) {
		float damage = (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE);
		player.getCooldowns().addCooldown(held, THROW_REST);
		ItemStack off = held.copyWithCount(1);
		held.shrink(1);
		ThrownWeapon blade = Projectile.spawnProjectileFromRotation((l, owner, stack) -> new ThrownWeapon(l, owner, stack), level, off, player, 0.0F, THROW_SPEED, 0.5F);
		blade.hurled(damage, true);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_THROW.value(), SoundSource.PLAYERS, 0.9F, 1.2F);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % LOOKS_EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ItemStack held = player.getMainHandItem();
			boolean whole = !held.isEmpty() && ToolStats.tool(held) && !ToolStats.isBroken(held);
			boolean dark = whole && Trait.DUSKWARD.level(held) > 0 && !lit(player.level(), player.blockPosition());
			Long until = WOUND_UNTIL.get(player.getUUID());
			if (until != null && until < player.level().getGameTime()) {
				WOUND_UNTIL.remove(player.getUUID());
				until = null;
			}
			boolean wound = whole && until != null && Trait.WOUND.level(held) > 0;
			set(player, Attributes.ATTACK_SPEED, wound ? WOUND_SWING : dark ? DARK_SWING : 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL, "swing");
			set(player, Attributes.BLOCK_BREAK_SPEED, wound ? WOUND_DIG : dark ? DARK_DIG : 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL, "dig");
			set(player, Attributes.SUBMERGED_MINING_SPEED, whole && Trait.TIDAL.level(held) > 0 ? WATER_DIG : 0.0, AttributeModifier.Operation.ADD_VALUE, "water");
		}
	}

	private static void set(ServerPlayer player, Holder<Attribute> attribute, double amount, AttributeModifier.Operation op, String name) {
		AttributeInstance instance = player.getAttribute(attribute);
		if (instance == null) {
			return;
		}
		Identifier id = ID.withSuffix("_" + name);
		AttributeModifier old = instance.getModifier(id);
		if (amount == 0.0) {
			if (old != null) {
				instance.removeModifier(id);
			}
		} else if (old == null || old.amount() != amount) {
			instance.removeModifier(id);
			instance.addTransientModifier(new AttributeModifier(id, amount, op));
		}
	}
}
