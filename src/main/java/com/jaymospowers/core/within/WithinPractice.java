package com.jaymospowers.core.within;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.fight.FightModules;
import com.jaymospowers.fight.Style;
import com.jaymospowers.fight.Swing;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

public final class WithinPractice {
	public static EntityType<WithinShadow> SHADOW;
	private record Bout(UUID player, int pad) {
	}

	private static final Map<Bout, WithinShadow> LIVE = new HashMap<>();

	public interface Mitigation {
		float jaymospowers$practiceDamage(net.minecraft.world.damagesource.DamageSource source, float amount);
	}

	static void init() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("within_shadow"));
		SHADOW = Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
			EntityType.Builder.<WithinShadow>of(WithinShadow::new, MobCategory.MISC).sized(0.6F, 1.8F).eyeHeight(1.62F)
				.clientTrackingRange(10).noLootTable().noSummon().noSave().build(key));
		FabricDefaultAttributeRegistry.register(SHADOW, WithinShadow.createAttributes());
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((target, source, damage) -> {
			if (source.getEntity() instanceof WithinShadow shadow) {
				if (!(target instanceof ServerPlayer player) || !player.getUUID().equals(shadow.partner)) {
					return false;
				}
				// Score against a separate pool. Calling hurtArmor or applying the hit would leave real wear and wounds.
				float armoured = net.minecraft.world.damagesource.CombatRules.getDamageAfterAbsorb(player, unshielded(player, source, damage), source,
					player.getArmorValue(), (float) player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR_TOUGHNESS));
				float resisted = ((Mitigation) player).jaymospowers$practiceDamage(source, armoured);
				shadow.score(player, com.jaymospowers.core.wounds.PlayerToughness.felt(player, source, resisted));
				return false;
			}
			return true;
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof ItemEntity item && WithinShadow.practice(item.getItem())) {
				item.setItem(ItemStack.EMPTY); // (an empty one goes on its next tick, and nobody can pick it up)
			}
		});
		ServerLivingEntityEvents.ALLOW_DEATH.register((target, source, damage) -> {
			if (target instanceof WithinShadow shadow) {
				shadow.finish();
				return false;
			}
			return true;
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> LIVE.clear());
		ServerTickEvents.END_SERVER_TICK.register(WithinPractice::tick);
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			BlockPos pos = hit.getBlockPos();
			if (!WithinEditor.enabled() || !FightModules.SWINGS || hand != InteractionHand.MAIN_HAND || player.isSpectator()
				|| !player.getMainHandItem().isEmpty() || !Within.inside(player) || !level.getBlockState(pos).is(Blocks.CHISELED_QUARTZ_BLOCK)) {
				return InteractionResult.PASS;
			}
			for (int i = 0; i < Within.DUMMY_SPOTS.length; i++) {
				if (Within.dummySpot(Within.realmAt(pos), i).below().equals(pos)) {
					if (player instanceof ServerPlayer server) {
						start(server, i, new ItemStack(Items.IRON_SWORD), Vec3.atBottomCenterOf(pos.above()));
					}
					return InteractionResult.SUCCESS;
				}
			}
			return InteractionResult.PASS;
		});
	}

	/** What a raised shield lets through, worked out as {@code applyItemBlocking} does but with no wear on the shield. */
	private static float unshielded(ServerPlayer player, DamageSource source, float damage) {
		ItemStack shield = player.getItemBlockingWith();
		BlocksAttacks blocks = shield == null ? null : shield.get(DataComponents.BLOCKS_ATTACKS);
		Vec3 from = source.getSourcePosition();
		if (blocks == null || from == null || blocks.bypassedBy().map(types -> types.contains(source.typeHolder())).orElse(false)) {
			return damage;
		}
		Vec3 to = from.subtract(player.position()).multiply(1, 0, 1).normalize();
		double angle = Math.acos(Math.clamp(to.dot(Vec3.directionFromRotation(0, player.getYHeadRot())), -1, 1));
		return Math.max(0, damage - blocks.resolveBlockedDamage(source, damage, angle));
	}

	/** One step nearer {@code player}: by path, then straight at them, since a path ends a block short of a dagger's reach. */
	public static void approach(WithinShadow shadow, ServerPlayer player) {
		if (shadow.getNavigation().isDone() && shadow.distanceToSqr(player) < 3 * 3) {
			shadow.getMoveControl().setWantedPosition(player.getX(), player.getY(), player.getZ(), 1);
		} else if (shadow.tickCount % 5 == 0) {
			shadow.getNavigation().moveTo(player, 1);
		}
	}

	static void spar(ServerPlayer player, ItemStack weapon) {
		if (FightModules.SWINGS) {
			start(player, -1, weapon, Vec3.atBottomCenterOf(Within.centreOf(player.blockPosition()).offset(-3, 0, 1)));
		}
	}

	private static void start(ServerPlayer player, int pad, ItemStack weapon, Vec3 at) {
		Bout bout = new Bout(player.getUUID(), pad);
		WithinShadow old = LIVE.remove(bout);
		if (old != null) {
			old.finish();
			if (pad >= 0) {
				return;
			}
		}
		WithinShadow shadow = new WithinShadow(SHADOW, player.level());
		shadow.partner(player);
		shadow.snapTo(at.x, at.y, at.z, 90, 0);
		if (!weapon.isEmpty()) {
			shadow.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(weapon.getItem()));
		}
		if (player.level().addFreshEntity(shadow)) {
			LIVE.put(bout, shadow);
		}
	}

	private static void tick(MinecraftServer server) {
		if (LIVE.isEmpty()) {
			return;
		}
		LIVE.entrySet().removeIf(entry -> {
			WithinShadow shadow = entry.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey().player());
			if (player == null || player.level() != shadow.level() || !Within.inside(player) || !player.isAlive() || !shadow.isAlive()
				|| player.distanceToSqr(shadow) > 32 * 32 || com.jaymospowers.fight.Fists.style(shadow) == null) {
				shadow.finish();
				return true;
			}
			if (entry.getKey().pad() >= 0) {
				Vec3 home = Vec3.atBottomCenterOf(Within.dummySpot(Within.realmAt(player.blockPosition()), entry.getKey().pad()));
				if (shadow.distanceToSqr(home) > 1 && !Swing.busy(shadow)) {
					if (shadow.tickCount % 5 == 0) {
						shadow.getNavigation().moveTo(home.x, home.y, home.z, 1);
					}
					return false;
				}
			}
			if (player.isSpectator() || Swing.busy(shadow)) {
				return false;
			}
			Vec3 delta = player.position().subtract(shadow.position());
			float yaw = (float) Math.toDegrees(Math.atan2(-delta.x, delta.z));
			shadow.setYRot(yaw);
			shadow.setYHeadRot(yaw);
			shadow.yBodyRot = yaw;
			double stop = shadow.stoppingDistance();
			if (delta.lengthSqr() <= stop * stop) {
				shadow.getNavigation().stop();
				if (++shadow.facingTicks >= 3) {
					Swing.practice(shadow, player);
				}
			} else {
				shadow.facingTicks = 0;
				if (entry.getKey().pad() < 0) {
					approach(shadow, player);
				}
			}
			return false;
		});
	}
}
