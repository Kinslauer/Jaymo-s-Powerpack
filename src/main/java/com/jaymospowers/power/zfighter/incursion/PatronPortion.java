package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Patron Portion (Andy: "cloak the ball of worlds in light as it passes to give it more of a legendary pickup feel. and it should also be
 * an item animated like that in game when players are given the power"): a small world made of pieces of worlds, wrapped in light. It rises
 * out of the {@link Orchestrator} when he's killed, and goes to whoever killed him. Taking it up is what gives the {@link WorldPower}.
 */
public final class PatronPortion extends Item {
	/** His own kind, as Jaymo's Kingdoms names it, and how near his killer he's looked for (blocks). */
	private static final Identifier GATEKEEPER = Identifier.fromNamespaceAndPath("jaymoskingdoms", "the_gatekeeper");
	private static final double NEAR_HIM = 64.0;

	public static Item ITEM;
	public static EntityType<Loose> LOOSE;

	/** Server → client: you've taken it up; show it. */
	public record Taken() implements CustomPacketPayload {
		public static final Type<Taken> TYPE = new Type<>(JaymosPowers.id("patron_portion_taken"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Taken> CODEC = StreamCodec.unit(new Taken());

		@Override
		public Type<Taken> type() {
			return TYPE;
		}
	}

	private PatronPortion(Properties properties) {
		super(properties);
	}

	static void init() {
		ResourceKey<Item> item = ResourceKey.create(Registries.ITEM, JaymosPowers.id("patron_portion"));
		ITEM = Registry.register(BuiltInRegistries.ITEM, item, new PatronPortion(new Properties().setId(item).stacksTo(1).rarity(Rarity.EPIC).fireResistant()
			.component(DataComponents.LORE, new ItemLore(List.of(Component.translatable("item.jaymospowers.patron_portion.lore").withStyle(s -> s.withColor(ChatFormatting.GRAY).withItalic(true)))))));
		ResourceKey<EntityType<?>> loose = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("patron_portion"));
		LOOSE = Registry.register(BuiltInRegistries.ENTITY_TYPE, loose, EntityType.Builder.<Loose>of(Loose::new, MobCategory.MISC)
			.sized(0.6F, 0.6F).fireImmune().noLootTable().clientTrackingRange(8).updateInterval(2).build(loose));
		PayloadTypeRegistry.clientboundPlay().register(Taken.TYPE, Taken.CODEC);
	}

	/** It comes out of him for {@code by}, who killed him. */
	static Loose rises(ServerPlayer by) {
		ServerLevel level = by.level();
		Vec3 from = by.position().add(0.0, 1.5, 0.0);
		double near = Double.MAX_VALUE;
		for (Entity him : level.getEntities(by, by.getBoundingBox().inflate(NEAR_HIM), e -> GATEKEEPER.equals(EntityType.getKey(e.getType())))) {
			if (him.distanceToSqr(by) < near) {
				near = him.distanceToSqr(by);
				from = him.getBoundingBox().getCenter();
			}
		}
		Loose loose = new Loose(LOOSE, level);
		loose.setPos(from.x, from.y - loose.getBbHeight() * 0.5, from.z);
		loose.setItem(new ItemStack(ITEM));
		loose.belongsTo(by.getUUID());
		level.addFreshEntity(loose);
		level.sendParticles(ParticleTypes.END_ROD, from.x, from.y, from.z, 60, 0.2, 0.3, 0.2, 0.12);
		level.playSound(null, loose.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 2.0F, 0.6F);
		return loose;
	}

	/** {@code player} takes it up: it's shown to them, and what's in it is theirs. False if they have that already. */
	static boolean takes(ServerPlayer player) {
		if (WorldPower.has(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.patron_portion.already"));
			return false;
		}
		WorldPower.give(player);
		player.level().playSound(null, player.blockPosition(), SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 1.0F, 0.7F);
		if (ServerPlayNetworking.canSend(player, Taken.TYPE)) {
			ServerPlayNetworking.send(player, new Taken());
		}
		return true;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (player instanceof ServerPlayer taker) {
			if (!takes(taker)) {
				return InteractionResult.FAIL;
			}
			taker.getItemInHand(hand).consume(1, taker);
		}
		return InteractionResult.SUCCESS;
	}

	/** It, on its way: nothing harms it, it doesn't fall or go out, and it's for one player. */
	public static final class Loose extends ItemEntity {
		/** How long it rises before it can be had (ticks), how high (blocks), and from how far and how fast it goes to them (blocks, blocks a tick). */
		private static final int RISES = 50;
		private static final double HIGH = 1.6, FROM = 48.0, FAST = 0.28;
		private @Nullable UUID whose;

		Loose(EntityType<? extends Loose> type, Level level) {
			super(type, level);
			this.setNoGravity(true);
			this.setPermanentlyInvulnerable(true);
			this.setUnlimitedLifetime();
			this.setPickUpDelay(RISES);
		}

		void belongsTo(UUID player) {
			this.whose = player;
			this.setTarget(player);
		}

		@Nullable UUID whose() {
			return this.whose;
		}

		@Override
		public void tick() {
			super.tick();
			if (!(this.level() instanceof ServerLevel level)) {
				return;
			}
			if (this.hasPickUpDelay()) {
				this.setDeltaMovement(0.0, HIGH / RISES, 0.0);
				return;
			}
			ServerPlayer owner = this.whose == null ? null : level.getServer().getPlayerList().getPlayer(this.whose);
			Vec3 to = owner == null || owner.level() != level || !owner.isAlive() || owner.isSpectator() ? null : owner.getBoundingBox().getCenter().subtract(this.getBoundingBox().getCenter());
			double far = to == null ? FROM : to.length();
			// (nobody to go to: it waits where it is)
			this.setDeltaMovement(to == null || far >= FROM ? Vec3.ZERO : to.scale(Math.min(FAST, far) / Math.max(far, 1.0E-4)));
			this.noPhysics = to != null && far < FROM;
		}

		@Override
		public void playerTouch(Player player) {
			if (player instanceof ServerPlayer taker && !this.isRemoved() && !this.hasPickUpDelay() && (this.whose == null || this.whose.equals(taker.getUUID()))) {
				if (takes(taker)) {
					taker.take(this, 1);
				} else if (!taker.getInventory().add(this.getItem())) {
					return;
				}
				this.discard();
			}
		}

		@Override
		protected void onBelowWorld() {
			// (it can't be lost: back up into the world)
			this.setPos(this.getX(), this.level().getMinY() + 1.0, this.getZ());
			this.setDeltaMovement(Vec3.ZERO);
		}

		@Override
		protected void addAdditionalSaveData(ValueOutput output) {
			super.addAdditionalSaveData(output);
			output.storeNullable("portion_whose", UUIDUtil.CODEC, this.whose);
		}

		@Override
		protected void readAdditionalSaveData(ValueInput input) {
			super.readAdditionalSaveData(input);
			this.whose = input.read("portion_whose", UUIDUtil.CODEC).orElse(null);
		}
	}
}
