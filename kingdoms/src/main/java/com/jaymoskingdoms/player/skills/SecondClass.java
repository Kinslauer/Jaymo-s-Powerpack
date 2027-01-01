package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.player.faith.Patrons;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.player.Player;

/**
 * A second class, learned late (fifth edition's multiclassing). Once a player has a first class and has learned a second-class
 * perk in the skill tree (any pillar's, at level 15: Andy swapped it in for the Skeleton Lord), a <b>master</b> of a class (a villager of the trade
 * the class grows from, at profession level {@link #MASTER_LEVEL}, the top rung) will teach it for {@link #FEE_SILVER} silver:
 * sneak and use the master with an empty hand ({@link ClassTeachers}). A class with something to pick (a patron, an oath, a
 * foe, a first spell) opens the class screen on that class alone, and the lesson is paid when the pick is sealed.
 * <p>
 * The second class climbs slower: its perks, pools and spell power are {@link Classes#SECOND_SHARE} of the first class's
 * ({@link Classes#share}). Both classes' abilities work: the class key {@code J} answers the first; the second class's own key
 * (Right Alt unless rebound) answers the second ({@link Abilities#second}), each with sneak as before. The Sorcerer is never a second class:
 * Andy (2026-12-02): "Sorcerer CANNOT be multiclassed. it is natural attunement so you cant learn that". No master teaches
 * it ({@link #may}); a Sorcerer born to it may still learn a second class. The Writ of Rebirth unmakes both classes (and the paths and
 * feats with them).
 */
public final class SecondClass {
	/** The profession level of a master (the top rung of the villager ladder). */
	static final int MASTER_LEVEL = 5;
	/** What the lesson costs. */
	public static final int FEE_SILVER = 60;
	/**
	 * (class trees, Andy's page note) What a first class costs a player who started with none: any villager of a trade that
	 * grows the class (any rung, not only a master) teaches it.
	 */
	public static final int FIRST_FEE_SILVER = 10;
	/** The trades that grow each class. */
	private static final Map<PlayerClass, Set<ResourceKey<VillagerProfession>>> MASTERS = new EnumMap<>(PlayerClass.class);

	static {
		MASTERS.put(PlayerClass.THIEF, Set.of(VillagerProfession.CARTOGRAPHER, VillagerProfession.LEATHERWORKER));
		MASTERS.put(PlayerClass.WARLORD, Set.of(VillagerProfession.ARMORER, VillagerProfession.WEAPONSMITH));
		MASTERS.put(PlayerClass.MAGE, Set.of(VillagerProfession.LIBRARIAN));
		MASTERS.put(PlayerClass.BRUTE, Set.of(VillagerProfession.BUTCHER, VillagerProfession.TOOLSMITH));
		MASTERS.put(PlayerClass.MARKSMAN, Set.of(VillagerProfession.FLETCHER));
		MASTERS.put(PlayerClass.RIDER, Set.of(VillagerProfession.SHEPHERD, VillagerProfession.LEATHERWORKER));
		MASTERS.put(PlayerClass.CLERIC, Set.of(VillagerProfession.CLERIC));
		MASTERS.put(PlayerClass.DRUID, Set.of(VillagerProfession.FARMER, VillagerProfession.SHEPHERD));
		MASTERS.put(PlayerClass.MONK, Set.of(VillagerProfession.MASON, VillagerProfession.CARTOGRAPHER));
		MASTERS.put(PlayerClass.PALADIN, Set.of(VillagerProfession.CLERIC, VillagerProfession.ARMORER));
		MASTERS.put(PlayerClass.RANGER, Set.of(VillagerProfession.FLETCHER, VillagerProfession.BUTCHER));
		// the Hunter: the swordsmith who forges a hunter's blades, and the butcher who knows what a monster is made of
		MASTERS.put(PlayerClass.HUNTER, Set.of(VillagerProfession.WEAPONSMITH, VillagerProfession.BUTCHER));
		MASTERS.put(PlayerClass.WARLOCK, Set.of(VillagerProfession.LIBRARIAN));
		// no Sorcerer: an element is born in one, never taught (Andy's ruling)
		MASTERS.put(PlayerClass.ARTIFICER, Set.of(VillagerProfession.ARMORER, VillagerProfession.CLERIC));
		MASTERS.put(PlayerClass.TINKERER, Set.of(VillagerProfession.TOOLSMITH, VillagerProfession.WEAPONSMITH, VillagerProfession.ARMORER));
	}

	/** The class each player was offered with options to pick, until they seal it (or walk off). */
	private static final Map<UUID, PlayerClass> PENDING = new HashMap<>();
	/** The same, for a first class taught to a player who started with none. */
	private static final Map<UUID, PlayerClass> PENDING_FIRST = new HashMap<>();

	private SecondClass() {
	}

	/** Player → server: the second class's key was pressed ({@code sneak}: with sneak too). */
	public record Key(boolean sneak) implements CustomPacketPayload {
		public static final Type<Key> TYPE = new Type<>(JaymosKingdoms.id("second_key"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Key> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeBoolean(p.sneak), buf -> new Key(buf.readBoolean()));

		@Override
		public Type<Key> type() {
			return TYPE;
		}
	}

	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Key.TYPE, Key.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Key.TYPE, (payload, context) -> context.server().execute(() -> {
			if (context.player().isAlive() && !context.player().isSpectator()) {
				Abilities.second(context.player(), payload.sneak());
			}
		}));
	}

	static void clear() {
		PENDING.clear();
		PENDING_FIRST.clear();
	}

	/** The classes unmade with the character. */
	static void unmake(ServerPlayer player) {
		PENDING.remove(player.getUUID());
		PENDING_FIRST.remove(player.getUUID());
	}

	/** Whether {@code player} may take {@code cls} as a second class now. */
	public static boolean may(ServerPlayer player, PlayerClass cls) {
		PlayerClass first = Classes.classOf(player);
		// (Andy's skill-tree locks) a second-class perk (any pillar's, at level 15) stands in for the Skeleton Lord
		// (Black Panther pick A8) a god's priest and a demon's Warlock are never one person
		boolean godAndDemon = first == PlayerClass.CLERIC && cls == PlayerClass.WARLOCK || first == PlayerClass.WARLOCK && cls == PlayerClass.CLERIC;
		// Andy: "Sorcerer CANNOT be multiclassed": born to it, never taught
		if (cls == PlayerClass.SORCERER) {
			return false;
		}
		return first != null && first != cls && !godAndDemon && Classes.second(player) == null && (player.isCreative() || unlocked(player));
	}

	/** Whether multiclassing is open to {@code player}: a second-class perk in any pillar (both sides). */
	public static boolean unlocked(Player player) {
		Skills.Progress p = Skills.of(player);
		return p.rank(Skills.Perk.SECOND_SURVIVAL) > 0 || p.rank(Skills.Perk.SECOND_STEALTH) > 0 || p.rank(Skills.Perk.SECOND_STRENGTH) > 0;
	}

	/** The classes {@code villager}'s trade grows. */
	static List<PlayerClass> grows(Villager villager) {
		List<PlayerClass> out = new ArrayList<>();
		for (Map.Entry<PlayerClass, Set<ResourceKey<VillagerProfession>>> e : MASTERS.entrySet()) {
			if (e.getValue().stream().anyMatch(p -> villager.getVillagerData().profession().is(p))) {
				out.add(e.getKey());
			}
		}
		return out;
	}

	/** The trades whose masters teach {@code cls}, as one line (both sides). */
	public static Component teachers(PlayerClass cls) {
		net.minecraft.network.chat.MutableComponent out = Component.empty();
		MASTERS.getOrDefault(cls, Set.of()).stream().map(k -> k.identifier().getPath()).sorted().forEach(trade -> {
			if (!out.getSiblings().isEmpty()) {
				out.append(", ");
			}
			out.append(Component.translatable("entity.minecraft.villager." + trade));
		});
		return out;
	}

	/** The option kinds ("learn:cleric") {@code master} offers {@code player} now. */
	public static List<String> offers(ServerPlayer player, Villager master) {
		List<String> out = new ArrayList<>();
		if (Classes.classless(player)) {
			// (class trees) no class yet: any villager of a class's trade teaches it as the first
			if (!master.isBaby()) {
				for (Map.Entry<PlayerClass, Set<ResourceKey<VillagerProfession>>> e : MASTERS.entrySet()) {
					if (e.getValue().stream().anyMatch(p -> master.getVillagerData().profession().is(p))) {
						out.add("first:" + e.getKey().key());
					}
				}
			}
			return out;
		}
		if (master.isBaby() || master.getVillagerData().level() < MASTER_LEVEL) {
			return out;
		}
		for (Map.Entry<PlayerClass, Set<ResourceKey<VillagerProfession>>> e : MASTERS.entrySet()) {
			if (e.getValue().stream().anyMatch(p -> master.getVillagerData().profession().is(p)) && may(player, e.getKey())) {
				out.add("learn:" + e.getKey().key());
			}
		}
		return out;
	}

	/** The class a "learn:..." or "first:..." kind teaches. */
	static PlayerClass classOf(String kind) {
		return PlayerClass.byKey(kind.substring(kind.indexOf(':') + 1));
	}

	/** (class trees) {@code player}, who started with no class, took a teacher's offer of a first class. */
	public static void acceptFirst(ServerPlayer player, LivingEntity teacher, String kind) {
		PlayerClass cls = classOf(kind);
		if (cls == null || !Classes.classless(player) || !Money.canPay(player, Money.worth(FIRST_FEE_SILVER))) {
			return;
		}
		if (cls.options.isEmpty()) {
			teachFirst(player, teacher, cls, "");
			return;
		}
		PENDING_FIRST.put(player.getUUID(), cls);
		if (ServerPlayNetworking.canSend(player, Classes.Open.TYPE)) {
			ServerPlayNetworking.send(player, new Classes.Open(false, cls.ordinal() + 1));
		}
	}

	private static void teachFirst(ServerPlayer player, @org.jspecify.annotations.Nullable LivingEntity teacher, PlayerClass cls, String option) {
		if (!Classes.classless(player) || !Money.charge(player, Money.worth(FIRST_FEE_SILVER))) {
			return;
		}
		Classes.set(player, cls, option);
		if (teacher != null) {
			Speech.tell(player.level(), teacher, player, Component.translatable("talk.jaymoskingdoms.teacher.learned", Component.translatable("class.jaymoskingdoms." + cls.key())), Speech.GOLD);
		}
	}

	/** {@code player} took a master's offer: the class screen opens if there is a pick to make, else the lesson is given. */
	public static void accept(ServerPlayer player, LivingEntity master, String kind) {
		PlayerClass cls = classOf(kind);
		if (cls == null || !may(player, cls) || !Money.canPay(player, Money.worth(FEE_SILVER))) {
			return;
		}
		if (cls.options.isEmpty()) {
			teach(player, master, cls, "");
			return;
		}
		PENDING.put(player.getUUID(), cls);
		if (ServerPlayNetworking.canSend(player, Classes.Open.TYPE)) {
			ServerPlayNetworking.send(player, new Classes.Open(false, cls.ordinal() + 1));
		}
	}

	/** The class screen came back with the pick: the lesson is paid and given. */
	static void chosen(ServerPlayer player, PlayerClass cls, String option) {
		if (PENDING_FIRST.get(player.getUUID()) == cls) {
			PENDING_FIRST.remove(player.getUUID());
			teachFirst(player, null, cls, option);
			return;
		}
		if (PENDING.remove(player.getUUID()) != cls || !may(player, cls) || !Money.canPay(player, Money.worth(FEE_SILVER))) {
			return;
		}
		teach(player, null, cls, option);
	}

	private static void teach(ServerPlayer player, LivingEntity master, PlayerClass cls, String option) {
		if (!Money.charge(player, Money.worth(FEE_SILVER))) {
			return;
		}
		learn(player, cls, option);
		ServerLevel level = player.level();
		if (master != null) {
			Speech.tell(level, master, player, Component.translatable("talk.jaymoskingdoms.teacher.learned", Component.translatable("class.jaymoskingdoms." + cls.key())), Speech.GOLD);
		}
	}

	/** Makes {@code cls} {@code player}'s second class (no payment, no check: the master has done both). */
	static void learn(ServerPlayer player, PlayerClass cls, String option) {
		player.setAttached(Classes.SECOND, new Classes.Chosen(cls.key(), option, List.of(), 0));
		// a caster's spells go on the one staff, after the first class's
		List<String> add = Classes.startingSpells(cls, option);
		Classes.Chosen first = Classes.of(player);
		if (!add.isEmpty()) {
			List<String> merged = new ArrayList<>(first.spells());
			for (String spell : add) {
				if (!merged.contains(spell)) {
					merged.add(spell);
				}
			}
			player.setAttached(Classes.CLASS, new Classes.Chosen(first.cls(), first.option(), List.copyOf(merged), first.selected()));
		}
		Classes.refresh(player);
		// one patron at a time: the first one sworn keeps the oath (a Warlock's pact is a demon's, and always its own)
		boolean patronClass = cls == PlayerClass.CLERIC;
		Classes.begin(player, cls, patronClass && Patrons.of(player) != null ? "" : option);
		ServerLevel level = player.level();
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.7F, 0.8F);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.class.second", Component.translatable("class.jaymoskingdoms." + cls.key()),
			Math.round(Classes.SECOND_SHARE * 100), Component.keybind("key.jaymoskingdoms.imbue"), Component.keybind("key.jaymoskingdoms.second_class")).withStyle(net.minecraft.ChatFormatting.GOLD));
	}
}
