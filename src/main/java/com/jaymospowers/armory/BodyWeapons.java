package com.jaymospowers.armory;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.ToolBeltCompat;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.TridentItem;
import org.jspecify.annotations.Nullable;

/**
 * Andy: "weapons should always go to a specific place on the body unless the player toggles otherwise ... I want to look
 * like edward kenway with all his weapons visible". Each kind of weapon on the hotbar has its own homes on the body, taken
 * in hotbar order: swords at the hips, flintlocks on the chest (two, crossed on the strap) and then in the sash at the
 * front of the belt (two more), longswords and claymores in the twin harness on the back, long guns, bows, crossbows,
 * tridents and spears on the back, a shield on the back over them, a tool at the small of the back. Homes are given out
 * over the whole hotbar, the item in hand included, and the one in hand leaves its home empty, so drawing a pistol never moves the others. What hangs in everyone's tool
 * belt's base slots ({@link Toolbelt}) takes its homes before the hotbar's, after the back slot's. The server works the homes out and
 * syncs them to everyone ({@link #SHOWN}); {@code client/armory/BodyWeaponsLayer} draws them. A hidden blade (Jaymo's
 * Kingdoms) is worn on the wrist and draws itself.
 * <p>The twin harness (Andy, 2026-11-25: "the sword should be able to sheathe along another on the back, giving the distinct
 * witcher double swords"; The Witcher's look as the idea only): a silver blade ({@code SilverSear#silver}) is carried on the
 * back, hilt up over the left shoulder (or the right: {@link #rightShoulder}), and the first other sword (the back slot's, else the hotbar's first; a longsword or
 * claymore too) rides beside it, the two side by side ({@link Home#TWIN_OUTER}, {@link Home#TWIN_INNER}) instead of at the
 * hips. Andy, 2026-12-17 (a Witcher picture with both swords on the back): "reshape them all so there is room on every back
 * for at least two swords or a sword and a shield, or crossbow". The harness is the back's only place for swords: a
 * longsword or claymore always hangs there, and a blade goes there once both hips are full, or first for a body that
 * carries its short swords on the back ({@link #swordsOnBack}: a player's choice on the Character page, an NPC's own).
 * A bow, crossbow, spear or long gun and a shield have their own places on the back ({@code client/armory/BodyWeaponsLayer}).
 * <p>The toggle ({@link #FREE}, on the Character page): free placement hands the body back to YDM's Weapon Master as
 * before (up to 3 items by hotbar slot, all of them with a tool belt), and this shows nothing.
 * <p>NPCs (Andy, 2026-11-27: "you should be able to see what npcs have equipped"): Jaymo's Kingdoms hands over what one
 * carries off its hands ({@link #carry}: a guard's belt sidearm, the bow or gun slung while it fights with that, the
 * weapons in an MCA villager's pack) and up to {@link #NPC_SHOWN} of them take their homes the same way, drawn by the same
 * layer.
 */
public final class BodyWeapons {
	/** How many items a body shows in set places without a worn tool belt (a Kenway: two swords, four pistols). */
	public static final int MAX_SHOWN = 6;
	/** How many carried weapons an NPC shows on its body (Andy's ruling for bodies without a tool belt: up to 3). */
	public static final int NPC_SHOWN = 3;

	/** The places on the body. The client draws each one ({@code BodyWeaponsLayer}). */
	public enum Home {
		HIP_LEFT, HIP_RIGHT, CHEST_LEFT, CHEST_RIGHT, SASH_LEFT, SASH_RIGHT, BACK_LEFT, BACK_RIGHT, BACK_SHIELD, BACK_TOOL,
		/** The twin harness on the back: the first sword (the silver one when there is one), and the sword beside it. */
		TWIN_OUTER, TWIN_INNER
	}

	/** In {@link #homes}: the back slot's item, and no item. */
	private static final int BACK_ITEM = -1, NONE = -2;

	/** The kinds of carried thing, each with the homes it takes, first free first. */
	public enum Kind {
		PISTOL(Home.CHEST_LEFT, Home.CHEST_RIGHT, Home.SASH_LEFT, Home.SASH_RIGHT),
		LONG(Home.BACK_RIGHT, Home.BACK_LEFT),
		SHIELD(Home.BACK_SHIELD),
		AXE(Home.BACK_TOOL, Home.HIP_LEFT, Home.HIP_RIGHT),
		TOOL(Home.BACK_TOOL),
		/** Longswords and claymores: only on the back, hilt over the shoulder, so they don't clip or drag at the hip. */
		GREATSWORD(Home.TWIN_OUTER, Home.TWIN_INNER),
		BLADE(Home.HIP_LEFT, Home.HIP_RIGHT, Home.TWIN_OUTER, Home.TWIN_INNER);

		final Home[] homes;

		Kind(Home... homes) {
			this.homes = homes;
		}

		/** A blade's homes for a body that carries its short swords on the back ({@link #swordsOnBack}): the harness first. */
		private static final Home[] BLADE_ON_BACK = {Home.TWIN_OUTER, Home.TWIN_INNER, Home.HIP_LEFT, Home.HIP_RIGHT};

		/** This kind's homes, first free first, for a body that does ({@code onBack}) or doesn't carry short swords on the back. */
		Home[] homes(boolean onBack) {
			return this == BLADE && onBack ? BLADE_ON_BACK : this.homes;
		}
	}

	/** On a player: what each {@link Home} shows (empty where nothing), synced to everyone. Absent when nothing shows. */
	public static final AttachmentType<List<ItemStack>> SHOWN = AttachmentRegistry.create(JaymosPowers.id("body_weapons"),
		builder -> builder.syncWith(ItemStack.OPTIONAL_LIST_STREAM_CODEC, AttachmentSyncPredicate.all()));
	/** On a player: true when they chose free placement (Weapon Master's). Saved, synced to everyone (it decides who draws). */
	public static final AttachmentType<Boolean> FREE = AttachmentRegistry.create(JaymosPowers.id("body_weapons_free"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath().syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	/**
	 * On a player: true when their short swords go in the back harness first (Andy, 2026-12-17: "longer swords go to the
	 * back, short still stay on hip by default, npcs and players can still change theirs"). Saved, synced to everyone.
	 */
	public static final AttachmentType<Boolean> SWORDS_BACK = AttachmentRegistry.create(JaymosPowers.id("body_weapons_swords_back"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath().syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	/**
	 * On a player: true when the back harness's grips rise over their right shoulder instead of the left (Andy, 2026-12-17:
	 * "the handles should clear the left or right shoulder (however they choose)"). Saved, synced to everyone.
	 */
	public static final AttachmentType<Boolean> RIGHT_SHOULDER = AttachmentRegistry.create(JaymosPowers.id("body_weapons_right_shoulder"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath().syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	/** Client → server: switch where short swords go ({@code which} 0) or which shoulder the harness's grips rise over (1). */
	public record Carry(byte which) implements CustomPacketPayload {
		public static final Type<Carry> TYPE = new Type<>(JaymosPowers.id("body_weapons_carry"));
		public static final StreamCodec<ByteBuf, Carry> CODEC = ByteBufCodecs.BYTE.map(Carry::new, Carry::which);

		@Override
		public Type<Carry> type() {
			return TYPE;
		}
	}

	/** Client → server: switch between set places and free placement. */
	public record Toggle() implements CustomPacketPayload {
		public static final Type<Toggle> TYPE = new Type<>(JaymosPowers.id("body_weapons_toggle"));
		public static final StreamCodec<ByteBuf, Toggle> CODEC = StreamCodec.unit(new Toggle());

		@Override
		public Type<Toggle> type() {
			return TYPE;
		}
	}

	private BodyWeapons() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Toggle.TYPE, Toggle.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Toggle.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (free(player)) {
				player.removeAttached(FREE);
			} else {
				player.setAttached(FREE, true);
			}
		});
		PayloadTypeRegistry.serverboundPlay().register(Carry.TYPE, Carry.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Carry.TYPE, (payload, context) -> {
			AttachmentType<Boolean> setting = payload.which() == 0 ? SWORDS_BACK : RIGHT_SHOULDER;
			ServerPlayer player = context.player();
			if (Boolean.TRUE.equals(player.getAttached(setting))) {
				player.removeAttached(setting);
			} else {
				player.setAttached(setting, true);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(BodyWeapons::tick);
	}

	/**
	 * Whether {@code body} carries its short swords in the back harness first (else at the hips first): a player's own
	 * choice ({@link #SWORDS_BACK}); an NPC's is its own, one in four, fixed by who it is. Client and server.
	 */
	public static boolean swordsOnBack(LivingEntity body) {
		if (body instanceof Player) {
			return Boolean.TRUE.equals(body.getAttached(SWORDS_BACK));
		}
		return (body.getUUID().getLeastSignificantBits() & 3L) == 0L;
	}

	/**
	 * Whether the grips in {@code body}'s back harness rise over its right shoulder (else its left): a player's own choice
	 * ({@link #RIGHT_SHOULDER}); an NPC's is its own, one in two, fixed by who it is. Client and server.
	 */
	public static boolean rightShoulder(LivingEntity body) {
		if (body instanceof Player) {
			return Boolean.TRUE.equals(body.getAttached(RIGHT_SHOULDER));
		}
		return (body.getUUID().getMostSignificantBits() & 1L) == 1L;
	}

	/** Whether {@code player} chose free placement (Weapon Master's); client and server. */
	public static boolean free(Player player) {
		return Boolean.TRUE.equals(player.getAttached(FREE));
	}

	/** What {@code body}'s homes show (a player's or an NPC's), one per {@link Home} (empty list when nothing shows); client and server. */
	public static List<ItemStack> shown(LivingEntity body) {
		List<ItemStack> shown = body.getAttached(SHOWN);
		return shown == null ? List.of() : shown;
	}

	/**
	 * From Jaymo's Kingdoms (by reflection, on the server): what the NPC {@code mob} carries but doesn't hold, in the order it
	 * should show. The first {@link #NPC_SHOWN} that are weapons or shields take their kind's first free homes; synced to
	 * everyone when that changes. Never a player's ({@link #tick} works those out from the hotbar).
	 */
	public static void carry(LivingEntity mob, List<ItemStack> carried) {
		if (mob instanceof Player || mob.level().isClientSide() || com.jaymospowers.power.zfighter.solmere.Solmeri.is(mob)) {
			// (the Solmeri's javelins are hung by SolmereGear)
			return;
		}
		List<ItemStack> homes = npcHomes(carried, swordsOnBack(mob));
		if (homes == null) {
			if (mob.getAttached(SHOWN) != null) {
				mob.removeAttached(SHOWN);
			}
		} else if (!ItemStack.listMatches(homes, shown(mob))) {
			mob.setAttached(SHOWN, Collections.unmodifiableList(homes));
		}
	}

	/** Each home's item for an NPC carrying {@code carried}, or null when none shows. Tools aren't shown on NPCs. */
	private static @Nullable List<ItemStack> npcHomes(List<ItemStack> carried, boolean onBack) {
		boolean[] used = new boolean[Home.values().length];
		List<ItemStack> homes = new ArrayList<>(Collections.nCopies(Home.values().length, ItemStack.EMPTY));
		int shown = 0;
		// (the twin harness, as on a player) a silver blade rides on the back and the first other sword beside it
		int silver = -1, partner = -1;
		for (int i = 0; i < carried.size() && silver < 0; i++) {
			if (sword(kind(carried.get(i))) && com.jaymospowers.core.damage.SilverSear.silver(carried.get(i))) {
				silver = i;
			}
		}
		for (int i = 0; i < carried.size() && silver >= 0 && partner < 0; i++) {
			if (i != silver && sword(kind(carried.get(i)))) {
				partner = i;
			}
		}
		if (silver >= 0) {
			homes.set(Home.TWIN_OUTER.ordinal(), carried.get(silver).copyWithCount(1));
			used[Home.TWIN_OUTER.ordinal()] = true;
			shown++;
		}
		if (partner >= 0) {
			homes.set(Home.TWIN_INNER.ordinal(), carried.get(partner).copyWithCount(1));
			used[Home.TWIN_INNER.ordinal()] = true;
			shown++;
		}
		for (int i = 0; i < carried.size() && shown < NPC_SHOWN; i++) {
			ItemStack stack = carried.get(i);
			Kind kind = kind(stack);
			if (kind == null || kind == Kind.TOOL || i == silver || i == partner) {
				continue;
			}
			for (Home home : kind.homes(onBack)) {
				if (!used[home.ordinal()]) {
					used[home.ordinal()] = true;
					homes.set(home.ordinal(), stack.copyWithCount(1));
					shown++;
					break;
				}
			}
		}
		return shown == 0 ? null : homes;
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			List<ItemStack> homes = free(player) || player.isSpectator() ? null : homes(player);
			if (homes == null) {
				if (player.getAttached(SHOWN) != null) {
					player.removeAttached(SHOWN);
				}
			} else if (!ItemStack.listMatches(homes, shown(player))) {
				player.setAttached(SHOWN, Collections.unmodifiableList(homes));
			}
		}
	}

	/** Where {@code player}'s things hang: the back slot's home (or null), each base belt slot's, each hotbar slot's. */
	private record Layout(ItemStack back, @Nullable Home backHome, Home[] beltHomes, List<ItemStack> belt, Home[] taken) {
	}

	/** In {@link #pistolSources}: base belt slot {@code i}, told apart from hotbar slots (0 and up). */
	public static int beltSource(int i) {
		return -10 - i;
	}

	/** The base belt slot a {@link #pistolSources} entry names, or -1 for a hotbar slot. */
	public static int beltSlot(int source) {
		return source <= -10 ? -10 - source : -1;
	}

	/**
	 * The pistols {@code player} carries where the four-pistol string draws from ({@link FlintlockString}), in the order
	 * of their homes (chest left, chest right, sash left, sash right): hotbar slots (0 and up) and base belt slots
	 * ({@link #beltSource}). The one in hand counts in its own slot. With free placement (no homes), the hotbar's in
	 * order, then the belt's; never more than {@link Kind#PISTOL}'s four homes.
	 */
	public static List<Integer> pistolSources(ServerPlayer player) {
		Layout layout = layout(player);
		List<Integer> out = new ArrayList<>();
		if (!free(player)) {
			for (Home home : Kind.PISTOL.homes) {
				for (int i = 0; i < layout.beltHomes().length; i++) {
					if (layout.beltHomes()[i] == home) {
						out.add(beltSource(i));
					}
				}
				for (int slot = 0; slot < layout.taken().length; slot++) {
					if (layout.taken()[slot] == home) {
						out.add(slot);
					}
				}
			}
			return out;
		}
		Inventory inventory = player.getInventory();
		for (int slot = 0; slot < Inventory.getSelectionSize() && out.size() < Kind.PISTOL.homes.length; slot++) {
			if (kind(inventory.getItem(slot)) == Kind.PISTOL) {
				out.add(slot);
			}
		}
		for (int i = 0; i < layout.belt().size() && out.size() < Kind.PISTOL.homes.length; i++) {
			if (kind(layout.belt().get(i)) == Kind.PISTOL) {
				out.add(beltSource(i));
			}
		}
		return out;
	}

	/** The home a {@link #pistolSources} entry's pistol hangs in, or null (free placement, or no home for it). */
	public static @Nullable Home homeOf(ServerPlayer player, int source) {
		if (free(player)) {
			return null;
		}
		Layout layout = layout(player);
		int belt = beltSlot(source);
		if (belt >= 0) {
			return belt < layout.beltHomes().length ? layout.beltHomes()[belt] : null;
		}
		return source >= 0 && source < layout.taken().length ? layout.taken()[source] : null;
	}

	/** Each home's item for {@code player} now, or null when none shows. */
	private static @Nullable List<ItemStack> homes(ServerPlayer player) {
		Layout layout = layout(player);
		Inventory inventory = player.getInventory();
		int selected = inventory.getSelectedSlot();
		int cap = ToolBeltCompat.wears(player) ? Home.values().length : MAX_SHOWN;
		Home backHome = layout.backHome();
		ItemStack back = layout.back();
		Home[] beltHomes = layout.beltHomes();
		List<ItemStack> belt = layout.belt();
		Home[] taken = layout.taken();
		List<ItemStack> homes = new ArrayList<>(Collections.nCopies(Home.values().length, ItemStack.EMPTY));
		int shown = 0;
		if (backHome != null) {
			homes.set(backHome.ordinal(), back.copyWithCount(1));
			shown++;
		}
		for (int i = 0; i < beltHomes.length && shown < cap; i++) {
			if (beltHomes[i] != null) {
				homes.set(beltHomes[i].ordinal(), belt.get(i).copyWithCount(1));
				shown++;
			}
		}
		for (int slot = 0; slot < taken.length && shown < cap; slot++) {
			if (taken[slot] != null && slot != selected) {
				homes.set(taken[slot].ordinal(), inventory.getItem(slot).copyWithCount(1));
				shown++;
			}
		}
		return shown == 0 ? null : homes;
	}

	private static Layout layout(ServerPlayer player) {
		Inventory inventory = player.getInventory();
		Home[] taken = new Home[Inventory.getSelectionSize()];
		boolean[] used = new boolean[Home.values().length];
		// (Vanilla+) the back slot's weapon or tool first: its kind's first home on the back (a pistol, its first home), the
		// hotbar's taking the rest round it; it isn't on the hotbar, so it never shows twice
		ItemStack back = com.jaymospowers.baubles.Baubles.hidden(player, com.jaymospowers.baubles.Baubles.BACK_SLOT) ? ItemStack.EMPTY
			: com.jaymospowers.baubles.Baubles.back(player);
		Kind backKind = kind(back);
		// (the twin harness) a silver blade, the back slot's first, and the sword that rides beside it (a longsword too);
		// with no silver blade, the harness is for longswords, claymores and blades the hips have no room for
		int silver = sword(backKind) && com.jaymospowers.core.damage.SilverSear.silver(back) ? BACK_ITEM : NONE;
		for (int slot = 0; slot < taken.length && silver == NONE; slot++) {
			if (sword(kind(inventory.getItem(slot))) && com.jaymospowers.core.damage.SilverSear.silver(inventory.getItem(slot))) {
				silver = slot;
			}
		}
		int partner = silver != NONE && silver != BACK_ITEM && sword(backKind) ? BACK_ITEM : NONE;
		for (int slot = 0; slot < taken.length && silver != NONE && partner == NONE; slot++) {
			if (slot != silver && sword(kind(inventory.getItem(slot)))) {
				partner = slot;
			}
		}
		if (silver != NONE) {
			used[Home.TWIN_OUTER.ordinal()] = true;
		}
		if (partner != NONE) {
			used[Home.TWIN_INNER.ordinal()] = true;
		}
		boolean onBack = swordsOnBack(player);
		Home backHome = silver == BACK_ITEM ? Home.TWIN_OUTER : partner == BACK_ITEM ? Home.TWIN_INNER : backHome(backKind, used, onBack);
		if (backHome != null) {
			used[backHome.ordinal()] = true;
		}
		// (everyone's tool belt) what hangs in its base slots next: off the hotbar, so it never shows twice
		List<ItemStack> belt = Toolbelt.base(player);
		Home[] beltHomes = new Home[belt.size()];
		for (int i = 0; i < belt.size(); i++) {
			Kind kind = kind(belt.get(i));
			if (kind == null) {
				continue;
			}
			for (Home home : kind.homes(onBack)) {
				if (!used[home.ordinal()]) {
					used[home.ordinal()] = true;
					beltHomes[i] = home;
					break;
				}
			}
		}
		for (int slot = 0; slot < taken.length; slot++) {
			if (slot == silver || slot == partner) {
				taken[slot] = slot == silver ? Home.TWIN_OUTER : Home.TWIN_INNER;
				continue;
			}
			Kind kind = kind(inventory.getItem(slot));
			if (kind == null) {
				continue;
			}
			for (Home home : kind.homes(onBack)) {
				if (!used[home.ordinal()]) {
					used[home.ordinal()] = true;
					taken[slot] = home;
					break;
				}
			}
		}
		return new Layout(back, backHome, beltHomes, belt, taken);
	}

	/**
	 * The home the back slot's item of {@code kind} takes: its first free one on the back (the twin harness counts), else
	 * its first free one; null for none.
	 */
	private static @Nullable Home backHome(@Nullable Kind kind, boolean[] used, boolean onBack) {
		if (kind == null) {
			return null;
		}
		for (Home home : kind.homes(onBack)) {
			if (!used[home.ordinal()] && (home.name().startsWith("BACK") || home.name().startsWith("TWIN"))) {
				return home;
			}
		}
		for (Home home : kind.homes(onBack)) {
			if (!used[home.ordinal()]) {
				return home;
			}
		}
		return null;
	}

	/** Whether {@code kind} hangs in the twin harness: a blade, longsword or claymore. */
	private static boolean sword(@Nullable Kind kind) {
		return kind == Kind.BLADE || kind == Kind.GREATSWORD;
	}

	/**
	 * Hangs {@code stack} in the first free home of its kind in {@code homes} (one item per {@link Home}, in that order), for
	 * {@code body}'s holstered hand ({@link NpcHolster}); the home it took, or null when its kind has none free (or isn't
	 * carried).
	 */
	public static @Nullable Home place(List<ItemStack> homes, ItemStack stack, LivingEntity body) {
		Kind kind = kind(stack);
		if (kind == null || homes.size() < Home.values().length) {
			return null;
		}
		for (Home home : kind.homes(swordsOnBack(body))) {
			if (homes.get(home.ordinal()).isEmpty()) {
				homes.set(home.ordinal(), stack.copyWithCount(1));
				return home;
			}
		}
		return null;
	}

	/** Whether {@code stack} is a weapon or tool the body carries (what the Baubles back slot takes). */
	public static boolean carriedOnBody(ItemStack stack) {
		return kind(stack) != null;
	}

	/** Which kind of carried thing {@code stack} is, or null if it isn't shown on the body. */
	public static @Nullable Kind kind(ItemStack stack) {
		if (stack.isEmpty() || com.jaymospowers.power.arsenal.Summoned.is(stack)) {
			return null;
		}
		if (stack.getItem() instanceof ShieldItem) {
			return Kind.SHIELD;
		}
		if (OldGuns.is(stack)) {
			return GunBlast.Gun.of(stack) == GunBlast.Gun.FLINTLOCK ? Kind.PISTOL : Kind.LONG;
		}
		if (stack.getItem() instanceof ProjectileWeaponItem || stack.getItem() instanceof TridentItem || stack.is(ItemTags.SPEARS)) {
			return Kind.LONG;
		}
		if (stack.is(ItemTags.AXES)) {
			return Kind.AXE;
		}
		if (stack.is(ItemTags.PICKAXES) || stack.is(ItemTags.SHOVELS) || stack.is(ItemTags.HOES)) {
			return Kind.TOOL;
		}
		if (com.jaymospowers.gear.WeaponKind.of(stack) == com.jaymospowers.gear.WeaponKind.GREATSWORD) {
			return Kind.GREATSWORD;
		}
		if (stack.is(ItemTags.SWORDS) || stack.getItem() instanceof MaceItem || stack.has(DataComponents.WEAPON)) {
			return Kind.BLADE;
		}
		return null;
	}
}
