package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Formations;
import com.jaymoskingdoms.player.skills.Presence;
import com.jaymoskingdoms.player.skills.TreeLocks;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The marshal's staff (Andy's pick c2, after Villager Legion's point-and-click orders; ideas only, our own item and
 * code): orders for your soldiers at a distance, given by pointing.
 * <ul>
 * <li><b>Picking.</b> Use it on one of yours (anyone who takes your orders, {@link Followers#takesOrders}) to add them to
 * those picked; sneak and use it on one to take them out. Sneak and use it at the sky to step through everyone of yours
 * near ({@link Followers#ALL_RANGE}), then each of your company's groups and kinds ({@link CompanyGroups}, as
 * {@link Company#heeds} reads them), then nobody. Those picked are named on the action bar and outlined on the holder's
 * screen alone ({@code client/MarshalStaffClient}).</li>
 * <li><b>Sending.</b> Use it on a block up to {@link #REACH} blocks off: those picked go there in the shape they stand
 * in (a loose cluster if none) and hold it, facing the way you looked ({@link Formations#sendTo}, PLACE's hold at the
 * staff's reach; far walks go in stages). Hold the use down and let go over another spot to face them toward it, or
 * sneak and use it on a block to turn those already sent toward it. While it's held, the holder sees where each will
 * stand.</li>
 * <li><b>Setting on.</b> Use it on a monster, or a foe your people may fight ({@link Formations#fair}): those picked go
 * for it ({@link Formations#setOn}).</li>
 * </ul>
 * The server looks again at every order (whose they are, how far, the Command lock). Who is picked is kept in memory
 * for each player and dropped when they leave or die.
 */
public final class MarshalStaff {
	/** How far the staff points (blocks; less on a server that shows fewer chunks), and how near a soldier must be to take its orders. */
	public static final double REACH = 96.0, COMMAND_RANGE = 128.0;
	/** Let go this far (blocks) from where the use began and they face toward that spot. */
	public static final double FACE_DRAG = 2.0;
	/** The most picked by hand, and the most outlined. */
	static final int MOST = 64;
	/** How often those picked are looked at for the holder's screen (ticks). */
	static final int EVERY = 10;
	/** What is picked: everyone near, a group of the company, those picked by hand, nobody. */
	static final int NEAR = 0, GROUP = 1, HAND = 2, NONE = 3;

	/** Where an order with the staff began: the spot pointed at and the way the player looked. */
	public record Press(Vec3 at, float yaw) {
	}

	/** Server → client: the picked (entity ids, for the outline and the ghost) and the shape they'd go in ({@link Formations#shapeFor}). */
	public record Picked(List<Integer> ids, int shape) implements CustomPacketPayload {
		public static final Type<Picked> TYPE = new Type<>(JaymosKingdoms.id("marshal_staff_picked"));
		public static final StreamCodec<ByteBuf, Picked> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(MOST)), Picked::ids, ByteBufCodecs.VAR_INT, Picked::shape, Picked::new);

		@Override
		public Type<Picked> type() {
			return TYPE;
		}
	}

	/** One player's pick. */
	private static final class Pick {
		int mode = NEAR;
		String group = "";
		final Set<UUID> hand = new LinkedHashSet<>();
	}

	public static Item STAFF;
	/** The press the local player's held use began with (the client's ghost reads it; set by the client's side of the use). */
	public static volatile @Nullable Press clientPress;

	private static final Map<UUID, Pick> PICKS = new HashMap<>();
	private static final Map<UUID, Press> PRESSED = new HashMap<>();
	/** The last pick sent to each player's screen, and who was holding the staff at the last look. */
	private static final Map<UUID, Integer> SENT = new HashMap<>();
	private static final Set<UUID> HOLDING = new HashSet<>();

	private MarshalStaff() {
	}

	static void register() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("marshal_staff"));
		STAFF = Registry.register(BuiltInRegistries.ITEM, key, new Staff(new Item.Properties().setId(key).stacksTo(1)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> output.insertAfter(Surveyor.ROD, STAFF));
		PayloadTypeRegistry.clientboundPlay().register(Picked.TYPE, Picked.CODEC);
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			// (a villager with the staff in hand: no talk or trade, the click picks them; anyone else goes on to the staff's
			// use, which points at them as it would from afar, or to their own use: mounting a horse)
			if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || !(entity instanceof Villager) || !player.getItemInHand(hand).is(STAFF)) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer sp) {
				entity(sp, entity, player.isSecondaryUseActive());
			}
			return InteractionResult.SUCCESS;
		});
		ServerTickEvents.END_SERVER_TICK.register(MarshalStaff::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.player.getUUID()));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				forget(player.getUUID());
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			PICKS.clear();
			PRESSED.clear();
			SENT.clear();
			HOLDING.clear();
		});
	}

	private static void forget(UUID id) {
		PICKS.remove(id);
		PRESSED.remove(id);
		SENT.remove(id);
		HOLDING.remove(id);
	}

	static final class Staff extends Item {
		Staff(Properties properties) {
			super(properties);
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			boolean sneak = player.isSecondaryUseActive();
			if (level.isClientSide()) {
				// (the client's side: the same look, so the ghost and the held use start with the server's)
				HitResult hit = aim(player, REACH);
				if (!sneak && hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
					clientPress = press(block, player);
					player.startUsingItem(hand);
					return InteractionResult.CONSUME;
				}
				return InteractionResult.SUCCESS;
			}
			if (!(player instanceof ServerPlayer sp)) {
				return InteractionResult.PASS;
			}
			return clicked(sp, hand, sneak);
		}

		@Override
		public ItemUseAnimation getUseAnimation(ItemStack stack) {
			return ItemUseAnimation.NONE;
		}

		@Override
		public int getUseDuration(ItemStack stack, LivingEntity user) {
			return 72000;
		}

		@Override
		public boolean releaseUsing(ItemStack stack, Level level, LivingEntity user, int remaining) {
			if (level.isClientSide()) {
				clientPress = null;
				return true;
			}
			return user instanceof ServerPlayer sp && release(sp);
		}
	}

	// ---- pointing ----------------------------------------------------------------------------------------------------

	/** What {@code player} points at within {@code reach}: a living creature on the line (not their mount), else the block, else a miss. */
	public static HitResult aim(Player player, double reach) {
		Vec3 eye = player.getEyePosition();
		HitResult block = player.pick(reach, 1.0F, false);
		Vec3 end = block.getType() != HitResult.Type.MISS ? block.getLocation() : eye.add(player.getViewVector(1.0F).scale(reach));
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end, player.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1.0),
			// (never their own horse, or anyone riding with them)
			e -> e instanceof LivingEntity l && l.isAlive() && !e.isSpectator() && e.getRootVehicle() != player.getRootVehicle(), eye.distanceToSqr(end));
		return hit != null ? hit : block;
	}

	/** The spot a block pointed at gives (the one against the face looked at, as PLACE takes it). */
	public static Vec3 spot(BlockHitResult block) {
		return Vec3.atBottomCenterOf(block.getBlockPos().relative(block.getDirection()));
	}

	private static Press press(BlockHitResult block, Player player) {
		return new Press(spot(block), player.getYRot());
	}

	/** How far the staff points on this server: {@link #REACH}, but never past the chunks it sends (so a look never loads one). */
	static double reach(MinecraftServer server) {
		return Math.min(REACH, Math.max(2, server.getPlayerList().getViewDistance() - 1) * 16.0);
	}

	private static InteractionResult clicked(ServerPlayer player, InteractionHand hand, boolean sneak) {
		HitResult hit = aim(player, reach(player.level().getServer()));
		if (hit instanceof EntityHitResult e) {
			entity(player, e.getEntity(), sneak);
			return InteractionResult.SUCCESS;
		}
		if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
			if (sneak) {
				face(player, spot(block));
				return InteractionResult.SUCCESS;
			}
			// (held: the order goes as the use is let go, facing toward where it's let go if that's elsewhere)
			PRESSED.put(player.getUUID(), press(block, player));
			player.startUsingItem(hand);
			return InteractionResult.CONSUME;
		}
		if (sneak) {
			cycle(player);
		} else {
			tell(player, Component.translatable("message.jaymoskingdoms.marshal_staff.too_far", (int)reach(player.level().getServer())), ChatFormatting.GRAY);
		}
		return InteractionResult.SUCCESS;
	}

	private static boolean release(ServerPlayer player) {
		Press press = PRESSED.remove(player.getUUID());
		if (press == null) {
			return false;
		}
		float yaw = press.yaw();
		HitResult hit = player.pick(reach(player.level().getServer()), 1.0F, false);
		if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
			Vec3 to = spot(block);
			if (to.subtract(press.at()).horizontalDistanceSqr() > FACE_DRAG * FACE_DRAG) {
				yaw = Formations.yawTo(press.at(), to);
			}
		}
		send(player, press.at(), yaw);
		return true;
	}

	/** The staff used on {@code e}: one of theirs picked (or, sneaking, unpicked), or a foe set upon. */
	private static void entity(ServerPlayer player, Entity e, boolean sneak) {
		if (e instanceof Villager v && Followers.takesOrders(v, player)) {
			Pick p = pick(player);
			List<Villager> now = members(player, p);
			if (sneak || p.mode == GROUP) {
				// (taking one out of a group, or adding one to it, makes the group a hand-picked few)
				p.hand.clear();
				for (Villager each : now) {
					p.hand.add(each.getUUID());
				}
			} else if (p.mode != HAND) {
				// (everyone near already has them: picking one starts a fresh pick)
				p.hand.clear();
			}
			if (sneak) {
				p.hand.remove(v.getUUID());
			} else if (p.hand.size() < MOST) {
				p.hand.add(v.getUUID());
			}
			p.mode = HAND;
			player.level().playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.5F, sneak ? 0.8F : 1.2F);
			show(player, p, members(player, p));
			return;
		}
		if (e instanceof LivingEntity foe && Formations.fair(player, foe)) {
			if (!TreeLocks.check(player, TreeLocks.Lock.ORDERS)) {
				return;
			}
			List<Villager> chosen = members(player, pick(player));
			if (chosen.isEmpty()) {
				tell(player, Component.translatable("message.jaymoskingdoms.marshal_staff.none"), ChatFormatting.GRAY);
				return;
			}
			int n = Formations.setOn(player, chosen, foe);
			tell(player, n > 0 ? Component.translatable("message.jaymoskingdoms.marshal_staff.set_on", n, foe.getDisplayName())
				: Component.translatable("message.jaymoskingdoms.marshal_staff.refused"), n > 0 ? ChatFormatting.GOLD : ChatFormatting.GRAY);
			return;
		}
		tell(player, e instanceof Villager v ? Component.translatable("message.jaymoskingdoms.marshal_staff.not_yours", v.getDisplayName())
			: Component.translatable("message.jaymoskingdoms.formation.no_mark"), ChatFormatting.GRAY);
	}

	/** Those picked go to {@code at}, facing {@code yaw}. */
	private static void send(ServerPlayer player, Vec3 at, float yaw) {
		if (!TreeLocks.check(player, TreeLocks.Lock.ORDERS)) {
			return;
		}
		Pick p = pick(player);
		List<Villager> chosen = members(player, p);
		if (chosen.isEmpty()) {
			tell(player, Component.translatable("message.jaymoskingdoms.marshal_staff.none"), ChatFormatting.GRAY);
			return;
		}
		int n = Formations.sendTo(player, chosen, at, yaw);
		if (n == 0) {
			tell(player, Component.translatable("message.jaymoskingdoms.marshal_staff.refused"), ChatFormatting.GRAY);
			return;
		}
		if (p.mode == NEAR) {
			// (those sent stay picked, though they're no longer near)
			p.hand.clear();
			for (Villager v : chosen) {
				p.hand.add(v.getUUID());
			}
			p.mode = HAND;
		}
		player.level().playSound(null, player.blockPosition(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.6F, 0.9F);
		sync(player, members(player, p));
	}

	/** Those picked who hold a place turn to face {@code toward}. */
	private static void face(ServerPlayer player, Vec3 toward) {
		if (!TreeLocks.check(player, TreeLocks.Lock.ORDERS)) {
			return;
		}
		List<Villager> chosen = members(player, pick(player));
		int n = chosen.isEmpty() ? 0 : Formations.faceTo(player, chosen, toward);
		tell(player, n > 0 ? Component.translatable("message.jaymoskingdoms.marshal_staff.facing", n)
			: Component.translatable("message.jaymoskingdoms.marshal_staff.not_held"), n > 0 ? ChatFormatting.GOLD : ChatFormatting.GRAY);
	}

	// ---- who is picked -----------------------------------------------------------------------------------------------

	private static Pick pick(ServerPlayer player) {
		return PICKS.computeIfAbsent(player.getUUID(), id -> new Pick());
	}

	/** Sneaking at the sky: everyone near, then each group, then nobody, then everyone near again. */
	private static void cycle(ServerPlayer player) {
		Pick p = pick(player);
		List<String> groups = groups(player);
		if (p.mode == GROUP) {
			int at = groups.indexOf(p.group) + 1;
			if (at < groups.size()) {
				p.group = groups.get(at);
			} else {
				p.mode = NONE;
			}
		} else if (p.mode == NEAR) {
			if (groups.isEmpty()) {
				p.mode = NONE;
			} else {
				p.mode = GROUP;
				p.group = groups.getFirst();
			}
		} else {
			p.mode = NEAR;
		}
		p.hand.clear();
		player.level().playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.5F, 1.0F);
		show(player, p, members(player, p));
	}

	/** {@code player}'s company's groups (named, then each kind their loaded soldiers make: "kind:bow"), as {@link Company#heeds} reads them. */
	private static List<String> groups(ServerPlayer player) {
		List<String> out = new ArrayList<>();
		for (Company.Group g : Company.roll(player.level().getServer(), player.getUUID().toString()).groups()) {
			out.add(g.name());
		}
		TreeSet<String> kinds = new TreeSet<>();
		for (Villager v : Company.LOADED.values()) {
			Company.Soldier s = v.getAttached(Company.SOLDIER);
			if (s != null && s.of(player) && v.isAlive()) {
				if (!s.group().isEmpty() && !out.contains(s.group())) {
					out.add(s.group());
				}
				kinds.add("kind:" + Company.kind(v).id());
			}
		}
		out.addAll(kinds);
		return out;
	}

	/** One of {@code player}'s who can be ordered with the staff: alive, grown, theirs, in this world and within {@link #COMMAND_RANGE}. */
	private static boolean mine(Villager v, ServerPlayer player) {
		return v.isAlive() && !v.isRemoved() && !v.isBaby() && v.level() == player.level() && v.distanceToSqr(player) <= COMMAND_RANGE * COMMAND_RANGE
			&& Followers.takesOrders(v, player);
	}

	/** Who {@code p} picks now (the server's own look: whose they are and how far), at most {@link #MOST}. */
	private static List<Villager> members(ServerPlayer player, Pick p) {
		ServerLevel level = player.level();
		List<Villager> out = new ArrayList<>();
		switch (p.mode) {
			case NEAR -> out.addAll(level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(Presence.reach(player, Followers.ALL_RANGE)),
				v -> mine(v, player)));
			case GROUP -> {
				for (Villager v : Company.LOADED.values()) {
					Company.Soldier s = v.getAttached(Company.SOLDIER);
					if (s != null && s.of(player) && mine(v, player)
						&& (p.group.startsWith("kind:") ? p.group.equals("kind:" + Company.kind(v).id()) : p.group.equals(s.group()))) {
						out.add(v);
					}
				}
			}
			case HAND -> {
				for (UUID id : p.hand) {
					if (level.getEntity(id) instanceof Villager v && mine(v, player)) {
						out.add(v);
					}
				}
			}
			default -> {
			}
		}
		return out.size() > MOST ? new ArrayList<>(out.subList(0, MOST)) : out;
	}

	/** Who is picked, on the action bar ("6 of the Ridge group"), and to the holder's screen. */
	private static void show(ServerPlayer player, Pick p, List<Villager> members) {
		int n = members.size();
		Component said;
		if (p.mode == NONE || n == 0 && p.mode == HAND) {
			said = Component.translatable("message.jaymoskingdoms.marshal_staff.none");
		} else if (p.mode == NEAR) {
			said = Component.translatable("message.jaymoskingdoms.marshal_staff.near", n);
		} else if (p.mode == GROUP) {
			said = p.group.startsWith("kind:") ? Component.translatable("message.jaymoskingdoms.marshal_staff.kind", n, Company.groupName(p.group))
				: Component.translatable("message.jaymoskingdoms.marshal_staff.group", n, p.group);
		} else {
			said = Component.translatable("message.jaymoskingdoms.marshal_staff.hand", n);
		}
		tell(player, said, n > 0 && p.mode != NONE ? ChatFormatting.GOLD : ChatFormatting.GRAY);
		sync(player, members);
	}

	private static void tell(ServerPlayer player, Component said, ChatFormatting style) {
		player.sendOverlayMessage(said.copy().withStyle(style));
	}

	/** Who is picked, to {@code player}'s screen, if it changed since the last word. */
	private static void sync(ServerPlayer player, List<Villager> members) {
		if (!ServerPlayNetworking.canSend(player, Picked.TYPE)) {
			return;
		}
		List<Integer> ids = new ArrayList<>();
		for (Villager v : members) {
			ids.add(v.getId());
		}
		int shape = Formations.shapeFor(members);
		int hash = Objects.hash(ids, shape);
		Integer was = SENT.put(player.getUUID(), hash);
		if (was == null || was != hash) {
			ServerPlayNetworking.send(player, new Picked(ids, shape));
		}
	}

	private static boolean holding(Player player) {
		return STAFF != null && (player.getMainHandItem().is(STAFF) || player.getOffhandItem().is(STAFF));
	}

	/** Every {@link #EVERY} ticks, for each player holding the staff: who is picked now, to their screen (named when it's first taken up). */
	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!holding(player) || !player.isAlive()) {
				HOLDING.remove(player.getUUID());
				if (!player.isUsingItem()) {
					PRESSED.remove(player.getUUID());
				}
				continue;
			}
			Pick p = pick(player);
			List<Villager> members = members(player, p);
			if (HOLDING.add(player.getUUID())) {
				show(player, p, members);
			} else {
				sync(player, members);
			}
		}
	}
}
