package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.MobCombat;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Floggings are done with a whip (Andy, 2026-12-19: "the floggings should be done with a whip, not the guard's polearm";
 * his picks w1 to w4 on the jail and guards page).
 * <ul>
 * <li><b>The court's whip</b> (w1): a leather whip hangs in a frame on the guard-room wall by the key hook. The jailer
 * takes it down for a flogging and hangs it back after. Guards still never carry a whip otherwise ({@link Arsenal#BARRED}).</li>
 * <li><b>Every flogging</b> (w2): the court's lashes ({@link Hearings}), a noble tyrant's flogging for a lie
 * ({@link NobleTyrants}) and guards flogging a crook ({@link Arrests}). Away from the court's wall, the flogger takes a
 * whip from the realm's stores and puts it back after: in hand only while the flogging lasts.</li>
 * <li><b>A lash</b> (w3): the arm right over (Better Combat's overhead slam, where it's loaded), a sharp crack (a CC0
 * recording, "Whip crack 2" by Joseph Sardin, BigSoundBank), and the one flogged flinches. The pace is the flogging's own.</li>
 * <li><b>Loot</b> (w4): it's a real leather whip. One gone from the frame (taken, dropped with a flogger who fell) is
 * bought again from the tanner: it's back on the wall the next morning.</li>
 * </ul>
 */
public final class CourtWhips {
	/** Powers' leather whip (by id: no compile dependency on Powers). */
	static final String WHIP = "jaymospowers:leather_whip";
	/** A flogger who has lashed no one for this long puts the whip back anyway (ticks). */
	static final long PUT_BACK_AFTER = 20L * 30;
	/** The overhead lash, stretched over this many ticks. */
	static final int LASH_TICKS = 12;
	/** The crack (sounds {@code jaymoskingdoms:whip_crack}). */
	static final Identifier CRACK_ID = JaymosKingdoms.id("whip_crack");
	static final Holder<SoundEvent> CRACK = Registry.registerForHolder(BuiltInRegistries.SOUND_EVENT, CRACK_ID, SoundEvent.createVariableRangeEvent(CRACK_ID));

	/** On the Overworld: each realm's court whip, by faction id: -1 hung on its wall, else the day it was found gone. Saved. */
	static final AttachmentType<Map<String, Long>> HUNG = AttachmentRegistry.create(JaymosKingdoms.id("court_whips"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	/** A flogger's whip in hand: what the hand held before, the frame it came off (null: the stores), the last lash. */
	private static final class Taken {
		final ItemStack before;
		final @Nullable BlockPos frame;
		long last;

		Taken(ItemStack before, @Nullable BlockPos frame, long last) {
			this.before = before;
			this.frame = frame;
			this.last = last;
		}
	}

	private static final Map<UUID, Taken> TAKEN = new HashMap<>();

	private CourtWhips() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(CourtWhips::tick);
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Mob m && TAKEN.containsKey(m.getUUID())) {
				putBack(level, m);
			}
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			// (a flogger saved mid-flogging: the whip isn't theirs to keep, w3/w4)
			if (entity instanceof Mob m && !TAKEN.containsKey(m.getUUID()) && whip(m.getMainHandItem())) {
				m.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> TAKEN.remove(entity.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (UUID id : List.copyOf(TAKEN.keySet())) {
				for (ServerLevel level : server.getAllLevels()) {
					if (level.getEntity(id) instanceof Mob m) {
						putBack(level, m);
					}
				}
			}
			TAKEN.clear();
		});
	}

	/** A new whip, or null if Powers (which has it) isn't loaded. */
	static @Nullable ItemStack fresh() {
		Identifier id = Identifier.tryParse(WHIP);
		Item item = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
		return item == null ? null : new ItemStack(item);
	}

	static boolean whip(ItemStack stack) {
		return !stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(WHIP);
	}

	/** From {@code McaEquipmentMixin}: MCA doesn't arm a flogger with his sword while the whip is in his hand. */
	public static boolean keeps(LivingEntity mob, EquipmentSlot slot) {
		return slot == EquipmentSlot.MAINHAND && TAKEN.containsKey(mob.getUUID());
	}

	// ---- the frame on the guard-room wall (w1, w4) -------------------------------------------------------------------

	private static @Nullable ItemFrame frame(ServerLevel level, BlockPos spot) {
		List<ItemFrame> frames = level.getEntitiesOfClass(ItemFrame.class, new AABB(spot).inflate(0.2), f -> f.isAlive());
		return frames.isEmpty() ? null : frames.getFirst();
	}

	/**
	 * (From {@link Gaols}' sweep, someone near) {@code g}'s whip on its wall: hung the first time, found gone and noted, and
	 * a new one bought the morning after it went.
	 */
	static void keep(ServerLevel level, Gaols.Gaol g, long day, long time) {
		BlockPos spot = g.whipSpot();
		if (g.pit() || !level.isLoaded(spot)) {
			return;
		}
		Map<String, Long> all = level.getAttachedOrElse(HUNG, Map.of());
		String key = Integer.toString(g.realm());
		Long state = all.get(key);
		ItemFrame frame = frame(level, spot);
		boolean there = frame != null && whip(frame.getItem());
		if (state == null || state >= 0L && day > state && time >= Gaols.MORNING) {
			// the first time, or the tanner's new one: on the wall
			if (!there && hang(level, spot, frame)) {
				put(level, key, -1L);
			}
			return;
		}
		if (state < 0L && !there && !flogging(g.realm())) {
			// gone from the wall (taken, or dropped with a flogger who fell): the tanner's asked for another
			put(level, key, day);
		}
	}

	private static boolean hang(ServerLevel level, BlockPos spot, @Nullable ItemFrame frame) {
		ItemStack whip = fresh();
		if (whip == null) {
			return false;
		}
		if (frame == null) {
			frame = new ItemFrame(level, spot, Direction.SOUTH);
			if (!frame.survives()) {
				return false;
			}
			level.addFreshEntity(frame);
		}
		frame.setItem(whip, false);
		return true;
	}

	private static void put(ServerLevel level, String key, long state) {
		Map<String, Long> all = new HashMap<>(level.getAttachedOrElse(HUNG, Map.of()));
		all.put(key, state);
		level.setAttached(HUNG, Map.copyOf(all));
	}

	/** Whether a whip of realm {@code realm}'s court wall is in someone's hand right now. */
	private static boolean flogging(int realm) {
		return !REALM_OF.isEmpty() && REALM_OF.containsValue(realm);
	}

	/** Which realm's wall each taken court whip came off. */
	private static final Map<UUID, Integer> REALM_OF = new HashMap<>();

	// ---- in hand for a flogging (w2) ---------------------------------------------------------------------------------

	/**
	 * {@code flogger} takes a whip up for a flogging: off {@code g}'s wall if it hangs there (the court), else from the
	 * realm's stores. Already in hand, nothing changes. False if there's no whip to be had (Powers not loaded).
	 */
	static boolean take(ServerLevel level, Mob flogger, Gaols.@Nullable Gaol g) {
		Taken t = TAKEN.get(flogger.getUUID());
		if (t != null) {
			t.last = level.getGameTime();
			if (!whip(flogger.getMainHandItem())) {
				ItemStack again = fresh();
				if (again != null) {
					flogger.setItemSlot(EquipmentSlot.MAINHAND, again);
				}
			}
			return true;
		}
		ItemStack whip = null;
		BlockPos from = null;
		if (g != null && !g.pit()) {
			ItemFrame frame = frame(level, g.whipSpot());
			if (frame != null && whip(frame.getItem())) {
				whip = frame.getItem().copy();
				frame.setItem(ItemStack.EMPTY, false);
				from = g.whipSpot();
				REALM_OF.put(flogger.getUUID(), g.realm());
			}
		}
		if (whip == null) {
			whip = fresh();
		}
		if (whip == null) {
			return false;
		}
		TAKEN.put(flogger.getUUID(), new Taken(flogger.getMainHandItem().copy(), from, level.getGameTime()));
		flogger.setItemSlot(EquipmentSlot.MAINHAND, whip);
		return true;
	}

	/** The flogging's over: the whip back on the wall (or in the stores), and whatever the hand held before back in it. */
	static void putBack(ServerLevel level, Mob flogger) {
		Taken t = TAKEN.remove(flogger.getUUID());
		REALM_OF.remove(flogger.getUUID());
		if (t == null) {
			return;
		}
		ItemStack held = flogger.getMainHandItem();
		if (whip(held) && t.frame != null && level.isLoaded(t.frame)) {
			ItemFrame frame = frame(level, t.frame);
			if (frame != null && frame.getItem().isEmpty()) {
				frame.setItem(held.copy(), false);
			}
		}
		if (whip(held) || held.isEmpty()) {
			flogger.setItemSlot(EquipmentSlot.MAINHAND, t.before);
		}
	}

	private static void tick(MinecraftServer server) {
		if (TAKEN.isEmpty() || server.overworld().getGameTime() % 20L != 0L) {
			return;
		}
		long now = server.overworld().getGameTime();
		List<UUID> late = new java.util.ArrayList<>();
		for (Map.Entry<UUID, Taken> e : TAKEN.entrySet()) {
			if (now - e.getValue().last > PUT_BACK_AFTER) {
				late.add(e.getKey());
			}
		}
		for (UUID id : late) {
			boolean found = false;
			for (ServerLevel level : server.getAllLevels()) {
				if (level.getEntity(id) instanceof Mob m) {
					putBack(level, m);
					found = true;
					break;
				}
			}
			if (!found) {
				TAKEN.remove(id);
				REALM_OF.remove(id);
			}
		}
	}

	// ---- the lash (w3) -----------------------------------------------------------------------------------------------

	/**
	 * One lash from {@code by} (a whip in hand: see {@link #take}) at {@code body}: the arm right over, the crack, the
	 * flinch. The caller does the harm.
	 */
	static void lash(ServerLevel level, @Nullable LivingEntity by, LivingEntity body) {
		if (by != null) {
			if (by instanceof Mob mob) {
				mob.getLookControl().setLookAt(body, 30.0F, 30.0F);
			}
			if (!(by instanceof Mob mob) || !MobCombat.hitClip(mob, MobCombat.SLAM, LASH_TICKS)) {
				by.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			}
		}
		float pitch = 0.9F + level.getRandom().nextFloat() * 0.25F;
		level.playSound(null, body.getX(), body.getY() + body.getBbHeight() * 0.6, body.getZ(), CRACK, SoundSource.NEUTRAL, 1.2F, pitch);
	}

	/** After the harm of a lash: {@code body} flinches from it (Powers' hit flinch), even where the harm was spared. */
	static void flinch(LivingEntity body, @Nullable LivingEntity by) {
		PowersCompat.twitch(body, by);
	}
}
