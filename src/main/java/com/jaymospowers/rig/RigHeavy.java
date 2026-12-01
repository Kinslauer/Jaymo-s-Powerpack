package com.jaymospowers.rig;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.aether.world.SkySpringFeature;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The heavy frame from the cold (Black Panther picks A14 and A15): a frame beacon, lit by a Rig-wearer under open sky once
 * the world has reached the Kingdoms tier Dread (nothing comes down out of the sky before that), calls one of the
 * Frostborn's spare frames ({@link RigHeavyFrame}) down where they stand. One frame to a Rig-wearer: calling another sends
 * the first back up. The frame's owner climbs in (use it), and from the Rig menu calls its stores down to mend it
 * ({@link #MEND}, paid in iron) or throws themselves clear ({@link #EJECT}); its guns are {@link RigArmory}'s. Blows that
 * would land on its pilot land on the frame instead.
 */
public final class RigHeavy {
	/** How far ahead of the beacon's holder the frame lands, and how high it starts its fall (blocks). */
	static final double LAND_AHEAD = 6.0;
	static final int FALL_FROM = 60;
	/** The stores: iron ingots a mend costs, the health it gives back, how long the pod takes to come down, the cooldown, and how near the frame the caller must be (ticks, blocks). */
	static final int MEND_IRON = 6, MEND_FALL = 40, MEND_COOLDOWN = 20 * 60;
	static final float MEND_HEAL = 120.0F;
	static final double MEND_NEAR = 12.0;

	/** On the player: the frame they last called (kept through death). */
	public static final AttachmentType<UUID> FRAME = AttachmentRegistry.create(JaymosPowers.id("rig_heavy_frame"),
		builder -> builder.persistent(UUIDUtil.CODEC).copyOnDeath());

	public static EntityType<RigHeavyFrame> TYPE;
	public static Item BEACON;

	/** When each player may next call the stores (game time). */
	private static final Map<UUID, Long> MEND_READY = new HashMap<>();

	private RigHeavy() {
	}

	/** Called from {@link RigPicks#init}. */
	static void init() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("heavy_frame"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<RigHeavyFrame>of(RigHeavyFrame::new, MobCategory.MISC)
			.sized(2.6F, 4.9F).eyeHeight(4.3F).clientTrackingRange(16).noLootTable().build(key));
		FabricDefaultAttributeRegistry.register(TYPE, RigHeavyFrame.createAttributes());
		ResourceKey<Item> beacon = ResourceKey.create(Registries.ITEM, JaymosPowers.id("frame_beacon"));
		BEACON = Registry.register(BuiltInRegistries.ITEM, beacon, new BeaconItem(new Item.Properties().setId(beacon).stacksTo(1)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> output.accept(BEACON));
		// what would land on the pilot lands on the frame
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (!(entity instanceof ServerPlayer player) || !(player.getVehicle() instanceof RigHeavyFrame frame) || !frame.ownedBy(player)
				|| source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || source.is(DamageTypeTags.BYPASSES_ARMOR) && source.getEntity() == null) {
				return true;
			}
			frame.hurtServer(player.level(), source, amount);
			return false;
		});
	}

	/** The frame {@code player} is piloting, or null. */
	public static @Nullable RigHeavyFrame piloting(Player player) {
		return player.getVehicle() instanceof RigHeavyFrame frame && frame.ownedBy(player) ? frame : null;
	}

	private static void say(ServerPlayer player, String key, Object... args) {
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig_heavy." + key, args).withStyle(ChatFormatting.GRAY));
	}

	// ---- the beacon --------------------------------------------------------------------------------------------------

	/** The beacon lit: the frame comes down. */
	private static InteractionResult light(ServerPlayer player, ItemStack beacon) {
		ServerLevel level = player.level();
		if (!Rig.wearsAny(player)) {
			say(player, "needs_rig");
			return InteractionResult.FAIL;
		}
		if (ZFighterKingdoms.worldTier(player) < SkySpringFeature.DREAD_TIER) {
			// nothing comes down out of the sky before Dread
			say(player, "quiet_sky");
			return InteractionResult.FAIL;
		}
		Vec3 ahead = player.position().add(Vec3.directionFromRotation(0.0F, player.getYRot()).scale(LAND_AHEAD));
		BlockPos land = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(ahead));
		if (!level.canSeeSky(player.blockPosition().above()) || !level.canSeeSky(land)) {
			say(player, "no_sky");
			return InteractionResult.FAIL;
		}
		// the one it had goes back up (RigHeavyFrame's own tick sees it isn't theirs any more)
		UUID old = player.getAttached(FRAME);
		if (old != null && level.getEntity(old) instanceof RigHeavyFrame frame) {
			frame.ejectPassengers();
			frame.discard();
		}
		RigHeavyFrame frame = TYPE.create(level, EntitySpawnReason.TRIGGERED);
		if (frame == null) {
			return InteractionResult.FAIL;
		}
		int top = Math.min(level.getMaxY() - 8, land.getY() + FALL_FROM);
		frame.snapTo(land.getX() + 0.5, top, land.getZ() + 0.5, player.getYRot() + 180.0F, 0.0F);
		frame.own(player);
		frame.drop();
		level.addFreshEntity(frame);
		player.setAttached(FRAME, frame.getUUID());
		if (!player.isCreative()) {
			beacon.shrink(1);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.0F, 0.6F);
		level.sendParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 1.5, player.getZ(), 20, 0.1, 3.0, 0.1, 0.05);
		say(player, "called");
		return InteractionResult.SUCCESS;
	}

	public static final class BeaconItem extends Item {
		BeaconItem(Properties properties) {
			super(properties);
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			if (player instanceof ServerPlayer server) {
				return light(server, player.getItemInHand(hand));
			}
			return InteractionResult.SUCCESS;
		}

		@Override
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			builder.accept(Component.translatable("item.jaymospowers.frame_beacon.hint").withStyle(ChatFormatting.DARK_GRAY));
		}
	}

	// ---- the stores and the hatch (Rig menu picks) ---------------------------------------------------------------------

	/** The frame of {@code player}'s within reach (piloted, or standing near), or null. */
	static @Nullable RigHeavyFrame near(ServerPlayer player) {
		RigHeavyFrame frame = piloting(player);
		if (frame != null) {
			return frame;
		}
		UUID id = player.getAttached(FRAME);
		Entity e = id == null ? null : player.level().getEntity(id);
		return e instanceof RigHeavyFrame f && f.isAlive() && f.distanceTo(player) <= MEND_NEAR ? f : null;
	}

	/** Its stores called down: a pod of spare plate that mends it, paid in iron. */
	static void mend(ServerPlayer player) {
		RigHeavyFrame frame = near(player);
		if (frame == null) {
			say(player, "no_frame");
			return;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		if (now < MEND_READY.getOrDefault(player.getUUID(), 0L)) {
			say(player, "stores_coming");
			return;
		}
		if (frame.getHealth() >= frame.getMaxHealth()) {
			say(player, "whole");
			return;
		}
		if (!RigArmory.take(player, s -> s.is(Items.IRON_INGOT), MEND_IRON)) {
			say(player, "no_iron", MEND_IRON);
			return;
		}
		MEND_READY.put(player.getUUID(), now + MEND_COOLDOWN);
		say(player, "stores");
		RigActives.later(player, MEND_FALL, () -> {
			if (!frame.isAlive()) {
				return;
			}
			Vec3 at = frame.position().add(Vec3.directionFromRotation(0.0F, frame.getYRot() - 90.0F).scale(frame.getBbWidth()));
			for (int i = 0; i < 20; i++) {
				level.sendParticles(ParticleTypes.FLAME, at.x, at.y + i * 1.5, at.z, 2, 0.1, 0.4, 0.1, 0.0);
			}
			level.sendParticles(ParticleTypes.CLOUD, at.x, at.y + 0.3, at.z, 20, 0.6, 0.2, 0.6, 0.08);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 1.0F, 0.6F);
			level.playSound(null, frame.getX(), frame.getY(), frame.getZ(), SoundEvents.ANVIL_USE, SoundSource.PLAYERS, 1.0F, 0.8F);
			frame.heal(MEND_HEAL);
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, frame.getX(), frame.getY() + frame.getBbHeight() * 0.6, frame.getZ(), 30, 1.0, 1.2, 1.0, 0.1);
		});
	}

	/** The hatch: out of the frame and clear. */
	static void eject(ServerPlayer player) {
		if (piloting(player) == null) {
			say(player, "no_frame");
			return;
		}
		RigHeavyFrame.eject(player);
	}

	static void forget(ServerPlayer player) {
		MEND_READY.remove(player.getUUID());
	}
}
