package com.jaymoskingdoms;

import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.phys.Vec3;

/** Intent comes from movement. The beast following the player remains a visual stand-in. */
public final class ShapeMoves {
	private static final AttachmentType<List<ItemStack>> CARGO = AttachmentRegistry.create(
		JaymosKingdoms.id("elephant_load"), b -> b.persistent(ItemStack.OPTIONAL_CODEC.listOf()).copyOnDeath());
	private static final Identifier REACH = JaymosKingdoms.id("giraffe_reach");
	private static final AttachmentType<Motion> MOTION = AttachmentRegistry.create(JaymosKingdoms.id("shape_motion"), b -> {});
	private static final class Motion {
		long ready, primed, rush;
		int winding;
		Vec3 heading = Vec3.ZERO;
		java.util.UUID rider;
	}

	private ShapeMoves() {}

	static void register() {
		net.fabricmc.fabric.api.event.player.UseItemCallback.EVENT.register((user, world, hand) -> {
			if (!(user instanceof ServerPlayer p) || hand != InteractionHand.MAIN_HAND || !p.isShiftKeyDown()
				|| p.isSpectator() || !p.getMainHandItem().is(net.minecraft.world.item.Items.CHEST)
				|| !"mob:naturalist:elephant".equals(p.getAttached(Druids.FORM)) || !enabled(p)) return InteractionResult.PASS;
			var load = new net.minecraft.world.SimpleContainer(9) {
				@Override public void setChanged() {
					super.setChanged();
					p.setAttached(CARGO, getItems().stream().map(ItemStack::copy).toList());
				}
				@Override public boolean stillValid(net.minecraft.world.entity.player.Player who) {
					return who == p && p.isAlive() && enabled(p) && "mob:naturalist:elephant".equals(p.getAttached(Druids.FORM));
				}
			};
			List<ItemStack> saved = p.getAttachedOrElse(CARGO, List.of());
			for (int i = 0; i < Math.min(9, saved.size()); i++) load.getItems().set(i, saved.get(i).copy());
			p.openMenu(new net.minecraft.world.SimpleMenuProvider((id, inventory, who) ->
				new net.minecraft.world.inventory.ChestMenu(net.minecraft.world.inventory.MenuType.GENERIC_9x1, id, inventory, load, 1),
				Component.translatable("trades.jaymoskingdoms.load")));
			return InteractionResult.SUCCESS;
		});
		UseEntityCallback.EVENT.register((player, world, hand, target, hit) -> {
			if (!(player instanceof ServerPlayer rider) || rider.isSpectator() || hand != InteractionHand.MAIN_HAND
				|| !rider.getMainHandItem().isEmpty() || rider.isPassenger()) {
				return InteractionResult.PASS;
			}
			ServerPlayer carrier = target instanceof ServerPlayer p ? p : null;
			if (carrier == null && target instanceof Mob m && Druids.standIn(m) && world instanceof ServerLevel level) {
				for (ServerPlayer p : level.players()) {
					if (Druids.beast(p) == m) {
						carrier = p;
						break;
					}
				}
			}
			if (carrier == null || carrier == player || carrier.isVehicle() || !carrier.isShiftKeyDown()
				|| !"mob:naturalist:elephant".equals(carrier.getAttached(Druids.FORM)) || !enabled(carrier)) {
				return InteractionResult.PASS;
			}
			if (rider.startRiding(carrier, true, true)) {
				motion(carrier).rider = rider.getUUID();
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
	}

	private static boolean enabled(ServerPlayer p) {
		return WildShapes.has(p, WildShapes.INSTINCT) || WildShapes.has(p, WildShapes.RITES);
	}

	private static Motion motion(ServerPlayer p) {
		return p.getAttachedOrCreate(MOTION, Motion::new);
	}

	static void shed(ServerPlayer p) {
		Motion m = p.getAttached(MOTION);
		if (m == null) {
			return;
		}
		if (m.rider != null) {
			for (var passenger : p.getPassengers()) {
				if (m.rider.equals(passenger.getUUID())) {
					passenger.stopRiding();
					break;
				}
			}
		}
		var reach = p.getAttribute(Attributes.BLOCK_INTERACTION_RANGE);
		if (reach != null) {
			reach.removeModifier(REACH);
		}
		var height = p.getAttribute(Attributes.SCALE);
		if (height != null) height.removeModifier(REACH);
		p.removeAttached(MOTION);
	}

	static void step(ServerLevel level, ServerPlayer p) {
		String form = p.getAttachedOrElse(Druids.FORM, "");
		if (!form.startsWith("mob:naturalist:") && !form.equals(Druids.BEAR)) {
			return;
		}
		if (!enabled(p) || p.isSpectator()) {
			shed(p);
			return;
		}
		Motion m = motion(p);
		long now = level.getGameTime();
		boolean crouch = p.isShiftKeyDown();
		switch (form) {
			case "mob:naturalist:giraffe" -> {
				var reach = p.getAttribute(Attributes.BLOCK_INTERACTION_RANGE);
				if (reach != null && !reach.hasModifier(REACH)) {
					reach.addTransientModifier(new AttributeModifier(REACH, 3, AttributeModifier.Operation.ADD_VALUE));
					var height = p.getAttribute(Attributes.SCALE);
					if (height != null && !height.hasModifier(REACH)
						&& level.noCollision(p, p.getBoundingBox().inflate(0.16, 0, 0.16).expandTowards(0, 1, 0)))
						height.addTransientModifier(new AttributeModifier(REACH, 0.25, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
				}
			}
			case "mob:naturalist:rhino", "mob:naturalist:tiger" -> {
				boolean tiger = form.endsWith("tiger");
				if (crouch && now >= m.ready) {
					if (m.winding == 0) {
						level.playSound(null, p.blockPosition(), tiger ? net.minecraft.sounds.SoundEvents.CAT_SOUNDS.get(net.minecraft.world.entity.animal.feline.CatSoundVariants.SoundSet.CLASSIC).adultSounds().hissSound().value()
							: net.minecraft.sounds.SoundEvents.HORSE_ANGRY, net.minecraft.sounds.SoundSource.PLAYERS, 0.45F, 0.65F);
					}
					if (tiger && now % 10 == 0) p.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 12, 0, false, false));
					if (++m.winding >= 12) {
						m.primed = now + 12;
						if (m.winding == 12) {
							ShapeFx.vines(p, false);
							p.sendOverlayMessage(Component.translatable("meet.jaymoskingdoms.ready"));
						}
					}
				} else {
					m.winding = 0;
				}
				if (p.isSprinting() && m.primed > now && now >= m.ready) {
					Vec3 aim = p.getLookAngle();
					m.heading = new Vec3(aim.x, 0, aim.z).normalize();
					m.primed = 0;
					m.rush = now + (tiger ? 8 : 14);
					m.ready = now + 80;
					p.push(m.heading.scale(tiger ? 1.0 : 0.55).add(0, tiger ? 0.35 : 0, 0));
					p.needsSync = true;
					p.syncVelocity = true;
				}
				if (now < m.rush && now % 2 == 0) {
					if (!tiger && !p.horizontalCollision) {
						p.setDeltaMovement(m.heading.scale(0.78).add(0, p.getKnownMovement().y, 0));
						p.needsSync = true;
						p.syncVelocity = true;
					}
					for (Mob target : enemies(level, p, 1.2)) {
						if (m.heading.dot(target.position().subtract(p.position())) > 0 && p.hasLineOfSight(target)
							&& target.hurtServer(level, level.damageSources().playerAttack(p), tiger ? 9 : 6)) {
							target.push(m.heading.scale(tiger ? 0.3 : 1.2).add(0, 0.3, 0));
							if (tiger) {
								m.rush = now;
								break;
							}
						}
					}
				}
			}
			case "mob:naturalist:ostrich" -> {
				if (p.isSprinting() && now % 5 == 0) {
					p.addEffect(new MobEffectInstance(MobEffects.SPEED, 12, 2, false, false));
					if (now >= m.ready) {
						for (Mob target : enemies(level, p, 1.35)) {
							if (p.hasLineOfSight(target) && target.hurtServer(level, level.damageSources().playerAttack(p), 5)) {
								target.push(target.position().subtract(p.position()).normalize().scale(1.1).add(0, 0.45, 0));
								m.ready = now + 35;
								break;
							}
						}
					}
				}
			}
			case "mob:naturalist:hippo" -> {
				if (!p.isPassenger() && p.isInWater() && p.isSprinting() && now >= m.ready && now % 5 == 0) {
					for (AbstractBoat boat : level.getEntitiesOfClass(AbstractBoat.class, p.getBoundingBox().inflate(0.6, 1.2, 0.6),
						b -> b.isVehicle() && b.getY() >= p.getY() && b != p.getVehicle())) {
						boat.ejectPassengers();
						boat.push(0, 0.5, 0);
						m.ready = now + 60;
						break;
					}
				}
			}
			case "mob:naturalist:crab" -> {
				if (p.getMainHandItem().isEmpty() && now % 4 == 0) {
					for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(1),
						e -> !e.hasPickUpDelay() && (e.getItem().is(ItemTags.SWORDS) || e.getItem().is(ItemTags.AXES)))) {
						ItemStack weapon = item.getItem().copy();
						long vacant = 0;
						for (int i = 0; i < 36; i++) {
							if (p.getInventory().getItem(i).isEmpty()) {
								vacant |= 1L << i;
							}
						}
						item.playerTouch(p);
						for (int i = 0; i < 36 && p.getMainHandItem().isEmpty(); i++) {
							ItemStack slot = p.getInventory().getItem(i);
							if ((vacant & (1L << i)) != 0 && !slot.isEmpty() && ItemStack.isSameItemSameComponents(slot, weapon)) {
								p.getInventory().setItem(i, ItemStack.EMPTY);
								p.setItemInHand(InteractionHand.MAIN_HAND, slot);
								break;
							}
						}
						break;
					}
				}
			}
			case "mob:naturalist:butterfly", "mob:naturalist:rat" -> {
				boolean rat = form.endsWith("rat");
				if ((!rat || crouch) && (now + p.getId()) % (rat ? 10 : 60) == 0) {
					field(level, p, rat);
				}
			}
			case "mob:naturalist:vulture" -> {
				if (!p.onGround() && (now + p.getId()) % 40 == 0) {
					var corpse = KitchenCompat.freeCorpseNear(level, p.position(), 48);
					if (corpse != null) {
						p.sendOverlayMessage(Component.translatable("meet.jaymoskingdoms.carrion", corpse.blockPosition().getX(),
							corpse.blockPosition().getY(), corpse.blockPosition().getZ()));
					}
				}
			}
			case Druids.BEAR, "mob:naturalist:bear", "mob:naturalist:black_bear" -> {
				if ((now + p.getId()) % 20 == 0) {
					guard(level, p);
					if (crouch && now >= m.ready) {
						for (BlockPos pos : BlockPos.betweenClosed(p.blockPosition().offset(-2, -1, -2), p.blockPosition().offset(2, 1, 2))) {
							if (level.isPositionEntityTicking(pos) && level.getBlockState(pos).is(Blocks.SWEET_BERRY_BUSH)
								&& level.getBlockState(pos).getValue(SweetBerryBushBlock.AGE) >= 2) {
								p.sendOverlayMessage(Component.translatable("meet.jaymoskingdoms.berries", pos.getX(), pos.getZ()));
								m.ready = now + 60;
								break;
							}
						}
					}
				}
			}
		}
	}

	private static List<Mob> enemies(ServerLevel level, LivingEntity p, double radius) {
		return level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(radius), e -> GroveKeeper.foe(p, e) && !Druids.standIn(e));
	}

	public static void guard(ServerLevel level, LivingEntity bear) {
		for (LivingEntity friend : level.getEntitiesOfClass(LivingEntity.class, bear.getBoundingBox().inflate(5),
			e -> e != bear && (bear.isAlliedTo(e) || e instanceof Villager && !GroveKeeper.foe(bear, e))
				&& e.isAlive() && e.getHealth() < e.getMaxHealth() && e.getLastHurtByMob() != null)) {
			friend.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 35, 0, false, false));
			bear.addEffect(new MobEffectInstance(MobEffects.STRENGTH, 35, 0, false, false));
			break;
		}
	}

	private static void field(ServerLevel level, ServerPlayer p, boolean rat) {
		for (int i = 0; i <= (rat ? 1 : 3); i++) {
			BlockPos pos = p.blockPosition().below(i);
			if (!level.isPositionEntityTicking(pos)) {
				return;
			}
			var state = level.getBlockState(pos);
			if (state.getBlock() instanceof CropBlock crop) {
				if (!rat && p.mayBuild() && level.mayInteract(p, pos) && !crop.isMaxAge(state)) {
					crop.growCrops(level, pos, state);
				} else if (rat && crop.isMaxAge(state) && p.mayBuild() && level.mayInteract(p, pos) && !Locks.barred(level, pos, p)) {
					var drops = Block.getDrops(state, level, pos, null);
					for (ItemStack seed : drops) {
						if (seed.is(crop.asItem()) && level.setBlock(pos, crop.getStateForAge(0), Block.UPDATE_ALL)) {
							seed.shrink(1);
							for (ItemStack item : drops) {
								if (!item.isEmpty() && !p.addItem(item)) {
									Block.popResource(level, pos, item);
								}
							}
							break;
						}
					}
				}
				return;
			}
		}
	}
}
