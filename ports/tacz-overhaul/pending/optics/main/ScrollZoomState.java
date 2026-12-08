package vn.taczdof;

public final class ScrollZoomState {
   private double current;
   private double target;
   private float min = 1.0F;
   private float max = 1.0F;
   private long last;

   private double clamp(double var1) {
      return Math.max(this.min, Math.min(this.max, var1));
   }

   public void reset(float var1, float var2, float var3, long var4) {
      this.min = Float.isFinite(var1) ? Math.max(1.0F, var1) : 1.0F;
      this.max = Float.isFinite(var2) ? Math.max(this.min, var2) : this.min;
      this.current = this.target = Math.log(this.clamp(Float.isFinite(var3) ? var3 : this.min));
      this.last = var4;
   }

   public float value(long var1) {
      if (var1 > this.last) {
         double var3 = Math.min(0.033, (var1 - this.last) / 1.0E9);
         this.last = var1;
         this.current = this.current + (this.target - this.current) * -Math.expm1(-var3 / 0.045);
         if (Math.abs(this.current - this.target) < 5.0E-4) {
            this.current = this.target;
         }
      }

      return (float)this.clamp(Math.exp(this.current));
   }

   public void scroll(double var1, long var3) {
      if (Double.isFinite(var1)) {
         this.value(var3);
         this.target = Math.log(this.clamp(Math.exp(this.target + Math.log(1.18) * Math.max(-12.0, Math.min(12.0, var1)))));
      }
   }
}
