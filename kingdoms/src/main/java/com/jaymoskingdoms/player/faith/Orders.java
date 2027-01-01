package com.jaymoskingdoms.player.faith;

import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.FactionType;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.FarRealms;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.GreatWars;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.Tempers;
import com.jaymoskingdoms.Withdrawals;
import com.jaymoskingdoms.colossus.DivineDuel;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.CampfireBlock;
import org.jspecify.annotations.Nullable;

/** Each old faith keeps its own pilgrimage. A broken patron stays dead across all dimensions and lives. */
public final class Orders {
	private static final AttachmentType<List<String>> DEAD = AttachmentRegistry.create(JaymosKingdoms.id("fallen_patrons"),
		b -> b.persistent(Codec.STRING.listOf()));
	private static final AttachmentType<Map<String, Integer>> RECORD = AttachmentRegistry.create(JaymosKingdoms.id("religious_orders"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)).copyOnDeath());
	private static final AttachmentType<Map<String, String>> TOWNS = AttachmentRegistry.create(JaymosKingdoms.id("town_orders"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.STRING)));
	private static final String KEY = "message.jaymoskingdoms.order.";
	private Orders() {}

	private static final AttachmentType<String> ANGER = AttachmentRegistry.create(JaymosKingdoms.id("angry_patron"),
		b -> b.persistent(Codec.STRING));
	private static final AttachmentType<Long> NEWS_DAY = AttachmentRegistry.create(JaymosKingdoms.id("patron_news_day"),
		b -> b.persistent(Codec.LONG));

	public static void wrath(ServerPlayer sp, String cause) {
		Patron p = Patrons.of(sp);
		if (p == null || dead(sp.level().getServer(), p)) {
			return;
		}
		var server = sp.level().getServer();
		String result = PowersCompat.patronOffering(server, cause);
		if ("nearer".equals(result) || "called".equals(result)) {
			server.overworld().setAttached(ANGER, p.key);
			server.overworld().setAttached(NEWS_DAY, Patrons.today(server));
			tell(sp, p, "wrath." + result);
		}
	}

	public static @Nullable Patron news(MinecraftServer server) {
		var home = server.overworld();
		return home.getAttachedOrElse(NEWS_DAY, -10L) >= Patrons.today(server) - 1 ? Patron.byKey(home.getAttached(ANGER)) : null;
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("Faith records: {}, {}, {}", DEAD, RECORD, TOWNS);
		DivineDuel.register();
	}

	public static boolean dead(MinecraftServer server, @Nullable Patron p) {
		return p != null && p.seven && server.overworld().getAttachedOrElse(DEAD, List.of()).contains(p.key);
	}

	private static int read(ServerPlayer sp, String key) {
		return sp.getAttachedOrElse(RECORD, Map.of()).getOrDefault(key, 0);
	}

	private static void record(ServerPlayer sp, String key, int value) {
		Map<String, Integer> copy = new HashMap<>(sp.getAttachedOrElse(RECORD, Map.of()));
		copy.put(key, value);
		sp.setAttached(RECORD, Map.copyOf(copy));
	}

	private static void tell(ServerPlayer sp, Patron p, String line) {
		sp.sendSystemMessage(Component.translatable(KEY + line, Patrons.coloured(p), Component.translatable(KEY + "name." + p.key)));
	}

	static void report(ServerPlayer sp, Patron p) {
		if (Patrons.of(sp) == p) {
			int stage = read(sp, p.key);
			tell(sp, p, stage == 2 && read(sp, "deed/" + p.key) == 0 ? "quest." + p.key : "stage." + stage);
		}
	}

	static void offered(ServerPlayer sp, Patron p) {
		if (read(sp, p.key) == 0) {
			record(sp, p.key, 1);
		}
		report(sp, p);
	}

	/** A witness from the settlement gives the pilgrim the words of the rite. */
	public static void witness(ServerPlayer sp, Patron p) {
		if (Patrons.of(sp) == p && read(sp, p.key) == 1) {
			record(sp, p.key, 2);
			report(sp, p);
		}
	}

	/** These are the same deeds the faith already recognises. The favour cap never blocks a quest. */
	static void deed(ServerPlayer sp, Patron p, String kind) {
		if (read(sp, p.key) != 2 || read(sp, "deed/" + p.key) != 0) return;
		boolean done = switch (p) {
			case HEARTHKEEPER -> kind.equals("tended") || kind.equals("brought_round") || kind.equals("kept_child");
			case ANVIL_FATHER -> kind.equals("deep_ore") || kind.equals("masterwork");
			case DEEP_MOTHER -> kind.equals("sea");
			case GREEN_HUNTSMAN -> kind.equals("carcass") || kind.equals("wild_beast") || kind.equals("legend");
			case LANTERN_WARDEN -> kind.equals("undead_night") || kind.equals("vampire");
			case CROWNED_SUN -> kind.equals("royal_quest") || kind.equals("siege");
			case ASH_WHISPERER -> kind.equals("lock") || kind.equals("unseen_theft");
			case TRUTH -> kind.equals("kept_word") || kind.equals("accusation") || kind.equals("rite");
		};
		if (done) {
			record(sp, "deed/" + p.key, 1);
			report(sp, p);
		}
	}

	static void victory(ServerPlayer sp, Patron p) {
		if (dead(sp.level().getServer(), p)) {
			return;
		}
		record(sp, "victory/" + p.key, 1);
		if (Patrons.of(sp) == p && read(sp, p.key) == 3) {
			record(sp, p.key, 4);
			report(sp, p);
		}
	}

	/** A spent shrine can be dedicated to another patron on the next use. */
	static boolean silent(ServerPlayer sp, BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
		Patron p = state.getValue(Shrine.DEDICATION).patron();
		if (!dead(sp.level().getServer(), p)) {
			return false;
		}
		sp.level().setBlock(pos, state.setValue(Shrine.DEDICATION, Shrine.Dedication.NONE), 3);
		tell(sp, p, "silent");
		return true;
	}

	static boolean use(ServerPlayer sp, BlockPos pos, Patron p, ItemStack stack) {
		if (stack.getItem() == Items.NETHER_STAR) {
			if (!p.seven || read(sp, "victory/" + p.key) == 0) {
				tell(sp, p, p.seven ? "unproven" : "truth");
			} else {
				DivineDuel.challenge(sp, pos, p);
			}
			return true;
		}
		if (stack.getItem() != Items.TORCH || Patrons.of(sp) != p) {
			return false;
		}
		int stage = read(sp, p.key);
		if (stage != 2 || read(sp, "deed/" + p.key) == 0) {
			report(sp, p);
			return true;
		}
		var level = sp.level();
		var server = level.getServer();
		Faction town = Factions.at(server, level, pos);
		if (town == null || town.type() == FactionType.BARBARIAN) {
			tell(sp, p, "town");
			return true;
		}
		for (BlockPos fire : List.of(pos.east(), pos.west())) {
			var block = level.getBlockState(fire);
			if (!(block.getBlock() instanceof CampfireBlock) || !block.getValue(CampfireBlock.LIT)) {
				tell(sp, p, "fires");
				return true;
			}
		}
		Faction.Member member = town.member(sp.getUUID());
		if (dedication(server, town) != p && town.leader().filter(sp.getUUID()::equals).isEmpty()
			&& (member == null || !Withdrawals.lord(member))) {
			tell(sp, p, "member");
			return true;
		}
		var home = server.overworld();
		String id = Integer.toString(town.id());
		Map<String, String> towns = new HashMap<>(home.getAttachedOrElse(TOWNS, Map.of()));
		Patron prior = Patron.byKey(towns.get(id));
		if ((FarRealms.truth(server, town) || GreatWars.creed(server, town) == GreatWars.Creed.FAITH
			|| Tempers.of(town) == Tempers.Temper.NOBLE_TYRANT) && p != Patron.TRUTH) {
			tell(sp, Patron.TRUTH, "claimed");
			return true;
		}
		if (prior != null && prior != p && !dead(server, prior)) {
			tell(sp, prior, "claimed");
			return true;
		}
		towns.put(id, p.key);
		home.setAttached(TOWNS, Map.copyOf(towns));
		stack.consume(1, sp);
		record(sp, p.key, 3);
		Patrons.gain(sp, Patrons.DEED_GREAT);
		Fx.ring(level, net.minecraft.world.phys.Vec3.atCenterOf(pos), 4.0F, p.colour & 0xFFFFFF);
		report(sp, p);
		return true;
	}

	static @Nullable Patron dedication(MinecraftServer server, Faction town) {
		Patron p = Patron.byKey(server.overworld().getAttachedOrElse(TOWNS, Map.of()).get(Integer.toString(town.id())));
		return dead(server, p) ? null : p;
	}

	public static @Nullable Patron local(ServerPlayer sp) {
		var server = sp.level().getServer();
		Faction town = Factions.at(server, sp.level(), sp.blockPosition());
		return town == null ? null : dedication(server, town);
	}

	/** {@code killer} has killed {@code p}, for good; {@code falls}: a world falls for it. */
	public static void fallen(ServerPlayer killer, Patron p, boolean falls) {
		var server = killer.level().getServer();
		if (!p.seven || dead(server, p)) {
			return;
		}
		var home = server.overworld();
		var fallen = new java.util.ArrayList<>(home.getAttachedOrElse(DEAD, List.of()));
		fallen.add(p.key);
		home.setAttached(DEAD, List.copyOf(fallen));
		record(killer, "portion/" + p.key, 1);
		for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
			release(sp);
			sp.sendSystemMessage(Component.translatable(KEY + (falls ? "fallen" : "fallen_ended"), killer.getDisplayName(), Patrons.coloured(p)));
		}
		tell(killer, p, "portion." + p.key);
	}

	static void release(ServerPlayer sp) {
		Patron p = Patrons.of(sp);
		if (dead(sp.level().getServer(), p)) {
			Patrons.forsake(sp);
			Blessings.forget(sp.getUUID());
			Blessings.refresh(sp);
			tell(sp, p, "free");
		}
	}

	/** Called once a second by Patrons. A portion endures, a weapon's gifts last only a few seconds after putting it away. */
	static void tick(ServerPlayer sp) {
		if (!sp.hasAttached(RECORD)) {
			return;
		}
		Patron sworn = Patrons.of(sp);
		Map<String, Integer> progress = sp.getAttachedOrElse(RECORD, Map.of());
		for (Patron p : Patron.values()) {
			boolean portion = progress.containsKey("portion/" + p.key);
			if (!portion && p != sworn) {
				continue;
			}
			int rank = progress.getOrDefault(p.key, 0) - 1;
			if (!portion && (rank < 1 || sp.getMainHandItem().isEmpty()
				|| !net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(sp.getMainHandItem().getItem())
					.equals(net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymospowers", PatronChampions.weaponId(p))))) {
				continue;
			}
			var gift = switch (p) {
				case HEARTHKEEPER -> MobEffects.REGENERATION;
				case ANVIL_FATHER -> MobEffects.HASTE;
				case DEEP_MOTHER -> MobEffects.WATER_BREATHING;
				case GREEN_HUNTSMAN -> MobEffects.SPEED;
				case LANTERN_WARDEN -> MobEffects.NIGHT_VISION;
				case CROWNED_SUN -> MobEffects.STRENGTH;
				case ASH_WHISPERER -> MobEffects.FIRE_RESISTANCE;
				case TRUTH -> MobEffects.RESISTANCE;
			};
			sp.addEffect(new MobEffectInstance(gift, p == Patron.LANTERN_WARDEN ? 260 : 60, 0, true, false, true));
			if (!portion && rank >= 2) {
				sp.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 50, p == Patron.TRUTH ? 1 : 0, true, false, false));
				if (rank >= 3) {
					sp.addEffect(new MobEffectInstance(MobEffects.HASTE, 50, 1, true, false, false));
				}
			}
		}
	}
}
