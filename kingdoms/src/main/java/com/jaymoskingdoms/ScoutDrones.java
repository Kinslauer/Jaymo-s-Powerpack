package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.stealth.Senses;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Who the realms' scout drones ({@link ScoutDrone}) are sent after, and what comes of it (Andy's pick, 2026-12-29).
 * <ul>
 * <li>A realm at war sends one after a stranger who crosses its border: anybody not of its side, nor of a realm it has a
 * treaty with. Only over open ground, one at a time, and not again for {@link #AGAIN} ticks.</li>
 * <li>Once it has had a good look, the realm's guards near them come to see for themselves. If they are of the other side
 * in the war, the seat's bell rings the alarm too.</li>
 * <li>One brought down whole leaves its core, which says who sent it. Use the core to throw it back: it picks itself up and
 * flies home with the warning, and that realm sends no more after you for {@link #WARNED_TICKS} ticks.</li>
 * </ul>
 */
public final class ScoutDrones {
	/** How often borders are looked at (ticks), how long they must be over it first, and the wait before another. */
	static final int EVERY = 20, OVER_TICKS = 100;
	static final long AGAIN = 20 * 60 * 10;
	/** A realm that got its drone back leaves whoever threw it alone this long (three days). */
	static final long WARNED_TICKS = 24000L * 3;
	/** How far off it comes from (blocks), and how high. */
	static final double FROM = 30.0;
	/** The guards this near what it saw come and look, this many at most; told again every this many ticks it still sees them. */
	static final double GUARDS = 56.0;
	static final int GUARDS_MOST = 4, WORD_EVERY = 200;
	/** How hard the core is thrown (blocks a tick). */
	static final double THROW = 0.9;
	/** Sent by the east of the Spared ({@code spared.SparedFoundry}), which is no realm of ours. */
	public static final int SPARED = -77;
	private static final String REALM = "scout_realm", SENDER = "scout_sender";

	public static EntityType<ScoutDrone> DRONE;
	public static Item CORE;

	/** On a player: the realms that have been warned off (by id), and until when (game time). Saved, kept through death. */
	static final AttachmentType<Map<String, Long>> WARNED = AttachmentRegistry.create(JaymosKingdoms.id("scouts_warned"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)).copyOnDeath());

	/** How long each player has been over a border, whose (its war side's head), the drone after them and when another may come. */
	private static final class Crossing {
		int head = -1;
		int over;
		@Nullable UUID drone;
		final Map<Integer, Long> next = new HashMap<>();
	}

	private static final Map<UUID, Crossing> CROSSINGS = new HashMap<>();

	private ScoutDrones() {
	}

	static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("scout_drone"));
		DRONE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<ScoutDrone>of(ScoutDrone::new, MobCategory.MISC)
			.noLootTable().noSave().sized(0.7F, 0.5F).clientTrackingRange(8).updateInterval(2).build(key));
		FabricDefaultAttributeRegistry.register(DRONE, ScoutDrone.createAttributes());
		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("scout_core"));
		CORE = Registry.register(BuiltInRegistries.ITEM, itemKey, new Core(new Item.Properties().setId(itemKey).stacksTo(1)));
		JaymosKingdoms.LOGGER.debug("scout drone attachment: {}", WARNED);
		ServerTickEvents.END_SERVER_TICK.register(ScoutDrones::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> CROSSINGS.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> CROSSINGS.clear());
	}

	// ---- the border --------------------------------------------------------------------------------------------------------

	/** The realm at war whose land {@code who} is on as a stranger to its side, or null. */
	static @Nullable Faction strange(ServerLevel level, ServerPlayer who) {
		MinecraftServer server = level.getServer();
		Faction land = Factions.at(server, level, who.blockPosition());
		if (land == null || !WarAlert.atWar(server, land)) {
			return null;
		}
		Faction head = Wars.warTop(server, land);
		Faction theirs = Factions.of(server, who.getUUID());
		if (theirs != null && (Wars.warTop(server, theirs).id() == head.id() || Treaties.any(server, theirs, land))) {
			return null;
		}
		return land;
	}

	/** Whether {@code who} is still on the land of whoever sent the drone ({@code realm}), as a stranger. */
	static boolean over(ServerLevel level, int realm, ServerPlayer who) {
		if (realm == SPARED) {
			return com.jaymoskingdoms.spared.SparedFoundry.follows(who);
		}
		Faction land = strange(level, who), from = Factions.get(level.getServer(), realm);
		return land != null && from != null && Wars.warTop(level.getServer(), land).id() == Wars.warTop(level.getServer(), from).id();
	}

	/** Whether {@code realm} has had a drone thrown back by {@code who} and still minds it. */
	public static boolean warned(ServerPlayer who, int realm) {
		return who.getAttachedOrElse(WARNED, Map.of()).getOrDefault(Integer.toString(realm), 0L) > Factions.level(who.level().getServer()).getGameTime();
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		if (WarData.wars(server).isEmpty()) {
			CROSSINGS.values().forEach(c -> c.over = 0);
			return;
		}
		long now = level.getGameTime();
		for (ServerPlayer who : level.players()) {
			if (!who.isAlive() || who.isSpectator() || who.isCreative()) {
				continue;
			}
			Crossing c = CROSSINGS.computeIfAbsent(who.getUUID(), id -> new Crossing());
			Faction land = strange(level, who);
			if (land == null) {
				c.over = 0;
				c.head = -1;
				continue;
			}
			int head = Wars.warTop(server, land).id();
			if (head != c.head) {
				c.head = head;
				c.over = 0;
			}
			c.over += EVERY;
			if (c.over < OVER_TICKS || now < c.next.getOrDefault(head, 0L) || warned(who, head) || !level.canSeeSky(who.blockPosition().above())
				|| c.drone != null && level.getEntity(c.drone) != null) {
				continue;
			}
			ScoutDrone drone = send(level, land, who);
			if (drone != null) {
				c.drone = drone.getUUID();
				c.next.put(head, now + AGAIN);
			}
		}
	}

	/** {@code land}'s realm sends one after {@code who}, in from out of their sight. Null if there's no way in just now. */
	static @Nullable ScoutDrone send(ServerLevel level, Faction land, ServerPlayer who) {
		Vec3 from = OutOfView.spot(level, who.position(), FROM, 16.0, 10, 8, 12);
		return from == null ? null : loose(level, from, Wars.warTop(level.getServer(), land), who.getUUID());
	}

	/** One of {@code realm}'s, at {@code at}, after {@code prey}. */
	static @Nullable ScoutDrone loose(ServerLevel level, Vec3 at, Faction realm, @Nullable UUID prey) {
		return loose(level, at, realm.id(), realm.name(), prey);
	}

	/** One of the Spared's, at {@code at}, after {@code prey}. */
	public static @Nullable ScoutDrone spared(ServerLevel level, Vec3 at, @Nullable UUID prey) {
		return loose(level, at, SPARED, Component.translatable("entity.jaymoskingdoms.spared_drone").getString(), prey);
	}

	private static @Nullable ScoutDrone loose(ServerLevel level, Vec3 at, int realm, String sender, @Nullable UUID prey) {
		ScoutDrone drone = DRONE.create(level, EntitySpawnReason.TRIGGERED);
		if (drone == null) {
			return null;
		}
		drone.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		drone.realm = realm;
		drone.sender = sender;
		drone.prey = prey;
		level.addFreshEntity(drone);
		return drone;
	}

	// ---- what it sees ------------------------------------------------------------------------------------------------------

	/** It has had a good look at {@code who}: word goes out, and the bell rings if they are of the other side. */
	static void saw(ServerLevel level, ScoutDrone drone, ServerPlayer who) {
		level.playSound(null, drone.getX(), drone.getY(), drone.getZ(), SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.NEUTRAL, 1.0F, 1.6F);
		if (drone.realm == SPARED) {
			com.jaymoskingdoms.spared.SparedFoundry.saw(level, who);
			return;
		}
		MinecraftServer server = level.getServer();
		Faction land = Factions.at(server, level, who.blockPosition()), theirs = Factions.of(server, who.getUUID());
		if (land != null && theirs != null && level.isPositionEntityTicking(land.seat())
			&& Wars.enemies(server, Wars.warTop(server, theirs).id(), Wars.warTop(server, land).id())) {
			WarAlert.sighted(level, land, who.blockPosition(), level.getGameTime());
		}
		word(level, drone, who);
	}

	/** The guards near {@code who}, of the side that sent {@code drone}, go and look where it sees them. */
	static void word(ServerLevel level, ScoutDrone drone, ServerPlayer who) {
		MinecraftServer server = level.getServer();
		Faction from = Factions.get(server, drone.realm);
		if (from == null) {
			return;
		}
		int head = Wars.warTop(server, from).id(), told = 0;
		List<PathfinderMob> guards = level.getEntitiesOfClass(PathfinderMob.class, who.getBoundingBox().inflate(GUARDS, 24.0, GUARDS), Quips::guard);
		guards.sort(java.util.Comparator.comparingDouble(g -> g.distanceToSqr(who)));
		for (PathfinderMob guard : guards) {
			Faction serves = guard instanceof Worker w && w.factionId() >= 0 ? Factions.get(server, w.factionId()) : null;
			if (serves != null && Wars.warTop(server, serves).id() == head && Senses.lure(guard, who.position(), who.getUUID(), Senses.LOST_LURE)
				&& ++told >= GUARDS_MOST) {
				return;
			}
		}
	}

	// ---- its core ----------------------------------------------------------------------------------------------------------

	/** The core of a drone {@code realm} sent (its name then: {@code sender}). */
	static ItemStack core(int realm, String sender) {
		ItemStack stack = new ItemStack(CORE);
		CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
			tag.putInt(REALM, realm);
			tag.putString(SENDER, sender);
		});
		return stack;
	}

	private static CompoundTag tag(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data == null ? new CompoundTag() : data.copyTag();
	}

	/** Whoever sent the drone {@code core} came out of: the realm's id, or -1. */
	static int realm(ItemStack core) {
		return tag(core).getIntOr(REALM, -1);
	}

	/** {@code who} throws {@code core} back: it rights itself, goes home, and its realm lets them be a while. Null if it won't fly. */
	static @Nullable ScoutDrone throwBack(ServerLevel level, ServerPlayer who, ItemStack core) {
		boolean spared = realm(core) == SPARED;
		Faction from = spared ? null : Factions.get(level.getServer(), realm(core));
		if (spared ? !com.jaymoskingdoms.spared.Spared.in(level) : from == null || from.fallen() || level != Factions.level(level.getServer())) {
			return null;
		}
		Vec3 look = who.getLookAngle();
		Vec3 at = who.getEyePosition().add(look.scale(0.8)).add(0.0, -0.3, 0.0);
		ScoutDrone drone = from == null ? spared(level, at, null) : loose(level, at, from, null);
		if (drone == null) {
			return null;
		}
		drone.setDeltaMovement(look.scale(THROW).add(0.0, 0.15, 0.0));
		drone.goHome();
		Map<String, Long> warned = new HashMap<>(who.getAttachedOrElse(WARNED, Map.of()));
		long now = level.getGameTime();
		warned.values().removeIf(until -> until <= now);
		warned.put(Integer.toString(from == null ? SPARED : Wars.warTop(level.getServer(), from).id()), now + WARNED_TICKS);
		who.setAttached(WARNED, Map.copyOf(warned));
		level.playSound(null, who.getX(), who.getY(), who.getZ(), SoundEvents.COPPER_BULB_TURN_ON, SoundSource.PLAYERS, 1.0F, 1.2F);
		return drone;
	}

	/** The core in the hand: it says who sent it, and using it throws it back at them. */
	static final class Core extends Item {
		Core(Properties properties) {
			super(properties);
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer who)) {
				return InteractionResult.SUCCESS;
			}
			ItemStack held = player.getItemInHand(hand);
			if (throwBack(server, who, held) == null) {
				who.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.scout_core.dead").withStyle(ChatFormatting.GRAY));
				return InteractionResult.FAIL;
			}
			held.consume(1, player);
			return InteractionResult.SUCCESS_SERVER;
		}

		@Override
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			String sender = tag(stack).getStringOr(SENDER, "");
			if (!sender.isEmpty()) {
				builder.accept(Component.translatable("item.jaymoskingdoms.scout_core.from", sender).withStyle(ChatFormatting.GOLD));
				builder.accept(Component.translatable("item.jaymoskingdoms.scout_core.throw").withStyle(ChatFormatting.GRAY));
			}
			super.appendHoverText(stack, context, display, builder, flag);
		}
	}
}
