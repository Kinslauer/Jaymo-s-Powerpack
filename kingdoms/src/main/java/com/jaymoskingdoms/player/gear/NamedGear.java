package com.jaymoskingdoms.player.gear;

import com.jaymoskingdoms.Captives;
import com.jaymoskingdoms.CharacterNames;
import com.jaymoskingdoms.Crumbs;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.Hails;
import com.jaymoskingdoms.Introductions;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Karma;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.Menus;
import com.jaymoskingdoms.Post;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.StolenGoods;
import com.jaymoskingdoms.Theft;
import com.jaymoskingdoms.fight.tactics.Sidearms;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import org.jspecify.annotations.Nullable;

/**
 * Gear with a name on it (Andy's pick B3, after Fable's crumbs). A piece of gear taken off a named person (off their
 * body, dead or downed) carries their name ({@link #OWNER}), and so does a forebear's heirloom ({@link Heirlooms}). Only
 * such gear is ever known: the owner, or their kin in MCA's family tree, know it on sight when you carry it in hand or
 * wear it near them. They ask for it back (a hail, as every ask is); give it and it's worth hearts and light. Keep it and
 * they ask once more, the next time; keep it again and they cry thief: what they saw is a theft, the piece marked stolen.
 * Its heir carrying it, or the owner's own partner, is no one's business.
 */
public final class NamedGear {
	/** Kin see it this near (blocks); a second ask waits at least this long after the first (ticks); how often players are looked at. */
	static final double SEES = 10.0;
	static final long ASK_AGAIN = 2400L;
	static final int EVERY = 40;
	/** Hearts and light for giving it back; hearts lost when they cry thief; tension then. */
	static final int BACK_HEARTS = 4, THIEF_HEARTS = 8;
	static final float LIGHT = 3.0F, THIEF_TENSION = 3.0F;
	static final int LINES = 3;
	/** Where a piece stands with someone who knows it: asked once, asked twice, done with (given back, or cried thief). */
	static final int ASKED = 1, ASKED_TWICE = 2, DONE = 3;

	/** Whose a piece was: their UUID and name. */
	public record Owner(String uuid, String name) {
		static final Codec<Owner> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("uuid").forGetter(Owner::uuid),
			Codec.STRING.fieldOf("name").forGetter(Owner::name)).apply(i, Owner::new));
		static final StreamCodec<io.netty.buffer.ByteBuf, Owner> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, Owner::uuid, ByteBufCodecs.STRING_UTF8, Owner::name, Owner::new);
	}

	public static DataComponentType<Owner> OWNER;

	/** On someone who knows a piece: player UUID and owner UUID ("player|owner") to how far it's gone. Saved. */
	public static final AttachmentType<Map<String, Integer>> KNOWN = AttachmentRegistry.create(JaymosKingdoms.id("named_gear_asked"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)));

	/** When each "player|owner" was last asked. Not kept. */
	private static final Map<String, Long> LAST = new HashMap<>();

	private NamedGear() {
	}

	public static void register() {
		OWNER = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosKingdoms.id("named_owner"),
			DataComponentType.<Owner>builder().persistent(Owner.CODEC).networkSynchronized(Owner.STREAM_CODEC).build());
		ServerTickEvents.END_SERVER_TICK.register(NamedGear::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LAST.clear());
	}

	// ---- the name on it ---------------------------------------------------------------------------------------------------

	public static @Nullable Owner owner(ItemStack stack) {
		return OWNER == null ? null : stack.get(OWNER);
	}

	/** {@code stack}, gear taken off {@code from} (a named person), carries their name, unless it carries someone's already. */
	public static void stamp(ItemStack stack, LivingEntity from) {
		if (OWNER == null || !Heirlooms.gear(stack) || stack.has(OWNER) || from instanceof Player || !Introductions.named(from)) {
			return;
		}
		String name = CharacterNames.nameOf(from).getString();
		if (!name.isBlank()) {
			stack.set(OWNER, new Owner(from.getStringUUID(), name));
		}
	}

	/** From {@code LivingEntityDeathLootMixin}, as {@code entity} dies (before anything comes off them): their gear carries their name. */
	public static void dying(LivingEntity entity) {
		if (!(entity instanceof Mob mob) || entity.level().isClientSide()) {
			return;
		}
		for (EquipmentSlot slot : EquipmentSlot.VALUES) {
			stamp(mob.getItemBySlot(slot), mob);
		}
		stamp(Sidearms.belt(mob), mob);
	}

	/**
	 * {@link Heirlooms}: a piece handed down from {@code player}'s life to their heir carries the forebear's name (unless
	 * it carries someone's already: a piece taken off another is still theirs to their kin).
	 */
	static void handedDown(ItemStack stack, ServerPlayer player, String name) {
		if (OWNER != null && Heirlooms.gear(stack) && !stack.has(OWNER) && !name.isBlank()) {
			stack.set(OWNER, new Owner(player.getStringUUID(), name));
		}
	}

	// ---- known on sight ---------------------------------------------------------------------------------------------------

	/** {@code who} knows a piece of {@code owner}'s: it was theirs, or they're kin to them. */
	static boolean knows(Villager who, Owner owner) {
		if (who.getStringUUID().equals(owner.uuid())) {
			return true;
		}
		try {
			return McaCompat.kinOf(who, UUID.fromString(owner.uuid())) != McaCompat.STRANGERS;
		} catch (IllegalArgumentException e) {
			return false;
		}
	}

	/** It's no one's business that {@code player} has it: their own (their forebear's), or their partner's. */
	static boolean rightful(ServerPlayer player, Owner owner) {
		if (owner.uuid().equals(player.getStringUUID())) {
			return true;
		}
		UUID spouse = McaCompat.spouse(player);
		return spouse != null && spouse.toString().equals(owner.uuid());
	}

	private static String key(ServerPlayer player, Owner owner) {
		return player.getStringUUID() + "|" + owner.uuid();
	}

	/** The gear {@code player} shows: what's in their hands and what they wear. */
	private static List<ItemStack> shown(ServerPlayer player) {
		List<ItemStack> out = new ArrayList<>();
		for (EquipmentSlot slot : EquipmentSlot.VALUES) {
			ItemStack s = player.getItemBySlot(slot);
			if (!s.isEmpty() && s.has(OWNER)) {
				out.add(s);
			}
		}
		return out;
	}

	private static void tick(MinecraftServer server) {
		if (OWNER == null || server.getTickCount() % EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isSpectator() || !player.isAlive()) {
				continue;
			}
			List<ItemStack> shown = shown(player);
			if (!shown.isEmpty()) {
				look(player.level(), player, shown);
			}
		}
	}

	/** Anyone near who knows a piece {@code player} shows asks about it (one at a time). */
	private static void look(ServerLevel level, ServerPlayer player, List<ItemStack> shown) {
		long now = level.getGameTime();
		for (ItemStack piece : shown) {
			Owner owner = owner(piece);
			if (owner == null || rightful(player, owner)) {
				continue;
			}
			for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(SEES),
				v -> v.isAlive() && !v.isBaby() && !v.isSleeping() && McaCompat.isMca(v) && !Downed.isDowned(v) && !Captives.bound(v)
					&& !Hails.foe(v, player) && v.hasLineOfSight(player) && knows(v, owner))) {
				int stage = v.getAttachedOrElse(KNOWN, Map.of()).getOrDefault(key(player, owner), 0);
				Long last = LAST.get(key(player, owner));
				if (stage >= DONE || last != null && now - last < ASK_AGAIN) {
					continue;
				}
				LAST.put(key(player, owner), now);
				ask(level, player, v, piece, owner, stage);
				return;
			}
		}
	}

	/** {@code v} asks for {@code piece} back: the first time, or (after a refusal) once more. */
	private static void ask(ServerLevel level, ServerPlayer player, Villager v, ItemStack piece, Owner owner, int stage) {
		RandomSource random = level.getRandom();
		boolean own = v.getStringUUID().equals(owner.uuid());
		String who = own ? "own" : "kin";
		String round = stage == ASKED ? "again" : "first";
		Component words = Component.translatable("gear.jaymoskingdoms.ask." + round + "." + who + "." + random.nextInt(LINES), owner.name(), piece.getHoverName());
		String ownerId = owner.uuid();
		List<Menus.Choice> choices = new ArrayList<>();
		choices.add(Menus.Choice.of(Component.translatable("gear.jaymoskingdoms.give"), p -> {
			ItemStack now = find(p, ownerId);
			if (!now.isEmpty() && v.isAlive()) {
				handBack(p.level(), p, v, now);
			}
		}));
		choices.add(Menus.Choice.of(Component.translatable("gear.jaymoskingdoms.keep"), p -> kept(p.level(), p, v, owner, piece.getHoverName())));
		Menus.ask(player, v, words, choices);
	}

	/** The piece of {@code ownerId}'s that {@code player} carries, or empty. */
	private static ItemStack find(ServerPlayer player, String ownerId) {
		for (EquipmentSlot slot : EquipmentSlot.VALUES) {
			ItemStack s = player.getItemBySlot(slot);
			Owner o = owner(s);
			if (o != null && o.uuid().equals(ownerId)) {
				return s;
			}
		}
		var inv = player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			Owner o = owner(inv.getItem(i));
			if (o != null && o.uuid().equals(ownerId)) {
				return inv.getItem(i);
			}
		}
		return ItemStack.EMPTY;
	}

	private static void stage(Villager v, ServerPlayer player, Owner owner, int stage) {
		Map<String, Integer> known = new HashMap<>(v.getAttachedOrElse(KNOWN, Map.of()));
		known.put(key(player, owner), stage);
		v.setAttached(KNOWN, Map.copyOf(known));
	}

	/** {@code player} keeps it: asked once, they'll ask again; asked twice, they cry thief. */
	private static void kept(ServerLevel level, ServerPlayer player, Villager v, Owner owner, Component what) {
		RandomSource random = level.getRandom();
		int stage = v.getAttachedOrElse(KNOWN, Map.of()).getOrDefault(key(player, owner), 0);
		if (stage < ASKED) {
			stage(v, player, owner, ASKED);
			Speech.sayTo(level, v, player, Component.translatable("gear.jaymoskingdoms.kept." + random.nextInt(LINES), owner.name()), Speech.YELLOW);
			Hails.nudge(v, player, 1.0F);
			return;
		}
		stage(v, player, owner, DONE);
		Speech.say(level, v, Component.translatable("gear.jaymoskingdoms.thief." + random.nextInt(LINES), Post.nameOf(player), owner.name(), what), Speech.RED, 24.0);
		McaCompat.hearts(v, player, -THIEF_HEARTS);
		Hails.nudge(v, player, THIEF_TENSION);
		Faction f = Theft.lawAt(level, v.blockPosition());
		if (f != null) {
			ItemStack piece = find(player, owner.uuid());
			if (!piece.isEmpty()) {
				StolenGoods.mark(level, piece, f, player, true);
			}
			Theft.commit(player, level, f, Theft.Crime.TAKE, null, true, List.of(v));
		}
		Crumbs.person(player, v.getStringUUID(), v.getName().getString(), Component.translatable("journal.jaymoskingdoms.crumbs.gear_thief", owner.name(), what));
	}

	/** Whether {@code v} would take {@code held} from {@code player} ({@link Hails.Act#HAND_OVER}): a piece of theirs or their kin's. */
	public static boolean offered(ServerPlayer player, Villager v, ItemStack held) {
		Owner owner = owner(held);
		return owner != null && !rightful(player, owner) && knows(v, owner);
	}

	/** {@code player} gives {@code piece} back to {@code v}: hearts, light, and it's theirs again. */
	public static void handBack(ServerLevel level, ServerPlayer player, Villager v, ItemStack piece) {
		Owner owner = owner(piece);
		if (owner == null) {
			return;
		}
		ItemStack given = piece.copy();
		piece.setCount(0);
		if (!(v instanceof InventoryCarrier carrier) || !carrier.getInventory().canAddItem(given)) {
			v.spawnAtLocation(level, given);
		} else {
			carrier.getInventory().addItem(given);
		}
		stage(v, player, owner, DONE);
		RandomSource random = level.getRandom();
		v.getLookControl().setLookAt(player);
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.6F, 1.0F);
		boolean own = v.getStringUUID().equals(owner.uuid());
		Speech.sayTo(level, v, player, Component.translatable("gear.jaymoskingdoms.thanks." + (own ? "own" : "kin") + "." + random.nextInt(LINES), owner.name()),
			Speech.WHITE);
		McaCompat.hearts(v, player, BACK_HEARTS);
		Karma.light(player, LIGHT, "gear_returned");
		Crumbs.person(player, v.getStringUUID(), v.getName().getString(), Component.translatable("journal.jaymoskingdoms.crumbs.gear_back", owner.name(),
			given.getHoverName()));
	}
}
