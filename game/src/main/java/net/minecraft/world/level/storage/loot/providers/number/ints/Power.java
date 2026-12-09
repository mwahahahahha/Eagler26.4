package net.minecraft.world.level.storage.loot.providers.number.ints;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.Holder;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.providers.number.PowerProvider;

public record Power(Holder<ContextIntProvider> base, Holder<ContextIntProvider> exponent) implements ContextIntProvider, PowerProvider<ContextIntProvider> {
   public static final MapCodec<Power> MAP_CODEC = PowerProvider.mapCodec(ContextIntProviders.CODEC, Power::new);

   @Override
   public MapCodec<Power> codec() {
      return MAP_CODEC;
   }

   @Override
   public int getIntUnsafe(final LootContext context) throws ArithmeticException {
      int base = this.base.value().getIntUnsafe(context);
      int exponent = this.exponent.value().getIntUnsafe(context);
      if (base == 0 && exponent == 0) {
         throw new ArithmeticException("Result of 0 to the power of 0 is undefined");
      } else {
         return powExact(base, exponent);
      }
   }

   private static int powExact(final int base, final int exponent) {
      if (exponent < 0) {
         throw new ArithmeticException("Negative exponent");
      }
      long result = 1L;
      long factor = base;
      for (int e = exponent; e != 0; e >>= 1) {
         if ((e & 1) != 0) {
            result = Math.multiplyExact(result, factor);
         }
         if (e > 1) {
            factor = Math.multiplyExact(factor, factor);
         }
      }
      return Math.toIntExact(result);
   }
}
