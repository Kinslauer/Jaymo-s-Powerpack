package vn.taczdof;

public final class FreeAimState {
   private float tx;
   private float ty;
   private float x;
   private float y;
   private float vx;
   private float vy;

   public void reset() {
      this.tx = this.ty = this.x = this.y = this.vx = this.vy = 0.0F;
   }

   public static float wrap(float var0) {
      return (float)(var0 - 360.0 * Math.floor((var0 + 180.0) / 360.0));
   }

   public void update(float var1, float var2, float var3, float var4, float var5, float var6, float var7, boolean var8) {
      if (Float.isFinite(var1) && Float.isFinite(var2) && Float.isFinite(var3) && Float.isFinite(var4) && Float.isFinite(var7) && var5 > 0.0F && var6 > 0.0F) {
         var3 = Math.max(0.0F, Math.min(var3, 0.075F));
         if (var8) {
            this.tx = this.ty = 0.0F;
         } else {
            this.tx = this.tx + wrap(var1) * var4 * 0.72F;
            this.ty += var2 * var4 * 0.72F;
            double var9 = Math.hypot(this.tx / var5, this.ty / var6);
            if (var9 > 1.0) {
               this.tx = (float)(this.tx / var9);
               this.ty = (float)(this.ty / var9);
            }
         }

         float var16 = Math.max(3.0F, Math.min(19.0F, var7 * 0.6F));
         if (var8) {
            var16 = Math.max(var16, 14.0F);
         }

         float var10 = (float)Math.exp(-var16 * var3);
         float var11 = this.x - this.tx;
         float var12 = this.vx + var16 * var11;
         this.x = this.tx + (var11 + var12 * var3) * var10;
         this.vx = (this.vx - var16 * var12 * var3) * var10;
         var11 = this.y - this.ty;
         var12 = this.vy + var16 * var11;
         this.y = this.ty + (var11 + var12 * var3) * var10;
         this.vy = (this.vy - var16 * var12 * var3) * var10;
         double var13 = Math.hypot(this.x / var5, this.y / var6);
         if (var13 > 1.0) {
            this.x = (float)(this.x / var13);
            this.y = (float)(this.y / var13);
            this.vx = this.vy = 0.0F;
         }

         if (var8 && Math.abs(this.x) < 0.005F && Math.abs(this.y) < 0.005F && Math.abs(this.vx) < 0.02F && Math.abs(this.vy) < 0.02F) {
            this.reset();
         }
      } else {
         this.reset();
      }
   }

   public float yaw() {
      return this.x;
   }

   public float pitch() {
      return this.y;
   }
}
