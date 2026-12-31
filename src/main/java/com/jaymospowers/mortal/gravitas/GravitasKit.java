package com.jaymospowers.mortal.gravitas;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.api.PowerKey;
import com.jaymospowers.core.HeavyBlood;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.Rested;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Tripped;
import com.jaymospowers.power.web.StarHost;
import com.jaymospowers.power.zfighter.solmere.SolmereArms;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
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
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The Gravitas moves of one born to the Solmeri blood (Andy's picks, 2026-12-24): no power will ever come to them
 * ({@code core.HeavyBlood}), and these are what they have in its place, on the ability keys where the moves anyone has
 * ({@code mortal.MortalKit}) would be. What the moves do is {@link GravitasActs}.
 * <ul>
 * <li><b>Eight slots</b> ({@link #SLOTS}): R, G, V and B, and Sneak with each. Which move sits in which is set on the Gravitas
 * page of the powers screen ({@link SetSlot}, and {@link DefaultSlots} puts them all back); a move just learned goes into the first
 * empty one.</li>
 * <li><b>Learned as you go</b>, the way a power's abilities come (Andy: "like powers do now"): Sonic Punch and Grab and Carry from the start, then
 * one more each time enough has been earned ({@link #LEARN_AT}), from time with the blood and from using the moves you have, at
 * the pace {@code core.Mastery} keeps. Only a move the gold has climbed far enough up the arm for can be learned
 * ({@link GravitasMove#reach}); what is earned before then waits.</li>
 * <li><b>A tenth as strong at first</b> (Andy: "they should start ten times weaker than default"): each move grows by landing it,
 * to full ({@link #FULL}) after {@link #FULL} landings at least {@link #SKILL_SPACING} ticks apart. Full is half of
 * Viltrumite's own strength (Andy's pick).</li>
 * <li><b>A lodestone's</b> ({@link Lodestones}, one in twenty of the blood): Polestar's kit ({@link LodeMove}) goes in the same slots,
 * known from birth; the first four start on Sneak with each key.</li>
 * </ul>
 * Only those born to the blood have them: a throne winner with Gravitas keeps their own power and none of these (Andy's pick),
 * and a Solmeri wearing the Xeno-Band has the band's power and none of these while it's on. Practised to the full, each has something
 * more ({@link #perfected}); a new one wakes in a fight ({@link Waking}).
 */
public final class GravitasKit {
	/** The slots: R, G, V, B, then Sneak with each. */
	public static final int SLOTS = 8;
	/** Points earned for having the {@code i}th move (in climb order); Sonic Punch and Grab and Carry are had at once. */
	public static final int[] LEARN_AT = {0, 0, 60, 270, 420, 600, 810, 1050};
	/** One point a minute of play with the blood; each lets this many practice points through, at most this many banked. */
	static final int TICKS_PER_POINT = 1200, PRACTICE_PER_POINT = 2, PRACTICE_BANK = 6;
	/** A move used counts as practice at most once in this many ticks. */
	static final int USE_SPACING = 600;
	/** Landings for full strength, and how far apart they count. */
	public static final int FULL = 100;
	static final int SKILL_SPACING = 200;
	/** A move's least strength, new. */
	public static final float LEAST = 0.1F;
	/** The moves known from the start. */
	private static final GravitasMove[] BORN = {GravitasMove.SONIC_PUNCH, GravitasMove.GRAB};
	/** Grab and Carry's strength in the hands of one without the blood, who never grows in it. */
	static final float PLAIN_GRAB = 0.25F;
	/** A lodestone's moves that start on Sneak with R, G, V and B. */
	private static final LodeMove[] LODE_FIRST = {LodeMove.PULL, LodeMove.REPEL, LodeMove.LIFT, LodeMove.FIELD};
	/** Kingdoms' early weakness of the Warrior-born and the Solmeri, on attack damage. */
	private static final Identifier GREEN = Identifier.fromNamespaceAndPath("jaymoskingdoms", "heritage_green");

	/**
	 * Points earned, each learned move's landings, and what sits in each slot ("" for nothing, a {@link LodeMove}'s id for a
	 * lodestone's); {@code lode}: a lodestone's moves have been put in the slots once (so one taken out stays out).
	 */
	public record Kit(int points, Map<String, Integer> skill, List<String> slots, boolean lode) {
		public static final Codec<Kit> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("points").forGetter(Kit::points),
			Codec.unboundedMap(Codec.STRING, Codec.INT).fieldOf("skill").forGetter(Kit::skill),
			Codec.STRING.listOf().fieldOf("slots").forGetter(Kit::slots),
			Codec.BOOL.optionalFieldOf("lode", false).forGetter(Kit::lode)).apply(i, Kit::new));
		public static final Kit NONE = new Kit(0, Map.of(), List.of(), false);

		public boolean knows(GravitasMove move) {
			return this.skill.containsKey(move.id());
		}

		public int learned() {
			return this.skill.size();
		}

		/** What sits in slot {@code slot}, or null. */
		public @Nullable GravitasMove slot(int slot) {
			return slot >= 0 && slot < this.slots.size() ? GravitasMove.byId(this.slots.get(slot)) : null;
		}

		/** The lodestone's move in slot {@code slot}, or null. */
		public @Nullable LodeMove lode(int slot) {
			return slot >= 0 && slot < this.slots.size() ? LodeMove.byId(this.slots.get(slot)) : null;
		}

		public float strength(GravitasMove move) {
			return LEAST + (1.0F - LEAST) * Mth.clamp(this.skill.getOrDefault(move.id(), 0) / (float)FULL, 0.0F, 1.0F);
		}
	}

	public static final AttachmentType<Kit> KIT = AttachmentRegistry.create(JaymosPowers.id("gravitas_kit"),
		builder -> builder.persistent(Kit.CODEC).copyOnDeath().syncWith(ByteBufCodecs.fromCodec(Kit.CODEC), AttachmentSyncPredicate.targetOnly()));

	/** What {@link #grown} was a second ago, told to its owner's client (attack damage and what weighs on it stay on the server). Not saved. */
	private static final AttachmentType<Float> GROWN = AttachmentRegistry.create(JaymosPowers.id("gravitas_grown"),
		builder -> builder.syncWith(ByteBufCodecs.FLOAT, AttachmentSyncPredicate.targetOnly()));

	/** Client to server: put {@code move} ("" for nothing) in {@code slot}; if it sat in another, the two change places. */
	public record SetSlot(int slot, String move) implements CustomPacketPayload {
		public static final Type<SetSlot> TYPE = new Type<>(JaymosPowers.id("gravitas_set_slot"));
		public static final StreamCodec<ByteBuf, SetSlot> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, SetSlot::slot,
			ByteBufCodecs.STRING_UTF8, SetSlot::move, SetSlot::new);

		@Override
		public Type<SetSlot> type() {
			return TYPE;
		}
	}

	/** Client to server: put every move back on the key it starts on ({@link #defaults}). */
	public record DefaultSlots() implements CustomPacketPayload {
		public static final Type<DefaultSlots> TYPE = new Type<>(JaymosPowers.id("gravitas_default_slots"));
		public static final StreamCodec<ByteBuf, DefaultSlots> CODEC = StreamCodec.unit(new DefaultSlots());

		@Override
		public Type<DefaultSlots> type() {
			return TYPE;
		}
	}

	/** Each player's time towards the next point, practice allowance, last practice and last landing of each move (game time). */
	private static final class Pace {
		int ticks;
		int allowance;
		long used = Long.MIN_VALUE;
		final long[] landed = new long[GravitasMove.all().length];
		/** The slot each ability key went down on, so a release finds it though Sneak is let go first. */
		final int[] down = {-1, -1, -1, -1};
		/** The key a charged punch is held on, or -1. */
		int punch = -1;

		Pace() {
			java.util.Arrays.fill(this.landed, Long.MIN_VALUE);
		}
	}

	private static final Map<UUID, Pace> PACE = new HashMap<>();

	private GravitasKit() {
	}

	/** Practice waits for the night's sleep ({@link Rested}): toward the next move, and each move's own strength; at most this much a day. */
	private static final String WAITS_LEARN = "gravitas_learn";
	public static final String WAITS_MOVE = "gravitas_move";
	static final float LEARN_A_DAY = 40.0F, MOVE_A_DAY = 25.0F;

	public static void init() {
		Rested.kind(WAITS_LEARN, LEARN_A_DAY, true, (player, due) -> {
			Kit kit = of(player);
			player.setAttached(KIT, new Kit(kit.points() + Math.round(due.getValue()), kit.skill(), kit.slots(), kit.lode()));
		});
		Rested.kind(WAITS_MOVE, MOVE_A_DAY, true, (player, due) -> stronger(player, GravitasMove.byId(due.getKey()), Math.round(due.getValue())));
		GravitasActs.init();
		ChargedPunch.init();
		Pursuit.init();
		Boulders.init();
		SuperJump.init();
		WholeGold.init();
		NeckGrab.init();
		GrabAim.init();
		// (whoever Grab and Carry took up stays in the arms as long as the move is theirs)
		com.jaymospowers.core.Carry.GRIP_LASTS = player -> has(player) || com.jaymospowers.fight.GrabPick.of(player) == com.jaymospowers.fight.GrabPick.CARRY;
		Waking.init();
		Lodestones.init();
		PayloadTypeRegistry.serverboundPlay().register(SetSlot.TYPE, SetSlot.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(SetSlot.TYPE, (payload, ctx) -> setSlot(ctx.player(), payload.slot(), payload.move()));
		PayloadTypeRegistry.serverboundPlay().register(DefaultSlots.TYPE, DefaultSlots.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(DefaultSlots.TYPE, (payload, ctx) -> defaultSlots(ctx.player()));
		ServerTickEvents.END_SERVER_TICK.register(GravitasKit::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			PACE.remove(handler.player.getUUID());
			Waking.forget(handler.player.getUUID());
			GravitasActs.stop(handler.player);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			PACE.clear();
			Waking.clear();
		});
	}

	public static Kit of(Player player) {
		return player.getAttachedOrElse(KIT, Kit.NONE);
	}

	/** Whether {@code player} has the Gravitas moves: born to the blood, and no power (the Xeno-Band's) on them now. */
	public static boolean has(Player player) {
		return StarHost.keys(player) || Powers.of(player) == null && HeavyBlood.is(player);
	}

	/** Whether the Gravitas page is {@code player}'s to look at and set: they have the moves, or could have the star's put on their keys ({@link StarHost}). */
	public static boolean page(Player player) {
		return has(player) || StarHost.lent(player);
	}

	/** The Reef's star is in {@code player}, who has none of the blood: every move, practised to the full, where they'd sit. */
	public static void lend(ServerPlayer player) {
		Map<String, Integer> skill = new LinkedHashMap<>();
		for (GravitasMove move : GravitasMove.all()) {
			skill.put(move.id(), FULL);
		}
		Kit all = new Kit(LEARN_AT[LEARN_AT.length - 1], Map.copyOf(skill), List.of(), false);
		player.setAttached(KIT, new Kit(all.points(), all.skill(), defaults(all, false), false));
	}

	/** The star has left {@code player}: they know what they did {@code before}. */
	public static void takeBack(ServerPlayer player, Kit before) {
		GravitasActs.stop(player);
		if (before.learned() == 0) {
			player.removeAttached(KIT);
		} else {
			player.setAttached(KIT, before);
		}
	}

	/** How far up {@code player}'s arm the gold is: 0 the hands to 4 over the shoulder; the blood always has the hands. */
	public static int reach(Player player) {
		return Math.max(0, SolmereArms.reach(player));
	}

	/**
	 * How strong {@code player}'s {@code move} is now: a tenth to full by landings, times what is left of the blood's early
	 * weakness (Andy, 2026-12-24: "scale these as they level as well, meaning all Solmeri start relatively weaker. like
	 * Warriorborn"), which Kingdoms keeps as its {@code heritage_green} attack modifier: 60% at level 1, whole by level 20.
	 */
	public static float strength(Player player, GravitasMove move) {
		// (the gold over their whole body: all of it, whatever they have practised)
		return WholeGold.on(player) ? 1.0F : of(player).strength(move) * grown(player);
	}

	/** Kingdoms' heritage weakness on {@code player}'s blows (its {@code heritage_green} modifier), as a factor: 1 without it. */
	static float grown(Player player) {
		if (player.level().isClientSide()) {
			return player.getAttachedOrElse(GROWN, 1.0F);
		}
		AttributeInstance damage = player.getAttribute(Attributes.ATTACK_DAMAGE);
		AttributeModifier green = damage == null ? null : damage.getModifier(GREEN);
		return green == null ? 1.0F : Mth.clamp(1.0F + (float)green.amount(), 0.0F, 1.0F);
	}

	/** The next move {@code player} will learn, or null when the rest wait on the gold or all are known. */
	public static @Nullable GravitasMove next(Player player) {
		Kit kit = of(player);
		int reach = reach(player);
		for (GravitasMove move : GravitasMove.all()) {
			if (!kit.knows(move) && move.reach <= reach) {
				return move;
			}
		}
		return null;
	}

	/** The move {@code player} has earned and the gold allows, which only waits for its moment ({@link Waking}), or null. Either side. */
	public static @Nullable GravitasMove waking(Player player) {
		Kit kit = of(player);
		GravitasMove next = next(player);
		return next != null && kit.learned() < LEARN_AT.length && kit.points() >= LEARN_AT[kit.learned()] ? next : null;
	}

	/** Whether {@code user}'s {@code move} is practised to the full, which gives it something more (Andy's picks, 2026-12-26). Either side. */
	public static boolean perfected(LivingEntity user, GravitasMove move) {
		return user instanceof Player player && of(player).skill().getOrDefault(move.id(), 0) >= FULL;
	}

	/** How far {@code player} has practised {@code move}, 0 to 1 (either side). */
	public static float skill(Player player, GravitasMove move) {
		return WholeGold.on(player) ? 1.0F : Mth.clamp(of(player).skill().getOrDefault(move.id(), 0) / (float)FULL, 0.0F, 1.0F);
	}

	/** The first move not known yet whatever the gold says, or null when all are. */
	public static @Nullable GravitasMove nextAny(Player player) {
		Kit kit = of(player);
		for (GravitasMove move : GravitasMove.all()) {
			if (!kit.knows(move)) {
				return move;
			}
		}
		return null;
	}

	// ---- the keys ---------------------------------------------------------------------------------------------------

	/** One of {@code player}'s ability keys, for one with the blood ({@link #has}). */
	public static void key(ServerPlayer player, PowerKey key, boolean down) {
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		Pace pace = PACE.computeIfAbsent(player.getUUID(), id -> new Pace());
		int k = key.ordinal();
		if (!down) {
			int slot = pace.down[k];
			pace.down[k] = -1;
			if (pace.punch == k) {
				pace.punch = -1;
				punchLetGo(level, player, pace);
				return;
			}
			LodeMove lode = of(player).lode(slot);
			if (lode != null && lode.held) {
				Lodestones.key(player, lode, false);
				return;
			}
			GravitasMove move = of(player).slot(slot);
			if (move != null && move.held) {
				GravitasActs.release(level, player, move);
			}
			return;
		}
		if (!player.isAlive() || player.isSpectator() || Downed.isDowned(player) || Tripped.tripped(player) || Powers.paused(player)) {
			return;
		}
		int woke = Waking.press(level, player, k);
		if (woke >= 0) {
			pace.down[k] = woke;
			return;
		}
		int slot = k + (player.isShiftKeyDown() ? 4 : 0);
		pace.down[k] = slot;
		Kit kit = start(player);
		LodeMove lode = kit.lode(slot);
		if (lode != null && Lodestones.is(player)) {
			long wait = Lodestones.waiting(player, lode);
			if (wait > 0L) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.mortal.wait", Lodestones.name(player, lode), (wait + 19L) / 20L)
					.withStyle(ChatFormatting.GRAY));
			} else if (Lodestones.key(player, lode, true)) {
				player.sendOverlayMessage(Lodestones.name(player, lode).copy().withColor(Lodestones.COLOR));
				used(player, pace, level.getGameTime());
			}
			return;
		}
		GravitasMove move = kit.slot(slot);
		if (move == null || !kit.knows(move)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.gravitas.empty").withStyle(ChatFormatting.GRAY));
			return;
		}
		if (move.reach > reach(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.gravitas.reach", name(move)).withStyle(ChatFormatting.GRAY));
			return;
		}
		if (!ready(player, move)) {
			return;
		}
		if (move == GravitasMove.SONIC_PUNCH && ChargedPunch.start(level, player, strength(player, move))) {
			// (Andy's picks, 2026-12-26) held, its key draws the arm back: nothing goes until it is let go
			pace.punch = k;
			return;
		}
		cast(level, player, pace, move);
	}

	/** Whether {@code move} can go now, and the line that says why not. */
	private static boolean ready(ServerPlayer player, GravitasMove move) {
		if (SolmereArms.failing(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.gravitas.failing").withStyle(ChatFormatting.DARK_GREEN));
			return false;
		}
		long wait = GravitasActs.waiting(player, move);
		if (wait > 0L) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.mortal.wait", name(move), (wait + 19L) / 20L).withStyle(ChatFormatting.GRAY));
			return false;
		}
		return true;
	}

	/** {@code move} thrown as strong as {@code player} has it. */
	private static void cast(ServerLevel level, ServerPlayer player, Pace pace, GravitasMove move) {
		if (GravitasActs.use(level, player, move, strength(player, move))) {
			if (move != GravitasMove.SUPER_SPEED) {
				player.sendOverlayMessage(name(move).copy().withStyle(ChatFormatting.GOLD));
			}
			used(player, pace, level.getGameTime());
		}
	}

	/** Grab and Carry on F + left click ({@code fight.GrabPick}), for anyone who picked it: as its own key does for one with the blood. */
	public static void grab(ServerPlayer player) {
		if (!(player.level() instanceof ServerLevel level) || Powers.paused(player)) {
			return;
		}
		if (!has(player)) {
			GravitasActs.use(level, player, GravitasMove.GRAB, grabStrength(player));
			return;
		}
		start(player);
		if (ready(player, GravitasMove.GRAB)) {
			cast(level, player, PACE.computeIfAbsent(player.getUUID(), id -> new Pace()), GravitasMove.GRAB);
		}
	}

	/** How strong {@code player}'s Grab and Carry is: as practised with the blood, {@link #PLAIN_GRAB} without. */
	static float grabStrength(Player player) {
		return HeavyBlood.is(player) ? strength(player, GravitasMove.GRAB) : PLAIN_GRAB;
	}

	/** Sonic Punch's key let go: the quick one if it was only tapped, else the punch as far as it was drawn back. */
	private static void punchLetGo(ServerLevel level, ServerPlayer player, Pace pace) {
		if (!ChargedPunch.winding(player)) {
			return;
		}
		boolean charged = ChargedPunch.release(level, player);
		if (!charged && !GravitasActs.use(level, player, GravitasMove.SONIC_PUNCH, strength(player, GravitasMove.SONIC_PUNCH))) {
			return;
		}
		ChargedPunch.Wind wind = player.getAttached(ChargedPunch.WIND);
		player.sendOverlayMessage((!charged ? name(GravitasMove.SONIC_PUNCH).copy() : wind != null && wind.stage() == 2 ? Component.translatable("gravitas.jaymospowers.seacarver")
			: Component.translatable("gravitas.jaymospowers.charged_punch")).withStyle(ChatFormatting.GOLD));
		used(player, pace, level.getGameTime());
	}

	public static Component name(GravitasMove move) {
		return Component.translatable("gravitas.jaymospowers." + move.id());
	}

	// ---- slots ------------------------------------------------------------------------------------------------------

	private static void setSlot(ServerPlayer player, int slot, String id) {
		if (slot < 0 || slot >= SLOTS || !page(player)) {
			return;
		}
		Kit kit = start(player);
		GravitasMove move = GravitasMove.byId(id);
		LodeMove lode = LodeMove.byId(id);
		if (move == null && lode == null && !id.isEmpty() || move != null && !kit.knows(move) || lode != null && !Lodestones.is(player)) {
			return;
		}
		player.setAttached(KIT, new Kit(kit.points(), kit.skill(), placed(kit.slots(), slot, id), kit.lode()));
	}

	/** {@code slots} with {@code id} ("" for nothing) in {@code slot}; if it sat in another, the two change places. */
	static List<String> placed(List<String> slots, int slot, String id) {
		List<String> out = new ArrayList<>(slots);
		if (!id.isEmpty()) {
			int other = out.indexOf(id);
			if (other >= 0) {
				out.set(other, out.get(slot));
			}
		}
		out.set(slot, id);
		return List.copyOf(out);
	}

	private static void defaultSlots(ServerPlayer player) {
		if (!page(player)) {
			return;
		}
		Kit kit = start(player);
		player.setAttached(KIT, new Kit(kit.points(), kit.skill(), defaults(kit, Lodestones.is(player)), kit.lode()));
	}

	/**
	 * Where {@code kit}'s moves sit if nobody moves them, as {@link #start}, {@link #learn} and {@link #unlockAll} fill the slots:
	 * Sonic Punch on R, Grab and Carry on G, a lodestone's four on Sneak, and the rest of the known moves in the order they're learned in what is left.
	 */
	public static List<String> defaults(Kit kit, boolean lodestone) {
		List<String> slots = new ArrayList<>(java.util.Collections.nCopies(SLOTS, ""));
		if (lodestone) {
			for (int i = 0; i < LODE_FIRST.length; i++) {
				slots.set(4 + i, LODE_FIRST[i].id());
			}
		}
		for (GravitasMove move : GravitasMove.all()) {
			int empty = slots.indexOf("");
			if (empty < 0) {
				break;
			}
			if (kit.knows(move)) {
				slots.set(empty, move.id());
			}
		}
		return List.copyOf(slots);
	}

	/**
	 * {@code player}'s kit, made sound: eight slots, and Sonic Punch and Grab and Carry known (the start of it); a lodestone's Pull, Repel, Lift and Field
	 * put on Sneak with R, G, V and B the first time (Pin and Ride wait on the Gravitas page).
	 */
	static Kit start(ServerPlayer player) {
		Kit kit = of(player);
		boolean seed = !kit.lode() && Lodestones.is(player);
		if (kit.slots().size() == SLOTS && kit.knows(GravitasMove.SONIC_PUNCH) && kit.knows(GravitasMove.GRAB) && !seed) {
			return kit;
		}
		List<String> slots = new ArrayList<>(kit.slots());
		while (slots.size() < SLOTS) {
			slots.add("");
		}
		while (slots.size() > SLOTS) {
			slots.removeLast();
		}
		Map<String, Integer> skill = new LinkedHashMap<>(kit.skill());
		for (GravitasMove move : BORN) {
			if (skill.putIfAbsent(move.id(), 0) == null && !slots.contains(move.id())) {
				int empty = slots.indexOf("");
				if (empty >= 0) {
					slots.set(empty, move.id());
				}
			}
		}
		if (seed) {
			for (int i = 0; i < LODE_FIRST.length; i++) {
				if (slots.contains(LODE_FIRST[i].id())) {
					continue;
				}
				int at = slots.get(4 + i).isEmpty() ? 4 + i : slots.indexOf("");
				if (at >= 0) {
					slots.set(at, LODE_FIRST[i].id());
				}
			}
		}
		kit = new Kit(kit.points(), Map.copyOf(skill), List.copyOf(slots), kit.lode() || seed);
		player.setAttached(KIT, kit);
		return kit;
	}

	// ---- learning ---------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!player.isSpectator() && has(player)) {
				Waking.tick(player);
			}
		}
		if (server.getTickCount() % 20 != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isSpectator() || !has(player)) {
				if (GravitasActs.fast(player) && !has(player)) {
					// the band went on: the moves stop with it
					GravitasActs.stop(player);
				}
				continue;
			}
			float grown = grown(player);
			if (player.getAttachedOrElse(GROWN, 1.0F) != grown) {
				player.setAttached(GROWN, grown);
			}
			Kit kit = start(player);
			Pace pace = PACE.computeIfAbsent(player.getUUID(), id -> new Pace());
			pace.ticks += 20;
			int points = kit.points();
			while (pace.ticks >= TICKS_PER_POINT) {
				pace.ticks -= TICKS_PER_POINT;
				points++;
				pace.allowance = Math.min(PRACTICE_BANK, pace.allowance + PRACTICE_PER_POINT);
			}
			if (points != kit.points()) {
				kit = new Kit(points, kit.skill(), kit.slots(), kit.lode());
				player.setAttached(KIT, kit);
			}
		}
	}

	/** {@code player} knows {@code move} from now on, on the first empty key if there is one. */
	static void learn(ServerPlayer player, GravitasMove move) {
		Kit kit = start(player);
		if (kit.knows(move)) {
			return;
		}
		Map<String, Integer> skill = new LinkedHashMap<>(kit.skill());
		skill.put(move.id(), 0);
		List<String> slots = new ArrayList<>(kit.slots());
		int empty = slots.indexOf("");
		if (empty >= 0 && !slots.contains(move.id())) {
			slots.set(empty, move.id());
		}
		player.setAttached(KIT, new Kit(kit.points(), Map.copyOf(skill), List.copyOf(slots), kit.lode()));
	}

	/** Practice: a move was used; one earned point, if the time allows it, with the next night's sleep. */
	private static void used(ServerPlayer player, Pace pace, long now) {
		if (now - pace.used < USE_SPACING || pace.allowance <= 0) {
			return;
		}
		pace.used = now;
		pace.allowance--;
		if (nextAny(player) != null) {
			Rested.bank(player, WAITS_LEARN, 1.0F);
		}
	}

	/** {@code move} was thrown; {@code landed}: it hit someone, and it grows a little stronger with the next night's sleep. */
	static void practised(ServerPlayer player, GravitasMove move, boolean landed) {
		if (!landed) {
			return;
		}
		Pace pace = PACE.computeIfAbsent(player.getUUID(), id -> new Pace());
		long now = player.level().getGameTime();
		if (now - pace.landed[move.ordinal()] < SKILL_SPACING) {
			return;
		}
		pace.landed[move.ordinal()] = now;
		if (of(player).skill().getOrDefault(move.id(), FULL) < FULL) {
			Rested.bank(player, WAITS_MOVE + "/" + move.id(), 1.0F);
		}
	}

	/** Slept on: {@code landings} more of {@code move} count. */
	static void stronger(ServerPlayer player, @Nullable GravitasMove move, int landings) {
		Kit kit = of(player);
		Integer had = move == null ? null : kit.skill().get(move.id());
		if (had == null || had >= FULL || landings <= 0) {
			return;
		}
		int now = Math.min(FULL, had + landings);
		Map<String, Integer> skill = new LinkedHashMap<>(kit.skill());
		skill.put(move.id(), now);
		player.setAttached(KIT, new Kit(kit.points(), Map.copyOf(skill), kit.slots(), kit.lode()));
		if (now == FULL) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.gravitas.full", name(move)).withStyle(ChatFormatting.GOLD));
		}
	}

	/** (/unlockall) Every move known at full strength, and {@link WholeGold}; the gold still has to reach each to throw it. */
	public static void unlockAll(ServerPlayer player) {
		Kit kit = start(player);
		Map<String, Integer> skill = new LinkedHashMap<>();
		List<String> slots = new ArrayList<>(kit.slots());
		for (GravitasMove move : GravitasMove.all()) {
			skill.put(move.id(), FULL);
			if (!slots.contains(move.id())) {
				int empty = slots.indexOf("");
				if (empty >= 0) {
					slots.set(empty, move.id());
				}
			}
		}
		player.setAttached(KIT, new Kit(Math.max(kit.points(), LEARN_AT[LEARN_AT.length - 1]), Map.copyOf(skill), List.copyOf(slots), kit.lode()));
		player.setAttached(WholeGold.WOKE, true);
		Lodestones.reset(player);
	}
}
