package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.Prejudice;
import com.jaymoskingdoms.Purists;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** (0.7.130) A purist king's traders charge those not of his blood more, and their own kind less ({@link Purists#prices});
 * (0.7.221) a trader who looks down on a non-human blood charges it more ({@link Prejudice#prices}). */
@Mixin(Villager.class)
abstract class VillagerPriceMixin {
	@Inject(method = "updateSpecialPrices", at = @At("TAIL"))
	private void jaymoskingdoms$purist(Player player, CallbackInfo ci) {
		Purists.prices((Villager)(Object)this, player);
		// (0.7.221) and one who looks down on your blood
		Prejudice.prices((Villager)(Object)this, player);
		// (0.7.509) and one who distrusts your faith, or holds it with you
		com.jaymoskingdoms.player.faith.Faiths.prices((Villager)(Object)this, player);
		// (0.7.439) a haven's own wares, or a human town buying them
		com.jaymoskingdoms.HavenWares.offers((Villager)(Object)this, player);
		// what the settlement's people wear, on its armourer's and tailor's counters (and a fence's)
		com.jaymoskingdoms.FrontierWear.offers((Villager)(Object)this, player);
		// the tailor's doublets, hoods, cloaks and giorneas, and the armourer's crests
		com.jaymoskingdoms.HeraldryWear.offers((Villager)(Object)this, player);
		// the sun hats on farmers' and tailors' counters, desert garb on a hot land's tailor's
		com.jaymoskingdoms.ClimateWear.offers((Villager)(Object)this, player);
		// cartographers know the weather: thermometers, waterskins, the almanac, the land's climate clothes
		com.jaymoskingdoms.WeatherWise.offers((Villager)(Object)this, player);
		// olives, oil and jars on a plains or warm realm's farmers' counters, marble on its masons'
		com.jaymoskingdoms.OliveLands.offers((Villager)(Object)this, player);
		// a fairy person's sweets, flowers and potions
		com.jaymoskingdoms.PinkCastle.offers((Villager)(Object)this, player);
		// what the dark spires' mages and alchemists make, a little cheaper than elsewhere
		com.jaymoskingdoms.FarTowns.offers((Villager)(Object)this, player);
		// what a jeweller or a pawnbroker gives for what you carry
		com.jaymoskingdoms.Storefronts.offers((Villager)(Object)this, player);
		// (0.7.519) and a trade charter partner's people pay less
		com.jaymoskingdoms.Treaties.prices((Villager)(Object)this, player);
		// the Gilded Compass's seal, worn: a little off everywhere
		com.jaymoskingdoms.GuildSeals.prices((Villager)(Object)this, player);
		// (0.7.523) and how they feel about you: fond ones charge less, sour ones more
		com.jaymoskingdoms.Bearings.prices((Villager)(Object)this, player);
		// (Andy's pick E3) a frightened trader haggles your way, and one who finds you attractive is kinder
		com.jaymoskingdoms.Opinions.prices((Villager)(Object)this, player);
		// a charmed trader charges their charmer less
		com.jaymoskingdoms.fight.combat.Charm.prices((Villager)(Object)this, player);
		// (Andy's Kingdom Come pick w3) one who looks filthy or bloodied pays more
		com.jaymoskingdoms.Stench.prices((Villager)(Object)this, player);
		// a haggler companion by you (docs/Pawn-Plan.md row G2)
		com.jaymoskingdoms.Specialties.prices((Villager)(Object)this, player);
		// (0.7.490) priced in the coin of the town it stands in, or a money-changer's counter
		// a start's lasting perk, a trader talked round today, and one who lies about the price
		com.jaymoskingdoms.StartPerks.prices((Villager)(Object)this, player);
		com.jaymoskingdoms.Persuasion.prices((Villager)(Object)this, player);
		com.jaymoskingdoms.Liars.prices((Villager)(Object)this, player);
		// a shopkeeper knocked up after hours asks a bit more
		com.jaymoskingdoms.Storefronts.latePrices((Villager)(Object)this);
		// (Hunter's Road) and one who is afraid of a known hunter
		com.jaymoskingdoms.world.hunters.HunterDread.prices((Villager)(Object)this, player);
		// (gb-customs) a plains realm's market day
		com.jaymoskingdoms.Customs.prices((Villager)(Object)this, player);
		// (Village mods patch 5) the land's dish and good, for one who has traded here often enough (before the coin)
		com.jaymoskingdoms.KnownGoods.offers((Villager)(Object)this, player);
		// a villa estate's landowner sells the estate's wine (before the coin)
		com.jaymoskingdoms.VillaEstates.offers((Villager)(Object)this, player);
		// a regular's price on their usuals, and a sold-out usual kept back for them
		com.jaymoskingdoms.Dealings.prices((Villager)(Object)this, player);
		com.jaymoskingdoms.Currencies.localize((Villager)(Object)this, player);
	}
}
