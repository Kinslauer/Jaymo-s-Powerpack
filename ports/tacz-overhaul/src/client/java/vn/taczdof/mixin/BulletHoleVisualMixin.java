package vn.taczdof.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vn.taczdof.DecalLighting;
import vn.taczdof.ImpactVisuals;
import vn.taczdof.VisualRev36;

/**
 * TaCZ's bullet hole decals: Overhaul's impact sprites (sized and picked by gun and ammo) instead of a patch of the hit
 * block's texture, lit by the light in front of the face it sits on, and without TaCZ's glow-then-darken.
 */
@Mixin(targets = "com.tacz.guns.client.particle.BulletHoleParticle", remap = false)
public abstract class BulletHoleVisualMixin extends SingleQuadParticle {
   @Unique
   private TextureAtlasSprite overhaul$impactSprite;
   @Unique
   private ClientLevel overhaul$decalLevel;
   @Unique
   private BlockPos overhaul$decalFace;

   protected BulletHoleVisualMixin(ClientLevel level, double x, double y, double z, TextureAtlasSprite sprite) {
      super(level, x, y, z, sprite);
   }

   @Inject(
      method = "<init>(Lnet/minecraft/client/multiplayer/ClientLevel;DDDLnet/minecraft/core/Direction;Lnet/minecraft/core/BlockPos;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V",
      at = @At("RETURN"),
      require = 1
   )
   private void overhaul$setImpact(
      ClientLevel level, double x, double y, double z, Direction direction, BlockPos pos, String ammoId, String gunId, String displayId, CallbackInfo ci
   ) {
      this.overhaul$decalLevel = level;
      this.overhaul$decalFace = DecalLighting.face(pos, direction);
      this.quadSize = ImpactVisuals.size(ammoId, gunId);
      ImpactVisuals.trace(ammoId, this.quadSize);

      try {
         TextureAtlas atlas = Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
         TextureAtlasSprite sprite = atlas.getSprite(
            Identifier.parse("taczoverhaul:block/impact_" + VisualRev36.impactVariant(ImpactVisuals.variant(x, y, z, ammoId), ammoId, gunId))
         );
         if (sprite == null || sprite == atlas.missingSprite()) {
            ImpactVisuals.atlasWarning("missing impact sprite");
            return;
         }

         this.setSprite(sprite);
         this.overhaul$impactSprite = sprite;
         this.rCol = 0.98039216F;
         this.gCol = 0.9882353F;
         this.bCol = 0.99607843F;
      } catch (RuntimeException | LinkageError e) {
         ImpactVisuals.atlasWarning(String.valueOf(e));
      }
   }

   @Inject(method = "getU0()F", at = @At("HEAD"), cancellable = true, require = 1)
   private void overhaul$u0(CallbackInfoReturnable<Float> cir) {
      if (this.overhaul$impactSprite != null) {
         cir.setReturnValue(this.overhaul$impactSprite.getU0());
      }
   }

   @Inject(method = "getU1()F", at = @At("HEAD"), cancellable = true, require = 1)
   private void overhaul$u1(CallbackInfoReturnable<Float> cir) {
      if (this.overhaul$impactSprite != null) {
         cir.setReturnValue(this.overhaul$impactSprite.getU1());
      }
   }

   @Inject(method = "getV0()F", at = @At("HEAD"), cancellable = true, require = 1)
   private void overhaul$v0(CallbackInfoReturnable<Float> cir) {
      if (this.overhaul$impactSprite != null) {
         cir.setReturnValue(this.overhaul$impactSprite.getV0());
      }
   }

   @Inject(method = "getV1()F", at = @At("HEAD"), cancellable = true, require = 1)
   private void overhaul$v1(CallbackInfoReturnable<Float> cir) {
      if (this.overhaul$impactSprite != null) {
         cir.setReturnValue(this.overhaul$impactSprite.getV1());
      }
   }

   /** TaCZ darkens a hole's tint as it ages (it starts glowing hot); an impact sprite keeps its colour. */
   @ModifyVariable(method = "extract", at = @At("STORE"), index = 5, require = 1)
   private float overhaul$keepRim(float colorPercent) {
      return this.overhaul$impactSprite == null ? colorPercent : 1.0F;
   }

   @Inject(method = "getLightCoords(F)I", at = @At("HEAD"), cancellable = true, require = 1)
   private void overhaul$ambientDecalLight(float partialTick, CallbackInfoReturnable<Integer> cir) {
      if (this.overhaul$decalLevel != null) {
         cir.setReturnValue(DecalLighting.packed(this.overhaul$decalLevel, this.overhaul$decalFace));
      }
   }
}
