package com.jaymoskingdoms.client.mixin.mca;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.jaymoskingdoms.Professions;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import net.conczin.mca.client.gui.MCAButton;
import net.conczin.mca.client.gui.MCAScreens;
import net.conczin.mca.resources.Resources;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * (0.5.21) MCA's Professions menu (villager, guard, archer) also offers the settlement's jobs: builder, farmer, miner,
 * woodcutter, one row each below MCA's own. The server answers them ({@code McaCommandMixin}). (0.5.29) The main page
 * offers Quests. (0.7.454) The Interact page offers Ask the Way, which opens a page of places ({@code McaWayPageMixin}).
 * The Interact page's Follow Me, Stay Here and Go About Your Day are replaced by Orders, which opens the orders screen
 * ({@code Followers}) for that villager.
 */
@Mixin(MCAScreens.class)
abstract class McaScreensMixin {
	@Shadow
	@Final
	private Map<String, MCAButton[]> buttons;

	/** (0.5.29) The main page's Quests button. */
	private static final String QUESTS = "gui.button.quests";
	/** (0.7.55) A tailor's Change Clothes button ({@code Tailors}). */
	private static final String TAILOR = "gui.button.tailor";
	/** (0.7.69) A tailor's Costume Table and costumes sewn to order ({@code TailorCostumes}; only with Jaymo's Powers). */
	private static final String COSTUME_TABLE = "gui.button.costume_table", COSTUME = "gui.button.costume";
	/** A tailor mends a torn costume ({@code TailorCostumes.mend}; only with Jaymo's Powers). */
	private static final String COSTUME_MEND = "gui.button.costume_mend";
	/** (Village mods patch 5) A tailor sews the trades' hats ({@code TailorHats}; only with Jaymo's Powers). */
	private static final String TRADE_HAT = "gui.button.trade_hat";
	/** A tailor sews the hunter's leathers and the alchemist's coat ({@code TailorWear}; only with Jaymo's Powers). */
	private static final String TAILOR_WEAR = "gui.button.tailor_wear";
	/** A tailor's chair: a cut, a trim, a crop or a dye ({@code HairSalon}). */
	private static final String HAIRCUT = "gui.button.haircut", HAIR_BASKET = "gui.button.hair_basket";
	/** The monastery herbalist's belt charms ({@code HerbalistWares}; only with Jaymo's Powers). The client can't see a villager's role, so the server checks it. */
	private static final String HERBALIST_WARES = "gui.button.herbalist_wares";
	/** How many rows of buttons MCA's own main page has (talk ... family tree): Quests goes under them. */
	private static final int MAIN_ROWS = 6;

	/** (0.7.454) Interact's Ask the Way, the page it opens, and the places on it ({@code Directions.Place}). */
	private static final String WAY = "gui.button.way", WAY_PAGE = "way";
	private static final String[] PLACES = {"healer", "butcher", "smith", "tavern", "stables", "ruler", "changer", "emeralds", "news", "well", "spring", "home"};
	/** The Shops page Ask the Way opens (Andy's storefronts, 2026-12-27), and what's on it. */
	private static final String SHOPS = "gui.button.way.shops", SHOPS_PAGE = "way_shops";
	private static final String[] SHOP_PLACES = {"general", "bakery", "tailor", "apothecary", "arms", "pawn", "books", "jewels", "hall"};
	/** The Interact row Ask the Way goes on: under MCA's own (gift ... professions on row 8). */
	private static final int WAY_ROW = 8;
	/** MCA's Follow Me, Stay Here and Go About Your Day, which Orders replaces; the row Orders goes on; the last row of MCA's own that stays put. */
	private static final String FOLLOW = "gui.button.follow", STAY = "gui.button.stay", MOVE = "gui.button.move", ORDERS = "gui.button.orders";
	private static final int ORDERS_ROW = 3, OWN_ROWS_END = 4;

	/** How many rows of buttons MCA's own Professions page has. */
	private static final int MCA_ROWS = 3;

	@Inject(method = "apply(Ljava/util/Map;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V", at = @At("TAIL"))
	private void jaymoskingdoms$jobs(Map<Identifier, JsonElement> data, ResourceManager manager, ProfilerFiller profiler, CallbackInfo ci) {
		jaymoskingdoms$quests();
		jaymoskingdoms$way();
		MCAButton[] page = this.buttons.get("professions");
		if (page == null) {
			return;
		}
		// (MCA's own: the back arrow and villager on row 0, guard and archer on rows 1 and 2)
		int row = MCA_ROWS - 1;
		List<MCAButton> all = new ArrayList<>(Arrays.asList(page));
		StringBuilder json = new StringBuilder("[");
		for (String job : Professions.JOBS) {
			String id = "gui.button.profession." + job;
			if (all.stream().anyMatch(b -> b.identifier().equals(id))) {
				continue;
			}
			row++;
			json.append(json.length() > 1 ? "," : "").append("{\"identifier\":\"").append(id).append("\",\"x\":-90,\"y\":10,\"row\":").append(row)
				.append(",\"width\":80,\"height\":20,\"notifyServer\":true,\"targetServer\":false,\"constraints\":\"\"}");
		}
		all.addAll(Arrays.asList(Resources.GSON.fromJson(json.append("]").toString(), MCAButton[].class)));
		this.buttons.put("professions", all.toArray(MCAButton[]::new));
	}

	/** (0.5.29) The main page's Quests button, under MCA's own rows (the server opens the villager's quests). */
	private void jaymoskingdoms$quests() {
		MCAButton[] page = this.buttons.get("main");
		if (page == null || Arrays.stream(page).anyMatch(b -> b.identifier().equals(QUESTS))) {
			return;
		}
		int row = MAIN_ROWS;
		// (0.7.55) and Change Clothes under it, shown only on a tailor (McaTailorButtonMixin)
		String json = "[{\"identifier\":\"" + QUESTS + "\",\"x\":-90,\"y\":10,\"row\":" + row
			+ ",\"width\":80,\"height\":20,\"notifyServer\":true,\"targetServer\":false,\"constraints\":\"adult\",\"hideOnFail\":true},"
			+ "{\"identifier\":\"" + TAILOR + "\",\"x\":-90,\"y\":10,\"row\":" + (row + 1)
			+ ",\"width\":80,\"height\":20,\"notifyServer\":true,\"targetServer\":false,\"constraints\":\"adult\",\"hideOnFail\":true},"
			// (0.7.69) and the tailor's costume work under it
			+ "{\"identifier\":\"" + COSTUME + "\",\"x\":-90,\"y\":10,\"row\":" + (row + 2)
			+ ",\"width\":80,\"height\":20,\"notifyServer\":true,\"targetServer\":false,\"constraints\":\"adult\",\"hideOnFail\":true},"
			+ "{\"identifier\":\"" + COSTUME_TABLE + "\",\"x\":-90,\"y\":10,\"row\":" + (row + 3)
			+ ",\"width\":80,\"height\":20,\"notifyServer\":true,\"targetServer\":false,\"constraints\":\"adult\",\"hideOnFail\":true},"
			+ "{\"identifier\":\"" + TRADE_HAT + "\",\"x\":-90,\"y\":10,\"row\":" + (row + 4)
			+ ",\"width\":80,\"height\":20,\"notifyServer\":true,\"targetServer\":false,\"constraints\":\"adult\",\"hideOnFail\":true},"
			+ "{\"identifier\":\"" + HERBALIST_WARES + "\",\"x\":-90,\"y\":10,\"row\":" + (row + 5)
			+ ",\"width\":80,\"height\":20,\"notifyServer\":true,\"targetServer\":false,\"constraints\":\"adult\",\"hideOnFail\":true},"
			+ "{\"identifier\":\"" + COSTUME_MEND + "\",\"x\":-90,\"y\":10,\"row\":" + (row + 6)
			+ ",\"width\":80,\"height\":20,\"notifyServer\":true,\"targetServer\":false,\"constraints\":\"adult\",\"hideOnFail\":true},"
			+ "{\"identifier\":\"" + TAILOR_WEAR + "\",\"x\":-90,\"y\":10,\"row\":" + (row + 7)
			+ ",\"width\":80,\"height\":20,\"notifyServer\":true,\"targetServer\":false,\"constraints\":\"adult\",\"hideOnFail\":true},"
			+ "{\"identifier\":\"" + HAIRCUT + "\",\"x\":-90,\"y\":10,\"row\":" + (row + 8)
			+ ",\"width\":80,\"height\":20,\"notifyServer\":true,\"targetServer\":false,\"constraints\":\"adult\",\"hideOnFail\":true},"
			+ "{\"identifier\":\"" + HAIR_BASKET + "\",\"x\":-90,\"y\":10,\"row\":" + (row + 9)
			+ ",\"width\":80,\"height\":20,\"notifyServer\":true,\"targetServer\":false,\"constraints\":\"adult\",\"hideOnFail\":true}]";
		List<MCAButton> all = new ArrayList<>(Arrays.asList(page));
		all.addAll(Arrays.asList(Resources.GSON.fromJson(json, MCAButton[].class)));
		this.buttons.put("main", all.toArray(MCAButton[]::new));
	}

	/** (0.7.454) Interact's Ask the Way, and its page: a back arrow and one row for each place. */
	private void jaymoskingdoms$way() {
		MCAButton[] interact = this.buttons.get("interact");
		if (interact == null || Arrays.stream(interact).anyMatch(b -> b.identifier().equals(WAY))) {
			return;
		}
		// Orders takes the place of MCA's Follow Me, Stay Here and Go About Your Day (rows 3 and 4): one button that opens the
		// orders screen (McaWayPageMixin), and what lay below moves up a row
		List<MCAButton> all = new ArrayList<>();
		for (MCAButton b : interact) {
			String id = b.identifier();
			if (id.equals(FOLLOW) || id.equals(STAY) || id.equals(MOVE)) {
				continue;
			}
			JsonObject o = Resources.GSON.toJsonTree(b).getAsJsonObject();
			int row = o.get("row").getAsInt();
			if (row > OWN_ROWS_END) {
				o.addProperty("row", row - 1);
			}
			all.add(Resources.GSON.fromJson(o, MCAButton.class));
		}
		all.addAll(Arrays.asList(Resources.GSON.fromJson("[{\"identifier\":\"" + ORDERS + "\",\"x\":-90,\"y\":10,\"row\":" + ORDERS_ROW
			+ ",\"width\":80,\"height\":20,\"notifyServer\":false,\"targetServer\":false,\"constraints\":\"\"}]", MCAButton[].class)));
		all.addAll(Arrays.asList(Resources.GSON.fromJson("[{\"identifier\":\"" + WAY + "\",\"x\":-90,\"y\":10,\"row\":" + WAY_ROW
			+ ",\"width\":80,\"height\":20,\"notifyServer\":false,\"targetServer\":false,\"constraints\":\"\"}]", MCAButton[].class)));
		// (0.7.454) and the actions moved off the talk menu under it (InteractActions; McaActionButtonsMixin shows only those
		// that apply, stacked under Ask the Way)
		StringBuilder acts = new StringBuilder("[");
		for (int i = 0; i < com.jaymoskingdoms.InteractActions.ALL.size(); i++) {
			acts.append(i > 0 ? "," : "").append("{\"identifier\":\"gui.button.act.").append(com.jaymoskingdoms.InteractActions.ALL.get(i))
				.append("\",\"x\":-90,\"y\":10,\"row\":").append(WAY_ROW + 1 + i)
				.append(",\"width\":80,\"height\":20,\"notifyServer\":true,\"targetServer\":false,\"constraints\":\"\"}");
		}
		all.addAll(Arrays.asList(Resources.GSON.fromJson(acts.append("]").toString(), MCAButton[].class)));
		this.buttons.put("interact", all.toArray(MCAButton[]::new));
		this.buttons.put(WAY_PAGE, jaymoskingdoms$places(",{\"identifier\":\"" + SHOPS + "\",\"x\":-90,\"y\":10,\"row\":0"
			+ ",\"width\":80,\"height\":20,\"notifyServer\":false,\"targetServer\":false,\"constraints\":\"\"}", 1, PLACES));
		this.buttons.put(SHOPS_PAGE, jaymoskingdoms$places("", 0, SHOP_PLACES));
	}

	/** A page of places to ask the way to: a back arrow, {@code first}, and a row for each of {@code places} from {@code row}. */
	private static MCAButton[] jaymoskingdoms$places(String first, int row, String[] places) {
		StringBuilder json = new StringBuilder("[{\"identifier\":\"gui.button.backarrow\",\"x\":-113,\"y\":10,\"row\":0,\"width\":20,\"height\":20,"
			+ "\"notifyServer\":false,\"targetServer\":false,\"constraints\":\"\"}");
		json.append(first);
		for (int i = 0; i < places.length; i++) {
			json.append(",{\"identifier\":\"").append(WAY).append('.').append(places[i]).append("\",\"x\":-90,\"y\":10,\"row\":").append(row + i)
				.append(",\"width\":80,\"height\":20,\"notifyServer\":true,\"targetServer\":false,\"constraints\":\"\"}");
		}
		return Resources.GSON.fromJson(json.append("]").toString(), MCAButton[].class);
	}
}
