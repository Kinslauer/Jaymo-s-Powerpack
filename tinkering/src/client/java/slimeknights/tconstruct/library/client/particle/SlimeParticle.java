package slimeknights.tconstruct.library.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.BreakingItemParticle;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.level.ItemLike;
import slimeknights.tconstruct.shared.TinkerCommons;
import slimeknights.tconstruct.shared.block.SlimeType;

// not part of the tic particle system since it uses vanilla particles
public class SlimeParticle extends BreakingItemParticle {

  public SlimeParticle(ClientLevel worldIn, double posXIn, double posYIn, double posZIn, TextureAtlasSprite sprite) {
    super(worldIn, posXIn, posYIn, posZIn, sprite);
  }

  /** Makes slime particles looking as the given slime ball */
  public static class Factory extends BreakingItemParticle.ItemParticleProvider<SimpleParticleType> implements ParticleProvider<SimpleParticleType> {
    private final ItemLike slime;

    public Factory(ItemLike slime) {
      this.slime = slime;
    }

    public Factory(SlimeType type) {
      this.slime = TinkerCommons.slimeball.get(type);
    }

    @Override
    public Particle createParticle(SimpleParticleType typeIn, ClientLevel worldIn, double x, double y, double z, double xSpeed, double ySpeed, double zSpeed, RandomSource random) {
      // as the vanilla slime particle, the speeds are not used
      return new SlimeParticle(worldIn, x, y, z, getSprite(new ItemStackTemplate(slime.asItem()), worldIn, random));
    }
  }
}
