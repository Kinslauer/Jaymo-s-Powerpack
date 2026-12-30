package com.jaymospowers.tinkering.smeltery;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.tinkering.TinkerMaterial;
import com.jaymostinkering.neo.fluids.FluidStack;
import java.util.function.Supplier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import org.jspecify.annotations.Nullable;
import slimeknights.mantle.registration.object.FluidObject;
import slimeknights.tconstruct.fluids.TinkerFluids;

/**
 * A liquid of the smeltery that our code names: molten metals and the odd extra. Most are Tinkers' own fluids; the metals
 * only our pack has are poured from fluids of ours ({@link #registerOwn}, {@code jaymospowers:molten_<id>}). An ingot is
 * {@link #INGOT} mB.
 */
public enum Molten {
	IRON("iron", 0xFFA81212, TinkerMaterial.IRON, () -> TinkerFluids.moltenIron),
	GOLD("gold", 0xFFF6D609, TinkerMaterial.GOLD, () -> TinkerFluids.moltenGold),
	COPPER("copper", 0xFFE77C56, TinkerMaterial.COPPER, () -> TinkerFluids.moltenCopper),
	SILVER("silver", 0xFFD7E3EC, TinkerMaterial.SILVER, () -> TinkerFluids.moltenSilver),
	AMETHYST("amethyst", 0xFFA67DE6, null, () -> TinkerFluids.moltenAmethyst),
	ROSE_GOLD("rose_gold", 0xFFF7B2A0, TinkerMaterial.ROSE_GOLD, () -> TinkerFluids.moltenRoseGold),
	AMETHYST_BRONZE("amethyst_bronze", 0xFFD49BD9, TinkerMaterial.AMETHYST_BRONZE, () -> TinkerFluids.moltenAmethystBronze),
	PIG_IRON("pig_iron", 0xFFEFA9A9, TinkerMaterial.PIG_IRON, () -> TinkerFluids.moltenPigIron),
	SLIMESTEEL("slimesteel", 0xFF74C8C7, TinkerMaterial.SLIMESTEEL, () -> TinkerFluids.moltenSlimesteel),
	STEEL("steel", 0xFFF2B866, TinkerMaterial.STEEL, () -> TinkerFluids.moltenSteel),
	// (0.18.55) the far worlds' first metals (power/zfighter/farworld)
	PALE_ALLOY("pale_alloy", 0xFFD8E4F0, TinkerMaterial.PALE_ALLOY),
	RUST_IRON("rust_iron", 0xFFB5532A, TinkerMaterial.RUST_IRON),
	ICE_IRON("ice_iron", 0xFF8FD3F0, TinkerMaterial.ICE_IRON),
	CINDER_BRONZE("cinder_bronze", 0xFFE0782A, TinkerMaterial.CINDER_BRONZE),
	VOID_SHARD("void_shard", 0xFF7A3FD0, TinkerMaterial.VOID_SHARD),
	AMBER_BRONZE("amber_bronze", 0xFFE6A82E, TinkerMaterial.AMBER_BRONZE),
	// the Far Shore's (power/zfighter/farshore)
	DUSKIRON("duskiron", 0xFFC99648, TinkerMaterial.DUSKIRON),
	TIDESTEEL("tidesteel", 0xFF2F8F96, TinkerMaterial.TIDESTEEL),
	TWINSILVER("twinsilver", 0xFFD8DCE4, TinkerMaterial.TWINSILVER),
	STORMGLASS("stormglass", 0xFFA9E0D4, TinkerMaterial.STORMGLASS),
	MARROWSTEEL("marrowsteel", 0xFFD3BF9C, TinkerMaterial.MARROWSTEEL),
	GEARBRASS("gearbrass", 0xFFB8893C, TinkerMaterial.GEARBRASS),
	// the Parthenon's (power/zfighter/parthenon)
	MENDSTEEL("mendsteel", 0xFFD9A25C, TinkerMaterial.MENDSTEEL),
	SLIME("slime", 0xFF7EBE5A, null, () -> TinkerFluids.earthSlime),
	HONEY("honey", 0xFFF9A42C, null, () -> slimeknights.mantle.fluid.MantleFluids.honey),
	BLOOD("blood", 0xFF6B0000, null, () -> TinkerFluids.meatSoup),
	// ---- (0.18.56) back home (keep apart when merging far-world metals) ----
	STAR_METAL("star_metal", 0xFFC9C2FF, TinkerMaterial.STAR_METAL),
	// ---- (0.18.102) bog iron (Jaymo's Kingdoms' raw bog iron melts into it: data/jaymoskingdoms/tinkering_melting) ----
	BOG_IRON("bog_iron", 0xFF9A5428, TinkerMaterial.BOG_IRON),
	// ---- the great crater's metals (StarMetals): glimmer from the spires' ore, null iron from the meteor stone's heart ----
	GLIMMER("glimmer", 0xFFB58CFF, TinkerMaterial.GLIMMER),
	NULL_IRON("null_iron", 0xFF5C6470, TinkerMaterial.NULL_IRON),
	// ---- the knife metals: cobalt from its Nether ore, the other three alloyed from it. They cast into ingots only
	// (no material here, so no cast parts: their parts are knife parts, made from the ingot at the Part Builder) ----
	COBALT("cobalt", 0xFF2E6FD9, TinkerMaterial.COBALT, () -> TinkerFluids.moltenCobalt),
	MANYULLYN("manyullyn", 0xFF9B45C9, TinkerMaterial.MANYULLYN, () -> TinkerFluids.moltenManyullyn),
	QUEEN_SLIME("queen_slime", 0xFF4FC07A, TinkerMaterial.QUEEN_SLIME, () -> TinkerFluids.moltenQueensSlime),
	HEPATIZON("hepatizon", 0xFF6A5A8A, TinkerMaterial.HEPATIZON, () -> TinkerFluids.moltenHepatizon),
	// ---- (GTNH picks) glass dust melts into it, cast into blocks (basin) and panes (a pane cast) ----
	GLASS("glass", 0xFFC8E6EE, null, () -> TinkerFluids.moltenGlass),
	// ---- (GTNH picks, coke and steel) tin from the mountain veins and the river sand, and bronze alloyed from it (3 copper : 1 tin) ----
	TIN("tin", 0xFFD9DCE0, null, () -> TinkerFluids.moltenTin),
	BRONZE("bronze", 0xFFD08A3C, TinkerMaterial.BRONZE, () -> TinkerFluids.moltenBronze),
	// ---- (GTNH picks, the forge's dangers) what endermen and blazes melt into (Melting#CREATURES): cast into pearls, rods, powder ----
	ENDER("ender", 0xFF1E7A6C, null, () -> TinkerFluids.moltenEnder),
	BLAZE("blaze", 0xFFF2A21C, null, () -> TinkerFluids.blazingBlood),
	// ---- (medieval picks) the realm steels (smithing/RealmSteels): lead from the deep veins, and ash (not a metal),
	// alloy with steel, silver and bronze into the three peoples' metals ----
	LEAD("lead", 0xFF5D6470, TinkerMaterial.LEAD, () -> TinkerFluids.moltenLead),
	ASH("ash", 0xFF8E8780, null),
	DEEP_STEEL("deep_steel", 0xFF4E5868, null),
	BRIGHT_STEEL("bright_steel", 0xFFE6EEF6, null),
	ASH_BRONZE("ash_bronze", 0xFF8A5C34, null),
	// ---- (Hunter's Road, patch 8) silver steel: steel and silver run together at the Alloyer; cast and forged like any metal ----
	SILVER_STEEL("silver_steel", 0xFFBFD3E6, TinkerMaterial.SILVER_STEEL);

	/** mB in an ingot, a nugget and a block of metal (Tinkers' numbers). */
	public static final int INGOT = 90, NUGGET = 10, BLOCK = 810;

	public final String id;
	/** Its colour (ARGB): the glow of a hot ingot of it, and what it's drawn in where no texture is at hand. */
	public final int colour;
	/** The tool material it casts into parts of, or null. */
	public final @Nullable TinkerMaterial material;
	private @Nullable Supplier<? extends FluidObject<?>> fluid;

	Molten(String id, int colour, @Nullable TinkerMaterial material, Supplier<? extends FluidObject<?>> fluid) {
		this.id = id;
		this.colour = colour;
		this.material = material;
		this.fluid = fluid;
	}

	/** One of ours, its fluid made by {@link #registerOwn}. */
	Molten(String id, int colour, @Nullable TinkerMaterial material) {
		this.id = id;
		this.colour = colour;
		this.material = material;
	}

	/** Makes the fluids of the metals only our pack has, with their buckets and blocks. */
	public static void registerOwn() {
		OwnFluids fluids = new OwnFluids(JaymosPowers.MOD_ID);
		for (Molten molten : values()) {
			if (molten.fluid == null) {
				FluidObject<?> made = fluids.molten(molten);
				molten.fluid = () -> made;
			}
		}
		fluids.start();
	}

	public Fluid fluid() {
		return fluid.get().get();
	}

	public FluidStack stack(int amount) {
		return new FluidStack(fluid(), amount);
	}

	/** Its liquid lying in the world. */
	public BlockState block() {
		return fluid().defaultFluidState().createLegacyBlock();
	}

	/** What this fluid is, or null for one our code has no name for. */
	public static @Nullable Molten of(Fluid fluid) {
		for (Molten molten : values()) {
			if (molten.fluid() == fluid) {
				return molten;
			}
		}
		return null;
	}

	public Component displayName() {
		return stack(INGOT).getHoverName();
	}

	/** By its short name ({@code "iron"}), or the fluid's own ({@code "tconstruct:molten_iron"}). */
	public static @Nullable Molten byId(String id) {
		for (Molten molten : values()) {
			if (molten.id.equals(id) || id.indexOf(':') > 0 && BuiltInRegistries.FLUID.getKey(molten.fluid()).toString().equals(id)) {
				return molten;
			}
		}
		return null;
	}

	public static @Nullable Molten of(@Nullable TinkerMaterial material) {
		for (Molten molten : values()) {
			if (molten.material != null && molten.material == material) {
				return molten;
			}
		}
		return null;
	}

	/** An amount as a player reads it: "2 ingots, 30 mB". */
	public static Component amount(int mb, boolean metal) {
		if (!metal || mb < INGOT) {
			return Component.translatable("molten.jaymospowers.mb", mb);
		}
		int ingots = mb / INGOT, rest = mb % INGOT;
		Component ing = Component.translatable(ingots == 1 ? "molten.jaymospowers.ingot" : "molten.jaymospowers.ingots", ingots);
		return rest == 0 ? ing : Component.translatable("molten.jaymospowers.and", ing, Component.translatable("molten.jaymospowers.mb", rest));
	}

	/** Measured in ingots (not slime, honey, blood, amethyst, glass, ender, blaze or ash). */
	public boolean metal() {
		return this != SLIME && this != HONEY && this != BLOOD && this != AMETHYST && this != GLASS && this != ENDER && this != BLAZE && this != ASH;
	}
}
