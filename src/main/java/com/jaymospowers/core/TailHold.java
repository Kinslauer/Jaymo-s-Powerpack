package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.fishing.LiveFish;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-13): "You should be able to grab foxes racoons or any animal carrying something by the tail or hang them
 * upside down, and a left mouse click shakes them to drop it. you can also hold left mouse to kill it, so you can stop fish
 * flopping and humanely kill small game. a tool in the off hand could help speed up the process offscreen".
 * <p>
 * F + a tap of attack at a small wild animal ({@link #takes}: no bigger than {@link #MAX_WIDTH} by {@link #MAX_HEIGHT}, not
 * tamed, not a monster, not after anyone) takes it by the tail, or the hind legs, and hangs it upside down from the right
 * hand ({@link Carry#grabByTail}, {@link Carry#PART}'s hand, as a live fish is held). Hung there it can't reach you, so it
 * doesn't bite or squirm free ({@code CarryTemper}). Right click lets it go and sneak + right click throws it, as with
 * anything carried.
 * <p>
 * With an animal or a live fish hung so, attack is this hold's ({@link Press}, sent by {@code TailHoldClient}): a click
 * (let go within {@link #TAP_TICKS}) shakes it, and whatever it holds in its mouth or hands falls out ({@link #shake}: a
 * fox's catch, a raccoon's loot); held, it struggles ({@link #WRING}) and after {@link #KILL_TICKS} it's killed quickly
 * ({@link #kill}), or after {@link #KILL_TICKS_TOOL} with a blade or a tool in the off hand. A fish killed so is
 * {@link LiveFish#whack}'s.
 */
public final class TailHold {
	// ---- tuning ----
	/** Taken by the tail: no wider or taller than this standing (blocks). */
	static final float MAX_WIDTH = 0.8F, MAX_HEIGHT = 1.0F;
	/** How far (hitbox to hitbox, blocks) an animal is reached for, and along the crosshair (eye to its box). */
	public static final double GRAB_GAP = 1.5, AIM_REACH = 3.5, AIM_SLACK = 0.25;
	/** Nothing aimed at: the nearest one within this many degrees of the look is taken. */
	static final double GRAB_CONE = 35.0;
	/** Attack let go within this many ticks of the press is a click (a shake). */
	public static final int TAP_TICKS = 6;
	/** Attack held this long (ticks) kills it by hand, or this long with a blade or a tool in the off hand. */
	public static final int KILL_TICKS = 40, KILL_TICKS_TOOL = 14;
	/** While the kill is held it cries out this often (ticks). */
	static final int CRY_EVERY = 12;
	/** What falls out of a shaken animal leaves it this fast (blocks a tick), down and a little ahead. */
	static final double DROP_SPEED = 0.15;

	/**
	 * On a hung animal or fish while its holder holds attack (synced to everyone, who draw it struggling harder): the game
	 * time the kill lands. Never saved.
	 */
	public static final AttachmentType<Long> WRING = AttachmentRegistry.create(JaymosPowers.id("tail_wring"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

	/** On a hung animal or fish: the game time it was last shaken (synced, so everyone sees the shake). Never saved. */
	public static final AttachmentType<Long> SHAKEN = AttachmentRegistry.create(JaymosPowers.id("tail_shaken"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	/** How long a shake shows (ticks). */
	public static final int SHAKE_TICKS = 10;

	/** Client → server: attack pressed ({@code down}) or let go, with something hung from the hand. */
	public record Press(boolean down) implements CustomPacketPayload {
		public static final Type<Press> TYPE = new Type<>(JaymosPowers.id("tail_press"));
		public static final StreamCodec<ByteBuf, Press> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Press::down, Press::new);

		@Override
		public Type<Press> type() {
			return TYPE;
		}
	}

	/** Each holder's press of attack: since when (game time), and what it's on. */
	private record Held(long since, Entity on) {
	}

	private static final Map<UUID, Held> PRESSED = new HashMap<>();
	/**
	 * Hung animals and whether each could pick things up before: hung, it can't (so a fox doesn't snap up what it was just
	 * shaken out of), and it's given back the moment it's let go.
	 */
	private static final Map<Mob, Boolean> LOOT = new HashMap<>();

	private TailHold() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Press.TYPE, Press.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Press.TYPE, (payload, context) -> press(context.player(), payload.down()));
		ServerTickEvents.END_SERVER_TICK.register(TailHold::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> release(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			PRESSED.clear();
			// (before the worlds are saved, so no animal is saved unable to pick things up)
			LOOT.forEach(Mob::setCanPickUpLoot);
			LOOT.clear();
		});
	}

	/** {@code animal} has just been hung by the tail ({@link Carry#grabByTail}): it lets go of no loot, and takes none, while hung. */
	static void hang(Entity animal) {
		if (animal instanceof Mob mob && !LOOT.containsKey(mob)) {
			LOOT.put(mob, mob.canPickUpLoot());
			mob.setCanPickUpLoot(false);
		}
	}

	/** A small wild animal that can be taken by the tail (either side). */
	public static boolean takes(@Nullable Entity entity) {
		if (!(entity instanceof Animal animal) || !animal.isAlive() || entity instanceof Enemy || LiveFish.isFish(entity)) {
			return false;
		}
		if (animal instanceof TamableAnimal tame && tame.isTame()) {
			// a pet is lifted in your arms as ever, never hung up by the tail
			return false;
		}
		if (animal.getTarget() != null) {
			// one going for someone is shoved off, not grabbed
			return false;
		}
		var size = entity.getType().getDimensions();
		return size.width() <= MAX_WIDTH && size.height() <= MAX_HEIGHT;
	}

	/** Whether {@code entity} hangs by its tail from someone's hand: an animal held in {@link Carry#PART}'s hand (either side). */
	public static boolean hung(@Nullable Entity entity) {
		if (!(entity instanceof Animal) || LiveFish.isFish(entity)) {
			return false;
		}
		LivingEntity holder = Carry.holderOf(entity);
		Carry.Carrying hold = holder == null ? null : holder.getAttached(Carry.CARRYING);
		return hold != null && hold.target() == entity.getId() && hold.hold() == Carry.PART;
	}

	/** What {@code holder} has hanging from the hand that attack is this hold's for: a hung animal or a live fish (either side). */
	public static @Nullable Entity hanging(LivingEntity holder) {
		Carry.Carrying hold = holder.getAttached(Carry.CARRYING);
		Entity held = hold == null || hold.hold() != Carry.PART ? null : holder.level().getEntity(hold.target());
		return held != null && held.isAlive() && (LiveFish.isFish(held) || held instanceof Animal) ? held : null;
	}

	/**
	 * The animal {@code player} would take: the first one along the crosshair within {@link #AIM_REACH} (its box widened by
	 * {@link #AIM_SLACK}), else the nearest one in front within {@link #GRAB_CONE} degrees and {@link #GRAB_GAP}.
	 */
	static @Nullable Entity inReach(ServerPlayer player) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F);
		AABB around = player.getBoundingBox().inflate(AIM_REACH + 1.0);
		Entity aimed = null, near = null;
		double aimedAt = Double.MAX_VALUE, nearAt = Double.MAX_VALUE;
		for (Entity animal : player.level().getEntities(player, around, e -> takes(e) && !Carry.isCarried(e))) {
			AABB box = animal.getBoundingBox().inflate(AIM_SLACK);
			var hit = box.clip(eye, eye.add(look.scale(AIM_REACH)));
			if (hit.isPresent() || box.contains(eye)) {
				double d = hit.map(h -> h.distanceToSqr(eye)).orElse(0.0);
				if (d < aimedAt && player.hasLineOfSight(animal)) {
					aimedAt = d;
					aimed = animal;
				}
				continue;
			}
			Vec3 to = animal.getBoundingBox().getCenter().subtract(eye);
			double d = to.lengthSqr();
			if (d > 1.0E-4 && d < nearAt && Carry.liftGap(player, animal) <= GRAB_GAP
				&& to.normalize().dot(look) >= Math.cos(Math.toRadians(GRAB_CONE)) && player.hasLineOfSight(animal)) {
				nearAt = d;
				near = animal;
			}
		}
		return aimed != null ? aimed : near;
	}

	/** How long {@code player} holds attack to kill what hangs from their hand: quicker with a blade or a tool in the off hand. */
	public static int killTicks(LivingEntity player) {
		return tool(player.getOffhandItem()) ? KILL_TICKS_TOOL : KILL_TICKS;
	}

	/** A blade, an axe, a pick or the like (anything made to cut or strike with). */
	public static boolean tool(ItemStack stack) {
		return !stack.isEmpty() && (stack.has(DataComponents.WEAPON) || stack.has(DataComponents.TOOL));
	}

	private static void press(ServerPlayer player, boolean down) {
		Entity held = hanging(player);
		if (!down) {
			Held was = PRESSED.remove(player.getUUID());
			if (was != null) {
				was.on().removeAttached(WRING);
				if (held == was.on() && player.level().getGameTime() - was.since() <= TAP_TICKS) {
					shake(player, held);
				}
			}
			return;
		}
		if (held == null || PRESSED.containsKey(player.getUUID())) {
			return;
		}
		long now = player.level().getGameTime();
		PRESSED.put(player.getUUID(), new Held(now, held));
		held.setAttached(WRING, now + killTicks(player));
	}

	private static void release(UUID id) {
		Held was = PRESSED.remove(id);
		if (was != null) {
			was.on().removeAttached(WRING);
		}
	}

	/**
	 * A click: {@code player} shakes what hangs from their hand, and whatever an animal holds in its mouth or its hands
	 * (a fox's catch, a raccoon's loot, an allay's find) falls out in front of them.
	 */
	public static void shake(ServerPlayer player, Entity held) {
		ServerLevel level = player.level();
		player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		held.setAttached(SHAKEN, level.getGameTime());
		level.playSound(null, held.getX(), player.getY() + 0.8, held.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.8F, 1.3F);
		if (!(held instanceof Mob mob)) {
			return;
		}
		boolean dropped = false;
		Vec3 look = player.getViewVector(1.0F);
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
			ItemStack stack = mob.getItemBySlot(slot);
			if (stack.isEmpty()) {
				continue;
			}
			mob.setItemSlot(slot, ItemStack.EMPTY);
			ItemEntity item = new ItemEntity(level, player.getX() + look.x * 0.5, player.getY() + 0.5, player.getZ() + look.z * 0.5, stack);
			item.setDeltaMovement(look.x * DROP_SPEED, -DROP_SPEED * 0.5, look.z * DROP_SPEED);
			item.setPickUpDelay(10);
			level.addFreshEntity(item);
			dropped = true;
		}
		if (dropped) {
			level.playSound(null, held.getX(), player.getY() + 0.5, held.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.6F, 0.7F);
		}
		mob.playAmbientSound();
	}

	/**
	 * Attack held through: a quick end, its neck wrung (a fish's head knocked, {@link LiveFish#whack}). It dies as anything
	 * killed by {@code player} does, by just enough to kill it, so it's left whole: its corpse lies at their feet.
	 */
	public static void kill(ServerPlayer player, Entity held) {
		if (LiveFish.isFish(held)) {
			LiveFish.whack(player);
			return;
		}
		if (!(held instanceof LivingEntity animal) || Carry.inArms(player) != held) {
			return;
		}
		ServerLevel level = player.level();
		player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		level.playSound(null, animal.getX(), player.getY() + 0.8, animal.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.6F, 1.6F);
		Carry.putBack(player);
		animal.hurtServer(level, player.damageSources().playerAttack(player), animal.getHealth() + animal.getAbsorptionAmount() + 1.0F);
		if (animal.isAlive()) {
			animal.kill(level);
		}
	}

	private static void tick(MinecraftServer server) {
		if (!LOOT.isEmpty()) {
			for (Iterator<Map.Entry<Mob, Boolean>> it = LOOT.entrySet().iterator(); it.hasNext();) {
				Map.Entry<Mob, Boolean> e = it.next();
				if (e.getKey().isRemoved() || !hung(e.getKey())) {
					e.getKey().setCanPickUpLoot(e.getValue());
					it.remove();
				}
			}
		}
		if (PRESSED.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Held>> it = PRESSED.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Held> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Held held = e.getValue();
			if (player == null || !player.isAlive() || held.on().isRemoved() || !held.on().isAlive() || hanging(player) != held.on()) {
				it.remove();
				held.on().removeAttached(WRING);
				continue;
			}
			long now = player.level().getGameTime();
			long ticks = now - held.since();
			if (ticks >= killTicks(player)) {
				it.remove();
				held.on().removeAttached(WRING);
				kill(player, held.on());
				continue;
			}
			// the kill's end moves with the off hand (a knife taken up halfway)
			long until = held.since() + killTicks(player);
			Long was = held.on().getAttached(WRING);
			if (was == null || was != until) {
				held.on().setAttached(WRING, until);
			}
			if (ticks > TAP_TICKS && ticks % CRY_EVERY == 0 && held.on() instanceof Mob mob) {
				mob.playAmbientSound();
			}
		}
	}
}
